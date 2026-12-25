package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.IMPORT_BATCH_DECISION_INCOMPLETE
import com.unifiedledger.ui.IMPORT_BATCH_DISPATCH_UNAVAILABLE
import com.unifiedledger.ui.IMPORT_BATCH_ITEM_NOT_CONFIRMABLE
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchRoutePreAppendOutcome
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend
import com.unifiedledger.ui.importRouteRepairReviewFlags
import com.unifiedledger.ui.importRowIsRefundFallbackCandidate
import kotlinx.coroutines.CancellationException

internal fun darkPreAppendBatchRoute(
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    facade: P503LedgerFacade,
    ledgerId: LedgerId,
    item: ImportBatchItem,
    row: ImportReviewRow,
    draft: ImportDecisionDraft,
    createdAt: String,
    onRequestBuilt: ((ImportRouteRevisionRequest, String?) -> Unit)? = null,
): ImportBatchRoutePreAppendOutcome {
    if (!importBatchNeedsRoutePreAppend(row)) return ImportBatchRoutePreAppendOutcome.NotNeeded
    val requestId =
        item.routeRequestId
            ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
    val replace =
        facade.replaceImportCandidateRoute
            ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
    val isRefund = importRowIsRefundFallbackCandidate(row)
    val routing =
        if (isRefund) {
            val detail =
                try {
                    darkQueryCandidateDetailBoundary(candidateDetailBoundary, facade, ledgerId, item.candidateId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            (detail as? ImportCandidateDetailResult.Found)?.detail?.refundRouting
        } else {
            null
        }
    val fundingAccountId = draft.fundingAccountId
    val kind: ImportRouteKind
    val categoryId: CategoryId?
    val originalTransactionId: TransactionId?
    val inheritedCategoryId: String?
    when {
        isRefund ->
            when (routing) {
                is ImportRefundRouting.Linked -> {
                    kind = ImportRouteKind.REFUND_RECEIPT
                    categoryId = null
                    originalTransactionId = TransactionId(routing.originalTransactionId)
                    inheritedCategoryId = routing.categoryId
                }

                is ImportRefundRouting.Unlinked -> {
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME
                    categoryId =
                        draft.categoryId
                            ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
                    originalTransactionId = null
                    inheritedCategoryId = null
                }

                is ImportRefundRouting.Blocked,
                null,
                -> return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
            }

        else -> {
            kind =
                if (row.directionToken == "out") {
                    ImportRouteKind.ORDINARY_EXPENSE
                } else {
                    ImportRouteKind.ORDINARY_INCOME
                }
            categoryId =
                draft.categoryId
                    ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
            originalTransactionId = null
            inheritedCategoryId = null
        }
    }
    if (fundingAccountId == null) {
        return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
    }
    val reviewFlags = importRouteRepairReviewFlags(row, routing)
    val request =
        ImportRouteRevisionRequest(
            identity = ImportRequestIdentity(ledgerId, requestId),
            candidateId = item.candidateId,
            expectedContentHash = item.expectedContentHash ?: row.contentHash,
            routeKind = kind,
            categoryId = categoryId,
            fundingAccountId = fundingAccountId,
            originalTransactionId = originalTransactionId,
            reviewFlags = reviewFlags,
            expectedLatestSequence = item.route?.sequence ?: 0,
            createdAt = createdAt,
        )
    val result =
        try {
            onRequestBuilt?.invoke(request, inheritedCategoryId)
            replace.execute(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return ImportBatchRoutePreAppendOutcome.Unknown
        }
    return when (result) {
        is ImportRouteRevisionResult.Accepted ->
            ImportBatchRoutePreAppendOutcome.Ready(
                ImportBatchRouteSnapshot(
                    sequence = result.sequence,
                    kind = kind,
                    categoryId = categoryId,
                    fundingAccountId = fundingAccountId,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = reviewFlags,
                    originalTransactionId = originalTransactionId?.value,
                    inheritedCategoryId = inheritedCategoryId,
                ),
            )

        is ImportRouteRevisionResult.NoChange ->
            ImportBatchRoutePreAppendOutcome.Ready(
                ImportBatchRouteSnapshot(
                    sequence = result.sequence,
                    kind = kind,
                    categoryId = categoryId,
                    fundingAccountId = fundingAccountId,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = reviewFlags,
                    originalTransactionId = originalTransactionId?.value,
                    inheritedCategoryId = inheritedCategoryId,
                ),
            )

        is ImportRouteRevisionResult.Rejected -> ImportBatchRoutePreAppendOutcome.Rejected(result.diagnostic.code)
    }
}
