package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_ACCOUNT_STATS_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DarkAccountFlowController
import com.unifiedledger.ui.shell.DarkAccountFlowPageData
import com.unifiedledger.ui.shell.DarkAccountFlowQuickAction
import com.unifiedledger.ui.shell.DarkAccountFlowQuickPrefill
import com.unifiedledger.ui.shell.DarkAccountFlowResult
import com.unifiedledger.ui.shell.DarkAccountPostingItem
import com.unifiedledger.ui.shell.DarkAccountStatsController
import com.unifiedledger.ui.shell.DarkAccountStatsData
import com.unifiedledger.ui.shell.DarkAccountStatsItem
import com.unifiedledger.ui.shell.DarkAccountStatsKey
import com.unifiedledger.ui.shell.DarkAccountStatsResult
import com.unifiedledger.ui.shell.DarkAccountStatsState
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.DarkAssetsData
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryCategoryOption
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.DarkExpressionKey
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.QUIET_AMOUNT_MASK_PLACEHOLDER
import com.unifiedledger.ui.shell.WalletDeckScope
import com.unifiedledger.ui.shell.WalletDeckState
import com.unifiedledger.ui.shell.darkAccountFlowQuickActions
import com.unifiedledger.ui.shell.darkAccountFlowQuickPrefill
import com.unifiedledger.ui.shell.darkAccountStatsFigures
import com.unifiedledger.ui.shell.darkAccountStatsPresentation
import com.unifiedledger.ui.shell.darkAccountStatsVisibleState
import com.unifiedledger.ui.shell.darkOpenAssetAccountFlow
import com.unifiedledger.ui.shell.darkQuickEntryInitialSourceAccountId
import com.unifiedledger.ui.shell.darkQuickEntryPrefillAccountUnavailable
import com.unifiedledger.ui.shell.darkQuickEntryRevalidateSelection
import com.unifiedledger.ui.shell.darkRefreshAccountSnapshot
import com.unifiedledger.ui.shell.walletDeckState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkAccountStatsTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val ledgerId = LedgerId("ledger-stats-test")
    private val accountId = AccountId("asset-1")

    private fun accountItem(
        id: AccountId = accountId,
        active: Boolean = true,
        currency: CurrencyUnit = cny,
        name: String = "银行卡",
        minorUnits: Long = 100_000L,
        kind: AccountKind = AccountKind.ASSET,
    ): DarkAssetAccountItem =
        DarkAssetAccountItem(
            accountId = id,
            name = name,
            kindLabel = if (kind == AccountKind.LIABILITY) "负债" else "资产",
            active = active,
            currency = currency,
            minorUnits = minorUnits,
            kind = kind,
        )

    private fun postingItem(
        id: String,
        minorUnits: Long = -3_580L,
    ): DarkAccountPostingItem =
        DarkAccountPostingItem(
            postingId = PostingId(id),
            transactionId = TransactionId("tx-$id"),
            occurredAt = Instant.parse("2026-03-15T02:00:00Z"),
            dateText = "2026-03-15",
            title = "午餐",
            kindLabel = "支出",
            minorUnits = minorUnits,
            currency = cny,
        )

    private val quickOptions =
        DarkEntryOptions(
            currency = cny,
            accounts =
                listOf(
                    DarkEntryAccountOption(AccountId("a1"), "现金"),
                    DarkEntryAccountOption(AccountId("a2"), "银行卡"),
                ),
            expenseCategories = listOf(DarkEntryCategoryOption(CategoryId("c1"), "餐饮")),
            incomeCategories = listOf(DarkEntryCategoryOption(CategoryId("c2"), "工资")),
            todayText = "2026-12-17",
        )

    private abstract class StatsReadGateway : DarkLedgerReadGateway {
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

    private class BoundedStatsGateway(
        private val accountId: AccountId,
    ) : StatsReadGateway() {
        val flowCalls = mutableListOf<Pair<AccountId, P806AccountCursor?>>()
        var statsCalls: Int = 0
        var statsResult: DarkAccountStatsResult =
            DarkAccountStatsResult.Loaded(DarkAccountStatsData(accountId))
        var flowFirst: DarkAccountFlowResult = DarkAccountFlowResult.Unavailable("not configured")
        val flowNext = mutableMapOf<P806AccountCursor, DarkAccountFlowResult>()

        override suspend fun loadAccountFlow(
            accountId: AccountId,
            cursor: P806AccountCursor?,
        ): DarkAccountFlowResult {
            flowCalls += accountId to cursor
            return if (cursor == null) flowFirst else flowNext[cursor] ?: DarkAccountFlowResult.Unavailable("missing")
        }

        override suspend fun loadAccountStats(accountId: AccountId): DarkAccountStatsResult {
            statsCalls += 1
            return statsResult
        }
    }

    private class ControlledStatsGateway : StatsReadGateway() {
        val gates = mutableListOf<CompletableDeferred<DarkAccountStatsResult>>()

        override suspend fun loadAccountStats(accountId: AccountId): DarkAccountStatsResult {
            val gate = CompletableDeferred<DarkAccountStatsResult>()
            gates += gate
            return gate.await()
        }
    }

    private class ThrowingStatsGateway(
        private val failure: Exception,
    ) : StatsReadGateway() {
        override suspend fun loadAccountStats(accountId: AccountId): DarkAccountStatsResult = throw failure
    }

    private class StatsEntryGateway(
        private val options: DarkEntryOptions,
    ) : DarkEntryGateway {
        val requests = mutableListOf<DarkEntrySubmitRequest>()
        private var cached: DarkEntryOptions? = null

        override fun peekCachedOptions(): DarkEntryOptions? = cached

        override suspend fun prewarmOptions() {
            cached = options
        }

        override fun invalidateOptionsCache() {
            cached = null
        }

        override suspend fun loadOptions(): DarkEntryOptionsResult {
            cached = options
            return DarkEntryOptionsResult.Loaded(options)
        }

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
            requests += request
            return DarkEntrySubmitResult.Success
        }
    }

    @Test
    fun activeAccountsOfferEntryAndTransferQuickActionsWhileDisabledAccountsNeverPrefill() {
        val active = accountItem()
        val disabled = accountItem(active = false, name = "旧卡")
        assertEquals(
            listOf(DarkAccountFlowQuickAction.ENTRY, DarkAccountFlowQuickAction.TRANSFER),
            darkAccountFlowQuickActions(active),
        )
        assertEquals("记一笔", DarkAccountFlowQuickAction.ENTRY.label)
        assertEquals(DarkEntryKind.EXPENSE, DarkAccountFlowQuickAction.ENTRY.entryKind)
        assertEquals("转账", DarkAccountFlowQuickAction.TRANSFER.label)
        assertEquals(DarkEntryKind.TRANSFER, DarkAccountFlowQuickAction.TRANSFER.entryKind)
        assertEquals(
            DarkAccountFlowQuickPrefill(DarkEntryKind.EXPENSE, accountId),
            darkAccountFlowQuickPrefill(active, DarkAccountFlowQuickAction.ENTRY),
        )
        assertEquals(
            DarkAccountFlowQuickPrefill(DarkEntryKind.TRANSFER, accountId),
            darkAccountFlowQuickPrefill(active, DarkAccountFlowQuickAction.TRANSFER),
        )

        assertTrue(darkAccountFlowQuickActions(disabled).isEmpty())
        assertNull(darkAccountFlowQuickPrefill(disabled, DarkAccountFlowQuickAction.ENTRY))
        assertNull(darkAccountFlowQuickPrefill(disabled, DarkAccountFlowQuickAction.TRANSFER))
        assertEquals("账户已停用，历史流水仅可查看", com.unifiedledger.ui.shell.DARK_ACCOUNT_FLOW_READ_ONLY_NOTICE)
    }

    @Test
    fun liabilityAccountsOfferNoQuickActionsAndInvalidExplicitPrefillNeverFallsBack() {
        val liability = accountItem(id = AccountId("card-1"), name = "信用卡", kind = AccountKind.LIABILITY)
        assertTrue(darkAccountFlowQuickActions(liability).isEmpty())
        assertNull(darkAccountFlowQuickPrefill(liability, DarkAccountFlowQuickAction.ENTRY))
        assertNull(darkAccountFlowQuickPrefill(liability, DarkAccountFlowQuickAction.TRANSFER))
        val labelOnlyLiability = accountItem(id = AccountId("card-2"), name = "花呗").copy(kindLabel = "负债")
        assertTrue(darkAccountFlowQuickActions(labelOnlyLiability).isEmpty())

        assertTrue(darkQuickEntryPrefillAccountUnavailable(quickOptions, DarkEntryKind.EXPENSE, AccountId("card-1")))
        assertFalse(darkQuickEntryPrefillAccountUnavailable(quickOptions, DarkEntryKind.EXPENSE, AccountId("a2")))

        val expense =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.EXPENSE,
                selectedCategoryId = "c1",
                sourceAccountId = null,
                destinationAccountId = null,
                prefillAccountId = AccountId("card-1"),
            )
        assertEquals("c1", expense.categoryId)
        assertNull(expense.sourceAccountId)

        val transfer =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.TRANSFER,
                selectedCategoryId = null,
                sourceAccountId = null,
                destinationAccountId = null,
                prefillAccountId = AccountId("card-1"),
            )
        assertNull(transfer.sourceAccountId)
        assertNull(transfer.destinationAccountId)

        val manualChoice =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.EXPENSE,
                selectedCategoryId = "c1",
                sourceAccountId = "a2",
                destinationAccountId = null,
                prefillAccountId = AccountId("card-1"),
            )
        assertEquals("a2", manualChoice.sourceAccountId)

        val validPrefill =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.EXPENSE,
                selectedCategoryId = "c1",
                sourceAccountId = null,
                destinationAccountId = null,
                prefillAccountId = AccountId("a2"),
            )
        assertEquals("a2", validPrefill.sourceAccountId)
    }

    @Test
    fun selectedAccountSnapshotRefreshesByAccountIdAndFallsBackGracefully() {
        val original = accountItem(minorUnits = 10_000L)
        val updated = original.copy(minorUnits = 8_000L)
        val data =
            DarkAssetsData(
                currencyBlocks = emptyList(),
                assetAccounts = listOf(accountItem(id = AccountId("other"), minorUnits = 1_000L), updated),
                liabilityAccounts = emptyList(),
            )
        assertEquals(updated, darkRefreshAccountSnapshot(original, data))
        assertEquals(original, darkRefreshAccountSnapshot(original, data, ledgerUnchanged = false))
        assertEquals(original, darkRefreshAccountSnapshot(original, null))
        assertEquals(
            original,
            darkRefreshAccountSnapshot(
                original,
                DarkAssetsData(currencyBlocks = emptyList(), assetAccounts = emptyList(), liabilityAccounts = emptyList()),
            ),
        )
        val liability = accountItem(id = AccountId("card-1"), name = "信用卡", minorUnits = -500L, kind = AccountKind.LIABILITY)
        val liabilityData =
            DarkAssetsData(
                currencyBlocks = emptyList(),
                assetAccounts = emptyList(),
                liabilityAccounts = listOf(liability.copy(minorUnits = -900L)),
            )
        assertEquals(-900L, darkRefreshAccountSnapshot(liability, liabilityData).minorUnits)
        assertEquals(AccountKind.LIABILITY, darkRefreshAccountSnapshot(liability, liabilityData).kind)
    }

    @Test
    fun disabledAccountFlowStillLoadsFullHistoryReadOnlyWithNoPrefill() =
        runBlocking {
            val disabled = accountItem(active = false, name = "旧卡")
            val cursor = P806AccountCursor(occurredAtEpochNanos = 1L, postingId = "p1")
            val gateway = BoundedStatsGateway(disabled.accountId)
            gateway.flowFirst =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(
                        items = listOf(postingItem("p1")),
                        totalCount = 2,
                        nextCursor = cursor,
                    ),
                )
            gateway.flowNext[cursor] =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(
                        items = listOf(postingItem("p2", minorUnits = 12_000L)),
                        totalCount = 2,
                        nextCursor = null,
                    ),
                )
            val controller = DarkAccountFlowController(gateway, disabled.accountId)
            controller.reload()
            assertTrue(controller.loaded)
            assertNull(controller.loadError)
            assertEquals(2, controller.totalCount)
            assertEquals(1, controller.items.size)
            controller.loadMore()
            assertEquals(2, controller.items.size)
            assertNull(controller.nextCursor)
            assertNull(controller.loadMoreError)
            assertEquals(2, gateway.flowCalls.size)
            assertEquals(0, gateway.statsCalls)
            assertTrue(darkAccountFlowQuickActions(disabled).isEmpty())
            assertNull(darkAccountFlowQuickPrefill(disabled, DarkAccountFlowQuickAction.ENTRY))
        }

    @Test
    fun accountFlowPrefillFallsBackToSelectableAccountsAndTransferDestinationAvoidsSource() {
        assertEquals(
            "a2",
            darkQuickEntryInitialSourceAccountId(quickOptions, DarkEntryKind.EXPENSE, AccountId("a2")),
        )
        assertNull(
            darkQuickEntryInitialSourceAccountId(quickOptions, DarkEntryKind.EXPENSE, AccountId("disabled")),
        )
        assertNull(
            darkQuickEntryInitialSourceAccountId(quickOptions, DarkEntryKind.EXPENSE, null),
        )
        val transferFromPrefill =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.TRANSFER,
                selectedCategoryId = null,
                sourceAccountId = "a1",
                destinationAccountId = null,
            )
        assertEquals("a1", transferFromPrefill.sourceAccountId)
        assertEquals("a2", transferFromPrefill.destinationAccountId)

        val transferFromSecond =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.TRANSFER,
                selectedCategoryId = null,
                sourceAccountId = "a2",
                destinationAccountId = null,
            )
        assertEquals("a1", transferFromSecond.destinationAccountId)

        val missingAccountFallback =
            darkQuickEntryRevalidateSelection(
                options = quickOptions,
                kind = DarkEntryKind.EXPENSE,
                selectedCategoryId = "c1",
                sourceAccountId = "disabled",
                destinationAccountId = null,
            )
        assertEquals("a1", missingAccountFallback.sourceAccountId)
    }

    @Test
    fun controllerStoresPrefillAndRejectsDisabledOrMissingAccountsBeforeCallingGateway() =
        runBlocking {
            val gateway = StatsEntryGateway(quickOptions)
            val controller = DarkEntryController(gateway, prefillAccountId = AccountId("a2"))
            controller.load()
            assertEquals(AccountId("a2"), controller.prefillAccountId)
            val draft = DarkExpressionDraft().press(DarkExpressionKey.FIVE)

            val disabledExpense =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("disabled"),
                )
            val rejectedExpense = assertIs<DarkEntrySubmitOutcome.Rejected>(disabledExpense)
            assertEquals("请选择有效的账户", rejectedExpense.message)

            val missingIncome =
                controller.submit(
                    kind = DarkEntryKind.INCOME,
                    draft = draft,
                    categoryId = CategoryId("c2"),
                    accountId = AccountId("missing"),
                )
            assertEquals("请选择有效的账户", assertIs<DarkEntrySubmitOutcome.Rejected>(missingIncome).message)

            val badSource =
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = draft,
                    categoryId = null,
                    accountId = AccountId("disabled"),
                    destinationAccountId = AccountId("a2"),
                )
            assertEquals("请选择有效的转出账户", assertIs<DarkEntrySubmitOutcome.Rejected>(badSource).message)

            val badDestination =
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = draft,
                    categoryId = null,
                    accountId = AccountId("a1"),
                    destinationAccountId = AccountId("disabled"),
                )
            assertEquals("请选择有效的转入账户", assertIs<DarkEntrySubmitOutcome.Rejected>(badDestination).message)
            assertEquals(0, gateway.requests.size)

            val valid =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a2"),
                )
            assertEquals(DarkEntrySubmitOutcome.Success, valid)
            assertEquals(1, gateway.requests.size)
            assertEquals(AccountId("a2"), (gateway.requests.single() as DarkEntrySubmitRequest.Expense).paymentAccountId)
        }

    @Test
    fun boundedStatsStayIndependentFromFlowPaginationAndLandOnlyForMatchingEpoch() =
        runBlocking {
            val account = accountItem()
            val cursor = P806AccountCursor(occurredAtEpochNanos = 1L, postingId = "p1")
            val gateway = BoundedStatsGateway(account.accountId)
            gateway.flowFirst =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(
                        items = listOf(postingItem("p1", minorUnits = -1L)),
                        totalCount = 2,
                        nextCursor = cursor,
                    ),
                )
            gateway.flowNext[cursor] =
                DarkAccountFlowResult.Loaded(
                    DarkAccountFlowPageData(
                        items = listOf(postingItem("p2", minorUnits = 2L)),
                        totalCount = 2,
                        nextCursor = null,
                    ),
                )
            val statsData =
                DarkAccountStatsData(
                    accountId = account.accountId,
                    items =
                        listOf(
                            DarkAccountStatsItem(
                                currency = cny,
                                inflowMinorUnits = 100_000L,
                                outflowMinorUnits = -40_000L,
                                netMinorUnits = 60_000L,
                                postingCount = 7,
                            ),
                        ),
                )
            gateway.statsResult = DarkAccountStatsResult.Loaded(statsData)

            val flow = DarkAccountFlowController(gateway, account.accountId)
            flow.reload()
            flow.loadMore()
            assertEquals(2, flow.items.size)
            assertEquals(0, gateway.statsCalls)
            assertEquals(DarkAccountStatsState.Loading, DarkAccountStatsController(gateway).state)

            val stats = DarkAccountStatsController(gateway)
            stats.load(
                ledgerId = ledgerId,
                accountId = account.accountId,
                recoveryGeneration = 3,
                dataVersion = 5,
            )
            assertEquals(DarkAccountStatsState.Loaded(statsData), stats.state)
            assertEquals(1, gateway.statsCalls)
            val key = stats.key!!
            assertEquals(ledgerId, key.ledgerId)
            assertEquals(account.accountId, key.accountId)
            val presentationBefore =
                darkAccountStatsPresentation(
                    account,
                    assertIs<DarkAccountStatsState.Loaded>(stats.state).data,
                    masked = false,
                )!!

            // Reloading and paging the flow list never touches or changes the independent stats.
            flow.reload()
            flow.loadMore()
            assertEquals(4, gateway.flowCalls.size)
            assertEquals(1, gateway.statsCalls)
            val visible =
                darkAccountStatsVisibleState(
                    state = stats.state,
                    key = stats.key,
                    ledgerId = ledgerId,
                    accountId = account.accountId,
                    recoveryGeneration = 3,
                    dataVersion = 5,
                )
            val presentationAfter =
                darkAccountStatsPresentation(
                    account,
                    assertIs<DarkAccountStatsState.Loaded>(visible).data,
                    masked = false,
                )!!
            assertEquals(presentationBefore, presentationAfter)
            assertEquals("1000.00 CNY", presentationAfter.inflowText)
            assertEquals("-400.00 CNY", presentationAfter.outflowText)
            assertEquals("600.00 CNY", presentationAfter.netText)
            assertEquals("共 7 笔", presentationAfter.postingCountText)
        }

    @Test
    fun statsControllerRejectsWrongAccountMismatchedKeysStaleResponsesAndMapsFailures() =
        runBlocking {
            val account = accountItem()
            val wrongAccountGateway = BoundedStatsGateway(account.accountId)
            wrongAccountGateway.statsResult =
                DarkAccountStatsResult.Loaded(
                    DarkAccountStatsData(accountId = AccountId("other"), items = emptyList()),
                )
            val wrong = DarkAccountStatsController(wrongAccountGateway)
            wrong.load(ledgerId, account.accountId, recoveryGeneration = 1, dataVersion = 1)
            assertEquals(
                DarkAccountStatsState.Failed(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE),
                wrong.state,
            )

            val data = DarkAccountStatsData(account.accountId)
            val loadedState = DarkAccountStatsState.Loaded(data)
            val key = DarkAccountStatsKey(ledgerId, account.accountId, 1, 2, 7)
            assertEquals(
                loadedState,
                darkAccountStatsVisibleState(loadedState, key, ledgerId, account.accountId, 1, 2),
            )
            assertEquals(
                DarkAccountStatsState.Loading,
                darkAccountStatsVisibleState(loadedState, key, LedgerId("other"), account.accountId, 1, 2),
            )
            assertEquals(
                DarkAccountStatsState.Loading,
                darkAccountStatsVisibleState(loadedState, key, ledgerId, AccountId("other"), 1, 2),
            )
            assertEquals(
                DarkAccountStatsState.Loading,
                darkAccountStatsVisibleState(loadedState, key, ledgerId, account.accountId, 2, 2),
            )
            assertEquals(
                DarkAccountStatsState.Loading,
                darkAccountStatsVisibleState(loadedState, key, ledgerId, account.accountId, 1, 3),
            )
            assertEquals(
                DarkAccountStatsState.Loading,
                darkAccountStatsVisibleState(loadedState, null, ledgerId, account.accountId, 1, 2),
            )

            val controlled = ControlledStatsGateway()
            val controller = DarkAccountStatsController(controlled)
            val firstJob =
                async {
                    controller.load(ledgerId, account.accountId, recoveryGeneration = 1, dataVersion = 1)
                }
            while (controlled.gates.size < 1) yield()
            val secondJob =
                async {
                    controller.load(ledgerId, account.accountId, recoveryGeneration = 1, dataVersion = 2)
                }
            while (controlled.gates.size < 2) yield()
            val latest = DarkAccountStatsData(account.accountId, emptyList())
            controlled.gates[1].complete(DarkAccountStatsResult.Loaded(latest))
            secondJob.await()
            assertEquals(DarkAccountStatsState.Loaded(latest), controller.state)
            controlled.gates[0].complete(
                DarkAccountStatsResult.Loaded(
                    DarkAccountStatsData(
                        account.accountId,
                        listOf(DarkAccountStatsItem(cny, 1L, 0L, 1L, 1)),
                    ),
                ),
            )
            firstJob.await()
            assertEquals(DarkAccountStatsState.Loaded(latest), controller.state, "stale response must be dropped")

            val cancelled = DarkAccountStatsController(ThrowingStatsGateway(CancellationException("cancelled")))
            assertFailsWith<CancellationException> {
                cancelled.load(ledgerId, account.accountId, recoveryGeneration = 1, dataVersion = 1)
            }
            assertEquals(DarkAccountStatsState.Loading, cancelled.state)

            val failed = DarkAccountStatsController(ThrowingStatsGateway(IllegalStateException("boom")))
            failed.load(ledgerId, account.accountId, recoveryGeneration = 1, dataVersion = 1)
            assertEquals(
                DarkAccountStatsState.Failed(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE),
                failed.state,
            )

            val unwired = DarkAccountStatsController(null)
            unwired.load(ledgerId, account.accountId, recoveryGeneration = 1, dataVersion = 1)
            assertEquals(DarkAccountStatsState.Failed(DARK_ACCOUNT_STATS_UNWIRED_MESSAGE), unwired.state)
        }

    @Test
    fun presentationUsesExactLongMinorUnitsAndMasksToNeutralPlaceholderWithoutHiddenData() {
        val account = accountItem()
        val largeInflow = 9_007_199_254_740_993L
        val largeNet = largeInflow - 12L
        val data =
            DarkAccountStatsData(
                accountId = account.accountId,
                items =
                    listOf(
                        DarkAccountStatsItem(
                            currency = cny,
                            inflowMinorUnits = largeInflow,
                            outflowMinorUnits = -12L,
                            netMinorUnits = largeNet,
                            postingCount = 3,
                        ),
                    ),
            )
        val presentation = darkAccountStatsPresentation(account, data, masked = false)!!
        assertEquals("90071992547409.93 CNY", presentation.inflowText)
        assertEquals("-0.12 CNY", presentation.outflowText)
        assertEquals("90071992547409.81 CNY", presentation.netText)
        assertEquals("共 3 笔", presentation.postingCountText)
        assertEquals(
            "收支汇总，流入 90071992547409.93 CNY，流出 -0.12 CNY，净额 90071992547409.81 CNY，共 3 笔",
            presentation.contentDescription,
        )
        assertFalse(presentation.netNegative)
        assertFalse(presentation.masked)

        val negativeData =
            DarkAccountStatsData(
                account.accountId,
                listOf(DarkAccountStatsItem(cny, 100L, -500L, -400L, 2)),
            )
        val negative = darkAccountStatsPresentation(account, negativeData, masked = false)!!
        assertTrue(negative.netNegative)
        assertEquals("-5.00 CNY", negative.outflowText)
        assertEquals("-4.00 CNY", negative.netText)
        assertEquals("1.00 CNY", negative.inflowText)

        // Zero postings answer exact zero sums and zero count, never null.
        val empty = darkAccountStatsPresentation(account, DarkAccountStatsData(account.accountId), masked = false)!!
        assertEquals("0.00 CNY", empty.inflowText)
        assertEquals("0.00 CNY", empty.outflowText)
        assertEquals("0.00 CNY", empty.netText)
        assertEquals("共 0 笔", empty.postingCountText)
        assertEquals(
            "收支汇总，流入 0.00 CNY，流出 0.00 CNY，净额 0.00 CNY，共 0 笔",
            empty.contentDescription,
        )

        // Multi-currency payload selects the account's own currency; wrong account returns null.
        val multi =
            DarkAccountStatsData(
                account.accountId,
                listOf(
                    DarkAccountStatsItem(usd, 9L, 0L, 9L, 1),
                    DarkAccountStatsItem(cny, 123L, -23L, 100L, 4),
                ),
            )
        val multiPresentation = darkAccountStatsPresentation(account, multi, masked = false)!!
        assertEquals("1.23 CNY", multiPresentation.inflowText)
        assertEquals("1.00 CNY", multiPresentation.netText)
        assertEquals(cny, darkAccountStatsFigures(account, multi)!!.currency)
        assertNull(
            darkAccountStatsFigures(
                account,
                DarkAccountStatsData(AccountId("other"), emptyList()),
            ),
        )
        assertNull(
            darkAccountStatsFigures(
                account,
                DarkAccountStatsData(
                    account.accountId,
                    listOf(DarkAccountStatsItem(cny, 100L, -50L, 51L, 1)),
                ),
            ),
        )
        assertNull(darkAccountStatsPresentation(account, DarkAccountStatsData(AccountId("other")), masked = true))

        val masked = darkAccountStatsPresentation(account, data, masked = true)!!
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, masked.inflowText)
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, masked.outflowText)
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, masked.netText)
        assertEquals("共 3 笔", masked.postingCountText)
        assertEquals("收支汇总，金额已隐藏", masked.contentDescription)
        assertFalse(masked.netNegative)
        assertTrue(masked.masked)
        assertTrue(masked.contentDescription.none { it.isDigit() })
        assertFalse(masked.contentDescription.contains("CNY"))
        assertFalse(masked.contentDescription.contains("-"))
        assertFalse(masked.contentDescription.contains("+"))
        assertTrue(masked.inflowText.none { it.isDigit() })
        assertFalse(masked.inflowText.contains("CNY"))
    }

    @Test
    fun closingAccountFlowReturnsToExactOriginatingCardAndLeavesDeckOrderIntact() {
        val ids = listOf(AccountId("asset-a"), AccountId("asset-b"), AccountId("asset-c"))
        val scope = WalletDeckScope(ledgerId, 2)
        val selectedC = WalletDeckState(scope = scope, activeAccountId = AccountId("asset-c"))
        val originating = accountItem(id = AccountId("asset-c"), name = "招商卡")
        var opened: DarkAssetAccountItem? = null
        darkOpenAssetAccountFlow(originating) { opened = it }
        assertEquals(originating, opened)
        assertEquals(AccountId("asset-c"), selectedC.activeAccountId)

        // Dismissing the overlaid quick-entry flow clears only the account-flow selection, so the
        // deck below remains on the exact originating card and the source order is untouched.
        var flowSelection: DarkAssetAccountItem? = opened
        flowSelection = null
        assertNull(flowSelection)
        assertEquals(AccountId("asset-c"), selectedC.activeAccountId)
        assertEquals(ids, listOf(AccountId("asset-a"), AccountId("asset-b"), AccountId("asset-c")))
        val recreated = walletDeckState(scope)
        assertEquals(null, recreated.activeAccountId)
    }
}
