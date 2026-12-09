package com.unifiedledger.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

/**
 * The HIG corner ladder in the five Material3 shape slots (spec §6.2: 8 分段选中态 / 12 列表卡片、
 * 图标底、输入框、横幅、菜单项容器 / 16 汇总卡片、Sheet 卡片、大分组 / 34 菜单、alert、中号 Sheet /
 * 38 Sheet 顶、抽屉内角、模态父视图). The values come from [UiRadii] so the ladder has one home.
 *
 * Only the five slot radii live here; a component's own capsule radius (31/27/25/24/22/18/17/14/10/7/4/2)
 * is taken from its component table when that component lands (§6.2 「照组件表取」).
 */
object HigShape {
    private val radii = UiRadii()

    /** The five Material3 shape slots, mapped onto the spec ladder. */
    val shapes: Shapes =
        Shapes(
            extraSmall = RoundedCornerShape(radii.segment),
            small = RoundedCornerShape(radii.listCard),
            medium = RoundedCornerShape(radii.groupedCard),
            large = RoundedCornerShape(radii.menu),
            extraLarge = RoundedCornerShape(radii.sheet),
        )
}
