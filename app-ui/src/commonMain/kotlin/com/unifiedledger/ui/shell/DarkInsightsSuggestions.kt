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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
internal const val DARK_SUGGESTIONS_INPUTS_FAILED_MESSAGE: String = "本地建议数据读取失败，请稍后再试"
internal const val DARK_SUGGESTIONS_INPUTS_INVALID_MESSAGE: String = "本地建议数据不一致，暂时无法展示"
internal const val DARK_SUGGESTIONS_INPUTS_UNAVAILABLE_TEXT: String = "本地建议数据暂不可用，请稍后再试"
internal const val DARK_SUGGESTIONS_STATE_FAILED_TEXT: String = "本地建议状态读取失败，请稍后再试"
internal const val DARK_SUGGESTIONS_PERIOD_UNSUPPORTED_TEXT: String = "当前周期不支持本地建议，请切换到自然月查看。"
internal const val DARK_SUGGESTIONS_SCOPE_CURRENCY_UNAVAILABLE_TEXT: String = "暂无法确定本地建议币种，请稍后再试。"
internal const val DARK_SUGGESTIONS_SCOPE_LEDGER_UNAVAILABLE_TEXT: String = "暂无法确定当前账本，请稍后再试。"
internal const val DARK_SUGGESTIONS_RETRY_ACTION: String = "重试"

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

/**
 * The one scope-currency resolution shared by the card loader, controller and snapshot builder:
 * the Ready budget's currency first, then the confirmed ledger currency (works for an empty
 * ledger with no budget/report rows), then the first report currency.
 */
internal fun darkSuggestionScopeCurrency(
    budgetState: DarkBudgetReadState,
    reportData: DarkInsightsReportData?,
    ledgerCurrency: CurrencyUnit? = null,
): CurrencyUnit? =
    (budgetState as? DarkBudgetReadState.Ready)?.progress?.currency
        ?: ledgerCurrency
        ?: reportData?.currencies?.firstOrNull()?.currency

/** Builds the ledger-scoped snapshot from the already-loaded Insights budget/report state. */
internal fun darkLocalSuggestionSnapshot(
    ledgerId: LedgerId?,
    month: YearMonth?,
    budgetState: DarkBudgetReadState,
    reportData: DarkInsightsReportData? = null,
    ledgerCurrency: CurrencyUnit? = null,
    recurringItems: List<SuggestionRecurringItem> = emptyList(),
    categorySpending: List<SuggestionCategorySpending> = emptyList(),
    untrustedMerchantNames: List<String> = emptyList(),
    untrustedMemos: List<String> = emptyList(),
    untrustedImportedText: List<String> = emptyList(),
): LocalSuggestionSnapshot? {
    if (ledgerId == null || month == null) return null
    val budgets = mutableListOf<SuggestionBudgetObservation>()
    if (budgetState is DarkBudgetReadState.Ready) {
        val progress = budgetState.progress
        budgets +=
            SuggestionBudgetObservation(
                categoryId = null,
                limitMinorUnits = progress.limitMinorUnits,
                netExpenseMinorUnits = progress.netExpenseMinorUnits,
            )
    }
    val resolvedCurrency = darkSuggestionScopeCurrency(budgetState, reportData, ledgerCurrency) ?: return null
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

/**
 * Builds the card snapshot from the controller's landed state; only inputs read for the current
 * month/currency/ledger/generation/dataVersion are passed, never a stale or partial list.
 */
internal fun darkLocalSuggestionSnapshotForUi(
    controller: DarkInsightsController,
    dataVersion: Int,
): LocalSuggestionSnapshot? {
    val inputs =
        (controller.suggestionInputsForScope(dataVersion) as? DarkSuggestionInputsRead.Ready)?.inputs
            ?: return null
    return darkLocalSuggestionSnapshot(
        ledgerId = controller.gateway?.ledgerId,
        month = controller.budgetMonth,
        budgetState = controller.budgetState,
        reportData = controller.reportData,
        ledgerCurrency = controller.gateway?.ledgerCurrency,
        recurringItems = inputs.recurringItems,
        categorySpending = inputs.categorySpending,
    )
}

/** The card reads inputs only while expanded, enabled, and with a concrete month and currency. */
internal fun darkSuggestionInputsLoadNeeded(
    expanded: Boolean,
    suggestionsEnabled: Boolean,
    month: YearMonth?,
    currency: CurrencyUnit?,
): Boolean = expanded && suggestionsEnabled && month != null && currency != null

/** Reads the stored suggestion state; failure is an honest Unavailable, never an empty state. */
internal suspend fun darkLoadSuggestionStateForCard(gateway: DarkInsightsGateway?): DarkSuggestionStateRead =
    try {
        gateway?.loadSuggestionState() ?: DarkSuggestionStateRead.Unavailable
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkSuggestionStateRead.Unavailable
    }

/** Only a Ready state read may feed evaluation and persistence; failure never substitutes empty. */
internal fun darkSuggestionStoredState(read: DarkSuggestionStateRead?): SuggestionDismissState? = (read as? DarkSuggestionStateRead.Ready)?.state

/**
 * Persists one expanded card emission only when both the stored state read is Ready and a stable
 * snapshot exists. A failed/unavailable state read therefore never calls save: the store
 * replaces its rows, so an empty substitute would clear the user's dismissals.
 */
internal suspend fun darkPersistSuggestionEmissionForCard(
    gateway: DarkInsightsGateway?,
    stateRead: DarkSuggestionStateRead?,
    expanded: Boolean,
    snapshot: LocalSuggestionSnapshot?,
    suggestionsEnabled: Boolean,
    reducedFrequency: Boolean,
    masked: Boolean,
    nowEpochMs: Long,
): Boolean {
    val stored = darkSuggestionStoredState(stateRead) ?: return false
    val evaluation =
        darkEvaluateLocalSuggestionsForUi(
            snapshot = snapshot,
            storedState = stored,
            suggestionsEnabled = suggestionsEnabled,
            reducedFrequency = reducedFrequency,
            masked = masked,
            nowEpochMs = nowEpochMs,
        ) ?: return false
    val next = darkSuggestionEmissionToPersist(expanded = expanded, current = stored, evaluation = evaluation) ?: return false
    return gateway?.saveSuggestionState(next, nowEpochMs) == true
}

/**
 * The pure display state of the expanded suggestions card. Every non-Ready branch renders an
 * explicit text and never the "no suggestions" empty copy: an unresolved scope, a missing period
 * or a failed read can never masquerade as an empty ledger.
 */
internal sealed interface DarkSuggestionCardContent {
    data object Disabled : DarkSuggestionCardContent

    data object StateLoading : DarkSuggestionCardContent

    data object StateUnavailable : DarkSuggestionCardContent

    data object PeriodUnsupported : DarkSuggestionCardContent

    data object ScopeCurrencyUnavailable : DarkSuggestionCardContent

    data object ScopeLedgerUnavailable : DarkSuggestionCardContent

    data object InputsLoading : DarkSuggestionCardContent

    data object InputsUnavailable : DarkSuggestionCardContent

    data class InputsFailed(
        val message: String,
    ) : DarkSuggestionCardContent

    data class Ready(
        val suggestions: List<LocalSuggestion>,
        val snapshot: LocalSuggestionSnapshot,
        val evaluation: LocalSuggestionEvaluation,
    ) : DarkSuggestionCardContent
}

/** What the card retry button must reload for a given state. */
internal enum class DarkSuggestionRetryAction {
    /** Re-read the stored suggestion state only. */
    ReloadState,

    /** Retry the suggestion inputs read for the current month/currency scope. */
    RetryInputs,

    /** Reload the Insights scope (report + budget landing) so currency/ledger can resolve. */
    ReloadScope,
}

/**
 * Retry routing: a failed state read reloads only the state, failed/unavailable inputs retry only
 * the inputs, and an unresolved scope (currency or ledger) asks the controller to reload the
 * report/budget landing instead of a no-op input retry. Unsupported periods and ready/loading
 * states offer no retry.
 */
internal fun darkSuggestionRetryAction(content: DarkSuggestionCardContent): DarkSuggestionRetryAction? =
    when (content) {
        DarkSuggestionCardContent.StateUnavailable -> DarkSuggestionRetryAction.ReloadState
        DarkSuggestionCardContent.ScopeCurrencyUnavailable,
        DarkSuggestionCardContent.ScopeLedgerUnavailable,
        -> DarkSuggestionRetryAction.ReloadScope
        DarkSuggestionCardContent.InputsUnavailable,
        is DarkSuggestionCardContent.InputsFailed,
        -> DarkSuggestionRetryAction.RetryInputs
        DarkSuggestionCardContent.Disabled,
        DarkSuggestionCardContent.StateLoading,
        DarkSuggestionCardContent.PeriodUnsupported,
        DarkSuggestionCardContent.InputsLoading,
        is DarkSuggestionCardContent.Ready,
        -> null
    }

/** Retry is offered for read failures and unresolved scope, never for an unsupported period. */
internal val DarkSuggestionCardContent.showsRetry: Boolean
    get() = darkSuggestionRetryAction(this) != null

/** The one status line for a card state; Ready with suggestions has none (rows render instead). */
internal fun darkSuggestionCardStatusText(content: DarkSuggestionCardContent): String? =
    when (content) {
        DarkSuggestionCardContent.Disabled -> DARK_SUGGESTIONS_DISABLED_TEXT
        DarkSuggestionCardContent.StateLoading,
        DarkSuggestionCardContent.InputsLoading,
        -> DARK_SUGGESTIONS_LOADING_TEXT
        DarkSuggestionCardContent.StateUnavailable -> DARK_SUGGESTIONS_STATE_FAILED_TEXT
        DarkSuggestionCardContent.PeriodUnsupported -> DARK_SUGGESTIONS_PERIOD_UNSUPPORTED_TEXT
        DarkSuggestionCardContent.ScopeCurrencyUnavailable -> DARK_SUGGESTIONS_SCOPE_CURRENCY_UNAVAILABLE_TEXT
        DarkSuggestionCardContent.ScopeLedgerUnavailable -> DARK_SUGGESTIONS_SCOPE_LEDGER_UNAVAILABLE_TEXT
        DarkSuggestionCardContent.InputsUnavailable -> DARK_SUGGESTIONS_INPUTS_UNAVAILABLE_TEXT
        is DarkSuggestionCardContent.InputsFailed -> content.message
        is DarkSuggestionCardContent.Ready ->
            if (content.suggestions.isEmpty()) DARK_SUGGESTIONS_EMPTY_TEXT else null
    }

/**
 * Pure card display/state resolver. The order is deliberate: a still-loading stored state shows
 * loading even when suggestions are off (the toggle needs the loaded state), then the master
 * switch wins over every input state, then scope must be resolved (period, currency, ledger)
 * before inputs can be considered. A Ready input without a stable snapshot is an unresolved
 * scope, never an empty result; evaluation runs only for a full Ready state.
 */
internal fun darkSuggestionCardContent(
    suggestionsEnabled: Boolean,
    stateRead: DarkSuggestionStateRead?,
    month: YearMonth?,
    scopeCurrency: CurrencyUnit?,
    ledgerId: LedgerId?,
    inputsRead: DarkSuggestionInputsRead?,
    inputsLoading: Boolean,
    snapshot: LocalSuggestionSnapshot?,
    reducedFrequency: Boolean = false,
    masked: Boolean = false,
    nowEpochMs: Long = 0L,
): DarkSuggestionCardContent {
    val storedState =
        when (stateRead) {
            null -> return DarkSuggestionCardContent.StateLoading
            DarkSuggestionStateRead.Unavailable -> return DarkSuggestionCardContent.StateUnavailable
            is DarkSuggestionStateRead.Ready -> stateRead.state
        }
    if (!suggestionsEnabled) return DarkSuggestionCardContent.Disabled
    if (month == null) return DarkSuggestionCardContent.PeriodUnsupported
    if (scopeCurrency == null) return DarkSuggestionCardContent.ScopeCurrencyUnavailable
    if (ledgerId == null) return DarkSuggestionCardContent.ScopeLedgerUnavailable
    if (inputsLoading) return DarkSuggestionCardContent.InputsLoading
    when (inputsRead) {
        null -> return DarkSuggestionCardContent.InputsLoading
        DarkSuggestionInputsRead.Unavailable -> return DarkSuggestionCardContent.InputsUnavailable
        is DarkSuggestionInputsRead.Failed -> return DarkSuggestionCardContent.InputsFailed(inputsRead.message)
        is DarkSuggestionInputsRead.Ready -> Unit
    }
    val resolvedSnapshot = snapshot ?: return DarkSuggestionCardContent.ScopeLedgerUnavailable
    val evaluation =
        darkEvaluateLocalSuggestionsForUi(
            snapshot = resolvedSnapshot,
            storedState = storedState,
            suggestionsEnabled = true,
            reducedFrequency = reducedFrequency,
            masked = masked,
            nowEpochMs = nowEpochMs,
        ) ?: return DarkSuggestionCardContent.InputsUnavailable
    return DarkSuggestionCardContent.Ready(
        suggestions = evaluation.suggestions,
        snapshot = resolvedSnapshot,
        evaluation = evaluation,
    )
}

/**
 * Serializes every whole-state suggestion-store write of one card: auto emission, dismissal and
 * snooze share one mutex, each re-reads the latest stored state (merged, never stale), persists
 * the next state and only then publishes it as the latest read. A failed/unavailable initial
 * read or a failed save never becomes empty state and never overwrites existing rows.
 */
internal class DarkSuggestionStateWriter(
    private val gateway: DarkInsightsGateway?,
) {
    private val mutex = Mutex()

    var read: DarkSuggestionStateRead? = null
        private set

    suspend fun loadState(): DarkSuggestionStateRead =
        mutex.withLock {
            val loaded = darkLoadSuggestionStateForCard(gateway)
            read = loaded
            loaded
        }

    suspend fun persistEmission(
        expanded: Boolean,
        snapshot: LocalSuggestionSnapshot?,
        suggestionsEnabled: Boolean,
        reducedFrequency: Boolean,
        masked: Boolean,
        nowEpochMs: Long,
    ): Boolean =
        mutex.withLock {
            val stored = darkSuggestionStoredState(read) ?: return@withLock false
            val evaluation =
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = snapshot,
                    storedState = stored,
                    suggestionsEnabled = suggestionsEnabled,
                    reducedFrequency = reducedFrequency,
                    masked = masked,
                    nowEpochMs = nowEpochMs,
                ) ?: return@withLock false
            val next =
                darkSuggestionEmissionToPersist(
                    expanded = expanded,
                    current = stored,
                    evaluation = evaluation,
                ) ?: return@withLock false
            if (gateway?.saveSuggestionState(next, nowEpochMs) == true) {
                read = DarkSuggestionStateRead.Ready(next)
                true
            } else {
                false
            }
        }

    suspend fun applyStateChange(
        nowEpochMs: Long,
        transform: (SuggestionDismissState) -> SuggestionDismissState,
    ): Boolean =
        mutex.withLock {
            val stored = darkSuggestionStoredState(read) ?: return@withLock false
            val next = transform(stored)
            if (next == stored) return@withLock false
            if (gateway?.saveSuggestionState(next, nowEpochMs) == true) {
                read = DarkSuggestionStateRead.Ready(next)
                true
            } else {
                false
            }
        }

    suspend fun dismiss(
        dedupeKey: String,
        nowEpochMs: Long,
    ): Boolean = applyStateChange(nowEpochMs) { current -> current.dismiss(dedupeKey) }

    suspend fun snooze(
        dedupeKey: String,
        untilEpochMs: Long,
        nowEpochMs: Long,
    ): Boolean = applyStateChange(nowEpochMs) { current -> current.snooze(dedupeKey, untilEpochMs) }
}

/**
 * Patches the card's DISPLAY state from the persisted merged writer state after a user action.
 * Dismissed/snoozed keys come from the latest persisted state (so two rapid taps that both saved
 * before recomposition never drop the first dismissal), while emittedKeys are taken from the
 * existing display state only: the current session's emitted keys are never fed into display
 * evaluation, so just-shown suggestions stay visible until dismissed or the next session reloads.
 * Non-Ready display or persisted states stay untouched.
 */
internal fun darkSuggestionDisplayStateFromPersisted(
    persistedRead: DarkSuggestionStateRead?,
    displayRead: DarkSuggestionStateRead?,
): DarkSuggestionStateRead? {
    val persisted = darkSuggestionStoredState(persistedRead) ?: return displayRead
    val display = darkSuggestionStoredState(displayRead) ?: return displayRead
    return DarkSuggestionStateRead.Ready(persisted.copy(emittedKeys = display.emittedKeys))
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
    dataVersion: Int = 0,
    onSuggestionPrefill: (SuggestionPrefillCandidate) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val preferences = LocalAppearancePreferences.current
    val masked = LocalAmountMask.current || preferences.amountMasked()
    val gateway = controller.gateway
    var expanded by rememberSaveable { mutableStateOf(darkInsightsSuggestionsInitiallyExpanded()) }
    val stateWriter = remember(controller, gateway) { DarkSuggestionStateWriter(gateway) }
    var stateRead by remember(stateWriter) { mutableStateOf<DarkSuggestionStateRead?>(null) }
    var stateReloadNonce by remember(stateWriter) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(controller, gateway, stateReloadNonce) {
        stateRead = stateWriter.loadState()
    }
    val suggestionsEnabled = preferences.suggestionsEnabled()
    val reducedFrequency = preferences.suggestionReducedFrequency()
    val inputMonth = controller.budgetMonth
    val scopeCurrency = darkSuggestionScopeCurrency(controller.budgetState, controller.reportData, gateway?.ledgerCurrency)
    LaunchedEffect(
        controller,
        dataVersion,
        inputMonth,
        scopeCurrency,
        expanded,
        suggestionsEnabled,
        controller.suggestionInputsReloadNonce,
        gateway?.ledgerId,
        gateway?.ledgerCurrency,
    ) {
        if (darkSuggestionInputsLoadNeeded(expanded, suggestionsEnabled, inputMonth, scopeCurrency)) {
            controller.loadSuggestionInputs(dataVersion, reuseLoaded = true)
        }
    }
    val scopedInputs = controller.suggestionInputsForScope(dataVersion)
    val snapshot =
        remember(
            controller.budgetMonth,
            controller.budgetState,
            controller.reportData,
            scopedInputs,
            gateway?.ledgerId,
            gateway?.ledgerCurrency,
            dataVersion,
        ) {
            darkLocalSuggestionSnapshotForUi(controller, dataVersion)
        }
    val stateReady = (stateRead as? DarkSuggestionStateRead.Ready)?.state
    val nowEpochMs =
        remember(snapshot, stateRead, suggestionsEnabled, reducedFrequency, masked) {
            Clock.System.now().toEpochMilliseconds()
        }
    val content =
        darkSuggestionCardContent(
            suggestionsEnabled = suggestionsEnabled,
            stateRead = stateRead,
            month = inputMonth,
            scopeCurrency = scopeCurrency,
            ledgerId = gateway?.ledgerId,
            inputsRead = scopedInputs,
            inputsLoading = controller.suggestionInputsLoading,
            snapshot = snapshot,
            reducedFrequency = reducedFrequency,
            masked = masked,
            nowEpochMs = nowEpochMs,
        )
    val statusText = darkSuggestionCardStatusText(content)
    val suggestions = (content as? DarkSuggestionCardContent.Ready)?.suggestions.orEmpty()
    LaunchedEffect(controller, expanded, stateRead, snapshot, suggestionsEnabled, reducedFrequency, masked) {
        // Emit at most once per expanded card; the shared writer serializes this whole-state write
        // with dismissal/snooze writes and always merges against the latest stored state. The
        // writer's persisted merged state is NOT fed back into stateRead: the current session's
        // emittedKeys would otherwise hide the suggestions that were just shown. Display state
        // changes only when the user dismisses/snoozes or when a new state read lands.
        stateWriter.persistEmission(
            expanded = expanded,
            snapshot = snapshot,
            suggestionsEnabled = suggestionsEnabled,
            reducedFrequency = reducedFrequency,
            masked = masked,
            nowEpochMs = nowEpochMs,
        )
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
            if (statusText != null) {
                Text(
                    text = statusText,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            if (content is DarkSuggestionCardContent.Ready) {
                for (suggestion in suggestions) {
                    DarkSuggestionRow(
                        suggestion = suggestion,
                        masked = masked,
                        onDismiss = {
                            scope.launch {
                                val saved = stateWriter.dismiss(suggestion.dedupeKey, nowEpochMs)
                                if (saved) {
                                    stateRead = darkSuggestionDisplayStateFromPersisted(stateWriter.read, stateRead)
                                }
                            }
                        },
                        onPrefill = {
                            val candidate = darkSuggestionPrefillCandidate(suggestion, masked)
                            if (candidate != null) onSuggestionPrefill(candidate)
                        },
                    )
                }
            }
            if (content.showsRetry) {
                QuietSurfaceButton(
                    text = DARK_SUGGESTIONS_RETRY_ACTION,
                    onClick = {
                        when (darkSuggestionRetryAction(content)) {
                            DarkSuggestionRetryAction.ReloadState -> stateReloadNonce += 1
                            DarkSuggestionRetryAction.RetryInputs -> controller.retrySuggestionInputs()
                            DarkSuggestionRetryAction.ReloadScope -> controller.retry()
                            null -> Unit
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (stateReady != null) {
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
