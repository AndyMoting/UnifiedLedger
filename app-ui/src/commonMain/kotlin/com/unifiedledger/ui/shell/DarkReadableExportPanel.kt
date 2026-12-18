package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.READABLE_EXPORT_CONSISTENCY_NOTE
import com.unifiedledger.ui.READABLE_EXPORT_PURPOSE_NOTE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkReadableExportPanel(
    controller: DarkReadableExportController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkReadableExportTopBar(
            canLeave = !controller.running,
            onBack = onBack,
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DarkReadableExportNotes()
            if (controller.running) {
                Text(
                    text = controller.progressText,
                    color = colors.ink2,
                    fontSize = 13.sp,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            val outcomeText = controller.outcomeText
            if (outcomeText != null) {
                Text(
                    text = outcomeText,
                    color = if (controller.outcomeIsError) colors.signal else colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier.semantics {
                            liveRegion = LiveRegionMode.Assertive
                            contentDescription = outcomeText
                        },
                )
            }
            DarkPrimaryButton(
                text = "开始导出",
                enabled = controller.startEnabled,
                onClick = { controller.start(scope) },
            )
            DarkSecondaryButton(
                text = "取消导出",
                enabled = controller.cancelEnabled,
                onClick = controller::requestCancel,
            )
        }
    }
}

@Composable
private fun DarkReadableExportTopBar(
    canLeave: Boolean,
    onBack: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "‹ 返回",
            color = if (canLeave) colors.accentText else colors.faint,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = canLeave, role = Role.Button, onClick = onBack)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = "导出账目",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkReadableExportNotes() {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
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
            text = READABLE_EXPORT_PURPOSE_NOTE,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = READABLE_EXPORT_CONSISTENCY_NOTE,
            color = colors.muted,
            fontSize = 12.sp,
        )
    }
}
