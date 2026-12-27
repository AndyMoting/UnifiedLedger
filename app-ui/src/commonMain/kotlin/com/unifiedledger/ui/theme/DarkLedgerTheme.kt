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
import androidx.compose.ui.text.font.FontFamily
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

/**
 * System serif reserved for key display titles. When the platform has no localised serif installed,
 * glyphs fall back through the system font chain instead of failing to render.
 */
val QuietDisplaySerifFontFamily: FontFamily = FontFamily.Serif

/** Sans-serif family for body copy, controls and numeric readouts. */
val QuietBodySansFontFamily: FontFamily = FontFamily.SansSerif

/** The three ledger amount semantics; every kind carries an explicit label so colour is never the only cue. */
enum class LedgerAmountKind(
    val label: String,
    val sign: String,
) {
    Income(label = "收入", sign = "+"),
    Expense(label = "支出", sign = "-"),
    Transfer(label = "转账", sign = ""),
}

fun TextStyle.tabularNumbers(): TextStyle = copy(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)

@Immutable
data class DarkLedgerColors(
    val bg: Color = Color(0xFF1C1C1A),
    val bgDeep: Color = Color(0xFF141412),
    val surface: Color = Color(0xFF24231F),
    val surface2: Color = Color(0xFF2E2C27),
    val surface3: Color = Color(0xFF393630),
    val surfaceGlass: Color = Color(0xED24231F),
    val ink: Color = Color(0xFFF4EFE6),
    val ink2: Color = Color(0xFFCFC7BA),
    val muted: Color = Color(0xFFB3AA9B),
    /**
     * Low-emphasis metadata/helper text. Meets WCAG AA (>= 4.5:1) on [bg], [surface], [surface2]
     * and [surface3] in the warm dark palette.
     */
    val faint: Color = Color(0xFFADA495),
    val line: Color = Color(0x1AFFFFFF),
    val line2: Color = Color(0x2EFFFFFF),
    /** Terracotta primary action, selection and emphasis colour (warm clay). */
    val accent: Color = Color(0xFFE5926F),
    val accentStrong: Color = Color(0xFFE5926F),
    val accentSoft: Color = Color(0x24E5926F),
    val accentOn: Color = Color(0xFF1C1C1A),
    val accentText: Color = Color(0xFFE5926F),
    /** Danger red, reserved for destructive actions, validation errors and alerts. */
    val signal: Color = Color(0xFFFF8A78),
    val signalSoft: Color = Color(0x29FF8A78),
    /** Signal accent that stays readable as text on the tonal surfaces. */
    val signalText: Color = Color(0xFFFF8A78),
    /** Positive financial inflow / income semantic accent: sage green. */
    val green: Color = Color(0xFF9DB88F),
    /** Financial outflow / expense semantic accent: primary ink, never a danger colour. */
    val red: Color = Color(0xFFF4EFE6),
    /** Solid destructive fill for danger actions (red, never used for ordinary expense). */
    val redSolid: Color = Color(0xFFFF8A78),
    /** Warning amber, reserved for alert-level states. */
    val amber: Color = Color(0xFFE0B36A),
    val teal: Color = Color(0xFFE5926F),
    val violet: Color = Color(0xFFE5926F),
    val rose: Color = Color(0xFFFF8A78),
    /** Transfer between own accounts: muted slate/blue-gray. */
    val transfer: Color = Color(0xFF9CA8B8),
    val heroBg: Color = Color(0xFF24231F),
    /** Text color on the inverted [heroBg] / [ink] surfaces. */
    val inkOn: Color = Color(0xFF1C1C1A),
    /** Hero-panel text color kept for the existing hero surfaces. */
    val heroInk: Color = Color(0xFFF4EFE6),
    /** Secondary/helper text on the hero panel; always paired with [heroBg]. */
    val heroMuted: Color = Color(0xFFB3AA9B),
)

val LocalDarkLedgerColors = staticCompositionLocalOf { DarkLedgerColors() }

/**
 * Maps a ledger amount kind to its palette role: sage income, primary-ink expense, muted-slate
 * transfer. Danger red and warning amber stay independent of these amount roles.
 */
fun DarkLedgerColors.ledgerAmountColor(kind: LedgerAmountKind): Color =
    when (kind) {
        LedgerAmountKind.Income -> green
        LedgerAmountKind.Expense -> ink
        LedgerAmountKind.Transfer -> transfer
    }

/**
 * Explicit content colour for filled primary buttons: the paired on-accent ink while enabled and
 * body ink while disabled (never a low-contrast Material default).
 */
fun primaryButtonLabelColor(
    colors: DarkLedgerColors,
    enabled: Boolean,
): Color = if (enabled) colors.accentOn else colors.ink

/**
 * Warm Paper & Terracotta light palette: warm paper `#FAF9F5`, espresso ink, terracotta primary.
 * Income is sage green, expense is body ink and transfer is muted slate; red and amber stay
 * reserved for danger and warning states.
 */
fun lightLedgerColors(preset: UiStylePreset = UiStylePreset.IOS): DarkLedgerColors {
    resolveUnifiedTheme(preset)
    val bg = Color(0xFFFAF9F5)
    val bgDeep = Color(0xFFF1EFE8)
    val surface = Color(0xFFFFFFFF)
    val surface2 = Color(0xFFF3F1EA)
    val surface3 = Color(0xFFEAE6DB)
    val ink = Color(0xFF2A2520)
    val muted = Color(0xFF6A6055)
    val accent = Color(0xFFA24A2B)
    val accentSoft = accent.copy(alpha = 0.09f)
    val income = Color(0xFF4F6B4A)
    val expense = ink
    val warning = Color(0xFF855000)
    val destructive = Color(0xFFB4233C)
    val transfer = Color(0xFF58636F)
    val colors =
        DarkLedgerColors(
            bg = bg,
            bgDeep = bgDeep,
            surface = surface,
            surface2 = surface2,
            surface3 = surface3,
            surfaceGlass = surface.copy(alpha = 0.92f),
            ink = ink,
            ink2 = Color(0xFF5E544B),
            muted = muted,
            faint = Color(0xFF6E6459),
            line = ink.copy(alpha = 0.08f),
            line2 = ink.copy(alpha = 0.16f),
            accent = accent,
            accentStrong = accent,
            accentSoft = accentSoft,
            accentOn = Color(0xFFFFFFFF),
            accentText = accent,
            signal = destructive,
            signalSoft = destructive.copy(alpha = 0.10f),
            signalText = destructive,
            green = income,
            red = expense,
            redSolid = destructive,
            amber = warning,
            teal = accent,
            violet = accent,
            rose = destructive,
            transfer = transfer,
            heroBg = surface,
            inkOn = Color(0xFFFFFFFF),
            heroInk = ink,
            heroMuted = muted,
        )
    return colors.withReadableText()
}

/**
 * Warm Paper & Terracotta dark palette: warm charcoal `#1C1C1A`, cream ink and a light terracotta
 * primary. Income is sage green, expense is body ink and transfer is muted slate.
 */
fun darkLedgerColors(preset: UiStylePreset = UiStylePreset.IOS): DarkLedgerColors {
    resolveUnifiedTheme(preset)
    val bg = Color(0xFF1C1C1A)
    val bgDeep = Color(0xFF141412)
    val surface = Color(0xFF24231F)
    val surface2 = Color(0xFF2E2C27)
    val surface3 = Color(0xFF393630)
    val ink = Color(0xFFF4EFE6)
    val muted = Color(0xFFB3AA9B)
    val accent = Color(0xFFE5926F)
    val accentSoft = accent.copy(alpha = 0.14f)
    val income = Color(0xFF9DB88F)
    val expense = ink
    val warning = Color(0xFFE0B36A)
    val destructive = Color(0xFFFF8A78)
    val transfer = Color(0xFF9CA8B8)
    val colors =
        DarkLedgerColors(
            bg = bg,
            bgDeep = bgDeep,
            surface = surface,
            surface2 = surface2,
            surface3 = surface3,
            surfaceGlass = surface.copy(alpha = 0.88f),
            ink = ink,
            ink2 = Color(0xFFCFC7BA),
            muted = muted,
            faint = Color(0xFFADA495),
            line = Color(0xFFFFFFFF).copy(alpha = 0.10f),
            line2 = Color(0xFFFFFFFF).copy(alpha = 0.18f),
            accent = accent,
            accentStrong = accent,
            accentSoft = accentSoft,
            accentOn = bg,
            accentText = accent,
            signal = destructive,
            signalSoft = destructive.copy(alpha = 0.16f),
            signalText = destructive,
            green = income,
            red = expense,
            redSolid = destructive,
            amber = warning,
            teal = accent,
            violet = accent,
            rose = destructive,
            transfer = transfer,
            heroBg = surface,
            inkOn = bg,
            heroInk = ink,
            heroMuted = muted,
        )
    return colors.withReadableText()
}

private fun unifiedLedgerColors(darkTheme: Boolean): DarkLedgerColors = if (darkTheme) darkLedgerColors() else lightLedgerColors()

/**
 * Bridges the Warm Paper & Terracotta palette into the Mochi component color scheme so Mochi
 * controls share the same semantic tones as [DarkLedgerColors]: terracotta primary, transfer
 * secondary, amber tertiary and danger-red errors.
 */
internal fun unifiedMochiColorScheme(darkTheme: Boolean): MochiColorScheme {
    val colors = unifiedLedgerColors(darkTheme)
    return iosColorScheme(darkTheme, false).copy(
        primary = colors.accent,
        onPrimary = colors.accentOn,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.accentText,
        secondary = colors.transfer,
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

/** Legacy name kept for existing tests and call sites; same warm palette bridge as [unifiedMochiColorScheme]. */
internal fun midnightMochiColorScheme(darkTheme: Boolean): MochiColorScheme = unifiedMochiColorScheme(darkTheme)

/** Material-independent typography tokens usable from modules without a direct Material 3 dependency. */
@Immutable
data class DarkLedgerTextStyles(
    /** Key display title: localised system serif with graceful glyph fallback. */
    val displaySmall: TextStyle =
        TextStyle(
            fontSize = 32.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietDisplaySerifFontFamily,
            fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
        ),
    val headlineMedium: TextStyle =
        TextStyle(
            fontSize = 24.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietDisplaySerifFontFamily,
            fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
        ),
    val headlineSmall: TextStyle =
        TextStyle(
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietDisplaySerifFontFamily,
            fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
        ),
    val titleLarge: TextStyle =
        TextStyle(
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietBodySansFontFamily,
        ),
    val titleMedium: TextStyle =
        TextStyle(
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = QuietBodySansFontFamily,
        ),
    val titleSmall: TextStyle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietBodySansFontFamily,
        ),
    val bodyLarge: TextStyle =
        TextStyle(
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = QuietBodySansFontFamily,
        ),
    val bodyMedium: TextStyle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = QuietBodySansFontFamily,
        ),
    val bodySmall: TextStyle =
        TextStyle(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal,
            fontFamily = QuietBodySansFontFamily,
        ),
    val labelLarge: TextStyle =
        TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietBodySansFontFamily,
        ),
    val labelMedium: TextStyle =
        TextStyle(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = QuietBodySansFontFamily,
        ),
    val labelSmall: TextStyle =
        TextStyle(
            fontSize = 10.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = QuietBodySansFontFamily,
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
        secondary = colors.transfer,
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
        secondary = colors.transfer,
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
            ?: remember(darkTheme, unifiedPreset) { unifiedLedgerColors(darkTheme) }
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
 * Bridges the active Mochi theme's typography into Quiet Ledger's own [DarkLedgerTextStyles]. The
 * default tokens adopt Mochi metrics: key display/headline styles keep the localised system serif,
 * body/title/label roles stay sans-serif and amount-bearing roles keep tabular numerals.
 * Caller-supplied custom styles keep their metrics and only inherit the active Mochi font family.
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
            display: Boolean = false,
        ): TextStyle {
            val fallbackFamily = if (display) QuietDisplaySerifFontFamily else base.fontFamily
            val fontFamily = mochiStyle.fontFamily ?: fallbackFamily
            val merged = if (useMochiMetrics) mochiStyle.copy(fontFamily = fontFamily) else base.copy(fontFamily = fontFamily)
            return if (tabular) merged.tabularNumbers() else merged
        }
        DarkLedgerTextStyles(
            displaySmall = adopt(textStyles.displaySmall, mochiText.displaySmall, tabular = true, display = true),
            headlineMedium = adopt(textStyles.headlineMedium, mochiText.headlineMedium, tabular = true, display = true),
            headlineSmall = adopt(textStyles.headlineSmall, mochiText.headlineSmall, tabular = true, display = true),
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
