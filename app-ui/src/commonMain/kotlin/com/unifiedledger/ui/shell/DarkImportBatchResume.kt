package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend

/**
 * Rebuilds the undelivered items of a resumed batch from the LATEST rows and the caller's
 * current decisions. The route revision and content hash frozen at authorization are
 * authoritative: a changed route/hash or a missing authorization hash/session identity stops
 * the whole resume and asks the user to re-authorize instead of dispatching under new facts.
 * A candidate that is gone, already confirmed/rejected, or deselected is excluded. The
 * original requestId is preserved via `old.copy` so the 不换 ID contract holds.
 */
internal fun darkRebuildResumeBatchItems(
    facade: P503LedgerFacade,
    tracker: DarkImportRequestTracker,
    existingItems: List<ImportBatchItem>,
    rowsById: Map<ImportCandidateId, ImportReviewRow>,
    decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    sessionInputRef: String,
    now: String,
): ResumeBatchRebuildOutcome {
    val rebuilt = mutableListOf<ImportBatchItem>()
    for (old in existingItems) {
        if (!old.rowPresentAtAuthorization) continue
        val row = rowsById[old.candidateId] ?: continue
        if (row.candidateStatus != "pending_confirmation" && row.candidateStatus != "incomplete") {
            continue
        }
        if (row.sessionSelectedOverride == false) continue
        if (sessionInputRef.isBlank() || row.sourceInputRef.isBlank() || row.sourceInputRef != sessionInputRef) {
            return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
        }
        val expectedHash =
            old.expectedContentHash
                ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
        if (row.contentHash != expectedHash) {
            return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
        }
        val unknownResultRequest =
            tracker.hasFormalConfirmAttempt(facade.ledgerId, old.requestId) ||
                tracker.routeUnknownRequests.value.values
                    .any { it.confirmRequestId == old.requestId }
        if (unknownResultRequest) {
            return ResumeBatchRebuildOutcome.Reject("该明细提交结果未确认，请先核对状态后再继续")
        }
        val frozenRoute = old.route
        val currentRoute = row.route
        if (frozenRoute == null && currentRoute != null) {
            return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
        }
        if (frozenRoute != null && (currentRoute == null || !darkRouteSnapshotMatchesProjection(frozenRoute, currentRoute))) {
            return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
        }
        val currentDecision = decisions[old.candidateId]
        val savedDraft = savedDrafts[old.candidateId]
        val freshDraft =
            when {
                currentDecision != null -> {
                    val mixedTargetPrecision =
                        if (row.candidateKind == "mixed_payment") {
                            darkImportMixedTargetPrecisionForIds(
                                facade,
                                currentDecision.assetAccountId,
                                currentDecision.creditLiabilityAccountId,
                            ) ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
                        } else {
                            null
                        }
                    darkImportBatchDecisionDraftOf(row, currentDecision, facade, now, mixedTargetPrecision)
                }
                savedDraft != null -> {
                    val savedMixedTargetPrecision =
                        if (row.candidateKind == "mixed_payment") {
                            darkImportMixedTargetPrecisionForIds(
                                facade,
                                savedDraft.assetAccountId,
                                savedDraft.creditLiabilityAccountId,
                            ) ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
                        } else {
                            null
                        }
                    val savedDecision =
                        darkImportDecisionFromDraft(
                            savedDraft,
                            row,
                            facade.parseAmount,
                            facade.currency,
                            mixedTargetPrecision = savedMixedTargetPrecision,
                        )
                    darkImportBatchDecisionDraftOf(
                        row = row,
                        decision = savedDecision,
                        facade = facade,
                        now = now,
                        mixedTargetPrecision = savedMixedTargetPrecision,
                    )
                }
                else -> ImportDecisionDraft()
            }
        val mixedTargetPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkImportMixedTargetPrecisionForIds(facade, freshDraft.assetAccountId, freshDraft.creditLiabilityAccountId)
                    ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
            } else {
                null
            }
        val routeRequestId =
            if (frozenRoute == null && importBatchNeedsRoutePreAppend(row)) {
                old.routeRequestId ?: facade.importRouteRequestIdSource?.invoke()?.let(::ImportRequestId)
            } else {
                null
            }
        rebuilt +=
            old.copy(
                // Keep the authorization-frozen route snapshot; never adopt a fresher row route.
                route = frozenRoute,
                draft = freshDraft,
                expectedContentHash = expectedHash,
                rowPresentAtAuthorization = true,
                routeRequestId = routeRequestId,
                mixedTargetPrecision = mixedTargetPrecision,
            )
    }
    return ResumeBatchRebuildOutcome.Ready(rebuilt)
}
