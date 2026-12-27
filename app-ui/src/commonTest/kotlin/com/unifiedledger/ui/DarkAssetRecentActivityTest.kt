package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DARK_RECENT_ACTIVITY_EMPTY_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECENT_ACTIVITY_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DarkAccountFlowPageData
import com.unifiedledger.ui.shell.DarkAccountFlowResult
import com.unifiedledger.ui.shell.DarkAccountPostingItem
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.DarkAssetRecentActivityController
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.QUIET_AMOUNT_MASK_PLACEHOLDER
import com.unifiedledger.ui.shell.RecentActivityState
import com.unifiedledger.ui.shell.RecentKey
import com.unifiedledger.ui.shell.WalletCardAccount
import com.unifiedledger.ui.shell.WalletDeckAction
import com.unifiedledger.ui.shell.WalletDeckScope
import com.unifiedledger.ui.shell.WalletDeckState
import com.unifiedledger.ui.shell.darkRecentActivityRowPresentation
import com.unifiedledger.ui.shell.darkRecentActivityTitle
import com.unifiedledger.ui.shell.darkRecentActivityVisibleState
import com.unifiedledger.ui.shell.walletDeckHitAction
import com.unifiedledger.ui.shell.walletDeckHitTargetAtHeader
import com.unifiedledger.ui.shell.walletDeckLayout
import com.unifiedledger.ui.shell.walletDeckReconcile
import com.unifiedledger.ui.shell.walletDeckSelectAccount
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkAssetRecentActivityTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val ledgerId = LedgerId("ledger-recent-test")
    private val accountA = AccountId("account-a")
    private val accountB = AccountId("account-b")
    private val accountC = AccountId("account-c")

    private abstract class StubRecentGateway : DarkLedgerReadGateway {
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

    private class ScriptedRecentGateway : StubRecentGateway() {
        val calls = mutableListOf<Pair<AccountId, P806AccountCursor?>>()
        val responses = mutableMapOf<AccountId, suspend () -> DarkAccountFlowResult>()

        override suspend fun loadAccountFlow(
            accountId: AccountId,
            cursor: P806AccountCursor?,
        ): DarkAccountFlowResult {
            calls += accountId to cursor
            val response = responses[accountId] ?: return DarkAccountFlowResult.Unavailable("missing scripted response")
            return response()
        }
    }

    private fun posting(
        transactionId: String,
        postingId: String,
        minorUnits: Long = -3_580L,
        occurredAt: String = "2026-03-15T02:00:00Z",
        title: String = "工作午餐",
    ): DarkAccountPostingItem =
        DarkAccountPostingItem(
            postingId = PostingId(postingId),
            transactionId = TransactionId(transactionId),
            occurredAt = Instant.parse(occurredAt),
            dateText = occurredAt.substringBefore("T"),
            title = title,
            kindLabel = "支出",
            minorUnits = minorUnits,
            currency = cny,
        )

    private fun loaded(
        items: List<DarkAccountPostingItem>,
        totalCount: Int = items.size,
    ): DarkAccountFlowResult = DarkAccountFlowResult.Loaded(DarkAccountFlowPageData(items, totalCount, null))

    private fun accountCard(
        accountId: AccountId,
        name: String,
        minorUnits: Long = 100_000L,
    ): WalletCardAccount =
        WalletCardAccount(
            account =
                DarkAssetAccountItem(
                    accountId = accountId,
                    name = name,
                    kindLabel = "资产",
                    active = true,
                    currency = cny,
                    minorUnits = minorUnits,
                ),
            kind = AccountKind.ASSET,
        )

    @Test
    fun slowAccountAResponseAfterFastAccountBLeavesBsHeaderAndRowsConsistent() =
        runBlocking {
            val aStarted = CompletableDeferred<Unit>()
            val releaseA = CompletableDeferred<Unit>()
            val aRows = listOf(posting("tx-a", "p-a", minorUnits = -1_000L, title = "甲的交易"))
            val bRows = listOf(posting("tx-b", "p-b", minorUnits = -2_000L, title = "乙的交易"))
            val gateway = ScriptedRecentGateway()
            gateway.responses[accountA] = {
                aStarted.complete(Unit)
                releaseA.await()
                loaded(aRows)
            }
            gateway.responses[accountB] = { loaded(bRows) }
            val controller = DarkAssetRecentActivityController(gateway)

            val cards = listOf(accountCard(accountA, "甲卡"), accountCard(accountB, "乙卡"))
            val scope = WalletDeckScope(ledgerId = ledgerId, recoveryGeneration = 2)
            var deckState = walletDeckReconcile(WalletDeckState(scope, accountA), scope, cards)
            assertEquals(accountA, walletDeckLayout(cards, deckState.activeAccountId).main?.account?.accountId)

            val loadA = launch { controller.load(ledgerId, accountA, recoveryGeneration = 2, dataVersion = 5) }
            aStarted.await()
            assertEquals(RecentActivityState.Loading, controller.state)
            assertEquals(accountA, controller.key?.accountId)

            val layoutA = walletDeckLayout(cards, deckState.activeAccountId)
            val targetB = walletDeckHitTargetAtHeader(layoutA, layoutA.headers.single().topDp)!!
            val actionB = assertIs<WalletDeckAction.SelectAccount>(walletDeckHitAction(targetB))
            deckState = walletDeckReconcile(walletDeckSelectAccount(deckState, actionB.accountId), scope, cards)
            controller.load(ledgerId, actionB.accountId, recoveryGeneration = 2, dataVersion = 5)

            val layoutB = walletDeckLayout(cards, deckState.activeAccountId)
            assertEquals(accountB, layoutB.main?.account?.accountId)
            assertEquals("乙卡", layoutB.main?.account?.name)
            assertEquals(RecentActivityState.Rows(bRows), controller.state)
            assertEquals(accountB, controller.key?.accountId)
            val keyAfterB = controller.key!!
            assertTrue(keyAfterB.requestSequence > 1)

            releaseA.complete(Unit)
            loadA.join()
            assertEquals(RecentActivityState.Rows(bRows), controller.state)
            assertEquals(keyAfterB, controller.key)
            assertEquals(accountB, deckState.activeAccountId)
            assertEquals(
                listOf<Pair<AccountId, P806AccountCursor?>>(accountA to null, accountB to null),
                gateway.calls,
            )
        }

    @Test
    fun accountBFailureShowsRetryMessageAndNeverSurfacesAccountATransactions() =
        runBlocking {
            val aStarted = CompletableDeferred<Unit>()
            val releaseA = CompletableDeferred<Unit>()
            val aRows = listOf(posting("tx-a", "p-a", title = "甲的交易"))
            val bRows = listOf(posting("tx-b", "p-b", title = "乙的交易"))
            val gateway = ScriptedRecentGateway()
            gateway.responses[accountA] = {
                aStarted.complete(Unit)
                releaseA.await()
                loaded(aRows)
            }
            gateway.responses[accountB] = { DarkAccountFlowResult.Unavailable("boom") }
            val controller = DarkAssetRecentActivityController(gateway)

            val loadA = launch { controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1) }
            aStarted.await()
            controller.load(ledgerId, accountB, recoveryGeneration = 0, dataVersion = 1)
            val failed = assertIs<RecentActivityState.Failed>(controller.state)
            assertEquals(DARK_RECENT_ACTIVITY_FAILED_MESSAGE, failed.reason)
            assertEquals("最近变动读取失败 · 重试", failed.reason)
            assertEquals(accountB, controller.key?.accountId)
            val failedKey = controller.key!!

            releaseA.complete(Unit)
            loadA.join()
            val afterA = assertIs<RecentActivityState.Failed>(controller.state)
            assertEquals(failedKey, controller.key)
            assertEquals(DARK_RECENT_ACTIVITY_FAILED_MESSAGE, afterA.reason)
            assertFalse(controller.state is RecentActivityState.Rows)
            assertFalse(controller.state is RecentActivityState.Empty)

            gateway.responses[accountB] = { loaded(bRows) }
            controller.load(ledgerId, accountB, recoveryGeneration = 0, dataVersion = 1)
            assertEquals(RecentActivityState.Rows(bRows), controller.state)
            val recoveredKey = controller.key!!
            assertEquals(accountB, recoveredKey.accountId)
            assertTrue(recoveredKey.requestSequence > failedKey.requestSequence)
            assertEquals(
                listOf<Pair<AccountId, P806AccountCursor?>>(accountA to null, accountB to null, accountB to null),
                gateway.calls,
            )
        }

    @Test
    fun switchingFromLoadedAToSlowFailingBImmediatelyClearsThePreviousRows() =
        runBlocking {
            val aRows = listOf(posting("tx-a", "p-a", title = "甲的交易"))
            val gateway = ScriptedRecentGateway()
            gateway.responses[accountA] = { loaded(aRows) }
            val controller = DarkAssetRecentActivityController(gateway)
            controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1)
            assertEquals(RecentActivityState.Rows(aRows), controller.state)

            val bStarted = CompletableDeferred<Unit>()
            val releaseB = CompletableDeferred<Unit>()
            gateway.responses[accountB] = {
                bStarted.complete(Unit)
                releaseB.await()
                DarkAccountFlowResult.Unavailable("boom")
            }
            val loadB = launch { controller.load(ledgerId, accountB, recoveryGeneration = 0, dataVersion = 1) }
            bStarted.await()
            assertEquals(RecentActivityState.Loading, controller.state)
            assertEquals(accountB, controller.key?.accountId)
            assertEquals(
                RecentActivityState.Loading,
                darkRecentActivityVisibleState(
                    state = controller.state,
                    key = controller.key,
                    ledgerId = ledgerId,
                    accountId = accountB,
                    recoveryGeneration = 0,
                    dataVersion = 1,
                ),
            )
            releaseB.complete(Unit)
            loadB.join()
            assertEquals(RecentActivityState.Failed(DARK_RECENT_ACTIVITY_FAILED_MESSAGE), controller.state)
            assertFalse(controller.state is RecentActivityState.Rows)

            gateway.responses[accountB] = { loaded(listOf(posting("tx-b", "p-b", title = "乙的交易"))) }
            controller.load(ledgerId, accountB, recoveryGeneration = 0, dataVersion = 1)
            val recovered = assertIs<RecentActivityState.Rows>(controller.state)
            assertEquals(listOf(PostingId("p-b")), recovered.rows.map { it.postingId })
        }

    @Test
    fun visibleStateGuardRejectsRowsFromAnotherAccountLedgerGenerationOrDataVersion() {
        val aRows = listOf(posting("tx-a", "p-a", title = "甲的交易"))
        val key = RecentKey(ledgerId, accountA, recoveryGeneration = 2, dataVersion = 5, requestSequence = 3)
        val rows = RecentActivityState.Rows(aRows)
        assertEquals(rows, darkRecentActivityVisibleState(rows, key, ledgerId, accountA, 2, 5))
        assertEquals(RecentActivityState.Loading, darkRecentActivityVisibleState(rows, key, ledgerId, accountB, 2, 5))
        assertEquals(RecentActivityState.Loading, darkRecentActivityVisibleState(rows, key, LedgerId("other"), accountA, 2, 5))
        assertEquals(RecentActivityState.Loading, darkRecentActivityVisibleState(rows, key, ledgerId, accountA, 3, 5))
        assertEquals(RecentActivityState.Loading, darkRecentActivityVisibleState(rows, key, ledgerId, accountA, 2, 6))
        assertEquals(RecentActivityState.Loading, darkRecentActivityVisibleState(rows, key, ledgerId, null, 2, 5))
        assertEquals(RecentActivityState.Loading, darkRecentActivityVisibleState(rows, null, ledgerId, accountA, 2, 5))

        assertTrue(key.matches(ledgerId, accountA, recoveryGeneration = 2, dataVersion = 5))
        assertFalse(key.matches(LedgerId("other"), accountA, recoveryGeneration = 2, dataVersion = 5))
        assertFalse(key.matches(ledgerId, accountB, recoveryGeneration = 2, dataVersion = 5))
        assertFalse(key.matches(ledgerId, accountA, recoveryGeneration = 3, dataVersion = 5))
        assertFalse(key.matches(ledgerId, accountA, recoveryGeneration = 2, dataVersion = 6))
    }

    @Test
    fun cancellingAnInFlightLoadNeverPublishesItsRowsAndALaterLoadStillWorks() =
        runBlocking {
            val aStarted = CompletableDeferred<Unit>()
            val releaseA = CompletableDeferred<Unit>()
            val aRows = listOf(posting("tx-a", "p-a", title = "甲的交易"))
            val bRows = listOf(posting("tx-b", "p-b", title = "乙的交易"))
            val gateway = ScriptedRecentGateway()
            gateway.responses[accountA] = {
                aStarted.complete(Unit)
                releaseA.await()
                loaded(aRows)
            }
            gateway.responses[accountB] = { loaded(bRows) }
            val controller = DarkAssetRecentActivityController(gateway)

            val loadA = launch { controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1) }
            aStarted.await()
            loadA.cancelAndJoin()
            assertTrue(loadA.isCancelled)
            assertEquals(RecentActivityState.Loading, controller.state)
            assertFalse(controller.state is RecentActivityState.Rows)
            assertEquals(accountA, controller.key?.accountId)

            controller.load(ledgerId, accountB, recoveryGeneration = 0, dataVersion = 1)
            assertEquals(RecentActivityState.Rows(bRows), controller.state)
            assertEquals(accountB, controller.key?.accountId)
            assertEquals(
                listOf<Pair<AccountId, P806AccountCursor?>>(accountA to null, accountB to null),
                gateway.calls,
            )
        }

    @Test
    fun overlappingRequestsForTheSameIdentityKeepOnlyTheNewerRequestSequence() =
        runBlocking {
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val firstRows = listOf(posting("tx-first", "p-first", title = "旧结果"))
            val secondRows = listOf(posting("tx-second", "p-second", title = "新结果"))
            val gateway = ScriptedRecentGateway()
            var callCount = 0
            gateway.responses[accountA] = {
                callCount += 1
                if (callCount == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    loaded(firstRows)
                } else {
                    loaded(secondRows)
                }
            }
            val controller = DarkAssetRecentActivityController(gateway)

            val firstLoad = launch { controller.load(ledgerId, accountA, recoveryGeneration = 2, dataVersion = 5) }
            firstStarted.await()
            val firstKey = controller.key!!
            assertEquals(accountA, firstKey.accountId)
            assertEquals(2, firstKey.recoveryGeneration)
            assertEquals(5, firstKey.dataVersion)
            assertEquals(RecentActivityState.Loading, controller.state)

            controller.load(ledgerId, accountA, recoveryGeneration = 2, dataVersion = 5)
            val secondKey = controller.key!!
            assertEquals(accountA, secondKey.accountId)
            assertEquals(2, secondKey.recoveryGeneration)
            assertEquals(5, secondKey.dataVersion)
            assertTrue(secondKey.requestSequence > firstKey.requestSequence)
            assertEquals(RecentActivityState.Rows(secondRows), controller.state)

            releaseFirst.complete(Unit)
            firstLoad.join()
            assertEquals(RecentActivityState.Rows(secondRows), controller.state)
            assertEquals(secondKey, controller.key)
            assertEquals(2, gateway.calls.size)
            assertTrue(gateway.calls.all { it.first == accountA && it.second == null })
        }

    @Test
    fun rowsKeepOnlyTopTwoAndUsePostingIdAsIdentityNotTransactionId() =
        runBlocking {
            val first = posting("tx-shared", "posting-1", occurredAt = "2026-03-16T02:00:00Z", title = "第一笔")
            val second = posting("tx-shared", "posting-2", minorUnits = 5_000L, occurredAt = "2026-03-15T02:00:00Z", title = "第二笔")
            val third = posting("tx-3", "posting-3", occurredAt = "2026-03-14T02:00:00Z", title = "第三笔")
            val gateway = ScriptedRecentGateway()
            gateway.responses[accountA] = { loaded(listOf(first, second, third), totalCount = 3) }
            val controller = DarkAssetRecentActivityController(gateway)
            controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1)

            val rows = assertIs<RecentActivityState.Rows>(controller.state).rows
            assertEquals(listOf(PostingId("posting-1"), PostingId("posting-2")), rows.map { it.postingId })
            assertEquals(listOf(TransactionId("tx-shared"), TransactionId("tx-shared")), rows.map { it.transactionId })
            assertEquals(listOf("2026-03-16", "2026-03-15"), rows.map { it.dateText })
            val presentations = rows.map { darkRecentActivityRowPresentation(it, privacyHidden = false) }
            assertEquals(listOf("posting-1", "posting-2"), presentations.map { it.postingId.value })
            assertEquals(listOf(TransactionId("tx-shared"), TransactionId("tx-shared")), presentations.map { it.transactionId })
            assertEquals(listOf<Pair<AccountId, P806AccountCursor?>>(accountA to null), gateway.calls)
            assertNull(gateway.calls.single().second)
        }

    @Test
    fun emptyPageShowsEmptyStateAndADataVersionRefreshReplacesOldRows() =
        runBlocking {
            val gateway = ScriptedRecentGateway()
            gateway.responses[accountA] = { loaded(emptyList()) }
            val controller = DarkAssetRecentActivityController(gateway)
            controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1)
            assertEquals(RecentActivityState.Empty, controller.state)
            assertEquals("还没有变动", DARK_RECENT_ACTIVITY_EMPTY_MESSAGE)

            gateway.responses[accountA] = { loaded(listOf(posting("tx-a", "p-a"))) }
            controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 2)
            val rows = assertIs<RecentActivityState.Rows>(controller.state).rows
            assertEquals(1, rows.size)
            assertEquals(2, controller.key?.dataVersion)
            assertEquals(2, controller.key?.requestSequence)
        }

    @Test
    fun missingGatewayAndThrowingGatewayFailClosedWithTheRetryReason() =
        runBlocking {
            val noGateway = DarkAssetRecentActivityController(gateway = null)
            noGateway.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1)
            assertEquals(RecentActivityState.Failed(DARK_RECENT_ACTIVITY_FAILED_MESSAGE), noGateway.state)
            assertFalse(noGateway.state is RecentActivityState.Rows)

            val throwing = ScriptedRecentGateway()
            throwing.responses[accountA] = { throw IllegalStateException("read blew up") }
            val controller = DarkAssetRecentActivityController(throwing)
            controller.load(ledgerId, accountA, recoveryGeneration = 0, dataVersion = 1)
            assertEquals(RecentActivityState.Failed(DARK_RECENT_ACTIVITY_FAILED_MESSAGE), controller.state)
        }

    @Test
    fun privacyHiddenMasksAmountTextAndAccessibilityDescription() {
        val item = posting("tx-a", "p-a", minorUnits = -3_580L, title = "工作午餐")
        val visible = darkRecentActivityRowPresentation(item, privacyHidden = false)
        assertEquals("-35.80 CNY", visible.amountText)
        assertTrue(visible.contentDescription.contains("-35.80 CNY"))
        assertTrue(visible.contentDescription.contains("工作午餐"))
        assertTrue(visible.negative)
        assertEquals(PostingId("p-a"), visible.postingId)
        assertEquals(TransactionId("tx-a"), visible.transactionId)

        val hidden = darkRecentActivityRowPresentation(item, privacyHidden = true)
        assertFalse(hidden.amountText.contains("35.80"))
        assertFalse(hidden.amountText.contains("3580"))
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, hidden.amountText)
        assertEquals("••••", hidden.amountText)
        assertFalse(hidden.amountText.contains("-"))
        assertFalse(hidden.amountText.contains("+"))
        assertFalse(hidden.contentDescription.contains("35.80"))
        assertFalse(hidden.contentDescription.contains("CNY"))
        assertTrue(hidden.contentDescription.contains("金额已隐藏"))
        assertFalse(hidden.negative)
        assertEquals(PostingId("p-a"), hidden.postingId)
        assertEquals(TransactionId("tx-a"), hidden.transactionId)

        val bank =
            DarkAssetAccountItem(
                accountId = accountC,
                name = "银行卡",
                kindLabel = "资产",
                active = true,
                currency = cny,
                minorUnits = 100_000L,
            )
        assertEquals("最近变动 · 银行卡", darkRecentActivityTitle(bank))
        assertEquals("最近变动 · 旧卡（已停用）", darkRecentActivityTitle(bank.copy(name = "旧卡", active = false)))
    }

    @Test
    fun privacyHiddenRecentRowsUseTheSameDirectionFreeAmountTextColorAndSemantics() {
        val negative =
            darkRecentActivityRowPresentation(
                posting("tx-neg", "p-neg", minorUnits = -3_580L, title = "同一笔"),
                privacyHidden = true,
            )
        val positive =
            darkRecentActivityRowPresentation(
                posting("tx-pos", "p-pos", minorUnits = 5_000L, title = "同一笔"),
                privacyHidden = true,
            )
        val zero =
            darkRecentActivityRowPresentation(
                posting("tx-zero", "p-zero", minorUnits = 0L, title = "同一笔"),
                privacyHidden = true,
            )
        val rows = listOf(negative, positive, zero)
        rows.forEach { presentation ->
            assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, presentation.amountText)
            assertTrue(presentation.amountText.none { it.isDigit() })
            assertFalse(presentation.amountText.startsWith("-"))
            assertFalse(presentation.amountText.startsWith("+"))
            assertFalse(presentation.negative)
            assertEquals("同一笔，2026-03-15，支出，金额已隐藏", presentation.contentDescription)
            val amountPart = presentation.contentDescription.substringAfterLast("，")
            assertEquals("金额已隐藏", amountPart)
            assertTrue(amountPart.none { it.isDigit() })
            assertFalse(amountPart.contains("-"))
            assertFalse(amountPart.contains("+"))
        }
        assertEquals(1, rows.map { it.amountText }.toSet().size)
        assertEquals(1, rows.map { it.contentDescription }.toSet().size)
        assertEquals(1, rows.map { it.negative }.toSet().size)
        assertEquals(negative.amountText, positive.amountText)
        assertEquals(negative.amountText, zero.amountText)
        assertEquals(negative.contentDescription, positive.contentDescription)
        assertEquals(negative.contentDescription, zero.contentDescription)
    }
}
