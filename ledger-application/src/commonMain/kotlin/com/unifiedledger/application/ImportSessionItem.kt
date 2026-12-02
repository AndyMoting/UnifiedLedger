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
 * D-372 batch 2b: the one production writer of `import_session_item`.
 *
 * The table records one physical source row of a live intake session (D-372 v39 base). This
 * batch wires it for the whole session: every physical row lands one item carrying its own
 * disposition, so the header's `expected_record_count` and the item rows stay in agreement.
 * The parser's row review marker must not ride `diagnostics` — a diagnostic would demote a
 * complete row to VALID_INCOMPLETE and make it unconfirmable — so the marker persists in the
 * table's `diagnostic_code` column behind [IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX], and a
 * rejected row's safe-location diagnostic fills the other diagnostic columns.
 *
 * The port is optional on the orchestrator: a null port leaves every arm byte-identical to
 * the pre-batch behaviour, so a construction that has not opted in writes no session rows.
 *
 * A process crash between the record dispatch and this write leaves the affected rows without
 * a session record; recovering that anchor is the later session-recovery projection (the UI
 * slice and the batch-undo slice), not this writer.
 */
interface ImportSessionItemPort {
    /**
     * Records every physical row of one intake call. [expectedRecordCount] is the number of
     * physical records the dispatch parsed (the session header's `live_intake` provenance
     * requires it); [items] carries one entry per physical row, whatever its disposition.
     * An empty session still writes the header with `expected_record_count = 0`.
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
