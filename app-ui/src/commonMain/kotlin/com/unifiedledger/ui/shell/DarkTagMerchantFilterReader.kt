package com.unifiedledger.ui.shell

import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantFilterReadResult
import com.unifiedledger.ui.P503LedgerFacade

internal fun filterByTagMerchantInLease(
    facade: P503LedgerFacade,
    condition: TagMerchantFilterCondition,
    pageSize: Int,
    cursor: TagMerchantFilterCursor?,
): DarkTagMerchantFilterResult {
    val query =
        facade.queryTagMerchantFilterPage
            ?: return DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    val expectedVersion =
        facade.tagMerchantExpectedCatalogItemVersion()
            ?: return DarkTagMerchantFilterResult.Failed(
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
    val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
    return darkTagMerchantFilterResultFromRead(read, condition.tagIds, facade.ledgerId) { entry ->
        val pageCatalog = (read as? TagMerchantFilterReadResult.Success)?.page?.catalog
        darkSearchResultItem(entry.row, snapshot, pageCatalog)
    }
}
