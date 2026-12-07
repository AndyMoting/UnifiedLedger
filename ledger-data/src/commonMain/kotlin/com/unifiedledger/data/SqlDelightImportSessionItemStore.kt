package com.unifiedledger.data

import com.unifiedledger.application.IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionHeaderConflictException
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionListPage
import com.unifiedledger.application.ImportSessionManagementPort
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionRecoveryPort
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 2b/5: the `import_session` and `import_session_item` writer, and the batch-5 read
 * that rebuilds a session from what it persisted.
 *
 * Each row carries its own disposition and initial selection. An intaken row stores its review
 * marker in `diagnostic_code` because the parser's review flag must not enter the diagnostic
 * stream — a diagnostic demotes a complete row to VALID_INCOMPLETE and would make the row
 * unconfirmable — while a rejected or failed row stores its safe-location diagnostic columns.
 * The header is written even for an empty session so `expected_record_count` always describes
 * the parsed physical rows.
 *
 * Batch 5 orders the writes the way a restartable session needs. [recordSessionHeader] commits
 * the header before the first source dispatch, so a crash after it still leaves the row count
 * the pick had. [recordSessionItemProgress] then appends the known dispositions in bounded
 * batches, one transaction per batch. Both are idempotent on the natural key: a replayed pick
 * keeps the first header and the first rows, which is what preserves the user's stored selection.
 *
 * Before writing a batch, the ordinals must be unique within it and non-negative, and a non-null
 * review marker must carry the `review:` prefix: any mismatch is a programming error that would
 * make the session disagree with its rows or fake a diagnostic, so it fails closed with zero
 * writes rather than storing a partial session. The one-step form [recordSessionItems] keeps its
 * pre-batch contract, including the item-count-equals-header check that a bounded batch cannot
 * make on its own.
 *
 * [readSession] adds no state: it reads the two session tables plus the spine's own source rows
 * and receipts (schema v40, zero DDL) in one snapshot. A record the session stored is reported as
 * persisted, a record it never stored is rebuilt when its source and receipt prove the intake,
 * a source row whose receipt does not prove it is listed as unproven, and the rest are counted as
 * unlocated. Nothing is inferred past that evidence.
 *
 * [loadSessionPage] and [loadSessionDetail] back the management entry: a keyset page over the
 * headers merged with the header-less source groups, and one opened session. Both read only the
 * evidence classes above, so a restore says what the ledger actually holds (a confirmed row needs
 * no re-authorization, every other intaken row is exactly the remaining work) instead of trusting
 * a draft or a selection.
 */
class SqlDelightImportSessionItemStore(
    private val database: LedgerDatabase,
) : ImportSessionItemPort,
    ImportSessionRecoveryPort,
    ImportSessionManagementPort {
    override fun recordSessionHeader(
        ledgerId: LedgerId,
        inputRef: String,
        formatId: String,
        expectedRecordCount: Int,
        createdAt: String,
    ) {
        database.transaction {
            writeHeaderIfAbsent(ledgerId, inputRef, formatId, expectedRecordCount, createdAt)
        }
    }

    override fun recordSessionItems(
        ledgerId: LedgerId,
        inputRef: String,
        formatId: String,
        expectedRecordCount: Int,
        createdAt: String,
        items: List<ImportSessionItemWrite>,
    ) {
        require(items.size == expectedRecordCount) {
            "session item count must equal expected_record_count"
        }
        validateItems(items)
        database.transaction {
            writeHeaderIfAbsent(ledgerId, inputRef, formatId, expectedRecordCount, createdAt)
            insertItems(ledgerId, inputRef, items)
        }
    }

    override fun recordSessionItemProgress(
        ledgerId: LedgerId,
        inputRef: String,
        items: List<ImportSessionItemWrite>,
    ) {
        require(items.isNotEmpty()) { "a session item batch must carry at least one row" }
        validateItems(items)
        database.transaction {
            insertItems(ledgerId, inputRef, items)
        }
    }

    override fun ownerRequestId(
        ledgerId: LedgerId,
        sourceId: String,
    ): String? =
        database.ledgerQueries
            .selectImportSourceOwnerRequest(ledgerId.value, sourceId)
            .executeAsOneOrNull()

    override fun readSession(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionRecovery? =
        // One read transaction: the header, the stored rows and the receipts come from a single
        // snapshot, so a concurrent write can never produce a session whose parts disagree.
        database.transactionWithResult(noEnclosing = true) {
            val header =
                database.ledgerQueries
                    .selectImportSession(ledgerId.value, inputRef)
                    .executeAsOneOrNull()
                    ?: return@transactionWithResult null
            val storedRows = database.ledgerQueries.selectImportSessionItems(ledgerId.value, inputRef).executeAsList()
            val receiptRows = database.ledgerQueries.selectImportSessionSourceReceipts(ledgerId.value, inputRef).executeAsList()

            val storedByOrdinal = firstRowByOrdinal(storedRows.map { it.record_ordinal to it })
            val receiptByOrdinal =
                firstRowByOrdinal(
                    receiptRows.map {
                        it.record_ordinal to
                            ReceiptFact(
                                ownerRequestId = it.owner_request_id,
                                sourceId = it.source_id,
                                fundingState = it.funding_state,
                                outcome = it.outcome,
                                receiptSourceId = it.receipt_source_id,
                                confirmedTransactionId = it.confirmed_transaction_id,
                                confirmedAt = it.confirmed_at,
                                confirmedEffective = it.confirmed_effective?.let { flag -> flag != 0L },
                            )
                    },
                )
            val expected = header.expected_record_count
            // Only the ordinals the session can actually see: the ones it stored and the ones the
            // spine committed. Physical ordinals are sparse (the parsers keep a record's physical
            // ordinal and skip blank lines without renumbering), and the header count is a count,
            // not an ordinal bound — so enumerating `0 until expected` would invent rows and, on a
            // database whose count was inflated, allocate a list sized by it.
            val ordinals =
                buildSet {
                    addAll(storedByOrdinal.keys)
                    addAll(receiptByOrdinal.keys)
                }

            val items = mutableListOf<ImportSessionItemRecord>()
            val unproven = mutableListOf<ImportSessionUnprovenRow>()
            for (ordinal in ordinals.sorted()) {
                val stored = storedByOrdinal[ordinal]
                if (stored != null) {
                    val code = stored.diagnostic_code
                    val marker = code?.takeIf { it.startsWith(IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX) }
                    items +=
                        ImportSessionItemRecord(
                            recordOrdinal = ordinalOf(ordinal),
                            disposition = dispositionOf(stored.intake_disposition),
                            selected = stored.selected != 0L,
                            intakeRequestId = stored.intake_request_id,
                            sourceId = stored.source_id,
                            reviewMarker = marker,
                            diagnosticCode = code?.takeUnless { it.startsWith(IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX) },
                            diagnosticSeverity = stored.diagnostic_severity,
                            diagnosticScope = stored.diagnostic_scope,
                            diagnosticFieldRole = stored.diagnostic_field_role,
                            provenance = ImportSessionItemProvenance.PERSISTED,
                            confirmedTransactionId = stored.confirmed_transaction_id,
                            confirmedAt = stored.confirmed_at,
                            // The effective state rides the confirmation, which the receipt read
                            // joined for this ordinal's source; a stored row whose source is not
                            // readable here keeps null instead of a guessed flag.
                            confirmedEffective = receiptByOrdinal[ordinal]?.confirmedEffective,
                        )
                    continue
                }
                // By construction this ordinal is not stored, so the set above only holds it
                // because a source row carried it: read that fact directly instead of inventing a
                // second "nothing here" state.
                val source = receiptByOrdinal.getValue(ordinal)
                // Only a receipt that exists and names this very source proves the commit; a
                // source row alone is a claim, not a receipt. The ordinal is listed, never claimed,
                // and never folded into the unlocated count.
                if (source.outcome == null || source.receiptSourceId != source.sourceId) {
                    unproven += ImportSessionUnprovenRow(ordinalOf(ordinal), source.sourceId)
                    continue
                }
                // The spine committed this row and its receipt proves it. The selection is not
                // recovered: the session never stored one, so these remaining rows stay unselected
                // until the user re-authorizes them (D-146 Q09.3/Q10.2).
                items +=
                    ImportSessionItemRecord(
                        recordOrdinal = ordinalOf(ordinal),
                        disposition =
                            if (source.fundingState == ImportFundingState.NO_FUNDS.name) {
                                ImportSessionItemDisposition.SKIPPED_NO_FUNDS
                            } else {
                                ImportSessionItemDisposition.INTAKEN
                            },
                        selected = false,
                        intakeRequestId = source.ownerRequestId,
                        sourceId = source.sourceId,
                        provenance = ImportSessionItemProvenance.RECOVERED_FROM_RECEIPT,
                        confirmedTransactionId = source.confirmedTransactionId,
                        confirmedAt = source.confirmedAt,
                        confirmedEffective = source.confirmedEffective,
                    )
            }

            val accounted = items.size + unproven.size
            // A record whose ordinal cannot be located is only counted: the difference between the
            // header's count and what the session can point at, never a made-up ordinal. A legacy
            // header claims no count, so it also claims nothing is missing.
            val unlocated = expected?.let { (it - accounted).coerceAtLeast(0L) } ?: 0L
            ImportSessionRecovery(
                inputRef = header.input_ref,
                formatId = header.format_id,
                expectedRecordCount = expected,
                createdAt = header.created_at,
                items = items,
                unprovenRows = unproven,
                unlocatedRecordCount = unlocated,
            )
        }

    override fun loadSessionPage(
        ledgerId: LedgerId,
        pageSize: Long,
        afterInputRef: String,
    ): ImportSessionListPage {
        require(pageSize >= 1) { "pageSize must be at least 1" }
        val limit = pageSize.coerceAtMost(Int.MAX_VALUE.toLong())
        return database.transactionWithResult(noEnclosing = true) {
            val headed =
                database.ledgerQueries
                    .selectImportSessionManagementPage(ledgerId.value, afterInputRef, limit)
                    .executeAsList()
                    .map {
                        ImportSessionListItem(
                            inputRef = it.input_ref,
                            formatId = it.format_id,
                            expectedRecordCount = it.expected_record_count,
                            createdAt = it.created_at,
                            recordedItemCount = narrowedInt(it.recorded_item_count, "recorded_item_count"),
                            sourceRecordCount = narrowedInt(it.source_record_count, "source_record_count"),
                            headerBacked = true,
                        )
                    }
            val aggregated =
                database.ledgerQueries
                    .selectUnrecordedImportSourceSessionPage(ledgerId.value, afterInputRef, limit)
                    .executeAsList()
                    .map {
                        ImportSessionListItem(
                            inputRef = it.input_ref,
                            formatId = null,
                            expectedRecordCount = null,
                            createdAt = null,
                            recordedItemCount = 0,
                            sourceRecordCount = narrowedInt(it.source_record_count, "source_record_count"),
                            headerBacked = false,
                        )
                    }
            // Both reads are ascending and bounded by the same limit, so the merge is one stable
            // keyset walk and the merged page is never larger than the requested size.
            val merged = (headed + aggregated).sortedBy { it.inputRef }.take(limit.toInt())
            ImportSessionListPage(
                sessions = merged,
                nextAfterInputRef = if (merged.size.toLong() < pageSize) null else merged.lastOrNull()?.inputRef,
            )
        }
    }

    override fun loadSessionDetail(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionDetail? {
        // A headed session is the frozen recovery projection. The header-less fallback below runs
        // only when no header exists, and product wiring never adds a header to an existing handle
        // afterwards (a pick mints a fresh handle and writes its header before any source), so the
        // two snapshots cannot describe different session shapes.
        readSession(ledgerId, inputRef)?.let { return ImportSessionDetail.Recorded(it) }
        return database.transactionWithResult(noEnclosing = true) {
            val facts =
                firstRowByOrdinal(
                    database.ledgerQueries
                        .selectImportSessionSourceReceipts(ledgerId.value, inputRef)
                        .executeAsList()
                        .map {
                            it.record_ordinal to
                                ReceiptFact(
                                    ownerRequestId = it.owner_request_id,
                                    sourceId = it.source_id,
                                    fundingState = it.funding_state,
                                    outcome = it.outcome,
                                    receiptSourceId = it.receipt_source_id,
                                    confirmedTransactionId = it.confirmed_transaction_id,
                                    confirmedAt = it.confirmed_at,
                                    confirmedEffective = it.confirmed_effective?.let { flag -> flag != 0L },
                                )
                        },
                )
            if (facts.isEmpty()) {
                null
            } else {
                val items = mutableListOf<ImportSessionItemRecord>()
                val unproven = mutableListOf<ImportSessionUnprovenRow>()
                for (ordinal in facts.keys.sorted()) {
                    val fact = facts.getValue(ordinal)
                    if (fact.outcome == null || fact.receiptSourceId != fact.sourceId) {
                        unproven += ImportSessionUnprovenRow(ordinalOf(ordinal), fact.sourceId)
                        continue
                    }
                    items +=
                        ImportSessionItemRecord(
                            recordOrdinal = ordinalOf(ordinal),
                            disposition =
                                if (fact.fundingState == ImportFundingState.NO_FUNDS.name) {
                                    ImportSessionItemDisposition.SKIPPED_NO_FUNDS
                                } else {
                                    ImportSessionItemDisposition.INTAKEN
                                },
                            selected = false,
                            intakeRequestId = fact.ownerRequestId,
                            sourceId = fact.sourceId,
                            provenance = ImportSessionItemProvenance.RECOVERED_FROM_RECEIPT,
                            confirmedTransactionId = fact.confirmedTransactionId,
                            confirmedAt = fact.confirmedAt,
                            confirmedEffective = fact.confirmedEffective,
                        )
                }
                ImportSessionDetail.Aggregated(
                    inputRef = inputRef,
                    items = items,
                    unprovenRows = unproven,
                )
            }
        }
    }

    /**
     * Writes the header unless the same `(ledger, input_ref)` already has one. A repeated write
     * with the same format and count is the replay case and stays a no-op (the first header and
     * the creation time it recorded win). A repeated write that disagrees on either is an
     * identity conflict — the handle now names a different session — so it fails closed before
     * anything is written instead of letting a second pick pollute the first session's header.
     */
    private fun writeHeaderIfAbsent(
        ledgerId: LedgerId,
        inputRef: String,
        formatId: String,
        expectedRecordCount: Int,
        createdAt: String,
    ) {
        val existing =
            database.ledgerQueries
                .selectImportSession(ledgerId.value, inputRef)
                .executeAsOneOrNull()
        if (existing != null) {
            if (existing.format_id != formatId || existing.expected_record_count != expectedRecordCount.toLong()) {
                throw ImportSessionHeaderConflictException("session header already describes a different format or physical-row count")
            }
            return
        }
        database.ledgerQueries.insertImportSession(
            ledger_id = ledgerId.value,
            input_ref = inputRef,
            format_id = formatId,
            expected_record_count = expectedRecordCount.toLong(),
            created_at = createdAt,
        )
    }

    /**
     * The first row per ordinal. The session tables key an ordinal exactly once per
     * `(ledger, input_ref)` and the reads are ordinal-ordered, so this only pins the choice if a
     * hand-edited database ever holds two rows: the first is kept and the item still wins over
     * any receipt fact for the same ordinal.
     */
    private fun <T> firstRowByOrdinal(rows: List<Pair<Long, T>>): Map<Long, T> =
        buildMap {
            rows.forEach { (ordinal, row) -> putIfAbsent(ordinal, row) }
        }

    /** The receipt-bearing facts of one committed source row. */
    private data class ReceiptFact(
        val ownerRequestId: String,
        val sourceId: String,
        val fundingState: String,
        val outcome: String?,
        val receiptSourceId: String?,
        val confirmedTransactionId: String?,
        val confirmedAt: String?,
        val confirmedEffective: Boolean?,
    )

    /**
     * The record ordinal is a physical row index produced by the parsers (bounded by their own
     * physical-row limit), so it belongs in an `Int`; the shared fail-loud narrowing lives in
     * `SqliteNarrowing.kt`.
     */
    private fun ordinalOf(stored: Long): Int = narrowedInt(stored, "record_ordinal")

    private fun insertItems(
        ledgerId: LedgerId,
        inputRef: String,
        items: List<ImportSessionItemWrite>,
    ) {
        items.forEach { item ->
            database.ledgerQueries.insertImportSessionItem(
                ledger_id = ledgerId.value,
                input_ref = inputRef,
                record_ordinal = item.recordOrdinal.toLong(),
                intake_request_id = item.intakeRequestId,
                source_id = item.sourceId,
                intake_disposition = item.disposition.storageValue,
                selected = if (item.selected) 1L else 0L,
                diagnostic_code = item.reviewMarker ?: item.diagnosticCode,
                diagnostic_severity = item.diagnosticSeverity,
                diagnostic_scope = item.diagnosticScope,
                diagnostic_field_role = item.diagnosticFieldRole,
            )
        }
    }

    private fun validateItems(items: List<ImportSessionItemWrite>) {
        require(items.map { it.recordOrdinal }.toSet().size == items.size) {
            "record_ordinal must be unique within one session"
        }
        items.forEach { item ->
            require(item.recordOrdinal >= 0) { "record_ordinal must be non-negative" }
            // The write type is declared in another module, so its property is not smart-castable;
            // read it once into a local stable value and check that.
            val reviewMarker = item.reviewMarker
            require(reviewMarker == null || reviewMarker.startsWith(IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX)) {
                "review marker must carry the review: prefix"
            }
        }
    }

    /** The stored value is CHECK-constrained to the four dispositions; a new one is a bug. */
    private fun dispositionOf(value: String): ImportSessionItemDisposition =
        ImportSessionItemDisposition.entries.firstOrNull { it.storageValue == value }
            ?: error("unknown intake_disposition value")
}
