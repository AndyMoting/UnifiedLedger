package com.unifiedledger.ui.shell

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterEntry
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import kotlinx.datetime.YearMonth

data class DarkTagMerchantFilterEntry(
    val row: LedgerEntryRow,
    val tagIds: List<TagId>,
    val merchantId: MerchantId?,
    /** The full projected display item (amount/category/currency) built in the same lease. */
    val searchItem: DarkSearchResultItem? = null,
) {
    /** Alias exposing the projected item under a result-oriented name. */
    val projectedItem: DarkSearchResultItem?
        get() = searchItem
}

data class DarkTagMerchantFilterPage(
    val catalogItemVersion: Long,
    val entries: List<DarkTagMerchantFilterEntry>,
    val hasMore: Boolean,
    val nextCursor: TagMerchantFilterCursor?,
    /** Per-tag ordinary net expense groups; groups overlap and are never additive. */
    val tagGroupTotals: Map<TagId, Map<CurrencyUnit, Long>>,
    /**
     * The authoritative count of the whole filtered population reported by the read query, never
     * the size of this paginated page. `null` when the read path could not supply it.
     */
    val totalCount: Long? = null,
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

internal sealed interface DarkTagMerchantAnnotatedEntriesResult {
    data class Loaded(
        val entries: List<TagMerchantFilterEntry>,
    ) : DarkTagMerchantAnnotatedEntriesResult

    data class Failed(
        val message: String,
    ) : DarkTagMerchantAnnotatedEntriesResult
}
