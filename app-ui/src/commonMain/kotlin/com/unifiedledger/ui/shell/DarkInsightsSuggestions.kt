package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.LocalSuggestion
import com.unifiedledger.application.LocalSuggestionEvaluation
import com.unifiedledger.application.LocalSuggestionSnapshot
import com.unifiedledger.application.SuggestionBudgetObservation
import com.unifiedledger.application.SuggestionCategorySpending
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionEvidence
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.application.SuggestionRecurringItem
import com.unifiedledger.application.SuggestionRuleId
import com.unifiedledger.application.SuggestionScope
import com.unifiedledger.application.buildVerifiedLocalSnapshot
import com.unifiedledger.application.evaluateLocalSuggestions
import com.unifiedledger.application.formatExactMinorUnits
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import kotlin.time.Clock

/** Single unconditional Insights suggestions card key; never a DashboardModule/layout entry. */
internal const val DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY: String = "insights-suggestions"

internal const val DARK_INSIGHTS_SUGGESTIONS_DEFAULT_COLLAPSED: Boolean = true
internal const val DARK_SUGGESTIONS_TITLE: String = "本地建议"
internal const val DARK_SUGGESTIONS_EXPAND_ACTION: String = "展开"
internal const val DARK_SUGGESTIONS_COLLAPSE_ACTION: String = "收起"
internal const val DARK_SUGGESTION_ACTION_VIEW_EVIDENCE: String = "查看依据"
internal const val DARK_SUGGESTION_ACTION_DISMISS: String = "忽略"
internal const val DARK_SUGGESTION_ACTION_REDUCE_FREQUENCY: String = "减少提醒"
internal const val DARK_SUGGESTION_ACTION_MASTER_TOGGLE: String = "建议总开关"
internal const val DARK_SUGGESTION_ACTION_PREFILL: String = "预填记账"
internal const val DARK_SUGGESTIONS_LOADING_TEXT: String = "正在读取本地建议…"
internal const val DARK_SUGGESTIONS_EMPTY_TEXT: String = "当前没有需要提醒的本地建议。"
internal const val DARK_SUGGESTIONS_DISABLED_TEXT: String = "建议已关闭，可在下方重新开启。"
internal const val DARK_SUGGESTION_MASKED_EVIDENCE_SUFFIX: String = "金额已隐藏"

/** The only Insights suggestions entry; the UI renders exactly one unconditional card item. */
internal fun darkInsightsSuggestionItemKeys(): List<String> = listOf(DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY)

internal fun darkInsightsSuggestionsInitiallyExpanded(): Boolean = !DARK_INSIGHTS_SUGGESTIONS_DEFAULT_COLLAPSED

internal fun darkSuggestionPeriodKey(month: YearMonth): String {
    val monthNumber = month.month.number
    val padded = if (monthNumber < 10) "0$monthNumber" else monthNumber.toString()
    return "${month.year}-$padded"
}

internal fun darkSuggestionStateForPreferences(
    stored: SuggestionDismissState,
    suggestionsEnabled: Boolean,
    reducedFrequency: Boolean,
): SuggestionDismissState =
    stored.copy(
        suggestionsEnabled = suggestionsEnabled,
        reducedFrequency = reducedFrequency,
    )

/**
 * Runs the pure offline evaluator with the Appearance toggle values and the live mask state.
 * SQLite only owns the dismissal/snooze/dedupe keys; suggestionsEnabled/reducedFrequency come
 * from AppearancePreferences, and masked hides every amount and the prefill hint.
 */
internal fun darkEvaluateLocalSuggestionsForUi(
    snapshot: LocalSuggestionSnapshot?,
    storedState: SuggestionDismissState,
    suggestionsEnabled: Boolean,
    reducedFrequency: Boolean,
    masked: Boolean,
    nowEpochMs: Long,
): LocalSuggestionEvaluation? =
    snapshot?.let {
        evaluateLocalSuggestions(
            snapshot = it,
            state = darkSuggestionStateForPreferences(storedState, suggestionsEnabled, reducedFrequency),
            masked = masked,
            nowEpochMs = nowEpochMs,
        )
    }

/** Builds the ledger-scoped snapshot from the already-loaded Insights budget/report state. */
internal fun darkLocalSuggestionSnapshot(
    ledgerId: LedgerId?,
    month: YearMonth?,
    budgetState: DarkBudgetReadState,
    reportData: DarkInsightsReportData? = null,
    recurringItems: List<SuggestionRecurringItem> = emptyList(),
    categorySpending: List<SuggestionCategorySpending> = emptyList(),
    untrustedMerchantNames: List<String> = emptyList(),
    untrustedMemos: List<String> = emptyList(),
    untrustedImportedText: List<String> = emptyList(),
): LocalSuggestionSnapshot? {
    if (ledgerId == null || month == null) return null
    val budgets = mutableListOf<SuggestionBudgetObservation>()
    var currency: CurrencyUnit? = null
    if (budgetState is DarkBudgetReadState.Ready) {
        val progress = budgetState.progress
        currency = progress.currency
        budgets +=
            SuggestionBudgetObservation(
                categoryId = null,
                limitMinorUnits = progress.limitMinorUnits,
                netExpenseMinorUnits = progress.netExpenseMinorUnits,
            )
    }
    val resolvedCurrency = currency ?: reportData?.currencies?.firstOrNull()?.currency ?: return null
    return LocalSuggestionSnapshot(
        scope =
            SuggestionScope(
                ledgerId = ledgerId,
                periodKey = darkSuggestionPeriodKey(month),
                currencyCode = resolvedCurrency.code,
            ),
        budgets = budgets,
        recurringItems = recurringItems,
        categorySpending = categorySpending,
        untrustedMerchantNames = untrustedMerchantNames,
        untrustedMemos = untrustedMemos,
        untrustedImportedText = untrustedImportedText,
    )
}

internal fun darkSuggestionEvidenceLabel(metricLabel: String): String =
    when (metricLabel) {
        "budget_limit_minor" -> "预算上限"
        "budget_net_expense_minor" -> "本期支出"
        "budget_overspent_minor" -> "超出金额"
        "budget_remaining_minor" -> "剩余额度"
        "recurring_expected_amount_minor" -> "周期预计金额"
        "category_current_expense_minor" -> "本期分类支出"
        "category_previous_expense_minor" -> "上期分类支出"
        "category_expense_increase_minor" -> "增加金额"
        else -> "本地统计依据"
    }

internal fun darkSuggestionEvidenceText(
    evidence: SuggestionEvidence,
    masked: Boolean,
): String {
    val label = darkSuggestionEvidenceLabel(evidence.metricLabel)
    val amount = evidence.amountMinor
    if (masked || amount == null) return "$label：$DARK_SUGGESTION_MASKED_EVIDENCE_SUFFIX"
    return "$label：${formatExactMinorUnits(amount)} ${evidence.currencyCode}"
}

internal fun darkSuggestionEvidenceTexts(
    suggestion: LocalSuggestion,
    masked: Boolean,
): List<String> = suggestion.evidence.map { evidence -> darkSuggestionEvidenceText(evidence, masked) }

internal fun darkSuggestionExplanation(ruleId: SuggestionRuleId): String =
    when (ruleId) {
        SuggestionRuleId.BUDGET_CROSSED_OVER -> "本期支出已超出预算，请留意后续支出。"
        SuggestionRuleId.BUDGET_APPROACHING_LIMIT -> "本期支出已接近预算上限。"
        SuggestionRuleId.RECURRING_DUE_SOON -> "周期性支出即将到期，可预填后核对确认。"
        SuggestionRuleId.LARGE_CATEGORY_SPIKE -> "有分类本期支出较上期明显上升。"
    }

/** Accessibility description; masked suggestions carry no amount digits at all. */
internal fun darkSuggestionAccessibilityText(
    suggestion: LocalSuggestion,
    masked: Boolean,
): String {
    if (masked || suggestion.suppressedByMask) {
        return "本地建议：${darkSuggestionExplanation(suggestion.ruleId)}$DARK_SUGGESTION_MASKED_EVIDENCE_SUFFIX。"
    }
    return suggestion.accessibilityText
}

internal fun darkSuggestionPrefillCandidate(
    suggestion: LocalSuggestion,
    masked: Boolean,
): SuggestionPrefillCandidate? = if (masked || suggestion.suppressedByMask) null else suggestion.prefillCandidate

internal fun darkSuggestionActionLabels(
    suggestion: LocalSuggestion,
    masked: Boolean,
): List<String> =
    buildList {
        add(DARK_SUGGESTION_ACTION_VIEW_EVIDENCE)
        add(DARK_SUGGESTION_ACTION_DISMISS)
        add(DARK_SUGGESTION_ACTION_REDUCE_FREQUENCY)
        add(DARK_SUGGESTION_ACTION_MASTER_TOGGLE)
        if (darkSuggestionPrefillCandidate(suggestion, masked) != null) {
            add(DARK_SUGGESTION_ACTION_PREFILL)
        }
    }

/** Only expands consume one-shot emitted keys; a collapsed card persists nothing. */
internal fun darkSuggestionEmissionToPersist(
    expanded: Boolean,
    current: SuggestionDismissState?,
    evaluation: LocalSuggestionEvaluation?,
): SuggestionDismissState? {
    if (!expanded || current == null || evaluation == null) return null
    val next = evaluation.nextState
    if (next.emittedKeys == current.emittedKeys && next.snoozedUntilByKey == current.snoozedUntilByKey) {
        return null
    }
    return next
}

@Composable
internal fun DarkInsightsSuggestionsCard(
    controller: DarkInsightsController,
    onSuggestionPrefill: (SuggestionPrefillCandidate) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val preferences = LocalAppearancePreferences.current
    val masked = LocalAmountMask.current || preferences.amountMasked()
    val gateway = controller.gateway
    var expanded by rememberSaveable { mutableStateOf(darkInsightsSuggestionsInitiallyExpanded()) }
    var storedState by remember(controller, gateway) { mutableStateOf<SuggestionDismissState?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(controller, gateway) {
        storedState =
            when (val read = gateway?.loadSuggestionState()) {
                is DarkSuggestionStateRead.Ready -> read.state
                else -> SuggestionDismissState()
            }
    }
    val snapshot =
        remember(controller.budgetMonth, controller.budgetState, controller.reportData, gateway?.ledgerId) {
            darkLocalSuggestionSnapshot(
                ledgerId = gateway?.ledgerId,
                month = controller.budgetMonth,
                budgetState = controller.budgetState,
                reportData = controller.reportData,
            )
        }
    val suggestionsEnabled = preferences.suggestionsEnabled()
    val reducedFrequency = preferences.suggestionReducedFrequency()
    val resolvedState = storedState ?: SuggestionDismissState()
    val nowEpochMs =
        remember(snapshot, resolvedState, suggestionsEnabled, reducedFrequency, masked) {
            Clock.System.now().toEpochMilliseconds()
        }
    val evaluation =
        if (storedState == null) {
            null
        } else {
            darkEvaluateLocalSuggestionsForUi(
                snapshot = snapshot,
                storedState = resolvedState,
                suggestionsEnabled = suggestionsEnabled,
                reducedFrequency = reducedFrequency,
                masked = masked,
                nowEpochMs = nowEpochMs,
            )
        }
    val suggestions = evaluation?.suggestions.orEmpty()
    LaunchedEffect(controller, expanded, storedState, evaluation, masked) {
        val next =
            darkSuggestionEmissionToPersist(
                expanded = expanded,
                current = storedState,
                evaluation = evaluation,
            ) ?: return@LaunchedEffect
        // Persist the dedupe emission for future sessions but keep the evaluation input stable:
        // feeding emittedKeys straight back would immediately hide the suggestions just shown.
        gateway?.saveSuggestionState(next, nowEpochMs)
    }
    val persistState: (SuggestionDismissState) -> Unit = { next ->
        storedState = next
        val emitted = evaluation?.nextState?.emittedKeys ?: next.emittedKeys
        val toSave = next.copy(emittedKeys = emitted)
        scope.launch { gateway?.saveSuggestionState(toSave, nowEpochMs) }
    }
    DarkInsightsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = DARK_SUGGESTIONS_TITLE,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!suggestionsEnabled) {
                    Text(
                        text = DARK_SUGGESTIONS_DISABLED_TEXT,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
            }
            QuietSurfaceButton(
                text = if (expanded) DARK_SUGGESTIONS_COLLAPSE_ACTION else DARK_SUGGESTIONS_EXPAND_ACTION,
                onClick = { expanded = !expanded },
            )
        }
        if (expanded) {
            if (storedState == null) {
                Text(
                    text = DARK_SUGGESTIONS_LOADING_TEXT,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                if (suggestions.isEmpty()) {
                    Text(
                        text = if (suggestionsEnabled) DARK_SUGGESTIONS_EMPTY_TEXT else DARK_SUGGESTIONS_DISABLED_TEXT,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                for (suggestion in suggestions) {
                    DarkSuggestionRow(
                        suggestion = suggestion,
                        masked = masked,
                        onDismiss = {
                            persistState(resolvedState.dismiss(suggestion.dedupeKey))
                        },
                        onPrefill = {
                            val candidate = darkSuggestionPrefillCandidate(suggestion, masked)
                            if (candidate != null) onSuggestionPrefill(candidate)
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuietSurfaceButton(
                        text = DARK_SUGGESTION_ACTION_REDUCE_FREQUENCY,
                        onClick = { preferences.setSuggestionReducedFrequency(!reducedFrequency) },
                        modifier = Modifier.weight(1f),
                    )
                    QuietSurfaceButton(
                        text = DARK_SUGGESTION_ACTION_MASTER_TOGGLE,
                        onClick = { preferences.setSuggestionsEnabled(!suggestionsEnabled) },
                        modifier = Modifier.weight(1f),
                    )
                }
                val localMetrics = snapshot?.let { darkOptionalLlmLocalMetrics(it, suggestions) }
                val localTruth = snapshot?.let { buildVerifiedLocalSnapshot(it.scope, suggestions) }
                DarkOptionalLlmAuthPanel(
                    localTruth = localTruth,
                    localMetrics = localMetrics,
                    masked = masked,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DarkSuggestionRow(
    suggestion: LocalSuggestion,
    masked: Boolean,
    onDismiss: () -> Unit,
    onPrefill: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    var showEvidence by rememberSaveable(suggestion.suggestionId) { mutableStateOf(true) }
    val candidate = darkSuggestionPrefillCandidate(suggestion, masked)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    contentDescription = darkSuggestionAccessibilityText(suggestion, masked)
                },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = suggestion.headline,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = darkSuggestionExplanation(suggestion.ruleId),
            color = colors.ink2,
            fontSize = 12.sp,
        )
        if (showEvidence) {
            for (line in darkSuggestionEvidenceTexts(suggestion, masked)) {
                Text(
                    text = line,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuietSurfaceButton(
                text = DARK_SUGGESTION_ACTION_VIEW_EVIDENCE,
                onClick = { showEvidence = !showEvidence },
                modifier = Modifier.weight(1f),
            )
            QuietSurfaceButton(
                text = DARK_SUGGESTION_ACTION_DISMISS,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
        }
        if (candidate != null) {
            QuietSurfaceButton(
                text = DARK_SUGGESTION_ACTION_PREFILL,
                onClick = onPrefill,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
