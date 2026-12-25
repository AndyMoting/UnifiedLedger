package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId

/*
 * Wiring glue for Features #3 / #4 / #6 that must stay out of the already-large DarkLedgerShell
 * body: the transient overlay/prefill holder and the pure detail-action visibility decisions.
 */

/** Shell-scoped state that resets whenever `ledgerGenerationKey` increments. */
internal class DarkShellRemaining6State {
    var annotationEditTransactionId by mutableStateOf<String?>(null)
    var routeReplacementTransactionId by mutableStateOf<String?>(null)
    var routeReplacementActive by mutableStateOf(false)
    var showLendingPositions by mutableStateOf(false)
    var quickEntryPrefillOriginalTransactionId by mutableStateOf<String?>(null)
    var quickEntryPrefillCounterpartyId by mutableStateOf<String?>(null)

    fun openRouteReplacement(transactionId: String?) {
        routeReplacementTransactionId = transactionId
        routeReplacementActive = true
    }

    fun closeRouteReplacement() {
        routeReplacementTransactionId = null
        routeReplacementActive = false
    }

    fun clearTransientOverlays() {
        annotationEditTransactionId = null
        closeRouteReplacement()
        showLendingPositions = false
    }

    fun clearQuickEntryPrefill() {
        quickEntryPrefillOriginalTransactionId = null
        quickEntryPrefillCounterpartyId = null
    }

    fun prepareQuickEntry(
        originalTransactionId: String?,
        counterpartyId: String?,
    ) {
        clearTransientOverlays()
        quickEntryPrefillOriginalTransactionId = originalTransactionId
        quickEntryPrefillCounterpartyId = counterpartyId
    }
}

/** Refund action is offered only for a non-voided ordinary expense and a wired refund entry. */
internal fun darkDetailRefundActionVisible(
    detail: DarkTransactionDetailData,
    entryRefundAvailable: Boolean,
): Boolean = entryRefundAvailable && !detail.isVoided && detail.kind == TransactionKind.EXPENSE

/** Annotation edit action is offered only when the annotation write surface is wired. */
internal fun darkDetailAnnotationActionVisible(
    detail: DarkTransactionDetailData,
    annotationAvailable: Boolean,
): Boolean = annotationAvailable && !detail.isVoided

/** Route-replacement action is offered only after the detail's own preview answered Available. */
internal fun darkDetailRouteReplacementActionVisible(
    detail: DarkTransactionDetailData,
    routeReplacementPreviewAvailable: Boolean,
): Boolean = routeReplacementPreviewAvailable && !detail.isVoided

/** Shared mutual-exclusion gate for detail quick actions while an edit/void is active or unresolved. */
internal fun darkDetailActionsEnabled(
    anySubmitting: Boolean,
    voidUnresolved: Boolean,
    editUnresolved: Boolean,
): Boolean = !anySubmitting && !voidUnresolved && !editUnresolved

/** Clears every shell busy flag owned by the remaining feature overlays. */
internal fun darkShellResetRemaining6Busy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        quickEntryBusy = false,
        quickEntryUnknownCommit = false,
        annotationEditingBusy = false,
        routeReplacementBusy = false,
        routeReplacementUnresolved = false,
        importSessionBusy = false,
        importSessionUnknownPending = false,
        tagMerchantBusy = false,
        budgetSubmitting = false,
        reconciliationBusy = false,
        reconciliationUnresolved = false,
    )

/** Shared restore guard classification derived from the one authoritative shell busy state. */
internal enum class DarkShellRestoreBlockKind {
    BUSY,
    UNKNOWN,
    DRAFT,
}

internal fun darkShellRestoreBlockKind(busy: DarkShellBusyState): DarkShellRestoreBlockKind? =
    when {
        busy.quickEntryUnknownCommit ||
            busy.importUnknownPending ||
            busy.routeReplacementUnresolved ||
            busy.importSessionUnknownPending ||
            busy.reconciliationUnresolved -> DarkShellRestoreBlockKind.UNKNOWN
        busy.quickEntryHasUnsavedInput || busy.importUnsavedDrafts -> DarkShellRestoreBlockKind.DRAFT
        busy.quickEntryBusy ||
            busy.importInProgress ||
            busy.exportRunning ||
            busy.backupExportRunning ||
            busy.restorePreflightRunning ||
            busy.restoreConfirmRunning ||
            busy.categoryManagementBusy ||
            busy.templateDownloadRunning ||
            busy.annotationEditingBusy ||
            busy.routeReplacementBusy ||
            busy.importSessionBusy ||
            busy.tagMerchantBusy ||
            busy.budgetSubmitting ||
            busy.reconciliationBusy -> DarkShellRestoreBlockKind.BUSY
        else -> null
    }

internal fun darkShellDockVisible(
    showMine: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    annotationEditActive: Boolean,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    detailActive: Boolean,
    accountActive: Boolean,
): Boolean =
    !showMine &&
        !showSearch &&
        !showRecycleBin &&
        !annotationEditActive &&
        !routeReplacementActive &&
        !showLendingPositions &&
        !detailActive &&
        !accountActive

internal fun darkShellShowMineAvatar(
    detailActive: Boolean,
    accountActive: Boolean,
    annotationEditActive: Boolean,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    showEntrySheet: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean,
): Boolean =
    !detailActive &&
        !accountActive &&
        !annotationEditActive &&
        !routeReplacementActive &&
        !showLendingPositions &&
        !showEntrySheet &&
        !showSearch &&
        !showRecycleBin

/** Best-effort transaction identity for a frozen route-replacement operation. */
internal fun darkRouteReplacementFrozenTransactionId(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot?,
): String? = snapshot?.transactionId?.value ?: snapshot?.preview?.transactionId?.value

internal fun darkRouteReplacementSheetVisible(
    entryVisible: Boolean,
    loading: Boolean,
    unresolved: Boolean,
): Boolean = entryVisible || loading || unresolved

internal fun darkRouteReplacementShouldAutoReopen(
    frozenSnapshotPresent: Boolean,
    active: Boolean,
    transactionId: String?,
): Boolean = frozenSnapshotPresent && !active && transactionId == null

internal fun darkShellHoistedUnknownState(
    unknownRequestsEncoded: String,
    unknownRouteRequestsEncoded: String,
    batchUnknownItemEncoded: String,
    batchConfirmedAt: String,
): DarkMineUnknownState =
    DarkMineUnknownState(
        unknownRequests = darkDecodeUnknownRequests(unknownRequestsEncoded),
        unknownRouteRequests = darkDecodeUnknownRouteRequests(unknownRouteRequestsEncoded),
        batchUnknownItem = darkDecodeBatchItem(batchUnknownItemEncoded),
        batchConfirmedAt = batchConfirmedAt.takeIf { it.isNotBlank() },
    )

internal fun darkShellHoistedUnknownCount(state: DarkMineUnknownState): Int =
    if (state.batchUnknownItem != null) {
        1
    } else {
        (state.unknownRequests.keys + state.unknownRouteRequests.keys).toSet().size
    }

/** Unified dismissal predicate for the quick-entry surface and its Android Back guard. */
internal fun darkQuickEntryDismissBlocked(
    busy: DarkShellBusyState,
    frozenSnapshotPresent: Boolean = false,
): Boolean = busy.quickEntryBusy || busy.quickEntryUnknownCommit || frozenSnapshotPresent

/** True while a frozen route-replacement operation is still unresolved and can be rechecked. */
internal fun darkRouteReplacementUnresolved(
    controllerUnresolved: Boolean,
    storeHasFrozenOperation: Boolean,
): Boolean = controllerUnresolved || storeHasFrozenOperation

/** Keeps the shell route-replacement busy/unresolved flags in sync with controller + hoisted store. */
internal fun darkSyncRouteReplacementBusy(
    current: DarkShellBusyState,
    controllerBusy: Boolean,
    controllerUnresolved: Boolean,
    storeHasFrozenOperation: Boolean,
): DarkShellBusyState =
    current.copy(
        routeReplacementBusy = controllerBusy,
        routeReplacementUnresolved = darkRouteReplacementUnresolved(controllerUnresolved, storeHasFrozenOperation),
    )

/** Android Back dispatch target after nested overlay handlers have had first refusal. */
internal sealed interface DarkShellAndroidBackAction {
    data class InvokeAccountNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class InvokeInsightsNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class DismissOverlay(
        val overlay: DarkShellOverlay,
    ) : DarkShellAndroidBackAction

    data object Unhandled : DarkShellAndroidBackAction
}

/**
 * Pure Android Back priority: an open account flow's nested reconciliation handler wins over
 * dismissing the account flow, and the Insights budget handler wins over the tab/app back fallback
 * whenever no higher-priority modal overlay (or Mine) is on top.
 */
internal fun darkShellAndroidBackAction(
    topOverlay: DarkShellOverlay?,
    showMine: Boolean,
    selectedTab: DarkShellTab,
    accountNestedBackHandler: (() -> Boolean)?,
    insightsNestedBackHandler: (() -> Boolean)?,
): DarkShellAndroidBackAction {
    val accountHandler = accountNestedBackHandler
    val insightsHandler = insightsNestedBackHandler
    return when {
        topOverlay == DarkShellOverlay.ACCOUNT && accountHandler != null ->
            DarkShellAndroidBackAction.InvokeAccountNested(accountHandler)
        topOverlay != null -> DarkShellAndroidBackAction.DismissOverlay(topOverlay)
        showMine -> DarkShellAndroidBackAction.Unhandled
        selectedTab == DarkShellTab.INSIGHTS && insightsHandler != null ->
            DarkShellAndroidBackAction.InvokeInsightsNested(insightsHandler)
        else -> DarkShellAndroidBackAction.Unhandled
    }
}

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

// ------------------------------------------------------------------ snapshot codecs

private const val SHELL_CODEC_NULL = "~"
private const val SHELL_CODEC_PRESENT = "+"

private fun shellCodecEscape(value: String): String =
    buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '%' -> append("%25")
                '\u001F' -> append("%1F")
                '\u001E' -> append("%1E")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

/**
 * Strict escape decoder: every `%` must begin a valid `%XX` byte escape, and each contiguous run
 * of byte escapes must be well-formed UTF-8. Returns null on malformed input so callers treat the
 * saved payload as corrupted instead of substituting U+FFFD or passing raw bytes through.
 */
internal fun shellCodecUnescape(value: String): String? {
    if (!value.contains('%')) return value
    val builder = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch != '%') {
            builder.append(ch)
            index += 1
            continue
        }
        val bytes = ArrayList<Int>()
        while (index < value.length && value[index] == '%') {
            if (index + 2 >= value.length) return null
            val high = value[index + 1].digitToIntOrNull(16) ?: return null
            val low = value[index + 2].digitToIntOrNull(16) ?: return null
            bytes += (high shl 4) or low
            index += 3
        }
        val decoded = shellCodecDecodeStrictUtf8(bytes) ?: return null
        builder.append(decoded)
    }
    return builder.toString()
}

private fun shellCodecDecodeStrictUtf8(bytes: List<Int>): String? {
    val builder = StringBuilder(bytes.size)
    var index = 0

    fun continuation(at: Int): Int? {
        if (at >= bytes.size) return null
        val value = bytes[at]
        if (value !in 0x80..0xBF) return null
        return value and 0x3F
    }
    while (index < bytes.size) {
        val lead = bytes[index]
        when {
            lead < 0x80 -> {
                builder.append(lead.toChar())
                index += 1
            }
            lead in 0xC2..0xDF -> {
                val first = continuation(index + 1) ?: return null
                builder.append((((lead and 0x1F) shl 6) or first).toChar())
                index += 2
            }
            lead in 0xE0..0xEF -> {
                if (index + 2 >= bytes.size) return null
                val second = bytes[index + 1]
                val validSecond =
                    when (lead) {
                        0xE0 -> second in 0xA0..0xBF
                        0xED -> second in 0x80..0x9F
                        else -> second in 0x80..0xBF
                    }
                if (!validSecond) return null
                val third = continuation(index + 2) ?: return null
                val codePoint = ((lead and 0x0F) shl 12) or ((second and 0x3F) shl 6) or third
                builder.append(codePoint.toChar())
                index += 3
            }
            lead in 0xF0..0xF4 -> {
                if (index + 3 >= bytes.size) return null
                val second = bytes[index + 1]
                val validSecond =
                    when (lead) {
                        0xF0 -> second in 0x90..0xBF
                        0xF4 -> second in 0x80..0x8F
                        else -> second in 0x80..0xBF
                    }
                if (!validSecond) return null
                val third = continuation(index + 2) ?: return null
                val fourth = continuation(index + 3) ?: return null
                val codePoint =
                    ((lead and 0x07) shl 18) or
                        ((second and 0x3F) shl 12) or
                        (third shl 6) or
                        fourth
                if (codePoint > 0x10FFFF) return null
                val pair = codePoint - 0x10000
                builder.append((0xD800 + (pair shr 10)).toChar())
                builder.append((0xDC00 + (pair and 0x3FF)).toChar())
                index += 4
            }
            else -> return null
        }
    }
    return builder.toString()
}

private fun shellCodecJoin(fields: List<String>): String = fields.joinToString("\u001F") { shellCodecEscape(it) }

internal fun shellCodecSplit(value: String): List<String>? {
    if (value.isEmpty()) return emptyList()
    val parts = value.split('\u001F')
    val fields = ArrayList<String>(parts.size)
    for (part in parts) {
        fields += shellCodecUnescape(part) ?: return null
    }
    return fields
}

internal fun shellCodecJoinList(items: List<String>): String = "${items.size}|" + items.joinToString("\u001E") { shellCodecEscape(it) }

internal fun shellCodecSplitList(value: String): List<String>? {
    val separator = value.indexOf('|')
    if (separator <= 0) return null
    val count = value.substring(0, separator).toIntOrNull() ?: return null
    if (count < 0) return null
    val body = value.substring(separator + 1)
    if (count == 0) return if (body.isEmpty()) emptyList() else null
    val parts = body.split('\u001E')
    if (parts.size != count) return null
    val items = ArrayList<String>(count)
    for (part in parts) {
        items += shellCodecUnescape(part) ?: return null
    }
    return items
}

private fun shellCodecNullable(value: String?): String = if (value == null) SHELL_CODEC_NULL else SHELL_CODEC_PRESENT + value

private fun shellCodecDecodeNullable(field: String): String? =
    when {
        field == SHELL_CODEC_NULL -> null
        field.startsWith(SHELL_CODEC_PRESENT) -> field.substring(SHELL_CODEC_PRESENT.length)
        else -> null
    }

private fun shellCodecIsValidNullable(field: String): Boolean = field == SHELL_CODEC_NULL || field.startsWith(SHELL_CODEC_PRESENT)

private fun shellCodecBool(value: Boolean): String = if (value) "1" else "0"

private fun shellCodecDecodeBool(field: String): Boolean? =
    when (field) {
        "1" -> true
        "0" -> false
        else -> null
    }

// ---- route replacement snapshot / bounded request handle

internal data class DarkRouteReplacementFrozenHandle(
    val request: ImportRouteReplacementRequest,
    val transactionId: TransactionId?,
    val previewGeneration: Int?,
    val message: String?,
    val diagnostic: String?,
)

/**
 * Bounded saved-state representation: carries the exact frozen request plus small scalars, never
 * the preview or transferAccount lists (those live only in [DarkPendingOperationsHost] memory).
 */
internal fun darkEncodeRouteReplacementFrozenOperationHandle(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot,
): String =
    shellCodecJoin(
        listOf(
            "RRS2",
            encodeRouteReplacementRequest(snapshot.request),
            shellCodecNullable(snapshot.transactionId?.value),
            shellCodecNullable(snapshot.previewGeneration?.toString()),
            shellCodecNullable(snapshot.message),
            shellCodecNullable(snapshot.diagnostic),
        ),
    )

internal fun darkDecodeRouteReplacementFrozenOperationHandle(
    encoded: String,
): DarkRouteReplacementFrozenHandle? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 6 || fields[0] != "RRS2") return null
    val request = decodeRouteReplacementRequest(fields[1]) ?: return null
    if (
        !shellCodecIsValidNullable(fields[2]) ||
        !shellCodecIsValidNullable(fields[3]) ||
        !shellCodecIsValidNullable(fields[4]) ||
        !shellCodecIsValidNullable(fields[5])
    ) {
        return null
    }
    val transactionId = shellCodecDecodeNullable(fields[2])?.takeIf { it.isNotEmpty() }?.let(::TransactionId)
    val previewGeneration =
        shellCodecDecodeNullable(fields[3])?.let { token -> token.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
    return DarkRouteReplacementFrozenHandle(
        request = request,
        transactionId = transactionId,
        previewGeneration = previewGeneration,
        message = shellCodecDecodeNullable(fields[4]),
        diagnostic = shellCodecDecodeNullable(fields[5]),
    )
}

internal fun darkEncodeRouteReplacementFrozenOperationSnapshot(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot,
): String = darkEncodeRouteReplacementFrozenOperationHandle(snapshot)

/**
 * Legacy full-snapshot decode retained for explicit callers; the shell's saveable store always
 * uses the bounded [darkEncodeRouteReplacementFrozenOperationHandle] path instead.
 */
internal fun darkDecodeRouteReplacementFrozenOperationSnapshot(
    encoded: String,
): DarkRouteReplacementFrozenOperationSnapshot? {
    val handle = darkDecodeRouteReplacementFrozenOperationHandle(encoded) ?: return null
    return DarkRouteReplacementFrozenOperationSnapshot(
        request = handle.request,
        transactionId = handle.transactionId,
        preview = null,
        transferAccounts = emptyList(),
        transferAccountsUnavailable = false,
        previewGeneration = handle.previewGeneration,
        message = handle.message,
        diagnostic = handle.diagnostic,
    )
}

private fun encodeRouteReplacementRequest(request: ImportRouteReplacementRequest): String =
    shellCodecJoin(
        listOf(
            "req",
            request.identity.ledgerId.value,
            request.identity.requestId.value,
            request.candidateId.value,
            request.expectedContentHash,
            request.expectedLatestRouteSequence.toString(),
            request.expectedCurrentVersionId.value,
            encodeRouteReplacementTarget(request.target),
            request.createdAt,
        ),
    )

private fun decodeRouteReplacementRequest(encoded: String): ImportRouteReplacementRequest? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 9 || fields[0] != "req") return null
    if (
        fields[1].isEmpty() ||
        fields[2].isEmpty() ||
        fields[3].isEmpty() ||
        fields[4].isEmpty() ||
        fields[6].isEmpty() ||
        fields[8].isEmpty()
    ) {
        return null
    }
    val expectedLatestRouteSequence = fields[5].toIntOrNull()?.takeIf { it >= 0 } ?: return null
    val target = decodeRouteReplacementTarget(fields[7]) ?: return null
    return ImportRouteReplacementRequest(
        identity = ImportRequestIdentity(LedgerId(fields[1]), ImportRequestId(fields[2])),
        candidateId = ImportCandidateId(fields[3]),
        expectedContentHash = fields[4],
        expectedLatestRouteSequence = expectedLatestRouteSequence,
        expectedCurrentVersionId = TransactionVersionId(fields[6]),
        target = target,
        createdAt = fields[8],
    )
}

private fun encodeRouteReplacementTarget(target: ImportRouteReplacementTarget): String =
    when (target) {
        is ImportRouteReplacementTarget.CompleteOwnTransfer ->
            shellCodecJoin(listOf("T", target.fromAccountId.value, target.toAccountId.value))
        is ImportRouteReplacementTarget.LinkedRefund ->
            shellCodecJoin(listOf("L", target.originalTransactionId.value, target.destinationAccountId.value))
    }

private fun decodeRouteReplacementTarget(encoded: String): ImportRouteReplacementTarget? {
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 3 && fields[0] == "T" && fields[1].isNotEmpty() && fields[2].isNotEmpty() ->
            ImportRouteReplacementTarget.CompleteOwnTransfer(
                fromAccountId = AccountId(fields[1]),
                toAccountId = AccountId(fields[2]),
            )
        fields.size == 3 && fields[0] == "L" && fields[1].isNotEmpty() && fields[2].isNotEmpty() ->
            ImportRouteReplacementTarget.LinkedRefund(
                originalTransactionId = TransactionId(fields[1]),
                destinationAccountId = AccountId(fields[2]),
            )
        else -> null
    }
}

private fun encodeRouteReplacementPreview(preview: ImportRouteReplacementPreview): String =
    shellCodecJoin(
        listOf(
            "prv",
            preview.candidateId.value,
            preview.transactionId.value,
            preview.candidateKind,
            preview.providerFormat,
            preview.sourceId,
            shellCodecNullable(preview.sourceRouteKind),
            preview.currentVersionId.value,
            preview.expectedContentHash,
            preview.authorizedRouteSequence.toString(),
            preview.latestRouteSequence.toString(),
            preview.direction.name,
            shellCodecJoinList(preview.legs.map(::encodeRouteReplacementPreviewLeg)),
            encodeRouteReplacementPreviewOffer(preview.offer),
        ),
    )

private fun decodeRouteReplacementPreview(encoded: String): ImportRouteReplacementPreview? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 14 || fields[0] != "prv") return null
    if (!shellCodecIsValidNullable(fields[6])) return null
    val direction =
        ImportRouteReplacementPreviewDirection.entries.firstOrNull { it.name == fields[11] } ?: return null
    val legTokens = shellCodecSplitList(fields[12]) ?: return null
    val legs = ArrayList<ImportRouteReplacementPreviewLeg>()
    for (token in legTokens) {
        legs += decodeRouteReplacementPreviewLeg(token) ?: return null
    }
    val offer = decodeRouteReplacementPreviewOffer(fields[13]) ?: return null
    return ImportRouteReplacementPreview(
        candidateId = ImportCandidateId(fields[1]),
        transactionId = TransactionId(fields[2]),
        candidateKind = fields[3],
        providerFormat = fields[4],
        sourceId = fields[5],
        sourceRouteKind = shellCodecDecodeNullable(fields[6]),
        currentVersionId = TransactionVersionId(fields[7]),
        expectedContentHash = fields[8],
        authorizedRouteSequence = fields[9].toIntOrNull() ?: return null,
        latestRouteSequence = fields[10].toIntOrNull() ?: return null,
        direction = direction,
        legs = legs,
        offer = offer,
    )
}

private fun encodeRouteReplacementPreviewLeg(leg: ImportRouteReplacementPreviewLeg): String =
    shellCodecJoin(
        listOf(
            leg.accountId.value,
            leg.amountMinor.toString(),
            leg.currencyCode,
            leg.currencyPrecision.toString(),
            leg.role.name,
        ),
    )

private fun decodeRouteReplacementPreviewLeg(encoded: String): ImportRouteReplacementPreviewLeg? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 5) return null
    val role = ImportRouteReplacementPreviewLegRole.entries.firstOrNull { it.name == fields[4] } ?: return null
    return ImportRouteReplacementPreviewLeg(
        accountId = AccountId(fields[0]),
        amountMinor = fields[1].toLongOrNull() ?: return null,
        currencyCode = fields[2],
        currencyPrecision = fields[3].toIntOrNull() ?: return null,
        role = role,
    )
}

private fun encodeRouteReplacementPreviewOffer(offer: ImportRouteReplacementPreviewOffer): String =
    when (offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
            shellCodecJoin(
                listOf(
                    "T",
                    shellCodecNullable(offer.fixedFromAccountId?.value),
                    shellCodecNullable(offer.fixedToAccountId?.value),
                    offer.routeKindStorage,
                ),
            )
        is ImportRouteReplacementPreviewOffer.LinkedRefund ->
            shellCodecJoin(
                listOf(
                    "L",
                    offer.destinationAccountId.value,
                    offer.routeKindStorage,
                ),
            )
    }

private fun decodeRouteReplacementPreviewOffer(encoded: String): ImportRouteReplacementPreviewOffer? {
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 4 && fields[0] == "T" -> {
            if (!shellCodecIsValidNullable(fields[1]) || !shellCodecIsValidNullable(fields[2])) return null
            ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(
                fixedFromAccountId = shellCodecDecodeNullable(fields[1])?.takeIf { it.isNotEmpty() }?.let(::AccountId),
                fixedToAccountId = shellCodecDecodeNullable(fields[2])?.takeIf { it.isNotEmpty() }?.let(::AccountId),
                routeKindStorage = fields[3],
            )
        }
        fields.size == 3 && fields[0] == "L" && fields[1].isNotEmpty() ->
            ImportRouteReplacementPreviewOffer.LinkedRefund(
                destinationAccountId = AccountId(fields[1]),
                routeKindStorage = fields[2],
            )
        else -> null
    }
}

private fun encodePaymentAccountOption(option: PaymentAccountOption): String =
    shellCodecJoin(
        listOf(
            option.accountId.value,
            option.currency.code,
            option.currency.precision.toString(),
            option.label,
        ),
    )

private fun decodePaymentAccountOption(encoded: String): PaymentAccountOption? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 4) return null
    val precision = fields[2].toIntOrNull() ?: return null
    val currency = runCatching { CurrencyUnit(fields[1], precision) }.getOrNull() ?: return null
    return PaymentAccountOption(
        accountId = AccountId(fields[0]),
        currency = currency,
        label = fields[3],
    )
}

// ---- import-session undo snapshot

/**
 * Tiny bounded handoff for an authorized whole-batch undo operation. The Android Bundle only ever
 * carries this ~200-byte handle (never the up-to-10,000 member authorization list); the exact
 * request/detail/preview stay inside [DarkPendingOperationsHost] memory.
 */
internal data class DarkImportSessionUndoRestoreHandle(
    val opId: String,
    val ledgerId: String,
    val requestId: String,
    val sessionId: String,
    val previewGeneration: Int?,
    val memberCount: Int,
    val authMarker: String,
)

internal fun darkEncodeImportSessionUndoRestoreHandle(handle: DarkImportSessionUndoRestoreHandle): String =
    shellCodecJoin(
        listOf(
            "UOS2",
            handle.opId,
            handle.ledgerId,
            handle.requestId,
            handle.sessionId,
            shellCodecNullable(handle.previewGeneration?.toString()),
            handle.memberCount.toString(),
            handle.authMarker,
        ),
    )

internal fun darkDecodeImportSessionUndoRestoreHandle(encoded: String): DarkImportSessionUndoRestoreHandle? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 8 || fields[0] != "UOS2") return null
    val opId = fields[1]
    val ledgerId = fields[2]
    val requestId = fields[3]
    val sessionId = fields[4]
    if (opId.isEmpty() || ledgerId.isEmpty() || requestId.isEmpty() || sessionId.isEmpty()) return null
    if (opId != requestId) return null
    if (!shellCodecIsValidNullable(fields[5])) return null
    val previewGeneration =
        shellCodecDecodeNullable(fields[5])?.let { token ->
            token.toIntOrNull()?.takeIf { it >= 0 } ?: return null
        }
    val memberCount = fields[6].toIntOrNull() ?: return null
    if (memberCount <= 0) return null
    if (fields[7] != DARK_IMPORT_SESSION_UNDO_AUTH_MARKER) return null
    return DarkImportSessionUndoRestoreHandle(
        opId = opId,
        ledgerId = ledgerId,
        requestId = requestId,
        sessionId = sessionId,
        previewGeneration = previewGeneration,
        memberCount = memberCount,
        authMarker = fields[7],
    )
}

internal fun darkImportSessionUndoHandleForSnapshot(
    snapshot: DarkImportSessionUndoOperationSnapshot,
): DarkImportSessionUndoRestoreHandle? {
    val request = snapshot.request
    if (request.ledgerId.value.isEmpty() || request.requestId.value.isEmpty() || request.inputRef.isEmpty()) {
        return null
    }
    if (request.members.isEmpty() || !request.members.all(::darkImportSessionUndoMemberValid)) return null
    return DarkImportSessionUndoRestoreHandle(
        opId = request.requestId.value,
        ledgerId = request.ledgerId.value,
        requestId = request.requestId.value,
        sessionId = request.inputRef,
        previewGeneration = snapshot.previewGeneration,
        memberCount = request.members.size,
        authMarker = DARK_IMPORT_SESSION_UNDO_AUTH_MARKER,
    )
}

internal fun darkImportSessionUndoHandleMatchesSnapshot(
    handle: DarkImportSessionUndoRestoreHandle,
    snapshot: DarkImportSessionUndoOperationSnapshot,
): Boolean {
    if (handle.authMarker != DARK_IMPORT_SESSION_UNDO_AUTH_MARKER) return false
    val request = snapshot.request
    if (request.ledgerId.value != handle.ledgerId) return false
    if (request.requestId.value != handle.requestId || request.requestId.value != handle.opId) return false
    if (request.inputRef != handle.sessionId) return false
    if (snapshot.previewGeneration != handle.previewGeneration) return false
    if (request.members.size != handle.memberCount || request.members.isEmpty()) return false
    return request.members.all(::darkImportSessionUndoMemberValid)
}

internal fun darkImportSessionUndoMemberValid(member: ImportSessionUndoMember): Boolean =
    member.candidateId.isNotBlank() &&
        member.transactionId.isNotBlank() &&
        member.authorizedRouteSequence >= 0L &&
        member.voidSequence >= 0L &&
        member.initialVersionId?.isNotEmpty() != false

internal fun darkEncodeImportSessionUndoOperationSnapshot(
    snapshot: DarkImportSessionUndoOperationSnapshot,
): String =
    shellCodecJoin(
        listOf(
            "UOS1",
            encodeImportSessionUndoRequest(snapshot.request),
            shellCodecNullable(snapshot.previewGeneration?.toString()),
            shellCodecNullable(snapshot.message),
            snapshot.selectedInputRef,
            shellCodecNullable(snapshot.detail?.let(::encodeImportSessionDetail)),
            shellCodecNullable(snapshot.undoPreview?.let(::encodeImportSessionUndoPreview)),
        ),
    )

internal fun darkDecodeImportSessionUndoOperationSnapshot(
    encoded: String,
): DarkImportSessionUndoOperationSnapshot? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 7 || fields[0] != "UOS1") return null
    val request = decodeImportSessionUndoRequest(fields[1]) ?: return null
    if (!shellCodecIsValidNullable(fields[2]) || !shellCodecIsValidNullable(fields[3])) return null
    val previewGeneration =
        shellCodecDecodeNullable(fields[2])?.let { token -> token.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
    val message = shellCodecDecodeNullable(fields[3])
    if (!shellCodecIsValidNullable(fields[5]) || !shellCodecIsValidNullable(fields[6])) return null
    val detail = shellCodecDecodeNullable(fields[5])?.let { token -> decodeImportSessionDetail(token) ?: return null }
    val undoPreview =
        shellCodecDecodeNullable(fields[6])?.let { token -> decodeImportSessionUndoPreview(token) ?: return null }
    return DarkImportSessionUndoOperationSnapshot(
        request = request,
        previewGeneration = previewGeneration,
        message = message,
        selectedInputRef = fields[4],
        detail = detail,
        undoPreview = undoPreview,
    )
}

private fun encodeImportSessionUndoRequest(request: ImportSessionUndoRequest): String =
    shellCodecJoin(
        listOf(
            "ur",
            request.ledgerId.value,
            request.requestId.value,
            request.inputRef,
            shellCodecJoinList(request.members.map(::encodeImportSessionUndoMember)),
            DARK_IMPORT_SESSION_UNDO_AUTH_MARKER,
        ),
    )

private fun decodeImportSessionUndoRequest(encoded: String): ImportSessionUndoRequest? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 6 || fields[0] != "ur") return null
    if (fields[1].isEmpty() || fields[2].isEmpty() || fields[3].isEmpty()) return null
    if (fields[5] != DARK_IMPORT_SESSION_UNDO_AUTH_MARKER) return null
    val memberTokens = shellCodecSplitList(fields[4]) ?: return null
    if (memberTokens.isEmpty()) return null
    val members = ArrayList<ImportSessionUndoMember>()
    for (token in memberTokens) {
        members += decodeImportSessionUndoMember(token) ?: return null
    }
    if (!members.all(::darkImportSessionUndoMemberValid)) return null
    return ImportSessionUndoRequest(
        ledgerId = LedgerId(fields[1]),
        requestId = RequestId(fields[2]),
        inputRef = fields[3],
        members = members,
        confirmation = ExplicitManualSave,
    )
}

private fun encodeImportSessionUndoMember(member: ImportSessionUndoMember): String =
    shellCodecJoin(
        listOf(
            member.candidateId,
            member.transactionId,
            shellCodecNullable(member.initialVersionId),
            member.authorizedRouteSequence.toString(),
            member.voidSequence.toString(),
        ),
    )

private fun decodeImportSessionUndoMember(encoded: String): ImportSessionUndoMember? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 5 || !shellCodecIsValidNullable(fields[2])) return null
    return ImportSessionUndoMember(
        candidateId = fields[0],
        transactionId = fields[1],
        initialVersionId = shellCodecDecodeNullable(fields[2]),
        authorizedRouteSequence = fields[3].toLongOrNull() ?: return null,
        voidSequence = fields[4].toLongOrNull() ?: return null,
    )
}

private fun encodeImportSessionUndoBlock(block: ImportSessionUndoBlock): String =
    shellCodecJoin(
        listOf(
            block.kind.name,
            shellCodecNullable(block.candidateId),
            shellCodecNullable(block.transactionId),
        ),
    )

private fun decodeImportSessionUndoBlock(encoded: String): ImportSessionUndoBlock? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 3 || !shellCodecIsValidNullable(fields[1]) || !shellCodecIsValidNullable(fields[2])) return null
    val kind = ImportSessionUndoBlockKind.entries.firstOrNull { it.name == fields[0] } ?: return null
    return ImportSessionUndoBlock(
        kind = kind,
        candidateId = shellCodecDecodeNullable(fields[1]),
        transactionId = shellCodecDecodeNullable(fields[2]),
    )
}

private fun encodeImportSessionUndoPreview(preview: ImportSessionUndoPreviewResult): String =
    when (preview) {
        is ImportSessionUndoPreviewResult.Available ->
            shellCodecJoin(
                listOf(
                    "uA",
                    preview.scopeId,
                    preview.fingerprint,
                    shellCodecJoinList(preview.members.map(::encodeImportSessionUndoMember)),
                    shellCodecJoinList(preview.blocks.map(::encodeImportSessionUndoBlock)),
                ),
            )
        is ImportSessionUndoPreviewResult.SessionNotFound ->
            shellCodecJoin(listOf("uS", preview.ledgerId.value, preview.inputRef))
        ImportSessionUndoPreviewResult.NothingToUndo -> shellCodecJoin(listOf("uN"))
    }

private fun decodeImportSessionUndoPreview(encoded: String): ImportSessionUndoPreviewResult? {
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 5 && fields[0] == "uA" -> {
            val memberTokens = shellCodecSplitList(fields[3]) ?: return null
            val members = ArrayList<ImportSessionUndoMember>()
            for (token in memberTokens) {
                members += decodeImportSessionUndoMember(token) ?: return null
            }
            val blockTokens = shellCodecSplitList(fields[4]) ?: return null
            val blocks = ArrayList<ImportSessionUndoBlock>()
            for (token in blockTokens) {
                blocks += decodeImportSessionUndoBlock(token) ?: return null
            }
            ImportSessionUndoPreviewResult.Available(
                scopeId = fields[1],
                fingerprint = fields[2],
                members = members,
                blocks = blocks,
            )
        }
        fields.size == 3 && fields[0] == "uS" ->
            ImportSessionUndoPreviewResult.SessionNotFound(
                ledgerId = LedgerId(fields[1]),
                inputRef = fields[2],
            )
        fields.size == 1 && fields[0] == "uN" -> ImportSessionUndoPreviewResult.NothingToUndo
        else -> null
    }
}

private fun encodeImportSessionDetail(detail: ImportSessionDetail): String =
    when (detail) {
        is ImportSessionDetail.Recorded ->
            shellCodecJoin(listOf("dR", encodeImportSessionRecovery(detail.recovery)))
        is ImportSessionDetail.Aggregated ->
            shellCodecJoin(
                listOf(
                    "dA",
                    detail.inputRef,
                    shellCodecJoinList(detail.items.map(::encodeImportSessionItemRecord)),
                    shellCodecJoinList(detail.unprovenRows.map(::encodeImportSessionUnprovenRow)),
                ),
            )
    }

private fun decodeImportSessionDetail(encoded: String): ImportSessionDetail? {
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 2 && fields[0] == "dR" -> {
            val recovery = decodeImportSessionRecovery(fields[1]) ?: return null
            ImportSessionDetail.Recorded(recovery = recovery)
        }
        fields.size == 4 && fields[0] == "dA" -> {
            val itemTokens = shellCodecSplitList(fields[2]) ?: return null
            val items = ArrayList<ImportSessionItemRecord>()
            for (token in itemTokens) {
                items += decodeImportSessionItemRecord(token) ?: return null
            }
            val rowTokens = shellCodecSplitList(fields[3]) ?: return null
            val rows = ArrayList<ImportSessionUnprovenRow>()
            for (token in rowTokens) {
                rows += decodeImportSessionUnprovenRow(token) ?: return null
            }
            ImportSessionDetail.Aggregated(
                inputRef = fields[1],
                items = items,
                unprovenRows = rows,
            )
        }
        else -> null
    }
}

private fun encodeImportSessionRecovery(recovery: ImportSessionRecovery): String =
    shellCodecJoin(
        listOf(
            recovery.inputRef,
            recovery.formatId,
            shellCodecNullable(recovery.expectedRecordCount?.toString()),
            recovery.createdAt,
            shellCodecJoinList(recovery.items.map(::encodeImportSessionItemRecord)),
            shellCodecJoinList(recovery.unprovenRows.map(::encodeImportSessionUnprovenRow)),
            recovery.unlocatedRecordCount.toString(),
        ),
    )

private fun decodeImportSessionRecovery(encoded: String): ImportSessionRecovery? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 7 || !shellCodecIsValidNullable(fields[2])) return null
    val expectedRecordCount =
        shellCodecDecodeNullable(fields[2])?.let { token -> token.toLongOrNull() ?: return null }
    val itemTokens = shellCodecSplitList(fields[4]) ?: return null
    val items = ArrayList<ImportSessionItemRecord>()
    for (token in itemTokens) {
        items += decodeImportSessionItemRecord(token) ?: return null
    }
    val rowTokens = shellCodecSplitList(fields[5]) ?: return null
    val rows = ArrayList<ImportSessionUnprovenRow>()
    for (token in rowTokens) {
        rows += decodeImportSessionUnprovenRow(token) ?: return null
    }
    return ImportSessionRecovery(
        inputRef = fields[0],
        formatId = fields[1],
        expectedRecordCount = expectedRecordCount,
        createdAt = fields[3],
        items = items,
        unprovenRows = rows,
        unlocatedRecordCount = fields[6].toLongOrNull() ?: return null,
    )
}

private fun encodeImportSessionItemRecord(item: ImportSessionItemRecord): String =
    shellCodecJoin(
        listOf(
            item.recordOrdinal.toString(),
            item.disposition.name,
            shellCodecBool(item.selected),
            shellCodecNullable(item.intakeRequestId),
            shellCodecNullable(item.sourceId),
            shellCodecNullable(item.reviewMarker),
            shellCodecNullable(item.diagnosticCode),
            shellCodecNullable(item.diagnosticSeverity),
            shellCodecNullable(item.diagnosticScope),
            shellCodecNullable(item.diagnosticFieldRole),
            item.provenance.name,
            shellCodecNullable(item.confirmedTransactionId),
            shellCodecNullable(item.confirmedAt),
            shellCodecNullable(item.confirmedEffective?.let(::shellCodecBool)),
        ),
    )

private fun decodeImportSessionItemRecord(encoded: String): ImportSessionItemRecord? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 14) return null
    val nullableIndexes = listOf(3, 4, 5, 6, 7, 8, 9, 11, 12, 13)
    if (nullableIndexes.any { !shellCodecIsValidNullable(fields[it]) }) return null
    val disposition =
        ImportSessionItemDisposition.entries.firstOrNull { it.name == fields[1] } ?: return null
    val provenance =
        ImportSessionItemProvenance.entries.firstOrNull { it.name == fields[10] } ?: return null
    val selected = shellCodecDecodeBool(fields[2]) ?: return null
    val confirmedEffectiveField = shellCodecDecodeNullable(fields[13])
    val confirmedEffective = confirmedEffectiveField?.let { shellCodecDecodeBool(it) ?: return null }
    return ImportSessionItemRecord(
        recordOrdinal = fields[0].toIntOrNull() ?: return null,
        disposition = disposition,
        selected = selected,
        intakeRequestId = shellCodecDecodeNullable(fields[3]),
        sourceId = shellCodecDecodeNullable(fields[4]),
        reviewMarker = shellCodecDecodeNullable(fields[5]),
        diagnosticCode = shellCodecDecodeNullable(fields[6]),
        diagnosticSeverity = shellCodecDecodeNullable(fields[7]),
        diagnosticScope = shellCodecDecodeNullable(fields[8]),
        diagnosticFieldRole = shellCodecDecodeNullable(fields[9]),
        provenance = provenance,
        confirmedTransactionId = shellCodecDecodeNullable(fields[11]),
        confirmedAt = shellCodecDecodeNullable(fields[12]),
        confirmedEffective = confirmedEffective,
    )
}

private fun encodeImportSessionUnprovenRow(row: ImportSessionUnprovenRow): String = shellCodecJoin(listOf(row.recordOrdinal.toString(), row.sourceId))

private fun decodeImportSessionUnprovenRow(encoded: String): ImportSessionUnprovenRow? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 2) return null
    return ImportSessionUnprovenRow(
        recordOrdinal = fields[0].toIntOrNull() ?: return null,
        sourceId = fields[1],
    )
}
