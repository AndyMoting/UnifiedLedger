package com.unifiedledger.data

import com.unifiedledger.application.P408CorrectLinkRequest
import com.unifiedledger.application.P408CorrectionReason
import com.unifiedledger.application.P408CorrectionResultState
import com.unifiedledger.application.P408EvidenceResponsibility
import com.unifiedledger.application.P408MaterializationRequest
import com.unifiedledger.application.P408ReconciliationResult
import com.unifiedledger.application.P408SuccessorLinkFacts
import com.unifiedledger.application.TransactionCorrectionRequestIdentity
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.data.SqlDelightEvidenceProjectionStore.EnsureReadyResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Posting

/**
 * P7-05 / D-228 J3 version-switch reconciliation composition (batch 4, task-17), shared by the
 * ordinary field correction and the later `route_replace` caller inside the SAME database
 * transaction as the correction commit.
 *
 * The composition turns the existing changed-leg invalidation into one reusable capability and
 * adds evidence inheritance: the old and the planned own real legs are compared on
 * `(accountId, signed amount, currency code, currency precision)`. A matched leg whose posting
 * set is rebuilt becomes a deferred `CHECKED` successor candidate; a changed or removed leg is
 * invalidated (`MISSING`) before the version CAS. The deferred successors run after the CAS, so
 * their new posting exists and is current.
 *
 * Gates and contracts:
 * - The new composition gate is the P801 kind-neutral current-effective real-leg query
 *   ([selectP801ReconciliationWriteIntegrity]); it is deliberately not the transfer-only P408
 *   gate, so an ordinary `EXPENSE`/`INCOME` field correction composes too. The public P408
 *   `correct` contract, and the P801 read queries' own contracts, stay unchanged.
 * - An old link must be the SINGLE current record of its evidence chain: the composition reads
 *   every link of the leg through [p801ReconciledLegEvidenceAudit] and requires exactly one
 *   latest-`active` record per active link, matching the link's evidence, candidate, request and
 *   responsibility, plus the link's own transaction/ownership. Anything else fails closed - a
 *   partial or ambiguous chain is never repaired by guessing.
 * - Inheritance keeps the same evidence authority: the projection is re-expressed only through
 *   [SqlDelightEvidenceProjectionStore.ensureCurrentForCorrection] for the SAME evidence and the
 *   new posting's account/currency, and the original source time (`source_occurred_at`) plus the
 *   frozen natural-day distance keep proving the window. The source record and the statistics
 *   time are never rewritten.
 * - Continuous inheritance reads the authority class the target link ALREADY has: a link created
 *   by the confirm path is proved by its `reconciliation_request_snapshot`, a D-113 CHECKED
 *   successor by its own `reconciliation_correction_snapshot` (matched on `successor_link_id`
 *   plus ledger, evidence, posting, transaction, responsibility and candidate). The two classes
 *   are never merged and no confirmation snapshot is fabricated for a successor, so a second
 *   rebuild of the same leg continues the chain hop by hop.
 * - A link whose v2 authority is missing, incomplete or ambiguous (no basis tokens,
 *   window/distance, source time or projection authority; two authorities for one link) CANNOT be
 *   safely continued: the composition rejects it instead of silently downgrading `CHECKED` to
 *   `MISSING` or leaving a stale active match.
 *
 * Every write happens inside the caller's transaction; the composition itself opens none. A
 * rejection is the caller's rollback signal, so an inner failure leaves no version, no successor
 * link and no invalidation behind.
 */
internal class SqlDelightVersionCorrectionReconciliation private constructor(
    private val database: LedgerDatabase,
    private val correctionStore: SqlDelightCorrectionStore,
) {
    private val projections = SqlDelightEvidenceProjectionStore.createShared(database)

    /** One deferred `CHECKED` successor: the old matched link and the new posting that keeps it. */
    internal data class PendingSuccessor(
        val ledgerId: String,
        val requestId: String,
        val evidenceId: String,
        val previousLinkId: String,
        val transactionId: String,
        val successorPostingId: String,
        val successorAccountId: String,
        val successorSignedAmountMinor: Long,
        val successorCurrencyCode: String,
        val successorCurrencyPrecision: Int,
        val candidateId: String,
        val matchBasis: Set<String>,
        val windowDays: Int,
        val naturalDayDistance: Int,
        val sourceOccurredAt: String,
        val confirmedAt: String,
    )

    /** Outcome of the pre-CAS pass: proceed with deferred successors, or fail the correction closed. */
    internal sealed interface InvalidationPass {
        data class Proceed(
            val pendingSuccessors: List<PendingSuccessor>,
        ) : InvalidationPass

        data class Rejected(
            val code: String,
        ) : InvalidationPass
    }

    /**
     * Pre-CAS pass. Changed/removed matched legs are invalidated (`MISSING`) through the internal
     * D-113 entry; unchanged matched legs are classified and deferred because their successor
     * needs the new posting to exist first. The result is never written outside the caller's
     * transaction, and a rejection must make the caller roll the whole correction back.
     */
    internal fun invalidateChangedLegs(
        identity: TransactionCorrectionRequestIdentity,
        snapshot: TransactionCorrectionRequestSnapshot,
        oldPostings: List<Posting>,
        newPostings: List<Posting>,
        reuseCurrentPostingSet: Boolean,
    ): InvalidationPass {
        if (reuseCurrentPostingSet) return InvalidationPass.Proceed(emptyList())
        val ledgerId = identity.ledgerId.value
        val unmatchedNew = newPostings.toMutableList()
        val pending = mutableListOf<PendingSuccessor>()
        for (oldPosting in oldPostings) {
            // P801 gate: only a current effective real-account leg can carry a reconciliation match.
            if (!currentEffectiveRealLeg(ledgerId, oldPosting.id.value)) continue
            val reconciliation =
                database.ledgerQueries
                    .selectP408PostingReconciliation(ledgerId, oldPosting.id.value)
                    .executeAsOneOrNull()
                    ?: continue
            val activeLinks =
                P408EvidenceResponsibility.entries
                    .flatMap { responsibility ->
                        database.ledgerQueries
                            .selectP408ActiveLinksForPostingResponsibility(
                                ledgerId,
                                oldPosting.id.value,
                                responsibility.storageValue,
                            ).executeAsList()
                    }.sortedBy { it.link_id }
            if (activeLinks.isEmpty()) continue

            val matchedNew = unmatchedNew.firstOrNull { newPosting -> sameEconomicLeg(oldPosting, newPosting) }
            val expectedResponsibility =
                P408EvidenceResponsibility.forDirectionOrNull(if (oldPosting.amount.minorUnits < 0L) "out" else "in")

            if (matchedNew == null) {
                // Changed/removed leg: invalidate now, exactly as the existing transfer path did.
                for (link in activeLinks) {
                    if (link.transaction_id != snapshot.transactionId.value) {
                        return InvalidationPass.Rejected(CODE_LINK_OWNERSHIP_MISMATCH)
                    }
                    val invalidation =
                        P408CorrectLinkRequest(
                            ledgerId = ledgerId,
                            requestId = "${identity.requestId.value}:invalidate:${link.link_id}",
                            evidenceId = link.evidence_id,
                            previousLinkId = link.link_id,
                            reason = P408CorrectionReason.POSTING_REPLACED,
                            affectedPostingId = oldPosting.id.value,
                            resultState = P408CorrectionResultState.MISSING,
                            confirmedAt = snapshot.statisticsAt.toString(),
                            reconciliationId = reconciliation.reconciliation_id,
                        )
                    if (correctionStore.reconcileVersionLink(invalidation) !is P408ReconciliationResult.Accepted) {
                        return InvalidationPass.Rejected(CODE_INVALIDATION_REJECTED)
                    }
                }
                continue
            }

            // Unchanged leg in a rebuilt posting set: the successor must re-prove the same
            // evidence against the new posting, so the old chain must be complete and unambiguous.
            unmatchedNew.remove(matchedNew)
            val audits = database.ledgerQueries.p801ReconciledLegEvidenceAudit(ledgerId, oldPosting.id.value).executeAsList()
            val activeAudits = audits.filter { it.link_state == "active" }
            if (activeAudits.size != activeLinks.size) {
                return InvalidationPass.Rejected(CODE_LINK_CURRENT_RECORD_AMBIGUOUS)
            }
            if (expectedResponsibility == null) return InvalidationPass.Rejected(CODE_LINK_RESPONSIBILITY_MISMATCH)
            for (link in activeLinks) {
                val audit =
                    activeAudits.firstOrNull { it.link_id == link.link_id }
                        ?: return InvalidationPass.Rejected(CODE_LINK_CURRENT_RECORD_AMBIGUOUS)
                if (audit.evidence_id != link.evidence_id ||
                    audit.candidate_id != link.candidate_id ||
                    audit.request_id != link.request_id ||
                    audit.responsibility != link.responsibility ||
                    link.transaction_id != snapshot.transactionId.value
                ) {
                    return InvalidationPass.Rejected(CODE_LINK_OWNERSHIP_MISMATCH)
                }
                if (link.responsibility != expectedResponsibility.storageValue) {
                    return InvalidationPass.Rejected(CODE_LINK_RESPONSIBILITY_MISMATCH)
                }
                // The authority that created THIS link proves the match, and only that class is
                // read: a link born from the confirm path carries its request snapshot, while a
                // D-113 CHECKED successor carries its own correction snapshot (matched on
                // `successor_link_id` plus ledger, evidence, posting, transaction, responsibility
                // and candidate). A successor has no request snapshot, so reading the confirmation
                // class - or writing one to keep the chain going - would be a fabricated proof.
                // Anything ambiguous or incomplete fails closed.
                val authorities =
                    database.versionCorrectionReconciliationQueries
                        .versionCorrectionLinkAuthority(ledgerId, link.link_id)
                        .executeAsList()
                if (authorities.size != 1) {
                    return InvalidationPass.Rejected(CODE_LINK_CURRENT_RECORD_AMBIGUOUS)
                }
                val authority = authorities.single()
                // v2-only: a legacy v1 authority has no projection authority, basis tokens or
                // window proof, so CHECKED cannot be continued safely.
                val basisVersion = authority.basis_version ?: return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                if (basisVersion != V2_BASIS_VERSION) {
                    return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                }
                val matchBasis =
                    authority.match_basis
                        ?.split(',')
                        ?.filter { token -> token.isNotBlank() }
                        ?.toSet()
                        ?: return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                if (matchBasis != EXPECTED_MATCH_BASIS) {
                    return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                }
                val windowDays = authority.window_days ?: return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                val naturalDayDistance =
                    authority.natural_day_distance ?: return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                val sourceOccurredAt = authority.source_occurred_at ?: return InvalidationPass.Rejected(CODE_CHAIN_SNAPSHOT_MISSING)
                pending +=
                    PendingSuccessor(
                        ledgerId = ledgerId,
                        requestId = "${identity.requestId.value}:successor:${link.link_id}",
                        evidenceId = link.evidence_id,
                        previousLinkId = link.link_id,
                        transactionId = snapshot.transactionId.value,
                        successorPostingId = matchedNew.id.value,
                        successorAccountId = matchedNew.accountId.value,
                        successorSignedAmountMinor = matchedNew.amount.minorUnits,
                        successorCurrencyCode = matchedNew.amount.currency.code,
                        successorCurrencyPrecision = matchedNew.amount.currency.precision,
                        candidateId = link.candidate_id,
                        matchBasis = matchBasis,
                        windowDays = windowDays.toInt(),
                        naturalDayDistance = naturalDayDistance.toInt(),
                        sourceOccurredAt = sourceOccurredAt,
                        confirmedAt = snapshot.statisticsAt.toString(),
                    )
            }
        }
        return InvalidationPass.Proceed(pending)
    }

    /**
     * Post-CAS pass. Every deferred unchanged leg gets its D-113 `CHECKED` successor pointing at
     * the new posting, with the projection re-expressed from the same evidence. The first
     * rejection is returned so the caller can roll the whole correction back; `null` means every
     * successor committed.
     */
    internal fun inheritUnchangedLegs(pendingSuccessors: List<PendingSuccessor>): P408ReconciliationResult? {
        for (candidate in pendingSuccessors) {
            val direction = if (candidate.successorSignedAmountMinor < 0L) "out" else "in"
            if (candidate.successorSignedAmountMinor == 0L) {
                return P408ReconciliationResult.Rejected(CODE_SUCCESSOR_FACTS_UNRESOLVED)
            }
            val responsibility =
                P408EvidenceResponsibility.forDirectionOrNull(direction)
                    ?: return P408ReconciliationResult.Rejected(CODE_SUCCESSOR_FACTS_UNRESOLVED)
            val ensured =
                projections.ensureCurrentForCorrection(
                    P408MaterializationRequest(
                        ledgerId = candidate.ledgerId,
                        requestId = candidate.requestId,
                        evidenceId = candidate.evidenceId,
                        targetAccountId = candidate.successorAccountId,
                        targetCurrencyCode = candidate.successorCurrencyCode,
                        targetCurrencyPrecision = candidate.successorCurrencyPrecision,
                        materializedAt = candidate.confirmedAt,
                    ),
                )
            val projection =
                when (ensured) {
                    is EnsureReadyResult.Ready -> ensured.projection
                    is EnsureReadyResult.NotReady -> return P408ReconciliationResult.Rejected(ensured.code)
                }
            val successor =
                P408SuccessorLinkFacts(
                    postingId = candidate.successorPostingId,
                    transactionId = candidate.transactionId,
                    amountMinor = projection.normalizedAmountMinor,
                    currencyCode = projection.currencyCode,
                    currencyPrecision = projection.currencyPrecision,
                    direction = direction,
                    accountId = candidate.successorAccountId,
                    responsibility = responsibility,
                    candidateId = candidate.candidateId,
                    matchBasis = candidate.matchBasis,
                    windowDays = candidate.windowDays,
                    naturalDayDistance = candidate.naturalDayDistance,
                    sourceOccurredAt = candidate.sourceOccurredAt,
                )
            val request =
                P408CorrectLinkRequest(
                    ledgerId = candidate.ledgerId,
                    requestId = candidate.requestId,
                    evidenceId = candidate.evidenceId,
                    previousLinkId = candidate.previousLinkId,
                    reason = P408CorrectionReason.POSTING_REPLACED,
                    affectedPostingId = candidate.successorPostingId,
                    resultState = P408CorrectionResultState.CHECKED,
                    successor = successor,
                    projectionId = projection.projectionId,
                    projectionRuleId = projection.ruleId,
                    projectionRuleVersion = projection.ruleVersion,
                    normalizedAmountMinor = projection.normalizedAmountMinor,
                    rawAmountMinor = projection.rawAmountMinor,
                    rawCurrencyPrecision = projection.rawCurrencyPrecision,
                    confirmedAt = candidate.confirmedAt,
                    successorLinkId = "${candidate.requestId}:link",
                    successorCreatedAt = candidate.confirmedAt,
                    reconciliationId = "${candidate.requestId}:reconciliation",
                )
            val result = correctionStore.reconcileVersionLink(request)
            if (result !is P408ReconciliationResult.Accepted) return result
        }
        return null
    }

    /** The P801 kind-neutral gate: a current, effective, composite-marked real-account leg. */
    private fun currentEffectiveRealLeg(
        ledgerId: String,
        postingId: String,
    ): Boolean =
        database.ledgerQueries
            .selectP801ReconciliationWriteIntegrity(ledgerId, postingId)
            .executeAsOneOrNull() != null

    /** Same own real leg: account, signed amount and the full currency (code + precision). */
    private fun sameEconomicLeg(
        oldPosting: Posting,
        newPosting: Posting,
    ): Boolean =
        oldPosting.accountId == newPosting.accountId &&
            oldPosting.amount.minorUnits == newPosting.amount.minorUnits &&
            oldPosting.amount.currency.code == newPosting.amount.currency.code &&
            oldPosting.amount.currency.precision == newPosting.amount.currency.precision

    internal companion object {
        /**
         * Mirrors the application-internal `REQUIRED_MATCH_BASIS` (frozen D-113 confirm basis,
         * spec section 2.6). The token set cannot be imported across the module boundary, so it
         * is pinned here; any drift fails closed at request construction instead of writing a
         * successor with an incomplete proof.
         */
        private val EXPECTED_MATCH_BASIS = setOf("account", "amount", "currency", "direction", "occurred_at_window")

        private const val V2_BASIS_VERSION = 2L

        const val CODE_LINK_OWNERSHIP_MISMATCH = "P408_VERSION_LINK_OWNERSHIP_MISMATCH"
        const val CODE_LINK_CURRENT_RECORD_AMBIGUOUS = "P408_VERSION_LINK_CURRENT_RECORD_AMBIGUOUS"
        const val CODE_LINK_RESPONSIBILITY_MISMATCH = "P408_VERSION_LINK_RESPONSIBILITY_MISMATCH"
        const val CODE_CHAIN_SNAPSHOT_MISSING = "P408_VERSION_CHAIN_SNAPSHOT_MISSING"
        const val CODE_INVALIDATION_REJECTED = "P408_VERSION_INVALIDATION_REJECTED"
        const val CODE_SUCCESSOR_FACTS_UNRESOLVED = "P408_VERSION_SUCCESSOR_FACTS_UNRESOLVED"

        internal fun create(
            database: LedgerDatabase,
            correctionStore: SqlDelightCorrectionStore,
        ): SqlDelightVersionCorrectionReconciliation = SqlDelightVersionCorrectionReconciliation(database, correctionStore)
    }
}
