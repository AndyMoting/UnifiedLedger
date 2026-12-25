package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade

internal fun darkImportDecisionFromDraft(
    draft: ImportDecisionDraft,
    row: ImportReviewRow,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
    mixedTargetPrecision: Int? = null,
): DarkImportConfirmDecision {
    val rowCurrency = darkImportRowCurrency(row) ?: defaultCurrency
    val currency =
        if (row.candidateKind == "mixed_payment" && mixedTargetPrecision != null && mixedTargetPrecision in 0..18) {
            rowCurrency.copy(precision = mixedTargetPrecision)
        } else {
            rowCurrency
        }

    fun legMinor(text: String): Long? =
        if (text.isBlank()) {
            null
        } else {
            when (val parsed = parseAmount.parse(text, currency)) {
                is ParseManualExpenseAmount.Result.Valid -> parsed.minorUnits
                is ParseManualExpenseAmount.Result.Invalid -> null
            }
        }
    return DarkImportConfirmDecision(
        categoryId = draft.categoryId,
        fundingAccountId = draft.fundingAccountId,
        fromAccountId = draft.fromAccountId,
        toAccountId = draft.toAccountId,
        creditLiabilityAccountId = draft.creditLiabilityAccountId,
        originalTransactionId = draft.originalTransactionId,
        assetAccountId = draft.assetAccountId,
        assetLegMinor = legMinor(draft.assetLegAmountText),
        creditLegMinor = legMinor(draft.creditLegAmountText),
        confirmedAtText = draft.confirmedAtText,
        assetLegAmountText = draft.assetLegAmountText,
        creditLegAmountText = draft.creditLegAmountText,
    )
}

internal fun darkImportDecisionDraftOf(
    row: ImportReviewRow?,
    decision: DarkImportConfirmDecision?,
    facade: P503LedgerFacade,
    mixedTargetPrecision: Int? = null,
): ImportDecisionDraft {
    if (decision == null) return ImportDecisionDraft()
    val currency = row?.let(::darkImportRowCurrency) ?: facade.currency
    val legPrecision =
        if (row?.candidateKind == "mixed_payment") {
            (
                mixedTargetPrecision
                    ?: darkImportMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
            )?.takeIf { it in 0..18 }
                ?: currency.precision
        } else {
            currency.precision
        }

    fun legText(
        text: String,
        minor: Long?,
    ): String = darkLegAmountText(text, minor, legPrecision)
    return ImportDecisionDraft(
        categoryId = decision.categoryId,
        fundingAccountId = decision.fundingAccountId,
        fromAccountId = decision.fromAccountId,
        toAccountId = decision.toAccountId,
        creditLiabilityAccountId = decision.creditLiabilityAccountId,
        originalTransactionId = decision.originalTransactionId,
        assetAccountId = decision.assetAccountId,
        assetLegAmountText = legText(decision.assetLegAmountText, decision.assetLegMinor),
        creditLegAmountText = legText(decision.creditLegAmountText, decision.creditLegMinor),
        confirmedAtText = decision.confirmedAtText,
    )
}

internal fun darkImportBatchDecisionDraftOf(
    row: ImportReviewRow?,
    decision: DarkImportConfirmDecision?,
    facade: P503LedgerFacade,
    now: String,
    mixedTargetPrecision: Int? = null,
): ImportDecisionDraft {
    val draft = darkImportDecisionDraftOf(row, decision, facade, mixedTargetPrecision)
    // The mixed-payment E13 completeness marker has no separate dark-UI field; the batch
    // authorization clock sample is the honest marker for an explicit batch submit.
    return if (row?.candidateKind == "mixed_payment" && draft.confirmedAtText.isBlank()) {
        draft.copy(confirmedAtText = now)
    } else {
        draft
    }
}
