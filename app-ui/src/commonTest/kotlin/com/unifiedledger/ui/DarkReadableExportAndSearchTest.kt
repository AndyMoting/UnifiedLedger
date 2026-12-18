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
import com.unifiedledger.application.export.readable.ReadableLedgerExportFailure
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_SEARCH_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkReadableExportGateway
import com.unifiedledger.ui.shell.DarkSearchPageResult
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkSearchCondition
import com.unifiedledger.ui.shell.darkSearchPageResultFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.datetime.YearMonth
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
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
        assertEquals("已导出 3 笔。可能留有不完整的文件，请删除。", controller.outcomeText)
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
}
