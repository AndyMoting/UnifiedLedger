package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 2b: the one production writer of `import_session_item`.
 *
 * The table records one physical source row of a live intake session (D-372 v39 base). This
 * batch wires it for the whole session: every physical row lands one item carrying its own
 * disposition, so the header's `expected_record_count` and the item rows stay in agreement.
 * The parser's row review marker must not ride `diagnostics` — a diagnostic would demote a
 * complete row to VALID_INCOMPLETE and make it unconfirmable — so the marker persists in the
 * table's `diagnostic_code` column instead, and a rejected row's safe-location diagnostic
 * fills the other diagnostic columns.
 *
 * The port is optional on the orchestrator: a null port leaves every arm byte-identical to
 * the pre-batch behaviour, so a construction that has not opted in writes no session rows.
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
 * fails closed instead of dropping such a row). [reviewMarker] is the parser's marker token
 * set (null when the row carries none); [diagnosticCode] and its siblings carry the
 * safe-location diagnostic of a rejected or failed row.
 */
data class ImportSessionItemWrite(
    val recordOrdinal: Int,
    val disposition: ImportSessionItemDisposition,
    val intakeRequestId: String? = null,
    val sourceId: String? = null,
    val reviewMarker: String? = null,
    val diagnosticCode: String? = null,
    val diagnosticSeverity: String? = null,
    val diagnosticScope: String? = null,
    val diagnosticFieldRole: String? = null,
)
