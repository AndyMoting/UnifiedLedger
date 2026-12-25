package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.shell.quietStyleTokens
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Wave 2 Lane 2A: the Quiet Ledger 2.0 style-preset contract and color tokens.
 */
class QuietLedgerThemeTest {
    @Test
    fun stylePresetParsingFailsClosedToIos() {
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(null))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(""))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("Fluent"))
        assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored("ios"))
    }

    @Test
    fun everyStylePresetRoundTripsThroughTheStoredToken() {
        assertEquals(
            listOf(UiStylePreset.IOS, UiStylePreset.DEFAULT, UiStylePreset.NOTHING),
            UiStylePreset.entries,
        )
        for (preset in UiStylePreset.entries) {
            assertEquals(preset, UiStylePreset.fromStored(preset.name))
        }
    }

    @Test
    fun inMemoryPreferencesRoundTripEveryStylePresetIndependently() {
        val preferences = InMemoryAppearancePreferences()
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        for (preset in UiStylePreset.entries) {
            preferences.setStylePreset(preset)
            assertEquals(preset, preferences.stylePreset())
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
    fun lightQuietLedgerTokensMatchTheRestrainedPalette() {
        val light = lightLedgerColors()
        assertEquals(Color(0xFFF4F3EF), light.bg)
        assertEquals(Color(0xFFFFFFFF), light.surface)
        assertEquals(Color(0xFFF0EFEA), light.surface2)
        assertEquals(Color(0xFFE3E1DA), light.surface3)
        assertEquals(Color(0xFF111318), light.ink)
        assertEquals(Color(0xFF2E323A), light.ink2)
        assertEquals(Color(0xFF565D68), light.muted)
        assertEquals(Color(0xFF626973), light.faint)
        assertEquals(Color(0xFF2563EB), light.accent)
        assertEquals(Color(0xFF1D4ED8), light.accentStrong)
        assertEquals(Color(0xFFE4EBFD), light.accentSoft)
        assertEquals(Color(0xFFFFFFFF), light.accentOn)
        assertEquals(Color(0xFF1D4ED8), light.accentText)
        assertEquals(Color(0xFFD34A31), light.signal)
        assertEquals(Color(0xFFF7E3DD), light.signalSoft)
        assertEquals(Color(0xFFA03620), light.signalText)
        assertEquals(Color(0xFFB33426), light.red)
        assertEquals(Color(0xFFBE3B2D), light.redSolid)
        assertEquals(Color(0xFFFFFFFF), light.heroBg)
        assertEquals(Color(0xFF111318), light.heroInk)
        assertEquals(Color(0xFF5F6672), light.heroMuted)
        assertEquals(Color(0xFFFFFFFF), light.inkOn)
    }

    @Test
    fun stylePresetsVisiblyTransformPaletteCornersBordersAndDock() {
        val iosLight = lightLedgerColors(UiStylePreset.IOS)
        val defaultLight = lightLedgerColors(UiStylePreset.DEFAULT)
        val nothingLight = lightLedgerColors(UiStylePreset.NOTHING)
        assertEquals(Color(0xFFF4F3EF), iosLight.bg)
        assertEquals(Color(0xFFF6F7FA), defaultLight.bg)
        assertEquals(Color(0xFFF2F2F2), nothingLight.bg)
        assertEquals(Color(0xFF2563EB), iosLight.accent)
        assertEquals(Color(0xFF1D4ED8), defaultLight.accent)
        assertEquals(Color(0xFFD71921), nothingLight.accent)
        assertNotEquals(iosLight.bg, defaultLight.bg)
        assertNotEquals(defaultLight.bg, nothingLight.bg)
        assertNotEquals(iosLight.accent, nothingLight.accent)

        val iosDark = darkLedgerColors(UiStylePreset.IOS)
        val defaultDark = darkLedgerColors(UiStylePreset.DEFAULT)
        val nothingDark = darkLedgerColors(UiStylePreset.NOTHING)
        assertEquals(Color(0xFF0C0D10), iosDark.bg)
        assertEquals(Color(0xFF121417), defaultDark.bg)
        assertEquals(Color(0xFF000000), nothingDark.bg)
        assertEquals(Color(0xFFD71921), nothingDark.accent)
        assertNotEquals(iosDark.bg, defaultDark.bg)

        val iosTokens = quietStyleTokens(UiStylePreset.IOS)
        val defaultTokens = quietStyleTokens(UiStylePreset.DEFAULT)
        val nothingTokens = quietStyleTokens(UiStylePreset.NOTHING)
        assertEquals(22.dp, iosTokens.cardCornerRadius)
        assertEquals(16.dp, defaultTokens.cardCornerRadius)
        assertEquals(10.dp, nothingTokens.cardCornerRadius)
        assertEquals(0.dp, iosTokens.cardBorderWidth)
        assertEquals(0.75.dp, defaultTokens.cardBorderWidth)
        assertEquals(1.2.dp, nothingTokens.cardBorderWidth)
        assertTrue(iosTokens.glassDock)
        assertFalse(defaultTokens.glassDock)
        assertFalse(nothingTokens.glassDock)
    }

    @Test
    fun darkQuietLedgerTokensMatchTheRestrainedPalette() {
        val dark = DarkLedgerColors()
        assertEquals(Color(0xFF0F1110), dark.bg)
        assertEquals(Color(0xFF171A18), dark.surface)
        assertEquals(Color(0xFF202420), dark.surface2)
        assertEquals(Color(0xFF2B302B), dark.surface3)
        assertEquals(Color(0xFFF1EFE8), dark.ink)
        assertEquals(Color(0xFFC5CAC2), dark.ink2)
        assertEquals(Color(0xFF9AA298), dark.muted)
        assertEquals(Color(0xFF8A938A), dark.faint)
        assertEquals(Color(0xFF8EA5FF), dark.accent)
        assertEquals(Color(0xFF7D95FF), dark.accentStrong)
        assertEquals(Color(0x267D95FF), dark.accentSoft)
        assertEquals(Color(0xFF0C1230), dark.accentOn)
        assertEquals(Color(0xFFB4C2FF), dark.accentText)
        assertEquals(Color(0xFFFF7C63), dark.signal)
        assertEquals(Color(0x26FF7C63), dark.signalSoft)
        assertEquals(Color(0xFFFFA28E), dark.signalText)
        assertEquals(Color(0xFFFF7C6D), dark.red)
        assertEquals(Color(0xFFC83628), dark.redSolid)
        assertEquals(Color(0xFF1E2220), dark.heroBg)
        assertEquals(Color(0xFF0D100E), dark.inkOn)
    }

    @Test
    fun lightAndDarkTokensDifferAndInvertInkAgainstInkOn() {
        val light = lightLedgerColors()
        val dark = DarkLedgerColors()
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
