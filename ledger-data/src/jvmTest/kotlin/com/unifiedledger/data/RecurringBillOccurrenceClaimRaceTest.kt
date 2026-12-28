package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedManualExpenseCommit
import com.unifiedledger.application.ConfirmedManualExpenseCommitIds
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.ManualExpenseRequestIdentity
import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.RecurringBillAutoPostAttemptState
import com.unifiedledger.application.RecurringBillAutoPostResult
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillFailure
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimRef
import com.unifiedledger.application.RecurringBillOccurrenceClaimState
import com.unifiedledger.application.RecurringBillOccurrenceClaimantKind
import com.unifiedledger.application.RecurringBillOccurrenceLinkSource
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillOperationResult
import com.unifiedledger.application.RecurringBillOperations
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RefreshRecurringBillOccurrencesRequest
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.recurringBillAutoPostRequestId
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseIds
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.FormalTransaction
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSet
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.Transaction
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B14 (T19) cross-entry occurrence claim gate and auto-post behavior against the real SQLDelight
 * store and manual-expense commit port:
 * - concurrent claim attempts across connections elect exactly one winner;
 * - manual-first/import-first conflicts never touch the other entry's request;
 * - a lost manual claim deletes the just-claimed manual request row and consumes no ids;
 * - exact replay returns the original receipt without a second claim, link or transaction;
 * - auto-post is default-off, revalidated inside the claim transaction, and deterministic;
 * - an uncertain auto-post freezes the occurrence and never retries;
 * - overdue occurrences never become auto-post eligible (no backfill).
 */
class RecurringBillOccurrenceClaimRaceTest {
    @Test
    fun concurrentClaimAttemptsAcrossConnectionsElectExactlyOneWinner() {
        val path = Files.createTempFile("ledger-data-recurring-race-", ".db")
        val url = "jdbc:sqlite:${path.absolutePathString()}"
        try {
            val planId: RecurringBillPlanId
            val occurrenceKey: RecurringBillOccurrenceKey
            RecurringHarness.file(path, TEST_FACTORY).use { harness ->
                val plan = harness.createPlan()
                planId = plan.planId
                val occurrence = harness.refresh(planId).single()
                occurrenceKey = occurrence.key
            }

            val workers = 4
            val ready = CountDownLatch(workers)
            val start = CountDownLatch(1)
            val finished = CountDownLatch(workers)
            val outcomes = ConcurrentLinkedQueue<RecurringBillOccurrenceClaimOutcome>()
            val executor = Executors.newFixedThreadPool(workers)
            try {
                val futures =
                    (0 until workers).map { index ->
                        executor.submit<Unit> {
                            try {
                                // IMMEDIATE acquisition serializes the four claim transactions at
                                // BEGIN instead of deadlocking on deferred read->write lock
                                // upgrades. Each claim still runs in its own transaction so
                                // changes() observes the same connection on file-backed drivers.
                                val workerProperties =
                                    migrationSqliteProperties().apply {
                                        setProperty("transaction_mode", "IMMEDIATE")
                                    }
                                JdbcSqliteDriver(url, workerProperties).use { driver ->
                                    configureSqliteConnection(driver)
                                    val store = SqlDelightRecurringBillStore(LedgerDatabase(driver))
                                    ready.countDown()
                                    check(start.await(5, TimeUnit.SECONDS))
                                    outcomes +=
                                        store.transaction {
                                            store.claimRecurringBillOccurrence(
                                                ledgerId = LEDGER_ID,
                                                planId = planId,
                                                occurrenceKey = occurrenceKey,
                                                claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                                                requestId = "race-request-$index",
                                                claimId = "race-claim-$index",
                                                claimedAt = NOW,
                                                autoPostGuard = null,
                                            )
                                        }
                                }
                            } finally {
                                finished.countDown()
                            }
                        }
                    }
                assertTrue(ready.await(30, TimeUnit.SECONDS), "all race workers must be ready")
                start.countDown()
                assertTrue(finished.await(30, TimeUnit.SECONDS), "all race workers must finish")
                futures.forEach { it.get(5, TimeUnit.SECONDS) }
            } finally {
                executor.shutdownNow()
            }
            assertEquals(workers, outcomes.size)
            assertEquals(
                1,
                outcomes.count { it is RecurringBillOccurrenceClaimOutcome.Claimed },
                "outcomes=$outcomes",
            )
            assertEquals(
                workers - 1,
                outcomes.count { it is RecurringBillOccurrenceClaimOutcome.Conflict },
                "outcomes=$outcomes",
            )
            JdbcSqliteDriver(url, migrationSqliteProperties()).use { driver ->
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun importFirstBlocksManualAndTheLostManualClaimLeavesNoRequestRow() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            val occurrence = harness.refresh(plan.planId).single()
            val importOutcome =
                harness.store.claimRecurringBillOccurrence(
                    ledgerId = LEDGER_ID,
                    planId = plan.planId,
                    occurrenceKey = occurrence.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.IMPORT,
                    requestId = "import-request-1",
                    claimId = "import-claim-1",
                    claimedAt = NOW,
                    autoPostGuard = null,
                )
            assertIs<RecurringBillOccurrenceClaimOutcome.Claimed>(importOutcome)

            val claimRef =
                RecurringBillOccurrenceClaimRef(
                    planId = plan.planId,
                    occurrenceKey = occurrence.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                    claimId = "manual-claim-lost",
                )
            var factoryCalls = 0
            val result =
                harness.expensePort.commitOnce(
                    ManualExpenseRequestIdentity(LEDGER_ID, RequestId("manual-request-lost")),
                    manualSnapshot(),
                    NOW,
                    claimRef,
                ) {
                    factoryCalls += 1
                    error("a lost occurrence claim must never run the factory")
                }
            assertEquals(ConfirmedManualExpenseResult.OccurrenceClaimConflict(claimRef), result)
            assertEquals(0, factoryCalls)
            assertEquals(
                0L,
                queryCount(harness.driver, "SELECT count(*) FROM manual_expense_request"),
                "the losing manual branch must delete its own request row",
            )
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"),
                "the import claim remains the single claim",
            )
            assertEquals(
                0L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_link"),
                "a conflict must never create a link",
            )
        }
    }

    @Test
    fun manualClaimFirstLinksExactlyOnceAndReplayReturnsTheOriginalReceipt() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            val occurrence = harness.refresh(plan.planId).single()
            val claimRef =
                RecurringBillOccurrenceClaimRef(
                    planId = plan.planId,
                    occurrenceKey = occurrence.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                    claimId = "manual-claim-won",
                )
            val identity = ManualExpenseRequestIdentity(LEDGER_ID, RequestId("manual-request-won"))
            val snapshot = manualSnapshot()
            var factoryCalls = 0
            val created =
                harness.expensePort.commitOnce(identity, snapshot, NOW, claimRef) {
                    factoryCalls += 1
                    TEST_FACTORY.create(snapshot, harness.idSource.next())
                }
            val createdResult = assertIs<ConfirmedManualExpenseResult.Created>(created)
            assertEquals(1, factoryCalls)
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_state = 'COMMITTED'"),
            )
            assertEquals(
                1L,
                queryCount(
                    harness.driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE' " +
                        "AND link_source = 'MANUAL_CONFIRM'",
                ),
            )

            val linked =
                assertIs<RecurringBillOccurrenceRecord>(
                    harness.store.loadOccurrence(LEDGER_ID, plan.planId, occurrence.key),
                )
            assertEquals(RecurringBillOccurrenceStage.LINKED_CONFIRMED, linked.stage)
            val importOutcome =
                harness.store.claimRecurringBillOccurrence(
                    ledgerId = LEDGER_ID,
                    planId = plan.planId,
                    occurrenceKey = occurrence.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.IMPORT,
                    requestId = "import-request-after-manual",
                    claimId = "import-claim-after-manual",
                    claimedAt = NOW,
                    autoPostGuard = null,
                )
            assertIs<RecurringBillOccurrenceClaimOutcome.Conflict>(importOutcome)

            val replay =
                harness.expensePort.commitOnce(identity, snapshot, NOW, claimRef) {
                    error("an exact replay must not invoke the factory")
                }
            assertEquals(
                ConfirmedManualExpenseResult.NoChange(createdResult.receipt),
                replay,
            )
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM manual_expense_request"),
            )
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
        }
    }

    @Test
    fun autoPostIsDefaultOffAuthorizedSeparatelyAndDeterministicOnReplay() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            val occurrence = harness.refresh(plan.planId).single()
            val unauthorised = harness.operations.executeAutoPost(LEDGER_ID, plan.planId, occurrence.key)
            assertEquals(
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE),
                unauthorised,
            )
            assertNull(harness.store.loadAutoPostAttempt(LEDGER_ID, plan.planId, occurrence.key))

            val authorized =
                requireSuccess(
                    harness.operations.setAutoPostAuthorization(
                        LEDGER_ID,
                        plan.planId,
                        expectedRevision = 1,
                        authorized = true,
                    ),
                )
            assertEquals(2, authorized.currentRevision)
            assertEquals(RecurringBillHandlingMode.AUTO_POST_AUTHORIZED, authorized.current.handlingMode)
            assertTrue(authorized.current.autoPostAuthorized)

            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()
            assertTrue(due.autoPostEligible)
            assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, due.stage)

            val first = harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key)
            val committed = assertIs<RecurringBillAutoPostResult.Committed>(first)
            assertEquals(false, committed.recovered)
            val requestRowId = recurringBillAutoPostRequestId(due.key).value
            assertEquals(
                1L,
                queryCount(
                    harness.driver,
                    "SELECT count(*) FROM manual_expense_request WHERE ledger_id = 'ledger-a' " +
                        "AND request_id = '$requestRowId'",
                ),
            )
            val attempt = harness.store.loadAutoPostAttempt(LEDGER_ID, plan.planId, due.key)
            assertEquals(RecurringBillAutoPostAttemptState.COMMITTED, attempt?.state)
            assertEquals(committed.transactionId, attempt?.transactionId)
            val activeLink = harness.store.loadActiveLinkForOccurrence(LEDGER_ID, plan.planId, due.key)
            assertEquals(RecurringBillOccurrenceLinkSource.AUTO_POST, activeLink?.source)
            assertEquals(committed.transactionId, activeLink?.transactionId)
            val claim = harness.store.loadClaim(LEDGER_ID, plan.planId, due.key)
            assertEquals(RecurringBillOccurrenceClaimState.COMMITTED, claim?.state)
            assertEquals(
                RecurringBillOccurrenceStage.LINKED_CONFIRMED,
                harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.stage,
            )

            val replay = harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key)
            val replayed = assertIs<RecurringBillAutoPostResult.Committed>(replay)
            assertTrue(replayed.recovered)
            assertEquals(committed.transactionId, replayed.transactionId)
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(1L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"))
        }
    }

    @Test
    fun unknownAutoPostCommitFreezesTheOccurrenceAndNeverRetries() {
        RecurringHarness.inMemory(THROWING_FACTORY).use { harness ->
            val plan = harness.createPlan()
            harness.refresh(plan.planId)
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()

            val first = harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key)
            val frozen = assertIs<RecurringBillAutoPostResult.FrozenUnknownCommit>(first)
            assertEquals(recurringBillAutoPostRequestId(due.key), frozen.requestId)
            assertEquals(
                RecurringBillAutoPostAttemptState.UNKNOWN_COMMIT,
                harness.store.loadAutoPostAttempt(LEDGER_ID, plan.planId, due.key)?.state,
            )
            assertEquals(
                RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
                harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.stage,
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM manual_expense_request"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))

            val second = harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key)
            assertIs<RecurringBillAutoPostResult.FrozenUnknownCommit>(second)
            assertEquals(
                RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
                harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.stage,
            )
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"),
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
        }
    }

    @Test
    fun overdueOccurrenceAllowsDraftButNeverAutoPosts() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan(anchorDate = RecurringBillDate(2026, 3, 10))
            val overdue = harness.refresh(plan.planId).single()
            assertEquals(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, overdue.stage)
            assertTrue(overdue.isOverdueNoBackfill)
            assertEquals(false, overdue.autoPostEligible)

            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val stillOverdue = harness.refresh(plan.planId).single()
            assertEquals(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, stillOverdue.stage)
            assertTrue(stillOverdue.isOverdueNoBackfill)
            assertEquals(false, stillOverdue.autoPostEligible)
            assertEquals(
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE),
                harness.operations.executeAutoPost(LEDGER_ID, plan.planId, stillOverdue.key),
            )

            val draft =
                requireSuccess(
                    harness.operations.createDraft(
                        ledgerId = LEDGER_ID,
                        planId = plan.planId,
                        occurrenceKey = stillOverdue.key,
                        draftId = "draft-overdue",
                    ),
                )
            assertEquals("draft-overdue", draft.draftId)
            assertEquals(
                RecurringBillOccurrenceStage.DRAFT_READY,
                harness.store.loadOccurrence(LEDGER_ID, plan.planId, stillOverdue.key)?.stage,
            )
        }
    }

    @Test
    fun authorizationGateRefusesEstimatedPendingCandidateAndUnresolvedClaim() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val estimated =
                harness.createPlan(
                    amountKind = RecurringBillAmountKind.ESTIMATED,
                    planId = RecurringBillPlanId("plan-estimated"),
                )
            assertEquals(
                RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_FIXED),
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    estimated.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            assertEquals(
                RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_REQUIRES_AUTHORIZATION),
                harness.operations.createPlan(
                    harness.planInput(
                        planId = RecurringBillPlanId("plan-forbidden"),
                        handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                    ),
                ),
            )
        }

        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            val occurrence = harness.refresh(plan.planId).single()
            harness.store.insertMatchCandidate(
                RecurringBillMatchCandidateRecord(
                    ledgerId = LEDGER_ID,
                    candidateId = "candidate-pending-1",
                    planId = plan.planId,
                    occurrenceKey = occurrence.key.value,
                    transactionId = null,
                    importCandidateId = null,
                    evidenceKind = RecurringBillEvidenceKind.AMOUNT_ONLY,
                    state = RecurringBillMatchCandidateState.PENDING,
                    evidenceRef = null,
                    createdAt = NOW,
                    decidedAt = null,
                ),
            )
            assertEquals(
                RecurringBillOperationResult.Rejected(RecurringBillFailure.MANUAL_CONFLICT_REVIEW_NOT_READY),
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            requireSuccess(
                harness.operations.rejectMatchCandidate(LEDGER_ID, "candidate-pending-1"),
            )
            val authorized =
                requireSuccess(
                    harness.operations.setAutoPostAuthorization(
                        LEDGER_ID,
                        plan.planId,
                        expectedRevision = 1,
                        authorized = true,
                    ),
                )
            assertEquals(2, authorized.currentRevision)
        }

        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            val occurrence = harness.refresh(plan.planId).single()
            assertIs<RecurringBillOccurrenceClaimOutcome.Claimed>(
                harness.store.claimRecurringBillOccurrence(
                    ledgerId = LEDGER_ID,
                    planId = plan.planId,
                    occurrenceKey = occurrence.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                    requestId = "unresolved-request",
                    claimId = "unresolved-claim",
                    claimedAt = NOW,
                    autoPostGuard = null,
                ),
            )
            assertEquals(
                RecurringBillOperationResult.Rejected(RecurringBillFailure.CROSS_ENTRY_DEDUPE_NOT_READY),
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
        }
    }

    @Test
    fun pendingCandidateBlocksAuthorizedAutoPostStartWithZeroResidue() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()
            harness.store.insertMatchCandidate(
                RecurringBillMatchCandidateRecord(
                    ledgerId = LEDGER_ID,
                    candidateId = "candidate-blocks-autopost",
                    planId = plan.planId,
                    occurrenceKey = due.key.value,
                    transactionId = null,
                    importCandidateId = null,
                    evidenceKind = RecurringBillEvidenceKind.AMOUNT_ONLY,
                    state = RecurringBillMatchCandidateState.PENDING,
                    evidenceRef = null,
                    createdAt = NOW,
                    decidedAt = null,
                ),
            )
            assertEquals(
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.MANUAL_CONFLICT_REVIEW_NOT_READY),
                harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key),
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM manual_expense_request"))
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'PENDING'"),
            )
        }
    }

    @Test
    fun existingUnresolvedClaimBlocksAutoPostStartWithZeroResidue() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()
            assertIs<RecurringBillOccurrenceClaimOutcome.Claimed>(
                harness.store.claimRecurringBillOccurrence(
                    ledgerId = LEDGER_ID,
                    planId = plan.planId,
                    occurrenceKey = due.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                    requestId = "existing-claim-request",
                    claimId = "existing-claim",
                    claimedAt = NOW,
                    autoPostGuard = null,
                ),
            )
            assertIs<RecurringBillAutoPostResult.ClaimConflict>(
                harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key),
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM manual_expense_request"))
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'existing-claim'"),
            )
        }
    }

    @Test
    fun protectedClaimedRowLosesPersistedAutoPostEligibilityOnAuthorizationWithdrawal() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()
            assertIs<RecurringBillOccurrenceClaimOutcome.Claimed>(
                harness.store.claimRecurringBillOccurrence(
                    ledgerId = LEDGER_ID,
                    planId = plan.planId,
                    occurrenceKey = due.key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                    requestId = "protected-claim-request",
                    claimId = "protected-claim",
                    claimedAt = NOW,
                    autoPostGuard = null,
                ),
            )
            assertTrue(harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.autoPostEligible == true)
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 2,
                    authorized = false,
                ),
            )
            val refreshed = harness.refresh(plan.planId).single()
            assertEquals(due.key, refreshed.key)
            assertEquals(TODAY_DATE, refreshed.scheduledDate)
            assertEquals(2, refreshed.planRevision)
            assertEquals(false, refreshed.autoPostEligible)
            val persisted = harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)
            assertEquals(false, persisted?.autoPostEligible, "a protected claimed row must not keep stale autoPostEligible")
            assertEquals(
                1L,
                queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'protected-claim'"),
            )
            assertEquals(
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE),
                harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key),
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
        }
    }

    @Test
    fun protectedPendingCandidateRowLosesPersistedAutoPostEligibilityOnPause() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()
            harness.store.insertMatchCandidate(
                RecurringBillMatchCandidateRecord(
                    ledgerId = LEDGER_ID,
                    candidateId = "candidate-protected-pause",
                    planId = plan.planId,
                    occurrenceKey = due.key.value,
                    transactionId = null,
                    importCandidateId = null,
                    evidenceKind = RecurringBillEvidenceKind.AMOUNT_ONLY,
                    state = RecurringBillMatchCandidateState.PENDING,
                    evidenceRef = null,
                    createdAt = NOW,
                    decidedAt = null,
                ),
            )
            assertTrue(harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.autoPostEligible == true)
            val paused =
                requireSuccess(
                    harness.operations.updatePlan(
                        harness.planInput(planId = plan.planId, paused = true),
                        expectedRevision = 2,
                    ),
                )
            assertEquals(3, paused.currentRevision)
            assertTrue(paused.current.paused)
            val refreshed = harness.refresh(plan.planId).single()
            assertEquals(due.key, refreshed.key)
            assertEquals(TODAY_DATE, refreshed.scheduledDate)
            assertEquals(2, refreshed.planRevision)
            assertEquals(false, refreshed.autoPostEligible)
            assertEquals(
                false,
                harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.autoPostEligible,
                "a protected pending-candidate row must not keep stale autoPostEligible after pause",
            )
            assertEquals(
                1L,
                queryCount(
                    harness.driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE candidate_id = 'candidate-protected-pause' " +
                        "AND state = 'PENDING'",
                ),
            )
            assertEquals(
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE),
                harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key),
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
        }
    }

    @Test
    fun unknownFrozenOccurrenceNeverStartsAutoPostWithZeroResidue() {
        RecurringHarness.inMemory(TEST_FACTORY).use { harness ->
            val plan = harness.createPlan()
            requireSuccess(
                harness.operations.setAutoPostAuthorization(
                    LEDGER_ID,
                    plan.planId,
                    expectedRevision = 1,
                    authorized = true,
                ),
            )
            val due = harness.refresh(plan.planId, expectedAutoPostEligible = true).single()
            check(
                harness.store.updateOccurrenceStage(
                    ledgerId = LEDGER_ID,
                    planId = plan.planId,
                    occurrenceKey = due.key,
                    stage = RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
                    autoPostEligible = false,
                    isOverdueNoBackfill = false,
                    updatedAt = NOW,
                ),
            )
            assertEquals(
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE),
                harness.operations.executeAutoPost(LEDGER_ID, plan.planId, due.key),
            )
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM recurring_bill_auto_post_attempt"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(harness.driver, "SELECT count(*) FROM manual_expense_request"))
            assertEquals(
                RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
                harness.store.loadOccurrence(LEDGER_ID, plan.planId, due.key)?.stage,
            )
        }
    }
}

private fun manualSnapshot(): ManualExpenseRequestSnapshot =
    ManualExpenseRequestSnapshot(
        ledgerId = LEDGER_ID,
        amount = Money.ofMinor(358_000L, RECURRING_CNY),
        categoryId = CategoryId("category-food"),
        paymentAccountId = AccountId("account-pay"),
        occurredAt = Instant.parse("2026-03-15T00:00:00Z"),
        note = "",
    )

private fun testExpenseCommit(
    request: ManualExpenseRequestSnapshot,
    ids: ConfirmedManualExpenseCommitIds,
): DomainResult<ConfirmedManualExpenseCommit> {
    if (request.ledgerId != LEDGER_ID) {
        return DomainResult.Failure(com.unifiedledger.domain.DomainViolation.InvalidOrdinaryExpense)
    }
    val postingSet =
        requireDomainValue(
            PostingSet.create(
                ids.expenseIds.postingSetId,
                listOf(
                    Posting(
                        ids.expenseIds.expensePostingId,
                        AccountId(request.categoryId.value),
                        request.amount,
                    ),
                    Posting(
                        ids.expenseIds.paymentPostingId,
                        request.paymentAccountId,
                        Money.ofMinor(-request.amount.minorUnits, request.amount.currency),
                    ),
                ),
            ),
        )
    val formal =
        requireDomainValue(
            FormalTransaction.create(
                transaction =
                    Transaction(
                        id = ids.expenseIds.transactionId,
                        ledgerId = request.ledgerId,
                        kind = TransactionKind.EXPENSE,
                        currentVersionId = ids.expenseIds.versionId,
                    ),
                versions =
                    listOf(
                        TransactionVersion(
                            id = ids.expenseIds.versionId,
                            transactionId = ids.expenseIds.transactionId,
                            versionNumber = 1,
                            postingSetId = ids.expenseIds.postingSetId,
                            times = TransactionTimes.collapsed(request.occurredAt),
                        ),
                    ),
                postingSets = listOf(postingSet),
            ),
        )
    return DomainResult.Success(ConfirmedManualExpenseCommit(ids.confirmationId, formal))
}

private fun <T> requireDomainValue(result: DomainResult<T>): T =
    when (result) {
        is DomainResult.Success -> result.value
        is DomainResult.Failure -> error("domain failure: ${result.violation}")
    }

private fun <T> requireSuccess(result: RecurringBillOperationResult<T>): T =
    when (result) {
        is RecurringBillOperationResult.Success -> result.value
        is RecurringBillOperationResult.Rejected -> error("operation rejected: ${result.failure}")
    }

private fun newIdSource(): ConfirmedManualExpenseIdSource {
    val counter = AtomicInteger(1)
    return ConfirmedManualExpenseIdSource {
        val n = counter.getAndIncrement()
        ConfirmedManualExpenseCommitIds(
            confirmationId = ConfirmationId("confirmation-$n"),
            expenseIds =
                AssetPaidOrdinaryExpenseIds(
                    transactionId = TransactionId("tx-expense-$n"),
                    versionId = TransactionVersionId("version-expense-$n"),
                    postingSetId = PostingSetId("posting-set-expense-$n"),
                    expensePostingId = PostingId("posting-expense-$n"),
                    paymentPostingId = PostingId("posting-payment-$n"),
                ),
        )
    }
}

private class RecurringHarness(
    val driver: JdbcSqliteDriver,
    private val factory: ConfirmedExpenseTransactionFactory,
) : AutoCloseable {
    val database = LedgerDatabase(driver)
    val store = SqlDelightRecurringBillStore(database)
    val clock = LedgerClock { NOW }
    val resolver = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database))
    val idSource = newIdSource()
    val expensePort = SqlDelightConfirmedManualExpenseCommitPort(database, driver)
    val operations =
        RecurringBillOperations(
            store = store,
            clock = clock,
            executeConfirmed = ExecuteConfirmedManualExpense(expensePort, idSource, factory),
            resolver = resolver,
        )

    init {
        driver.execute(
            null,
            "INSERT INTO catalog_account(ledger_id, account_id, name, kind, currency_code, " +
                "currency_precision, owned_by_user, real_account, system_role, hidden, active) VALUES " +
                "('ledger-a','account-pay','支付账户','ASSET','CNY',2,1,1,NULL,0,1)," +
                "('ledger-a','account-expense','费用账户','EXPENSE','CNY',2,0,0,NULL,0,1)",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO catalog_category(ledger_id, category_id, kind, parent_id, posting_account_id, active) " +
                "VALUES ('ledger-a','category-food','EXPENSE',NULL,NULL,1)",
            0,
        )
    }

    fun planInput(
        planId: RecurringBillPlanId = PLAN_ID,
        anchorDate: RecurringBillDate = TODAY_DATE,
        amountKind: RecurringBillAmountKind = RecurringBillAmountKind.FIXED,
        handlingMode: RecurringBillHandlingMode = RecurringBillHandlingMode.REMIND_ONLY,
        autoPostAuthorized: Boolean = false,
        paused: Boolean = false,
    ): RecurringBillPlanInput =
        RecurringBillPlanInput(
            ledgerId = LEDGER_ID,
            planId = planId,
            name = "房租",
            cadence = RecurringBillCadence.MONTHLY,
            anchorDate = anchorDate,
            amountKind = amountKind,
            fixedAmount =
                if (amountKind == RecurringBillAmountKind.FIXED) {
                    Money.ofMinor(358_000L, RECURRING_CNY)
                } else {
                    null
                },
            currency = RECURRING_CNY,
            handlingMode = handlingMode,
            autoPostAuthorized = autoPostAuthorized,
            paused = paused,
            effectiveFrom = anchorDate,
            paymentAccountId = AccountId("account-pay"),
            categoryId = CategoryId("category-food"),
            note = "",
        )

    fun createPlan(
        planId: RecurringBillPlanId = PLAN_ID,
        anchorDate: RecurringBillDate = TODAY_DATE,
        amountKind: RecurringBillAmountKind = RecurringBillAmountKind.FIXED,
    ): RecurringBillPlanRecord =
        requireSuccess(
            operations.createPlan(
                planInput(
                    planId = planId,
                    anchorDate = anchorDate,
                    amountKind = amountKind,
                ),
            ),
        )

    fun refresh(
        planId: RecurringBillPlanId,
        expectedAutoPostEligible: Boolean? = null,
    ): List<RecurringBillOccurrenceRecord> {
        val occurrences =
            requireSuccess(
                operations.refreshOccurrences(
                    RefreshRecurringBillOccurrencesRequest(
                        ledgerId = LEDGER_ID,
                        planId = planId,
                        windowStart = RecurringBillDate(2026, 3, 1),
                        windowEnd = RecurringBillDate(2026, 3, 31),
                        today = TODAY_DATE,
                    ),
                ),
            )
        if (expectedAutoPostEligible != null) {
            occurrences.forEach { occurrence ->
                assertEquals(
                    expectedAutoPostEligible,
                    occurrence.autoPostEligible,
                    "unexpected auto-post eligibility for ${occurrence.key}",
                )
            }
        }
        return occurrences
    }

    override fun close() {
        driver.close()
    }

    companion object {
        fun inMemory(factory: ConfirmedExpenseTransactionFactory): RecurringHarness {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            LedgerDatabase.Schema.create(driver)
            configureSqliteConnection(driver)
            return RecurringHarness(driver, factory)
        }

        fun file(
            path: Path,
            factory: ConfirmedExpenseTransactionFactory,
        ): RecurringHarness {
            val driver = JdbcSqliteDriver("jdbc:sqlite:${path.absolutePathString()}", migrationSqliteProperties())
            LedgerDatabase.Schema.create(driver)
            configureSqliteConnection(driver)
            return RecurringHarness(driver, factory)
        }
    }
}

private val LEDGER_ID = LedgerId("ledger-a")
private val PLAN_ID = RecurringBillPlanId("plan-1")
private val RECURRING_CNY = CurrencyUnit("CNY", 2)
private val TODAY_DATE = RecurringBillDate(2026, 3, 15)
private val NOW: Instant = Instant.parse("2026-03-15T04:00:00Z")

private val TEST_FACTORY =
    ConfirmedExpenseTransactionFactory { request, ids ->
        testExpenseCommit(request, ids)
    }

private val THROWING_FACTORY =
    ConfirmedExpenseTransactionFactory { _, _ ->
        error("injected formal factory failure")
    }
