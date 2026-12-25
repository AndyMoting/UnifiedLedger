package com.unifiedledger.ui.shell

import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.importLocalTimeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportLoadRefundOriginalOptions(leaseScope: LedgerLeaseScope): List<DarkImportRefundOriginalOption> =
    when (val result = darkImportLoadRefundOriginalOptionsResult(leaseScope)) {
        is DarkImportRefundOptionsResult.Loaded -> result.options
        is DarkImportRefundOptionsResult.Unavailable -> emptyList()
    }

internal suspend fun darkImportLoadRefundOriginalOptionsResult(leaseScope: LedgerLeaseScope): DarkImportRefundOptionsResult =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> darkImportLoadRefundOriginalOptionsInLease(facade) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE)
        }
    }

private fun darkImportLoadRefundOriginalOptionsInLease(facade: P503LedgerFacade): DarkImportRefundOptionsResult {
    val read = facade.readManualRefundCandidates ?: return DarkImportRefundOptionsResult.Loaded(emptyList())
    val page =
        try {
            read.readPage(facade.ledgerId, DARK_IMPORT_REFUND_OPTION_PAGE_SIZE, 0)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ManualRefundCandidatesResult.Unavailable
        }
    return when (page) {
        is ManualRefundCandidatesResult.Loaded ->
            DarkImportRefundOptionsResult.Loaded(
                page.candidates.map { candidate ->
                    val amount = formatMinorUnits(candidate.remaining.minorUnits, candidate.remaining.currency.precision)
                    DarkImportRefundOriginalOption(
                        transactionId = candidate.transactionId.value,
                        label = "${candidate.categoryName} · $amount · ${importLocalTimeText(candidate.occurredAt.toString())}",
                    )
                },
            )

        ManualRefundCandidatesResult.Unavailable ->
            DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE)
    }
}
