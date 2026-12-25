package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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

/** Quiet Ledger 2.0 insights card: a calm, borderless, 22dp tonal surface with no color stripe. */
@Composable
internal fun DarkInsightsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun DarkInsightsMessageCard(text: String) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Text(
            text = text,
            color = colors.ink2,
            fontSize = 14.sp,
        )
    }
}

@Composable
internal fun DarkInsightsFailedCard(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
        )
        QuietSurfaceButton(
            text = "重试",
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
