package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 2b: the one production writer of `import_session_item`.
 *
 * The table records one physical source row of a live intake session (D-372 v39 base). This
 * batch wires it for exactly one purpose — carrying the parser's row review markers, which
 * must not ride `diagnostics` because a diagnostic would demote a complete row to
 * VALID_INCOMPLETE and make it unconfirmable. The review marker therefore persists in the
 * table's `diagnostic_code` column, and every other diagnostic column stays null.
 *
 * The port is optional on the orchestrator: a null port leaves every arm byte-identical to
 * the pre-batch behaviour, so a construction that has not opted in writes no session rows.
 */
interface ImportSessionItemPort {
    /**
     * Records the flagged rows of one intake call. [expectedRecordCount] is the number of
     * physical records the dispatch parsed (the session header's `live_intake` provenance
     * requires it); [items] carries only the rows this batch has a marker for.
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

/**
 * One flagged physical row. [intakeRequestId] and [sourceId] are the spine's own receipt
 * facts for an intaken row (the table's `intaken` CHECK requires both); [reviewMarker] is the
 * parser's marker token set (null for a row without one, which this batch never writes).
 */
data class ImportSessionItemWrite(
    val recordOrdinal: Int,
    val intakeRequestId: String,
    val sourceId: String,
    val reviewMarker: String?,
)
