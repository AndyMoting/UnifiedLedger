package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkUnknownCommitBanner(
    message: String,
    recheckMessage: String?,
    canRecheck: Boolean,
    rechecking: Boolean,
    onRecheck: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.signalSoft)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = message,
            color = colors.ink,
            fontSize = 12.sp,
        )
        if (recheckMessage != null) {
            Text(
                text = recheckMessage,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canRecheck) {
                DarkEntryActionText(
                    text = if (rechecking) "核对中…" else "核对状态",
                    enabled = !rechecking,
                    onClick = onRecheck,
                )
            } else {
                DarkEntryActionText(
                    text = "知道了",
                    enabled = !rechecking,
                    onClick = onDismiss,
                )
            }
        }
    }
}
