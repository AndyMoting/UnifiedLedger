package com.unifiedledger.ui

import androidx.compose.runtime.saveable.SaverScope
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.DarkAssetsData
import com.unifiedledger.ui.shell.DarkAssetsSnapshot
import com.unifiedledger.ui.shell.WALLET_DECK_HEADER_PEEK_DP
import com.unifiedledger.ui.shell.WALLET_DECK_MAIN_CARD_HEIGHT_DP
import com.unifiedledger.ui.shell.WALLET_DECK_MAX_VISIBLE_CARDS
import com.unifiedledger.ui.shell.WalletCardAccount
import com.unifiedledger.ui.shell.WalletDeckAction
import com.unifiedledger.ui.shell.WalletDeckHitTargetKind
import com.unifiedledger.ui.shell.WalletDeckScope
import com.unifiedledger.ui.shell.WalletDeckState
import com.unifiedledger.ui.shell.darkAssetsSnapshotIsCurrent
import com.unifiedledger.ui.shell.walletDeckActiveHeaderTarget
import com.unifiedledger.ui.shell.walletDeckAllAccountRows
import com.unifiedledger.ui.shell.walletDeckCustomizeTarget
import com.unifiedledger.ui.shell.walletDeckHitAction
import com.unifiedledger.ui.shell.walletDeckHitTargetAtHeader
import com.unifiedledger.ui.shell.walletDeckLayout
import com.unifiedledger.ui.shell.walletDeckMainBodyTarget
import com.unifiedledger.ui.shell.walletDeckReconcile
import com.unifiedledger.ui.shell.walletDeckReconcileAssetsSnapshot
import com.unifiedledger.ui.shell.walletDeckSavedStateFromValues
import com.unifiedledger.ui.shell.walletDeckSavedStateToValues
import com.unifiedledger.ui.shell.walletDeckSelectAccount
import com.unifiedledger.ui.shell.walletDeckStateSaver
import com.unifiedledger.ui.shell.walletDeckVisibleCardCap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalletDeckSelectionTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val scope = WalletDeckScope(ledgerId = LedgerId("ledger-1"), recoveryGeneration = 0)

    private fun card(
        id: String,
        name: String = id,
        active: Boolean = true,
        minorUnits: Long = 100_000L,
    ): WalletCardAccount =
        WalletCardAccount(
            account =
                DarkAssetAccountItem(
                    accountId = AccountId(id),
                    name = name,
                    kindLabel = "资产",
                    active = active,
                    currency = cny,
                    minorUnits = minorUnits,
                ),
            kind = AccountKind.ASSET,
        )

    private fun List<WalletCardAccount>.ids(): List<AccountId> = map { it.account.accountId }

    private fun names(vararg ids: String): List<WalletCardAccount> = ids.map { card(it) }

    private fun assetData(accounts: List<WalletCardAccount>): DarkAssetsData =
        DarkAssetsData(
            currencyBlocks = emptyList(),
            assetAccounts = accounts.map { it.account },
            liabilityAccounts = emptyList(),
        )

    private fun select(
        accounts: List<WalletCardAccount>,
        fromActiveId: AccountId,
        selectId: AccountId,
    ): WalletDeckState {
        val initial = walletDeckReconcile(WalletDeckState(scope, fromActiveId), scope, accounts)
        val selected = walletDeckSelectAccount(initial, selectId)
        return walletDeckReconcile(selected, scope, accounts)
    }

    @Test
    fun zeroAccountsHaveNoMainCardNoHeadersAndNoHitTargets() {
        val layout = walletDeckLayout(emptyList(), AccountId("a"))
        assertNull(layout.main)
        assertTrue(layout.headers.isEmpty())
        assertTrue(layout.hidden.isEmpty())
        assertTrue(layout.visibleCards.isEmpty())
        assertEquals(0, layout.totalHeightDp)
        assertNull(layout.expandAllTarget)
        assertNull(walletDeckHitTargetAtHeader(layout, 0))

        val state = walletDeckReconcile(WalletDeckState(scope, AccountId("a")), scope, emptyList())
        assertNull(state.activeAccountId)
        assertNull(walletDeckLayout(emptyList(), state.activeAccountId).main)
    }

    @Test
    fun oneAccountShowsOnlyTheFullMainCardWithoutAnExpandAllAction() {
        val accounts = names("a")
        val layout = walletDeckLayout(accounts, null)
        assertEquals(AccountId("a"), layout.main?.account?.accountId)
        assertTrue(layout.headers.isEmpty())
        assertTrue(layout.hidden.isEmpty())
        assertEquals(listOf(AccountId("a")), layout.visibleCards.ids())
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP, layout.totalHeightDp)
        assertNull(layout.expandAllTarget)
        assertNull(walletDeckHitTargetAtHeader(layout, 0))
        assertNull(walletDeckHitTargetAtHeader(layout, WALLET_DECK_MAIN_CARD_HEIGHT_DP))
        val rows = walletDeckAllAccountRows(layout)
        assertEquals(1, rows.size)
        assertTrue(rows.single().contentDescription.contains("当前主卡"))
    }

    @Test
    fun twoAccountsClickingTheExposedHeaderSelectsItAndPutsItOnTop() {
        val accounts = names("a", "b")
        var state = walletDeckReconcile(WalletDeckState(scope), scope, accounts)
        assertEquals(AccountId("a"), state.activeAccountId)

        val layoutA = walletDeckLayout(accounts, state.activeAccountId)
        assertEquals(listOf(AccountId("a")), listOfNotNull(layoutA.main?.account?.accountId))
        val slotB = layoutA.headers.single()
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP, slotB.topDp)
        assertEquals(AccountId("b"), slotB.item.account.accountId)
        val targetB = walletDeckHitTargetAtHeader(layoutA, slotB.topDp)
        assertEquals(AccountId("b"), targetB?.accountId)
        assertEquals(WalletDeckAction.SelectAccount(AccountId("b")), walletDeckHitAction(targetB!!))

        state = walletDeckReconcile(walletDeckSelectAccount(state, targetB.accountId!!), scope, accounts)
        assertEquals(AccountId("b"), state.activeAccountId)
        val layoutB = walletDeckLayout(accounts, state.activeAccountId)
        assertEquals(listOf(AccountId("b"), AccountId("a")), layoutB.displayOrder.ids())
        assertEquals(listOf(AccountId("b")), listOfNotNull(layoutB.main?.account?.accountId))
        assertEquals(listOf(AccountId("a")), layoutB.headers.map { it.item.account.accountId })
        assertEquals(listOf(AccountId("a"), AccountId("b")), accounts.ids())
    }

    @Test
    fun selectingTheMiddleCardPromotesItToTheTopWhileRemainingHeadersKeepTheirSourceOrder() {
        val accounts = names("a", "b", "c", "d")
        val before = walletDeckLayout(accounts, AccountId("a"))
        val slotC = before.headers.first { it.item.account.accountId == AccountId("c") }
        val targetC = walletDeckHitTargetAtHeader(before, slotC.topDp)
        assertEquals(AccountId("c"), targetC?.accountId)

        val stateC = select(accounts, AccountId("a"), targetC!!.accountId!!)
        assertEquals(AccountId("c"), stateC.activeAccountId)
        val layout = walletDeckLayout(accounts, stateC.activeAccountId)
        assertEquals(AccountId("c"), layout.main?.account?.accountId)
        assertEquals(listOf(AccountId("a"), AccountId("b"), AccountId("d")), layout.headers.map { it.item.account.accountId })
        assertEquals(listOf(AccountId("c"), AccountId("a"), AccountId("b"), AccountId("d")), layout.displayOrder.ids())
        assertEquals(listOf(AccountId("a"), AccountId("b"), AccountId("c"), AccountId("d")), accounts.ids())
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP, layout.headers.first().topDp)
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP + WALLET_DECK_HEADER_PEEK_DP, layout.headers[1].topDp)
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP + 2 * WALLET_DECK_HEADER_PEEK_DP, layout.headers[2].topDp)
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP + 3 * WALLET_DECK_HEADER_PEEK_DP, layout.totalHeightDp)
    }

    @Test
    fun eachHeaderTopAndBottomEdgeHitsOnlyItsOwnStableAccount() {
        val accounts = names("a", "b", "c", "d")
        val state = select(accounts, AccountId("a"), AccountId("c"))
        val layout = walletDeckLayout(accounts, state.activeAccountId)
        assertNull(walletDeckHitTargetAtHeader(layout, 0))
        assertNull(walletDeckHitTargetAtHeader(layout, WALLET_DECK_MAIN_CARD_HEIGHT_DP - 1))
        for (slot in layout.headers) {
            val top = walletDeckHitTargetAtHeader(layout, slot.topDp)
            val bottomEdge = walletDeckHitTargetAtHeader(layout, slot.bottomDp - 1)
            assertEquals(slot.item.account.accountId, top?.accountId)
            assertEquals(slot.item.account.accountId, bottomEdge?.accountId)
            assertEquals(WalletDeckHitTargetKind.HEADER, top?.kind)
            assertEquals(WalletDeckHitTargetKind.HEADER, bottomEdge?.kind)
            assertTrue(top!!.contentDescription.contains(slot.item.account.displayName))
            for (y in listOf(slot.topDp, slot.bottomDp - 1)) {
                val target = walletDeckHitTargetAtHeader(layout, y)!!
                val next = walletDeckReconcile(walletDeckSelectAccount(state, target.accountId!!), scope, accounts)
                assertEquals(slot.item.account.accountId, next.activeAccountId)
            }
        }
        assertNull(walletDeckHitTargetAtHeader(layout, layout.totalHeightDp))
    }

    @Test
    fun sevenAccountsShowTheMainCardAndSixHeadersWithinTheVisibleCap() {
        val accounts = names("a", "b", "c", "d", "e", "f", "g")
        val state = select(accounts, AccountId("a"), AccountId("d"))
        val layout = walletDeckLayout(accounts, state.activeAccountId)
        assertEquals(AccountId("d"), layout.main?.account?.accountId)
        assertEquals(6, layout.headers.size)
        assertEquals(WALLET_DECK_MAX_VISIBLE_CARDS, layout.visibleCards.size)
        assertTrue(layout.hidden.isEmpty())
        assertEquals(
            listOf(AccountId("a"), AccountId("b"), AccountId("c"), AccountId("e"), AccountId("f"), AccountId("g")),
            layout.headers.map { it.item.account.accountId },
        )
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP + 6 * WALLET_DECK_HEADER_PEEK_DP, layout.totalHeightDp)
        assertTrue(layout.expandAllTarget != null)
    }

    @Test
    fun eightAccountsHideTheOverflowAndTheFullListPromotesTheEighthCard() {
        val accounts = names("a", "b", "c", "d", "e", "f", "g", "h")
        var state = walletDeckReconcile(WalletDeckState(scope, AccountId("a")), scope, accounts)
        val layoutA = walletDeckLayout(accounts, state.activeAccountId)
        assertEquals(7, layoutA.visibleCards.size)
        assertEquals(
            listOf(AccountId("a"), AccountId("b"), AccountId("c"), AccountId("d"), AccountId("e"), AccountId("f"), AccountId("g")),
            layoutA.visibleCards.ids(),
        )
        assertEquals(listOf(AccountId("h")), layoutA.hidden.ids())
        assertEquals(8, layoutA.allAccounts.size)
        assertNull(walletDeckHitTargetAtHeader(layoutA, layoutA.totalHeightDp))
        assertNull(walletDeckHitTargetAtHeader(layoutA, layoutA.totalHeightDp + WALLET_DECK_HEADER_PEEK_DP))
        assertTrue(layoutA.headers.none { it.item.account.accountId == AccountId("h") })

        val allRows = walletDeckAllAccountRows(layoutA)
        assertEquals(8, allRows.size)
        val eighthTarget = allRows.single { it.accountId == AccountId("h") }
        assertEquals(WalletDeckAction.SelectAccount(AccountId("h")), walletDeckHitAction(eighthTarget))
        state = walletDeckReconcile(walletDeckSelectAccount(state, eighthTarget.accountId!!), scope, accounts)
        assertEquals(AccountId("h"), state.activeAccountId)
        val layoutH = walletDeckLayout(accounts, state.activeAccountId)
        assertEquals(AccountId("h"), layoutH.main?.account?.accountId)
        assertEquals(
            listOf(AccountId("a"), AccountId("b"), AccountId("c"), AccountId("d"), AccountId("e"), AccountId("f")),
            layoutH.headers.map { it.item.account.accountId },
        )
        assertEquals(listOf(AccountId("g")), layoutH.hidden.ids())
        assertEquals(listOf("h", "a", "b", "c", "d", "e", "f"), layoutH.displayOrder.map { it.account.accountId.value })
        assertEquals(names("a", "b", "c", "d", "e", "f", "g", "h").ids(), accounts.ids())

        val reopened = walletDeckReconcile(state, scope, accounts)
        assertEquals(AccountId("h"), reopened.activeAccountId)
        assertEquals(AccountId("h"), walletDeckLayout(accounts, reopened.activeAccountId).main?.account?.accountId)
        assertEquals(8, walletDeckAllAccountRows(walletDeckLayout(accounts, reopened.activeAccountId)).size)
    }

    @Test
    fun smallerVisibleBudgetCollapsesInactiveCardsAndKeepsThemInTheFullList() {
        val accounts = names("a", "b", "c", "d", "e")
        val layout = walletDeckLayout(accounts, AccountId("c"), maxVisibleCards = 3)
        assertEquals(AccountId("c"), layout.main?.account?.accountId)
        assertEquals(listOf(AccountId("a"), AccountId("b")), layout.headers.map { it.item.account.accountId })
        assertEquals(listOf(AccountId("d"), AccountId("e")), layout.hidden.ids())
        assertEquals(3, layout.visibleCards.size)
        assertEquals(5, layout.allAccounts.size)
        assertNull(walletDeckHitTargetAtHeader(layout, layout.totalHeightDp))
        val allRows = walletDeckAllAccountRows(layout)
        assertEquals(5, allRows.size)
        assertEquals(WalletDeckAction.SelectAccount(AccountId("e")), walletDeckHitAction(allRows.single { it.accountId == AccountId("e") }))
    }

    @Test
    fun measuredDeckHeightAdaptsTheVisibleCardBudgetAndCapsAtSeven() {
        assertEquals(WALLET_DECK_MAX_VISIBLE_CARDS, walletDeckVisibleCardCap(null))
        assertEquals(WALLET_DECK_MAX_VISIBLE_CARDS, walletDeckVisibleCardCap(1000))
        val medium = walletDeckVisibleCardCap(400, accountCount = 8)
        assertEquals(3, medium)
        assertTrue(medium in 1 until WALLET_DECK_MAX_VISIBLE_CARDS)
        assertTrue(medium < walletDeckVisibleCardCap(400))
        assertEquals(1, walletDeckVisibleCardCap(200))

        val accounts = names("a", "b", "c", "d", "e", "f", "g", "h")
        val layout =
            walletDeckLayout(
                accounts = accounts,
                activeAccountId = AccountId("a"),
                maxVisibleCards = medium,
                availableHeightDp = 400,
            )
        assertEquals(medium, layout.visibleCards.size)
        assertEquals(accounts.drop(medium).ids(), layout.hidden.ids())
        assertTrue(layout.renderedHeightDp <= 400)
        assertTrue(layout.expandAllTarget != null)
        assertEquals(accounts.ids(), walletDeckAllAccountRows(layout).map { it.accountId })
    }

    @Test
    fun clippedOrInsufficientlyExposedHeadersAreNotHitTestableAndOverflowIntoTheFullList() {
        val accounts = names("a", "b", "c", "d", "e")
        // Expand-all 44dp + main card 178dp = 222dp; one 64dp header ends at 286dp and a second
        // would end at 350dp, so 349dp leaves only B's fully exposed header as a target.
        val clipped = walletDeckLayout(accounts, AccountId("a"), availableHeightDp = 349)
        assertEquals(listOf(AccountId("b")), clipped.headers.map { it.item.account.accountId })
        assertEquals(listOf(AccountId("c"), AccountId("d"), AccountId("e")), clipped.hidden.ids())
        assertEquals(listOf(AccountId("a"), AccountId("b")), clipped.visibleCards.ids())
        assertTrue(clipped.renderedHeightDp <= 349)
        assertNull(walletDeckHitTargetAtHeader(clipped, clipped.headers.single().bottomDp))
        assertNull(walletDeckHitTargetAtHeader(clipped, 349))
        assertEquals(5, clipped.allAccounts.size)
        assertEquals(5, walletDeckAllAccountRows(clipped).size)

        val exact = walletDeckLayout(accounts, AccountId("a"), availableHeightDp = 350)
        assertEquals(listOf(AccountId("b"), AccountId("c")), exact.headers.map { it.item.account.accountId })
        assertEquals(350, exact.renderedHeightDp)
        assertNull(walletDeckHitTargetAtHeader(exact, exact.headers.last().bottomDp))
    }

    @Test
    fun activeHeaderTogglesDeckHeadersInsteadOfOpeningAccountFlow() {
        val accounts = names("a", "b", "c")
        val main = walletDeckLayout(accounts, AccountId("a")).main!!
        val expandedTarget = walletDeckActiveHeaderTarget(main, headersExpanded = true)
        assertEquals(WalletDeckHitTargetKind.ACTIVE_HEADER, expandedTarget.kind)
        assertEquals(AccountId("a"), expandedTarget.accountId)
        assertEquals(WalletDeckAction.ToggleDeckHeaders(AccountId("a")), walletDeckHitAction(expandedTarget))
        assertFalse(walletDeckHitAction(expandedTarget) is WalletDeckAction.OpenAccountFlow)
        val bodyTarget = walletDeckMainBodyTarget(main, privacyHidden = false)
        assertNotEquals(expandedTarget, bodyTarget)
        assertNotEquals(expandedTarget, walletDeckActiveHeaderTarget(main, headersExpanded = false))

        val collapsedLayout = walletDeckLayout(accounts, AccountId("a"), headersExpanded = false)
        assertTrue(collapsedLayout.headers.isEmpty())
        assertEquals(listOf(AccountId("b"), AccountId("c")), collapsedLayout.hidden.ids())
        assertEquals(WALLET_DECK_MAIN_CARD_HEIGHT_DP, collapsedLayout.totalHeightDp)
        assertTrue(collapsedLayout.expandAllTarget != null)
        assertEquals(3, walletDeckAllAccountRows(collapsedLayout).size)
    }

    @Test
    fun reorderRenameDisableAndRefreshKeepTheSameSelectedStableId() {
        val accounts = names("a", "b", "c", "d")
        val stateC = select(accounts, AccountId("a"), AccountId("c"))

        val reordered = listOf(card("d"), card("c"), card("a"), card("b"))
        val afterReorder = walletDeckReconcile(stateC, scope, reordered)
        assertEquals(AccountId("c"), afterReorder.activeAccountId)
        val layout = walletDeckLayout(reordered, afterReorder.activeAccountId)
        assertEquals(AccountId("c"), layout.main?.account?.accountId)
        assertEquals(listOf(AccountId("c"), AccountId("d"), AccountId("a"), AccountId("b")), layout.displayOrder.ids())

        val renamed =
            accounts.map { item ->
                if (item.account.accountId == AccountId("c")) {
                    card("c", name = "丙改名")
                } else {
                    item
                }
            }
        assertEquals(AccountId("c"), walletDeckReconcile(stateC, scope, renamed).activeAccountId)

        val disabled =
            accounts.map { item ->
                if (item.account.accountId == AccountId("c")) {
                    card("c", active = false)
                } else {
                    item
                }
            }
        assertEquals(AccountId("c"), walletDeckReconcile(stateC, scope, disabled).activeAccountId)

        val added = accounts + card("e")
        assertEquals(AccountId("c"), walletDeckReconcile(stateC, scope, added).activeAccountId)
        val removedOther = listOf(card("a"), card("c"))
        assertEquals(AccountId("c"), walletDeckReconcile(stateC, scope, removedOther).activeAccountId)
    }

    @Test
    fun disappearingActiveAccountFallsBackToTheFirstVisibleAccount() {
        val accounts = names("a", "b", "c", "d")
        val stateC = select(accounts, AccountId("a"), AccountId("c"))

        val withoutC = listOf(card("a"), card("b"), card("d"))
        val fallback = walletDeckReconcile(stateC, scope, withoutC)
        assertEquals(AccountId("a"), fallback.activeAccountId)
        val fallbackLayout = walletDeckLayout(withoutC, fallback.activeAccountId)
        assertEquals(AccountId("a"), fallbackLayout.main?.account?.accountId)
        assertEquals(listOf(AccountId("b"), AccountId("d")), fallbackLayout.headers.map { it.item.account.accountId })

        val archivedFirst = listOf(card("b"), card("d"))
        val secondFallback = walletDeckReconcile(fallback, scope, archivedFirst)
        assertEquals(AccountId("b"), secondFallback.activeAccountId)
        assertEquals(AccountId("b"), walletDeckLayout(archivedFirst, secondFallback.activeAccountId).main?.account?.accountId)

        val empty = walletDeckReconcile(secondFallback, scope, emptyList())
        assertNull(empty.activeAccountId)
        assertNull(walletDeckLayout(emptyList(), empty.activeAccountId).main)
    }

    @Test
    fun delayedBalanceRefreshAfterVoidKeepsSelectionAndNeverPairsOldSnapshotWithNewVersion() {
        val accounts = listOf("a", "b", "c", "d", "e", "f", "g", "h").map { card(it) }
        var state = walletDeckReconcile(WalletDeckState(scope), scope, accounts)
        state = walletDeckSelectAccount(state, AccountId("h"))
        val versionOne = DarkAssetsSnapshot(scope = scope, dataVersion = 1, data = assetData(accounts))
        state = walletDeckReconcileAssetsSnapshot(state, scope, dataVersion = 1, snapshot = versionOne)
        assertEquals(AccountId("h"), state.activeAccountId)
        assertTrue(darkAssetsSnapshotIsCurrent(versionOne, scope, dataVersion = 1))

        // The void advances dataVersion before the balance refresh returns.
        assertFalse(darkAssetsSnapshotIsCurrent(versionOne, scope, dataVersion = 2))
        val whileRefreshing = walletDeckReconcileAssetsSnapshot(state, scope, dataVersion = 2, snapshot = versionOne)
        assertEquals(AccountId("h"), whileRefreshing.activeAccountId)
        assertNull(versionOne.takeIf { darkAssetsSnapshotIsCurrent(it, scope, dataVersion = 2) })

        val updatedAccounts =
            accounts.map { item ->
                if (item.account.accountId == AccountId("h")) {
                    card("h", name = "H 新余额", minorUnits = 250_000L)
                } else {
                    item
                }
            }
        val versionTwo = DarkAssetsSnapshot(scope = scope, dataVersion = 2, data = assetData(updatedAccounts))
        val afterLoad = walletDeckReconcileAssetsSnapshot(whileRefreshing, scope, dataVersion = 2, snapshot = versionTwo)
        assertEquals(AccountId("h"), afterLoad.activeAccountId)
        val layout = walletDeckLayout(updatedAccounts, afterLoad.activeAccountId)
        assertEquals(AccountId("h"), layout.main?.account?.accountId)
        assertEquals(250_000L, layout.main?.account?.minorUnits)
    }

    @Test
    fun transientAssetFailurePreservesSelectionAndRetryKeepsTheEighthAccount() {
        val accounts = listOf("a", "b", "c", "d", "e", "f", "g", "h").map { card(it) }
        val snapshot = DarkAssetsSnapshot(scope = scope, dataVersion = 4, data = assetData(accounts))
        var state = walletDeckReconcile(WalletDeckState(scope), scope, accounts)
        state = walletDeckSelectAccount(state, AccountId("h"))
        state = walletDeckReconcileAssetsSnapshot(state, scope, dataVersion = 4, snapshot = snapshot)
        assertEquals(AccountId("h"), state.activeAccountId)

        val afterFailure = walletDeckReconcileAssetsSnapshot(state, scope, dataVersion = 4, snapshot = null)
        assertEquals(AccountId("h"), afterFailure.activeAccountId)
        val afterRetry = walletDeckReconcileAssetsSnapshot(afterFailure, scope, dataVersion = 4, snapshot = snapshot)
        assertEquals(AccountId("h"), afterRetry.activeAccountId)
        assertEquals(AccountId("h"), walletDeckLayout(accounts, afterRetry.activeAccountId).main?.account?.accountId)

        val confirmedEmpty =
            DarkAssetsSnapshot(
                scope = scope,
                dataVersion = 4,
                data = DarkAssetsData(emptyList(), emptyList(), emptyList()),
            )
        assertNull(
            walletDeckReconcileAssetsSnapshot(afterRetry, scope, dataVersion = 4, snapshot = confirmedEmpty).activeAccountId,
        )

        val switchedScope = WalletDeckScope(ledgerId = LedgerId("ledger-2"), recoveryGeneration = 0)
        val switched = walletDeckReconcileAssetsSnapshot(afterRetry, switchedScope, dataVersion = 4, snapshot = null)
        assertEquals(switchedScope, switched.scope)
        assertNull(switched.activeAccountId)
    }

    @Test
    fun walletDeckSaverRoundTripsSelectionAndDropsItOnScopeMismatch() {
        val state = WalletDeckState(scope = scope, activeAccountId = AccountId("h"))
        val saved = walletDeckSavedStateToValues(state)
        assertEquals(listOf("ledger-1", "0", "h"), saved)
        assertEquals(state, walletDeckSavedStateFromValues(saved, scope))

        val saver = walletDeckStateSaver(scope)
        val saverScope =
            object : SaverScope {
                override fun canBeSaved(value: Any): Boolean = true
            }
        val savedThroughSaver = with(saver) { saverScope.save(state) }
        assertEquals(state, savedThroughSaver?.let(saver::restore))

        val otherLedger = WalletDeckScope(ledgerId = LedgerId("ledger-2"), recoveryGeneration = 0)
        val mismatchedLedger = walletDeckSavedStateFromValues(saved, otherLedger)
        assertEquals(otherLedger, mismatchedLedger.scope)
        assertNull(mismatchedLedger.activeAccountId)
        val otherLedgerSaver = walletDeckStateSaver(otherLedger)
        val restoredMismatchedLedger = savedThroughSaver?.let(otherLedgerSaver::restore)
        assertEquals(otherLedger, restoredMismatchedLedger?.scope)
        assertNull(restoredMismatchedLedger?.activeAccountId)

        val otherGeneration = WalletDeckScope(ledgerId = LedgerId("ledger-1"), recoveryGeneration = 1)
        val mismatchedGeneration = walletDeckSavedStateFromValues(saved, otherGeneration)
        assertEquals(otherGeneration, mismatchedGeneration.scope)
        assertNull(mismatchedGeneration.activeAccountId)
        val otherGenerationSaver = walletDeckStateSaver(otherGeneration)
        val restoredMismatchedGeneration = savedThroughSaver?.let(otherGenerationSaver::restore)
        assertEquals(otherGeneration, restoredMismatchedGeneration?.scope)
        assertNull(restoredMismatchedGeneration?.activeAccountId)

        val emptyState = WalletDeckState(scope = scope, activeAccountId = null)
        val emptySaved = walletDeckSavedStateToValues(emptyState)
        assertEquals(listOf("ledger-1", "0", ""), emptySaved)
        assertNull(walletDeckSavedStateFromValues(emptySaved, scope).activeAccountId)
    }

    @Test
    fun ledgerSwitchAndRecoveryGenerationResetTheSelectionCleanly() {
        val accounts = names("a", "b", "c", "d")
        val stateC = select(accounts, AccountId("a"), AccountId("c"))
        assertEquals(AccountId("c"), stateC.activeAccountId)

        val otherLedgerScope = WalletDeckScope(ledgerId = LedgerId("ledger-2"), recoveryGeneration = 0)
        val switched = walletDeckReconcile(stateC, otherLedgerScope, accounts)
        assertEquals(otherLedgerScope, switched.scope)
        assertEquals(AccountId("a"), switched.activeAccountId)
        assertEquals(AccountId("a"), walletDeckLayout(accounts, switched.activeAccountId).main?.account?.accountId)

        val selectedAgain = walletDeckSelectAccount(switched, AccountId("c"))
        val recoveredScope = WalletDeckScope(ledgerId = LedgerId("ledger-2"), recoveryGeneration = 1)
        val recovered = walletDeckReconcile(selectedAgain, recoveredScope, accounts)
        assertEquals(recoveredScope, recovered.scope)
        assertEquals(AccountId("a"), recovered.activeAccountId)
        assertNotEquals(AccountId("c"), recovered.activeAccountId)

        val sameScopeRefresh = walletDeckReconcile(selectedAgain, otherLedgerScope, accounts)
        assertEquals(AccountId("c"), sameScopeRefresh.activeAccountId)
    }

    @Test
    fun headerMainBodyCustomizeAndExpandAllAreDistinctHitTargets() {
        val accounts = names("a", "b", "c")
        val layout = walletDeckLayout(accounts, AccountId("c"))
        val main = layout.main!!
        assertEquals(AccountId("c"), main.account.accountId)

        val bodyTarget = walletDeckMainBodyTarget(main, privacyHidden = false)
        assertEquals(WalletDeckHitTargetKind.MAIN_BODY, bodyTarget.kind)
        assertEquals(AccountId("c"), bodyTarget.accountId)
        assertEquals(WalletDeckAction.OpenAccountFlow(AccountId("c")), walletDeckHitAction(bodyTarget))
        assertTrue(bodyTarget.contentDescription.contains("1000.00"))

        val hiddenBodyTarget = walletDeckMainBodyTarget(main, privacyHidden = true)
        assertEquals(WalletDeckHitTargetKind.MAIN_BODY, hiddenBodyTarget.kind)
        assertTrue(hiddenBodyTarget.contentDescription.contains("金额已隐藏"))
        assertFalse(hiddenBodyTarget.contentDescription.contains("1000.00"))
        assertFalse(hiddenBodyTarget.contentDescription.contains("CNY"))

        val activeHeaderTarget = walletDeckActiveHeaderTarget(main, headersExpanded = true)
        assertEquals(WalletDeckHitTargetKind.ACTIVE_HEADER, activeHeaderTarget.kind)
        assertEquals(AccountId("c"), activeHeaderTarget.accountId)
        assertEquals(WalletDeckAction.ToggleDeckHeaders(AccountId("c")), walletDeckHitAction(activeHeaderTarget))
        assertNotEquals(activeHeaderTarget, bodyTarget)
        assertNotEquals(activeHeaderTarget, walletDeckActiveHeaderTarget(main, headersExpanded = false))

        val customizeTarget = walletDeckCustomizeTarget(main)
        assertEquals(WalletDeckHitTargetKind.CUSTOMIZE, customizeTarget.kind)
        assertEquals(AccountId("c"), customizeTarget.accountId)
        assertEquals(WalletDeckAction.CustomizeAccount(AccountId("c")), walletDeckHitAction(customizeTarget))
        assertNotEquals(bodyTarget, customizeTarget)
        assertIs<WalletDeckAction.CustomizeAccount>(walletDeckHitAction(customizeTarget))
        assertFalse(walletDeckHitAction(customizeTarget) is WalletDeckAction.OpenAccountFlow)

        val headerTarget = walletDeckHitTargetAtHeader(layout, layout.headers.first().topDp)!!
        assertEquals(WalletDeckHitTargetKind.HEADER, headerTarget.kind)
        assertEquals(AccountId("a"), headerTarget.accountId)
        assertEquals(WalletDeckAction.SelectAccount(AccountId("a")), walletDeckHitAction(headerTarget))
        assertNotEquals(headerTarget, bodyTarget)
        assertNotEquals(headerTarget, customizeTarget)

        val expandAllTarget = layout.expandAllTarget!!
        assertEquals(WalletDeckHitTargetKind.EXPAND_ALL, expandAllTarget.kind)
        assertNull(expandAllTarget.accountId)
        assertEquals(WalletDeckAction.ExpandAll, walletDeckHitAction(expandAllTarget))
        assertTrue(expandAllTarget.contentDescription.contains("3"))

        val rowTarget = walletDeckAllAccountRows(layout).first { it.accountId == AccountId("b") }
        assertEquals(WalletDeckHitTargetKind.ALL_ACCOUNT_ROW, rowTarget.kind)
        assertEquals(WalletDeckAction.SelectAccount(AccountId("b")), walletDeckHitAction(rowTarget))
    }
}
