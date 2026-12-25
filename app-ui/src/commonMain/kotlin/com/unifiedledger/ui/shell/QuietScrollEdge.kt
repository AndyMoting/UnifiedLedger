package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme

/**
 * Applies a feather-soft vertical fade to [DarkLedgerTheme.colors.bg] along the top edge of
 * scrolling content when [enabled] and the active preset is [UiStylePreset.IOS]. Avoids the hard
 * rectangular seam produced by a clipped frosted-blur band below the status bar.
 */
@Composable
internal fun Modifier.quietScrollEdge(
    enabled: Boolean,
    top: Dp = QuietGlassDefaults.scrollEdgeTop,
    alpha: () -> Float = { 1f },
): Modifier {
    if (!enabled || LocalUiStylePreset.current != UiStylePreset.IOS) return this
    val fadeColor = DarkLedgerTheme.colors.bg
    return drawWithContent {
        drawContent()
        val strength = alpha().coerceIn(0f, 1f)
        if (strength <= 0f) return@drawWithContent
        val heightPx = top.toPx().coerceAtMost(size.height)
        if (heightPx <= 0f) return@drawWithContent
        drawRect(
            brush =
                Brush.verticalGradient(
                    colorStops =
                        arrayOf(
                            0.00f to fadeColor.copy(alpha = 0.88f * strength),
                            0.35f to fadeColor.copy(alpha = 0.56f * strength),
                            0.72f to fadeColor.copy(alpha = 0.16f * strength),
                            1.00f to Color.Transparent,
                        ),
                    startY = 0f,
                    endY = heightPx,
                ),
            size = size.copy(height = heightPx),
        )
    }
}

/**
 * Maps a scroll position to the edge-fade strength: `0f` at rest at the very top, ramping linearly
 * to `1f` once the content has scrolled by [rampPx] pixels (or past the first item), and clamped
 * to `[0f, 1f]`.
 */
internal fun quietScrollEdgeAlpha(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    rampPx: Float = QuietGlassDefaults.scrollEdgeRampPx,
): Float {
    if (firstVisibleItemIndex <= 0 && firstVisibleItemScrollOffset <= 0) return 0f
    if (rampPx <= 0f) return 1f
    val distance =
        if (firstVisibleItemIndex > 0) {
            rampPx
        } else {
            firstVisibleItemScrollOffset.toFloat()
        }
    return (distance / rampPx).coerceIn(0f, 1f)
}
