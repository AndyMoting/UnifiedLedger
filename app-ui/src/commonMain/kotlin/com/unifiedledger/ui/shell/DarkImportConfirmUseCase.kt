package com.unifiedledger.ui.shell

import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.ui.ImportConfirmUseCaseSet
import com.unifiedledger.ui.importConfirmUseCaseFor
import com.unifiedledger.ui.importConfirmUseCaseForRoute

internal fun darkImportConfirmUseCaseFor(
    useCases: ImportConfirmUseCaseSet?,
    row: ImportReviewRow?,
    request: ImportCandidateConfirmRequest,
    routeKindOverride: ImportRouteKind? = null,
): ConfirmImportCandidate? {
    if (useCases == null) return null
    val routeKind = routeKindOverride ?: row?.route?.kind
    if (request.routeSequence != null) {
        if (routeKind != null) {
            importConfirmUseCaseForRoute(useCases, routeKind)?.let { return it }
        }
    } else if (row != null) {
        importConfirmUseCaseFor(useCases, row)?.let { return it }
    }
    return when (request.decisionFields) {
        is ImportConfirmDecisionFields.TransferFlow -> useCases.transferFlow
        is ImportConfirmDecisionFields.OrdinaryFlow ->
            if (request.routeSequence != null && routeKind == ImportRouteKind.REFUND_RECEIPT) {
                useCases.refundReceipt
            } else {
                useCases.ordinaryFlow
            }
        is ImportConfirmDecisionFields.CreditExpenseFlow,
        is ImportConfirmDecisionFields.CreditExpenseRefundFlow,
        -> useCases.creditExpense
        is ImportConfirmDecisionFields.CreditRepaymentFlow -> useCases.creditRepayment
        is ImportConfirmDecisionFields.MixedPaymentFlow -> useCases.mixedPayment
    }
}
