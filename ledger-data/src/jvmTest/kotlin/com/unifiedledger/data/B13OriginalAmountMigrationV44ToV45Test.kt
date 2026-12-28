package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.sql.SQLException
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class B13OriginalAmountMigrationV44ToV45Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsVersion46WithBothOriginalAmountTables() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            assertEquals(48L, LedgerDatabase.Schema.version)
            assertEquals(
                listOf(
                    "ledger_id",
                    "transaction_id",
                    "annotation_revision",
                    "original_amount_minor",
                    "original_currency_code",
                    "original_currency_precision",
                    "source_reported_settlement_minor",
                    "source_reported_settlement_currency_code",
                    "source_reported_settlement_currency_precision",
                    "channel",
                    "quoted_rate_numerator",
                    "quoted_rate_denominator",
                    "quoted_rate_direction",
                    "original_amount_source",
                    "note",
                    "reference_id",
                ),
                tableColumnNames(driver, "transaction_annotation_original_amount"),
            )
            assertEquals(
                listOf("ledger_id", "request_kind", "request_id", "original_amount_canonical"),
                tableColumnNames(driver, "manual_create_request_original_amount"),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM transaction_annotation_original_amount"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM manual_create_request_original_amount"))
            assertTrue(triggerSql(driver, "transaction_annotation_original_amount_guard_update").contains("BEFORE UPDATE"))
            assertTrue(triggerSql(driver, "transaction_annotation_original_amount_guard_delete").contains("BEFORE DELETE"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aV44FileMigratesToV45WithIdenticalShapeAndExistingRows() {
        val freshPath = Files.createTempFile("b13-v45-fresh-", ".db")
        val migratedPath = Files.createTempFile("b13-v45-migrated-", ".db")
        try {
            JdbcSqliteDriver(urlOf(freshPath), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
            }
            JdbcSqliteDriver(urlOf(migratedPath), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                driver.execute(null, "INSERT INTO catalog_version(ledger_id, version) VALUES ('ledger-b13', 7)", 0)
                driver.execute(null, "DROP TRIGGER transaction_annotation_original_amount_guard_update", 0)
                driver.execute(null, "DROP TRIGGER transaction_annotation_original_amount_guard_delete", 0)
                driver.execute(null, "DROP TABLE transaction_annotation_original_amount", 0)
                driver.execute(null, "DROP TABLE manual_create_request_original_amount", 0)
                driver.execute(null, "PRAGMA user_version = 44", 0)
                assertEquals(
                    0L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('transaction_annotation_original_amount', 'manual_create_request_original_amount')",
                    ),
                )
                LedgerDatabase.Schema.migrate(driver, 44, 45)
                assertEquals(7L, queryCount(driver, "SELECT version FROM catalog_version WHERE ledger_id = 'ledger-b13'"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM transaction_annotation_original_amount"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM manual_create_request_original_amount"))
            }
            val fresh = schemaMetadata(urlOf(freshPath)).projectToV45()
            val migrated = schemaMetadata(urlOf(migratedPath)).projectToV45()
            assertEquals(fresh, migrated, "fresh and migrated v45 must have identical schema metadata")
            assertTrue(migrated.objects.any { it.startsWith("table|transaction_annotation_original_amount|") })
            assertTrue(migrated.objects.any { it.startsWith("table|manual_create_request_original_amount|") })
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun originalAmountRowsEnforceChecksForeignKeysAndImmutability() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, migrationSqliteProperties())
        try {
            LedgerDatabase.Schema.create(driver)
            seedAnnotationParent(driver)
            driver.execute(
                null,
                "INSERT INTO transaction_annotation_original_amount(" +
                    "ledger_id, transaction_id, annotation_revision, original_amount_minor, original_currency_code, " +
                    "original_currency_precision, source_reported_settlement_minor, source_reported_settlement_currency_code, " +
                    "source_reported_settlement_currency_precision, channel, quoted_rate_numerator, quoted_rate_denominator, " +
                    "quoted_rate_direction, original_amount_source, note, reference_id) VALUES (" +
                    "'ledger-b13', 'tx-b13', 1, 1000, 'USD', 2, 7200, 'CNY', 2, 'channel-a', '36', '5', " +
                    "'1 USD = 7.2 CNY', 'USER_ENTERED', 'travel', 'ref-a')",
                0,
            )
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_annotation_original_amount WHERE ledger_id = 'ledger-b13'"),
            )
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "UPDATE transaction_annotation_original_amount SET original_amount_minor = 2000 WHERE ledger_id = 'ledger-b13'",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "DELETE FROM transaction_annotation_original_amount WHERE ledger_id = 'ledger-b13'",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO transaction_annotation_original_amount(" +
                        "ledger_id, transaction_id, annotation_revision, original_amount_minor, original_currency_code, " +
                        "original_currency_precision, source_reported_settlement_currency_code, original_amount_source) VALUES (" +
                        "'ledger-b13', 'tx-b13', 2, 1000, 'USD', 2, 'CNY', 'USER_ENTERED')",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO transaction_annotation_original_amount(" +
                        "ledger_id, transaction_id, annotation_revision, original_amount_minor, original_currency_code, " +
                        "original_currency_precision, original_amount_source) VALUES (" +
                        "'ledger-b13', 'tx-b13', 1, 1000, 'USD', 2, 'NOT_A_SOURCE')",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO transaction_annotation_original_amount(" +
                        "ledger_id, transaction_id, annotation_revision, original_amount_minor, original_currency_code, " +
                        "original_currency_precision, original_amount_source) VALUES (" +
                        "'ledger-b13', 'tx-b13', 99, 1000, 'USD', 2, 'USER_ENTERED')",
                    0,
                )
            }
            driver.execute(
                null,
                "INSERT INTO manual_create_request_original_amount(ledger_id, request_kind, request_id, original_amount_canonical) " +
                    "VALUES ('ledger-b13', 'EXPENSE', 'req-b13', 'original-amount-info/v1|originalMinor=1000|originalCurrency=USD|originalPrecision=2|settlementMinor=~|settlementCurrency=~|settlementPrecision=~|channel=~|quotedRate=~|quotedRateDirection=~|source=USER_ENTERED|note=~|referenceId=~')",
                0,
            )
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO manual_create_request_original_amount(ledger_id, request_kind, request_id, original_amount_canonical) " +
                        "VALUES ('ledger-b13', 'EXPENSE', 'req-b13', 'duplicate')",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO manual_create_request_original_amount(ledger_id, request_kind, request_id, original_amount_canonical) " +
                        "VALUES ('ledger-b13', 'REFUND', 'req-b13-refund', 'x')",
                    0,
                )
            }
        } finally {
            driver.close()
        }
    }

    private fun seedAnnotationParent(driver: JdbcSqliteDriver) {
        driver.execute(
            null,
            "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) VALUES ('tx-b13', 'ledger-b13', 'EXPENSE', NULL)",
            0,
        )
        driver.execute(null, "INSERT INTO posting_set(posting_set_id, ledger_id) VALUES ('ps-b13', 'ledger-b13')", 0)
        driver.execute(
            null,
            "INSERT INTO transaction_version(version_id, transaction_id, ledger_id, version_number, posting_set_id, " +
                "occurred_at, statistics_at, effective_at, note) VALUES ('v-b13', 'tx-b13', 'ledger-b13', 1, 'ps-b13', " +
                "'2026-03-05T02:00:00Z', '2026-03-05T02:00:00Z', '2026-03-05T02:00:00Z', NULL)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO transaction_annotation_revision(ledger_id, transaction_id, annotation_revision, " +
                "observed_transaction_version_id, merchant_id, request_id, created_at) VALUES (" +
                "'ledger-b13', 'tx-b13', 1, 'v-b13', NULL, 'req-annot-b13', '2026-03-05T03:00:00Z')",
            0,
        )
    }

    /**
     * Projects the CURRENT fresh schema back to the v45 surface this test verifies. Both the fresh
     * database and the migrated copy are created at [LedgerDatabase.Schema.version] (v47 once B14
     * and B16 land); the post-v45 B14 recurring-bill owners (the nine tables and nine indexes from
     * 45.sqm) and the post-v45 B16 suggestion-state owners (the two tables from 46.sqm) are
     * removed before the object-for-object v45 comparison.
     */
    private fun SchemaMetadata.projectToV45(): SchemaMetadata {
        val postV45TableNames =
            setOf(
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
        val postV45ObjectNames =
            postV45TableNames +
                setOf(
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
            objects = objects.filterNot { row -> row.split('|').getOrNull(1) in postV45ObjectNames },
            foreignKeys = foreignKeys.filterNot { row -> row.substringBefore('|') in postV45TableNames },
            indexes = indexes.filterNot { row -> row.substringBefore('|') in postV45TableNames },
        )
    }

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"
}
