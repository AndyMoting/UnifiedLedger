package com.unifiedledger.ui.shell

/**
 * The four calm, user-facing stages of one bill intake run. Every stage is 1-based so the intake
 * card can render a truthful `1/4`..`4/4` progress readout for large statements without exposing
 * parser internals.
 */
enum class DarkImportParseStage(
    val label: String,
    val stepIndex: Int,
    val totalSteps: Int,
) {
    READING_FILE("读取账单文件", 1, 4),
    PARSING_ROWS("解析账单明细", 2, 4),
    MATCHING_DUPLICATES("匹配去重与状态", 3, 4),
    PREPARING_PREVIEW("准备导入预览", 4, 4),
}

/**
 * One live intake progress snapshot. [processedCount] / [totalCount] are optional because several
 * stages (file read, preview preparation) are indeterminate; when both counts are present the row
 * count is appended to the formatted text.
 */
data class DarkImportProgress(
    val stage: DarkImportParseStage,
    val processedCount: Int? = null,
    val totalCount: Int? = null,
) {
    /** Visual-only `0f..1f` bar fraction; never used for any money arithmetic. */
    val fraction: Float
        get() = stage.stepIndex.toFloat() / stage.totalSteps.toFloat()

    /** The compact `step/total` readout, e.g. `2/4`. */
    val stepText: String
        get() = "${stage.stepIndex}/${stage.totalSteps}"
}

/**
 * Formats one progress snapshot as a single calm line, e.g. `2/4 解析账单明细` or
 * `2/4 解析账单明细（120/500）`. Pure so the intake card copy is asserted without Compose.
 */
fun formatDarkImportProgressText(progress: DarkImportProgress): String {
    val stage = progress.stage
    val base = "${stage.stepIndex}/${stage.totalSteps} ${stage.label}"
    val total = progress.totalCount?.takeIf { it > 0 }
    val processed = progress.processedCount?.takeIf { it > 0 || (it == 0 && total != null) }
    return when {
        processed != null && total != null -> "$base（$processed/$total）"
        processed != null -> "$base（已处理 $processed 条）"
        total != null -> "$base（共 $total 条）"
        else -> base
    }
}
