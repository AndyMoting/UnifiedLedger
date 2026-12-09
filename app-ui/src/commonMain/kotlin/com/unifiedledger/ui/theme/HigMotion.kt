package com.unifiedledger.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing

/**
 * The HIG motion constants (spec §8.1; D-374 item 1): one shared curve, the linear curve the opacity
 * transitions use, and every duration the spec names in milliseconds. Values are the spec table's,
 * not Apple's runtime numbers.
 *
 * Degradation is the platform's, not a token's: when the platform reports that animators are disabled
 * every transition completes immediately and the back progress drives no displacement (§8.1), so no
 * caller is expected to read a flag here.
 */
object HigMotion {
    /** 统一曲线 `cubic-bezier(.32, .72, 0, 1)`. */
    val standard: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** 透明度过渡用的线性曲线. */
    val linear: Easing = LinearEasing

    /** 推入. */
    const val PUSH_MS: Int = 460

    /** 模态（Sheet 全屏态）上滑下限. */
    const val MODAL_MS: Int = 460

    /** 模态（Sheet 全屏态）上滑上限. */
    const val MODAL_CEILING_MS: Int = 500

    /** 抽屉. */
    const val DRAWER_MS: Int = 460

    /** Tab 切换淡入. */
    const val TAB_FADE_IN_MS: Int = 240

    /** Tab 切换时离开的页再过多久隐藏. */
    const val TAB_FADE_OUT_MS: Int = 200

    /** 折叠体展开（`grid-template-rows 0fr → 1fr`）. */
    const val COLLAPSE_MS: Int = 320

    /** 折叠头箭头旋转. */
    const val COLLAPSE_ARROW_MS: Int = 280

    /** 周期切换（±18dp 位移 + 淡入）. */
    const val PERIOD_SWITCH_MS: Int = 320

    /** 金额滚动（终值先落位）. */
    const val AMOUNT_ROLL_MS: Int = 560

    /** 占比条生长. */
    const val BAR_GROWTH_MS: Int = 800

    /** 占比条逐项延迟. */
    const val BAR_STAGGER_MS: Int = 70

    /** 趋势柱生长. */
    const val TREND_GROWTH_MS: Int = 800

    /** 进度条生长. */
    const val PROGRESS_GROWTH_MS: Int = 900

    /** 新行高亮. */
    const val NEW_ROW_HIGHLIGHT_MS: Int = 900

    /** toast 位移. */
    const val TOAST_MOVE_MS: Int = 500

    /** toast 透明度. */
    const val TOAST_FADE_MS: Int = 250
}
