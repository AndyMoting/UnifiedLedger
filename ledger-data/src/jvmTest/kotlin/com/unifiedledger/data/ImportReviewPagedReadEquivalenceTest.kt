package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateIntakeIds
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeIdSource
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRequest
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.ReviewImportDuplicateCandidate
import com.unifiedledger.data.db.ImportReviewRowsForLedger
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P7-04 OOM fix (design spec 2026-09-21 v0.2, D-168): the candidate-boundary keyset-paged list
 * read (`importReviewRowsForLedgerPage`) must fold to exactly the whole-ledger read it replaces.
 * The reference implementation below reconstructs the pre-fix read shape from the still-present
 * whole-ledger query `importReviewRowsForLedger` and the same blocking-first fold the adapter
 * uses (the fold itself is covered by ImportReviewTargetedReadEquivalenceTest; this suite tests
 * the paging boundary, not the fold). Everything runs on the real spine write path
 * (ExecuteImportIntake) over IN_MEMORY JDBC; every id, amount and instant is anonymous synthetic.
 *
 * The stable acceptance IDs (spec section 7) map to the tests as:
 *  - P704OOM-T-BATCH-01      batchVsWholeLedgerFullEquivalence (small pageSize forces multi-batch)
 *  - P704OOM-T-BATCH-01a     multiDuplicateGroupFoldsAcrossEveryPageBoundary (sub-item of BATCH-01,
 *                            plan section 10.1 "new tasks use a sub-item ID plus an ordinal")
 *  - P704OOM-T-BATCH-01b     blockingFirstFoldPicksTheStrengthMinimum (sub-item of BATCH-01: the
 *                            in-batch reduction direction, three distinct statuses in one group)
 *  - P704OOM-T-BATCH-01c     pagedReadEmitsEachCandidateRowsContiguously (sub-item of BATCH-01:
 *                            asserts the query premise the run-walking fold relies on)
 *  - P704OOM-T-PARAM-01a     frozenDefaultPageSizeIsTenThousandCandidates (sub-item of PARAM-01:
 *                            the default remains 10,000 candidates, so D-230 J8 stays untriggered)
 *  - P704OOM-T-BOUNDARY-01   pageBoundaryCandidateCompleteness
 *  - P704OOM-T-PARAM-01      pageSizeEndpoints
 *  - P704OOM-T-TAIL-01       emptyLibraryAndFullTailTermination
 *  - P704OOM-T-G6-01         readFailurePropagatesWithoutPartialList
 *  - P704OOM-T-PAGESIZE-01   degeneratePageSizeRejectedBeforeAnyQuery
 *  - P704OOM-T-COLLATION-01  supplementaryPlaneIdProducesDuplicateNotSilentLoss
 *  - P704OOM-T-EMPTYID-01    emptyStringCandidateIdFailsLoud
 *  - P704OOM-T-NESTING-01    nestingInsideATransactionFailsLoudAndMapsToUnavailable
 *  - D-8-2ND-T-1..6          the bounded candidate-id-set read family (design spec §14, D-321):
 *                            boundedReadOfASingleIdEqualsTheWholeListReadsRowForThatId,
 *                            boundedReadOfAMultiIdSetEqualsTheWholeListReadFilteredInOrder,
 *                            boundedReadOfACandidateWithDuplicatesFoldsTheWholeRun,
 *                            boundedReadOfAnEmptyIdSetReturnsEmptyWithoutExecutingSql,
 *                            boundedReadCrossingSessionBoundariesStillReturnsTheRequestedRows,
 *                            boundedReadOfAnUnknownIdYieldsNothingAndTheUseCaseMapsFailuresToUnavailable
 */
class ImportReviewPagedReadEquivalenceTest {
    private val ledgerId = LedgerId("ledger-p704oom")

    /**
     * Allocates ids deterministically from the caller's candidate-id list: the k-th intake
     * takes the k-th candidate id and mints exactly the `requiredDuplicateIds` the store asks
     * for. This lets a test control candidate ids (hence the SQLite BINARY read order) without
     * pre-computing the spine's duplicate demand.
     */
    private class GeneratedIntakeIdSource(
        private val candidateIds: List<String>,
    ) : ImportIntakeIdSource {
        val calls = AtomicInteger(0)

        override fun next(requiredDuplicateIds: Int): ImportIntakeIds {
            val index = calls.getAndIncrement()
            require(index < candidateIds.size) { "intake id batch exhausted" }
            val candidateId = candidateIds[index]
            return ImportIntakeIds(
                sourceId = ImportSourceId("source-$candidateId"),
                evidenceId = ImportEvidenceId("evidence-$candidateId"),
                candidateId = ImportCandidateId(candidateId),
                statusHistoryId = ImportStatusHistoryId("status-$candidateId"),
                duplicateIds =
                    (0 until requiredDuplicateIds).map { duplicate ->
                        ImportDuplicateIntakeIds(
                            ImportDuplicateCandidateId("duplicate-$candidateId-$duplicate"),
                            ImportStatusHistoryId("duplicate-status-$candidateId-$duplicate"),
                        )
                    },
            )
        }
    }

    private fun settledRow(
        requestId: String,
        inputRef: String,
        amountMinor: Long,
    ) = ImportIntakeRequest(
        identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
        inputRef = inputRef,
        recordOrdinal = 0,
        recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
        facts =
            ImportSourceFacts(
                amountMinor,
                "CNY",
                2,
                "2026-09-01T12:30:00+08:00",
                "out",
                "settled",
                ImportFundingState.SETTLED,
                IMPORT_FUNDING_RULE_LEGACY_SETTLED,
                1,
            ),
        completeness = ImportCompleteness.VALID_COMPLETE,
        candidateGeneratedAt = "2026-09-22T08:00:00Z",
    )

    /**
     * Intakes one settled record per descriptor `(candidateId, amountMinor)`. Records sharing an
     * amount share their business tuple, so the k-th record of a tuple group mints k-1 duplicate
     * candidates (the spine's exact-tuple match) — this yields the mixed multi-candidate /
     * multi-duplicate / no-duplicate library the paging tests need.
     */
    private fun intake(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        descriptors: List<Pair<String, Long>>,
    ) {
        val store = SqlDelightImportSpineStore(database, driver)
        val ids = GeneratedIntakeIdSource(descriptors.map { it.first })
        val execute = ExecuteImportIntake(store, ids, ImportContentFingerprint())
        descriptors.forEachIndexed { index, (candidateId, amountMinor) ->
            assertIs<ImportIntakeResult.Accepted>(
                execute.execute(settledRow("request-$candidateId", "batch-p704-$index", amountMinor)),
                "intake of $candidateId must be accepted",
            )
        }
    }

    /**
     * The whole-ledger reference: `importReviewRowsForLedger` folded per candidate with the same
     * blocking-first shape the adapter uses. This is the pre-fix read semantics the paged read
     * must reproduce row for row.
     */
    private fun wholeLedgerReference(database: LedgerDatabase): List<ImportReviewRow> =
        database.ledgerQueries
            .importReviewRowsForLedger(ledgerId.value)
            .executeAsList()
            .groupBy { it.candidate_id }
            .map { (_, grouped) -> referenceRow(grouped.first(), grouped) }

    private fun referenceRow(
        first: ImportReviewRowsForLedger,
        grouped: List<ImportReviewRowsForLedger>,
    ): ImportReviewRow {
        val duplicateTokens =
            grouped
                .filter { it.duplicate_candidate_id != null }
                .mapNotNull { it.duplicate_latest_status }
        return ImportReviewRow(
            candidateId = ImportCandidateId(first.candidate_id),
            candidateKind = first.candidate_kind,
            sourceInputRef = first.input_ref,
            amountMinor = first.amount_minor,
            currencyCode = first.currency_code,
            currencyPrecision = first.currency_precision?.toInt(),
            occurredAt = first.occurred_at,
            directionToken = first.direction_token,
            statusToken = first.status_token,
            fundingState = ImportFundingState.valueOf(first.funding_state),
            completeness =
                when (first.completeness) {
                    "valid_complete" -> ImportCompleteness.VALID_COMPLETE
                    "valid_incomplete" -> ImportCompleteness.VALID_INCOMPLETE
                    else -> error("unknown completeness token: ${first.completeness}")
                },
            contentHash = first.content_hash,
            candidateStatus = requireNotNull(first.candidate_status),
            requiresConfirmation = first.requires_confirmation,
            confidence = first.confidence,
            duplicateStatus =
                duplicateTokens
                    .map { ImportDuplicateStatus.valueOf(it) }
                    .minByOrNull { foldPriority(it) },
            paymentProfileVariant = first.payment_profile_variant,
            paymentProfileAssetLegKindToken = first.payment_profile_asset_leg_kind_token,
            paymentProfileCreditLegKindToken = first.payment_profile_credit_leg_kind_token,
            // P8-01a i3a (spec section 2.7): the reference row mirrors the adapter's two new
            // columns; the paged read must reproduce them too, or this equivalence fails.
            evidenceId = first.evidence_id,
            usedForReconciliation = first.used_for_reconciliation,
            fundingRuleId = first.source_funding_rule_id,
        )
    }

    private fun foldPriority(status: ImportDuplicateStatus): Int =
        when (status) {
            ImportDuplicateStatus.CONFIRMED_DUPLICATE -> 0
            ImportDuplicateStatus.DEFERRED -> 1
            ImportDuplicateStatus.CONFIRMED_DISTINCT -> 2
            ImportDuplicateStatus.DISMISSED_LOOKALIKE -> 3
            ImportDuplicateStatus.REJECTED -> 4
        }

    /** Mixed library: a 3-record tuple group (two duplicates on the third), a 2-record group,
     * and one no-duplicate candidate — multi-candidate, multi-duplicate and no-duplicate in one. */
    private fun mixedDescriptors(prefix: String): List<Pair<String, Long>> =
        listOf(
            "$prefix-00" to 1_000L,
            "$prefix-01" to 1_000L,
            "$prefix-02" to 1_000L,
            "$prefix-03" to 2_000L,
            "$prefix-04" to 2_000L,
            "$prefix-05" to 3_000L,
        )

    /** Duplicate-heavy library for the page-size sweep: six records of ONE business tuple (the
     * last candidate carries five duplicates) plus two lone candidates. */
    private fun duplicateHeavyDescriptors(prefix: String): List<Pair<String, Long>> =
        listOf(
            "$prefix-00" to 1_000L,
            "$prefix-01" to 1_000L,
            "$prefix-02" to 1_000L,
            "$prefix-03" to 1_000L,
            "$prefix-04" to 1_000L,
            "$prefix-05" to 1_000L,
            "$prefix-06" to 2_000L,
            "$prefix-07" to 3_000L,
        )

    /** Reviews one duplicate candidate to the given decision through the real spine write path,
     * reading the expected comparison fingerprint from the row (never assumed). */
    private fun review(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        duplicateCandidateId: String,
        decision: ImportDuplicateStatus,
    ) {
        val fingerprint =
            driver
                .executeQuery(
                    null,
                    "SELECT comparison_fingerprint FROM import_duplicate_candidate WHERE candidate_id='$duplicateCandidateId'",
                    { cursor ->
                        cursor.next()
                        QueryResult.Value(requireNotNull(cursor.getString(0)))
                    },
                    0,
                ).value
        assertIs<ImportDuplicateReviewResult.Accepted>(
            ReviewImportDuplicateCandidate(SqlDelightImportSpineStore(database, driver)).execute(
                ImportDuplicateReviewRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("review-$duplicateCandidateId")),
                    candidateId = ImportDuplicateCandidateId(duplicateCandidateId),
                    expectedComparisonFingerprint = fingerprint,
                    decision = decision,
                    reasonToken = "duplicate",
                    reviewedAt = "2026-09-22T09:00:00+08:00",
                    reviewerReference = "p704oom-test",
                    generatedAt = "2026-09-22T09:00:00+08:00",
                    reviewId = ImportDuplicateReviewId("review-$duplicateCandidateId"),
                    historyId = ImportStatusHistoryId("review-history-$duplicateCandidateId"),
                ),
            ),
        )
    }

    /** The raw (candidate, duplicate) rows of one candidate, in query order. */
    private fun duplicateStatusTokens(
        database: LedgerDatabase,
        candidateId: String,
    ): List<String> =
        database.ledgerQueries
            .importReviewRowsForLedger(ledgerId.value)
            .executeAsList()
            .filter { it.candidate_id == candidateId && it.duplicate_candidate_id != null }
            .mapNotNull { it.duplicate_latest_status }

    private fun withMixedLibrary(block: (LedgerDatabase) -> Unit) {
        withMixedLibraryDriver { database, _ -> block(database) }
    }

    /**
     * The [withMixedLibrary] fixture with its driver exposed, so a test can stage a stored state
     * the normal write path refuses (the ordinal vector below tampers with a guarded table).
     */
    private fun withMixedLibraryDriver(block: (LedgerDatabase, JdbcSqliteDriver) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, mixedDescriptors("p704"))
            block(database, driver)
        } finally {
            driver.close()
        }
    }

    @Test
    fun batchVsWholeLedgerFullEquivalence() {
        // P704OOM-T-BATCH-01: pageSize=2 forces the multi-batch path over 6 candidates whose
        // duplicate counts differ; the paged fold must equal the whole-ledger fold row for row
        // (candidate fields, folded duplicate verdict, payment profile columns — full equality).
        withMixedLibrary { database ->
            val reference = wholeLedgerReference(database)
            assertEquals(6, reference.size, "fixture must yield one folded row per candidate")
            // The 3-record tuple group's last candidate folds two duplicates to DEFERRED; the
            // lone candidate folds to null. The paged read must reproduce both.
            assertEquals(ImportDuplicateStatus.DEFERRED, reference.first { it.candidateId.value == "p704-02" }.duplicateStatus)
            assertEquals(null, reference.first { it.candidateId.value == "p704-05" }.duplicateStatus)
            val paged = SqlDelightImportReviewReadAdapter(database, pageSize = 2).loadImportReviewRows(ledgerId)
            assertEquals(reference, paged)
        }
    }

    @Test
    fun thePublicPagedReadReproducesTheWholeListPageByPage() {
        // A-PERF (D-293): the PUBLIC page API must be a delivery change, not a semantics change.
        // Walking it at pageSize = 2 (the multi-batch path) has to reproduce the whole-list read
        // row for row, in the same order, and report exhaustion exactly once.
        withMixedLibrary { database ->
            val reference = wholeLedgerReference(database)
            assertEquals(6, reference.size, "fixture must yield one folded row per candidate")
            val reader = SqlDelightImportReviewReadAdapter(database, pageSize = 2)

            val collected = mutableListOf<ImportReviewRow>()
            var cursor: String? = null
            var pages = 0
            while (true) {
                val page = reader.loadImportReviewPage(ledgerId, pageSize = 2, afterCandidateId = cursor)
                pages++
                collected += page.rows
                cursor = page.nextAfterCandidateId ?: break
                assertTrue(pages < 20, "the cursor must advance; an endless loop means a stuck cursor")
            }
            assertEquals(reference, collected, "page-by-page concatenation must equal the whole-list read")
            // 6 candidates at pageSize 2: three full pages, then ONE empty page that reports
            // exhaustion. A keyset cursor cannot know it reached the end without the read that
            // finds nothing, so the empty terminal page is the contract, not an anomaly.
            assertEquals(4, pages, "three full pages plus the terminal empty page")
        }
    }

    @Test
    fun ledgerPageCursorUsesFoldedCandidateCountNotRawRowCount() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, duplicateHeavyDescriptors("cursor"))
            val reader = SqlDelightImportReviewReadAdapter(database, pageSize = 5)

            val first = reader.loadImportReviewPage(ledgerId, pageSize = 5, afterCandidateId = null)
            assertEquals(5, first.rows.size)
            assertTrue(first.nextAfterCandidateId != null)

            val second =
                reader.loadImportReviewPage(
                    ledgerId,
                    pageSize = 5,
                    afterCandidateId = first.nextAfterCandidateId,
                )
            // Three remaining candidates, one of which folds six raw projection rows: the raw
            // batch has 8 rows (> pageSize) while the folded candidate count is only 3.
            assertEquals(3, second.rows.size)
            assertNull(
                second.nextAfterCandidateId,
                "the keyset end is a folded-candidate-count decision, never the raw row count",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun multiDuplicateGroupFoldsAcrossEveryPageBoundary() {
        // P704OOM-T-BATCH-01a (sub-item of BATCH-01): a duplicate-heavy library — six records of
        // ONE business tuple, so the last candidate carries five duplicate rows — read at
        // pageSize = 1, 2, 3 and 4. Each run must equal the whole-ledger reference row for row, so
        // a fold that lost or merged a group fails here rather than in production. Note the bound:
        // `LIMIT :page_size` counts CANDIDATES, so one candidate's duplicate rows can never be
        // split across two batches; what these page sizes actually exercise is a multi-row run
        // sitting on each batch boundary, not a split run.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, duplicateHeavyDescriptors("sweep"))
            val reference = wholeLedgerReference(database)
            assertEquals(8, reference.size, "fixture must yield one folded row per candidate")
            // Five duplicates on the tuple's last candidate: the whole-ledger fold input.
            assertEquals(5, duplicateStatusTokens(database, "sweep-05").size)
            assertEquals(ImportDuplicateStatus.DEFERRED, reference.first { it.candidateId.value == "sweep-05" }.duplicateStatus)
            for (pageSize in listOf(1L, 2L, 3L, 4L)) {
                assertEquals(
                    reference,
                    SqlDelightImportReviewReadAdapter(database, pageSize = pageSize).loadImportReviewRows(ledgerId),
                    "pageSize=$pageSize must fold to the whole-ledger result",
                )
            }
        } finally {
            driver.close()
        }
    }

    @Test
    fun blockingFirstFoldPicksTheStrengthMinimum() {
        // P704OOM-T-BATCH-01b (sub-item of BATCH-01): the fold is a MINIMUM over the frozen
        // blocking-first priority order, and the winning token is deliberately NOT the first row
        // of the group. Four records of one tuple give the last candidate three duplicates; they
        // are reviewed to REJECTED (first in duplicate-id order), DISMISSED_LOOKALIKE, then
        // CONFIRMED_DUPLICATE (last). The folded verdict must be CONFIRMED_DUPLICATE on BOTH the
        // whole-ledger reference and the paged read — an implementation that kept `first()`
        // (or that folded in the wrong direction) reads REJECTED / DISMISSED_LOOKALIKE here.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(
                database,
                driver,
                listOf("fold-00" to 1_000L, "fold-01" to 1_000L, "fold-02" to 1_000L, "fold-03" to 1_000L),
            )
            review(database, driver, "duplicate-fold-03-0", ImportDuplicateStatus.REJECTED)
            review(database, driver, "duplicate-fold-03-1", ImportDuplicateStatus.DISMISSED_LOOKALIKE)
            review(database, driver, "duplicate-fold-03-2", ImportDuplicateStatus.CONFIRMED_DUPLICATE)
            // The group's query order starts at the WEAKEST token, so first() is the wrong answer.
            assertEquals(
                listOf("REJECTED", "DISMISSED_LOOKALIKE", "CONFIRMED_DUPLICATE"),
                duplicateStatusTokens(database, "fold-03"),
            )
            val reference = wholeLedgerReference(database)
            assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, reference.first { it.candidateId.value == "fold-03" }.duplicateStatus)
            for (pageSize in listOf(1L, 3L)) {
                assertEquals(
                    reference,
                    SqlDelightImportReviewReadAdapter(database, pageSize = pageSize).loadImportReviewRows(ledgerId),
                    "pageSize=$pageSize must fold the group to its blocking-first minimum",
                )
            }
        } finally {
            driver.close()
        }
    }

    @Test
    fun pagedReadEmitsEachCandidateRowsContiguously() {
        // P704OOM-T-BATCH-01c (sub-item of BATCH-01): the run-walking fold assumes each
        // candidate's rows are ADJACENT in the batch — the old `groupBy { it.candidate_id }` was
        // indifferent to row spacing, so this premise is now load-bearing for fold correctness.
        // It holds because the query orders by candidate_id and the candidate-boundary IN
        // subquery admits candidates whole (ACC-SORT-01, spec section 3 item 1). This test asserts
        // two things on this multi-row-per-candidate library: (1) the query premise itself — each
        // candidate's rows form one unbroken run at several page sizes — and (2) that the
        // adapter's fold still equals the whole-ledger reference, so the run merge dropping or
        // splitting a group is caught here. The blocking-first fold DIRECTION is pinned by
        // P704OOM-T-BATCH-01b instead (this fixture's duplicates are uniformly DEFERRED, so a
        // direction change would not alter its output).
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, duplicateHeavyDescriptors("adj"))
            val allRows =
                database.ledgerQueries
                    .importReviewRowsForLedger(ledgerId.value)
                    .executeAsList()
            // Non-vacuity: some candidate must carry more than one row, otherwise a contiguity
            // assertion would pass trivially. Read from the rows, not from a guessed fixture shape
            // (the spine's duplicate minting is not re-derived here — only the ordering premise).
            val distinctCandidates = allRows.map { it.candidate_id }.distinct().size
            assertTrue(
                allRows.size > distinctCandidates,
                "fixture must contain at least one multi-row candidate for the contiguity check to be meaningful",
            )
            // Rows arrive already in candidate order (the ORDER BY premise).
            assertEquals(
                allRows.map { it.candidate_id },
                allRows.map { it.candidate_id }.sorted(),
                "rows must already arrive in candidate order",
            )

            // The premise the run-walking fold depends on: each candidate's rows form ONE
            // unbroken run. Count run starts in the whole-ledger row order and require it to
            // equal the distinct-candidate count.
            fun runStarts(ids: List<String>): Int = ids.foldIndexed(0) { index, acc, id -> if (index == 0 || id != ids[index - 1]) acc + 1 else acc }
            assertEquals(
                distinctCandidates,
                runStarts(allRows.map { it.candidate_id }),
                "whole-ledger rows: one unbroken run per candidate",
            )

            for (pageSize in listOf(1L, 2L, 3L, 100L)) {
                val pagedRows = mutableListOf<String>()
                var afterCandidateId = ""
                while (true) {
                    val batch =
                        database.ledgerQueries
                            .importReviewRowsForLedgerPage(ledgerId.value, ledgerId.value, afterCandidateId, pageSize)
                            .executeAsList()
                    pagedRows += batch.map { it.candidate_id }
                    if (batch.size.toLong() < pageSize) break
                    afterCandidateId = batch.maxOf { it.candidate_id }
                }
                val runs = mutableListOf<String>()
                for (id in pagedRows) {
                    if (runs.lastOrNull() != id) runs.add(id)
                }
                assertEquals(
                    distinctCandidates,
                    runs.size,
                    "pageSize=$pageSize: each candidate's rows must be contiguous, so run count == candidate count",
                )
                assertEquals(runs, runs.distinct(), "pageSize=$pageSize: no candidate run may repeat after another candidate")
                // End-to-end on the SAME fixture: the adapter's run-walking fold must reproduce the
                // whole-ledger reference at every page size, so this test also goes red if the fold
                // (not just the query premise) regresses on this multi-row-per-candidate library.
                assertEquals(
                    wholeLedgerReference(database),
                    SqlDelightImportReviewReadAdapter(database, pageSize = pageSize).loadImportReviewRows(ledgerId),
                    "pageSize=$pageSize: the adapter fold must equal the whole-ledger reference",
                )
            }
        } finally {
            driver.close()
        }
    }

    @Test
    fun frozenDefaultPageSizeIsTenThousandCandidates() {
        // P704OOM-T-PARAM-01a (sub-item of PARAM-01): the candidate-per-batch default stays
        // 10,000. This batch does NOT retune the batch size, so the BEGIN IMMEDIATE hold window
        // is unchanged and the connection-hold instrumentation prerequisite (D-230 J7) is not
        // triggered; D-230 J8 (tuning effect) therefore stays deferred to a device evidence
        // batch. Changing this constant is the one-line act that would trigger both D-230 J7 and
        // D-230 J8 — the assertion is here so that act cannot happen silently.
        assertEquals(10_000L, IMPORT_REVIEW_ROWS_PAGE_SIZE, "the frozen default page size must not be retuned in this batch")
        // The DEFAULT must be pinned as well as the constant: changing `pageSize: Long =
        // IMPORT_REVIEW_ROWS_PAGE_SIZE` to another literal would keep both the constant assertion
        // and the default-constructed equivalence check below green, while silently changing the
        // batch count and therefore the BEGIN IMMEDIATE hold window that D-230 J7 governs.
        withMixedLibrary { database ->
            assertEquals(
                10_000L,
                SqlDelightImportReviewReadAdapter(database).pageSize,
                "the constructor default must remain the frozen 10,000-candidate batch size",
            )
        }
        // The default-constructed adapter must still be valid and equivalent: a default of 0 or a
        // negative value would be rejected by the pageSize >= 1 guard before any query.
        withMixedLibrary { database ->
            assertEquals(
                wholeLedgerReference(database),
                SqlDelightImportReviewReadAdapter(database).loadImportReviewRows(ledgerId),
            )
        }
    }

    @Test
    fun pageBoundaryCandidateCompleteness() {
        // P704OOM-T-BOUNDARY-01: pageSize+1 candidates (a boundary candidate beyond the first
        // page) and an exact multiple of pageSize. The boundary candidate's duplicate rows must
        // all land in one batch, so the fold equals the whole-ledger reference in both shapes.
        val pageSize = 3L
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(
                database,
                driver,
                listOf(
                    "boundary-00" to 1_000L,
                    "boundary-01" to 1_000L,
                    "boundary-02" to 1_000L,
                    "boundary-03" to 1_000L,
                ),
            )
            val reference = wholeLedgerReference(database)
            assertEquals(4, reference.size)
            // The last candidate carries three duplicates (four-record tuple group); its fold
            // must survive the page boundary at pageSize=3.
            assertEquals(ImportDuplicateStatus.DEFERRED, reference.last().duplicateStatus)
            assertEquals(
                reference,
                SqlDelightImportReviewReadAdapter(database, pageSize = pageSize).loadImportReviewRows(ledgerId),
            )
            // Exactly two full pages: the tail is exactly full and must still terminate.
            assertEquals(
                reference,
                SqlDelightImportReviewReadAdapter(database, pageSize = 2).loadImportReviewRows(ledgerId),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun pageSizeEndpoints() {
        // P704OOM-T-PARAM-01: pageSize=1 (one candidate per batch) and pageSize=whole library
        // (a single batch, degenerating to the pre-fix whole-ledger read) both equal the reference.
        withMixedLibrary { database ->
            val reference = wholeLedgerReference(database)
            assertEquals(reference, SqlDelightImportReviewReadAdapter(database, pageSize = 1).loadImportReviewRows(ledgerId))
            assertEquals(reference, SqlDelightImportReviewReadAdapter(database, pageSize = reference.size.toLong()).loadImportReviewRows(ledgerId))
            assertEquals(reference, SqlDelightImportReviewReadAdapter(database, pageSize = 1_000).loadImportReviewRows(ledgerId))
        }
    }

    @Test
    fun emptyLibraryAndFullTailTermination() {
        // P704OOM-T-TAIL-01: an empty library reads as an empty list; a candidate count that is
        // an exact multiple of pageSize terminates on the full tail batch (the invariant is
        // batch.size < pageSize, so a full tail simply runs one more empty batch and stops).
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            assertEquals(emptyList(), SqlDelightImportReviewReadAdapter(database, pageSize = 2).loadImportReviewRows(ledgerId))
            intake(
                database,
                driver,
                listOf("tail-00" to 1_000L, "tail-01" to 1_000L, "tail-02" to 2_000L, "tail-03" to 2_000L),
            )
            val reference = wholeLedgerReference(database)
            assertEquals(4, reference.size)
            assertEquals(reference, SqlDelightImportReviewReadAdapter(database, pageSize = 2).loadImportReviewRows(ledgerId))
        } finally {
            driver.close()
        }
    }

    @Test
    fun readFailurePropagatesWithoutPartialList() {
        // P704OOM-T-G6-01: a failure while folding a LATER batch must fail the whole read (the
        // transaction rolls back and nothing is returned) rather than yielding a truncated list.
        // The fixture intakes one good candidate, then raw-inserts a second candidate whose
        // status history is absent (the schema guards UPDATE/DELETE but allows this INSERT),
        // so toImportReviewRow's requireNotNull(candidate_status) fires on the second batch.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, listOf("g6-00" to 1_000L))
            insertCandidateWithoutStatusHistory(driver, "g6-broken")
            val adapter = SqlDelightImportReviewReadAdapter(database, pageSize = 1)
            assertFailsWith<IllegalArgumentException> { adapter.loadImportReviewRows(ledgerId) }
            // The use-case boundary maps the same failure to the typed Unavailable (G6), never to
            // a partial or empty list.
            assertEquals(ImportReviewRowsResult.Unavailable, QueryImportReviewRows(adapter).query(ledgerId))
        } finally {
            driver.close()
        }
    }

    /** Raw-inserts a well-formed source + candidate with NO status-history row. */
    private fun insertCandidateWithoutStatusHistory(
        driver: JdbcSqliteDriver,
        candidateId: String,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('${ledgerId.value}', 'request-$candidateId', 'intake')",
            0,
        )
        driver.execute(
            null,
            """
            INSERT INTO import_source_record(
              ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind,
              content_hash, contract_version, completeness, amount_minor, currency_code,
              currency_precision, occurred_at, direction_token, status_token, funding_state,
              funding_rule_id, funding_rule_version, candidate_generated_at
            ) VALUES (
              '${ledgerId.value}', 'source-$candidateId', 'request-$candidateId', 'batch-$candidateId', 0,
              'ordinary_flow_source', 'sha256:anonymous', 1, 'valid_complete', 700, 'CNY', 2,
              '2026-09-01T12:30:00+08:00', 'out', 'settled', 'SETTLED', 'legacy-settled-v1', 1,
              '2026-09-22T08:00:00Z'
            )
            """.trimIndent(),
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                "VALUES ('${ledgerId.value}', '$candidateId', 'source-$candidateId', 'ordinary_flow', 'high', 'ordinary_flow_source', 1)",
            0,
        )
    }

    @Test
    fun degeneratePageSizeRejectedBeforeAnyQuery() {
        // P704OOM-T-PAGESIZE-01: pageSize=0 would send maxOf into NoSuchElementException on an
        // empty batch and a negative value would read as SQLite LIMIT unlimited; both are
        // rejected by require(pageSize >= 1) before any query runs.
        withMixedLibrary { database ->
            assertFailsWith<IllegalArgumentException> {
                SqlDelightImportReviewReadAdapter(database, pageSize = 0).loadImportReviewRows(ledgerId)
            }
            assertFailsWith<IllegalArgumentException> {
                SqlDelightImportReviewReadAdapter(database, pageSize = -1).loadImportReviewRows(ledgerId)
            }
        }
    }

    @Test
    fun supplementaryPlaneIdProducesDuplicateNotSilentLoss() {
        // P704OOM-T-COLLATION-01: the keyset advance uses Kotlin's UTF-16 code-unit order while
        // SQLite ORDER BY uses BINARY (UTF-8 byte) order. For supplementary-plane ids the two
        // disagree: U+FFFD sorts before U+1F600 in BINARY, but U+1F600 sorts before U+FFFD in
        // UTF-16. With pageSize=2 the batch's Kotlin maxOf picks U+FFFD, so the next batch
        // re-reads U+1F600 — the declared failure mode is a DUPLICATE candidate, not silent loss.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, listOf("\uFFFD" to 1_000L, "\uD83D\uDE00" to 2_000L))
            val reference = wholeLedgerReference(database)
            assertEquals(2, reference.size, "each id is unique, so the reference has two rows")
            val paged = SqlDelightImportReviewReadAdapter(database, pageSize = 2).loadImportReviewRows(ledgerId)
            assertEquals(3, paged.size, "the supplementary-plane divergence must surface as a duplicate candidate")
            assertEquals(
                2,
                paged.count { it.candidateId == ImportCandidateId("\uD83D\uDE00") },
                "U+1F600 is read twice; nothing is silently lost",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun emptyStringCandidateIdFailsLoud() {
        // P704OOM-T-EMPTYID-01: the keyset cursor starts at "" and advances with
        // `candidate_id > after`, so a candidate whose id is exactly "" would be permanently
        // skipped. The schema allows "" (NOT NULL only), so the adapter detects it and fails
        // loud rather than silently omitting the candidate (spec 2.2 point 4 / 6 item 4a).
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            intake(database, driver, listOf("emptyid-00" to 1_000L, "" to 2_000L))
            val adapter = SqlDelightImportReviewReadAdapter(database, pageSize = 2)
            assertFailsWith<IllegalStateException> { adapter.loadImportReviewRows(ledgerId) }
        } finally {
            driver.close()
        }
    }

    @Test
    fun nestingInsideATransactionFailsLoudAndMapsToUnavailable() {
        // P704OOM-T-NESTING-01: loadImportReviewRows is a non-nesting contract. Under
        // noEnclosing = true, calling it inside an existing transaction throws
        // IllegalStateException("Already in a transaction") rather than silently nesting; the
        // use-case boundary maps that to Unavailable. Both facts are pinned here.
        withMixedLibrary { database ->
            val adapter = SqlDelightImportReviewReadAdapter(database, pageSize = 2)
            assertFailsWith<IllegalStateException> {
                database.transactionWithResult { adapter.loadImportReviewRows(ledgerId) }
            }
            val mapped = database.transactionWithResult { QueryImportReviewRows(adapter).query(ledgerId) }
            assertTrue(mapped is ImportReviewRowsResult.Unavailable)
        }
    }

    // ------------------------------------------------------------------
    // D-8 second slice (design spec 2026-11-13-p7-04-b1-b4-windowed-read-design.md §14; D-321):
    // the bounded candidate-id-set read (`importReviewRowsForCandidates`) must return, for any id
    // set, exactly the whole-list read's rows for that set — same order (the query's ORDER BY is
    // candidate-major, so filtering the whole read preserves order), same blocking-first fold, same
    // fields. The consumers this equivalence backs are the batch dispatch pre-phase and the
    // Unknown-item check (both `rows.rows.firstOrNull { it.candidateId == ... }` lookups over the
    // batch presentation): a bounded read that dropped, duplicated or reordered a requested
    // candidate would silently change those verdicts, which is what this family exists to catch.
    // ------------------------------------------------------------------

    /** The reference: the whole-list read filtered to the requested id set (order-preserving). */
    private fun wholeListFilteredTo(
        database: LedgerDatabase,
        candidateIds: Collection<String>,
    ): List<ImportReviewRow> {
        val wanted = candidateIds.toSet()
        return wholeLedgerReference(database).filter { it.candidateId.value in wanted }
    }

    @Test
    fun boundedReadOfASingleIdEqualsTheWholeListReadsRowForThatId() {
        // D-8-2ND-T-1: one requested candidate — the Unknown-item check's shape (a single id).
        withMixedLibrary { database ->
            val adapter = SqlDelightImportReviewReadAdapter(database)
            val reference = wholeListFilteredTo(database, listOf("p704-03"))
            assertEquals(1, reference.size, "the fixture's fourth candidate must exist")
            assertEquals(
                reference,
                adapter.loadImportReviewRowsForCandidateIds(ledgerId, listOf("p704-03")),
            )
        }
    }

    @Test
    fun boundedReadOfAMultiIdSetEqualsTheWholeListReadFilteredInOrder() {
        // D-8-2ND-T-2: several requested candidates, requested OUT of candidate order on purpose:
        // the result order is the query's candidate-major ORDER BY, never the caller's list order.
        withMixedLibrary { database ->
            val adapter = SqlDelightImportReviewReadAdapter(database)
            val requested = listOf("p704-05", "p704-01", "p704-03")
            val reference = wholeListFilteredTo(database, requested)
            assertEquals(
                listOf("p704-01", "p704-03", "p704-05"),
                reference.map { it.candidateId.value },
                "the filtered reference must arrive in the whole read's candidate order",
            )
            assertEquals(
                reference,
                adapter.loadImportReviewRowsForCandidateIds(ledgerId, requested),
                "the bounded read must reproduce the filtered whole list, in the same order",
            )
        }
    }

    @Test
    fun boundedReadOfACandidateWithDuplicatesFoldsTheWholeRun() {
        // D-8-2ND-T-3: the mixed library's third candidate carries the three-record tuple group's
        // two duplicate relations, so the bounded read must fold the SAME blocking-first verdict
        // (DEFERRED) the whole-list read folds — a bounded read that returned the candidate's base
        // row without its duplicate run would read as no-duplicates.
        withMixedLibrary { database ->
            val adapter = SqlDelightImportReviewReadAdapter(database)
            val whole = wholeLedgerReference(database)
            val folded = whole.first { it.candidateId.value == "p704-02" }
            assertEquals(ImportDuplicateStatus.DEFERRED, folded.duplicateStatus, "fixture premise: the candidate folds a duplicate")
            assertEquals(
                listOf(folded),
                adapter.loadImportReviewRowsForCandidateIds(ledgerId, listOf("p704-02")),
            )
        }
    }

    @Test
    fun boundedReadOfAnEmptyIdSetReturnsEmptyWithoutExecutingSql() {
        // D-8-2ND-T-4: the adapter's empty-collection guard returns emptyList() WITHOUT executing
        // SQL — SQLDelight's IN expansion must never reach SQLite empty. Proven structurally: the
        // read runs against a database whose backing driver is CLOSED, so any executed statement
        // would throw instead of returning an empty list.
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val database: LedgerDatabase
        try {
            LedgerDatabase.Schema.create(driver)
            database = LedgerDatabase(driver)
        } finally {
            driver.close()
        }
        val adapter = SqlDelightImportReviewReadAdapter(database)
        assertEquals(emptyList(), adapter.loadImportReviewRowsForCandidateIds(ledgerId, emptyList()))
        assertEquals(emptyList(), adapter.loadImportReviewRowsForCandidateIds(ledgerId, emptySet()))
    }

    @Test
    fun boundedReadCrossingSessionBoundariesStillReturnsTheRequestedRows() {
        // D-8-2ND-T-5: the ledger-scoped read has NO session predicate — a requested candidate
        // whose subject source belongs to a DIFFERENT pick session than the caller's must still
        // come back. The mixed fixture intakes each record under its own input_ref
        // (batch-p704-{index}), so p704-01 and p704-03 are candidates of different sessions; the
        // bounded read returns both rows, which is precisely the property the batch dispatch
        // pre-phase needs (the authorization snapshot may span sessions).
        withMixedLibrary { database ->
            val adapter = SqlDelightImportReviewReadAdapter(database)
            val reference = wholeListFilteredTo(database, listOf("p704-01", "p704-03"))
            assertEquals(2, reference.size, "both requested candidates must exist")
            assertTrue(
                reference[0].sourceInputRef != reference[1].sourceInputRef,
                "fixture premise: the two candidates must belong to different pick sessions",
            )
            assertEquals(
                reference,
                adapter.loadImportReviewRowsForCandidateIds(ledgerId, listOf("p704-01", "p704-03")),
                "the ledger-scoped id-set read carries no session predicate: rows from another session still come back",
            )
        }
    }

    @Test
    fun boundedReadOfAnUnknownIdYieldsNothingAndTheUseCaseMapsFailuresToUnavailable() {
        // D-8-2ND-T-6: an id that names no candidate contributes nothing (row presence <=> the
        // candidate exists — neither query fabricates a row), and the use case keeps the frozen
        // fail-loud mapping: a throwing read is Unavailable, never an empty list (G6/F1).
        withMixedLibrary { database ->
            val adapter = SqlDelightImportReviewReadAdapter(database)
            val reference = wholeListFilteredTo(database, listOf("p704-nope"))
            assertTrue(reference.isEmpty(), "the unknown id must not exist in the whole read either")
            assertEquals(
                emptyList(),
                adapter.loadImportReviewRowsForCandidateIds(ledgerId, listOf("p704-nope")),
            )
            val mixedReference = wholeListFilteredTo(database, listOf("p704-01", "p704-nope"))
            assertEquals(1, mixedReference.size, "the fixture's first candidate must exist")
            assertEquals(
                mixedReference,
                adapter.loadImportReviewRowsForCandidateIds(ledgerId, listOf("p704-01", "p704-nope")),
                "the unknown id drops out; the present id still comes back",
            )
            val throwing =
                object : com.unifiedledger.application.ImportReviewReadPort {
                    override fun loadImportReviewRowsForCandidateIds(
                        ledgerId: LedgerId,
                        candidateIds: Collection<String>,
                    ): List<ImportReviewRow> = throw IllegalStateException("synthetic bounded read failure")
                }
            assertTrue(
                QueryImportReviewRows(throwing).queryRowsForCandidates(ledgerId, listOf("p704-01")) is
                    ImportReviewRowsResult.Unavailable,
            )
        }
    }

    // ------------------------------------------------------------------
    // The session record ordinal projection: the ONE narrowing the review reads apply to the
    // stored `session_record_ordinal` column. It is pinned directly here instead of only through
    // the paged-read equivalence tests, because those fixtures never store an out-of-range
    // ordinal: extracting the projection makes the fail-loud rule assertable, and the read-failure
    // mapping that consumes its throw stays covered where it already was.
    // ------------------------------------------------------------------

    @Test
    fun sessionOrdinalProjectionKeepsNullAndEveryInRangeValue() {
        // null is the "no selection row" fact and must stay null (not 0, not an error); the exact
        // Int endpoints must round-trip unchanged.
        assertNull(importReviewSessionOrdinal(null), "a missing ordinal must stay missing")
        assertEquals(0, importReviewSessionOrdinal(0L), "zero is a legal physical row index")
        assertEquals(
            Int.MAX_VALUE,
            importReviewSessionOrdinal(Int.MAX_VALUE.toLong()),
            "the inclusive upper endpoint must survive the narrowing",
        )
    }

    @Test
    fun sessionOrdinalProjectionFailsLoudOutsideTheIntRange() {
        // An out-of-range stored INTEGER must fail loud (IllegalArgumentException from the shared
        // narrowedInt) rather than silently colliding two physical rows onto one ordinal. The port
        // boundary maps that throw to the typed unavailable result, so the message is the only
        // thing the caller can see: it must name the column and the range.
        val above = assertFailsWith<IllegalArgumentException> { importReviewSessionOrdinal(Int.MAX_VALUE + 1L) }
        assertTrue(
            above.message?.contains("session_record_ordinal outside the supported Int range") == true,
            "the upper-overflow message must name the column and the range, was ${above.message}",
        )
        val negative = assertFailsWith<IllegalArgumentException> { importReviewSessionOrdinal(-1L) }
        assertTrue(
            negative.message?.contains("session_record_ordinal outside the supported Int range") == true,
            "a negative ordinal must be refused with the same message, was ${negative.message}",
        )
    }

    @Test
    fun theReviewReadFailsLoudOnAStoredOrdinalBeyondTheIntRange() {
        // The projection above is asserted at the call site too, so a mapping point that stops
        // using it — for example a silent `session_record_ordinal?.toInt()`, which collides two
        // physical rows onto one ordinal — fails here instead of only in review. The vector is the
        // real in-memory spine database: a stored `session_record_ordinal` of Int.MAX_VALUE + 1,
        // the state a hand-edited or external database can hold.
        withMixedLibraryDriver { database, driver ->
            val inputRef = "batch-p704-5"
            // The spine intake writes the source/candidate rows, while the session tables are the
            // session writer's own rows; stage this candidate's session row through that real
            // writer so the review join below starts from a live, in-range ordinal.
            val sessionItems = SqlDelightImportSessionItemStore(database)
            sessionItems.recordSessionHeader(ledgerId, inputRef, "cmb-csv", 1, "2026-09-01T00:00:00Z")
            sessionItems.recordSessionItemProgress(
                ledgerId,
                inputRef,
                listOf(
                    ImportSessionItemWrite(
                        recordOrdinal = 0,
                        disposition = ImportSessionItemDisposition.INTAKEN,
                        selected = true,
                        intakeRequestId = "request-p704-05",
                        sourceId = "source-p704-05",
                    ),
                ),
            )
            // Fixture premise: the review join is live and reads the staged ordinal as 0. Without
            // this the tamper below could pass for the wrong reason (a join that never matched).
            val staged =
                SqlDelightImportReviewReadAdapter(database)
                    .loadImportReviewRows(ledgerId)
                    .single { it.candidateId == ImportCandidateId("p704-05") }
            assertEquals(0, staged.sessionRecordOrdinal, "fixture premise: the staged session ordinal is live and in range")

            val outOfRange = Int.MAX_VALUE + 1L
            // The fresh schema makes import_source_record append-only (a BEFORE UPDATE guard
            // aborts every update). An external/hand-edited database is exactly the state that
            // guard cannot protect against, so this throwaway in-memory database drops the guard
            // first — the same test-only bypass ImportEvidenceProbeIndexTest and Rg06SchemaV9Test
            // use for their illegal-writer vectors. The read under test never consults the guard.
            driver.execute(null, "DROP TRIGGER import_source_record_guard_update", 0)
            database.transaction {
                // The review query locates the session item through
                // (input_ref, record_ordinal, source_id), so the source row and its session item
                // must move together or the join stops matching and the column reads NULL.
                // defer_foreign_keys keeps the two-table move inside one transaction; neither
                // table's key columns change, so nothing outside the pair observes a torn state.
                driver.execute(null, "PRAGMA defer_foreign_keys = ON", 0)
                driver.execute(
                    null,
                    "UPDATE import_source_record SET record_ordinal = $outOfRange " +
                        "WHERE ledger_id = '${ledgerId.value}' AND source_id = 'source-p704-05'",
                    0,
                )
                driver.execute(
                    null,
                    "UPDATE import_session_item SET record_ordinal = $outOfRange " +
                        "WHERE ledger_id = '${ledgerId.value}' AND input_ref = '$inputRef' " +
                        "AND record_ordinal = 0",
                    0,
                )
            }
            val failure =
                assertFailsWith<IllegalArgumentException> {
                    SqlDelightImportReviewReadAdapter(database).loadImportReviewRows(ledgerId)
                }
            assertTrue(
                failure.message?.contains("session_record_ordinal outside the supported Int range") == true,
                "the real read must fail loud naming the column and the range, was ${failure.message}",
            )
        }
    }
}
