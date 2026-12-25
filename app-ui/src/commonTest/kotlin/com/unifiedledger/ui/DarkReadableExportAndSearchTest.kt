package com.unifiedledger.ui

import com.unifiedledger.application.CatalogAuthorityReader
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.QuerySearchPage
import com.unifiedledger.application.ResolvedSearchCondition
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchPage
import com.unifiedledger.application.SearchReadPort
import com.unifiedledger.application.SearchReadResult
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.application.TagMerchantCatalogReader
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.application.export.readable.ReadableLedgerExportFailure
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.domain.AccountId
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
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE
import com.unifiedledger.ui.shell.DARK_SEARCH_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkReadableExportGateway
import com.unifiedledger.ui.shell.DarkSearchPageResult
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantItem
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkCombinedSearchCondition
import com.unifiedledger.ui.shell.darkSearchCondition
import com.unifiedledger.ui.shell.darkSearchPageResultFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkReadableExportAndSearchTest {
    private val ledgerId = LedgerId("dark-search-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val fixedNow = Instant.parse("2026-11-11T00:00:00Z")
    private val clock = LedgerClock { fixedNow }

    // ---------------------------------------------------------------- readable export

    private class FakeReadableExportGateway(
        override val available: Boolean = true,
        private val launched: Boolean = true,
    ) : DarkReadableExportGateway {
        var calls = 0
        var cancelRequested: (() -> Boolean)? = null
        var onProgress: ((Long, Int) -> Unit)? = null
        var onResult: ((ReadableLedgerExportResult) -> Unit)? = null

        override fun launchExport(
            scope: CoroutineScope,
            cancelRequested: () -> Boolean,
            onProgress: (exportedRows: Long, totalRows: Int) -> Unit,
            onResult: (ReadableLedgerExportResult) -> Unit,
        ): Boolean {
            calls += 1
            this.cancelRequested = cancelRequested
            this.onProgress = onProgress
            this.onResult = onResult
            return launched
        }
    }

    @Test
    fun readableExportRunsWithoutBannerAndKeepsCancelInertBeforeTheRun() {
        val gateway = FakeReadableExportGateway()
        val controller = DarkReadableExportController(gateway)
        assertTrue(controller.startEnabled)
        assertFalse(controller.cancelEnabled)
        assertNull(controller.outcomeText)
        assertFalse(controller.outcomeIsError)
        assertEquals("正在导出…", controller.progressText)
        assertFalse(controller.goBack())
    }

    @Test
    fun readableExportProgressCancelAndOutcomeFollowTheFrozenCopy() {
        val gateway = FakeReadableExportGateway()
        val controller = DarkReadableExportController(gateway)
        val scope = CoroutineScope(EmptyCoroutineContext)

        controller.start(scope)
        assertEquals(1, gateway.calls)
        assertTrue(controller.running)
        assertFalse(controller.startEnabled)
        assertTrue(controller.cancelEnabled)
        assertTrue(controller.goBack())

        controller.start(scope)
        assertEquals(1, gateway.calls, "a running export must not re-enter")

        gateway.onProgress?.invoke(3L, 10)
        assertEquals("正在导出… 3 / 10 笔", controller.progressText)

        controller.requestCancel()
        assertTrue(gateway.cancelRequested?.invoke() == true)
        assertFalse(controller.cancelEnabled)
        controller.requestCancel()
        assertTrue(gateway.cancelRequested?.invoke() == true)

        gateway.onResult?.invoke(
            ReadableLedgerExportResult.Succeeded(
                exportedRows = 3L,
                totalRows = 3,
                suggestedFileName = "unifiedledger-export-20261111.xlsx",
            ),
        )
        assertFalse(controller.running)
        assertFalse(controller.goBack())
        assertEquals("已导出 3 笔。", controller.outcomeText)
        assertFalse(controller.outcomeText.orEmpty().contains(READABLE_EXPORT_REMNANT_HINT))
        assertFalse(controller.outcomeIsError)
        assertTrue(controller.startEnabled)

        controller.start(scope)
        gateway.onResult?.invoke(ReadableLedgerExportResult.Failed(ReadableLedgerExportFailure.NOTE_TOO_LONG))
        assertTrue(controller.outcomeIsError)
        assertEquals("备注超长，导出未完成。可能留有不完整的文件，请删除。", controller.outcomeText)
    }

    @Test
    fun readableExportUnavailableOrUnlaunchedFailsClosed() {
        val unavailableGateway = FakeReadableExportGateway(available = false)
        val unavailable = DarkReadableExportController(unavailableGateway)
        assertFalse(unavailable.startEnabled)
        assertFalse(unavailable.cancelEnabled)
        unavailable.start(CoroutineScope(EmptyCoroutineContext))
        assertEquals(0, unavailableGateway.calls)
        assertNull(unavailable.outcomeText)

        val unlaunchedGateway = FakeReadableExportGateway(launched = false)
        val unlaunched = DarkReadableExportController(unlaunchedGateway)
        unlaunched.start(CoroutineScope(EmptyCoroutineContext))
        assertEquals(1, unlaunchedGateway.calls)
        assertFalse(unlaunched.running)
        assertEquals("账本未就绪，未开始导出。", unlaunched.outcomeText)
        assertTrue(unlaunched.outcomeIsError)
    }

    // ---------------------------------------------------------------- search

    private fun entry(
        id: String,
        statisticsAt: String,
        note: String? = null,
    ): LedgerEntryRow =
        LedgerEntryRow(
            transactionId = TransactionId(id),
            currentVersionId = TransactionVersionId("version-$id"),
            kind = TransactionKind.EXPENSE,
            occurredAt = Instant.parse(statisticsAt),
            statisticsAt = Instant.parse(statisticsAt),
            note = note,
            postings =
                listOf(
                    Posting(PostingId("posting-$id-0"), AccountId("account-expense"), Money.ofMinor(1_000L, cny)),
                    Posting(PostingId("posting-$id-1"), AccountId("account-asset"), Money.ofMinor(-1_000L, cny)),
                ),
        )

    private class FilteringSearchPort(
        private val rows: List<LedgerEntryRow>,
    ) : SearchReadPort {
        override fun readPage(
            ledgerId: LedgerId,
            condition: ResolvedSearchCondition,
            pageSize: Int,
            cursor: com.unifiedledger.application.TagMerchantFilterCursor?,
        ): SearchReadResult {
            val page =
                rows
                    .filter { row ->
                        row.statisticsAt >= condition.windowStartInclusive &&
                            row.statisticsAt < condition.windowEndExclusive
                    }.take(pageSize)
            return SearchReadResult.Success(
                SearchPage(
                    entries = page,
                    hasMore = false,
                    nextCursor = null,
                    totalCount = page.size.toLong(),
                ),
            )
        }
    }

    private fun searchPage(rows: List<LedgerEntryRow>): QuerySearchPage =
        QuerySearchPage(
            readPort = FilteringSearchPort(rows),
            catalogReader = CatalogAuthorityReader { null },
            tagMerchantCatalogReader = TagMerchantCatalogReader { null },
            clock = clock,
        )

    @Test
    fun customWindowCoversTheWholeInclusiveEndDay() {
        val condition =
            darkSearchCondition(
                keyword = " 早餐 ",
                windowChoice = SearchWindowChoice.CUSTOM,
                customStartText = "2026-11-01",
                customEndText = "2026-11-03",
            )
        val window = assertIs<SearchTimeWindow.Custom>(condition?.window)
        assertEquals("早餐", condition?.keyword)
        assertEquals(Instant.parse("2026-10-31T16:00:00Z"), window.startInclusive)
        assertEquals(Instant.parse("2026-11-03T16:00:00Z"), window.endExclusive)

        val sameDay =
            darkSearchCondition(
                keyword = "",
                windowChoice = SearchWindowChoice.CUSTOM,
                customStartText = "2026-11-03",
                customEndText = "2026-11-03",
            )
        assertIs<SearchTimeWindow.Custom>(sameDay?.window)

        assertNull(
            darkSearchCondition(
                keyword = "",
                windowChoice = SearchWindowChoice.CUSTOM,
                customStartText = "2026-11-04",
                customEndText = "2026-11-03",
            ),
        )
    }

    @Test
    fun searchReadAppliesTheExclusiveUpperBoundAndMapsTheRows() {
        val octoberExpense = entry("oct-expense", "2026-10-15T02:00:00Z", note = "十月支出")
        val octoberTransfer = entry("oct-transfer", "2026-10-14T04:00:00Z")
        val boundary = entry("oct-boundary", "2026-10-20T16:00:00Z")
        val novemberImport = entry("nov-import", "2026-11-02T02:00:00Z")
        val query = searchPage(listOf(octoberExpense, octoberTransfer, boundary, novemberImport))

        val condition =
            SearchCondition(
                window =
                    SearchTimeWindow.Custom(
                        Instant.parse("2026-09-30T16:00:00Z"),
                        Instant.parse("2026-10-20T16:00:00Z"),
                    ),
            )
        val result = query.query(ledgerId, condition)
        val success = assertIs<SearchReadResult.Success>(result)
        assertEquals(2, success.page.totalCount)
        assertEquals(listOf("oct-expense", "oct-transfer"), success.page.entries.map { it.transactionId.value })

        val mapped = darkSearchPageResultFrom(success, snapshot = null, catalog = null)
        val loaded = assertIs<DarkSearchPageResult.Loaded>(mapped)
        assertEquals(2L, loaded.data.totalCount)
        assertFalse(loaded.data.hasMore)
        assertNull(loaded.data.nextCursor)
        assertEquals(2, loaded.data.items.size)
        assertTrue(
            loaded.data.items
                .first()
                .headerText
                .startsWith("支出 · 统计 "),
        )
        assertTrue(
            loaded.data.items
                .first()
                .headerText
                .endsWith(" · 十月支出"),
        )
    }

    @Test
    fun emptyAndFailedSearchReadsStayDistinct() {
        val empty =
            darkSearchPageResultFrom(
                SearchReadResult.Success(SearchPage(entries = emptyList(), hasMore = false, nextCursor = null, totalCount = 0L)),
                snapshot = null,
                catalog = null,
            )
        val emptyLoaded = assertIs<DarkSearchPageResult.Loaded>(empty)
        assertTrue(emptyLoaded.data.items.isEmpty())
        assertEquals(0L, emptyLoaded.data.totalCount)

        val failed =
            darkSearchPageResultFrom(
                SearchReadResult.Failed(com.unifiedledger.application.SearchFailureCode.SEARCH_UNAVAILABLE),
                snapshot = null,
                catalog = null,
            )
        assertEquals(DarkSearchPageResult.Unavailable("搜索读取失败。"), failed)
    }

    @Test
    fun unwiredReadGatewayFailsClosedAsUnavailable() {
        val gateway =
            object : DarkLedgerReadGateway {
                override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = error("unused")

                override suspend fun loadNextLedgerPage(
                    month: YearMonth,
                    cursor: com.unifiedledger.application.LedgerCurrentStateReadPort.LedgerFlowCursor,
                ): DarkLedgerPageResult = error("unused")

                override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult = error("unused")

                override suspend fun voidTransaction(
                    transactionId: TransactionId,
                    reason: com.unifiedledger.domain.VoidReason,
                    requestId: com.unifiedledger.application.RequestId,
                ): DarkVoidResult = error("unused")

                override suspend fun recheckVoid(
                    requestId: com.unifiedledger.application.RequestId,
                    snapshot: com.unifiedledger.application.TransactionVoidRequestSnapshot,
                ): DarkVoidResult = error("unused")

                override suspend fun loadAssets(): DarkAssetsResult = error("unused")
            }
        assertFalse(gateway.searchAvailable)
        val result = kotlinx.coroutines.runBlocking { gateway.searchTransactions(SearchCondition()) }
        assertEquals(DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE), result)
    }

    @Test
    fun combinedSearchConditionPreservesKeywordWindowTagsAndMerchantAndRejectsInvalidRange() {
        val tagId = TagId("tag-a")
        val merchantId = MerchantId("m-1")
        val combined =
            assertNotNull(
                darkCombinedSearchCondition(
                    keyword = " 早餐 ",
                    windowChoice = SearchWindowChoice.CUSTOM,
                    customStartText = "2026-11-01",
                    customEndText = "2026-11-03",
                    tagIds = setOf(tagId),
                    tagMatch = TagMerchantTagMatchMode.Any,
                    merchantId = merchantId,
                ),
            )
        assertEquals("早餐", combined.keyword)
        val window = assertIs<SearchTimeWindow.Custom>(combined.window)
        assertEquals(Instant.parse("2026-10-31T16:00:00Z"), window.startInclusive)
        assertEquals(Instant.parse("2026-11-03T16:00:00Z"), window.endExclusive)
        assertEquals(setOf(tagId), combined.tagIds)
        assertEquals(TagMerchantTagMatchMode.Any, combined.tagMatch)
        assertEquals(merchantId, combined.merchantFilterId)

        // Invalid custom ranges must block submission even when tags / merchant are selected.
        assertNull(
            darkCombinedSearchCondition(
                keyword = "早餐",
                windowChoice = SearchWindowChoice.CUSTOM,
                customStartText = "2026-11-04",
                customEndText = "2026-11-03",
                tagIds = setOf(tagId),
                merchantId = merchantId,
            ),
        )
        assertNull(
            darkCombinedSearchCondition(
                keyword = "",
                windowChoice = SearchWindowChoice.CUSTOM,
                customStartText = "",
                customEndText = "",
                tagIds = setOf(tagId),
                merchantId = merchantId,
            ),
        )
    }

    private fun tagEntry(
        id: String,
        tagId: TagId,
        merchantId: MerchantId? = null,
        statisticsAt: String = "2026-11-02T02:00:00Z",
    ): DarkTagMerchantFilterEntry =
        DarkTagMerchantFilterEntry(
            row = entry(id, statisticsAt),
            tagIds = listOf(tagId),
            merchantId = merchantId,
        )

    @Test
    fun tagMerchantSearchUsesFullCombinedConditionForPagesSummaryAndTotals() =
        runBlocking {
            val tagId = TagId("tag-a")
            val merchantId = MerchantId("m-1")
            val catalog =
                DarkTagMerchantCatalog(
                    tags = listOf(DarkTagMerchantItem(CatalogItemKind.TAG, tagId.value, "餐饮", true, false, 1L)),
                    merchants = listOf(DarkTagMerchantItem(CatalogItemKind.MERCHANT, merchantId.value, "商家甲", true, false, 1L)),
                    counterparties = emptyList(),
                    catalogItemVersion = 1L,
                )
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog)
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, YearMonth(2026, 11))
            assertTrue(controller.loadCatalog(scope))
            controller.toggleTag(tagId)
            controller.selectMerchant(merchantId)
            val combined =
                assertNotNull(
                    darkCombinedSearchCondition(
                        keyword = "早餐",
                        windowChoice = SearchWindowChoice.CUSTOM,
                        customStartText = "2026-11-01",
                        customEndText = "2026-11-03",
                        tagIds = controller.selectedTagIds,
                        merchantId = controller.selectedMerchantId,
                    ),
                )
            val cursor = TagMerchantFilterCursor(100L, "tx-1")
            gateway.combinedFilterResponder = { _, _, pageCursor ->
                if (pageCursor == null) {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(tagEntry("tx-1", tagId, merchantId)),
                            hasMore = true,
                            nextCursor = cursor,
                            tagGroupTotals = mapOf(tagId to mapOf(cny to 1_200L)),
                        ),
                    )
                } else {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(tagEntry("tx-2", tagId, merchantId)),
                            hasMore = false,
                            nextCursor = null,
                            tagGroupTotals = mapOf(tagId to mapOf(cny to 800L)),
                        ),
                    )
                }
            }

            assertTrue(controller.submit(scope, combined))
            val firstCall = gateway.combinedFilterCalls.first()
            assertEquals(combined, firstCall.first)
            assertEquals("早餐", firstCall.first.keyword)
            val firstWindow = assertIs<SearchTimeWindow.Custom>(firstCall.first.window)
            assertEquals(Instant.parse("2026-10-31T16:00:00Z"), firstWindow.startInclusive)
            assertEquals(Instant.parse("2026-11-03T16:00:00Z"), firstWindow.endExclusive)
            assertEquals(setOf(tagId), firstCall.first.tagIds)
            assertEquals(merchantId, firstCall.first.merchantFilterId)
            assertNull(firstCall.third)
            assertTrue(controller.submittedSummary.contains("关键词「早餐」"))
            assertTrue(controller.submittedSummary.contains("2026-11-01"))
            assertTrue(controller.submittedSummary.contains("餐饮"))
            assertTrue(controller.submittedSummary.contains("商家甲"))

            assertTrue(controller.loadMore(scope))
            val secondCall = gateway.combinedFilterCalls.last()
            assertEquals(combined, secondCall.first)
            assertEquals(cursor, secondCall.third)
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })
            assertEquals(2_000L, controller.tagGroupTotals.getValue(tagId).getValue(cny))
            assertTrue(DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE.contains("不可相加"))
            assertFalse(DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE.isBlank())

            // A reversed custom window is refused before any read starts.
            val callsBefore = gateway.combinedFilterCalls.size
            assertFalse(
                controller.submit(
                    scope,
                    combined.copy(
                        window =
                            SearchTimeWindow.Custom(
                                Instant.parse("2026-11-04T00:00:00Z"),
                                Instant.parse("2026-11-03T00:00:00Z"),
                            ),
                    ),
                ),
            )
            assertEquals(callsBefore, gateway.combinedFilterCalls.size)
        }
}
