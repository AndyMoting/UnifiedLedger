package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.unit.Density
import com.unifiedledger.application.P806CalendarCurrencyView
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.YearPresence
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.AmbientMode
import com.unifiedledger.ui.InMemoryAppearancePreferences
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class CalendarTabScreenComposeTest {
    private val ledgerA = LedgerId("ledger-a")
    private val ledgerB = LedgerId("ledger-b")

    @Test
    fun browsedMatrixYearSurvivesBackDismissalAndReopenButReseedsOnActiveYearNavigation() {
        val gateway = ScriptedCalendarGateway()
        val state = calendarState(gateway, ledgerA, "ledger-a|0", YearMonth(2026, 1))
        var backHandler: (() -> Boolean)? = null
        val scene =
            ImageComposeScene(width = 380, height = 720, density = Density(1f)) {
                CalendarTabHost(
                    state = state,
                    gateway = gateway,
                    onBackHandler = { backHandler = it },
                )
            }
        try {
            settle(scene)
            scene.clickText("2026 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}")
            settle(scene)
            scene.clickDescription("上一年")
            settle(scene)
            scene.clickDescription("上一年")
            settle(scene)
            assertNotNull(
                scene.findText("2024年"),
                "matrix stepper should show 2024 while browsing; texts=${scene.allNodes().flatMap { node -> node.exactTexts() }}",
            )

            val dismiss = assertNotNull(backHandler, "open matrix overlay must register a nested back handler")
            assertTrue(dismiss(), "Back dismisses the matrix")
            settle(scene)
            assertTrue(scene.allNodes().none { node -> node.exactTexts().contains("2024年") }, "matrix overlay closed")

            scene.clickText("2026 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}")
            settle(scene)
            assertNotNull(scene.findText("2024年"), "reopening must preserve the last browsed matrix year 2024")
            assertTrue(scene.allNodes().none { node -> node.exactTexts().contains("2026年") }, "reopen must not reseed to calendar year 2026")

            assertTrue(dismiss(), "Back dismisses the preserved matrix overlay")
            settle(scene)
            state.controller.selectMonth(YearMonth(2025, 1))
            settle(scene)
            scene.clickText("2025 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}")
            settle(scene)
            assertNotNull(scene.findText("2025年"), "an explicit calendar year navigation reseeds the matrix year")
            assertNull(scene.findText("2024年"), "the old browsed year must give way after active-year navigation")
        } finally {
            scene.close()
        }
    }

    @Test
    fun matrixOverlayOpenStateIsReportedSoShellForegroundHeaderCanBeSuppressed() {
        val gateway = ScriptedCalendarGateway()
        val state = calendarState(gateway, ledgerA, "ledger-a|0", YearMonth(2026, 1))
        var overlayOpen = false
        var backHandler: (() -> Boolean)? = null
        val scene =
            ImageComposeScene(width = 380, height = 720, density = Density(1f)) {
                CalendarTabHost(
                    state = state,
                    gateway = gateway,
                    onBackHandler = { backHandler = it },
                    onOverlayOpenChanged = { overlayOpen = it },
                )
            }
        try {
            settle(scene)
            assertFalse(overlayOpen)
            scene.clickText("2026 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}")
            settle(scene)
            assertTrue(overlayOpen, "opening the annual matrix must hide the shell foreground header")
            assertFalse(darkShellForegroundHeaderVisible(showMineAvatar = true, calendarOverlayOpen = overlayOpen))
            assertNotNull(backHandler)
            backHandler?.invoke()
            settle(scene)
            assertFalse(overlayOpen, "closing the matrix restores the shell foreground header")
        } finally {
            scene.close()
        }
    }

    @Test
    fun annualPresenceCacheIsIsolatedAcrossLedgerScopesWithSameDataVersionAndDelayedResponses() {
        val ledgerAGate = CompletableDeferred<CalendarReadResult<YearPresence>>()
        val ledgerBGate = CompletableDeferred<CalendarReadResult<YearPresence>>()
        val gateway = SwitchingPresenceGateway()
        gateway.presenceAnswer = { ledgerId, year ->
            when {
                ledgerId == ledgerA && year == 2024 -> ledgerAGate.await()
                ledgerId == ledgerB && year == 2024 -> ledgerBGate.await()
                else -> CalendarReadResult.Ready(YearPresence(year = year, dates = emptySet()))
            }
        }
        val stateHolder = mutableStateOf(calendarState(gateway, ledgerA, "ledger-a|0", YearMonth(2024, 1)))
        val scene =
            ImageComposeScene(width = 380, height = 720, density = Density(1f)) {
                CalendarTabHost(
                    state = stateHolder.value,
                    gateway = gateway,
                    onBackHandler = {},
                )
            }
        try {
            settle(scene)
            scene.clickText("2024 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}")
            settle(scene)
            assertEquals(
                listOf<Pair<LedgerId?, Int>>(ledgerA to 2024),
                gateway.yearCalls,
                "ledger A's delayed 2024 read is in flight",
            )

            // Switch ledgers with the exact same dataVersion while ledger A's response stays delayed.
            gateway.ledgerId = ledgerB
            stateHolder.value = calendarState(gateway, ledgerB, "ledger-b|0", YearMonth(2024, 1))
            settle(scene)
            assertEquals(
                listOf<Pair<LedgerId?, Int>>(ledgerA to 2024, ledgerB to 2024),
                gateway.yearCalls,
                "a new ledger scope must issue its own 2024 presence read even while A is still Loading",
            )

            ledgerBGate.complete(CalendarReadResult.Ready(YearPresence(2024, setOf(LocalDate(2024, 1, 15)))))
            settle(scene)
            assertNotNull(
                scene.findDescription("2024年1月15日，有账"),
                "ledger B's active day must render after its delayed response lands; descriptions=${scene.allNodes().flatMap { node -> node.descriptions() }}",
            )

            ledgerAGate.complete(CalendarReadResult.Ready(YearPresence(2024, setOf(LocalDate(2024, 1, 16)))))
            settle(scene)
            assertNotNull(scene.findDescription("2024年1月15日，有账"), "ledger A's late response must not replace B's presence")
            assertNull(
                scene.findDescription("2024年1月16日，有账"),
                "ledger A's late response must land on the discarded controller, never on ledger B's matrix",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun clockChangeNonceRefreshesTheAmbientSceneImmediatelyOnTimezoneChange() {
        val gateway = ScriptedCalendarGateway()
        val state = calendarState(gateway, ledgerA, "ledger-a|0", YearMonth(2026, 1))
        var now = Instant.parse("2026-01-02T03:00:00Z")
        var zone = TimeZone.of("Asia/Shanghai")
        val clock = CalendarAmbientClock(nowProvider = { now }, timeZoneProvider = { zone })
        val nonce = mutableStateOf(0)
        val preferences = InMemoryAppearancePreferences(ambientMode = AmbientMode.FollowLocalDayNight)
        val scene =
            ImageComposeScene(width = 380, height = 720, density = Density(1f)) {
                CompositionLocalProvider(LocalAppearancePreferences provides preferences) {
                    DarkLedgerTheme(darkTheme = true) {
                        CalendarTabScreen(
                            calendarState = state,
                            dataVersion = 1,
                            calendarGateway = gateway,
                            clockChangeNonce = nonce.value,
                            ambientClockOverride = clock,
                        )
                    }
                }
            }
        try {
            settle(scene)
            scene.clickText(CALENDAR_AMBIENT_APPEARANCE_ENTRY_TEXT)
            settle(scene)
            assertNotNull(scene.findTextContaining("随本地昼夜 · 白天"), "11:00 in Shanghai resolves the day scene")

            // Same instant, device timezone changes to Los Angeles (19:00): the nonce bumps while
            // the Calendar stays composed and visible, so the scene must recalculate immediately.
            zone = TimeZone.of("America/Los_Angeles")
            nonce.value = 1
            settle(scene)
            assertNotNull(
                scene.findTextContaining("随本地昼夜 · 夜晚"),
                "a timezone-change nonce must refresh the ambient clock and scene immediately without pausing or switching tabs",
            )
            now = Instant.parse("2026-01-02T15:00:00Z")
            nonce.value = 2
            settle(scene)
            assertNotNull(scene.findTextContaining("随本地昼夜 · 白天"), "a system-clock change also recalculates the scene")
        } finally {
            scene.close()
        }
    }

    @Test
    fun dismissingMatrixThatOwnedTheYearLoadRestartsTheSelectedDayPresenceRead() {
        val gateway = MatrixRaceCalendarGateway(pendingYear = 2026)
        val state = calendarState(gateway, ledgerA, "ledger-a|0", YearMonth(2026, 1))
        var backHandler: (() -> Boolean)? = null
        val scene =
            ImageComposeScene(width = 380, height = 1400, density = Density(1f)) {
                CalendarTabHost(
                    state = state,
                    gateway = gateway,
                    onBackHandler = { backHandler = it },
                )
            }
        try {
            settle(scene)
            scene.clickText("2026 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}")
            settle(scene)
            assertEquals(listOf(2026), gateway.yearCalls, "the matrix must own the in-flight 2026 presence read")

            state.controller.selectDate(LocalDate(2026, 1, 15))
            settle(scene)
            assertEquals(
                listOf(2026),
                gateway.yearCalls,
                "the selected-day effect must dedupe while the matrix owns the shared Loading entry",
            )
            assertNotNull(
                scene.findText("正在确认该日是否有账户变动…"),
                "selected day waits on the shared year read; texts=${scene.allNodes().flatMap { node -> node.exactTexts() }}",
            )

            val dismiss = assertNotNull(backHandler, "an open matrix must register a nested back handler")
            assertTrue(dismiss())
            settle(scene)
            assertEquals(
                listOf(2026, 2026),
                gateway.yearCalls,
                "cancelling the matrix-owned load must restart the selected-day presence read",
            )
            assertNull(scene.findText("正在确认该日是否有账户变动…"), "the stranded loading notice must clear")
            assertNotNull(
                scene.findText(CALENDAR_DAY_EMPTY_TEXT),
                "the selected day must settle to its empty-day card once the reloaded presence lands",
            )
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun CalendarTabHost(
        state: CalendarScreenState,
        gateway: CalendarReadGateway,
        onBackHandler: ((() -> Boolean)?) -> Unit,
        onOverlayOpenChanged: (Boolean) -> Unit = {},
    ) {
        DarkLedgerTheme(darkTheme = true) {
            CalendarTabScreen(
                calendarState = state,
                dataVersion = 1,
                calendarGateway = gateway,
                onCalendarNestedBackHandlerChanged = onBackHandler,
                onOverlayOpenChanged = onOverlayOpenChanged,
            )
        }
    }

    private fun calendarState(
        gateway: CalendarReadGateway,
        ledgerId: LedgerId,
        scope: String,
        month: YearMonth,
    ): CalendarScreenState {
        val controller = CalendarController(gateway = gateway, initialLedgerId = ledgerId, initialMonth = month)
        return CalendarScreenState(
            controller = controller,
            savedStateScope = scope,
            initialDataVersion = 1,
            initialMonthAnchored = true,
            initialScrollAnchor = CalendarScrollAnchor(dataVersion = 1),
            persistScrollAnchor = {},
        )
    }

    private class ScriptedCalendarGateway : CalendarReadGateway {
        override val available: Boolean = true
        override val ledgerId: LedgerId? = null

        override suspend fun loadMonth(month: YearMonth): CalendarReadResult<P806CalendarView> = CalendarReadResult.Ready(emptyMonthView(month, LedgerId("ledger-a")))

        override suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> = CalendarReadResult.Ready(YearPresence(year = year, dates = setOf(LocalDate(year, 6, 1))))
    }

    private class SwitchingPresenceGateway : CalendarReadGateway {
        override val available: Boolean = true
        override var ledgerId: LedgerId? = LedgerId("ledger-a")
        val yearCalls = mutableListOf<Pair<LedgerId?, Int>>()
        var presenceAnswer: suspend (LedgerId?, Int) -> CalendarReadResult<YearPresence> = { _, year ->
            CalendarReadResult.Ready(YearPresence(year = year, dates = emptySet()))
        }

        override suspend fun loadMonth(month: YearMonth): CalendarReadResult<P806CalendarView> = CalendarReadResult.Ready(emptyMonthView(month, ledgerId ?: LedgerId("ledger-a")))

        override suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> {
            val ledger = ledgerId
            yearCalls += ledger to year
            return presenceAnswer(ledger, year)
        }
    }

    private class MatrixRaceCalendarGateway(
        private val pendingYear: Int,
    ) : CalendarReadGateway {
        override val available: Boolean = true
        val yearCalls = mutableListOf<Int>()
        private val firstYearGate = CompletableDeferred<Unit>()

        override suspend fun loadMonth(month: YearMonth): CalendarReadResult<P806CalendarView> = CalendarReadResult.Ready(emptyMonthView(month, LedgerId("ledger-a")))

        override suspend fun loadDay(
            window: P806Window,
            cursor: P806TransactionCursor?,
        ): CalendarReadResult<CalendarDayData> =
            CalendarReadResult.Ready(
                CalendarDayData(
                    ledgerId = LedgerId("ledger-a"),
                    window = window,
                    rows = emptyList(),
                    totalCount = 0,
                    nextCursor = null,
                ),
            )

        override suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> {
            yearCalls += year
            if (year == pendingYear && yearCalls.size == 1) firstYearGate.await()
            return CalendarReadResult.Ready(YearPresence(year = year, dates = emptySet()))
        }
    }
}

private val testCny = CurrencyUnit("CNY", 2)

private fun emptyMonthView(
    month: YearMonth,
    ledgerId: LedgerId,
): P806CalendarView =
    P806CalendarView(
        ledgerId = ledgerId,
        month = month,
        axis = listOf(testCny),
        days =
            (0 until month.numberOfDays).map { index ->
                P806CalendarDayView(
                    date = month.firstDay.plus(index, DateTimeUnit.DAY),
                    window = P806Window(1_000_000L + index, 2_000_000L + index),
                    currencies =
                        listOf(
                            P806CalendarCurrencyView(
                                currency = testCny,
                                ordinaryIncomeMinorUnits = 0L,
                                netExpenseMinorUnits = 0L,
                            ),
                        ),
                    transactionCount = 0,
                )
            },
    )
