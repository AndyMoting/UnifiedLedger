package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-376 batch 3A data evidence: the HIG supporting reads.
 *
 * The chains are seeded directly on the real SQLite schema (the D372 session-undo fixture
 * precedent), so the assertions exercise the actual named queries, joins and constraints rather
 * than a projection re-implementation.
 */
class D376Batch3StoreTest {
    private val ledgerId = LedgerId("ledger-b3")
    private val inputRef = "session-b3"

    private fun newDatabase(): LedgerDatabase {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LedgerDatabase.Schema.create(driver)
        return LedgerDatabase(driver)
    }

    @Test
    fun latestImportedStatisticsMonthIsTheLatestEffectiveImportInShanghai() {
        val database = newDatabase()
        // An import created at 2026-07-31T16:30Z is already 2026-08-01 00:30 in Asia/Shanghai.
        seedImportCreatedTransaction(database, "august", "2026-07-31T16:30:00Z")
        seedImportCreatedTransaction(database, "september", "2026-09-15T00:00:00Z")
        // A newer import whose transaction was voided must not win.
        seedImportCreatedTransaction(database, "voided", "2026-10-15T00:00:00Z", voided = true)
        // A newer MANUAL transaction has no import confirmation at all.
        seedTransaction(database, "manual", "2026-11-15T00:00:00Z")

        val store = SqlDelightImportPreviewStore(database)
        assertEquals("2026-09", store.latestImportedStatisticsMonth(ledgerId))
    }

    @Test
    fun latestImportedStatisticsMonthIsNullWithoutAnEffectiveImport() {
        val database = newDatabase()
        seedTransaction(database, "manual-only", "2026-11-15T00:00:00Z")
        seedImportCreatedTransaction(database, "voided-only", "2026-10-15T00:00:00Z", voided = true)

        val store = SqlDelightImportPreviewStore(database)
        assertNull(store.latestImportedStatisticsMonth(ledgerId))
        assertNull(store.latestImportedStatisticsMonth(LedgerId("ledger-with-nothing")))
    }

    @Test
    fun candidateIdSetReadChunksMoreThanOneThousandFiveHundredIds() {
        val database = newDatabase()
        val ids = (0 until 1_501).map { index -> "candidate-chunk-%04d".format(index) }
        database.transaction {
            ids.forEachIndexed { index, candidateId ->
                seedSessionSource(
                    database = database,
                    inputRef = "chunk-session",
                    ordinal = index,
                    sourceId = "source-chunk-$index",
                    candidateId = candidateId,
                    candidateKind = "ordinary_flow",
                )
            }
        }

        val rows =
            SqlDelightImportReviewReadAdapter(database)
                .loadImportReviewRowsForCandidateIds(ledgerId, ids.shuffled(kotlin.random.Random(7)))

        assertEquals(ids.size, rows.size, "every requested candidate must read back exactly once")
        assertEquals(ids.toSet(), rows.map { it.candidateId.value }.toSet())
        assertEquals(
            ids.sorted(),
            rows.map { it.candidateId.value },
            "the chunked read keeps the single query's candidate-major order",
        )
    }

    @Test
    fun onlyExpenseAndIncomePageFiltersBeforeTheLimitAndPagesCleanly() {
        val database = newDatabase()
        val kinds =
            listOf(
                "transfer_flow",
                "ordinary_flow",
                "credit_repayment",
                "credit_expense",
                "mixed_payment",
                "transfer_flow_missing_leg",
                "transfer_flow",
                "ordinary_flow",
            )
        database.transaction {
            kinds.forEachIndexed { index, kind ->
                seedSessionSource(
                    database = database,
                    inputRef = inputRef,
                    ordinal = index,
                    sourceId = "source-$index",
                    candidateId = "candidate-%03d".format(index),
                    candidateKind = kind,
                )
            }
        }
        val adapter = SqlDelightImportReviewReadAdapter(database)

        // Control: the unfiltered page starts with the two excluded transfer rows.
        val unfiltered = adapter.loadImportReviewRowsForSessionPage(ledgerId, inputRef, pageSize = 2, afterCandidateId = null)
        assertEquals(listOf("transfer_flow", "ordinary_flow"), unfiltered.rows.map { it.candidateKind })

        val first = adapter.loadImportReviewRowsForSessionPageByFilter(ledgerId, inputRef, 2, null, onlyExpenseAndIncome = true)
        assertEquals(listOf("ordinary_flow", "credit_expense"), first.rows.map { it.candidateKind })
        assertTrue(first.nextAfterCandidateId != null)

        val second =
            adapter.loadImportReviewRowsForSessionPageByFilter(
                ledgerId,
                inputRef,
                2,
                first.nextAfterCandidateId,
                onlyExpenseAndIncome = true,
            )
        assertEquals(listOf("transfer_flow_missing_leg", "ordinary_flow"), second.rows.map { it.candidateKind })

        val third =
            adapter.loadImportReviewRowsForSessionPageByFilter(
                ledgerId,
                inputRef,
                2,
                second.nextAfterCandidateId,
                onlyExpenseAndIncome = true,
            )
        assertEquals(emptyList(), third.rows)
        assertNull(third.nextAfterCandidateId, "the filtered keyset is exhausted after the included rows")

        // The claim surface is unchanged: the exact three excluded kinds never appear, while the
        // three included kinds (ordinary income/expense, credit expense and missing-leg ordinary)
        // are all present.
        val all =
            generateSequence(first) { page ->
                page.nextAfterCandidateId?.let { cursor ->
                    adapter.loadImportReviewRowsForSessionPageByFilter(ledgerId, inputRef, 2, cursor, onlyExpenseAndIncome = true)
                }
            }.flatMap { it.rows.asSequence() }.toList()
        assertEquals(4, all.size)
        assertEquals(setOf("ordinary_flow", "credit_expense", "transfer_flow_missing_leg"), all.map { it.candidateKind }.toSet())
    }

    // ---- fixtures ----

    private fun seedSessionSource(
        database: LedgerDatabase,
        inputRef: String,
        ordinal: Int,
        sourceId: String,
        candidateId: String,
        candidateKind: String,
    ) {
        val intakeRequestId = "intake-$inputRef-$ordinal"
        database.ledgerQueries.claimImportRequest(ledgerId.value, intakeRequestId, "intake")
        database.ledgerQueries.insertImportSourceRecord(
            ledgerId.value,
            sourceId,
            intakeRequestId,
            inputRef,
            ordinal.toLong(),
            "ordinary_flow_source",
            "hash-$sourceId",
            1L,
            "valid_complete",
            1_000L,
            "CNY",
            2L,
            "2026-09-15T00:00:00Z",
            "out",
            "SETTLED",
            "SETTLED",
            "legacy-settled-v1",
            1L,
            "2026-09-15T00:00:00Z",
            null,
            null,
            null,
            null,
            null,
        )
        database.ledgerQueries.insertImportCandidate(
            ledgerId.value,
            candidateId,
            sourceId,
            candidateKind,
            "1.00",
            "ordinary_flow_source",
            1L,
        )
        database.ledgerQueries.insertImportStatusHistory(
            ledgerId.value,
            candidateId,
            1L,
            "status-$candidateId-1",
            "pending_confirmation",
            intakeRequestId,
            "creation",
        )
    }

    private fun seedTransaction(
        database: LedgerDatabase,
        suffix: String,
        statisticsAt: String,
    ) {
        val transactionId = "transaction-$suffix"
        database.ledgerQueries.insertTransaction(transactionId, ledgerId.value, "EXPENSE")
        database.ledgerQueries.insertPostingSet("set-$suffix", ledgerId.value)
        database.ledgerQueries.insertTransactionVersion(
            "version-$suffix",
            transactionId,
            ledgerId.value,
            1L,
            "set-$suffix",
            statisticsAt,
            statisticsAt,
            statisticsAt,
            "seed",
        )
        database.ledgerQueries.insertTransactionCurrentVersion(transactionId, ledgerId.value, "version-$suffix")
    }

    private fun seedImportCreatedTransaction(
        database: LedgerDatabase,
        suffix: String,
        statisticsAt: String,
        voided: Boolean = false,
    ) {
        val transactionId = "transaction-$suffix"
        val intakeRequestId = "intake-$suffix"
        val confirmRequestId = "confirm-$suffix"
        val sourceId = "source-$suffix"
        val candidateId = "candidate-$suffix"
        val pendingStatusId = "status-$suffix-1"
        val confirmedStatusId = "status-$suffix-2"

        seedTransaction(database, suffix, statisticsAt)
        database.ledgerQueries.claimImportRequest(ledgerId.value, intakeRequestId, "intake")
        database.ledgerQueries.insertImportSourceRecord(
            ledgerId.value,
            sourceId,
            intakeRequestId,
            "$inputRef-$suffix",
            0L,
            "ordinary_flow_source",
            "hash-$sourceId",
            1L,
            "valid_complete",
            1_000L,
            "CNY",
            2L,
            statisticsAt,
            "out",
            "SETTLED",
            "SETTLED",
            "legacy-settled-v1",
            1L,
            statisticsAt,
            null,
            null,
            null,
            null,
            null,
        )
        database.ledgerQueries.insertImportCandidate(
            ledgerId.value,
            candidateId,
            sourceId,
            "ordinary_flow",
            "1.00",
            "ordinary_flow_source",
            1L,
        )
        database.ledgerQueries.insertImportStatusHistory(
            ledgerId.value,
            candidateId,
            1L,
            pendingStatusId,
            "pending_confirmation",
            intakeRequestId,
            "creation",
        )
        database.ledgerQueries.claimImportRequest(ledgerId.value, confirmRequestId, "confirm_candidate")
        database.ledgerQueries.insertImportStatusHistory(
            ledgerId.value,
            candidateId,
            2L,
            confirmedStatusId,
            "confirmed",
            confirmRequestId,
            "creation",
        )
        database.ledgerQueries.insertImportConfirmation(
            ledgerId.value,
            "confirmation-$suffix",
            confirmRequestId,
            candidateId,
            confirmedStatusId,
            transactionId,
            "creation",
            statisticsAt,
        )
        if (voided) {
            val voidRequestId = "void-request-$suffix"
            database.ledgerQueries.claimTransactionVoidRequest(
                ledgerId.value,
                voidRequestId,
                transactionId,
                "void",
                "mis_entered",
                "seed void",
                "explicit_manual_save",
            )
            database.ledgerQueries.insertTransactionVoidFact(
                ledgerId.value,
                transactionId,
                1L,
                "void-fact-$suffix",
                "void",
                "mis_entered",
                "seed void",
                voidRequestId,
                "void-confirmation-$suffix",
                statisticsAt,
            )
            database.ledgerQueries.insertTransactionVoidReceipt(
                ledgerId.value,
                voidRequestId,
                "void-confirmation-$suffix",
                transactionId,
                "void-fact-$suffix",
                "void",
            )
        }
    }
}
