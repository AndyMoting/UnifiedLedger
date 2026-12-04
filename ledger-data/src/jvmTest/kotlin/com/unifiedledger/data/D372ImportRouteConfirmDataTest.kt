package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.IMPORT_FUNDING_RULE_REFUND_ALIPAY
import com.unifiedledger.application.IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY
import com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateFormalFactory
import com.unifiedledger.application.ImportCandidateFormalizationInput
import com.unifiedledger.application.ImportCandidateRejectRequest
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateIntakeIds
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormalCommit
import com.unifiedledger.application.ImportFormalIds
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportIntakeIdSource
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRequest
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRefundBlockedReason
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRefundUnlinkedReason
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementIds
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.ImportStatusIdSource
import com.unifiedledger.application.OrdinaryFlowFormalFactory
import com.unifiedledger.application.RefundReceiptFormalFactory
import com.unifiedledger.application.RejectImportCandidate
import com.unifiedledger.application.ReplaceConfirmedImportRoute
import com.unifiedledger.application.ReplaceImportCandidateRoute
import com.unifiedledger.application.ResolveImportRouteReplacementCommitStatus
import com.unifiedledger.application.ReviewImportDuplicateCandidate
import com.unifiedledger.application.importRouteReplacementBindingIsEquivalent
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * D-372 route confirmation oracle (batch 2, backend slice).
 *
 * A `transfer_flow_missing_leg` candidate lands in the frozen `incomplete` state, which the
 * pre-D-372 gate may never confirm. With one appended route revision it becomes confirmable as an
 * ordinary expense, and without one it still refuses — the repaired path and the untouched path are
 * both asserted here, together with the sequence guard, replay and identity conflict. A route also
 * refines an already `pending_confirmation` candidate, a decided candidate refuses a later route,
 * and a routed confirmation whose allocated posting count disagrees with the route shape is a typed
 * shape mismatch with zero formal effect.
 */
class D372ImportRouteConfirmDataTest {
    private val ledgerId = LedgerId("ledger-d372-route")
    private val cny = CurrencyUnit("CNY", 2)
    private val inputRef = "pick-d372-route"
    private val fingerprint = ImportContentFingerprint()

    private val expenseCategory = CategoryId("category-food")
    private val incomeCategory = CategoryId("category-salary")
    private val assetAccount = AccountId("account-asset-a")

    /**
     * D-372 batch 3/4: the persisted catalog rows the read-side refund queries and the V-2
     * admission inside the route-replacement write join against. They mirror the in-memory
     * [catalog] plus the second self-owned real asset account the transfer replacement fixture
     * needs (`replacementCatalog`), because the writer no longer accepts a caller snapshot.
     */
    private fun seedCatalogRows(driver: JdbcSqliteDriver) {
        val ledger = ledgerId.value
        driver.execute(null, "INSERT INTO catalog_version VALUES ('$ledger', 1)", 0)
        driver.execute(null, "INSERT INTO catalog_account VALUES ('$ledger','${assetAccount.value}','asset','ASSET','CNY',2,1,1,NULL,0,1)", 0)
        driver.execute(null, "INSERT INTO catalog_account VALUES ('$ledger','${secondAssetAccount.value}','asset b','ASSET','CNY',2,1,1,NULL,0,1)", 0)
        driver.execute(null, "INSERT INTO catalog_account VALUES ('$ledger','expense-account-food','expense','EXPENSE','CNY',2,0,0,NULL,1,1)", 0)
        driver.execute(null, "INSERT INTO catalog_account VALUES ('$ledger','income-account-salary','income','INCOME','CNY',2,0,0,NULL,1,1)", 0)
        driver.execute(null, "INSERT INTO catalog_category VALUES ('$ledger','category-primary-food','EXPENSE',NULL,NULL,1)", 0)
        driver.execute(null, "INSERT INTO catalog_category VALUES ('$ledger','${expenseCategory.value}','EXPENSE','category-primary-food','expense-account-food',1)", 0)
        driver.execute(null, "INSERT INTO catalog_category VALUES ('$ledger','category-primary-salary','INCOME',NULL,NULL,1)", 0)
        driver.execute(null, "INSERT INTO catalog_category VALUES ('$ledger','${incomeCategory.value}','INCOME','category-primary-salary','income-account-salary',1)", 0)
    }

    /**
     * The trusted refund relation: one session with the WeChat format plus, for every listed
     * ordinal, its session item and the same provider digest. The original and the refund rows
     * therefore share the exact same relation evidence the production query requires.
     */
    private fun seedRefundRelation(
        driver: JdbcSqliteDriver,
        entries: List<Pair<Int, String>>,
        digest: String = "sha256:syn-refund-1",
    ) {
        val ledger = ledgerId.value
        driver.execute(
            null,
            "INSERT OR IGNORE INTO import_session(ledger_id,input_ref,format_id,session_origin,expected_record_count,created_at) " +
                "VALUES ('$ledger','$inputRef','alipay-csv','live_intake',16,'2026-11-30T10:00:00+08:00')",
            0,
        )
        entries.forEach { (ordinal, intakeRequestId) ->
            driver.execute(
                null,
                "INSERT OR IGNORE INTO import_session_item(ledger_id,input_ref,record_ordinal,intake_request_id,source_id,intake_disposition,selected) " +
                    "VALUES ('$ledger','$inputRef',$ordinal,'$intakeRequestId','source-$ordinal','intaken',0)",
                0,
            )
            driver.execute(
                null,
                "INSERT OR IGNORE INTO import_source_business_reference(ledger_id,source_id,reference_kind,normalized_reference_hash) " +
                    "VALUES ('$ledger','source-$ordinal','provider_order','$digest')",
                0,
            )
        }
    }

    /** Seeds one logical void of [transaction] with its request row (FK-enforced driver). */
    private fun seedVoid(
        driver: JdbcSqliteDriver,
        transaction: String,
    ) {
        val ledger = ledgerId.value
        driver.execute(
            null,
            "INSERT INTO transaction_void_request(ledger_id,request_id,transaction_id,fact_kind,reason_code,reason_note,confirmation_marker) " +
                "VALUES ('$ledger','void-request-$transaction','$transaction','void','mis_entered',NULL,'explicit_manual_save')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO transaction_void_fact(ledger_id,transaction_id,sequence,fact_id,fact_kind,reason_code,reason_note,request_id,confirmation_id,created_at) " +
                "VALUES ('$ledger','$transaction',1,'void-fact-$transaction','void','mis_entered',NULL,'void-request-$transaction','void-confirmation-$transaction','2026-12-03T00:00:00Z')",
            0,
        )
    }

    /** Counts factory invocations so a rejected confirmation can prove it consumed no formal ID. */
    private class CountingFormalFactory(
        private val delegate: ImportCandidateFormalFactory,
    ) : ImportCandidateFormalFactory {
        var calls = 0

        override fun create(
            input: ImportCandidateFormalizationInput,
            ids: ImportCommitIds,
        ): DomainResult<ImportFormalCommit> {
            calls += 1
            return delegate.create(input, ids)
        }
    }

    /**
     * Counts real `ConfirmImportCandidate` ID allocations. A rejection that never reaches
     * `allocateIds` must leave this at zero; the successful request allocates exactly once.
     */
    private class CountingIdSource(
        private val requestId: String,
        private val postingCount: Int = 2,
    ) : ImportIdSource {
        var calls = 0

        override fun next(): ImportCommitIds {
            calls += 1
            return ImportCommitIds(
                confirmationId = ImportConfirmationId("confirmation-$requestId"),
                statusHistoryId = ImportStatusHistoryId("status-confirm-$requestId"),
                formalIds =
                    ImportFormalIds(
                        transactionId = TransactionId("tx-$requestId"),
                        versionId = TransactionVersionId("tx-$requestId-v1"),
                        postingSetId = PostingSetId("posting-set-$requestId"),
                        postingIds = (0 until postingCount).map { PostingId("posting-$requestId-$it") },
                    ),
            )
        }
    }

    private fun setCurrentAssetActive(
        driver: JdbcSqliteDriver,
        active: Int,
    ) {
        driver.execute(
            null,
            "UPDATE catalog_account SET active=$active WHERE ledger_id='${ledgerId.value}' AND account_id='${assetAccount.value}'",
            0,
        )
    }

    /** The source's own session header: input_ref + record ordinal + source id, exactly as read. */
    private fun seedSessionHeader(
        driver: JdbcSqliteDriver,
        sourceInputRef: String,
        ordinal: Int,
        intakeRequestId: String,
        format: String,
    ) {
        driver.execute(
            null,
            "INSERT OR IGNORE INTO import_session(ledger_id,input_ref,format_id,session_origin,expected_record_count,created_at) " +
                "VALUES ('${ledgerId.value}','$sourceInputRef','$format','live_intake',8,'2026-11-30T10:00:00+08:00')",
            0,
        )
        driver.execute(
            null,
            "INSERT OR IGNORE INTO import_session_item(ledger_id,input_ref,record_ordinal,intake_request_id,source_id,intake_disposition,selected) " +
                "VALUES ('${ledgerId.value}','$sourceInputRef',$ordinal,'$intakeRequestId','source-$ordinal','intaken',0)",
            0,
        )
    }

    private fun catalog(): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        listOf(
                            Account(assetAccount, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(AccountId("expense-account-food"), ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                            Account(AccountId("income-account-salary"), ledgerId, AccountKind.INCOME, cny, ownedByUser = false, realAccount = false),
                        ),
                    categories =
                        listOf(
                            Category(CategoryId("category-primary-food"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.EXPENSE),
                            Category(expenseCategory, ledgerId, parentId = CategoryId("category-primary-food"), postingAccountId = AccountId("expense-account-food"), active = true, kind = CategoryKind.EXPENSE),
                            Category(CategoryId("category-primary-salary"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.INCOME),
                            Category(incomeCategory, ledgerId, parentId = CategoryId("category-primary-salary"), postingAccountId = AccountId("income-account-salary"), active = true, kind = CategoryKind.INCOME),
                        ),
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("catalog failure: ${result.violation}")
        }

    private fun facts(
        amountMinor: Long,
        direction: String,
        statusToken: String = "settled",
        fundingRuleId: String = "d372-test-rule",
        currencyPrecision: Int = 2,
    ) = ImportSourceFacts(
        amountMinor = amountMinor,
        currencyCode = "CNY",
        currencyPrecision = currencyPrecision,
        occurredAt = "2026-11-02T09:00:00+08:00",
        directionToken = direction,
        statusToken = statusToken,
        fundingState = ImportFundingState.SETTLED,
        fundingRuleId = fundingRuleId,
        fundingRuleVersion = 1,
    )

    /** Intake one missing-leg transfer row and return the candidate id plus its content hash. */
    private fun intakeMissingLeg(
        store: SqlDelightImportSpineStore,
        requestId: String,
        ordinal: Int,
        amountMinor: Long,
        direction: String = "out",
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> = intake(store, requestId, ordinal, amountMinor, ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG, ImportCompleteness.VALID_INCOMPLETE, direction)

    /** Intake one settled ordinary row, which lands in the frozen `pending_confirmation` state. */
    private fun intakePendingOrdinary(
        store: SqlDelightImportSpineStore,
        requestId: String,
        ordinal: Int,
        amountMinor: Long,
        sourceInputRef: String = inputRef,
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> =
        intake(
            store,
            requestId,
            ordinal,
            amountMinor,
            ImportRecordKind.ORDINARY_FLOW_SOURCE,
            ImportCompleteness.VALID_COMPLETE,
            sourceInputRef = sourceInputRef,
        )

    private fun intake(
        store: SqlDelightImportSpineStore,
        requestId: String,
        ordinal: Int,
        amountMinor: Long,
        recordKind: ImportRecordKind,
        completeness: ImportCompleteness,
        direction: String = "out",
        statusToken: String = "settled",
        fundingRuleId: String = "d372-test-rule",
        duplicateCount: Int = 0,
        currencyPrecision: Int = 2,
        sourceInputRef: String = inputRef,
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> {
        val sourceFacts = facts(amountMinor, direction, statusToken, fundingRuleId, currencyPrecision)
        val intake =
            ExecuteImportIntake(
                store,
                object : ImportIntakeIdSource {
                    override fun next(requiredDuplicateIds: Int): ImportIntakeIds {
                        assertEquals(
                            duplicateCount,
                            requiredDuplicateIds,
                            "the exact-tuple demand must match the fixture's duplicate count",
                        )
                        return ImportIntakeIds(
                            sourceId = ImportSourceId("source-$ordinal"),
                            evidenceId = ImportEvidenceId("evidence-$ordinal"),
                            candidateId = com.unifiedledger.application.ImportCandidateId("candidate-$ordinal"),
                            statusHistoryId = ImportStatusHistoryId("status-intake-$ordinal"),
                            duplicateIds =
                                (0 until duplicateCount).map { index ->
                                    ImportDuplicateIntakeIds(
                                        candidateId = ImportDuplicateCandidateId("duplicate-candidate-$ordinal-$index"),
                                        statusHistoryId = ImportStatusHistoryId("duplicate-status-$ordinal-$index"),
                                    )
                                },
                        )
                    }
                },
                fingerprint,
            ).execute(
                ImportIntakeRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                    inputRef = sourceInputRef,
                    recordOrdinal = ordinal,
                    recordKind = recordKind,
                    facts = sourceFacts,
                    completeness = completeness,
                    candidateGeneratedAt = "2026-11-30T10:00:00+08:00",
                ),
            )
        val accepted = assertIs<ImportIntakeResult.Accepted>(intake)
        return accepted.receipt.candidateId to
            fingerprint.digest(recordKind, sourceFacts, null)
    }

    /**
     * QC-2C-01: seeds one legacy incomplete candidate with a CLEAN INSERT (the append-only guards
     * abort every UPDATE on the import tables, and production triggers must not be changed). The
     * candidate kind / record kind / contract version are fixture parameters, so credit and mixed
     * shapes are constructed without mutating an intaken row.
     */
    private fun seedIncompleteCandidate(
        driver: JdbcSqliteDriver,
        ordinal: Int,
        candidateKind: String,
        recordKind: String,
        contractVersion: Int,
        amountMinor: Long = 4_400L,
        currencyPrecision: Long = 2L,
        statusToken: String = "settled",
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> {
        val requestId = "req-seed-$ordinal"
        val sourceId = "source-seed-$ordinal"
        val candidateId = com.unifiedledger.application.ImportCandidateId("candidate-seed-$ordinal")
        val hash = "sha256:seed-$ordinal"
        driver.execute(null, "INSERT INTO import_request VALUES ('${ledgerId.value}','$requestId','intake')", 0)
        driver.execute(
            null,
            "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, " +
                "record_kind, content_hash, contract_version, completeness, amount_minor, currency_code, " +
                "currency_precision, occurred_at, direction_token, status_token, funding_state, funding_rule_id, " +
                "funding_rule_version, candidate_generated_at) VALUES ('${ledgerId.value}','$sourceId','$requestId'," +
                "'pick-d372-seed-$ordinal',$ordinal,'$recordKind','$hash',$contractVersion,'valid_incomplete'," +
                "$amountMinor,'CNY',$currencyPrecision,'2026-11-02T09:00:00+08:00','out','$statusToken','SETTLED'," +
                "'d372-seed-rule',1,'2026-11-30T10:00:00+08:00')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_evidence(ledger_id, evidence_id, source_id, evidence_kind) " +
                "VALUES ('${ledgerId.value}','evidence-seed-$ordinal','$sourceId','source_observation')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, " +
                "rule_version) VALUES ('${ledgerId.value}','${candidateId.value}','$sourceId','$candidateKind'," +
                "'0.50','$recordKind',1)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                "request_id, operation_class) VALUES ('${ledgerId.value}','${candidateId.value}',1," +
                "'status-seed-$ordinal','incomplete','$requestId','creation')",
            0,
        )
        return candidateId to hash
    }

    private fun confirm(
        store: SqlDelightImportSpineStore,
        catalog: LedgerCatalog,
        candidateId: com.unifiedledger.application.ImportCandidateId,
        contentHash: String,
        requestId: String,
        routeSequence: Int?,
        postingCount: Int = 2,
        category: CategoryId = expenseCategory,
        formalFactory: ImportCandidateFormalFactory = OrdinaryFlowFormalFactory(catalog),
        idSource: ImportIdSource? = null,
    ): ImportCandidateDecisionResult {
        val commitIds =
            idSource ?: ImportIdSource {
                ImportCommitIds(
                    confirmationId = ImportConfirmationId("confirmation-$requestId"),
                    statusHistoryId = ImportStatusHistoryId("status-confirm-$requestId"),
                    formalIds =
                        ImportFormalIds(
                            transactionId = TransactionId("tx-$requestId"),
                            versionId = TransactionVersionId("tx-$requestId-v1"),
                            postingSetId = PostingSetId("posting-set-$requestId"),
                            postingIds = (0 until postingCount).map { PostingId("posting-$requestId-$it") },
                        ),
                )
            }
        return ConfirmImportCandidate(store, commitIds, formalFactory, catalog).execute(
            ImportCandidateConfirmRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                candidateId = candidateId,
                expectedContentHash = contentHash,
                explicitConfirmedAt = "2026-11-30T10:05:00+08:00",
                decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(category, assetAccount),
                routeSequence = routeSequence,
            ),
        )
    }

    private fun reject(
        store: SqlDelightImportSpineStore,
        candidateId: com.unifiedledger.application.ImportCandidateId,
        contentHash: String,
        requestId: String,
    ): ImportCandidateDecisionResult {
        val statusIds = ImportStatusIdSource { ImportStatusHistoryId("status-reject-$requestId") }
        return RejectImportCandidate(store, statusIds).execute(
            ImportCandidateRejectRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                candidateId = candidateId,
                expectedContentHash = contentHash,
            ),
        )
    }

    private fun route(
        store: SqlDelightImportRouteStore,
        candidateId: com.unifiedledger.application.ImportCandidateId,
        contentHash: String,
        requestId: String,
        createdAt: String = "2026-11-30T10:01:00+08:00",
        kind: ImportRouteKind = ImportRouteKind.ORDINARY_EXPENSE,
        category: CategoryId? = expenseCategory,
        fundingAccount: AccountId? = assetAccount,
        fromAccount: AccountId? = null,
        toAccount: AccountId? = null,
        originalTransaction: TransactionId? = null,
        reviewFlags: String? = null,
        expectedLatestSequence: Int? = null,
    ): ImportRouteRevisionResult =
        ReplaceImportCandidateRoute(store).execute(
            ImportRouteRevisionRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                candidateId = candidateId,
                expectedContentHash = contentHash,
                routeKind = kind,
                categoryId = category,
                fundingAccountId = fundingAccount,
                fromAccountId = fromAccount,
                toAccountId = toAccount,
                originalTransactionId = originalTransaction,
                reviewFlags = reviewFlags,
                expectedLatestSequence = expectedLatestSequence,
                createdAt = createdAt,
            ),
        )

    @Test
    fun aRouteRepairsALegacyIncompleteCandidateIntoAnOrdinaryExpense() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val catalog = catalog()

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-a", 0, 1_234L)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_status_history WHERE status='incomplete'"),
                "a missing-leg row still lands in the frozen incomplete state",
            )

            // Without a route the candidate stays unconfirmable, exactly as before D-372.
            val rejected = confirm(spine, catalog, candidateId, contentHash, "req-confirm-noroute", null)
            assertIs<ImportCandidateDecisionResult.Rejected>(rejected)
            assertEquals("SPINE_CANDIDATE_INCOMPLETE", rejected.diagnostic.code)

            // One appended route revision makes it confirmable as an ordinary expense.
            val accepted = assertIs<ImportRouteRevisionResult.Accepted>(route(routes, candidateId, contentHash, "req-route-a"))
            assertEquals(1, accepted.sequence)

            val confirmed = confirm(spine, catalog, candidateId, contentHash, "req-confirm-route", accepted.sequence)
            val decision = assertIs<ImportCandidateDecisionResult.Accepted>(confirmed)
            assertEquals("tx-req-confirm-route", decision.receipt.transactionId?.value)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-confirm-route' AND kind='EXPENSE'"),
                "the route formalizes through the ordinary expense factory",
            )
            // The authorizing revision is stored on the decision snapshot, not silently dropped.
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_decision_snapshot " +
                        "WHERE request_id='req-confirm-route' AND decision='confirm' AND route_sequence=1",
                ),
                "the confirmation records the route revision it was authorized against",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun theSequenceGuardRejectsAnOlderAuthorizationAndTheRouteReplays() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val catalog = catalog()

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-b", 1, 4_321L)
            assertIs<ImportRouteRevisionResult.Accepted>(route(routes, candidateId, contentHash, "req-route-b1"))
            val second = assertIs<ImportRouteRevisionResult.Accepted>(route(routes, candidateId, contentHash, "req-route-b2"))
            assertEquals(2, second.sequence, "the store resolves the next sequence, never the caller")

            // The caller authorized revision 1 while revision 2 is current.
            val stale = confirm(spine, catalog, candidateId, contentHash, "req-confirm-stale", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(stale)
            assertEquals("SPINE_ROUTE_SEQUENCE_STALE", stale.diagnostic.code)
            // A route the caller never named is unverifiable, so it fails closed the same way.
            val unnamed = confirm(spine, catalog, candidateId, contentHash, "req-confirm-unnamed", null)
            assertIs<ImportCandidateDecisionResult.Rejected>(unnamed)
            assertEquals("SPINE_ROUTE_SEQUENCE_STALE", unnamed.diagnostic.code)

            // An equivalent replay of the first route writes nothing and reports its own sequence.
            val replayed = assertIs<ImportRouteRevisionResult.NoChange>(route(routes, candidateId, contentHash, "req-route-b1"))
            assertEquals(1, replayed.sequence)
            // A route revision replay is shape-equivalent over every column: same kind but a
            // different account is an identity conflict, not a replay.
            val differentAccount =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, contentHash, "req-route-b1", fundingAccount = AccountId("account-asset-b")),
                )
            assertEquals("SPINE_REQUEST_IDENTITY_CONFLICT", differentAccount.diagnostic.code)
            // The authorized content hash is part of the request identity too: the same id with the
            // same shape but a different hash is a conflict, not a replay.
            val differentHash =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, "$contentHash-changed", "req-route-b1"),
                )
            assertEquals("SPINE_REQUEST_IDENTITY_CONFLICT", differentHash.diagnostic.code)
            // A changed request that reuses a claimed id conflicts instead of overwriting, and the
            // transfer shape has to be valid to reach that branch at all.
            val conflict =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(
                        routes,
                        candidateId,
                        contentHash,
                        "req-route-b1",
                        kind = ImportRouteKind.ACCOUNT_TRANSFER,
                        category = null,
                        fundingAccount = null,
                        fromAccount = assetAccount,
                        toAccount = AccountId("account-asset-b"),
                    ),
                )
            assertEquals("SPINE_REQUEST_IDENTITY_CONFLICT", conflict.diagnostic.code)
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision WHERE candidate_id='candidate-1'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRouteMakesAPendingOrdinaryCandidateConfirmable() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val catalog = catalog()

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-g", 3, 2_500L)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_status_history WHERE status='pending_confirmation'"),
                "a settled ordinary row lands pending, which a route may refine",
            )

            val accepted = assertIs<ImportRouteRevisionResult.Accepted>(route(routes, candidateId, contentHash, "req-route-g"))
            assertEquals(1, accepted.sequence)
            val confirmed = confirm(spine, catalog, candidateId, contentHash, "req-confirm-g", accepted.sequence)
            val decision = assertIs<ImportCandidateDecisionResult.Accepted>(confirmed)
            assertEquals("tx-req-confirm-g", decision.receipt.transactionId?.value)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_status_history WHERE status='confirmed' AND request_id='req-confirm-g'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRouteIsRefusedOnceTheCandidateIsDecided() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (rejectCandidate, rejectHash) = intakePendingOrdinary(spine, "req-intake-h", 4, 1_100L)
            assertIs<ImportCandidateDecisionResult.Accepted>(reject(spine, rejectCandidate, rejectHash, "req-reject-h"))
            val afterReject = assertIs<ImportRouteRevisionResult.Rejected>(route(routes, rejectCandidate, rejectHash, "req-route-h1"))
            assertEquals("SPINE_CANDIDATE_NOT_PENDING", afterReject.diagnostic.code)

            val (confirmCandidate, confirmHash) = intakePendingOrdinary(spine, "req-intake-h2", 5, 1_200L)
            assertIs<ImportCandidateDecisionResult.Accepted>(confirm(spine, catalog(), confirmCandidate, confirmHash, "req-confirm-h2", null))
            val afterConfirm = assertIs<ImportRouteRevisionResult.Rejected>(route(routes, confirmCandidate, confirmHash, "req-route-h2"))
            assertEquals("SPINE_CANDIDATE_NOT_PENDING", afterConfirm.diagnostic.code)

            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRoutedConfirmWhosePostingIdsDisagreeWithTheRouteShapeIsATypedShapeMismatch() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val catalog = catalog()

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-i", 6, 3_300L)
            val accepted = assertIs<ImportRouteRevisionResult.Accepted>(route(routes, candidateId, contentHash, "req-route-i"))

            // A three-posting ID source (the mixed shape) cannot authorize a two-posting route.
            val mismatched = confirm(spine, catalog, candidateId, contentHash, "req-confirm-i", accepted.sequence, postingCount = 3)
            assertIs<ImportCandidateDecisionResult.Rejected>(mismatched)
            assertEquals(
                "SPINE_DECISION_KIND_MISMATCH",
                mismatched.diagnostic.code,
                "a routed posting-count disagreement names the shape mismatch, not reference integrity",
            )
            // Fail closed: no formal rows, no confirmation, and the candidate stays incomplete.
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-confirm-i'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_status_history WHERE status='incomplete'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRouteKindThisBuildCannotConfirmIsNotAuthorized() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-j", 7, 4_400L)
            // `refund_receipt` is a legal stored route shape that has no confirmable decision shape
            // in this build, so the confirm gate must refuse it instead of guessing.
            driver.execute(
                null,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-route-j','confirm_candidate')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) " +
                    "VALUES ('tx-original-j','${ledgerId.value}','EXPENSE',NULL)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, funding_account_id, original_transaction_id, " +
                    "created_at) VALUES ('${ledgerId.value}','candidate-7',1,'req-route-j',NULL,'refund_receipt'," +
                    "'$contentHash','account-asset-a','tx-original-j','2026-11-30T10:01:00+08:00')",
                0,
            )

            val notAuthorized = confirm(spine, catalog(), candidateId, contentHash, "req-confirm-j", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(notAuthorized)
            assertEquals(
                "SPINE_ROUTE_NOT_AUTHORIZED",
                notAuthorized.diagnostic.code,
                "a stored route kind without a confirmable shape is refused, not guessed",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRouteRejectsAShapeItsKindDoesNotAllow() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-c", 2, 777L)
            val rejected =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    ReplaceImportCandidateRoute(routes).execute(
                        ImportRouteRevisionRequest(
                            identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-route-c")),
                            candidateId = candidateId,
                            expectedContentHash = contentHash,
                            routeKind = ImportRouteKind.ACCOUNT_TRANSFER,
                            categoryId = expenseCategory,
                            fromAccountId = assetAccount,
                            toAccountId = AccountId("account-asset-b"),
                            createdAt = "2026-11-30T10:02:00+08:00",
                        ),
                    ),
                )
            assertEquals("SPINE_ROUTE_SHAPE_INVALID", rejected.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun anIncomeRouteAgainstAnOutboundRowIsRefusedAtAppend() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            // This row is intaken with the default "out" direction, so an income route contradicts it.
            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-k", 8, 5_500L)
            val rejected =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, contentHash, "req-route-k", kind = ImportRouteKind.ORDINARY_INCOME),
                )
            assertEquals(
                "SPINE_ROUTE_DIRECTION_MISMATCH",
                rejected.diagnostic.code,
                "the ledger effect follows the row's actual direction, so its opposite kind is refused",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRawSeededRouteThatContradictsTheSourceDirectionIsRefused() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-l", 9, 6_600L)
            // A route written directly never passed through the store's direction gate, so the
            // confirm gate has to repeat the comparison itself.
            driver.execute(
                null,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-route-l','confirm_candidate')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, " +
                    "created_at) VALUES ('${ledgerId.value}','candidate-9',1,'req-route-l',NULL,'ordinary_income'," +
                    "'$contentHash','${expenseCategory.value}','${assetAccount.value}','2026-11-30T10:01:00+08:00')",
                0,
            )

            val rejected = confirm(spine, catalog(), candidateId, contentHash, "req-confirm-l", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(rejected)
            assertEquals(
                "SPINE_ROUTE_DIRECTION_MISMATCH",
                rejected.diagnostic.code,
                "a stored route contradicting the source direction fails closed",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRoutedConfirmOfASourceWithNullFactsIsATypedRejectionNotAnException() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            // `valid_incomplete` permits NULL source facts. Intake cannot produce such a row
            // (it always names an amount), so the source and its candidate are seeded directly.
            // The direction token stays present so the direction gate is not the reason here;
            // the missing amount is.
            val hash = "sha256:raw-incomplete"
            driver.execute(
                null,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-intake-m','intake')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, " +
                    "record_ordinal, record_kind, content_hash, contract_version, completeness, direction_token) VALUES " +
                    "('${ledgerId.value}','source-m','req-intake-m','pick-d372-route-raw',0," +
                    "'transfer_flow_source_missing_leg','$hash',2,'valid_incomplete','out')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_evidence(ledger_id, evidence_id, source_id, evidence_kind) " +
                    "VALUES ('${ledgerId.value}','evidence-m','source-m','source_observation')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, " +
                    "rule, rule_version) VALUES ('${ledgerId.value}','candidate-m','source-m'," +
                    "'transfer_flow_missing_leg','0.50','transfer_flow_source_missing_leg',1)",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, " +
                    "status, request_id, operation_class) VALUES ('${ledgerId.value}','candidate-m',1," +
                    "'status-m-intake','incomplete','req-intake-m','creation')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-route-m','confirm_candidate')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, " +
                    "created_at) VALUES ('${ledgerId.value}','candidate-m',1,'req-route-m',NULL,'ordinary_expense'," +
                    "'$hash','${expenseCategory.value}','${assetAccount.value}','2026-11-30T10:01:00+08:00')",
                0,
            )

            val candidateId = com.unifiedledger.application.ImportCandidateId("candidate-m")
            val rejected = confirm(spine, catalog(), candidateId, hash, "req-confirm-m", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(rejected)
            assertEquals("SPINE_CANDIDATE_INCOMPLETE", rejected.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun theLatestRouteAndSessionFactsAreProjectedOnAllFiveReviewReads() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-p", 12, 2_200L)
            val accepted =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        candidateId,
                        contentHash,
                        "req-route-p",
                        reviewFlags = "review:missing-leg-as-ordinary",
                    ),
                )

            // A session row is written for the same source, so the same read also carries the
            // persisted default-selection fact and the (review-prefixed) marker.
            driver.execute(
                null,
                "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                    "VALUES ('${ledgerId.value}','pick-d372-route','wechat-xlsx','live_intake',1,'2026-11-30T09:59:00+08:00')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, " +
                    "intake_disposition, selected, diagnostic_code) VALUES ('${ledgerId.value}','pick-d372-route',12," +
                    "'req-intake-p','source-12','intaken',1,'review:refund-marker')",
                0,
            )

            val expectedRoute =
                ImportRouteProjection(
                    sequence = accepted.sequence,
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    categoryId = expenseCategory.value,
                    fundingAccountId = assetAccount.value,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = "review:missing-leg-as-ordinary",
                )
            val adapter = SqlDelightImportReviewReadAdapter(database)
            val whole = adapter.loadImportReviewRows(ledgerId)
            val page = adapter.loadImportReviewPage(ledgerId, pageSize = 10, afterCandidateId = null).rows
            val sessionPage =
                adapter.loadImportReviewRowsForSessionPage(ledgerId, inputRef, pageSize = 10, afterCandidateId = null).rows
            val detail = adapter.loadImportCandidateDetail(ledgerId, candidateId)?.row
            val targeted = adapter.loadImportReviewRowsForCandidateIds(ledgerId, listOf(candidateId.value))

            assertEquals(1, whole.size, "the route join and the session join keep one row per candidate")
            listOf(page, sessionPage, listOfNotNull(detail), targeted).forEach { rows ->
                assertEquals(whole, rows, "every review read projects the same route and session facts")
            }
            assertEquals(expectedRoute, whole.single().route)
            assertEquals(true, whole.single().sessionDefaultSelected)
            assertEquals("review:refund-marker", whole.single().sessionReviewMarker)
            assertEquals("wechat-xlsx", whole.single().sessionFormatId)
        } finally {
            driver.close()
        }
    }

    @Test
    fun aForbiddenFundingShapeNeverAcceptsAnAppendedRoute() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            // A credit candidate is one of the shapes the four-kind route vocabulary cannot
            // express; seeded cleanly because the import tables are append-only.
            val (candidateId, contentHash) =
                seedIncompleteCandidate(
                    driver,
                    ordinal = 13,
                    candidateKind = "credit_expense",
                    recordKind = "credit_expense_source",
                    contractVersion = 3,
                    amountMinor = 3_300L,
                )
            val rejected =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, contentHash, "req-route-q"),
                )
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", rejected.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-route-q'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aNoFundsSourceAnswersNotAuthorizedEvenWhenItsDirectionNeverMapped() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val fingerprint = ImportContentFingerprint()

            // A no-funds row with an unmapped direction: the funding verdict must win over the
            // direction comparison, so the caller learns the shape is not authorized.
            val facts =
                ImportSourceFacts(
                    amountMinor = 900L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    occurredAt = "2026-11-02T09:00:00+08:00",
                    directionToken = "/",
                    statusToken = "交易关闭",
                    fundingState = ImportFundingState.NO_FUNDS,
                    fundingRuleId = "d372-test-rule",
                    fundingRuleVersion = 1,
                )
            val intake =
                ExecuteImportIntake(
                    spine,
                    object : ImportIntakeIdSource {
                        override fun next(requiredDuplicateIds: Int): ImportIntakeIds {
                            assertEquals(1, requiredDuplicateIds, "a NO_FUNDS row always writes exactly one closed group")
                            return ImportIntakeIds(
                                sourceId = ImportSourceId("source-r"),
                                evidenceId = ImportEvidenceId("evidence-r"),
                                candidateId = com.unifiedledger.application.ImportCandidateId("candidate-r"),
                                statusHistoryId = ImportStatusHistoryId("status-intake-r"),
                                duplicateIds =
                                    listOf(
                                        com.unifiedledger.application.ImportDuplicateIntakeIds(
                                            candidateId = com.unifiedledger.application.ImportDuplicateCandidateId("duplicate-r"),
                                            statusHistoryId = ImportStatusHistoryId("status-duplicate-r"),
                                        ),
                                    ),
                            )
                        }
                    },
                    fingerprint,
                ).execute(
                    ImportIntakeRequest(
                        identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-intake-r")),
                        inputRef = inputRef,
                        recordOrdinal = 14,
                        recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                        facts = facts,
                        completeness = ImportCompleteness.VALID_INCOMPLETE,
                        candidateGeneratedAt = "2026-11-30T10:00:00+08:00",
                    ),
                )
            val accepted = assertIs<ImportIntakeResult.Accepted>(intake)
            val contentHash = fingerprint.digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, facts, null)

            val rejected =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, accepted.receipt.candidateId, contentHash, "req-route-r"),
                )
            assertEquals(
                "SPINE_ROUTE_NOT_AUTHORIZED",
                rejected.diagnostic.code,
                "the no-funds shape is refused before the direction comparison",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aSeededRouteOnAForbiddenKindIsRefusedBeforeAnyFormalIdIsAllocated() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            val (candidateId, contentHash) =
                seedIncompleteCandidate(
                    driver,
                    ordinal = 15,
                    candidateKind = "mixed_payment",
                    recordKind = "mixed_payment_source",
                    contractVersion = 3,
                )
            driver.execute(
                null,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-route-s','confirm_candidate')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, " +
                    "created_at) VALUES ('${ledgerId.value}','${candidateId.value}',1,'req-route-s',NULL,'ordinary_expense'," +
                    "'$contentHash','${expenseCategory.value}','${assetAccount.value}','2026-11-30T10:01:00+08:00')",
                0,
            )

            val rejected = confirm(spine, catalog(), candidateId, contentHash, "req-confirm-s", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(rejected)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", rejected.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_status_history WHERE status='incomplete'"),
                "the rejected attempt leaves the candidate undecided",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRouteWithoutSettlementEvidenceIsRefusedAtAppendAndAtConfirm() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            // A closed row with otherwise complete facts: the funding relay alone is not proof.
            // The status is a clean intake fixture fact, never an UPDATE over the append-only row.
            val (candidateId, contentHash) =
                intake(
                    spine,
                    "req-intake-t",
                    16,
                    5_500L,
                    ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG,
                    ImportCompleteness.VALID_INCOMPLETE,
                    statusToken = "交易关闭",
                )
            val appendRejected =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, contentHash, "req-route-t"),
                )
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", appendRejected.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))

            // A revision seeded directly still cannot formalize the row.
            driver.execute(
                null,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-route-t2','confirm_candidate')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, " +
                    "created_at) VALUES ('${ledgerId.value}','${candidateId.value}',1,'req-route-t2',NULL,'ordinary_expense'," +
                    "'$contentHash','${expenseCategory.value}','${assetAccount.value}','2026-11-30T10:01:00+08:00')",
                0,
            )
            val confirmRejected = confirm(spine, catalog(), candidateId, contentHash, "req-confirm-t", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(confirmRejected)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", confirmRejected.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun anObservedSequenceGateStopsAStaleSecondAppendFromCreatingRouteTwo() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-cas", 19, 1_900L)
            // The detail observed "no route" (0) and appends once.
            assertIs<ImportRouteRevisionResult.Accepted>(
                route(routes, candidateId, contentHash, "req-route-cas-1", expectedLatestSequence = 0),
            )
            // The same request with the same observed sequence replays to its original revision.
            val replay =
                assertIs<ImportRouteRevisionResult.NoChange>(
                    route(routes, candidateId, contentHash, "req-route-cas-1", expectedLatestSequence = 0),
                )
            assertEquals(1, replay.sequence)
            // The same request under a DIFFERENT observed sequence is a typed identity conflict.
            val conflict =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, contentHash, "req-route-cas-1", expectedLatestSequence = 1),
                )
            assertEquals("SPINE_REQUEST_IDENTITY_CONFLICT", conflict.diagnostic.code)
            // A stale second intent that also observed 0 must fail typed and write nothing: this is
            // the persistent guard that stops a possibly-landed append being retried as route #2.
            val stale =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(routes, candidateId, contentHash, "req-route-cas-2", expectedLatestSequence = 0),
                )
            assertEquals("SPINE_ROUTE_SEQUENCE_STALE", stale.diagnostic.code)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-route-cas-2'"),
                "the stale claim rolls back with zero residue",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aSeededRouteWithMalformedFactsIsRefusedBeforeAnyIdIsAllocated() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            // Raw Long precision that would truncate to 2 under `toInt()`: the confirm gate must
            // reuse the append gate's raw-Long fact rules instead of accepting it.
            val (widePrecisionCandidate, widePrecisionHash) =
                seedIncompleteCandidate(
                    driver,
                    ordinal = 17,
                    candidateKind = "ordinary_flow",
                    recordKind = "ordinary_flow_source",
                    contractVersion = 1,
                    currencyPrecision = 4_294_967_298L,
                )
            // A zero amount is not a positive money fact either.
            val (zeroCandidate, zeroHash) =
                seedIncompleteCandidate(
                    driver,
                    ordinal = 18,
                    candidateKind = "ordinary_flow",
                    recordKind = "ordinary_flow_source",
                    contractVersion = 1,
                    amountMinor = 0L,
                )
            listOf(widePrecisionCandidate to widePrecisionHash, zeroCandidate to zeroHash).forEachIndexed { index, (candidateId, hash) ->
                val requestId = "req-route-malformed-$index"
                driver.execute(
                    null,
                    "INSERT INTO import_request VALUES ('${ledgerId.value}','$requestId','confirm_candidate')",
                    0,
                )
                driver.execute(
                    null,
                    "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                        "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, " +
                        "created_at) VALUES ('${ledgerId.value}','${candidateId.value}',1,'$requestId',NULL," +
                        "'ordinary_expense','$hash','${expenseCategory.value}','${assetAccount.value}'," +
                        "'2026-11-30T10:01:00+08:00')",
                    0,
                )
                val rejected = confirm(spine, catalog(), candidateId, hash, "req-confirm-malformed-$index", 1)
                assertIs<ImportCandidateDecisionResult.Rejected>(rejected)
                assertEquals("SPINE_ROUTE_SHAPE_INVALID", rejected.diagnostic.code)
            }
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun anIncomeRouteOnAnInboundRowFormalizesAsIncome() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val catalog = catalog()

            // The positive control for the direction gate: the same income kind the gate refuses
            // on an outbound row is accepted, formalized and booked as INCOME on an inbound one.
            val (candidateId, contentHash) = intakeMissingLeg(spine, "req-intake-o", 11, 9_900L, direction = "in")
            val accepted =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        candidateId,
                        contentHash,
                        "req-route-o",
                        kind = ImportRouteKind.ORDINARY_INCOME,
                        category = incomeCategory,
                    ),
                )
            assertEquals(1, accepted.sequence)

            val confirmed =
                confirm(
                    spine,
                    catalog,
                    candidateId,
                    contentHash,
                    "req-confirm-o",
                    accepted.sequence,
                    category = incomeCategory,
                )
            val decision = assertIs<ImportCandidateDecisionResult.Accepted>(confirmed)
            assertEquals("tx-req-confirm-o", decision.receipt.transactionId?.value)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-confirm-o' AND kind='INCOME'",
                ),
                "an income route on an inbound row formalizes through the ordinary income factory",
            )
            // The decision records the positive revision it was authorized against, so a replay can
            // tell this confirmation from the legacy no-route one.
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_decision_snapshot " +
                        "WHERE request_id='req-confirm-o' AND decision='confirm' AND route_sequence=1",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aSequenceTheCallerNamesWithoutAStoredRouteIsStale() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val catalog = catalog()

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-n", 10, 8_800L)
            // No route exists, so the only correct sequence is 0; a non-zero request would be
            // stored as 0 and then conflict on replay instead of returning NoChange.
            val stale = confirm(spine, catalog, candidateId, contentHash, "req-confirm-n", 1)
            assertIs<ImportCandidateDecisionResult.Rejected>(stale)
            assertEquals("SPINE_ROUTE_SEQUENCE_STALE", stale.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))

            // The legacy no-route confirmation still passes unchanged.
            val accepted = confirm(spine, catalog, candidateId, contentHash, "req-confirm-n2", null)
            assertIs<ImportCandidateDecisionResult.Accepted>(accepted)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_decision_snapshot " +
                        "WHERE request_id='req-confirm-n2' AND route_sequence=0",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aGenericRefundSourceNeedsAnAuthorizedRefundRouteAndTheFallbackConfirms() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val catalog = catalog()

            val (candidateId, contentHash) =
                intake(
                    spine,
                    "req-refund-intake",
                    20,
                    1_535L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            assertEquals(
                "incomplete",
                database.ledgerQueries
                    .selectImportCandidateCurrentStatus(ledgerId.value, candidateId.value)
                    .executeAsOne()
                    .status,
            )

            // No route: the generic refund source is never confirmable as a plain income.
            val noRoute = confirm(spine, catalog, candidateId, contentHash, "req-refund-no-route", null)
            assertIs<ImportCandidateDecisionResult.Rejected>(noRoute)
            assertEquals("SPINE_CANDIDATE_INCOMPLETE", noRoute.diagnostic.code)

            // An ordinary route may never formalize a generic refund source.
            val ordinary =
                route(
                    routes,
                    candidateId,
                    contentHash,
                    "req-refund-ordinary",
                    kind = ImportRouteKind.ORDINARY_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(ordinary)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", ordinary.diagnostic.code)

            // The explicit fallback route is the authorized path; it carries the visible marker.
            val fallback =
                route(
                    routes,
                    candidateId,
                    contentHash,
                    "req-refund-fallback",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                    reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                )
            val accepted = assertIs<ImportRouteRevisionResult.Accepted>(fallback)
            val confirmed =
                confirm(spine, catalog, candidateId, contentHash, "req-refund-confirm", accepted.sequence, category = incomeCategory)
            assertIs<ImportCandidateDecisionResult.Accepted>(confirmed)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-refund-confirm' AND kind='INCOME'"),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_decision_snapshot WHERE request_id='req-refund-confirm' " +
                        "AND route_sequence=1 AND category_id='category-salary' AND funding_account_id='account-asset-a'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aLegacyRawRefundSettledRowNeverUnlocksTheRefundRoute() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (candidateId, contentHash) =
                intake(
                    spine,
                    "req-legacy-intake",
                    21,
                    900L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_LEGACY_SETTLED,
                )
            val fallback =
                route(
                    routes,
                    candidateId,
                    contentHash,
                    "req-legacy-fallback",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(fallback)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", fallback.diagnostic.code)
        } finally {
            driver.close()
        }
    }

    @Test
    fun c1LinkedRefundDerivesTheOriginalPreviewsAndConsumesRemainingCapacity() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val refunds = SqlDelightEffectiveRefunds(database)
            val readPort = SqlDelightImportReviewReadAdapter(database)

            // Original confirmed expense (ordinal 30), then the generic refund source (ordinal 31).
            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-orig-intake", 30, 10_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalCandidate, originalHash, "req-orig-confirm", null),
            )
            val originalTransaction = TransactionId("tx-req-orig-confirm")
            val (refundCandidate, refundHash) =
                intake(
                    spine,
                    "req-refund-intake",
                    31,
                    1_535L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            seedRefundRelation(
                driver,
                listOf(30 to "req-orig-intake", 31 to "req-refund-intake"),
            )

            // The same-source preview links the unique trusted original and its inherited category.
            val beforeRoute = assertNotNull(readPort.loadImportCandidateDetail(ledgerId, refundCandidate))
            assertEquals(
                ImportRefundRouting.Linked(originalTransaction.value, expenseCategory.value),
                beforeRoute.refundRouting,
            )
            assertNull(beforeRoute.row.route)

            // A fallback route may never bypass the unique valid relation.
            val bypass =
                route(
                    routes,
                    refundCandidate,
                    refundHash,
                    "req-refund-c1-fallback",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                    reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(bypass)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", bypass.diagnostic.code)
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision WHERE candidate_id='${refundCandidate.value}'"),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-refund-c1-fallback'"))

            // A wrong original is never persisted as an unrepairable route.
            val wrongOriginal =
                route(
                    routes,
                    refundCandidate,
                    refundHash,
                    "req-refund-c1-wrong",
                    kind = ImportRouteKind.REFUND_RECEIPT,
                    category = null,
                    fundingAccount = assetAccount,
                    originalTransaction = TransactionId("tx-not-the-derived-original"),
                )
            assertIs<ImportRouteRevisionResult.Rejected>(wrongOriginal)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", wrongOriginal.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-refund-c1-wrong'"))

            driver.execute(
                null,
                "INSERT INTO catalog_account VALUES ('${ledgerId.value}','asset-scale-three','asset','ASSET','CNY',3,1,1,NULL,0,1)",
                0,
            )
            val wrongPrecision =
                assertIs<ImportRouteRevisionResult.Rejected>(
                    route(
                        routes,
                        refundCandidate,
                        refundHash,
                        "req-refund-c1-wrong-precision",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = AccountId("asset-scale-three"),
                        originalTransaction = originalTransaction,
                    ),
                )
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", wrongPrecision.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-refund-c1-wrong-precision'"))

            val routeAccepted =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        refundCandidate,
                        refundHash,
                        "req-refund-c1-route",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = assetAccount,
                        originalTransaction = originalTransaction,
                    ),
                )

            // The shared projection carries the stored original and the derived category while the
            // persisted route.category_id stays NULL.
            val afterRoute = assertNotNull(readPort.loadImportCandidateDetail(ledgerId, refundCandidate))
            assertEquals(originalTransaction.value, afterRoute.row.route?.originalTransactionId)
            assertEquals(expenseCategory.value, afterRoute.row.route?.inheritedCategoryId)
            assertNull(afterRoute.row.route?.categoryId)
            assertEquals(
                ImportRefundRouting.Linked(originalTransaction.value, expenseCategory.value),
                afterRoute.refundRouting,
            )

            database.ledgerQueries.updateCatalogAccountActive(0L, ledgerId.value, assetAccount.value)
            val inactiveDestination =
                assertIs<ImportCandidateDecisionResult.Rejected>(
                    confirm(
                        spine,
                        catalog,
                        refundCandidate,
                        refundHash,
                        "req-refund-c1-inactive",
                        routeAccepted.sequence,
                        category = expenseCategory,
                        formalFactory = RefundReceiptFormalFactory(catalog),
                    ),
                )
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", inactiveDestination.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-refund-c1-inactive'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-refund-c1-inactive'"))
            database.ledgerQueries.updateCatalogAccountActive(1L, ledgerId.value, assetAccount.value)

            val confirmed =
                confirm(
                    spine,
                    catalog,
                    refundCandidate,
                    refundHash,
                    "req-refund-c1-confirm",
                    routeAccepted.sequence,
                    category = expenseCategory,
                    formalFactory = RefundReceiptFormalFactory(catalog),
                )
            assertIs<ImportCandidateDecisionResult.Accepted>(confirmed)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-refund-c1-confirm' " +
                        "AND COALESCE(canonical_kind, kind)='REFUND_RECEIPT'",
                ),
            )
            // The formal graph is destination real asset + inherited EXACT expense category.
            val postings =
                database.ledgerQueries
                    .currentVersionPostingsForTransaction(ledgerId.value, "tx-req-refund-c1-confirm")
                    .executeAsList()
            assertEquals(2, postings.size)
            assertEquals(1_535L, postings.single { it.account_id == assetAccount.value }.amount_minor)
            assertEquals(-1_535L, postings.single { it.account_id == "expense-account-food" }.amount_minor)
            // The inherited category and the route authorization are frozen on the snapshot; the
            // original column stays NULL and is traced through route_sequence.
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_decision_snapshot WHERE request_id='req-refund-c1-confirm' " +
                        "AND route_sequence=${routeAccepted.sequence} AND category_id='category-food' AND original_transaction_id IS NULL",
                ),
            )

            // The product capacity read counts the C1 relation (the old request-id join could not
            // bind a route appended under its own request to the later confirmation request).
            assertEquals(
                1_535L,
                assertIs<EffectiveRefundTotalResult.Total>(
                    refunds.refundedTotal(ledgerId, originalTransaction, cny),
                ).refundedMinorUnits,
            )
            assertEquals(
                10_000L - 1_535L,
                assertIs<EffectiveRefundCapacityResult.Available>(
                    refunds.remainingCapacity(ledgerId, originalTransaction, Money.ofMinor(10_000L, cny)),
                ).remaining.minorUnits,
            )

            // A second refund over the remaining capacity is blocked by the same preview.
            val (overCandidate, overHash) =
                intake(
                    spine,
                    "req-refund-over-intake",
                    32,
                    8_500L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            seedRefundRelation(driver, listOf(32 to "req-refund-over-intake"))
            val overDetail = assertNotNull(readPort.loadImportCandidateDetail(ledgerId, overCandidate))
            assertEquals(
                ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED),
                overDetail.refundRouting,
            )
            val overRoute =
                route(
                    routes,
                    overCandidate,
                    overHash,
                    "req-refund-over-route",
                    kind = ImportRouteKind.REFUND_RECEIPT,
                    category = null,
                    fundingAccount = assetAccount,
                    originalTransaction = originalTransaction,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(overRoute)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", overRoute.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-refund-over-route'"))

            // Voiding the first refund releases its share again: the same second row becomes
            // linkable and confirms.
            seedVoid(driver, "tx-req-refund-c1-confirm")
            assertEquals(
                0L,
                assertIs<EffectiveRefundTotalResult.Total>(
                    refunds.refundedTotal(ledgerId, originalTransaction, cny),
                ).refundedMinorUnits,
            )
            val overDetailAfterVoid = assertNotNull(readPort.loadImportCandidateDetail(ledgerId, overCandidate))
            assertEquals(
                ImportRefundRouting.Linked(originalTransaction.value, expenseCategory.value),
                overDetailAfterVoid.refundRouting,
            )
            val overRouteAfterVoid =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        overCandidate,
                        overHash,
                        "req-refund-over-route-2",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = assetAccount,
                        originalTransaction = originalTransaction,
                    ),
                )
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(
                    spine,
                    catalog,
                    overCandidate,
                    overHash,
                    "req-refund-over-confirm",
                    overRouteAfterVoid.sequence,
                    category = expenseCategory,
                    formalFactory = RefundReceiptFormalFactory(catalog),
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun c1RefundRouteAppendRequiresTheDerivedUniqueOriginal() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val readPort = SqlDelightImportReviewReadAdapter(database)

            // Two different confirmed originals share the same provider digest: the relation is
            // trusted but ambiguous, so only the explicit fallback is authorized.
            val (originalACandidate, originalAHash) = intakePendingOrdinary(spine, "req-multi-a-intake", 60, 5_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalACandidate, originalAHash, "req-multi-a-confirm", null),
            )
            val (originalBCandidate, originalBHash) = intakePendingOrdinary(spine, "req-multi-b-intake", 61, 6_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalBCandidate, originalBHash, "req-multi-b-confirm", null),
            )
            val (refundCandidate, refundHash) =
                intake(
                    spine,
                    "req-multi-refund-intake",
                    62,
                    1_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            seedRefundRelation(
                driver,
                listOf(
                    60 to "req-multi-a-intake",
                    61 to "req-multi-b-intake",
                    62 to "req-multi-refund-intake",
                ),
            )
            val detail = assertNotNull(readPort.loadImportCandidateDetail(ledgerId, refundCandidate))
            assertEquals(
                ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.MULTIPLE_TRUSTED_ORIGINALS),
                detail.refundRouting,
            )
            // Only the fallback is authorized for multiple trusted originals.
            val linkedAttempt =
                route(
                    routes,
                    refundCandidate,
                    refundHash,
                    "req-multi-linked",
                    kind = ImportRouteKind.REFUND_RECEIPT,
                    category = null,
                    fundingAccount = assetAccount,
                    originalTransaction = TransactionId("tx-req-multi-a-confirm"),
                )
            assertIs<ImportRouteRevisionResult.Rejected>(linkedAttempt)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", linkedAttempt.diagnostic.code)
            assertIs<ImportRouteRevisionResult.Accepted>(
                route(
                    routes,
                    refundCandidate,
                    refundHash,
                    "req-multi-fallback",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                    reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun c1LinkedRefundConfirmRechecksCapacityAndLeavesZeroFormalEffect() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val readPort = SqlDelightImportReviewReadAdapter(database)

            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-cap-orig-intake", 70, 10_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalCandidate, originalHash, "req-cap-orig-confirm", null),
            )
            val originalTransaction = TransactionId("tx-req-cap-orig-confirm")
            val (refundACandidate, refundAHash) =
                intake(
                    spine,
                    "req-cap-a-intake",
                    71,
                    6_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            val (refundBCandidate, refundBHash) =
                intake(
                    spine,
                    "req-cap-b-intake",
                    72,
                    5_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            seedRefundRelation(
                driver,
                listOf(
                    70 to "req-cap-orig-intake",
                    71 to "req-cap-a-intake",
                    72 to "req-cap-b-intake",
                ),
            )
            // Both routes are authorized while the whole cap is still free.
            val routeA =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        refundACandidate,
                        refundAHash,
                        "req-cap-a-route",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = assetAccount,
                        originalTransaction = originalTransaction,
                    ),
                )
            val routeB =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        refundBCandidate,
                        refundBHash,
                        "req-cap-b-route",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = assetAccount,
                        originalTransaction = originalTransaction,
                    ),
                )
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(
                    spine,
                    catalog,
                    refundACandidate,
                    refundAHash,
                    "req-cap-a-confirm",
                    routeA.sequence,
                    category = expenseCategory,
                    formalFactory = RefundReceiptFormalFactory(catalog),
                ),
            )
            // The confirmation re-derives the relation inside its transaction: only 4 000 remain,
            // so B's stored route is refused with zero formal effect and the claim rolls back.
            val refused =
                confirm(
                    spine,
                    catalog,
                    refundBCandidate,
                    refundBHash,
                    "req-cap-b-confirm",
                    routeB.sequence,
                    category = expenseCategory,
                    formalFactory = RefundReceiptFormalFactory(catalog),
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(refused)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", refused.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-cap-b-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation WHERE request_id='req-cap-b-confirm'"))
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot WHERE request_id='req-cap-b-confirm'"),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-cap-b-confirm'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE COALESCE(canonical_kind, kind)='REFUND_RECEIPT'"))
            assertEquals(
                ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED),
                assertNotNull(readPort.loadImportCandidateDetail(ledgerId, refundBCandidate)).refundRouting,
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun c1RefundRouteRejectsTheOrdinaryFormalFactory() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-bypass-orig-intake", 80, 10_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalCandidate, originalHash, "req-bypass-orig-confirm", null),
            )
            val originalTransaction = TransactionId("tx-req-bypass-orig-confirm")
            val (refundCandidate, refundHash) =
                intake(
                    spine,
                    "req-bypass-refund-intake",
                    81,
                    1_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            seedRefundRelation(
                driver,
                listOf(80 to "req-bypass-orig-intake", 81 to "req-bypass-refund-intake"),
            )
            val routeAccepted =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        refundCandidate,
                        refundHash,
                        "req-bypass-route",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = assetAccount,
                        originalTransaction = originalTransaction,
                    ),
                )
            // The ordinary factory builds a complete, valid INCOME graph for the same allocated
            // ids; the authorized-original binding is a separate, independent store gate that must
            // reject it (a refund relation can never be formalized as plain income). Copying the
            // input is the malicious-factory emulation: it clears the store's binding marker and
            // substitutes the fields a successful ordinary-income graph needs.
            var factoryCalls = 0
            var factoryResult: DomainResult<ImportFormalCommit>? = null
            val bypassFactory =
                ImportCandidateFormalFactory { input, ids ->
                    factoryCalls += 1
                    OrdinaryFlowFormalFactory(catalog)
                        .create(
                            input.copy(
                                authorizedOriginalTransactionId = null,
                                decisionFields =
                                    ImportConfirmDecisionFields.OrdinaryFlow(incomeCategory, assetAccount),
                            ),
                            ids,
                        ).also { factoryResult = it }
                }
            val bypass =
                confirm(
                    spine,
                    catalog,
                    refundCandidate,
                    refundHash,
                    "req-bypass-confirm",
                    routeAccepted.sequence,
                    category = expenseCategory,
                    formalFactory = bypassFactory,
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(bypass)
            assertEquals("SPINE_REFERENCE_INTEGRITY_VIOLATION", bypass.diagnostic.code)
            // The rejection is the store's binding gate, not the factory: the callback ran exactly
            // once and returned Success with a complete INCOME transaction bound to the same ids.
            assertEquals(1, factoryCalls)
            val builtSuccess = assertIs<DomainResult.Success<*>>(assertNotNull(factoryResult))
            val builtCommit = assertIs<ImportFormalCommit>(builtSuccess.value)
            val built = builtCommit.transaction.transaction
            assertEquals("tx-req-bypass-confirm", built.id.value)
            assertEquals(TransactionKind.INCOME, built.kind)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-bypass-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation WHERE request_id='req-bypass-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-bypass-confirm'"))

            // A fresh request with the refund factory still succeeds.
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(
                    spine,
                    catalog,
                    refundCandidate,
                    refundHash,
                    "req-bypass-confirm-ok",
                    routeAccepted.sequence,
                    category = expenseCategory,
                    formalFactory = RefundReceiptFormalFactory(catalog),
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun refundPreviewAndCapacityNormalizeACoarserSourcePrecisionExactly() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val readPort = SqlDelightImportReviewReadAdapter(database)

            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-prec-orig-intake", 100, 1_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalCandidate, originalHash, "req-prec-orig-confirm", null),
            )
            val originalTransaction = TransactionId("tx-req-prec-orig-confirm")
            // 25 at source precision 0 is 25.00 at the original leg's precision 2: over the 10.00 cap.
            val (tooLargeCandidate, tooLargeHash) =
                intake(
                    spine,
                    "req-prec-large-intake",
                    101,
                    25L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                    currencyPrecision = 0,
                )
            // 5 at source precision 0 is 5.00: exactly representable inside the cap.
            val (fittingCandidate, fittingHash) =
                intake(
                    spine,
                    "req-prec-fit-intake",
                    102,
                    5L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                    currencyPrecision = 0,
                )
            seedRefundRelation(
                driver,
                listOf(
                    100 to "req-prec-orig-intake",
                    101 to "req-prec-large-intake",
                    102 to "req-prec-fit-intake",
                ),
            )
            assertEquals(
                ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED),
                assertNotNull(readPort.loadImportCandidateDetail(ledgerId, tooLargeCandidate)).refundRouting,
            )
            assertIs<ImportRouteRevisionResult.Rejected>(
                route(
                    routes,
                    tooLargeCandidate,
                    tooLargeHash,
                    "req-prec-large-route",
                    kind = ImportRouteKind.REFUND_RECEIPT,
                    category = null,
                    fundingAccount = assetAccount,
                    originalTransaction = originalTransaction,
                ),
            )
            assertEquals(
                ImportRefundRouting.Linked(originalTransaction.value, expenseCategory.value),
                assertNotNull(readPort.loadImportCandidateDetail(ledgerId, fittingCandidate)).refundRouting,
            )
            val fittingRoute =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        fittingCandidate,
                        fittingHash,
                        "req-prec-fit-route",
                        kind = ImportRouteKind.REFUND_RECEIPT,
                        category = null,
                        fundingAccount = assetAccount,
                        originalTransaction = originalTransaction,
                    ),
                )
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(
                    spine,
                    catalog,
                    fittingCandidate,
                    fittingHash,
                    "req-prec-fit-confirm",
                    fittingRoute.sequence,
                    category = expenseCategory,
                    formalFactory = RefundReceiptFormalFactory(catalog),
                ),
            )
            val postings =
                database.ledgerQueries
                    .currentVersionPostingsForTransaction(ledgerId.value, "tx-req-prec-fit-confirm")
                    .executeAsList()
            assertEquals(500L, postings.single { it.account_id == assetAccount.value }.amount_minor)
            assertEquals(-500L, postings.single { it.account_id == "expense-account-food" }.amount_minor)
        } finally {
            driver.close()
        }
    }

    @Test
    fun aStoredFallbackRouteIsRefusedWhenAUniqueRelationAppearsBeforeConfirmation() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)
            val readPort = SqlDelightImportReviewReadAdapter(database)

            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-fb-orig-intake", 110, 10_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalCandidate, originalHash, "req-fb-orig-confirm", null),
            )
            val originalTransaction = TransactionId("tx-req-fb-orig-confirm")
            val (refundCandidate, refundHash) =
                intake(
                    spine,
                    "req-fb-refund-intake",
                    111,
                    1_535L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            // No relation at append time: the explicit fallback is authorized and stored.
            val fallback =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        refundCandidate,
                        refundHash,
                        "req-fb-fallback",
                        kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                        category = incomeCategory,
                        fundingAccount = assetAccount,
                        reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                    ),
                )
            // The unique relation appears after the append (a later original confirmation).
            seedRefundRelation(
                driver,
                listOf(110 to "req-fb-orig-intake", 111 to "req-fb-refund-intake"),
            )
            assertEquals(
                ImportRefundRouting.Linked(originalTransaction.value, expenseCategory.value),
                assertNotNull(readPort.loadImportCandidateDetail(ledgerId, refundCandidate)).refundRouting,
            )
            // The confirmation re-derives the preview inside its transaction: the stored fallback
            // is now unprovable and must be refused with zero formal effect.
            val refused =
                confirm(
                    spine,
                    catalog,
                    refundCandidate,
                    refundHash,
                    "req-fb-confirm",
                    fallback.sequence,
                    category = incomeCategory,
                    formalFactory = OrdinaryFlowFormalFactory(catalog),
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(refused)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", refused.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-fb-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation WHERE request_id='req-fb-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-fb-confirm'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aNewSettledMissingLegRuleProjectsOrdinaryAndStillMatchesTheOldTuple() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            // The pre-batch row keeps the old source kind/rule and the old candidate projection.
            val (oldCandidate, _) =
                intake(
                    spine,
                    "req-ml-old-intake",
                    120,
                    2_000L,
                    ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG,
                    ImportCompleteness.VALID_COMPLETE,
                    direction = "out",
                    statusToken = "settled",
                    fundingRuleId = "legacy-settled-v1",
                )
            assertEquals(
                "transfer_flow_missing_leg",
                database.ledgerQueries
                    .selectImportCandidateCurrentStatus(ledgerId.value, oldCandidate.value)
                    .executeAsOne()
                    .candidate_kind,
            )
            // The new settled rule keeps the SOURCE kind (same tuple) but projects ordinary_flow.
            val (newCandidate, _) =
                intake(
                    spine,
                    "req-ml-new-intake",
                    121,
                    2_000L,
                    ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG,
                    ImportCompleteness.VALID_COMPLETE,
                    direction = "out",
                    statusToken = "settled",
                    fundingRuleId = IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY,
                    duplicateCount = 1,
                )
            assertEquals(
                "ordinary_flow",
                database.ledgerQueries
                    .selectImportCandidateCurrentStatus(ledgerId.value, newCandidate.value)
                    .executeAsOne()
                    .candidate_kind,
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_duplicate_candidate " +
                        "WHERE subject_source_id='source-121' AND possible_existing_source_id='source-120' AND kind='EXACT_BUSINESS_TUPLE'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aReimportedGenericRefundIsADeferredDuplicateAndAConfirmedDuplicateBlocks() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            seedCatalogRows(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            val spine = SqlDelightImportSpineStore(database, driver)
            val readPort = SqlDelightImportReviewReadAdapter(database)
            val routes = SqlDelightImportRouteStore(database)

            intake(
                spine,
                "req-dup-first-intake",
                90,
                1_535L,
                ImportRecordKind.ORDINARY_FLOW_SOURCE,
                ImportCompleteness.VALID_INCOMPLETE,
                direction = "in",
                statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
            )
            // Re-selecting the same file: identical complete facts under the fixed refund rule
            // still land as an exact-tuple duplicate even though the row stays VALID_INCOMPLETE.
            val (duplicateSubject, _) =
                intake(
                    spine,
                    "req-dup-second-intake",
                    91,
                    1_535L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                    duplicateCount = 1,
                )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_duplicate_candidate WHERE subject_source_id='source-91' AND kind='EXACT_BUSINESS_TUPLE'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_duplicate_status_history WHERE candidate_id='duplicate-candidate-91-0' AND status='DEFERRED'",
                ),
            )
            // The orchestrator writes the session row with the default-selected predicate; seed the
            // authoritative unselected fact and assert the read projection exposes it.
            driver.execute(
                null,
                "INSERT INTO import_session(ledger_id,input_ref,format_id,session_origin,expected_record_count,created_at) " +
                    "VALUES ('${ledgerId.value}','$inputRef','wechat-xlsx','live_intake',2,'2026-11-30T10:00:00+08:00')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_session_item(ledger_id,input_ref,record_ordinal,intake_request_id,source_id,intake_disposition,selected) " +
                    "VALUES ('${ledgerId.value}','$inputRef',91,'req-dup-second-intake','source-91','intaken',0)",
                0,
            )
            val detail = assertNotNull(readPort.loadImportCandidateDetail(ledgerId, duplicateSubject))
            assertEquals(ImportDuplicateStatus.DEFERRED, detail.row.duplicateStatus)
            assertEquals(false, detail.row.sessionDefaultSelected)
            assertEquals(
                ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL),
                detail.refundRouting,
            )

            // A confirmed duplicate blocks the re-imported row's confirmation with zero formal
            // effect (the fallback route may be appended, the confirm gate refuses it).
            val fallback =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        duplicateSubject,
                        detail.row.contentHash,
                        "req-dup-fallback",
                        kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                        category = incomeCategory,
                        fundingAccount = assetAccount,
                        reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                    ),
                )
            val duplicateSnapshot =
                database.ledgerQueries
                    .selectDuplicateCandidate(ledgerId.value, "duplicate-candidate-91-0")
                    .executeAsOne()
            val review =
                ReviewImportDuplicateCandidate(spine).execute(
                    ImportDuplicateReviewRequest(
                        identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-dup-review")),
                        candidateId = ImportDuplicateCandidateId("duplicate-candidate-91-0"),
                        expectedComparisonFingerprint = duplicateSnapshot.comparison_fingerprint,
                        decision = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                        reasonToken = "confirmed_duplicate",
                        reviewedAt = "2026-12-03T00:00:00Z",
                        reviewerReference = "synthetic-review",
                        generatedAt = "2026-12-03T00:00:00Z",
                        reviewId = ImportDuplicateReviewId("review-dup-91"),
                        historyId = ImportStatusHistoryId("review-history-dup-91"),
                    ),
                )
            assertIs<ImportDuplicateReviewResult.Accepted>(review)
            val blocked =
                confirm(
                    spine,
                    catalog,
                    duplicateSubject,
                    detail.row.contentHash,
                    "req-dup-confirm",
                    fallback.sequence,
                    category = incomeCategory,
                    formalFactory = OrdinaryFlowFormalFactory(catalog),
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(blocked)
            assertEquals("SPINE_DUPLICATE_NOT_CONFIRMABLE", blocked.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-dup-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-dup-confirm'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun anInactiveCurrentAccountRejectsOrdinaryAndFallbackAppends() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            setCurrentAssetActive(driver, 0)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (ordinaryCandidate, ordinaryHash) =
                intakePendingOrdinary(spine, "req-adm-ord-intake", 300, 1_000L)
            val ordinaryRoute =
                route(
                    routes,
                    ordinaryCandidate,
                    ordinaryHash,
                    "req-adm-ord-route",
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    category = expenseCategory,
                    fundingAccount = assetAccount,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(ordinaryRoute)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", ordinaryRoute.diagnostic.code)
            assertEquals(
                0L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE candidate_id='${ordinaryCandidate.value}'",
                ),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-ord-route'"))

            // A proven wallet row with no persisted account is refused as well (no snapshot or
            // empty-catalog permission).
            seedSessionHeader(
                driver,
                inputRef,
                300,
                "req-adm-ord-intake",
                ImportFormatCapabilities.WECHAT_XLSX.identifier.value,
            )
            val knownWalletMissingAccount =
                route(
                    routes,
                    ordinaryCandidate,
                    ordinaryHash,
                    "req-adm-ord-missing",
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    category = expenseCategory,
                    fundingAccount = AccountId("account-adm-missing"),
                )
            assertIs<ImportRouteRevisionResult.Rejected>(knownWalletMissingAccount)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", knownWalletMissingAccount.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-ord-missing'"))

            val (fallbackCandidate, fallbackHash) =
                intake(
                    spine,
                    "req-adm-fb-intake",
                    301,
                    1_535L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                    sourceInputRef = "pick-adm-fb",
                )
            val fallbackRoute =
                route(
                    routes,
                    fallbackCandidate,
                    fallbackHash,
                    "req-adm-fb-route",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                    reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(fallbackRoute)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", fallbackRoute.diagnostic.code)
            assertEquals(
                0L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE candidate_id='${fallbackCandidate.value}'",
                ),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-fb-route'"))

            // The fallback never uses the headerless/missing-catalog compatibility arm: even with
            // the catalog active, an account without a persisted row is refused.
            setCurrentAssetActive(driver, 1)
            val missingAccountFallback =
                route(
                    routes,
                    fallbackCandidate,
                    fallbackHash,
                    "req-adm-fb-missing",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = AccountId("account-adm-missing"),
                    reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                )
            assertIs<ImportRouteRevisionResult.Rejected>(missingAccountFallback)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", missingAccountFallback.diagnostic.code)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-fb-missing'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun aSavedOrdinaryRouteIsRecheckedAgainstTheCurrentCatalogAtConfirmation() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val routes = SqlDelightImportRouteStore(database)

            val (candidate, hash) = intakePendingOrdinary(spine, "req-adm-save-intake", 302, 1_000L)
            val routeAccepted =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        candidate,
                        hash,
                        "req-adm-save-route",
                        kind = ImportRouteKind.ORDINARY_EXPENSE,
                        category = expenseCategory,
                        fundingAccount = assetAccount,
                    ),
                )
            // The injected catalog snapshot stays active; the persisted row is what changed.
            setCurrentAssetActive(driver, 0)
            val statusBefore = queryCount(driver, "SELECT count(*) FROM import_candidate_status_history")
            val ledgerBefore = queryCount(driver, "SELECT count(*) FROM ledger_transaction")
            val deniedSpy = CountingFormalFactory(OrdinaryFlowFormalFactory(catalog))
            val deniedIds = CountingIdSource("req-adm-save-confirm")
            val denied =
                confirm(
                    spine,
                    catalog,
                    candidate,
                    hash,
                    "req-adm-save-confirm",
                    routeAccepted.sequence,
                    formalFactory = deniedSpy,
                    idSource = deniedIds,
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(denied)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", denied.diagnostic.code)
            assertEquals(0, deniedSpy.calls)
            assertEquals(0, deniedIds.calls)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-adm-save-confirm'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation WHERE request_id='req-adm-save-confirm'"))
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_decision_snapshot WHERE request_id='req-adm-save-confirm'"),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-save-confirm'"))
            assertEquals(statusBefore, queryCount(driver, "SELECT count(*) FROM import_candidate_status_history"))
            assertEquals(ledgerBefore, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))

            // The rejected request stayed reusable: re-enabling the current account completes it.
            setCurrentAssetActive(driver, 1)
            val retrySpy = CountingFormalFactory(OrdinaryFlowFormalFactory(catalog))
            val retryIds = CountingIdSource("req-adm-save-confirm")
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(
                    spine,
                    catalog,
                    candidate,
                    hash,
                    "req-adm-save-confirm",
                    routeAccepted.sequence,
                    formalFactory = retrySpy,
                    idSource = retryIds,
                ),
            )
            assertEquals(1, retrySpy.calls)
            assertEquals(1, retryIds.calls)

            // Equivalent replay resolves before the admission gate even after a second deactivation.
            setCurrentAssetActive(driver, 0)
            val replaySpy = CountingFormalFactory(OrdinaryFlowFormalFactory(catalog))
            val replayIds = CountingIdSource("req-adm-save-confirm")
            val replay =
                confirm(
                    spine,
                    catalog,
                    candidate,
                    hash,
                    "req-adm-save-confirm",
                    routeAccepted.sequence,
                    formalFactory = replaySpy,
                    idSource = replayIds,
                )
            assertIs<ImportCandidateDecisionResult.NoChange>(replay)
            assertEquals(0, replaySpy.calls)
            assertEquals(0, replayIds.calls)

            // The explicit fallback repeats the same recheck: a saved route is refused when the
            // current account was deactivated, and the rejected request stays reusable.
            setCurrentAssetActive(driver, 1)
            val (fallbackCandidate, fallbackHash) =
                intake(
                    spine,
                    "req-adm-fb2-intake",
                    308,
                    1_535L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_INCOMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                    sourceInputRef = "pick-adm-fb2",
                )
            val fallbackRoute =
                assertIs<ImportRouteRevisionResult.Accepted>(
                    route(
                        routes,
                        fallbackCandidate,
                        fallbackHash,
                        "req-adm-fb2-route",
                        kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                        category = incomeCategory,
                        fundingAccount = assetAccount,
                        reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
                    ),
                )
            setCurrentAssetActive(driver, 0)
            val fallbackDeniedSpy = CountingFormalFactory(OrdinaryFlowFormalFactory(catalog))
            val fallbackDeniedIds = CountingIdSource("req-adm-fb2-confirm")
            val fallbackDenied =
                confirm(
                    spine,
                    catalog,
                    fallbackCandidate,
                    fallbackHash,
                    "req-adm-fb2-confirm",
                    fallbackRoute.sequence,
                    category = incomeCategory,
                    formalFactory = fallbackDeniedSpy,
                    idSource = fallbackDeniedIds,
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(fallbackDenied)
            assertEquals("SPINE_ROUTE_NOT_AUTHORIZED", fallbackDenied.diagnostic.code)
            assertEquals(0, fallbackDeniedSpy.calls)
            assertEquals(0, fallbackDeniedIds.calls)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-fb2-confirm'"))
            setCurrentAssetActive(driver, 1)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(
                    spine,
                    catalog,
                    fallbackCandidate,
                    fallbackHash,
                    "req-adm-fb2-confirm",
                    fallbackRoute.sequence,
                    category = incomeCategory,
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun noRouteWechatAndAlipayOrdinaryRowsRequireACurrentlyActiveAsset() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            val spine = SqlDelightImportSpineStore(database, driver)

            val (wechatCandidate, wechatHash) =
                intakePendingOrdinary(spine, "req-adm-wx-intake", 303, 1_000L, sourceInputRef = "pick-adm-wx")
            seedSessionHeader(
                driver,
                "pick-adm-wx",
                303,
                "req-adm-wx-intake",
                ImportFormatCapabilities.WECHAT_XLSX.identifier.value,
            )
            setCurrentAssetActive(driver, 0)
            val wechatDeniedIds = CountingIdSource("req-adm-wx-denied")
            val wechatDenied =
                confirm(spine, catalog, wechatCandidate, wechatHash, "req-adm-wx-denied", null, idSource = wechatDeniedIds)
            assertIs<ImportCandidateDecisionResult.Rejected>(wechatDenied)
            assertEquals("SPINE_REFERENCE_INTEGRITY_VIOLATION", wechatDenied.diagnostic.code)
            assertEquals(0, wechatDeniedIds.calls)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-req-adm-wx-denied'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-wx-denied'"))
            setCurrentAssetActive(driver, 1)
            val wechatOkIds = CountingIdSource("req-adm-wx-ok")
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, wechatCandidate, wechatHash, "req-adm-wx-ok", null, idSource = wechatOkIds),
            )
            assertEquals(1, wechatOkIds.calls)

            val (alipayCandidate, alipayHash) =
                intakePendingOrdinary(spine, "req-adm-ali-intake", 304, 2_345L, sourceInputRef = "pick-adm-ali")
            seedSessionHeader(
                driver,
                "pick-adm-ali",
                304,
                "req-adm-ali-intake",
                ImportFormatCapabilities.ALIPAY_CSV.identifier.value,
            )
            setCurrentAssetActive(driver, 0)
            val alipayDeniedIds = CountingIdSource("req-adm-ali-denied")
            val alipayDenied =
                confirm(spine, catalog, alipayCandidate, alipayHash, "req-adm-ali-denied", null, idSource = alipayDeniedIds)
            assertIs<ImportCandidateDecisionResult.Rejected>(alipayDenied)
            assertEquals("SPINE_REFERENCE_INTEGRITY_VIOLATION", alipayDenied.diagnostic.code)
            assertEquals(0, alipayDeniedIds.calls)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-adm-ali-denied'"))
            setCurrentAssetActive(driver, 1)
            val alipayOkIds = CountingIdSource("req-adm-ali-ok")
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, alipayCandidate, alipayHash, "req-adm-ali-ok", null, idSource = alipayOkIds),
            )
            assertEquals(1, alipayOkIds.calls)
        } finally {
            driver.close()
        }
    }

    @Test
    fun bankAndSelfEntryFormatsKeepTheirLegacyAdmission() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val catalog = catalog()
            seedCatalogRows(driver)
            setCurrentAssetActive(driver, 0)
            val spine = SqlDelightImportSpineStore(database, driver)

            data class LegacyFormatRow(
                val ordinal: Int,
                val inputRef: String,
                val format: String,
                val amountMinor: Long,
                val statusToken: String,
            )

            val rows =
                listOf(
                    LegacyFormatRow(305, "pick-adm-cmb", ImportFormatCapabilities.CMB_CSV.identifier.value, 1_000L, "已转账"),
                    LegacyFormatRow(306, "pick-adm-ccb", ImportFormatCapabilities.CCB_XLS.identifier.value, 1_100L, "资金已到账"),
                    LegacyFormatRow(307, "pick-adm-self", ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier.value, 1_200L, "settled"),
                )
            rows.forEach { row ->
                val (candidate, hash) =
                    intake(
                        spine,
                        "req-adm-${row.ordinal}-intake",
                        row.ordinal,
                        row.amountMinor,
                        ImportRecordKind.ORDINARY_FLOW_SOURCE,
                        ImportCompleteness.VALID_COMPLETE,
                        statusToken = row.statusToken,
                        fundingRuleId = IMPORT_FUNDING_RULE_LEGACY_SETTLED,
                        sourceInputRef = row.inputRef,
                    )
                seedSessionHeader(
                    driver,
                    row.inputRef,
                    row.ordinal,
                    "req-adm-${row.ordinal}-intake",
                    row.format,
                )
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(
                        spine,
                        catalog,
                        candidate,
                        hash,
                        "req-adm-${row.ordinal}-confirm",
                        null,
                    ),
                )
            }
        } finally {
            driver.close()
        }
    }

    // =====================================================================================
    // D-372 batch 4 route replacement vectors (single integration block).
    //
    // The batch-3 capacity owner (`SqlDelightEffectiveRefunds`) and the public exact-scale
    // helper (`normalizeImportSourceMinorForCapacity`) are merge prerequisites, not part of the
    // batch-4 branch; these vectors compile only once that frozen slice has landed. They exercise
    // the real generated schema on an in-memory SQLite database: the positive one-way
    // conversions (ordinary expense and ordinary income -> transfer, fallback -> linked refund),
    // the frozen-version semantics, the kind pair, the appended route revision, the
    // command/receipt binding, replay, CAS/source/hash/ID guards, the refund dependency and
    // capacity guards, the server-side session-format gate (wechat-xlsx/alipay-csv accepted;
    // pre-session, CMB and CCB refused) and the preserved occurred/effective/statistics/note
    // values of the appended version.
    // =====================================================================================

    private val secondAssetAccount = AccountId("account-asset-b")

    /** The ordinary catalog plus one more self-owned real asset account for transfer targets. */
    private fun replacementCatalog(): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        listOf(
                            Account(assetAccount, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(secondAssetAccount, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(AccountId("expense-account-food"), ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                            Account(AccountId("income-account-salary"), ledgerId, AccountKind.INCOME, cny, ownedByUser = false, realAccount = false),
                        ),
                    categories =
                        listOf(
                            Category(CategoryId("category-primary-food"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.EXPENSE),
                            Category(expenseCategory, ledgerId, parentId = CategoryId("category-primary-food"), postingAccountId = AccountId("expense-account-food"), active = true, kind = CategoryKind.EXPENSE),
                            Category(CategoryId("category-primary-salary"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.INCOME),
                            Category(incomeCategory, ledgerId, parentId = CategoryId("category-primary-salary"), postingAccountId = AccountId("income-account-salary"), active = true, kind = CategoryKind.INCOME),
                        ),
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("catalog failure: ${result.violation}")
        }

    /**
     * Catalog authority rows the refund-original read joins (`selectManualRefundableOriginal`):
     * one CNY expense account with exactly one active secondary category, so the structural
     * refundability conditions are met by the database, not by the Kotlin object.
     */
    private fun seedRefundCatalogAuthority(driver: JdbcSqliteDriver) {
        val ledger = ledgerId.value
        listOf(
            "INSERT INTO catalog_version VALUES ('$ledger', 1)",
            "INSERT INTO catalog_account VALUES ('$ledger','account-asset-a','asset a','ASSET','CNY',2,1,1,NULL,0,1)",
            "INSERT INTO catalog_account VALUES ('$ledger','account-asset-b','asset b','ASSET','CNY',2,1,1,NULL,0,1)",
            "INSERT INTO catalog_account VALUES ('$ledger','expense-account-food','food','EXPENSE','CNY',2,0,0,NULL,0,1)",
            "INSERT INTO catalog_account VALUES ('$ledger','income-account-salary','salary','INCOME','CNY',2,0,0,NULL,0,1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-primary-food','EXPENSE',NULL,NULL,1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-food','EXPENSE','category-primary-food','expense-account-food',1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-primary-salary','INCOME',NULL,NULL,1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-salary','INCOME','category-primary-salary','income-account-salary',1)",
        ).forEach { driver.execute(null, it, 0) }
    }

    /**
     * The ledger-scoped session that proves a trusted D-372 provider format. A route replacement
     * refuses a source whose session is missing (pre-v39/unverified) or whose format is not the
     * approved `wechat-xlsx` / `alipay-csv`, so the test fixture never relies on the UI scope.
     * [sessionInputRef] lets a vector place a second, unrelated session next to the real one.
     */
    private fun seedImportSessionHeader(
        driver: JdbcSqliteDriver,
        formatId: String,
        expectedRecordCount: Int,
        sessionInputRef: String = inputRef,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, created_at) " +
                "VALUES ('${ledgerId.value}','$sessionInputRef','$formatId','live_intake',$expectedRecordCount,'2026-11-30T10:00:00+08:00')",
            0,
        )
    }

    private fun seedImportSessionItem(
        driver: JdbcSqliteDriver,
        intakeRequestId: String,
        ordinal: Int,
        sourceId: String,
        sessionInputRef: String = inputRef,
    ) {
        driver.execute(
            null,
            "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, intake_disposition, selected) " +
                "VALUES ('${ledgerId.value}','$sessionInputRef',$ordinal,'$intakeRequestId','$sourceId','intaken',1)",
            0,
        )
    }

    private fun updateImportSessionFormat(
        driver: JdbcSqliteDriver,
        formatId: String,
    ) {
        driver.execute(
            null,
            "UPDATE import_session SET format_id='$formatId' WHERE ledger_id='${ledgerId.value}' AND input_ref='$inputRef'",
            0,
        )
    }

    private fun replaceConfirmedImport(
        store: SqlDelightImportRouteReplacementStore,
        candidateId: com.unifiedledger.application.ImportCandidateId,
        contentHash: String,
        requestId: String,
        target: ImportRouteReplacementTarget,
        expectedLatestRouteSequence: Int,
        expectedCurrentVersionId: String,
        versionId: String = "version-$requestId",
        postingSetId: String = "posting-set-$requestId",
        postingIdCount: Int = 2,
        createdAt: String = "2026-12-01T09:31:00+08:00",
    ): Pair<ImportRouteReplacementResult, Int> {
        var allocations = 0
        val result =
            ReplaceConfirmedImportRoute(store).execute(
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                    candidateId = candidateId,
                    expectedContentHash = contentHash,
                    expectedLatestRouteSequence = expectedLatestRouteSequence,
                    expectedCurrentVersionId = TransactionVersionId(expectedCurrentVersionId),
                    target = target,
                    createdAt = createdAt,
                ),
            ) {
                allocations += 1
                ImportRouteReplacementIds(
                    versionId = TransactionVersionId(versionId),
                    postingSetId = PostingSetId(postingSetId),
                    postingIds = (0 until postingIdCount).map { index -> PostingId("$postingSetId-posting-$index") },
                )
            }
        return result to allocations
    }

    /**
     * A typed rejection must leave no trace of the attempt: the request claim, every command row
     * (request/item/item-result/receipt), any appended route revision or formal version, and any
     * posting set/posting row are all gone after the rollback. [expectedPostingSets] and
     * [expectedPostings] are the two-leg baseline of the fixture observed immediately before the
     * attempt (1 set / 2 postings for one confirmed ordinary row, 2 sets / 4 postings for the
     * original + refund pair), so a rejected replacement can never leak a half-written posting set
     * without also renaming the baseline.
     */
    private fun assertRejectedRouteReplacementLeftNothing(
        driver: JdbcSqliteDriver,
        requestId: String,
        transactionId: String,
        expectedKind: String,
        expectedPostingSets: Long = 1L,
        expectedPostings: Long = 2L,
    ) {
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='$requestId'"),
            "a rejected admission rolls the request claim back",
        )
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_command_request WHERE request_id='$requestId'"),
            "no command request row survives the rollback",
        )
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_command_item WHERE request_id='$requestId'"),
            "no frozen command item survives the rollback",
        )
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_command_item_result WHERE request_id='$requestId'"),
            "no item result survives the rollback",
        )
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_command_receipt WHERE request_id='$requestId'"),
            "no command receipt survives the rollback",
        )
        assertEquals(
            1L,
            queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
            "the target transaction still has only its initial version",
        )
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision WHERE request_id='$requestId'"),
            "no route revision is appended",
        )
        assertEquals(
            1L,
            queryCount(
                driver,
                "SELECT count(*) FROM ledger_transaction WHERE transaction_id='$transactionId' AND kind='$expectedKind'",
            ),
            "the kind pair is untouched",
        )
        assertEquals(
            expectedPostingSets,
            queryCount(driver, "SELECT count(*) FROM posting_set"),
            "no replacement posting set survives the rollback",
        )
        assertEquals(
            expectedPostings,
            queryCount(driver, "SELECT count(*) FROM posting"),
            "the two-leg posting baseline is unchanged",
        )
    }

    @Test
    fun anOrdinaryExpenseBecomesACompleteOwnTransferOnTheSameTransaction() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            // The confirm admission reads the persisted catalog inside the claim transaction, so
            // the DB half must carry the same accounts/categories as [catalog].
            seedCatalogRows(driver)

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-r1", 0, 1_234L)
            seedImportSessionHeader(driver, "wechat-xlsx", 1)
            seedImportSessionItem(driver, "req-intake-r1", 0, "source-0")
            val confirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, candidateId, contentHash, "req-confirm-r1", null),
                )
            val transactionId = confirmed.receipt.transactionId!!.value
            val currentVersionId = "$transactionId-v1"
            assertEquals("tx-req-confirm-r1", transactionId)

            // All preconditions pass, so the caller's ID source is consulted; the posting-count
            // guard then rejects before any version is appended and the whole claim rolls back.
            val (badIds, badAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-r1-bad-ids",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    postingIdCount = 1,
                )
            val badIdsRejection = assertIs<ImportRouteReplacementResult.Rejected>(badIds)
            assertEquals("SPINE_ROUTE_REPLACEMENT_CONSTRAINT_VIOLATION", badIdsRejection.diagnostic.code)
            assertEquals("POSTING_ID_COUNT", badIdsRejection.detailCode)
            assertEquals(1, badAllocations)
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-replace-r1-bad-ids'"),
                "a rejected replacement leaves the request id reusable",
            )

            // The user picks the direction-matched pair wrongly: the existing asset leg must stay
            // the FROM leg of an outbound row.
            val (wrongLeg, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-r1-wrong-leg",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(secondAssetAccount, assetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongLegRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongLeg)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", wrongLegRejection.diagnostic.code)
            assertEquals("DIRECTION_LEG_MISMATCH", wrongLegRejection.detailCode)

            val (first, allocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-r1",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-r1-v2",
                )
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(first).receipt
            assertEquals(1, allocations)
            val frozen =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-replace-r1")),
                    candidateId = candidateId,
                    expectedContentHash = contentHash,
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = TransactionVersionId(currentVersionId),
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    createdAt = "2026-12-01T09:31:00+08:00",
                )
            val statusReader = SqlDelightImportRouteReplacementCommitStatusAdapter(database)
            val resolver = ResolveImportRouteReplacementCommitStatus(statusReader)

            fun withKey(key: String) = frozen.copy(identity = ImportRequestIdentity(ledgerId, ImportRequestId(key)))
            driver.execute(
                null,
                "INSERT INTO import_command_request(ledger_id,request_id,kind,scope_id,request_fingerprint,created_at) " +
                    "VALUES ('$ledger','other-command','session_confirm','session','snapshot','2026-12-01')," +
                    "('$ledger','missing-binding','route_replace','candidate','snapshot','2026-12-01')",
                0,
            )
            val changesBeforeLookup = queryCount(driver, "SELECT total_changes()")
            assertEquals(ImportRouteReplacementCommitResolution.Absent, resolver.resolve(withKey("unused-command")))
            assertEquals(ImportRouteReplacementCommitResolution.SnapshotConflict, resolver.resolve(withKey("other-command")))
            assertEquals(ImportRouteReplacementCommitResolution.SnapshotConflict, resolver.resolve(withKey("missing-binding")))
            assertEquals(ImportRouteReplacementCommitResolution.MatchingReceipt(receipt), resolver.resolve(frozen))
            assertEquals(
                ImportRouteReplacementCommitResolution.SnapshotConflict,
                resolver.resolve(frozen.copy(expectedContentHash = "other")),
            )
            val binding = assertNotNull(statusReader.find(ledgerId, frozen.identity.requestId)?.binding)
            assertFalse(importRouteReplacementBindingIsEquivalent(frozen, binding.copy(transactionId = null, createdTransactionId = null)))
            assertEquals(changesBeforeLookup, queryCount(driver, "SELECT total_changes()"))
            assertEquals(transactionId, receipt.transactionId.value, "the replacement keeps the same transaction id")
            assertEquals("$transactionId-v2", receipt.versionId.value)
            assertEquals(1, receipt.routeSequence)
            assertEquals("account_transfer", receipt.routeKindStorage)

            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
                "one appended version, the original version stays readable",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM transaction_version AS v2 JOIN transaction_version AS v1 ON v1.version_id='$currentVersionId' " +
                        "WHERE v2.version_id='$transactionId-v2' AND v2.version_number=2 " +
                        "AND v2.occurred_at=v1.occurred_at AND v2.effective_at=v1.effective_at " +
                        "AND v2.statistics_at=v1.statistics_at AND v2.note IS v1.note",
                ),
                "occurred/effective/statistics/note are copied; a replacement authorizes no field edit",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction_current_version " +
                        "WHERE transaction_id='$transactionId' AND current_version_id='$transactionId-v2'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='$transactionId' " +
                        "AND kind='ACCOUNT_TRANSFER' AND canonical_kind IS NULL",
                ),
                "the kind pair follows the insertTransaction mapping",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-r1-v2' " +
                        "AND account_id='${assetAccount.value}' AND amount_minor=-1234 AND currency_code='CNY' AND currency_precision=2",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-r1-v2' " +
                        "AND account_id='${secondAssetAccount.value}' AND amount_minor=1234 AND currency_code='CNY' AND currency_precision=2",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE ledger_id='$ledger' " +
                        "AND candidate_id='${candidateId.value}' AND sequence=1 AND previous_sequence IS NULL " +
                        "AND request_id='req-replace-r1' AND route_kind='account_transfer' " +
                        "AND category_id IS NULL AND funding_account_id IS NULL " +
                        "AND from_account_id='${assetAccount.value}' AND to_account_id='${secondAssetAccount.value}' " +
                        "AND original_transaction_id IS NULL",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_command_request WHERE ledger_id='$ledger' AND request_id='req-replace-r1' " +
                        "AND kind='route_replace' AND scope_id='${candidateId.value}'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_command_item WHERE request_id='req-replace-r1' AND item_index=0 " +
                        "AND candidate_id='${candidateId.value}' AND transaction_id='$transactionId' " +
                        "AND expected_route_sequence=0 AND expected_current_version_id='$currentVersionId'",
                ),
            )
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM import_command_receipt WHERE request_id='req-replace-r1' AND outcome='accepted'"),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_command_item_result WHERE request_id='req-replace-r1' " +
                        "AND result_kind='accepted' AND transaction_id='$transactionId'",
                ),
            )
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-replace-r1' AND operation='confirm_candidate'"),
            )
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"), "no second transaction is created")

            // Full-snapshot replay: the same request returns the first version and route, and writes
            // nothing. Allocations are not consulted on the replay path.
            val (replay, replayAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-r1",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-r1-v2",
                )
            val replayed = assertIs<ImportRouteReplacementResult.NoChange>(replay)
            assertEquals(0, replayAllocations)
            assertEquals(receipt.versionId, replayed.receipt.versionId)
            assertEquals(1, replayed.receipt.routeSequence)
            assertEquals(2L, queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"))

            // A fresh request id cannot retry the same intent: the appended revision is not a
            // confirmation, so the confirmation's authorized route no longer equals the latest.
            val (retry, retryAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-r1-retry",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$transactionId-v2",
                )
            val retryRejection = assertIs<ImportRouteReplacementResult.Rejected>(retry)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", retryRejection.diagnostic.code)
            assertEquals("LATEST_ROUTE_NOT_CONFIRMED", retryRejection.detailCode)
            assertEquals(0, retryAllocations)
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-replace-r1-retry'"),
            )

            // A stale expected current version is the CAS guard: zero writes, claim rolled back.
            val (staleCas, staleAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-r1-stale-cas",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = currentVersionId,
                )
            val staleRejection = assertIs<ImportRouteReplacementResult.Rejected>(staleCas)
            assertEquals("SPINE_ROUTE_REPLACEMENT_STALE_CURRENT_VERSION", staleRejection.diagnostic.code)
            assertEquals(0, staleAllocations)
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-replace-r1-stale-cas'"),
            )

            // The source hash is frozen: a different hash never reaches allocation.
            val (wrongHash, wrongHashAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    "sha256:not-the-source-hash",
                    "req-replace-r1-hash",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongHashRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongHash)
            assertEquals("SPINE_STALE_FINGERPRINT", wrongHashRejection.diagnostic.code)
            assertEquals(0, wrongHashAllocations)
        } finally {
            driver.close()
        }
    }

    @Test
    fun anOrdinaryIncomeBecomesACompleteOwnTransferOnTheSameTransaction() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            seedCatalogRows(driver)

            val (candidateId, contentHash) =
                intake(
                    spine,
                    "req-intake-i1",
                    0,
                    4_321L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_COMPLETE,
                    direction = "in",
                )
            seedImportSessionHeader(driver, "alipay-csv", 1)
            seedImportSessionItem(driver, "req-intake-i1", 0, "source-0")
            val confirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, candidateId, contentHash, "req-confirm-i1", null, category = incomeCategory),
                )
            val transactionId = confirmed.receipt.transactionId!!.value
            val currentVersionId = "$transactionId-v1"

            // Inbound row: the existing asset leg is the TO leg, so naming it as FROM is the
            // mirrored direction contradiction the writer must refuse.
            val (wrongLeg, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-i1-wrong-leg",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongLegRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongLeg)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", wrongLegRejection.diagnostic.code)
            assertEquals("DIRECTION_LEG_MISMATCH", wrongLegRejection.detailCode)

            val (first, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-i1",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(secondAssetAccount, assetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-i1-v2",
                )
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(first).receipt
            assertEquals(transactionId, receipt.transactionId.value, "the income replacement keeps the same transaction id")
            assertEquals("$transactionId-v2", receipt.versionId.value)
            assertEquals(1, receipt.routeSequence)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='$transactionId' " +
                        "AND kind='ACCOUNT_TRANSFER' AND canonical_kind IS NULL",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-i1-v2' " +
                        "AND account_id='${secondAssetAccount.value}' AND amount_minor=-4321",
                ),
                "the new source leg is negative in the income's direction",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-i1-v2' " +
                        "AND account_id='${assetAccount.value}' AND amount_minor=4321",
                ),
                "the existing inbound asset leg stays the positive TO leg",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM transaction_version AS v2 JOIN transaction_version AS v1 " +
                        "ON v1.version_id='$currentVersionId' WHERE v2.version_id='$transactionId-v2' " +
                        "AND v2.version_number=2 AND v2.occurred_at=v1.occurred_at AND v2.effective_at=v1.effective_at " +
                        "AND v2.statistics_at=v1.statistics_at AND v2.note IS v1.note",
                ),
                "occurred/effective/statistics/note are preserved on the income replacement too",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE ledger_id='$ledger' " +
                        "AND candidate_id='${candidateId.value}' AND sequence=1 AND request_id='req-replace-i1' " +
                        "AND route_kind='account_transfer' AND from_account_id='${secondAssetAccount.value}' " +
                        "AND to_account_id='${assetAccount.value}'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun aRefundFallbackIncomeBecomesALinkedRefundReceiptOnTheSameTransaction() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            seedRefundCatalogAuthority(driver)

            // One effective original EXPENSE the user may pick: a normal settled import row.
            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-intake-orig", 0, 10_000L)
            val originalConfirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, originalCandidate, originalHash, "req-confirm-orig", null),
                )
            val originalTransactionId = originalConfirmed.receipt.transactionId!!.value
            assertEquals("tx-req-confirm-orig", originalTransactionId)

            // One fallback refund income: an inbound ordinary row explicitly confirmed through the
            // `refund_fallback_income` route (the only source this replacement accepts).
            val (fallbackCandidate, fallbackHash) =
                intake(
                    spine,
                    "req-intake-fb",
                    1,
                    3_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_COMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            assertIs<ImportRouteRevisionResult.Accepted>(
                route(
                    SqlDelightImportRouteStore(database),
                    fallbackCandidate,
                    fallbackHash,
                    "req-route-fb",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                ),
            )
            val fallbackConfirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, fallbackCandidate, fallbackHash, "req-confirm-fb", 1, category = incomeCategory),
                )
            val refundTransactionId = fallbackConfirmed.receipt.transactionId!!.value
            assertEquals("tx-req-confirm-fb", refundTransactionId)

            // The ledger-scoped session proves the approved provider format for both sources; the
            // oversized third row joins the same synthetic session below.
            seedImportSessionHeader(driver, "alipay-csv", 3)
            seedImportSessionItem(driver, "req-intake-orig", 0, "source-0")
            seedImportSessionItem(driver, "req-intake-fb", 1, "source-1")

            // Guards run before the successful replacement, while the fallback income is still the
            // confirmation-authorized route shape.
            // An original that does not exist is refused as invalid, not silently relinked.
            val (missingOriginal, _) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-refund-missing",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId("tx-does-not-exist"), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                )
            val missingRejection = assertIs<ImportRouteReplacementResult.Rejected>(missingOriginal)
            assertEquals("SPINE_ROUTE_REPLACEMENT_ORIGINAL_INVALID", missingRejection.diagnostic.code)

            // Route staleness: the caller names route 0 while the confirmation authorized 1.
            val (staleRoute, _) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-refund-stale-route",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                )
            val staleRejection = assertIs<ImportRouteReplacementResult.Rejected>(staleRoute)
            assertEquals("SPINE_ROUTE_REPLACEMENT_ROUTE_STALE", staleRejection.diagnostic.code)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$refundTransactionId'"))

            val (first, _) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-refund",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                    versionId = "$refundTransactionId-v2",
                    postingSetId = "posting-set-refund-v2",
                )
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(first).receipt
            assertEquals(refundTransactionId, receipt.transactionId.value)
            assertEquals(2, receipt.routeSequence)
            assertEquals("refund_receipt", receipt.routeKindStorage)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='$refundTransactionId' " +
                        "AND kind='EXPENSE' AND canonical_kind='REFUND_RECEIPT'",
                ),
                "the refund kind pair is written through the insertTransaction mapping",
            )
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$refundTransactionId'"),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM transaction_version AS v2 JOIN transaction_version AS v1 " +
                        "ON v1.version_id='$refundTransactionId-v1' WHERE v2.version_id='$refundTransactionId-v2' " +
                        "AND v2.version_number=2 AND v2.occurred_at=v1.occurred_at AND v2.effective_at=v1.effective_at " +
                        "AND v2.statistics_at=v1.statistics_at AND v2.note IS v1.note",
                ),
                "the source amount/occurredAt/effectiveAt/statisticsAt/note are preserved",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-refund-v2' " +
                        "AND account_id='${assetAccount.value}' AND amount_minor=3000",
                ),
                "the arrival asset leg keeps its amount and account",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-refund-v2' " +
                        "AND account_id='expense-account-food' AND amount_minor=-3000",
                ),
                "the inherited second-level category supplies the negative expense leg",
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE ledger_id='$ledger' " +
                        "AND candidate_id='${fallbackCandidate.value}' AND sequence=2 AND previous_sequence=1 " +
                        "AND request_id='req-replace-refund' AND route_kind='refund_receipt' " +
                        "AND category_id IS NULL AND funding_account_id='${assetAccount.value}' " +
                        "AND from_account_id IS NULL AND to_account_id IS NULL " +
                        "AND original_transaction_id='$originalTransactionId'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_command_item WHERE request_id='req-replace-refund' " +
                        "AND transaction_id='$refundTransactionId' AND expected_route_sequence=1",
                ),
            )

            // The successful route_replace is the fourth product owner of the ONE effective-refund
            // relation: the unified read sees the link the real command wrote and its amount
            // occupies the original's capacity.
            val refunds = SqlDelightEffectiveRefunds(database)
            val linkedAfterReplacement =
                assertIs<EffectiveRefundLinksResult.Links>(
                    refunds.linkedRefunds(ledgerId, TransactionId(originalTransactionId)),
                ).links
            assertEquals(
                listOf(EffectiveRefundSource.ROUTE_REPLACEMENT to refundTransactionId),
                linkedAfterReplacement.map { it.source to it.refundTransactionId.value },
            )
            assertEquals(
                3_000L,
                assertIs<EffectiveRefundTotalResult.Total>(
                    refunds.refundedTotal(ledgerId, TransactionId(originalTransactionId), cny),
                ).refundedMinorUnits,
            )

            // Replay returns the first version/route.
            val (replay, _) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-refund",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                    versionId = "$refundTransactionId-v2",
                    postingSetId = "posting-set-refund-v2",
                )
            assertEquals(receipt.versionId, assertIs<ImportRouteReplacementResult.NoChange>(replay).receipt.versionId)

            // The replaced original now has an effective refund dependency: it can never become a
            // transfer. The ONE effective-refund read covers all four owners, so the replacement
            // link itself is what the guard sees.
            val (transferBlocked, _) =
                replaceConfirmedImport(
                    replacements,
                    originalCandidate,
                    originalHash,
                    "req-replace-orig-transfer",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = "$originalTransactionId-v1",
                )
            val blocked = assertIs<ImportRouteReplacementResult.Rejected>(transferBlocked)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", blocked.diagnostic.code)
            assertEquals("REFUND_DEPENDENCY", blocked.detailCode)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$originalTransactionId'"),
                "the guard writes nothing on the original",
            )

            // A second refund income larger than the original's structural cap is refused: capacity
            // is read through the shared effective-refund owner, never inferred from similarity.
            val (oversizedCandidate, oversizedHash) =
                intake(
                    spine,
                    "req-intake-fb2",
                    2,
                    12_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_COMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            seedImportSessionItem(driver, "req-intake-fb2", 2, "source-2")
            assertIs<ImportRouteRevisionResult.Accepted>(
                route(
                    SqlDelightImportRouteStore(database),
                    oversizedCandidate,
                    oversizedHash,
                    "req-route-fb2",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                ),
            )
            val oversizedConfirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, oversizedCandidate, oversizedHash, "req-confirm-fb2", 1, category = incomeCategory),
                )
            val oversizedTransactionId = oversizedConfirmed.receipt.transactionId!!.value
            val (oversized, _) =
                replaceConfirmedImport(
                    replacements,
                    oversizedCandidate,
                    oversizedHash,
                    "req-replace-refund2",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$oversizedTransactionId-v1",
                )
            val oversizedRejection = assertIs<ImportRouteReplacementResult.Rejected>(oversized)
            assertEquals("SPINE_ROUTE_REPLACEMENT_CAPACITY_EXCEEDED", oversizedRejection.diagnostic.code)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$oversizedTransactionId'"),
                "the capacity rejection appends no version",
            )
            assertEquals(
                0L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE request_id='req-replace-refund2'",
                ),
                "the capacity rejection appends no route revision",
            )

            // Logical void of the replacement refund releases its share end-to-end: the same
            // relation read drops it and the original's proven refunded total returns to zero.
            seedVoid(driver, refundTransactionId)
            assertEquals(
                0L,
                assertIs<EffectiveRefundTotalResult.Total>(
                    refunds.refundedTotal(ledgerId, TransactionId(originalTransactionId), cny),
                ).refundedMinorUnits,
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun theServerRefusesBankAndUntrustedSessionFormatsForRouteReplacement() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            // The V-2 catalog admission now reads the persisted rows inside the write transaction;
            // the session-format vectors below must fail on the format gate, not on a missing
            // catalog.
            seedCatalogRows(driver)

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-scope", 0, 2_000L)
            val confirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, candidateId, contentHash, "req-confirm-scope", null),
                )
            val transactionId = confirmed.receipt.transactionId!!.value
            val currentVersionId = "$transactionId-v1"

            // A pre-v39/unverified source has no trusted format: the server refuses it even though
            // the candidate is otherwise a perfect ordinary->transfer shape.
            val (unverified, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-scope-unverified",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val unverifiedRejection = assertIs<ImportRouteReplacementResult.Rejected>(unverified)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", unverifiedRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_UNVERIFIED", unverifiedRejection.detailCode)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
            )

            // CMB/CCB sessions carry their own format; the server must refuse them without the UI
            // ever offering the entry.
            seedImportSessionHeader(driver, "cmb-csv", 1)
            seedImportSessionItem(driver, "req-intake-scope", 0, "source-0")
            val (cmb, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-scope-cmb",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val cmbRejection = assertIs<ImportRouteReplacementResult.Rejected>(cmb)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", cmbRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_NOT_ALLOWED", cmbRejection.detailCode)

            updateImportSessionFormat(driver, "ccb-xls")
            val (ccb, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-scope-ccb",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val ccbRejection = assertIs<ImportRouteReplacementResult.Rejected>(ccb)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", ccbRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_NOT_ALLOWED", ccbRejection.detailCode)

            // The trusted format passes the same server gate; the two bank/intrusted attempts
            // above left zero residue and the request ids stay reusable.
            updateImportSessionFormat(driver, "wechat-xlsx")
            val (accepted, _) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-scope-ok",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-scope-v2",
                )
            assertIs<ImportRouteReplacementResult.Replaced>(accepted)
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
            )
        } finally {
            driver.close()
        }
    }

    /**
     * D-143 V-2: the route-replacement claim re-reads the current persisted catalog inside its own
     * write transaction. The confirmation's preview is not permission: a target or existing leg
     * that changed to inactive / wrong-kind / non-owned / non-real / missing after confirmation is
     * a typed rejection with zero allocated ids and zero formal writes, and the same request id
     * becomes usable again once the current catalog admits the shape.
     */
    @Test
    fun aTransferReplacementAdmitsBothEndsAgainstTheCatalogReadInsideTheClaim() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            seedCatalogRows(driver)

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-adm", 0, 2_500L)
            seedImportSessionHeader(driver, "wechat-xlsx", 1)
            seedImportSessionItem(driver, "req-intake-adm", 0, "source-0")
            val confirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, candidateId, contentHash, "req-confirm-adm", null),
                )
            val transactionId = confirmed.receipt.transactionId!!.value
            val currentVersionId = "$transactionId-v1"

            // 1) The chosen destination account is inactive in the CURRENT catalog even though the
            //    user's confirmation-time preview saw it active. The same request id is retried
            //    after the catalog admits it again, proving the rejection left it reusable.
            driver.execute(
                null,
                "UPDATE catalog_account SET active=0 WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )
            val (inactiveTarget, inactiveAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-inactive",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val inactiveRejection = assertIs<ImportRouteReplacementResult.Rejected>(inactiveTarget)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", inactiveRejection.diagnostic.code)
            assertEquals("PaymentAccountInactive", inactiveRejection.detailCode)
            assertEquals(0, inactiveAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-inactive", transactionId, "EXPENSE")
            driver.execute(
                null,
                "UPDATE catalog_account SET active=1 WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )

            // 2) The existing (direction-matched) leg itself became inactive. It is still detected
            //    as the owned real asset leg, and V-2 admission rejects it instead of writing.
            driver.execute(
                null,
                "UPDATE catalog_account SET active=0 WHERE ledger_id='$ledger' AND account_id='${assetAccount.value}'",
                0,
            )
            val (inactiveLeg, inactiveLegAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-inactive-leg",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val inactiveLegRejection = assertIs<ImportRouteReplacementResult.Rejected>(inactiveLeg)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", inactiveLegRejection.diagnostic.code)
            assertEquals("PaymentAccountInactive", inactiveLegRejection.detailCode)
            assertEquals(0, inactiveLegAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-inactive-leg", transactionId, "EXPENSE")
            driver.execute(
                null,
                "UPDATE catalog_account SET active=1 WHERE ledger_id='$ledger' AND account_id='${assetAccount.value}'",
                0,
            )

            // 3) A destination that does not exist in the current catalog at all.
            val (missingTarget, missingAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-missing",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, AccountId("account-asset-missing")),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val missingRejection = assertIs<ImportRouteReplacementResult.Rejected>(missingTarget)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", missingRejection.diagnostic.code)
            assertEquals("PaymentAccountNotFound", missingRejection.detailCode)
            assertEquals(0, missingAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-missing", transactionId, "EXPENSE")

            // 4) Wrong kind in the current catalog: a LIABILITY row is not a transfer endpoint.
            driver.execute(
                null,
                "UPDATE catalog_account SET kind='LIABILITY' WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )
            val (wrongKind, wrongKindAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-wrong-kind",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongKindRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongKind)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", wrongKindRejection.diagnostic.code)
            assertEquals("PaymentAccountWrongKind", wrongKindRejection.detailCode)
            assertEquals(0, wrongKindAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-wrong-kind", transactionId, "EXPENSE")
            driver.execute(
                null,
                "UPDATE catalog_account SET kind='ASSET' WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )

            // 5) Non-owned and 6) non-real destinations are both refused through the same family.
            driver.execute(
                null,
                "UPDATE catalog_account SET owned_by_user=0 WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )
            val (notOwned, notOwnedAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-not-owned",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val notOwnedRejection = assertIs<ImportRouteReplacementResult.Rejected>(notOwned)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", notOwnedRejection.diagnostic.code)
            assertEquals("PaymentAccountNotManageableFinancial", notOwnedRejection.detailCode)
            assertEquals(0, notOwnedAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-not-owned", transactionId, "EXPENSE")
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM catalog_account WHERE account_id='${secondAssetAccount.value}' AND owned_by_user=0",
                ),
                "the fresh catalog row, not a caller snapshot, decided the rejection",
            )
            driver.execute(
                null,
                "UPDATE catalog_account SET owned_by_user=1, real_account=0 WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )
            val (notReal, notRealAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-not-real",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val notRealRejection = assertIs<ImportRouteReplacementResult.Rejected>(notReal)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", notRealRejection.diagnostic.code)
            assertEquals("PaymentAccountNotManageableFinancial", notRealRejection.detailCode)
            assertEquals(0, notRealAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-not-real", transactionId, "EXPENSE")
            driver.execute(
                null,
                "UPDATE catalog_account SET owned_by_user=1, real_account=1 WHERE ledger_id='$ledger' AND account_id='${secondAssetAccount.value}'",
                0,
            )

            // 7) A ledger whose catalog cannot be loaded at all fails closed: the writer never
            //    falls back to a zero catalog or a caller snapshot.
            driver.execute(null, "DELETE FROM catalog_version WHERE ledger_id='$ledger'", 0)
            val (noCatalog, noCatalogAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-no-catalog",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val noCatalogRejection = assertIs<ImportRouteReplacementResult.Rejected>(noCatalog)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", noCatalogRejection.diagnostic.code)
            assertEquals("CatalogUnavailable", noCatalogRejection.detailCode)
            assertEquals(0, noCatalogAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-adm-no-catalog", transactionId, "EXPENSE")
            driver.execute(null, "INSERT INTO catalog_version VALUES ('$ledger', 1)", 0)

            // None of the rejected admissions allocated an id or appended a version: the reused
            // request id succeeds once the current catalog admits the same shape again.
            val (recovered, recoveredAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-adm-inactive",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-adm-v2",
                )
            assertEquals(1, recoveredAllocations)
            assertEquals(1, assertIs<ImportRouteReplacementResult.Replaced>(recovered).receipt.routeSequence)
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-adm-v2' " +
                        "AND account_id='${secondAssetAccount.value}' AND amount_minor=2500",
                ),
                "the transfer still uses the fixture's second self-owned asset account",
            )
        } finally {
            driver.close()
        }
    }

    /**
     * D-143 V-2 for the linked-refund shape: the income's current arrival account AND the exact
     * leaf category inherited from the original's current expense leg are revalidated against the
     * catalog read inside the claim. Either becoming unusable after confirmation rejects the whole
     * command with zero ids and zero formal writes; the request id stays reusable.
     */
    @Test
    fun aLinkedRefundAdmitsTheArrivalAccountAndInheritedLeafAgainstTheCurrentCatalog() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            seedRefundCatalogAuthority(driver)

            val (originalCandidate, originalHash) = intakePendingOrdinary(spine, "req-intake-oadm", 0, 10_000L)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(spine, catalog, originalCandidate, originalHash, "req-confirm-oadm", null),
            )
            val (fallbackCandidate, fallbackHash) =
                intake(
                    spine,
                    "req-intake-fadm",
                    1,
                    3_000L,
                    ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    ImportCompleteness.VALID_COMPLETE,
                    direction = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingRuleId = IMPORT_FUNDING_RULE_REFUND_ALIPAY,
                )
            assertIs<ImportRouteRevisionResult.Accepted>(
                route(
                    SqlDelightImportRouteStore(database),
                    fallbackCandidate,
                    fallbackHash,
                    "req-route-fadm",
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME,
                    category = incomeCategory,
                    fundingAccount = assetAccount,
                ),
            )
            val fallbackConfirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, fallbackCandidate, fallbackHash, "req-confirm-fadm", 1, category = incomeCategory),
                )
            val refundTransactionId = fallbackConfirmed.receipt.transactionId!!.value
            val originalTransactionId = "tx-req-confirm-oadm"
            seedImportSessionHeader(driver, "alipay-csv", 2)
            seedImportSessionItem(driver, "req-intake-oadm", 0, "source-0")
            seedImportSessionItem(driver, "req-intake-fadm", 1, "source-1")

            // The income's own current real asset leg is its arrival account; deactivated in the
            // current catalog after the preview, it must not be relinked.
            driver.execute(
                null,
                "UPDATE catalog_account SET active=0 WHERE ledger_id='$ledger' AND account_id='${assetAccount.value}'",
                0,
            )
            val (inactiveArrival, inactiveArrivalAllocations) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-radm-arrival",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                )
            val arrivalRejection = assertIs<ImportRouteReplacementResult.Rejected>(inactiveArrival)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", arrivalRejection.diagnostic.code)
            assertEquals("PaymentAccountInactive", arrivalRejection.detailCode)
            assertEquals(0, inactiveArrivalAllocations)
            assertRejectedRouteReplacementLeftNothing(
                driver,
                "req-replace-radm-arrival",
                refundTransactionId,
                "INCOME",
                expectedPostingSets = 2L,
                expectedPostings = 4L,
            )
            driver.execute(
                null,
                "UPDATE catalog_account SET active=1 WHERE ledger_id='$ledger' AND account_id='${assetAccount.value}'",
                0,
            )

            // The inherited leaf is the ORIGINAL's current category, and the FIRST current-catalog
            // guard is the `selectManualRefundableOriginal` read itself: it already requires the
            // original's current leaf to be active (and leaf-shaped) before any admission runs. An
            // inactive leaf is therefore refused there as ORIGINAL_NOT_REFUNDABLE; the later
            // validateManualExpenseAdmission category check is defense-in-depth for the same
            // catalog and is not the branch this vector exercises (it cannot be reached while the
            // refundability read runs first in the same transaction).
            driver.execute(
                null,
                "UPDATE catalog_category SET active=0 WHERE ledger_id='$ledger' AND category_id='${expenseCategory.value}'",
                0,
            )
            val (inactiveLeaf, inactiveLeafAllocations) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-radm-category",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                )
            val leafRejection = assertIs<ImportRouteReplacementResult.Rejected>(inactiveLeaf)
            assertEquals("SPINE_ROUTE_REPLACEMENT_ORIGINAL_INVALID", leafRejection.diagnostic.code)
            assertEquals(
                "ORIGINAL_NOT_REFUNDABLE",
                leafRejection.detailCode,
                "the current-catalog refundability read refuses the stale inherited leaf first",
            )
            assertEquals(0, inactiveLeafAllocations)
            assertRejectedRouteReplacementLeftNothing(
                driver,
                "req-replace-radm-category",
                refundTransactionId,
                "INCOME",
                expectedPostingSets = 2L,
                expectedPostings = 4L,
            )
            driver.execute(
                null,
                "UPDATE catalog_category SET active=1 WHERE ledger_id='$ledger' AND category_id='${expenseCategory.value}'",
                0,
            )

            // With the current catalog valid again, the same request id succeeds and the inherited
            // exact leaf still supplies the negative expense leg.
            val (recovered, recoveredAllocations) =
                replaceConfirmedImport(
                    replacements,
                    fallbackCandidate,
                    fallbackHash,
                    "req-replace-radm-category",
                    ImportRouteReplacementTarget.LinkedRefund(TransactionId(originalTransactionId), assetAccount),
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "$refundTransactionId-v1",
                    versionId = "$refundTransactionId-v2",
                    postingSetId = "posting-set-radm-v2",
                )
            assertEquals(1, recoveredAllocations)
            assertEquals(2, assertIs<ImportRouteReplacementResult.Replaced>(recovered).receipt.routeSequence)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM posting WHERE posting_set_id='posting-set-radm-v2' " +
                        "AND account_id='expense-account-food' AND amount_minor=-3000",
                ),
            )
        } finally {
            driver.close()
        }
    }

    /**
     * The provider-format proof is bound to the source's OWN session item triple
     * (`input_ref` + `record_ordinal` + `source_id`) with `intake_disposition='intaken'`. Another
     * session may carry a trusted header or replay the same `source_id`, and the same session may
     * carry the same `source_id` at another ordinal — none of those can prove this source.
     */
    @Test
    fun theProviderFormatProofBindsTheSourcesOwnSessionItemTriple() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            seedCatalogRows(driver)

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-bind", 0, 1_800L)
            val confirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, candidateId, contentHash, "req-confirm-bind", null),
                )
            val transactionId = confirmed.receipt.transactionId!!.value
            val currentVersionId = "$transactionId-v1"
            val otherInputRef = "pick-d372-other-session"

            // The source's own session proves only a CMB format (not an approved D-372 one), while
            // a second, unrelated session holds a trusted header AND an intaken item replaying the
            // same `source_id`. The correct session's item is missing at first.
            seedImportSessionHeader(driver, "cmb-csv", 1)
            seedImportSessionHeader(driver, "wechat-xlsx", 1, sessionInputRef = otherInputRef)
            seedImportSessionItem(driver, "req-intake-bind", 0, "source-0", sessionInputRef = otherInputRef)

            // 1) Header-only own session + another session's replay: UNVERIFIED, no id, no write.
            val (replayed, replayedAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val replayedRejection = assertIs<ImportRouteReplacementResult.Rejected>(replayed)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", replayedRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_UNVERIFIED", replayedRejection.detailCode)
            assertEquals(0, replayedAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-bind", transactionId, "EXPENSE")

            // 2) Exact-mapping vector: the own session now holds the same `source_id` at ordinal 7,
            //    never at the source's ordinal 0, while the other session still replays ordinal 0.
            //    A `source_id`-only join would borrow that replay; the triple must not.
            seedImportSessionItem(driver, "req-intake-bind", 7, "source-0")
            val (wrongOrdinal, wrongOrdinalAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-ordinal",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongOrdinalRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongOrdinal)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", wrongOrdinalRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_UNVERIFIED", wrongOrdinalRejection.detailCode)
            assertEquals(0, wrongOrdinalAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-bind-ordinal", transactionId, "EXPENSE")
            // The exact-ordinal rejection burned nothing: the same request id runs again on the
            // unchanged fixture and answers the same typed rejection, not an identity conflict.
            val (wrongOrdinalAgain, wrongOrdinalAgainAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-ordinal",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongOrdinalAgainRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongOrdinalAgain)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", wrongOrdinalAgainRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_UNVERIFIED", wrongOrdinalAgainRejection.detailCode)
            assertEquals(0, wrongOrdinalAgainAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-bind-ordinal", transactionId, "EXPENSE")

            // 3) The own item now binds exactly, but its session's own format is still unapproved.
            //    The other session's trusted header must not replace it.
            seedImportSessionItem(driver, "req-intake-bind", 0, "source-0")
            val (wrongFormat, wrongFormatAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-format",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongFormatRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongFormat)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", wrongFormatRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_NOT_ALLOWED", wrongFormatRejection.detailCode)
            assertEquals(0, wrongFormatAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-bind-format", transactionId, "EXPENSE")
            // Same reuse proof for the unapproved-format request id.
            val (wrongFormatAgain, wrongFormatAgainAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-format",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val wrongFormatAgainRejection = assertIs<ImportRouteReplacementResult.Rejected>(wrongFormatAgain)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", wrongFormatAgainRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_NOT_ALLOWED", wrongFormatAgainRejection.detailCode)
            assertEquals(0, wrongFormatAgainAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-bind-format", transactionId, "EXPENSE")

            // 4) Fixing the OWN session's format admits the command; the exact triple was the only
            //    evidence that changed, and the two rejected attempts left the request id reusable.
            updateImportSessionFormat(driver, "wechat-xlsx")
            val (accepted, acceptedAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-format",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-bind-v2",
                )
            assertEquals(1, acceptedAllocations)
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(accepted).receipt
            assertEquals(transactionId, receipt.transactionId.value)
            assertEquals(1, receipt.routeSequence)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE ledger_id='$ledger' " +
                        "AND candidate_id='${candidateId.value}' AND request_id='req-replace-bind-format' AND sequence=1",
                ),
            )
        } finally {
            driver.close()
        }
    }

    /**
     * The `intake_disposition='intaken'` arm of the triple binding is load-bearing on its own: the
     * own session is trusted and its item carries the EXACT `input_ref` + `record_ordinal` +
     * `source_id`, but the row was not intaken. Dropping the disposition predicate would admit the
     * command; keeping it answers SESSION_FORMAT_UNVERIFIED with zero writes. The row is a real
     * `import_session_item` row satisfying the frozen schema CHECK (non-intaken rows may carry the
     * nullable source/request ids), not a widened fixture.
     */
    @Test
    fun theProviderFormatProofRequiresAnIntakenItemForTheExactTriple() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val spine = SqlDelightImportSpineStore(database, driver)
            val replacements = SqlDelightImportRouteReplacementStore(database, driver)
            val catalog = replacementCatalog()
            val ledger = ledgerId.value
            seedCatalogRows(driver)

            val (candidateId, contentHash) = intakePendingOrdinary(spine, "req-intake-skip", 0, 2_100L)
            val confirmed =
                assertIs<ImportCandidateDecisionResult.Accepted>(
                    confirm(spine, catalog, candidateId, contentHash, "req-confirm-skip", null),
                )
            val transactionId = confirmed.receipt.transactionId!!.value
            val currentVersionId = "$transactionId-v1"

            // Trusted own session + the exact triple, but the item was parser-rejected/skipped
            // rather than intaken. `selected=1` so the row is the session's normal shape.
            seedImportSessionHeader(driver, "wechat-xlsx", 1)
            driver.execute(
                null,
                "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, " +
                    "intake_disposition, selected) VALUES ('$ledger','$inputRef',0,'req-intake-skip','source-0'," +
                    "'skipped_no_funds',1)",
                0,
            )
            val (notIntaken, notIntakenAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-not-intaken",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                )
            val notIntakenRejection = assertIs<ImportRouteReplacementResult.Rejected>(notIntaken)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", notIntakenRejection.diagnostic.code)
            assertEquals("SESSION_FORMAT_UNVERIFIED", notIntakenRejection.detailCode)
            assertEquals(0, notIntakenAllocations)
            assertRejectedRouteReplacementLeftNothing(driver, "req-replace-bind-not-intaken", transactionId, "EXPENSE")

            // Flipping ONLY the disposition (the triple and the session format are unchanged) makes
            // the same request id succeed, which pins the predicate as the single blocker and proves
            // the rejected attempt left the id reusable.
            driver.execute(
                null,
                "UPDATE import_session_item SET intake_disposition='intaken' " +
                    "WHERE ledger_id='$ledger' AND input_ref='$inputRef' AND record_ordinal=0",
                0,
            )
            val (accepted, acceptedAllocations) =
                replaceConfirmedImport(
                    replacements,
                    candidateId,
                    contentHash,
                    "req-replace-bind-not-intaken",
                    ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = currentVersionId,
                    versionId = "$transactionId-v2",
                    postingSetId = "posting-set-skip-v2",
                )
            assertEquals(1, acceptedAllocations)
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(accepted).receipt
            assertEquals(1, receipt.routeSequence)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE ledger_id='$ledger' " +
                        "AND candidate_id='${candidateId.value}' AND request_id='req-replace-bind-not-intaken' AND sequence=1",
                ),
            )
        } finally {
            driver.close()
        }
    }
}
