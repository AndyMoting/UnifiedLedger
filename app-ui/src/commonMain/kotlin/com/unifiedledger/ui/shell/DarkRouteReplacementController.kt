package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.ROUTE_REPLACEMENT_IDENTITY_CONFLICT_CODE
import com.unifiedledger.ui.ROUTE_REPLACEMENT_STALE_SEVERITY
import com.unifiedledger.ui.RouteReplacementCheckOutcome
import com.unifiedledger.ui.RouteReplacementNotice
import com.unifiedledger.ui.RouteReplacementRefundCandidatePage
import com.unifiedledger.ui.RouteReplacementTargetDraft
import com.unifiedledger.ui.RouteReplacementTargetOptions
import com.unifiedledger.ui.RouteReplacementTransferChoices
import com.unifiedledger.ui.clearedForNewChoice
import com.unifiedledger.ui.importRouteReplacementRequest
import com.unifiedledger.ui.routeReplacementCheckText
import com.unifiedledger.ui.routeReplacementEligibleOriginalIds
import com.unifiedledger.ui.routeReplacementEligibleTransferAccountIds
import com.unifiedledger.ui.routeReplacementNextPageOffset
import com.unifiedledger.ui.routeReplacementNoticeText
import com.unifiedledger.ui.routeReplacementTransferChoices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE = "转出与转入账户不能相同"
internal const val DARK_ROUTE_REPLACEMENT_INVALID_ACCOUNT_MESSAGE = "所选账户不可用，请重新选择"
internal const val DARK_ROUTE_REPLACEMENT_INVALID_TARGET_MESSAGE = "请选择有效的替换目标"
internal const val DARK_ROUTE_REPLACEMENT_INVALID_REFUND_MESSAGE = "所选原支出不可用，请重新选择"
internal const val DARK_ROUTE_REPLACEMENT_INVALID_DESTINATION_MESSAGE = "到账账户无效，无法关联退款"
internal const val DARK_ROUTE_REPLACEMENT_REQUEST_ID_UNAVAILABLE_MESSAGE = "暂时无法生成请求编号，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_TIME_UNAVAILABLE_MESSAGE = "暂时无法获取当前时间，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_LEDGER_UNAVAILABLE_MESSAGE = "账本还没准备好，稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_CONFIRM_FAILED_MESSAGE = "暂时无法提交入账方式修改，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_RECHECKING_MESSAGE = "正在核对状态…"

/**
 * Serializable/saveable snapshot of one frozen route-replacement operation. Written BEFORE the
 * backend dispatch begins so recreation/disposal restores the unresolved state with the exact
 * frozen request/snapshot/generation and never mints a fresh request id.
 */
internal data class DarkRouteReplacementFrozenOperationSnapshot(
    val request: ImportRouteReplacementRequest,
    val transactionId: TransactionId? = null,
    val preview: ImportRouteReplacementPreview? = null,
    val transferAccounts: List<PaymentAccountOption> = emptyList(),
    val transferAccountsUnavailable: Boolean = false,
    val previewGeneration: Generation? = null,
    val message: String? = null,
    val diagnostic: String? = null,
)

/**
 * Observable holder for the route replacement controller's frozen operation. It mirrors state to
 * the process-scoped [DarkPendingOperationsHost] (when supplied) so multi-Activity handoff keeps
 * the exact request and optional in-memory preview while saved state only carries a bounded handle.
 */
internal class DarkRouteReplacementFrozenOperationStore(
    initialSnapshot: DarkRouteReplacementFrozenOperationSnapshot? = null,
    private val host: DarkPendingOperationsHost? = null,
    private val ledgerIdProvider: (() -> LedgerId?)? = null,
) {
    private var storedSnapshot by mutableStateOf(initialSnapshot)

    internal var restoreFailure by mutableStateOf<DarkPendingRestoreFailure?>(null)
        private set

    internal fun markRestoreFailure(failure: DarkPendingRestoreFailure) {
        restoreFailure = failure
    }

    internal fun restoreDecoded(snapshot: DarkRouteReplacementFrozenOperationSnapshot?) {
        if (snapshot == null) {
            restoreFailure = DarkPendingRestoreFailure.Corrupted("入账方式冻结操作", "decode failed")
            return
        }
        storedSnapshot = snapshot
        restoreFailure = null
        host?.writeRouteOperation(snapshot.request.identity.ledgerId, snapshot)
    }

    var snapshot: DarkRouteReplacementFrozenOperationSnapshot?
        get() {
            if (restoreFailure != null) return null
            val requestedLedger = ledgerIdProvider?.invoke()
            val hostSnapshot =
                host?.let { active ->
                    if (requestedLedger != null) active.routeOperation(requestedLedger) else active.pendingRouteOperation()
                }
            if (hostSnapshot != null) {
                if (requestedLedger == null || hostSnapshot.request.identity.ledgerId == requestedLedger) {
                    return hostSnapshot
                }
            }
            val local = storedSnapshot ?: return null
            if (requestedLedger != null && local.request.identity.ledgerId != requestedLedger) return null
            return local
        }
        set(value) {
            val previous = storedSnapshot
            storedSnapshot = value
            restoreFailure = null
            val activeHost = host ?: return
            if (value == null) {
                val ledger = previous?.request?.identity?.ledgerId ?: ledgerIdProvider?.invoke()
                activeHost.writeRouteOperation(ledger, null)
            } else {
                if (previous != null && previous.request.identity.ledgerId != value.request.identity.ledgerId) {
                    activeHost.writeRouteOperation(previous.request.identity.ledgerId, null)
                }
                activeHost.writeRouteOperation(value.request.identity.ledgerId, value)
            }
        }
}

/**
 * Feature #6B controller: isolated preview state, target selection for the two allowed one-way
 * shapes, and the explicit-confirm commit round with the UnknownCommit invariant.
 *
 * Preview isolation: `NotOffered` and `InvalidRead` both leave [entryVisible] false without
 * surfacing an error on the surrounding transaction detail screen.
 *
 * UnknownCommit invariant: a thrown/uncertain commit freezes the exact
 * [ImportRouteReplacementRequest] (request id, content hash, route sequence, current version,
 * creation time and target) in [frozenRequest]. The only recovery is the read-only manual
 * 「核对状态」 action ([recheckReplacement]); the request id is never swapped and nothing is retried
 * automatically. `Absent`/`Unavailable` keep the pending marker; a matching receipt lands the
 * original success once; a snapshot conflict is terminal.
 */
internal class DarkRouteReplacementController(
    private val gateway: DarkImportGateway?,
    private val onBusyChange: (Boolean) -> Unit = {},
    private val onReplaced: () -> Unit = {},
    private val operationStore: DarkRouteReplacementFrozenOperationStore? = null,
) {
    var transactionId by mutableStateOf<TransactionId?>(null)
        private set
    var previewOutcome by mutableStateOf<DarkRouteReplacementPreviewResult?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var targetOptions by mutableStateOf<RouteReplacementTargetOptions>(RouteReplacementTargetOptions.NotLoaded)
        private set
    var targetDraft by mutableStateOf<RouteReplacementTargetDraft>(RouteReplacementTargetDraft.None)
        private set
    var targetError by mutableStateOf<String?>(null)
        private set
    var refundCandidates by mutableStateOf(RouteReplacementRefundCandidatePage())
        private set
    var submitting by mutableStateOf(false)
        private set
    var submitUnknown by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var stale by mutableStateOf(false)
        private set
    var notice by mutableStateOf<RouteReplacementNotice?>(null)
        private set
    var checkOutcome by mutableStateOf(RouteReplacementCheckOutcome.NONE)
        private set
    var receipt by mutableStateOf<ImportRouteReplacementReceipt?>(null)
        private set
    var frozenRequest by mutableStateOf<ImportRouteReplacementRequest?>(null)
        private set
    var commitMessage by mutableStateOf<String?>(null)
        private set
    var commitDiagnostic by mutableStateOf<String?>(null)
        private set
    var previewGeneration by mutableStateOf<Generation?>(null)
        private set
    var refundCandidatesLoaded by mutableStateOf(false)
        private set

    private var previewEpoch = 0L
    private var lastBusyNotified = false
    private var lastNotifiedReceiptRequestId: ImportRequestId? = null

    init {
        operationStore?.snapshot?.let { restoreFrozenOperation(it) }
    }

    val previewData: DarkRouteReplacementPreviewResult.Available?
        get() = previewOutcome as? DarkRouteReplacementPreviewResult.Available

    val preview: ImportRouteReplacementPreview?
        get() = previewData?.preview

    /**
     * An unresolved frozen request always renders recovery directly from the frozen request even
     * when the preview is absent (or only the frozen request carries the target).
     */
    val entryVisible: Boolean
        get() = preview != null || submitUnknown || frozenRequest != null

    val frozenRecoveryVisible: Boolean
        get() = frozenRequest != null && (submitUnknown || !canDismiss)

    /** Display-only facts of the frozen target for the recovery UI (never used as authority). */
    val frozenTargetLines: List<String>
        get() =
            when (val target = frozenRequest?.target) {
                is ImportRouteReplacementTarget.CompleteOwnTransfer ->
                    listOf(
                        "固定转出账户：${target.fromAccountId.value}",
                        "固定转入账户：${target.toAccountId.value}",
                    )

                is ImportRouteReplacementTarget.LinkedRefund ->
                    listOf(
                        "冻结的原支出：${target.originalTransactionId.value}",
                        "冻结的到账账户：${target.destinationAccountId.value}",
                    )

                null -> emptyList()
            }

    val frozenRequestIdText: String?
        get() = frozenRequest?.identity?.requestId?.value

    val isBusy: Boolean
        get() = loading || refundCandidates.loading || submitting || rechecking

    val hasUnresolvedOperation: Boolean
        get() = submitUnknown

    /** The one close predicate shared by the sheet and the shell's Android Back priority. */
    val canDismiss: Boolean
        get() = !submitting && !rechecking && !submitUnknown

    val retainedRequest: ImportRouteReplacementRequest?
        get() = frozenRequest

    fun frozenOperationSnapshot(): DarkRouteReplacementFrozenOperationSnapshot? {
        val request = frozenRequest ?: return null
        val data = previewData
        return DarkRouteReplacementFrozenOperationSnapshot(
            request = request,
            transactionId = transactionId,
            preview = data?.preview,
            transferAccounts = data?.transferAccounts.orEmpty(),
            transferAccountsUnavailable = data?.transferAccountsUnavailable == true,
            previewGeneration = previewGeneration,
            message = commitMessage,
            diagnostic = commitDiagnostic,
        )
    }

    /** Restore hook for an unresolved frozen operation from Activity/Compose recreation. */
    fun restoreFrozenOperation(snapshot: DarkRouteReplacementFrozenOperationSnapshot?) {
        if (snapshot == null) return
        transactionId = snapshot.transactionId ?: snapshot.preview?.transactionId
        previewGeneration = snapshot.previewGeneration
        if (snapshot.preview != null) {
            previewOutcome =
                DarkRouteReplacementPreviewResult.Available(
                    preview = snapshot.preview,
                    transferAccounts = snapshot.transferAccounts,
                    transferAccountsUnavailable = snapshot.transferAccountsUnavailable,
                    previewGeneration = snapshot.previewGeneration,
                )
            targetOptions =
                when (snapshot.preview.offer) {
                    is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
                        if (snapshot.transferAccountsUnavailable) {
                            RouteReplacementTargetOptions.Unavailable
                        } else {
                            RouteReplacementTargetOptions.Loaded(snapshot.transferAccounts)
                        }

                    is ImportRouteReplacementPreviewOffer.LinkedRefund -> RouteReplacementTargetOptions.Loaded(emptyList())
                }
        } else {
            previewOutcome = null
            targetOptions = RouteReplacementTargetOptions.NotLoaded
        }
        // Populate the display target/candidate state directly from the frozen request so the
        // LinkedRefund recovery UI shows the frozen original expense instead of staying in loading.
        targetDraft =
            when (val target = snapshot.request.target) {
                is ImportRouteReplacementTarget.CompleteOwnTransfer ->
                    RouteReplacementTargetDraft.Transfer(target.toAccountId)

                is ImportRouteReplacementTarget.LinkedRefund ->
                    RouteReplacementTargetDraft.LinkedRefund(target.originalTransactionId)
            }
        refundCandidatesLoaded = snapshot.preview?.offer is ImportRouteReplacementPreviewOffer.LinkedRefund
        frozenRequest = snapshot.request
        submitUnknown = true
        submitting = false
        rechecking = false
        stale = false
        notice = null
        checkOutcome = RouteReplacementCheckOutcome.NONE
        commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
        commitDiagnostic =
            snapshot.diagnostic?.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
                ?: snapshot.message?.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
        operationStore?.snapshot = snapshot.copy(message = commitMessage, diagnostic = commitDiagnostic)
        refreshBusy()
    }

    private fun persistFrozenOperation(
        message: String?,
        diagnostic: String? = commitDiagnostic,
    ) {
        val snapshot = frozenOperationSnapshot() ?: return
        operationStore?.snapshot = snapshot.copy(message = message, diagnostic = diagnostic)
    }

    private fun clearFrozenOperation() {
        operationStore?.snapshot = null
    }

    val recheckMessage: String?
        get() = routeReplacementCheckText(checkOutcome)

    val noticeText: String?
        get() = routeReplacementNoticeText(notice) ?: commitMessage

    val canRecheck: Boolean
        get() = gateway != null && submitUnknown && frozenRequest != null && !submitting && !rechecking

    val canConfirm: Boolean
        get() {
            if (gateway == null || loading || submitting || submitUnknown || rechecking || stale) return false
            if (receipt != null) return false
            val current = preview ?: return false
            val currentNotice = notice
            if (currentNotice is RouteReplacementNotice.Stale || currentNotice is RouteReplacementNotice.RequestIdentityConflict) {
                return false
            }
            return when (val offer = current.offer) {
                is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
                    if (targetOptions !is RouteReplacementTargetOptions.Loaded) return false
                    val draft = targetDraft as? RouteReplacementTargetDraft.Transfer ?: return false
                    val fixedFrom = offer.fixedFromAccountId
                    val fixedTo = offer.fixedToAccountId
                    if ((fixedFrom == null) == (fixedTo == null)) return false
                    val observed = fixedFrom ?: fixedTo
                    if (draft.destinationAccountId == observed) return false
                    draft.destinationAccountId in routeReplacementEligibleTransferAccountIds(current, targetOptions)
                }

                is ImportRouteReplacementPreviewOffer.LinkedRefund -> {
                    if (offer.destinationAccountId.value.isBlank()) return false
                    val draft = targetDraft as? RouteReplacementTargetDraft.LinkedRefund ?: return false
                    if (draft.originalTransactionId.value.isBlank()) return false
                    draft.originalTransactionId in routeReplacementEligibleOriginalIds(current, refundCandidates.rows)
                }
            }
        }

    private fun refreshBusy() {
        val busy = isBusy
        if (busy != lastBusyNotified) {
            lastBusyNotified = busy
            onBusyChange(busy)
        }
    }

    private fun canReloadPreview(): Boolean = !loading && !submitting && !submitUnknown && !rechecking

    fun loadPreview(
        transactionId: TransactionId,
        scope: CoroutineScope,
    ): Boolean {
        if (!canReloadPreview()) return false
        scope.launch { loadPreview(transactionId) }
        return true
    }

    suspend fun loadPreview(transactionId: TransactionId) {
        if (loading || submitting || submitUnknown || rechecking) return
        val epoch = ++previewEpoch
        this.transactionId = transactionId
        loading = true
        previewOutcome = null
        targetOptions = RouteReplacementTargetOptions.NotLoaded
        targetDraft = RouteReplacementTargetDraft.None
        targetError = null
        refundCandidates = RouteReplacementRefundCandidatePage()
        refundCandidatesLoaded = false
        previewGeneration = null
        notice = null
        checkOutcome = RouteReplacementCheckOutcome.NONE
        receipt = null
        frozenRequest = null
        commitMessage = null
        commitDiagnostic = null
        stale = false
        clearFrozenOperation()
        refreshBusy()
        var autoLoadLinkedRefund = false
        try {
            val outcome =
                if (gateway == null) {
                    DarkRouteReplacementPreviewResult.InvalidRead(
                        reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                        message = DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE,
                    )
                } else {
                    try {
                        gateway.previewRouteReplacement(transactionId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        DarkRouteReplacementPreviewResult.InvalidRead(
                            reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                            message = DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE,
                        )
                    }
                }
            if (epoch != previewEpoch || this.transactionId != transactionId) return
            val landedOutcome =
                if (
                    outcome is DarkRouteReplacementPreviewResult.Available &&
                    gateway != null &&
                    !gateway.isCurrentGeneration(outcome.previewGeneration)
                ) {
                    DarkRouteReplacementPreviewResult.InvalidRead(
                        reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                        message = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                    )
                } else {
                    outcome
                }
            previewOutcome = landedOutcome
            if (landedOutcome is DarkRouteReplacementPreviewResult.Available) {
                previewGeneration = landedOutcome.previewGeneration
                targetOptions =
                    when (landedOutcome.preview.offer) {
                        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
                            if (landedOutcome.transferAccountsUnavailable) {
                                RouteReplacementTargetOptions.Unavailable
                            } else {
                                RouteReplacementTargetOptions.Loaded(landedOutcome.transferAccounts)
                            }

                        is ImportRouteReplacementPreviewOffer.LinkedRefund -> RouteReplacementTargetOptions.NotLoaded
                    }
                autoLoadLinkedRefund = landedOutcome.preview.offer is ImportRouteReplacementPreviewOffer.LinkedRefund
            }
        } finally {
            if (epoch == previewEpoch && this.transactionId == transactionId) {
                loading = false
                refreshBusy()
            }
        }
        if (autoLoadLinkedRefund && epoch == previewEpoch && this.transactionId == transactionId) {
            loadRefundCandidates()
        }
    }

    fun reloadPreview(scope: CoroutineScope): Boolean {
        val current = transactionId ?: return false
        return loadPreview(current, scope)
    }

    fun selectTransferAccount(accountId: AccountId) {
        if (submitting || submitUnknown || rechecking) return
        val current = preview ?: return
        val offer = current.offer as? ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ?: return
        targetError = null
        val fixedFrom = offer.fixedFromAccountId
        val fixedTo = offer.fixedToAccountId
        if ((fixedFrom == null) == (fixedTo == null)) {
            targetError = DARK_ROUTE_REPLACEMENT_INVALID_TARGET_MESSAGE
            return
        }
        val observed = fixedFrom ?: fixedTo
        if (accountId == observed) {
            targetError = DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE
            return
        }
        val choices = routeReplacementTransferChoices(current, targetOptions, observed)
        if (choices !is RouteReplacementTransferChoices.Available) {
            targetError = com.unifiedledger.ui.ROUTE_REPLACEMENT_TRANSFER_OPTIONS_UNAVAILABLE_TEXT
            return
        }
        if (choices.accounts.none { it.accountId == accountId }) {
            targetError = DARK_ROUTE_REPLACEMENT_INVALID_ACCOUNT_MESSAGE
            return
        }
        targetDraft = RouteReplacementTargetDraft.Transfer(accountId)
        notice = notice?.clearedForNewChoice()
    }

    fun selectRefundOriginal(transactionId: TransactionId) {
        if (submitting || submitUnknown || rechecking) return
        val current = preview ?: return
        val offer = current.offer as? ImportRouteReplacementPreviewOffer.LinkedRefund ?: return
        targetError = null
        if (transactionId.value.isBlank()) {
            targetError = DARK_ROUTE_REPLACEMENT_INVALID_REFUND_MESSAGE
            return
        }
        if (offer.destinationAccountId.value.isBlank()) {
            targetError = DARK_ROUTE_REPLACEMENT_INVALID_DESTINATION_MESSAGE
            return
        }
        val eligible = routeReplacementEligibleOriginalIds(current, refundCandidates.rows)
        if (transactionId !in eligible) {
            targetError = DARK_ROUTE_REPLACEMENT_INVALID_REFUND_MESSAGE
            return
        }
        targetDraft = RouteReplacementTargetDraft.LinkedRefund(transactionId)
        notice = notice?.clearedForNewChoice()
    }

    private fun canLoadRefundCandidates(): Boolean {
        if (gateway == null || loading || submitting || rechecking) return false
        val current = preview ?: return false
        if (current.offer !is ImportRouteReplacementPreviewOffer.LinkedRefund) return false
        if (refundCandidates.loading) return false
        return refundCandidates.pageOffset == 0 || refundCandidates.hasMore
    }

    fun loadRefundCandidates(scope: CoroutineScope): Boolean {
        if (!canLoadRefundCandidates()) return false
        scope.launch { loadRefundCandidates() }
        return true
    }

    suspend fun loadRefundCandidates() {
        if (!canLoadRefundCandidates()) return
        val active = gateway ?: return
        val epoch = previewEpoch
        val offset = refundCandidates.pageOffset
        refundCandidates = refundCandidates.copy(loading = true, unavailable = false)
        refreshBusy()
        try {
            val result =
                try {
                    active.loadRouteReplacementRefundCandidates(DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE, offset)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE)
                }
            if (epoch != previewEpoch || preview?.offer !is ImportRouteReplacementPreviewOffer.LinkedRefund) return
            val landed =
                if (!active.isCurrentGeneration(previewGeneration)) {
                    DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                } else {
                    result
                }
            refundCandidatesLoaded = true
            when (landed) {
                is DarkRouteReplacementRefundCandidatesResult.Loaded -> {
                    val merged = (refundCandidates.rows + landed.candidates).distinctBy { it.transactionId }
                    refundCandidates =
                        refundCandidates.copy(
                            rows = merged,
                            pageOffset = routeReplacementNextPageOffset(offset),
                            hasMore = landed.hasMore,
                            loading = false,
                            unavailable = false,
                        )
                }

                is DarkRouteReplacementRefundCandidatesResult.Unavailable -> {
                    refundCandidates = refundCandidates.copy(loading = false, unavailable = true)
                }
            }
        } finally {
            if (epoch == previewEpoch) {
                if (refundCandidates.loading) {
                    refundCandidates = refundCandidates.copy(loading = false)
                }
                refreshBusy()
            }
        }
    }

    private fun validateTarget(
        current: ImportRouteReplacementPreview,
        target: RouteReplacementTargetDraft,
    ): String? =
        when (val offer = current.offer) {
            is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
                val draft = target as? RouteReplacementTargetDraft.Transfer ?: return DARK_ROUTE_REPLACEMENT_INVALID_TARGET_MESSAGE
                val fixedFrom = offer.fixedFromAccountId
                val fixedTo = offer.fixedToAccountId
                if ((fixedFrom == null) == (fixedTo == null)) return DARK_ROUTE_REPLACEMENT_INVALID_TARGET_MESSAGE
                if (draft.destinationAccountId.value.isBlank()) return DARK_ROUTE_REPLACEMENT_INVALID_ACCOUNT_MESSAGE
                val observed = fixedFrom ?: fixedTo
                if (draft.destinationAccountId == observed) return DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE
                val from = fixedFrom ?: draft.destinationAccountId
                val to = fixedTo ?: draft.destinationAccountId
                if (from == to) return DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE
                null
            }

            is ImportRouteReplacementPreviewOffer.LinkedRefund -> {
                val draft = target as? RouteReplacementTargetDraft.LinkedRefund ?: return DARK_ROUTE_REPLACEMENT_INVALID_TARGET_MESSAGE
                if (draft.originalTransactionId.value.isBlank()) return DARK_ROUTE_REPLACEMENT_INVALID_REFUND_MESSAGE
                if (offer.destinationAccountId.value.isBlank()) return DARK_ROUTE_REPLACEMENT_INVALID_DESTINATION_MESSAGE
                val observed =
                    current.legs
                        .firstOrNull { leg -> leg.role == ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET }
                        ?.accountId
                if (observed != null && observed != offer.destinationAccountId) {
                    return DARK_ROUTE_REPLACEMENT_INVALID_DESTINATION_MESSAGE
                }
                null
            }
        }

    fun confirmReplacement(scope: CoroutineScope): Boolean {
        if (!canConfirm) return false
        scope.launch { confirmReplacement() }
        return true
    }

    suspend fun confirmReplacement() {
        val active = gateway ?: return
        if (!canConfirm) return
        val current = preview ?: return
        val target = targetDraft
        val validation = validateTarget(current, target)
        if (validation != null) {
            targetError = validation
            return
        }
        val createdAt = active.currentTimeText()?.takeIf { it.isNotBlank() }
        if (createdAt == null) {
            commitMessage = DARK_ROUTE_REPLACEMENT_TIME_UNAVAILABLE_MESSAGE
            return
        }
        val ledgerId = active.ledgerId
        if (ledgerId == null) {
            commitMessage = DARK_ROUTE_REPLACEMENT_LEDGER_UNAVAILABLE_MESSAGE
            return
        }
        val requestId = active.nextRouteReplacementRequestId()?.takeIf { it.isNotBlank() }
        if (requestId == null) {
            commitMessage = DARK_ROUTE_REPLACEMENT_REQUEST_ID_UNAVAILABLE_MESSAGE
            return
        }
        val request =
            importRouteReplacementRequest(
                ledgerId = ledgerId,
                requestId = ImportRequestId(requestId),
                preview = current,
                target = target,
                createdAt = createdAt,
                eligibleTransferAccountIds = routeReplacementEligibleTransferAccountIds(current, targetOptions),
                eligibleRefundOriginalIds = routeReplacementEligibleOriginalIds(current, refundCandidates.rows),
            )
        if (request == null) {
            targetError = DARK_ROUTE_REPLACEMENT_INVALID_TARGET_MESSAGE
            return
        }
        val dispatch = DarkDispatchTracker()
        frozenRequest = request
        submitting = true
        submitUnknown = false
        targetError = null
        commitMessage = null
        commitDiagnostic = null
        notice = null
        stale = false
        checkOutcome = RouteReplacementCheckOutcome.NONE
        persistFrozenOperation(DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE, diagnostic = null)
        refreshBusy()
        try {
            val outcome =
                try {
                    active.executeRouteReplacementAt(
                        request,
                        previewGeneration,
                        onDispatched = dispatch::markDispatched,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkRouteReplacementExecutionResult.UnknownCommit(request, DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE)
                }
            handleExecutionOutcome(outcome, request, active)
        } catch (cancelled: CancellationException) {
            if (submitting && !submitUnknown) {
                submitting = false
                if (dispatch.dispatched) {
                    // Dispatch already ran: cancellation stays unresolved with the exact frozen request.
                    submitUnknown = true
                    frozenRequest = request
                    checkOutcome = RouteReplacementCheckOutcome.NONE
                    commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
                    commitDiagnostic = null
                    persistFrozenOperation(DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE, diagnostic = null)
                } else {
                    // Proven pre-dispatch: release the temporary freeze so dismiss/retry stay safe.
                    submitUnknown = false
                    frozenRequest = null
                    checkOutcome = RouteReplacementCheckOutcome.NONE
                    commitMessage = DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE
                    commitDiagnostic = null
                    clearFrozenOperation()
                }
            }
            throw cancelled
        } finally {
            if (submitting) submitting = false
            refreshBusy()
        }
    }

    private fun enterRouteUnknown(
        request: ImportRouteReplacementRequest,
        diagnostic: String?,
    ) {
        submitting = false
        submitUnknown = true
        frozenRequest = request
        checkOutcome = RouteReplacementCheckOutcome.NONE
        commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
        commitDiagnostic = diagnostic?.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
        persistFrozenOperation(commitMessage, commitDiagnostic)
    }

    private fun handleExecutionOutcome(
        outcome: DarkRouteReplacementExecutionResult,
        request: ImportRouteReplacementRequest,
        active: DarkImportGateway? = null,
    ) {
        when (outcome) {
            is DarkRouteReplacementExecutionResult.Completed -> {
                val executionGeneration = outcome.executionGeneration
                if (
                    executionGeneration != null &&
                    active != null &&
                    !active.isCurrentGeneration(executionGeneration)
                ) {
                    // Main-thread landing guard: never clear the frozen request or apply stale state
                    // to the new ledger after a post-dispatch generation change.
                    enterRouteUnknown(request, diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                    refreshBusy()
                    return
                }
                submitting = false
                applyReplacementResult(outcome.result, request)
            }

            is DarkRouteReplacementExecutionResult.UnknownCommit -> {
                val diagnostic =
                    outcome.diagnostic
                        ?: outcome.message.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
                enterRouteUnknown(request, diagnostic)
            }

            is DarkRouteReplacementExecutionResult.NotSent -> {
                submitting = false
                submitUnknown = false
                frozenRequest = null
                notice = RouteReplacementNotice.NotSent
                checkOutcome = RouteReplacementCheckOutcome.NONE
                commitMessage = outcome.message.ifBlank { DARK_ROUTE_REPLACEMENT_CONFIRM_FAILED_MESSAGE }
                commitDiagnostic = null
                clearFrozenOperation()
            }

            is DarkRouteReplacementExecutionResult.StalePreview -> {
                submitting = false
                submitUnknown = false
                frozenRequest = null
                stale = true
                notice = RouteReplacementNotice.GraphChanged
                checkOutcome = RouteReplacementCheckOutcome.NONE
                commitMessage = null
                commitDiagnostic = null
                clearFrozenOperation()
            }
        }
        refreshBusy()
    }

    private fun applyReplacementResult(
        result: ImportRouteReplacementResult,
        request: ImportRouteReplacementRequest,
    ) {
        when (result) {
            is ImportRouteReplacementResult.Replaced -> landReplacementReceipt(result.receipt, request)

            is ImportRouteReplacementResult.NoChange -> landReplacementReceipt(result.receipt, request)

            is ImportRouteReplacementResult.Rejected -> {
                submitting = false
                submitUnknown = false
                frozenRequest = null
                checkOutcome = RouteReplacementCheckOutcome.NONE
                commitMessage = null
                commitDiagnostic = null
                clearFrozenOperation()
                val code = result.diagnostic.code
                when {
                    result.diagnostic.severity == ROUTE_REPLACEMENT_STALE_SEVERITY -> {
                        stale = true
                        notice = RouteReplacementNotice.Stale(code)
                    }

                    code == ROUTE_REPLACEMENT_IDENTITY_CONFLICT_CODE -> {
                        stale = true
                        notice =
                            RouteReplacementNotice.RequestIdentityConflict(
                                result.diagnostic.location.requestId ?: request.identity.requestId,
                            )
                    }

                    else -> {
                        notice = RouteReplacementNotice.Rejected(code, result.detailCode)
                    }
                }
            }
        }
        refreshBusy()
    }

    private fun landReplacementReceipt(
        receipt: ImportRouteReplacementReceipt,
        request: ImportRouteReplacementRequest,
    ) {
        submitting = false
        submitUnknown = false
        this.receipt = receipt
        frozenRequest = request
        notice = null
        checkOutcome = RouteReplacementCheckOutcome.NONE
        commitMessage = null
        commitDiagnostic = null
        stale = false
        clearFrozenOperation()
        if (lastNotifiedReceiptRequestId != receipt.requestId) {
            lastNotifiedReceiptRequestId = receipt.requestId
            onReplaced()
        }
        refreshBusy()
    }

    fun recheckReplacement(scope: CoroutineScope): Boolean {
        if (!canRecheck) return false
        scope.launch { recheckReplacement() }
        return true
    }

    suspend fun recheckReplacement() {
        val active = gateway ?: return
        val retained = frozenRequest ?: return
        if (!submitUnknown || submitting || rechecking) return
        rechecking = true
        val previousDiagnostic = commitDiagnostic
        commitDiagnostic = null
        checkOutcome = RouteReplacementCheckOutcome.NONE
        refreshBusy()
        try {
            val resolution =
                try {
                    active.recheckRouteReplacementAt(retained, previewGeneration)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ImportRouteReplacementCommitResolution.Unavailable
                }
            if (frozenRequest != retained || !submitUnknown) return
            when (resolution) {
                is ImportRouteReplacementCommitResolution.MatchingReceipt -> {
                    // Recheck landing guard: a different ledger must never receive this receipt.
                    val currentLedger = active.ledgerId
                    if (currentLedger != null && currentLedger != retained.identity.ledgerId) {
                        checkOutcome = RouteReplacementCheckOutcome.UNAVAILABLE
                        commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
                        commitDiagnostic = DARK_IMPORT_LEDGER_CHANGED_MESSAGE
                        refreshBusy()
                        return
                    }
                    landReplacementReceipt(resolution.receipt, retained)
                }

                ImportRouteReplacementCommitResolution.SnapshotConflict -> {
                    submitting = false
                    submitUnknown = false
                    frozenRequest = null
                    stale = true
                    notice = RouteReplacementNotice.RequestIdentityConflict(retained.identity.requestId)
                    checkOutcome = RouteReplacementCheckOutcome.NONE
                    commitMessage = null
                    commitDiagnostic = null
                    clearFrozenOperation()
                    refreshBusy()
                }

                ImportRouteReplacementCommitResolution.Absent -> {
                    checkOutcome = RouteReplacementCheckOutcome.ABSENT
                    commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
                    commitDiagnostic = previousDiagnostic
                    refreshBusy()
                }

                ImportRouteReplacementCommitResolution.Unavailable -> {
                    checkOutcome = RouteReplacementCheckOutcome.UNAVAILABLE
                    commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
                    commitDiagnostic = previousDiagnostic
                    refreshBusy()
                }
            }
        } catch (cancelled: CancellationException) {
            submitUnknown = true
            frozenRequest = retained
            commitMessage = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
            commitDiagnostic = previousDiagnostic
            persistFrozenOperation(commitMessage, commitDiagnostic)
            throw cancelled
        } finally {
            rechecking = false
            refreshBusy()
        }
    }
}
