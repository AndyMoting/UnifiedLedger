package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

@Composable
internal fun DarkMineStepContent(
    modifier: Modifier,
    controller: DarkMineController,
    scope: CoroutineScope,
    handleBack: () -> Unit,
    hubPage: DarkMineHubPage,
    onHubPageChange: (DarkMineHubPage) -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    shareDeliveryId: String?,
    onShareDeliverySettled: (String?) -> Unit,
    onUnknownStateChange: (DarkMineUnknownState) -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit,
    exportAvailable: Boolean,
    exportController: DarkReadableExportController,
    restoredExportWasRunning: Boolean,
    exportInterruptedNoticeVisible: Boolean,
    backupRestoreController: DarkBackupRestoreController,
    categoryManagementController: DarkCategoryManagementController,
    importSessionController: DarkImportSessionController,
    gateway: DarkImportGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    recurringBillGateway: DarkRecurringBillGateway? = null,
    isTagMerchantBusy: () -> Boolean,
    importSessionBusy: Boolean,
    importSessionUnknown: Boolean,
    onSavedTemplateDownloadRunningChange: (Boolean) -> Unit,
    onTagMerchantBusyChange: (Boolean) -> Unit,
    scheduleDraftPersist: (ImportCandidateId) -> Unit,
    latestCatalogChanged: () -> Unit,
) {
    Box(modifier = modifier) {
        when (controller.step) {
            DarkMineStep.ENTRY ->
                DarkMineEntryStep(
                    controller = controller,
                    scope = scope,
                    hubPage = hubPage,
                    onHubPageChange = onHubPageChange,
                    onOpenRecycleBin = onOpenRecycleBin,
                    shareDeliveryId = shareDeliveryId,
                    onShareDeliverySettled = onShareDeliverySettled,
                    exportAvailable = exportAvailable,
                    backupRestoreController = backupRestoreController,
                    categoryManagementController = categoryManagementController,
                    gateway = gateway,
                    tagMerchantGateway = tagMerchantGateway,
                    recurringBillGateway = recurringBillGateway,
                    onSavedTemplateDownloadRunningChange = onSavedTemplateDownloadRunningChange,
                    scheduleDraftPersist = scheduleDraftPersist,
                )

            DarkMineStep.ACCOUNT_LINK ->
                DarkMineAccountLinkStep(
                    controller = controller,
                    scope = scope,
                    handleBack = handleBack,
                )

            DarkMineStep.PREVIEW ->
                DarkMinePreviewStep(
                    controller = controller,
                    scope = scope,
                    handleBack = handleBack,
                    backupRestoreController = backupRestoreController,
                    categoryManagementController = categoryManagementController,
                    isTagMerchantBusy = isTagMerchantBusy,
                    importSessionBusy = importSessionBusy,
                    importSessionUnknown = importSessionUnknown,
                    onShareDeliverySettled = onShareDeliverySettled,
                    onUnknownStateChange = onUnknownStateChange,
                    onOpenLedgerMonth = onOpenLedgerMonth,
                    scheduleDraftPersist = scheduleDraftPersist,
                )

            DarkMineStep.BACKUP_RESTORE ->
                DarkMineBackupRestoreHost(
                    controller = backupRestoreController,
                    onBack = handleBack,
                )

            DarkMineStep.CATEGORY_MANAGEMENT ->
                DarkMineCategoryManagementHost(
                    controller = categoryManagementController,
                    onBack = handleBack,
                )

            DarkMineStep.TAG_MERCHANT_MANAGER ->
                DarkMineTagMerchantHost(
                    gateway = tagMerchantGateway,
                    onDismiss = handleBack,
                    onCatalogChanged = latestCatalogChanged,
                    onBusyChanged = onTagMerchantBusyChange,
                )

            DarkMineStep.IMPORT_SESSION_MANAGEMENT ->
                DarkMineImportSessionHost(
                    controller = importSessionController,
                    onBack = handleBack,
                )

            DarkMineStep.READABLE_EXPORT ->
                DarkMineReadableExportHost(
                    exportController = exportController,
                    restoredExportWasRunning = restoredExportWasRunning,
                    exportInterruptedNoticeVisible = exportInterruptedNoticeVisible,
                    onBack = handleBack,
                )
        }
    }
}

@Composable
private fun DarkMineEntryStep(
    controller: DarkMineController,
    scope: CoroutineScope,
    hubPage: DarkMineHubPage,
    onHubPageChange: (DarkMineHubPage) -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    shareDeliveryId: String?,
    onShareDeliverySettled: (String?) -> Unit,
    exportAvailable: Boolean,
    backupRestoreController: DarkBackupRestoreController,
    categoryManagementController: DarkCategoryManagementController,
    gateway: DarkImportGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    recurringBillGateway: DarkRecurringBillGateway?,
    onSavedTemplateDownloadRunningChange: (Boolean) -> Unit,
    scheduleDraftPersist: (ImportCandidateId) -> Unit,
) {
    val onLaunchPick: (ImportFormatId) -> Unit = { format ->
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
    }
    when (hubPage) {
        DarkMineHubPage.HUB ->
            DarkMineHubScreen(
                controller = controller,
                sessionManagementAvailable = gateway?.sessionManagementAvailable == true,
                tagMerchantManagementAvailable =
                    tagMerchantGateway?.catalogAvailable == true ||
                        tagMerchantGateway?.counterpartyAvailable == true,
                onOpenImport = { onHubPageChange(DarkMineHubPage.IMPORT) },
                onOpenBatches = controller::openImportSessionManagement,
                onOpenData = { onHubPageChange(DarkMineHubPage.DATA) },
                onOpenRecurringBills = { onHubPageChange(DarkMineHubPage.RECURRING_BILLS) },
                onOpenTagMerchant = controller::openTagMerchantManager,
                onOpenAppearance = { onHubPageChange(DarkMineHubPage.APPEARANCE) },
                onOpenRecycleBin = onOpenRecycleBin,
            )

        DarkMineHubPage.IMPORT ->
            DarkMineImportSubPage(
                controller = controller,
                onLaunchPick = onLaunchPick,
                onRefresh = { scope.launch { controller.loadPending() } },
                onLoadMore = { scope.launch { controller.loadMore() } },
                onConfirm = { item -> scope.launch { controller.confirmCandidate(item) } },
                onRecheck = { item -> scope.launch { controller.recheckUnknown(item) } },
                onIgnore = { item -> scope.launch { controller.ignoreCandidate(item) } },
                onConfirmAll = { scope.launch { controller.confirmAllReadyPending() } },
                onRecheckAllUnknown = { scope.launch { controller.recheckAllUnknown() } },
                onLaunchTemplateDownload = {
                    controller.launchTemplateDownload()
                    onSavedTemplateDownloadRunningChange(controller.templateDownloadRunning)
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

        DarkMineHubPage.DATA ->
            DarkMineDataSubPage(
                controller = controller,
                exportAvailable = exportAvailable,
                backupAvailable = backupRestoreController.backupAvailable,
                restoreAvailable = backupRestoreController.restoreAvailable,
                categoryManagementAvailable = categoryManagementController.available,
                onOpenReadableExport = controller::openReadableExport,
                onOpenBackupRestore = { controller.openBackupRestore() },
                onOpenCategoryManagement = controller::openCategoryManagement,
                onBootstrapCatalog = { scope.launch { controller.bootstrapCatalog() } },
            )

        DarkMineHubPage.RECURRING_BILLS ->
            DarkRecurringBillScreen(
                gateway = recurringBillGateway,
                onBack = { onHubPageChange(DarkMineHubPage.HUB) },
            )

        DarkMineHubPage.APPEARANCE -> DarkMineAppearanceSubPage()
    }
}

@Composable
private fun DarkMineAccountLinkStep(
    controller: DarkMineController,
    scope: CoroutineScope,
    handleBack: () -> Unit,
) {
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
}

@Composable
private fun DarkMinePreviewStep(
    controller: DarkMineController,
    scope: CoroutineScope,
    handleBack: () -> Unit,
    backupRestoreController: DarkBackupRestoreController,
    categoryManagementController: DarkCategoryManagementController,
    isTagMerchantBusy: () -> Boolean,
    importSessionBusy: Boolean,
    importSessionUnknown: Boolean,
    onShareDeliverySettled: (String?) -> Unit,
    onUnknownStateChange: (DarkMineUnknownState) -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit,
    scheduleDraftPersist: (ImportCandidateId) -> Unit,
) {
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
                isTagMerchantBusy = isTagMerchantBusy,
                navigate = { onOpenLedgerMonth(month) },
            )
        },
        onRetryRefundOriginalOptions = { scope.launch { controller.retryRefundOriginalOptions() } },
    )
}
