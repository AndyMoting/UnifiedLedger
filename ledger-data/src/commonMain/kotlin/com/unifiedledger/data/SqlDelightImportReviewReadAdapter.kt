package com.unifiedledger.data

import com.unifiedledger.application.IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicatePossibleExistingSourceFacts
import com.unifiedledger.application.ImportDuplicateReviewRow
import com.unifiedledger.application.ImportDuplicateReviewsForSessionMemberPage
import com.unifiedledger.application.ImportDuplicateReviewsForSessionPage
import com.unifiedledger.application.ImportDuplicateReviewsForSessionRow
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReviewReadPort
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPage
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.importSourceIsGenericRefundIncome
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * P7-04 OOM fix (design spec 2026-09-21 v0.2, D-168): candidates read per batch. 10,000 keeps
 * the 61k-candidate ledger at 7 batches; injectable through the adapter constructor so tests
 * can force the multi-batch path with a tiny value.
 *
 * D-230 J1 mechanism (b): the value is deliberately unchanged by the 61k operability batch. The
 * batch count fixes the `BEGIN IMMEDIATE` hold window (OOM spec section 2.5), so retuning it
 * would trigger the connection-hold instrumentation prerequisite (D-230 J7) and the tuning
 * effect re-measurement (D-230 J8, OOM spec section 6 item 1: "re-run device plan items 1/3
 * after tuning"). Both need device evidence and are deferred. `internal` (not file-private) so
 * the frozen default is pinned by a test instead of being silently editable.
 */
internal const val IMPORT_REVIEW_ROWS_PAGE_SIZE = 10_000L

/**
 * B6 group-card paging batch (D-280, spec `docs/specs/archive/2026-11-04-b6-group-card-paged-
 * enumeration-design.md` §3.1): the group card's keyset page size, fixed at 200 (the D-268
 * Q5 page-size precedent). `Long` because SQLDelight types a LIMIT bind as INTEGER=Long.
 * Injectable through the constructor so tests can exercise the multi-page path with a tiny
 * value; `internal` so the frozen default is pinned by a test (the D-168/`pageSize`
 * mutation-testing precedent).
 */
internal const val IMPORT_DUPLICATE_GROUP_PAGE_SIZE = 200L

/**
 * D-376 batch 3A: the candidate-id-set read's chunk bound. SQLite's bound-parameter ceiling is
 * platform/build dependent (999 on the oldest supported builds, 32,766 on newer ones), so a
 * 10,000-row import's id set must never reach one `IN (...)` expansion. 500 keeps every chunk far
 * below either ceiling while still reading a 10,000-id set in 20 statements. `internal` so a test
 * pins the value rather than silently retuning it.
 */
internal const val IMPORT_REVIEW_CANDIDATE_CHUNK_SIZE = 500

/**
 * The session record ordinal is a physical row index the parsers produced (bounded by their own
 * physical-row limit), so it belongs in an `Int`; the stored column is an `INTEGER` that a
 * hand-edited or external database could hold anything in. `null` stays `null` (no selection row
 * exists), and a value outside the supported range fails loud through the shared [narrowedInt]
 * instead of silently colliding two physical rows onto one ordinal. The throw is an
 * [IllegalArgumentException], which the existing read-failure mapping at the port boundary turns
 * into the typed unavailable result — never an empty or truncated review list. `internal` rather
 * than private so the projection rule is pinned directly by a test, the [narrowedInt] precedent.
 */
internal fun importReviewSessionOrdinal(stored: Long?): Int? = stored?.let { narrowedInt(it, "session_record_ordinal") }

/**
 * P7-04.B import review read adapter (D-146; implementation spec section 4.5, Appendix A).
 *
 * Implements [ImportReviewReadPort] against the single [LedgerDatabase] using the P7-04
 * read-only named queries (`importReviewRowsForLedger`, `importDuplicateReviewsForSource`,
 * plus the P7-05 session-level batch `importDuplicateReviewsForSession` behind the new
 * v30 covering index) and the existing `selectImportCandidateLatestSequence`. Every query is
 * ledger-filtered; the only DDL change of the batch is the additive v30 index (schema v30).
 * The candidate list query returns one row per
 * (candidate, duplicate candidate) pair, so duplicate rows are folded here with the blocking
 * verdict first (spec section 4.5.2). Exceptions propagate to the use-case boundary, which
 * maps them to `Unavailable` (G6: a read failure never degrades to an empty verdict).
 *
 * A-PERF (P7-04 read-governance batch, spec section 2.2): the single-candidate paths no longer
 * read the whole ledger. The detail projection uses the primary-key-targeted
 * `importReviewRowForCandidate` (byte-identical JOIN shape and retained ORDER BY, so the folded
 * row is equivalent to the previous whole-ledger read + filter); the two existence probes use
 * the lightweight `importCandidateExistsByCandidateId` / `importCandidateExistsByInputRef`
 * queries.
 *
 * P7-04 OOM fix (design spec 2026-09-21 v0.2, D-168): the list read is now a candidate-boundary
 * keyset-paged read inside one transaction (`importReviewRowsForLedgerPage`). The previous
 * whole-ledger materialization held four large structures at once (generated rows, column
 * projections, the per-candidate groupBy map and the folded result) and OOM'd at 61k candidates
 * (D-166). Batching by candidate id releases the per-batch structures before the next batch; the
 * output (complete, never truncated) is byte-identical to the whole-ledger fold.
 */
class SqlDelightImportReviewReadAdapter(
    private val database: LedgerDatabase,
    // P7-04 OOM fix: candidate-per-batch bound, injectable so tests exercise the multi-batch
    // path with a tiny page size. Long because SQLDelight types a LIMIT bind as INTEGER=Long.
    // `internal` (not private) so a test can pin this DEFAULT as well as the constant: retuning
    // only the default would otherwise pass both the constant assertion and the default-
    // constructed equivalence check, silently changing the batch count (and therefore the
    // BEGIN IMMEDIATE hold window that D-230 J7 governs).
    internal val pageSize: Long = IMPORT_REVIEW_ROWS_PAGE_SIZE,
    // B6 group-card paging batch (D-280): the group card's keyset page size, injectable so
    // tests can force the multi-page path with a tiny value (same mutation-testing pin as
    // `pageSize` above).
    internal val groupPageSize: Long = IMPORT_DUPLICATE_GROUP_PAGE_SIZE,
) : ImportReviewReadPort {
    // D-372 batch 3 C1: the detail-only refund preview. Constructed from the same database so the
    // relation/capacity read is the one product implementation; the wide list never calls it.
    private val refundRouting = SqlDelightImportRefundRouting(database)

    override fun loadImportReviewRows(ledgerId: LedgerId): List<ImportReviewRow> {
        // pageSize <= 0 is rejected up front. 0 would make `batch.size < pageSize` false on an
        // empty batch and send `batch.maxOf {}` into NoSuchElementException; a negative value
        // makes SQLite read LIMIT as unlimited (LIMIT -1 == no limit), silently losing paging.
        // Both are programming errors, not user input, so they fail loudly before any query.
        require(pageSize >= 1) { "import review page size must be >= 1, was $pageSize" }
        // One read-only transaction covers every batch (snapshot consistency, freeze item
        // ACC-SNAP-01). Each batch is folded INSIDE the transaction body so the raw per-batch
        // lists are released before the next batch is read — that release IS the bounded-memory
        // property this fix exists for. The cost is stated honestly in the design: the single
        // Android connection stays held across the folds too. noEnclosing = true does not change
        // the BEGIN mode on this driver version; it makes the nesting contract fail loud instead
        // of silently nesting. (SQLDelight 2.3.2's Transacter.transactionWithResult names this
        // parameter noEnclosing — there is no `readOnly` parameter.)
        return database.transactionWithResult(noEnclosing = true) {
            // Empty-string candidate id contract (design spec 2.2 point 4 / 6 item 4a,
            // ACC-T-EMPTYID-01). The keyset cursor starts at "" and advances with
            // `candidate_id > afterCandidateId`; a candidate whose id is exactly "" would be
            // permanently skipped (candidate_id > '' is never true) — silently absent, which
            // ACC-COUNT-01 forbids ("never silently drop a candidate"). The schema only requires
            // NOT NULL, so "" is representable; the current generator (UUIDv7, 36-char ASCII)
            // never emits it, but the contract is enforced here rather than assumed. This is a
            // single primary-key probe reusing the existing existence query — the chosen
            // behaviour is fail-loud, not silent loss.
            if (
                database.ledgerQueries
                    .importCandidateExistsByCandidateId(ledgerId.value, "")
                    .executeAsList()
                    .isNotEmpty()
            ) {
                throw IllegalStateException(
                    "import review list cannot page a candidate whose id is the empty string (ledger ${ledgerId.value})",
                )
            }
            val result = mutableListOf<ImportReviewRow>()
            var afterCandidateId = ""
            while (true) {
                val batch =
                    database.ledgerQueries
                        .importReviewRowsForLedgerPage(
                            ledgerId.value,
                            ledgerId.value, // :page_ledger_id — same scope, bound a second time
                            afterCandidateId,
                            pageSize,
                        ).executeAsList()
                // D-230 J1 mechanism (b): fold one contiguous candidate run at a time instead of
                // widening the whole batch into a second projection list and then re-grouping it.
                // The generated rows of one candidate are adjacent — the query orders by
                // candidate_id and the candidate-boundary IN subquery admits candidates whole —
                // so walking the batch once yields exactly the runs `groupBy { it.candidate_id }`
                // produced, in the same key order, with the same first-row choice. The only extra
                // structure is the current run (one candidate's rows: its base row plus one
                // projection per duplicate), released when the run closes; the per-batch projection list and
                // the groupBy map no longer coexist with the accumulated result.
                result += foldCandidateRuns(batch) { row -> row.toColumns() }
                if (batch.size.toLong() < pageSize) break
                // Kept as `maxOf` (Kotlin UTF-16 order), NOT `last()` (SQLite BINARY order): the
                // two disagree on supplementary-plane ids and the divergence is pinned by
                // P704OOM-T-COLLATION-01 as a duplicate candidate rather than silent loss.
                afterCandidateId = batch.maxOf { it.candidate_id }
            }
            result
        }
    }

    /**
     * A-PERF (D-293): one page of the review list, cut on the SAME keyset the whole-list read walks
     * (`candidate_id > after`), so paging through this method reproduces [loadImportReviewRows]
     * row for row while each call materializes at most one batch of candidates.
     *
     * `pageSize` counts candidates; the run fold never splits a candidate, so a page's candidate
     * count is exactly `pageSize` until the list ends.
     */
    override fun countImportReviewRows(
        ledgerId: LedgerId,
        onlyExpenseAndIncome: Boolean,
    ): Int =
        database.ledgerQueries
            .importReviewCandidateCountForLedgerPage(
                ledger_id = ledgerId.value,
                filter_expense_income = if (onlyExpenseAndIncome) 1L else 0L,
            ).executeAsOne()
            .toInt()

    override fun countImportReviewRowsForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
        onlyExpenseAndIncome: Boolean,
    ): Int =
        database.ledgerQueries
            .importReviewCandidateCountForSessionPage(
                ledger_id = ledgerId.value,
                session_input_ref = sessionInputRef,
                filter_expense_income = if (onlyExpenseAndIncome) 1L else 0L,
            ).executeAsOne()
            .toInt()

    override fun loadImportReviewPage(
        ledgerId: LedgerId,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportReviewRowsPage {
        require(pageSize >= 1) { "import review page size must be >= 1, was $pageSize" }
        return database.transactionWithResult(noEnclosing = true) {
            // Same empty-id contract as the whole-list read (ACC-T-EMPTYID-01): a candidate whose id
            // is "" can never be reached by `candidate_id > after`, so it fails loud here too.
            if (
                afterCandidateId == null &&
                database.ledgerQueries
                    .importCandidateExistsByCandidateId(ledgerId.value, "")
                    .executeAsList()
                    .isNotEmpty()
            ) {
                throw IllegalStateException(
                    "import review list cannot page a candidate whose id is the empty string (ledger ${ledgerId.value})",
                )
            }
            val batch =
                database.ledgerQueries
                    .importReviewRowsForLedgerPage(
                        ledgerId.value,
                        ledgerId.value,
                        afterCandidateId ?: "",
                        pageSize,
                    ).executeAsList()
            val rows = foldCandidateRuns(batch) { row -> row.toColumns() }
            ImportReviewRowsPage(
                rows = rows,
                // Candidate-boundary exhaustion, matching the session page below: the query's
                // LIMIT bounds CANDIDATES, so `rows.size` is the page's candidate count while
                // `batch.size` also counts duplicate projection rows. Comparing `batch.size` kept
                // a live cursor after the keyset ended whenever the last page's candidates carried
                // duplicates (the stale 「加载更多」 bug).
                // `maxOf` (Kotlin UTF-16 order) mirrors the whole-list read's cursor choice, NOT
                // `last()` (SQLite BINARY order): the two disagree on supplementary-plane ids.
                nextAfterCandidateId = if (rows.size.toLong() < pageSize) null else batch.maxOf { it.candidate_id },
            )
        }
    }

    /**
     * P7-04 B1/B4 windowed read (design D-5): one SESSION-scoped page of the review list. The named
     * query is the ledger page query's shape plus the one session predicate, so this path reuses the
     * SAME [foldCandidateRuns] the ledger page read uses — one row per candidate, duplicates folded
     * with the blocking verdict first — and driving the pages by `nextAfterCandidateId` reproduces
     * the session's slice of [loadImportReviewRows] row for row (JVM equivalence pin, V-8).
     *
     * Same transaction discipline as [loadImportReviewPage]: one read transaction per page with
     * `noEnclosing = true`, so the snapshot and the nesting contract match the ledger page read
     * rather than inventing a second paging convention. The CURSOR rule is exact rather than
     * conservative (see `P704B4-T-CURSOR-01` below): a null cursor means the page admitted fewer
     * candidates than `pageSize`, which is the keyset's end.
     */
    override fun loadImportReviewRowsForSessionPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportReviewRowsPage =
        loadImportReviewRowsForSessionPageByFilter(
            ledgerId,
            sessionInputRef,
            pageSize,
            afterCandidateId,
            onlyExpenseAndIncome = false,
        )

    /**
     * D-376 batch 3A: the session page with the HIG OnlyExpenseAndIncome projection. The filter is
     * a bind parameter INSIDE the query's candidate-boundary subquery (before `LIMIT`), so the
     * page's candidate count is exact and a below-`pageSize` page really is the keyset's end. The
     * fold, cursor choice and transaction discipline are otherwise byte-identical to the
     * unfiltered page read.
     */
    override fun loadImportReviewRowsForSessionPageByFilter(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
        onlyExpenseAndIncome: Boolean,
    ): ImportReviewRowsPage {
        require(pageSize >= 1) { "import review page size must be >= 1, was $pageSize" }
        return database.transactionWithResult(noEnclosing = true) {
            // Same empty-id contract as the ledger page read (ACC-T-EMPTYID-01): "" can never be
            // reached by `candidate_id > after`, so the first page refuses it loudly instead of
            // silently dropping that candidate from every session page.
            if (
                afterCandidateId == null &&
                database.ledgerQueries
                    .importCandidateExistsByCandidateId(ledgerId.value, "")
                    .executeAsList()
                    .isNotEmpty()
            ) {
                throw IllegalStateException(
                    "import review list cannot page a candidate whose id is the empty string (ledger ${ledgerId.value})",
                )
            }
            val batch =
                database.ledgerQueries
                    .importReviewRowsForSessionPage(
                        ledger_id = ledgerId.value,
                        session_input_ref = sessionInputRef,
                        page_ledger_id = ledgerId.value,
                        after_candidate_id = afterCandidateId ?: "",
                        page_size = pageSize,
                        filter_expense_income = if (onlyExpenseAndIncome) 1L else 0L,
                    ).executeAsList()
            // One folded row per candidate, so `rows.size` IS this page's CANDIDATE count — the only
            // dimension `pageSize` bounds.
            val rows = foldCandidateRuns(batch) { row -> row.toColumns() }
            ImportReviewRowsPage(
                rows = rows,
                // P704B4-T-CURSOR-01 (red CI on shard 2: an extra empty page at the group's end):
                // exhaustion is "this page admitted fewer CANDIDATES than it asked for", so the
                // comparison is against the page's candidate count, NOT `batch.size`. The raw
                // projection row count (each candidate plus one row per duplicate) can exceed
                // `pageSize` on the last window, and comparing THAT reported a live cursor after the
                // keyset had ended — the host round, which ends only on a null cursor, then paid one
                // extra member page plus one extra review page per group. The count is exact here
                // because the session predicate sits INSIDE the candidate-boundary subquery: no
                // admitted candidate can be filtered out afterwards, so a below-`pageSize` page really
                // is the end.
                // `maxOf` (Kotlin UTF-16 order) mirrors the ledger page read's cursor choice, NOT
                // `last()` (SQLite BINARY order): the two disagree on supplementary-plane ids.
                nextAfterCandidateId = if (rows.size.toLong() < pageSize) null else batch.maxOf { it.candidate_id },
            )
        }
    }

    /**
     * P7-04 B1/B4 windowed read, D-8 second slice (design spec §14; D-321): the review rows of an
     * EXPLICIT candidate-id set, in the candidate-major order the fold consumes. The named query is
     * byte-identical in projection / JOIN shape / ORDER BY to the ledger page query's, so this path
     * reuses the SAME [foldCandidateRuns] the other reads use — one row per candidate, duplicates
     * folded with the blocking verdict first. A bounded read by the undispatched items' candidate
     * ids returns exactly the rows the pre-phase lookups (`admitImportBatchItem` /
     * `importUnknownCheckContext`, both `rows.rows.firstOrNull { it.candidateId == item.candidateId
     * }` over the batch presentation) can consume: the read has NO status and NO session predicate,
     * so row presence <=> the candidate exists on the ledger — the whole-table read's only relevant
     * content for those lookups.
     *
     * The empty-collection guard is a CONTRACT, not an optimization: SQLDelight expands an `IN
     * :collection` bind to SQLite and an empty expansion must never reach the engine, so an empty
     * id set returns `emptyList()` WITHOUT executing any SQL. Every other property follows the
     * ledger page read's discipline: one read transaction per call with `noEnclosing = true`
     * (snapshot + nesting contract), and no absent verdict — a requested id that names no candidate
     * contributes nothing (the pre-phase lookup then fails the item the same way the whole-table
     * read's missing row did).
     */
    override fun loadImportReviewRowsForCandidateIds(
        ledgerId: LedgerId,
        candidateIds: Collection<String>,
    ): List<ImportReviewRow> {
        if (candidateIds.isEmpty()) return emptyList()
        // D-376 batch 3A: chunk the distinct id set so a 10,000-row import can never expand one
        // SQLite `IN (...)` past the build's bind-parameter ceiling. `sorted()` first keeps the
        // globally candidate-major order the single query returns (`ORDER BY candidate_id`) even
        // across chunk boundaries (Kotlin UTF-16 order is the same order the fold uses elsewhere).
        // The whole walk stays inside ONE read transaction, so every chunk sees the same snapshot.
        val chunks = candidateIds.distinct().sorted().chunked(IMPORT_REVIEW_CANDIDATE_CHUNK_SIZE)
        return database.transactionWithResult(noEnclosing = true) {
            val result = mutableListOf<ImportReviewRow>()
            for (chunk in chunks) {
                val batch =
                    database.ledgerQueries
                        .importReviewRowsForCandidates(
                            ledger_id = ledgerId.value,
                            candidate_ids = chunk,
                        ).executeAsList()
                result += foldCandidateRuns(batch) { row -> row.toColumns() }
            }
            result
        }
    }

    /**
     * D-230 J1 mechanism (b): fold one contiguous candidate run at a time — the generated rows of a
     * candidate are adjacent (the query orders by candidate_id and the boundary subquery admits
     * candidates whole), so one walk yields exactly the runs `groupBy { it.candidate_id }` produced,
     * in the same key order, with the same first-row choice. Both generated page row types fold HERE;
     * `columnsOf` is their only difference (the mechanical column widening), so a new paged read cannot
     * grow a second fold that drifts from this one.
     */
    private fun <Row> foldCandidateRuns(
        batch: List<Row>,
        columnsOf: (Row) -> ImportReviewRowColumns,
    ): List<ImportReviewRow> {
        val result = mutableListOf<ImportReviewRow>()
        var index = 0
        var current = if (index < batch.size) columnsOf(batch[index++]) else null
        while (current != null) {
            val candidateId = current.candidate_id
            val run = mutableListOf(current)
            current = if (index < batch.size) columnsOf(batch[index++]) else null
            while (current != null && current.candidate_id == candidateId) {
                run += current
                current = if (index < batch.size) columnsOf(batch[index++]) else null
            }
            result += run.first().toImportReviewRow(run)
        }
        return result
    }

    /**
     * Detail projection (spec section 4.5.4): the list row plus the candidate's status-history
     * sequence high-water mark. Existence is decided by the list projection itself, so a
     * candidate without a status row is never reported absent (and vice versa).
     *
     * Derivation premise (AB-BE-QUAL-05): `statusHistoryCount` is
     * `selectImportCandidateLatestSequence` (`COALESCE(MAX(sequence), 0)`, Ledger.sq), so it
     * is a *count* only because the spine's write path assigns each candidate's status rows
     * contiguous 1-based sequences (a store invariant). Under that invariant MAX(sequence)
     * equals the row count; if a gap ever existed, the value would remain a sequence
     * high-water mark, not a row count.
     */
    override fun loadImportCandidateDetail(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportCandidateDetailRow? {
        // A-PERF (P7-04 read-governance batch): the primary-key-targeted projection replaces
        // the whole-ledger list read + client filter. Same JOIN shape, same retained ORDER BY
        // and the same folding input as the list read, so the row set (and therefore the folded
        // detail row) is byte-equivalent to the previous filter; an absent candidate still reads
        // as exactly zero rows -> null (the explicit absent verdict is unchanged).
        val rows =
            database.ledgerQueries
                .importReviewRowForCandidate(ledgerId.value, candidateId.value)
                .executeAsList()
                .map { it.toColumns() }
        if (rows.isEmpty()) return null
        // Sequence high-water mark == row count under the contiguous 1-based premise above.
        val statusHistoryCount =
            database.ledgerQueries
                .selectImportCandidateLatestSequence(ledgerId.value, candidateId.value)
                .executeAsOne()
        val row = rows.first().toImportReviewRow(rows)
        return ImportCandidateDetailRow(
            row = row,
            statusHistoryCount = statusHistoryCount,
            // D-372 batch 3 C1: the preview is offered only for a parser-proven generic refund
            // income source, and it fails closed (Blocked) instead of degrading on a read error.
            refundRouting =
                if (importSourceIsGenericRefundIncome(row.candidateKind, row.statusToken, row.fundingRuleId)) {
                    refundRouting.readForCandidate(ledgerId, candidateId)
                } else {
                    null
                },
        )
    }

    /**
     * Duplicate-review comparison set of the candidate's subject source. `null` means the
     * candidate id has no row on this ledger (an explicit absent verdict); a genuinely empty
     * list means the present candidate's source has no duplicate candidate.
     */
    override fun loadImportDuplicateReviews(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): List<ImportDuplicateReviewRow>? {
        // A-PERF: the existence probe reads the import_candidate primary key directly instead
        // of executing the whole 4-JOIN list query to answer "does this candidate exist". The
        // absent-vs-empty verdict is unchanged: no PK row -> null (explicit absent), a present
        // candidate's duplicate set follows the per-source read below.
        val candidateExists =
            database.ledgerQueries
                .importCandidateExistsByCandidateId(ledgerId.value, candidateId.value)
                .executeAsList()
                .isNotEmpty()
        if (!candidateExists) return null
        return database.ledgerQueries
            .importDuplicateReviewsForSource(ledgerId.value, candidateId.value)
            .executeAsList()
            .map { row -> row.toReviewRow() }
    }

    /**
     * P7-05 enumeration performance batch: the session-level batch read behind the 整组确认页
     * enumeration. One `importDuplicateReviewsForSession` query (Ledger.sq) replaces the
     * per-candidate read loop plus its full-list existence probe: the subject join resolves
     * the session handle directly, so a session with no candidate row yields an empty result
     * without any per-candidate probe (`null`/empty carry the port's absent/no-duplicates
     * semantics; the absent-vs-no-duplicates probe reuses the candidate list query once for
     * the whole session). Each row maps to an [ImportDuplicateReviewsForSessionRow] carrying
     * its subject candidate for the caller's client-side fold.
     */
    override fun loadImportDuplicateReviewsForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): List<ImportDuplicateReviewsForSessionRow>? {
        val rows =
            database.ledgerQueries
                .importDuplicateReviewsForSession(ledgerId.value, sessionInputRef)
                .executeAsList()
        if (rows.isEmpty()) {
            // Absent (no candidate of this session) vs NoDuplicates (candidates exist but none
            // has a duplicate): the batch query cannot distinguish them alone, so a candidate
            // existence probe decides the null-vs-empty verdict. A-PERF: the probe is the
            // lightweight input_ref-targeted existence query (one index probe through the
            // source UNIQUE (ledger_id, input_ref, record_ordinal) and the candidate UNIQUE
            // (ledger_id, source_id)) — never the whole 4-JOIN list query. The probe runs once
            // for the whole session — never per candidate.
            val sessionHasCandidate =
                database.ledgerQueries
                    .importCandidateExistsByInputRef(ledgerId.value, sessionInputRef)
                    .executeAsList()
                    .isNotEmpty()
            return if (sessionHasCandidate) emptyList() else null
        }
        return rows.map { row -> row.toSessionReviewRow() }
    }

    /**
     * B6 group-card paging batch (D-280): one keyset page of
     * [loadImportDuplicateReviewsForSession]. The named query adds only the keyset bound
     * `duplicate.candidate_id > :after` and LIMIT to the whole-session query (byte-identical
     * join shapes, latest-review semantics and ORDER BY), so concatenating pages in id order
     * reproduces the whole-session list exactly (JVM equivalence pin). The first page passes
     * [ImportDuplicateCandidateId]("") — the candidate ids are non-empty UUIDv7 text, so
     * `> ''` admits every real row; an empty-string duplicate id would be a spine-contract
     * violation, and the fail-loud probe below refuses to page past one silently (the
     * whole-list keyset precedent at `loadImportReviewRows` refuses the same shape for
     * candidate ids). An absent session (no candidate of this session) is null; a present
     * session whose page predicate matches nothing is an empty page with the cursor passed
     * in (exhausted keyset).
     */
    override fun loadImportDuplicateReviewsForSessionPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        afterCandidateId: ImportDuplicateCandidateId,
    ): ImportDuplicateReviewsForSessionPage? {
        require(groupPageSize >= 1) { "import duplicate group page size must be >= 1, was $groupPageSize" }
        val rows =
            database.ledgerQueries
                .importDuplicateReviewsForSessionPage(
                    ledgerId.value,
                    sessionInputRef,
                    afterCandidateId.value,
                    groupPageSize,
                ).executeAsList()
        // Absent session (no candidate of this session at all) vs exhausted keyset (the page
        // predicate simply matched nothing): the same one-shot existence probe as the
        // whole-session read decides — never per page.
        if (rows.isEmpty()) {
            val sessionHasCandidate =
                database.ledgerQueries
                    .importCandidateExistsByInputRef(ledgerId.value, sessionInputRef)
                    .executeAsList()
                    .isNotEmpty()
            return if (sessionHasCandidate) {
                ImportDuplicateReviewsForSessionPage(emptyList(), afterCandidateId)
            } else {
                null
            }
        }
        // Fail-loud keyset probe: a page must never contain an empty duplicate id (it would
        // corrupt the resume cursor), and the cursor is the LAST row's id (the query is
        // ORDER BY duplicate.candidate_id ASC).
        rows.forEach { row ->
            check(row.candidate_id.isNotEmpty()) {
                "duplicate candidate id must be non-empty for keyset paging (B6 group card, D-280)"
            }
        }
        val cursor = rows.last().candidate_id
        return ImportDuplicateReviewsForSessionPage(
            rows = rows.map { row -> row.toSessionReviewRowPage() },
            nextAfterCandidateId = ImportDuplicateCandidateId(cursor),
        )
    }

    /**
     * P7-04 B1/B4 windowed read (design D-5/D-6): one MEMBER-major page of
     * [loadImportDuplicateReviewsForSession] — the group card enumerates its members page by page
     * instead of waiting for the review list to be loaded, and the item order stays member-major.
     *
     * The named query admits at most `pageSize` MEMBERS and reads every admitted member's whole
     * duplicate run, so the DISTINCT member count of the page decides exhaustion: it counts the same
     * window the query's keyset subquery cut, which is why "fewer members than requested" can be read
     * as "the keyset is exhausted" (Ledger.sq: the subquery requires each admitted member to carry a
     * duplicate, so no invisible member can pad the window — without that requirement a page could
     * look short with members still unread, the silent group shrink ACC-COUNT-01 forbids).
     *
     * Same transaction discipline as the other paged reads: one read transaction per page with
     * `noEnclosing = true`.
     */
    override fun loadImportDuplicateReviewsForSessionMemberPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportDuplicateReviewsForSessionMemberPage {
        require(pageSize >= 1) { "import duplicate member page size must be >= 1, was $pageSize" }
        return database.transactionWithResult(noEnclosing = true) {
            // Same empty-id contract as the review-list page reads (ACC-T-EMPTYID-01): "" can never
            // be reached by `candidate_id > after`, so the first page refuses it loudly instead of
            // silently dropping that member from every page.
            if (
                afterCandidateId == null &&
                database.ledgerQueries
                    .importCandidateExistsByCandidateId(ledgerId.value, "")
                    .executeAsList()
                    .isNotEmpty()
            ) {
                throw IllegalStateException(
                    "import duplicate review pages cannot page a candidate whose id is the empty string (ledger ${ledgerId.value})",
                )
            }
            val rows =
                database.ledgerQueries
                    .importDuplicateReviewsForSessionMemberPage(
                        ledger_id = ledgerId.value,
                        session_input_ref = sessionInputRef,
                        page_ledger_id = ledgerId.value,
                        after_candidate_id = afterCandidateId ?: "",
                        page_size = pageSize,
                    ).executeAsList()
            val memberIds = rows.map { row -> row.member_candidate_id }.distinct()
            ImportDuplicateReviewsForSessionMemberPage(
                rows = rows.map { row -> row.toSessionReviewRowMemberPage() },
                // `maxOf` (Kotlin UTF-16 order) mirrors the review-list page read's cursor choice, NOT
                // `last()` (SQLite BINARY order): the two disagree on supplementary-plane ids. The
                // rows are non-empty whenever the member count equals `pageSize`.
                nextAfterCandidateId =
                    if (memberIds.size.toLong() < pageSize) {
                        null
                    } else {
                        ImportCandidateId(rows.maxOf { row -> row.member_candidate_id })
                    },
            )
        }
    }

    /**
     * B6 group-card paging batch (D-280): the whole-group duplicate-candidate count of one
     * pick session. The predicate is byte-identical to the paged read minus the keyset bound
     * and LIMIT, and the dropped joins are all LEFT JOINs on the duplicate's own key (1:1,
     * no row multiplicity change), so count == the concatenated page row total (JVM pin).
     */
    override fun countImportDuplicateCandidatesForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): Long =
        database.ledgerQueries
            .importDuplicateCandidateCountForSession(ledgerId.value, sessionInputRef)
            .executeAsOne()

    override fun importDuplicateGroupPageSize(): Long = groupPageSize
}

/**
 * Folds the (candidate, duplicate candidate) rows of one candidate into a single list row.
 * The latest duplicate disposition is the strongest present verdict, blocking first
 * (spec section 4.5.2): any latest `CONFIRMED_DUPLICATE`, else any `DEFERRED`, else any
 * reviewed retain/dismiss verdict.
 */
private fun com.unifiedledger.data.db.ImportDuplicateReviewsForSource.toReviewRow(): ImportDuplicateReviewRow =
    ImportDuplicateReviewRow(
        duplicateCandidateId = ImportDuplicateCandidateId(candidate_id),
        kind = kind,
        comparisonFingerprint = comparison_fingerprint,
        comparisonSnapshot = comparison_snapshot,
        latestStatus =
            ImportDuplicateStatus.valueOf(
                requireNotNull(latest_status) { "duplicate candidate has no status row" },
            ),
        reviewDecision = review_decision,
        reviewReasonToken = review_reason_token,
        reviewedAt = reviewed_at,
        possibleExistingSource =
            existing_source_id?.let { existingSourceId ->
                ImportDuplicatePossibleExistingSourceFacts(
                    sourceId = ImportSourceId(existingSourceId),
                    amountMinor = existing_amount_minor,
                    currencyCode = existing_currency_code,
                    currencyPrecision = existing_currency_precision?.toInt(),
                    occurredAt = existing_occurred_at,
                    directionToken = existing_direction_token,
                    statusToken = existing_status_token,
                )
            },
    )

/**
 * P7-05: maps one session-level batch row (the per-candidate row shape plus the leading
 * subject-candidate column) into its application read-model form. The review fields map
 * exactly like the per-candidate row; only the subject-candidate wrap is new.
 */
private fun com.unifiedledger.data.db.ImportDuplicateReviewsForSession.toSessionReviewRow(): ImportDuplicateReviewsForSessionRow =
    ImportDuplicateReviewsForSessionRow(
        subjectCandidateId = ImportCandidateId(subject_candidate_id),
        review =
            ImportDuplicateReviewRow(
                duplicateCandidateId = ImportDuplicateCandidateId(candidate_id),
                kind = kind,
                comparisonFingerprint = comparison_fingerprint,
                comparisonSnapshot = comparison_snapshot,
                latestStatus =
                    ImportDuplicateStatus.valueOf(
                        requireNotNull(latest_status) { "duplicate candidate has no status row" },
                    ),
                reviewDecision = review_decision,
                reviewReasonToken = review_reason_token,
                reviewedAt = reviewed_at,
                possibleExistingSource =
                    existing_source_id?.let { existingSourceId ->
                        ImportDuplicatePossibleExistingSourceFacts(
                            sourceId = ImportSourceId(existingSourceId),
                            amountMinor = existing_amount_minor,
                            currencyCode = existing_currency_code,
                            currencyPrecision = existing_currency_precision?.toInt(),
                            occurredAt = existing_occurred_at,
                            directionToken = existing_direction_token,
                            statusToken = existing_status_token,
                        )
                    },
            ),
    )

/**
 * B6 group-card paging batch (D-280): the generated row of the paged session query
 * (`importDuplicateReviewsForSessionPage`) has the same column list as the whole-session
 * row, so this mapper is a per-column copy of [toSessionReviewRow] over the page row type
 * (SQLDelight generates one row type per query; a shared mapper cannot serve both
 * receivers). A field drift between the two queries would surface as a compile error here,
 * which is exactly the drift-detection the byte-identical column contract wants.
 */
private fun com.unifiedledger.data.db.ImportDuplicateReviewsForSessionPage.toSessionReviewRowPage(): ImportDuplicateReviewsForSessionRow =
    ImportDuplicateReviewsForSessionRow(
        subjectCandidateId = ImportCandidateId(subject_candidate_id),
        review =
            ImportDuplicateReviewRow(
                duplicateCandidateId = ImportDuplicateCandidateId(candidate_id),
                kind = kind,
                comparisonFingerprint = comparison_fingerprint,
                comparisonSnapshot = comparison_snapshot,
                latestStatus =
                    ImportDuplicateStatus.valueOf(
                        requireNotNull(latest_status) { "duplicate candidate has no status row" },
                    ),
                reviewDecision = review_decision,
                reviewReasonToken = review_reason_token,
                reviewedAt = reviewed_at,
                possibleExistingSource =
                    existing_source_id?.let { existingSourceId ->
                        ImportDuplicatePossibleExistingSourceFacts(
                            sourceId = ImportSourceId(existingSourceId),
                            amountMinor = existing_amount_minor,
                            currencyCode = existing_currency_code,
                            currencyPrecision = existing_currency_precision?.toInt(),
                            occurredAt = existing_occurred_at,
                            directionToken = existing_direction_token,
                            statusToken = existing_status_token,
                        )
                    },
            ),
    )

/**
 * P7-04 B1/B4 windowed read (design D-5/D-6): the generated row of the member-major page query. Its
 * column list is `importDuplicateReviewsForSessionPage`'s plus the trailing `member_candidate_id`
 * the adapter reads as the resume cursor, so this is the same mechanical per-column copy as
 * [toSessionReviewRowPage] over a third generated row type (SQLDelight generates one row type per
 * query, so a shared mapper cannot serve all three). A field drift between the queries surfaces as a
 * compile error here, which is exactly the drift detection the byte-identical column contract wants.
 */
private fun com.unifiedledger.data.db.ImportDuplicateReviewsForSessionMemberPage.toSessionReviewRowMemberPage(): ImportDuplicateReviewsForSessionRow =
    ImportDuplicateReviewsForSessionRow(
        subjectCandidateId = ImportCandidateId(subject_candidate_id),
        review =
            ImportDuplicateReviewRow(
                duplicateCandidateId = ImportDuplicateCandidateId(candidate_id),
                kind = kind,
                comparisonFingerprint = comparison_fingerprint,
                comparisonSnapshot = comparison_snapshot,
                latestStatus =
                    ImportDuplicateStatus.valueOf(
                        requireNotNull(latest_status) { "duplicate candidate has no status row" },
                    ),
                reviewDecision = review_decision,
                reviewReasonToken = review_reason_token,
                reviewedAt = reviewed_at,
                possibleExistingSource =
                    existing_source_id?.let { existingSourceId ->
                        ImportDuplicatePossibleExistingSourceFacts(
                            sourceId = ImportSourceId(existingSourceId),
                            amountMinor = existing_amount_minor,
                            currencyCode = existing_currency_code,
                            currencyPrecision = existing_currency_precision?.toInt(),
                            occurredAt = existing_occurred_at,
                            directionToken = existing_direction_token,
                            statusToken = existing_status_token,
                        )
                    },
            ),
    )

/**
 * The structural column projection shared byte-for-byte by the generated row types of
 * `importReviewRowsForLedger` and `importReviewRowForCandidate` (A-PERF: the targeted detail
 * projection kept the list query's exact column list, so one fold serves both reads). The
 * generated SQLDelight row classes are final and structurally unrelated at the Kotlin type
 * level, so both read paths widen their rows through these constructors into this private
 * holder — the widening is total (every column is listed), so any future column drift between
 * the two queries breaks compilation here rather than the fold.
 */
private data class ImportReviewRowColumns(
    val candidate_id: String,
    val candidate_kind: String,
    val confidence: String,
    val input_ref: String,
    val amount_minor: Long?,
    val currency_code: String?,
    val currency_precision: Long?,
    val occurred_at: String?,
    val direction_token: String?,
    val status_token: String?,
    val funding_state: String,
    val completeness: String,
    val content_hash: String,
    val candidate_status: String?,
    val requires_confirmation: Boolean,
    val duplicate_candidate_id: String?,
    val duplicate_latest_status: String?,
    val payment_profile_variant: String?,
    val payment_profile_asset_leg_kind_token: String?,
    val payment_profile_credit_leg_kind_token: String?,
    // P8-01a i3a (spec section 2.7): the subject evidence id plus the derived active-link marker.
    val evidence_id: String?,
    val used_for_reconciliation: Boolean,
    // D-372 batch 2c: latest route revision plus the session-row facts, shared by all five reads.
    val route_sequence: Long?,
    val route_kind: String?,
    val route_category_id: String?,
    val route_funding_account_id: String?,
    val route_from_account_id: String?,
    val route_to_account_id: String?,
    val route_review_flags: String?,
    // D-372 batch 3 C1: the refund route's original (shared by all five reads) and the inherited
    // exact expense category derived from it (the persisted route.category_id stays NULL).
    val route_original_transaction_id: String?,
    val route_inherited_category_id: String?,
    val candidate_rule: String,
    val session_format_id: String?,
    val session_default_selected: Long?,
    // D-372 batch 3: the refund-income discriminator is the source funding rule, shared by all
    // five reads so a restored session (or a v40 row with no item row) still proves its origin.
    val source_funding_rule_id: String,
    val session_selected_override: Long?,
    val session_record_ordinal: Long?,
    val session_diagnostic_code: String?,
    // D-376 batch 1: the source row's display-only readable texts (all five nullable).
    val source_counterparty_text: String?,
    val source_item_text: String?,
    val source_payment_method_text: String?,
    val source_remark_text: String?,
    val source_account_link_key: String?,
)

private fun com.unifiedledger.data.db.ImportReviewRowsForLedger.toColumns(): ImportReviewRowColumns =
    ImportReviewRowColumns(
        candidate_id,
        candidate_kind,
        confidence,
        input_ref,
        amount_minor,
        currency_code,
        currency_precision,
        occurred_at,
        direction_token,
        status_token,
        funding_state,
        completeness,
        content_hash,
        candidate_status,
        requires_confirmation,
        duplicate_candidate_id,
        duplicate_latest_status,
        payment_profile_variant,
        payment_profile_asset_leg_kind_token,
        payment_profile_credit_leg_kind_token,
        evidence_id,
        used_for_reconciliation,
        route_sequence,
        route_kind,
        route_category_id,
        route_funding_account_id,
        route_from_account_id,
        route_to_account_id,
        route_review_flags,
        route_original_transaction_id,
        route_inherited_category_id,
        candidate_rule,
        session_format_id,
        session_default_selected,
        source_funding_rule_id,
        session_selected_override,
        session_record_ordinal,
        session_diagnostic_code,
        // D-376 batch 1: display-only readable texts, shared by all five review reads.
        source_counterparty_text,
        source_item_text,
        source_payment_method_text,
        source_remark_text,
        source_account_link_key,
    )

private fun com.unifiedledger.data.db.ImportReviewRowForCandidate.toColumns(): ImportReviewRowColumns =
    ImportReviewRowColumns(
        candidate_id,
        candidate_kind,
        confidence,
        input_ref,
        amount_minor,
        currency_code,
        currency_precision,
        occurred_at,
        direction_token,
        status_token,
        funding_state,
        completeness,
        content_hash,
        candidate_status,
        requires_confirmation,
        duplicate_candidate_id,
        duplicate_latest_status,
        payment_profile_variant,
        payment_profile_asset_leg_kind_token,
        payment_profile_credit_leg_kind_token,
        evidence_id,
        used_for_reconciliation,
        route_sequence,
        route_kind,
        route_category_id,
        route_funding_account_id,
        route_from_account_id,
        route_to_account_id,
        route_review_flags,
        route_original_transaction_id,
        route_inherited_category_id,
        candidate_rule,
        session_format_id,
        session_default_selected,
        source_funding_rule_id,
        session_selected_override,
        session_record_ordinal,
        session_diagnostic_code,
        // D-376 batch 1: display-only readable texts, shared by all five review reads.
        source_counterparty_text,
        source_item_text,
        source_payment_method_text,
        source_remark_text,
        source_account_link_key,
    )

/**
 * P7-04 OOM fix (design spec 2.3 point 1, D-168): the additive third overload for the generated
 * row type of the paged list query. The paged query keeps the list query's exact 20-column
 * SELECT shape, so this widening is the same mechanical expansion as the two overloads above;
 * the fold (`toImportReviewRow` / `foldDuplicateStatus`) is untouched and shared.
 */
private fun com.unifiedledger.data.db.ImportReviewRowsForLedgerPage.toColumns(): ImportReviewRowColumns =
    ImportReviewRowColumns(
        candidate_id,
        candidate_kind,
        confidence,
        input_ref,
        amount_minor,
        currency_code,
        currency_precision,
        occurred_at,
        direction_token,
        status_token,
        funding_state,
        completeness,
        content_hash,
        candidate_status,
        requires_confirmation,
        duplicate_candidate_id,
        duplicate_latest_status,
        payment_profile_variant,
        payment_profile_asset_leg_kind_token,
        payment_profile_credit_leg_kind_token,
        evidence_id,
        used_for_reconciliation,
        route_sequence,
        route_kind,
        route_category_id,
        route_funding_account_id,
        route_from_account_id,
        route_to_account_id,
        route_review_flags,
        route_original_transaction_id,
        route_inherited_category_id,
        candidate_rule,
        session_format_id,
        session_default_selected,
        source_funding_rule_id,
        session_selected_override,
        session_record_ordinal,
        session_diagnostic_code,
        // D-376 batch 1: display-only readable texts, shared by all five review reads.
        source_counterparty_text,
        source_item_text,
        source_payment_method_text,
        source_remark_text,
        source_account_link_key,
    )

/**
 * P7-04 B1/B4 windowed read (design D-5): the generated row type of the session page query. Its
 * column list is the ledger page query's list, so this widening is the same mechanical expansion
 * as the overload above — any column drift between the two queries breaks compilation here instead
 * of silently folding a differently-shaped row.
 */
private fun com.unifiedledger.data.db.ImportReviewRowsForSessionPage.toColumns(): ImportReviewRowColumns =
    ImportReviewRowColumns(
        candidate_id,
        candidate_kind,
        confidence,
        input_ref,
        amount_minor,
        currency_code,
        currency_precision,
        occurred_at,
        direction_token,
        status_token,
        funding_state,
        completeness,
        content_hash,
        candidate_status,
        requires_confirmation,
        duplicate_candidate_id,
        duplicate_latest_status,
        payment_profile_variant,
        payment_profile_asset_leg_kind_token,
        payment_profile_credit_leg_kind_token,
        evidence_id,
        used_for_reconciliation,
        route_sequence,
        route_kind,
        route_category_id,
        route_funding_account_id,
        route_from_account_id,
        route_to_account_id,
        route_review_flags,
        route_original_transaction_id,
        route_inherited_category_id,
        candidate_rule,
        session_format_id,
        session_default_selected,
        source_funding_rule_id,
        session_selected_override,
        session_record_ordinal,
        session_diagnostic_code,
        // D-376 batch 1: display-only readable texts, shared by all five review reads.
        source_counterparty_text,
        source_item_text,
        source_payment_method_text,
        source_remark_text,
        source_account_link_key,
    )

/**
 * P7-04 B1/B4 windowed read, D-8 second slice (design spec §14; D-321): the generated row type of
 * the candidate-id-set query `importReviewRowsForCandidates`. Its column list is the ledger page
 * query's list, so this widening is the same mechanical expansion as the overloads above — any
 * column drift between the queries breaks compilation here instead of silently folding a
 * differently-shaped row.
 */
private fun com.unifiedledger.data.db.ImportReviewRowsForCandidates.toColumns(): ImportReviewRowColumns =
    ImportReviewRowColumns(
        candidate_id,
        candidate_kind,
        confidence,
        input_ref,
        amount_minor,
        currency_code,
        currency_precision,
        occurred_at,
        direction_token,
        status_token,
        funding_state,
        completeness,
        content_hash,
        candidate_status,
        requires_confirmation,
        duplicate_candidate_id,
        duplicate_latest_status,
        payment_profile_variant,
        payment_profile_asset_leg_kind_token,
        payment_profile_credit_leg_kind_token,
        evidence_id,
        used_for_reconciliation,
        route_sequence,
        route_kind,
        route_category_id,
        route_funding_account_id,
        route_from_account_id,
        route_to_account_id,
        route_review_flags,
        route_original_transaction_id,
        route_inherited_category_id,
        candidate_rule,
        session_format_id,
        session_default_selected,
        source_funding_rule_id,
        session_selected_override,
        session_record_ordinal,
        session_diagnostic_code,
        // D-376 batch 1: display-only readable texts, shared by all five review reads.
        source_counterparty_text,
        source_item_text,
        source_payment_method_text,
        source_remark_text,
        source_account_link_key,
    )

private fun ImportReviewRowColumns.toImportReviewRow(
    groupedRows: List<ImportReviewRowColumns>,
): ImportReviewRow {
    val latestDuplicateStatuses =
        groupedRows
            .filter { it.duplicate_candidate_id != null }
            .mapNotNull { it.duplicate_latest_status }
    return ImportReviewRow(
        candidateId = ImportCandidateId(candidate_id),
        candidateKind = candidate_kind,
        sourceInputRef = input_ref,
        amountMinor = amount_minor,
        currencyCode = currency_code,
        currencyPrecision = currency_precision?.toInt(),
        occurredAt = occurred_at,
        directionToken = direction_token,
        statusToken = status_token,
        fundingState = ImportFundingState.valueOf(funding_state),
        completeness =
            when (completeness) {
                "valid_complete" -> ImportCompleteness.VALID_COMPLETE
                "valid_incomplete" -> ImportCompleteness.VALID_INCOMPLETE
                else -> throw IllegalStateException("unknown import completeness token: $completeness")
            },
        contentHash = content_hash,
        candidateStatus =
            requireNotNull(candidate_status) {
                "import candidate $candidate_id has no status history row"
            },
        requiresConfirmation = requires_confirmation,
        confidence = confidence,
        duplicateStatus = foldDuplicateStatus(latestDuplicateStatuses),
        paymentProfileVariant = payment_profile_variant,
        paymentProfileAssetLegKindToken = payment_profile_asset_leg_kind_token,
        paymentProfileCreditLegKindToken = payment_profile_credit_leg_kind_token,
        evidenceId = evidence_id,
        usedForReconciliation = used_for_reconciliation,
        route = toRouteProjection(),
        // The rule token only matters to the repair-entry eligibility as the self-entry marker;
        // every other rule is the record-kind storage value and carries no display meaning, so it
        // stays out of the row and the pre-2c fixtures keep their equality.
        candidateRule = candidate_rule.takeIf { it == "self_entry_v1" },
        sessionFormatId = session_format_id,
        sessionDefaultSelected = session_default_selected?.let { it != 0L },
        // D-372 batch 5: the explicit override stays nullable so "never touched" (every pre-v41
        // row) is distinct from an explicit false; the ordinal is the key of a selection write.
        sessionSelectedOverride = session_selected_override?.let { it != 0L },
        // A stored ordinal outside the Int range must fail loud (via
        // `importReviewSessionOrdinal`) instead of silently colliding two physical rows onto one
        // ordinal; the read-failure mapping above turns it into the typed unavailable result.
        sessionRecordOrdinal = importReviewSessionOrdinal(session_record_ordinal),
        // Only a `review:` marker is a review fact; any other stored diagnostic_code is a real
        // diagnostic and must never render as a review explanation.
        sessionReviewMarker = session_diagnostic_code?.takeIf { it.startsWith(IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX) },
        // D-372 batch 3: the refund discriminator is the source fact, not the session marker
        // (a restored session or an older v40 row may have no item row).
        fundingRuleId = source_funding_rule_id,
        readableFields = toReadableFields(),
    )
}

/**
 * D-376 batch 1: the null-carrier rule. A v42 (or otherwise legacy) row carries five NULLs and
 * must read back as `null`, not as an empty carrier, so existing row equality stays unchanged.
 */
private fun ImportReviewRowColumns.toReadableFields(): ImportReadableFields? {
    if (source_counterparty_text == null &&
        source_item_text == null &&
        source_payment_method_text == null &&
        source_remark_text == null &&
        source_account_link_key == null
    ) {
        return null
    }
    return ImportReadableFields(
        counterpartyText = source_counterparty_text,
        itemText = source_item_text,
        paymentMethodText = source_payment_method_text,
        remarkText = source_remark_text,
        accountLinkKey = source_account_link_key,
    )
}

private fun ImportReviewRowColumns.toRouteProjection(): ImportRouteProjection? {
    val sequence = route_sequence ?: return null
    val kind = ImportRouteKind.fromStorage(route_kind) ?: return null
    return ImportRouteProjection(
        sequence = sequence.toInt(),
        kind = kind,
        categoryId = route_category_id,
        fundingAccountId = route_funding_account_id,
        fromAccountId = route_from_account_id,
        toAccountId = route_to_account_id,
        reviewFlags = route_review_flags,
        originalTransactionId = route_original_transaction_id,
        inheritedCategoryId = route_inherited_category_id,
    )
}

private fun foldDuplicateStatus(tokens: List<String>): ImportDuplicateStatus? =
    tokens
        .map { ImportDuplicateStatus.valueOf(it) }
        .minByOrNull { it.foldPriority() }

private fun ImportDuplicateStatus.foldPriority(): Int =
    when (this) {
        ImportDuplicateStatus.CONFIRMED_DUPLICATE -> 0
        ImportDuplicateStatus.DEFERRED -> 1
        ImportDuplicateStatus.CONFIRMED_DISTINCT -> 2
        ImportDuplicateStatus.DISMISSED_LOOKALIKE -> 3
        ImportDuplicateStatus.REJECTED -> 4
    }
