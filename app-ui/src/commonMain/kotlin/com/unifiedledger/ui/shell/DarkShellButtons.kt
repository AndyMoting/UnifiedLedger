package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.primaryButtonLabelColor
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle

@Composable
internal fun DarkPrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    MochiButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        style = MochiButtonStyle.Filled,
        minHeight = 44.dp,
        cornerRadius = DarkLedgerTheme.style.controlCornerRadius,
    ) {
        Text(
            text = text,
            color = primaryButtonLabelColor(colors, enabled),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun DarkSecondaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MochiButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        style =
            if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
                MochiButtonStyle.Outlined
            } else {
                MochiButtonStyle.Tonal
            },
        minHeight = 44.dp,
        cornerRadius = DarkLedgerTheme.style.controlCornerRadius,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
