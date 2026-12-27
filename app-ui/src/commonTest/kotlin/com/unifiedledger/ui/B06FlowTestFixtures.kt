package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkLedgerAmountLine
import com.unifiedledger.ui.shell.DarkLedgerDayGroup
import com.unifiedledger.ui.shell.DarkLedgerDaySummary
import com.unifiedledger.ui.shell.DarkLedgerEntryItem
import com.unifiedledger.ui.shell.DarkLedgerMonthData
import com.unifiedledger.ui.shell.DarkMonthlyCurrencySummary
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

internal val b06Cny = CurrencyUnit("CNY", 2)
internal val b06Usd = CurrencyUnit("USD", 2)

internal fun b06EntryItem(
    id: String,
    statisticsAt: String,
    occurredAt: String = statisticsAt,
    kind: TransactionKind? = TransactionKind.EXPENSE,
    title: String = id,
    amountMinor: Long? = -1_000L,
    currency: CurrencyUnit = b06Cny,
): DarkLedgerEntryItem {
    val statisticsInstant = Instant.parse(statisticsAt)
    val occurredInstant = Instant.parse(occurredAt)
    return DarkLedgerEntryItem(
        transactionId = TransactionId(id),
        statisticsAt = statisticsInstant,
        occurredAt = occurredInstant,
        title = title,
        kindLabel = if (kind == TransactionKind.ACCOUNT_TRANSFER) "转账" else "支出",
        categoryBadges = emptyList(),
        remainingBadgesText = null,
        hasUnclassified = false,
        amountLines =
            if (amountMinor == null) {
                emptyList()
            } else {
                listOf(DarkLedgerAmountLine(accountName = "银行卡", minorUnits = amountMinor, currency = currency))
            },
        amountAbsenceText = if (amountMinor == null) "—" else null,
        statisticsText = statisticsAt,
        occurredText = occurredAt,
        kind = kind,
    )
}

internal fun b06CurrencySummary(
    currency: CurrencyUnit = b06Cny,
    netExpenseMinorUnits: Long,
    transactionCount: Int = 1,
    ordinaryIncomeMinorUnits: Long = 0L,
    balanceMinorUnits: Long = ordinaryIncomeMinorUnits - netExpenseMinorUnits,
): DarkMonthlyCurrencySummary =
    DarkMonthlyCurrencySummary(
        currency = currency,
        ordinaryIncomeMinorUnits = ordinaryIncomeMinorUnits,
        netExpenseMinorUnits = netExpenseMinorUnits,
        balanceMinorUnits = balanceMinorUnits,
        transactionCount = transactionCount,
    )

internal fun b06DaySummary(
    date: LocalDate,
    currencies: List<DarkMonthlyCurrencySummary>,
    transactionCount: Int,
): DarkLedgerDaySummary =
    DarkLedgerDaySummary(
        date = date,
        currencies = currencies,
        transactionCount = transactionCount,
    )

internal fun b06MonthData(
    month: YearMonth,
    today: LocalDate,
    dayGroups: List<DarkLedgerDayGroup> = emptyList(),
    daySummaries: List<DarkLedgerDaySummary> = emptyList(),
    daySummariesKnown: Boolean = true,
    selectableMonths: List<YearMonth> = listOf(month),
    nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor? = null,
    total: Int = dayGroups.sumOf { it.items.size },
): DarkLedgerMonthData =
    DarkLedgerMonthData(
        month = month,
        currentMonth = YearMonth(today.year, today.month),
        selectableMonths = selectableMonths,
        summaries = emptyList(),
        budgetProgress = DarkBudgetReadState.Unset,
        dayGroups = dayGroups,
        total = total,
        nextCursor = nextCursor,
        daySummaries = daySummaries,
        daySummariesKnown = daySummariesKnown,
        today = today,
    )
