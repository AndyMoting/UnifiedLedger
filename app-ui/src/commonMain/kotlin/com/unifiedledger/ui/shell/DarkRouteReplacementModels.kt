package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.ui.Generation
import kotlin.concurrent.Volatile

// ---- Feature #6B: confirmed import route-replacement seam ----

public const val DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE: Int = 50

internal const val DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE = "当前版本暂不支持修改入账方式"
internal const val DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE = "入账方式预览读取失败，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE = "可退交易读取失败，请重试"
internal const val DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE = DARK_IMPORT_UNKNOWN_SAFETY_WARNING

sealed interface DarkRouteReplacementPreviewResult {
    data class Available(
        val preview: ImportRouteReplacementPreview,
        val transferAccounts: List<PaymentAccountOption> = emptyList(),
        val transferAccountsUnavailable: Boolean = false,
        val previewGeneration: Generation? = null,
    ) : DarkRouteReplacementPreviewResult

    data class NotOffered(
        val reason: ImportRouteReplacementPreviewReason,
    ) : DarkRouteReplacementPreviewResult

    data class InvalidRead(
        val reason: ImportRouteReplacementPreviewFailure = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
        val message: String = DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE,
    ) : DarkRouteReplacementPreviewResult
}

sealed interface DarkRouteReplacementRefundCandidatesResult {
    data class Loaded(
        val candidates: List<ManualRefundCandidate>,
        val hasMore: Boolean,
    ) : DarkRouteReplacementRefundCandidatesResult

    data class Unavailable(
        val message: String,
    ) : DarkRouteReplacementRefundCandidatesResult
}

sealed interface DarkRouteReplacementExecutionResult {
    data class Completed(
        val result: ImportRouteReplacementResult,
        val executionGeneration: Generation? = null,
    ) : DarkRouteReplacementExecutionResult

    data class UnknownCommit(
        val savedRequest: ImportRouteReplacementRequest,
        val message: String,
        val diagnostic: String? = null,
    ) : DarkRouteReplacementExecutionResult

    /** The runtime proved nothing was sent (not Ready, the ledger changed, or the commit use case is unwired). */
    data class NotSent(
        val message: String,
    ) : DarkRouteReplacementExecutionResult

    /** The preview generation was stale BEFORE any command ran: proven zero writes. */
    data class StalePreview(
        val message: String = DARK_IMPORT_STALE_PREVIEW_MESSAGE,
    ) : DarkRouteReplacementExecutionResult
}

/** Thread-safe dispatch-phase marker shared between the gateway callback and controller. */
internal class DarkDispatchTracker {
    @Volatile
    var dispatched: Boolean = false
        private set

    fun markDispatched() {
        dispatched = true
    }
}
