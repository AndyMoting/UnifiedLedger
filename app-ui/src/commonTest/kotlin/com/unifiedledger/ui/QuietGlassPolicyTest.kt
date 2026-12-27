package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.unifiedledger.ui.shell.QuietHeaderEdgeTreatment
import com.unifiedledger.ui.shell.isIosLiquidGlassEnabled
import com.unifiedledger.ui.shell.quietGlassAccentTint
import com.unifiedledger.ui.shell.quietGlassIconTint
import com.unifiedledger.ui.shell.quietGlassLabelTint
import com.unifiedledger.ui.shell.quietGlassSecondaryTint
import com.unifiedledger.ui.shell.quietGlassSurfaceTone
import com.unifiedledger.ui.shell.quietHeaderCollapseProgress
import com.unifiedledger.ui.shell.quietHeaderEdgeTreatment
import com.unifiedledger.ui.shell.quietHeaderSeparatorAlpha
import com.unifiedledger.ui.shell.quietScrollEdgeAlpha
import com.unifiedledger.ui.shell.shouldUseGlassSurface
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import ui.feice.mochi.effect.glass.MochiGlassContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * iOS liquid-glass activation policy, scroll-edge blur ramp and adaptive Warm Paper glass contrast
 * helpers.
 */
class QuietGlassPolicyTest {
    @Test
    fun liquidGlassIsEnabledOnlyForTheIosPreset() {
        assertTrue(isIosLiquidGlassEnabled(UiStylePreset.IOS))
        assertFalse(isIosLiquidGlassEnabled(UiStylePreset.DEFAULT))
        assertFalse(isIosLiquidGlassEnabled(UiStylePreset.NOTHING))
    }

    @Test
    fun glassSurfaceFallsBackWithoutIosPresetOrBackdrop() {
        for (preset in UiStylePreset.entries) {
            assertEquals(
                preset == UiStylePreset.IOS,
                shouldUseGlassSurface(preset, hasBackdrop = true),
            )
            assertFalse(shouldUseGlassSurface(preset, hasBackdrop = false))
        }
    }

    @Test
    fun scrollEdgeAlphaStaysZeroAtRestRampsLinearlyAndClampsToOne() {
        assertEquals(0f, quietScrollEdgeAlpha(0, 0))
        assertEquals(0f, quietScrollEdgeAlpha(0, -4))
        assertEquals(0.5f, quietScrollEdgeAlpha(0, 32))
        assertEquals(1f, quietScrollEdgeAlpha(0, 64))
        assertEquals(1f, quietScrollEdgeAlpha(0, 240))
        assertEquals(1f, quietScrollEdgeAlpha(1, 0))
        assertEquals(0.25f, quietScrollEdgeAlpha(0, 16, rampPx = 64f))
        assertEquals(1f, quietScrollEdgeAlpha(0, 16, rampPx = 0f))
    }

    @Test
    fun headerCollapseProgressSharesTheScrollEdgeRampAtZeroThresholdAndBeyond() {
        assertEquals(0f, quietHeaderCollapseProgress(0, 0))
        assertEquals(0f, quietHeaderCollapseProgress(0, -12))
        assertEquals(0.5f, quietHeaderCollapseProgress(0, 32))
        assertEquals(1f, quietHeaderCollapseProgress(0, 64))
        assertEquals(1f, quietHeaderCollapseProgress(0, 500))
        assertEquals(1f, quietHeaderCollapseProgress(1, 0))
        assertTrue(quietHeaderCollapseProgress(0, 64) >= quietHeaderCollapseProgress(0, 32))
        assertEquals(0f, quietHeaderCollapseProgress(0, 0, thresholdPx = 0f))
        assertEquals(1f, quietHeaderCollapseProgress(0, 1, thresholdPx = 0f))
        assertEquals(
            quietScrollEdgeAlpha(0, 16, rampPx = 0f),
            quietHeaderCollapseProgress(0, 16, thresholdPx = 0f),
        )
        for (offset in listOf(-64, -1, 0, 1, 16, 32, 48, 63, 64, 65, 300)) {
            assertEquals(
                quietScrollEdgeAlpha(0, offset),
                quietHeaderCollapseProgress(0, offset),
                "offset=$offset",
            )
        }
    }

    @Test
    fun reducedMotionEdgeUsesCrispStaticSeparatorInsteadOfSoftFade() {
        assertEquals(QuietHeaderEdgeTreatment.NONE, quietHeaderEdgeTreatment(0f, reducedMotion = true))
        assertEquals(QuietHeaderEdgeTreatment.NONE, quietHeaderEdgeTreatment(-0.5f, reducedMotion = false))
        assertEquals(QuietHeaderEdgeTreatment.STATIC_SEPARATOR, quietHeaderEdgeTreatment(0.05f, reducedMotion = true))
        assertEquals(QuietHeaderEdgeTreatment.SOFT_FADE, quietHeaderEdgeTreatment(0.05f, reducedMotion = false))
        assertEquals(1f, quietHeaderSeparatorAlpha(0.05f, reducedMotion = true))
        assertEquals(0f, quietHeaderSeparatorAlpha(0f, reducedMotion = true))
        assertEquals(0f, quietHeaderSeparatorAlpha(0.9f, reducedMotion = false))
    }

    @Test
    fun glassSurfaceTonesMatchWarmPaperPalette() {
        assertEquals(Color(0xFFFAF9F5), quietGlassSurfaceTone(false))
        assertEquals(Color(0xFF24231F), quietGlassSurfaceTone(true))
    }

    @Test
    fun adaptiveGlassTintsMeetWcagAaOnLightAndDarkGlass() {
        val light = lightLedgerColors(UiStylePreset.IOS)
        val dark = darkLedgerColors(UiStylePreset.IOS)
        val lightSurface = quietGlassSurfaceTone(false)
        val darkSurface = quietGlassSurfaceTone(true)

        assertAtLeastAa(quietGlassLabelTint(dark = false, ink = light.ink, surface = lightSurface), lightSurface)
        assertAtLeastAa(quietGlassSecondaryTint(dark = false, ink2 = light.ink2, surface = lightSurface), lightSurface)
        assertAtLeastAa(quietGlassAccentTint(light.accent, dark = false, ink = light.ink, surface = lightSurface), lightSurface)
        assertAtLeastAa(quietGlassIconTint(dark = false, prominent = false, ink = light.ink, surface = lightSurface), lightSurface)

        assertAtLeastAa(quietGlassLabelTint(dark = true, ink = dark.ink, surface = darkSurface), darkSurface)
        assertAtLeastAa(quietGlassSecondaryTint(dark = true, ink2 = dark.ink2, surface = darkSurface), darkSurface)
        assertAtLeastAa(quietGlassAccentTint(dark.accent, dark = true, ink = dark.ink, surface = darkSurface), darkSurface)
        assertAtLeastAa(quietGlassIconTint(dark = true, prominent = false, ink = dark.ink, surface = darkSurface), darkSurface)
    }

    @Test
    fun prominentGlassIconTintIsAdaptiveAndNeverWhiteOnLightGlass() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        val lightSurface = quietGlassSurfaceTone(false)
        val darkSurface = quietGlassSurfaceTone(true)

        val lightProminent = quietGlassIconTint(dark = false, prominent = true, ink = light.ink, surface = lightSurface)
        val darkProminent = quietGlassIconTint(dark = true, prominent = true, ink = dark.ink, surface = darkSurface)

        assertNotEquals(Color.White, lightProminent)
        assertEquals(light.ink, lightProminent)
        assertAtLeastAa(lightProminent, lightSurface)
        assertAtLeastAa(darkProminent, darkSurface)
        assertTrue(contrastRatio(lightProminent.compositeOver(lightSurface), lightSurface) >= 4.5f)
        assertTrue(contrastRatio(darkProminent.compositeOver(darkSurface), darkSurface) >= 4.5f)
    }

    @Test
    fun translucentLightGlassSecondaryInkIsContrastedAfterCompositing() {
        val light = lightLedgerColors()
        val surface = quietGlassSurfaceTone(false)
        val rawSecondary = MochiGlassContent.secondary(dark = false)
        assertTrue(rawSecondary.alpha < 1f, "the Mochi secondary tint is translucent")
        val adjusted = quietGlassSecondaryTint(dark = false, ink2 = light.ink2, surface = surface)
        val composited = adjusted.compositeOver(surface)
        assertAtLeastAa(composited, surface)
        assertTrue(
            contrastRatio(rawSecondary.compositeOver(surface), surface) < 4.5f,
            "the unadjusted translucent secondary tint must not be mistaken for AA text",
        )
    }

    private fun assertAtLeastAa(
        foreground: Color,
        background: Color,
    ) {
        val contrast = contrastRatio(foreground.compositeOver(background), background)
        assertTrue(
            contrast >= 4.5f,
            "Expected WCAG AA contrast >= 4.5 between $foreground and $background but was $contrast",
        )
    }

    private fun contrastRatio(
        first: Color,
        second: Color,
    ): Float {
        val lighter = maxOf(first.luminance(), second.luminance())
        val darker = minOf(first.luminance(), second.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
