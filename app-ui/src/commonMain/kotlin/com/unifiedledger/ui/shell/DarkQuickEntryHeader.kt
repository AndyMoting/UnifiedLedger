package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiButtonStyle

internal val SHEET_CONTROL_SIZE = 36.dp
internal val QUICK_ENTRY_TOP_BAR_HEIGHT = 52.dp

@Composable
internal fun DarkQuickEntryTopBar(
    onDismiss: () -> Unit,
    canDismiss: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(QUICK_ENTRY_TOP_BAR_HEIGHT)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkSheetIconButton(
            onClick = onDismiss,
            icon = DarkShellIcons.Close,
            contentDescription = "关闭",
            enabled = canDismiss,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "记一笔",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun DarkSheetIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    QuietGlassIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        enabled = enabled,
        size = SHEET_CONTROL_SIZE,
        fallbackStyle =
            if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
                MochiButtonStyle.Outlined
            } else {
                MochiButtonStyle.Tonal
            },
    ) { tint ->
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun DarkSheetMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun DarkEntryLoadError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkEntryActionText(text = "重试", enabled = true, onClick = onRetry)
    }
}
