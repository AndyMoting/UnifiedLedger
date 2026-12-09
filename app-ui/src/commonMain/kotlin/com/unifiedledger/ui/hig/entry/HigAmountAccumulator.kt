package com.unifiedledger.ui.hig.entry

/**
 * D-S3-3 (spec §11.4): the HIG entry sheet's amount accumulator, in integer minor units' own shape.
 *
 * The keypad appends one character at a time, so the accumulator is a small closed state machine over
 * the TYPED TEXT (`""`, `"12"`, `"12."`, `"12.34"`); it never parses, rounds or normalizes an amount
 * beyond the three §11.4 bounds: at most [HIG_AMOUNT_MAX_DIGITS] digits in total (the decimal point is
 * not a digit), at most [HIG_AMOUNT_MAX_DECIMALS] decimals (a third one is IGNORED, not rounded), and
 * backspace deletes the last typed character. The produced text then goes through the EXISTING
 * `ParseManualExpenseAmount` validation before it is written to the draft, so the keypad can never
 * reach the draft with a shape the product does not accept (D-S3-3: 键盘不直达草稿).
 *
 * The empty state is not an empty string on screen: [displayText] renders the §11.4 `0.00`
 * placeholder while [amountText] stays `""`, so the draft keeps the honest "no amount typed" value
 * that the required-field gate reads.
 *
 * Leading zero: a digit typed on a bare `0` replaces it (`0` → `5`), `0` followed by `.` is the
 * `0.` seed of a sub-one amount, and repeated zeros stay `0`. That is the calculator behaviour the
 * §11.4 input rule implies; the alternative (keeping `05`) would show a shape the parser accepts but
 * nobody types.
 *
 * Those three bounds gate the TYPED path only. A value SEEDED from an existing draft
 * ([fromText]) is held verbatim even when it is past a bound ([overLimit]) — the editor must show what
 * the draft holds, and the keypad then refuses further input instead of rewriting it (G2).
 *
 * Pure: no state, no clock, no Compose API — so every bound is asserted in `commonTest`.
 */
internal class HigAmountAccumulator private constructor(
    /** The typed shape: `""`, `"12"`, `"12."` or `"12.34"`. */
    val raw: String,
) {
    /** No digit has been typed (the `0.00` placeholder is showing). */
    val isEmpty: Boolean get() = raw.isEmpty()

    /** The §11.4 placeholder while empty; otherwise the typed shape verbatim. */
    val displayText: String get() = raw.ifEmpty { HIG_AMOUNT_PLACEHOLDER }

    /** The text written to the draft: the typed shape without a trailing decimal point. */
    val amountText: String get() = raw.removeSuffix(HIG_AMOUNT_DECIMAL_POINT)

    /** Whether a decimal point has been typed. */
    val hasDecimalPoint: Boolean get() = raw.contains(HIG_AMOUNT_DECIMAL_POINT)

    /** §11.4: the typed digit count, decimal point excluded. */
    val digitCount: Int get() = raw.count { it in HIG_AMOUNT_DIGITS }

    /** The digits after the decimal point (empty when there is none). */
    private val decimals: String get() = raw.substringAfter(HIG_AMOUNT_DECIMAL_POINT, "")

    /**
     * G2: this state already holds MORE than §11.4 allows — a seeded draft text that the P8 free-text
     * field accepted (its parser has no digit ceiling) can be longer than nine digits or carry more than
     * two decimals. Such a state is displayed and written VERBATIM; every keypad append is refused
     * below, so typing can never silently rewrite the seeded amount into a truncated one.
     */
    val overLimit: Boolean
        get() = digitCount > HIG_AMOUNT_MAX_DIGITS || decimals.length > HIG_AMOUNT_MAX_DECIMALS

    /**
     * Appends one digit. A non-digit is ignored; so is a digit that would exceed either §11.4 bound —
     * 9 digits in TOTAL (the decimal point is not one, so `12345678.9` and `1234567.89` are both at the
     * ceiling and neither accepts another digit) or 2 decimals. Leading zero is replaced, never kept.
     */
    fun appendDigit(digit: Char): HigAmountAccumulator {
        if (digit !in HIG_AMOUNT_DIGITS) return this
        // F3: the total-digit ceiling applies to the integer AND the decimal side from the same count.
        if (digitCount >= HIG_AMOUNT_MAX_DIGITS) return this
        if (hasDecimalPoint) {
            if (decimals.length >= HIG_AMOUNT_MAX_DECIMALS) return this
            return HigAmountAccumulator(raw + digit)
        }
        if (raw == HIG_AMOUNT_ZERO) return HigAmountAccumulator(digit.toString())
        return HigAmountAccumulator(raw + digit)
    }

    /**
     * Appends the decimal point; a second one is ignored, and so is one typed after the 9-digit ceiling
     * — it could never be followed by a digit, so accepting it would only show a shape the draft can
     * never hold (F3).
     */
    fun appendDecimalPoint(): HigAmountAccumulator {
        if (hasDecimalPoint) return this
        if (digitCount >= HIG_AMOUNT_MAX_DIGITS) return this
        if (raw.isEmpty()) return HigAmountAccumulator("$HIG_AMOUNT_ZERO$HIG_AMOUNT_DECIMAL_POINT")
        return HigAmountAccumulator(raw + HIG_AMOUNT_DECIMAL_POINT)
    }

    /** §11.4 退格删末位; backspacing the last character returns the empty state. */
    fun backspace(): HigAmountAccumulator = if (raw.isEmpty()) this else HigAmountAccumulator(raw.dropLast(1))

    override fun equals(other: Any?): Boolean = other is HigAmountAccumulator && other.raw == raw

    override fun hashCode(): Int = raw.hashCode()

    override fun toString(): String = "HigAmountAccumulator(raw=$raw)"

    companion object {
        /** No amount typed: displays `0.00`, writes `""`. */
        val EMPTY: HigAmountAccumulator = HigAmountAccumulator("")

        /**
         * Seeds the accumulator from a draft's existing amount text — the retained intent and the
         * record-again path both arrive with one.
         *
         * G2: the seed is FAITHFUL to the text. Only what is not a number at all is dropped (grouping
         * separators, a leading sign, any non-numeric character); a text whose digits or decimals exceed
         * the §11.4 bounds is held VERBATIM and flagged by [overLimit] instead of being truncated. A
         * truncated seed would make the first frame show something the draft does not contain, and the
         * first keystroke would then write that truncated value back — a silent amount change on data
         * the P8 free-text field is allowed to carry (that parser has no digit ceiling).
         *
         * A text with no digit at all seeds the empty state.
         */
        fun fromText(text: String): HigAmountAccumulator {
            val normalized = text.replace(HIG_AMOUNT_GROUPING_SEPARATOR, "")
            val builder = StringBuilder(normalized.length)
            var seenPoint = false
            for (character in normalized) {
                when {
                    character in HIG_AMOUNT_DIGITS -> builder.append(character)
                    character == HIG_AMOUNT_DECIMAL_POINT.charAt(0) && !seenPoint -> {
                        builder.append(character)
                        seenPoint = true
                    }
                }
            }
            val seeded = builder.toString()
            return if (seeded.count { it in HIG_AMOUNT_DIGITS } == 0) EMPTY else HigAmountAccumulator(seeded)
        }
    }
}

/** §11.4: 总位数上限 9 位数字（不含小数点）. */
internal const val HIG_AMOUNT_MAX_DIGITS: Int = 9

/** §11.4: 小数点后最多两位（第三位被忽略）. */
internal const val HIG_AMOUNT_MAX_DECIMALS: Int = 2

/** §11.4 的空值占位. */
internal const val HIG_AMOUNT_PLACEHOLDER: String = "0.00"

/** The one decimal point the accumulator and the keypad both type. */
internal const val HIG_AMOUNT_DECIMAL_POINT: String = "."

/** The grouping separator a seeded draft text may carry (`1,234.56`); never typed on the keypad. */
internal const val HIG_AMOUNT_GROUPING_SEPARATOR: String = ","

/** The single character the leading-zero rule watches for. */
internal const val HIG_AMOUNT_ZERO: String = "0"

/** Every digit character the accumulator accepts (§11.4 is about ASCII digits). */
internal val HIG_AMOUNT_DIGITS: CharRange = '0'..'9'
