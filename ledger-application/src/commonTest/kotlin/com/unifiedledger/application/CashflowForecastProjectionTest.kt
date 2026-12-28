package com.unifiedledger.application

import com.unifiedledger.domain.AccountKind
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B15-20-01 / A15 pure cashflow-forecast projection tests.
 *
 * The A15 scenario is the anchor: start 1000, fixed expense 300, selected expected income 200
 * -> conservative 700 / expected 900. After the expense actually posts the start is 700 and
 * the linked occurrence leaves the forecast, so it is not deducted a second time.
 */
class CashflowForecastProjectionTest {
    private val asOf = LocalDate(2026, 1, 1)
    private val calculatedAt = Instant.parse("2026-01-01T08:00:00Z")

    @Test
    fun classicA15StartsAtOneThousandAndEndsAtSevenHundredAndNineHundred() {
        val expense = sourceItem(key = "exp-rent", kind = ForecastItemKind.FIXED_EXPENSE, amountMinor = 30_000L)
        val income =
            sourceItem(
                key = "inc-salary",
                kind = ForecastItemKind.EXPECTED_INCOME,
                amountMinor = 20_000L,
                selectedForExpected = true,
            )
        val result =
            projectCashflowForecast(
                accounts = listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                selectedAccountIds = emptySet(),
                currencyCode = "CNY",
                items = listOf(expense, income),
                asOfDate = asOf,
                horizon = ForecastHorizon.DAYS_30,
                calculatedAt = calculatedAt,
            )
        val ready = assertIs<ForecastProjectionResult.Ready>(result)
        assertEquals(100_000L, ready.startingBalanceMinor)
        assertEquals(70_000L, ready.endConservativeMinor)
        assertEquals(90_000L, ready.endExpectedMinor)
        assertEquals(70_000L, ready.points.last().conservativeMinor)
        assertEquals(90_000L, ready.points.last().expectedMinor)

        // Now the 300 expense actually posts: the starting balance is 700 and the same
        // occurrence is LINKED_CONFIRMED. It must NOT be deducted a second time.
        val posted = expense.copy(status = ForecastItemStatus.LINKED_CONFIRMED, linkedTransactionId = "tx-1")
        val afterPosting =
            projectCashflowForecast(
                accounts = listOf(ForecastAccountBalance("checking", "CNY", 70_000L)),
                selectedAccountIds = emptySet(),
                currencyCode = "CNY",
                items = listOf(posted, income),
                asOfDate = asOf,
                horizon = ForecastHorizon.DAYS_30,
                calculatedAt = calculatedAt,
            )
        val afterReady = assertIs<ForecastProjectionResult.Ready>(afterPosting)
        assertEquals(70_000L, afterReady.startingBalanceMinor)
        assertEquals(70_000L, afterReady.endConservativeMinor)
        assertEquals(90_000L, afterReady.endExpectedMinor)
        assertEquals(
            ForecastExclusionReason.ALREADY_LINKED_CONFIRMED,
            afterReady.excludedItems.single { it.occurrenceKey == "exp-rent" }.reason,
        )
    }

    @Test
    fun inputPermutationNeverChangesTheResult() {
        val items =
            listOf(
                sourceItem("a-2", ForecastItemKind.FIXED_EXPENSE, 15_000L, day = 5),
                sourceItem("a-1", ForecastItemKind.EXPECTED_INCOME, 12_000L, day = 3, selectedForExpected = true),
                sourceItem("a-3", ForecastItemKind.EXPECTED_OTHER_EXPENSE, 4_000L, day = 3, selectedForExpected = true),
                sourceItem("a-4", ForecastItemKind.FIXED_EXPENSE, 9_000L, day = 20),
                sourceItem("a-5", ForecastItemKind.FIXED_EXPENSE, 7_000L, day = 5, status = ForecastItemStatus.CANCELLED),
            )
        val accounts = listOf(ForecastAccountBalance("b", "CNY", 20_000L), ForecastAccountBalance("a", "CNY", 80_000L))

        fun run(
            inputItems: List<ForecastSourceItem>,
            inputAccounts: List<ForecastAccountBalance>,
        ) = projectCashflowForecast(
            accounts = inputAccounts,
            selectedAccountIds = emptySet(),
            currencyCode = "CNY",
            items = inputItems,
            asOfDate = asOf,
            horizon = ForecastHorizon.DAYS_30,
            calculatedAt = calculatedAt,
        )
        val baseline = run(items, accounts)
        assertEquals(baseline, run(items.reversed(), accounts))
        assertEquals(baseline, run(listOf(items[2], items[4], items[0], items[3], items[1]), accounts.reversed()))
        assertEquals(baseline, run(items.shuffled(kotlin.random.Random(7)), accounts.shuffled(kotlin.random.Random(9))))
        assertIs<ForecastProjectionResult.Ready>(baseline)
    }

    @Test
    fun duplicateOccurrencesAreCollapsedDeterministically() {
        val item = sourceItem("dup-key", ForecastItemKind.FIXED_EXPENSE, 25_000L, day = 4)
        val once =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                emptySet(),
                "CNY",
                listOf(item),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        val twice =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                emptySet(),
                "CNY",
                listOf(item, item),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        assertEquals(once, twice)
        assertEquals(75_000L, assertIs<ForecastProjectionResult.Ready>(twice).endConservativeMinor)
    }

    @Test
    fun conflictingDuplicateOccurrenceIsInvalidInput() {
        val first = sourceItem("same", ForecastItemKind.FIXED_EXPENSE, 25_000L, day = 4)
        val second = first.copy(amountMinor = 26_000L)
        val result =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                emptySet(),
                "CNY",
                listOf(first, second),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        assertIs<ForecastProjectionResult.InvalidInput>(result)
    }

    @Test
    fun negativeBalanceTrajectoryKeepsItsSign() {
        val result =
            projectCashflowForecast(
                accounts = listOf(ForecastAccountBalance("checking", "CNY", 10_000L)),
                selectedAccountIds = emptySet(),
                currencyCode = "CNY",
                items =
                    listOf(
                        sourceItem("exp-1", ForecastItemKind.FIXED_EXPENSE, 30_000L, day = 2),
                        sourceItem("inc-1", ForecastItemKind.EXPECTED_INCOME, 5_000L, day = 3, selectedForExpected = true),
                    ),
                asOfDate = asOf,
                horizon = ForecastHorizon.DAYS_30,
                calculatedAt = calculatedAt,
            )
        val ready = assertIs<ForecastProjectionResult.Ready>(result)
        assertEquals(-20_000L, ready.points.first { it.date == asOf.plus(2, DateTimeUnit.DAY) }.conservativeMinor)
        assertEquals(-15_000L, ready.points.first { it.date == asOf.plus(3, DateTimeUnit.DAY) }.expectedMinor)
        assertEquals(-20_000L, ready.endConservativeMinor)
        assertEquals(-15_000L, ready.endExpectedMinor)
        assertTrue(ready.endConservativeMinor < 0L)
    }

    @Test
    fun multipleItemsOnTheSameDayAreAllAppliedAndListed() {
        val sameDay = asOf.plus(10, DateTimeUnit.DAY)
        val items =
            listOf(
                sourceItem("d-exp-2", ForecastItemKind.FIXED_EXPENSE, 20_000L, date = sameDay),
                sourceItem("d-exp-1", ForecastItemKind.FIXED_EXPENSE, 30_000L, date = sameDay),
                sourceItem("d-inc", ForecastItemKind.EXPECTED_INCOME, 10_000L, date = sameDay, selectedForExpected = true),
                sourceItem(
                    "d-other",
                    ForecastItemKind.EXPECTED_OTHER_EXPENSE,
                    5_000L,
                    date = sameDay,
                    selectedForExpected = true,
                ),
            )
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    items,
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        val point = ready.points.single { it.date == sameDay }
        assertEquals(50_000L, point.conservativeMinor)
        assertEquals(55_000L, point.expectedMinor)
        assertEquals(listOf("d-exp-1", "d-exp-2", "d-inc", "d-other"), point.contributingKeys)
        assertEquals(100_000L, ready.points.first { it.date == asOf }.conservativeMinor)
    }

    @Test
    fun overdueUnconfirmedItemIsSurfacedAndNeverAutoDeducted() {
        val overdue = sourceItem("overdue-1", ForecastItemKind.FIXED_EXPENSE, 30_000L, day = -7, status = ForecastItemStatus.OVERDUE_UNCONFIRMED)
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    listOf(overdue),
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertEquals(100_000L, ready.endConservativeMinor)
        assertEquals(100_000L, ready.endExpectedMinor)
        assertEquals(
            ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION,
            ready.excludedItems.single { it.occurrenceKey == "overdue-1" }.reason,
        )
        assertEquals(listOf("overdue-1"), ready.pendingReviewItems.map { it.occurrenceKey })
        assertFalse(ready.hasUpcomingItems)
    }

    @Test
    fun unselectedExpectedIncomeIsExcludedWithNotSelected() {
        val unselected =
            sourceItem("inc-unselected", ForecastItemKind.EXPECTED_INCOME, 20_000L, day = 4, selectedForExpected = false)
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    listOf(unselected),
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertEquals(100_000L, ready.endExpectedMinor)
        assertEquals(ForecastExclusionReason.NOT_SELECTED, ready.excludedItems.single().reason)
        assertFalse(ready.hasUpcomingItems)
    }

    @Test
    fun expectedLineAddsSelectedIncomeAndSubtractsSelectedOtherExpense() {
        val items =
            listOf(
                sourceItem("fixed", ForecastItemKind.FIXED_EXPENSE, 10_000L, day = 2),
                sourceItem("inc", ForecastItemKind.EXPECTED_INCOME, 20_000L, day = 2, selectedForExpected = true),
                sourceItem("other", ForecastItemKind.EXPECTED_OTHER_EXPENSE, 5_000L, day = 2, selectedForExpected = true),
                sourceItem("inc-no", ForecastItemKind.EXPECTED_INCOME, 7_000L, day = 2, selectedForExpected = false),
            )
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    items,
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertEquals(90_000L, ready.endConservativeMinor)
        assertEquals(105_000L, ready.endExpectedMinor)
        assertEquals(ForecastExclusionReason.NOT_SELECTED, ready.excludedItems.single().reason)
    }

    @Test
    fun internalTransferHasZeroNetEffectAndIsReportedAsNetZero() {
        val transfer = sourceItem("xfer", ForecastItemKind.FIXED_EXPENSE, 40_000L, day = 2, status = ForecastItemStatus.INTERNAL_TRANSFER)
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    listOf(transfer),
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertEquals(100_000L, ready.endConservativeMinor)
        assertEquals(100_000L, ready.endExpectedMinor)
        assertEquals(
            ForecastExclusionReason.INTERNAL_TRANSFER_NET_ZERO,
            ready.excludedItems.single { it.occurrenceKey == "xfer" }.reason,
        )
    }

    @Test
    fun cancelledAndSkippedItemsAreExcludedWithTheirOwnReason() {
        val items =
            listOf(
                sourceItem("c", ForecastItemKind.FIXED_EXPENSE, 10_000L, day = 2, status = ForecastItemStatus.CANCELLED),
                sourceItem("s", ForecastItemKind.FIXED_EXPENSE, 10_000L, day = 2, status = ForecastItemStatus.SKIPPED),
            )
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    items,
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertEquals(100_000L, ready.endConservativeMinor)
        assertEquals(
            listOf(ForecastExclusionReason.CANCELLED, ForecastExclusionReason.SKIPPED),
            ready.excludedItems.map { it.reason },
        )
    }

    @Test
    fun crossCurrencyAccountsAndItemsAreNeverSummedTogether() {
        val accounts =
            listOf(
                ForecastAccountBalance("cny-account", "CNY", 100_000L),
                ForecastAccountBalance("usd-account", "USD", 999_999L),
            )
        val items =
            listOf(
                sourceItem("cny-exp", ForecastItemKind.FIXED_EXPENSE, 10_000L, day = 2),
                sourceItem("usd-exp", ForecastItemKind.FIXED_EXPENSE, 10_000L, day = 2, currencyCode = "USD"),
            )
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    accounts,
                    emptySet(),
                    "CNY",
                    items,
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertEquals(100_000L, ready.startingBalanceMinor)
        assertEquals(listOf("cny-account"), ready.includedAccountIds)
        assertEquals(90_000L, ready.endConservativeMinor)
        assertEquals(ForecastExclusionReason.DIFFERENT_CURRENCY, ready.excludedItems.single().reason)
    }

    @Test
    fun archivedAccountsAreExcludedAndAccountSubsetFiltersTheStart() {
        val accounts =
            listOf(
                ForecastAccountBalance("a", "CNY", 10_000L),
                ForecastAccountBalance("b", "CNY", 20_000L),
                ForecastAccountBalance("archived", "CNY", 500_000L, archived = true),
            )
        val all =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(accounts, emptySet(), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt),
            )
        assertEquals(30_000L, all.startingBalanceMinor)
        assertEquals(listOf("a", "b"), all.includedAccountIds)
        val subset =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(accounts, setOf("b"), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt),
            )
        assertEquals(20_000L, subset.startingBalanceMinor)
        assertEquals(listOf("b"), subset.includedAccountIds)
        val selectedArchived =
            assertIs<ForecastProjectionResult.Empty>(
                projectCashflowForecast(accounts, setOf("archived"), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt),
            )
    }

    @Test
    fun emptyItemsReturnReadyWithNoUpcomingItems() {
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    emptyList(),
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        assertFalse(ready.hasUpcomingItems)
        assertTrue(ready.excludedItems.isEmpty())
        assertEquals(ForecastHorizon.DAYS_30.days + 1, ready.points.size)
        assertEquals(asOf, ready.points.first().date)
        assertEquals(asOf.plus(30, DateTimeUnit.DAY), ready.points.last().date)
        assertTrue(ready.points.all { it.conservativeMinor == 100_000L && it.expectedMinor == 100_000L })
        assertEquals(100_000L, ready.endConservativeMinor)
        assertEquals(100_000L, ready.endExpectedMinor)
    }

    @Test
    fun thirtyDayAndNinetyDayHorizonBoundariesDiffer() {
        val boundary30 = asOf.plus(30, DateTimeUnit.DAY)
        val boundary31 = asOf.plus(31, DateTimeUnit.DAY)
        val items =
            listOf(
                sourceItem("at-30", ForecastItemKind.FIXED_EXPENSE, 10_000L, date = boundary30),
                sourceItem("at-31", ForecastItemKind.FIXED_EXPENSE, 20_000L, date = boundary31),
            )
        val short =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    items,
                    asOf,
                    ForecastHorizon.DAYS_30,
                    calculatedAt,
                ),
            )
        val long =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(
                    listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                    emptySet(),
                    "CNY",
                    items,
                    asOf,
                    ForecastHorizon.DAYS_90,
                    calculatedAt,
                ),
            )
        assertEquals(30, short.horizonDays)
        assertEquals(90, long.horizonDays)
        assertEquals(boundary30, short.points.last().date)
        assertEquals(asOf.plus(90, DateTimeUnit.DAY), long.points.last().date)
        assertEquals(90_000L, short.endConservativeMinor)
        assertEquals(70_000L, long.endConservativeMinor)
        assertEquals(
            listOf(ForecastExclusionReason.OUTSIDE_HORIZON),
            short.excludedItems.map { it.reason },
        )
        assertTrue(long.excludedItems.isEmpty())
    }

    @Test
    fun longMaxValueOverflowReturnsOverflowInsteadOfWrapping() {
        val starts = listOf(ForecastAccountBalance("a", "CNY", Long.MAX_VALUE), ForecastAccountBalance("b", "CNY", 1L))
        val sum = projectCashflowForecast(starts, emptySet(), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt)
        assertIs<ForecastProjectionResult.Overflow>(sum)

        val income = sourceItem("inc", ForecastItemKind.EXPECTED_INCOME, 1L, day = 2, selectedForExpected = true)
        val add =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("a", "CNY", Long.MAX_VALUE)),
                emptySet(),
                "CNY",
                listOf(income),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        assertIs<ForecastProjectionResult.Overflow>(add)
    }

    @Test
    fun longMinValueOverflowReturnsOverflowInsteadOfWrapping() {
        val expense = sourceItem("exp", ForecastItemKind.FIXED_EXPENSE, 1L, day = 2)
        val subtract =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("a", "CNY", Long.MIN_VALUE)),
                emptySet(),
                "CNY",
                listOf(expense),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        assertIs<ForecastProjectionResult.Overflow>(subtract)

        val starts = listOf(ForecastAccountBalance("a", "CNY", Long.MIN_VALUE), ForecastAccountBalance("b", "CNY", -1L))
        val sum = projectCashflowForecast(starts, emptySet(), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt)
        assertIs<ForecastProjectionResult.Overflow>(sum)
    }

    @Test
    fun blankCurrencyIsInvalidInput() {
        val result =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("a", "CNY", 1L)),
                emptySet(),
                "   ",
                emptyList(),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        assertIs<ForecastProjectionResult.InvalidInput>(result)
    }

    @Test
    fun noEligibleAccountIsEmpty() {
        val result = projectCashflowForecast(emptyList(), emptySet(), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt)
        assertIs<ForecastProjectionResult.Empty>(result)
    }

    @Test
    fun liabilityAndNonAssetAccountsAreExcludedFromTheStartingBalance() {
        val accounts =
            listOf(
                ForecastAccountBalance("asset", "CNY", 100_000L),
                ForecastAccountBalance("card", "CNY", 50_000L, kind = AccountKind.LIABILITY),
                ForecastAccountBalance("equity", "CNY", 30_000L, kind = AccountKind.EQUITY),
            )
        val ready =
            assertIs<ForecastProjectionResult.Ready>(
                projectCashflowForecast(accounts, emptySet(), "CNY", emptyList(), asOf, ForecastHorizon.DAYS_30, calculatedAt),
            )
        assertEquals(100_000L, ready.startingBalanceMinor)
        assertEquals(listOf("asset"), ready.includedAccountIds)
        val liabilityOnly =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("card", "CNY", 50_000L, kind = AccountKind.LIABILITY)),
                emptySet(),
                "CNY",
                emptyList(),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        assertIs<ForecastProjectionResult.Empty>(liabilityOnly)
    }

    @Test
    fun invalidAmountMessageIsIndependentOfInputOrder() {
        val forward =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                emptySet(),
                "CNY",
                listOf(
                    sourceItem("z-invalid", ForecastItemKind.FIXED_EXPENSE, 0L, day = 2),
                    sourceItem("a-invalid", ForecastItemKind.FIXED_EXPENSE, -1L, day = 2),
                ),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        val reversed =
            projectCashflowForecast(
                listOf(ForecastAccountBalance("checking", "CNY", 100_000L)),
                emptySet(),
                "CNY",
                listOf(
                    sourceItem("a-invalid", ForecastItemKind.FIXED_EXPENSE, -1L, day = 2),
                    sourceItem("z-invalid", ForecastItemKind.FIXED_EXPENSE, 0L, day = 2),
                ),
                asOf,
                ForecastHorizon.DAYS_30,
                calculatedAt,
            )
        val forwardInvalid = assertIs<ForecastProjectionResult.InvalidInput>(forward)
        val reversedInvalid = assertIs<ForecastProjectionResult.InvalidInput>(reversed)
        assertEquals(forwardInvalid.message, reversedInvalid.message)
        assertTrue(forwardInvalid.message.contains("a-invalid"))
    }

    private fun sourceItem(
        key: String,
        kind: ForecastItemKind,
        amountMinor: Long,
        day: Int = 0,
        date: LocalDate = asOf.plus(day, DateTimeUnit.DAY),
        currencyCode: String = "CNY",
        status: ForecastItemStatus = ForecastItemStatus.OPEN,
        selectedForExpected: Boolean = false,
    ): ForecastSourceItem =
        ForecastSourceItem(
            occurrenceKey = key,
            planId = "plan-$key",
            date = date,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            kind = kind,
            status = status,
            selectedForExpected = selectedForExpected,
            label = "item $key",
            linkedTransactionId = null,
        )
}
