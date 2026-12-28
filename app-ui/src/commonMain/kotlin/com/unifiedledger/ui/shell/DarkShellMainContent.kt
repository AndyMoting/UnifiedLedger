package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ExternalNavigationChannel
import com.unifiedledger.ui.ExternalNavigationRequest
import com.unifiedledger.ui.ShareRejectionReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiBackdrop
import kotlin.time.Clock

/** The shell foreground header/avatar is suppressed while a Calendar overlay owns the screen. */
internal fun darkShellForegroundHeaderVisible(
    showMineAvatar: Boolean,
    calendarOverlayOpen: Boolean,
): Boolean = showMineAvatar && !calendarOverlayOpen

/** A focused-day request must not survive after the user leaves the Ledger tab. */
internal fun darkShellShouldClearLedgerFocusDate(
    selectedTab: DarkShellTab,
    requestedFocusDate: LocalDate?,
): Boolean = selectedTab != DarkShellTab.LEDGER && requestedFocusDate != null

private fun darkShellOpenLedgerMonth(
    month: YearMonth,
    navigation: DarkShellNavigation,
    remaining6Wiring: DarkShellRemaining6Wiring,
    showMine: Boolean,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onLedgerRequestedFocusDateChange: (LocalDate?) -> Unit,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onInsightsNestedBackHandlerChange: ((() -> Boolean)?) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
) {
    if (remaining6Wiring.effectiveShellBusyState.blocksDock) return
    val next = navigation.selectTab(DarkShellTab.LEDGER)
    onLedgerRequestedFocusDateChange(null)
    onLedgerRequestedMonthChange(month)
    onSelectedTabChange(next.selectedTab)
    if (showMine && !next.showMine) onMineReadyChange(false)
    onInsightsNestedBackHandlerChange(null)
    onShowMineChange(next.showMine)
}

private fun darkShellPrepareSuggestionPrefill(
    remaining6: DarkShellRemaining6State,
    openQuickEntry: (DarkEntryKind, String?, String?) -> Unit,
    candidate: SuggestionPrefillCandidate,
) {
    openQuickEntry(darkEntryKindForSuggestion(candidate.entryKind), null, null)
    remaining6.prepareSuggestionPrefill(candidate)
}

private fun darkShellOpenLedgerDay(
    date: LocalDate,
    navigation: DarkShellNavigation,
    remaining6Wiring: DarkShellRemaining6Wiring,
    showMine: Boolean,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onLedgerRequestedFocusDateChange: (LocalDate?) -> Unit,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onInsightsNestedBackHandlerChange: ((() -> Boolean)?) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
) {
    if (remaining6Wiring.effectiveShellBusyState.blocksDock) return
    val next = navigation.selectTab(DarkShellTab.LEDGER)
    onLedgerRequestedMonthChange(YearMonth(date.year, date.monthNumber))
    onLedgerRequestedFocusDateChange(date)
    onSelectedTabChange(next.selectedTab)
    if (showMine && !next.showMine) onMineReadyChange(false)
    onInsightsNestedBackHandlerChange(null)
    onShowMineChange(next.showMine)
}

@Composable
private fun rememberDarkShellCalendarState(
    calendarGateway: CalendarReadGateway?,
    ledgerGenerationKey: Int,
    ledgerRequestedMonth: YearMonth?,
    dataVersion: Int,
): CalendarScreenState {
    val calendarFallbackMonth = remember { MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }) }
    return rememberCalendarScreenState(
        calendarGateway = calendarGateway,
        ledgerGenerationKey = ledgerGenerationKey,
        ledgerActiveMonth = ledgerRequestedMonth,
        fallbackMonth = calendarFallbackMonth,
        dataVersion = dataVersion,
    )
}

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
    calendarGateway: CalendarReadGateway?,
    reconciliationGateway: DarkReconciliationGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    recurringBillGateway: DarkRecurringBillGateway? = null,
    lendingGateway: DarkLendingGateway?,
    externalNavigationChannel: ExternalNavigationChannel?,
    inboundHostToken: Any?,
    activePendingHost: DarkPendingOperationsHost,
    entryFrozenSnapshotStore: DarkSaveableEntryFrozenSnapshotStore,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    budgetUnknownFreezeHolder: DarkBudgetUnknownFreezeHolder? = null,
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
    insightsRequestedMonth: YearMonth?,
    selectedAccount: DarkAssetAccountItem?,
    selectedDetailId: String?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    toastMessage: String?,
    shareRejection: ShareRejectionReason?,
    pendingShareDeliveryId: String?,
    entrySheetInitialKindName: String,
    quickEntrySuggestionPrefill: SuggestionPrefillCandidate? = null,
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
    ledgerNestedBackHandler: (() -> Boolean)? = null,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onInsightsRequestedMonthChange: (YearMonth?) -> Unit,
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
    onLedgerNestedBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
    detailNestedBackHandler: (() -> Boolean)? = null,
    onDetailNestedBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
    calendarRequestedDate: LocalDate? = null,
    onCalendarRequestedDateChange: (LocalDate?) -> Unit = {},
    calendarNestedBackHandler: (() -> Boolean)? = null,
    onCalendarNestedBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
    ledgerRequestedFocusDate: LocalDate? = null,
    onLedgerRequestedFocusDateChange: (LocalDate?) -> Unit = {},
    appResumeNonce: Int = 0,
    appForeground: Boolean = true,
    clockChangeNonce: Int = 0,
) {
    val hoistedUnknownState =
        darkShellHoistedUnknownState(hoistedUnknownRequestsEncoded, hoistedUnknownRouteRequestsEncoded, hoistedBatchUnknownItemEncoded, hoistedBatchConfirmedAt)
    val hoistedUnknownCount = darkShellHoistedUnknownCount(hoistedUnknownState)
    var budgetSheetOpen by remember { mutableStateOf(false) }
    val editorReadinessPending = showEntrySheet && !quickEntryReady
    val mineReadinessPending = darkShellMineReadinessPending(showMine, mineReady)
    val selectedDetailTransactionId = selectedDetailId?.let(::TransactionId)
    val annotationEditTransactionId = remaining6.annotationEditTransactionId?.let(::TransactionId)
    val routeReplacementTransactionId = remaining6.routeReplacementTransactionId?.let(::TransactionId)
    val navigation = DarkShellNavigation(selectedTab = selectedTab, showMine = showMine)
    val routeReplacementActive = remaining6.routeReplacementActive || routeReplacementTransactionId != null || remaining6Wiring.routeReplacementUnresolved
    val shellTiltModality =
        CardTiltModality(
            accountFlowOpen = selectedAccount != null,
            quickEntryOpen = showEntrySheet,
            searchOpen = showSearch,
            recycleBinOpen = showRecycleBin,
            detailOpen = selectedDetailTransactionId != null,
            annotationEditOpen = annotationEditTransactionId != null,
            routeReplacementOpen = routeReplacementActive,
            lendingPositionsOpen = remaining6.showLendingPositions,
            mineOpen = showMine,
            budgetSheetOpen = budgetSheetOpen,
            restoreTerminalOpen = restoreTerminal != null,
        )
    val entrySheetInitialKind =
        DarkEntryKind.entries.firstOrNull { it.name == entrySheetInitialKindName } ?: DarkEntryKind.EXPENSE

    val swipeVoidHost =
        rememberDarkShellSwipeVoidHost(
            readGateway = readGateway,
            unresolvedOperations = unresolvedOperations,
            onIncrementDataVersion = onIncrementDataVersion,
            onToastMessageChange = onToastMessageChange,
            onShowRecycleBinChange = onShowRecycleBinChange,
        )

    DarkShellExternalNavigationEffects(
        selectedTab = selectedTab,
        showMine = showMine,
        entrySheetRequestKey = entrySheetRequestKey,
        pendingShareDeliveryId = pendingShareDeliveryId,
        shellBusyState = remaining6Wiring.effectiveShellBusyState,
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
        val imeBottom = with(density) { WindowInsets.ime.getBottom(this).toDp() }
        val dockBottomPadding = quietDockBottomPadding(navBarBottom)
        val contentBottomClearance = quietContentBottomClearance(navBarBottom)
        val effectiveContentBottomClearance =
            quietEffectiveContentBottomClearance(
                imeBottom = imeBottom,
                contentBottomClearance = contentBottomClearance,
            )
        val backdrop = rememberQuietGlassBackdrop()
        val calendarState = rememberDarkShellCalendarState(calendarGateway, ledgerGenerationKey, ledgerRequestedMonth, dataVersion)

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
                detailNestedBackHandler = detailNestedBackHandler,
                ledgerBackHandler = ledgerNestedBackHandler,
                calendarBackHandler = calendarNestedBackHandler,
                shellBusyState = remaining6Wiring.effectiveShellBusyState,
                routeReplacementDismissBlocked = remaining6Wiring.routeReplacementDismissBlocked,
                detailSubmitting = detailSubmitting,
                recycleSubmitting = recycleSubmitting,
                backHandler = backHandler,
                onDismissEntrySheet = remaining6Wiring.dismissQuickEntry,
                onDismissRouteReplacement = remaining6Wiring.dismissRouteReplacement,
                onDismissAnnotationEdit = remaining6Wiring.dismissAnnotationEdit,
                onDismissDetail = {
                    onSelectedDetailIdChange(null)
                    onDetailSubmittingChange(false)
                },
                onDismissAccount = remaining6Wiring.dismissAccountFlow,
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
            if (!remaining6Wiring.effectiveShellBusyState.blocksMineEntry) {
                val next = navigation.openMine()
                onLedgerRequestedFocusDateChange(null)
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
                    recurringBillGateway = recurringBillGateway,
                    ledgerGenerationKey = ledgerGenerationKey,
                    restoreConfirmHost = restoreConfirmHost,
                    pendingOperationsHost = activePendingHost,
                    topOverlay = topOverlay,
                    backHandler = backHandler,
                    pendingShareDeliveryId = pendingShareDeliveryId,
                    shellBusyState = remaining6Wiring.effectiveShellBusyState,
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
                    entryGateway = entryGateway,
                    readGateway = readGateway,
                    catalogGateway = catalogGateway,
                    insightsGateway = insightsGateway,
                    calendarGateway = calendarGateway,
                    calendarState = calendarState,
                    lendingGateway = lendingGateway,
                    dataVersion = dataVersion,
                    ledgerGenerationKey = ledgerGenerationKey,
                    shellLedgerIdProvider = shellLedgerIdProvider,
                    budgetUnknownFreezeHolder = budgetUnknownFreezeHolder,
                    onBudgetSheetOpenChanged = { budgetSheetOpen = it },
                    ledgerRequestedMonth = ledgerRequestedMonth,
                    ledgerRequestedFocusDate = ledgerRequestedFocusDate,
                    onLedgerRequestedFocusDateChange = onLedgerRequestedFocusDateChange,
                    insightsRequestedMonth = insightsRequestedMonth,
                    backdrop = backdrop,
                    shellTiltModality = shellTiltModality,
                    showMineAvatar = darkShellShowMineAvatar(selectedDetailTransactionId != null, selectedAccount != null, annotationEditTransactionId != null, routeReplacementActive, remaining6.showLendingPositions, showEntrySheet, showSearch, showRecycleBin),
                    contentBottomClearance = contentBottomClearance,
                    onRequestedMonthChange = onLedgerRequestedMonthChange,
                    onInsightsRequestedMonthChange = onInsightsRequestedMonthChange,
                    onSelectedTabChange = onSelectedTabChange,
                    onDataVersionIncrement = onIncrementDataVersion,
                    onBudgetChanged = onBumpDataVersion,
                    onBudgetBusyChanged = { busy -> onUpdateShellBusyState { it.copy(budgetSubmitting = busy) } },
                    onOpenTransaction = { transactionId -> onSelectedDetailIdChange(transactionId.value) },
                    onOpenLedgerMonth = { month ->
                        darkShellOpenLedgerMonth(month, navigation, remaining6Wiring, showMine, onLedgerRequestedMonthChange, onLedgerRequestedFocusDateChange, onSelectedTabChange, onMineReadyChange, onInsightsNestedBackHandlerChange, onShowMineChange)
                    },
                    onOpenLedgerDay = { date ->
                        darkShellOpenLedgerDay(date, navigation, remaining6Wiring, showMine, onLedgerRequestedMonthChange, onLedgerRequestedFocusDateChange, onSelectedTabChange, onMineReadyChange, onInsightsNestedBackHandlerChange, onShowMineChange)
                    },
                    onSwipeVoid = swipeVoidHost::onSwipeVoid,
                    onOpenSearch = { onShowSearchChange(true) },
                    onOpenRecycleBin = if (readGateway?.recycleBinAvailable == true) ({ onShowRecycleBinChange(true) }) else null,
                    onSelectAccount = { account -> onSelectedAccountChange(account) },
                    onOpenLendingPositions = { remaining6.showLendingPositions = true },
                    onOpenMine = openMine,
                    onOpenQuickEntryPrefill = remaining6Wiring.openPrefillQuickEntry,
                    onQuickEntryTemplateCommitted = remaining6Wiring.quickEntryTemplateCommitted,
                    onOpenQuickEntry = {
                        if (!remaining6Wiring.effectiveShellBusyState.blocksDock) {
                            remaining6.clearQuickEntryPrefill()
                            onEntrySheetInitialKindNameChange(DarkEntryKind.EXPENSE.name)
                            onIncrementEntrySheetRequestKey()
                            onQuickEntryReadyChange(false)
                            onAddClick()
                            onShowEntrySheetChange(true)
                        }
                    },
                    onSuggestionPrefill = { candidate -> darkShellPrepareSuggestionPrefill(remaining6, openQuickEntry, candidate) },
                    onInsightsBackHandlerChanged = { handler -> onInsightsNestedBackHandlerChange(handler) },
                    onLedgerNestedBackHandlerChange = onLedgerNestedBackHandlerChange,
                    calendarRequestedDate = calendarRequestedDate,
                    onCalendarRequestedDateChange = onCalendarRequestedDateChange,
                    calendarNestedBackHandler = calendarNestedBackHandler,
                    onCalendarNestedBackHandlerChange = onCalendarNestedBackHandlerChange,
                    showEntrySheet = showEntrySheet,
                    appResumeNonce = appResumeNonce,
                    appForeground = appForeground,
                    clockChangeNonce = clockChangeNonce,
                    ambientCovered = topOverlay != null || budgetSheetOpen,
                )
            }
            CompositionLocalProvider(
                LocalMochiBackdrop provides backdrop,
                LocalActiveGlassBackdrop provides backdrop,
            ) {
                DarkShellDockOverlay(
                    visible =
                        !budgetSheetOpen &&
                            darkShellDockVisible(
                                showMine = showMine,
                                showSearch = showSearch,
                                showRecycleBin = showRecycleBin,
                                annotationEditActive = annotationEditTransactionId != null,
                                routeReplacementActive = routeReplacementActive,
                                showLendingPositions = remaining6.showLendingPositions,
                                detailActive = selectedDetailTransactionId != null,
                                accountActive = selectedAccount != null,
                                imeVisible = quietImeVisible(imeBottom),
                            ),
                    selectedTab = selectedTab,
                    bottomPadding = dockBottomPadding,
                    onSelectTab = { tab ->
                        if (!budgetSheetOpen && !remaining6Wiring.effectiveShellBusyState.blocksDock) {
                            val next = navigation.selectTab(tab)
                            onSelectedTabChange(next.selectedTab)
                            if (showMine && !next.showMine) onMineReadyChange(false)
                            onShowMineChange(next.showMine)
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onOpenSearch = if (readGateway?.searchAvailable == true) ({ onShowSearchChange(true) }) else null,
                )

                DarkShellOverlaysSection(
                    showMine = showMine,
                    showEntrySheet = showEntrySheet,
                    entryGateway = entryGateway,
                    entrySheetInitialKind = entrySheetInitialKind,
                    entrySheetRequestKey = entrySheetRequestKey,
                    quickEntrySuggestionPrefill = quickEntrySuggestionPrefill,
                    ledgerGenerationKey = ledgerGenerationKey,
                    remaining6 = remaining6,
                    remaining6Wiring = remaining6Wiring,
                    dataVersion = dataVersion,
                    selectedAccount = selectedAccount,
                    readGateway = readGateway,
                    reconciliationGateway = reconciliationGateway,
                    activePendingHost = activePendingHost,
                    shellLedgerIdProvider = shellLedgerIdProvider,
                    tagMerchantGateway = tagMerchantGateway,
                    importGateway = importGateway,
                    lendingGateway = lendingGateway,
                    showSearch = showSearch,
                    showRecycleBin = showRecycleBin,
                    entryFrozenSnapshotStore = entryFrozenSnapshotStore,
                    unresolvedOperations = unresolvedOperations,
                    selectedDetailTransactionId = selectedDetailTransactionId,
                    onUpdateShellBusyState = onUpdateShellBusyState,
                    onShowEntrySheetChange = onShowEntrySheetChange,
                    onQuickEntryReadyChange = onQuickEntryReadyChange,
                    onIncrementDataVersion = onIncrementDataVersion,
                    onToastMessageChange = onToastMessageChange,
                    onAccountFlowNestedBackHandlerChange = onAccountFlowNestedBackHandlerChange,
                    onShowSearchChange = onShowSearchChange,
                    onShowRecycleBinChange = onShowRecycleBinChange,
                    onRecycleSubmittingChange = onRecycleSubmittingChange,
                    onSelectedDetailIdChange = onSelectedDetailIdChange,
                    onDetailSubmittingChange = onDetailSubmittingChange,
                    onStartQuickEntry = openQuickEntry,
                    onDetailNestedBackHandlerChange = onDetailNestedBackHandlerChange,
                )
                DarkShellSwipeBannersHost(
                    showMine = showMine,
                    shareRejection = shareRejection,
                    hoistedUnknownCount = hoistedUnknownCount,
                    toastMessage = toastMessage,
                    contentBottomClearance = effectiveContentBottomClearance,
                    onDismissShareRejection = { onShareRejectionChange(null) },
                    onOpenMine = openMine,
                    swipeHost = swipeVoidHost,
                )
            }
        }
    }
}

@Composable
private fun DarkShellOverlaysSection(
    showMine: Boolean,
    showEntrySheet: Boolean,
    entryGateway: DarkEntryGateway?,
    entrySheetInitialKind: DarkEntryKind,
    entrySheetRequestKey: Int,
    quickEntrySuggestionPrefill: SuggestionPrefillCandidate? = null,
    ledgerGenerationKey: Int,
    remaining6: DarkShellRemaining6State,
    remaining6Wiring: DarkShellRemaining6Wiring,
    dataVersion: Int,
    selectedAccount: DarkAssetAccountItem?,
    readGateway: DarkLedgerReadGateway?,
    reconciliationGateway: DarkReconciliationGateway?,
    activePendingHost: DarkPendingOperationsHost,
    shellLedgerIdProvider: () -> LedgerId?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    importGateway: DarkImportGateway?,
    lendingGateway: DarkLendingGateway?,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    entryFrozenSnapshotStore: DarkSaveableEntryFrozenSnapshotStore,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    selectedDetailTransactionId: TransactionId?,
    onUpdateShellBusyState: ((DarkShellBusyState) -> DarkShellBusyState) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onQuickEntryReadyChange: (Boolean) -> Unit,
    onIncrementDataVersion: () -> Unit,
    onToastMessageChange: (String?) -> Unit,
    onAccountFlowNestedBackHandlerChange: ((() -> Boolean)?) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onSelectedDetailIdChange: (String?) -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onStartQuickEntry: (DarkEntryKind, String?, String?) -> Unit,
    onDetailNestedBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
) {
    DarkLedgerShellOverlays(
        showMine = showMine,
        showEntrySheet = showEntrySheet,
        entryGateway = entryGateway,
        entrySheetInitialKind = entrySheetInitialKind,
        entrySheetRequestKey = entrySheetRequestKey,
        entryGenerationKey = ledgerGenerationKey.toString(),
        entryPrefillOriginalTransactionId = remaining6.quickEntryPrefillOriginalTransactionId?.let(::TransactionId),
        entryPrefillCounterpartyId = remaining6.quickEntryPrefillCounterpartyId?.let(::CounterpartyId),
        entryPrefillAccountId = remaining6.quickEntryPrefillAccountId?.let(::AccountId),
        entryPrefill = remaining6.quickEntryPrefill,
        entryPrefillSuggestion = quickEntrySuggestionPrefill,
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
        annotationEditTransactionId = remaining6.annotationEditTransactionId?.let(::TransactionId),
        routeReplacementController = remaining6Wiring.routeReplacementController,
        routeReplacementUnresolved = remaining6Wiring.routeReplacementUnresolved,
        entryFrozenSnapshotStore = entryFrozenSnapshotStore,
        unresolvedOperations = unresolvedOperations,
        selectedDetailTransactionId = selectedDetailTransactionId,
        onDismissEntrySheet = remaining6Wiring.dismissQuickEntry,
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
        onDismissAccount = remaining6Wiring.dismissAccountFlow,
        onStartAccountQuickEntry = remaining6Wiring.openAccountQuickEntry,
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
            onStartQuickEntry(DarkEntryKind.LEND, null, counterpartyId?.value)
        },
        onStartCollect = { counterpartyId ->
            onStartQuickEntry(DarkEntryKind.COLLECT, null, counterpartyId?.value)
        },
        onOpenTransaction = { transactionId -> onSelectedDetailIdChange(transactionId.value) },
        onDismissDetail = {
            onSelectedDetailIdChange(null)
            onDetailSubmittingChange(false)
        },
        onDetailSubmittingChange = onDetailSubmittingChange,
        onRecycleSubmittingChange = onRecycleSubmittingChange,
        onStartRefund = { transactionId ->
            onStartQuickEntry(DarkEntryKind.REFUND, transactionId.value, null)
        },
        onEditAnnotations = { transactionId ->
            remaining6.annotationEditTransactionId = transactionId.value
        },
        onOpenRouteReplacement = { transactionId ->
            remaining6.openRouteReplacement(transactionId.value)
        },
        onDismissAnnotationEdit = remaining6Wiring.dismissAnnotationEdit,
        onAnnotationSubmittingChange = { active ->
            onUpdateShellBusyState { it.copy(annotationEditingBusy = active) }
        },
        onAnnotationSaved = {
            remaining6.annotationEditTransactionId = null
            onUpdateShellBusyState { it.copy(annotationEditingBusy = false) }
            onIncrementDataVersion()
            onToastMessageChange("已保存标签与商家")
        },
        onDismissRouteReplacement = remaining6Wiring.dismissRouteReplacement,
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
        ledgerGenerationKey = ledgerGenerationKey,
        onDetailBackHandlerChanged = onDetailNestedBackHandlerChange,
    )
}

@Composable
internal fun DarkLedgerShellMainContent(
    selectedTab: DarkShellTab,
    tabContent: (@Composable (DarkShellTab) -> Unit)?,
    entryGateway: DarkEntryGateway? = null,
    readGateway: DarkLedgerReadGateway?,
    catalogGateway: DarkCatalogGateway?,
    insightsGateway: DarkInsightsGateway?,
    calendarGateway: CalendarReadGateway?,
    calendarState: CalendarScreenState,
    lendingGateway: DarkLendingGateway?,
    dataVersion: Int,
    ledgerGenerationKey: Int = 0,
    shellLedgerIdProvider: () -> LedgerId? = { null },
    budgetUnknownFreezeHolder: DarkBudgetUnknownFreezeHolder? = null,
    onBudgetSheetOpenChanged: (Boolean) -> Unit = {},
    ledgerRequestedMonth: YearMonth?,
    insightsRequestedMonth: YearMonth?,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    showMineAvatar: Boolean,
    contentBottomClearance: Dp,
    onRequestedMonthChange: (YearMonth?) -> Unit,
    onInsightsRequestedMonthChange: (YearMonth?) -> Unit,
    onDataVersionIncrement: () -> Unit,
    onBudgetChanged: () -> Unit,
    onBudgetBusyChanged: ((Boolean) -> Unit)? = null,
    onOpenTransaction: (TransactionId) -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit = {},
    onOpenLedgerDay: (LocalDate) -> Unit = {},
    onSwipeVoid: (TransactionId) -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    onSelectAccount: (DarkAssetAccountItem) -> Unit,
    onOpenLendingPositions: () -> Unit,
    onOpenMine: () -> Unit,
    onOpenQuickEntryPrefill: ((DarkQuickEntryPrefill) -> Unit)? = null,
    onQuickEntryTemplateCommitted: () -> Unit = {},
    quickEntryActionScope: CoroutineScope? = null,
    quickEntryTemplateController: DarkQuickEntryTemplatesController? = null,
    onOpenQuickEntry: () -> Unit = {},
    onSuggestionPrefill: (SuggestionPrefillCandidate) -> Unit = {},
    onInsightsBackHandlerChanged: ((() -> Boolean)?) -> Unit,
    onLedgerNestedBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
    backdrop: MochiBackdrop? = null,
    calendarRequestedDate: LocalDate? = null,
    onCalendarRequestedDateChange: (LocalDate?) -> Unit = {},
    calendarNestedBackHandler: (() -> Boolean)? = null,
    onCalendarNestedBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
    ledgerRequestedFocusDate: LocalDate? = null,
    onLedgerRequestedFocusDateChange: (LocalDate?) -> Unit = {},
    showEntrySheet: Boolean = false,
    appResumeNonce: Int = 0,
    shellTiltModality: CardTiltModality = CardTiltModality(),
    appForeground: Boolean = true,
    clockChangeNonce: Int = 0,
    ambientCovered: Boolean = false,
) {
    val activeLedgerId = readGateway?.ledgerId?.value.orEmpty()
    // Fallback for direct callers: this composable outlives the selected tab, so a scope or
    // controller created here still survives a tab switch during a one-tap dispatch.
    val templateActionScope = quickEntryActionScope ?: rememberCoroutineScope()
    val templateController =
        remember(entryGateway, ledgerGenerationKey, quickEntryTemplateController) {
            quickEntryTemplateController ?: DarkQuickEntryTemplatesController(entryGateway)
        }
    var showCreateAccount by rememberSaveable { mutableStateOf(false) }
    var assetsCanCreate by rememberSaveable { mutableStateOf(false) }
    var calendarOverlayOpen by remember { mutableStateOf(false) }
    val tabStateHolder = rememberSaveableStateHolder()
    val headerState = rememberSaveable(saver = QuietHeaderStateSaver) { QuietHeaderState() }
    val budgetSheetLauncher = remember { DarkBudgetSheetLauncher() }
    var budgetBackHandler by remember { mutableStateOf<(() -> Boolean)?>(null) }
    val budgetTarget = budgetSheetLauncher.target
    val latestBudgetBackHandler = rememberUpdatedState(budgetBackHandler)
    val latestOnBudgetSheetOpenChanged = rememberUpdatedState(onBudgetSheetOpenChanged)
    val latestSelectedTab = rememberUpdatedState(selectedTab)
    val latestOnSelectedTabChange = rememberUpdatedState(onSelectedTabChange)
    val latestOnRequestedMonthChange = rememberUpdatedState(onRequestedMonthChange)
    val latestLedgerRequestedMonth = rememberUpdatedState(ledgerRequestedMonth)
    val latestInsightsRequestedMonth = rememberUpdatedState(insightsRequestedMonth)
    val latestOnInsightsRequestedMonthChange = rememberUpdatedState(onInsightsRequestedMonthChange)
    val latestBudgetTarget = rememberUpdatedState(budgetTarget)
    LaunchedEffect(budgetTarget != null) {
        latestOnBudgetSheetOpenChanged.value(budgetTarget != null)
    }
    val dismissBudgetSheet: () -> Unit = {
        val closing = latestBudgetTarget.value
        budgetBackHandler = null
        budgetSheetLauncher.dismiss()
        if (closing != null) {
            val restoration =
                darkShellBudgetSheetDismissal(
                    closing = closing,
                    ledgerRequestedMonth = latestLedgerRequestedMonth.value,
                    insightsRequestedMonth = latestInsightsRequestedMonth.value,
                )
            if (latestSelectedTab.value != restoration.originTab) {
                latestOnSelectedTabChange.value(restoration.originTab)
            }
            when (closing.source) {
                BudgetEditSource.Ledger ->
                    latestOnRequestedMonthChange.value(restoration.ledgerRequestedMonth)
                BudgetEditSource.Insights ->
                    latestOnInsightsRequestedMonthChange.value(restoration.insightsRequestedMonth)
            }
        }
    }
    val latestDismissBudgetSheet = rememberUpdatedState(dismissBudgetSheet)
    val nestedBudgetBackHandler =
        if (budgetTarget != null) {
            remember(budgetTarget.openSequence) {
                {
                    val inner = latestBudgetBackHandler.value
                    if (inner != null && inner()) {
                        true
                    } else {
                        latestDismissBudgetSheet.value()
                        true
                    }
                }
            }
        } else {
            null
        }
    val latestOnInsightsBackHandlerChanged = rememberUpdatedState(onInsightsBackHandlerChanged)
    DisposableEffect(nestedBudgetBackHandler) {
        latestOnInsightsBackHandlerChanged.value(nestedBudgetBackHandler)
        onDispose { latestOnInsightsBackHandlerChanged.value(null) }
    }
    val budgetLedgerId = shellLedgerIdProvider() ?: readGateway?.ledgerId
    val budgetRecoveryGeneration = insightsGateway?.recoveryGeneration ?: ledgerGenerationKey
    LaunchedEffect(budgetLedgerId, budgetRecoveryGeneration) {
        budgetUnknownFreezeHolder?.retainGeneration(budgetLedgerId, budgetRecoveryGeneration)
    }
    val openLedgerBudget: (YearMonth) -> Unit = { month ->
        budgetSheetLauncher.open(
            month = month,
            source = BudgetEditSource.Ledger,
            ledgerId = budgetLedgerId,
            recoveryGeneration = budgetRecoveryGeneration,
        )
    }
    val openInsightsBudget: (YearMonth) -> Unit = { month ->
        budgetSheetLauncher.open(
            month = month,
            source = BudgetEditSource.Insights,
            ledgerId = budgetLedgerId,
            recoveryGeneration = budgetRecoveryGeneration,
        )
    }
    LaunchedEffect(selectedTab) {
        if (selectedTab != DarkShellTab.ASSETS) {
            showCreateAccount = false
            assetsCanCreate = false
        }
    }
    LaunchedEffect(selectedTab, calendarRequestedDate, ledgerRequestedFocusDate) {
        if (selectedTab != DarkShellTab.CALENDAR && calendarRequestedDate != null) {
            onCalendarRequestedDateChange(null)
        }
        if (darkShellShouldClearLedgerFocusDate(selectedTab, ledgerRequestedFocusDate)) {
            onLedgerRequestedFocusDateChange(null)
        }
    }
    val density = LocalDensity.current
    val imeBottom = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val effectiveContentBottomClearance =
        quietEffectiveContentBottomClearance(
            imeBottom = imeBottom,
            contentBottomClearance = contentBottomClearance,
        )
    val tabTiltModality =
        shellTiltModality.copy(
            createAccountOpen = shellTiltModality.createAccountOpen || showCreateAccount,
            budgetSheetOpen = shellTiltModality.budgetSheetOpen || budgetTarget != null,
        )
    Box(modifier = Modifier.fillMaxSize()) {
        QuietGlassPage(
            backdrop = backdrop,
            body = {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars),
                ) {
                    CompositionLocalProvider(
                        LocalDockClearance provides effectiveContentBottomClearance,
                        LocalCardTiltModality provides tabTiltModality,
                    ) {
                        tabStateHolder.SaveableStateProvider(selectedTab.name) {
                            if (tabContent != null) {
                                tabContent(selectedTab)
                            } else {
                                when (selectedTab) {
                                    DarkShellTab.LEDGER ->
                                        DarkLedgerTabScreen(
                                            readGateway = readGateway,
                                            entryGateway = entryGateway,
                                            onOpenQuickEntryPrefill = onOpenQuickEntryPrefill,
                                            onQuickEntryTemplateCommitted = onQuickEntryTemplateCommitted,
                                            quickEntryActionScope = templateActionScope,
                                            quickEntryTemplateController = templateController,
                                            dataVersion = dataVersion,
                                            ledgerId = activeLedgerId,
                                            ledgerGenerationKey = ledgerGenerationKey,
                                            requestedMonth = ledgerRequestedMonth,
                                            onRequestedMonthChange = onRequestedMonthChange,
                                            requestedFocusDate = ledgerRequestedFocusDate,
                                            onRequestedFocusDateConsumed = { onLedgerRequestedFocusDateChange(null) },
                                            onOpenTransaction = onOpenTransaction,
                                            onOpenRecycleBin = onOpenRecycleBin,
                                            onSwipeVoid = onSwipeVoid,
                                            onOpenBudget = openLedgerBudget,
                                            onOpenCalendarDate = { date ->
                                                onCalendarRequestedDateChange(date)
                                                onSelectedTabChange(DarkShellTab.CALENDAR)
                                            },
                                            onOpenQuickEntry = onOpenQuickEntry,
                                            onFocusedDayBackHandlerChanged = onLedgerNestedBackHandlerChange,
                                            appResumeNonce = appResumeNonce,
                                            quickEntryActive = showEntrySheet,
                                            onHeaderStateChange = { title, progress ->
                                                headerState.update(DarkShellTab.LEDGER, title, progress)
                                            },
                                        )
                                    DarkShellTab.CALENDAR ->
                                        CalendarTabScreen(
                                            calendarState = calendarState,
                                            dataVersion = dataVersion,
                                            ledgerActiveMonth = ledgerRequestedMonth,
                                            requestedDate = calendarRequestedDate,
                                            onRequestedDateConsumed = { onCalendarRequestedDateChange(null) },
                                            onOpenTransaction = onOpenTransaction,
                                            onOpenLedgerMonth = onOpenLedgerMonth,
                                            onOpenLedgerDay = onOpenLedgerDay,
                                            calendarGateway = calendarGateway,
                                            onCalendarNestedBackHandlerChanged = onCalendarNestedBackHandlerChange,
                                            ambientForeground = appForeground,
                                            ambientCovered = ambientCovered,
                                            appResumeNonce = appResumeNonce,
                                            clockChangeNonce = clockChangeNonce,
                                            onOverlayOpenChanged = { calendarOverlayOpen = it },
                                            onHeaderStateChange = { title, progress ->
                                                headerState.update(DarkShellTab.CALENDAR, title, progress)
                                            },
                                        )
                                    DarkShellTab.ASSETS ->
                                        DarkAssetsTabScreen(
                                            readGateway = readGateway,
                                            dataVersion = dataVersion,
                                            ledgerId = activeLedgerId,
                                            onDataChanged = onDataVersionIncrement,
                                            onSelectAccount = onSelectAccount,
                                            onOpenTransaction = onOpenTransaction,
                                            ledgerGenerationKey = ledgerGenerationKey,
                                            catalogGateway = catalogGateway,
                                            onCatalogChanged = onDataVersionIncrement,
                                            lendingAvailable = lendingGateway?.available == true,
                                            onOpenLendingPositions = if (lendingGateway?.available == true) onOpenLendingPositions else null,
                                            createExpandedOverride = showCreateAccount,
                                            onCreateExpandedOverrideChange = { showCreateAccount = it },
                                            onCreateAvailableChange = { assetsCanCreate = it },
                                            onHeaderStateChange = { title, progress ->
                                                headerState.update(DarkShellTab.ASSETS, title, progress)
                                            },
                                        )
                                    DarkShellTab.INSIGHTS ->
                                        DarkInsightsTabScreen(
                                            insightsGateway = insightsGateway,
                                            dataVersion = dataVersion,
                                            onBudgetChanged = onBudgetChanged,
                                            onBackHandlerChanged = onInsightsBackHandlerChanged,
                                            onBudgetBusyChanged = onBudgetBusyChanged,
                                            onOpenBudget = openInsightsBudget,
                                            requestedMonth = insightsRequestedMonth,
                                            onRequestedMonthChange = onInsightsRequestedMonthChange,
                                            onSuggestionPrefill = onSuggestionPrefill,
                                            onHeaderStateChange = { title, progress ->
                                                headerState.update(DarkShellTab.INSIGHTS, title, progress)
                                            },
                                        )
                                }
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
                    if (darkShellForegroundHeaderVisible(showMineAvatar = showMineAvatar, calendarOverlayOpen = calendarOverlayOpen)) {
                        if (tabContent == null) {
                            val compactTitle = headerState.title(selectedTab)
                            QuietCompactHeaderTitle(
                                title = compactTitle,
                                progress = { headerState.progress(selectedTab) },
                                modifier =
                                    Modifier
                                        .align(Alignment.TopStart)
                                        .padding(
                                            start = QUIET_HEADER_CONTROL_MARGIN + QUIET_HEADER_CONTROL_SIZE + QUIET_HEADER_CONTROL_GAP,
                                            end = QUIET_HEADER_CONTROL_MARGIN + QUIET_HEADER_CONTROL_SIZE + QUIET_HEADER_CONTROL_GAP,
                                            top = QUIET_HEADER_CONTROL_MARGIN,
                                        ).fillMaxWidth(),
                            )
                        }
                        if (selectedTab in darkShellMineAvatarTabs) {
                            DarkMineAvatarButton(
                                onClick = onOpenMine,
                                modifier = Modifier.align(Alignment.TopStart).padding(AVATAR_MARGIN),
                            )
                        }
                        when (darkShellTopAction(selectedTab, assetsCanCreate)) {
                            DarkShellTopAction.QUICK_ENTRY ->
                                DarkQuickEntryButton(
                                    onClick = onOpenQuickEntry,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(AVATAR_MARGIN),
                                )
                            DarkShellTopAction.CREATE_ACCOUNT ->
                                DarkQuickEntryButton(
                                    onClick = { showCreateAccount = true },
                                    contentDescription = "新建账户",
                                    modifier = Modifier.align(Alignment.TopEnd).padding(AVATAR_MARGIN),
                                )
                            DarkShellTopAction.NONE -> Unit
                        }
                    }
                }
            },
        )
        if (budgetTarget != null) {
            DarkBudgetSheet(
                gateway = insightsGateway,
                month = budgetTarget.month,
                onDismiss = dismissBudgetSheet,
                modifier = Modifier.fillMaxSize(),
                onBudgetChanged = onBudgetChanged,
                onBackHandlerChanged = { budgetBackHandler = it },
                onBudgetBusyChanged = onBudgetBusyChanged,
                target = budgetTarget,
                autoOpenTotal = budgetTarget.source == BudgetEditSource.Ledger,
                unknownFreezeHolder = budgetUnknownFreezeHolder,
            )
        }
    }
}
