package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.shell.DARK_LEDGER_DAY_COUNT_MASKED_TEXT
import com.unifiedledger.ui.shell.DarkFocusedDayPaginationSession
import com.unifiedledger.ui.shell.DarkFocusedDayState
import com.unifiedledger.ui.shell.DarkLedgerDayGroup
import com.unifiedledger.ui.shell.DarkLedgerFlowCardEdge
import com.unifiedledger.ui.shell.DarkLedgerFlowItem
import com.unifiedledger.ui.shell.DarkLedgerLoadedScope
import com.unifiedledger.ui.shell.DarkLedgerMonthLandingOutcome
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageAppendDecision
import com.unifiedledger.ui.shell.DarkLedgerPageFlowState
import com.unifiedledger.ui.shell.DarkLedgerPageLandingState
import com.unifiedledger.ui.shell.DarkLedgerPageRejectReason
import com.unifiedledger.ui.shell.DarkLedgerPageRequestToken
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerTodayPlan
import com.unifiedledger.ui.shell.DarkTodayEmptyQuickEntryTarget
import com.unifiedledger.ui.shell.DarkTodayLocateIntent
import com.unifiedledger.ui.shell.DarkTodayLocateRequest
import com.unifiedledger.ui.shell.darkApplyLedgerPageResult
import com.unifiedledger.ui.shell.darkBuildLedgerFlowItems
import com.unifiedledger.ui.shell.darkFocusedDayEmptyTitle
import com.unifiedledger.ui.shell.darkFocusedDayStateFrom
import com.unifiedledger.ui.shell.darkLedgerDayHeaderModel
import com.unifiedledger.ui.shell.darkLedgerDayHeaderText
import com.unifiedledger.ui.shell.darkLedgerFlowPrefixKeys
import com.unifiedledger.ui.shell.darkLedgerFocusedDayBackHandler
import com.unifiedledger.ui.shell.darkLedgerKeepLoadedDuringRefresh
import com.unifiedledger.ui.shell.darkLedgerPageAppendDecision
import com.unifiedledger.ui.shell.darkLedgerPendingTodayLocateAfterMonthLoad
import com.unifiedledger.ui.shell.darkLedgerScrollIndexForDate
import com.unifiedledger.ui.shell.darkLedgerShowTodayEmptyCard
import com.unifiedledger.ui.shell.darkLedgerTodayLocateIntent
import com.unifiedledger.ui.shell.darkLedgerTodayPlan
import com.unifiedledger.ui.shell.darkMergeLedgerFlowItems
import com.unifiedledger.ui.shell.darkTodayEmptyQuickEntryTargetAfterMonthLoad
import com.unifiedledger.ui.shell.darkTodayEmptyQuickEntryTargetAfterSheet
import com.unifiedledger.ui.shell.darkTodayEmptyQuickEntryTargetReady
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkLedgerFlowListTest {
    private val month = YearMonth(2026, 12)
    private val today = LocalDate(2026, 12, 17)
    private val day = LocalDate(2026, 12, 10)
    private val cursor = LedgerCurrentStateReadPort.LedgerFlowCursor(statisticsAtEpochNanos = 100L, transactionId = "tx-a")
    private val cursor2 = LedgerCurrentStateReadPort.LedgerFlowCursor(statisticsAtEpochNanos = 200L, transactionId = "tx-b")

    @Test
    fun oneDayAcrossTwoPagesMergesToOneHeaderWithoutLosingOrDuplicatingRows() {
        val page1 =
            listOf(
                b06EntryItem("tx-c", "2026-12-10T12:00:00Z", occurredAt = "2026-12-10T12:00:00Z"),
                b06EntryItem("tx-a", "2026-12-10T10:00:00Z", occurredAt = "2026-12-10T10:00:00Z"),
            )
        val page2 =
            listOf(
                b06EntryItem("tx-b", "2026-12-10T11:00:00Z", occurredAt = "2026-12-10T11:00:00Z"),
                // A repeated response row must never duplicate the lazy-list key or amount.
                b06EntryItem("tx-c", "2026-12-10T12:00:00Z", occurredAt = "2026-12-10T12:00:00Z"),
                // Same timestamp, different transaction id.
                b06EntryItem("tx-d", "2026-12-10T12:00:00Z", occurredAt = "2026-12-10T12:00:00Z"),
            )
        val summary = b06DaySummary(day, listOf(b06CurrencySummary(netExpenseMinorUnits = 3_500L, transactionCount = 4)), 4)

        val beforePaging = darkBuildLedgerFlowItems(page1, listOf(summary), masked = false)
        val headerBefore = assertIs<DarkLedgerFlowItem.DayHeader>(beforePaging.first()).header
        assertEquals("净支出 35.00 CNY", headerBefore.netExpenseText)
        // Only two of the four whole-day rows are loaded, so the count is omitted.
        assertNull(headerBefore.countText)

        val merged = darkMergeLedgerFlowItems(page1, page2)
        assertEquals(4, merged.size)
        assertEquals(4, merged.map { it.transactionId }.distinct().size)
        // Display order: statistics desc, occurred desc, then transaction id asc.
        assertEquals(listOf("tx-c", "tx-d", "tx-b", "tx-a"), merged.map { it.transactionId.value })

        val flow = darkBuildLedgerFlowItems(merged, listOf(summary), masked = false)
        val headers = flow.filterIsInstance<DarkLedgerFlowItem.DayHeader>()
        assertEquals(1, headers.size)
        assertEquals("day-2026-12-10", headers.single().key)
        assertEquals("净支出 35.00 CNY", headers.single().header.netExpenseText)
        assertEquals("4 笔", headers.single().header.countText)
        assertEquals("12月10日 · 净支出 35.00 CNY · 4 笔", darkLedgerDayHeaderText(headers.single().header))

        val entries = flow.filterIsInstance<DarkLedgerFlowItem.Entry>()
        assertEquals(listOf("tx-c", "tx-d", "tx-b", "tx-a"), entries.map { it.key })
        assertEquals(
            listOf(
                DarkLedgerFlowCardEdge.FIRST,
                DarkLedgerFlowCardEdge.MIDDLE,
                DarkLedgerFlowCardEdge.MIDDLE,
                DarkLedgerFlowCardEdge.LAST,
            ),
            entries.map { it.edge },
        )
        // The day net expense comes from the month snapshot and never changes while paging.
        val fullHeader = assertIs<DarkLedgerFlowItem.DayHeader>(flow.first()).header
        assertEquals(headerBefore.netExpenseText, fullHeader.netExpenseText)
    }

    @Test
    fun singleRowAndPureTransferDaysRemainVisibleWithZeroNetExpense() {
        val transfer = b06EntryItem("tx-transfer", "2026-12-10T02:00:00Z", kind = TransactionKind.ACCOUNT_TRANSFER, amountMinor = null)
        val summary =
            b06DaySummary(
                day,
                listOf(b06CurrencySummary(netExpenseMinorUnits = 0L, transactionCount = 1)),
                transactionCount = 1,
            )
        val flow = darkBuildLedgerFlowItems(listOf(transfer), listOf(summary), masked = false)
        val header = assertIs<DarkLedgerFlowItem.DayHeader>(flow.first()).header
        assertEquals("净支出 0.00 CNY", header.netExpenseText)
        assertEquals("1 笔", header.countText)
        val entry = assertIs<DarkLedgerFlowItem.Entry>(flow.last())
        assertEquals("tx-transfer", entry.key)
        assertEquals(DarkLedgerFlowCardEdge.SINGLE, entry.edge)
        assertEquals(TransactionKind.ACCOUNT_TRANSFER, entry.item.kind)
    }

    @Test
    fun maskedHeaderStillShowsMaskedCountWithoutDigits() {
        val flow =
            darkBuildLedgerFlowItems(
                listOf(b06EntryItem("tx-a", "2026-12-10T02:00:00Z")),
                listOf(b06DaySummary(day, listOf(b06CurrencySummary(netExpenseMinorUnits = 1_234L, transactionCount = 1)), 1)),
                masked = true,
            )
        val header = assertIs<DarkLedgerFlowItem.DayHeader>(flow.first()).header
        assertEquals(DARK_LEDGER_DAY_COUNT_MASKED_TEXT, header.countText)
        val netText = header.netExpenseText.orEmpty()
        assertFalse(netText.any { it.isDigit() }, "masked net expense must not leak digits: $netText")
        assertTrue(netText.contains("净支出"))
        assertTrue(header.countText.orEmpty().contains("隐藏"))
        assertTrue(darkLedgerDayHeaderText(header).contains("12月10日"))
    }

    @Test
    fun dayHeaderOmitsCountWhenSnapshotIsAbsentOrIncomplete() {
        val loaded = darkLedgerDayHeaderModel(date = day, summary = null, loadedCount = 2, masked = false)
        assertEquals("12月10日", loaded.label)
        assertNull(loaded.netExpenseText)
        assertNull(loaded.countText)

        val summary = b06DaySummary(day, listOf(b06CurrencySummary(netExpenseMinorUnits = 100L, transactionCount = 3)), 3)
        assertNull(darkLedgerDayHeaderModel(day, summary, loadedCount = 1, masked = false).countText)
        assertEquals("3 笔", darkLedgerDayHeaderModel(day, summary, loadedCount = 3, masked = false).countText)
    }

    @Test
    fun pageAppendGuardRejectsEveryStaleIdentityField() {
        val token =
            DarkLedgerPageRequestToken(
                loadSequence = 7L,
                dataVersion = 3,
                ledgerGenerationKey = 2,
                ledgerId = "ledger-1",
                month = month,
                cursor = cursor,
                runtimeGeneration = 5,
            )
        val landing =
            DarkLedgerPageLandingState(
                loadSequence = 7L,
                dataVersion = 3,
                ledgerGenerationKey = 2,
                ledgerId = "ledger-1",
                month = month,
                nextCursor = cursor,
                runtimeGeneration = 5,
                runtimeGenerationCurrent = true,
            )
        assertEquals(DarkLedgerPageAppendDecision.Apply, darkLedgerPageAppendDecision(token, landing))
        assertEquals(
            DarkLedgerPageRejectReason.LOAD_SEQUENCE_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(loadSequence = 8L))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.DATA_VERSION_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(dataVersion = 4))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.LEDGER_GENERATION_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(ledgerGenerationKey = 3))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.LEDGER_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(ledgerId = "ledger-2"))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.RUNTIME_GENERATION_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(runtimeGeneration = 6))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.RUNTIME_GENERATION_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(runtimeGenerationCurrent = false))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.MONTH_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(month = YearMonth(2026, 11)))).reason,
        )
        assertEquals(
            DarkLedgerPageRejectReason.CURSOR_CHANGED,
            assertIs<DarkLedgerPageAppendDecision.Reject>(darkLedgerPageAppendDecision(token, landing.copy(nextCursor = cursor2))).reason,
        )
    }

    @Test
    fun pageApplyMergesAcceptedPagesAndRetainsPreexistingRowsOnFailureOrStaleResponse() {
        val first = listOf(b06EntryItem("tx-a", "2026-12-10T10:00:00Z"))
        val second = listOf(b06EntryItem("tx-b", "2026-12-10T11:00:00Z"))
        val current = DarkLedgerPageFlowState(items = first, nextCursor = cursor)
        val token =
            DarkLedgerPageRequestToken(
                loadSequence = 1L,
                dataVersion = 1,
                ledgerGenerationKey = 0,
                ledgerId = "ledger",
                month = month,
                cursor = cursor,
                runtimeGeneration = null,
            )
        val landing =
            DarkLedgerPageLandingState(
                loadSequence = 1L,
                dataVersion = 1,
                ledgerGenerationKey = 0,
                ledgerId = "ledger",
                month = month,
                nextCursor = cursor,
                runtimeGeneration = null,
                runtimeGenerationCurrent = true,
            )

        val applied = darkApplyLedgerPageResult(current, token, landing, DarkLedgerPageResult.Loaded(second, cursor2))
        assertTrue(applied.accepted)
        assertNull(applied.errorMessage)
        assertEquals(cursor2, applied.state.nextCursor)
        assertEquals(listOf("tx-b", "tx-a"), applied.state.items.map { it.transactionId.value })

        // A duplicate response for the same page keeps one row per transaction id.
        val duplicate = darkApplyLedgerPageResult(applied.state, token, landing, DarkLedgerPageResult.Loaded(first, cursor))
        assertTrue(duplicate.accepted)
        assertEquals(2, duplicate.state.items.size)
        assertEquals(
            2,
            duplicate.state.items
                .map { it.transactionId }
                .distinct()
                .size,
        )

        // Failure retains the already-loaded pages and propagates a retryable message.
        val failed = darkApplyLedgerPageResult(applied.state, token, landing, DarkLedgerPageResult.Unavailable("boom"))
        assertTrue(failed.accepted)
        assertEquals("boom", failed.errorMessage)
        assertEquals(applied.state, failed.state)

        // A stale response is rejected without touching state.
        val stale = darkApplyLedgerPageResult(current, token, landing.copy(dataVersion = 2), DarkLedgerPageResult.Loaded(second, cursor2))
        assertFalse(stale.accepted)
        assertNull(stale.errorMessage)
        assertEquals(current, stale.state)
    }

    @Test
    fun todayPlanDistinguishesCrossMonthUnloadedTodayAndDefinitelyEmptyToday() {
        val november =
            b06MonthData(
                month = YearMonth(2026, 11),
                today = today,
                selectableMonths = listOf(YearMonth(2026, 11), month),
            )
        assertEquals(DarkLedgerTodayPlan.SwitchMonth(today), darkLedgerTodayPlan(november, november.items, today))

        val unloadedKnown =
            b06MonthData(
                month = month,
                today = today,
                daySummaries = listOf(b06DaySummary(today, listOf(b06CurrencySummary(netExpenseMinorUnits = 100L, transactionCount = 5)), 5)),
            )
        assertEquals(DarkLedgerTodayPlan.ReadDayWindow(today), darkLedgerTodayPlan(unloadedKnown, unloadedKnown.items, today))

        val unknownSnapshot = b06MonthData(month = month, today = today, daySummariesKnown = false)
        assertEquals(DarkLedgerTodayPlan.ReadDayWindow(today), darkLedgerTodayPlan(unknownSnapshot, unknownSnapshot.items, today))

        val emptyKnown = b06MonthData(month = month, today = today, daySummariesKnown = true)
        assertEquals(DarkLedgerTodayPlan.EmptyDay(today), darkLedgerTodayPlan(emptyKnown, emptyKnown.items, today))

        val loadedToday =
            listOf(b06EntryItem("tx-today", "2026-12-17T02:00:00Z"))
        assertEquals(DarkLedgerTodayPlan.ScrollToLoadedDay(today), darkLedgerTodayPlan(unloadedKnown, loadedToday, today))
    }

    @Test
    fun focusedDayStateMapsEmptyLoadedAndFailureWithoutConfusingPartialPages() {
        assertEquals(
            DarkFocusedDayState.Empty(today),
            darkFocusedDayStateFrom(today, DarkLedgerPageResult.Loaded(emptyList(), null)),
        )
        val loadedWithMore =
            darkFocusedDayStateFrom(today, DarkLedgerPageResult.Loaded(emptyList(), cursor))
        val loadedState = assertIs<DarkFocusedDayState.Loaded>(loadedWithMore)
        assertEquals(emptyList(), loadedState.items)
        assertEquals(cursor, loadedState.nextCursor)

        val page = listOf(b06EntryItem("tx-b", "2026-12-17T04:00:00Z"), b06EntryItem("tx-a", "2026-12-17T03:00:00Z"))
        val loaded = assertIs<DarkFocusedDayState.Loaded>(darkFocusedDayStateFrom(today, DarkLedgerPageResult.Loaded(page, null)))
        assertEquals(listOf("tx-b", "tx-a"), loaded.items.map { it.transactionId.value })
        assertEquals(DarkFocusedDayState.Failed(today, "失败"), darkFocusedDayStateFrom(today, DarkLedgerPageResult.Unavailable("失败")))
        assertEquals("今天还没记账", darkFocusedDayEmptyTitle(today, today))
        assertEquals("这一天还没有记账", darkFocusedDayEmptyTitle(day, today))
    }

    @Test
    fun prefixKeysAndScrollIndexFollowTheSingleListOrder() {
        assertEquals(
            listOf("month-bar", "mountain", "date-ruler", "summary"),
            darkLedgerFlowPrefixKeys(collapsed = false, showTodayEmpty = false, isEmptyMonth = false),
        )
        assertEquals(
            listOf("month-bar", "mountain", "summary", "today-empty", "empty"),
            darkLedgerFlowPrefixKeys(collapsed = true, showTodayEmpty = true, isEmptyMonth = true),
        )
        val flow = darkBuildLedgerFlowItems(listOf(b06EntryItem("tx-a", "2026-12-10T02:00:00Z")), emptyList(), masked = false)
        val prefix = darkLedgerFlowPrefixKeys(collapsed = false, showTodayEmpty = false, isEmptyMonth = false)
        assertEquals(prefix.size, darkLedgerScrollIndexForDate(prefix, flow, day))
        assertNull(darkLedgerScrollIndexForDate(prefix, flow, LocalDate(2026, 12, 11)))
    }

    @Test
    fun todayEmptyCardOnlyShowsForAConfirmedEmptyDayAndHidesAfterReloadFindsRows() {
        assertTrue(darkLedgerShowTodayEmptyCard(today, today, loadedTodayCount = 0, daySummariesKnown = true, todaySnapshotCount = null))
        assertTrue(darkLedgerShowTodayEmptyCard(today, today, loadedTodayCount = 0, daySummariesKnown = true, todaySnapshotCount = 0))
        // Recording a transaction bumps the snapshot count: a stale card must disappear.
        assertFalse(darkLedgerShowTodayEmptyCard(today, today, loadedTodayCount = 0, daySummariesKnown = true, todaySnapshotCount = 1))
        assertFalse(darkLedgerShowTodayEmptyCard(today, today, loadedTodayCount = 1, daySummariesKnown = true, todaySnapshotCount = 0))
        // An unknown snapshot is never treated as definitely empty, and other dates never show it.
        assertFalse(darkLedgerShowTodayEmptyCard(today, today, loadedTodayCount = 0, daySummariesKnown = false, todaySnapshotCount = null))
        assertFalse(darkLedgerShowTodayEmptyCard(day, today, loadedTodayCount = 0, daySummariesKnown = true, todaySnapshotCount = 0))
        assertFalse(darkLedgerShowTodayEmptyCard(null, today, loadedTodayCount = 0, daySummariesKnown = true, todaySnapshotCount = 0))
    }

    @Test
    fun backgroundRefreshKeepsLoadedContentOnlyForTheSameLedgerGenerationLeaseAndMonth() {
        val loaded =
            DarkLedgerLoadedScope(
                ledgerId = "ledger-a",
                ledgerGenerationKey = 2,
                runtimeGeneration = 7,
                month = month,
            )
        assertFalse(darkLedgerKeepLoadedDuringRefresh(null, "ledger-a", 2, 7, null))
        assertTrue(darkLedgerKeepLoadedDuringRefresh(loaded, "ledger-a", 2, 7, null))
        assertTrue(darkLedgerKeepLoadedDuringRefresh(loaded, "ledger-a", 2, 7, month))
        // Ledger switch, generation bump, lease rotation and month change must reload visibly.
        assertFalse(darkLedgerKeepLoadedDuringRefresh(loaded, "ledger-b", 2, 7, month))
        assertFalse(darkLedgerKeepLoadedDuringRefresh(loaded, "ledger-a", 3, 7, month))
        assertFalse(darkLedgerKeepLoadedDuringRefresh(loaded, "ledger-a", 2, 8, month))
        assertFalse(darkLedgerKeepLoadedDuringRefresh(loaded, "ledger-a", 2, 7, YearMonth(2026, 11)))
    }

    @Test
    fun pendingTodayLocateClearsOnMissingGatewayFailedOrMismatchedLandingAndKeepsTheMatchingMonth() {
        val request = DarkTodayLocateRequest(targetDate = today, sequence = 3L)
        val matching = b06MonthData(month = month, today = today)
        val other = b06MonthData(month = YearMonth(2026, 11), today = today)
        assertEquals(
            request,
            darkLedgerPendingTodayLocateAfterMonthLoad(request, DarkLedgerMonthResult.Loaded(matching)),
        )
        assertNull(darkLedgerPendingTodayLocateAfterMonthLoad(request, null))
        assertNull(darkLedgerPendingTodayLocateAfterMonthLoad(request, DarkLedgerMonthResult.Unavailable("boom")))
        assertNull(darkLedgerPendingTodayLocateAfterMonthLoad(request, DarkLedgerMonthResult.Loaded(other)))
        assertNull(darkLedgerPendingTodayLocateAfterMonthLoad(null, DarkLedgerMonthResult.Loaded(matching)))
    }

    @Test
    fun focusedDayNestedBackHandlerIsRegisteredOnlyWhileADayIsFocusedAndConsumesBackOncePerPress() {
        assertNull(darkLedgerFocusedDayBackHandler(focusedDay = null) { error("must not run without a focused day") })
        var dismissed = 0
        val handler =
            assertNotNull(
                darkLedgerFocusedDayBackHandler(focusedDay = today) {
                    dismissed += 1
                },
            )
        assertTrue(handler())
        assertTrue(handler())
        assertEquals(2, dismissed)
    }

    @Test
    fun focusedDayPaginationSessionInvalidatesResponsesOnRetryDismissAndReentry() {
        val opened = DarkFocusedDayPaginationSession().enter(today)
        assertEquals(today, opened.focusedDate)
        val firstToken = assertNotNull(opened.beginPagination())
        assertTrue(opened.accepts(firstToken))

        // Retry advances the generation: a late response from the previous attempt is rejected.
        val retried = opened.retry()
        assertEquals(today, retried.focusedDate)
        assertFalse(retried.accepts(firstToken))
        val retryToken = assertNotNull(retried.beginPagination())
        assertTrue(retried.accepts(retryToken))

        // Dismissal advances the generation and clears the active date; no pagination can start.
        val dismissed = retried.dismiss()
        assertNull(dismissed.focusedDate)
        assertNull(dismissed.beginPagination())
        assertFalse(dismissed.accepts(retryToken))
        assertEquals(dismissed, dismissed.dismiss())

        // Re-entering the same day is a brand-new session; old responses stay rejected.
        val reentered = dismissed.enter(today)
        assertFalse(reentered.accepts(retryToken))
        val reentryToken = assertNotNull(reentered.beginPagination())
        assertTrue(reentered.accepts(reentryToken))
        assertTrue(reentryToken.generation > firstToken.generation)
    }

    @Test
    fun todayLocateIntentResolvesLiveShanghaiDateAndRequestsRefreshOrMonthSwitch() {
        val december = b06MonthData(month = month, today = today)
        assertEquals(
            DarkTodayLocateIntent(
                targetDate = today,
                targetMonth = month,
                monthSwitchRequired = false,
                refreshRequired = false,
            ),
            darkLedgerTodayLocateIntent(clockToday = today, data = december),
        )
        val nextDay = LocalDate(2026, 12, 18)
        assertEquals(
            DarkTodayLocateIntent(
                targetDate = nextDay,
                targetMonth = month,
                monthSwitchRequired = false,
                refreshRequired = true,
            ),
            darkLedgerTodayLocateIntent(clockToday = nextDay, data = december),
        )
        val newYear = LocalDate(2027, 1, 1)
        assertEquals(
            DarkTodayLocateIntent(
                targetDate = newYear,
                targetMonth = YearMonth(2027, 1),
                monthSwitchRequired = true,
                refreshRequired = true,
            ),
            darkLedgerTodayLocateIntent(clockToday = newYear, data = december),
        )
        // No clock wired: fall back to the snapshot's today without forcing a reload.
        assertEquals(
            DarkTodayLocateIntent(
                targetDate = today,
                targetMonth = month,
                monthSwitchRequired = false,
                refreshRequired = false,
            ),
            darkLedgerTodayLocateIntent(clockToday = null, data = december),
        )
    }

    @Test
    fun todayEmptyQuickEntryKeepsLocateTargetAcrossSaveRefreshAndClearsOnCancel() {
        val target = DarkTodayEmptyQuickEntryTarget(date = today, dataVersionAtLaunch = 4)
        // While the sheet is open the target is retained.
        assertEquals(target, darkTodayEmptyQuickEntryTargetAfterSheet(target, quickEntryActive = true, dataVersion = 4))
        // Cancelling the sheet without a write drops the target.
        assertNull(darkTodayEmptyQuickEntryTargetAfterSheet(target, quickEntryActive = false, dataVersion = 4))
        // Saving advances dataVersion; the target survives the sheet closing.
        val saved = darkTodayEmptyQuickEntryTargetAfterSheet(target, quickEntryActive = false, dataVersion = 5)
        assertEquals(target, saved)
        // A stale snapshot (refresh still in flight) must not consume the target.
        assertNull(
            darkTodayEmptyQuickEntryTargetReady(
                target = saved,
                quickEntryActive = false,
                dataVersion = 5,
                snapshotFresh = false,
                loadedToday = today,
            ),
        )
        // Once the refreshed snapshot lands, the retained target is ready to rerun the plan.
        assertEquals(
            saved,
            darkTodayEmptyQuickEntryTargetReady(
                target = saved,
                quickEntryActive = false,
                dataVersion = 5,
                snapshotFresh = true,
                loadedToday = today,
            ),
        )
        // A rolled-over day invalidates the target.
        assertNull(
            darkTodayEmptyQuickEntryTargetReady(
                target = saved,
                quickEntryActive = false,
                dataVersion = 5,
                snapshotFresh = true,
                loadedToday = day,
            ),
        )

        // Root cause regression: 200 future rows still fill page one after the refreshed snapshot
        // confirms a new Today transaction, so the plan opens the bounded day read.
        val futureRow = b06EntryItem("tx-future-loaded", "2026-12-28T02:00:00Z")
        val refreshed =
            b06MonthData(
                month = month,
                today = today,
                dayGroups = listOf(DarkLedgerDayGroup(LocalDate(2026, 12, 28), listOf(futureRow))),
                daySummaries =
                    listOf(
                        b06DaySummary(
                            date = today,
                            currencies = listOf(b06CurrencySummary(netExpenseMinorUnits = 100L, transactionCount = 1)),
                            transactionCount = 1,
                        ),
                    ),
                total = 201,
                nextCursor = cursor,
            )
        assertEquals(DarkLedgerTodayPlan.ReadDayWindow(today), darkLedgerTodayPlan(refreshed, refreshed.items, today))
        // If the refreshed page already contains Today's new row, locating scrolls to it instead.
        val todayRow = b06EntryItem("tx-today-new", "2026-12-17T02:00:00Z")
        val withTodayLoaded = refreshed.copy(dayGroups = refreshed.dayGroups + DarkLedgerDayGroup(today, listOf(todayRow)))
        assertEquals(DarkLedgerTodayPlan.ScrollToLoadedDay(today), darkLedgerTodayPlan(withTodayLoaded, withTodayLoaded.items, today))
    }

    @Test
    fun todayEmptyQuickEntryRetainsLocateTargetAcrossRetryableRefreshFailures() {
        val saved = DarkTodayEmptyQuickEntryTarget(date = today, dataVersionAtLaunch = 4)
        val refreshed = b06MonthData(month = month, today = today)
        val otherMonth = b06MonthData(month = YearMonth(2026, 11), today = today)
        // Transient read failure after the save must not drop the retained target.
        assertEquals(
            saved,
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = saved,
                outcome = DarkLedgerMonthLandingOutcome.Land,
                result = DarkLedgerMonthResult.Unavailable("boom"),
            ),
        )
        // A retryable generation race leaves the target intact for the retry.
        assertEquals(
            saved,
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = saved,
                outcome = DarkLedgerMonthLandingOutcome.Retryable("generation changed"),
                result = DarkLedgerMonthResult.Loaded(refreshed),
            ),
        )
        // A missing gateway / not-ready read is transient too and preserves the target.
        assertEquals(
            saved,
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = saved,
                outcome = null,
                result = null,
            ),
        )
        // A superseded request never touches the retained target.
        assertEquals(
            saved,
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = saved,
                outcome = DarkLedgerMonthLandingOutcome.Superseded,
                result = DarkLedgerMonthResult.Loaded(otherMonth),
            ),
        )
        // Retrying successfully for the same month keeps the target so the loaded content can
        // locate the saved transaction and then clear it once located.
        val retried =
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = saved,
                outcome = DarkLedgerMonthLandingOutcome.Land,
                result = DarkLedgerMonthResult.Loaded(refreshed),
            )
        assertEquals(saved, retried)
        assertEquals(
            retried,
            darkTodayEmptyQuickEntryTargetReady(
                target = retried,
                quickEntryActive = false,
                dataVersion = 5,
                snapshotFresh = true,
                loadedToday = today,
            ),
        )
        // A different month landing drops the stale target, and no target stays null.
        assertNull(
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = saved,
                outcome = DarkLedgerMonthLandingOutcome.Land,
                result = DarkLedgerMonthResult.Loaded(otherMonth),
            ),
        )
        assertNull(
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = null,
                outcome = DarkLedgerMonthLandingOutcome.Land,
                result = DarkLedgerMonthResult.Loaded(refreshed),
            ),
        )
    }
}
