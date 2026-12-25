package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidCommitResolution
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

internal fun voidInLease(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
    reason: VoidReason,
    requestId: RequestId,
): DarkVoidResult {
    val snapshot =
        TransactionVoidRequestSnapshot(
            ledgerId = facade.ledgerId,
            transactionId = transactionId,
            factKind = TransactionVoidFactKind.VOID,
            reason = reason,
        )
    val useCase =
        facade.voidTransaction
            ?: return DarkVoidResult.Rejected(DARK_VOID_UNSUPPORTED_MESSAGE)
    val request =
        VoidTransactionRequest(
            ledgerId = facade.ledgerId,
            requestId = requestId,
            transactionId = transactionId,
            reason = reason,
            confirmation = ExplicitManualSave,
        )
    return try {
        when (val result = useCase.execute(request)) {
            is VoidTransactionResult.Created,
            is VoidTransactionResult.NoChange,
            -> DarkVoidResult.Created
            is VoidTransactionResult.Rejected ->
                DarkVoidResult.Rejected(darkVoidRejectionMessage(result.code))
            is VoidTransactionResult.RequestIdentityConflict ->
                DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkVoidResult.UnknownCommit(DARK_VOID_UNKNOWN_COMMIT_MESSAGE, requestId, snapshot)
    }
}

internal fun recheckVoidInLease(
    facade: P503LedgerFacade,
    requestId: RequestId,
    snapshot: TransactionVoidRequestSnapshot,
): DarkVoidResult {
    val resolver =
        facade.resolveVoidCommitStatus
            ?: return DarkVoidResult.UnknownCommit(
                DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                requestId,
                snapshot,
            )
    return when (val resolution = resolver.resolve(facade.ledgerId, requestId, snapshot)) {
        is TransactionVoidCommitResolution.MatchingReceipt -> DarkVoidResult.Created
        TransactionVoidCommitResolution.SnapshotConflict ->
            DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        TransactionVoidCommitResolution.Absent ->
            DarkVoidResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, requestId, snapshot)
        TransactionVoidCommitResolution.Unavailable ->
            DarkVoidResult.UnknownCommit(
                DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                requestId,
                snapshot,
            )
    }
}
