package com.unifiedledger.ui.theme.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S1 glass vectors (spec `docs/specs/2026-12-09-android-hig-visual-system-design.md` §7.1–§7.3;
 * ask item 6): the six transparency levels of §7.1, the three material presets of §7.3, the chromatic
 * switch that is off only for the solid fallback, the corner-radius clamp, and the parameters the
 * surface feeds to `drawBackdrop`.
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
    fun theThreeMaterialPresetsFollowTheSectionSevenTable() {
        assertEquals(
            listOf("Clear", "Soft", "Thick"),
            HigGlassMaterial.entries.map { it.name },
        )
        // 通透 Clear.
        assertEquals(1.6f.dp, HigGlassMaterial.Clear.blurBase)
        assertEquals(6.dp, HigGlassMaterial.Clear.refractionHeight)
        assertEquals(0.65f, HigGlassMaterial.Clear.refractionAmount)
        assertFalse(HigGlassMaterial.Clear.depthEffect)
        // 柔和 Soft.
        assertEquals(12.dp, HigGlassMaterial.Soft.blurBase)
        assertEquals(8.dp, HigGlassMaterial.Soft.refractionHeight)
        assertEquals(0.38f, HigGlassMaterial.Soft.refractionAmount)
        assertFalse(HigGlassMaterial.Soft.depthEffect)
        // 厚润 Thick (= Regular, the default).
        assertEquals(6.dp, HigGlassMaterial.Thick.blurBase)
        assertEquals(16.dp, HigGlassMaterial.Thick.refractionHeight)
        assertEquals(0.90f, HigGlassMaterial.Thick.refractionAmount)
        assertTrue(HigGlassMaterial.Thick.depthEffect)
    }

    @Test
    fun theDefaultMaterialIsTheRegularPreset() {
        assertEquals(
            higGlassSpec(HigGlassLevel.Default, dark = false, material = HigGlassMaterial.Thick),
            higGlassSpec(HigGlassLevel.Default, dark = false),
        )
    }

    @Test
    fun theBlurRadiusIsTheMaterialBaseTimesTheLevelScale() {
        HigGlassLevel.entries.forEach { level ->
            HigGlassMaterial.entries.forEach { material ->
                val expected = if (level.isSolid) 0.dp else material.blurBase * level.blurScale
                assertEquals(
                    expected,
                    higGlassSpec(level, dark = false, material = material).blurRadius,
                )
            }
        }
    }

    @Test
    fun theKeyPresetAndLevelCombinationsFollowTheSpec() {
        val thick = higGlassSpec(HigGlassLevel.Default, dark = false, material = HigGlassMaterial.Thick)
        assertEquals(6.dp, thick.blurRadius)
        assertEquals(16.dp, thick.refractionHeight)
        assertEquals(0.90f, thick.refractionAmount)
        assertTrue(thick.depthEffect)

        val soft = higGlassSpec(HigGlassLevel.Default, dark = false, material = HigGlassMaterial.Soft)
        assertEquals(12.dp, soft.blurRadius)
        assertEquals(8.dp, soft.refractionHeight)
        assertEquals(0.38f, soft.refractionAmount)
        assertFalse(soft.depthEffect)

        val clear = higGlassSpec(HigGlassLevel.Default, dark = false, material = HigGlassMaterial.Clear)
        assertEquals(1.6f.dp, clear.blurRadius)
        assertEquals(6.dp, clear.refractionHeight)
        assertEquals(0.65f, clear.refractionAmount)
        assertFalse(clear.depthEffect)

        // The transparency level still scales the material's blur base, and only that.
        assertEquals(
            6.dp * 1.3f,
            higGlassSpec(HigGlassLevel.Ultra, dark = false, material = HigGlassMaterial.Thick).blurRadius,
        )
        assertEquals(
            1.6f.dp * 0.5f,
            higGlassSpec(HigGlassLevel.Fully, dark = false, material = HigGlassMaterial.Clear).blurRadius,
        )
        assertEquals(
            12.dp * 1.15f,
            higGlassSpec(HigGlassLevel.Clear, dark = false, material = HigGlassMaterial.Soft).blurRadius,
        )
    }

    @Test
    fun theCornerRadiusClampsTheRefractionHeight() {
        assertEquals(
            10.dp,
            higGlassSpec(
                HigGlassLevel.Default,
                dark = false,
                material = HigGlassMaterial.Thick,
                minCornerRadius = 10.dp,
            ).refractionHeight,
        )
        assertEquals(
            3.dp,
            higGlassSpec(
                HigGlassLevel.Default,
                dark = false,
                material = HigGlassMaterial.Soft,
                minCornerRadius = 3.dp,
            ).refractionHeight,
        )
        // A radius above the preset ceiling leaves the preset value in place.
        assertEquals(
            16.dp,
            higGlassSpec(
                HigGlassLevel.Default,
                dark = false,
                material = HigGlassMaterial.Thick,
                minCornerRadius = 24.dp,
            ).refractionHeight,
        )
        assertEquals(
            6.dp,
            higGlassSpec(
                HigGlassLevel.Default,
                dark = false,
                material = HigGlassMaterial.Clear,
                minCornerRadius = 10.dp,
            ).refractionHeight,
        )
    }

    @Test
    fun theTintAndColorControlsFollowTheAppearanceAndTheTintBaseFollowsTheLevel() {
        val light = higGlassSpec(HigGlassLevel.Default, dark = false)
        val dark = higGlassSpec(HigGlassLevel.Default, dark = true)
        // §7.2: the tint base is white in light and 26,26,26 in dark, at the level alpha.
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.70f), light.tint)
        assertEquals(Color(0xFF1A1A1A).copy(alpha = 0.70f), dark.tint)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.42f), higGlassSpec(HigGlassLevel.Ultra, dark = false).tint)
        // The vibrancy approximation is the §7.3 regular column, independent of the material preset.
        assertEquals(1.8f, light.saturation)
        assertEquals(0.04f, light.brightness)
        assertEquals(0.08f, dark.brightness)
        assertTrue(light.chromaticAberration)
        assertTrue(dark.chromaticAberration)
    }

    @Test
    fun theSolidLevelKeepsTheTintButDropsEveryFilterOfEveryMaterial() {
        HigGlassMaterial.entries.forEach { material ->
            val solid = higGlassSpec(HigGlassLevel.Solid, dark = false, material = material)
            assertEquals(1f, solid.tint.alpha)
            assertEquals(Color(0xFFFFFFFF).copy(alpha = 1f), solid.tint)
            assertEquals(0.dp, solid.blurRadius)
            assertEquals(0.dp, solid.refractionHeight)
            assertEquals(0f, solid.refractionAmount)
            assertFalse(solid.depthEffect)
            assertFalse(solid.chromaticAberration)
        }
    }
}
