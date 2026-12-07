package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 2b closure: the one discriminator in front of an `import_session_item`
 * `diagnostic_code` value that actually holds a parser review marker (`review:refund-marker`),
 * so the later UI slice can tell it apart from a real diagnostic code. This constant is the
 * single application-level source for the prefix.
 */
const val IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX: String = "review:"

/**
 * D-372 batch 5: how many known physical-row dispositions one session-item write carries.
 *
 * One row-per-transaction would pay one commit per physical row, and the batch size is set against
 * the PARSED-ROW bound, not the accepted-record cap: the parsers admit up to 10,000 physical rows
 * for WeChat and 20,000 for the other formats, while the L2 bound (D-146 Q08.2) caps accepted
 * records at 10,000. A bounded batch keeps the session-item IO proportional to the row count at a
 * fraction of that (at most 40 batches for a full parsed pick) while still moving each known
 * disposition to storage as soon as it is known. The price is the crash window: a process death can
 * lose the dispositions of the last, not-yet-flushed batch — at most this many rows — and those
 * records then surface either as rows rebuilt from their spine receipt
 * ([ImportSessionItemProvenance.RECOVERED_FROM_RECEIPT]) or as part of the unlocated count of
 * [ImportSessionRecovery], never as invented ordinals.
 */
const val IMPORT_SESSION_ITEM_FLUSH_BATCH: Int = 500

/**
 * D-372 batch 5: a header write disagreed with the stored header for the same
 * `(ledgerId, inputRef)` — the handle now names a different pick (another format or another
 * physical-record count).
 *
 * This is an identity conflict, not a storage verdict: no retry of the same call can make it
 * true, and reporting it as a storage failure would invite exactly that retry. The intake
 * therefore lets it escape to the caller, the same way an unknown format identifier does.
 */
class ImportSessionHeaderConflictException(
    message: String,
) : IllegalStateException(message)

/**
 * D-372 batch 2b/5: the one production writer of `import_session` and `import_session_item`.
 *
 * The tables record one live intake session and every physical source row of it (D-372 v39
 * base), so the header's `expected_record_count` and the item rows stay in agreement. The
 * parser's row review marker must not ride `diagnostics` — a diagnostic would demote a complete
 * row to VALID_INCOMPLETE and make it unconfirmable — so the marker persists in the table's
 * `diagnostic_code` column behind [IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX], and a rejected
 * row's safe-location diagnostic fills the other diagnostic columns.
 *
 * Batch 5 splits the write into the order a restartable session needs:
 *
 * 1. [recordSessionHeader] runs once, after the parse and the accepted-record bound, before the
 *    first source dispatch. From that point a crash leaves a header that states how many
 *    physical rows the pick had, so recovery can tell a lost row from a row that never existed.
 * 2. [recordSessionItemProgress] appends the known dispositions in bounded batches while the
 *    dispatch runs.
 *
 * Both writes are idempotent on the tables' natural keys: a replayed pick keeps the first
 * header and the first row, so the user's stored selection survives a retry. A header write that
 * disagrees with the stored one on format or count is an identity conflict and fails closed
 * instead of letting a second pick rewrite the session. A caller that can still write the whole
 * session in one step keeps [recordSessionItems]; its header-and-rows atomicity is unchanged.
 *
 * The port stays optional on the orchestrator: a null port leaves every arm byte-identical to
 * the pre-batch behaviour, so a construction that has not opted in writes no session row.
 */
interface ImportSessionItemPort {
    /**
     * Writes the session header before the first source dispatch: `live_intake`, the count of
     * parsed physical rows, the format and the audit time. [expectedRecordCount] may be 0 for a
     * pick whose every row the parser rejected. An existing header for the same
     * `(ledgerId, inputRef)` is kept as written, so a replayed pick never rewrites the count or
     * the creation time it first recorded.
     *
     * A raised exception means the header did not land; the caller surfaces its typed storage
     * failure before any source dispatch, so a session it cannot describe is never started. A
     * header that disagrees with the stored one raises [ImportSessionHeaderConflictException]
     * instead: that is an identity conflict the caller must not retry as a storage failure.
     */
    fun recordSessionHeader(
        ledgerId: LedgerId,
        inputRef: String,
        formatId: String,
        expectedRecordCount: Int,
        createdAt: String,
    )

    /**
     * Records every physical row of one intake call in a single transaction. [expectedRecordCount]
     * is the number of physical records the dispatch parsed (the session header's `live_intake`
     * provenance requires it); [items] carries one entry per physical row, whatever its
     * disposition. An empty session still writes the header with `expected_record_count = 0`.
     *
     * This is the one-step form: a pick that is journalled per batch uses
     * [recordSessionHeader] plus [recordSessionItemProgress] instead. The header is written
     * first inside the same transaction, so the pre-batch single-write contract is unchanged.
     */
    fun recordSessionItems(
        ledgerId: LedgerId,
        inputRef: String,
        formatId: String,
        expectedRecordCount: Int,
        createdAt: String,
        items: List<ImportSessionItemWrite>,
    )

    /**
     * Appends one bounded batch of known row dispositions to an already written header
     * ([recordSessionHeader]). [items] must be non-empty and carry ordinals unique within the
     * batch; the dispatch emits them in ascending physical order, which is the order they land in.
     *
     * A batch is one transaction: it either stores every row of the batch or none. Rows already
     * stored for the same `(ledgerId, inputRef, recordOrdinal)` are kept as written — that is
     * what preserves the user's selection across a retry — so a batch may repeat ordinals it
     * wrote before without rewriting them.
     */
    fun recordSessionItemProgress(
        ledgerId: LedgerId,
        inputRef: String,
        items: List<ImportSessionItemWrite>,
    )

    /**
     * The request that owns an already-written source row (D-372 batch 2b closure). The
     * raw-identity replay result carries no receipt, so the session item's request id comes
     * from the source row's own claim. Null when the row is absent; a read failure is the
     * caller's typed storage failure.
     */
    fun ownerRequestId(
        ledgerId: LedgerId,
        sourceId: String,
    ): String?
}

/** The stored `intake_disposition` of one physical row; values mirror the table's CHECK. */
enum class ImportSessionItemDisposition(
    val storageValue: String,
) {
    INTAKEN("intaken"),
    PARSER_REJECTED("parser_rejected"),
    INTAKE_FAILED("intake_failed"),
    SKIPPED_NO_FUNDS("skipped_no_funds"),
}

/**
 * One physical row's session record. [intakeRequestId] and [sourceId] are the spine's own
 * receipt facts for an intaken row (the table's `intaken` CHECK requires both; the caller
 * fails closed instead of dropping such a row). [selected] is the row's initial selection:
 * only a complete intaken row starts selected, while the later UI may still override it
 * against the authoritative duplicate state. [reviewMarker] is the parser's marker token
 * already carrying [IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX]; [diagnosticCode] and its
 * siblings carry the safe-location diagnostic of a rejected or failed row.
 */
data class ImportSessionItemWrite(
    val recordOrdinal: Int,
    val disposition: ImportSessionItemDisposition,
    val selected: Boolean,
    val intakeRequestId: String? = null,
    val sourceId: String? = null,
    val reviewMarker: String? = null,
    val diagnosticCode: String? = null,
    val diagnosticSeverity: String? = null,
    val diagnosticScope: String? = null,
    val diagnosticFieldRole: String? = null,
)

/**
 * D-372 batch 5: how one row of a recovered session is known.
 *
 * The distinction is the evidence, not the preference: a persisted row carries what the intake
 * actually stored (including the user's selection), while a receipt-recovered row was never
 * recorded as a session row at all and is rebuilt from the spine's own committed source and
 * receipt.
 */
enum class ImportSessionItemProvenance {
    /** The row's own `import_session_item` exists; its stored selection is authoritative. */
    PERSISTED,

    /**
     * The row has no session item but its source row and that request's receipt exist, so the
     * intake committed. Recovered rows carry no selection: the user never stored one and the
     * D-372 batch-5 rule is that remaining items are explicitly re-authorized after a restart
     * (D-146 Q09.3/Q10.2), so they stay unselected here instead of inheriting a default that
     * looks like a user decision.
     */
    RECOVERED_FROM_RECEIPT,
}

/** One known physical row of a recovered session. */
data class ImportSessionItemRecord(
    val recordOrdinal: Int,
    val disposition: ImportSessionItemDisposition,
    val selected: Boolean,
    val intakeRequestId: String? = null,
    val sourceId: String? = null,
    val reviewMarker: String? = null,
    val diagnosticCode: String? = null,
    val diagnosticSeverity: String? = null,
    val diagnosticScope: String? = null,
    val diagnosticFieldRole: String? = null,
    val provenance: ImportSessionItemProvenance = ImportSessionItemProvenance.PERSISTED,
    /**
     * D-372 batch 5: the formal creation effect this row already produced, or null when
     * it has none yet. Read from `import_confirmation` (one creation confirmation per candidate),
     * never from a draft or a selection, so a restored session says what the ledger actually
     * holds: a row carrying a transaction needs no re-authorization, and every other intaken row
     * is exactly "awaiting the user's explicit authorization" (D-146 Q09.3/Q10.2).
     */
    val confirmedTransactionId: String? = null,
    /** When that confirmation happened, as stored; null exactly when [confirmedTransactionId] is null. */
    val confirmedAt: String? = null,
    /**
     * QR-06: whether that confirmed transaction is still effective — `transaction_effective_state`
     * joined to the confirmation, never a second predicate. Null exactly when the row has no
     * confirmation, so "no formal effect yet" (null) stays distinct from "its effect was voided"
     * (false). A restored session can therefore avoid re-authorizing a row whose transaction still
     * stands, and can say a confirmed row was undone.
     */
    val confirmedEffective: Boolean? = null,
)

/**
 * A physical ordinal the session can see but cannot prove: its `import_source_record` row
 * exists, yet the receipt of the request that owns it does not (or names a different source),
 * so the intake commit cannot be shown. The row is listed by its exact ordinal instead of being
 * claimed as intaken or folded into the unlocated count.
 */
data class ImportSessionUnprovenRow(
    val recordOrdinal: Int,
    val sourceId: String,
)

/**
 * D-372 batch 5: one session rebuilt from what it persisted plus the spine receipts that prove
 * the rest. Nothing here is inferred beyond that evidence.
 *
 * Physical ordinals are sparse, not a contiguous range: the parsers keep each record's physical
 * ordinal and skip blank lines without renumbering (Alipay, WeChat). [expectedRecordCount] is
 * therefore the number of parsed records, never an upper bound on an ordinal, and the read must
 * not enumerate `0 until expectedRecordCount` — doing so would both invent ordinals and allocate
 * a list sized by a value an external database could inflate. The three buckets account for the
 * records instead:
 *
 * - [items]: records the session stored, or the spine committed and its receipt proves.
 * - [unprovenRows]: records the session can locate but cannot prove.
 * - [unlocatedRecordCount]: `max(expectedRecordCount - accounted, 0)` records whose ordinal is
 *   unknown (a not-yet-flushed rejected row, a row the dispatch never reached). They are counted,
 *   never named, because nothing can locate them.
 *
 * [expectedRecordCount] is the stored `INTEGER` as written, or null for a `legacy_reconstructed`
 * header, which by definition cannot claim which rows it never stored.
 */
data class ImportSessionRecovery(
    val inputRef: String,
    val formatId: String,
    val expectedRecordCount: Long?,
    val createdAt: String,
    val items: List<ImportSessionItemRecord>,
    val unprovenRows: List<ImportSessionUnprovenRow>,
    val unlocatedRecordCount: Long,
) {
    /** Records this session can show, by stored item or by spine receipt. */
    val knownCount: Int get() = items.size

    /** Records this session can locate (known or unproven). */
    val accountedCount: Int get() = items.size + unprovenRows.size

    /** Known rows that already produced a formal transaction, so a restore need not re-authorize them. */
    val confirmedCount: Int get() = items.count { it.confirmedTransactionId != null }

    /**
     * QR-06: confirmed rows whose formal transaction a later void removed, so their formal effect
     * no longer stands. Exactly the count of [ImportSessionItemRecord.confirmedEffective] == false;
     * a row with no confirmation has null and is counted by neither this nor
     * [effectiveConfirmedCount]. The identity caveat on [effectiveConfirmedCount] applies to this
     * half too: a missing effective state makes the split undefined, so this count alone is not
     * the voided part of a total.
     */
    val voidedConfirmedCount: Int
        get() = items.count { it.confirmedTransactionId != null && it.confirmedEffective == false }

    /**
     * QR-06: confirmed rows whose formal transaction is still effective, so the ledger still holds
     * their formal effect. `confirmedCount == effectiveConfirmedCount + voidedConfirmedCount` holds
     * ONLY while every confirmed row's effective state is readable; when that state is missing (an
     * unreadable receipt, or a source that cannot be located) the split is undefined, and the two
     * derived counts must not be read as the total.
     */
    val effectiveConfirmedCount: Int
        get() = items.count { it.confirmedTransactionId != null && it.confirmedEffective == true }

    /**
     * Known intaken rows with no formal effect yet — exactly the remaining rows a restore has to
     * put in front of the user for explicit re-authorization (D-146 Q09.3/Q10.2). A skipped,
     * rejected or failed row is not awaiting authorization: it never becomes a posting.
     */
    val awaitingAuthorizationCount: Int
        get() = items.count { it.disposition == ImportSessionItemDisposition.INTAKEN && it.confirmedTransactionId == null }

    /**
     * True when the session claims a record count and accounts for all of it with provable rows:
     * no unproven row and nothing unlocated. It means **complete localization** — every parsed
     * record is either shown or proven — and nothing more: a terminal session can still have every
     * intaken row awaiting the user's authorization, so the UI must not read it as "import
     * finished", "authorized" or "nothing left to do".
     *
     * A session that is not terminal must not be read as complete either; it has rows it can
     * neither show nor prove.
     */
    val isTerminal: Boolean
        get() = expectedRecordCount != null && unprovenRows.isEmpty() && unlocatedRecordCount == 0L
}

/**
 * D-372 batch 5: the read side of a restartable session. Implemented by the same store that
 * writes the rows, so the projection and its writes share one transaction boundary and one
 * value set.
 *
 * This projection owns no new state: it is a read of `import_session`,
 * `import_session_item`, `import_source_record` and `import_receipt` (schema v40, zero DDL).
 */
interface ImportSessionRecoveryPort {
    /**
     * Rebuilds the session for `(ledgerId, inputRef)` in one read transaction, so the header,
     * the stored rows and the receipts all describe the same snapshot. The call opens its OWN
     * transaction (`noEnclosing = true`) and refuses to nest: a caller must not invoke it from
     * inside another transaction. Null when no header was ever written — a pre-v39 pick or an
     * intake interrupted before the header landed — because such a session has no recorded row
     * count and must not be presented as a recoverable session.
     *
     * A read failure is the caller's typed storage failure; it is never flattened into an
     * empty or complete-looking session.
     */
    fun readSession(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionRecovery?
}

/**
 * D-372 batch 5: one entry of the import-session management list.
 *
 * A header-backed session carries the header's own format, expected count and creation time. A
 * pick that predates v39, or one interrupted before its header landed, has only source rows:
 * [formatId], [expectedRecordCount] and [createdAt] are then null and the UI must show them as
 * unknown — a value it could only guess is never written here.
 */
data class ImportSessionListItem(
    val inputRef: String,
    /** The stored header format, or null when no header exists (unknown, not guessed). */
    val formatId: String?,
    /** The header's parsed physical-record count, or null when no header exists (unknown). */
    val expectedRecordCount: Long?,
    /** The header's creation time, or null when no header exists (unknown). */
    val createdAt: String?,
    /** `import_session_item` rows the session actually stored. */
    val recordedItemCount: Int,
    /** `import_source_record` rows the pick committed (the only count a header-less pick has). */
    val sourceRecordCount: Int,
    /** True when `import_session` backs this entry; false when it is aggregated from sources alone. */
    val headerBacked: Boolean,
)

/**
 * One page of the management list, in ascending [ImportSessionListItem.inputRef] order (a UUIDv7
 * handle sorts by creation time, so the order is also chronological).
 *
 * The keyset contract mirrors the review list: [nextAfterInputRef] is the last handle of this page
 * when the page is full, and null when the page admitted fewer entries than the requested size —
 * a short page is the end. Passing "" as the cursor starts at the first entry.
 */
data class ImportSessionListPage(
    val sessions: List<ImportSessionListItem>,
    val nextAfterInputRef: String?,
)

/**
 * D-372 batch 5: one session opened from the management list.
 *
 * [Recorded] is a headed session and hands back the frozen [ImportSessionRecovery] projection,
 * which already separates what is confirmed (by receipt) from what still needs the user's explicit
 * authorization. [Aggregated] is the header-less case: the pick's source rows are known, the
 * physical-row total is not, so nothing claims a count and no disposition is invented for a row
 * that nothing recorded.
 */
sealed interface ImportSessionDetail {
    data class Recorded(
        val recovery: ImportSessionRecovery,
    ) : ImportSessionDetail

    data class Aggregated(
        val inputRef: String,
        /** Rows proven by a source plus its receipt, in ordinal order. */
        val items: List<ImportSessionItemRecord>,
        /** Source rows whose receipt does not prove them; listed, never claimed. */
        val unprovenRows: List<ImportSessionUnprovenRow>,
    ) : ImportSessionDetail
}

/**
 * D-372 batch 5: the read side of the import-session management entry.
 *
 * Both reads are ledger-scoped and run in one read transaction each, so a page or a detail is one
 * stable snapshot; both are keyset-bounded, so a ledger with many picks never materializes its
 * whole session table. Implementations fail loud on a read failure instead of returning an empty
 * page or an absent detail.
 */
interface ImportSessionManagementPort {
    /**
     * One page of the management list: header-backed sessions merged with the header-less source
     * groups, ordered by `input_ref`. [afterInputRef] is the previous page's
     * [ImportSessionListPage.nextAfterInputRef]; "" starts at the first entry. [pageSize] bounds
     * the merged page, not each source query.
     */
    fun loadSessionPage(
        ledgerId: LedgerId,
        pageSize: Long,
        afterInputRef: String,
    ): ImportSessionListPage

    /**
     * Opens one session by handle. Null means the handle names nothing on this ledger — no header
     * and no source row — which the UI must present as "not found", never as an empty session.
     */
    fun loadSessionDetail(
        ledgerId: LedgerId,
        inputRef: String,
    ): ImportSessionDetail?
}
