package com.unifiedledger.data

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.ForecastExclusionReason
import com.unifiedledger.application.ForecastHorizon
import com.unifiedledger.application.ForecastItemKind
import com.unifiedledger.application.ForecastItemStatus
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.P806CashflowForecastQuery
import com.unifiedledger.application.P806CashflowForecastRequest
import com.unifiedledger.application.P806CashflowForecastSnapshot
import com.unifiedledger.application.P806CashflowForecastView
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B15 (T20): real-SQLite evidence for the single-snapshot composite cashflow forecast read and
 * the A15 post-settlement regression (no double deduction after the fixed expense posts and links).
 */
class P806CashflowForecastSnapshotReadTest {
    private val ledgerId = LedgerId("ledger-b15-read")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val asOf = "2026-11-18T02:00:00Z"

    private val cash = AccountId("asset-cash")
    private val archivedAsset = AccountId("asset-archived")
    private val usdAsset = AccountId("asset-usd")
    private val liability = AccountId("liability-cny")
    private val salaryIncome = AccountId("income-salary")
    private val usdIncome = AccountId("income-usd")
    private val rentExpense = AccountId("expense-rent")

    @Test
    fun snapshotReadsBalancesOccurrencesLinksAndInstantInOneTransaction() {
        withDatabase { driver, database ->
            seedFixture(driver)
            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            driver.resetForecastCounters()

            val result =
                adapter.readCashflowForecastSnapshot(
                    P806CashflowForecastRequest(
                        ledgerId = ledgerId,
                        currencyCode = cny,
                        selectedAccountIds = emptySet(),
                        asOfDate = kotlinx.datetime.LocalDate(2026, 11, 18),
                        horizon = ForecastHorizon.DAYS_30,
                        expectedCatalogVersion = 7L,
                    ),
                )
            val snapshot = assertIs<P806SnapshotResult.Success<P806CashflowForecastSnapshot>>(result).snapshot

            assertEquals(1, driver.newTransactions)
            assertEquals(4, driver.forecastQueries.size)
            assertTrue(driver.forecastQueriesOutsideTransaction.isEmpty())
            assertTrue(snapshot.calculatedAtEpochMs > 0L)

            val balanceSums = adapter.accountBalanceSums(ledgerId)
            assertTrue(balanceSums.isNotEmpty())
            balanceSums.forEach { sum ->
                val balance =
                    snapshot.accountBalances.firstOrNull { row ->
                        row.accountId == sum.accountId.value && row.currencyCode == sum.currency.code
                    }
                assertNotNull(balance, "snapshot must carry every balance sum row")
                assertEquals(sum.ledgerSignedMinorUnits, balance.balanceMinor)
            }
            val cashBalance = snapshot.accountBalances.first { it.accountId == cash.value }
            assertEquals(1_000L, cashBalance.balanceMinor)
            assertFalse(cashBalance.archived)
            val archivedBalance = snapshot.accountBalances.first { it.accountId == archivedAsset.value }
            assertEquals(500L, archivedBalance.balanceMinor)
            assertTrue(archivedBalance.archived)
            assertEquals(8_888L, snapshot.accountBalances.first { it.accountId == usdAsset.value }.balanceMinor)

            val linked =
                snapshot.occurrences.first { it.occurrenceKey == "occ-linked" }
            assertEquals(ForecastItemStatus.LINKED_CONFIRMED, linked.status)
            assertEquals("tx-open", linked.linkedTransactionId)
            val fixed = snapshot.occurrences.first { it.occurrenceKey == "occ-fixed" }
            assertEquals(ForecastItemStatus.OPEN, fixed.status)
            assertEquals(ForecastItemKind.FIXED_EXPENSE, fixed.kind)
            assertEquals(300L, fixed.amountMinor)
            assertEquals("CNY", fixed.currencyCode)
            assertEquals("Rent", fixed.label)
            val income = snapshot.occurrences.first { it.occurrenceKey == "occ-income" }
            assertEquals(ForecastItemKind.EXPECTED_INCOME, income.kind)
            assertTrue(income.selectedForExpected)
            assertEquals(200L, income.amountMinor)
            assertTrue(snapshot.formalLinks.contains(com.unifiedledger.application.P806ForecastFormalLink("occ-linked", "tx-open")))

            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            val view =
                assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                    query.query(cny, ForecastHorizon.DAYS_30),
                ).snapshot
            val ready = view.results.single()
            assertEquals(1_000L, ready.startingBalanceMinor)
            assertEquals(700L, ready.endConservativeMinor)
            assertEquals(900L, ready.endExpectedMinor)
            assertEquals(listOf(cash.value), ready.includedAccountIds)
            assertEquals(ForecastExclusionReason.ALREADY_LINKED_CONFIRMED, ready.excludedItems.first { it.occurrenceKey == "occ-linked" }.reason)
            assertFalse(ready.includedAccountIds.contains(archivedAsset.value))
            assertFalse(ready.includedAccountIds.contains(liability.value))
            assertFalse(ready.includedAccountIds.contains(usdAsset.value))
        }
    }

    @Test
    fun supersededOccurrenceIsExcludedFromSnapshotOccurrencesAndForecastOpenReads() {
        withDatabase { driver, database ->
            seedFixture(driver)
            exec(
                driver,
                "INSERT INTO recurring_bill_occurrence_supersession(ledger_id, plan_id, occurrence_key, superseded_at) " +
                    "VALUES ('${ledgerId.value}', 'plan-fixed', 'occ-fixed', '2026-11-18T00:00:00Z')",
            )
            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            val snapshot =
                assertIs<P806SnapshotResult.Success<P806CashflowForecastSnapshot>>(
                    adapter.readCashflowForecastSnapshot(
                        P806CashflowForecastRequest(
                            ledgerId = ledgerId,
                            currencyCode = cny,
                            selectedAccountIds = emptySet(),
                            asOfDate = kotlinx.datetime.LocalDate(2026, 11, 18),
                            horizon = ForecastHorizon.DAYS_30,
                            expectedCatalogVersion = 7L,
                        ),
                    ),
                ).snapshot
            assertTrue(
                snapshot.occurrences.none { it.occurrenceKey == "occ-fixed" },
                "a superseded occurrence must not appear as an active forecast occurrence",
            )
            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            val ready =
                assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                    query.query(cny, ForecastHorizon.DAYS_30),
                ).snapshot.results.single()
            assertTrue(
                ready.excludedItems.none { it.occurrenceKey == "occ-fixed" },
                "a superseded occurrence must not be listed as an open forecast item",
            )
        }
    }

    @Test
    fun a15PostSettlementExcludesOldExpectationWithZeroDoubleDeduction() {
        withDatabase { driver, database ->
            seedFixture(driver)
            insertTransaction(
                driver,
                id = "tx-settle",
                kind = "EXPENSE",
                statisticsAt = "2026-11-19T01:00:00Z",
                occurredAt = "2026-11-19T01:00:00Z",
                postings = listOf(rentExpense to 300L, cash to -300L),
                currencyCode = "CNY",
                currencyPrecision = 2L,
            )
            exec(
                driver,
                "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                    "VALUES ('${ledgerId.value}', 'link-settle', 'plan-fixed', 'occ-fixed', 'tx-settle', 'ACTIVE', 'MANUAL_LINK', NULL, '2026-11-19T01:00:00Z', NULL)",
            )
            exec(
                driver,
                "UPDATE recurring_bill_occurrence SET stage = 'LINKED_CONFIRMED', updated_at = '2026-11-19T01:00:00Z' " +
                    "WHERE ledger_id = '${ledgerId.value}' AND plan_id = 'plan-fixed' AND occurrence_key = 'occ-fixed'",
            )
            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)

            val snapshot =
                assertIs<P806SnapshotResult.Success<P806CashflowForecastSnapshot>>(
                    adapter.readCashflowForecastSnapshot(
                        P806CashflowForecastRequest(
                            ledgerId = ledgerId,
                            currencyCode = cny,
                            selectedAccountIds = emptySet(),
                            asOfDate = kotlinx.datetime.LocalDate(2026, 11, 18),
                            horizon = ForecastHorizon.DAYS_30,
                            expectedCatalogVersion = 7L,
                        ),
                    ),
                ).snapshot
            assertEquals(700L, snapshot.accountBalances.first { it.accountId == cash.value }.balanceMinor)
            val settled = snapshot.occurrences.first { it.occurrenceKey == "occ-fixed" }
            assertEquals(ForecastItemStatus.LINKED_CONFIRMED, settled.status)
            assertEquals("tx-settle", settled.linkedTransactionId)

            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            val ready =
                assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                    query.query(cny, ForecastHorizon.DAYS_30),
                ).snapshot.results.single()
            assertEquals(700L, ready.startingBalanceMinor)
            assertEquals(700L, ready.endConservativeMinor)
            assertEquals(900L, ready.endExpectedMinor)
            assertEquals(700L, ready.points.last().conservativeMinor)
            val excluded = ready.excludedItems.first { it.occurrenceKey == "occ-fixed" }
            assertEquals(ForecastExclusionReason.ALREADY_LINKED_CONFIRMED, excluded.reason)
            assertTrue(ready.includedItems.none { it.occurrenceKey == "occ-fixed" })
        }
    }

    private fun authority(): CatalogAuthority {
        val catalog = (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
        return CatalogAuthority(ledgerId, catalog, 7L)
    }

    private fun fixedClock(value: String): LedgerClock =
        object : LedgerClock {
            override fun now(): Instant = Instant.parse(value)
        }

    private fun seedFixture(driver: SqlDriver) {
        val ledger = ledgerId.value
        exec(driver, "INSERT INTO catalog_version (ledger_id, version) VALUES ('$ledger', 7)")
        insertAccount(driver, cash.value, "Cash", "ASSET", "CNY", 2L, active = 1)
        insertAccount(driver, archivedAsset.value, "Old asset", "ASSET", "CNY", 2L, active = 0)
        insertAccount(driver, usdAsset.value, "USD cash", "ASSET", "USD", 2L, active = 1)
        insertAccount(driver, liability.value, "Card liability", "LIABILITY", "CNY", 2L, active = 1)
        insertAccount(driver, salaryIncome.value, "Salary", "INCOME", "CNY", 2L, active = 1)
        insertAccount(driver, usdIncome.value, "USD salary", "INCOME", "USD", 2L, active = 1)
        insertAccount(driver, rentExpense.value, "Rent expense", "EXPENSE", "CNY", 2L, active = 1)
        insertCategory(driver, "cat-rent", "EXPENSE")
        insertCategory(driver, "cat-salary", "INCOME")

        insertTransaction(
            driver,
            id = "tx-open",
            kind = "INCOME",
            statisticsAt = "2026-11-01T00:00:00Z",
            occurredAt = "2026-11-01T00:00:00Z",
            postings =
                listOf(
                    cash to 1_000L,
                    archivedAsset to 500L,
                    liability to 700L,
                    salaryIncome to -2_200L,
                ),
            currencyCode = "CNY",
            currencyPrecision = 2L,
        )
        insertTransaction(
            driver,
            id = "tx-usd",
            kind = "INCOME",
            statisticsAt = "2026-11-01T00:00:00Z",
            occurredAt = "2026-11-01T00:00:00Z",
            postings = listOf(usdAsset to 8_888L, usdIncome to -8_888L),
            currencyCode = "USD",
            currencyPrecision = 2L,
        )

        insertPlan(
            driver,
            planId = "plan-fixed",
            name = "Rent",
            fixedAmount = 300L,
            currencyCode = "CNY",
            categoryId = "cat-rent",
            paymentAccountId = cash.value,
        )
        insertPlan(
            driver,
            planId = "plan-income",
            name = "Bonus",
            fixedAmount = 200L,
            currencyCode = "CNY",
            categoryId = "cat-salary",
            paymentAccountId = cash.value,
        )
        insertPlan(
            driver,
            planId = "plan-linked",
            name = "Linked bill",
            fixedAmount = 50L,
            currencyCode = "CNY",
            categoryId = "cat-rent",
            paymentAccountId = cash.value,
        )
        insertPlan(
            driver,
            planId = "plan-overdue",
            name = "Overdue bill",
            fixedAmount = 80L,
            currencyCode = "CNY",
            categoryId = "cat-rent",
            paymentAccountId = cash.value,
        )
        insertOccurrence(driver, "plan-fixed", "occ-fixed", "2026-11-20", "UPCOMING")
        insertOccurrence(driver, "plan-income", "occ-income", "2026-11-21", "UPCOMING")
        insertOccurrence(driver, "plan-linked", "occ-linked", "2026-11-22", "UPCOMING")
        insertOccurrence(driver, "plan-overdue", "occ-overdue", "2026-11-10", "OVERDUE_PENDING_REVIEW")
        exec(
            driver,
            "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                "VALUES ('$ledger', 'link-open', 'plan-linked', 'occ-linked', 'tx-open', 'ACTIVE', 'MANUAL_LINK', NULL, '2026-11-18T00:00:00Z', NULL)",
        )
    }

    private fun insertAccount(
        driver: SqlDriver,
        accountId: String,
        name: String,
        kind: String,
        currencyCode: String,
        precision: Long,
        active: Int,
    ) {
        exec(
            driver,
            "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, system_role, hidden, active) " +
                "VALUES ('${ledgerId.value}', '$accountId', '$name', '$kind', '$currencyCode', $precision, 1, 1, NULL, 0, $active)",
        )
    }

    private fun insertCategory(
        driver: SqlDriver,
        categoryId: String,
        kind: String,
    ) {
        exec(
            driver,
            "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('${ledgerId.value}', '$categoryId', '$kind', NULL, NULL, 1)",
        )
    }

    private fun insertTransaction(
        driver: SqlDriver,
        id: String,
        kind: String,
        statisticsAt: String,
        occurredAt: String,
        postings: List<Pair<AccountId, Long>>,
        currencyCode: String,
        currencyPrecision: Long,
    ) {
        val ledger = ledgerId.value
        exec(driver, "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) VALUES ('$id', '$ledger', '$kind', NULL)")
        exec(driver, "INSERT INTO posting_set(posting_set_id, ledger_id) VALUES ('ps-$id', '$ledger')")
        val nanos = Instant.parse(statisticsAt).toEpochMilliseconds() * 1_000_000L
        exec(
            driver,
            "INSERT INTO transaction_version(version_id, transaction_id, ledger_id, version_number, posting_set_id, occurred_at, statistics_at, effective_at, note, statistics_at_epoch_nanos) " +
                "VALUES ('v-$id', '$id', '$ledger', 1, 'ps-$id', '$occurredAt', '$statisticsAt', '$statisticsAt', '', $nanos)",
        )
        postings.forEachIndexed { index, (accountId, amount) ->
            exec(
                driver,
                "INSERT INTO posting(posting_id, posting_set_id, ledger_id, posting_index, account_id, amount_minor, currency_code, currency_precision) " +
                    "VALUES ('p$index-$id', 'ps-$id', '$ledger', $index, '${accountId.value}', $amount, '$currencyCode', $currencyPrecision)",
            )
        }
        exec(driver, "INSERT INTO ledger_transaction_current_version(transaction_id, ledger_id, current_version_id) VALUES ('$id', '$ledger', 'v-$id')")
    }

    private fun insertPlan(
        driver: SqlDriver,
        planId: String,
        name: String,
        fixedAmount: Long,
        currencyCode: String,
        categoryId: String,
        paymentAccountId: String,
    ) {
        val ledger = ledgerId.value
        exec(
            driver,
            "INSERT INTO recurring_bill_plan(ledger_id, plan_id, name, current_revision, created_at, updated_at) " +
                "VALUES ('$ledger', '$planId', '$name', 1, '2026-11-01T00:00:00Z', '2026-11-01T00:00:00Z')",
        )
        exec(
            driver,
            "INSERT INTO recurring_bill_plan_revision(ledger_id, plan_id, revision, cadence, anchor_date, amount_kind, fixed_amount_minor, currency_code, currency_precision, handling_mode, auto_post_authorized, paused, effective_from, effective_until, payment_account_id, category_id, note, created_at) " +
                "VALUES ('$ledger', '$planId', 1, 'MONTHLY', '2026-11-20', 'FIXED', $fixedAmount, '$currencyCode', 2, 'REMIND_ONLY', 0, 0, '2026-11-01', NULL, '$paymentAccountId', '$categoryId', '', '2026-11-01T00:00:00Z')",
        )
    }

    private fun insertOccurrence(
        driver: SqlDriver,
        planId: String,
        occurrenceKey: String,
        scheduledDate: String,
        stage: String,
    ) {
        exec(
            driver,
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) " +
                "VALUES ('${ledgerId.value}', '$planId', '$occurrenceKey', '$scheduledDate', 1, '$stage', 0, 0, '2026-11-01T00:00:00Z', '2026-11-01T00:00:00Z')",
        )
    }

    private fun exec(
        driver: SqlDriver,
        sql: String,
    ) {
        driver.execute(null, sql, 0)
    }

    private inline fun withDatabase(block: (TransactionObservingDriver, LedgerDatabase) -> Unit) {
        val path: Path = Files.createTempFile("p806-forecast-read-", ".db")
        Files.deleteIfExists(path)
        val raw = JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}")
        try {
            val driver = TransactionObservingDriver(raw)
            LedgerDatabase.Schema.create(driver)
            block(driver, LedgerDatabase(driver))
        } finally {
            raw.close()
        }
    }

    /**
     * Records every transaction start and verifies the four forecast SELECTs all execute while a
     * transaction is active (the single-snapshot proof is one adapter call inside one transaction).
     */
    private class TransactionObservingDriver(
        private val delegate: SqlDriver,
    ) : SqlDriver by delegate {
        var newTransactions: Int = 0
            private set
        val forecastQueries = mutableListOf<String>()
        val forecastQueriesOutsideTransaction = mutableListOf<String>()

        fun resetForecastCounters() {
            newTransactions = 0
            forecastQueries.clear()
            forecastQueriesOutsideTransaction.clear()
        }

        override fun newTransaction(): QueryResult<Transacter.Transaction> {
            newTransactions += 1
            return delegate.newTransaction()
        }

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            if (isForecastQuery(sql)) {
                forecastQueries += sql
                if (delegate.currentTransaction() == null) forecastQueriesOutsideTransaction += sql
            }
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }

        private fun isForecastQuery(sql: String): Boolean =
            sql.contains("FROM catalog_account AS account") ||
                sql.contains("FROM recurring_bill_occurrence AS occurrence") ||
                sql.contains("FROM recurring_bill_occurrence_link") ||
                sql.contains("strftime('%s', 'now')")
    }
}
