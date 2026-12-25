package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiEmptyState

private const val DARK_INSIGHTS_EMPTY_PERIOD_TEXT = "该期间暂无普通收支记录。"
private const val DARK_INSIGHTS_NO_RECORDS_TEXT = "还没有可统计的账目记录，暂无法展示金额与日均。"

/** Quiet Ledger 2.0 insights card backed by the preset-aware Mochi surface. */
@Composable
internal fun DarkInsightsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    QuietTonalCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        content = content,
    )
}

@Composable
internal fun DarkInsightsMessageCard(text: String) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        if (text == DARK_INSIGHTS_EMPTY_PERIOD_TEXT || text == DARK_INSIGHTS_NO_RECORDS_TEXT) {
            MochiEmptyState(
                title = text,
                icon = {
                    Icon(
                        imageVector = DarkShellIcons.Insights,
                        contentDescription = null,
                        tint = colors.faint,
                        modifier = Modifier.size(28.dp),
                    )
                },
            )
        } else {
            Text(
                text = text,
                color = colors.ink2,
                fontSize = 14.sp,
            )
        }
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
