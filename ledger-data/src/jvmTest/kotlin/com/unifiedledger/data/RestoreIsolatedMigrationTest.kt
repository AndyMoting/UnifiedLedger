package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.data.db.LedgerDatabase
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * P7-06 06.C (D-179; spec `2026-09-25-p7-06-restore-preflight-design.md` sections 6.3 and 6.4): the
 * strict isolated-migration helper, the authoritative `user_version` reader, the FK check and the
 * domain validation. Every branch is exercised on a real SQLite FILE (an in-memory URL would give
 * each driver a fresh database, so it cannot model the multi-open isolated copy).
 *
 * The desktop lenient stamp/guess branches are deliberately absent: a `from == 0` payload is NOT in
 * the supported set here and must be refused, which is the container-format spec section 5.4 rule.
 */
class RestoreIsolatedMigrationTest {
    private fun driver(url: String): JdbcSqliteDriver =
        JdbcSqliteDriver(
            url,
            Properties().apply { setProperty("foreign_keys", "true") },
        )

    /** A connection with FK enforcement OFF, used only to inject a violation for the check test. */
    private fun driverWithoutForeignKeys(url: String): JdbcSqliteDriver = JdbcSqliteDriver(url)

    private fun <T> withTempDatabase(block: (Path) -> T): T {
        val path = Files.createTempFile("restore-isolated-", ".db")
        try {
            return block(path)
        } finally {
            Files.deleteIfExists(path)
        }
    }

    /** Runs a scalar `count(*)`-style query through a plain SQLite connection. */
    private fun countRowsOn(
        driver: app.cash.sqldelight.db.SqlDriver,
        sql: String,
    ): Long {
        var count = 0L
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    if (cursor.next().value) count = cursor.getLong(0) ?: 0L
                    app.cash.sqldelight.db.QueryResult.Unit
                },
                0,
                null,
            ).value
        return count
    }

    /**
     * Builds the v1 base surface (the frozen `VERSION_ONE_STATEMENTS` raw SQL, which already carries
     * one balanced formal transaction under `ledger-a`), then runs the real migration chain up to
     * [targetVersion] and stamps it. The rows are v1-shaped (no `canonical_kind` column at v1),
     * which the chain then extends.
     */
    private fun seedAtVersion(
        url: String,
        targetVersion: Long,
    ) {
        java.sql.DriverManager.getConnection(url).use { connection ->
            connection.createStatement().use { statement ->
                VERSION_ONE_STATEMENTS.forEach(statement::execute)
            }
        }
        if (targetVersion > 1) {
            driver(url).use { migrationDriver ->
                LedgerDatabase.Schema.migrate(migrationDriver, 1, targetVersion)
                migrationDriver.execute(null, "PRAGMA user_version = $targetVersion", 0)
            }
        }
    }

    @Test
    fun theExposedCurrentSchemaVersionMatchesTheGeneratedSchema() {
        // P2-6: pin the value the composition roots inject into the preflight against the generated
        // schema, so a schema bump cannot leave a stale preflight upper bound.
        assertEquals(LedgerDatabase.Schema.version, currentSupportedSchemaVersion())
        assertEquals(LedgerDatabase.Schema.version, currentSupportedSchemaVersion())
    }

    @Test
    fun theIdentitySweepObservesLedgerIdsAcrossEveryOwnerTable() {
        // P1-1: the sweep must span the WHOLE owner set, not just ledger_transaction. The v1 fixture
        // seeds `ledger-a` in the formal tables; a catalog table carrying a foreign id must be
        // observed too. Ablating the multi-table sweep (reading only ledger_transaction) would return
        // just `["ledger-a"]` and this test would go red.
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driver(url).use { isolated ->
                assertEquals(listOf("ledger-a"), readObservedLedgerIdsOn(isolated))
                // The migrated schema already carries catalog_version; a row with a foreign id is
                // exactly the "foreign id in a secondary owner" shape the sweep must observe.
                isolated.execute(null, "INSERT INTO catalog_version(ledger_id, version) VALUES ('other-ledger', 0)", 0)
                assertEquals(setOf("ledger-a", "other-ledger"), readObservedLedgerIdsOn(isolated).toSet())
            }
        }
    }

    @Test
    fun theIdentitySweepReturnsEmptyWhenNoOwnerCarriesAnIdentity() {
        // P1-1: an empty observed set is what the preflight must reject; the helper reports it as an
        // empty list rather than inventing a value.
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            driver(url).use { isolated ->
                isolated.execute(null, "CREATE TABLE unrelated (id INTEGER)", 0)
                isolated.execute(null, "INSERT INTO unrelated VALUES (1)", 0)
                assertTrue(readObservedLedgerIdsOn(isolated).isEmpty())
            }
        }
    }

    @Test
    fun theIdentitySweepPropagatesAProbeFailureInsteadOfSkippingTheTable() {
        // N2 (fail-closed): a table that HAS ledger_id but whose probe throws must not be silently
        // dropped from the sweep. A delegating driver throws only for the per-table DISTINCT query,
        // so the failure is deterministic. Ablating the fail-closed change (re-wrapping the SELECT
        // DISTINCT in runCatching) would make `readObservedLedgerIdsOn` return normally and the
        // assertFailsWith would go red.
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driverWithoutForeignKeys(url).use { real ->
                val failing = FailOnLedgerIdSelectDriver(real)
                assertFailsWith<IllegalStateException> { readObservedLedgerIdsOn(failing) }
            }
        }
    }

    @Test
    fun readsTheAuthoritativeUserVersionFromThePayload() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            driver(url).use { it.execute(null, "PRAGMA user_version = 7", 0) }
            driver(url).use { isolated ->
                assertEquals(7L, readAuthoritativeUserVersionOn(isolated))
            }
        }
    }

    @Test
    fun aSupportedOlderVersionMigratesAndStampsTheCurrentVersion() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, 1)
            driver(url).use { isolated ->
                val result = migrateIsolatedSnapshotStrictlyOn(isolated, 1, setOf(1L))
                val migrated = assertIs<StrictMigrationResult.Migrated>(result)
                assertEquals(1L, migrated.fromVersion)
                assertEquals(LedgerDatabase.Schema.version, migrated.targetVersion)
                assertEquals(LedgerDatabase.Schema.version, readAuthoritativeUserVersionOn(isolated))
            }
        }
    }

    @Test
    fun aV32SnapshotMigratesToTheCurrentSchemaThroughTheBudgetEdge() {
        // F3 (D-185): after the v32 -> v33 bump a v32 backup has needsMigration == true. The strict
        // helper must be able to migrate 32 -> 33 through the real `32.sqm` edge when 32 is in the
        // caller's supported set; otherwise the whitelist extension would be a silent no-op.
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, 32)
            driver(url).use { isolated ->
                val result = migrateIsolatedSnapshotStrictlyOn(isolated, 32, setOf(1L, 31L, 32L))
                val migrated = assertIs<StrictMigrationResult.Migrated>(result)
                assertEquals(32L, migrated.fromVersion)
                assertEquals(LedgerDatabase.Schema.version, migrated.targetVersion)
                assertEquals(LedgerDatabase.Schema.version, readAuthoritativeUserVersionOn(isolated))
                // The 32.sqm edge really added the budget tables (not a stamp-only success).
                assertEquals(1L, countRowsOn(isolated, "SELECT count(*) FROM sqlite_master WHERE name = 'budget_config'"))
            }
        }
    }

    @Test
    fun anUnsupportedSourceVersionIsRefusedAndThePayloadIsUntouched() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, 5)
            driver(url).use { isolated ->
                val result = migrateIsolatedSnapshotStrictlyOn(isolated, 5, setOf(1L, 2L))
                assertEquals(StrictMigrationFailure.UNSUPPORTED_SOURCE_VERSION, assertIs<StrictMigrationResult.Failed>(result).reason)
                // The version stamp is unchanged: nothing ran.
                assertEquals(5L, readAuthoritativeUserVersionOn(isolated))
            }
        }
    }

    @Test
    fun aZeroVersionIsNeverMigratedByThisStrictHelper() {
        // `user_version == 0` is refused by the caller (class 2), and even if it reached here it is
        // not in the supported set: the lenient stamp branch must be unreachable.
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            driver(url).use { isolated ->
                val result = migrateIsolatedSnapshotStrictlyOn(isolated, 0, setOf(1L, 2L))
                assertEquals(StrictMigrationFailure.UNSUPPORTED_SOURCE_VERSION, assertIs<StrictMigrationResult.Failed>(result).reason)
            }
        }
    }

    @Test
    fun aVersionAtOrAboveTheCurrentSchemaIsRefusedAsNotOlder() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            driver(url).use { isolated ->
                val current = LedgerDatabase.Schema.version
                val result = migrateIsolatedSnapshotStrictlyOn(isolated, current, setOf(current))
                assertEquals(StrictMigrationFailure.NOT_AN_OLDER_VERSION, assertIs<StrictMigrationResult.Failed>(result).reason)
            }
        }
    }

    @Test
    fun aFailedMigrationRollsBackAndLeavesTheVersionUnchanged() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            // A supported older version whose payload lacks the v1 surface: `Schema.migrate` fails
            // inside the transaction, so the stamp must not survive.
            driver(url).use { isolated ->
                val result = migrateIsolatedSnapshotStrictlyOn(isolated, 1, setOf(1L))
                assertEquals(StrictMigrationFailure.MIGRATE_FAILED, assertIs<StrictMigrationResult.Failed>(result).reason)
                assertEquals(0L, readAuthoritativeUserVersionOn(isolated))
            }
        }
    }

    @Test
    fun theForeignKeyCheckReportsZeroViolationsForABalancedLedger() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driver(url).use { isolated ->
                assertTrue(foreignKeyCheckOn(isolated).ok)
            }
        }
    }

    @Test
    fun theForeignKeyCheckReportsAViolationForAnOrphanPosting() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            // FK enforcement is off on this connection, so the orphan is accepted here and the
            // explicit `PRAGMA foreign_key_check` is what detects it.
            driverWithoutForeignKeys(url).use { isolated ->
                isolated.execute(
                    null,
                    "INSERT INTO posting(posting_id, posting_set_id, ledger_id, posting_index, account_id, amount_minor, currency_code, currency_precision) " +
                        "VALUES ('p-orphan','set-missing','ledger-a',0,'cash',1,'CNY',2)",
                    0,
                )
                assertEquals(1, foreignKeyCheckOn(isolated).violationCount)
            }
        }
    }

    @Test
    fun theDomainCheckPassesForAFullBalancedLedger() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driver(url).use { isolated ->
                val result = validateDomainOn(isolated)
                assertEquals(8, result.formalTableCount)
                assertEquals(1, result.ledgerIdentityCount)
                assertEquals(0, result.postingImbalanceCount)
                assertTrue(result.ok)
            }
        }
    }

    @Test
    fun theDomainCheckFlagsAnUnbalancedPostingSet() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driver(url).use { isolated ->
                isolated.execute(null, "UPDATE posting SET amount_minor = amount_minor + 1 WHERE posting_id = 'posting-bank-existing'", 0)
                val result = validateDomainOn(isolated)
                assertEquals(1, result.postingImbalanceCount)
                assertTrue(!result.ok)
            }
        }
    }

    @Test
    fun theDomainCheckFlagsASecondLedgerIdentity() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driver(url).use { isolated ->
                isolated.execute(
                    null,
                    "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind) VALUES ('tx-2','other-ledger','EXPENSE')",
                    0,
                )
                assertEquals(2, validateDomainOn(isolated).ledgerIdentityCount)
            }
        }
    }

    @Test
    fun theDomainCheckFailsWhenTheFormalSurfaceIsMissing() {
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            driver(url).use { isolated ->
                isolated.execute(null, "CREATE TABLE unrelated (id INTEGER)", 0)
                val result = validateDomainOn(isolated)
                assertEquals(0, result.formalTableCount)
                assertTrue(!result.ok)
            }
        }
    }

    @Test
    fun theOwnerCountsReadTheThreeUserCheckableSurfaces() {
        // 06.D (D-182; spec section 5.5 field 6): the preview's replace confirmation is checkable
        // only with the row counts of catalog_account / catalog_category / ledger_transaction. The
        // v1 fixture already carries one balanced transaction under ledger-a; explicit catalog rows
        // pin the other two counts, and a probe over a surface that is missing throws (fail-closed,
        // never a silently zeroed count).
        withTempDatabase { path ->
            val url = "jdbc:sqlite:${path.absolutePathString()}"
            seedAtVersion(url, LedgerDatabase.Schema.version)
            driver(url).use { isolated ->
                isolated.execute(null, "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, currency_precision, owned_by_user, real_account, hidden, active) VALUES ('ledger-a', 'acc-1', 'cash', 'ASSET', 'CNY', 2, 1, 1, 0, 1)", 0)
                isolated.execute(null, "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) VALUES ('ledger-a', 'cat-1', 'EXPENSE', NULL, NULL, 1)", 0)
                val counts = readOwnerCountsOn(isolated)
                assertEquals(1L, counts.accountsCount)
                assertEquals(1L, counts.categoriesCount)
                assertEquals(1L, counts.transactionsCount)
            }
        }
    }
}

/**
 * N2 test driver: forwards every call to [delegate] (by class delegation) EXCEPT a
 * `SELECT DISTINCT ledger_id FROM ...` query, which throws. Used to prove the identity sweep does not
 * swallow a per-table probe failure.
 */
private class FailOnLedgerIdSelectDriver(
    private val delegate: app.cash.sqldelight.db.SqlDriver,
) : app.cash.sqldelight.db.SqlDriver by delegate {
    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (app.cash.sqldelight.db.SqlCursor) -> app.cash.sqldelight.db.QueryResult<R>,
        parameters: Int,
        binders: (app.cash.sqldelight.db.SqlPreparedStatement.() -> Unit)?,
    ): app.cash.sqldelight.db.QueryResult<R> {
        if (sql.contains("SELECT DISTINCT ledger_id FROM")) {
            throw IllegalStateException("injected per-table identity probe failure")
        }
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }
}
