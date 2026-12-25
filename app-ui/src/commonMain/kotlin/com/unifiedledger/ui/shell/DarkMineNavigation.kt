package com.unifiedledger.ui.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun darkMineSystemBackHandler(
    controller: DarkMineController,
    scope: CoroutineScope,
    exportController: DarkReadableExportController,
    backupRestoreController: DarkBackupRestoreController?,
    categoryManagementController: DarkCategoryManagementController?,
    importSessionController: DarkImportSessionController?,
    isTagMerchantBusy: () -> Boolean,
    importSessionBusy: Boolean,
    importSessionUnknown: Boolean,
    onShareDeliverySettled: (String?) -> Unit,
    onUnknownStateChange: (DarkMineUnknownState) -> Unit,
    onBack: () -> Unit,
    onHubPageBack: (() -> Boolean)? = null,
): () -> Unit =
    {
        val leaveMine: () -> Unit = {
            launchGuardedMineLeave(
                controller = controller,
                scope = scope,
                onShareDeliverySettled = onShareDeliverySettled,
                onUnknownStateChange = onUnknownStateChange,
                backupRestoreBusy = backupRestoreController?.isBusy == true,
                categoryManagementBusy = categoryManagementController?.isBusy == true,
                templateDownloadRunning = controller.templateDownloadRunning,
                restoreTerminalActive = backupRestoreController?.isTerminal == true,
                importSessionBusy = importSessionBusy,
                importSessionUnknown = importSessionUnknown,
                isTagMerchantBusy = isTagMerchantBusy,
                navigate = onBack,
            )
        }
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = exportController,
            backupRestoreController = backupRestoreController,
            categoryManagementController = categoryManagementController,
            importSessionController = importSessionController,
            isTagMerchantBusy = isTagMerchantBusy,
            onBack = leaveMine,
            closeHubPage = onHubPageBack,
        )
    }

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
    isTagMerchantBusy: () -> Boolean = { tagMerchantBusy },
    closeHubPage: (() -> Boolean)? = null,
) {
    if (backupRestoreController?.isTerminal == true) return
    if (exportController.running) return
    if (backupRestoreController?.isBusy == true) return
    if (categoryManagementController?.isBusy == true) return
    if (importSessionController?.isNavigationLocked == true) return
    if (isTagMerchantBusy()) return
    if (controller.templateDownloadRunning) return
    if (controller.step == DarkMineStep.ENTRY && closeHubPage?.invoke() == true) return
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
    isTagMerchantBusy: () -> Boolean = { tagMerchantBusy },
): Job? {
    if (backupRestoreBusy || categoryManagementBusy || templateDownloadRunning || restoreTerminalActive || importSessionBusy || importSessionUnknown || isTagMerchantBusy()) return null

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
