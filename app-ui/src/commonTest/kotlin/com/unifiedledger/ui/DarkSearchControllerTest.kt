package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkSearchController
import com.unifiedledger.ui.shell.DarkSearchPageData
import com.unifiedledger.ui.shell.DarkSearchPageResult
import com.unifiedledger.ui.shell.DarkSearchResultItem
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkSearchControllerTest {
    private abstract class StubDarkLedgerReadGateway : DarkLedgerReadGateway {
        override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = DarkLedgerMonthResult.Unavailable("unused")

        override suspend fun loadNextLedgerPage(
            month: YearMonth,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Unavailable("unused")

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

    private class ScriptedSearchGateway : StubDarkLedgerReadGateway() {
        val calls = mutableListOf<Pair<SearchCondition, TagMerchantFilterCursor?>>()
        var onSearch: suspend (SearchCondition, TagMerchantFilterCursor?) -> DarkSearchPageResult = { _, _ ->
            DarkSearchPageResult.Unavailable("not configured")
        }

        override suspend fun searchTransactions(
            condition: SearchCondition,
            cursor: TagMerchantFilterCursor?,
        ): DarkSearchPageResult {
            calls += condition to cursor
            return onSearch(condition, cursor)
        }
    }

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

    private fun loadedPage(
        items: List<DarkSearchResultItem>,
        totalCount: Long,
        nextCursor: TagMerchantFilterCursor?,
    ): DarkSearchPageResult =
        DarkSearchPageResult.Loaded(
            DarkSearchPageData(
                items = items,
                totalCount = totalCount,
                hasMore = nextCursor != null,
                nextCursor = nextCursor,
            ),
        )

    @Test
    fun staleLoadMoreResultDoesNotOverwriteNewerSearchOrCursor() =
        runBlocking {
            val oldCursor = TagMerchantFilterCursor(statisticsAtNanos = 100L, transactionId = "old-1")
            val staleCursor = TagMerchantFilterCursor(statisticsAtNanos = 200L, transactionId = "stale-2")
            val firstPage = CompletableDeferred<DarkSearchPageResult>()
            val oldMorePage = CompletableDeferred<DarkSearchPageResult>()
            val newSearchPage = CompletableDeferred<DarkSearchPageResult>()
            val responses = ArrayDeque(listOf(firstPage, oldMorePage, newSearchPage))
            val gateway = ScriptedSearchGateway()
            gateway.onSearch = { _, _ -> responses.removeFirst().await() }
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkSearchController(gateway)
            val oldCondition = SearchCondition(keyword = "旧")
            val newCondition = SearchCondition(keyword = "新")

            assertTrue(controller.submit(oldCondition, "旧条件", scope))
            firstPage.complete(loadedPage(listOf(resultItem("old-1")), totalCount = 2L, nextCursor = oldCursor))
            assertEquals(listOf("old-1"), controller.results.map { it.transactionId.value })
            assertEquals(oldCursor, controller.nextCursor)
            assertFalse(controller.loading)

            assertTrue(controller.loadMore(scope))
            assertTrue(controller.loadingMore)

            assertTrue(controller.submit(newCondition, "新条件", scope))
            assertTrue(controller.loading)
            assertFalse(controller.loadingMore)
            assertTrue(controller.results.isEmpty())
            assertNull(controller.nextCursor)
            assertEquals(0L, controller.totalCount)

            oldMorePage.complete(loadedPage(listOf(resultItem("stale-2")), totalCount = 99L, nextCursor = staleCursor))
            assertTrue(controller.loading)
            assertTrue(controller.results.isEmpty())
            assertNull(controller.nextCursor)
            assertEquals(0L, controller.totalCount)
            assertFalse(controller.loadingMore)
            assertNull(controller.loadMoreFailure)

            newSearchPage.complete(loadedPage(listOf(resultItem("new-1")), totalCount = 1L, nextCursor = null))
            assertFalse(controller.loading)
            assertEquals(listOf("new-1"), controller.results.map { it.transactionId.value })
            assertEquals(1L, controller.totalCount)
            assertNull(controller.nextCursor)
            assertFalse(controller.loadingMore)
            assertEquals(
                listOf(oldCondition, oldCondition, newCondition),
                gateway.calls.map { it.first },
            )
            assertEquals(
                listOf(null, oldCursor, null),
                gateway.calls.map { it.second },
            )
            scope.cancel()
        }

    @Test
    fun staleLoadMoreFailureDoesNotSetErrorOnNewerSearch() =
        runBlocking {
            val oldCursor = TagMerchantFilterCursor(statisticsAtNanos = 100L, transactionId = "old-1")
            val firstPage = CompletableDeferred<DarkSearchPageResult>()
            val oldMorePage = CompletableDeferred<DarkSearchPageResult>()
            val newSearchPage = CompletableDeferred<DarkSearchPageResult>()
            val responses = ArrayDeque(listOf(firstPage, oldMorePage, newSearchPage))
            val gateway = ScriptedSearchGateway()
            gateway.onSearch = { _, _ -> responses.removeFirst().await() }
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkSearchController(gateway)

            assertTrue(controller.submit(SearchCondition(keyword = "旧"), "旧条件", scope))
            firstPage.complete(loadedPage(listOf(resultItem("old-1")), totalCount = 2L, nextCursor = oldCursor))
            assertTrue(controller.loadMore(scope))
            assertTrue(controller.submit(SearchCondition(keyword = "新"), "新条件", scope))

            oldMorePage.complete(DarkSearchPageResult.Unavailable("旧查询失败"))
            assertNull(controller.loadMoreFailure)
            assertNull(controller.failure)
            assertTrue(controller.loading)

            newSearchPage.complete(loadedPage(listOf(resultItem("new-1")), totalCount = 1L, nextCursor = null))
            assertFalse(controller.loading)
            assertEquals(listOf("new-1"), controller.results.map { it.transactionId.value })
            scope.cancel()
        }

    @Test
    fun refreshRerunsSubmittedConditionKeepingFiltersAfterReload() =
        runBlocking {
            val gateway = ScriptedSearchGateway()
            var count = 0
            gateway.onSearch = { _, _ ->
                count += 1
                loadedPage(listOf(resultItem("v$count")), totalCount = 1L, nextCursor = null)
            }
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkSearchController(gateway)
            val condition = SearchCondition(keyword = "午饭")

            assertFalse(controller.refresh(scope))
            assertTrue(controller.submit(condition, "关键词：午饭", scope))
            assertEquals(listOf("v1"), controller.results.map { it.transactionId.value })

            assertTrue(controller.refresh(scope))
            assertEquals(2, gateway.calls.size)
            assertEquals(listOf(condition, condition), gateway.calls.map { it.first })
            assertEquals(listOf(null, null), gateway.calls.map { it.second })
            assertEquals(listOf("v2"), controller.results.map { it.transactionId.value })
            assertEquals("关键词：午饭", controller.submittedSummary)
            scope.cancel()
        }

    @Test
    fun refreshDuringInFlightSearchSupersedesEarlierRequest() =
        runBlocking {
            val firstPage = CompletableDeferred<DarkSearchPageResult>()
            val refreshedPage = CompletableDeferred<DarkSearchPageResult>()
            val responses = ArrayDeque(listOf(firstPage, refreshedPage))
            val gateway = ScriptedSearchGateway()
            gateway.onSearch = { _, _ -> responses.removeFirst().await() }
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkSearchController(gateway)
            val condition = SearchCondition(keyword = "午饭")

            assertTrue(controller.submit(condition, "关键词：午饭", scope))
            assertTrue(controller.loading)
            assertTrue(controller.refresh(scope))
            assertEquals(2, gateway.calls.size)
            assertEquals(listOf(condition, condition), gateway.calls.map { it.first })
            assertTrue(controller.loading)

            firstPage.complete(loadedPage(listOf(resultItem("stale")), totalCount = 1L, nextCursor = null))
            assertTrue(controller.loading)
            assertTrue(controller.results.isEmpty())

            refreshedPage.complete(loadedPage(listOf(resultItem("fresh")), totalCount = 1L, nextCursor = null))
            assertFalse(controller.loading)
            assertEquals(listOf("fresh"), controller.results.map { it.transactionId.value })
            assertEquals("关键词：午饭", controller.submittedSummary)
            scope.cancel()
        }

    @Test
    fun cancellationClearsLoadingAndLoadingMoreForCurrentToken() =
        runBlocking {
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val cancelledGateway = ScriptedSearchGateway()
            cancelledGateway.onSearch = { _, _ -> throw CancellationException("search cancelled") }
            val cancelledController = DarkSearchController(cancelledGateway)
            assertTrue(cancelledController.submit(SearchCondition(keyword = "取消"), "取消", scope))
            assertFalse(cancelledController.loading)

            val gateway = ScriptedSearchGateway()
            var calls = 0
            gateway.onSearch = { _, _ ->
                calls += 1
                if (calls == 1) {
                    loadedPage(
                        items = listOf(resultItem("first")),
                        totalCount = 2L,
                        nextCursor = TagMerchantFilterCursor(statisticsAtNanos = 100L, transactionId = "first"),
                    )
                } else {
                    throw CancellationException("search cancelled")
                }
            }
            val controller = DarkSearchController(gateway)

            assertTrue(controller.submit(SearchCondition(keyword = "取消更多"), "取消更多", scope))
            assertFalse(controller.loading)
            assertTrue(controller.loadMore(scope))
            assertFalse(controller.loadingMore)
            scope.cancel()
        }
}
