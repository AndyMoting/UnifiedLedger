package com.unifiedledger.ui.shell

import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedManualIncomeResult
import com.unifiedledger.application.ConfirmedManualTransferResult
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualExpenseInputFailure
import com.unifiedledger.application.ManualExpenseSaveResult
import com.unifiedledger.application.ManualExpenseSubmissionResult
import com.unifiedledger.application.ManualIncomeInputField
import com.unifiedledger.application.ManualIncomeSaveResult
import com.unifiedledger.application.ManualIncomeSubmissionResult
import com.unifiedledger.application.ManualTransferInputField
import com.unifiedledger.application.ManualTransferSaveResult
import com.unifiedledger.application.ManualTransferSubmissionResult

internal fun mapEntryResult(result: ManualEntrySubmissionResult): DarkEntrySubmitResult =
    when (result) {
        is ManualEntrySubmissionResult.Expense -> mapExpenseResult(result.result)
        is ManualEntrySubmissionResult.Income -> mapIncomeResult(result.result)
        is ManualEntrySubmissionResult.Transfer -> mapTransferResult(result.result)
        is ManualEntrySubmissionResult.Lend,
        is ManualEntrySubmissionResult.Collect,
        is ManualEntrySubmissionResult.RefundReceipt,
        -> DarkEntrySubmitResult.Rejected("这里只能记支出、收入或转账")
    }

internal fun mapExpenseResult(result: ManualExpenseSubmissionResult): DarkEntrySubmitResult =
    when (result) {
        is ManualExpenseSubmissionResult.Application ->
            when (val save = result.result) {
                is ManualExpenseSaveResult.InvalidInput ->
                    DarkEntrySubmitResult.Rejected(
                        save.failures
                            .filterIsInstance<ManualExpenseInputFailure.InvalidOriginalAmount>()
                            .firstOrNull()
                            ?.let { darkOriginalAmountViolationMessage(it.violation) }
                            ?: "请先把金额、分类和账户填好",
                    )
                is ManualExpenseSaveResult.Executed -> mapConfirmedExpense(save.result)
            }
        is ManualExpenseSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
        ManualExpenseSubmissionResult.InfrastructureFailure ->
            DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
        ManualExpenseSubmissionResult.UnknownCommit ->
            DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
    }

internal fun mapIncomeResult(result: ManualIncomeSubmissionResult): DarkEntrySubmitResult =
    when (result) {
        is ManualIncomeSubmissionResult.Application ->
            when (val save = result.result) {
                is ManualIncomeSaveResult.InvalidInput ->
                    DarkEntrySubmitResult.Rejected(
                        if (ManualIncomeInputField.ORIGINAL_AMOUNT in save.fields) {
                            "原币信息无效，请检查后重试"
                        } else {
                            "请先把金额、分类和账户填好"
                        },
                    )
                is ManualIncomeSaveResult.Executed -> mapConfirmedIncome(save.result)
            }
        is ManualIncomeSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
        ManualIncomeSubmissionResult.InfrastructureFailure ->
            DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
        ManualIncomeSubmissionResult.UnknownCommit ->
            DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
    }

internal fun mapTransferResult(result: ManualTransferSubmissionResult): DarkEntrySubmitResult =
    when (result) {
        is ManualTransferSubmissionResult.Application ->
            when (val save = result.result) {
                is ManualTransferSaveResult.InvalidInput ->
                    DarkEntrySubmitResult.Rejected(
                        if (ManualTransferInputField.ORIGINAL_AMOUNT in save.fields) {
                            "原币信息无效，请检查后重试"
                        } else {
                            "请先把金额、转出账户和转入账户填好"
                        },
                    )
                is ManualTransferSaveResult.Executed -> mapConfirmedTransfer(save.result)
            }
        is ManualTransferSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
        ManualTransferSubmissionResult.InfrastructureFailure ->
            DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
        ManualTransferSubmissionResult.UnknownCommit ->
            DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
    }

internal fun mapConfirmedExpense(result: ConfirmedManualExpenseResult): DarkEntrySubmitResult =
    when (result) {
        is ConfirmedManualExpenseResult.Created,
        is ConfirmedManualExpenseResult.NoChange,
        -> DarkEntrySubmitResult.Success
        is ConfirmedManualExpenseResult.RequestIdentityConflict ->
            DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
        is ConfirmedManualExpenseResult.Rejected ->
            DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        is ConfirmedManualExpenseResult.OccurrenceClaimConflict ->
            DarkEntrySubmitResult.Rejected(
                if (result.claim.suggestionTarget != null) {
                    "周期账单已处理、被占用或与本次填写不一致。请核对账单；若是另一笔，请重新打开普通记账。"
                } else {
                    "这一期周期账单已被其他记录占用或关联"
                },
            )
    }

internal fun mapConfirmedIncome(result: ConfirmedManualIncomeResult): DarkEntrySubmitResult =
    when (result) {
        is ConfirmedManualIncomeResult.Created,
        is ConfirmedManualIncomeResult.NoChange,
        -> DarkEntrySubmitResult.Success
        is ConfirmedManualIncomeResult.RequestIdentityConflict ->
            DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
        is ConfirmedManualIncomeResult.Rejected ->
            DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        is ConfirmedManualIncomeResult.OccurrenceClaimConflict ->
            DarkEntrySubmitResult.Rejected("这一期周期账单已被其他记录占用或关联")
    }

internal fun mapConfirmedTransfer(result: ConfirmedManualTransferResult): DarkEntrySubmitResult =
    when (result) {
        is ConfirmedManualTransferResult.Created,
        is ConfirmedManualTransferResult.NoChange,
        -> DarkEntrySubmitResult.Success
        is ConfirmedManualTransferResult.RequestIdentityConflict ->
            DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
        is ConfirmedManualTransferResult.Rejected ->
            DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        is ConfirmedManualTransferResult.OccurrenceClaimConflict ->
            DarkEntrySubmitResult.Rejected("这一期周期账单已被其他记录占用或关联")
    }
