package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.ui.toRequestSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class DarkTransactionEditController(
    private val gateway: DarkLedgerReadGateway?,
    private val onUnknownRetained: (RequestId, TransactionCorrectionRequestSnapshot) -> Unit = { _, _ -> },
    private val onUnknownCleared: (RequestId, TransactionCorrectionRequestSnapshot) -> Unit = { _, _ -> },
    private val onSubmittingChange: (Boolean) -> Unit = {},
) {
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var editMessage by mutableStateOf<String?>(null)
    var unknownRequestId by mutableStateOf<RequestId?>(null)
        private set
    var unknownSnapshot by mutableStateOf<TransactionCorrectionRequestSnapshot?>(null)
        private set
    var staleVersion by mutableStateOf(false)
        private set

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChange(value)
    }

    fun clearMessage() {
        editMessage = null
    }

    fun clearForReload() {
        editMessage = null
        staleVersion = false
    }

    /** Restores an unresolved operation retained by the shell-scoped holder after reopening. */
    fun seedUnknown(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ) {
        unknownRequestId = requestId
        unknownSnapshot = snapshot
        editMessage = DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
    }

    private fun retainUnknown(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ) {
        unknownRequestId = requestId
        unknownSnapshot = snapshot
        onUnknownRetained(requestId, snapshot)
    }

    private fun clearUnknown() {
        val requestId = unknownRequestId
        val snapshot = unknownSnapshot
        unknownRequestId = null
        unknownSnapshot = null
        if (requestId != null && snapshot != null) onUnknownCleared(requestId, snapshot)
    }

    fun submit(
        request: ExplicitlyConfirmedTransactionCorrection,
        scope: CoroutineScope,
        onEditSuccess: () -> Unit = {},
    ): Boolean {
        if (gateway == null || submitting || unknownRequestId != null) return false
        // Freeze the snapshot beside the already-built request before sending anything, so an
        // exception can never strand the surface with an un-recheckable unknown outcome.
        val snapshot = request.toRequestSnapshot()
        updateSubmitting(true)
        editMessage = null
        staleVersion = false
        scope.launch { executeCorrection(request, onEditSuccess, snapshot) }
        return true
    }

    suspend fun executeCorrection(
        request: ExplicitlyConfirmedTransactionCorrection,
        onEditSuccess: () -> Unit = {},
        preResolvedSnapshot: TransactionCorrectionRequestSnapshot? = null,
    ) {
        try {
            val active = gateway ?: return
            val snapshot = preResolvedSnapshot ?: request.toRequestSnapshot()
            val result =
                try {
                    active.correctTransaction(request)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    editMessage = DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
                    retainUnknown(request.requestId, snapshot)
                    return
                }
            when (result) {
                DarkCorrectionResult.Created -> {
                    editMessage = null
                    staleVersion = false
                    clearUnknown()
                    onEditSuccess()
                }
                is DarkCorrectionResult.StaleCurrentVersion -> {
                    staleVersion = true
                    editMessage = result.message
                }
                is DarkCorrectionResult.Rejected -> {
                    staleVersion = false
                    editMessage = result.message
                }
                is DarkCorrectionResult.UnknownCommit -> {
                    staleVersion = false
                    editMessage = result.message
                    retainUnknown(result.requestId, result.snapshot)
                }
            }
        } finally {
            updateSubmitting(false)
        }
    }

    fun recheck(
        scope: CoroutineScope,
        onEditSuccess: () -> Unit = {},
    ): Boolean {
        val requestId = unknownRequestId ?: return false
        if (gateway == null || rechecking) return false
        val snapshot =
            unknownSnapshot
                ?: run {
                    editMessage = DARK_EDIT_RECHECK_SNAPSHOT_MISSING_MESSAGE
                    return false
                }
        rechecking = true
        scope.launch { executeRecheck(requestId, snapshot, onEditSuccess) }
        return true
    }

    suspend fun executeRecheck(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
        onEditSuccess: () -> Unit = {},
    ) {
        try {
            val active = gateway ?: return
            val result =
                try {
                    active.recheckCorrection(requestId, snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)
                }
            when (result) {
                DarkCorrectionResult.Created -> {
                    clearUnknown()
                    staleVersion = false
                    editMessage = null
                    onEditSuccess()
                }
                is DarkCorrectionResult.StaleCurrentVersion -> {
                    clearUnknown()
                    staleVersion = true
                    editMessage = result.message
                }
                is DarkCorrectionResult.Rejected -> {
                    clearUnknown()
                    staleVersion = false
                    editMessage = result.message
                }
                is DarkCorrectionResult.UnknownCommit -> {
                    retainUnknown(result.requestId, result.snapshot)
                    editMessage = result.message
                }
            }
        } finally {
            rechecking = false
        }
    }
}
