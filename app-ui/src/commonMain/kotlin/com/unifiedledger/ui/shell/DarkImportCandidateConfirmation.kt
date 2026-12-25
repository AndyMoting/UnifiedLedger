package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchRoutePreAppendOutcome
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend
import com.unifiedledger.ui.importBatchOutcomeReasonText
import com.unifiedledger.ui.importBatchRouteSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportConfirmCandidate(
    leaseScope: LedgerLeaseScope,
    tracker: DarkImportRequestTracker,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    onWriteSuccess: () -> Unit,
    candidateId: ImportCandidateId,
    decision: DarkImportConfirmDecision,
    existingRequest: ImportCandidateConfirmRequest?,
): DarkImportConfirmResult {
    val result =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            darkConfirmInLease(facade, tracker, candidateDetailBoundary, candidateId, decision, existingRequest)
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportConfirmResult.Rejected(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (existingRequest != null) {
                    val routeKey =
                        tracker.routeUnknownKey(existingRequest.identity.ledgerId, existingRequest.identity.requestId)
                    val snapshot = tracker.routeUnknownRequests.value[routeKey]
                    DarkImportConfirmResult.UnknownCommit(
                        savedRequest = snapshot?.savedRequest ?: existingRequest,
                        message = if (snapshot != null) DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE else DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE,
                        routeRequestId = snapshot?.routeRequestId,
                        routePreAppendUnknown = snapshot != null,
                    )
                } else {
                    DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                }
            }
        }
    if (result is DarkImportConfirmResult.Accepted || result is DarkImportConfirmResult.NoChange) {
        onWriteSuccess()
    }
    return result
}

internal fun darkConfirmInLease(
    facade: P503LedgerFacade,
    tracker: DarkImportRequestTracker,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    candidateId: ImportCandidateId,
    decision: DarkImportConfirmDecision,
    existingRequest: ImportCandidateConfirmRequest?,
): DarkImportConfirmResult {
    val row = darkFindReviewRow(facade, candidateId)
    var routeKindOverride: ImportRouteKind? = null
    if (existingRequest != null) {
        darkImportReplayConflict(facade, tracker, row, existingRequest)?.let { return it }
    }
    val savedRequest =
        existingRequest
            ?: if (row != null && importBatchNeedsRoutePreAppend(row)) {
                val now = facade.ledgerClock.now().toString()
                val confirmRequestId =
                    facade.importConfirmRequestIdSource?.invoke()
                        ?: return DarkImportConfirmResult.Rejected("当前版本暂不支持确认入账")
                val draft = darkImportDecisionDraftOf(row, decision, facade)
                val item =
                    ImportBatchItem(
                        candidateId = candidateId,
                        requestId = ImportRequestId(confirmRequestId),
                        route = importBatchRouteSnapshot(row),
                        draft = draft,
                        expectedContentHash = row.contentHash,
                        rowPresentAtAuthorization = true,
                        routeRequestId = facade.importRouteRequestIdSource?.invoke()?.let(::ImportRequestId),
                    )
                var attemptedRouteRequest: ImportRouteRevisionRequest? = null
                var attemptedInheritedCategoryId: String? = null
                val routeSnapshot =
                    when (
                        val pre =
                            darkPreAppendBatchRoute(
                                candidateDetailBoundary = candidateDetailBoundary,
                                facade = facade,
                                ledgerId = facade.ledgerId,
                                item = item,
                                row = row,
                                draft = draft,
                                createdAt = now,
                                onRequestBuilt = { request, inheritedCategoryId ->
                                    attemptedRouteRequest = request
                                    attemptedInheritedCategoryId = inheritedCategoryId
                                },
                            )
                    ) {
                        ImportBatchRoutePreAppendOutcome.NotNeeded -> null
                        is ImportBatchRoutePreAppendOutcome.Ready -> {
                            routeKindOverride = pre.route.kind
                            pre.route
                        }
                        is ImportBatchRoutePreAppendOutcome.Rejected ->
                            return DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(pre.code))
                        is ImportBatchRoutePreAppendOutcome.Skipped ->
                            return DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(pre.code))
                        ImportBatchRoutePreAppendOutcome.Unknown -> {
                            val unknownRequest =
                                darkBuildPreAppendUnknownRequest(
                                    facade = facade,
                                    candidateId = candidateId,
                                    row = row,
                                    decision = decision,
                                    draft = draft,
                                    confirmRequestId = confirmRequestId,
                                    confirmedAt = now,
                                )
                            val snapshot =
                                DarkRouteUnknownSnapshot(
                                    confirmRequestId = ImportRequestId(confirmRequestId),
                                    routeRequestId = item.routeRequestId,
                                    contentHash = row.contentHash,
                                    expectedRoute =
                                        attemptedRouteRequest?.let { request ->
                                            darkRouteTargetSnapshotOf(request, attemptedInheritedCategoryId)
                                        },
                                    confirmedAtText = now,
                                    savedRequest = unknownRequest,
                                )
                            tracker.rememberRouteUnknown(facade.ledgerId, snapshot)
                            return DarkImportConfirmResult.UnknownCommit(
                                savedRequest = snapshot.savedRequest,
                                message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                                routeRequestId = snapshot.routeRequestId,
                                routePreAppendUnknown = true,
                            )
                        }
                    }
                when (
                    val built =
                        darkBuildConfirmRequest(
                            facade = facade,
                            candidateId = candidateId,
                            row = row,
                            decision = decision,
                            routeSnapshot = routeSnapshot,
                            requestIdValue = confirmRequestId,
                            explicitConfirmedAt = now,
                        )
                ) {
                    is DarkConfirmRequestBuild.Ready -> built.request
                    is DarkConfirmRequestBuild.Failed -> return DarkImportConfirmResult.Rejected(built.message)
                }
            } else {
                when (val built = darkBuildConfirmRequest(facade, candidateId, row, decision)) {
                    is DarkConfirmRequestBuild.Ready -> built.request
                    is DarkConfirmRequestBuild.Failed -> return DarkImportConfirmResult.Rejected(built.message)
                }
            }
    val useCases =
        try {
            facade.importConfirmUseCases?.invoke()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return if (existingRequest != null) {
                val snapshot =
                    tracker.routeUnknownRequests.value[
                        tracker.routeUnknownKey(facade.ledgerId, existingRequest.identity.requestId),
                    ]
                tracker.routeUnknownFailure(
                    snapshot = snapshot,
                    existingRequest = existingRequest,
                    message =
                        if (snapshot != null) {
                            DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                        } else {
                            "暂时无法核对入账状态，请稍后再试"
                        },
                    routePreAppendUnknown = snapshot != null,
                )
            } else {
                DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
            }
        }
    val useCase =
        darkImportConfirmUseCaseFor(useCases, row, savedRequest, routeKindOverride)
            ?: return if (existingRequest != null) {
                DarkImportConfirmResult.UnknownCommit(existingRequest, "当前版本暂不支持该类型入账")
            } else {
                DarkImportConfirmResult.Rejected("当前版本暂不支持该类型入账")
            }
    tracker.markFormalConfirmAttempt(facade.ledgerId, savedRequest.identity.requestId)
    return try {
        val result =
            when (val decisionResult = useCase.execute(savedRequest)) {
                is ImportCandidateDecisionResult.Accepted -> DarkImportConfirmResult.Accepted(decisionResult.receipt)
                is ImportCandidateDecisionResult.NoChange -> DarkImportConfirmResult.NoChange(decisionResult.receipt)
                is ImportCandidateDecisionResult.Rejected ->
                    DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(decisionResult.diagnostic.code))
            }
        tracker.clearFormalConfirmAttempt(facade.ledgerId, savedRequest.identity.requestId)
        result
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkImportConfirmResult.UnknownCommit(savedRequest, DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE)
    }
}

private fun darkImportReplayConflict(
    facade: P503LedgerFacade,
    tracker: DarkImportRequestTracker,
    row: ImportReviewRow?,
    existingRequest: ImportCandidateConfirmRequest,
): DarkImportConfirmResult? {
    val routeSnapshots = tracker.routeUnknownRequests.value
    val routeKey = tracker.routeUnknownKey(facade.ledgerId, existingRequest.identity.requestId)
    val snapshot = routeSnapshots[routeKey]
    val rowRoute = row?.route
    if (snapshot != null) {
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
        return tracker.routeUnknownFailure(snapshot, existingRequest, reason)
    }
    // Cache lost: without positive stage proof that this exact request id entered the
    // formal confirm stage, fail closed. Do not use the current row's
    // importBatchNeedsRoutePreAppend() heuristics to decide whether the route check may
    // be skipped.
    if (!tracker.hasFormalConfirmAttempt(facade.ledgerId, existingRequest.identity.requestId)) {
        val reason =
            if (row == null) {
                DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE
            } else {
                DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
            }
        return tracker.routeUnknownFailure(
            snapshot = null,
            existingRequest = existingRequest,
            message = reason,
            routePreAppendUnknown = true,
        )
    }
    // Formal stage proven: still require the current row/hash/route to bind the replay.
    if (row == null) {
        return tracker.routeUnknownFailure(
            snapshot = null,
            existingRequest = existingRequest,
            message = "暂未读取到该条明细，无法核对上次确认结果，请稍后重试核对",
            routePreAppendUnknown = false,
        )
    }
    val requestHasRoute = existingRequest.routeSequence != null
    val rowHashMatches = row.contentHash == existingRequest.expectedContentHash
    val rowRouteSequence = rowRoute?.sequence
    val routeMatches =
        if (requestHasRoute) {
            rowRouteSequence != null && rowRouteSequence == existingRequest.routeSequence
        } else {
            rowRoute == null
        }
    if (!rowHashMatches || !routeMatches) {
        val reason =
            when {
                !rowHashMatches -> "明细内容已变化，暂不重复提交，请核查明细详情"
                else -> "入账方式与原操作不一致，暂不重复提交，请核查明细详情"
            }
        return tracker.routeUnknownFailure(
            snapshot = null,
            existingRequest = existingRequest,
            message = reason,
            routePreAppendUnknown = false,
        )
    }
    return null
}
