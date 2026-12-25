package com.unifiedledger.ui.shell

import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.P408EvidenceProjection
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408ReconciliationReceipt
import com.unifiedledger.application.P801AccountReconciliationCursor
import com.unifiedledger.application.P801AccountReconciliationPageResult
import com.unifiedledger.application.P801AccountReconciliationQueuePage
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801AccountReconciliationStatusTotal
import com.unifiedledger.application.P801AccountReconciliationSummaryResult
import com.unifiedledger.application.P801BindEvidenceRefusal
import com.unifiedledger.application.P801BindEvidenceRequest
import com.unifiedledger.application.P801BindEvidenceResult
import com.unifiedledger.application.P801BindableEvidenceResult
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801CandidateProposalFailure
import com.unifiedledger.application.P801CandidateProposalResult
import com.unifiedledger.application.P801ConfirmLinkInput
import com.unifiedledger.application.P801ConfirmLinkRefusal
import com.unifiedledger.application.P801ConfirmLinkResult
import com.unifiedledger.application.P801ConfirmRequestIdentity
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.application.P801ReconciledLegAuditResult
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.application.P801ReconciliationIdSource
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Instant

internal const val DARK_RECONCILIATION_UNAVAILABLE_MESSAGE = "当前暂不支持账户对账"
internal const val DARK_RECONCILIATION_NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"
internal const val DARK_RECONCILIATION_READ_FAILED_MESSAGE = "对账数据读取失败，请稍后再试"
internal const val DARK_RECONCILIATION_AUDIT_FAILED_MESSAGE = "对账记录读取失败，请稍后再试"
internal const val DARK_RECONCILIATION_BIND_FAILED_MESSAGE = "绑定结果未确认，请稍后再试"
internal const val DARK_RECONCILIATION_CONFIRM_UNKNOWN_MESSAGE = "核对结果未确认，请重新进入查看状态，暂勿重复操作"
internal const val DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重试"

sealed interface DarkReconciliationPageResult {
    data class Loaded(
        val page: P801AccountReconciliationQueuePage,
    ) : DarkReconciliationPageResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationPageResult
}

sealed interface DarkReconciliationSummaryResult {
    data class Loaded(
        val totals: List<P801AccountReconciliationStatusTotal>,
    ) : DarkReconciliationSummaryResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationSummaryResult
}

sealed interface DarkReconciliationAuditResult {
    data class Loaded(
        val audit: P801ReconciledLegAudit,
    ) : DarkReconciliationAuditResult

    data object NotFound : DarkReconciliationAuditResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationAuditResult
}

sealed interface DarkReconciliationProposalsResult {
    data class Loaded(
        val proposals: List<P801CandidateProposal>,
    ) : DarkReconciliationProposalsResult

    data class Failed(
        val reason: P801CandidateProposalFailure,
    ) : DarkReconciliationProposalsResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationProposalsResult
}

sealed interface DarkReconciliationBindableResult {
    data class Loaded(
        val rows: List<P801ReconciliationCandidateEvidence>,
    ) : DarkReconciliationBindableResult

    data class Failed(
        val reason: P801CandidateProposalFailure,
    ) : DarkReconciliationBindableResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationBindableResult
}

sealed interface DarkReconciliationBindResult {
    data class Bound(
        val projection: P408EvidenceProjection,
    ) : DarkReconciliationBindResult

    data class NoChange(
        val projection: P408EvidenceProjection,
    ) : DarkReconciliationBindResult

    data class Rejected(
        val code: String,
    ) : DarkReconciliationBindResult

    data class Refused(
        val reason: P801BindEvidenceRefusal,
    ) : DarkReconciliationBindResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationBindResult
}

sealed interface DarkReconciliationConfirmResult {
    data class Linked(
        val receipt: P408ReconciliationReceipt,
    ) : DarkReconciliationConfirmResult

    data class NoChange(
        val receipt: P408ReconciliationReceipt,
    ) : DarkReconciliationConfirmResult

    data class Rejected(
        val code: String,
    ) : DarkReconciliationConfirmResult

    data class Refused(
        val reason: P801ConfirmLinkRefusal,
    ) : DarkReconciliationConfirmResult

    data class Unavailable(
        val message: String,
    ) : DarkReconciliationConfirmResult
}

/**
 * The dark shell's account-reconciliation seam. Every call runs inside the owner's operation
 * lease on [Dispatchers.IO]; a not-Ready runtime or a superseded graph lands as a typed
 * `Unavailable`, never as an empty page, a zero total or a fake write result.
 */
interface DarkReconciliationGateway {
    val available: Boolean get() = false

    /** The active ledger's id when the gateway can resolve it; used to key confirm identities. */
    val ledgerId: LedgerId? get() = null

    /** The ledger clock's current time, when the composition exposes one. */
    fun currentTime(): Instant? = null

    /** A fresh confirm request identity frozen before the first confirm attempt, when wired. */
    fun newConfirmRequestIdentity(): P801ConfirmRequestIdentity? = null

    suspend fun loadPage(
        accountId: AccountId,
        after: P801AccountReconciliationCursor?,
    ): DarkReconciliationPageResult = DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)

    suspend fun loadSummary(accountId: AccountId): DarkReconciliationSummaryResult = DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)

    suspend fun loadAudit(postingId: PostingId): DarkReconciliationAuditResult = DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)

    suspend fun proposeForLeg(leg: P801AccountReconciliationQueueRow): DarkReconciliationProposalsResult = DarkReconciliationProposalsResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)

    suspend fun loadBindableEvidence(leg: P801AccountReconciliationQueueRow): DarkReconciliationBindableResult = DarkReconciliationBindableResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)

    suspend fun bind(
        evidenceId: String,
        targetAccountId: AccountId,
        materializedAt: Instant,
    ): DarkReconciliationBindResult = DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)

    suspend fun confirm(
        evidence: P801ReconciliationCandidateEvidence,
        candidate: P408MatchCandidate,
        identity: P801ConfirmRequestIdentity? = null,
    ): DarkReconciliationConfirmResult = DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
}

class LedgerLeaseDarkReconciliationGateway(
    private val leaseScope: LedgerLeaseScope,
    private val reconciliationIdSource: P801ReconciliationIdSource? = null,
    private val clock: LedgerClock? = null,
) : DarkReconciliationGateway {
    override val available: Boolean
        get() = leaseScope.surfaces.accountReconciliationDetail

    override val ledgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override fun currentTime(): Instant? {
        if (!available) return null
        return runCatching { clock?.now() ?: leaseScope.ledgerClock.now() }.getOrNull()
    }

    override fun newConfirmRequestIdentity(): P801ConfirmRequestIdentity? {
        if (!available) return null
        val source = reconciliationIdSource ?: return null
        val now = runCatching { clock?.now() ?: leaseScope.ledgerClock.now() }.getOrNull() ?: return null
        val ids = source.next()
        return P801ConfirmRequestIdentity(
            requestId = ids.requestId,
            linkId = ids.linkId,
            reconciliationId = ids.reconciliationId,
            confirmedAt = now,
        )
    }

    override suspend fun loadPage(
        accountId: AccountId,
        after: P801AccountReconciliationCursor?,
    ): DarkReconciliationPageResult =
        leasedReconciliation<DarkReconciliationPageResult>(
            notReady = { DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE) },
        ) { facade ->
            val read =
                leaseScope.accountReconciliationRead
                    ?: return@leasedReconciliation DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            when (val result = read.loadAccountReconciliationPage(facade.ledgerId, accountId, after)) {
                is P801AccountReconciliationPageResult.Success ->
                    DarkReconciliationPageResult.Loaded(result.page)
                is P801AccountReconciliationPageResult.Failed ->
                    DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        }

    override suspend fun loadSummary(accountId: AccountId): DarkReconciliationSummaryResult =
        leasedReconciliation<DarkReconciliationSummaryResult>(
            notReady = { DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE) },
        ) { facade ->
            val read =
                leaseScope.accountReconciliationRead
                    ?: return@leasedReconciliation DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            when (val result = read.loadAccountReconciliationSummary(facade.ledgerId, accountId)) {
                is P801AccountReconciliationSummaryResult.Success ->
                    DarkReconciliationSummaryResult.Loaded(result.totals)
                is P801AccountReconciliationSummaryResult.Failed ->
                    DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        }

    override suspend fun loadAudit(postingId: PostingId): DarkReconciliationAuditResult =
        leasedReconciliation<DarkReconciliationAuditResult>(
            notReady = { DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_AUDIT_FAILED_MESSAGE) },
        ) { facade ->
            val read =
                leaseScope.accountReconciliationRead
                    ?: return@leasedReconciliation DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            when (val result = read.loadReconciledLegAudit(facade.ledgerId, postingId)) {
                is P801ReconciledLegAuditResult.Success ->
                    DarkReconciliationAuditResult.Loaded(result.audit)
                P801ReconciledLegAuditResult.NotFound ->
                    DarkReconciliationAuditResult.NotFound
                is P801ReconciledLegAuditResult.Failed ->
                    DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_AUDIT_FAILED_MESSAGE)
            }
        }

    override suspend fun proposeForLeg(leg: P801AccountReconciliationQueueRow): DarkReconciliationProposalsResult =
        leasedReconciliation<DarkReconciliationProposalsResult>(
            notReady = { DarkReconciliationProposalsResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationProposalsResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationProposalsResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE) },
        ) { facade ->
            val propose =
                leaseScope.proposeReconciliationCandidates
                    ?: return@leasedReconciliation DarkReconciliationProposalsResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            when (val result = propose.proposeForAccountLeg(facade.ledgerId, leg)) {
                is P801CandidateProposalResult.Success ->
                    DarkReconciliationProposalsResult.Loaded(result.proposals)
                is P801CandidateProposalResult.Failed ->
                    DarkReconciliationProposalsResult.Failed(result.reason)
            }
        }

    override suspend fun loadBindableEvidence(leg: P801AccountReconciliationQueueRow): DarkReconciliationBindableResult =
        leasedReconciliation<DarkReconciliationBindableResult>(
            notReady = { DarkReconciliationBindableResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationBindableResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationBindableResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE) },
        ) { facade ->
            val propose =
                leaseScope.proposeReconciliationCandidates
                    ?: return@leasedReconciliation DarkReconciliationBindableResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            when (val result = propose.bindableEvidenceForAccountLeg(facade.ledgerId, leg)) {
                is P801BindableEvidenceResult.Success ->
                    DarkReconciliationBindableResult.Loaded(result.rows)
                is P801BindableEvidenceResult.Failed ->
                    DarkReconciliationBindableResult.Failed(result.reason)
            }
        }

    override suspend fun bind(
        evidenceId: String,
        targetAccountId: AccountId,
        materializedAt: Instant,
    ): DarkReconciliationBindResult =
        leasedReconciliation<DarkReconciliationBindResult>(
            notReady = { DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_BIND_FAILED_MESSAGE) },
        ) { facade ->
            val bind =
                leaseScope.bindReconciliationEvidence
                    ?: return@leasedReconciliation DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            val request =
                P801BindEvidenceRequest(
                    ledgerId = facade.ledgerId,
                    evidenceId = evidenceId,
                    targetAccountId = targetAccountId,
                    materializedAt = materializedAt,
                )
            when (val result = bind.bind(request)) {
                is P801BindEvidenceResult.Bound ->
                    DarkReconciliationBindResult.Bound(result.projection)
                is P801BindEvidenceResult.NoChange ->
                    DarkReconciliationBindResult.NoChange(result.projection)
                is P801BindEvidenceResult.Rejected ->
                    DarkReconciliationBindResult.Rejected(result.code)
                is P801BindEvidenceResult.Refused ->
                    DarkReconciliationBindResult.Refused(result.reason)
            }
        }

    override suspend fun confirm(
        evidence: P801ReconciliationCandidateEvidence,
        candidate: P408MatchCandidate,
        identity: P801ConfirmRequestIdentity?,
    ): DarkReconciliationConfirmResult =
        leasedReconciliation<DarkReconciliationConfirmResult>(
            notReady = { DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_NOT_READY_MESSAGE) },
            stale = { DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_GENERATION_CHANGED_MESSAGE) },
            failed = { DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_CONFIRM_UNKNOWN_MESSAGE) },
        ) { facade ->
            val confirm =
                leaseScope.confirmReconciliationLink
                    ?: return@leasedReconciliation DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
            val input =
                P801ConfirmLinkInput(
                    ledgerId = facade.ledgerId,
                    evidence = evidence,
                    candidate = candidate,
                    identity = identity,
                )
            when (val result = confirm.confirm(input)) {
                is P801ConfirmLinkResult.Linked ->
                    DarkReconciliationConfirmResult.Linked(result.receipt)
                is P801ConfirmLinkResult.NoChange ->
                    DarkReconciliationConfirmResult.NoChange(result.receipt)
                is P801ConfirmLinkResult.Rejected ->
                    DarkReconciliationConfirmResult.Rejected(result.code)
                is P801ConfirmLinkResult.Refused ->
                    DarkReconciliationConfirmResult.Refused(result.reason)
            }
        }

    private suspend fun <T> leasedReconciliation(
        notReady: () -> T,
        stale: () -> T,
        failed: () -> T,
        block: (P503LedgerFacade) -> T,
    ): T =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leasedCurrentGraph { facade, _ -> block(facade) }) {
                    LeaseOutcome.NotReady -> notReady()
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            stale()
                        }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failed()
            }
        }
}
