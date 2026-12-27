package com.unifiedledger.ui.shell

import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.accountFlowFailureText

internal fun loadAssetsInLease(facade: P503LedgerFacade): DarkAssetsResult {
    val snapshot =
        facade.catalogSnapshot()
            ?: return DarkAssetsResult.Unavailable(DARK_ASSETS_UNWIRED_MESSAGE)
    val state =
        when (val result = facade.queryCurrentState.query()) {
            is LedgerCurrentStateResult.Success -> result.state
            LedgerCurrentStateResult.InvalidState ->
                return DarkAssetsResult.Unavailable(DARK_ASSETS_INVALID_MESSAGE)
            LedgerCurrentStateResult.Unavailable ->
                return DarkAssetsResult.Unavailable(DARK_ASSETS_UNAVAILABLE_MESSAGE)
        }
    val data =
        darkAssetsDataFrom(snapshot, state)
            ?: return DarkAssetsResult.Unavailable(DARK_ASSETS_INVALID_MESSAGE)
    return DarkAssetsResult.Loaded(data)
}

internal fun loadAccountFlowInLease(
    facade: P503LedgerFacade,
    accountId: AccountId,
    cursor: P806AccountCursor?,
): DarkAccountFlowResult {
    val query =
        facade.p806AccountPostingsQuery
            ?: return DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE)
    return when (val result = query.query(accountId, window = null, cursor = cursor)) {
        is P806SnapshotResult.Success -> {
            val view = result.snapshot
            if (view.ledgerId != facade.ledgerId || view.accountId != accountId) {
                DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE)
            } else {
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(
                        items = view.page.rows.map(::darkAccountPostingItem),
                        totalCount = view.totalCount,
                        nextCursor = view.page.nextCursor,
                    ),
                )
            }
        }
        is P806SnapshotResult.Failed ->
            DarkAccountFlowResult.Unavailable(accountFlowFailureText(result.failure))
    }
}

internal fun loadAccountStatsInLease(
    facade: P503LedgerFacade,
    accountId: AccountId,
): DarkAccountStatsResult {
    val query =
        facade.p806AccountPostingsQuery
            ?: return DarkAccountStatsResult.Unavailable(DARK_ACCOUNT_STATS_UNWIRED_MESSAGE)
    return when (val result = query.accountStats(accountId)) {
        is P806SnapshotResult.Success -> {
            val view = result.snapshot
            if (view.ledgerId != facade.ledgerId || view.accountId != accountId) {
                DarkAccountStatsResult.Unavailable(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE)
            } else {
                DarkAccountStatsResult.Loaded(
                    DarkAccountStatsData(
                        accountId = view.accountId,
                        items =
                            view.rows.map { row ->
                                DarkAccountStatsItem(
                                    currency = row.currency,
                                    inflowMinorUnits = row.inflowMinorUnits,
                                    outflowMinorUnits = row.outflowMinorUnits,
                                    netMinorUnits = row.netMinorUnits,
                                    postingCount = row.postingCount,
                                )
                            },
                    ),
                )
            }
        }
        is P806SnapshotResult.Failed ->
            DarkAccountStatsResult.Unavailable(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE)
    }
}
