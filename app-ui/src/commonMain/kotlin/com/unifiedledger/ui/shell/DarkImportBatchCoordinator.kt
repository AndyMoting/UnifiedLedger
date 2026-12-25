package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.LedgerLeaseScope

internal suspend fun darkImportConfirmBatch(
    leaseScope: LedgerLeaseScope,
    tracker: DarkImportRequestTracker,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    onWriteSuccess: () -> Unit,
    sessionInputRef: String,
    formatId: String,
    candidateIds: Set<ImportCandidateId>,
    decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
    existingItems: List<ImportBatchItem>?,
    confirmedAt: String?,
    userEditedCategoryCandidateIds: Set<ImportCandidateId>,
    fallbackCategoryIds: Set<CategoryId>,
    onProgress: (done: Int, total: Int) -> Unit,
): DarkImportBatchResult {
    val prepared =
        darkRunIoLease(
            leaseScope = leaseScope,
            notReady = { PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)) },
            failed = { PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)) },
        ) { facade ->
            darkPrepareBatchInLease(
                facade = facade,
                tracker = tracker,
                sessionInputRef = sessionInputRef,
                formatId = formatId,
                candidateIds = candidateIds,
                decisions = decisions,
                existingItems = existingItems,
                confirmedAt = confirmedAt,
                userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                fallbackCategoryIds = fallbackCategoryIds,
            )
        }
    val batch =
        when (prepared) {
            is PreparedBatchOutcome.Immediate -> return prepared.result
            is PreparedBatchOutcome.Ready -> prepared.batch
        }
    return darkImportDispatchPreparedBatch(leaseScope, candidateDetailBoundary, onWriteSuccess, batch, onProgress)
}

private suspend fun darkImportDispatchPreparedBatch(
    leaseScope: LedgerLeaseScope,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    onWriteSuccess: () -> Unit,
    batch: PreparedDarkBatch,
    onProgress: (done: Int, total: Int) -> Unit,
): DarkImportBatchResult {
    val totalCount = batch.items.size
    val chunks = batch.items.chunked(DARK_IMPORT_BATCH_CHUNK_SIZE)
    val allOutcomes = mutableListOf<DarkImportBatchOutcome>()
    val accumulatedRemaining = mutableListOf<ImportBatchItem>()
    for ((chunkIndex, chunk) in chunks.withIndex()) {
        val chunkResult =
            darkRunIoLease(
                leaseScope = leaseScope,
                notReady = { ChunkLeaseResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE) },
                failed = { ChunkLeaseResult.Failed(DARK_IMPORT_CONFIRM_FAILED_MESSAGE) },
            ) { facade ->
                ChunkLeaseResult.Done(darkDispatchBatchChunkInLease(facade, candidateDetailBoundary, batch, chunk))
            }
        val outcome =
            when (chunkResult) {
                is ChunkLeaseResult.Failed -> {
                    if (allOutcomes.isEmpty()) {
                        return DarkImportBatchResult.Unavailable(chunkResult.message)
                    }
                    val remaining =
                        buildList {
                            addAll(accumulatedRemaining)
                            for (nextIndex in chunkIndex until chunks.size) {
                                addAll(chunks[nextIndex])
                            }
                        }
                    val confirmedCount = allOutcomes.count { it.outcome is ImportBatchItemOutcome.Confirmed }
                    val rejectedCount =
                        allOutcomes.count {
                            it.outcome is ImportBatchItemOutcome.Rejected ||
                                it.outcome is ImportBatchItemOutcome.CheckConflict
                        }
                    val skippedCount = allOutcomes.count { it.outcome is ImportBatchItemOutcome.Skipped }
                    val unknownCount = allOutcomes.count { it.outcome == ImportBatchItemOutcome.Unknown }
                    val counts =
                        buildList {
                            add("已入账 $confirmedCount 笔")
                            if (rejectedCount > 0) add("未入账 $rejectedCount 笔")
                            if (skippedCount > 0) add("跳过 $skippedCount 笔")
                            if (unknownCount > 0) add("未知 $unknownCount 笔")
                            add("剩余 ${remaining.size} 笔待处理")
                        }.joinToString("，")
                    darkNotifyBatchWriteSuccess(onWriteSuccess, allOutcomes)
                    return DarkImportBatchResult.PartialFailure(
                        results = allOutcomes,
                        remainingItems = remaining,
                        confirmedAt = batch.confirmedAt,
                        message = "${chunkResult.message}，$counts",
                    )
                }
                is ChunkLeaseResult.Done -> chunkResult.outcome
            }
        allOutcomes += outcome.outcomes
        if (outcome.pausedUnknownItem != null) {
            val remaining =
                buildList {
                    addAll(outcome.remaining)
                    for (nextIndex in (chunkIndex + 1) until chunks.size) {
                        addAll(chunks[nextIndex])
                    }
                }
            onProgress(allOutcomes.size, totalCount)
            darkNotifyBatchWriteSuccess(onWriteSuccess, allOutcomes)
            return DarkImportBatchResult.PausedAtUnknown(
                results = allOutcomes,
                unknownItem = outcome.pausedUnknownItem,
                remainingItems = remaining,
                confirmedAt = batch.confirmedAt,
                message = DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE,
            )
        }
        accumulatedRemaining += outcome.remaining
        onProgress(allOutcomes.size, totalCount)
    }
    darkNotifyBatchWriteSuccess(onWriteSuccess, allOutcomes)
    return DarkImportBatchResult.Completed(
        results = allOutcomes,
        remainingItems = accumulatedRemaining,
        confirmedAt = batch.confirmedAt,
    )
}

private fun darkNotifyBatchWriteSuccess(
    onWriteSuccess: () -> Unit,
    outcomes: List<DarkImportBatchOutcome>,
) {
    if (outcomes.any { it.outcome is ImportBatchItemOutcome.Confirmed }) {
        onWriteSuccess()
    }
}
