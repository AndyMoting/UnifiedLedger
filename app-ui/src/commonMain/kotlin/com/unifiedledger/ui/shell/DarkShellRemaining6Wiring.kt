package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId

internal data class DarkShellRemaining6Wiring(
    val routeReplacementController: DarkRouteReplacementController?,
    val routeReplacementDismissBlocked: Boolean,
    val routeReplacementUnresolved: Boolean,
    val effectiveShellBusyState: DarkShellBusyState,
    val dismissQuickEntry: () -> Unit,
    val dismissRouteReplacement: () -> Unit,
    val dismissAnnotationEdit: () -> Unit,
    val dismissAccountFlow: () -> Unit,
    val openAccountQuickEntry: (AccountId, DarkEntryKind) -> Unit,
    val openPrefillQuickEntry: (DarkQuickEntryPrefill) -> Unit,
    val quickEntryTemplateCommitted: () -> Unit,
)

@Composable
internal fun rememberDarkShellRemaining6Wiring(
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
    onEntrySheetInitialKindNameChange: (String) -> Unit,
    onIncrementEntrySheetRequestKey: () -> Unit,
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
    val openAccountQuickEntry: (AccountId, DarkEntryKind) -> Unit = { accountId, kind ->
        remaining6.prepareQuickEntry(originalTransactionId = null, counterpartyId = null, accountId = accountId.value)
        onEntrySheetInitialKindNameChange(kind.name)
        onIncrementEntrySheetRequestKey()
        onQuickEntryReadyChange(false)
        onShellBusyStateChange(darkResetQuickEntryBusy(currentBusyState.value))
        onShowEntrySheetChange(true)
    }
    val openPrefillQuickEntry: (DarkQuickEntryPrefill) -> Unit = { prefill ->
        remaining6.prepareQuickEntryPrefill(prefill)
        onEntrySheetInitialKindNameChange(prefill.kind.name)
        onIncrementEntrySheetRequestKey()
        onQuickEntryReadyChange(false)
        onShellBusyStateChange(darkResetQuickEntryBusy(currentBusyState.value))
        onShowEntrySheetChange(true)
    }
    val quickEntryTemplateCommitted: () -> Unit = {
        onIncrementDataVersion()
        onToastMessageChange("已记下")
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
        openAccountQuickEntry = openAccountQuickEntry,
        openPrefillQuickEntry = openPrefillQuickEntry,
        quickEntryTemplateCommitted = quickEntryTemplateCommitted,
    )
}
