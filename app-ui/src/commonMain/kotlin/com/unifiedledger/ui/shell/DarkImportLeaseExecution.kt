package com.unifiedledger.ui.shell

import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun <T> darkRunIoLease(
    leaseScope: LedgerLeaseScope,
    notReady: () -> T,
    failed: () -> T,
    block: (P503LedgerFacade) -> T,
): T =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> block(facade) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> notReady()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failed()
        }
    }
