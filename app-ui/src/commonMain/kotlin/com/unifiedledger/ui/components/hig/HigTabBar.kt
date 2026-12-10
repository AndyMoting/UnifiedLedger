package com.unifiedledger.ui.components.hig

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.P503Tab
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import com.unifiedledger.ui.theme.glass.HigGlassMaterial
import com.unifiedledger.ui.theme.glass.HigGlassSurface
import com.unifiedledger.ui.theme.glass.HigGlassSurfaceKind

/** §9.2/§6.3 Tab 栏：左右 16、距底 25、玻璃总高 62、圆角 31、padding 4. */
private val HIG_TAB_SIDE_MARGIN = 16.dp
private val HIG_TAB_BOTTOM_MARGIN = 25.dp
private val HIG_TAB_BAR_HEIGHT = 62.dp
private val HIG_TAB_BAR_RADIUS = 31.dp
private val HIG_TAB_BAR_PADDING = 4.dp

/** §9.2 项：54 高、圆角 27、图标 24、标签 `11/13/600`. */
private val HIG_TAB_ITEM_HEIGHT = 54.dp
private val HIG_TAB_ITEM_RADIUS = 27.dp
private val HIG_TAB_ITEM_ICON = 24.dp

/** §9.2 标签字重 600；§5 的 `caption2` 槽位是 400，故只在标签上 copy，不动全局槽位（P2-9）. */
private val HIG_TAB_LABEL_WEIGHT = FontWeight.SemiBold

/** §9.2 最小化：48×48 胶囊、圆角 24、距底 32、图标 20. */
private val HIG_TAB_MINIMIZED_BOTTOM_MARGIN = 32.dp
private val HIG_TAB_MINIMIZED_SIZE = 48.dp
private val HIG_TAB_MINIMIZED_RADIUS = 24.dp
private val HIG_TAB_MINIMIZED_ICON = 20.dp

/** §9.2 选中项 `0 1px 3px rgba(0,0,0,.12)` 与 `tint 12%` 底. */
private val HIG_TAB_SELECTED_ELEVATION = 3.dp
private const val HIG_TAB_SELECTED_SHADOW_ALPHA = 0.12f
private const val HIG_TAB_SELECTED_FILL_ALPHA = 0.12f

/** §7.3 挂载点参数：Tab 栏 bezel 16. */
private val HIG_TAB_BEZEL = 16.dp

/**
 * D-S3-2-8 (§9.2): the EXPANDED↔MINIMIZED cross-fade. The spec names the transition and its direction but
 * no duration; 180ms matches the toolbar title's own fade and uses the unified `HigMotion.standard` curve.
 */
private const val HIG_TAB_FORM_TRANSITION_MS = 180

/**
 * r1 P2-15: the fixed cross-fade slot. EXPANDED totals 62+25 and MINIMIZED 48+32, so the two forms differ
 * by 7dp; the slot takes the taller total and both forms anchor their own bottom margin inside it, which
 * keeps the capsule's bottom edge in one place for the whole transition.
 */
private val HIG_TAB_SLOT_HEIGHT = HIG_TAB_BAR_HEIGHT + HIG_TAB_BOTTOM_MARGIN

/**
 * The three §9.2 Tab forms. [EXPANDED] is the 62dp glass capsule; [MINIMIZED] is the 48dp capsule of
 * the current item only (content scrolled past 120dp); [HIDDEN] is the pushed-page carrier — a
 * settings/about page or the import surface owns the whole surface, so the bar is not painted at all
 * and the page's own back-state top bar is the exit.
 */
enum class HigTabBarForm {
    /** 默认：62 高玻璃胶囊，三项等分. */
    EXPANDED,

    /** 最小化：48×48 胶囊，只留当前项，图标 `diamond`. */
    MINIMIZED,

    /** 推入页占据整面时不绘制. */
    HIDDEN,
}

/**
 * The §9.2 decision for one shell evaluation: a pushed page hides the bar, otherwise the scroll
 * accumulator's [com.unifiedledger.ui.HigShellScroll.tabMinimized] fact picks the minimized form.
 * Pure, so the shell's presentation projection is asserted without a composition (G8).
 */
internal fun higTabBarForm(
    shellPageOpen: Boolean,
    minimized: Boolean,
): HigTabBarForm =
    when {
        shellPageOpen -> HigTabBarForm.HIDDEN
        minimized -> HigTabBarForm.MINIMIZED
        else -> HigTabBarForm.EXPANDED
    }

/** One Tab bar item: the three frozen tab labels (§9.2) and the icon each one paints. */
internal data class HigTabSpec(
    val tab: P503Tab,
    val label: String,
    val icon: ImageVector,
)

/** §9.2 三个 Tab 的文案沿用既有字符串（首页 / 账户 / 分析）；图标取 §9.20 清单. */
internal val HIG_TAB_SPECS: List<HigTabSpec> =
    listOf(
        HigTabSpec(P503Tab.HOME, "首页", HigIcons.home),
        HigTabSpec(P503Tab.ACCOUNTS, "账户", HigIcons.card),
        HigTabSpec(P503Tab.ANALYSIS, "分析", HigIcons.chart),
    )

/**
 * The §9.2 Tab bar — the second glass mount point of this slice (D-S2-7, §7.4 item 2).
 *
 * [HigTabBarForm.EXPANDED] paints the 62dp glass capsule (`Thick` at the user's [level], radius 31,
 * 4dp inner padding) holding three equal items of 54dp/radius 27; the selected item takes the
 * `tintInk` ink, the `tint 12%` fill and the §9.2 hairline shadow, while the unselected ones read
 * `label2`. [HigTabBarForm.MINIMIZED] paints the 48dp capsule of the current item only, keeping the
 * item's own third of the bar so the shape does not jump sideways, with the `diamond` glyph at 20dp
 * and no label. [HigTabBarForm.HIDDEN] paints nothing.
 *
 * The bar carries no fade of its OWN content slot (D-S2-11): the content slot is composed once by the host,
 * so a cross-fade over it would recreate it and lose its scroll position. D-S3-2-8 adds the one transition
 * the spec asks for — EXPANDED↔MINIMIZED cross-fades the two FORMS of the bar (never the page content)
 * through [HIG_TAB_FORM_TRANSITION_MS] on [HigMotion.standard]; HIDDEN still paints nothing at all.
 */
@Composable
fun HigTabBar(
    selectedTab: P503Tab?,
    form: HigTabBarForm,
    onSelectTab: (P503Tab) -> Unit,
    modifier: Modifier = Modifier,
    level: HigGlassLevel = LocalUiTokens.current.glassLevel,
) {
    when (form) {
        HigTabBarForm.HIDDEN -> Unit
        // One branch for the two visible forms keeps ONE `Crossfade` call site, so a form change animates
        // instead of replacing one bar with the other in the same frame.
        HigTabBarForm.EXPANDED,
        HigTabBarForm.MINIMIZED,
        -> {
            // r1 P2-15: the two forms are different heights (62+25 vs 48+32), so a cross-fade over a
            // wrap-content box would place the shorter form at the box's top and let the capsule jump ~7dp
            // for the length of the transition. The slot is therefore FIXED to the taller form's total and
            // both forms anchor their OWN bottom margin inside it, so the bottom edge never moves.
            Box(modifier, contentAlignment = Alignment.BottomCenter) {
                Crossfade(
                    targetState = form,
                    modifier = Modifier.fillMaxWidth().height(HIG_TAB_SLOT_HEIGHT),
                    animationSpec = tween(durationMillis = HIG_TAB_FORM_TRANSITION_MS, easing = HigMotion.standard),
                    label = "higTabBarForm",
                ) { target ->
                    when (target) {
                        HigTabBarForm.EXPANDED -> ExpandedTabBar(selectedTab, onSelectTab, Modifier, level)
                        HigTabBarForm.MINIMIZED -> MinimizedTabBar(selectedTab, onSelectTab, Modifier, level)
                        HigTabBarForm.HIDDEN -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedTabBar(
    selectedTab: P503Tab?,
    onSelectTab: (P503Tab) -> Unit,
    modifier: Modifier,
    level: HigGlassLevel,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_TAB_BAR_RADIUS)
    Box(
        modifier = modifier.fillMaxWidth().fillMaxHeight(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = HIG_TAB_SIDE_MARGIN, end = HIG_TAB_SIDE_MARGIN, bottom = HIG_TAB_BOTTOM_MARGIN),
        ) {
            HigGlassSurface(
                level = level,
                material = HigGlassMaterial.Thick,
                minCornerRadius = HIG_TAB_BEZEL,
                surface = HigGlassSurfaceKind.Default,
                shape = shape,
                modifier = Modifier.fillMaxWidth().height(HIG_TAB_BAR_HEIGHT),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(HIG_TAB_BAR_PADDING),
                    horizontalArrangement = Arrangement.spacedBy(HIG_TAB_BAR_PADDING),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HIG_TAB_SPECS.forEach { spec ->
                        val selected = spec.tab == selectedTab
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(HIG_TAB_ITEM_HEIGHT)
                                    .then(
                                        if (selected) {
                                            Modifier.shadow(
                                                elevation = HIG_TAB_SELECTED_ELEVATION,
                                                shape = RoundedCornerShape(HIG_TAB_ITEM_RADIUS),
                                                ambientColor = Color.Black.copy(alpha = HIG_TAB_SELECTED_SHADOW_ALPHA),
                                                spotColor = Color.Black.copy(alpha = HIG_TAB_SELECTED_SHADOW_ALPHA),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ).background(
                                        if (selected) tokens.tint.copy(alpha = HIG_TAB_SELECTED_FILL_ALPHA) else Color.Transparent,
                                        RoundedCornerShape(HIG_TAB_ITEM_RADIUS),
                                    ).clickable(onClickLabel = spec.label) { onSelectTab(spec.tab) }
                                    .semantics { contentDescription = spec.label },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = spec.icon,
                                contentDescription = null,
                                tint = if (selected) tokens.tintInk else tokens.label2,
                                modifier = Modifier.size(HIG_TAB_ITEM_ICON),
                            )
                            Spacer(Modifier.height(tokens.spacing.s4))
                            Text(
                                text = spec.label,
                                style = tokens.type.caption2.copy(fontWeight = HIG_TAB_LABEL_WEIGHT),
                                color = if (selected) tokens.tintInk else tokens.label2,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimizedTabBar(
    selectedTab: P503Tab?,
    onSelectTab: (P503Tab) -> Unit,
    modifier: Modifier,
    level: HigGlassLevel,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_TAB_MINIMIZED_RADIUS)
    Box(
        modifier = modifier.fillMaxWidth().fillMaxHeight(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = HIG_TAB_SIDE_MARGIN, end = HIG_TAB_SIDE_MARGIN, bottom = HIG_TAB_MINIMIZED_BOTTOM_MARGIN),
        ) {
            HIG_TAB_SPECS.forEach { spec ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (spec.tab == selectedTab) {
                        HigGlassSurface(
                            level = level,
                            material = HigGlassMaterial.Thick,
                            minCornerRadius = HIG_TAB_BEZEL,
                            surface = HigGlassSurfaceKind.Default,
                            shape = shape,
                            modifier =
                                Modifier
                                    .size(HIG_TAB_MINIMIZED_SIZE)
                                    .clickable(onClickLabel = spec.label) { onSelectTab(spec.tab) }
                                    .semantics { contentDescription = spec.label },
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = HigIcons.diamond,
                                    contentDescription = null,
                                    tint = tokens.tintInk,
                                    modifier = Modifier.size(HIG_TAB_MINIMIZED_ICON),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
