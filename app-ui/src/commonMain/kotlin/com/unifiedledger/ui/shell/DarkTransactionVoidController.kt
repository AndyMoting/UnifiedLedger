package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class DarkTransactionVoidController(
    private val gateway: DarkLedgerReadGateway?,
    private val snapshotProvider: DarkVoidRequestSnapshotProvider? = gateway as? DarkVoidRequestSnapshotProvider,
    private val onSubmittingChange: (Boolean) -> Unit = {},
) {
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var voidMessage by mutableStateOf<String?>(null)
    var unknownRequestId by mutableStateOf<RequestId?>(null)
        private set
    var unknownSnapshot by mutableStateOf<TransactionVoidRequestSnapshot?>(null)
        private set

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChange(value)
    }

    fun clearMessage() {
        voidMessage = null
    }

    private fun resolveSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? =
        try {
            snapshotProvider?.requestVoidSnapshot(transactionId, reason)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }

    fun submit(
        transactionId: TransactionId,
        reason: VoidReason,
        newRequestId: () -> RequestId,
        scope: CoroutineScope,
        onVoidSuccess: () -> Unit = {},
    ): Boolean {
        if (gateway == null || submitting || unknownRequestId != null) return false
        // Acquire the recheckable snapshot before sending anything; without one an exception would
        // strand the UI on an unknowable outcome with no usable 「核对结果」 action.
        val snapshot =
            resolveSnapshot(transactionId, reason)
                ?: run {
                    voidMessage = DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE
                    return false
                }
        val requestId = newRequestId()
        updateSubmitting(true)
        voidMessage = null
        scope.launch { executeVoid(transactionId, reason, requestId, onVoidSuccess, snapshot) }
        return true
    }

    suspend fun executeVoid(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        onVoidSuccess: () -> Unit = {},
        preResolvedSnapshot: TransactionVoidRequestSnapshot? = null,
    ) {
        try {
            val active = gateway ?: return
            val snapshot = preResolvedSnapshot ?: resolveSnapshot(transactionId, reason)
            if (snapshot == null) {
                voidMessage = DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE
                return
            }
            val result =
                try {
                    active.voidTransaction(transactionId, reason, requestId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    voidMessage = DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                    unknownRequestId = requestId
                    unknownSnapshot = snapshot
                    return
                }
            when (result) {
                DarkVoidResult.Created -> onVoidSuccess()
                is DarkVoidResult.Rejected -> voidMessage = result.message
                is DarkVoidResult.UnknownCommit -> {
                    voidMessage = result.message
                    unknownRequestId = result.requestId
                    unknownSnapshot = result.snapshot
                }
            }
        } finally {
            updateSubmitting(false)
        }
    }

    fun recheck(
        scope: CoroutineScope,
        onVoidSuccess: () -> Unit = {},
    ): Boolean {
        val requestId = unknownRequestId ?: return false
        if (gateway == null || rechecking) return false
        val snapshot =
            unknownSnapshot
                ?: run {
                    voidMessage = DARK_VOID_RECHECK_SNAPSHOT_MISSING_MESSAGE
                    return false
                }
        rechecking = true
        scope.launch { executeRecheck(requestId, snapshot, onVoidSuccess) }
        return true
    }

    suspend fun executeRecheck(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
        onVoidSuccess: () -> Unit = {},
    ) {
        try {
            val active = gateway ?: return
            val result =
                try {
                    active.recheckVoid(requestId, snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkVoidResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)
                }
            when (result) {
                DarkVoidResult.Created -> onVoidSuccess()
                is DarkVoidResult.Rejected -> {
                    unknownRequestId = null
                    unknownSnapshot = null
                    voidMessage = result.message
                }
                is DarkVoidResult.UnknownCommit -> {
                    unknownRequestId = result.requestId
                    unknownSnapshot = result.snapshot
                    voidMessage = result.message
                }
            }
        } finally {
            rechecking = false
        }
    }
}
