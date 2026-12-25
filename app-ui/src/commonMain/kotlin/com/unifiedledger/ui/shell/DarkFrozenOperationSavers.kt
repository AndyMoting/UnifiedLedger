package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.LedgerId

// ------------------------------------------------------------------ saveable frozen snapshot stores

/**
 * Ledger-scoped observable store for the frozen quick-entry UnknownCommit snapshot. The shell
 * hosts it through `rememberSaveable` (ledgerGenerationKey-keyed) and delegates cross-Activity
 * sharing to [DarkPendingOperationsHost] so recreation/process death restores the exact identity
 * while ledgerId + ledgerGenerationKey mismatches are rejected rather than trusted.
 */
internal class DarkSaveableEntryFrozenSnapshotStore(
    initialSnapshot: DarkEntryFrozenSnapshot? = null,
    private val host: DarkPendingOperationsHost? = null,
    private val ledgerGenerationKey: String = "",
    private val ledgerIdProvider: (() -> LedgerId?)? = null,
) : DarkEntryFrozenSnapshotStore {
    private var storedSnapshot by mutableStateOf(initialSnapshot)
    private var storedLedgerId by mutableStateOf(initialSnapshot?.ledgerId)

    internal var restoreFailure by mutableStateOf<DarkPendingRestoreFailure?>(null)
        private set

    private fun snapshotValidFor(
        snapshot: DarkEntryFrozenSnapshot,
        expectedLedgerId: LedgerId?,
        requireExpectedLedger: Boolean,
    ): Boolean {
        val storedLedger = snapshot.ledgerId?.takeIf { it.isNotEmpty() } ?: return false
        if (snapshot.generationKey != ledgerGenerationKey) return false
        if (snapshot.toFrozenUnknown() == null) return false
        if (snapshot is DarkEntryFrozenSnapshot.Lending && snapshot.snapshot.ledgerId.value != storedLedger) {
            return false
        }
        if (expectedLedgerId != null && storedLedger != expectedLedgerId.value) return false
        if (requireExpectedLedger && expectedLedgerId == null) return false
        return true
    }

    internal fun markRestoreFailure(failure: DarkPendingRestoreFailure) {
        restoreFailure = failure
    }

    internal fun restoreDecoded(snapshot: DarkEntryFrozenSnapshot?) {
        if (snapshot == null) {
            restoreFailure = DarkPendingRestoreFailure.Corrupted("记一笔冻结快照", "decode failed")
            return
        }
        val storedLedger = snapshot.ledgerId?.takeIf { it.isNotEmpty() }?.let(::LedgerId)
        if (storedLedger == null || !snapshotValidFor(snapshot, storedLedger, requireExpectedLedger = true)) {
            restoreFailure = DarkPendingRestoreFailure.Corrupted("记一笔冻结快照", "invalid frozen identity")
            return
        }
        storedSnapshot = snapshot
        storedLedgerId = storedLedger.value
        restoreFailure = null
        host?.writeEntrySnapshot(storedLedger, snapshot)
    }

    var snapshot: DarkEntryFrozenSnapshot?
        get() {
            if (restoreFailure != null) return null
            val requested = ledgerIdProvider?.invoke()
            val hostSnapshot =
                host?.let { active ->
                    if (requested != null) active.entrySnapshot(requested) else active.pendingEntrySnapshot()
                }
            if (hostSnapshot != null) {
                val expected = requested ?: storedLedgerId?.takeIf { it.isNotEmpty() }?.let(::LedgerId)
                if (snapshotValidFor(hostSnapshot, expected, requireExpectedLedger = requested != null)) {
                    return hostSnapshot
                }
            }
            val current = storedSnapshot ?: return null
            return current.takeIf {
                snapshotValidFor(it, ledgerIdProvider?.invoke(), requireExpectedLedger = false)
            }
        }
        set(value) {
            if (value == null) {
                storedSnapshot = null
                storedLedgerId = null
                restoreFailure = null
                host?.writeEntrySnapshot(ledgerIdProvider?.invoke(), null)
                return
            }
            val effectiveLedger =
                ledgerIdProvider?.invoke()
                    ?: value.ledgerId?.takeIf { it.isNotEmpty() }?.let(::LedgerId)
                    ?: return
            if (!snapshotValidFor(value, effectiveLedger, requireExpectedLedger = ledgerIdProvider != null)) return
            storedSnapshot = value
            storedLedgerId = effectiveLedger.value
            restoreFailure = null
            host?.writeEntrySnapshot(effectiveLedger, value)
        }

    override fun read(ledgerId: LedgerId?): DarkEntryFrozenSnapshot? {
        if (restoreFailure != null) return null
        if (ledgerId == null) return null
        host?.entrySnapshot(ledgerId)?.let { snapshot ->
            if (snapshotValidFor(snapshot, ledgerId, requireExpectedLedger = true)) return snapshot
        }
        val current = storedSnapshot ?: return null
        return current.takeIf { snapshotValidFor(it, ledgerId, requireExpectedLedger = true) }
    }

    override fun readPending(): DarkEntryFrozenSnapshot? {
        if (restoreFailure != null) return null
        host?.pendingEntrySnapshot()?.let { snapshot ->
            if (snapshotValidFor(snapshot, null, requireExpectedLedger = false)) return snapshot
        }
        val current = storedSnapshot ?: return null
        return current.takeIf { snapshotValidFor(it, null, requireExpectedLedger = false) }
    }

    override fun write(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    ) {
        if (snapshot == null) {
            if (ledgerId == null) {
                storedSnapshot = null
                storedLedgerId = null
                return
            }
            if (storedLedgerId == null || storedLedgerId == ledgerId.value) {
                storedSnapshot = null
                storedLedgerId = null
            }
            host?.writeEntrySnapshot(ledgerId, null)
            return
        }
        val effectiveLedger = ledgerId ?: return
        if (!snapshotValidFor(snapshot, effectiveLedger, requireExpectedLedger = true)) return
        storedSnapshot = snapshot
        storedLedgerId = effectiveLedger.value
        restoreFailure = null
        host?.writeEntrySnapshot(effectiveLedger, snapshot)
    }
}

internal fun darkEntryFrozenSnapshotStoreEncode(store: DarkSaveableEntryFrozenSnapshotStore): String {
    val snapshot = store.snapshot
    if (snapshot != null) return snapshot.encode()
    if (store.restoreFailure is DarkPendingRestoreFailure.Corrupted) return DARK_PENDING_CORRUPT_ENCODING
    return ""
}

internal fun darkEntryFrozenSnapshotStoreDecode(
    encoded: String,
    host: DarkPendingOperationsHost? = null,
    ledgerGenerationKey: String = "",
    ledgerIdProvider: (() -> LedgerId?)? = null,
): DarkSaveableEntryFrozenSnapshotStore {
    val store =
        DarkSaveableEntryFrozenSnapshotStore(
            host = host,
            ledgerGenerationKey = ledgerGenerationKey,
            ledgerIdProvider = ledgerIdProvider,
        )
    if (encoded.isEmpty()) return store
    if (encoded == DARK_PENDING_CORRUPT_ENCODING) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Corrupted("记一笔冻结快照", "corrupt marker"))
        return store
    }
    store.restoreDecoded(DarkEntryFrozenSnapshot.decodeOrNull(encoded))
    return store
}

internal fun darkEntryFrozenSnapshotStoreSaver(
    host: DarkPendingOperationsHost? = null,
    ledgerGenerationKey: String = "",
    ledgerIdProvider: (() -> LedgerId?)? = null,
): Saver<DarkSaveableEntryFrozenSnapshotStore, String> =
    Saver(
        save = { store -> darkEntryFrozenSnapshotStoreEncode(store) },
        restore = { encoded ->
            darkEntryFrozenSnapshotStoreDecode(encoded, host, ledgerGenerationKey, ledgerIdProvider)
        },
    )

@Composable
internal fun rememberDarkPendingOperationStores(
    pendingOperationsHost: DarkPendingOperationsHost?,
    ledgerGenerationKey: Int,
    readGateway: DarkLedgerReadGateway?,
    entryGateway: DarkEntryGateway?,
    importGateway: DarkImportGateway?,
): DarkPendingOperationStores {
    val fallbackHost = remember { DarkPendingOperationsHost() }
    val host = pendingOperationsHost ?: fallbackHost
    val stableLedgerIdProvider: () -> LedgerId? =
        remember(readGateway, entryGateway, importGateway) {
            { readGateway?.ledgerId ?: entryGateway?.currentLedgerId ?: importGateway?.ledgerId }
        }
    val generationKey = ledgerGenerationKey.toString()
    val entryStore =
        rememberSaveable(
            ledgerGenerationKey,
            host,
            saver = darkEntryFrozenSnapshotStoreSaver(host, generationKey, stableLedgerIdProvider),
        ) {
            DarkSaveableEntryFrozenSnapshotStore(
                host = host,
                ledgerGenerationKey = generationKey,
                ledgerIdProvider = stableLedgerIdProvider,
            )
        }
    val routeStore =
        rememberSaveable(
            ledgerGenerationKey,
            host,
            saver = darkRouteReplacementFrozenOperationStoreSaver(host, stableLedgerIdProvider),
        ) {
            DarkRouteReplacementFrozenOperationStore(host = host, ledgerIdProvider = stableLedgerIdProvider)
        }
    return DarkPendingOperationStores(
        host = host,
        entryStore = entryStore,
        routeStore = routeStore,
        ledgerIdProvider = stableLedgerIdProvider,
    )
}

internal data class DarkPendingOperationStores(
    val host: DarkPendingOperationsHost,
    val entryStore: DarkSaveableEntryFrozenSnapshotStore,
    val routeStore: DarkRouteReplacementFrozenOperationStore,
    val ledgerIdProvider: () -> LedgerId?,
)

internal fun darkRouteReplacementFrozenOperationStoreEncode(
    store: DarkRouteReplacementFrozenOperationStore,
): String {
    val snapshot = store.snapshot
    if (snapshot != null) return darkEncodeRouteReplacementFrozenOperationHandle(snapshot)
    if (store.restoreFailure is DarkPendingRestoreFailure.Corrupted) return DARK_PENDING_CORRUPT_ENCODING
    return ""
}

internal fun darkRouteReplacementFrozenOperationStoreDecode(
    encoded: String,
    host: DarkPendingOperationsHost? = null,
    ledgerIdProvider: (() -> LedgerId?)? = null,
): DarkRouteReplacementFrozenOperationStore {
    val store = DarkRouteReplacementFrozenOperationStore(host = host, ledgerIdProvider = ledgerIdProvider)
    if (encoded.isEmpty()) return store
    if (encoded == DARK_PENDING_CORRUPT_ENCODING) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Corrupted("入账方式冻结操作", "corrupt marker"))
        return store
    }
    val handle = darkDecodeRouteReplacementFrozenOperationHandle(encoded)
    if (handle == null) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Corrupted("入账方式冻结操作", "invalid handle"))
        return store
    }
    val hostSnapshot = host?.routeOperation(handle.request.identity.ledgerId)
    if (hostSnapshot != null && hostSnapshot.request == handle.request) {
        store.restoreDecoded(hostSnapshot)
        return store
    }
    store.restoreDecoded(
        DarkRouteReplacementFrozenOperationSnapshot(
            request = handle.request,
            transactionId = handle.transactionId,
            preview = null,
            transferAccounts = emptyList(),
            transferAccountsUnavailable = false,
            previewGeneration = handle.previewGeneration,
            message = handle.message,
            diagnostic = handle.diagnostic,
        ),
    )
    return store
}

internal fun darkRouteReplacementFrozenOperationStoreSaver(
    host: DarkPendingOperationsHost? = null,
    ledgerIdProvider: (() -> LedgerId?)? = null,
): Saver<DarkRouteReplacementFrozenOperationStore, String> =
    Saver(
        save = { store -> darkRouteReplacementFrozenOperationStoreEncode(store) },
        restore = { encoded ->
            darkRouteReplacementFrozenOperationStoreDecode(encoded, host, ledgerIdProvider)
        },
    )

internal fun darkImportSessionUndoOperationStoreEncode(
    store: DarkImportSessionUndoOperationStore,
): String {
    val snapshot = store.snapshot
    if (snapshot != null) {
        val handle = darkImportSessionUndoHandleForSnapshot(snapshot)
        return if (handle == null) DARK_PENDING_CORRUPT_ENCODING else darkEncodeImportSessionUndoRestoreHandle(handle)
    }
    if (store.restoreFailure is DarkPendingRestoreFailure.Corrupted) return DARK_PENDING_CORRUPT_ENCODING
    val expiredHandle = (store.restoreFailure as? DarkPendingRestoreFailure.Expired)?.handle
    if (expiredHandle != null) return darkEncodeImportSessionUndoRestoreHandle(expiredHandle)
    return ""
}

internal fun darkImportSessionUndoOperationStoreDecode(
    encoded: String,
    host: DarkPendingOperationsHost? = null,
): DarkImportSessionUndoOperationStore {
    val store = DarkImportSessionUndoOperationStore(host = host)
    if (encoded.isEmpty()) return store
    if (encoded == DARK_PENDING_CORRUPT_ENCODING) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Corrupted("导入撤销授权", "corrupt marker"))
        return store
    }
    val handle = darkDecodeImportSessionUndoRestoreHandle(encoded)
    if (handle == null) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Corrupted("导入撤销授权", "invalid handle"))
        return store
    }
    val hostSnapshot = host?.undoOperation(handle.ledgerId, handle.opId)
    if (hostSnapshot == null) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Expired(handle), handle = handle)
        return store
    }
    if (!darkImportSessionUndoHandleMatchesSnapshot(handle, hostSnapshot)) {
        store.markRestoreFailure(DarkPendingRestoreFailure.Corrupted("导入撤销授权", "authorization mismatch"), handle = handle)
        return store
    }
    store.restoreDecoded(handle, hostSnapshot)
    return store
}

internal fun darkImportSessionUndoOperationStoreSaver(
    host: DarkPendingOperationsHost? = null,
): Saver<DarkImportSessionUndoOperationStore, String> =
    Saver(
        save = { store -> darkImportSessionUndoOperationStoreEncode(store) },
        restore = { encoded -> darkImportSessionUndoOperationStoreDecode(encoded, host) },
    )
