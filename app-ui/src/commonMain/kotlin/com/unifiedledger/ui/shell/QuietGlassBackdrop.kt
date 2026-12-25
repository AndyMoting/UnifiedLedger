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

private val MIDNIGHT_DEEP_BACKDROP = Color(0xFF0B0D16)
private val MIDNIGHT_TOP_GLOW_DARK = Color(0xFF34518B)
private val MIDNIGHT_TOP_GLOW_LIGHT = Color(0xFF8794D8)
private val MIDNIGHT_BOTTOM_GLOW_DARK = Color(0xFF2B3A6B)
private val MIDNIGHT_BOTTOM_GLOW_LIGHT = Color(0xFF8E9BB0)
private const val MIDNIGHT_TOP_GLOW_ALPHA_DARK = 0.18f
private const val MIDNIGHT_TOP_GLOW_ALPHA_LIGHT = 0.045f
private const val MIDNIGHT_BOTTOM_GLOW_ALPHA_DARK = 0.035f
private const val MIDNIGHT_BOTTOM_GLOW_ALPHA_LIGHT = 0.025f
private const val MIDNIGHT_TOP_ANCHOR_X = 0.65f
private const val MIDNIGHT_TOP_RADIUS_FACTOR = 1.1f
private const val MIDNIGHT_BOTTOM_ANCHOR_X = 0.5f
private const val MIDNIGHT_BOTTOM_ANCHOR_Y = 0.96f
private const val MIDNIGHT_BOTTOM_RADIUS_FACTOR = 0.85f

/** True only when the active interface style preset renders the iOS liquid-glass treatment. */
internal fun isIosLiquidGlassEnabled(preset: UiStylePreset): Boolean = preset == UiStylePreset.IOS

/**
 * Mirrors the active page backdrop for foreground chrome. Source subtrees, where the backdrop is
 * recorded, always provide `null` so no descendant can sample the layer it is being drawn into.
 */
internal val LocalActiveGlassBackdrop = staticCompositionLocalOf<MochiBackdrop?> { null }

/**
 * Page-scoped ambient underlay. On [UiStylePreset.IOS] it layers two low-alpha static radial
 * washes over the base background so liquid glass has luminance and hue variation to refract
 * without hurting readability. On every other preset it paints only the flat [DarkLedgerColors.bg].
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
    val baseBrush =
        if (dark) {
            Brush.verticalGradient(listOf(colors.bg, MIDNIGHT_DEEP_BACKDROP))
        } else {
            Brush.verticalGradient(listOf(colors.bg, colors.bg))
        }
    val topGlow =
        if (dark) {
            MIDNIGHT_TOP_GLOW_DARK.copy(alpha = MIDNIGHT_TOP_GLOW_ALPHA_DARK)
        } else {
            MIDNIGHT_TOP_GLOW_LIGHT.copy(alpha = MIDNIGHT_TOP_GLOW_ALPHA_LIGHT)
        }
    val bottomGlow =
        if (dark) {
            MIDNIGHT_BOTTOM_GLOW_DARK.copy(alpha = MIDNIGHT_BOTTOM_GLOW_ALPHA_DARK)
        } else {
            MIDNIGHT_BOTTOM_GLOW_LIGHT.copy(alpha = MIDNIGHT_BOTTOM_GLOW_ALPHA_LIGHT)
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
                                center = Offset(width * MIDNIGHT_TOP_ANCHOR_X, 0f),
                                radius = width * MIDNIGHT_TOP_RADIUS_FACTOR,
                            ),
                    )
                    drawRect(
                        brush =
                            Brush.radialGradient(
                                colors = listOf(bottomGlow, Color.Transparent),
                                center = Offset(width * MIDNIGHT_BOTTOM_ANCHOR_X, height * MIDNIGHT_BOTTOM_ANCHOR_Y),
                                radius = width * MIDNIGHT_BOTTOM_RADIUS_FACTOR,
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
        val resolvedBackdrop = backdrop ?: rememberMochiBackdrop(background = colors.bg)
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
