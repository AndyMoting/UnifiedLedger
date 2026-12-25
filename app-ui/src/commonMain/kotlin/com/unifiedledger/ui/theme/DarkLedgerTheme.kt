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
import com.unifiedledger.ui.shell.QuietLedgerTheme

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
)

val LocalDarkLedgerColors = staticCompositionLocalOf { DarkLedgerColors() }

/**
 * The light appearance palette, preserving every semantic role of [DarkLedgerColors]. Text roles
 * are WCAG AA verified (>= 4.5:1) on [DarkLedgerColors.bg], [DarkLedgerColors.surface] and
 * [DarkLedgerColors.surface2]; the semantic accents stay readable as text/icon foregrounds on the
 * light surfaces. All roles are opaque except the overlay/border tokens and glass surface.
 */
fun lightLedgerColors(): DarkLedgerColors =
    DarkLedgerColors(
        bg = Color(0xFFF2F1EC),
        bgDeep = Color(0xFFECEAE3),
        surface = Color(0xFFFCFBF8),
        surface2 = Color(0xFFEBEBE4),
        surface3 = Color(0xFFDFDFD7),
        surfaceGlass = Color(0xEDFFFFFF),
        ink = Color(0xFF131513),
        ink2 = Color(0xFF30342F),
        muted = Color(0xFF595F58),
        faint = Color(0xFF636960),
        line = Color(0x17131513),
        line2 = Color(0x2B131513),
        accent = Color(0xFF1E3FD9),
        accentStrong = Color(0xFF1734BE),
        accentSoft = Color(0xFFE4E8FA),
        accentOn = Color(0xFFFFFFFF),
        accentText = Color(0xFF1935B5),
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
        heroBg = Color(0xFF151715),
        inkOn = Color(0xFFFCFBF8),
        heroInk = Color(0xFFF6F3EA),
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
                DarkLedgerColors()
            } else {
                lightLedgerColors()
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
