package com.unifiedledger.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The eleven HIG type roles as one pure value (spec `docs/specs/archive/2026-12-09-android-hig-visual-system-design.md`
 * §5; D-374 item 1). The token layer carries an instance so a screen can read a role by name instead of
 * a literal size, and both design families publish the scale their own text actually renders at:
 * [HigType.scale] for the HIG family and [p8TypeScale] — the untouched Material3 default the P8 family
 * already renders through `MaterialTheme.typography` — for the P8 family.
 */
data class UiTypeScale(
    /** 页面大标题. */
    val largeTitle: TextStyle,
    /** 详情金额、金额框. */
    val title1: TextStyle,
    /** 卡片主数值（结余/净资产）. */
    val title2: TextStyle,
    /** 卡片标题. */
    val title3: TextStyle,
    /** 按钮、强调、工具栏标题. */
    val headline: TextStyle,
    /** 列表主文案. */
    val body: TextStyle,
    /** 搜索框、输入框. */
    val callout: TextStyle,
    /** 次级说明、单选行. */
    val subhead: TextStyle,
    /** 时间、辅助事实、横幅. */
    val footnote: TextStyle,
    /** 分类角标、汇总小标. */
    val caption1: TextStyle,
    /** Tab 标签. */
    val caption2: TextStyle,
) {
    companion object {
        /**
         * Reads the eleven roles off [typography] through the spec's Compose-slot column, in the one
         * direction the P8 family needs: its roles ARE the current Material3 slots, so copying them
         * keeps every existing size, line height and weight byte-identical.
         */
        fun from(typography: Typography): UiTypeScale =
            UiTypeScale(
                largeTitle = typography.displaySmall,
                title1 = typography.headlineLarge,
                title2 = typography.headlineMedium,
                title3 = typography.headlineSmall,
                headline = typography.titleLarge,
                body = typography.bodyLarge,
                callout = typography.bodyMedium,
                subhead = typography.bodySmall,
                footnote = typography.labelLarge,
                caption1 = typography.labelMedium,
                caption2 = typography.labelSmall,
            )
    }
}

/**
 * The HIG family's type scale (spec §5): system font, `sp` sizes that follow the system font scale,
 * and tabular figures on the two amount roles (§3.5). The line-height, weight and slot columns come
 * from the spec table verbatim.
 */
object HigType {
    /** The eleven roles at their spec sizes; the amount roles carry tabular figures. */
    val scale: UiTypeScale =
        UiTypeScale(
            largeTitle = higRole(34, 41, FontWeight.Bold),
            title1 = higRole(28, 34, FontWeight.Bold, tabular = true),
            title2 = higRole(22, 28, FontWeight.Bold, tabular = true),
            title3 = higRole(20, 25, FontWeight.SemiBold),
            headline = higRole(17, 22, FontWeight.SemiBold),
            body = higRole(17, 22, FontWeight.Normal),
            callout = higRole(16, 21, FontWeight.Normal),
            subhead = higRole(15, 20, FontWeight.Normal),
            footnote = higRole(13, 18, FontWeight.Normal),
            caption1 = higRole(12, 16, FontWeight.Normal),
            caption2 = higRole(11, 13, FontWeight.Normal),
        )

    /**
     * The same eleven roles in the Material3 slots the spec names, so a screen that keeps writing
     * `MaterialTheme.typography.*` renders the HIG sizes under the HIG family without a rewrite.
     */
    val typography: Typography =
        Typography(
            displaySmall = scale.largeTitle,
            headlineLarge = scale.title1,
            headlineMedium = scale.title2,
            headlineSmall = scale.title3,
            titleLarge = scale.headline,
            bodyLarge = scale.body,
            bodyMedium = scale.callout,
            bodySmall = scale.subhead,
            labelLarge = scale.footnote,
            labelMedium = scale.caption1,
            labelSmall = scale.caption2,
        )
}

/**
 * The P8 family's type scale: the untouched Material3 default typography the current shell renders.
 * Copying it role by role is what keeps the P8 family's text output identical after the token layer
 * starts carrying a type scale (spec §3.2: the P8 branch does not set `typography`).
 */
internal val p8TypeScale: UiTypeScale = UiTypeScale.from(Typography())

/** One §5 role: size, line height, weight, and the tabular figures the amount roles require. */
private fun higRole(
    fontSizeSp: Int,
    lineHeightSp: Int,
    weight: FontWeight,
    tabular: Boolean = false,
): TextStyle =
    TextStyle(
        fontSize = fontSizeSp.sp,
        lineHeight = lineHeightSp.sp,
        fontWeight = weight,
        fontFeatureSettings = if (tabular) "tnum" else null,
    )
