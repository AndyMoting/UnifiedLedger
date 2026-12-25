package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.SelfEntryPrefill
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.ImportBatchUnknownPhase
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportIntakePipelineOutcome
import com.unifiedledger.ui.ImportIntakeSessionSummary
import com.unifiedledger.ui.ImportTemplateDownloadResult
import com.unifiedledger.ui.PickedImportFile
import com.unifiedledger.ui.importCandidateMissingAccountSlots
import com.unifiedledger.ui.importExpenseAndIncomeFilterIncludes
import com.unifiedledger.ui.importIntakeRecordLines
import com.unifiedledger.ui.importIntakeSessionLines
import com.unifiedledger.ui.importReviewRowSelectedByDefault
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.YearMonth

// Round 4 「我的」 screen: import entry + pending-confirmation candidates. All ledger work stays
// behind [DarkImportGateway]; this file only holds presentation state and renders the dark cards.
// Import never auto-confirms: a candidate is only booked after the explicit 「确认入账」 tap, and an
// UnknownCommit keeps its exact ImportCandidateConfirmRequest for the inline 「核对状态」 replay.

internal fun dispatchDarkMineSystemBack(
    controller: DarkMineController,
    exportController: DarkReadableExportController,
    onBack: () -> Unit,
) = dispatchDarkMineSystemBack(controller, exportController, null, onBack)

internal fun dispatchDarkMineSystemBack(
    controller: DarkMineController,
    exportController: DarkReadableExportController,
    backupRestoreController: DarkBackupRestoreController?,
    onBack: () -> Unit,
    categoryManagementController: DarkCategoryManagementController? = null,
    importSessionController: DarkImportSessionController? = null,
    tagMerchantBusy: Boolean = false,
) {
    if (backupRestoreController?.isTerminal == true) return
    if (exportController.running) return
    if (backupRestoreController?.isBusy == true) return
    if (categoryManagementController?.isBusy == true) return
    if (importSessionController?.isNavigationLocked == true) return
    if (tagMerchantBusy) return
    if (controller.templateDownloadRunning) return
    when {
        controller.step == DarkMineStep.READABLE_EXPORT -> {
            if (!exportController.goBack()) controller.closeReadableExport()
        }
        controller.step == DarkMineStep.BACKUP_RESTORE -> {
            if (backupRestoreController?.goBack() != true) {
                controller.closeBackupRestore(backupRestoreController)
            }
        }
        controller.step == DarkMineStep.CATEGORY_MANAGEMENT -> {
            if (categoryManagementController?.goBack() != true) controller.closeCategoryManagement()
        }
        controller.step == DarkMineStep.TAG_MERCHANT_MANAGER -> controller.closeTagMerchantManager()
        controller.step == DarkMineStep.IMPORT_SESSION_MANAGEMENT -> controller.closeImportSessionManagement()
        !controller.goBackStep() -> {
            if (controller.leaveBlockMessage() != null) {
                controller.reportLeaveBlocked()
            } else {
                onBack()
            }
        }
    }
}

/**
 * B2-A01: the single guarded leave operation shared by system Back and every 「查看账本」 exit
 * of the Mine import surface. It only invokes [navigate] after the prepared leave has flushed
 * every dirty draft/selection and re-validated after suspension ([DarkMineController.flushPreparedLeave]),
 * or immediately when nothing is pending. A blocked, failed or concurrently invalidated leave
 * never reaches [navigate] and never releases the pending share delivery.
 *
 * Returns the launched job for the asynchronous flush path (null when leaving synchronously) so
 * the caller/test can observe completion without polling.
 */
internal fun launchGuardedMineLeave(
    controller: DarkMineController,
    scope: CoroutineScope,
    onShareDeliverySettled: (String?) -> Unit = {},
    onUnknownStateChange: (DarkMineUnknownState) -> Unit = {},
    backupRestoreBusy: Boolean = false,
    categoryManagementBusy: Boolean = false,
    templateDownloadRunning: Boolean = false,
    restoreTerminalActive: Boolean = false,
    navigate: () -> Unit,
    importSessionBusy: Boolean = false,
    importSessionUnknown: Boolean = false,
    tagMerchantBusy: Boolean = false,
): Job? {
    if (backupRestoreBusy || categoryManagementBusy || templateDownloadRunning || restoreTerminalActive || importSessionBusy || importSessionUnknown || tagMerchantBusy) return null

    fun completeLeave() {
        val deliveryId = controller.pendingShareIdForUi
        controller.releasePendingShareDelivery()
        if (deliveryId != null) onShareDeliverySettled(deliveryId)
        controller.finishLeave()
        onUnknownStateChange(controller.currentUnknownState())
        navigate()
    }
    val blockedMessage = controller.leaveBlockMessage()
    if (blockedMessage != null) {
        controller.reportLeaveBlocked()
        return null
    }
    if (!controller.beginLeave()) {
        controller.reportLeaveBlocked()
        return null
    }
    if (!controller.hasUnsavedDraftChanges) {
        completeLeave()
        return null
    }
    return scope.launch {
        if (controller.flushPreparedLeave()) completeLeave()
    }
}

internal const val DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE = "暂存修改保存失败，请稍后重试"
internal const val DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE = "保存勾选状态失败，请稍后重试"
internal const val DARK_IMPORT_LEAVE_UNKNOWN_BLOCKED_MESSAGE = "有提交结果未确认的明细，请先核对状态后再离开"
internal const val DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE = "正在处理入账请求，请稍候再离开"
internal const val DARK_IMPORT_LEAVE_CANCELLED_MESSAGE = "已取消离开，请稍后重试"
internal const val DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE = "明细或暂存修改已变化，请重新确认入账"
internal const val DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE = "还有未保存的暂存修改，请先保存或处理后再备份恢复"
internal const val DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE = "有提交结果未确认的明细，请先核对状态后再备份恢复"
internal const val DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE = "正在提交入账请求，请稍候再打开备份恢复"

internal const val DARK_MINE_APPEARANCE_CARD_KEY = "dark-appearance-card"
internal const val DARK_MINE_READABLE_EXPORT_CARD_KEY = "dark-readable-export-card"
internal const val DARK_MINE_BACKUP_RESTORE_CARD_KEY = "dark-backup-restore-card"
internal const val DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY = "dark-category-management-card"
internal const val DARK_MINE_TAG_MERCHANT_CARD_KEY = "dark-tag-merchant-card"
internal const val DARK_MINE_CATALOG_BOOTSTRAP_CARD_KEY = "dark-catalog-bootstrap"
internal const val DARK_MINE_IMPORT_SESSION_CARD_KEY = "dark-import-session-card"

/** The settings cards of the Mine entry screen, top to bottom. */
internal val DARK_MINE_SETTINGS_CARD_ORDER: List<String> =
    listOf(
        DARK_MINE_APPEARANCE_CARD_KEY,
        DARK_MINE_READABLE_EXPORT_CARD_KEY,
        DARK_MINE_BACKUP_RESTORE_CARD_KEY,
        DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY,
        DARK_MINE_TAG_MERCHANT_CARD_KEY,
        DARK_MINE_CATALOG_BOOTSTRAP_CARD_KEY,
    )

internal data class DarkImportActivityState(
    val inProgress: Boolean = false,
    val hasUnsavedDrafts: Boolean = false,
    val hasUnknownRequests: Boolean = false,
    val backupExportRunning: Boolean = false,
    val restorePreflightRunning: Boolean = false,
    val restoreConfirmRunning: Boolean = false,
    val categoryManagementBusy: Boolean = false,
    val templateDownloadRunning: Boolean = false,
    val importSessionBusy: Boolean = false,
    val importSessionUnknownPending: Boolean = false,
    val tagMerchantBusy: Boolean = false,
)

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
    onDataChanged: () -> Unit = {},
    routeReplacementBusy: Boolean = false,
    routeReplacementUnresolved: Boolean = false,
    pendingOperationsHost: DarkPendingOperationsHost? = null,
    shellBusyState: DarkShellBusyState = DarkShellBusyState(),
) {
    val colors = DarkLedgerTheme.colors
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
    LaunchedEffect(readableExportGateway, restoredExportNotice) {
        savedExportRunning = restoredExportNotice.savedExportRunningAfter
    }
    val latestExportRunningChange = rememberUpdatedState(onReadableExportRunningChange)
    val exportController =
        remember(readableExportGateway, ledgerGenerationKey) {
            DarkReadableExportController(readableExportGateway) { running ->
                savedExportRunning = running
                if (running) exportInterruptedNoticeVisible = false
                latestExportRunningChange.value(running)
            }
        }
    val scope = rememberCoroutineScope()
    var savedBackupExportRunning by rememberSaveable(backupRestoreGateway, ledgerGenerationKey) { mutableStateOf(false) }
    var savedRestorePreflightRunning by rememberSaveable(backupRestoreGateway, ledgerGenerationKey) { mutableStateOf(false) }
    val restoredBackupExportWasRunning = remember(backupRestoreGateway, ledgerGenerationKey) { savedBackupExportRunning }
    val restoredRestorePreflightWasRunning = remember(backupRestoreGateway, ledgerGenerationKey) { savedRestorePreflightRunning }
    val latestRestoreCommitted = rememberUpdatedState(onRestoreCommitted)
    val latestRestoreTerminal = rememberUpdatedState(onRestoreTerminal)
    val backupRestoreController =
        remember(backupRestoreGateway, ledgerGenerationKey, restoreConfirmHost) {
            DarkBackupRestoreController(
                gateway = backupRestoreGateway,
                onRestoreCommitted = { latestRestoreCommitted.value() },
                onRestoreTerminal = { state -> latestRestoreTerminal.value(state) },
                host = restoreConfirmHost,
                restoreGuard = { controller.restoreEntryBlockMessage() },
                onOperationRunningChange = { exportRunning, preflightRunning ->
                    savedBackupExportRunning = exportRunning
                    savedRestorePreflightRunning = preflightRunning
                },
            )
        }
    LaunchedEffect(restoreConfirmHost, restoreConfirmHost?.confirmRunning, restoreConfirmHost?.confirmOutcome) {
        backupRestoreController.syncWithHost()
    }
    LaunchedEffect(backupRestoreGateway, ledgerGenerationKey) {
        darkBackupExportInterruptedNotice(restoredBackupExportWasRunning, backupRestoreController.exportRunning)?.let {
            backupRestoreController.noteInterruptedOperation(it)
        }
        darkRestorePreflightInterruptedNotice(restoredRestorePreflightWasRunning, backupRestoreController.preflightRunning)?.let {
            backupRestoreController.noteInterruptedOperation(it)
        }
        savedBackupExportRunning = backupRestoreController.exportRunning
        savedRestorePreflightRunning = backupRestoreController.preflightRunning
    }
    var savedTemplateDownloadRunning by rememberSaveable(gateway, ledgerGenerationKey) { mutableStateOf(false) }
    val restoredTemplateDownloadWasRunning = remember(gateway, ledgerGenerationKey) { savedTemplateDownloadRunning }
    LaunchedEffect(gateway, ledgerGenerationKey) {
        if (darkTemplateDownloadInterruptedNotice(restoredTemplateDownloadWasRunning, controller.templateDownloadRunning) != null) {
            controller.noteTemplateDownloadInterrupted()
        }
        savedTemplateDownloadRunning = controller.templateDownloadRunning
    }
    LaunchedEffect(controller.templateDownloadRunning) {
        savedTemplateDownloadRunning = controller.templateDownloadRunning
    }
    val latestCatalogChanged = rememberUpdatedState(onCatalogChanged)
    val latestDataChanged = rememberUpdatedState(onDataChanged)
    val categoryManagementController =
        remember(catalogGateway, ledgerGenerationKey) {
            DarkCategoryManagementController(
                gateway = catalogGateway,
                onCatalogChanged = { latestCatalogChanged.value() },
            )
        }
    val importSessionUndoStore =
        rememberSaveable(ledgerGenerationKey, pendingOperationsHost, saver = darkImportSessionUndoOperationStoreSaver(pendingOperationsHost)) {
            DarkImportSessionUndoOperationStore(host = pendingOperationsHost)
        }
    var tagMerchantBusy by remember(ledgerGenerationKey) { mutableStateOf(false) }
    val importSessionController =
        remember(gateway, ledgerGenerationKey, pendingOperationsHost) {
            DarkImportSessionController(
                gateway = gateway,
                onUndoSucceeded = { latestDataChanged.value() },
                operationStore = importSessionUndoStore,
            )
        }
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

    fun scheduleDraftPersist(candidateId: ImportCandidateId) {
        if (controller.batchRunning) return
        draftPersistJobs.remove(candidateId)?.cancel()
        draftPersistJobs[candidateId] =
            scope.launch {
                delay(300)
                controller.persistDecisionDraft(candidateId)
            }
    }

    var mineRestoreCompleted by remember(gateway, readGateway, ledgerGenerationKey) { mutableStateOf(false) }
    var shareDeliveryHandled by remember(gateway, readGateway, ledgerGenerationKey) { mutableStateOf(shareDeliveryId == null) }
    var mineReadyReported by remember(gateway, readGateway, ledgerGenerationKey) { mutableStateOf(false) }
    LaunchedEffect(gateway, readGateway, ledgerGenerationKey) {
        controller.applyHoistedUnknownState(initialHoistedUnknownState)
        try {
            controller.startOrRestore()
        } finally {
            controller.applyHoistedUnknownState(initialHoistedUnknownState)
            mineRestoreCompleted = true
        }
    }
    LaunchedEffect(shareDeliveryId, controller) {
        if (shareDeliveryId != null) controller.acceptShareDelivery(shareDeliveryId)
        shareDeliveryHandled = true
    }
    val importActivity =
        DarkImportActivityState(
            inProgress = controller.isImportWorkBusy,
            hasUnsavedDrafts = controller.hasUnsavedDraftChanges,
            hasUnknownRequests = controller.hasUnknownCommitState,
            backupExportRunning = backupRestoreController.exportRunning,
            restorePreflightRunning = backupRestoreController.preflightRunning,
            restoreConfirmRunning = backupRestoreController.confirmRunning,
            categoryManagementBusy = categoryManagementController.isBusy,
            templateDownloadRunning = controller.templateDownloadRunning,
            importSessionBusy = importSessionBusy,
            importSessionUnknownPending = importSessionUnknown,
            tagMerchantBusy = tagMerchantBusy,
        )
    val unknownState =
        DarkMineUnknownState(
            unknownRequests = controller.unknownRequests,
            unknownRouteRequests = controller.unknownRouteRequests,
            batchUnknownItem = controller.batchUnknownItem,
            batchConfirmedAt = controller.batchConfirmedAt,
        )
    val readyForShell = mineRestoreCompleted && (shareDeliveryId == null || shareDeliveryHandled)
    SideEffect {
        onImportActivityChange(importActivity)
        onUnknownStateChange(unknownState)
        if (readyForShell && !mineReadyReported) {
            mineReadyReported = true
            onReady()
        }
    }
    DisposableEffect(gateway, scope) {
        val unbind =
            gateway?.subscribePickResults { result ->
                scope.launch { controller.handlePickResult(result) }
            } ?: {}
        onDispose { unbind() }
    }
    DisposableEffect(gateway) {
        val unbind =
            gateway?.subscribeTemplateResults { result ->
                controller.handleTemplateDownloadResult(result)
                savedTemplateDownloadRunning = false
            } ?: {}
        onDispose { unbind() }
    }
    val leaveMine: () -> Unit = {
        launchGuardedMineLeave(
            controller = controller,
            scope = scope,
            onShareDeliverySettled = onShareDeliverySettled,
            onUnknownStateChange = onUnknownStateChange,
            backupRestoreBusy = backupRestoreController.isBusy,
            categoryManagementBusy = categoryManagementController.isBusy,
            templateDownloadRunning = controller.templateDownloadRunning,
            restoreTerminalActive = backupRestoreController.isTerminal,
            importSessionBusy = importSessionBusy,
            importSessionUnknown = importSessionUnknown,
            tagMerchantBusy = tagMerchantBusy,
            navigate = onBack,
        )
    }
    val handleBack: () -> Unit = {
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = exportController,
            backupRestoreController = backupRestoreController,
            categoryManagementController = categoryManagementController,
            importSessionController = importSessionController,
            tagMerchantBusy = tagMerchantBusy,
            onBack = leaveMine,
        )
    }
    backHandler(backHandlerEnabled) { handleBack() }
    DarkMinePendingImportEffect(controller, importSessionBusy, importSessionUnknown, tagMerchantBusy, backupRestoreController.isBusy, backupRestoreController.confirmRunning, effectiveRouteReplacementBusy, effectiveRouteReplacementUnresolved, shellBusyState)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (controller.step == DarkMineStep.ENTRY) {
            DarkMineTopBar(onBack = handleBack)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (controller.step) {
                DarkMineStep.ENTRY ->
                    DarkMineContent(
                        controller = controller,
                        exportAvailable = readableExportGateway?.available == true,
                        onLaunchPick = { format ->
                            val pendingShareId = controller.pendingShareIdForUi ?: shareDeliveryId
                            if (controller.hasPendingShareDelivery) {
                                if (controller.beginShareImportConsumption()) {
                                    scope.launch {
                                        controller.consumeShareImport(format)
                                        if (pendingShareId != null) onShareDeliverySettled(pendingShareId)
                                    }
                                }
                            } else if (shareDeliveryId != null) {
                                controller.acceptShareDelivery(shareDeliveryId)
                                if (controller.beginShareImportConsumption()) {
                                    scope.launch {
                                        controller.consumeShareImport(format)
                                        onShareDeliverySettled(shareDeliveryId)
                                    }
                                }
                            } else {
                                controller.beginPick(format)
                            }
                        },
                        onRefresh = { scope.launch { controller.loadPending() } },
                        onLoadMore = { scope.launch { controller.loadMore() } },
                        onConfirm = { item -> scope.launch { controller.confirmCandidate(item) } },
                        onRecheck = { item -> scope.launch { controller.recheckUnknown(item) } },
                        onIgnore = { item -> scope.launch { controller.ignoreCandidate(item) } },
                        onConfirmAll = { scope.launch { controller.confirmAllReadyPending() } },
                        onRecheckAllUnknown = { scope.launch { controller.recheckAllUnknown() } },
                        onBootstrapCatalog = { scope.launch { controller.bootstrapCatalog() } },
                        onOpenReadableExport = controller::openReadableExport,
                        backupAvailable = backupRestoreController.backupAvailable,
                        restoreAvailable = backupRestoreController.restoreAvailable,
                        onOpenBackupRestore = { controller.openBackupRestore() },
                        categoryManagementAvailable = categoryManagementController.available,
                        onOpenCategoryManagement = controller::openCategoryManagement,
                        sessionManagementAvailable = gateway?.sessionManagementAvailable == true,
                        onOpenImportSessionManagement = controller::openImportSessionManagement,
                        tagMerchantManagementAvailable =
                            tagMerchantGateway?.catalogAvailable == true ||
                                tagMerchantGateway?.counterpartyAvailable == true,
                        onOpenTagMerchantManager = controller::openTagMerchantManager,
                        onLaunchTemplateDownload = {
                            controller.launchTemplateDownload()
                            savedTemplateDownloadRunning = controller.templateDownloadRunning
                        },
                        onSelectCategory = { candidateId, categoryId ->
                            controller.selectCategory(candidateId, categoryId)
                            scheduleDraftPersist(candidateId)
                        },
                        onSelectAccount = { candidateId, slot, accountId ->
                            controller.selectAccount(candidateId, slot, accountId)
                            scheduleDraftPersist(candidateId)
                        },
                        onSelectOriginalTransaction = { candidateId, text ->
                            controller.selectOriginalTransaction(candidateId, text)
                            scheduleDraftPersist(candidateId)
                        },
                        onUpdateAssetLegAmount = { candidateId, text ->
                            controller.updateAssetLegAmount(candidateId, text)
                            scheduleDraftPersist(candidateId)
                        },
                        onUpdateCreditLegAmount = { candidateId, text ->
                            controller.updateCreditLegAmount(candidateId, text)
                            scheduleDraftPersist(candidateId)
                        },
                        onRetryRefundOriginalOptions = { scope.launch { controller.retryRefundOriginalOptions() } },
                    )

                DarkMineStep.ACCOUNT_LINK ->
                    DarkImportAccountLinkPanel(
                        controller = controller,
                        onBack = handleBack,
                        onSelectAccount = { key, id -> scope.launch { controller.selectAccountLink(key, id) } },
                        onCreateAndLink = { key, name, kind -> scope.launch { controller.createAndLinkAccount(key, name, kind) } },
                        onSelectUnlinkedDefaultAccount = controller::selectUnlinkedDefaultAccount,
                        onCreateUnlinkedAccount = { name, kind -> scope.launch { controller.createUnlinkedDefaultAccount(name, kind) } },
                        onClearCreateError = controller::clearInlineCreateError,
                        onRetry = { scope.launch { controller.retryAccountLinks() } },
                        onNext = { scope.launch { controller.proceedToPreview() } },
                    )

                DarkMineStep.PREVIEW ->
                    DarkImportPreviewPanel(
                        controller = controller,
                        onBack = handleBack,
                        onToggleSelected = { candidateId ->
                            controller.togglePreviewSelection(candidateId)
                            scope.launch { controller.persistSelectionOverride(candidateId) }
                        },
                        onSelectAll = { selectAll ->
                            val change = controller.selectAllPreview(selectAll)
                            if (change.candidateIds.isNotEmpty()) {
                                scope.launch {
                                    controller.persistSelectionOverrides(
                                        change.candidateIds,
                                        change.selected,
                                        change.editVersions,
                                    )
                                }
                            }
                        },
                        onToggleFilterUnbooked = controller::toggleFilterUnbooked,
                        onToggleFilterUnlinked = controller::toggleFilterUnlinkedAccounts,
                        onToggleFilterOnlyExpenseAndIncome = controller::toggleFilterOnlyExpenseAndIncome,
                        onToggleFilterUnselected = controller::toggleFilterUnselected,
                        onSelectCategory = { candidateId, categoryId ->
                            controller.selectPreviewCategory(candidateId, categoryId)
                            scheduleDraftPersist(candidateId)
                        },
                        onSelectAccount = { candidateId, slot, accountId ->
                            controller.selectPreviewAccount(candidateId, slot, accountId)
                            scheduleDraftPersist(candidateId)
                        },
                        onSelectOriginalTransaction = { candidateId, text ->
                            controller.selectPreviewOriginalTransaction(candidateId, text)
                            scheduleDraftPersist(candidateId)
                        },
                        onUpdateAssetLegAmount = { candidateId, text ->
                            controller.updatePreviewAssetLegAmount(candidateId, text)
                            scheduleDraftPersist(candidateId)
                        },
                        onUpdateCreditLegAmount = { candidateId, text ->
                            controller.updatePreviewCreditLegAmount(candidateId, text)
                            scheduleDraftPersist(candidateId)
                        },
                        onBatchAssignAccount = { accountId ->
                            val appliedIds = controller.batchSelectPreviewAccount(accountId)
                            if (appliedIds.isNotEmpty()) {
                                scope.launch { controller.persistDecisionDrafts(appliedIds) }
                            }
                        },
                        onConfirmBatch = { scope.launch { controller.confirmBatch() } },
                        onRecheckUnknown = { scope.launch { controller.recheckUnknownBatchItem() } },
                        onContinueRemaining = { scope.launch { controller.continueRemainingBatch() } },
                        onOpenLedgerMonth = { month ->
                            launchGuardedMineLeave(
                                controller = controller,
                                scope = scope,
                                onShareDeliverySettled = onShareDeliverySettled,
                                onUnknownStateChange = onUnknownStateChange,
                                backupRestoreBusy = backupRestoreController.isBusy,
                                categoryManagementBusy = categoryManagementController.isBusy,
                                templateDownloadRunning = controller.templateDownloadRunning,
                                restoreTerminalActive = backupRestoreController.isTerminal,
                                importSessionBusy = importSessionBusy,
                                importSessionUnknown = importSessionUnknown,
                                tagMerchantBusy = tagMerchantBusy,
                                navigate = { onOpenLedgerMonth(month) },
                            )
                        },
                        onRetryRefundOriginalOptions = { scope.launch { controller.retryRefundOriginalOptions() } },
                    )

                DarkMineStep.BACKUP_RESTORE ->
                    DarkBackupRestorePanel(
                        controller = backupRestoreController,
                        onBack = handleBack,
                    )

                DarkMineStep.CATEGORY_MANAGEMENT ->
                    DarkCategoryManagementPanel(
                        controller = categoryManagementController,
                        onBack = handleBack,
                    )

                DarkMineStep.TAG_MERCHANT_MANAGER ->
                    DarkTagMerchantManagerPanel(
                        gateway = tagMerchantGateway,
                        onDismiss = handleBack,
                        onCatalogChanged = { latestCatalogChanged.value() },
                        onBusyChanged = { busy -> tagMerchantBusy = busy },
                    )

                DarkMineStep.IMPORT_SESSION_MANAGEMENT ->
                    DarkImportSessionPanel(
                        controller = importSessionController,
                        onBack = handleBack,
                    )

                DarkMineStep.READABLE_EXPORT ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        DarkReadableExportPanel(
                            controller = exportController,
                            onBack = handleBack,
                        )
                        val notice = darkExportInterruptedNotice(restoredExportWasRunning, exportController.running)
                        if (exportInterruptedNoticeVisible && notice != null) {
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(16.dp),
                            ) {
                                DarkMineNotice(
                                    text = notice,
                                    modifier =
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surface2)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun DarkMinePendingImportEffect(
    controller: DarkMineController,
    importSessionBusy: Boolean,
    importSessionUnknown: Boolean,
    tagMerchantBusy: Boolean,
    backupRestoreBusy: Boolean,
    backupRestoreConfirming: Boolean,
    routeReplacementBusy: Boolean,
    routeReplacementUnresolved: Boolean,
    shellBusyState: DarkShellBusyState,
) {
    LaunchedEffect(
        controller.step,
        controller.pendingCompletedImport,
        controller.intakeRunning,
        importSessionBusy,
        importSessionUnknown,
        tagMerchantBusy,
        backupRestoreBusy,
        backupRestoreConfirming,
        routeReplacementBusy,
        routeReplacementUnresolved,
        shellBusyState.blocksRestore,
    ) {
        if (controller.canApplyPendingCompletedImport()) {
            controller.consumePendingCompletedImportIfReady()
        }
    }
}

@Composable
private fun DarkMineTopBar(onBack: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = DARK_MINE_LABEL,
            color = colors.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkMineContent(
    controller: DarkMineController,
    exportAvailable: Boolean,
    onLaunchPick: (ImportFormatId) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onConfirm: (DarkImportCandidateItem) -> Unit,
    onRecheck: (DarkImportCandidateItem) -> Unit,
    onIgnore: (DarkImportCandidateItem) -> Unit,
    onConfirmAll: () -> Unit,
    onRecheckAllUnknown: () -> Unit = {},
    onBootstrapCatalog: () -> Unit,
    onOpenReadableExport: () -> Unit,
    backupAvailable: Boolean = false,
    restoreAvailable: Boolean = false,
    onOpenBackupRestore: () -> Unit = {},
    categoryManagementAvailable: Boolean = false,
    onOpenCategoryManagement: () -> Unit = {},
    sessionManagementAvailable: Boolean = false,
    onOpenImportSessionManagement: () -> Unit = {},
    tagMerchantManagementAvailable: Boolean = false,
    onOpenTagMerchantManager: () -> Unit = {},
    onLaunchTemplateDownload: () -> Unit = {},
    onSelectCategory: (ImportCandidateId, CategoryId) -> Unit = { candidateId, categoryId -> controller.selectCategory(candidateId, categoryId) },
    onSelectAccount: (ImportCandidateId, DarkImportAccountSlot, AccountId) -> Unit = { candidateId, slot, accountId ->
        controller.selectAccount(candidateId, slot, accountId)
    },
    onSelectOriginalTransaction: (ImportCandidateId, String) -> Unit = { candidateId, text ->
        controller.selectOriginalTransaction(candidateId, text)
    },
    onUpdateAssetLegAmount: (ImportCandidateId, String) -> Unit = { candidateId, text ->
        controller.updateAssetLegAmount(candidateId, text)
    },
    onUpdateCreditLegAmount: (ImportCandidateId, String) -> Unit = { candidateId, text ->
        controller.updateCreditLegAmount(candidateId, text)
    },
    onRetryRefundOriginalOptions: () -> Unit = {},
) {
    val nextCursor = controller.nextAfterCandidateId
    val sameMinuteTransferIds = darkSameMinuteSameAmountTransferCandidateIds(controller.pendingItems.map { it.row })
    LazyColumn(
        modifier = Modifier.fillMaxSize().fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "dark-import-card") {
            DarkImportCard(
                controller = controller,
                onLaunchPick = onLaunchPick,
                onLaunchTemplateDownload = onLaunchTemplateDownload,
            )
        }
        if (sessionManagementAvailable) {
            item(key = DARK_MINE_IMPORT_SESSION_CARD_KEY) {
                DarkImportSessionEntryCard(
                    onOpen = onOpenImportSessionManagement,
                    enabled = controller.importSessionEntryEnabled,
                )
            }
        }
        if (controller.hasUnknownCommitState) {
            item(key = "dark-unknown-recovery") {
                DarkUnknownRecoveryCard(
                    controller = controller,
                    onRecheckAllUnknown = onRecheckAllUnknown,
                )
            }
        }
        item(key = DARK_MINE_APPEARANCE_CARD_KEY) {
            DarkAppearanceSection()
        }
        item(key = DARK_MINE_READABLE_EXPORT_CARD_KEY) {
            DarkReadableExportEntryCard(
                available = exportAvailable,
                onOpen = onOpenReadableExport,
            )
        }
        item(key = DARK_MINE_BACKUP_RESTORE_CARD_KEY) {
            DarkBackupRestoreEntryCard(
                backupAvailable = backupAvailable,
                restoreAvailable = restoreAvailable,
                onOpen = onOpenBackupRestore,
            )
        }
        item(key = DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY) {
            DarkCategoryManagementEntryCard(
                available = categoryManagementAvailable,
                onOpen = onOpenCategoryManagement,
            )
        }
        if (tagMerchantManagementAvailable) {
            item(key = DARK_MINE_TAG_MERCHANT_CARD_KEY) {
                DarkTagMerchantEntryCard(
                    onOpen = onOpenTagMerchantManager,
                    enabled = controller.tagMerchantEntryEnabled,
                )
            }
        }
        item(key = DARK_MINE_CATALOG_BOOTSTRAP_CARD_KEY) {
            DarkCatalogBootstrapCard(controller = controller, onBootstrap = onBootstrapCatalog)
        }
        item(key = "dark-pending-header") {
            DarkPendingHeader(
                count = controller.pendingItems.size,
                readyCount = controller.readyPendingCount,
                loading = controller.pendingLoading,
                busy = controller.confirmBusyIds.isNotEmpty(),
                onConfirmAll = onConfirmAll,
                onRefresh = onRefresh,
            )
        }
        controller.pendingError?.let { error ->
            item(key = "dark-pending-error") {
                DarkMineNotice(text = error, error = true)
            }
        }
        if (controller.pendingLoading && controller.pendingItems.isEmpty()) {
            item(key = "dark-pending-loading") {
                DarkMineNotice(text = "正在读取待确认明细…")
            }
        } else if (!controller.pendingLoading && controller.pendingError == null && controller.pendingItems.isEmpty()) {
            item(key = "dark-pending-empty") {
                DarkMineNotice(text = "暂无待确认明细，先导入一份账单吧。")
            }
        }
        items(controller.pendingItems, key = { it.candidateId.value }) { item ->
            DarkCandidateCard(
                item = item,
                decision = controller.decisionFor(item.candidateId),
                sameMinuteTransferHint = item.candidateId in sameMinuteTransferIds,
                accounts = controller.accounts,
                expenseCategories = controller.expenseCategories,
                incomeCategories = controller.incomeCategories,
                refundOriginalOptions = controller.refundOriginalOptions,
                refundOriginalOptionsError = controller.refundOriginalOptionsError,
                refundOriginalOptionsLoading = controller.refundOriginalOptionsLoading,
                onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
                editable = !controller.batchRunning,
                confirmBusy = item.candidateId in controller.confirmBusyIds,
                ignoreBusy = item.candidateId in controller.ignoreBusyIds,
                recheckBusy = item.candidateId in controller.recheckBusyIds,
                hasUnknown = controller.hasUnknownFor(item.candidateId),
                message = controller.itemMessages[item.candidateId],
                onSelectCategory = { categoryId -> onSelectCategory(item.candidateId, categoryId) },
                onSelectAccount = { slot, accountId -> onSelectAccount(item.candidateId, slot, accountId) },
                onSelectOriginalTransaction = { text -> onSelectOriginalTransaction(item.candidateId, text) },
                onUpdateAssetLegAmount = { text -> onUpdateAssetLegAmount(item.candidateId, text) },
                onUpdateCreditLegAmount = { text -> onUpdateCreditLegAmount(item.candidateId, text) },
                onConfirm = { onConfirm(item) },
                onRecheck = { onRecheck(item) },
                onIgnore = { onIgnore(item) },
            )
        }
        if (nextCursor != null) {
            item(key = "dark-pending-more") {
                DarkSecondaryButton(
                    text = if (controller.pendingLoading) "正在加载更多…" else "加载更多",
                    enabled = !controller.pendingLoading,
                    onClick = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun DarkImportCard(
    onLaunchTemplateDownload: () -> Unit = {},
    controller: DarkMineController,
    onLaunchPick: (ImportFormatId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    var rejectedExpanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "账单导入",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "选择账单格式后挑选文件；导入后先进入待确认，不会自动入账。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (controller.formats.isEmpty()) {
            Text(
                text = darkImportFormatsEmptyHint(controller.formatsLoaded),
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            DarkFormatChipRow(
                formats = controller.formats,
                selectedFormatId = controller.selectedFormatId,
                onSelect = controller::selectFormat,
            )
        }
        val selected = controller.selectedFormatId
        DarkPrimaryButton(
            text = if (controller.importing) "正在读取账单…" else "选择账单文件导入",
            enabled = !controller.importing && selected != null,
            onClick = { selected?.let(onLaunchPick) },
        )
        if (controller.importing) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        }
        if (controller.templateDownloadAvailable) {
            DarkSecondaryButton(
                text = if (controller.templateDownloadRunning) "正在准备导入模板…" else "获取导入模板",
                enabled = !controller.importing && !controller.templateDownloadRunning,
                onClick = onLaunchTemplateDownload,
            )
        }
        controller.templateDownloadMessage?.let { message ->
            Text(
                text = message,
                color = if (controller.templateDownloadIsError) colors.signal else colors.ink2,
                fontSize = 12.sp,
            )
        }
        controller.importMessage?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        controller.intakeSummaryLines.forEach { line ->
            Text(
                text = line,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        if (controller.intakeRejectedLines.isNotEmpty()) {
            DarkImportRejectedDisclosure(
                lines = controller.intakeRejectedLines,
                rejectedCount = controller.intakeRejectedCount,
                expanded = rejectedExpanded,
                onToggle = { rejectedExpanded = !rejectedExpanded },
            )
        }
    }
}

@Composable
private fun DarkUnknownRecoveryCard(
    controller: DarkMineController,
    onRecheckAllUnknown: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val unknownCount =
        if (controller.batchUnknownItem != null) {
            1
        } else {
            (controller.unknownRequests.keys + controller.unknownRouteRequests.keys).toSet().size
        }
    val busy = controller.recheckingUnknown || controller.recheckBusyIds.isNotEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "有 $unknownCount 笔提交结果未确认，请先核对状态后再继续操作。",
            color = colors.signal,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkPrimaryButton(
            text = if (busy) "核对中…" else "核对状态",
            enabled = !busy,
            onClick = onRecheckAllUnknown,
        )
    }
}

@Composable
private fun DarkReadableExportEntryCard(
    available: Boolean,
    onOpen: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "数据导出",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "把账目导出成表格文件，用于浏览与对账；导出不会改动账本。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "导出账目",
            enabled = available,
            onClick = onOpen,
        )
    }
}

@Composable
private fun DarkImportSessionEntryCard(
    onOpen: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "导入批次与撤销",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "查看历史导入批次及整批撤销校验；撤销以追加作废记录完成，不删除原始记录。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "查看导入批次",
            enabled = enabled,
            onClick = onOpen,
        )
    }
}

@Composable
private fun DarkTagMerchantEntryCard(
    onOpen: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "标签、商家与往来对象",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "管理标签、商家目录与借贷往来对象；停用或删除后仍保留历史记录。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "管理标签与往来对象",
            enabled = enabled,
            onClick = onOpen,
        )
    }
}

@Composable
private fun DarkCatalogBootstrapCard(
    controller: DarkMineController,
    onBootstrap: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "常用分类与账户",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "一键补齐日常记账常用的分类和账户，已存在的不会重复添加。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = if (controller.catalogBootstrapBusy) "正在补齐…" else "补齐常用分类与账户",
            enabled = !controller.catalogBootstrapBusy,
            onClick = onBootstrap,
        )
        controller.catalogBootstrapMessage?.let { message ->
            Text(
                text = message,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkFormatChipRow(
    formats: List<DarkImportFormatOption>,
    selectedFormatId: ImportFormatId?,
    onSelect: (ImportFormatId) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            formats.forEach { option ->
                DarkChip(
                    text = option.label,
                    selected = option.formatId == selectedFormatId,
                    enabled = option.available,
                    onClick = { onSelect(option.formatId) },
                )
            }
        }
        emptyList<DarkImportFormatOption>().forEach { option ->
            DarkChip(
                text = option.label,
                selected = option.formatId == selectedFormatId,
                enabled = option.available,
                onClick = { onSelect(option.formatId) },
            )
        }
    }
}

@Composable
private fun DarkPendingHeader(
    count: Int,
    readyCount: Int,
    loading: Boolean,
    busy: Boolean,
    onConfirmAll: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "待确认明细（$count）",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (readyCount > 0) {
            Text(
                text = "一键确认（$readyCount 笔）",
                color = if (loading || busy) colors.faint else colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !loading && !busy, role = Role.Button, onClick = onConfirmAll)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Text(
            text = if (loading) "读取中…" else "刷新",
            color = if (loading) colors.faint else colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !loading, role = Role.Button, onClick = onRefresh)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun DarkCandidateCard(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    sameMinuteTransferHint: Boolean = false,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    refundOriginalOptionsError: String?,
    refundOriginalOptionsLoading: Boolean,
    onRetryRefundOriginalOptions: () -> Unit,
    editable: Boolean = true,
    confirmBusy: Boolean,
    ignoreBusy: Boolean,
    recheckBusy: Boolean,
    hasUnknown: Boolean,
    message: String?,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
    onConfirm: () -> Unit,
    onRecheck: () -> Unit,
    onIgnore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DarkCandidateHeader(item = item)
        DarkCandidateBadges(item = item)
        if (sameMinuteTransferHint) {
            Text(
                text = DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT,
                color = colors.amber,
                fontSize = 11.sp,
            )
        }
        item.statusHint?.let { hint ->
            Text(
                text = hint,
                color = if (item.canConfirm) colors.muted else colors.signal,
                fontSize = 12.sp,
            )
        }
        if (item.canConfirm && item.routeSequence == null && !hasUnknown) {
            DarkCandidateSelectors(
                item = item,
                decision = decision,
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                refundOriginalOptions = refundOriginalOptions,
                refundOriginalOptionsError = refundOriginalOptionsError,
                refundOriginalOptionsLoading = refundOriginalOptionsLoading,
                onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
                editable = editable,
                onSelectCategory = onSelectCategory,
                onSelectAccount = onSelectAccount,
                onSelectOriginalTransaction = onSelectOriginalTransaction,
                onUpdateAssetLegAmount = onUpdateAssetLegAmount,
                onUpdateCreditLegAmount = onUpdateCreditLegAmount,
            )
        }
        if (item.canConfirm && item.routeSequence != null) {
            Text(
                text = "按已存方式 #${item.routeSequence} 确认",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        message?.let { text ->
            Text(
                text = text,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        DarkCandidateActions(
            item = item,
            confirmBusy = confirmBusy,
            ignoreBusy = ignoreBusy,
            recheckBusy = recheckBusy,
            hasUnknown = hasUnknown,
            onConfirm = onConfirm,
            onRecheck = onRecheck,
            onIgnore = onIgnore,
        )
    }
}

@Composable
private fun DarkCandidateHeader(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.summaryText?.takeIf { it.isNotBlank() } ?: "（无商户/商品摘要）",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${item.timeText} · ${item.directionLabel} · ${item.candidateKindLabel}",
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = item.amountText,
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkCandidateBadges(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    val statusColor =
        when (item.status) {
            DarkImportCandidateStatus.CONFIRMABLE -> colors.green
            DarkImportCandidateStatus.SUSPECTED_DUPLICATE -> colors.amber
            DarkImportCandidateStatus.INCOMPLETE -> colors.signal
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBadge(text = item.statusLabel, color = statusColor)
        item.duplicateStatusLabel?.let { label ->
            DarkBadge(text = label, color = colors.amber)
        }
    }
}

@Composable
private fun DarkCandidateSelectors(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    refundOriginalOptionsError: String?,
    refundOriginalOptionsLoading: Boolean,
    onRetryRefundOriginalOptions: () -> Unit,
    editable: Boolean = true,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (item.needsCategory) {
            val categories = if (item.usesIncomeCategory) incomeCategories else expenseCategories
            if (categories.isEmpty()) {
                Text(
                    text = "暂无可选分类",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                DarkOptionChips(
                    title = "分类",
                    options = categories.map { category -> DarkOptionChipEntry(category.categoryId.value, category.label) },
                    selectedKey = decision.categoryId?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectCategory(CategoryId(key)) },
                )
            }
        }
        item.accountSlots.forEach { slot ->
            val slotOptions = accounts.filter { account -> account.kind == slot.accountKind && account.active }
            if (slotOptions.isEmpty()) {
                Text(
                    text = "${slot.label}：暂无可选账户",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                DarkOptionChips(
                    title = slot.label,
                    options = slotOptions.map { account -> DarkOptionChipEntry(account.accountId.value, account.label) },
                    selectedKey = decision.accountIdFor(slot)?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectAccount(slot, AccountId(key)) },
                )
            }
        }
        DarkImportDecisionExtraInputs(
            item = item,
            decision = decision,
            editable = editable,
            refundOriginalOptions = refundOriginalOptions,
            refundOriginalOptionsError = refundOriginalOptionsError,
            refundOriginalOptionsLoading = refundOriginalOptionsLoading,
            onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
            targetMixedPrecision = darkMixedTargetPrecision(accounts, decision),
            onSelectOriginalTransaction = onSelectOriginalTransaction,
            onUpdateAssetLegAmount = onUpdateAssetLegAmount,
            onUpdateCreditLegAmount = onUpdateCreditLegAmount,
        )
    }
}

private data class DarkOptionChipEntry(
    val key: String,
    val label: String,
)

@Composable
private fun DarkOptionChips(
    title: String,
    options: List<DarkOptionChipEntry>,
    selectedKey: String?,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 11.sp,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { option ->
                DarkChip(
                    text = option.label,
                    selected = option.key == selectedKey,
                    enabled = enabled,
                    onClick = { onSelect(option.key) },
                )
            }
        }
    }
}

@Composable
private fun DarkCandidateActions(
    item: DarkImportCandidateItem,
    confirmBusy: Boolean,
    ignoreBusy: Boolean,
    recheckBusy: Boolean,
    hasUnknown: Boolean,
    onConfirm: () -> Unit,
    onRecheck: () -> Unit,
    onIgnore: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasUnknown) {
            DarkPrimaryButton(
                text = if (recheckBusy) "核对中…" else "核对状态",
                enabled = !recheckBusy,
                onClick = onRecheck,
                modifier = Modifier.weight(1f),
            )
        } else if (item.canConfirm) {
            DarkPrimaryButton(
                text = if (confirmBusy) "入账中…" else "确认入账",
                enabled = !confirmBusy,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
            DarkSecondaryButton(
                text = if (ignoreBusy) "忽略中…" else "忽略",
                enabled = !ignoreBusy && !confirmBusy,
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
            )
        } else {
            DarkSecondaryButton(
                text = if (ignoreBusy) "忽略中…" else "忽略",
                enabled = !ignoreBusy,
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun DarkBadge(
    text: String,
    color: Color,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(DarkLedgerTheme.colors.surface2)
                .border(1.dp, color, shape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun DarkChip(
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color =
                when {
                    !enabled -> colors.faint
                    selected -> colors.accentText
                    else -> colors.ink2
                },
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
internal fun DarkPrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(if (enabled) colors.accent else colors.surface3)
                .border(1.dp, if (enabled) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentOn else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun DarkSecondaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentText else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun DarkMineNotice(
    text: String,
    error: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = if (error) colors.signal else colors.muted,
        fontSize = 12.sp,
        modifier = modifier.fillMaxWidth(),
    )
}

internal fun DarkImportConfirmDecision.accountIdFor(slot: DarkImportAccountSlot): AccountId? =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> fundingAccountId
        DarkImportAccountSlot.CREDIT -> creditLiabilityAccountId
        DarkImportAccountSlot.FROM -> fromAccountId
        DarkImportAccountSlot.TO -> toAccountId
        DarkImportAccountSlot.ASSET -> assetAccountId
    }

private fun DarkImportConfirmDecision.withAccountSlot(
    slot: DarkImportAccountSlot,
    accountId: AccountId,
): DarkImportConfirmDecision =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> copy(fundingAccountId = accountId)
        DarkImportAccountSlot.CREDIT -> copy(creditLiabilityAccountId = accountId)
        DarkImportAccountSlot.FROM -> copy(fromAccountId = accountId)
        DarkImportAccountSlot.TO -> copy(toAccountId = accountId)
        DarkImportAccountSlot.ASSET -> copy(assetAccountId = accountId)
    }

// ------------------------------------------------------------------ presentation state controller

internal fun darkSelfEntryPrefillsFromOutcome(
    outcome: ImportFileIntakeOutcome,
): Map<ImportCandidateId, SelfEntryPrefill> {
    val records =
        when (outcome) {
            is ImportFileIntakeOutcome.Accepted -> outcome.records
            is ImportFileIntakeOutcome.NoChangeAll -> outcome.records
            is ImportFileIntakeOutcome.Rejected -> emptyList()
        }
    return records
        .mapNotNull { record ->
            val candidateId = record.candidateId ?: return@mapNotNull null
            val prefill = record.selfEntryPrefill ?: return@mapNotNull null
            candidateId to prefill
        }.toMap()
}

internal fun darkImportIntakeSummaryLines(
    displayName: String,
    result: DarkImportIntakeResult,
): List<String> =
    when (result) {
        is DarkImportIntakeResult.Intaken ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = result.sessionInputRef.orEmpty(),
                    outcome = ImportIntakePipelineOutcome.Intaken(result.outcome),
                ),
            )
        is DarkImportIntakeResult.ExceedsLimit ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = "",
                    outcome = ImportIntakePipelineOutcome.ReadExceedsLimit(result.actualBytes),
                ),
            )
        is DarkImportIntakeResult.ReadFailed ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = "",
                    outcome = ImportIntakePipelineOutcome.ReadFailed(result.reason),
                ),
            )
        is DarkImportIntakeResult.Unavailable -> listOf(result.message)
    }

internal fun darkImportRejectedRecordLines(
    result: DarkImportIntakeResult,
    displayLimit: Int = 50,
): List<String> {
    val rejected = darkImportRejectedRecords(result)
    if (rejected.isEmpty()) return emptyList()
    return importIntakeRecordLines(rejected, displayLimit = displayLimit)
}

internal fun darkImportRejectedRecordCount(result: DarkImportIntakeResult): Int = darkImportRejectedRecords(result).size

private fun darkImportRejectedRecords(result: DarkImportIntakeResult): List<ImportIntakeRecordSummary> {
    val records =
        when (result) {
            is DarkImportIntakeResult.Intaken ->
                when (val outcome = result.outcome) {
                    is ImportFileIntakeOutcome.Accepted -> outcome.records
                    is ImportFileIntakeOutcome.NoChangeAll -> outcome.records
                    is ImportFileIntakeOutcome.Rejected -> emptyList()
                }
            is DarkImportIntakeResult.ExceedsLimit,
            is DarkImportIntakeResult.ReadFailed,
            is DarkImportIntakeResult.Unavailable,
            -> emptyList()
        }
    return records.filter {
        it.disposition == ImportIntakeRecordDisposition.PARSER_REJECTED ||
            it.disposition == ImportIntakeRecordDisposition.INTAKE_REJECTED
    }
}

internal enum class DarkMineStep {
    ENTRY,
    ACCOUNT_LINK,
    PREVIEW,
    READABLE_EXPORT,
    BACKUP_RESTORE,
    CATEGORY_MANAGEMENT,
    TAG_MERCHANT_MANAGER,
    IMPORT_SESSION_MANAGEMENT,
}

/**
 * The lightweight navigation/filter state of the dark 「我的」 surface. It is saved across
 * activity recreation and process death; heavier session content (candidate rows, decision drafts,
 * selection overrides) is restored from the ledger database ports after recomposition.
 */
internal data class DarkDirtyDraftSnapshot(
    val decision: DarkImportConfirmDecision,
    val editVersion: Long,
    val editedCategory: Boolean = false,
    val editedSlots: Set<DarkImportAccountSlot> = emptySet(),
    val editedRefund: Boolean = false,
    val editedAssetLeg: Boolean = false,
    val editedCreditLeg: Boolean = false,
)

/** M-04: the unresolved Unknown state hoisted to the shell so leaving Mine never traps it. */
internal data class DarkMineUnknownState(
    val unknownRequests: Map<ImportCandidateId, ImportCandidateConfirmRequest> = emptyMap(),
    val unknownRouteRequests: Map<ImportCandidateId, ImportRequestId?> = emptyMap(),
    val batchUnknownItem: ImportBatchItem? = null,
    val batchConfirmedAt: String? = null,
)

internal data class DarkSelectionOverrideSnapshot(
    val selected: Boolean,
    val editVersion: Long,
    val dirty: Boolean,
)

internal data class DarkMineSavedState(
    val step: DarkMineStep = DarkMineStep.ENTRY,
    val activeSessionInputRef: String? = null,
    val activeSessionFormatId: String? = null,
    val unlinkedDefaultAccountId: AccountId? = null,
    val filterUnbooked: Boolean = false,
    val filterUnlinkedAccounts: Boolean = false,
    val filterUnselected: Boolean = false,
    val filterOnlyExpenseAndIncome: Boolean = true,
    val selectedFormatId: ImportFormatId? = null,
    val unknownRequests: Map<ImportCandidateId, ImportCandidateConfirmRequest> = emptyMap(),
    val unknownRouteRequests: Map<ImportCandidateId, ImportRequestId?> = emptyMap(),
    val batchUnknownItem: ImportBatchItem? = null,
    val batchConfirmedAt: String? = null,
    val dirtyDrafts: Map<ImportCandidateId, DarkDirtyDraftSnapshot> = emptyMap(),
    val localSelectionOverrides: Map<ImportCandidateId, DarkSelectionOverrideSnapshot> = emptyMap(),
)

internal fun darkMineSavedStateToSaveable(state: DarkMineSavedState): List<String> =
    listOf(
        state.step.name,
        state.activeSessionInputRef.orEmpty(),
        state.activeSessionFormatId.orEmpty(),
        state.unlinkedDefaultAccountId?.value.orEmpty(),
        state.filterUnbooked.toString(),
        state.filterUnlinkedAccounts.toString(),
        state.filterUnselected.toString(),
        state.filterOnlyExpenseAndIncome.toString(),
        state.selectedFormatId?.value.orEmpty(),
        darkEncodeUnknownRequests(state.unknownRequests),
        darkEncodeUnknownRouteRequests(state.unknownRouteRequests),
        state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty(),
        state.batchConfirmedAt.orEmpty(),
        darkEncodeDirtyDrafts(state.dirtyDrafts),
        darkEncodeSelectionOverrides(state.localSelectionOverrides),
    )

internal fun darkMineSavedStateFromSaveable(values: List<String>): DarkMineSavedState {
    fun value(index: Int): String = values.getOrNull(index).orEmpty()
    return DarkMineSavedState(
        step = DarkMineStep.entries.firstOrNull { it.name == value(0) } ?: DarkMineStep.ENTRY,
        activeSessionInputRef = value(1).takeIf { it.isNotBlank() },
        activeSessionFormatId = value(2).takeIf { it.isNotBlank() },
        unlinkedDefaultAccountId = value(3).takeIf { it.isNotBlank() }?.let(::AccountId),
        filterUnbooked = value(4).toBooleanStrictOrNull() ?: false,
        filterUnlinkedAccounts = value(5).toBooleanStrictOrNull() ?: false,
        filterUnselected = value(6).toBooleanStrictOrNull() ?: false,
        filterOnlyExpenseAndIncome = if (values.size > 7) value(7).toBooleanStrictOrNull() ?: true else true,
        selectedFormatId = value(8).takeIf { it.isNotBlank() }?.let(::ImportFormatId),
        unknownRequests = if (values.size > 9) darkDecodeUnknownRequests(value(9)) else emptyMap(),
        unknownRouteRequests = if (values.size > 10) darkDecodeUnknownRouteRequests(value(10)) else emptyMap(),
        batchUnknownItem = if (values.size > 11) darkDecodeBatchItem(value(11)) else null,
        batchConfirmedAt = value(12).takeIf { it.isNotBlank() },
        dirtyDrafts = if (values.size > 13) darkDecodeDirtyDrafts(value(13)) else emptyMap(),
        localSelectionOverrides = if (values.size > 14) darkDecodeSelectionOverrides(value(14)) else emptyMap(),
    )
}

internal fun darkMineUnknownStateToSaveable(state: DarkMineUnknownState): List<String> =
    listOf(
        darkEncodeUnknownRequests(state.unknownRequests),
        darkEncodeUnknownRouteRequests(state.unknownRouteRequests),
        state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty(),
        state.batchConfirmedAt.orEmpty(),
    )

internal fun darkMineUnknownStateFromSaveable(values: List<String>): DarkMineUnknownState {
    fun value(index: Int): String = values.getOrNull(index).orEmpty()
    return DarkMineUnknownState(
        unknownRequests = darkDecodeUnknownRequests(value(0)),
        unknownRouteRequests = darkDecodeUnknownRouteRequests(value(1)),
        batchUnknownItem = darkDecodeBatchItem(value(2)),
        batchConfirmedAt = value(3).takeIf { it.isNotBlank() },
    )
}

private fun darkSaveEscape(value: String): String =
    buildString {
        for (ch in value) {
            when (ch) {
                '%' -> append("%25")
                '|' -> append("%7C")
                '=' -> append("%3D")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

private fun darkSaveUnescape(value: String): String {
    if (!value.contains('%')) return value
    val builder = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch == '%' && index + 2 < value.length) {
            val high = value[index + 1].digitToIntOrNull(16)
            val low = value[index + 2].digitToIntOrNull(16)
            if (high != null && low != null) {
                builder.append(((high shl 4) or low).toChar())
                index += 3
                continue
            }
        }
        builder.append(ch)
        index += 1
    }
    return builder.toString()
}

private fun darkJoinFields(fields: List<String>): String = fields.joinToString("|") { darkSaveEscape(it) }

private fun darkSplitFields(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split('|').map(::darkSaveUnescape)

private fun darkEncodeDecisionFields(fields: ImportConfirmDecisionFields): List<String> =
    when (fields) {
        is ImportConfirmDecisionFields.OrdinaryFlow ->
            listOf("ordinary", fields.categoryId.value, fields.fundingAccountId.value)
        is ImportConfirmDecisionFields.TransferFlow ->
            listOf("transfer", fields.fromAccountId.value, fields.toAccountId.value)
        is ImportConfirmDecisionFields.CreditExpenseFlow ->
            listOf("credit_expense", fields.categoryId.value, fields.creditLiabilityAccountId.value)
        is ImportConfirmDecisionFields.CreditExpenseRefundFlow ->
            listOf(
                "credit_expense_refund",
                fields.categoryId.value,
                fields.creditLiabilityAccountId.value,
                fields.originalTransactionId.value,
            )
        is ImportConfirmDecisionFields.CreditRepaymentFlow ->
            listOf(
                "credit_repayment",
                fields.assetAccountId.value,
                fields.creditLiabilityAccountId.value,
            )
        is ImportConfirmDecisionFields.MixedPaymentFlow ->
            listOf(
                "mixed_payment",
                fields.categoryId.value,
                fields.assetAccountId.value,
                fields.creditLiabilityAccountId.value,
                fields.assetLegMinor?.toString().orEmpty(),
                fields.creditLegMinor?.toString().orEmpty(),
            )
    }

private fun darkDecodeDecisionFields(fields: List<String>): ImportConfirmDecisionFields? =
    when (fields.getOrNull(0)) {
        "ordinary" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.OrdinaryFlow(CategoryId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "transfer" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.TransferFlow(AccountId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "credit_expense" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.CreditExpenseFlow(CategoryId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "credit_expense_refund" ->
            if (fields.size >= 4) {
                ImportConfirmDecisionFields.CreditExpenseRefundFlow(
                    CategoryId(fields[1]),
                    AccountId(fields[2]),
                    TransactionId(fields[3]),
                )
            } else {
                null
            }
        "credit_repayment" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.CreditRepaymentFlow(AccountId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "mixed_payment" ->
            if (fields.size >= 6) {
                ImportConfirmDecisionFields.MixedPaymentFlow(
                    CategoryId(fields[1]),
                    AccountId(fields[2]),
                    AccountId(fields[3]),
                    fields[4].toLongOrNull(),
                    fields[5].toLongOrNull(),
                )
            } else {
                null
            }
        else -> null
    }

private fun darkEncodeConfirmRequest(request: ImportCandidateConfirmRequest): String =
    darkJoinFields(
        buildList {
            add(request.identity.ledgerId.value)
            add(request.identity.requestId.value)
            add(request.candidateId.value)
            add(request.expectedContentHash)
            add(request.explicitConfirmedAt.orEmpty())
            add(request.routeSequence?.toString().orEmpty())
            add(request.displayNote.orEmpty())
            addAll(darkEncodeDecisionFields(request.decisionFields))
        },
    )

private fun darkDecodeConfirmRequest(value: String): ImportCandidateConfirmRequest? {
    if (value.isEmpty()) return null
    val fields = darkSplitFields(value)
    if (fields.size < 8) return null
    val decisionFields = darkDecodeDecisionFields(fields.subList(7, fields.size)) ?: return null
    return try {
        ImportCandidateConfirmRequest(
            identity = ImportRequestIdentity(com.unifiedledger.domain.LedgerId(fields[0]), ImportRequestId(fields[1])),
            candidateId = ImportCandidateId(fields[2]),
            expectedContentHash = fields[3],
            explicitConfirmedAt = fields[4].takeIf { it.isNotEmpty() },
            decisionFields = decisionFields,
            routeSequence = fields[5].toIntOrNull(),
            displayNote = fields[6].takeIf { it.isNotEmpty() },
        )
    } catch (_: Exception) {
        null
    }
}

internal fun darkEncodeUnknownRequests(requests: Map<ImportCandidateId, ImportCandidateConfirmRequest>): String =
    if (requests.isEmpty()) {
        ""
    } else {
        requests.entries.joinToString("\n") { (candidateId, request) ->
            darkSaveEscape(candidateId.value) + "=" + darkEncodeConfirmRequest(request)
        }
    }

internal fun darkDecodeUnknownRequests(value: String): Map<ImportCandidateId, ImportCandidateConfirmRequest> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, ImportCandidateConfirmRequest>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val key = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val request = darkDecodeConfirmRequest(line.substring(separator + 1)) ?: continue
        result[key] = request
    }
    return result
}

internal fun darkEncodeUnknownRouteRequests(requests: Map<ImportCandidateId, ImportRequestId?>): String =
    if (requests.isEmpty()) {
        ""
    } else {
        requests.entries.joinToString("\n") { (candidateId, requestId) ->
            darkSaveEscape(candidateId.value) + "=" + darkSaveEscape(requestId?.value.orEmpty())
        }
    }

internal fun darkDecodeUnknownRouteRequests(value: String): Map<ImportCandidateId, ImportRequestId?> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, ImportRequestId?>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val key = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val routeId = darkSaveUnescape(line.substring(separator + 1)).takeIf { it.isNotEmpty() }?.let(::ImportRequestId)
        result[key] = routeId
    }
    return result
}

internal fun darkEncodeBatchItem(item: ImportBatchItem): String {
    val route = item.route
    val draft = item.draft ?: ImportDecisionDraft()
    return darkJoinFields(
        listOf(
            item.candidateId.value,
            item.requestId.value,
            if (route != null) "1" else "0",
            route?.sequence?.toString().orEmpty(),
            route?.kind?.name.orEmpty(),
            route?.categoryId?.value.orEmpty(),
            route?.fundingAccountId?.value.orEmpty(),
            route?.fromAccountId?.value.orEmpty(),
            route?.toAccountId?.value.orEmpty(),
            route?.reviewFlags.orEmpty(),
            route?.originalTransactionId.orEmpty(),
            route?.inheritedCategoryId.orEmpty(),
            draft.categoryId?.value.orEmpty(),
            draft.fundingAccountId?.value.orEmpty(),
            draft.fromAccountId?.value.orEmpty(),
            draft.toAccountId?.value.orEmpty(),
            draft.creditLiabilityAccountId?.value.orEmpty(),
            draft.originalTransactionId?.value.orEmpty(),
            draft.assetAccountId?.value.orEmpty(),
            draft.assetLegAmountText,
            draft.creditLegAmountText,
            draft.confirmedAtText,
            item.expectedContentHash.orEmpty(),
            if (item.rowPresentAtAuthorization) "1" else "0",
            item.routeRequestId?.value.orEmpty(),
            item.mixedTargetPrecision?.toString().orEmpty(),
            item.unknownPhase?.name.orEmpty(),
        ),
    )
}

internal fun darkDecodeBatchItem(value: String): ImportBatchItem? {
    if (value.isEmpty()) return null
    val fields = darkSplitFields(value)
    if (fields.size != 26 && fields.size != 27) return null
    val route =
        if (fields[2] == "1") {
            val kind = ImportRouteKind.entries.firstOrNull { it.name == fields[4] } ?: return null
            val sequence = fields[3].toIntOrNull() ?: return null
            ImportBatchRouteSnapshot(
                sequence = sequence,
                kind = kind,
                categoryId = fields[5].takeIf { it.isNotEmpty() }?.let(::CategoryId),
                fundingAccountId = fields[6].takeIf { it.isNotEmpty() }?.let(::AccountId),
                fromAccountId = fields[7].takeIf { it.isNotEmpty() }?.let(::AccountId),
                toAccountId = fields[8].takeIf { it.isNotEmpty() }?.let(::AccountId),
                reviewFlags = fields[9].takeIf { it.isNotEmpty() },
                originalTransactionId = fields[10].takeIf { it.isNotEmpty() },
                inheritedCategoryId = fields[11].takeIf { it.isNotEmpty() },
            )
        } else {
            null
        }
    val unknownPhase =
        if (fields.size == 27) {
            fields[26].takeIf { it.isNotEmpty() }?.let { name ->
                ImportBatchUnknownPhase.entries.firstOrNull { it.name == name }
            }
        } else {
            // Older saved snapshots carry no phase proof: keep it null so replay fails closed.
            null
        }
    return try {
        ImportBatchItem(
            candidateId = ImportCandidateId(fields[0]),
            requestId = ImportRequestId(fields[1]),
            route = route,
            draft =
                ImportDecisionDraft(
                    categoryId = fields[12].takeIf { it.isNotEmpty() }?.let(::CategoryId),
                    fundingAccountId = fields[13].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    fromAccountId = fields[14].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    toAccountId = fields[15].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    creditLiabilityAccountId = fields[16].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    originalTransactionId = fields[17].takeIf { it.isNotEmpty() }?.let(::TransactionId),
                    assetAccountId = fields[18].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    assetLegAmountText = fields[19],
                    creditLegAmountText = fields[20],
                    confirmedAtText = fields[21],
                ),
            expectedContentHash = fields[22].takeIf { it.isNotEmpty() },
            rowPresentAtAuthorization = fields[23] == "1",
            routeRequestId = fields[24].takeIf { it.isNotEmpty() }?.let(::ImportRequestId),
            mixedTargetPrecision = fields[25].toIntOrNull(),
            unknownPhase = unknownPhase,
        )
    } catch (_: Exception) {
        null
    }
}

private fun darkEncodeDirtyDrafts(drafts: Map<ImportCandidateId, DarkDirtyDraftSnapshot>): String =
    if (drafts.isEmpty()) {
        ""
    } else {
        drafts.entries.joinToString("\n") { (candidateId, snapshot) ->
            val decision = snapshot.decision
            darkSaveEscape(candidateId.value) +
                "=" +
                darkJoinFields(
                    listOf(
                        snapshot.editVersion.toString(),
                        decision.categoryId?.value.orEmpty(),
                        decision.fundingAccountId?.value.orEmpty(),
                        decision.fromAccountId?.value.orEmpty(),
                        decision.toAccountId?.value.orEmpty(),
                        decision.creditLiabilityAccountId?.value.orEmpty(),
                        decision.assetAccountId?.value.orEmpty(),
                        decision.originalTransactionId?.value.orEmpty(),
                        decision.assetLegMinor?.toString().orEmpty(),
                        decision.creditLegMinor?.toString().orEmpty(),
                        decision.confirmedAtText,
                        decision.assetLegAmountText,
                        decision.creditLegAmountText,
                        if (snapshot.editedCategory) "1" else "0",
                        snapshot.editedSlots.joinToString(",") { it.name },
                        if (snapshot.editedRefund) "1" else "0",
                        if (snapshot.editedAssetLeg) "1" else "0",
                        if (snapshot.editedCreditLeg) "1" else "0",
                    ),
                )
        }
    }

private fun darkDecodeDirtyDrafts(value: String): Map<ImportCandidateId, DarkDirtyDraftSnapshot> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, DarkDirtyDraftSnapshot>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val candidateId = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val fields = darkSplitFields(line.substring(separator + 1))
        if (fields.size < 13) continue
        val editVersion = fields[0].toLongOrNull() ?: continue
        val decision =
            DarkImportConfirmDecision(
                categoryId = fields[1].takeIf { it.isNotEmpty() }?.let(::CategoryId),
                fundingAccountId = fields[2].takeIf { it.isNotEmpty() }?.let(::AccountId),
                fromAccountId = fields[3].takeIf { it.isNotEmpty() }?.let(::AccountId),
                toAccountId = fields[4].takeIf { it.isNotEmpty() }?.let(::AccountId),
                creditLiabilityAccountId = fields[5].takeIf { it.isNotEmpty() }?.let(::AccountId),
                assetAccountId = fields[6].takeIf { it.isNotEmpty() }?.let(::AccountId),
                originalTransactionId = fields[7].takeIf { it.isNotEmpty() }?.let(::TransactionId),
                assetLegMinor = fields[8].toLongOrNull(),
                creditLegMinor = fields[9].toLongOrNull(),
                confirmedAtText = fields[10],
                assetLegAmountText = fields[11],
                creditLegAmountText = fields[12],
            )
        val editedSlots =
            fields
                .getOrNull(14)
                .orEmpty()
                .split(',')
                .mapNotNull { name -> DarkImportAccountSlot.entries.firstOrNull { it.name == name } }
                .toSet()
        result[candidateId] =
            DarkDirtyDraftSnapshot(
                decision = decision,
                editVersion = editVersion,
                editedCategory = fields.getOrNull(13) == "1",
                editedSlots = editedSlots,
                editedRefund = fields.getOrNull(15) == "1",
                editedAssetLeg = fields.getOrNull(16) == "1",
                editedCreditLeg = fields.getOrNull(17) == "1",
            )
    }
    return result
}

private fun darkEncodeSelectionOverrides(overrides: Map<ImportCandidateId, DarkSelectionOverrideSnapshot>): String =
    if (overrides.isEmpty()) {
        ""
    } else {
        overrides.entries.joinToString("\n") { (candidateId, snapshot) ->
            darkSaveEscape(candidateId.value) +
                "=" +
                darkJoinFields(
                    listOf(
                        if (snapshot.selected) "1" else "0",
                        snapshot.editVersion.toString(),
                        if (snapshot.dirty) "1" else "0",
                    ),
                )
        }
    }

private fun darkDecodeSelectionOverrides(value: String): Map<ImportCandidateId, DarkSelectionOverrideSnapshot> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, DarkSelectionOverrideSnapshot>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val candidateId = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val fields = darkSplitFields(line.substring(separator + 1))
        if (fields.size < 3) continue
        val editVersion = fields[1].toLongOrNull() ?: continue
        result[candidateId] =
            DarkSelectionOverrideSnapshot(
                selected = fields[0] == "1",
                editVersion = editVersion,
                dirty = fields[2] == "1",
            )
    }
    return result
}

internal fun darkMineControllerSaver(
    gateway: DarkImportGateway?,
    readGateway: DarkLedgerReadGateway?,
    onCatalogChanged: () -> Unit,
    onConfirmSuccess: (YearMonth?) -> Unit,
    onCatalogBootstrapChanged: () -> Unit = onCatalogChanged,
): Saver<DarkMineController, Any> =
    listSaver(
        save = { controller -> darkMineSavedStateToSaveable(controller.snapshotForSave()) },
        restore = { values ->
            DarkMineController(gateway, readGateway, onCatalogChanged, onCatalogBootstrapChanged, onConfirmSuccess).apply {
                applySavedState(darkMineSavedStateFromSaveable(values))
            }
        },
    )

/**
 * A lost export coroutine cannot still be running after the composition/graph was rebuilt, so the
 * restored surface never stays blocked in a phantom running state; it only reports the interruption.
 */
internal fun darkExportInterruptedNotice(
    savedWasRunning: Boolean,
    running: Boolean,
): String? = if (savedWasRunning && !running) "上次导出已中断，请重新开始导出" else null

internal data class DarkExportNoticeRestore(
    val notice: String?,
    val savedExportRunningAfter: Boolean,
)

/** Resolves the one-shot interrupted-export notice and consumes the persisted flag. */
internal fun darkExportNoticeOnRestore(
    savedWasRunning: Boolean,
    running: Boolean,
): DarkExportNoticeRestore =
    DarkExportNoticeRestore(
        notice = darkExportInterruptedNotice(savedWasRunning, running),
        savedExportRunningAfter = if (savedWasRunning) false else savedWasRunning,
    )

internal fun darkPendingCandidateReady(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption> = emptyList(),
): Boolean {
    if (!item.canConfirm) return false
    if (item.routeSequence != null) return true
    if (item.needsRoutePreAppend) {
        return decision.fundingAccountId != null && decision.categoryId != null
    }
    val mixedTargetPrecision =
        if (item.row.candidateKind == "mixed_payment") {
            darkMixedTargetPrecision(accounts, decision) ?: return false
        } else {
            null
        }
    return darkDecisionFieldsFor(item.row, decision, mixedTargetPrecision) != null
}

internal fun darkImportFormatsEmptyHint(formatsLoaded: Boolean): String = if (formatsLoaded) "当前没有可用的账单格式。" else "正在加载账单格式…"

internal const val DARK_MINE_MANAGEMENT_BLOCKED_MESSAGE = "正在处理其他操作，请稍候再切换"

/** Late intake completion stashed while a protected sub-panel/operation is still active. */
internal data class DarkPendingCompletedImport(
    val sessionInputRef: String,
    val formatId: String,
    val selfEntryPrefills: Map<ImportCandidateId, SelfEntryPrefill>,
    val rejectedLines: List<String>,
    val rejectedCount: Int,
)

internal data class DarkPreviewSelectionChange(
    val candidateIds: Set<ImportCandidateId>,
    val selected: Boolean,
) {
    /** Candidate edit versions captured at the select-all trigger (excluded from equality). */
    var editVersions: Map<ImportCandidateId, Long> = emptyMap()
}

internal sealed interface DarkInlineCreateErrorTarget {
    data class AccountLink(
        val accountLinkKey: String,
    ) : DarkInlineCreateErrorTarget

    data object UnlinkedDefault : DarkInlineCreateErrorTarget
}

internal class DarkMineController(
    private val gateway: DarkImportGateway?,
    private val readGateway: DarkLedgerReadGateway? = null,
    private val onCatalogChanged: () -> Unit = {},
    private val onCatalogBootstrapChanged: () -> Unit = onCatalogChanged,
    private val onConfirmSuccess: (YearMonth?) -> Unit = {},
) {
    var step by mutableStateOf(DarkMineStep.ENTRY)
        private set
    var activeSessionInputRef by mutableStateOf<String?>(null)
        private set
    var activeSessionFormatId by mutableStateOf<String?>(null)
        private set
    var accountLinks by mutableStateOf<List<DarkImportAccountLink>>(emptyList())
        private set
    var accountLinkSelections by mutableStateOf<Map<String, AccountId>>(emptyMap())
        private set
    var accountLinkAccounts by mutableStateOf<List<DarkImportAccountOption>>(emptyList())
        private set
    var unlinkedDefaultAccountId by mutableStateOf<AccountId?>(null)
        private set
    var unlinkedRowCount by mutableStateOf(0)
        private set
    var accountLinksLoading by mutableStateOf(false)
        private set
    var accountLinksError by mutableStateOf<String?>(null)
        private set
    var unlinkedAccountCreateBusy by mutableStateOf(false)
        private set
    var unlinkedCreateSuccessVersion by mutableStateOf(0)
        private set
    var linkBusyKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var linkCreateSuccessVersions by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var linkMessageTarget by mutableStateOf<DarkInlineCreateErrorTarget?>(null)
        private set
    var linkMessage by mutableStateOf<String?>(null)
        private set
    var previewLoading by mutableStateOf(false)
        private set
    private var intakeSelfEntryPrefills: Map<ImportCandidateId, SelfEntryPrefill> = emptyMap()
    var selectedCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var userEditedCategoryCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    private var userEditedAccountSlots by mutableStateOf<Map<ImportCandidateId, Set<DarkImportAccountSlot>>>(emptyMap())
    var fallbackCategoryIds by mutableStateOf<Set<CategoryId>>(emptySet())
        private set
    var filterUnbooked by mutableStateOf(false)
        private set
    var filterUnlinkedAccounts by mutableStateOf(false)
        private set
    var filterUnselected by mutableStateOf(false)
        private set
    var filterOnlyExpenseAndIncome by mutableStateOf(true)
        private set
    var batchRunning by mutableStateOf(false)
        private set
    var batchProgressDone by mutableStateOf(0)
        private set
    var batchProgressTotal by mutableStateOf(0)
        private set
    var batchCompletionVersion by mutableStateOf(0L)
        private set
    var previewNotice by mutableStateOf<String?>(null)
        private set
    var batchResults by mutableStateOf<List<DarkImportBatchOutcome>>(emptyList())
        private set
    var batchConfirmedAt by mutableStateOf<String?>(null)
        private set
    var pendingBatchItems by mutableStateOf<List<ImportBatchItem>>(emptyList())
        private set
    var batchUnknownItem by mutableStateOf<ImportBatchItem?>(null)
        private set
    var batchMessage by mutableStateOf<String?>(null)
        private set
    var batchLatestConfirmedMonth by mutableStateOf<YearMonth?>(null)
        private set
    var recheckingUnknown by mutableStateOf(false)
        private set
    var catalogBootstrapBusy by mutableStateOf(false)
        private set
    var catalogBootstrapMessage by mutableStateOf<String?>(null)
        private set
    var formatsLoaded by mutableStateOf(false)
        private set
    var formats by mutableStateOf<List<DarkImportFormatOption>>(emptyList())
        private set
    var selectedFormatId by mutableStateOf<ImportFormatId?>(null)
        private set
    var refundOriginalOptions by mutableStateOf<List<DarkImportRefundOriginalOption>>(emptyList())
        private set
    var refundOriginalOptionsLoading by mutableStateOf(false)
        private set
    var refundOriginalOptionsError by mutableStateOf<String?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    var importMessage by mutableStateOf<String?>(null)
        private set
    var intakeSummaryLines by mutableStateOf<List<String>>(emptyList())
        private set
    var intakeRejectedLines by mutableStateOf<List<String>>(emptyList())
        private set
    var intakeRejectedCount by mutableStateOf(0)
        private set
    var pendingItems by mutableStateOf<List<DarkImportCandidateItem>>(emptyList())
        private set
    var accounts by mutableStateOf<List<DarkImportAccountOption>>(emptyList())
        private set
    var expenseCategories by mutableStateOf<List<DarkImportCategoryOption>>(emptyList())
        private set
    var incomeCategories by mutableStateOf<List<DarkImportCategoryOption>>(emptyList())
        private set
    var pendingLoading by mutableStateOf(false)
        private set
    var pendingError by mutableStateOf<String?>(null)
        private set
    var nextAfterCandidateId by mutableStateOf<String?>(null)
        private set
    var drafts by mutableStateOf<Map<ImportCandidateId, DarkImportConfirmDecision>>(emptyMap())
        private set
    var confirmBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var ignoreBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var recheckBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var unknownRequests by mutableStateOf<Map<ImportCandidateId, ImportCandidateConfirmRequest>>(emptyMap())
        private set
    var unknownRouteRequests by mutableStateOf<Map<ImportCandidateId, ImportRequestId?>>(emptyMap())
        private set

    // Candidate ids whose Unknown was resolved/cleared on this controller; stale re-applications
    // of hoisted or saved state must never fill these ids back in.
    private val resolvedUnknownCandidateIds = mutableSetOf<ImportCandidateId>()
    var itemMessages by mutableStateOf<Map<ImportCandidateId, String>>(emptyMap())
        private set
    var activePickFormatId by mutableStateOf<ImportFormatId?>(null)
        private set
    private var pendingSessionInputRef: String? = null
    private var pendingRestoreSnapshot: DarkMineSavedState? = null
    private var unlinkedDefaultUserEdited = false
    private val confirmedMonths = mutableMapOf<ImportCandidateId, YearMonth>()
    private var pendingSuccessMonths: MutableList<YearMonth>? = null
    private var userEditedOriginalTransactionCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    private var userEditedAssetLegCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    private var userEditedCreditLegCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    private var restoreGeneration = 0L
    private var accountLinksLoadingOwner: Long? = null
    private val draftEditVersions = mutableMapOf<ImportCandidateId, Long>()
    private val draftPersistLocks = mutableMapOf<ImportCandidateId, Mutex>()
    var draftDirtyCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    private val selectionEditVersions = mutableMapOf<ImportCandidateId, Long>()
    private val selectionPersistLocks = mutableMapOf<ImportCandidateId, Mutex>()
    private var selectionDirtyCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    private var previewSelectionOverrides by mutableStateOf<Map<ImportCandidateId, Boolean>>(emptyMap())
    private var pendingShareDeliveryId: String? = null
    private var shareConsumeClaimed = false
    var leavePending by mutableStateOf(false)
        private set
    private var leaveConflict = false
    var sessionSwitchPending by mutableStateOf(false)
        private set
    private var sessionUndoBusy by mutableStateOf(false)
    private var sessionUndoUnknown by mutableStateOf(false)
    private var tagMerchantBusy by mutableStateOf(false)
    private var backupRestoreBusy by mutableStateOf(false)
    private var backupRestoreConfirming by mutableStateOf(false)
    private var backupRestoreTerminal by mutableStateOf(false)
    private var routeReplacementBusy by mutableStateOf(false)
    private var routeReplacementUnresolved by mutableStateOf(false)
    private var shellRestoreBlockKind by mutableStateOf<DarkShellRestoreBlockKind?>(null)
    var pendingCompletedImport by mutableStateOf<DarkPendingCompletedImport?>(null)
        private set

    fun updateShellRestoreGuard(kind: DarkShellRestoreBlockKind?) {
        if (shellRestoreBlockKind != kind) shellRestoreBlockKind = kind
    }

    fun updateSessionUndoGuard(
        busy: Boolean,
        unknown: Boolean,
    ) {
        if (sessionUndoBusy != busy) sessionUndoBusy = busy
        if (sessionUndoUnknown != unknown) sessionUndoUnknown = unknown
    }

    fun updateTagMerchantBusy(busy: Boolean) {
        if (tagMerchantBusy != busy) tagMerchantBusy = busy
    }

    fun updateBackupRestoreGuard(
        busy: Boolean,
        confirming: Boolean = false,
        terminal: Boolean = false,
    ) {
        if (backupRestoreBusy != busy) backupRestoreBusy = busy
        if (backupRestoreConfirming != confirming) backupRestoreConfirming = confirming
        if (backupRestoreTerminal != terminal) backupRestoreTerminal = terminal
    }

    fun updateRouteReplacementGuard(
        busy: Boolean,
        unresolved: Boolean = false,
    ) {
        if (routeReplacementBusy != busy) routeReplacementBusy = busy
        if (routeReplacementUnresolved != unresolved) routeReplacementUnresolved = unresolved
    }

    /** True when any protected operation would conflict with management-panel navigation. */
    val hasActiveProtectedOperation: Boolean
        get() =
            isFormalCommitHandoffActive ||
                sessionSwitchPending ||
                sessionUndoBusy ||
                sessionUndoUnknown ||
                tagMerchantBusy ||
                backupRestoreBusy ||
                backupRestoreConfirming ||
                backupRestoreTerminal ||
                routeReplacementBusy ||
                routeReplacementUnresolved ||
                shellRestoreBlockKind == DarkShellRestoreBlockKind.BUSY ||
                shellRestoreBlockKind == DarkShellRestoreBlockKind.UNKNOWN

    val importSessionEntryEnabled: Boolean get() = !hasActiveProtectedOperation
    val tagMerchantEntryEnabled: Boolean get() = !hasActiveProtectedOperation

    val hasPendingShareDelivery: Boolean get() = pendingShareDeliveryId != null
    val pendingShareIdForUi: String? get() = pendingShareDeliveryId
    val intakeRunning: Boolean get() = importing
    val hasUnsavedSelectionChanges: Boolean get() = selectionDirtyCandidateIds.isNotEmpty()
    val hasUnsavedDraftChanges: Boolean get() = draftDirtyCandidateIds.isNotEmpty() || selectionDirtyCandidateIds.isNotEmpty()
    val hasUnknownCommitState: Boolean get() =
        unknownRequests.isNotEmpty() || unknownRouteRequests.isNotEmpty() || batchUnknownItem != null
    val isFormalCommitHandoffActive: Boolean
        get() =
            confirmBusyIds.isNotEmpty() ||
                batchRunning ||
                recheckBusyIds.isNotEmpty() ||
                recheckingUnknown ||
                importing
    val canLeaveMine: Boolean get() = !isFormalCommitHandoffActive && !sessionSwitchPending && !leavePending && !tagMerchantBusy
    val isImportWorkBusy: Boolean
        get() =
            importing ||
                previewLoading ||
                batchRunning ||
                accountLinksLoading ||
                recheckingUnknown ||
                confirmBusyIds.isNotEmpty() ||
                ignoreBusyIds.isNotEmpty() ||
                recheckBusyIds.isNotEmpty() ||
                linkBusyKeys.isNotEmpty() ||
                unlinkedAccountCreateBusy ||
                sessionSwitchPending

    fun leaveBlockMessage(): String? =
        when {
            isFormalCommitHandoffActive || sessionSwitchPending || tagMerchantBusy -> DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
            else -> null
        }

    fun reportLeaveBlocked() {
        val message = leaveBlockMessage() ?: return
        previewNotice = message
        importMessage = message
    }

    fun currentUnknownState(): DarkMineUnknownState =
        DarkMineUnknownState(
            unknownRequests = unknownRequests,
            unknownRouteRequests = unknownRouteRequests,
            batchUnknownItem = batchUnknownItem,
            batchConfirmedAt = batchConfirmedAt,
        )

    /**
     * M-04: merges Unknown state hoisted by the shell (or carried by a restored saved snapshot)
     * into this controller. Entries already tracked by this controller win, incoming entries only
     * fill missing facts, and candidate ids already resolved here are tombstoned so a stale copy
     * can never resurrect a resolved recheck or erase genuinely unresolved hoisted state.
     */
    fun applyHoistedUnknownState(state: DarkMineUnknownState) {
        val incomingRequests = state.unknownRequests.filterKeys { it !in resolvedUnknownCandidateIds }
        if (incomingRequests.isNotEmpty()) {
            unknownRequests = incomingRequests + unknownRequests
        }
        val incomingRouteRequests = state.unknownRouteRequests.filterKeys { it !in resolvedUnknownCandidateIds }
        if (incomingRouteRequests.isNotEmpty()) {
            unknownRouteRequests = incomingRouteRequests + unknownRouteRequests
        }
        val hoistedBatch = state.batchUnknownItem
        // A real batch state is an unknown item or recorded outcomes; an orphan confirmedAt
        // restored from a legacy snapshot is neither and must not block a real incoming item.
        val hasBatchState = batchUnknownItem != null || batchResults.isNotEmpty()
        if (!hasBatchState && hoistedBatch != null) {
            batchUnknownItem = hoistedBatch
            batchConfirmedAt = state.batchConfirmedAt
            batchResults = listOf(DarkImportBatchOutcome(hoistedBatch, ImportBatchItemOutcome.Unknown))
        }
    }

    private fun noteLeaveConflictIfPending(): Boolean {
        if (!leavePending) return false
        leaveConflict = true
        previewNotice = DARK_IMPORT_LEAVE_CANCELLED_MESSAGE
        return true
    }

    fun beginLeave(): Boolean {
        val blocked = leaveBlockMessage()
        if (blocked != null) {
            reportLeaveBlocked()
            return false
        }
        if (leavePending) return false
        leavePending = true
        leaveConflict = false
        return true
    }

    /**
     * B-01: flushes dirty drafts/selections for an already-started leave, then re-checks the
     * blocking state, busy flags, Unknown state and all dirty flags after every suspension point
     * before allowing the caller to finish leaving.
     */
    suspend fun flushPreparedLeave(): Boolean {
        if (!leavePending) return false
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
                    return false
                }
            if (!flushed) {
                leavePending = false
                leaveConflict = false
                return false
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
            return false
        }
        leaveConflict = false
        return true
    }

    fun finishLeave() {
        leavePending = false
        leaveConflict = false
    }

    fun cancelLeave() {
        leavePending = false
        leaveConflict = false
    }

    fun hasUnknownFor(id: ImportCandidateId): Boolean = id in unknownRequests || id in unknownRouteRequests || batchUnknownItem?.candidateId == id

    private fun isExplicitlyUnchecked(item: DarkImportCandidateItem): Boolean =
        when (previewSelectionOverrides[item.candidateId]) {
            true -> false
            false -> true
            null -> item.row.sessionSelectedOverride == false
        }

    private fun isPendingConfirmEligible(item: DarkImportCandidateItem): Boolean {
        val candidateId = item.candidateId
        return candidateId !in confirmBusyIds &&
            candidateId !in ignoreBusyIds &&
            candidateId !in recheckBusyIds &&
            !hasUnknownFor(candidateId) &&
            !isExplicitlyUnchecked(item) &&
            darkPendingCandidateReady(item, decisionFor(candidateId), accounts)
    }

    val unmappedCount: Int
        get() =
            accountLinks.count { link ->
                val selected = accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId
                val option = selected?.let { id -> accountLinkAccounts.firstOrNull { it.accountId == id } }
                option == null || !option.active
            }
    val accountLinksBusy: Boolean get() = linkBusyKeys.isNotEmpty()
    val footerLinkMessage: String? get() = if (linkMessageTarget == null) linkMessage else null

    fun inlineCreateErrorFor(target: DarkInlineCreateErrorTarget): String? = if (linkMessageTarget == target) linkMessage else null

    fun clearInlineCreateError(target: DarkInlineCreateErrorTarget? = null) {
        if (linkMessageTarget != null && (target == null || linkMessageTarget == target)) {
            setLinkMessage(null)
        }
    }

    private fun setLinkMessage(
        message: String?,
        target: DarkInlineCreateErrorTarget? = null,
    ) {
        linkMessage = message
        linkMessageTarget = if (message == null) null else target
    }

    val batchSummary: DarkImportBatchSummary?
        get() = if (batchResults.isEmpty()) null else darkImportBatchSummary(batchResults)
    val canContinueRemaining: Boolean get() = batchUnknownItem == null && pendingBatchItems.isNotEmpty()
    val readyPendingCount: Int
        get() = pendingItems.count(::isPendingConfirmEligible)
    val visiblePreviewItems: List<DarkImportCandidateItem>
        get() = pendingItems.filter(::previewItemMatchesFilters)
    val previewHiddenHint: String?
        get() =
            darkPreviewHiddenHint(
                allItems = pendingItems,
                visibleItems = visiblePreviewItems,
                filterOnlyExpenseAndIncome = filterOnlyExpenseAndIncome,
            )
    val unlinkedFooterHint: String?
        get() = darkUnlinkedFooterHintFor(unlinkedRowCount, unlinkedDefaultAccountId, accountLinkAccounts)
    val selectableVisibleItems: List<DarkImportCandidateItem>
        get() = visiblePreviewItems.filter { it.selectable }

    private fun previewItemMatchesStaticFilters(item: DarkImportCandidateItem): Boolean {
        val matchesUnbooked = !filterUnbooked || item.row.candidateStatus == "pending_confirmation" || item.row.candidateStatus == "incomplete"
        val matchesLinked = !filterUnlinkedAccounts || previewItemMissingAccount(item)
        val matchesExpenseAndIncome =
            !filterOnlyExpenseAndIncome ||
                importExpenseAndIncomeFilterIncludes(item.row)
        return matchesUnbooked && matchesLinked && matchesExpenseAndIncome
    }

    private fun previewItemSelectableUnderStaticFilters(item: DarkImportCandidateItem): Boolean = item.selectable && previewItemMatchesStaticFilters(item)

    private fun previewItemMatchesFilters(item: DarkImportCandidateItem): Boolean {
        val matchesUnselected = !filterUnselected || item.candidateId !in selectedCandidateIds
        return previewItemMatchesStaticFilters(item) && matchesUnselected
    }

    private fun pruneSelectionToVisible() {
        if (selectedCandidateIds.isEmpty()) return
        // "仅未勾选" is a dynamic view; pruning must only honor the static filters so a selection
        // doesn't disappear merely because it left the current dynamic view.
        val eligibleIds =
            pendingItems
                .filter(::previewItemMatchesStaticFilters)
                .mapTo(mutableSetOf()) { it.candidateId }
        if (selectedCandidateIds.any { it !in eligibleIds }) {
            selectedCandidateIds = selectedCandidateIds.filterTo(linkedSetOf()) { it in eligibleIds }
        }
    }

    suspend fun load() {
        loadFormats()
        loadPending()
    }

    fun snapshotForSave(): DarkMineSavedState {
        val dirtyDrafts =
            draftDirtyCandidateIds.associateWith { candidateId ->
                val decision =
                    drafts[candidateId]
                        ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.defaultDecision
                        ?: DarkImportConfirmDecision()
                DarkDirtyDraftSnapshot(
                    decision = decision,
                    editVersion = draftEditVersions[candidateId] ?: 0L,
                    editedCategory = candidateId in userEditedCategoryCandidateIds,
                    editedSlots = userEditedAccountSlots[candidateId].orEmpty(),
                    editedRefund = candidateId in userEditedOriginalTransactionCandidateIds,
                    editedAssetLeg = candidateId in userEditedAssetLegCandidateIds,
                    editedCreditLeg = candidateId in userEditedCreditLegCandidateIds,
                )
            }
        val selectionIds = LinkedHashSet<ImportCandidateId>()
        selectionIds += previewSelectionOverrides.keys
        selectionIds += selectionDirtyCandidateIds
        val selectionOverrides =
            selectionIds.associateWith { candidateId ->
                DarkSelectionOverrideSnapshot(
                    selected = previewSelectionOverrides[candidateId] ?: (candidateId in selectedCandidateIds),
                    editVersion = selectionEditVersions[candidateId] ?: 0L,
                    dirty = candidateId in selectionDirtyCandidateIds,
                )
            }
        return DarkMineSavedState(
            step = step,
            activeSessionInputRef = activeSessionInputRef,
            activeSessionFormatId = activeSessionFormatId,
            unlinkedDefaultAccountId = unlinkedDefaultAccountId,
            filterUnbooked = filterUnbooked,
            filterUnlinkedAccounts = filterUnlinkedAccounts,
            filterUnselected = filterUnselected,
            filterOnlyExpenseAndIncome = filterOnlyExpenseAndIncome,
            selectedFormatId = selectedFormatId,
            unknownRequests = unknownRequests,
            unknownRouteRequests = unknownRouteRequests,
            batchUnknownItem = batchUnknownItem,
            batchConfirmedAt = batchConfirmedAt,
            dirtyDrafts = dirtyDrafts,
            localSelectionOverrides = selectionOverrides,
        )
    }

    /**
     * Restores the lightweight navigation/filter snapshot synchronously and marks the controller
     * for the asynchronous database-backed restore run by [startOrRestore].
     */
    fun applySavedState(snapshot: DarkMineSavedState): DarkMineController {
        applySavedStateFields(snapshot)
        pendingRestoreSnapshot = snapshot
        return this
    }

    private fun applySavedStateFields(snapshot: DarkMineSavedState) {
        step = snapshot.step
        activeSessionInputRef = snapshot.activeSessionInputRef
        activeSessionFormatId = snapshot.activeSessionFormatId
        unlinkedDefaultAccountId = snapshot.unlinkedDefaultAccountId
        filterUnbooked = snapshot.filterUnbooked
        filterUnlinkedAccounts = snapshot.filterUnlinkedAccounts
        filterUnselected = snapshot.filterUnselected
        filterOnlyExpenseAndIncome = snapshot.filterOnlyExpenseAndIncome
        selectedFormatId = snapshot.selectedFormatId
        // M-04: restoring a saved snapshot merges Unknown facts instead of overwriting them.
        // State already hoisted onto this controller wins; the snapshot only fills missing facts,
        // so hoisted protection survives applySavedState/restoreAfterRecreation.
        applyHoistedUnknownState(
            DarkMineUnknownState(
                unknownRequests = snapshot.unknownRequests,
                unknownRouteRequests = snapshot.unknownRouteRequests,
                batchUnknownItem = snapshot.batchUnknownItem,
                batchConfirmedAt = snapshot.batchConfirmedAt,
            ),
        )
        if (
            snapshot.batchUnknownItem == null &&
            batchUnknownItem == null &&
            batchConfirmedAt == null &&
            batchResults.isEmpty()
        ) {
            batchConfirmedAt = snapshot.batchConfirmedAt
        }
        val restoredDrafts = LinkedHashMap(drafts)
        val restoredEditedSlots = LinkedHashMap(userEditedAccountSlots)
        val restoredEditedCategories = userEditedCategoryCandidateIds.toMutableSet()
        val restoredEditedOriginals = userEditedOriginalTransactionCandidateIds.toMutableSet()
        val restoredEditedAssetLegs = userEditedAssetLegCandidateIds.toMutableSet()
        val restoredEditedCreditLegs = userEditedCreditLegCandidateIds.toMutableSet()
        draftEditVersions.clear()
        draftDirtyCandidateIds = emptySet()
        snapshot.dirtyDrafts.forEach { (candidateId, dirtyDraft) ->
            restoredDrafts[candidateId] = dirtyDraft.decision
            draftEditVersions[candidateId] = dirtyDraft.editVersion
            // M-03: restore only the fields the user actually edited; never infer a manual
            // category edit from a whole-row dirty snapshot (would pollute merchant memory).
            if (dirtyDraft.editedCategory) restoredEditedCategories += candidateId
            if (dirtyDraft.editedSlots.isNotEmpty()) restoredEditedSlots[candidateId] = dirtyDraft.editedSlots
            if (dirtyDraft.editedRefund) restoredEditedOriginals += candidateId
            if (dirtyDraft.editedAssetLeg) restoredEditedAssetLegs += candidateId
            if (dirtyDraft.editedCreditLeg) restoredEditedCreditLegs += candidateId
        }
        drafts = restoredDrafts
        userEditedAccountSlots = restoredEditedSlots
        userEditedCategoryCandidateIds = restoredEditedCategories
        userEditedOriginalTransactionCandidateIds = restoredEditedOriginals
        userEditedAssetLegCandidateIds = restoredEditedAssetLegs
        userEditedCreditLegCandidateIds = restoredEditedCreditLegs
        draftDirtyCandidateIds = snapshot.dirtyDrafts.keys
        val restoredOverrides = LinkedHashMap<ImportCandidateId, Boolean>()
        selectionEditVersions.clear()
        selectionDirtyCandidateIds = emptySet()
        snapshot.localSelectionOverrides.forEach { (candidateId, selection) ->
            restoredOverrides[candidateId] = selection.selected
            selectionEditVersions[candidateId] = selection.editVersion
            if (selection.dirty) {
                selectionDirtyCandidateIds = selectionDirtyCandidateIds + candidateId
            }
        }
        previewSelectionOverrides = restoredOverrides
        selectedCandidateIds =
            restoredOverrides
                .filterValues { it }
                .keys
                .toSet()
        // Never restore batchRunning=true (would strand the restored surface); the unknown item
        // itself keeps dispatch blocked until the user rechecks its authoritative result.
        batchRunning = false
    }

    /** Entry point for [DarkMineScreen]: a fresh controller loads, a restored one rehydrates first. */
    suspend fun startOrRestore() {
        val pending = pendingRestoreSnapshot
        pendingRestoreSnapshot = null
        if (pending == null) {
            load()
        } else {
            restoreAfterRecreation(pending)
        }
    }

    /**
     * Rehydrates the restored step/session/filters from [snapshot] and then reads the session's
     * candidates, saved decision drafts and explicit selection overrides back from the DB ports.
     * A lost session is reported as an empty preview instead of silently fabricating rows.
     */
    suspend fun restoreAfterRecreation(snapshot: DarkMineSavedState) {
        pendingRestoreSnapshot = null
        val token = ++restoreGeneration
        applySavedStateFields(snapshot)
        previewLoading = false
        loadFormats()
        if (token != restoreGeneration) return
        val ref = activeSessionInputRef?.takeIf { it.isNotBlank() }
        val format = activeSessionFormatId?.takeIf { it.isNotBlank() }
        if (ref == null || format == null) {
            step =
                when (snapshot.step) {
                    DarkMineStep.READABLE_EXPORT -> DarkMineStep.READABLE_EXPORT
                    DarkMineStep.BACKUP_RESTORE -> DarkMineStep.BACKUP_RESTORE
                    DarkMineStep.CATEGORY_MANAGEMENT -> DarkMineStep.CATEGORY_MANAGEMENT
                    DarkMineStep.TAG_MERCHANT_MANAGER -> DarkMineStep.TAG_MERCHANT_MANAGER
                    DarkMineStep.IMPORT_SESSION_MANAGEMENT -> DarkMineStep.IMPORT_SESSION_MANAGEMENT
                    else -> DarkMineStep.ENTRY
                }
            if (step == DarkMineStep.ENTRY) loadPending()
            return
        }
        loadAccountLinksForSession(ref, autoAdvance = false, expectedRestoreToken = token)
        if (token != restoreGeneration) return
        val snapshotDefault = snapshot.unlinkedDefaultAccountId
        val activeDefault =
            snapshotDefault?.takeIf { id ->
                darkActiveAssetAccounts(accountLinkAccounts).any { it.accountId == id }
            }
        unlinkedDefaultAccountId = activeDefault
        unlinkedDefaultUserEdited = snapshotDefault != null
        when (snapshot.step) {
            DarkMineStep.ACCOUNT_LINK -> step = DarkMineStep.ACCOUNT_LINK
            DarkMineStep.PREVIEW -> {
                step = DarkMineStep.PREVIEW
                previewLoading = true
                pendingError = null
                previewNotice = null
                val loaded = enterPreviewInternal(keepLoading = true, restoreToken = token, loadRefundOptions = false)
                if (!loaded || token != restoreGeneration) {
                    if (token == restoreGeneration) previewLoading = false
                    return
                }
                restorePersistedPreviewState(ref, token)
                if (token != restoreGeneration) return
                previewLoading = false
                loadRefundOriginalOptionsIfNeeded()
            }
            DarkMineStep.READABLE_EXPORT -> step = DarkMineStep.READABLE_EXPORT
            DarkMineStep.BACKUP_RESTORE -> step = DarkMineStep.BACKUP_RESTORE
            DarkMineStep.CATEGORY_MANAGEMENT -> step = DarkMineStep.CATEGORY_MANAGEMENT
            DarkMineStep.TAG_MERCHANT_MANAGER -> step = DarkMineStep.TAG_MERCHANT_MANAGER
            DarkMineStep.IMPORT_SESSION_MANAGEMENT -> step = DarkMineStep.IMPORT_SESSION_MANAGEMENT
            DarkMineStep.ENTRY -> {
                step = DarkMineStep.ENTRY
                loadPending()
            }
        }
    }

    private suspend fun restorePersistedPreviewState(
        sessionInputRef: String,
        restoreToken: Long,
    ) {
        val currentGateway = gateway ?: return
        if (pendingItems.isEmpty()) return
        val restoredDrafts =
            try {
                currentGateway.loadSavedDecisionDrafts(sessionInputRef, pendingItems)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                emptyMap()
            }
        if (restoreToken != restoreGeneration) return
        if (restoredDrafts.isNotEmpty()) applyRestoredDrafts(restoredDrafts)
        val overrides =
            try {
                currentGateway.loadSessionSelectionOverrides(sessionInputRef, pendingItems)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                emptyMap()
            }
        if (restoreToken != restoreGeneration) return
        if (overrides.isNotEmpty()) applyRestoredSelectionOverrides(overrides)
    }

    private fun applyRestoredDrafts(restoredDrafts: Map<ImportCandidateId, DarkImportConfirmDecision>) {
        val updated = LinkedHashMap(drafts)
        val editedSlots = LinkedHashMap(userEditedAccountSlots)
        val editedCategories = userEditedCategoryCandidateIds.toMutableSet()
        val editedOriginals = userEditedOriginalTransactionCandidateIds.toMutableSet()
        val editedAssetLegs = userEditedAssetLegCandidateIds.toMutableSet()
        val editedCreditLegs = userEditedCreditLegCandidateIds.toMutableSet()
        for ((candidateId, restored) in restoredDrafts) {
            if (candidateId in draftDirtyCandidateIds) continue
            val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: continue
            // Compare against the UNMERGED prefill baseline so a persisted draft that already
            // became part of item.defaultDecision still marks its manual edits explicitly.
            val base = item.baseDefaultDecision ?: item.defaultDecision
            val restoredEditedSlots =
                DarkImportAccountSlot.entries
                    .filter { slot ->
                        val restoredId = restored.accountIdFor(slot)
                        restoredId != null && restoredId != base.accountIdFor(slot)
                    }.toSet()
            if (restoredEditedSlots.isNotEmpty()) {
                editedSlots[candidateId] = editedSlots[candidateId].orEmpty() + restoredEditedSlots
            }
            if (restored.categoryId != null && restored.categoryId != base.categoryId) {
                editedCategories += candidateId
            }
            if (restored.originalTransactionId != base.originalTransactionId) {
                editedOriginals += candidateId
            }
            if (restored.assetLegAmountText != base.assetLegAmountText || restored.assetLegMinor != base.assetLegMinor) {
                editedAssetLegs += candidateId
            }
            if (restored.creditLegAmountText != base.creditLegAmountText || restored.creditLegMinor != base.creditLegMinor) {
                editedCreditLegs += candidateId
            }
            val legPrecision =
                targetLegPrecisionFor(
                    row = item.row,
                    decision = restored,
                    accounts = accounts,
                )
            updated[candidateId] =
                mergePreviewDraft(
                    defaultDecision = item.defaultDecision,
                    existing = restored,
                    editedSlots = editedSlots[candidateId].orEmpty(),
                    editedCategory = candidateId in editedCategories,
                    editedOriginalTransaction = candidateId in editedOriginals,
                    editedAssetLeg = candidateId in editedAssetLegs,
                    editedCreditLeg = candidateId in editedCreditLegs,
                    legPrecision = legPrecision,
                )
        }
        drafts = updated
        userEditedAccountSlots = editedSlots
        userEditedCategoryCandidateIds = editedCategories
        userEditedOriginalTransactionCandidateIds = editedOriginals
        userEditedAssetLegCandidateIds = editedAssetLegs
        userEditedCreditLegCandidateIds = editedCreditLegs
    }

    private fun applyRestoredSelectionOverrides(overrides: Map<ImportCandidateId, Boolean>) {
        var updated = selectedCandidateIds
        val local = LinkedHashMap(previewSelectionOverrides)
        for ((candidateId, selected) in overrides) {
            if (previewSelectionOverrides.containsKey(candidateId)) continue
            val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: continue
            local[candidateId] = selected
            updated =
                if (selected && previewItemSelectableUnderStaticFilters(item)) {
                    updated + candidateId
                } else {
                    updated - candidateId
                }
        }
        previewSelectionOverrides = local
        selectedCandidateIds = updated
    }

    private suspend fun loadRefundOriginalOptionsIfNeeded(force: Boolean = false) {
        if (refundOriginalOptionsLoading) return
        if (!force && (refundOriginalOptions.isNotEmpty() || refundOriginalOptionsError != null)) return
        val hasRefund =
            pendingItems.any { item ->
                item.row.candidateKind == "credit_expense" && item.row.paymentProfileVariant == "credit_expense_refund"
            }
        if (!hasRefund) return
        val currentGateway = gateway ?: return
        refundOriginalOptionsLoading = true
        refundOriginalOptionsError = null
        val result =
            try {
                currentGateway.loadRefundOriginalOptionsResult()
            } catch (cancelled: CancellationException) {
                refundOriginalOptionsLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE)
            }
        refundOriginalOptionsLoading = false
        when (result) {
            is DarkImportRefundOptionsResult.Loaded -> {
                refundOriginalOptionsError = null
                if (result.options.isNotEmpty() || refundOriginalOptions.isEmpty()) {
                    refundOriginalOptions = result.options
                }
            }
            is DarkImportRefundOptionsResult.Unavailable -> {
                refundOriginalOptionsError = result.message
            }
        }
    }

    suspend fun retryRefundOriginalOptions() {
        refundOriginalOptionsError = null
        loadRefundOriginalOptionsIfNeeded(force = true)
    }

    private fun invalidateRestore() {
        restoreGeneration += 1
        previewLoading = false
        if (accountLinksLoadingOwner != null && accountLinksLoadingOwner != restoreGeneration) {
            accountLinksLoading = false
            accountLinksLoadingOwner = null
        }
    }

    fun goBackStep(): Boolean {
        invalidateRestore()
        return when (step) {
            DarkMineStep.ENTRY -> false
            DarkMineStep.ACCOUNT_LINK -> {
                resetToEntry()
                true
            }
            DarkMineStep.PREVIEW -> {
                if (accountLinks.isNotEmpty() || unlinkedRowCount > 0) {
                    step = DarkMineStep.ACCOUNT_LINK
                } else {
                    resetToEntry()
                }
                true
            }
            DarkMineStep.BACKUP_RESTORE -> {
                resetToEntry()
                true
            }
            DarkMineStep.READABLE_EXPORT -> {
                resetToEntry()
                true
            }
            DarkMineStep.CATEGORY_MANAGEMENT -> {
                resetToEntry()
                true
            }
            DarkMineStep.TAG_MERCHANT_MANAGER -> {
                resetToEntry()
                true
            }
            DarkMineStep.IMPORT_SESSION_MANAGEMENT -> {
                resetToEntry()
                true
            }
        }
    }

    val templateDownloadAvailable: Boolean
        get() = gateway?.templateDownloadAvailable == true

    var templateDownloadMessage by mutableStateOf<String?>(null)
        private set

    var templateDownloadIsError by mutableStateOf(false)
        private set

    var templateDownloadRunning by mutableStateOf(false)
        private set

    fun launchTemplateDownload() {
        val active = gateway ?: return
        if (!active.templateDownloadAvailable || templateDownloadRunning) return
        templateDownloadMessage = null
        templateDownloadIsError = false
        // Set running before launch: a synchronous callback may already settle the download and
        // clear this flag, so a later `true` return must never set it back to true.
        templateDownloadRunning = true
        val launched =
            try {
                active.launchTemplateDownload()
            } catch (cancelled: CancellationException) {
                templateDownloadRunning = false
                throw cancelled
            } catch (_: Exception) {
                false
            }
        if (!launched) {
            templateDownloadRunning = false
            templateDownloadMessage = "暂时无法保存导入模板，请稍后再试"
            templateDownloadIsError = true
        }
    }

    fun handleTemplateDownloadResult(result: ImportTemplateDownloadResult) {
        templateDownloadRunning = false
        when (result) {
            is ImportTemplateDownloadResult.Succeeded -> {
                templateDownloadMessage = "导入模板已保存（${result.bytes} 字节）"
                templateDownloadIsError = false
            }
            ImportTemplateDownloadResult.Cancelled -> {
                templateDownloadMessage = "已取消保存导入模板"
                templateDownloadIsError = false
            }
            ImportTemplateDownloadResult.WriteFailed -> {
                templateDownloadMessage = "导入模板写入失败，请重试"
                templateDownloadIsError = true
            }
        }
    }

    fun noteTemplateDownloadInterrupted() {
        templateDownloadRunning = false
        templateDownloadMessage = DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE
        templateDownloadIsError = false
    }

    fun restoreEntryBlockMessage(): String? =
        when {
            shellRestoreBlockKind == DarkShellRestoreBlockKind.UNKNOWN ->
                DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
            shellRestoreBlockKind == DarkShellRestoreBlockKind.DRAFT ->
                DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE
            shellRestoreBlockKind == DarkShellRestoreBlockKind.BUSY ->
                DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
            isFormalCommitHandoffActive ||
                sessionSwitchPending ||
                tagMerchantBusy ||
                backupRestoreBusy ||
                backupRestoreConfirming ||
                backupRestoreTerminal ||
                routeReplacementBusy ||
                routeReplacementUnresolved ->
                DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
            sessionUndoUnknown -> DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
            sessionUndoBusy -> DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
            hasUnknownCommitState -> DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
            hasUnsavedDraftChanges -> DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE
            else -> null
        }

    fun openBackupRestore(): Boolean {
        val blocked = restoreEntryBlockMessage()
        if (blocked != null) {
            importMessage = blocked
            return false
        }
        importMessage = null
        invalidateRestore()
        step = DarkMineStep.BACKUP_RESTORE
        return true
    }

    fun closeBackupRestore(backupRestoreController: DarkBackupRestoreController? = null) {
        backupRestoreController?.clearOnClose()
        invalidateRestore()
        resetToEntry()
    }

    fun openReadableExport() {
        invalidateRestore()
        step = DarkMineStep.READABLE_EXPORT
    }

    fun closeReadableExport() {
        invalidateRestore()
        resetToEntry()
    }

    fun openCategoryManagement() {
        invalidateRestore()
        step = DarkMineStep.CATEGORY_MANAGEMENT
    }

    fun closeCategoryManagement() {
        invalidateRestore()
        resetToEntry()
    }

    private fun rejectManagementTransition(): Boolean {
        if (!hasActiveProtectedOperation) return false
        importMessage = DARK_MINE_MANAGEMENT_BLOCKED_MESSAGE
        return true
    }

    fun openTagMerchantManager() {
        if (rejectManagementTransition()) return
        invalidateRestore()
        step = DarkMineStep.TAG_MERCHANT_MANAGER
    }

    fun closeTagMerchantManager() {
        if (rejectManagementTransition()) return
        invalidateRestore()
        resetToEntry()
    }

    fun openImportSessionManagement() {
        if (rejectManagementTransition()) return
        invalidateRestore()
        step = DarkMineStep.IMPORT_SESSION_MANAGEMENT
    }

    fun closeImportSessionManagement() {
        if (rejectManagementTransition()) return
        invalidateRestore()
        resetToEntry()
    }

    /** True only when a stashed late intake can now switch safely without destroying a panel. */
    fun canApplyPendingCompletedImport(): Boolean {
        if (pendingCompletedImport == null) return false
        val onMainImportStep =
            step == DarkMineStep.ENTRY || step == DarkMineStep.ACCOUNT_LINK || step == DarkMineStep.PREVIEW
        return onMainImportStep && !hasActiveProtectedOperation
    }

    /** Applies a stashed late intake completion once the panel closed and protected work finished. */
    suspend fun consumePendingCompletedImportIfReady(): Boolean {
        val pending = pendingCompletedImport ?: return false
        if (!canApplyPendingCompletedImport()) return false
        pendingCompletedImport = null
        intakeSelfEntryPrefills = pending.selfEntryPrefills
        intakeRejectedLines = pending.rejectedLines
        intakeRejectedCount = pending.rejectedCount
        changeImportSession(pending.sessionInputRef, pending.formatId)
        return true
    }

    private fun resetToEntry() {
        step = DarkMineStep.ENTRY
        linkMessage = null
    }

    private fun resetImportSessionState(preserveUnknown: Boolean = false) {
        if (!preserveUnknown) resolvedUnknownCandidateIds.clear()
        val preservedUnknownRequests = if (preserveUnknown) unknownRequests else emptyMap()
        val preservedUnknownRouteRequests = if (preserveUnknown) unknownRouteRequests else emptyMap()
        val preservedBatchUnknownItem = if (preserveUnknown) batchUnknownItem else null
        val preservedBatchConfirmedAt = if (preserveUnknown && batchUnknownItem != null) batchConfirmedAt else null
        val preservedBatchResults = if (preserveUnknown && batchUnknownItem != null) batchResults else emptyList()
        invalidateRestore()
        pendingItems = emptyList()
        drafts = emptyMap()
        intakeSelfEntryPrefills = emptyMap()
        nextAfterCandidateId = null
        pendingError = null
        pendingSessionInputRef = null
        intakeRejectedLines = emptyList()
        intakeRejectedCount = 0
        unknownRequests = preservedUnknownRequests
        unknownRouteRequests = preservedUnknownRouteRequests
        itemMessages = emptyMap()
        confirmBusyIds = emptySet()
        ignoreBusyIds = emptySet()
        recheckBusyIds = emptySet()
        accountLinks = emptyList()
        accountLinkSelections = emptyMap()
        accountLinkAccounts = emptyList()
        unlinkedDefaultAccountId = null
        unlinkedRowCount = 0
        accountLinksError = null
        linkMessage = null
        linkBusyKeys = emptySet()
        linkCreateSuccessVersions = emptyMap()
        unlinkedCreateSuccessVersion = 0
        unlinkedAccountCreateBusy = false
        selectedCandidateIds = emptySet()
        previewSelectionOverrides = emptyMap()
        selectionEditVersions.clear()
        selectionPersistLocks.clear()
        selectionDirtyCandidateIds = emptySet()
        userEditedCategoryCandidateIds = emptySet()
        userEditedAccountSlots = emptyMap()
        userEditedOriginalTransactionCandidateIds = emptySet()
        userEditedAssetLegCandidateIds = emptySet()
        userEditedCreditLegCandidateIds = emptySet()
        draftEditVersions.clear()
        draftPersistLocks.clear()
        draftDirtyCandidateIds = emptySet()
        fallbackCategoryIds = emptySet()
        filterUnbooked = false
        filterUnlinkedAccounts = false
        filterUnselected = false
        filterOnlyExpenseAndIncome = true
        batchResults = preservedBatchResults
        batchConfirmedAt = preservedBatchConfirmedAt
        batchLatestConfirmedMonth = null
        pendingBatchItems = emptyList()
        batchUnknownItem = preservedBatchUnknownItem
        batchMessage = null
        batchRunning = false
        batchProgressDone = 0
        batchProgressTotal = 0
        previewNotice = null
        recheckingUnknown = false
        unlinkedDefaultUserEdited = false
        confirmedMonths.clear()
        refundOriginalOptions = emptyList()
        refundOriginalOptionsLoading = false
        refundOriginalOptionsError = null
        activeSessionInputRef = null
        activeSessionFormatId = null
        pendingCompletedImport = null
    }

    suspend fun beginImportSession(
        sessionInputRef: String,
        formatId: String,
    ) {
        if (noteLeaveConflictIfPending()) return
        if (isFormalCommitHandoffActive || sessionSwitchPending) {
            previewNotice = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
            if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
            return
        }
        changeImportSession(sessionInputRef, formatId)
    }

    private suspend fun changeImportSession(
        sessionInputRef: String,
        formatId: String,
    ) {
        if (sessionSwitchPending) return
        pendingCompletedImport = null
        sessionSwitchPending = true
        try {
            val sessionChanged =
                activeSessionInputRef != sessionInputRef || activeSessionFormatId != formatId
            if (sessionChanged) {
                if (hasUnsavedDraftChanges && !flushPendingChanges()) {
                    val message =
                        if (draftDirtyCandidateIds.isNotEmpty()) {
                            DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                        } else {
                            DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                        }
                    previewNotice = message
                    if (step == DarkMineStep.ENTRY) importMessage = message
                    return
                }
                invalidateRestore()
                // Manual edits belong to the previous import session only; returning to an earlier
                // wizard step within the SAME session still preserves them.
                userEditedAccountSlots = emptyMap()
                userEditedCategoryCandidateIds = emptySet()
                userEditedOriginalTransactionCandidateIds = emptySet()
                userEditedAssetLegCandidateIds = emptySet()
                userEditedCreditLegCandidateIds = emptySet()
                previewSelectionOverrides = emptyMap()
                selectionEditVersions.clear()
                selectionPersistLocks.clear()
                selectionDirtyCandidateIds = emptySet()
            }
            activeSessionInputRef = sessionInputRef
            activeSessionFormatId = formatId
            pendingSessionInputRef = sessionInputRef
            batchProgressDone = 0
            batchProgressTotal = 0
            step = DarkMineStep.ACCOUNT_LINK
            loadAccountLinksForSession(sessionInputRef, autoAdvance = true)
        } finally {
            sessionSwitchPending = false
        }
    }

    suspend fun retryAccountLinks() {
        val ref = activeSessionInputRef ?: return
        loadAccountLinksForSession(ref, autoAdvance = true)
    }

    private suspend fun loadAccountLinksForSession(
        sessionInputRef: String,
        autoAdvance: Boolean,
        expectedRestoreToken: Long? = null,
    ) {
        val owner = expectedRestoreToken ?: restoreGeneration
        accountLinksLoadingOwner = owner
        accountLinksLoading = true
        accountLinksError = null
        linkMessage = null
        val currentGateway = gateway
        val result =
            if (currentGateway == null) {
                DarkImportAccountLinksResult.Loaded(emptyList(), emptyList(), 0)
            } else {
                try {
                    currentGateway.loadAccountLinks(sessionInputRef)
                } catch (cancelled: CancellationException) {
                    endAccountLinksLoading(owner)
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportAccountLinksResult.Unavailable("账户关联读取失败，请稍后再试")
                }
            }
        if (owner != restoreGeneration) {
            endAccountLinksLoading(owner)
            return
        }
        endAccountLinksLoading(owner)
        when (result) {
            is DarkImportAccountLinksResult.Loaded -> {
                accountLinks = result.links
                accountLinkAccounts = result.accounts
                unlinkedRowCount = result.unlinkedRowCount
                accountLinkSelections = autoPreselectAccountLinks(result.links, result.accounts)
                unlinkedDefaultUserEdited = false
                updateUnlinkedDefaultAccount()
                if (autoAdvance && result.links.isEmpty() && result.unlinkedRowCount == 0) {
                    enterPreview()
                }
            }
            is DarkImportAccountLinksResult.Unavailable -> {
                accountLinksError = result.message
            }
        }
    }

    private fun endAccountLinksLoading(owner: Long) {
        if (accountLinksLoadingOwner == owner) {
            accountLinksLoading = false
            accountLinksLoadingOwner = null
        }
    }

    private fun autoPreselectAccountLinks(
        links: List<DarkImportAccountLink>,
        accounts: List<DarkImportAccountOption>,
    ): Map<String, AccountId> {
        val selections = LinkedHashMap<String, AccountId>()
        for (link in links) {
            if (link.isLinked) continue
            val match =
                accounts.firstOrNull { account ->
                    account.active && account.label.trim() == link.label.trim()
                } ?: continue
            selections[link.accountLinkKey] = match.accountId
        }
        return selections
    }

    private fun updateUnlinkedDefaultAccount() {
        val activeAssets = darkActiveAssetAccounts(accountLinkAccounts)
        val current = unlinkedDefaultAccountId
        if (unlinkedDefaultUserEdited && current != null && activeAssets.any { it.accountId == current }) return
        val boundIds =
            accountLinks
                .mapNotNull { link -> accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId }
                .filter { id -> activeAssets.any { it.accountId == id } }
                .distinct()
        unlinkedDefaultAccountId =
            darkPlatformDefaultAssetAccount(
                formatId = activeSessionFormatId,
                accounts = accountLinkAccounts,
                sessionBoundAssetAccountIds = boundIds,
            )
    }

    fun selectUnlinkedDefaultAccount(accountId: AccountId) {
        val valid = darkActiveAssetAccounts(accountLinkAccounts).any { it.accountId == accountId }
        if (!valid) return
        unlinkedDefaultAccountId = accountId
        unlinkedDefaultUserEdited = true
    }

    fun accountLinkSelectedId(accountLinkKey: String): AccountId? =
        accountLinks.firstOrNull { it.accountLinkKey == accountLinkKey }?.let { link ->
            accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId
        } ?: accountLinkSelections[accountLinkKey]

    suspend fun enterPreview() {
        invalidateRestore()
        enterPreviewInternal(keepLoading = false, restoreToken = null, loadRefundOptions = true)
    }

    private suspend fun enterPreviewInternal(
        keepLoading: Boolean,
        restoreToken: Long?,
        loadRefundOptions: Boolean,
    ): Boolean {
        val ref = activeSessionInputRef ?: return false
        val format = activeSessionFormatId ?: return false
        step = DarkMineStep.PREVIEW
        previewLoading = true
        pendingError = null
        previewNotice = null
        val currentGateway = gateway
        val result =
            if (currentGateway == null) {
                DarkImportPreviewResult.Unavailable("当前版本暂不支持导入账单")
            } else {
                try {
                    currentGateway.loadPreviewSession(ref, format, unlinkedDefaultAccountId)
                } catch (cancelled: CancellationException) {
                    if (restoreToken == null || restoreToken == restoreGeneration) previewLoading = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
                }
            }
        if (restoreToken != null && restoreToken != restoreGeneration) return false
        if (!keepLoading) previewLoading = false
        return when (result) {
            is DarkImportPreviewResult.Loaded -> {
                val session = result.session
                pendingSessionInputRef = ref
                pendingItems = session.items
                accounts = session.accounts
                expenseCategories = session.expenseCategories
                incomeCategories = session.incomeCategories
                nextAfterCandidateId = session.nextAfterCandidateId
                fallbackCategoryIds = session.fallbackCategoryIds
                pendingError = null
                val defaults =
                    session.items.associate { item ->
                        val base = item.defaultDecision
                        val prefill = intakeSelfEntryPrefills[item.candidateId]
                        item.candidateId to
                            if (prefill == null) {
                                base
                            } else {
                                base.copy(
                                    categoryId = prefill.categoryId ?: base.categoryId,
                                    fundingAccountId = prefill.fundingAccountId ?: base.fundingAccountId,
                                    fromAccountId = prefill.fromAccountId ?: base.fromAccountId,
                                    toAccountId = prefill.toAccountId ?: base.toAccountId,
                                )
                            }
                    }
                val existingDrafts = drafts
                val mergedDrafts = LinkedHashMap(existingDrafts)
                for ((candidateId, defaultDecision) in defaults) {
                    val item = session.items.firstOrNull { it.candidateId == candidateId }
                    val existing = existingDrafts[candidateId]
                    val legPrecision =
                        item?.let { targetLegPrecisionFor(it.row, existing ?: defaultDecision, session.accounts) }
                            ?: DARK_IMPORT_DEFAULT_AMOUNT_PRECISION
                    mergedDrafts[candidateId] =
                        mergePreviewDraft(
                            defaultDecision = defaultDecision,
                            existing = existing,
                            editedSlots = userEditedAccountSlots[candidateId].orEmpty(),
                            editedCategory = candidateId in userEditedCategoryCandidateIds,
                            editedOriginalTransaction = candidateId in userEditedOriginalTransactionCandidateIds,
                            editedAssetLeg = candidateId in userEditedAssetLegCandidateIds,
                            editedCreditLeg = candidateId in userEditedCreditLegCandidateIds,
                            legPrecision = legPrecision,
                        )
                }
                drafts = mergedDrafts
                selectedCandidateIds =
                    session.items
                        .filter { item ->
                            if (!previewItemSelectableUnderStaticFilters(item)) {
                                return@filter false
                            }
                            val localOverride = previewSelectionOverrides[item.candidateId]
                            val sessionOverride = item.row.sessionSelectedOverride
                            when {
                                localOverride != null -> localOverride
                                sessionOverride == false -> false
                                sessionOverride == true -> true
                                else -> {
                                    val selectedByDefault =
                                        importReviewRowSelectedByDefault(item.row, onlyExpenseAndIncome = filterOnlyExpenseAndIncome)
                                    val repairSelected =
                                        item.needsRoutePreAppend && darkPendingCandidateReady(item, item.defaultDecision, session.accounts)
                                    selectedByDefault || repairSelected
                                }
                            }
                        }.map { it.candidateId }
                        .toSet()
                itemMessages = emptyMap()
                if (loadRefundOptions) loadRefundOriginalOptionsIfNeeded()
                true
            }
            is DarkImportPreviewResult.Unavailable -> {
                pendingError = result.message
                false
            }
        }
    }

    suspend fun selectAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        val currentGateway = gateway ?: return
        val format = activeSessionFormatId ?: return
        if (accountLinkKey in linkBusyKeys) return
        linkBusyKeys = linkBusyKeys + accountLinkKey
        linkMessage = null
        val result =
            try {
                linkMessageTarget = null
                currentGateway.saveAccountLink(format, accountLinkKey, accountId)
            } catch (cancelled: CancellationException) {
                linkBusyKeys = linkBusyKeys - accountLinkKey
                throw cancelled
            } catch (failure: Exception) {
                DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
            }
        linkBusyKeys = linkBusyKeys - accountLinkKey
        when (result) {
            is DarkImportLinkWriteResult.Saved -> {
                accountLinkSelections = accountLinkSelections + (accountLinkKey to result.accountId)
                updateAccountLink(accountLinkKey, result.accountId)
                refreshAccountLinksQuietly()
            }
            is DarkImportLinkWriteResult.Failed -> linkMessage = result.message
        }
    }

    suspend fun createAndLinkAccount(
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ) {
        val currentGateway = gateway ?: return
        val format = activeSessionFormatId ?: return
        if (accountLinkKey in linkBusyKeys) return
        linkBusyKeys = linkBusyKeys + accountLinkKey
        linkMessage = null
        val result =
            try {
                linkMessageTarget = null
                currentGateway.createAndLinkAccount(format, accountLinkKey, name, kind).also { writeResult ->
                    if (writeResult is DarkImportLinkWriteResult.Failed) {
                        linkMessageTarget = DarkInlineCreateErrorTarget.AccountLink(accountLinkKey)
                    }
                    if (writeResult is DarkImportLinkWriteResult.Saved) {
                        linkCreateSuccessVersions =
                            linkCreateSuccessVersions + (accountLinkKey to ((linkCreateSuccessVersions[accountLinkKey] ?: 0) + 1))
                    }
                }
            } catch (cancelled: CancellationException) {
                linkBusyKeys = linkBusyKeys - accountLinkKey
                throw cancelled
            } catch (failure: Exception) {
                linkMessageTarget = DarkInlineCreateErrorTarget.AccountLink(accountLinkKey)
                DarkImportLinkWriteResult.Failed(DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE)
            }
        linkBusyKeys = linkBusyKeys - accountLinkKey
        when (result) {
            is DarkImportLinkWriteResult.Saved -> {
                accountLinkSelections = accountLinkSelections + (accountLinkKey to result.accountId)
                updateAccountLink(accountLinkKey, result.accountId)
                refreshAccountLinksQuietly()
            }
            is DarkImportLinkWriteResult.Failed -> linkMessage = result.message
        }
    }

    suspend fun createUnlinkedDefaultAccount(
        name: String,
        kind: AccountKind = AccountKind.ASSET,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            setLinkMessage("请填写账户名称", DarkInlineCreateErrorTarget.UnlinkedDefault)
            return
        }
        val duplicate =
            accountLinkAccounts.any { it.kind == kind && it.label.trim() == trimmed } ||
                accounts.any { it.kind == kind && it.label.trim() == trimmed }
        if (duplicate) {
            setLinkMessage("已有同名账户", DarkInlineCreateErrorTarget.UnlinkedDefault)
            return
        }
        val currentRead =
            readGateway
                ?: run {
                    setLinkMessage("当前版本暂不支持新建账户", DarkInlineCreateErrorTarget.UnlinkedDefault)
                    return
                }
        if (unlinkedAccountCreateBusy) return
        unlinkedAccountCreateBusy = true
        linkMessage = null
        val result =
            try {
                currentRead.createAccount(kind, trimmed)
            } catch (cancelled: CancellationException) {
                unlinkedAccountCreateBusy = false
                throw cancelled
            } catch (failure: Exception) {
                DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
            }
        unlinkedAccountCreateBusy = false
        when (result) {
            is DarkCreateAccountResult.Created -> {
                val option =
                    DarkImportAccountOption(
                        accountId = result.accountId,
                        label = result.label.trim().ifEmpty { trimmed },
                        kind = kind,
                        active = true,
                    )
                accountLinkAccounts = mergeAccountOption(accountLinkAccounts, option)
                accounts = mergeAccountOption(accounts, option)
                accountLinksError = null
                linkMessage = null
                if (kind == AccountKind.ASSET) {
                    unlinkedDefaultAccountId = result.accountId
                    unlinkedDefaultUserEdited = true
                }
                unlinkedCreateSuccessVersion += 1
                onCatalogChanged()
            }
            is DarkCreateAccountResult.Failed ->
                setLinkMessage(result.message, DarkInlineCreateErrorTarget.UnlinkedDefault)
        }
    }

    private fun mergeAccountOption(
        current: List<DarkImportAccountOption>,
        option: DarkImportAccountOption,
    ): List<DarkImportAccountOption> =
        if (current.any { it.accountId == option.accountId }) {
            current.map { existing -> if (existing.accountId == option.accountId) option else existing }
        } else {
            current + option
        }

    private fun updateAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        val option = accountLinkAccounts.firstOrNull { it.accountId == accountId }
        accountLinks =
            accountLinks.map { link ->
                if (link.accountLinkKey != accountLinkKey) {
                    link
                } else {
                    val status =
                        when {
                            option == null -> DarkImportAccountLinkStatus.MISSING
                            !option.active -> DarkImportAccountLinkStatus.INACTIVE
                            else -> DarkImportAccountLinkStatus.LINKED
                        }
                    link.copy(mappedAccountId = accountId, status = status)
                }
            }
    }

    private suspend fun refreshAccountLinksQuietly() {
        val ref = activeSessionInputRef ?: return
        val currentGateway = gateway ?: return
        val result =
            try {
                currentGateway.loadAccountLinks(ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return
            }
        if (result is DarkImportAccountLinksResult.Loaded) {
            accountLinks = result.links
            accountLinkAccounts = result.accounts
            unlinkedRowCount = result.unlinkedRowCount
            val keys = result.links.map { it.accountLinkKey }.toSet()
            accountLinkSelections = accountLinkSelections.filterKeys { it in keys }
            updateUnlinkedDefaultAccount()
        }
    }

    suspend fun proceedToPreview() {
        if (unmappedCount > 0) {
            setLinkMessage("还有 $unmappedCount 个支付方式未关联账户")
            return
        }
        val currentGateway = gateway
        val format = activeSessionFormatId
        if (currentGateway != null && format != null) {
            val pendingSelections =
                accountLinks.filter { link ->
                    val selected = accountLinkSelections[link.accountLinkKey] ?: return@filter false
                    !(link.isLinked && link.mappedAccountId == selected)
                }
            for (link in pendingSelections) {
                val selected = accountLinkSelections[link.accountLinkKey] ?: continue
                linkBusyKeys = linkBusyKeys + link.accountLinkKey
                val result =
                    try {
                        currentGateway.saveAccountLink(format, link.accountLinkKey, selected)
                    } catch (cancelled: CancellationException) {
                        linkBusyKeys = linkBusyKeys - link.accountLinkKey
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
                    }
                linkBusyKeys = linkBusyKeys - link.accountLinkKey
                when (result) {
                    is DarkImportLinkWriteResult.Saved -> updateAccountLink(link.accountLinkKey, result.accountId)
                    is DarkImportLinkWriteResult.Failed -> {
                        setLinkMessage(result.message)
                        return
                    }
                }
            }
        }
        enterPreview()
    }

    fun togglePreviewSelection(candidateId: ImportCandidateId) {
        if (previewLoading || batchRunning) return
        val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: return
        if (!item.selectable) return
        val selecting = candidateId !in selectedCandidateIds
        if (selecting && !previewItemSelectableUnderStaticFilters(item)) return
        selectedCandidateIds =
            if (!selecting) {
                selectedCandidateIds - candidateId
            } else {
                selectedCandidateIds + candidateId
            }
        previewSelectionOverrides = previewSelectionOverrides + (candidateId to selecting)
        markSelectionEdited(candidateId)
    }

    fun selectAllPreview(selectAll: Boolean): DarkPreviewSelectionChange {
        if (previewLoading || batchRunning) return DarkPreviewSelectionChange(emptySet(), selectAll)
        if (!selectAll) {
            val changed = selectedCandidateIds
            selectedCandidateIds = emptySet()
            val overrides = LinkedHashMap(previewSelectionOverrides)
            changed.forEach { candidateId ->
                overrides[candidateId] = false
                markSelectionEdited(candidateId)
            }
            previewSelectionOverrides = overrides
            val change = DarkPreviewSelectionChange(changed, false)
            change.editVersions = changed.associateWith { selectionEditVersions[it] ?: 0L }
            return change
        }
        val targetIds = selectableVisibleItems.mapTo(linkedSetOf()) { it.candidateId }
        val changed = targetIds.filterTo(linkedSetOf()) { it !in selectedCandidateIds }
        selectedCandidateIds = selectedCandidateIds + targetIds
        val overrides = LinkedHashMap(previewSelectionOverrides)
        changed.forEach { candidateId ->
            overrides[candidateId] = true
            markSelectionEdited(candidateId)
        }
        previewSelectionOverrides = overrides
        val change = DarkPreviewSelectionChange(changed, true)
        change.editVersions = changed.associateWith { selectionEditVersions[it] ?: 0L }
        return change
    }

    private fun markSelectionEdited(candidateId: ImportCandidateId) {
        selectionEditVersions[candidateId] = (selectionEditVersions[candidateId] ?: 0L) + 1L
        selectionDirtyCandidateIds = selectionDirtyCandidateIds + candidateId
    }

    fun toggleFilterUnbooked() {
        if (batchRunning) return
        filterUnbooked = !filterUnbooked
        pruneSelectionToVisible()
    }

    fun toggleFilterUnlinkedAccounts() {
        if (batchRunning) return
        filterUnlinkedAccounts = !filterUnlinkedAccounts
        pruneSelectionToVisible()
    }

    fun toggleFilterUnselected() {
        if (batchRunning) return
        filterUnselected = !filterUnselected
    }

    fun toggleFilterOnlyExpenseAndIncome() {
        if (batchRunning) return
        filterOnlyExpenseAndIncome = !filterOnlyExpenseAndIncome
        pruneSelectionToVisible()
    }

    fun selectPreviewCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        if (previewLoading || batchRunning) return
        drafts = drafts + (candidateId to decisionFor(candidateId).copy(categoryId = categoryId))
        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds + candidateId
        markDecisionEdited(candidateId)
        clearItemMessage(candidateId)
    }

    fun selectPreviewAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) {
        if (previewLoading || batchRunning) return
        selectAccount(candidateId, slot, accountId)
    }

    /** Updates the linked original transaction of a credit refund candidate and syncs its draft. */
    fun selectOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        if (previewLoading || batchRunning) return
        val next =
            decisionFor(candidateId).copy(
                originalTransactionId = darkOriginalTransactionIdFromText(text),
            )
        drafts = drafts + (candidateId to next)
        // Mark even an explicit clear so mergePreviewDraft never revives an old default link.
        userEditedOriginalTransactionCandidateIds = userEditedOriginalTransactionCandidateIds + candidateId
        markDecisionEdited(candidateId)
        clearItemMessage(candidateId)
    }

    fun selectPreviewOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        selectOriginalTransaction(candidateId, text)
    }

    /** Updates the asset leg amount text and its exact parsed minor units in the draft. */
    fun updateAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        if (previewLoading || batchRunning) return
        val current = decisionFor(candidateId)
        val precision = legPrecisionFor(candidateId, current)
        val parsed = if (text.isBlank()) null else darkParseExactMinorAmount(text, precision)
        val next =
            current.copy(
                assetLegAmountText = text,
                assetLegMinor = parsed,
            )
        drafts = drafts + (candidateId to next)
        userEditedAssetLegCandidateIds = userEditedAssetLegCandidateIds + candidateId
        markDecisionEdited(candidateId)
        clearItemMessage(candidateId)
    }

    /** Updates the credit leg amount text and its exact parsed minor units in the draft. */
    fun updateCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        if (previewLoading || batchRunning) return
        val current = decisionFor(candidateId)
        val precision = legPrecisionFor(candidateId, current)
        val parsed = if (text.isBlank()) null else darkParseExactMinorAmount(text, precision)
        val next =
            current.copy(
                creditLegAmountText = text,
                creditLegMinor = parsed,
            )
        drafts = drafts + (candidateId to next)
        userEditedCreditLegCandidateIds = userEditedCreditLegCandidateIds + candidateId
        markDecisionEdited(candidateId)
        clearItemMessage(candidateId)
    }

    private fun legPrecisionFor(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
    ): Int {
        val item =
            pendingItems.firstOrNull { it.candidateId == candidateId }
                ?: return DARK_IMPORT_DEFAULT_AMOUNT_PRECISION
        return targetLegPrecisionFor(item.row, decision, accounts)
    }

    fun updatePreviewAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        updateAssetLegAmount(candidateId, text)
    }

    fun updatePreviewCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        updateCreditLegAmount(candidateId, text)
    }

    private fun markDecisionEdited(candidateId: ImportCandidateId) {
        draftEditVersions[candidateId] = (draftEditVersions[candidateId] ?: 0L) + 1L
        draftDirtyCandidateIds = draftDirtyCandidateIds + candidateId
    }

    /**
     * M-04: resolves the candidate item for persistence from the current pending page, falling
     * back to the gateway lookup for a dirty row that paged out or was filtered from the DB list.
     */
    private suspend fun resolveItemForPersist(candidateId: ImportCandidateId): DarkImportCandidateItem? {
        pendingItems.firstOrNull { it.candidateId == candidateId }?.let { return it }
        val currentGateway = gateway ?: return null
        return try {
            currentGateway.loadCandidateForFlush(
                sessionInputRef = activeSessionInputRef ?: pendingSessionInputRef,
                formatId = activeSessionFormatId,
                candidateId = candidateId,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun persistDecisionDraft(candidateId: ImportCandidateId): Boolean {
        val currentGateway = gateway ?: return false
        val version = draftEditVersions[candidateId] ?: 0L
        val decision = decisionFor(candidateId)
        val mutex = draftPersistLocks.getOrPut(candidateId) { Mutex() }
        return mutex.withLock {
            if (version != (draftEditVersions[candidateId] ?: 0L)) return@withLock false
            val item = resolveItemForPersist(candidateId) ?: return@withLock false
            val saved =
                try {
                    currentGateway.saveDecisionDraft(item, decision)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            if (saved) {
                if (version == (draftEditVersions[candidateId] ?: 0L)) {
                    draftDirtyCandidateIds = draftDirtyCandidateIds - candidateId
                    true
                } else {
                    // A newer edit landed while the write was in flight; keep it dirty and report
                    // not-saved so dependent actions retry instead of dispatching stale data.
                    draftDirtyCandidateIds = draftDirtyCandidateIds + candidateId
                    false
                }
            } else {
                draftDirtyCandidateIds = draftDirtyCandidateIds + candidateId
                previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                false
            }
        }
    }

    suspend fun persistDecisionDrafts(candidateIds: Collection<ImportCandidateId>) {
        for (candidateId in candidateIds) {
            persistDecisionDraft(candidateId)
        }
    }

    suspend fun flushPendingDecisionDrafts(): Boolean {
        var allSaved = true
        for (candidateId in draftDirtyCandidateIds.toList()) {
            if (!persistDecisionDraft(candidateId)) allSaved = false
        }
        if (!allSaved) {
            previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
            if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
        } else {
            if (previewNotice == DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE) previewNotice = null
            if (importMessage == DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE) importMessage = null
        }
        return allSaved
    }

    suspend fun flushPendingChanges(): Boolean {
        val draftsSaved = flushPendingDecisionDrafts()
        val selectionSaved = flushPendingSelectionOverrides()
        return draftsSaved && selectionSaved
    }

    suspend fun persistSelectionOverride(
        candidateId: ImportCandidateId,
        selectedOverride: Boolean? = null,
    ): Boolean {
        val selected = selectedOverride ?: previewSelectionOverrides[candidateId] ?: (candidateId in selectedCandidateIds)
        val expectedVersion = selectionEditVersions[candidateId] ?: 0L
        return persistSelectionOverrideAtVersion(candidateId, selected, expectedVersion)
    }

    private suspend fun persistSelectionOverrideAtVersion(
        candidateId: ImportCandidateId,
        selected: Boolean,
        expectedVersion: Long,
    ): Boolean {
        val currentGateway = gateway ?: return false
        val mutex = selectionPersistLocks.getOrPut(candidateId) { Mutex() }
        return mutex.withLock {
            if (expectedVersion != (selectionEditVersions[candidateId] ?: 0L)) return@withLock false
            val item = resolveItemForPersist(candidateId) ?: return@withLock false
            val saved =
                try {
                    currentGateway.saveSessionSelectionOverride(item, selected)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            if (!saved) {
                previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
            } else if (expectedVersion == (selectionEditVersions[candidateId] ?: 0L)) {
                selectionDirtyCandidateIds = selectionDirtyCandidateIds - candidateId
            }
            saved
        }
    }

    suspend fun persistSelectionOverrides(
        candidateIds: Collection<ImportCandidateId>,
        selected: Boolean,
        expectedVersions: Map<ImportCandidateId, Long>? = null,
    ) {
        val versions = expectedVersions ?: candidateIds.associateWith { selectionEditVersions[it] ?: 0L }
        for (candidateId in candidateIds) {
            persistSelectionOverrideAtVersion(candidateId, selected, versions[candidateId] ?: 0L)
        }
    }

    private suspend fun flushPendingSelectionOverrides(): Boolean {
        val dirtyIds = selectionDirtyCandidateIds.toList()
        val versions = dirtyIds.associateWith { selectionEditVersions[it] ?: 0L }
        val selectedValues =
            dirtyIds.associateWith { candidateId ->
                previewSelectionOverrides[candidateId] ?: (candidateId in selectedCandidateIds)
            }
        var allSaved = true
        for (candidateId in dirtyIds) {
            if (!persistSelectionOverrideAtVersion(candidateId, selectedValues.getValue(candidateId), versions.getValue(candidateId))) {
                allSaved = false
            }
        }
        if (!allSaved) {
            previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
            if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
        } else {
            if (previewNotice == DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE) previewNotice = null
            if (importMessage == DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE) importMessage = null
        }
        return allSaved
    }

    suspend fun persistVisibleSelectionOverrides() {
        for (item in visiblePreviewItems) {
            persistSelectionOverride(item.candidateId)
        }
    }

    fun batchSelectPreviewAccount(accountId: AccountId): Set<ImportCandidateId> {
        if (previewLoading || batchRunning) return emptySet()
        val account = accounts.firstOrNull { it.accountId == accountId && it.active && it.kind != AccountKind.EXPENSE && it.kind != AccountKind.INCOME }
        if (account == null) {
            previewNotice = "请选择可用账户"
            return emptySet()
        }
        val switchable = visiblePreviewItems.filter { it.selectable }
        val selectedVisible = switchable.filter { it.candidateId in selectedCandidateIds }
        val targets =
            when {
                selectedVisible.isNotEmpty() -> selectedVisible
                filterUnselected -> switchable
                else -> emptyList()
            }
        if (targets.isEmpty()) {
            previewNotice = "请先选中要指定账户的明细"
            return emptySet()
        }
        val updated = LinkedHashMap(drafts)
        val editedSlots = LinkedHashMap(userEditedAccountSlots)
        val appliedIds = linkedSetOf<ImportCandidateId>()
        var applied = 0
        for (item in targets) {
            val slot = item.accountSlots.filter { it.accountKind == account.kind }.singleOrNull() ?: continue
            val current = updated[item.candidateId] ?: item.defaultDecision
            updated[item.candidateId] = current.withAccountSlot(slot, account.accountId)
            editedSlots[item.candidateId] = (editedSlots[item.candidateId] ?: emptySet()) + slot
            appliedIds += item.candidateId
            applied += 1
        }
        if (applied == 0) {
            previewNotice = "当前明细没有匹配「${account.label}」的指定位置"
            return emptySet()
        }
        drafts = updated
        userEditedAccountSlots = editedSlots
        appliedIds.forEach(::markDecisionEdited)
        if (appliedIds.isNotEmpty()) itemMessages = itemMessages - appliedIds
        previewNotice = "已为 $applied 笔明细指定「${account.label}」"
        return appliedIds
    }

    private fun previewItemMissingAccount(item: DarkImportCandidateItem): Boolean {
        val draft = decisionFor(item.candidateId).toImportDecisionDraft()
        return importCandidateMissingAccountSlots(item.row, draft).isNotEmpty()
    }

    suspend fun confirmBatch() {
        val currentGateway =
            gateway ?: run {
                batchMessage = "当前版本暂不支持确认入账"
                return
            }
        val ref = activeSessionInputRef ?: return
        val format = activeSessionFormatId ?: return
        if (noteLeaveConflictIfPending()) return
        if (previewLoading) return
        if (batchRunning || batchUnknownItem != null) return
        if (importing || sessionSwitchPending || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
        batchRunning = true
        try {
            val frozenSelected = selectedCandidateIds
            val frozenAllowedSelection =
                frozenSelected.filterTo(linkedSetOf()) { candidateId ->
                    pendingItems.firstOrNull { it.candidateId == candidateId }?.let(::previewItemSelectableUnderStaticFilters) == true
                }
            val frozenDraftVersions =
                frozenAllowedSelection.associateWith { draftEditVersions[it] ?: 0L }
            val frozenSelectionVersions =
                frozenAllowedSelection.associateWith { selectionEditVersions[it] ?: 0L }
            val flushed =
                if (draftDirtyCandidateIds.isNotEmpty()) flushPendingDecisionDrafts() else true
            if (!flushed) {
                batchMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                return
            }
            val selectionFlushed = flushPendingSelectionOverrides()
            if (!selectionFlushed) {
                batchMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                return
            }
            val snapshotChanged =
                activeSessionInputRef != ref ||
                    activeSessionFormatId != format ||
                    selectedCandidateIds != frozenSelected ||
                    frozenAllowedSelection.any { (draftEditVersions[it] ?: 0L) != frozenDraftVersions[it] } ||
                    frozenAllowedSelection.any { (selectionEditVersions[it] ?: 0L) != frozenSelectionVersions[it] }
            if (snapshotChanged) {
                batchMessage = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                previewNotice = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                return
            }
            val unknownSelected =
                frozenSelected.filter { candidateId -> hasUnknownFor(candidateId) }
            if (unknownSelected.isNotEmpty()) {
                batchMessage = "有提交结果未确认的明细，请先核对状态"
                return
            }
            if (frozenSelected.isEmpty()) {
                batchMessage = "请先选择要导入的明细"
                return
            }
            val allowedSelection = frozenAllowedSelection
            if (allowedSelection != frozenSelected) {
                selectedCandidateIds = allowedSelection
            }
            if (allowedSelection.isEmpty()) {
                batchMessage = "请先选择要导入的明细"
                return
            }
            if (allowedSelection.any { it in confirmBusyIds || it in ignoreBusyIds || it in recheckBusyIds }) {
                batchMessage = "有明细正在处理，请稍后再试"
                return
            }
            batchMessage = null
            previewNotice = null
            batchProgressDone = 0
            batchProgressTotal = 0
            val defaultsById = pendingItems.associate { it.candidateId to it.defaultDecision }
            val decisions =
                allowedSelection.associateWith { candidateId ->
                    drafts[candidateId] ?: defaultsById[candidateId] ?: DarkImportConfirmDecision()
                }
            val result =
                try {
                    currentGateway.confirmBatch(
                        sessionInputRef = ref,
                        formatId = format,
                        candidateIds = allowedSelection,
                        decisions = decisions,
                        existingItems = null,
                        confirmedAt = null,
                        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                        fallbackCategoryIds = fallbackCategoryIds,
                        onProgress = { done, total ->
                            batchProgressDone = done
                            batchProgressTotal = total
                        },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                }
            if (activeSessionInputRef == ref && activeSessionFormatId == format) {
                applyBatchResult(result, append = false)
            } else {
                recordUnknownBatchResult(result)
            }
        } finally {
            batchRunning = false
            batchProgressDone = 0
            batchProgressTotal = 0
        }
    }

    suspend fun continueRemainingBatch() {
        val currentGateway = gateway ?: return
        val ref = activeSessionInputRef ?: return
        val format = activeSessionFormatId ?: return
        if (noteLeaveConflictIfPending()) return
        if (previewLoading) return
        if (batchRunning || batchUnknownItem != null) return
        if (importing || sessionSwitchPending || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
        batchRunning = true
        try {
            val frozenSelected = selectedCandidateIds
            val frozenPendingBatchIds = pendingBatchItems.mapTo(linkedSetOf()) { it.candidateId }
            val frozenRemaining =
                pendingBatchItems.filter { item ->
                    item.candidateId in frozenSelected &&
                        pendingItems
                            .firstOrNull { it.candidateId == item.candidateId }
                            ?.let(::previewItemSelectableUnderStaticFilters) == true
                }
            val frozenRemainingIds = frozenRemaining.map { it.candidateId }.toSet()
            val frozenDraftVersions =
                frozenRemainingIds.associateWith { draftEditVersions[it] ?: 0L }
            val frozenSelectionVersions =
                frozenRemainingIds.associateWith { selectionEditVersions[it] ?: 0L }
            val flushed =
                if (draftDirtyCandidateIds.isNotEmpty()) flushPendingDecisionDrafts() else true
            if (!flushed) {
                batchMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                return
            }
            val selectionFlushed = flushPendingSelectionOverrides()
            if (!selectionFlushed) {
                batchMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                return
            }
            val snapshotChanged =
                activeSessionInputRef != ref ||
                    activeSessionFormatId != format ||
                    selectedCandidateIds != frozenSelected ||
                    pendingBatchItems.mapTo(linkedSetOf()) { it.candidateId } != frozenPendingBatchIds ||
                    frozenRemainingIds.any { (draftEditVersions[it] ?: 0L) != frozenDraftVersions[it] } ||
                    frozenRemainingIds.any { (selectionEditVersions[it] ?: 0L) != frozenSelectionVersions[it] }
            if (snapshotChanged) {
                batchMessage = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                previewNotice = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                return
            }
            val remaining = frozenRemaining
            if (remaining.isEmpty()) {
                pendingBatchItems = emptyList()
                batchMessage = "已全部取消勾选，未发起入账"
                return
            }
            val remainingIds = frozenRemainingIds
            val unknownSelected =
                remainingIds.filter { candidateId -> hasUnknownFor(candidateId) }
            if (unknownSelected.isNotEmpty()) {
                batchMessage = "有提交结果未确认的明细，请先核对状态"
                return
            }
            if (remainingIds.any { it in confirmBusyIds || it in ignoreBusyIds || it in recheckBusyIds }) {
                batchMessage = "有明细正在处理，请稍后再试"
                return
            }
            batchMessage = null
            previewNotice = null
            batchProgressDone = 0
            batchProgressTotal = 0
            // Only pass explicit drafts; a missing/cleared draft falls through to the gateway's saved
            // draft fallback instead of being overridden by an empty decision.
            val decisions =
                remaining
                    .mapNotNull { item ->
                        drafts[item.candidateId]?.let { decision -> item.candidateId to decision }
                    }.toMap()
            val result =
                try {
                    currentGateway.confirmBatch(
                        sessionInputRef = ref,
                        formatId = format,
                        candidateIds = remainingIds,
                        decisions = decisions,
                        existingItems = remaining,
                        confirmedAt = batchConfirmedAt,
                        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                        fallbackCategoryIds = fallbackCategoryIds,
                        onProgress = { done, total ->
                            batchProgressDone = done
                            batchProgressTotal = total
                        },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                }
            if (activeSessionInputRef == ref && activeSessionFormatId == format) {
                applyBatchResult(result, append = true)
            } else {
                recordUnknownBatchResult(result)
            }
        } finally {
            batchRunning = false
            batchProgressDone = 0
            batchProgressTotal = 0
        }
    }

    /**
     * B-01: a batch result that carries an Unknown item must never be discarded merely because the
     * active session changed while the dispatch was suspended.
     */
    private fun recordUnknownBatchResult(result: DarkImportBatchResult) {
        val unknownItem: ImportBatchItem =
            when (result) {
                is DarkImportBatchResult.PausedAtUnknown ->
                    result.unknownItem
                        ?: result.results
                            .firstOrNull { it.outcome == ImportBatchItemOutcome.Unknown }
                            ?.item
                is DarkImportBatchResult.PartialFailure ->
                    result.results.firstOrNull { it.outcome == ImportBatchItemOutcome.Unknown }?.item
                is DarkImportBatchResult.Completed ->
                    result.results.firstOrNull { it.outcome == ImportBatchItemOutcome.Unknown }?.item
                is DarkImportBatchResult.Unavailable -> null
            } ?: return
        batchUnknownItem = unknownItem
        when (result) {
            is DarkImportBatchResult.PausedAtUnknown -> {
                batchConfirmedAt = result.confirmedAt
                batchMessage = result.message
            }
            is DarkImportBatchResult.PartialFailure -> {
                batchConfirmedAt = result.confirmedAt
                batchMessage = result.message
            }
            is DarkImportBatchResult.Completed -> batchConfirmedAt = result.confirmedAt
            is DarkImportBatchResult.Unavailable -> Unit
        }
        if (batchResults.isEmpty()) {
            batchResults = listOf(DarkImportBatchOutcome(unknownItem, ImportBatchItemOutcome.Unknown))
        }
    }

    private fun applyBatchResult(
        result: DarkImportBatchResult,
        append: Boolean,
    ) {
        when (result) {
            is DarkImportBatchResult.Completed -> {
                applyBatchOutcomes(
                    outcomes = result.results,
                    remainingItems = result.remainingItems,
                    confirmedAt = result.confirmedAt,
                    unknownItem = null,
                    message = null,
                    append = append,
                )
            }
            is DarkImportBatchResult.PausedAtUnknown -> {
                applyBatchOutcomes(
                    outcomes = result.results,
                    remainingItems = result.remainingItems,
                    confirmedAt = result.confirmedAt,
                    unknownItem = result.unknownItem,
                    message = result.message,
                    append = append,
                )
            }
            is DarkImportBatchResult.PartialFailure -> {
                applyBatchOutcomes(
                    outcomes = result.results,
                    remainingItems = result.remainingItems,
                    confirmedAt = result.confirmedAt,
                    unknownItem = null,
                    message = result.message,
                    append = append,
                )
            }
            is DarkImportBatchResult.Unavailable -> {
                batchMessage = result.message
                batchCompletionVersion += 1
            }
        }
    }

    private fun applyBatchOutcomes(
        outcomes: List<DarkImportBatchOutcome>,
        remainingItems: List<ImportBatchItem>,
        confirmedAt: String,
        unknownItem: ImportBatchItem?,
        message: String?,
        append: Boolean,
    ) {
        val rowsById = pendingItems.associate { it.candidateId to it.row }
        val confirmedOutcomes = outcomes.filter { it.outcome is ImportBatchItemOutcome.Confirmed }
        confirmedOutcomes.forEach { outcome ->
            val month = rowsById[outcome.item.candidateId]?.let { darkShanghaiYearMonthOf(it.occurredAt) }
            if (month != null) confirmedMonths[outcome.item.candidateId] = month
        }
        val confirmedIds = confirmedOutcomes.map { it.item.candidateId }.toSet()
        val merged = if (append) mergeBatchResults(batchResults, outcomes) else outcomes
        batchResults = merged
        batchConfirmedAt = confirmedAt
        batchUnknownItem = unknownItem
        pendingBatchItems = remainingItems
        if (message != null) batchMessage = message
        // Only confirmed items leave the selection/list: skipped or rejected rows stay selected with
        // their reason so the user can fix and retry instead of seeing 「导入 0 笔」.
        selectedCandidateIds = selectedCandidateIds - confirmedIds
        confirmedIds.forEach { candidateId ->
            previewSelectionOverrides = previewSelectionOverrides - candidateId
            selectionEditVersions.remove(candidateId)
            selectionPersistLocks.remove(candidateId)
            selectionDirtyCandidateIds = selectionDirtyCandidateIds - candidateId
            draftEditVersions.remove(candidateId)
            draftPersistLocks.remove(candidateId)
            draftDirtyCandidateIds = draftDirtyCandidateIds - candidateId
        }
        pendingItems = pendingItems.filterNot { it.candidateId in confirmedIds }
        batchLatestConfirmedMonth =
            merged
                .filter { it.outcome is ImportBatchItemOutcome.Confirmed }
                .mapNotNull { confirmedMonths[it.item.candidateId] }
                .maxOrNull()
        if (confirmedOutcomes.isNotEmpty()) {
            val latestMonth = confirmedOutcomes.mapNotNull { confirmedMonths[it.item.candidateId] }.maxOrNull()
            onConfirmSuccess(latestMonth)
        }
        syncBatchPreviewNotice(merged)
        batchCompletionVersion += 1
    }

    private fun syncBatchPreviewNotice(results: List<DarkImportBatchOutcome>) {
        val summary = darkImportBatchSummary(results)
        previewNotice =
            if (
                results.isNotEmpty() &&
                (summary.skipped > 0 || summary.rejected > 0 || summary.unknown > 0)
            ) {
                summary.text
            } else {
                null
            }
    }

    private fun mergeBatchResults(
        existing: List<DarkImportBatchOutcome>,
        incoming: List<DarkImportBatchOutcome>,
    ): List<DarkImportBatchOutcome> {
        val merged = LinkedHashMap<ImportCandidateId, DarkImportBatchOutcome>()
        existing.forEach { entry -> merged[entry.item.candidateId] = entry }
        incoming.forEach { entry -> merged[entry.item.candidateId] = entry }
        return merged.values.toList()
    }

    suspend fun recheckUnknownBatchItem() {
        val currentGateway = gateway ?: return
        val item = batchUnknownItem ?: return
        if (noteLeaveConflictIfPending()) return
        if (recheckingUnknown || leavePending || importing || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty()) return
        recheckingUnknown = true
        batchMessage = null
        val decisions = mapOf(item.candidateId to decisionFor(item.candidateId))
        val confirmedAt = batchConfirmedAt ?: ""
        val result =
            try {
                currentGateway.recheckUnknownBatchItem(item, decisions, confirmedAt)
            } catch (cancelled: CancellationException) {
                recheckingUnknown = false
                throw cancelled
            } catch (failure: Exception) {
                DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
            }
        recheckingUnknown = false
        when (result) {
            is DarkImportUnknownCheckResult.Confirmed -> {
                val month =
                    pendingItems
                        .firstOrNull { it.candidateId == item.candidateId }
                        ?.row
                        ?.let { darkShanghaiYearMonthOf(it.occurredAt) }
                if (month != null) confirmedMonths[item.candidateId] = month
                batchResults =
                    batchResults.map { entry ->
                        if (entry.item.candidateId == item.candidateId) {
                            entry.copy(outcome = ImportBatchItemOutcome.Confirmed(result.receipt))
                        } else {
                            entry
                        }
                    }
                batchUnknownItem = null
                syncBatchPreviewNotice(batchResults)
                selectedCandidateIds = selectedCandidateIds - item.candidateId
                previewSelectionOverrides = previewSelectionOverrides - item.candidateId
                selectionEditVersions.remove(item.candidateId)
                selectionPersistLocks.remove(item.candidateId)
                selectionDirtyCandidateIds = selectionDirtyCandidateIds - item.candidateId
                draftEditVersions.remove(item.candidateId)
                draftPersistLocks.remove(item.candidateId)
                draftDirtyCandidateIds = draftDirtyCandidateIds - item.candidateId
                pendingItems = pendingItems.filterNot { it.candidateId == item.candidateId }
                batchMessage = "已核对：这笔已入账"
                batchLatestConfirmedMonth =
                    batchResults
                        .filter { it.outcome is ImportBatchItemOutcome.Confirmed }
                        .mapNotNull { confirmedMonths[it.item.candidateId] }
                        .maxOrNull()
                onConfirmSuccess(month)
            }
            is DarkImportUnknownCheckResult.Conflict -> {
                batchResults =
                    batchResults.map { entry ->
                        if (entry.item.candidateId == item.candidateId) {
                            entry.copy(outcome = ImportBatchItemOutcome.CheckConflict(result.code))
                        } else {
                            entry
                        }
                    }
                batchUnknownItem = null
                syncBatchPreviewNotice(batchResults)
                batchMessage = "核对发现请求冲突，这笔未入账"
            }
            is DarkImportUnknownCheckResult.StillUnknown -> {
                batchMessage = result.message
            }
        }
    }

    suspend fun bootstrapCatalog() {
        val currentRead =
            readGateway ?: run {
                catalogBootstrapMessage = "当前版本暂不支持补齐分类和账户"
                return
            }
        if (catalogBootstrapBusy) return
        catalogBootstrapBusy = true
        catalogBootstrapMessage = null
        val result =
            try {
                currentRead.bootstrapCatalog(manual = true)
            } catch (cancelled: CancellationException) {
                catalogBootstrapBusy = false
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogBootstrapResult()
            }
        catalogBootstrapBusy = false
        catalogBootstrapMessage = if (result.changed) "已补齐常用分类与账户" else "常用分类与账户已经齐全"
        if (result.changed) onCatalogBootstrapChanged()
    }

    suspend fun loadFormats() {
        val currentGateway = gateway
        formats =
            if (currentGateway == null) {
                emptyList()
            } else {
                try {
                    currentGateway.availableFormats()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    emptyList()
                }
            }
        formatsLoaded = true
        val selected = selectedFormatId
        if (selected == null || formats.none { it.formatId == selected && it.available }) {
            selectedFormatId = formats.firstOrNull { it.available }?.formatId
        }
    }

    fun selectFormat(formatId: ImportFormatId) {
        if (formats.any { it.formatId == formatId && it.available }) {
            selectedFormatId = formatId
        }
    }

    fun beginPick(format: ImportFormatId): Boolean {
        if (noteLeaveConflictIfPending()) return false
        if (isFormalCommitHandoffActive || sessionSwitchPending) {
            importMessage = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
            return false
        }
        val currentGateway =
            gateway
                ?: run {
                    importMessage = "当前版本暂不支持导入账单"
                    return false
                }
        activePickFormatId = format
        val launched =
            try {
                currentGateway.launchFilePick(format)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                false
            }
        if (!launched) {
            activePickFormatId = null
            importMessage = "打不开文件选择器，请稍后再试"
        }
        return launched
    }

    fun acceptShareDelivery(deliveryId: String) {
        val previous = pendingShareDeliveryId
        if (importing || shareConsumeClaimed) {
            // M-05: the claimed/in-flight share is consumed only by completion or explicit discard.
            // A late incoming delivery must not release or displace it.
            if (pendingShareDeliveryId == null) pendingShareDeliveryId = deliveryId
            return
        }
        if (previous != null && previous != deliveryId) {
            pendingShareDeliveryId = deliveryId
            gateway?.releaseSharedImport(previous)
        } else {
            pendingShareDeliveryId = deliveryId
        }
    }

    fun releasePendingShareDelivery() {
        val deliveryId = pendingShareDeliveryId ?: return
        pendingShareDeliveryId = null
        gateway?.releaseSharedImport(deliveryId)
    }

    /**
     * Synchronously claims the pending share delivery and marks the import busy before the
     * suspending take starts; a second tap sees the busy flag instead of falling back to SAF.
     */
    fun beginShareImportConsumption(): Boolean {
        if (noteLeaveConflictIfPending()) return false
        if (importing || leavePending || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return false
        if (pendingShareDeliveryId == null) {
            importMessage = DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
            return false
        }
        importing = true
        shareConsumeClaimed = true
        return true
    }

    /**
     * Consumes the retained shared source for the currently accepted delivery id through the
     * existing bounded read and intake path. Never launches SAF. A missing/expired source shows
     * the typed re-share message; a successful take settles the pending delivery by id.
     */
    suspend fun consumeShareImport(format: ImportFormatId): Boolean {
        val currentGateway =
            gateway
                ?: run {
                    importing = false
                    shareConsumeClaimed = false
                    importMessage = "当前版本暂不支持导入账单"
                    return false
                }
        if (importing && !shareConsumeClaimed) return false
        if (noteLeaveConflictIfPending()) {
            importing = false
            shareConsumeClaimed = false
            return false
        }
        if (!shareConsumeClaimed && (leavePending || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown)) {
            importing = false
            shareConsumeClaimed = false
            return false
        }
        val deliveryId =
            pendingShareDeliveryId
                ?: run {
                    importing = false
                    shareConsumeClaimed = false
                    importMessage = DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
                    return false
                }
        if (!shareConsumeClaimed) {
            importing = true
        }
        shareConsumeClaimed = false
        try {
            val file =
                try {
                    currentGateway.takeSharedImportFile(deliveryId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            if (file == null) {
                importMessage = DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
                return false
            }
            runIntake(format, file)
            return true
        } finally {
            if (pendingShareDeliveryId == deliveryId) pendingShareDeliveryId = null
            importing = false
            shareConsumeClaimed = false
        }
    }

    suspend fun handlePickResult(result: ImportFilePickResult) {
        when (result) {
            is ImportFilePickResult.Picked -> {
                val format = activePickFormatId ?: selectedFormatId
                activePickFormatId = null
                if (format == null) {
                    importMessage = "请先选择账单格式"
                } else if (noteLeaveConflictIfPending()) {
                    return
                } else if (importing || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) {
                    importMessage = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
                    return
                } else {
                    runIntake(format, result.file)
                }
            }
            ImportFilePickResult.Cancelled -> {
                activePickFormatId = null
                importMessage = "已取消选择文件"
            }
            is ImportFilePickResult.Failed -> {
                activePickFormatId = null
                importMessage = "打不开文件选择器，请稍后再试"
            }
        }
    }

    private suspend fun runIntake(
        format: ImportFormatId,
        file: PickedImportFile,
    ) {
        val currentGateway = gateway ?: return
        importing = true
        pendingCompletedImport = null
        importMessage = null
        intakeSummaryLines = emptyList()
        intakeRejectedLines = emptyList()
        intakeRejectedCount = 0
        try {
            val result =
                try {
                    currentGateway.intakePickedFile(format, file)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
                }
            intakeSummaryLines = darkImportIntakeSummaryLines(file.displayName, result)
            val rejectedLines = darkImportRejectedRecordLines(result)
            val rejectedCount = darkImportRejectedRecordCount(result)
            intakeRejectedLines = rejectedLines
            intakeRejectedCount = rejectedCount
            when (result) {
                is DarkImportIntakeResult.Intaken -> {
                    if (hasUnsavedDraftChanges && !flushPendingChanges()) {
                        val message =
                            if (draftDirtyCandidateIds.isNotEmpty()) {
                                DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                            } else {
                                DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                            }
                        importMessage = message
                        previewNotice = message
                        return
                    }
                    importMessage = null
                    resetImportSessionState(preserveUnknown = true)
                    intakeRejectedLines = rejectedLines
                    intakeRejectedCount = rejectedCount
                    val sessionRef = result.sessionInputRef
                    val accepted =
                        result.outcome is ImportFileIntakeOutcome.Accepted ||
                            result.outcome is ImportFileIntakeOutcome.NoChangeAll
                    if (accepted && sessionRef != null) {
                        val prefills = darkSelfEntryPrefillsFromOutcome(result.outcome)
                        val protectedPanelActive =
                            step != DarkMineStep.ENTRY &&
                                step != DarkMineStep.ACCOUNT_LINK &&
                                step != DarkMineStep.PREVIEW
                        val protectedOperationActive =
                            sessionUndoBusy ||
                                sessionUndoUnknown ||
                                tagMerchantBusy ||
                                backupRestoreBusy ||
                                backupRestoreConfirming ||
                                backupRestoreTerminal ||
                                routeReplacementBusy ||
                                routeReplacementUnresolved ||
                                sessionSwitchPending ||
                                confirmBusyIds.isNotEmpty() ||
                                batchRunning ||
                                recheckBusyIds.isNotEmpty() ||
                                recheckingUnknown
                        if (protectedPanelActive || protectedOperationActive) {
                            // A protected sub-panel is still active: never destroy it / overwrite
                            // step = ACCOUNT_LINK. Stash the completion and apply it safely later.
                            pendingCompletedImport =
                                DarkPendingCompletedImport(
                                    sessionInputRef = sessionRef,
                                    formatId = format.value,
                                    selfEntryPrefills = prefills,
                                    rejectedLines = rejectedLines,
                                    rejectedCount = rejectedCount,
                                )
                            importMessage = null
                        } else {
                            intakeSelfEntryPrefills = prefills
                            // runIntake owns `importing`; switch the session directly so the intake
                            // completion is not rejected by the public session-switch guard.
                            changeImportSession(sessionRef, format.value)
                        }
                    } else {
                        if (!accepted) importMessage = intakeSummaryLines.lastOrNull()
                        loadPending()
                    }
                }
                is DarkImportIntakeResult.ExceedsLimit,
                is DarkImportIntakeResult.ReadFailed,
                is DarkImportIntakeResult.Unavailable,
                -> importMessage = intakeSummaryLines.lastOrNull() ?: "导入失败，请稍后再试"
            }
        } finally {
            importing = false
        }
    }

    suspend fun loadPending(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
        append: Boolean = false,
    ) {
        val currentGateway = gateway ?: return
        pendingLoading = true
        if (!append) pendingError = null
        val result =
            try {
                currentGateway.loadPendingCandidates(sessionInputRef, afterCandidateId)
            } catch (cancelled: CancellationException) {
                pendingLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkImportPendingPageResult.Unavailable("暂时读不到待确认明细，请稍后再试")
            }
        pendingLoading = false
        when (result) {
            is DarkImportPendingPageResult.Loaded -> {
                if (afterCandidateId == null) pendingSessionInputRef = sessionInputRef
                pendingError = null
                pendingItems =
                    if (append) {
                        (pendingItems + result.items).distinctBy { it.candidateId }
                    } else {
                        result.items
                    }
                accounts = result.accounts
                expenseCategories = result.expenseCategories
                incomeCategories = result.incomeCategories
                nextAfterCandidateId = result.nextAfterCandidateId
                val defaults = result.items.associate { item -> item.candidateId to item.defaultDecision }
                drafts = defaults + drafts
                loadRefundOriginalOptionsIfNeeded()
            }
            is DarkImportPendingPageResult.Unavailable -> {
                if (!append || pendingItems.isEmpty()) pendingError = result.message
                if (!append) nextAfterCandidateId = null
            }
        }
    }

    suspend fun loadMore() {
        val cursor = nextAfterCandidateId ?: return
        loadPending(
            sessionInputRef = pendingSessionInputRef,
            afterCandidateId = cursor,
            append = true,
        )
    }

    fun decisionFor(candidateId: ImportCandidateId): DarkImportConfirmDecision =
        drafts[candidateId]
            ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.defaultDecision
            ?: DarkImportConfirmDecision()

    fun selectCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        if (previewLoading || batchRunning) return
        drafts = drafts + (candidateId to decisionFor(candidateId).copy(categoryId = categoryId))
        markDecisionEdited(candidateId)
        clearItemMessage(candidateId)
    }

    fun selectAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) {
        if (previewLoading || batchRunning) return
        val item = pendingItems.firstOrNull { it.candidateId == candidateId }
        val current = decisionFor(candidateId)
        var next = current.withAccountSlot(slot, accountId)
        if (item?.row?.candidateKind == "mixed_payment") {
            val precision = darkMixedTargetPrecision(accounts, next)
            if (precision != null) {
                next =
                    next.copy(
                        assetLegMinor =
                            darkResolveDecisionLegMinor(next.assetLegAmountText, next.assetLegMinor, precision),
                        creditLegMinor =
                            darkResolveDecisionLegMinor(next.creditLegAmountText, next.creditLegMinor, precision),
                    )
            }
        }
        drafts = drafts + (candidateId to next)
        val existingSlots = userEditedAccountSlots[candidateId].orEmpty()
        userEditedAccountSlots = userEditedAccountSlots + (candidateId to (existingSlots + slot))
        markDecisionEdited(candidateId)
        clearItemMessage(candidateId)
    }

    private fun targetLegPrecisionFor(
        row: ImportReviewRow,
        decision: DarkImportConfirmDecision,
        accounts: List<DarkImportAccountOption>,
    ): Int {
        val sourcePrecision = darkImportAmountPrecision(row)
        return if (row.candidateKind == "mixed_payment") {
            darkMixedTargetPrecision(accounts, decision) ?: sourcePrecision
        } else {
            sourcePrecision
        }
    }

    private fun mergePreviewDraft(
        defaultDecision: DarkImportConfirmDecision,
        existing: DarkImportConfirmDecision?,
        editedSlots: Set<DarkImportAccountSlot>,
        editedCategory: Boolean = false,
        editedOriginalTransaction: Boolean = false,
        editedAssetLeg: Boolean = false,
        editedCreditLeg: Boolean = false,
        legPrecision: Int = DARK_IMPORT_DEFAULT_AMOUNT_PRECISION,
    ): DarkImportConfirmDecision {
        if (existing == null) return defaultDecision

        fun mergeLeg(
            existingText: String,
            existingMinor: Long?,
            defaultText: String,
            defaultMinor: Long?,
            edited: Boolean,
        ): Pair<String, Long?> {
            val text = if (edited) existingText else existingText.ifBlank { defaultText }
            val minor =
                when {
                    text.isBlank() -> if (edited) null else defaultMinor
                    // A non-blank text is always re-parsed exactly; a parse failure must never
                    // fall back to a stale minor value.
                    else -> darkParseExactMinorAmount(text, legPrecision)
                }
            return text to minor
        }
        val (assetText, assetMinor) =
            mergeLeg(
                existingText = existing.assetLegAmountText,
                existingMinor = existing.assetLegMinor,
                defaultText = defaultDecision.assetLegAmountText,
                defaultMinor = defaultDecision.assetLegMinor,
                edited = editedAssetLeg,
            )
        val (creditText, creditMinor) =
            mergeLeg(
                existingText = existing.creditLegAmountText,
                existingMinor = existing.creditLegMinor,
                defaultText = defaultDecision.creditLegAmountText,
                defaultMinor = defaultDecision.creditLegMinor,
                edited = editedCreditLeg,
            )
        var merged =
            defaultDecision.copy(
                categoryId = if (editedCategory) existing.categoryId else existing.categoryId ?: defaultDecision.categoryId,
                originalTransactionId =
                    if (editedOriginalTransaction) {
                        existing.originalTransactionId
                    } else {
                        existing.originalTransactionId ?: defaultDecision.originalTransactionId
                    },
                assetLegMinor = assetMinor,
                creditLegMinor = creditMinor,
                confirmedAtText = existing.confirmedAtText.ifBlank { defaultDecision.confirmedAtText },
                assetLegAmountText = assetText,
                creditLegAmountText = creditText,
            )
        for (slot in editedSlots) {
            existing.accountIdFor(slot)?.let { accountId ->
                merged = merged.withAccountSlot(slot, accountId)
            }
        }
        return merged
    }

    fun clearItemMessage(candidateId: ImportCandidateId) {
        if (itemMessages.containsKey(candidateId)) {
            itemMessages = itemMessages - candidateId
        }
    }

    suspend fun confirmAllReadyPending() {
        if (gateway == null) return
        if (noteLeaveConflictIfPending()) return
        if (previewLoading) return
        if (batchRunning || batchUnknownItem != null) return
        if (importing || sessionSwitchPending || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
        val sessionRef = activeSessionInputRef
        val sessionFormat = activeSessionFormatId
        val frozenTargets = pendingItems.filter(::isPendingConfirmEligible)
        val frozenTargetIds = frozenTargets.mapTo(linkedSetOf()) { it.candidateId }
        val frozenDraftVersions = frozenTargetIds.associateWith { draftEditVersions[it] ?: 0L }
        batchRunning = true
        val collector = mutableListOf<YearMonth>()
        try {
            val flushed =
                if (draftDirtyCandidateIds.isNotEmpty()) flushPendingDecisionDrafts() else true
            if (!flushed) {
                batchMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                return
            }
            val selectionFlushed = flushPendingSelectionOverrides()
            if (!selectionFlushed) {
                batchMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                return
            }
            val snapshotChanged =
                activeSessionInputRef != sessionRef ||
                    activeSessionFormatId != sessionFormat ||
                    frozenTargetIds.any { id ->
                        pendingItems.none { it.candidateId == id } ||
                            (draftEditVersions[id] ?: 0L) != frozenDraftVersions[id]
                    }
            if (snapshotChanged) {
                batchMessage = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                previewNotice = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                return
            }
            if (frozenTargetIds.isEmpty()) return
            pendingSuccessMonths = collector
            for (candidateId in frozenTargetIds) {
                val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: continue
                confirmCandidate(item)
            }
        } finally {
            pendingSuccessMonths = null
            batchRunning = false
            batchProgressDone = 0
            batchProgressTotal = 0
        }
        if (collector.isNotEmpty()) onConfirmSuccess(collector.maxOrNull())
    }

    suspend fun confirmCandidate(item: DarkImportCandidateItem) {
        val candidateId = item.candidateId
        if (noteLeaveConflictIfPending()) return
        if (importing || sessionSwitchPending || recheckingUnknown) return
        if (previewLoading) return
        if (recheckBusyIds.isNotEmpty()) return
        if (batchRunning && pendingSuccessMonths == null) return
        if (candidateId in confirmBusyIds || ignoreBusyIds.contains(candidateId)) return
        if (hasUnknownFor(candidateId)) {
            if (unknownRequests.containsKey(candidateId) || unknownRouteRequests.containsKey(candidateId)) {
                recheckUnknown(item)
            } else {
                setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否确认")
            }
            return
        }
        val currentGateway =
            gateway
                ?: run {
                    setItemMessage(candidateId, "当前版本暂不支持确认入账")
                    return
                }
        if (!item.canConfirm) {
            setItemMessage(candidateId, item.statusHint ?: "该明细当前不可确认")
            return
        }
        confirmBusyIds = confirmBusyIds + candidateId
        val sessionRef = activeSessionInputRef
        val sessionFormat = activeSessionFormatId
        val draftVersion = draftEditVersions[candidateId] ?: 0L
        try {
            if (draftDirtyCandidateIds.contains(candidateId)) {
                val flushed = flushPendingDecisionDrafts()
                if (!flushed) {
                    setItemMessage(candidateId, DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE)
                    return
                }
            }
            // Re-verify the session, edit version and Unknown state after the suspension point.
            if (activeSessionInputRef != sessionRef || activeSessionFormatId != sessionFormat) return
            if ((draftEditVersions[candidateId] ?: 0L) != draftVersion) {
                setItemMessage(candidateId, "暂存修改已变化，请重新确认")
                return
            }
            if (hasUnknownFor(candidateId)) {
                setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否确认")
                return
            }
            val currentItem = pendingItems.firstOrNull { it.candidateId == candidateId } ?: return
            if (!currentItem.canConfirm) {
                setItemMessage(candidateId, currentItem.statusHint ?: "该明细当前不可确认")
                return
            }
            clearItemMessage(candidateId)
            val result =
                try {
                    currentGateway.confirmCandidate(candidateId, decisionFor(candidateId), existingRequest = null)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportConfirmResult.Rejected("暂时无法确认入账，请稍后再试")
                }
            if (activeSessionInputRef == sessionRef && activeSessionFormatId == sessionFormat) {
                handleConfirmResult(
                    candidateId = candidateId,
                    occurredAt = currentItem.row.occurredAt,
                    result = result,
                )
            } else if (result is DarkImportConfirmResult.UnknownCommit) {
                // B-01: an Unknown verdict belongs to the request/candidate identity; never discard
                // it merely because the active session changed while the confirm was suspended.
                recordUnknownCommit(candidateId, result)
            }
        } finally {
            confirmBusyIds = confirmBusyIds - candidateId
        }
    }

    suspend fun recheckAllUnknown() {
        if (gateway == null) return
        if (noteLeaveConflictIfPending()) return
        if (importing || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
        if (batchUnknownItem != null) {
            recheckUnknownBatchItem()
            return
        }
        val unknownIds =
            LinkedHashSet<ImportCandidateId>().apply {
                addAll(unknownRequests.keys)
                addAll(unknownRouteRequests.keys)
            }
        for (candidateId in unknownIds) {
            val item = pendingItems.firstOrNull { it.candidateId == candidateId }
            recheckUnknownInternal(candidateId, item)
        }
    }

    suspend fun recheckUnknown(item: DarkImportCandidateItem) {
        recheckUnknownInternal(item.candidateId, item)
    }

    private suspend fun recheckUnknownInternal(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem?,
    ) {
        if (noteLeaveConflictIfPending()) return
        if (importing || sessionSwitchPending || batchRunning || recheckingUnknown) return
        if (confirmBusyIds.isNotEmpty()) return
        val existing =
            unknownRequests[candidateId]
                ?: run {
                    if (batchUnknownItem?.candidateId == candidateId) {
                        recheckUnknownBatchItem()
                        return
                    }
                    if (unknownRouteRequests.containsKey(candidateId)) {
                        setItemMessage(candidateId, DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
                        return
                    }
                    if (item != null) {
                        confirmCandidate(item)
                    } else {
                        setItemMessage(candidateId, "找不到这条待确认明细，请刷新后重试")
                    }
                    return
                }
        if (candidateId in recheckBusyIds || candidateId in confirmBusyIds || candidateId in ignoreBusyIds) return
        val currentGateway =
            gateway
                ?: run {
                    setItemMessage(candidateId, "当前版本暂不支持确认入账")
                    return
                }
        recheckBusyIds = recheckBusyIds + candidateId
        clearItemMessage(candidateId)
        val routeUnknown = unknownRouteRequests.containsKey(candidateId)
        val routeRequestId = unknownRouteRequests[candidateId]
        val result =
            try {
                // B2-A02: both formal-confirm and route pre-append Unknown recovery go through
                // the dedicated recheck entry. Its production implementation preserves Unknown on
                // lease unavailability, while confirmCandidate(existingRequest = ...) maps
                // LeaseOutcome.NotReady to Rejected and would tombstone an unresolved request.
                currentGateway.recheckUnknownCandidate(
                    candidateId = candidateId,
                    decision = decisionFor(candidateId),
                    existingRequest = existing,
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = routeUnknown,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = existing,
                    message = if (routeUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else "暂时无法核对入账状态，请稍后再试",
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = routeUnknown,
                )
            } finally {
                recheckBusyIds = recheckBusyIds - candidateId
            }
        handleConfirmResult(
            candidateId = candidateId,
            occurredAt = item?.row?.occurredAt ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.row?.occurredAt,
            result = result,
            recheck = true,
        )
    }

    private fun recordUnknownCommit(
        candidateId: ImportCandidateId,
        result: DarkImportConfirmResult.UnknownCommit,
    ) {
        // A genuinely new Unknown fact is written directly to the controller maps; the tombstone
        // only filters incoming hoisted/snapshot copies, so it stays in force for this controller.
        unknownRequests = unknownRequests + (candidateId to result.savedRequest)
        if (result.routePreAppendUnknown || result.routeRequestId != null) {
            val preservedRouteRequestId =
                result.routeRequestId
                    ?: unknownRouteRequests.takeIf { it.containsKey(candidateId) }?.get(candidateId)
            unknownRouteRequests = unknownRouteRequests + (candidateId to preservedRouteRequestId)
        } else {
            unknownRouteRequests = unknownRouteRequests - candidateId
        }
        setItemMessage(candidateId, result.message)
    }

    private fun handleConfirmResult(
        candidateId: ImportCandidateId,
        occurredAt: String?,
        result: DarkImportConfirmResult,
        recheck: Boolean = false,
    ) {
        when (result) {
            is DarkImportConfirmResult.Accepted,
            is DarkImportConfirmResult.NoChange,
            -> {
                val month = darkShanghaiYearMonthOf(occurredAt)
                if (month != null) confirmedMonths[candidateId] = month
                clearResolvedUnknown(candidateId)
                removeItem(candidateId)
                val collector = pendingSuccessMonths
                if (collector != null) {
                    if (month != null) collector += month
                } else {
                    onConfirmSuccess(month)
                }
            }
            is DarkImportConfirmResult.Rejected -> {
                // A recheck only reports Rejected after the original request was authoritatively
                // adjudicated: lease unavailability and every other unresolved outcome arrive as
                // UnknownCommit (and unknown state never takes this branch). Only that
                // authoritative verdict may resolve and tombstone the Unknown.
                if (recheck) {
                    clearResolvedUnknown(candidateId)
                }
                setItemMessage(candidateId, result.message)
            }
            is DarkImportConfirmResult.UnknownCommit -> recordUnknownCommit(candidateId, result)
        }
    }

    suspend fun ignoreCandidate(item: DarkImportCandidateItem) {
        val candidateId = item.candidateId
        if (noteLeaveConflictIfPending()) return
        if (importing || sessionSwitchPending || batchRunning || recheckingUnknown) return
        if (candidateId in ignoreBusyIds || candidateId in confirmBusyIds || candidateId in recheckBusyIds) return
        if (hasUnknownFor(candidateId)) {
            setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否忽略")
            return
        }
        val currentGateway =
            gateway
                ?: run {
                    setItemMessage(candidateId, "当前版本暂不支持忽略这条明细")
                    return
                }
        ignoreBusyIds = ignoreBusyIds + candidateId
        clearItemMessage(candidateId)
        try {
            val result =
                try {
                    currentGateway.ignoreCandidate(candidateId, item)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportIgnoreResult.Failed("暂时无法忽略这条明细，请稍后再试")
                }
            when (result) {
                DarkImportIgnoreResult.Ignored -> removeItem(candidateId)
                is DarkImportIgnoreResult.Failed -> setItemMessage(candidateId, result.message)
            }
        } finally {
            ignoreBusyIds = ignoreBusyIds - candidateId
        }
    }

    private fun removeItem(candidateId: ImportCandidateId) {
        pendingItems = pendingItems.filterNot { it.candidateId == candidateId }
        drafts = drafts - candidateId
        itemMessages = itemMessages - candidateId
        selectedCandidateIds = selectedCandidateIds - candidateId
        previewSelectionOverrides = previewSelectionOverrides - candidateId
        selectionEditVersions.remove(candidateId)
        selectionPersistLocks.remove(candidateId)
        selectionDirtyCandidateIds = selectionDirtyCandidateIds - candidateId
        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds - candidateId
        userEditedAccountSlots = userEditedAccountSlots - candidateId
        userEditedOriginalTransactionCandidateIds = userEditedOriginalTransactionCandidateIds - candidateId
        userEditedAssetLegCandidateIds = userEditedAssetLegCandidateIds - candidateId
        userEditedCreditLegCandidateIds = userEditedCreditLegCandidateIds - candidateId
        draftEditVersions.remove(candidateId)
        draftPersistLocks.remove(candidateId)
        draftDirtyCandidateIds = draftDirtyCandidateIds - candidateId
        clearResolvedUnknown(candidateId)
    }

    /**
     * Removes candidate-level Unknown facts and tombstones the id so a stale hoisted/snapshot copy
     * cannot bring them back. A genuinely new UnknownCommit writes the maps directly, bypassing
     * this filter, so the tombstone stays in force for the lifetime of this controller.
     */
    private fun clearResolvedUnknown(candidateId: ImportCandidateId) {
        if (candidateId in unknownRequests || candidateId in unknownRouteRequests) {
            resolvedUnknownCandidateIds += candidateId
        }
        unknownRequests = unknownRequests - candidateId
        unknownRouteRequests = unknownRouteRequests - candidateId
    }

    private fun setItemMessage(
        candidateId: ImportCandidateId,
        message: String,
    ) {
        itemMessages = itemMessages + (candidateId to message)
    }
}
