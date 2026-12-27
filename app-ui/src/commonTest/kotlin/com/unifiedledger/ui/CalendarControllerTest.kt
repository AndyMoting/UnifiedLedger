package com.unifiedledger.ui

import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.application.P806Window
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.CalendarController
import com.unifiedledger.ui.shell.CalendarDayData
import com.unifiedledger.ui.shell.CalendarDayPage
import com.unifiedledger.ui.shell.CalendarDisplayMode
import com.unifiedledger.ui.shell.CalendarMonthAmountsResult
import com.unifiedledger.ui.shell.CalendarMonthResult
import com.unifiedledger.ui.shell.CalendarReadFailure
import com.unifiedledger.ui.shell.CalendarReadResult
import com.unifiedledger.ui.shell.calendarMonthAmounts
import com.unifiedledger.ui.shell.calendarReadFailureMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CalendarControllerTest {
    @Test
    fun defaultModeIsExpenseAndAMonthLoadSelectsTheFirstAxisCurrency() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(calendarViewWithCurrencies(month, listOf(darkInsightsUsd)))
            }
            val controller = CalendarController(gateway, initialMonth = month)
            assertEquals(CalendarDisplayMode.EXPENSE, controller.mode)
            assertNull(controller.selectedDate)
            assertEquals(CalendarDayPage.Empty, controller.dayPage)
            assertNull(controller.currency)

            controller.loadMonth()
            val ready = assertIs<CalendarMonthResult.Ready>(controller.monthResult)
            assertEquals(month, ready.view.month)
            assertEquals(darkInsightsUsd, controller.currency)
            assertEquals(listOf(month), gateway.monthCalls)
        }

    @Test
    fun selectDayUsesTheExactWindowAndPageOneCursorAndViewsDoNotReadTheGateway() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val dayWindow = P806Window(startEpochNanos = 555_000L, endEpochNanos = 999_000L)
            val nextCursor = P806TransactionCursor(statisticsAtEpochNanos = 100L, transactionId = "tx-1")
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(
                        month = month,
                        currencies = listOf(darkInsightsCny, darkInsightsUsd),
                        dayWindows = mapOf(18 to dayWindow),
                    ),
                )
            }
            gateway.dayAnswer = { window, cursor ->
                assertEquals(dayWindow, window)
                assertNull(cursor)
                CalendarReadResult.Ready(
                    CalendarDayData(
                        ledgerId = darkInsightsLedgerId,
                        window = window,
                        rows = listOf(calendarEntryItem("tx-1")),
                        totalCount = 1,
                        nextCursor = nextCursor,
                    ),
                )
            }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.loadMonth()
            controller.selectDate(LocalDate(2026, 11, 18))
            assertEquals(CalendarDayPage.Loading, controller.dayPage)
            controller.loadSelectedDay()
            val rows = assertIs<CalendarDayPage.Rows>(controller.dayPage)
            assertEquals(listOf("tx-1"), rows.rows.map { item -> item.transactionId.value })
            assertEquals(nextCursor, rows.cursor)
            assertEquals(1, gateway.monthCalls.size)
            assertEquals(1, gateway.dayCalls.size)
            assertEquals(dayWindow, gateway.dayCalls.single().first)
            assertNull(gateway.dayCalls.single().second)

            val loadedPage = controller.dayPage
            controller.selectDate(LocalDate(2026, 11, 18))
            controller.loadSelectedDay()
            assertSame(loadedPage, controller.dayPage)
            assertEquals(1, gateway.dayCalls.size)

            controller.selectMode(CalendarDisplayMode.INCOME)
            controller.selectCurrency(darkInsightsUsd)
            controller.selectCurrency(CurrencyUnit("EUR", 2))
            assertEquals(CalendarDisplayMode.INCOME, controller.mode)
            assertEquals(darkInsightsUsd, controller.currency)
            assertEquals(1, gateway.monthCalls.size)
            assertEquals(1, gateway.dayCalls.size)
            assertSame(loadedPage, controller.dayPage)
        }

    @Test
    fun latePreviousMonthResponseNeverOverwritesTheCurrentMonth() =
        runBlocking {
            val october = YearMonth(2026, 10)
            val november = YearMonth(2026, 11)
            val octoberResponse = CompletableDeferred<CalendarReadResult<P806CalendarView>>()
            val novemberResponse = CompletableDeferred<CalendarReadResult<P806CalendarView>>()
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                when (requested) {
                    october -> octoberResponse.await()
                    november -> novemberResponse.await()
                    else -> error("unexpected month $requested")
                }
            }
            val controller = CalendarController(gateway, initialMonth = october)
            val octoberJob = launch { controller.loadMonth() }
            yield()
            assertEquals(listOf(october), gateway.monthCalls)
            controller.selectMonth(november)
            val novemberJob = launch { controller.loadMonth() }
            yield()
            assertEquals(listOf(october, november), gateway.monthCalls)

            val novemberView = calendarViewWithCurrencies(november, listOf(darkInsightsCny))
            val octoberView = calendarViewWithCurrencies(october, listOf(darkInsightsCny))
            novemberResponse.complete(CalendarReadResult.Ready(novemberView))
            novemberJob.join()
            assertEquals(november, controller.month)
            assertEquals(novemberView, assertIs<CalendarMonthResult.Ready>(controller.monthResult).view)

            octoberResponse.complete(CalendarReadResult.Ready(octoberView))
            octoberJob.join()
            assertEquals(november, controller.month)
            assertEquals(novemberView, assertIs<CalendarMonthResult.Ready>(controller.monthResult).view)
        }

    @Test
    fun latePreviousDayResponseNeverOverwritesTheCurrentSelection() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val window18 = P806Window(startEpochNanos = 18_000L, endEpochNanos = 19_000L)
            val window19 = P806Window(startEpochNanos = 19_000L, endEpochNanos = 20_000L)
            val response18 = CompletableDeferred<CalendarReadResult<CalendarDayData>>()
            val response19 = CompletableDeferred<CalendarReadResult<CalendarDayData>>()
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(
                        month = month,
                        currencies = listOf(darkInsightsCny),
                        dayWindows = mapOf(18 to window18, 19 to window19),
                    ),
                )
            }
            gateway.dayAnswer = { window, _ ->
                when (window) {
                    window18 -> response18.await()
                    window19 -> response19.await()
                    else -> error("unexpected window $window")
                }
            }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.loadMonth()
            controller.selectDate(LocalDate(2026, 11, 18))
            val day18Job = launch { controller.loadSelectedDay() }
            yield()
            assertEquals(1, gateway.dayCalls.size)
            controller.selectDate(LocalDate(2026, 11, 19))
            val day19Job = launch { controller.loadSelectedDay() }
            yield()
            assertEquals(2, gateway.dayCalls.size)

            response19.complete(
                CalendarReadResult.Ready(
                    CalendarDayData(
                        ledgerId = darkInsightsLedgerId,
                        window = window19,
                        rows = listOf(calendarEntryItem("tx-19")),
                        totalCount = 1,
                        nextCursor = null,
                    ),
                ),
            )
            day19Job.join()
            response18.complete(
                CalendarReadResult.Ready(
                    CalendarDayData(
                        ledgerId = darkInsightsLedgerId,
                        window = window18,
                        rows = listOf(calendarEntryItem("tx-18")),
                        totalCount = 1,
                        nextCursor = null,
                    ),
                ),
            )
            day18Job.join()
            assertEquals(LocalDate(2026, 11, 19), controller.selectedDate)
            val rows = assertIs<CalendarDayPage.Rows>(controller.dayPage)
            assertEquals(listOf("tx-19"), rows.rows.map { item -> item.transactionId.value })
        }

    @Test
    fun returningToTheSameMonthStillRejectsAnOlderInFlightResponse() =
        runBlocking {
            val january = YearMonth(2026, 1)
            val february = YearMonth(2026, 2)
            val januaryBefore = CompletableDeferred<CalendarReadResult<P806CalendarView>>()
            val februaryResponse = CompletableDeferred<CalendarReadResult<P806CalendarView>>()
            val januaryAfter = CompletableDeferred<CalendarReadResult<P806CalendarView>>()
            var januaryCall = 0
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                when (requested) {
                    january -> {
                        januaryCall += 1
                        if (januaryCall == 1) januaryBefore.await() else januaryAfter.await()
                    }
                    february -> februaryResponse.await()
                    else -> error("unexpected month $requested")
                }
            }
            val controller = CalendarController(gateway, initialMonth = january)
            val firstJanuaryJob = launch { controller.loadMonth() }
            yield()
            controller.selectMonth(february)
            val februaryJob = launch { controller.loadMonth() }
            yield()
            controller.selectMonth(january)
            val secondJanuaryJob = launch { controller.loadMonth() }
            yield()
            assertEquals(listOf(january, february, january), gateway.monthCalls)

            val januaryView = calendarViewWithCurrencies(january, listOf(darkInsightsCny))
            val staleJanuaryView = calendarViewWithCurrencies(january, listOf(darkInsightsUsd))
            val februaryView = calendarViewWithCurrencies(february, listOf(darkInsightsCny))
            januaryAfter.complete(CalendarReadResult.Ready(januaryView))
            secondJanuaryJob.join()
            assertEquals(januaryView, assertIs<CalendarMonthResult.Ready>(controller.monthResult).view)

            januaryBefore.complete(CalendarReadResult.Ready(staleJanuaryView))
            firstJanuaryJob.join()
            februaryResponse.complete(CalendarReadResult.Ready(februaryView))
            februaryJob.join()
            assertEquals(january, controller.month)
            assertEquals(januaryView, assertIs<CalendarMonthResult.Ready>(controller.monthResult).view)
        }

    @Test
    fun rapidForwardThenBackMonthSteppingAdvancesTheReloadKeyAndReloadsTheReturnedMonth() =
        runBlocking {
            val january = YearMonth(2026, 1)
            val february = YearMonth(2026, 2)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                CalendarReadResult.Ready(calendarViewWithCurrencies(requested, listOf(darkInsightsCny)))
            }
            val controller = CalendarController(gateway, initialMonth = january)
            val initialReloadKey = controller.monthReloadKey

            controller.stepMonth(1)
            assertEquals(february, controller.month)
            assertEquals(initialReloadKey + 1, controller.monthReloadKey)
            controller.stepMonth(-1)
            assertEquals(january, controller.month)
            assertEquals(initialReloadKey + 2, controller.monthReloadKey)
            assertEquals(CalendarMonthResult.Loading, controller.monthResult)

            // The month equals the first composition again; only the changed reload key restarts
            // the screen's LaunchedEffect instead of discarding this load as stale.
            controller.loadMonth()
            assertEquals(january, assertIs<CalendarMonthResult.Ready>(controller.monthResult).view.month)
            assertEquals(listOf(january), gateway.monthCalls)
        }

    @Test
    fun pageTwoFailurePreservesTheFirstPageAndRetryAppendsTheSecondPage() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val dayWindow = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L)
            val nextCursor = P806TransactionCursor(statisticsAtEpochNanos = 10L, transactionId = "tx-1")
            val secondPageRow = calendarEntryItem("tx-2")
            var dayAnswerIndex = 0
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(month, listOf(darkInsightsCny), mapOf(18 to dayWindow)),
                )
            }
            gateway.dayAnswer = { window, cursor ->
                when (dayAnswerIndex++) {
                    0 -> {
                        assertNull(cursor)
                        CalendarReadResult.Ready(
                            CalendarDayData(
                                ledgerId = darkInsightsLedgerId,
                                window = window,
                                rows = listOf(calendarEntryItem("tx-1")),
                                totalCount = 2,
                                nextCursor = nextCursor,
                            ),
                        )
                    }
                    1 -> {
                        assertEquals(nextCursor, cursor)
                        CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
                    }
                    else -> {
                        assertEquals(nextCursor, cursor)
                        CalendarReadResult.Ready(
                            CalendarDayData(
                                ledgerId = darkInsightsLedgerId,
                                window = window,
                                rows = listOf(secondPageRow),
                                totalCount = 2,
                                nextCursor = null,
                            ),
                        )
                    }
                }
            }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.loadMonth()
            controller.selectDate(LocalDate(2026, 11, 18))
            controller.loadSelectedDay()
            assertIs<CalendarDayPage.Rows>(controller.dayPage)
            assertTrue(controller.requestMoreSelectedDay())
            assertIs<CalendarDayPage.LoadingMore>(controller.dayPage)
            controller.loadSelectedDay()
            val failed = assertIs<CalendarDayPage.Failed>(controller.dayPage)
            assertEquals(calendarReadFailureMessage(CalendarReadFailure.READ_FAILED), failed.message)
            assertEquals(nextCursor, failed.retryCursor)
            assertEquals(nextCursor, failed.cursor)
            assertEquals(1, failed.rows.size)
            assertEquals(2, failed.totalCount)

            controller.retrySelectedDay()
            assertIs<CalendarDayPage.LoadingMore>(controller.dayPage)
            controller.loadSelectedDay()
            val rows = assertIs<CalendarDayPage.Rows>(controller.dayPage)
            assertEquals(listOf("tx-1", "tx-2"), rows.rows.map { item -> item.transactionId.value })
            assertEquals(2, rows.totalCount)
            assertNull(rows.cursor)
            assertEquals(listOf(null, nextCursor, nextCursor), gateway.dayCalls.map { call -> call.second })
        }

    @Test
    fun writeInvalidationKeepsMonthSelectionFiltersAndRestartsAtPageOne() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val dayWindow = P806Window(startEpochNanos = 2_000L, endEpochNanos = 3_000L)
            val nextCursor = P806TransactionCursor(statisticsAtEpochNanos = 20L, transactionId = "tx-1")
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(
                        month = month,
                        currencies = listOf(darkInsightsCny, darkInsightsUsd),
                        dayWindows = mapOf(18 to dayWindow),
                    ),
                )
            }
            gateway.dayAnswer = { window, cursor ->
                if (cursor == null) {
                    CalendarReadResult.Ready(
                        CalendarDayData(
                            ledgerId = darkInsightsLedgerId,
                            window = window,
                            rows = listOf(calendarEntryItem("tx-1")),
                            totalCount = 2,
                            nextCursor = nextCursor,
                        ),
                    )
                } else {
                    CalendarReadResult.Ready(
                        CalendarDayData(
                            ledgerId = darkInsightsLedgerId,
                            window = window,
                            rows = listOf(calendarEntryItem("tx-2")),
                            totalCount = 2,
                            nextCursor = null,
                        ),
                    )
                }
            }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.loadMonth()
            controller.selectDate(LocalDate(2026, 11, 18))
            controller.loadSelectedDay()
            assertIs<CalendarDayPage.Rows>(controller.dayPage)
            controller.selectMode(CalendarDisplayMode.INCOME)
            controller.selectCurrency(darkInsightsUsd)
            val monthReloadBefore = controller.monthReloadKey
            val dayReloadBefore = controller.dayReloadKey

            controller.invalidateAfterWrite()
            assertEquals(month, controller.month)
            assertEquals(LocalDate(2026, 11, 18), controller.selectedDate)
            assertEquals(CalendarDisplayMode.INCOME, controller.mode)
            assertEquals(darkInsightsUsd, controller.currency)
            assertEquals(CalendarMonthResult.Loading, controller.monthResult)
            assertEquals(CalendarDayPage.Loading, controller.dayPage)
            assertEquals(monthReloadBefore + 1, controller.monthReloadKey)
            assertEquals(dayReloadBefore + 1, controller.dayReloadKey)

            controller.loadMonth()
            assertEquals(darkInsightsUsd, controller.currency)
            controller.loadSelectedDay()
            val rows = assertIs<CalendarDayPage.Rows>(controller.dayPage)
            assertNull(gateway.dayCalls.last().second)
            assertEquals(nextCursor, rows.cursor)
            assertEquals(1, rows.rows.size)
        }

    @Test
    fun cancellationPropagatesFromMonthAndDayReadsWithoutTurningIntoFailure() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ -> throw CancellationException("cancelled") }
            val controller = CalendarController(gateway, initialMonth = month)
            assertFailsWith<CancellationException> { controller.loadMonth() }
            assertEquals(CalendarMonthResult.Loading, controller.monthResult)

            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(
                        month = month,
                        currencies = listOf(darkInsightsCny),
                        dayWindows = mapOf(18 to P806Window(5_000L, 6_000L)),
                    ),
                )
            }
            controller.loadMonth()
            assertIs<CalendarMonthResult.Ready>(controller.monthResult)
            controller.selectDate(LocalDate(2026, 11, 18))
            gateway.dayAnswer = { _, _ -> throw CancellationException("cancelled") }
            assertFailsWith<CancellationException> { controller.loadSelectedDay() }
            assertEquals(CalendarDayPage.Loading, controller.dayPage)
        }

    @Test
    fun wrongLedgerReadyMonthIsRejectedAsInvalidPayload() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            val wrongLedgerView =
                calendarViewWithCurrencies(month, listOf(darkInsightsCny)).copy(ledgerId = darkInsightsOtherLedgerId)
            gateway.monthAnswer = { _ -> CalendarReadResult.Ready(wrongLedgerView) }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.loadMonth()
            val failed = assertIs<CalendarMonthResult.Failed>(controller.monthResult)
            assertEquals(
                calendarReadFailureMessage(CalendarReadFailure.INVALID_PAYLOAD),
                failed.message,
            )
        }

    @Test
    fun emptyDayIsEmptyAndReadFailureIsFailedWithPageOneRetry(): Unit =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(
                        month = month,
                        currencies = listOf(darkInsightsCny),
                        dayWindows =
                            mapOf(
                                18 to P806Window(8_000L, 9_000L),
                                19 to P806Window(9_000L, 10_000L),
                            ),
                    ),
                )
            }
            gateway.dayAnswer = { window, _ ->
                CalendarReadResult.Ready(
                    CalendarDayData(
                        ledgerId = darkInsightsLedgerId,
                        window = window,
                        rows = emptyList(),
                        totalCount = 0,
                        nextCursor = null,
                    ),
                )
            }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.loadMonth()
            controller.selectDate(LocalDate(2026, 11, 18))
            controller.loadSelectedDay()
            assertEquals(CalendarDayPage.Empty, controller.dayPage)

            controller.selectDate(LocalDate(2026, 11, 19))
            gateway.dayAnswer = { _, _ ->
                CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
            }
            controller.loadSelectedDay()
            val failed = assertIs<CalendarDayPage.Failed>(controller.dayPage)
            assertEquals(calendarReadFailureMessage(CalendarReadFailure.READ_FAILED), failed.message)
            assertNull(failed.retryCursor)
            assertTrue(failed.rows.isEmpty())
            assertEquals(0, failed.totalCount)

            controller.retrySelectedDay()
            assertEquals(CalendarDayPage.Loading, controller.dayPage)
            controller.loadSelectedDay()
            assertIs<CalendarDayPage.Failed>(controller.dayPage)
        }

    @Test
    fun restoredSelectedDateAndCurrencyCodeAreAppliedAfterMonthBecomesReady() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(month, listOf(darkInsightsCny, darkInsightsUsd)),
                )
            }
            val controller =
                CalendarController(
                    gateway = gateway,
                    initialMonth = month,
                    initialSelectedDate = LocalDate(2026, 11, 18),
                    initialCurrencyCode = "USD",
                )
            assertEquals(LocalDate(2026, 11, 18), controller.selectedDate)
            assertEquals(CalendarDayPage.Loading, controller.dayPage)
            controller.loadMonth()
            assertEquals(darkInsightsUsd, controller.currency)
        }

    @Test
    fun emptyAxisClearsCurrencyWithoutLosingPreferenceForALaterMonth() =
        runBlocking {
            val november = YearMonth(2026, 11)
            val december = YearMonth(2026, 12)
            val january = YearMonth(2027, 1)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                val axis =
                    when (requested) {
                        november -> listOf(darkInsightsCny)
                        december -> emptyList()
                        january -> listOf(darkInsightsUsd, darkInsightsCny)
                        else -> error("unexpected month $requested")
                    }
                CalendarReadResult.Ready(calendarViewWithCurrencies(requested, axis))
            }
            val controller =
                CalendarController(
                    gateway = gateway,
                    initialMonth = november,
                    initialCurrencyCode = "CNY",
                    initialCurrencyPrecision = 2,
                )
            controller.loadMonth()
            assertEquals(darkInsightsCny, controller.currency)

            controller.selectMonth(december)
            controller.loadMonth()
            val decemberReady = assertIs<CalendarMonthResult.Ready>(controller.monthResult)
            assertNull(controller.currency)
            assertEquals(
                CalendarMonthAmountsResult.Unavailable,
                calendarMonthAmounts(decemberReady.view, controller.currency),
            )
            controller.selectCurrency(darkInsightsCny)
            assertNull(controller.currency)

            controller.selectMonth(january)
            controller.loadMonth()
            assertIs<CalendarMonthResult.Ready>(controller.monthResult)
            assertEquals(darkInsightsCny, controller.currency)
        }

    @Test
    fun restoredCurrencyIdentityKeepsPrecisionWhenCodesCollide() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val zeroPrecision = CurrencyUnit("CNY", 0)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(calendarViewWithCurrencies(month, listOf(darkInsightsCny, zeroPrecision)))
            }
            val preciseController =
                CalendarController(
                    gateway = gateway,
                    initialMonth = month,
                    initialCurrencyCode = "CNY",
                    initialCurrencyPrecision = 0,
                )
            preciseController.loadMonth()
            assertEquals(zeroPrecision, preciseController.currency)

            val legacyController =
                CalendarController(
                    gateway = gateway,
                    initialMonth = month,
                    initialCurrencyCode = "CNY",
                )
            legacyController.loadMonth()
            assertEquals(darkInsightsCny, legacyController.currency)
        }

    @Test
    fun selectingACurrencyOutsideTheCurrentAxisIsIgnored() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ ->
                CalendarReadResult.Ready(calendarViewWithCurrencies(month, listOf(darkInsightsUsd)))
            }
            val controller = CalendarController(gateway, initialMonth = month)
            controller.selectCurrency(darkInsightsCny)
            assertNull(controller.currency)
            controller.loadMonth()
            assertEquals(darkInsightsUsd, controller.currency)
            controller.selectCurrency(darkInsightsCny)
            assertEquals(darkInsightsUsd, controller.currency)
        }

    @Test
    fun explicitPreferredCurrencyWinsOverFallbackWhenItReturnsAlongsideFallback() =
        runBlocking {
            val november = YearMonth(2026, 11)
            val december = YearMonth(2026, 12)
            val january = YearMonth(2027, 1)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                val axis =
                    when (requested) {
                        november -> listOf(darkInsightsCny, darkInsightsUsd)
                        december -> listOf(darkInsightsCny)
                        january -> listOf(darkInsightsCny, darkInsightsUsd)
                        else -> error("unexpected month $requested")
                    }
                CalendarReadResult.Ready(calendarViewWithCurrencies(requested, axis))
            }
            val controller =
                CalendarController(
                    gateway = gateway,
                    initialMonth = november,
                    initialCurrencyCode = "USD",
                    initialCurrencyPrecision = 2,
                )
            controller.loadMonth()
            assertEquals(darkInsightsUsd, controller.currency)

            // The preferred currency is unavailable: the axis fallback becomes active, while the
            // explicit preference stays USD separately from the fallback current currency.
            controller.selectMonth(december)
            controller.loadMonth()
            assertIs<CalendarMonthResult.Ready>(controller.monthResult)
            assertEquals(darkInsightsCny, controller.currency)
            assertEquals("USD", controller.preferredCurrencyCode)
            assertEquals(2, controller.preferredCurrencyPrecision)

            // USD returns alongside the fallback CNY and must be restored over the current check.
            controller.selectMonth(january)
            controller.loadMonth()
            assertIs<CalendarMonthResult.Ready>(controller.monthResult)
            assertEquals(darkInsightsUsd, controller.currency)
        }

    @Test
    fun explicitPreferredPrecisionOutranksFallbackCurrencyWithTheSameCode() =
        runBlocking {
            val november = YearMonth(2026, 11)
            val december = YearMonth(2026, 12)
            val january = YearMonth(2027, 1)
            val zeroPrecision = CurrencyUnit("CNY", 0)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                val axis =
                    when (requested) {
                        november -> listOf(darkInsightsCny, zeroPrecision)
                        december -> listOf(darkInsightsCny)
                        january -> listOf(darkInsightsCny, zeroPrecision)
                        else -> error("unexpected month $requested")
                    }
                CalendarReadResult.Ready(calendarViewWithCurrencies(requested, axis))
            }
            val controller =
                CalendarController(
                    gateway = gateway,
                    initialMonth = november,
                    initialCurrencyCode = "CNY",
                    initialCurrencyPrecision = 0,
                )
            controller.loadMonth()
            assertEquals(zeroPrecision, controller.currency)

            controller.selectMonth(december)
            controller.loadMonth()
            assertEquals(darkInsightsCny, controller.currency)

            controller.selectMonth(january)
            controller.loadMonth()
            assertEquals(zeroPrecision, controller.currency)
        }

    @Test
    fun isReadyMonthMatchesOnlyTheCurrentLedgerGenerationAndMonth() =
        runBlocking {
            val november = YearMonth(2026, 11)
            val december = YearMonth(2026, 12)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                CalendarReadResult.Ready(calendarViewWithCurrencies(requested, listOf(darkInsightsCny)))
            }
            val controller = CalendarController(gateway, initialRecoveryGeneration = 3L, initialMonth = november)
            assertEquals(false, controller.isReadyMonth(darkInsightsLedgerId, 3L, november))
            controller.loadMonth()
            assertTrue(controller.isReadyMonth(darkInsightsLedgerId, 3L, november))
            assertFalse(controller.isReadyMonth(darkInsightsOtherLedgerId, 3L, november))
            assertFalse(controller.isReadyMonth(darkInsightsLedgerId, 4L, november))
            assertFalse(controller.isReadyMonth(darkInsightsLedgerId, 3L, december))

            controller.selectMonth(december)
            assertFalse(controller.isReadyMonth(darkInsightsLedgerId, 3L, december))
            controller.loadMonth()
            assertTrue(controller.isReadyMonth(darkInsightsLedgerId, 3L, december))

            controller.updateIdentity(darkInsightsOtherLedgerId, 4L)
            assertFalse(controller.isReadyMonth(darkInsightsOtherLedgerId, 4L, december))
        }
}
