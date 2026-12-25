package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.shell.QuietGlassDefaults
import com.unifiedledger.ui.shell.quietStyleTokens
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import com.unifiedledger.ui.theme.midnightMochiColorScheme
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Unified Midnight Glass theme contract: the single Option C palette and legacy style resolution.
 */
class QuietLedgerThemeTest {
    @Test
    fun stylePresetParsingMapsLegacyTokensToIos() {
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(null))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(""))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("Fluent"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("ios"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("DEFAULT"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("NOTHING"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("IOS"))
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
    }

    @Test
    fun lightQuietLedgerTokensMatchOptionCMidnightGlassPalette() {
        val light = lightLedgerColors()
        assertEquals(Color(0xFFF8F8F6), light.bg)
        assertEquals(Color(0xFFF0F0ED), light.bgDeep)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFF2F3F5), light.surface2)
        assertEquals(Color(0xFFEBEDF1), light.surface3)
        assertEquals(Color(0xFF222936), light.ink)
        assertEquals(Color(0xFF596272), light.muted)
        assertEquals(Color(0xFF596272), light.ink2)
        assertEquals(Color(0xFF222936).copy(alpha = 0.08f), light.line)
        assertEquals(Color(0xFF414BA8), light.accent)
        assertEquals(Color(0xFFFFFFFF), light.accentOn)
        assertEquals(Color(0xFF414BA8).copy(alpha = 0.09f), light.accentSoft)
        assertEquals(Color(0xFF146648), light.green)
        assertEquals(Color(0xFF414B60), light.red)
        assertEquals(Color(0xFF855000), light.amber)
        assertEquals(Color(0xFFB4233C), light.signal)
        assertEquals(Color(0xFFB4233C), light.redSolid)
        assertEquals(light.surface, light.heroBg)
        assertEquals(light.ink, light.heroInk)
    }

    @Test
    fun darkQuietLedgerTokensMatchOptionCMidnightGlassPalette() {
        val dark = darkLedgerColors()
        assertEquals(Color(0xFF101320), dark.bg)
        assertEquals(Color(0xFF0B0D16), dark.bgDeep)
        assertEquals(Color(0xFF191E2E), dark.surface)
        assertEquals(Color(0xFF22283A), dark.surface2)
        assertEquals(Color(0xFF2D3448), dark.surface3)
        assertEquals(Color(0xFFF5F6FA), dark.ink)
        assertEquals(Color(0xFFA5ADBF), dark.muted)
        assertEquals(Color(0xFFA5ADBF), dark.ink2)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.10f), dark.line)
        assertEquals(Color(0xFF92A8FF), dark.accent)
        assertEquals(Color(0xFF101320), dark.accentOn)
        assertEquals(Color(0xFF92A8FF).copy(alpha = 0.14f), dark.accentSoft)
        assertEquals(Color(0xFF71DBAD), dark.green)
        assertEquals(Color(0xFFCDD4E1), dark.red)
        assertEquals(Color(0xFFFFA477), dark.amber)
        assertEquals(Color(0xFFFF8998), dark.signal)
        assertEquals(Color(0xFFFF8998), dark.redSolid)
        assertEquals(dark.surface, dark.heroBg)
        assertEquals(dark.ink, dark.heroInk)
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
    fun mochiComponentColorsBridgeTheOptionCMidnightGlassPalette() {
        val light = midnightMochiColorScheme(darkTheme = false)
        assertEquals(Color(0xFFF8F8F6), light.background)
        assertEquals(Color(0xFF222936), light.onBackground)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFF414BA8), light.primary)
        assertEquals(Color(0xFFFFFFFF), light.onPrimary)

        val dark = midnightMochiColorScheme(darkTheme = true)
        assertEquals(Color(0xFF101320), dark.background)
        assertEquals(Color(0xFFF5F6FA), dark.onBackground)
        assertEquals(Color(0xFF191E2E), dark.surface)
        assertEquals(Color(0xFF92A8FF), dark.primary)
        assertEquals(Color(0xFF101320), dark.onPrimary)
    }

    @Test
    fun quietGlassDefaultsUseMidnightGlassAmbientTokens() {
        assertEquals(0.65f, QuietGlassDefaults.ambientTopAnchorX)
        assertEquals(0f, QuietGlassDefaults.ambientTopAnchorY)
        assertEquals(1.1f, QuietGlassDefaults.ambientTopRadiusFactor)
        assertEquals(0.035f, QuietGlassDefaults.ambientAccentAlphaLight)
        assertEquals(0.10f, QuietGlassDefaults.ambientAccentAlphaDark)
        assertEquals(0.020f, QuietGlassDefaults.ambientSecondaryAlphaLight)
        assertEquals(0.025f, QuietGlassDefaults.ambientSecondaryAlphaDark)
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
