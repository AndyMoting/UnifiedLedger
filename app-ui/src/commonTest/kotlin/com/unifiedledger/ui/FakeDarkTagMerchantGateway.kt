package com.unifiedledger.ui.shell

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.MAX_ANNOTATION_TAGS
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountResult
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.validateOriginalAmountInfo
import com.unifiedledger.ui.tagMerchantFailureMessage
import kotlinx.datetime.YearMonth

/**
 * In-memory gateway for commonTest and previews. It mirrors the production CAS, tombstone and
 * inactive-retention rules closely enough to drive every controller transition without a database.
 */
internal class FakeDarkTagMerchantGateway(
    initialCatalog: DarkTagMerchantCatalog = DarkTagMerchantCatalog(emptyList(), emptyList(), emptyList(), 0L),
    override var catalogAvailable: Boolean = true,
    override var annotationAvailable: Boolean = true,
    override var counterpartyAvailable: Boolean = true,
    override var filterAvailable: Boolean = true,
    private val onWriteSuccess: () -> Unit = {},
) : DarkTagMerchantGateway {
    var currentCatalog: DarkTagMerchantCatalog = initialCatalog
        private set
    var catalogLoads: Int = 0
        private set
    var annotationLoads: Int = 0
        private set
    var catalogLoadError: String? = null
    var annotationLoadError: String? = null
    var updateResultOverride: DarkAnnotationUpdateOutcome? = null
    var referencedCatalogItemIds: Set<String> = emptySet()
    val updateRequests = mutableListOf<DarkAnnotationUpdateRequest>()
    var filterResponder: ((TagMerchantFilterCondition, Int, TagMerchantFilterCursor?) -> DarkTagMerchantFilterResult)? = null
    var combinedFilterResponder: ((SearchCondition, Int, TagMerchantFilterCursor?) -> DarkTagMerchantFilterResult)? = null
    val combinedFilterCalls = mutableListOf<Triple<SearchCondition, Int, TagMerchantFilterCursor?>>()
    var accumulationResponder: ((MerchantId, YearMonth) -> DarkMerchantMonthlyAccumulationResult)? = null

    private val annotations = mutableMapOf<TransactionId, DarkTransactionAnnotation>()
    private var nextCatalogId = 1
    private var nextCounterpartyId = 1

    fun seedAnnotation(annotation: DarkTransactionAnnotation) {
        annotations[annotation.transactionId] = annotation
    }

    fun annotationOf(transactionId: TransactionId): DarkTransactionAnnotation? = annotations[transactionId]

    override suspend fun loadCatalog(): DarkTagMerchantCatalogResult {
        catalogLoads += 1
        if (!catalogAvailable) return DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
        catalogLoadError?.let { return DarkTagMerchantCatalogResult.Unavailable(it) }
        return DarkTagMerchantCatalogResult.Loaded(currentCatalog)
    }

    override suspend fun createCatalogItem(
        kind: CatalogItemKind,
        name: String,
    ): DarkTagMerchantCommandOutcome {
        if (!catalogAvailable) return unavailableCatalogCommand()
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return rejected(TagMerchantFailureCode.TAG_MERCHANT_NAME_EMPTY)
        val items = itemsOf(kind)
        if (items.any { !it.tombstoned && it.name == trimmed }) {
            return rejected(TagMerchantFailureCode.TAG_MERCHANT_NAME_CONFLICT)
        }
        val item =
            DarkTagMerchantItem(
                kind = kind,
                id = "${kind.name.lowercase()}-${nextCatalogId++}",
                name = trimmed,
                active = true,
                tombstoned = false,
                revision = 1L,
            )
        replaceItems(kind, items + item)
        onWriteSuccess()
        return DarkTagMerchantCommandOutcome.Accepted
    }

    override suspend fun renameCatalogItem(
        id: String,
        name: String,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome {
        if (!catalogAvailable) return unavailableCatalogCommand()
        val resolvedKind = kind ?: resolveKind(id) ?: return rejected(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND)
        val items = itemsOf(resolvedKind)
        val item = items.firstOrNull { it.id == id } ?: return rejected(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND)
        if (item.tombstoned) return rejected(TagMerchantFailureCode.TAG_MERCHANT_TOMBSTONED)
        if (item.revision != expectedRevision) return conflict(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT)
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return rejected(TagMerchantFailureCode.TAG_MERCHANT_NAME_EMPTY)
        if (items.any { it.id != id && !it.tombstoned && it.name == trimmed }) {
            return rejected(TagMerchantFailureCode.TAG_MERCHANT_NAME_CONFLICT)
        }
        replaceItem(
            resolvedKind,
            item.copy(name = trimmed, revision = item.revision + 1),
        )
        onWriteSuccess()
        return DarkTagMerchantCommandOutcome.Accepted
    }

    override suspend fun setCatalogItemActive(
        id: String,
        active: Boolean,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome {
        if (!catalogAvailable) return unavailableCatalogCommand()
        val resolvedKind = kind ?: resolveKind(id) ?: return rejected(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND)
        val item =
            itemsOf(resolvedKind).firstOrNull { it.id == id }
                ?: return rejected(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND)
        if (item.tombstoned) return rejected(TagMerchantFailureCode.TAG_MERCHANT_TOMBSTONED)
        if (item.revision != expectedRevision) return conflict(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT)
        replaceItem(resolvedKind, item.copy(active = active, revision = item.revision + 1))
        onWriteSuccess()
        return DarkTagMerchantCommandOutcome.Accepted
    }

    override suspend fun deleteCatalogItem(
        id: String,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome {
        if (!catalogAvailable) return unavailableCatalogCommand()
        val resolvedKind = kind ?: resolveKind(id) ?: return rejected(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND)
        val item =
            itemsOf(resolvedKind).firstOrNull { it.id == id }
                ?: return rejected(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND)
        if (item.tombstoned) return rejected(TagMerchantFailureCode.TAG_MERCHANT_TOMBSTONED)
        if (item.revision != expectedRevision) return conflict(TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT)
        if (id in referencedCatalogItemIds) return rejected(TagMerchantFailureCode.TAG_MERCHANT_HAS_REFERENCES)
        replaceItem(
            resolvedKind,
            item.copy(active = false, tombstoned = true, revision = item.revision + 1),
        )
        onWriteSuccess()
        return DarkTagMerchantCommandOutcome.Accepted
    }

    override suspend fun createCounterparty(name: String): DarkCounterpartyCommandOutcome {
        if (!counterpartyAvailable) {
            return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
        }
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCounterpartyCommandOutcome.Rejected("名称不能为空")
        if (currentCatalog.counterparties.any { it.name == trimmed }) {
            return DarkCounterpartyCommandOutcome.Rejected("名称已存在，请换一个")
        }
        val counterparty = DarkCounterpartyItem(CounterpartyId("cp-${nextCounterpartyId++}"), trimmed, active = true)
        currentCatalog = currentCatalog.copy(counterparties = currentCatalog.counterparties + counterparty)
        onWriteSuccess()
        return DarkCounterpartyCommandOutcome.Accepted(counterparty)
    }

    override suspend fun renameCounterparty(
        id: CounterpartyId,
        name: String,
    ): DarkCounterpartyCommandOutcome {
        if (!counterpartyAvailable) {
            return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
        }
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCounterpartyCommandOutcome.Rejected("名称不能为空")
        val existing =
            currentCatalog.counterparties.firstOrNull { it.id == id }
                ?: return DarkCounterpartyCommandOutcome.Rejected("往来对象不存在，请刷新")
        if (existing.name == trimmed) return DarkCounterpartyCommandOutcome.NoChange(existing)
        if (currentCatalog.counterparties.any { it.id != id && it.name == trimmed }) {
            return DarkCounterpartyCommandOutcome.Rejected("名称已存在，请换一个")
        }
        val updated = existing.copy(name = trimmed)
        currentCatalog =
            currentCatalog.copy(
                counterparties = currentCatalog.counterparties.map { if (it.id == id) updated else it },
            )
        onWriteSuccess()
        return DarkCounterpartyCommandOutcome.Accepted(updated)
    }

    override suspend fun setCounterpartyActive(
        id: CounterpartyId,
        active: Boolean,
    ): DarkCounterpartyCommandOutcome {
        if (!counterpartyAvailable) {
            return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
        }
        val existing =
            currentCatalog.counterparties.firstOrNull { it.id == id }
                ?: return DarkCounterpartyCommandOutcome.Rejected("往来对象不存在，请刷新")
        if (existing.active == active) return DarkCounterpartyCommandOutcome.NoChange(existing)
        val updated = existing.copy(active = active)
        currentCatalog =
            currentCatalog.copy(
                counterparties = currentCatalog.counterparties.map { if (it.id == id) updated else it },
            )
        onWriteSuccess()
        return DarkCounterpartyCommandOutcome.Accepted(updated)
    }

    override suspend fun loadTransactionAnnotation(transactionId: TransactionId): DarkTransactionAnnotationResult {
        annotationLoads += 1
        if (!annotationAvailable) {
            return DarkTransactionAnnotationResult.Unavailable("当前暂不支持修改标签与商家")
        }
        annotationLoadError?.let { return DarkTransactionAnnotationResult.Unavailable(it) }
        val annotation =
            annotations[transactionId]
                ?: return DarkTransactionAnnotationResult.Unavailable("交易不存在或无法读取标签与商家")
        return DarkTransactionAnnotationResult.Loaded(annotation)
    }

    override suspend fun updateTransactionAnnotation(
        transactionId: TransactionId,
        tagIds: Set<TagId>,
        merchantId: MerchantId?,
        expectedAnnotationRevision: Long,
        expectedCurrentVersionId: TransactionVersionId,
        retainedTagIds: Set<TagId>,
        retainedMerchantId: MerchantId?,
        originalAmountInfo: OriginalAmountInfo?,
    ): DarkAnnotationUpdateOutcome {
        if (!annotationAvailable) return DarkAnnotationUpdateOutcome.Unavailable("当前暂不支持修改标签与商家")
        val request =
            DarkAnnotationUpdateRequest(
                transactionId = transactionId,
                tagIds = tagIds,
                merchantId = merchantId,
                expectedAnnotationRevision = expectedAnnotationRevision,
                expectedCurrentVersionId = expectedCurrentVersionId,
                retainedTagIds = retainedTagIds,
                retainedMerchantId = retainedMerchantId,
                originalAmountInfo = originalAmountInfo,
            )
        updateRequests += request
        updateResultOverride?.let { return it }
        val current =
            annotations[transactionId]
                ?: return DarkAnnotationUpdateOutcome.Unavailable("交易不存在或无法读取标签与商家")
        if (current.annotationRevision != expectedAnnotationRevision) {
            return DarkAnnotationUpdateOutcome.Conflict(
                AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT,
                darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT),
            )
        }
        if (current.currentVersionId != expectedCurrentVersionId) {
            return DarkAnnotationUpdateOutcome.Conflict(
                AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT,
                darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT),
            )
        }
        if (tagIds.size > MAX_ANNOTATION_TAGS) {
            return DarkAnnotationUpdateOutcome.Rejected(
                AnnotationFailureCode.ANNOTATION_TOO_MANY_TAGS,
                darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_TOO_MANY_TAGS),
            )
        }
        if (originalAmountInfo != null && validateOriginalAmountInfo(originalAmountInfo) is OriginalAmountResult.Failure) {
            return DarkAnnotationUpdateOutcome.Rejected(
                AnnotationFailureCode.ANNOTATION_ORIGINAL_AMOUNT_INVALID,
                darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_ORIGINAL_AMOUNT_INVALID),
            )
        }
        val tagsById = currentCatalog.tags.associateBy { it.id }
        for (tagId in tagIds) {
            val item =
                tagsById[tagId.value]
                    ?: return DarkAnnotationUpdateOutcome.Rejected(
                        AnnotationFailureCode.ANNOTATION_UNKNOWN_TAG,
                        darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_UNKNOWN_TAG),
                    )
            if (item.tombstoned || (!item.active && tagId !in retainedTagIds)) {
                return DarkAnnotationUpdateOutcome.Rejected(
                    AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE),
                )
            }
        }
        if (merchantId != null) {
            val item = currentCatalog.merchants.firstOrNull { it.id == merchantId.value }
            if (item == null) {
                return DarkAnnotationUpdateOutcome.Rejected(
                    AnnotationFailureCode.ANNOTATION_UNKNOWN_MERCHANT,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_UNKNOWN_MERCHANT),
                )
            }
            if (item.tombstoned || (!item.active && merchantId != retainedMerchantId)) {
                return DarkAnnotationUpdateOutcome.Rejected(
                    AnnotationFailureCode.ANNOTATION_MERCHANT_NOT_SELECTABLE,
                    darkAnnotationFailureMessage(AnnotationFailureCode.ANNOTATION_MERCHANT_NOT_SELECTABLE),
                )
            }
        }
        val newRevision = current.annotationRevision + 1
        annotations[transactionId] =
            current.copy(
                tagIds = tagIds,
                merchantId = merchantId,
                annotationRevision = newRevision,
                retainedTagIds = tagIds,
                retainedMerchantId = merchantId,
                originalAmountInfo = originalAmountInfo,
            )
        onWriteSuccess()
        return DarkAnnotationUpdateOutcome.Accepted(newRevision)
    }

    override suspend fun filterByTagMerchant(
        condition: TagMerchantFilterCondition,
        pageSize: Int,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult {
        if (!filterAvailable) {
            return DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
        }
        return filterResponder?.invoke(condition, pageSize, cursor)
            ?: DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    }

    override suspend fun filterBySearchCondition(
        condition: SearchCondition,
        pageSize: Int,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult {
        combinedFilterCalls += Triple(condition, pageSize, cursor)
        if (!filterAvailable) {
            return DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
        }
        combinedFilterResponder?.let { return it(condition, pageSize, cursor) }
        val tagCondition =
            TagMerchantFilterCondition(
                tagIds = condition.tagIds,
                tagMatch = condition.tagMatch,
                merchantId = condition.merchantFilterId,
            )
        return filterResponder?.invoke(tagCondition, pageSize, cursor)
            ?: DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    }

    override suspend fun loadMerchantMonthlyAccumulation(
        merchantId: MerchantId,
        month: YearMonth,
    ): DarkMerchantMonthlyAccumulationResult =
        accumulationResponder?.invoke(merchantId, month)
            ?: DarkMerchantMonthlyAccumulationResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )

    private fun itemsOf(kind: CatalogItemKind): List<DarkTagMerchantItem> = if (kind == CatalogItemKind.TAG) currentCatalog.tags else currentCatalog.merchants

    private fun resolveKind(id: String): CatalogItemKind? =
        when {
            currentCatalog.tags.any { it.id == id } -> CatalogItemKind.TAG
            currentCatalog.merchants.any { it.id == id } -> CatalogItemKind.MERCHANT
            else -> null
        }

    private fun replaceItems(
        kind: CatalogItemKind,
        items: List<DarkTagMerchantItem>,
    ) {
        currentCatalog =
            if (kind == CatalogItemKind.TAG) {
                currentCatalog.copy(tags = items, catalogItemVersion = currentCatalog.catalogItemVersion + 1)
            } else {
                currentCatalog.copy(merchants = items, catalogItemVersion = currentCatalog.catalogItemVersion + 1)
            }
    }

    private fun replaceItem(
        kind: CatalogItemKind,
        item: DarkTagMerchantItem,
    ) {
        replaceItems(kind, itemsOf(kind).map { if (it.id == item.id) item else it })
    }

    private fun rejected(code: TagMerchantFailureCode): DarkTagMerchantCommandOutcome = DarkTagMerchantCommandOutcome.Rejected(code, tagMerchantFailureMessage(code))

    private fun conflict(code: TagMerchantFailureCode): DarkTagMerchantCommandOutcome = DarkTagMerchantCommandOutcome.Conflict(code, tagMerchantFailureMessage(code))

    private fun unavailableCatalogCommand(): DarkTagMerchantCommandOutcome = DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
}
