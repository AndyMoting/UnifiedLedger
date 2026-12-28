package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.Job
import kotlinx.datetime.YearMonth

// Round 4 「我的」 screen: import entry + pending-confirmation candidates. All ledger work stays
// behind [DarkImportGateway]; this file only holds top-level presentation state and wiring.
// Import never auto-confirms: a candidate is only booked after the explicit 「确认入账」 tap, and an
// UnknownCommit keeps its exact ImportCandidateConfirmRequest for the inline 「核对状态」 replay.

@Composable
internal fun DarkMineScreen(
    gateway: DarkImportGateway?,
    onBack: () -> Unit,
    onConfirmSuccess: (YearMonth?) -> Unit = {},
    readGateway: DarkLedgerReadGateway? = null,
    onCatalogChanged: () -> Unit = {},
    onOpenLedgerMonth: (YearMonth) -> Unit = {},
    readableExportGateway: DarkReadableExportGateway? = null,
    onReadableExportRunningChange: (Boolean) -> Unit = {},
    backupRestoreGateway: DarkBackupRestoreGateway? = null,
    onRestoreCommitted: () -> Unit = {},
    catalogGateway: DarkCatalogGateway? = null,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
    backHandlerEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    shareDeliveryId: String? = null,
    onShareDeliverySettled: (String?) -> Unit = {},
    onImportActivityChange: (DarkImportActivityState) -> Unit = {},
    hoistedUnknownState: DarkMineUnknownState = DarkMineUnknownState(),
    onUnknownStateChange: (DarkMineUnknownState) -> Unit = {},
    onReady: () -> Unit = {},
    ledgerGenerationKey: Int = 0,
    restoreConfirmHost: DarkBackupRestoreHost? = null,
    onRestoreTerminal: (DarkRestoreTerminalState) -> Unit = {},
    onCatalogBootstrapChanged: () -> Unit = {},
    tagMerchantGateway: DarkTagMerchantGateway? = null,
    recurringBillGateway: DarkRecurringBillGateway? = null,
    onDataChanged: () -> Unit = {},
    routeReplacementBusy: Boolean = false,
    routeReplacementUnresolved: Boolean = false,
    pendingOperationsHost: DarkPendingOperationsHost? = null,
    shellBusyState: DarkShellBusyState = DarkShellBusyState(),
    onOpenRecycleBin: (() -> Unit)? = null,
) {
    val initialHoistedUnknownState = remember(gateway, readGateway, ledgerGenerationKey) { hoistedUnknownState }
    val controllerSaver =
        remember(gateway, readGateway, ledgerGenerationKey) {
            darkMineControllerSaver(
                gateway,
                readGateway,
                onCatalogChanged,
                onConfirmSuccess,
                onCatalogBootstrapChanged,
            )
        }
    val controller =
        rememberSaveable(gateway, readGateway, ledgerGenerationKey, saver = controllerSaver) {
            DarkMineController(gateway, readGateway, onCatalogChanged, onCatalogBootstrapChanged, onConfirmSuccess).apply {
                applyHoistedUnknownState(initialHoistedUnknownState)
            }
        }
    var savedExportRunning by rememberSaveable(readableExportGateway, ledgerGenerationKey) { mutableStateOf(false) }
    val restoredExportWasRunning = remember(readableExportGateway, ledgerGenerationKey) { savedExportRunning }
    val restoredExportNotice = remember(readableExportGateway, ledgerGenerationKey) { darkExportNoticeOnRestore(restoredExportWasRunning, false) }
    var exportInterruptedNoticeVisible by remember(readableExportGateway, ledgerGenerationKey) {
        mutableStateOf(restoredExportNotice.notice != null)
    }
    DarkMineExportRestoreEffect(readableExportGateway, restoredExportNotice) { savedExportRunning = it }
    val exportController =
        rememberDarkMineExportController(
            readableExportGateway = readableExportGateway,
            ledgerGenerationKey = ledgerGenerationKey,
            onReadableExportRunningChange = onReadableExportRunningChange,
            onSavedExportRunningChange = { savedExportRunning = it },
            onExportRunningStart = { exportInterruptedNoticeVisible = false },
        )
    val scope = rememberCoroutineScope()
    var savedBackupExportRunning by rememberSaveable(backupRestoreGateway, ledgerGenerationKey) { mutableStateOf(false) }
    var savedRestorePreflightRunning by rememberSaveable(backupRestoreGateway, ledgerGenerationKey) { mutableStateOf(false) }
    val restoredBackupExportWasRunning = remember(backupRestoreGateway, ledgerGenerationKey) { savedBackupExportRunning }
    val restoredRestorePreflightWasRunning = remember(backupRestoreGateway, ledgerGenerationKey) { savedRestorePreflightRunning }
    val backupRestoreController =
        rememberDarkMineBackupRestoreController(
            backupRestoreGateway = backupRestoreGateway,
            ledgerGenerationKey = ledgerGenerationKey,
            restoreConfirmHost = restoreConfirmHost,
            restoreGuard = { controller.restoreEntryBlockMessage() },
            onRestoreCommitted = onRestoreCommitted,
            onRestoreTerminal = onRestoreTerminal,
            onBackupExportRunningChange = { savedBackupExportRunning = it },
            onRestorePreflightRunningChange = { savedRestorePreflightRunning = it },
            restoredBackupExportWasRunning = restoredBackupExportWasRunning,
            restoredRestorePreflightWasRunning = restoredRestorePreflightWasRunning,
        )
    var savedTemplateDownloadRunning by rememberSaveable(gateway, ledgerGenerationKey) { mutableStateOf(false) }
    val restoredTemplateDownloadWasRunning = remember(gateway, ledgerGenerationKey) { savedTemplateDownloadRunning }
    DarkMineTemplateDownloadEffects(
        gateway = gateway,
        ledgerGenerationKey = ledgerGenerationKey,
        controller = controller,
        restoredTemplateDownloadWasRunning = restoredTemplateDownloadWasRunning,
    ) { savedTemplateDownloadRunning = it }
    val latestCatalogChanged = rememberUpdatedState(onCatalogChanged)
    val latestDataChanged = rememberUpdatedState(onDataChanged)
    val categoryManagementController =
        rememberDarkMineCategoryManagementController(
            catalogGateway = catalogGateway,
            ledgerGenerationKey = ledgerGenerationKey,
            onCatalogChanged = { latestCatalogChanged.value() },
        )
    val importSessionUndoStore =
        rememberSaveable(ledgerGenerationKey, pendingOperationsHost, saver = darkImportSessionUndoOperationStoreSaver(pendingOperationsHost)) {
            DarkImportSessionUndoOperationStore(host = pendingOperationsHost)
        }
    var tagMerchantBusy by remember(ledgerGenerationKey) { mutableStateOf(false) }
    val importSessionController =
        rememberDarkMineImportSessionController(
            gateway = gateway,
            ledgerGenerationKey = ledgerGenerationKey,
            pendingOperationsHost = pendingOperationsHost,
            undoStore = importSessionUndoStore,
            onUndoSucceeded = { latestDataChanged.value() },
        )
    val importSessionBusy =
        importSessionController.isBusy || importSessionController.undoing || importSessionController.rechecking || importSessionController.undoPhase == DarkImportSessionUndoPhase.SUBMITTING
    val importSessionUnknown =
        importSessionController.unknownUndoRequest != null || importSessionController.undoPhase == DarkImportSessionUndoPhase.UNKNOWN || (importSessionUndoStore.snapshot != null && !importSessionBusy)
    val effectiveRouteReplacementBusy = routeReplacementBusy || shellBusyState.routeReplacementBusy
    val effectiveRouteReplacementUnresolved =
        routeReplacementUnresolved || shellBusyState.routeReplacementUnresolved
    val shellRestoreBlockKind = darkShellRestoreBlockKind(shellBusyState)
    SideEffect {
        controller.updateShellRestoreGuard(shellRestoreBlockKind)
        controller.updateSessionUndoGuard(busy = importSessionBusy, unknown = importSessionUnknown)
        controller.updateTagMerchantBusy(tagMerchantBusy)
        controller.updateBackupRestoreGuard(backupRestoreController.isBusy, backupRestoreController.confirmRunning, backupRestoreController.isTerminal)
        controller.updateRouteReplacementGuard(effectiveRouteReplacementBusy, effectiveRouteReplacementUnresolved)
    }
    val draftPersistJobs = remember { mutableMapOf<ImportCandidateId, Job>() }
    val draftScheduler = remember(scope, draftPersistJobs) { DarkMineDraftPersistScheduler(scope, draftPersistJobs) }
    DarkMineStateReportEffects(
        controller = controller,
        gateway = gateway,
        readGateway = readGateway,
        ledgerGenerationKey = ledgerGenerationKey,
        initialHoistedUnknownState = initialHoistedUnknownState,
        shareDeliveryId = shareDeliveryId,
        backupRestoreController = backupRestoreController,
        categoryManagementController = categoryManagementController,
        tagMerchantBusy = tagMerchantBusy,
        importSessionBusy = importSessionBusy,
        importSessionUnknown = importSessionUnknown,
        onImportActivityChange = onImportActivityChange,
        onUnknownStateChange = onUnknownStateChange,
        onReady = onReady,
    )
    DarkMineGatewaySubscriptionEffects(gateway = gateway, scope = scope, controller = controller) {
        savedTemplateDownloadRunning = false
    }
    var hubPageKey by rememberSaveable(gateway, readGateway, ledgerGenerationKey) {
        mutableStateOf(DarkMineHubPage.HUB.name)
    }
    LaunchedEffect(controller.step) {
        if (controller.step != DarkMineStep.ENTRY) hubPageKey = DarkMineHubPage.HUB.name
    }
    val handleBack =
        darkMineSystemBackHandler(
            controller = controller,
            scope = scope,
            exportController = exportController,
            backupRestoreController = backupRestoreController,
            categoryManagementController = categoryManagementController,
            importSessionController = importSessionController,
            isTagMerchantBusy = { tagMerchantBusy },
            importSessionBusy = importSessionBusy,
            importSessionUnknown = importSessionUnknown,
            onShareDeliverySettled = onShareDeliverySettled,
            onUnknownStateChange = onUnknownStateChange,
            onBack = onBack,
            onHubPageBack = {
                if (hubPageKey != DarkMineHubPage.HUB.name) {
                    hubPageKey = DarkMineHubPage.HUB.name
                    true
                } else {
                    false
                }
            },
        )
    backHandler(backHandlerEnabled) { handleBack() }
    DarkMinePendingImportEffect(controller, importSessionBusy, importSessionUnknown, tagMerchantBusy, backupRestoreController.isBusy, backupRestoreController.confirmRunning, effectiveRouteReplacementBusy, effectiveRouteReplacementUnresolved, shellBusyState)

    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val hubPage = DarkMineHubPage.fromKey(hubPageKey)
    val hubEntryTopBarVisible = controller.step == DarkMineStep.ENTRY
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            if (hubEntryTopBarVisible) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars),
                ) {
                    DarkMineHubTopBar(
                        title = hubPage.title,
                        onBack = handleBack,
                    )
                }
            }
        },
        body = {
            val stepContentModifier =
                when {
                    !hubEntryTopBarVisible ->
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    hubPage == DarkMineHubPage.HUB ->
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    else ->
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(top = statusBarTop + MINE_HUB_TOP_BAR_HEIGHT)
                }
            DarkMineStepContent(
                modifier = stepContentModifier,
                controller = controller,
                scope = scope,
                handleBack = handleBack,
                hubPage = hubPage,
                onHubPageChange = { page -> hubPageKey = page.name },
                onOpenRecycleBin = onOpenRecycleBin,
                shareDeliveryId = shareDeliveryId,
                onShareDeliverySettled = onShareDeliverySettled,
                onUnknownStateChange = onUnknownStateChange,
                onOpenLedgerMonth = onOpenLedgerMonth,
                exportAvailable = readableExportGateway?.available == true,
                exportController = exportController,
                restoredExportWasRunning = restoredExportWasRunning,
                exportInterruptedNoticeVisible = exportInterruptedNoticeVisible,
                backupRestoreController = backupRestoreController,
                categoryManagementController = categoryManagementController,
                importSessionController = importSessionController,
                gateway = gateway,
                tagMerchantGateway = tagMerchantGateway,
                recurringBillGateway = recurringBillGateway,
                isTagMerchantBusy = { tagMerchantBusy },
                importSessionBusy = importSessionBusy,
                importSessionUnknown = importSessionUnknown,
                onSavedTemplateDownloadRunningChange = { savedTemplateDownloadRunning = it },
                onTagMerchantBusyChange = { tagMerchantBusy = it },
                scheduleDraftPersist = { candidateId -> draftScheduler.schedule(controller, candidateId) },
                latestCatalogChanged = { latestCatalogChanged.value() },
            )
        },
    )
}
