package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.parseExactDecimal
import com.unifiedledger.domain.parseExactDecimalLenient
import com.unifiedledger.ui.formatMinorUnits

internal const val DARK_IMPORT_DEFAULT_AMOUNT_PRECISION = 2

/** Currency precision used by the dark import decision inputs; falls back to 2 only when the row omits it. */
internal fun darkImportAmountPrecision(row: ImportReviewRow): Int = row.currencyPrecision?.takeIf { it in 0..18 } ?: DARK_IMPORT_DEFAULT_AMOUNT_PRECISION

/** Exact integer-only conversion of minor units between two currency precisions. Null when not exact. */
internal fun darkNormalizeMinorPrecisionExact(
    amountMinor: Long,
    sourcePrecision: Int,
    targetPrecision: Int,
): Long? {
    if (sourcePrecision !in 0..18 || targetPrecision !in 0..18) return null
    if (amountMinor < 0L) return null
    if (targetPrecision >= sourcePrecision) {
        val factor = darkPowerOfTenOrNull(targetPrecision - sourcePrecision) ?: return null
        if (amountMinor != 0L && amountMinor > Long.MAX_VALUE / factor) return null
        return amountMinor * factor
    }
    val difference = sourcePrecision - targetPrecision
    if (amountMinor == 0L) return 0L
    if (difference > 18) return null
    val divisor = darkPowerOfTenOrNull(difference) ?: return null
    if (amountMinor % divisor != 0L) return null
    return amountMinor / divisor
}

private fun darkPowerOfTenOrNull(exponent: Int): Long? {
    if (exponent < 0) return null
    var result = 1L
    repeat(exponent) {
        if (result > Long.MAX_VALUE / 10L) return null
        result *= 10L
    }
    return result
}

/**
 * Parses one user amount text into exact minor units. Only exact decimal strings are accepted:
 * a short fraction is zero-padded, excess digits are accepted only when they are all zeros and
 * anything else (including a negative sign, exponent, comma or overflow) is rejected. Integer
 * Long arithmetic only — binary floating point is never involved. Zero is accepted by this
 * generic parser; the mixed-payment validation enforces its own strictly positive contract.
 */
internal fun darkParseExactMinorAmount(
    text: String,
    precision: Int,
): Long? {
    if (precision !in 0..18) return null
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.any { it == ' ' || it == '\t' || it == '\r' || it == '\n' }) return null
    if (trimmed.startsWith("-") || trimmed.startsWith("+")) return null
    val parsed = parseExactDecimal(trimmed, precision) ?: parseExactDecimalLenient(trimmed, precision)
    return parsed?.takeIf { it >= 0L }
}

/** Formatting fallback when only the integer minor leg value is present on a decision. */
internal fun darkLegAmountText(
    text: String,
    minorUnits: Long?,
    precision: Int,
): String =
    when {
        text.isNotBlank() -> text
        minorUnits != null && minorUnits >= 0L -> formatMinorUnits(minorUnits, precision)
        else -> ""
    }

internal enum class DarkMixedPaymentSplitError {
    MISSING,
    NEGATIVE_AMOUNT,
    INVALID_AMOUNT,
    NON_POSITIVE_AMOUNT,
    TOTAL_UNAVAILABLE,
    TOTAL_NOT_REPRESENTABLE,
    TARGET_PRECISION_UNAVAILABLE,
    SUM_MISMATCH,
}

internal data class DarkMixedPaymentSplit(
    val assetLegMinor: Long?,
    val creditLegMinor: Long?,
    val error: DarkMixedPaymentSplitError?,
) {
    val isValid: Boolean
        get() = error == null && assetLegMinor != null && creditLegMinor != null
}

internal fun darkMixedPaymentSplitErrorText(error: DarkMixedPaymentSplitError): String =
    when (error) {
        DarkMixedPaymentSplitError.MISSING -> "请填写两部分金额"
        DarkMixedPaymentSplitError.NEGATIVE_AMOUNT -> "金额不能为负数"
        DarkMixedPaymentSplitError.INVALID_AMOUNT -> "金额格式不正确"
        DarkMixedPaymentSplitError.NON_POSITIVE_AMOUNT -> "金额必须大于零"
        DarkMixedPaymentSplitError.TOTAL_UNAVAILABLE -> "明细总金额不可用"
        DarkMixedPaymentSplitError.TOTAL_NOT_REPRESENTABLE -> "明细总金额无法按目标账户精度精确转换"
        DarkMixedPaymentSplitError.TARGET_PRECISION_UNAVAILABLE -> "无法获取目标账户精度，请重新选择账户"
        DarkMixedPaymentSplitError.SUM_MISMATCH -> "两部分金额之和必须等于明细总金额"
    }

/**
 * Exact non-overflowing conservation check for the two mixed payment legs against the row total.
 * Mirrors the domain contract: total and both funding legs must be strictly positive.
 */
internal fun darkMixedLegsMatchTotal(
    assetLegMinor: Long,
    creditLegMinor: Long,
    totalMinor: Long,
): Boolean {
    if (assetLegMinor <= 0L || creditLegMinor <= 0L || totalMinor <= 0L) return false
    if (assetLegMinor > Long.MAX_VALUE - creditLegMinor) return false
    return assetLegMinor + creditLegMinor == totalMinor
}

/**
 * Evaluates the two mixed payment leg inputs against the row's total minor units. Both legs are
 * parsed at the target-account precision [precision]; [totalMinor] stays in [sourcePrecision]
 * and is converted exactly into [precision] before conservation is checked. The parsed legs are
 * returned even when only the sum check fails so the caller can keep the partial edit in its draft.
 */
internal fun darkEvaluateMixedPaymentSplit(
    totalMinor: Long?,
    assetText: String,
    creditText: String,
    precision: Int,
    sourcePrecision: Int = precision,
): DarkMixedPaymentSplit {
    if (precision !in 0..18 || sourcePrecision !in 0..18) {
        return DarkMixedPaymentSplit(null, null, DarkMixedPaymentSplitError.TARGET_PRECISION_UNAVAILABLE)
    }
    val assetTrimmed = assetText.trim()
    val creditTrimmed = creditText.trim()
    if (assetTrimmed.startsWith("-") || creditTrimmed.startsWith("-")) {
        return DarkMixedPaymentSplit(null, null, DarkMixedPaymentSplitError.NEGATIVE_AMOUNT)
    }
    val assetMinor = darkParseExactMinorAmount(assetText, precision)
    val creditMinor = darkParseExactMinorAmount(creditText, precision)
    if (assetTrimmed.isEmpty() || creditTrimmed.isEmpty()) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.MISSING)
    }
    if (assetMinor == null || creditMinor == null) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.INVALID_AMOUNT)
    }
    if (assetMinor <= 0L || creditMinor <= 0L) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.NON_POSITIVE_AMOUNT)
    }
    if (totalMinor == null) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.TOTAL_UNAVAILABLE)
    }
    if (totalMinor <= 0L) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.NON_POSITIVE_AMOUNT)
    }
    val targetTotalMinor =
        darkNormalizeMinorPrecisionExact(totalMinor, sourcePrecision, precision)
            ?: return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.TOTAL_NOT_REPRESENTABLE)
    if (targetTotalMinor <= 0L) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.NON_POSITIVE_AMOUNT)
    }
    if (!darkMixedLegsMatchTotal(assetMinor, creditMinor, targetTotalMinor)) {
        return DarkMixedPaymentSplit(assetMinor, creditMinor, DarkMixedPaymentSplitError.SUM_MISMATCH)
    }
    return DarkMixedPaymentSplit(assetMinor, creditMinor, error = null)
}

internal fun darkDecisionAssetLegText(
    decision: DarkImportConfirmDecision,
    precision: Int,
): String = darkLegAmountText(decision.assetLegAmountText, decision.assetLegMinor, precision)

internal fun darkDecisionCreditLegText(
    decision: DarkImportConfirmDecision,
    precision: Int,
): String = darkLegAmountText(decision.creditLegAmountText, decision.creditLegMinor, precision)

/** Resolves one decision leg: a non-blank text is always re-parsed exactly; blank falls back to minor. */
internal fun darkResolveDecisionLegMinor(
    text: String,
    minorUnits: Long?,
    precision: Int,
): Long? =
    if (text.isNotBlank()) {
        darkParseExactMinorAmount(text, precision)
    } else {
        minorUnits
    }

/** Resolves the mixed-payment target precision from the selected asset/credit accounts, or null. */
internal fun darkMixedTargetPrecision(
    accounts: List<DarkImportAccountOption>,
    decision: DarkImportConfirmDecision,
): Int? {
    val assetAccountId = decision.assetAccountId ?: return null
    val asset = accounts.firstOrNull { it.accountId == assetAccountId } ?: return null
    val precision = asset.currencyPrecision?.takeIf { it in 0..18 } ?: return null
    val creditAccountId = decision.creditLiabilityAccountId
    if (creditAccountId != null) {
        val credit = accounts.firstOrNull { it.accountId == creditAccountId }
        if (credit != null) {
            val creditPrecision = credit.currencyPrecision?.takeIf { it in 0..18 } ?: return null
            if (creditPrecision != precision) return null
        }
    }
    return precision
}

internal fun darkDecisionMixedSplit(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    targetPrecision: Int? = null,
): DarkMixedPaymentSplit {
    val sourcePrecision = darkImportAmountPrecision(item.row)
    val precision =
        targetPrecision?.takeIf { it in 0..18 }
            ?: return DarkMixedPaymentSplit(null, null, DarkMixedPaymentSplitError.TARGET_PRECISION_UNAVAILABLE)
    return darkEvaluateMixedPaymentSplit(
        totalMinor = item.row.amountMinor,
        assetText = darkDecisionAssetLegText(decision, precision),
        creditText = darkDecisionCreditLegText(decision, precision),
        precision = precision,
        sourcePrecision = sourcePrecision,
    )
}

/** Trims one original-transaction text input; blank clears the link. */
internal fun darkOriginalTransactionIdFromText(text: String): TransactionId? = text.trim().takeIf { it.isNotEmpty() }?.let(::TransactionId)
