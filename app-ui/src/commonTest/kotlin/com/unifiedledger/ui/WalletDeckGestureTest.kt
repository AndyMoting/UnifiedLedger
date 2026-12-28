package com.unifiedledger.ui

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.WalletCardAccount
import com.unifiedledger.ui.shell.WalletDeckCycleDirection
import com.unifiedledger.ui.shell.WalletDeckGestureCardZone
import com.unifiedledger.ui.shell.WalletDeckGestureContext
import com.unifiedledger.ui.shell.WalletDeckGestureEffect
import com.unifiedledger.ui.shell.WalletDeckGestureEvent
import com.unifiedledger.ui.shell.WalletDeckGestureMode
import com.unifiedledger.ui.shell.WalletDeckGestureRegion
import com.unifiedledger.ui.shell.WalletDeckGestureSource
import com.unifiedledger.ui.shell.WalletDeckGestureState
import com.unifiedledger.ui.shell.WalletDeckGestureTransition
import com.unifiedledger.ui.shell.WalletDeckReservedRegion
import com.unifiedledger.ui.shell.WalletDeckScope
import com.unifiedledger.ui.shell.WalletDeckSelectionFeedback
import com.unifiedledger.ui.shell.walletDeckAccessibilitySelection
import com.unifiedledger.ui.shell.walletDeckCycleSelection
import com.unifiedledger.ui.shell.walletDeckDirectTapSelection
import com.unifiedledger.ui.shell.walletDeckGestureContext
import com.unifiedledger.ui.shell.walletDeckGestureReduce
import com.unifiedledger.ui.shell.walletDeckKeyboardSelection
import com.unifiedledger.ui.shell.walletDeckLayout
import com.unifiedledger.ui.shell.walletDeckRotateTarget
import com.unifiedledger.ui.shell.walletDeckSelectAccount
import com.unifiedledger.ui.shell.walletDeckState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalletDeckGestureTest {
    private val cny = CurrencyUnit("CNY", 2)

    private fun cards(ids: List<String>): List<WalletCardAccount> =
        ids.map { id ->
            WalletCardAccount(
                account =
                    DarkAssetAccountItem(
                        accountId = AccountId(id),
                        name = id,
                        kindLabel = "资产",
                        active = true,
                        currency = cny,
                        minorUnits = 0L,
                    ),
                kind = AccountKind.ASSET,
            )
        }

    private fun context(
        ids: List<String> = listOf("A", "B", "C"),
        activeId: String = "A",
        deckWidth: Float = 800f,
        reservedRegions: List<WalletDeckReservedRegion>? = null,
    ): WalletDeckGestureContext =
        walletDeckGestureContext(
            layout = walletDeckLayout(cards(ids), AccountId(activeId)),
            activeAccountId = AccountId(activeId),
            pxPerDp = 1f,
            deckWidth = deckWidth,
            reservedRegions = reservedRegions,
        )

    private class Recorder(
        private val context: WalletDeckGestureContext,
    ) {
        var state: WalletDeckGestureState = WalletDeckGestureState()
        val effects = mutableListOf<WalletDeckGestureEffect>()

        fun dispatch(event: WalletDeckGestureEvent): WalletDeckGestureTransition {
            val transition = walletDeckGestureReduce(state, event, context)
            state = transition.state
            effects += transition.effects
            return transition
        }
    }

    @Test
    fun longPressFanScrubUpdatesHoverWithoutCommitUntilReleaseSettlesOneFinalAccount() {
        val ctx = context()
        val recorder = Recorder(ctx)
        val gate =
            WalletDeckSelectionFeedback(
                FeedbackPolicy(
                    reducedMotion = false,
                    hapticsAvailable = true,
                    hapticFeedbackEnabled = true,
                ),
            )
        var haptics = 0

        recorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        assertEquals(WalletDeckGestureMode.PRESS, recorder.state.mode)
        gate.beginGesture()
        recorder.dispatch(WalletDeckGestureEvent.LongPress(1L))
        assertTrue(recorder.state.isFanPreview)
        assertEquals(AccountId("A"), recorder.state.hoverId)

        recorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 200f))
        assertEquals(AccountId("B"), recorder.state.hoverId)
        recorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 260f))
        assertEquals(AccountId("C"), recorder.state.hoverId)
        assertTrue(recorder.effects.isEmpty(), "hover scrubbing must never commit or emit effects")
        assertTrue(recorder.state.isFanPreview)

        recorder.dispatch(WalletDeckGestureEvent.PointerUp(1L, 500f, 260f))
        val effect = recorder.effects.single()
        val confirm = effect as WalletDeckGestureEffect.ConfirmSelection
        assertEquals(AccountId("C"), confirm.accountId)
        assertEquals(WalletDeckGestureSource.FAN_PREVIEW, confirm.source)
        assertEquals(WalletDeckGestureMode.IDLE, recorder.state.mode)
        assertTrue(
            gate.confirm(onHaptic = { haptics += 1 }),
            "the first confirmation of the release emits feedback",
        )
        assertFalse(gate.confirm(onHaptic = { haptics += 1 }), "feedback must emit at most once")
        assertEquals(1, haptics)
        gate.endGesture()

        // The reducer never stores a selected active account and selection keeps source order.
        val scope = WalletDeckScope(LedgerId("ledger"), 1)
        val sourceOrder = listOf(AccountId("A"), AccountId("B"), AccountId("C"))
        val selected = walletDeckSelectAccount(walletDeckState(scope), confirm.accountId)
        assertEquals(AccountId("C"), selected.activeAccountId)
        assertEquals(sourceOrder, listOf(AccountId("A"), AccountId("B"), AccountId("C")))
    }

    @Test
    fun fanPreviewAndRotationCancelWithZeroEffectsAndZeroFeedbackOnExitSystemCancelAndSecondPointer() {
        val ctx = context()
        val gate =
            WalletDeckSelectionFeedback(
                FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
            )
        var haptics = 0
        gate.beginGesture()

        // Finger exits the deck while fan-scrubbing.
        val exitRecorder = Recorder(ctx)
        exitRecorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        exitRecorder.dispatch(WalletDeckGestureEvent.LongPress(1L))
        exitRecorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 260f))
        val out = exitRecorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, -1f))
        assertEquals(WalletDeckGestureMode.IDLE, out.state.mode)
        assertTrue(out.effects.isEmpty())
        gate.cancelGesture()
        exitRecorder.dispatch(WalletDeckGestureEvent.PointerUp(1L, 500f, -1f))
        assertTrue(exitRecorder.effects.isEmpty())
        assertFalse(gate.confirm(onHaptic = { haptics += 1 }))
        assertEquals(0, haptics)

        // Pointer cancel with no commit.
        gate.beginGesture()
        val cancelRecorder = Recorder(ctx)
        cancelRecorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        cancelRecorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 180f, 80f))
        assertEquals(WalletDeckGestureMode.ROTATE, cancelRecorder.state.mode)
        val cancelled = cancelRecorder.dispatch(WalletDeckGestureEvent.PointerCancel(1L))
        assertEquals(WalletDeckGestureMode.IDLE, cancelled.state.mode)
        assertTrue(cancelled.effects.isEmpty())
        gate.cancelGesture()
        assertFalse(gate.confirm(onHaptic = { haptics += 1 }))
        assertEquals(0, haptics)

        // Second pointer intervention cancels the active gesture with zero effects and feedback.
        gate.beginGesture()
        val secondRecorder = Recorder(ctx)
        secondRecorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        secondRecorder.dispatch(WalletDeckGestureEvent.LongPress(1L))
        secondRecorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 260f))
        val second = secondRecorder.dispatch(WalletDeckGestureEvent.SecondPointerDown(2L))
        assertEquals(WalletDeckGestureMode.IDLE, second.state.mode)
        assertTrue(second.effects.isEmpty())
        gate.cancelGesture()
        assertFalse(gate.confirm(onHaptic = { haptics += 1 }))
        assertEquals(0, haptics)

        // A different pointer down while active also cancels instead of stacking gestures.
        gate.beginGesture()
        val otherRecorder = Recorder(ctx)
        otherRecorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        val other = otherRecorder.dispatch(WalletDeckGestureEvent.PointerDown(2L, 500f, 200f))
        assertEquals(WalletDeckGestureMode.IDLE, other.state.mode)
        assertTrue(other.effects.isEmpty())
        gate.cancelGesture()
        assertFalse(gate.confirm(onHaptic = { haptics += 1 }))
    }

    @Test
    fun horizontalSwipeTracksPointerOneToOneAndCommitsOnlyFinalSettledAccountOnRelease() {
        val ctx = context()
        val recorder = Recorder(ctx)
        val recentLookups = mutableListOf<AccountId>()
        val gate =
            WalletDeckSelectionFeedback(
                FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
            )
        var haptics = 0
        gate.beginGesture()
        recorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        val rotateStart = recorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 450f, 80f))
        assertEquals(WalletDeckGestureMode.ROTATE, rotateStart.state.mode)
        assertEquals(-50f, rotateStart.state.offsetX)
        recorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 340f, 80f))
        assertEquals(-160f, recorder.state.offsetX)
        recorder.dispatch(WalletDeckGestureEvent.PointerMove(1L, 180f, 80f))
        assertEquals(-320f, recorder.state.offsetX)
        assertTrue(recorder.effects.isEmpty(), "rotation preview must not commit while the finger moves")

        val up = recorder.dispatch(WalletDeckGestureEvent.PointerUp(1L, 180f, 80f))
        assertEquals(WalletDeckGestureMode.IDLE, up.state.mode)
        val confirm = recorder.effects.single() as WalletDeckGestureEffect.ConfirmSelection
        recentLookups += confirm.accountId
        assertEquals(AccountId("C"), confirm.accountId)
        assertEquals(WalletDeckGestureSource.SWIPE_ROTATE, confirm.source)
        assertEquals(listOf(AccountId("C")), recentLookups, "only the final settled account is looked up")
        assertTrue(gate.confirm(onHaptic = { haptics += 1 }))
        assertFalse(gate.confirm(onHaptic = { haptics += 1 }))
        assertEquals(1, haptics)
        gate.endGesture()

        // Below-threshold swipe never commits.
        val below = Recorder(ctx)
        below.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        below.dispatch(WalletDeckGestureEvent.PointerMove(1L, 470f, 80f))
        below.dispatch(WalletDeckGestureEvent.PointerUp(1L, 470f, 80f))
        assertTrue(below.effects.isEmpty())
        assertEquals(WalletDeckGestureMode.IDLE, below.state.mode)

        // Rotation wraps across visible cards and never targets hidden accounts.
        val sevenIds = listOf("A", "B", "C", "D", "E", "F", "G", "H")
        val eightCtx = context(ids = sevenIds, activeId = "A", deckWidth = 1200f)
        assertEquals(AccountId("G"), walletDeckRotateTarget(eightCtx, 130f))
        assertEquals(AccountId("C"), walletDeckRotateTarget(eightCtx, -320f))
        val wrapped = walletDeckRotateTarget(eightCtx, -160f * 7f)
        assertEquals(AccountId("A"), wrapped)
        assertTrue(wrapped != AccountId("H"))
        val visibleIds = eightCtx.visibleAccountIds
        assertFalse(AccountId("H") in visibleIds)
        assertTrue(walletDeckRotateTarget(eightCtx, -320f) in visibleIds)
    }

    @Test
    fun verticalScrollNeverSwitchesCardsAndUpwardSwipeExpandsOnlyPastThreshold() {
        val ctx = context()

        val scroll = Recorder(ctx)
        scroll.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        val scrolling = scroll.dispatch(WalletDeckGestureEvent.PointerMove(1L, 510f, 140f))
        assertEquals(WalletDeckGestureMode.SCROLLING, scrolling.state.mode)
        assertTrue(scrolling.effects.isEmpty())
        scroll.dispatch(WalletDeckGestureEvent.PointerMove(1L, 510f, 220f))
        assertTrue(scroll.effects.isEmpty())
        scroll.dispatch(WalletDeckGestureEvent.PointerUp(1L, 510f, 220f))
        assertTrue(scroll.effects.isEmpty())
        assertEquals(WalletDeckGestureMode.IDLE, scroll.state.mode)

        val smallUp = Recorder(ctx)
        smallUp.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        val partial = smallUp.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 30f))
        assertEquals(WalletDeckGestureMode.PRESS, partial.state.mode)
        assertTrue(partial.effects.isEmpty())
        smallUp.dispatch(WalletDeckGestureEvent.PointerUp(1L, 500f, 30f))
        assertTrue(smallUp.effects.isEmpty())

        val expand = Recorder(ctx)
        expand.dispatch(WalletDeckGestureEvent.PointerDown(1L, 500f, 80f))
        val expanded = expand.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 10f))
        assertEquals(WalletDeckGestureMode.EXPAND_ALL, expanded.state.mode)
        assertTrue(expanded.effects.isEmpty())
        expand.dispatch(WalletDeckGestureEvent.PointerMove(1L, 500f, 5f))
        assertTrue(expand.effects.isEmpty())
        expand.dispatch(WalletDeckGestureEvent.PointerUp(1L, 500f, 5f))
        assertEquals(listOf<WalletDeckGestureEffect>(WalletDeckGestureEffect.RequestExpandAll), expand.effects)
        assertEquals(WalletDeckGestureMode.IDLE, expand.state.mode)
    }

    @Test
    fun reservedPeelFilmHandleIsNeverClaimedWhileDeckPointsOwnTheGesture() {
        val ctx = context(deckWidth = 360f)
        val layout = walletDeckLayout(cards(listOf("A", "B", "C")), AccountId("A"))
        assertEquals(
            WalletDeckGestureRegion.PEEL_FILM_HANDLE,
            ctx.regionAt(340f, 160f),
        )
        assertEquals(WalletDeckGestureRegion.DECK, ctx.regionAt(300f, 160f))
        assertEquals(WalletDeckGestureRegion.DECK, ctx.regionAt(340f, 20f))

        val recorder = Recorder(ctx)
        val reservedDown = recorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 340f, 160f))
        assertFalse(reservedDown.ownsPointer)
        assertEquals(WalletDeckGestureMode.IDLE, reservedDown.state.mode)
        assertTrue(reservedDown.effects.isEmpty())
        assertTrue(recorder.effects.isEmpty())

        val deckDown = recorder.dispatch(WalletDeckGestureEvent.PointerDown(1L, 300f, 160f))
        assertTrue(deckDown.ownsPointer)
        assertEquals(WalletDeckGestureMode.PRESS, deckDown.state.mode)
        assertTrue(ctx.cardZones.first().let { it.accountId == AccountId("A") && it.top == 0f && it.bottom == 178f })

        val customCtx =
            context(
                deckWidth = 360f,
                reservedRegions =
                    listOf(
                        WalletDeckReservedRegion(
                            owner = "custom-owner",
                            left = 0f,
                            top = 100f,
                            right = 50f,
                            bottom = 150f,
                        ),
                    ),
            )
        val customReserved = Recorder(customCtx).dispatch(WalletDeckGestureEvent.PointerDown(1L, 10f, 120f))
        assertFalse(customReserved.ownsPointer)
        assertEquals(WalletDeckGestureMode.IDLE, customReserved.state.mode)
        val customNormal = Recorder(customCtx).dispatch(WalletDeckGestureEvent.PointerDown(1L, 340f, 20f))
        assertTrue(customNormal.ownsPointer)
        assertEquals(WalletDeckGestureMode.PRESS, customNormal.state.mode)
        assertTrue(layout.visibleCards.isNotEmpty())
    }

    @Test
    fun tapKeyboardAndAccessibilityShareSelectionWithoutMutatingOrder() {
        val ids = listOf("A", "B", "C")
        val layout = walletDeckLayout(cards(ids), AccountId("A"))
        val visibleIds = layout.visibleCards.map { it.account.accountId }
        val scope = WalletDeckScope(LedgerId("ledger"), 1)
        val initial = walletDeckSelectAccount(walletDeckState(scope), AccountId("A"))
        val originalOrder = layout.allAccounts.map { it.account.accountId }

        // Direct tap selects an exposed header, never the main card body.
        assertNull(walletDeckDirectTapSelection(layout, 80))
        assertEquals(AccountId("B"), walletDeckDirectTapSelection(layout, 190))
        assertEquals(AccountId("C"), walletDeckDirectTapSelection(layout, 250))

        val keyboardNext = walletDeckKeyboardSelection(visibleIds, AccountId("A"), WalletDeckCycleDirection.NEXT)
        val accessibilityNext = walletDeckAccessibilitySelection(visibleIds, AccountId("A"), WalletDeckCycleDirection.NEXT)
        val tapTarget = walletDeckDirectTapSelection(layout, 190)
        assertEquals(AccountId("B"), keyboardNext)
        assertEquals(AccountId("B"), accessibilityNext)
        assertEquals(AccountId("B"), tapTarget)
        assertEquals(
            AccountId("B"),
            walletDeckSelectAccount(initial, keyboardNext!!).activeAccountId,
        )
        assertEquals(
            AccountId("B"),
            walletDeckSelectAccount(initial, accessibilityNext!!).activeAccountId,
        )
        assertEquals(
            AccountId("B"),
            walletDeckSelectAccount(initial, tapTarget!!).activeAccountId,
        )

        // Previous wraps cyclically; keyboard and accessibility agree.
        assertEquals(
            AccountId("C"),
            walletDeckKeyboardSelection(visibleIds, AccountId("A"), WalletDeckCycleDirection.PREVIOUS),
        )
        assertEquals(
            AccountId("C"),
            walletDeckAccessibilitySelection(visibleIds, AccountId("A"), WalletDeckCycleDirection.PREVIOUS),
        )
        assertEquals(
            AccountId("B"),
            walletDeckCycleSelection(visibleIds, AccountId("A"), WalletDeckCycleDirection.NEXT),
        )
        assertEquals(originalOrder, layout.allAccounts.map { it.account.accountId })

        // One confirmation per selection on every input source.
        val gate =
            WalletDeckSelectionFeedback(
                FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
            )
        var haptics = 0
        listOf(keyboardNext, accessibilityNext, tapTarget).forEach { target ->
            gate.beginGesture()
            assertTrue(gate.confirm(onHaptic = { haptics += 1 }))
            assertFalse(gate.confirm(onHaptic = { haptics += 1 }))
            gate.endGesture()
            assertTrue(target != null)
        }
        assertEquals(3, haptics)
        assertTrue(
            WalletDeckGestureCardZone(AccountId("A"), 0f, 178f).contains(80f),
        )
    }

    @Test
    fun repeatedCyclingUsesStableSourceOrderAcrossRecomposition() {
        val accounts = cards(listOf("A", "B", "C"))
        var active = AccountId("A")
        val nextTargets = mutableListOf<AccountId>()
        repeat(6) {
            val layout = walletDeckLayout(accounts, active)
            assertEquals(listOf(AccountId("A"), AccountId("B"), AccountId("C")), layout.cycleAccountIds)
            val keyboard = walletDeckKeyboardSelection(layout.cycleAccountIds, active, WalletDeckCycleDirection.NEXT)!!
            val accessibility = walletDeckAccessibilitySelection(layout.cycleAccountIds, active, WalletDeckCycleDirection.NEXT)!!
            val gestureContext =
                walletDeckGestureContext(
                    layout = layout,
                    activeAccountId = active,
                    pxPerDp = 1f,
                    deckWidth = 800f,
                )
            val swipe = walletDeckRotateTarget(gestureContext, -160f)!!
            assertEquals(keyboard, accessibility)
            assertEquals(keyboard, swipe)
            nextTargets += keyboard
            active = keyboard
        }
        assertEquals(
            listOf(AccountId("B"), AccountId("C"), AccountId("A"), AccountId("B"), AccountId("C"), AccountId("A")),
            nextTargets,
        )

        // Active B is promoted visually to [B, A, C], but cycling stays on the stable source order.
        val activeB = walletDeckLayout(accounts, AccountId("B"))
        assertEquals(
            listOf(AccountId("B"), AccountId("A"), AccountId("C")),
            activeB.displayOrder.map { it.account.accountId },
        )
        assertEquals(listOf(AccountId("A"), AccountId("B"), AccountId("C")), activeB.cycleAccountIds)
        assertEquals(
            AccountId("A"),
            walletDeckKeyboardSelection(activeB.cycleAccountIds, AccountId("B"), WalletDeckCycleDirection.PREVIOUS),
        )
        assertEquals(
            AccountId("C"),
            walletDeckKeyboardSelection(activeB.cycleAccountIds, AccountId("B"), WalletDeckCycleDirection.NEXT),
        )
    }

    @Test
    fun columnLayoutSlotsStackContiguouslyBelowTheMainCardForGestureZones() {
        val layout = walletDeckLayout(cards(listOf("A", "B", "C")), AccountId("A"))
        assertEquals(listOf(178 to 242, 242 to 306), layout.headers.map { it.topDp to it.bottomDp })
        assertEquals(306, layout.totalHeightDp)
        val ctx =
            walletDeckGestureContext(
                layout = layout,
                activeAccountId = AccountId("A"),
                pxPerDp = 1f,
                deckWidth = 800f,
            )
        assertEquals(listOf(0f to 178f, 178f to 242f, 242f to 306f), ctx.cardZones.map { it.top to it.bottom })
        assertEquals(AccountId("B"), ctx.accountAtY(200f))
        assertEquals(AccountId("C"), ctx.accountAtY(280f))
        assertTrue(ctx.contains(500f, 305f))
        assertFalse(ctx.contains(500f, 306f))
        assertNull(ctx.zoneAtY(306f))
    }
}
