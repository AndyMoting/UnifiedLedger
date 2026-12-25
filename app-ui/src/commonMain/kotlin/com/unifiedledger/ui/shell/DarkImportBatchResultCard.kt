package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.importBatchOutcomeReasonText
import com.unifiedledger.ui.importCandidateReadableTitle
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth

@Composable
internal fun DarkImportBatchResultCard(
    controller: DarkMineController,
    summary: DarkImportBatchSummary,
    showOpenLedgerAction: Boolean,
    onRecheckUnknown: () -> Unit,
    onContinueRemaining: () -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "本次导入结果",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = summary.text,
            color = colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        controller.batchResults
            .filter { it.outcome !is ImportBatchItemOutcome.Confirmed }
            .forEach { entry ->
                val reason =
                    when (val outcome = entry.outcome) {
                        is ImportBatchItemOutcome.Skipped -> "已跳过：${importBatchOutcomeReasonText(outcome.code)}"
                        is ImportBatchItemOutcome.Rejected -> "未入账：${importBatchOutcomeReasonText(outcome.code)}"
                        is ImportBatchItemOutcome.CheckConflict -> "核对冲突：${importBatchOutcomeReasonText(outcome.code)}"
                        ImportBatchItemOutcome.Unknown -> "结果未确认，请核对"
                        is ImportBatchItemOutcome.Confirmed -> ""
                    }
                val title =
                    entry.item.candidateId.let { id ->
                        controller.pendingItems.firstOrNull { it.candidateId == id }?.let { item ->
                            item.summaryText?.takeIf { it.isNotBlank() } ?: importCandidateReadableTitle(item.row)
                        } ?: "一笔明细"
                    }
                Text(
                    text = "$title · $reason",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        if (controller.batchUnknownItem != null) {
            DarkPrimaryButton(
                text = if (controller.recheckingUnknown) "核对中…" else "核对状态",
                enabled = !controller.recheckingUnknown,
                onClick = onRecheckUnknown,
            )
        } else if (controller.canContinueRemaining) {
            DarkPrimaryButton(
                text = "继续剩余项（${controller.pendingBatchItems.size} 笔）",
                enabled = !controller.batchRunning,
                onClick = onContinueRemaining,
            )
        }
        val latestConfirmedMonth = controller.batchLatestConfirmedMonth
        if (showOpenLedgerAction && latestConfirmedMonth != null) {
            DarkSecondaryButton(
                text = "查看账本（${latestConfirmedMonth.year}年${latestConfirmedMonth.month.ordinal + 1}月）",
                enabled = true,
                onClick = { onOpenLedgerMonth(latestConfirmedMonth) },
            )
        }
    }
}
