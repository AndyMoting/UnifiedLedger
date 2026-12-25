package com.unifiedledger.ui.shell

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.ShareRejectionReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState

internal const val TOAST_DURATION_MILLIS = 1600L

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

        MochiToastHost(
            state = toastState,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = contentBottomClearance),
        )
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
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    MochiSurface(
        modifier =
            modifier
                .fillMaxWidth()
                .border(BORDER_STROKE, colors.signal, shape),
        shape = shape,
        color = colors.surface2,
        contentColor = colors.ink,
        onClick = onOpen,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "有 $count 笔提交结果未确认",
                color = colors.ink,
                style = typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "去核对",
                color = colors.signalText,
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
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    MochiSurface(
        modifier =
            modifier
                .fillMaxWidth()
                .border(BORDER_STROKE, colors.signal, shape),
        shape = shape,
        color = colors.surface2,
        contentColor = colors.ink,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                color = colors.ink,
                style = typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "知道了",
                color = colors.signalText,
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
