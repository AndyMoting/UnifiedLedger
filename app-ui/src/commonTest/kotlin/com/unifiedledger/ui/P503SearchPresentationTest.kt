package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.SearchFailureCode
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * P8-02 i2a presentation vectors for the search result surface, asserted without a Compose harness
 * (the repository forbids the Compose UI test framework in this module — the
 * `P503ReconciliationPresentationTest` / `P8HomeFlowTest` precedent). Every decision the renderer
 * reads is a pure function, so the vectors below pin the copy and the gates themselves.
 *
 * The load-bearing claims: the draft assembles into the SHARED condition contract with the same tag
 * OR/AND and merchant semantics the retired analysis-page filter carried (V-10); an empty keyword is
 * submittable and round-trips as the pure window + tag/merchant filter (D7-6); the window is
 * mandatory, so an invalid custom range cannot be submitted; the guide face is the never-requested
 * surface and the empty face is the ONLY one that may claim an empty result, so no failure code can
 * ever render as "没有找到" (V-7); the two unimplemented dimension chips are visible and permanently
 * disabled (V-12); the surface's whole affordance vocabulary carries no calendar entry (V-11); and
 * the HOME capsule renders only when both the wiring and the interaction gate hold (V-1 / D7-4).
 */
class P503SearchPresentationTest {
    private val ledgerId = LedgerId("ledger-search-presentation")
    private val cny = CurrencyUnit("CNY", 2)
    private val tagA = TagId("tag-a")
    private val tagB = TagId("tag-b")
    private val merchant = MerchantId("merchant-1")
    private val currentState: LedgerCurrentState = LedgerCurrentStateForTests.empty(ledgerId)

    private fun overview(): P503AppState.OverviewEmpty = P503AppState.OverviewEmpty(state = currentState)

    private fun row(transactionId: String): LedgerEntryRow =
        LedgerEntryRow(
            transactionId = TransactionId(transactionId),
            currentVersionId = TransactionVersionId("version-$transactionId"),
            kind = TransactionKind.EXPENSE,
            occurredAt = Instant.parse("2026-11-01T00:00:00Z"),
            statisticsAt = Instant.parse("2026-11-01T00:00:00Z"),
            note = null,
            postings =
                listOf(
                    Posting(PostingId("posting-$transactionId"), AccountId("account-expense"), Money.ofMinor(100L, cny)),
                ),
        )

    private fun catalogItem(
        id: String,
        active: Boolean,
        tombstoned: Boolean,
        kind: CatalogItemKind = CatalogItemKind.TAG,
    ): CatalogItem =
        CatalogItem(
            kind = kind,
            id = id,
            ledgerId = ledgerId,
            name = id,
            active = active,
            tombstoned = tombstoned,
            revision = 1L,
        )

    // ---- V-10: the same filter semantics, reached through the shared contract ----

    @Test
    fun theConditionAreaBuildsTheEquivalentSearchCondition() {
        val state =
            P503AppState.Search(
                overview = overview(),
                window = SearchWindowChoice.CURRENT_MONTH,
                keyword = "咖啡",
                tagIds = setOf(tagA, tagB),
                tagMatch = TagMerchantTagMatchMode.All,
                merchantId = merchant,
            )
        val condition = assertNotNull(state.toSearchCondition())
        // The four items are the SHARED contract's own fields: the same tag id set, the same OR/AND
        // mode and the same optional merchant the retired analysis-page filter carried (V-10), plus
        // the mandatory window of spec section 2.1.
        assertEquals("咖啡", condition.keyword)
        assertEquals(SearchTimeWindow.CurrentMonth, condition.window)
        assertEquals(setOf(tagA, tagB), condition.tagIds)
        assertEquals(TagMerchantTagMatchMode.All, condition.tagMatch)
        assertEquals(merchant, condition.merchantFilterId)
    }

    @Test
    fun anEmptyKeywordDegradesToTheWindowAndTagMerchantFilter() {
        val state = P503AppState.Search(overview = overview(), keyword = "", tagIds = setOf(tagA), merchantId = merchant)
        val condition = assertNotNull(state.toSearchCondition())
        // D7-6 / spec section 2.2 item 4: an empty keyword turns the three keyword arms off and the
        // condition group degrades to the pure window + tag/merchant filter.
        assertEquals("", condition.keyword)
        assertEquals(SearchTimeWindow.LastNinetyDays, condition.window)
        assertEquals(setOf(tagA), condition.tagIds)
        assertEquals(merchant, condition.merchantFilterId)
        assertTrue(searchSubmitEnabled(state), "an empty keyword must be submittable (D7-6)")
    }

    @Test
    fun theCustomWindowUsesInclusiveDatesAndExclusiveNextDayUpperBound() {
        // P1-10: 界面按「含当天」的日期编辑；底层半开区间 [开始日 00:00, 结束日次日 00:00)，
        // 固定在报表时区（Asia/Shanghai, UTC+8），跨时区零点不偏移。
        assertEquals(
            SearchTimeWindow.Custom(
                Instant.parse("2026-10-31T16:00:00Z"), // 2026-11-01 00:00 +08:00
                Instant.parse("2026-11-30T16:00:00Z"), // 2026-12-01 00:00 +08:00
            ),
            searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01", "2026-11-30"),
        )
        // 同一天是合法的一天区间 [当天 00:00, 次日 00:00)。
        assertEquals(
            SearchTimeWindow.Custom(
                Instant.parse("2026-10-31T16:00:00Z"),
                Instant.parse("2026-11-01T16:00:00Z"),
            ),
            searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01", "2026-11-01"),
        )
        // 开始日期晚于结束日期、空白与非法格式都解析不出窗口。
        assertNull(searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-30", "2026-11-01"))
        assertNull(searchWindowOf(SearchWindowChoice.CUSTOM, "", "2026-11-30"))
        assertNull(searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01", "不是日期"))
        // ... and an unresolvable draft cannot be submitted at all: the typed window failure is
        // never produced because the action is disabled before it (spec section 2.1).
        val draft =
            P503AppState.Search(
                overview = overview(),
                window = SearchWindowChoice.CUSTOM,
                customStartText = "2026-11-30",
                customEndText = "2026-11-01",
            )
        assertFalse(searchSubmitEnabled(draft))
        assertNull(draft.toSearchCondition())
    }

    @Test
    fun theExclusiveUpperBoundEchoesBackAsThePreviousInclusiveDay() {
        val start = kotlinx.datetime.LocalDate(2026, 11, 1)
        val endInclusive = kotlinx.datetime.LocalDate(2026, 11, 30)
        assertEquals(Instant.parse("2026-10-31T16:00:00Z"), searchStartInstant(start))
        assertEquals(Instant.parse("2026-11-30T16:00:00Z"), searchExclusiveEndInstant(endInclusive))
        // 排他上界 2026-12-01 00:00 +08:00 回显为「含当天」的 2026-11-30。
        assertEquals(endInclusive, searchInclusiveEndDate(Instant.parse("2026-11-30T16:00:00Z")))
        assertEquals("2026-11-30", searchInclusiveEndText(Instant.parse("2026-11-30T16:00:00Z")))
        // 往返：日期 -> 半开区间 -> 日期文本。
        val window = assertNotNull(searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01", "2026-11-30")) as SearchTimeWindow.Custom
        assertEquals("2026-11-01" to "2026-11-30", searchCustomWindowDateTexts(window))
    }

    @Test
    fun theCustomDateLabelsDropTechnicalTerms() {
        assertEquals("开始日期", P8_SEARCH_CUSTOM_START_LABEL)
        assertEquals("结束日期（含当天）", P8_SEARCH_CUSTOM_END_LABEL)
        assertFalse(P8_SEARCH_CUSTOM_START_LABEL.contains("含"))
        assertFalse(P8_SEARCH_CUSTOM_END_LABEL.contains("不含"))
    }

    @Test
    fun theSubmittedFilterSummaryIsOneReadableLine() {
        val tagCoffee = catalogItem("tag-coffee", active = true, tombstoned = false).copy(name = "咖啡")
        val tagTrip = catalogItem("tag-trip", active = true, tombstoned = false).copy(name = "出行")
        val merchantShop = catalogItem("merchant-shop", active = true, tombstoned = false, kind = CatalogItemKind.MERCHANT).copy(name = "街角小店")
        val state =
            P503AppState.Search(
                overview = overview(),
                window = SearchWindowChoice.CUSTOM,
                customStartText = "2026-11-01",
                customEndText = "2026-11-30",
                keywordDraft = "拿铁",
                tagIds = setOf(TagId("tag-coffee"), TagId("tag-trip")),
                tagMatch = TagMerchantTagMatchMode.All,
                merchantId = MerchantId("merchant-shop"),
            )
        val summary = searchFilterSummary(state, listOf(tagCoffee, tagTrip), listOf(merchantShop))
        assertEquals(
            "2026-11-01 至 2026-11-30 · 关键词「拿铁」 · 标签：出行、咖啡（全部） · 商家：街角小店",
            summary,
        )
        // 没有任何可选筛选时只保留时间窗，不编造标签/商家。
        val bare = P503AppState.Search(overview = overview(), window = SearchWindowChoice.CURRENT_MONTH)
        assertEquals("本月", searchFilterSummary(bare, null, null))
        // 自定义区间读不出日期时退回窗口名称。
        assertEquals("自定义起止", searchWindowSummaryLabel(SearchWindowChoice.CUSTOM, "", ""))
        // 旧草稿的 ISO 时刻文本仍可解析（向后兼容）。
        assertNotNull(searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-01T00:00:00Z", "2026-11-30T00:00:00Z"))
        assertNull(searchWindowOf(SearchWindowChoice.CUSTOM, "2026-11-30T00:00:00Z", "2026-11-01T00:00:00Z"))
    }

    @Test
    fun theWindowChoicesAreTheThreeFrozenOnes() {
        // 本月 / 近 90 天 / 自定义起止 — the enum's order IS the render order (spec section 2.1).
        assertEquals(
            listOf("本月", "近 90 天", "自定义起止"),
            SearchWindowChoice.entries.map(::searchWindowLabel),
        )
        // A read in flight also blocks submit (一次一页).
        assertFalse(searchSubmitEnabled(P503AppState.Search(overview = overview(), pageLoading = true)))
    }

    // ---- V-1 / D7-4: the entry gate ----

    @Test
    fun theGuideFaceIsTheNeverRequestedSurface() {
        // D7-6: the surface opens on the guide, never on an empty-result claim.
        assertEquals(SearchFace.GUIDE, searchFace(P503AppState.Search(overview = overview())))
        assertEquals("输入条件后开始搜索", P8_SEARCH_GUIDE_TEXT)
    }

    @Test
    fun theHomeCapsuleRendersOnlyWhenWiredAndInteractive() {
        // D7-4: BOTH gates must hold. The normal home passes both; the retained read-failure face
        // passes neither (it also gets no callback at all), so no capsule opens an unreadable screen.
        assertTrue(p8SearchCapsuleVisible(searchWired = true, interactionsEnabled = true))
        assertFalse(p8SearchCapsuleVisible(searchWired = false, interactionsEnabled = true))
        assertFalse(p8SearchCapsuleVisible(searchWired = true, interactionsEnabled = false))
        assertFalse(p8SearchCapsuleVisible(searchWired = false, interactionsEnabled = false))
    }

    // ---- V-7: a failure is never an empty result ----

    @Test
    fun everyFailureCopyIsTypedAndNoneClaimsAnEmptyResult() {
        SearchFailureCode.entries.forEach { code ->
            val text = searchFailureText(code)
            assertTrue(text.isNotEmpty(), "$code must carry copy")
            assertFalse(text.contains(P8_SEARCH_EMPTY_TEXT), "$code must not reuse the empty-result copy: $text")
            assertFalse(text.contains("没有找到"), "$code must never render «没有找到»: $text")
            assertFalse(text.contains("没有命中"), "$code must never render «没有命中»: $text")
            // D-375 第 13 条（spec §3.7）: 失败文案只陈述状态，重试入口由按钮承担。原来这四句都带
            // 「请重试 / 请刷新后重试 / 请调整起止后重试」，换成 Sheet 内容后一并去掉，断言改在这里。
            assertFalse(text.contains("请重试"), "$code must not carry the retry instruction: $text")
            assertFalse(text.contains("请刷新"), "$code must not carry the refresh instruction: $text")
            assertFalse(text.contains("可点击重试"), "$code must not carry the tap instruction: $text")
        }
        // Every code has its OWN line: no two failures share one sentence.
        val texts = SearchFailureCode.entries.map(::searchFailureText)
        assertEquals(texts.size, texts.toSet().size)
    }

    @Test
    fun aFailedReadNeverRendersAsAnEmptyResult() {
        val failed = P503AppState.Search(overview = overview(), requestToken = 1L, pageFailure = SearchFailureCode.SEARCH_UNAVAILABLE)
        assertEquals(SearchFace.UNAVAILABLE, searchFace(failed))
        // A SUCCEEDED read with zero rows is the only empty face (readIssued is what a landed read
        // leaves behind; a bare token does not mean a read happened — R1).
        assertEquals(SearchFace.EMPTY, searchFace(P503AppState.Search(overview = overview(), requestToken = 1L, readIssued = true)))
        // A first page in flight is the loading face, not an empty one.
        assertEquals(SearchFace.LOADING, searchFace(P503AppState.Search(overview = overview(), requestToken = 1L, pageLoading = true)))
        // Rows outrank every banner: a failed more-page keeps the loaded list (and its banner).
        val withRows =
            P503AppState.Search(
                overview = overview(),
                requestToken = 2L,
                pageFailure = SearchFailureCode.SEARCH_BAD_CATALOG,
                entries = listOf(row("tx-1")),
            )
        assertEquals(SearchFace.LIST, searchFace(withRows))
    }

    @Test
    fun theFooterFollowsTheSingleFlightAndFailureState() {
        val base = P503AppState.Search(overview = overview())
        assertEquals(FlowFooterState.END, searchFooterState(base))
        assertEquals(FlowFooterState.LOADING, searchFooterState(base.copy(pageLoading = true)))
        assertEquals(FlowFooterState.RETRY, searchFooterState(base.copy(pageFailure = SearchFailureCode.SEARCH_UNAVAILABLE)))
        assertEquals(FlowFooterState.FETCH_MORE, searchFooterState(base.copy(hasMore = true)))
    }

    // ---- V-12: the two unimplemented dimensions stay visible and inert ----

    @Test
    fun theDisabledDimensionChipsAreVisibleAndNotClickable() {
        // Spec section 2.4 / V-12: 账户 and 金额区间 are drawn and never activatable — the chip list
        // is non-empty (visible) and the enabled state is false (not clickable, never silently gone).
        assertEquals(listOf("账户", "金额区间"), P8_SEARCH_DISABLED_CHIPS)
        assertFalse(P8_SEARCH_DISABLED_CHIP_ENABLED)
    }

    // ---- V-11: no calendar on the result surface ----

    @Test
    fun theResultSurfaceCarriesNoCalendarAffordance() {
        val labels = p8SearchAffordanceLabels()
        // Spec section 2.5: the calendar belongs to P8-06. The whole frozen vocabulary is pinned by
        // the exact set below, so an added affordance — a calendar entry included — changes this list
        // and turns the vector red; nothing can slip onto the surface (a dead or out-of-scope entry
        // included) unnoticed.
        assertEquals(
            setOf(
                P8_SEARCH_TITLE,
                P8_SEARCH_KEYWORD_LABEL,
                P8_SEARCH_WINDOW_HEADER,
                P8_SEARCH_TAG_HEADER,
                P8_SEARCH_TAG_MATCH_ANY_LABEL,
                P8_SEARCH_TAG_MATCH_ALL_LABEL,
                P8_SEARCH_MERCHANT_HEADER,
                P8_SEARCH_NO_MERCHANT_LABEL,
                P8_SEARCH_SUBMIT_LABEL,
                P8_SEARCH_RESULTS_HEADER,
                P8_SEARCH_GUIDE_TEXT,
                P8_SEARCH_EMPTY_TEXT,
                P8_SEARCH_CUSTOM_START_LABEL,
                P8_SEARCH_CUSTOM_END_LABEL,
                P8_SEARCH_EDIT_FILTERS_LABEL,
                P8_SEARCH_COLLAPSE_FILTERS_LABEL,
                "本月",
                "近 90 天",
                "自定义起止",
                "账户",
                "金额区间",
            ),
            labels.toSet(),
        )
    }

    // ---- the moved option rule and the OR/AND vocabulary ----

    @Test
    fun theConditionOptionsIncludeDisabledItemsAndExcludeTombstonedOnes() {
        val tagDisabled = catalogItem("tag-disabled", active = false, tombstoned = false)
        val tagTombstoned = catalogItem("tag-dead", active = false, tombstoned = true)
        val tagLive = catalogItem("tag-live", active = true, tombstoned = false)
        // The merchant fixture carries its own namespace, so the merchant leg can catch a merchant
        // regression instead of re-testing the tag rule (R6).
        val merchantDisabled = catalogItem("merchant-disabled", active = false, tombstoned = false, kind = CatalogItemKind.MERCHANT)
        val merchantTombstoned = catalogItem("merchant-dead", active = false, tombstoned = true, kind = CatalogItemKind.MERCHANT)
        val merchantLive = catalogItem("merchant-live", active = true, tombstoned = false, kind = CatalogItemKind.MERCHANT)
        // The rule the retired analysis-page filter applied (P7-08 spec section 5.1) — moved here
        // WITH the surface, so the semantics are the same, not re-invented (V-10).
        assertEquals(
            setOf("tag-disabled", "tag-live"),
            searchTagConditionOptions(listOf(tagDisabled, tagTombstoned, tagLive)).map { it.id }.toSet(),
        )
        assertEquals(
            setOf("merchant-disabled", "merchant-live"),
            searchMerchantConditionOptions(listOf(merchantDisabled, merchantTombstoned, merchantLive)).map { it.id }.toSet(),
        )
    }

    @Test
    fun theTagMatchLabelsKeepTheOrAndDistinction() {
        // The OR/AND distinction the old condition text carried now lives on the two radios.
        assertTrue(searchTagMatchLabel(TagMerchantTagMatchMode.Any).contains("或"))
        assertTrue(searchTagMatchLabel(TagMerchantTagMatchMode.All).contains("与"))
    }
}
