package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkReconciliationNotice(
    text: String,
    isError: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (isError) colors.signalSoft else colors.surface2)
                .border(1.dp, if (isError) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            color = if (isError) colors.signal else colors.ink2,
            fontSize = 13.sp,
        )
    }
}

@Composable
internal fun DarkReconciliationActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier =
            modifier
                .height(42.dp)
                .clip(shape)
                .background(if (enabled) colors.surface2 else colors.surface)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentText else colors.faint,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun DarkReconciliationMessage(text: String) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}
