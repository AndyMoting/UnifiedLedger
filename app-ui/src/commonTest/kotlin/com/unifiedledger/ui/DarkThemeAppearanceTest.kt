package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.shell.ACCOUNT_CARD_PRESETS
import com.unifiedledger.ui.shell.DARK_APPEARANCE_LABELS
import com.unifiedledger.ui.shell.DARK_APPEARANCE_MODES
import com.unifiedledger.ui.shell.accountCardFaceFromPreset
import com.unifiedledger.ui.shell.applyDarkAppearanceSelection
import com.unifiedledger.ui.shell.darkAppearanceLabel
import com.unifiedledger.ui.shell.darkAppearanceModeIndex
import com.unifiedledger.ui.shell.walletCardScrim
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.darkLedgerColorScheme
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColorScheme
import com.unifiedledger.ui.theme.lightLedgerColors
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DarkThemeAppearanceTest {
    @Test
    fun resolveDarkModeMatrixCoversEveryAppearanceAndSystemFact() {
        assertEquals(AppearanceMode.FollowSystem, AppearanceMode.entries.first())
        for (systemDark in listOf(false, true)) {
            assertTrue(resolveDarkMode(AppearanceMode.FollowSystem, systemDark) == systemDark)
            assertFalse(resolveDarkMode(AppearanceMode.Light, systemDark))
            assertTrue(resolveDarkMode(AppearanceMode.Dark, systemDark))
        }
    }

    @Test
    fun lightPaletteMeetsWcagAaContrastForTextRolesOnBackgrounds() {
        val colors = lightLedgerColors()
        val foregrounds =
            listOf(
                "ink" to colors.ink,
                "ink2" to colors.ink2,
                "muted" to colors.muted,
                "faint" to colors.faint,
            )
        val backgrounds =
            listOf(
                "bg" to colors.bg,
                "surface" to colors.surface,
                "surface2" to colors.surface2,
            )
        for ((foregroundName, foreground) in foregrounds) {
            for ((backgroundName, background) in backgrounds) {
                val ratio = contrastRatio(foreground, background)
                assertTrue(
                    ratio >= 4.5,
                    "$foregroundName on $backgroundName contrast $ratio is below WCAG AA 4.5:1",
                )
            }
        }
    }

    @Test
    fun allPresetTextRolesMeetContrastOnTonalSurfaces() {
        for (preset in UiStylePreset.entries) {
            for (colors in listOf(lightLedgerColors(preset), darkLedgerColors(preset))) {
                with(colors) {
                    for (base in listOf(bg, surface, surface2, surface3)) {
                        for (text in listOf(ink, ink2, muted, faint, green, red, amber, accentText, signalText)) {
                            assertTrue(contrastRatio(text, base) >= 4.5, "$preset $text on $base")
                        }
                        assertTrue(contrastRatio(accentText, accentSoft.compositeOver(base)) >= 4.5, "$preset badge")
                        assertTrue(contrastRatio(signalText, signalSoft.compositeOver(base)) >= 4.5, "$preset warning")
                    }
                }
            }
        }
    }

    @Test
    fun walletWhiteInkRemainsReadableAcrossPresetGradients() {
        for (preset in ACCOUNT_CARD_PRESETS) {
            val face = requireNotNull(accountCardFaceFromPreset(preset.id, "", AccountKind.ASSET))
            val shade = walletCardScrim(face)
            for (endpoint in listOf(face.primaryArgb, face.secondaryArgb)) {
                val background = shade.compositeOver(Color(endpoint))
                assertTrue(contrastRatio(Color.White, background) >= 4.5, preset.id)
            }
        }
    }

    @Test
    fun unifiedMidnightGlassPaletteMeetsWcagAaForSemanticRolesInBothModes() {
        for (darkMode in listOf(false, true)) {
            val colors = if (darkMode) darkLedgerColors() else lightLedgerColors()
            val roles =
                listOf(
                    "ink" to colors.ink,
                    "ink2" to colors.ink2,
                    "muted" to colors.muted,
                    "accent" to colors.accent,
                    "income" to colors.green,
                    "expense" to colors.red,
                    "warning" to colors.amber,
                    "destructive" to colors.signal,
                    "destructiveFill" to colors.redSolid,
                )
            val backgrounds =
                listOf(
                    "bg" to colors.bg,
                    "surface" to colors.surface,
                    "surface2" to colors.surface2,
                )
            for ((roleName, foreground) in roles) {
                for ((backgroundName, background) in backgrounds) {
                    val ratio = contrastRatio(foreground, background)
                    assertTrue(
                        ratio >= 4.5,
                        "$roleName on $backgroundName contrast $ratio is below WCAG AA 4.5:1",
                    )
                }
            }
        }
    }

    @Test
    fun legacyStylePreferenceStringsResolveSafelyToTheUnifiedTheme() {
        val preferences = InMemoryAppearancePreferences()
        for (stored in listOf(null, "", "DEFAULT", "NOTHING", "IOS", "Fluent", "ios")) {
            assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(stored))
            assertEquals(UiStylePreset.IOS, parseUiStylePreset(stored))
        }
        for (preset in UiStylePreset.entries) {
            assertEquals(UiStylePreset.IOS, resolveUnifiedTheme(preset))
            preferences.setStylePreset(preset)
            assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        }
        assertEquals(UiStylePreset.IOS, resolveUnifiedTheme(null))
    }

    @Test
    fun lightPalettePreservesEverySemanticRoleAndDiffersFromDark() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        assertNotEquals(dark.bg, light.bg)
        assertNotEquals(dark.surface, light.surface)
        assertNotEquals(dark.ink, light.ink)
        assertNotEquals(dark.heroBg, light.heroBg)
        assertEquals(light.surface3, lightLedgerColors().surface3)
        assertEquals(light.signalSoft, lightLedgerColors().signalSoft)
        assertEquals(light.accentOn, lightLedgerColors().accentOn)
        assertEquals(light.heroInk, lightLedgerColors().heroInk)
    }

    @Test
    fun lightColorSchemeMapsCoreRolesAndUsesLightSurface() {
        val colors = lightLedgerColors()
        val scheme = lightLedgerColorScheme(colors)
        assertEquals(colors.bg, scheme.background)
        assertEquals(colors.ink, scheme.onBackground)
        assertEquals(colors.surface, scheme.surface)
        assertEquals(colors.ink, scheme.onSurface)
        assertEquals(colors.surface2, scheme.surfaceVariant)
        assertEquals(colors.ink2, scheme.onSurfaceVariant)
        assertEquals(colors.accent, scheme.primary)
        assertEquals(colors.accentOn, scheme.onPrimary)
        assertEquals(colors.signal, scheme.error)
        assertEquals(colors.line2, scheme.outline)
        assertEquals(colors.surface, scheme.onError)
        assertEquals(darkLedgerColorScheme(DarkLedgerColors()).background, DarkLedgerColors().bg)
    }

    @Test
    fun appearanceSelectionUpdatesTheInMemoryPortAcrossAllModes() {
        val preferences = InMemoryAppearancePreferences()
        assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        for (mode in DARK_APPEARANCE_MODES) {
            applyDarkAppearanceSelection(preferences, mode)
            assertEquals(mode, preferences.appearance())
        }
        applyDarkAppearanceSelection(preferences, AppearanceMode.Light)
        assertEquals(AppearanceMode.Light, preferences.appearance())
        assertFalse(preferences.amountMasked())
    }

    @Test
    fun appearanceLabelsKeepTheSpecOrder() {
        assertEquals(
            listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark),
            DARK_APPEARANCE_MODES,
        )
        assertEquals(listOf("跟随系统", "浅色", "深色"), DARK_APPEARANCE_LABELS)
        assertEquals(DARK_APPEARANCE_LABELS, DARK_APPEARANCE_MODES.map(::darkAppearanceLabel))
        assertEquals(listOf(0, 1, 2), DARK_APPEARANCE_MODES.map(::darkAppearanceModeIndex))
    }

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Double {
        val first = relativeLuminance(foreground)
        val second = relativeLuminance(background)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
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
}
