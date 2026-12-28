package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountResult
import com.unifiedledger.domain.OriginalAmountSource
import com.unifiedledger.domain.OriginalAmountViolation
import com.unifiedledger.domain.parseExactDecimalLenient
import com.unifiedledger.domain.validateOriginalAmountInfo
import com.unifiedledger.domain.validateOriginalAmountInput

internal const val DARK_ORIGINAL_AMOUNT_DEFAULT_CURRENCY = "USD"
internal const val DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION = "2"
internal const val DARK_ORIGINAL_AMOUNT_DEFAULT_SETTLEMENT_CURRENCY = "CNY"

sealed interface DarkOriginalAmountFormResult {
    data object Absent : DarkOriginalAmountFormResult

    data class Valid(
        val info: OriginalAmountInfo,
    ) : DarkOriginalAmountFormResult

    data class Invalid(
        val message: String,
        val violation: OriginalAmountViolation? = null,
    ) : DarkOriginalAmountFormResult
}

internal fun darkOriginalAmountViolationMessage(violation: OriginalAmountViolation): String =
    when (violation) {
        OriginalAmountViolation.InvalidOriginalAmountText -> "原币金额格式不正确"
        OriginalAmountViolation.OriginalAmountPrecisionExceeded -> "原币金额小数位超过币种精度"
        OriginalAmountViolation.OriginalAmountMustBePositive -> "原币金额要大于 0"
        OriginalAmountViolation.SettlementAmountMustBePositive -> "来源结算金额要大于 0"
        OriginalAmountViolation.SameCurrencyNotAllowed -> "原币不能与结算币种相同"
        OriginalAmountViolation.ChannelTooLong -> "渠道名称过长（最多 64 个字符）"
        OriginalAmountViolation.NoteTooLong -> "原币备注过长（最多 200 个字符）"
        OriginalAmountViolation.ReferenceIdTooLong -> "凭证号过长（最多 128 个字符）"
        OriginalAmountViolation.InvalidQuotedRateText -> "汇率格式不正确"
        OriginalAmountViolation.QuotedRateDirectionRequired -> "填写汇率后需填写方向"
        OriginalAmountViolation.QuotedRateDirectionWithoutQuotedRate -> "未填写汇率时不能填写方向"
        OriginalAmountViolation.InvalidQuotedRateDirection -> "汇率方向格式不正确"
        OriginalAmountViolation.QuotedRateDirectionCurrencyMismatch -> "汇率方向与币种不一致"
        OriginalAmountViolation.QuotedRateDirectionRateMismatch -> "汇率方向中的汇率与填写不一致"
    }

internal fun darkMoneyInputText(money: Money): String {
    val minor = money.minorUnits
    val negative = minor < 0L
    val digits = if (negative) (-minor).toString() else minor.toString()
    val precision = money.currency.precision
    val body =
        if (precision == 0) {
            digits
        } else {
            val padded =
                if (digits.length <= precision) {
                    "0".repeat(precision + 1 - digits.length) + digits
                } else {
                    digits
                }
            padded.substring(0, padded.length - precision) + "." + padded.substring(padded.length - precision)
        }
    return (if (negative) "-" else "") + body
}

private fun darkCurrencyOrNull(
    code: String,
    precisionText: String,
): CurrencyUnit? {
    val normalizedCode = code.trim().uppercase()
    if (normalizedCode.isEmpty()) return null
    val precision = precisionText.trim().toIntOrNull() ?: return null
    if (precision !in 0..18) return null
    return try {
        CurrencyUnit(normalizedCode, precision)
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun darkOriginalAmountFormResult(
    originalAmountText: String,
    originalCurrencyCode: String,
    originalCurrencyPrecisionText: String,
    settlementAmountText: String,
    settlementCurrencyCode: String,
    settlementCurrencyPrecisionText: String,
    channel: String,
    quotedRateText: String,
    quotedRateDirection: String,
    source: OriginalAmountSource,
    note: String,
    referenceId: String,
): DarkOriginalAmountFormResult {
    val originalText = originalAmountText.trim()
    val settlementText = settlementAmountText.trim()
    val channelText = channel.trim()
    val rateText = quotedRateText.trim()
    val directionText = quotedRateDirection.trim()
    val noteText = note.trim()
    val referenceText = referenceId.trim()
    if (originalText.isEmpty()) {
        val hasOtherDraft =
            settlementText.isNotEmpty() ||
                channelText.isNotEmpty() ||
                rateText.isNotEmpty() ||
                directionText.isNotEmpty() ||
                noteText.isNotEmpty() ||
                referenceText.isNotEmpty()
        return if (hasOtherDraft) {
            DarkOriginalAmountFormResult.Invalid("请先填写原币金额")
        } else {
            DarkOriginalAmountFormResult.Absent
        }
    }
    val originalCurrency =
        darkCurrencyOrNull(originalCurrencyCode, originalCurrencyPrecisionText)
            ?: return DarkOriginalAmountFormResult.Invalid("原币币种或精度无效")
    val settlementMinorOrNull: Long?
    val settlementCurrency: CurrencyUnit
    if (settlementText.isEmpty()) {
        settlementMinorOrNull = null
        settlementCurrency = CurrencyUnit(DARK_ORIGINAL_AMOUNT_DEFAULT_SETTLEMENT_CURRENCY, 2)
    } else {
        val parsedSettlementCurrency =
            darkCurrencyOrNull(settlementCurrencyCode, settlementCurrencyPrecisionText)
                ?: return DarkOriginalAmountFormResult.Invalid("结算币种或精度无效")
        val minor =
            parseExactDecimalLenient(settlementText, parsedSettlementCurrency.precision)
                ?: return DarkOriginalAmountFormResult.Invalid("来源结算金额格式不正确")
        if (minor <= 0L) {
            val violation = OriginalAmountViolation.SettlementAmountMustBePositive
            return DarkOriginalAmountFormResult.Invalid(darkOriginalAmountViolationMessage(violation), violation)
        }
        settlementMinorOrNull = minor
        settlementCurrency = parsedSettlementCurrency
    }
    val result =
        validateOriginalAmountInput(
            originalMinorUnitsText = originalText,
            originalCurrency = originalCurrency,
            settlementMinorOrNull = settlementMinorOrNull,
            channel = channelText,
            quotedRateText = rateText,
            quotedRateDirection = directionText,
            source = source,
            note = noteText,
            referenceId = referenceText,
            settlementCurrency = settlementCurrency,
        )
    return when (result) {
        is OriginalAmountResult.Failure ->
            DarkOriginalAmountFormResult.Invalid(
                message = darkOriginalAmountViolationMessage(result.violation),
                violation = result.violation,
            )
        is OriginalAmountResult.Success ->
            when (val check = validateOriginalAmountInfo(result.value)) {
                is OriginalAmountResult.Failure ->
                    DarkOriginalAmountFormResult.Invalid(
                        message = darkOriginalAmountViolationMessage(check.violation),
                        violation = check.violation,
                    )
                is OriginalAmountResult.Success -> DarkOriginalAmountFormResult.Valid(result.value)
            }
    }
}
