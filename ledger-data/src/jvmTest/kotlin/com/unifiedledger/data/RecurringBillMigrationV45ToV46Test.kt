package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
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
 * B14 (T19) v45 -> v46 recurring-bill migration evidence.
 *
 * The edge is pure additive (nine tables and nine indexes in 45.sqm). The tests pin the fresh
 * schema shape, a genuine v45 file (carrying the B12 and B13 tables) crossing the edge without
 * losing rows, fresh/migrated metadata equality through the whole chain, and the constraints the
 * claim/gate depends on: composite foreign keys, the accepted-candidate/AMOUNT_ONLY CHECK, the
 * partial unique indexes, and the occurrence/request claim uniqueness.
 */
class RecurringBillMigrationV45ToV46Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsVersionFortySixWithEveryRecurringOwner() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)

            assertEquals(48L, LedgerDatabase.Schema.version)
            assertEquals(
                listOf(
                    "recurring_bill_auto_post_attempt",
                    "recurring_bill_draft",
                    "recurring_bill_match_candidate",
                    "recurring_bill_occurrence",
                    "recurring_bill_occurrence_claim",
                    "recurring_bill_occurrence_link",
                    "recurring_bill_occurrence_supersession",
                    "recurring_bill_plan",
                    "recurring_bill_plan_revision",
                    "recurring_bill_reminder",
                ),
                queryStrings(
                    driver,
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name LIKE 'recurring_bill_%' ORDER BY name",
                ),
                "every recurring bill table exists exactly once at the frozen names",
            )
            assertEquals(
                listOf("ledger_id", "plan_id", "name", "current_revision", "created_at", "updated_at"),
                tableColumnNames(driver, "recurring_bill_plan"),
            )
            assertEquals(
                listOf(
                    "ledger_id",
                    "plan_id",
                    "revision",
                    "cadence",
                    "anchor_date",
                    "amount_kind",
                    "fixed_amount_minor",
                    "currency_code",
                    "currency_precision",
                    "handling_mode",
                    "auto_post_authorized",
                    "paused",
                    "effective_from",
                    "effective_until",
                    "payment_account_id",
                    "category_id",
                    "note",
                    "created_at",
                ),
                tableColumnNames(driver, "recurring_bill_plan_revision"),
            )
            assertEquals(
                listOf(
                    "ledger_id",
                    "plan_id",
                    "occurrence_key",
                    "claim_id",
                    "claimant_kind",
                    "request_id",
                    "claim_state",
                    "resulting_transaction_id",
                    "claimed_at",
                    "updated_at",
                ),
                tableColumnNames(driver, "recurring_bill_occurrence_claim"),
            )
            assertEquals(
                listOf(
                    "recurring_bill_auto_post_attempt_unresolved_unique",
                    "recurring_bill_draft_open_unique",
                    "recurring_bill_match_candidate_accepted_unique",
                    "recurring_bill_occurrence_due_idx",
                    "recurring_bill_occurrence_link_active_occurrence_unique",
                    "recurring_bill_occurrence_link_active_transaction_unique",
                    "recurring_bill_occurrence_plan_idx",
                    "recurring_bill_plan_revision_effective_idx",
                    "recurring_bill_reminder_occurrence_idx",
                ),
                queryStrings(
                    driver,
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'recurring_bill_%' ORDER BY name",
                ),
                "all nine recurring bill indexes exist on the fresh schema",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aGenuineV45FileMigratesWithoutLosingRowsAndCreatesEmptyRecurringOwners() {
        val path = tempDatabase()
        try {
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 45)
                assertEquals(
                    2L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('quick_entry_template', 'quick_entry_one_tap_intent')",
                    ),
                    "a genuine v45 file carries both B12 quick-entry tables",
                )
                assertEquals(
                    2L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('transaction_annotation_original_amount', 'manual_create_request_original_amount')",
                    ),
                    "a genuine v45 file carries both B13 original-amount tables",
                )
                assertEquals(
                    0L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name LIKE 'recurring_bill_%'",
                    ),
                    "a genuine v45 file predates every B14 recurring-bill table",
                )
                exec(
                    driver,
                    "INSERT INTO import_request(ledger_id, request_id, operation) " +
                        "VALUES ('ledger-v46','request-v46','intake')",
                )
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 45, 46)

                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request WHERE ledger_id = 'ledger-v46'"))
                assertEquals(
                    1L,
                    queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-existing'"),
                    "the v1 baseline row survives the additive edge",
                )
                assertEquals(
                    2L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('quick_entry_template', 'quick_entry_one_tap_intent')",
                    ),
                    "the v45 -> v46 edge keeps both B12 quick-entry tables",
                )
                assertEquals(
                    2L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type = 'table' " +
                            "AND name IN ('transaction_annotation_original_amount', 'manual_create_request_original_amount')",
                    ),
                    "the v45 -> v46 edge keeps both B13 original-amount tables",
                )
                assertEquals(
                    0L,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_plan"),
                    "the edge fabricates no plan row",
                )
                assertEquals(
                    0L,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence"),
                    "the edge fabricates no occurrence row",
                )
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

            val fresh = schemaMetadata(urlOf(freshPath)).projectToV46()
            val migrated = schemaMetadata(urlOf(migratedPath)).projectToV46()
            assertEquals(
                fresh.objects.filterNot { it.startsWith("table|import_source_record|") },
                migrated.objects.filterNot { it.startsWith("table|import_source_record|") },
                "fresh and migrated agree on every object except the known 42.sqm ALTER TABLE text",
            )
            assertEquals(fresh.foreignKeys, migrated.foreignKeys)
            assertEquals(fresh.indexes, migrated.indexes)
            assertTrue(fresh.objects.any { it.startsWith("table|quick_entry_template|") })
            assertTrue(fresh.objects.any { it.startsWith("table|transaction_annotation_original_amount|") })
            assertTrue(fresh.objects.any { it.startsWith("table|recurring_bill_plan|") })
            assertTrue(fresh.objects.any { it.startsWith("table|recurring_bill_occurrence_claim|") })
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun recurringTablesEnforceCheckForeignKeyAndPartialUniqueContracts() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            configureSqliteConnection(driver)
            seedRecurringConstraintFixture(driver)

            // Claim: one claim per occurrence and one claim per (claimant kind, request).
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    claimInsertSql("claim-duplicate-occurrence", "MANUAL", "request-2"),
                )
            }
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    claimInsertSql("claim-duplicate-request", "MANUAL", "request-1"),
                )
            }
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence_claim(" +
                        "ledger_id, plan_id, occurrence_key, claim_id, claimant_kind, request_id, " +
                        "claim_state, resulting_transaction_id, claimed_at, updated_at) " +
                        "VALUES ('ledger-a','plan-1','occ-1','claim-invalid-kind','BOGUS','request-bad'," +
                        "'CLAIMED',NULL,'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
                )
            }
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence_claim(" +
                        "ledger_id, plan_id, occurrence_key, claim_id, claimant_kind, request_id, " +
                        "claim_state, resulting_transaction_id, claimed_at, updated_at) " +
                        "VALUES ('ledger-a','plan-1','missing-occ','claim-missing-occ','MANUAL','request-missing'," +
                        "'CLAIMED',NULL,'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
                )
            }

            // Accepted candidates: AMOUNT_ONLY cannot be ACCEPTED; at most one ACCEPTED per occurrence.
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_match_candidate(" +
                        "ledger_id, candidate_id, plan_id, occurrence_key, transaction_id, import_candidate_id, " +
                        "evidence_kind, state, evidence_ref, created_at, decided_at) " +
                        "VALUES ('ledger-a','candidate-amount-only','plan-1','occ-1',NULL,NULL," +
                        "'AMOUNT_ONLY','ACCEPTED',NULL,'2026-03-15T00:00:00Z',NULL)",
                )
            }
            exec(
                driver,
                "INSERT INTO recurring_bill_match_candidate(" +
                    "ledger_id, candidate_id, plan_id, occurrence_key, transaction_id, import_candidate_id, " +
                    "evidence_kind, state, evidence_ref, created_at, decided_at) " +
                    "VALUES ('ledger-a','candidate-accepted','plan-1','occ-1',NULL,NULL," +
                    "'DATE_AMOUNT','ACCEPTED',NULL,'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
            )
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_match_candidate(" +
                        "ledger_id, candidate_id, plan_id, occurrence_key, transaction_id, import_candidate_id, " +
                        "evidence_kind, state, evidence_ref, created_at, decided_at) " +
                        "VALUES ('ledger-a','candidate-accepted-2','plan-1','occ-1',NULL,NULL," +
                        "'DATE_AMOUNT','ACCEPTED',NULL,'2026-03-15T00:00:01Z','2026-03-15T00:00:01Z')",
                )
            }

            // Draft: only one OPEN draft per occurrence; a discarded draft may coexist.
            exec(
                driver,
                "INSERT INTO recurring_bill_draft(ledger_id, draft_id, plan_id, occurrence_key, request_id, " +
                    "amount_minor, currency_code, currency_precision, category_id, payment_account_id, " +
                    "occurred_at, note, draft_state, created_at, updated_at) VALUES " +
                    "('ledger-a','draft-open','plan-1','occ-1','draft-request','3580','CNY',2," +
                    "'category-food','account-pay','2026-03-15T00:00:00Z','','OPEN'," +
                    "'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
            )
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_draft(ledger_id, draft_id, plan_id, occurrence_key, request_id, " +
                        "amount_minor, currency_code, currency_precision, category_id, payment_account_id, " +
                        "occurred_at, note, draft_state, created_at, updated_at) VALUES " +
                        "('ledger-a','draft-open-2','plan-1','occ-1','draft-request-2','3580','CNY',2," +
                        "'category-food','account-pay','2026-03-15T00:00:00Z','','OPEN'," +
                        "'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
                )
            }
            exec(
                driver,
                "INSERT INTO recurring_bill_draft(ledger_id, draft_id, plan_id, occurrence_key, request_id, " +
                    "amount_minor, currency_code, currency_precision, category_id, payment_account_id, " +
                    "occurred_at, note, draft_state, created_at, updated_at) VALUES " +
                    "('ledger-a','draft-discarded','plan-1','occ-1','draft-request-3','3580','CNY',2," +
                    "'category-food','account-pay','2026-03-15T00:00:00Z','','DISCARDED'," +
                    "'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
            )

            // Link: one ACTIVE link per occurrence; revoking frees the occurrence for a new link.
            exec(
                driver,
                "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, " +
                    "transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                    "VALUES ('ledger-a','link-1','plan-1','occ-1','tx-1','ACTIVE','MANUAL_LINK',NULL," +
                    "'2026-03-15T00:00:00Z',NULL)",
            )
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, " +
                        "transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                        "VALUES ('ledger-a','link-2','plan-1','occ-1','tx-2','ACTIVE','MANUAL_LINK',NULL," +
                        "'2026-03-15T00:00:00Z',NULL)",
                )
            }
            exec(
                driver,
                "UPDATE recurring_bill_occurrence_link SET link_state = 'REVOKED', revoked_at = '2026-03-15T00:01:00Z' " +
                    "WHERE ledger_id = 'ledger-a' AND link_id = 'link-1'",
            )
            exec(
                driver,
                "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, " +
                    "transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                    "VALUES ('ledger-a','link-2','plan-1','occ-1','tx-2','ACTIVE','MANUAL_LINK',NULL," +
                    "'2026-03-15T00:02:00Z',NULL)",
            )

            // FK: a link to a missing transaction is refused.
            assertFailsWith<SQLException> {
                exec(
                    driver,
                    "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, " +
                        "transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                        "VALUES ('ledger-a','link-missing-tx','plan-1','occ-1','tx-missing','REVOKED','MANUAL_LINK'," +
                        "NULL,'2026-03-15T00:03:00Z','2026-03-15T00:03:00Z')",
                )
            }
        } finally {
            driver.close()
        }
    }

    private fun seedRecurringConstraintFixture(driver: JdbcSqliteDriver) {
        exec(
            driver,
            "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, " +
                "currency_precision, owned_by_user, real_account, system_role, hidden, active) VALUES " +
                "('ledger-a','account-pay','支付账户','ASSET','CNY',2,1,1,NULL,0,1)," +
                "('ledger-a','account-expense','费用账户','EXPENSE','CNY',2,0,0,NULL,0,1)",
        )
        exec(
            driver,
            "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('ledger-a','category-food','EXPENSE',NULL,NULL,1)",
        )
        exec(
            driver,
            "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) VALUES " +
                "('tx-1','ledger-a','EXPENSE',NULL),('tx-2','ledger-a','EXPENSE',NULL)",
        )
        exec(
            driver,
            "INSERT INTO recurring_bill_plan(ledger_id, plan_id, name, current_revision, created_at, updated_at) " +
                "VALUES ('ledger-a','plan-1','房租',1,'2026-03-01T00:00:00Z','2026-03-01T00:00:00Z')",
        )
        exec(
            driver,
            "INSERT INTO recurring_bill_plan_revision(ledger_id, plan_id, revision, cadence, anchor_date, " +
                "amount_kind, fixed_amount_minor, currency_code, currency_precision, handling_mode, " +
                "auto_post_authorized, paused, effective_from, effective_until, payment_account_id, " +
                "category_id, note, created_at) VALUES ('ledger-a','plan-1',1,'MONTHLY','2026-03-15','FIXED'," +
                "3580,'CNY',2,'REMIND_ONLY',0,0,'2026-03-15',NULL,'account-pay','category-food','','" +
                "2026-03-01T00:00:00Z')",
        )
        exec(
            driver,
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, " +
                "plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) " +
                "VALUES ('ledger-a','plan-1','occ-1','2026-03-15',1,'DUE_REMINDER',0,0," +
                "'2026-03-01T00:00:00Z','2026-03-01T00:00:00Z')",
        )
        exec(
            driver,
            "INSERT INTO recurring_bill_occurrence_claim(ledger_id, plan_id, occurrence_key, claim_id, " +
                "claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at) " +
                "VALUES ('ledger-a','plan-1','occ-1','claim-1','MANUAL','request-1','CLAIMED',NULL," +
                "'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')",
        )
    }

    private fun claimInsertSql(
        claimId: String,
        claimantKind: String,
        requestId: String,
    ): String =
        "INSERT INTO recurring_bill_occurrence_claim(ledger_id, plan_id, occurrence_key, claim_id, " +
            "claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at) " +
            "VALUES ('ledger-a','plan-1','occ-1','$claimId','$claimantKind','$requestId','CLAIMED',NULL," +
            "'2026-03-15T00:00:00Z','2026-03-15T00:00:00Z')"

    private fun exec(
        driver: JdbcSqliteDriver,
        sql: String,
    ) {
        driver.execute(null, sql, 0)
    }

    private fun queryStrings(
        driver: JdbcSqliteDriver,
        sql: String,
    ): List<String> =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    val values = mutableListOf<String>()
                    while (cursor.next().value) values += requireNotNull(cursor.getString(0))
                    QueryResult.Value(values.toList())
                },
                0,
            ).value

    /**
     * Projects the CURRENT fresh schema back to the v46 surface this test verifies: the post-v46
     * B16 suggestion-state owners (the two tables from 46.sqm) are removed before the
     * object-for-object comparison so the v45 -> v46 migration is compared against a clean v46.
     */
    private fun SchemaMetadata.projectToV46(): SchemaMetadata {
        val postV46TableNames =
            setOf(
                "suggestion_dismissal",
                "suggestion_dedupe_state",
            )
        return copy(
            objects = objects.filterNot { row -> row.split('|').getOrNull(1) in postV46TableNames },
            foreignKeys = foreignKeys.filterNot { row -> row.substringBefore('|') in postV46TableNames },
            indexes = indexes.filterNot { row -> row.substringBefore('|') in postV46TableNames },
        )
    }

    private fun tempDatabase(): Path = Files.createTempFile("ledger-data-v45-v46-recurring-", ".db")

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"
}
