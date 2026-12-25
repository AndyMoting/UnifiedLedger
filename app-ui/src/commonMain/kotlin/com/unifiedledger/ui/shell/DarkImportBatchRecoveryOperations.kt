package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchUnknownPhase
import com.unifiedledger.ui.ImportUnknownCheckOutcome
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importUnknownCheckContext
import com.unifiedledger.ui.runImportUnknownItemCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportRecheckUnknownBatchItem(
    leaseScope: LedgerLeaseScope,
    onWriteSuccess: () -> Unit,
    item: ImportBatchItem,
    decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
    confirmedAt: String,
): DarkImportUnknownCheckResult {
    val result =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            darkImportRecheckUnknownInLease(facade, item, decisions, confirmedAt)
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
            }
        }
    if (result is DarkImportUnknownCheckResult.Confirmed) onWriteSuccess()
    return result
}

private fun darkImportRecheckUnknownInLease(
    facade: P503LedgerFacade,
    item: ImportBatchItem,
    decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
    confirmedAt: String,
): DarkImportUnknownCheckResult {
    if (item.unknownPhase != ImportBatchUnknownPhase.FORMAL_CONFIRM) {
        return DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
    }
    val query =
        facade.queryImportReviewRows
            ?: return DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val rowsResult =
        try {
            query.queryRowsForCandidates(facade.ledgerId, listOf(item.candidateId.value))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ImportReviewRowsResult.Unavailable
        }
    if (rowsResult !is ImportReviewRowsResult.Rows) {
        return DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_READ_FAILED_MESSAGE)
    }
    val row = rowsResult.rows.firstOrNull { it.candidateId == item.candidateId }
    val drafts =
        mapOf(
            item.candidateId to (item.draft ?: darkImportDecisionDraftOf(row, decisions[item.candidateId], facade)),
        )
    val useCases =
        try {
            facade.importConfirmUseCases?.invoke()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    val context =
        importUnknownCheckContext(
            item = item,
            rows = rowsResult,
            drafts = drafts,
            confirmedAt = confirmedAt,
            useCases = useCases,
            ledgerId = facade.ledgerId,
            parseAmount = facade.parseAmount,
            defaultCurrency = facade.currency,
        )
    return when (val outcome = runImportUnknownItemCheck(context) { useCase, request -> useCase.execute(request) }) {
        is ImportUnknownCheckOutcome.Confirmed -> DarkImportUnknownCheckResult.Confirmed(outcome.receipt)
        is ImportUnknownCheckOutcome.Conflict -> DarkImportUnknownCheckResult.Conflict(outcome.code)
        ImportUnknownCheckOutcome.StillUnknown ->
            DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
    }
}
