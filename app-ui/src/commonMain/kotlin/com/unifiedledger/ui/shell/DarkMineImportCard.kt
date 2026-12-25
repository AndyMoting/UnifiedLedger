package com.unifiedledger.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkImportCard(
    onLaunchTemplateDownload: () -> Unit = {},
    controller: DarkMineController,
    onLaunchPick: (ImportFormatId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    var rejectedExpanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "账单导入",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "选择账单格式后挑选文件；导入后先进入待确认，不会自动入账。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (controller.formats.isEmpty()) {
            Text(
                text = darkImportFormatsEmptyHint(controller.formatsLoaded),
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            DarkFormatChipRow(
                formats = controller.formats,
                selectedFormatId = controller.selectedFormatId,
                onSelect = controller::selectFormat,
            )
        }
        val selected = controller.selectedFormatId
        DarkPrimaryButton(
            text = if (controller.importing) "正在读取账单…" else "选择账单文件导入",
            enabled = !controller.importing && selected != null,
            onClick = { selected?.let(onLaunchPick) },
        )
        if (controller.importing) {
            DarkImportProgressCard(
                progress = controller.importProgress ?: DarkImportProgress(DarkImportParseStage.READING_FILE),
            )
        }
        if (controller.templateDownloadAvailable) {
            DarkSecondaryButton(
                text = if (controller.templateDownloadRunning) "正在准备导入模板…" else "获取导入模板",
                enabled = !controller.importing && !controller.templateDownloadRunning,
                onClick = onLaunchTemplateDownload,
            )
        }
        controller.templateDownloadMessage?.let { message ->
            Text(
                text = message,
                color = if (controller.templateDownloadIsError) colors.signal else colors.ink2,
                fontSize = 12.sp,
            )
        }
        controller.importMessage?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        controller.intakeSummaryLines.forEach { line ->
            Text(
                text = line,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        if (controller.intakeRejectedLines.isNotEmpty()) {
            DarkImportRejectedDisclosure(
                lines = controller.intakeRejectedLines,
                rejectedCount = controller.intakeRejectedCount,
                expanded = rejectedExpanded,
                onToggle = { rejectedExpanded = !rejectedExpanded },
            )
        }
    }
}

/**
 * Calm borderless 20.dp tonal card reporting the live staged parse progress of a large bill: the
 * `1/4`..`4/4` step readout, the Chinese stage label and a smoothly animated progress bar.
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
        LinearProgressIndicator(
            progress = { animatedFraction },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
            color = colors.accent,
            trackColor = colors.surface3,
        )
        val detail = formatDarkImportProgressDetail(progress)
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
    val processed = progress.processedCount?.takeIf { it >= 0 } ?: return null
    val total = progress.totalCount?.takeIf { it > 0 } ?: return "已处理 $processed 条"
    return "已处理 $processed/$total 条"
}

@Composable
internal fun DarkUnknownRecoveryCard(
    controller: DarkMineController,
    onRecheckAllUnknown: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val unknownCount =
        if (controller.batchUnknownItem != null) {
            1
        } else {
            (controller.unknownRequests.keys + controller.unknownRouteRequests.keys).toSet().size
        }
    val busy = controller.recheckingUnknown || controller.recheckBusyIds.isNotEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "有 $unknownCount 笔提交结果未确认，请先核对状态后再继续操作。",
            color = colors.signal,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkPrimaryButton(
            text = if (busy) "核对中…" else "核对状态",
            enabled = !busy,
            onClick = onRecheckAllUnknown,
        )
    }
}
