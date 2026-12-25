package com.unifiedledger.ui

import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.presentationCurrencyDisplayPrecision

/**
 * Exact minor-unit display formatting without binary floating point. `Long.MIN_VALUE` is rendered
 * from its own decimal text so the true minimum keeps its exact `...08` last digit instead of
 * overflowing through negation. The result carries no currency code; callers append it through
 * the unified `金额 + 空格 + 币种代码` shape.
 */
internal fun formatMinorUnits(
    minorUnits: Long,
    precision: Int,
): String {
    require(precision in 0..18) { "currency precision must be in 0..18" }
    val text = minorUnits.toString()
    val negative = text.startsWith("-")
    val magnitude = if (negative) text.substring(1) else text
    val sign = if (negative) "-" else ""
    if (precision == 0) return sign + magnitude
    val padded = magnitude.padStart(precision + 1, '0')
    val cut = padded.length - precision
    val whole = padded.substring(0, cut)
    val fraction = padded.substring(cut)
    return sign + whole + "." + fraction
}

/**
 * Formats minor units parsed at [rawPrecision] using the currency's conventional display precision
 * when that precision is higher, padding exact fractional zeros without multiplying or rounding.
 * When [rawPrecision] is already at or above the display precision the raw precision is kept so a
 * value is never silently rounded. Unknown currency codes fall back to [rawPrecision].
 */
internal fun formatSourceMinorUnits(
    minorUnits: Long,
    rawPrecision: Int,
    currencyCode: String,
): String {
    require(rawPrecision in 0..18) { "currency precision must be in 0..18" }
    val displayPrecision = presentationCurrencyDisplayPrecision(currencyCode) ?: rawPrecision
    val effectivePrecision = if (displayPrecision > rawPrecision) displayPrecision else rawPrecision
    if (effectivePrecision == rawPrecision) return formatMinorUnits(minorUnits, rawPrecision)
    val rawText = formatMinorUnits(minorUnits, rawPrecision)
    val extraZeros = "0".repeat(effectivePrecision - rawPrecision)
    return if (rawPrecision == 0) "$rawText.$extraZeros" else rawText + extraZeros
}

/** The typed account-flow failure copy — one reason per line, never a zero and never an empty account. */
internal fun accountFlowFailureText(failure: P806SnapshotFailure): String = p806SnapshotFailureUserText(failure, CPresentationSurface.ACCOUNT_FLOW)
