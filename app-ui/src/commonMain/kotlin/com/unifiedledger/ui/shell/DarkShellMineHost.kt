package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.datetime.YearMonth

@Composable
internal fun DarkShellMineScreenHost(
    importGateway: DarkImportGateway?,
    readGateway: DarkLedgerReadGateway?,
    readableExportGateway: DarkReadableExportGateway?,
    backupRestoreGateway: DarkBackupRestoreGateway?,
    catalogGateway: DarkCatalogGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    recurringBillGateway: DarkRecurringBillGateway? = null,
    ledgerGenerationKey: Int,
    restoreConfirmHost: DarkBackupRestoreHost?,
    pendingOperationsHost: DarkPendingOperationsHost,
    topOverlay: DarkShellOverlay?,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit,
    pendingShareDeliveryId: String?,
    shellBusyState: DarkShellBusyState,
    dataVersion: Int,
    hoistedUnknownState: DarkMineUnknownState,
    hoistedUnknownRequestsEncoded: String,
    hoistedUnknownRouteRequestsEncoded: String,
    hoistedBatchUnknownItemEncoded: String,
    hoistedBatchConfirmedAt: String,
    pendingExternalNavigationEncoded: String?,
    navigation: DarkShellNavigation,
    showMine: Boolean,
    onSelectedTabChange: (DarkShellTab) -> Unit,
    onShowMineChange: (Boolean) -> Unit,
    onMineReadyChange: (Boolean) -> Unit,
    onPendingShareDeliveryIdChange: (String?) -> Unit,
    onShellBusyStateChange: (DarkShellBusyState) -> Unit,
    onDataVersionChange: (Int) -> Unit,
    onIncrementDataVersion: () -> Unit,
    onLedgerGenerationKeyChange: (Int) -> Unit,
    onHoistedUnknownRequestsEncodedChange: (String) -> Unit,
    onHoistedUnknownRouteRequestsEncodedChange: (String) -> Unit,
    onHoistedBatchUnknownItemEncodedChange: (String) -> Unit,
    onHoistedBatchConfirmedAtChange: (String) -> Unit,
    onLedgerRequestedMonthChange: (YearMonth?) -> Unit,
    onToastMessageChange: (String?) -> Unit,
    onRestoreTerminalEncodedChange: (String?) -> Unit,
    onPendingExternalNavigationEncodedChange: (String?) -> Unit,
    onShowEntrySheetChange: (Boolean) -> Unit,
    onSelectedDetailIdChange: (String?) -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onSelectedAccountChange: (DarkAssetAccountItem?) -> Unit,
    onShowSearchChange: (Boolean) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onClearRemaining6Overlays: () -> Unit,
    onClearQuickEntryPrefill: () -> Unit,
    onResetRemaining6Busy: () -> Unit,
    onCatalogChanged: () -> Unit,
    onRestoreCommitted: () -> Unit,
) {
    val latestIncrementDataVersion = rememberUpdatedState(onIncrementDataVersion)
    val latestOnCatalogChanged = rememberUpdatedState(onCatalogChanged)
    val currentPendingShareDeliveryId = rememberUpdatedState(pendingShareDeliveryId)
    val currentShellBusyState = rememberUpdatedState(shellBusyState)
    val currentDataVersion = rememberUpdatedState(dataVersion)
    val currentLedgerGenerationKey = rememberUpdatedState(ledgerGenerationKey)
    val currentHoistedUnknownRequests = rememberUpdatedState(hoistedUnknownRequestsEncoded)
    val currentHoistedUnknownRoutes = rememberUpdatedState(hoistedUnknownRouteRequestsEncoded)
    val currentHoistedBatchItem = rememberUpdatedState(hoistedBatchUnknownItemEncoded)
    val currentHoistedBatchConfirmedAt = rememberUpdatedState(hoistedBatchConfirmedAt)
    val currentPendingExternalNavigation = rememberUpdatedState(pendingExternalNavigationEncoded)
    val currentNavigation = rememberUpdatedState(navigation)
    val currentShowMine = rememberUpdatedState(showMine)

    fun incrementDataVersion() {
        latestIncrementDataVersion.value()
    }

    key(ledgerGenerationKey) {
        DarkMineScreen(
            gateway = importGateway,
            onBack = {
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onShellBusyStateChange(darkResetMineBusy(currentShellBusyState.value))
                val next = currentNavigation.value.closeMine()
                onSelectedTabChange(next.selectedTab)
                onMineReadyChange(false)
                onShowMineChange(next.showMine)
            },
            onConfirmSuccess = { month ->
                incrementDataVersion()
                onToastMessageChange("已确认入账")
                if (month != null) onLedgerRequestedMonthChange(month)
            },
            readGateway = readGateway,
            onCatalogChanged = { incrementDataVersion() },
            onCatalogBootstrapChanged = {
                incrementDataVersion()
                latestOnCatalogChanged.value()
            },
            onOpenLedgerMonth = { month ->
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onShellBusyStateChange(darkResetMineBusy(currentShellBusyState.value))
                onLedgerRequestedMonthChange(month)
                val next = currentNavigation.value.selectTab(DarkShellTab.LEDGER)
                onSelectedTabChange(next.selectedTab)
                onMineReadyChange(false)
                onShowMineChange(next.showMine)
            },
            readableExportGateway = readableExportGateway,
            backupRestoreGateway = backupRestoreGateway,
            onRestoreCommitted = {
                val restored =
                    darkShellRestoreCommitTransition(
                        currentDataVersion.value,
                        currentLedgerGenerationKey.value,
                        currentShellBusyState.value,
                    )
                onDataVersionChange(restored.dataVersion)
                onLedgerGenerationKeyChange(restored.ledgerGenerationKey)
                onHoistedUnknownRequestsEncodedChange(restored.hoistedUnknownRequestsEncoded)
                onHoistedUnknownRouteRequestsEncodedChange(restored.hoistedUnknownRouteRequestsEncoded)
                onHoistedBatchUnknownItemEncodedChange(restored.hoistedBatchUnknownItemEncoded)
                onHoistedBatchConfirmedAtChange(restored.hoistedBatchConfirmedAt)
                onShellBusyStateChange(restored.shellBusyState)
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onMineReadyChange(false)
                onToastMessageChange("恢复已完成，新账本已就绪")
                onRestoreCommitted()
            },
            onRestoreTerminal = { terminal ->
                onRestoreTerminalEncodedChange(darkEncodeRestoreTerminalState(terminal))
                val pendingExt =
                    darkDecodeExternalNavigationRequest(currentPendingExternalNavigation.value)
                darkReleasedShareDeliveryOnReplace(pendingExt, null)
                    ?.let { dropped -> importGateway?.releaseSharedImport(dropped) }
                onPendingExternalNavigationEncodedChange(null)
                currentPendingShareDeliveryId.value?.let { deliveryId ->
                    importGateway?.releaseSharedImport(deliveryId)
                }
                onPendingShareDeliveryIdChange(null)
                onShowEntrySheetChange(false)
                onShowSearchChange(false)
                onShowRecycleBinChange(false)
                onRecycleSubmittingChange(false)
                onDetailSubmittingChange(false)
                onSelectedDetailIdChange(null)
                onSelectedAccountChange(null)
                onClearRemaining6Overlays()
                onClearQuickEntryPrefill()
                onResetRemaining6Busy()
            },
            ledgerGenerationKey = ledgerGenerationKey,
            restoreConfirmHost = restoreConfirmHost,
            pendingOperationsHost = pendingOperationsHost,
            shellBusyState = shellBusyState,
            routeReplacementBusy = shellBusyState.routeReplacementBusy,
            routeReplacementUnresolved = shellBusyState.routeReplacementUnresolved,
            catalogGateway = catalogGateway,
            onReadableExportRunningChange = { running ->
                val current = currentShellBusyState.value
                val next = current.copy(exportRunning = running)
                if (next != current) onShellBusyStateChange(next)
            },
            backHandler = backHandler,
            backHandlerEnabled = topOverlay == null,
            shareDeliveryId = pendingShareDeliveryId,
            onShareDeliverySettled = { settledId ->
                onPendingShareDeliveryIdChange(
                    darkSettleShareDeliveryId(currentPendingShareDeliveryId.value, settledId),
                )
            },
            onImportActivityChange = { activity ->
                val current = currentShellBusyState.value
                val next = darkShellBusyStateFromActivity(current, activity)
                if (next != current) onShellBusyStateChange(next)
            },
            hoistedUnknownState = hoistedUnknownState,
            onUnknownStateChange = { state ->
                val requestsEncoded = darkEncodeUnknownRequests(state.unknownRequests)
                val routesEncoded = darkEncodeUnknownRouteRequests(state.unknownRouteRequests)
                val batchEncoded = state.batchUnknownItem?.let(::darkEncodeBatchItem).orEmpty()
                val confirmedAt = state.batchConfirmedAt.orEmpty()
                if (requestsEncoded != currentHoistedUnknownRequests.value) {
                    onHoistedUnknownRequestsEncodedChange(requestsEncoded)
                }
                if (routesEncoded != currentHoistedUnknownRoutes.value) {
                    onHoistedUnknownRouteRequestsEncodedChange(routesEncoded)
                }
                if (batchEncoded != currentHoistedBatchItem.value) {
                    onHoistedBatchUnknownItemEncodedChange(batchEncoded)
                }
                if (confirmedAt != currentHoistedBatchConfirmedAt.value) {
                    onHoistedBatchConfirmedAtChange(confirmedAt)
                }
            },
            onReady = { if (currentShowMine.value) onMineReadyChange(true) },
            tagMerchantGateway = tagMerchantGateway,
            recurringBillGateway = recurringBillGateway,
            onDataChanged = { incrementDataVersion() },
            onOpenRecycleBin = { onShowRecycleBinChange(true) },
        )
    }
}
