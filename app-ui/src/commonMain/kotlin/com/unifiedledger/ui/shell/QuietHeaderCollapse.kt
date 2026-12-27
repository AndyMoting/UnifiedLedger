package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Fixed diameter of the avatar and top-right action orbs; header collapse never scales them. */
internal val QUIET_HEADER_CONTROL_SIZE: Dp = QuietGlassDefaults.iconButtonSize

/** Horizontal margin between the viewport edge and the floating top chrome controls. */
internal val QUIET_HEADER_CONTROL_MARGIN: Dp = 16.dp

/** Minimum clear gap between a fixed chrome control and the collapsing title column. */
internal val QUIET_HEADER_CONTROL_GAP: Dp = 8.dp

/**
 * Side inset applied inside the 16.dp padded tab list so the title column starts and ends clear of
 * the 38.dp avatar / action orbs while keeping a visible gap.
 */
internal val QUIET_HEADER_TITLE_SIDE_PADDING: Dp =
    QUIET_HEADER_CONTROL_SIZE + QUIET_HEADER_CONTROL_GAP

/** Horizontal content padding of every tab list (mirrors the shell avatar margin). */
internal const val QUIET_TAB_LIST_PADDING_DP: Float = 16f

/** Conservative per-character em widths used only for header layout decisions. */
internal const val QUIET_HEADER_CJK_EM_WIDTH: Float = 1.0f
internal const val QUIET_HEADER_LATIN_EM_WIDTH: Float = 0.62f
internal const val QUIET_HEADER_SPACE_EM_WIDTH: Float = 0.30f

/** Font scale from which a header title gets its own dedicated line. */
internal const val QUIET_HEADER_DEDICATED_LINE_FONT_SCALE: Float = 1.3f

/** Headline medium size used by the ledger month bar title. */
internal const val QUIET_HEADER_MONTH_TITLE_FONT_SP: Float = 24f

/** Two 36dp month arrows plus the 16dp dropdown chevron and its 4dp gap. */
internal const val QUIET_HEADER_MONTH_ARROW_RESERVED_WIDTH_DP: Float = 92f

internal const val QUIET_HEADER_INLINE_MAX_LINES: Int = 2
internal const val QUIET_HEADER_DEDICATED_LINE_MAX_LINES: Int = 3

/** Normal-mode large title shrink at full collapse. */
internal const val QUIET_HEADER_COLLAPSE_SCALE: Float = 0.18f

/** Normal-mode compact title starting scale before it settles to 1f. */
internal const val QUIET_HEADER_COMPACT_SCALE: Float = 0.08f

/** Line height of the compact header title at font scale 1.0 (mirrors `titleLarge`). */
internal val QUIET_COMPACT_HEADER_TITLE_LINE_HEIGHT: Dp = 24.dp

/** Breathing room between the compact header title slot and the bottom of the top scroll edge. */
internal val QUIET_SCROLL_EDGE_TITLE_GAP: Dp = 2.dp

/** Progress threshold where reduced motion swaps large and compact titles without a fade. */
internal const val QUIET_HEADER_REDUCED_SWITCH_PROGRESS: Float = 0.5f

/** Clamps any progress into `[0f, 1f]`, treating NaN as resting state. */
internal fun quietHeaderCollapseClamp(progress: Float): Float = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)

/**
 * Large header title opacity: `1f` at rest, fading to `0f` by half collapse so the large and
 * compact copies of the single title source are never both visible at once.
 */
internal fun quietHeaderLargeTitleAlpha(progress: Float): Float = (1f - 2f * quietHeaderCollapseClamp(progress)).coerceIn(0f, 1f)

/** Compact chrome title opacity: appears only after the large title has fully faded out. */
internal fun quietHeaderCompactTitleAlpha(progress: Float): Float = (2f * quietHeaderCollapseClamp(progress) - 1f).coerceIn(0f, 1f)

/** Large title shrink factor across the collapse ramp. */
internal fun quietHeaderLargeTitleScale(progress: Float): Float = 1f - QUIET_HEADER_COLLAPSE_SCALE * quietHeaderCollapseClamp(progress)

/** Compact title settles from a slightly smaller scale to `1f` as it fades in. */
internal fun quietHeaderCompactTitleScale(progress: Float): Float = 1f - QUIET_HEADER_COMPACT_SCALE * (1f - quietHeaderCompactTitleAlpha(progress))

/** Reduced-motion large title opacity: crisp swap at half collapse, never a fade. */
internal fun quietHeaderLargeTitleAlpha(
    progress: Float,
    reducedMotion: Boolean,
): Float =
    if (reducedMotion) {
        if (quietHeaderCollapseClamp(progress) < QUIET_HEADER_REDUCED_SWITCH_PROGRESS) 1f else 0f
    } else {
        quietHeaderLargeTitleAlpha(progress)
    }

/** Reduced-motion compact title opacity: crisp swap at half collapse, never a fade. */
internal fun quietHeaderCompactTitleAlpha(
    progress: Float,
    reducedMotion: Boolean,
): Float =
    if (reducedMotion) {
        if (quietHeaderCollapseClamp(progress) >= QUIET_HEADER_REDUCED_SWITCH_PROGRESS) 1f else 0f
    } else {
        quietHeaderCompactTitleAlpha(progress)
    }

/** Reduced motion keeps the large title statically sized (no shrink travel). */
internal fun quietHeaderLargeTitleScale(
    progress: Float,
    reducedMotion: Boolean,
): Float = if (reducedMotion) 1f else quietHeaderLargeTitleScale(progress)

/** Reduced motion keeps the compact title statically sized (no shrink travel). */
internal fun quietHeaderCompactTitleScale(
    progress: Float,
    reducedMotion: Boolean,
): Float = if (reducedMotion) 1f else quietHeaderCompactTitleScale(progress)

/** Conservative width estimate for a header title, used to pick inline vs dedicated-line layout. */
internal fun quietHeaderEstimatedTextWidthDp(
    text: String,
    fontSizeSp: Float,
): Float {
    if (text.isEmpty() || fontSizeSp <= 0f) return 0f
    var width = 0f
    for (char in text) {
        val em =
            when {
                char == ' ' -> QUIET_HEADER_SPACE_EM_WIDTH
                char.code < 0x2E80 -> QUIET_HEADER_LATIN_EM_WIDTH
                else -> QUIET_HEADER_CJK_EM_WIDTH
            }
        width += em * fontSizeSp
    }
    return width
}

/**
 * True when the month title should move to its own line instead of sharing the row with its
 * arrows: large fonts, missing width or a rendered label wider than the inline slot.
 */
internal fun quietHeaderDedicatedLineRequired(
    inlineContentWidthDp: Float,
    title: String,
    fontSizeSp: Float,
    fontScale: Float,
    reservedInlineWidthDp: Float,
    gapDp: Float = QUIET_HEADER_CONTROL_GAP.value,
): Boolean {
    if (!inlineContentWidthDp.isFinite() || inlineContentWidthDp <= 0f) return true
    if (!fontScale.isFinite() || fontScale >= QUIET_HEADER_DEDICATED_LINE_FONT_SCALE) return true
    val available = inlineContentWidthDp - reservedInlineWidthDp - gapDp
    if (available <= 0f) return true
    val estimated = quietHeaderEstimatedTextWidthDp(title, fontSizeSp * fontScale.coerceAtLeast(0f))
    return estimated > available
}

/** Horizontal geometry of the fixed top chrome controls and the title column between them. */
@Immutable
internal data class QuietHeaderControlLayout(
    val titleStartDp: Float,
    val titleEndDp: Float,
    val startControlStartDp: Float,
    val startControlEndDp: Float,
    val endControlStartDp: Float,
    val endControlEndDp: Float,
) {
    val titleWidthDp: Float get() = (titleEndDp - titleStartDp).coerceAtLeast(0f)

    /** True when the title column cannot fit strictly between the fixed controls. */
    val titleOverlapsControls: Boolean
        get() =
            titleEndDp <= titleStartDp ||
                titleStartDp < startControlEndDp ||
                titleEndDp > endControlStartDp
}

/**
 * Pure geometry for a viewport: the avatar and right action keep their fixed size and margins at
 * every font scale, and the title column is inset clear of both by at least the control gap.
 */
internal fun quietHeaderControlLayout(
    viewportWidthDp: Float,
    listSidePaddingDp: Float = QUIET_TAB_LIST_PADDING_DP,
    controlMarginDp: Float = QUIET_HEADER_CONTROL_MARGIN.value,
    controlSizeDp: Float = QUIET_HEADER_CONTROL_SIZE.value,
    gapDp: Float = QUIET_HEADER_CONTROL_GAP.value,
): QuietHeaderControlLayout {
    val width = viewportWidthDp.coerceAtLeast(0f)
    val startStart = controlMarginDp
    val startEnd = controlMarginDp + controlSizeDp
    val endEnd = width - controlMarginDp
    val endStart = endEnd - controlSizeDp
    val titleStart = maxOf(listSidePaddingDp, startEnd + gapDp)
    val titleEnd = minOf(width - listSidePaddingDp, endStart - gapDp)
    return QuietHeaderControlLayout(
        titleStartDp = titleStart,
        titleEndDp = titleEnd,
        startControlStartDp = startStart,
        startControlEndDp = startEnd,
        endControlStartDp = endStart,
        endControlEndDp = endEnd,
    )
}

/**
 * Per-tab header state: each of the four tabs owns its title and collapse progress slot, so
 * switching tabs can never inherit the previously visible tab's collapse offset.
 */
@Stable
internal class QuietHeaderState {
    private var ledgerTitle by mutableStateOf("")
    private var calendarTitle by mutableStateOf("")
    private var insightsTitle by mutableStateOf("")
    private var assetsTitle by mutableStateOf("")
    private var ledgerProgress by mutableFloatStateOf(0f)
    private var calendarProgress by mutableFloatStateOf(0f)
    private var insightsProgress by mutableFloatStateOf(0f)
    private var assetsProgress by mutableFloatStateOf(0f)

    fun title(tab: DarkShellTab): String =
        when (tab) {
            DarkShellTab.LEDGER -> ledgerTitle
            DarkShellTab.CALENDAR -> calendarTitle
            DarkShellTab.INSIGHTS -> insightsTitle
            DarkShellTab.ASSETS -> assetsTitle
        }

    fun progress(tab: DarkShellTab): Float =
        when (tab) {
            DarkShellTab.LEDGER -> ledgerProgress
            DarkShellTab.CALENDAR -> calendarProgress
            DarkShellTab.INSIGHTS -> insightsProgress
            DarkShellTab.ASSETS -> assetsProgress
        }

    fun updateTitle(
        tab: DarkShellTab,
        title: String,
    ) {
        when (tab) {
            DarkShellTab.LEDGER -> if (ledgerTitle != title) ledgerTitle = title
            DarkShellTab.CALENDAR -> if (calendarTitle != title) calendarTitle = title
            DarkShellTab.INSIGHTS -> if (insightsTitle != title) insightsTitle = title
            DarkShellTab.ASSETS -> if (assetsTitle != title) assetsTitle = title
        }
    }

    fun updateProgress(
        tab: DarkShellTab,
        progress: Float,
    ) {
        val clamped = quietHeaderCollapseClamp(progress)
        when (tab) {
            DarkShellTab.LEDGER -> if (ledgerProgress != clamped) ledgerProgress = clamped
            DarkShellTab.CALENDAR -> if (calendarProgress != clamped) calendarProgress = clamped
            DarkShellTab.INSIGHTS -> if (insightsProgress != clamped) insightsProgress = clamped
            DarkShellTab.ASSETS -> if (assetsProgress != clamped) assetsProgress = clamped
        }
    }

    fun update(
        tab: DarkShellTab,
        title: String,
        progress: Float,
    ) {
        updateTitle(tab, title)
        updateProgress(tab, progress)
    }

    fun reset(tab: DarkShellTab) {
        updateProgress(tab, 0f)
    }
}

/**
 * Saves and restores all four per-tab header slots (title and collapse progress) so configuration
 * or orientation changes never flash an empty compact title or lose the collapse offset.
 */
internal val QuietHeaderStateSaver: Saver<QuietHeaderState, Any> =
    listSaver<QuietHeaderState, String>(
        save = { state ->
            DarkShellTab.entries.flatMap { tab ->
                listOf(state.title(tab), state.progress(tab).toString())
            }
        },
        restore = { saved ->
            QuietHeaderState().apply {
                DarkShellTab.entries.forEachIndexed { index, tab ->
                    val title = saved.getOrNull(index * 2).orEmpty()
                    val progress = saved.getOrNull(index * 2 + 1)?.toFloatOrNull() ?: 0f
                    update(tab, title, progress)
                }
            }
        },
    )

/**
 * Applies the large-header collapse transform in the draw phase: the title fades and shrinks with
 * scroll progress, and reduced motion swaps it crisply without scale travel.
 */
@Composable
internal fun Modifier.quietCollapsingHeaderTransform(progress: () -> Float): Modifier {
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    return graphicsLayer {
        val collapsed = quietHeaderCollapseClamp(progress())
        alpha = quietHeaderLargeTitleAlpha(collapsed, reducedMotion)
        val scale = quietHeaderLargeTitleScale(collapsed, reducedMotion)
        scaleX = scale
        scaleY = scale
        transformOrigin = TransformOrigin(0.5f, 0.5f)
    }
}

/** Single large-header title source for a tab; wraps instead of overlapping fixed controls. */
@Composable
internal fun QuietCollapsingHeaderTitle(
    text: String,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color? = null,
    style: TextStyle? = null,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = QUIET_HEADER_INLINE_MAX_LINES,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = color ?: colors.ink,
        style = style ?: DarkLedgerTheme.textStyles.headlineMedium,
        textAlign = textAlign,
        maxLines = maxLines,
        softWrap = true,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.quietCollapsingHeaderTransform(progress),
    )
}

/** Compact top-chrome title that fades in as the large header collapses behind the soft edge. */
@Composable
internal fun QuietCompactHeaderTitle(
    title: String,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    if (title.isEmpty()) return
    val colors = DarkLedgerTheme.colors
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    Box(
        modifier = modifier.heightIn(min = QUIET_HEADER_CONTROL_SIZE),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val collapsed = quietHeaderCollapseClamp(progress())
                        alpha = quietHeaderCompactTitleAlpha(collapsed, reducedMotion)
                        val scale = quietHeaderCompactTitleScale(collapsed, reducedMotion)
                        scaleX = scale
                        scaleY = scale
                    },
        )
    }
}
