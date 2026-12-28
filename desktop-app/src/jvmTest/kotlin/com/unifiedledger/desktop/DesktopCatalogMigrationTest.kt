package com.unifiedledger.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * P7-01 desktop migration fix evidence (spec section 5.4, D-143). Covers the three frozen
 * branches of [migrateToCurrentSchema]: a lower existing version migrates in place, an equal
 * version reopens directly, and a newer version fails closed without touching the file.
 */
class DesktopCatalogMigrationTest {
    @Test
    fun lowerExistingVersionIsMigratedInPlaceWithoutDeletingTheFile() {
        val path: Path = Files.createTempFile("p7-01-desktop-lower-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            seedVersionTwentySevenFile(url)
            assertEquals(27L, queryUserVersion(url))
            JdbcSqliteDriver(url).use { driver ->
                migrateToCurrentSchema(driver)
                assertEquals(LedgerDatabase.Schema.version, driver.userVersion())
                val database = LedgerDatabase(driver)
                assertEquals(0L, database.ledgerQueries.countCatalogAccounts("ledger-local-test").executeAsOne())
            }
            // The same file still exists and now opens straight into the graph.
            val graph = openDesktopLedger(url)
            graph.close()
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun currentVersionFileReopensDirectly() {
        val path: Path = Files.createTempFile("p7-01-desktop-current-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            // The production open path creates and stamps a fresh file at the current version.
            JdbcSqliteDriver(url).use { driver -> migrateToCurrentSchema(driver) }
            assertEquals(LedgerDatabase.Schema.version, queryUserVersion(url))
            JdbcSqliteDriver(url).use { driver ->
                migrateToCurrentSchema(driver)
                assertEquals(LedgerDatabase.Schema.version, driver.userVersion())
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun newerVersionFailsClosedAndLeavesTheFileIntact() {
        val path: Path = Files.createTempFile("p7-01-desktop-newer-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            JdbcSqliteDriver(url).use { driver ->
                LedgerDatabase.Schema.create(driver)
                // One above the current schema: the fail-closed branch is "library version is
                // NEWER than supported". Derived from the schema constant so a version bump cannot
                // silently turn this into the equal-version (direct reopen) branch.
                driver.execute(null, "PRAGMA user_version = ${LedgerDatabase.Schema.version + 1}", 0)
            }
            assertFailsWith<IllegalStateException> {
                JdbcSqliteDriver(url).use { driver -> migrateToCurrentSchema(driver) }
            }
            JdbcSqliteDriver(url).use { driver -> assertEquals(LedgerDatabase.Schema.version + 1L, driver.userVersion()) }
            assertEquals(true, Files.exists(path))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun populatedLedgerWithNoVersionStampOpensAndGetsStampedInsteadOfFailing() {
        val path: Path = Files.createTempFile("p7-01-desktop-untagged-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            // A3: a file already carrying the full current schema but with user_version == 0
            // (written before the version stamp existed) must be stamped, not handed to
            // Schema.create (which would fail with "table ... already exists").
            JdbcSqliteDriver(url).use { driver ->
                LedgerDatabase.Schema.create(driver)
                driver.execute(null, "PRAGMA user_version = 0", 0)
            }
            assertEquals(0L, queryUserVersion(url))

            JdbcSqliteDriver(url).use { driver ->
                migrateToCurrentSchema(driver)
                assertEquals(LedgerDatabase.Schema.version, driver.userVersion())
            }
            // The same file still open through the real path, and it still has its tables.
            val graph = openDesktopLedger(url)
            graph.close()
            assertEquals(true, Files.exists(path))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun legacyPopulatedLedgerWithNoVersionStampMigratesInPlace() {
        val path: Path = Files.createTempFile("p7-01-desktop-legacy-untagged-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            // R2: a genuine v27 surface (current schema minus the additive catalog tables, which
            // keeps all 26.sqm objects) that was never stamped at the current version. The
            // version-less path must verify the v27 sentinel and run the migration.
            JdbcSqliteDriver(url).use { driver ->
                LedgerDatabase.Schema.create(driver)
                driver.execute(null, "PRAGMA foreign_keys = OFF", 0)
                (
                    listOf(
                        "catalog_command_receipt",
                        "catalog_command_request",
                        "catalog_name_history",
                        "catalog_category",
                        "catalog_account",
                        "catalog_version",
                    ) + P7_V29_TABLES
                ).forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
                // The v27/v29 look-alike must also drop the P7-05 v30 covering index, or the
                // in-place migration's 29.sqm aborts on the residual object.
                driver.execute(null, "DROP INDEX import_duplicate_candidate_subject_idx", 0)
                // ... and the P7-05 v31 objects, or the in-place migration's 30.sqm aborts on
                // them the same way.
                P7_V31_TABLES.forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
                driver.execute(null, "DROP VIEW $P7_V31_VIEW", 0)
                // ... and the P7-07 v32 time-projection column and its range index, or the
                // in-place migration's 31.sqm aborts on the already-present column.
                dropP7V32TimeProjection(driver)
                // ... and the P7-07 07.B v33 budget configuration tables, or the in-place
                // migration's 32.sqm aborts on the already-present tables.
                dropP7V33BudgetConfiguration(driver)
                // ... and the 08.A v34 tag/merchant + annotation objects, or the in-place
                // migration's 33.sqm aborts on the already-present tables.
                dropP7V34TagMerchantAnnotation(driver)
                // ... and the P7-08 08.B-1 v35 manual-create annotation columns (34.sqm), or the
                // in-place migration's 34.sqm aborts with "duplicate column name".
                dropP7V35ManualAnnotationColumns(driver)
                // ... and the P8-03 v37 manual refund owner (36.sqm), or that edge aborts on the
                // already-present table.
                dropP8V36RefundReceipt(driver)
                // ... and the D-348 v38 evidence-probe index (37.sqm), for the same reason.
                dropD348EvidenceProbeIndex(driver)
                dropD372ImportSession(driver)
                driver.execute(null, "PRAGMA user_version = 0", 0)
            }

            JdbcSqliteDriver(url).use { driver ->
                migrateToCurrentSchema(driver)
                assertEquals(LedgerDatabase.Schema.version, driver.userVersion())
                assertEquals(
                    1L,
                    queryLong(driver, "SELECT count(*) FROM sqlite_master WHERE name = 'catalog_version'"),
                )
            }
            assertEquals(true, Files.exists(path))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun populatedLedgerWithoutTheV27SentinelIsStampedOnlyAndNeverGuessedMigrated() {
        val path: Path = Files.createTempFile("p7-01-desktop-untagged-v26-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            // R2: a populated file whose real version is unknown and which lacks the v27 rebuild
            // objects (stands in for a real v26-or-older database). Running v27 -> v28 here would
            // silently skip the 26 -> 27 structural rebuild, so the path must only stamp the
            // current version and let the downstream bootstrap fail closed if the schema is wrong.
            JdbcSqliteDriver(url).use { driver ->
                driver.execute(
                    null,
                    "CREATE TABLE ledger_transaction (transaction_id TEXT NOT NULL PRIMARY KEY, ledger_id TEXT NOT NULL, kind TEXT NOT NULL, canonical_kind TEXT, UNIQUE (transaction_id, ledger_id))",
                    0,
                )
                driver.execute(null, "PRAGMA user_version = 0", 0)
            }

            JdbcSqliteDriver(url).use { driver ->
                migrateToCurrentSchema(driver)
                assertEquals(LedgerDatabase.Schema.version, driver.userVersion())
                // No migration ran: the catalog tables were not created, and the v27 objects the
                // guarded branch would have relied on are still absent.
                assertEquals(
                    0L,
                    queryLong(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE name IN ('catalog_version','evidence_projection_current_by_evidence','reconciliation_correction_snapshot')",
                    ),
                )
                // The pre-existing table is untouched: never deleted or overwritten.
                assertEquals(1L, queryLong(driver, "SELECT count(*) FROM sqlite_master WHERE name = 'ledger_transaction'"))
            }
            assertEquals(true, Files.exists(path))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun guardsOnlySurfaceFromAnUntaggedV26FileIsNotMistakenForV27() {
        val path: Path = Files.createTempFile("p7-01-desktop-untagged-v26-guards-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            // R2: a real v26 database has the two 25.sqm evidence-projection guards but not the
            // 26.sqm-unique index / correction snapshot. The `.all` conjunction must reject it.
            JdbcSqliteDriver(url).use { driver ->
                driver.execute(
                    null,
                    "CREATE TABLE ledger_transaction (transaction_id TEXT NOT NULL PRIMARY KEY, ledger_id TEXT NOT NULL, kind TEXT NOT NULL, canonical_kind TEXT, UNIQUE (transaction_id, ledger_id))",
                    0,
                )
                driver.execute(
                    null,
                    "CREATE TABLE evidence_projection (ledger_id TEXT NOT NULL, projection_id TEXT NOT NULL, evidence_id TEXT NOT NULL, source_id TEXT NOT NULL, source_hash TEXT NOT NULL, target_account_id TEXT NOT NULL, currency_code TEXT NOT NULL, currency_precision INTEGER NOT NULL, raw_amount_minor INTEGER NOT NULL, raw_currency_precision INTEGER NOT NULL, normalized_amount_minor INTEGER NOT NULL, direction_token TEXT NOT NULL, state TEXT NOT NULL, rejection_code TEXT, rule_id TEXT NOT NULL, rule_version INTEGER NOT NULL, materialization_request_id TEXT NOT NULL, materialized_at TEXT NOT NULL, PRIMARY KEY (ledger_id, projection_id))",
                    0,
                )
                driver.execute(
                    null,
                    "CREATE TRIGGER evidence_projection_guard_update BEFORE UPDATE ON evidence_projection BEGIN SELECT RAISE(ABORT, 'cannot update evidence projection'); END",
                    0,
                )
                driver.execute(
                    null,
                    "CREATE TRIGGER evidence_projection_guard_delete BEFORE DELETE ON evidence_projection BEGIN SELECT RAISE(ABORT, 'cannot delete evidence projection'); END",
                    0,
                )
                driver.execute(null, "PRAGMA user_version = 0", 0)
            }

            JdbcSqliteDriver(url).use { driver ->
                migrateToCurrentSchema(driver)
                assertEquals(LedgerDatabase.Schema.version, driver.userVersion())
                // The v27-only objects were never created: the guards alone did not pass the gate.
                assertEquals(
                    0L,
                    queryLong(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE name IN ('catalog_version','evidence_projection_current_by_evidence','reconciliation_correction_snapshot')",
                    ),
                )
                assertEquals(1L, queryLong(driver, "SELECT count(*) FROM sqlite_master WHERE name = 'evidence_projection'"))
            }
            assertEquals(true, Files.exists(path))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    /**
     * Builds a genuine v27 file from the current schema by dropping the six additive `catalog_*`
     * product tables `27.sqm` introduces (the migration is structure-only, so the remainder is
     * byte-for-byte the v27 surface), then stamps `user_version = 27`.
     */
    private fun seedVersionTwentySevenFile(url: String) {
        JdbcSqliteDriver(url).use { driver ->
            LedgerDatabase.Schema.create(driver)
            driver.execute(null, "PRAGMA foreign_keys = OFF", 0)
            (
                listOf(
                    "catalog_command_receipt",
                    "catalog_command_request",
                    "catalog_name_history",
                    "catalog_category",
                    "catalog_account",
                    "catalog_version",
                ) + P7_V29_TABLES
            ).forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
            // The v27/v29 look-alike must also drop the P7-05 v30 covering index, or the
            // in-place migration's 29.sqm aborts on the residual object.
            driver.execute(null, "DROP INDEX import_duplicate_candidate_subject_idx", 0)
            // ... and the P7-05 v31 objects, for the same reason (30.sqm).
            P7_V31_TABLES.forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
            driver.execute(null, "DROP VIEW $P7_V31_VIEW", 0)
            // ... and the P7-07 v32 time-projection column and range index (31.sqm).
            dropP7V32TimeProjection(driver)
            // ... and the P7-07 07.B v33 budget configuration tables (32.sqm).
            dropP7V33BudgetConfiguration(driver)
            // ... and the 08.A v34 tag/merchant + annotation objects (33.sqm).
            dropP7V34TagMerchantAnnotation(driver)
            // ... and the P7-08 08.B-1 v35 manual-create annotation columns (34.sqm).
            dropP7V35ManualAnnotationColumns(driver)
            // ... and the P8-03 v37 manual refund owner (36.sqm), for the same reason.
            dropP8V36RefundReceipt(driver)
            // ... and the D-348 v38 evidence-probe index (37.sqm), for the same reason.
            dropD348EvidenceProbeIndex(driver)
            // ... and the D-372 v39 session/route/command owners and the decision-snapshot route column (38.sqm).
            dropD372ImportSession(driver)
            driver.execute(null, "PRAGMA user_version = 27", 0)
        }
    }

    private fun queryUserVersion(url: String): Long = JdbcSqliteDriver(url).use { driver -> driver.userVersion() }

    private fun JdbcSqliteDriver.userVersion(): Long {
        var version = 0L
        executeQuery(
            null,
            "PRAGMA user_version",
            { cursor ->
                if (cursor.next().value) version = cursor.getLong(0) ?: 0L
                app.cash.sqldelight.db.QueryResult.Unit
            },
            0,
        )
        return version
    }

    private companion object {
        val P7_V29_TABLES =
            listOf(
                "manual_transfer_request",
                "confirmed_transfer_receipt",
                "counterparty",
                "counterparty_name_history",
                "lending_position",
                "lending_position_history",
                "manual_lending_request",
                "confirmed_lending_receipt",
                "entry_pin",
            )

        /**
         * P7-05 (D-156) objects of the schema v31 edge. A look-alike of an older surface must
         * drop them together with the v30 index, or the in-place migration's 30.sqm aborts on
         * the residual object. Dropping `transaction_void_fact` removes its four guard triggers
         * and the recycle-bin ordering index with it.
         */
        val P7_V31_TABLES =
            listOf(
                "transaction_void_fact",
                "transaction_void_receipt",
                "transaction_void_request",
                "transaction_correction_receipt",
                "transaction_correction_request",
            )
        const val P7_V31_VIEW = "transaction_effective_state"
    }

    /**
     * P7-07 07.T (D-184) objects of the schema v32 edge: the `statistics_at_epoch_nanos`
     * projection column and its range index. A look-alike of an older surface is built from
     * `Schema.create` (v32) minus these objects, so the in-place migration's 31.sqm
     * `ALTER TABLE ... ADD COLUMN` does not abort on the already-present column. The column drop
     * removes the range index with it; dropping the index explicitly keeps the two statements
     * symmetric with the migration's own ADD COLUMN + CREATE INDEX pair.
     */
    private fun dropP7V32TimeProjection(driver: JdbcSqliteDriver) {
        driver.execute(null, "DROP INDEX IF EXISTS transaction_version_statistics_at_range_idx", 0)
        driver.execute(null, "ALTER TABLE transaction_version DROP COLUMN statistics_at_epoch_nanos", 0)
    }

    /**
     * P7-07 07.B (D-184 item 3) objects of the schema v33 edge: the four `budget_*` product
     * tables and their indexes/guards. A look-alike of an older surface is built from
     * `Schema.create` (v33) minus these objects, so the in-place migration's 32.sqm does not
     * abort on the already-present tables. Child tables are dropped before their parents
     * (history before config, receipt before request); the indexes and guard triggers go with
     * their tables.
     */
    private fun dropP7V33BudgetConfiguration(driver: JdbcSqliteDriver) {
        listOf(
            "budget_settings_history",
            "budget_command_receipt",
            "budget_command_request",
            "budget_config",
        ).forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
    }

    /**
     * P7-08 08.A (D-218) objects of the schema v34 edge: the eleven tag/merchant + annotation
     * product tables and their indexes/guard triggers. A look-alike of an older surface is built
     * from `Schema.create` (v34) minus these objects, so the in-place migration's 33.sqm does not
     * abort on the already-present tables. Child tables are dropped before their parents; the
     * indexes and guard triggers go with their tables.
     */
    private fun dropP7V34TagMerchantAnnotation(driver: JdbcSqliteDriver) {
        listOf(
            "transaction_annotation_tag",
            "transaction_annotation_current",
            "transaction_annotation_command_receipt",
            "transaction_annotation_command_request",
            "transaction_annotation_revision",
            "catalog_item_name_history",
            "catalog_item_command_receipt",
            "catalog_item_command_request",
            "catalog_tag",
            "catalog_merchant",
            "catalog_item_version",
        ).forEach { table -> driver.execute(null, "DROP TABLE $table", 0) }
    }

    /**
     * P7-08 08.B-1 (D-221) columns of the schema v35 edge (34.sqm): the two NULLABLE annotation
     * claim columns appended to each claim-first manual request table. A look-alike of an older
     * surface is built from `Schema.create` (v35) minus these columns, so the in-place migration's
     * 34.sqm does not abort with "duplicate column name".
     */
    private fun dropP7V35ManualAnnotationColumns(driver: JdbcSqliteDriver) {
        // Only the request tables present at this older surface (the v29 look-alike has already
        // dropped manual_transfer_request / manual_lending_request).
        listOf(
            "manual_expense_request",
            "manual_income_request",
            "manual_transfer_request",
            "manual_lending_request",
        ).forEach { table ->
            if (driver.hasTableForMigrationTest(table)) {
                driver.execute(null, "ALTER TABLE $table DROP COLUMN annotation_tag_ids", 0)
                driver.execute(null, "ALTER TABLE $table DROP COLUMN annotation_merchant_id", 0)
            }
        }
    }

    /**
     * P8-03 (D-312) owner of the schema v37 edge (36.sqm): the manual refund relationship table,
     * with its capacity index and its no-update trigger. A look-alike of an older surface is built
     * from `Schema.create` (v38) minus this object, so the in-place migration's 36.sqm does not
     * abort on the already-present table.
     */
    private fun dropP8V36RefundReceipt(driver: JdbcSqliteDriver) {
        if (driver.hasTableForMigrationTest("manual_refund_receipt")) {
            driver.execute(null, "DROP TABLE manual_refund_receipt", 0)
        }
    }

    /**
     * D-348 object of the schema v38 edge (37.sqm): the import_evidence source-probe index. A
     * look-alike of an older surface is built from `Schema.create` (v38) minus this object, so the
     * in-place migration does not abort on an already-present index. IF EXISTS covers the surfaces
     * that never carried it.
     */
    private fun dropD348EvidenceProbeIndex(driver: JdbcSqliteDriver) {
        driver.execute(null, "DROP INDEX IF EXISTS import_evidence_by_source", 0)
    }

    /**
     * D-372 (schema v39) objects of the `38.sqm` edge: the nine import session/route/command tables
     * and the decision-snapshot route column. A look-alike of an older surface is built from
     * `Schema.create` (the current version) minus these objects, so the in-place migration's
     * `38.sqm` does not abort on already-present tables or a duplicate column. Children are
     * dropped before their parents so the session/command foreign keys never cascade the drop. It
     * also removes the schema v41 decision draft `40.sqm` creates, so the same look-alike migrates
     * through both edges.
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
        // ... and the D-376 batch 1 v43 readable-fields edge (`42.sqm`): the look-alike is built
        // from the CURRENT schema, so the two mapping tables and the five appended columns must
        // go or the edge aborts on already-present objects/duplicate columns.
        driver.execute(null, "DROP TABLE IF EXISTS import_merchant_category_memory", 0)
        driver.execute(null, "DROP TABLE IF EXISTS import_payment_account_mapping", 0)
        listOf("account_link_key", "remark_text", "payment_method_text", "item_text", "counterparty_text").forEach { column ->
            driver.execute(null, "ALTER TABLE import_source_record DROP COLUMN $column", 0)
        }
        // ... and the B12 quick-entry template owners (43.sqm): the fixture is built from the
        // CURRENT schema, so both tables (and their indexes) go before the migration recreates them.
        driver.execute(null, "DROP TABLE IF EXISTS quick_entry_one_tap_intent", 0)
        driver.execute(null, "DROP TABLE IF EXISTS quick_entry_template", 0)
        // ... and the B13 original-amount owners (44.sqm): the look-alike is built from the
        // CURRENT schema, so both tables (and their guard triggers) go before 44.sqm recreates them.
        driver.execute(null, "DROP TABLE IF EXISTS transaction_annotation_original_amount", 0)
        driver.execute(null, "DROP TABLE IF EXISTS manual_create_request_original_amount", 0)
        // ... and the B14 recurring-bill owners (45.sqm) plus the v48 supersession marker table
        // (47.sqm): the look-alike is built from the CURRENT schema, so all ten recurring owner
        // tables must go or 45.sqm/47.sqm abort on already-present tables. Children are dropped
        // before their parents (the marker references the occurrence row).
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
        // ... and the current suggestion tables created by the 46.sqm edge: the look-alike is built
        // from the CURRENT schema, so they must go or the replay aborts on already-present tables.
        driver.execute(null, "DROP TABLE IF EXISTS suggestion_dismissal", 0)
        driver.execute(null, "DROP TABLE IF EXISTS suggestion_dedupe_state", 0)
    }

    private fun JdbcSqliteDriver.hasTableForMigrationTest(table: String): Boolean {
        var present = false
        executeQuery(
            null,
            "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'",
            { cursor ->
                if (cursor.next().value) present = (cursor.getLong(0) ?: 0L) > 0L
                app.cash.sqldelight.db.QueryResult.Unit
            },
            0,
        )
        return present
    }

    private fun queryLong(
        driver: JdbcSqliteDriver,
        sql: String,
    ): Long =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    check(cursor.next().value)
                    app.cash.sqldelight.db.QueryResult
                        .Value(requireNotNull(cursor.getLong(0)))
                },
                0,
            ).value
}
