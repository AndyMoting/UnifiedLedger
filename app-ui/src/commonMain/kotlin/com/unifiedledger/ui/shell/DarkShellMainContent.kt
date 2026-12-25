package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ExternalNavigationChannel
import com.unifiedledger.ui.ExternalNavigationRequest
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.ShareRejectionReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.rememberMochiBackdrop

@Composable
internal fun DarkLedgerShellScaffold(
    modifier: Modifier,
    tabContent: (@Composable (DarkShellTab) -> Unit)?,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit,
    onAddClick: () -> Unit,
    onExternalNavigation: (ExternalNavigationRequest) -> Unit,
    onExit: () -> Unit,
    onRestoreCommitted: () -> Unit,
    onCatalogChanged: () -> Unit,
    entryGateway: DarkEntryGateway?,
    readGateway: DarkLedgerReadGateway?,
    importGateway: DarkImportGateway?,
    readableExportGateway: DarkReadableExportGateway?,
    backupRestoreGateway: DarkBackupRestoreGateway?,
    restoreConfirmHost: DarkBackupRestoreHost?,
    catalogGateway: DarkCatalogGateway?,
    insightsGateway: DarkInsightsGateway?,
    reconciliationGateway: DarkReconciliationGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    lendingGateway: DarkLendingGateway?,
    externalNavigationChannel: ExternalNavigationChannel?,
    inboundHostToken: Any?,
    activePendingHost: DarkPendingOperationsHost,
    entryFrozenSnapshotStore: DarkSaveableEntryFrozenSnapshotStore,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    shellLedgerIdProvider: () -> LedgerId?,
    remaining6: DarkShellRemaining6State,
    remaining6Wiring: DarkShellRemaining6Wiring,
    darkTheme: Boolean,
    selectedTab: DarkShellTab,
    showMine: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    showEntrySheet: Boolean,
    dataVersion: Int,
    ledgerGenerationKey: Int,
    restoreTerminal: DarkRestoreTerminalState?,
    ledgerRequestedMonth: YearMonth?,
    selectedAccount: DarkAssetAccountItem?,
    selectedDetailId: String?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    toastMessage: String?,
    shareRejection: ShareRejectionReason?,
    pendingShareDeliveryId: String?,
    entrySheetInitialKindName: String,
    entrySheetRequestKey: Int,
    quickEntryReady: Boolean,
    mineReady: Boolean,
    hoistedUnknownRequestsEncoded: String,
    hoistedUnknownRouteRequestsEncoded: String,
    hoistedBatchUnknownItemEncoded: String,
    hoistedBatchConfirmedAt: String,
    pendingExternalNavigationEncoded: String?,
    accountFlowNestedBackHandler: (() -> Boolean)?,
    insightsNestedBackHandler: (() -> Boolean)?,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onSelectedAccountChange: (DarkAssetAccountItem?) -> Unit,
    onSelectedDetailIdChange: (String?) -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onToastMessageChange: (String?) -> Unit,
    onShareRejectionChange: (ShareRejectionReason?) -> Unit,
    onPendingShareDeliveryIdChange: (String?) -> Unit,
    onEntrySheetInitialKindNameChange: (String) -> Unit,
    onEntrySheetRequestKeyChange: (Int) -> Unit,
    onQuickEntryReadyChange: (Boolean) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onDataVersionChange: (Int) -> Unit,
    onIncrementDataVersion: () -> Unit,
    onBumpDataVersion: () -> Unit,
    onIncrementEntrySheetRequestKey: () -> Unit,
    onLedgerGenerationKeyChange: (Int) -> Unit,
    onRestoreTerminalEncodedChange: (String?) -> Unit,
    onHoistedUnknownRequestsEncodedChange: (String) -> Unit,
    onHoistedUnknownRouteRequestsEncodedChange: (String) -> Unit,
    onHoistedBatchUnknownItemEncodedChange: (String) -> Unit,
    onHoistedBatchConfirmedAtChange: (String) -> Unit,
    onShellBusyStateChange: (DarkShellBusyState) -> Unit,
    onUpdateShellBusyState: ((DarkShellBusyState) -> DarkShellBusyState) -> Unit,
    onPendingExternalNavigationEncodedChange: (String?) -> Unit,
    onAccountFlowNestedBackHandlerChange: ((() -> Boolean)?) -> Unit,
    onInsightsNestedBackHandlerChange: ((() -> Boolean)?) -> Unit,
) {
    val hoistedUnknownState =
        darkShellHoistedUnknownState(
            hoistedUnknownRequestsEncoded,
            hoistedUnknownRouteRequestsEncoded,
            hoistedBatchUnknownItemEncoded,
            hoistedBatchConfirmedAt,
        )
    val hoistedUnknownCount = darkShellHoistedUnknownCount(hoistedUnknownState)
    val editorReadinessPending = showEntrySheet && !quickEntryReady
    val mineReadinessPending = darkShellMineReadinessPending(showMine, mineReady)
    val selectedDetailTransactionId = selectedDetailId?.let(::TransactionId)
    val annotationEditTransactionId = remaining6.annotationEditTransactionId?.let(::TransactionId)
    val routeReplacementTransactionId = remaining6.routeReplacementTransactionId?.let(::TransactionId)
    val navigation = DarkShellNavigation(selectedTab = selectedTab, showMine = showMine)
    val routeReplacementController = remaining6Wiring.routeReplacementController
    val routeReplacementDismissBlocked = remaining6Wiring.routeReplacementDismissBlocked
    val routeReplacementUnresolved = remaining6Wiring.routeReplacementUnresolved
    val routeReplacementActive = remaining6.routeReplacementActive || routeReplacementTransactionId != null || routeReplacementUnresolved
    val effectiveShellBusyState = remaining6Wiring.effectiveShellBusyState
    val dismissQuickEntry = remaining6Wiring.dismissQuickEntry
    val dismissRouteReplacement = remaining6Wiring.dismissRouteReplacement
    val dismissAnnotationEdit = remaining6Wiring.dismissAnnotationEdit
    val dismissAccountFlow = remaining6Wiring.dismissAccountFlow
    val entrySheetInitialKind =
        DarkEntryKind.entries.firstOrNull { it.name == entrySheetInitialKindName } ?: DarkEntryKind.EXPENSE

    val swipeScope = rememberCoroutineScope()
    var swipeVoidControllerGeneration by remember { mutableStateOf(0) }
    val swipeVoidController =
        remember(readGateway, swipeVoidControllerGeneration) {
            DarkTransactionVoidController(gateway = readGateway)
        }
    val swipeRestoreController =
        remember(readGateway, unresolvedOperations) {
            DarkTransactionRestoreController(
                gateway = readGateway,
                onUnknownRetained = { requestId, snapshot ->
                    unresolvedOperations.putRestore(requestId, snapshot)
                },
                onUnknownCleared = { _, snapshot ->
                    unresolvedOperations.removeRestore(snapshot)
                },
            )
        }
    var swipeVoidLookupInFlight by remember { mutableStateOf(false) }
    var voidUndoNotice by remember { mutableStateOf<DarkVoidUndoNotice?>(null) }
    var voidUndoNoticeSequence by remember { mutableStateOf(0L) }
    var swipeFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var swipeFeedbackAction by remember { mutableStateOf(DarkSwipeFeedbackAction.None) }

    LaunchedEffect(voidUndoNotice?.noticeId) {
        val active = voidUndoNotice ?: return@LaunchedEffect
        delay(VOID_UNDO_DURATION_MS)
        voidUndoNotice = darkVoidUndoOnTimer(voidUndoNotice, active.noticeId)
    }
    val undoConsuming = voidUndoNotice?.consuming == true
    LaunchedEffect(
        undoConsuming,
        swipeRestoreController.submitting,
        swipeRestoreController.unknownRequestId,
        swipeRestoreController.restoreMessage,
    ) {
        if (!undoConsuming) return@LaunchedEffect
        if (swipeRestoreController.submitting) return@LaunchedEffect
        val active = voidUndoNotice ?: return@LaunchedEffect
        val message = swipeRestoreController.restoreMessage
        val unknown = swipeRestoreController.unknownRequestId != null
        when {
            unknown -> {
                voidUndoNotice = darkVoidUndoClearOnFailure(voidUndoNotice, active.noticeId)
                swipeFeedbackMessage = message ?: DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                swipeFeedbackAction = DarkSwipeFeedbackAction.OpenRecycleBin
            }
            message != null -> {
                voidUndoNotice = darkVoidUndoClearOnFailure(voidUndoNotice, active.noticeId)
                swipeFeedbackMessage = message
                swipeFeedbackAction = DarkSwipeFeedbackAction.OpenRecycleBin
            }
        }
    }
    LaunchedEffect(
        swipeVoidController.submitting,
        swipeVoidController.rechecking,
        swipeVoidController.voidMessage,
        swipeVoidController.unknownRequestId,
    ) {
        if (swipeVoidController.submitting || swipeVoidController.rechecking) return@LaunchedEffect
        val unknown = swipeVoidController.unknownRequestId
        val message = swipeVoidController.voidMessage
        when {
            unknown != null -> {
                swipeFeedbackMessage = message ?: DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                swipeFeedbackAction = DarkSwipeFeedbackAction.RecheckVoid
            }
            message != null -> {
                if (swipeFeedbackAction == DarkSwipeFeedbackAction.RecheckVoid) {
                    swipeFeedbackAction = DarkSwipeFeedbackAction.None
                }
                swipeFeedbackMessage = message
                swipeVoidController.clearMessage()
            }
        }
    }
    val onSwipeVoid: (TransactionId) -> Unit = { transactionId ->
        val busy =
            swipeVoidLookupInFlight ||
                swipeVoidController.submitting ||
                swipeVoidController.unknownRequestId != null ||
                swipeRestoreController.submitting ||
                swipeRestoreController.unknownRequestId != null
        if (!busy) {
            swipeVoidLookupInFlight = true
            swipeFeedbackMessage = null
            swipeFeedbackAction = DarkSwipeFeedbackAction.None
            voidUndoNotice = null
            swipeScope.launch {
                val detailResult =
                    try {
                        readGateway?.loadTransactionDetail(transactionId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
                    }
                swipeVoidLookupInFlight = false
                when (detailResult) {
                    null,
                    is DarkTransactionDetailResult.Unavailable,
                    -> {
                        val message =
                            (detailResult as? DarkTransactionDetailResult.Unavailable)?.message
                                ?: DARK_DETAIL_READ_FAILED_MESSAGE
                        onToastMessageChange(message)
                    }
                    is DarkTransactionDetailResult.Loaded -> {
                        val detail = detailResult.data
                        if (!darkDirectVoidAllowed(detail)) {
                            onToastMessageChange(DARK_DIRECT_VOID_BLOCKED_MESSAGE)
                        } else {
                            voidUndoNoticeSequence += 1L
                            val noticeId = voidUndoNoticeSequence
                            swipeVoidController.submit(
                                transactionId = transactionId,
                                reason = darkDirectVoidReason(),
                                newRequestId = { darkRandomRequestId() },
                                scope = swipeScope,
                                onVoidSuccess = {
                                    onIncrementDataVersion()
                                    voidUndoNotice =
                                        darkVoidUndoNoticeShow(
                                            transactionId = transactionId,
                                            expectedVersion = null,
                                            noticeId = noticeId,
                                        )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    val onUndoVoid: () -> Unit = {
        val active = voidUndoNotice
        val next = active?.let { darkVoidUndoBeginUndo(it, it.noticeId) }
        if (
            next != null &&
            !swipeRestoreController.submitting &&
            swipeRestoreController.unknownRequestId == null
        ) {
            swipeFeedbackMessage = null
            swipeFeedbackAction = DarkSwipeFeedbackAction.None
            voidUndoNotice = next
            val started =
                swipeRestoreController.submit(
                    transactionId = next.transactionId,
                    reason = darkDirectUndoReason(),
                    newRequestId = { darkRandomRequestId() },
                    scope = swipeScope,
                    onRestoreSuccess = {
                        voidUndoNotice = darkVoidUndoClear(voidUndoNotice, next.noticeId)
                        onIncrementDataVersion()
                        onToastMessageChange("已撤销作废")
                    },
                )
            if (!started) {
                voidUndoNotice = darkVoidUndoClearOnFailure(voidUndoNotice, next.noticeId)
                swipeFeedbackMessage =
                    swipeRestoreController.restoreMessage ?: DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
                swipeFeedbackAction = DarkSwipeFeedbackAction.OpenRecycleBin
            }
        }
    }
    val onDismissSwipeFeedback: () -> Unit = {
        swipeFeedbackMessage = null
        swipeFeedbackAction = DarkSwipeFeedbackAction.None
    }
    val onSwipeFeedbackAction: () -> Unit = {
        when (swipeFeedbackAction) {
            DarkSwipeFeedbackAction.None -> onDismissSwipeFeedback()
            DarkSwipeFeedbackAction.OpenRecycleBin -> {
                onDismissSwipeFeedback()
                onShowRecycleBinChange(true)
            }
            DarkSwipeFeedbackAction.RecheckVoid -> {
                swipeVoidController.recheck(
                    scope = swipeScope,
                    onVoidSuccess = {
                        onIncrementDataVersion()
                        swipeFeedbackMessage = null
                        swipeFeedbackAction = DarkSwipeFeedbackAction.None
                        swipeVoidControllerGeneration += 1
                    },
                )
            }
        }
    }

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
        onSelectedTabChange = onSelectedTabChange,
        onShowMineChange = onShowMineChange,
        onMineReadyChange = onMineReadyChange,
        onShowEntrySheetChange = onShowEntrySheetChange,
        onShowSearchChange = onShowSearchChange,
        onShowRecycleBinChange = onShowRecycleBinChange,
        onRecycleSubmittingChange = onRecycleSubmittingChange,
        onQuickEntryReadyChange = onQuickEntryReadyChange,
        onSelectedDetailIdChange = onSelectedDetailIdChange,
        onDetailSubmittingChange = onDetailSubmittingChange,
        onSelectedAccountChange = onSelectedAccountChange,
        onLedgerRequestedMonthChange = onLedgerRequestedMonthChange,
        onEntrySheetInitialKindNameChange = onEntrySheetInitialKindNameChange,
        onEntrySheetRequestKeyChange = onEntrySheetRequestKeyChange,
        onPendingShareDeliveryIdChange = onPendingShareDeliveryIdChange,
        onShellBusyStateChange = onShellBusyStateChange,
        onPendingExternalNavigationEncodedChange = onPendingExternalNavigationEncodedChange,
        onShareRejectionChange = onShareRejectionChange,
        onExternalNavigation = onExternalNavigation,
        onExternalNavigationApplied = {
            remaining6.clearTransientOverlays()
            remaining6.clearQuickEntryPrefill()
            onAccountFlowNestedBackHandlerChange(null)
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
        val contentBottomClearance = dockBottomPadding + maxOf(DOCK_CONTENT_CLEARANCE, DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN)
        val backdrop =
            if (isIosLiquidGlassEnabled(LocalUiStylePreset.current)) {
                rememberMochiBackdrop(background = colors.bg)
            } else {
                null
            }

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
                    onSelectedDetailIdChange(null)
                    onDetailSubmittingChange(false)
                },
                onDismissAccount = dismissAccountFlow,
                onDismissLendingPositions = { remaining6.showLendingPositions = false },
                onDismissSearch = { onShowSearchChange(false) },
                onDismissRecycleBin = {
                    onShowRecycleBinChange(false)
                    onRecycleSubmittingChange(false)
                },
                onFallbackInsightsBack = onExit,
            )
        LaunchedEffect(toastMessage) {
            if (toastMessage != null) {
                delay(TOAST_DURATION_MILLIS)
                onToastMessageChange(null)
            }
        }
        DarkShellCatalogBootstrapEffect(readGateway) {
            onIncrementDataVersion()
            onCatalogChanged()
        }

        val openMine: () -> Unit = {
            if (!effectiveShellBusyState.blocksMineEntry) {
                val next = navigation.openMine()
                onSelectedTabChange(next.selectedTab)
                if (!showMine) onMineReadyChange(false)
                onShowRecycleBinChange(false)
                onInsightsNestedBackHandlerChange(null)
                onShowMineChange(next.showMine)
            }
        }
        val openQuickEntry: (DarkEntryKind, String?, String?) -> Unit = { kind, originalTransactionId, counterpartyId ->
            remaining6.prepareQuickEntry(originalTransactionId, counterpartyId)
            onSelectedDetailIdChange(null)
            onDetailSubmittingChange(false)
            onSelectedAccountChange(null)
            onShowSearchChange(false)
            onShowRecycleBinChange(false)
            onRecycleSubmittingChange(false)
            onEntrySheetInitialKindNameChange(kind.name)
            onIncrementEntrySheetRequestKey()
            onQuickEntryReadyChange(false)
            onUpdateShellBusyState { darkResetQuickEntryBusy(it) }
            onShowEntrySheetChange(true)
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
                    onSelectedTabChange = onSelectedTabChange,
                    onShowMineChange = onShowMineChange,
                    onMineReadyChange = onMineReadyChange,
                    onPendingShareDeliveryIdChange = onPendingShareDeliveryIdChange,
                    onShellBusyStateChange = onShellBusyStateChange,
                    onDataVersionChange = onDataVersionChange,
                    onIncrementDataVersion = onIncrementDataVersion,
                    onLedgerGenerationKeyChange = onLedgerGenerationKeyChange,
                    onHoistedUnknownRequestsEncodedChange = onHoistedUnknownRequestsEncodedChange,
                    onHoistedUnknownRouteRequestsEncodedChange = onHoistedUnknownRouteRequestsEncodedChange,
                    onHoistedBatchUnknownItemEncodedChange = onHoistedBatchUnknownItemEncodedChange,
                    onHoistedBatchConfirmedAtChange = onHoistedBatchConfirmedAtChange,
                    onLedgerRequestedMonthChange = onLedgerRequestedMonthChange,
                    onToastMessageChange = onToastMessageChange,
                    onRestoreTerminalEncodedChange = onRestoreTerminalEncodedChange,
                    onPendingExternalNavigationEncodedChange = onPendingExternalNavigationEncodedChange,
                    onShowEntrySheetChange = onShowEntrySheetChange,
                    onSelectedDetailIdChange = onSelectedDetailIdChange,
                    onDetailSubmittingChange = onDetailSubmittingChange,
                    onSelectedAccountChange = onSelectedAccountChange,
                    onShowSearchChange = onShowSearchChange,
                    onShowRecycleBinChange = onShowRecycleBinChange,
                    onRecycleSubmittingChange = onRecycleSubmittingChange,
                    onClearRemaining6Overlays = { remaining6.clearTransientOverlays() },
                    onClearQuickEntryPrefill = { remaining6.clearQuickEntryPrefill() },
                    onResetRemaining6Busy = { onUpdateShellBusyState { darkShellResetRemaining6Busy(it) } },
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
                    onRequestedMonthChange = onLedgerRequestedMonthChange,
                    onDataVersionIncrement = onIncrementDataVersion,
                    onBudgetChanged = onBumpDataVersion,
                    onBudgetBusyChanged = { busy ->
                        onUpdateShellBusyState { it.copy(budgetSubmitting = busy) }
                    },
                    onOpenTransaction = { transactionId -> onSelectedDetailIdChange(transactionId.value) },
                    onSwipeVoid = onSwipeVoid,
                    onOpenSearch = { onShowSearchChange(true) },
                    onOpenRecycleBin = if (readGateway?.recycleBinAvailable == true) ({ onShowRecycleBinChange(true) }) else null,
                    onSelectAccount = { account -> onSelectedAccountChange(account) },
                    onOpenLendingPositions = { remaining6.showLendingPositions = true },
                    onOpenMine = openMine,
                    onOpenQuickEntry = {
                        if (!effectiveShellBusyState.blocksDock) {
                            remaining6.clearQuickEntryPrefill()
                            onEntrySheetInitialKindNameChange(DarkEntryKind.EXPENSE.name)
                            onIncrementEntrySheetRequestKey()
                            onQuickEntryReadyChange(false)
                            onAddClick()
                            onShowEntrySheetChange(true)
                        }
                    },
                    onInsightsBackHandlerChanged = { handler -> onInsightsNestedBackHandlerChange(handler) },
                    backdrop = backdrop,
                )
            }

            CompositionLocalProvider(
                LocalMochiBackdrop provides backdrop,
                LocalActiveGlassBackdrop provides backdrop,
            ) {
                DarkShellDockOverlay(
                    visible = darkShellDockVisible(showMine, showSearch, showRecycleBin, annotationEditTransactionId != null, routeReplacementActive, remaining6.showLendingPositions, selectedDetailTransactionId != null, selectedAccount != null),
                    selectedTab = selectedTab,
                    bottomPadding = dockBottomPadding,
                    onSelectTab = { tab ->
                        if (!effectiveShellBusyState.blocksDock) {
                            val next = navigation.selectTab(tab)
                            onSelectedTabChange(next.selectedTab)
                            if (showMine && !next.showMine) onMineReadyChange(false)
                            if (tab != DarkShellTab.INSIGHTS) onInsightsNestedBackHandlerChange(null)
                            onShowMineChange(next.showMine)
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onOpenSearch = if (readGateway?.searchAvailable == true) ({ onShowSearchChange(true) }) else null,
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
                        onUpdateShellBusyState { it.copy(quickEntryBusy = busy) }
                    },
                    onEntrySaved = {
                        onShowEntrySheetChange(false)
                        onQuickEntryReadyChange(false)
                        remaining6.clearQuickEntryPrefill()
                        onUpdateShellBusyState { darkResetQuickEntryBusy(it) }
                        onIncrementDataVersion()
                        onToastMessageChange("已记下")
                    },
                    onEntryActivityChange = { activity ->
                        onQuickEntryReadyChange(true)
                        onUpdateShellBusyState { darkApplyQuickEntryActivity(it, activity) }
                    },
                    onDismissAccount = dismissAccountFlow,
                    onAccountFlowBackHandlerChanged = { handler -> onAccountFlowNestedBackHandlerChange(handler) },
                    onReconciliationBusyChanged = { busy ->
                        onUpdateShellBusyState { it.copy(reconciliationBusy = busy) }
                    },
                    onCloseSearch = { onShowSearchChange(false) },
                    onCloseRecycleBin = {
                        onShowRecycleBinChange(false)
                        onRecycleSubmittingChange(false)
                    },
                    onDismissLendingPositions = { remaining6.showLendingPositions = false },
                    onStartLend = { counterpartyId ->
                        openQuickEntry(DarkEntryKind.LEND, null, counterpartyId?.value)
                    },
                    onStartCollect = { counterpartyId ->
                        openQuickEntry(DarkEntryKind.COLLECT, null, counterpartyId?.value)
                    },
                    onOpenTransaction = { transactionId -> onSelectedDetailIdChange(transactionId.value) },
                    onDismissDetail = {
                        onSelectedDetailIdChange(null)
                        onDetailSubmittingChange(false)
                    },
                    onDetailSubmittingChange = onDetailSubmittingChange,
                    onRecycleSubmittingChange = onRecycleSubmittingChange,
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
                        onUpdateShellBusyState { it.copy(annotationEditingBusy = active) }
                    },
                    onAnnotationSaved = {
                        remaining6.annotationEditTransactionId = null
                        onUpdateShellBusyState { it.copy(annotationEditingBusy = false) }
                        onIncrementDataVersion()
                        onToastMessageChange("已保存标签与商家")
                    },
                    onDismissRouteReplacement = dismissRouteReplacement,
                    onEditSuccess = {
                        onIncrementDataVersion()
                        onToastMessageChange("已更正")
                    },
                    onVoidSuccess = {
                        onIncrementDataVersion()
                        onSelectedDetailIdChange(null)
                        onDetailSubmittingChange(false)
                        onToastMessageChange("已作废")
                    },
                    onRestoreSuccess = {
                        onIncrementDataVersion()
                        onToastMessageChange("已恢复")
                    },
                )

                DarkLedgerShellBanners(
                    showMine = showMine,
                    shareRejection = shareRejection,
                    hoistedUnknownCount = hoistedUnknownCount,
                    toastMessage = toastMessage,
                    contentBottomClearance = contentBottomClearance,
                    onDismissShareRejection = { onShareRejectionChange(null) },
                    onOpenMine = openMine,
                    voidUndoNotice = voidUndoNotice,
                    onUndoVoid = onUndoVoid,
                    swipeFeedbackMessage = swipeFeedbackMessage,
                    swipeFeedbackAction = swipeFeedbackAction,
                    swipeRechecking = swipeVoidController.rechecking,
                    onSwipeFeedbackAction = onSwipeFeedbackAction,
                    onDismissSwipeFeedback = onDismissSwipeFeedback,
                )
            }
        }
    }
}

@Composable
internal fun DarkLedgerShellMainContent(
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
    onSwipeVoid: (TransactionId) -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    onSelectAccount: (DarkAssetAccountItem) -> Unit,
    onOpenLendingPositions: () -> Unit,
    onOpenMine: () -> Unit,
    onOpenQuickEntry: () -> Unit = {},
    onInsightsBackHandlerChanged: ((() -> Boolean)?) -> Unit,
    backdrop: MochiBackdrop? = null,
) {
    QuietGlassPage(
        backdrop = backdrop,
        body = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                CompositionLocalProvider(LocalDockClearance provides contentBottomClearance) {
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
                                    onOpenRecycleBin = onOpenRecycleBin,
                                    onSwipeVoid = onSwipeVoid,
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
                }
            }
        },
        foreground = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                if (selectedTab in darkShellMineAvatarTabs && showMineAvatar) {
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd).padding(AVATAR_MARGIN),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DarkMineAvatarButton(onClick = onOpenMine)
                        if (selectedTab == DarkShellTab.LEDGER) {
                            DarkQuickEntryButton(onClick = onOpenQuickEntry)
                        }
                    }
                }
            }
        },
    )
}
