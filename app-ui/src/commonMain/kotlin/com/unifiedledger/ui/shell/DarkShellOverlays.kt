package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId

@Composable
internal fun DarkLedgerShellOverlays(
    showMine: Boolean,
    showEntrySheet: Boolean,
    entryGateway: DarkEntryGateway?,
    entrySheetInitialKind: DarkEntryKind,
    entrySheetRequestKey: Int,
    entryGenerationKey: String,
    entryPrefillOriginalTransactionId: TransactionId?,
    entryPrefillCounterpartyId: CounterpartyId?,
    entryPrefillAccountId: AccountId?,
    entryPrefill: DarkQuickEntryPrefill? = null,
    entryPrefillSuggestion: SuggestionPrefillCandidate? = null,
    dataVersion: Int,
    selectedAccount: DarkAssetAccountItem?,
    readGateway: DarkLedgerReadGateway?,
    reconciliationGateway: DarkReconciliationGateway?,
    reconciliationConfirmIdentityStore: DarkReconciliationConfirmIdentityStore?,
    reconciliationLedgerIdProvider: (() -> LedgerId?)?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    importGateway: DarkImportGateway?,
    lendingGateway: DarkLendingGateway?,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    showLendingPositions: Boolean,
    annotationEditTransactionId: TransactionId?,
    routeReplacementController: DarkRouteReplacementController?,
    routeReplacementUnresolved: Boolean,
    entryFrozenSnapshotStore: DarkEntryFrozenSnapshotStore?,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    selectedDetailTransactionId: TransactionId?,
    onDismissEntrySheet: () -> Unit,
    onEntryBusyChanged: (Boolean) -> Unit,
    onEntrySaved: () -> Unit,
    onEntryActivityChange: (DarkQuickEntryActivityState) -> Unit,
    onDismissAccount: () -> Unit,
    onStartAccountQuickEntry: (AccountId, DarkEntryKind) -> Unit,
    onAccountFlowBackHandlerChanged: ((() -> Boolean)?) -> Unit,
    onReconciliationBusyChanged: (Boolean) -> Unit,
    onCloseSearch: () -> Unit,
    onCloseRecycleBin: () -> Unit,
    onDismissLendingPositions: () -> Unit,
    onStartLend: (CounterpartyId?) -> Unit,
    onStartCollect: (CounterpartyId?) -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onDismissDetail: () -> Unit,
    onDetailSubmittingChange: (Boolean) -> Unit,
    onRecycleSubmittingChange: (Boolean) -> Unit,
    onStartRefund: (TransactionId) -> Unit,
    onEditAnnotations: (TransactionId) -> Unit,
    onOpenRouteReplacement: (TransactionId) -> Unit,
    onDismissAnnotationEdit: () -> Unit,
    onAnnotationSubmittingChange: (Boolean) -> Unit,
    onAnnotationSaved: () -> Unit,
    onDismissRouteReplacement: () -> Unit,
    onEditSuccess: () -> Unit,
    onVoidSuccess: () -> Unit,
    onRestoreSuccess: () -> Unit,
    ledgerGenerationKey: Int = 0,
    onDetailBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
) {
    // Draw order mirrors darkShellOverlayRenderOrder (lowest top-overlay priority first), so the
    // topmost surface is always the one Back dismisses first.

    if (showRecycleBin && darkShellOverlayVisible(DarkShellOverlay.RECYCLE_BIN, showMine)) {
        DarkRecycleBinSheet(
            gateway = readGateway,
            onClose = onCloseRecycleBin,
            reloadKey = dataVersion,
            onRestoreSuccess = onRestoreSuccess,
            modifier = Modifier.fillMaxSize(),
            unresolvedOperations = unresolvedOperations,
            onSubmittingChange = onRecycleSubmittingChange,
        )
    }

    if (showSearch && darkShellOverlayVisible(DarkShellOverlay.SEARCH, showMine)) {
        DarkSearchSheet(
            gateway = readGateway,
            onClose = onCloseSearch,
            onOpenTransaction = onOpenTransaction,
            modifier = Modifier.fillMaxSize().imePadding(),
            reloadKey = dataVersion,
            tagMerchantGateway = tagMerchantGateway,
        )
    }

    if (showLendingPositions && darkShellOverlayVisible(DarkShellOverlay.LENDING_POSITIONS, showMine)) {
        DarkLendingPositionsSheet(
            gateway = lendingGateway,
            onDismiss = onDismissLendingPositions,
            onStartLend = onStartLend,
            onStartCollect = onStartCollect,
            modifier = Modifier.fillMaxSize(),
            reloadKey = dataVersion,
        )
    }

    if (selectedAccount != null && darkShellOverlayVisible(DarkShellOverlay.ACCOUNT, showMine)) {
        key(selectedAccount.accountId.value) {
            DarkAccountFlowSheet(
                gateway = readGateway,
                account = selectedAccount,
                onDismiss = onDismissAccount,
                onOpenTransaction = onOpenTransaction,
                reloadKey = dataVersion,
                modifier = Modifier.fillMaxSize(),
                reconciliationGateway = reconciliationGateway,
                onBackHandlerChanged = onAccountFlowBackHandlerChanged,
                confirmIdentityStore = reconciliationConfirmIdentityStore,
                ledgerIdProvider = reconciliationLedgerIdProvider,
                onBusyChanged = onReconciliationBusyChanged,
                ledgerGenerationKey = entryGenerationKey.toIntOrNull() ?: 0,
                onStartQuickEntry = { kind, accountId -> onStartAccountQuickEntry(accountId, kind) },
            )
        }
    }

    if (selectedDetailTransactionId != null) {
        key(selectedDetailTransactionId.value) {
            DarkTransactionDetailSheet(
                gateway = readGateway,
                transactionId = selectedDetailTransactionId,
                onDismiss = onDismissDetail,
                onVoidSuccess = onVoidSuccess,
                onEditSuccess = onEditSuccess,
                reloadKey = dataVersion,
                modifier = Modifier.fillMaxSize(),
                unresolvedOperations = unresolvedOperations,
                onSubmittingChange = onDetailSubmittingChange,
                tagMerchantGateway = tagMerchantGateway,
                importGateway = importGateway,
                entryRefundAvailable = entryGateway?.refundEntryAvailable == true,
                onStartRefund = onStartRefund,
                onEditAnnotations = onEditAnnotations,
                onOpenRouteReplacement = onOpenRouteReplacement,
                ledgerGenerationKey = ledgerGenerationKey,
                onBackHandlerChange = onDetailBackHandlerChanged,
            )
        }
    }

    if (annotationEditTransactionId != null) {
        key(annotationEditTransactionId.value) {
            DarkAnnotationEditSheet(
                gateway = tagMerchantGateway,
                transactionId = annotationEditTransactionId,
                onDismiss = onDismissAnnotationEdit,
                onSaved = onAnnotationSaved,
                modifier = Modifier.fillMaxSize(),
                reloadKey = dataVersion,
                onSubmittingChange = onAnnotationSubmittingChange,
                onBusyChanged = onAnnotationSubmittingChange,
            )
        }
    }

    val routeController = routeReplacementController
    if (routeController != null) {
        if (
            darkRouteReplacementSheetVisible(
                entryVisible = routeController.entryVisible,
                loading = routeController.loading,
                unresolved = routeReplacementUnresolved,
            )
        ) {
            DarkRouteReplacementSheet(
                controller = routeController,
                onDismiss = {
                    if (routeController.canDismiss) onDismissRouteReplacement()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (showEntrySheet) {
        QuietQuickEntryEntrance(modifier = Modifier.fillMaxSize()) {
            DarkQuickEntrySheet(
                gateway = entryGateway,
                onDismiss = onDismissEntrySheet,
                onSaved = onEntrySaved,
                modifier = Modifier.fillMaxSize().imePadding(),
                reloadKey = dataVersion,
                initialKind = entrySheetInitialKind,
                navigationRequestKey = entrySheetRequestKey,
                onActivityChange = onEntryActivityChange,
                prefillOriginalTransactionId = entryPrefillOriginalTransactionId,
                prefillCounterpartyId = entryPrefillCounterpartyId,
                prefillAccountId = entryPrefillAccountId,
                prefill = entryPrefill,
                prefillSuggestion = entryPrefillSuggestion,
                frozenSnapshotStore = entryFrozenSnapshotStore,
                ledgerGenerationKey = entryGenerationKey,
                onBusyChanged = onEntryBusyChanged,
            )
        }
    }
}
