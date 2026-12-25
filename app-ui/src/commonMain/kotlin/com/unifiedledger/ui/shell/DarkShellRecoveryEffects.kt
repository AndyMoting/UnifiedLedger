package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.unifiedledger.domain.TransactionId

/** Best-effort transaction identity for a frozen route-replacement operation. */
internal fun darkRouteReplacementFrozenTransactionId(
    snapshot: DarkRouteReplacementFrozenOperationSnapshot?,
): String? = snapshot?.transactionId?.value ?: snapshot?.preview?.transactionId?.value

internal fun darkRouteReplacementShouldAutoReopen(
    frozenSnapshotPresent: Boolean,
    active: Boolean,
    transactionId: String?,
): Boolean = frozenSnapshotPresent && !active && transactionId == null

@Composable
internal fun DarkShellRemaining6Effects(
    ledgerGenerationKey: Int,
    routeReplacementController: DarkRouteReplacementController?,
    routeReplacementTransactionId: TransactionId?,
    routeReplacementOperationStore: DarkRouteReplacementFrozenOperationStore,
    routeReplacementFrozenSnapshotPresent: Boolean,
    routeReplacementActive: Boolean,
    entryFrozenSnapshotPresent: Boolean,
    showEntrySheet: Boolean,
    selectedAccount: DarkAssetAccountItem?,
    selectedTab: DarkShellTab,
    showMine: Boolean,
    onSyncRouteReplacementBusyState: () -> Unit,
    onDismissRouteReplacement: () -> Unit,
    onReopenRouteReplacement: (String?) -> Unit,
    onReopenQuickEntry: () -> Unit,
    onClearAccountFlowBackHandler: () -> Unit,
    onClearInsightsBackHandler: () -> Unit,
    onResetRemaining6Busy: () -> Unit,
) {
    LaunchedEffect(routeReplacementController, routeReplacementTransactionId) {
        val controller = routeReplacementController ?: return@LaunchedEffect
        val transactionId = routeReplacementTransactionId ?: return@LaunchedEffect
        controller.loadPreview(transactionId)
    }
    LaunchedEffect(routeReplacementController?.isBusy, routeReplacementController?.submitUnknown) {
        onSyncRouteReplacementBusyState()
    }
    LaunchedEffect(routeReplacementController?.previewOutcome) {
        val controller = routeReplacementController ?: return@LaunchedEffect
        val outcome = controller.previewOutcome
        if (
            controller.canDismiss &&
            (outcome is DarkRouteReplacementPreviewResult.NotOffered || outcome is DarkRouteReplacementPreviewResult.InvalidRead)
        ) {
            onDismissRouteReplacement()
        }
    }
    LaunchedEffect(routeReplacementFrozenSnapshotPresent, routeReplacementTransactionId, routeReplacementActive) {
        if (
            darkRouteReplacementShouldAutoReopen(
                frozenSnapshotPresent = routeReplacementFrozenSnapshotPresent,
                active = routeReplacementActive,
                transactionId = routeReplacementTransactionId?.value,
            )
        ) {
            onReopenRouteReplacement(
                darkRouteReplacementFrozenTransactionId(routeReplacementOperationStore.snapshot),
            )
        }
    }
    LaunchedEffect(entryFrozenSnapshotPresent, showEntrySheet) {
        if (entryFrozenSnapshotPresent && !showEntrySheet) {
            onReopenQuickEntry()
        }
    }
    LaunchedEffect(selectedAccount) {
        if (selectedAccount == null) onClearAccountFlowBackHandler()
    }
    LaunchedEffect(selectedTab, showMine) {
        if (selectedTab != DarkShellTab.INSIGHTS || showMine) onClearInsightsBackHandler()
    }
    LaunchedEffect(ledgerGenerationKey) {
        onResetRemaining6Busy()
    }
}
