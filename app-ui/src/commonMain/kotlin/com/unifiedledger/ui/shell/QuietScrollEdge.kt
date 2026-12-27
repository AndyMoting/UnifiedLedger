package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** How the top edge of scrolling content separates itself from the chrome at a given progress. */
internal enum class QuietHeaderEdgeTreatment {
    NONE,
    SOFT_FADE,
    STATIC_SEPARATOR,
}

/**
 * Applies a feather-soft vertical fade to [DarkLedgerTheme.colors.bg] along the top edge of
 * scrolling content when [enabled], on every style preset, so the compact header title always has
 * a backing scrim. [top] defaults to [quietScrollEdgeTopHeight] at the current font scale so the
 * band grows with large text instead of cutting through the compact title. Avoids the hard
 * rectangular seam produced by a clipped frosted-blur band below the status bar. Under reduced
 * motion the gradient is replaced by one opaque paper band with a crisp hairline separator, so
 * there is no soft fade to jank while the boundary stays clearly readable.
 */
@Composable
internal fun Modifier.quietScrollEdge(
    enabled: Boolean,
    top: Dp? = null,
    alpha: () -> Float = { 1f },
): Modifier {
    if (!enabled) return this
    val resolvedTop = top ?: quietScrollEdgeTopHeight(LocalDensity.current.fontScale)
    val fadeColor = DarkLedgerTheme.colors.bg
    val separatorColor = DarkLedgerTheme.colors.line2
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    return drawWithContent {
        drawContent()
        val strength = quietHeaderCollapseClamp(alpha())
        if (strength <= 0f) return@drawWithContent
        val heightPx = resolvedTop.toPx().coerceAtMost(size.height)
        if (heightPx <= 0f) return@drawWithContent
        if (quietHeaderEdgeTreatment(strength, reducedMotion) == QuietHeaderEdgeTreatment.STATIC_SEPARATOR) {
            drawRect(color = fadeColor, size = size.copy(height = heightPx))
            val separatorPx = BORDER_STROKE.toPx().coerceAtLeast(1f)
            drawRect(
                color = separatorColor,
                topLeft = Offset(0f, (heightPx - separatorPx).coerceAtLeast(0f)),
                size = Size(size.width, separatorPx),
            )
            return@drawWithContent
        }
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
 * Bottom edge of the compact header title slot (top chrome margin + the taller of the fixed
 * control row and the title line height at [fontScale]), measured from the top of tab content.
 */
internal fun quietCompactHeaderBottom(fontScale: Float): Dp {
    val scale = if (fontScale.isFinite() && fontScale > 0f) fontScale else 1f
    return QUIET_HEADER_CONTROL_MARGIN +
        maxOf(QUIET_HEADER_CONTROL_SIZE, QUIET_COMPACT_HEADER_TITLE_LINE_HEIGHT * scale)
}

/**
 * Height of the top scroll-edge scrim at [fontScale]: keeps the default band at normal text sizes
 * and grows once the compact title is taller than the fixed control row, so the reduced-motion
 * hairline and soft gradient bottom never cross the compact header title at large font scales.
 */
internal fun quietScrollEdgeTopHeight(fontScale: Float): Dp =
    maxOf(
        QuietGlassDefaults.scrollEdgeTop,
        quietCompactHeaderBottom(fontScale) + QUIET_SCROLL_EDGE_TITLE_GAP,
    )

/**
 * Shared monotonic ramp behind both the edge fade and header collapse: `0f` at rest at the very
 * top or in negative overscroll, ramping linearly to `1f` once the content has scrolled by
 * [rampPx] pixels (or past the first item), and clamped to `[0f, 1f]`.
 */
internal fun quietScrollRampProgress(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    rampPx: Float = QuietGlassDefaults.scrollEdgeRampPx,
): Float {
    if (firstVisibleItemIndex <= 0 && firstVisibleItemScrollOffset <= 0) return 0f
    if (rampPx.isNaN()) return 0f
    if (rampPx <= 0f) return 1f
    val distance =
        if (firstVisibleItemIndex > 0) {
            rampPx
        } else {
            firstVisibleItemScrollOffset.toFloat()
        }
    return (distance / rampPx).coerceIn(0f, 1f)
}

/** Maps a scroll position to the edge-fade strength using the shared [quietScrollRampProgress]. */
internal fun quietScrollEdgeAlpha(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    rampPx: Float = QuietGlassDefaults.scrollEdgeRampPx,
): Float = quietScrollRampProgress(firstVisibleItemIndex, firstVisibleItemScrollOffset, rampPx)

/**
 * Header collapse progress in `[0f, 1f]` from the list's first visible item; it is the same
 * shared ramp as [quietScrollEdgeAlpha], so the title collapse and soft edge fade stay in lockstep.
 */
internal fun quietHeaderCollapseProgress(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    thresholdPx: Float = QuietGlassDefaults.scrollEdgeRampPx,
): Float = quietScrollRampProgress(firstVisibleItemIndex, firstVisibleItemScrollOffset, thresholdPx)

/**
 * Header collapse progress from a pixel scroll offset. Zero or negative overscroll (top bounce)
 * clamps to `0f` so no band is ever painted for a bounce; at or beyond [thresholdPx] it is `1f`.
 */
internal fun quietHeaderCollapseProgress(
    scrollOffsetPx: Float,
    thresholdPx: Float = QuietGlassDefaults.scrollEdgeRampPx,
): Float {
    if (scrollOffsetPx.isNaN() || scrollOffsetPx <= 0f) return 0f
    if (thresholdPx.isNaN() || thresholdPx <= 0f) return 1f
    return (scrollOffsetPx / thresholdPx).coerceIn(0f, 1f)
}

/**
 * Chooses the edge treatment: nothing while at rest or bouncing at the top, a crisp static
 * separator under reduced motion, and the soft background fade otherwise.
 */
internal fun quietHeaderEdgeTreatment(
    progress: Float,
    reducedMotion: Boolean,
): QuietHeaderEdgeTreatment =
    when {
        quietHeaderCollapseClamp(progress) <= 0f -> QuietHeaderEdgeTreatment.NONE
        reducedMotion -> QuietHeaderEdgeTreatment.STATIC_SEPARATOR
        else -> QuietHeaderEdgeTreatment.SOFT_FADE
    }

/** Reduced-motion separator opacity: snaps to fully opaque as soon as content scrolls under chrome. */
internal fun quietHeaderSeparatorAlpha(
    progress: Float,
    reducedMotion: Boolean,
): Float =
    if (quietHeaderEdgeTreatment(progress, reducedMotion) == QuietHeaderEdgeTreatment.STATIC_SEPARATOR) {
        1f
    } else {
        0f
    }
