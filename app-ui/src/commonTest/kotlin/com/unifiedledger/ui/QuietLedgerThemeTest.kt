package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.shell.DARK_APPEARANCE_LABELS
import com.unifiedledger.ui.shell.DARK_APPEARANCE_MODES
import com.unifiedledger.ui.shell.QuietGlassDefaults
import com.unifiedledger.ui.shell.quietGlassAccentTint
import com.unifiedledger.ui.shell.quietGlassIconTint
import com.unifiedledger.ui.shell.quietGlassLabelTint
import com.unifiedledger.ui.shell.quietGlassSecondaryTint
import com.unifiedledger.ui.shell.quietGlassSurfaceTone
import com.unifiedledger.ui.shell.quietStyleTokens
import com.unifiedledger.ui.shell.splitQuietAmount
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTextStyles
import com.unifiedledger.ui.theme.LedgerAmountKind
import com.unifiedledger.ui.theme.QuietBodySansFontFamily
import com.unifiedledger.ui.theme.QuietDisplaySerifFontFamily
import com.unifiedledger.ui.theme.darkLedgerAmountTextStyle
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.darkLedgerTypography
import com.unifiedledger.ui.theme.ledgerAmountColor
import com.unifiedledger.ui.theme.lightLedgerColors
import com.unifiedledger.ui.theme.midnightMochiColorScheme
import com.unifiedledger.ui.theme.unifiedMochiColorScheme
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Unified Warm Paper & Terracotta theme contract: warm paper/charcoal grounds, terracotta primary,
 * semantic amount colours, typography hierarchy, glass contrast and legacy style resolution.
 */
class QuietLedgerThemeTest {
    @Test
    fun stylePresetParsingMapsLegacyTokensToIos() {
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(null))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(""))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(" "))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("Fluent"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("ios"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("DEFAULT"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("NOTHING"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("IOS"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("unknown"))
    }

    @Test
    fun legacyStylePresetMembersStayAndNormalizeToTheUnifiedTheme() {
        assertEquals(
            listOf(UiStylePreset.IOS, UiStylePreset.DEFAULT, UiStylePreset.NOTHING),
            UiStylePreset.entries,
        )
        for (preset in UiStylePreset.entries) {
            assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(preset.name))
            assertEquals(UiStylePreset.IOS, parseUiStylePreset(preset.name))
            assertEquals(UiStylePreset.IOS, resolveUnifiedTheme(preset))
        }
        assertEquals(UiStylePreset.IOS, parseUiStylePreset(null))
        assertEquals(UiStylePreset.IOS, parseUiStylePreset("unknown"))
        assertEquals(UiStylePreset.IOS, resolveUnifiedTheme(null))
    }

    @Test
    fun inMemoryPreferencesNormalizeEveryStylePresetToIos() {
        val preferences = InMemoryAppearancePreferences()
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        for (preset in UiStylePreset.entries) {
            preferences.setStylePreset(preset)
            assertEquals(UiStylePreset.IOS, preferences.stylePreset())
            assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        }
    }

    @Test
    fun legacyFakesKeepSourceCompatibleStylePresetDefaults() {
        val preferences = LegacyAppearancePreferences()
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        preferences.setStylePreset(UiStylePreset.NOTHING)
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        assertFalse(preferences.reducedMotion())
        assertTrue(preferences.hapticFeedback())
        assertFalse(preferences.soundFeedback())
    }

    @Test
    fun lightWarmPaperPaletteMatchesTokens() {
        val light = lightLedgerColors()
        assertEquals(Color(0xFFFAF9F5), light.bg)
        assertEquals(Color(0xFFF1EFE8), light.bgDeep)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFF3F1EA), light.surface2)
        assertEquals(Color(0xFFEAE6DB), light.surface3)
        assertEquals(Color(0xFF2A2520), light.ink)
        assertEquals(Color(0xFF5E544B), light.ink2)
        assertEquals(Color(0xFF6A6055), light.muted)
        assertEquals(Color(0xFF6E6459), light.faint)
        assertEquals(Color(0xFF2A2520).copy(alpha = 0.08f), light.line)
        assertEquals(Color(0xFF2A2520).copy(alpha = 0.16f), light.line2)
        assertEquals(Color(0xFFA24A2B), light.accent)
        assertEquals(Color(0xFFFFFFFF), light.accentOn)
        assertEquals(Color(0xFFA24A2B).copy(alpha = 0.09f), light.accentSoft)
        assertEquals(Color(0xFF4F6B4A), light.green)
        assertEquals(light.ink, light.red)
        assertEquals(Color(0xFF58636F), light.transfer)
        assertEquals(Color(0xFF855000), light.amber)
        assertEquals(Color(0xFFB4233C), light.signal)
        assertEquals(Color(0xFFB4233C), light.redSolid)
        assertEquals(light.surface, light.heroBg)
        assertEquals(light.ink, light.heroInk)
        assertEquals(light.muted, light.heroMuted)
    }

    @Test
    fun darkWarmPaperPaletteMatchesTokens() {
        val dark = darkLedgerColors()
        assertEquals(Color(0xFF1C1C1A), dark.bg)
        assertEquals(Color(0xFF141412), dark.bgDeep)
        assertEquals(Color(0xFF24231F), dark.surface)
        assertEquals(Color(0xFF2E2C27), dark.surface2)
        assertEquals(Color(0xFF393630), dark.surface3)
        assertEquals(Color(0xFFF4EFE6), dark.ink)
        assertEquals(Color(0xFFCFC7BA), dark.ink2)
        assertEquals(Color(0xFFB3AA9B), dark.muted)
        assertEquals(Color(0xFFADA495), dark.faint)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.10f), dark.line)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.18f), dark.line2)
        assertEquals(Color(0xFFE5926F), dark.accent)
        assertEquals(Color(0xFF1C1C1A), dark.accentOn)
        assertEquals(Color(0xFFE5926F).copy(alpha = 0.14f), dark.accentSoft)
        assertEquals(Color(0xFF9DB88F), dark.green)
        assertEquals(dark.ink, dark.red)
        assertEquals(Color(0xFF9CA8B8), dark.transfer)
        assertEquals(Color(0xFFE0B36A), dark.amber)
        assertEquals(Color(0xFFFF8A78), dark.signal)
        assertEquals(Color(0xFFFF8A78), dark.redSolid)
        assertEquals(dark.surface, dark.heroBg)
        assertEquals(dark.ink, dark.heroInk)
        assertEquals(dark.muted, dark.heroMuted)
    }

    @Test
    fun allLegacyPresetsResolveToTheSingleUnifiedPaletteAndTokens() {
        val iosLight = lightLedgerColors(UiStylePreset.IOS)
        val iosDark = darkLedgerColors(UiStylePreset.IOS)
        val iosTokens = quietStyleTokens(UiStylePreset.IOS)
        assertEquals(22.dp, iosTokens.cardCornerRadius)
        assertEquals(16.dp, iosTokens.controlCornerRadius)
        assertEquals(0.dp, iosTokens.cardBorderWidth)
        assertTrue(iosTokens.glassDock)
        for (preset in UiStylePreset.entries) {
            assertEquals(iosLight, lightLedgerColors(preset))
            assertEquals(iosDark, darkLedgerColors(preset))
            assertEquals(iosTokens, quietStyleTokens(preset))
        }
    }

    @Test
    fun mochiComponentColorsBridgeTheWarmPaperPalette() {
        val light = unifiedMochiColorScheme(darkTheme = false)
        assertEquals(Color(0xFFFAF9F5), light.background)
        assertEquals(lightLedgerColors().ink, light.onBackground)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFA24A2B), light.primary)
        assertEquals(Color(0xFFFFFFFF), light.onPrimary)
        assertEquals(lightLedgerColors().transfer, light.secondary)
        assertEquals(lightLedgerColors().signal, light.error)

        val dark = unifiedMochiColorScheme(darkTheme = true)
        assertEquals(Color(0xFF1C1C1A), dark.background)
        assertEquals(darkLedgerColors().ink, dark.onBackground)
        assertEquals(Color(0xFF24231F), dark.surface)
        assertEquals(Color(0xFFE5926F), dark.primary)
        assertEquals(Color(0xFF1C1C1A), dark.onPrimary)
        assertEquals(darkLedgerColors().transfer, dark.secondary)
        assertEquals(darkLedgerColors().signal, dark.error)

        assertEquals(light, midnightMochiColorScheme(darkTheme = false))
        assertEquals(dark, midnightMochiColorScheme(darkTheme = true))
    }

    @Test
    fun quietGlassDefaultsUseWarmPaperAmbientTokens() {
        assertEquals(0.65f, QuietGlassDefaults.ambientTopAnchorX)
        assertEquals(0f, QuietGlassDefaults.ambientTopAnchorY)
        assertEquals(1.1f, QuietGlassDefaults.ambientTopRadiusFactor)
        assertEquals(0.035f, QuietGlassDefaults.ambientAccentAlphaLight)
        assertEquals(0.10f, QuietGlassDefaults.ambientAccentAlphaDark)
        assertEquals(0.020f, QuietGlassDefaults.ambientSecondaryAlphaLight)
        assertEquals(0.025f, QuietGlassDefaults.ambientSecondaryAlphaDark)
        assertEquals(Color(0xFFD8B6A2), QuietGlassDefaults.ambientTopGlowLight)
        assertEquals(Color(0xFF7A4A32), QuietGlassDefaults.ambientTopGlowDark)
        assertEquals(Color(0xFFB9A997), QuietGlassDefaults.ambientBottomGlowLight)
        assertEquals(Color(0xFF5A4638), QuietGlassDefaults.ambientBottomGlowDark)
        for (glow in listOf(QuietGlassDefaults.ambientTopGlowLight, QuietGlassDefaults.ambientTopGlowDark)) {
            assertTrue(glow.red > glow.blue, "ambient glow must be warm, not cool blue: $glow")
        }
    }

    @Test
    fun lightAndDarkTokensDifferAndInvertInkAgainstInkOn() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        assertNotEquals(light.bg, dark.bg)
        assertNotEquals(light.surface, dark.surface)
        assertNotEquals(light.ink, dark.ink)
        assertNotEquals(light.inkOn, dark.inkOn)
        assertNotEquals(light.accent, dark.accent)
        assertNotEquals(light.signal, dark.signal)
        assertNotEquals(light.heroBg, dark.heroBg)
        assertNotEquals(light.redSolid, dark.redSolid)
        assertNotEquals(light.signalText, dark.signalText)
        assertTrue(relativeLuminance(light.ink) < relativeLuminance(light.inkOn))
        assertTrue(relativeLuminance(dark.ink) > relativeLuminance(dark.inkOn))
    }

    @Test
    fun accentOnAndInkOnAreReadableAgainstTheirFills() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        assertTrue(contrastRatio(light.accentOn, light.accent) >= 4.5f)
        assertTrue(contrastRatio(dark.accentOn, dark.accent) >= 4.5f)
        assertTrue(contrastRatio(light.inkOn, light.accent) >= 4.5f)
        assertFalse(relativeLuminance(light.ink) > relativeLuminance(light.inkOn))
    }

    @Test
    fun warmPaperContrastTargetsMeetWcagAaForBodyMutedButtonsAndGlassIcons() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        assertEquals(Color(0xFFFAF9F5), light.bg)
        assertEquals(Color(0xFF1C1C1A), dark.bg)
        for ((themeName, colors) in listOf("light" to light, "dark" to dark)) {
            val surfaces =
                listOf(
                    "bg" to colors.bg,
                    "surface" to colors.surface,
                    "surface2" to colors.surface2,
                    "surface3" to colors.surface3,
                )
            for ((surfaceName, surface) in surfaces) {
                assertTrue(
                    contrastRatio(colors.ink, surface) >= 4.5f,
                    "$themeName body text on $surfaceName is below AA",
                )
                assertTrue(
                    contrastRatio(colors.muted, surface) >= 4.5f,
                    "$themeName muted text on $surfaceName is below AA",
                )
                assertTrue(
                    contrastRatio(colors.ink2, surface) >= 4.5f,
                    "$themeName secondary text on $surfaceName is below AA",
                )
            }
            // Primary terracotta button: label on fill and the badge ink on its soft container.
            assertTrue(contrastRatio(colors.accentOn, colors.accent) >= 4.5f, "$themeName primary button")
            assertTrue(contrastRatio(colors.accentText, colors.bg) >= 4.5f, "$themeName terracotta link text")
            assertTrue(
                contrastRatio(colors.accentText, colors.accentSoft.compositeOver(colors.surface3)) >= 4.5f,
                "$themeName terracotta badge on surface3",
            )
            // Icons on glass: regular and prominent glyphs, label, secondary and accent tints.
            val glassSurface = quietGlassSurfaceTone(dark = themeName == "dark")
            for (
            icon in
            listOf(
                quietGlassIconTint(dark = themeName == "dark", prominent = false, ink = colors.ink, surface = glassSurface),
                quietGlassIconTint(dark = themeName == "dark", prominent = true, ink = colors.ink, surface = glassSurface),
                quietGlassLabelTint(dark = themeName == "dark", ink = colors.ink, surface = glassSurface),
                quietGlassSecondaryTint(dark = themeName == "dark", ink2 = colors.ink2, surface = glassSurface),
                quietGlassAccentTint(colors.accent, dark = themeName == "dark", ink = colors.ink, surface = glassSurface),
            )
            ) {
                assertTrue(
                    contrastRatio(icon.compositeOver(glassSurface), glassSurface) >= 4.5f,
                    "$themeName glass icon $icon",
                )
            }
        }
    }

    @Test
    fun ledgerAmountKindsKeepExplicitLabelsSignsAndSemanticColours() {
        assertEquals(listOf("收入", "支出", "转账"), LedgerAmountKind.entries.map { it.label })
        assertEquals("+", LedgerAmountKind.Income.sign)
        assertEquals("-", LedgerAmountKind.Expense.sign)
        // Transfer is an internal move: it relies on its explicit label instead of a misleading sign.
        assertEquals("转账", LedgerAmountKind.Transfer.label)
        for (colors in listOf(lightLedgerColors(), darkLedgerColors())) {
            assertEquals(colors.green, colors.ledgerAmountColor(LedgerAmountKind.Income))
            assertEquals(colors.ink, colors.ledgerAmountColor(LedgerAmountKind.Expense))
            assertEquals(colors.transfer, colors.ledgerAmountColor(LedgerAmountKind.Transfer))
            // Expense never borrows the danger red; red/amber stay reserved for alerts.
            assertNotEquals(colors.signal, colors.ledgerAmountColor(LedgerAmountKind.Expense))
            assertNotEquals(colors.amber, colors.ledgerAmountColor(LedgerAmountKind.Income))
        }
        // Even if colour is removed (grayscale), signs come from the text itself and survive masking.
        assertEquals("+", splitQuietAmount(minorUnits = 1_234L, precision = 2, signed = true).sign)
        assertEquals("-", splitQuietAmount(minorUnits = -1_234L, precision = 2).sign)
        val maskedExpense = maskAmountText(splitQuietAmount(minorUnits = -1_234L, precision = 2).let { it.sign + it.symbol + it.integerPart + it.decimalPart })
        assertTrue(maskedExpense.startsWith("-"), "masked expense keeps its explicit minus sign")
        assertFalse(maskedExpense.any { it in '0'..'9' })
    }

    @Test
    fun typographyUsesSerifDisplaySansBodyAndTabularAmounts() {
        assertEquals(FontFamily.Serif, QuietDisplaySerifFontFamily)
        assertEquals(FontFamily.SansSerif, QuietBodySansFontFamily)
        val typography = darkLedgerTypography()
        for (display in listOf(typography.displaySmall, typography.headlineMedium, typography.headlineSmall)) {
            assertEquals(FontFamily.Serif, display.fontFamily)
            assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, display.fontFeatureSettings)
        }
        for (body in listOf(typography.bodyLarge, typography.bodyMedium, typography.bodySmall)) {
            assertEquals(FontFamily.SansSerif, body.fontFamily)
        }
        for (label in listOf(typography.titleLarge, typography.titleMedium, typography.titleSmall, typography.labelLarge)) {
            assertEquals(FontFamily.SansSerif, label.fontFamily)
        }
        assertEquals(DARK_LEDGER_TABULAR_NUM_FEATURE, darkLedgerAmountTextStyle().fontFeatureSettings)
        // Default tokens already carry the hierarchy so an un-bridged composition keeps it.
        assertEquals(FontFamily.Serif, DarkLedgerTextStyles().displaySmall.fontFamily)
        assertEquals(FontFamily.SansSerif, DarkLedgerTextStyles().bodyMedium.fontFamily)
    }

    @Test
    fun appearanceSettingsExposeOnlyTheThreeModesWithoutAStyleSwitcher() {
        assertEquals(listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark), DARK_APPEARANCE_MODES)
        assertEquals(listOf("跟随系统", "浅色", "深色"), DARK_APPEARANCE_LABELS)
        assertFalse(DARK_APPEARANCE_LABELS.any { it.contains("iOS") || it.contains("Nothing") || it == "默认" })
    }

    @Test
    fun unifiedAppearanceRegressionCoversFollowSystemManualModesLegacyFallbackAndPrivacyIndependence() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setAppearance(AppearanceMode.FollowSystem)
        assertTrue(resolveDarkMode(preferences.appearance(), systemDark = true))
        assertFalse(resolveDarkMode(preferences.appearance(), systemDark = false))
        preferences.setAppearance(AppearanceMode.Light)
        assertFalse(resolveDarkMode(preferences.appearance(), systemDark = true))
        preferences.setAppearance(AppearanceMode.Dark)
        assertTrue(resolveDarkMode(preferences.appearance(), systemDark = false))
        preferences.setAmountMasked(true)
        for (stored in listOf(null, "", " ", "DEFAULT", "NOTHING", "IOS", "Fluent", "ios", "unknown")) {
            assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(stored))
            assertEquals(UiStylePreset.IOS, parseUiStylePreset(stored))
        }
        for (preset in UiStylePreset.entries) {
            preferences.setStylePreset(preset)
            assertEquals(UiStylePreset.IOS, preferences.stylePreset())
            assertEquals(AppearanceMode.Dark, preferences.appearance())
            assertTrue(preferences.amountMasked())
        }
        preferences.setAmountMasked(false)
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(component: Float): Double {
            val value = component.toDouble()
            return if (value <= 0.03928) {
                value / 12.92
            } else {
                ((value + 0.055) / 1.055).pow(2.4)
            }
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Float {
        val lighter = maxOf(foreground.luminanceValue(), background.luminanceValue())
        val darker = minOf(foreground.luminanceValue(), background.luminanceValue())
        return ((lighter + 0.05) / (darker + 0.05)).toFloat()
    }

    private fun Color.luminanceValue(): Double = relativeLuminance(this)

    /** A port implemented before Wave 2 Lane 2A: it relies on the interface's default methods. */
    private class LegacyAppearancePreferences : AppearancePreferences {
        private var mode: AppearanceMode = AppearanceMode.FollowSystem
        private var masked: Boolean = false

        override fun appearance(): AppearanceMode = mode

        override fun setAppearance(appearance: AppearanceMode) {
            mode = appearance
        }

        override fun amountMasked(): Boolean = masked

        override fun setAmountMasked(masked: Boolean) {
            this.masked = masked
        }
    }
}
