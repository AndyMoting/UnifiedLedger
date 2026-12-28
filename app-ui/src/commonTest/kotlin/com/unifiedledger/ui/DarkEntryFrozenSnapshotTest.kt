package com.unifiedledger.ui

import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.ExactDecimalRate
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountSource
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.shell.DARK_RECHECK_ABSENT_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECHECK_CONFIRMED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECHECK_CONFLICT_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECHECK_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryDispatchPhase
import com.unifiedledger.ui.shell.DarkEntryFrozenSnapshot
import com.unifiedledger.ui.shell.DarkEntryFrozenUnknown
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntryRecheckOutcome
import com.unifiedledger.ui.shell.DarkEntryRecheckResult
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.InMemoryDarkEntryFrozenSnapshotStore
import com.unifiedledger.ui.shell.UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.toSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkEntryFrozenSnapshotTest {
    @Test
    fun refundUnknownCommitFreezesRequestIdAndFingerprintUntilRecheckConfirms() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val requestId = RequestId("req-refund-1")
            val fingerprint = "sha256:refund-fp"
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(requestId, fingerprint),
                )
            val controller = DarkEntryController(gateway)
            controller.load()

            val first =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(first)
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertEquals(requestId, frozen.requestId)
            assertEquals(fingerprint, frozen.attemptedFingerprint)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)

            // A blocked re-submit must never call the gateway or mint a new request id.
            val blocked =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(blocked)
            assertEquals(1, gateway.requests.size)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Absent
            assertEquals(DarkEntryRecheckOutcome.Absent, controller.recheckUnknown())
            assertEquals(requestId to fingerprint, gateway.refundRecheckCalls.last())
            assertEquals(DARK_RECHECK_ABSENT_MESSAGE, controller.recheckMessage)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)

            gateway.refundRecheckResult = DarkEntryRecheckResult.SnapshotConflict
            assertEquals(DarkEntryRecheckOutcome.SnapshotConflict, controller.recheckUnknown())
            assertEquals(DARK_RECHECK_CONFLICT_MESSAGE, controller.recheckMessage)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Unavailable
            assertEquals(DarkEntryRecheckOutcome.Unavailable, controller.recheckUnknown())
            assertEquals(DARK_RECHECK_UNAVAILABLE_MESSAGE, controller.recheckMessage)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)

            // The exact same frozen identity is used on every manual re-check.
            assertEquals(3, gateway.refundRecheckCalls.size)
            assertTrue(gateway.refundRecheckCalls.all { it == (requestId to fingerprint) })

            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(DARK_RECHECK_CONFIRMED_MESSAGE, controller.recheckMessage)
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)

            gateway.submitResult = DarkEntrySubmitResult.Success
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                ),
            )
            assertEquals(2, gateway.requests.size)
        }

    @Test
    fun dismissalResetAndLedgerSwitchCannotClearFrozenUnknownCommit() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-1"), "sha256:fp"),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("5.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                originalTransactionId = darkEntryOriginalId,
            )
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertFalse(controller.canDismiss)

            // Dismissal must never release a frozen request identity or allow a fresh request id.
            controller.dismissUnknownCommit()
            assertEquals(frozen, controller.frozenUnknown)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)
            assertFalse(controller.canDismiss)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                ),
            )
            assertEquals(1, gateway.requests.size)

            // Reset and ledger reload cannot clear frozen state either.
            controller.reset()
            assertNotNull(controller.options)
            assertEquals(frozen, controller.frozenUnknown)
            gateway.options = darkEntryOptions().copy(ledgerId = LedgerId("ledger-other"))
            controller.load()
            assertEquals(frozen, controller.frozenUnknown)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)

            // Only an explicit manual recheck that confirms the landing releases the identity.
            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(RequestId("req-1") to "sha256:fp", gateway.refundRecheckCalls.single())
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertTrue(controller.canDismiss)

            controller.reset()
            assertNull(controller.options)
            assertNull(controller.frozenUnknown)
        }

    @Test
    fun frozenSnapshotRoundTripRehydratesRequestIdAndBlocksFreshSubmit() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-snap"), "sha256:fp"),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("5.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                originalTransactionId = darkEntryOriginalId,
            )
            val snapshot = assertNotNull(controller.frozenSnapshot)
            assertIs<DarkEntryFrozenSnapshot.Refund>(snapshot)
            val decoded = assertNotNull(DarkEntryFrozenSnapshot.decodeOrNull(snapshot.encode()))
            assertEquals(snapshot, decoded)
            assertEquals(snapshot, snapshot.toFrozenUnknown()?.toSnapshot(darkEntryLedgerId))

            // Activity recreation: the restored controller immediately rehydrates the frozen lock.
            val restoredGateway = DarkEntryFakeGateway(darkEntryOptions())
            restoredGateway.submitResult = DarkEntrySubmitResult.Success
            val restored = DarkEntryController(restoredGateway, initialFrozenSnapshot = decoded)
            assertFalse(restored.canDismiss)
            val rehydrated = assertIs<DarkEntryFrozenUnknown.Refund>(restored.frozenUnknown)
            assertEquals(RequestId("req-snap"), rehydrated.requestId)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                restored.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                ),
            )
            restored.load()
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                restored.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                ),
            )
            assertEquals(0, restoredGateway.requests.size)

            restoredGateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, restored.recheckUnknown())
            assertEquals(RequestId("req-snap") to "sha256:fp", restoredGateway.refundRecheckCalls.single())
            assertNull(restored.frozenUnknown)
            assertTrue(restored.canDismiss)
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                restored.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                ),
            )
            assertEquals(1, restoredGateway.requests.size)
        }

    @Test
    fun lendingFrozenSnapshotRoundTripPreservesExactSnapshot() =
        runBlocking<Unit> {
            val frozenSnapshot = darkEntryLendSnapshot()
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Lending(RequestId("req-lend-snap"), frozenSnapshot),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.LEND,
                draft = DarkExpressionDraft("100.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                counterpartyId = darkEntryCounterpartyId,
                note = "借出",
            )
            val snapshot = assertIs<DarkEntryFrozenSnapshot.Lending>(controller.frozenSnapshot)
            assertEquals(frozenSnapshot, snapshot.snapshot)
            val decoded = assertNotNull(DarkEntryFrozenSnapshot.decodeOrNull(snapshot.encode()))
            assertEquals(snapshot, decoded)
            val restoredGateway = DarkEntryFakeGateway(darkEntryOptions())
            restoredGateway.submitResult = DarkEntrySubmitResult.Success
            val restored = DarkEntryController(restoredGateway, initialFrozenSnapshot = decoded)
            val rehydrated = assertIs<DarkEntryFrozenUnknown.Lending>(restored.frozenUnknown)
            assertEquals(RequestId("req-lend-snap"), rehydrated.requestId)
            assertEquals(frozenSnapshot, rehydrated.snapshot)
            assertFalse(restored.canDismiss)
            restored.load()
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                restored.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                ),
            )
            assertEquals(0, restoredGateway.requests.size)
            restoredGateway.lendingRecheckResult = DarkEntryRecheckResult.SnapshotConflict
            assertEquals(DarkEntryRecheckOutcome.SnapshotConflict, restored.recheckUnknown())
            assertEquals(RequestId("req-lend-snap") to frozenSnapshot, restoredGateway.lendingRecheckCalls.single())
            assertIs<DarkEntryFrozenUnknown.Lending>(restored.frozenUnknown)
        }

    @Test
    fun frozenSnapshotStoreIsLedgerScopedAndRestoresFrozenLockOnLoad() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-store"), "sha256:fp"),
                )
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("5.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                originalTransactionId = darkEntryOriginalId,
            )
            val saved = assertNotNull(store.read(darkEntryLedgerId))
            assertEquals(RequestId("req-store"), saved.toFrozenUnknown()?.requestId)
            assertNull(store.read(LedgerId("ledger-other")))

            val reopenedGateway = DarkEntryFakeGateway(darkEntryOptions())
            reopenedGateway.submitResult = DarkEntrySubmitResult.Success
            val reopened = DarkEntryController(reopenedGateway, frozenSnapshotStore = store)
            // The pending snapshot is restored unconditionally at controller init.
            assertTrue(reopened.hasUnknownCommit)
            assertEquals(RequestId("req-store"), reopened.frozenUnknown?.requestId)
            reopened.load()
            assertTrue(reopened.hasUnknownCommit)
            assertEquals(RequestId("req-store"), reopened.frozenUnknown?.requestId)
            assertFalse(reopened.canDismiss)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                reopened.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                ),
            )
            assertEquals(0, reopenedGateway.requests.size)

            reopenedGateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, reopened.recheckUnknown())
            assertNull(store.read(darkEntryLedgerId))
            assertNull(reopened.frozenUnknown)
            assertTrue(reopened.canDismiss)
        }

    @Test
    fun lendingUnknownCommitFreezesSnapshotAndRechecksByExactSnapshot() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val requestId = RequestId("req-lend-1")
            val lendSnapshot = darkEntryLendSnapshot(requestId = "req-lend-1")
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Lending(requestId, lendSnapshot),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            val first =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                    note = "借出",
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(first)
            val frozen = assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(requestId, frozen.requestId)
            assertEquals(lendSnapshot, frozen.snapshot)
            assertEquals(ManualLendingBehavior.LEND, frozen.snapshot.behavior)
            assertEquals(1, gateway.requests.size)

            // Re-submit is blocked; no new request or request id.
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                ),
            )
            assertEquals(1, gateway.requests.size)

            gateway.lendingRecheckResult = DarkEntryRecheckResult.SnapshotConflict
            assertEquals(DarkEntryRecheckOutcome.SnapshotConflict, controller.recheckUnknown())
            assertEquals(requestId to lendSnapshot, gateway.lendingRecheckCalls.single())
            assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(DARK_RECHECK_CONFLICT_MESSAGE, controller.recheckMessage)

            gateway.lendingRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertTrue(gateway.lendingRecheckCalls.all { it == (requestId to lendSnapshot) })
        }

    @Test
    fun collectUnknownCommitFreezesCollectSnapshot() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            val collectSnapshot = darkEntryLendSnapshot(behavior = ManualLendingBehavior.COLLECT)
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Lending(RequestId("req-collect-1"), collectSnapshot),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.COLLECT,
                draft = DarkExpressionDraft("100.00"),
                categoryId = null,
                accountId = darkEntryAccountId,
                counterpartyId = darkEntryCounterpartyId,
                interestCategoryId = darkEntryInterestCategoryId,
            )
            val frozen = assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(RequestId("req-collect-1"), frozen.requestId)
            assertEquals(ManualLendingBehavior.COLLECT, frozen.snapshot.behavior)
            assertEquals(darkEntryInterestCategoryId, frozen.snapshot.interestCategoryId)
        }

    @Test
    fun preDispatchCancellationReleasesTemporaryFreezeAndNeverLeavesStaleStoreEntry() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = DarkEntryPreparedGateway(darkEntryLedgerId)
            gateway.options = darkEntryOptions()
            gateway.store = store
            gateway.mode = DarkEntryPreparedGateway.Mode.CANCEL_BEFORE_DISPATCH
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()

            val cancelled = assertFailsWith<CancellationException> { darkRefundSubmit(controller) }
            assertEquals("pre-dispatch-cancel", cancelled.message)
            // The temporary freeze was persisted before the dispatch boundary...
            assertNotNull(gateway.observedStoreSnapshotBeforeDispatch)
            assertEquals(
                RequestId("req-1"),
                gateway.observedStoreSnapshotBeforeDispatch?.toFrozenUnknown()?.requestId,
            )
            // ...and released because the write was never dispatched.
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertFalse(controller.hasUnknownCommit)
            assertTrue(controller.canDismiss)
            assertNull(store.read(darkEntryLedgerId))
            assertNull(controller.frozenSnapshot)
            assertEquals(listOf(RequestId("req-1")), gateway.preparedRequestIds)

            gateway.mode = DarkEntryPreparedGateway.Mode.SUCCESS
            assertEquals(DarkEntrySubmitOutcome.Success, darkRefundSubmit(controller))
            assertEquals(listOf(RequestId("req-1"), RequestId("req-2")), gateway.preparedRequestIds)

            gateway.mode = DarkEntryPreparedGateway.Mode.FAIL_BEFORE_DISPATCH
            val failed = assertIs<DarkEntrySubmitOutcome.Rejected>(darkRefundSubmit(controller))
            assertTrue(failed.message.contains("没有保存成功"))
            assertNull(controller.frozenUnknown)
            assertNull(store.read(darkEntryLedgerId))
            assertTrue(controller.canDismiss)
        }

    @Test
    fun postDispatchCancellationRetainsFrozenRefundIdentityAndRetryCannotMintNewRequest() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = DarkEntryPreparedGateway(darkEntryLedgerId)
            gateway.options = darkEntryOptions()
            gateway.store = store
            gateway.mode = DarkEntryPreparedGateway.Mode.CANCEL_AFTER_DISPATCH
            val savedSnapshots = mutableListOf<DarkEntryFrozenSnapshot?>()
            val controller =
                DarkEntryController(
                    gateway = gateway,
                    frozenSnapshotStore = store,
                    onFrozenSnapshotChanged = { snapshot -> savedSnapshots += snapshot },
                )
            controller.load()

            val cancelled = assertFailsWith<CancellationException> { darkRefundSubmit(controller) }
            assertEquals("post-dispatch-cancel", cancelled.message)
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertEquals(RequestId("req-1"), frozen.requestId)
            assertEquals("sha256:req-1", frozen.attemptedFingerprint)
            assertFalse(controller.canDismiss)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)
            assertEquals(RequestId("req-1"), savedSnapshots.last()?.toFrozenUnknown()?.requestId)
            val stored = assertNotNull(store.read(darkEntryLedgerId))
            assertEquals(RequestId("req-1"), stored.toFrozenUnknown()?.requestId)
            assertEquals(
                RequestId("req-1"),
                gateway.observedStoreSnapshotBeforeDispatch?.toFrozenUnknown()?.requestId,
            )
            assertEquals(DarkEntryDispatchPhase.DISPATCHED, gateway.observedPhase)

            // A retry must never mint R2 or re-enter the gateway.
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(darkRefundSubmit(controller))
            assertEquals(listOf(RequestId("req-1")), gateway.preparedRequestIds)
            assertEquals(listOf(RequestId("req-1")), gateway.executedRequestIds)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(RequestId("req-1") to "sha256:req-1", gateway.refundRecheckCalls.single())
            assertNull(controller.frozenUnknown)
            assertNull(store.read(darkEntryLedgerId))
            assertTrue(controller.canDismiss)
        }

    @Test
    fun postDispatchFailureAfterLendingCancellationRetainsFrozenSnapshot() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = DarkEntryPreparedGateway(darkEntryLedgerId)
            gateway.options = darkEntryOptions()
            gateway.store = store
            gateway.mode = DarkEntryPreparedGateway.Mode.CANCEL_AFTER_DISPATCH
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()

            val cancelled =
                assertFailsWith<CancellationException> {
                    controller.submit(
                        kind = DarkEntryKind.LEND,
                        draft = DarkExpressionDraft("100.00"),
                        categoryId = null,
                        accountId = darkEntryAccountId,
                        counterpartyId = darkEntryCounterpartyId,
                        note = "借出",
                    )
                }
            assertEquals("post-dispatch-cancel", cancelled.message)
            val frozen = assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(RequestId("req-1"), frozen.requestId)
            assertEquals(ManualLendingBehavior.LEND, frozen.snapshot.behavior)
            assertEquals(10_000L, frozen.snapshot.amount.minorUnits)
            val stored = assertIs<DarkEntryFrozenSnapshot.Lending>(assertNotNull(store.read(darkEntryLedgerId)))
            assertEquals(RequestId("req-1"), stored.toFrozenUnknown()?.requestId)
            assertFalse(controller.canDismiss)

            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                ),
            )
            assertEquals(1, gateway.preparedRequestIds.size)
            assertEquals(1, gateway.executedRequestIds.size)
        }

    @Test
    fun postDispatchGenericFailureEntersUnknownAndRetainsFrozenIdentity() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = DarkEntryPreparedGateway(darkEntryLedgerId)
            gateway.options = darkEntryOptions()
            gateway.store = store
            gateway.mode = DarkEntryPreparedGateway.Mode.FAIL_AFTER_DISPATCH
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()

            val outcome = assertIs<DarkEntrySubmitOutcome.UnknownCommit>(darkRefundSubmit(controller))
            assertEquals(UNKNOWN_COMMIT_MESSAGE, outcome.message)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertEquals(RequestId("req-1"), frozen.requestId)
            assertNotNull(store.read(darkEntryLedgerId))
            assertFalse(controller.canDismiss)
        }

    @Test
    fun frozenRecoveryStaysReachableWhenLoadOptionsFails() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val snapshot =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = darkEntryLedgerId.value,
                    requestId = "req-frozen",
                    attemptedFingerprint = "sha256:fp",
                )
            store.write(darkEntryLedgerId, snapshot)
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.optionsResult = DarkEntryOptionsResult.Unavailable("暂时读不到")
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)

            // Restored from the store before options load is attempted.
            assertTrue(controller.hasUnknownCommit)
            val loaded = controller.load()
            assertIs<DarkEntryOptionsResult.Unavailable>(loaded)
            assertEquals("暂时读不到", controller.loadError)
            assertNull(controller.options)
            assertTrue(controller.hasUnknownCommit)
            assertEquals(snapshot, controller.frozenSnapshot)
            assertFalse(controller.canDismiss)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(darkRefundSubmit(controller))
            assertEquals(0, gateway.requests.size)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(RequestId("req-frozen") to "sha256:fp", gateway.refundRecheckCalls.single())
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertNull(store.read(darkEntryLedgerId))
            assertTrue(controller.canDismiss)
        }

    @Test
    fun frozenSnapshotRestoreValidatesVersionLedgerInnerLedgerAndGeneration() =
        runBlocking<Unit> {
            val gateway = DarkEntryFakeGateway(darkEntryOptions())
            gateway.currentLedgerId = darkEntryLedgerId

            val otherLedger =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = "ledger-other",
                    requestId = "req-other",
                    attemptedFingerprint = "sha256:fp",
                )
            val wrongLedgerController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = otherLedger,
                    ledgerGenerationKey = "gen-1",
                )
            assertNull(wrongLedgerController.frozenUnknown)
            assertTrue(wrongLedgerController.canDismiss)

            val wrongGeneration =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = darkEntryLedgerId.value,
                    requestId = "req-gen",
                    attemptedFingerprint = "sha256:fp",
                    generationKey = "gen-old",
                )
            val wrongGenerationController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = wrongGeneration,
                    ledgerGenerationKey = "gen-new",
                )
            assertNull(wrongGenerationController.frozenUnknown)
            assertTrue(wrongGenerationController.canDismiss)

            val mismatchedLending =
                DarkEntryFrozenSnapshot.Lending(
                    ledgerId = darkEntryLedgerId.value,
                    requestId = "req-inner",
                    snapshot = darkEntryLendSnapshot().copy(ledgerId = LedgerId("ledger-other")),
                    generationKey = "gen-1",
                )
            val innerMismatchController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = mismatchedLending,
                    ledgerGenerationKey = "gen-1",
                )
            assertNull(innerMismatchController.frozenUnknown)
            assertTrue(innerMismatchController.canDismiss)

            val emptyFingerprint =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = darkEntryLedgerId.value,
                    requestId = "req-empty",
                    attemptedFingerprint = "",
                    generationKey = "gen-1",
                )
            val emptyFingerprintController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = emptyFingerprint,
                    ledgerGenerationKey = "gen-1",
                )
            assertNull(emptyFingerprintController.frozenUnknown)
            assertTrue(emptyFingerprintController.canDismiss)

            val valid =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = darkEntryLedgerId.value,
                    requestId = "req-valid",
                    attemptedFingerprint = "sha256:fp",
                    generationKey = "gen-1",
                )
            val validController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = valid,
                    ledgerGenerationKey = "gen-1",
                )
            assertNotNull(validController.frozenUnknown)
            assertFalse(validController.canDismiss)
            assertEquals(RequestId("req-valid"), validController.frozenUnknown?.requestId)
        }

    @Test
    fun frozenSnapshotCodecSeparatesTagSeparatorsMoneyColonsStrictUtf8AndEmptyFingerprints() {
        val lendBase = darkEntryLendSnapshot()
        val singleTag =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = darkEntryLedgerId.value,
                requestId = "req-tag",
                snapshot = lendBase.copy(tagIds = setOf(TagId("a\u001Fb"))),
                generationKey = "gen-1",
            )
        val twoTags =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = darkEntryLedgerId.value,
                requestId = "req-tag",
                snapshot = lendBase.copy(tagIds = setOf(TagId("a"), TagId("b"))),
                generationKey = "gen-1",
            )
        val encodedSingle = singleTag.encode()
        val encodedTwo = twoTags.encode()
        assertTrue(encodedSingle.startsWith("L3"))
        assertNotEquals(encodedSingle, encodedTwo)
        val decodedSingle = assertIs<DarkEntryFrozenSnapshot.Lending>(DarkEntryFrozenSnapshot.decodeOrNull(encodedSingle))
        assertEquals(setOf(TagId("a\u001Fb")), decodedSingle.snapshot.tagIds)
        val decodedTwo = assertIs<DarkEntryFrozenSnapshot.Lending>(DarkEntryFrozenSnapshot.decodeOrNull(encodedTwo))
        assertEquals(setOf(TagId("a"), TagId("b")), decodedTwo.snapshot.tagIds)

        val colonCurrency = CurrencyUnit("A:B", 2)
        val colonSnapshot =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = darkEntryLedgerId.value,
                requestId = "req-money",
                snapshot =
                    lendBase.copy(
                        amount = Money.ofMinor(1_234L, colonCurrency),
                        interest = Money.ofMinor(5L, colonCurrency),
                        fee = Money.ofMinor(0L, colonCurrency),
                        totalReceived = Money.ofMinor(1_239L, colonCurrency),
                    ),
                generationKey = "gen-1",
            )
        assertEquals(colonSnapshot, DarkEntryFrozenSnapshot.decodeOrNull(colonSnapshot.encode()))

        val unicodeSnapshot =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = darkEntryLedgerId.value,
                requestId = "请求-中文",
                attemptedFingerprint = "指纹-中文",
                generationKey = "代-1",
            )
        assertEquals(unicodeSnapshot, DarkEntryFrozenSnapshot.decodeOrNull(unicodeSnapshot.encode()))

        // Invalid UTF-8 (%FF), malformed sequences and incomplete escapes fail closed.
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%FF|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%C3%28|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%E0%80%80|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%1|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%ZZ|"))

        val emptyFingerprint =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = darkEntryLedgerId.value,
                requestId = "req-empty",
                attemptedFingerprint = "",
            )
        assertNull(emptyFingerprint.toFrozenUnknown())
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull(emptyFingerprint.encode()))
    }

    @Test
    fun lendingSnapshotRoundtripsOriginalAmountAndLegacySnapshotsDecodeWithoutIt() {
        val info =
            OriginalAmountInfo(
                originalAmount = Money.ofMinor(1_000L, CurrencyUnit("USD", 2)),
                sourceReportedSettlementAmount = Money.ofMinor(7_200L, CurrencyUnit("CNY", 2)),
                channel = "channel-a",
                quotedRate = ExactDecimalRate.parse("7.2"),
                quotedRateDirection = "1 USD = 7.2 CNY",
                source = OriginalAmountSource.USER_ENTERED,
                note = "travel",
                referenceId = "ref-a",
            )
        val frozen =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = darkEntryLedgerId.value,
                requestId = "req-original",
                snapshot =
                    darkEntryLendSnapshot().copy(
                        tagIds = setOf(TagId("tag-1")),
                        originalAmountInfo = info,
                    ),
                generationKey = "gen-1",
            )
        val encoded = frozen.encode()
        assertTrue(encoded.startsWith("L3"))
        assertEquals(frozen, DarkEntryFrozenSnapshot.decodeOrNull(encoded))

        // Older L2 snapshots have no trailing original-amount field: drop the L3 field and decode
        // them honestly with null instead of treating the missing field as malformed or copying an
        // unrelated value.
        val legacy = "L2" + encoded.removePrefix("L3").substringBeforeLast("|")
        val decodedLegacy =
            assertIs<DarkEntryFrozenSnapshot.Lending>(DarkEntryFrozenSnapshot.decodeOrNull(legacy))
        assertNull(decodedLegacy.snapshot.originalAmountInfo)
        assertEquals(frozen.snapshot.copy(originalAmountInfo = null), decodedLegacy.snapshot)

        // An L3 snapshot whose present original-amount field is malformed fails closed.
        val parts = encoded.split("|")
        val malformed = (parts.dropLast(1) + "1not-a-canonical").joinToString("|")
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull(malformed))
    }
}
