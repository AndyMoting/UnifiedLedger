package com.unifiedledger.ui

import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P408MatchResult
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801AccountReconciliationQueuePage
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801ConfirmLinkRefusal
import com.unifiedledger.application.P801ConfirmRequestIdentity
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DARK_RECONCILIATION_NO_CONFIRM_IDENTITY_MESSAGE
import com.unifiedledger.ui.shell.DarkReconciliationAuditResult
import com.unifiedledger.ui.shell.DarkReconciliationBindResult
import com.unifiedledger.ui.shell.DarkReconciliationBindableResult
import com.unifiedledger.ui.shell.DarkReconciliationConfirmResult
import com.unifiedledger.ui.shell.DarkReconciliationController
import com.unifiedledger.ui.shell.DarkReconciliationPageResult
import com.unifiedledger.ui.shell.DarkReconciliationProposalsResult
import com.unifiedledger.ui.shell.InMemoryDarkReconciliationConfirmIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkReconciliationRecoveryAndGuardTest {
    @Test
    fun confirmFreezesIdentityVerbatimAcrossManualRetryOnUncertainOutcome() =
        runBlocking {
            val fixedIdentity = darkReconciliationIdentity()
            val gateway = darkReconciliationLoadedGateway(fixedIdentity)
            val results =
                ArrayDeque(
                    listOf(
                        DarkReconciliationConfirmResult.Unavailable("核对结果未确认，请重新进入查看状态，暂勿重复操作"),
                        DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()),
                    ),
                )
            gateway.confirmHandler = { _, _, _ -> results.removeFirst() }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())
            assertTrue(controller.selectCandidate(0, 0))

            val uncertain = controller.confirm()
            assertIs<DarkReconciliationConfirmResult.Unavailable>(uncertain)
            assertEquals("核对结果未确认，请重新进入查看状态，暂勿重复操作", controller.detailNotice)
            assertTrue(controller.detailNoticeIsError)
            assertEquals(fixedIdentity, controller.pendingConfirmIdentity)
            assertNotNull(controller.selectedPair)
            assertEquals(1, gateway.identityMints)

            val retried = controller.confirm()
            assertIs<DarkReconciliationConfirmResult.Linked>(retried)
            assertEquals(1, gateway.identityMints)
            assertEquals(2, gateway.confirmIdentities.size)
            assertEquals(fixedIdentity, gateway.confirmIdentities[0])
            assertEquals(fixedIdentity, gateway.confirmIdentities[1])
            assertNull(controller.pendingConfirmIdentity)
        }

    @Test
    fun staleQueueLoadResultDoesNotOverwriteNewerPage() =
        runBlocking {
            val firstPage = CompletableDeferred<DarkReconciliationPageResult>()
            val secondPage = CompletableDeferred<DarkReconciliationPageResult>()
            val gateway = darkReconciliationLoadedGateway()
            var calls = 0
            gateway.pageHandler = { _, _ ->
                if (calls == 0) {
                    calls += 1
                    firstPage.await()
                } else {
                    calls += 1
                    secondPage.await()
                }
            }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val firstJob = scope.async { controller.loadQueue() }
            val secondJob = scope.async { controller.loadQueue() }
            val staleRow = darkReconciliationQueueRow("posting-old")
            val freshRow = darkReconciliationQueueRow("posting-new")
            secondPage.complete(
                DarkReconciliationPageResult.Loaded(
                    P801AccountReconciliationQueuePage(listOf(freshRow), null),
                ),
            )
            secondJob.await()
            assertEquals(listOf("posting-new"), controller.rows.map { row -> row.postingId.value })
            assertFalse(controller.loading)

            firstPage.complete(
                DarkReconciliationPageResult.Loaded(
                    P801AccountReconciliationQueuePage(listOf(staleRow), darkReconciliationCursor("posting-old")),
                ),
            )
            firstJob.await()
            assertEquals(listOf("posting-new"), controller.rows.map { row -> row.postingId.value })
            assertNull(controller.nextCursor)
            assertFalse(controller.loading)
            scope.cancel()
        }

    @Test
    fun cancellationExceptionPropagatesAndResetsBusyFlags() =
        runBlocking {
            val loadGateway = darkReconciliationLoadedGateway()
            loadGateway.pageHandler = { _, _ -> throw CancellationException("reconciliation cancelled") }
            val loadController = DarkReconciliationController(loadGateway, darkReconciliationAccountId)
            assertFailsWith<CancellationException> { loadController.loadQueue() }
            assertFalse(loadController.loading)

            val bindGateway = darkReconciliationLoadedGateway()
            bindGateway.bindHandler = { _, _, _ -> throw CancellationException("bind cancelled") }
            val bindController = DarkReconciliationController(bindGateway, darkReconciliationAccountId)
            assertFailsWith<CancellationException> { bindController.bind("evidence-1") }
            assertFalse(bindController.binding)

            val confirmGateway = darkReconciliationLoadedGateway()
            confirmGateway.confirmHandler = { _, _, _ -> throw CancellationException("confirm cancelled") }
            val confirmController = DarkReconciliationController(confirmGateway, darkReconciliationAccountId)
            confirmController.openLeg(darkReconciliationQueueRow())
            assertTrue(confirmController.selectCandidate(0, 0))
            assertFailsWith<CancellationException> { confirmController.confirm() }
            assertFalse(confirmController.confirming)
            assertEquals(darkReconciliationIdentity(), confirmController.pendingConfirmIdentity)
        }

    @Test
    fun confirmACompletingAfterSwitchingToBDoesNotClobberBAndPreservesAIdentity() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val rowA = darkReconciliationQueueRow("posting-1")
            val rowB = darkReconciliationQueueRow("posting-2")
            val proposalB =
                P801CandidateProposal(
                    evidence = darkReconciliationEvidence("evidence-2"),
                    match =
                        P408MatchResult(
                            "evidence-2",
                            P408MatchDisposition.PROPOSED_MATCH,
                            listOf(darkReconciliationCandidate("posting-2")),
                            null,
                        ),
                )
            gateway.proposalsHandler = { leg ->
                DarkReconciliationProposalsResult.Loaded(listOf(if (leg.postingId.value == "posting-2") proposalB else darkReconciliationProposal()))
            }
            gateway.bindableHandler = { leg ->
                DarkReconciliationBindableResult.Loaded(
                    listOf(darkReconciliationEvidence(if (leg.postingId.value == "posting-2") "evidence-2" else "evidence-1")),
                )
            }
            gateway.auditHandler = { postingId ->
                DarkReconciliationAuditResult.Loaded(darkReconciliationAudit(postingId.value, withLink = false))
            }
            val gate = CompletableDeferred<DarkReconciliationConfirmResult>()
            gateway.confirmHandler = { _, _, _ -> gate.await() }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            controller.openLeg(rowA)
            assertTrue(controller.selectCandidate(0, 0))
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val job = scope.async { controller.confirm() }
            assertTrue(controller.confirming)

            controller.openLeg(rowB)
            assertEquals("posting-2", controller.selectedLeg?.postingId?.value)
            assertTrue(controller.selectCandidate(0, 0))
            assertEquals(
                "evidence-2",
                controller.proposals
                    .single()
                    .evidence.evidenceId,
            )

            gate.complete(DarkReconciliationConfirmResult.Unavailable("核对结果未确认"))
            val result = job.await()
            assertIs<DarkReconciliationConfirmResult.Unavailable>(result)

            // B's detail state is not clobbered by A's late outcome.
            assertEquals("posting-2", controller.selectedLeg?.postingId?.value)
            assertEquals(
                "evidence-2",
                controller.proposals
                    .single()
                    .evidence.evidenceId,
            )
            assertNull(controller.detailNotice)
            assertNull(controller.pendingConfirmIdentity)
            assertIs<DarkReconciliationConfirmResult.Unavailable>(result)

            // Returning to A restores the exact frozen identity (no fresh request id minted).
            controller.openLeg(rowA)
            assertTrue(controller.selectCandidate(0, 0))
            assertEquals(darkReconciliationIdentity(), controller.pendingConfirmIdentity)
            assertEquals(1, gateway.identityMints)
            assertEquals(1, gateway.confirmIdentities.size)
            scope.cancel()
        }

    @Test
    fun bindCompletingAfterSwitchingToBDoesNotClobberB() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val rowA = darkReconciliationQueueRow("posting-1")
            val rowB = darkReconciliationQueueRow("posting-2")
            gateway.proposalsHandler = { leg ->
                DarkReconciliationProposalsResult.Loaded(listOf(darkReconciliationProposal(candidates = listOf(darkReconciliationCandidate(leg.postingId.value)))))
            }
            gateway.bindableHandler = { leg ->
                DarkReconciliationBindableResult.Loaded(
                    listOf(darkReconciliationEvidence(if (leg.postingId.value == "posting-2") "evidence-2" else "evidence-1")),
                )
            }
            gateway.auditHandler = { postingId ->
                DarkReconciliationAuditResult.Loaded(darkReconciliationAudit(postingId.value, withLink = false))
            }
            val gate = CompletableDeferred<Unit>()
            gateway.bindHandler = { _, _, _ ->
                gate.await()
                DarkReconciliationBindResult.Bound(darkReconciliationProjection())
            }
            var changedCount = 0
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId, onChanged = { changedCount += 1 })
            controller.loadQueue()
            controller.openLeg(rowA)
            assertTrue(controller.selectBindEvidence("evidence-1"))
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val job = scope.async { controller.bind() }
            assertTrue(controller.binding)

            controller.openLeg(rowB)
            assertEquals("posting-2", controller.selectedLeg?.postingId?.value)
            assertTrue(controller.selectBindEvidence("evidence-2"))
            assertNotNull(controller.audit)

            gate.complete(Unit)
            val result = job.await()
            assertIs<DarkReconciliationBindResult.Bound>(result)
            assertEquals("posting-2", controller.selectedLeg?.postingId?.value)
            assertEquals("evidence-2", controller.selectedBindEvidenceId)
            assertNull(controller.detailNotice)
            assertEquals(1, changedCount)
            assertTrue(gateway.summaryCalls.size >= 2)
            scope.cancel()
        }

    @Test
    fun confirmRefusalUsesPresentationCopyAndClearsIdentity() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            gateway.confirmHandler = { _, _, _ ->
                DarkReconciliationConfirmResult.Refused(P801ConfirmLinkRefusal.EVIDENCE_NOT_PROJECTED)
            }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.openLeg(darkReconciliationQueueRow())
            assertTrue(controller.selectCandidate(0, 0))
            val result = controller.confirm()
            assertIs<DarkReconciliationConfirmResult.Refused>(result)
            assertEquals(
                reconciliationRefusalText(P801ConfirmLinkRefusal.EVIDENCE_NOT_PROJECTED),
                controller.detailNotice,
            )
            assertTrue(controller.detailNoticeIsError)
            assertNull(controller.pendingConfirmIdentity)
            assertEquals(1, gateway.identityMints)
        }

    @Test
    fun bindEvidenceACompletingDoesNotClobberReselectedEvidenceBOnSameLeg() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            gateway.bindableHandler = {
                DarkReconciliationBindableResult.Loaded(listOf(darkReconciliationEvidence("evidence-1"), darkReconciliationEvidence("evidence-2")))
            }
            val gate = CompletableDeferred<Unit>()
            gateway.bindHandler = { _, _, _ ->
                gate.await()
                DarkReconciliationBindResult.Bound(darkReconciliationProjection())
            }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())
            // B is selected; bind explicitly targets A while B stays the current selection.
            assertTrue(controller.selectBindEvidence("evidence-2"))
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val job = scope.async { controller.bind(evidenceId = "evidence-1") }
            assertTrue(controller.binding)
            // Selection is guarded while the write is in flight on the same leg.
            assertFalse(controller.selectBindEvidence("evidence-1"))
            assertFalse(controller.selectBindEvidence("evidence-2"))
            assertEquals("evidence-2", controller.selectedBindEvidenceId)

            gate.complete(Unit)
            assertIs<DarkReconciliationBindResult.Bound>(job.await())
            // The late bind result for A must not clear or overwrite B's selection.
            assertEquals("evidence-2", controller.selectedBindEvidenceId)
            assertTrue(assertNotNull(controller.detailNotice).contains("已绑定"))
            assertTrue(gateway.summaryCalls.size >= 2)
            scope.cancel()
        }

    @Test
    fun unknownConfirmIdentitySurvivesControllerRecreationViaSharedStore() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            gateway.confirmHandler = { _, _, _ ->
                DarkReconciliationConfirmResult.Unavailable("核对结果未确认")
            }
            val store = InMemoryDarkReconciliationConfirmIdentityStore()
            val ledgerProvider: () -> LedgerId? = { darkReconciliationLedgerId }
            val first =
                DarkReconciliationController(
                    gateway = gateway,
                    accountId = darkReconciliationAccountId,
                    confirmIdentityStore = store,
                    ledgerIdProvider = ledgerProvider,
                )
            first.loadQueue()
            first.openLeg(darkReconciliationQueueRow())
            assertTrue(first.selectCandidate(0, 0))
            val uncertain = first.confirm()
            assertIs<DarkReconciliationConfirmResult.Unavailable>(uncertain)
            assertEquals(listOf<P801ConfirmRequestIdentity?>(darkReconciliationIdentity()), gateway.confirmIdentities)
            assertTrue(first.hasUnresolvedConfirm)
            assertNotNull(store.load(darkReconciliationLedgerId, "evidence-1", "posting-1"))
            first.closeLeg()

            gateway.confirmHandler = { _, _, _ -> DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()) }
            val reopened =
                DarkReconciliationController(
                    gateway = gateway,
                    accountId = darkReconciliationAccountId,
                    confirmIdentityStore = store,
                    ledgerIdProvider = ledgerProvider,
                )
            reopened.loadQueue()
            reopened.openLeg(darkReconciliationQueueRow())
            assertTrue(reopened.hasUnresolvedConfirm)
            assertTrue(reopened.selectCandidate(0, 0))
            assertEquals(darkReconciliationIdentity(), reopened.pendingConfirmIdentity)
            assertEquals(1, gateway.identityMints)

            val linked = reopened.confirm()
            assertIs<DarkReconciliationConfirmResult.Linked>(linked)
            // No second identity minted for the same pair.
            assertEquals(1, gateway.identityMints)
            assertEquals(listOf<P801ConfirmRequestIdentity?>(darkReconciliationIdentity(), darkReconciliationIdentity()), gateway.confirmIdentities)
            assertFalse(reopened.hasUnresolvedConfirm)
            assertNull(store.load(darkReconciliationLedgerId, "evidence-1", "posting-1"))
        }

    @Test
    fun missingConfirmIdentityBlocksDispatchWithExplicitError() =
        runBlocking<Unit> {
            val gateway = darkReconciliationLoadedGateway(identity = null)
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            controller.openLeg(darkReconciliationQueueRow())
            assertTrue(controller.selectCandidate(0, 0))

            val result = controller.confirm()
            val unavailable = assertIs<DarkReconciliationConfirmResult.Unavailable>(result)
            assertEquals(DARK_RECONCILIATION_NO_CONFIRM_IDENTITY_MESSAGE, unavailable.message)
            assertEquals(DARK_RECONCILIATION_NO_CONFIRM_IDENTITY_MESSAGE, controller.detailNotice)
            assertTrue(controller.detailNoticeIsError)
            assertFalse(controller.confirming)
            assertTrue(gateway.confirmIdentities.isEmpty())
            assertEquals(1, gateway.identityMints)
            assertNotNull(controller.selectedPair)
        }

    @Test
    fun staleQueueResponseArrivingDuringDetailRefreshAfterConfirmIsDropped() =
        runBlocking {
            val gateway = darkReconciliationLoadedGateway()
            val initialRow = darkReconciliationQueueRow("posting-1")
            val staleRow = darkReconciliationQueueRow("posting-stale")
            val freshRow = darkReconciliationQueueRow("posting-fresh", status = P408ReconciliationStatus.CHECKED)
            val stalePageGate = CompletableDeferred<Unit>()
            val detailRefreshGate = CompletableDeferred<Unit>()
            var pageCalls = 0
            gateway.pageHandler = { _, _ ->
                when (pageCalls++) {
                    0 ->
                        DarkReconciliationPageResult.Loaded(
                            P801AccountReconciliationQueuePage(listOf(initialRow), null),
                        )
                    1 -> {
                        stalePageGate.await()
                        DarkReconciliationPageResult.Loaded(
                            P801AccountReconciliationQueuePage(listOf(staleRow), darkReconciliationCursor("posting-stale")),
                        )
                    }
                    else ->
                        DarkReconciliationPageResult.Loaded(
                            P801AccountReconciliationQueuePage(listOf(freshRow), null),
                        )
                }
            }
            var proposalCalls = 0
            gateway.proposalsHandler = { _ ->
                if (proposalCalls++ == 0) {
                    DarkReconciliationProposalsResult.Loaded(listOf(darkReconciliationProposal()))
                } else {
                    detailRefreshGate.await()
                    DarkReconciliationProposalsResult.Loaded(emptyList())
                }
            }
            var auditCalls = 0
            gateway.auditHandler = { postingId ->
                val refreshed = auditCalls++ > 0
                DarkReconciliationAuditResult.Loaded(
                    darkReconciliationAudit(
                        postingId.value,
                        withLink = refreshed,
                        status = if (refreshed) P408ReconciliationStatus.CHECKED else P408ReconciliationStatus.PENDING,
                    ),
                )
            }
            gateway.confirmHandler = { _, _, _ -> DarkReconciliationConfirmResult.Linked(darkReconciliationReceipt()) }
            val controller = DarkReconciliationController(gateway, darkReconciliationAccountId)
            controller.loadQueue()
            controller.openLeg(initialRow)
            assertEquals(P408ReconciliationStatus.PENDING, controller.selectedLeg?.status)
            assertTrue(controller.selectCandidate(0, 0))
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val staleLoad = scope.async { controller.loadQueue() }
            assertEquals(2, pageCalls)

            val confirmJob = scope.async { controller.confirm() }
            // Detail refresh is paused inside proposals; the stale queue response lands now.
            stalePageGate.complete(Unit)
            staleLoad.await()
            assertTrue(controller.rows.none { it.postingId.value == "posting-stale" })
            assertEquals(listOf("posting-1"), controller.rows.map { it.postingId.value })

            detailRefreshGate.complete(Unit)
            confirmJob.await()
            assertEquals(listOf("posting-fresh"), controller.rows.map { it.postingId.value })
            assertNull(controller.nextCursor)
            assertEquals(P408ReconciliationStatus.CHECKED, controller.selectedLeg?.status)
            scope.cancel()
        }
}
