package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportExecuteRouteReplacementAt(
    leaseScope: LedgerLeaseScope,
    tracker: DarkImportRequestTracker,
    onWriteSuccess: () -> Unit,
    request: ImportRouteReplacementRequest,
    expectedGeneration: Generation?,
    onDispatched: () -> Unit,
): DarkRouteReplacementExecutionResult {
    val raw =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, generation ->
                            when {
                                expectedGeneration != null && generation != expectedGeneration ->
                                    DarkRouteReplacementExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)

                                facade.ledgerId != request.identity.ledgerId ->
                                    DarkRouteReplacementExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)

                                else -> {
                                    val useCase = facade.replaceImportRoute
                                    val idSource = facade.importRouteReplacementIdSource
                                    if (useCase == null || idSource == null) {
                                        DarkRouteReplacementExecutionResult.NotSent(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)
                                    } else {
                                        onDispatched()
                                        DarkRouteReplacementExecutionResult.Completed(
                                            result = useCase.execute(request) { idSource.next() },
                                            executionGeneration = generation,
                                        )
                                    }
                                }
                            }
                        }
                ) {
                    LeaseOutcome.NotReady ->
                        DarkRouteReplacementExecutionResult.NotSent(DARK_IMPORT_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed -> {
                        val value = outcome.value
                        if (
                            value is DarkRouteReplacementExecutionResult.Completed &&
                            !leaseScope.isCurrentGeneration(outcome.generation)
                        ) {
                            DarkRouteReplacementExecutionResult.UnknownCommit(
                                savedRequest = request,
                                message = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE,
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
                DarkRouteReplacementExecutionResult.UnknownCommit(request, DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE)
            }
        }
    // Main-thread landing hop: never apply a result or fire write success on a superseded graph.
    val result =
        if (
            raw is DarkRouteReplacementExecutionResult.Completed &&
            raw.executionGeneration != null &&
            !leaseScope.isCurrentGeneration(raw.executionGeneration)
        ) {
            DarkRouteReplacementExecutionResult.UnknownCommit(
                savedRequest = request,
                message = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE,
                diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
            )
        } else {
            raw
        }
    if (result is DarkRouteReplacementExecutionResult.Completed) {
        val generationCurrent =
            result.executionGeneration?.let { leaseScope.isCurrentGeneration(it) } ?: true
        if (generationCurrent) {
            when (val routeResult = result.result) {
                is ImportRouteReplacementResult.Replaced ->
                    tracker.notifyRouteReplacementWriteSuccess(request.identity.ledgerId, routeResult.receipt.requestId, onWriteSuccess)

                is ImportRouteReplacementResult.NoChange ->
                    tracker.notifyRouteReplacementWriteSuccess(request.identity.ledgerId, routeResult.receipt.requestId, onWriteSuccess)

                is ImportRouteReplacementResult.Rejected -> Unit
            }
        }
    }
    return result
}
