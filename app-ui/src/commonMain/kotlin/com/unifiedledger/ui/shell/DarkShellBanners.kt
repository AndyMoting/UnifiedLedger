package com.unifiedledger.ui.shell

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.ShareRejectionReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.glass.LocalMochiBackdrop

internal const val TOAST_DURATION_MILLIS = 1600L

/** Primary action offered by the swipe direct-void/undo feedback banner. */
internal enum class DarkSwipeFeedbackAction {
    None,
    OpenRecycleBin,
    RecheckVoid,
}

internal fun darkShellHoistedUnknownState(
    unknownRequestsEncoded: String,
    unknownRouteRequestsEncoded: String,
    batchUnknownItemEncoded: String,
    batchConfirmedAt: String,
): DarkMineUnknownState =
    DarkMineUnknownState(
        unknownRequests = darkDecodeUnknownRequests(unknownRequestsEncoded),
        unknownRouteRequests = darkDecodeUnknownRouteRequests(unknownRouteRequestsEncoded),
        batchUnknownItem = darkDecodeBatchItem(batchUnknownItemEncoded),
        batchConfirmedAt = batchConfirmedAt.takeIf { it.isNotBlank() },
    )

internal fun darkShellHoistedUnknownCount(state: DarkMineUnknownState): Int =
    if (state.batchUnknownItem != null) {
        1
    } else {
        (state.unknownRequests.keys + state.unknownRouteRequests.keys).toSet().size
    }

@Composable
internal fun DarkLedgerShellBanners(
    showMine: Boolean,
    shareRejection: ShareRejectionReason?,
    hoistedUnknownCount: Int,
    toastMessage: String?,
    contentBottomClearance: Dp,
    onDismissShareRejection: () -> Unit,
    onOpenMine: () -> Unit,
    voidUndoNotice: DarkVoidUndoNotice? = null,
    onUndoVoid: () -> Unit = {},
    swipeFeedbackMessage: String? = null,
    swipeFeedbackAction: DarkSwipeFeedbackAction = DarkSwipeFeedbackAction.None,
    swipeRechecking: Boolean = false,
    onSwipeFeedbackAction: () -> Unit = {},
    onDismissSwipeFeedback: () -> Unit = {},
) {
    val toastState = rememberMochiToastState()
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            toastState.show(title = toastMessage, durationMillis = TOAST_DURATION_MILLIS)
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        shareRejection?.let { reason ->
            DarkShareRejectionBanner(
                message = darkShareRejectionMessage(reason),
                onDismiss = onDismissShareRejection,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        if (!showMine && hoistedUnknownCount > 0) {
            DarkShellUnknownIndicator(
                count = hoistedUnknownCount,
                onOpen = onOpenMine,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        swipeFeedbackMessage?.let { message ->
            val actionLabel =
                when (swipeFeedbackAction) {
                    DarkSwipeFeedbackAction.None -> null
                    DarkSwipeFeedbackAction.OpenRecycleBin -> "去回收站"
                    DarkSwipeFeedbackAction.RecheckVoid -> if (swipeRechecking) "核对中…" else "核对结果"
                }
            DarkSwipeFeedbackBanner(
                message = message,
                actionLabel = actionLabel,
                actionEnabled = !swipeRechecking,
                onAction = onSwipeFeedbackAction,
                onDismiss = onDismissSwipeFeedback,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        MochiToastHost(
            state = toastState,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = contentBottomClearance),
        )

        voidUndoNotice?.let { notice ->
            DarkVoidUndoNoticePill(
                notice = notice,
                onUndo = onUndoVoid,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = contentBottomClearance),
            )
        }
    }
}

@Composable
private fun DarkSwipeFeedbackBanner(
    message: String,
    actionLabel: String?,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val typography = DarkLedgerTheme.typography
    val cornerRadius = DarkLedgerTheme.style.controlCornerRadius
    val shape = RoundedCornerShape(cornerRadius)
    val glass = shouldUseGlassSurface(LocalUiStylePreset.current, LocalMochiBackdrop.current != null)
    val dark = colors.bg.luminance() < 0.5f
    val messageColor = if (glass) quietGlassLabelTint(dark = dark, ink = colors.ink) else colors.ink
    val actionColor =
        if (glass) {
            quietGlassAccentTint(accent = colors.signal, dark = dark, ink = colors.ink)
        } else {
            colors.signalText
        }
    val dismissColor = if (glass) quietGlassSecondaryTint(dark = dark, ink2 = colors.ink2) else colors.muted
    QuietGlassFeedbackSurface(
        modifier =
            modifier
                .fillMaxWidth()
                .border(BORDER_STROKE, colors.signal, shape),
        cornerRadius = cornerRadius,
        fallbackColor = colors.surface2,
        fallbackContentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                color = messageColor,
                style = typography.bodySmall,
            )
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (actionLabel != null) {
                    Text(
                        text = actionLabel,
                        color = if (actionEnabled) actionColor else dismissColor,
                        style = typography.labelMedium,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    enabled = actionEnabled,
                                    role = Role.Button,
                                    onClick = onAction,
                                ).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = "知道了",
                    color = dismissColor,
                    style = typography.labelMedium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DarkShellUnknownIndicator(
    count: Int,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val typography = DarkLedgerTheme.typography
    val cornerRadius = DarkLedgerTheme.style.controlCornerRadius
    val shape = RoundedCornerShape(cornerRadius)
    val glass = shouldUseGlassSurface(LocalUiStylePreset.current, LocalMochiBackdrop.current != null)
    val dark = colors.bg.luminance() < 0.5f
    val messageColor = if (glass) quietGlassLabelTint(dark = dark, ink = colors.ink) else colors.ink
    val actionColor =
        if (glass) {
            quietGlassAccentTint(accent = colors.signal, dark = dark, ink = colors.ink)
        } else {
            colors.signalText
        }
    QuietGlassFeedbackSurface(
        modifier =
            modifier
                .fillMaxWidth()
                .border(BORDER_STROKE, colors.signal, shape)
                .then(
                    if (glass) {
                        Modifier.clickable(role = Role.Button, onClick = onOpen)
                    } else {
                        Modifier
                    },
                ),
        cornerRadius = cornerRadius,
        fallbackColor = colors.surface2,
        fallbackContentColor = colors.ink,
        onClick = if (glass) null else onOpen,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "有 $count 笔提交结果未确认",
                color = messageColor,
                style = typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "去核对",
                color = actionColor,
                style = typography.labelMedium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun DarkShareRejectionBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val typography = DarkLedgerTheme.typography
    val cornerRadius = DarkLedgerTheme.style.controlCornerRadius
    val shape = RoundedCornerShape(cornerRadius)
    val glass = shouldUseGlassSurface(LocalUiStylePreset.current, LocalMochiBackdrop.current != null)
    val dark = colors.bg.luminance() < 0.5f
    val messageColor = if (glass) quietGlassLabelTint(dark = dark, ink = colors.ink) else colors.ink
    val actionColor =
        if (glass) {
            quietGlassAccentTint(accent = colors.signal, dark = dark, ink = colors.ink)
        } else {
            colors.signalText
        }
    QuietGlassFeedbackSurface(
        modifier =
            modifier
                .fillMaxWidth()
                .border(BORDER_STROKE, colors.signal, shape),
        cornerRadius = cornerRadius,
        fallbackColor = colors.surface2,
        fallbackContentColor = colors.ink,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                color = messageColor,
                style = typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "知道了",
                color = actionColor,
                style = typography.labelMedium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
