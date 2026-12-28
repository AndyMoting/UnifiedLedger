package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.unit.Density
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DarkLedgerTabFocusNavigationComposeTest {
    private val january = YearMonth(2026, 1)
    private val february = YearMonth(2026, 2)
    private val targetDate = LocalDate(2026, 1, 31)

    @Test
    fun newerMonthOnlyNavigationSupersedesAndClearsThePendingFocusedDay() {
        val januaryGate = CompletableDeferred<Unit>()
        val gateway = FocusNavigationGateway()
        gateway.monthAnswer = { month ->
            if (month == january) {
                januaryGate.await()
                DarkLedgerMonthResult.Loaded(monthData(january))
            } else {
                DarkLedgerMonthResult.Loaded(monthData(february))
            }
        }
        val requestedMonth = mutableStateOf<YearMonth?>(january)
        val requestedFocusDate = mutableStateOf<LocalDate?>(targetDate)
        val monthChangeRequests = mutableListOf<YearMonth>()
        var consumed = 0
        val scene =
            ImageComposeScene(
                width = 380,
                height = 720,
                density = Density(1f),
                coroutineContext = Dispatchers.Unconfined,
            ) {
                FocusNavigationHost(
                    gateway = gateway,
                    requestedMonth = requestedMonth,
                    requestedFocusDate = requestedFocusDate,
                    onRequestedMonthChange = { month ->
                        monthChangeRequests += month
                        requestedMonth.value = month
                    },
                    onFocusConsumed = {
                        consumed += 1
                        requestedFocusDate.value = null
                    },
                )
            }
        try {
            settle(scene)
            assertTrue(gateway.monthCalls.contains(january), "January load should be pending when navigation is interrupted")

            // A newer month-only navigation to February arrives while the January focused-day load is pending.
            requestedMonth.value = february
            settle(scene)
            assertTrue(monthChangeRequests.isEmpty(), "the stale focused day must never yank the ledger back to January")
            assertEquals(february, requestedMonth.value)
            assertEquals(1, consumed, "the superseded focused-day request must be consumed/cleared")
            assertNull(requestedFocusDate.value)
        } finally {
            januaryGate.complete(Unit)
            scene.close()
        }
    }

    @Test
    fun focusedDayOutsideTheMonthlyFirstPageStillOpensByItsOwnDayRead() {
        val gateway = FocusNavigationGateway()
        val pageOneCursor = LedgerCurrentStateReadPort.LedgerFlowCursor(statisticsAtEpochNanos = 123L, transactionId = "tx-next")
        val pageOneItem = focusedDayItem("tx-page-one", "首页流水", LocalDate(2026, 1, 1))
        val targetItem = focusedDayItem("tx-target-day", "目标日流水", targetDate)
        gateway.monthAnswer = { month ->
            DarkLedgerMonthResult.Loaded(
                monthData(
                    month = month ?: january,
                    items = listOf(pageOneItem),
                    nextCursor = pageOneCursor,
                    today = targetDate,
                ),
            )
        }
        gateway.dayAnswer = { date ->
            if (date == targetDate) {
                DarkLedgerPageResult.Loaded(listOf(targetItem), null)
            } else {
                DarkLedgerPageResult.Loaded(emptyList(), null)
            }
        }
        val requestedMonth = mutableStateOf<YearMonth?>(january)
        val requestedFocusDate = mutableStateOf<LocalDate?>(targetDate)
        var consumed = 0
        val scene =
            ImageComposeScene(
                width = 380,
                height = 720,
                density = Density(1f),
                coroutineContext = Dispatchers.Unconfined,
            ) {
                FocusNavigationHost(
                    gateway = gateway,
                    requestedMonth = requestedMonth,
                    requestedFocusDate = requestedFocusDate,
                    onRequestedMonthChange = { month -> requestedMonth.value = month },
                    onFocusConsumed = {
                        consumed += 1
                        requestedFocusDate.value = null
                    },
                )
            }
        try {
            settle(scene)
            assertEquals(listOf(targetDate), gateway.dayCalls, "the target day outside page 1 must load via the focused-day read")
            assertEquals(1, consumed, "the delivered focused-day request must be consumed once the target month lands")
            assertNull(requestedFocusDate.value)
            assertNotNull(
                scene.findTextContaining("目标日流水"),
                "the focused day outside monthly page 1 must render its rows; texts=${scene.allNodes().flatMap { node -> node.exactTexts() }}",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun failedTargetMonthClearsThePendingFocusedDayInsteadOfStrandingIt() {
        val gateway = FocusNavigationGateway()
        gateway.monthAnswer = { _ -> DarkLedgerMonthResult.Unavailable("读取失败") }
        val requestedMonth = mutableStateOf<YearMonth?>(january)
        val requestedFocusDate = mutableStateOf<LocalDate?>(targetDate)
        var consumed = 0
        val scene =
            ImageComposeScene(
                width = 380,
                height = 720,
                density = Density(1f),
                coroutineContext = Dispatchers.Unconfined,
            ) {
                FocusNavigationHost(
                    gateway = gateway,
                    requestedMonth = requestedMonth,
                    requestedFocusDate = requestedFocusDate,
                    onRequestedMonthChange = { month -> requestedMonth.value = month },
                    onFocusConsumed = {
                        consumed += 1
                        requestedFocusDate.value = null
                    },
                )
            }
        try {
            settle(scene)
            assertEquals(1, consumed, "a terminal target-month failure must clear the pending focused-day request")
            assertNull(requestedFocusDate.value)
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun FocusNavigationHost(
        gateway: DarkLedgerReadGateway,
        requestedMonth: androidx.compose.runtime.MutableState<YearMonth?>,
        requestedFocusDate: androidx.compose.runtime.MutableState<LocalDate?>,
        onRequestedMonthChange: (YearMonth) -> Unit,
        onFocusConsumed: () -> Unit,
    ) {
        DarkLedgerTheme(darkTheme = true) {
            DarkLedgerTabScreen(
                readGateway = gateway,
                dataVersion = 1,
                onOpenTransaction = {},
                requestedMonth = requestedMonth.value,
                onRequestedMonthChange = onRequestedMonthChange,
                requestedFocusDate = requestedFocusDate.value,
                onRequestedFocusDateConsumed = onFocusConsumed,
            )
        }
    }

    private class FocusNavigationGateway : DarkLedgerReadGateway {
        val monthCalls = mutableListOf<YearMonth?>()
        val dayCalls = mutableListOf<LocalDate>()
        var monthAnswer: suspend (YearMonth?) -> DarkLedgerMonthResult = { month ->
            DarkLedgerMonthResult.Loaded(monthData(month ?: YearMonth(2026, 1)))
        }
        var dayAnswer: suspend (LocalDate) -> DarkLedgerPageResult = { DarkLedgerPageResult.Loaded(emptyList(), null) }

        override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult {
            monthCalls += month
            return monthAnswer(month)
        }

        override suspend fun loadNextLedgerPage(
            month: YearMonth,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Loaded(emptyList(), null)

        override suspend fun loadLedgerDay(
            date: LocalDate,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        ): DarkLedgerPageResult {
            dayCalls += date
            return dayAnswer(date)
        }

        override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult = DarkTransactionDetailResult.Unavailable("unused")

        override suspend fun voidTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun recheckVoid(
            requestId: RequestId,
            snapshot: TransactionVoidRequestSnapshot,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun loadAssets(): DarkAssetsResult = DarkAssetsResult.Unavailable("unused")
    }
}

private fun monthData(
    month: YearMonth,
    items: List<DarkLedgerEntryItem> = emptyList(),
    nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor? = null,
    today: LocalDate = month.firstDay,
): DarkLedgerMonthData {
    val groups = items.groupBy { item -> item.statisticsDate }
    return DarkLedgerMonthData(
        month = month,
        currentMonth = month,
        selectableMonths = listOf(month),
        summaries = emptyList(),
        budgetProgress = DarkBudgetReadState.Unset,
        dayGroups = groups.map { (date, groupItems) -> DarkLedgerDayGroup(date, groupItems) },
        total = items.size + if (nextCursor != null) 1 else 0,
        nextCursor = nextCursor,
        daySummaries = groups.map { (date, groupItems) -> DarkLedgerDaySummary(date, emptyList(), groupItems.size) },
        daySummariesKnown = true,
        today = today,
    )
}

private fun focusedDayItem(
    id: String,
    title: String,
    date: LocalDate,
): DarkLedgerEntryItem {
    val instant = Instant.parse("${date.year}-${date.monthNumber.toString().padStart(2, '0')}-${date.dayOfMonth.toString().padStart(2, '0')}T04:00:00Z")
    return DarkLedgerEntryItem(
        transactionId = TransactionId(id),
        statisticsAt = instant,
        occurredAt = instant,
        title = title,
        kindLabel = "支出",
        categoryBadges = emptyList(),
        remainingBadgesText = null,
        hasUnclassified = false,
        amountLines = emptyList(),
        amountAbsenceText = null,
        statisticsText = date.toString(),
        occurredText = date.toString(),
    )
}
