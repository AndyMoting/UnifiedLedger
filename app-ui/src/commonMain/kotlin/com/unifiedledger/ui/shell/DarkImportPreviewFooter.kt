package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth

@Composable
internal fun DarkImportPreviewFooter(
    controller: DarkMineController,
    selectedCount: Int,
    selectedVisibleCount: Int,
    visibleSelectableCount: Int,
    selectionIncompleteCount: Int,
    showFilterAndBatchControls: Boolean,
    completionFooter: Boolean,
    onConfirmBatch: () -> Unit,
    onOpenLedgerMonth: (YearMonth) -> Unit,
    onBack: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (controller.batchUnknownItem != null) {
            Text(
                text = "有 1 笔提交结果未确认，请先点「核对状态」确认。",
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        if (!controller.batchRunning && !completionFooter) {
            darkPreviewHiddenSelectedHint(
                selectedCount = selectedCount,
                visibleSelectedCount = selectedVisibleCount,
            )?.let { hiddenSelectedHint ->
                Text(
                    text = hiddenSelectedHint,
                    color = colors.amber,
                    fontSize = 12.sp,
                )
            }
            darkPreviewIncompleteSelectionHint(selectionIncompleteCount)?.let { incompleteHint ->
                Text(
                    text = incompleteHint,
                    color = colors.amber,
                    fontSize = 12.sp,
                )
            }
        }
        controller.previewNotice?.takeIf { showFilterAndBatchControls }?.let { notice ->
            DarkMineNotice(text = notice)
        }
        if (controller.batchRunning && controller.batchProgressTotal <= 0) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        }
        if (controller.batchRunning && controller.batchProgressTotal > 0) {
            LinearProgressIndicator(
                progress = {
                    (controller.batchProgressDone.toFloat() / controller.batchProgressTotal.toFloat()).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        }
        val footerAction =
            darkPreviewFooterAction(
                batchRunning = controller.batchRunning,
                previewLoading = controller.previewLoading,
                batchUnknownPending = controller.batchUnknownItem != null,
                selectedCount = selectedCount,
                visibleSelectableCount = visibleSelectableCount,
                batchConfirmed = controller.batchSummary?.confirmed ?: 0,
                latestConfirmedMonth = controller.batchLatestConfirmedMonth,
                batchProgressDone = controller.batchProgressDone,
                batchProgressTotal = controller.batchProgressTotal,
                selectedIncompleteCount = selectionIncompleteCount,
            )
        DarkPrimaryButton(
            text = footerAction.text,
            enabled = footerAction.enabled,
            onClick = {
                if (footerAction.completion) {
                    val month = footerAction.openMonth
                    if (month != null) onOpenLedgerMonth(month) else onBack()
                } else {
                    onConfirmBatch()
                }
            },
        )
    }
}
