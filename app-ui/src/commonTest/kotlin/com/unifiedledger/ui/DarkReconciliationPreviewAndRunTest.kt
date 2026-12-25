package com.unifiedledger.ui

import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801AccountReconciliationCursor
import com.unifiedledger.application.P801AccountReconciliationQueuePage
import com.unifiedledger.application.P801BindEvidenceRefusal
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.ui.shell.DARK_RECONCILIATION_NOT_READY_MESSAGE
import com.unifiedledger.ui.shell.DarkReconciliationAuditResult
import com.unifiedledger.ui.shell.DarkReconciliationBindResult
import com.unifiedledger.ui.shell.DarkReconciliationBindableResult
import com.unifiedledger.ui.shell.DarkReconciliationConfirmResult
import com.unifiedledger.ui.shell.DarkReconciliationController
import com.unifiedledger.ui.shell.DarkReconciliationPageResult
import com.unifiedledger.ui.shell.DarkReconciliationProposalsResult
import com.unifiedledger.ui.shell.DarkReconciliationSummaryResult
import com.unifiedledger.ui.shell.darkReconciliationCandidateDisplayText
import com.unifiedledger.ui.shell.darkReconciliationConfirmDisplayLines
import com.unifiedledger.ui.shell.darkReconciliationEvidenceDisplayText
import com.unifiedledger.ui.shell.darkReconciliationQueueRowDisplayText
import com.unifiedledger.ui.shell.darkReconciliationSummaryAmountDisplayText
import com.unifiedledger.ui.shell.darkReconciliationSummaryRows
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkReconciliationPreviewAndRunTest {
    @Test
    fun summaryRowsCoverEveryFiveStatePerCurrencyWithAbsentGroupsAsNull() {
        val rows =
            darkReconciliationSummaryRows(
                listOf(
                    darkReconciliationTotal(P408ReconciliationStatus.PENDING, -10_000L, rowCount = 1, currency = darkReconciliationCny),
                    darkReconciliationTotal(P408ReconciliationStatus.CHECKED, 25_000L, rowCount = 2, currency = darkReconciliationCny),
                    darkReconciliationTotal(P408ReconciliationStatus.DIFFERENCE, 500L, rowCount = 1, currency = darkReconciliationUsd),
                ),
            )
        assertEquals(10, rows.size)
        val cnyRows = rows.filter { row -> row.currency == darkReconciliationCny }
        assertEquals(P408ReconciliationStatus.entries.toList(), cnyRows.map { row -> row.status })
        val pending = cnyRows.first { row -> row.status == P408ReconciliationStatus.PENDING }
        assertEquals(-10_000L, pending.totalMinorUnits)
        assertEquals(1, pending.rowCount)
        val checked = cnyRows.first { row -> row.status == P408ReconciliationStatus.CHECKED }
        assertEquals(25_000L, checked.totalMinorUnits)
        assertEquals(2, checked.rowCount)
        val absent = cnyRows.first { row -> row.status == P408ReconciliationStatus.MISSING }
        assertNull(absent.totalMinorUnits)
        assertNull(absent.rowCount)
    }

    @Test
    fun pagingAndSummaryLoadAndAppendWithKeysetCursor() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val next = darkReconciliationCursor("posting-1")
            val secondRow = darkReconciliationQueueRow("posting-2", amountMinor = 20_000L)
            gateway.pageHandler = { _, after ->
                if (after == null) {
                    DarkReconciliationPageResult.Loaded(
                        P801AccountReconciliationQueuePage(listOf(darkReconciliationQueueRow()), next),
                    )
                } else {
                    DarkReconciliationPageResult.Loaded(
                        P801AccountReconciliationQueuePage(listOf(secondRow), null),
                    )
                }
            }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)

            controller.loadQueue()
            assertFalse(controller.loading)
            assertNull(controller.rowsError)
            assertNull(controller.summaryError)
            assertEquals(listOf("posting-1"), controller.rows.map { row -> row.postingId.value })
            assertEquals(next, controller.nextCursor)
            assertEquals(1, controller.totals.size)
            assertEquals(listOf<Pair<AccountId, P801AccountReconciliationCursor?>>(darkReconciliationAccountId to null), gateway.pageCalls)

            controller.loadMore()
            assertFalse(controller.loadingMore)
            assertNull(controller.loadMoreError)
            assertEquals(listOf("posting-1", "posting-2"), controller.rows.map { row -> row.postingId.value })
            assertNull(controller.nextCursor)
            assertEquals(listOf(darkReconciliationAccountId to null, darkReconciliationAccountId to next), gateway.pageCalls)
            assertEquals(listOf(darkReconciliationAccountId), gateway.summaryCalls)
        }

    @Test
    fun summaryAndPageFailuresRemainIndependent() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            gateway.summaryHandler = { DarkReconciliationSummaryResult.Unavailable("合计失败") }
            val first = DarkReconciliationController(gateway, darkReconciliationAccountId)
            first.loadQueue()
            assertEquals("合计失败", first.summaryError)
            assertTrue(first.totals.isEmpty())
            assertNull(first.rowsError)
            assertEquals(listOf("posting-1"), first.rows.map { row -> row.postingId.value })

            gateway.summaryHandler = {
                DarkReconciliationSummaryResult.Loaded(listOf(darkReconciliationTotal(P408ReconciliationStatus.PENDING, -10_000L)))
            }
            gateway.pageHandler = { _, _ -> DarkReconciliationPageResult.Unavailable("队列失败") }
            val second = DarkReconciliationController(gateway, darkReconciliationAccountId)
            second.loadQueue()
            assertNull(second.summaryError)
            assertEquals(1, second.totals.size)
            assertEquals("队列失败", second.rowsError)
            assertTrue(second.rows.isEmpty())
            assertNull(second.nextCursor)
        }

    @Test
    fun bindCoversBoundNoChangeAndRefused() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val results =
                ArrayDeque(
                    listOf(
                        DarkReconciliationBindResult.Bound(darkReconciliationProjection()),
                        DarkReconciliationBindResult.NoChange(darkReconciliationProjection()),
                        DarkReconciliationBindResult.Refused(P801BindEvidenceRefusal.PROJECTION_TARGETS_ANOTHER_ACCOUNT),
                    ),
                )
            gateway.bindHandler = { _, _, _ -> results.removeFirst() }
            var changedCount = 0
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId, onChanged = { changedCount += 1 })
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())

            assertTrue(controller.selectBindEvidence("evidence-1"))
            val bound = controller.bind()
            assertIs<DarkReconciliationBindResult.Bound>(bound)
            assertTrue(assertNotNull(controller.detailNotice).contains("已绑定"))
            assertFalse(controller.detailNoticeIsError)
            assertEquals(1, changedCount)
            assertNull(controller.selectedBindEvidenceId)

            assertTrue(controller.selectBindEvidence("evidence-1"))
            val noChange = controller.bind()
            assertIs<DarkReconciliationBindResult.NoChange>(noChange)
            assertTrue(assertNotNull(controller.detailNotice).contains("绑定已存在"))
            assertEquals(2, changedCount)

            assertTrue(controller.selectBindEvidence("evidence-1"))
            val refused = controller.bind()
            assertIs<DarkReconciliationBindResult.Refused>(refused)
            assertEquals(
                reconciliationBindRefusalText(P801BindEvidenceRefusal.PROJECTION_TARGETS_ANOTHER_ACCOUNT),
                controller.detailNotice,
            )
            assertTrue(controller.detailNoticeIsError)
            assertEquals(2, changedCount)
            assertEquals(3, gateway.bindCalls.size)
            assertTrue(gateway.bindCalls.all { call -> call.first == "evidence-1" && call.second == darkReconciliationAccountId && call.third == darkReconciliationFixedNow })
        }

    @Test
    fun confirmCoversLinkedAndNoChange() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val results =
                ArrayDeque(
                    listOf(
                        DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()),
                        DarkReconciliationConfirmResult.NoChange(darkReconciliationReceipt()),
                    ),
                )
            gateway.confirmHandler = { _, _, _ -> results.removeFirst() }
            var changedCount = 0
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId, onChanged = { changedCount += 1 })
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())

            assertTrue(controller.selectCandidate(0, 0))
            val linked = controller.confirm()
            assertIs<DarkReconciliationConfirmResult.Linked>(linked)
            assertEquals("已核对，对账记录已刷新。", controller.detailNotice)
            assertFalse(controller.detailNoticeIsError)
            assertEquals(1, changedCount)
            assertNull(controller.selectedPair)
            assertEquals(2, gateway.auditCalls.size)

            assertTrue(controller.selectCandidate(0, 0))
            val noChange = controller.confirm()
            assertIs<DarkReconciliationConfirmResult.NoChange>(noChange)
            assertTrue(assertNotNull(controller.detailNotice).contains("无需重复操作"))
            assertEquals(2, changedCount)
            assertEquals(2, gateway.confirmIdentities.size)
            assertEquals(2, gateway.identityMints)
        }

    @Test
    fun auditReadBackLoadsAndRefreshesAfterConfirm() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val initialAudit = darkReconciliationAudit(withLink = false, status = P408ReconciliationStatus.PENDING)
            val refreshedAudit = darkReconciliationAudit(withLink = true, status = P408ReconciliationStatus.CHECKED)
            var auditCount = 0
            gateway.auditHandler = {
                auditCount += 1
                DarkReconciliationAuditResult.Loaded(if (auditCount == 1) initialAudit else refreshedAudit)
            }
            gateway.confirmHandler = { _, _, _ -> DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()) }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())
            assertEquals(initialAudit, controller.audit)
            assertNull(controller.auditError)

            assertTrue(controller.selectCandidate(0, 0))
            controller.confirm()
            assertEquals(refreshedAudit, controller.audit)
            assertEquals(2, gateway.auditCalls.size)
            assertEquals(PostingId("posting-1"), gateway.auditCalls[1])

            val notFoundGateway = darkReconciliationLoadedGateway()
            notFoundGateway.auditHandler = { DarkReconciliationAuditResult.NotFound }
            val notFoundController = DarkReconciliationController(notFoundGateway, darkReconciliationAccountId)
            notFoundController.openLeg(darkReconciliationQueueRow())
            assertTrue(notFoundController.auditNotFound)
            assertNull(notFoundController.audit)
            assertEquals(reconciliationAuditNotFoundText(), notFoundController.auditError)
        }

    @Test
    fun notReadyMapsToTypedUnavailableInQueueAndDetail() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val message = DARK_RECONCILIATION_NOT_READY_MESSAGE
            gateway.summaryHandler = { DarkReconciliationSummaryResult.Unavailable(message) }
            gateway.pageHandler = { _, _ -> DarkReconciliationPageResult.Unavailable(message) }
            gateway.proposalsHandler = { DarkReconciliationProposalsResult.Unavailable(message) }
            gateway.bindableHandler = { DarkReconciliationBindableResult.Unavailable(message) }
            gateway.auditHandler = { DarkReconciliationAuditResult.Unavailable(message) }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)

            controller.loadQueue()
            assertEquals(message, controller.summaryError)
            assertEquals(message, controller.rowsError)
            assertTrue(controller.totals.isEmpty())
            assertTrue(controller.rows.isEmpty())

            controller.openLeg(darkReconciliationQueueRow())
            assertEquals(message, controller.proposalsError)
            assertEquals(message, controller.bindableError)
            assertEquals(message, controller.auditError)
            assertTrue(controller.proposals.isEmpty())
            assertTrue(controller.bindableEvidence.isEmpty())
            assertNull(controller.audit)
        }

    @Test
    fun acceptedConfirmAndBindRefreshReconciliationQueueAndSummary() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            gateway.confirmHandler = { _, _, _ -> DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()) }
            gateway.bindHandler = { _, _, _ -> DarkReconciliationBindResult.Bound(darkReconciliationProjection()) }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            assertEquals(1, gateway.summaryCalls.size)
            assertEquals(1, gateway.pageCalls.size)

            controller.openLeg(darkReconciliationQueueRow())
            assertTrue(controller.selectCandidate(0, 0))
            controller.confirm()
            assertEquals(2, gateway.summaryCalls.size)
            assertEquals(2, gateway.pageCalls.size)

            assertTrue(controller.selectBindEvidence("evidence-1"))
            controller.bind()
            assertEquals(3, gateway.summaryCalls.size)
            assertEquals(3, gateway.pageCalls.size)
        }

    @Test
    fun reconciliationBusyCallbackFiresSynchronouslyAroundConfirmSuspension() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val gate = CompletableDeferred<DarkReconciliationConfirmResult>()
            gateway.confirmHandler = { _, _, _ -> gate.await() }
            val events = mutableListOf<Boolean>()
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId, onBusyChanged = { events += it })
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())
            assertTrue(controller.selectCandidate(0, 0))
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val job = scope.async { controller.confirm() }
            assertEquals(listOf(true), events)
            assertTrue(controller.confirming)

            gate.complete(DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()))
            assertIs<DarkReconciliationConfirmResult.Linked>(job.await())
            assertEquals(listOf(true, false), events)
            assertFalse(controller.isBusyForGuards)
            scope.cancel()
        }

    @Test
    fun reconciliationDisplayHelpersMaskAmountsWhenEnabled() {
        val row = darkReconciliationQueueRow(amountMinor = -10_000L)
        val unmaskedQueue = darkReconciliationQueueRowDisplayText(row, masked = false)
        val maskedQueue = darkReconciliationQueueRowDisplayText(row, masked = true)
        assertTrue(unmaskedQueue.contains("100.00"))
        assertTrue(maskedQueue.contains("••••"))
        assertFalse(maskedQueue.contains("100.00"))
        assertEquals(-10_000L, row.amountMinor)

        val summaryMasked = darkReconciliationSummaryAmountDisplayText(-10_000L, darkReconciliationCny, masked = true)
        assertTrue(summaryMasked.contains("••••"))
        assertFalse(summaryMasked.contains("100.00"))
        assertEquals("—", darkReconciliationSummaryAmountDisplayText(null, darkReconciliationCny, masked = true))

        val maskedCandidate = darkReconciliationCandidateDisplayText(darkReconciliationCandidate(), masked = true)
        assertTrue(maskedCandidate.contains("••••"))
        assertFalse(maskedCandidate.contains("100.00"))

        val maskedEvidence = darkReconciliationEvidenceDisplayText(darkReconciliationEvidence(), masked = true)
        assertTrue(maskedEvidence.contains("••••"))
        assertFalse(maskedEvidence.contains("100.00"))

        val maskedConfirm = darkReconciliationConfirmDisplayLines(darkReconciliationProposal(), darkReconciliationCandidate(), masked = true)
        assertTrue(maskedConfirm.any { it.contains("••••") })
        assertTrue(maskedConfirm.none { it.contains("100.00") })
    }
}
