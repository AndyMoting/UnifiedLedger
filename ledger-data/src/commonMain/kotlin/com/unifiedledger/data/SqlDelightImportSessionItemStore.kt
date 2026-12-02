package com.unifiedledger.data

import com.unifiedledger.application.IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 2b: the `import_session_item` writer for every physical row of a session.
 *
 * Each row carries its own disposition and initial selection. An intaken row stores its review
 * marker in `diagnostic_code` because the parser's review flag must not enter the diagnostic
 * stream — a diagnostic demotes a complete row to VALID_INCOMPLETE and would make the row
 * unconfirmable — while a rejected or failed row stores its safe-location diagnostic columns.
 * The header is written even for an empty session so `expected_record_count` always describes
 * the parsed physical rows.
 *
 * Before writing, the item count must equal the header's expected count, every ordinal must be
 * unique, and a non-null review marker must carry the `review:` prefix: any mismatch is a
 * programming error that would make the session disagree with its rows or fake a diagnostic,
 * so it fails closed with zero writes rather than storing a partial session.
 *
 * A row is one physical source row, so the write is keyed on `(ledger_id, input_ref,
 * record_ordinal)` and conflicts are ignored: re-dispatching the same session keeps the first
 * row and the first header instead of rewriting them.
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
        require(items.size == expectedRecordCount) {
            "session item count must equal expected_record_count"
        }
        require(items.map { it.recordOrdinal }.toSet().size == items.size) {
            "record_ordinal must be unique within one session"
        }
        items.forEach { item ->
            // The write type is declared in another module, so its property is not smart-castable;
            // read it once into a local stable value and check that.
            val reviewMarker = item.reviewMarker
            require(reviewMarker == null || reviewMarker.startsWith(IMPORT_SESSION_ITEM_REVIEW_MARKER_PREFIX)) {
                "review marker must carry the review: prefix"
            }
        }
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
                    intake_disposition = item.disposition.storageValue,
                    selected = if (item.selected) 1L else 0L,
                    diagnostic_code = item.reviewMarker ?: item.diagnosticCode,
                    diagnostic_severity = item.diagnosticSeverity,
                    diagnostic_scope = item.diagnosticScope,
                    diagnostic_field_role = item.diagnosticFieldRole,
                )
            }
        }
    }

    override fun ownerRequestId(
        ledgerId: LedgerId,
        sourceId: String,
    ): String? =
        database.ledgerQueries
            .selectImportSourceOwnerRequest(ledgerId.value, sourceId)
            .executeAsOneOrNull()
}
