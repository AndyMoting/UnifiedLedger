package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExecuteManualEntrySubmission
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualRefundReceiptRequest
import com.unifiedledger.application.ManualRefundReceiptSubmissionResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.manualRefundRequestFingerprint
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.refundRejectionText
import kotlin.time.Instant

internal fun prepareRefundInLease(
    facade: P503LedgerFacade,
    generation: Int,
    request: DarkEntrySubmitRequest.Refund,
    submit: ExecuteManualEntrySubmission,
    now: Instant,
): DarkEntryPrepareOutcome {
    if (!submit.hasRefundDelegate) {
        return DarkEntryPrepareOutcome.Rejected("当前暂不支持退款到账，请稍后再试")
    }
    val requestId = facade.requestIdSource.next()
    val refundRequest =
        ManualRefundReceiptRequest(
            ledgerId = facade.ledgerId,
            requestId = requestId,
            originalTransactionId = request.originalTransactionId,
            amount = request.amount,
            destinationAccountId = request.destinationAccountId,
            arrivedAt = request.arrivedAt ?: now,
            confirmedAt = now,
        )
    val fingerprint = manualRefundRequestFingerprint(refundRequest)
    return DarkEntryPrepareOutcome.Prepared(
        DarkEntryPreparedSubmission(
            request = request,
            frozen = DarkEntryFrozenUnknown.Refund(requestId, fingerprint),
            ledgerId = facade.ledgerId,
            generation = generation,
            write = DarkEntryPreparedWrite.Refund(refundRequest, fingerprint),
        ),
    )
}

internal fun mapRefundResult(
    result: ManualEntrySubmissionResult,
    requestId: RequestId,
    attemptedFingerprint: String,
): DarkEntrySubmitResult {
    val refund =
        (result as? ManualEntrySubmissionResult.RefundReceipt)?.result
            ?: return DarkEntrySubmitResult.Rejected("退款提交未成功，请稍后重试")
    return when (refund) {
        is ManualRefundReceiptSubmissionResult.Created,
        is ManualRefundReceiptSubmissionResult.Replayed,
        is ManualRefundReceiptSubmissionResult.Recovered,
        -> DarkEntrySubmitResult.Success
        is ManualRefundReceiptSubmissionResult.Rejected ->
            DarkEntrySubmitResult.Rejected(refundRejectionText(refund.code))
        is ManualRefundReceiptSubmissionResult.OccurrenceClaimConflict ->
            DarkEntrySubmitResult.Rejected("这一期周期账单已被其他记录占用或关联")
        ManualRefundReceiptSubmissionResult.InfrastructureFailure ->
            DarkEntrySubmitResult.Rejected("退款保存失败，请稍后重试")
        ManualRefundReceiptSubmissionResult.UnknownCommit ->
            DarkEntrySubmitResult.UnknownCommit(
                UNKNOWN_COMMIT_MESSAGE,
                DarkEntryFrozenUnknown.Refund(requestId, attemptedFingerprint),
            )
    }
}
