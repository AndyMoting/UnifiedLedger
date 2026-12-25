package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.unifiedledger.ui.shell.isIosLiquidGlassEnabled
import com.unifiedledger.ui.shell.quietGlassAccentTint
import com.unifiedledger.ui.shell.quietGlassIconTint
import com.unifiedledger.ui.shell.quietGlassLabelTint
import com.unifiedledger.ui.shell.quietGlassSecondaryTint
import com.unifiedledger.ui.shell.quietGlassSurfaceTone
import com.unifiedledger.ui.shell.quietScrollEdgeAlpha
import com.unifiedledger.ui.shell.shouldUseGlassSurface
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * iOS liquid-glass activation policy, scroll-edge blur ramp and adaptive Midnight Glass contrast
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
    fun glassSurfaceTonesMatchMidnightGlassPalette() {
        assertEquals(Color(0xFFF8F8F6), quietGlassSurfaceTone(false))
        assertEquals(Color(0xFF191E2E), quietGlassSurfaceTone(true))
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
        assertTrue(contrastRatio(lightProminent, lightSurface) >= 4.5f)
        assertTrue(contrastRatio(darkProminent, darkSurface) >= 4.5f)
    }

    private fun assertAtLeastAa(
        foreground: Color,
        background: Color,
    ) {
        val contrast = contrastRatio(foreground, background)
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
