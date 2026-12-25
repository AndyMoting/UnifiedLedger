package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth

@Composable
internal fun DarkImportPreviewPanel(
    controller: DarkMineController,
    onBack: () -> Unit,
    onToggleSelected: (ImportCandidateId) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onToggleFilterUnbooked: () -> Unit,
    onToggleFilterUnlinked: () -> Unit,
    onToggleFilterOnlyExpenseAndIncome: () -> Unit,
    onSelectCategory: (ImportCandidateId, CategoryId) -> Unit,
    onSelectAccount: (ImportCandidateId, DarkImportAccountSlot, AccountId) -> Unit,
    onConfirmBatch: () -> Unit,
    onRecheckUnknown: () -> Unit,
    onContinueRemaining: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenLedgerMonth: (YearMonth) -> Unit = {},
    onToggleFilterUnselected: () -> Unit = {},
    onBatchAssignAccount: (AccountId) -> Unit = {},
    onSelectOriginalTransaction: (ImportCandidateId, String) -> Unit = { _, _ -> },
    onUpdateAssetLegAmount: (ImportCandidateId, String) -> Unit = { _, _ -> },
    onUpdateCreditLegAmount: (ImportCandidateId, String) -> Unit = { _, _ -> },
    onRetryRefundOriginalOptions: () -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    var nonSelectableExpanded by rememberSaveable { mutableStateOf(false) }
    var accountAssignExpanded by rememberSaveable { mutableStateOf(false) }
    var rejectedExpanded by rememberSaveable { mutableStateOf(false) }
    val visible = controller.visiblePreviewItems
    val sameMinuteTransferIds = darkSameMinuteSameAmountTransferCandidateIds(visible.map { it.row })
    val selectable = visible.filter { it.selectable }
    val nonSelectable = visible.filterNot { it.selectable }
    val selectedCount = controller.selectedCandidateIds.size
    val selectedVisibleCount = visible.count { it.candidateId in controller.selectedCandidateIds }
    val allSelectableCount = controller.pendingItems.count { it.selectable }
    val selectionReadiness =
        darkPreviewSelectionReadiness(
            selectedCandidateIds = controller.selectedCandidateIds,
            pendingItems = controller.pendingItems,
            decisionFor = controller::decisionFor,
            accounts = controller.accounts,
        )
    val batchConfirmed = controller.batchSummary?.confirmed ?: 0
    val showFilterAndBatchControls =
        darkPreviewShowFilterAndBatchControls(
            batchRunning = controller.batchRunning,
            batchConfirmed = batchConfirmed,
            selectableCount = allSelectableCount,
        )
    val completionFooter =
        darkPreviewIsCompletionFooter(
            batchRunning = controller.batchRunning,
            batchConfirmed = batchConfirmed,
            visibleSelectableCount = selectable.size,
        )
    val tightCompletion =
        darkPreviewUseTightCompletionLayout(
            completionFooter = completionFooter,
            nonSelectableCount = nonSelectable.size,
            batchUnknownPending = controller.batchUnknownItem != null,
        )
    val listState = rememberLazyListState()
    var handledBatchCompletionVersion by remember { mutableStateOf(controller.batchCompletionVersion) }
    LaunchedEffect(controller.batchCompletionVersion) {
        val version = controller.batchCompletionVersion
        if (version > handledBatchCompletionVersion) {
            val shouldScroll =
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = handledBatchCompletionVersion,
                    currentVersion = version,
                    hasBatchSummary = controller.batchSummary != null,
                )
            handledBatchCompletionVersion = version
            if (shouldScroll) listState.animateScrollToItem(0)
        }
    }
    val hiddenHint =
        darkPreviewHiddenHint(
            allItems = controller.pendingItems,
            visibleItems = visible,
            filterOnlyExpenseAndIncome = controller.filterOnlyExpenseAndIncome,
        )
    Column(modifier = modifier.fillMaxSize().background(colors.bg)) {
        DarkImportPreviewHeader(
            controller = controller,
            visibleCount = visible.size,
            selectedVisibleCount = selectedVisibleCount,
            hiddenHint = hiddenHint,
            showFilterAndBatchControls = showFilterAndBatchControls,
            selectable = selectable,
            accountAssignExpanded = accountAssignExpanded,
            onToggleAccountAssignExpanded = { accountAssignExpanded = !accountAssignExpanded },
            onCollapseAccountAssign = { accountAssignExpanded = false },
            onBack = onBack,
            onToggleFilterUnbooked = onToggleFilterUnbooked,
            onToggleFilterUnlinked = onToggleFilterUnlinked,
            onToggleFilterOnlyExpenseAndIncome = onToggleFilterOnlyExpenseAndIncome,
            onToggleFilterUnselected = onToggleFilterUnselected,
            onSelectAll = onSelectAll,
            onBatchAssignAccount = onBatchAssignAccount,
        )
        DarkImportPreviewList(
            controller = controller,
            listState = listState,
            tightCompletion = tightCompletion,
            completionFooter = completionFooter,
            selectable = selectable,
            nonSelectable = nonSelectable,
            sameMinuteTransferIds = sameMinuteTransferIds,
            nonSelectableExpanded = nonSelectableExpanded,
            onToggleNonSelectableExpanded = { nonSelectableExpanded = !nonSelectableExpanded },
            rejectedExpanded = rejectedExpanded,
            onToggleRejectedExpanded = { rejectedExpanded = !rejectedExpanded },
            onRecheckUnknown = onRecheckUnknown,
            onContinueRemaining = onContinueRemaining,
            onOpenLedgerMonth = onOpenLedgerMonth,
            onToggleSelected = onToggleSelected,
            onSelectCategory = onSelectCategory,
            onSelectAccount = onSelectAccount,
            onSelectOriginalTransaction = onSelectOriginalTransaction,
            onUpdateAssetLegAmount = onUpdateAssetLegAmount,
            onUpdateCreditLegAmount = onUpdateCreditLegAmount,
            onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
        )
        DarkImportPreviewFooter(
            controller = controller,
            selectedCount = selectedCount,
            selectedVisibleCount = selectedVisibleCount,
            visibleSelectableCount = selectable.size,
            selectionIncompleteCount = selectionReadiness.incompleteCount,
            showFilterAndBatchControls = showFilterAndBatchControls,
            completionFooter = completionFooter,
            onConfirmBatch = onConfirmBatch,
            onOpenLedgerMonth = onOpenLedgerMonth,
            onBack = onBack,
        )
    }
}
