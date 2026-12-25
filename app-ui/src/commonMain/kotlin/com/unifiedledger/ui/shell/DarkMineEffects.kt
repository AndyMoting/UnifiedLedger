package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun DarkMineExportRestoreEffect(
    readableExportGateway: DarkReadableExportGateway?,
    restoredExportNotice: DarkExportNoticeRestore,
    onSavedExportRunningChange: (Boolean) -> Unit,
) {
    LaunchedEffect(readableExportGateway, restoredExportNotice) {
        onSavedExportRunningChange(restoredExportNotice.savedExportRunningAfter)
    }
}

@Composable
internal fun DarkMineTemplateDownloadEffects(
    gateway: DarkImportGateway?,
    ledgerGenerationKey: Int,
    controller: DarkMineController,
    restoredTemplateDownloadWasRunning: Boolean,
    onSavedTemplateDownloadRunningChange: (Boolean) -> Unit,
) {
    LaunchedEffect(gateway, ledgerGenerationKey) {
        if (darkTemplateDownloadInterruptedNotice(restoredTemplateDownloadWasRunning, controller.templateDownloadRunning) != null) {
            controller.noteTemplateDownloadInterrupted()
        }
        onSavedTemplateDownloadRunningChange(controller.templateDownloadRunning)
    }
    LaunchedEffect(controller.templateDownloadRunning) {
        onSavedTemplateDownloadRunningChange(controller.templateDownloadRunning)
    }
}

@Composable
internal fun DarkMineGatewaySubscriptionEffects(
    gateway: DarkImportGateway?,
    scope: CoroutineScope,
    controller: DarkMineController,
    onTemplateResult: () -> Unit,
) {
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
                onTemplateResult()
            } ?: {}
        onDispose { unbind() }
    }
}

@Composable
internal fun DarkMineStateReportEffects(
    controller: DarkMineController,
    gateway: DarkImportGateway?,
    readGateway: DarkLedgerReadGateway?,
    ledgerGenerationKey: Int,
    initialHoistedUnknownState: DarkMineUnknownState,
    shareDeliveryId: String?,
    backupRestoreController: DarkBackupRestoreController,
    categoryManagementController: DarkCategoryManagementController,
    tagMerchantBusy: Boolean,
    importSessionBusy: Boolean,
    importSessionUnknown: Boolean,
    onImportActivityChange: (DarkImportActivityState) -> Unit,
    onUnknownStateChange: (DarkMineUnknownState) -> Unit,
    onReady: () -> Unit,
) {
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
}

@Composable
internal fun DarkMinePendingImportEffect(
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
