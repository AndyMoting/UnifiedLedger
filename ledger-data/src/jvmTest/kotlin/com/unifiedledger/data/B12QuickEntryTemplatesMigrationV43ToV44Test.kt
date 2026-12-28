package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class B12QuickEntryTemplatesMigrationV43ToV44Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsVersion46WithBothQuickEntryTables() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            assertEquals(48L, LedgerDatabase.Schema.version)
            assertEquals(
                listOf(
                    "ledger_id",
                    "template_id",
                    "name",
                    "entry_kind",
                    "account_id",
                    "to_account_id",
                    "category_id",
                    "amount_minor",
                    "currency_code",
                    "note",
                    "execution_mode",
                    "one_tap_authorized",
                    "enabled",
                    "sort_order",
                    "revision",
                    "created_at",
                    "updated_at",
                ),
                tableColumnNames(driver, "quick_entry_template"),
            )
            assertEquals(
                listOf(
                    "ledger_id",
                    "intent_id",
                    "template_id",
                    "request_id",
                    "entry_kind",
                    "account_id",
                    "category_id",
                    "amount_minor",
                    "currency_code",
                    "note",
                    "occurred_at",
                    "state",
                    "resulting_transaction_id",
                    "created_at",
                    "updated_at",
                ),
                tableColumnNames(driver, "quick_entry_one_tap_intent"),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM quick_entry_template"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM quick_entry_one_tap_intent"))
            val indexNames =
                driver
                    .executeQuery(
                        null,
                        "SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'quick_entry_%'",
                        { cursor ->
                            val names = buildList { while (cursor.next().value) add(requireNotNull(cursor.getString(0))) }
                            QueryResult.Value(names)
                        },
                        0,
                    ).value
            assertEquals(
                listOf(
                    "quick_entry_one_tap_intent_state_idx",
                    "quick_entry_one_tap_intent_template_idx",
                    "quick_entry_one_tap_intent_unresolved_unique",
                    "quick_entry_template_order_idx",
                ),
                indexNames.sorted(),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aV43FileMigratesToV44WithIdenticalShapeAndExistingRows() {
        val freshPath = Files.createTempFile("b12-v44-fresh-", ".db")
        val migratedPath = Files.createTempFile("b12-v44-migrated-", ".db")
        try {
            JdbcSqliteDriver(urlOf(freshPath), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
            }
            DriverManager.getConnection(urlOf(migratedPath)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(migratedPath), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 43)
                assertEquals(
                    0L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name IN ('quick_entry_template', 'quick_entry_one_tap_intent')",
                    ),
                    "a v43 file has neither B12 table before the edge",
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-existing'"))
                assertEquals(2L, queryCount(driver, "SELECT count(*) FROM posting"))
                LedgerDatabase.Schema.migrate(driver, 43, 44)
                assertEquals(
                    2L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name IN ('quick_entry_template', 'quick_entry_one_tap_intent')",
                    ),
                    "the v43 -> v44 edge creates both B12 tables",
                )
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM quick_entry_template"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM quick_entry_one_tap_intent"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-existing'"))
                assertEquals(2L, queryCount(driver, "SELECT count(*) FROM posting"))
                assertEquals(
                    2L,
                    queryCount(driver, "SELECT count(*) FROM posting WHERE amount_minor IN (3580, -3580)"),
                    "the existing baseline posting rows survive the additive edge",
                )
            }
            val fresh = schemaMetadata(urlOf(freshPath)).projectToV44()
            val migrated = schemaMetadata(urlOf(migratedPath)).projectToV44()
            assertEquals(
                fresh.objects.filterNot { it.startsWith("table|import_source_record|") },
                migrated.objects.filterNot { it.startsWith("table|import_source_record|") },
                "fresh and migrated v44 agree on every object outside the ALTERed import_source_record",
            )
            assertEquals(fresh.foreignKeys, migrated.foreignKeys)
            assertEquals(fresh.indexes, migrated.indexes)
            assertTrue(
                migrated.objects.any { it.startsWith("table|quick_entry_template|") },
                "the migrated schema carries quick_entry_template",
            )
            assertTrue(
                migrated.objects.any { it.startsWith("table|quick_entry_one_tap_intent|") },
                "the migrated schema carries quick_entry_one_tap_intent",
            )
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun theMigratedV44TablesAcceptValidRowsAndEnforceOneTapAuthorization() {
        val path = Files.createTempFile("b12-v44-shape-", ".db")
        try {
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 44)
                driver.execute(
                    null,
                    "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, system_role, hidden, active) " +
                        "VALUES ('ledger-a', 'asset-b12', '现金', 'ASSET', 'CNY', 2, 1, 1, NULL, 0, 1)",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, system_role, hidden, active) " +
                        "VALUES ('ledger-a', 'expense-b12', '餐饮', 'EXPENSE', 'CNY', 2, 0, 0, NULL, 1, 1)",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                        "VALUES ('ledger-a', 'cat-parent-b12', 'EXPENSE', NULL, NULL, 1)",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                        "VALUES ('ledger-a', 'cat-b12', 'EXPENSE', 'cat-parent-b12', 'expense-b12', 1)",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO quick_entry_template(ledger_id, template_id, name, entry_kind, account_id, to_account_id, category_id, " +
                        "amount_minor, currency_code, note, execution_mode, one_tap_authorized, enabled, sort_order, revision, created_at, updated_at) " +
                        "VALUES ('ledger-a', 'tpl-1', '早餐', 'EXPENSE', 'asset-b12', NULL, 'cat-b12', 3580, 'CNY', '豆浆', 'ONE_TAP', 1, 1, 0, 1, " +
                        "'2026-03-07T02:00:00Z', '2026-03-07T02:00:00Z')",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO quick_entry_one_tap_intent(ledger_id, intent_id, template_id, request_id, entry_kind, account_id, category_id, " +
                        "amount_minor, currency_code, note, occurred_at, state, resulting_transaction_id, created_at, updated_at) " +
                        "VALUES ('ledger-a', 'intent-1', 'tpl-1', 'request-1', 'EXPENSE', 'asset-b12', 'cat-b12', 3580, 'CNY', '豆浆', " +
                        "'2026-03-07T03:00:00Z', 'UNKNOWN_COMMIT', NULL, '2026-03-07T03:00:00Z', '2026-03-07T03:00:00Z')",
                    0,
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM quick_entry_template WHERE template_id = 'tpl-1'"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM quick_entry_one_tap_intent WHERE intent_id = 'intent-1'"))
                var rejected = false
                try {
                    driver.execute(
                        null,
                        "INSERT INTO quick_entry_template(ledger_id, template_id, name, entry_kind, account_id, to_account_id, category_id, " +
                            "amount_minor, currency_code, note, execution_mode, one_tap_authorized, enabled, sort_order, revision, created_at, updated_at) " +
                            "VALUES ('ledger-a', 'tpl-2', '转账', 'TRANSFER', 'asset-b12', NULL, NULL, 100, 'CNY', NULL, 'ONE_TAP', 1, 1, 0, 1, " +
                            "'2026-03-07T02:00:00Z', '2026-03-07T02:00:00Z')",
                        0,
                    )
                } catch (expected: java.sql.SQLException) {
                    rejected = true
                }
                assertTrue(rejected, "ONE_TAP refuses non-expense/income templates at the schema boundary")
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"

    /**
     * Projects the CURRENT fresh schema back to the v44 surface this test verifies. The fresh
     * database is created at [LedgerDatabase.Schema.version] (v47 once B13, B14 and B16 land),
     * while the migration leg stops at the v43 -> v44 edge, so the post-v44 B13 owners (the two
     * tables and the two guard triggers from 44.sqm), the post-v44 B14 recurring-bill owners (the
     * nine tables and nine indexes from 45.sqm) and the post-v44 B16 suggestion-state owners (the
     * two tables from 46.sqm) are removed before the object-for-object comparison. Everything v44
     * and earlier still compares exactly.
     */
    private fun SchemaMetadata.projectToV44(): SchemaMetadata {
        val postV44TableNames =
            setOf(
                "transaction_annotation_original_amount",
                "manual_create_request_original_amount",
                "recurring_bill_plan",
                "recurring_bill_plan_revision",
                "recurring_bill_occurrence",
                "recurring_bill_occurrence_claim",
                "recurring_bill_match_candidate",
                "recurring_bill_occurrence_supersession",
                "recurring_bill_occurrence_link",
                "recurring_bill_reminder",
                "recurring_bill_draft",
                "recurring_bill_auto_post_attempt",
                "suggestion_dismissal",
                "suggestion_dedupe_state",
            )
        val postV44ObjectNames =
            postV44TableNames +
                setOf(
                    "transaction_annotation_original_amount_guard_update",
                    "transaction_annotation_original_amount_guard_delete",
                    "recurring_bill_plan_revision_effective_idx",
                    "recurring_bill_occurrence_due_idx",
                    "recurring_bill_occurrence_plan_idx",
                    "recurring_bill_match_candidate_accepted_unique",
                    "recurring_bill_occurrence_link_active_occurrence_unique",
                    "recurring_bill_occurrence_link_active_transaction_unique",
                    "recurring_bill_reminder_occurrence_idx",
                    "recurring_bill_draft_open_unique",
                    "recurring_bill_auto_post_attempt_unresolved_unique",
                )
        return copy(
            objects = objects.filterNot { row -> row.split('|').getOrNull(1) in postV44ObjectNames },
            foreignKeys = foreignKeys.filterNot { row -> row.substringBefore('|') in postV44TableNames },
            indexes = indexes.filterNot { row -> row.substringBefore('|') in postV44TableNames },
        )
    }
}
