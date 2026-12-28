package com.unifiedledger.ui

import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogConsumerSession
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.application.P806Window
import com.unifiedledger.ui.shell.CalendarReadCapture
import com.unifiedledger.ui.shell.CalendarReadFailure
import com.unifiedledger.ui.shell.CalendarReadResult
import com.unifiedledger.ui.shell.LedgerLeaseCalendarGateway
import com.unifiedledger.ui.shell.calendarDrilldownAvailable
import com.unifiedledger.ui.shell.landCalendarReadOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CalendarReadGatewayTest {
    @Test
    fun loadMonthReadsOnePortRequestAndKeepsAxisDaysAndAmounts() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val port = CalendarFakeReadPort()
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            port.calendarAnswer = { request ->
                P806SnapshotResult.Success(
                    calendarSnapshot(
                        month = request.month,
                        catalogVersion = 7L,
                        axis = listOf(darkInsightsCny, darkInsightsUsd),
                        amountsByDay =
                            mapOf(
                                18 to
                                    listOf(
                                        calendarExpenseTotal(2_500L),
                                        calendarIncomeTotal(2_000L),
                                        calendarExpenseTotal(1_000L, darkInsightsUsd),
                                    ),
                            ),
                    ),
                )
            }
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            assertTrue(gateway.available)
            assertEquals(darkInsightsLedgerId, gateway.ledgerId)

            val ready = readyValue(gateway.loadMonth(month))
            assertEquals(month, ready.month)
            assertEquals(listOf(darkInsightsCny, darkInsightsUsd), ready.axis)
            assertEquals(month.numberOfDays, ready.days.size)
            val day = ready.days.first { current -> current.date == LocalDate(2026, 11, 18) }
            assertEquals(2_500L, day.currencies.first { row -> row.currency == darkInsightsCny }.netExpenseMinorUnits)
            assertEquals(2_000L, day.currencies.first { row -> row.currency == darkInsightsCny }.ordinaryIncomeMinorUnits)
            assertEquals(1_000L, day.currencies.first { row -> row.currency == darkInsightsUsd }.netExpenseMinorUnits)
            assertEquals(0L, day.currencies.first { row -> row.currency == darkInsightsUsd }.ordinaryIncomeMinorUnits)

            assertEquals(1, port.calendarRequests.size)
            val requested = port.calendarRequests.single()
            assertEquals(month, requested.month)
            assertEquals(7L, requested.expectedCatalogVersion)
            assertEquals(darkInsightsLedgerId, requested.ledgerId)
        }

    @Test
    fun leapFebruaryReturnsTwentyNineDaysAndDrilldownCarriesTheExactWindowAndCursor() =
        runBlocking {
            val month = YearMonth(2024, 2)
            val leapWindow = P806Window(startEpochNanos = 123_000L, endEpochNanos = 456_000L)
            val port = CalendarFakeReadPort()
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            port.calendarAnswer = { request ->
                P806SnapshotResult.Success(
                    calendarSnapshot(
                        month = request.month,
                        catalogVersion = 7L,
                        days =
                            (1..29).map { dayOfMonth ->
                                calendarDaySnapshot(
                                    month = request.month,
                                    dayOfMonth = dayOfMonth,
                                    window = if (dayOfMonth == 29) leapWindow else null,
                                )
                            },
                    ),
                )
            }
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            val ready = readyValue(gateway.loadMonth(month))
            assertEquals(29, ready.days.size)
            assertEquals(LocalDate(2024, 2, 29), ready.days.last().date)
            assertEquals(leapWindow, ready.days.last().window)

            val cursor = P806TransactionCursor(statisticsAtEpochNanos = 111L, transactionId = "tx-1")
            val nextCursor = P806TransactionCursor(statisticsAtEpochNanos = 222L, transactionId = "tx-2")
            port.drilldownAnswer = { request ->
                P806SnapshotResult.Success(
                    calendarDrilldownSnapshot(
                        window = request.window,
                        rows = listOf(darkInsightsExpenseRow("tx-9", darkInsightsReadInstant, 2_500L)),
                        nextCursor = nextCursor,
                        totalCount = 2,
                        catalogVersion = 7L,
                    ),
                )
            }
            val dayReady = readyValue(gateway.loadDay(leapWindow, cursor))
            assertEquals(leapWindow, dayReady.window)
            assertEquals(2, dayReady.totalCount)
            assertEquals(nextCursor, dayReady.nextCursor)
            assertEquals(1, dayReady.rows.size)
            assertEquals(1, port.drilldownRequests.size)
            val requested = port.drilldownRequests.single()
            assertEquals(leapWindow, requested.window)
            assertEquals(cursor, requested.cursor)
            assertEquals(7L, requested.expectedCatalogVersion)
            assertEquals(darkInsightsLedgerId, requested.ledgerId)
        }

    @Test
    fun unmountedCalendarIsUnavailableWithoutCallingThePort() =
        runBlocking {
            val port = CalendarFakeReadPort()
            val setup =
                darkInsightsSessionSetup(
                    port = port,
                    catalog = calendarCatalogFor(),
                    withClock = false,
                )
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            assertFalse(gateway.available)
            val monthFailure = failed(gateway.loadMonth(YearMonth(2026, 11)))
            assertEquals(CalendarReadFailure.UNAVAILABLE, monthFailure)
            val dayFailure = failed(gateway.loadDay(calendarDefaultDayWindow(0)))
            assertEquals(CalendarReadFailure.UNAVAILABLE, dayFailure)
            assertTrue(port.calendarRequests.isEmpty())
            assertTrue(port.drilldownRequests.isEmpty())
        }

    @Test
    fun dayDrilldownRequiresTheDrilldownSurfaceNotJustTheCalendarSurface() =
        runBlocking {
            assertTrue(calendarDrilldownAvailable(LedgerSurfaces(p806Calendar = true, p806Drilldown = true)))
            assertFalse(calendarDrilldownAvailable(LedgerSurfaces(p806Calendar = true, p806Drilldown = false)))
            assertFalse(calendarDrilldownAvailable(LedgerSurfaces(p806Calendar = false, p806Drilldown = true)))
            assertFalse(calendarDrilldownAvailable(LedgerSurfaces()))

            val port = CalendarFakeReadPort()
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkInsightsOwnerWithRecordedLeaseDepths(setup.facade, depths)
            val surface = LedgerSurfaces(p806Calendar = true, p806Drilldown = false)
            val gateway = LedgerLeaseCalendarGateway(scope, surfacesOverride = { surface })
            assertTrue(gateway.available)
            assertEquals(
                CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE),
                gateway.loadDay(calendarDefaultDayWindow(0)),
            )
            assertTrue(depths.isEmpty(), "the drilldown guard must return before opening the operation lease")
            assertEquals(0, owner.inFlightLeaseCount)
            assertTrue(port.drilldownRequests.isEmpty())
        }

    @Test
    fun catalogAdvanceDuringReadLandingIsTypedCatalogUpdated() =
        runBlocking {
            val port = CalendarFakeReadPort()
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            val sessionHolder = arrayOfNulls<CatalogConsumerSession>(1)
            val readerHolder = arrayOfNulls<DarkInsightsAuthorityReader>(1)
            port.calendarAnswer = { request ->
                val reader = readerHolder[0] ?: error("reader not initialized")
                val session = sessionHolder[0] ?: error("session not initialized")
                reader.current = CatalogAuthority(darkInsightsLedgerId, calendarCatalogFor(), 8L)
                session.refresh()
                P806SnapshotResult.Success(calendarSnapshot(month = request.month, catalogVersion = 7L))
            }
            sessionHolder[0] = setup.session
            readerHolder[0] = setup.reader
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            assertEquals(CalendarReadFailure.CATALOG_UPDATED, failed(gateway.loadMonth(YearMonth(2026, 11))))
        }

    @Test
    fun landingGuardRejectsStaleGenerationAndCatalogAndMapsNotReady() {
        val capture =
            CalendarReadCapture(
                generation = 1,
                catalogVersion = 7L,
                result = CalendarReadResult.Ready(calendarEmptyView(YearMonth(2026, 11))),
            )
        val staleGeneration =
            landCalendarReadOutcome(
                outcome = LeaseOutcome.Completed(generation = 1, value = capture),
                isCurrentGeneration = { false },
                currentCatalogVersion = 7L,
                unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
            )
        assertEquals(CalendarReadFailure.GENERATION_CHANGED, failed(staleGeneration))

        val staleCatalog =
            landCalendarReadOutcome(
                outcome = LeaseOutcome.Completed(generation = 1, value = capture),
                isCurrentGeneration = { true },
                currentCatalogVersion = 8L,
                unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
            )
        assertEquals(CalendarReadFailure.CATALOG_UPDATED, failed(staleCatalog))

        val skippedFailure =
            landCalendarReadOutcome(
                outcome = LeaseOutcome.Completed(generation = 1, value = capture.copy(result = CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED))),
                isCurrentGeneration = { false },
                currentCatalogVersion = 7L,
                unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
            )
        assertEquals(CalendarReadFailure.GENERATION_CHANGED, failed(skippedFailure))

        val notReadyOutcome: LeaseOutcome<CalendarReadCapture<P806CalendarView>> = LeaseOutcome.NotReady
        val notReady =
            landCalendarReadOutcome(
                outcome = notReadyOutcome,
                isCurrentGeneration = { true },
                currentCatalogVersion = 7L,
                unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
            )
        assertEquals(CalendarReadFailure.UNAVAILABLE, failed(notReady))
    }

    @Test
    fun emptyDayAndEmptyMonthAreReadyValuesWhileReadFailureIsTyped() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val port = CalendarFakeReadPort()
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            port.calendarAnswer = { request ->
                P806SnapshotResult.Success(calendarSnapshot(month = request.month, axis = emptyList(), catalogVersion = 7L))
            }
            val window = calendarDefaultDayWindow(0)
            port.drilldownAnswer = { request ->
                P806SnapshotResult.Success(
                    calendarDrilldownSnapshot(window = request.window, rows = emptyList(), totalCount = 0, catalogVersion = 7L),
                )
            }
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            val emptyMonth = readyValue(gateway.loadMonth(month))
            assertTrue(emptyMonth.axis.isEmpty())
            assertEquals(month.numberOfDays, emptyMonth.days.size)
            assertTrue(emptyMonth.days.all { day -> day.currencies.isEmpty() })
            val emptyDay = readyValue(gateway.loadDay(window))
            assertTrue(emptyDay.rows.isEmpty())
            assertEquals(0, emptyDay.totalCount)
            assertNull(emptyDay.nextCursor)

            port.calendarAnswer = { P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable) }
            assertEquals(CalendarReadFailure.READ_FAILED, failed(gateway.loadMonth(month)))
            port.drilldownAnswer = { P806SnapshotResult.Failed(P806SnapshotFailure.MissingProjection) }
            assertEquals(CalendarReadFailure.INVALID_PAYLOAD, failed(gateway.loadDay(window)))
        }

    @Test
    fun invalidPayloadsAreRejectedForAnotherLedgerDuplicateAxisShortMonthAndWrongWindow() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val otherLedgerSetup =
                darkInsightsSessionSetup(
                    port = CalendarFakeReadPort(),
                    targetLedgerId = darkInsightsOtherLedgerId,
                    catalog = calendarCatalogFor(darkInsightsOtherLedgerId),
                )
            val otherPort = otherLedgerSetup.port as CalendarFakeReadPort
            otherPort.calendarAnswer = { request ->
                P806SnapshotResult.Success(calendarSnapshot(month = request.month, catalogVersion = 7L))
            }
            val otherGateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(otherLedgerSetup.facade))
            assertEquals(CalendarReadFailure.INVALID_PAYLOAD, failed(otherGateway.loadMonth(month)))

            val duplicatedPort = CalendarFakeReadPort()
            val duplicatedSetup = darkInsightsSessionSetup(port = duplicatedPort, catalog = calendarCatalogFor())
            duplicatedPort.calendarAnswer = { request ->
                P806SnapshotResult.Success(
                    calendarSnapshot(
                        month = request.month,
                        catalogVersion = 7L,
                        axis = listOf(darkInsightsCny, darkInsightsCny),
                    ),
                )
            }
            val duplicatedGateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(duplicatedSetup.facade))
            assertEquals(CalendarReadFailure.INVALID_PAYLOAD, failed(duplicatedGateway.loadMonth(month)))

            val shortPort = CalendarFakeReadPort()
            val shortSetup = darkInsightsSessionSetup(port = shortPort, catalog = calendarCatalogFor())
            shortPort.calendarAnswer = { request ->
                val full = calendarSnapshot(month = request.month, catalogVersion = 7L)
                P806SnapshotResult.Success(full.copy(days = full.days.dropLast(1)))
            }
            val shortGateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(shortSetup.facade))
            assertEquals(CalendarReadFailure.INVALID_PAYLOAD, failed(shortGateway.loadMonth(month)))

            val windowPort = CalendarFakeReadPort()
            val windowSetup = darkInsightsSessionSetup(port = windowPort, catalog = calendarCatalogFor())
            val requestedWindow = calendarDefaultDayWindow(0)
            val wrongWindow = P806Window(startEpochNanos = 9L, endEpochNanos = 10L)
            windowPort.drilldownAnswer = { request ->
                P806SnapshotResult.Success(
                    calendarDrilldownSnapshot(window = wrongWindow, totalCount = 0, catalogVersion = 7L),
                )
            }
            val windowGateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(windowSetup.facade))
            assertEquals(CalendarReadFailure.INVALID_PAYLOAD, failed(windowGateway.loadDay(requestedWindow)))
        }

    @Test
    fun monthReadUsesAcquireFirstLeaseAndReleasesIt() =
        runBlocking {
            val port = CalendarFakeReadPort()
            val month = YearMonth(2026, 11)
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            port.calendarAnswer = { request ->
                P806SnapshotResult.Success(calendarSnapshot(month = request.month, catalogVersion = 7L))
            }
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkInsightsOwnerWithRecordedLeaseDepths(setup.facade, depths)
            val gateway = LedgerLeaseCalendarGateway(scope)
            readyValue(gateway.loadMonth(month))
            assertTrue(depths.contains(1), "the calendar read must resolve the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
        }

    @Test
    fun calendarReadRethrowsCancellationExceptionAndReleasesTheLease() =
        runBlocking {
            val port = CalendarFakeReadPort()
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor())
            val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<DarkInsightsGraph>>(1)
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { DarkInsightsGraph(setup.facade) },
                    closeGraph = {},
                    facadeOf = { graph ->
                        val current = ownerHolder[0] ?: error("owner not initialized")
                        if (current.inFlightLeaseCount > 0) throw CancellationException("cancelled")
                        graph.facade
                    },
                )
            ownerHolder[0] = owner
            owner.startup()
            val gateway = LedgerLeaseCalendarGateway(LedgerLeaseScope(owner))
            assertFailsWith<CancellationException> {
                gateway.loadMonth(YearMonth(2026, 11))
            }
            assertEquals(0, owner.inFlightLeaseCount)
            assertTrue(port.calendarRequests.isEmpty())
        }

    @Test
    fun loadYearPresenceReadsOneBoundedYearThroughOneLeaseAndReturnsReadyPresence() =
        runBlocking {
            val port = CalendarFakeReadPort()
            port.rows =
                listOf(
                    darkInsightsExpenseRow("tx-feb", Instant.parse("2024-02-29T12:00:00+08:00"), 100L),
                    darkInsightsExpenseRow("tx-dec", Instant.parse("2024-12-31T23:59:59.999999999+08:00"), 200L),
                )
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkInsightsOwnerWithRecordedLeaseDepths(setup.facade, depths)
            val gateway = LedgerLeaseCalendarGateway(scope)
            val presence = readyValue(gateway.loadYearPresence(2024))
            assertEquals(2024, presence.year)
            assertEquals(setOf(LocalDate(2024, 2, 29), LocalDate(2024, 12, 31)), presence.dates)
            assertTrue(depths.contains(1), "the annual read must resolve the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
            assertTrue(port.calendarRequests.isEmpty())
            assertTrue(port.drilldownRequests.isEmpty())
        }

    @Test
    fun yearPresenceReadFailureIsTypedReadFailedNeverAnEmptyReadyYear() =
        runBlocking {
            val port =
                object : CalendarFakeReadPort() {
                    override fun loadLedgerEntryRows(ledgerId: com.unifiedledger.domain.LedgerId): List<com.unifiedledger.application.LedgerEntryRow> = error("year read unavailable")
                }
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            assertEquals(CalendarReadFailure.READ_FAILED, failed(gateway.loadYearPresence(2026)))
        }

    @Test
    fun yearPresenceReadRejectsCatalogAdvanceDuringTheRead() =
        runBlocking {
            val port = CalendarFakeReadPort()
            port.rows = listOf(darkInsightsExpenseRow("tx-catalog", Instant.parse("2026-05-01T12:00:00+08:00"), 100L))
            val setup = darkInsightsSessionSetup(port = port, catalog = calendarCatalogFor(), authorityVersion = 7L)
            val sessionHolder = arrayOfNulls<CatalogConsumerSession>(1)
            val readerHolder = arrayOfNulls<DarkInsightsAuthorityReader>(1)
            val refreshingPort =
                object : CalendarFakeReadPort() {
                    override fun loadLedgerEntryRows(ledgerId: com.unifiedledger.domain.LedgerId): List<com.unifiedledger.application.LedgerEntryRow> {
                        val reader = readerHolder[0] ?: error("reader not initialized")
                        val session = sessionHolder[0] ?: error("session not initialized")
                        reader.current = CatalogAuthority(darkInsightsLedgerId, calendarCatalogFor(), 8L)
                        session.refresh()
                        return port.rows
                    }
                }
            val refreshingSetup =
                darkInsightsSessionSetup(port = refreshingPort, catalog = calendarCatalogFor(), authorityVersion = 7L)
            sessionHolder[0] = refreshingSetup.session
            readerHolder[0] = refreshingSetup.reader
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(refreshingSetup.facade))
            assertEquals(CalendarReadFailure.CATALOG_UPDATED, failed(gateway.loadYearPresence(2026)))
        }

    @Test
    fun unmountedYearPresenceIsUnavailableWithoutOpeningALeaseOrReadingRows() =
        runBlocking {
            val port = CalendarFakeReadPort()
            port.rows = listOf(darkInsightsExpenseRow("tx-unmounted", Instant.parse("2026-05-01T12:00:00+08:00"), 100L))
            val setup =
                darkInsightsSessionSetup(
                    port = port,
                    catalog = calendarCatalogFor(),
                    withClock = false,
                )
            val gateway = LedgerLeaseCalendarGateway(darkInsightsScopeFor(setup.facade))
            assertFalse(gateway.available)
            assertEquals(CalendarReadFailure.UNAVAILABLE, failed(gateway.loadYearPresence(2026)))
            assertTrue(port.calendarRequests.isEmpty())
            assertTrue(port.drilldownRequests.isEmpty())
        }
}

private fun <T> readyValue(result: CalendarReadResult<T>): T =
    when (result) {
        is CalendarReadResult.Ready -> result.value
        is CalendarReadResult.Failed -> error("expected ready but was ${result.failure}")
    }

private fun failed(result: CalendarReadResult<*>): CalendarReadFailure =
    when (result) {
        is CalendarReadResult.Failed -> result.failure
        is CalendarReadResult.Ready -> error("expected failure but was ready")
    }
