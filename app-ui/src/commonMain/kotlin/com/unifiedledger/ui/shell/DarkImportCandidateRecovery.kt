package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchRouteDecisionFields
import com.unifiedledger.ui.importBatchRouteSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportRecheckUnknownCandidate(
    leaseScope: LedgerLeaseScope,
    tracker: DarkImportRequestTracker,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    onWriteSuccess: () -> Unit,
    candidateId: ImportCandidateId,
    decision: DarkImportConfirmDecision,
    existingRequest: ImportCandidateConfirmRequest,
    routeRequestId: ImportRequestId?,
    routePreAppendUnknown: Boolean,
): DarkImportConfirmResult {
    val result =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            if (routePreAppendUnknown || routeRequestId != null) {
                                darkRecheckRouteUnknownInLease(
                                    tracker = tracker,
                                    facade = facade,
                                    candidateId = candidateId,
                                    existingRequest = existingRequest,
                                    routeRequestId = routeRequestId,
                                )
                            } else {
                                darkConfirmInLease(facade, tracker, candidateDetailBoundary, candidateId, decision, existingRequest)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady ->
                        DarkImportConfirmResult.UnknownCommit(
                            savedRequest = existingRequest,
                            message = if (routePreAppendUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else DARK_IMPORT_NOT_READY_MESSAGE,
                            routeRequestId = routeRequestId,
                            routePreAppendUnknown = routePreAppendUnknown,
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = existingRequest,
                    message = if (routePreAppendUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else "暂时无法核对入账状态，请稍后再试",
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = routePreAppendUnknown,
                )
            }
        }
    if (result is DarkImportConfirmResult.Accepted || result is DarkImportConfirmResult.NoChange) {
        onWriteSuccess()
    }
    return result
}

private fun darkRecheckRouteUnknownInLease(
    tracker: DarkImportRequestTracker,
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
    existingRequest: ImportCandidateConfirmRequest,
    routeRequestId: ImportRequestId?,
): DarkImportConfirmResult {
    val confirmRequestId = existingRequest.identity.requestId
    val stored = tracker.routeUnknownRequests.value[tracker.routeUnknownKey(facade.ledgerId, confirmRequestId)]
    val snapshot =
        stored
            ?: DarkRouteUnknownSnapshot(
                confirmRequestId = confirmRequestId,
                routeRequestId = routeRequestId,
                contentHash = existingRequest.expectedContentHash,
                expectedRoute = null,
                confirmedAtText = existingRequest.explicitConfirmedAt.orEmpty(),
                savedRequest = existingRequest,
            )
    tracker.rememberRouteUnknown(facade.ledgerId, snapshot)
    val row = darkFindReviewRow(facade, candidateId)
    val rowRoute = row?.route
    if (row == null) {
        return tracker.routeUnknownFailure(snapshot, existingRequest, DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE)
    }
    if (rowRoute == null) {
        return tracker.routeUnknownFailure(snapshot, existingRequest, DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
    }
    val reason =
        when {
            row.contentHash != snapshot.contentHash -> DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE
            !darkRouteProjectionMatches(rowRoute, snapshot.expectedRoute) ->
                if (snapshot.expectedRoute == null) {
                    DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                } else {
                    DARK_IMPORT_ROUTE_MISMATCH_MESSAGE
                }
            else -> DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
        }
    // Fail closed: ImportRouteProjection exposes no route request id, so even matching route
    // fields/hash cannot prove the landed route is the exact original route request. Never
    // auto-execute a formal confirm from here; keep the original authorization snapshot intact.
    return tracker.routeUnknownFailure(snapshot, existingRequest, reason)
}

internal fun darkBuildPreAppendUnknownRequest(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
    row: ImportReviewRow,
    decision: DarkImportConfirmDecision,
    draft: ImportDecisionDraft,
    confirmRequestId: String,
    confirmedAt: String,
): ImportCandidateConfirmRequest {
    val existingRouteFields =
        row.route?.let { importBatchRouteSnapshot(row)?.let(::importBatchRouteDecisionFields) }
    val mixedPrecision =
        if (row.candidateKind == "mixed_payment") {
            darkImportMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
        } else {
            null
        }
    val decisionFields =
        existingRouteFields
            ?: darkDecisionFieldsFor(row, decision, mixedPrecision)
            ?: ImportConfirmDecisionFields.OrdinaryFlow(
                categoryId = draft.categoryId ?: decision.categoryId ?: CategoryId(""),
                fundingAccountId = draft.fundingAccountId ?: decision.fundingAccountId ?: AccountId(""),
            )
    return ImportCandidateConfirmRequest(
        identity = ImportRequestIdentity(facade.ledgerId, ImportRequestId(confirmRequestId)),
        candidateId = candidateId,
        expectedContentHash = row.contentHash,
        explicitConfirmedAt = confirmedAt,
        decisionFields = decisionFields,
        routeSequence = row.route?.sequence,
        displayNote = buildImportDisplayNote(row.readableFields),
    )
}
