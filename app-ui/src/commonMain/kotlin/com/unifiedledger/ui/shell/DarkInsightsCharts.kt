package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkInsightsRatioBar(
    weight: Float,
    color: Color,
    modifier: Modifier = Modifier,
    trackColor: Color? = null,
) {
    val colors = DarkLedgerTheme.colors
    val effectiveTrack = trackColor ?: colors.surface3
    val clamped = weight.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(shape)
                .background(effectiveTrack),
    ) {
        if (clamped > 0f) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(clamped)
                        .height(5.dp)
                        .clip(shape)
                        .background(color),
            )
        }
    }
}
