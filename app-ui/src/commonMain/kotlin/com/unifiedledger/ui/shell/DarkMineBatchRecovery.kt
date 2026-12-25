package com.unifiedledger.ui.shell

import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import kotlinx.coroutines.CancellationException

/** Unknown-batch result recovery for [DarkMineController]. */
internal class DarkMineBatchRecovery(
    private val state: DarkMineCoordinatorState,
) {
    /**
     * B-01: a batch result that carries an Unknown item must never be discarded merely because the
     * active session changed while the dispatch was suspended.
     */
    fun recordUnknownBatchResult(result: DarkImportBatchResult) {
        with(state) {
            val unknownItem: ImportBatchItem =
                when (result) {
                    is DarkImportBatchResult.PausedAtUnknown ->
                        result.unknownItem
                            ?: result.results
                                .firstOrNull { it.outcome == ImportBatchItemOutcome.Unknown }
                                ?.item
                    is DarkImportBatchResult.PartialFailure ->
                        result.results.firstOrNull { it.outcome == ImportBatchItemOutcome.Unknown }?.item
                    is DarkImportBatchResult.Completed ->
                        result.results.firstOrNull { it.outcome == ImportBatchItemOutcome.Unknown }?.item
                    is DarkImportBatchResult.Unavailable -> null
                } ?: return
            batchUnknownItem = unknownItem
            when (result) {
                is DarkImportBatchResult.PausedAtUnknown -> {
                    batchConfirmedAt = result.confirmedAt
                    batchMessage = result.message
                }
                is DarkImportBatchResult.PartialFailure -> {
                    batchConfirmedAt = result.confirmedAt
                    batchMessage = result.message
                }
                is DarkImportBatchResult.Completed -> batchConfirmedAt = result.confirmedAt
                is DarkImportBatchResult.Unavailable -> Unit
            }
            if (batchResults.isEmpty()) {
                batchResults = listOf(DarkImportBatchOutcome(unknownItem, ImportBatchItemOutcome.Unknown))
            }
        }
    }

    suspend fun recheckUnknownBatchItem() {
        with(state) {
            val currentGateway = gateway ?: return
            val item = batchUnknownItem ?: return
            if (leave.noteLeaveConflictIfPending()) return
            if (recheckingUnknown || leavePending || importing || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty()) return
            recheckingUnknown = true
            batchMessage = null
            val decisions = mapOf(item.candidateId to decisionFor(item.candidateId))
            val confirmedAt = batchConfirmedAt ?: ""
            val result =
                try {
                    currentGateway.recheckUnknownBatchItem(item, decisions, confirmedAt)
                } catch (cancelled: CancellationException) {
                    recheckingUnknown = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
                }
            recheckingUnknown = false
            when (result) {
                is DarkImportUnknownCheckResult.Confirmed -> {
                    val month =
                        pendingItems
                            .firstOrNull { it.candidateId == item.candidateId }
                            ?.row
                            ?.let { darkShanghaiYearMonthOf(it.occurredAt) }
                    if (month != null) confirmedMonths[item.candidateId] = month
                    batchResults =
                        batchResults.map { entry ->
                            if (entry.item.candidateId == item.candidateId) {
                                entry.copy(outcome = ImportBatchItemOutcome.Confirmed(result.receipt))
                            } else {
                                entry
                            }
                        }
                    batchUnknownItem = null
                    batchResultsCoordinator.syncBatchPreviewNotice(batchResults)
                    selectedCandidateIds = selectedCandidateIds - item.candidateId
                    previewSelectionOverrides = previewSelectionOverrides - item.candidateId
                    selectionEditVersions.remove(item.candidateId)
                    selectionPersistLocks.remove(item.candidateId)
                    selectionDirtyCandidateIds = selectionDirtyCandidateIds - item.candidateId
                    draftEditVersions.remove(item.candidateId)
                    draftPersistLocks.remove(item.candidateId)
                    draftDirtyCandidateIds = draftDirtyCandidateIds - item.candidateId
                    pendingItems = pendingItems.filterNot { it.candidateId == item.candidateId }
                    batchMessage = "已核对：这笔已入账"
                    batchLatestConfirmedMonth =
                        batchResults
                            .filter { it.outcome is ImportBatchItemOutcome.Confirmed }
                            .mapNotNull { confirmedMonths[it.item.candidateId] }
                            .maxOrNull()
                    onConfirmSuccess(month)
                }
                is DarkImportUnknownCheckResult.Conflict -> {
                    batchResults =
                        batchResults.map { entry ->
                            if (entry.item.candidateId == item.candidateId) {
                                entry.copy(outcome = ImportBatchItemOutcome.CheckConflict(result.code))
                            } else {
                                entry
                            }
                        }
                    batchUnknownItem = null
                    batchResultsCoordinator.syncBatchPreviewNotice(batchResults)
                    batchMessage = "核对发现请求冲突，这笔未入账"
                }
                is DarkImportUnknownCheckResult.StillUnknown -> {
                    batchMessage = result.message
                }
            }
        }
    }
}
