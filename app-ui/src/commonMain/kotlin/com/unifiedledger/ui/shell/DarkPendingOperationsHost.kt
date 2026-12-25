package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.LedgerId

// ------------------------------------------------------------------ pending-operations host

/** Shared assessment of a saved handoff that could not be restored verbatim. */
internal sealed interface DarkPendingRestoreFailure {
    val message: String

    data class Corrupted(
        val store: String,
        val detail: String = "saved payload could not be decoded",
    ) : DarkPendingRestoreFailure {
        override val message: String get() = "保存的${store}状态已损坏，无法自动恢复。"
    }

    data class Expired(
        val handle: DarkImportSessionUndoRestoreHandle,
    ) : DarkPendingRestoreFailure {
        override val message: String get() = "撤销授权明细已失效，无法自动恢复。"
    }
}

internal const val DARK_IMPORT_SESSION_UNDO_AUTH_MARKER = "explicit_manual_save"
internal const val DARK_PENDING_CORRUPT_ENCODING = "CORRUPT_PAYLOAD_V1"
internal const val DARK_IMPORT_SESSION_UNDO_UNRECOVERABLE_MESSAGE =
    "撤销请求结果未确认，且原始授权明细已无法恢复；请勿重复撤销，请稍后在导入记录中核对。"
internal const val DARK_IMPORT_SESSION_UNDO_CORRUPTED_MESSAGE =
    "保存的撤销授权记录已损坏，未自动执行或清除；请勿重复撤销。"

/**
 * Process-scoped, observable holder for unresolved operations that must survive multi-Activity
 * handoff without putting large payloads in Android's Binder-backed saved state. Keyed per
 * `ledgerId` (and `(ledgerId, opId)` for the whole-batch undo authorization).
 */
public class DarkPendingOperationsHost {
    private var entrySnapshots by mutableStateOf<Map<String, DarkEntryFrozenSnapshot>>(emptyMap())
    private var routeOperations by mutableStateOf<Map<String, DarkRouteReplacementFrozenOperationSnapshot>>(emptyMap())
    private var undoOperations by mutableStateOf<Map<String, DarkImportSessionUndoOperationSnapshot>>(emptyMap())
    internal val reconciliationConfirmIdentityStore: InMemoryDarkReconciliationConfirmIdentityStore =
        InMemoryDarkReconciliationConfirmIdentityStore()

    internal fun entrySnapshot(ledgerId: LedgerId): DarkEntryFrozenSnapshot? = entrySnapshots[ledgerId.value]

    internal fun pendingEntrySnapshot(): DarkEntryFrozenSnapshot? = entrySnapshots.values.singleOrNull()

    internal fun writeEntrySnapshot(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    ) {
        if (snapshot == null) {
            entrySnapshots =
                if (ledgerId == null) {
                    emptyMap()
                } else {
                    entrySnapshots - ledgerId.value
                }
            return
        }
        val effective =
            ledgerId
                ?: snapshot.ledgerId?.takeIf { it.isNotEmpty() }?.let(::LedgerId)
                ?: return
        entrySnapshots = entrySnapshots + (effective.value to snapshot)
    }

    internal fun routeOperation(ledgerId: LedgerId): DarkRouteReplacementFrozenOperationSnapshot? = routeOperations[ledgerId.value]

    internal fun pendingRouteOperation(): DarkRouteReplacementFrozenOperationSnapshot? = routeOperations.values.singleOrNull()

    internal fun writeRouteOperation(
        ledgerId: LedgerId?,
        snapshot: DarkRouteReplacementFrozenOperationSnapshot?,
    ) {
        if (snapshot == null) {
            routeOperations =
                if (ledgerId == null) {
                    emptyMap()
                } else {
                    routeOperations - ledgerId.value
                }
            return
        }
        val effective = ledgerId ?: snapshot.request.identity.ledgerId
        routeOperations = routeOperations + (effective.value to snapshot)
    }

    internal fun undoOperation(
        ledgerId: String,
        opId: String,
    ): DarkImportSessionUndoOperationSnapshot? = undoOperations[undoKey(ledgerId, opId)]

    internal fun pendingUndoOperation(): DarkImportSessionUndoOperationSnapshot? = undoOperations.values.singleOrNull()

    internal fun putUndoOperation(snapshot: DarkImportSessionUndoOperationSnapshot) {
        val key = undoKey(snapshot.request.ledgerId.value, snapshot.request.requestId.value)
        undoOperations = undoOperations + (key to snapshot)
    }

    internal fun clearUndoOperation(
        ledgerId: String?,
        opId: String?,
    ) {
        if (ledgerId == null || opId == null) return
        val key = undoKey(ledgerId, opId)
        if (undoOperations.containsKey(key)) undoOperations = undoOperations - key
    }

    /** Public surface for process-holder teardown after an explicit committed restore. */
    public fun clear() {
        entrySnapshots = emptyMap()
        routeOperations = emptyMap()
        undoOperations = emptyMap()
        reconciliationConfirmIdentityStore.clearAll()
    }

    public fun hasPendingOperations(): Boolean =
        entrySnapshots.isNotEmpty() ||
            routeOperations.isNotEmpty() ||
            undoOperations.isNotEmpty() ||
            reconciliationConfirmIdentityStore.hasUnresolved(null)

    private fun undoKey(
        ledgerId: String,
        opId: String,
    ): String = "$ledgerId\u001F$opId"
}
