package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateIntakeIds
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportIntakeSnapshot
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * D-376 batch 1 evidence for the v42 -> v43 readable-fields edge.
 *
 * The edge is purely additive: five nullable columns on `import_source_record` and two empty
 * mapping tables (`42.sqm`). The readable texts are OUTSIDE the source facts and the content
 * fingerprint, so the tests pin exactly that: a genuine v42 file keeps every row and gains five
 * NULL columns, the fresh and migrated schemas agree object for object, the append-only guards
 * still refuse UPDATE/DELETE, and a spine-store round trip reads the carrier back through the
 * review adapter without changing the content hash.
 */
class D376ImportReadableFieldsMigrationV42ToV43Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsTheCurrentVersionWithTheReadableShape() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)

            assertEquals(43L, LedgerDatabase.Schema.version)
            assertEquals(
                listOf(
                    "counterparty_text",
                    "item_text",
                    "payment_method_text",
                    "remark_text",
                    "account_link_key",
                ),
                tableColumnNames(driver, "import_source_record").takeLast(5),
                "the fresh schema carries the five nullable readable columns at the table tail",
            )
            assertEquals(
                5,
                tableColumnNames(driver, "import_source_record").count { it in READABLE_COLUMNS },
                "every readable column exists exactly once",
            )
            assertEquals(
                listOf("ledger_id", "format_id", "account_link_key", "account_id", "updated_at"),
                tableColumnNames(driver, "import_payment_account_mapping"),
                "the account mapping table has the frozen column order",
            )
            assertEquals(
                listOf("ledger_id", "format_id", "merchant_key", "category_id", "updated_at"),
                tableColumnNames(driver, "import_merchant_category_memory"),
                "the merchant-category memory table has the frozen column order",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_payment_account_mapping"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_merchant_category_memory"))
            assertEquals(2L, appendOnlyTriggerCount(driver), "both append-only guards remain active")
        } finally {
            driver.close()
        }
    }

    @Test
    fun aV42FileGainsNullReadableColumnsAndKeepsItsRows() {
        val path = tempDatabase()
        try {
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 42)
                driver.execute(
                    null,
                    "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('ledger-v43','request-v43','intake')",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO import_source_record(" +
                        "ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, " +
                        "content_hash, contract_version, completeness) " +
                        "VALUES ('ledger-v43','source-v43','request-v43','pick-v43',0,'ordinary_flow_source'," +
                        "'hash-v43',1,'valid_incomplete')",
                    0,
                )
                assertEquals(0, tableColumnNames(driver, "import_source_record").count { it in READABLE_COLUMNS })
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 42, 43)

                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_source_record WHERE ledger_id='ledger-v43' AND source_id='source-v43' " +
                            "AND owner_request_id='request-v43' AND content_hash='hash-v43' AND completeness='valid_incomplete'",
                    ),
                    "the pre-existing source row survives the additive edge",
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_source_record WHERE ledger_id='ledger-v43' " +
                            "AND counterparty_text IS NULL AND item_text IS NULL AND payment_method_text IS NULL " +
                            "AND remark_text IS NULL AND account_link_key IS NULL",
                    ),
                    "every v42 row gains five NULLs, never a fabricated text",
                )
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_payment_account_mapping"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_merchant_category_memory"))
                assertEquals(2L, appendOnlyTriggerCount(driver))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theMigratedChainMatchesTheFreshSchema() {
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
            // `42.sqm` appends the five columns with ALTER TABLE, so the stored CREATE text of
            // `import_source_record` cannot equal the fresh inline DDL byte for byte
            // (CONTRIBUTING rule 3). Everything else is compared exactly, then the altered table
            // through its columnInfo contract.
            assertEquals(
                fresh.objects.filterNot { it.startsWith("table|import_source_record|") },
                migrated.objects.filterNot { it.startsWith("table|import_source_record|") },
                "fresh and migrated agree on every object through the whole chain",
            )
            assertEquals(fresh.foreignKeys, migrated.foreignKeys)
            assertEquals(fresh.indexes, migrated.indexes)
            assertEquals(
                columnInfo(urlOf(freshPath), "import_source_record"),
                columnInfo(urlOf(migratedPath), "import_source_record"),
                "the ADD COLUMN edge lands the same columnInfo contract as the fresh schema",
            )
            assertEquals(
                READABLE_COLUMNS.map { "$it|TEXT|0|0" },
                columnInfo(urlOf(migratedPath), "import_source_record").takeLast(5),
                "all five readable columns are nullable TEXT at the table tail",
            )
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun theSpineStoreRoundTripsTheCarrierAndTheFingerprintIgnoresIt() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val store = SqlDelightImportSpineStore(database, driver)
            val fingerprint = ImportContentFingerprint()
            val ledgerId = LedgerId("ledger-d376")
            val readable =
                ImportReadableFields(
                    counterpartyText = "合成交易对方",
                    itemText = "合成商品",
                    paymentMethodText = "合成支付方式",
                    remarkText = "合成备注",
                    accountLinkKey = "synthetic-link-key",
                )
            val facts =
                ImportSourceFacts(
                    amountMinor = 12_345L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    occurredAt = "2026-12-14T09:00:00+08:00",
                    directionToken = "out",
                    statusToken = "settled",
                    fundingState = ImportFundingState.SETTLED,
                    fundingRuleId = "legacy-settled-v1",
                    fundingRuleVersion = 1,
                )
            val identity = ImportRequestIdentity(ledgerId, ImportRequestId("request-d376-1"))
            val snapshot =
                ImportIntakeSnapshot(
                    identity = identity,
                    inputRef = "pick-d376",
                    recordOrdinal = 0,
                    recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    facts = facts,
                    completeness = ImportCompleteness.VALID_COMPLETE,
                    contentHash = "computed-at-intake",
                    candidateGeneratedAt = "2026-12-14T09:00:01+08:00",
                    readableFields = readable,
                )

            val accepted = assertIs<ImportIntakeResult.Accepted>(store.commitIntake(identity, snapshot) { required -> ids("one", required) })
            val stored =
                database.ledgerQueries
                    .selectImportSourceByIdentity(ledgerId.value, "pick-d376", 0L)
                    .executeAsOne()
            assertEquals(readable.counterpartyText, stored.counterparty_text)
            assertEquals(readable.itemText, stored.item_text)
            assertEquals(readable.paymentMethodText, stored.payment_method_text)
            assertEquals(readable.remarkText, stored.remark_text)
            assertEquals(readable.accountLinkKey, stored.account_link_key)

            val detail =
                assertIs<com.unifiedledger.application.ImportCandidateDetailResult.Found>(
                    com.unifiedledger.application
                        .QueryImportCandidateDetail(SqlDelightImportReviewReadAdapter(database))
                        .query(ledgerId, accepted.receipt.candidateId),
                )
            assertEquals(readable, detail.detail.row.readableFields, "the review adapter reads the carrier back")
            val factsOnlyDigest = fingerprint.digest(snapshot.recordKind, snapshot.facts, snapshot.paymentProfile)
            assertEquals(
                factsOnlyDigest,
                detail.detail.row.contentHash,
                "the persisted content hash is the facts-only digest",
            )
            // Changing ONLY the readable carrier cannot move the content hash: the digest has no
            // readable member, so dedup and NoChange replay stay unchanged.
            val otherReadable = snapshot.copy(readableFields = readable.copy(itemText = "不同的商品"))
            assertEquals(
                factsOnlyDigest,
                fingerprint.digest(otherReadable.recordKind, otherReadable.facts, otherReadable.paymentProfile),
                "a snapshot with different readable fields yields the same content hash",
            )

            // A legacy-shaped row (no carrier) reads back as null, never as an empty carrier.
            val legacyIdentity = ImportRequestIdentity(ledgerId, ImportRequestId("request-d376-2"))
            val legacyFacts = facts.copy(amountMinor = 999L, occurredAt = "2026-12-13T09:00:00+08:00")
            val legacySnapshot =
                ImportIntakeSnapshot(
                    identity = legacyIdentity,
                    inputRef = "pick-d376",
                    recordOrdinal = 1,
                    recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    facts = legacyFacts,
                    completeness = ImportCompleteness.VALID_COMPLETE,
                    contentHash = "computed-at-intake",
                    candidateGeneratedAt = "2026-12-14T09:00:01+08:00",
                    readableFields = null,
                )
            val legacyAccepted =
                assertIs<ImportIntakeResult.Accepted>(store.commitIntake(legacyIdentity, legacySnapshot) { required -> ids("two", required) })
            val legacyDetail =
                assertIs<com.unifiedledger.application.ImportCandidateDetailResult.Found>(
                    com.unifiedledger.application
                        .QueryImportCandidateDetail(SqlDelightImportReviewReadAdapter(database))
                        .query(ledgerId, legacyAccepted.receipt.candidateId),
                )
            assertNull(legacyDetail.detail.row.readableFields, "a row with five NULL columns reads as null")
        } finally {
            driver.close()
        }
    }

    @Test
    fun theReadableColumnsStayAppendOnly() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val identity = ImportRequestIdentity(LedgerId("ledger-d376"), ImportRequestId("request-d376-guard"))
            val snapshot =
                ImportIntakeSnapshot(
                    identity = identity,
                    inputRef = "pick-d376-guard",
                    recordOrdinal = 0,
                    recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    facts =
                        ImportSourceFacts(
                            amountMinor = 1L,
                            currencyCode = "CNY",
                            currencyPrecision = 2,
                            occurredAt = "2026-12-14T09:00:00+08:00",
                            directionToken = "out",
                            statusToken = "settled",
                            fundingState = ImportFundingState.SETTLED,
                            fundingRuleId = "legacy-settled-v1",
                            fundingRuleVersion = 1,
                        ),
                    completeness = ImportCompleteness.VALID_COMPLETE,
                    contentHash = "computed-at-intake",
                    candidateGeneratedAt = "2026-12-14T09:00:01+08:00",
                    readableFields = ImportReadableFields(itemText = "合成商品"),
                )
            assertIs<ImportIntakeResult.Accepted>(SqlDelightImportSpineStore(database, driver).commitIntake(identity, snapshot) { required -> ids("guard", required) })

            assertFailsWith<SQLException> {
                driver.execute(null, "UPDATE import_source_record SET item_text = 'rewritten'", 0)
            }
            assertFailsWith<SQLException> {
                driver.execute(null, "DELETE FROM import_source_record", 0)
            }
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_source_record"))
            assertEquals("合成商品", queryCountText(driver, "SELECT item_text FROM import_source_record"))
        } finally {
            driver.close()
        }
    }

    private fun ids(
        prefix: String,
        requiredDuplicateIds: Int,
    ): ImportIntakeIds =
        ImportIntakeIds(
            sourceId = ImportSourceId("source-$prefix"),
            evidenceId = ImportEvidenceId("evidence-$prefix"),
            candidateId = ImportCandidateId("candidate-$prefix"),
            statusHistoryId = ImportStatusHistoryId("status-$prefix"),
            duplicateIds =
                List(requiredDuplicateIds) { index ->
                    ImportDuplicateIntakeIds(
                        candidateId = ImportDuplicateCandidateId("duplicate-$prefix-$index"),
                        statusHistoryId = ImportStatusHistoryId("duplicate-status-$prefix-$index"),
                    )
                },
        )

    private fun appendOnlyTriggerCount(driver: JdbcSqliteDriver): Long =
        queryCount(
            driver,
            "SELECT count(*) FROM sqlite_master WHERE type='trigger' AND name IN " +
                "('import_source_record_guard_update', 'import_source_record_guard_delete')",
        )

    /**
     * The CONTRIBUTING rule-3 contract: name/type/notnull/pk by declaration order. An ALTER-added
     * column appends its definition onto the same physical row, so a raw `sqlite_master` text
     * comparison is not the contract for this edge.
     */
    private fun columnInfo(
        url: String,
        table: String,
    ): List<String> =
        DriverManager.getConnection(url).use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA table_info('$table')").use { rows ->
                    buildList {
                        while (rows.next()) {
                            add(
                                listOf(
                                    rows.getString("name"),
                                    rows.getString("type"),
                                    rows.getInt("notnull"),
                                    rows.getInt("pk"),
                                ).joinToString("|"),
                            )
                        }
                    }
                }
            }
        }

    private fun queryCountText(
        driver: JdbcSqliteDriver,
        sql: String,
    ): String? =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    check(cursor.next().value)
                    QueryResult.Value(cursor.getString(0))
                },
                0,
            ).value

    private fun tempDatabase(): Path = Files.createTempFile("ledger-data-v42-v43-readable-", ".db")

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"

    private companion object {
        val READABLE_COLUMNS =
            listOf("counterparty_text", "item_text", "payment_method_text", "remark_text", "account_link_key")
    }
}
