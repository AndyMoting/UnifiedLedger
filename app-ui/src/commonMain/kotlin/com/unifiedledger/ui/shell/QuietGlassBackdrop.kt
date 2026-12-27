package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop

/** True only when the active interface style preset renders the iOS liquid-glass treatment. */
internal fun isIosLiquidGlassEnabled(preset: UiStylePreset): Boolean = preset == UiStylePreset.IOS

/** Who owns the one recorded backdrop layer for a page. */
internal enum class QuietGlassBackdropSource {
    NONE,
    PROVIDED,
    REMEMBERED,
}

/**
 * Resolves the single backdrop owner for one page: non-iOS presets allocate nothing, a supplied
 * backdrop is reused so nested hosts never stack a second full-screen sample, and only a root iOS
 * page remembers one backdrop for its whole lifetime. Scroll progress is never an input here, so
 * rapid back-and-forth scrolling cannot add layers.
 */
internal fun quietGlassBackdropSource(
    preset: UiStylePreset,
    hasProvidedBackdrop: Boolean,
): QuietGlassBackdropSource =
    when {
        !isIosLiquidGlassEnabled(preset) -> QuietGlassBackdropSource.NONE
        hasProvidedBackdrop -> QuietGlassBackdropSource.PROVIDED
        else -> QuietGlassBackdropSource.REMEMBERED
    }

/** Remembers or reuses the page's single backdrop according to [quietGlassBackdropSource]. */
@Composable
internal fun rememberQuietGlassBackdrop(provided: MochiBackdrop? = null): MochiBackdrop? {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    return when (quietGlassBackdropSource(preset, hasProvidedBackdrop = provided != null)) {
        QuietGlassBackdropSource.NONE -> null
        QuietGlassBackdropSource.PROVIDED -> provided
        QuietGlassBackdropSource.REMEMBERED -> rememberMochiBackdrop(background = colors.bg)
    }
}

/**
 * Mirrors the active page backdrop for foreground chrome. Source subtrees, where the backdrop is
 * recorded, always provide `null` so no descendant can sample the layer it is being drawn into.
 */
internal val LocalActiveGlassBackdrop = staticCompositionLocalOf<MochiBackdrop?> { null }

/**
 * Page-scoped ambient underlay. On [UiStylePreset.IOS] it layers two low-alpha static warm
 * terracotta radial washes over the warm paper gradient so liquid glass has luminance and hue
 * variation to refract without hurting readability. On every other preset it paints only the flat
 * [DarkLedgerColors.bg].
 */
@Composable
internal fun QuietGlassAmbientBackground(modifier: Modifier = Modifier) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    if (!isIosLiquidGlassEnabled(preset)) {
        Box(modifier = modifier.background(colors.bg)) {}
        return
    }
    val dark = colors.bg.luminance() < 0.5f
    val baseBrush = Brush.verticalGradient(listOf(colors.bg, colors.bgDeep))
    val topGlow =
        if (dark) {
            QuietGlassDefaults.ambientTopGlowDark.copy(alpha = QuietGlassDefaults.ambientAccentAlphaDark)
        } else {
            QuietGlassDefaults.ambientTopGlowLight.copy(alpha = QuietGlassDefaults.ambientAccentAlphaLight)
        }
    val bottomGlow =
        if (dark) {
            QuietGlassDefaults.ambientBottomGlowDark.copy(alpha = QuietGlassDefaults.ambientSecondaryAlphaDark)
        } else {
            QuietGlassDefaults.ambientBottomGlowLight.copy(alpha = QuietGlassDefaults.ambientSecondaryAlphaLight)
        }
    Box(
        modifier =
            modifier
                .drawBehind {
                    val width = size.width
                    val height = size.height
                    drawRect(brush = baseBrush)
                    drawRect(
                        brush =
                            Brush.radialGradient(
                                colors = listOf(topGlow, Color.Transparent),
                                center =
                                    Offset(
                                        width * QuietGlassDefaults.ambientTopAnchorX,
                                        height * QuietGlassDefaults.ambientTopAnchorY,
                                    ),
                                radius = width * QuietGlassDefaults.ambientTopRadiusFactor,
                            ),
                    )
                    drawRect(
                        brush =
                            Brush.radialGradient(
                                colors = listOf(bottomGlow, Color.Transparent),
                                center =
                                    Offset(
                                        width * QuietGlassDefaults.ambientBottomAnchorX,
                                        height * QuietGlassDefaults.ambientBottomAnchorY,
                                    ),
                                radius = width * QuietGlassDefaults.ambientBottomRadiusFactor,
                            ),
                    )
                },
    )
}

/**
 * Full-page host that separates the backdrop source subtree from the foreground glass chrome.
 *
 * On [UiStylePreset.IOS] the [body] renders inside a `.mochiBackdropSource(backdrop)` box together
 * with the ambient underlay, and [LocalMochiBackdrop] is forced to `null` there so body content can
 * never self-sample. The [foreground] slot is a sibling painted afterwards with
 * [LocalMochiBackdrop] and [LocalActiveGlassBackdrop] restored to the freshly recorded backdrop.
 *
 * On [UiStylePreset.DEFAULT] and [UiStylePreset.NOTHING] no backdrop is allocated and both slots
 * render directly over a flat background, matching the pre-glass shell exactly.
 */
@Composable
internal fun QuietGlassPage(
    modifier: Modifier = Modifier,
    backdrop: MochiBackdrop? = null,
    body: @Composable BoxScope.() -> Unit,
    foreground: @Composable BoxScope.() -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    if (isIosLiquidGlassEnabled(preset)) {
        val resolvedBackdrop = requireNotNull(rememberQuietGlassBackdrop(provided = backdrop))
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .mochiBackdropSource(resolvedBackdrop),
            ) {
                QuietGlassAmbientBackground(Modifier.matchParentSize())
                CompositionLocalProvider(
                    LocalMochiBackdrop provides null,
                    LocalActiveGlassBackdrop provides null,
                ) {
                    body()
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalMochiBackdrop provides resolvedBackdrop,
                    LocalActiveGlassBackdrop provides resolvedBackdrop,
                ) {
                    foreground()
                }
            }
        }
    } else {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(colors.bg),
        ) {
            body()
            foreground()
        }
    }
}
