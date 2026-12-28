package com.unifiedledger.ui

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.P806AccountCurrencyTotal
import com.unifiedledger.application.P806CalendarCurrencyView
import com.unifiedledger.application.P806CalendarDaySnapshot
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarRequest
import com.unifiedledger.application.P806CalendarSnapshot
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806DrilldownRequest
import com.unifiedledger.application.P806DrilldownSnapshot
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.application.P806TransactionPage
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.YearPresence
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.CalendarDayData
import com.unifiedledger.ui.shell.CalendarReadFailure
import com.unifiedledger.ui.shell.CalendarReadGateway
import com.unifiedledger.ui.shell.CalendarReadResult
import com.unifiedledger.ui.shell.DarkLedgerAmountLine
import com.unifiedledger.ui.shell.DarkLedgerEntryItem
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

internal val calendarIncomeCnyId = AccountId("income-cny")
internal val calendarIncomeUsdId = AccountId("income-usd")
internal val calendarAssetBCnyId = AccountId("asset-b-cny")

internal fun calendarCatalogFor(targetLedgerId: LedgerId = darkInsightsLedgerId): LedgerCatalog =
    (
        LedgerCatalog.create(
            accounts =
                listOf(
                    Account(
                        id = darkInsightsExpenseCnyId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.EXPENSE,
                        currency = darkInsightsCny,
                        ownedByUser = false,
                        realAccount = false,
                        name = "餐饮",
                    ),
                    Account(
                        id = darkInsightsExpenseUsdId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.EXPENSE,
                        currency = darkInsightsUsd,
                        ownedByUser = false,
                        realAccount = false,
                        name = "餐饮美元",
                    ),
                    Account(
                        id = calendarIncomeCnyId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.INCOME,
                        currency = darkInsightsCny,
                        ownedByUser = false,
                        realAccount = false,
                        name = "工资",
                    ),
                    Account(
                        id = calendarIncomeUsdId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.INCOME,
                        currency = darkInsightsUsd,
                        ownedByUser = false,
                        realAccount = false,
                        name = "工资美元",
                    ),
                    Account(
                        id = darkInsightsAssetCnyId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.ASSET,
                        currency = darkInsightsCny,
                        ownedByUser = true,
                        realAccount = true,
                        name = "现金",
                    ),
                    Account(
                        id = calendarAssetBCnyId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.ASSET,
                        currency = darkInsightsCny,
                        ownedByUser = true,
                        realAccount = true,
                        name = "银行",
                    ),
                ),
            categories = emptyList(),
        ) as DomainResult.Success
    ).value

internal fun calendarExpenseTotal(
    amountMinor: Long,
    currency: CurrencyUnit = darkInsightsCny,
    accountId: AccountId = if (currency == darkInsightsUsd) darkInsightsExpenseUsdId else darkInsightsExpenseCnyId,
): P806AccountCurrencyTotal =
    P806AccountCurrencyTotal(
        accountId = accountId,
        currency = currency,
        positiveMinorUnits = amountMinor,
        refundMinorUnits = 0L,
        totalMinorUnits = amountMinor,
    )

internal fun calendarIncomeTotal(
    amountMinor: Long,
    currency: CurrencyUnit = darkInsightsCny,
    accountId: AccountId = if (currency == darkInsightsUsd) calendarIncomeUsdId else calendarIncomeCnyId,
): P806AccountCurrencyTotal =
    P806AccountCurrencyTotal(
        accountId = accountId,
        currency = currency,
        positiveMinorUnits = 0L,
        refundMinorUnits = -amountMinor,
        totalMinorUnits = -amountMinor,
    )

internal fun calendarDefaultDayWindow(index: Int): P806Window {
    val start = 1_000_000L + index.toLong() * 86_400_000_000_000L
    return P806Window(startEpochNanos = start, endEpochNanos = start + 86_399_999_999_999L)
}

internal fun calendarDaySnapshot(
    month: YearMonth,
    dayOfMonth: Int,
    totals: List<P806AccountCurrencyTotal> = emptyList(),
    transactionCount: Int = 0,
    window: P806Window? = null,
): P806CalendarDaySnapshot {
    val index = dayOfMonth - 1
    val date = month.firstDay.plus(index, DateTimeUnit.DAY)
    return P806CalendarDaySnapshot(
        date = date,
        window = window ?: calendarDefaultDayWindow(index),
        postingTotals = totals,
        transactionCount = transactionCount,
    )
}

internal fun calendarSnapshot(
    month: YearMonth,
    catalogVersion: Long = 7L,
    axis: List<CurrencyUnit> = listOf(darkInsightsCny),
    days: List<P806CalendarDaySnapshot>? = null,
    amountsByDay: Map<Int, List<P806AccountCurrencyTotal>> = emptyMap(),
    countsByDay: Map<Int, Int> = emptyMap(),
): P806CalendarSnapshot {
    val resolvedDays =
        days ?: (1..month.numberOfDays).map { dayOfMonth ->
            calendarDaySnapshot(
                month = month,
                dayOfMonth = dayOfMonth,
                totals = amountsByDay[dayOfMonth].orEmpty(),
                transactionCount = countsByDay[dayOfMonth] ?: 0,
            )
        }
    return P806CalendarSnapshot(
        catalogVersion = catalogVersion,
        month = month,
        currencyAxis = axis,
        days = resolvedDays,
    )
}

internal fun calendarEmptyView(
    month: YearMonth,
    currency: CurrencyUnit = darkInsightsCny,
): P806CalendarView =
    P806CalendarView(
        ledgerId = darkInsightsLedgerId,
        month = month,
        axis = listOf(currency),
        days =
            (0 until month.numberOfDays).map { index ->
                P806CalendarDayView(
                    date = month.firstDay.plus(index, DateTimeUnit.DAY),
                    window = calendarDefaultDayWindow(index),
                    currencies =
                        listOf(
                            P806CalendarCurrencyView(
                                currency = currency,
                                ordinaryIncomeMinorUnits = 0L,
                                netExpenseMinorUnits = 0L,
                            ),
                        ),
                    transactionCount = 0,
                )
            },
    )

internal fun calendarDrilldownSnapshot(
    window: P806Window,
    rows: List<LedgerEntryRow> = emptyList(),
    nextCursor: P806TransactionCursor? = null,
    totalCount: Int = rows.size,
    catalogVersion: Long = 7L,
): P806DrilldownSnapshot =
    P806DrilldownSnapshot(
        catalogVersion = catalogVersion,
        window = window,
        page = P806TransactionPage(rows = rows, nextCursor = nextCursor),
        totalCount = totalCount,
    )

internal fun calendarViewWithCurrencies(
    month: YearMonth,
    currencies: List<CurrencyUnit>,
    dayWindows: Map<Int, P806Window> = emptyMap(),
): P806CalendarView =
    P806CalendarView(
        ledgerId = darkInsightsLedgerId,
        month = month,
        axis = currencies,
        days =
            (1..month.numberOfDays).map { dayOfMonth ->
                P806CalendarDayView(
                    date = month.firstDay.plus(dayOfMonth - 1, DateTimeUnit.DAY),
                    window = dayWindows[dayOfMonth] ?: calendarDefaultDayWindow(dayOfMonth - 1),
                    currencies =
                        currencies.map { currency ->
                            P806CalendarCurrencyView(
                                currency = currency,
                                ordinaryIncomeMinorUnits = 0L,
                                netExpenseMinorUnits = 0L,
                            )
                        },
                    transactionCount = 0,
                )
            },
    )

internal open class CalendarFakeReadPort : DarkInsightsFakeReadPort() {
    var calendarAnswer: (P806CalendarRequest) -> P806SnapshotResult<P806CalendarSnapshot> = {
        error("calendar answer not configured")
    }
    val calendarRequests = mutableListOf<P806CalendarRequest>()
    var drilldownAnswer: (P806DrilldownRequest) -> P806SnapshotResult<P806DrilldownSnapshot> = {
        error("drilldown answer not configured")
    }
    val drilldownRequests = mutableListOf<P806DrilldownRequest>()

    override fun readCalendarSnapshot(request: P806CalendarRequest): P806SnapshotResult<P806CalendarSnapshot> {
        calendarRequests += request
        return calendarAnswer(request)
    }

    override fun readDrilldownSnapshot(request: P806DrilldownRequest): P806SnapshotResult<P806DrilldownSnapshot> {
        drilldownRequests += request
        return drilldownAnswer(request)
    }
}

internal fun calendarEntryItem(
    id: String,
    minorUnits: Long = 2_500L,
    currency: CurrencyUnit = darkInsightsCny,
    title: String = "测试交易",
    kindLabel: String = "支出",
): DarkLedgerEntryItem =
    DarkLedgerEntryItem(
        transactionId = TransactionId(id),
        statisticsAt = darkInsightsReadInstant,
        occurredAt = darkInsightsReadInstant,
        title = title,
        kindLabel = kindLabel,
        categoryBadges = emptyList(),
        remainingBadgesText = null,
        hasUnclassified = false,
        amountLines =
            listOf(
                DarkLedgerAmountLine(
                    accountName = "餐饮",
                    minorUnits = minorUnits,
                    currency = currency,
                ),
            ),
        amountAbsenceText = null,
        statisticsText = "2026-11-18",
        occurredText = "2026-11-18",
    )

internal class CalendarFakeGateway(
    var isAvailable: Boolean = true,
    override val ledgerId: LedgerId? = darkInsightsLedgerId,
) : CalendarReadGateway {
    override val available: Boolean get() = isAvailable

    val monthCalls = mutableListOf<YearMonth>()
    val dayCalls = mutableListOf<Pair<P806Window, P806TransactionCursor?>>()
    val yearCalls = mutableListOf<Int>()
    var monthAnswer: (suspend (YearMonth) -> CalendarReadResult<P806CalendarView>)? = null
    var dayAnswer: (suspend (P806Window, P806TransactionCursor?) -> CalendarReadResult<CalendarDayData>)? = null
    var yearAnswer: (suspend (Int) -> CalendarReadResult<YearPresence>)? = null
    var monthResult: CalendarReadResult<P806CalendarView> =
        CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
    var dayResult: CalendarReadResult<CalendarDayData> =
        CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
    var yearResult: CalendarReadResult<YearPresence> =
        CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)

    override suspend fun loadMonth(month: YearMonth): CalendarReadResult<P806CalendarView> {
        monthCalls += month
        val answer = monthAnswer
        return if (answer != null) answer(month) else monthResult
    }

    override suspend fun loadDay(
        window: P806Window,
        cursor: P806TransactionCursor?,
    ): CalendarReadResult<CalendarDayData> {
        dayCalls += window to cursor
        val answer = dayAnswer
        return if (answer != null) answer(window, cursor) else dayResult
    }

    override suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> {
        yearCalls += year
        val answer = yearAnswer
        return if (answer != null) answer(year) else yearResult
    }
}
