package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth

@Composable
internal fun ColumnScope.DarkImportPreviewList(
    controller: DarkMineController,
    listState: LazyListState,
    tightCompletion: Boolean,
    completionFooter: Boolean,
    selectable: List<DarkImportCandidateItem>,
    nonSelectable: List<DarkImportCandidateItem>,
    sameMinuteTransferIds: Set<ImportCandidateId>,
    nonSelectableExpanded: Boolean,
    onToggleNonSelectableExpanded: () -> Unit,
    rejectedExpanded: Boolean,
    onToggleRejectedExpanded: () -> Unit,
    onRecheckUnknown: () -> Unit,
    onContinueRemaining: () -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit,
    onToggleSelected: (ImportCandidateId) -> Unit,
    onSelectCategory: (ImportCandidateId, CategoryId) -> Unit,
    onSelectAccount: (ImportCandidateId, DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (ImportCandidateId, String) -> Unit,
    onUpdateAssetLegAmount: (ImportCandidateId, String) -> Unit,
    onUpdateCreditLegAmount: (ImportCandidateId, String) -> Unit,
    onRetryRefundOriginalOptions: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    LazyColumn(
        state = listState,
        modifier =
            if (tightCompletion) {
                Modifier.weight(1f, fill = false).fillMaxWidth()
            } else {
                Modifier.weight(1f).fillMaxWidth()
            },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (controller.intakeRejectedLines.isNotEmpty()) {
            item(key = "preview-intake-rejected") {
                DarkImportRejectedDisclosure(
                    lines = controller.intakeRejectedLines,
                    rejectedCount = controller.intakeRejectedCount,
                    expanded = rejectedExpanded,
                    onToggle = onToggleRejectedExpanded,
                )
            }
        }
        controller.pendingError?.let { error ->
            item(key = "preview-error") {
                DarkMineNotice(text = error, error = true)
            }
        }
        controller.batchSummary?.let { summary ->
            item(key = "preview-batch-result") {
                DarkImportBatchResultCard(
                    controller = controller,
                    summary = summary,
                    showOpenLedgerAction =
                        darkPreviewShowResultCardOpenLedgerAction(
                            footerActionCompletion = completionFooter,
                            batchConfirmed = summary.confirmed,
                            latestConfirmedMonth = controller.batchLatestConfirmedMonth,
                        ),
                    onRecheckUnknown = onRecheckUnknown,
                    onContinueRemaining = onContinueRemaining,
                    onOpenLedgerMonth = onOpenLedgerMonth,
                )
            }
        }
        controller.batchMessage?.let { message ->
            item(key = "preview-batch-message") {
                DarkMineNotice(text = message, error = true)
            }
        }
        if (controller.batchSummary == null && controller.batchUnknownItem != null) {
            item(key = "preview-batch-unknown-recovery") {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.signal, RoundedCornerShape(18.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "有 1 笔提交结果未确认，请先核对状态后再继续入账。",
                        color = colors.signal,
                        fontSize = 12.sp,
                    )
                    DarkPrimaryButton(
                        text = if (controller.recheckingUnknown) "核对中…" else "核对状态",
                        enabled = !controller.recheckingUnknown,
                        onClick = onRecheckUnknown,
                    )
                }
            }
        }
        if (
            darkPreviewShowEmptyFilterNotice(
                previewLoading = controller.previewLoading,
                completionFooter = completionFooter,
                selectableCount = selectable.size,
                nonSelectableCount = nonSelectable.size,
            )
        ) {
            item(key = "preview-empty") {
                DarkMineNotice(text = "当前筛选下没有可导入的明细。")
            }
        }
        items(selectable, key = { it.candidateId.value }) { item ->
            DarkPreviewSelectableCard(
                item = item,
                decision = controller.decisionFor(item.candidateId),
                selected = item.candidateId in controller.selectedCandidateIds,
                editable = !controller.batchRunning,
                sameMinuteTransferHint = item.candidateId in sameMinuteTransferIds,
                categoryEdited = item.candidateId in controller.userEditedCategoryCandidateIds,
                accounts = controller.accounts,
                expenseCategories = controller.expenseCategories,
                incomeCategories = controller.incomeCategories,
                refundOriginalOptions = controller.refundOriginalOptions,
                refundOriginalOptionsError = controller.refundOriginalOptionsError,
                refundOriginalOptionsLoading = controller.refundOriginalOptionsLoading,
                onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
                onToggleSelected = { onToggleSelected(item.candidateId) },
                onSelectCategory = { categoryId -> onSelectCategory(item.candidateId, categoryId) },
                onSelectAccount = { slot, accountId -> onSelectAccount(item.candidateId, slot, accountId) },
                onSelectOriginalTransaction = { text -> onSelectOriginalTransaction(item.candidateId, text) },
                onUpdateAssetLegAmount = { text -> onUpdateAssetLegAmount(item.candidateId, text) },
                onUpdateCreditLegAmount = { text -> onUpdateCreditLegAmount(item.candidateId, text) },
            )
        }
        if (nonSelectable.isNotEmpty()) {
            item(key = "preview-non-selectable-header") {
                DarkNonSelectableHeader(
                    count = nonSelectable.size,
                    expanded = nonSelectableExpanded,
                    onToggle = onToggleNonSelectableExpanded,
                )
            }
            if (nonSelectableExpanded) {
                items(nonSelectable, key = { "non-${it.candidateId.value}" }) { item ->
                    DarkPreviewNonSelectableCard(item = item)
                }
            }
        }
    }
}
