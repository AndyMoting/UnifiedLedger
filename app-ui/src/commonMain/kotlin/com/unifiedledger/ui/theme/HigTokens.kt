package com.unifiedledger.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.glass.HigGlassLevel

/**
 * The HIG adapter (spec §4–§7; D-374 决定 1): every role reads its spec cell for [dark], and the legacy
 * sixteen are mapped onto the HIG role with the same meaning so a reskinned screen keeps rendering
 * through the one token layer [LocalUiTokens] exposes. [level] carries the user's glass level into the
 * tokens.
 *
 * The amount colours are part of this decision, never of a state: 支出 uses the neutral `label`,
 * 收入 uses `positiveInk` (§4.2 金额配色). Nothing here reads or changes an amount.
 */
fun higTokens(
    dark: Boolean,
    level: HigGlassLevel = HigGlassLevel.Default,
): UiTokens {
    val label = themed(dark, Color(0xFF000000), Color(0xFFFFFFFF))
    val label2 = themed(dark, ink(0xFF3C3C43, 0.78f), ink(0xFFEBEBF5, 0.78f))
    val label3 = themed(dark, ink(0xFF3C3C43, 0.30f), ink(0xFFEBEBF5, 0.30f))
    val label4 = themed(dark, ink(0xFF3C3C43, 0.18f), ink(0xFFEBEBF5, 0.18f))
    val grouped = themed(dark, Color(0xFFF2F2F7), Color(0xFF000000))
    val grouped2 = themed(dark, Color(0xFFFFFFFF), Color(0xFF1C1C1E))
    val grouped3 = themed(dark, Color(0xFFF2F2F7), Color(0xFF2C2C2E))
    val separatorOpaque = themed(dark, Color(0xFFC6C6C8), Color(0xFF38383A))
    val separator = themed(dark, ink(0xFF3C3C43, 0.29f), ink(0xFF545458, 0.65f))
    val tint = themed(dark, Color(0xFF0088FF), Color(0xFF0091FF))
    val tintInk = themed(dark, Color(0xFF0060C0), Color(0xFF4DA3FF))
    val positiveInk = themed(dark, Color(0xFF2E7D32), Color(0xFF30D158))
    val slots = if (dark) HIG_DARK_CATEGORY_SLOTS else HIG_LIGHT_CATEGORY_SLOTS
    return UiTokens(
        page = grouped,
        card = grouped2,
        cardRadius = 16.dp,
        dock = grouped,
        dockRadius = 31.dp,
        stroke = separatorOpaque,
        divider = separator,
        onSurface = label,
        onSurfaceVariant = label2,
        disabledFaint = label3,
        accent = tintInk,
        accentSelectedBackground = tint.copy(alpha = 0.12f),
        expense = label,
        income = positiveInk,
        categoryTints = slots,
        categoryGlyph = label,
        bgPrimary = themed(dark, Color(0xFFFFFFFF), Color(0xFF000000)),
        bgSecondary = themed(dark, Color(0xFFF2F2F7), Color(0xFF1C1C1E)),
        bgTertiary = themed(dark, Color(0xFFFFFFFF), Color(0xFF2C2C2E)),
        grouped = grouped,
        grouped2 = grouped2,
        grouped3 = grouped3,
        label = label,
        label2 = label2,
        label3 = label3,
        label4 = label4,
        separator = separator,
        separatorOpaque = separatorOpaque,
        fill1 = themed(dark, ink(0xFF787880, 0.20f), ink(0xFF787880, 0.36f)),
        fill2 = themed(dark, ink(0xFF787880, 0.16f), ink(0xFF787880, 0.32f)),
        fill3 = themed(dark, ink(0xFF767680, 0.12f), ink(0xFF767680, 0.24f)),
        fill4 = themed(dark, ink(0xFF747480, 0.08f), ink(0xFF747480, 0.18f)),
        tint = tint,
        tintInk = tintInk,
        tintFill = themed(dark, Color(0xFF0070E0), Color(0xFF0A6BE0)),
        tintShadow = themed(dark, ink(0xFF0088FF, 0.35f), ink(0xFF0091FF, 0.40f)),
        positive = themed(dark, Color(0xFF34C759), Color(0xFF30D158)),
        positiveInk = positiveInk,
        negative = themed(dark, Color(0xFFFF383C), Color(0xFFFF4245)),
        negativeInk = themed(dark, Color(0xFFB71C1C), Color(0xFFFF7A7D)),
        warningInk = themed(dark, Color(0xFF9A5B00), Color(0xFFFFCF99)),
        badgeBg = themed(dark, Color(0xFFB3261E), Color(0xFFD32F2F)),
        categorySlots = slots,
        chartSeries = slots,
        glassLevel = level,
        type = HigType.scale,
        dark = dark,
    )
}

/**
 * The HIG Material3 scheme the theme wrapper applies (spec §3.2). Only the roles the shell's existing
 * Material3 components consume are remapped; the `error` family keeps its untouched M3 semantics for
 * the same reason the P8 remap does — the expense/income tokens are presentation values, never the
 * failure color.
 *
 * M3's `primary` carries two duties at once: it is the filled-button base AND the content colour of
 * `TextButton`/`OutlinedButton`/inline links. It therefore takes the readability role — `tintInk`,
 * the §4.2 readability column — with the page base as its ink:
 * - light `#0060C0` with white: ≈ 6.11:1 as a fill, ≈ 6.11:1 as text on white, ≈ 5.48:1 on #F2F2F7;
 * - dark `#4DA3FF` with black: ≈ 8.00:1 as a fill, ≈ 6.49:1 as text on #1C1C1E, ≈ 8.00:1 on #000000.
 * (Contrast = WCAG 2.x ratio over sRGB relative luminance; every cell above was recomputed.)
 *
 * §9.13's filled button is `tintFill` with white content, but that pair is the COMPONENT's painted
 * role: until `HigButton` lands (S2) an M3 button keeps this readability-first pair, because a base
 * that only suits the fill would darken the text-button content instead.
 */
internal fun higColorScheme(
    tokens: UiTokens,
    dark: Boolean,
): ColorScheme =
    if (dark) {
        darkColorScheme(
            // Readability-first pair (see the KDoc above): the §4.2 ink with the page base as content.
            primary = tokens.tintInk,
            onPrimary = tokens.bgPrimary,
            primaryContainer = tokens.fill1,
            onPrimaryContainer = tokens.tintInk,
            background = tokens.grouped,
            onBackground = tokens.label,
            surface = tokens.grouped2,
            onSurface = tokens.label,
            onSurfaceVariant = tokens.label2,
            outline = tokens.separatorOpaque,
            outlineVariant = tokens.separator,
            secondaryContainer = tokens.fill2,
            onSecondaryContainer = tokens.label,
        )
    } else {
        lightColorScheme(
            primary = tokens.tintInk,
            onPrimary = tokens.bgPrimary,
            primaryContainer = tokens.fill1,
            onPrimaryContainer = tokens.tintInk,
            background = tokens.grouped,
            onBackground = tokens.label,
            surface = tokens.grouped2,
            onSurface = tokens.label,
            onSurfaceVariant = tokens.label2,
            outline = tokens.separatorOpaque,
            outlineVariant = tokens.separator,
            secondaryContainer = tokens.fill2,
            onSecondaryContainer = tokens.label,
        )
    }

/** One §4 cell: [light] in the light appearance, [darkValue] in the dark one. */
private fun themed(
    dark: Boolean,
    light: Color,
    darkValue: Color,
): Color = if (dark) darkValue else light

/** One §4 translucent cell: the same ARGB base at the cell's own alpha. */
private fun ink(
    argb: Long,
    alpha: Float,
): Color = Color(argb).copy(alpha = alpha)

/** §4.3 的八槽色板的浅色列，槽 1–8 按表序. */
private val HIG_LIGHT_CATEGORY_SLOTS: List<Color> =
    listOf(
        Color(0xFF0088FF),
        Color(0xFFFF8D28),
        Color(0xFFCB30E0),
        Color(0xFFFF2D55),
        Color(0xFF00C3D0),
        Color(0xFF6155F5),
        Color(0xFFAC7F5E),
        Color(0xFF8E8E93),
    )

/** §4.3 的八槽色板的深色列，槽 1–8 按表序. */
private val HIG_DARK_CATEGORY_SLOTS: List<Color> =
    listOf(
        Color(0xFF0091FF),
        Color(0xFFFF9230),
        Color(0xFFDB34F2),
        Color(0xFFFF375F),
        Color(0xFF00D2E0),
        Color(0xFF6D7CFF),
        Color(0xFFB78A66),
        Color(0xFF8E8E93),
    )
