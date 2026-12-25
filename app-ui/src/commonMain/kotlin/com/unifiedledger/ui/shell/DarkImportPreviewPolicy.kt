package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.ui.importExpenseAndIncomeFilterIncludes
import kotlinx.datetime.YearMonth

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
