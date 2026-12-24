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
    DETAIL,
    ACCOUNT,
    SEARCH,
    RECYCLE_BIN,
}

internal fun darkShellTopOverlay(
    showEntrySheet: Boolean,
    hasSelectedDetail: Boolean,
    hasSelectedAccount: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean = false,
): DarkShellOverlay? =
    when {
        showEntrySheet -> DarkShellOverlay.ENTRY_SHEET
        hasSelectedDetail -> DarkShellOverlay.DETAIL
        hasSelectedAccount -> DarkShellOverlay.ACCOUNT
        showSearch -> DarkShellOverlay.SEARCH
        showRecycleBin -> DarkShellOverlay.RECYCLE_BIN
        else -> null
    }

/** Draw order (lowest z first) matching [darkShellTopOverlay]'s back-dismissal priority. */
internal val darkShellOverlayRenderOrder: List<DarkShellOverlay> =
    listOf(
        DarkShellOverlay.RECYCLE_BIN,
        DarkShellOverlay.SEARCH,
        DarkShellOverlay.ACCOUNT,
        DarkShellOverlay.DETAIL,
        DarkShellOverlay.ENTRY_SHEET,
    )

/** Whether Back must be ignored for the current overlay while an in-flight write is submitting. */
internal fun darkShellOverlayDismissBlocked(
    overlay: DarkShellOverlay?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
): Boolean =
    when (overlay) {
        DarkShellOverlay.DETAIL -> detailSubmitting
        DarkShellOverlay.RECYCLE_BIN -> recycleSubmitting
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
    val importInProgress: Boolean = false,
    val importUnsavedDrafts: Boolean = false,
    val importUnknownPending: Boolean = false,
    val exportRunning: Boolean = false,
    val backupExportRunning: Boolean = false,
    val restorePreflightRunning: Boolean = false,
    val restoreConfirmRunning: Boolean = false,
    val categoryManagementBusy: Boolean = false,
    val templateDownloadRunning: Boolean = false,
) {
    val isBusy: Boolean
        get() =
            quickEntryHasUnsavedInput ||
                quickEntryBusy ||
                importInProgress ||
                importUnsavedDrafts ||
                importUnknownPending ||
                exportRunning ||
                backupExportRunning ||
                restorePreflightRunning ||
                restoreConfirmRunning ||
                categoryManagementBusy ||
                templateDownloadRunning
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
        ShareRejectionReason.NON_CONTENT_URI -> "无法接收分享：不支持的文件来源协议"
        ShareRejectionReason.STREAM_NOT_READABLE -> "无法接收分享：没有该文件的读取权限，请重新分享"
        ShareRejectionReason.MALFORMED_EXTRAS -> "无法接收分享：分享参数异常，请重新分享"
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
    catalogGateway: DarkCatalogGateway? = null,
    // Bootstrap-only widget notification: catalog writes through DarkCatalogGateway use its own
    // onWriteSuccess callback, so this external hook only covers the legacy bootstrap path.
    onCatalogChanged: () -> Unit = {},
    insightsGateway: DarkInsightsGateway? = null,
    reconciliationGateway: DarkReconciliationGateway? = null,
    onExit: () -> Unit = {},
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
    val pendingExternalNavigation = darkDecodeExternalNavigationRequest(pendingExternalNavigationEncoded)
    val hoistedUnknownState =
        DarkMineUnknownState(
            unknownRequests = darkDecodeUnknownRequests(hoistedUnknownRequestsEncoded),
            unknownRouteRequests = darkDecodeUnknownRouteRequests(hoistedUnknownRouteRequestsEncoded),
            batchUnknownItem = darkDecodeBatchItem(hoistedBatchUnknownItemEncoded),
            batchConfirmedAt = hoistedBatchConfirmedAt.takeIf { it.isNotBlank() },
        )
    val hoistedUnknownCount =
        if (hoistedUnknownState.batchUnknownItem != null) {
            1
        } else {
            (hoistedUnknownState.unknownRequests.keys + hoistedUnknownState.unknownRouteRequests.keys).toSet().size
        }
    val editorReadinessPending = showEntrySheet && !quickEntryReady
    val mineReadinessPending = darkShellMineReadinessPending(showMine, mineReady)
    val latestOnExternalNavigation by rememberUpdatedState(onExternalNavigation)
    val selectedDetailTransactionId = selectedDetailId?.let(::TransactionId)
    val navigation = DarkShellNavigation(selectedTab = selectedTab, showMine = showMine)

    val applyExternalNavigation: (ExternalNavigationRequest) -> Unit = { request ->
        shareRejection = null
        val outcome = resolveDarkShellExternalNavigation(selectedTab, request)
        selectedTab = outcome.selectedTab
        if (showMine != outcome.showMine) {
            showMine = outcome.showMine
            mineReady = false
        }
        showEntrySheet = outcome.showEntrySheet
        showSearch = outcome.showSearch
        showRecycleBin = false
        recycleSubmitting = false
        quickEntryReady = false
        if (outcome.clearDetail) {
            selectedDetailId = null
            detailSubmitting = false
        }
        if (outcome.clearAccount) selectedAccount = null
        if (outcome.resetLedgerMonth) ledgerRequestedMonth = null
        outcome.pendingEntryType?.let { entryType ->
            entrySheetInitialKindName = darkEntryKindForEntryType(entryType).name
        }
        if (outcome.showEntrySheet) {
            entrySheetRequestKey = darkNextEntrySheetRequestKey(request, entrySheetRequestKey)
        }
        val previousDeliveryId = pendingShareDeliveryId
        val nextDeliveryId = outcome.pendingShareDeliveryId
        if (previousDeliveryId != null && previousDeliveryId != nextDeliveryId) {
            importGateway?.releaseSharedImport(previousDeliveryId)
        }
        pendingShareDeliveryId = nextDeliveryId
        if (outcome.showEntrySheet) {
            shellBusyState =
                shellBusyState.copy(
                    quickEntryHasUnsavedInput = false,
                    quickEntryBusy = false,
                )
        }
        latestOnExternalNavigation(request)
    }
    val latestApplyExternalNavigation = rememberUpdatedState(applyExternalNavigation)
    val latestBusyState = rememberUpdatedState(shellBusyState)
    val latestEditorReadinessPending = rememberUpdatedState(editorReadinessPending)
    val latestMineReadinessPending = rememberUpdatedState(mineReadinessPending)
    val latestRestoreTerminal = rememberUpdatedState(restoreTerminal)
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
                pendingExternalNavigationEncoded = darkEncodeExternalNavigationRequest(request)
            } else {
                latestApplyExternalNavigation.value(request)
            }
        }

    DisposableEffect(externalNavigationChannel, inboundHostToken) {
        externalNavigationChannel?.subscribe(inboundHostToken) { request ->
            incomingNavigationHandler.value(request)
        }
        externalNavigationChannel?.subscribeShareRejections(inboundHostToken) { reason ->
            shareRejection = reason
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
            pendingExternalNavigationEncoded = null
            latestApplyExternalNavigation.value(pending!!)
        }
    }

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
            darkShellTopOverlay(
                showEntrySheet = showEntrySheet,
                hasSelectedDetail = selectedDetailTransactionId != null,
                hasSelectedAccount = selectedAccount != null,
                showSearch = showSearch,
                showRecycleBin = showRecycleBin,
            )
        backHandler(topOverlay != null) {
            if (!darkShellOverlayDismissBlocked(topOverlay, detailSubmitting, recycleSubmitting)) {
                when (topOverlay) {
                    DarkShellOverlay.ENTRY_SHEET -> {
                        showEntrySheet = false
                        quickEntryReady = false
                        shellBusyState =
                            shellBusyState.copy(
                                quickEntryHasUnsavedInput = false,
                                quickEntryBusy = false,
                            )
                    }
                    DarkShellOverlay.DETAIL -> {
                        selectedDetailId = null
                        detailSubmitting = false
                    }
                    DarkShellOverlay.ACCOUNT -> selectedAccount = null
                    DarkShellOverlay.SEARCH -> showSearch = false
                    DarkShellOverlay.RECYCLE_BIN -> {
                        showRecycleBin = false
                        recycleSubmitting = false
                    }
                    null -> Unit
                }
            }
        }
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

        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(colors.bg),
        ) {
            if (showMine) {
                key(ledgerGenerationKey) {
                    DarkMineScreen(
                        gateway = importGateway,
                        onBack = {
                            pendingShareDeliveryId?.let { deliveryId ->
                                importGateway?.releaseSharedImport(deliveryId)
                            }
                            pendingShareDeliveryId = null
                            shellBusyState = darkResetMineBusy(shellBusyState)
                            val next = navigation.closeMine()
                            selectedTab = next.selectedTab
                            mineReady = false
                            showMine = next.showMine
                        },
                        onConfirmSuccess = { month ->
                            dataVersion += 1
                            toastMessage = "已确认入账"
                            if (month != null) ledgerRequestedMonth = month
                        },
                        readGateway = readGateway,
                        onCatalogChanged = { dataVersion += 1 },
                        onCatalogBootstrapChanged = {
                            dataVersion += 1
                            onCatalogChanged()
                        },
                        onOpenLedgerMonth = { month ->
                            pendingShareDeliveryId?.let { deliveryId ->
                                importGateway?.releaseSharedImport(deliveryId)
                            }
                            pendingShareDeliveryId = null
                            shellBusyState = darkResetMineBusy(shellBusyState)
                            ledgerRequestedMonth = month
                            val next = navigation.selectTab(DarkShellTab.LEDGER)
                            selectedTab = next.selectedTab
                            mineReady = false
                            showMine = next.showMine
                        },
                        readableExportGateway = readableExportGateway,
                        backupRestoreGateway = backupRestoreGateway,
                        onRestoreCommitted = {
                            val restored =
                                darkShellRestoreCommitTransition(dataVersion, ledgerGenerationKey, shellBusyState)
                            dataVersion = restored.dataVersion
                            ledgerGenerationKey = restored.ledgerGenerationKey
                            hoistedUnknownRequestsEncoded = restored.hoistedUnknownRequestsEncoded
                            hoistedUnknownRouteRequestsEncoded = restored.hoistedUnknownRouteRequestsEncoded
                            hoistedBatchUnknownItemEncoded = restored.hoistedBatchUnknownItemEncoded
                            hoistedBatchConfirmedAt = restored.hoistedBatchConfirmedAt
                            shellBusyState = restored.shellBusyState
                            pendingShareDeliveryId?.let { deliveryId ->
                                importGateway?.releaseSharedImport(deliveryId)
                            }
                            pendingShareDeliveryId = null
                            mineReady = false
                            toastMessage = "恢复已完成，新账本已就绪"
                            onRestoreCommitted()
                        },
                        onRestoreTerminal = { terminal ->
                            restoreTerminalEncoded = darkEncodeRestoreTerminalState(terminal)
                            darkReleasedShareDeliveryOnReplace(pendingExternalNavigation, null)
                                ?.let { dropped -> importGateway?.releaseSharedImport(dropped) }
                            pendingExternalNavigationEncoded = null
                            pendingShareDeliveryId?.let { deliveryId ->
                                importGateway?.releaseSharedImport(deliveryId)
                            }
                            pendingShareDeliveryId = null
                            showEntrySheet = false
                            showSearch = false
                            showRecycleBin = false
                            recycleSubmitting = false
                            detailSubmitting = false
                            selectedDetailId = null
                            selectedAccount = null
                        },
                        ledgerGenerationKey = ledgerGenerationKey,
                        restoreConfirmHost = restoreConfirmHost,
                        catalogGateway = catalogGateway,
                        onReadableExportRunningChange = { running ->
                            val next = shellBusyState.copy(exportRunning = running)
                            if (next != shellBusyState) shellBusyState = next
                        },
                        backHandler = backHandler,
                        backHandlerEnabled = topOverlay == null,
                        shareDeliveryId = pendingShareDeliveryId,
                        onShareDeliverySettled = { settledId ->
                            pendingShareDeliveryId = darkSettleShareDeliveryId(pendingShareDeliveryId, settledId)
                        },
                        onImportActivityChange = { activity ->
                            val next = darkShellBusyStateFromActivity(shellBusyState, activity)
                            if (next != shellBusyState) shellBusyState = next
                        },
                        hoistedUnknownState = hoistedUnknownState,
                        onUnknownStateChange = { state ->
                            val requestsEncoded = darkEncodeUnknownRequests(state.unknownRequests)
                            val routesEncoded = darkEncodeUnknownRouteRequests(state.unknownRouteRequests)
                            val batchEncoded = state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty()
                            val confirmedAt = state.batchConfirmedAt.orEmpty()
                            if (requestsEncoded != hoistedUnknownRequestsEncoded) hoistedUnknownRequestsEncoded = requestsEncoded
                            if (routesEncoded != hoistedUnknownRouteRequestsEncoded) hoistedUnknownRouteRequestsEncoded = routesEncoded
                            if (batchEncoded != hoistedBatchUnknownItemEncoded) hoistedBatchUnknownItemEncoded = batchEncoded
                            if (confirmedAt != hoistedBatchConfirmedAt) hoistedBatchConfirmedAt = confirmedAt
                        },
                        onReady = { if (showMine) mineReady = true },
                    )
                }
            } else {
                DarkLedgerShellMainContent(
                    selectedTab = selectedTab,
                    tabContent = tabContent,
                    readGateway = readGateway,
                    catalogGateway = catalogGateway,
                    insightsGateway = insightsGateway,
                    dataVersion = dataVersion,
                    ledgerRequestedMonth = ledgerRequestedMonth,
                    showMineAvatar = selectedDetailTransactionId == null && selectedAccount == null && !showEntrySheet && !showSearch && !showRecycleBin,
                    contentBottomClearance = contentBottomClearance,
                    onRequestedMonthChange = { ledgerRequestedMonth = it },
                    onDataVersionIncrement = { dataVersion += 1 },
                    onBudgetChanged = { dataVersion = darkShellBumpedDataVersion(dataVersion) },
                    onOpenTransaction = { transactionId -> selectedDetailId = transactionId.value },
                    onOpenSearch = { showSearch = true },
                    onOpenRecycleBin = if (readGateway?.recycleBinAvailable == true) ({ showRecycleBin = true }) else null,
                    onSelectAccount = { account -> selectedAccount = account },
                    onOpenMine = {
                        val next = navigation.openMine()
                        selectedTab = next.selectedTab
                        if (!showMine) mineReady = false
                        showRecycleBin = false
                        showMine = next.showMine
                    },
                )
            }

            if (!showMine && !showSearch && !showRecycleBin && selectedDetailTransactionId == null && selectedAccount == null) {
                DarkFloatingDockBar(
                    selectedTab = selectedTab,
                    onSelectTab = { tab ->
                        val next = navigation.selectTab(tab)
                        selectedTab = next.selectedTab
                        if (showMine && !next.showMine) mineReady = false
                        showMine = next.showMine
                    },
                    onAddClick = {
                        entrySheetInitialKindName = DarkEntryKind.EXPENSE.name
                        entrySheetRequestKey += 1
                        quickEntryReady = false
                        onAddClick()
                        showEntrySheet = true
                    },
                    bottomPadding = dockBottomPadding,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            DarkLedgerShellOverlays(
                showMine = showMine,
                showEntrySheet = showEntrySheet,
                entryGateway = entryGateway,
                entrySheetInitialKind = entrySheetInitialKind,
                entrySheetRequestKey = entrySheetRequestKey,
                dataVersion = dataVersion,
                selectedAccount = selectedAccount,
                readGateway = readGateway,
                reconciliationGateway = reconciliationGateway,
                showSearch = showSearch,
                showRecycleBin = showRecycleBin,
                unresolvedOperations = unresolvedOperations,
                selectedDetailTransactionId = selectedDetailTransactionId,
                onDismissEntrySheet = {
                    showEntrySheet = false
                    quickEntryReady = false
                    shellBusyState = darkResetQuickEntryBusy(shellBusyState)
                },
                onEntrySaved = {
                    showEntrySheet = false
                    quickEntryReady = false
                    shellBusyState = darkResetQuickEntryBusy(shellBusyState)
                    dataVersion += 1
                    toastMessage = "已记下"
                },
                onEntryActivityChange = { activity ->
                    quickEntryReady = true
                    val next = darkApplyQuickEntryActivity(shellBusyState, activity)
                    if (next != shellBusyState) shellBusyState = next
                },
                onDismissAccount = { selectedAccount = null },
                onCloseSearch = { showSearch = false },
                onCloseRecycleBin = {
                    showRecycleBin = false
                    recycleSubmitting = false
                },
                onOpenTransaction = { transactionId -> selectedDetailId = transactionId.value },
                onDismissDetail = {
                    selectedDetailId = null
                    detailSubmitting = false
                },
                onDetailSubmittingChange = { detailSubmitting = it },
                onRecycleSubmittingChange = { recycleSubmitting = it },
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
                    val next = navigation.openMine()
                    selectedTab = next.selectedTab
                    mineReady = false
                    showRecycleBin = false
                    showMine = next.showMine
                },
            )
        }
    }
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
    )

private fun darkResetQuickEntryBusy(current: DarkShellBusyState): DarkShellBusyState = current.copy(quickEntryHasUnsavedInput = false, quickEntryBusy = false)

private fun darkApplyQuickEntryActivity(
    current: DarkShellBusyState,
    activity: DarkQuickEntryActivityState,
): DarkShellBusyState = current.copy(quickEntryHasUnsavedInput = activity.hasUnsavedInput, quickEntryBusy = activity.busy)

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
    dataVersion: Int,
    ledgerRequestedMonth: YearMonth?,
    showMineAvatar: Boolean,
    contentBottomClearance: Dp,
    onRequestedMonthChange: (YearMonth?) -> Unit,
    onDataVersionIncrement: () -> Unit,
    onBudgetChanged: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    onSelectAccount: (DarkAssetAccountItem) -> Unit,
    onOpenMine: () -> Unit,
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
                    )
                DarkShellTab.INSIGHTS ->
                    DarkInsightsTabScreen(
                        insightsGateway = insightsGateway,
                        dataVersion = dataVersion,
                        onBudgetChanged = onBudgetChanged,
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
    dataVersion: Int,
    selectedAccount: DarkAssetAccountItem?,
    readGateway: DarkLedgerReadGateway?,
    reconciliationGateway: DarkReconciliationGateway?,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    selectedDetailTransactionId: TransactionId?,
    onDismissEntrySheet: () -> Unit,
    onEntrySaved: () -> Unit,
    onEntryActivityChange: (DarkQuickEntryActivityState) -> Unit,
    onDismissAccount: () -> Unit,
    onCloseSearch: () -> Unit,
    onCloseRecycleBin: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onDismissDetail: () -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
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
