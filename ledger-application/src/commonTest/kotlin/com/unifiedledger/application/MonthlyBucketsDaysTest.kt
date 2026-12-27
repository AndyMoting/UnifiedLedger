package com.unifiedledger.application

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
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** B06-14: sparse daily slices must reconcile exactly with the monthly currency fold. */
class MonthlyBucketsDaysTest {
    private val ledgerId = LedgerId("ledger-days")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val assetId = AccountId("days-asset")
    private val savingsId = AccountId("days-savings")
    private val expenseId = AccountId("days-expense")
    private val incomeId = AccountId("days-income")
    private val usdAssetId = AccountId("days-usd-asset")
    private val usdExpenseId = AccountId("days-usd-expense")
    private val month = YearMonth(2026, 12)

    private val catalog: LedgerCatalog =
        (
            LedgerCatalog.create(
                accounts =
                    listOf(
                        Account(assetId, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                        Account(savingsId, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                        Account(expenseId, ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                        Account(incomeId, ledgerId, AccountKind.INCOME, cny, ownedByUser = false, realAccount = false),
                        Account(usdAssetId, ledgerId, AccountKind.ASSET, usd, ownedByUser = true, realAccount = true),
                        Account(usdExpenseId, ledgerId, AccountKind.EXPENSE, usd, ownedByUser = false, realAccount = false),
                    ),
                categories = emptyList(),
            ) as DomainResult.Success
        ).value

    @Test
    fun dailySlicesAreSparseSortedAndReconcileWithTheMonthFold() {
        val rows =
            listOf(
                // 2026-12-01T15:59Z is still Dec 1 in Asia/Shanghai (23:59).
                row(
                    id = "dec-01",
                    kind = TransactionKind.EXPENSE,
                    statisticsAt = "2026-12-01T15:59:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p1"), assetId, Money.ofMinor(-1_000L, cny)),
                            Posting(PostingId("p2"), expenseId, Money.ofMinor(1_000L, cny)),
                        ),
                ),
                // 2026-12-01T16:00Z is Dec 2 00:00 in Asia/Shanghai.
                row(
                    id = "dec-02-transfer",
                    kind = TransactionKind.ACCOUNT_TRANSFER,
                    statisticsAt = "2026-12-01T16:00:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p3"), assetId, Money.ofMinor(-500L, cny)),
                            Posting(PostingId("p4"), savingsId, Money.ofMinor(500L, cny)),
                        ),
                ),
                row(
                    id = "dec-10-expense",
                    kind = TransactionKind.EXPENSE,
                    statisticsAt = "2026-12-10T02:00:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p5"), assetId, Money.ofMinor(-1_000L, cny)),
                            Posting(PostingId("p6"), expenseId, Money.ofMinor(1_000L, cny)),
                        ),
                ),
                row(
                    id = "dec-10-refund",
                    kind = TransactionKind.EXPENSE,
                    statisticsAt = "2026-12-10T03:00:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p7"), assetId, Money.ofMinor(300L, cny)),
                            Posting(PostingId("p8"), expenseId, Money.ofMinor(-300L, cny)),
                        ),
                ),
                row(
                    id = "dec-10-income",
                    kind = TransactionKind.INCOME,
                    statisticsAt = "2026-12-10T04:00:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p9"), assetId, Money.ofMinor(200L, cny)),
                            Posting(PostingId("p10"), incomeId, Money.ofMinor(-200L, cny)),
                        ),
                ),
                row(
                    id = "dec-10-usd",
                    kind = TransactionKind.EXPENSE,
                    statisticsAt = "2026-12-10T05:00:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p11"), usdAssetId, Money.ofMinor(-500L, usd)),
                            Posting(PostingId("p12"), usdExpenseId, Money.ofMinor(500L, usd)),
                        ),
                ),
                row(
                    id = "nov-outside-window",
                    kind = TransactionKind.EXPENSE,
                    statisticsAt = "2026-11-30T15:59:00Z",
                    postings =
                        listOf(
                            Posting(PostingId("p13"), assetId, Money.ofMinor(-9_999L, cny)),
                            Posting(PostingId("p14"), expenseId, Money.ofMinor(9_999L, cny)),
                        ),
                ),
            )

        val activity = MonthlyBuckets.aggregate(rows, ledgerId, catalog, listOf(month)).getValue(month)

        assertEquals(
            listOf(LocalDate(2026, 12, 1), LocalDate(2026, 12, 2), LocalDate(2026, 12, 10)),
            activity.days.map { day -> day.date },
        )
        assertEquals(listOf(1, 1, 4), activity.days.map { day -> day.transactionCount })

        val transferDay = activity.days[1]
        assertEquals(1, transferDay.transactionCount)
        val transferCny = transferDay.currencies.single { it.currency == cny }
        assertEquals(mapOf(TransactionKind.ACCOUNT_TRANSFER to 1), transferCny.countByKind)
        assertEquals(0L, transferCny.netExpenseMinorUnits)
        assertEquals(0L, transferCny.ordinaryIncomeMinorUnits)
        // The day still emits every ledger-axis currency explicitly, at zero for non-participating ones.
        assertTrue(transferDay.currencies.any { it.currency == usd })
        assertTrue(transferDay.currencies.all { it.netExpenseMinorUnits == 0L && it.ordinaryIncomeMinorUnits == 0L })

        val compositeDay = activity.days[2].currencies.associateBy { it.currency }
        assertEquals(700L, compositeDay.getValue(cny).netExpenseMinorUnits)
        assertEquals(200L, compositeDay.getValue(cny).ordinaryIncomeMinorUnits)
        assertEquals(-500L, compositeDay.getValue(cny).balanceMinorUnits)
        assertEquals(1_000L, compositeDay.getValue(cny).positiveExpenseMinorUnits)
        assertEquals(-300L, compositeDay.getValue(cny).refundMinorUnits)
        assertEquals(500L, compositeDay.getValue(usd).netExpenseMinorUnits)

        // Every monthly per-currency amount equals the sum of its daily slices, and day counts add up.
        for (monthRow in activity.currencies) {
            val dayRows = activity.days.map { day -> day.currencies.first { it.currency == monthRow.currency } }
            assertEquals(monthRow.ordinaryIncomeMinorUnits, dayRows.sumOf { it.ordinaryIncomeMinorUnits })
            assertEquals(monthRow.netExpenseMinorUnits, dayRows.sumOf { it.netExpenseMinorUnits })
            assertEquals(monthRow.balanceMinorUnits, dayRows.sumOf { it.balanceMinorUnits })
            assertEquals(monthRow.positiveExpenseMinorUnits, dayRows.sumOf { it.positiveExpenseMinorUnits })
            assertEquals(monthRow.refundMinorUnits, dayRows.sumOf { it.refundMinorUnits })
        }
        val dayCountTotal = activity.days.sumOf { it.transactionCount }
        assertTrue(activity.currencies.isNotEmpty())
        assertTrue(activity.currencies.all { it.transactionCount == dayCountTotal })
    }

    @Test
    fun emptyMonthHasNoDaySlices() {
        val activity = MonthlyBuckets.aggregate(emptyList(), ledgerId, catalog, listOf(month)).getValue(month)
        assertTrue(activity.days.isEmpty())
    }

    private fun row(
        id: String,
        kind: TransactionKind,
        statisticsAt: String,
        postings: List<Posting>,
    ): LedgerEntryRow {
        val instant = Instant.parse(statisticsAt)
        return LedgerEntryRow(
            transactionId = TransactionId(id),
            currentVersionId = TransactionVersionId("version-$id"),
            kind = kind,
            occurredAt = instant,
            statisticsAt = instant,
            note = null,
            postings = postings,
        )
    }
}
