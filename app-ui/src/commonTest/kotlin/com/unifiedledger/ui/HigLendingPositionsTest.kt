package com.unifiedledger.ui

import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNTS_LENDING_POSITION_SUBTITLE
import com.unifiedledger.ui.hig.screens.HIG_ACCOUNTS_LENDING_POSITION_TITLE
import com.unifiedledger.ui.hig.screens.HIG_LENDING_COUNTERPARTIES
import com.unifiedledger.ui.hig.screens.HIG_LENDING_DASH
import com.unifiedledger.ui.hig.screens.HIG_LENDING_POSITIONS_EMPTY_TEXT
import com.unifiedledger.ui.hig.screens.HIG_LENDING_TOTAL_BORROWED
import com.unifiedledger.ui.hig.screens.HIG_LENDING_TOTAL_LENT
import com.unifiedledger.ui.hig.screens.HigAccountsGroup
import com.unifiedledger.ui.hig.screens.HigAccountsRowAction
import com.unifiedledger.ui.hig.screens.HigLendingPositionsFace
import com.unifiedledger.ui.hig.screens.higAccountsGroups
import com.unifiedledger.ui.hig.screens.higAccountsRowClick
import com.unifiedledger.ui.hig.screens.higLendingCheckedAdd
import com.unifiedledger.ui.hig.screens.higLendingCounterpartyTitle
import com.unifiedledger.ui.hig.screens.higLendingHistoryRows
import com.unifiedledger.ui.hig.screens.higLendingLentTotals
import com.unifiedledger.ui.hig.screens.higLendingPositionsBackEnabled
import com.unifiedledger.ui.hig.screens.higLendingPositionsFace
import com.unifiedledger.ui.hig.screens.higLendingPositionsPresentation
import com.unifiedledger.ui.hig.screens.higLendingTotalsText
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * S4-5a's lending-positions page (G1–G5 of `local/artifacts/hig-s4-5/task-book-5a.md`).
 *
 * Two halves, both pure:
 *
 * - PRESENTATION — the §12.2 projection: the per-currency 总借出 checked sum, the 总借入 dash that no
 *   product source can fill, the 往来对象 row shape and the append-only history with its cumulative
 *   balance, plus the mask reaching every amount string and the fail-closed face decision.
 * - STATE MACHINE — `OpenLendingPositions` carries the exact overview, the family is absorbed outside
 *   its own states (never an ISE), the request/landing pair is token-gated (a late payload is dropped
 *   whole), a failed or unwired read never becomes an empty listing, and Back returns the preserved
 *   overview.
 *
 * No facade, no Compose runtime, no clock drift: every value is synthetic.
 */
class HigLendingPositionsTest {
    private val ledgerId = LedgerId("ledger-lending-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val counterparty = CounterpartyId("counterparty-1")
    private val reducer: P503Reducer =
        P503ReducerImpl(
            ParseManualExpenseAmount(),
            cny,
            LedgerClock { Instant.parse("2026-12-10T00:00:00Z") },
        )

    // ---- G2: open / absorb / request / landing / back ----

    private fun overview(): P503AppState.OverviewEmpty = P503AppState.OverviewEmpty(state = LedgerCurrentStateForTests.empty(ledgerId))

    @Test
    fun openingCarriesTheExactPreservedOverviewAndReadsNothing() {
        val overview = overview()
        val opened = assertIs<P503AppState.LendingPositions>(reducer.reduce(overview, P503UiEvent.OpenLendingPositions))
        assertSame(overview, opened.overview)
        // D-S4-5a-2: opening dispatches no read; the host requests it right after this event.
        assertNull(opened.loaded)
        assertFalse(opened.loading)
        assertFalse(opened.failure)
        assertFalse(opened.unwired)
        assertEquals(0L, opened.requestToken)
        assertEquals(HigLendingPositionsFace.LOADING, higLendingPositionsFace(opened))
    }

    @Test
    fun theWholeFamilyIsAbsorbedOutsideItsOwnStates() {
        // Table 6.2a: a late/stale dispatch can never reach `unhandled` and turn into an ISE.
        val overview = overview()
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RequestLendingPositions(1L)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.LendingPositionsLanded(1L, positions = emptyList())))
        val ready = P503AppState.Ready()
        assertSame(ready, reducer.reduce(ready, P503UiEvent.OpenLendingPositions))
        assertSame(ready, reducer.reduce(ready, P503UiEvent.RequestLendingPositions(1L)))
    }

    @Test
    fun theRequestStartsTheSingleFlightMarkerWithItsToken() {
        val opened = open()
        val requested = assertIs<P503AppState.LendingPositions>(reducer.reduce(opened, P503UiEvent.RequestLendingPositions(1L)))
        assertEquals(1L, requested.requestToken)
        assertTrue(requested.loading)
        // A not-newer token is absorbed whole (a duplicate host request never re-reads).
        assertSame(requested, reducer.reduce(requested, P503UiEvent.RequestLendingPositions(1L)))
        assertSame(requested, reducer.reduce(requested, P503UiEvent.RequestLendingPositions(0L)))
    }

    @Test
    fun aLateOrDuplicatedLandingIsDroppedWhole() {
        val requested = request(2L)
        val listing = listOf(position())
        assertSame(requested, reducer.reduce(requested, P503UiEvent.LendingPositionsLanded(1L, listing)))
        val landed = assertIs<P503AppState.LendingPositions>(reducer.reduce(requested, P503UiEvent.LendingPositionsLanded(2L, listing)))
        assertEquals(listing, landed.loaded)
        assertFalse(landed.loading)
        // The same request cannot land twice (the in-flight marker gates it).
        assertSame(landed, reducer.reduce(landed, P503UiEvent.LendingPositionsLanded(2L, listOf(position(name = "后来者")))))
    }

    @Test
    fun theSuccessfulLandingBecomesTheReadyListing() {
        val listing = listOf(position(history = listOf(historyEntry())))
        val landed = landing(1L, listing)
        assertEquals(HigLendingPositionsFace.READY, higLendingPositionsFace(landed))
        assertEquals(listing, landed.loaded)
    }

    @Test
    fun aFailedReadNeverBecomesAnEmptyListing() {
        // G4 fail-closed: a `null` listing is the failure arm, NOT 「no position」.
        val failed = landing(1L, positions = null)
        assertEquals(HigLendingPositionsFace.FAILED, higLendingPositionsFace(failed))
        assertNull(failed.loaded)
        assertTrue(failed.failure)
        assertFalse(failed.unwired)
    }

    @Test
    fun anUnwiredGraphLandsItsOwnFace() {
        val unwired = landing(1L, positions = null, unwired = true)
        assertEquals(HigLendingPositionsFace.UNWIRED, higLendingPositionsFace(unwired))
        assertTrue(unwired.unwired)
        assertFalse(unwired.failure)
    }

    @Test
    fun aReadThatReallyFoundNoPositionIsTheReadyEmptyFace() {
        val landed = landing(1L, emptyList())
        assertEquals(HigLendingPositionsFace.READY, higLendingPositionsFace(landed))
        assertEquals(emptyList(), landed.loaded)
    }

    @Test
    fun backReturnsTheExactPreservedOverview() {
        // The whole path carries ONE overview instance: open → request → landing → Back returns it.
        val opened = open()
        assertSame(opened.overview, reducer.reduce(opened, P503UiEvent.Back))
        val requested = assertIs<P503AppState.LendingPositions>(reducer.reduce(opened, P503UiEvent.RequestLendingPositions(1L)))
        val landed =
            assertIs<P503AppState.LendingPositions>(
                reducer.reduce(requested, P503UiEvent.LendingPositionsLanded(1L, listOf(position()))),
            )
        assertSame(opened.overview, landed.overview)
        assertSame(opened.overview, reducer.reduce(landed, P503UiEvent.Back))
    }

    @Test
    fun monthlyCycleLandingUpdatesTheCarriedOverviewInPlace() {
        // The landing hop is state-ungated: a month read issued before the page opened can complete
        // while it is open, so it converges the carried overview instead of reaching `unhandled`.
        val opened = open()
        val activity =
            MonthlyActivity(
                ledgerId = ledgerId,
                month = YearMonth(2026, 12),
                currencies = emptyList(),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
            )
        val updated =
            assertIs<P503AppState.LendingPositions>(
                reducer.reduce(opened, P503UiEvent.MonthlyActivityResult(MonthlyActivityResult.Success(activity), emptyList())),
            )
        assertEquals(activity, updated.overview.monthlyActivity)
        assertEquals(emptyList(), updated.overview.selectableMonths)
        assertFalse(updated.overview.monthlyReloadRequired)
    }

    // ---- G5: the page's back-channel truth ----

    @Test
    fun thePageAlwaysHasABackTarget() {
        // The page carries no submitting marker (its only in-flight work is an absorbable read), so the
        // system back channel is enabled in EVERY face — the truth the `isBackEnabled` branch wires.
        assertTrue(higLendingPositionsBackEnabled())
    }

    // ---- G1/G4: the §12.2 projection ----

    @Test
    fun theLentTotalIsCheckedSummedPerCurrency() {
        val positions =
            listOf(
                position(name = "甲", minorUnits = 12_345L),
                position(name = "乙", minorUnits = 55L),
                position(name = "丙", currency = usd, minorUnits = 700L),
            )
        val totals = higLendingLentTotals(positions, masked = false)
        assertEquals(listOf("CNY", "USD"), totals.map { total -> total.currencyCode })
        assertEquals("CNY 124.00", totals[0].amountText)
        assertEquals("USD 7.00", totals[1].amountText)
        // The one sentence joins the currencies without ever merging them.
        assertEquals("CNY 124.00 · USD 7.00", higLendingTotalsText(totals))
    }

    @Test
    fun anOverflowingTotalStatesNothingForTheWholeFace() {
        // Checked add: an unrepresentable total states NOTHING for the whole 总借出 sentence — an
        // incomplete sum is not a sum (the higDayNetExpenses precedent), so no partial per-currency
        // line and no surviving sibling currency is presented as the total.
        assertNull(higLendingCheckedAdd(Long.MAX_VALUE, 1L))
        assertNull(higLendingCheckedAdd(Long.MIN_VALUE, -1L))
        assertEquals(0L, higLendingCheckedAdd(-1L, 1L))
        val positions =
            listOf(
                position(name = "甲", minorUnits = Long.MAX_VALUE),
                position(name = "乙", minorUnits = 1L),
                position(name = "丙", currency = usd, minorUnits = 700L),
            )
        val totals = higLendingLentTotals(positions, masked = false)
        assertEquals(emptyList(), totals)
        assertEquals(HIG_LENDING_DASH, higLendingTotalsText(totals))
    }

    @Test
    fun theBorrowedTotalIsAlwaysTheHonestDash() {
        // §12.2/§17 item 4: 借入 has no product source at all, so no read could ever fill it.
        assertEquals(HIG_LENDING_DASH, higLendingPositionsPresentation(emptyList(), masked = false).borrowedText)
        assertEquals(
            HIG_LENDING_DASH,
            higLendingPositionsPresentation(listOf(position()), masked = false).borrowedText,
        )
        assertEquals("—", HIG_LENDING_DASH)
        assertEquals("总借出", HIG_LENDING_TOTAL_LENT)
        assertEquals("总借入", HIG_LENDING_TOTAL_BORROWED)
        assertEquals("往来对象", HIG_LENDING_COUNTERPARTIES)
        assertEquals("暂无借贷头寸。", HIG_LENDING_POSITIONS_EMPTY_TEXT)
    }

    @Test
    fun aCounterpartyRowCarriesItsNameAndItsOwnCurrencyBalance() {
        val presentation = higLendingPositionsPresentation(listOf(position(name = "张三", minorUnits = 20_000L)), masked = false)
        val row = presentation.positions.single()
        assertEquals("counterparty-1", row.counterpartyId)
        assertEquals("张三 · CNY 200.00", row.title)
        assertEquals("CNY 200.00", row.balanceText)
        assertEquals("张三 · CNY 200.00", higLendingCounterpartyTitle("张三", "CNY 200.00"))
    }

    @Test
    fun theHistoryIsAppendOnlyAndStatesItsCumulativeBalance() {
        val history =
            listOf(
                historyEntry(entryId = "entry-1", behavior = ManualLendingBehavior.LEND, amountMinor = 30_000L, balanceAfter = 30_000L),
                historyEntry(entryId = "entry-2", behavior = ManualLendingBehavior.COLLECT, amountMinor = 10_000L, balanceAfter = 20_000L),
            )
        val rows = higLendingHistoryRows(history, cny, masked = false)
        assertEquals(listOf("entry-1", "entry-2"), rows.map { row -> row.key })
        assertEquals("2026-12-10 · 借出", rows[0].label)
        assertEquals("CNY 300.00 · 余额 CNY 300.00", rows[0].value)
        assertEquals("2026-12-10 · 收回", rows[1].label)
        assertEquals("CNY 100.00 · 余额 CNY 200.00", rows[1].value)
        // The port's frozen order is never re-sorted by the UI.
        val reversed = higLendingHistoryRows(history.reversed(), cny, masked = false)
        assertEquals(listOf("entry-2", "entry-1"), reversed.map { row -> row.key })
    }

    @Test
    fun everyAmountRendersThroughTheDisplayMask() {
        // G4: totals, object balances, movements and cumulative balances all pass the mask; the date and
        // the direction words keep their digits/words (only the amount run is masked).
        val presentation =
            higLendingPositionsPresentation(
                listOf(position(name = "张三", minorUnits = 123_456L, history = listOf(historyEntry()))),
                masked = true,
            )
        val maskedToken = maskAmountText("1")
        assertEquals("CNY $maskedToken", presentation.lentTotals.single().amountText)
        val row = presentation.positions.single()
        assertEquals("张三 · CNY $maskedToken", row.title)
        assertEquals("CNY $maskedToken", row.balanceText)
        val historyRow = row.history.single()
        assertEquals("2026-12-10 · 借出", historyRow.label)
        assertTrue(historyRow.value.contains(maskedToken))
        assertFalse(historyRow.value.contains("200.00"))
        assertFalse(historyRow.value.contains("1234.56"))
        // Nothing is masked when the setting is off (the desktop/test default).
        assertEquals(
            "CNY 1234.56",
            higLendingPositionsPresentation(listOf(position(minorUnits = 123_456L)), masked = false).lentTotals.single().amountText,
        )
    }

    // ---- G3: the accounts-tab entry ----

    @Test
    fun theLendingGroupRowOpensOnlyWhenTheHostWiredIt() {
        val wired = higAccountsGroups(lendingPositionsWired = true).single { group -> group.group == HigAccountsGroup.LENDING }
        val unwired = higAccountsGroups().single { group -> group.group == HigAccountsGroup.LENDING }
        assertTrue(wired.rows[0].enabled)
        assertEquals(HigAccountsRowAction.OPEN_LENDING_POSITIONS, wired.rows[0].action)
        // The 借入-side placeholder stays inert in both graphs (§17 item 4).
        assertFalse(wired.rows[1].enabled)
        assertEquals(HigAccountsRowAction.NONE, wired.rows[1].action)
        assertFalse(unwired.rows[0].enabled)
        assertEquals(HigAccountsRowAction.NONE, unwired.rows[0].action)
        // The row's words are the §12.2 words the placeholder already carried (no new copy).
        assertEquals(HIG_ACCOUNTS_LENDING_POSITION_TITLE, wired.rows[0].title)
        assertEquals(HIG_ACCOUNTS_LENDING_POSITION_SUBTITLE, wired.rows[0].subtitle)
        // The row resolves to the host's open callback; an unwired host keeps it inert.
        var opened = 0
        val click =
            higAccountsRowClick(
                row = wired.rows[0],
                onOpenManagement = {},
                onOpenAccountFlow = null,
                sampleListScroll = null,
                onOpenLendingPositions = { opened++ },
            )
        requireNotNull(click)
        click()
        assertEquals(1, opened)
        assertNull(
            higAccountsRowClick(
                row = unwired.rows[0],
                onOpenManagement = {},
                onOpenAccountFlow = null,
                sampleListScroll = null,
                onOpenLendingPositions = { opened++ },
            ),
        )
        assertNull(
            higAccountsRowClick(
                row = wired.rows[0],
                onOpenManagement = {},
                onOpenAccountFlow = null,
                sampleListScroll = null,
                onOpenLendingPositions = null,
            ),
        )
    }

    // ---- fixtures ----

    private fun open(): P503AppState.LendingPositions = assertIs<P503AppState.LendingPositions>(reducer.reduce(overview(), P503UiEvent.OpenLendingPositions))

    private fun request(token: Long): P503AppState.LendingPositions = assertIs<P503AppState.LendingPositions>(reducer.reduce(open(), P503UiEvent.RequestLendingPositions(token)))

    private fun landing(
        token: Long,
        positions: List<LendingPositionView>?,
        unwired: Boolean = false,
    ): P503AppState.LendingPositions = assertIs<P503AppState.LendingPositions>(reducer.reduce(request(token), P503UiEvent.LendingPositionsLanded(token, positions, unwired)))

    private fun position(
        name: String = "张三",
        currency: CurrencyUnit = cny,
        minorUnits: Long = 30_000L,
        history: List<LendingPositionHistoryView> = emptyList(),
    ): LendingPositionView =
        LendingPositionView(
            counterpartyId = counterparty,
            name = name,
            currency = currency,
            principalBalanceMinor = minorUnits,
            history = history,
        )

    private fun historyEntry(
        entryId: String = "entry-1",
        behavior: ManualLendingBehavior = ManualLendingBehavior.LEND,
        amountMinor: Long = 20_000L,
        balanceAfter: Long = 20_000L,
    ): LendingPositionHistoryView =
        LendingPositionHistoryView(
            occurredAt = Instant.parse("2026-12-10T04:00:00Z"),
            entryId = entryId,
            behavior = behavior,
            amountMinor = amountMinor,
            principalBalanceAfterMinor = balanceAfter,
            transactionId = TransactionId("transaction-$entryId"),
        )
}
