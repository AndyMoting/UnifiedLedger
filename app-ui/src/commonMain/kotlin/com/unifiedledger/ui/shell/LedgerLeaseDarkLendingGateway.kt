package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LedgerLeaseDarkLendingGateway(
    private val leaseScope: LedgerLeaseScope,
) : DarkLendingGateway {
    override val available: Boolean
        get() = leaseScope.probe { facade -> facade.lendingPositions != null } == true

    override suspend fun listPositions(): DarkLendingPositionsResult =
        try {
            val outcome =
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkLendingPositionsResult.Unavailable(NOT_READY_MESSAGE)
                        } else {
                            val port =
                                facade.lendingPositions
                                    ?: return@leasedCurrentGraph DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
                            try {
                                DarkLendingPositionsResult.Loaded(port.listPositions(facade.ledgerId))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
                            }
                        }
                    }
                }
            when (outcome) {
                is LeaseOutcome.Completed ->
                    if (leaseScope.isCurrentGeneration(outcome.generation)) {
                        outcome.value
                    } else {
                        DarkLendingPositionsResult.Unavailable(NOT_READY_MESSAGE)
                    }
                LeaseOutcome.NotReady -> DarkLendingPositionsResult.Unavailable(NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
        }

    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult =
        try {
            val outcome =
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkLendingPositionLookupResult.Unavailable(NOT_READY_MESSAGE)
                        } else {
                            val port =
                                facade.lendingPositions
                                    ?: return@leasedCurrentGraph DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
                            try {
                                val position = port.findPosition(facade.ledgerId, counterpartyId)
                                if (position == null) {
                                    DarkLendingPositionLookupResult.NotFound
                                } else {
                                    DarkLendingPositionLookupResult.Found(position)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
                            }
                        }
                    }
                }
            when (outcome) {
                is LeaseOutcome.Completed ->
                    if (leaseScope.isCurrentGeneration(outcome.generation)) {
                        outcome.value
                    } else {
                        DarkLendingPositionLookupResult.Unavailable(NOT_READY_MESSAGE)
                    }
                LeaseOutcome.NotReady -> DarkLendingPositionLookupResult.Unavailable(NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
        }
}
