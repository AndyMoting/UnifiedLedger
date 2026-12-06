package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * D-372 v38 -> v39 migration evidence for the import session, route revision and command owners.
 *
 * The edge is additive except one appended column: `import_candidate_decision_snapshot` gains the
 * trailing `route_sequence` (default 0 = the legacy single route) through `ALTER TABLE ADD COLUMN`,
 * so its append-only guards and foreign keys survive untouched; the nine new tables, two indexes
 * and six append-only triggers are created verbatim in `38.sqm` and in the fresh `Ledger.sq`.
 */
class D372ImportSessionMigrationV38ToV39Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsCurrentAndCarriesEveryNewOwner() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)

            assertEquals(41L, LedgerDatabase.Schema.version)
            listOf(
                "import_session",
                "import_session_item",
                "import_candidate_route_revision",
                "import_source_business_reference",
                "import_mapping",
                "import_command_request",
                "import_command_item",
                "import_command_receipt",
                "import_command_item_result",
            ).forEach { table ->
                assertEquals(
                    1L,
                    queryCount(driver, "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='$table'"),
                    table,
                )
            }
            assertEquals(
                listOf("ledger_id", "input_ref", "format_id", "session_origin", "expected_record_count", "created_at"),
                tableColumnNames(driver, "import_session"),
            )
            // route_sequence is the rebuilt decision snapshot's trailing column.
            assertTrue("route_sequence" in tableColumnNames(driver, "import_candidate_decision_snapshot"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM sqlite_master WHERE type='index' AND name='import_session_item_by_source'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM sqlite_master WHERE type='index' AND name='import_source_business_reference_by_hash'",
                ),
            )
            assertEquals(
                true,
                triggerSql(driver, "import_candidate_route_revision_guard_update").contains("append-only"),
            )
            assertEquals(
                true,
                triggerSql(driver, "import_command_item_result_guard_delete").contains("append-only"),
            )
            assertEquals(
                true,
                triggerSql(driver, "import_command_receipt_guard_update").contains("append-only"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun v38RowsSurviveAndTheRebuiltDecisionStartsAtRouteSequenceZero() {
        val path = Files.createTempFile("ledger-data-v38-v39-import-session-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            DriverManager.getConnection(url).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 38)
                // The JDBC migrate chain does not write `PRAGMA user_version` itself, so a
                // staged older surface sets it explicitly (the MigrationTestSupport convention).
                driver.execute(null, "PRAGMA user_version = 38", 0)
                driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m39','request-m39','intake')", 0)
                driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m39','request-dec-m39','reject_candidate')", 0)
                driver.execute(
                    null,
                    "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, " +
                        "record_ordinal, record_kind, content_hash, contract_version, completeness) " +
                        "VALUES ('ledger-m39','source-m39','request-m39','pick-m39',0,'ordinary_flow_source'," +
                        "'hash-m39',1,'valid_incomplete')",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                        "VALUES ('ledger-m39','candidate-m39','source-m39','ordinary_flow','0.50','ordinary_flow_source',1)",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_decision_snapshot(ledger_id, request_id, decision, candidate_id, expected_content_hash) " +
                        "VALUES ('ledger-m39','request-dec-m39','reject','candidate-m39','hash-m39')",
                    0,
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot"))
            }
            JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 38, 39)

                // `Schema.version` is a generated constant, so asserting it after a migrate
                // measures nothing. A 38 -> 39 run writes no `PRAGMA user_version` (no `.sqm`
                // stamps it and the JDBC chain does not), so the honest oracle is the stamp the
                // edge leaves behind: still 38, with the app open wrapper owning the advance.
                assertEquals(38L, queryLong(driver, "PRAGMA user_version"))
                // Value-preserving rebuild: the v38 rejection decision is still readable and its
                // lineage starts at the legacy single route.
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot"))
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_candidate_decision_snapshot " +
                            "WHERE request_id='request-dec-m39' AND decision='reject' AND route_sequence=0",
                    ),
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_source_record"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate"))
                // Appending a column must not disturb the table's existing immutability guards.
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type='trigger' " +
                            "AND name='import_candidate_decision_snapshot_guard_update'",
                    ),
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type='trigger' " +
                            "AND name='import_candidate_decision_snapshot_guard_delete'",
                    ),
                )
                // The new owners start empty and the migrated file stays referentially sound.
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_session"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM pragma_foreign_key_check"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun freshEqualsMigratedForTheWholeTerminalSchema() {
        val freshPath = Files.createTempFile("ledger-data-fresh-v39-import-session-", ".db")
        val migratedPath = Files.createTempFile("ledger-data-migrated-v39-import-session-", ".db")
        try {
            JdbcSqliteDriver("jdbc:sqlite:${freshPath.absolutePathString()}", migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
            }
            DriverManager.getConnection("jdbc:sqlite:${migratedPath.absolutePathString()}").use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver("jdbc:sqlite:${migratedPath.absolutePathString()}", migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, LedgerDatabase.Schema.version)
            }
            assertEquals(
                schemaMetadata("jdbc:sqlite:${freshPath.absolutePathString()}"),
                schemaMetadata("jdbc:sqlite:${migratedPath.absolutePathString()}"),
            )
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun parserRejectedRowsAreStorableWithoutASpineRequest() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            driver.execute(
                null,
                "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                    "VALUES ('ledger-s39','pick-s39','wechat_xlsx','live_intake',3,'2026-11-30T09:00:00+08:00')",
                0,
            )
            // A parser-rejected physical row never reached the spine, so it carries neither a
            // request nor a source: the session still has to keep it, or a row disappears silently.
            driver.execute(
                null,
                "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, " +
                    "intake_disposition, selected, diagnostic_code, diagnostic_severity, diagnostic_scope) " +
                    "VALUES ('ledger-s39','pick-s39',2,NULL,NULL,'parser_rejected',0,'SPINE_WEIXIN_UNKNOWN_TOKEN'," +
                    "'error','record')",
                0,
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_session_item WHERE intake_disposition='parser_rejected' " +
                        "AND intake_request_id IS NULL AND source_id IS NULL AND selected=0",
                ),
            )
            // An intaken row without its spine owners is refused by the shape check.
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, " +
                        "intake_disposition, selected) VALUES ('ledger-s39','pick-s39',0,NULL,NULL,'intaken',1)",
                    0,
                )
            }
        } finally {
            driver.close()
        }
    }

    @Test
    fun routeRevisionsAreAppendOnlyAndShapesAreEnforced() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            driver.execute(null, "INSERT INTO import_request VALUES ('ledger-g39','request-g39','intake')", 0)
            driver.execute(
                null,
                "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, " +
                    "record_ordinal, record_kind, content_hash, contract_version, completeness) " +
                    "VALUES ('ledger-g39','source-g39','request-g39','pick-g39',0,'ordinary_flow_source'," +
                    "'hash-g39',1,'valid_incomplete')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                    "VALUES ('ledger-g39','candidate-g39','source-g39','ordinary_flow','0.50','ordinary_flow_source',1)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, created_at) " +
                    "VALUES ('ledger-g39','candidate-g39',1,'request-g39',NULL,'ordinary_expense','hash-g39'," +
                    "'category-g39','account-g39','2026-11-30T09:00:00+08:00')",
                0,
            )
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))

            // A transfer route may not carry a category, and a second revision must chain.
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                        "previous_sequence, route_kind, expected_content_hash, category_id, from_account_id, " +
                        "to_account_id, created_at) VALUES ('ledger-g39','candidate-g39',2,'request-g39-b',1," +
                        "'account_transfer','hash-g39','category-g39','account-a','account-b','2026-11-30T09:00:00+08:00')",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "UPDATE import_candidate_route_revision SET category_id='category-other' " +
                        "WHERE ledger_id='ledger-g39' AND candidate_id='candidate-g39' AND sequence=1",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "DELETE FROM import_candidate_route_revision " +
                        "WHERE ledger_id='ledger-g39' AND candidate_id='candidate-g39' AND sequence=1",
                    0,
                )
            }
        } finally {
            driver.close()
        }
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
