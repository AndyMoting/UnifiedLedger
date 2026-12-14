package com.unifiedledger.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S1 token vectors (spec `docs/specs/archive/2026-12-09-android-hig-visual-system-design.md` §3.1/§4/§5/§6,
 * D-374 items 1/7): the P8 adapter restores the sixteen frozen `P8Palette` fields value for value —
 * the P8 design family therefore renders exactly what it rendered before — and the HIG adapter reads
 * the spec tables verbatim.
 */
class UiTokensTest {
    private val darkPalette = p8DarkPalette()
    private val lightPalette = p8LightPalette()

    @Test
    fun theP8AdapterRestoresTheSixteenFrozenFieldsValueForValue() {
        listOf(darkPalette, lightPalette).forEach { palette ->
            val tokens = p8Tokens(palette)
            assertEquals(palette.page, tokens.page)
            assertEquals(palette.card, tokens.card)
            assertEquals(palette.cardRadius, tokens.cardRadius)
            assertEquals(palette.dock, tokens.dock)
            assertEquals(palette.dockRadius, tokens.dockRadius)
            assertEquals(palette.stroke, tokens.stroke)
            assertEquals(palette.divider, tokens.divider)
            assertEquals(palette.onSurface, tokens.onSurface)
            assertEquals(palette.onSurfaceVariant, tokens.onSurfaceVariant)
            assertEquals(palette.disabledFaint, tokens.disabledFaint)
            assertEquals(palette.accent, tokens.accent)
            assertEquals(palette.accentSelectedBackground, tokens.accentSelectedBackground)
            assertEquals(palette.expense, tokens.expense)
            assertEquals(palette.income, tokens.income)
            assertEquals(palette.categoryTints, tokens.categoryTints)
            assertEquals(palette.categoryGlyph, tokens.categoryGlyph)
        }
    }

    @Test
    fun theP8AdapterMapsTheHigRolesOntoTheNearestP8Value() {
        listOf(darkPalette, lightPalette).forEach { palette ->
            val tokens = p8Tokens(palette)
            assertEquals(palette.onSurface, tokens.label)
            assertEquals(palette.onSurfaceVariant, tokens.label2)
            assertEquals(palette.disabledFaint, tokens.label3)
            assertEquals(palette.divider, tokens.label4)
            assertEquals(palette.divider, tokens.separator)
            assertEquals(palette.stroke, tokens.separatorOpaque)
            assertEquals(palette.accentSelectedBackground, tokens.fill1)
            assertEquals(palette.divider, tokens.fill2)
            assertEquals(palette.divider, tokens.fill3)
            assertEquals(palette.divider, tokens.fill4)
            assertEquals(palette.accent, tokens.tint)
            assertEquals(palette.accent, tokens.tintInk)
            assertEquals(palette.accent, tokens.tintFill)
            assertEquals(palette.accent.copy(alpha = 0.35f), tokens.tintShadow)
            assertEquals(palette.income, tokens.positive)
            assertEquals(palette.income, tokens.positiveInk)
            assertEquals(palette.expense, tokens.negative)
            assertEquals(palette.expense, tokens.negativeInk)
            assertEquals(palette.expense, tokens.warningInk)
            assertEquals(palette.expense, tokens.badgeBg)
            assertEquals(palette.page, tokens.grouped)
            assertEquals(palette.card, tokens.grouped2)
            assertEquals(palette.page, tokens.grouped3)
            assertEquals(palette.card, tokens.bgPrimary)
            assertEquals(palette.page, tokens.bgSecondary)
            assertEquals(palette.card, tokens.bgTertiary)
            assertEquals(palette.categoryTints, tokens.chartSeries)
        }
    }

    @Test
    fun theP8AdapterRotatesTheFourCategoryTintsIntoEightSlots() {
        listOf(darkPalette, lightPalette).forEach { palette ->
            val tints = palette.categoryTints
            val tokens = p8Tokens(palette)
            assertEquals(
                listOf(tints[0], tints[1], tints[2], tints[3], tints[0], tints[1], tints[2], tints[3]),
                tokens.categorySlots,
            )
        }
    }

    @Test
    fun theP8AdapterTagsTheAppearanceInstanceAndKeepsTheDefaultGlassLevel() {
        assertFalse(p8Tokens(darkPalette).dark)
        assertTrue(p8Tokens(darkPalette, dark = true).dark)
        assertFalse(p8Tokens(lightPalette).dark)
        assertEquals(HigGlassLevel.Default, p8Tokens(lightPalette).glassLevel)
        assertEquals(p8TypeScale, p8Tokens(lightPalette).type)
    }

    @Test
    fun theP8TypeScaleIsTheUnchangedMaterial3Default() {
        val material = Typography()
        assertEquals(material.displaySmall, p8TypeScale.largeTitle)
        assertEquals(material.headlineLarge, p8TypeScale.title1)
        assertEquals(material.headlineMedium, p8TypeScale.title2)
        assertEquals(material.headlineSmall, p8TypeScale.title3)
        assertEquals(material.titleLarge, p8TypeScale.headline)
        assertEquals(material.bodyLarge, p8TypeScale.body)
        assertEquals(material.bodyMedium, p8TypeScale.callout)
        assertEquals(material.bodySmall, p8TypeScale.subhead)
        assertEquals(material.labelLarge, p8TypeScale.footnote)
        assertEquals(material.labelMedium, p8TypeScale.caption1)
        assertEquals(material.labelSmall, p8TypeScale.caption2)
    }

    @Test
    fun theHigAdapterReadsTheSemanticColorTable() {
        val light = higTokens(dark = false)
        val dark = higTokens(dark = true)
        assertEquals(Color(0xFF000000), light.label)
        assertEquals(Color(0xFFFFFFFF), dark.label)
        assertEquals(Color(0xFF3C3C43).copy(alpha = 0.78f), light.label2)
        assertEquals(Color(0xFFEBEBF5).copy(alpha = 0.78f), dark.label2)
        assertEquals(Color(0xFF3C3C43).copy(alpha = 0.30f), light.label3)
        assertEquals(Color(0xFFEBEBF5).copy(alpha = 0.30f), dark.label3)
        assertEquals(Color(0xFF3C3C43).copy(alpha = 0.18f), light.label4)
        assertEquals(Color(0xFFEBEBF5).copy(alpha = 0.18f), dark.label4)
        // The legacy sixteen ride the HIG roles of the same meaning (D-374 决定 1).
        assertEquals(light.grouped, light.page)
        assertEquals(light.grouped2, light.card)
        assertEquals(light.grouped, light.dock)
        assertEquals(light.separatorOpaque, light.stroke)
        assertEquals(light.separator, light.divider)
        assertEquals(light.label, light.onSurface)
        assertEquals(light.label2, light.onSurfaceVariant)
        assertEquals(light.label3, light.disabledFaint)
        assertEquals(light.tintInk, light.accent)
        assertEquals(light.label, light.expense)
        assertEquals(light.positiveInk, light.income)
        assertEquals(light.label, light.categoryGlyph)
        assertEquals(16.dp, light.cardRadius)
        assertEquals(31.dp, light.dockRadius)
        assertEquals(16.dp, dark.cardRadius)
        assertEquals(31.dp, dark.dockRadius)
    }

    @Test
    fun theHigAdapterReadsTheBaseSurfaceTable() {
        val light = higTokens(dark = false)
        val dark = higTokens(dark = true)
        assertEquals(Color(0xFFFFFFFF), light.bgPrimary)
        assertEquals(Color(0xFF000000), dark.bgPrimary)
        assertEquals(Color(0xFFF2F2F7), light.bgSecondary)
        assertEquals(Color(0xFF1C1C1E), dark.bgSecondary)
        assertEquals(Color(0xFFFFFFFF), light.bgTertiary)
        assertEquals(Color(0xFF2C2C2E), dark.bgTertiary)
        assertEquals(Color(0xFFF2F2F7), light.grouped)
        assertEquals(Color(0xFF000000), dark.grouped)
        assertEquals(Color(0xFFFFFFFF), light.grouped2)
        assertEquals(Color(0xFF1C1C1E), dark.grouped2)
        assertEquals(Color(0xFFF2F2F7), light.grouped3)
        assertEquals(Color(0xFF2C2C2E), dark.grouped3)
        assertEquals(Color(0xFF3C3C43).copy(alpha = 0.29f), light.separator)
        assertEquals(Color(0xFF545458).copy(alpha = 0.65f), dark.separator)
        assertEquals(Color(0xFFC6C6C8), light.separatorOpaque)
        assertEquals(Color(0xFF38383A), dark.separatorOpaque)
        assertEquals(Color(0xFF787880).copy(alpha = 0.20f), light.fill1)
        assertEquals(Color(0xFF787880).copy(alpha = 0.36f), dark.fill1)
        assertEquals(Color(0xFF787880).copy(alpha = 0.16f), light.fill2)
        assertEquals(Color(0xFF787880).copy(alpha = 0.32f), dark.fill2)
        assertEquals(Color(0xFF767680).copy(alpha = 0.12f), light.fill3)
        assertEquals(Color(0xFF767680).copy(alpha = 0.24f), dark.fill3)
        assertEquals(Color(0xFF747480).copy(alpha = 0.08f), light.fill4)
        assertEquals(Color(0xFF747480).copy(alpha = 0.18f), dark.fill4)
    }

    @Test
    fun theHigAdapterReadsTheTintAndStatusColorTable() {
        val light = higTokens(dark = false)
        val dark = higTokens(dark = true)
        assertEquals(Color(0xFF0088FF), light.tint)
        assertEquals(Color(0xFF0091FF), dark.tint)
        assertEquals(Color(0xFF0060C0), light.tintInk)
        assertEquals(Color(0xFF4DA3FF), dark.tintInk)
        assertEquals(Color(0xFF0070E0), light.tintFill)
        assertEquals(Color(0xFF0A6BE0), dark.tintFill)
        assertEquals(Color(0xFF0088FF).copy(alpha = 0.35f), light.tintShadow)
        assertEquals(Color(0xFF0091FF).copy(alpha = 0.40f), dark.tintShadow)
        assertEquals(Color(0xFF34C759), light.positive)
        assertEquals(Color(0xFF30D158), dark.positive)
        assertEquals(Color(0xFF2E7D32), light.positiveInk)
        assertEquals(Color(0xFF30D158), dark.positiveInk)
        assertEquals(Color(0xFFFF383C), light.negative)
        assertEquals(Color(0xFFFF4245), dark.negative)
        assertEquals(Color(0xFFB71C1C), light.negativeInk)
        assertEquals(Color(0xFFFF7A7D), dark.negativeInk)
        assertEquals(Color(0xFF9A5B00), light.warningInk)
        assertEquals(Color(0xFFFFCF99), dark.warningInk)
        assertEquals(Color(0xFFB3261E), light.badgeBg)
        assertEquals(Color(0xFFD32F2F), dark.badgeBg)
        // §4.2: the selected background is the tint mixed at 12%.
        assertEquals(light.tint.copy(alpha = 0.12f), light.accentSelectedBackground)
        assertEquals(dark.tint.copy(alpha = 0.12f), dark.accentSelectedBackground)
    }

    @Test
    fun theHigCategorySlotsFollowTheEightSlotOrder() {
        assertEquals(
            listOf(
                Color(0xFF0088FF),
                Color(0xFFFF8D28),
                Color(0xFFCB30E0),
                Color(0xFFFF2D55),
                Color(0xFF00C3D0),
                Color(0xFF6155F5),
                Color(0xFFAC7F5E),
                Color(0xFF8E8E93),
            ),
            higTokens(dark = false).categorySlots,
        )
        assertEquals(
            listOf(
                Color(0xFF0091FF),
                Color(0xFFFF9230),
                Color(0xFFDB34F2),
                Color(0xFFFF375F),
                Color(0xFF00D2E0),
                Color(0xFF6D7CFF),
                Color(0xFFB78A66),
                Color(0xFF8E8E93),
            ),
            higTokens(dark = true).categorySlots,
        )
        // The legacy field carries the eight slots so a consuming screen keeps one colour per slot.
        assertEquals(higTokens(dark = false).categorySlots, higTokens(dark = false).categoryTints)
        assertEquals(higTokens(dark = true).categorySlots, higTokens(dark = true).categoryTints)
        assertEquals(higTokens(dark = false).categorySlots, higTokens(dark = false).chartSeries)
    }

    @Test
    fun theHigAdapterCarriesTheGlassLevelAndTheHigTypeScale() {
        assertEquals(HigGlassLevel.Default, higTokens(dark = false).glassLevel)
        assertEquals(HigGlassLevel.Solid, higTokens(dark = false, level = HigGlassLevel.Solid).glassLevel)
        assertTrue(higTokens(dark = true).dark)
        assertFalse(higTokens(dark = false).dark)
        assertEquals(HigType.scale, higTokens(dark = false).type)
        assertNotSame(p8TypeScale, higTokens(dark = false).type)
        assertEquals(31.dp, higTokens(dark = false).dockRadius)
        assertEquals(16.dp, higTokens(dark = false).radii.groupedCard)
        assertNotEquals(higTokens(dark = false), p8Tokens(lightPalette))
    }

    @Test
    fun theSpacingAndSizeLaddersUseTheSpecifiedSteps() {
        // §6.1: the 8pt grid.
        val spacing = higTokens(dark = false).spacing
        assertEquals(4.dp, spacing.s4)
        assertEquals(8.dp, spacing.s8)
        assertEquals(12.dp, spacing.s12)
        assertEquals(16.dp, spacing.s16)
        assertEquals(20.dp, spacing.s20)
        assertEquals(24.dp, spacing.s24)
        assertEquals(32.dp, spacing.s32)
        assertEquals(40.dp, spacing.s40)
        assertEquals(48.dp, spacing.s48)
        // §6.2: the theme-level corner ladder.
        val radii = higTokens(dark = false).radii
        assertEquals(8.dp, radii.segment)
        assertEquals(12.dp, radii.listCard)
        assertEquals(16.dp, radii.groupedCard)
        assertEquals(34.dp, radii.menu)
        assertEquals(38.dp, radii.sheet)
        assertEquals(999.dp, radii.capsule)
        // §6.3: the platform obligations the foundation publishes.
        val sizes = higTokens(dark = false).sizes
        assertEquals(54.dp, sizes.statusBar)
        assertEquals(54.dp, sizes.navigationBar)
        assertEquals(125.dp, sizes.largeTitleToolbar)
        assertEquals(52.dp, sizes.rowRegular)
        assertEquals(68.dp, sizes.rowTall)
        assertEquals(48.dp, sizes.minTouchTarget)
        assertEquals(44.dp, sizes.touchLowerBound)
        assertEquals(326.dp, sizes.drawerWidth)
        assertEquals(120.dp, sizes.contentBottomInset)
        // §6.3 Tab 栏：控件 54 / 玻璃总高 62 / 含安全区总高 95，距底 25，左右 16.
        assertEquals(54.dp, sizes.tabControl)
        assertEquals(62.dp, sizes.tabGlass)
        assertEquals(95.dp, sizes.tabTotal)
        assertEquals(25.dp, sizes.tabBottomMargin)
        assertEquals(16.dp, sizes.tabSideMargin)
        // §6.3 按钮（大 50 / 中 34 / 小 28）、FAB 56、底部 accessory 44.
        assertEquals(50.dp, sizes.buttonLarge)
        assertEquals(34.dp, sizes.buttonMedium)
        assertEquals(28.dp, sizes.buttonSmall)
        assertEquals(56.dp, sizes.fab)
        assertEquals(44.dp, sizes.accessory)
        // §6.3 Sheet 抓取条 58×4，顶部间距 5.
        assertEquals(58.dp, sizes.grabberWidth)
        assertEquals(4.dp, sizes.grabberHeight)
        assertEquals(5.dp, sizes.grabberTop)
        assertEquals(spacing, p8Tokens(lightPalette).spacing)
        assertEquals(sizes, p8Tokens(lightPalette).sizes)
    }

    @Test
    fun theHigTypeScaleFollowsSectionFive() {
        val scale = HigType.scale
        assertEquals(34.sp, scale.largeTitle.fontSize)
        assertEquals(41.sp, scale.largeTitle.lineHeight)
        assertEquals(28.sp, scale.title1.fontSize)
        assertEquals(34.sp, scale.title1.lineHeight)
        assertEquals(22.sp, scale.title2.fontSize)
        assertEquals(28.sp, scale.title2.lineHeight)
        assertEquals(20.sp, scale.title3.fontSize)
        assertEquals(25.sp, scale.title3.lineHeight)
        assertEquals(17.sp, scale.headline.fontSize)
        assertEquals(22.sp, scale.headline.lineHeight)
        assertEquals(17.sp, scale.body.fontSize)
        assertEquals(16.sp, scale.callout.fontSize)
        assertEquals(15.sp, scale.subhead.fontSize)
        assertEquals(13.sp, scale.footnote.fontSize)
        assertEquals(18.sp, scale.footnote.lineHeight)
        assertEquals(12.sp, scale.caption1.fontSize)
        assertEquals(11.sp, scale.caption2.fontSize)
        assertEquals(13.sp, scale.caption2.lineHeight)
        // §3.5: the amount/numeric roles are tabular.
        assertEquals("tnum", scale.title1.fontFeatureSettings)
        assertEquals("tnum", scale.title2.fontFeatureSettings)
        assertNull(scale.body.fontFeatureSettings)
    }

    @Test
    fun theHigTypographyMapsTheElevenRolesOntoTheMaterialSlots() {
        val typography = HigType.typography
        val scale = HigType.scale
        assertEquals(scale.largeTitle, typography.displaySmall)
        assertEquals(scale.title1, typography.headlineLarge)
        assertEquals(scale.title2, typography.headlineMedium)
        assertEquals(scale.title3, typography.headlineSmall)
        assertEquals(scale.headline, typography.titleLarge)
        assertEquals(scale.body, typography.bodyLarge)
        assertEquals(scale.callout, typography.bodyMedium)
        assertEquals(scale.subhead, typography.bodySmall)
        assertEquals(scale.footnote, typography.labelLarge)
        assertEquals(scale.caption1, typography.labelMedium)
        assertEquals(scale.caption2, typography.labelSmall)
    }
}
