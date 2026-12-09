package com.unifiedledger.ui.theme.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    Solid(1.0f, 0f);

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

    internal fun requireLayer(): LayerBackdrop =
        requireNotNull(layer) { "the HIG glass layer is only available while GLASS_ENABLED is true" }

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
 * D-134 two-piece encapsulation, source side (spec §16 保留): the content drawn inside [content] is
 * registered as the layer backdrop sampled by a descendant [HigGlassSurface], and the handle is
 * published for that surface. The fallback path is a plain transparent Box that publishes the inert
 * handle, so every descendant surface renders the flat token face instead.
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
    val active = GLASS_ENABLED && backdrop.hasLayer
    val provided = if (active) backdrop else HigGlassBackdrop.INERT
    CompositionLocalProvider(LocalHigGlassBackdrop provides provided) {
        Box(modifier = if (active) modifier.layerBackdrop(backdrop.requireLayer()) else modifier) {
            content()
        }
    }
}

/**
 * D-134 two-piece encapsulation, surface side (spec §7.2/§7.3, ask item 6): the content is drawn as a
 * liquid-glass element of [shape] at the user's [level] and the surface's own [material], sampling the
 * layer registered by the nearest [HigGlassBackdropSource]. Transparency ([level]) and material
 * ([material]) are separate dimensions, exactly as §7.1 and §7.3 separate them; [minCornerRadius] is
 * the surface's corner radius, which clamps the material's refraction height. The values come from one
 * pure decision ([higGlassSpec]), so every caller renders the same material for the same pair.
 *
 * Degradation order (§7.4):
 * - `solid`, `GLASS_ENABLED = false`, or no published backdrop → a flat token face: `grouped2` fill
 *   with a 1dp `separatorOpaque` border and no filter, i.e. §7.2's 实色回退 values.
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
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val backdrop = LocalHigGlassBackdrop.current
    if (!GLASS_ENABLED || level.isSolid || !backdrop.hasLayer) {
        Box(
            modifier =
                modifier
                    .background(tokens.grouped2, shape)
                    .border(BorderStroke(1.dp, tokens.separatorOpaque), shape),
        ) {
            content()
        }
    } else {
        val spec = higGlassSpec(level, tokens.dark, material, minCornerRadius)
        Box(
            modifier =
                modifier.drawBackdrop(
                    backdrop = backdrop.requireLayer(),
                    shape = { shape },
                    effects = {
                        colorControls(brightness = spec.brightness, saturation = spec.saturation)
                        blur(radius = spec.blurRadius.toPx())
                        lens(
                            refractionHeight = spec.refractionHeight.toPx(),
                            refractionAmount = spec.refractionAmount,
                            depthEffect = spec.depthEffect,
                            chromaticAberration = spec.chromaticAberration,
                        )
                    },
                    highlight = { Highlight.Default },
                    innerShadow = { InnerShadow.Default },
                ),
        ) {
            // §7.2 底色 tint：采样之上、内容之下，按档位的 alpha 混入.
            Box(Modifier.matchParentSize().background(spec.tint, shape))
            Box(Modifier.clip(shape)) {
                content()
            }
        }
    }
}
