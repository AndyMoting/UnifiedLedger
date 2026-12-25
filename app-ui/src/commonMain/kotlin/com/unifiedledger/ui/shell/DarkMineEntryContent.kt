package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkMineTopBar(onBack: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = DARK_MINE_LABEL,
            color = colors.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun DarkMineContent(
    controller: DarkMineController,
    exportAvailable: Boolean,
    onLaunchPick: (ImportFormatId) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onConfirm: (DarkImportCandidateItem) -> Unit,
    onRecheck: (DarkImportCandidateItem) -> Unit,
    onIgnore: (DarkImportCandidateItem) -> Unit,
    onConfirmAll: () -> Unit,
    onRecheckAllUnknown: () -> Unit = {},
    onBootstrapCatalog: () -> Unit,
    onOpenReadableExport: () -> Unit,
    backupAvailable: Boolean = false,
    restoreAvailable: Boolean = false,
    onOpenBackupRestore: () -> Unit = {},
    categoryManagementAvailable: Boolean = false,
    onOpenCategoryManagement: () -> Unit = {},
    sessionManagementAvailable: Boolean = false,
    onOpenImportSessionManagement: () -> Unit = {},
    tagMerchantManagementAvailable: Boolean = false,
    onOpenTagMerchantManager: () -> Unit = {},
    onLaunchTemplateDownload: () -> Unit = {},
    onSelectCategory: (ImportCandidateId, CategoryId) -> Unit = { candidateId, categoryId -> controller.selectCategory(candidateId, categoryId) },
    onSelectAccount: (ImportCandidateId, DarkImportAccountSlot, AccountId) -> Unit = { candidateId, slot, accountId ->
        controller.selectAccount(candidateId, slot, accountId)
    },
    onSelectOriginalTransaction: (ImportCandidateId, String) -> Unit = { candidateId, text ->
        controller.selectOriginalTransaction(candidateId, text)
    },
    onUpdateAssetLegAmount: (ImportCandidateId, String) -> Unit = { candidateId, text ->
        controller.updateAssetLegAmount(candidateId, text)
    },
    onUpdateCreditLegAmount: (ImportCandidateId, String) -> Unit = { candidateId, text ->
        controller.updateCreditLegAmount(candidateId, text)
    },
    onRetryRefundOriginalOptions: () -> Unit = {},
) {
    val nextCursor = controller.nextAfterCandidateId
    val sameMinuteTransferIds = darkSameMinuteSameAmountTransferCandidateIds(controller.pendingItems.map { it.row })
    LazyColumn(
        modifier = Modifier.fillMaxSize().fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "dark-import-card") {
            DarkImportCard(
                controller = controller,
                onLaunchPick = onLaunchPick,
                onLaunchTemplateDownload = onLaunchTemplateDownload,
            )
        }
        if (sessionManagementAvailable) {
            item(key = DARK_MINE_IMPORT_SESSION_CARD_KEY) {
                DarkImportSessionEntryCard(
                    onOpen = onOpenImportSessionManagement,
                    enabled = controller.importSessionEntryEnabled,
                )
            }
        }
        if (controller.hasUnknownCommitState) {
            item(key = "dark-unknown-recovery") {
                DarkUnknownRecoveryCard(
                    controller = controller,
                    onRecheckAllUnknown = onRecheckAllUnknown,
                )
            }
        }
        item(key = DARK_MINE_APPEARANCE_CARD_KEY) {
            DarkAppearanceSection()
        }
        item(key = DARK_MINE_READABLE_EXPORT_CARD_KEY) {
            DarkReadableExportEntryCard(
                available = exportAvailable,
                onOpen = onOpenReadableExport,
            )
        }
        item(key = DARK_MINE_BACKUP_RESTORE_CARD_KEY) {
            DarkBackupRestoreEntryCard(
                backupAvailable = backupAvailable,
                restoreAvailable = restoreAvailable,
                onOpen = onOpenBackupRestore,
            )
        }
        item(key = DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY) {
            DarkCategoryManagementEntryCard(
                available = categoryManagementAvailable,
                onOpen = onOpenCategoryManagement,
            )
        }
        if (tagMerchantManagementAvailable) {
            item(key = DARK_MINE_TAG_MERCHANT_CARD_KEY) {
                DarkTagMerchantEntryCard(
                    onOpen = onOpenTagMerchantManager,
                    enabled = controller.tagMerchantEntryEnabled,
                )
            }
        }
        item(key = DARK_MINE_CATALOG_BOOTSTRAP_CARD_KEY) {
            DarkCatalogBootstrapCard(controller = controller, onBootstrap = onBootstrapCatalog)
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
