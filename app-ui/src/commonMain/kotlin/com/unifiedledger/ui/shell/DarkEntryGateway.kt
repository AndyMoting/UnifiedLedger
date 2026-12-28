package com.unifiedledger.ui.shell

import com.unifiedledger.application.ManualCollectSaveInput
import com.unifiedledger.application.ManualLendSaveInput
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualRefundReceiptRequest
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.LedgerId

/** Dispatch phase of one prepared refund/lending write. */
enum class DarkEntryDispatchPhase {
    PREPARED,
    WAITING_FOR_LEASE,
    VALIDATED,
    DISPATCHED,
}

/**
 * Explicit dispatch boundary shared by the controller and the gateway for one prepared write.
 * Only [DarkEntryDispatchPhase.DISPATCHED] commits the frozen identity: cancellation or a failure
 * before it releases the temporary freeze; from that point on the frozen request id is retained.
 */
class DarkEntryDispatchTracker {
    var phase: DarkEntryDispatchPhase = DarkEntryDispatchPhase.PREPARED
        private set

    val dispatched: Boolean
        get() = phase == DarkEntryDispatchPhase.DISPATCHED

    fun markWaitingForLease() {
        advanceTo(DarkEntryDispatchPhase.WAITING_FOR_LEASE)
    }

    fun markValidated() {
        advanceTo(DarkEntryDispatchPhase.VALIDATED)
    }

    fun markDispatched() {
        advanceTo(DarkEntryDispatchPhase.DISPATCHED)
    }

    private fun advanceTo(next: DarkEntryDispatchPhase) {
        if (phase == DarkEntryDispatchPhase.DISPATCHED) return
        if (next.ordinal > phase.ordinal) phase = next
    }
}

/** Gateway-private write payload built and frozen during the prepare step. */
sealed interface DarkEntryPreparedWrite {
    data class Refund(
        val refundRequest: ManualRefundReceiptRequest,
        val fingerprint: String,
    ) : DarkEntryPreparedWrite

    data class Lend(
        val input: ManualLendSaveInput,
        val snapshot: ManualLendingRequestSnapshot,
    ) : DarkEntryPreparedWrite

    data class Collect(
        val input: ManualCollectSaveInput,
        val snapshot: ManualLendingRequestSnapshot,
    ) : DarkEntryPreparedWrite
}

/**
 * Exact request identity minted and frozen before any write is dispatched. The controller writes
 * [frozen] to its snapshot store before calling `executePreparedSubmission`, so a cancellation or
 * unknown failure on the far side of the dispatch boundary can never lose the request id.
 */
data class DarkEntryPreparedSubmission(
    val request: DarkEntrySubmitRequest,
    val frozen: DarkEntryFrozenUnknown,
    val ledgerId: LedgerId,
    val generation: Int? = null,
    val write: DarkEntryPreparedWrite? = null,
)

sealed interface DarkEntryPrepareOutcome {
    /** Gateway has no prepare/execute seam for this request; the controller uses plain submit. */
    data object Fallback : DarkEntryPrepareOutcome

    data class Prepared(
        val submission: DarkEntryPreparedSubmission,
    ) : DarkEntryPrepareOutcome

    data class Rejected(
        val message: String,
    ) : DarkEntryPrepareOutcome
}

/** Platform-independent quick-entry write seam consumed by [DarkQuickEntrySheet]. */
interface DarkEntryGateway {
    /** True when the manual refund-receipt entry is fully wired (read + submit + recovery). */
    val refundEntryAvailable: Boolean
        get() = false

    /** Current ledger id when the gateway can expose it without a read; fakes default to null. */
    val currentLedgerId: LedgerId?
        get() = null

    /** Synchronously returns warm-cached options for the current ledger, or null when cold. */
    fun peekCachedOptions(): DarkEntryOptions? = null

    /** Asynchronously prewarms the options cache in the background. */
    suspend fun prewarmOptions() {}

    /** Invalidates any cached options (e.g. after a write, catalog change, or restore). */
    fun invalidateOptionsCache() {}

    suspend fun loadOptions(): DarkEntryOptionsResult

    suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult

    /**
     * Optional prepare phase for request kinds that must freeze their identity before dispatch.
     * The default returns [DarkEntryPrepareOutcome.Fallback] so existing gateways stay compatible.
     */
    suspend fun prepareSubmission(request: DarkEntrySubmitRequest): DarkEntryPrepareOutcome = DarkEntryPrepareOutcome.Fallback

    /**
     * Executes a submission returned by [prepareSubmission], updating [tracker] as it moves from
     * waiting for a lease through validation to actual write dispatch. Legacy implementations may
     * inherit the default which marks the boundary immediately before delegating to [submit].
     */
    suspend fun executePreparedSubmission(
        prepared: DarkEntryPreparedSubmission,
        tracker: DarkEntryDispatchTracker,
    ): DarkEntrySubmitResult {
        tracker.markValidated()
        tracker.markDispatched()
        return submit(prepared.request)
    }

    suspend fun loadRefundCandidates(
        pageSize: Int = 20,
        pageOffset: Int = 0,
    ): ManualRefundCandidatesResult = ManualRefundCandidatesResult.Unavailable

    suspend fun recheckRefund(
        requestId: RequestId,
        attemptedFingerprint: String,
    ): DarkEntryRecheckResult = DarkEntryRecheckResult.Unavailable

    suspend fun recheckLending(
        requestId: RequestId,
        snapshot: ManualLendingRequestSnapshot,
    ): DarkEntryRecheckResult = DarkEntryRecheckResult.Unavailable

    suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult = DarkCounterpartyCreateResult.Failed("当前暂不支持新建往来对象")

    /** True when the durable template store is wired (prefill management + one-tap journal). */
    val quickEntryTemplatesAvailable: Boolean
        get() = false

    suspend fun loadQuickEntryTemplates(): DarkQuickEntryTemplatesResult = DarkQuickEntryTemplatesResult.Unavailable("当前暂不支持模板记账")

    suspend fun saveQuickEntryTemplate(
        draft: QuickEntryTemplateDraft,
        templateId: String? = null,
        expectedRevision: Long? = null,
    ): DarkQuickEntryTemplateSaveOutcome = DarkQuickEntryTemplateSaveOutcome.Unavailable("当前暂不支持模板记账")

    suspend fun deleteQuickEntryTemplate(templateId: String): DarkQuickEntryTemplateMutationOutcome = DarkQuickEntryTemplateMutationOutcome.Unavailable("当前暂不支持模板记账")

    suspend fun loadUnresolvedQuickEntryOneTapIntents(): DarkQuickEntryOneTapIntentsResult = DarkQuickEntryOneTapIntentsResult.Unavailable("当前暂不支持模板记账")

    suspend fun executeQuickEntryOneTap(
        templateId: String,
        expectedTemplateRevision: Long,
    ): DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")

    suspend fun recheckQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapRecheckOutcome = DarkQuickEntryOneTapRecheckOutcome.NotSupported

    suspend fun recoverPendingQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")

    /** Explicit user reconfirmation of a frozen pending/unknown intent with its original request id. */
    suspend fun reconfirmQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")

    /** Explicit user abandonment of a pending/unknown intent so the template becomes unblocked. */
    suspend fun abandonQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
}
