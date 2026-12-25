package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportDecisionDraft

internal const val DARK_IMPORT_BATCH_CHUNK_SIZE = 20

internal sealed interface ResumeBatchRebuildOutcome {
    data class Ready(
        val items: List<ImportBatchItem>,
    ) : ResumeBatchRebuildOutcome

    data class Reject(
        val message: String,
    ) : ResumeBatchRebuildOutcome
}

internal data class PreparedDarkBatch(
    val items: List<ImportBatchItem>,
    val rowsResult: ImportReviewRowsResult,
    val drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    val confirmedAt: String,
    val routeCreatedAt: String,
)

internal sealed interface PreparedBatchOutcome {
    data class Ready(
        val batch: PreparedDarkBatch,
    ) : PreparedBatchOutcome

    data class Immediate(
        val result: DarkImportBatchResult,
    ) : PreparedBatchOutcome
}

internal sealed interface ChunkLeaseResult {
    data class Done(
        val outcome: ChunkDispatchOutcome,
    ) : ChunkLeaseResult

    data class Failed(
        val message: String,
    ) : ChunkLeaseResult
}

internal data class ChunkDispatchOutcome(
    val outcomes: List<DarkImportBatchOutcome>,
    val remaining: List<ImportBatchItem>,
    val pausedUnknownItem: ImportBatchItem?,
)
