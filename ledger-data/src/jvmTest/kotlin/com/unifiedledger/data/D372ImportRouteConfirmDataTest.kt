package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ExecuteImportIntake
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
    private val assetAccount = AccountId("account-asset-a")

    private fun catalog(): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        listOf(
                            Account(assetAccount, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(AccountId("expense-account-food"), ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                        ),
                    categories =
                        listOf(
                            Category(CategoryId("category-primary-food"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.EXPENSE),
                            Category(expenseCategory, ledgerId, parentId = CategoryId("category-primary-food"), postingAccountId = AccountId("expense-account-food"), active = true, kind = CategoryKind.EXPENSE),
                        ),
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("catalog failure: ${result.violation}")
        }

    private fun facts(
        amountMinor: Long,
        direction: String,
    ) = ImportSourceFacts(
        amountMinor = amountMinor,
        currencyCode = "CNY",
        currencyPrecision = 2,
        occurredAt = "2026-11-02T09:00:00+08:00",
        directionToken = direction,
        statusToken = "settled",
        fundingState = ImportFundingState.SETTLED,
        fundingRuleId = "d372-test-rule",
        fundingRuleVersion = 1,
    )

    /** Intake one missing-leg transfer row and return the candidate id plus its content hash. */
    private fun intakeMissingLeg(
        store: SqlDelightImportSpineStore,
        requestId: String,
        ordinal: Int,
        amountMinor: Long,
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> = intake(store, requestId, ordinal, amountMinor, ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG, ImportCompleteness.VALID_INCOMPLETE)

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
    ): Pair<com.unifiedledger.application.ImportCandidateId, String> {
        val sourceFacts = facts(amountMinor, "out")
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

    private fun confirm(
        store: SqlDelightImportSpineStore,
        catalog: LedgerCatalog,
        candidateId: com.unifiedledger.application.ImportCandidateId,
        contentHash: String,
        requestId: String,
        routeSequence: Int?,
        postingCount: Int = 2,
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
                decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(expenseCategory, assetAccount),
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
}
