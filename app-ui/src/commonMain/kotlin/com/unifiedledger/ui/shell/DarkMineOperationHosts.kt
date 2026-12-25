package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun rememberDarkMineExportController(
    readableExportGateway: DarkReadableExportGateway?,
    ledgerGenerationKey: Int,
    onReadableExportRunningChange: (Boolean) -> Unit,
    onSavedExportRunningChange: (Boolean) -> Unit,
    onExportRunningStart: () -> Unit,
): DarkReadableExportController {
    val latestExportRunningChange = rememberUpdatedState(onReadableExportRunningChange)
    return remember(readableExportGateway, ledgerGenerationKey) {
        DarkReadableExportController(readableExportGateway) { running ->
            onSavedExportRunningChange(running)
            if (running) onExportRunningStart()
            latestExportRunningChange.value(running)
        }
    }
}

@Composable
internal fun rememberDarkMineBackupRestoreController(
    backupRestoreGateway: DarkBackupRestoreGateway?,
    ledgerGenerationKey: Int,
    restoreConfirmHost: DarkBackupRestoreHost?,
    restoreGuard: () -> String?,
    onRestoreCommitted: () -> Unit,
    onRestoreTerminal: (DarkRestoreTerminalState) -> Unit,
    onBackupExportRunningChange: (Boolean) -> Unit,
    onRestorePreflightRunningChange: (Boolean) -> Unit,
    restoredBackupExportWasRunning: Boolean,
    restoredRestorePreflightWasRunning: Boolean,
): DarkBackupRestoreController {
    val latestRestoreCommitted = rememberUpdatedState(onRestoreCommitted)
    val latestRestoreTerminal = rememberUpdatedState(onRestoreTerminal)
    val controller =
        remember(backupRestoreGateway, ledgerGenerationKey, restoreConfirmHost) {
            DarkBackupRestoreController(
                gateway = backupRestoreGateway,
                onRestoreCommitted = { latestRestoreCommitted.value() },
                onRestoreTerminal = { state -> latestRestoreTerminal.value(state) },
                host = restoreConfirmHost,
                restoreGuard = restoreGuard,
                onOperationRunningChange = { exportRunning, preflightRunning ->
                    onBackupExportRunningChange(exportRunning)
                    onRestorePreflightRunningChange(preflightRunning)
                },
            )
        }
    LaunchedEffect(restoreConfirmHost, restoreConfirmHost?.confirmRunning, restoreConfirmHost?.confirmOutcome) {
        controller.syncWithHost()
    }
    LaunchedEffect(backupRestoreGateway, ledgerGenerationKey) {
        darkBackupExportInterruptedNotice(restoredBackupExportWasRunning, controller.exportRunning)?.let {
            controller.noteInterruptedOperation(it)
        }
        darkRestorePreflightInterruptedNotice(restoredRestorePreflightWasRunning, controller.preflightRunning)?.let {
            controller.noteInterruptedOperation(it)
        }
        onBackupExportRunningChange(controller.exportRunning)
        onRestorePreflightRunningChange(controller.preflightRunning)
    }
    return controller
}

@Composable
internal fun rememberDarkMineCategoryManagementController(
    catalogGateway: DarkCatalogGateway?,
    ledgerGenerationKey: Int,
    onCatalogChanged: () -> Unit,
): DarkCategoryManagementController =
    remember(catalogGateway, ledgerGenerationKey) {
        DarkCategoryManagementController(
            gateway = catalogGateway,
            onCatalogChanged = onCatalogChanged,
        )
    }

@Composable
internal fun rememberDarkMineImportSessionController(
    gateway: DarkImportGateway?,
    ledgerGenerationKey: Int,
    pendingOperationsHost: DarkPendingOperationsHost?,
    undoStore: DarkImportSessionUndoOperationStore,
    onUndoSucceeded: () -> Unit,
): DarkImportSessionController =
    remember(gateway, ledgerGenerationKey, pendingOperationsHost) {
        DarkImportSessionController(
            gateway = gateway,
            onUndoSucceeded = onUndoSucceeded,
            operationStore = undoStore,
        )
    }

@Composable
internal fun DarkMineReadableExportHost(
    exportController: DarkReadableExportController,
    restoredExportWasRunning: Boolean,
    exportInterruptedNoticeVisible: Boolean,
    onBack: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Box(modifier = Modifier.fillMaxSize()) {
        DarkReadableExportPanel(
            controller = exportController,
            onBack = onBack,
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

@Composable
internal fun DarkMineBackupRestoreHost(
    controller: DarkBackupRestoreController,
    onBack: () -> Unit,
) {
    DarkBackupRestorePanel(
        controller = controller,
        onBack = onBack,
    )
}

@Composable
internal fun DarkMineCategoryManagementHost(
    controller: DarkCategoryManagementController,
    onBack: () -> Unit,
) {
    DarkCategoryManagementPanel(
        controller = controller,
        onBack = onBack,
    )
}

@Composable
internal fun DarkMineTagMerchantHost(
    gateway: DarkTagMerchantGateway?,
    onDismiss: () -> Unit,
    onCatalogChanged: () -> Unit,
    onBusyChanged: (Boolean) -> Unit,
) {
    DarkTagMerchantManagerPanel(
        gateway = gateway,
        onDismiss = onDismiss,
        onCatalogChanged = onCatalogChanged,
        onBusyChanged = onBusyChanged,
    )
}

@Composable
internal fun DarkMineImportSessionHost(
    controller: DarkImportSessionController,
    onBack: () -> Unit,
) {
    DarkImportSessionPanel(
        controller = controller,
        onBack = onBack,
    )
}
