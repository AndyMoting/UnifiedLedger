package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.P806Periods
import com.unifiedledger.application.QueryYearActiveDays
import com.unifiedledger.application.YearPresenceResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B10-T16 / B10-16-02: real SQLDelight-database evidence for the bounded year-presence query and
 * its numeric statistics window, using the same effective/current-version predicate as the flow
 * page. Every case builds a fresh schema file and goes through the production adapter +
 * [QueryYearActiveDays].
 */
class B10YearPresenceDatabaseTest {
    private val mainLedger = LedgerId("ledger-b10-main")
    private val otherLedger = LedgerId("ledger-b10-other")

    @Test
    fun pureTransferAndZeroNetDayBothLightPresenceDays() {
        withDatabase { driver, adapter ->
            insertTransaction(driver, mainLedger, "tx-transfer", "ACCOUNT_TRANSFER", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-transfer",
                versionNumber = 1,
                statisticsAt = "2026-06-10T10:00:00+08:00",
                postings = listOf("asset-savings" to 1_000L, "asset-cash" to -1_000L),
            )
            setCurrentVersion(driver, mainLedger, "tx-transfer", versionId("tx-transfer", 1))
            insertTransaction(driver, mainLedger, "tx-zero-net", "EXPENSE", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-zero-net",
                versionNumber = 1,
                statisticsAt = "2026-06-11T10:00:00+08:00",
                postings = listOf("expense-food" to 100L, "asset-cash" to -100L),
            )
            setCurrentVersion(driver, mainLedger, "tx-zero-net", versionId("tx-zero-net", 1))

            val dates = queryDates(adapter, mainLedger, 2026)
            assertEquals(setOf(LocalDate(2026, 6, 10), LocalDate(2026, 6, 11)), dates)
        }
    }

    @Test
    fun sameDayIncomeAndExpenseCancellingToZeroNetStillLightPresence() {
        withDatabase { driver, adapter ->
            insertTransaction(driver, mainLedger, "tx-offset-expense", "EXPENSE", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-offset-expense",
                versionNumber = 1,
                statisticsAt = "2026-06-15T09:00:00+08:00",
                postings = listOf("expense-food" to 100L, "asset-cash" to -100L),
            )
            setCurrentVersion(driver, mainLedger, "tx-offset-expense", versionId("tx-offset-expense", 1))
            insertTransaction(driver, mainLedger, "tx-offset-income", "INCOME", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-offset-income",
                versionNumber = 1,
                statisticsAt = "2026-06-15T18:00:00+08:00",
                postings = listOf("asset-cash" to 100L, "income-salary" to -100L),
            )
            setCurrentVersion(driver, mainLedger, "tx-offset-income", versionId("tx-offset-income", 1))

            assertEquals(setOf(LocalDate(2026, 6, 15)), queryDates(adapter, mainLedger, 2026))
        }
    }

    @Test
    fun voidTurnsTheDayOffAndRestoreTurnsItBackOn() {
        withDatabase { driver, adapter ->
            insertTransaction(driver, mainLedger, "tx-voidable", "EXPENSE", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-voidable",
                versionNumber = 1,
                statisticsAt = "2026-03-15T09:00:00+08:00",
            )
            setCurrentVersion(driver, mainLedger, "tx-voidable", versionId("tx-voidable", 1))
            assertEquals(setOf(LocalDate(2026, 3, 15)), queryDates(adapter, mainLedger, 2026))

            insertVoidFact(driver, mainLedger, "tx-voidable", sequence = 1, factKind = "void")
            assertTrue(queryDates(adapter, mainLedger, 2026).isEmpty(), "a voided transaction must not light its day")

            insertVoidFact(driver, mainLedger, "tx-voidable", sequence = 2, factKind = "restore")
            assertEquals(setOf(LocalDate(2026, 3, 15)), queryDates(adapter, mainLedger, 2026))
        }
    }

    @Test
    fun editingStatisticsAtAcrossTheYearBoundaryMovesPresenceToTheNewYear() {
        withDatabase { driver, adapter ->
            insertTransaction(driver, mainLedger, "tx-move", "EXPENSE", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-move",
                versionNumber = 1,
                statisticsAt = "2024-12-31T23:00:00+08:00",
            )
            setCurrentVersion(driver, mainLedger, "tx-move", versionId("tx-move", 1))
            assertEquals(setOf(LocalDate(2024, 12, 31)), queryDates(adapter, mainLedger, 2024))
            assertTrue(queryDates(adapter, mainLedger, 2025).isEmpty())

            val movedText = "2025-01-01T00:30:00+08:00"
            exec(
                driver,
                "UPDATE transaction_version SET statistics_at = '$movedText', " +
                    "statistics_at_epoch_nanos = ${epochNanos(movedText)} WHERE version_id = '${versionId("tx-move", 1)}'",
            )
            assertTrue(queryDates(adapter, mainLedger, 2024).isEmpty(), "old year must stop lighting after the edit")
            assertEquals(setOf(LocalDate(2025, 1, 1)), queryDates(adapter, mainLedger, 2025))
        }
    }

    @Test
    fun leapDayAndShanghaiYearBoundaryRespectFullPrecisionInstantsWithVariedTextOffsets() {
        withDatabase { driver, adapter ->
            insertSingleVersion(driver, mainLedger, "tx-leap", "2024-02-29T12:00:00+08:00")
            // Shanghai 2024-12-31 23:59:59.999999999 (the final nanosecond of the year).
            insertSingleVersion(driver, mainLedger, "tx-dec31-z", "2024-12-31T15:59:59.999999999Z")
            // Shanghai 2024-12-31 23:00, written with a +04:00 offset.
            insertSingleVersion(driver, mainLedger, "tx-dec31-plus4", "2024-12-31T19:00:00+04:00")
            // Shanghai 2025-01-01 00:00:00 exactly: the half-open end boundary.
            insertSingleVersion(driver, mainLedger, "tx-jan1-z", "2024-12-31T16:00:00Z")
            insertSingleVersion(driver, mainLedger, "tx-jan1-plus8", "2025-01-01T00:00:00+08:00")
            // Shanghai 2025-01-01 08:59:59, written with a negative offset.
            insertSingleVersion(driver, mainLedger, "tx-jan1-minus1", "2024-12-31T23:59:59-01:00")

            assertEquals(
                setOf(LocalDate(2024, 2, 29), LocalDate(2024, 12, 31)),
                queryDates(adapter, mainLedger, 2024),
            )
            assertEquals(setOf(LocalDate(2025, 1, 1)), queryDates(adapter, mainLedger, 2025))
        }
    }

    @Test
    fun isolatedShanghaiNewYearMidnightInstantBelongsToTheNewYearOnly() {
        withDatabaseAndLedger { driver, database, adapter ->
            insertSingleVersionThroughProductionProjection(
                driver = driver,
                database = database,
                ledgerId = mainLedger,
                id = "tx-boundary-only",
                statisticsAt = "2024-12-31T16:00:00Z",
            )
            assertTrue(
                queryDates(adapter, mainLedger, 2024).isEmpty(),
                "2024-12-31T16:00:00Z is 2025-01-01T00:00:00+08:00: year 2024 must be completely empty",
            )
            assertEquals(setOf(LocalDate(2025, 1, 1)), queryDates(adapter, mainLedger, 2025))
        }
    }

    @Test
    fun productionProjectionKeepsFinalNanosecondOfTheShanghaiYearInside2024() {
        withDatabaseAndLedger { driver, database, adapter ->
            insertSingleVersionThroughProductionProjection(
                driver = driver,
                database = database,
                ledgerId = mainLedger,
                id = "tx-final-nano",
                statisticsAt = "2024-12-31T23:59:59.999999999+08:00",
            )
            assertEquals(setOf(LocalDate(2024, 12, 31)), queryDates(adapter, mainLedger, 2024))
            assertTrue(
                queryDates(adapter, mainLedger, 2025).isEmpty(),
                "the final nanosecond of 2024 Shanghai time must never bucket into 2025",
            )
            val projected =
                adapter.loadEffectiveStatisticsNanosInWindow(
                    ledgerId = mainLedger,
                    startEpochNanosInclusive = P806Periods.localDayStartEpochNanos(LocalDate(2024, 1, 1)),
                    endExclusiveEpochNanos = P806Periods.localDayStartEpochNanos(LocalDate(2025, 1, 1)),
                )
            val expected = requireNotNull(StatisticsAtProjection.project(Instant.parse("2024-12-31T15:59:59.999999999Z")))
            assertEquals(listOf(expected), projected)
        }
    }

    @Test
    fun supersededVersionsNeverLightDaysAndOnlyTheCurrentVersionCounts() {
        withDatabase { driver, adapter ->
            insertTransaction(driver, mainLedger, "tx-versioned", "EXPENSE", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-versioned",
                versionNumber = 1,
                statisticsAt = "2026-05-01T10:00:00+08:00",
            )
            insertVersion(
                driver,
                mainLedger,
                "tx-versioned",
                versionNumber = 2,
                statisticsAt = "2026-05-02T10:00:00+08:00",
            )
            setCurrentVersion(driver, mainLedger, "tx-versioned", versionId("tx-versioned", 2))
            assertEquals(setOf(LocalDate(2026, 5, 2)), queryDates(adapter, mainLedger, 2026))
        }
    }

    @Test
    fun yearPresenceIsIsolatedByLedger() {
        withDatabase { driver, adapter ->
            insertSingleVersion(driver, mainLedger, "tx-main", "2026-07-01T12:00:00+08:00")
            insertSingleVersion(driver, otherLedger, "tx-other", "2026-07-02T12:00:00+08:00")
            assertEquals(setOf(LocalDate(2026, 7, 1)), queryDates(adapter, mainLedger, 2026))
            assertEquals(setOf(LocalDate(2026, 7, 2)), queryDates(adapter, otherLedger, 2026))
        }
    }

    @Test
    fun missingNumericProjectionFailsLoudlyAsUnavailableNeverAsAnEmptyYear() {
        withDatabase { driver, adapter ->
            insertSingleVersion(driver, mainLedger, "tx-good", "2026-08-01T12:00:00+08:00")
            insertTransaction(driver, mainLedger, "tx-bad-projection", "EXPENSE", null)
            insertVersion(
                driver,
                mainLedger,
                "tx-bad-projection",
                versionNumber = 1,
                statisticsAt = "2026-08-02T12:00:00+08:00",
                epochNanosOverride = null,
            )
            setCurrentVersion(driver, mainLedger, "tx-bad-projection", versionId("tx-bad-projection", 1))

            assertFailsWith<IllegalStateException> {
                adapter.loadEffectiveStatisticsNanosInWindow(
                    ledgerId = mainLedger,
                    startEpochNanosInclusive = P806Periods.localDayStartEpochNanos(LocalDate(2026, 1, 1)),
                    endExclusiveEpochNanos = P806Periods.localDayStartEpochNanos(LocalDate(2027, 1, 1)),
                )
            }
            assertEquals(
                YearPresenceResult.Unavailable,
                QueryYearActiveDays(adapter, mainLedger).query(2026),
            )
        }
    }

    private fun queryDates(
        adapter: SqlDelightLedgerCurrentStateReadAdapter,
        ledgerId: LedgerId,
        year: Int,
    ): Set<LocalDate> =
        assertIs<YearPresenceResult.Success>(
            QueryYearActiveDays(adapter, ledgerId).query(year),
        ).presence.dates

    private fun insertSingleVersion(
        driver: SqlDriver,
        ledgerId: LedgerId,
        id: String,
        statisticsAt: String,
    ) {
        insertTransaction(driver, ledgerId, id, "EXPENSE", null)
        insertVersion(driver, ledgerId, id, versionNumber = 1, statisticsAt = statisticsAt)
        setCurrentVersion(driver, ledgerId, id, versionId(id, 1))
    }

    private fun insertSingleVersionThroughProductionProjection(
        driver: SqlDriver,
        database: LedgerDatabase,
        ledgerId: LedgerId,
        id: String,
        statisticsAt: String,
    ) {
        insertTransaction(driver, ledgerId, id, "EXPENSE", null)
        val version = versionId(id, 1)
        val postingSet = "ps-$version"
        exec(driver, "INSERT INTO posting_set (posting_set_id, ledger_id) VALUES ('$postingSet', '${ledgerId.value}')")
        database.ledgerQueries.insertTransactionVersion(
            version_id = version,
            transaction_id = id,
            ledger_id = ledgerId.value,
            version_number = 1L,
            posting_set_id = postingSet,
            occurred_at = statisticsAt,
            statistics_at = statisticsAt,
            effective_at = statisticsAt,
            note = null,
        )
        setCurrentVersion(driver, ledgerId, id, version)
    }

    private fun insertTransaction(
        driver: SqlDriver,
        ledgerId: LedgerId,
        id: String,
        kind: String,
        canonicalKind: String?,
    ) {
        val canonical = canonicalKind?.let(::literal) ?: "NULL"
        exec(
            driver,
            "INSERT INTO ledger_transaction (transaction_id, ledger_id, kind, canonical_kind) " +
                "VALUES ('$id', '${ledgerId.value}', '$kind', $canonical)",
        )
    }

    private fun insertVersion(
        driver: SqlDriver,
        ledgerId: LedgerId,
        id: String,
        versionNumber: Int,
        statisticsAt: String,
        postings: List<Pair<String, Long>> = emptyList(),
        epochNanosOverride: Long? = epochNanos(statisticsAt),
    ) {
        val version = versionId(id, versionNumber)
        val postingSet = "ps-$version"
        val ledger = ledgerId.value
        exec(driver, "INSERT INTO posting_set (posting_set_id, ledger_id) VALUES ('$postingSet', '$ledger')")
        val epoch = epochNanosOverride?.toString() ?: "NULL"
        exec(
            driver,
            "INSERT INTO transaction_version (version_id, transaction_id, ledger_id, version_number, " +
                "posting_set_id, occurred_at, statistics_at, effective_at, note, statistics_at_epoch_nanos) " +
                "VALUES ('$version', '$id', '$ledger', $versionNumber, '$postingSet', '$statisticsAt', " +
                "'$statisticsAt', '$statisticsAt', '', $epoch)",
        )
        postings.forEachIndexed { index, (accountId, amount) ->
            exec(
                driver,
                "INSERT INTO posting (posting_id, posting_set_id, ledger_id, posting_index, account_id, " +
                    "amount_minor, currency_code, currency_precision) VALUES " +
                    "('p$index-$version', '$postingSet', '$ledger', $index, '$accountId', $amount, 'CNY', 2)",
            )
        }
    }

    private fun setCurrentVersion(
        driver: SqlDriver,
        ledgerId: LedgerId,
        id: String,
        version: String,
    ) {
        exec(
            driver,
            "INSERT INTO ledger_transaction_current_version (transaction_id, ledger_id, current_version_id) " +
                "VALUES ('$id', '${ledgerId.value}', '$version')",
        )
    }

    private fun insertVoidFact(
        driver: SqlDriver,
        ledgerId: LedgerId,
        transactionId: String,
        sequence: Long,
        factKind: String,
    ) {
        val ledger = ledgerId.value
        val requestId = "req-$transactionId-$sequence"
        val factId = "fact-$transactionId-$sequence"
        exec(
            driver,
            "INSERT INTO transaction_void_request (ledger_id, request_id, transaction_id, fact_kind, " +
                "reason_code, reason_note, confirmation_marker) VALUES ('$ledger', '$requestId', " +
                "'$transactionId', '$factKind', 'other', NULL, 'explicit_manual_save')",
        )
        exec(
            driver,
            "INSERT INTO transaction_void_fact (ledger_id, transaction_id, sequence, fact_id, fact_kind, " +
                "reason_code, reason_note, request_id, confirmation_id, created_at) VALUES ('$ledger', " +
                "'$transactionId', $sequence, '$factId', '$factKind', 'other', NULL, '$requestId', " +
                "'conf-$transactionId-$sequence', '2026-05-01T00:00:00Z')",
        )
    }

    private fun versionId(
        transactionId: String,
        versionNumber: Int,
    ): String = "v-$transactionId-$versionNumber"

    private fun epochNanos(statisticsAt: String): Long {
        val instant = Instant.parse(statisticsAt)
        return instant.epochSeconds * 1_000_000_000L + instant.nanosecondsOfSecond.toLong()
    }

    private fun literal(value: String): String = "'${value.replace("'", "''")}'"

    private fun withDatabase(
        block: (SqlDriver, SqlDelightLedgerCurrentStateReadAdapter) -> Unit,
    ) {
        withDatabaseAndLedger { driver, _, adapter -> block(driver, adapter) }
    }

    private fun withDatabaseAndLedger(
        block: (SqlDriver, LedgerDatabase, SqlDelightLedgerCurrentStateReadAdapter) -> Unit,
    ) {
        val path: Path = Files.createTempFile("b10-year-presence-", ".db")
        Files.deleteIfExists(path)
        val driver = JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}")
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            block(driver, database, SqlDelightLedgerCurrentStateReadAdapter(database))
        } finally {
            driver.close()
            Files.deleteIfExists(path)
        }
    }

    private fun exec(
        driver: SqlDriver,
        sql: String,
    ) {
        driver.execute(null, sql, 0)
    }
}
