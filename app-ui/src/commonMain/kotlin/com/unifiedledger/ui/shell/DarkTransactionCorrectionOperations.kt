package com.unifiedledger.ui.shell

import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionCommitResolution
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.toRequestSnapshot
import kotlinx.coroutines.CancellationException

internal fun correctInLease(
    facade: P503LedgerFacade,
    request: ExplicitlyConfirmedTransactionCorrection,
): DarkCorrectionResult {
    val useCase =
        facade.correctTransactionVersion
            ?: return DarkCorrectionResult.Rejected(DARK_EDIT_UNSUPPORTED_MESSAGE)
    val snapshot = request.toRequestSnapshot()
    return try {
        when (val result = useCase.execute(request)) {
            is CorrectTransactionVersionResult.Created,
            is CorrectTransactionVersionResult.NoChange,
            -> DarkCorrectionResult.Created
            CorrectTransactionVersionResult.StaleCurrentVersion ->
                DarkCorrectionResult.StaleCurrentVersion(DARK_EDIT_STALE_VERSION_MESSAGE)
            is CorrectTransactionVersionResult.RequestIdentityConflict ->
                DarkCorrectionResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
            is CorrectTransactionVersionResult.Rejected ->
                DarkCorrectionResult.Rejected(darkCorrectionRejectionMessage(result.code))
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkCorrectionResult.UnknownCommit(DARK_EDIT_UNKNOWN_COMMIT_MESSAGE, request.requestId, snapshot)
    }
}

internal fun recheckCorrectionInLease(
    facade: P503LedgerFacade,
    requestId: RequestId,
    snapshot: TransactionCorrectionRequestSnapshot,
): DarkCorrectionResult {
    val resolver =
        facade.resolveCorrectionCommitStatus
            ?: return DarkCorrectionResult.UnknownCommit(
                DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                requestId,
                snapshot,
            )
    return darkCorrectionResultFromResolution(
        requestId = requestId,
        snapshot = snapshot,
        resolution = resolver.resolve(facade.ledgerId, requestId, snapshot),
    )
}

/** Maps the snapshot-aware correction re-check resolution; never re-submits or swaps the id. */
internal fun darkCorrectionResultFromResolution(
    requestId: RequestId,
    snapshot: TransactionCorrectionRequestSnapshot,
    resolution: TransactionCorrectionCommitResolution,
): DarkCorrectionResult =
    when (resolution) {
        is TransactionCorrectionCommitResolution.MatchingReceipt -> DarkCorrectionResult.Created
        TransactionCorrectionCommitResolution.SnapshotConflict ->
            DarkCorrectionResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        TransactionCorrectionCommitResolution.Absent ->
            DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, requestId, snapshot)
        TransactionCorrectionCommitResolution.Unavailable ->
            DarkCorrectionResult.UnknownCommit(
                DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                requestId,
                snapshot,
            )
    }
