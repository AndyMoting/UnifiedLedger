package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId

/** Import sub-page of the Mine hub: bill intake card plus the pending-confirmation list. */
@Composable
internal fun DarkMineImportSubPage(
    controller: DarkMineController,
    onLaunchPick: (ImportFormatId) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onConfirm: (DarkImportCandidateItem) -> Unit,
    onRecheck: (DarkImportCandidateItem) -> Unit,
    onIgnore: (DarkImportCandidateItem) -> Unit,
    onConfirmAll: () -> Unit,
    onRecheckAllUnknown: () -> Unit,
    onLaunchTemplateDownload: () -> Unit,
    onSelectCategory: (ImportCandidateId, CategoryId) -> Unit,
    onSelectAccount: (ImportCandidateId, DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (ImportCandidateId, String) -> Unit,
    onUpdateAssetLegAmount: (ImportCandidateId, String) -> Unit,
    onUpdateCreditLegAmount: (ImportCandidateId, String) -> Unit,
    onRetryRefundOriginalOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nextCursor = controller.nextAfterCandidateId
    val sameMinuteTransferIds = darkSameMinuteSameAmountTransferCandidateIds(controller.pendingItems.map { it.row })
    LazyColumn(
        modifier = modifier.fillMaxSize().fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "dark-import-card") {
            DarkImportCard(
                controller = controller,
                onLaunchPick = onLaunchPick,
                onLaunchTemplateDownload = onLaunchTemplateDownload,
            )
        }
        if (controller.hasUnknownCommitState) {
            item(key = "dark-unknown-recovery") {
                DarkUnknownRecoveryCard(
                    controller = controller,
                    onRecheckAllUnknown = onRecheckAllUnknown,
                )
            }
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

/** Data sub-page: export, backup/restore, category management and catalog bootstrap entries. */
@Composable
internal fun DarkMineDataSubPage(
    controller: DarkMineController,
    exportAvailable: Boolean,
    backupAvailable: Boolean,
    restoreAvailable: Boolean,
    categoryManagementAvailable: Boolean,
    onOpenReadableExport: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    onOpenCategoryManagement: () -> Unit,
    onBootstrapCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DarkReadableExportEntryCard(
            available = exportAvailable,
            onOpen = onOpenReadableExport,
        )
        DarkBackupRestoreEntryCard(
            backupAvailable = backupAvailable,
            restoreAvailable = restoreAvailable,
            onOpen = onOpenBackupRestore,
        )
        DarkCategoryManagementEntryCard(
            available = categoryManagementAvailable,
            onOpen = onOpenCategoryManagement,
        )
        DarkCatalogBootstrapCard(
            controller = controller,
            onBootstrap = onBootstrapCatalog,
        )
    }
}

/** Appearance sub-page: the appearance mode and interface style segmented card. */
@Composable
internal fun DarkMineAppearanceSubPage(modifier: Modifier = Modifier) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DarkAppearanceSection()
    }
}
