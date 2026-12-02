package com.unifiedledger.data

import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 2b: the `import_session_item` writer for row review markers.
 *
 * The row's marker is stored in `diagnostic_code` because the parser's review flag must not
 * enter the diagnostic stream — a diagnostic demotes a complete row to VALID_INCOMPLETE and
 * would make the row unconfirmable. Every other diagnostic column stays NULL and the
 * disposition is `intaken` (the table's CHECK requires the request and source ids, both of
 * which the caller takes from the spine's own accepted receipt).
 *
 * A row is one physical source row, so the write is keyed on `(ledger_id, input_ref,
 * record_ordinal)` and conflicts are ignored: re-dispatching the same session keeps the first
 * row instead of rewriting it.
 */
class SqlDelightImportSessionItemStore(
    private val database: LedgerDatabase,
) : ImportSessionItemPort {
    override fun recordSessionItems(
        ledgerId: LedgerId,
        inputRef: String,
        formatId: String,
        expectedRecordCount: Int,
        createdAt: String,
        items: List<ImportSessionItemWrite>,
    ) {
        if (items.isEmpty()) return
        database.transaction {
            database.ledgerQueries.insertImportSession(
                ledger_id = ledgerId.value,
                input_ref = inputRef,
                format_id = formatId,
                expected_record_count = expectedRecordCount.toLong(),
                created_at = createdAt,
            )
            items.forEach { item ->
                database.ledgerQueries.insertImportSessionItem(
                    ledger_id = ledgerId.value,
                    input_ref = inputRef,
                    record_ordinal = item.recordOrdinal.toLong(),
                    intake_request_id = item.intakeRequestId,
                    source_id = item.sourceId,
                    diagnostic_code = item.reviewMarker,
                )
            }
        }
    }
}
