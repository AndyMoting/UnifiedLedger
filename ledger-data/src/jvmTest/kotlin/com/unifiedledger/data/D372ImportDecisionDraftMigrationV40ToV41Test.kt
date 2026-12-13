package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftField
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportMappingWriteResult
import com.unifiedledger.application.ImportSessionSelectionRecord
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.importDecisionDraftStrayFields
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-372 batch 5 evidence for the v40 -> v41 decision-draft edge and its port.
 *
 * The edge is one additive table (`import_candidate_decision_draft`, `40.sqm`): the candidate-keyed
 * half of "a reopen restores the pending decision". The draft owns no authorization, no receipt and
 * no formal accounting fact, so the tests pin exactly that: an existing v40 file keeps every import
 * source and receipt row unchanged, the fresh and migrated schemas agree object for object, a v40
 * file gains an EMPTY table (zero backfill), and only the six decision shapes -- partial ones
 * included -- can be stored.
 *
 * The reopen leg is the real acceptance: six shapes are written in one ledger plus one in a second,
 * the driver is closed, and the file is reopened to read them back by `(ledger_id, candidate_id)`
 * only. The restore leg copies the closed file (the copy the restore path adopts), stamps nothing,
 * reads the authoritative `user_version` and the draft back, and confirms the identity sweep still
 * observes exactly one ledger.
 *
 * D-372 batch 7 adds the v41 -> v42 edge in this same class: `41.sqm` gives the two selection guards
 * their INSERT face, so the invariants `40.sqm` held for a direct UPDATE also hold for a writer that
 * creates the session row, and the intake writer's default can no longer slip past them. The tests
 * pin the four-trigger inventory, the fresh = migrated trigger definitions, the additive shape of
 * the edge (no table, no column, no rewritten or minted row) and both INSERT refusals beside the
 * legal values -- the deselect of a confirmed duplicate included, because it keeps the row out of
 * the batch. No new class is introduced, so the ledger-data shard manifest does not move.
 */
class D372ImportDecisionDraftMigrationV40ToV41Test : MigrationTestSupport() {
    @Test
    fun freshSchemaIsTheCurrentVersion() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)

            assertEquals(43L, LedgerDatabase.Schema.version)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='import_candidate_decision_draft'",
                ),
                "the fresh schema carries the v41 draft owner",
            )
            assertEquals(
                listOf(
                    "ledger_id",
                    "candidate_id",
                    "decision_shape",
                    "draft_revision",
                    "category_id",
                    "funding_account_id",
                    "from_account_id",
                    "to_account_id",
                    "credit_liability_account_id",
                    "asset_account_id",
                    "original_transaction_id",
                    "asset_leg_minor",
                    "credit_leg_minor",
                    "explicit_confirmed_at",
                    "updated_at",
                ),
                tableColumnNames(driver, "import_candidate_decision_draft"),
                "only editable columns: stable ids, integer minor amounts and the business instant",
            )
            // `pragma_foreign_key_list` yields one row per FK COLUMN, not per FK: both foreign keys
            // here are composite (2 columns each), so `count(DISTINCT id)` is the FK count and a
            // raw `count(*)` would read 4.
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(DISTINCT id) FROM pragma_foreign_key_list('import_candidate_decision_draft')"),
                "the draft hangs off the candidate and the linked original transaction only",
            )
            // D-372 batch 5 also separates the explicit selection from the intake default on the
            // pre-existing session item; the new nullable column is the table's tail column.
            assertEquals(
                "selected_override",
                tableColumnNames(driver, "import_session_item").last(),
                "the additive override column rides the session item's tail",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM sqlite_master WHERE type='trigger' " +
                        "AND name='import_session_item_selected_override_duplicate_guard'",
                ),
                "the confirmed-duplicate guard exists in the fresh schema",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aV40FileGainsTheEmptyTableAndKeepsItsImportRows() {
        val path = tempDatabase()
        try {
            // A v40 file is a file the whole chain produced, so the edge is measured from the v1
            // baseline DDL every earlier edge builds on (the chain test below uses the same prelude).
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 40)
                seedImportWorld(driver)
                assertEquals(
                    0L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='import_candidate_decision_draft'",
                    ),
                    "a genuine v40 file must not carry the v41 table",
                )
                assertTrue(
                    "selected_override" !in tableColumnNames(driver, "import_session_item"),
                    "a genuine v40 file must not carry the v41 override column",
                )
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 40, 41)

                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='import_candidate_decision_draft'"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_draft"), "the edge is additive: zero backfill")
                // The pre-existing session row keeps its intake default and gains NULL = the user
                // never touched it; the edge does not manufacture a decision.
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_session_item WHERE ledger_id='ledger-v41' AND input_ref='pick-v41' " +
                            "AND record_ordinal=0 AND selected=1 AND selected_override IS NULL",
                    ),
                    "a v40 session row keeps selected and gains an unknown override",
                )
                // The same existing source, candidate, status history and receipt survive unchanged.
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_source_record WHERE ledger_id='ledger-v41' AND source_id='source-v41' " +
                            "AND owner_request_id='request-v41-intake' AND content_hash='hash-v41' AND completeness='valid_incomplete'",
                    ),
                    "the source fact is untouched by the additive edge",
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_receipt WHERE ledger_id='ledger-v41' AND request_id='request-v41-confirm' " +
                            "AND candidate_id='candidate-v41' AND outcome='accepted'",
                    ),
                    "the receipt fact is untouched by the additive edge",
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate WHERE ledger_id='ledger-v41' AND candidate_id='candidate-v41'"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_status_history WHERE ledger_id='ledger-v41' AND candidate_id='candidate-v41'"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theMigratedChainMatchesTheFreshSchemaObjectForObject() {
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
                // The target is derived from the schema, never hard-coded (CONTRIBUTING rule 2).
                LedgerDatabase.Schema.migrate(driver, 1, LedgerDatabase.Schema.version)
            }

            val fresh = schemaMetadata(urlOf(freshPath))
            val migrated = schemaMetadata(urlOf(migratedPath))
            // `40.sqm` appends the override column with ALTER TABLE, and `42.sqm` appends the five
            // readable columns the same way, so those two tables' stored CREATE texts cannot equal
            // the fresh inline DDL byte for byte (CONTRIBUTING rule 3). Compare every other object
            // exactly, then both altered tables through columnInfo.
            assertEquals(
                fresh.objects.filterNot { it.startsWith("table|import_session_item|") || it.startsWith("table|import_source_record|") },
                migrated.objects.filterNot { it.startsWith("table|import_session_item|") || it.startsWith("table|import_source_record|") },
                "fresh and migrated agree on every object, foreign key and index through the whole chain",
            )
            assertEquals(fresh.foreignKeys, migrated.foreignKeys)
            assertEquals(fresh.indexes, migrated.indexes)
            assertEquals(
                columnInfo(urlOf(freshPath), "import_session_item"),
                columnInfo(urlOf(migratedPath), "import_session_item"),
                "the ADD COLUMN edge lands the same columnInfo contract as the fresh schema",
            )
            assertEquals(
                "selected_override|INTEGER|0|0",
                columnInfo(urlOf(migratedPath), "import_session_item").last(),
                "the override is a nullable INTEGER at the table tail (existing rows stay unknown)",
            )
            assertEquals(
                columnInfo(urlOf(freshPath), "import_source_record"),
                columnInfo(urlOf(migratedPath), "import_source_record"),
                "the v43 readable columns land the same columnInfo contract as the fresh schema",
            )
            assertEquals(
                listOf(
                    "counterparty_text|TEXT|0|0",
                    "item_text|TEXT|0|0",
                    "payment_method_text|TEXT|0|0",
                    "remark_text|TEXT|0|0",
                    "account_link_key|TEXT|0|0",
                ),
                columnInfo(urlOf(migratedPath), "import_source_record").takeLast(5),
                "all five readable columns are nullable TEXT at the table tail",
            )
            assertTrue(
                migrated.objects.any { it.startsWith("table|import_candidate_decision_draft|") },
                "the new owner appears in the migrated inventory",
            )
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun theSixShapesReopenAcrossLedgers() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSixShapeWorld(driver)
                val store = draftStore(driver)

                // A PARTIAL mixed draft is legal: the user has picked the category but not yet the
                // accounts or the legs, and the row must still round-trip.
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-mixed",
                        input = ImportDecisionDraftInput(ImportDecisionDraftShape.MIXED_PAYMENT, categoryId = CategoryId("category-a")),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-ordinary",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.ORDINARY_FLOW,
                                categoryId = CategoryId("category-a"),
                                fundingAccountId = AccountId("account-a"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-transfer",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.TRANSFER_FLOW,
                                fromAccountId = AccountId("account-a"),
                                toAccountId = AccountId("account-b"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-credit",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.CREDIT_EXPENSE,
                                categoryId = CategoryId("category-a"),
                                creditLiabilityAccountId = AccountId("liability-a"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-credit-refund",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.CREDIT_EXPENSE_REFUND,
                                categoryId = CategoryId("category-a"),
                                creditLiabilityAccountId = AccountId("liability-a"),
                                originalTransactionId = TransactionId("tx-a-refund"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-repayment",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.CREDIT_REPAYMENT,
                                assetAccountId = AccountId("account-a"),
                                creditLiabilityAccountId = AccountId("liability-a"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                // The second ledger's draft proves isolation: same semantic values, different owner.
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(
                        ledger = "ledger-b",
                        candidate = "candidate-b-ordinary",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.ORDINARY_FLOW,
                                categoryId = CategoryId("category-b"),
                                fundingAccountId = AccountId("account-b"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
            }

            // Reopen: the drafts must come back from the file, not from memory.
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                val store = draftStore(driver)

                val mixed = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-mixed")).draft
                assertEquals(ImportDecisionDraftShape.MIXED_PAYMENT, mixed.input.shape)
                assertEquals(CategoryId("category-a"), mixed.input.categoryId)
                assertNull(mixed.input.assetAccountId, "an unfinished edit reopens unfinished")
                assertNull(mixed.input.assetLegMinor)

                val ordinary = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-ordinary")).draft
                assertEquals(AccountId("account-a"), ordinary.input.fundingAccountId)
                val transfer = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-transfer")).draft
                assertEquals(AccountId("account-b"), transfer.input.toAccountId)
                val credit = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-credit")).draft
                assertEquals(AccountId("liability-a"), credit.input.creditLiabilityAccountId)
                val creditRefund = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-credit-refund")).draft
                assertEquals(TransactionId("tx-a-refund"), creditRefund.input.originalTransactionId)
                val repayment = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-repayment")).draft
                assertEquals(AccountId("account-a"), repayment.input.assetAccountId)

                // Isolation: ledger-b's candidate is not readable from ledger-a (and vice versa).
                assertIs<ImportDecisionDraftReadResult.Absent>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-b-ordinary"))
                assertIs<ImportDecisionDraftReadResult.Absent>(store.loadDraft(ledger = "ledger-b", candidate = "candidate-a-ordinary"))
                val fromOtherLedger = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-b", candidate = "candidate-b-ordinary")).draft
                assertEquals(CategoryId("category-b"), fromOtherLedger.input.categoryId)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aWriteOutsideTheDraftContractWritesNothing() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSixShapeWorld(driver)
                val store = draftStore(driver)

                // A shape that does not own a filled column is refused before the database is touched.
                val mixedWithFunding =
                    ImportDecisionDraftInput(
                        ImportDecisionDraftShape.MIXED_PAYMENT,
                        categoryId = CategoryId("category-a"),
                        fundingAccountId = AccountId("account-a"),
                    )
                assertEquals(listOf(ImportDecisionDraftField.FUNDING_ACCOUNT), importDecisionDraftStrayFields(mixedWithFunding))
                assertEquals(
                    ImportDecisionDraftWriteResult.StrayField,
                    store.saveDraft(ledger = "ledger-a", candidate = "candidate-a-mixed", input = mixedWithFunding, expectedRevision = null, updatedAt = UPDATED_AT),
                )
                assertIs<ImportDecisionDraftReadResult.Absent>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-mixed"))

                assertEquals(
                    ImportDecisionDraftWriteResult.AmountInvalid,
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-mixed",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.MIXED_PAYMENT,
                                categoryId = CategoryId("category-a"),
                                assetAccountId = AccountId("account-a"),
                                creditLiabilityAccountId = AccountId("liability-a"),
                                assetLegMinor = -1L,
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )

                // An unknown candidate -- or a candidate from another ledger -- never gets a draft.
                assertEquals(
                    ImportDecisionDraftWriteResult.CandidateNotFound,
                    store.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-b-ordinary",
                        input = ImportDecisionDraftInput(ImportDecisionDraftShape.ORDINARY_FLOW, categoryId = CategoryId("category-a")),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_draft"))

                // Revision CAS: a create refuses to replace, a stale update writes nothing, and the
                // mixed draft's partial state can still be completed by the revision it just read.
                val completeMixed =
                    ImportDecisionDraftInput(
                        ImportDecisionDraftShape.MIXED_PAYMENT,
                        categoryId = CategoryId("category-a"),
                        assetAccountId = AccountId("account-a"),
                        creditLiabilityAccountId = AccountId("liability-a"),
                        assetLegMinor = 300L,
                        creditLegMinor = 700L,
                        explicitConfirmedAt = "2026-12-03T09:05:00+08:00",
                    )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    store.saveDraft(ledger = "ledger-a", candidate = "candidate-a-mixed", input = ImportDecisionDraftInput(ImportDecisionDraftShape.MIXED_PAYMENT, categoryId = CategoryId("category-a")), expectedRevision = null, updatedAt = UPDATED_AT),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.RevisionConflict,
                    store.saveDraft(ledger = "ledger-a", candidate = "candidate-a-mixed", input = completeMixed, expectedRevision = null, updatedAt = UPDATED_AT),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(2L),
                    store.saveDraft(ledger = "ledger-a", candidate = "candidate-a-mixed", input = completeMixed, expectedRevision = 1L, updatedAt = UPDATED_AT),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.RevisionConflict,
                    store.saveDraft(ledger = "ledger-a", candidate = "candidate-a-mixed", input = completeMixed, expectedRevision = 1L, updatedAt = UPDATED_AT),
                )
                val stored = assertIs<ImportDecisionDraftReadResult.Found>(store.loadDraft(ledger = "ledger-a", candidate = "candidate-a-mixed")).draft
                assertEquals(2L, stored.revision)
                assertEquals(300L, stored.input.assetLegMinor)
                assertEquals("2026-12-03T09:05:00+08:00", stored.input.explicitConfirmedAt)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theShapeCheckRefusesAColumnOutsideTheDeclaredShape() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSixShapeWorld(driver)

                // A partial draft is legal (only the category is filled) ...
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_decision_draft(ledger_id, candidate_id, decision_shape, draft_revision, category_id, updated_at) " +
                        "VALUES ('ledger-a','candidate-a-ordinary','ordinary_flow',1,'category-a','$UPDATED_AT')",
                    0,
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_draft"))

                // ... but a column the declared shape does not read is not, and neither is an unknown shape.
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "INSERT INTO import_candidate_decision_draft(ledger_id, candidate_id, decision_shape, draft_revision, asset_account_id, updated_at) " +
                            "VALUES ('ledger-a','candidate-a-transfer','ordinary_flow',1,'account-a','$UPDATED_AT')",
                        0,
                    )
                }
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "INSERT INTO import_candidate_decision_draft(ledger_id, candidate_id, decision_shape, draft_revision, updated_at) " +
                            "VALUES ('ledger-a','candidate-a-credit','not_a_shape',1,'$UPDATED_AT')",
                        0,
                    )
                }
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "INSERT INTO import_candidate_decision_draft(ledger_id, candidate_id, decision_shape, draft_revision, asset_leg_minor, updated_at) " +
                            "VALUES ('ledger-a','candidate-a-repayment','mixed_payment',1,-1,'$UPDATED_AT')",
                        0,
                    )
                }
                // The three refusals left only the partial row behind (each names a REAL candidate, so the
                // shape CHECK -- not a missing foreign key -- is the reason it was refused).
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_draft"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun anExplicitSelectionIsRecordedAndAConfirmedDuplicateStaysBlocked() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSelectionWorld(driver)
                val selection = SqlDelightImportSessionSelectionStore(LedgerDatabase(driver))

                // Both rows start selected; the default exclusion of a suspected duplicate is a
                // read-projection decision this port deliberately does not write. The NULL override
                // is "never touched", not a decision.
                assertEquals(
                    ImportSessionSelectionRecord(defaultSelected = true, overrideSelected = null),
                    selection.selectionOf(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 0),
                )
                assertEquals(
                    ImportSessionSelectionRecord(defaultSelected = true, overrideSelected = null),
                    selection.selectionOf(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 1),
                )

                // The confirmed duplicate cannot be selected explicitly (D-372: 已确认重复始终阻断)
                // but its deselection -- the state that keeps it out of the batch -- is recorded.
                assertEquals(
                    ImportSessionSelectionWriteResult.ConfirmedDuplicateBlocked,
                    selection.setSelection(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 0, selected = true),
                )
                assertEquals(
                    ImportSessionSelectionWriteResult.Recorded(false),
                    selection.setSelection(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 0, selected = false),
                )
                // The intake default is untouched; only the explicit override moved.
                assertEquals(
                    ImportSessionSelectionRecord(defaultSelected = true, overrideSelected = false),
                    selection.selectionOf(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 0),
                )
                assertEquals(false, selection.selectionOf(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 0)?.effectiveSelected)
                assertEquals(
                    ImportSessionSelectionWriteResult.Recorded(false),
                    selection.setSelection(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 1, selected = false),
                )
                assertEquals(true, selection.selectionOf(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 1)?.defaultSelected)
                assertEquals(false, selection.selectionOf(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 1)?.overrideSelected)

                // Ownership: another ledger, another session and an out-of-range ordinal are all
                // "no such row" instead of an update to someone else's row.
                assertNull(selection.selectionOf(ledger = "ledger-b", inputRef = "pick-sel", recordOrdinal = 0))
                assertEquals(
                    ImportSessionSelectionWriteResult.RowNotFound,
                    selection.setSelection(ledger = "ledger-a", inputRef = "pick-other", recordOrdinal = 0, selected = false),
                )
                assertEquals(
                    ImportSessionSelectionWriteResult.RowNotFound,
                    selection.setSelection(ledger = "ledger-a", inputRef = "pick-sel", recordOrdinal = 9, selected = false),
                )
                assertEquals(
                    ImportSessionSelectionWriteResult.RowNotFound,
                    selection.setSelection(ledger = "ledger-b", inputRef = "pick-sel", recordOrdinal = 0, selected = false),
                )
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theOverrideColumnRefusesInvalidValuesAndAConfirmedDuplicateSelection() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSelectionWorld(driver)

                // The port checks first; the trigger is the last line of defence for a direct write.
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "UPDATE import_session_item SET selected_override = 1 WHERE ledger_id='ledger-a' AND input_ref='pick-sel' AND record_ordinal=0",
                        0,
                    )
                }
                assertFailsWith<SQLException> {
                    driver.execute(
                        null,
                        "UPDATE import_session_item SET selected_override = 2 WHERE ledger_id='ledger-a' AND input_ref='pick-sel' AND record_ordinal=1",
                        0,
                    )
                }
                // Deselecting the confirmed duplicate is always allowed (it keeps it out of the batch).
                driver.execute(
                    null,
                    "UPDATE import_session_item SET selected_override = 0 WHERE ledger_id='ledger-a' AND input_ref='pick-sel' AND record_ordinal=0",
                    0,
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_session_item WHERE ledger_id='ledger-a' AND input_ref='pick-sel' " +
                            "AND record_ordinal=0 AND selected=1 AND selected_override=0",
                    ),
                    "the explicit deselect lands without rewriting the intake default",
                )
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theFreshSchemaCarriesBothFacesOfTheSelectionGuard() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)

            // Two faces, one contract: the v41 UPDATE pair (`40.sqm`) and the v42 INSERT pair
            // (`41.sqm`). The name-sorted inventory is the whole guard surface on this table.
            assertEquals(
                listOf(
                    "import_session_item_selected_override_duplicate_guard",
                    "import_session_item_selected_override_duplicate_guard_insert",
                    "import_session_item_selected_override_valid",
                    "import_session_item_selected_override_valid_insert",
                ),
                selectionGuardTriggerNames(driver),
                "the fresh schema carries the UPDATE pair and the INSERT pair",
            )
            // Each INSERT guard names its own event and reuses the UPDATE guard's message, so a
            // caller can tell which face answered.
            val valueGuard = normalizeTriggerText(triggerSql(driver, "import_session_item_selected_override_valid_insert"))
            assertTrue(valueGuard.contains("BEFORE INSERT ON import_session_item"), "the value guard fires on INSERT")
            assertTrue(
                valueGuard.contains("new.selected_override IS NOT NULL AND new.selected_override NOT IN (0, 1)"),
                "the value guard owns the same 0/1 domain as its UPDATE sibling",
            )
            assertTrue(
                valueGuard.contains("'import session selection override must be 0 or 1'"),
                "the value guard carries the typed message of its UPDATE sibling",
            )
            val duplicateGuard = normalizeTriggerText(triggerSql(driver, "import_session_item_selected_override_duplicate_guard_insert"))
            assertTrue(duplicateGuard.contains("BEFORE INSERT ON import_session_item"), "the duplicate guard fires on INSERT")
            assertTrue(
                duplicateGuard.contains("new.selected_override = 1 AND new.source_id IS NOT NULL"),
                "the duplicate guard only reads an explicit select of a sourced row",
            )
            assertTrue(
                duplicateGuard.contains("'confirmed duplicate cannot be selected'"),
                "the duplicate guard carries the typed message of its UPDATE sibling",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aV41FileGainsTheInsertGuardsAndKeepsItsRows() {
        val path = tempDatabase()
        try {
            DriverManager.getConnection(urlOf(path)).use { connection ->
                connection.createStatement().use { statement -> VERSION_ONE_STATEMENTS.forEach(statement::execute) }
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 1, 41)
                seedSelectionWorld(driver)
                // A genuine v41 file carries the UPDATE pair only: the INSERT face is the edge's work.
                assertEquals(
                    listOf(
                        "import_session_item_selected_override_duplicate_guard",
                        "import_session_item_selected_override_valid",
                    ),
                    selectionGuardTriggerNames(driver),
                    "a genuine v41 file must not carry the v42 INSERT guards",
                )
            }
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.migrate(driver, 41, 42)

                assertEquals(
                    listOf(
                        "import_session_item_selected_override_duplicate_guard",
                        "import_session_item_selected_override_duplicate_guard_insert",
                        "import_session_item_selected_override_valid",
                        "import_session_item_selected_override_valid_insert",
                    ),
                    selectionGuardTriggerNames(driver),
                    "the edge adds exactly the INSERT pair and leaves the UPDATE pair in place",
                )
                // Pure additive: the pre-existing rows keep the intake default and the unknown
                // override, no row is minted and no column moves.
                assertEquals(
                    2L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_session_item WHERE ledger_id='ledger-a' AND input_ref='pick-sel' " +
                            "AND selected=1 AND selected_override IS NULL",
                    ),
                    "the edge rewrites neither the intake default nor the unknown override",
                )
                assertEquals(
                    12,
                    tableColumnNames(driver, "import_session_item").size,
                    "the edge adds no column to the session item",
                )
                assertEquals(
                    1L,
                    queryCount(driver, "SELECT count(*) FROM import_source_record WHERE ledger_id='ledger-a' AND source_id='source-dup'"),
                    "the source fact the guards read survives the edge",
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_duplicate_status_history WHERE ledger_id='ledger-a' " +
                            "AND candidate_id='duplicate-a' AND status='CONFIRMED_DUPLICATE' AND sequence=2",
                    ),
                    "the authoritative duplicate verdict the guards read survives the edge",
                )
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun theMigratedInsertGuardsEqualTheFreshDefinitions() {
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
                // The target is derived from the schema, never hard-coded (CONTRIBUTING rule 2).
                LedgerDatabase.Schema.migrate(driver, 1, LedgerDatabase.Schema.version)
            }

            assertEquals(
                selectionGuardTriggerTexts(urlOf(freshPath)),
                selectionGuardTriggerTexts(urlOf(migratedPath)),
                "41.sqm and Ledger.sq define the four guards identically, so fresh = migrated by construction",
            )
            assertEquals(
                4,
                selectionGuardTriggerTexts(urlOf(migratedPath)).size,
                "the comparison covers both faces of both guards",
            )
        } finally {
            Files.deleteIfExists(freshPath)
            Files.deleteIfExists(migratedPath)
        }
    }

    @Test
    fun theInsertFaceRefusesAnInvalidOverrideAndAConfirmedDuplicateSelection() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedInsertGuardWorld(driver)

                // An out-of-domain override never lands, and the typed message proves the value
                // guard -- not a foreign key or the disposition CHECK -- stopped the row.
                val invalid =
                    assertFailsWith<SQLException> {
                        insertSessionItem(driver, ordinal = 0, source = "source-ins-clean", intakeRequest = "request-ins-clean-intake", override = 2)
                    }
                assertTrue(
                    invalid.message.orEmpty().contains("import session selection override must be 0 or 1"),
                    "the INSERT value guard raises its own message",
                )
                // Selecting a source whose latest authoritative verdict is CONFIRMED_DUPLICATE is
                // refused on the INSERT face too.
                val duplicate =
                    assertFailsWith<SQLException> {
                        insertSessionItem(driver, ordinal = 1, source = "source-ins-dup", intakeRequest = "request-ins-dup-intake", override = 1)
                    }
                assertTrue(
                    duplicate.message.orEmpty().contains("confirmed duplicate cannot be selected"),
                    "the INSERT duplicate guard raises its own message",
                )
                assertEquals(
                    0L,
                    queryCount(driver, "SELECT count(*) FROM import_session_item"),
                    "both refusals leave the table empty",
                )

                // The legal shapes land: NULL is the intake default ("never touched"), 1 is an
                // explicit select of a clean source (its duplicate candidate is still DEFERRED),
                // and 0 is an explicit deselect -- always allowed on the confirmed duplicate,
                // because it is the state that keeps the row out of the batch.
                insertSessionItem(driver, ordinal = 0, source = "source-ins-clean", intakeRequest = "request-ins-clean-intake", override = null)
                insertSessionItem(driver, ordinal = 1, source = "source-ins-deferred", intakeRequest = "request-ins-deferred-intake", override = 1)
                insertSessionItem(driver, ordinal = 2, source = "source-ins-dup", intakeRequest = "request-ins-dup-intake", override = 0)
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_session_item WHERE record_ordinal=0 AND source_id='source-ins-clean' " +
                            "AND selected_override IS NULL",
                    ),
                    "the intake default shape (NULL) lands",
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_session_item WHERE record_ordinal=1 AND source_id='source-ins-deferred' " +
                            "AND selected_override=1",
                    ),
                    "an explicit select of a DEFERRED duplicate candidate lands",
                )
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM import_session_item WHERE record_ordinal=2 AND source_id='source-ins-dup' " +
                            "AND selected=1 AND selected_override=0",
                    ),
                    "the explicit deselect lands without rewriting the intake default",
                )
                assertEquals(3L, queryCount(driver, "SELECT count(*) FROM import_session_item"), "exactly the three legal rows")
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aMappingUpsertsPerSemanticFamilyAndLedger() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSixShapeWorld(driver)
                val mappings = SqlDelightImportMappingStore(LedgerDatabase(driver))

                assertNull(mappings.mappingOf(ledger = "ledger-a", dimension = ImportMappingDimension.FUNDING_ACCOUNT, semanticKey = "wechat-wallet"))

                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.storeMapping(
                        ledger = "ledger-a",
                        record = ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, "wechat-wallet", accountId = AccountId("account-a"), updatedAt = UPDATED_AT),
                    ),
                )
                assertEquals(
                    AccountId("account-a"),
                    mappings.mappingOf(ledger = "ledger-a", dimension = ImportMappingDimension.FUNDING_ACCOUNT, semanticKey = "wechat-wallet")?.accountId,
                )

                // Re-recording the same family REPLACES the target instead of duplicating the row.
                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.storeMapping(
                        ledger = "ledger-a",
                        record = ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, "wechat-wallet", accountId = AccountId("account-b"), updatedAt = UPDATED_AT),
                    ),
                )
                assertEquals(
                    AccountId("account-b"),
                    mappings.mappingOf(ledger = "ledger-a", dimension = ImportMappingDimension.FUNDING_ACCOUNT, semanticKey = "wechat-wallet")?.accountId,
                )
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_mapping WHERE ledger_id='ledger-a' AND semantic_key='wechat-wallet'"))

                // A category family maps to a category only, and another ledger sees nothing.
                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.storeMapping(
                        ledger = "ledger-a",
                        record = ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, "meal", categoryId = CategoryId("category-a"), updatedAt = UPDATED_AT),
                    ),
                )
                assertEquals(CategoryId("category-a"), mappings.mappingOf(ledger = "ledger-a", dimension = ImportMappingDimension.EXPENSE_CATEGORY, semanticKey = "meal")?.categoryId)
                assertEquals(
                    ImportMappingWriteResult.InvalidTarget,
                    mappings.storeMapping(
                        ledger = "ledger-a",
                        record = ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, "meal-bad", accountId = AccountId("account-a"), updatedAt = UPDATED_AT),
                    ),
                )
                assertEquals(
                    ImportMappingWriteResult.InvalidTarget,
                    mappings.storeMapping(
                        ledger = "ledger-a",
                        record = ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, "wallet-both", accountId = AccountId("account-a"), categoryId = CategoryId("category-a"), updatedAt = UPDATED_AT),
                    ),
                )
                assertNull(mappings.mappingOf(ledger = "ledger-b", dimension = ImportMappingDimension.FUNDING_ACCOUNT, semanticKey = "wechat-wallet"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aMappingBatchWritesBothFamiliesInOneCall() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                val mappings = SqlDelightImportMappingStore(LedgerDatabase(driver))
                val fundingKey = "funding_account|direction=out|funding=settled|verified"
                val categoryKey = "ordinary_expense_category|direction=out|funding=settled|verified"

                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.recordMappings(
                        LedgerId("ledger-a"),
                        listOf(
                            ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, fundingKey, accountId = AccountId("asset-a"), updatedAt = UPDATED_AT),
                            ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-a"), updatedAt = UPDATED_AT),
                        ),
                    ),
                )
                assertEquals(AccountId("asset-a"), mappings.mappingOf("ledger-a", ImportMappingDimension.FUNDING_ACCOUNT, fundingKey)?.accountId)
                assertEquals(CategoryId("category-a"), mappings.mappingOf("ledger-a", ImportMappingDimension.EXPENSE_CATEGORY, categoryKey)?.categoryId)
                assertEquals(2L, queryCount(driver, "SELECT count(*) FROM import_mapping WHERE ledger_id='ledger-a'"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aMappingBatchRejectsInvalidOrDuplicateEntriesAndLeavesBothOldRows() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                val mappings = SqlDelightImportMappingStore(LedgerDatabase(driver))
                val fundingKey = "funding_account|direction=out|funding=settled|verified"
                val categoryKey = "ordinary_expense_category|direction=out|funding=settled|verified"
                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.recordMapping(
                        LedgerId("ledger-a"),
                        ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, fundingKey, accountId = AccountId("asset-old"), updatedAt = UPDATED_AT),
                    ),
                )
                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.recordMapping(
                        LedgerId("ledger-a"),
                        ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-old"), updatedAt = UPDATED_AT),
                    ),
                )

                // One requested family is invalid: the whole batch must write neither.
                assertEquals(
                    ImportMappingWriteResult.InvalidTarget,
                    mappings.recordMappings(
                        LedgerId("ledger-a"),
                        listOf(
                            ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, fundingKey, accountId = AccountId("asset-new"), updatedAt = UPDATED_AT),
                            ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, accountId = AccountId("asset-bad"), updatedAt = UPDATED_AT),
                        ),
                    ),
                )
                assertEquals(AccountId("asset-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.FUNDING_ACCOUNT, fundingKey)?.accountId)
                assertEquals(CategoryId("category-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.EXPENSE_CATEGORY, categoryKey)?.categoryId)

                // A duplicate (dimension, semantic_key) identity is refused before any write.
                assertEquals(
                    ImportMappingWriteResult.InvalidTarget,
                    mappings.recordMappings(
                        LedgerId("ledger-a"),
                        listOf(
                            ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-new"), updatedAt = UPDATED_AT),
                            ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-newer"), updatedAt = UPDATED_AT),
                        ),
                    ),
                )
                assertEquals(CategoryId("category-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.EXPENSE_CATEGORY, categoryKey)?.categoryId)

                // An empty click is not a success either.
                assertEquals(ImportMappingWriteResult.InvalidTarget, mappings.recordMappings(LedgerId("ledger-a"), emptyList()))
                assertEquals(AccountId("asset-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.FUNDING_ACCOUNT, fundingKey)?.accountId)
                assertEquals(CategoryId("category-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.EXPENSE_CATEGORY, categoryKey)?.categoryId)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aMappingBatchRollsBackBothFamiliesWhenOneWriteThrows() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                val mappings = SqlDelightImportMappingStore(LedgerDatabase(driver))
                val fundingKey = "funding_account|direction=out|funding=settled|verified"
                val categoryKey = "ordinary_expense_category|direction=out|funding=settled|verified"
                mappings.recordMapping(
                    LedgerId("ledger-a"),
                    ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, fundingKey, accountId = AccountId("asset-old"), updatedAt = UPDATED_AT),
                )
                mappings.recordMapping(
                    LedgerId("ledger-a"),
                    ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-old"), updatedAt = UPDATED_AT),
                )

                driver.execute(
                    null,
                    "CREATE TRIGGER p15_mapping_failure BEFORE UPDATE ON import_mapping " +
                        "WHEN new.semantic_key = '$categoryKey' " +
                        "BEGIN SELECT RAISE(ABORT, 'p15 mapping failure'); END;",
                    0,
                )
                try {
                    assertFailsWith<SQLException> {
                        mappings.recordMappings(
                            LedgerId("ledger-a"),
                            listOf(
                                ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, fundingKey, accountId = AccountId("asset-new"), updatedAt = UPDATED_AT),
                                ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-new"), updatedAt = UPDATED_AT),
                            ),
                        )
                    }
                } finally {
                    driver.execute(null, "DROP TRIGGER p15_mapping_failure", 0)
                }

                // The first update succeeded before the second threw; the single transaction
                // rolled it back, so BOTH old mappings are unchanged.
                assertEquals(AccountId("asset-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.FUNDING_ACCOUNT, fundingKey)?.accountId)
                assertEquals(CategoryId("category-old"), mappings.mappingOf("ledger-a", ImportMappingDimension.EXPENSE_CATEGORY, categoryKey)?.categoryId)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aMappingBatchWritesASingleValidFamily() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                val mappings = SqlDelightImportMappingStore(LedgerDatabase(driver))
                val categoryKey = "ordinary_expense_category|direction=out|funding=settled|verified"
                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.recordMappings(
                        LedgerId("ledger-a"),
                        listOf(
                            ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-a"), updatedAt = UPDATED_AT),
                        ),
                    ),
                )
                assertEquals(CategoryId("category-a"), mappings.mappingOf("ledger-a", ImportMappingDimension.EXPENSE_CATEGORY, categoryKey)?.categoryId)
                assertNull(mappings.mappingOf("ledger-a", ImportMappingDimension.FUNDING_ACCOUNT, "funding_account|direction=out|funding=settled|verified"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun mappingAndDraftReloadWriteNoConfirmationFact() {
        val path = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSixShapeWorld(driver)
                val mappings = SqlDelightImportMappingStore(LedgerDatabase(driver))
                val drafts = draftStore(driver)
                // The UI key builder is app-ui's; this data test only needs a stable non-personal
                // key to prove the store's read/write shape has no confirmation side effect.
                val semanticKey = "ordinary_expense_category|direction=out|funding=settled|verified"

                assertEquals(
                    ImportMappingWriteResult.Recorded,
                    mappings.storeMapping(
                        ledger = "ledger-a",
                        record =
                            ImportMappingRecord(
                                ImportMappingDimension.EXPENSE_CATEGORY,
                                semanticKey,
                                categoryId = CategoryId("category-a"),
                                updatedAt = UPDATED_AT,
                            ),
                    ),
                )
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    drafts.saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-ordinary",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.ORDINARY_FLOW,
                                categoryId = CategoryId("category-a"),
                                fundingAccountId = AccountId("account-a"),
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                // A reload is read-only: no confirmation, receipt or status row is produced by a
                // mapping write or a draft read.
                assertIs<ImportDecisionDraftReadResult.Found>(drafts.loadDraft(ledger = "ledger-a", candidate = "candidate-a-ordinary"))
                assertTrue(
                    mappings.mappingOf(ledger = "ledger-a", dimension = ImportMappingDimension.EXPENSE_CATEGORY, semanticKey = semanticKey) != null,
                )
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_receipt"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_status_history"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun aRestoreCopyKeepsTheWrittenDraft() {
        val path = tempDatabase()
        val copy = tempDatabase()
        try {
            JdbcSqliteDriver(urlOf(path), migrationSqliteProperties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                seedSixShapeWorld(driver)
                assertEquals(
                    ImportDecisionDraftWriteResult.Saved(1L),
                    draftStore(driver).saveDraft(
                        ledger = "ledger-a",
                        candidate = "candidate-a-mixed",
                        input =
                            ImportDecisionDraftInput(
                                ImportDecisionDraftShape.MIXED_PAYMENT,
                                categoryId = CategoryId("category-a"),
                                assetAccountId = AccountId("account-a"),
                                creditLiabilityAccountId = AccountId("liability-a"),
                                assetLegMinor = 300L,
                                creditLegMinor = 700L,
                                explicitConfirmedAt = "2026-12-03T09:05:00+08:00",
                            ),
                        expectedRevision = null,
                        updatedAt = UPDATED_AT,
                    ),
                )
                // A restorable copy is stamped at the current version (the androidx open gate).
                driver.execute(null, "PRAGMA user_version = ${LedgerDatabase.Schema.version}", 0)
            }

            // The restore path adopts a copy of the closed main file; nothing else carries the draft.
            Files.copy(path, copy, StandardCopyOption.REPLACE_EXISTING)
            JdbcSqliteDriver(urlOf(copy), migrationSqliteProperties()).use { driver ->
                assertEquals(LedgerDatabase.Schema.version.toLong(), readAuthoritativeUserVersionOn(driver))
                val restored = assertIs<ImportDecisionDraftReadResult.Found>(draftStore(driver).loadDraft(ledger = "ledger-a", candidate = "candidate-a-mixed")).draft
                assertEquals(CategoryId("category-a"), restored.input.categoryId)
                assertEquals(300L, restored.input.assetLegMinor)
                assertEquals(700L, restored.input.creditLegMinor)
                assertEquals("2026-12-03T09:05:00+08:00", restored.input.explicitConfirmedAt)
                // The identity sweep the preflight runs still observes every seeded ledger.
                assertEquals(setOf("ledger-a", "ledger-b"), readObservedLedgerIdsOn(driver).toSet())
            }
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(copy)
        }
    }

    // ------------------------------------------------------------------ fixtures

    private fun draftStore(driver: JdbcSqliteDriver): SqlDelightImportDecisionDraftStore = SqlDelightImportDecisionDraftStore(LedgerDatabase(driver))

    private fun SqlDelightImportDecisionDraftStore.saveDraft(
        ledger: String,
        candidate: String,
        input: ImportDecisionDraftInput,
        expectedRevision: Long?,
        updatedAt: String,
    ): ImportDecisionDraftWriteResult = save(LedgerId(ledger), ImportCandidateId(candidate), input, expectedRevision, updatedAt)

    private fun SqlDelightImportDecisionDraftStore.loadDraft(
        ledger: String,
        candidate: String,
    ): ImportDecisionDraftReadResult = load(LedgerId(ledger), ImportCandidateId(candidate))

    private fun SqlDelightImportSessionSelectionStore.selectionOf(
        ledger: String,
        inputRef: String,
        recordOrdinal: Int,
    ): ImportSessionSelectionRecord? = readSelection(LedgerId(ledger), inputRef, recordOrdinal)

    private fun SqlDelightImportSessionSelectionStore.setSelection(
        ledger: String,
        inputRef: String,
        recordOrdinal: Int,
        selected: Boolean,
    ): ImportSessionSelectionWriteResult = recordSelection(LedgerId(ledger), inputRef, recordOrdinal, selected)

    private fun SqlDelightImportMappingStore.mappingOf(
        ledger: String,
        dimension: ImportMappingDimension,
        semanticKey: String,
    ): ImportMappingRecord? = readMapping(LedgerId(ledger), dimension, semanticKey)

    private fun SqlDelightImportMappingStore.storeMapping(
        ledger: String,
        record: ImportMappingRecord,
    ): ImportMappingWriteResult = recordMapping(LedgerId(ledger), record)

    /** One v40 import world: request, source, candidate, status history and its accepted receipt. */
    private fun seedImportWorld(driver: JdbcSqliteDriver) {
        driver.execute(null, "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('ledger-v41','request-v41-intake','intake')", 0)
        driver.execute(null, "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('ledger-v41','request-v41-confirm','confirm_candidate')", 0)
        driver.execute(
            null,
            "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, contract_version, completeness) " +
                "VALUES ('ledger-v41','source-v41','request-v41-intake','pick-v41',0,'ordinary_flow_source','hash-v41',1,'valid_incomplete')",
            0,
        )
        // A pre-v41 session row: the migration must keep its intake default and leave the new
        // override NULL, so "never touched" survives the edge.
        driver.execute(
            null,
            "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                "VALUES ('ledger-v41','pick-v41','wechat','live_intake',1,'$UPDATED_AT')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, intake_disposition, selected) " +
                "VALUES ('ledger-v41','pick-v41',0,'request-v41-intake','source-v41','intaken',1)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                "VALUES ('ledger-v41','candidate-v41','source-v41','ordinary_flow','0.90','ordinary_flow_source',1)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, request_id, operation_class) " +
                "VALUES ('ledger-v41','candidate-v41',1,'status-v41-intake','pending_confirmation','request-v41-intake','creation')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_receipt(ledger_id, request_id, outcome, candidate_id) " +
                "VALUES ('ledger-v41','request-v41-confirm','accepted','candidate-v41')",
            0,
        )
    }

    /**
     * Two ledgers with the candidates the six shapes (and the isolation legs) need. Ledger A owns one
     * candidate per shape plus a linked original transaction for the credit-refund shape; ledger B
     * owns one ordinary candidate.
     */
    private fun seedSixShapeWorld(driver: JdbcSqliteDriver) {
        listOf(
            "ledger-a" to "candidate-a-ordinary",
            "ledger-a" to "candidate-a-transfer",
            "ledger-a" to "candidate-a-credit",
            "ledger-a" to "candidate-a-credit-refund",
            "ledger-a" to "candidate-a-repayment",
            "ledger-a" to "candidate-a-mixed",
            "ledger-b" to "candidate-b-ordinary",
        ).forEachIndexed { index, (ledger, candidate) ->
            seedCandidate(driver, ledger, candidate, inputRef = if (ledger == "ledger-a") "pick-a" else "pick-b", ordinal = index)
        }
        driver.execute(
            null,
            "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) VALUES ('tx-a-refund','ledger-a','EXPENSE',NULL)",
            0,
        )
    }

    private fun seedCandidate(
        driver: JdbcSqliteDriver,
        ledger: String,
        candidate: String,
        inputRef: String,
        ordinal: Int,
    ) {
        // One source per request: import_source_record is UNIQUE on (ledger_id, owner_request_id).
        val intakeRequest = "request-$candidate-intake"
        driver.execute(
            null,
            "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledger','$intakeRequest','intake')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, contract_version, completeness) " +
                "VALUES ('$ledger','source-$candidate','$intakeRequest','$inputRef',$ordinal,'ordinary_flow_source','hash-$candidate',1,'valid_incomplete')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                "VALUES ('$ledger','$candidate','source-$candidate','ordinary_flow','0.90','ordinary_flow_source',1)",
            0,
        )
    }

    /**
     * One live session with two intaken physical rows: ordinal 0's source carries an authoritative
     * CONFIRMED_DUPLICATE, ordinal 1's does not. Both start selected, which is the intake writer's
     * initial value -- the default suspected-duplicate exclusion is the read projection's, not this
     * table's.
     */
    private fun seedSelectionWorld(driver: JdbcSqliteDriver) {
        listOf("request-dup-intake", "request-normal-intake", "request-existing-intake", "request-duplicate-intake").forEach { request ->
            driver.execute(null, "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('ledger-a','$request','intake')", 0)
        }
        listOf(
            listOf("source-dup", "request-dup-intake", "0", "hash-dup"),
            listOf("source-normal", "request-normal-intake", "1", "hash-normal"),
            listOf("source-existing", "request-existing-intake", "2", "hash-existing"),
        ).forEach { (source, request, ordinal, hash) ->
            driver.execute(
                null,
                "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, contract_version, completeness) " +
                    "VALUES ('ledger-a','$source','$request','pick-sel',$ordinal,'ordinary_flow_source','$hash',1,'valid_incomplete')",
                0,
            )
        }
        // The existing charge the duplicate points at (EXACT_BUSINESS_TUPLE needs one).
        driver.execute(
            null,
            "INSERT INTO import_duplicate_candidate(ledger_id, candidate_id, subject_source_id, possible_existing_source_id, kind, comparison_fingerprint, comparison_snapshot, provenance, confidence, rule_id, rule_version, generated_at, creation_request_id) " +
                "VALUES ('ledger-a','duplicate-a','source-dup','source-existing','EXACT_BUSINESS_TUPLE','fingerprint-a','{}','synthetic','exact','p407_exact_business_tuple_v1',1,'$UPDATED_AT','request-duplicate-intake')",
            0,
        )
        // The authoritative verdict is seeded through the append-only path the review store writes:
        // the creation row is DEFERRED (sequence 1), the review request claims the decision, and the
        // CONFIRMED verdict lands as the transition row (sequence 2) that the history, the receipt
        // and the candidate's current-status projection all read back.
        val duplicateDatabase = LedgerDatabase(driver)
        duplicateDatabase.ledgerQueries.insertDuplicateStatus("ledger-a", "duplicate-a", "history-a-deferred", "request-duplicate-intake")
        duplicateDatabase.ledgerQueries.claimDuplicateReviewRequest("ledger-a", "request-dup-review", "fingerprint-dup-review")
        duplicateDatabase.ledgerQueries.insertDuplicateReviewSnapshot(
            "ledger-a",
            "request-dup-review",
            "duplicate-a",
            "fingerprint-a",
            "CONFIRMED_DUPLICATE",
            "exact_business_tuple_review",
            UPDATED_AT,
            "reviewer-a",
            UPDATED_AT,
            "review-a-confirmed",
        )
        duplicateDatabase.ledgerQueries.updateDuplicateReviewRequest("ledger-a", "request-dup-review")
        duplicateDatabase.ledgerQueries.insertDuplicateReviewStatus(
            "ledger-a",
            "duplicate-a",
            2L,
            "history-a-confirmed",
            "CONFIRMED_DUPLICATE",
            "request-dup-review",
        )
        duplicateDatabase.ledgerQueries.insertDuplicateReviewReceipt(
            "ledger-a",
            "request-dup-review",
            "duplicate-a",
            "review-a-confirmed",
            "history-a-confirmed",
            "CONFIRMED_DUPLICATE",
        )
        driver.execute(
            null,
            "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                "VALUES ('ledger-a','pick-sel','wechat','live_intake',2,'$UPDATED_AT')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, intake_disposition, selected) " +
                "VALUES ('ledger-a','pick-sel',0,'request-dup-intake','source-dup','intaken',1)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, intake_disposition, selected) " +
                "VALUES ('ledger-a','pick-sel',1,'request-normal-intake','source-normal','intaken',1)",
            0,
        )
    }

    /**
     * One v42 insert-guard world: a session with four sources, one of them carrying an
     * authoritative CONFIRMED_DUPLICATE, one carrying a DEFERRED duplicate candidate (so a select
     * must still land) and two clean. No session item is seeded, so each test's own INSERT is the
     * only row that can appear and a refusal is observed on an empty table.
     */
    private fun seedInsertGuardWorld(driver: JdbcSqliteDriver) {
        listOf(
            "request-ins-dup-intake",
            "request-ins-clean-intake",
            "request-ins-existing-intake",
            "request-ins-deferred-intake",
            "request-ins-write",
        ).forEach { request ->
            driver.execute(null, "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('ledger-ins','$request','intake')", 0)
        }
        listOf(
            listOf("source-ins-dup", "request-ins-dup-intake", "0", "hash-ins-dup"),
            listOf("source-ins-clean", "request-ins-clean-intake", "1", "hash-ins-clean"),
            listOf("source-ins-existing", "request-ins-existing-intake", "2", "hash-ins-existing"),
            listOf("source-ins-deferred", "request-ins-deferred-intake", "3", "hash-ins-deferred"),
        ).forEach { (source, request, ordinal, hash) ->
            driver.execute(
                null,
                "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, contract_version, completeness) " +
                    "VALUES ('ledger-ins','$source','$request','pick-ins',$ordinal,'ordinary_flow_source','$hash',1,'valid_incomplete')",
                0,
            )
        }
        driver.execute(
            null,
            "INSERT INTO import_duplicate_candidate(ledger_id, candidate_id, subject_source_id, possible_existing_source_id, kind, comparison_fingerprint, comparison_snapshot, provenance, confidence, rule_id, rule_version, generated_at, creation_request_id) " +
                "VALUES ('ledger-ins','duplicate-ins','source-ins-dup','source-ins-existing','EXACT_BUSINESS_TUPLE','fingerprint-ins','{}','synthetic','exact','p407_exact_business_tuple_v1',1,'$UPDATED_AT','request-ins-write')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_duplicate_candidate(ledger_id, candidate_id, subject_source_id, possible_existing_source_id, kind, comparison_fingerprint, comparison_snapshot, provenance, confidence, rule_id, rule_version, generated_at, creation_request_id) " +
                "VALUES ('ledger-ins','duplicate-ins-deferred','source-ins-deferred',NULL,'CLOSED_OR_FAILED_NO_FUNDS','fingerprint-ins-deferred','{}','synthetic','exact','p407_exact_business_tuple_v1',1,'$UPDATED_AT','request-ins-write')",
            0,
        )
        val database = LedgerDatabase(driver)
        // Both candidates open with the creation row; only the first is then confirmed through the
        // append-only review chain, so the second's latest verdict stays DEFERRED.
        database.ledgerQueries.insertDuplicateStatus("ledger-ins", "duplicate-ins", "history-ins-deferred", "request-ins-write")
        database.ledgerQueries.insertDuplicateStatus("ledger-ins", "duplicate-ins-deferred", "history-ins-deferred-2", "request-ins-write")
        database.ledgerQueries.claimDuplicateReviewRequest("ledger-ins", "request-ins-review", "fingerprint-ins")
        database.ledgerQueries.insertDuplicateReviewSnapshot(
            "ledger-ins",
            "request-ins-review",
            "duplicate-ins",
            "fingerprint-ins",
            "CONFIRMED_DUPLICATE",
            "exact_business_tuple_review",
            UPDATED_AT,
            "reviewer-ins",
            UPDATED_AT,
            "review-ins-confirmed",
        )
        database.ledgerQueries.updateDuplicateReviewRequest("ledger-ins", "request-ins-review")
        database.ledgerQueries.insertDuplicateReviewStatus("ledger-ins", "duplicate-ins", 2L, "history-ins-confirmed", "CONFIRMED_DUPLICATE", "request-ins-review")
        database.ledgerQueries.insertDuplicateReviewReceipt(
            "ledger-ins",
            "request-ins-review",
            "duplicate-ins",
            "review-ins-confirmed",
            "history-ins-confirmed",
            "CONFIRMED_DUPLICATE",
        )
        driver.execute(
            null,
            "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                "VALUES ('ledger-ins','pick-ins','wechat','live_intake',4,'$UPDATED_AT')",
            0,
        )
    }

    private fun insertSessionItem(
        driver: JdbcSqliteDriver,
        ordinal: Int,
        source: String,
        intakeRequest: String,
        override: Int?,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, intake_disposition, selected, selected_override) " +
                "VALUES ('ledger-ins','pick-ins',$ordinal,'$intakeRequest','$source','intaken',1,${override?.toString() ?: "NULL"})",
            0,
        )
    }

    /** Every guard trigger on `import_session_item`, name only, in name order. */
    private fun selectionGuardTriggerNames(driver: JdbcSqliteDriver): List<String> =
        driver
            .executeQuery(
                null,
                "SELECT name FROM sqlite_master WHERE type='trigger' " +
                    "AND tbl_name='import_session_item' AND name LIKE 'import_session_item_selected_override%' ORDER BY name",
                { cursor ->
                    val names = buildList { while (cursor.next().value) add(requireNotNull(cursor.getString(0))) }
                    QueryResult.Value(names)
                },
                0,
            ).value

    /** The same four guards as `name|normalized DDL`, read straight from the file. */
    private fun selectionGuardTriggerTexts(url: String): List<String> =
        DriverManager.getConnection(url).use { connection ->
            connection.createStatement().use { statement ->
                statement
                    .executeQuery(
                        "SELECT name, sql FROM sqlite_master WHERE type='trigger' " +
                            "AND tbl_name='import_session_item' AND name LIKE 'import_session_item_selected_override%' ORDER BY name",
                    ).use { rows ->
                        buildList {
                            while (rows.next()) add(rows.getString("name") + "|" + normalizeTriggerText(rows.getString("sql")))
                        }
                    }
            }
        }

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

    private fun tempDatabase(): Path = Files.createTempFile("ledger-data-v40-v41-draft-", ".db")

    private fun urlOf(path: Path): String = "jdbc:sqlite:${path.absolutePathString()}"

    private companion object {
        const val UPDATED_AT: String = "2026-12-03T09:00:00+08:00"
    }
}
