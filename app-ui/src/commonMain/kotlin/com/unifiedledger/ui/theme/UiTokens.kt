package com.unifiedledger.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.glass.HigGlassLevel

/**
 * Which visual family a composition renders (spec §3.2; D-374 item 1). [P8] is the default and keeps
 * every existing call site's output identical; Android's composition root selects [HIG] explicitly.
 * This flag is orthogonal to `UiPresentationProfile`: the profile decides what is SAID (D-369) and
 * the design family decides how it LOOKS — neither is derived from the other.
 */
enum class UiDesignFamily {
    P8,
    HIG,
}

/** The design family in force; provided by [com.unifiedledger.ui.P503App] from its argument. */
val LocalUiDesignFamily = staticCompositionLocalOf { UiDesignFamily.P8 }

/**
 * The §6.1 spacing ladder (8pt grid): the values a screen uses for icon-to-text, intra-group, row,
 * page-edge, section, large-group, page-level, empty-state and minimum-touch gaps.
 */
data class UiSpacing(
    /** 图标与文字. */
    val s4: Dp = 4.dp,
    /** 组内. */
    val s8: Dp = 8.dp,
    /** 行内间距、控件间. */
    val s12: Dp = 12.dp,
    /** 页面边距、卡片内边距. */
    val s16: Dp = 16.dp,
    /** 分区间. */
    val s20: Dp = 20.dp,
    /** 大分组. */
    val s24: Dp = 24.dp,
    /** 页面级. */
    val s32: Dp = 32.dp,
    /** 空态. */
    val s40: Dp = 40.dp,
    /** Android 最小触高. */
    val s48: Dp = 48.dp,
)

/**
 * The §6.2 corner ladder: the five radii the theme's Material3 shape slots consume plus the capsule
 * value. A component's own smaller capsule radius is taken from its component table when that
 * component lands (§6.2 「照组件表取」).
 */
data class UiRadii(
    /** 分段选中态. */
    val segment: Dp = 8.dp,
    /** 列表卡片、图标底、输入框、横幅、菜单项容器. */
    val listCard: Dp = 12.dp,
    /** 汇总卡片、Sheet 卡片、大分组. */
    val groupedCard: Dp = 16.dp,
    /** 菜单、alert/操作菜单、中号 Sheet. */
    val menu: Dp = 34.dp,
    /** Sheet 顶、抽屉内角、模态父视图. */
    val sheet: Dp = 38.dp,
    /** 胶囊（按钮、Tab 栏、玻璃控件）. */
    val capsule: Dp = 999.dp,
)

/**
 * The §6.3 layout sizes the foundation publishes: the system-bar heights, the large-title toolbar
 * total, the Tab bar's control/glass/total heights and margins, the row heights, the button, FAB and
 * bottom-accessory sizes, the Sheet grabber, the platform touch minimums, the drawer width and the
 * content bottom inset that clears the Tab bar and the FAB.
 */
data class UiSizes(
    /** 状态栏（示意；实现取系统 insets）. */
    val statusBar: Dp = 54.dp,
    /** 导航栏. */
    val navigationBar: Dp = 54.dp,
    /** 大标题工具栏总高（导航 54 + 大标题区）. */
    val largeTitleToolbar: Dp = 125.dp,
    /** Tab 栏控件高. */
    val tabControl: Dp = 54.dp,
    /** Tab 栏玻璃总高. */
    val tabGlass: Dp = 62.dp,
    /** Tab 栏含安全区总高. */
    val tabTotal: Dp = 95.dp,
    /** Tab 栏距底. */
    val tabBottomMargin: Dp = 25.dp,
    /** Tab 栏左右. */
    val tabSideMargin: Dp = 16.dp,
    /** 列表常规行. */
    val rowRegular: Dp = 52.dp,
    /** 列表高行. */
    val rowTall: Dp = 68.dp,
    /** 大号按钮高. */
    val buttonLarge: Dp = 50.dp,
    /** 中号按钮高. */
    val buttonMedium: Dp = 34.dp,
    /** 小号按钮高. */
    val buttonSmall: Dp = 28.dp,
    /** FAB（记一笔）56×56. */
    val fab: Dp = 56.dp,
    /** 底部 accessory 高. */
    val accessory: Dp = 44.dp,
    /** Sheet 抓取条宽. */
    val grabberWidth: Dp = 58.dp,
    /** Sheet 抓取条高. */
    val grabberHeight: Dp = 4.dp,
    /** Sheet 抓取条顶部间距. */
    val grabberTop: Dp = 5.dp,
    /** Android 最小触高. */
    val minTouchTarget: Dp = 48.dp,
    /** 触高下限. */
    val touchLowerBound: Dp = 44.dp,
    /** 抽屉宽度. */
    val drawerWidth: Dp = 326.dp,
    /** 内容区滚动到底部预留（Tab 栏与 FAB 的避让）. */
    val contentBottomInset: Dp = 120.dp,
)

/**
 * The one semantic token layer the screens read (spec §3.1; D-374 items 1/5). The first sixteen
 * members keep `P8Palette`'s exact names and types, so a screen that used to read the P8 palette
 * reads [LocalUiTokens] without knowing which family produced the instance. The roles above them are
 * the HIG role set of §4–§7.
 *
 * Absolute amounts never depend on these tokens: they are presentation only, and a failure path is
 * never routed through a color.
 */
data class UiTokens(
    /** 页面底色. */
    val page: Color,
    /** 分组卡底色. */
    val card: Color,
    /** 分组卡圆角. */
    val cardRadius: Dp,
    /** 底栏胶囊底色. */
    val dock: Color,
    /** 底栏胶囊圆角. */
    val dockRadius: Dp,
    /** dock 系描边；浅色下同时是小控件描边. */
    val stroke: Color,
    /** 组内分隔线. */
    val divider: Color,
    /** 主文本. */
    val onSurface: Color,
    /** 次级文本. */
    val onSurfaceVariant: Color,
    /** 仅占位文字. */
    val disabledFaint: Color,
    /** 强调色：Tab 选中文字、进度条. */
    val accent: Color,
    /** Tab 选中底. */
    val accentSelectedBackground: Color,
    /** 负值/支出. */
    val expense: Color,
    /** 收入/正向. */
    val income: Color,
    /** 分类圆图标底色. */
    val categoryTints: List<Color>,
    /** 分类圆图标上的字形深字. */
    val categoryGlyph: Color,
    /** 非分组页面底. */
    val bgPrimary: Color,
    /** 次级底. */
    val bgSecondary: Color,
    /** 三级底. */
    val bgTertiary: Color,
    /** 页面底（分组）. */
    val grouped: Color,
    /** 列表卡片、汇总卡片. */
    val grouped2: Color,
    /** 卡片内次级分组. */
    val grouped3: Color,
    /** 主文字、金额中性色. */
    val label: Color,
    /** 次级文字. */
    val label2: Color,
    /** 三级文字、禁用. */
    val label3: Color,
    /** 分隔、极弱. */
    val label4: Color,
    /** 行间分隔. */
    val separator: Color,
    /** 玻璃描边（实色回退）. */
    val separatorOpaque: Color,
    /** 图标底、选中胶囊. */
    val fill1: Color,
    /** 搜索框、灰色按钮. */
    val fill2: Color,
    /** 输入底、骨架. */
    val fill3: Color,
    /** 按压态. */
    val fill4: Color,
    /** 主操作、选中、链接. */
    val tint: Color,
    /** 主色文字（可读性值）. */
    val tintInk: Color,
    /** 填充按钮底. */
    val tintFill: Color,
    /** FAB 投影. */
    val tintShadow: Color,
    /** 收入图标与底. */
    val positive: Color,
    /** 收入文字. */
    val positiveInk: Color,
    /** 破坏性底. */
    val negative: Color,
    /** 破坏性文字. */
    val negativeInk: Color,
    /** 警告文字. */
    val warningInk: Color,
    /** 角标底（白字 ≥4.5:1）. */
    val badgeBg: Color,
    /** §4.3 的八槽分类色板. */
    val categorySlots: List<Color>,
    /** 图表序列色. */
    val chartSeries: List<Color>,
    /** 玻璃档位（§7.1）. */
    val glassLevel: HigGlassLevel,
    /** 字号阶梯（§5）. */
    val type: UiTypeScale,
    /**
     * 该实例对应的外观是否深色。HIG 适配器按 §4/§7 的浅/深两列取值；P8 适配器同样携带真实值，
     * 因为 P8 玻璃路径不加 §7.2 的色底、不消费该字段.
     */
    val dark: Boolean,
    /** §6.1 间距阶梯. */
    val spacing: UiSpacing = UiSpacing(),
    /** §6.2 圆角阶梯. */
    val radii: UiRadii = UiRadii(),
    /** §6.3 尺寸阶梯. */
    val sizes: UiSizes = UiSizes(),
)

/**
 * The P8 adapter (spec §3.1; D-374 决定 1): the sixteen frozen `P8Palette` fields land value for value,
 * so the P8 design family renders exactly what it rendered before. The HIG roles it must also carry
 * take the P8 value with the nearest meaning; no P8 screen reads an appended role, so their choice
 * cannot change a P8 render. [dark] tags the appearance instance the palette was selected for.
 */
fun p8Tokens(
    palette: P8Palette,
    dark: Boolean = false,
): UiTokens =
    UiTokens(
        page = palette.page,
        card = palette.card,
        cardRadius = palette.cardRadius,
        dock = palette.dock,
        dockRadius = palette.dockRadius,
        stroke = palette.stroke,
        divider = palette.divider,
        onSurface = palette.onSurface,
        onSurfaceVariant = palette.onSurfaceVariant,
        disabledFaint = palette.disabledFaint,
        accent = palette.accent,
        accentSelectedBackground = palette.accentSelectedBackground,
        expense = palette.expense,
        income = palette.income,
        categoryTints = palette.categoryTints,
        categoryGlyph = palette.categoryGlyph,
        bgPrimary = palette.card,
        bgSecondary = palette.page,
        bgTertiary = palette.card,
        grouped = palette.page,
        grouped2 = palette.card,
        grouped3 = palette.page,
        label = palette.onSurface,
        label2 = palette.onSurfaceVariant,
        label3 = palette.disabledFaint,
        label4 = palette.divider,
        separator = palette.divider,
        separatorOpaque = palette.stroke,
        fill1 = palette.accentSelectedBackground,
        fill2 = palette.divider,
        fill3 = palette.divider,
        fill4 = palette.divider,
        tint = palette.accent,
        tintInk = palette.accent,
        tintFill = palette.accent,
        tintShadow = palette.accent.copy(alpha = 0.35f),
        positive = palette.income,
        positiveInk = palette.income,
        negative = palette.expense,
        negativeInk = palette.expense,
        warningInk = palette.expense,
        badgeBg = palette.expense,
        categorySlots = eightSlots(palette.categoryTints),
        chartSeries = palette.categoryTints,
        glassLevel = HigGlassLevel.Default,
        type = p8TypeScale,
        dark = dark,
    )

/**
 * The one token read point for the screens (spec §3.1): whichever design family produced the instance
 * is what a screen reads — the screens never branch on the family for a colour, a type size or a
 * shape. The default mirrors the pre-existing P8 composition-local default, so an un-provided
 * composition still renders the frozen P8 dark instance.
 */
val LocalUiTokens = staticCompositionLocalOf { p8Tokens(p8DarkPalette()) }

/**
 * The token instance for one design family at one appearance. Pure, so the theme wrapper and the
 * tests share exactly one dispatch: the family selects the adapter and nothing else does.
 */
internal fun uiTokensFor(
    designFamily: UiDesignFamily,
    dark: Boolean,
    level: HigGlassLevel = HigGlassLevel.Default,
): UiTokens =
    when (designFamily) {
        UiDesignFamily.P8 -> p8Tokens(if (dark) p8DarkPalette() else p8LightPalette(), dark)
        UiDesignFamily.HIG -> higTokens(dark, level)
    }

/**
 * Repeats [tints] over the eight §4.3 slots (the four P8 tints rotate to fill eight). An
 * empty list degrades to `Color.Unspecified` rather than inventing a colour.
 */
private fun eightSlots(tints: List<Color>): List<Color> =
    if (tints.isEmpty()) List(8) { Color.Unspecified } else List(8) { index -> tints[index % tints.size] }
