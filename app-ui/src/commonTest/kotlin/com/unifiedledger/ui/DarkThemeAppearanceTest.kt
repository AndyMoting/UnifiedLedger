package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.shell.ACCOUNT_CARD_PRESETS
import com.unifiedledger.ui.shell.DARK_APPEARANCE_LABELS
import com.unifiedledger.ui.shell.DARK_APPEARANCE_MODES
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.accountCardFaceFromPreset
import com.unifiedledger.ui.shell.applyDarkAppearanceSelection
import com.unifiedledger.ui.shell.darkAppearanceLabel
import com.unifiedledger.ui.shell.darkAppearanceModeIndex
import com.unifiedledger.ui.shell.darkLedgerRowAmountColor
import com.unifiedledger.ui.shell.darkLedgerSignedRowAmount
import com.unifiedledger.ui.shell.quietGlassAccentTint
import com.unifiedledger.ui.shell.quietGlassIconTint
import com.unifiedledger.ui.shell.quietGlassLabelTint
import com.unifiedledger.ui.shell.quietGlassSecondaryTint
import com.unifiedledger.ui.shell.quietGlassSurfaceTone
import com.unifiedledger.ui.shell.walletCardScrim
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.LedgerAmountKind
import com.unifiedledger.ui.theme.darkLedgerColorScheme
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.ledgerAmountColor
import com.unifiedledger.ui.theme.lightLedgerColorScheme
import com.unifiedledger.ui.theme.lightLedgerColors
import com.unifiedledger.ui.theme.primaryButtonLabelColor
import com.unifiedledger.ui.theme.unifiedMochiColorScheme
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
    fun warmPaperBodyMutedPrimaryButtonAndGlassIconContrastMeetsWcagAa() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        assertEquals(Color(0xFFFAF9F5), light.bg)
        assertEquals(Color(0xFF1C1C1A), dark.bg)
        for ((themeName, colors) in listOf("light" to light, "dark" to dark)) {
            val darkTheme = themeName == "dark"
            // Normal body text on the light #FAF9F5 / dark #1C1C1A surface.
            assertTrue(
                contrastRatio(colors.ink, colors.bg) >= 4.5,
                "$themeName body text on bg contrast ${contrastRatio(colors.ink, colors.bg)}",
            )
            assertTrue(
                contrastRatio(colors.ink, colors.surface) >= 4.5,
                "$themeName body text on surface contrast ${contrastRatio(colors.ink, colors.surface)}",
            )
            // Muted / secondary text on every tonal surface.
            for (surface in listOf(colors.bg, colors.surface, colors.surface2, colors.surface3)) {
                assertTrue(contrastRatio(colors.muted, surface) >= 4.5, "$themeName muted on $surface")
                assertTrue(contrastRatio(colors.ink2, surface) >= 4.5, "$themeName ink2 on $surface")
            }
            // Primary terracotta button label on its fill, and terracotta text on its soft container.
            assertTrue(contrastRatio(colors.accentOn, colors.accent) >= 4.5, "$themeName primary button")
            assertTrue(
                contrastRatio(colors.accentText, colors.accentSoft.compositeOver(colors.bg)) >= 4.5,
                "$themeName terracotta accent text on soft container",
            )
            // Regular and prominent icons plus label/secondary/accent tints on the glass tone.
            val glass = quietGlassSurfaceTone(darkTheme)
            val glassTints =
                listOf(
                    quietGlassIconTint(darkTheme, prominent = false, ink = colors.ink, surface = glass),
                    quietGlassIconTint(darkTheme, prominent = true, ink = colors.ink, surface = glass),
                    quietGlassLabelTint(darkTheme, ink = colors.ink, surface = glass),
                    quietGlassSecondaryTint(darkTheme, ink2 = colors.ink2, surface = glass),
                    quietGlassAccentTint(colors.accent, darkTheme, ink = colors.ink, surface = glass),
                )
            for (tint in glassTints) {
                assertTrue(contrastRatio(tint.compositeOver(glass), glass) >= 4.5, "$themeName glass tint $tint")
            }
        }
    }

    @Test
    fun incomeExpenseAndTransferKeepSignsAndLabelsWhenColourIsUnavailable() {
        assertEquals("+", LedgerAmountKind.Income.sign)
        assertEquals("-", LedgerAmountKind.Expense.sign)
        assertEquals(listOf("收入", "支出", "转账"), LedgerAmountKind.entries.map { it.label })
        assertEquals(DarkEntryKind.INCOME.label, LedgerAmountKind.Income.label)
        assertEquals(DarkEntryKind.EXPENSE.label, LedgerAmountKind.Expense.label)
        assertEquals(DarkEntryKind.TRANSFER.label, LedgerAmountKind.Transfer.label)
        for (colors in listOf(lightLedgerColors(), darkLedgerColors())) {
            assertEquals(colors.green, colors.ledgerAmountColor(LedgerAmountKind.Income))
            assertEquals(colors.ink, colors.ledgerAmountColor(LedgerAmountKind.Expense))
            assertEquals(colors.transfer, colors.ledgerAmountColor(LedgerAmountKind.Transfer))
            assertNotEquals(colors.signal, colors.ledgerAmountColor(LedgerAmountKind.Expense))
        }
        // The explicit sign is part of the text, so it survives both masking and grayscale rendering.
        assertEquals("+12.34", darkLedgerSignedRowAmount(1_234L, "12.34", masked = false))
        assertEquals("-12.34", darkLedgerSignedRowAmount(-1_234L, "-12.34", masked = false))
        assertEquals("+" + HIG_AMOUNT_MASK_TOKEN, darkLedgerSignedRowAmount(1_234L, "12.34", masked = true))
        assertEquals("-" + HIG_AMOUNT_MASK_TOKEN, darkLedgerSignedRowAmount(-1_234L, "-12.34", masked = true))
    }

    @Test
    fun mochiBridgeStaysSynchronizedWithLedgerTokensInBothModes() {
        for (darkTheme in listOf(false, true)) {
            val colors = if (darkTheme) darkLedgerColors() else lightLedgerColors()
            val mochi = unifiedMochiColorScheme(darkTheme)
            assertEquals(colors.bg, mochi.background)
            assertEquals(colors.ink, mochi.onBackground)
            assertEquals(colors.surface, mochi.surface)
            assertEquals(colors.ink, mochi.onSurface)
            assertEquals(colors.surface2, mochi.surfaceVariant)
            assertEquals(colors.ink2, mochi.onSurfaceVariant)
            assertEquals(colors.accent, mochi.primary)
            assertEquals(colors.accentOn, mochi.onPrimary)
            assertEquals(colors.accentSoft, mochi.primaryContainer)
            assertEquals(colors.transfer, mochi.secondary)
            assertEquals(colors.amber, mochi.tertiary)
            assertEquals(colors.signal, mochi.error)
            assertEquals(colors.signalSoft, mochi.errorContainer)
            assertEquals(colors.signalText, mochi.onErrorContainer)
        }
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

    @Test
    fun primaryButtonLabelKeepsEnabledAndDisabledLabelsAtWcagAa() {
        for ((themeName, colors) in listOf("light" to lightLedgerColors(), "dark" to darkLedgerColors())) {
            val enabledLabel = primaryButtonLabelColor(colors, enabled = true)
            assertEquals(colors.accentOn, enabledLabel)
            assertTrue(
                contrastRatio(enabledLabel, colors.accent) >= 4.5,
                "$themeName enabled primary label contrast",
            )

            val disabledLabel = primaryButtonLabelColor(colors, enabled = false)
            assertEquals(colors.ink, disabledLabel)
            // Mochi's filled button renders a disabled container using onSurface at 12% alpha.
            val disabledContainer = colors.ink.copy(alpha = 0.12f)
            for (surface in listOf(colors.bg, colors.surface, colors.surface2, colors.surface3)) {
                val container = disabledContainer.compositeOver(surface)
                assertTrue(
                    contrastRatio(disabledLabel, container) >= 4.5,
                    "$themeName disabled primary label on $surface",
                )
            }
        }
    }

    @Test
    fun ledgerRowAmountColourUsesTransactionSemanticsBeforeSignFallback() {
        for ((themeName, colors) in listOf("light" to lightLedgerColors(), "dark" to darkLedgerColors())) {
            assertEquals(
                colors.transfer,
                darkLedgerRowAmountColor(colors, TransactionKind.ACCOUNT_TRANSFER, 1_000L),
                "$themeName transfer rows stay slate regardless of sign",
            )
            assertEquals(colors.transfer, darkLedgerRowAmountColor(colors, TransactionKind.ACCOUNT_TRANSFER, -1_000L))
            assertEquals(colors.green, darkLedgerRowAmountColor(colors, TransactionKind.INCOME, -1_000L))
            assertEquals(colors.ink, darkLedgerRowAmountColor(colors, TransactionKind.EXPENSE, 1_000L))
            assertEquals(colors.green, darkLedgerRowAmountColor(colors, TransactionKind.OPENING_BALANCE, 1_000L))
            assertEquals(colors.red, darkLedgerRowAmountColor(colors, TransactionKind.OPENING_BALANCE, -1_000L))
            assertEquals(colors.ink, darkLedgerRowAmountColor(colors, TransactionKind.OPENING_BALANCE, 0L))
        }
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
