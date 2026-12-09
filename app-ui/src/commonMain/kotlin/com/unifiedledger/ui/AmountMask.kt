package com.unifiedledger.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * D-S2-8 (spec §3.6; `D-369` display contract): whether the amounts on screen render through
 * [maskAmountText]. Masking is a DISPLAY mechanism only — it never changes a stored amount, an
 * export, a log line or the semantics tree's amount text, and the un-masked projection stays the
 * authority everywhere else.
 *
 * The platform root provides the value from the [AppearancePreferences] port, so a settings write is
 * a snapshot write and every reader recomposes. The default `false` keeps the desktop root and every
 * test on the unmasked output.
 *
 * Adopting the local is the SCREENS' work (S3/S4 adopt it where they render an amount, S5 sweeps for
 * un-masked amount renders); this slice ships the mechanism and the provider wiring only (D-S2-8).
 */
val LocalAmountMask = staticCompositionLocalOf { false }

/**
 * The stand-in for one masked numeric run. Four bullets, matching the §9.4/§10.7 mask shape: the
 * amount's magnitude is not disclosed, while the sign, the parentheses and the currency code — the
 * information the display contract requires to stay legible — are preserved verbatim.
 */
internal const val HIG_AMOUNT_MASK_TOKEN: String = "\u2022\u2022\u2022\u2022"

/**
 * Masks the numeric runs of one already-formatted display string (D-S2-8). Pure, so the mechanism is
 * asserted without a composition and the same input always yields the same output.
 *
 * A NUMERIC RUN is a maximal span that starts at an ASCII digit and continues while each next
 * character is either an ASCII digit or a `,`/`.` that is itself followed by a digit — so the
 * grouping separators and the decimal point dissolve into the one masked token (`1,234.56` →
 * `••••`) together with their digits. Everything else is copied through untouched: the sign
 * (`−`/`-`/`+`), the wrapping parentheses, the currency code and any other text keep their position,
 * and an input that carries no digit comes back byte-identical.
 */
fun maskAmountText(display: String): String {
    if (display.isEmpty()) return display
    val masked = StringBuilder(display.length)
    var index = 0
    while (index < display.length) {
        val character = display[index]
        if (!character.isAsciiDigit()) {
            masked.append(character)
            index++
            continue
        }
        var end = index + 1
        while (end < display.length) {
            val next = display[end]
            val separatorBetweenDigits =
                (next == ',' || next == '.') && end + 1 < display.length && display[end + 1].isAsciiDigit()
            if (next.isAsciiDigit() || separatorBetweenDigits) end++ else break
        }
        masked.append(HIG_AMOUNT_MASK_TOKEN)
        index = end
    }
    return masked.toString()
}

/** ASCII digits only: a full-width or Arabic-Indic digit is not the display contract's number shape. */
private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
