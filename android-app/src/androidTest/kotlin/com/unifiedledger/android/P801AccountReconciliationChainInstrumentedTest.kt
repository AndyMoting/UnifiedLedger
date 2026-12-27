package com.unifiedledger.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.unifiedledger.application.DEFAULT_MANAGEABLE_ACCOUNT_ID
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.P408EvidenceResponsibility
import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P408Matcher
import com.unifiedledger.application.P408ProjectionState
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801BindEvidenceResult
import com.unifiedledger.application.P801CandidateProposalResult
import com.unifiedledger.application.P801ConfirmLinkResult
import com.unifiedledger.application.P801ReconciledLegAuditResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.shell.DarkAccountFlowResult
import com.unifiedledger.ui.shell.DarkReconciliationAuditResult
import com.unifiedledger.ui.shell.DarkReconciliationBindResult
import com.unifiedledger.ui.shell.DarkReconciliationConfirmResult
import com.unifiedledger.ui.shell.DarkReconciliationPageResult
import com.unifiedledger.ui.shell.DarkReconciliationProposalsResult
import com.unifiedledger.ui.shell.DarkReconciliationSummaryResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkReconciliationGateway
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P8-01a V-10 device proof (spec sections 4 V-10 and 6): the whole reconciliation chain
 * 账户 → 队列 → 绑定 → 候选 → 确认 → 审计 runs on a real Android device through the PRODUCTION
 * composition root (`openAndroidStableStorageLedger` + the real Android SQLite driver), with the
 * lease-bound dark-shell gateways ([LedgerLeaseDarkLedgerReadGateway] and
 * [LedgerLeaseDarkReconciliationGateway] over `LedgerLeaseScope` + `LedgerRuntimeOwner`) as the
 * fourth leg.
 *
 * The seeding lives in `P801ChainFixture.kt` (this file holds exactly the five device cases the
 * inventory enumerates). No Compose UI test harness is involved: the account-flow and
 * reconciliation reads/writes are driven through the surviving production gateways directly, and
 * `app-ui` is an `implementation` dependency of this module.
 *
 * EVERY CASE IS INDEPENDENT: each one opens its own redirected ledger root (see the fixture), so
 * the five can run in any order and leave nothing behind.
 */
@RunWith(AndroidJUnit4::class)
class P801AccountReconciliationChainInstrumentedTest {
    private var fixture: P801ChainFixture? = null

    @After
    fun closeTheFixture() {
        fixture?.close()
        fixture = null
    }

    /**
     * V-1 on device: the account queue enumerates exactly the transfer's destination leg — still
     * `PENDING` because no reconciliation row exists — and the summary totals that same leg.
     */
    @Test
    fun theQueueAndSummaryShowTheTransfersPendingLeg() {
        val chain = openChain("queue")
        val accountId = chain.createSecondAccount()
        chain.createConfirmedTransfer(accountId)

        val rows = chain.queueRows(accountId)
        assertEquals("the queue must list exactly the transfer's destination leg", 1, rows.size)
        val leg = rows.single()
        assertEquals(P801ChainFacts.TRANSFER_MINOR, leg.amountMinor)
        assertEquals(accountId, leg.accountId)
        assertEquals(P801ChainFacts.currency, leg.currency)
        assertEquals(P801ChainFacts.NOTE, leg.note)
        assertEquals(TransactionKind.ACCOUNT_TRANSFER, leg.transactionKind)
        assertEquals(P408ReconciliationStatus.PENDING, leg.status)
        assertFalse("a leg with no link must report no active evidence link", leg.hasActiveEvidenceLink)

        val totals = chain.summaryTotals(accountId)
        assertEquals("the summary must carry exactly one (currency, status) group", 1, totals.size)
        val total = totals.single()
        assertEquals(P801ChainFacts.currency, total.currency)
        assertEquals(P408ReconciliationStatus.PENDING, total.status)
        assertEquals(P801ChainFacts.TRANSFER_MINOR, total.totalMinorUnits)
        assertEquals(1, total.rowCount)
    }

    /**
     * V-11 → V-2 on device: binding the import evidence produces the `READY` projection the frozen
     * matcher consumes (a derived write: the queue status and every formal row stay put), the
     * account-entry proposal is one `PROPOSED_MATCH` on that very leg, and confirming it links the
     * evidence so the leg reads `CHECKED`.
     */
    @Test
    fun bindingTurnsTheEvidenceReadyAndConfirmingLinksTheProposedMatch() {
        val chain = openChain("bind")
        val accountId = chain.createSecondAccount()
        chain.createConfirmedTransfer(accountId)
        val evidenceId = chain.createImportEvidence()
        val sourceAccountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID)

        val leg = chain.queueRows(accountId).single()
        assertEquals(P408ReconciliationStatus.PENDING, leg.status)
        val countsBeforeBind = chain.formalCounts()
        val balancesBeforeBind = chain.balanceFingerprint()
        val postingsBeforeBind = chain.postingFingerprint(accountId, sourceAccountId)

        val bound = chain.bind(evidenceId, accountId)
        check(bound is P801BindEvidenceResult.Bound) { "the bind must be accepted, got $bound" }
        assertEquals("the bind must create the READY projection", P408ProjectionState.READY, bound.projection.state)
        assertEquals(accountId.value, bound.projection.targetAccountId)
        assertEquals(P801ChainFacts.TRANSFER_MINOR, bound.projection.normalizedAmountMinor)
        assertEquals(P801ChainFacts.DIRECTION_IN, bound.projection.directionToken)

        // A bind is a derived write: no reconciliation status and no formal row may move.
        assertEquals(P408ReconciliationStatus.PENDING, chain.queueRows(accountId).single().status)
        assertEquals(countsBeforeBind, chain.formalCounts())
        assertEquals(balancesBeforeBind, chain.balanceFingerprint())
        assertEquals(postingsBeforeBind, chain.postingFingerprint(accountId, sourceAccountId))

        val proposals = chain.propose(leg)
        check(proposals is P801CandidateProposalResult.Success) { "the proposal read must answer, got $proposals" }
        assertEquals("the window holds exactly one evidence row", 1, proposals.proposals.size)
        val proposal = proposals.proposals.single()
        assertEquals(evidenceId, proposal.evidence.evidenceId)
        assertEquals(P408MatchDisposition.PROPOSED_MATCH, proposal.match.disposition)
        val candidate = proposal.match.candidates.single()
        assertEquals(leg.postingId.value, candidate.posting.postingId)
        assertEquals(leg.transactionId.value, candidate.posting.transactionId)
        assertEquals(P408Matcher.MATCH_FIELDS, candidate.basis.fields)
        assertEquals(P408Matcher.DEFAULT_WINDOW_DAYS, candidate.basis.windowDays)
        assertEquals(0L, candidate.basis.naturalDayDistance)

        val confirmed = chain.confirm(proposal.evidence, candidate)
        check(confirmed is P801ConfirmLinkResult.Linked) { "the confirm must be accepted, got $confirmed" }
        val reconciled = chain.queueRows(accountId).single()
        assertEquals(P408ReconciliationStatus.CHECKED, reconciled.status)
        assertTrue("the reconciled leg must report its active evidence link", reconciled.hasActiveEvidenceLink)
    }

    /**
     * V-2 / V-10 audit leg on device: after the confirm, the audit read-back reports the frozen
     * decision basis (v2, the five fields, the natural-day distance, the human decision) and the
     * evidence's own source row — and the whole chain moved no transaction, posting, balance or
     * report count (the monthly report is a projection of the identical posting set).
     */
    @Test
    fun theAuditReadBackReportsTheFrozenBasisAndMovesNoAccounting() {
        val chain = openChain("audit")
        val accountId = chain.createSecondAccount()
        chain.createConfirmedTransfer(accountId)
        val evidenceId = chain.createImportEvidence()
        val sourceAccountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID)

        val countsBeforeChain = chain.formalCounts()
        val balancesBeforeChain = chain.balanceFingerprint()
        val postingsBeforeChain = chain.postingFingerprint(accountId, sourceAccountId)

        val leg = chain.queueRows(accountId).single()
        val bound = chain.bind(evidenceId, accountId)
        check(bound is P801BindEvidenceResult.Bound) { "the bind must be accepted, got $bound" }
        val proposals = chain.propose(leg)
        check(proposals is P801CandidateProposalResult.Success) { "the proposal read must answer, got $proposals" }
        val proposal = proposals.proposals.single()
        val confirmed = chain.confirm(proposal.evidence, proposal.match.candidates.single())
        check(confirmed is P801ConfirmLinkResult.Linked) { "the confirm must be accepted, got $confirmed" }

        val audit = chain.audit(leg.postingId)
        check(audit is P801ReconciledLegAuditResult.Success) { "the audit read must answer, got $audit" }
        val readBack = audit.audit
        assertEquals(leg.postingId, readBack.postingId)
        assertEquals(leg.transactionId, readBack.transactionId)

        val reconciliation = checkNotNull(readBack.reconciliation) { "the confirmed leg must carry a reconciliation row" }
        assertEquals(P408ReconciliationStatus.CHECKED, reconciliation.status)
        assertEquals("one leg holds exactly one evidence link", 1, readBack.evidence.size)
        val link = readBack.evidence.single()
        assertEquals(evidenceId, link.evidenceId)
        assertEquals(P408EvidenceResponsibility.DESTINATION_ASSET_POSTING, link.responsibility)
        assertEquals("active", link.state)

        val decision = checkNotNull(link.decision) { "a confirmed link must carry its request snapshot" }
        assertEquals("every new write is basis version 2", 2, decision.basisVersion)
        assertEquals(
            "the five-field funding identity, in the persisted (sorted) order",
            listOf("account", "amount", "currency", "direction", "occurred_at_window"),
            decision.matchBasis,
        )
        assertEquals(P408Matcher.DEFAULT_WINDOW_DAYS, decision.windowDays)
        assertEquals("the seeded evidence shares the posting's natural day", 0, decision.naturalDayDistance)
        assertEquals("confirm_match", decision.humanDecision)

        val source = link.source
        assertEquals(evidenceId, source.evidenceId)
        assertEquals(P801ChainFacts.INPUT_REF, source.importInputRef)
        assertEquals(0L, source.recordOrdinal)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE.storageValue, source.recordKind)
        assertEquals(P801ChainFacts.OCCURRED_AT_TEXT, source.occurredAt)

        // Reconciliation never changes accounting: identical counts, balances and posting rows.
        assertEquals(countsBeforeChain, chain.formalCounts())
        assertEquals(balancesBeforeChain, chain.balanceFingerprint())
        assertEquals(postingsBeforeChain, chain.postingFingerprint(accountId, sourceAccountId))
    }

    /**
     * P8-07 Q2 flow 2 (spec §2) on device: after the reconciliation confirm, the production
     * import-review read surface derives `usedForReconciliation` for the same candidate from its
     * active `evidence_link`; a second attempt to confirm that same source candidate is refused
     * with `IMPORT_EVIDENCE_ALREADY_RECONCILED` and moves no formal row or evidence-link count; and
     * the audit read-back still reports the identical link and source afterwards.
     */
    @Test
    fun aSecondImportConfirmationIsRejectedAndTheReconciliationStaysLinked() {
        val chain = openChain("q2-double-booking")
        val accountId = chain.createSecondAccount()
        val incomeCategoryId = chain.createIncomeCategoryLeaf()
        chain.createConfirmedTransfer(accountId)
        val sourceAccountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID)
        val seeded = chain.createImportCandidateEvidence()

        // The import-review read surface starts with the candidate not used for reconciliation.
        val reviewBefore =
            checkNotNull(chain.importReviewRow(seeded.candidateId)) {
                "the seeded candidate must be visible on the import-review surface"
            }
        assertEquals(seeded.evidenceId, reviewBefore.evidenceId)
        assertFalse("an unlinked candidate must not read as used for reconciliation", reviewBefore.usedForReconciliation)

        val leg = chain.queueRows(accountId).single()
        val bound = chain.bind(seeded.evidenceId, accountId)
        check(bound is P801BindEvidenceResult.Bound) { "the bind must be accepted, got $bound" }
        val proposals = chain.propose(leg)
        check(proposals is P801CandidateProposalResult.Success) { "the proposal read must answer, got $proposals" }
        val proposal = proposals.proposals.single()
        val confirmed = chain.confirm(proposal.evidence, proposal.match.candidates.single())
        check(confirmed is P801ConfirmLinkResult.Linked) { "the confirm must be accepted, got $confirmed" }

        // (a) The same candidate now reads as used for reconciliation, still anchored to its evidence.
        val reviewAfter =
            checkNotNull(chain.importReviewRow(seeded.candidateId)) {
                "the reconciled candidate must remain visible on the import-review surface"
            }
        assertEquals(seeded.evidenceId, reviewAfter.evidenceId)
        assertTrue("an active link must surface as used for reconciliation", reviewAfter.usedForReconciliation)

        // The audit read-back before the rejected second attempt.
        val auditBefore = chain.audit(leg.postingId)
        check(auditBefore is P801ReconciledLegAuditResult.Success) { "the audit read must answer, got $auditBefore" }
        val linkedBefore = auditBefore.audit.evidence.single()
        assertEquals(seeded.evidenceId, linkedBefore.evidenceId)
        assertEquals(P801ChainFacts.INPUT_REF, linkedBefore.source.importInputRef)

        // (b) Confirming the same source candidate again is refused with zero movement of formal
        // accounting, evidence links, balances, postings, or the candidate's own state and history.
        val countsBefore = chain.formalCounts()
        val balancesBefore = chain.balanceFingerprint()
        val postingsBefore = chain.postingFingerprint(accountId, sourceAccountId)
        val linkCountBefore = chain.activeEvidenceLinkCount(seeded.evidenceId)
        assertEquals("the confirmed reconciliation must hold exactly one active link", 1, linkCountBefore)
        val candidateBefore =
            checkNotNull(chain.importCandidateDetail(seeded.candidateId)) {
                "the seeded candidate detail must be readable"
            }
        val rejected = chain.confirmImportCandidate(seeded.candidateId, reviewAfter.contentHash, "p801-q2-second-confirm", incomeCategoryId)
        check(rejected is ImportCandidateDecisionResult.Rejected) { "the second confirmation must be rejected, got $rejected" }
        assertEquals("IMPORT_EVIDENCE_ALREADY_RECONCILED", rejected.diagnostic.code)
        assertEquals("the rejected confirmation must move no formal accounting", countsBefore, chain.formalCounts())
        assertEquals("the rejected confirmation must move no balance", balancesBefore, chain.balanceFingerprint())
        assertEquals("the rejected confirmation must move no posting", postingsBefore, chain.postingFingerprint(accountId, sourceAccountId))
        assertEquals("the rejected confirmation must add no evidence link", linkCountBefore, chain.activeEvidenceLinkCount(seeded.evidenceId))
        assertEquals(
            "the rejected confirmation must not change the candidate state or its status history",
            candidateBefore,
            chain.importCandidateDetail(seeded.candidateId),
        )

        // (c) The audit read-back is unchanged: the same single link to the same source.
        val auditAfter = chain.audit(leg.postingId)
        check(auditAfter is P801ReconciledLegAuditResult.Success) { "the audit read must still answer, got $auditAfter" }
        assertEquals("the audit read-back must be identical after the rejection", auditBefore.audit, auditAfter.audit)
        assertEquals(1, auditAfter.audit.evidence.size)
        val linkedEvidence = auditAfter.audit.evidence.single()
        assertEquals(seeded.evidenceId, linkedEvidence.evidenceId)
        assertEquals(P801ChainFacts.INPUT_REF, linkedEvidence.source.importInputRef)
        assertEquals(P408ReconciliationStatus.CHECKED, checkNotNull(auditAfter.audit.reconciliation).status)

        // Q2-F03 control on its own redirected ledger: the IDENTICAL request shape — same valid
        // income category and funding account — passes validation and creates exactly one formal
        // transaction when no active evidence link exists. This proves the rejection above is the
        // double-booking guard, not a malformed request.
        val control = P801ChainFixture("q2-control")
        try {
            control.open()
            val controlAccountId = control.createSecondAccount()
            val controlIncomeCategoryId = control.createIncomeCategoryLeaf()
            control.createConfirmedTransfer(controlAccountId)
            val controlSeeded = control.createImportCandidateEvidence()
            val controlHash =
                checkNotNull(control.importReviewRow(controlSeeded.candidateId)) {
                    "the control candidate must be readable"
                }.contentHash
            val controlCountsBefore = control.formalCounts()
            val accepted =
                control.confirmImportCandidate(
                    controlSeeded.candidateId,
                    controlHash,
                    "p801-q2-control-confirm",
                    controlIncomeCategoryId,
                )
            check(accepted is ImportCandidateDecisionResult.Accepted) {
                "the unlinked control must confirm, got $accepted"
            }
            val controlCountsAfter = control.formalCounts()
            assertEquals("the control must add exactly one transaction", controlCountsBefore[0] + 1, controlCountsAfter[0])
            assertEquals("the control must add exactly one version", controlCountsBefore[1] + 1, controlCountsAfter[1])
            assertEquals("the control must add exactly one posting set", controlCountsBefore[2] + 1, controlCountsAfter[2])
            assertEquals("the control must add exactly two postings", controlCountsBefore[3] + 2, controlCountsAfter[3])
            assertEquals(
                "the control must add exactly one effective transaction",
                controlCountsBefore[4] + 1,
                controlCountsAfter[4],
            )
        } finally {
            control.close()
        }
    }

    /**
     * V-10's lease/gateway leg on device: the same account-flow → queue → bind → proposal →
     * confirm → audit chain runs through the surviving runtime owner, `LedgerLeaseScope` and the
     * dark shell's lease-bound gateways ([LedgerLeaseDarkLedgerReadGateway] and
     * [LedgerLeaseDarkReconciliationGateway]). Every call acquires and releases the owner's
     * operation lease, the account flow lists the transfer's destination leg, the queue/summary
     * mirror the direct port reads, the bind creates the READY projection, the proposal proposes
     * the leg, the confirm links it and the audit reads the same CHECKED link back.
     */
    @Test
    fun theLeaseGatewaysRunTheAccountFlowAndReconciliationChain() {
        val chain = openChain("gateway")
        val accountId = chain.createSecondAccount()
        chain.createConfirmedTransfer(accountId)
        val evidenceId = chain.createImportEvidence()
        val scope = chain.leaseScope()
        val readGateway = LedgerLeaseDarkLedgerReadGateway(scope)
        val reconciliationGateway = LedgerLeaseDarkReconciliationGateway(scope)

        runBlocking {
            // Account flow: the destination leg is the account's single posting-flow row.
            val flow = readGateway.loadAccountFlow(accountId)
            check(flow is DarkAccountFlowResult.Loaded) { "the account flow read must land, got $flow" }
            assertEquals("the account flow must hold the transfer's destination leg", 1, flow.data.totalCount)
            val item = flow.data.items.single()
            assertEquals(P801ChainFacts.TRANSFER_MINOR, item.minorUnits)
            assertEquals(P801ChainFacts.currency, item.currency)

            // Queue page + summary through the dark reconciliation gateway.
            val page = reconciliationGateway.loadPage(accountId, after = null)
            check(page is DarkReconciliationPageResult.Loaded) { "the queue page must load, got $page" }
            val leg = page.page.rows.single()
            assertEquals(P801ChainFacts.TRANSFER_MINOR, leg.amountMinor)
            assertEquals(P408ReconciliationStatus.PENDING, leg.status)
            val summary = reconciliationGateway.loadSummary(accountId)
            check(summary is DarkReconciliationSummaryResult.Loaded) { "the summary must load, got $summary" }
            val total = summary.totals.single()
            assertEquals(P801ChainFacts.TRANSFER_MINOR, total.totalMinorUnits)
            assertEquals(1, total.rowCount)

            // Bind (derived write), propose the frozen matcher's candidate, confirm the link.
            val bound = reconciliationGateway.bind(evidenceId, accountId, P801ChainFacts.occurredAt)
            check(bound is DarkReconciliationBindResult.Bound) { "the bind must be accepted, got $bound" }
            assertEquals(P408ProjectionState.READY, bound.projection.state)
            val proposals = reconciliationGateway.proposeForLeg(leg)
            check(proposals is DarkReconciliationProposalsResult.Loaded) { "the proposals must load, got $proposals" }
            val proposal = proposals.proposals.single()
            assertEquals(evidenceId, proposal.evidence.evidenceId)
            assertEquals(P408MatchDisposition.PROPOSED_MATCH, proposal.match.disposition)
            val confirmed = reconciliationGateway.confirm(proposal.evidence, proposal.match.candidates.single())
            check(confirmed is DarkReconciliationConfirmResult.Linked) { "the confirm must link, got $confirmed" }

            // The audit read-back through the gateway reports the same CHECKED link.
            val audit = reconciliationGateway.loadAudit(leg.postingId)
            check(audit is DarkReconciliationAuditResult.Loaded) { "the audit must load, got $audit" }
            assertEquals(P408ReconciliationStatus.CHECKED, checkNotNull(audit.audit.reconciliation).status)
            val link = audit.audit.evidence.single()
            assertEquals(evidenceId, link.evidenceId)
            assertEquals("active", link.state)
        }
        assertEquals("every gateway call must release its operation lease", 0, chain.inFlightLeaseCount())
    }

    /** One freshly opened production graph over this case's own redirected ledger root. */
    private fun openChain(name: String): P801ChainFixture =
        P801ChainFixture(name).also { opened ->
            fixture = opened
            opened.open()
        }
}
