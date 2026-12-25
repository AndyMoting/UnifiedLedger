package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

private fun TransactionVoidRequestSnapshot.matchesLeasedRestore(
    ledgerId: LedgerId,
    transactionId: TransactionId,
    reason: VoidReason,
): Boolean =
    this.ledgerId == ledgerId &&
        this.transactionId == transactionId &&
        factKind == TransactionVoidFactKind.RESTORE &&
        this.reason == reason

internal fun loadRecycleBinInLease(facade: P503LedgerFacade): DarkRecycleBinResult {
    val query =
        facade.queryRecycleBin
            ?: return DarkRecycleBinResult.Unavailable(DARK_RECYCLE_BIN_UNWIRED_MESSAGE)
    return darkRecycleBinResultFrom(query.query())
}

internal fun restoreInLease(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
    reason: VoidReason,
    requestId: RequestId,
    snapshot: TransactionVoidRequestSnapshot,
): DarkVoidResult {
    if (!snapshot.matchesLeasedRestore(facade.ledgerId, transactionId, reason)) {
        return DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
    }
    val useCase =
        facade.restoreTransaction
            ?: return DarkVoidResult.Rejected(DARK_RESTORE_UNSUPPORTED_MESSAGE)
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
                DarkVoidResult.Rejected(darkRestoreRejectionMessage(result.code))
            is VoidTransactionResult.RequestIdentityConflict ->
                DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkVoidResult.UnknownCommit(DARK_VOID_UNKNOWN_COMMIT_MESSAGE, requestId, snapshot)
    }
}
