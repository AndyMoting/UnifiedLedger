package com.unifiedledger.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.HIG_AMOUNT_MASK_TOKEN
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

/**
 * The display placeholder rendered instead of any amount while privacy mode is on. Reuses the
 * shared four-bullet token so a masked [QuietAmountText] is byte-identical to every other masked
 * amount surface.
 */
internal const val QUIET_AMOUNT_MASK_PLACEHOLDER: String = HIG_AMOUNT_MASK_TOKEN

/** Duration of the integer rolling transition, in milliseconds. */
internal const val QUIET_AMOUNT_ROLL_DURATION_MILLIS: Int = 420

/** Opacity of the softened fractional digits relative to the integer part. */
internal const val QUIET_AMOUNT_DECIMAL_ALPHA: Float = 0.78f

/**
 * Stable identity of one rolling amount surface. Amounts roll only while the ledger, restore
 * generation, logical object (account/card/row) and currency (code + precision) stay the same; any
 * change snaps to the target. Reporting month is carried in [objectKey] where relevant.
 */
@Immutable
internal data class QuietAmountKey(
    val ledgerId: String = "",
    val objectKey: String = "",
    val currencyCode: String = "",
    val currencyPrecision: Int = 0,
    val ledgerGenerationKey: Int = 0,
)

/**
 * Pure, exact minor-unit display decomposition. All money arithmetic stays in [Long] / [ULong];
 * no binary floating point enters this function, so a settled value can never drift.
 */
internal data class QuietAmountParts(
    val sign: String,
    val symbol: String,
    val integerPart: String,
    val decimalPart: String,
)

/**
 * Splits an exact minor-unit [Long] into sign, currency symbol, thousands-grouped integer digits
 * and a decimal suffix. [Long.MIN_VALUE] is handled by converting its magnitude through unsigned
 * arithmetic (`-(value + 1)` then `+ 1`) instead of calling `abs`, which would overflow.
 */
internal fun splitQuietAmount(
    minorUnits: Long,
    precision: Int,
    currencyCode: String = "CNY",
    signed: Boolean = false,
    showSymbol: Boolean = true,
): QuietAmountParts {
    val effectivePrecision = precision.coerceIn(0, MAX_QUIET_AMOUNT_PRECISION)
    val scale = quietPow10(effectivePrecision)
    val magnitude = quietLongMagnitude(minorUnits)
    val integerValue = magnitude / scale
    val fractionValue = magnitude % scale

    val sign =
        when {
            minorUnits < 0L -> "-"
            signed && minorUnits > 0L -> "+"
            else -> ""
        }
    val symbol = if (showSymbol) quietCurrencySymbol(currencyCode) else ""
    val integerPart = quietGroupThousands(integerValue.toString())
    val decimalPart =
        if (effectivePrecision == 0) {
            ""
        } else {
            "." + fractionValue.toString().padStart(effectivePrecision, '0')
        }
    return QuietAmountParts(
        sign = sign,
        symbol = symbol,
        integerPart = integerPart,
        decimalPart = decimalPart,
    )
}

/** The masked display text; carries no digits and never depends on the underlying amount. */
internal fun quietMaskedAmountText(): String = QUIET_AMOUNT_MASK_PLACEHOLDER

/**
 * Currency symbol mapping for the quiet amount display. Unknown codes keep their ISO code with a
 * trailing space so `AUD 12.00` stays readable; blank codes disappear.
 */
internal fun quietCurrencySymbol(currencyCode: String): String =
    when (currencyCode.uppercase()) {
        "CNY" -> "¥"
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "JPY" -> "¥"
        "HKD" -> "HK$"
        "" -> ""
        else -> "$currencyCode "
    }

/**
 * Integer interpolation between two exact minor-unit values driven by a visual `0f..1f` progress.
 * Money is only ever stored or computed as [Long] minor units; the [Float] progress is quantized
 * to thousandths before touching the money value and is never used to store an amount. The settled
 * `progress >= 1f` value is returned verbatim so the final rendered amount is always exact.
 */
internal fun quietInterpolateMinorUnits(
    from: Long,
    to: Long,
    progress: Float,
): Long {
    if (progress >= 1f || from == to) return to
    if (!(progress > 0f)) return from
    val steps = QUIET_AMOUNT_ROLL_STEPS
    val step = (progress * steps).toInt().coerceIn(1, steps - 1).toULong()
    val stepsU = steps.toULong()
    val increasing = to > from
    val distance =
        if (increasing) {
            quietUnsignedDistance(from, to)
        } else {
            quietUnsignedDistance(to, from)
        }
    val travelled = (distance / stepsU) * step + ((distance % stepsU) * step) / stepsU
    val result = if (increasing) from.toULong() + travelled else from.toULong() - travelled
    return result.toLong()
}

/**
 * Immutable rolling state for one amount surface. Money lives only in exact [Long] minor units;
 * [progress] is the visual `0f..1f` interpolation weight. A null [key] means the state was wiped.
 */
@Immutable
internal data class QuietAmountRollState(
    val key: QuietAmountKey? = null,
    val fromMinor: Long = 0L,
    val toMinor: Long = 0L,
    val progress: Float = 1f,
) {
    val isRolling: Boolean get() = key != null && progress < 1f && fromMinor != toMinor

    /** Exact minor units currently visible; null while wiped by privacy mode. */
    fun visibleMinor(): Long? {
        if (key == null) return null
        return if (isRolling) quietInterpolateMinorUnits(fromMinor, toMinor, progress) else toMinor
    }

    /** Test/state helper: advances the visual progress without ever touching the money endpoints. */
    fun withProgress(value: Float): QuietAmountRollState {
        if (!isRolling) return this
        val safe =
            if (value > 1f) {
                1f
            } else if (value > 0f) {
                value
            } else {
                0f
            }
        return copy(progress = safe)
    }

    /**
     * Advances the state after the surface observed [minorUnits] for [key].
     *
     * - `hidden` wipes all digits immediately (privacy mode).
     * - First load, a different ledger/object/currency, `animate == false`, reduced motion or a
     *   return from privacy all snap straight to [minorUnits] (never rolling from zero).
     * - A same-object value change starts from the currently displayed minor-unit value
     *   ([currentlyDisplayed] lets the caller pass the live visual value of an in-flight roll).
     */
    fun updated(
        key: QuietAmountKey,
        minorUnits: Long,
        animate: Boolean,
        reducedMotion: Boolean = false,
        hidden: Boolean = false,
        currentlyDisplayed: Long? = null,
    ): QuietAmountRollState {
        if (hidden) return WIPED
        if (this.key == null || this.key != key || !animate || reducedMotion) {
            return settled(key, minorUnits)
        }
        if (minorUnits == toMinor && !isRolling) return this
        val current = currentlyDisplayed ?: visibleMinor() ?: toMinor
        if (current == minorUnits) return settled(key, minorUnits)
        return rolling(key = key, fromMinor = current, toMinor = minorUnits)
    }

    companion object {
        /** State with no key and no digits: privacy mode wipes the roll immediately to this. */
        val WIPED = QuietAmountRollState(key = null, fromMinor = 0L, toMinor = 0L, progress = 1f)

        fun settled(
            key: QuietAmountKey,
            minorUnits: Long,
        ): QuietAmountRollState = QuietAmountRollState(key = key, fromMinor = minorUnits, toMinor = minorUnits, progress = 1f)

        fun rolling(
            key: QuietAmountKey,
            fromMinor: Long,
            toMinor: Long,
        ): QuietAmountRollState =
            QuietAmountRollState(
                key = key,
                fromMinor = fromMinor,
                toMinor = toMinor,
                progress = if (fromMinor == toMinor) 1f else 0f,
            )
    }
}

/**
 * Pure display text for a roll state: masked surfaces (or a wiped state) return only the four
 * bullets, so an in-flight roll can never leak an old digit once privacy mode turns on.
 */
internal fun quietRolledAmountText(
    state: QuietAmountRollState,
    masked: Boolean,
    precision: Int,
    currencyCode: String = "CNY",
    signed: Boolean = false,
    showSymbol: Boolean = true,
): String {
    if (masked) return QUIET_AMOUNT_MASK_PLACEHOLDER
    val minorUnits = state.visibleMinor() ?: return QUIET_AMOUNT_MASK_PLACEHOLDER
    val parts = splitQuietAmount(minorUnits, precision, currencyCode, signed, showSymbol)
    return parts.sign + parts.symbol + parts.integerPart + parts.decimalPart
}

/**
 * Renders an exact [Long] minor-unit amount with tabular numerals, a smaller softened decimal
 * suffix and one coherent [AnnotatedString] so screen readers announce a single monetary string.
 *
 * When [masked] is true (defaulting to [LocalAmountMask]) only [QUIET_AMOUNT_MASK_PLACEHOLDER] is
 * rendered: composition leaves the rolling branch entirely, so an in-flight animation and its
 * digits disappear at once. When [animate] is true the displayed integer part rolls over
 * [QUIET_AMOUNT_ROLL_DURATION_MILLIS] only while [ledgerId] + [ledgerGenerationKey] + [objectKey] +
 * [currencyCode] + [precision] stay stable and the value changes; first load, ledger replacement or
 * restore, account/object or currency switches, unmasking and reduced motion snap straight to the
 * exact final value.
 */
@Composable
internal fun QuietAmountText(
    minorUnits: Long,
    modifier: Modifier = Modifier,
    precision: Int = 2,
    currencyCode: String = "CNY",
    signed: Boolean = false,
    showSymbol: Boolean = true,
    masked: Boolean = LocalAmountMask.current,
    animate: Boolean = false,
    integerFontSize: TextUnit = 28.sp,
    decimalFontSize: TextUnit = integerFontSize * 0.70f,
    color: Color = DarkLedgerTheme.colors.ink,
    decimalColor: Color = color.copy(alpha = QUIET_AMOUNT_DECIMAL_ALPHA),
    fontWeight: FontWeight = FontWeight.SemiBold,
    ledgerId: String = "",
    objectKey: String = "",
    ledgerGenerationKey: Int = 0,
    reducedMotion: Boolean = false,
) {
    if (masked) {
        // Privacy takes the placeholder branch before any roll state is remembered, so stale
        // digits and their accessibility semantics are dropped immediately, mid-animation included.
        Text(
            text = QUIET_AMOUNT_MASK_PLACEHOLDER,
            modifier = modifier,
            color = color,
            fontSize = integerFontSize,
            fontWeight = fontWeight,
            maxLines = 1,
        )
        return
    }

    val effectiveReducedMotion = reducedMotion || LocalFeedbackPolicy.current.reducedMotionActive
    val identity =
        QuietAmountKey(
            ledgerId = ledgerId,
            objectKey = objectKey,
            currencyCode = currencyCode,
            currencyPrecision = precision,
            ledgerGenerationKey = ledgerGenerationKey,
        )
    var roll by remember { mutableStateOf(QuietAmountRollState.settled(identity, minorUnits)) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(identity, minorUnits, animate, effectiveReducedMotion) {
        val displayedNow =
            if (roll.key == identity && roll.isRolling) {
                quietInterpolateMinorUnits(roll.fromMinor, roll.toMinor, progress.value)
            } else {
                roll.visibleMinor()
            }
        val next =
            roll.updated(
                key = identity,
                minorUnits = minorUnits,
                animate = animate,
                reducedMotion = effectiveReducedMotion,
                currentlyDisplayed = displayedNow,
            )
        if (!next.isRolling) {
            roll = next
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        roll = next
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec =
                tween(
                    durationMillis = QUIET_AMOUNT_ROLL_DURATION_MILLIS,
                    easing = FastOutSlowInEasing,
                ),
        )
        roll = QuietAmountRollState.settled(identity, next.toMinor)
    }

    val displayedMinor =
        when {
            !animate || effectiveReducedMotion -> minorUnits
            roll.key != identity -> minorUnits
            roll.isRolling -> quietInterpolateMinorUnits(roll.fromMinor, roll.toMinor, progress.value)
            else -> roll.toMinor
        }
    val parts =
        splitQuietAmount(
            minorUnits = displayedMinor,
            precision = precision,
            currencyCode = currencyCode,
            signed = signed,
            showSymbol = showSymbol,
        )
    val formatted =
        buildAnnotatedString {
            val integerStyle =
                SpanStyle(
                    fontSize = integerFontSize,
                    fontWeight = fontWeight,
                    color = color,
                    fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
                )
            val decimalStyle =
                SpanStyle(
                    fontSize = decimalFontSize,
                    fontWeight = fontWeight,
                    color = decimalColor,
                    fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
                )
            withStyle(integerStyle) {
                append(parts.sign)
                append(parts.symbol)
                append(parts.integerPart)
            }
            if (parts.decimalPart.isNotEmpty()) {
                withStyle(decimalStyle) {
                    append(parts.decimalPart)
                }
            }
        }
    Text(
        text = formatted,
        modifier = modifier,
        style =
            TextStyle(
                color = color,
                fontSize = integerFontSize,
                fontWeight = fontWeight,
                fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
            ),
        // Long values and large font scales wrap instead of drawing past their bounds or losing
        // digits to an ellipsis; the wallet card also fits the type size to its available width.
        maxLines = Int.MAX_VALUE,
        softWrap = true,
        overflow = TextOverflow.Clip,
    )
}

private const val MAX_QUIET_AMOUNT_PRECISION = 18
private const val QUIET_AMOUNT_ROLL_STEPS = 1000

private fun quietPow10(exponent: Int): ULong {
    var result = 1UL
    repeat(exponent) { result *= 10UL }
    return result
}

private fun quietLongMagnitude(value: Long): ULong = if (value < 0L) (-(value + 1L)).toULong() + 1UL else value.toULong()

private fun quietGroupThousands(digits: String): String {
    if (digits.length <= 3) return digits
    val firstGroup = digits.length % 3
    val grouped = StringBuilder(digits.length + digits.length / 3)
    var index = 0
    if (firstGroup > 0) {
        grouped.append(digits.substring(0, firstGroup))
        index = firstGroup
    }
    while (index < digits.length) {
        if (grouped.isNotEmpty()) grouped.append(',')
        grouped.append(digits.substring(index, index + 3))
        index += 3
    }
    return grouped.toString()
}

private fun quietUnsignedDistance(
    low: Long,
    high: Long,
): ULong =
    when {
        low < 0L && high >= 0L -> quietLongMagnitude(low) + quietLongMagnitude(high)
        high < 0L -> quietLongMagnitude(low) - quietLongMagnitude(high)
        else -> quietLongMagnitude(high) - quietLongMagnitude(low)
    }
