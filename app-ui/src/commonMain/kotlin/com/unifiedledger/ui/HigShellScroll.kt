package com.unifiedledger.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * D-S2-6 (spec §9.1/§9.2): the scroll accumulator the HIG shell folds the content area's scrolling
 * into. It is deliberately NOT a gesture detector and it touches no screen file: the shell installs
 * one [NestedScrollConnection] around the content slot, hands every consumed delta here, and reads the
 * two derived facts — the toolbar's inline form (§9.1, ≥ 36dp) and the Tab bar's minimized form (§9.2,
 * > 120dp) — from the same number.
 *
 * One direction only: [onScroll] takes a positive delta for "the content moved up by this many
 * pixels", accumulates it and clamps the total into `0f..Infinity`. Scrolling back up therefore
 * returns the total towards zero, and reaching it resets both derived forms to their resting state
 * (§9.1/§9.2 「回到顶部恢复」). Both reads are snapshot state, so the shell recomposes when a form
 * flips and never once per pixel: a caller reads the two booleans, not the float.
 */
class HigShellScroll {
    /** 累计滚动量（dp 等价像素），夹紧到 `0f..Infinity`. */
    var accumulated: Float by mutableFloatStateOf(0f)
        private set

    /** §9.1：滚动 ≥ 36dp 后工具栏转内联底. */
    val toolbarInline: Boolean get() = accumulated >= TOOLBAR_INLINE_DP

    /** §9.2：内容滚动 > 120dp 后 Tab 栏最小化. */
    val tabMinimized: Boolean get() = accumulated > TAB_MINIMIZED_DP

    /** Folds one consumed scroll delta; a downward (negative) delta unwinds the total, never below zero. */
    fun onScroll(delta: Float) {
        if (delta.isNaN()) return
        accumulated = (accumulated + delta).coerceIn(0f, Float.POSITIVE_INFINITY)
    }

    /** 回顶：两个形态都复位（§9.1/§9.2）. */
    fun reset() {
        accumulated = 0f
    }

    companion object {
        /** §9.1 的工具栏内联阈值. */
        const val TOOLBAR_INLINE_DP: Float = 36f

        /** §9.2 的 Tab 栏最小化阈值. */
        const val TAB_MINIMIZED_DP: Float = 120f
    }
}

/**
 * The shell's one [NestedScrollConnection] (D-S2-6): it observes what the content slot already
 * consumed and never consumes anything itself, so a screen's own fling, overscroll and dragging are
 * byte-for-byte unchanged. Compose reports a consumed `y` of `-dy` for an upward drag, so the
 * accumulator is fed `-consumed.y`.
 */
internal class HigShellNestedScrollConnection(
    private val scroll: HigShellScroll,
) : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        scroll.onScroll(-consumed.y)
        return Offset.Zero
    }
}
