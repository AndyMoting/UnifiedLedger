package com.unifiedledger.ui

import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementExecutionResult
import com.unifiedledger.ui.shell.DarkRouteReplacementPreviewResult
import com.unifiedledger.ui.shell.DarkRouteReplacementRefundCandidatesResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Feature #6B: route-replacement preview isolation, allowed one-way target shapes, explicit
 * confirm request freezing, and the manual read-only recheck of an Unknown commit.
 */
class DarkRouteReplacementPreviewTest {
    @Test
    fun notOfferedAndInvalidReadHideTheEntryWithoutFailingDetail() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller = DarkRouteReplacementController(gateway)

            gateway.previewResult = DarkRouteReplacementPreviewResult.NotOffered(ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED)
            controller.loadPreview(darkRouteTransactionId)
            assertFalse(controller.entryVisible)
            assertNull(controller.preview)
            assertNull(controller.noticeText)
            assertFalse(controller.loading)
            assertFalse(controller.canConfirm)

            gateway.previewResult =
                DarkRouteReplacementPreviewResult.InvalidRead(
                    reason = ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE,
                    message = "预览读取失败",
                )
            controller.loadPreview(darkRouteTransactionId)
            assertFalse(controller.entryVisible)
            assertNull(controller.preview)
            assertNull(controller.noticeText)
            assertFalse(controller.loading)

            gateway.previewThrow = IllegalStateException("read failed")
            controller.loadPreview(darkRouteTransactionId)
            assertFalse(controller.entryVisible)
            assertTrue(controller.previewOutcome is DarkRouteReplacementPreviewResult.InvalidRead)
            assertFalse(controller.loading)
            assertEquals(3, gateway.previewCalls.size)
        }

    @Test
    fun transferPreviewRejectsSameAccountAndUnknownAccountAndAcceptsEligibleOne() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller = darkRouteTransferController(gateway)

            assertTrue(controller.entryVisible)
            assertEquals(
                RouteReplacementTargetOptions.Loaded(
                    listOf(
                        darkRouteAccountOption(darkRouteObservedAccount, "观察账户"),
                        darkRouteAccountOption(darkRouteOtherAccount, "其它账户"),
                    ),
                ),
                controller.targetOptions,
            )
            assertFalse(controller.canConfirm)

            controller.selectTransferAccount(darkRouteObservedAccount)
            assertEquals(DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE, controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)

            controller.selectTransferAccount(AccountId("account-unknown"))
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)

            controller.selectTransferAccount(darkRouteOtherAccount)
            assertNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.Transfer(darkRouteOtherAccount), controller.targetDraft)
            assertTrue(controller.canConfirm)
        }

    @Test
    fun unwiredTransferOptionsFailClosed() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val controller =
                darkRouteTransferController(
                    gateway,
                    previewResult = darkRouteTransferPreviewResult(accounts = emptyList(), unavailable = true),
                )

            assertEquals(RouteReplacementTargetOptions.Unavailable, controller.targetOptions)
            controller.selectTransferAccount(darkRouteOtherAccount)
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)
            controller.confirmReplacement()
            assertEquals(0, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
        }

    @Test
    fun transferConfirmMintsOneRequestIdBuildsFrozenRequestAndNotifiesOnce() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val busy = mutableListOf<Boolean>()
            val replaced = mutableListOf<Int>()
            val controller = darkRouteTransferController(gateway, busy = busy, replaced = replaced)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(darkRouteTransferReceipt(request.identity.requestId.value)),
                )
            }
            controller.selectTransferAccount(darkRouteOtherAccount)

            controller.confirmReplacement()

            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            val request = gateway.executeCalls.single()
            assertEquals(darkRouteLedgerId, request.identity.ledgerId)
            assertEquals(ImportRequestId("route-req-1"), request.identity.requestId)
            assertEquals(darkRouteCandidateId, request.candidateId)
            assertEquals("content-hash-1", request.expectedContentHash)
            assertEquals(1, request.expectedLatestRouteSequence)
            assertEquals(darkRouteVersionId, request.expectedCurrentVersionId)
            assertEquals(ImportRouteReplacementTarget.CompleteOwnTransfer(darkRouteObservedAccount, darkRouteOtherAccount), request.target)
            assertEquals(darkRouteCreatedAt, request.createdAt)
            assertEquals(darkRouteTransferReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertFalse(controller.canConfirm)
            assertTrue(busy.first())
            assertFalse(busy.last())

            controller.confirmReplacement()
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertEquals(listOf(1), replaced)
        }

    @Test
    fun missingRequestIdOrTimeFailsClosedBeforeSending() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            gateway.requestIds.clear()
            val controller = darkRouteTransferController(gateway)
            controller.selectTransferAccount(darkRouteOtherAccount)

            controller.confirmReplacement()
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
            assertNotNull(controller.commitMessage)

            val timeGateway = DarkRouteScriptedGateway()
            timeGateway.createdAt = null
            val timeController = darkRouteTransferController(timeGateway)
            timeController.selectTransferAccount(darkRouteOtherAccount)
            timeController.confirmReplacement()
            assertEquals(0, timeGateway.requestIdCalls)
            assertTrue(timeGateway.executeCalls.isEmpty())
            assertNotNull(timeController.commitMessage)
        }

    @Test
    fun refundCandidatesPageBoundsFilterAndConfirmLinkedRefund() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            val firstOriginal = darkRouteRefundCandidate("original-1")
            val otherCurrency = darkRouteRefundCandidate("original-usd", currency = darkRouteUsd)
            val tooSmall = darkRouteRefundCandidate("original-small", remainingMinor = 1000L)
            val secondOriginal = darkRouteRefundCandidate("original-2")
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(firstOriginal, otherCurrency, tooSmall),
                    hasMore = true,
                )
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(secondOriginal),
                    hasMore = false,
                )
            val controller = darkRouteRefundController(gateway, replaced = replaced)

            // Opening the linked-refund mode auto-loads the first candidate page.
            assertEquals(listOf(50 to 0), gateway.refundCalls)
            assertTrue(controller.refundCandidatesLoaded)
            assertEquals(3, controller.refundCandidates.rows.size)
            assertEquals(50, controller.refundCandidates.pageOffset)
            assertTrue(controller.refundCandidates.hasMore)
            assertFalse(controller.refundCandidates.loading)

            controller.selectRefundOriginal(TransactionId(""))
            assertNotNull(controller.targetError)
            controller.selectRefundOriginal(TransactionId("original-usd"))
            assertNotNull(controller.targetError)
            controller.selectRefundOriginal(TransactionId("original-2"))
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)

            controller.selectRefundOriginal(firstOriginal.transactionId)
            assertNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.LinkedRefund(firstOriginal.transactionId), controller.targetDraft)
            assertTrue(controller.canConfirm)

            controller.loadRefundCandidates()
            assertEquals(listOf(50 to 0, 50 to 50), gateway.refundCalls)
            assertEquals(4, controller.refundCandidates.rows.size)
            assertEquals(100, controller.refundCandidates.pageOffset)
            assertFalse(controller.refundCandidates.hasMore)

            controller.loadRefundCandidates()
            assertEquals(2, gateway.refundCalls.size)

            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(darkRouteRefundReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()

            val request = gateway.executeCalls.single()
            assertEquals(ImportRequestId("route-req-1"), request.identity.requestId)
            assertEquals(
                ImportRouteReplacementTarget.LinkedRefund(
                    originalTransactionId = firstOriginal.transactionId,
                    destinationAccountId = darkRouteObservedAccount,
                ),
                request.target,
            )
            assertEquals(darkRouteRefundReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
        }

    @Test
    fun initialLinkedRefundLoadDistinguishesUnloadedFromEmptyAndAutoLoadsFirstPage() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(darkRouteRefundCandidate("original-1")),
                    hasMore = false,
                )
            val controller = darkRouteRefundController(gateway)
            assertEquals(listOf(50 to 0), gateway.refundCalls)
            assertTrue(controller.refundCandidatesLoaded)
            assertEquals(1, controller.refundCandidates.rows.size)

            val emptyGateway = DarkRouteScriptedGateway()
            emptyGateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = emptyList(),
                    hasMore = false,
                )
            val emptyController = darkRouteRefundController(emptyGateway)
            assertEquals(1, emptyGateway.refundCalls.size)
            assertTrue(emptyController.refundCandidatesLoaded)
            assertTrue(emptyController.refundCandidates.rows.isEmpty())

            // While the very first query is suspended, the result is still loading/unloaded,
            // never a completed empty result.
            val slowGateway = DarkRouteScriptedGateway()
            slowGateway.previewResult = darkRouteRefundPreviewResult()
            slowGateway.refundPages += DarkRouteReplacementRefundCandidatesResult.Loaded(emptyList(), false)
            slowGateway.refundGate = CompletableDeferred()
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val slowController = DarkRouteReplacementController(slowGateway)
            val job = scope.async { slowController.loadPreview(darkRouteTransactionId) }
            assertTrue(slowController.refundCandidates.loading)
            assertFalse(slowController.refundCandidatesLoaded)
            assertEquals(1, slowGateway.refundCalls.size)
            slowGateway.refundGate?.complete(Unit)
            job.await()
            assertFalse(slowController.refundCandidates.loading)
            assertTrue(slowController.refundCandidatesLoaded)
            scope.cancel()
        }

    @Test
    fun linkedRefundRejectsBlankDestinationAccount() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(darkRouteRefundCandidate("original-1")),
                    hasMore = false,
                )
            val controller =
                darkRouteRefundController(
                    gateway,
                    previewResult = darkRouteRefundPreviewResult(preview = darkRouteRefundPreview(destination = AccountId(""))),
                )

            controller.selectRefundOriginal(TransactionId("original-1"))
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)
            controller.confirmReplacement()
            assertEquals(0, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
        }

    @Test
    fun refundCandidateReadFailureKeepsRowsAndAllowsRetry() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(darkRouteRefundCandidate("original-1")),
                    hasMore = true,
                )
            gateway.refundPages += DarkRouteReplacementRefundCandidatesResult.Unavailable("可退交易读取失败")
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(darkRouteRefundCandidate("original-2")),
                    hasMore = false,
                )
            val controller = darkRouteRefundController(gateway)

            assertEquals(1, controller.refundCandidates.rows.size)
            assertEquals(50, controller.refundCandidates.pageOffset)
            assertTrue(controller.refundCandidates.hasMore)

            controller.loadRefundCandidates()
            assertEquals(1, controller.refundCandidates.rows.size)
            assertEquals(50, controller.refundCandidates.pageOffset)
            assertTrue(controller.refundCandidates.hasMore)
            assertTrue(controller.refundCandidates.unavailable)
            assertFalse(controller.refundCandidates.loading)

            controller.loadRefundCandidates()
            assertEquals(2, controller.refundCandidates.rows.size)
            assertFalse(controller.refundCandidates.unavailable)
            assertFalse(controller.refundCandidates.hasMore)
            assertEquals(100, controller.refundCandidates.pageOffset)
            assertEquals(listOf(50 to 0, 50 to 50, 50 to 50), gateway.refundCalls)
        }

    @Test
    fun busyCallbackTracksPreviewAndRecheckInFlight() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            val busy = mutableListOf<Boolean>()
            val controller = DarkRouteReplacementController(gateway, onBusyChange = { busy += it })
            gateway.previewResult = darkRouteTransferPreviewResult()
            val scope = CoroutineScope(Dispatchers.Unconfined)
            assertTrue(controller.loadPreview(darkRouteTransactionId, scope))
            assertTrue(busy.contains(true))
            assertFalse(busy.last())
            assertEquals(1, gateway.previewCalls.size)
            scope.cancel()
        }
}
