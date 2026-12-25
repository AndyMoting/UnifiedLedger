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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.ui.importSessionDetailLines
import com.unifiedledger.ui.importSessionListItemLines
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val SESSION_CARD_RADIUS = RoundedCornerShape(16.dp)

@Composable
internal fun DarkImportSessionPanel(
    controller: DarkImportSessionController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    var confirmInputRef by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(controller) {
        if (!controller.listLoaded && !controller.listLoading) controller.loadFirstPage()
    }
    val selectedInputRef = controller.selectedInputRef
    LaunchedEffect(selectedInputRef) {
        if (confirmInputRef != selectedInputRef) confirmInputRef = null
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DarkBackButton(onClick = { if (controller.canDismiss) onBack() })
            Text(
                text = "导入记录",
                color = colors.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = DARK_IMPORT_SESSION_UNDO_APPEND_ONLY_NOTE,
                color = colors.muted,
                fontSize = 12.sp,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(SESSION_CARD_RADIUS)
                        .background(colors.surface)
                        .padding(12.dp),
            )
            if (controller.undoRecoveryVisible) {
                DarkImportSessionUndoRecoveryBanner(
                    controller = controller,
                    onRecheckUndo = { controller.recheckUndo(scope) },
                )
            }
            DarkImportSessionListCard(
                controller = controller,
                onRefresh = { controller.refresh(scope) },
                onLoadMore = { controller.loadMore(scope) },
                onOpenSession = { inputRef -> controller.openSession(inputRef, scope) },
            )
            if (selectedInputRef != null) {
                DarkImportSessionDetailCard(
                    controller = controller,
                    onRetryDetail = { controller.openSession(selectedInputRef, scope) },
                    onRepreview = { controller.repreviewUndo(scope) },
                    onRequestUndo = { confirmInputRef = selectedInputRef },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    val pendingConfirm = confirmInputRef
    if (pendingConfirm != null && pendingConfirm == selectedInputRef && controller.canConfirmUndo) {
        DarkImportSessionUndoConfirmDialog(
            memberCount = controller.undoMemberCount ?: 0,
            onConfirm = {
                confirmInputRef = null
                controller.confirmUndo(scope)
            },
            onDismiss = { confirmInputRef = null },
        )
    }
}

@Composable
private fun DarkImportSessionListCard(
    controller: DarkImportSessionController,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenSession: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(SESSION_CARD_RADIUS)
                .background(colors.surface)
                .border(1.dp, colors.line2, SESSION_CARD_RADIUS)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "历史导入",
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            val refreshEnabled = !controller.listLoading && !controller.isBusy
            Text(
                text = if (controller.listLoading) "读取中…" else "刷新",
                color = if (refreshEnabled) colors.accentText else colors.faint,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = refreshEnabled, role = Role.Button, onClick = onRefresh)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        if (controller.listLoading && controller.sessions.isEmpty()) {
            Text(
                text = DARK_IMPORT_SESSION_LOADING_MESSAGE,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        controller.listMessage?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (controller.sessions.isEmpty() && !controller.listLoading) {
                DarkSecondaryButton(text = "重试", enabled = true, onClick = onRefresh)
            }
        }
        if (controller.listLoaded && controller.sessions.isEmpty() && controller.listMessage == null && !controller.listLoading) {
            Text(
                text = DARK_IMPORT_SESSION_EMPTY_MESSAGE,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        controller.sessions.forEach { item ->
            val selected = item.inputRef == controller.selectedInputRef
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (selected) colors.accent else colors.line2, RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = { onOpenSession(item.inputRef) })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                importSessionListItemLines(item).forEachIndexed { index, line ->
                    Text(
                        text = line,
                        color = if (index == 0) colors.ink else colors.muted,
                        fontSize = if (index == 0) 13.sp else 12.sp,
                        fontWeight = if (index == 0) FontWeight.Medium else FontWeight.Normal,
                    )
                }
                if (selected) {
                    Text(
                        text = "已打开",
                        color = colors.accentText,
                        fontSize = 11.sp,
                    )
                }
            }
        }
        if (controller.nextAfterInputRef != null) {
            DarkSecondaryButton(
                text = if (controller.listLoadingMore) "正在加载更多…" else "加载更多",
                enabled = !controller.listLoadingMore && !controller.listLoading && !controller.isBusy,
                onClick = onLoadMore,
            )
        }
    }
}

@Composable
private fun DarkImportSessionDetailCard(
    controller: DarkImportSessionController,
    onRetryDetail: () -> Unit,
    onRepreview: () -> Unit,
    onRequestUndo: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(SESSION_CARD_RADIUS)
                .background(colors.surface)
                .border(1.dp, colors.line2, SESSION_CARD_RADIUS)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "导入详情",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (controller.detailLoading) {
            Text(text = DARK_IMPORT_SESSION_DETAIL_LOADING_MESSAGE, color = colors.muted, fontSize = 12.sp)
        }
        controller.detailMessage?.let { message ->
            Text(text = message, color = colors.signal, fontSize = 12.sp)
            DarkSecondaryButton(text = "重试", enabled = !controller.isBusy, onClick = onRetryDetail)
        }
        if (controller.detailAbsent) {
            Text(text = DARK_IMPORT_SESSION_DETAIL_ABSENT_MESSAGE, color = colors.muted, fontSize = 12.sp)
        }
        val detail = controller.detail
        if (detail != null) {
            importSessionDetailLines(detail).forEachIndexed { index, line ->
                Text(
                    text = line,
                    color = if (index == 0) colors.ink else colors.muted,
                    fontSize = if (index == 0) 13.sp else 12.sp,
                    fontWeight = if (index == 0) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
        if (detail is ImportSessionDetail.Recorded) {
            DarkImportSessionUndoArea(
                controller = controller,
                onRepreview = onRepreview,
                onRequestUndo = onRequestUndo,
            )
        } else {
            controller.withheldNotice?.let { line ->
                Text(text = line, color = colors.muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DarkImportSessionUndoArea(
    controller: DarkImportSessionController,
    onRepreview: () -> Unit,
    onRequestUndo: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "整批撤销",
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        when (val preview = controller.undoPreview) {
            is ImportSessionUndoPreviewResult.Available -> {
                Text(
                    text = "本次导入共 ${preview.members.size} 条已入账交易",
                    color = colors.ink2,
                    fontSize = 13.sp,
                )
                preview.members.take(20).forEach { member ->
                    Text(
                        text = "· 账目 ${member.transactionId}",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                if (preview.members.size > 20) {
                    Text(
                        text = "…其余 ${preview.members.size - 20} 条已入账交易",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                if (preview.blocks.isNotEmpty()) {
                    Text(
                        text = "有几笔关联记录拦着，暂时不能整批撤销：",
                        color = colors.signal,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    controller.undoBlockLines().forEach { line ->
                        Text(
                            text = "· $line",
                            color = colors.signal,
                            fontSize = 12.sp,
                        )
                    }
                } else if (preview.members.isEmpty()) {
                    Text(
                        text = "本次导入没有可撤销的正式账目。",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(
                        text = "校验通过：整批作废这 ${preview.members.size} 条账目后不可逐条撤回。",
                        color = colors.ink2,
                        fontSize = 12.sp,
                    )
                }
            }

            ImportSessionUndoPreviewResult.NothingToUndo -> {
                Text(text = "本次导入没有可撤销的正式账目。", color = colors.muted, fontSize = 12.sp)
            }

            is ImportSessionUndoPreviewResult.SessionNotFound -> {
                Text(text = "当前账本里找不到这批导入记录，没法撤销。", color = colors.muted, fontSize = 12.sp)
            }

            null -> {
                Text(
                    text =
                        if (controller.undoPreviewUnavailable) {
                            controller.undoMessage ?: DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE
                        } else {
                            DARK_IMPORT_SESSION_UNDO_PREVIEW_LOADING_MESSAGE
                        },
                    color = if (controller.undoPreviewUnavailable) colors.signal else colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        when (controller.undoPhase) {
            DarkImportSessionUndoPhase.READY -> {
                controller.undoMessage?.let { message ->
                    Text(text = message, color = colors.signal, fontSize = 12.sp)
                }
                if (controller.canConfirmUndo) {
                    DarkDangerButton(
                        text = "撤销整批导入",
                        enabled = controller.canConfirmUndo,
                        onClick = onRequestUndo,
                    )
                }
            }

            DarkImportSessionUndoPhase.BLOCKED,
            DarkImportSessionUndoPhase.FAILED,
            -> {
                controller.undoMessage?.let { message ->
                    Text(text = message, color = colors.signal, fontSize = 12.sp)
                }
                DarkSecondaryButton(
                    text = "重新校验",
                    enabled = controller.canRepreviewUndo,
                    onClick = onRepreview,
                )
            }

            DarkImportSessionUndoPhase.SUBMITTING -> {
                Text(text = "正在提交整批撤销，不会自动重试…", color = colors.ink2, fontSize = 12.sp)
            }

            DarkImportSessionUndoPhase.UNKNOWN -> Unit

            DarkImportSessionUndoPhase.SUCCEEDED -> {
                val voided = controller.undoReceipt?.voidedTransactionIds?.size
                Text(
                    text = "已撤销本次导入${voided?.let { " $it 条账目" }.orEmpty()}。",
                    color = colors.green,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "作废以追加记录完成，原始记录仍会保留。",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }

            DarkImportSessionUndoPhase.IDLE,
            DarkImportSessionUndoPhase.PREVIEWING,
            -> Text(text = DARK_IMPORT_SESSION_UNDO_PREVIEW_LOADING_MESSAGE, color = colors.muted, fontSize = 12.sp)
        }
    }
}

/**
 * Independent Undo recovery section: rendered whenever any unresolved frozen undo exists,
 * regardless of whether the session detail is loaded/Recorded/Aggregated. The recheck button is
 * therefore always reachable from the frozen request itself.
 */
@Composable
private fun DarkImportSessionUndoRecoveryBanner(
    controller: DarkImportSessionController,
    onRecheckUndo: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(SESSION_CARD_RADIUS)
                .background(colors.surface)
                .border(1.dp, colors.signal, SESSION_CARD_RADIUS)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "撤销状态待核对",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = controller.undoMessage ?: DARK_IMPORT_UNKNOWN_SAFETY_WARNING,
            color = colors.signal,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        controller.undoDiagnostic?.let { diagnostic ->
            Text(text = diagnostic, color = colors.muted, fontSize = 12.sp)
        }
        if (controller.undoPhase == DarkImportSessionUndoPhase.SUBMITTING) {
            Text(text = "正在提交整批撤销，不会自动重试…", color = colors.ink2, fontSize = 12.sp)
        }
        if (controller.undoUnrecoverable) {
            DarkSecondaryButton(
                text = "已知晓",
                enabled = true,
                onClick = { controller.acknowledgeUnrecoverableRestore() },
            )
        } else {
            DarkSecondaryButton(
                text = if (controller.rechecking) "正在核对…" else "核对状态",
                enabled = controller.canRecheckUndo,
                onClick = onRecheckUndo,
            )
        }
    }
}

@Composable
private fun DarkImportSessionUndoConfirmDialog(
    memberCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Dialog(onDismissRequest = onDismiss) {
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
                text = DARK_IMPORT_SESSION_UNDO_CONFIRM_TITLE,
                color = colors.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "将整批撤销本批导入的 $memberCount 条已入账交易。",
                color = colors.ink2,
                fontSize = 13.sp,
            )
            Text(
                text = DARK_IMPORT_SESSION_UNDO_APPEND_ONLY_NOTE,
                color = colors.muted,
                fontSize = 12.sp,
            )
            Text(
                text = DARK_IMPORT_SESSION_UNDO_IRREVERSIBLE_NOTE,
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkDangerButton(text = "确认撤销整批导入", enabled = true, onClick = onConfirm)
            DarkSecondaryButton(text = "取消", enabled = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun DarkDangerButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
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
