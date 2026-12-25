package com.unifiedledger.ui.shell

import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.parseExactDecimal
import com.unifiedledger.domain.parseExactDecimalLenient
import com.unifiedledger.ui.TransactionEditOrigin

/**
 * Builds one ordinary correction request from the edit form. Amount parsing reuses the strict
 * exact-decimal parser followed by the lenient one (never binary floating point); the statistics
 * instant is carried from [origin] verbatim; the note is bounded by [ENTRY_NOTE_MAX_CODE_POINTS].
 */
internal fun darkCorrectionRequest(
    ledgerId: LedgerId,
    requestId: RequestId,
    origin: TransactionEditOrigin,
    amountText: String,
    categoryId: CategoryId?,
    fundingAccountId: AccountId?,
    note: String,
    fallbackCurrency: CurrencyUnit? = null,
): ExplicitlyConfirmedTransactionCorrection? {
    val currency = origin.currency ?: fallbackCurrency ?: return null
    val trimmed = amountText.trim()
    if (trimmed.isEmpty()) return null
    val minorUnits =
        parseExactDecimal(trimmed, currency.precision)
            ?: parseExactDecimalLenient(trimmed, currency.precision)
            ?: return null
    if (minorUnits <= 0L) return null
    val category = categoryId ?: return null
    val funding = fundingAccountId ?: return null
    if (darkCodePointCount(note) > ENTRY_NOTE_MAX_CODE_POINTS) return null
    return ExplicitlyConfirmedTransactionCorrection(
        ledgerId = ledgerId,
        requestId = requestId,
        transactionId = origin.transactionId,
        expectedCurrentVersionId = origin.currentVersionId,
        note = note.ifEmpty { null },
        statisticsAt = origin.statisticsAt,
        amount = Money.ofMinor(minorUnits, currency),
        categoryId = category,
        fundingAccountId = funding,
        confirmation = ExplicitManualSave,
    )
}
