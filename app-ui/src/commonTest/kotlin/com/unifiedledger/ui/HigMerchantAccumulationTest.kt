package com.unifiedledger.ui

import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_MERCHANT_ROW_TITLE
import com.unifiedledger.ui.hig.screens.HIG_MERCHANT_ACCUMULATION_EMPTY_TEXT
import com.unifiedledger.ui.hig.screens.HIG_MERCHANT_ACCUMULATION_NO_MERCHANTS_TEXT
import com.unifiedledger.ui.hig.screens.HIG_MERCHANT_ACCUMULATION_TITLE
import com.unifiedledger.ui.hig.screens.HigMerchantAccumulationFace
import com.unifiedledger.ui.hig.screens.higAnalysisMoreEntries
import com.unifiedledger.ui.hig.screens.higAnalysisShowsMoreAnalysis
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationBackEnabled
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationEmptyText
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationFace
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationFailureText
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationShiftedMonth
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationStepEdges
import com.unifiedledger.ui.hig.screens.higMerchantNetRowDescription
import com.unifiedledger.ui.hig.screens.higMerchantNetRows
import com.unifiedledger.ui.hig.screens.higMerchantRankMagnitude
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
 * S4-5b's merchant-accumulation page (G1–G5 of `local/artifacts/hig-s4-5/task-book-5b.md`).
 *
 * Two halves, both pure:
 *
 * - PRESENTATION — the §12.3 projection: the absolute-value ranking with its stable ties, the
 *   per-currency lines that are never merged, the sign that survives a refund, the two distinct empty
 *   facts, the typed failure copy, the mask reaching every amount string and the frozen period edges.
 * - STATE MACHINE — `OpenMerchantAccumulation` carries the exact overview and the host-resolved month,
 *   the family is absorbed outside its own states (never an ISE), the request/landing pair is
 *   token-gated (a late payload is dropped whole), a failed or unwired read never becomes an empty
 *   ranking, the month switch drops the previous month's payload, and Back returns the preserved
 *   overview.
 *
 * No facade, no Compose runtime, no clock drift: every value is synthetic.
 */
class HigMerchantAccumulationTest {
    private val ledgerId = LedgerId("ledger-merchant-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val december = YearMonth(2026, 12)
    private val november = YearMonth(2026, 11)
    private val october = YearMonth(2026, 10)
    private val reducer: P503Reducer =
        P503ReducerImpl(
            ParseManualExpenseAmount(),
            cny,
            LedgerClock { Instant.parse("2026-12-10T00:00:00Z") },
        )

    // ---- G2: open / absorb / request / landing / month switch / back ----

    private fun overview(
        selectedMonth: YearMonth? = december,
        selectableMonths: List<YearMonth> = listOf(october, november, december),
    ): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = LedgerCurrentStateForTests.empty(ledgerId),
            selectedMonth = selectedMonth,
            selectableMonths = selectableMonths,
        )

    @Test
    fun openingCarriesTheExactPreservedOverviewAndTheHostMonth() {
        val overview = overview()
        val opened =
            assertIs<P503AppState.MerchantAccumulation>(
                reducer.reduce(overview, P503UiEvent.OpenMerchantAccumulation(december)),
            )
        assertSame(overview, opened.overview)
        assertEquals(december, opened.month)
        // D-S4-5b-1/D-S4-5b-2: opening dispatches no read; the host requests it right after this event.
        assertNull(opened.loaded)
        assertFalse(opened.loading)
        assertNull(opened.failure)
        assertFalse(opened.unwired)
        assertEquals(0L, opened.requestToken)
        assertEquals(HigMerchantAccumulationFace.LOADING, higMerchantAccumulationFace(opened))
    }

    @Test
    fun theWholeFamilyIsAbsorbedOutsideItsOwnStates() {
        // Table 6.2a: a late/stale dispatch can never reach `unhandled` and turn into an ISE.
        val overview = overview()
        assertSame(overview, reducer.reduce(overview, P503UiEvent.SelectMerchantAccumulationMonth(november)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RequestMerchantAccumulation(1L)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.MerchantAccumulationLanded(1L, rows = emptyList())))
        val ready = P503AppState.Ready()
        assertSame(ready, reducer.reduce(ready, P503UiEvent.OpenMerchantAccumulation(december)))
        assertSame(ready, reducer.reduce(ready, P503UiEvent.RequestMerchantAccumulation(1L)))
        // A pre-existing state that carries an overview absorbs the family too (no ISE on a detour).
        val lending = reducer.reduce(overview, P503UiEvent.OpenLendingPositions)
        assertSame(lending, reducer.reduce(lending, P503UiEvent.RequestMerchantAccumulation(1L)))
    }

    @Test
    fun theRequestStartsTheSingleFlightMarkerWithItsToken() {
        val opened = open()
        val requested =
            assertIs<P503AppState.MerchantAccumulation>(
                reducer.reduce(opened, P503UiEvent.RequestMerchantAccumulation(1L)),
            )
        assertEquals(1L, requested.requestToken)
        assertTrue(requested.loading)
        // A not-newer token is absorbed whole (a duplicate host request never re-reads).
        assertSame(requested, reducer.reduce(requested, P503UiEvent.RequestMerchantAccumulation(1L)))
        assertSame(requested, reducer.reduce(requested, P503UiEvent.RequestMerchantAccumulation(0L)))
    }

    @Test
    fun aLateOrDuplicatedLandingIsDroppedWhole() {
        val requested = request(2L)
        val ranking = listOf(row(name = "甲", minorUnits = 10_000L))
        assertSame(requested, reducer.reduce(requested, P503UiEvent.MerchantAccumulationLanded(1L, ranking)))
        val landed =
            assertIs<P503AppState.MerchantAccumulation>(
                reducer.reduce(requested, P503UiEvent.MerchantAccumulationLanded(2L, ranking)),
            )
        assertEquals(ranking, landed.loaded)
        assertFalse(landed.loading)
        // The same request cannot land twice (the in-flight marker gates it).
        assertSame(landed, reducer.reduce(landed, P503UiEvent.MerchantAccumulationLanded(2L, listOf(row(name = "后来者")))))
    }

    @Test
    fun aSuccessfulLandingBecomesTheReadyRanking() {
        val ranking = listOf(row(name = "甲", minorUnits = 10_000L), row(name = "乙", minorUnits = 55L))
        val landed = landing(1L, ranking)
        assertEquals(HigMerchantAccumulationFace.READY, higMerchantAccumulationFace(landed))
        assertEquals(ranking, landed.loaded)
        assertNull(landed.failure)
    }

    @Test
    fun aFailedReadNeverBecomesAnEmptyRanking() {
        // D-S4-5b-2 fail-closed: a `null` payload is the failure arm, NOT 「no merchant」 — one failed
        // merchant drops the WHOLE page.
        val failed = landing(1L, rows = null, failure = TagMerchantFilterFailureCode.FILTER_CATALOG_GENERATION_MISMATCH)
        assertEquals(HigMerchantAccumulationFace.FAILED, higMerchantAccumulationFace(failed))
        assertNull(failed.loaded)
        assertEquals(TagMerchantFilterFailureCode.FILTER_CATALOG_GENERATION_MISMATCH, failed.failure)
        assertFalse(failed.unwired)
        // A host that lost its typed code (a not-Ready runtime) still lands the typed outage, never an
        // empty ranking.
        val codeless = landing(1L, rows = null)
        assertEquals(HigMerchantAccumulationFace.FAILED, higMerchantAccumulationFace(codeless))
        assertEquals(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE, codeless.failure)
    }

    @Test
    fun anUnwiredGraphLandsItsOwnFace() {
        val unwired = landing(1L, rows = null, unwired = true)
        assertEquals(HigMerchantAccumulationFace.UNWIRED, higMerchantAccumulationFace(unwired))
        assertTrue(unwired.unwired)
        assertNull(unwired.failure)
    }

    @Test
    fun aReadThatReallyFoundNoMerchantIsTheReadyEmptyFace() {
        val landed = landing(1L, emptyList())
        assertEquals(HigMerchantAccumulationFace.READY, higMerchantAccumulationFace(landed))
        assertEquals(emptyList(), landed.loaded)
        assertEquals(HIG_MERCHANT_ACCUMULATION_NO_MERCHANTS_TEXT, higMerchantAccumulationEmptyText(landed.loaded.orEmpty()))
    }

    @Test
    fun backReturnsTheExactPreservedOverview() {
        // The whole path carries ONE overview instance: open → request → landing → Back returns it.
        val opened = open()
        assertSame(opened.overview, reducer.reduce(opened, P503UiEvent.Back))
        val requested = assertIs<P503AppState.MerchantAccumulation>(reducer.reduce(opened, P503UiEvent.RequestMerchantAccumulation(1L)))
        val landed =
            assertIs<P503AppState.MerchantAccumulation>(
                reducer.reduce(requested, P503UiEvent.MerchantAccumulationLanded(1L, listOf(row()))),
            )
        assertSame(opened.overview, landed.overview)
        assertSame(opened.overview, reducer.reduce(landed, P503UiEvent.Back))
    }

    @Test
    fun theMonthSwitchMovesOnlyThePageCursorAndDropsTheOldPayload() {
        val landed = landing(1L, listOf(row(name = "甲", minorUnits = 10_000L)))
        val switched =
            assertIs<P503AppState.MerchantAccumulation>(
                reducer.reduce(landed, P503UiEvent.SelectMerchantAccumulationMonth(november)),
            )
        assertEquals(november, switched.month)
        // The previous month's ranking can never be presented under the new month's label.
        assertNull(switched.loaded)
        assertFalse(switched.loading)
        // The same month is absorbed whole (no churn, no re-read).
        assertSame(switched, reducer.reduce(switched, P503UiEvent.SelectMerchantAccumulationMonth(november)))
        // The carried overview (tab/month/payload) is never written by the page's own cursor.
        assertSame(landed.overview, switched.overview)
        assertEquals(december, switched.overview.selectedMonth)
    }

    @Test
    fun monthlyCycleLandingUpdatesTheCarriedOverviewInPlace() {
        // The landing hop is state-ungated: a month read issued before the page opened can complete
        // while it is open, so it converges the carried overview instead of reaching `unhandled`.
        val opened = open()
        val activity =
            MonthlyActivity(
                ledgerId = ledgerId,
                month = december,
                currencies = emptyList(),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
            )
        val updated =
            assertIs<P503AppState.MerchantAccumulation>(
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
        assertTrue(higMerchantAccumulationBackEnabled())
    }

    // ---- G1/G4: the §12.3 projection ----

    @Test
    fun theRankingIsAbsoluteValueDescendingWithStableTies() {
        val rows =
            listOf(
                row(name = "A", minorUnits = 10_000L),
                // A refund ranks by its magnitude, not by its sign.
                row(name = "B", minorUnits = -30_000L),
                row(name = "C", minorUnits = 5_000L),
                row(name = "D", minorUnits = 10_000L),
            )
        val ranked = higMerchantNetRows(rows, masked = false)
        // 300.00 > 100.00 (A and D tie, broken by name) > 50.00.
        assertEquals(listOf("B", "A", "D", "C"), ranked.map { it.name })
        // Same name → the stable id completes the total order.
        val sameName =
            higMerchantNetRows(
                listOf(row(id = "merchant-2", name = "同名", minorUnits = 10_000L), row(id = "merchant-1", name = "同名", minorUnits = 10_000L)),
                masked = false,
            )
        assertEquals(listOf("merchant-1", "merchant-2"), sameName.map { it.merchantId })
    }

    @Test
    fun aMerchantWithoutActivityIsNeverAZero() {
        // An EMPTY per-currency map is a genuine "no matching transaction this month": it is dropped from
        // the ranking (never `0.00`) and the page states the 「no spending」 sentence instead of a zero row.
        val rows = listOf(row(name = "甲", maps = emptyList()), row(name = "乙", maps = emptyList()))
        assertEquals(emptyList(), higMerchantNetRows(rows, masked = false))
        assertEquals(HIG_MERCHANT_ACCUMULATION_EMPTY_TEXT, higMerchantAccumulationEmptyText(rows))
        // A payload with NO merchant at all is the OTHER empty fact.
        assertEquals(HIG_MERCHANT_ACCUMULATION_NO_MERCHANTS_TEXT, higMerchantAccumulationEmptyText(emptyList()))
        // A genuine zero (a refund that exactly offsets the spending) IS a row: the map is not empty.
        assertEquals(1, higMerchantNetRows(listOf(row(name = "甲", minorUnits = 0L)), masked = false).size)
        assertNull(higMerchantAccumulationEmptyText(listOf(row(name = "甲", minorUnits = 0L))))
    }

    @Test
    fun currenciesAreNeverMergedAndTheSignSurvives() {
        val rows =
            listOf(
                row(
                    name = "甲",
                    maps = listOf(cny to 10_000L, usd to 700L),
                ),
                row(name = "乙", minorUnits = -5_000L),
            )
        val ranked = higMerchantNetRows(rows, masked = false)
        val cnyThenUsd = ranked.single { it.name == "甲" }
        // One line per currency, never one merged number (D-120); the existing (code, precision) order.
        assertEquals(listOf("CNY", "USD"), cnyThenUsd.currencies.map { it.currencyCode })
        // P1 r1: the line's amount text is AMOUNT-ONLY — the code is the row label, never part of the value.
        assertEquals(listOf("100.00", "7.00"), cnyThenUsd.currencies.map { it.amountText })
        // A refund stays negative (支出为正、退款负向抵减).
        assertEquals(listOf("-50.00"), ranked.single { it.name == "乙" }.currencies.map { it.amountText })
        // The one announcement is composed from the same visible pieces (G4 同源).
        assertEquals("甲，CNY 100.00，USD 7.00", cnyThenUsd.description)
        assertEquals(
            "甲，CNY 100.00，USD 7.00",
            higMerchantNetRowDescription("甲", cnyThenUsd.currencies),
        )
        // P1 r1: each currency code appears EXACTLY ONCE across the painted line + its announcement —
        // the label carries it and the amount never repeats it (the pre-r1 shape produced `CNY CNY 100.00`).
        assertEquals(1, cnyThenUsd.description.split("CNY").size - 1)
        assertEquals(1, cnyThenUsd.description.split("USD").size - 1)
        cnyThenUsd.currencies.forEach { line ->
            assertFalse(line.amountText.contains(line.currencyCode), "${line.currencyCode} repeated inside its own amount")
        }
    }

    @Test
    fun everyAmountRendersThroughTheDisplayMask() {
        val maskedRows = higMerchantNetRows(listOf(row(name = "甲", minorUnits = -12_345L)), masked = true)
        val maskedRow = maskedRows.single()
        val line = maskedRow.currencies.single()
        assertEquals("CNY", line.currencyCode)
        // Only the numeric run is masked: the code (the row's label, not the amount) and the sign survive.
        assertEquals("-${maskAmountText("1")}", line.amountText)
        assertFalse(line.amountText.contains("123.45"))
        assertTrue(maskedRow.description.contains(maskAmountText("1")))
        assertFalse(maskedRow.description.contains("123.45"))
        // The masked announcement states the code once (`甲，CNY -••••`), never twice.
        assertEquals(1, maskedRow.description.split("CNY").size - 1)
        // Nothing is masked when the setting is off (the desktop/test default).
        assertEquals(
            "-123.45",
            higMerchantNetRows(listOf(row(name = "甲", minorUnits = -12_345L)), masked = false)
                .single()
                .currencies
                .single()
                .amountText,
        )
    }

    @Test
    fun theRankMagnitudeIsTheLargestPerCurrencyMagnitude() {
        // Currencies are never summed: the ranking key is the single largest absolute movement.
        assertEquals(20_000L, higMerchantRankMagnitude(row(maps = listOf(cny to 10_000L, usd to -20_000L))))
        assertEquals(0L, higMerchantRankMagnitude(row(maps = emptyList())))
        // Long.MIN_VALUE has no positive `Long` magnitude; the display-only approximation is MAX_VALUE.
        assertEquals(Long.MAX_VALUE, higMerchantRankMagnitude(row(maps = listOf(cny to Long.MIN_VALUE))))
    }

    @Test
    fun thePeriodEdgesAreTheFrozenDomain() {
        val opened = open()
        val edges = higMerchantAccumulationStepEdges(opened)
        // The frozen `monthStepEdges` rule over the carried selectable months: the domain's EXTREME in
        // that direction (`firstOrNull`/`lastOrNull`), not the adjacent month.
        assertEquals(october, edges.previous)
        assertEquals(null, edges.next)
        assertNull(higMerchantAccumulationShiftedMonth(opened, 1))
        assertEquals(october, higMerchantAccumulationShiftedMonth(opened, -1))
        // A closed edge is a no-op for the host (no state change, no wasted read).
        assertNull(higMerchantAccumulationShiftedMonth(opened, 0))
        val atOctober = reducer.reduce(opened, P503UiEvent.SelectMerchantAccumulationMonth(october))
        val landed = assertIs<P503AppState.MerchantAccumulation>(atOctober)
        // monthStepEdges takes the OUTERMOST neighbour on each side (`firstOrNull`/`lastOrNull`).
        assertNull(higMerchantAccumulationShiftedMonth(landed, -1))
        assertEquals(december, higMerchantAccumulationShiftedMonth(landed, 1))
        assertEquals(HIG_MERCHANT_ACCUMULATION_TITLE, "商家累计")
    }

    @Test
    fun everyTypedFailureStatesItsOwnCause() {
        val sentences = TagMerchantFilterFailureCode.entries.map { code -> higMerchantAccumulationFailureText(code) }
        assertEquals(sentences.size, sentences.distinct().size)
        // D-375 第 13 条: 失败文案只陈述状态，不写「请重试」这类操作说明。
        sentences.forEach { sentence -> assertFalse(sentence.contains("重试")) }
        assertEquals(
            "商家累计读取失败。",
            higMerchantAccumulationFailureText(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
        )
        assertEquals(
            "商家目录已更新。",
            higMerchantAccumulationFailureText(TagMerchantFilterFailureCode.FILTER_CATALOG_GENERATION_MISMATCH),
        )
    }

    // ---- G3: the analysis 更多分析 entry ----

    @Test
    fun theMerchantRowIsOfferedOnlyWhenTheHostWiredIt() {
        assertEquals("商家", HIG_ANALYSIS_MERCHANT_ROW_TITLE)
        // No wired route → no row (no dead affordance) and the group can still exist for the others.
        assertFalse(higAnalysisMoreEntries(null, null, null).merchant)
        assertFalse(higAnalysisShowsMoreAnalysis(higAnalysisMoreEntries(null, null, null)))
        // The merchant row alone is enough to keep the group.
        val merchantOnly = higAnalysisMoreEntries(null, null, null, {})
        assertTrue(merchantOnly.merchant)
        assertTrue(higAnalysisShowsMoreAnalysis(merchantOnly))
        // The three pre-existing rows are unchanged by the new fourth argument.
        val all = higAnalysisMoreEntries({}, {}, {}, {})
        assertTrue(all.reportDrilldown)
        assertTrue(all.calendar)
        assertTrue(all.budgetConfig)
        assertTrue(all.merchant)
        assertTrue(higAnalysisShowsMoreAnalysis(all))
    }

    // ---- fixtures ----

    private fun open(): P503AppState.MerchantAccumulation =
        assertIs<P503AppState.MerchantAccumulation>(
            reducer.reduce(overview(), P503UiEvent.OpenMerchantAccumulation(december)),
        )

    private fun request(token: Long): P503AppState.MerchantAccumulation =
        assertIs<P503AppState.MerchantAccumulation>(
            reducer.reduce(open(), P503UiEvent.RequestMerchantAccumulation(token)),
        )

    private fun landing(
        token: Long,
        rows: List<MerchantAccumulationRow>?,
        failure: TagMerchantFilterFailureCode? = null,
        unwired: Boolean = false,
    ): P503AppState.MerchantAccumulation =
        assertIs<P503AppState.MerchantAccumulation>(
            reducer.reduce(request(token), P503UiEvent.MerchantAccumulationLanded(token, rows, failure, unwired)),
        )

    private fun row(
        id: String = "merchant-1",
        name: String = "甲",
        minorUnits: Long = 10_000L,
        maps: List<Pair<CurrencyUnit, Long>> = listOf(cny to minorUnits),
    ): MerchantAccumulationRow =
        MerchantAccumulationRow(
            merchantId = MerchantId(id),
            name = name,
            netExpenseByCurrency = maps.toMap(),
        )
}
