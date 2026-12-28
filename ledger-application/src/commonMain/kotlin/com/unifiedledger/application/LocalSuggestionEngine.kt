package com.unifiedledger.application

import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId

/*
 * B16 (T18 B16-18-01/02) pure offline local suggestion rules.
 *
 * This file is advisory-only and deterministic: no network, no persistence, no UI, no
 * floating point, and no write path. Every displayed amount is derived from verified local
 * exact integer statistics supplied in [LocalSuggestionSnapshot]. Untrusted merchant
 * names, memos and imported text are inert data and are never parsed as commands or copied
 * into suggestion output. A [SuggestionPrefillCandidate] is a read-only hint that can only
 * open the existing quick-entry form for explicit user confirmation; it is never executable.
 */

const val BUDGET_APPROACHING_LIMIT_BASIS_POINTS: Long = 8_000L
const val RECURRING_DUE_SOON_WINDOW_MS: Long = 3L * 24L * 60L * 60L * 1_000L
const val LARGE_CATEGORY_SPIKE_PERCENT: Long = 150L

enum class SuggestionRuleId {
    BUDGET_CROSSED_OVER,
    BUDGET_APPROACHING_LIMIT,
    RECURRING_DUE_SOON,
    LARGE_CATEGORY_SPIKE,
}

data class SuggestionScope(
    val ledgerId: LedgerId,
    val periodKey: String,
    val currencyCode: String,
) {
    init {
        require(periodKey.isNotBlank()) { "suggestion periodKey must not be blank" }
        require(currencyCode.isNotBlank()) { "suggestion currencyCode must not be blank" }
    }
}

/** Stable dedupe key for exactly one rule in one ledger/period/currency scope. */
fun suggestionDedupeKey(
    scope: SuggestionScope,
    ruleId: SuggestionRuleId,
): String =
    listOf(scope.ledgerId.value, ruleId.name, scope.periodKey, scope.currencyCode)
        .joinToString(separator = "|") { escapeDedupePart(it) }

private fun escapeDedupePart(value: String): String =
    buildString {
        for (character in value) {
            when (character) {
                '%' -> append("%25")
                '|' -> append("%7C")
                else -> append(character)
            }
        }
    }

enum class SuggestionEntryKind {
    EXPENSE,
    INCOME,
    TRANSFER,
}

/** One structured local exact fact. [amountMinor] is null only for a privacy-masked redaction. */
data class SuggestionEvidence(
    val metricLabel: String,
    val amountMinor: Long?,
    val currencyCode: String,
    val referenceIds: List<String> = emptyList(),
)

/**
 * Optional read-only prefill hint. It never carries a ledger command: the only permitted use
 * is opening the existing quick-entry form so the user can explicitly confirm every field.
 */
data class SuggestionPrefillCandidate(
    val entryKind: SuggestionEntryKind,
    val suggestedCategoryId: CategoryId?,
    val suggestedAmountMinor: Long,
    val currencyCode: String,
    val explanation: String,
    val recurringTarget: RecurringBillSuggestionTarget? = null,
) {
    init {
        require(suggestedAmountMinor >= 0L) { "suggested amount must be non-negative" }
        require(currencyCode.isNotBlank()) { "prefill currencyCode must not be blank" }
    }

    val isReadOnlyHint: Boolean
        get() = true

    val isDirectlyExecutable: Boolean
        get() = false

    val requiresExplicitUserConfirmation: Boolean
        get() = true
}

data class LocalSuggestion(
    val suggestionId: String,
    val dedupeKey: String,
    val scope: SuggestionScope,
    val ruleId: SuggestionRuleId,
    val headline: String,
    val evidence: List<SuggestionEvidence>,
    val prefillCandidate: SuggestionPrefillCandidate?,
    val suppressedByMask: Boolean,
) {
    /** Read-only advisory text for accessibility; amount figures are absent when masked. */
    val accessibilityText: String
        get() {
            if (suppressedByMask) return headline
            val details =
                evidence.mapNotNull { item ->
                    val amount = item.amountMinor ?: return@mapNotNull null
                    "${item.metricLabel} ${formatExactMinorUnits(amount)} ${item.currencyCode}"
                }
            return if (details.isEmpty()) headline else "$headline ${details.joinToString("；")}。"
        }

    val isDirectlyExecutable: Boolean
        get() = false

    val requiresExplicitUserConfirmation: Boolean
        get() = true
}

data class SuggestionDismissState(
    val dismissedKeys: Set<String> = emptySet(),
    val snoozedUntilByKey: Map<String, Long> = emptyMap(),
    val suggestionsEnabled: Boolean = true,
    val reducedFrequency: Boolean = false,
    /** Keys already fired once in this period; carried forward through [LocalSuggestionEvaluation]. */
    val emittedKeys: Set<String> = emptySet(),
) {
    fun dismiss(dedupeKey: String): SuggestionDismissState =
        copy(
            dismissedKeys = dismissedKeys + dedupeKey,
            snoozedUntilByKey = snoozedUntilByKey - dedupeKey,
        )

    fun snooze(
        dedupeKey: String,
        untilEpochMs: Long,
    ): SuggestionDismissState =
        copy(
            snoozedUntilByKey = snoozedUntilByKey + (dedupeKey to untilEpochMs),
            emittedKeys = emittedKeys - dedupeKey,
        )

    fun withSuggestionsEnabled(enabled: Boolean): SuggestionDismissState = copy(suggestionsEnabled = enabled)

    fun withReducedFrequency(reduced: Boolean): SuggestionDismissState = copy(reducedFrequency = reduced)
}

data class SuggestionBudgetObservation(
    val categoryId: CategoryId? = null,
    val limitMinorUnits: Long? = null,
    val netExpenseMinorUnits: Long? = null,
)

data class SuggestionRecurringItem(
    val recurringId: String,
    val categoryId: CategoryId? = null,
    val expectedAmountMinor: Long? = null,
    val dueAtEpochMs: Long? = null,
    val active: Boolean = true,
    /** Untrusted display text; kept inert and never copied into suggestion output. */
    val displayName: String = "",
    val recurringTarget: RecurringBillSuggestionTarget? = null,
)

data class SuggestionCategorySpending(
    val categoryId: CategoryId,
    val currentPeriodExpenseMinorUnits: Long? = null,
    val previousPeriodExpenseMinorUnits: Long? = null,
)

data class LocalSuggestionSnapshot(
    val scope: SuggestionScope,
    val budgets: List<SuggestionBudgetObservation> = emptyList(),
    val recurringItems: List<SuggestionRecurringItem> = emptyList(),
    val categorySpending: List<SuggestionCategorySpending> = emptyList(),
    /** Untrusted text kept only as inert data; never parsed, executed, or rendered. */
    val untrustedMerchantNames: List<String> = emptyList(),
    val untrustedMemos: List<String> = emptyList(),
    val untrustedImportedText: List<String> = emptyList(),
)

data class LocalSuggestionEvaluation(
    val suggestions: List<LocalSuggestion>,
    val nextState: SuggestionDismissState,
)

/** Exact Long formatting for minor units (CNY precision 2); no binary floating point. */
fun formatExactMinorUnits(
    amountMinor: Long,
    precision: Int = 2,
): String {
    require(precision in 0..18) { "precision must be in 0..18" }
    val raw = amountMinor.toString()
    val negative = raw.startsWith("-")
    val digits = if (negative) raw.substring(1) else raw
    if (precision == 0) return if (negative) "-$digits" else digits
    val padded = digits.padStart(precision + 1, '0')
    val splitIndex = padded.length - precision
    val whole = padded.substring(0, splitIndex)
    val fraction = padded.substring(splitIndex)
    val sign = if (negative) "-" else ""
    return "$sign$whole.$fraction"
}

/**
 * Exact 80% (8000 basis points) threshold in integer arithmetic. For `0 < net <= limit`,
 * `net / limit >= 4 / 5` is equivalent to `limit - net <= floor(limit / 5)`, so no
 * multiplication or overflow is involved. Over-limit and zero-usage observations return false.
 */
fun isApproachingBudgetLimit(
    netExpenseMinorUnits: Long,
    limitMinorUnits: Long,
): Boolean {
    if (limitMinorUnits <= 0L || netExpenseMinorUnits <= 0L) return false
    if (netExpenseMinorUnits > limitMinorUnits) return false
    val remaining = limitMinorUnits - netExpenseMinorUnits
    return remaining <= limitMinorUnits / 5L
}

/**
 * Exact 150% spike threshold: `current >= ceil(3 * previous / 2)`, expressed overflow-free as
 * `(current - previous) >= ceil(previous / 2)` for `current > previous > 0`.
 */
fun isLargeCategorySpike(
    currentPeriodExpenseMinorUnits: Long,
    previousPeriodExpenseMinorUnits: Long,
): Boolean {
    if (previousPeriodExpenseMinorUnits <= 0L) return false
    if (currentPeriodExpenseMinorUnits <= previousPeriodExpenseMinorUnits) return false
    val increase = currentPeriodExpenseMinorUnits - previousPeriodExpenseMinorUnits
    val requiredIncrease = previousPeriodExpenseMinorUnits / 2L + previousPeriodExpenseMinorUnits % 2L
    return increase >= requiredIncrease
}

/**
 * Pure evaluator. Returns active suggestions plus the next dismiss/emitted state.
 *
 * - `suggestionsEnabled == false` returns empty without consuming any event.
 * - Each dedupe key fires once across refreshes through [SuggestionDismissState.emittedKeys].
 * - Dismissed keys are suppressed permanently; snoozed keys are suppressed until `nowEpochMs`.
 * - `masked == true` returns redacted suggestions with zero amount figures anywhere and no prefill.
 * - `reducedFrequency == true` keeps only critical [SuggestionRuleId.BUDGET_CROSSED_OVER].
 * - Missing/negative/invalid observations are skipped safely; no fabricated values are emitted.
 */
fun evaluateLocalSuggestions(
    snapshot: LocalSuggestionSnapshot,
    state: SuggestionDismissState,
    masked: Boolean,
    nowEpochMs: Long,
): LocalSuggestionEvaluation {
    if (!state.suggestionsEnabled) {
        return LocalSuggestionEvaluation(suggestions = emptyList(), nextState = state)
    }
    val scope = snapshot.scope
    val candidates =
        listOfNotNull(
            evaluateBudgetCrossedOver(snapshot),
            evaluateBudgetApproaching(snapshot),
            evaluateRecurringDueSoon(snapshot, nowEpochMs),
            evaluateLargeCategorySpike(snapshot),
        )
    val emittedKeys = state.emittedKeys.toMutableSet()
    val snoozedUntilByKey = state.snoozedUntilByKey.toMutableMap()
    val suggestions = mutableListOf<LocalSuggestion>()
    for (candidate in candidates) {
        if (state.reducedFrequency && candidate.ruleId != SuggestionRuleId.BUDGET_CROSSED_OVER) continue
        val dedupeKey = suggestionDedupeKey(scope, candidate.ruleId)
        if (dedupeKey in state.dismissedKeys) continue
        val snoozedUntil = snoozedUntilByKey[dedupeKey]
        if (snoozedUntil != null && nowEpochMs < snoozedUntil) continue
        if (dedupeKey in emittedKeys) continue
        emittedKeys += dedupeKey
        snoozedUntilByKey.remove(dedupeKey)
        suggestions += buildLocalSuggestion(scope, candidate, masked)
    }
    return LocalSuggestionEvaluation(
        suggestions = suggestions,
        nextState = state.copy(emittedKeys = emittedKeys, snoozedUntilByKey = snoozedUntilByKey),
    )
}

private const val EVIDENCE_BUDGET_LIMIT_MINOR = "budget_limit_minor"
private const val EVIDENCE_BUDGET_NET_EXPENSE_MINOR = "budget_net_expense_minor"
private const val EVIDENCE_BUDGET_OVERSPENT_MINOR = "budget_overspent_minor"
private const val EVIDENCE_BUDGET_REMAINING_MINOR = "budget_remaining_minor"
private const val EVIDENCE_RECURRING_EXPECTED_MINOR = "recurring_expected_amount_minor"
private const val EVIDENCE_CATEGORY_CURRENT_MINOR = "category_current_expense_minor"
private const val EVIDENCE_CATEGORY_PREVIOUS_MINOR = "category_previous_expense_minor"
private const val EVIDENCE_CATEGORY_INCREASE_MINOR = "category_expense_increase_minor"

private data class RuleCandidate(
    val ruleId: SuggestionRuleId,
    val headline: String,
    val maskedHeadline: String,
    val evidence: List<SuggestionEvidence>,
    val prefillCandidate: SuggestionPrefillCandidate?,
)

private data class UsableBudget(
    val observation: SuggestionBudgetObservation,
    val limitMinorUnits: Long,
    val netExpenseMinorUnits: Long,
) {
    val isTotal: Boolean
        get() = observation.categoryId == null

    val referenceIds: List<String>
        get() {
            val categoryId = observation.categoryId
            val scopeKey =
                if (categoryId == null) {
                    budgetScopeKey(BudgetScope.Total)
                } else {
                    budgetScopeKey(BudgetScope.Category(categoryId))
                }
            return listOf(scopeKey)
        }
}

private data class CrossedOverBudget(
    val budget: UsableBudget,
    val overspentMinorUnits: Long,
)

private data class ApproachingBudget(
    val budget: UsableBudget,
    val remainingMinorUnits: Long,
)

private data class DueRecurringItem(
    val item: SuggestionRecurringItem,
    val expectedAmountMinor: Long,
    val dueAtEpochMs: Long,
)

private data class SpikeObservation(
    val categoryId: CategoryId,
    val currentMinorUnits: Long,
    val previousMinorUnits: Long,
    val increaseMinorUnits: Long,
)

private fun usableBudgets(snapshot: LocalSuggestionSnapshot): List<UsableBudget> =
    snapshot.budgets.mapNotNull { observation ->
        val limit = observation.limitMinorUnits ?: return@mapNotNull null
        val net = observation.netExpenseMinorUnits ?: return@mapNotNull null
        if (limit < 0L || net < 0L) return@mapNotNull null
        UsableBudget(observation = observation, limitMinorUnits = limit, netExpenseMinorUnits = net)
    }

private fun evaluateBudgetCrossedOver(snapshot: LocalSuggestionSnapshot): RuleCandidate? {
    val selected =
        usableBudgets(snapshot)
            .filter { it.netExpenseMinorUnits > it.limitMinorUnits }
            .map { budget -> CrossedOverBudget(budget, budget.netExpenseMinorUnits - budget.limitMinorUnits) }
            .sortedWith(
                compareByDescending<CrossedOverBudget> { it.overspentMinorUnits }
                    .thenBy { if (it.budget.isTotal) 0 else 1 }
                    .thenBy {
                        it.budget.observation.categoryId
                            ?.value ?: ""
                    },
            ).firstOrNull()
            ?: return null
    val currency = snapshot.scope.currencyCode
    val evidence =
        listOf(
            SuggestionEvidence(EVIDENCE_BUDGET_LIMIT_MINOR, selected.budget.limitMinorUnits, currency, selected.budget.referenceIds),
            SuggestionEvidence(EVIDENCE_BUDGET_NET_EXPENSE_MINOR, selected.budget.netExpenseMinorUnits, currency, selected.budget.referenceIds),
            SuggestionEvidence(EVIDENCE_BUDGET_OVERSPENT_MINOR, selected.overspentMinorUnits, currency, selected.budget.referenceIds),
        )
    val prefix = if (selected.budget.isTotal) "本期支出" else "本期分类支出"
    return RuleCandidate(
        ruleId = SuggestionRuleId.BUDGET_CROSSED_OVER,
        headline = "${prefix}已超出预算 ${formatExactMinorUnits(selected.overspentMinorUnits)} $currency。",
        maskedHeadline = "${prefix}已超出预算，金额已隐藏。",
        evidence = evidence,
        prefillCandidate = null,
    )
}

private fun evaluateBudgetApproaching(snapshot: LocalSuggestionSnapshot): RuleCandidate? {
    val selected =
        usableBudgets(snapshot)
            .filter { isApproachingBudgetLimit(it.netExpenseMinorUnits, it.limitMinorUnits) }
            .map { budget -> ApproachingBudget(budget, budget.limitMinorUnits - budget.netExpenseMinorUnits) }
            .sortedWith(
                compareBy<ApproachingBudget> { it.remainingMinorUnits }
                    .thenBy { if (it.budget.isTotal) 0 else 1 }
                    .thenBy {
                        it.budget.observation.categoryId
                            ?.value ?: ""
                    },
            ).firstOrNull()
            ?: return null
    val currency = snapshot.scope.currencyCode
    val evidence =
        listOf(
            SuggestionEvidence(EVIDENCE_BUDGET_LIMIT_MINOR, selected.budget.limitMinorUnits, currency, selected.budget.referenceIds),
            SuggestionEvidence(EVIDENCE_BUDGET_NET_EXPENSE_MINOR, selected.budget.netExpenseMinorUnits, currency, selected.budget.referenceIds),
            SuggestionEvidence(EVIDENCE_BUDGET_REMAINING_MINOR, selected.remainingMinorUnits, currency, selected.budget.referenceIds),
        )
    val prefix = if (selected.budget.isTotal) "本期支出" else "本期分类支出"
    return RuleCandidate(
        ruleId = SuggestionRuleId.BUDGET_APPROACHING_LIMIT,
        headline = "${prefix}已接近预算上限，剩余 ${formatExactMinorUnits(selected.remainingMinorUnits)} $currency。",
        maskedHeadline = "${prefix}已接近预算上限，金额已隐藏。",
        evidence = evidence,
        prefillCandidate = null,
    )
}

private fun isDueSoon(
    dueAtEpochMs: Long,
    nowEpochMs: Long,
    windowMs: Long,
): Boolean {
    if (dueAtEpochMs < nowEpochMs) return false
    val latest = if (nowEpochMs > Long.MAX_VALUE - windowMs) Long.MAX_VALUE else nowEpochMs + windowMs
    return dueAtEpochMs <= latest
}

private fun evaluateRecurringDueSoon(
    snapshot: LocalSuggestionSnapshot,
    nowEpochMs: Long,
): RuleCandidate? {
    val scope = snapshot.scope
    val dueItems =
        snapshot.recurringItems
            .mapNotNull { item ->
                if (!item.active) return@mapNotNull null
                val expected = item.expectedAmountMinor ?: return@mapNotNull null
                val dueAt = item.dueAtEpochMs ?: return@mapNotNull null
                if (expected <= 0L) return@mapNotNull null
                if (!isDueSoon(dueAt, nowEpochMs, RECURRING_DUE_SOON_WINDOW_MS)) return@mapNotNull null
                DueRecurringItem(item = item, expectedAmountMinor = expected, dueAtEpochMs = dueAt)
            }.sortedWith(
                compareBy<DueRecurringItem> { it.dueAtEpochMs }.thenBy { it.item.recurringId },
            )
    val earliest = dueItems.firstOrNull() ?: return null
    val currency = scope.currencyCode
    val evidence =
        dueItems.map { due ->
            SuggestionEvidence(
                metricLabel = EVIDENCE_RECURRING_EXPECTED_MINOR,
                amountMinor = due.expectedAmountMinor,
                currencyCode = currency,
                referenceIds = listOf(due.item.recurringId),
            )
        }
    val prefill =
        SuggestionPrefillCandidate(
            entryKind = SuggestionEntryKind.EXPENSE,
            suggestedCategoryId = earliest.item.categoryId,
            suggestedAmountMinor = earliest.expectedAmountMinor,
            currencyCode = currency,
            recurringTarget = earliest.item.recurringTarget,
            explanation = "周期性支出即将到期，可打开快速记一笔核对后确认。",
        )
    return RuleCandidate(
        ruleId = SuggestionRuleId.RECURRING_DUE_SOON,
        headline = "有周期性支出即将到期，预计需支付 ${formatExactMinorUnits(earliest.expectedAmountMinor)} $currency。",
        maskedHeadline = "有周期性支出即将到期，金额已隐藏。",
        evidence = evidence,
        prefillCandidate = prefill,
    )
}

private fun evaluateLargeCategorySpike(snapshot: LocalSuggestionSnapshot): RuleCandidate? {
    val selected =
        snapshot.categorySpending
            .mapNotNull { spending ->
                val current = spending.currentPeriodExpenseMinorUnits ?: return@mapNotNull null
                val previous = spending.previousPeriodExpenseMinorUnits ?: return@mapNotNull null
                if (!isLargeCategorySpike(current, previous)) return@mapNotNull null
                SpikeObservation(
                    categoryId = spending.categoryId,
                    currentMinorUnits = current,
                    previousMinorUnits = previous,
                    increaseMinorUnits = current - previous,
                )
            }.sortedWith(
                compareByDescending<SpikeObservation> { it.increaseMinorUnits }.thenBy { it.categoryId.value },
            ).firstOrNull()
            ?: return null
    val currency = snapshot.scope.currencyCode
    val referenceIds = listOf(selected.categoryId.value)
    val evidence =
        listOf(
            SuggestionEvidence(EVIDENCE_CATEGORY_CURRENT_MINOR, selected.currentMinorUnits, currency, referenceIds),
            SuggestionEvidence(EVIDENCE_CATEGORY_PREVIOUS_MINOR, selected.previousMinorUnits, currency, referenceIds),
            SuggestionEvidence(EVIDENCE_CATEGORY_INCREASE_MINOR, selected.increaseMinorUnits, currency, referenceIds),
        )
    return RuleCandidate(
        ruleId = SuggestionRuleId.LARGE_CATEGORY_SPIKE,
        headline = "有分类本期支出较上期明显上升，增加 ${formatExactMinorUnits(selected.increaseMinorUnits)} $currency。",
        maskedHeadline = "有分类本期支出较上期明显上升，金额已隐藏。",
        evidence = evidence,
        prefillCandidate = null,
    )
}

private fun buildLocalSuggestion(
    scope: SuggestionScope,
    candidate: RuleCandidate,
    masked: Boolean,
): LocalSuggestion {
    val dedupeKey = suggestionDedupeKey(scope, candidate.ruleId)
    val evidence =
        if (masked) {
            candidate.evidence.map { item ->
                item.copy(amountMinor = null, referenceIds = emptyList())
            }
        } else {
            candidate.evidence
        }
    return LocalSuggestion(
        suggestionId = "local-suggestion:$dedupeKey",
        dedupeKey = dedupeKey,
        scope = scope,
        ruleId = candidate.ruleId,
        headline = if (masked) candidate.maskedHeadline else candidate.headline,
        evidence = evidence,
        prefillCandidate = if (masked) null else candidate.prefillCandidate,
        suppressedByMask = masked,
    )
}
