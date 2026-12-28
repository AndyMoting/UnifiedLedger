package com.unifiedledger.ui.shell

import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlinx.datetime.YearMonth

/*
 * Feature #4 (Tags / Merchants / Counterparty) shared-UI gateway surface. Every operation runs
 * through the operation lease on the IO dispatcher, captures the lease generation, rethrows
 * CancellationException untouched and calls onWriteSuccess() after an accepted write. The UI
 * controllers depend only on the clean models below, so they are exercised by commonTest without a
 * database or Compose harness.
 */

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
        originalAmountInfo: OriginalAmountInfo? = null,
    ): DarkAnnotationUpdateOutcome

    suspend fun filterByTagMerchant(
        condition: TagMerchantFilterCondition,
        pageSize: Int = 20,
        cursor: TagMerchantFilterCursor? = null,
    ): DarkTagMerchantFilterResult

    /**
     * Combined AND search over the full [SearchCondition] (keyword + mandatory time window + tag ids
     * + merchant id). The list, pagination, summary and tag-group totals come from this one read so
     * they describe the exact same filtered population. Implementations that cannot honour the
     * keyword/window legs fail closed instead of silently dropping them.
     */
    suspend fun filterBySearchCondition(
        condition: SearchCondition,
        pageSize: Int = 20,
        cursor: TagMerchantFilterCursor? = null,
    ): DarkTagMerchantFilterResult =
        DarkTagMerchantFilterResult.Failed(
            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
        )

    suspend fun loadMerchantMonthlyAccumulation(
        merchantId: MerchantId,
        month: YearMonth,
    ): DarkMerchantMonthlyAccumulationResult
}
