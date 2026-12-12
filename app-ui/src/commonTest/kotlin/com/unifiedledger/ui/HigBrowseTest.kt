package com.unifiedledger.ui

import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.hig.screens.HIG_BROWSE_MERCHANTS_EMPTY_TEXT
import com.unifiedledger.ui.hig.screens.HIG_BROWSE_MERCHANTS_TITLE
import com.unifiedledger.ui.hig.screens.HIG_BROWSE_TAGS_EMPTY_TEXT
import com.unifiedledger.ui.hig.screens.HIG_BROWSE_TAGS_TITLE
import com.unifiedledger.ui.hig.screens.HIG_BROWSE_TAG_PREFIX
import com.unifiedledger.ui.hig.screens.HigBrowseEntry
import com.unifiedledger.ui.hig.screens.HigBrowseFace
import com.unifiedledger.ui.hig.screens.higBrowseBackEnabled
import com.unifiedledger.ui.hig.screens.higBrowseEmptyText
import com.unifiedledger.ui.hig.screens.higBrowseEntries
import com.unifiedledger.ui.hig.screens.higBrowseEntryLabel
import com.unifiedledger.ui.hig.screens.higBrowseFace
import com.unifiedledger.ui.hig.screens.higBrowseFailedText
import com.unifiedledger.ui.hig.screens.higBrowseKeyVisible
import com.unifiedledger.ui.hig.screens.higBrowseKeysVisible
import com.unifiedledger.ui.hig.screens.higBrowseLoadingText
import com.unifiedledger.ui.hig.screens.higBrowseSelectionEvents
import com.unifiedledger.ui.hig.screens.higBrowseTitle
import com.unifiedledger.ui.hig.screens.higBrowseUnwiredText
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
 * S4-5c's tag/merchant browse page (G1–G4 of `local/artifacts/hig-s4-5/task-book-5c.md`).
 *
 * Three halves, all pure and device-free:
 *
 * - PRESENTATION — the §12.4 projection: the namespace title, `#名称` for a tag and the plain name for
 *   a merchant, the two empty sentences, the fail-closed face decision and the two HOME keys' visibility.
 * - STATE MACHINE — `OpenBrowse` carries the exact overview and the namespace, the family is absorbed
 *   outside its own state (never an ISE), the request/landing pair is token-gated (a late payload is
 *   dropped whole), a failed or unwired read never becomes an empty list, and Back returns the preserved
 *   overview.
 * - THE TAP SEQUENCE (D-S4-5c-2) — one entry tap runs the EXISTING search events only; the test drives
 *   them through the real reducer and asserts the landed `Search` carries the tapped condition, which is
 *   the feasibility evidence for "点一项回搜索并筛选 without a new write path".
 *
 * No facade, no Compose runtime, no clock drift: every value is synthetic.
 */
class HigBrowseTest {
    private val ledgerId = LedgerId("ledger-browse-test")
    private val cny = CurrencyUnit("CNY", 2)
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
        val opened = assertIs<P503AppState.Browse>(reducer.reduce(overview, P503UiEvent.OpenBrowse(CatalogItemKind.TAG)))
        assertSame(overview, opened.overview)
        assertEquals(CatalogItemKind.TAG, opened.kind)
        // D-S4-5c-1: opening dispatches no read; the host requests it right after this event.
        assertNull(opened.loaded)
        assertFalse(opened.loading)
        assertFalse(opened.failure)
        assertFalse(opened.unwired)
        assertEquals(0L, opened.requestToken)
        assertEquals(HigBrowseFace.LOADING, higBrowseFace(opened))
    }

    @Test
    fun openingKeepsTheNamespaceItWasOpenedFor() {
        // The kind is fixed at open: the two namespaces never share a page (or a title).
        val merchants = assertIs<P503AppState.Browse>(reducer.reduce(overview(), P503UiEvent.OpenBrowse(CatalogItemKind.MERCHANT)))
        assertEquals(CatalogItemKind.MERCHANT, merchants.kind)
        assertEquals("商家", higBrowseTitle(merchants.kind))
    }

    @Test
    fun theWholeFamilyIsAbsorbedOutsideItsOwnStates() {
        // Table 6.2a: a late/stale dispatch can never reach `unhandled` and turn into an ISE.
        val overview = overview()
        assertSame(overview, reducer.reduce(overview, P503UiEvent.RetryBrowse(1L)))
        assertSame(overview, reducer.reduce(overview, P503UiEvent.LandBrowse(1L, listOf(item(kind = CatalogItemKind.TAG, name = "吃饭")))))
        val ready = P503AppState.Ready()
        assertSame(ready, reducer.reduce(ready, P503UiEvent.OpenBrowse(CatalogItemKind.TAG)))
        assertSame(ready, reducer.reduce(ready, P503UiEvent.RetryBrowse(1L)))
        // The page's own family never leaks out of it either: after the close, a late landing is absorbed.
        val opened = open()
        val back = reducer.reduce(opened, P503UiEvent.Back)
        assertSame(opened.overview, back)
        assertSame(back, reducer.reduce(back, P503UiEvent.LandBrowse(1L, emptyList())))
    }

    @Test
    fun theRequestStartsTheSingleFlightMarkerWithItsToken() {
        val opened = open()
        val requested = assertIs<P503AppState.Browse>(reducer.reduce(opened, P503UiEvent.RetryBrowse(1L)))
        assertEquals(1L, requested.requestToken)
        assertTrue(requested.loading)
        // A not-newer token is absorbed whole (a duplicate host request never re-reads).
        assertSame(requested, reducer.reduce(requested, P503UiEvent.RetryBrowse(1L)))
        assertSame(requested, reducer.reduce(requested, P503UiEvent.RetryBrowse(0L)))
        // ... and a newer one replaces the token and clears the previous failure.
        val failed = landing(1L, options = null)
        val retried = assertIs<P503AppState.Browse>(reducer.reduce(failed, P503UiEvent.RetryBrowse(2L)))
        assertEquals(2L, retried.requestToken)
        assertTrue(retried.loading)
        assertFalse(retried.failure)
    }

    @Test
    fun aLateOrDuplicatedLandingIsDroppedWhole() {
        val requested = request(2L)
        val options = listOf(item(kind = CatalogItemKind.TAG, id = "tag-1", name = "吃饭"))
        assertSame(requested, reducer.reduce(requested, P503UiEvent.LandBrowse(1L, options)))
        // A landing with no request in flight is dropped too (never applied off-sequence).
        val fresh = open()
        assertSame(fresh, reducer.reduce(fresh, P503UiEvent.LandBrowse(2L, options)))
        val landed = assertIs<P503AppState.Browse>(reducer.reduce(requested, P503UiEvent.LandBrowse(2L, options)))
        assertEquals(options, landed.loaded)
        assertFalse(landed.loading)
        // The same request cannot land twice (the in-flight marker gates it).
        assertSame(landed, reducer.reduce(landed, P503UiEvent.LandBrowse(2L, listOf(item(kind = CatalogItemKind.TAG, name = "后来者")))))
    }

    @Test
    fun theSuccessfulLandingBecomesTheReadyList() {
        val options = listOf(item(kind = CatalogItemKind.TAG, id = "tag-1", name = "吃饭"))
        val landed = landing(1L, options)
        assertEquals(HigBrowseFace.READY, higBrowseFace(landed))
        assertEquals(options, landed.loaded)
        assertEquals(listOf(HigBrowseEntry(id = "tag-1", label = "#吃饭")), higBrowseEntries(landed.kind, landed.loaded))
    }

    @Test
    fun aFailedReadNeverBecomesAnEmptyList() {
        // G2/G4 fail-closed: a `null` payload is the failure arm, NOT 「还没有标签」.
        val failed = landing(1L, options = null)
        assertEquals(HigBrowseFace.FAILED, higBrowseFace(failed))
        assertNull(failed.loaded)
        assertTrue(failed.failure)
        assertFalse(failed.unwired)
        // The failure copy is its own sentence, never the empty one. D-375 第 13 条（spec §3.7）:
        // 只陈述状态，「可点击重试」由页面上的重试按钮承担，所以断言改成去掉操作说明的新句。
        assertEquals("${higBrowseTitle(CatalogItemKind.TAG)}读取失败。", higBrowseFailedText(CatalogItemKind.TAG))
        assertTrue(higBrowseFailedText(CatalogItemKind.TAG) != higBrowseEmptyText(CatalogItemKind.TAG))
    }

    @Test
    fun anUnwiredGraphLandsItsOwnFace() {
        val unwired = landing(1L, options = null, unwired = true)
        assertEquals(HigBrowseFace.UNWIRED, higBrowseFace(unwired))
        assertTrue(unwired.unwired)
        assertFalse(unwired.failure)
        assertEquals("${higBrowseTitle(CatalogItemKind.TAG)}不可用（本版本未接线）。", higBrowseUnwiredText(CatalogItemKind.TAG))
    }

    @Test
    fun aReadThatReallyFoundNoItemIsTheReadyEmptyFace() {
        val landed = landing(1L, emptyList())
        assertEquals(HigBrowseFace.READY, higBrowseFace(landed))
        assertEquals(emptyList(), landed.loaded)
        assertEquals(emptyList(), higBrowseEntries(landed.kind, landed.loaded))
    }

    @Test
    fun backReturnsTheExactPreservedOverview() {
        // The whole path carries ONE overview instance: open → request → landing → Back returns it.
        val opened = open()
        assertSame(opened.overview, reducer.reduce(opened, P503UiEvent.Back))
        val requested = assertIs<P503AppState.Browse>(reducer.reduce(opened, P503UiEvent.RetryBrowse(1L)))
        val landed =
            assertIs<P503AppState.Browse>(
                reducer.reduce(requested, P503UiEvent.LandBrowse(1L, listOf(item(kind = CatalogItemKind.TAG, name = "吃饭")))),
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
            assertIs<P503AppState.Browse>(
                reducer.reduce(opened, P503UiEvent.MonthlyActivityResult(MonthlyActivityResult.Success(activity), emptyList())),
            )
        assertEquals(activity, updated.overview.monthlyActivity)
        assertEquals(emptyList(), updated.overview.selectableMonths)
        assertFalse(updated.overview.monthlyReloadRequired)
    }

    // ---- G1/G2: the page's back-channel truth ----

    @Test
    fun thePageAlwaysHasABackTarget() {
        // The page carries no submitting marker (its only in-flight work is an absorbable read), so the
        // system back channel is enabled in EVERY face — the truth the `isBackEnabled` branch wires.
        assertTrue(higBrowseBackEnabled())
    }

    // ---- G1/G4: the §12.4 projection ----

    @Test
    fun theNamespaceWordsAreTheKeysThatOpenedThem() {
        // §10.1 item 6 / §12.4: the page is named by the key that opens it — no third literal.
        assertEquals("标签", HIG_BROWSE_TAGS_TITLE)
        assertEquals("商家", HIG_BROWSE_MERCHANTS_TITLE)
        assertEquals(HIG_BROWSE_TAGS_TITLE, higBrowseTitle(CatalogItemKind.TAG))
        assertEquals(HIG_BROWSE_MERCHANTS_TITLE, higBrowseTitle(CatalogItemKind.MERCHANT))
        // D-S4-5c-4's two empty sentences, each on its own namespace.
        assertEquals("还没有标签。", HIG_BROWSE_TAGS_EMPTY_TEXT)
        assertEquals("还没有商家。", HIG_BROWSE_MERCHANTS_EMPTY_TEXT)
        assertEquals(HIG_BROWSE_TAGS_EMPTY_TEXT, higBrowseEmptyText(CatalogItemKind.TAG))
        assertEquals(HIG_BROWSE_MERCHANTS_EMPTY_TEXT, higBrowseEmptyText(CatalogItemKind.MERCHANT))
        assertEquals("正在读取标签…", higBrowseLoadingText(CatalogItemKind.TAG))
        assertEquals("正在读取商家…", higBrowseLoadingText(CatalogItemKind.MERCHANT))
    }

    @Test
    fun aTagEntryReadsWithTheHashPrefixAndAMerchantEntryReadsItsOwnName() {
        // D-S4-5c-5: the same string is the visible label and the whole announcement.
        assertEquals("#", HIG_BROWSE_TAG_PREFIX)
        assertEquals("#吃饭", higBrowseEntryLabel(CatalogItemKind.TAG, "吃饭"))
        assertEquals("吃饭", higBrowseEntryLabel(CatalogItemKind.MERCHANT, "吃饭"))
    }

    @Test
    fun theEntriesKeepTheFacadesOrderAndItsStableIds() {
        // The facade already filtered `active && !tombstoned`; the page projects and never re-sorts.
        val options =
            listOf(
                item(kind = CatalogItemKind.TAG, id = "tag-b", name = "乙"),
                item(kind = CatalogItemKind.TAG, id = "tag-a", name = "甲"),
            )
        assertEquals(
            listOf(HigBrowseEntry(id = "tag-b", label = "#乙"), HigBrowseEntry(id = "tag-a", label = "#甲")),
            higBrowseEntries(CatalogItemKind.TAG, options),
        )
        // No payload projects to no entries — which the face decision never renders as READY.
        assertEquals(emptyList(), higBrowseEntries(CatalogItemKind.TAG, null))
    }

    @Test
    fun theTwoHomeKeysAppearOnlyWhenWiredAndInteractive() {
        // G3: null = no key (no dead affordance); the retained read-failure face passes
        // `interactionsEnabled = false`, which hides both keys exactly like the search capsule.
        assertFalse(higBrowseKeyVisible(onOpen = null, interactionsEnabled = true))
        assertTrue(higBrowseKeyVisible(onOpen = {}, interactionsEnabled = true))
        assertFalse(higBrowseKeyVisible(onOpen = {}, interactionsEnabled = false))
        // The row exists while EITHER key can open its page (a half-wired graph still offers that one).
        assertFalse(higBrowseKeysVisible(null, null, interactionsEnabled = true))
        assertTrue(higBrowseKeysVisible({}, null, interactionsEnabled = true))
        assertTrue(higBrowseKeysVisible(null, {}, interactionsEnabled = true))
        assertFalse(higBrowseKeysVisible({}, {}, interactionsEnabled = false))
    }

    // ---- G1: D-S4-5c-2's tap sequence through the REAL reducer ----

    @Test
    fun aTagTapClosesThePageOpensSearchAndFiltersByTheTag() {
        val opened = open()
        val events = higBrowseSelectionEvents(CatalogItemKind.TAG, "tag-1", originScroll = null)
        // The frozen events only: the page's own close, then the existing `OpenSearch` + `ToggleSearchTag`.
        assertEquals(3, events.size)
        assertEquals(P503UiEvent.Back, events[0])
        assertEquals(P503UiEvent.OpenSearch(null), events[1])
        assertEquals(P503UiEvent.ToggleSearchTag(TagId("tag-1")), events[2])
        val search = events.fold(opened as P503AppState) { state, event -> reducer.reduce(state, event) }
        val landed = assertIs<P503AppState.Search>(search)
        // The tapped tag is the ONLY condition the page added, and the overview rides through unchanged.
        assertEquals(setOf(TagId("tag-1")), landed.tagIds)
        assertNull(landed.merchantId)
        assertSame(opened.overview, landed.overview)
        // The host's existing `submitSearch()` is exactly this event + the first page read.
        val submitted = assertIs<P503AppState.Search>(reducer.reduce(landed, P503UiEvent.SubmitSearch))
        assertEquals(setOf(TagId("tag-1")), submitted.tagIds)
        assertTrue(submitted.readIssued)
        assertTrue(submitted.pageLoading)
        assertEquals(1L, submitted.requestToken)
    }

    @Test
    fun aMerchantTapSetsTheMerchantConditionInsteadOfTogglingATag() {
        val opened = assertIs<P503AppState.Browse>(reducer.reduce(overview(), P503UiEvent.OpenBrowse(CatalogItemKind.MERCHANT)))
        val events = higBrowseSelectionEvents(CatalogItemKind.MERCHANT, "merchant-1", originScroll = null)
        assertEquals(P503UiEvent.SelectSearchMerchant(MerchantId("merchant-1")), events[2])
        val landed =
            assertIs<P503AppState.Search>(
                events.fold(opened as P503AppState) { state, event -> reducer.reduce(state, event) },
            )
        assertEquals(MerchantId("merchant-1"), landed.merchantId)
        assertEquals(emptySet(), landed.tagIds)
        assertSame(opened.overview, landed.overview)
    }

    @Test
    fun theOpenNeedsThePageToCloseFirstBecauseSearchAbsorbsItOutsideTheOverview() {
        // The feasibility evidence for the leading Back: dispatched while the browse page is still
        // open, `OpenSearch` is absorbed by the search family's central guard and the page stays.
        val opened = open()
        assertSame(opened, reducer.reduce(opened, P503UiEvent.OpenSearch(null)))
        assertSame(opened, reducer.reduce(opened, P503UiEvent.ToggleSearchTag(TagId("tag-1"))))
    }

    // ---- fixtures ----

    private fun open(): P503AppState.Browse = assertIs<P503AppState.Browse>(reducer.reduce(overview(), P503UiEvent.OpenBrowse(CatalogItemKind.TAG)))

    private fun request(token: Long): P503AppState.Browse = assertIs<P503AppState.Browse>(reducer.reduce(open(), P503UiEvent.RetryBrowse(token)))

    private fun landing(
        token: Long,
        options: List<CatalogItem>?,
        unwired: Boolean = false,
    ): P503AppState.Browse = assertIs<P503AppState.Browse>(reducer.reduce(request(token), P503UiEvent.LandBrowse(token, options, unwired = unwired)))

    private fun item(
        kind: CatalogItemKind,
        id: String = "item-1",
        name: String = "条目",
    ): CatalogItem =
        CatalogItem(
            kind = kind,
            id = id,
            ledgerId = ledgerId,
            name = name,
            active = true,
            tombstoned = false,
            revision = 1L,
        )
}
