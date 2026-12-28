package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiTextField

@Composable
internal fun DarkInlineTextField(
    value: String,
    placeholder: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    MochiTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        singleLine = true,
        clearButton = true,
    )
}

@Composable
internal fun DarkEntryActionText(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    destructive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    val contentColor =
        when {
            !enabled -> colors.faint
            destructive -> colors.signal
            else -> colors.accentText
        }
    MochiSurface(
        modifier = modifier,
        shape = shape,
        color = if (destructive) colors.signalSoft else colors.surface2,
        contentColor = contentColor,
        onClick = if (enabled) onClick else null,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = contentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
internal fun DarkEntryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    MochiChip(
        label = text,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    )
}
