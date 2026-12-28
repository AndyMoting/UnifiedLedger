package com.unifiedledger.ui.shell

import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.TransactionEditEntrance
import com.unifiedledger.ui.correctionAccountOptions
import com.unifiedledger.ui.correctionCategoryOptions
import com.unifiedledger.ui.detailCorrectionAffordancesVisible
import com.unifiedledger.ui.transactionEditEntrance
import com.unifiedledger.ui.transactionVersionHistoryFailureText
import kotlinx.coroutines.CancellationException

internal fun loadTransactionDetailInLease(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
): DarkTransactionDetailResult {
    val query =
        facade.queryTransactionDetail
            ?: return DarkTransactionDetailResult.Unavailable(DARK_DETAIL_UNWIRED_MESSAGE)
    return when (val result = query.query(transactionId)) {
        is TransactionDetailResult.Success -> {
            val detail = result.detail
            val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
            val canVoid =
                detailCorrectionAffordancesVisible(
                    kind = detail.kind,
                    creationEntry = detail.creationEntry,
                    isEffective = true,
                    hasCorrectionOrigin = false,
                    hasVoidTarget = facade.voidTransaction != null,
                    importFieldCorrectionEligible = detail.importFieldCorrectionEligible,
                ).void
            val ordinaryOrigin =
                snapshot
                    ?.let { transactionEditEntrance(detail, it) }
                    .let { it as? TransactionEditEntrance.Ordinary }
                    ?.origin
            val correctionWired =
                facade.correctTransactionVersion != null && facade.resolveCorrectionCommitStatus != null
            val editVisible =
                ordinaryOrigin != null &&
                    detailCorrectionAffordancesVisible(
                        kind = detail.kind,
                        creationEntry = detail.creationEntry,
                        isEffective = true,
                        hasCorrectionOrigin = true,
                        hasVoidTarget = facade.voidTransaction != null,
                        importFieldCorrectionEligible = detail.importFieldCorrectionEligible,
                    ).edit
            val canEdit = correctionWired && editVisible
            val editOrigin = if (canEdit) ordinaryOrigin else null
            val editCategoryOptions =
                if (canEdit && snapshot != null) {
                    correctionCategoryOptions(snapshot, ordinaryOrigin?.categoryId)
                } else {
                    emptyList()
                }
            val editAccountOptions =
                if (canEdit && snapshot != null) correctionAccountOptions(snapshot) else emptyList()
            // Version history is a section-local read: a failure here must never swallow the
            // loaded transaction detail. The section surfaces its own retryable error instead.
            val queryHistory = facade.queryTransactionVersionHistory
            val historyResult =
                if (queryHistory == null) {
                    null
                } else {
                    try {
                        queryHistory.query(transactionId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        TransactionVersionHistoryResult.Unavailable
                    }
                }
            val versionHistory =
                (historyResult as? TransactionVersionHistoryResult.Success)
                    ?.history
                    ?.let(::darkVersionHistoryItems)
                    .orEmpty()
            val versionHistoryError =
                historyResult
                    ?.let(::transactionVersionHistoryFailureText)
                    ?.takeIf { it.isNotEmpty() }
            val annotationSnapshot =
                try {
                    facade.transactionAnnotationSnapshot(transactionId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            var annotationHistory: List<com.unifiedledger.application.TransactionAnnotationHistoryEntry>? = null
            var annotationHistoryError: String? = null
            try {
                annotationHistory = facade.transactionAnnotationHistory(transactionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                annotationHistoryError = DARK_ORIGINAL_AMOUNT_HISTORY_FAILED
            }
            val postedSettlementAmount =
                darkPostedSettlementAmount(
                    detail.legs.map { leg ->
                        DarkDetailLeg(accountName = leg.accountName, categoryName = leg.categoryName, amount = leg.amount)
                    },
                )
            // The original amount belongs strictly to the current immutable transaction version:
            // never present a snapshot whose current version lags the detail (or a stale reader's
            // older original amount) as this version's original amount.
            val originalAmountInfo =
                annotationSnapshot
                    ?.takeIf { it.currentVersionId == detail.currentVersionId }
                    ?.originalAmountInfo
            val originalAmountSummary =
                originalAmountInfo?.let { darkOriginalAmountSummary(it, postedSettlementAmount) }
            DarkTransactionDetailResult.Loaded(
                darkTransactionDetailData(
                    detail = detail,
                    canVoid = canVoid,
                    canEdit = canEdit,
                    editOrigin = editOrigin,
                    editCategoryOptions = editCategoryOptions,
                    editAccountOptions = editAccountOptions,
                    versionHistory = versionHistory,
                    versionHistoryError = versionHistoryError,
                    originalAmountInfo = originalAmountInfo,
                    originalAmountSummary = originalAmountSummary,
                    originalAmountHistory = darkOriginalAmountHistoryItems(annotationHistory),
                    originalAmountHistoryError = annotationHistoryError,
                ),
            )
        }
        TransactionDetailResult.NotFound ->
            DarkTransactionDetailResult.Unavailable(DARK_DETAIL_NOT_FOUND_MESSAGE)
        TransactionDetailResult.InvalidState ->
            DarkTransactionDetailResult.Unavailable(DARK_DETAIL_INVALID_MESSAGE)
        TransactionDetailResult.Unavailable ->
            DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
    }
}
