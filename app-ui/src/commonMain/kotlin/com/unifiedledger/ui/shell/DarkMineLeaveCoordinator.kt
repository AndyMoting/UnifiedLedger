package com.unifiedledger.ui.shell

import com.unifiedledger.ui.ImportBatchItemOutcome
import kotlinx.coroutines.CancellationException

/** Guarded-leave coordination and hoisted Unknown-state merging for [DarkMineController]. */
internal class DarkMineLeaveCoordinator(
    private val state: DarkMineCoordinatorState,
) {
    fun updateShellRestoreGuard(kind: DarkShellRestoreBlockKind?) =
        with(state) {
            if (shellRestoreBlockKind != kind) shellRestoreBlockKind = kind
        }

    fun updateSessionUndoGuard(
        busy: Boolean,
        unknown: Boolean,
    ) = with(state) {
        if (sessionUndoBusy != busy) sessionUndoBusy = busy
        if (sessionUndoUnknown != unknown) sessionUndoUnknown = unknown
    }

    fun updateTagMerchantBusy(busy: Boolean) =
        with(state) {
            if (tagMerchantBusy != busy) tagMerchantBusy = busy
        }

    fun updateBackupRestoreGuard(
        busy: Boolean,
        confirming: Boolean = false,
        terminal: Boolean = false,
    ) = with(state) {
        if (backupRestoreBusy != busy) backupRestoreBusy = busy
        if (backupRestoreConfirming != confirming) backupRestoreConfirming = confirming
        if (backupRestoreTerminal != terminal) backupRestoreTerminal = terminal
    }

    fun updateRouteReplacementGuard(
        busy: Boolean,
        unresolved: Boolean = false,
    ) = with(state) {
        if (routeReplacementBusy != busy) routeReplacementBusy = busy
        if (routeReplacementUnresolved != unresolved) routeReplacementUnresolved = unresolved
    }

    fun leaveBlockMessage(): String? =
        with(state) {
            when {
                isFormalCommitHandoffActive || sessionSwitchPending || tagMerchantBusy -> DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
                else -> null
            }
        }

    fun reportLeaveBlocked() =
        with(state) {
            val message = leaveBlockMessage() ?: return@with
            previewNotice = message
            importMessage = message
        }

    fun currentUnknownState(): DarkMineUnknownState =
        with(state) {
            DarkMineUnknownState(
                unknownRequests = unknownRequests,
                unknownRouteRequests = unknownRouteRequests,
                batchUnknownItem = batchUnknownItem,
                batchConfirmedAt = batchConfirmedAt,
            )
        }

    /**
     * M-04: merges Unknown state hoisted by the shell (or carried by a restored saved snapshot)
     * into this controller. Entries already tracked by this controller win, incoming entries only
     * fill missing facts, and candidate ids already resolved here are tombstoned so a stale copy
     * can never resurrect a resolved recheck or erase genuinely unresolved hoisted state.
     */
    fun applyHoistedUnknownState(hoisted: DarkMineUnknownState) =
        with(state) {
            val incomingRequests = hoisted.unknownRequests.filterKeys { it !in resolvedUnknownCandidateIds }
            if (incomingRequests.isNotEmpty()) {
                unknownRequests = incomingRequests + unknownRequests
            }
            val incomingRouteRequests = hoisted.unknownRouteRequests.filterKeys { it !in resolvedUnknownCandidateIds }
            if (incomingRouteRequests.isNotEmpty()) {
                unknownRouteRequests = incomingRouteRequests + unknownRouteRequests
            }
            val hoistedBatch = hoisted.batchUnknownItem
            // A real batch state is an unknown item or recorded outcomes; an orphan confirmedAt
            // restored from a legacy snapshot is neither and must not block a real incoming item.
            val hasBatchState = batchUnknownItem != null || batchResults.isNotEmpty()
            if (!hasBatchState && hoistedBatch != null) {
                batchUnknownItem = hoistedBatch
                batchConfirmedAt = hoisted.batchConfirmedAt
                batchResults = listOf(DarkImportBatchOutcome(hoistedBatch, ImportBatchItemOutcome.Unknown))
            }
        }

    fun noteLeaveConflictIfPending(): Boolean =
        with(state) {
            if (!leavePending) return@with false
            leaveConflict = true
            previewNotice = DARK_IMPORT_LEAVE_CANCELLED_MESSAGE
            true
        }

    fun beginLeave(): Boolean =
        with(state) {
            val blocked = leaveBlockMessage()
            if (blocked != null) {
                reportLeaveBlocked()
                return@with false
            }
            if (leavePending) return@with false
            leavePending = true
            leaveConflict = false
            true
        }

    /**
     * B-01: flushes dirty drafts/selections for an already-started leave, then re-checks the
     * blocking state, busy flags, Unknown state and all dirty flags after every suspension point
     * before allowing the caller to finish leaving.
     */
    suspend fun flushPreparedLeave(): Boolean =
        with(state) {
            if (!leavePending) return@with false
            if (hasUnsavedDraftChanges) {
                val flushed =
                    try {
                        flushPendingChanges()
                    } catch (cancelled: CancellationException) {
                        leavePending = false
                        leaveConflict = false
                        throw cancelled
                    } catch (_: Exception) {
                        leavePending = false
                        leaveConflict = false
                        return@with false
                    }
                if (!flushed) {
                    leavePending = false
                    leaveConflict = false
                    return@with false
                }
            }
            // Re-check AFTER the suspension: a concurrent confirm/batch/recheck/switch/intake attempt,
            // a newly active formal handoff, a dirty edit made during the flush or a newly arrived
            // Unknown state must all be re-read before finishing leave. Unknown is preserved (hoisted)
            // by the caller rather than blocking leave.
            currentUnknownState()
            val afterBlock =
                leaveBlockMessage()
            if (leaveConflict || afterBlock != null || isFormalCommitHandoffActive || sessionSwitchPending || hasUnsavedDraftChanges) {
                leavePending = false
                leaveConflict = false
                if (afterBlock != null) reportLeaveBlocked() else previewNotice = DARK_IMPORT_LEAVE_CANCELLED_MESSAGE
                return@with false
            }
            leaveConflict = false
            true
        }

    fun finishLeave() =
        with(state) {
            leavePending = false
            leaveConflict = false
        }

    fun cancelLeave() =
        with(state) {
            leavePending = false
            leaveConflict = false
        }
}
