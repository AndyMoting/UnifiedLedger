package com.unifiedledger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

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
    /** Positive financial inflow / income semantic accent. */
    val green: Color = Color(0xFF58C497),
    /** Financial outflow / expense / negative delta semantic accent (distinct from system [signal]). */
    val red: Color = Color(0xFFFF7C6D),
    val amber: Color = Color(0xFFD9AD65),
    val teal: Color = Color(0xFF62B9A8),
    val violet: Color = Color(0xFFB2A0E5),
    val rose: Color = Color(0xFFE58A9F),
    val heroBg: Color = Color(0xFF1E2220),
    val heroInk: Color = Color(0xFFF6F3EA),
)

val LocalDarkLedgerColors = staticCompositionLocalOf { DarkLedgerColors() }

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
    colors: DarkLedgerColors = DarkLedgerColors(),
    textStyles: DarkLedgerTextStyles = DarkLedgerTextStyles(),
    typography: Typography = darkLedgerTypography(textStyles),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalDarkLedgerColors provides colors,
        LocalDarkLedgerTextStyles provides textStyles,
    ) {
        MaterialTheme(
            colorScheme = darkLedgerColorScheme(colors),
            typography = typography,
            content = content,
        )
    }
}
