package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.EntryType
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ExternalNavigationChannel
import com.unifiedledger.ui.ExternalNavigationRequest
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.ShareRejectionReason
import com.unifiedledger.ui.isDarkAppearance
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.datetime.YearMonth

enum class DarkShellTab(
    val label: String,
    val placeholderText: String,
) {
    LEDGER("账本", "账本（占位）"),
    ASSETS("资产", "资产（占位）"),
    INSIGHTS("洞察", "洞察（占位）"),
}

internal const val DARK_MINE_LABEL = "我的"

internal const val DARK_MINE_PLACEHOLDER = "我的（占位）"

internal val darkShellMineAvatarTabs: Set<DarkShellTab> = DarkShellTab.entries.toSet()

internal enum class DarkShellOverlay {
    ENTRY_SHEET,
    ROUTE_REPLACEMENT,
    ANNOTATION_EDIT,
    DETAIL,
    ACCOUNT,
    LENDING_POSITIONS,
    SEARCH,
    RECYCLE_BIN,
}

internal fun darkShellTopOverlay(
    showEntrySheet: Boolean,
    hasSelectedDetail: Boolean,
    hasSelectedAccount: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean = false,
    showAnnotationEdit: Boolean = false,
    showRouteReplacement: Boolean = false,
    showLendingPositions: Boolean = false,
): DarkShellOverlay? =
    when {
        showEntrySheet -> DarkShellOverlay.ENTRY_SHEET
        showRouteReplacement -> DarkShellOverlay.ROUTE_REPLACEMENT
        showAnnotationEdit -> DarkShellOverlay.ANNOTATION_EDIT
        hasSelectedDetail -> DarkShellOverlay.DETAIL
        hasSelectedAccount -> DarkShellOverlay.ACCOUNT
        showLendingPositions -> DarkShellOverlay.LENDING_POSITIONS
        showSearch -> DarkShellOverlay.SEARCH
        showRecycleBin -> DarkShellOverlay.RECYCLE_BIN
        else -> null
    }

/** Draw order (lowest z first) matching [darkShellTopOverlay]'s back-dismissal priority. */
internal val darkShellOverlayRenderOrder: List<DarkShellOverlay> =
    listOf(
        DarkShellOverlay.RECYCLE_BIN,
        DarkShellOverlay.SEARCH,
        DarkShellOverlay.LENDING_POSITIONS,
        DarkShellOverlay.ACCOUNT,
        DarkShellOverlay.DETAIL,
        DarkShellOverlay.ANNOTATION_EDIT,
        DarkShellOverlay.ROUTE_REPLACEMENT,
        DarkShellOverlay.ENTRY_SHEET,
    )

/** Whether Back must be ignored for the current overlay while an in-flight write is submitting. */
internal fun darkShellOverlayDismissBlocked(
    overlay: DarkShellOverlay?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    annotationSubmitting: Boolean = false,
    routeReplacementBusy: Boolean = false,
    routeReplacementUnresolved: Boolean = false,
    quickEntryBusy: Boolean = false,
    quickEntryUnknownCommit: Boolean = false,
    accountBusy: Boolean = false,
): Boolean =
    when (overlay) {
        DarkShellOverlay.DETAIL -> detailSubmitting
        DarkShellOverlay.RECYCLE_BIN -> recycleSubmitting
        DarkShellOverlay.ANNOTATION_EDIT -> annotationSubmitting
        DarkShellOverlay.ROUTE_REPLACEMENT -> routeReplacementBusy || routeReplacementUnresolved
        DarkShellOverlay.ENTRY_SHEET -> quickEntryBusy || quickEntryUnknownCommit
        DarkShellOverlay.ACCOUNT -> accountBusy
        else -> false
    }

data class DarkShellNavigation(
    val selectedTab: DarkShellTab = DarkShellTab.LEDGER,
    val showMine: Boolean = false,
) {
    fun selectTab(tab: DarkShellTab): DarkShellNavigation = copy(selectedTab = tab, showMine = false)

    fun openMine(): DarkShellNavigation = copy(showMine = true)

    fun closeMine(): DarkShellNavigation = copy(showMine = false)
}

internal data class DarkShellExternalNavOutcome(
    val selectedTab: DarkShellTab,
    val showMine: Boolean,
    val showEntrySheet: Boolean,
    val showSearch: Boolean,
    val clearDetail: Boolean,
    val clearAccount: Boolean,
    val resetLedgerMonth: Boolean,
    val pendingShareDeliveryId: String? = null,
    val pendingEntryType: EntryType? = null,
)

internal fun darkEntryKindForEntryType(type: EntryType?): DarkEntryKind =
    when (type) {
        EntryType.INCOME -> DarkEntryKind.INCOME
        EntryType.TRANSFER -> DarkEntryKind.TRANSFER
        else -> DarkEntryKind.EXPENSE
    }

internal fun darkEncodeExternalNavigationRequest(request: ExternalNavigationRequest?): String? =
    when (request) {
        null -> null
        is ExternalNavigationRequest.OpenNewEntry -> "entry:${request.type.name}"
        is ExternalNavigationRequest.OpenImport -> "import:${request.deliveryId}"
        ExternalNavigationRequest.OpenCurrentMonth -> "month"
        ExternalNavigationRequest.OpenImportTab -> "import_tab"
    }

internal fun darkDecodeExternalNavigationRequest(encoded: String?): ExternalNavigationRequest? {
    if (encoded.isNullOrEmpty()) return null
    return when {
        encoded == "month" -> ExternalNavigationRequest.OpenCurrentMonth
        encoded == "import_tab" -> ExternalNavigationRequest.OpenImportTab
        encoded.startsWith("entry:") ->
            EntryType.entries
                .firstOrNull { it.name == encoded.removePrefix("entry:") }
                ?.let { type -> ExternalNavigationRequest.OpenNewEntry(type) }
        encoded.startsWith("import:") ->
            encoded.removePrefix("import:").takeIf { it.isNotEmpty() }?.let { deliveryId ->
                ExternalNavigationRequest.OpenImport(deliveryId)
            }
        else -> null
    }
}

/** The retained share delivery id a replaced deferred inbound request must release. */
internal fun darkReleasedShareDeliveryOnReplace(
    previous: ExternalNavigationRequest?,
    next: ExternalNavigationRequest?,
): String? {
    val previousId = (previous as? ExternalNavigationRequest.OpenImport)?.deliveryId ?: return null
    val nextId = (next as? ExternalNavigationRequest.OpenImport)?.deliveryId
    return previousId.takeIf { it != nextId }
}

/**
 * M-05: when deferring an incoming request, release ONLY a previously deferred, un-claimed share
 * request being replaced. The share delivery Mine already claimed/consumes is never released here;
 * it settles strictly by consumption completion or explicit user discard.
 */
internal fun darkReleasedShareDeliveryOnDefer(
    deferredRequest: ExternalNavigationRequest?,
    incomingRequest: ExternalNavigationRequest,
    claimedShareDeliveryId: String?,
): String? {
    val replaced = darkReleasedShareDeliveryOnReplace(deferredRequest, incomingRequest) ?: return null
    if (replaced == claimedShareDeliveryId) return null
    return replaced
}

internal fun darkShellMineReadinessPending(
    showMine: Boolean,
    mineReady: Boolean,
): Boolean = showMine && !mineReady

/** The next quick-entry request sequence: every accepted shortcut re-initializes a clean form. */
internal fun darkNextEntrySheetRequestKey(
    request: ExternalNavigationRequest,
    currentKey: Int,
): Int = if (resolveDarkShellExternalNavigation(DarkShellTab.LEDGER, request).showEntrySheet) currentKey + 1 else currentKey

internal data class DarkShellBusyState(
    val quickEntryHasUnsavedInput: Boolean = false,
    val quickEntryBusy: Boolean = false,
    val quickEntryUnknownCommit: Boolean = false,
    val importInProgress: Boolean = false,
    val importUnsavedDrafts: Boolean = false,
    val importUnknownPending: Boolean = false,
    val exportRunning: Boolean = false,
    val backupExportRunning: Boolean = false,
    val restorePreflightRunning: Boolean = false,
    val restoreConfirmRunning: Boolean = false,
    val categoryManagementBusy: Boolean = false,
    val templateDownloadRunning: Boolean = false,
    val annotationEditingBusy: Boolean = false,
    val routeReplacementBusy: Boolean = false,
    val routeReplacementUnresolved: Boolean = false,
    val importSessionBusy: Boolean = false,
    val importSessionUnknownPending: Boolean = false,
    val tagMerchantBusy: Boolean = false,
    val budgetSubmitting: Boolean = false,
    val reconciliationBusy: Boolean = false,
    val reconciliationUnresolved: Boolean = false,
) {
    val isBusy: Boolean
        get() =
            quickEntryHasUnsavedInput ||
                quickEntryBusy ||
                quickEntryUnknownCommit ||
                importInProgress ||
                importUnsavedDrafts ||
                importUnknownPending ||
                exportRunning ||
                backupExportRunning ||
                restorePreflightRunning ||
                restoreConfirmRunning ||
                categoryManagementBusy ||
                templateDownloadRunning ||
                annotationEditingBusy ||
                routeReplacementBusy ||
                routeReplacementUnresolved ||
                importSessionBusy ||
                importSessionUnknownPending ||
                tagMerchantBusy ||
                budgetSubmitting ||
                reconciliationBusy ||
                reconciliationUnresolved

    val anyBusy: Boolean
        get() = isBusy

    val blocksExternalNavigation: Boolean
        get() = isBusy

    val blocksRestore: Boolean
        get() = isBusy

    val blocksDock: Boolean
        get() = isBusy

    val blocksMineEntry: Boolean
        get() = isBusy

    val blocksAndroidBack: Boolean
        get() = isBusy
}

internal fun darkShellShouldDeferExternalNavigation(
    request: ExternalNavigationRequest,
    busy: DarkShellBusyState,
    editorReadinessPending: Boolean = false,
    mineReadinessPending: Boolean = false,
    restoreTerminalActive: Boolean = false,
    detailSubmitting: Boolean = false,
    recycleSubmitting: Boolean = false,
): Boolean =
    restoreTerminalActive ||
        busy.isBusy ||
        editorReadinessPending ||
        mineReadinessPending ||
        detailSubmitting ||
        recycleSubmitting

internal fun darkShellShouldDrainDeferredNavigation(
    busy: DarkShellBusyState,
    pendingRequest: ExternalNavigationRequest?,
    editorReadinessPending: Boolean = false,
    mineReadinessPending: Boolean = false,
    restoreTerminalActive: Boolean = false,
    detailSubmitting: Boolean = false,
    recycleSubmitting: Boolean = false,
): Boolean =
    !restoreTerminalActive &&
        pendingRequest != null &&
        !busy.isBusy &&
        !editorReadinessPending &&
        !mineReadinessPending &&
        !detailSubmitting &&
        !recycleSubmitting

internal fun darkShellBusyStateFromActivity(
    current: DarkShellBusyState,
    activity: DarkImportActivityState,
): DarkShellBusyState =
    current.copy(
        importInProgress = activity.inProgress,
        importUnsavedDrafts = activity.hasUnsavedDrafts,
        importUnknownPending = activity.hasUnknownRequests,
        backupExportRunning = activity.backupExportRunning,
        restorePreflightRunning = activity.restorePreflightRunning,
        restoreConfirmRunning = activity.restoreConfirmRunning,
        categoryManagementBusy = activity.categoryManagementBusy,
        templateDownloadRunning = activity.templateDownloadRunning,
        importSessionBusy = activity.importSessionBusy,
        importSessionUnknownPending = activity.importSessionUnknownPending,
        tagMerchantBusy = activity.tagMerchantBusy,
    )

/** N-01: the host terminal state wins over saved state so it survives process-scoped recreation. */
internal fun darkShellRestoreTerminal(
    hostTerminal: DarkRestoreTerminalState?,
    savedEncoded: String?,
): DarkRestoreTerminalState? = hostTerminal ?: darkDecodeRestoreTerminalState(savedEncoded)

/** N-04: production state transition after a committed restore switches ledger generation. */
internal data class DarkShellRestoreCommitTransition(
    val dataVersion: Int,
    val ledgerGenerationKey: Int,
    val shellBusyState: DarkShellBusyState,
    val hoistedUnknownRequestsEncoded: String = "",
    val hoistedUnknownRouteRequestsEncoded: String = "",
    val hoistedBatchUnknownItemEncoded: String = "",
    val hoistedBatchConfirmedAt: String = "",
)

internal fun darkShellRestoreCommitTransition(
    dataVersion: Int,
    ledgerGenerationKey: Int,
    shellBusyState: DarkShellBusyState,
): DarkShellRestoreCommitTransition =
    DarkShellRestoreCommitTransition(
        dataVersion = dataVersion + 1,
        ledgerGenerationKey = ledgerGenerationKey + 1,
        shellBusyState =
            shellBusyState.copy(
                importInProgress = false,
                importUnsavedDrafts = false,
                importUnknownPending = false,
                backupExportRunning = false,
                restorePreflightRunning = false,
                restoreConfirmRunning = false,
                categoryManagementBusy = false,
                templateDownloadRunning = false,
                importSessionBusy = false,
                importSessionUnknownPending = false,
                annotationEditingBusy = false,
                routeReplacementBusy = false,
                routeReplacementUnresolved = false,
                quickEntryUnknownCommit = false,
                tagMerchantBusy = false,
                budgetSubmitting = false,
                reconciliationBusy = false,
                reconciliationUnresolved = false,
            ),
    )

/** Settles a delivered share only when the completion still matches the retained delivery id. */
internal fun darkSettleShareDeliveryId(
    currentDeliveryId: String?,
    settledDeliveryId: String?,
): String? = if (currentDeliveryId != null && currentDeliveryId == settledDeliveryId) null else currentDeliveryId

/** Bumps the shared shell data version after a budget write so Ledger and Insights both reload. */
internal fun darkShellBumpedDataVersion(dataVersion: Int): Int = dataVersion + 1

internal fun resolveDarkShellExternalNavigation(
    currentTab: DarkShellTab,
    request: ExternalNavigationRequest,
): DarkShellExternalNavOutcome =
    when (request) {
        is ExternalNavigationRequest.OpenNewEntry ->
            DarkShellExternalNavOutcome(
                selectedTab = currentTab,
                showMine = false,
                showEntrySheet = true,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = false,
                pendingEntryType = request.type,
            )
        is ExternalNavigationRequest.OpenImport ->
            DarkShellExternalNavOutcome(
                selectedTab = currentTab,
                showMine = true,
                showEntrySheet = false,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = false,
                pendingShareDeliveryId = request.deliveryId,
            )
        ExternalNavigationRequest.OpenImportTab ->
            DarkShellExternalNavOutcome(
                selectedTab = currentTab,
                showMine = true,
                showEntrySheet = false,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = false,
            )
        ExternalNavigationRequest.OpenCurrentMonth ->
            DarkShellExternalNavOutcome(
                selectedTab = DarkShellTab.LEDGER,
                showMine = false,
                showEntrySheet = false,
                showSearch = false,
                clearDetail = true,
                clearAccount = true,
                resetLedgerMonth = true,
            )
    }

internal fun darkShareRejectionMessage(reason: ShareRejectionReason): String =
    when (reason) {
        ShareRejectionReason.UNSUPPORTED_ACTION -> "无法接收分享：暂仅支持单文件分享导入"
        ShareRejectionReason.MISSING_STREAM -> "无法接收分享：未找到可导入的账单文件"
        ShareRejectionReason.MULTIPLE_STREAMS -> "无法接收分享：一次仅支持导入单个账单文件"
        ShareRejectionReason.CONFLICTING_STREAM -> "无法接收分享：分享内容包含冲突的文件信息"
        ShareRejectionReason.NON_CONTENT_URI -> "无法接收分享：不支持该文件来源"
        ShareRejectionReason.STREAM_NOT_READABLE -> "无法接收分享：没有该文件的读取权限，请重新分享"
        ShareRejectionReason.MALFORMED_EXTRAS -> "无法接收分享：分享信息不完整，请重新分享"
        ShareRejectionReason.DECLARED_SIZE_EXCEEDS_LIMIT -> "无法接收分享：文件超过 16 MiB 上限"
        ShareRejectionReason.NOT_A_SHARE -> "无法接收分享：未识别到有效的分享文件"
    }

private val DOCK_MIN_BOTTOM_MARGIN = 13.dp
private val DOCK_HORIZONTAL_PADDING = 16.dp
private val DOCK_CONTROL_SPACING = 10.dp
private val DOCK_HEIGHT = 62.dp
private val DOCK_INNER_PADDING = 4.dp
private val DOCK_RADIUS = 19.dp
private val DOCK_ITEM_RADIUS = 13.dp
private val DOCK_ICON_SIZE = 20.dp
private val DOCK_ITEM_SPACING = 3.dp
private val FAB_SIZE = 58.dp
private val FAB_ICON_SIZE = 24.dp
private val AVATAR_SIZE = 36.dp
private val AVATAR_ICON_SIZE = 18.dp
private val AVATAR_MARGIN = 16.dp
private val BORDER_STROKE = 1.dp
private const val TOAST_DURATION_MILLIS = 1600L

@Composable
fun DarkLedgerShell(
    modifier: Modifier = Modifier,
    initialTab: DarkShellTab = DarkShellTab.LEDGER,
    onAddClick: () -> Unit = {},
    tabContent: (@Composable (DarkShellTab) -> Unit)? = null,
    entryGateway: DarkEntryGateway? = null,
    readGateway: DarkLedgerReadGateway? = null,
    importGateway: DarkImportGateway? = null,
    readableExportGateway: DarkReadableExportGateway? = null,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
    externalNavigationChannel: ExternalNavigationChannel? = null,
    inboundHostToken: Any? = null,
    onExternalNavigation: (ExternalNavigationRequest) -> Unit = {},
    backupRestoreGateway: DarkBackupRestoreGateway? = null,
    onRestoreCommitted: () -> Unit = {},
    restoreConfirmHost: DarkBackupRestoreHost? = null,
    pendingOperationsHost: DarkPendingOperationsHost? = null,
    catalogGateway: DarkCatalogGateway? = null,
    // Bootstrap-only widget notification: catalog writes through DarkCatalogGateway use its own
    // onWriteSuccess callback, so this external hook only covers the legacy bootstrap path.
    onCatalogChanged: () -> Unit = {},
    insightsGateway: DarkInsightsGateway? = null,
    reconciliationGateway: DarkReconciliationGateway? = null,
    onExit: () -> Unit = {},
    tagMerchantGateway: DarkTagMerchantGateway? = null,
    lendingGateway: DarkLendingGateway? = null,
) {
    val darkTheme = isDarkAppearance(LocalAppearancePreferences.current.appearance())
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var showMine by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showRecycleBin by rememberSaveable { mutableStateOf(false) }
    var showEntrySheet by rememberSaveable { mutableStateOf(false) }
    var dataVersion by rememberSaveable { mutableStateOf(0) }
    var ledgerGenerationKey by rememberSaveable { mutableStateOf(0) }
    var restoreTerminalEncoded by rememberSaveable { mutableStateOf<String?>(null) }
    val restoreTerminal = darkShellRestoreTerminal(restoreConfirmHost?.terminalState, restoreTerminalEncoded)
    var ledgerRequestedMonth by remember { mutableStateOf<YearMonth?>(null) }
    var selectedAccount by remember { mutableStateOf<DarkAssetAccountItem?>(null) }
    var selectedDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    val unresolvedOperations = remember(ledgerGenerationKey) { DarkUnresolvedOperationHolder() }
    var detailSubmitting by remember { mutableStateOf(false) }
    var recycleSubmitting by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var shareRejection by remember { mutableStateOf<ShareRejectionReason?>(null) }
    var pendingShareDeliveryId by rememberSaveable { mutableStateOf<String?>(null) }
    var entrySheetInitialKindName by rememberSaveable { mutableStateOf(DarkEntryKind.EXPENSE.name) }
    val entrySheetInitialKind =
        DarkEntryKind.entries.firstOrNull { it.name == entrySheetInitialKindName } ?: DarkEntryKind.EXPENSE
    var entrySheetRequestKey by rememberSaveable { mutableStateOf(0) }
    var quickEntryReady by remember { mutableStateOf(false) }
    var mineReady by remember { mutableStateOf(false) }
    var hoistedUnknownRequestsEncoded by rememberSaveable { mutableStateOf("") }
    var hoistedUnknownRouteRequestsEncoded by rememberSaveable { mutableStateOf("") }
    var hoistedBatchUnknownItemEncoded by rememberSaveable { mutableStateOf("") }
    var hoistedBatchConfirmedAt by rememberSaveable { mutableStateOf("") }
    var shellBusyState by remember { mutableStateOf(DarkShellBusyState()) }
    var pendingExternalNavigationEncoded by rememberSaveable { mutableStateOf<String?>(null) }
    val remaining6 = remember(ledgerGenerationKey) { DarkShellRemaining6State() }
    val pendingOperationStores =
        rememberDarkPendingOperationStores(
            pendingOperationsHost,
            ledgerGenerationKey,
            readGateway,
            entryGateway,
            importGateway,
        )
    val activePendingHost = pendingOperationStores.host
    val entryFrozenSnapshotStore = pendingOperationStores.entryStore
    val routeReplacementOperationStore = pendingOperationStores.routeStore
    val shellLedgerIdProvider = pendingOperationStores.ledgerIdProvider
    var accountFlowNestedBackHandler by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var insightsNestedBackHandler by remember { mutableStateOf<(() -> Boolean)?>(null) }
    val hoistedUnknownState = darkShellHoistedUnknownState(hoistedUnknownRequestsEncoded, hoistedUnknownRouteRequestsEncoded, hoistedBatchUnknownItemEncoded, hoistedBatchConfirmedAt)
    val hoistedUnknownCount = darkShellHoistedUnknownCount(hoistedUnknownState)
    val editorReadinessPending = showEntrySheet && !quickEntryReady
    val mineReadinessPending = darkShellMineReadinessPending(showMine, mineReady)
    val selectedDetailTransactionId = selectedDetailId?.let(::TransactionId)
    val annotationEditTransactionId = remaining6.annotationEditTransactionId?.let(::TransactionId)
    val routeReplacementTransactionId = remaining6.routeReplacementTransactionId?.let(::TransactionId)
    val navigation = DarkShellNavigation(selectedTab = selectedTab, showMine = showMine)
    val remaining6Wiring =
        rememberDarkShellRemaining6Wiring(
            importGateway = importGateway,
            ledgerGenerationKey = ledgerGenerationKey,
            remaining6 = remaining6,
            entryFrozenSnapshotStore = entryFrozenSnapshotStore,
            routeReplacementOperationStore = routeReplacementOperationStore,
            routeReplacementTransactionId = routeReplacementTransactionId,
            showEntrySheet = showEntrySheet,
            selectedAccount = selectedAccount,
            selectedTab = selectedTab,
            showMine = showMine,
            shellBusyState = shellBusyState,
            reconciliationConfirmIdentityStore = activePendingHost.reconciliationConfirmIdentityStore,
            reconciliationLedgerIdProvider = shellLedgerIdProvider,
            onShellBusyStateChange = { shellBusyState = it },
            onIncrementDataVersion = { dataVersion += 1 },
            onToastMessageChange = { toastMessage = it },
            onShowEntrySheetChange = { showEntrySheet = it },
            onQuickEntryReadyChange = { quickEntryReady = it },
            onSelectedAccountChange = { selectedAccount = it },
            onClearAccountFlowBackHandler = { accountFlowNestedBackHandler = null },
            onClearInsightsBackHandler = { insightsNestedBackHandler = null },
        )
    val routeReplacementController = remaining6Wiring.routeReplacementController
    val routeReplacementDismissBlocked = remaining6Wiring.routeReplacementDismissBlocked
    val routeReplacementUnresolved = remaining6Wiring.routeReplacementUnresolved
    val routeReplacementActive = remaining6.routeReplacementActive || routeReplacementTransactionId != null || routeReplacementUnresolved
    val effectiveShellBusyState = remaining6Wiring.effectiveShellBusyState
    val dismissQuickEntry = remaining6Wiring.dismissQuickEntry
    val dismissRouteReplacement = remaining6Wiring.dismissRouteReplacement
    val dismissAnnotationEdit = remaining6Wiring.dismissAnnotationEdit
    val dismissAccountFlow = remaining6Wiring.dismissAccountFlow

    DarkShellExternalNavigationEffects(
        selectedTab = selectedTab,
        showMine = showMine,
        entrySheetRequestKey = entrySheetRequestKey,
        pendingShareDeliveryId = pendingShareDeliveryId,
        shellBusyState = effectiveShellBusyState,
        restoreTerminal = restoreTerminal,
        detailSubmitting = detailSubmitting,
        recycleSubmitting = recycleSubmitting,
        editorReadinessPending = editorReadinessPending,
        mineReadinessPending = mineReadinessPending,
        pendingExternalNavigationEncoded = pendingExternalNavigationEncoded,
        importGateway = importGateway,
        externalNavigationChannel = externalNavigationChannel,
        inboundHostToken = inboundHostToken,
        onSelectedTabChange = { selectedTab = it },
        onShowMineChange = { showMine = it },
        onMineReadyChange = { mineReady = it },
        onShowEntrySheetChange = { showEntrySheet = it },
        onShowSearchChange = { showSearch = it },
        onShowRecycleBinChange = { showRecycleBin = it },
        onRecycleSubmittingChange = { recycleSubmitting = it },
        onQuickEntryReadyChange = { quickEntryReady = it },
        onSelectedDetailIdChange = { selectedDetailId = it },
        onDetailSubmittingChange = { detailSubmitting = it },
        onSelectedAccountChange = { selectedAccount = it },
        onLedgerRequestedMonthChange = { ledgerRequestedMonth = it },
        onEntrySheetInitialKindNameChange = { entrySheetInitialKindName = it },
        onEntrySheetRequestKeyChange = { entrySheetRequestKey = it },
        onPendingShareDeliveryIdChange = { pendingShareDeliveryId = it },
        onShellBusyStateChange = { shellBusyState = it },
        onPendingExternalNavigationEncodedChange = { pendingExternalNavigationEncoded = it },
        onShareRejectionChange = { shareRejection = it },
        onExternalNavigation = onExternalNavigation,
        onExternalNavigationApplied = {
            remaining6.clearTransientOverlays()
            remaining6.clearQuickEntryPrefill()
            accountFlowNestedBackHandler = null
        },
    )

    DarkLedgerTheme(darkTheme = darkTheme) {
        if (restoreTerminal != null) {
            backHandler(true) { }
            DarkRestoreTerminalScreen(
                terminal = restoreTerminal,
                onExit = onExit,
                modifier = Modifier.fillMaxSize(),
            )
            return@DarkLedgerTheme
        }
        val colors = DarkLedgerTheme.colors
        val density = LocalDensity.current
        val navBarBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val dockBottomPadding = maxOf(DOCK_MIN_BOTTOM_MARGIN, navBarBottom)
        val contentBottomClearance = dockBottomPadding + DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN

        val topOverlay =
            DarkShellOverlayBackHandler(
                showEntrySheet = showEntrySheet,
                selectedDetailTransactionId = selectedDetailTransactionId,
                selectedAccount = selectedAccount,
                showSearch = showSearch,
                showRecycleBin = showRecycleBin,
                annotationEditTransactionId = annotationEditTransactionId,
                routeReplacementActive = routeReplacementActive,
                showLendingPositions = remaining6.showLendingPositions,
                showMine = showMine,
                selectedTab = selectedTab,
                accountBackHandler = accountFlowNestedBackHandler,
                insightsBackHandler = insightsNestedBackHandler,
                shellBusyState = effectiveShellBusyState,
                routeReplacementDismissBlocked = routeReplacementDismissBlocked,
                detailSubmitting = detailSubmitting,
                recycleSubmitting = recycleSubmitting,
                backHandler = backHandler,
                onDismissEntrySheet = dismissQuickEntry,
                onDismissRouteReplacement = dismissRouteReplacement,
                onDismissAnnotationEdit = dismissAnnotationEdit,
                onDismissDetail = {
                    selectedDetailId = null
                    detailSubmitting = false
                },
                onDismissAccount = dismissAccountFlow,
                onDismissLendingPositions = { remaining6.showLendingPositions = false },
                onDismissSearch = { showSearch = false },
                onDismissRecycleBin = {
                    showRecycleBin = false
                    recycleSubmitting = false
                },
                onFallbackInsightsBack = onExit,
            )
        LaunchedEffect(toastMessage) {
            if (toastMessage != null) {
                delay(TOAST_DURATION_MILLIS)
                toastMessage = null
            }
        }
        DarkShellCatalogBootstrapEffect(readGateway) {
            dataVersion += 1
            onCatalogChanged()
        }

        val openQuickEntry: (DarkEntryKind, String?, String?) -> Unit = { kind, originalTransactionId, counterpartyId ->
            remaining6.prepareQuickEntry(originalTransactionId, counterpartyId)
            selectedDetailId = null
            detailSubmitting = false
            selectedAccount = null
            showSearch = false
            showRecycleBin = false
            recycleSubmitting = false
            entrySheetInitialKindName = kind.name
            entrySheetRequestKey += 1
            quickEntryReady = false
            shellBusyState = darkResetQuickEntryBusy(shellBusyState)
            showEntrySheet = true
        }

        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(colors.bg),
        ) {
            if (showMine) {
                DarkShellMineScreenHost(
                    importGateway = importGateway,
                    readGateway = readGateway,
                    readableExportGateway = readableExportGateway,
                    backupRestoreGateway = backupRestoreGateway,
                    catalogGateway = catalogGateway,
                    tagMerchantGateway = tagMerchantGateway,
                    ledgerGenerationKey = ledgerGenerationKey,
                    restoreConfirmHost = restoreConfirmHost,
                    pendingOperationsHost = activePendingHost,
                    topOverlay = topOverlay,
                    backHandler = backHandler,
                    pendingShareDeliveryId = pendingShareDeliveryId,
                    shellBusyState = effectiveShellBusyState,
                    dataVersion = dataVersion,
                    hoistedUnknownState = hoistedUnknownState,
                    hoistedUnknownRequestsEncoded = hoistedUnknownRequestsEncoded,
                    hoistedUnknownRouteRequestsEncoded = hoistedUnknownRouteRequestsEncoded,
                    hoistedBatchUnknownItemEncoded = hoistedBatchUnknownItemEncoded,
                    hoistedBatchConfirmedAt = hoistedBatchConfirmedAt,
                    pendingExternalNavigationEncoded = pendingExternalNavigationEncoded,
                    navigation = navigation,
                    showMine = showMine,
                    onSelectedTabChange = { selectedTab = it },
                    onShowMineChange = { showMine = it },
                    onMineReadyChange = { mineReady = it },
                    onPendingShareDeliveryIdChange = { pendingShareDeliveryId = it },
                    onShellBusyStateChange = { shellBusyState = it },
                    onDataVersionChange = { dataVersion = it },
                    onIncrementDataVersion = { dataVersion += 1 },
                    onLedgerGenerationKeyChange = { ledgerGenerationKey = it },
                    onHoistedUnknownRequestsEncodedChange = { hoistedUnknownRequestsEncoded = it },
                    onHoistedUnknownRouteRequestsEncodedChange = { hoistedUnknownRouteRequestsEncoded = it },
                    onHoistedBatchUnknownItemEncodedChange = { hoistedBatchUnknownItemEncoded = it },
                    onHoistedBatchConfirmedAtChange = { hoistedBatchConfirmedAt = it },
                    onLedgerRequestedMonthChange = { ledgerRequestedMonth = it },
                    onToastMessageChange = { toastMessage = it },
                    onRestoreTerminalEncodedChange = { restoreTerminalEncoded = it },
                    onPendingExternalNavigationEncodedChange = { pendingExternalNavigationEncoded = it },
                    onShowEntrySheetChange = { showEntrySheet = it },
                    onSelectedDetailIdChange = { selectedDetailId = it },
                    onDetailSubmittingChange = { detailSubmitting = it },
                    onSelectedAccountChange = { selectedAccount = it },
                    onShowSearchChange = { showSearch = it },
                    onShowRecycleBinChange = { showRecycleBin = it },
                    onRecycleSubmittingChange = { recycleSubmitting = it },
                    onClearRemaining6Overlays = { remaining6.clearTransientOverlays() },
                    onClearQuickEntryPrefill = { remaining6.clearQuickEntryPrefill() },
                    onResetRemaining6Busy = { shellBusyState = darkShellResetRemaining6Busy(shellBusyState) },
                    onCatalogChanged = onCatalogChanged,
                    onRestoreCommitted = {
                        activePendingHost.clear()
                        onRestoreCommitted()
                    },
                )
            } else {
                DarkLedgerShellMainContent(
                    selectedTab = selectedTab,
                    tabContent = tabContent,
                    readGateway = readGateway,
                    catalogGateway = catalogGateway,
                    insightsGateway = insightsGateway,
                    lendingGateway = lendingGateway,
                    dataVersion = dataVersion,
                    ledgerRequestedMonth = ledgerRequestedMonth,
                    showMineAvatar = darkShellShowMineAvatar(selectedDetailTransactionId != null, selectedAccount != null, annotationEditTransactionId != null, routeReplacementActive, remaining6.showLendingPositions, showEntrySheet, showSearch, showRecycleBin),
                    contentBottomClearance = contentBottomClearance,
                    onRequestedMonthChange = { ledgerRequestedMonth = it },
                    onDataVersionIncrement = { dataVersion += 1 },
                    onBudgetChanged = { dataVersion = darkShellBumpedDataVersion(dataVersion) },
                    onBudgetBusyChanged = { busy ->
                        shellBusyState = shellBusyState.copy(budgetSubmitting = busy)
                    },
                    onOpenTransaction = { transactionId -> selectedDetailId = transactionId.value },
                    onOpenSearch = { showSearch = true },
                    onOpenRecycleBin = if (readGateway?.recycleBinAvailable == true) ({ showRecycleBin = true }) else null,
                    onSelectAccount = { account -> selectedAccount = account },
                    onOpenLendingPositions = { remaining6.showLendingPositions = true },
                    onOpenMine = {
                        if (!effectiveShellBusyState.blocksMineEntry) {
                            val next = navigation.openMine()
                            selectedTab = next.selectedTab
                            if (!showMine) mineReady = false
                            showRecycleBin = false
                            insightsNestedBackHandler = null
                            showMine = next.showMine
                        }
                    },
                    onInsightsBackHandlerChanged = { handler -> insightsNestedBackHandler = handler },
                )
            }

            DarkShellDockOverlay(
                visible = darkShellDockVisible(showMine, showSearch, showRecycleBin, annotationEditTransactionId != null, routeReplacementActive, remaining6.showLendingPositions, selectedDetailTransactionId != null, selectedAccount != null),
                selectedTab = selectedTab,
                bottomPadding = dockBottomPadding,
                onSelectTab = { tab ->
                    if (!effectiveShellBusyState.blocksDock) {
                        val next = navigation.selectTab(tab)
                        selectedTab = next.selectedTab
                        if (showMine && !next.showMine) mineReady = false
                        if (tab != DarkShellTab.INSIGHTS) insightsNestedBackHandler = null
                        showMine = next.showMine
                    }
                },
                onAddClick = {
                    if (!effectiveShellBusyState.blocksDock) {
                        remaining6.clearQuickEntryPrefill()
                        entrySheetInitialKindName = DarkEntryKind.EXPENSE.name
                        entrySheetRequestKey += 1
                        quickEntryReady = false
                        onAddClick()
                        showEntrySheet = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            DarkLedgerShellOverlays(
                showMine = showMine,
                showEntrySheet = showEntrySheet,
                entryGateway = entryGateway,
                entrySheetInitialKind = entrySheetInitialKind,
                entrySheetRequestKey = entrySheetRequestKey,
                entryGenerationKey = ledgerGenerationKey.toString(),
                entryPrefillOriginalTransactionId = remaining6.quickEntryPrefillOriginalTransactionId?.let(::TransactionId),
                entryPrefillCounterpartyId = remaining6.quickEntryPrefillCounterpartyId?.let(::CounterpartyId),
                dataVersion = dataVersion,
                selectedAccount = selectedAccount,
                readGateway = readGateway,
                reconciliationGateway = reconciliationGateway,
                reconciliationConfirmIdentityStore = activePendingHost.reconciliationConfirmIdentityStore,
                reconciliationLedgerIdProvider = shellLedgerIdProvider,
                tagMerchantGateway = tagMerchantGateway,
                importGateway = importGateway,
                lendingGateway = lendingGateway,
                showSearch = showSearch,
                showRecycleBin = showRecycleBin,
                showLendingPositions = remaining6.showLendingPositions,
                annotationEditTransactionId = annotationEditTransactionId,
                routeReplacementController = routeReplacementController,
                routeReplacementUnresolved = routeReplacementUnresolved,
                entryFrozenSnapshotStore = entryFrozenSnapshotStore,
                unresolvedOperations = unresolvedOperations,
                selectedDetailTransactionId = selectedDetailTransactionId,
                onDismissEntrySheet = dismissQuickEntry,
                onEntryBusyChanged = { busy ->
                    shellBusyState = shellBusyState.copy(quickEntryBusy = busy)
                },
                onEntrySaved = {
                    showEntrySheet = false
                    quickEntryReady = false
                    remaining6.clearQuickEntryPrefill()
                    shellBusyState = darkResetQuickEntryBusy(shellBusyState)
                    dataVersion += 1
                    toastMessage = "已记下"
                },
                onEntryActivityChange = { activity ->
                    quickEntryReady = true
                    val next = darkApplyQuickEntryActivity(shellBusyState, activity)
                    if (next != shellBusyState) shellBusyState = next
                },
                onDismissAccount = dismissAccountFlow,
                onAccountFlowBackHandlerChanged = { handler -> accountFlowNestedBackHandler = handler },
                onReconciliationBusyChanged = { busy ->
                    shellBusyState = shellBusyState.copy(reconciliationBusy = busy)
                },
                onCloseSearch = { showSearch = false },
                onCloseRecycleBin = {
                    showRecycleBin = false
                    recycleSubmitting = false
                },
                onDismissLendingPositions = { remaining6.showLendingPositions = false },
                onStartLend = { counterpartyId ->
                    openQuickEntry(DarkEntryKind.LEND, null, counterpartyId?.value)
                },
                onStartCollect = { counterpartyId ->
                    openQuickEntry(DarkEntryKind.COLLECT, null, counterpartyId?.value)
                },
                onOpenTransaction = { transactionId -> selectedDetailId = transactionId.value },
                onDismissDetail = {
                    selectedDetailId = null
                    detailSubmitting = false
                },
                onDetailSubmittingChange = { detailSubmitting = it },
                onRecycleSubmittingChange = { recycleSubmitting = it },
                onStartRefund = { transactionId ->
                    openQuickEntry(DarkEntryKind.REFUND, transactionId.value, null)
                },
                onEditAnnotations = { transactionId ->
                    remaining6.annotationEditTransactionId = transactionId.value
                },
                onOpenRouteReplacement = { transactionId ->
                    remaining6.openRouteReplacement(transactionId.value)
                },
                onDismissAnnotationEdit = dismissAnnotationEdit,
                onAnnotationSubmittingChange = { active ->
                    shellBusyState = shellBusyState.copy(annotationEditingBusy = active)
                },
                onAnnotationSaved = {
                    remaining6.annotationEditTransactionId = null
                    shellBusyState = shellBusyState.copy(annotationEditingBusy = false)
                    dataVersion += 1
                    toastMessage = "已保存标签与商家"
                },
                onDismissRouteReplacement = dismissRouteReplacement,
                onEditSuccess = {
                    dataVersion += 1
                    toastMessage = "已更正"
                },
                onVoidSuccess = {
                    dataVersion += 1
                    selectedDetailId = null
                    detailSubmitting = false
                    toastMessage = "已作废"
                },
                onRestoreSuccess = {
                    dataVersion += 1
                    toastMessage = "已恢复"
                },
            )

            DarkLedgerShellBanners(
                showMine = showMine,
                shareRejection = shareRejection,
                hoistedUnknownCount = hoistedUnknownCount,
                toastMessage = toastMessage,
                contentBottomClearance = contentBottomClearance,
                onDismissShareRejection = { shareRejection = null },
                onOpenMine = {
                    if (!effectiveShellBusyState.blocksMineEntry) {
                        val next = navigation.openMine()
                        selectedTab = next.selectedTab
                        mineReady = false
                        showRecycleBin = false
                        insightsNestedBackHandler = null
                        showMine = next.showMine
                    }
                },
            )
        }
    }
}

private data class DarkShellRemaining6Wiring(
    val routeReplacementController: DarkRouteReplacementController?,
    val routeReplacementDismissBlocked: Boolean,
    val routeReplacementUnresolved: Boolean,
    val effectiveShellBusyState: DarkShellBusyState,
    val dismissQuickEntry: () -> Unit,
    val dismissRouteReplacement: () -> Unit,
    val dismissAnnotationEdit: () -> Unit,
    val dismissAccountFlow: () -> Unit,
)

@Composable
private fun rememberDarkShellRemaining6Wiring(
    importGateway: DarkImportGateway?,
    ledgerGenerationKey: Int,
    remaining6: DarkShellRemaining6State,
    entryFrozenSnapshotStore: DarkSaveableEntryFrozenSnapshotStore,
    routeReplacementOperationStore: DarkRouteReplacementFrozenOperationStore,
    routeReplacementTransactionId: TransactionId?,
    showEntrySheet: Boolean,
    selectedAccount: DarkAssetAccountItem?,
    selectedTab: DarkShellTab,
    showMine: Boolean,
    shellBusyState: DarkShellBusyState,
    reconciliationConfirmIdentityStore: DarkReconciliationConfirmIdentityStore,
    reconciliationLedgerIdProvider: () -> LedgerId?,
    onShellBusyStateChange: (DarkShellBusyState) -> Unit,
    onIncrementDataVersion: () -> Unit,
    onToastMessageChange: (String?) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onQuickEntryReadyChange: (Boolean) -> Unit,
    onSelectedAccountChange: (DarkAssetAccountItem?) -> Unit,
    onClearAccountFlowBackHandler: () -> Unit,
    onClearInsightsBackHandler: () -> Unit,
): DarkShellRemaining6Wiring {
    val currentBusyState = rememberUpdatedState(shellBusyState)
    val reconciliationConfirmUnresolved = reconciliationConfirmIdentityStore.hasUnresolved(reconciliationLedgerIdProvider())
    val entryFrozenSnapshotPresent = entryFrozenSnapshotStore.snapshot != null
    val routeReplacementFrozenSnapshotPresent = routeReplacementOperationStore.snapshot != null
    val routeReplacementController =
        remember(
            importGateway,
            routeReplacementTransactionId,
            routeReplacementOperationStore,
            routeReplacementFrozenSnapshotPresent,
        ) {
            if (routeReplacementTransactionId == null && !routeReplacementFrozenSnapshotPresent) {
                null
            } else {
                DarkRouteReplacementController(
                    gateway = importGateway,
                    operationStore = routeReplacementOperationStore,
                    onBusyChange = { active ->
                        onShellBusyStateChange(currentBusyState.value.copy(routeReplacementBusy = active))
                    },
                    onReplaced = {
                        onIncrementDataVersion()
                        onToastMessageChange("已修改入账方式")
                    },
                )
            }
        }
    val routeReplacementUnresolved =
        darkRouteReplacementUnresolved(
            controllerUnresolved = routeReplacementController?.hasUnresolvedOperation == true,
            storeHasFrozenOperation = routeReplacementFrozenSnapshotPresent,
        )
    val routeReplacementDismissBlocked =
        (routeReplacementController != null && !routeReplacementController.canDismiss) ||
            routeReplacementFrozenSnapshotPresent
    val effectiveShellBusyState =
        shellBusyState.copy(
            quickEntryBusy = shellBusyState.quickEntryBusy || entryFrozenSnapshotPresent,
            quickEntryUnknownCommit = shellBusyState.quickEntryUnknownCommit || entryFrozenSnapshotPresent,
            routeReplacementBusy = shellBusyState.routeReplacementBusy || routeReplacementController?.isBusy == true,
            routeReplacementUnresolved = routeReplacementUnresolved,
            reconciliationUnresolved = shellBusyState.reconciliationUnresolved || reconciliationConfirmUnresolved,
        )
    val syncRouteReplacementBusyState: () -> Unit = {
        val next =
            darkSyncRouteReplacementBusy(
                current = currentBusyState.value,
                controllerBusy = routeReplacementController?.isBusy == true,
                controllerUnresolved = routeReplacementController?.hasUnresolvedOperation == true,
                storeHasFrozenOperation = routeReplacementOperationStore.snapshot != null,
            )
        if (next != currentBusyState.value) onShellBusyStateChange(next)
    }
    val dismissQuickEntry: () -> Unit = {
        if (!darkQuickEntryDismissBlocked(effectiveShellBusyState, entryFrozenSnapshotStore.snapshot != null)) {
            onShowEntrySheetChange(false)
            onQuickEntryReadyChange(false)
            remaining6.clearQuickEntryPrefill()
            onShellBusyStateChange(darkResetQuickEntryBusy(currentBusyState.value))
        }
    }
    val dismissRouteReplacement: () -> Unit = {
        val controller = routeReplacementController
        if (controller == null || controller.canDismiss) {
            remaining6.closeRouteReplacement()
            val storeHasFrozen = routeReplacementOperationStore.snapshot != null
            onShellBusyStateChange(
                currentBusyState.value.copy(
                    routeReplacementBusy = false,
                    routeReplacementUnresolved =
                        darkRouteReplacementUnresolved(
                            controllerUnresolved = controller?.hasUnresolvedOperation == true,
                            storeHasFrozenOperation = storeHasFrozen,
                        ),
                ),
            )
        }
    }
    val dismissAnnotationEdit: () -> Unit = {
        if (!currentBusyState.value.annotationEditingBusy) {
            remaining6.annotationEditTransactionId = null
            onShellBusyStateChange(currentBusyState.value.copy(annotationEditingBusy = false))
        }
    }
    val dismissAccountFlow: () -> Unit = {
        onClearAccountFlowBackHandler()
        onSelectedAccountChange(null)
    }
    DarkShellRemaining6Effects(
        ledgerGenerationKey = ledgerGenerationKey,
        routeReplacementController = routeReplacementController,
        routeReplacementTransactionId = routeReplacementTransactionId,
        routeReplacementOperationStore = routeReplacementOperationStore,
        routeReplacementFrozenSnapshotPresent = routeReplacementFrozenSnapshotPresent,
        routeReplacementActive = remaining6.routeReplacementActive,
        entryFrozenSnapshotPresent = entryFrozenSnapshotPresent,
        showEntrySheet = showEntrySheet,
        selectedAccount = selectedAccount,
        selectedTab = selectedTab,
        showMine = showMine,
        onSyncRouteReplacementBusyState = syncRouteReplacementBusyState,
        onDismissRouteReplacement = dismissRouteReplacement,
        onReopenRouteReplacement = { transactionId ->
            remaining6.openRouteReplacement(transactionId ?: remaining6.routeReplacementTransactionId)
        },
        onReopenQuickEntry = {
            onQuickEntryReadyChange(false)
            onShowEntrySheetChange(true)
        },
        onClearAccountFlowBackHandler = onClearAccountFlowBackHandler,
        onClearInsightsBackHandler = onClearInsightsBackHandler,
        onResetRemaining6Busy = { onShellBusyStateChange(darkShellResetRemaining6Busy(currentBusyState.value)) },
    )
    return DarkShellRemaining6Wiring(
        routeReplacementController = routeReplacementController,
        routeReplacementDismissBlocked = routeReplacementDismissBlocked,
        routeReplacementUnresolved = routeReplacementUnresolved,
        effectiveShellBusyState = effectiveShellBusyState,
        dismissQuickEntry = dismissQuickEntry,
        dismissRouteReplacement = dismissRouteReplacement,
        dismissAnnotationEdit = dismissAnnotationEdit,
        dismissAccountFlow = dismissAccountFlow,
    )
}

@Composable
private fun DarkShellRemaining6Effects(
    ledgerGenerationKey: Int,
    routeReplacementController: DarkRouteReplacementController?,
    routeReplacementTransactionId: TransactionId?,
    routeReplacementOperationStore: DarkRouteReplacementFrozenOperationStore,
    routeReplacementFrozenSnapshotPresent: Boolean,
    routeReplacementActive: Boolean,
    entryFrozenSnapshotPresent: Boolean,
    showEntrySheet: Boolean,
    selectedAccount: DarkAssetAccountItem?,
    selectedTab: DarkShellTab,
    showMine: Boolean,
    onSyncRouteReplacementBusyState: () -> Unit,
    onDismissRouteReplacement: () -> Unit,
    onReopenRouteReplacement: (String?) -> Unit,
    onReopenQuickEntry: () -> Unit,
    onClearAccountFlowBackHandler: () -> Unit,
    onClearInsightsBackHandler: () -> Unit,
    onResetRemaining6Busy: () -> Unit,
) {
    LaunchedEffect(routeReplacementController, routeReplacementTransactionId) {
        val controller = routeReplacementController ?: return@LaunchedEffect
        val transactionId = routeReplacementTransactionId ?: return@LaunchedEffect
        controller.loadPreview(transactionId)
    }
    LaunchedEffect(routeReplacementController?.isBusy, routeReplacementController?.submitUnknown) {
        onSyncRouteReplacementBusyState()
    }
    LaunchedEffect(routeReplacementController?.previewOutcome) {
        val controller = routeReplacementController ?: return@LaunchedEffect
        val outcome = controller.previewOutcome
        if (
            controller.canDismiss &&
            (outcome is DarkRouteReplacementPreviewResult.NotOffered || outcome is DarkRouteReplacementPreviewResult.InvalidRead)
        ) {
            onDismissRouteReplacement()
        }
    }
    LaunchedEffect(routeReplacementFrozenSnapshotPresent, routeReplacementTransactionId, routeReplacementActive) {
        if (
            darkRouteReplacementShouldAutoReopen(
                frozenSnapshotPresent = routeReplacementFrozenSnapshotPresent,
                active = routeReplacementActive,
                transactionId = routeReplacementTransactionId?.value,
            )
        ) {
            onReopenRouteReplacement(
                darkRouteReplacementFrozenTransactionId(routeReplacementOperationStore.snapshot),
            )
        }
    }
    LaunchedEffect(entryFrozenSnapshotPresent, showEntrySheet) {
        if (entryFrozenSnapshotPresent && !showEntrySheet) {
            onReopenQuickEntry()
        }
    }
    LaunchedEffect(selectedAccount) {
        if (selectedAccount == null) onClearAccountFlowBackHandler()
    }
    LaunchedEffect(selectedTab, showMine) {
        if (selectedTab != DarkShellTab.INSIGHTS || showMine) onClearInsightsBackHandler()
    }
    LaunchedEffect(ledgerGenerationKey) {
        onResetRemaining6Busy()
    }
}

@Composable
private fun DarkShellDockOverlay(
    visible: Boolean,
    selectedTab: DarkShellTab,
    bottomPadding: Dp,
    onSelectTab: (DarkShellTab) -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    DarkFloatingDockBar(
        selectedTab = selectedTab,
        onSelectTab = onSelectTab,
        onAddClick = onAddClick,
        bottomPadding = bottomPadding,
        modifier = modifier,
    )
}

@Composable
private fun DarkShellMineScreenHost(
    importGateway: DarkImportGateway?,
    readGateway: DarkLedgerReadGateway?,
    readableExportGateway: DarkReadableExportGateway?,
    backupRestoreGateway: DarkBackupRestoreGateway?,
    catalogGateway: DarkCatalogGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    ledgerGenerationKey: Int,
    restoreConfirmHost: DarkBackupRestoreHost?,
    pendingOperationsHost: DarkPendingOperationsHost,
    topOverlay: DarkShellOverlay?,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit,
    pendingShareDeliveryId: String?,
    shellBusyState: DarkShellBusyState,
    dataVersion: Int,
    hoistedUnknownState: DarkMineUnknownState,
    hoistedUnknownRequestsEncoded: String,
    hoistedUnknownRouteRequestsEncoded: String,
    hoistedBatchUnknownItemEncoded: String,
    hoistedBatchConfirmedAt: String,
    pendingExternalNavigationEncoded: String?,
    navigation: DarkShellNavigation,
    showMine: Boolean,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onPendingShareDeliveryIdChange: (String?) -> Unit,
    onShellBusyStateChange: (DarkShellBusyState) -> Unit,
    onDataVersionChange: (Int) -> Unit,
    onIncrementDataVersion: () -> Unit,
    onLedgerGenerationKeyChange: (Int) -> Unit,
    onHoistedUnknownRequestsEncodedChange: (String) -> Unit,
    onHoistedUnknownRouteRequestsEncodedChange: (String) -> Unit,
    onHoistedBatchUnknownItemEncodedChange: (String) -> Unit,
    onHoistedBatchConfirmedAtChange: (String) -> Unit,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onToastMessageChange: (String?) -> Unit,
    onRestoreTerminalEncodedChange: (String?) -> Unit,
    onPendingExternalNavigationEncodedChange: (String?) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onSelectedDetailIdChange: (String?) -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onSelectedAccountChange: (DarkAssetAccountItem?) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onClearRemaining6Overlays: () -> Unit,
    onClearQuickEntryPrefill: () -> Unit,
    onResetRemaining6Busy: () -> Unit,
    onCatalogChanged: () -> Unit,
    onRestoreCommitted: () -> Unit,
) {
    val latestIncrementDataVersion = rememberUpdatedState(onIncrementDataVersion)
    val latestOnCatalogChanged = rememberUpdatedState(onCatalogChanged)
    val currentPendingShareDeliveryId = rememberUpdatedState(pendingShareDeliveryId)
    val currentShellBusyState = rememberUpdatedState(shellBusyState)
    val currentDataVersion = rememberUpdatedState(dataVersion)
    val currentLedgerGenerationKey = rememberUpdatedState(ledgerGenerationKey)
    val currentHoistedUnknownRequests = rememberUpdatedState(hoistedUnknownRequestsEncoded)
    val currentHoistedUnknownRoutes = rememberUpdatedState(hoistedUnknownRouteRequestsEncoded)
    val currentHoistedBatchItem = rememberUpdatedState(hoistedBatchUnknownItemEncoded)
    val currentHoistedBatchConfirmedAt = rememberUpdatedState(hoistedBatchConfirmedAt)
    val currentPendingExternalNavigation = rememberUpdatedState(pendingExternalNavigationEncoded)
    val currentNavigation = rememberUpdatedState(navigation)
    val currentShowMine = rememberUpdatedState(showMine)

    fun incrementDataVersion() {
        latestIncrementDataVersion.value()
    }

    key(ledgerGenerationKey) {
        DarkMineScreen(
            gateway = importGateway,
            onBack = {
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onShellBusyStateChange(darkResetMineBusy(currentShellBusyState.value))
                val next = currentNavigation.value.closeMine()
                onSelectedTabChange(next.selectedTab)
                onMineReadyChange(false)
                onShowMineChange(next.showMine)
            },
            onConfirmSuccess = { month ->
                incrementDataVersion()
                onToastMessageChange("已确认入账")
                if (month != null) onLedgerRequestedMonthChange(month)
            },
            readGateway = readGateway,
            onCatalogChanged = { incrementDataVersion() },
            onCatalogBootstrapChanged = {
                incrementDataVersion()
                latestOnCatalogChanged.value()
            },
            onOpenLedgerMonth = { month ->
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onShellBusyStateChange(darkResetMineBusy(currentShellBusyState.value))
                onLedgerRequestedMonthChange(month)
                val next = currentNavigation.value.selectTab(DarkShellTab.LEDGER)
                onSelectedTabChange(next.selectedTab)
                onMineReadyChange(false)
                onShowMineChange(next.showMine)
            },
            readableExportGateway = readableExportGateway,
            backupRestoreGateway = backupRestoreGateway,
            onRestoreCommitted = {
                val restored =
                    darkShellRestoreCommitTransition(
                        currentDataVersion.value,
                        currentLedgerGenerationKey.value,
                        currentShellBusyState.value,
                    )
                onDataVersionChange(restored.dataVersion)
                onLedgerGenerationKeyChange(restored.ledgerGenerationKey)
                onHoistedUnknownRequestsEncodedChange(restored.hoistedUnknownRequestsEncoded)
                onHoistedUnknownRouteRequestsEncodedChange(restored.hoistedUnknownRouteRequestsEncoded)
                onHoistedBatchUnknownItemEncodedChange(restored.hoistedBatchUnknownItemEncoded)
                onHoistedBatchConfirmedAtChange(restored.hoistedBatchConfirmedAt)
                onShellBusyStateChange(restored.shellBusyState)
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onMineReadyChange(false)
                onToastMessageChange("恢复已完成，新账本已就绪")
                onRestoreCommitted()
            },
            onRestoreTerminal = { terminal ->
                onRestoreTerminalEncodedChange(darkEncodeRestoreTerminalState(terminal))
                val pendingExt =
                    darkDecodeExternalNavigationRequest(currentPendingExternalNavigation.value)
                darkReleasedShareDeliveryOnReplace(pendingExt, null)
                    ?.let { dropped -> importGateway?.releaseSharedImport(dropped) }
                onPendingExternalNavigationEncodedChange(null)
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onShowEntrySheetChange(false)
                onShowSearchChange(false)
                onShowRecycleBinChange(false)
                onRecycleSubmittingChange(false)
                onDetailSubmittingChange(false)
                onSelectedDetailIdChange(null)
                onSelectedAccountChange(null)
                onClearRemaining6Overlays()
                onClearQuickEntryPrefill()
                onResetRemaining6Busy()
            },
            ledgerGenerationKey = ledgerGenerationKey,
            restoreConfirmHost = restoreConfirmHost,
            pendingOperationsHost = pendingOperationsHost,
            shellBusyState = shellBusyState,
            routeReplacementBusy = shellBusyState.routeReplacementBusy,
            routeReplacementUnresolved = shellBusyState.routeReplacementUnresolved,
            catalogGateway = catalogGateway,
            onReadableExportRunningChange = { running ->
                val current = currentShellBusyState.value
                val next = current.copy(exportRunning = running)
                if (next != current) onShellBusyStateChange(next)
            },
            backHandler = backHandler,
            backHandlerEnabled = topOverlay == null,
            shareDeliveryId = pendingShareDeliveryId,
            onShareDeliverySettled = { settledId ->
                onPendingShareDeliveryIdChange(
                    darkSettleShareDeliveryId(currentPendingShareDeliveryId.value, settledId),
                )
            },
            onImportActivityChange = { activity ->
                val current = currentShellBusyState.value
                val next = darkShellBusyStateFromActivity(current, activity)
                if (next != current) onShellBusyStateChange(next)
            },
            hoistedUnknownState = hoistedUnknownState,
            onUnknownStateChange = { state ->
                val requestsEncoded = darkEncodeUnknownRequests(state.unknownRequests)
                val routesEncoded = darkEncodeUnknownRouteRequests(state.unknownRouteRequests)
                val batchEncoded = state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty()
                val confirmedAt = state.batchConfirmedAt.orEmpty()
                if (requestsEncoded != currentHoistedUnknownRequests.value) {
                    onHoistedUnknownRequestsEncodedChange(requestsEncoded)
                }
                if (routesEncoded != currentHoistedUnknownRoutes.value) {
                    onHoistedUnknownRouteRequestsEncodedChange(routesEncoded)
                }
                if (batchEncoded != currentHoistedBatchItem.value) {
                    onHoistedBatchUnknownItemEncodedChange(batchEncoded)
                }
                if (confirmedAt != currentHoistedBatchConfirmedAt.value) {
                    onHoistedBatchConfirmedAtChange(confirmedAt)
                }
            },
            onReady = { if (currentShowMine.value) onMineReadyChange(true) },
            tagMerchantGateway = tagMerchantGateway,
            onDataChanged = { incrementDataVersion() },
        )
    }
}

@Composable
private fun DarkShellOverlayBackHandler(
    showEntrySheet: Boolean,
    selectedDetailTransactionId: TransactionId?,
    selectedAccount: DarkAssetAccountItem?,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    annotationEditTransactionId: TransactionId?,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    showMine: Boolean,
    selectedTab: DarkShellTab,
    accountBackHandler: (() -> Boolean)?,
    insightsBackHandler: (() -> Boolean)?,
    shellBusyState: DarkShellBusyState,
    routeReplacementDismissBlocked: Boolean,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit,
    onDismissEntrySheet: () -> Unit,
    onDismissRouteReplacement: () -> Unit,
    onDismissAnnotationEdit: () -> Unit,
    onDismissDetail: () -> Unit,
    onDismissAccount: () -> Unit,
    onDismissLendingPositions: () -> Unit,
    onDismissSearch: () -> Unit,
    onDismissRecycleBin: () -> Unit,
    onFallbackInsightsBack: () -> Unit,
): DarkShellOverlay? {
    val topOverlay =
        darkShellTopOverlay(
            showEntrySheet = showEntrySheet,
            hasSelectedDetail = selectedDetailTransactionId != null,
            hasSelectedAccount = selectedAccount != null,
            showSearch = showSearch,
            showRecycleBin = showRecycleBin,
            showAnnotationEdit = annotationEditTransactionId != null,
            showRouteReplacement = routeReplacementActive,
            showLendingPositions = showLendingPositions,
        )
    val action =
        darkShellAndroidBackAction(
            topOverlay = topOverlay,
            showMine = showMine,
            selectedTab = selectedTab,
            accountNestedBackHandler = accountBackHandler,
            insightsNestedBackHandler = insightsBackHandler,
        )
    backHandler(action != DarkShellAndroidBackAction.Unhandled) {
        when (action) {
            is DarkShellAndroidBackAction.InvokeAccountNested -> {
                if (
                    !action.handler() &&
                    topOverlay == DarkShellOverlay.ACCOUNT &&
                    !shellBusyState.reconciliationBusy &&
                    !shellBusyState.reconciliationUnresolved
                ) {
                    onDismissAccount()
                }
            }
            is DarkShellAndroidBackAction.InvokeInsightsNested -> {
                if (!action.handler() && !shellBusyState.budgetSubmitting) onFallbackInsightsBack()
            }
            is DarkShellAndroidBackAction.DismissOverlay -> {
                val dismissBlocked =
                    if (action.overlay == DarkShellOverlay.ROUTE_REPLACEMENT) {
                        routeReplacementDismissBlocked
                    } else {
                        darkShellOverlayDismissBlocked(
                            action.overlay,
                            detailSubmitting,
                            recycleSubmitting,
                            annotationSubmitting = shellBusyState.annotationEditingBusy,
                            routeReplacementBusy = shellBusyState.routeReplacementBusy,
                            routeReplacementUnresolved = shellBusyState.routeReplacementUnresolved,
                            quickEntryBusy = shellBusyState.quickEntryBusy,
                            quickEntryUnknownCommit = shellBusyState.quickEntryUnknownCommit,
                            accountBusy = shellBusyState.reconciliationBusy || shellBusyState.reconciliationUnresolved,
                        )
                    }
                if (!dismissBlocked) {
                    when (action.overlay) {
                        DarkShellOverlay.ENTRY_SHEET -> onDismissEntrySheet()
                        DarkShellOverlay.ROUTE_REPLACEMENT -> onDismissRouteReplacement()
                        DarkShellOverlay.ANNOTATION_EDIT -> onDismissAnnotationEdit()
                        DarkShellOverlay.DETAIL -> onDismissDetail()
                        DarkShellOverlay.ACCOUNT -> onDismissAccount()
                        DarkShellOverlay.LENDING_POSITIONS -> onDismissLendingPositions()
                        DarkShellOverlay.SEARCH -> onDismissSearch()
                        DarkShellOverlay.RECYCLE_BIN -> onDismissRecycleBin()
                    }
                }
            }
            DarkShellAndroidBackAction.Unhandled -> Unit
        }
    }
    return topOverlay
}

private fun darkResetMineBusy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        importInProgress = false,
        importUnsavedDrafts = false,
        importUnknownPending = false,
        backupExportRunning = false,
        restorePreflightRunning = false,
        restoreConfirmRunning = false,
        categoryManagementBusy = false,
        templateDownloadRunning = false,
        importSessionBusy = false,
        importSessionUnknownPending = false,
        tagMerchantBusy = false,
    )

private fun darkResetQuickEntryBusy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        quickEntryHasUnsavedInput = false,
        quickEntryBusy = false,
        quickEntryUnknownCommit = false,
    )

private fun darkApplyQuickEntryActivity(
    current: DarkShellBusyState,
    activity: DarkQuickEntryActivityState,
): DarkShellBusyState =
    current.copy(
        quickEntryHasUnsavedInput = activity.hasUnsavedInput,
        quickEntryBusy = activity.busy || activity.hasUnknownCommit,
        quickEntryUnknownCommit = activity.hasUnknownCommit,
    )

@Composable
private fun DarkShellExternalNavigationEffects(
    selectedTab: DarkShellTab,
    showMine: Boolean,
    entrySheetRequestKey: Int,
    pendingShareDeliveryId: String?,
    shellBusyState: DarkShellBusyState,
    restoreTerminal: DarkRestoreTerminalState?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    editorReadinessPending: Boolean,
    mineReadinessPending: Boolean,
    pendingExternalNavigationEncoded: String?,
    importGateway: DarkImportGateway?,
    externalNavigationChannel: ExternalNavigationChannel?,
    inboundHostToken: Any?,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onQuickEntryReadyChange: (Boolean) -> Unit,
    onSelectedDetailIdChange: (String?) -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onSelectedAccountChange: (DarkAssetAccountItem?) -> Unit,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onEntrySheetInitialKindNameChange: (String) -> Unit,
    onEntrySheetRequestKeyChange: (Int) -> Unit,
    onPendingShareDeliveryIdChange: (String?) -> Unit,
    onShellBusyStateChange: (DarkShellBusyState) -> Unit,
    onPendingExternalNavigationEncodedChange: (String?) -> Unit,
    onShareRejectionChange: (ShareRejectionReason?) -> Unit,
    onExternalNavigation: (ExternalNavigationRequest) -> Unit,
    onExternalNavigationApplied: () -> Unit,
) {
    val pendingExternalNavigation = darkDecodeExternalNavigationRequest(pendingExternalNavigationEncoded)
    val latestOnExternalNavigation by rememberUpdatedState(onExternalNavigation)
    val applyExternalNavigation: (ExternalNavigationRequest) -> Unit = { request ->
        onShareRejectionChange(null)
        val outcome = resolveDarkShellExternalNavigation(selectedTab, request)
        onSelectedTabChange(outcome.selectedTab)
        if (showMine != outcome.showMine) {
            onShowMineChange(outcome.showMine)
            onMineReadyChange(false)
        }
        onShowEntrySheetChange(outcome.showEntrySheet)
        onShowSearchChange(outcome.showSearch)
        onShowRecycleBinChange(false)
        onRecycleSubmittingChange(false)
        onQuickEntryReadyChange(false)
        if (outcome.clearDetail) {
            onSelectedDetailIdChange(null)
            onDetailSubmittingChange(false)
        }
        if (outcome.clearAccount) onSelectedAccountChange(null)
        if (outcome.resetLedgerMonth) onLedgerRequestedMonthChange(null)
        outcome.pendingEntryType?.let { entryType ->
            onEntrySheetInitialKindNameChange(darkEntryKindForEntryType(entryType).name)
        }
        if (outcome.showEntrySheet) {
            onEntrySheetRequestKeyChange(darkNextEntrySheetRequestKey(request, entrySheetRequestKey))
        }
        val previousDeliveryId = pendingShareDeliveryId
        val nextDeliveryId = outcome.pendingShareDeliveryId
        if (previousDeliveryId != null && previousDeliveryId != nextDeliveryId) {
            importGateway?.releaseSharedImport(previousDeliveryId)
        }
        onPendingShareDeliveryIdChange(nextDeliveryId)
        if (outcome.showEntrySheet) {
            onShellBusyStateChange(
                shellBusyState.copy(
                    quickEntryHasUnsavedInput = false,
                    quickEntryBusy = false,
                    quickEntryUnknownCommit = false,
                ),
            )
        }
        onExternalNavigationApplied()
        latestOnExternalNavigation(request)
    }
    val latestApplyExternalNavigation = rememberUpdatedState(applyExternalNavigation)
    val latestBusyState = rememberUpdatedState(shellBusyState)
    val latestEditorReadinessPending = rememberUpdatedState(editorReadinessPending)
    val latestMineReadinessPending = rememberUpdatedState(mineReadinessPending)
    val latestRestoreTerminal = rememberUpdatedState(restoreTerminal)
    val latestShareRejectionChange = rememberUpdatedState(onShareRejectionChange)
    val incomingNavigationHandler =
        rememberUpdatedState<(ExternalNavigationRequest) -> Unit> { request ->
            if (latestRestoreTerminal.value != null) {
                (request as? ExternalNavigationRequest.OpenImport)?.let { shared ->
                    if (shared.deliveryId != pendingShareDeliveryId) {
                        importGateway?.releaseSharedImport(shared.deliveryId)
                    }
                }
            } else if (
                darkShellShouldDeferExternalNavigation(
                    request,
                    latestBusyState.value,
                    latestEditorReadinessPending.value,
                    latestMineReadinessPending.value,
                    restoreTerminalActive = false,
                    detailSubmitting = detailSubmitting,
                    recycleSubmitting = recycleSubmitting,
                )
            ) {
                // M-05: only release a previously deferred, un-claimed share request that is being
                // replaced; never release the share delivery Mine has already claimed/in-flight.
                darkReleasedShareDeliveryOnDefer(pendingExternalNavigation, request, pendingShareDeliveryId)
                    ?.let { dropped -> importGateway?.releaseSharedImport(dropped) }
                onPendingExternalNavigationEncodedChange(darkEncodeExternalNavigationRequest(request))
            } else {
                latestApplyExternalNavigation.value(request)
            }
        }

    DisposableEffect(externalNavigationChannel, inboundHostToken) {
        externalNavigationChannel?.subscribe(inboundHostToken) { request ->
            incomingNavigationHandler.value(request)
        }
        externalNavigationChannel?.subscribeShareRejections(inboundHostToken) { reason ->
            latestShareRejectionChange.value(reason)
        }
        onDispose {
            externalNavigationChannel?.subscribe(inboundHostToken, null)
            externalNavigationChannel?.subscribeShareRejections(inboundHostToken, null)
        }
    }
    LaunchedEffect(pendingExternalNavigation, shellBusyState, editorReadinessPending, mineReadinessPending, restoreTerminal, detailSubmitting, recycleSubmitting) {
        val pending = pendingExternalNavigation
        if (
            darkShellShouldDrainDeferredNavigation(
                shellBusyState,
                pending,
                editorReadinessPending,
                mineReadinessPending,
                restoreTerminalActive = restoreTerminal != null,
                detailSubmitting = detailSubmitting,
                recycleSubmitting = recycleSubmitting,
            )
        ) {
            onPendingExternalNavigationEncodedChange(null)
            latestApplyExternalNavigation.value(pending!!)
        }
    }
}

@Composable
private fun DarkShellCatalogBootstrapEffect(
    readGateway: DarkLedgerReadGateway?,
    onBootstrapChanged: () -> Unit,
) {
    LaunchedEffect(readGateway) {
        val gateway = readGateway ?: return@LaunchedEffect
        val result =
            try {
                gateway.bootstrapCatalog(manual = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogBootstrapResult()
            }
        if (result.changed) onBootstrapChanged()
    }
}

@Composable
private fun DarkLedgerShellBanners(
    showMine: Boolean,
    shareRejection: ShareRejectionReason?,
    hoistedUnknownCount: Int,
    toastMessage: String?,
    contentBottomClearance: Dp,
    onDismissShareRejection: () -> Unit,
    onOpenMine: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        shareRejection?.let { reason ->
            DarkShareRejectionBanner(
                message = darkShareRejectionMessage(reason),
                onDismiss = onDismissShareRejection,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        if (!showMine && hoistedUnknownCount > 0) {
            DarkShellUnknownIndicator(
                count = hoistedUnknownCount,
                onOpen = onOpenMine,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        toastMessage?.let { message ->
            DarkToast(
                message = message,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = contentBottomClearance),
            )
        }
    }
}

@Composable
private fun DarkLedgerShellMainContent(
    selectedTab: DarkShellTab,
    tabContent: (@Composable (DarkShellTab) -> Unit)?,
    readGateway: DarkLedgerReadGateway?,
    catalogGateway: DarkCatalogGateway?,
    insightsGateway: DarkInsightsGateway?,
    lendingGateway: DarkLendingGateway?,
    dataVersion: Int,
    ledgerRequestedMonth: YearMonth?,
    showMineAvatar: Boolean,
    contentBottomClearance: Dp,
    onRequestedMonthChange: (YearMonth?) -> Unit,
    onDataVersionIncrement: () -> Unit,
    onBudgetChanged: () -> Unit,
    onBudgetBusyChanged: ((Boolean) -> Unit)? = null,
    onOpenTransaction: (TransactionId) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    onSelectAccount: (DarkAssetAccountItem) -> Unit,
    onOpenLendingPositions: () -> Unit,
    onOpenMine: () -> Unit,
    onInsightsBackHandlerChanged: ((() -> Boolean)?) -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(bottom = contentBottomClearance),
    ) {
        if (tabContent != null) {
            tabContent(selectedTab)
        } else {
            when (selectedTab) {
                DarkShellTab.LEDGER ->
                    DarkLedgerTabScreen(
                        readGateway = readGateway,
                        dataVersion = dataVersion,
                        requestedMonth = ledgerRequestedMonth,
                        onRequestedMonthChange = onRequestedMonthChange,
                        onOpenTransaction = onOpenTransaction,
                        onOpenSearch = if (readGateway?.searchAvailable == true) onOpenSearch else null,
                        onOpenRecycleBin = onOpenRecycleBin,
                    )
                DarkShellTab.ASSETS ->
                    DarkAssetsTabScreen(
                        readGateway = readGateway,
                        dataVersion = dataVersion,
                        onDataChanged = onDataVersionIncrement,
                        onSelectAccount = onSelectAccount,
                        catalogGateway = catalogGateway,
                        onCatalogChanged = onDataVersionIncrement,
                        lendingAvailable = lendingGateway?.available == true,
                        onOpenLendingPositions = if (lendingGateway?.available == true) onOpenLendingPositions else null,
                    )
                DarkShellTab.INSIGHTS ->
                    DarkInsightsTabScreen(
                        insightsGateway = insightsGateway,
                        dataVersion = dataVersion,
                        onBudgetChanged = onBudgetChanged,
                        onBackHandlerChanged = onInsightsBackHandlerChanged,
                        onBudgetBusyChanged = onBudgetBusyChanged,
                    )
            }
        }
        if (selectedTab in darkShellMineAvatarTabs && showMineAvatar) {
            DarkMineAvatarButton(
                onClick = onOpenMine,
                modifier = Modifier.align(Alignment.TopEnd).padding(AVATAR_MARGIN),
            )
        }
    }
}

@Composable
private fun DarkLedgerShellOverlays(
    showMine: Boolean,
    showEntrySheet: Boolean,
    entryGateway: DarkEntryGateway?,
    entrySheetInitialKind: DarkEntryKind,
    entrySheetRequestKey: Int,
    entryGenerationKey: String,
    entryPrefillOriginalTransactionId: TransactionId?,
    entryPrefillCounterpartyId: CounterpartyId?,
    dataVersion: Int,
    selectedAccount: DarkAssetAccountItem?,
    readGateway: DarkLedgerReadGateway?,
    reconciliationGateway: DarkReconciliationGateway?,
    reconciliationConfirmIdentityStore: DarkReconciliationConfirmIdentityStore?,
    reconciliationLedgerIdProvider: (() -> LedgerId?)?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    importGateway: DarkImportGateway?,
    lendingGateway: DarkLendingGateway?,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    showLendingPositions: Boolean,
    annotationEditTransactionId: TransactionId?,
    routeReplacementController: DarkRouteReplacementController?,
    routeReplacementUnresolved: Boolean,
    entryFrozenSnapshotStore: DarkEntryFrozenSnapshotStore?,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    selectedDetailTransactionId: TransactionId?,
    onDismissEntrySheet: () -> Unit,
    onEntryBusyChanged: (Boolean) -> Unit,
    onEntrySaved: () -> Unit,
    onEntryActivityChange: (DarkQuickEntryActivityState) -> Unit,
    onDismissAccount: () -> Unit,
    onAccountFlowBackHandlerChanged: ((() -> Boolean)?) -> Unit,
    onReconciliationBusyChanged: (Boolean) -> Unit,
    onCloseSearch: () -> Unit,
    onCloseRecycleBin: () -> Unit,
    onDismissLendingPositions: () -> Unit,
    onStartLend: (CounterpartyId?) -> Unit,
    onStartCollect: (CounterpartyId?) -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onDismissDetail: () -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onStartRefund: (TransactionId) -> Unit,
    onEditAnnotations: (TransactionId) -> Unit,
    onOpenRouteReplacement: (TransactionId) -> Unit,
    onDismissAnnotationEdit: () -> Unit,
    onAnnotationSubmittingChange: (Boolean) -> Unit,
    onAnnotationSaved: () -> Unit,
    onDismissRouteReplacement: () -> Unit,
    onEditSuccess: () -> Unit,
    onVoidSuccess: () -> Unit,
    onRestoreSuccess: () -> Unit,
) {
    // Draw order mirrors darkShellOverlayRenderOrder (lowest top-overlay priority first), so the
    // topmost surface is always the one Back dismisses first.

    if (showRecycleBin && !showMine) {
        DarkRecycleBinSheet(
            gateway = readGateway,
            onClose = onCloseRecycleBin,
            reloadKey = dataVersion,
            onRestoreSuccess = onRestoreSuccess,
            modifier = Modifier.fillMaxSize(),
            unresolvedOperations = unresolvedOperations,
            onSubmittingChange = onRecycleSubmittingChange,
        )
    }

    if (showSearch && !showMine) {
        DarkSearchSheet(
            gateway = readGateway,
            onClose = onCloseSearch,
            onOpenTransaction = onOpenTransaction,
            modifier = Modifier.fillMaxSize().imePadding(),
            reloadKey = dataVersion,
            tagMerchantGateway = tagMerchantGateway,
        )
    }

    if (showLendingPositions && !showMine) {
        DarkLendingPositionsSheet(
            gateway = lendingGateway,
            onDismiss = onDismissLendingPositions,
            onStartLend = onStartLend,
            onStartCollect = onStartCollect,
            modifier = Modifier.fillMaxSize(),
            reloadKey = dataVersion,
        )
    }

    if (!showMine && selectedAccount != null) {
        key(selectedAccount.accountId.value) {
            DarkAccountFlowSheet(
                gateway = readGateway,
                account = selectedAccount,
                onDismiss = onDismissAccount,
                onOpenTransaction = onOpenTransaction,
                reloadKey = dataVersion,
                modifier = Modifier.fillMaxSize(),
                reconciliationGateway = reconciliationGateway,
                onBackHandlerChanged = onAccountFlowBackHandlerChanged,
                confirmIdentityStore = reconciliationConfirmIdentityStore,
                ledgerIdProvider = reconciliationLedgerIdProvider,
                onBusyChanged = onReconciliationBusyChanged,
            )
        }
    }

    if (selectedDetailTransactionId != null) {
        key(selectedDetailTransactionId.value) {
            DarkTransactionDetailSheet(
                gateway = readGateway,
                transactionId = selectedDetailTransactionId,
                onDismiss = onDismissDetail,
                onVoidSuccess = onVoidSuccess,
                onEditSuccess = onEditSuccess,
                reloadKey = dataVersion,
                modifier = Modifier.fillMaxSize(),
                unresolvedOperations = unresolvedOperations,
                onSubmittingChange = onDetailSubmittingChange,
                tagMerchantGateway = tagMerchantGateway,
                importGateway = importGateway,
                entryRefundAvailable = entryGateway?.refundEntryAvailable == true,
                onStartRefund = onStartRefund,
                onEditAnnotations = onEditAnnotations,
                onOpenRouteReplacement = onOpenRouteReplacement,
            )
        }
    }

    if (annotationEditTransactionId != null) {
        key(annotationEditTransactionId.value) {
            DarkAnnotationEditSheet(
                gateway = tagMerchantGateway,
                transactionId = annotationEditTransactionId,
                onDismiss = onDismissAnnotationEdit,
                onSaved = onAnnotationSaved,
                modifier = Modifier.fillMaxSize(),
                reloadKey = dataVersion,
                onSubmittingChange = onAnnotationSubmittingChange,
                onBusyChanged = onAnnotationSubmittingChange,
            )
        }
    }

    val routeController = routeReplacementController
    if (routeController != null) {
        if (
            darkRouteReplacementSheetVisible(
                entryVisible = routeController.entryVisible,
                loading = routeController.loading,
                unresolved = routeReplacementUnresolved,
            )
        ) {
            DarkRouteReplacementSheet(
                controller = routeController,
                onDismiss = {
                    if (routeController.canDismiss) onDismissRouteReplacement()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (showEntrySheet) {
        DarkQuickEntrySheet(
            gateway = entryGateway,
            onDismiss = onDismissEntrySheet,
            onSaved = onEntrySaved,
            modifier = Modifier.fillMaxSize().imePadding(),
            reloadKey = dataVersion,
            initialKind = entrySheetInitialKind,
            navigationRequestKey = entrySheetRequestKey,
            onActivityChange = onEntryActivityChange,
            prefillOriginalTransactionId = entryPrefillOriginalTransactionId,
            prefillCounterpartyId = entryPrefillCounterpartyId,
            frozenSnapshotStore = entryFrozenSnapshotStore,
            ledgerGenerationKey = entryGenerationKey,
            onBusyChanged = onEntryBusyChanged,
        )
    }
}

@Composable
private fun DarkTabPlaceholder(tab: DarkShellTab) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tab.placeholderText,
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkMineAvatarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Mine,
            contentDescription = DARK_MINE_LABEL,
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

@Composable
internal fun DarkBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Back,
            contentDescription = "返回",
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

@Composable
private fun DarkShellUnknownIndicator(
    count: Int,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val typography = DarkLedgerTheme.typography
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.signal, shape)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "有 $count 笔提交结果未确认",
            color = colors.ink,
            style = typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "去核对",
            color = colors.signal,
            style = typography.labelMedium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun DarkShareRejectionBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val typography = DarkLedgerTheme.typography
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.signal, shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            color = colors.ink,
            style = typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "知道了",
            color = colors.signal,
            style = typography.labelMedium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun DarkToast(
    message: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(colors.surface3)
                .border(BORDER_STROKE, colors.line2, shape)
                .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(
            text = message,
            color = colors.ink,
            style = DarkLedgerTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun DarkFloatingDockBar(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    onAddClick: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = DOCK_HORIZONTAL_PADDING,
                    end = DOCK_HORIZONTAL_PADDING,
                    bottom = bottomPadding,
                ),
        horizontalArrangement = Arrangement.spacedBy(DOCK_CONTROL_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkCapsuleDock(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            modifier = Modifier.weight(1f),
        )
        DarkAddFab(onClick = onAddClick)
    }
}

@Composable
private fun DarkCapsuleDock(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val dockShape = RoundedCornerShape(DOCK_RADIUS)
    Row(
        modifier =
            modifier
                .height(DOCK_HEIGHT)
                .clip(dockShape)
                .background(colors.surface)
                .border(BORDER_STROKE, colors.line2, dockShape)
                .padding(DOCK_INNER_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkShellTab.entries.forEach { tab ->
            DarkDockTabItem(
                tab = tab,
                icon = tab.icon(),
                isSelected = tab == selectedTab,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkDockTabItem(
    tab: DarkShellTab,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val itemShape = RoundedCornerShape(DOCK_ITEM_RADIUS)
    val contentColor = if (isSelected) colors.ink else colors.muted
    val backgroundColor = if (isSelected) colors.surface2 else Color.Transparent

    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .clip(itemShape)
                .background(backgroundColor)
                .semantics { selected = isSelected }
                .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DOCK_ITEM_SPACING, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(DOCK_ICON_SIZE),
        )
        Text(
            text = tab.label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun DarkAddFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(FAB_SIZE)
                .clip(CircleShape)
                .background(colors.ink)
                .border(BORDER_STROKE, colors.ink, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Add,
            contentDescription = "记一笔",
            tint = colors.bg,
            modifier = Modifier.size(FAB_ICON_SIZE),
        )
    }
}

private fun DarkShellTab.icon(): ImageVector =
    when (this) {
        DarkShellTab.LEDGER -> DarkShellIcons.Ledger
        DarkShellTab.ASSETS -> DarkShellIcons.Assets
        DarkShellTab.INSIGHTS -> DarkShellIcons.Insights
    }
