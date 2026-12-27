package com.unifiedledger.ui

import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogAuthorityReader
import com.unifiedledger.application.CatalogConsumerSession
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.P806AccountPostingRow
import com.unifiedledger.application.P806AccountPostingsPage
import com.unifiedledger.application.P806AccountRequest
import com.unifiedledger.application.P806AccountSnapshot
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DARK_ACCOUNT_FLOW_EMPTY_MESSAGE
import com.unifiedledger.ui.shell.DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DarkAccountFlowController
import com.unifiedledger.ui.shell.DarkAccountFlowPageData
import com.unifiedledger.ui.shell.DarkAccountFlowResult
import com.unifiedledger.ui.shell.DarkAccountPostingItem
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkLedgerMonthData
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkAccountFlowCountText
import com.unifiedledger.ui.shell.darkAccountFlowOpenTransaction
import com.unifiedledger.ui.shell.darkAccountPostingItem
import com.unifiedledger.ui.shell.darkAdjacentMonthEdges
import com.unifiedledger.ui.shell.darkEmptyMonthSuggestion
import com.unifiedledger.ui.shell.darkMonthPickerLabel
import com.unifiedledger.ui.shell.darkMonthPickerMonths
import com.unifiedledger.ui.shell.darkMonthPickerSelect
import com.unifiedledger.ui.shell.darkMonthPickerShowsDropdownAffordance
import com.unifiedledger.ui.shell.darkOpenAssetAccountFlow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkLedgerMonthAndAccountFlowTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val accountId = AccountId("asset-1")
    private val ledgerId = LedgerId("ledger-local-test")

    private fun monthData(
        month: YearMonth,
        selectableMonths: List<YearMonth>,
        latestActivityMonth: YearMonth? = null,
        total: Int = 0,
    ): DarkLedgerMonthData =
        DarkLedgerMonthData(
            month = month,
            currentMonth = YearMonth(2026, 12),
            selectableMonths = selectableMonths,
            summaries = emptyList(),
            budgetProgress = DarkBudgetReadState.Unset,
            dayGroups = emptyList(),
            total = total,
            nextCursor = null,
            latestActivityMonth = latestActivityMonth,
        )

    private fun postingItem(
        transactionId: String,
        postingId: String = "posting-$transactionId",
        minorUnits: Long = -3_580L,
    ): DarkAccountPostingItem =
        DarkAccountPostingItem(
            postingId = PostingId(postingId),
            transactionId = TransactionId(transactionId),
            occurredAt = Instant.parse("2026-03-15T02:00:00Z"),
            dateText = "2026-03-15",
            title = "工作午餐",
            kindLabel = "支出",
            minorUnits = minorUnits,
            currency = cny,
        )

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

    private class DefaultAccountFlowGateway : StubDarkLedgerReadGateway()

    private class FakeAccountFlowGateway : StubDarkLedgerReadGateway() {
        var firstResult: DarkAccountFlowResult = DarkAccountFlowResult.Unavailable("not configured")
        val cursorResults = mutableMapOf<P806AccountCursor, DarkAccountFlowResult>()
        val calls = mutableListOf<Pair<AccountId, P806AccountCursor?>>()

        override suspend fun loadAccountFlow(
            accountId: AccountId,
            cursor: P806AccountCursor?,
        ): DarkAccountFlowResult {
            calls += accountId to cursor
            return if (cursor == null) {
                firstResult
            } else {
                cursorResults[cursor] ?: DarkAccountFlowResult.Unavailable("missing cursor page")
            }
        }
    }

    private class Graph(
        val facade: P503LedgerFacade,
    )

    private fun leaseScopeFor(facade: P503LedgerFacade): LedgerLeaseScope {
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { Graph(facade) },
                closeGraph = {},
                facadeOf = { it.facade },
            )
        owner.startup()
        return LedgerLeaseScope(owner)
    }

    private class WiredAccountFlowPort : LedgerCurrentStateReadPort {
        var nextSnapshot: P806AccountSnapshot = P806AccountSnapshot(7L, P806AccountPostingsPage(emptyList(), null), 0)
        val accountRequests = mutableListOf<P806AccountRequest>()

        override fun readAccountPostingsSnapshot(request: P806AccountRequest): P806SnapshotResult<P806AccountSnapshot> {
            accountRequests += request
            return P806SnapshotResult.Success(nextSnapshot)
        }

        override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

        override fun findManualExpenseByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualExpenseCommitRecord? = null

        override fun findManualExpenseByReceipt(
            ledgerId: LedgerId,
            request: com.unifiedledger.application.ConfirmedExpenseReceipt,
        ): ManualExpenseCommitRecord? = null

        override fun findManualIncomeByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualIncomeCommitRecord? = null

        override fun findManualIncomeByReceipt(
            ledgerId: LedgerId,
            request: com.unifiedledger.application.ConfirmedIncomeReceipt,
        ): ManualIncomeCommitRecord? = null

        override fun findManualTransferByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualTransferCommitRecord? = null

        override fun findManualTransferByReceipt(
            ledgerId: LedgerId,
            request: com.unifiedledger.application.ConfirmedTransferReceipt,
        ): ManualTransferCommitRecord? = null
    }

    // ---------------------------------------------------------------- month stepping and picker

    @Test
    fun darkAdjacentMonthEdgesMovesToTheNearestSelectableMonthNotTheEnd() {
        val months =
            listOf(
                YearMonth(2026, 1),
                YearMonth(2026, 3),
                YearMonth(2026, 8),
                YearMonth(2026, 12),
            )
        assertEquals(
            MonthStepEdges(previous = YearMonth(2026, 3), next = YearMonth(2026, 12)),
            darkAdjacentMonthEdges(YearMonth(2026, 8), months),
        )
        assertEquals(
            MonthStepEdges(previous = YearMonth(2026, 8), next = null),
            darkAdjacentMonthEdges(YearMonth(2026, 12), months),
        )
        assertEquals(
            MonthStepEdges(previous = null, next = YearMonth(2026, 3)),
            darkAdjacentMonthEdges(YearMonth(2026, 1), months),
        )
        assertEquals(
            MonthStepEdges(previous = YearMonth(2026, 8), next = YearMonth(2026, 12)),
            darkAdjacentMonthEdges(YearMonth(2026, 10), months),
        )
        assertEquals(
            MonthStepEdges(previous = null, next = null),
            darkAdjacentMonthEdges(YearMonth(2026, 5), emptyList()),
        )
    }

    @Test
    fun darkEmptyMonthSuggestionOnlyUsesTheLatestActivityMonth() {
        val selectable = listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 12))
        val emptyDecember =
            monthData(
                month = YearMonth(2026, 12),
                selectableMonths = selectable,
                latestActivityMonth = YearMonth(2026, 10),
            )
        assertEquals(YearMonth(2026, 10), darkEmptyMonthSuggestion(emptyDecember))
        assertNull(
            darkEmptyMonthSuggestion(
                emptyDecember.copy(latestActivityMonth = YearMonth(2026, 12)),
            ),
        )
        assertNull(darkEmptyMonthSuggestion(emptyDecember.copy(latestActivityMonth = null)))
    }

    @Test
    fun darkMonthPickerListsNewestFirstAndSelectingReportsTheMonthThenCloses() {
        val selectable = listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 12))
        assertEquals(listOf(YearMonth(2026, 12), YearMonth(2026, 11), YearMonth(2026, 10)), darkMonthPickerMonths(selectable))
        val decLabel = darkMonthPickerLabel(YearMonth(2026, 12))
        val janLabel = darkMonthPickerLabel(YearMonth(2026, 1))
        assertEquals("2026年12月", decLabel)
        assertEquals("2026年1月", janLabel)
        assertFalse(decLabel.contains("▾"))
        assertFalse(decLabel.contains("·"))
        assertFalse(janLabel.contains("▾"))
        assertFalse(janLabel.contains("·"))
        assertTrue(darkMonthPickerShowsDropdownAffordance(canPickMonth = true))
        assertFalse(darkMonthPickerShowsDropdownAffordance(canPickMonth = false))

        var selected: YearMonth? = null
        var dismissed = false
        darkMonthPickerSelect(
            picked = YearMonth(2026, 11),
            onSelectMonth = { selected = it },
            onDismiss = { dismissed = true },
        )
        assertEquals(YearMonth(2026, 11), selected)
        assertTrue(dismissed)
    }

    // ---------------------------------------------------------------- account flow

    @Test
    fun postingRowProjectsDateTitleKindAndExactSignedAmount() {
        val row =
            P806AccountPostingRow(
                postingId = PostingId("posting-1"),
                transactionId = TransactionId("tx-1"),
                occurredAt = Instant.parse("2026-03-15T02:00:00Z"),
                note = " 工作午餐 ",
                kind = TransactionKind.EXPENSE,
                amount = Money.ofMinor(-3_580L, cny),
            )
        val item = darkAccountPostingItem(row)
        assertEquals(PostingId("posting-1"), item.postingId)
        assertEquals(TransactionId("tx-1"), item.transactionId)
        assertEquals("2026-03-15", item.dateText)
        assertEquals("工作午餐", item.title)
        assertEquals("支出", item.kindLabel)
        assertEquals(-3_580L, item.minorUnits)
        assertEquals("-35.80 CNY", item.amountText)
        assertEquals("工作午餐", darkAccountPostingItem(row.copy(categoryName = "餐饮")).title)
        assertEquals("餐饮", darkAccountPostingItem(row.copy(note = "  ", categoryName = " 餐饮 ")).title)
        assertEquals("餐饮", darkAccountPostingItem(row.copy(note = null, categoryName = "餐饮")).title)
        assertEquals("支出", darkAccountPostingItem(row.copy(note = "  ", categoryName = null)).title)
        assertEquals("转账", darkAccountPostingItem(row.copy(note = null, categoryName = "  ", kind = TransactionKind.ACCOUNT_TRANSFER)).title)
        assertFalse(darkAccountPostingItem(row.copy(note = null, categoryName = null)).title == "无备注")
        assertEquals("共 2 条账户变动", darkAccountFlowCountText(2))
    }

    @Test
    fun controllerLoadsFirstPageThenPagesWithCursorAndStopsAtTheEnd() =
        runBlocking {
            val cursor = P806AccountCursor(occurredAtEpochNanos = 1_000L, postingId = "posting-1")
            val first = postingItem("tx-1", "posting-1")
            val second = postingItem("tx-2", "posting-2")
            val gateway = FakeAccountFlowGateway()
            gateway.firstResult =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(items = listOf(first), totalCount = 2, nextCursor = cursor),
                )
            gateway.cursorResults[cursor] =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(items = listOf(second), totalCount = 2, nextCursor = null),
                )
            val controller = DarkAccountFlowController(gateway, accountId)

            controller.reload()
            assertTrue(controller.loaded)
            assertFalse(controller.loading)
            assertNull(controller.loadError)
            assertEquals(listOf(first), controller.items)
            assertEquals(2, controller.totalCount)
            assertEquals(cursor, controller.nextCursor)

            controller.loadMore()
            assertEquals(listOf(accountId to null, accountId to cursor), gateway.calls)
            assertFalse(controller.loadingMore)
            assertNull(controller.loadMoreError)
            assertEquals(listOf(first, second), controller.items)
            assertEquals(2, controller.totalCount)
            assertNull(controller.nextCursor)

            // No cursor left: another loadMore is a no-op, never a duplicate read.
            controller.loadMore()
            assertEquals(2, gateway.calls.size)
        }

    @Test
    fun controllerKeepsLoadedRowsOnAPageFailureAndRetriesFromTheSameCursor() =
        runBlocking {
            val cursor = P806AccountCursor(occurredAtEpochNanos = 1_000L, postingId = "posting-1")
            val first = postingItem("tx-1", "posting-1")
            val second = postingItem("tx-2", "posting-2")
            val gateway = FakeAccountFlowGateway()
            gateway.firstResult =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(items = listOf(first), totalCount = 2, nextCursor = cursor),
                )
            gateway.cursorResults[cursor] = DarkAccountFlowResult.Unavailable("暂时读不到账户流水，请稍后再试")
            val controller = DarkAccountFlowController(gateway, accountId)

            controller.reload()
            controller.loadMore()
            assertEquals(listOf(first), controller.items)
            assertEquals(cursor, controller.nextCursor)
            assertEquals("暂时读不到账户流水，请稍后再试", controller.loadMoreError)
            assertFalse(controller.loadingMore)

            gateway.cursorResults[cursor] =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(items = listOf(second), totalCount = 2, nextCursor = null),
                )
            controller.loadMore()
            assertEquals(listOf(accountId to null, accountId to cursor, accountId to cursor), gateway.calls)
            assertNull(controller.loadMoreError)
            assertEquals(listOf(first, second), controller.items)
            assertNull(controller.nextCursor)
        }

    @Test
    fun controllerReloadClearsCursorAndRequestsTheFirstPageAgain() =
        runBlocking {
            val cursor = P806AccountCursor(occurredAtEpochNanos = 1_000L, postingId = "posting-1")
            val first = postingItem("tx-1", "posting-1")
            val refreshed = postingItem("tx-9", "posting-9")
            val gateway = FakeAccountFlowGateway()
            gateway.firstResult =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(items = listOf(first), totalCount = 2, nextCursor = cursor),
                )
            val controller = DarkAccountFlowController(gateway, accountId)
            controller.reload()
            assertEquals(cursor, controller.nextCursor)

            gateway.firstResult =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(items = listOf(refreshed), totalCount = 1, nextCursor = null),
                )
            controller.reload()
            assertEquals(
                listOf<Pair<AccountId, P806AccountCursor?>>(accountId to null, accountId to null),
                gateway.calls,
            )
            assertEquals(listOf(refreshed), controller.items)
            assertEquals(1, controller.totalCount)
            assertNull(controller.nextCursor)
            assertTrue(controller.loaded)
        }

    @Test
    fun unavailableAccountFlowIsFailClosedAndNeverFabricatesAnEmptyList() =
        runBlocking {
            val gateway = FakeAccountFlowGateway()
            gateway.firstResult = DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE)
            val controller = DarkAccountFlowController(gateway, accountId)
            controller.reload()
            assertFalse(controller.loaded)
            assertFalse(controller.loading)
            assertEquals(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE, controller.loadError)
            assertTrue(controller.items.isEmpty())
            assertNull(controller.totalCount)
            assertNull(controller.nextCursor)

            val noGateway = DarkAccountFlowController(gateway = null, accountId = accountId)
            noGateway.reload()
            assertFalse(noGateway.loaded)
            assertEquals(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE, noGateway.loadError)
            assertNull(noGateway.totalCount)

            val unloadedEmpty =
                DarkAccountFlowController(
                    FakeAccountFlowGateway().apply {
                        firstResult = DarkAccountFlowResult.Loaded(DarkAccountFlowPageData(emptyList(), 0, null))
                    },
                    accountId,
                )
            unloadedEmpty.reload()
            assertTrue(unloadedEmpty.loaded)
            assertEquals(0, unloadedEmpty.totalCount)
            assertNull(unloadedEmpty.loadError)
            assertTrue(unloadedEmpty.items.isEmpty())
            assertEquals("该账户暂无流水记录", DARK_ACCOUNT_FLOW_EMPTY_MESSAGE)
        }

    @Test
    fun clickingAnAssetAccountOpensItsFlowPage() {
        val account =
            DarkAssetAccountItem(
                accountId = accountId,
                name = "银行卡",
                kindLabel = "资产",
                active = true,
                currency = cny,
                minorUnits = 500_000L,
            )
        var selected: DarkAssetAccountItem? = null
        darkOpenAssetAccountFlow(account) { selected = it }
        assertEquals(account, selected)
    }

    @Test
    fun clickingAPostingRowOpensItsTransactionDetail() {
        val item = postingItem("tx-1")
        var opened: TransactionId? = null
        darkAccountFlowOpenTransaction(item) { opened = it }
        assertEquals(TransactionId("tx-1"), opened)
    }

    @Test
    fun defaultAndUnwiredGatewaysFailClosedWithUnavailable() =
        runBlocking {
            val defaultResult =
                assertIs<DarkAccountFlowResult.Unavailable>(
                    DefaultAccountFlowGateway().loadAccountFlow(accountId),
                )
            assertEquals(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE, defaultResult.message)

            val unwiredGateway =
                LedgerLeaseDarkLedgerReadGateway(leaseScopeFor(minimalP503LedgerFacade()))
            val unwired = assertIs<DarkAccountFlowResult.Unavailable>(unwiredGateway.loadAccountFlow(accountId))
            assertEquals(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE, unwired.message)
        }

    @Test
    fun wiredGatewayReadsFirstPageAndCursorContinuationWithExactAmounts() =
        runBlocking {
            val catalog = (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
            val authority = CatalogAuthority(ledgerId, catalog, 7L)
            val reader =
                object : CatalogAuthorityReader {
                    override fun load(ledgerId: LedgerId): CatalogAuthority = authority
                }
            val cursor = P806AccountCursor(occurredAtEpochNanos = 1_770_000_000_000_000_000L, postingId = "posting-1")
            val firstRow =
                P806AccountPostingRow(
                    postingId = PostingId("posting-1"),
                    transactionId = TransactionId("tx-1"),
                    occurredAt = Instant.parse("2026-03-15T02:00:00Z"),
                    note = "工作午餐",
                    kind = TransactionKind.EXPENSE,
                    amount = Money.ofMinor(-3_580L, cny),
                )
            val secondRow =
                P806AccountPostingRow(
                    postingId = PostingId("posting-2"),
                    transactionId = TransactionId("tx-2"),
                    occurredAt = Instant.parse("2026-03-14T02:00:00Z"),
                    note = null,
                    kind = TransactionKind.INCOME,
                    amount = Money.ofMinor(12_000L, cny),
                )
            val port = WiredAccountFlowPort()
            port.nextSnapshot =
                P806AccountSnapshot(
                    catalogVersion = 7L,
                    page = P806AccountPostingsPage(rows = listOf(firstRow), nextCursor = cursor),
                    totalCount = 2,
                )
            val session = CatalogConsumerSession(reader, ledgerId, authority, port)
            val gateway = LedgerLeaseDarkLedgerReadGateway(leaseScopeFor(minimalP503LedgerFacade(catalogSession = session)))

            val loaded = assertIs<DarkAccountFlowResult.Loaded>(gateway.loadAccountFlow(accountId))
            assertEquals(2, loaded.data.totalCount)
            assertEquals(cursor, loaded.data.nextCursor)
            val item = loaded.data.items.single()
            assertEquals(PostingId("posting-1"), item.postingId)
            assertEquals(TransactionId("tx-1"), item.transactionId)
            assertEquals("2026-03-15", item.dateText)
            assertEquals("工作午餐", item.title)
            assertEquals("支出", item.kindLabel)
            assertEquals("-35.80 CNY", item.amountText)
            val firstRequest = port.accountRequests.single()
            assertEquals(ledgerId, firstRequest.ledgerId)
            assertEquals(accountId, firstRequest.accountId)
            assertNull(firstRequest.window)
            assertNull(firstRequest.cursor)

            port.nextSnapshot =
                P806AccountSnapshot(
                    catalogVersion = 7L,
                    page = P806AccountPostingsPage(rows = listOf(secondRow), nextCursor = null),
                    totalCount = 2,
                )
            val next = assertIs<DarkAccountFlowResult.Loaded>(gateway.loadAccountFlow(accountId, cursor))
            assertEquals(cursor, port.accountRequests[1].cursor)
            assertEquals(2, next.data.totalCount)
            assertNull(next.data.nextCursor)
            val secondItem = next.data.items.single()
            assertEquals("收入", secondItem.title)
            assertFalse(secondItem.title == "无备注")
            assertEquals("收入", secondItem.kindLabel)
            assertEquals("120.00 CNY", secondItem.amountText)
        }
}
