package com.unifiedledger.domain

/*
 * B13 / T21 step B13-21-01: original-currency metadata, pure domain slice.
 *
 * Original-currency info is immutable transaction-version metadata/annotation. It is NOT a
 * second posting, NOT FX conversion, and NEVER changes the authoritative posted CNY amount.
 * The readable XLSX 10-column export contract is unchanged; structured backup carries the
 * database fields later.
 *
 * Everything here is commonMain-only: no platform APIs and no binary floating-point arithmetic.
 */

/** Where the original-currency metadata came from. Display labels are concise Chinese UI copy. */
enum class OriginalAmountSource(
    val displayLabel: String,
) {
    USER_ENTERED("手工录入"),
    IMPORT_RECEIPT("导入票据"),
    CHANNEL_STATEMENT("渠道账单"),
    OTHER("其他"),
}

/**
 * The source of an exchange-rate figure.
 *
 * [CHANNEL_QUOTE] is a rate the channel itself stated; [DERIVED_FROM_AMOUNTS] is only a
 * reference computed from the original and posted amounts. The two are NEVER interchangeable.
 */
enum class ExchangeRateSource(
    val displayLabel: String,
) {
    CHANNEL_QUOTE("渠道报价"),
    DERIVED_FROM_AMOUNTS("金额推导"),
}

/** Draft/final state of the optional source-reported settlement amount on the annotation. */
enum class OriginalAmountSettlementStatus(
    val displayLabel: String,
) {
    PENDING_SETTLEMENT("待补结算金额"),
    SETTLEMENT_RECORDED("已记录来源结算金额"),
}

const val ORIGINAL_AMOUNT_CHANNEL_MAX_LENGTH: Int = 64
const val ORIGINAL_AMOUNT_NOTE_MAX_LENGTH: Int = 200
const val ORIGINAL_AMOUNT_REFERENCE_ID_MAX_LENGTH: Int = 128

private val originalAmountDefaultSettlementCurrency = CurrencyUnit("CNY", 2)

sealed interface OriginalAmountResult<out T> {
    data class Success<out T>(
        val value: T,
    ) : OriginalAmountResult<T>

    data class Failure(
        val violation: OriginalAmountViolation,
    ) : OriginalAmountResult<Nothing>
}

/**
 * Typed validation failures for the original-currency annotation. They are carried by the
 * standalone [OriginalAmountResult.Failure] path and intentionally do not extend [DomainViolation],
 * so exhaustive `when` statements over the shared hierarchy stay closed.
 */
sealed interface OriginalAmountViolation {
    data object InvalidOriginalAmountText : OriginalAmountViolation

    data object OriginalAmountPrecisionExceeded : OriginalAmountViolation

    data object OriginalAmountMustBePositive : OriginalAmountViolation

    data object SettlementAmountMustBePositive : OriginalAmountViolation

    data object SameCurrencyNotAllowed : OriginalAmountViolation

    data object ChannelTooLong : OriginalAmountViolation

    data object NoteTooLong : OriginalAmountViolation

    data object ReferenceIdTooLong : OriginalAmountViolation

    data object InvalidQuotedRateText : OriginalAmountViolation

    data object QuotedRateDirectionRequired : OriginalAmountViolation

    data object QuotedRateDirectionWithoutQuotedRate : OriginalAmountViolation

    data object InvalidQuotedRateDirection : OriginalAmountViolation

    data object QuotedRateDirectionCurrencyMismatch : OriginalAmountViolation

    data object QuotedRateDirectionRateMismatch : OriginalAmountViolation
}

/**
 * An exact, positive rational exchange rate.
 *
 * [numerator] and [denominator] are canonical base-10 digit strings kept in lowest terms, so
 * the value is exact for arbitrarily large inputs and equality is canonical value equality.
 * This avoids a platform arbitrary-precision decimal type (unavailable in commonMain) and
 * binary floating point.
 */
class ExactDecimalRate private constructor(
    val numerator: String,
    val denominator: String,
) : Comparable<ExactDecimalRate> {
    /**
     * A decimal rendering rounded half-up to at most [maxFractionDigits] fractional digits.
     * The rendering never uses binary floating point.
     */
    fun toPlainString(maxFractionDigits: Int = 12): String {
        require(maxFractionDigits >= 0) { "maxFractionDigits must not be negative" }
        val division = divideDecimalDigits(numerator, denominator)
        val whole = division.first
        var remainder = division.second
        if (remainder == "0") return whole
        if (maxFractionDigits == 0) {
            val next = divideDecimalDigits(stripLeadingZeros(remainder + "0"), denominator).first
            return if (next.length == 1 && next[0] >= '5') incrementDecimalDigits(whole) else whole
        }
        val fraction = StringBuilder()
        while (fraction.length < maxFractionDigits && remainder != "0") {
            val step = divideDecimalDigits(stripLeadingZeros(remainder + "0"), denominator)
            fraction.append(step.first)
            remainder = step.second
        }
        var rendered = whole + "." + fraction.toString()
        if (remainder != "0") {
            val next = divideDecimalDigits(stripLeadingZeros(remainder + "0"), denominator).first
            if (next.length == 1 && next[0] >= '5') {
                val rounded = incrementDecimalDigits(whole + fraction.toString())
                val split = rounded.length - fraction.length
                rendered = rounded.substring(0, split) + "." + rounded.substring(split)
            }
        }
        return trimTrailingFractionZeros(rendered)
    }

    /** Exactly [fractionDigits] fractional digits, zero-padded. For labels only. */
    fun toFixedDecimalString(fractionDigits: Int): String {
        require(fractionDigits >= 0) { "fractionDigits must not be negative" }
        if (fractionDigits == 0) return toPlainString(0)
        val plain = toPlainString(fractionDigits)
        val dot = plain.indexOf('.')
        if (dot < 0) return plain + "." + "0".repeat(fractionDigits)
        val actual = plain.length - dot - 1
        return if (actual >= fractionDigits) {
            plain.substring(0, dot + 1 + fractionDigits)
        } else {
            plain + "0".repeat(fractionDigits - actual)
        }
    }

    /** Decimal text when the reduced denominator has only factors 2 and 5, otherwise null. */
    fun exactPlainStringOrNull(): String? {
        var divisor = denominator
        var twos = 0
        var fives = 0
        while (divisor != "1" && decimalDigitsMod(divisor, 2) == 0) {
            divisor = divideDecimalDigits(divisor, "2").first
            twos++
        }
        while (divisor != "1" && decimalDigitsMod(divisor, 5) == 0) {
            divisor = divideDecimalDigits(divisor, "5").first
            fives++
        }
        if (divisor != "1") return null
        return toPlainString(maxOf(twos, fives))
    }

    /**
     * Exact text for a rate: the plain decimal when it terminates, otherwise the canonical
     * rational numerator/denominator. Unlike [toPlainString] it never rounds a tiny rate to 0.
     */
    fun toExactString(): String {
        val exact = exactPlainStringOrNull()
        return if (exact != null) exact else numerator + "/" + denominator
    }

    override fun compareTo(other: ExactDecimalRate): Int =
        compareDecimalDigits(
            multiplyDecimalDigits(numerator, other.denominator),
            multiplyDecimalDigits(other.numerator, denominator),
        )

    override fun equals(other: Any?): Boolean = other is ExactDecimalRate && numerator == other.numerator && denominator == other.denominator

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    override fun toString(): String = toPlainString()

    companion object {
        const val MAX_TEXT_LENGTH: Int = 64
        const val MAX_RATIO_DIGIT_LENGTH: Int = 128

        /** Parses a plain positive decimal such as "7.235" into a canonical exact rate. */
        fun parse(text: String): ExactDecimalRate? {
            val trimmed = text.trim()
            if (trimmed.isEmpty() || trimmed.length > MAX_TEXT_LENGTH) return null
            if (!Regex("^(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?$").matches(trimmed)) return null
            val dot = trimmed.indexOf('.')
            val whole = if (dot < 0) trimmed else trimmed.substring(0, dot)
            val fraction = if (dot < 0) "" else trimmed.substring(dot + 1)
            val combined = stripLeadingZeros(whole + fraction)
            if (combined == "0") return null
            return fromDigitRatio(combined, "1" + "0".repeat(fraction.length))
        }

        /** Builds an exact rate from a positive Long numerator/denominator pair. */
        fun ofRatio(
            numerator: Long,
            denominator: Long,
        ): ExactDecimalRate? {
            if (numerator <= 0L || denominator <= 0L) return null
            return fromDigitRatio(numerator.toString(), denominator.toString())
        }

        /** Builds a rate from unscaled minor units and a decimal scale. */
        fun fromUnscaledValue(
            unscaledValue: Long,
            scale: Int,
        ): ExactDecimalRate? {
            if (unscaledValue <= 0L || scale < 0 || scale > 18) return null
            return fromDigitRatio(unscaledValue.toString(), "1" + "0".repeat(scale))
        }

        internal fun fromDigitRatio(
            numerator: String,
            denominator: String,
        ): ExactDecimalRate? {
            if (numerator.isEmpty() || denominator.isEmpty()) return null
            if (numerator.length > MAX_RATIO_DIGIT_LENGTH || denominator.length > MAX_RATIO_DIGIT_LENGTH) return null
            if (numerator.any { it !in '0'..'9' } || denominator.any { it !in '0'..'9' }) return null
            val n = stripLeadingZeros(numerator)
            val d = stripLeadingZeros(denominator)
            if (n == "0" || d == "0") return null
            val divisor = gcdDecimalDigits(n, d)
            return ExactDecimalRate(
                divideDecimalDigits(n, divisor).first,
                divideDecimalDigits(d, divisor).first,
            )
        }
    }
}

/**
 * Immutable original-currency metadata for one transaction version.
 *
 * It is an annotation only: it never becomes a posting and never changes the authoritative
 * posted CNY amount. [sourceReportedSettlementAmount] is only what the source document says;
 * it is NOT the formal posted amount and must never be used in its place.
 */
data class OriginalAmountInfo(
    val originalAmount: Money,
    val sourceReportedSettlementAmount: Money? = null,
    val channel: String? = null,
    val quotedRate: ExactDecimalRate? = null,
    val quotedRateDirection: String? = null,
    val source: OriginalAmountSource = OriginalAmountSource.USER_ENTERED,
    val note: String? = null,
    val referenceId: String? = null,
) {
    /** A missing source-reported settlement stays [OriginalAmountSettlementStatus.PENDING_SETTLEMENT]. */
    val settlementStatus: OriginalAmountSettlementStatus
        get() =
            if (sourceReportedSettlementAmount == null) {
                OriginalAmountSettlementStatus.PENDING_SETTLEMENT
            } else {
                OriginalAmountSettlementStatus.SETTLEMENT_RECORDED
            }
}

/**
 * Validates and normalizes a raw original-amount form input into [OriginalAmountInfo].
 *
 * - The original amount is parsed with the shared lenient exact-decimal parser: a fraction
 *   beyond the currency precision is rejected unless every excess digit is zero.
 * - Zero, negative or out-of-range original amounts are rejected with typed violations.
 * - The original currency must differ from the CNY settlement currency (same-currency notes
 *   carry no information and are rejected cleanly). A pending settlement always uses the
 *   fixed CNY settlement default used by canonical decoding, regardless of settlementCurrency.
 * - A missing settlement is allowed and leaves the result in [OriginalAmountSettlementStatus.PENDING_SETTLEMENT].
 *   It is NEVER filled in from [quotedRateText] or any reference rate.
 * - A quoted rate requires an explicit base -> quote currency direction; without it the rate
 *   is ambiguous and rejected.
 */
fun validateOriginalAmountInput(
    originalMinorUnitsText: String,
    originalCurrency: CurrencyUnit,
    settlementMinorOrNull: Long? = null,
    channel: String? = null,
    quotedRateText: String? = null,
    quotedRateDirection: String? = null,
    source: OriginalAmountSource = OriginalAmountSource.USER_ENTERED,
    note: String? = null,
    referenceId: String? = null,
    settlementCurrency: CurrencyUnit = originalAmountDefaultSettlementCurrency,
): OriginalAmountResult<OriginalAmountInfo> {
    val originalText = originalMinorUnitsText.trim()
    if (!originalAmountDecimalGrammar.matches(originalText)) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.InvalidOriginalAmountText)
    }
    val fractionText = originalText.substringAfter('.', "")
    if (fractionText.length > originalCurrency.precision &&
        fractionText.substring(originalCurrency.precision).any { it != '0' }
    ) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.OriginalAmountPrecisionExceeded)
    }
    val originalMinor =
        parseExactDecimalLenient(originalText, originalCurrency.precision)
            ?: return OriginalAmountResult.Failure(OriginalAmountViolation.InvalidOriginalAmountText)
    if (originalMinor <= 0L) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.OriginalAmountMustBePositive)
    }
    // A pending annotation stores no settlement currency, so canonical decoding can only use
    // the fixed CNY settlement default. Apply that same rule here for exact round-trips.
    val effectiveSettlementCurrency =
        if (settlementMinorOrNull == null) originalAmountDefaultSettlementCurrency else settlementCurrency
    if (originalAmountCurrencyCodeEquals(originalCurrency, effectiveSettlementCurrency)) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.SameCurrencyNotAllowed)
    }
    val normalizedChannel = normalizeOriginalAmountOptionalText(channel)
    if (normalizedChannel != null && normalizedChannel.length > ORIGINAL_AMOUNT_CHANNEL_MAX_LENGTH) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.ChannelTooLong)
    }
    val normalizedNote = normalizeOriginalAmountOptionalText(note)
    if (normalizedNote != null && normalizedNote.length > ORIGINAL_AMOUNT_NOTE_MAX_LENGTH) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.NoteTooLong)
    }
    val normalizedReferenceId = normalizeOriginalAmountOptionalText(referenceId)
    if (normalizedReferenceId != null && normalizedReferenceId.length > ORIGINAL_AMOUNT_REFERENCE_ID_MAX_LENGTH) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.ReferenceIdTooLong)
    }
    val settlementAmount =
        if (settlementMinorOrNull == null) {
            null
        } else {
            if (settlementMinorOrNull <= 0L) {
                return OriginalAmountResult.Failure(OriginalAmountViolation.SettlementAmountMustBePositive)
            }
            Money.ofMinor(settlementMinorOrNull, effectiveSettlementCurrency)
        }
    val normalizedRateText = normalizeOriginalAmountOptionalText(quotedRateText)
    val quotedRate =
        if (normalizedRateText == null) {
            null
        } else {
            ExactDecimalRate.parse(normalizedRateText)
                ?: return OriginalAmountResult.Failure(OriginalAmountViolation.InvalidQuotedRateText)
        }
    val directionResult =
        validateOriginalAmountRateDirection(
            quotedRate = quotedRate,
            quotedRateDirection = quotedRateDirection,
            originalCurrency = originalCurrency,
            settlementCurrency = effectiveSettlementCurrency,
        )
    val canonicalDirection =
        when (directionResult) {
            is OriginalAmountResult.Success -> directionResult.value
            is OriginalAmountResult.Failure -> return OriginalAmountResult.Failure(directionResult.violation)
        }
    return OriginalAmountResult.Success(
        OriginalAmountInfo(
            originalAmount = Money.ofMinor(originalMinor, originalCurrency),
            sourceReportedSettlementAmount = settlementAmount,
            channel = normalizedChannel,
            quotedRate = quotedRate,
            quotedRateDirection = canonicalDirection,
            source = source,
            note = normalizedNote,
            referenceId = normalizedReferenceId,
        ),
    )
}

/**
 * Re-checks the structural invariants of an already-built annotation (defensive read path).
 */
fun validateOriginalAmountInfo(info: OriginalAmountInfo): OriginalAmountResult<Unit> {
    if (info.originalAmount.minorUnits <= 0L) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.OriginalAmountMustBePositive)
    }
    val settlement = info.sourceReportedSettlementAmount
    val settlementCurrency = settlement?.currency ?: originalAmountDefaultSettlementCurrency
    if (originalAmountCurrencyCodeEquals(info.originalAmount.currency, settlementCurrency)) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.SameCurrencyNotAllowed)
    }
    if (settlement != null && settlement.minorUnits <= 0L) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.SettlementAmountMustBePositive)
    }
    if (info.channel != null &&
        (
            info.channel.isBlank() ||
                info.channel != info.channel.trim() ||
                info.channel.length > ORIGINAL_AMOUNT_CHANNEL_MAX_LENGTH
        )
    ) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.ChannelTooLong)
    }
    if (info.note != null && info.note.length > ORIGINAL_AMOUNT_NOTE_MAX_LENGTH) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.NoteTooLong)
    }
    if (info.referenceId != null && info.referenceId.length > ORIGINAL_AMOUNT_REFERENCE_ID_MAX_LENGTH) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.ReferenceIdTooLong)
    }
    val directionResult =
        validateOriginalAmountRateDirection(
            quotedRate = info.quotedRate,
            quotedRateDirection = info.quotedRateDirection,
            originalCurrency = info.originalAmount.currency,
            settlementCurrency = settlementCurrency,
        )
    if (directionResult is OriginalAmountResult.Failure) {
        return OriginalAmountResult.Failure(directionResult.violation)
    }
    return OriginalAmountResult.Success(Unit)
}

/**
 * Derives the exact reference rate from the original amount and the authoritative posted
 * settlement amount. The returned rate is always tagged [ExchangeRateSource.DERIVED_FROM_AMOUNTS]
 * by its caller: it is a reference only and never replaces a channel quote.
 *
 * Example: 10.00 USD and 72.35 CNY give the exact reduced rational 1447/200 = 7.235 CNY per USD.
 * The arithmetic uses decimal digit strings end to end, so Long.MAX_VALUE-scale amounts and
 * different currency precisions cannot overflow a Long in an intermediate product.
 */
fun deriveReferenceRate(
    originalAmount: Money,
    postedSettlementAmount: Money,
): OriginalAmountResult<ExactDecimalRate> {
    if (originalAmount.minorUnits <= 0L) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.OriginalAmountMustBePositive)
    }
    if (postedSettlementAmount.minorUnits <= 0L) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.SettlementAmountMustBePositive)
    }
    if (originalAmountCurrencyCodeEquals(originalAmount.currency, postedSettlementAmount.currency)) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.SameCurrencyNotAllowed)
    }
    val numeratorDigits =
        postedSettlementAmount.minorUnits.toString() +
            "0".repeat(originalAmount.currency.precision)
    val denominatorDigits =
        originalAmount.minorUnits.toString() +
            "0".repeat(postedSettlementAmount.currency.precision)
    val rate =
        ExactDecimalRate.fromDigitRatio(numeratorDigits, denominatorDigits)
            ?: return OriginalAmountResult.Failure(OriginalAmountViolation.InvalidOriginalAmountText)
    return OriginalAmountResult.Success(rate)
}

/** One visible rate observation; [source] keeps a channel quote distinct from a derived rate. */
data class ExchangeRateObservation(
    val rate: ExactDecimalRate,
    val source: ExchangeRateSource,
    val directionText: String,
)

/** "1 USD = 7.235 CNY" direction text for an exact rate. */
fun formatExchangeRateDirection(
    rate: ExactDecimalRate,
    baseCurrencyCode: String,
    quoteCurrencyCode: String,
): String = "1 " + baseCurrencyCode + " = " + rate.toExactString() + " " + quoteCurrencyCode

/**
 * All rate observations visible for one annotation: the channel quote (when present) and the
 * derived reference rate (when a posted settlement amount is given). They are kept as separate
 * entries with distinct [ExchangeRateSource] values and are never merged.
 */
fun originalAmountRateObservations(
    info: OriginalAmountInfo,
    postedSettlementAmount: Money? = null,
): List<ExchangeRateObservation> {
    val observations = mutableListOf<ExchangeRateObservation>()
    val quotedRate = info.quotedRate
    if (quotedRate != null) {
        observations.add(
            ExchangeRateObservation(
                rate = quotedRate,
                source = ExchangeRateSource.CHANNEL_QUOTE,
                directionText =
                    info.quotedRateDirection
                        ?: formatExchangeRateDirection(
                            quotedRate,
                            info.originalAmount.currency.code,
                            originalAmountDefaultSettlementCurrency.code,
                        ),
            ),
        )
    }
    if (postedSettlementAmount != null) {
        val derived = deriveReferenceRate(info.originalAmount, postedSettlementAmount)
        if (derived is OriginalAmountResult.Success) {
            observations.add(
                ExchangeRateObservation(
                    rate = derived.value,
                    source = ExchangeRateSource.DERIVED_FROM_AMOUNTS,
                    directionText =
                        formatExchangeRateDirection(
                            derived.value,
                            info.originalAmount.currency.code,
                            postedSettlementAmount.currency.code,
                        ),
                ),
            )
        }
    }
    return observations
}

private const val ORIGINAL_AMOUNT_CANONICAL_PREFIX = "original-amount-info/v1"

/**
 * Canonical, deterministic encoding used for request-snapshot comparison and replay conflict
 * detection: equal encodings mean equal original-currency metadata, and any difference in
 * amount, currency, channel, quote direction, quote rate, source, note or reference id
 * changes the string. `null` encodes to `null` (old snapshots have no such annotation).
 */
fun encodeOriginalAmountCanonical(info: OriginalAmountInfo?): String? {
    if (info == null) return null
    val fields =
        listOf(
            "originalMinor=" + info.originalAmount.minorUnits.toString(),
            "originalCurrency=" + escapeOriginalAmountCanonicalText(info.originalAmount.currency.code),
            "originalPrecision=" +
                info.originalAmount.currency.precision
                    .toString(),
            "settlementMinor=" + (info.sourceReportedSettlementAmount?.minorUnits?.toString() ?: "~"),
            "settlementCurrency=" + (
                info.sourceReportedSettlementAmount
                    ?.currency
                    ?.code
                    ?.let { escapeOriginalAmountCanonicalText(it) } ?: "~"
            ),
            "settlementPrecision=" + (
                info.sourceReportedSettlementAmount
                    ?.currency
                    ?.precision
                    ?.toString() ?: "~"
            ),
            "channel=" + escapeOriginalAmountCanonicalOptional(info.channel),
            "quotedRate=" + (info.quotedRate?.let { it.numerator + "/" + it.denominator } ?: "~"),
            "quotedRateDirection=" + escapeOriginalAmountCanonicalOptional(info.quotedRateDirection),
            "source=" + info.source.name,
            "note=" + escapeOriginalAmountCanonicalOptional(info.note),
            "referenceId=" + escapeOriginalAmountCanonicalOptional(info.referenceId),
        )
    return ORIGINAL_AMOUNT_CANONICAL_PREFIX + "|" + fields.joinToString("|")
}

/**
 * Decodes [encodeOriginalAmountCanonical] output. `null`, empty and malformed inputs return
 * `null`: old snapshots without the annotation therefore keep working.
 */
fun decodeOriginalAmountCanonical(encoded: String?): OriginalAmountInfo? {
    if (encoded.isNullOrBlank()) return null
    val parts = encoded.split('|')
    if (parts.size != 13 || parts[0] != ORIGINAL_AMOUNT_CANONICAL_PREFIX) return null
    val fields = HashMap<String, String>()
    for (index in 1 until parts.size) {
        val part = parts[index]
        val separator = part.indexOf('=')
        if (separator <= 0) return null
        val key = part.substring(0, separator)
        if (fields.containsKey(key)) return null
        fields[key] = part.substring(separator + 1)
    }
    if (fields.size != 12) return null
    val originalMinor = fields["originalMinor"]?.toLongOrNull() ?: return null
    val originalCurrencyCode = decodeOriginalAmountCanonicalText(fields["originalCurrency"] ?: return null) ?: return null
    val originalPrecision = fields["originalPrecision"]?.toIntOrNull() ?: return null
    val originalCurrency =
        try {
            CurrencyUnit(originalCurrencyCode, originalPrecision)
        } catch (error: IllegalArgumentException) {
            return null
        }
    val settlementMinorRaw = fields["settlementMinor"] ?: return null
    val settlementCurrencyRaw = fields["settlementCurrency"] ?: return null
    val settlementPrecisionRaw = fields["settlementPrecision"] ?: return null
    val settlementAmount: Money? =
        if (settlementMinorRaw == "~") {
            if (settlementCurrencyRaw != "~" || settlementPrecisionRaw != "~") return null
            null
        } else {
            val settlementMinor = settlementMinorRaw.toLongOrNull() ?: return null
            val settlementCode = decodeOriginalAmountCanonicalText(settlementCurrencyRaw) ?: return null
            val settlementPrecision = settlementPrecisionRaw.toIntOrNull() ?: return null
            val settlementCurrency =
                try {
                    CurrencyUnit(settlementCode, settlementPrecision)
                } catch (error: IllegalArgumentException) {
                    return null
                }
            Money.ofMinor(settlementMinor, settlementCurrency)
        }
    val channelRaw = fields["channel"] ?: return null
    val channel = if (channelRaw == "~") null else decodeOriginalAmountCanonicalText(channelRaw) ?: return null
    val quotedRateRaw = fields["quotedRate"] ?: return null
    val quotedRate =
        if (quotedRateRaw == "~") {
            null
        } else {
            if (quotedRateRaw.length > ExactDecimalRate.MAX_RATIO_DIGIT_LENGTH * 2 + 1) return null
            val pieces = quotedRateRaw.split('/')
            if (pieces.size != 2) return null
            if (pieces[0].length > ExactDecimalRate.MAX_RATIO_DIGIT_LENGTH ||
                pieces[1].length > ExactDecimalRate.MAX_RATIO_DIGIT_LENGTH
            ) {
                return null
            }
            ExactDecimalRate.fromDigitRatio(pieces[0], pieces[1]) ?: return null
        }
    val quotedRateDirectionRaw = fields["quotedRateDirection"] ?: return null
    val quotedRateDirection =
        if (quotedRateDirectionRaw == "~") null else decodeOriginalAmountCanonicalText(quotedRateDirectionRaw) ?: return null
    val sourceName = fields["source"] ?: return null
    val source = OriginalAmountSource.entries.firstOrNull { it.name == sourceName } ?: return null
    val noteRaw = fields["note"] ?: return null
    val note = if (noteRaw == "~") null else decodeOriginalAmountCanonicalText(noteRaw) ?: return null
    val referenceIdRaw = fields["referenceId"] ?: return null
    val referenceId =
        if (referenceIdRaw == "~") null else decodeOriginalAmountCanonicalText(referenceIdRaw) ?: return null
    val info =
        OriginalAmountInfo(
            originalAmount = Money.ofMinor(originalMinor, originalCurrency),
            sourceReportedSettlementAmount = settlementAmount,
            channel = channel,
            quotedRate = quotedRate,
            quotedRateDirection = quotedRateDirection,
            source = source,
            note = note,
            referenceId = referenceId,
        )
    return if (validateOriginalAmountInfo(info) is OriginalAmountResult.Success) info else null
}

/** Canonical equality: two snapshots compare equal only when their canonical encodings match. */
fun originalAmountCanonicalEqual(
    left: OriginalAmountInfo?,
    right: OriginalAmountInfo?,
): Boolean = encodeOriginalAmountCanonical(left) == encodeOriginalAmountCanonical(right)

private fun escapeOriginalAmountCanonicalOptional(value: String?): String = if (value == null) "~" else escapeOriginalAmountCanonicalText(value)

private fun escapeOriginalAmountCanonicalText(value: String): String {
    val builder = StringBuilder()
    for (character in value) {
        when (character) {
            '%' -> builder.append("%25")
            '|' -> builder.append("%7C")
            '=' -> builder.append("%3D")
            '~' -> builder.append("%7E")
            '\n' -> builder.append("%0A")
            '\r' -> builder.append("%0D")
            else ->
                if (character.code < 0x20 || character.code == 0x7f) {
                    builder.append('%')
                    builder.append(canonicalHexDigit(character.code shr 4))
                    builder.append(canonicalHexDigit(character.code and 0x0f))
                } else {
                    builder.append(character)
                }
        }
    }
    return builder.toString()
}

private fun decodeOriginalAmountCanonicalText(raw: String): String? {
    val builder = StringBuilder()
    var index = 0
    while (index < raw.length) {
        val character = raw[index]
        if (character != '%') {
            builder.append(character)
            index++
            continue
        }
        if (index + 2 >= raw.length) return null
        val high = canonicalHexValue(raw[index + 1])
        val low = canonicalHexValue(raw[index + 2])
        if (high < 0 || low < 0) return null
        builder.append(((high shl 4) or low).toChar())
        index += 3
    }
    return builder.toString()
}

private fun canonicalHexDigit(value: Int): Char = "0123456789ABCDEF"[value]

private fun canonicalHexValue(character: Char): Int =
    when (character) {
        in '0'..'9' -> character - '0'
        in 'A'..'F' -> character - 'A' + 10
        in 'a'..'f' -> character - 'a' + 10
        else -> -1
    }

/** One rate line of the pure display projection. */
data class OriginalAmountRateLine(
    val directionText: String,
    val source: ExchangeRateSource,
    val sourceLabel: String,
)

/**
 * Pure display projection: the authoritative posted CNY amount is the primary line and the
 * original-currency annotation is the secondary line. Rate labels keep the channel quote and
 * the derived reference rate visibly separate.
 */
data class OriginalAmountSummary(
    val primaryLabel: String,
    val cnyPrimaryText: String,
    val secondaryLabel: String,
    val originalSecondaryText: String,
    val originalSourceLabel: String,
    val rateSourceLabel: String?,
    val rateText: String?,
    val derivedReferenceRateText: String?,
    val rateLines: List<OriginalAmountRateLine>,
    val rateMismatch: Boolean,
    val settlementStatus: OriginalAmountSettlementStatus,
    val noteText: String?,
)

/** Formats a [Money] as signed decimal digits plus its currency code, e.g. "72.35 CNY". */
fun formatOriginalAmountMoneyText(amount: Money): String {
    val raw = amount.minorUnits.toString()
    val negative = raw.startsWith("-")
    val digits = if (negative) raw.substring(1) else raw
    val precision = amount.currency.precision
    val body =
        if (precision == 0) {
            digits
        } else {
            val padded = if (digits.length <= precision) "0".repeat(precision + 1 - digits.length) + digits else digits
            padded.substring(0, padded.length - precision) + "." + padded.substring(padded.length - precision)
        }
    return (if (negative) "-" else "") + body + " " + amount.currency.code
}

fun formatOriginalAmountSummary(
    info: OriginalAmountInfo,
    postedSettlementAmount: Money? = null,
): OriginalAmountSummary {
    val observations = originalAmountRateObservations(info, postedSettlementAmount)
    val lines =
        observations.map {
            OriginalAmountRateLine(
                directionText = it.directionText,
                source = it.source,
                sourceLabel = it.source.displayLabel,
            )
        }
    val channelLine = observations.firstOrNull { it.source == ExchangeRateSource.CHANNEL_QUOTE }
    val derivedLine = observations.firstOrNull { it.source == ExchangeRateSource.DERIVED_FROM_AMOUNTS }
    val mismatch = channelLine != null && derivedLine != null && channelLine.rate != derivedLine.rate
    return OriginalAmountSummary(
        primaryLabel = "记账金额（CNY）",
        cnyPrimaryText = if (postedSettlementAmount == null) "待结算" else formatOriginalAmountMoneyText(postedSettlementAmount),
        secondaryLabel = "原币金额",
        originalSecondaryText = formatOriginalAmountMoneyText(info.originalAmount),
        originalSourceLabel = info.source.displayLabel,
        rateSourceLabel = if (lines.isEmpty()) null else lines.joinToString(" / ") { it.sourceLabel },
        rateText = (channelLine ?: derivedLine)?.directionText,
        derivedReferenceRateText = derivedLine?.directionText,
        rateLines = lines,
        rateMismatch = mismatch,
        settlementStatus = info.settlementStatus,
        noteText = info.note,
    )
}

private val originalAmountDecimalGrammar = Regex("^-?(0|[1-9][0-9]*)(\\.[0-9]+)?$")

private data class ParsedOriginalAmountRateDirection(
    val baseCurrencyCode: String,
    val quoteCurrencyCode: String,
    val rateText: String?,
)

private val originalAmountFullRateDirectionPattern =
    Regex("^1\\s+([A-Za-z]{2,8})\\s*=\\s*([0-9]+(?:\\.[0-9]+)?)\\s+([A-Za-z]{2,8})$")

private val originalAmountPairRateDirectionPattern =
    Regex("^([A-Za-z]{2,8})\\s*(?:->|→|/)\\s*([A-Za-z]{2,8})$")

private fun parseOriginalAmountRateDirection(text: String): ParsedOriginalAmountRateDirection? {
    val sentence = originalAmountFullRateDirectionPattern.matchEntire(text)
    if (sentence != null) {
        return ParsedOriginalAmountRateDirection(
            baseCurrencyCode = sentence.groupValues[1].uppercase(),
            quoteCurrencyCode = sentence.groupValues[3].uppercase(),
            rateText = sentence.groupValues[2],
        )
    }
    val pair = originalAmountPairRateDirectionPattern.matchEntire(text)
    if (pair != null) {
        return ParsedOriginalAmountRateDirection(
            baseCurrencyCode = pair.groupValues[1].uppercase(),
            quoteCurrencyCode = pair.groupValues[2].uppercase(),
            rateText = null,
        )
    }
    return null
}

private fun validateOriginalAmountRateDirection(
    quotedRate: ExactDecimalRate?,
    quotedRateDirection: String?,
    originalCurrency: CurrencyUnit,
    settlementCurrency: CurrencyUnit,
): OriginalAmountResult<String?> {
    val normalizedDirection = normalizeOriginalAmountOptionalText(quotedRateDirection)
    if (quotedRate == null) {
        if (normalizedDirection != null) {
            return OriginalAmountResult.Failure(OriginalAmountViolation.QuotedRateDirectionWithoutQuotedRate)
        }
        return OriginalAmountResult.Success(null)
    }
    if (normalizedDirection == null) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.QuotedRateDirectionRequired)
    }
    val parsedDirection =
        parseOriginalAmountRateDirection(normalizedDirection)
            ?: return OriginalAmountResult.Failure(OriginalAmountViolation.InvalidQuotedRateDirection)
    if (parsedDirection.baseCurrencyCode != originalCurrency.code.uppercase() ||
        parsedDirection.quoteCurrencyCode != settlementCurrency.code.uppercase()
    ) {
        return OriginalAmountResult.Failure(OriginalAmountViolation.QuotedRateDirectionCurrencyMismatch)
    }
    if (parsedDirection.rateText != null) {
        val directionRate =
            ExactDecimalRate.parse(parsedDirection.rateText)
                ?: return OriginalAmountResult.Failure(OriginalAmountViolation.InvalidQuotedRateDirection)
        if (directionRate != quotedRate) {
            return OriginalAmountResult.Failure(OriginalAmountViolation.QuotedRateDirectionRateMismatch)
        }
    }
    val canonicalDirection =
        "1 " + originalCurrency.code.uppercase() + " = " +
            (parsedDirection.rateText ?: quotedRate.toExactString()) + " " +
            settlementCurrency.code.uppercase()
    return OriginalAmountResult.Success(canonicalDirection)
}

private fun originalAmountCurrencyCodeEquals(
    left: CurrencyUnit,
    right: CurrencyUnit,
): Boolean = left.code.uppercase() == right.code.uppercase()

private fun normalizeOriginalAmountOptionalText(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() }

private fun stripLeadingZeros(text: String): String {
    if (text.isEmpty()) return "0"
    var index = 0
    while (index < text.length - 1 && text[index] == '0') index++
    return text.substring(index)
}

private fun compareDecimalDigits(
    left: String,
    right: String,
): Int {
    val a = stripLeadingZeros(left)
    val b = stripLeadingZeros(right)
    if (a.length != b.length) return if (a.length < b.length) -1 else 1
    return a.compareTo(b)
}

private fun addDecimalDigits(
    left: String,
    right: String,
): String {
    var i = left.length - 1
    var j = right.length - 1
    var carry = 0
    val builder = StringBuilder()
    while (i >= 0 || j >= 0 || carry > 0) {
        val sum = (if (i >= 0) left[i] - '0' else 0) + (if (j >= 0) right[j] - '0' else 0) + carry
        builder.append('0' + (sum % 10))
        carry = sum / 10
        i--
        j--
    }
    return builder.reverse().toString()
}

private fun subtractDecimalDigits(
    left: String,
    right: String,
): String {
    val result = CharArray(left.length)
    var borrow = 0
    var i = left.length - 1
    var j = right.length - 1
    while (i >= 0) {
        var digit = left[i] - '0' - borrow - (if (j >= 0) right[j] - '0' else 0)
        if (digit < 0) {
            digit += 10
            borrow = 1
        } else {
            borrow = 0
        }
        result[i] = '0' + digit
        i--
        j--
    }
    return stripLeadingZeros(String(result))
}

private fun multiplyDecimalDigits(
    left: String,
    right: String,
): String {
    if (left == "0" || right == "0") return "0"
    val result = IntArray(left.length + right.length)
    for (i in left.indices.reversed()) {
        for (j in right.indices.reversed()) {
            val product = (left[i] - '0') * (right[j] - '0') + result[i + j + 1]
            result[i + j + 1] = product % 10
            result[i + j] += product / 10
        }
    }
    val builder = StringBuilder()
    for (value in result) builder.append('0' + value)
    return stripLeadingZeros(builder.toString())
}

private fun divideDecimalDigits(
    dividend: String,
    divisor: String,
): Pair<String, String> {
    var remainder = "0"
    val quotient = StringBuilder()
    for (character in dividend) {
        remainder = stripLeadingZeros(remainder + character)
        var digit = 0
        while (compareDecimalDigits(remainder, divisor) >= 0) {
            remainder = subtractDecimalDigits(remainder, divisor)
            digit++
        }
        quotient.append('0' + digit)
    }
    return stripLeadingZeros(quotient.toString()) to remainder
}

private fun gcdDecimalDigits(
    left: String,
    right: String,
): String {
    var a = stripLeadingZeros(left)
    var b = stripLeadingZeros(right)
    while (b != "0") {
        val remainder = divideDecimalDigits(a, b).second
        a = b
        b = remainder
    }
    return a
}

private fun incrementDecimalDigits(digits: String): String {
    val chars = digits.toCharArray()
    var index = chars.lastIndex
    while (index >= 0 && chars[index] == '9') {
        chars[index] = '0'
        index--
    }
    if (index < 0) return "1" + String(chars)
    chars[index] = (chars[index].code + 1).toChar()
    return String(chars)
}

private fun trimTrailingFractionZeros(text: String): String {
    val dot = text.indexOf('.')
    if (dot < 0) return text
    var end = text.length
    while (end > dot + 1 && text[end - 1] == '0') end--
    return if (end == dot + 1) text.substring(0, dot) else text.substring(0, end)
}

private fun decimalDigitsMod(
    digits: String,
    divisor: Int,
): Int {
    var remainder = 0
    for (character in digits) remainder = (remainder * 10 + (character - '0')) % divisor
    return remainder
}
