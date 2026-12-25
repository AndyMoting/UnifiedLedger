package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import ui.feice.mochi.effect.mask.mochiScrollEdgeBlur

/**
 * Applies the Mochi scroll-edge blur only when [enabled] and the active style preset is
 * [UiStylePreset.IOS]. `DEFAULT`, `NOTHING` and disabled callers receive this modifier unchanged.
 */
@Composable
internal fun Modifier.quietScrollEdge(
    enabled: Boolean,
    top: Dp = QuietGlassDefaults.scrollEdgeTop,
    alpha: () -> Float = { 1f },
): Modifier =
    if (enabled && LocalUiStylePreset.current == UiStylePreset.IOS) {
        mochiScrollEdgeBlur(top = top, alpha = alpha)
    } else {
        this
    }

/**
 * Maps a scroll position to the edge-blur strength: `0f` at rest at the very top, ramping linearly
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
