package com.unifiedledger.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.HIG_AMOUNT_MASK_TOKEN
import com.unifiedledger.ui.LocalAmountMask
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
 * The progress is quantized to thousandths before touching the money value, and the settled
 * `progress >= 1f` value is returned verbatim so the final rendered amount is always exact.
 */
internal fun quietInterpolateMinorUnits(
    from: Long,
    to: Long,
    progress: Float,
): Long {
    if (progress >= 1f || from == to) return to
    if (progress <= 0f) return from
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
 * Renders an exact [Long] minor-unit amount with tabular integer typography, a baseline-aligned
 * smaller decimal suffix and one coherent [AnnotatedString] so screen readers announce a single
 * monetary string.
 *
 * When [masked] is true (defaulting to [LocalAmountMask]) only [QUIET_AMOUNT_MASK_PLACEHOLDER] is
 * rendered: the rolling animation is skipped and no digit reaches the composition. When [animate]
 * is true the integer part rolls over [QUIET_AMOUNT_ROLL_DURATION_MILLIS] and settles on the exact
 * [minorUnits] value.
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
    decimalColor: Color = color,
    fontWeight: FontWeight = FontWeight.SemiBold,
) {
    if (masked) {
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

    var fromMinor by remember { mutableStateOf(if (animate) 0L else minorUnits) }
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(minorUnits, animate) {
        if (!animate) {
            fromMinor = minorUnits
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (fromMinor == minorUnits) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec =
                tween(
                    durationMillis = QUIET_AMOUNT_ROLL_DURATION_MILLIS,
                    easing = FastOutSlowInEasing,
                ),
        )
        fromMinor = minorUnits
    }

    val rollout = progress.value
    val displayedMinor =
        if (!animate || rollout >= 1f) minorUnits else quietInterpolateMinorUnits(fromMinor, minorUnits, rollout)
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
        maxLines = 1,
    )
}

private const val MAX_QUIET_AMOUNT_PRECISION = 18
private const val QUIET_AMOUNT_ROLL_STEPS = 1000

private fun quietPow10(exponent: Int): ULong {
    var result = 1UL
    repeat(exponent) { result *= 10UL }
    return result
}

private fun quietLongMagnitude(value: Long): ULong =
    if (value < 0L) (-(value + 1L)).toULong() + 1UL else value.toULong()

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
