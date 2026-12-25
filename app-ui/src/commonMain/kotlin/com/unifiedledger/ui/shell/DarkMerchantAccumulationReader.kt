package com.unifiedledger.ui.shell

import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.datetime.YearMonth

internal fun loadMerchantMonthlyAccumulationInLease(
    facade: P503LedgerFacade,
    merchantId: MerchantId,
    month: YearMonth,
): DarkMerchantMonthlyAccumulationResult {
    val query =
        facade.queryMerchantAccumulation
            ?: return DarkMerchantMonthlyAccumulationResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    val expectedVersion =
        facade.tagMerchantExpectedCatalogItemVersion()
            ?: return DarkMerchantMonthlyAccumulationResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    return darkMerchantMonthlyAccumulationResult(
        merchantId,
        month,
        query.query(facade.ledgerId, merchantId, month, expectedVersion),
    )
}
