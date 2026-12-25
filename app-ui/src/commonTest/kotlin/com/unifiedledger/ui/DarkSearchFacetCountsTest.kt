package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkSearchFacetCache
import com.unifiedledger.ui.shell.DarkSearchFacetCount
import com.unifiedledger.ui.shell.DarkSearchFacetTarget
import com.unifiedledger.ui.shell.DarkSearchPageData
import com.unifiedledger.ui.shell.DarkSearchPageResult
import com.unifiedledger.ui.shell.DarkSearchResultItem
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkLoadSearchFacetCounts
import com.unifiedledger.ui.shell.darkSearchFacetChipLabel
import com.unifiedledger.ui.shell.darkSearchFacetCondition
import com.unifiedledger.ui.shell.darkSearchFacetKey
import com.unifiedledger.ui.shell.darkSearchFacetKeyForWindow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkSearchFacetCountsTest {
    private abstract class StubGateway : DarkLedgerReadGateway {
        override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult =
            DarkLedgerMonthResult.Unavailable("unused")

        override suspend fun loadNextLedgerPage(
            month: YearMonth,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Unavailable("unused")

        override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult =
            DarkTransactionDetailResult.Unavailable("unused")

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

    private class ScriptedGateway : StubGateway() {
        val searchCalls = mutableListOf<SearchCondition>()
        val directCalls = mutableListOf<SearchCondition>()
        var directCount: Long? = null
        var onSearch: suspend (SearchCondition) -> DarkSearchPageResult = {
            DarkSearchPageResult.Unavailable("not configured")
        }

        override suspend fun countSearchMatches(condition: SearchCondition): Long? {
            directCalls += condition
            return directCount
        }

        override suspend fun searchTransactions(
            condition: SearchCondition,
            cursor: TagMerchantFilterCursor?,
        ): DarkSearchPageResult {
            searchCalls += condition
            return onSearch(condition)
        }
    }

    private val baseCondition =
        SearchCondition(
            keyword = "午饭",
            window = SearchTimeWindow.LastNinetyDays,
            tagIds = setOf(TagId("tag-a"), TagId("tag-b")),
            merchantFilterId = MerchantId("merchant-1"),
        )

    private fun resultItem(id: String): DarkSearchResultItem =
        DarkSearchResultItem(
            transactionId = TransactionId(id),
            headerText = "支出 $id",
            kindLabel = "支出",
            statisticsText = "",
            categoryBadges = emptyList(),
            remainingBadgesText = null,
            hasUnclassified = false,
            amountLines = emptyList(),
            amountAbsenceText = null,
        )

    private fun key(
        ledger: String? = "ledger-1",
        version: Long = 1L,
        keyword: String = "午饭",
        tags: Set<TagId> = setOf(TagId("tag-a")),
        merchant: MerchantId? = MerchantId("merchant-1"),
        catalogVersion: Long? = 3L,
        customStart: String = "",
        customEnd: String = "",
    ) = darkSearchFacetKey(
        ledgerId = ledger,
        dataVersion = version,
        keyword = keyword,
        tagIds = tags,
        merchantId = merchant,
        catalogVersion = catalogVersion,
        customStartText = customStart,
        customEndText = customEnd,
    )

    // ---------------------------------------------------------------- cache key invalidation

    @Test
    fun cacheKeyNormalizesQueryAndIsOrderIndependentForTags() {
        val first = key(keyword = "  午饭 ", tags = setOf(TagId("tag-b"), TagId("tag-a")))
        val second = key(keyword = "午饭", tags = setOf(TagId("tag-a"), TagId("tag-b")))
        assertEquals(first, second)
        assertEquals(listOf("tag-a", "tag-b"), first.tagIds)
        assertEquals("午饭", first.baseQueryText)
    }

    @Test
    fun cacheKeyChangesForEveryLeg() {
        val baseline = key()
        assertTrue(key(ledger = "ledger-2") != baseline, "ledger change must invalidate")
        assertTrue(key(version = 2L) != baseline, "data version change must invalidate")
        assertTrue(key(keyword = "晚饭") != baseline, "base query change must invalidate")
        assertTrue(key(tags = setOf(TagId("tag-a"), TagId("tag-c"))) != baseline, "tag filter change must invalidate")
        assertTrue(key(merchant = MerchantId("merchant-2")) != baseline, "merchant change must invalidate")
        assertTrue(key(merchant = null) != baseline, "clearing merchant must invalidate")
        assertTrue(key(catalogVersion = 4L) != baseline, "catalog version change must invalidate")
        val customDraft = key(customStart = "2026-01-01", customEnd = "2026-01-31")
        assertTrue(customDraft != baseline, "custom draft must invalidate")
    }

    @Test
    fun activateInvalidatesCountsAndBumpsGenerationWhenKeyChanges() {
        val cache = DarkSearchFacetCache()
        val generation = cache.activate(key())
        val facet = DarkSearchFacetCount(darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH), count = 12L)
        assertTrue(cache.publish(generation, key(), listOf(facet)))
        assertEquals(12L, cache.countOf(darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH)))

        val changed = key(keyword = "晚饭")
        val nextGeneration = cache.activate(changed)
        assertEquals(generation + 1L, nextGeneration)
        assertEquals(changed, cache.currentKey())
        assertTrue(cache.snapshot().isEmpty(), "counts from the old key must be cleared")

        val sameGenerationAgain = cache.activate(changed)
        assertEquals(nextGeneration, sameGenerationAgain, "re-activating the same key must not bump generation")
    }

    @Test
    fun staleOutOfOrderResponseNeverOverwritesNewerCounts() {
        val cache = DarkSearchFacetCache()
        val oldKey = key(keyword = "旧")
        val newKey = key(keyword = "新")
        val oldGeneration = cache.activate(oldKey)
        val newGeneration = cache.activate(newKey)
        assertTrue(newGeneration != oldGeneration)

        val newFacet = DarkSearchFacetCount(darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH), 5L)
        assertTrue(cache.publish(newGeneration, newKey, listOf(newFacet)))

        val staleFacet = DarkSearchFacetCount(darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH), 99L)
        assertFalse(cache.publish(oldGeneration, oldKey, listOf(staleFacet)))
        assertFalse(cache.publish(newGeneration, oldKey, listOf(staleFacet)))
        assertEquals(5L, cache.countOf(darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH)))
    }

    // ---------------------------------------------------------------- formatting

    @Test
    fun chipLabelShowsCountWhenPresentAndHidesItWhenUnavailable() {
        assertEquals("本月 · 12", darkSearchFacetChipLabel("本月", 12L))
        assertEquals("近 90 天 · 0", darkSearchFacetChipLabel("近 90 天", 0L))
        assertEquals("本月", darkSearchFacetChipLabel("本月", null))
        assertEquals("本月", darkSearchFacetChipLabel("本月", -1L))
        assertFalse(darkSearchFacetChipLabel("本月", null).contains("0"))
        assertFalse(darkSearchFacetChipLabel("本月", null).contains(P8_SEARCH_SUMMARY_SEPARATOR))
    }

    // ---------------------------------------------------------------- authoritative totals

    @Test
    fun facetConditionSwapsOnlyWindowAndKeepsOtherLegs() {
        val swapped = darkSearchFacetCondition(baseCondition, SearchTimeWindow.CurrentMonth)
        assertEquals(SearchTimeWindow.CurrentMonth, swapped.window)
        assertEquals("午饭", swapped.keyword)
        assertEquals(setOf(TagId("tag-a"), TagId("tag-b")), swapped.tagIds)
        assertEquals(MerchantId("merchant-1"), swapped.merchantFilterId)
        assertEquals(baseCondition.tagMatch, swapped.tagMatch)
    }

    @Test
    fun loaderUsesAuthoritativeTotalCountNeverPaginatedItemsSize() =
        runBlocking {
            val gateway = ScriptedGateway()
            gateway.onSearch = { condition ->
                val total =
                    when (condition.window) {
                        SearchTimeWindow.CurrentMonth -> 42L
                        SearchTimeWindow.LastNinetyDays -> 128L
                        else -> 0L
                    }
                DarkSearchPageResult.Loaded(
                    DarkSearchPageData(
                        items = listOf(resultItem("tx-page-row")),
                        totalCount = total,
                        hasMore = true,
                        nextCursor = null,
                    ),
                )
            }
            val currentMonthKey = darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH)
            val lastNinetyKey = darkSearchFacetKeyForWindow(SearchWindowChoice.LAST_NINETY_DAYS)
            val targets =
                listOf(
                    DarkSearchFacetTarget(currentMonthKey, SearchTimeWindow.CurrentMonth),
                    DarkSearchFacetTarget(lastNinetyKey, SearchTimeWindow.LastNinetyDays),
                )
            val counts = darkLoadSearchFacetCounts(gateway, baseCondition, targets)
            assertEquals(2, counts.size)
            assertEquals(42L, counts.first { it.key == currentMonthKey }.count)
            assertEquals(128L, counts.first { it.key == lastNinetyKey }.count)
            assertEquals(0, gateway.directCalls.size)
            assertEquals(2, gateway.searchCalls.size)
            assertTrue(gateway.searchCalls.all { it.keyword == "午饭" && it.tagIds == baseCondition.tagIds })
            assertTrue(gateway.searchCalls.any { it.window == SearchTimeWindow.CurrentMonth })
            assertTrue(gateway.searchCalls.any { it.window == SearchTimeWindow.LastNinetyDays })
        }

    @Test
    fun loaderPrefersDirectCountAndFallsBackToNullWhenUnavailable() =
        runBlocking {
            val gateway = ScriptedGateway()
            gateway.directCount = 7L
            val target =
                listOf(
                    DarkSearchFacetTarget(
                        darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH),
                        SearchTimeWindow.CurrentMonth,
                    ),
                )
            val counts = darkLoadSearchFacetCounts(gateway, baseCondition, target)
            assertEquals(listOf(7L), counts.map { it.count })
            assertEquals(1, gateway.directCalls.size)
            assertTrue(gateway.searchCalls.isEmpty(), "direct count must not trigger a page read")

            gateway.directCount = null
            gateway.onSearch = { DarkSearchPageResult.Unavailable("失败") }
            val unavailable = darkLoadSearchFacetCounts(gateway, baseCondition, target)
            assertNull(unavailable.single().count)
            assertEquals("本月", darkSearchFacetChipLabel("本月", unavailable.single().count))
        }

    @Test
    fun loaderBoundsConcurrencyToConfiguredMaximum() =
        runBlocking {
            var inFlight = 0
            var peak = 0
            val gateway = ScriptedGateway()
            gateway.onSearch = {
                inFlight += 1
                if (inFlight > peak) peak = inFlight
                inFlight -= 1
                DarkSearchPageResult.Loaded(
                    DarkSearchPageData(items = emptyList(), totalCount = 1L, hasMore = false, nextCursor = null),
                )
            }
            val targets =
                listOf(
                    DarkSearchFacetTarget("a", SearchTimeWindow.CurrentMonth),
                    DarkSearchFacetTarget("b", SearchTimeWindow.LastNinetyDays),
                    DarkSearchFacetTarget("c", SearchTimeWindow.CurrentMonth),
                )
            val counts = darkLoadSearchFacetCounts(gateway, baseCondition, targets, maxConcurrency = 1)
            assertEquals(3, counts.size)
            assertEquals(1, peak)
        }
}
