package com.unifiedledger.ui.shell

import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.occurredAtLocalDateText

internal fun darkLendingMaskAmountText(
    text: String,
    masked: Boolean,
): String = if (masked) DARK_LENDING_MASKED_AMOUNT_TEXT else text

internal fun darkLendingAmountText(
    currency: CurrencyUnit,
    minorUnits: Long,
    masked: Boolean,
): String =
    if (masked) {
        DARK_LENDING_MASKED_AMOUNT_TEXT
    } else {
        "${formatMinorUnits(minorUnits, currency.precision)} ${currency.code}"
    }

internal fun darkLendingPositionBalanceText(
    position: LendingPositionView,
    masked: Boolean,
): String = darkLendingAmountText(position.currency, position.principalBalanceMinor, masked)

internal fun darkLendingHistoryLabel(entry: LendingPositionHistoryView): String =
    when (entry.behavior) {
        ManualLendingBehavior.LEND -> "${occurredAtLocalDateText(entry.occurredAt)} · 借出"
        ManualLendingBehavior.COLLECT -> "${occurredAtLocalDateText(entry.occurredAt)} · 收回"
    }

internal fun darkLendingHistoryValueText(
    entry: LendingPositionHistoryView,
    currency: CurrencyUnit,
    masked: Boolean,
): String = "${darkLendingAmountText(currency, entry.amountMinor, masked)} · 余额 ${darkLendingAmountText(currency, entry.principalBalanceAfterMinor, masked)}"
