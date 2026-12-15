package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.ui.C_TECHNICAL_INFO_COLLAPSE_LABEL
import com.unifiedledger.ui.C_TECHNICAL_INFO_EXPAND_LABEL
import com.unifiedledger.ui.ImportSessionManagementView
import com.unifiedledger.ui.ImportSessionManagementWiring
import com.unifiedledger.ui.ImportSessionUndoPhase
import com.unifiedledger.ui.ImportSessionUndoWiring
import com.unifiedledger.ui.importSessionDetailIsTechnicalLine
import com.unifiedledger.ui.importSessionDetailLines
import com.unifiedledger.ui.importSessionListItemLines
import com.unifiedledger.ui.importSessionListItemTechnicalLines
import com.unifiedledger.ui.importSessionManagementNoticeText
import com.unifiedledger.ui.importSessionScopeText
import com.unifiedledger.ui.importSessionUndoAuthorizationAllowed
import com.unifiedledger.ui.importSessionUndoLines
import com.unifiedledger.ui.importSessionUndoMemberCount
import com.unifiedledger.ui.importSessionUndoOffered
import com.unifiedledger.ui.importSessionUndoWithheldNotice
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MiuixRowDivider
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The panel's own sentences, each verbatim from the P8 panel/undo area (D-S4-4-3). */
internal const val HIG_IMPORT_SESSION_TITLE: String = "导入会话"
internal const val HIG_IMPORT_SESSION_REFRESH: String = "刷新"
internal const val HIG_IMPORT_SESSION_COLLAPSE: String = "收起"
internal const val HIG_IMPORT_SESSION_RETRY: String = "重试"
internal const val HIG_IMPORT_SESSION_EMPTY: String = "当前账本还没有可恢复的导入会话"
internal const val HIG_IMPORT_SESSION_OPEN_HINT: String = "打开该会话（清单按该会话筛选）"
internal const val HIG_IMPORT_SESSION_LOAD_MORE: String = "加载更多会话"
internal const val HIG_IMPORT_SESSION_UNDO_DELETE: String = "删除本次导入"
internal const val HIG_IMPORT_SESSION_UNDO_RECHECK: String = "重新核对"
internal const val HIG_IMPORT_SESSION_UNDO_REPREVIEW: String = "重新预检"
internal const val HIG_IMPORT_SESSION_RETURN_ALL: String = "切回全部"

/** The P8 panel's one wait line (`"正在读取会话 $openedHandle 的权威计数……"`). */
internal fun higImportSessionReadingText(openedHandle: String): String = "正在读取会话 $openedHandle 的权威计数……"

/** The P8 undo area's one confirmation copy (`"确认删除本次导入（$count 条账目）"`). */
internal fun higImportSessionUndoConfirmText(memberCount: Int): String = "确认删除本次导入（$memberCount 条账目）"

/**
 * The panel's one empty-state sentence, or null while a failed read's notice is what the user must
 * act on (the P8 panel suppresses the empty line then, and the retry key carries the next step).
 */
internal fun higImportSessionEmptyText(management: ImportSessionManagementView): String? = if (management.sessions.isEmpty() && management.notice == null) HIG_IMPORT_SESSION_EMPTY else null

/**
 * D-S4-4-1/D-S4-4-5 (spec §10.7): the HIG face of the import-session panel, entered from the host's
 * per-screen guard on `ImportSessionManagementPanel`.
 *
 * 2026-12-12 外观迁移（D-375）：面板不再自成一页，而是导入清单最前面的一个分组——标题行右侧是
 * 刷新（组件库按钮）与收起（文字键），会话列表与会话详情都走卡片 + 行，撤销整批是最后一行 error 色文字。
 *
 * Every line is the P8 panel's own projection ([importSessionListItemLines],
 * [importSessionDetailLines], [importSessionManagementNoticeText], and the undo area's
 * [importSessionUndoLines] with [importSessionUndoAuthorizationAllowed] as the ONE admission gate), so
 * the authoritative counts, the failure retries and the whole-batch undo remain byte-identical. Zero
 * glass mount is added (D-S4-4-4) and nothing here writes, selects or maps.
 */
@Composable
internal fun HigImportSessionPanel(
    management: ImportSessionManagementView,
    wiring: ImportSessionManagementWiring,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val technicalExpanded = remember { mutableStateMapOf<String, Boolean>() }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = HIG_IMPORT_SESSION_TITLE,
                style = MiuixTheme.textStyles.title3,
                color = MiuixTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            HigImportPrimaryButton(text = HIG_IMPORT_SESSION_REFRESH, onClick = wiring.refresh)
        }
        management.notice?.let { notice ->
            HigImportStandaloneLine(
                text = importSessionManagementNoticeText(notice),
                color = MiuixTheme.colorScheme.error,
            )
            // The failure's retry re-runs the very read that failed: the list round, or the opened
            // session's counts. Nothing else is offered, so a failure never looks like an end.
            val retryTarget = management.openedDetailInputRef
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                horizontalArrangement = Arrangement.Start,
            ) {
                HigImportTextKey(
                    text = HIG_IMPORT_SESSION_RETRY,
                    onClick = { if (retryTarget != null) wiring.retryDetail(retryTarget) else wiring.refresh() },
                )
            }
        }
        val openedHandle = management.openedDetailInputRef
        val openedDetail = management.openedDetail
        if (openedHandle != null) {
            HigImportCardBlock {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                ) {
                    if (openedDetail != null) {
                        val allLines = importSessionDetailLines(openedDetail)
                        val primaryLines = allLines.filterNot(::importSessionDetailIsTechnicalLine)
                        val technicalLines = allLines.filter(::importSessionDetailIsTechnicalLine)
                        val detailTechnicalExpanded = technicalExpanded[openedHandle] ?: false
                        primaryLines.forEachIndexed { index, line ->
                            Text(
                                text = line,
                                style = if (index == 0) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.body2,
                                color =
                                    if (index == 0) {
                                        MiuixTheme.colorScheme.onBackground
                                    } else {
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    },
                            )
                        }
                        if (technicalLines.isNotEmpty()) {
                            HigImportTextKey(
                                text = if (detailTechnicalExpanded) C_TECHNICAL_INFO_COLLAPSE_LABEL else C_TECHNICAL_INFO_EXPAND_LABEL,
                                onClick = { technicalExpanded[openedHandle] = !detailTechnicalExpanded },
                            )
                            if (detailTechnicalExpanded) {
                                technicalLines.forEach { line ->
                                    Text(
                                        text = line,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = higImportSessionReadingText(openedHandle),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    // D-372 batch 5 / SR-02: only a session that HAS a header can be voided as a batch; a
                    // header-less pick gets the P8 panel's one honest withholding line instead.
                    wiring.undo?.let { undoWiring ->
                        if (importSessionUndoOffered(openedDetail)) {
                            HigImportSessionUndoArea(management, openedHandle, undoWiring)
                        } else {
                            importSessionUndoWithheldNotice(openedDetail)?.let { line ->
                                Text(
                                    text = line,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }
        }
        higImportSessionEmptyText(management)?.let { emptyLine ->
            HigImportStandaloneLine(text = emptyLine)
        }
        if (management.sessions.isNotEmpty()) {
            // r1 P2-3: the eager session rows share ONE card, separated by the divider hairline.
            HigImportCardBlock {
                management.sessions.forEachIndexed { index, item ->
                    HigImportSessionRow(
                        item = item,
                        onOpen = { wiring.openSession(item.inputRef) },
                        showDivider = index < management.sessions.lastIndex,
                    )
                }
            }
        }
        if (management.nextAfterInputRef != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                HigImportTextKey(text = HIG_IMPORT_SESSION_LOAD_MORE, onClick = wiring.loadMore)
            }
        }
        Spacer(Modifier.height(HIG_IMPORT_CARD_GAP))
    }
}

/**
 * One bounded session row: the P8 panel's own identity/count lines plus its open hint. The row sits in
 * the panel's one card (r1 P2-3) and the click carries NO `onClickLabel` (r1 N-1: the P8 body's plain
 * `clickable {}` announces the row's own text, not the hint twice).
 */
@Composable
private fun HigImportSessionRow(
    item: ImportSessionListItem,
    onOpen: () -> Unit,
    showDivider: Boolean,
) {
    var technicalExpanded by remember(item.inputRef) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            importSessionListItemLines(item).forEachIndexed { index, line ->
                Text(
                    text = line,
                    style = if (index == 0) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.body2,
                    color =
                        if (index == 0) {
                            MiuixTheme.colorScheme.onBackground
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    maxLines = 1,
                )
            }
            Text(
                text = HIG_IMPORT_SESSION_OPEN_HINT,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.primary,
            )
            HigImportTextKey(
                text = if (technicalExpanded) C_TECHNICAL_INFO_COLLAPSE_LABEL else C_TECHNICAL_INFO_EXPAND_LABEL,
                onClick = { technicalExpanded = !technicalExpanded },
            )
            if (technicalExpanded) {
                importSessionListItemTechnicalLines(item).forEach { line ->
                    Text(
                        text = line,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (showDivider) MiuixRowDivider()
    }
}

/**
 * The opened session's undo area: the P8 area's lines and the ONE action each phase allows, gated by
 * the same [importSessionUndoAuthorizationAllowed] the host checks, so a blocked, empty, unpreviewed
 * or stale round literally cannot render the confirmation. The confirmation itself is the danger
 * action: it is the last line and the only error-coloured one.
 */
@Composable
private fun HigImportSessionUndoArea(
    management: ImportSessionManagementView,
    openedHandle: String,
    wiring: ImportSessionUndoWiring,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val undo = management.undo
        if (undo == null) {
            HigImportTextKey(
                text = HIG_IMPORT_SESSION_UNDO_DELETE,
                onClick = { wiring.begin(openedHandle) },
            )
            return@Column
        }
        importSessionUndoLines(undo).forEachIndexed { index, line ->
            Text(
                text = line,
                style = if (index == 0) MiuixTheme.textStyles.body1 else MiuixTheme.textStyles.body2,
                color =
                    if (index == 0) {
                        MiuixTheme.colorScheme.onBackground
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
            )
        }
        when (undo.phase) {
            ImportSessionUndoPhase.PREVIEWING, ImportSessionUndoPhase.SUBMITTING, ImportSessionUndoPhase.SUCCEEDED -> Unit
            ImportSessionUndoPhase.READY -> {
                if (importSessionUndoAuthorizationAllowed(undo, openedHandle)) {
                    val count = importSessionUndoMemberCount(undo) ?: 0
                    HigImportTextKey(
                        text = higImportSessionUndoConfirmText(count),
                        onClick = wiring.confirm,
                        danger = true,
                    )
                }
            }
            ImportSessionUndoPhase.UNKNOWN ->
                HigImportTextKey(
                    text = HIG_IMPORT_SESSION_UNDO_RECHECK,
                    onClick = wiring.recheck,
                )
            ImportSessionUndoPhase.BLOCKED, ImportSessionUndoPhase.FAILED ->
                HigImportTextKey(
                    text = HIG_IMPORT_SESSION_UNDO_REPREVIEW,
                    onClick = { wiring.begin(openedHandle) },
                )
        }
    }
}

/** The filtered-list banner: the open session plus its one explicit exit (the P8 row's own copy). */
@Composable
internal fun HigImportSessionScopeBanner(
    inputRef: String,
    onReturnToAll: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = importSessionScopeText(inputRef),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        HigImportTextKey(text = HIG_IMPORT_SESSION_RETURN_ALL, onClick = onReturnToAll)
    }
}
