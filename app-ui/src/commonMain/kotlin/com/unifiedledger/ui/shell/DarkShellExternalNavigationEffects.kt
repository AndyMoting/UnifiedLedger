package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.unifiedledger.ui.ExternalNavigationChannel
import com.unifiedledger.ui.ExternalNavigationRequest
import com.unifiedledger.ui.ShareRejectionReason
import kotlinx.datetime.YearMonth

@Composable
internal fun DarkShellExternalNavigationEffects(
    selectedTab: DarkShellTab,
    showMine: Boolean,
    entrySheetRequestKey: Int,
    pendingShareDeliveryId: String?,
    shellBusyState: DarkShellBusyState,
    restoreTerminal: DarkRestoreTerminalState?,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    editorReadinessPending: Boolean,
    mineReadinessPending: Boolean,
    pendingExternalNavigationEncoded: String?,
    importGateway: DarkImportGateway?,
    externalNavigationChannel: ExternalNavigationChannel?,
    inboundHostToken: Any?,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onQuickEntryReadyChange: (Boolean) -> Unit,
    onSelectedDetailIdChange: (String?) -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onSelectedAccountChange: (DarkAssetAccountItem?) -> Unit,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onEntrySheetInitialKindNameChange: (String) -> Unit,
    onEntrySheetRequestKeyChange: (Int) -> Unit,
    onPendingShareDeliveryIdChange: (String?) -> Unit,
    onShellBusyStateChange: (DarkShellBusyState) -> Unit,
    onPendingExternalNavigationEncodedChange: (String?) -> Unit,
    onShareRejectionChange: (ShareRejectionReason?) -> Unit,
    onExternalNavigation: (ExternalNavigationRequest) -> Unit,
    onExternalNavigationApplied: () -> Unit,
) {
    val pendingExternalNavigation = darkDecodeExternalNavigationRequest(pendingExternalNavigationEncoded)
    val latestOnExternalNavigation by rememberUpdatedState(onExternalNavigation)
    val applyExternalNavigation: (ExternalNavigationRequest) -> Unit = { request ->
        onShareRejectionChange(null)
        val outcome = resolveDarkShellExternalNavigation(selectedTab, request)
        onSelectedTabChange(outcome.selectedTab)
        if (showMine != outcome.showMine) {
            onShowMineChange(outcome.showMine)
            onMineReadyChange(false)
        }
        onShowEntrySheetChange(outcome.showEntrySheet)
        onShowSearchChange(outcome.showSearch)
        onShowRecycleBinChange(false)
        onRecycleSubmittingChange(false)
        onQuickEntryReadyChange(false)
        if (outcome.clearDetail) {
            onSelectedDetailIdChange(null)
            onDetailSubmittingChange(false)
        }
        if (outcome.clearAccount) onSelectedAccountChange(null)
        if (outcome.resetLedgerMonth) onLedgerRequestedMonthChange(null)
        outcome.pendingEntryType?.let { entryType ->
            onEntrySheetInitialKindNameChange(darkEntryKindForEntryType(entryType).name)
        }
        if (outcome.showEntrySheet) {
            onEntrySheetRequestKeyChange(darkNextEntrySheetRequestKey(request, entrySheetRequestKey))
        }
        val previousDeliveryId = pendingShareDeliveryId
        val nextDeliveryId = outcome.pendingShareDeliveryId
        if (previousDeliveryId != null && previousDeliveryId != nextDeliveryId) {
            importGateway?.releaseSharedImport(previousDeliveryId)
        }
        onPendingShareDeliveryIdChange(nextDeliveryId)
        if (outcome.showEntrySheet) {
            onShellBusyStateChange(
                shellBusyState.copy(
                    quickEntryHasUnsavedInput = false,
                    quickEntryBusy = false,
                    quickEntryUnknownCommit = false,
                ),
            )
        }
        onExternalNavigationApplied()
        latestOnExternalNavigation(request)
    }
    val latestApplyExternalNavigation = rememberUpdatedState(applyExternalNavigation)
    val latestBusyState = rememberUpdatedState(shellBusyState)
    val latestEditorReadinessPending = rememberUpdatedState(editorReadinessPending)
    val latestMineReadinessPending = rememberUpdatedState(mineReadinessPending)
    val latestRestoreTerminal = rememberUpdatedState(restoreTerminal)
    val latestShareRejectionChange = rememberUpdatedState(onShareRejectionChange)
    val incomingNavigationHandler =
        rememberUpdatedState<(ExternalNavigationRequest) -> Unit> { request ->
            if (latestRestoreTerminal.value != null) {
                (request as? ExternalNavigationRequest.OpenImport)?.let { shared ->
                    if (shared.deliveryId != pendingShareDeliveryId) {
                        importGateway?.releaseSharedImport(shared.deliveryId)
                    }
                }
            } else if (
                darkShellShouldDeferExternalNavigation(
                    request,
                    latestBusyState.value,
                    latestEditorReadinessPending.value,
                    latestMineReadinessPending.value,
                    restoreTerminalActive = false,
                    detailSubmitting = detailSubmitting,
                    recycleSubmitting = recycleSubmitting,
                )
            ) {
                // M-05: only release a previously deferred, un-claimed share request that is being
                // replaced; never release the share delivery Mine has already claimed/in-flight.
                darkReleasedShareDeliveryOnDefer(pendingExternalNavigation, request, pendingShareDeliveryId)
                    ?.let { dropped -> importGateway?.releaseSharedImport(dropped) }
                onPendingExternalNavigationEncodedChange(darkEncodeExternalNavigationRequest(request))
            } else {
                latestApplyExternalNavigation.value(request)
            }
        }

    DisposableEffect(externalNavigationChannel, inboundHostToken) {
        externalNavigationChannel?.subscribe(inboundHostToken) { request ->
            incomingNavigationHandler.value(request)
        }
        externalNavigationChannel?.subscribeShareRejections(inboundHostToken) { reason ->
            latestShareRejectionChange.value(reason)
        }
        onDispose {
            externalNavigationChannel?.subscribe(inboundHostToken, null)
            externalNavigationChannel?.subscribeShareRejections(inboundHostToken, null)
        }
    }
    LaunchedEffect(pendingExternalNavigation, shellBusyState, editorReadinessPending, mineReadinessPending, restoreTerminal, detailSubmitting, recycleSubmitting) {
        val pending = pendingExternalNavigation
        if (
            darkShellShouldDrainDeferredNavigation(
                shellBusyState,
                pending,
                editorReadinessPending,
                mineReadinessPending,
                restoreTerminalActive = restoreTerminal != null,
                detailSubmitting = detailSubmitting,
                recycleSubmitting = recycleSubmitting,
            )
        ) {
            onPendingExternalNavigationEncodedChange(null)
            latestApplyExternalNavigation.value(pending!!)
        }
    }
}
