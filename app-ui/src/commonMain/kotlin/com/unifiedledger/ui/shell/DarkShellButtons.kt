package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkPrimaryButton(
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
                .background(if (enabled) colors.accent else colors.surface3)
                .border(1.dp, if (enabled) colors.accent else colors.line2, shape)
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

@Composable
internal fun DarkSecondaryButton(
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
                .background(colors.surface2)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentText else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
