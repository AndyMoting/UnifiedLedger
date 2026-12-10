package com.unifiedledger.ui

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.OrdinaryFlowClassification
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.components.hig.higDayHeaderText
import com.unifiedledger.ui.components.hig.higWeekdayLabel
import com.unifiedledger.ui.hig.screens.HigDayNetExpense
import com.unifiedledger.ui.hig.screens.higDayNetExpenseText
import com.unifiedledger.ui.hig.screens.higDayNetExpenses
import com.unifiedledger.ui.hig.screens.higDisplayedSpend
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G8's daily-total vectors (spec §12.5; D-S3-2-3): the day's net expense folds ONLY `EXPENSE`-account
 * legs with the ledger's own sign — the convention `MonthlyBuckets.aggregate` and `P806Folds.calendar`
 * already own (`positive` = the non-negative part, `refund` = the negative part,
 * `net = checkedAdd(positive, refund)`), so summing those legs' raw minor units reproduces the frozen
 * value. Every vector here is pure: no composition, no device, no clock.
 */
class HigDayNetExpenseTest {
    // ---- the fold -------------------------------------------------------------------------

    @Test
    fun aSpendingDayStatesTheExpenseLegOnly() {
        val catalog = catalog(expenseAccount("acct-food"), assetAccount("acct-cash"))
        val row = rowOf(TransactionKind.EXPENSE, Posting(PostingId("p-food"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)), Posting(PostingId("p-cash"), AccountId("acct-cash"), Money.ofMinor(-10_000L, cny)))
        assertEquals(listOf(HigDayNetExpense("CNY", 2, 10_000L)), higDayNetExpenses(listOf(row), catalog))
        // §12.5 「支出为负」: the spend-positive fold is DISPLAYED negated, with the units once.
        assertEquals("-100.00 CNY", higDayNetExpenseText(listOf(row), catalog))
    }

    @Test
    fun aRefundDayNetsBelowTheSpendingDay() {
        val catalog = catalog(expenseAccount("acct-food"), assetAccount("acct-cash"))
        val spend = rowOf(TransactionKind.EXPENSE, Posting(PostingId("p-spend"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)))
        val refund = rowOf(TransactionKind.REFUND_RECEIPT, Posting(PostingId("p-refund"), AccountId("acct-food"), Money.ofMinor(-3_000L, cny)))
        val spendNet = higDayNetExpenses(listOf(spend), catalog).single().netExpenseMinorUnits
        val refundOnly = higDayNetExpenses(listOf(refund), catalog).single().netExpenseMinorUnits
        val mixed = higDayNetExpenses(listOf(spend, refund), catalog).single().netExpenseMinorUnits
        assertEquals(10_000L, spendNet)
        assertEquals(-3_000L, refundOnly)
        assertEquals(7_000L, mixed)
        assertTrue(mixed < spendNet, "a refund day nets below the same day without the refund")
        // A refund-only day shows its own (now positive) amount rather than a double negative.
        assertEquals("30.00 CNY", higDayNetExpenseText(listOf(refund), catalog))
    }

    @Test
    fun incomeAndRealAssetLegsNeverEnterTheDayTotal() {
        val catalog = catalog(incomeAccount("acct-salary"), assetAccount("acct-cash"), assetAccount("acct-savings"))
        val income = rowOf(TransactionKind.INCOME, Posting(PostingId("p-salary"), AccountId("acct-salary"), Money.ofMinor(-50_000L, cny)))
        val transfer =
            rowOf(
                TransactionKind.ACCOUNT_TRANSFER,
                Posting(PostingId("p-out"), AccountId("acct-cash"), Money.ofMinor(-20_000L, cny)),
                Posting(PostingId("p-in"), AccountId("acct-savings"), Money.ofMinor(20_000L, cny)),
            )
        assertTrue(higDayNetExpenses(listOf(income), catalog).isEmpty())
        assertTrue(higDayNetExpenses(listOf(transfer), catalog).isEmpty())
        assertNull(higDayNetExpenseText(listOf(income, transfer), catalog))
    }

    @Test
    fun aMissingCatalogStatesNothing() {
        val row = rowOf(TransactionKind.EXPENSE, Posting(PostingId("p-food"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)))
        assertTrue(higDayNetExpenses(listOf(row), null).isEmpty())
        assertNull(higDayNetExpenseText(listOf(row), null))
    }

    @Test
    fun anAccountOutsideTheCatalogFailsClosedForTheWholeDay() {
        val catalog = catalog(expenseAccount("acct-food"))
        val known = Posting(PostingId("p-food"), AccountId("acct-food"), Money.ofMinor(10_000L, cny))
        val unknown = Posting(PostingId("p-ghost"), AccountId("acct-ghost"), Money.ofMinor(5_000L, cny))
        // The kind of the ghost leg is unknowable, so an incomplete sum is not stated at all.
        assertTrue(higDayNetExpenses(listOf(rowOf(TransactionKind.EXPENSE, known, unknown)), catalog).isEmpty())
        assertEquals(10_000L, higDayNetExpenses(listOf(rowOf(TransactionKind.EXPENSE, known)), catalog).single().netExpenseMinorUnits)
    }

    @Test
    fun aNonOrdinaryRowNeverReachesTheDayTotal() {
        // r1 P1-3: the calendar's SQL only binds the ordinary flow kinds, and MonthlyBuckets.aggregate skips
        // a non-ordinary row before touching its legs. A stored-value spend / prepaid recognition may carry
        // an EXPENSE leg, but it must not change the day header's number.
        val catalog = catalog(expenseAccount("acct-food"))
        val ordinary = rowOf(TransactionKind.EXPENSE, Posting(PostingId("p-ordinary"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)))
        val storedValue =
            rowOf(
                TransactionKind.STORED_VALUE_SPEND,
                Posting(PostingId("p-stored"), AccountId("acct-food"), Money.ofMinor(4_000L, cny)),
            )
        val prepaid =
            rowOf(
                TransactionKind.PREPAID_RECOGNITION,
                Posting(PostingId("p-prepaid"), AccountId("acct-food"), Money.ofMinor(6_000L, cny)),
            )
        assertEquals(listOf(HigDayNetExpense("CNY", 2, 10_000L)), higDayNetExpenses(listOf(ordinary, storedValue, prepaid), catalog))
        // A day of only non-ordinary rows states no amount at all, exactly like a transfer-only day.
        assertTrue(higDayNetExpenses(listOf(storedValue, prepaid), catalog).isEmpty())
        assertNull(higDayNetExpenseText(listOf(storedValue, prepaid), catalog))
        // The ordinary-flow set is the application's own list, not a copy restated here.
        assertEquals(
            setOf(
                TransactionKind.EXPENSE,
                TransactionKind.INCOME,
                TransactionKind.ACCOUNT_TRANSFER,
                TransactionKind.LEND,
                TransactionKind.COLLECT,
                TransactionKind.REFUND_RECEIPT,
            ),
            OrdinaryFlowClassification.ORDINARY_KINDS,
        )
        assertTrue(OrdinaryFlowClassification.isOrdinary(TransactionKind.EXPENSE))
        assertTrue(!OrdinaryFlowClassification.isOrdinary(TransactionKind.STORED_VALUE_SPEND))
    }

    // ---- currencies -----------------------------------------------------------------------

    @Test
    fun severalCurrenciesStaySeparateAndJoinWithTheFrozenSeparator() {
        val usd = CurrencyUnit("USD", 2)
        val catalog = catalog(expenseAccount("acct-food", cny), expenseAccount("acct-food-usd", usd))
        val row =
            rowOf(
                TransactionKind.EXPENSE,
                Posting(PostingId("p-cny"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)),
                Posting(PostingId("p-usd"), AccountId("acct-food-usd"), Money.ofMinor(2_500L, usd)),
            )
        assertEquals(
            listOf(HigDayNetExpense("CNY", 2, 10_000L), HigDayNetExpense("USD", 2, 2_500L)),
            higDayNetExpenses(listOf(row), catalog),
        )
        assertEquals("-100.00 CNY · -25.00 USD", higDayNetExpenseText(listOf(row), catalog))
    }

    @Test
    fun aTargetCurrencyKeepsOnlyItsOwnLegsAndStatesNothingWithoutThem() {
        val usd = CurrencyUnit("USD", 2)
        val catalog = catalog(expenseAccount("acct-food", cny), expenseAccount("acct-food-usd", usd))
        val row =
            rowOf(
                TransactionKind.EXPENSE,
                Posting(PostingId("p-cny"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)),
                Posting(PostingId("p-usd"), AccountId("acct-food-usd"), Money.ofMinor(2_500L, usd)),
            )
        assertEquals(listOf(HigDayNetExpense("USD", 2, 2_500L)), higDayNetExpenses(listOf(row), catalog, usd))
        assertNull(higDayNetExpenseText(listOf(row), catalog, CurrencyUnit("JPY", 0)))
    }

    @Test
    fun theConfiguredCurrencyWinsAndASingleCurrencyNeverJoins() {
        // r1 P2-12: 「优先账本配置币种」 — the host's ledger currency narrows the day to its own legs; with no
        // configured currency and a single currency present the text is the plain amount, never a join.
        val usd = CurrencyUnit("USD", 2)
        val catalog = catalog(expenseAccount("acct-food", cny), expenseAccount("acct-food-usd", usd))
        val mixed =
            rowOf(
                TransactionKind.EXPENSE,
                Posting(PostingId("p-cny"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)),
                Posting(PostingId("p-usd"), AccountId("acct-food-usd"), Money.ofMinor(2_500L, usd)),
            )
        assertEquals("-100.00 CNY", higDayNetExpenseText(listOf(mixed), catalog, cny))
        assertEquals("-25.00 USD", higDayNetExpenseText(listOf(mixed), catalog, usd))
        val single = rowOf(TransactionKind.EXPENSE, Posting(PostingId("p-cny"), AccountId("acct-food"), Money.ofMinor(10_000L, cny)))
        assertEquals("-100.00 CNY", higDayNetExpenseText(listOf(single), catalog))
    }

    // ---- display sign ---------------------------------------------------------------------

    @Test
    fun theDisplayedSpendIsTheNegatedFoldWithoutAnOverflow() {
        assertEquals(-10_000L, higDisplayedSpend(10_000L))
        assertEquals(3_000L, higDisplayedSpend(-3_000L))
        assertEquals(0L, higDisplayedSpend(0L))
        // Long.MIN_VALUE keeps a magnitude instead of overflowing back to itself.
        assertEquals(Long.MAX_VALUE, higDisplayedSpend(Long.MIN_VALUE))
    }

    // ---- §10.1 item 7 header --------------------------------------------------------------

    @Test
    fun theDayHeaderStatesTheMonthDayAndTheChineseWeekday() {
        assertEquals("12月9日 周三 · 3 笔", higDayHeaderText(LocalDate(2026, 12, 9), 3))
        assertEquals("1月1日 周四 · 0 笔", higDayHeaderText(LocalDate(2026, 1, 1), 0))
        assertEquals("12月9日 周二 · 1 笔", higDayHeaderText(LocalDate(2025, 12, 9), 1))
    }

    @Test
    fun theSevenWeekdayLabelsStartOnMonday() {
        assertEquals(listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日"), (1..7).map(::higWeekdayLabel))
    }

    // ---- fixtures -------------------------------------------------------------------------

    private fun rowOf(
        kind: TransactionKind = TransactionKind.EXPENSE,
        vararg postings: Posting,
    ): LedgerEntryRow =
        LedgerEntryRow(
            transactionId = TransactionId("tx-day"),
            currentVersionId = TransactionVersionId("version-day"),
            kind = kind,
            occurredAt = statisticsAt,
            statisticsAt = statisticsAt,
            note = null,
            postings = postings.toList(),
        )

    private fun catalog(vararg accounts: Account): LedgerCatalog = assertIs<DomainResult.Success<LedgerCatalog>>(LedgerCatalog.create(accounts.toList(), emptyList())).value

    private fun account(
        id: String,
        kind: AccountKind,
        currency: CurrencyUnit = cny,
    ): Account =
        Account(
            id = AccountId(id),
            ledgerId = LedgerId("ledger-day"),
            kind = kind,
            currency = currency,
            ownedByUser = true,
            realAccount = kind == AccountKind.ASSET || kind == AccountKind.LIABILITY,
            name = id,
        )

    private fun expenseAccount(
        id: String,
        currency: CurrencyUnit = cny,
    ): Account = account(id, AccountKind.EXPENSE, currency)

    private fun incomeAccount(id: String): Account = account(id, AccountKind.INCOME)

    private fun assetAccount(id: String): Account = account(id, AccountKind.ASSET)

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
        val statisticsAt: kotlin.time.Instant = kotlin.time.Instant.parse("2026-12-09T02:00:00Z")
    }
}
