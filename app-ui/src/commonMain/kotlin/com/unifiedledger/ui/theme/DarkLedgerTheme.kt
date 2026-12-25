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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAppearanceMode
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.isDarkAppearance
import com.unifiedledger.ui.shell.LocalQuietStyleTokens
import com.unifiedledger.ui.shell.QuietLedgerTheme
import com.unifiedledger.ui.shell.QuietStyleTokens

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

/**
 * The light appearance palette, preserving every semantic role of [DarkLedgerColors]. Text roles
 * are WCAG AA verified (>= 4.5:1) on [DarkLedgerColors.bg], [DarkLedgerColors.surface] and
 * [DarkLedgerColors.surface2]; the semantic accents stay readable as text/icon foregrounds on the
 * light surfaces. All roles are opaque except the overlay/border tokens and glass surface.
 */
fun lightLedgerColors(preset: UiStylePreset = UiStylePreset.IOS): DarkLedgerColors =
    when (preset) {
        UiStylePreset.IOS -> iosLightColors()
        UiStylePreset.DEFAULT -> defaultLightColors()
        UiStylePreset.NOTHING -> nothingLightColors()
    }

/** Dark palette for the selected style preset; the legacy [DarkLedgerColors] defaults stay frozen. */
fun darkLedgerColors(preset: UiStylePreset = UiStylePreset.IOS): DarkLedgerColors =
    when (preset) {
        UiStylePreset.IOS -> iosDarkColors()
        UiStylePreset.DEFAULT -> defaultDarkColors()
        UiStylePreset.NOTHING -> nothingDarkColors()
    }

private fun iosLightColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFFF4F3EF),
        bgDeep = Color(0xFFECEAE4),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFF0EFEA),
        surface3 = Color(0xFFE3E1DA),
        surfaceGlass = Color(0xF2FFFFFF),
        ink = Color(0xFF111318),
        ink2 = Color(0xFF2E323A),
        muted = Color(0xFF565D68),
        faint = Color(0xFF626973),
        line = Color(0x17111318),
        line2 = Color(0x2B111318),
        accent = Color(0xFF2563EB),
        accentStrong = Color(0xFF1D4ED8),
        accentSoft = Color(0xFFE4EBFD),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFF1D4ED8),
        signal = Color(0xFFD34A31),
        signalSoft = Color(0xFFF7E3DD),
        signalText = Color(0xFFA03620),
        green = Color(0xFF1E7A4C),
        red = Color(0xFFB33426),
        redSolid = Color(0xFFBE3B2D),
        amber = Color(0xFF8A5A00),
        teal = Color(0xFF146F66),
        violet = Color(0xFF6449A8),
        rose = Color(0xFFA63D5B),
        heroBg = Color(0xFFFFFFFF),
        inkOn = Color(0xFFFFFFFF),
        heroInk = Color(0xFF111318),
        heroMuted = Color(0xFF5F6672),
    )

private fun iosDarkColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFF0C0D10),
        bgDeep = Color(0xFF07080A),
        surface = Color(0xFF14161B),
        surface2 = Color(0xFF1D2027),
        surface3 = Color(0xFF282C35),
        surfaceGlass = Color(0xE614161B),
        ink = Color(0xFFF3F2EC),
        ink2 = Color(0xFFC7CBD3),
        muted = Color(0xFF9AA1AC),
        faint = Color(0xFF8A929E),
        line = Color(0x17F3F2EC),
        line2 = Color(0x2BF3F2EC),
        accent = Color(0xFF2563EB),
        accentStrong = Color(0xFF3B82F6),
        accentSoft = Color(0xFF1D2A4A),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFF9DB8FF),
        signal = Color(0xFFFF7C63),
        signalSoft = Color(0x26FF7C63),
        signalText = Color(0xFFFFA28E),
        green = Color(0xFF58C497),
        red = Color(0xFFFF7C6D),
        redSolid = Color(0xFFC83628),
        amber = Color(0xFFD9AD65),
        teal = Color(0xFF62B9A8),
        violet = Color(0xFFB2A0E5),
        rose = Color(0xFFE58A9F),
        heroBg = Color(0xFF191C23),
        inkOn = Color(0xFF0D100E),
        heroInk = Color(0xFFF6F3EA),
        heroMuted = Color(0xFFAEB4BC),
    )

private fun defaultLightColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFFF6F7FA),
        bgDeep = Color(0xFFEDEFF4),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFEDF0F5),
        surface3 = Color(0xFFDDE2EA),
        surfaceGlass = Color(0xF0FFFFFF),
        ink = Color(0xFF121417),
        ink2 = Color(0xFF2D323A),
        muted = Color(0xFF56606C),
        faint = Color(0xFF606A77),
        line = Color(0x17121417),
        line2 = Color(0x2B121417),
        accent = Color(0xFF1D4ED8),
        accentStrong = Color(0xFF1E40AF),
        accentSoft = Color(0xFFE2E9FB),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFF1E40AF),
        signal = Color(0xFFD34A31),
        signalSoft = Color(0xFFF7E3DD),
        signalText = Color(0xFFA03620),
        green = Color(0xFF1E7A4C),
        red = Color(0xFFB33426),
        redSolid = Color(0xFFBE3B2D),
        amber = Color(0xFF8A5A00),
        teal = Color(0xFF146F66),
        violet = Color(0xFF6449A8),
        rose = Color(0xFFA63D5B),
        heroBg = Color(0xFFFFFFFF),
        inkOn = Color(0xFFFFFFFF),
        heroInk = Color(0xFF111418),
        heroMuted = Color(0xFF58616D),
    )

private fun defaultDarkColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFF121417),
        bgDeep = Color(0xFF0B0D0F),
        surface = Color(0xFF1A1D22),
        surface2 = Color(0xFF242930),
        surface3 = Color(0xFF313741),
        surfaceGlass = Color(0xED1A1D22),
        ink = Color(0xFFF0F2F5),
        ink2 = Color(0xFFC3C9D2),
        muted = Color(0xFF98A1AD),
        faint = Color(0xFF88919D),
        line = Color(0x17F0F2F5),
        line2 = Color(0x2BF0F2F5),
        accent = Color(0xFF1D4ED8),
        accentStrong = Color(0xFF3B6CF5),
        accentSoft = Color(0xFF1B2A4C),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFF9DB8FF),
        signal = Color(0xFFFF7C63),
        signalSoft = Color(0x26FF7C63),
        signalText = Color(0xFFFFA28E),
        green = Color(0xFF58C497),
        red = Color(0xFFFF7C6D),
        redSolid = Color(0xFFC83628),
        amber = Color(0xFFD9AD65),
        teal = Color(0xFF62B9A8),
        violet = Color(0xFFB2A0E5),
        rose = Color(0xFFE58A9F),
        heroBg = Color(0xFF1C2026),
        inkOn = Color(0xFF0B0D0F),
        heroInk = Color(0xFFF3F5F8),
        heroMuted = Color(0xFFA8B0BC),
    )

private fun nothingLightColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFFF2F2F2),
        bgDeep = Color(0xFFE5E5E5),
        surface = Color(0xFFFFFFFF),
        surface2 = Color(0xFFEBEBEB),
        surface3 = Color(0xFFD8D8D8),
        surfaceGlass = Color(0xEBFFFFFF),
        ink = Color(0xFF000000),
        ink2 = Color(0xFF1A1A1A),
        muted = Color(0xFF4F4F4F),
        faint = Color(0xFF5C5C5C),
        line = Color(0x17000000),
        line2 = Color(0x2B000000),
        accent = Color(0xFFD71921),
        accentStrong = Color(0xFFB3131A),
        accentSoft = Color(0xFFFBE3E4),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFFB3131A),
        signal = Color(0xFFD71921),
        signalSoft = Color(0xFFFBE3E4),
        signalText = Color(0xFFA11017),
        green = Color(0xFF1E7A4C),
        red = Color(0xFFB3141B),
        redSolid = Color(0xFFC8161D),
        amber = Color(0xFF8A5A00),
        teal = Color(0xFF146F66),
        violet = Color(0xFF6449A8),
        rose = Color(0xFFA63D5B),
        heroBg = Color(0xFFFFFFFF),
        inkOn = Color(0xFFFFFFFF),
        heroInk = Color(0xFF000000),
        heroMuted = Color(0xFF5A5A5A),
    )

private fun nothingDarkColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFF000000),
        bgDeep = Color(0xFF000000),
        surface = Color(0xFF0B0B0B),
        surface2 = Color(0xFF161616),
        surface3 = Color(0xFF242424),
        surfaceGlass = Color(0xEB0B0B0B),
        ink = Color(0xFFFFFFFF),
        ink2 = Color(0xFFD8D8D8),
        muted = Color(0xFFA6A6A6),
        faint = Color(0xFF969696),
        line = Color(0x17FFFFFF),
        line2 = Color(0x2BFFFFFF),
        accent = Color(0xFFD71921),
        accentStrong = Color(0xFFF02830),
        accentSoft = Color(0xFF3B0C0E),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFFFF6B70),
        signal = Color(0xFFFF4D4D),
        signalSoft = Color(0x26FF4D4D),
        signalText = Color(0xFFFF8A8A),
        green = Color(0xFF5BD18F),
        red = Color(0xFFFF4D4D),
        redSolid = Color(0xFFC8161D),
        amber = Color(0xFFE6C06A),
        teal = Color(0xFF6ED0BF),
        violet = Color(0xFFC0AEFF),
        rose = Color(0xFFFF9CB3),
        heroBg = Color(0xFF0B0B0B),
        inkOn = Color(0xFF000000),
        heroInk = Color(0xFFFFFFFF),
        heroMuted = Color(0xFFA6A6A6),
    )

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
    val resolvedColors =
        colors
            ?: if (darkTheme) {
                darkLedgerColors(stylePreset)
            } else {
                lightLedgerColors(stylePreset)
            }
    val colorScheme =
        if (darkTheme) {
            darkLedgerColorScheme(resolvedColors)
        } else {
            lightLedgerColorScheme(resolvedColors)
        }
    CompositionLocalProvider(
        LocalDarkLedgerColors provides resolvedColors,
        LocalDarkLedgerTextStyles provides textStyles,
    ) {
        QuietLedgerTheme(darkTheme = darkTheme, stylePreset = stylePreset) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = typography,
                content = content,
            )
        }
    }
}
