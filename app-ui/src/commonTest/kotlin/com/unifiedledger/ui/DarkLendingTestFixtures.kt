package com.unifiedledger.ui

import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.ui.shell.DarkLendingGateway
import com.unifiedledger.ui.shell.DarkLendingPositionLookupResult
import com.unifiedledger.ui.shell.DarkLendingPositionsResult
import kotlinx.coroutines.CancellationException

internal class DarkLendingFakeGateway : DarkLendingGateway {
    var listResult: DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(emptyList())
    var findResult: DarkLendingPositionLookupResult =
        DarkLendingPositionLookupResult.NotFound
    var listCancellation: CancellationException? = null
    var findCancellation: CancellationException? = null

    override suspend fun listPositions(): DarkLendingPositionsResult {
        listCancellation?.let { throw it }
        return listResult
    }

    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
        findCancellation?.let { throw it }
        return findResult
    }
}

internal fun darkLendingPosition(
    history: List<LendingPositionHistoryView> = emptyList(),
    balanceMinor: Long = 10_000L,
): LendingPositionView =
    LendingPositionView(
        counterpartyId = darkEntryCounterpartyId,
        name = "往来甲",
        currency = darkEntryCny,
        principalBalanceMinor = balanceMinor,
        history = history,
    )
