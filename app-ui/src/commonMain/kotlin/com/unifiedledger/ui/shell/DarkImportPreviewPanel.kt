package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.importBatchOutcomeReasonText
import com.unifiedledger.ui.importCandidateReadableTitle
import com.unifiedledger.ui.importExpenseAndIncomeFilterIncludes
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DarkBackButton(onClick = onBack)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "确认导入",
                    color = colors.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "当前显示 ${visible.size} 笔，已选 $selectedVisibleCount 笔",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                if (hiddenHint != null) {
                    Text(
                        text = hiddenHint,
                        color = colors.faint,
                        fontSize = 11.sp,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showFilterAndBatchControls) {
                DarkChip(
                    text = "未入账",
                    selected = controller.filterUnbooked,
                    enabled = !controller.batchRunning,
                    onClick = onToggleFilterUnbooked,
                )
            }
            if (showFilterAndBatchControls) {
                DarkChip(
                    text = "未选",
                    selected = controller.filterUnselected,
                    enabled = !controller.batchRunning,
                    onClick = onToggleFilterUnselected,
                )
            }
            if (showFilterAndBatchControls) {
                DarkChip(
                    text = "未关联账户",
                    selected = controller.filterUnlinkedAccounts,
                    enabled = !controller.batchRunning,
                    onClick = onToggleFilterUnlinked,
                )
            }
            if (showFilterAndBatchControls) {
                DarkChip(
                    text = "仅导入支出和收入",
                    selected = controller.filterOnlyExpenseAndIncome,
                    enabled = !controller.batchRunning,
                    onClick = onToggleFilterOnlyExpenseAndIncome,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (showFilterAndBatchControls) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showFilterAndBatchControls) {
                val allSelected = selectable.isNotEmpty() && selectable.all { it.candidateId in controller.selectedCandidateIds }
                Text(
                    text = if (allSelected) "取消全选" else "全选",
                    color = if (selectable.isEmpty()) colors.faint else colors.accentText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = selectable.isNotEmpty() && !controller.batchRunning, role = Role.Button) {
                                onSelectAll(!allSelected)
                            }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    text = if (accountAssignExpanded) "收起指定账户" else "批量指定账户",
                    color = if (controller.accounts.any { it.active } && !controller.batchRunning) colors.accentText else colors.faint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = controller.accounts.any { it.active } && !controller.batchRunning, role = Role.Button) {
                                accountAssignExpanded = !accountAssignExpanded
                            }.padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Spacer(Modifier.weight(1f))
            }
            if (controller.previewLoading) {
                Text(text = "正在读取待确认明细…", color = colors.muted, fontSize = 12.sp)
            }
        }
        if (showFilterAndBatchControls && accountAssignExpanded) {
            val assignableAccounts =
                controller.accounts.filter {
                    it.active && (it.kind == AccountKind.ASSET || it.kind == AccountKind.LIABILITY)
                }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (assignableAccounts.isEmpty()) {
                    Text(text = "暂无可指定账户", color = colors.muted, fontSize = 12.sp)
                } else {
                    assignableAccounts.forEach { account ->
                        DarkChip(
                            text = account.label,
                            selected = false,
                            enabled = !controller.batchRunning,
                            onClick = {
                                onBatchAssignAccount(account.accountId)
                                accountAssignExpanded = false
                            },
                        )
                    }
                }
            }
        }
        if (controller.previewLoading) {
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        }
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
                        onToggle = { rejectedExpanded = !rejectedExpanded },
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
                        onToggle = { nonSelectableExpanded = !nonSelectableExpanded },
                    )
                }
                if (nonSelectableExpanded) {
                    items(nonSelectable, key = { "non-${it.candidateId.value}" }) { item ->
                        DarkPreviewNonSelectableCard(item = item)
                    }
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (controller.batchUnknownItem != null) {
                Text(
                    text = "有 1 笔提交结果未确认，请先点「核对状态」确认。",
                    color = colors.signal,
                    fontSize = 12.sp,
                )
            }
            if (!controller.batchRunning && !completionFooter) {
                darkPreviewHiddenSelectedHint(
                    selectedCount = selectedCount,
                    visibleSelectedCount = selectedVisibleCount,
                )?.let { hiddenSelectedHint ->
                    Text(
                        text = hiddenSelectedHint,
                        color = colors.amber,
                        fontSize = 12.sp,
                    )
                }
                darkPreviewIncompleteSelectionHint(selectionReadiness.incompleteCount)?.let { incompleteHint ->
                    Text(
                        text = incompleteHint,
                        color = colors.amber,
                        fontSize = 12.sp,
                    )
                }
            }
            controller.previewNotice?.takeIf { showFilterAndBatchControls }?.let { notice ->
                DarkMineNotice(text = notice)
            }
            if (controller.batchRunning && controller.batchProgressTotal <= 0) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = colors.accent,
                    trackColor = colors.surface3,
                )
            }
            if (controller.batchRunning && controller.batchProgressTotal > 0) {
                LinearProgressIndicator(
                    progress = {
                        (controller.batchProgressDone.toFloat() / controller.batchProgressTotal.toFloat()).coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = colors.accent,
                    trackColor = colors.surface3,
                )
            }
            val footerAction =
                darkPreviewFooterAction(
                    batchRunning = controller.batchRunning,
                    previewLoading = controller.previewLoading,
                    batchUnknownPending = controller.batchUnknownItem != null,
                    selectedCount = selectedCount,
                    visibleSelectableCount = selectable.size,
                    batchConfirmed = controller.batchSummary?.confirmed ?: 0,
                    latestConfirmedMonth = controller.batchLatestConfirmedMonth,
                    batchProgressDone = controller.batchProgressDone,
                    batchProgressTotal = controller.batchProgressTotal,
                    selectedIncompleteCount = selectionReadiness.incompleteCount,
                )
            DarkPrimaryButton(
                text = footerAction.text,
                enabled = footerAction.enabled,
                onClick = {
                    if (footerAction.completion) {
                        val month = footerAction.openMonth
                        if (month != null) onOpenLedgerMonth(month) else onBack()
                    } else {
                        onConfirmBatch()
                    }
                },
            )
        }
    }
}

internal fun darkPreviewHiddenHint(
    allItems: List<DarkImportCandidateItem>,
    visibleItems: List<DarkImportCandidateItem>,
    filterOnlyExpenseAndIncome: Boolean = true,
): String? {
    if (allItems.size <= visibleItems.size) return null
    val visibleIds = visibleItems.mapTo(mutableSetOf()) { it.candidateId }
    val hidden = allItems.filter { it.candidateId !in visibleIds }
    if (hidden.isEmpty()) return null
    val hiddenNonSelectableCount = hidden.count { !it.selectable }
    val hiddenSelectable = hidden.filter { it.selectable }
    val hiddenNonExpenseCount =
        if (filterOnlyExpenseAndIncome) {
            hiddenSelectable.count { !importExpenseAndIncomeFilterIncludes(it.row) }
        } else {
            0
        }
    val hiddenOtherFilteredCount = hiddenSelectable.size - hiddenNonExpenseCount
    val parts =
        buildList {
            if (hiddenNonExpenseCount > 0) {
                add("$hiddenNonExpenseCount 笔转账/还款等非收支")
            }
            if (hiddenOtherFilteredCount > 0) {
                add("$hiddenOtherFilteredCount 笔不符合筛选条件的记录")
            }
            if (hiddenNonSelectableCount > 0) {
                add("$hiddenNonSelectableCount 笔不可入账记录")
            }
        }
    return if (parts.isEmpty()) null else "已隐藏 ${parts.joinToString("、")}"
}

internal data class DarkPreviewFooterAction(
    val text: String,
    val enabled: Boolean,
    val completion: Boolean,
    val openMonth: YearMonth? = null,
)

internal fun darkPreviewIsCompletionFooter(
    batchRunning: Boolean,
    batchConfirmed: Int,
    visibleSelectableCount: Int,
): Boolean = !batchRunning && batchConfirmed > 0 && visibleSelectableCount == 0

internal fun darkPreviewShowEmptyFilterNotice(
    previewLoading: Boolean,
    completionFooter: Boolean,
    selectableCount: Int,
    nonSelectableCount: Int,
): Boolean = !previewLoading && !completionFooter && selectableCount == 0 && nonSelectableCount == 0

internal fun darkPreviewUseTightCompletionLayout(
    completionFooter: Boolean,
    nonSelectableCount: Int,
    batchUnknownPending: Boolean,
): Boolean = completionFooter && nonSelectableCount == 0 && !batchUnknownPending

internal fun darkPreviewShouldAutoScrollOnBatchCompletion(
    previousVersion: Long,
    currentVersion: Long,
    hasBatchSummary: Boolean,
): Boolean = currentVersion > previousVersion && hasBatchSummary

internal fun darkPreviewShowFilterAndBatchControls(
    batchRunning: Boolean,
    batchConfirmed: Int,
    selectableCount: Int,
): Boolean = !batchRunning && !(batchConfirmed > 0 && selectableCount == 0)

internal fun darkPreviewShowResultCardOpenLedgerAction(
    footerActionCompletion: Boolean,
    batchConfirmed: Int,
    latestConfirmedMonth: YearMonth?,
): Boolean = !footerActionCompletion && batchConfirmed > 0 && latestConfirmedMonth != null

internal fun darkPreviewHiddenSelectedHint(
    selectedCount: Int,
    visibleSelectedCount: Int,
): String? {
    val hiddenSelectedCount = selectedCount - visibleSelectedCount
    if (selectedCount <= 0 || hiddenSelectedCount <= 0) return null
    return "共已选 $selectedCount 笔（当前显示 $visibleSelectedCount 笔，含筛选条件之外的 $hiddenSelectedCount 笔已选记录）"
}

internal fun darkPreviewIncompleteSelectionHint(selectedIncompleteCount: Int): String? = if (selectedIncompleteCount > 0) "还有 $selectedIncompleteCount 笔必填项未补齐" else null

internal data class DarkPreviewSelectionReadiness(
    val readyCount: Int,
    val incompleteCount: Int,
)

internal fun darkPreviewSelectionReadiness(
    selectedCandidateIds: Set<ImportCandidateId>,
    pendingItems: List<DarkImportCandidateItem>,
    decisionFor: (ImportCandidateId) -> DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
): DarkPreviewSelectionReadiness {
    if (selectedCandidateIds.isEmpty()) return DarkPreviewSelectionReadiness(readyCount = 0, incompleteCount = 0)
    val itemsById = pendingItems.associateBy { it.candidateId }
    var ready = 0
    var incomplete = 0
    for (candidateId in selectedCandidateIds) {
        val item = itemsById[candidateId]
        if (item != null && darkPendingCandidateReady(item, decisionFor(candidateId), accounts)) {
            ready += 1
        } else {
            incomplete += 1
        }
    }
    return DarkPreviewSelectionReadiness(readyCount = ready, incompleteCount = incomplete)
}

internal fun darkPreviewFooterAction(
    batchRunning: Boolean,
    previewLoading: Boolean,
    batchUnknownPending: Boolean,
    selectedCount: Int,
    visibleSelectableCount: Int,
    batchConfirmed: Int,
    latestConfirmedMonth: YearMonth?,
    batchProgressDone: Int = 0,
    batchProgressTotal: Int = 0,
    selectedIncompleteCount: Int = 0,
): DarkPreviewFooterAction {
    if (batchRunning) {
        val text =
            if (batchProgressTotal > 0) {
                val pct = (batchProgressDone.coerceIn(0, batchProgressTotal) * 100) / batchProgressTotal
                "正在导入 $batchProgressDone/$batchProgressTotal（$pct%）…"
            } else {
                "正在导入…"
            }
        return DarkPreviewFooterAction(text = text, enabled = false, completion = false)
    }
    if (batchConfirmed > 0 && visibleSelectableCount == 0) {
        val month = latestConfirmedMonth
        return DarkPreviewFooterAction(
            text = if (month != null) "查看账本（${month.year}年${month.month.ordinal + 1}月）" else "完成并返回",
            enabled = !previewLoading && !batchUnknownPending,
            completion = true,
            openMonth = month,
        )
    }
    return DarkPreviewFooterAction(
        text = "导入 $selectedCount 笔",
        enabled = !previewLoading && selectedCount > 0 && selectedIncompleteCount <= 0 && !batchUnknownPending,
        completion = false,
    )
}

@Composable
private fun DarkPreviewSelectableCard(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    selected: Boolean,
    editable: Boolean = true,
    sameMinuteTransferHint: Boolean = false,
    categoryEdited: Boolean,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    refundOriginalOptionsError: String?,
    refundOriginalOptionsLoading: Boolean,
    onRetryRefundOriginalOptions: () -> Unit,
    onToggleSelected: () -> Unit,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val ready = darkPendingCandidateReady(item, decision, accounts)
    val mixedTargetPrecision = darkMixedTargetPrecision(accounts, decision)
    var expanded by rememberSaveable(item.candidateId.value) { mutableStateOf(!ready) }
    val metaLine =
        darkPreviewItemMetaLine(
            item = item,
            decision = decision,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
        )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DarkPreviewSelectionBadge(selected = selected, enabled = editable, onClick = onToggleSelected)
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.summaryText?.takeIf { it.isNotBlank() } ?: importCandidateReadableTitle(item.row),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.amountText,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = metaLine,
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (item.needsRoutePreAppend) {
                Spacer(Modifier.width(6.dp))
                DarkBadge(text = "默认入普通收支", color = colors.teal)
            }
            item.duplicateStatusLabel?.let { label ->
                Spacer(Modifier.width(6.dp))
                DarkBadge(text = label, color = colors.amber)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (expanded) "收起" else "修改",
                color = colors.accentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        if (sameMinuteTransferHint) {
            Text(
                text = DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT,
                color = colors.amber,
                fontSize = 11.sp,
            )
        }
        if (expanded) {
            if (item.needsCategory) {
                val categories = if (item.usesIncomeCategory) incomeCategories else expenseCategories
                DarkPreviewChipRow(
                    title = "分类",
                    options = categories.map { category -> category.categoryId.value to category.label },
                    selectedKey = decision.categoryId?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectCategory(CategoryId(key)) },
                )
                if (categoryEdited) {
                    Text(
                        text = "已手动选择分类，导入后会记住",
                        color = colors.accentText,
                        fontSize = 11.sp,
                    )
                }
            }
            item.accountSlots.forEach { slot ->
                val slotOptions = accounts.filter { it.kind == slot.accountKind && it.active }
                DarkPreviewChipRow(
                    title = slot.label,
                    options = slotOptions.map { account -> account.accountId.value to account.label },
                    selectedKey = decision.accountIdFor(slot)?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectAccount(slot, AccountId(key)) },
                )
            }
            DarkImportDecisionExtraInputs(
                item = item,
                decision = decision,
                editable = editable,
                refundOriginalOptions = refundOriginalOptions,
                refundOriginalOptionsError = refundOriginalOptionsError,
                refundOriginalOptionsLoading = refundOriginalOptionsLoading,
                onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
                targetMixedPrecision = mixedTargetPrecision,
                onSelectOriginalTransaction = onSelectOriginalTransaction,
                onUpdateAssetLegAmount = onUpdateAssetLegAmount,
                onUpdateCreditLegAmount = onUpdateCreditLegAmount,
            )
            if (item.routeSequence != null) {
                Text(
                    text = "按已存方式 #${item.routeSequence} 入账",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            if (!ready) {
                Text(
                    text = "还有必填项没补齐，选好后才能入账",
                    color = colors.signal,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkPreviewSelectionBadge(
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (selected) "已选" else "未选",
            color = if (selected) colors.accentText else colors.muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

internal fun darkPreviewItemMetaLine(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
): String {
    val parts = mutableListOf<String>()
    if (item.needsCategory) {
        val pool = if (item.usesIncomeCategory) incomeCategories else expenseCategories
        val categoryLabel = decision.categoryId?.let { id -> pool.firstOrNull { it.categoryId == id }?.label }
        parts += categoryLabel ?: "未选分类"
    }

    fun accountLabel(accountId: AccountId?): String? = accountId?.let { id -> accounts.firstOrNull { it.accountId == id }?.label }
    val showsTransferLegs =
        DarkImportAccountSlot.FROM in item.accountSlots || DarkImportAccountSlot.TO in item.accountSlots
    if (showsTransferLegs) {
        val fromLabel = accountLabel(decision.fromAccountId) ?: "未选转出"
        val toLabel = accountLabel(decision.toAccountId) ?: "未选转入"
        parts += "$fromLabel → $toLabel"
    } else if (item.accountSlots.isNotEmpty()) {
        val labels =
            item.accountSlots.map { slot ->
                accountLabel(decision.accountIdFor(slot)) ?: "未选${slot.label}"
            }
        parts += labels.joinToString(" / ")
    }
    parts += item.timeText
    return parts.joinToString(" · ")
}

@Composable
private fun DarkPreviewChipRow(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String?,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 11.sp,
        )
        if (options.isEmpty()) {
            Text(
                text = "暂无可选项",
                color = colors.faint,
                fontSize = 12.sp,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                options.forEach { (key, label) ->
                    DarkChip(
                        text = label,
                        selected = key == selectedKey,
                        enabled = enabled,
                        onClick = { onSelect(key) },
                    )
                }
            }
        }
    }
}

internal fun darkRowIsCreditExpenseRefund(row: ImportReviewRow): Boolean = row.candidateKind == "credit_expense" && row.paymentProfileVariant == "credit_expense_refund"

internal fun darkRowIsMixedPayment(row: ImportReviewRow): Boolean = row.candidateKind == "mixed_payment"

/**
 * The extra decision inputs the dark preview and pending cards render for the two candidate
 * shapes whose draft fields have no chip/selector control: a credit refund's original transaction
 * and a mixed payment's exact two-leg amount split. Every change is forwarded immediately so the
 * owning controller writes it into its drafts map.
 */
@Composable
internal fun DarkImportDecisionExtraInputs(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
    refundOriginalOptionsError: String? = null,
    refundOriginalOptionsLoading: Boolean = false,
    onRetryRefundOriginalOptions: (() -> Unit)? = null,
    targetMixedPrecision: Int? = null,
    editable: Boolean = true,
) {
    val isRefund = darkRowIsCreditExpenseRefund(item.row)
    val isMixed = darkRowIsMixedPayment(item.row)
    if (!isRefund && !isMixed) return
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isRefund) {
            Text(
                text = "原交易",
                color = colors.muted,
                fontSize = 11.sp,
            )
            if (refundOriginalOptionsLoading) {
                Text(
                    text = "正在读取可退原交易…",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
            if (refundOriginalOptionsError != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = refundOriginalOptionsError,
                        color = colors.signal,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (onRetryRefundOriginalOptions != null) {
                        Text(
                            text = "重试",
                            color = colors.accentText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button, onClick = onRetryRefundOriginalOptions)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            val options = refundOriginalOptions.take(12)
            if (options.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    options.forEach { option ->
                        DarkChip(
                            text = option.label,
                            selected = decision.originalTransactionId?.value == option.transactionId,
                            enabled = editable,
                            onClick = { onSelectOriginalTransaction(option.transactionId) },
                        )
                    }
                }
                Text(
                    text = "最多展示前 12 笔可退原交易，也可手动填写编号",
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
            DarkImportInputField(
                value = decision.originalTransactionId?.value.orEmpty(),
                placeholder = "填写原交易编号",
                enabled = editable,
                onValueChange = onSelectOriginalTransaction,
            )
            if (decision.originalTransactionId == null) {
                Text(
                    text = "信用退款需关联原交易，可点选记录或手动输入编号",
                    color = colors.signal,
                    fontSize = 11.sp,
                )
            }
        }
        if (isMixed) {
            val sourcePrecision = darkImportAmountPrecision(item.row)
            val precision = targetMixedPrecision
            val split = darkDecisionMixedSplit(item, decision, targetMixedPrecision)
            val totalText =
                item.row.amountMinor?.let { total ->
                    if (precision == null) {
                        null
                    } else {
                        val normalized = darkNormalizeMinorPrecisionExact(total, sourcePrecision, precision)
                        normalized?.let { formatMinorUnits(it, precision) }
                    }
                } ?: "未知"
            Text(
                text = "混合支付拆分（总金额 $totalText）",
                color = colors.muted,
                fontSize = 11.sp,
            )
            val displayPrecision = precision ?: sourcePrecision
            DarkImportInputField(
                value = darkDecisionAssetLegText(decision, displayPrecision),
                placeholder = "资产支付金额",
                isError = split.error != null && split.assetLegMinor == null,
                enabled = editable,
                onValueChange = onUpdateAssetLegAmount,
            )
            DarkImportInputField(
                value = darkDecisionCreditLegText(decision, displayPrecision),
                placeholder = "信用支付金额",
                isError = split.error != null && split.creditLegMinor == null,
                enabled = editable,
                onValueChange = onUpdateCreditLegAmount,
            )
            split.error?.let { error ->
                Text(
                    text = darkMixedPaymentSplitErrorText(error),
                    color = colors.signal,
                    fontSize = 11.sp,
                )
            }
            if (split.isValid) {
                Text(
                    text = "两部分金额之和已等于总金额",
                    color = colors.green,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkImportInputField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    isError: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        enabled = enabled,
        textStyle = TextStyle(color = if (enabled) colors.ink else colors.faint, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (isError) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(modifier = Modifier.fillMaxWidth()) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.faint,
                        fontSize = 14.sp,
                    )
                }
                inner()
            }
        },
    )
}

internal fun darkImportRejectedDisclosureLabel(
    rejectedCount: Int,
    expanded: Boolean,
): String = if (expanded) "收起未识别原因（$rejectedCount 条）" else "查看未识别原因（$rejectedCount 条）"

@Composable
internal fun DarkImportRejectedDisclosure(
    lines: List<String>,
    rejectedCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = darkImportRejectedDisclosureLabel(rejectedCount = rejectedCount, expanded = expanded),
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { line ->
                    Text(
                        text = line,
                        color = colors.ink2,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkNonSelectableHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (expanded) "收起不可入账明细（$count）" else "展开不可入账明细（$count）",
            color = colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DarkPreviewNonSelectableCard(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.summaryText?.takeIf { it.isNotBlank() } ?: importCandidateReadableTitle(item.row),
                    color = colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.timeText} · ${item.directionLabel}",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.amountText,
                color = colors.ink2,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkBadge(text = item.statusLabel, color = colors.amber)
            item.duplicateStatusLabel?.let { label ->
                DarkBadge(text = label, color = colors.amber)
            }
        }
        darkNonSelectableHint(item)?.let { hint ->
            Text(
                text = hint,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
    }
}

internal fun darkNonSelectableHint(item: DarkImportCandidateItem): String? {
    val row = item.row
    val hint = item.statusHint
    if (row.fundingState == ImportFundingState.NO_FUNDS) return hint
    if (item.duplicateStatusLabel != null || item.duplicateStatus != null) return hint
    if (item.status == DarkImportCandidateStatus.SUSPECTED_DUPLICATE) return hint
    if (row.completeness != ImportCompleteness.VALID_INCOMPLETE) return hint
    return when {
        darkImportFormatIsWechat(row.sessionFormatId) && darkWechatWithdrawalLikeText(row) ->
            "微信零钱提现/充值来源信息未补全，暂不支持自动入账，已自动跳过"
        row.candidateKind.startsWith("transfer_flow") ->
            "转账信息不完整，暂不支持自动入账，已自动跳过"
        else ->
            "这条记录来源信息不完整，暂不支持自动入账，已自动跳过"
    }
}

private fun darkWechatWithdrawalLikeText(row: ImportReviewRow): Boolean =
    listOfNotNull(
        row.readableFields?.counterpartyText,
        row.readableFields?.itemText,
        row.readableFields?.remarkText,
    ).any { text -> text.contains("提现") || text.contains("充值") }

@Composable
private fun DarkImportBatchResultCard(
    controller: DarkMineController,
    summary: DarkImportBatchSummary,
    showOpenLedgerAction: Boolean,
    onRecheckUnknown: () -> Unit,
    onContinueRemaining: () -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "本次导入结果",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = summary.text,
            color = colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        controller.batchResults
            .filter { it.outcome !is ImportBatchItemOutcome.Confirmed }
            .forEach { entry ->
                val reason =
                    when (val outcome = entry.outcome) {
                        is ImportBatchItemOutcome.Skipped -> "已跳过：${importBatchOutcomeReasonText(outcome.code)}"
                        is ImportBatchItemOutcome.Rejected -> "未入账：${importBatchOutcomeReasonText(outcome.code)}"
                        is ImportBatchItemOutcome.CheckConflict -> "核对冲突：${importBatchOutcomeReasonText(outcome.code)}"
                        ImportBatchItemOutcome.Unknown -> "结果未确认，请核对"
                        is ImportBatchItemOutcome.Confirmed -> ""
                    }
                val title =
                    entry.item.candidateId.let { id ->
                        controller.pendingItems.firstOrNull { it.candidateId == id }?.let { item ->
                            item.summaryText?.takeIf { it.isNotBlank() } ?: importCandidateReadableTitle(item.row)
                        } ?: "一笔明细"
                    }
                Text(
                    text = "$title · $reason",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        if (controller.batchUnknownItem != null) {
            DarkPrimaryButton(
                text = if (controller.recheckingUnknown) "核对中…" else "核对状态",
                enabled = !controller.recheckingUnknown,
                onClick = onRecheckUnknown,
            )
        } else if (controller.canContinueRemaining) {
            DarkPrimaryButton(
                text = "继续剩余项（${controller.pendingBatchItems.size} 笔）",
                enabled = !controller.batchRunning,
                onClick = onContinueRemaining,
            )
        }
        val latestConfirmedMonth = controller.batchLatestConfirmedMonth
        if (showOpenLedgerAction && latestConfirmedMonth != null) {
            DarkSecondaryButton(
                text = "查看账本（${latestConfirmedMonth.year}年${latestConfirmedMonth.month.ordinal + 1}月）",
                enabled = true,
                onClick = { onOpenLedgerMonth(latestConfirmedMonth) },
            )
        }
    }
}
