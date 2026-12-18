package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchReadResult
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.P8_SEARCH_SUMMARY_SEPARATOR
import com.unifiedledger.ui.SearchWindowChoice
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.flowRowHeaderText
import com.unifiedledger.ui.searchFailureText
import com.unifiedledger.ui.searchWindowOf
import com.unifiedledger.ui.searchWindowSummaryLabel

internal const val DARK_SEARCH_UNAVAILABLE_MESSAGE = "搜索读取失败。"
internal const val DARK_SEARCH_UNWIRED_MESSAGE = "当前暂不支持搜索账目"

data class DarkSearchResultItem(
    val transactionId: TransactionId,
    val headerText: String,
    val kindLabel: String,
    val statisticsText: String,
    val categoryBadges: List<String>,
    val remainingBadgesText: String?,
    val hasUnclassified: Boolean,
    val amountLines: List<DarkLedgerAmountLine>,
    val amountAbsenceText: String?,
)

data class DarkSearchPageData(
    val items: List<DarkSearchResultItem>,
    val totalCount: Long,
    val hasMore: Boolean,
    val nextCursor: TagMerchantFilterCursor?,
)

sealed interface DarkSearchPageResult {
    data class Loaded(
        val data: DarkSearchPageData,
    ) : DarkSearchPageResult

    data class Unavailable(
        val message: String,
    ) : DarkSearchPageResult
}

internal fun darkSearchResultItem(
    row: LedgerEntryRow,
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
): DarkSearchResultItem {
    val entry = darkLedgerEntryItem(row, snapshot, catalog)
    return DarkSearchResultItem(
        transactionId = row.transactionId,
        headerText = flowRowHeaderText(UiPresentationProfile.ANDROID, row),
        kindLabel = entry.kindLabel,
        statisticsText = entry.statisticsText,
        categoryBadges = entry.categoryBadges,
        remainingBadgesText = entry.remainingBadgesText,
        hasUnclassified = entry.hasUnclassified,
        amountLines = entry.amountLines,
        amountAbsenceText = entry.amountAbsenceText,
    )
}

internal fun darkSearchPageResultFrom(
    result: SearchReadResult,
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
): DarkSearchPageResult =
    when (result) {
        is SearchReadResult.Success -> {
            val page = result.page
            DarkSearchPageResult.Loaded(
                DarkSearchPageData(
                    items = page.entries.map { row -> darkSearchResultItem(row, snapshot, catalog) },
                    totalCount = page.totalCount,
                    hasMore = page.hasMore,
                    nextCursor = page.nextCursor,
                ),
            )
        }
        is SearchReadResult.Failed -> DarkSearchPageResult.Unavailable(searchFailureText(result.failureCode))
    }

internal fun darkSearchCondition(
    keyword: String,
    windowChoice: SearchWindowChoice,
    customStartText: String,
    customEndText: String,
): SearchCondition? {
    val window = searchWindowOf(windowChoice, customStartText, customEndText) ?: return null
    return SearchCondition(keyword = keyword.trim(), window = window)
}

internal fun darkSearchFilterSummary(
    keyword: String,
    windowChoice: SearchWindowChoice,
    customStartText: String,
    customEndText: String,
): String {
    val parts = mutableListOf(searchWindowSummaryLabel(windowChoice, customStartText, customEndText))
    val trimmed = keyword.trim()
    if (trimmed.isNotEmpty()) parts += "关键词「$trimmed」"
    return parts.joinToString(P8_SEARCH_SUMMARY_SEPARATOR)
}
