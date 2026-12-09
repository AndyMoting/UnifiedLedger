package com.unifiedledger.ui.theme.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S1 glass vectors (spec `docs/specs/2026-12-09-android-hig-visual-system-design.md` §7.1–§7.3;
 * ask item 6): the six personalization levels, the chromatic switch that is off only for the solid
 * fallback, and the material parameters the surface feeds to `drawBackdrop`.
 */
class HigGlassLevelTest {
    @Test
    fun theSixLevelsFollowTheSpecTableInOrder() {
        assertEquals(
            listOf("Ultra", "Clear", "Default", "Tinted", "Fully", "Solid"),
            HigGlassLevel.entries.map { it.name },
        )
        assertEquals(0.42f, HigGlassLevel.Ultra.alpha)
        assertEquals(1.3f, HigGlassLevel.Ultra.blurScale)
        assertEquals(0.55f, HigGlassLevel.Clear.alpha)
        assertEquals(1.15f, HigGlassLevel.Clear.blurScale)
        assertEquals(0.70f, HigGlassLevel.Default.alpha)
        assertEquals(1.0f, HigGlassLevel.Default.blurScale)
        assertEquals(0.86f, HigGlassLevel.Tinted.alpha)
        assertEquals(0.75f, HigGlassLevel.Tinted.blurScale)
        assertEquals(0.96f, HigGlassLevel.Fully.alpha)
        assertEquals(0.5f, HigGlassLevel.Fully.blurScale)
        assertEquals(1.0f, HigGlassLevel.Solid.alpha)
        assertEquals(0.0f, HigGlassLevel.Solid.blurScale)
    }

    @Test
    fun onlyTheSolidLevelIsTheOpacityFreeAccessibilityFallback() {
        HigGlassLevel.entries.forEach { level ->
            assertEquals(level == HigGlassLevel.Solid, level.isSolid)
            assertEquals(level != HigGlassLevel.Solid, level.chromaticAberration)
        }
        assertTrue(HigGlassLevel.Solid.isSolid)
        assertFalse(HigGlassLevel.Fully.isSolid)
    }

    @Test
    fun theBlurRadiusScalesTheTwelveDpBaseAndVanishesOnTheSolidLevel() {
        HigGlassLevel.entries.forEach { level ->
            assertEquals(12.dp * level.blurScale, level.blurRadius)
        }
        assertEquals(0.dp, HigGlassLevel.Solid.blurRadius)
        assertEquals(12.dp, HigGlassLevel.Default.blurRadius)
    }

    @Test
    fun theMaterialSpecUsesTheRegularPresetAndTheThemeTintBase() {
        val light = higGlassSpec(HigGlassLevel.Default, dark = false)
        val dark = higGlassSpec(HigGlassLevel.Default, dark = true)
        // §7.2: the tint base is white in light and 26,26,26 in dark, at the level alpha.
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.70f), light.tint)
        assertEquals(Color(0xFF1A1A1A).copy(alpha = 0.70f), dark.tint)
        assertEquals(12.dp, light.blurRadius)
        // §7.3 regular ("thick") preset, refraction height capped at the 16dp ceiling (spec §17.9).
        assertEquals(16.dp, light.refractionHeight)
        assertEquals(0.90f, light.refractionAmount)
        assertTrue(light.depthEffect)
        assertTrue(light.chromaticAberration)
        assertTrue(dark.chromaticAberration)
        assertEquals(1.8f, light.saturation)
        assertEquals(0.04f, light.brightness)
        assertEquals(0.08f, dark.brightness)
    }

    @Test
    fun theSolidLevelKeepsTheTintButDropsEveryFilter() {
        val solid = higGlassSpec(HigGlassLevel.Solid, dark = false)
        assertEquals(1f, solid.tint.alpha)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 1f), solid.tint)
        assertEquals(0.dp, solid.blurRadius)
        assertFalse(solid.chromaticAberration)
        assertEquals(0.dp, solid.refractionHeight)
        assertEquals(0f, solid.refractionAmount)
        assertFalse(solid.depthEffect)
    }
}
