package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportReviewRow

internal fun darkDecisionFieldsFor(
    row: ImportReviewRow,
    decision: DarkImportConfirmDecision,
    mixedTargetPrecision: Int? = null,
): ImportConfirmDecisionFields? =
    when (row.candidateKind) {
        "ordinary_flow" -> {
            val categoryId = decision.categoryId
            val fundingAccountId = decision.fundingAccountId
            if (categoryId != null && fundingAccountId != null) {
                ImportConfirmDecisionFields.OrdinaryFlow(categoryId, fundingAccountId)
            } else {
                null
            }
        }
        "transfer_flow" -> {
            val fromAccountId = decision.fromAccountId
            val toAccountId = decision.toAccountId
            if (fromAccountId != null && toAccountId != null && fromAccountId != toAccountId) {
                ImportConfirmDecisionFields.TransferFlow(fromAccountId, toAccountId)
            } else {
                null
            }
        }
        "credit_expense" ->
            if (row.paymentProfileVariant == "credit_expense_refund") {
                val categoryId = decision.categoryId
                val creditAccountId = decision.creditLiabilityAccountId
                val originalTransactionId = decision.originalTransactionId
                if (categoryId != null && creditAccountId != null && originalTransactionId != null) {
                    ImportConfirmDecisionFields.CreditExpenseRefundFlow(categoryId, creditAccountId, originalTransactionId)
                } else {
                    null
                }
            } else {
                val categoryId = decision.categoryId
                val creditAccountId = decision.creditLiabilityAccountId
                if (categoryId != null && creditAccountId != null) {
                    ImportConfirmDecisionFields.CreditExpenseFlow(categoryId, creditAccountId)
                } else {
                    null
                }
            }
        "credit_repayment" -> {
            val assetAccountId = decision.assetAccountId
            val creditAccountId = decision.creditLiabilityAccountId
            if (assetAccountId != null && creditAccountId != null) {
                ImportConfirmDecisionFields.CreditRepaymentFlow(assetAccountId, creditAccountId)
            } else {
                null
            }
        }
        "mixed_payment" -> {
            val categoryId = decision.categoryId
            val assetAccountId = decision.assetAccountId
            val creditAccountId = decision.creditLiabilityAccountId
            val sourcePrecision = darkImportAmountPrecision(row)
            val targetPrecision = mixedTargetPrecision?.takeIf { it in 0..18 } ?: return null
            val assetLegMinor =
                darkResolveDecisionLegMinor(
                    text = decision.assetLegAmountText,
                    minorUnits = decision.assetLegMinor,
                    precision = targetPrecision,
                )
            val creditLegMinor =
                darkResolveDecisionLegMinor(
                    text = decision.creditLegAmountText,
                    minorUnits = decision.creditLegMinor,
                    precision = targetPrecision,
                )
            val totalMinor =
                row.amountMinor?.let { darkNormalizeMinorPrecisionExact(it, sourcePrecision, targetPrecision) }
            if (
                categoryId != null &&
                assetAccountId != null &&
                creditAccountId != null &&
                assetLegMinor != null &&
                creditLegMinor != null &&
                totalMinor != null &&
                darkMixedLegsMatchTotal(assetLegMinor, creditLegMinor, totalMinor)
            ) {
                ImportConfirmDecisionFields.MixedPaymentFlow(categoryId, assetAccountId, creditAccountId, assetLegMinor, creditLegMinor)
            } else {
                null
            }
        }
        else -> null
    }

internal fun darkImportDecisionMissingMessage(row: ImportReviewRow): String =
    when (row.candidateKind) {
        "ordinary_flow" -> "请先选择分类和资金账户"
        "transfer_flow", "transfer_flow_missing_leg" -> "请先选择转出和转入账户"
        "credit_expense" -> "请先补全分类、信用账户及原交易信息"
        "credit_repayment" -> "请先选择资产账户和信用账户"
        "mixed_payment" -> "请先补全混合支付所需信息"
        else -> "请先补全确认信息"
    }
