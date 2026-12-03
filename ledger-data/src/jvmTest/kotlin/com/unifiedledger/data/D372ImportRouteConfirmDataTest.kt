package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.IMPORT_FUNDING_RULE_REFUND_ALIPAY
import com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateRejectRequest
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormalIds
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportIntakeIdSource
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRequest
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.ImportStatusIdSource
import com.unifiedledger.application.OrdinaryFlowFormalFactory
import com.unifiedledger.application.RejectImportCandidate
import com.unifiedledger.application.ReplaceImportCandidateRoute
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
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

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
    ) = ImportSourceFacts(
        amountMinor = amountMinor,
        currencyCode = "CNY",
        currencyPrecision = 2,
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
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> = intake(store, requestId, ordinal, amountMinor, ImportRecordKind.ORDINARY_FLOW_SOURCE, ImportCompleteness.VALID_COMPLETE)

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
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> {
        val sourceFacts = facts(amountMinor, direction, statusToken, fundingRuleId)
        val intake =
            ExecuteImportIntake(
                store,
                object : ImportIntakeIdSource {
                    override fun next(requiredDuplicateIds: Int): ImportIntakeIds {
                        assertEquals(0, requiredDuplicateIds, "a valid row without duplicate evidence creates no duplicate group")
                        return ImportIntakeIds(
                            sourceId = ImportSourceId("source-$ordinal"),
                            evidenceId = ImportEvidenceId("evidence-$ordinal"),
                            candidateId = com.unifiedledger.application.ImportCandidateId("candidate-$ordinal"),
                            statusHistoryId = ImportStatusHistoryId("status-intake-$ordinal"),
                            duplicateIds = emptyList(),
                        )
                    }
                },
                fingerprint,
            ).execute(
                ImportIntakeRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                    inputRef = inputRef,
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
    ): ImportCandidateDecisionResult {
        val commitIds =
            ImportIdSource {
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
        return ConfirmImportCandidate(store, commitIds, OrdinaryFlowFormalFactory(catalog), catalog).execute(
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
}