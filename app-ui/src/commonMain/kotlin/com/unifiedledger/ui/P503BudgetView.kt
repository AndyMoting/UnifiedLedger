package com.unifiedledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetMonthResult
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixCardNote
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixSheetHeader
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton

/*
 * P7-07 07.D budget presentations (D-184; spec sections 3.2/3.3/4/5). The region is an
 * ADDITIVE surface on the analysis month view: a typed read failure renders the explicit
 * failure copy inside the region and never displaces the overview, never renders a zero
 * execution amount. Every amount string comes from [budgetRegionRowsText] /
 * [budgetObservationRowText], and the SAME string is the row's contentDescription (同源朗读，
 * the C04 precedent). A configured-but-closed budget reads 未监控 — never hidden, never zero —
 * and unconfigured scopes are simply absent (no invented row). The config surface follows the
 * TransactionEdit/BackupExport preserved-overview discipline with the P7-05 submitting
 * markers (提交中不重入/不得离开); the async outcome banner carries liveRegion = Assertive so
 * TalkBack announces it when it lands.
 */

/** One picker choice of the 新增分类预算 dialog: a scope plus its current display name. */
internal data class BudgetCategoryChoice(
    val scope: BudgetScope,
    val label: String,
)

/**
 * The budget region on the analysis month view. [view] is the last landed read (null = not
 * loaded yet); [categoryName] resolves current catalog names (an honest stable-id fallback);
 * [parentIdOf] resolves the level-1/level-2 nesting (configured level-2 scopes of a configured
 * level-1 parent nest under it via the [P503CategoryRegion] expandedIds pattern); the picker
 * lists the configurable category scopes of the 新增分类预算 affordance.
 */
@Composable
internal fun P503BudgetRegion(
    view: BudgetMonthViewResult?,
    categoryName: (CategoryId) -> String?,
    parentIdOf: (CategoryId) -> CategoryId?,
    pickerCategories: List<BudgetCategoryChoice>,
    onOpenBudgetConfig: (BudgetScope) -> Unit,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    // D-369 B (spec section 7.1): an Android month with no configured budget leads with the short
    // note and the settings entry; the long independent-observation explanation moves behind the
    // 口径说明 toggle. A configured budget, a read failure and the LEGACY profile keep it visible.
    val profile = LocalUiPresentationProfile.current
    val noticeMode = budgetNoticeMode(profile, view)
    var noticeExpanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("预算", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        when (noticeMode) {
            BudgetNoticeMode.SHORT -> {
                Text(BUDGET_UNCONFIGURED_SHORT_TEXT, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { noticeExpanded = !noticeExpanded }) {
                    Text(if (noticeExpanded) "收起口径说明" else "口径说明")
                }
                if (noticeExpanded) {
                    Text(BUDGET_INDEPENDENT_OBSERVATION_NOTICE, style = MaterialTheme.typography.bodySmall)
                }
            }
            // The frozen independent-observation declaration (spec section 3.2) is always shown.
            BudgetNoticeMode.FULL -> Text(BUDGET_INDEPENDENT_OBSERVATION_NOTICE, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(4.dp))
        val failureColor =
            when (view) {
                BudgetMonthViewResult.InvalidState, BudgetMonthViewResult.Unavailable -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            }
        // The headline is the explicit state line (loading / failure / month) and is announced
        // when it lands (the async read lands off the UI thread).
        Text(
            budgetRegionHeadline(view),
            style = MaterialTheme.typography.bodyMedium,
            color = failureColor,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        if (view is BudgetMonthViewResult.Success) {
            Spacer(Modifier.height(4.dp))
            // P2-1 fix round: the empty-month statement is a PRODUCTION row (the pure
            // budgetRegionRowsText is the single source), never a silently blank region.
            // D-369 B: SHORT already states the unconfigured month in one sentence, so the
            // production empty row would repeat it; LEGACY and every FULL state keep the row.
            if (view.view.observations.isEmpty()) {
                if (noticeMode != BudgetNoticeMode.SHORT) {
                    budgetRegionRowsText(view, categoryName).forEach { rowText ->
                        Text(rowText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                P503BudgetObservationRows(view, categoryName, parentIdOf, onOpenBudgetConfig)
            }
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { pickerOpen = true }, enabled = pickerCategories.isNotEmpty()) {
            Text("新增分类预算")
        }
        TextButton(onClick = { onOpenBudgetConfig(BudgetScope.Total) }) {
            Text(if (hasTotalRow(view)) "修改总预算" else "设置总预算")
        }
    }
    if (pickerOpen) {
        P503BudgetScopePickerDialog(
            choices = pickerCategories,
            onDismiss = { pickerOpen = false },
            onPick = { scope ->
                pickerOpen = false
                onOpenBudgetConfig(scope)
            },
        )
    }
}

private fun hasTotalRow(view: BudgetMonthViewResult?): Boolean = view is BudgetMonthViewResult.Success && view.view.total != null

/**
 * The observation rows: the TOTAL row first, then the configured category scopes; a level-2
 * scope whose level-1 parent is also configured nests under it (expand/collapse, the
 * [P503CategoryRegion] expandedIds pattern). Each row's contentDescription is the SAME exact
 * text the row displays (同源朗读) and carries one 设置/修改额度 affordance.
 */
@Composable
private fun P503BudgetObservationRows(
    view: BudgetMonthViewResult.Success,
    categoryName: (CategoryId) -> String?,
    parentIdOf: (CategoryId) -> CategoryId?,
    onOpenBudgetConfig: (BudgetScope) -> Unit,
) {
    val observations = view.view.observations
    var expandedIds by remember(view) { mutableStateOf(emptySet<CategoryId>()) }
    // Level split: a scope is level-2 exactly when its catalog parent exists and that parent
    // also carries a configured row here (otherwise it renders as a top-level row).
    val configuredCategoryIds = observations.mapNotNull { (it.budgetMonth.scope as? BudgetScope.Category)?.categoryId }.toSet()
    val topLevel = ArrayList<BudgetMonthResult.Success>()
    val childrenByParent = LinkedHashMap<CategoryId, MutableList<BudgetMonthResult.Success>>()
    for (observation in observations) {
        val scope = observation.budgetMonth.scope
        val categoryId = (scope as? BudgetScope.Category)?.categoryId
        val parent = categoryId?.let(parentIdOf)
        if (categoryId == null || parent == null || parent !in configuredCategoryIds) {
            topLevel.add(observation)
        } else {
            childrenByParent.getOrPut(parent) { mutableListOf() }.add(observation)
        }
    }
    topLevel.forEach { observation ->
        val scope = observation.budgetMonth.scope
        val categoryId = (scope as? BudgetScope.Category)?.categoryId
        val children = categoryId?.let(childrenByParent::get).orEmpty()
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            enabled = children.isNotEmpty(),
                            onClickLabel = "展开或收起${budgetScopeLabel(scope, categoryName)}的分类子预算",
                        ) {
                            if (categoryId != null) {
                                expandedIds =
                                    if (categoryId in expandedIds) expandedIds - categoryId else expandedIds + categoryId
                            }
                        }
                        // C04: the interactive row announces its exact amounts — the same string
                        // the row renders (同源朗读).
                        .semantics(mergeDescendants = true) {
                            contentDescription = budgetObservationRowText(observation, categoryName)
                        },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (children.isNotEmpty()) {
                    Text(if (categoryId != null && categoryId in expandedIds) "▾" else "▸", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(4.dp))
                }
                Text(budgetObservationRowText(observation, categoryName), style = MaterialTheme.typography.bodyMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onOpenBudgetConfig(scope) }) {
                    Text(if (observation.budgetMonth.limitMinorUnits == null) "设置额度" else "修改额度")
                }
            }
            if (categoryId != null && categoryId in expandedIds) {
                children.forEach { child ->
                    Column(modifier = Modifier.padding(start = 20.dp)) {
                        Text(
                            budgetObservationRowText(child, categoryName),
                            style = MaterialTheme.typography.bodySmall,
                            modifier =
                                Modifier.semantics(mergeDescendants = true) {
                                    contentDescription = budgetObservationRowText(child, categoryName)
                                },
                        )
                        TextButton(onClick = { onOpenBudgetConfig(child.budgetMonth.scope) }) {
                            Text(if (child.budgetMonth.limitMinorUnits == null) "设置额度" else "修改额度")
                        }
                    }
                }
            }
        }
    }
}

/** The 新增分类预算 scope picker over the catalog's configurable category scopes. */
@Composable
private fun P503BudgetScopePickerDialog(
    choices: List<BudgetCategoryChoice>,
    onDismiss: () -> Unit,
    onPick: (BudgetScope) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要配置预算的分类") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                choices.forEach { choice ->
                    Text(
                        choice.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(onClickLabel = "配置${choice.label}的预算") { onPick(choice.scope) }
                                .padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * The explicit budget-configuration surface (P7-07 07.D): status line (未设置/已关闭/监控中 with
 * the exact current limit), the limit field validated by [budgetLimitDraft] (the confirm
 * affordance is enabled exactly for a valid non-negative parse), the close-monitoring action
 * for an open budget, the typed outcome banner (liveRegion = Assertive) and the guarded exit.
 * 提交中不重入： while [P503AppState.BudgetConfig.submitting] the field and every affordance
 * disable and the exit is swallowed by the reducer.
 *
 * D-375 批 2 步骤 3：这一页从 Sheet 里出来，所以标题与「关闭」并成一行（[MiuixSheetHeader]），
 * 输入框与两个动作换成组件库的 `TextField` / `Button` / `TextButton`，说明句放进卡片的说明行；
 * 原来的大标题、蓝色「返回」与 Material 输入框不再出现。行为与文案（含错误 / 成功与结果未知）不变，
 * 只按第 13 条去掉操作说明。
 */
@Composable
internal fun P503BudgetConfigScreen(
    current: P503AppState.BudgetConfig,
    categoryName: (CategoryId) -> String?,
    currency: CurrencyUnit,
    onLimitTextChange: (String) -> Unit,
    onConfirmLimit: () -> Unit,
    onCloseMonitoring: () -> Unit,
    onDismiss: () -> Unit,
) {
    val draft = budgetLimitDraft(current.limitText, currency)
    val scopeLabel = budgetScopeLabel(current.scope, categoryName)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
    ) {
        MiuixSheetHeader(title = "预算配置", onClose = onDismiss, enabled = !current.submitting)

        MiuixGroupHeader("范围")
        MiuixCardGroup {
            BasicComponent(
                title = "范围",
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                endActions = { BudgetValueText(scopeLabel) },
            )
            MiuixRowDivider()
            BasicComponent(
                title = "月份",
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                endActions = { BudgetValueText(current.month.toString()) },
            )
        }

        MiuixGroupHeader("状态")
        MiuixCardGroup {
            BasicComponent(
                title = budgetConfigStatusText(current.revision, current.closed, current.limitMinorUnits, currency),
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                enabled = false,
            )
            MiuixRowDivider()
            MiuixCardNote(BUDGET_INDEPENDENT_OBSERVATION_NOTICE)
            // P2-2 fix round: a CLOSED budget keeps its re-set entry (07.B: an existing budget —
            // expectedRevision = the closed revision — may be modified; setting a limit resumes
            // monitoring). The close action itself only exists for an open budget.
            if (current.closed) {
                MiuixRowDivider()
                MiuixCardNote("可重新设置额度以恢复监控（历史保留）。")
            }
        }

        MiuixGroupHeader("额度")
        TextField(
            value = current.limitText,
            onValueChange = onLimitTextChange,
            enabled = !current.submitting,
            label = "额度（精确金额）",
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 6.dp),
        )
        Button(
            onClick = onConfirmLimit,
            enabled = !current.submitting && draft is BudgetLimitDraft.Valid,
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
        ) {
            Text(text = "确认保存", style = MiuixTheme.textStyles.button)
        }
        if (current.revision > 0L && !current.closed) {
            MiuixTextButton(
                text = "关闭监控（保留配置与历史）",
                onClick = onCloseMonitoring,
                enabled = !current.submitting,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
            )
        }
        if (current.outcomeUnknown) {
            BudgetConfigNotice(
                text = BUDGET_COMMIT_UNKNOWN_NOTICE,
                error = true,
            )
        }
        current.outcome?.let { outcome ->
            val accepted = outcome is BudgetCommandResult.Accepted || outcome is BudgetCommandResult.NoChange
            BudgetConfigNotice(
                text = budgetConfigNoticeText(outcome),
                error = !accepted,
            )
        }
        // The month cursor is preserved by the carried overview; nothing here invents amounts.
        if (current.submitting) {
            Text(
                text = "提交中…",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET, vertical = 4.dp),
            )
        }
    }
}

/** One row value: the sheet body's headline ink at the row tail. */
@Composable
private fun BudgetValueText(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.headline1,
        color = MiuixTheme.colorScheme.onBackground,
        maxLines = 1,
    )
}

/**
 * The async outcome banner (the P503App liveRegion precedent): the typed result lands off the UI
 * thread, so it is announced when it arrives and never restyled into a success.
 */
@Composable
private fun BudgetConfigNotice(
    text: String,
    error: Boolean,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MIUIX_SECTION_INSET, vertical = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
    )
}
