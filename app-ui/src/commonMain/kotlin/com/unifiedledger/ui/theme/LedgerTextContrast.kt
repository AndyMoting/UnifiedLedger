package com.unifiedledger.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * Keeps the Option C Midnight Glass semantic tokens intact when they already meet WCAG AA and
 * moves only low-contrast text roles toward the scheme's body ink on tonal surfaces.
 */
internal fun DarkLedgerColors.withReadableText(): DarkLedgerColors {
    val surfaces = listOf(bg, surface, surface2, surface3)
    val mutedText = readableInk(muted, ink, surfaces)
    return copy(
        ink2 = readableInk(ink2, ink, surfaces),
        muted = mutedText,
        heroMuted = mutedText,
        faint = readableInk(faint, ink, surfaces),
        green = readableInk(green, ink, surfaces),
        red = readableInk(red, ink, surfaces),
        amber = readableInk(amber, ink, surfaces),
        accentText = readableInk(accentText, ink, surfaces + surfaces.map { accentSoft.compositeOver(it) }),
        signalText = readableInk(signalText, ink, surfaces + surfaces.map { signalSoft.compositeOver(it) }),
    )
}

internal fun readableInk(
    preferred: Color,
    fallback: Color,
    backgrounds: List<Color>,
): Color {
    val luminances = backgrounds.map { it.luminance() }
    for (step in 0 until 20) {
        val candidate = lerp(preferred, fallback, step / 20f)
        val light = candidate.luminance()
        if (luminances.all { (maxOf(light, it) + 0.05f) >= 4.52f * (minOf(light, it) + 0.05f) }) {
            return candidate
        }
    }
    return fallback
}
