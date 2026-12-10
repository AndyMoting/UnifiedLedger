package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.P408MatchBasis
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P408MatchResult
import com.unifiedledger.application.P408PostingFacts
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P408TemporalComponents
import com.unifiedledger.application.P408TemporalEvidence
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801AccountReconciliationStatusTotal
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801CandidateProposalResult
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.application.P801ReconciledLegAuditResult
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.hig.screens.HIG_QUEUE_LOAD_MORE_TEXT
import com.unifiedledger.ui.hig.screens.HIG_RECONCILIATION_CANCEL_LABEL
import com.unifiedledger.ui.hig.screens.HIG_RECONCILIATION_CONFIRM_LABEL
import com.unifiedledger.ui.hig.screens.HIG_RECONCILIATION_LATER_LABEL
import com.unifiedledger.ui.hig.screens.HIG_RECONCILIATION_RETRY_TEXT
import com.unifiedledger.ui.hig.screens.higQueueFooterText
import com.unifiedledger.ui.hig.screens.higReconciliationCandidateLine
import com.unifiedledger.ui.hig.screens.higReconciliationCandidateRows
import com.unifiedledger.ui.hig.screens.higReconciliationConfirmLines
import com.unifiedledger.ui.hig.screens.higReconciliationDetailTitle
import com.unifiedledger.ui.hig.screens.higReconciliationEvidenceLine
import com.unifiedledger.ui.hig.screens.higReconciliationPendingCount
import com.unifiedledger.ui.hig.screens.higReconciliationPendingTitle
import com.unifiedledger.ui.hig.screens.higReconciliationProposalEvidenceLine
import com.unifiedledger.ui.hig.screens.higReconciliationQueueRowAmount
import com.unifiedledger.ui.hig.screens.higReconciliationQueueRowTitle
import com.unifiedledger.ui.hig.screens.higReconciliationSummaryLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * G3/G7's reconciliation presentation projection (spec §10.6 STRUCTURE; D-S3-3-4): the three-segment
 * toolbar's words and count, the single-choice rows over the existing `selectedCandidate`, the frozen
 * four elements masked at the render point, the bottom bars' words and the EXISTING enabled condition.
 *
 * The multi-select list, the 「已选 N 笔」 summary and the 「相近」 banner of §10.6 items 3–5 are
 * deliberately absent: the domain confirms one link at a time (`docs/ACCOUNTING_RULES.md:233`) and has
 * no similarity projection, so this batch renders the existing single-choice semantics. Everything here
 * is pure — no composition, no device.
 */
class HigReconciliationPresentationTest {
    // ---- §10.6 item 1: the toolbar ----

    @Test
    fun theToolbarTitleStatesThePendingCountInTheSpecWords() {
        assertEquals("待核对 3 笔", higReconciliationPendingTitle(3))
        assertEquals("待核对 0 笔", higReconciliationPendingTitle(0))
    }

    @Test
    fun thePendingCountUsesTheWholeAccountTotalsNotTheLoadedPage() {
        val queue =
            queueState(
                rows = listOf(queueRow()),
                totals =
                    listOf(
                        total(P408ReconciliationStatus.PENDING, 1_000L, rowCount = 2),
                        total(P408ReconciliationStatus.DIFFERENCE, 500L, rowCount = 1),
                        total(P408ReconciliationStatus.CHECKED, 4_000L, rowCount = 5),
                    ),
            )
        assertEquals(3, higReconciliationPendingCount(queue))
    }

    @Test
    fun thePendingCountFallsBackToTheLoadedRowsWhenTheSummaryFailed() {
        val queue =
            queueState(
                rows = listOf(queueRow(), queueRow(P408ReconciliationStatus.CHECKED)),
                totals = listOf(total(P408ReconciliationStatus.PENDING, 1_000L, rowCount = 9)),
                summaryLoadFailed = true,
            )
        assertEquals(1, higReconciliationPendingCount(queue))
    }

    @Test
    fun theToolbarWordsAreTheExistingOnes() {
        assertEquals("取消", HIG_RECONCILIATION_CANCEL_LABEL)
        assertEquals("稍后", HIG_RECONCILIATION_LATER_LABEL)
        assertEquals("确认核对", HIG_RECONCILIATION_CONFIRM_LABEL)
    }

    // ---- §10.6 item 2: the subtitle ----

    @Test
    fun theQueueSubtitleIsTheExistingAccountLine() {
        assertEquals("招商储蓄卡 · 资产 · CNY", queueState().accountLine)
    }

    // ---- §10.6 item 1's count on the detail screen ----

    @Test
    fun theDetailTitleCarriesTheQueueCountForEntryA() {
        assertEquals("待核对 0 笔", higReconciliationDetailTitle(detailState()))
    }

    @Test
    fun theDetailTitleKeepsTheExistingTitleForEntryB() {
        val evidenceEntry =
            detailState(
                returnTo = ReconciliationBackTarget.Overview(overview()),
                anchorPostingId = null,
                anchorEvidenceId = "evidence-1",
            )
        assertEquals(RECONCILIATION_EVIDENCE_ENTRY_TITLE, higReconciliationDetailTitle(evidenceEntry))
    }

    // ---- the summary: only the amounts are masked ----

    @Test
    fun theSummaryLineIsTheFrozenProjectionWhenUnmasked() {
        val totals =
            listOf(
                total(P408ReconciliationStatus.PENDING, 1_000L, rowCount = 2),
                total(P408ReconciliationStatus.CHECKED, 4_000L, rowCount = 5),
            )
        assertEquals(reconciliationSummaryLine(cny, totals), higReconciliationSummaryLine(cny, totals, masked = false))
    }

    @Test
    fun theSummaryLineMasksTheAmountsAndKeepsTheCount() {
        val totals =
            listOf(
                total(P408ReconciliationStatus.PENDING, 1_000L, rowCount = 2),
                total(P408ReconciliationStatus.CHECKED, 4_000L, rowCount = 5),
            )
        val line = higReconciliationSummaryLine(cny, totals, masked = true)
        assertTrue(line.contains("••••"))
        assertFalse(line.contains("10.00"))
        assertTrue(line.contains("条数 7"))
    }

    // ---- §10.6 item 3: the single-choice rows over the existing selection ----

    @Test
    fun theCandidateRowsFollowTheExistingSelection() {
        val state = detailState(selected = P503AppState.ReconciliationSelection(0, 1))
        val rows = higReconciliationCandidateRows(state, UiPresentationProfile.ANDROID, masked = false)
        assertEquals(2, rows.size)
        assertEquals(listOf(false, true), rows.map { row -> row.selected })
        assertEquals(listOf(0, 0), rows.map { row -> row.proposalIndex })
        assertEquals(listOf(0, 1), rows.map { row -> row.candidateIndex })
    }

    @Test
    fun theCandidateRowsAreAllInertWhileAWriteIsInFlight() {
        val busy = detailState(confirming = true)
        val rows = higReconciliationCandidateRows(busy, UiPresentationProfile.ANDROID, masked = false)
        assertTrue(rows.none { row -> row.enabled })
    }

    @Test
    fun theCandidateLineMasksOnlyTheAmount() {
        val candidate = candidate()
        val line = higReconciliationCandidateLine(candidate, UiPresentationProfile.ANDROID, masked = true)
        assertTrue(line.contains("••••"))
        assertTrue(line.contains("2026-03-15"))
        assertEquals(
            reconciliationCandidateText(candidate, UiPresentationProfile.ANDROID),
            higReconciliationCandidateLine(candidate, UiPresentationProfile.ANDROID, masked = false),
        )
    }

    // ---- §10.6 item 4: the four elements of the selected pair ----

    @Test
    fun theSelectedSummaryIsTheFrozenFourElementsWhenUnmasked() {
        assertEquals(
            reconciliationConfirmLines(proposal(), candidate(), UiPresentationProfile.ANDROID),
            higReconciliationConfirmLines(proposal(), candidate(), UiPresentationProfile.ANDROID, masked = false),
        )
    }

    @Test
    fun theSelectedSummaryMasksTheEvidenceAmountOnly() {
        val lines = higReconciliationConfirmLines(proposal(), candidate(), UiPresentationProfile.ANDROID, masked = true)
        assertEquals(5, lines.size)
        assertTrue(lines.first().contains("••••"))
        assertTrue(lines.first().contains("来源时间"))
        assertTrue(lines[1].startsWith("证据职责："))
    }

    @Test
    fun theEvidenceLineIsTheFrozenProjectionWhenUnmasked() {
        val evidence = evidenceRow()
        assertEquals(reconciliationEvidenceText(evidence), higReconciliationEvidenceLine(evidence, masked = false))
    }

    // ---- v1 A8: the proposal header masks the SAME evidence amount as the confirm block and bind rows ----

    @Test
    fun theProposalEvidenceHeaderMasksTheSameAmountAsTheConfirmBlock() {
        val proposal = proposal()
        // Unmasked output is unchanged: the header stays the frozen evidence sentence.
        assertEquals(
            reconciliationProposalEvidenceText(proposal),
            higReconciliationProposalEvidenceLine(proposal, masked = false),
        )
        val maskedLine = higReconciliationProposalEvidenceLine(proposal, masked = true)
        assertTrue(maskedLine.contains("••••"))
        assertFalse(maskedLine.contains("100.00"))
        // One evidence amount, one mask decision: the header equals the evidence line the confirm block
        // and the bindable rows already used.
        assertEquals(higReconciliationEvidenceLine(proposal.evidence, masked = true), maskedLine)
    }

    // ---- §10.6 item 6: the bottom bar's existing enabled condition ----

    @Test
    fun theConfirmActionFollowsTheExistingEnabledCondition() {
        assertFalse(reconciliationConfirmEnabled(detailState(selected = null)))
        assertTrue(
            reconciliationConfirmEnabled(
                detailState(selected = P503AppState.ReconciliationSelection(0, 0)),
            ),
        )
        assertFalse(
            reconciliationConfirmEnabled(
                detailState(
                    selected = P503AppState.ReconciliationSelection(0, 0),
                    confirming = true,
                ),
            ),
        )
    }

    @Test
    fun theSelectedPairIsAbsentWithoutAChoice() {
        assertNull(reconciliationSelectedPair(detailState(selected = null)))
    }

    // ---- r1 P2-6: the queue's footer words and its row projection ----

    @Test
    fun theQueueFooterKeepsTheFrozenWords() {
        assertEquals("已到末页", higQueueFooterText(FlowFooterState.END))
        assertEquals("正在加载更多…", higQueueFooterText(FlowFooterState.LOADING))
        assertNull(higQueueFooterText(FlowFooterState.FETCH_MORE))
        assertNull(higQueueFooterText(FlowFooterState.RETRY))
        assertEquals("加载更多", HIG_QUEUE_LOAD_MORE_TEXT)
        assertEquals("重试", HIG_RECONCILIATION_RETRY_TEXT)
    }

    @Test
    fun theQueueRowStatesTheDayAndTheMaskedAmount() {
        val row = queueRow()
        assertEquals("2026-03-15 · 转账", higReconciliationQueueRowTitle(row, UiPresentationProfile.ANDROID))
        val unmasked = higReconciliationQueueRowAmount(row, UiPresentationProfile.ANDROID, masked = false)
        assertTrue(unmasked.contains("CNY"))
        assertTrue(unmasked.contains("100.00"))
        val masked = higReconciliationQueueRowAmount(row, UiPresentationProfile.ANDROID, masked = true)
        assertTrue(masked.contains("••••"))
        assertFalse(masked.contains("100.00"))
    }

    // ---- fixtures ----

    private fun overview(): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = LedgerCurrentState(ledgerId = LedgerId("ledger-1"), transactions = emptyList(), balances = emptyList()),
            selectedTab = P503Tab.ACCOUNTS,
        )

    private fun queueState(
        rows: List<P801AccountReconciliationQueueRow> = emptyList(),
        totals: List<P801AccountReconciliationStatusTotal> = emptyList(),
        summaryLoadFailed: Boolean = false,
    ): P503AppState.ReconciliationQueue =
        P503AppState.ReconciliationQueue(
            returnTo =
                P503AppState.AccountFlow(
                    overview = overview(),
                    accountId = accountId,
                    balanceLine = "招商储蓄卡 · 资产 · CNY",
                    balanceMinorUnits = 0L,
                    balanceCurrency = cny,
                    loadedRows = emptyList(),
                ),
            accountId = accountId,
            accountLine = "招商储蓄卡 · 资产 · CNY",
            rows = rows,
            nextCursor = null,
            totals = totals,
            summaryLoadFailed = summaryLoadFailed,
        )

    private fun detailState(
        returnTo: ReconciliationBackTarget = ReconciliationBackTarget.Queue(queueState()),
        proposals: P801CandidateProposalResult? = P801CandidateProposalResult.Success(listOf(proposal())),
        selected: P503AppState.ReconciliationSelection? = null,
        anchorPostingId: PostingId? = PostingId("posting-1"),
        anchorEvidenceId: String? = null,
        confirming: Boolean = false,
    ): P503AppState.ReconciliationDetail =
        P503AppState.ReconciliationDetail(
            returnTo = returnTo,
            anchorPostingId = anchorPostingId,
            anchorEvidenceId = anchorEvidenceId,
            accountId = accountId,
            bindTarget = accountId,
            bindAccounts = emptyList(),
            proposals = proposals,
            audit = P801ReconciledLegAuditResult.Success(audit()),
            selectedCandidate = selected,
            confirming = confirming,
        )

    private fun total(
        status: P408ReconciliationStatus,
        totalMinorUnits: Long,
        rowCount: Int = 1,
    ): P801AccountReconciliationStatusTotal = P801AccountReconciliationStatusTotal(cny, status, totalMinorUnits, rowCount)

    private fun queueRow(status: P408ReconciliationStatus = P408ReconciliationStatus.PENDING): P801AccountReconciliationQueueRow =
        P801AccountReconciliationQueueRow(
            postingId = PostingId("posting-1"),
            transactionId = TransactionId("tx-1"),
            occurredAt = occurredAt,
            note = "转账",
            accountId = accountId,
            amountMinor = -10_000L,
            currency = cny,
            status = status,
            hasActiveEvidenceLink = false,
            transactionKind = TransactionKind.ACCOUNT_TRANSFER,
        )

    private fun evidenceRow(): P801ReconciliationCandidateEvidence =
        P801ReconciliationCandidateEvidence(
            evidenceId = "evidence-1",
            sourceId = "source-1",
            candidateId = "candidate-1",
            contentHash = "sha256:source-1",
            rawAmountMinor = 10_000L,
            rawCurrencyCode = "CNY",
            rawCurrencyPrecision = 2,
            rawDirectionToken = "out",
            occurredAt = temporal,
            projection = null,
            hasActiveEvidenceLink = false,
        )

    private fun candidate(): P408MatchCandidate =
        P408MatchCandidate(
            posting =
                P408PostingFacts(
                    ledgerId = "ledger-1",
                    postingId = "posting-1",
                    transactionId = "tx-1",
                    transactionLedgerId = "ledger-1",
                    amountMinor = -10_000L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    direction = "out",
                    accountId = accountId.value,
                    occurredAt = temporal,
                    eligibleRealAccount = true,
                    current = true,
                ),
            basis = P408MatchBasis(setOf("amount", "currency", "direction", "account", "occurred_at_window"), 2L, 2),
        )

    private fun proposal(): P801CandidateProposal =
        P801CandidateProposal(
            evidenceRow(),
            P408MatchResult("evidence-1", P408MatchDisposition.PROPOSED_MATCH, listOf(candidate(), candidate()), null),
        )

    private fun audit(): P801ReconciledLegAudit =
        P801ReconciledLegAudit(
            postingId = PostingId("posting-1"),
            transactionId = TransactionId("tx-1"),
            reconciliation = null,
            evidence = emptyList(),
        )

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
        val accountId: AccountId = AccountId("asset-bank")
        val occurredAt: Instant = Instant.parse("2026-03-15T02:00:00Z")
        val temporal: P408TemporalEvidence =
            P408TemporalEvidence(
                rawText = "2026-03-15T02:00:00Z",
                kind = "offset_datetime",
                offsetPresent = true,
                components = P408TemporalComponents(2026, 3, 15, 2, 0, 0),
                instant = occurredAt,
            )
    }
}
