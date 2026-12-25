package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportBatchDispatchLoop
import com.unifiedledger.ui.ImportBatchDispatchResult
import com.unifiedledger.ui.ImportBatchDispatchRun
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchRoutePreAppendOutcome
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

internal fun darkDispatchBatchChunkInLease(
    facade: P503LedgerFacade,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    batch: PreparedDarkBatch,
    chunk: List<ImportBatchItem>,
): ChunkDispatchOutcome {
    val useCases =
        try {
            facade.importConfirmUseCases?.invoke()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    val preAppendRoute: ((ImportBatchItem, ImportReviewRow, ImportDecisionDraft) -> ImportBatchRoutePreAppendOutcome)? =
        if (facade.replaceImportCandidateRoute != null) {
            { item, row, draft ->
                darkPreAppendBatchRoute(
                    candidateDetailBoundary = candidateDetailBoundary,
                    facade = facade,
                    ledgerId = facade.ledgerId,
                    item = item,
                    row = row,
                    draft = draft,
                    createdAt = batch.routeCreatedAt,
                )
            }
        } else {
            null
        }
    val results = mutableListOf<ImportBatchDispatchResult>()
    val loop =
        ImportBatchDispatchLoop(
            items = chunk,
            rows = batch.rowsResult,
            drafts = batch.drafts,
            confirmedAt = batch.confirmedAt,
            useCases = useCases,
            ledgerId = facade.ledgerId,
            parseAmount = facade.parseAmount,
            defaultCurrency = facade.currency,
            preAppendRoute = preAppendRoute,
        )
    val run =
        loop.run(
            dispatch = { result -> results += result },
            execute = { useCase, request -> useCase.execute(request) },
        )
    val outcomes = results.map { DarkImportBatchOutcome(it.item, it.outcome) }
    val producedIds = outcomes.mapTo(HashSet()) { it.item.candidateId }
    val remaining = chunk.filter { it.candidateId !in producedIds }
    val pausedUnknownItem = (run as? ImportBatchDispatchRun.PausedAtUnknown)?.unknownItem
    return ChunkDispatchOutcome(
        outcomes = outcomes,
        remaining = remaining,
        pausedUnknownItem = pausedUnknownItem,
    )
}
