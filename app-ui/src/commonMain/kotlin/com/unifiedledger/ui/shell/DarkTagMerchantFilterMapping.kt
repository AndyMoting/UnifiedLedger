package com.unifiedledger.ui.shell

import com.unifiedledger.application.SearchFailureCode
import com.unifiedledger.application.TagMerchantFilterEntry
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantFilterReadResult
import com.unifiedledger.application.foldTagMerchantGroups
import com.unifiedledger.application.sortTagMerchantFilterEntriesForDisplay
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TagId

internal fun darkTagMerchantFilterFailureMessage(code: TagMerchantFilterFailureCode): String =
    when (code) {
        TagMerchantFilterFailureCode.FILTER_UNAVAILABLE -> "暂时无法读取数据，请稍后再试"
        TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION -> "消费统计还没准备好，稍后再试"
        TagMerchantFilterFailureCode.FILTER_CATALOG_GENERATION_MISMATCH -> "目录已变化，请刷新后重试"
        TagMerchantFilterFailureCode.FILTER_BAD_CATALOG -> "目录数据不一致，暂时无法读取"
    }

internal fun darkTagMerchantFilterFailureCodeForSearch(code: SearchFailureCode): TagMerchantFilterFailureCode =
    when (code) {
        SearchFailureCode.SEARCH_MISSING_PROJECTION -> TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION
        SearchFailureCode.SEARCH_BAD_CATALOG -> TagMerchantFilterFailureCode.FILTER_BAD_CATALOG
        SearchFailureCode.SEARCH_UNAVAILABLE,
        SearchFailureCode.SEARCH_INVALID_WINDOW,
        -> TagMerchantFilterFailureCode.FILTER_UNAVAILABLE
    }

internal fun darkTagMerchantFilterResultFromRead(
    result: TagMerchantFilterReadResult,
    selectedTagIds: Set<TagId>,
    ledgerId: LedgerId,
    totalCount: Long? = null,
    projectEntry: (TagMerchantFilterEntry) -> DarkSearchResultItem? = { null },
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
                        entries =
                            sorted.map { entry ->
                                DarkTagMerchantFilterEntry(
                                    row = entry.row,
                                    tagIds = entry.tagIds,
                                    merchantId = entry.merchantId,
                                    searchItem = projectEntry(entry),
                                )
                            },
                        hasMore = result.page.hasMore,
                        nextCursor = result.page.nextCursor,
                        tagGroupTotals = groups,
                        totalCount = totalCount,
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
