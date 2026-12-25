package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val DARK_INSIGHTS_STRIP_WIDTH = 5.dp

@Composable
internal fun DarkInsightsStripedCard(
    barColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .drawBehind {
                    drawRect(
                        color = barColor,
                        size = Size(DARK_INSIGHTS_STRIP_WIDTH.toPx(), size.height),
                    )
                }.border(1.dp, colors.line2, shape)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
internal fun DarkInsightsMessageCard(
    text: String,
    barColor: Color,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsStripedCard(barColor = barColor) {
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
    barColor: Color,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsStripedCard(barColor = barColor) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
        )
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, shape)
                    .clickable(role = Role.Button, onClickLabel = "重试", onClick = onRetry),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "重试",
                color = colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
