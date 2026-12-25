package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateCandidateKind
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.ui.IMPORT_DUPLICATE_REVIEWER_REFERENCE
import com.unifiedledger.ui.IMPORT_DUPLICATE_REVIEW_REASON_TOKEN
import com.unifiedledger.ui.ImportDuplicateReviewIds
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchOutcomeReasonText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportIgnoreCandidate(
    leaseScope: LedgerLeaseScope,
    candidateId: ImportCandidateId,
    item: DarkImportCandidateItem,
): DarkImportIgnoreResult =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> darkIgnoreInLease(facade, candidateId, item) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> DarkImportIgnoreResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
        }
    }

private fun darkIgnoreInLease(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
    item: DarkImportCandidateItem,
): DarkImportIgnoreResult =
    if (item.duplicateStatus == ImportDuplicateStatus.DEFERRED) {
        darkIgnoreDeferredDuplicateInLease(facade, candidateId)
    } else {
        darkIgnorePendingSelectionInLease(facade, item)
    }

private fun darkIgnoreDeferredDuplicateInLease(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
): DarkImportIgnoreResult {
    val query = facade.queryImportDuplicateReviews ?: return DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
    val reviewUseCase = facade.importDuplicateReview ?: return DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
    val reviews =
        when (
            val result =
                try {
                    query.query(facade.ledgerId, candidateId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    ImportDuplicateReviewsResult.Unavailable
                }
        ) {
            is ImportDuplicateReviewsResult.Reviews -> result.reviews
            ImportDuplicateReviewsResult.Unavailable -> return DarkImportIgnoreResult.Failed("暂时读不到疑似重复明细，请稍后再试")
            ImportDuplicateReviewsResult.Absent -> return DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
            ImportDuplicateReviewsResult.NoDuplicates -> return DarkImportIgnoreResult.Failed("疑似重复状态已变化，请刷新后重试")
        }
    val targets =
        reviews.filter { review ->
            review.kind == ImportDuplicateCandidateKind.EXACT_BUSINESS_TUPLE.name &&
                review.latestStatus == ImportDuplicateStatus.DEFERRED
        }
    if (targets.isEmpty()) return DarkImportIgnoreResult.Failed("没有待审核的疑似重复项，请刷新后重试")
    for (review in targets) {
        val ids: ImportDuplicateReviewIds =
            facade.importDuplicateReviewIds()
                ?: return DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
        val now = facade.ledgerClock.now().toString()
        val request =
            ImportDuplicateReviewRequest(
                identity = ImportRequestIdentity(facade.ledgerId, ids.requestId),
                candidateId = review.duplicateCandidateId,
                expectedComparisonFingerprint = review.comparisonFingerprint,
                decision = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                reasonToken = IMPORT_DUPLICATE_REVIEW_REASON_TOKEN,
                reviewedAt = now,
                reviewerReference = IMPORT_DUPLICATE_REVIEWER_REFERENCE,
                generatedAt = now,
                reviewId = ids.reviewId,
                historyId = ids.historyId,
            )
        val outcome =
            try {
                reviewUseCase.execute(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkImportIgnoreResult.Failed("忽略失败，请稍后再试")
            }
        if (outcome is ImportDuplicateReviewResult.Rejected) {
            return DarkImportIgnoreResult.Failed(importBatchOutcomeReasonText(outcome.diagnostic.code))
        }
    }
    return DarkImportIgnoreResult.Ignored
}

private fun darkIgnorePendingSelectionInLease(
    facade: P503LedgerFacade,
    item: DarkImportCandidateItem,
): DarkImportIgnoreResult {
    val port = facade.importSessionSelection ?: return DarkImportIgnoreResult.Failed("当前版本暂不支持忽略这条明细")
    val ordinal = item.sessionRecordOrdinal ?: return DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
    if (item.sourceInputRef.isBlank()) return DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
    val result =
        try {
            port.recordSelection(facade.ledgerId, item.sourceInputRef, ordinal, selected = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    return when (result) {
        is ImportSessionSelectionWriteResult.Recorded -> DarkImportIgnoreResult.Ignored
        ImportSessionSelectionWriteResult.RowNotFound -> DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
        ImportSessionSelectionWriteResult.ConfirmedDuplicateBlocked -> DarkImportIgnoreResult.Failed("该明细已确认为重复，不会入账")
        null -> DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
    }
}
