package com.unifiedledger.ui.shell

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.MerchantMonthlyAccumulationResult
import com.unifiedledger.application.TagMerchantCommandResult
import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantFilterReadResult
import com.unifiedledger.application.TransactionAnnotationResult
import com.unifiedledger.application.foldTagMerchantGroups
import com.unifiedledger.application.sortTagMerchantFilterEntriesForDisplay
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CatalogViolation
import com.unifiedledger.domain.Counterparty
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CounterpartyViolation
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MAX_ANNOTATION_TAGS
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.tagMerchantFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth

/*
 * Feature #4 (Tags / Merchants / Counterparty) shared-UI gateway surface. Every operation runs
 * through the operation lease on the IO dispatcher, captures the lease generation, rethrows
 * CancellationException untouched and calls onWriteSuccess() after an accepted write. The UI
 * controllers depend only on the clean models below, so they are exercised by commonTest without a
 * database or Compose harness.
 */

internal const val DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE = "暂时读不到标签与商家目录，请稍后再试"

/** Mandatory disclosure carried by every merchant monthly accumulation projection. */
internal const val DARK_MERCHANT_ACCUMULATION_DISCLOSURE: String = "不含特殊消费"

data class DarkTagMerchantItem(
    val kind: CatalogItemKind,
    val id: String,
    val name: String,
    val active: Boolean,
    val tombstoned: Boolean,
    val revision: Long,
)

data class DarkCounterpartyItem(
    val id: CounterpartyId,
    val name: String,
    val active: Boolean,
)

data class DarkTagMerchantCatalog(
    val tags: List<DarkTagMerchantItem>,
    val merchants: List<DarkTagMerchantItem>,
    val counterparties: List<DarkCounterpartyItem>,
    val catalogItemVersion: Long,
)

sealed interface DarkTagMerchantCatalogResult {
    data class Loaded(
        val catalog: DarkTagMerchantCatalog,
    ) : DarkTagMerchantCatalogResult

    data class Unavailable(
        val message: String,
    ) : DarkTagMerchantCatalogResult
}

sealed interface DarkTagMerchantCommandOutcome {
    data object Accepted : DarkTagMerchantCommandOutcome

    data object NoChange : DarkTagMerchantCommandOutcome

    data class Rejected(
        val failureCode: TagMerchantFailureCode,
        val message: String,
    ) : DarkTagMerchantCommandOutcome

    data class Conflict(
        val failureCode: TagMerchantFailureCode,
        val message: String,
    ) : DarkTagMerchantCommandOutcome

    data class Unavailable(
        val message: String,
    ) : DarkTagMerchantCommandOutcome
}

sealed interface DarkCounterpartyCommandOutcome {
    data class Accepted(
        val counterparty: DarkCounterpartyItem? = null,
    ) : DarkCounterpartyCommandOutcome

    data class NoChange(
        val counterparty: DarkCounterpartyItem? = null,
    ) : DarkCounterpartyCommandOutcome

    data class Rejected(
        val message: String,
    ) : DarkCounterpartyCommandOutcome

    data class Unavailable(
        val message: String,
    ) : DarkCounterpartyCommandOutcome
}

data class DarkTransactionAnnotation(
    val transactionId: TransactionId,
    val tagIds: Set<TagId>,
    val merchantId: MerchantId?,
    val annotationRevision: Long,
    val currentVersionId: TransactionVersionId,
    val retainedTagIds: Set<TagId>,
    val retainedMerchantId: MerchantId?,
)

sealed interface DarkTransactionAnnotationResult {
    data class Loaded(
        val annotation: DarkTransactionAnnotation,
    ) : DarkTransactionAnnotationResult

    data class Unavailable(
        val message: String,
    ) : DarkTransactionAnnotationResult
}

sealed interface DarkAnnotationUpdateOutcome {
    data class Accepted(
        val newAnnotationRevision: Long,
    ) : DarkAnnotationUpdateOutcome

    data class NoChange(
        val newAnnotationRevision: Long,
    ) : DarkAnnotationUpdateOutcome

    data class Rejected(
        val failureCode: AnnotationFailureCode,
        val message: String,
    ) : DarkAnnotationUpdateOutcome

    data class Conflict(
        val failureCode: AnnotationFailureCode,
        val message: String,
    ) : DarkAnnotationUpdateOutcome

    data class Unavailable(
        val message: String,
    ) : DarkAnnotationUpdateOutcome
}

data class DarkTagMerchantFilterEntry(
    val row: LedgerEntryRow,
    val tagIds: List<TagId>,
    val merchantId: MerchantId?,
)

data class DarkTagMerchantFilterPage(
    val catalogItemVersion: Long,
    val entries: List<DarkTagMerchantFilterEntry>,
    val hasMore: Boolean,
    val nextCursor: TagMerchantFilterCursor?,
    /** Per-tag ordinary net expense groups; groups overlap and are never additive. */
    val tagGroupTotals: Map<TagId, Map<CurrencyUnit, Long>>,
)

sealed interface DarkTagMerchantFilterResult {
    data class Loaded(
        val page: DarkTagMerchantFilterPage,
    ) : DarkTagMerchantFilterResult

    data class Failed(
        val failureCode: TagMerchantFilterFailureCode,
        val message: String,
    ) : DarkTagMerchantFilterResult
}

data class DarkMerchantMonthlyAccumulation(
    val merchantId: MerchantId,
    val month: YearMonth,
    val netExpenseByCurrency: Map<CurrencyUnit, Long>,
    val transactionCount: Int,
    val disclosure: String = DARK_MERCHANT_ACCUMULATION_DISCLOSURE,
)

sealed interface DarkMerchantMonthlyAccumulationResult {
    data class Loaded(
        val accumulation: DarkMerchantMonthlyAccumulation,
    ) : DarkMerchantMonthlyAccumulationResult

    data class Failed(
        val failureCode: TagMerchantFilterFailureCode,
        val message: String,
    ) : DarkMerchantMonthlyAccumulationResult
}

/** Record of one annotation update request, including the retained association passed through. */
data class DarkAnnotationUpdateRequest(
    val transactionId: TransactionId,
    val tagIds: Set<TagId>,
    val merchantId: MerchantId?,
    val expectedAnnotationRevision: Long,
    val expectedCurrentVersionId: TransactionVersionId,
    val retainedTagIds: Set<TagId>,
    val retainedMerchantId: MerchantId?,
)

interface DarkTagMerchantGateway {
    val catalogAvailable: Boolean

    val annotationAvailable: Boolean

    val counterpartyAvailable: Boolean

    val filterAvailable: Boolean

    suspend fun loadCatalog(): DarkTagMerchantCatalogResult

    suspend fun createCatalogItem(
        kind: CatalogItemKind,
        name: String,
    ): DarkTagMerchantCommandOutcome

    suspend fun renameCatalogItem(
        id: String,
        name: String,
        expectedRevision: Long,
        kind: CatalogItemKind? = null,
    ): DarkTagMerchantCommandOutcome

    suspend fun setCatalogItemActive(
        id: String,
        active: Boolean,
        expectedRevision: Long,
        kind: CatalogItemKind? = null,
    ): DarkTagMerchantCommandOutcome

    suspend fun deleteCatalogItem(
        id: String,
        expectedRevision: Long,
        kind: CatalogItemKind? = null,
    ): DarkTagMerchantCommandOutcome

    suspend fun createCounterparty(name: String): DarkCounterpartyCommandOutcome

    suspend fun renameCounterparty(
        id: CounterpartyId,
        name: String,
    ): DarkCounterpartyCommandOutcome

    suspend fun setCounterpartyActive(
        id: CounterpartyId,
        active: Boolean,
    ): DarkCounterpartyCommandOutcome

    suspend fun loadTransactionAnnotation(transactionId: TransactionId): DarkTransactionAnnotationResult

    suspend fun updateTransactionAnnotation(
        transactionId: TransactionId,
        tagIds: Set<TagId>,
        merchantId: MerchantId?,
        expectedAnnotationRevision: Long,
        expectedCurrentVersionId: TransactionVersionId,
        retainedTagIds: Set<TagId> = emptySet(),
        retainedMerchantId: MerchantId? = null,
    ): DarkAnnotationUpdateOutcome

    suspend fun filterByTagMerchant(
        condition: TagMerchantFilterCondition,
        pageSize: Int = 20,
        cursor: TagMerchantFilterCursor? = null,
    ): DarkTagMerchantFilterResult

    suspend fun loadMerchantMonthlyAccumulation(
        merchantId: MerchantId,
        month: YearMonth,
    ): DarkMerchantMonthlyAccumulationResult
}

internal fun darkTagMerchantCommandOutcome(result: TagMerchantCommandResult): DarkTagMerchantCommandOutcome =
    when (result) {
        is TagMerchantCommandResult.Accepted -> DarkTagMerchantCommandOutcome.Accepted
        is TagMerchantCommandResult.NoChange -> DarkTagMerchantCommandOutcome.NoChange
        is TagMerchantCommandResult.Rejected ->
            DarkTagMerchantCommandOutcome.Rejected(result.failureCode, tagMerchantFailureMessage(result.failureCode))
        is TagMerchantCommandResult.Conflict ->
            DarkTagMerchantCommandOutcome.Conflict(result.failureCode, tagMerchantFailureMessage(result.failureCode))
    }

internal fun darkCounterpartyItem(counterparty: Counterparty): DarkCounterpartyItem = DarkCounterpartyItem(id = counterparty.id, name = counterparty.name, active = counterparty.active)

internal fun darkCounterpartyViolationMessage(violation: DomainViolation): String =
    when (violation) {
        CatalogViolation.CatalogNameEmpty -> "名称不能为空"
        CatalogViolation.CatalogNameTooLong -> "名称过长（最多 64 个字符）"
        CatalogViolation.CatalogNameInvalid -> "名称包含不可用字符"
        CatalogViolation.CatalogNameConflict -> "名称已存在，请换一个"
        CounterpartyViolation.CounterpartyNotFound -> "往来对象不存在，请刷新"
        CounterpartyViolation.CounterpartyInactive -> "往来对象已停用"
        else -> "操作未生效，请刷新后重试"
    }

internal fun darkCounterpartyCommandOutcome(result: CounterpartyCommandResult): DarkCounterpartyCommandOutcome =
    when (result) {
        is CounterpartyCommandResult.Created -> DarkCounterpartyCommandOutcome.Accepted(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.Renamed -> DarkCounterpartyCommandOutcome.Accepted(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.ActiveChanged -> DarkCounterpartyCommandOutcome.Accepted(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.NoChange -> DarkCounterpartyCommandOutcome.NoChange(darkCounterpartyItem(result.counterparty))
        is CounterpartyCommandResult.Rejected ->
            DarkCounterpartyCommandOutcome.Rejected(darkCounterpartyViolationMessage(result.violation))
    }

internal fun darkAnnotationFailureMessage(code: AnnotationFailureCode): String =
    when (code) {
        AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT -> "该交易的标签/商家已被修改，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT -> "该交易金额或分录已变更，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_VOIDED_TRANSACTION -> "已作废的交易不能修改标签或商家"
        AnnotationFailureCode.ANNOTATION_TOO_MANY_TAGS -> "标签最多 $MAX_ANNOTATION_TAGS 个"
        AnnotationFailureCode.ANNOTATION_UNKNOWN_TAG -> "所选标签不存在，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_TAG_NOT_SELECTABLE -> "所选标签已停用或已删除，请重新选择"
        AnnotationFailureCode.ANNOTATION_TAG_CROSS_LEDGER -> "标签不属于当前账本"
        AnnotationFailureCode.ANNOTATION_UNKNOWN_MERCHANT -> "所选商家不存在，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_MERCHANT_NOT_SELECTABLE -> "所选商家已停用或已删除，请重新选择"
        AnnotationFailureCode.ANNOTATION_MERCHANT_CROSS_LEDGER -> "商家不属于当前账本"
        AnnotationFailureCode.REQUEST_IDENTITY_CONFLICT -> "请求与已有记录不一致，请刷新后重试"
        AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION -> "保存未生效，请刷新后重试"
    }

internal fun darkAnnotationUpdateOutcome(result: TransactionAnnotationResult): DarkAnnotationUpdateOutcome =
    when (result) {
        is TransactionAnnotationResult.Accepted ->
            DarkAnnotationUpdateOutcome.Accepted(result.receipt.newAnnotationRevision)
        is TransactionAnnotationResult.NoChange ->
            DarkAnnotationUpdateOutcome.NoChange(result.receipt.newAnnotationRevision)
        is TransactionAnnotationResult.Rejected ->
            DarkAnnotationUpdateOutcome.Rejected(result.failureCode, darkAnnotationFailureMessage(result.failureCode))
        is TransactionAnnotationResult.Conflict ->
            DarkAnnotationUpdateOutcome.Conflict(result.failureCode, darkAnnotationFailureMessage(result.failureCode))
    }

internal fun darkTagMerchantFilterFailureMessage(code: TagMerchantFilterFailureCode): String =
    when (code) {
        TagMerchantFilterFailureCode.FILTER_UNAVAILABLE -> "暂时无法读取数据，请稍后再试"
        TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION -> "消费统计尚未就绪，暂时无法读取"
        TagMerchantFilterFailureCode.FILTER_CATALOG_GENERATION_MISMATCH -> "目录已变化，请刷新后重试"
        TagMerchantFilterFailureCode.FILTER_BAD_CATALOG -> "目录数据异常，暂时无法读取"
    }

internal fun darkTagMerchantFilterResultFromRead(
    result: TagMerchantFilterReadResult,
    selectedTagIds: Set<TagId>,
    ledgerId: LedgerId,
): DarkTagMerchantFilterResult =
    when (result) {
        is TagMerchantFilterReadResult.Failed ->
            DarkTagMerchantFilterResult.Failed(
                result.failureCode,
                darkTagMerchantFilterFailureMessage(result.failureCode),
            )
        is TagMerchantFilterReadResult.Success -> {
            val sorted = sortTagMerchantFilterEntriesForDisplay(result.page.entries)
            try {
                val groups = foldTagMerchantGroups(sorted, selectedTagIds, ledgerId, result.page.catalog)
                DarkTagMerchantFilterResult.Loaded(
                    DarkTagMerchantFilterPage(
                        catalogItemVersion = result.page.catalogItemVersion,
                        entries = sorted.map { DarkTagMerchantFilterEntry(it.row, it.tagIds, it.merchantId) },
                        hasMore = result.page.hasMore,
                        nextCursor = result.page.nextCursor,
                        tagGroupTotals = groups,
                    ),
                )
            } catch (failure: IllegalStateException) {
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_BAD_CATALOG,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG),
                )
            } catch (failure: ArithmeticException) {
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_BAD_CATALOG,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG),
                )
            }
        }
    }

internal fun darkMerchantMonthlyAccumulationResult(
    merchantId: MerchantId,
    month: YearMonth,
    result: MerchantMonthlyAccumulationResult,
): DarkMerchantMonthlyAccumulationResult =
    when (result) {
        is MerchantMonthlyAccumulationResult.Success ->
            DarkMerchantMonthlyAccumulationResult.Loaded(
                DarkMerchantMonthlyAccumulation(
                    merchantId = merchantId,
                    month = month,
                    netExpenseByCurrency = result.netExpenseByCurrency,
                    transactionCount = result.transactionCount,
                    disclosure = DARK_MERCHANT_ACCUMULATION_DISCLOSURE,
                ),
            )
        is MerchantMonthlyAccumulationResult.Failed ->
            DarkMerchantMonthlyAccumulationResult.Failed(
                result.failureCode,
                darkTagMerchantFilterFailureMessage(result.failureCode),
            )
    }

class LedgerLeaseDarkTagMerchantGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkTagMerchantGateway {
    override val catalogAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.tagMerchantCatalogReader != null && facade.executeTagMerchantCommand != null
            } == true

    override val annotationAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.transactionAnnotationReader != null && facade.updateTransactionAnnotation != null
            } == true

    override val counterpartyAvailable: Boolean
        get() = leaseScope.probe { facade -> facade.counterpartyCommands != null } == true

    override val filterAvailable: Boolean
        get() = leaseScope.probe { facade -> facade.queryTagMerchantFilterPage != null } == true

    override suspend fun loadCatalog(): DarkTagMerchantCatalogResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTagMerchantCatalogResult.Unavailable(NOT_READY_MESSAGE)
                            } else {
                                loadCatalogInLease(facade)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkTagMerchantCatalogResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            }
        }

    override suspend fun createCatalogItem(
        kind: CatalogItemKind,
        name: String,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            val command =
                facade.executeTagMerchantCommand
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
            darkTagMerchantCommandOutcome(command.createItem(facade.ledgerId, kind, name, expectedRevision = 0L))
        }

    override suspend fun renameCatalogItem(
        id: String,
        name: String,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            val command =
                facade.executeTagMerchantCommand
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
            val resolvedKind =
                kind ?: resolveCatalogKind(facade, id)
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Rejected(
                        TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND,
                        tagMerchantFailureMessage(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND),
                    )
            darkTagMerchantCommandOutcome(command.renameItem(facade.ledgerId, resolvedKind, id, name, expectedRevision))
        }

    override suspend fun setCatalogItemActive(
        id: String,
        active: Boolean,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            val command =
                facade.executeTagMerchantCommand
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
            val resolvedKind =
                kind ?: resolveCatalogKind(facade, id)
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Rejected(
                        TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND,
                        tagMerchantFailureMessage(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND),
                    )
            darkTagMerchantCommandOutcome(
                command.setItemActive(facade.ledgerId, resolvedKind, id, active, expectedRevision),
            )
        }

    override suspend fun deleteCatalogItem(
        id: String,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            val command =
                facade.executeTagMerchantCommand
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
            val resolvedKind =
                kind ?: resolveCatalogKind(facade, id)
                    ?: return@runCatalogCommand DarkTagMerchantCommandOutcome.Rejected(
                        TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND,
                        tagMerchantFailureMessage(TagMerchantFailureCode.TAG_MERCHANT_NOT_FOUND),
                    )
            darkTagMerchantCommandOutcome(command.deleteItem(facade.ledgerId, resolvedKind, id, expectedRevision))
        }

    override suspend fun createCounterparty(name: String): DarkCounterpartyCommandOutcome =
        runCounterpartyCommand { facade ->
            val commands =
                facade.counterpartyCommands
                    ?: return@runCounterpartyCommand DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
            darkCounterpartyCommandOutcome(commands.create.execute(facade.ledgerId, name))
        }

    override suspend fun renameCounterparty(
        id: CounterpartyId,
        name: String,
    ): DarkCounterpartyCommandOutcome =
        runCounterpartyCommand { facade ->
            val commands =
                facade.counterpartyCommands
                    ?: return@runCounterpartyCommand DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
            darkCounterpartyCommandOutcome(commands.rename.execute(facade.ledgerId, id, name))
        }

    override suspend fun setCounterpartyActive(
        id: CounterpartyId,
        active: Boolean,
    ): DarkCounterpartyCommandOutcome =
        runCounterpartyCommand { facade ->
            val commands =
                facade.counterpartyCommands
                    ?: return@runCounterpartyCommand DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
            darkCounterpartyCommandOutcome(commands.setActive.execute(facade.ledgerId, id, active))
        }

    override suspend fun loadTransactionAnnotation(transactionId: TransactionId): DarkTransactionAnnotationResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTransactionAnnotationResult.Unavailable(NOT_READY_MESSAGE)
                            } else {
                                val reader =
                                    facade.transactionAnnotationReader
                                        ?: return@leasedCurrentGraphRead DarkTransactionAnnotationResult.Unavailable(
                                            "当前暂不支持修改标签与商家",
                                        )
                                val snapshot =
                                    reader.load(facade.ledgerId, transactionId)
                                        ?: return@leasedCurrentGraphRead DarkTransactionAnnotationResult.Unavailable(
                                            "交易不存在或无法读取标签与商家",
                                        )
                                DarkTransactionAnnotationResult.Loaded(
                                    DarkTransactionAnnotation(
                                        transactionId = transactionId,
                                        tagIds = snapshot.tagIds.toSet(),
                                        merchantId = snapshot.merchantId,
                                        annotationRevision = snapshot.currentAnnotationRevision,
                                        currentVersionId = snapshot.currentVersionId,
                                        retainedTagIds = snapshot.tagIds.toSet(),
                                        retainedMerchantId = snapshot.merchantId,
                                    ),
                                )
                            }
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkTransactionAnnotationResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTransactionAnnotationResult.Unavailable("读取标签与商家失败，请稍后再试")
            }
        }

    override suspend fun updateTransactionAnnotation(
        transactionId: TransactionId,
        tagIds: Set<TagId>,
        merchantId: MerchantId?,
        expectedAnnotationRevision: Long,
        expectedCurrentVersionId: TransactionVersionId,
        retainedTagIds: Set<TagId>,
        retainedMerchantId: MerchantId?,
    ): DarkAnnotationUpdateOutcome {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraphRead { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkAnnotationUpdateOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    val command =
                                        facade.updateTransactionAnnotation
                                            ?: return@leasedCurrentGraphRead DarkAnnotationUpdateOutcome.Unavailable(
                                                "当前暂不支持修改标签与商家",
                                            )
                                    darkAnnotationUpdateOutcome(
                                        command.update(
                                            ledgerId = facade.ledgerId,
                                            transactionId = transactionId,
                                            tagIds = tagIds.toList(),
                                            merchantId = merchantId,
                                            expectedAnnotationRevision = expectedAnnotationRevision,
                                            expectedCurrentVersionId = expectedCurrentVersionId,
                                            retainedTagIds = retainedTagIds,
                                            retainedMerchantId = retainedMerchantId,
                                        ),
                                    )
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkAnnotationUpdateOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkAnnotationUpdateOutcome.Unavailable("保存标签与商家失败，请稍后再试")
            }
        if (result is DarkAnnotationUpdateOutcome.Accepted || result is DarkAnnotationUpdateOutcome.NoChange) {
            onWriteSuccess()
        }
        return result
    }

    override suspend fun filterByTagMerchant(
        condition: TagMerchantFilterCondition,
        pageSize: Int,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTagMerchantFilterResult.Failed(
                                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                )
                            } else {
                                val query =
                                    facade.queryTagMerchantFilterPage
                                        ?: return@leasedCurrentGraphRead DarkTagMerchantFilterResult.Failed(
                                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                        )
                                val expectedVersion =
                                    facade.tagMerchantExpectedCatalogItemVersion()
                                        ?: return@leasedCurrentGraphRead DarkTagMerchantFilterResult.Failed(
                                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                        )
                                val read =
                                    query.query(
                                        ledgerId = facade.ledgerId,
                                        condition = condition,
                                        expectedCatalogItemVersion = expectedVersion,
                                        pageSize = pageSize,
                                        cursor = cursor,
                                    )
                                darkTagMerchantFilterResultFromRead(read, condition.tagIds, facade.ledgerId)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady ->
                        DarkTagMerchantFilterResult.Failed(
                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                )
            }
        }

    override suspend fun loadMerchantMonthlyAccumulation(
        merchantId: MerchantId,
        month: YearMonth,
    ): DarkMerchantMonthlyAccumulationResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkMerchantMonthlyAccumulationResult.Failed(
                                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                )
                            } else {
                                val query =
                                    facade.queryMerchantAccumulation
                                        ?: return@leasedCurrentGraphRead DarkMerchantMonthlyAccumulationResult.Failed(
                                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                        )
                                val expectedVersion =
                                    facade.tagMerchantExpectedCatalogItemVersion()
                                        ?: return@leasedCurrentGraphRead DarkMerchantMonthlyAccumulationResult.Failed(
                                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                        )
                                darkMerchantMonthlyAccumulationResult(
                                    merchantId,
                                    month,
                                    query.query(facade.ledgerId, merchantId, month, expectedVersion),
                                )
                            }
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady ->
                        DarkMerchantMonthlyAccumulationResult.Failed(
                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkMerchantMonthlyAccumulationResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                )
            }
        }

    private fun loadCatalogInLease(facade: com.unifiedledger.ui.P503LedgerFacade): DarkTagMerchantCatalogResult {
        val reader = facade.tagMerchantCatalogReader?.invoke()
        val authority =
            if (reader != null) {
                reader.load(facade.ledgerId)
                    ?: return DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            } else {
                null
            }
        val counterparties = facade.counterpartyCommands?.list(facade.ledgerId).orEmpty()
        val tags =
            authority
                ?.tags
                .orEmpty()
                .filter { it.kind == CatalogItemKind.TAG }
                .map { DarkTagMerchantItem(it.kind, it.id, it.name, it.active, it.tombstoned, it.revision) }
        val merchants =
            authority
                ?.merchants
                .orEmpty()
                .filter { it.kind == CatalogItemKind.MERCHANT }
                .map { DarkTagMerchantItem(it.kind, it.id, it.name, it.active, it.tombstoned, it.revision) }
        return DarkTagMerchantCatalogResult.Loaded(
            DarkTagMerchantCatalog(
                tags = tags,
                merchants = merchants,
                counterparties = counterparties.map(::darkCounterpartyItem),
                catalogItemVersion = authority?.catalogItemVersion ?: 0L,
            ),
        )
    }

    private fun resolveCatalogKind(
        facade: com.unifiedledger.ui.P503LedgerFacade,
        id: String,
    ): CatalogItemKind? {
        val authority = facade.tagMerchantCatalogReader?.invoke()?.load(facade.ledgerId) ?: return null
        return when {
            authority.tags.any { it.id == id } -> CatalogItemKind.TAG
            authority.merchants.any { it.id == id } -> CatalogItemKind.MERCHANT
            else -> null
        }
    }

    private suspend fun runCatalogCommand(
        block: (com.unifiedledger.ui.P503LedgerFacade) -> DarkTagMerchantCommandOutcome,
    ): DarkTagMerchantCommandOutcome {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraphRead { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkTagMerchantCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    block(facade)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkTagMerchantCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCommandOutcome.Unavailable("操作未生效，请稍后再试")
            }
        if (
            result is DarkTagMerchantCommandOutcome.Accepted ||
            result is DarkTagMerchantCommandOutcome.NoChange
        ) {
            onWriteSuccess()
        }
        return result
    }

    private suspend fun runCounterpartyCommand(
        block: (com.unifiedledger.ui.P503LedgerFacade) -> DarkCounterpartyCommandOutcome,
    ): DarkCounterpartyCommandOutcome {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraphRead { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkCounterpartyCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    block(facade)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkCounterpartyCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCounterpartyCommandOutcome.Unavailable("操作未生效，请稍后再试")
            }
        if (result is DarkCounterpartyCommandOutcome.Accepted) onWriteSuccess()
        return result
    }
}

/**
 * In-memory gateway for commonTest and previews. It mirrors the production CAS, tombstone and
 * inactive-retention rules closely enough to drive every controller transition without a database.
 */
class FakeDarkTagMerchantGateway(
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
                tagIds = tagIds.toList(),
                merchantId = merchantId,
                annotationRevision = newRevision,
                retainedTagIds = tagIds,
                retainedMerchantId = merchantId,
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
