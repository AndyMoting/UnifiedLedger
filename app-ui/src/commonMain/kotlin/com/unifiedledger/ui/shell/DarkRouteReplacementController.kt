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
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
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
internal const val DARK_ROUTE_REPLACEMENT_LEDGER_UNAVAILABLE_MESSAGE = "账本尚未就绪，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_CONFIRM_FAILED_MESSAGE = "暂时无法提交入账方式修改，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_RECHECKING_MESSAGE = "正在核对状态…"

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

    private var previewEpoch = 0L
    private var lastBusyNotified = false
    private var lastNotifiedReceiptRequestId: ImportRequestId? = null

    val previewData: DarkRouteReplacementPreviewResult.Available?
        get() = previewOutcome as? DarkRouteReplacementPreviewResult.Available

    val preview: ImportRouteReplacementPreview?
        get() = previewData?.preview

    val entryVisible: Boolean
        get() = preview != null

    val isBusy: Boolean
        get() = loading || refundCandidates.loading || submitting || rechecking

    val retainedRequest: ImportRouteReplacementRequest?
        get() = frozenRequest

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
        notice = null
        checkOutcome = RouteReplacementCheckOutcome.NONE
        receipt = null
        frozenRequest = null
        commitMessage = null
        stale = false
        refreshBusy()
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
            previewOutcome = outcome
            if (outcome is DarkRouteReplacementPreviewResult.Available) {
                targetOptions =
                    when (outcome.preview.offer) {
                        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
                            if (outcome.transferAccountsUnavailable) {
                                RouteReplacementTargetOptions.Unavailable
                            } else {
                                RouteReplacementTargetOptions.Loaded(outcome.transferAccounts)
                            }

                        is ImportRouteReplacementPreviewOffer.LinkedRefund -> RouteReplacementTargetOptions.NotLoaded
                    }
            }
        } finally {
            if (epoch == previewEpoch && this.transactionId == transactionId) {
                loading = false
                refreshBusy()
            }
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
            when (result) {
                is DarkRouteReplacementRefundCandidatesResult.Loaded -> {
                    val merged = (refundCandidates.rows + result.candidates).distinctBy { it.transactionId }
                    refundCandidates =
                        refundCandidates.copy(
                            rows = merged,
                            pageOffset = routeReplacementNextPageOffset(offset),
                            hasMore = result.hasMore,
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
        frozenRequest = request
        submitting = true
        submitUnknown = false
        targetError = null
        commitMessage = null
        notice = null
        stale = false
        checkOutcome = RouteReplacementCheckOutcome.NONE
        refreshBusy()
        try {
            val outcome =
                try {
                    active.executeRouteReplacement(request)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkRouteReplacementExecutionResult.UnknownCommit(request, DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE)
                }
            handleExecutionOutcome(outcome, request)
        } catch (cancelled: CancellationException) {
            if (submitting && !submitUnknown) {
                submitting = false
                frozenRequest = null
            }
            throw cancelled
        } finally {
            if (submitting) submitting = false
            refreshBusy()
        }
    }

    private fun handleExecutionOutcome(
        outcome: DarkRouteReplacementExecutionResult,
        request: ImportRouteReplacementRequest,
    ) {
        when (outcome) {
            is DarkRouteReplacementExecutionResult.Completed -> {
                submitting = false
                applyReplacementResult(outcome.result, request)
            }

            is DarkRouteReplacementExecutionResult.UnknownCommit -> {
                submitting = false
                submitUnknown = true
                frozenRequest = request
                checkOutcome = RouteReplacementCheckOutcome.NONE
                commitMessage = outcome.message.ifBlank { DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE }
            }

            is DarkRouteReplacementExecutionResult.NotSent -> {
                submitting = false
                submitUnknown = false
                frozenRequest = null
                notice = RouteReplacementNotice.NotSent
                checkOutcome = RouteReplacementCheckOutcome.NONE
                commitMessage = outcome.message.ifBlank { DARK_ROUTE_REPLACEMENT_CONFIRM_FAILED_MESSAGE }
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
        stale = false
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
        checkOutcome = RouteReplacementCheckOutcome.NONE
        refreshBusy()
        try {
            val resolution =
                try {
                    active.recheckRouteReplacement(retained)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ImportRouteReplacementCommitResolution.Unavailable
                }
            if (frozenRequest != retained || !submitUnknown) return
            when (resolution) {
                is ImportRouteReplacementCommitResolution.MatchingReceipt -> {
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
                    refreshBusy()
                }

                ImportRouteReplacementCommitResolution.Absent -> {
                    checkOutcome = RouteReplacementCheckOutcome.ABSENT
                    commitMessage = null
                    refreshBusy()
                }

                ImportRouteReplacementCommitResolution.Unavailable -> {
                    checkOutcome = RouteReplacementCheckOutcome.UNAVAILABLE
                    commitMessage = null
                    refreshBusy()
                }
            }
        } catch (cancelled: CancellationException) {
            submitUnknown = true
            frozenRequest = retained
            throw cancelled
        } finally {
            rechecking = false
            refreshBusy()
        }
    }
}
