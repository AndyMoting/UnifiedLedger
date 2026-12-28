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
import kotlin.test.assertTrue

/**
 * B14 F02 v47 -> v48 recurring-bill reschedule migration evidence.
 *
 * The edge is pure additive: one supersession marker table with a composite PK and a deferred
 * composite foreign key to recurring_bill_occurrence. Occurrence rows, their legacy v1 keys and
 * every pre-existing recurring owner survive unchanged; the marker table starts empty. Fresh and
 * migrated schemas agree object for object across the whole chain (apart from the historical
 * 42.sqm ALTER TABLE text for import_source_record).
 */
class RecurringBillRescheduleMigrationV47ToV48Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsVersionFortyEightWithTheSupersessionMarkerTable() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, migrationSqliteProperties())
        try {
            LedgerDatabase.Schema.create(driver)
            assertEquals(48L, LedgerDatabase.Schema.version)
            assertEquals(
                listOf("ledger_id", "plan_id", "occurrence_key", "superseded_at"),
                tableColumnNames(driver, "recurring_bill_occurrence_supersession"),
            )
            val sql = normalizeSql(tableSql(driver, "recurring_bill_occurrence_supersession"))
            assertTrue(sql.contains("PRIMARY KEY (ledger_id, plan_id, occurrence_key)"), sql)
            assertTrue(
                sql.contains(
                    "FOREIGN KEY (ledger_id, plan_id, occurrence_key) " +
                        "REFERENCES recurring_bill_occurrence(ledger_id, plan_id, occurrence_key) " +
                        "DEFERRABLE INITIALLY DEFERRED",
                ),
                sql,
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aGenuineV47FilePreservesOccurrencesAndLegacyV1KeysAcrossTheAdditiveEdge() {
        val path = tempDatabase()
        try {
            val legacyKey = "v1|9:ledger-v47|6:plan-1|2026-03-15"
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 47)
                assertEquals(
                    0L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = 'recurring_bill_occurrence_supersession'",
                    ),
                    "a genuine v47 file predates the supersession marker table",
                )
                exec(
                    driver,
                    "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, " +
                        "currency_precision, owned_by_user, real_account, system_role, hidden, active) VALUES " +
                        "('ledger-v47','account-pay','支付账户','ASSET','CNY',2,1,1,NULL,0,1)",
                )
                exec(
                    driver,
                    "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                        "VALUES ('ledger-v47','category-food','EXPENSE',NULL,NULL,1)",
                )
                exec(
                    driver,
                    "INSERT INTO recurring_bill_plan(ledger_id, plan_id, name, current_revision, created_at, updated_at) " +
                        "VALUES ('ledger-v47','plan-1','房租',1,'2026-03-01T00:00:00Z','2026-03-01T00:00:00Z')",
                )
                exec(
                    driver,
                    "INSERT INTO recurring_bill_plan_revision(ledger_id, plan_id, revision, cadence, anchor_date, " +
                        "amount_kind, fixed_amount_minor, currency_code, currency_precision, handling_mode, " +
                        "auto_post_authorized, paused, effective_from, effective_until, payment_account_id, " +
                        "category_id, note, created_at) VALUES ('ledger-v47','plan-1',1,'MONTHLY','2026-03-15','FIXED'," +
                        "3580,'CNY',2,'REMIND_ONLY',0,0,'2026-03-15',NULL,'account-pay','category-food','','" +
                        "2026-03-01T00:00:00Z')",
                )
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, " +
                        "plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) " +
                        "VALUES ('ledger-v47','plan-1','$legacyKey','2026-03-15',1,'DUE_REMINDER',0,0," +
                        "'2026-03-01T00:00:00Z','2026-03-01T00:00:00Z')",
                )
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence_claim(ledger_id, plan_id, occurrence_key, claim_id, " +
                        "claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at) " +
                        "VALUES ('ledger-v47','plan-1','$legacyKey','claim-v47','MANUAL','request-v47','CLAIMED',NULL," +
                        "'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
                )
                LedgerDatabase.Schema.migrate(driver, 47, 48)
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM recurring_bill_occurrence WHERE ledger_id = 'ledger-v47' " +
                            "AND plan_id = 'plan-1' AND occurrence_key = '$legacyKey' AND scheduled_date = '2026-03-15' " +
                            "AND stage = 'DUE_REMINDER'",
                    ),
                    "the v47 occurrence and its legacy v1 key survive unchanged",
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'claim-v47' " +
                            "AND occurrence_key = '$legacyKey' AND claim_state = 'CLAIMED'",
                    ),
                    "existing claims survive the additive edge",
                )
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
                configureSqliteConnection(driver)
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence_supersession(ledger_id, plan_id, occurrence_key, superseded_at) " +
                        "VALUES ('ledger-v47','plan-1','$legacyKey','2026-04-01T00:00:00Z')",
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
                assertEquals(
                    1L,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '$legacyKey'"),
                    "marking supersession never deletes the occurrence history row",
                )
                assertFailsWith<SQLException> {
                    exec(
                        driver,
                        "INSERT INTO recurring_bill_occurrence_supersession(ledger_id, plan_id, occurrence_key, superseded_at) " +
                            "VALUES ('ledger-v47','plan-1','$legacyKey','2026-04-02T00:00:00Z')",
                    )
                }
                assertFailsWith<SQLException> {
                    exec(
                        driver,
                        "INSERT INTO recurring_bill_occurrence_supersession(ledger_id, plan_id, occurrence_key, superseded_at) " +
                            "VALUES ('ledger-v47','plan-1','missing-occurrence','2026-04-02T00:00:00Z')",
                    )
                }
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun freshAndMigratedSchemasAgreeAcrossTheWholeChain() {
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
            assertEquals(
                fresh.objects.filterNot { it.startsWith("table|import_source_record|") },
                migrated.objects.filterNot { it.startsWith("table|import_source_record|") },
                "fresh and migrated agree on every object except the known 42.sqm ALTER TABLE text",
            )
            assertEquals(fresh.foreignKeys, migrated.foreignKeys)
            assertEquals(fresh.indexes, migrated.indexes)
            assertTrue(fresh.objects.any { it.startsWith("table|recurring_bill_occurrence_supersession|") })
            assertTrue(fresh.foreignKeys.any { it.startsWith("recurring_bill_occurrence_supersession|") })
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    private fun exec(
        driver: JdbcSqliteDriver,
        sql: String,
    ) {
        driver.execute(null, sql, 0)
    }

    private fun tempDatabase(): Path = Files.createTempFile("ledger-data-v47-v48-reschedule-", ".db")

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"
}
