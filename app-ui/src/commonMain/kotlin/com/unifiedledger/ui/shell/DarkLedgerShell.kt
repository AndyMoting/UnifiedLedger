package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ExternalNavigationChannel
import com.unifiedledger.ui.ExternalNavigationRequest
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.ShareRejectionReason
import com.unifiedledger.ui.isDarkAppearance
import kotlinx.coroutines.CancellationException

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
    calendarGateway: CalendarReadGateway? = null,
    reconciliationGateway: DarkReconciliationGateway? = null,
    onExit: () -> Unit = {},
    tagMerchantGateway: DarkTagMerchantGateway? = null,
    recurringBillGateway: DarkRecurringBillGateway? = null,
    lendingGateway: DarkLendingGateway? = null,
    appResumeNonce: Int = 0,
    appForeground: Boolean = true,
    clockChangeNonce: Int = 0,
) {
    val darkTheme = isDarkAppearance(LocalAppearancePreferences.current.appearance())
    var selectedTabName by rememberSaveable { mutableStateOf(initialTab.name) }
    val selectedTab = darkShellTabForName(selectedTabName)
    var showMine by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showRecycleBin by rememberSaveable { mutableStateOf(false) }
    var showEntrySheet by rememberSaveable { mutableStateOf(false) }
    var dataVersion by rememberSaveable { mutableStateOf(0) }
    var ledgerGenerationKey by rememberSaveable { mutableStateOf(0) }
    var restoreTerminalEncoded by rememberSaveable { mutableStateOf<String?>(null) }
    val restoreTerminal = darkShellRestoreTerminal(restoreConfirmHost?.terminalState, restoreTerminalEncoded)
    var ledgerRequestedMonthEncoded by rememberSaveable(ledgerGenerationKey) { mutableStateOf<String?>(null) }
    var insightsRequestedMonthEncoded by rememberSaveable(ledgerGenerationKey) { mutableStateOf<String?>(null) }
    var calendarRequestedDateEncoded by rememberSaveable(ledgerGenerationKey) { mutableStateOf<String?>(null) }
    var ledgerRequestedFocusDateEncoded by rememberSaveable(ledgerGenerationKey) { mutableStateOf<String?>(null) }
    val ledgerRequestedMonth = darkDecodeMonthAnchor(ledgerRequestedMonthEncoded)
    val insightsRequestedMonth = darkDecodeMonthAnchor(insightsRequestedMonthEncoded)
    val calendarRequestedDate = darkDecodeDateAnchor(calendarRequestedDateEncoded)
    val ledgerRequestedFocusDate = darkDecodeDateAnchor(ledgerRequestedFocusDateEncoded)
    var selectedAccount by remember { mutableStateOf<DarkAssetAccountItem?>(null) }
    var selectedDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    val unresolvedOperations = remember(ledgerGenerationKey) { DarkUnresolvedOperationHolder() }
    val budgetUnknownFreezeHolder =
        rememberSaveable(ledgerGenerationKey, saver = DarkBudgetUnknownFreezeHolder.saver()) {
            DarkBudgetUnknownFreezeHolder()
        }
    var detailSubmitting by remember { mutableStateOf(false) }
    var recycleSubmitting by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var shareRejection by remember { mutableStateOf<ShareRejectionReason?>(null) }
    var pendingShareDeliveryId by rememberSaveable { mutableStateOf<String?>(null) }
    var entrySheetInitialKindName by rememberSaveable { mutableStateOf(DarkEntryKind.EXPENSE.name) }
    var entrySheetRequestKey by rememberSaveable { mutableStateOf(0) }
    var quickEntryReady by remember { mutableStateOf(false) }
    var mineReady by remember { mutableStateOf(false) }
    var hoistedUnknownRequestsEncoded by rememberSaveable { mutableStateOf("") }
    var hoistedUnknownRouteRequestsEncoded by rememberSaveable { mutableStateOf("") }
    var hoistedBatchUnknownItemEncoded by rememberSaveable { mutableStateOf("") }
    var hoistedBatchConfirmedAt by rememberSaveable { mutableStateOf("") }
    var shellBusyState by remember { mutableStateOf(DarkShellBusyState()) }
    var pendingExternalNavigationEncoded by rememberSaveable { mutableStateOf<String?>(null) }
    val incrementDataVersion: () -> Unit = { dataVersion += 1 }
    val bumpDataVersion: () -> Unit = { dataVersion = darkShellBumpedDataVersion(dataVersion) }
    val latestReadGateway = rememberUpdatedState(readGateway)
    val latestSelectedAccount = rememberUpdatedState(selectedAccount)
    LaunchedEffect(readGateway, selectedAccount?.accountId, dataVersion, ledgerGenerationKey) {
        val current = latestSelectedAccount.value ?: return@LaunchedEffect
        val activeGateway = latestReadGateway.value ?: return@LaunchedEffect
        val startLedgerId = activeGateway.ledgerId
        val startGeneration = activeGateway.runtimeGeneration
        val result =
            try {
                activeGateway.loadAssets()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (latestReadGateway.value !== activeGateway) return@LaunchedEffect
        val latest = latestSelectedAccount.value ?: return@LaunchedEffect
        if (latest.accountId != current.accountId) return@LaunchedEffect
        val refreshed =
            darkRefreshAccountSnapshot(
                current = latest,
                data = (result as? DarkAssetsResult.Loaded)?.data,
                ledgerUnchanged =
                    activeGateway.ledgerId == startLedgerId &&
                        activeGateway.runtimeGeneration == startGeneration,
            )
        if (refreshed != latest) selectedAccount = refreshed
    }
    LaunchedEffect(entryGateway, dataVersion, ledgerGenerationKey) {
        val activeGateway = entryGateway ?: return@LaunchedEffect
        if (dataVersion > 0 || ledgerGenerationKey > 0) {
            activeGateway.invalidateOptionsCache()
        }
        activeGateway.prewarmOptions()
    }
    val incrementEntrySheetRequestKey: () -> Unit = { entrySheetRequestKey += 1 }
    val updateShellBusyState: ((DarkShellBusyState) -> DarkShellBusyState) -> Unit = { transform ->
        shellBusyState = transform(shellBusyState)
    }
    val remaining6 = rememberSaveable(ledgerGenerationKey, saver = DARK_SHELL_REMAINING6_STATE_SAVER) { DarkShellRemaining6State() }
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
    var detailNestedBackHandler by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var ledgerNestedBackHandler by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var calendarNestedBackHandler by remember { mutableStateOf<(() -> Boolean)?>(null) }
    val routeReplacementTransactionId = remaining6.routeReplacementTransactionId?.let(::TransactionId)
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
            onIncrementDataVersion = incrementDataVersion,
            onToastMessageChange = { toastMessage = it },
            onShowEntrySheetChange = { showEntrySheet = it },
            onQuickEntryReadyChange = { quickEntryReady = it },
            onEntrySheetInitialKindNameChange = { entrySheetInitialKindName = it },
            onIncrementEntrySheetRequestKey = incrementEntrySheetRequestKey,
            onSelectedAccountChange = { selectedAccount = it },
            onClearAccountFlowBackHandler = { accountFlowNestedBackHandler = null },
            onClearInsightsBackHandler = { insightsNestedBackHandler = null },
        )
    DarkLedgerShellScaffold(
        modifier = modifier,
        tabContent = tabContent,
        backHandler = backHandler,
        onAddClick = onAddClick,
        onExternalNavigation = onExternalNavigation,
        onExit = onExit,
        onRestoreCommitted = onRestoreCommitted,
        onCatalogChanged = onCatalogChanged,
        entryGateway = entryGateway,
        readGateway = readGateway,
        importGateway = importGateway,
        readableExportGateway = readableExportGateway,
        backupRestoreGateway = backupRestoreGateway,
        restoreConfirmHost = restoreConfirmHost,
        catalogGateway = catalogGateway,
        insightsGateway = insightsGateway,
        calendarGateway = calendarGateway,
        reconciliationGateway = reconciliationGateway,
        tagMerchantGateway = tagMerchantGateway,
        recurringBillGateway = recurringBillGateway,
        lendingGateway = lendingGateway,
        externalNavigationChannel = externalNavigationChannel,
        inboundHostToken = inboundHostToken,
        activePendingHost = activePendingHost,
        entryFrozenSnapshotStore = entryFrozenSnapshotStore,
        unresolvedOperations = unresolvedOperations,
        budgetUnknownFreezeHolder = budgetUnknownFreezeHolder,
        shellLedgerIdProvider = shellLedgerIdProvider,
        remaining6 = remaining6,
        remaining6Wiring = remaining6Wiring,
        darkTheme = darkTheme,
        selectedTab = selectedTab,
        showMine = showMine,
        showSearch = showSearch,
        showRecycleBin = showRecycleBin,
        showEntrySheet = showEntrySheet,
        dataVersion = dataVersion,
        ledgerGenerationKey = ledgerGenerationKey,
        restoreTerminal = restoreTerminal,
        ledgerRequestedMonth = ledgerRequestedMonth,
        insightsRequestedMonth = insightsRequestedMonth,
        selectedAccount = selectedAccount,
        selectedDetailId = selectedDetailId,
        detailSubmitting = detailSubmitting,
        recycleSubmitting = recycleSubmitting,
        toastMessage = toastMessage,
        shareRejection = shareRejection,
        pendingShareDeliveryId = pendingShareDeliveryId,
        entrySheetInitialKindName = entrySheetInitialKindName,
        quickEntrySuggestionPrefill = remaining6.quickEntrySuggestionPrefill,
        entrySheetRequestKey = entrySheetRequestKey,
        quickEntryReady = quickEntryReady,
        mineReady = mineReady,
        hoistedUnknownRequestsEncoded = hoistedUnknownRequestsEncoded,
        hoistedUnknownRouteRequestsEncoded = hoistedUnknownRouteRequestsEncoded,
        hoistedBatchUnknownItemEncoded = hoistedBatchUnknownItemEncoded,
        hoistedBatchConfirmedAt = hoistedBatchConfirmedAt,
        pendingExternalNavigationEncoded = pendingExternalNavigationEncoded,
        accountFlowNestedBackHandler = accountFlowNestedBackHandler,
        insightsNestedBackHandler = insightsNestedBackHandler,
        ledgerNestedBackHandler = ledgerNestedBackHandler,
        calendarNestedBackHandler = calendarNestedBackHandler,
        onSelectedTabChange = { selectedTabName = it.name },
        onShowMineChange = { showMine = it },
        onShowSearchChange = { showSearch = it },
        onShowRecycleBinChange = { showRecycleBin = it },
        onShowEntrySheetChange = { showEntrySheet = it },
        onLedgerRequestedMonthChange = { ledgerRequestedMonthEncoded = darkEncodeMonthAnchor(it) },
        onInsightsRequestedMonthChange = { insightsRequestedMonthEncoded = darkEncodeMonthAnchor(it) },
        onSelectedAccountChange = { selectedAccount = it },
        onSelectedDetailIdChange = { selectedDetailId = it },
        onDetailSubmittingChange = { detailSubmitting = it },
        onRecycleSubmittingChange = { recycleSubmitting = it },
        onToastMessageChange = { toastMessage = it },
        onShareRejectionChange = { shareRejection = it },
        onPendingShareDeliveryIdChange = { pendingShareDeliveryId = it },
        onEntrySheetInitialKindNameChange = { entrySheetInitialKindName = it },
        onEntrySheetRequestKeyChange = { entrySheetRequestKey = it },
        onQuickEntryReadyChange = { quickEntryReady = it },
        onMineReadyChange = { mineReady = it },
        onDataVersionChange = { dataVersion = it },
        onIncrementDataVersion = incrementDataVersion,
        onBumpDataVersion = bumpDataVersion,
        onIncrementEntrySheetRequestKey = incrementEntrySheetRequestKey,
        onUpdateShellBusyState = updateShellBusyState,
        onLedgerGenerationKeyChange = { ledgerGenerationKey = it },
        onRestoreTerminalEncodedChange = { restoreTerminalEncoded = it },
        onHoistedUnknownRequestsEncodedChange = { hoistedUnknownRequestsEncoded = it },
        onHoistedUnknownRouteRequestsEncodedChange = { hoistedUnknownRouteRequestsEncoded = it },
        onHoistedBatchUnknownItemEncodedChange = { hoistedBatchUnknownItemEncoded = it },
        onHoistedBatchConfirmedAtChange = { hoistedBatchConfirmedAt = it },
        onShellBusyStateChange = { shellBusyState = it },
        onPendingExternalNavigationEncodedChange = { pendingExternalNavigationEncoded = it },
        onAccountFlowNestedBackHandlerChange = { accountFlowNestedBackHandler = it },
        onInsightsNestedBackHandlerChange = { insightsNestedBackHandler = it },
        onLedgerNestedBackHandlerChange = { ledgerNestedBackHandler = it },
        onCalendarNestedBackHandlerChange = { calendarNestedBackHandler = it },
        detailNestedBackHandler = detailNestedBackHandler,
        onDetailNestedBackHandlerChange = { detailNestedBackHandler = it },
        calendarRequestedDate = calendarRequestedDate,
        onCalendarRequestedDateChange = { calendarRequestedDateEncoded = darkEncodeDateAnchor(it) },
        ledgerRequestedFocusDate = ledgerRequestedFocusDate,
        onLedgerRequestedFocusDateChange = { ledgerRequestedFocusDateEncoded = darkEncodeDateAnchor(it) },
        appResumeNonce = appResumeNonce,
        appForeground = appForeground,
        clockChangeNonce = clockChangeNonce,
    )
}
