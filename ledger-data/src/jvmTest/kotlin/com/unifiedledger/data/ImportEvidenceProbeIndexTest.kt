package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * D-348: `import_evidence` must carry the (ledger_id, source_id) covering index that the
 * production review read probes once per output row.
 *
 * WHY THIS ASSERTS THE SCHEMA AND NOT A DURATION: the removed defect is a full scan of
 * `import_evidence` behind each of the two per-output-row probes (the `min(evidence_id)`
 * projection scalar and the active-link EXISTS), which made `importReviewRowsForLedgerPage` and
 * its four sibling reads cost O(candidates x evidence rows); the measured symptom was 85.6 ms per
 * row on a 51k-candidate rig reading. A wall-clock bound cannot police that on a CI host, so the
 * index itself is the contract and its shape is what these legs assert. The migrated leg carries
 * the weight: the fresh DDL alone would leave every installed database without the index.
 *
 * The v37 fixture is the current schema minus this batch's single object — dropping the index and
 * stamping `user_version = 37` reproduces the migration's starting point exactly, the
 * reverse-downgrade shape docs/CONTRIBUTING.md's schema checklist asks for.
 */
class ImportEvidenceProbeIndexTest {
    @Test
    fun freshSchemaIndexesTheEvidenceSourceProbe() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            assertSourceProbeIndex(driver)
        } finally {
            driver.close()
        }
    }

    @Test
    fun theVersionThirtySevenToCurrentEdgeCreatesTheSameIndex() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            driver.execute(null, "DROP INDEX import_evidence_by_source", 0)
            dropD372ImportSession(driver)
            driver.execute(null, "PRAGMA user_version = 37", 0)
            assertEquals(
                emptyList<String>(),
                sourceProbeIndexes(driver),
                "the v37 fixture must carry no index the probe can use",
            )
            LedgerDatabase.Schema.migrate(driver, 37, LedgerDatabase.Schema.version)
            assertSourceProbeIndex(driver)
        } finally {
            driver.close()
        }
    }

    /** The named index, and its first two key columns in probe order. */
    private fun assertSourceProbeIndex(driver: JdbcSqliteDriver) {
        assertEquals(listOf("import_evidence_by_source"), sourceProbeIndexes(driver))
        assertEquals(listOf("ledger_id", "source_id"), indexColumns(driver, "import_evidence_by_source"))
    }

    /**
     * D-372 (schema v39) objects of the `38.sqm` edge. The v37 fixture is built from the CURRENT
     * schema, so these must go or `38.sqm` aborts on an already-present table or column. Children
     * are dropped before their parents so the session/command foreign keys never cascade. The v41
     * decision draft (`40.sqm`) is dropped for the same reason.
     */
    private fun dropD372ImportSession(driver: JdbcSqliteDriver) {
        // Dropped first: the v40 guard reads the route table this fixture removes, and SQLite
        // re-validates every trigger that references an altered table.
        driver.execute(null, "DROP TRIGGER import_status_history_transition_guard", 0)
        listOf(
            "import_command_item_result",
            "import_command_receipt",
            "import_command_item",
            "import_command_request",
            "import_mapping",
            "import_source_business_reference",
            "import_candidate_route_revision",
            "import_session_item",
            "import_session",
        ).forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
        driver.execute(null, "ALTER TABLE import_candidate_decision_snapshot DROP COLUMN route_sequence", 0)
        // ... and the D-372 batch 5 v41 decision draft (`40.sqm`): the current schema carries the
        // table, so the edge would otherwise abort on an already-present object. It has no own
        // dependants, so the table drop is the whole requirement.
        driver.execute(null, "DROP TABLE IF EXISTS import_candidate_decision_draft", 0)
        // ... and the D-376 batch 1 v43 readable-fields edge (`42.sqm`): the fixture is built from
        // the CURRENT schema, so the two mapping tables and the five appended columns must go or
        // the edge aborts on already-present objects/duplicate columns.
        driver.execute(null, "DROP TABLE IF EXISTS import_merchant_category_memory", 0)
        driver.execute(null, "DROP TABLE IF EXISTS import_payment_account_mapping", 0)
        listOf("account_link_key", "remark_text", "payment_method_text", "item_text", "counterparty_text").forEach { column ->
            driver.execute(null, "ALTER TABLE import_source_record DROP COLUMN $column", 0)
        }
        // ... and the B12 quick-entry template owners (43.sqm): the fixture is built from the
        // CURRENT schema, so both tables (and their indexes) go before the migration recreates them.
        driver.execute(null, "DROP TABLE IF EXISTS quick_entry_one_tap_intent", 0)
        driver.execute(null, "DROP TABLE IF EXISTS quick_entry_template", 0)
        // ... and the B13 original-amount owners (44.sqm): the CURRENT schema carries both tables
        // and the two guard triggers on the annotation table, so they must go before 44.sqm replays
        // or the fixture aborts on an already-present table.
        driver.execute(null, "DROP TABLE IF EXISTS transaction_annotation_original_amount", 0)
        driver.execute(null, "DROP TABLE IF EXISTS manual_create_request_original_amount", 0)
        // ... and the B14 recurring-bill owners (45.sqm): the fixture is built from the CURRENT
        // schema, so every child table must go before the v46 edge recreates it.
        listOf(
            "recurring_bill_occurrence_supersession",
            "recurring_bill_occurrence_link",
            "recurring_bill_auto_post_attempt",
            "recurring_bill_draft",
            "recurring_bill_reminder",
            "recurring_bill_match_candidate",
            "recurring_bill_occurrence_claim",
            "recurring_bill_occurrence",
            "recurring_bill_plan_revision",
            "recurring_bill_plan",
        ).forEach { table -> driver.execute(null, "DROP TABLE IF EXISTS $table", 0) }
        // ... and the current suggestion tables created by the 46.sqm edge: the fixture starts from
        // the CURRENT schema, so they must go or the replay aborts on already-present tables.
        driver.execute(null, "DROP TABLE IF EXISTS suggestion_dismissal", 0)
        driver.execute(null, "DROP TABLE IF EXISTS suggestion_dedupe_state", 0)
    }

    /**
     * Every index on `import_evidence` whose first two key columns are (ledger_id, source_id).
     * `PRAGMA index_list` also reports SQLite's own auto-indexes, so the filter is on column shape
     * rather than on the index name.
     */
    private fun sourceProbeIndexes(driver: JdbcSqliteDriver): List<String> =
        queryStrings(driver, "PRAGMA index_list('import_evidence')", 1)
            .filter { name -> indexColumns(driver, name).take(2) == listOf("ledger_id", "source_id") }
            .sorted()

    private fun indexColumns(
        driver: JdbcSqliteDriver,
        index: String,
    ): List<String> = queryStrings(driver, "PRAGMA index_info('$index')", 2)

    private fun queryStrings(
        driver: JdbcSqliteDriver,
        sql: String,
        column: Int,
    ): List<String> =
        driver
            .executeQuery(
                null,
                sql,
                mapper = { cursor ->
                    val values = mutableListOf<String>()
                    while (cursor.next().value) values += (cursor.getString(column) ?: "")
                    QueryResult.Value(values.toList())
                },
                parameters = 0,
            ).value
}
