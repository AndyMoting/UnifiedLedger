package com.unifiedledger.ui.shell

import com.unifiedledger.application.ConfirmedManualLendingResult
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ManualCollectInputField
import com.unifiedledger.application.ManualCollectSaveInput
import com.unifiedledger.application.ManualCollectSaveResult
import com.unifiedledger.application.ManualCollectSubmissionResult
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualLendInputField
import com.unifiedledger.application.ManualLendSaveInput
import com.unifiedledger.application.ManualLendSaveResult
import com.unifiedledger.application.ManualLendSubmissionResult
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.domain.Money
import com.unifiedledger.ui.P503LedgerFacade
import kotlin.time.Instant

internal fun prepareLendInLease(
    facade: P503LedgerFacade,
    generation: Int,
    request: DarkEntrySubmitRequest.Lend,
    now: Instant,
): DarkEntryPrepareOutcome {
    val requestIdSource =
        facade.lendingRequestIdSource
            ?: return DarkEntryPrepareOutcome.Rejected("当前暂不支持借贷记账，请稍后再试")
    val requestId = requestIdSource.next()
    val occurredAt = request.occurredAt ?: now
    val input =
        ManualLendSaveInput(
            ledgerId = facade.ledgerId,
            requestId = requestId,
            counterpartyId = request.counterpartyId,
            fundingAccountId = request.fundingAccountId,
            amount = request.amount,
            occurredAt = occurredAt,
            note = request.note,
            createdAt = now,
            tagIds = request.tagIds,
            merchantId = request.merchantId,
            originalAmountInfo = request.originalAmountInfo,
            confirmation = ExplicitManualSave,
        )
    val zero = Money.ofMinor(0L, request.amount.currency)
    val snapshot =
        ManualLendingRequestSnapshot(
            ledgerId = facade.ledgerId,
            behavior = ManualLendingBehavior.LEND,
            counterpartyId = request.counterpartyId,
            principalAccountId = request.fundingAccountId,
            amount = request.amount,
            interest = zero,
            fee = zero,
            totalReceived = null,
            interestCategoryId = null,
            occurredAt = occurredAt,
            note = request.note,
            tagIds = request.tagIds,
            merchantId = request.merchantId,
            originalAmountInfo = request.originalAmountInfo,
        )
    return DarkEntryPrepareOutcome.Prepared(
        DarkEntryPreparedSubmission(
            request = request,
            frozen = DarkEntryFrozenUnknown.Lending(requestId, snapshot),
            ledgerId = facade.ledgerId,
            generation = generation,
            write = DarkEntryPreparedWrite.Lend(input, snapshot),
        ),
    )
}

internal fun prepareCollectInLease(
    facade: P503LedgerFacade,
    generation: Int,
    request: DarkEntrySubmitRequest.Collect,
    now: Instant,
): DarkEntryPrepareOutcome {
    val requestIdSource =
        facade.lendingRequestIdSource
            ?: return DarkEntryPrepareOutcome.Rejected("当前暂不支持借贷记账，请稍后再试")
    val interestCategoryId =
        request.interestCategoryId
            ?: return DarkEntryPrepareOutcome.Rejected("请选择利息分类")
    val totalMinor =
        checkedAddMinor(request.principal.minorUnits, request.interest.minorUnits)
            ?: return DarkEntryPrepareOutcome.Rejected("金额太大了")
    val totalReceived = Money.ofMinor(totalMinor, request.principal.currency)
    val requestId = requestIdSource.next()
    val occurredAt = request.occurredAt ?: now
    val input =
        ManualCollectSaveInput(
            ledgerId = facade.ledgerId,
            requestId = requestId,
            counterpartyId = request.counterpartyId,
            destinationAccountId = request.destinationAccountId,
            totalReceived = totalReceived,
            principal = request.principal,
            interest = request.interest,
            interestCategoryId = interestCategoryId,
            occurredAt = occurredAt,
            note = request.note,
            createdAt = now,
            tagIds = request.tagIds,
            merchantId = request.merchantId,
            originalAmountInfo = request.originalAmountInfo,
            confirmation = ExplicitManualSave,
        )
    val snapshot =
        ManualLendingRequestSnapshot(
            ledgerId = facade.ledgerId,
            behavior = ManualLendingBehavior.COLLECT,
            counterpartyId = request.counterpartyId,
            principalAccountId = request.destinationAccountId,
            amount = request.principal,
            interest = request.interest,
            fee = Money.ofMinor(0L, request.principal.currency),
            totalReceived = totalReceived,
            interestCategoryId = interestCategoryId,
            occurredAt = occurredAt,
            note = request.note,
            tagIds = request.tagIds,
            merchantId = request.merchantId,
            originalAmountInfo = request.originalAmountInfo,
        )
    return DarkEntryPrepareOutcome.Prepared(
        DarkEntryPreparedSubmission(
            request = request,
            frozen = DarkEntryFrozenUnknown.Lending(requestId, snapshot),
            ledgerId = facade.ledgerId,
            generation = generation,
            write = DarkEntryPreparedWrite.Collect(input, snapshot),
        ),
    )
}

internal fun mapLendingResult(
    result: ManualEntrySubmissionResult,
    frozen: DarkEntryFrozenUnknown,
): DarkEntrySubmitResult =
    when (result) {
        is ManualEntrySubmissionResult.Lend ->
            when (val lend = result.result) {
                is ManualLendSubmissionResult.Application ->
                    when (val save = lend.result) {
                        is ManualLendSaveResult.InvalidInput ->
                            DarkEntrySubmitResult.Rejected(
                                if (ManualLendInputField.ORIGINAL_AMOUNT in save.fields) {
                                    "原币信息无效，请检查后重试"
                                } else {
                                    "请先把往来对象、账户和金额填好"
                                },
                            )
                        is ManualLendSaveResult.Executed ->
                            mapConfirmedLending(save.result)
                    }
                is ManualLendSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
                ManualLendSubmissionResult.InfrastructureFailure ->
                    DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                ManualLendSubmissionResult.UnknownCommit ->
                    DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, frozen)
            }
        is ManualEntrySubmissionResult.Collect ->
            when (val collect = result.result) {
                is ManualCollectSubmissionResult.Application ->
                    when (val save = collect.result) {
                        is ManualCollectSaveResult.InvalidInput ->
                            DarkEntrySubmitResult.Rejected(
                                if (ManualCollectInputField.ORIGINAL_AMOUNT in save.fields) {
                                    "原币信息无效，请检查后重试"
                                } else {
                                    "请先把往来对象、账户、本金和利息分类填好"
                                },
                            )
                        is ManualCollectSaveResult.Executed ->
                            mapConfirmedLending(save.result)
                    }
                is ManualCollectSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
                ManualCollectSubmissionResult.InfrastructureFailure ->
                    DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                ManualCollectSubmissionResult.UnknownCommit ->
                    DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, frozen)
            }
        else -> DarkEntrySubmitResult.Rejected("这里只能记支出、收入、借出或收回")
    }

internal fun mapConfirmedLending(result: ConfirmedManualLendingResult): DarkEntrySubmitResult =
    when (result) {
        is ConfirmedManualLendingResult.Created,
        is ConfirmedManualLendingResult.NoChange,
        -> DarkEntrySubmitResult.Success
        is ConfirmedManualLendingResult.RequestIdentityConflict ->
            DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
        is ConfirmedManualLendingResult.Rejected ->
            DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        is ConfirmedManualLendingResult.OccurrenceClaimConflict ->
            DarkEntrySubmitResult.Rejected("这一期周期账单已被其他记录占用或关联")
    }
