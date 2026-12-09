package com.unifiedledger.ui.theme.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One row of the §7.1 transparency table, asserted item by item rather than reflexively. */
private data class LevelRow(
    val level: HigGlassLevel,
    val alpha: Float,
    val blurScale: Float,
    val isSolid: Boolean,
    val chromaticAberration: Boolean,
)

/**
 * S1 glass vectors (spec `docs/specs/2026-12-09-android-hig-visual-system-design.md` §7.1–§7.3,
 * D-374 决定 5): the six transparency levels, the three material presets, the §7.2 rim/gloss/shadow
 * layers and the dark tint override, the corner-radius clamp, and the parameters the surface feeds to
 * `drawBackdrop`.
 */
class HigGlassLevelTest {
    @Test
    fun theSixLevelsFollowTheSpecTableInOrder() {
        assertEquals(
            listOf("Ultra", "Clear", "Default", "Tinted", "Fully", "Solid"),
            HigGlassLevel.entries.map { it.name },
        )
        val table =
            listOf(
                LevelRow(HigGlassLevel.Ultra, 0.42f, 1.3f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Clear, 0.55f, 1.15f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Default, 0.70f, 1.0f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Tinted, 0.86f, 0.75f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Fully, 0.96f, 0.5f, isSolid = false, chromaticAberration = true),
                LevelRow(HigGlassLevel.Solid, 1.0f, 0.0f, isSolid = true, chromaticAberration = false),
            )
        assertEquals(HigGlassLevel.entries, table.map { it.level })
        table.forEach { row ->
            assertEquals(row.alpha, row.level.alpha)
            assertEquals(row.blurScale, row.level.blurScale)
            assertEquals(row.isSolid, row.level.isSolid)
            assertEquals(row.chromaticAberration, row.level.chromaticAberration)
        }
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
        // 实现自选的近似值（§7.3 只给 Web 近似列：saturate/brightness），不是规格证据；它们固定成
        // 厚润列的值，S2 若逐预设调色需先扩 HigGlassMaterial。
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

    @Test
    fun theRimGlossAndShadowLayersFollowTheSectionSevenTable() {
        val light = higGlassStyle(dark = false, level = HigGlassLevel.Default)
        val dark = higGlassStyle(dark = true, level = HigGlassLevel.Default)
        // §7.2 边光三段：浅 .72/.36/.12，深 .36/.18/.07.
        assertEquals(Color.White.copy(alpha = 0.72f), light.rim1)
        assertEquals(Color.White.copy(alpha = 0.36f), light.rim2)
        assertEquals(Color.White.copy(alpha = 0.12f), light.rim3)
        assertEquals(Color.White.copy(alpha = 0.36f), dark.rim1)
        assertEquals(Color.White.copy(alpha = 0.18f), dark.rim2)
        assertEquals(Color.White.copy(alpha = 0.07f), dark.rim3)
        // §7.2 gloss：浅 .12，深 .06.
        assertEquals(Color.White.copy(alpha = 0.12f), light.gloss)
        assertEquals(Color.White.copy(alpha = 0.06f), dark.gloss)
        // §7.2 投影：普通 0 8 15（浅 .06 / 深 .08），浮层 0 8 48（浅 .25 / 深 .45）.
        assertEquals(15.dp, light.shadowRadius)
        assertEquals(0.06f, light.shadowAlpha)
        assertEquals(0.08f, dark.shadowAlpha)
        val lightMenu = higGlassStyle(dark = false, level = HigGlassLevel.Default, surface = HigGlassSurfaceKind.Menu)
        assertEquals(48.dp, lightMenu.shadowRadius)
        assertEquals(0.25f, lightMenu.shadowAlpha)
        assertEquals(
            0.45f,
            higGlassStyle(dark = true, level = HigGlassLevel.Default, surface = HigGlassSurfaceKind.Menu).shadowAlpha,
        )
    }

    @Test
    fun theSurfaceKindMovesTheRimGradientStopsAndTheFloatingShadow() {
        // §7.2 止点：常规玻璃/工具栏 30→64，操作菜单 42，Sheet 45.
        assertEquals(0.30f, HigGlassSurfaceKind.Default.rimStopStart)
        assertEquals(0.64f, HigGlassSurfaceKind.Default.rimStopEnd)
        assertEquals(0.42f, HigGlassSurfaceKind.Menu.rimStopStart)
        assertEquals(0.42f, HigGlassSurfaceKind.Menu.rimStopEnd)
        assertEquals(0.45f, HigGlassSurfaceKind.Sheet.rimStopStart)
        assertEquals(0.45f, HigGlassSurfaceKind.Sheet.rimStopEnd)
        // The accessory has no stop of its own; it reads like the default surface.
        assertEquals(HigGlassSurfaceKind.Default.rimStopStart, HigGlassSurfaceKind.Accessory.rimStopStart)
        assertEquals(HigGlassSurfaceKind.Default.rimStopEnd, HigGlassSurfaceKind.Accessory.rimStopEnd)
        assertTrue(HigGlassSurfaceKind.Menu.floating)
        assertTrue(HigGlassSurfaceKind.Sheet.floating)
        assertFalse(HigGlassSurfaceKind.Default.floating)
        assertFalse(HigGlassSurfaceKind.Accessory.floating)
        assertEquals(15.dp, higGlassStyle(dark = true, level = HigGlassLevel.Fully, surface = HigGlassSurfaceKind.Accessory).shadowRadius)
        assertEquals(48.dp, higGlassStyle(dark = true, level = HigGlassLevel.Fully, surface = HigGlassSurfaceKind.Sheet).shadowRadius)
    }

    @Test
    fun onlyTheMenuAndAccessoryOverrideTheDarkTintAtTheTwoHighestTransparencyLevels() {
        // §7.2：深色 ultra 档覆盖 .62，clear 档 .60，且只作用于操作菜单与底部 accessory.
        assertEquals(
            Color(0xFF1A1A1A).copy(alpha = 0.62f),
            higGlassStyle(dark = true, level = HigGlassLevel.Ultra, surface = HigGlassSurfaceKind.Menu).tintOverride,
        )
        assertEquals(
            Color(0xFF1A1A1A).copy(alpha = 0.60f),
            higGlassStyle(dark = true, level = HigGlassLevel.Clear, surface = HigGlassSurfaceKind.Accessory).tintOverride,
        )
        assertNull(higGlassStyle(dark = true, level = HigGlassLevel.Ultra, surface = HigGlassSurfaceKind.Default).tintOverride)
        assertNull(higGlassStyle(dark = true, level = HigGlassLevel.Ultra, surface = HigGlassSurfaceKind.Sheet).tintOverride)
        assertNull(higGlassStyle(dark = true, level = HigGlassLevel.Default, surface = HigGlassSurfaceKind.Menu).tintOverride)
        assertNull(higGlassStyle(dark = false, level = HigGlassLevel.Ultra, surface = HigGlassSurfaceKind.Menu).tintOverride)
    }
}
