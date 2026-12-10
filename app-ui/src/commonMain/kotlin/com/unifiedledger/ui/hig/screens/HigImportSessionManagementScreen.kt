package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.ui.ImportSessionManagementView
import com.unifiedledger.ui.ImportSessionManagementWiring
import com.unifiedledger.ui.ImportSessionUndoPhase
import com.unifiedledger.ui.ImportSessionUndoWiring
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.importSessionDetailLines
import com.unifiedledger.ui.importSessionListItemLines
import com.unifiedledger.ui.importSessionManagementNoticeText
import com.unifiedledger.ui.importSessionScopeText
import com.unifiedledger.ui.importSessionUndoAuthorizationAllowed
import com.unifiedledger.ui.importSessionUndoLines
import com.unifiedledger.ui.importSessionUndoMemberCount
import com.unifiedledger.ui.importSessionUndoOffered
import com.unifiedledger.ui.importSessionUndoWithheldNotice
import com.unifiedledger.ui.theme.LocalUiTokens

/** The panel's own sentences, each verbatim from the P8 panel/undo area (D-S4-4-3). */
internal const val HIG_IMPORT_SESSION_TITLE: String = "导入会话"
internal const val HIG_IMPORT_SESSION_REFRESH: String = "刷新会话"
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
 * Every line is the P8 panel's own projection ([importSessionListItemLines],
 * [importSessionDetailLines], [importSessionManagementNoticeText], and the undo area's
 * [importSessionUndoLines] with [importSessionUndoAuthorizationAllowed] as the ONE admission gate), so
 * the authoritative counts, the failure retries and the whole-batch undo remain byte-identical. The
 * containers are the §9.6 solid cards, §9.21 error banner and §9.13 keys; zero glass mount is added
 * (D-S4-4-4) and nothing here writes, selects or maps.
 */
@Composable
internal fun HigImportSessionPanel(
    management: ImportSessionManagementView,
    wiring: ImportSessionManagementWiring,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = tokens.spacing.s8)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(HIG_IMPORT_SESSION_TITLE, style = tokens.type.headline, color = tokens.label, modifier = Modifier.weight(1f))
            HigButton(
                text = HIG_IMPORT_SESSION_REFRESH,
                onClick = wiring.refresh,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
            HigButton(
                text = HIG_IMPORT_SESSION_COLLAPSE,
                onClick = wiring.close,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
        }
        management.notice?.let { notice ->
            HigBanner(kind = HigBannerKind.Error, text = importSessionManagementNoticeText(notice))
            // The failure's retry re-runs the very read that failed: the list round, or the opened
            // session's counts. Nothing else is offered, so a failure never looks like an end.
            val retryTarget = management.openedDetailInputRef
            HigButton(
                text = HIG_IMPORT_SESSION_RETRY,
                onClick = { if (retryTarget != null) wiring.retryDetail(retryTarget) else wiring.refresh() },
                variant = HigButtonVariant.Tinted,
                size = HigButtonSize.Medium,
            )
        }
        val openedHandle = management.openedDetailInputRef
        val openedDetail = management.openedDetail
        if (openedHandle != null) {
            HigImportSessionCard {
                if (openedDetail != null) {
                    importSessionDetailLines(openedDetail).forEachIndexed { index, line ->
                        Text(
                            text = line,
                            style = if (index == 0) tokens.type.body else tokens.type.footnote,
                            color = if (index == 0) tokens.label else tokens.label2,
                        )
                    }
                } else {
                    Text(
                        higImportSessionReadingText(openedHandle),
                        style = tokens.type.footnote,
                        color = tokens.label2,
                    )
                }
                // D-372 batch 5 / SR-02: only a session that HAS a header can be voided as a batch; a
                // header-less pick gets the P8 panel's one honest withholding line instead.
                wiring.undo?.let { undoWiring ->
                    if (importSessionUndoOffered(openedDetail)) {
                        HigImportSessionUndoArea(management, openedHandle, undoWiring)
                    } else {
                        importSessionUndoWithheldNotice(openedDetail)?.let { line ->
                            Text(line, style = tokens.type.footnote, color = tokens.label2)
                        }
                    }
                }
            }
        }
        higImportSessionEmptyText(management)?.let { emptyLine ->
            Text(emptyLine, style = tokens.type.footnote, color = tokens.label2)
        }
        if (management.sessions.isNotEmpty()) {
            // r1 P2-3: the eager session rows share ONE §9.6 `grouped2` card with separator hairlines.
            HigGroupedList(flush = true) {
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
            HigButton(
                text = HIG_IMPORT_SESSION_LOAD_MORE,
                onClick = wiring.loadMore,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
}

/**
 * One bounded session row: the P8 panel's own identity/count lines plus its open hint. The row sits in
 * the page's one §9.6 grouped card (r1 P2-3) and the click carries NO `onClickLabel` (r1 N-1: the P8
 * body's plain `clickable {}` announces the row's own text, not the hint twice).
 */
@Composable
private fun HigImportSessionRow(
    item: ImportSessionListItem,
    onOpen: () -> Unit,
    showDivider: Boolean,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
        ) {
            importSessionListItemLines(item).forEachIndexed { index, line ->
                Text(
                    text = line,
                    style = if (index == 0) tokens.type.body else tokens.type.footnote,
                    color = if (index == 0) tokens.label else tokens.label2,
                )
            }
            Text(HIG_IMPORT_SESSION_OPEN_HINT, style = tokens.type.footnote, color = tokens.tintInk)
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = tokens.separator,
                modifier = Modifier.padding(start = tokens.spacing.s16),
            )
        }
    }
}

/**
 * The opened session's undo area: the P8 area's lines and the ONE action each phase allows, gated by
 * the same [importSessionUndoAuthorizationAllowed] the host checks, so a blocked, empty, unpreviewed
 * or stale round literally cannot render the confirmation.
 */
@Composable
private fun HigImportSessionUndoArea(
    management: ImportSessionManagementView,
    openedHandle: String,
    wiring: ImportSessionUndoWiring,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth().padding(top = tokens.spacing.s8)) {
        val undo = management.undo
        if (undo == null) {
            HigButton(
                text = HIG_IMPORT_SESSION_UNDO_DELETE,
                onClick = { wiring.begin(openedHandle) },
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
            return@Column
        }
        importSessionUndoLines(undo).forEachIndexed { index, line ->
            Text(
                text = line,
                style = if (index == 0) tokens.type.body else tokens.type.footnote,
                color = if (index == 0) tokens.label else tokens.label2,
            )
        }
        when (undo.phase) {
            ImportSessionUndoPhase.PREVIEWING, ImportSessionUndoPhase.SUBMITTING, ImportSessionUndoPhase.SUCCEEDED -> Unit
            ImportSessionUndoPhase.READY -> {
                if (importSessionUndoAuthorizationAllowed(undo, openedHandle)) {
                    val count = importSessionUndoMemberCount(undo) ?: 0
                    HigButton(
                        text = higImportSessionUndoConfirmText(count),
                        onClick = wiring.confirm,
                        variant = HigButtonVariant.Destructive,
                        size = HigButtonSize.Medium,
                    )
                }
            }
            ImportSessionUndoPhase.UNKNOWN ->
                HigButton(
                    text = HIG_IMPORT_SESSION_UNDO_RECHECK,
                    onClick = wiring.recheck,
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Medium,
                )
            ImportSessionUndoPhase.BLOCKED, ImportSessionUndoPhase.FAILED ->
                HigButton(
                    text = HIG_IMPORT_SESSION_UNDO_REPREVIEW,
                    onClick = { wiring.begin(openedHandle) },
                    variant = HigButtonVariant.Gray,
                    size = HigButtonSize.Medium,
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
    val tokens = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = tokens.spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            importSessionScopeText(inputRef),
            style = tokens.type.footnote,
            color = tokens.label2,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(tokens.spacing.s4))
        HigButton(
            text = HIG_IMPORT_SESSION_RETURN_ALL,
            onClick = onReturnToAll,
            variant = HigButtonVariant.Tinted,
            size = HigButtonSize.Medium,
        )
    }
}

/** One §9.6 solid session card (`grouped2`, radius 12, 16/12 inner padding). */
@Composable
private fun HigImportSessionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(tokens.radii.listCard)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = tokens.spacing.s4)
                .clip(shape)
                .background(tokens.grouped2)
                .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
        content = content,
    )
}
