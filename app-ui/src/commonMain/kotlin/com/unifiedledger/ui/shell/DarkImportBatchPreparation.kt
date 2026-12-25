package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend
import com.unifiedledger.ui.importBatchRouteSnapshot
import kotlinx.coroutines.CancellationException

internal fun darkPrepareBatchInLease(
    facade: P503LedgerFacade,
    tracker: DarkImportRequestTracker,
    sessionInputRef: String,
    formatId: String,
    candidateIds: Set<ImportCandidateId>,
    decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
    existingItems: List<ImportBatchItem>?,
    confirmedAt: String?,
    userEditedCategoryCandidateIds: Set<ImportCandidateId>,
    fallbackCategoryIds: Set<CategoryId>,
): PreparedBatchOutcome {
    val query =
        facade.queryImportReviewRows
            ?: return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE))
    val now = facade.ledgerClock.now().toString()
    val confirmedAtValue = confirmedAt ?: now
    if (existingItems != null && existingItems.isEmpty()) {
        return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Completed(emptyList(), emptyList(), confirmedAtValue))
    }
    if (existingItems != null) {
        // B04: every cancelled remaining item means zero authorization scope; never dispatch.
        if (candidateIds.isEmpty()) {
            return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Completed(emptyList(), emptyList(), confirmedAtValue))
        }
        val existingIds = existingItems.mapTo(HashSet()) { it.candidateId }
        if (existingIds != candidateIds) {
            return PreparedBatchOutcome.Immediate(
                DarkImportBatchResult.Unavailable(DARK_IMPORT_BATCH_SELECTION_MISMATCH_MESSAGE),
            )
        }
    }
    if (existingItems == null && candidateIds.isEmpty()) {
        return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Completed(emptyList(), emptyList(), confirmedAtValue))
    }
    val requestIdSource =
        if (existingItems == null) {
            facade.importConfirmRequestIdSource
                ?: return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable("当前版本暂不支持确认入账"))
        } else {
            null
        }
    val idsForQuery =
        if (existingItems != null) {
            existingItems.map { it.candidateId.value }
        } else {
            candidateIds.map { it.value }
        }
    val rowsResult =
        try {
            query.queryRowsForCandidates(facade.ledgerId, idsForQuery)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ImportReviewRowsResult.Unavailable
        }
    if (rowsResult !is ImportReviewRowsResult.Rows) {
        return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE))
    }
    val rowsById = rowsResult.rows.associateBy { it.candidateId }
    val items =
        if (existingItems != null) {
            val savedDrafts = darkRestoreSavedDrafts(facade, sessionInputRef, rowsResult.rows)
            when (
                val rebuilt =
                    darkRebuildResumeBatchItems(
                        facade = facade,
                        tracker = tracker,
                        existingItems = existingItems,
                        rowsById = rowsById,
                        decisions = decisions,
                        savedDrafts = savedDrafts,
                        sessionInputRef = sessionInputRef,
                        now = now,
                    )
            ) {
                is ResumeBatchRebuildOutcome.Reject ->
                    return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(rebuilt.message))

                is ResumeBatchRebuildOutcome.Ready -> rebuilt.items
            }
        } else {
            val source =
                requestIdSource
                    ?: return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable("当前版本暂不支持确认入账"))
            val freshItems = mutableListOf<ImportBatchItem>()
            for (candidateId in candidateIds.sortedBy { it.value }) {
                val row = rowsById[candidateId]
                val decision = decisions[candidateId]
                val mixedTargetPrecision =
                    if (row?.candidateKind == "mixed_payment") {
                        darkImportMixedTargetPrecisionForIds(facade, decision?.assetAccountId, decision?.creditLiabilityAccountId)
                            ?: return PreparedBatchOutcome.Immediate(
                                DarkImportBatchResult.Unavailable(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE),
                            )
                    } else {
                        null
                    }
                val routeRequestId =
                    if (row != null && importBatchNeedsRoutePreAppend(row)) {
                        facade.importRouteRequestIdSource?.invoke()?.let(::ImportRequestId)
                    } else {
                        null
                    }
                freshItems +=
                    ImportBatchItem(
                        candidateId = candidateId,
                        requestId = ImportRequestId(source()),
                        route = row?.let { importBatchRouteSnapshot(it) },
                        draft = darkImportBatchDecisionDraftOf(row, decision, facade, now, mixedTargetPrecision),
                        expectedContentHash = row?.contentHash,
                        rowPresentAtAuthorization = row != null,
                        routeRequestId = routeRequestId,
                        mixedTargetPrecision = mixedTargetPrecision,
                    )
            }
            freshItems
        }
    val drafts =
        items.associate { item ->
            item.candidateId to (item.draft ?: darkImportDecisionDraftOf(rowsById[item.candidateId], decisions[item.candidateId], facade))
        }
    darkImportSaveEditedMerchantMemories(
        facade = facade,
        formatId = formatId,
        rows = rowsResult.rows,
        drafts = drafts,
        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
        fallbackCategoryIds = fallbackCategoryIds,
        updatedAt = now,
    )
    return PreparedBatchOutcome.Ready(
        PreparedDarkBatch(
            items = items,
            rowsResult = rowsResult,
            drafts = drafts,
            confirmedAt = confirmedAtValue,
            routeCreatedAt = now,
        ),
    )
}
