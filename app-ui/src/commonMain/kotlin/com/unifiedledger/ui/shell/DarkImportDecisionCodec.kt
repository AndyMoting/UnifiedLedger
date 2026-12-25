package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId

internal fun darkEncodeDecisionFields(fields: ImportConfirmDecisionFields): List<String> =
    when (fields) {
        is ImportConfirmDecisionFields.OrdinaryFlow ->
            listOf("ordinary", fields.categoryId.value, fields.fundingAccountId.value)
        is ImportConfirmDecisionFields.TransferFlow ->
            listOf("transfer", fields.fromAccountId.value, fields.toAccountId.value)
        is ImportConfirmDecisionFields.CreditExpenseFlow ->
            listOf("credit_expense", fields.categoryId.value, fields.creditLiabilityAccountId.value)
        is ImportConfirmDecisionFields.CreditExpenseRefundFlow ->
            listOf(
                "credit_expense_refund",
                fields.categoryId.value,
                fields.creditLiabilityAccountId.value,
                fields.originalTransactionId.value,
            )
        is ImportConfirmDecisionFields.CreditRepaymentFlow ->
            listOf(
                "credit_repayment",
                fields.assetAccountId.value,
                fields.creditLiabilityAccountId.value,
            )
        is ImportConfirmDecisionFields.MixedPaymentFlow ->
            listOf(
                "mixed_payment",
                fields.categoryId.value,
                fields.assetAccountId.value,
                fields.creditLiabilityAccountId.value,
                fields.assetLegMinor?.toString().orEmpty(),
                fields.creditLegMinor?.toString().orEmpty(),
            )
    }

internal fun darkDecodeDecisionFields(fields: List<String>): ImportConfirmDecisionFields? =
    when (fields.getOrNull(0)) {
        "ordinary" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.OrdinaryFlow(CategoryId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "transfer" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.TransferFlow(AccountId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "credit_expense" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.CreditExpenseFlow(CategoryId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "credit_expense_refund" ->
            if (fields.size >= 4) {
                ImportConfirmDecisionFields.CreditExpenseRefundFlow(
                    CategoryId(fields[1]),
                    AccountId(fields[2]),
                    TransactionId(fields[3]),
                )
            } else {
                null
            }
        "credit_repayment" ->
            if (fields.size >= 3) {
                ImportConfirmDecisionFields.CreditRepaymentFlow(AccountId(fields[1]), AccountId(fields[2]))
            } else {
                null
            }
        "mixed_payment" ->
            if (fields.size >= 6) {
                ImportConfirmDecisionFields.MixedPaymentFlow(
                    CategoryId(fields[1]),
                    AccountId(fields[2]),
                    AccountId(fields[3]),
                    fields[4].toLongOrNull(),
                    fields[5].toLongOrNull(),
                )
            } else {
                null
            }
        else -> null
    }
