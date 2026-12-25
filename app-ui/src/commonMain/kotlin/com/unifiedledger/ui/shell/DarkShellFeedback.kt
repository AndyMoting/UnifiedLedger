package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkMineNotice(
    text: String,
    error: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = if (error) colors.signal else colors.muted,
        fontSize = 12.sp,
        modifier = modifier.fillMaxWidth(),
    )
}
