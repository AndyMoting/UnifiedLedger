package com.unifiedledger.application

import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import kotlinx.datetime.plus

/*
 * Local suggestion inputs: maps the real ledger reads (recurring bill overview and two months of
 * the unified monthly activity projection) into the exact integer observations the offline
 * suggestion engine consumes. Pure and deterministic: no persistence, no network, no floating
 * point. The caller supplies the scope currency resolved from the budget/ledger/report state;
 * records of another currency are never coerced or summed across currencies. Recurring items are
 * scoped to the selected natural month and the date-level due window anchored at the real today.
 */

/** The mapped inputs the suggestion engine consumes in addition to the monthly budget. */
data class SuggestionInputs(
    val recurringItems: List<SuggestionRecurringItem> = emptyList(),
    val categorySpending: List<SuggestionCategorySpending> = emptyList(),
)

sealed interface SuggestionInputsResult {
    data class Ready(
        val inputs: SuggestionInputs,
    ) : SuggestionInputsResult

    /** Inconsistent ledger/month payloads or checked Long overflow; never truncated or zeroed. */
    data object InvalidState : SuggestionInputsResult
}

/**
 * The occurrence stages that already closed the occurrence forever: a linked confirmation, a
 * user skip, a frozen unknown commit and a DRAFT_READY occurrence (terminal per the domain
 * contract: the draft already prompts the user, so it never also fires a due-soon suggestion).
 */
private val handledRecurringStages =
    setOf(
        RecurringBillOccurrenceStage.DRAFT_READY,
        RecurringBillOccurrenceStage.LINKED_CONFIRMED,
        RecurringBillOccurrenceStage.SKIPPED,
        RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
    )

/**
 * Maps the same-ledger recurring overview into due-soon suggestion items for one selected
 * natural month and the date-level window `today .. today + 3` (frozen Asia/Shanghai dates).
 *
 * Only occurrences whose `scheduledDate` lies in [selectedMonth] AND inside that date window
 * are mapped: the list is tightly bounded by the suggestion window, an occurrence only ever
 * belongs to the one month of its scheduled date (so an adjacent month's view never repeats a
 * dismissed occurrence under a new dedupe key), and past/overdue occurrences never enter the
 * list. Only occurrences of a plan whose current revision is a non-paused fixed amount in the
 * scope currency with a strictly positive exact amount are mapped; handled stages
 * (DRAFT_READY, LINKED_CONFIRMED, SKIPPED, UNKNOWN_COMMIT_FROZEN) and occurrences with an
 * ACTIVE link are excluded rather than emitted inactive.
 *
 * The due instant keeps the engine's `[now, now + 3d]` window aligned with the date window:
 * today's occurrence uses the last millisecond of today's Asia/Shanghai calendar day (never
 * earlier than the captured [nowEpochMs]), so it stays eligible for the whole day even when
 * evaluation runs later than the read; today+1..today+3 use the start of that calendar day in
 * Asia/Shanghai, which is always inside `now + 3d` for any instant today and still inside the
 * date window. Untrusted display text is never copied.
 */
fun suggestionRecurringItems(
    overview: RecurringBillOverview,
    currency: CurrencyUnit,
    selectedMonth: YearMonth,
    today: RecurringBillDate,
    nowEpochMs: Long,
): List<SuggestionRecurringItem> {
    val todayDate = today.toLocalDate()
    val windowEndDate = todayDate.plus(RECURRING_DUE_SOON_DATE_DAYS, DateTimeUnit.DAY)
    val todayEndMinusOneMs = MonthlyBuckets.dayEndExclusive(todayDate).toEpochMilliseconds() - 1L
    return overview.occurrences
        .mapNotNull { view ->
            val revision = view.revision
            if (revision.paused) return@mapNotNull null
            if (revision.amountKind != RecurringBillAmountKind.FIXED) return@mapNotNull null
            if (revision.currency != currency) return@mapNotNull null
            val fixed = revision.fixedAmount ?: return@mapNotNull null
            if (fixed.currency != currency) return@mapNotNull null
            if (fixed.minorUnits <= 0L) return@mapNotNull null
            val occurrence = view.occurrence
            val scheduled = occurrence.scheduledDate
            if (scheduled.year != selectedMonth.year || scheduled.month != selectedMonth.month.number) {
                return@mapNotNull null
            }
            val scheduledDate = scheduled.toLocalDate()
            if (scheduledDate < todayDate || scheduledDate > windowEndDate) return@mapNotNull null
            if (occurrence.stage in handledRecurringStages) return@mapNotNull null
            if (view.links.any { link -> link.state == RecurringBillOccurrenceLinkState.ACTIVE }) return@mapNotNull null
            val dueAtEpochMs =
                if (scheduledDate == todayDate) {
                    maxOf(todayEndMinusOneMs, nowEpochMs)
                } else {
                    MonthlyBuckets.dayStart(scheduledDate).toEpochMilliseconds()
                }
            SuggestionRecurringItem(
                recurringId = occurrence.key.value,
                categoryId = revision.categoryId,
                expectedAmountMinor = fixed.minorUnits,
                dueAtEpochMs = dueAtEpochMs,
                active = true,
                recurringTarget =
                    RecurringBillSuggestionTarget(
                        occurrenceKey = occurrence.key,
                        scheduledDate = scheduled,
                        expectedPlanRevision = revision.revision,
                    ),
            )
        }.sortedWith(
            compareBy<SuggestionRecurringItem> { it.dueAtEpochMs ?: Long.MIN_VALUE }
                .thenBy { it.recurringId },
        )
}

/** The date-level due-soon window: today plus the next three Asia/Shanghai calendar days. */
private const val RECURRING_DUE_SOON_DATE_DAYS: Int = 3

sealed interface SuggestionCategorySpendingOutcome {
    data class Ready(
        val spending: List<SuggestionCategorySpending>,
    ) : SuggestionCategorySpendingOutcome

    data object InvalidState : SuggestionCategorySpendingOutcome
}

/**
 * Maps the current and previous natural month's unified monthly projection into category rows.
 * Only level-1 expense nodes are read (their children are already rolled into the parent totals,
 * so reading both levels would double count). The net amount is `positive + refund` with checked
 * Long arithmetic; an overflow fails closed as [SuggestionCategorySpendingOutcome.InvalidState]
 * instead of truncating or emitting a wrong figure. A category absent from a month contributes 0
 * there (the engine requires both months positive, so a first month never reports a spike); the
 * uncategorized aggregate is never turned into a synthetic category.
 */
fun suggestionCategorySpending(
    currentMonthActivity: MonthlyActivity,
    previousMonthActivity: MonthlyActivity,
    currency: CurrencyUnit,
): SuggestionCategorySpendingOutcome {
    if (currentMonthActivity.ledgerId != previousMonthActivity.ledgerId) {
        return SuggestionCategorySpendingOutcome.InvalidState
    }
    val currentByCategory =
        levelOneNetByCategory(currentMonthActivity.expenseCategories, currency)
            ?: return SuggestionCategorySpendingOutcome.InvalidState
    val previousByCategory =
        levelOneNetByCategory(previousMonthActivity.expenseCategories, currency)
            ?: return SuggestionCategorySpendingOutcome.InvalidState
    val categoryIds = (currentByCategory.keys + previousByCategory.keys).sortedBy { it.value }
    val rows =
        categoryIds.map { categoryId ->
            SuggestionCategorySpending(
                categoryId = categoryId,
                currentPeriodExpenseMinorUnits = currentByCategory[categoryId] ?: 0L,
                previousPeriodExpenseMinorUnits = previousByCategory[categoryId] ?: 0L,
            )
        }
    return SuggestionCategorySpendingOutcome.Ready(rows)
}

/**
 * Combines the recurring overview and the two activity months into the engine inputs for
 * [selectedMonth] (the month the current activity slice and the recurring date scope describe),
 * anchored at the real [today] and [nowEpochMs] read in the same lease. The two months must be
 * consecutive natural months of the overview's ledger and the current slice must be
 * [selectedMonth]; a mixed ledger, a broken month chain or an overflow is
 * [SuggestionInputsResult.InvalidState], never a partial snapshot.
 */
fun buildSuggestionInputs(
    overview: RecurringBillOverview,
    currentMonthActivity: MonthlyActivity,
    previousMonthActivity: MonthlyActivity,
    currency: CurrencyUnit,
    selectedMonth: YearMonth,
    today: RecurringBillDate,
    nowEpochMs: Long,
): SuggestionInputsResult {
    if (overview.ledgerId != currentMonthActivity.ledgerId || overview.ledgerId != previousMonthActivity.ledgerId) {
        return SuggestionInputsResult.InvalidState
    }
    if (currentMonthActivity.month != selectedMonth) {
        return SuggestionInputsResult.InvalidState
    }
    if (currentMonthActivity.month != previousMonthActivity.month.plus(1, DateTimeUnit.MONTH)) {
        return SuggestionInputsResult.InvalidState
    }
    return when (val spending = suggestionCategorySpending(currentMonthActivity, previousMonthActivity, currency)) {
        SuggestionCategorySpendingOutcome.InvalidState -> SuggestionInputsResult.InvalidState
        is SuggestionCategorySpendingOutcome.Ready ->
            SuggestionInputsResult.Ready(
                SuggestionInputs(
                    recurringItems =
                        suggestionRecurringItems(
                            overview = overview,
                            currency = currency,
                            selectedMonth = selectedMonth,
                            today = today,
                            nowEpochMs = nowEpochMs,
                        ),
                    categorySpending = spending.spending,
                ),
            )
    }
}

private fun levelOneNetByCategory(
    categories: List<MonthlyCategoryTotal>,
    currency: CurrencyUnit,
): Map<CategoryId, Long>? {
    val byCategory = LinkedHashMap<CategoryId, Long>()
    for (node in categories) {
        val total = node.totals.firstOrNull { it.currency == currency } ?: continue
        val net = checkedCurrencyNet(total) ?: return null
        byCategory[node.categoryId] = net
    }
    return byCategory
}

private fun checkedCurrencyNet(total: MonthlyCategoryCurrencyTotal): Long? {
    val positive = total.positiveMinorUnits
    val refund = total.refundMinorUnits
    if (refund > 0L && positive > Long.MAX_VALUE - refund) return null
    if (refund < 0L && positive < Long.MIN_VALUE - refund) return null
    return positive + refund
}
