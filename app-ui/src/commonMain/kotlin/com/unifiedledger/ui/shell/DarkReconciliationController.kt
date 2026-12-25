package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801AccountReconciliationCursor
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801AccountReconciliationStatusTotal
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801ConfirmRequestIdentity
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.application.P801ReconciliationIdSource
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.RECONCILIATION_UNKNOWN_RESULT_TEXT
import com.unifiedledger.ui.reconciliationAuditFailureText
import com.unifiedledger.ui.reconciliationAuditNotFoundText
import com.unifiedledger.ui.reconciliationBindRefusalText
import com.unifiedledger.ui.reconciliationBindableEvidenceFailureText
import com.unifiedledger.ui.reconciliationCandidateBlockReason
import com.unifiedledger.ui.reconciliationFailureText
import com.unifiedledger.ui.reconciliationProposalFailureText
import com.unifiedledger.ui.reconciliationRefusalText
import kotlinx.coroutines.CancellationException
import kotlin.time.Instant

internal const val DARK_RECONCILIATION_NO_SELECTION_MESSAGE = "请选择要确认的记录"
internal const val DARK_RECONCILIATION_NO_BIND_EVIDENCE_MESSAGE = "请选择要绑定的导入证据"
internal const val DARK_RECONCILIATION_NO_TIME_MESSAGE = "暂时无法确定绑定时间"
internal const val DARK_RECONCILIATION_BUSY_MESSAGE = "正在处理，请稍候"

internal data class DarkReconciliationSummaryRow(
    val currency: CurrencyUnit,
    val status: P408ReconciliationStatus,
    val totalMinorUnits: Long?,
    val rowCount: Int?,
)

/**
 * The per-currency × five-state summary grid. Every status of every currency present in the
 * receipt has a row; an absent group keeps `null` (rendered as the typed absence dash), never a
 * fabricated zero.
 */
internal fun darkReconciliationSummaryRows(
    totals: List<P801AccountReconciliationStatusTotal>,
): List<DarkReconciliationSummaryRow> {
    val currencies = totals.map { total -> total.currency }.distinct()
    return currencies.flatMap { currency ->
        P408ReconciliationStatus.entries.map { status ->
            val total = totals.firstOrNull { row -> row.currency == currency && row.status == status }
            DarkReconciliationSummaryRow(
                currency = currency,
                status = status,
                totalMinorUnits = total?.totalMinorUnits,
                rowCount = total?.rowCount,
            )
        }
    }
}

private data class ConfirmKey(
    val evidenceId: String,
    val postingId: String,
)

private data class DetailPayload(
    val proposals: DarkReconciliationProposalsResult,
    val bindable: DarkReconciliationBindableResult,
    val audit: DarkReconciliationAuditResult,
)

internal class DarkReconciliationController(
    private val gateway: DarkReconciliationGateway?,
    private val accountId: AccountId? = null,
    private val onChanged: () -> Unit = {},
    private val newConfirmIdentity: (() -> P801ConfirmRequestIdentity?)? = null,
    private val reconciliationIdSource: P801ReconciliationIdSource? = null,
    private val clock: LedgerClock? = null,
) {
    var rows by mutableStateOf<List<P801AccountReconciliationQueueRow>>(emptyList())
        private set
    var totals by mutableStateOf<List<P801AccountReconciliationStatusTotal>>(emptyList())
        private set
    var nextCursor by mutableStateOf<P801AccountReconciliationCursor?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var rowsError by mutableStateOf<String?>(null)
        private set
    var summaryError by mutableStateOf<String?>(null)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var loadMoreError by mutableStateOf<String?>(null)
        private set

    var selectedLeg by mutableStateOf<P801AccountReconciliationQueueRow?>(null)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var proposals by mutableStateOf<List<P801CandidateProposal>>(emptyList())
        private set
    var proposalsError by mutableStateOf<String?>(null)
        private set
    var bindableEvidence by mutableStateOf<List<P801ReconciliationCandidateEvidence>>(emptyList())
        private set
    var bindableError by mutableStateOf<String?>(null)
        private set
    var audit by mutableStateOf<P801ReconciledLegAudit?>(null)
        private set
    var auditNotFound by mutableStateOf(false)
        private set
    var auditError by mutableStateOf<String?>(null)
        private set
    var selectedProposalIndex by mutableStateOf<Int?>(null)
        private set
    var selectedCandidateIndex by mutableStateOf<Int?>(null)
        private set
    var selectedBindEvidenceId by mutableStateOf<String?>(null)
        private set
    var detailNotice by mutableStateOf<String?>(null)
        private set
    var detailNoticeIsError by mutableStateOf(false)
        private set
    var binding by mutableStateOf(false)
        private set
    var confirming by mutableStateOf(false)
        private set

    /** The frozen request identity of the currently selected leg/pair, if any. */
    var pendingConfirmIdentity by mutableStateOf<P801ConfirmRequestIdentity?>(null)
        private set

    private var currentAccountId: AccountId? = accountId
    private val frozenConfirmIdentities = LinkedHashMap<ConfirmKey, P801ConfirmRequestIdentity>()
    private var activeConfirmKey: ConfirmKey? = null
    private var confirmingLegPostingId: String? = null
    private var queueRequestId = 0L
    private var detailRequestId = 0L

    val available: Boolean
        get() = gateway?.available == true

    val summaryRows: List<DarkReconciliationSummaryRow>
        get() = darkReconciliationSummaryRows(totals)

    val isEmptyQueue: Boolean
        get() = rows.isEmpty() && nextCursor == null && rowsError == null && !loading

    val selectedPair: Pair<P801CandidateProposal, P408MatchCandidate>?
        get() {
            val proposalIndex = selectedProposalIndex ?: return null
            val candidateIndex = selectedCandidateIndex ?: return null
            val proposal = proposals.getOrNull(proposalIndex) ?: return null
            val candidate = proposal.match.candidates.getOrNull(candidateIndex) ?: return null
            return proposal to candidate
        }

    val selectedConfirmBlockReason: String?
        get() {
            val (_, candidate) = selectedPair ?: return DARK_RECONCILIATION_NO_SELECTION_MESSAGE
            return reconciliationCandidateBlockReason(candidate, audit, selectedLeg?.postingId)
        }

    val confirmEnabled: Boolean
        get() = !confirming && !binding && available && selectedPair != null && selectedConfirmBlockReason == null

    val bindEnabled: Boolean
        get() =
            !binding &&
                !confirming &&
                available &&
                selectedBindEvidenceId != null &&
                (currentAccountId ?: selectedLeg?.accountId) != null

    val hasUnresolvedConfirm: Boolean
        get() = confirming || frozenConfirmIdentities.isNotEmpty() || pendingConfirmIdentity != null

    /** Back/close is blocked while a reconciliation write is actually in flight. */
    val canDismissLeg: Boolean
        get() = !confirming && !binding

    suspend fun loadQueue(targetAccountId: AccountId? = currentAccountId) {
        val resolvedAccountId = targetAccountId ?: currentAccountId ?: return
        currentAccountId = resolvedAccountId
        val requestId = ++queueRequestId
        loading = true
        loadingMore = false
        rowsError = null
        summaryError = null
        loadMoreError = null
        val active = gateway
        if (active == null || !active.available) {
            if (requestId == queueRequestId) {
                loading = false
                rows = emptyList()
                totals = emptyList()
                nextCursor = null
                rowsError = DARK_RECONCILIATION_UNAVAILABLE_MESSAGE
                summaryError = DARK_RECONCILIATION_UNAVAILABLE_MESSAGE
            }
            return
        }
        val summaryResult =
            try {
                active.loadSummary(resolvedAccountId)
            } catch (cancelled: CancellationException) {
                if (requestId == queueRequestId) loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationSummaryResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        val pageResult =
            try {
                active.loadPage(resolvedAccountId, after = null)
            } catch (cancelled: CancellationException) {
                if (requestId == queueRequestId) loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        if (requestId != queueRequestId) return
        loading = false
        when (summaryResult) {
            is DarkReconciliationSummaryResult.Loaded -> {
                totals = summaryResult.totals
                summaryError = null
            }
            is DarkReconciliationSummaryResult.Unavailable -> {
                totals = emptyList()
                summaryError = summaryResult.message
            }
        }
        when (pageResult) {
            is DarkReconciliationPageResult.Loaded -> {
                rows = pageResult.page.rows
                nextCursor = pageResult.page.nextCursor
                rowsError = null
            }
            is DarkReconciliationPageResult.Unavailable -> {
                rows = emptyList()
                nextCursor = null
                rowsError = pageResult.message
            }
        }
    }

    suspend fun load(targetAccountId: AccountId? = currentAccountId) = loadQueue(targetAccountId)

    suspend fun loadMore() {
        if (loading || loadingMore) return
        val cursor = nextCursor ?: return
        val resolvedAccountId = currentAccountId ?: return
        val active = gateway
        if (active == null || !active.available) {
            loadMoreError = DARK_RECONCILIATION_UNAVAILABLE_MESSAGE
            return
        }
        val requestId = queueRequestId
        loadingMore = true
        loadMoreError = null
        val result =
            try {
                active.loadPage(resolvedAccountId, cursor)
            } catch (cancelled: CancellationException) {
                if (requestId == queueRequestId) loadingMore = false
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationPageResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        if (requestId != queueRequestId) return
        loadingMore = false
        when (result) {
            is DarkReconciliationPageResult.Loaded -> {
                val existingIds = rows.mapTo(HashSet()) { row -> row.postingId }
                rows = rows + result.page.rows.filter { row -> row.postingId !in existingIds }
                nextCursor = result.page.nextCursor
            }
            is DarkReconciliationPageResult.Unavailable -> {
                loadMoreError = result.message
            }
        }
    }

    suspend fun openLeg(leg: P801AccountReconciliationQueueRow) {
        val requestId = ++detailRequestId
        selectedLeg = leg
        detailLoading = true
        proposals = emptyList()
        proposalsError = null
        bindableEvidence = emptyList()
        bindableError = null
        audit = null
        auditNotFound = false
        auditError = null
        selectedProposalIndex = null
        selectedCandidateIndex = null
        selectedBindEvidenceId = null
        detailNotice = null
        detailNoticeIsError = false
        activeConfirmKey = null
        pendingConfirmIdentity = null
        val active = gateway
        if (active == null || !active.available) {
            if (requestId == detailRequestId) {
                detailLoading = false
                proposalsError = DARK_RECONCILIATION_UNAVAILABLE_MESSAGE
                bindableError = DARK_RECONCILIATION_UNAVAILABLE_MESSAGE
                auditError = DARK_RECONCILIATION_UNAVAILABLE_MESSAGE
            }
            return
        }
        val payload =
            try {
                fetchDetailPayload(active, leg)
            } catch (cancelled: CancellationException) {
                if (requestId == detailRequestId) detailLoading = false
                throw cancelled
            }
        if (requestId != detailRequestId) return
        detailLoading = false
        applyDetailPayload(payload)
    }

    fun closeLeg() {
        if (confirming && selectedLeg?.postingId?.value == confirmingLegPostingId) return
        detailRequestId += 1
        selectedLeg = null
        detailLoading = false
        proposals = emptyList()
        proposalsError = null
        bindableEvidence = emptyList()
        bindableError = null
        audit = null
        auditNotFound = false
        auditError = null
        selectedProposalIndex = null
        selectedCandidateIndex = null
        selectedBindEvidenceId = null
        detailNotice = null
        detailNoticeIsError = false
        // Frozen identities are retained per pair so returning to this leg cannot mint a fresh id.
        activeConfirmKey = null
        pendingConfirmIdentity = null
    }

    fun selectCandidate(
        proposalIndex: Int,
        candidateIndex: Int,
    ): Boolean {
        val proposal = proposals.getOrNull(proposalIndex) ?: return false
        val candidate = proposal.match.candidates.getOrNull(candidateIndex) ?: return false
        val key = ConfirmKey(proposal.evidence.evidenceId, candidate.posting.postingId)
        if (confirming && selectedLeg?.postingId?.value == confirmingLegPostingId) return false
        val activeUnresolvedKey = activeConfirmKey
        if (
            activeUnresolvedKey != null &&
            activeUnresolvedKey != key &&
            frozenConfirmIdentities.containsKey(activeUnresolvedKey)
        ) {
            return false
        }
        activeConfirmKey = key
        pendingConfirmIdentity = frozenConfirmIdentities[key]
        selectedProposalIndex = proposalIndex
        selectedCandidateIndex = candidateIndex
        return true
    }

    fun selectBindEvidence(evidenceId: String): Boolean {
        if (bindableEvidence.none { row -> row.evidenceId == evidenceId }) return false
        selectedBindEvidenceId = evidenceId
        return true
    }

    fun clearDetailNotice() {
        detailNotice = null
        detailNoticeIsError = false
    }

    private data class ReconciliationWriteContext(
        val legPostingId: String?,
        val generation: Long,
    )

    private fun captureWriteContext(): ReconciliationWriteContext =
        ReconciliationWriteContext(
            legPostingId = selectedLeg?.postingId?.value,
            generation = detailRequestId,
        )

    private fun contextStillActive(context: ReconciliationWriteContext): Boolean = selectedLeg?.postingId?.value == context.legPostingId && detailRequestId == context.generation

    suspend fun bind(
        evidenceId: String? = null,
        targetAccountId: AccountId? = null,
        materializedAt: Instant? = null,
    ): DarkReconciliationBindResult {
        val selectedEvidenceId = evidenceId ?: selectedBindEvidenceId
        if (selectedEvidenceId.isNullOrBlank()) {
            return DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_NO_BIND_EVIDENCE_MESSAGE)
        }
        if (binding || confirming) return DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_BUSY_MESSAGE)
        val active = gateway
        if (active == null || !active.available) {
            return DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
        }
        val target =
            targetAccountId ?: currentAccountId ?: selectedLeg?.accountId
                ?: return DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_NO_BIND_EVIDENCE_MESSAGE)
        val resolvedTime =
            materializedAt ?: clock?.now() ?: active.currentTime()
                ?: return DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_NO_TIME_MESSAGE)
        val context = captureWriteContext()
        binding = true
        detailNotice = null
        detailNoticeIsError = false
        val result =
            try {
                active.bind(
                    evidenceId = selectedEvidenceId,
                    targetAccountId = target,
                    materializedAt = resolvedTime,
                )
            } catch (cancelled: CancellationException) {
                binding = false
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationBindResult.Unavailable(DARK_RECONCILIATION_BIND_FAILED_MESSAGE)
            }
        binding = false
        landBindResult(result, context, target)
        return result
    }

    suspend fun confirm(identity: P801ConfirmRequestIdentity? = null): DarkReconciliationConfirmResult {
        val pair =
            selectedPair
                ?: return DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_NO_SELECTION_MESSAGE)
        val (proposal, candidate) = pair
        if (binding || confirming) return DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_BUSY_MESSAGE)
        val active = gateway
        if (active == null || !active.available) {
            return DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_UNAVAILABLE_MESSAGE)
        }
        val context = captureWriteContext()
        val key = ConfirmKey(proposal.evidence.evidenceId, candidate.posting.postingId)
        val frozen = frozenConfirmIdentities[key]
        val chosenIdentity = frozen ?: identity ?: newConfirmIdentityFor(active)
        if (chosenIdentity != null) {
            frozenConfirmIdentities[key] = chosenIdentity
            activeConfirmKey = key
            pendingConfirmIdentity = chosenIdentity
        }
        confirming = true
        confirmingLegPostingId = context.legPostingId
        detailNotice = null
        detailNoticeIsError = false
        val result =
            try {
                active.confirm(
                    evidence = proposal.evidence,
                    candidate = candidate,
                    identity = chosenIdentity,
                )
            } catch (cancelled: CancellationException) {
                confirming = false
                confirmingLegPostingId = null
                syncActiveConfirmIdentity()
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationConfirmResult.Unavailable(DARK_RECONCILIATION_CONFIRM_UNKNOWN_MESSAGE)
            }
        confirming = false
        confirmingLegPostingId = null
        landConfirmResult(result, proposal, key, context)
        return result
    }

    private fun newConfirmIdentityFor(active: DarkReconciliationGateway): P801ConfirmRequestIdentity? {
        newConfirmIdentity?.invoke()?.let { identity -> return identity }
        active.newConfirmRequestIdentity()?.let { identity -> return identity }
        val source = reconciliationIdSource ?: return null
        val now = clock?.now() ?: active.currentTime() ?: return null
        val ids = source.next()
        return P801ConfirmRequestIdentity(
            requestId = ids.requestId,
            linkId = ids.linkId,
            reconciliationId = ids.reconciliationId,
            confirmedAt = now,
        )
    }

    private suspend fun fetchDetailPayload(
        active: DarkReconciliationGateway,
        leg: P801AccountReconciliationQueueRow,
    ): DetailPayload {
        val proposalsResult =
            try {
                active.proposeForLeg(leg)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationProposalsResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        val bindableResult =
            try {
                active.loadBindableEvidence(leg)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationBindableResult.Unavailable(DARK_RECONCILIATION_READ_FAILED_MESSAGE)
            }
        val auditResult =
            try {
                active.loadAudit(leg.postingId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkReconciliationAuditResult.Unavailable(DARK_RECONCILIATION_AUDIT_FAILED_MESSAGE)
            }
        return DetailPayload(proposals = proposalsResult, bindable = bindableResult, audit = auditResult)
    }

    private fun applyDetailPayload(payload: DetailPayload) {
        when (val result = payload.proposals) {
            is DarkReconciliationProposalsResult.Loaded -> {
                proposals = result.proposals
                proposalsError = null
            }
            is DarkReconciliationProposalsResult.Failed -> {
                proposals = emptyList()
                proposalsError = reconciliationProposalFailureText(result.reason)
            }
            is DarkReconciliationProposalsResult.Unavailable -> {
                proposals = emptyList()
                proposalsError = result.message
            }
        }
        when (val result = payload.bindable) {
            is DarkReconciliationBindableResult.Loaded -> {
                bindableEvidence = result.rows
                bindableError = null
            }
            is DarkReconciliationBindableResult.Failed -> {
                bindableEvidence = emptyList()
                bindableError = reconciliationBindableEvidenceFailureText()
            }
            is DarkReconciliationBindableResult.Unavailable -> {
                bindableEvidence = emptyList()
                bindableError = result.message
            }
        }
        when (val result = payload.audit) {
            is DarkReconciliationAuditResult.Loaded -> {
                audit = result.audit
                auditNotFound = false
                auditError = null
            }
            DarkReconciliationAuditResult.NotFound -> {
                audit = null
                auditNotFound = true
                auditError = reconciliationAuditNotFoundText()
            }
            is DarkReconciliationAuditResult.Unavailable -> {
                audit = null
                auditNotFound = false
                auditError = result.message.ifBlank { reconciliationAuditFailureText() }
            }
        }
    }

    private suspend fun landBindResult(
        result: DarkReconciliationBindResult,
        context: ReconciliationWriteContext,
        targetAccountId: AccountId,
    ) {
        val contextActive = contextStillActive(context)
        val notice =
            when (result) {
                is DarkReconciliationBindResult.Bound -> "已绑定，该导入行现在可用于核对。"
                is DarkReconciliationBindResult.NoChange -> "绑定已存在，无需重复操作。"
                is DarkReconciliationBindResult.Rejected -> reconciliationFailureText(result.code)
                is DarkReconciliationBindResult.Refused -> reconciliationBindRefusalText(result.reason)
                is DarkReconciliationBindResult.Unavailable -> result.message
            }
        val noticeIsError =
            result !is DarkReconciliationBindResult.Bound &&
                result !is DarkReconciliationBindResult.NoChange
        if (contextActive) {
            detailNotice = notice
            detailNoticeIsError = noticeIsError
        }
        if (result is DarkReconciliationBindResult.Bound || result is DarkReconciliationBindResult.NoChange) {
            onChanged()
            if (contextActive) {
                selectedBindEvidenceId = null
                refreshDetailPayloadAfterWrite(clearSelection = true, context = context)
            }
            refreshQueueAndSummaryAfterWrite(targetAccountId)
        }
    }

    private suspend fun landConfirmResult(
        result: DarkReconciliationConfirmResult,
        proposal: P801CandidateProposal,
        key: ConfirmKey,
        context: ReconciliationWriteContext,
    ) {
        val contextActive = contextStillActive(context)
        val notice =
            when (result) {
                is DarkReconciliationConfirmResult.Linked -> "已核对，对账记录已刷新。"
                is DarkReconciliationConfirmResult.NoChange -> "之前已确认过，无需重复操作。"
                is DarkReconciliationConfirmResult.Rejected -> reconciliationFailureText(result.code)
                is DarkReconciliationConfirmResult.Refused ->
                    reconciliationRefusalText(result.reason, proposal.evidence.projection?.rejectionCode)
                is DarkReconciliationConfirmResult.Unavailable ->
                    result.message.ifBlank { RECONCILIATION_UNKNOWN_RESULT_TEXT }
            }
        val noticeIsError =
            result is DarkReconciliationConfirmResult.Rejected ||
                result is DarkReconciliationConfirmResult.Refused ||
                result is DarkReconciliationConfirmResult.Unavailable
        if (contextActive) {
            detailNotice = notice
            detailNoticeIsError = noticeIsError
        }
        when (result) {
            is DarkReconciliationConfirmResult.Linked,
            is DarkReconciliationConfirmResult.NoChange,
            -> {
                clearFrozenConfirmIdentity(key)
                onChanged()
                if (contextActive) {
                    selectedProposalIndex = null
                    selectedCandidateIndex = null
                    selectedBindEvidenceId = null
                    refreshDetailPayloadAfterWrite(clearSelection = true, context = context)
                }
                refreshQueueAndSummaryAfterWrite(null)
            }
            is DarkReconciliationConfirmResult.Rejected,
            is DarkReconciliationConfirmResult.Refused,
            -> clearFrozenConfirmIdentity(key)
            is DarkReconciliationConfirmResult.Unavailable -> Unit
        }
    }

    private suspend fun refreshDetailPayloadAfterWrite(
        clearSelection: Boolean,
        context: ReconciliationWriteContext? = null,
    ) {
        if (context != null && !contextStillActive(context)) return
        val leg = selectedLeg ?: return
        val active = gateway
        if (active == null || !active.available) {
            if (clearSelection) {
                selectedProposalIndex = null
                selectedCandidateIndex = null
                selectedBindEvidenceId = null
            }
            return
        }
        val requestId = ++detailRequestId
        val payload =
            try {
                fetchDetailPayload(active, leg)
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        if (requestId != detailRequestId) return
        applyDetailPayload(payload)
        if (clearSelection) {
            selectedProposalIndex = null
            selectedCandidateIndex = null
            selectedBindEvidenceId = null
        }
    }

    /**
     * Refreshes the queue first page and summary under the monotonic [queueRequestId] generation
     * so a stale response can never overwrite a newer refresh or a previously loaded page.
     */
    private suspend fun refreshQueueAndSummaryAfterWrite(preferredAccountId: AccountId?) {
        val account = currentAccountId ?: preferredAccountId ?: selectedLeg?.accountId ?: return
        if (currentAccountId == null) currentAccountId = account
        loadQueue(account)
    }

    private fun clearFrozenConfirmIdentity(key: ConfirmKey) {
        frozenConfirmIdentities.remove(key)
        if (activeConfirmKey == key) {
            pendingConfirmIdentity = null
        }
    }

    private fun syncActiveConfirmIdentity() {
        pendingConfirmIdentity = activeConfirmKey?.let { frozenConfirmIdentities[it] }
    }
}
