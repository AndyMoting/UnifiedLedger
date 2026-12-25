package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportExecuteImportSessionUndoAt(
    leaseScope: LedgerLeaseScope,
    onWriteSuccess: () -> Unit,
    request: ImportSessionUndoRequest,
    expectedGeneration: Generation?,
    onDispatched: () -> Unit,
): DarkImportSessionUndoExecutionResult {
    val raw =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, generation ->
                            when {
                                // A stale preview BEFORE dispatch is proven zero-write: never Unknown.
                                expectedGeneration != null && generation != expectedGeneration ->
                                    DarkImportSessionUndoExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)

                                // Never execute an unresolved request against a different ledger.
                                facade.ledgerId != request.ledgerId ->
                                    DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)

                                else -> {
                                    val useCase = facade.importSessionUndoCommit
                                    if (useCase == null) {
                                        DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE)
                                    } else {
                                        onDispatched()
                                        DarkImportSessionUndoExecutionResult.Completed(
                                            result = useCase.execute(request),
                                            executionGeneration = generation,
                                        )
                                    }
                                }
                            }
                        }
                ) {
                    LeaseOutcome.NotReady ->
                        DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed -> {
                        val value = outcome.value
                        if (
                            value is DarkImportSessionUndoExecutionResult.Completed &&
                            !leaseScope.isCurrentGeneration(outcome.generation)
                        ) {
                            DarkImportSessionUndoExecutionResult.UnknownCommit(
                                savedRequest = request,
                                message = DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE,
                                diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                            )
                        } else {
                            value
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportSessionUndoExecutionResult.UnknownCommit(request, DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE)
            }
        }
    // Main-thread landing hop: re-verify the execution generation right before applying state
    // or firing the write-success callback on the current ledger graph.
    val result =
        if (
            raw is DarkImportSessionUndoExecutionResult.Completed &&
            raw.executionGeneration != null &&
            !leaseScope.isCurrentGeneration(raw.executionGeneration)
        ) {
            DarkImportSessionUndoExecutionResult.UnknownCommit(
                savedRequest = request,
                message = DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE,
                diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
            )
        } else {
            raw
        }
    if (result is DarkImportSessionUndoExecutionResult.Completed) {
        val generationCurrent =
            result.executionGeneration?.let { leaseScope.isCurrentGeneration(it) } ?: true
        if (generationCurrent) {
            when (result.result) {
                is ImportSessionUndoResult.Created,
                is ImportSessionUndoResult.NoChange,
                -> onWriteSuccess()

                is ImportSessionUndoResult.Rejected,
                is ImportSessionUndoResult.RequestIdentityConflict,
                -> Unit
            }
        }
    }
    return result
}
