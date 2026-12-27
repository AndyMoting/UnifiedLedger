package com.unifiedledger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearanceMode
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.isDarkAppearance
import com.unifiedledger.ui.resolveUnifiedTheme
import com.unifiedledger.ui.shell.LocalQuietStyleTokens
import com.unifiedledger.ui.shell.QuietLedgerTheme
import com.unifiedledger.ui.shell.QuietStyleTokens
import ui.feice.mochi.ios.iosColorScheme
import ui.feice.mochi.theme.MochiColorScheme
import ui.feice.mochi.theme.MochiTheme

const val DARK_LEDGER_TABULAR_NUM_FEATURE = "tnum"

fun TextStyle.tabularNumbers(): TextStyle = copy(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)

@Immutable
data class DarkLedgerColors(
    val bg: Color = Color(0xFF0F1110),
    val bgDeep: Color = Color(0xFF0A0C0B),
    val surface: Color = Color(0xFF171A18),
    val surface2: Color = Color(0xFF202420),
    val surface3: Color = Color(0xFF2B302B),
    val surfaceGlass: Color = Color(0xED171A18),
    val ink: Color = Color(0xFFF1EFE8),
    val ink2: Color = Color(0xFFC5CAC2),
    val muted: Color = Color(0xFF9AA298),
    /**
     * Low-emphasis metadata/helper text. Meets WCAG AA (>= 4.5:1) on [bg] (~5.97:1),
     * [surface] (~5.53:1), and [surface2] (~4.96:1); prefer [muted] or [ink2] on [surface3].
     */
    val faint: Color = Color(0xFF8A938A),
    val line: Color = Color(0x17F1EFE8),
    val line2: Color = Color(0x2BF1EFE8),
    val accent: Color = Color(0xFF8EA5FF),
    val accentStrong: Color = Color(0xFF7D95FF),
    val accentSoft: Color = Color(0x267D95FF),
    val accentOn: Color = Color(0xFF0C1230),
    val accentText: Color = Color(0xFFB4C2FF),
    /** System alert, validation error, destructive action, and rejection banner accent. */
    val signal: Color = Color(0xFFFF7C63),
    val signalSoft: Color = Color(0x26FF7C63),
    /** Signal accent that stays readable as text on the tonal surfaces. */
    val signalText: Color = Color(0xFFFFA28E),
    /** Positive financial inflow / income semantic accent. */
    val green: Color = Color(0xFF58C497),
    /** Financial outflow / expense / negative delta semantic accent (distinct from system [signal]). */
    val red: Color = Color(0xFFFF7C6D),
    /** Solid destructive fill for the quiet palette's inverted danger actions. */
    val redSolid: Color = Color(0xFFC83628),
    val amber: Color = Color(0xFFD9AD65),
    val teal: Color = Color(0xFF62B9A8),
    val violet: Color = Color(0xFFB2A0E5),
    val rose: Color = Color(0xFFE58A9F),
    val heroBg: Color = Color(0xFF1E2220),
    /** Text color on the inverted [heroBg] / [ink] surfaces. */
    val inkOn: Color = Color(0xFF0D100E),
    /** Hero-panel text color kept for the existing hero surfaces. */
    val heroInk: Color = Color(0xFFF6F3EA),
    /** Secondary/helper text on the hero panel; always paired with [heroBg]. */
    val heroMuted: Color = Color(0xFFB9B8B1),
)

val LocalDarkLedgerColors = staticCompositionLocalOf { DarkLedgerColors() }

/** Light Mode Option C · Midnight Glass: Soft Warm Alabaster + Slate Ink + Deep Indigo. */
fun lightLedgerColors(preset: UiStylePreset = UiStylePreset.IOS): DarkLedgerColors {
    resolveUnifiedTheme(preset)
    val bg = Color(0xFFF8F8F6)
    val bgDeep = Color(0xFFF0F0ED)
    val surface = Color(0xFFFFFFFF)
    val surface2 = Color(0xFFF2F3F5)
    val surface3 = Color(0xFFEBEDF1)
    val ink = Color(0xFF222936)
    val muted = Color(0xFF596272)
    val accent = Color(0xFF414BA8)
    val accentSoft = Color(0xFF414BA8).copy(alpha = 0.09f)
    val income = Color(0xFF146648)
    val expense = Color(0xFF414B60)
    val warning = Color(0xFF855000)
    val destructive = Color(0xFFB4233C)
    val colors =
        DarkLedgerColors(
            bg = bg,
            bgDeep = bgDeep,
            surface = surface,
            surface2 = surface2,
            surface3 = surface3,
            surfaceGlass = surface.copy(alpha = 0.92f),
            ink = ink,
            ink2 = muted,
            muted = muted,
            faint = muted,
            line = Color(0xFF222936).copy(alpha = 0.08f),
            line2 = Color(0xFF222936).copy(alpha = 0.16f),
            accent = accent,
            accentStrong = accent,
            accentSoft = accentSoft,
            accentOn = Color(0xFFFFFFFF),
            accentText = accent,
            signal = destructive,
            signalSoft = Color(0xFFB4233C).copy(alpha = 0.10f),
            signalText = destructive,
            green = income,
            red = expense,
            redSolid = destructive,
            amber = warning,
            teal = accent,
            violet = accent,
            rose = destructive,
            heroBg = surface,
            inkOn = Color(0xFFFFFFFF),
            heroInk = ink,
            heroMuted = muted,
        )
    return colors.withReadableText()
}

/** Dark Mode Option C · Midnight Glass: Midnight Navy + Moonlight Ink + Periwinkle Indigo. */
fun darkLedgerColors(preset: UiStylePreset = UiStylePreset.IOS): DarkLedgerColors {
    resolveUnifiedTheme(preset)
    val bg = Color(0xFF101320)
    val bgDeep = Color(0xFF0B0D16)
    val surface = Color(0xFF191E2E)
    val surface2 = Color(0xFF22283A)
    val surface3 = Color(0xFF2D3448)
    val ink = Color(0xFFF5F6FA)
    val muted = Color(0xFFA5ADBF)
    val accent = Color(0xFF92A8FF)
    val accentSoft = Color(0xFF92A8FF).copy(alpha = 0.14f)
    val income = Color(0xFF71DBAD)
    val expense = Color(0xFFCDD4E1)
    val warning = Color(0xFFFFA477)
    val destructive = Color(0xFFFF8998)
    val colors =
        DarkLedgerColors(
            bg = bg,
            bgDeep = bgDeep,
            surface = surface,
            surface2 = surface2,
            surface3 = surface3,
            surfaceGlass = surface.copy(alpha = 0.88f),
            ink = ink,
            ink2 = muted,
            muted = muted,
            faint = muted,
            line = Color(0xFFFFFFFF).copy(alpha = 0.10f),
            line2 = Color(0xFFFFFFFF).copy(alpha = 0.18f),
            accent = accent,
            accentStrong = accent,
            accentSoft = accentSoft,
            accentOn = Color(0xFF101320),
            accentText = accent,
            signal = destructive,
            signalSoft = Color(0xFFFF8998).copy(alpha = 0.16f),
            signalText = destructive,
            green = income,
            red = expense,
            redSolid = destructive,
            amber = warning,
            teal = accent,
            violet = accent,
            rose = destructive,
            heroBg = surface,
            inkOn = bg,
            heroInk = ink,
            heroMuted = muted,
        )
    return colors.withReadableText()
}

private fun midnightLedgerColors(darkTheme: Boolean): DarkLedgerColors = if (darkTheme) darkLedgerColors() else lightLedgerColors()

/**
 * Bridges the Option C Midnight Glass palette into the Mochi component color scheme so Mochi
 * controls share the same semantic tones as [DarkLedgerColors].
 */
internal fun midnightMochiColorScheme(darkTheme: Boolean): MochiColorScheme {
    val colors = midnightLedgerColors(darkTheme)
    return iosColorScheme(darkTheme, false).copy(
        primary = colors.accent,
        onPrimary = colors.accentOn,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.accentText,
        secondary = colors.teal,
        onSecondary = colors.bgDeep,
        tertiary = colors.amber,
        onTertiary = colors.bgDeep,
        background = colors.bg,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surface2,
        onSurfaceVariant = colors.ink2,
        surfaceContainerLowest = colors.bgDeep,
        surfaceContainerLow = colors.surface,
        surfaceContainer = colors.surface2,
        surfaceContainerHigh = colors.surface2,
        surfaceContainerHighest = colors.surface3,
        outline = colors.line2,
        outlineVariant = colors.line,
        error = colors.signal,
        onError = colors.bgDeep,
        errorContainer = colors.signalSoft,
        onErrorContainer = colors.signalText,
    )
}

/** Material-independent typography tokens usable from modules without a direct Material 3 dependency. */
@Immutable
data class DarkLedgerTextStyles(
    val displaySmall: TextStyle =
        TextStyle(
            fontSize = 32.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
        ),
    val headlineMedium: TextStyle =
        TextStyle(
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
        ),
    val headlineSmall: TextStyle =
        TextStyle(
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
        ),
    val titleLarge: TextStyle =
        TextStyle(
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
        ),
    val titleMedium: TextStyle =
        TextStyle(
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
        ),
    val titleSmall: TextStyle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
        ),
    val bodyLarge: TextStyle =
        TextStyle(
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Normal,
        ),
    val bodyMedium: TextStyle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Normal,
        ),
    val bodySmall: TextStyle =
        TextStyle(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal,
        ),
    val labelLarge: TextStyle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
        ),
    val labelMedium: TextStyle =
        TextStyle(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        ),
    val labelSmall: TextStyle =
        TextStyle(
            fontSize = 10.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
        ),
)

val LocalDarkLedgerTextStyles = staticCompositionLocalOf { DarkLedgerTextStyles() }

fun darkLedgerTypography(styles: DarkLedgerTextStyles = DarkLedgerTextStyles()): Typography =
    Typography(
        displaySmall = styles.displaySmall,
        headlineMedium = styles.headlineMedium,
        headlineSmall = styles.headlineSmall,
        titleLarge = styles.titleLarge,
        titleMedium = styles.titleMedium,
        titleSmall = styles.titleSmall,
        bodyLarge = styles.bodyLarge,
        bodyMedium = styles.bodyMedium,
        bodySmall = styles.bodySmall,
        labelLarge = styles.labelLarge,
        labelMedium = styles.labelMedium,
        labelSmall = styles.labelSmall,
    )

fun darkLedgerAmountTextStyle(
    base: TextStyle = darkLedgerTypography().headlineSmall,
): TextStyle = base.tabularNumbers()

fun darkLedgerColorScheme(colors: DarkLedgerColors = DarkLedgerColors()): ColorScheme =
    darkColorScheme(
        primary = colors.accent,
        onPrimary = colors.accentOn,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.accentText,
        secondary = colors.teal,
        onSecondary = colors.bgDeep,
        tertiary = colors.amber,
        onTertiary = colors.bgDeep,
        background = colors.bg,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surface2,
        onSurfaceVariant = colors.ink2,
        surfaceContainerLowest = colors.bgDeep,
        surfaceContainerLow = colors.surface,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.surface2,
        surfaceContainerHighest = colors.surface3,
        outline = colors.line2,
        outlineVariant = colors.line,
        error = colors.signal,
        onError = colors.bgDeep,
        errorContainer = colors.signalSoft,
        onErrorContainer = colors.signal,
    )

fun lightLedgerColorScheme(colors: DarkLedgerColors = lightLedgerColors()): ColorScheme =
    lightColorScheme(
        primary = colors.accent,
        onPrimary = colors.accentOn,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.accentText,
        secondary = colors.teal,
        onSecondary = colors.bgDeep,
        tertiary = colors.amber,
        onTertiary = colors.bgDeep,
        background = colors.bg,
        onBackground = colors.ink,
        surface = colors.surface,
        onSurface = colors.ink,
        surfaceVariant = colors.surface2,
        onSurfaceVariant = colors.ink2,
        surfaceContainerLowest = colors.bgDeep,
        surfaceContainerLow = colors.surface,
        surfaceContainer = colors.surface,
        surfaceContainerHigh = colors.surface2,
        surfaceContainerHighest = colors.surface3,
        outline = colors.line2,
        outlineVariant = colors.line,
        error = colors.signal,
        onError = colors.surface,
        errorContainer = colors.signalSoft,
        onErrorContainer = colors.signal,
    )

object DarkLedgerTheme {
    val colors: DarkLedgerColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDarkLedgerColors.current

    val textStyles: DarkLedgerTextStyles
        @Composable
        @ReadOnlyComposable
        get() = LocalDarkLedgerTextStyles.current

    val typography: Typography
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography

    /** Preset-driven corner, border and dock-material tokens for the active style preset. */
    val style: QuietStyleTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalQuietStyleTokens.current
}

@Composable
fun DarkLedgerTheme(
    colors: DarkLedgerColors? = null,
    textStyles: DarkLedgerTextStyles = DarkLedgerTextStyles(),
    typography: Typography = darkLedgerTypography(textStyles),
    darkTheme: Boolean = isDarkAppearance(LocalAppearanceMode.current),
    stylePreset: UiStylePreset = LocalAppearancePreferences.current.stylePreset(),
    content: @Composable () -> Unit,
) {
    val unifiedPreset = resolveUnifiedTheme(stylePreset)
    val resolvedColors =
        colors
            ?: remember(darkTheme, unifiedPreset) { midnightLedgerColors(darkTheme) }
    val colorScheme =
        if (darkTheme) {
            darkLedgerColorScheme(resolvedColors)
        } else {
            lightLedgerColorScheme(resolvedColors)
        }
    CompositionLocalProvider(
        LocalAmountMask provides (LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()),
        LocalDarkLedgerColors provides resolvedColors,
    ) {
        QuietLedgerTheme(darkTheme = darkTheme, stylePreset = unifiedPreset) {
            val bridgedTextStyles = rememberBridgedTextStyles(textStyles)
            val bridgedTypography =
                remember(typography, textStyles, bridgedTextStyles) {
                    if (typography == darkLedgerTypography(textStyles)) {
                        darkLedgerTypography(bridgedTextStyles)
                    } else {
                        typography
                    }
                }
            CompositionLocalProvider(LocalDarkLedgerTextStyles provides bridgedTextStyles) {
                MaterialTheme(
                    colorScheme = colorScheme,
                    typography = bridgedTypography,
                    content = content,
                )
            }
        }
    }
}

/**
 * Bridges the active Mochi theme's typography (including Nothing's dot-matrix display font) into
 * Quiet Ledger's own [DarkLedgerTextStyles]. The default tokens adopt the Mochi metrics while
 * keeping tabular numerals on the amount-bearing display/headline styles; caller-supplied custom
 * styles keep their metrics and only inherit the active Mochi font family.
 */
@Composable
private fun rememberBridgedTextStyles(textStyles: DarkLedgerTextStyles): DarkLedgerTextStyles {
    val mochiText = MochiTheme.textStyles
    return remember(textStyles, mochiText) {
        val useMochiMetrics = textStyles == DarkLedgerTextStyles()

        fun adopt(
            base: TextStyle,
            mochiStyle: TextStyle,
            tabular: Boolean = false,
        ): TextStyle {
            val fontFamily = mochiStyle.fontFamily ?: base.fontFamily
            val merged = if (useMochiMetrics) mochiStyle.copy(fontFamily = fontFamily) else base.copy(fontFamily = fontFamily)
            return if (tabular) merged.tabularNumbers() else merged
        }
        DarkLedgerTextStyles(
            displaySmall = adopt(textStyles.displaySmall, mochiText.displaySmall, tabular = true),
            headlineMedium = adopt(textStyles.headlineMedium, mochiText.headlineMedium, tabular = true),
            headlineSmall = adopt(textStyles.headlineSmall, mochiText.headlineSmall, tabular = true),
            titleLarge = adopt(textStyles.titleLarge, mochiText.titleLarge),
            titleMedium = adopt(textStyles.titleMedium, mochiText.titleMedium),
            titleSmall = adopt(textStyles.titleSmall, mochiText.titleSmall),
            bodyLarge = adopt(textStyles.bodyLarge, mochiText.bodyLarge),
            bodyMedium = adopt(textStyles.bodyMedium, mochiText.bodyMedium),
            bodySmall = adopt(textStyles.bodySmall, mochiText.bodySmall),
            labelLarge = adopt(textStyles.labelLarge, mochiText.labelLarge),
            labelMedium = adopt(textStyles.labelMedium, mochiText.labelMedium),
            labelSmall = adopt(textStyles.labelSmall, mochiText.labelSmall),
        )
    }
}
