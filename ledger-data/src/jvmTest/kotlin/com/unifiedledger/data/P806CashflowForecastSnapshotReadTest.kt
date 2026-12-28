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
import com.unifiedledger.application.ForecastProjectionResult
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.P806CashflowForecastQuery
import com.unifiedledger.application.P806CashflowForecastRequest
import com.unifiedledger.application.P806CashflowForecastSnapshot
import com.unifiedledger.application.P806CashflowForecastView
import com.unifiedledger.application.P806SnapshotFailure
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
            assertEquals(cash.value, fixed.accountId)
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
            assertEquals(cash.value, settled.accountId)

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

    private fun authority(target: LedgerId = ledgerId): CatalogAuthority {
        val catalog = (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
        return CatalogAuthority(target, catalog, 7L)
    }

    @Test
    fun realSnapshotAttributesOccurrencesToPinnedPaymentAccountsAndScopesTheProjection() {
        withDatabase { driver, database ->
            seedAccountScopeFixture(driver)
            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            driver.resetForecastCounters()

            val snapshot = readSnapshot(adapter, ledgerId)
            assertEquals(1, driver.newTransactions)
            assertEquals(4, driver.forecastQueries.size)
            assertTrue(driver.forecastQueriesOutsideTransaction.isEmpty())
            assertEquals("asset-b", snapshot.occurrences.first { it.occurrenceKey == "occ-b-open" }.accountId)
            assertEquals("asset-b", snapshot.occurrences.first { it.occurrenceKey == "occ-b-overdue" }.accountId)
            assertEquals("asset-a", snapshot.occurrences.first { it.occurrenceKey == "occ-a-far" }.accountId)
            assertEquals("asset-usd", snapshot.occurrences.first { it.occurrenceKey == "occ-usd" }.accountId)

            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            val aOnly = ready(query.query(cny, ForecastHorizon.DAYS_30, setOf(AccountId("asset-a"))))
            assertEquals(1_000L, aOnly.startingBalanceMinor)
            assertEquals(1_000L, aOnly.endConservativeMinor)
            assertEquals(1_000L, aOnly.endExpectedMinor)
            assertEquals(listOf("asset-a"), aOnly.includedAccountIds)
            assertTrue(aOnly.includedItems.isEmpty())
            assertTrue(aOnly.pendingReviewItems.isEmpty())
            val aReasons = aOnly.excludedItems.associate { item -> item.occurrenceKey to item.exclusionReason }
            assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aReasons["occ-b-open"])
            assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aReasons["occ-b-overdue"])
            assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aReasons["occ-usd"])
            assertEquals(ForecastExclusionReason.OUTSIDE_HORIZON, aReasons["occ-a-far"])

            val bOnly = ready(query.query(cny, ForecastHorizon.DAYS_30, setOf(AccountId("asset-b"))))
            assertEquals(500L, bOnly.startingBalanceMinor)
            assertEquals(200L, bOnly.endConservativeMinor)
            assertEquals(200L, bOnly.endExpectedMinor)
            assertEquals(listOf("asset-b"), bOnly.includedAccountIds)
            assertEquals(listOf("occ-b-open"), bOnly.includedItems.map { it.occurrenceKey })
            assertEquals(listOf("occ-b-overdue"), bOnly.pendingReviewItems.map { it.occurrenceKey })

            val all30 = ready(query.query(cny, ForecastHorizon.DAYS_30))
            assertEquals(1_500L, all30.startingBalanceMinor)
            assertEquals(1_200L, all30.endConservativeMinor)
            assertEquals(1_200L, all30.endExpectedMinor)
            assertEquals(listOf("asset-a", "asset-b"), all30.includedAccountIds)
            assertEquals(listOf("occ-b-open"), all30.includedItems.map { it.occurrenceKey })
            assertEquals(listOf("occ-b-overdue"), all30.pendingReviewItems.map { it.occurrenceKey })
            val allReasons = all30.excludedItems.associate { item -> item.occurrenceKey to item.exclusionReason }
            assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, allReasons["occ-usd"])
            assertEquals(ForecastExclusionReason.OUTSIDE_HORIZON, allReasons["occ-a-far"])

            val all90 = ready(query.query(cny, ForecastHorizon.DAYS_90))
            assertEquals(1_150L, all90.endConservativeMinor)
            assertEquals(listOf("occ-b-open", "occ-a-far"), all90.includedItems.map { it.occurrenceKey })

            val usdOnly = ready(query.query(usd, ForecastHorizon.DAYS_30))
            assertEquals(500L, usdOnly.startingBalanceMinor)
            assertEquals(300L, usdOnly.endConservativeMinor)
            assertEquals(listOf("asset-usd"), usdOnly.includedAccountIds)
            assertEquals(listOf("occ-usd"), usdOnly.includedItems.map { it.occurrenceKey })
            assertTrue(usdOnly.pendingReviewItems.isEmpty())
            assertEquals(
                ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE,
                usdOnly.excludedItems.first { it.occurrenceKey == "occ-b-open" }.exclusionReason,
            )
        }
    }

    @Test
    fun multiCurrencyAndCrossLedgerOccurrencesStayOutOfTheLedgerForecast() {
        withDatabase { driver, database ->
            seedAccountScopeFixture(driver)
            val otherLedger = "ledger-b15-other"
            exec(driver, "INSERT INTO catalog_version (ledger_id, version) VALUES ('$otherLedger', 7)")
            insertAccount(driver, "asset-other", "Other ledger asset", "ASSET", "CNY", 2L, active = 1, ledger = otherLedger)
            insertCategory(driver, "cat-other", "EXPENSE", ledger = otherLedger)
            insertPlan(driver, "plan-other", "Other plan", 400L, "CNY", "cat-other", "asset-other", ledger = otherLedger)
            insertOccurrence(driver, "plan-other", "occ-other", "2026-11-20", "UPCOMING", ledger = otherLedger)

            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            val snapshot = readSnapshot(adapter, ledgerId)
            assertTrue(snapshot.occurrences.none { it.occurrenceKey == "occ-other" })
            assertTrue(snapshot.accountBalances.none { it.accountId == "asset-other" })
            assertEquals("asset-usd", snapshot.occurrences.first { it.occurrenceKey == "occ-usd" }.accountId)

            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            val cnyReady = ready(query.query(cny, ForecastHorizon.DAYS_30))
            assertEquals(1_500L, cnyReady.startingBalanceMinor)
            assertEquals(1_200L, cnyReady.endConservativeMinor)
            assertEquals(listOf("asset-a", "asset-b"), cnyReady.includedAccountIds)
            assertEquals(
                ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE,
                cnyReady.excludedItems.first { it.occurrenceKey == "occ-usd" }.exclusionReason,
            )

            val other = LedgerId(otherLedger)
            val otherQuery = P806CashflowForecastQuery(adapter, other, authority(other), fixedClock(asOf))
            val otherReady = ready(otherQuery.query(cny, ForecastHorizon.DAYS_30))
            assertEquals(0L, otherReady.startingBalanceMinor)
            assertEquals(-400L, otherReady.endConservativeMinor)
            assertEquals(listOf("asset-other"), otherReady.includedAccountIds)
            assertEquals(listOf("occ-other"), otherReady.includedItems.map { it.occurrenceKey })
            assertEquals("asset-other", otherReady.includedItems.single().accountId)
        }
    }

    @Test
    fun planPaymentAccountEditAttributesOpenOccurrencesToTheCurrentRevisionAccount() {
        withDatabase { driver, database ->
            seedAccountScopeFixture(driver)
            val ledger = ledgerId.value
            exec(
                driver,
                "INSERT INTO recurring_bill_plan_revision(ledger_id, plan_id, revision, cadence, anchor_date, " +
                    "amount_kind, fixed_amount_minor, currency_code, currency_precision, handling_mode, " +
                    "auto_post_authorized, paused, effective_from, effective_until, payment_account_id, " +
                    "category_id, note, created_at) SELECT ledger_id, plan_id, 2, cadence, anchor_date, " +
                    "amount_kind, fixed_amount_minor, currency_code, currency_precision, handling_mode, " +
                    "auto_post_authorized, paused, effective_from, effective_until, 'asset-a', category_id, " +
                    "note, created_at FROM recurring_bill_plan_revision WHERE ledger_id = '$ledger' " +
                    "AND plan_id = 'plan-b-open' AND revision = 1",
            )
            exec(
                driver,
                "UPDATE recurring_bill_plan SET current_revision = 2 WHERE ledger_id = '$ledger' " +
                    "AND plan_id = 'plan-b-open'",
            )
            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            val snapshot = readSnapshot(adapter, ledgerId)
            assertEquals("asset-a", snapshot.occurrences.first { it.occurrenceKey == "occ-b-open" }.accountId)
            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            val aOnly = ready(query.query(cny, ForecastHorizon.DAYS_30, setOf(AccountId("asset-a"))))
            assertEquals(700L, aOnly.endConservativeMinor)
            assertTrue(aOnly.includedItems.any { item -> item.occurrenceKey == "occ-b-open" })
        }
    }

    @Test
    fun blankPaymentAccountAttributionFailsClosedAsInvalidState() {
        withDatabase { driver, database ->
            seedAccountScopeFixture(driver)
            exec(
                driver,
                "UPDATE recurring_bill_plan_revision SET payment_account_id = '' " +
                    "WHERE ledger_id = '${ledgerId.value}' AND plan_id = 'plan-b-open' AND revision = 1",
            )
            val adapter = SqlDelightLedgerCurrentStateReadAdapter(database)
            val snapshotResult =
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
            assertEquals(
                P806SnapshotFailure.InvalidState,
                assertIs<P806SnapshotResult.Failed>(snapshotResult).failure,
            )
            val query = P806CashflowForecastQuery(adapter, ledgerId, authority(), fixedClock(asOf))
            assertEquals(
                P806SnapshotFailure.InvalidState,
                assertIs<P806SnapshotResult.Failed>(query.query(cny, ForecastHorizon.DAYS_30)).failure,
            )
        }
    }

    private fun readSnapshot(
        adapter: SqlDelightLedgerCurrentStateReadAdapter,
        target: LedgerId,
        currency: CurrencyUnit = cny,
    ): P806CashflowForecastSnapshot =
        assertIs<P806SnapshotResult.Success<P806CashflowForecastSnapshot>>(
            adapter.readCashflowForecastSnapshot(
                P806CashflowForecastRequest(
                    ledgerId = target,
                    currencyCode = currency,
                    selectedAccountIds = emptySet(),
                    asOfDate = kotlinx.datetime.LocalDate(2026, 11, 18),
                    horizon = ForecastHorizon.DAYS_30,
                    expectedCatalogVersion = 7L,
                ),
            ),
        ).snapshot

    private fun ready(result: P806SnapshotResult<P806CashflowForecastView>): ForecastProjectionResult.Ready = assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(result).snapshot.results.single()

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
        ledger: String = ledgerId.value,
    ) {
        exec(
            driver,
            "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, system_role, hidden, active) " +
                "VALUES ('$ledger', '$accountId', '$name', '$kind', '$currencyCode', $precision, 1, 1, NULL, 0, $active)",
        )
    }

    private fun insertCategory(
        driver: SqlDriver,
        categoryId: String,
        kind: String,
        ledger: String = ledgerId.value,
    ) {
        exec(
            driver,
            "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('$ledger', '$categoryId', '$kind', NULL, NULL, 1)",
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
        ledger: String = ledgerId.value,
    ) {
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
        ledger: String = ledgerId.value,
    ) {
        exec(
            driver,
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) " +
                "VALUES ('$ledger', '$planId', '$occurrenceKey', '$scheduledDate', 1, '$stage', 0, 0, '2026-11-01T00:00:00Z', '2026-11-01T00:00:00Z')",
        )
    }

    private fun seedAccountScopeFixture(driver: SqlDriver) {
        val ledger = ledgerId.value
        exec(driver, "INSERT INTO catalog_version (ledger_id, version) VALUES ('$ledger', 7)")
        insertAccount(driver, "asset-a", "Account A", "ASSET", "CNY", 2L, active = 1)
        insertAccount(driver, "asset-b", "Account B", "ASSET", "CNY", 2L, active = 1)
        insertAccount(driver, "asset-usd", "USD cash", "ASSET", "USD", 2L, active = 1)
        insertAccount(driver, "income-cny", "Income CNY", "INCOME", "CNY", 2L, active = 1)
        insertAccount(driver, "income-usd", "Income USD", "INCOME", "USD", 2L, active = 1)
        insertAccount(driver, "expense-rent", "Rent expense", "EXPENSE", "CNY", 2L, active = 1)
        insertCategory(driver, "cat-rent", "EXPENSE")
        insertCategory(driver, "cat-salary", "INCOME")

        insertTransaction(
            driver,
            id = "tx-open-a-b",
            kind = "INCOME",
            statisticsAt = "2026-11-01T00:00:00Z",
            occurredAt = "2026-11-01T00:00:00Z",
            postings =
                listOf(
                    AccountId("asset-a") to 1_000L,
                    AccountId("asset-b") to 500L,
                    AccountId("income-cny") to -1_500L,
                ),
            currencyCode = "CNY",
            currencyPrecision = 2L,
        )
        insertTransaction(
            driver,
            id = "tx-open-usd",
            kind = "INCOME",
            statisticsAt = "2026-11-01T00:00:00Z",
            occurredAt = "2026-11-01T00:00:00Z",
            postings =
                listOf(
                    AccountId("asset-usd") to 500L,
                    AccountId("income-usd") to -500L,
                ),
            currencyCode = "USD",
            currencyPrecision = 2L,
        )

        insertPlan(driver, "plan-b-open", "B rent", 300L, "CNY", "cat-rent", "asset-b")
        insertPlan(driver, "plan-b-overdue", "B overdue", 80L, "CNY", "cat-rent", "asset-b")
        insertPlan(driver, "plan-a-far", "A far", 50L, "CNY", "cat-rent", "asset-a")
        insertPlan(driver, "plan-usd", "USD bill", 200L, "USD", "cat-rent", "asset-usd")
        insertOccurrence(driver, "plan-b-open", "occ-b-open", "2026-11-20", "UPCOMING")
        insertOccurrence(driver, "plan-b-overdue", "occ-b-overdue", "2026-11-10", "OVERDUE_PENDING_REVIEW")
        insertOccurrence(driver, "plan-a-far", "occ-a-far", "2027-01-20", "UPCOMING")
        insertOccurrence(driver, "plan-usd", "occ-usd", "2026-11-20", "UPCOMING")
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
