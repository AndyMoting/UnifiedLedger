package com.unifiedledger.ui.theme.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.unifiedledger.ui.theme.LocalUiTokens

/**
 * The six Liquid Glass transparency levels of spec §7.1 (D-374 item 5), in the spec's order: five
 * personalization levels plus the independent `solid` accessibility fallback. [alpha] is the `lgAlpha`
 * fill opacity and [blurScale] multiplies the MATERIAL preset's blur base (see [HigGlassMaterial] —
 * transparency and material are two separate dimensions, §7.1 vs §7.3). `solid` carries no filter at
 * all, so it is also the value `prefers-reduced-transparency` maps to.
 */
enum class HigGlassLevel(
    /** §7.1 `lgAlpha`：玻璃底色的不透明度. */
    val alpha: Float,
    /** §7.1 `blurScale`：材质模糊基数的倍数. */
    val blurScale: Float,
) {
    /** 超清（个性化最通透）. */
    Ultra(0.42f, 1.3f),

    /** 清透. */
    Clear(0.55f, 1.15f),

    /** 默认（出厂档）. */
    Default(0.70f, 1.0f),

    /** 加深. */
    Tinted(0.86f, 0.75f),

    /** 全加深. */
    Fully(0.96f, 0.5f),

    /** 实色（无障碍回退，独立一项）. */
    Solid(1.0f, 0f),
    ;

    /** 实色回退档：平铺 token 面，无模糊、无折射、无色散. */
    val isSolid: Boolean get() = this == Solid

    /** §7.3：色散只在实色档关闭. */
    val chromaticAberration: Boolean get() = !isSolid
}

/**
 * The three Liquid Glass material presets of spec §7.3, the dimension orthogonal to [HigGlassLevel]:
 * the level decides how transparent the surface is, the material decides how it refracts. Values are
 * the spec table's — blur base (multiplied by the level's `blurScale`), refraction height ceiling
 * (clamped by the surface's own corner radius), refraction amount and whether the depth effect runs.
 */
enum class HigGlassMaterial(
    /** §7.3 模糊基数（dp）；实际半径 = 该基数 × 档位 `blurScale`. */
    val blurBase: Dp,
    /** §7.3 折射高度上限（dp）；实际取 `min(该值, 表面圆角)`. */
    val refractionHeight: Dp,
    /** §7.3 折射强度. */
    val refractionAmount: Float,
    /** §7.3 是否启用深度效果. */
    val depthEffect: Boolean,
) {
    /** 通透 Clear. */
    Clear(1.6f.dp, 6.dp, 0.65f, false),

    /** 柔和 Soft. */
    Soft(12.dp, 8.dp, 0.38f, false),

    /** 厚润 Thick（= Regular，默认）. */
    Thick(6.dp, 16.dp, 0.90f, true),
}

/**
 * The parameters one [HigGlassLevel] and one [HigGlassMaterial] feed to `drawBackdrop` at one
 * appearance (spec §7.2/§7.3). The tint base follows the §7.2 rule — white in light, 26,26,26 in dark —
 * at the level's alpha; the filter values come from the material preset, and the refraction height is
 * clamped by the surface's own corner radius.
 */
internal data class HigGlassSpec(
    /** §7.2 底色 tint. */
    val tint: Color,
    /** 模糊半径（材质基数 × 档位比例）. */
    val blurRadius: Dp,
    /** 折射高度（材质上限，被表面圆角夹住）. */
    val refractionHeight: Dp,
    /** 折射强度（材质预设）. */
    val refractionAmount: Float,
    /** 折射的深度效果（材质预设）. */
    val depthEffect: Boolean,
    /** 色散开关（档位决定）. */
    val chromaticAberration: Boolean,
    /** `saturate` 的近值（§7.3 厚润列的 180%）. */
    val saturation: Float,
    /** `brightness` 的近值（§7.3 厚润列的 1.04/1.08 → 偏移 0.04/0.08）. */
    val brightness: Float,
)

/**
 * The material parameters of [level] at [dark] under [material] (spec §7.2/§7.3). Pure, so the surface
 * and the tests read one decision. The spec's exact Web values are Android approximations (§17
 * residual 2). [minCornerRadius] is the surface's own corner radius: the refraction height is
 * `min(material.refractionHeight, minCornerRadius)`, and the `Dp.Infinity` default leaves the preset
 * ceiling in place for a caller that has no corner to clamp against yet. The `solid` level returns the
 * same tint at full opacity with every filter neutralized: no blur, no refraction, no dispersion, no
 * depth effect.
 */
internal fun higGlassSpec(
    level: HigGlassLevel,
    dark: Boolean,
    material: HigGlassMaterial = HigGlassMaterial.Thick,
    minCornerRadius: Dp = Dp.Infinity,
): HigGlassSpec {
    val tintBase = if (dark) Color(0xFF1A1A1A) else Color(0xFFFFFFFF)
    val solid = level.isSolid
    return HigGlassSpec(
        tint = tintBase.copy(alpha = level.alpha),
        blurRadius = if (solid) 0.dp else material.blurBase * level.blurScale,
        refractionHeight = if (solid) 0.dp else minOf(material.refractionHeight, minCornerRadius),
        refractionAmount = if (solid) 0f else material.refractionAmount,
        depthEffect = !solid && material.depthEffect,
        chromaticAberration = level.chromaticAberration,
        saturation = 1.8f,
        brightness = if (dark) 0.08f else 0.04f,
    )
}

/** §7.2 描边 ring 的线宽（以 0.5dp 混入边框）. */
private val HIG_GLASS_RIM_WIDTH: Dp = 0.5.dp

/**
 * Which surface a glass element is, for the §7.2 border/gloss/shadow values that vary by surface:
 * [rimStopStart]/[rimStopEnd] are the two `rim3` stops of the 135° border gradient (a single-value
 * surface repeats the stop), and [floating] selects the floating-layer shadow pair. `Accessory` reads
 * as the default surface for the gradient (§7.2 gives it no separate stop) but shares the menu's dark
 * tint override — that pair is exactly the two surfaces §7.2 names for the override.
 */
internal enum class HigGlassSurfaceKind(
    /** rim 渐变里 rim3 的第一个止点（0..1）. */
    val rimStopStart: Float,
    /** rim 渐变里 rim3 的第二个止点（0..1）. */
    val rimStopEnd: Float,
    /** 浮层：投影取 §7.2 的浮层值. */
    val floating: Boolean,
) {
    /** 常规玻璃与工具栏：`rim1 → rim3(30%) → rim3(64%) → rim2`. */
    Default(0.30f, 0.64f, false),

    /** 操作菜单：`rim3(42%)`；浮层投影. */
    Menu(0.42f, 0.42f, true),

    /** Sheet：`rim3(45%)`；浮层投影. */
    Sheet(0.45f, 0.45f, true),

    /** 底部 accessory：与常规玻璃同止点；深色 Ultra/Clear 档享受 §7.2 的 tint 覆盖. */
    Accessory(0.30f, 0.64f, false),
}

/**
 * The §7.2 layers that are not part of `drawBackdrop`'s own filters: the three rim stops of the border
 * gradient, the gloss overlay colour, the shadow radius/alpha pair and the dark transparency override.
 */
internal data class HigGlassStyle(
    /** 边光三段之一（主色）. */
    val rim1: Color,
    /** 边光三段之二（收尾）. */
    val rim2: Color,
    /** 边光三段之三（中段）. */
    val rim3: Color,
    /** gloss 覆盖色的起始不透明度. */
    val gloss: Color,
    /** 投影半径（§7.2 的 15/48 像素近值）. */
    val shadowRadius: Dp,
    /** 投影不透明度（§7.2 的 .06/.08 与 .25/.45）. */
    val shadowAlpha: Float,
    /** 深色 Ultra/Clear 档在操作菜单与底部 accessory 上的底色覆盖；其余为 null. */
    val tintOverride: Color?,
)

/**
 * The §7.2 rim/gloss/shadow values of one surface at one appearance and transparency level. Pure, so
 * the surface and the tests read one decision. [HigGlassSurfaceKind.floating] picks the floating-layer
 * shadow pair; the dark Ultra/Clear tint override applies only to the two surfaces §7.2 names (菜单与
 * 底部 accessory) and never in light.
 *
 * Limits worth naming: §7.2's `0 8px …` shadow offset has no Compose equivalent here (Modifier.shadow
 * elevates around the shape's centre), and the separate `#DBDBDB`/`#A6A6A6` ring is currently the rim
 * gradient's job rather than a second border. Both are registered as open items for S2.
 */
internal fun higGlassStyle(
    dark: Boolean,
    level: HigGlassLevel,
    surface: HigGlassSurfaceKind = HigGlassSurfaceKind.Default,
): HigGlassStyle {
    val tintOverride =
        if (dark && (surface == HigGlassSurfaceKind.Menu || surface == HigGlassSurfaceKind.Accessory)) {
            when (level) {
                HigGlassLevel.Ultra -> Color(0xFF1A1A1A).copy(alpha = 0.62f)
                HigGlassLevel.Clear -> Color(0xFF1A1A1A).copy(alpha = 0.60f)
                else -> null
            }
        } else {
            null
        }
    return HigGlassStyle(
        // §7.2 边光三段：浅 .72/.36/.12，深 .36/.18/.07.
        rim1 = Color.White.copy(alpha = if (dark) 0.36f else 0.72f),
        rim2 = Color.White.copy(alpha = if (dark) 0.18f else 0.36f),
        rim3 = Color.White.copy(alpha = if (dark) 0.07f else 0.12f),
        // §7.2 gloss：浅 .12，深 .06.
        gloss = Color.White.copy(alpha = if (dark) 0.06f else 0.12f),
        // §7.2 投影：普通 0 8 15 / 浮层 0 8 48；alpha 浅 .06/.25，深 .08/.45.
        shadowRadius = if (surface.floating) 48.dp else 15.dp,
        shadowAlpha =
            when {
                surface.floating -> if (dark) 0.45f else 0.25f
                else -> if (dark) 0.08f else 0.06f
            },
        tintOverride = tintOverride,
    )
}

/**
 * D-134 two-piece encapsulation, handle side (spec §16 保留): the library layer stays inside this
 * package — the inert handle used by the fallback path carries no layer — so no `com.kyant.backdrop`
 * symbol reaches a caller.
 */
internal class HigGlassBackdrop private constructor(
    private val layer: LayerBackdrop?,
) {
    /** Whether this handle carries a sampling layer (false on the fallback path). */
    internal val hasLayer: Boolean get() = layer != null

    internal fun requireLayer(): LayerBackdrop = requireNotNull(layer) { "the HIG glass layer is only available while GLASS_ENABLED is true" }

    internal companion object {
        internal fun ofLayer(layer: LayerBackdrop): HigGlassBackdrop = HigGlassBackdrop(layer)

        internal val INERT: HigGlassBackdrop = HigGlassBackdrop(layer = null)
    }
}

/**
 * The handle [HigGlassBackdropSource] and [HigGlassSurface] pair on. A surface composed outside a
 * source reads the inert handle and renders the flat token face — glass never samples a layer that
 * does not exist.
 */
private val LocalHigGlassBackdrop = staticCompositionLocalOf { HigGlassBackdrop.INERT }

/**
 * D-134 two-piece encapsulation, handle factory (spec §16 保留): on the glass path the returned handle
 * wraps a fresh library layer backdrop; the fallback path returns the inert handle.
 */
@Composable
internal fun rememberHigGlassBackdrop(): HigGlassBackdrop =
    if (GLASS_ENABLED) {
        HigGlassBackdrop.ofLayer(rememberLayerBackdrop())
    } else {
        HigGlassBackdrop.INERT
    }

/**
 * D-134 two-piece encapsulation, HANDLE side (spec §16 保留): publishes [backdrop] for every glass
 * surface composed inside [content], and registers NOTHING as a sampling layer.
 *
 * The split from the layer half is what F1 needs: a glass surface is normally a SIBLING of the content
 * it samples (a toolbar above its page, a Sheet's top bar above its body, an action bar under the page
 * it covers). Sampling and publishing therefore cannot be one call — if only the content could see the
 * handle, every sibling surface read the inert one and silently painted the flat token face. Publish
 * one level up ([HigGlassBackdropProvider]), register the content one level down ([HigGlassLayer]), and
 * the sibling surface finally samples something. [HigGlassBackdropSource] is the same pair in one call.
 */
@Composable
internal fun HigGlassBackdropProvider(
    backdrop: HigGlassBackdrop,
    content: @Composable () -> Unit,
) {
    val active = GLASS_ENABLED && backdrop.hasLayer
    val provided = if (active) backdrop else HigGlassBackdrop.INERT
    CompositionLocalProvider(LocalHigGlassBackdrop provides provided) {
        content()
    }
}

/**
 * D-134 two-piece encapsulation, LAYER side: registers everything drawn inside [content] as the layer a
 * glass surface samples. It publishes no handle, so the sampling surface must be composed INSIDE a
 * [HigGlassBackdropProvider] and OUTSIDE this call — the content/surface siblings shape of the shell,
 * the Sheet top bar and the bottom action bar.
 */
@Composable
internal fun HigGlassLayer(
    backdrop: HigGlassBackdrop,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val active = GLASS_ENABLED && backdrop.hasLayer
    Box(modifier = if (active) modifier.layerBackdrop(backdrop.requireLayer()) else modifier) {
        content()
    }
}

/**
 * D-134 two-piece encapsulation, source side (spec §16 保留; the S1 contract): the content drawn inside
 * [content] is registered as the layer backdrop sampled by a descendant [HigGlassSurface], and the
 * handle is published for that surface. Expressed as the two halves above, so the composition that
 * needs a sibling surface uses them separately instead of this wrapper. The fallback path is a plain
 * transparent Box that publishes the inert handle, so every descendant surface renders the flat token
 * face instead.
 *
 * **页面内容永不进入玻璃采样源（§7.3）:** only the view BEHIND a glass element belongs inside this
 * source; a glass surface's own content must stay outside it.
 */
@Composable
internal fun HigGlassBackdropSource(
    backdrop: HigGlassBackdrop,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    HigGlassBackdropProvider(backdrop) {
        HigGlassLayer(backdrop = backdrop, modifier = modifier) {
            content()
        }
    }
}

/**
 * Whether `lens()` can run on [shape] at all (K2): backdrop 2.0.1 implements the refraction only for
 * corner-based shapes, i.e. the ones whose outline a signed-distance field can describe, and its
 * `lens()` THROWS for anything else rather than doing nothing (Lens.kt:57, :62-114, :117).
 *
 * The effect list runs at ATTACH time (`DrawBackdropModifier` → `BackdropEffectScope`), so that throw
 * does not surface as a drawing glitch: it unwinds `applyChanges` mid-way, leaves a half-attached
 * LayoutNode (owner == null) and the next frame dies in `measureAndLayout` with "LayoutNode should be
 * attached to an owner". Guarding here turns a wrong shape into a visual downgrade (blur + colour
 * controls only) instead of a crash.
 *
 * `RoundedCornerShape(0.dp)` satisfies it: a zero-radius corner shape's outline is still
 * `Outline.Rectangle`, so it paints identically to `RectangleShape` while carrying the SDF contract.
 */
internal fun higGlassShapeSupportsLens(shape: Shape): Boolean = shape is CornerBasedShape

/**
 * Whether a glass surface paints the GLASS branch at one state (spec §7.4): the build must have the
 * engine on, the user's level must not be the solid accessibility fallback, and a real sampling layer
 * must be published. Pure, so the four mounts' branch decision is asserted without a composition — the
 * S1/S2 defect F1 was that the published layer was always the inert one, so the answer was always
 * `false` at runtime and every "glass" mount painted the flat token face.
 */
internal fun higGlassIsActive(
    level: HigGlassLevel,
    hasLayer: Boolean,
    glassEnabled: Boolean = GLASS_ENABLED,
): Boolean = glassEnabled && !level.isSolid && hasLayer

/** §7.2 Sheet 底的模糊基数（`12px × blurScale`；本文件按 dp 表达）. */
private val HIG_SHEET_BLUR_BASE = 12.dp

/** §7.2 Sheet 底的 `saturate(180%)`. */
private const val HIG_SHEET_SATURATION = 1.8f

/**
 * §7.2's SHEET BODY material: the sampled backdrop blurred by `12dp × blurScale` and saturated to 180%,
 * with the §7.2 sheet fill painted over it — and NOTHING else. No `lens`, no dispersion, no rim
 * gradient, no gloss and no shadow.
 *
 * It is deliberately not a §7.4 mount point: the mounts are the surfaces that FRAME content (toolbar,
 * Tab bar, Sheet top bar, action bar), and this is the sheet's own background, which §7.2 specifies as
 * a fill plus a filter. Keeping `lens` out is what separates the two: the body refracts nothing, so it
 * adds no displaced sampling of the page behind it.
 *
 * Degradation matches [HigGlassSurface]: the solid level, a build with the engine off and a composition
 * with no published layer all paint the flat fill alone.
 */
@Composable
internal fun HigSheetFillSurface(
    level: HigGlassLevel,
    shape: Shape,
    fill: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val backdrop = LocalHigGlassBackdrop.current
    if (!higGlassIsActive(level, backdrop.hasLayer)) {
        Box(modifier = modifier.clip(shape).background(fill, shape)) {
            content()
        }
    } else {
        Box(
            modifier =
                modifier
                    .clip(shape)
                    .drawBackdrop(
                        backdrop = backdrop.requireLayer(),
                        shape = { shape },
                        effects = {
                            colorControls(
                                brightness = if (tokens.dark) 0.08f else 0.04f,
                                saturation = HIG_SHEET_SATURATION,
                            )
                            blur(radius = (HIG_SHEET_BLUR_BASE * level.blurScale).toPx())
                        },
                        highlight = null,
                        shadow = null,
                        innerShadow = null,
                    ),
        ) {
            Box(Modifier.matchParentSize().background(fill, shape))
            content()
        }
    }
}

/**
 * D-134 two-piece encapsulation, surface side (spec §7.2/§7.3; D-374 决定 5): the content is drawn as a
 * liquid-glass element of [shape] at the user's [level] and the surface's own [material], sampling the
 * layer registered by the nearest [HigGlassBackdropSource]. Transparency ([level]) and material
 * ([material]) are separate dimensions, exactly as §7.1 and §7.3 separate them; [minCornerRadius] is
 * the surface's corner radius, which clamps the material's refraction height. The material parameters
 * come from pure decisions ([higGlassSpec]) and the §7.2 layers (rim gradient, gloss, shadow, dark tint
 * override) from [higGlassStyle], so every caller renders the same material for the same pair.
 *
 * Degradation order (§7.4):
 * - `solid`, `GLASS_ENABLED = false`, or no published backdrop → a flat token face: `grouped2` fill
 *   clipped to [shape], a 1dp `separatorOpaque` border, no gloss and no filter, i.e. §7.2's 实色回退
 *   values.
 * - Runtime shader unavailable → the library's own `lens()`/`blur()` no-op, so only the blur that the
 *   platform can render survives; no extra check is needed here and none is invented.
 *
 * **Self-sampling hazard (`OBS-P8-DOCK-GHOST-01`, D-306 保留):** a surface that samples a layer which
 * also contains its own content reproduces its label row as soft ghost strips. Before wiring a new
 * mount point, run it once against text-dense content at both font scales and confirm the background
 * never echoes the surface's own text.
 */
@Composable
internal fun HigGlassSurface(
    level: HigGlassLevel,
    material: HigGlassMaterial = HigGlassMaterial.Thick,
    minCornerRadius: Dp = Dp.Infinity,
    surface: HigGlassSurfaceKind = HigGlassSurfaceKind.Default,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val backdrop = LocalHigGlassBackdrop.current
    if (!higGlassIsActive(level, backdrop.hasLayer)) {
        Box(
            modifier =
                modifier
                    // The fill and the hairline border are drawn before the clip, so the 1dp stroke keeps
                    // its outer half; only the content is clipped to the shape.
                    .background(tokens.grouped2, shape)
                    .border(BorderStroke(1.dp, tokens.separatorOpaque), shape)
                    .clip(shape),
        ) {
            content()
        }
    } else {
        val spec = higGlassSpec(level, tokens.dark, material, minCornerRadius)
        val style = higGlassStyle(tokens.dark, level, surface)
        Box(
            modifier =
                modifier
                    // §7.2 投影：半径与不透明度由表面取（普通 15 / 浮层 48）；库自带的 shadow 关掉，
                    // 避免第二层投影叠在同一表面上。
                    .shadow(
                        elevation = style.shadowRadius,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = style.shadowAlpha),
                        spotColor = Color.Black.copy(alpha = style.shadowAlpha),
                    ).drawBackdrop(
                        backdrop = backdrop.requireLayer(),
                        shape = { shape },
                        effects = {
                            colorControls(brightness = spec.brightness, saturation = spec.saturation)
                            blur(radius = spec.blurRadius.toPx())
                            // K2: backdrop 2.0.1's `lens()` only implements a signed-distance field for
                            // corner-based shapes and THROWS for every other shape — it runs when the
                            // modifier attaches (`DrawBackdropModifier` → `BackdropEffectScope`), so the
                            // throw unwinds `applyChanges` and leaves a half-attached LayoutNode behind
                            // (the "LayoutNode should be attached to an owner" cascade). A shape outside
                            // that contract therefore degrades to blur + colour controls instead of
                            // putting an attach-time exception into the change list.
                            if (higGlassShapeSupportsLens(shape)) {
                                lens(
                                    refractionHeight = spec.refractionHeight.toPx(),
                                    refractionAmount = spec.refractionAmount,
                                    depthEffect = spec.depthEffect,
                                    chromaticAberration = spec.chromaticAberration,
                                )
                            }
                        },
                        highlight = { Highlight.Default },
                        shadow = null,
                        innerShadow = { InnerShadow.Default },
                    )
                    // §7.2 边光 rim：135° 三段渐变边框，止点按表面取。
                    .border(
                        width = HIG_GLASS_RIM_WIDTH,
                        brush =
                            Brush.linearGradient(
                                0f to style.rim1,
                                surface.rimStopStart to style.rim3,
                                surface.rimStopEnd to style.rim3,
                                1f to style.rim2,
                            ),
                        shape = shape,
                    ),
        ) {
            // §7.2 底色 tint：采样之上、内容之下，按档位的 alpha 混入；深色 Ultra/Clear 档在菜单与
            // 底部 accessory 上改用覆盖值。
            Box(Modifier.matchParentSize().background(style.tintOverride ?: spec.tint, shape))
            // §7.2 gloss：自上而下 gloss → 透明 38% → 透明 72% → rim2 45%.
            Box(Modifier.matchParentSize().background(higGlossBrush(style), shape))
            Box(Modifier.clip(shape)) {
                content()
            }
        }
    }
}

/** §7.2 的 gloss 覆盖层：自上而下的四止点渐变. */
private fun higGlossBrush(style: HigGlassStyle): Brush =
    Brush.verticalGradient(
        0f to style.gloss,
        0.38f to Color.Transparent,
        0.72f to Color.Transparent,
        1f to style.rim2.copy(alpha = 0.45f),
    )
