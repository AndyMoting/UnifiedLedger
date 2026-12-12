package com.unifiedledger.ui.theme.glass

/**
 * The six Liquid Glass transparency levels of spec §7.1 (D-374 item 5), in the spec's order: five
 * personalization levels plus the independent `solid` accessibility fallback. [alpha] is the `lgAlpha`
 * fill opacity and [blurScale] multiplied the material preset's blur base (spec §7.3) —
 * transparency and material used to be two separate dimensions.
 *
 * **D-375 批 3（2026-12-12）：这一族的玻璃引擎已退役。** The backdrop sampling layer (handle, provider,
 * layer and source), the three material presets, the §7.2 rim/gloss/shadow vectors, the surface fill and
 * the degradation gate all went with the old top bar and bottom action bar, whose last call sites are
 * gone. What survives here is only the level enum itself: `UiTokens.glassLevel` still carries one value
 * per family (`HigTokens` builds it from this enum, and the P8 side keeps the `Default` fallback), so the
 * token surface and its tests keep the vocabulary while nothing renders glass from it any more.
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
