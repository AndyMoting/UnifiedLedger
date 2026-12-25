package com.unifiedledger.ui

import com.unifiedledger.application.P408EvidenceProjection
import com.unifiedledger.application.P408EvidenceResponsibility
import com.unifiedledger.application.P408MatchBasis
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P408MatchResult
import com.unifiedledger.application.P408PostingFacts
import com.unifiedledger.application.P408ProjectionState
import com.unifiedledger.application.P408ReconciliationReceipt
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P408TemporalComponents
import com.unifiedledger.application.P408TemporalEvidence
import com.unifiedledger.application.P801AccountReconciliationCursor
import com.unifiedledger.application.P801AccountReconciliationQueuePage
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801AccountReconciliationStatusTotal
import com.unifiedledger.application.P801BindEvidenceRefusal
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801ConfirmLinkRefusal
import com.unifiedledger.application.P801ConfirmRequestIdentity
import com.unifiedledger.application.P801ReconciledEvidenceSource
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.application.P801ReconciledLegDecision
import com.unifiedledger.application.P801ReconciledLegEvidenceLink
import com.unifiedledger.application.P801ReconciledLegLinkHistoryEntry
import com.unifiedledger.application.P801ReconciledLegReconciliation
import com.unifiedledger.application.P801ReconciledLegStatusEntry
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.shell.DARK_RECONCILIATION_NOT_READY_MESSAGE
import com.unifiedledger.ui.shell.DarkReconciliationAuditResult
import com.unifiedledger.ui.shell.DarkReconciliationBindResult
import com.unifiedledger.ui.shell.DarkReconciliationBindableResult
import com.unifiedledger.ui.shell.DarkReconciliationConfirmResult
import com.unifiedledger.ui.shell.DarkReconciliationController
import com.unifiedledger.ui.shell.DarkReconciliationGateway
import com.unifiedledger.ui.shell.DarkReconciliationPageResult
import com.unifiedledger.ui.shell.DarkReconciliationProposalsResult
import com.unifiedledger.ui.shell.DarkReconciliationSummaryResult
import com.unifiedledger.ui.shell.darkReconciliationSummaryRows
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
import kotlin.time.Instant

class DarkReconciliationControllerTest {
    private val ledgerId = LedgerId("ledger-reconciliation-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val accountId = AccountId("asset-bank")
    private val occurredAt = Instant.parse("2026-03-15T02:00:00Z")
    private val fixedNow = Instant.parse("2026-09-15T02:00:00Z")

    private fun receipt() =
        P408ReconciliationReceipt(
            requestId = "req-1",
            outcome = "ACCEPTED",
            linkId = "link-1",
            reconciliationId = "reconciliation-1",
            historySequence = 1L,
        )

    private fun identity() =
        P801ConfirmRequestIdentity(
            requestId = "req-1",
            linkId = "link-1",
            reconciliationId = "reconciliation-1",
            confirmedAt = fixedNow,
        )

    private fun cursor(postingId: String = "posting-1") =
        P801AccountReconciliationCursor(
            occurredAtStorageValue = "2026-03-15T02:00:00Z",
            postingId = PostingId(postingId),
        )

    private fun queueRow(
        postingId: String = "posting-1",
        status: P408ReconciliationStatus = P408ReconciliationStatus.PENDING,
        amountMinor: Long = -10_000L,
    ): P801AccountReconciliationQueueRow =
        P801AccountReconciliationQueueRow(
            postingId = PostingId(postingId),
            transactionId = TransactionId("tx-$postingId"),
            occurredAt = occurredAt,
            note = "转账",
            accountId = accountId,
            amountMinor = amountMinor,
            currency = cny,
            status = status,
            hasActiveEvidenceLink = false,
            transactionKind = TransactionKind.ACCOUNT_TRANSFER,
        )

    private fun total(
        status: P408ReconciliationStatus,
        totalMinorUnits: Long,
        rowCount: Int = 1,
        currency: CurrencyUnit = cny,
    ) = P801AccountReconciliationStatusTotal(currency, status, totalMinorUnits, rowCount)

    private fun temporal() =
        P408TemporalEvidence(
            rawText = "2026-03-15T02:00:00Z",
            kind = "offset_datetime",
            offsetPresent = true,
            components = P408TemporalComponents(2026, 3, 15, 2, 0, 0),
            instant = occurredAt,
        )

    private fun postingFacts(
        postingId: String = "posting-1",
        direction: String = "out",
    ) = P408PostingFacts(
        ledgerId = ledgerId.value,
        postingId = postingId,
        transactionId = "tx-$postingId",
        transactionLedgerId = ledgerId.value,
        amountMinor = if (direction == "out") -10_000L else 10_000L,
        currencyCode = "CNY",
        currencyPrecision = 2,
        direction = direction,
        accountId = accountId.value,
        occurredAt = temporal(),
        eligibleRealAccount = true,
        current = true,
    )

    private fun projection() =
        P408EvidenceProjection(
            ledgerId = ledgerId.value,
            projectionId = "projection-1",
            evidenceId = "evidence-1",
            sourceId = "source-1",
            sourceHash = "sha256:source-1",
            targetAccountId = accountId.value,
            currencyCode = "CNY",
            currencyPrecision = 2,
            rawAmountMinor = 10_000L,
            rawCurrencyPrecision = 2,
            normalizedAmountMinor = 10_000L,
            directionToken = "out",
            state = P408ProjectionState.READY,
            rejectionCode = null,
            ruleId = "p408_evidence_projection_v1",
            ruleVersion = 1,
            materializationRequestId = "materialize-1",
            materializedAt = "2026-03-16T00:00:00Z",
        )

    private fun evidence(
        evidenceId: String = "evidence-1",
        projection: P408EvidenceProjection? = projection(),
    ) = P801ReconciliationCandidateEvidence(
        evidenceId = evidenceId,
        sourceId = "source-1",
        candidateId = "candidate-1",
        contentHash = "sha256:source-1",
        rawAmountMinor = 10_000L,
        rawCurrencyCode = "CNY",
        rawCurrencyPrecision = 2,
        rawDirectionToken = "out",
        occurredAt = temporal(),
        projection = projection,
        hasActiveEvidenceLink = false,
    )

    private fun candidate(
        postingId: String = "posting-1",
        direction: String = "out",
    ) = P408MatchCandidate(
        posting = postingFacts(postingId, direction),
        basis =
            P408MatchBasis(
                setOf("amount", "currency", "direction", "account", "occurred_at_window"),
                1L,
                2,
            ),
    )

    private fun proposal(
        disposition: P408MatchDisposition = P408MatchDisposition.PROPOSED_MATCH,
        candidates: List<P408MatchCandidate> = listOf(candidate()),
    ) = P801CandidateProposal(
        evidence = evidence(),
        match = P408MatchResult("evidence-1", disposition, candidates, null),
    )

    private fun audit(
        postingId: String = "posting-1",
        withLink: Boolean = true,
        status: P408ReconciliationStatus = P408ReconciliationStatus.CHECKED,
    ) = P801ReconciledLegAudit(
        postingId = PostingId(postingId),
        transactionId = TransactionId("tx-$postingId"),
        reconciliation =
            P801ReconciledLegReconciliation(
                reconciliationId = "reconciliation-1",
                status = status,
                history =
                    listOf(
                        P801ReconciledLegStatusEntry(
                            sequence = 1L,
                            status = P408ReconciliationStatus.PENDING,
                            evidenceLinkId = null,
                            occurredAt = "2026-03-16T00:00:00Z",
                        ),
                        P801ReconciledLegStatusEntry(
                            sequence = 2L,
                            status = status,
                            evidenceLinkId = "link-1",
                            occurredAt = "2026-03-16T00:01:00Z",
                        ),
                    ),
            ),
        evidence =
            if (!withLink) {
                emptyList()
            } else {
                listOf(
                    P801ReconciledLegEvidenceLink(
                        linkId = "link-1",
                        evidenceId = "evidence-1",
                        candidateId = "candidate-1",
                        requestId = "req-1",
                        responsibility = P408EvidenceResponsibility.REAL_ACCOUNT_POSTING,
                        createdAt = "2026-03-16T00:01:00Z",
                        state = "active",
                        stateSequence = 1L,
                        decision =
                            P801ReconciledLegDecision(
                                basisVersion = 2,
                                matchBasis = listOf("amount", "currency", "direction", "account", "occurred_at_window"),
                                windowDays = 2,
                                naturalDayDistance = 1,
                                humanDecision = "confirm_match",
                                decidedAt = "2026-03-16T00:01:00Z",
                            ),
                        source =
                            P801ReconciledEvidenceSource(
                                evidenceId = "evidence-1",
                                sourceId = "source-1",
                                importInputRef = "pick-1",
                                recordOrdinal = 0L,
                                recordKind = "transfer_flow_source",
                                occurredAt = "2026-03-15T02:00:00Z",
                            ),
                        history =
                            listOf(
                                P801ReconciledLegLinkHistoryEntry(
                                    sequence = 1L,
                                    state = "active",
                                    reason = "confirmed",
                                    occurredAt = "2026-03-16T00:01:00Z",
                                ),
                            ),
                    ),
                )
            },
    )

    private inner class FakeReconciliationGateway(
        var nextIdentity: P801ConfirmRequestIdentity?,
    ) : DarkReconciliationGateway {
        override var available: Boolean = true
        var identityMints = 0
        var pageHandler: suspend (AccountId, P801AccountReconciliationCursor?) -> DarkReconciliationPageResult = { _, _ ->
            DarkReconciliationPageResult.Loaded(P801AccountReconciliationQueuePage(emptyList(), null))
        }
        var summaryHandler: suspend (AccountId) -> DarkReconciliationSummaryResult = { _ ->
            DarkReconciliationSummaryResult.Loaded(emptyList())
        }
        var auditHandler: suspend (PostingId) -> DarkReconciliationAuditResult = { _ ->
            DarkReconciliationAuditResult.Loaded(
                P801ReconciledLegAudit(PostingId("posting-1"), TransactionId("tx-posting-1"), null, emptyList()),
            )
        }
        var proposalsHandler: suspend (P801AccountReconciliationQueueRow) -> DarkReconciliationProposalsResult = { _ ->
            DarkReconciliationProposalsResult.Loaded(emptyList())
        }
        var bindableHandler: suspend (P801AccountReconciliationQueueRow) -> DarkReconciliationBindableResult = { _ ->
            DarkReconciliationBindableResult.Loaded(emptyList())
        }
        var bindHandler: suspend (String, AccountId, Instant) -> DarkReconciliationBindResult = { _, _, _ ->
            DarkReconciliationBindResult.Unavailable("not configured")
        }
        var confirmHandler:
            suspend (P801ReconciliationCandidateEvidence, P408MatchCandidate, P801ConfirmRequestIdentity?) -> DarkReconciliationConfirmResult =
            { _, _, _ -> DarkReconciliationConfirmResult.Unavailable("not configured") }
        val pageCalls = mutableListOf<Pair<AccountId, P801AccountReconciliationCursor?>>()
        val summaryCalls = mutableListOf<AccountId>()
        val auditCalls = mutableListOf<PostingId>()
        val bindCalls = mutableListOf<Triple<String, AccountId, Instant>>()
        val confirmIdentities = mutableListOf<P801ConfirmRequestIdentity?>()

        override fun currentTime(): Instant = fixedNow

        override fun newConfirmRequestIdentity(): P801ConfirmRequestIdentity? {
            identityMints += 1
            return nextIdentity
        }

        override suspend fun loadPage(
            accountId: AccountId,
            after: P801AccountReconciliationCursor?,
        ): DarkReconciliationPageResult {
            pageCalls += accountId to after
            return pageHandler(accountId, after)
        }

        override suspend fun loadSummary(accountId: AccountId): DarkReconciliationSummaryResult {
            summaryCalls += accountId
            return summaryHandler(accountId)
        }

        override suspend fun loadAudit(postingId: PostingId): DarkReconciliationAuditResult {
            auditCalls += postingId
            return auditHandler(postingId)
        }

        override suspend fun proposeForLeg(leg: P801AccountReconciliationQueueRow): DarkReconciliationProposalsResult = proposalsHandler(leg)

        override suspend fun loadBindableEvidence(leg: P801AccountReconciliationQueueRow): DarkReconciliationBindableResult = bindableHandler(leg)

        override suspend fun bind(
            evidenceId: String,
            targetAccountId: AccountId,
            materializedAt: Instant,
        ): DarkReconciliationBindResult {
            bindCalls += Triple(evidenceId, targetAccountId, materializedAt)
            return bindHandler(evidenceId, targetAccountId, materializedAt)
        }

        override suspend fun confirm(
            evidence: P801ReconciliationCandidateEvidence,
            candidate: P408MatchCandidate,
            identity: P801ConfirmRequestIdentity?,
        ): DarkReconciliationConfirmResult {
            confirmIdentities += identity
            return confirmHandler(evidence, candidate, identity)
        }
    }

    private fun loadedGateway(identity: P801ConfirmRequestIdentity? = identity()) =
        FakeReconciliationGateway(identity).apply {
            summaryHandler = { DarkReconciliationSummaryResult.Loaded(listOf(total(P408ReconciliationStatus.PENDING, -10_000L))) }
            pageHandler = { _, _ ->
                DarkReconciliationPageResult.Loaded(
                    P801AccountReconciliationQueuePage(listOf(queueRow()), null),
                )
            }
            proposalsHandler = { DarkReconciliationProposalsResult.Loaded(listOf(proposal())) }
            bindableHandler = { DarkReconciliationBindableResult.Loaded(listOf(evidence())) }
            auditHandler = { postingId -> DarkReconciliationAuditResult.Loaded(audit(postingId.value, withLink = false)) }
        }

    @Test
    fun summaryRowsCoverEveryFiveStatePerCurrencyWithAbsentGroupsAsNull() {
        val rows =
            darkReconciliationSummaryRows(
                listOf(
                    total(P408ReconciliationStatus.PENDING, -10_000L, rowCount = 1, currency = cny),
                    total(P408ReconciliationStatus.CHECKED, 25_000L, rowCount = 2, currency = cny),
                    total(P408ReconciliationStatus.DIFFERENCE, 500L, rowCount = 1, currency = usd),
                ),
            )
        assertEquals(10, rows.size)
        val cnyRows = rows.filter { row -> row.currency == cny }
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
            val gateway = loadedGateway()
            val next = cursor("posting-1")
            val secondRow = queueRow("posting-2", amountMinor = 20_000L)
            gateway.pageHandler = { _, after ->
                if (after == null) {
                    DarkReconciliationPageResult.Loaded(
                        P801AccountReconciliationQueuePage(listOf(queueRow()), next),
                    )
                } else {
                    DarkReconciliationPageResult.Loaded(
                        P801AccountReconciliationQueuePage(listOf(secondRow), null),
                    )
                }
            }
            val controller = DarkReconciliationController(gateway, accountId)

            controller.loadQueue()
            assertFalse(controller.loading)
            assertNull(controller.rowsError)
            assertNull(controller.summaryError)
            assertEquals(listOf("posting-1"), controller.rows.map { row -> row.postingId.value })
            assertEquals(next, controller.nextCursor)
            assertEquals(1, controller.totals.size)
            assertEquals(listOf<Pair<AccountId, P801AccountReconciliationCursor?>>(accountId to null), gateway.pageCalls)

            controller.loadMore()
            assertFalse(controller.loadingMore)
            assertNull(controller.loadMoreError)
            assertEquals(listOf("posting-1", "posting-2"), controller.rows.map { row -> row.postingId.value })
            assertNull(controller.nextCursor)
            assertEquals(listOf(accountId to null, accountId to next), gateway.pageCalls)
            assertEquals(listOf(accountId), gateway.summaryCalls)
        }

    @Test
    fun summaryAndPageFailuresRemainIndependent() =
        runBlocking {
            val gateway = loadedGateway()
            gateway.summaryHandler = { DarkReconciliationSummaryResult.Unavailable("合计失败") }
            val first = DarkReconciliationController(gateway, accountId)
            first.loadQueue()
            assertEquals("合计失败", first.summaryError)
            assertTrue(first.totals.isEmpty())
            assertNull(first.rowsError)
            assertEquals(listOf("posting-1"), first.rows.map { row -> row.postingId.value })

            gateway.summaryHandler = {
                DarkReconciliationSummaryResult.Loaded(listOf(total(P408ReconciliationStatus.PENDING, -10_000L)))
            }
            gateway.pageHandler = { _, _ -> DarkReconciliationPageResult.Unavailable("队列失败") }
            val second = DarkReconciliationController(gateway, accountId)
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
            val gateway = loadedGateway()
            val results =
                ArrayDeque(
                    listOf(
                        DarkReconciliationBindResult.Bound(projection()),
                        DarkReconciliationBindResult.NoChange(projection()),
                        DarkReconciliationBindResult.Refused(P801BindEvidenceRefusal.PROJECTION_TARGETS_ANOTHER_ACCOUNT),
                    ),
                )
            gateway.bindHandler = { _, _, _ -> results.removeFirst() }
            var changedCount = 0
            val controller = DarkReconciliationController(gateway, accountId, onChanged = { changedCount += 1 })
            controller.loadQueue()
            controller.openLeg(queueRow())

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
            assertTrue(gateway.bindCalls.all { call -> call.first == "evidence-1" && call.second == accountId && call.third == fixedNow })
        }

    @Test
    fun confirmCoversLinkedAndNoChange() =
        runBlocking {
            val gateway = loadedGateway()
            val results =
                ArrayDeque(
                    listOf(
                        DarkReconciliationConfirmResult.Linked(receipt()),
                        DarkReconciliationConfirmResult.NoChange(receipt()),
                    ),
                )
            gateway.confirmHandler = { _, _, _ -> results.removeFirst() }
            var changedCount = 0
            val controller = DarkReconciliationController(gateway, accountId, onChanged = { changedCount += 1 })
            controller.loadQueue()
            controller.openLeg(queueRow())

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
    fun confirmFreezesIdentityVerbatimAcrossManualRetryOnUncertainOutcome() =
        runBlocking {
            val fixedIdentity = identity()
            val gateway = loadedGateway(fixedIdentity)
            val results =
                ArrayDeque(
                    listOf(
                        DarkReconciliationConfirmResult.Unavailable("核对结果未确认，请重新进入查看状态，暂勿重复操作"),
                        DarkReconciliationConfirmResult.Linked(receipt()),
                    ),
                )
            gateway.confirmHandler = { _, _, _ -> results.removeFirst() }
            val controller = DarkReconciliationController(gateway, accountId)
            controller.loadQueue()
            controller.openLeg(queueRow())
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
    fun auditReadBackLoadsAndRefreshesAfterConfirm() =
        runBlocking {
            val gateway = loadedGateway()
            val initialAudit = audit(withLink = false, status = P408ReconciliationStatus.PENDING)
            val refreshedAudit = audit(withLink = true, status = P408ReconciliationStatus.CHECKED)
            var auditCount = 0
            gateway.auditHandler = {
                auditCount += 1
                DarkReconciliationAuditResult.Loaded(if (auditCount == 1) initialAudit else refreshedAudit)
            }
            gateway.confirmHandler = { _, _, _ -> DarkReconciliationConfirmResult.Linked(receipt()) }
            val controller = DarkReconciliationController(gateway, accountId)
            controller.loadQueue()
            controller.openLeg(queueRow())
            assertEquals(initialAudit, controller.audit)
            assertNull(controller.auditError)

            assertTrue(controller.selectCandidate(0, 0))
            controller.confirm()
            assertEquals(refreshedAudit, controller.audit)
            assertEquals(2, gateway.auditCalls.size)
            assertEquals(PostingId("posting-1"), gateway.auditCalls[1])

            val notFoundGateway = loadedGateway()
            notFoundGateway.auditHandler = { DarkReconciliationAuditResult.NotFound }
            val notFoundController = DarkReconciliationController(notFoundGateway, accountId)
            notFoundController.openLeg(queueRow())
            assertTrue(notFoundController.auditNotFound)
            assertNull(notFoundController.audit)
            assertEquals(reconciliationAuditNotFoundText(), notFoundController.auditError)
        }

    @Test
    fun notReadyMapsToTypedUnavailableInQueueAndDetail() =
        runBlocking {
            val gateway = loadedGateway()
            val message = DARK_RECONCILIATION_NOT_READY_MESSAGE
            gateway.summaryHandler = { DarkReconciliationSummaryResult.Unavailable(message) }
            gateway.pageHandler = { _, _ -> DarkReconciliationPageResult.Unavailable(message) }
            gateway.proposalsHandler = { DarkReconciliationProposalsResult.Unavailable(message) }
            gateway.bindableHandler = { DarkReconciliationBindableResult.Unavailable(message) }
            gateway.auditHandler = { DarkReconciliationAuditResult.Unavailable(message) }
            val controller = DarkReconciliationController(gateway, accountId)

            controller.loadQueue()
            assertEquals(message, controller.summaryError)
            assertEquals(message, controller.rowsError)
            assertTrue(controller.totals.isEmpty())
            assertTrue(controller.rows.isEmpty())

            controller.openLeg(queueRow())
            assertEquals(message, controller.proposalsError)
            assertEquals(message, controller.bindableError)
            assertEquals(message, controller.auditError)
            assertTrue(controller.proposals.isEmpty())
            assertTrue(controller.bindableEvidence.isEmpty())
            assertNull(controller.audit)
        }

    @Test
    fun staleQueueLoadResultDoesNotOverwriteNewerPage() =
        runBlocking {
            val firstPage = CompletableDeferred<DarkReconciliationPageResult>()
            val secondPage = CompletableDeferred<DarkReconciliationPageResult>()
            val gateway = loadedGateway()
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
            val controller = DarkReconciliationController(gateway, accountId)
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val firstJob = scope.async { controller.loadQueue() }
            val secondJob = scope.async { controller.loadQueue() }
            val staleRow = queueRow("posting-old")
            val freshRow = queueRow("posting-new")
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
                    P801AccountReconciliationQueuePage(listOf(staleRow), cursor("posting-old")),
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
            val loadGateway = loadedGateway()
            loadGateway.pageHandler = { _, _ -> throw CancellationException("reconciliation cancelled") }
            val loadController = DarkReconciliationController(loadGateway, accountId)
            assertFailsWith<CancellationException> { loadController.loadQueue() }
            assertFalse(loadController.loading)

            val bindGateway = loadedGateway()
            bindGateway.bindHandler = { _, _, _ -> throw CancellationException("bind cancelled") }
            val bindController = DarkReconciliationController(bindGateway, accountId)
            assertFailsWith<CancellationException> { bindController.bind("evidence-1") }
            assertFalse(bindController.binding)

            val confirmGateway = loadedGateway()
            confirmGateway.confirmHandler = { _, _, _ -> throw CancellationException("confirm cancelled") }
            val confirmController = DarkReconciliationController(confirmGateway, accountId)
            confirmController.openLeg(queueRow())
            assertTrue(confirmController.selectCandidate(0, 0))
            assertFailsWith<CancellationException> { confirmController.confirm() }
            assertFalse(confirmController.confirming)
            assertEquals(identity(), confirmController.pendingConfirmIdentity)
        }

    @Test
    fun confirmACompletingAfterSwitchingToBDoesNotClobberBAndPreservesAIdentity() =
        runBlocking {
            val gateway = loadedGateway()
            val rowA = queueRow("posting-1")
            val rowB = queueRow("posting-2")
            val proposalB =
                P801CandidateProposal(
                    evidence = evidence("evidence-2"),
                    match =
                        P408MatchResult(
                            "evidence-2",
                            P408MatchDisposition.PROPOSED_MATCH,
                            listOf(candidate("posting-2")),
                            null,
                        ),
                )
            gateway.proposalsHandler = { leg ->
                DarkReconciliationProposalsResult.Loaded(listOf(if (leg.postingId.value == "posting-2") proposalB else proposal()))
            }
            gateway.bindableHandler = { leg ->
                DarkReconciliationBindableResult.Loaded(
                    listOf(evidence(if (leg.postingId.value == "posting-2") "evidence-2" else "evidence-1")),
                )
            }
            gateway.auditHandler = { postingId ->
                DarkReconciliationAuditResult.Loaded(audit(postingId.value, withLink = false))
            }
            val gate = CompletableDeferred<DarkReconciliationConfirmResult>()
            gateway.confirmHandler = { _, _, _ -> gate.await() }
            val controller = DarkReconciliationController(gateway, accountId)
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
            assertEquals(identity(), controller.pendingConfirmIdentity)
            assertEquals(1, gateway.identityMints)
            assertEquals(1, gateway.confirmIdentities.size)
            scope.cancel()
        }

    @Test
    fun bindCompletingAfterSwitchingToBDoesNotClobberB() =
        runBlocking {
            val gateway = loadedGateway()
            val rowA = queueRow("posting-1")
            val rowB = queueRow("posting-2")
            gateway.proposalsHandler = { leg ->
                DarkReconciliationProposalsResult.Loaded(listOf(proposal(candidates = listOf(candidate(leg.postingId.value)))))
            }
            gateway.bindableHandler = { leg ->
                DarkReconciliationBindableResult.Loaded(
                    listOf(evidence(if (leg.postingId.value == "posting-2") "evidence-2" else "evidence-1")),
                )
            }
            gateway.auditHandler = { postingId ->
                DarkReconciliationAuditResult.Loaded(audit(postingId.value, withLink = false))
            }
            val gate = CompletableDeferred<Unit>()
            gateway.bindHandler = { _, _, _ ->
                gate.await()
                DarkReconciliationBindResult.Bound(projection())
            }
            var changedCount = 0
            val controller = DarkReconciliationController(gateway, accountId, onChanged = { changedCount += 1 })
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
    fun acceptedConfirmAndBindRefreshReconciliationQueueAndSummary() =
        runBlocking {
            val gateway = loadedGateway()
            gateway.confirmHandler = { _, _, _ -> DarkReconciliationConfirmResult.Linked(receipt()) }
            gateway.bindHandler = { _, _, _ -> DarkReconciliationBindResult.Bound(projection()) }
            val controller = DarkReconciliationController(gateway, accountId)
            controller.loadQueue()
            assertEquals(1, gateway.summaryCalls.size)
            assertEquals(1, gateway.pageCalls.size)

            controller.openLeg(queueRow())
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
    fun confirmRefusalUsesPresentationCopyAndClearsIdentity() =
        runBlocking {
            val gateway = loadedGateway()
            gateway.confirmHandler = { _, _, _ ->
                DarkReconciliationConfirmResult.Refused(P801ConfirmLinkRefusal.EVIDENCE_NOT_PROJECTED)
            }
            val controller = DarkReconciliationController(gateway, accountId)
            controller.openLeg(queueRow())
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
}
