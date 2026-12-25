package com.unifiedledger.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.delay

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

/**
 * Calm borderless 20.dp tonal card reporting the live staged parse progress of a large bill: the
 * `1/4`..`4/4` step readout, the Chinese stage label and a smoothly animated progress bar. While a
 * stage has no per-row count (the synchronous parse of a large bill), the bar switches to an
 * indeterminate sweep and an elapsed-seconds ticker keeps the card visibly alive instead of a dead
 * frozen 50% bar.
 */
@Composable
internal fun DarkImportProgressCard(progress: DarkImportProgress) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val animatedFraction by
        animateFloatAsState(
            targetValue = progress.fraction.coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 220),
            label = "dark-import-progress",
        )
    val indeterminate = progress.processedCount == null
    val showElapsed = indeterminate && progress.stage == DarkImportParseStage.PARSING_ROWS
    var elapsedSeconds by remember(progress.stage) { mutableStateOf(0) }
    LaunchedEffect(progress.stage, showElapsed) {
        if (!showElapsed) return@LaunchedEffect
        elapsedSeconds = 0
        while (true) {
            delay(1_000)
            elapsedSeconds += 1
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = progress.stage.label,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = progress.stepText,
                color = colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            )
        }
        if (indeterminate) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        } else {
            LinearProgressIndicator(
                progress = { animatedFraction },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        }
        val detail =
            formatDarkImportProgressDetail(progress)
                ?: if (showElapsed) {
                    "正在解析与去重（已用 ${elapsedSeconds}s）…"
                } else {
                    null
                }
        if (detail != null) {
            Text(
                text = detail,
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
    }
}

private fun formatDarkImportProgressDetail(progress: DarkImportProgress): String? {
    val processed = progress.processedCount?.takeIf { it >= 0 }
    val total = progress.totalCount?.takeIf { it > 0 }
    return when {
        processed != null && total != null -> "已处理 $processed/$total 条"
        processed != null -> "已处理 $processed 条"
        total != null -> "共 $total 条"
        else -> null
    }
}
