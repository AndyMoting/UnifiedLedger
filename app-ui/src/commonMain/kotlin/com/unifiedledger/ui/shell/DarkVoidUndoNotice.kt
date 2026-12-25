package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.effect.glass.LocalMochiBackdrop

/** The direct-void undo affordance stays on screen for three seconds. */
internal const val VOID_UNDO_DURATION_MS: Long = 3_000L

internal const val DARK_DIRECT_VOID_REASON_NOTE: String = "左滑作废"
internal const val DARK_DIRECT_UNDO_REASON_NOTE: String = "撤销作废"
internal const val DARK_DIRECT_VOID_BLOCKED_MESSAGE: String = "这笔记录当前不能作废"

/** Floating "已作废" notice with a single-shot 「撤销」 action; carries no amount text. */
internal data class DarkVoidUndoNotice(
    val transactionId: TransactionId,
    val expectedVersion: Long? = null,
    val noticeId: Long,
    val consuming: Boolean = false,
)

internal fun darkDirectVoidReason(): VoidReason =
    VoidReason(code = VoidReasonCode.OTHER, note = DARK_DIRECT_VOID_REASON_NOTE)

internal fun darkDirectUndoReason(): VoidReason =
    VoidReason(code = VoidReasonCode.OTHER, note = DARK_DIRECT_UNDO_REASON_NOTE)

/** Only effective transactions the domain marks as voidable may take the direct-void path. */
internal fun darkDirectVoidAllowed(
    canVoid: Boolean,
    isVoided: Boolean,
): Boolean = canVoid && !isVoided

internal fun darkDirectVoidAllowed(detail: DarkTransactionDetailData?): Boolean =
    detail != null && darkDirectVoidAllowed(canVoid = detail.canVoid, isVoided = detail.isVoided)

internal fun darkVoidUndoNoticeShow(
    transactionId: TransactionId,
    expectedVersion: Long?,
    noticeId: Long,
): DarkVoidUndoNotice =
    DarkVoidUndoNotice(
        transactionId = transactionId,
        expectedVersion = expectedVersion,
        noticeId = noticeId,
        consuming = false,
    )

/** True when `elapsedMs` has reached the full three-second undo window. */
internal fun darkVoidUndoDurationExpired(elapsedMs: Long): Boolean = elapsedMs >= VOID_UNDO_DURATION_MS

/**
 * Expiry from the timer started for [noticeId]. A stale timer from an older notice is ignored,
 * and a notice already consuming its undo is left for the restore result to clear.
 */
internal fun darkVoidUndoOnTimer(
    current: DarkVoidUndoNotice?,
    noticeId: Long,
): DarkVoidUndoNotice? =
    if (current != null && current.noticeId == noticeId && !current.consuming) {
        null
    } else {
        current
    }

/** True only when the notice still matches [noticeId] and no undo is already in flight. */
internal fun darkVoidUndoUndoAllowed(
    current: DarkVoidUndoNotice?,
    noticeId: Long,
): Boolean {
    val notice = current ?: return false
    return notice.noticeId == noticeId && !notice.consuming
}

/** Single-shot consumption: the first tap flips [DarkVoidUndoNotice.consuming]; others get null. */
internal fun darkVoidUndoBeginUndo(
    current: DarkVoidUndoNotice?,
    noticeId: Long,
): DarkVoidUndoNotice? {
    if (!darkVoidUndoUndoAllowed(current, noticeId)) return null
    return current?.copy(consuming = true)
}

/** Clears the notice when it still belongs to [noticeId]; a newer notice is left untouched. */
internal fun darkVoidUndoClear(
    current: DarkVoidUndoNotice?,
    noticeId: Long,
): DarkVoidUndoNotice? = if (current != null && current.noticeId == noticeId) null else current

/** Unknown or failed restore outcomes suppress the undo affordance and route to recovery. */
internal fun darkVoidUndoClearOnFailure(
    current: DarkVoidUndoNotice?,
    noticeId: Long,
): DarkVoidUndoNotice? = darkVoidUndoClear(current, noticeId)

/**
 * Glass feedback pill showing 「已作废」 plus a clickable 「撤销」 action. No amount or transaction
 * text is rendered so the notice never leaks financial data.
 */
@Composable
internal fun DarkVoidUndoNoticePill(
    notice: DarkVoidUndoNotice,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val typography = DarkLedgerTheme.typography
    val cornerRadius = DarkLedgerTheme.style.controlCornerRadius
    val glass = shouldUseGlassSurface(LocalUiStylePreset.current, LocalMochiBackdrop.current != null)
    val dark = colors.bg.luminance() < 0.5f
    val messageColor = if (glass) quietGlassLabelTint(dark = dark, ink = colors.ink) else colors.ink
    val actionColor =
        if (glass) {
            quietGlassAccentTint(accent = colors.accent, dark = dark, ink = colors.ink)
        } else {
            colors.accentText
        }
    val undoEnabled = !notice.consuming
    QuietGlassFeedbackSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        fallbackColor = colors.surface2,
        fallbackContentColor = colors.ink,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "已作废",
                color = messageColor,
                style = typography.bodySmall,
            )
            Text(
                text = "撤销",
                color = if (undoEnabled) actionColor else colors.muted,
                style = typography.labelMedium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            enabled = undoEnabled,
                            role = Role.Button,
                            onClickLabel = "撤销作废",
                            onClick = onUndo,
                        ).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
