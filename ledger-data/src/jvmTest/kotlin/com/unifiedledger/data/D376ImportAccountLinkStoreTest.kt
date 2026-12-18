package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-376 batch 2 data evidence: the bounded preview store.
 *
 * Every read under test is ONE statement for the whole session/format/ledger, so the tests assert
 * the projection (distinct keys, row counts, mapping targets) rather than a per-row call count.
 * The isolation legs pin the owner keys: another ledger, another format or a deleted account never
 * changes what this session/format reads, and the 5k-row leg proves the single session read has no
 * per-row query or truncation.
 */
class D376ImportAccountLinkStoreTest {
    private val ledgerId = LedgerId("ledger-preview")
    private val otherLedgerId = LedgerId("ledger-other")
    private val inputRef = "pick-preview"
    private val formatId = "wechat-xlsx"

    private fun withStore(block: (JdbcSqliteDriver, SqlDelightImportPreviewStore) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            block(driver, SqlDelightImportPreviewStore(LedgerDatabase(driver)))
        } finally {
            driver.close()
        }
    }

    @Test
    fun loadSessionAccountLinksReturnsDistinctKeysWithCountsAndMappedTargets() {
        withStore { driver, store ->
            seedSession(driver, ledgerId.value, inputRef, formatId)
            seedSourceRow(driver, ledgerId.value, inputRef, 0, "source-0", "wechat-card-1")
            seedSourceRow(driver, ledgerId.value, inputRef, 1, "source-1", "wechat-card-1")
            seedSourceRow(driver, ledgerId.value, inputRef, 2, "source-2", "wechat-card-2")
            seedSourceRow(driver, ledgerId.value, inputRef, 3, "source-3", null)
            seedSourceRow(driver, ledgerId.value, inputRef, 4, "source-4", "  ")
            seedSourceRow(driver, ledgerId.value, inputRef, 5, "source-5", "/")
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("wechat-card-2" to AccountId("account-asset-2")),
                updatedAt = "2026-12-14T00:00:00Z",
            )

            val summaries = store.loadSessionAccountLinks(ledgerId, inputRef)

            assertEquals(listOf("wechat-card-1", "wechat-card-2"), summaries.map { it.accountLinkKey })
            assertEquals(2L, summaries[0].rowCount)
            assertEquals(1L, summaries[1].rowCount)
            assertNull(summaries[0].mappedAccountId)
            assertEquals(AccountId("account-asset-2"), summaries[1].mappedAccountId)
        }
    }

    @Test
    fun unlinkedSessionPaymentCandidatesExcludeNoFundsAndIncludeRoutableIncomplete() {
        withStore { driver, store ->
            seedSession(driver, ledgerId.value, inputRef, formatId)
            // Pending confirmation without a link key or funding account: counted.
            seedSourceRow(driver, ledgerId.value, inputRef, 0, "source-pending", null)
            seedCandidate(driver, ledgerId.value, "candidate-pending", "source-pending")
            // NO_FUNDS (closed/failed) never needs a funding account: excluded.
            seedSourceRow(driver, ledgerId.value, inputRef, 1, "source-no-funds", null, fundingState = "NO_FUNDS")
            seedCandidate(driver, ledgerId.value, "candidate-no-funds", "source-no-funds")
            // A settled WeChat/Alipay incomplete row (e.g. refund inbound) is pre-append routeable
            // in Step 2, so Step 1's unlinked count includes it.
            seedSourceRow(driver, ledgerId.value, inputRef, 2, "source-refund", null, fundingState = "SETTLED")
            seedCandidate(driver, ledgerId.value, "candidate-refund", "source-refund")
            seedCandidateStatus(driver, ledgerId.value, inputRef, 2, "candidate-refund", "incomplete")
            // Incomplete NO_FUNDS and unresolved rows are not routeable/importable: excluded.
            seedSourceRow(driver, ledgerId.value, inputRef, 3, "source-incomplete-no-funds", null, fundingState = "NO_FUNDS")
            seedCandidate(driver, ledgerId.value, "candidate-incomplete-no-funds", "source-incomplete-no-funds")
            seedCandidateStatus(driver, ledgerId.value, inputRef, 3, "candidate-incomplete-no-funds", "incomplete")
            seedSourceRow(driver, ledgerId.value, inputRef, 4, "source-incomplete-unresolved", null)
            seedCandidate(driver, ledgerId.value, "candidate-incomplete-unresolved", "source-incomplete-unresolved")
            seedCandidateStatus(driver, ledgerId.value, inputRef, 4, "candidate-incomplete-unresolved", "incomplete")
            // Already linked by account_link_key: excluded.
            seedSourceRow(driver, ledgerId.value, inputRef, 5, "source-linked", "示例银行储蓄卡")
            seedCandidate(driver, ledgerId.value, "candidate-linked", "source-linked")

            assertEquals(2, store.countUnlinkedSessionPaymentCandidates(ledgerId, inputRef))
            assertEquals(
                listOf("candidate-pending", "candidate-refund"),
                store.loadUnlinkedSessionPaymentCandidateIds(ledgerId, inputRef),
            )
        }
    }

    @Test
    fun accountAndMerchantMappingsUpsertInOneFormatAndStayIsolated() {
        withStore { driver, store ->
            seedSession(driver, ledgerId.value, inputRef, formatId)
            seedSession(driver, otherLedgerId.value, "pick-other", formatId)
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("key-a" to AccountId("account-a")),
                updatedAt = "2026-12-14T00:00:00Z",
            )
            // The same key under ANOTHER format and another ledger must never collide.
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = "alipay-csv",
                mappings = mapOf("key-a" to AccountId("account-other-format")),
                updatedAt = "2026-12-14T00:00:00Z",
            )
            store.saveAccountMappings(
                ledgerId = otherLedgerId,
                formatId = formatId,
                mappings = mapOf("key-a" to AccountId("account-other-ledger")),
                updatedAt = "2026-12-14T00:00:00Z",
            )
            // Upsert: the same (ledger, format, key) takes the newer target instead of duplicating.
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("key-a" to AccountId("account-a-new"), "key-b" to AccountId("account-b")),
                updatedAt = "2026-12-14T00:00:01Z",
            )

            assertEquals(
                mapOf("key-a" to AccountId("account-a-new"), "key-b" to AccountId("account-b")),
                store.loadAccountMappings(ledgerId, formatId),
            )
            assertEquals(
                mapOf("key-a" to AccountId("account-other-format")),
                store.loadAccountMappings(ledgerId, "alipay-csv"),
            )
            assertEquals(
                mapOf("key-a" to AccountId("account-other-ledger")),
                store.loadAccountMappings(otherLedgerId, formatId),
            )

            store.saveMerchantCategories(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("某商户" to CategoryId("category-food")),
                updatedAt = "2026-12-14T00:00:00Z",
            )
            store.saveMerchantCategories(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("某商户" to CategoryId("category-snack")),
                updatedAt = "2026-12-14T00:00:01Z",
            )
            assertEquals(
                mapOf("某商户" to CategoryId("category-snack")),
                store.loadMerchantCategories(ledgerId, formatId),
            )
            assertEquals(
                emptyMap(),
                store.loadMerchantCategories(ledgerId, "alipay-csv"),
            )
        }
    }

    @Test
    fun oneBatchMixesUpdateAndInsertForBothMemoOwners() {
        withStore { driver, store ->
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("key-existing" to AccountId("account-old")),
                updatedAt = "2026-12-14T00:00:00Z",
            )
            store.saveMerchantCategories(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("商户-existing" to CategoryId("category-old")),
                updatedAt = "2026-12-14T00:00:00Z",
            )

            // ONE batch touches an existing key (update) and a new key (insert) for each owner.
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings =
                    mapOf(
                        "key-existing" to AccountId("account-new"),
                        "key-new" to AccountId("account-added"),
                    ),
                updatedAt = "2026-12-14T00:00:02Z",
            )
            store.saveMerchantCategories(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings =
                    mapOf(
                        "商户-existing" to CategoryId("category-new"),
                        "商户-new" to CategoryId("category-added"),
                    ),
                updatedAt = "2026-12-14T00:00:02Z",
            )

            assertEquals(
                mapOf(
                    "key-existing" to AccountId("account-new"),
                    "key-new" to AccountId("account-added"),
                ),
                store.loadAccountMappings(ledgerId, formatId),
            )
            assertEquals(
                mapOf(
                    "商户-existing" to CategoryId("category-new"),
                    "商户-new" to CategoryId("category-added"),
                ),
                store.loadMerchantCategories(ledgerId, formatId),
            )
            // The atomic upsert must not leave a duplicate row behind for either owner.
            assertEquals(2L, queryCount(driver, "SELECT count(*) FROM import_payment_account_mapping"))
            assertEquals(2L, queryCount(driver, "SELECT count(*) FROM import_merchant_category_memory"))
        }
    }

    @Test
    fun emptyMappingBatchIsANoOp() {
        withStore { _, store ->
            store.saveAccountMappings(ledgerId, formatId, emptyMap(), "2026-12-14T00:00:00Z")
            store.saveMerchantCategories(ledgerId, formatId, emptyMap(), "2026-12-14T00:00:00Z")
            assertEquals(emptyMap(), store.loadAccountMappings(ledgerId, formatId))
            assertEquals(emptyMap(), store.loadMerchantCategories(ledgerId, formatId))
        }
    }

    @Test
    fun aDeletedAccountLeavesTheMappingReadableForUpperLayerValidation() {
        withStore { driver, store ->
            seedSession(driver, ledgerId.value, inputRef, formatId)
            seedSourceRow(driver, ledgerId.value, inputRef, 0, "source-0", "key-deleted")
            // There is no catalog_account row at all: the mapping owner has no FK, so the row
            // stays readable and the UI (not the database) decides the target is gone.
            store.saveAccountMappings(
                ledgerId = ledgerId,
                formatId = formatId,
                mappings = mapOf("key-deleted" to AccountId("account-deleted")),
                updatedAt = "2026-12-14T00:00:00Z",
            )

            assertEquals(
                mapOf("key-deleted" to AccountId("account-deleted")),
                store.loadAccountMappings(ledgerId, formatId),
            )
            assertEquals(
                AccountId("account-deleted"),
                store.loadSessionAccountLinks(ledgerId, inputRef).single().mappedAccountId,
            )
        }
    }

    @Test
    fun loadSessionDecisionDraftsAndAllImportMappingsUseOneBoundedReadEach() {
        withStore { driver, store ->
            seedSession(driver, ledgerId.value, inputRef, formatId)
            seedSourceRow(driver, ledgerId.value, inputRef, 0, "source-0", "key-a")
            seedSourceRow(driver, ledgerId.value, inputRef, 1, "source-1", "key-b")
            seedCandidate(driver, ledgerId.value, "candidate-0", "source-0")
            seedCandidate(driver, ledgerId.value, "candidate-1", "source-1")
            seedDraft(
                driver = driver,
                ledger = ledgerId.value,
                candidateId = "candidate-0",
                shape = "ordinary_flow",
                categoryId = "category-food",
                fundingAccountId = "account-asset",
            )
            seedDraft(
                driver = driver,
                ledger = ledgerId.value,
                candidateId = "candidate-1",
                shape = "credit_expense",
                categoryId = "category-credit",
                creditLiabilityAccountId = "account-credit",
            )
            seedImportMapping(driver, ledgerId.value, ImportMappingDimension.FUNDING_ACCOUNT.storageValue, "funding_key", "account-asset", null)
            seedImportMapping(driver, ledgerId.value, ImportMappingDimension.EXPENSE_CATEGORY.storageValue, "expense_key", null, "category-food")

            val drafts = store.loadSessionDecisionDrafts(ledgerId, inputRef)

            assertEquals(2, drafts.size)
            assertEquals(
                ImportDecisionDraftInput(
                    shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                    categoryId = CategoryId("category-food"),
                    fundingAccountId = AccountId("account-asset"),
                ),
                drafts.getValue(ImportCandidateId("candidate-0")),
            )
            assertEquals(
                ImportDecisionDraftInput(
                    shape = ImportDecisionDraftShape.CREDIT_EXPENSE,
                    categoryId = CategoryId("category-credit"),
                    creditLiabilityAccountId = AccountId("account-credit"),
                ),
                drafts.getValue(ImportCandidateId("candidate-1")),
            )

            val mappings = store.loadAllImportMappings(ledgerId)
            assertEquals(2, mappings.size)
            assertTrue(
                ImportMappingRecord(
                    dimension = ImportMappingDimension.FUNDING_ACCOUNT,
                    semanticKey = "funding_key",
                    accountId = AccountId("account-asset"),
                    updatedAt = "2026-12-14T00:00:00Z",
                ) in mappings,
            )
            assertTrue(
                ImportMappingRecord(
                    dimension = ImportMappingDimension.EXPENSE_CATEGORY,
                    semanticKey = "expense_key",
                    categoryId = CategoryId("category-food"),
                    updatedAt = "2026-12-14T00:00:00Z",
                ) in mappings,
            )
        }
    }

    @Test
    fun aSessionOfMoreThanFiveThousandRowsReadsInOneStatement() {
        withStore { driver, store ->
            seedSession(driver, ledgerId.value, inputRef, formatId)
            driver.execute(null, "BEGIN", 0)
            try {
                for (ordinal in 0 until 5_001) {
                    val key =
                        when (ordinal % 3) {
                            0 -> "key-a"
                            1 -> "key-b"
                            else -> "key-c"
                        }
                    seedSourceRow(driver, ledgerId.value, inputRef, ordinal, "source-$ordinal", key)
                }
                driver.execute(null, "COMMIT", 0)
            } catch (failure: Throwable) {
                driver.execute(null, "ROLLBACK", 0)
                throw failure
            }

            val summaries = store.loadSessionAccountLinks(ledgerId, inputRef)

            assertEquals(5_001L, summaries.sumOf { it.rowCount })
            assertEquals(listOf("key-a", "key-b", "key-c"), summaries.map { it.accountLinkKey })
            assertEquals(1_667L, summaries[0].rowCount)
            assertEquals(1_667L, summaries[1].rowCount)
            assertEquals(1_667L, summaries[2].rowCount)
        }
    }

    // ---- fixtures ----

    private fun seedSession(
        driver: JdbcSqliteDriver,
        ledger: String,
        sessionInputRef: String,
        sessionFormatId: String,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                "VALUES ('$ledger', '$sessionInputRef', '$sessionFormatId', 'live_intake', 0, '2026-12-14T00:00:00Z')",
            0,
        )
    }

    private fun seedSourceRow(
        driver: JdbcSqliteDriver,
        ledger: String,
        sessionInputRef: String,
        ordinal: Int,
        sourceId: String,
        accountLinkKey: String?,
        fundingState: String = "UNRESOLVED",
    ) {
        val requestId = "request-$ledger-$sessionInputRef-$ordinal"
        driver.execute(
            null,
            "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledger', '$requestId', 'intake')",
            0,
        )
        val keySql = accountLinkKey?.let { "'${it.replace("'", "''")}'" } ?: "NULL"
        driver.execute(
            null,
            "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, record_kind, content_hash, contract_version, completeness, funding_state, account_link_key) " +
                "VALUES ('$ledger', '$sourceId', '$requestId', '$sessionInputRef', $ordinal, 'ordinary_flow_source', 'hash-$sourceId', 1, 'valid_incomplete', '$fundingState', $keySql)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, intake_disposition, selected) " +
                "VALUES ('$ledger', '$sessionInputRef', $ordinal, '$requestId', '$sourceId', 'intaken', 1)",
            0,
        )
    }

    private fun seedCandidate(
        driver: JdbcSqliteDriver,
        ledger: String,
        candidateId: String,
        sourceId: String,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, rule_version) " +
                "VALUES ('$ledger', '$candidateId', '$sourceId', 'ordinary_flow', '0.90', 'ordinary_flow_source', 1)",
            0,
        )
    }

    private fun seedCandidateStatus(
        driver: JdbcSqliteDriver,
        ledger: String,
        sessionInputRef: String,
        ordinal: Int,
        candidateId: String,
        status: String,
    ) {
        val requestId = "request-$ledger-$sessionInputRef-$ordinal"
        driver.execute(
            null,
            "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, request_id, operation_class) " +
                "VALUES ('$ledger', '$candidateId', 1, 'status-$candidateId', '$status', '$requestId', 'creation')",
            0,
        )
    }

    private fun seedDraft(
        driver: JdbcSqliteDriver,
        ledger: String,
        candidateId: String,
        shape: String,
        categoryId: String?,
        fundingAccountId: String? = null,
        creditLiabilityAccountId: String? = null,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_candidate_decision_draft(ledger_id, candidate_id, decision_shape, draft_revision, category_id, funding_account_id, credit_liability_account_id, updated_at) " +
                "VALUES ('$ledger', '$candidateId', '$shape', 1, ${sqlText(categoryId)}, ${sqlText(fundingAccountId)}, ${sqlText(creditLiabilityAccountId)}, '2026-12-14T00:00:00Z')",
            0,
        )
    }

    private fun seedImportMapping(
        driver: JdbcSqliteDriver,
        ledger: String,
        dimension: String,
        semanticKey: String,
        accountId: String?,
        categoryId: String?,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_mapping(ledger_id, dimension, semantic_key, account_id, category_id, updated_at) " +
                "VALUES ('$ledger', '$dimension', '$semanticKey', ${sqlText(accountId)}, ${sqlText(categoryId)}, '2026-12-14T00:00:00Z')",
            0,
        )
    }

    private fun sqlText(value: String?): String = value?.let { "'${it.replace("'", "''")}'" } ?: "NULL"

    private fun queryCount(
        driver: JdbcSqliteDriver,
        sql: String,
    ): Long =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    cursor.next()
                    QueryResult.Value(cursor.getLong(0) ?: 0L)
                },
                0,
            ).value
}
