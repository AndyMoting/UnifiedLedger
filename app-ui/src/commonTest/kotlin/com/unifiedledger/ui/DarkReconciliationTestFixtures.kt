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
import com.unifiedledger.application.P801CandidateProposal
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
import com.unifiedledger.ui.shell.DarkReconciliationAuditResult
import com.unifiedledger.ui.shell.DarkReconciliationBindResult
import com.unifiedledger.ui.shell.DarkReconciliationBindableResult
import com.unifiedledger.ui.shell.DarkReconciliationConfirmResult
import com.unifiedledger.ui.shell.DarkReconciliationGateway
import com.unifiedledger.ui.shell.DarkReconciliationPageResult
import com.unifiedledger.ui.shell.DarkReconciliationProposalsResult
import com.unifiedledger.ui.shell.DarkReconciliationSummaryResult
import kotlin.time.Instant

internal val darkReconciliationLedgerId = LedgerId("ledger-reconciliation-test")
internal val darkReconciliationCny = CurrencyUnit("CNY", 2)
internal val darkReconciliationUsd = CurrencyUnit("USD", 2)
internal val darkReconciliationAccountId = AccountId("asset-bank")
internal val darkReconciliationOccurredAt = Instant.parse("2026-03-15T02:00:00Z")
internal val darkReconciliationFixedNow = Instant.parse("2026-09-15T02:00:00Z")

internal fun darkReconciliationReceipt() =
    P408ReconciliationReceipt(
        requestId = "req-1",
        outcome = "ACCEPTED",
        linkId = "link-1",
        reconciliationId = "reconciliation-1",
        historySequence = 1L,
    )

internal fun darkReconciliationIdentity() =
    P801ConfirmRequestIdentity(
        requestId = "req-1",
        linkId = "link-1",
        reconciliationId = "reconciliation-1",
        confirmedAt = darkReconciliationFixedNow,
    )

internal fun darkReconciliationCursor(postingId: String = "posting-1") =
    P801AccountReconciliationCursor(
        occurredAtStorageValue = "2026-03-15T02:00:00Z",
        postingId = PostingId(postingId),
    )

internal fun darkReconciliationQueueRow(
    postingId: String = "posting-1",
    status: P408ReconciliationStatus = P408ReconciliationStatus.PENDING,
    amountMinor: Long = -10_000L,
): P801AccountReconciliationQueueRow =
    P801AccountReconciliationQueueRow(
        postingId = PostingId(postingId),
        transactionId = TransactionId("tx-$postingId"),
        occurredAt = darkReconciliationOccurredAt,
        note = "转账",
        accountId = darkReconciliationAccountId,
        amountMinor = amountMinor,
        currency = darkReconciliationCny,
        status = status,
        hasActiveEvidenceLink = false,
        transactionKind = TransactionKind.ACCOUNT_TRANSFER,
    )

internal fun darkReconciliationTotal(
    status: P408ReconciliationStatus,
    totalMinorUnits: Long,
    rowCount: Int = 1,
    currency: CurrencyUnit = darkReconciliationCny,
) = P801AccountReconciliationStatusTotal(currency, status, totalMinorUnits, rowCount)

internal fun darkReconciliationTemporal() =
    P408TemporalEvidence(
        rawText = "2026-03-15T02:00:00Z",
        kind = "offset_datetime",
        offsetPresent = true,
        components = P408TemporalComponents(2026, 3, 15, 2, 0, 0),
        instant = darkReconciliationOccurredAt,
    )

internal fun darkReconciliationPostingFacts(
    postingId: String = "posting-1",
    direction: String = "out",
) = P408PostingFacts(
    ledgerId = darkReconciliationLedgerId.value,
    postingId = postingId,
    transactionId = "tx-$postingId",
    transactionLedgerId = darkReconciliationLedgerId.value,
    amountMinor = if (direction == "out") -10_000L else 10_000L,
    currencyCode = "CNY",
    currencyPrecision = 2,
    direction = direction,
    accountId = darkReconciliationAccountId.value,
    occurredAt = darkReconciliationTemporal(),
    eligibleRealAccount = true,
    current = true,
)

internal fun darkReconciliationProjection() =
    P408EvidenceProjection(
        ledgerId = darkReconciliationLedgerId.value,
        projectionId = "projection-1",
        evidenceId = "evidence-1",
        sourceId = "source-1",
        sourceHash = "sha256:source-1",
        targetAccountId = darkReconciliationAccountId.value,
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

internal fun darkReconciliationEvidence(
    evidenceId: String = "evidence-1",
    projection: P408EvidenceProjection? = darkReconciliationProjection(),
) = P801ReconciliationCandidateEvidence(
    evidenceId = evidenceId,
    sourceId = "source-1",
    candidateId = "candidate-1",
    contentHash = "sha256:source-1",
    rawAmountMinor = 10_000L,
    rawCurrencyCode = "CNY",
    rawCurrencyPrecision = 2,
    rawDirectionToken = "out",
    occurredAt = darkReconciliationTemporal(),
    projection = projection,
    hasActiveEvidenceLink = false,
)

internal fun darkReconciliationCandidate(
    postingId: String = "posting-1",
    direction: String = "out",
) = P408MatchCandidate(
    posting = darkReconciliationPostingFacts(postingId, direction),
    basis =
        P408MatchBasis(
            setOf("amount", "currency", "direction", "account", "occurred_at_window"),
            1L,
            2,
        ),
)

internal fun darkReconciliationProposal(
    disposition: P408MatchDisposition = P408MatchDisposition.PROPOSED_MATCH,
    candidates: List<P408MatchCandidate> = listOf(darkReconciliationCandidate()),
) = P801CandidateProposal(
    evidence = darkReconciliationEvidence(),
    match = P408MatchResult("evidence-1", disposition, candidates, null),
)

internal fun darkReconciliationAudit(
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

internal class DarkReconciliationFakeGateway(
    private val fixedNow: Instant,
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

internal fun darkReconciliationLoadedGateway(identity: P801ConfirmRequestIdentity? = darkReconciliationIdentity()) =
    DarkReconciliationFakeGateway(darkReconciliationFixedNow, identity).apply {
        summaryHandler = { DarkReconciliationSummaryResult.Loaded(listOf(darkReconciliationTotal(P408ReconciliationStatus.PENDING, -10_000L))) }
        pageHandler = { _, _ ->
            DarkReconciliationPageResult.Loaded(
                P801AccountReconciliationQueuePage(listOf(darkReconciliationQueueRow()), null),
            )
        }
        proposalsHandler = { DarkReconciliationProposalsResult.Loaded(listOf(darkReconciliationProposal())) }
        bindableHandler = { DarkReconciliationBindableResult.Loaded(listOf(darkReconciliationEvidence())) }
        auditHandler = { postingId -> DarkReconciliationAuditResult.Loaded(darkReconciliationAudit(postingId.value, withLink = false)) }
    }
