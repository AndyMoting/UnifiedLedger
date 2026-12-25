package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome

/** Batch outcome application for [DarkMineController]. */
internal class DarkMineBatchResults(
    private val state: DarkMineCoordinatorState,
) {
    fun applyBatchResult(
        result: DarkImportBatchResult,
        append: Boolean,
    ) {
        with(state) {
            when (result) {
                is DarkImportBatchResult.Completed -> {
                    applyBatchOutcomes(
                        outcomes = result.results,
                        remainingItems = result.remainingItems,
                        confirmedAt = result.confirmedAt,
                        unknownItem = null,
                        message = null,
                        append = append,
                    )
                }
                is DarkImportBatchResult.PausedAtUnknown -> {
                    applyBatchOutcomes(
                        outcomes = result.results,
                        remainingItems = result.remainingItems,
                        confirmedAt = result.confirmedAt,
                        unknownItem = result.unknownItem,
                        message = result.message,
                        append = append,
                    )
                }
                is DarkImportBatchResult.PartialFailure -> {
                    applyBatchOutcomes(
                        outcomes = result.results,
                        remainingItems = result.remainingItems,
                        confirmedAt = result.confirmedAt,
                        unknownItem = null,
                        message = result.message,
                        append = append,
                    )
                }
                is DarkImportBatchResult.Unavailable -> {
                    batchMessage = result.message
                    batchCompletionVersion += 1
                }
            }
        }
    }

    private fun applyBatchOutcomes(
        outcomes: List<DarkImportBatchOutcome>,
        remainingItems: List<ImportBatchItem>,
        confirmedAt: String,
        unknownItem: ImportBatchItem?,
        message: String?,
        append: Boolean,
    ) {
        with(state) {
            val rowsById = pendingItems.associate { it.candidateId to it.row }
            val confirmedOutcomes = outcomes.filter { it.outcome is ImportBatchItemOutcome.Confirmed }
            confirmedOutcomes.forEach { outcome ->
                val month = rowsById[outcome.item.candidateId]?.let { darkShanghaiYearMonthOf(it.occurredAt) }
                if (month != null) confirmedMonths[outcome.item.candidateId] = month
            }
            val confirmedIds = confirmedOutcomes.map { it.item.candidateId }.toSet()
            val merged = if (append) mergeBatchResults(batchResults, outcomes) else outcomes
            batchResults = merged
            batchConfirmedAt = confirmedAt
            batchUnknownItem = unknownItem
            pendingBatchItems = remainingItems
            if (message != null) batchMessage = message
            // Only confirmed items leave the selection/list: skipped or rejected rows stay selected with
            // their reason so the user can fix and retry instead of seeing 「导入 0 笔」.
            selectedCandidateIds = selectedCandidateIds - confirmedIds
            confirmedIds.forEach { candidateId ->
                previewSelectionOverrides = previewSelectionOverrides - candidateId
                selectionEditVersions.remove(candidateId)
                selectionPersistLocks.remove(candidateId)
                selectionDirtyCandidateIds = selectionDirtyCandidateIds - candidateId
                draftEditVersions.remove(candidateId)
                draftPersistLocks.remove(candidateId)
                draftDirtyCandidateIds = draftDirtyCandidateIds - candidateId
            }
            pendingItems = pendingItems.filterNot { it.candidateId in confirmedIds }
            batchLatestConfirmedMonth =
                merged
                    .filter { it.outcome is ImportBatchItemOutcome.Confirmed }
                    .mapNotNull { confirmedMonths[it.item.candidateId] }
                    .maxOrNull()
            if (confirmedOutcomes.isNotEmpty()) {
                val latestMonth = confirmedOutcomes.mapNotNull { confirmedMonths[it.item.candidateId] }.maxOrNull()
                onConfirmSuccess(latestMonth)
            }
            syncBatchPreviewNotice(merged)
            batchCompletionVersion += 1
        }
    }

    fun syncBatchPreviewNotice(results: List<DarkImportBatchOutcome>) {
        with(state) {
            val summary = darkImportBatchSummary(results)
            previewNotice =
                if (
                    results.isNotEmpty() &&
                    (summary.skipped > 0 || summary.rejected > 0 || summary.unknown > 0)
                ) {
                    summary.text
                } else {
                    null
                }
        }
    }

    private fun mergeBatchResults(
        existing: List<DarkImportBatchOutcome>,
        incoming: List<DarkImportBatchOutcome>,
    ): List<DarkImportBatchOutcome> {
        val merged = LinkedHashMap<ImportCandidateId, DarkImportBatchOutcome>()
        existing.forEach { entry -> merged[entry.item.candidateId] = entry }
        incoming.forEach { entry -> merged[entry.item.candidateId] = entry }
        return merged.values.toList()
    }
}
