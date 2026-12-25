package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.domain.LedgerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Per-gateway-instance memory for unresolved route pre-append requests, positive formal-confirm
 * stage proof, and route-replacement write-success notification dedup. One instance lives for the
 * lifetime of its owning gateway and is never re-created per call.
 */
internal class DarkImportRequestTracker {
    // Preserves the original route request id, authorization snapshot and expected route across
    // UI recheck calls even when the route pre-append outcome was unknown; keyed by ledger +
    // original confirm request id.
    val routeUnknownRequests = MutableStateFlow<Map<String, DarkRouteUnknownSnapshot>>(emptyMap())

    // Positive stage proof: confirm request ids observed entering a formal confirm execution in
    // this gateway instance. Cache-missing replays without this proof stay fail-closed.
    val formalConfirmAttempts = MutableStateFlow<Set<String>>(emptySet())

    // Receipts whose write-success callback already fired in this gateway instance. Structured
    // key + Mutex-guarded check-and-insert: atomic, never a delimiter-joined string collision.
    private val routeReplacementNotificationMutex = Mutex()
    private val routeReplacementWriteSuccessNotified = mutableSetOf<RouteReplacementNotificationKey>()

    fun routeUnknownKey(
        ledgerId: LedgerId,
        confirmRequestId: ImportRequestId,
    ): String = "${ledgerId.value}:${confirmRequestId.value}"

    fun markFormalConfirmAttempt(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ) {
        val key = routeUnknownKey(ledgerId, requestId)
        formalConfirmAttempts.update { it + key }
    }

    fun clearFormalConfirmAttempt(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ) {
        val key = routeUnknownKey(ledgerId, requestId)
        formalConfirmAttempts.update { it - key }
    }

    fun hasFormalConfirmAttempt(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ): Boolean = formalConfirmAttempts.value.contains(routeUnknownKey(ledgerId, requestId))

    fun rememberRouteUnknown(
        ledgerId: LedgerId,
        snapshot: DarkRouteUnknownSnapshot,
    ) {
        val key = routeUnknownKey(ledgerId, snapshot.confirmRequestId)
        routeUnknownRequests.update { current ->
            if (current[key] != null) current else current + (key to snapshot)
        }
    }

    fun routeUnknownFailure(
        snapshot: DarkRouteUnknownSnapshot?,
        existingRequest: ImportCandidateConfirmRequest,
        message: String,
        routePreAppendUnknown: Boolean = true,
    ): DarkImportConfirmResult.UnknownCommit =
        DarkImportConfirmResult.UnknownCommit(
            savedRequest = snapshot?.savedRequest ?: existingRequest,
            message = message,
            routeRequestId = snapshot?.routeRequestId,
            routePreAppendUnknown = routePreAppendUnknown,
        )

    /**
     * Atomically deduplicated write-success callback for route-replacement receipts: both the
     * direct execute path and a manual recheck that resolves to a matching receipt invalidate
     * widgets/insights/ledger exactly once per structured (ledgerId, requestId) key.
     */
    suspend fun notifyRouteReplacementWriteSuccess(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
        onWriteSuccess: () -> Unit,
    ) {
        val key = RouteReplacementNotificationKey(ledgerId, requestId)
        val first =
            routeReplacementNotificationMutex.withLock {
                routeReplacementWriteSuccessNotified.add(key)
            }
        if (first) onWriteSuccess()
    }
}
