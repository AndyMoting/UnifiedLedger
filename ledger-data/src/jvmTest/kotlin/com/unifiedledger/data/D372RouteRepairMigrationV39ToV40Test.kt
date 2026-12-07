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

/**
 * D-372 v39 -> v40 migration evidence for the legacy `incomplete` repair edge.
 *
 * The edge swaps one trigger: `import_status_history_transition_guard` now allows
 * `incomplete -> confirmed` when an `import_candidate_route_revision` row exists for that
 * `(ledger_id, candidate_id)`. Every other branch stays frozen, so an `incomplete` candidate
 * without a route still aborts and `confirmed`/`rejected` stay terminal. The trigger text is
 * created identically in `39.sqm` and the fresh `Ledger.sq`.
 */
class D372RouteRepairMigrationV39ToV40Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsTheCurrentVersion() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)

            assertEquals(42L, LedgerDatabase.Schema.version)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM sqlite_master WHERE type='trigger' AND name='import_status_history_transition_guard'",
                ),
            )
            assertEquals(
                true,
                triggerSql(driver, "import_status_history_transition_guard").contains("import_candidate_route_revision"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun anIncompleteCandidateWithAnAppendedRouteCanBeConfirmedAfterTheEdge() {
        val path = Files.createTempFile("ledger-data-v39-v40-route-repair-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            DriverManager.getConnection(url).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 39)
                seedIncompleteCandidate(driver, "ledger-m40", "candidate-m40-route", "request-m40-intake")
                driver.execute(
                    null,
                    "INSERT INTO import_request VALUES ('ledger-m40','request-m40-route','confirm_candidate')",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                        "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, created_at) " +
                        "VALUES ('ledger-m40','candidate-m40-route',1,'request-m40-route',NULL,'ordinary_expense'," +
                        "'hash-m40','category-m40','account-m40','2026-11-30T09:00:00+08:00')",
                    0,
                )
                // The v39 guard still treats `incomplete` as terminal, so the edge has work to do.
                assertFailsWith<SQLException> {
                    appendConfirmed(driver, "ledger-m40", "candidate-m40-route", "request-m40-confirm")
                }
            }
            JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 39, 40)

                assertEquals(42L, LedgerDatabase.Schema.version)
                appendConfirmed(driver, "ledger-m40", "candidate-m40-route", "request-m40-confirm")
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_candidate_status_history " +
                            "WHERE ledger_id='ledger-m40' AND candidate_id='candidate-m40-route' AND status='confirmed'",
                    ),
                    "the route-backed repair becomes appendable after the edge",
                )
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun anIncompleteCandidateWithoutARouteStillAborts() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedIncompleteCandidate(driver, "ledger-m40b", "candidate-m40b", "request-m40b-intake")

            assertFailsWith<SQLException> {
                appendConfirmed(driver, "ledger-m40b", "candidate-m40b", "request-m40b-confirm")
            }
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_status_history WHERE candidate_id='candidate-m40b'"),
                "the refused append leaves the single intake row",
            )
            // An `incomplete` candidate may still not move to any other status either.
            driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m40b','request-m40b-reject','reject_candidate')", 0)
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                        "request_id, operation_class) VALUES ('ledger-m40b','candidate-m40b',2,'status-m40b-reject'," +
                        "'rejected','request-m40b-reject','status_transition')",
                    0,
                )
            }
        } finally {
            driver.close()
        }
    }

    @Test
    fun confirmedAndRejectedStayTerminal() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m40c','request-m40c-intake','intake')", 0)
            driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m40c','request-m40c-decide','confirm_candidate')", 0)
            // The route rows and the refused status rows carry real request owners, so a wrongly
            // permitted insert would fail on its own terms and the trigger stays the only reason.
            driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m40c','request-m40c-route','confirm_candidate')", 0)
            driver.execute(null, "INSERT INTO import_request VALUES ('ledger-m40c','request-m40c-again','confirm_candidate')", 0)
            driver.execute(
                null,
                "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, " +
                    "record_kind, content_hash, contract_version, completeness) VALUES " +
                    "('ledger-m40c','source-m40c','request-m40c-intake','pick-m40c',0,'ordinary_flow_source'," +
                    "'hash-m40c',1,'valid_incomplete')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                    "VALUES ('ledger-m40c','candidate-m40c','source-m40c','ordinary_flow','0.50','ordinary_flow_source',1)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                    "request_id, operation_class) VALUES ('ledger-m40c','candidate-m40c',1,'status-m40c-intake'," +
                    "'pending_confirmation','request-m40c-intake','creation')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                    "request_id, operation_class) VALUES ('ledger-m40c','candidate-m40c',2,'status-m40c-confirmed'," +
                    "'confirmed','request-m40c-decide','status_transition')",
                0,
            )
            // Even with a route present, `confirmed` is the end of the chain.
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, created_at) " +
                    "VALUES ('ledger-m40c','candidate-m40c',1,'request-m40c-route',NULL,'ordinary_expense'," +
                    "'hash-m40c','category-m40c','account-m40c','2026-11-30T09:00:00+08:00')",
                0,
            )
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                        "request_id, operation_class) VALUES ('ledger-m40c','candidate-m40c',3,'status-m40c-again'," +
                        "'confirmed','request-m40c-again','status_transition')",
                    0,
                )
            }
            assertFailsWith<SQLException> {
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                        "request_id, operation_class) VALUES ('ledger-m40c','candidate-m40c',3,'status-m40c-reject-after'," +
                        "'rejected','request-m40c-again','status_transition')",
                    0,
                )
            }
        } finally {
            driver.close()
        }
    }

    private fun seedIncompleteCandidate(
        driver: JdbcSqliteDriver,
        ledger: String,
        candidate: String,
        intakeRequest: String,
    ) {
        driver.execute(null, "INSERT INTO import_request VALUES ('$ledger','$intakeRequest','intake')", 0)
        driver.execute(
            null,
            "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, " +
                "record_kind, content_hash, contract_version, completeness) VALUES ('$ledger','source-$candidate'," +
                "'$intakeRequest','pick-$ledger',0,'transfer_flow_source_missing_leg','hash-$ledger',2,'valid_incomplete')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                "VALUES ('$ledger','$candidate','source-$candidate','transfer_flow_missing_leg','0.50'," +
                "'transfer_flow_source_missing_leg',1)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                "request_id, operation_class) VALUES ('$ledger','$candidate',1,'status-$candidate-intake'," +
                "'incomplete','$intakeRequest','creation')",
            0,
        )
    }

    private fun appendConfirmed(
        driver: JdbcSqliteDriver,
        ledger: String,
        candidate: String,
        confirmRequest: String,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledger','$confirmRequest','confirm_candidate') " +
                "ON CONFLICT (ledger_id, request_id) DO NOTHING",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                "request_id, operation_class) VALUES ('$ledger','$candidate',2,'status-$candidate-confirmed'," +
                "'confirmed','$confirmRequest','status_transition')",
            0,
        )
    }
}
