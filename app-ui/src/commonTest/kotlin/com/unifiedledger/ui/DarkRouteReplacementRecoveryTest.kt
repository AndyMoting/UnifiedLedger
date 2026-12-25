package com.unifiedledger.ui

import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DARK_IMPORT_UNKNOWN_SAFETY_WARNING
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementExecutionResult
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationSnapshot
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkRouteReplacementRecoveryTest {
    @Test
    fun unknownCommitFreezesRequestAndManualRecheckHandlesAbsentUnavailableAndReceipt() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val busy = mutableListOf<Boolean>()
            val controller = darkRouteTransferController(gateway, busy = busy, replaced = replaced)
            gateway.executeHandler = { throw IllegalStateException("commit transport lost") }
            controller.selectTransferAccount(darkRouteOtherAccount)

            controller.confirmReplacement()

            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            assertEquals(ImportRequestId("route-req-1"), frozen.identity.requestId)
            assertEquals("content-hash-1", frozen.expectedContentHash)
            assertEquals(1, frozen.expectedLatestRouteSequence)
            assertEquals(darkRouteVersionId, frozen.expectedCurrentVersionId)
            assertEquals(darkRouteCreatedAt, frozen.createdAt)
            assertEquals(ImportRouteReplacementTarget.CompleteOwnTransfer(darkRouteObservedAccount, darkRouteOtherAccount), frozen.target)
            assertTrue(controller.submitUnknown)
            assertFalse(controller.submitting)
            assertFalse(controller.receipt != null)
            assertEquals(DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE, controller.commitMessage)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertTrue(gateway.recheckCalls.isEmpty())
            assertTrue(replaced.isEmpty())
            assertFalse(controller.canConfirm)
            assertTrue(controller.canRecheck)

            controller.confirmReplacement()
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)

            gateway.recheckHandler = { ImportRouteReplacementCommitResolution.Absent }
            controller.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
            assertSame(frozen, gateway.recheckCalls.single())
            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertEquals(RouteReplacementCheckOutcome.ABSENT, controller.checkOutcome)
            assertNotNull(controller.recheckMessage)
            assertTrue(controller.recheckMessage!!.contains("尚未查到"))
            assertTrue(replaced.isEmpty())
            assertEquals(1, gateway.requestIdCalls)

            gateway.recheckHandler = { ImportRouteReplacementCommitResolution.Unavailable }
            controller.recheckReplacement()
            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertEquals(RouteReplacementCheckOutcome.UNAVAILABLE, controller.checkOutcome)
            assertNotNull(controller.recheckMessage)
            assertEquals(2, gateway.recheckCalls.size)
            assertEquals(1, gateway.requestIdCalls)

            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1"))
            }
            controller.recheckReplacement()
            assertFalse(controller.submitUnknown)
            assertFalse(controller.rechecking)
            assertEquals(darkRouteTransferReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertSame(frozen, controller.retainedRequest)
            assertEquals(RouteReplacementCheckOutcome.NONE, controller.checkOutcome)
            assertNull(controller.recheckMessage)
            assertEquals(3, gateway.recheckCalls.size)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(busy.first())
            assertFalse(busy.last())
        }

    @Test
    fun recheckSnapshotConflictIsTerminalAndNeverRetries() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val controller = darkRouteTransferController(gateway, replaced = replaced)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()
            val frozen = controller.retainedRequest
            assertNotNull(frozen)

            gateway.recheckHandler = { ImportRouteReplacementCommitResolution.SnapshotConflict }
            controller.recheckReplacement()

            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertTrue(controller.stale)
            assertTrue(controller.notice is RouteReplacementNotice.RequestIdentityConflict)
            assertFalse(controller.canConfirm)
            assertFalse(controller.canRecheck)
            assertTrue(replaced.isEmpty())
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertEquals(1, gateway.recheckCalls.size)

            controller.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
        }

    @Test
    fun staleRejectionRequiresExplicitPreviewReload() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller = darkRouteTransferController(gateway)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.routeStale(request.candidateId)),
                )
            }
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()

            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertTrue(controller.stale)
            assertTrue(controller.notice is RouteReplacementNotice.Stale)
            assertFalse(controller.canConfirm)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)

            controller.loadPreview(darkRouteTransactionId)
            assertFalse(controller.stale)
            assertNull(controller.notice)
            assertNull(controller.retainedRequest)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)
            controller.selectTransferAccount(darkRouteOtherAccount)
            assertTrue(controller.canConfirm)
            assertEquals(2, gateway.previewCalls.size)
        }

    @Test
    fun typedRejectionAllowsCorrectedChoiceWithFreshExplicitRequestId() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller = darkRouteTransferController(gateway)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(request.candidateId)),
                )
            }
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()

            assertTrue(controller.notice is RouteReplacementNotice.Rejected)
            assertFalse(controller.stale)
            assertNull(controller.retainedRequest)
            assertFalse(controller.submitUnknown)
            assertTrue(controller.canConfirm)
            assertEquals(1, gateway.requestIdCalls)

            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(darkRouteTransferReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()
            assertEquals(2, gateway.requestIdCalls)
            assertEquals(
                listOf(ImportRequestId("route-req-1"), ImportRequestId("route-req-2")),
                gateway.executeCalls.map { it.identity.requestId },
            )
            assertEquals(darkRouteTransferReceipt("route-req-2"), controller.receipt)
        }

    @Test
    fun notSentIsProvedNoWriteAndPermitsFreshExplicitConfirmation() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller = darkRouteTransferController(gateway)
            gateway.executeHandler = { DarkRouteReplacementExecutionResult.NotSent("本次提交未发出") }
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()

            assertEquals(RouteReplacementNotice.NotSent, controller.notice)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertEquals("本次提交未发出", controller.commitMessage)
            assertTrue(controller.canConfirm)
            assertEquals(1, gateway.requestIdCalls)
        }

    @Test
    fun confirmCancellationAfterDispatchPreservesFrozenRequestUnknownAndBlocksDismiss() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val controller = darkRouteTransferController(gateway, replaced = replaced)
            gateway.executeHandler = { throw CancellationException("commit cancelled") }
            controller.selectTransferAccount(darkRouteOtherAccount)

            assertFailsWith<CancellationException> { controller.confirmReplacement() }

            assertFalse(controller.submitting)
            assertTrue(controller.submitUnknown)
            assertTrue(controller.hasUnresolvedOperation)
            assertFalse(controller.canDismiss)
            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            assertEquals(ImportRequestId("route-req-1"), frozen.identity.requestId)
            assertEquals(darkRouteTransferPreviewResult().preview, controller.preview)
            assertFalse(controller.canConfirm)
            assertTrue(controller.canRecheck)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(replaced.isEmpty())

            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1"))
            }
            controller.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
            assertSame(frozen, gateway.recheckCalls.single())
            assertFalse(controller.submitUnknown)
            assertTrue(controller.canDismiss)
            assertEquals(darkRouteTransferReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertEquals(1, gateway.requestIdCalls)
        }

    @Test
    fun confirmCancellationBeforeDispatchReleasesFreezeAndAllowsRetry() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val store = DarkRouteReplacementFrozenOperationStore()
            val controller = darkRouteTransferController(gateway, replaced = replaced, operationStore = store)
            gateway.preDispatchHook = { throw CancellationException("cancelled before dispatch") }
            controller.selectTransferAccount(darkRouteOtherAccount)

            assertFailsWith<CancellationException> { controller.confirmReplacement() }

            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertNull(store.snapshot)
            assertTrue(controller.canDismiss)
            assertTrue(controller.canConfirm)
            assertEquals(DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE, controller.commitMessage)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
            assertTrue(replaced.isEmpty())

            gateway.preDispatchHook = null
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(darkRouteTransferReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()
            assertEquals(darkRouteTransferReceipt("route-req-2"), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertEquals(2, gateway.requestIdCalls)
        }

    @Test
    fun recheckOnDifferentLedgerDoesNotMutateItAndPreservesFrozenRequest() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val store = DarkRouteReplacementFrozenOperationStore()
            val controller = darkRouteTransferController(gateway, replaced = replaced, operationStore = store)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()
            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            val recheckCallsBefore = gateway.recheckCalls.size

            gateway.ledgerId = LedgerId("ledger-other")
            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1"))
            }
            controller.recheckReplacement()

            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertFalse(controller.canDismiss)
            assertTrue(controller.canRecheck)
            assertEquals(RouteReplacementCheckOutcome.UNAVAILABLE, controller.checkOutcome)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, controller.commitMessage)
            assertEquals(recheckCallsBefore, gateway.recheckCalls.size)
            assertTrue(replaced.isEmpty())
            assertNull(controller.receipt)
            assertEquals(1, gateway.requestIdCalls)
            assertNotNull(store.snapshot)

            // Back on the original ledger, the same frozen request resolves cleanly.
            gateway.ledgerId = darkRouteLedgerId
            controller.recheckReplacement()
            assertFalse(controller.submitUnknown)
            assertTrue(controller.canDismiss)
            assertEquals(darkRouteTransferReceipt("route-req-1"), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertNull(store.snapshot)
        }

    @Test
    fun frozenRecoveryUiIsReachableWithoutPreviewAndLinkedRefundShowsFrozenTarget() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val transferReq =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(darkRouteLedgerId, ImportRequestId("route-frozen-transfer")),
                    candidateId = darkRouteCandidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = darkRouteVersionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(darkRouteObservedAccount, darkRouteOtherAccount),
                    createdAt = darkRouteCreatedAt,
                )
            val store =
                DarkRouteReplacementFrozenOperationStore(
                    DarkRouteReplacementFrozenOperationSnapshot(
                        request = transferReq,
                        transactionId = null,
                        preview = null,
                        previewGeneration = 3,
                    ),
                )
            val noPreview =
                DarkRouteReplacementController(
                    gateway = gateway,
                    operationStore = store,
                )
            assertTrue(noPreview.entryVisible)
            assertTrue(noPreview.frozenRecoveryVisible)
            assertTrue(noPreview.submitUnknown)
            assertNull(noPreview.preview)
            assertTrue(noPreview.canRecheck)
            assertFalse(noPreview.canDismiss)
            assertEquals("route-frozen-transfer", noPreview.frozenRequestIdText)
            assertTrue(noPreview.frozenTargetLines.any { it.contains(darkRouteObservedAccount.value) })
            assertEquals(RouteReplacementTargetDraft.Transfer(darkRouteOtherAccount), noPreview.targetDraft)

            // LinkedRefund frozen restore populates the original-expense target directly.
            val original = TransactionId("original-expense-1")
            val refundReq =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(darkRouteLedgerId, ImportRequestId("route-frozen-refund")),
                    candidateId = darkRouteCandidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = darkRouteVersionId,
                    target = ImportRouteReplacementTarget.LinkedRefund(original, darkRouteObservedAccount),
                    createdAt = darkRouteCreatedAt,
                )
            val refundStore =
                DarkRouteReplacementFrozenOperationStore(
                    DarkRouteReplacementFrozenOperationSnapshot(
                        request = refundReq,
                        transactionId = darkRouteTransactionId,
                        preview = darkRouteRefundPreview(),
                        previewGeneration = 3,
                    ),
                )
            val refundController =
                DarkRouteReplacementController(
                    gateway = gateway,
                    operationStore = refundStore,
                )
            assertEquals(RouteReplacementTargetDraft.LinkedRefund(original), refundController.targetDraft)
            assertTrue(refundController.frozenTargetLines.any { it.contains(original.value) })
            assertTrue(refundController.refundCandidatesLoaded)
            assertTrue(refundController.canRecheck)
            assertTrue(refundController.entryVisible)
            assertFalse(refundController.canDismiss)
        }

    @Test
    fun unknownCommitBlocksDismissAndRestoresFrozenRequestThroughStore() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val store = DarkRouteReplacementFrozenOperationStore()
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            val controller = darkRouteTransferController(gateway, replaced = replaced, operationStore = store)
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()

            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            assertTrue(controller.submitUnknown)
            assertFalse(controller.canDismiss)
            assertTrue(controller.hasUnresolvedOperation)
            assertNotNull(store.snapshot)
            assertEquals(1, gateway.requestIdCalls)

            val restored =
                DarkRouteReplacementController(
                    gateway = gateway,
                    onReplaced = { replaced += 1 },
                    operationStore = store,
                )
            assertTrue(restored.submitUnknown)
            assertFalse(restored.canDismiss)
            assertTrue(restored.hasUnresolvedOperation)
            assertEquals(frozen, restored.retainedRequest)
            assertEquals(darkRouteTransactionId, restored.transactionId)
            assertTrue(restored.entryVisible)
            assertEquals(darkRouteTransferPreviewResult().preview, restored.preview)
            assertTrue(restored.canRecheck)
            assertFalse(restored.canConfirm)
            assertEquals(1, gateway.requestIdCalls)

            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1"))
            }
            restored.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
            assertSame(frozen, gateway.recheckCalls.single())
            assertEquals(1, gateway.requestIdCalls)
            assertFalse(restored.submitUnknown)
            assertTrue(restored.canDismiss)
            assertEquals(darkRouteTransferReceipt(), restored.receipt)
            assertEquals(listOf(1), replaced)
            assertNull(store.snapshot)
        }

    @Test
    fun recheckCancellationKeepsPendingFrozenRequest() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller = darkRouteTransferController(gateway)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.selectTransferAccount(darkRouteOtherAccount)
            controller.confirmReplacement()
            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            gateway.recheckHandler = { throw CancellationException("recheck cancelled") }

            assertFailsWith<CancellationException> { controller.recheckReplacement() }

            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertFalse(controller.rechecking)
            assertTrue(controller.canRecheck)
        }
}
