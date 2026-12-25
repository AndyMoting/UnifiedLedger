package com.unifiedledger.ui.shell

import com.unifiedledger.application.P802_SEARCH_PAGE_SIZE
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade

internal fun loadSearchPageInLease(
    leaseScope: LedgerLeaseScope,
    facade: P503LedgerFacade,
    condition: SearchCondition,
    cursor: TagMerchantFilterCursor?,
): DarkSearchPageResult {
    val useCase =
        leaseScope.querySearchPage
            ?: return DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE)
    val result = useCase.query(facade.ledgerId, condition, P802_SEARCH_PAGE_SIZE, cursor)
    val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
    val catalog = runCatching { facade.currentAuthoritativeCatalog() }.getOrNull()
    return darkSearchPageResultFrom(result, snapshot, catalog)
}
