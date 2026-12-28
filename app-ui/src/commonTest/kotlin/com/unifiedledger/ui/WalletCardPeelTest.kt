package com.unifiedledger.ui

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.CARD_PEEL_CURL_MAX_FRACTION
import com.unifiedledger.ui.shell.CARD_PEEL_HANDLE_LABEL_COVER
import com.unifiedledger.ui.shell.CARD_PEEL_HANDLE_LABEL_REVEAL
import com.unifiedledger.ui.shell.CARD_PEEL_MASKED_NOTICE
import com.unifiedledger.ui.shell.CARD_PEEL_PERSIST_FAILED_MESSAGE
import com.unifiedledger.ui.shell.CARD_PEEL_SHEEN_MAX_ALPHA
import com.unifiedledger.ui.shell.CardPeelContext
import com.unifiedledger.ui.shell.CardPeelController
import com.unifiedledger.ui.shell.CardPeelDragAxis
import com.unifiedledger.ui.shell.CardPeelEffect
import com.unifiedledger.ui.shell.CardPeelEvent
import com.unifiedledger.ui.shell.CardPeelPhase
import com.unifiedledger.ui.shell.CardPeelRect
import com.unifiedledger.ui.shell.CardPeelState
import com.unifiedledger.ui.shell.CardPeelTerminal
import com.unifiedledger.ui.shell.DEFAULT_CARD_PEEL_REVEALED
import com.unifiedledger.ui.shell.DarkAccountPostingItem
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.QUIET_AMOUNT_MASK_PLACEHOLDER
import com.unifiedledger.ui.shell.WalletCardAccount
import com.unifiedledger.ui.shell.WalletDeckGestureContext
import com.unifiedledger.ui.shell.WalletDeckGestureEffect
import com.unifiedledger.ui.shell.WalletDeckGestureEvent
import com.unifiedledger.ui.shell.WalletDeckGestureMode
import com.unifiedledger.ui.shell.WalletDeckGestureState
import com.unifiedledger.ui.shell.cardPeelFilmGeometry
import com.unifiedledger.ui.shell.cardPeelPresentation
import com.unifiedledger.ui.shell.cardPeelReduce
import com.unifiedledger.ui.shell.cardPeelResolvedTerminal
import com.unifiedledger.ui.shell.cardPeelVisualProgress
import com.unifiedledger.ui.shell.darkRecentActivityRowPresentation
import com.unifiedledger.ui.shell.initialCardPeelState
import com.unifiedledger.ui.shell.walletDeckGestureContext
import com.unifiedledger.ui.shell.walletDeckGestureReduce
import com.unifiedledger.ui.shell.walletDeckLayout
import com.unifiedledger.ui.shell.walletDeckMainBodyTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B08 Part 2: reversible slide peel-film state machine, gesture arbitration, global-mask
 * supremacy, reduced motion, ledger/account-isolated persistence and restrained feedback.
 */
class WalletCardPeelTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val ledger1 = "ledger-1"
    private val ledger2 = "ledger-2"
    private val accountA = AccountId("acc-a")
    private val accountB = AccountId("acc-b")
    private val handleBounds = CardPeelRect(left = 260f, top = 134f, right = 304f, bottom = 178f)
    private val peelContext =
        CardPeelContext(
            handleBounds = handleBounds,
            travelPx = 200f,
            touchSlopPx = 12f,
        )

    private fun card(
        id: String,
        name: String = id,
        minorUnits: Long = 123_456L,
    ): WalletCardAccount =
        WalletCardAccount(
            account =
                DarkAssetAccountItem(
                    accountId = AccountId(id),
                    name = name,
                    kindLabel = "资产",
                    active = true,
                    currency = cny,
                    minorUnits = minorUnits,
                ),
            kind = AccountKind.ASSET,
        )

    private fun controller(
        preferences: AppearancePreferences = InMemoryAppearancePreferences(),
        ledgerId: String = ledger1,
        accountId: AccountId? = accountA,
        globalMasked: Boolean = false,
        reducedMotion: Boolean = false,
        policy: FeedbackPolicy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
        onHaptic: () -> Unit = {},
        onSound: () -> Unit = {},
    ): CardPeelController {
        val created =
            CardPeelController(
                preferences = preferences,
                ledgerId = ledgerId,
                accountId = accountId,
                globalMasked = globalMasked,
                reducedMotion = reducedMotion,
                feedbackPolicy = policy,
                onHaptic = onHaptic,
                onSound = onSound,
            )
        created.handleBounds = handleBounds
        created.travelPx = 200f
        created.touchSlopPx = 12f
        return created
    }

    private fun CardPeelController.slowDrag(
        xStart: Float,
        dx: Float,
        y: Float = 160f,
        steps: Int = 8,
        stepTimeMillis: Long = 80L,
    ): List<CardPeelEffect> {
        val effects = mutableListOf<CardPeelEffect>()
        var time = 0L
        effects += dispatch(CardPeelEvent.PointerDown(pointerId = 1L, x = xStart, y = y, timeMillis = time)).effects
        for (step in 1..steps) {
            time += stepTimeMillis
            effects +=
                dispatch(
                    CardPeelEvent.PointerMove(
                        pointerId = 1L,
                        x = xStart + dx * step / steps,
                        y = y,
                        timeMillis = time,
                    ),
                ).effects
        }
        time += 20L
        effects += dispatch(CardPeelEvent.PointerUp(pointerId = 1L, x = xStart + dx, y = y, timeMillis = time)).effects
        return effects
    }

    private fun CardPeelController.fling(
        xStart: Float,
        dx: Float,
        y: Float = 160f,
        durationMillis: Long = 20L,
    ): List<CardPeelEffect> {
        val effects = mutableListOf<CardPeelEffect>()
        effects += dispatch(CardPeelEvent.PointerDown(pointerId = 1L, x = xStart, y = y, timeMillis = 0L)).effects
        effects += dispatch(CardPeelEvent.PointerMove(pointerId = 1L, x = xStart + dx, y = y, timeMillis = durationMillis)).effects
        effects +=
            dispatch(
                CardPeelEvent.PointerUp(
                    pointerId = 1L,
                    x = xStart + dx,
                    y = y,
                    timeMillis = durationMillis + 4L,
                ),
            ).effects
        return effects
    }

    private fun CardPeelController.settleAll(maxSteps: Int = 2_000): List<CardPeelEffect> {
        val effects = mutableListOf<CardPeelEffect>()
        var guard = 0
        while (state.phase == CardPeelPhase.Settling && guard < maxSteps) {
            effects += advance(0.016).effects
            guard += 1
        }
        assertTrue(guard < maxSteps, "settling animation must converge")
        return effects
    }

    private fun deckContext(
        ids: List<String> = listOf("acc-a", "acc-b", "acc-c"),
        activeId: String = "acc-a",
        deckWidth: Float = 360f,
    ): WalletDeckGestureContext =
        walletDeckGestureContext(
            layout = walletDeckLayout(ids.map { card(it) }, AccountId(activeId)),
            activeAccountId = AccountId(activeId),
            pxPerDp = 1f,
            deckWidth = deckWidth,
        )

    @Test
    fun defaultPeelStateIsRevealedUntilAChoiceIsStored() {
        assertTrue(DEFAULT_CARD_PEEL_REVEALED)
        val state = initialCardPeelState()
        assertEquals(CardPeelPhase.Revealed, state.phase)
        assertEquals(1f, state.progress)
        assertEquals(CardPeelTerminal.Revealed, state.committed)
        assertEquals(CardPeelPhase.Covered, initialCardPeelState(false).phase)
        assertEquals(0f, initialCardPeelState(false).progress)
        val controller = controller()
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertNull(InMemoryAppearancePreferences().cardPeelRevealed(ledger1, accountA.value))

        // Fail closed: without known handle bounds no pointer down may start a peel drag.
        val unbounded =
            cardPeelReduce(
                state = initialCardPeelState(false),
                event = CardPeelEvent.PointerDown(1L, 10f, 10f, 0L),
                context = CardPeelContext(),
            )
        assertFalse(unbounded.ownsPointer)
        assertEquals(CardPeelPhase.Covered, unbounded.state.phase)
        assertTrue(unbounded.effects.isEmpty())
    }

    @Test
    fun horizontalDragOutsideHandleNeverPeelsAndStillCyclesTheDeck() {
        val deckContext = deckContext(deckWidth = 360f)
        var peelState = initialCardPeelState()
        var deckState = WalletDeckGestureState()
        val deckEffects = mutableListOf<WalletDeckGestureEffect>()
        val peelEffects = mutableListOf<CardPeelEffect>()

        // (200,160) is inside the deck but outside the bottom-right 44dp handle region.
        fun dispatchDeck(event: WalletDeckGestureEvent) {
            val transition = walletDeckGestureReduce(deckState, event, deckContext)
            deckState = transition.state
            deckEffects += transition.effects
        }

        fun dispatchPeel(event: CardPeelEvent) {
            val transition = cardPeelReduce(peelState, event, peelContext)
            peelState = transition.state
            peelEffects += transition.effects
        }

        dispatchPeel(CardPeelEvent.PointerDown(1L, 200f, 160f, 0L))
        dispatchDeck(WalletDeckGestureEvent.PointerDown(1L, 200f, 160f))
        assertEquals(CardPeelPhase.Revealed, peelState.phase)
        assertEquals(WalletDeckGestureMode.PRESS, deckState.mode)
        dispatchPeel(CardPeelEvent.PointerMove(1L, 60f, 160f, 40L))
        dispatchDeck(WalletDeckGestureEvent.PointerMove(1L, 60f, 160f))
        assertEquals(CardPeelPhase.Revealed, peelState.phase)
        assertEquals(1f, peelState.progress)
        assertEquals(WalletDeckGestureMode.ROTATE, deckState.mode)
        dispatchPeel(CardPeelEvent.PointerUp(1L, 60f, 160f, 60L))
        dispatchDeck(WalletDeckGestureEvent.PointerUp(1L, 60f, 160f))
        assertEquals(CardPeelPhase.Revealed, peelState.phase)
        assertTrue(peelEffects.isEmpty())
        val confirm = deckEffects.single() as WalletDeckGestureEffect.ConfirmSelection
        assertEquals(AccountId("acc-b"), confirm.accountId)
    }

    @Test
    fun handleDragNeverCyclesCardsAndVerticalDragOnHandleNeverPeels() {
        val deckContext = deckContext(deckWidth = 360f)
        var deckState = WalletDeckGestureState()
        val deckEffects = mutableListOf<WalletDeckGestureEffect>()
        var peelState = initialCardPeelState(false)

        fun dispatchDeck(event: WalletDeckGestureEvent) {
            val transition = walletDeckGestureReduce(deckState, event, deckContext)
            deckState = transition.state
            deckEffects += transition.effects
        }

        fun dispatchPeel(event: CardPeelEvent): CardPeelTransitionResult {
            val transition = cardPeelReduce(peelState, event, peelContext)
            peelState = transition.state
            return CardPeelTransitionResult(transition.ownsPointer, transition.effects)
        }

        // Handle-local coordinates (270,160) fall inside the 44dp bottom-right handle region of the card.
        val down = dispatchPeel(CardPeelEvent.PointerDown(1L, 280f, 160f, 0L))
        assertTrue(down.ownsPointer)
        dispatchDeck(WalletDeckGestureEvent.PointerDown(1L, 340f, 160f))
        assertEquals(CardPeelPhase.Dragging, peelState.phase)
        assertEquals(WalletDeckGestureMode.IDLE, deckState.mode)
        dispatchPeel(CardPeelEvent.PointerMove(1L, 240f, 160f, 80L))
        dispatchDeck(WalletDeckGestureEvent.PointerMove(1L, 300f, 160f))
        dispatchPeel(CardPeelEvent.PointerMove(1L, 200f, 160f, 160L))
        dispatchDeck(WalletDeckGestureEvent.PointerMove(1L, 260f, 160f))
        assertTrue(peelState.progress > 0f)
        assertEquals(WalletDeckGestureMode.IDLE, deckState.mode)
        assertTrue(deckEffects.isEmpty())
        dispatchPeel(CardPeelEvent.PointerUp(1L, 200f, 160f, 170L))
        dispatchDeck(WalletDeckGestureEvent.PointerUp(1L, 260f, 160f))
        assertTrue(deckEffects.isEmpty(), "a peel drag must never confirm a card switch")
        assertTrue(peelState.phase == CardPeelPhase.Settling || peelState.phase == CardPeelPhase.Revealed)

        // A vertical drag that starts on the handle hands ownership back to page scrolling.
        val vertical = initialCardPeelState(false)
        val verticalDown = cardPeelReduce(vertical, CardPeelEvent.PointerDown(2L, 280f, 160f, 0L), peelContext)
        assertTrue(verticalDown.ownsPointer)
        val verticalMove = cardPeelReduce(verticalDown.state, CardPeelEvent.PointerMove(2L, 282f, 190f, 40L), peelContext)
        assertFalse(verticalMove.ownsPointer)
        assertEquals(CardPeelPhase.Covered, verticalMove.state.phase)
        assertEquals(0f, verticalMove.state.progress)
        assertTrue(verticalMove.effects.isEmpty())
    }

    @Test
    fun slowDragSettlesByHalfwayThresholdAndPersistsOnlyOnCompletion() {
        val freshPreferences = InMemoryAppearancePreferences()
        freshPreferences.setCardPeelRevealed(ledger1, accountA.value, false)
        var freshHaptics = 0
        val fresh =
            controller(
                preferences = freshPreferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { freshHaptics += 1 },
            )
        val releaseEffects = fresh.slowDrag(xStart = 300f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertTrue(fresh.state.phase == CardPeelPhase.Settling, "a non-reduced-motion release settles with a spring")
        assertEquals(CardPeelTerminal.Revealed, fresh.state.settleTarget)
        assertTrue(fresh.state.progress > 0.5f && fresh.state.progress < 1f)
        assertEquals(false, freshPreferences.cardPeelRevealed(ledger1, accountA.value), "dragging never persists progress")
        assertTrue(releaseEffects.isEmpty(), "feedback is deferred until the settle completes")
        assertEquals(0, freshHaptics)

        val settleEffects = fresh.settleAll()
        assertEquals(CardPeelPhase.Revealed, fresh.state.phase)
        assertEquals(1f, fresh.state.progress)
        assertEquals(CardPeelTerminal.Revealed, fresh.state.committed)
        assertEquals(true, freshPreferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, freshHaptics)
        assertEquals(
            listOf(
                CardPeelEffect.PersistTerminal(CardPeelTerminal.Revealed),
                CardPeelEffect.EmitCompletionFeedback(CardPeelTerminal.Revealed),
            ),
            settleEffects,
        )
        assertTrue(fresh.settleAll().isEmpty(), "settled state emits nothing further")
        assertEquals(1, freshHaptics)
    }

    @Test
    fun slowDragBelowHalfwayReturnsToCoveredAndCancelRevertsCleanly() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )

        // 90px of 200px travel = 0.45 progress: below halfway settles back to Covered with no feedback.
        val releaseEffects = controller.slowDrag(xStart = 300f, dx = -90f, steps = 6, stepTimeMillis = 120L)
        assertTrue(controller.state.phase == CardPeelPhase.Settling)
        assertEquals(CardPeelTerminal.Covered, controller.state.settleTarget)
        assertTrue(releaseEffects.isEmpty())
        val settleEffects = controller.settleAll()
        assertTrue(settleEffects.isEmpty(), "reverting to the committed terminal state is not a success")
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0f, controller.state.progress)
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(0, haptics)

        // Mid-drag cancel from a committed Covered card reverts to Covered without a flash.
        controller.dispatch(CardPeelEvent.PointerDown(1L, 300f, 160f, 0L))
        controller.dispatch(CardPeelEvent.PointerMove(1L, 100f, 160f, 60L))
        assertEquals(1f, controller.state.progress)
        val cancelled = controller.dispatch(CardPeelEvent.PointerCancel)
        assertEquals(CardPeelPhase.Covered, cancelled.state.phase)
        assertEquals(0f, cancelled.state.progress)
        assertTrue(cancelled.effects.isEmpty())
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(0, haptics)
    }

    @Test
    fun fastFlingSettlesByVelocityDirectionRegardlessOfHalfway() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )

        // Fling left 30px in 20ms: progress is only 0.15 (< halfway) but velocity reveals.
        val revealFling = controller.fling(xStart = 300f, dx = -30f)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        assertEquals(CardPeelTerminal.Revealed, controller.state.settleTarget)
        assertTrue(controller.state.progress < 0.5f)
        assertTrue(revealFling.isEmpty())
        val revealSettle = controller.settleAll()
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(true, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, haptics)
        assertTrue(revealSettle.contains(CardPeelEffect.PersistTerminal(CardPeelTerminal.Revealed)))

        // Fling right 30px in 20ms: progress is still 0.85 (>= halfway) but velocity covers.
        val coverFling = controller.fling(xStart = 260f, dx = 30f)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        assertEquals(CardPeelTerminal.Covered, controller.state.settleTarget)
        assertTrue(controller.state.progress > 0.5f)
        assertTrue(coverFling.isEmpty())
        controller.settleAll()
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(2, haptics)
    }

    @Test
    fun dragIsReversibleBetweenRevealAndCoverAndProgressStaysBounded() {
        val controller = controller(preferences = InMemoryAppearancePreferences())
        // Default Revealed: drag right to cover, then back left to reveal again inside one gesture.
        controller.dispatch(CardPeelEvent.PointerDown(1L, 265f, 160f, 0L))
        controller.dispatch(CardPeelEvent.PointerMove(1L, 315f, 160f, 100L))
        assertEquals(CardPeelDragAxis.Horizontal, controller.state.dragAxis)
        assertEquals(0.75f, controller.state.progress, 1e-4f)
        controller.dispatch(CardPeelEvent.PointerMove(1L, 265f, 160f, 200L))
        assertEquals(1f, controller.state.progress, 1e-4f)
        controller.dispatch(CardPeelEvent.PointerMove(1L, 165f, 160f, 300L))
        assertEquals(1f, controller.state.progress, 1e-4f, "revealed progress clamps at 1")
        controller.dispatch(CardPeelEvent.PointerMove(1L, 565f, 160f, 400L))
        assertEquals(0f, controller.state.progress, 1e-4f, "cover progress clamps at 0")
        val cancelled = controller.dispatch(CardPeelEvent.PointerCancel)
        assertEquals(CardPeelPhase.Revealed, cancelled.state.phase)
        assertEquals(1f, cancelled.state.progress)

        // External Abort behaves like a card switch or leaving the page.
        controller.dispatch(CardPeelEvent.PointerDown(1L, 280f, 160f, 0L))
        controller.dispatch(CardPeelEvent.PointerMove(1L, 300f, 160f, 50L))
        assertEquals(0.9f, controller.state.progress, 1e-4f)
        val aborted = controller.dispatch(CardPeelEvent.Abort)
        assertEquals(CardPeelPhase.Revealed, aborted.state.phase)
        assertEquals(1f, aborted.state.progress)
        assertTrue(aborted.effects.isEmpty())
    }

    @Test
    fun oneTapToggleRevealsAndCoversAndPersistsTerminalOnly() {
        val preferences = InMemoryAppearancePreferences()
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        val cover = controller.toggle()
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0f, controller.state.progress)
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, haptics)
        assertEquals(CardPeelEffect.PersistTerminal(CardPeelTerminal.Covered), cover.effects.first())

        val reveal = controller.toggle()
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(1f, controller.state.progress)
        assertEquals(true, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(2, haptics)
        assertEquals(CardPeelEffect.PersistTerminal(CardPeelTerminal.Revealed), reveal.effects.first())
    }

    @Test
    fun globalMaskOverridesDragSettleToggleAndSemantics() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        controller.dispatch(CardPeelEvent.PointerDown(1L, 300f, 160f, 0L))
        controller.dispatch(CardPeelEvent.PointerMove(1L, 180f, 160f, 80L))
        assertEquals(0.6f, controller.state.progress, 1e-4f)
        controller.updateEnvironment(globalMasked = true, reducedMotion = false)
        val masked = controller.refreshEnvironment()
        assertEquals(CardPeelPhase.Covered, masked.state.phase)
        assertEquals(0f, masked.state.progress)
        assertTrue(masked.effects.isEmpty())
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(0, haptics)

        val presentation = cardPeelPresentation(controller.state, globalMasked = true)
        assertTrue(presentation.globallyMasked)
        assertTrue(presentation.amountsHidden)
        assertFalse(presentation.showsBalanceText)
        assertFalse(presentation.revealsBalanceSemantics)
        assertTrue(presentation.masksRecentActivity)
        assertEquals(0f, presentation.progress)
        assertFalse(presentation.showFilm)
        assertEquals(CARD_PEEL_MASKED_NOTICE, presentation.maskedNotice)
        val bodyTarget = walletDeckMainBodyTarget(card("acc-a"), privacyHidden = presentation.amountsHidden)
        assertTrue(bodyTarget.contentDescription.contains(CARD_PEEL_MASKED_NOTICE))
        assertFalse(bodyTarget.contentDescription.contains("1,234.56"))
        assertFalse(bodyTarget.contentDescription.any { it in '0'..'9' })

        // While masked, peel drags and toggles are ignored and never overwrite the mask.
        val maskedDown = controller.dispatch(CardPeelEvent.PointerDown(1L, 280f, 160f, 200L))
        assertFalse(maskedDown.ownsPointer)
        val maskedToggle = controller.toggle()
        assertTrue(maskedToggle.effects.isEmpty())
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0, haptics)

        // Settling toward Revealed cancelled by enabling the mask reverts to the committed Covered.
        controller.updateEnvironment(globalMasked = false, reducedMotion = false)
        controller.refreshEnvironment()
        controller.slowDrag(xStart = 290f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        assertEquals(CardPeelTerminal.Revealed, controller.state.settleTarget)
        controller.advance(0.016)
        controller.updateEnvironment(globalMasked = true, reducedMotion = false)
        val cancelledSettle = controller.refreshEnvironment()
        assertEquals(CardPeelPhase.Covered, cancelledSettle.state.phase)
        assertEquals(0f, cancelledSettle.state.progress)
        assertTrue(cancelledSettle.effects.isEmpty())
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(0, haptics)

        // Restoring a stored Revealed preference still checks the global mask first.
        preferences.setCardPeelRevealed(ledger1, accountA.value, true)
        val restored = controller(preferences = preferences, globalMasked = true)
        assertEquals(CardPeelPhase.Revealed, restored.state.phase)
        val restoredPresentation = cardPeelPresentation(restored.state, globalMasked = true)
        assertFalse(restoredPresentation.revealsBalanceSemantics)
        assertTrue(restoredPresentation.masksRecentActivity)
        assertEquals(CARD_PEEL_MASKED_NOTICE, restoredPresentation.maskedNotice)
        restored.refreshEnvironment()
        assertFalse(cardPeelPresentation(restored.state, globalMasked = true).revealsBalanceSemantics)
    }

    @Test
    fun coveredAndMidDragStatesMaskCardSemanticsAndRecentActivity() {
        val item = card("acc-a", "储蓄卡", minorUnits = 123_456L)
        val posting =
            DarkAccountPostingItem(
                postingId = PostingId("p-1"),
                transactionId = TransactionId("tx-1"),
                occurredAt = Instant.parse("2026-03-15T02:00:00Z"),
                dateText = "2026-03-15",
                title = "工作午餐",
                kindLabel = "支出",
                minorUnits = -3_580L,
                currency = cny,
            )

        val revealed = cardPeelPresentation(initialCardPeelState(true), globalMasked = false)
        assertFalse(revealed.amountsHidden)
        assertTrue(revealed.showsBalanceText)
        assertTrue(revealed.revealsBalanceSemantics)
        assertFalse(revealed.masksRecentActivity)
        assertFalse(revealed.showFilm)
        assertEquals(CARD_PEEL_HANDLE_LABEL_COVER, revealed.handleLabel)
        val revealedTarget = walletDeckMainBodyTarget(item, privacyHidden = revealed.amountsHidden)
        assertTrue(revealedTarget.contentDescription.contains(item.account.balanceText))
        val visibleRow = darkRecentActivityRowPresentation(posting, privacyHidden = revealed.masksRecentActivity)
        assertEquals(posting.amountText, visibleRow.amountText)
        assertFalse(visibleRow.contentDescription.contains("金额已隐藏"))

        val covered = cardPeelPresentation(initialCardPeelState(false), globalMasked = false)
        assertTrue(covered.amountsHidden)
        assertFalse(covered.showsBalanceText)
        assertFalse(covered.revealsBalanceSemantics)
        assertTrue(covered.masksRecentActivity)
        assertTrue(covered.showFilm)
        assertEquals(CARD_PEEL_HANDLE_LABEL_REVEAL, covered.handleLabel)
        assertEquals(1f, covered.edgeFraction)
        val coveredTarget = walletDeckMainBodyTarget(item, privacyHidden = covered.amountsHidden)
        assertTrue(coveredTarget.contentDescription.contains(CARD_PEEL_MASKED_NOTICE))
        assertFalse(coveredTarget.contentDescription.contains(item.account.balanceText))
        val coveredRow = darkRecentActivityRowPresentation(posting, privacyHidden = covered.masksRecentActivity)
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, coveredRow.amountText)
        assertTrue(coveredRow.contentDescription.contains("金额已隐藏"))
        assertFalse(coveredRow.contentDescription.contains(posting.amountText))
        assertFalse(coveredRow.amountText.any { it in '0'..'9' })

        // Mid-drag progress before the reveal threshold masks recent activity and accessibility.
        val early =
            CardPeelState(
                phase = CardPeelPhase.Dragging,
                progress = 0.3f,
                committed = CardPeelTerminal.Covered,
                pointerId = 1L,
            )
        val earlyPresentation = cardPeelPresentation(early, globalMasked = false)
        assertTrue(earlyPresentation.amountsHidden)
        assertTrue(earlyPresentation.masksRecentActivity)
        assertFalse(earlyPresentation.revealsBalanceSemantics)
        assertTrue(earlyPresentation.showsBalanceText, "the card itself reveals digits progressively while dragging")
        val late =
            CardPeelState(
                phase = CardPeelPhase.Dragging,
                progress = 0.7f,
                committed = CardPeelTerminal.Covered,
                pointerId = 1L,
            )
        val latePresentation = cardPeelPresentation(late, globalMasked = false)
        assertFalse(latePresentation.amountsHidden)
        assertFalse(latePresentation.masksRecentActivity)
        assertTrue(latePresentation.revealsBalanceSemantics)
        assertEquals(CARD_PEEL_HANDLE_LABEL_COVER, latePresentation.handleLabel)
    }

    @Test
    fun reducedMotionSnapsImmediatelyBetweenCoveredAndRevealedWhileRemainingOperable() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                reducedMotion = true,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        val revealEffects = controller.slowDrag(xStart = 290f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(1f, controller.state.progress)
        assertEquals(true, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, haptics)
        assertTrue(revealEffects.contains(CardPeelEffect.EmitCompletionFeedback(CardPeelTerminal.Revealed)))

        val coverEffects = controller.fling(xStart = 260f, dx = 30f)
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0f, controller.state.progress)
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(2, haptics)
        assertTrue(coverEffects.contains(CardPeelEffect.EmitCompletionFeedback(CardPeelTerminal.Covered)))

        val toggled = controller.toggle()
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(3, haptics)
        assertTrue(toggled.effects.isNotEmpty())
    }

    @Test
    fun reducedMotionEnabledMidSettleSnapsImmediatelyAndEmitsOnce() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        controller.slowDrag(xStart = 290f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        controller.advance(0.016)
        assertTrue(controller.state.phase == CardPeelPhase.Settling)
        assertEquals(0, haptics)
        controller.updateEnvironment(globalMasked = false, reducedMotion = true)
        val snapped = controller.refreshEnvironment()
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(1f, controller.state.progress)
        assertEquals(true, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, haptics)
        assertTrue(snapped.effects.contains(CardPeelEffect.PersistTerminal(CardPeelTerminal.Revealed)))
        controller.advance(0.016)
        assertEquals(1, haptics, "further frames after the snap emit nothing")
    }

    @Test
    fun midDragAndMidSettleCardSwitchImmediatelyAbortsTheOldAccountAnimation() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountB.value, false)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                accountId = accountA,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        // Start a settle on account A toward Covered, then switch to account B mid-animation.
        controller.slowDrag(xStart = 260f, dx = 150f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        assertEquals(CardPeelTerminal.Covered, controller.state.settleTarget)
        controller.advance(0.016)
        assertTrue(controller.state.phase == CardPeelPhase.Settling)
        val switched = controller.bind(ledgerId = ledger1, accountId = accountB)
        assertEquals(CardPeelPhase.Covered, switched.state.phase)
        assertEquals(0f, switched.state.progress)
        assertTrue(switched.effects.isEmpty())
        assertNull(preferences.cardPeelRevealed(ledger1, accountA.value), "the aborted settle never persisted")
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountB.value))
        assertEquals(0, haptics)
        controller.advance(0.016)
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0, haptics)

        // Switching back restores account A's own committed terminal state (default Revealed).
        val back = controller.bind(ledgerId = ledger1, accountId = accountA)
        assertEquals(CardPeelPhase.Revealed, back.state.phase)
        assertEquals(1f, back.state.progress)

        // Mid-drag switch also drops the half-dragged progress immediately.
        controller.dispatch(CardPeelEvent.PointerDown(1L, 280f, 160f, 0L))
        controller.dispatch(CardPeelEvent.PointerMove(1L, 330f, 160f, 80L))
        assertEquals(0.75f, controller.state.progress, 1e-4f)
        val midDragSwitch = controller.bind(ledgerId = ledger1, accountId = accountB)
        assertEquals(CardPeelPhase.Covered, midDragSwitch.state.phase)
        assertEquals(0f, midDragSwitch.state.progress)
        assertNull(preferences.cardPeelRevealed(ledger1, accountA.value))
    }

    @Test
    fun rebindingTheSameScopeStillHonorsTheGlobalMaskAndReducedMotion() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        val controller = controller(preferences = preferences, accountId = accountA)
        controller.slowDrag(xStart = 290f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        val masked = controller.bind(ledgerId = ledger1, accountId = accountA, globalMasked = true)
        assertEquals(CardPeelPhase.Covered, masked.state.phase)
        assertEquals(0f, masked.state.progress)
        assertTrue(masked.effects.isEmpty())
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))

        controller.updateEnvironment(globalMasked = false, reducedMotion = false)
        controller.refreshEnvironment()
        controller.slowDrag(xStart = 290f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        val snapped = controller.bind(ledgerId = ledger1, accountId = accountA, reducedMotion = true)
        assertEquals(CardPeelPhase.Revealed, snapped.state.phase)
        assertEquals(1f, snapped.state.progress)
        assertEquals(true, preferences.cardPeelRevealed(ledger1, accountA.value))
    }

    @Test
    fun perLedgerAndAccountPreferencesRestoreIndependentlyAcrossRestart() {
        val preferences = InMemoryAppearancePreferences()
        val first = controller(preferences = preferences, ledgerId = ledger1, accountId = accountA)
        assertEquals(CardPeelPhase.Revealed, first.state.phase)
        // Account A keeps the default Revealed; account B is explicitly covered.
        val boundB = first.bind(ledgerId = ledger1, accountId = accountB)
        assertEquals(CardPeelPhase.Revealed, boundB.state.phase)
        first.toggle()
        assertEquals(CardPeelPhase.Covered, first.state.phase)
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountB.value))
        assertNull(preferences.cardPeelRevealed(ledger1, accountA.value))

        // Restart: fresh controllers restore each account from the stored terminal state.
        val restartedA = controller(preferences = preferences, ledgerId = ledger1, accountId = accountA)
        val restartedB = controller(preferences = preferences, ledgerId = ledger1, accountId = accountB)
        assertEquals(CardPeelPhase.Revealed, restartedA.state.phase)
        assertEquals(1f, restartedA.state.progress)
        assertEquals(CardPeelPhase.Covered, restartedB.state.phase)
        assertEquals(0f, restartedB.state.progress)

        // The same account ID in ledger 2 does not inherit ledger 1's Covered state.
        val ledger2B = controller(preferences = preferences, ledgerId = ledger2, accountId = accountB)
        assertEquals(CardPeelPhase.Revealed, ledger2B.state.phase)
        assertNull(preferences.cardPeelRevealed(ledger2, accountB.value))
        ledger2B.toggle()
        assertEquals(false, preferences.cardPeelRevealed(ledger2, accountB.value))
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountB.value))
        val ledger2ARestore = controller(preferences = preferences, ledgerId = ledger2, accountId = accountB)
        assertEquals(CardPeelPhase.Covered, ledger2ARestore.state.phase)
        // Ledger 1 account A stays Revealed on restart even after ledger 2 writes.
        assertEquals(CardPeelPhase.Revealed, controller(preferences = preferences, ledgerId = ledger1, accountId = accountA).state.phase)

        // Blank scopes fail closed and never touch storage.
        assertFalse(preferences.setCardPeelRevealed("", accountA.value, false))
        assertFalse(preferences.setCardPeelRevealed(ledger1, "  ", false))
        assertNull(preferences.cardPeelRevealed("", accountA.value))
        assertNull(preferences.cardPeelRevealed(ledger1, ""))
    }

    @Test
    fun peelPreferenceKeysAreStableShortScopedAndCollisionSafe() {
        val first = cardPeelScopedPreferenceKey("ledger_a", "b_c")
        val second = cardPeelScopedPreferenceKey("ledger", "a_b_c")
        assertNotEquals(first, second)
        assertEquals(first, cardPeelScopedPreferenceKey("ledger_a", "b_c"))
        assertNotEquals(first, cardPeelScopedPreferenceKey("ledger_b", "b_c"))
        assertNotEquals(first, cardPeelScopedPreferenceKey("ledger_a", "b_d"))
        assertTrue(first.startsWith(CARD_PEEL_SCOPED_KEY_PREFIX))
        assertTrue(first.length <= 80)
        assertFalse(first.startsWith(CARD_FACE_SCOPED_KEY_PREFIX))
        assertFalse(CARD_PEEL_SCOPED_KEY_PREFIX == CARD_FACE_SCOPED_KEY_PREFIX)
        assertEquals(CardPeelPreference.Valid(true), decodeCardPeelStored(encodeCardPeelStored(true)))
        assertEquals(CardPeelPreference.Valid(false), decodeCardPeelStored(encodeCardPeelStored(false)))
        assertEquals(CardPeelPreference.Corrupted, decodeCardPeelStored("unknown"))
        assertEquals(CardPeelPreference.Missing, decodeCardPeelStored(null))
    }

    @Test
    fun corruptedStoredPeelRestoresCoveredWhileMissingKeepsTheFirstUseDefault() {
        val corrupted = RecordingPeelPreferences(fixedPreference = CardPeelPreference.Corrupted)
        var haptics = 0
        val restored =
            controller(
                preferences = corrupted,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        assertEquals(CardPeelPhase.Covered, restored.state.phase)
        assertEquals(0f, restored.state.progress)
        assertEquals(CardPeelTerminal.Covered, restored.state.committed)
        assertTrue(corrupted.peelWrites.isEmpty(), "restoring a corrupted preference never silently rewrites storage")
        assertEquals(0, haptics)
        assertEquals(CardPeelTerminal.Covered, cardPeelResolvedTerminal(CardPeelPreference.Corrupted))
        assertEquals(CardPeelPhase.Covered, initialCardPeelState(CardPeelPreference.Corrupted).phase)

        val missing = controller(preferences = InMemoryAppearancePreferences())
        assertEquals(CardPeelPhase.Revealed, missing.state.phase)
        assertEquals(1f, missing.state.progress)
        assertEquals(CardPeelTerminal.Revealed, missing.state.committed)

        val validCovered = InMemoryAppearancePreferences()
        validCovered.setCardPeelRevealed(ledger1, accountA.value, false)
        assertEquals(CardPeelPhase.Covered, controller(preferences = validCovered).state.phase)
        assertTrue(cardPeelPresentation(restored.state, globalMasked = false).amountsHidden)

        val rebinding =
            controller(
                preferences = RecordingPeelPreferences(fixedPreference = CardPeelPreference.Corrupted),
                ledgerId = ledger1,
                accountId = accountB,
            )
        assertEquals(CardPeelPhase.Covered, rebinding.state.phase)
        assertEquals(CardPeelTerminal.Covered, rebinding.state.committed)
    }

    @Test
    fun failedRevealPersistenceStaysCoveredSuppressesFeedbackAndRetryCommitsOnlyAfterSuccess() {
        val delegate = InMemoryAppearancePreferences()
        delegate.setCardPeelRevealed(ledger1, accountA.value, false)
        val preferences = RecordingPeelPreferences(delegate = delegate, failPeelWrites = true)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        assertEquals(CardPeelPhase.Covered, controller.state.phase)

        val failed = controller.toggle()
        assertEquals(CardPeelPhase.Covered, controller.state.phase, "a failed reveal must not commit Revealed")
        assertEquals(0f, controller.state.progress)
        assertEquals(CardPeelTerminal.Covered, controller.state.committed)
        assertEquals(CardPeelTerminal.Revealed, controller.persistenceFailure)
        assertEquals(CARD_PEEL_PERSIST_FAILED_MESSAGE, controller.persistenceMessage)
        assertTrue(failed.effects.isEmpty(), "failed persistence emits no success effect")
        assertEquals(0, haptics)
        assertEquals(false, delegate.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, preferences.peelWrites.size)

        assertFalse(controller.retryPersistence())
        assertEquals(CardPeelTerminal.Revealed, controller.persistenceFailure)
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0, haptics)

        preferences.failPeelWrites = false
        assertTrue(controller.retryPersistence())
        assertNull(controller.persistenceFailure)
        assertNull(controller.persistenceMessage)
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(1f, controller.state.progress)
        assertEquals(CardPeelTerminal.Revealed, controller.state.committed)
        assertEquals(true, delegate.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(1, haptics)
        assertTrue(controller.retryPersistence(), "retrying with no pending failure is a clean no-op")
        assertEquals(1, haptics)
    }

    @Test
    fun failedCoverPersistenceKeepsUiSafelyCoveredSuppressesFeedbackAndRetryClearsStatus() {
        val delegate = InMemoryAppearancePreferences()
        val preferences = RecordingPeelPreferences(delegate = delegate, failPeelWrites = true)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)

        val failed = controller.toggle()
        assertEquals(CardPeelPhase.Covered, controller.state.phase, "a failed cover stays safely covered in memory")
        assertEquals(0f, controller.state.progress)
        assertEquals(CardPeelTerminal.Covered, controller.state.committed)
        assertTrue(failed.effects.isEmpty(), "failed persistence emits no success effect")
        assertEquals(0, haptics)
        assertEquals(CardPeelTerminal.Covered, controller.persistenceFailure)
        assertEquals(CARD_PEEL_PERSIST_FAILED_MESSAGE, controller.persistenceMessage)
        assertNull(delegate.cardPeelRevealed(ledger1, accountA.value), "failed cover leaves storage untouched")
        val presentation = cardPeelPresentation(controller.state, globalMasked = false)
        assertTrue(presentation.amountsHidden)
        assertFalse(presentation.showsBalanceText)
        assertFalse(presentation.revealsBalanceSemantics)
        assertTrue(presentation.masksRecentActivity)

        assertFalse(controller.retryPersistence())
        preferences.failPeelWrites = false
        assertTrue(controller.retryPersistence())
        assertNull(controller.persistenceFailure)
        assertNull(controller.persistenceMessage)
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(false, delegate.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(0, haptics, "retrying an already-covered UI does not replay feedback")
    }

    @Test
    fun settleCompletionWhosePersistFailsNeverEmitsFeedbackAndRevertsSafely() {
        val delegate = InMemoryAppearancePreferences()
        delegate.setCardPeelRevealed(ledger1, accountA.value, false)
        val preferences = RecordingPeelPreferences(delegate = delegate, failPeelWrites = true)
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        controller.slowDrag(xStart = 300f, dx = -110f, steps = 8, stepTimeMillis = 80L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        val effects = controller.settleAll()
        assertTrue(effects.isEmpty())
        assertEquals(CardPeelPhase.Covered, controller.state.phase)
        assertEquals(0f, controller.state.progress)
        assertEquals(CardPeelTerminal.Covered, controller.state.committed)
        assertEquals(CardPeelTerminal.Revealed, controller.persistenceFailure)
        assertEquals(CARD_PEEL_PERSIST_FAILED_MESSAGE, controller.persistenceMessage)
        assertEquals(0, haptics)
        assertEquals(false, delegate.cardPeelRevealed(ledger1, accountA.value))
    }

    @Test
    fun completionFeedbackRespectsPolicyCapabilitiesAndHonestSound() {
        var haptics = 0
        var sounds = 0
        val soundClaimedButUnsupported =
            controller(
                preferences = InMemoryAppearancePreferences(),
                policy =
                    FeedbackPolicy(
                        hapticsAvailable = true,
                        hapticFeedbackEnabled = true,
                        soundAvailable = false,
                        soundFeedbackEnabled = true,
                    ),
                onHaptic = { haptics += 1 },
                onSound = { sounds += 1 },
            )
        soundClaimedButUnsupported.toggle()
        assertEquals(1, haptics)
        assertEquals(0, sounds, "a platform without sound capability stays a clean no-op")

        var disabledHaptics = 0
        var disabledSounds = 0
        val userDisabled =
            controller(
                preferences = InMemoryAppearancePreferences(),
                policy =
                    FeedbackPolicy(
                        hapticsAvailable = true,
                        hapticFeedbackEnabled = false,
                        soundAvailable = false,
                        soundFeedbackEnabled = false,
                    ),
                onHaptic = { disabledHaptics += 1 },
                onSound = { disabledSounds += 1 },
            )
        userDisabled.toggle()
        assertEquals(0, disabledHaptics)
        assertEquals(0, disabledSounds)

        var desktopHaptics = 0
        var desktopSounds = 0
        val desktopNone =
            controller(
                preferences = InMemoryAppearancePreferences(hapticFeedback = true, soundFeedback = true),
                policy =
                    FeedbackPolicy(
                        hapticsAvailable = false,
                        hapticFeedbackEnabled = true,
                        soundAvailable = false,
                        soundFeedbackEnabled = true,
                    ),
                onHaptic = { desktopHaptics += 1 },
                onSound = { desktopSounds += 1 },
            )
        desktopNone.toggle()
        assertEquals(0, desktopHaptics)
        assertEquals(0, desktopSounds)

        var soundOnly = 0
        var hapticOnly = 0
        val capableSound =
            controller(
                preferences = InMemoryAppearancePreferences(),
                policy =
                    FeedbackPolicy(
                        hapticsAvailable = false,
                        hapticFeedbackEnabled = true,
                        soundAvailable = true,
                        soundFeedbackEnabled = true,
                    ),
                onHaptic = { hapticOnly += 1 },
                onSound = { soundOnly += 1 },
            )
        capableSound.toggle()
        assertEquals(0, hapticOnly)
        assertEquals(1, soundOnly)

        // Sound defaults off even on a capable platform.
        var defaultSound = 0
        val soundOffByDefault =
            controller(
                preferences = InMemoryAppearancePreferences(),
                policy = FeedbackPolicy(hapticsAvailable = false, soundAvailable = true, soundFeedbackEnabled = false),
                onSound = { defaultSound += 1 },
            )
        soundOffByDefault.toggle()
        assertEquals(0, defaultSound)
    }

    @Test
    fun repeatedThresholdCrossingsThatRevertNeverEmitSuccessFeedback() {
        val preferences = InMemoryAppearancePreferences()
        var haptics = 0
        val controller =
            controller(
                preferences = preferences,
                policy = FeedbackPolicy(hapticsAvailable = true, hapticFeedbackEnabled = true),
                onHaptic = { haptics += 1 },
            )
        // Multi-crossing horizontal drag from Revealed: 0.8 -> 0.6 -> 0.4 -> 0.6 -> 0.8, all slow.
        val path =
            listOf(
                0L to 270f,
                200L to 310f,
                400L to 350f,
                600L to 390f,
                800L to 350f,
                1_000L to 310f,
                1_200L to 350f,
                1_400L to 310f,
            )
        controller.dispatch(CardPeelEvent.PointerDown(1L, path.first().second, 160f, path.first().first))
        for (index in 1 until path.size) {
            val (time, x) = path[index]
            controller.dispatch(CardPeelEvent.PointerMove(1L, x, 160f, time))
            assertTrue(controller.state.progress < 1f)
        }
        assertEquals(0.8f, controller.state.progress, 1e-4f)
        controller.dispatch(CardPeelEvent.PointerUp(1L, 310f, 160f, 1_410L))
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        assertEquals(CardPeelTerminal.Revealed, controller.state.settleTarget)
        assertEquals(0, haptics, "crossing the threshold during the drag never emits")
        val settleEffects = controller.settleAll()
        assertTrue(settleEffects.isEmpty())
        assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        assertEquals(0, haptics)
        assertNull(preferences.cardPeelRevealed(ledger1, accountA.value))

        // Now a real slow cover crossing below halfway emits exactly once at completion.
        val coverEffects = controller.slowDrag(xStart = 260f, dx = 140f, steps = 7, stepTimeMillis = 90L)
        assertEquals(CardPeelPhase.Settling, controller.state.phase)
        assertEquals(CardPeelTerminal.Covered, controller.state.settleTarget)
        assertTrue(coverEffects.isEmpty())
        controller.advance(0.016)
        assertEquals(0, haptics, "settling frames never emit feedback")
        val finish = controller.settleAll()
        assertEquals(1, haptics)
        assertEquals(false, preferences.cardPeelRevealed(ledger1, accountA.value))
        assertEquals(
            listOf(
                CardPeelEffect.PersistTerminal(CardPeelTerminal.Covered),
                CardPeelEffect.EmitCompletionFeedback(CardPeelTerminal.Covered),
            ),
            finish,
        )
    }

    @Test
    fun filmGeometryAndVisualDampingStayBoundedInsideTheCard() {
        assertTrue(cardPeelVisualProgress(-1f) == 0f)
        assertTrue(cardPeelVisualProgress(2f) == 1f)
        assertEquals(0f, cardPeelVisualProgress(0f))
        assertEquals(1f, cardPeelVisualProgress(1f))
        val half = cardPeelVisualProgress(0.5f)
        assertTrue(half > 0f && half < 0.5f, "visual damping lags the logical progress")
        assertTrue(cardPeelVisualProgress(0.25f) < cardPeelVisualProgress(0.5f))

        for (progress in listOf(-1f, 0f, 0.1f, 0.25f, 0.5f, 0.75f, 1f, 2f)) {
            val visual = cardPeelVisualProgress(progress)
            assertTrue(visual in 0f..1f)
            for (velocity in listOf(-10f, -1.5f, 0f, 1.5f, 10f)) {
                val geometry = cardPeelFilmGeometry(visual, velocity)
                assertTrue(geometry.edgeFraction in 0f..1f)
                assertTrue(geometry.curlWidthFraction in 0f..CARD_PEEL_CURL_MAX_FRACTION)
                assertTrue(geometry.curlWidthFraction <= geometry.edgeFraction + 1e-6f)
                assertTrue(geometry.curlBowFraction in -1f..1f)
                assertTrue(geometry.sheenAlpha in 0f..CARD_PEEL_SHEEN_MAX_ALPHA)
                assertEquals(1f - visual, geometry.edgeFraction, 1e-5f)
            }
        }
        val fast = cardPeelFilmGeometry(0.5f, 6f)
        val slow = cardPeelFilmGeometry(0.5f, 0f)
        assertTrue(fast.curlWidthFraction > slow.curlWidthFraction)
        assertTrue(fast.curlBowFraction > 0f)
        assertTrue(cardPeelFilmGeometry(0.5f, -6f).curlBowFraction < 0f)
        assertEquals(0f, cardPeelFilmGeometry(0f, 0f).sheenAlpha)
        assertEquals(0f, cardPeelFilmGeometry(1f, 0f).sheenAlpha)
        assertTrue(cardPeelFilmGeometry(0.5f, 0f).sheenAlpha > 0f)

        // Damping only changes the visual progress: the reducer's logical progress stays linear.
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger1, accountA.value, false)
        val controller = controller(preferences = preferences)
        controller.dispatch(CardPeelEvent.PointerDown(1L, 280f, 160f, 0L))
        controller.dispatch(CardPeelEvent.PointerMove(1L, 180f, 160f, 80L))
        assertEquals(0.5f, controller.state.progress, 1e-4f)
        val midVisual = cardPeelPresentation(controller.state, globalMasked = false).visualProgress
        assertTrue(midVisual < controller.state.progress)
    }
}

/** Local helpers kept outside the public API to avoid leaking presentation-only state. */
private data class CardPeelTransitionResult(
    val ownsPointer: Boolean,
    val effects: List<CardPeelEffect>,
)

/** Delegates every preference except peel state to an in-memory store and records peel writes. */
private class RecordingPeelPreferences(
    private val delegate: AppearancePreferences = InMemoryAppearancePreferences(),
    var failPeelWrites: Boolean = false,
    private val fixedPreference: CardPeelPreference? = null,
) : AppearancePreferences by delegate {
    val peelWrites = mutableListOf<Triple<String, String, Boolean>>()

    override fun cardPeelPreference(
        ledgerId: String,
        accountId: String,
    ): CardPeelPreference = fixedPreference ?: delegate.cardPeelPreference(ledgerId, accountId)

    override fun setCardPeelRevealed(
        ledgerId: String,
        accountId: String,
        revealed: Boolean,
    ): Boolean {
        peelWrites += Triple(ledgerId, accountId, revealed)
        if (failPeelWrites) return false
        return delegate.setCardPeelRevealed(ledgerId, accountId, revealed)
    }
}
