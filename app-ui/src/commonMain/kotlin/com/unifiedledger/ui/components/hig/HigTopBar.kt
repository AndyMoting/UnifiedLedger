package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import com.unifiedledger.ui.theme.glass.HigGlassMaterial
import com.unifiedledger.ui.theme.glass.HigGlassSurface
import com.unifiedledger.ui.theme.glass.HigGlassSurfaceKind

/** §6.3 工具栏高 54，左右 padding 16. */
private val HIG_TOPBAR_HEIGHT = 54.dp
private val HIG_TOPBAR_HORIZONTAL_PADDING = 16.dp

/** §6.3 顶部图标按钮 44×44，圆角 22；§9.20 图标 24. */
private val HIG_TOPBAR_BUTTON = 44.dp
private val HIG_TOPBAR_BUTTON_ICON = 24.dp

/** §9.1 玻璃圆钮的 tint 基数：浅 `rgba(116,116,128,α×.12)`、深 `rgba(153,153,153,α×.24)`. */
private val HIG_TOPBAR_BUTTON_TINT_LIGHT = Color(0xFF747480)
private val HIG_TOPBAR_BUTTON_TINT_DARK = Color(0xFF999999)
private const val HIG_TOPBAR_BUTTON_TINT_ALPHA_LIGHT = 0.12f
private const val HIG_TOPBAR_BUTTON_TINT_ALPHA_DARK = 0.24f

/** §7.3 挂载点参数：工具栏 bezel 12. */
private val HIG_TOPBAR_BEZEL = 12.dp

/** §7.2 滚入内联时的统一工具栏底：浅 `rgba(255,255,255,.85)`、深 `rgba(0,0,0,.55)`. */
private val HIG_INLINE_TOOLBAR_LIGHT = Color(0xFFFFFFFF)
private val HIG_INLINE_TOOLBAR_DARK = Color(0xFF000000)
private const val HIG_INLINE_TOOLBAR_ALPHA_LIGHT = 0.85f
private const val HIG_INLINE_TOOLBAR_ALPHA_DARK = 0.55f

/** §9.1 滚动前居中标题 `opacity 0`. */
private const val HIG_TOPBAR_RESTING_TITLE_ALPHA = 0f

/**
 * §9.1 「标题淡入」在 120–200ms 之间的实现取值（规格只给方向，未给时长；取中值 180ms）。曲线按 §8.1
 * 「透明度过渡用线性」，即 `HigMotion.linear`。N-4/N-5：标题始终组合（淡入需要它），但静止态挂
 * `clearAndSetSemantics {}`，所以 `alpha 0` 的标题不会进入语义树。
 */
private const val HIG_TOPBAR_TITLE_FADE_MS = 180

/** §9.1 的 ☰ 按钮说明（与既有 P8 工具栏文案同源）. */
internal const val HIG_TOPBAR_MENU_DESCRIPTION: String = "打开菜单"

/** §9.1 的 ··· 按钮说明. */
internal const val HIG_TOPBAR_OVERFLOW_DESCRIPTION: String = "更多"

/**
 * §10.2 item 1's trailing ＋ announcement: the existing P8 word for the same action (the catalog
 * surface's `新增账户` button), so the HIG toolbar states the action with copy the product already has.
 */
internal const val HIG_TOPBAR_ADD_DESCRIPTION: String = "新增账户"

/** §9.1 的返回态文案 `‹ 首页`. */
internal fun higTopBarBackText(backLabel: String): String = "‹ $backLabel"

/** §7.2 滚入内联时的统一工具栏底，浅 `.85` 白 / 深 `.55` 黑. */
internal fun higInlineToolbarFill(dark: Boolean): Color =
    if (dark) {
        HIG_INLINE_TOOLBAR_DARK.copy(alpha = HIG_INLINE_TOOLBAR_ALPHA_DARK)
    } else {
        HIG_INLINE_TOOLBAR_LIGHT.copy(alpha = HIG_INLINE_TOOLBAR_ALPHA_LIGHT)
    }

/**
 * The §9.1 top bar — the first of this slice's two glass mount points (D-S2-7, §7.4 item 1).
 *
 * Geometry: 54 high, 16 horizontal padding, three segments (leading control / centred title /
 * trailing control). At rest (the large title lives in the content below) the centred title is
 * `opacity 0` while the 44×44 glass round control carries ☰; once the content has scrolled past
 * [com.unifiedledger.ui.HigShellScroll.TOOLBAR_INLINE_DP] the caller flips [inline]: the title shows
 * and the whole bar becomes the §7.2 unified toolbar bottom — a tinted flat fill plus the 1dp
 * `separator` hairline — instead of stacking a second glass layer (§7.4 「不叠第二层玻璃」).
 * The title opacity is animated over 180ms with [HigMotion.linear] (§8.1「透明度过渡用线性」, N-5), and
 * in its resting form the same `Text` clears its semantics (`clearAndSetSemantics`) so an invisible
 * title never enters the accessibility tree (N-4).
 *
 * A secondary page passes [onBack]: the leading control becomes the back affordance and, in the inline
 * form, the `‹ 首页` text button of §9.1 (`tintInk`, `body`) labelled [backLabel]. The trailing ···
 * control renders only when a caller supplies [onOverflow], and the trailing ＋ only when it supplies
 * [onAdd], so no composition renders a dead button (the no-dead-affordance convention).
 *
 * Glass: the resting form is a [HigGlassSurface] of the `Thick` material at the user's [level], with
 * the toolbar's own §7.3 bezel as `minCornerRadius`, so its refraction height is the toolbar's 12
 * rather than the material's 16 ceiling. The solid level, `GLASS_ENABLED = false` and a composition
 * with no backdrop source all fall back to the flat token face inside that component; the inline form
 * is never glass. Its own labels are drawn OUTSIDE the backdrop source, so a surface can never sample
 * its own text (D-306 自采样).
 */
@Composable
fun HigTopBar(
    title: String,
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    level: HigGlassLevel = LocalUiTokens.current.glassLevel,
    onOpenDrawer: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String = "首页",
    onOverflow: (() -> Unit)? = null,
    /**
     * D-S3-3-3 (§10.2 item 1): the accounts tab's trailing ＋. `null` (every other tab, every P8
     * composition and every pre-existing call site) paints no trailing control, so no composition ever
     * carries a dead ＋ (the no-dead-affordance convention). When both this and [onOverflow] are
     * supplied the ＋ takes the trailing segment: it is the one primary action a screen wires today,
     * and a bar never paints two trailing controls (which would also unbalance the centred title).
     */
    onAdd: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    // M-1/M-2: the fade's curve is §8.1's opacity curve (`HigMotion.linear`), and the value is read
    // inside a `graphicsLayer` block below, i.e. in the draw phase, so the animation frame does NOT
    // recompose the bar — the composable stays static while only the layer's alpha changes.
    val titleAlphaState =
        animateFloatAsState(
            targetValue = if (inline) 1f else HIG_TOPBAR_RESTING_TITLE_ALPHA,
            animationSpec = tween(durationMillis = HIG_TOPBAR_TITLE_FADE_MS, easing = HigMotion.linear),
            label = "higTopBarTitle",
        )
    val bar: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(HIG_TOPBAR_HEIGHT)
                    .padding(horizontal = HIG_TOPBAR_HORIZONTAL_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null && inline) {
                BackTextButton(label = higTopBarBackText(backLabel), onClick = onBack)
            } else {
                val leadingOnClick = onBack ?: onOpenDrawer
                val leadingIcon = if (onBack != null) HigIcons.chevLBold else HigIcons.menu
                val leadingDescription = if (onBack != null) higTopBarBackText(backLabel) else HIG_TOPBAR_MENU_DESCRIPTION
                GlassIconButton(icon = leadingIcon, description = leadingDescription, onClick = leadingOnClick)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = title,
                    style = tokens.type.headline,
                    color = tokens.label,
                    maxLines = 1,
                    modifier =
                        Modifier
                            // M-2: state is read only in the draw phase (`graphicsLayer` block), never
                            // in composition, so a fade frame does not recompose the toolbar.
                            .graphicsLayer { alpha = titleAlphaState.value }
                            // N-4: `alpha(0f)` does not remove a node from the semantics tree, so the
                            // resting form clears the title's semantics entirely — TalkBack must never
                            // read a title the screen paints at opacity 0 (the large title lives in the
                            // content below). Only the inline form publishes it.
                            .then(
                                if (inline) {
                                    Modifier.semantics { contentDescription = title }
                                } else {
                                    Modifier.clearAndSetSemantics {}
                                },
                            ),
                )
            }
            if (onAdd != null) {
                GlassIconButton(icon = HigIcons.plus, description = HIG_TOPBAR_ADD_DESCRIPTION, onClick = onAdd)
            } else if (onOverflow != null) {
                GlassIconButton(icon = HigIcons.more, description = HIG_TOPBAR_OVERFLOW_DESCRIPTION, onClick = onOverflow)
            } else {
                // The trailing segment keeps the title geometrically centred even without an action.
                Box(Modifier.size(HIG_TOPBAR_BUTTON))
            }
        }
    }
    if (inline) {
        Box(modifier.fillMaxWidth().height(HIG_TOPBAR_HEIGHT).background(higInlineToolbarFill(tokens.dark))) {
            bar()
            HorizontalDivider(
                modifier = Modifier.align(Alignment.BottomCenter),
                thickness = 1.dp,
                color = tokens.separator,
            )
        }
    } else {
        HigGlassSurface(
            level = level,
            material = HigGlassMaterial.Thick,
            minCornerRadius = HIG_TOPBAR_BEZEL,
            surface = HigGlassSurfaceKind.Default,
            // K1: `RoundedCornerShape(0.dp)` 满足 backdrop 2.0.1 的 lens() 形状契约：非 SDF 形状那里是抛异常而不是 no-op（Lens.kt:57/117）；0 圆角矩形的 outline 仍是 Rectangle，与 RectangleShape 逐像素等价。
            shape = RoundedCornerShape(0.dp),
            modifier = modifier.fillMaxWidth().height(HIG_TOPBAR_HEIGHT),
        ) {
            bar()
        }
    }
}

/** §9.1 玻璃圆钮：44×44，圆角 22，浅/深各自的 tint；实色档退为 `fill3` 底 + `separatorOpaque` 边. */
@Composable
private fun GlassIconButton(
    icon: ImageVector,
    description: String,
    onClick: (() -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    Box(
        modifier =
            Modifier
                .size(HIG_TOPBAR_BUTTON)
                .clip(CircleShape)
                .then(
                    if (tokens.glassLevel.isSolid) {
                        Modifier.background(tokens.fill3, CircleShape).border(1.dp, tokens.separatorOpaque, CircleShape)
                    } else {
                        Modifier.background(higTopBarButtonTint(tokens.dark), CircleShape)
                    },
                ).then(if (onClick != null) Modifier.clickable(onClickLabel = description, onClick = onClick) else Modifier)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.label,
            modifier = Modifier.size(HIG_TOPBAR_BUTTON_ICON),
        )
    }
}

/** §9.1 玻璃圆钮的小玻璃 tint：浅 `.12`、深 `.24` of the respective base. */
internal fun higTopBarButtonTint(dark: Boolean): Color =
    if (dark) {
        HIG_TOPBAR_BUTTON_TINT_DARK.copy(alpha = HIG_TOPBAR_BUTTON_TINT_ALPHA_DARK)
    } else {
        HIG_TOPBAR_BUTTON_TINT_LIGHT.copy(alpha = HIG_TOPBAR_BUTTON_TINT_ALPHA_LIGHT)
    }

/** §9.1 返回态 `‹ 首页` 文本按钮（`tintInk`、`body`）. */
@Composable
private fun BackTextButton(
    label: String,
    onClick: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    Box(
        modifier =
            Modifier
                .height(HIG_TOPBAR_BUTTON)
                .padding(end = tokens.spacing.s12)
                .clickable(onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = tokens.type.body,
            color = tokens.tintInk,
            maxLines = 1,
        )
    }
}
