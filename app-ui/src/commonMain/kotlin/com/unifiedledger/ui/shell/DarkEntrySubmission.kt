package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ManualEntrySaveInput
import com.unifiedledger.application.ManualExpenseSaveInput
import com.unifiedledger.application.ManualIncomeSaveInput
import com.unifiedledger.application.ManualTransferSaveInput
import com.unifiedledger.application.recurringBillSuggestionClaimRef
import com.unifiedledger.ui.P503LedgerFacade

internal fun submitInLease(
    facade: P503LedgerFacade,
    request: DarkEntrySubmitRequest,
): DarkEntrySubmitResult {
    val submit =
        facade.submitEntry
            ?: return DarkEntrySubmitResult.Rejected("当前暂不支持记账，请稍后再试")
    val now = facade.ledgerClock.now()
    return when (request) {
        is DarkEntrySubmitRequest.Expense -> {
            val input =
                ManualExpenseSaveInput(
                    ledgerId = facade.ledgerId,
                    requestId = facade.requestIdSource.next(),
                    amount = request.amount,
                    categoryId = request.categoryId,
                    paymentAccountId = request.paymentAccountId,
                    occurredAt = now,
                    note = request.note,
                    createdAt = now,
                    tagIds = request.tagIds,
                    merchantId = request.merchantId,
                    originalAmountInfo = request.originalAmountInfo,
                    confirmation = ExplicitManualSave,
                )
            val claim = request.recurringTarget?.let { recurringBillSuggestionClaimRef(it, input.requestId) }
            mapEntryResult(submit.submit(ManualEntrySaveInput.Expense(input, claim)))
        }
        is DarkEntrySubmitRequest.Income -> {
            val requestIdSource =
                facade.incomeRequestIdSource
                    ?: return DarkEntrySubmitResult.Rejected("当前暂不支持记收入，请稍后再试")
            val input =
                ManualIncomeSaveInput(
                    ledgerId = facade.ledgerId,
                    requestId = requestIdSource.next(),
                    amount = request.amount,
                    categoryId = request.categoryId,
                    receivingAccountId = request.receivingAccountId,
                    occurredAt = now,
                    note = request.note,
                    createdAt = now,
                    tagIds = request.tagIds,
                    merchantId = request.merchantId,
                    originalAmountInfo = request.originalAmountInfo,
                    confirmation = ExplicitManualSave,
                )
            mapEntryResult(submit.submit(ManualEntrySaveInput.Income(input)))
        }
        is DarkEntrySubmitRequest.Transfer -> {
            val requestIdSource =
                facade.transferRequestIdSource
                    ?: return DarkEntrySubmitResult.Rejected("当前暂不支持转账，请稍后再试")
            val input =
                ManualTransferSaveInput(
                    ledgerId = facade.ledgerId,
                    requestId = requestIdSource.next(),
                    sourceAccountId = request.sourceAccountId,
                    destinationAccountId = request.destinationAccountId,
                    destinationCredit = request.amount,
                    fee = null,
                    feeCategoryId = null,
                    occurredAt = now,
                    note = request.note,
                    createdAt = now,
                    originalAmountInfo = request.originalAmountInfo,
                    confirmation = ExplicitManualSave,
                )
            mapEntryResult(submit.submit(ManualEntrySaveInput.Transfer(input)))
        }
        is DarkEntrySubmitRequest.Refund,
        is DarkEntrySubmitRequest.Lend,
        is DarkEntrySubmitRequest.Collect,
        -> DarkEntrySubmitResult.Rejected("当前暂不支持该记账类型，请稍后再试")
    }
}

internal fun prepareInLease(
    facade: P503LedgerFacade,
    generation: Int,
    request: DarkEntrySubmitRequest,
): DarkEntryPrepareOutcome {
    val submit =
        facade.submitEntry
            ?: return DarkEntryPrepareOutcome.Rejected("当前暂不支持记账，请稍后再试")
    val now = facade.ledgerClock.now()
    return when (request) {
        is DarkEntrySubmitRequest.Refund ->
            prepareRefundInLease(facade, generation, request, submit, now)
        is DarkEntrySubmitRequest.Lend -> prepareLendInLease(facade, generation, request, now)
        is DarkEntrySubmitRequest.Collect -> prepareCollectInLease(facade, generation, request, now)
        else -> DarkEntryPrepareOutcome.Rejected("当前暂不支持预提交该记账类型")
    }
}

internal fun executePreparedWrite(
    facade: P503LedgerFacade,
    prepared: DarkEntryPreparedSubmission,
    write: DarkEntryPreparedWrite,
    tracker: DarkEntryDispatchTracker,
): DarkEntrySubmitResult =
    when (write) {
        is DarkEntryPreparedWrite.Refund -> {
            val submit = facade.submitEntry
            if (submit == null || !submit.hasRefundDelegate) {
                return DarkEntrySubmitResult.Rejected("当前暂不支持退款到账，请稍后再试")
            }
            tracker.markDispatched()
            mapRefundResult(
                submit.submit(ManualEntrySaveInput.RefundReceipt(write.refundRequest)),
                requestId = write.refundRequest.requestId,
                attemptedFingerprint = write.fingerprint,
            )
        }
        is DarkEntryPreparedWrite.Lend -> {
            val submit =
                facade.submitEntry
                    ?: return DarkEntrySubmitResult.Rejected("当前暂不支持记账，请稍后再试")
            tracker.markDispatched()
            mapLendingResult(
                result = submit.submit(ManualEntrySaveInput.Lend(write.input)),
                frozen = prepared.frozen,
            )
        }
        is DarkEntryPreparedWrite.Collect -> {
            val submit =
                facade.submitEntry
                    ?: return DarkEntrySubmitResult.Rejected("当前暂不支持记账，请稍后再试")
            tracker.markDispatched()
            mapLendingResult(
                result = submit.submit(ManualEntrySaveInput.Collect(write.input)),
                frozen = prepared.frozen,
            )
        }
    }
