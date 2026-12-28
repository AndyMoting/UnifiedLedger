package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * B16 evidence for the v46 -> v47 suggestion-state edge: two purely additive ledger-scoped tables
 * with no backfill and no change to any existing owner row. A genuine v46 file carries the B12,
 * B13 and B14 tables, and the edge preserves all of them. The fresh and migrated schemas must
 * agree object for object (apart from the historical 42.sqm ALTER TABLE text for
 * import_source_record), and both composite primary keys plus the dismissed CHECK constraint are
 * enforced on the migrated file.
 */
class SuggestionStateMigrationV46ToV47Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsV47WithTheSuggestionStateTables() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, migrationSqliteProperties())
        try {
            LedgerDatabase.Schema.create(driver)
            assertEquals(48L, LedgerDatabase.Schema.version)
            assertEquals(
                listOf("ledger_id", "dedupe_key", "dismissed", "snoozed_until_epoch_ms"),
                tableColumnNames(driver, "suggestion_dismissal"),
            )
            assertEquals(
                listOf("ledger_id", "dedupe_key", "emitted_at_epoch_ms"),
                tableColumnNames(driver, "suggestion_dedupe_state"),
            )
            val dismissalSql = normalizeSql(tableSql(driver, "suggestion_dismissal"))
            assertTrue(dismissalSql.contains("PRIMARY KEY (ledger_id, dedupe_key)"), dismissalSql)
            assertTrue(dismissalSql.contains("CHECK (dismissed IN (0,1))"), dismissalSql)
            val dedupeSql = normalizeSql(tableSql(driver, "suggestion_dedupe_state"))
            assertTrue(dedupeSql.contains("PRIMARY KEY (ledger_id, dedupe_key)"), dedupeSql)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM suggestion_dismissal"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM suggestion_dedupe_state"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aV46FileGainsTwoEmptyTablesAndKeepsEveryExistingRow() {
        val path = tempDatabase()
        try {
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            val preV47Tables =
                listOf(
                    "quick_entry_template",
                    "quick_entry_one_tap_intent",
                    "transaction_annotation_original_amount",
                    "manual_create_request_original_amount",
                    "recurring_bill_plan",
                    "recurring_bill_plan_revision",
                    "recurring_bill_occurrence",
                    "recurring_bill_occurrence_claim",
                    "recurring_bill_match_candidate",
                    "recurring_bill_occurrence_link",
                    "recurring_bill_reminder",
                    "recurring_bill_draft",
                    "recurring_bill_auto_post_attempt",
                )
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 46)
                preV47Tables.forEach { table ->
                    assertEquals(1L, tableCount(driver, table), "a genuine v46 file carries $table")
                }
                driver.execute(
                    null,
                    "INSERT INTO import_request(ledger_id, request_id, operation) " +
                        "VALUES ('ledger-b16','request-b16','intake')",
                    0,
                )
                assertEquals(0L, tableCount(driver, "suggestion_dismissal"))
                assertEquals(0L, tableCount(driver, "suggestion_dedupe_state"))
            }
            val oldPostingRows = selectRowsFlat(urlOf(path), "posting")
            val oldPostingSetIds = selectRaw(urlOf(path), "SELECT posting_set_id FROM posting_set ORDER BY posting_set_id")
            val oldImportRequestIds = selectRaw(urlOf(path), "SELECT request_id FROM import_request ORDER BY request_id")
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 46, 47)
                preV47Tables.forEach { table ->
                    assertEquals(1L, tableCount(driver, table), "the v46 -> v47 edge keeps $table")
                }
                assertEquals(1L, tableCount(driver, "suggestion_dismissal"))
                assertEquals(1L, tableCount(driver, "suggestion_dedupe_state"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM suggestion_dismissal"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM suggestion_dedupe_state"))
                // Both tables accept the two legal dismissed values and reject a third.
                driver.execute(
                    null,
                    "INSERT INTO suggestion_dismissal(ledger_id, dedupe_key, dismissed, snoozed_until_epoch_ms) " +
                        "VALUES ('ledger-b16','dismissed',1,NULL), ('ledger-b16','snoozed',0,1900000000000)",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO suggestion_dedupe_state(ledger_id, dedupe_key, emitted_at_epoch_ms) " +
                        "VALUES ('ledger-b16','dismissed',1800000000000)",
                    0,
                )
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "INSERT INTO suggestion_dismissal(ledger_id, dedupe_key, dismissed, snoozed_until_epoch_ms) " +
                            "VALUES ('ledger-b16','illegal',2,NULL)",
                        0,
                    )
                }
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "INSERT INTO suggestion_dismissal(ledger_id, dedupe_key, dismissed, snoozed_until_epoch_ms) " +
                            "VALUES ('ledger-b16','dismissed',0,NULL)",
                        0,
                    )
                }
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "INSERT INTO suggestion_dedupe_state(ledger_id, dedupe_key, emitted_at_epoch_ms) " +
                            "VALUES ('ledger-b16','dismissed',1800000000000)",
                        0,
                    )
                }
            }
            assertEquals(oldPostingRows, selectRowsFlat(urlOf(path), "posting"))
            assertEquals(oldPostingSetIds, selectRaw(urlOf(path), "SELECT posting_set_id FROM posting_set ORDER BY posting_set_id"))
            assertEquals(oldImportRequestIds, selectRaw(urlOf(path), "SELECT request_id FROM import_request ORDER BY request_id"))
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theMigratedChainMatchesTheFreshSchemaForTheSuggestionTables() {
        val freshPath = tempDatabase()
        val migratedPath = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(freshPath), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
            }
            DriverManager.getConnection(urlOf(migratedPath)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(migratedPath), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, LedgerDatabase.Schema.version)
            }
            val fresh = schemaMetadata(urlOf(freshPath))
            val migrated = schemaMetadata(urlOf(migratedPath))
            // `42.sqm` appended five columns to import_source_record through ALTER TABLE, so its
            // stored CREATE text historically differs from the fresh inline DDL; every other
            // object (including both v47 suggestion tables) compares exactly.
            assertEquals(
                fresh.objects.filterNot { it.startsWith("table|import_source_record|") },
                migrated.objects.filterNot { it.startsWith("table|import_source_record|") },
            )
            assertEquals(fresh.foreignKeys, migrated.foreignKeys)
            assertEquals(fresh.indexes, migrated.indexes)
            listOf("suggestion_dismissal", "suggestion_dedupe_state").forEach { table ->
                val freshSql = normalizeSql(JdbcSqliteDriver(urlOf(freshPath)).use { sqlDriver -> tableSql(sqlDriver, table) })
                val migratedSql = normalizeSql(JdbcSqliteDriver(urlOf(migratedPath)).use { sqlDriver -> tableSql(sqlDriver, table) })
                assertEquals(freshSql, migratedSql, "$table fresh vs migrated CREATE text")
                assertFalse(freshSql.contains("FOREIGN KEY"), "$table stays ledger-scoped by key, not FK: $freshSql")
            }
            assertTrue(fresh.objects.any { it.startsWith("table|suggestion_dismissal|") })
            assertTrue(fresh.objects.any { it.startsWith("table|suggestion_dedupe_state|") })
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    private fun tableCount(
        driver: JdbcSqliteDriver,
        table: String,
    ): Long = queryCount(driver, "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = '$table'")

    private fun tempDatabase(): Path = Files.createTempFile("ledger-data-v46-v47-suggestion-", ".db")

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"
}
