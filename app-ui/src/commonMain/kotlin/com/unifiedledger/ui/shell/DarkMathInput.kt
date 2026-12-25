package com.unifiedledger.ui.shell

/** Maximum normalized expression length accepted from hardware keyboards and paste. */
internal const val DARK_MATH_INPUT_MAX_LENGTH: Int = 64

/**
 * Normalizes raw math input (hardware keyboard, IME or paste) into the ASCII expression grammar
 * shared by [DarkExpressionDraft] and the evaluator.
 *
 * Operators and brackets typed with unicode math symbols are folded to their ASCII form, visual
 * grouping spaces and thousands separators are dropped, and anything outside the expression
 * alphabet is rejected with `null`. An over-long result is rejected as a whole so an invalid
 * paste can never partially overwrite the draft.
 */
internal fun normalizeMathInput(
    raw: String,
    maxLength: Int = DARK_MATH_INPUT_MAX_LENGTH,
): String? {
    if (maxLength < 0) return null
    val output = StringBuilder(minOf(raw.length, maxLength))
    for (character in raw) {
        when (character) {
            '×', 'x', 'X' -> output.append('*')
            '÷' -> output.append('/')
            '−', '–' -> output.append('-')
            '（' -> output.append('(')
            '）' -> output.append(')')
            ' ', '\t', '\r', '\n', '\u00A0', '\u3000', ',', '，' -> Unit
            in '0'..'9', '.', '+', '-', '*', '/', '(', ')' -> output.append(character)
            else -> return null
        }
        if (output.length > maxLength) return null
    }
    return output.toString()
}

/** A normalized expression plus the caret position that follows an applied edit. */
internal data class DarkMathEdit(
    val text: String,
    val cursor: Int,
)

/**
 * Replaces the [selectionStart]..[selectionEnd] range of [current] with [replacement]. The
 * replacement is normalized first; invalid characters, an over-long replacement or an over-long
 * result leave the caller's expression untouched by returning `null`. Selection bounds are
 * clamped into [current] and may arrive in either order.
 */
internal fun applyMathSelectionEdit(
    current: String,
    selectionStart: Int,
    selectionEnd: Int,
    replacement: String,
    maxLength: Int = DARK_MATH_INPUT_MAX_LENGTH,
): DarkMathEdit? {
    if (maxLength < 0) return null
    val start = minOf(selectionStart, selectionEnd).coerceIn(0, current.length)
    val end = maxOf(selectionStart, selectionEnd).coerceIn(0, current.length)
    val normalizedReplacement = normalizeMathInput(replacement, maxLength) ?: return null
    val updated = current.substring(0, start) + normalizedReplacement + current.substring(end)
    if (updated.length > maxLength) return null
    return DarkMathEdit(text = updated, cursor = start + normalizedReplacement.length)
}

/**
 * Maps a caret index inside raw (possibly unicode or spaced) input to the same caret index after
 * [normalizeMathInput] + display symbol folding. Used to keep the caret stable on hardware input
 * while the unicode normalization is applied. Invalid raw prefixes fall back to the clamped index.
 */
internal fun normalizedMathCursorIndex(
    raw: String,
    index: Int,
): Int {
    val clamped = index.coerceIn(0, raw.length)
    val normalized = normalizeMathInput(raw.substring(0, clamped), Int.MAX_VALUE) ?: return clamped
    return normalized.length
}
