package com.unifiedledger.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OriginalAmountInfoTest {
    private val usd = CurrencyUnit("USD", 2)
    private val cny = CurrencyUnit("CNY", 2)
    private val jpy = CurrencyUnit("JPY", 0)

    @Test
    fun derivesExactReferenceRateFromOriginalAndPostedAmounts() {
        val originalAmount = Money.ofMinor(1_000, usd)
        val postedSettlementAmount = Money.ofMinor(7_235, cny)
        val before = postedSettlementAmount.minorUnits

        val rate = success(deriveReferenceRate(originalAmount, postedSettlementAmount))

        assertEquals("1447", rate.numerator)
        assertEquals("200", rate.denominator)
        assertEquals("7.235", rate.toPlainString())
        assertEquals(7235L, postedSettlementAmount.minorUnits)
        assertEquals(before, postedSettlementAmount.minorUnits)
        assertEquals("72.35 CNY", formatOriginalAmountMoneyText(postedSettlementAmount))

        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                ),
            )
        val summary = formatOriginalAmountSummary(info, postedSettlementAmount)
        assertEquals("72.35 CNY", summary.cnyPrimaryText)
        assertEquals("10.00 USD", summary.originalSecondaryText)
        assertEquals("金额推导", summary.rateSourceLabel)
        assertEquals("1 USD = 7.235 CNY", summary.derivedReferenceRateText)
        assertTrue(!summary.rateMismatch)
    }

    @Test
    fun derivedReferenceRateIsTaggedDerivedFromAmounts() {
        val originalAmount = Money.ofMinor(1_000, usd)
        val postedSettlementAmount = Money.ofMinor(7_235, cny)
        val info = OriginalAmountInfo(originalAmount = originalAmount)

        val observations = originalAmountRateObservations(info, postedSettlementAmount)

        assertEquals(1, observations.size)
        assertEquals(ExchangeRateSource.DERIVED_FROM_AMOUNTS, observations.single().source)
        assertEquals(ExactDecimalRate.parse("7.235"), observations.single().rate)
        assertEquals("1 USD = 7.235 CNY", observations.single().directionText)
    }

    @Test
    fun channelQuoteAndDerivedRateStayStrictlyDistinctWithSeparateSources() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                    quotedRateText = "7.200",
                    quotedRateDirection = "1 USD = 7.200 CNY",
                ),
            )
        val postedSettlementAmount = Money.ofMinor(7_235, cny)

        assertEquals(ExactDecimalRate.parse("7.200"), info.quotedRate)
        assertEquals("1 USD = 7.200 CNY", info.quotedRateDirection)
        assertEquals(ExactDecimalRate.parse("7.200"), ExactDecimalRate.parse("7.2"))
        assertEquals("7.200", info.quotedRate?.toFixedDecimalString(3))

        val observations = originalAmountRateObservations(info, postedSettlementAmount)
        assertEquals(2, observations.size)
        val channel = observations.single { it.source == ExchangeRateSource.CHANNEL_QUOTE }
        val derived = observations.single { it.source == ExchangeRateSource.DERIVED_FROM_AMOUNTS }
        assertEquals(ExactDecimalRate.parse("7.200"), channel.rate)
        assertEquals(ExactDecimalRate.parse("7.235"), derived.rate)
        assertNotEquals(channel.rate, derived.rate)
        assertEquals("1 USD = 7.200 CNY", channel.directionText)
        assertEquals("1 USD = 7.235 CNY", derived.directionText)

        val summary = formatOriginalAmountSummary(info, postedSettlementAmount)
        assertEquals(2, summary.rateLines.size)
        assertEquals(listOf("渠道报价", "金额推导"), summary.rateLines.map { it.sourceLabel })
        assertTrue(summary.rateMismatch)
        assertEquals("渠道报价 / 金额推导", summary.rateSourceLabel)
        assertEquals("1 USD = 7.200 CNY", summary.rateText)
        assertEquals("1 USD = 7.235 CNY", summary.derivedReferenceRateText)
    }

    @Test
    fun rejectsDecimalPlacesExceedingOriginalCurrencyPrecision() {
        val overPrecisionUsd =
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.005",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                ),
            )
        assertEquals(OriginalAmountViolation.OriginalAmountPrecisionExceeded, overPrecisionUsd)
        assertEquals(
            OriginalAmountViolation.OriginalAmountPrecisionExceeded,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.001",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                ),
            ),
        )
        assertEquals(
            OriginalAmountViolation.OriginalAmountPrecisionExceeded,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "100.5",
                    originalCurrency = jpy,
                    settlementMinorOrNull = 7_235L,
                ),
            ),
        )
        val accepted =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                ),
            )
        assertEquals(1_000L, accepted.originalAmount.minorUnits)
    }

    @Test
    fun rejectsZeroAndNegativeOriginalAmounts() {
        for (text in listOf("0.00", "0", "-0.01", "-10.00")) {
            assertEquals(
                OriginalAmountViolation.OriginalAmountMustBePositive,
                failure(
                    validateOriginalAmountInput(
                        originalMinorUnitsText = text,
                        originalCurrency = usd,
                        settlementMinorOrNull = 7_235L,
                    ),
                ),
            )
        }
        assertEquals(
            OriginalAmountViolation.SettlementAmountMustBePositive,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 0L,
                ),
            ),
        )
    }

    @Test
    fun missingCnySettlementStaysPendingAndNeverBackCalculatesFromQuote() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = null,
                    quotedRateText = "7.235",
                    quotedRateDirection = "1 USD = 7.235 CNY",
                ),
            )

        assertNull(info.sourceReportedSettlementAmount)
        assertEquals(OriginalAmountSettlementStatus.PENDING_SETTLEMENT, info.settlementStatus)
        assertEquals(ExactDecimalRate.parse("7.235"), info.quotedRate)
        assertEquals(1_000L, info.originalAmount.minorUnits)

        val summary = formatOriginalAmountSummary(info, null)
        assertEquals("待结算", summary.cnyPrimaryText)
        assertEquals("10.00 USD", summary.originalSecondaryText)
        assertEquals(OriginalAmountSettlementStatus.PENDING_SETTLEMENT, summary.settlementStatus)
        assertNull(summary.derivedReferenceRateText)
        assertEquals(1, summary.rateLines.size)
        assertEquals("渠道报价", summary.rateLines.single().sourceLabel)
        assertNull(originalAmountRateObservations(info, null).firstOrNull { it.source == ExchangeRateSource.DERIVED_FROM_AMOUNTS })
    }

    @Test
    fun rejectsSameCurrencyAsSettlement() {
        assertEquals(
            OriginalAmountViolation.SameCurrencyNotAllowed,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = cny,
                    settlementMinorOrNull = 1_000L,
                ),
            ),
        )
        success(
            validateOriginalAmountInput(
                originalMinorUnitsText = "10.00",
                originalCurrency = usd,
                settlementMinorOrNull = 7_235L,
            ),
        )
    }

    @Test
    fun canonicalEncodeDecodeRoundtripsAndSensitiveFieldsChangeTheString() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                    channel = "  携程  ",
                    quotedRateText = "7.200",
                    quotedRateDirection = "1 USD = 7.200 CNY",
                    source = OriginalAmountSource.CHANNEL_STATEMENT,
                    note = "住宿|备注=第一行%",
                    referenceId = "ref-001",
                ),
            )
        assertEquals("携程", info.channel)

        val encoded = assertNotNull(encodeOriginalAmountCanonical(info))
        assertEquals(info, decodeOriginalAmountCanonical(encoded))
        assertTrue(originalAmountCanonicalEqual(info, decodeOriginalAmountCanonical(encoded)))

        assertNotEquals(encoded, encodeOriginalAmountCanonical(info.copy(channel = "飞猪")))
        assertNotEquals(
            encoded,
            encodeOriginalAmountCanonical(info.copy(originalAmount = Money.ofMinor(1_001, usd))),
        )
        assertNotEquals(encoded, encodeOriginalAmountCanonical(info.copy(quotedRate = ExactDecimalRate.parse("7.201"))))
        assertNotEquals(encoded, encodeOriginalAmountCanonical(info.copy(source = OriginalAmountSource.USER_ENTERED)))
        assertNotEquals(encoded, encodeOriginalAmountCanonical(info.copy(note = "另一条")))
        assertNotEquals(encoded, encodeOriginalAmountCanonical(info.copy(referenceId = "ref-002")))
        assertTrue(originalAmountCanonicalEqual(info, info.copy()))
    }

    @Test
    fun canonicalEncodingKeepsNullBackwardCompatibleAndRoundtripsSpecialText() {
        assertNull(encodeOriginalAmountCanonical(null))
        assertNull(decodeOriginalAmountCanonical(null))
        assertNull(decodeOriginalAmountCanonical(""))
        assertNull(decodeOriginalAmountCanonical("   "))

        val info =
            OriginalAmountInfo(
                originalAmount = Money.ofMinor(1_000, usd),
                note = "含|管道=符号%\n换行~",
            )
        val roundtripped = decodeOriginalAmountCanonical(encodeOriginalAmountCanonical(info))
        assertEquals(info, roundtripped)
        assertNull(roundtripped?.sourceReportedSettlementAmount)
        assertEquals(OriginalAmountSettlementStatus.PENDING_SETTLEMENT, roundtripped?.settlementStatus)
    }

    @Test
    fun largeAmountsDeriveWithoutLongOverflow() {
        val rate =
            success(
                deriveReferenceRate(
                    Money.ofMinor(Long.MAX_VALUE, usd),
                    Money.ofMinor(Long.MAX_VALUE, cny),
                ),
            )
        assertEquals("1", rate.toPlainString())
        assertEquals(rate.numerator, rate.denominator)

        val scale18 = CurrencyUnit("XAU", 18)
        val scale18Alt = CurrencyUnit("XAG", 18)
        assertEquals(
            "1",
            success(deriveReferenceRate(Money.ofMinor(Long.MAX_VALUE, scale18), Money.ofMinor(Long.MAX_VALUE, scale18Alt))).toPlainString(),
        )
        val largeText = "90000000000000000.00"
        val largeInfo =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = largeText,
                    originalCurrency = usd,
                    settlementMinorOrNull = Long.MAX_VALUE,
                ),
            )
        assertEquals(9_000_000_000_000_000_000L, largeInfo.originalAmount.minorUnits)
        assertEquals(
            OriginalAmountViolation.InvalidOriginalAmountText,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "99999999999999999999.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 1L,
                ),
            ),
        )
    }

    @Test
    fun validatesChannelBoundsAndTrimsBlankToNull() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    channel = "  ",
                ),
            )
        assertNull(info.channel)
        assertEquals(
            OriginalAmountViolation.ChannelTooLong,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    channel = "长".repeat(ORIGINAL_AMOUNT_CHANNEL_MAX_LENGTH + 1),
                ),
            ),
        )
    }

    @Test
    fun quotedRateRequiresAnExplicitCurrencyDirection() {
        assertEquals(
            OriginalAmountViolation.QuotedRateDirectionRequired,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    quotedRateText = "7.235",
                ),
            ),
        )
        assertEquals(
            OriginalAmountViolation.QuotedRateDirectionWithoutQuotedRate,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    quotedRateDirection = "1 USD = 7.235 CNY",
                ),
            ),
        )
        assertEquals(
            OriginalAmountViolation.QuotedRateDirectionCurrencyMismatch,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    quotedRateText = "7.235",
                    quotedRateDirection = "1 EUR = 7.235 CNY",
                ),
            ),
        )
        assertEquals(
            OriginalAmountViolation.QuotedRateDirectionRateMismatch,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    quotedRateText = "7.235",
                    quotedRateDirection = "1 USD = 7.236 CNY",
                ),
            ),
        )
        val pairForm =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    quotedRateText = "7.235",
                    quotedRateDirection = "USD/CNY",
                ),
            )
        assertEquals("1 USD = 7.235 CNY", pairForm.quotedRateDirection)
    }

    @Test
    fun exactDecimalRateNormalizesAndRejectsNonPositiveValues() {
        assertEquals(ExactDecimalRate.parse("7.200"), ExactDecimalRate.parse("7.2"))
        assertEquals(ExactDecimalRate.parse("7.235"), ExactDecimalRate.ofRatio(7_235, 1_000))
        assertEquals("7.235", ExactDecimalRate.ofRatio(7_235, 1_000)?.toPlainString())
        assertNull(ExactDecimalRate.parse("0"))
        assertNull(ExactDecimalRate.parse("-1"))
        assertNull(ExactDecimalRate.parse("abc"))
        assertNull(ExactDecimalRate.ofRatio(0, 1))
        assertEquals("0.5", ExactDecimalRate.ofRatio(1, 2)?.toPlainString())
        assertEquals("0.333333", ExactDecimalRate.ofRatio(1, 3)?.toPlainString(6))
    }

    @Test
    fun canonicalReadPathRejectsInvalidQuotedRateDirection() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                    quotedRateText = "7.235",
                    quotedRateDirection = "1 USD = 7.235 CNY",
                ),
            )
        success(validateOriginalAmountInfo(info))

        val reversed = info.copy(quotedRateDirection = "1 CNY = 7.235 USD")
        assertEquals(
            OriginalAmountViolation.QuotedRateDirectionCurrencyMismatch,
            failure(validateOriginalAmountInfo(reversed)),
        )
        assertNull(decodeOriginalAmountCanonical(encodeOriginalAmountCanonical(reversed)))

        val contradictory = info.copy(quotedRateDirection = "1 USD = 7.236 CNY")
        assertEquals(
            OriginalAmountViolation.QuotedRateDirectionRateMismatch,
            failure(validateOriginalAmountInfo(contradictory)),
        )
        assertNull(decodeOriginalAmountCanonical(encodeOriginalAmountCanonical(contradictory)))

        val arbitrary = info.copy(quotedRateDirection = "7.235")
        assertEquals(
            OriginalAmountViolation.InvalidQuotedRateDirection,
            failure(validateOriginalAmountInfo(arbitrary)),
        )
        assertNull(decodeOriginalAmountCanonical(encodeOriginalAmountCanonical(arbitrary)))
    }

    @Test
    fun pairFormDirectionUsesExactTinyRateRendering() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    quotedRateText = "0.0000000000001",
                    quotedRateDirection = "USD/CNY",
                ),
            )
        assertEquals("1 USD = 0.0000000000001 CNY", info.quotedRateDirection)
        assertEquals("0.0000000000001", info.quotedRate?.toExactString())
        assertNotEquals("1 USD = 0 CNY", info.quotedRateDirection)
        val third = assertNotNull(ExactDecimalRate.ofRatio(1, 3))
        assertEquals("1 USD = 1/3 CNY", formatExchangeRateDirection(third, "USD", "CNY"))
    }

    @Test
    fun currencyComparisonIsCaseInsensitiveAndPendingCnyIsRejected() {
        val lowercaseCny = CurrencyUnit("cny", 2)
        assertEquals(
            OriginalAmountViolation.SameCurrencyNotAllowed,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = lowercaseCny,
                    settlementMinorOrNull = 1_000L,
                ),
            ),
        )
        assertEquals(
            OriginalAmountViolation.SameCurrencyNotAllowed,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = lowercaseCny,
                    settlementMinorOrNull = null,
                ),
            ),
        )
        val pendingCny = OriginalAmountInfo(originalAmount = Money.ofMinor(1_000, lowercaseCny))
        assertEquals(OriginalAmountViolation.SameCurrencyNotAllowed, failure(validateOriginalAmountInfo(pendingCny)))
        assertEquals(
            OriginalAmountViolation.SameCurrencyNotAllowed,
            failure(
                deriveReferenceRate(
                    Money.ofMinor(100, CurrencyUnit("usd", 2)),
                    Money.ofMinor(100, CurrencyUnit("USD", 2)),
                ),
            ),
        )
    }

    @Test
    fun pendingSettlementCurrencyRuleMatchesCanonicalDecoding() {
        assertEquals(
            OriginalAmountViolation.SameCurrencyNotAllowed,
            failure(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = cny,
                    settlementMinorOrNull = null,
                    settlementCurrency = usd,
                ),
            ),
        )

        val pendingUsd =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = null,
                    settlementCurrency = usd,
                ),
            )
        val decoded = assertNotNull(decodeOriginalAmountCanonical(encodeOriginalAmountCanonical(pendingUsd)))
        assertEquals(pendingUsd, decoded)
        success(validateOriginalAmountInfo(decoded))
    }

    @Test
    fun canonicalDecodeRejectsOverlongRateDigitsBeforeGcd() {
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                    quotedRateText = "7.235",
                    quotedRateDirection = "1 USD = 7.235 CNY",
                ),
            )
        val encoded = assertNotNull(encodeOriginalAmountCanonical(info))
        val huge = "9".repeat(100_000)
        val hugeEncoded = encoded.replace("quotedRate=1447/200", "quotedRate=" + huge + "/1")
        assertNotEquals(encoded, hugeEncoded)
        assertNull(decodeOriginalAmountCanonical(hugeEncoded))
        assertNull(ExactDecimalRate.fromDigitRatio(huge, "1"))
        assertNull(ExactDecimalRate.fromDigitRatio("1", huge))
    }

    @Test
    fun zeroDenominatorRateIsRejected() {
        assertNull(ExactDecimalRate.fromDigitRatio("1", "0"))
        assertNull(ExactDecimalRate.fromDigitRatio("1", "000"))
        assertNull(ExactDecimalRate.ofRatio(1, 0))
        val info =
            success(
                validateOriginalAmountInput(
                    originalMinorUnitsText = "10.00",
                    originalCurrency = usd,
                    settlementMinorOrNull = 7_235L,
                    quotedRateText = "7.235",
                    quotedRateDirection = "1 USD = 7.235 CNY",
                ),
            )
        val encoded = assertNotNull(encodeOriginalAmountCanonical(info))
        assertNull(decodeOriginalAmountCanonical(encoded.replace("quotedRate=1447/200", "quotedRate=1/0")))
    }
}

private inline fun <reified T> success(result: OriginalAmountResult<T>): T = assertIs<OriginalAmountResult.Success<T>>(result).value

private fun failure(result: OriginalAmountResult<*>): OriginalAmountViolation = assertIs<OriginalAmountResult.Failure>(result).violation
