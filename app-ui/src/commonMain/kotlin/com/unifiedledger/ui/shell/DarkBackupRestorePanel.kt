package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_LABEL
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_WARNING
import com.unifiedledger.ui.RESTORE_REPLACE_WARNING
import com.unifiedledger.ui.backupExportRestoreEntryLabel
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkBackupRestoreEntryCard(
    backupAvailable: Boolean,
    restoreAvailable: Boolean,
    onOpen: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val available = backupAvailable || restoreAvailable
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
            text = "备份与恢复",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text =
                if (available) {
                    "导出加密备份文件，或从加密备份预检并替换恢复账本。"
                } else {
                    "当前版本暂未开放加密备份与恢复。"
                },
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = if (available) "备份与恢复" else "备份与恢复（暂未开放）",
            enabled = available,
            onClick = onOpen,
        )
    }
}

@Composable
internal fun DarkBackupRestorePanel(
    controller: DarkBackupRestoreController,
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
        DarkBackupRestoreTopBar(
            canLeave = !controller.isBusy && !controller.isTerminal,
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
            controller.interruptionNotice?.let { notice ->
                DarkBackupOutcomeBanner(
                    text = notice,
                    isError = false,
                )
            }
            DarkBackupExportCard(
                controller = controller,
                onStartExport = { controller.startExport(scope) },
                onCancelExport = controller::requestCancelExport,
            )
            DarkBackupRestoreSectionCard(
                controller = controller,
                onStartPreflight = { controller.startPreflight(scope) },
                onConfirmRestore = { controller.confirmRestore(scope) },
            )
        }
    }
}

@Composable
private fun DarkBackupRestoreTopBar(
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
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = canLeave, role = Role.Button, onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = "备份与恢复",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkBackupExportCard(
    controller: DarkBackupRestoreController,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
) {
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "加密备份",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = BACKUP_EXPORT_PASSWORD_WARNING,
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (!controller.backupAvailable) {
            Text(
                text = "当前版本暂未开放加密备份。",
                color = colors.muted,
                fontSize = 12.sp,
            )
            return
        }
        DarkPasswordField(
            label = BACKUP_EXPORT_PASSWORD_LABEL,
            value = controller.exportPassword,
            enabled = !controller.isBusy,
            onValueChange = controller::updateExportPassword,
        )
        if (controller.exportRunning) {
            Text(
                text = if (controller.exportCancelRequested) "正在取消备份…" else "正在加密并保存备份…",
                color = colors.ink2,
                fontSize = 13.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        controller.exportOutcomeText?.let { text ->
            DarkBackupOutcomeBanner(
                text = text,
                isError = controller.exportOutcomeIsError,
            )
        }
        DarkPrimaryButton(
            text = if (controller.exportRunning) "正在备份…" else "选择位置并导出备份",
            enabled = controller.exportConfirmEnabled,
            onClick = onStartExport,
        )
        if (controller.exportRunning) {
            DarkSecondaryButton(
                text = "取消备份",
                enabled = controller.exportCancelEnabled,
                onClick = onCancelExport,
            )
        }
    }
}

@Composable
private fun DarkBackupRestoreSectionCard(
    controller: DarkBackupRestoreController,
    onStartPreflight: () -> Unit,
    onConfirmRestore: () -> Unit,
) {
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = backupExportRestoreEntryLabel(controller.restoreAvailable),
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = RESTORE_REPLACE_WARNING,
            color = colors.signal,
            fontSize = 12.sp,
        )
        if (!controller.restoreAvailable) {
            Text(
                text = "当前版本暂未开放恢复备份。",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        controller.guardMessage?.let { message ->
            DarkBackupOutcomeBanner(
                text = message,
                isError = true,
            )
        }
        if (controller.restoreAvailable) {
            DarkPasswordField(
                label = BACKUP_EXPORT_PASSWORD_LABEL,
                value = controller.restorePassword,
                enabled = !controller.isBusy,
                onValueChange = controller::updateRestorePassword,
            )
        }
        if (controller.preflightRunning) {
            Text(
                text = "正在解密并校验备份文件…",
                color = colors.ink2,
                fontSize = 13.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (controller.confirmRunning) {
            Text(
                text = "正在切换并验证新账本，请勿退出…",
                color = colors.ink2,
                fontSize = 13.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        controller.preflightOutcomeText?.let { text ->
            DarkBackupOutcomeBanner(
                text = text,
                isError = controller.preflightOutcomeIsError,
            )
        }
        if (controller.restoreAvailable) {
            DarkSecondaryButton(
                text = if (controller.preflightRunning) "正在预检…" else "选择备份文件并预检",
                enabled = controller.preflightConfirmEnabled,
                onClick = onStartPreflight,
            )
            if (controller.previewLines.isNotEmpty()) {
                DarkRestorePreviewBox(lines = controller.previewLines)
                DarkDestructiveButton(
                    text = if (controller.confirmRunning) "正在恢复…" else "确认替换当前账本",
                    enabled = controller.switchConfirmEnabled,
                    onClick = onConfirmRestore,
                )
            }
        }
        controller.switchOutcomeText?.let { text ->
            DarkBackupOutcomeBanner(
                text = text,
                isError = controller.switchOutcomeIsError,
            )
        }
    }
}

@Composable
private fun DarkRestorePreviewBox(lines: List<String>) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.signalSoft)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        lines.forEach { line ->
            Text(
                text = line,
                color = colors.ink,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkBackupOutcomeBanner(
    text: String,
    isError: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = if (isError) colors.signal else colors.ink2,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier =
            Modifier.semantics {
                liveRegion = LiveRegionMode.Assertive
                contentDescription = text
            },
    )
}

@Composable
private fun DarkPasswordField(
    label: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val textStyles = DarkLedgerTheme.textStyles
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = colors.ink2,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "输入至少 8 位密码",
                    color = colors.faint,
                    fontSize = 14.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                textStyle = textStyles.bodyMedium.copy(color = if (enabled) colors.ink else colors.muted),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** B-01: the non-back-able terminal page for a failed restore close/rollback. */
@Composable
internal fun DarkRestoreTerminalScreen(
    terminal: DarkRestoreTerminalState,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = darkRestoreTerminalTitle(terminal),
            color = colors.signal,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = darkRestoreTerminalMessage(terminal),
            color = colors.ink,
            fontSize = 14.sp,
            modifier =
                Modifier.semantics {
                    liveRegion = LiveRegionMode.Assertive
                },
        )
        Spacer(Modifier.height(24.dp))
        DarkSecondaryButton(
            text = "退出",
            enabled = true,
            onClick = onExit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DarkDestructiveButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(if (enabled) colors.signal else colors.surface3)
                .border(1.dp, if (enabled) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentOn else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
