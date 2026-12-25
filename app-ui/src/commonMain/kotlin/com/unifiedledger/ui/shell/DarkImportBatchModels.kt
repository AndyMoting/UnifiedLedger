package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome

data class DarkImportBatchSummary(
    val confirmed: Int,
    val skipped: Int,
    val rejected: Int,
    val unknown: Int,
) {
    val text: String get() = "已入账 $confirmed · 跳过 $skipped · 拒绝 $rejected · 未知 $unknown"
}

data class DarkImportBatchOutcome(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome,
)

internal fun darkImportBatchSummary(results: List<DarkImportBatchOutcome>): DarkImportBatchSummary {
    var confirmed = 0
    var skipped = 0
    var rejected = 0
    var unknown = 0
    for (result in results) {
        when (result.outcome) {
            is ImportBatchItemOutcome.Confirmed -> confirmed += 1
            is ImportBatchItemOutcome.Skipped -> skipped += 1
            is ImportBatchItemOutcome.Rejected,
            is ImportBatchItemOutcome.CheckConflict,
            -> rejected += 1
            ImportBatchItemOutcome.Unknown -> unknown += 1
        }
    }
    return DarkImportBatchSummary(confirmed, skipped, rejected, unknown)
}

sealed interface DarkImportBatchResult {
    data class Completed(
        val results: List<DarkImportBatchOutcome>,
        val remainingItems: List<ImportBatchItem>,
        val confirmedAt: String,
    ) : DarkImportBatchResult

    data class PausedAtUnknown(
        val results: List<DarkImportBatchOutcome>,
        val unknownItem: ImportBatchItem,
        val remainingItems: List<ImportBatchItem>,
        val confirmedAt: String,
        val message: String,
    ) : DarkImportBatchResult

    data class PartialFailure(
        val results: List<DarkImportBatchOutcome>,
        val remainingItems: List<ImportBatchItem>,
        val confirmedAt: String,
        val message: String,
    ) : DarkImportBatchResult

    data class Unavailable(
        val message: String,
    ) : DarkImportBatchResult
}

sealed interface DarkImportUnknownCheckResult {
    data class Confirmed(
        val receipt: ImportReceipt,
    ) : DarkImportUnknownCheckResult

    data class Conflict(
        val code: String,
    ) : DarkImportUnknownCheckResult

    data class StillUnknown(
        val message: String,
    ) : DarkImportUnknownCheckResult
}
