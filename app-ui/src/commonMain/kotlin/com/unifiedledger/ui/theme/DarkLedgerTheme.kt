package com.unifiedledger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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
    val faint: Color = Color(0xFF8A938A),
    val line: Color = Color(0x17F1EFE8),
    val line2: Color = Color(0x2BF1EFE8),
    val accent: Color = Color(0xFF8EA5FF),
    val accentStrong: Color = Color(0xFF7D95FF),
    val accentSoft: Color = Color(0x267D95FF),
    val accentOn: Color = Color(0xFF0C1230),
    val accentText: Color = Color(0xFFB4C2FF),
    val signal: Color = Color(0xFFFF7C63),
    val signalSoft: Color = Color(0x26FF7C63),
    val green: Color = Color(0xFF58C497),
    val red: Color = Color(0xFFFF7C6D),
    val amber: Color = Color(0xFFD9AD65),
    val teal: Color = Color(0xFF62B9A8),
    val violet: Color = Color(0xFFB2A0E5),
    val rose: Color = Color(0xFFE58A9F),
    val heroBg: Color = Color(0xFF1E2220),
    val heroInk: Color = Color(0xFFF6F3EA),
)

val LocalDarkLedgerColors = staticCompositionLocalOf { DarkLedgerColors() }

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
}

@Composable
fun DarkLedgerTheme(
    colors: DarkLedgerColors = DarkLedgerColors(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalDarkLedgerColors provides colors) {
        MaterialTheme(
            colorScheme = darkLedgerColorScheme(colors),
            content = content,
        )
    }
}
