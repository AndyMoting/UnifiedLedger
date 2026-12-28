package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Pure mapping from the real ledger read models (recurring bill overview, verified monthly
 * activity) to the exact integer observations of the offline suggestion engine. Every case uses
 * the production data models, never prototype rows.
 */
class SuggestionInputsTest {
    private val ledger = LedgerId("ledger-suggestions")
    private val otherLedger = LedgerId("ledger-other")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val categoryFood = CategoryId("cat-food")
    private val categoryTransport = CategoryId("cat-transport")
    private val categoryBreakfast = CategoryId("cat-breakfast")
    private val account = AccountId("account-payment")
    private val createdAt = Instant.parse("2026-03-01T00:00:00Z")
    private val today = RecurringBillDate(2026, 3, 15)
    private val selectedMonth = YearMonth(2026, 3)
    private val nearMidnightNowMs = Instant.parse("2026-03-15T15:59:59.500Z").toEpochMilliseconds()

    private fun shanghaiDayEndMinusOne(date: LocalDate): Long = MonthlyBuckets.dayEndExclusive(date).toEpochMilliseconds() - 1L

    private fun revision(
        planId: RecurringBillPlanId = RecurringBillPlanId("plan-fixed"),
        amountKind: RecurringBillAmountKind = RecurringBillAmountKind.FIXED,
        fixedMinorUnits: Long? = 4_200L,
        currency: CurrencyUnit = cny,
        paused: Boolean = false,
        categoryId: CategoryId = categoryFood,
        note: String = "",
    ): RecurringBillPlanRevisionRecord =
        RecurringBillPlanRevisionRecord(
            ledgerId = ledger,
            planId = planId,
            revision = 1,
            cadence = RecurringBillCadence.MONTHLY,
            anchorDate = RecurringBillDate(2026, 3, 15),
            amountKind = amountKind,
            fixedAmount = fixedMinorUnits?.let { Money.ofMinor(it, currency) },
            currency = currency,
            handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
            autoPostAuthorized = false,
            paused = paused,
            effectiveFrom = RecurringBillDate(2026, 3, 1),
            effectiveUntil = null,
            paymentAccountId = account,
            categoryId = categoryId,
            note = note,
            createdAt = createdAt,
        )

    private fun planRecord(revision: RecurringBillPlanRevisionRecord): RecurringBillPlanRecord =
        RecurringBillPlanRecord(
            ledgerId = ledger,
            planId = revision.planId,
            name = "SYN-PLAN",
            currentRevision = revision.revision,
            current = revision,
            createdAt = createdAt,
            updatedAt = createdAt,
        )

    private fun occurrence(
        revision: RecurringBillPlanRevisionRecord,
        date: RecurringBillDate,
        stage: RecurringBillOccurrenceStage = RecurringBillOccurrenceStage.DUE_REMINDER,
    ): RecurringBillOccurrenceRecord =
        RecurringBillOccurrenceRecord(
            ledgerId = revision.ledgerId,
            planId = revision.planId,
            key = RecurringBillOccurrenceKey(revision.ledgerId, revision.planId, date),
            scheduledDate = date,
            planRevision = revision.revision,
            stage = stage,
            autoPostEligible = false,
            isOverdueNoBackfill = stage == RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW,
            createdAt = createdAt,
            updatedAt = createdAt,
        )

    private fun link(
        occurrence: RecurringBillOccurrenceRecord,
        state: RecurringBillOccurrenceLinkState,
        linkId: String = "link-1",
    ): RecurringBillOccurrenceLinkRecord =
        RecurringBillOccurrenceLinkRecord(
            ledgerId = occurrence.ledgerId,
            linkId = linkId,
            planId = occurrence.planId,
            occurrenceKey = occurrence.key.value,
            transactionId = TransactionId("tx-link"),
            state = state,
            source = RecurringBillOccurrenceLinkSource.MANUAL_CONFIRM,
            matchCandidateId = null,
            linkedAt = createdAt,
            revokedAt = if (state == RecurringBillOccurrenceLinkState.REVOKED) createdAt else null,
        )

    private fun view(
        occurrence: RecurringBillOccurrenceRecord,
        revision: RecurringBillPlanRevisionRecord,
        links: List<RecurringBillOccurrenceLinkRecord> = emptyList(),
        planName: String = "SYN-PLAN",
    ): RecurringBillOccurrenceView =
        RecurringBillOccurrenceView(
            occurrence = occurrence,
            planName = planName,
            revision = revision,
            candidates = emptyList(),
            links = links,
            openDraft = null,
            autoPostAttempt = null,
        )

    private fun overview(vararg views: RecurringBillOccurrenceView): RecurringBillOverview =
        RecurringBillOverview(
            ledgerId = ledger,
            plans = views.map { view -> planRecord(view.revision) }.distinct(),
            occurrences = views.toList(),
        )

    private fun currencyTotal(
        currency: CurrencyUnit,
        positive: Long,
        refund: Long = 0L,
    ): MonthlyCategoryCurrencyTotal =
        MonthlyCategoryCurrencyTotal(
            currency = currency,
            positiveMinorUnits = positive,
            refundMinorUnits = refund,
        )

    private fun categoryNode(
        categoryId: CategoryId,
        totals: List<MonthlyCategoryCurrencyTotal>,
        children: List<MonthlyCategoryTotal> = emptyList(),
    ): MonthlyCategoryTotal =
        MonthlyCategoryTotal(
            categoryId = categoryId,
            categoryName = categoryId.value,
            totals = totals,
            children = children,
        )

    private fun activity(
        month: YearMonth,
        expenseCategories: List<MonthlyCategoryTotal> = emptyList(),
        ledgerId: LedgerId = ledger,
    ): MonthlyActivity =
        MonthlyActivity(
            ledgerId = ledgerId,
            month = month,
            currencies = emptyList(),
            expenseCategories = expenseCategories,
            incomeCategories = emptyList(),
        )

    @Test
    fun recurringMappingScopesToTheSelectedMonthAndDateWindowAndExcludesHandledStages() {
        val tomorrow = RecurringBillDate(2026, 3, 16)
        val dayPlus2 = RecurringBillDate(2026, 3, 17)
        val dayPlus3 = RecurringBillDate(2026, 3, 18)
        val dayPlus4 = RecurringBillDate(2026, 3, 19)
        val overdue = RecurringBillDate(2026, 3, 14)
        val fixed = revision()
        val tomorrowRevision = revision(planId = RecurringBillPlanId("plan-tomorrow"))
        val dayPlus2Revision = revision(planId = RecurringBillPlanId("plan-day2"))
        val dayPlus3Revision = revision(planId = RecurringBillPlanId("plan-day3"))
        val dayPlus4Revision = revision(planId = RecurringBillPlanId("plan-day4"))
        val paused = revision(planId = RecurringBillPlanId("plan-paused"), paused = true)
        val estimated =
            revision(
                planId = RecurringBillPlanId("plan-estimated"),
                amountKind = RecurringBillAmountKind.ESTIMATED,
                fixedMinorUnits = null,
            )
        val foreign =
            revision(
                planId = RecurringBillPlanId("plan-usd"),
                fixedMinorUnits = 9_900L,
                currency = usd,
            )
        val zero = revision(planId = RecurringBillPlanId("plan-zero"), fixedMinorUnits = 0L)
        val negative = revision(planId = RecurringBillPlanId("plan-negative"), fixedMinorUnits = -5L)
        val linkedRevision = revision(planId = RecurringBillPlanId("plan-linked"))
        val linkedOccurrence = occurrence(linkedRevision, today, RecurringBillOccurrenceStage.LINKED_CONFIRMED)
        val skippedRevision = revision(planId = RecurringBillPlanId("plan-skipped"))
        val skippedOccurrence = occurrence(skippedRevision, tomorrow, RecurringBillOccurrenceStage.SKIPPED)
        val frozenRevision = revision(planId = RecurringBillPlanId("plan-frozen"))
        val frozenOccurrence = occurrence(frozenRevision, tomorrow, RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN)
        val activeLinkRevision = revision(planId = RecurringBillPlanId("plan-active-link"))
        val activeLinkOccurrence = occurrence(activeLinkRevision, today)
        val revokedLinkRevision = revision(planId = RecurringBillPlanId("plan-revoked-link"))
        val revokedLinkOccurrence = occurrence(revokedLinkRevision, today)
        val draftRevision = revision(planId = RecurringBillPlanId("plan-draft"))
        val draftOccurrence = occurrence(draftRevision, today, RecurringBillOccurrenceStage.DRAFT_READY)
        val overdueRevision = revision(planId = RecurringBillPlanId("plan-overdue"))
        val overdueOccurrence = occurrence(overdueRevision, overdue, RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW)
        val mapping =
            overview(
                view(occurrence(fixed, today), fixed, planName = "SYN-UNTRUSTED-NAME"),
                view(occurrence(tomorrowRevision, tomorrow, RecurringBillOccurrenceStage.UPCOMING), tomorrowRevision),
                view(occurrence(dayPlus2Revision, dayPlus2), dayPlus2Revision),
                view(occurrence(dayPlus3Revision, dayPlus3, RecurringBillOccurrenceStage.UPCOMING), dayPlus3Revision),
                view(occurrence(dayPlus4Revision, dayPlus4, RecurringBillOccurrenceStage.UPCOMING), dayPlus4Revision),
                view(occurrence(paused, today), paused),
                view(occurrence(estimated, today), estimated),
                view(occurrence(foreign, today), foreign),
                view(occurrence(zero, today), zero),
                view(occurrence(negative, today), negative),
                view(linkedOccurrence, linkedRevision, links = listOf(link(linkedOccurrence, RecurringBillOccurrenceLinkState.ACTIVE))),
                view(skippedOccurrence, skippedRevision),
                view(frozenOccurrence, frozenRevision),
                view(activeLinkOccurrence, activeLinkRevision, links = listOf(link(activeLinkOccurrence, RecurringBillOccurrenceLinkState.ACTIVE))),
                view(revokedLinkOccurrence, revokedLinkRevision, links = listOf(link(revokedLinkOccurrence, RecurringBillOccurrenceLinkState.REVOKED))),
                view(draftOccurrence, draftRevision),
                view(overdueOccurrence, overdueRevision),
            )

        val items = suggestionRecurringItems(mapping, cny, selectedMonth, today, nearMidnightNowMs)
        val byId = items.associateBy { item -> item.recurringId }

        fun keyOf(
            rev: RecurringBillPlanRevisionRecord,
            date: RecurringBillDate,
        ): String = RecurringBillOccurrenceKey(ledger, rev.planId, date).value

        assertEquals(
            setOf(
                keyOf(fixed, today),
                keyOf(tomorrowRevision, tomorrow),
                keyOf(dayPlus2Revision, dayPlus2),
                keyOf(dayPlus3Revision, dayPlus3),
                keyOf(revokedLinkRevision, today),
            ),
            byId.keys,
        )
        assertTrue(items.all { item -> item.active }, "every mapped due item is actionable")
        val fixedItem = byId.getValue(keyOf(fixed, today))
        assertEquals(categoryFood, fixedItem.categoryId)
        assertEquals(4_200L, fixedItem.expectedAmountMinor)
        assertEquals("", fixedItem.displayName, "untrusted display text never reaches the item")
        assertEquals(shanghaiDayEndMinusOne(LocalDate(2026, 3, 15)), fixedItem.dueAtEpochMs, "today's due instant is the Shanghai end of day")
        assertEquals(
            MonthlyBuckets.dayStart(LocalDate(2026, 3, 16)).toEpochMilliseconds(),
            byId.getValue(keyOf(tomorrowRevision, tomorrow)).dueAtEpochMs,
        )
        assertEquals(
            MonthlyBuckets.dayStart(LocalDate(2026, 3, 17)).toEpochMilliseconds(),
            byId.getValue(keyOf(dayPlus2Revision, dayPlus2)).dueAtEpochMs,
        )
        assertEquals(
            MonthlyBuckets.dayStart(LocalDate(2026, 3, 18)).toEpochMilliseconds(),
            byId.getValue(keyOf(dayPlus3Revision, dayPlus3)).dueAtEpochMs,
        )
        val windowEnd = nearMidnightNowMs + RECURRING_DUE_SOON_WINDOW_MS
        assertTrue(
            items.all { item -> item.dueAtEpochMs!! in nearMidnightNowMs..windowEnd },
            "every mapped future day is inside the engine [now, now + 3d] window",
        )
        assertTrue(keyOf(draftRevision, today) !in byId, "DRAFT_READY is terminal and never prompts as due soon")
        assertTrue(keyOf(dayPlus4Revision, dayPlus4) !in byId, "today + 4 is outside the date window")
        assertTrue(keyOf(overdueRevision, overdue) !in byId, "an overdue occurrence is outside the date window")
        assertTrue(keyOf(activeLinkRevision, today) !in byId, "an ACTIVE link closes the due item")
        assertTrue(keyOf(linkedRevision, today) !in byId)
        assertTrue(keyOf(skippedRevision, tomorrow) !in byId)
        assertTrue(keyOf(frozenRevision, tomorrow) !in byId)
        assertTrue(keyOf(paused, today) !in byId)
        assertTrue(keyOf(estimated, today) !in byId)
        assertTrue(keyOf(foreign, today) !in byId)
        assertTrue(keyOf(zero, today) !in byId)
        assertTrue(keyOf(negative, today) !in byId)

        val adjacentMonthItems = suggestionRecurringItems(mapping, cny, YearMonth(2026, 4), today, nearMidnightNowMs)
        assertTrue(
            adjacentMonthItems.isEmpty(),
            "the same occurrence keys never appear in the adjacent month's view",
        )
    }

    @Test
    fun recurringDueWindowKeepsDateSemanticsNearMidnightAndAcrossTheMonthBoundary() {
        val nearMidnightCases =
            listOf(
                RecurringBillDate(2026, 3, 15) to Instant.parse("2026-03-15T15:59:59.500Z"),
                RecurringBillDate(2026, 3, 16) to Instant.parse("2026-03-15T16:00:00Z"),
            )
        for ((caseToday, caseNow) in nearMidnightCases) {
            val nowMs = caseNow.toEpochMilliseconds()
            val rev = revision(planId = RecurringBillPlanId("plan-window"))
            val startDate = LocalDate(caseToday.year, caseToday.month, caseToday.day)
            val dates = (0..4).map { offset -> startDate.plus(offset, DateTimeUnit.DAY).toRecurringBillDate() }
            val views = dates.map { date -> view(occurrence(rev, date), rev) }
            val mapping = overview(*views.toTypedArray())
            val month = YearMonth(caseToday.year, caseToday.month)
            val items = suggestionRecurringItems(mapping, cny, month, caseToday, nowMs)
            val byId = items.associateBy { item -> item.recurringId }

            fun keyOf(date: RecurringBillDate): String = RecurringBillOccurrenceKey(ledger, rev.planId, date).value

            assertEquals(4, items.size, "today..today+3 map and today+4 is outside the date window")
            assertEquals(shanghaiDayEndMinusOne(startDate), byId.getValue(keyOf(dates[0])).dueAtEpochMs, "today uses the Shanghai end of day")
            for (index in 1..3) {
                assertEquals(
                    MonthlyBuckets.dayStart(dates[index].toLocalDate()).toEpochMilliseconds(),
                    byId.getValue(keyOf(dates[index])).dueAtEpochMs,
                    "today + $index uses the Shanghai day start",
                )
            }
            val windowEnd =
                if (nowMs > Long.MAX_VALUE - RECURRING_DUE_SOON_WINDOW_MS) {
                    Long.MAX_VALUE
                } else {
                    nowMs + RECURRING_DUE_SOON_WINDOW_MS
                }
            assertTrue(
                items.all { item -> item.dueAtEpochMs!! in nowMs..windowEnd },
                "all mapped items are inside the inclusive engine window at $caseNow",
            )
            assertTrue(keyOf(dates[4]) !in byId, "today + 4 is never mapped even at midnight")
        }

        val monthEndToday = RecurringBillDate(2026, 3, 31)
        val monthEndNow = Instant.parse("2026-03-31T15:59:59.500Z").toEpochMilliseconds()
        val rev = revision(planId = RecurringBillPlanId("plan-month-edge"))
        val marchOccurrence = occurrence(rev, RecurringBillDate(2026, 3, 31))
        val aprilOccurrence = occurrence(rev, RecurringBillDate(2026, 4, 1))
        val mapping = overview(view(marchOccurrence, rev), view(aprilOccurrence, rev))

        fun keyOf(date: RecurringBillDate): String = RecurringBillOccurrenceKey(ledger, rev.planId, date).value
        val marchItems = suggestionRecurringItems(mapping, cny, YearMonth(2026, 3), monthEndToday, monthEndNow)
        val aprilItems = suggestionRecurringItems(mapping, cny, YearMonth(2026, 4), monthEndToday, monthEndNow)
        assertEquals(setOf(keyOf(RecurringBillDate(2026, 3, 31))), marchItems.map { item -> item.recurringId }.toSet())
        assertEquals(setOf(keyOf(RecurringBillDate(2026, 4, 1))), aprilItems.map { item -> item.recurringId }.toSet())
        assertEquals(shanghaiDayEndMinusOne(LocalDate(2026, 3, 31)), marchItems.single().dueAtEpochMs)
        assertEquals(
            MonthlyBuckets.dayStart(LocalDate(2026, 4, 1)).toEpochMilliseconds(),
            aprilItems.single().dueAtEpochMs,
        )
        assertTrue(
            monthEndNow + RECURRING_DUE_SOON_WINDOW_MS >= aprilItems.single().dueAtEpochMs!!,
            "next month's first day is inside the engine window when today is the last day",
        )
    }

    @Test
    fun categorySpendingReadsOnlyLevelOneNodesSumsRefundsAndTreatsAMissingMonthAsZero() {
        val current =
            activity(
                month = YearMonth(2026, 3),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals = listOf(currencyTotal(cny, positive = 15_000L, refund = -2_500L)),
                            children =
                                listOf(
                                    categoryNode(
                                        categoryId = categoryBreakfast,
                                        totals = listOf(currencyTotal(cny, positive = 15_000L, refund = -2_500L)),
                                    ),
                                ),
                        ),
                        categoryNode(
                            categoryId = categoryTransport,
                            totals = listOf(currencyTotal(cny, positive = 3_000L)),
                        ),
                        categoryNode(
                            categoryId = CategoryId("cat-usd-only"),
                            totals = listOf(currencyTotal(usd, positive = 9_999L)),
                        ),
                    ),
            )
        val previous =
            activity(
                month = YearMonth(2026, 2),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals = listOf(currencyTotal(cny, positive = 8_000L)),
                        ),
                        categoryNode(
                            categoryId = CategoryId("cat-previous-only"),
                            totals = listOf(currencyTotal(cny, positive = 500L)),
                        ),
                    ),
            )

        val outcome = suggestionCategorySpending(current, previous, cny)
        val rows = assertIs<SuggestionCategorySpendingOutcome.Ready>(outcome).spending
        assertEquals(
            mapOf(
                categoryFood to (12_500L to 8_000L),
                CategoryId("cat-previous-only") to (0L to 500L),
                categoryTransport to (3_000L to 0L),
            ),
            rows.associate { row ->
                row.categoryId to
                    (row.currentPeriodExpenseMinorUnits!! to row.previousPeriodExpenseMinorUnits!!)
            },
        )
        assertTrue(rows.none { row -> row.categoryId == categoryBreakfast }, "children are already rolled into the parent")
        assertTrue(rows.none { row -> row.categoryId == CategoryId("cat-usd-only") }, "another currency never appears")
        val empty = suggestionCategorySpending(activity(YearMonth(2026, 3)), activity(YearMonth(2026, 2)), cny)
        assertTrue(assertIs<SuggestionCategorySpendingOutcome.Ready>(empty).spending.isEmpty(), "no categories yields no rows")
    }

    @Test
    fun categorySpendingOverflowFailsClosedInsteadOfTruncating() {
        val overflow =
            activity(
                month = YearMonth(2026, 3),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals =
                                listOf(
                                    currencyTotal(cny, positive = Long.MAX_VALUE, refund = Long.MAX_VALUE),
                                ),
                        ),
                    ),
            )
        val previous =
            activity(
                month = YearMonth(2026, 2),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals = listOf(currencyTotal(cny, positive = 1L)),
                        ),
                    ),
            )
        assertIs<SuggestionCategorySpendingOutcome.InvalidState>(suggestionCategorySpending(overflow, previous, cny))
        val underflow =
            activity(
                month = YearMonth(2026, 3),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals =
                                listOf(
                                    currencyTotal(cny, positive = Long.MIN_VALUE, refund = -1L),
                                ),
                        ),
                    ),
            )
        assertIs<SuggestionCategorySpendingOutcome.InvalidState>(suggestionCategorySpending(underflow, previous, cny))
        val built =
            buildSuggestionInputs(
                overview = overview(),
                currentMonthActivity = overflow,
                previousMonthActivity = previous,
                currency = cny,
                selectedMonth = selectedMonth,
                today = today,
                nowEpochMs = nearMidnightNowMs,
            )
        assertIs<SuggestionInputsResult.InvalidState>(built)
    }

    @Test
    fun buildSuggestionInputsCombinesBothSourcesAndRejectsMixedLedgersBrokenMonthChainsAndWrongSelectedMonth() {
        val fixed = revision()
        val mapping = overview(view(occurrence(fixed, today), fixed))
        val current =
            activity(
                month = YearMonth(2026, 3),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals = listOf(currencyTotal(cny, positive = 15_000L)),
                        ),
                    ),
            )
        val previous =
            activity(
                month = YearMonth(2026, 2),
                expenseCategories =
                    listOf(
                        categoryNode(
                            categoryId = categoryFood,
                            totals = listOf(currencyTotal(cny, positive = 10_000L)),
                        ),
                    ),
            )
        val ready =
            assertIs<SuggestionInputsResult.Ready>(
                buildSuggestionInputs(
                    overview = mapping,
                    currentMonthActivity = current,
                    previousMonthActivity = previous,
                    currency = cny,
                    selectedMonth = selectedMonth,
                    today = today,
                    nowEpochMs = nearMidnightNowMs,
                ),
            )
        assertEquals(1, ready.inputs.recurringItems.size)
        assertEquals(
            shanghaiDayEndMinusOne(LocalDate(2026, 3, 15)),
            ready.inputs.recurringItems
                .single()
                .dueAtEpochMs,
        )
        assertEquals(
            listOf(SuggestionCategorySpending(categoryFood, currentPeriodExpenseMinorUnits = 15_000L, previousPeriodExpenseMinorUnits = 10_000L)),
            ready.inputs.categorySpending,
        )
        assertTrue(
            isLargeCategorySpike(
                ready.inputs.categorySpending
                    .single()
                    .currentPeriodExpenseMinorUnits!!,
                ready.inputs.categorySpending
                    .single()
                    .previousPeriodExpenseMinorUnits!!,
            ),
        )

        fun build(
            overview: RecurringBillOverview = mapping,
            currentActivity: MonthlyActivity = current,
            previousActivity: MonthlyActivity = previous,
            selected: YearMonth = selectedMonth,
        ): SuggestionInputsResult =
            buildSuggestionInputs(
                overview = overview,
                currentMonthActivity = currentActivity,
                previousMonthActivity = previousActivity,
                currency = cny,
                selectedMonth = selected,
                today = today,
                nowEpochMs = nearMidnightNowMs,
            )
        assertIs<SuggestionInputsResult.InvalidState>(build(currentActivity = activity(YearMonth(2026, 3), ledgerId = otherLedger)))
        assertIs<SuggestionInputsResult.InvalidState>(build(previousActivity = activity(YearMonth(2026, 1), ledgerId = ledger)))
        assertIs<SuggestionInputsResult.InvalidState>(build(selected = YearMonth(2026, 4)))
    }
}
