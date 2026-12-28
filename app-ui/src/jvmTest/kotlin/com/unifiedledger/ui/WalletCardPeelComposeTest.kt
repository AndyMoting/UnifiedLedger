package com.unifiedledger.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.CARD_PEEL_HANDLE_LABEL_COVER
import com.unifiedledger.ui.shell.CARD_PEEL_HANDLE_LABEL_REVEAL
import com.unifiedledger.ui.shell.CARD_PEEL_MASKED_NOTICE
import com.unifiedledger.ui.shell.CARD_PEEL_PERSIST_FAILED_MESSAGE
import com.unifiedledger.ui.shell.CARD_PEEL_PERSIST_RETRY_LABEL
import com.unifiedledger.ui.shell.CardPeelController
import com.unifiedledger.ui.shell.CardPeelEvent
import com.unifiedledger.ui.shell.CardPeelHostLifecycle
import com.unifiedledger.ui.shell.CardPeelPhase
import com.unifiedledger.ui.shell.CardPeelRect
import com.unifiedledger.ui.shell.CardPeelSettlingDriver
import com.unifiedledger.ui.shell.CardPeelTerminal
import com.unifiedledger.ui.shell.CardTilt
import com.unifiedledger.ui.shell.CardTiltProvider
import com.unifiedledger.ui.shell.CardTiltRegistration
import com.unifiedledger.ui.shell.DarkAssetAccountItem
import com.unifiedledger.ui.shell.LocalCardTiltProvider
import com.unifiedledger.ui.shell.NoopCardTiltRegistration
import com.unifiedledger.ui.shell.WalletCardAccount
import com.unifiedledger.ui.shell.WalletCardDeck
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * B08 Part 2 Compose integration evidence: rendered handle hit regions, scroll arbitration, pointer
 * cancellation, account/ledger reset, mask-first semantics across animation frames and owner-level
 * focus/foreground/disposal abort.
 */
@OptIn(ExperimentalComposeUiApi::class)
class WalletCardPeelComposeTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val ledger = "ledger-1"
    private val accA = AccountId("acc-a")
    private val accB = AccountId("acc-b")
    private val accC = AccountId("acc-c")

    private fun account(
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

    private fun peelController(
        preferences: AppearancePreferences = InMemoryAppearancePreferences(),
        accountId: AccountId? = accA,
        reducedMotion: Boolean = true,
        haptics: MutableList<Int> = mutableListOf(),
    ): CardPeelController =
        CardPeelController(
            preferences = preferences,
            ledgerId = ledger,
            accountId = accountId,
            reducedMotion = reducedMotion,
            feedbackPolicy =
                FeedbackPolicy(
                    reducedMotion = reducedMotion,
                    hapticsAvailable = true,
                    hapticFeedbackEnabled = true,
                ),
            onHaptic = { haptics += 1 },
        )

    private fun settlingController(
        preferences: AppearancePreferences,
        haptics: MutableList<Int>,
        pointerId: Long = 1L,
    ): CardPeelController {
        val controller = peelController(preferences = preferences, reducedMotion = false, haptics = haptics)
        controller.handleBounds = CardPeelRect(0f, 0f, 44f, 44f)
        controller.travelPx = 200f
        controller.touchSlopPx = 12f
        startRevealSettle(controller, pointerId)
        return controller
    }

    private fun startRevealSettle(
        controller: CardPeelController,
        pointerId: Long,
        baseTimeMillis: Long = 0L,
    ) {
        controller.dispatch(CardPeelEvent.PointerDown(pointerId, 30f, 22f, baseTimeMillis))
        controller.dispatch(CardPeelEvent.PointerMove(pointerId, -80f, 22f, baseTimeMillis + 100L))
        controller.dispatch(CardPeelEvent.PointerUp(pointerId, -80f, 22f, baseTimeMillis + 120L))
    }

    @Composable
    private fun TestDeckHost(
        accounts: List<WalletCardAccount>,
        activeAccountId: AccountId?,
        controller: CardPeelController,
        preferences: AppearancePreferences = InMemoryAppearancePreferences(),
        masked: Boolean = false,
        policy: FeedbackPolicy = FeedbackPolicy(reducedMotion = true),
        onSelectAccount: (AccountId) -> Unit = {},
        onOpenAccountFlow: (AccountId) -> Unit = {},
        ledgerGenerationKey: Int = 0,
    ) {
        CompositionLocalProvider(
            LocalAppearancePreferences provides preferences,
            LocalAmountMask provides masked,
            LocalFeedbackPolicy provides policy,
        ) {
            DarkLedgerTheme {
                WalletCardDeck(
                    accounts = accounts,
                    activeAccountId = activeAccountId,
                    onSelectAccount = onSelectAccount,
                    onOpenAccountFlow = onOpenAccountFlow,
                    peel = controller,
                    ledgerId = ledger,
                    ledgerGenerationKey = ledgerGenerationKey,
                )
            }
        }
    }

    @Test
    fun renderedHandleHitRegionPeelsWhileOutsideHandleCyclesTheDeck() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val selections = mutableListOf<AccountId>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                TestDeckHost(
                    accounts = listOf(account("acc-a"), account("acc-b"), account("acc-c")),
                    activeAccountId = accA,
                    controller = controller,
                    preferences = preferences,
                    onSelectAccount = { selections += it },
                )
            }
        try {
            scene.render()
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            val center = handle.centerOffset()
            scene.press(center, 1_000L)
            scene.render()
            scene.move(Offset(center.x - 110f, center.y), 1_060L)
            scene.render()
            scene.release(Offset(center.x - 110f, center.y), 1_080L)
            scene.render()
            assertEquals(CardPeelPhase.Revealed, controller.state.phase)
            assertEquals(true, preferences.cardPeelRevealed(ledger, accA.value))
            assertEquals(1, haptics.size)
            assertTrue(selections.isEmpty(), "a handle drag must never cycle the deck")

            val body = assertNotNull(scene.findNodeContainingDescription("点按查看账户流水"))
            val bodyCenter = body.centerOffset()
            scene.press(bodyCenter, 2_000L)
            scene.render()
            scene.move(Offset(bodyCenter.x - 90f, bodyCenter.y), 2_060L)
            scene.render()
            scene.release(Offset(bodyCenter.x - 90f, bodyCenter.y), 2_080L)
            scene.render()
            assertEquals(listOf(accB), selections, "outside-handle drag must still cycle the deck")
            assertEquals(CardPeelPhase.Revealed, controller.state.phase)
        } finally {
            scene.close()
        }
    }

    @Test
    fun scrollParentStealsVerticalHandleDragWithoutPeelingOrFeedback() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val scrollState = ScrollState(0)
        val scene =
            ImageComposeScene(width = 360, height = 360, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalAppearancePreferences provides preferences,
                    LocalAmountMask provides false,
                    LocalFeedbackPolicy provides FeedbackPolicy(reducedMotion = true),
                ) {
                    DarkLedgerTheme {
                        Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
                            WalletCardDeck(
                                accounts = listOf(account("acc-a"), account("acc-b")),
                                activeAccountId = accA,
                                onSelectAccount = {},
                                onOpenAccountFlow = {},
                                peel = controller,
                                ledgerId = ledger,
                            )
                            Spacer(Modifier.height(700.dp))
                        }
                    }
                }
            }
        try {
            scene.render()
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            val center = handle.centerOffset()
            scene.sendPointerEvent(
                eventType = PointerEventType.Press,
                position = center,
                timeMillis = 1_000L,
                type = PointerType.Touch,
            )
            scene.render()
            scene.sendPointerEvent(
                eventType = PointerEventType.Move,
                position = Offset(center.x, center.y - 50f),
                timeMillis = 1_020L,
                type = PointerType.Touch,
            )
            scene.render()
            scene.sendPointerEvent(
                eventType = PointerEventType.Move,
                position = Offset(center.x, center.y - 140f),
                timeMillis = 1_060L,
                type = PointerType.Touch,
            )
            scene.render()
            scene.sendPointerEvent(
                eventType = PointerEventType.Release,
                position = Offset(center.x, center.y - 140f),
                timeMillis = 1_080L,
                type = PointerType.Touch,
                nativeEvent = "release",
            )
            scene.render()
            assertTrue(scrollState.value > 0, "vertical drag on the handle should scroll the parent page")
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(false, preferences.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test
    fun horizontalHandleDragNeverScrollsTheParentPage() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val scrollState = ScrollState(0)
        val scene =
            ImageComposeScene(width = 360, height = 360, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalAppearancePreferences provides preferences,
                    LocalAmountMask provides false,
                    LocalFeedbackPolicy provides FeedbackPolicy(reducedMotion = true),
                ) {
                    DarkLedgerTheme {
                        Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
                            WalletCardDeck(
                                accounts = listOf(account("acc-a"), account("acc-b")),
                                activeAccountId = accA,
                                onSelectAccount = {},
                                onOpenAccountFlow = {},
                                peel = controller,
                                ledgerId = ledger,
                            )
                            Spacer(Modifier.height(700.dp))
                        }
                    }
                }
            }
        try {
            scene.render()
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            val center = handle.centerOffset()
            scene.press(center, 1_000L)
            scene.render()
            scene.move(Offset(center.x - 110f, center.y), 1_060L)
            scene.render()
            scene.release(Offset(center.x - 110f, center.y), 1_080L)
            scene.render()
            assertEquals(CardPeelPhase.Revealed, controller.state.phase)
            assertEquals(true, preferences.cardPeelRevealed(ledger, accA.value))
            assertEquals(0, scrollState.value, "a horizontal handle drag must never scroll the page")
            assertEquals(1, haptics.size)
        } finally {
            scene.close()
        }
    }

    @Test
    fun consumedPointerReleaseCancelsInsteadOfCommitting() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalAppearancePreferences provides preferences,
                    LocalAmountMask provides false,
                    LocalFeedbackPolicy provides FeedbackPolicy(reducedMotion = true),
                ) {
                    DarkLedgerTheme {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                if (event.type == PointerEventType.Release) {
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                    },
                        ) {
                            WalletCardDeck(
                                accounts = listOf(account("acc-a"), account("acc-b")),
                                activeAccountId = accA,
                                onSelectAccount = {},
                                onOpenAccountFlow = {},
                                peel = controller,
                                ledgerId = ledger,
                            )
                        }
                    }
                }
            }
        try {
            scene.render()
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            val center = handle.centerOffset()
            scene.press(center, 1_000L)
            scene.render()
            scene.move(Offset(center.x - 110f, center.y), 1_060L)
            scene.render()
            assertEquals(CardPeelPhase.Dragging, controller.state.phase)
            assertTrue(controller.state.progress > 0.5f)
            scene.release(Offset(center.x - 110f, center.y), 1_080L)
            scene.render()
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(false, preferences.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test
    fun platformCancelReleaseNeverCommitsOrEmitsFeedback() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalAppearancePreferences provides preferences,
                    LocalAmountMask provides false,
                    LocalFeedbackPolicy provides FeedbackPolicy(reducedMotion = true),
                ) {
                    DarkLedgerTheme {
                        WalletCardDeck(
                            accounts = listOf(account("acc-a"), account("acc-b")),
                            activeAccountId = accA,
                            onSelectAccount = {},
                            onOpenAccountFlow = {},
                            peel = controller,
                            ledgerId = ledger,
                        )
                    }
                }
            }
        try {
            scene.render()
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            val center = handle.centerOffset()
            scene.press(center, 1_000L)
            scene.render()
            scene.move(Offset(center.x - 110f, center.y), 1_060L)
            scene.render()
            assertEquals(CardPeelPhase.Dragging, controller.state.phase)
            assertTrue(controller.state.progress > 0.5f)
            scene.sendPointerEvent(
                eventType = PointerEventType.Release,
                position = Offset(center.x - 110f, center.y),
                timeMillis = 1_080L,
                button = PointerButton.Primary,
            )
            scene.render()
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(false, preferences.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test
    fun disposingTheHandleMidDragCancelsWithoutCommitPersistenceOrFeedback() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val masked = mutableStateOf(false)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalAppearancePreferences provides preferences,
                    LocalAmountMask provides masked.value,
                    LocalFeedbackPolicy provides FeedbackPolicy(reducedMotion = true),
                ) {
                    DarkLedgerTheme {
                        WalletCardDeck(
                            accounts = listOf(account("acc-a"), account("acc-b")),
                            activeAccountId = accA,
                            onSelectAccount = {},
                            onOpenAccountFlow = {},
                            peel = controller,
                            ledgerId = ledger,
                        )
                    }
                }
            }
        try {
            scene.render()
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            val center = handle.centerOffset()
            scene.press(center, 1_000L)
            scene.render()
            scene.move(Offset(center.x - 110f, center.y), 1_060L)
            scene.render()
            assertEquals(CardPeelPhase.Dragging, controller.state.phase)
            assertTrue(controller.state.progress > 0.5f)
            masked.value = true
            scene.render()
            scene.render()
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(false, preferences.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test
    fun accountSwitchMidDragResetsDeckMotionAndCancelsTheStalePointer() {
        val preferences = InMemoryAppearancePreferences()
        val activeId = mutableStateOf(accA)
        val generation = mutableStateOf(0)
        val selections = mutableListOf<AccountId>()
        val controller = peelController(preferences = preferences, reducedMotion = true)
        val accounts = listOf(account("acc-a"), account("acc-b"), account("acc-c"))
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                TestDeckHost(
                    accounts = accounts,
                    activeAccountId = activeId.value,
                    controller = controller,
                    preferences = preferences,
                    onSelectAccount = { selections += it },
                    ledgerGenerationKey = generation.value,
                )
            }
        try {
            scene.render()
            val bodyA = assertNotNull(scene.findNodeContainingDescription("acc-a，资产"))
            val start = bodyA.centerOffset()
            scene.press(start, 1_000L)
            scene.render()
            scene.move(Offset(start.x - 80f, start.y), 1_060L)
            scene.render()
            assertTrue(selections.isEmpty())
            activeId.value = accB
            scene.render()
            scene.release(Offset(start.x - 80f, start.y), 1_120L)
            scene.render()
            assertTrue(selections.isEmpty(), "a stale pointer stream must be cancelled when the account changes")

            val bodyB = assertNotNull(scene.findNodeContainingDescription("acc-b，资产"))
            val startB = bodyB.centerOffset()
            scene.press(startB, 2_000L)
            scene.render()
            scene.move(Offset(startB.x - 80f, startB.y), 2_060L)
            scene.render()
            scene.release(Offset(startB.x - 80f, startB.y), 2_080L)
            scene.render()
            assertEquals(listOf(accC), selections)

            val bodyAgain = assertNotNull(scene.findNodeContainingDescription("acc-b，资产"))
            val startAgain = bodyAgain.centerOffset()
            scene.press(startAgain, 3_000L)
            scene.render()
            scene.move(Offset(startAgain.x - 80f, startAgain.y), 3_060L)
            scene.render()
            generation.value = 1
            scene.render()
            scene.release(Offset(startAgain.x - 80f, startAgain.y), 3_120L)
            scene.render()
            assertEquals(listOf(accC), selections, "a ledger identity change must also cancel stale pointer state")
        } finally {
            scene.close()
        }
    }

    @Test
    fun coveredSemanticsNeverLeakBalanceAndRealButtonActionsWork() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val openedFlows = mutableListOf<AccountId>()
        val hiddenAccount = account("acc-a", name = "储蓄卡", minorUnits = 987_654_321L)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                TestDeckHost(
                    accounts = listOf(hiddenAccount, account("acc-b", name = "钱包")),
                    activeAccountId = accA,
                    controller = controller,
                    preferences = preferences,
                    onOpenAccountFlow = { openedFlows += it },
                )
            }
        try {
            scene.render()
            val balanceText = hiddenAccount.account.balanceText
            val coveredTexts = scene.allTextStrings()
            assertTrue(coveredTexts.any { it.contains(CARD_PEEL_MASKED_NOTICE) })
            assertTrue(coveredTexts.none { it.contains(balanceText) }, "covered card semantics must not expose the balance")
            assertFalse(coveredTexts.any { it.contains("987654321") })

            val body = assertNotNull(scene.findNodeContainingDescription("点按查看账户流水"))
            val bodyAction = assertNotNull(body.config[SemanticsActions.OnClick].action)
            bodyAction.invoke()
            assertEquals(listOf(accA), openedFlows)

            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            assertEquals(Role.Button, handle.config[SemanticsProperties.Role])
            val toggle = assertNotNull(handle.config[SemanticsActions.OnClick].action)
            toggle.invoke()
            scene.render()
            assertEquals(CardPeelPhase.Revealed, controller.state.phase)
            assertEquals(true, preferences.cardPeelRevealed(ledger, accA.value))
            assertEquals(1, haptics.size)
            val revealedTexts = scene.allTextStrings()
            assertTrue(revealedTexts.any { it.contains(balanceText) })
            assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_COVER))
        } finally {
            scene.close()
        }
    }

    @Test
    fun maskedAnimationFramesNeverLeakTheBalance() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, true)
        val controller = peelController(preferences = preferences, reducedMotion = false)
        val masked = mutableStateOf(false)
        val initialAccount = account("acc-a", name = "储蓄卡", minorUnits = 987_654_321L)
        val updatedAccount = account("acc-a", name = "储蓄卡", minorUnits = 111_111_111L)
        val accounts = mutableStateOf(listOf(initialAccount, account("acc-b", name = "钱包")))
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalAppearancePreferences provides preferences,
                    LocalAmountMask provides masked.value,
                    LocalFeedbackPolicy provides FeedbackPolicy(reducedMotion = false),
                ) {
                    DarkLedgerTheme {
                        WalletCardDeck(
                            accounts = accounts.value,
                            activeAccountId = accA,
                            onSelectAccount = {},
                            onOpenAccountFlow = {},
                            peel = controller,
                            ledgerId = ledger,
                        )
                    }
                }
            }
        try {
            val initialSignature = scene.renderSignature(0L)
            val initialBalanceText = initialAccount.account.balanceText
            val updatedBalanceText = updatedAccount.account.balanceText
            assertTrue(scene.allTextStrings().any { it.contains(initialBalanceText) })
            assertTrue(scene.allTextStrings().none { it.contains(updatedBalanceText) })

            // Change the amount on the same object key so QuietAmountText starts its rolling roll.
            accounts.value = listOf(updatedAccount, account("acc-b", name = "钱包"))
            val rollingSignatures = mutableListOf<Int>()
            for (frame in 1..8) {
                rollingSignatures += scene.renderSignature(frame * FRAME_NANOS)
            }
            assertTrue(
                rollingSignatures.distinct().size >= 2,
                "same-object amount change must drive a rolling animation before masking",
            )
            assertTrue(initialSignature != rollingSignatures.last(), "rolling frame must paint new pixels")

            // Mask mid-roll: the immediate placeholder branch must drop digits and stale pixels.
            masked.value = true
            val maskedSignature = scene.renderSignature(9 * FRAME_NANOS)
            assertMaskedWithoutBalance(scene, initialBalanceText, updatedBalanceText)
            for (frame in 10..30) {
                assertEquals(
                    maskedSignature,
                    scene.renderSignature(frame * FRAME_NANOS),
                    "masked frame $frame leaked stale animation pixels",
                )
                assertMaskedWithoutBalance(scene, initialBalanceText, updatedBalanceText)
            }
            assertEquals(CardPeelPhase.Revealed, controller.state.phase)

            masked.value = false
            scene.render(31 * FRAME_NANOS)
            val unmaskedTexts = scene.allTextStrings()
            assertTrue(unmaskedTexts.any { it.contains(updatedBalanceText) })
            assertTrue(unmaskedTexts.none { it.contains(initialBalanceText) })
        } finally {
            scene.close()
        }
    }

    private fun assertMaskedWithoutBalance(
        scene: ImageComposeScene,
        initialBalanceText: String,
        updatedBalanceText: String,
    ) {
        val texts = scene.allTextStrings()
        assertTrue(texts.none { it.contains(initialBalanceText) }, "masked frame leaked old balance text")
        assertTrue(texts.none { it.contains(updatedBalanceText) }, "masked frame leaked updated balance text")
        assertTrue(texts.none { it.contains("987654321") || it.contains("111111111") }, "masked frame leaked amount digits")
        assertTrue(texts.any { it.contains(CARD_PEEL_MASKED_NOTICE) }, "masked frame must show the mask notice")
    }

    @Test
    fun failedPersistenceSurfacesRetryStatusAndRetryButtonCommitsAfterRecovery() {
        val preferences = FlakyPeelPreferences()
        preferences.delegate.setCardPeelRevealed(ledger, accA.value, false)
        preferences.failWrites = true
        val haptics = mutableListOf<Int>()
        val controller = peelController(preferences = preferences, reducedMotion = true, haptics = haptics)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                TestDeckHost(
                    accounts = listOf(account("acc-a"), account("acc-b")),
                    activeAccountId = accA,
                    controller = controller,
                    preferences = preferences,
                )
            }
        try {
            scene.render()
            val handle = assertNotNull(scene.findNodeByDescription(CARD_PEEL_HANDLE_LABEL_REVEAL))
            assertNotNull(handle.config[SemanticsActions.OnClick].action).invoke()
            scene.render()
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(CardPeelTerminal.Revealed, controller.persistenceFailure)
            assertEquals(false, preferences.delegate.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
            assertTrue(scene.allTextStrings().any { it.contains(CARD_PEEL_PERSIST_FAILED_MESSAGE) })
            val retry = assertNotNull(scene.findNodeByDescription(CARD_PEEL_PERSIST_RETRY_LABEL))
            val action = assertNotNull(retry.config[SemanticsActions.OnClick].action)

            // Both the failure message and retry button must sit outside the peeled/clipped body.
            val body = assertNotNull(scene.findNodeContainingDescription("点按查看账户流水"))
            val failureText = assertNotNull(scene.findNodeWithText(CARD_PEEL_PERSIST_FAILED_MESSAGE))
            val bodyBounds = body.boundsInRoot
            val failureBounds = failureText.boundsInRoot
            val retryBounds = retry.boundsInRoot
            assertTrue(failureBounds.width > 0f && failureBounds.height > 0f)
            assertTrue(retryBounds.width > 0f && retryBounds.height > 0f)
            assertTrue(
                failureBounds.bottom <= bodyBounds.top + 0.5f,
                "failure message must be laid out outside the clipped balance surface",
            )
            assertTrue(
                retryBounds.bottom <= bodyBounds.top + 0.5f,
                "retry button must be laid out outside the clipped balance surface",
            )
            assertTrue(failureBounds.left >= 0f && failureBounds.top >= 0f && failureBounds.right <= 360f)
            assertTrue(retryBounds.left >= 0f && retryBounds.top >= 0f && retryBounds.right <= 360f)

            preferences.failWrites = false
            action.invoke()
            scene.render()
            assertEquals(CardPeelPhase.Revealed, controller.state.phase)
            assertEquals(true, preferences.delegate.cardPeelRevealed(ledger, accA.value))
            assertEquals(1, haptics.size)
            assertTrue(scene.allTextStrings().none { it.contains(CARD_PEEL_PERSIST_FAILED_MESSAGE) })
            assertNull(controller.persistenceFailure)
        } finally {
            scene.close()
        }
    }

    @Test
    fun focusLossDuringSettlingAbortsWithoutPersistenceOrFeedback() {
        val preferences = FlakyPeelPreferences()
        preferences.delegate.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = settlingController(preferences, haptics)
        val windowInfo = TestWindowInfo(initialFocused = true, snapshotBacked = false)
        val tiltProvider = TestTiltProvider(initialForeground = true)
        val scene =
            ImageComposeScene(width = 120, height = 120, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalWindowInfo provides windowInfo,
                    LocalCardTiltProvider provides tiltProvider,
                ) {
                    CardPeelHostLifecycle(controller)
                    CardPeelSettlingDriver(controller)
                }
            }
        try {
            // Probe how many 16ms advances the settling spring needs to reach its commit frame.
            val probePreferences =
                InMemoryAppearancePreferences().apply {
                    setCardPeelRevealed(ledger, accA.value, false)
                }
            val probe = settlingController(probePreferences, mutableListOf())
            var lastSettlingProgress = 0f
            var lastSettlingVelocity = 0f
            var advancesToCommit = 0
            while (probe.state.phase == CardPeelPhase.Settling) {
                lastSettlingProgress = probe.state.progress
                lastSettlingVelocity = probe.state.velocity
                probe.advance(FRAME_SECONDS)
                advancesToCommit += 1
                assertTrue(advancesToCommit < 500)
            }
            assertEquals(CardPeelPhase.Revealed, probe.state.phase)
            assertTrue(advancesToCommit > 2)

            // Drive the real frame clock/loop to the final settling frame, then lose window focus
            // without recomposition: only the live host-active guard can stop the final commit.
            scene.render(0L)
            assertEquals(CardPeelPhase.Settling, controller.state.phase)
            var nanos = 0L
            var rendered = 0
            while (
                !(
                    controller.state.phase == CardPeelPhase.Settling &&
                        abs(controller.state.progress - lastSettlingProgress) < 1e-7f &&
                        abs(controller.state.velocity - lastSettlingVelocity) < 1e-7f
                )
            ) {
                nanos += FRAME_NANOS
                scene.render(nanos)
                rendered += 1
                assertEquals(CardPeelPhase.Settling, controller.state.phase, "settled before final settling frame")
                assertTrue(rendered < 500)
            }
            windowInfo.focused = false
            scene.render(nanos + FRAME_NANOS)
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(CardPeelTerminal.Covered, controller.state.committed)
            assertEquals(0, preferences.peelWriteAttempts)
            assertEquals(false, preferences.delegate.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())

            // Foreground-loss callback aborts synchronously without waiting for recomposition.
            windowInfo.focused = true
            controller.handleBounds = CardPeelRect(0f, 0f, 44f, 44f)
            controller.travelPx = 200f
            controller.touchSlopPx = 12f
            startRevealSettle(controller, pointerId = 2L, baseTimeMillis = 200L)
            assertEquals(CardPeelPhase.Settling, controller.state.phase)
            tiltProvider.setForeground(false)
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(0, preferences.peelWriteAttempts)
            assertEquals(false, preferences.delegate.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
            assertNull(controller.persistenceFailure)

            // Disposal during settling also aborts with zero persistence or feedback.
            tiltProvider.setForeground(true)
            scene.render(nanos + 2 * FRAME_NANOS)
            startRevealSettle(controller, pointerId = 3L, baseTimeMillis = 400L)
            assertEquals(CardPeelPhase.Settling, controller.state.phase)
            scene.setContent { }
            scene.render(nanos + 3 * FRAME_NANOS)
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(false, preferences.delegate.cardPeelRevealed(ledger, accA.value))
            assertEquals(0, preferences.peelWriteAttempts)
            assertTrue(haptics.isEmpty())
            assertNull(controller.persistenceFailure)
        } finally {
            scene.close()
        }
    }

    @Test
    fun focusLossThenRegainBeforeNextFrameAbortsSettlingPeel() {
        val preferences = FlakyPeelPreferences()
        preferences.delegate.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = settlingController(preferences, haptics)
        val windowInfo = TestWindowInfo(initialFocused = true, snapshotBacked = false)
        val tiltProvider = TestTiltProvider(initialForeground = true)
        val scene =
            ImageComposeScene(width = 120, height = 120, density = Density(1f)) {
                CompositionLocalProvider(
                    LocalWindowInfo provides windowInfo,
                    LocalCardTiltProvider provides tiltProvider,
                ) {
                    CardPeelHostLifecycle(controller)
                    CardPeelSettlingDriver(controller)
                }
            }
        try {
            val probePreferences =
                InMemoryAppearancePreferences().apply {
                    setCardPeelRevealed(ledger, accA.value, false)
                }
            val probe = settlingController(probePreferences, mutableListOf())
            var lastSettlingProgress = 0f
            var lastSettlingVelocity = 0f
            while (probe.state.phase == CardPeelPhase.Settling) {
                lastSettlingProgress = probe.state.progress
                lastSettlingVelocity = probe.state.velocity
                probe.advance(FRAME_SECONDS)
            }
            assertEquals(CardPeelPhase.Revealed, probe.state.phase)

            scene.render(0L)
            assertEquals(CardPeelPhase.Settling, controller.state.phase)
            var nanos = 0L
            var rendered = 0
            while (
                !(
                    controller.state.phase == CardPeelPhase.Settling &&
                        abs(controller.state.progress - lastSettlingProgress) < 1e-7f &&
                        abs(controller.state.velocity - lastSettlingVelocity) < 1e-7f
                )
            ) {
                nanos += FRAME_NANOS
                scene.render(nanos)
                rendered += 1
                assertEquals(CardPeelPhase.Settling, controller.state.phase, "settled before final settling frame")
                assertTrue(rendered < 500)
            }

            // Desktop-like focus loss followed immediately by regain before the next frame: the
            // synchronous callback aborts the peel and bumps the generation captured by the driver.
            val generationBefore = controller.focusLossGeneration
            tiltProvider.setForeground(false)
            tiltProvider.setForeground(true)
            assertEquals(true, tiltProvider.foreground)
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertTrue(controller.focusLossGeneration > generationBefore)

            // The next frame would have been the final committing frame; the old settle must not.
            scene.render(nanos + FRAME_NANOS)
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(CardPeelTerminal.Covered, controller.state.committed)
            assertEquals(0, preferences.peelWriteAttempts)
            assertEquals(false, preferences.delegate.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
            assertNull(controller.persistenceFailure)
        } finally {
            scene.close()
        }
    }

    @Test
    fun deckDisposalDuringSettlingAbortsWithoutPersistenceOrFeedback() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setCardPeelRevealed(ledger, accA.value, false)
        val haptics = mutableListOf<Int>()
        val controller = settlingController(preferences, haptics)
        val showDeck = mutableStateOf(true)
        val scene =
            ImageComposeScene(width = 360, height = 420, density = Density(1f)) {
                if (showDeck.value) {
                    TestDeckHost(
                        accounts = listOf(account("acc-a"), account("acc-b")),
                        activeAccountId = accA,
                        controller = controller,
                        preferences = preferences,
                    )
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        try {
            scene.render()
            assertEquals(CardPeelPhase.Settling, controller.state.phase)
            showDeck.value = false
            scene.render()
            assertEquals(CardPeelPhase.Covered, controller.state.phase)
            assertEquals(0f, controller.state.progress)
            assertEquals(false, preferences.cardPeelRevealed(ledger, accA.value))
            assertTrue(haptics.isEmpty())
        } finally {
            scene.close()
        }
    }

    private fun ImageComposeScene.renderSignature(nanoTime: Long = 0L): Int = render(nanoTime).encodeToData()?.bytes?.contentHashCode() ?: 0

    private fun ImageComposeScene.press(
        position: Offset,
        timeMillis: Long,
    ) {
        sendPointerEvent(
            eventType = PointerEventType.Press,
            position = position,
            timeMillis = timeMillis,
            button = PointerButton.Primary,
        )
    }

    private fun ImageComposeScene.move(
        position: Offset,
        timeMillis: Long,
    ) {
        sendPointerEvent(
            eventType = PointerEventType.Move,
            position = position,
            timeMillis = timeMillis,
        )
    }

    private fun ImageComposeScene.release(
        position: Offset,
        timeMillis: Long,
    ) {
        sendPointerEvent(
            eventType = PointerEventType.Release,
            position = position,
            timeMillis = timeMillis,
            button = PointerButton.Primary,
            nativeEvent = "release",
        )
    }

    private fun ImageComposeScene.allNodes(): List<SemanticsNode> {
        val root = semanticsOwners.firstOrNull()?.rootSemanticsNode ?: return emptyList()
        val nodes = mutableListOf<SemanticsNode>()

        fun visit(node: SemanticsNode) {
            nodes += node
            node.children.forEach(::visit)
        }
        visit(root)
        return nodes
    }

    private fun ImageComposeScene.findNodeByDescription(description: String): SemanticsNode? =
        allNodes().firstOrNull { node ->
            node.config.contains(SemanticsProperties.ContentDescription) &&
                node.config[SemanticsProperties.ContentDescription].any { it == description }
        }

    private fun ImageComposeScene.findNodeContainingDescription(text: String): SemanticsNode? =
        allNodes().firstOrNull { node ->
            node.config.contains(SemanticsProperties.ContentDescription) &&
                node.config[SemanticsProperties.ContentDescription].any { it.contains(text) }
        }

    private fun ImageComposeScene.findNodeWithText(text: String): SemanticsNode? =
        allNodes().firstOrNull { node ->
            node.config.contains(SemanticsProperties.Text) &&
                node.config[SemanticsProperties.Text].any { it.text.contains(text) }
        }

    private fun SemanticsNode.centerOffset(): Offset {
        val rect = boundsInRoot
        return Offset((rect.left + rect.right) / 2f, (rect.top + rect.bottom) / 2f)
    }

    private fun ImageComposeScene.allTextStrings(): List<String> =
        allNodes().flatMap { node ->
            val texts =
                if (node.config.contains(SemanticsProperties.Text)) {
                    node.config[SemanticsProperties.Text].map { it.text }
                } else {
                    emptyList()
                }
            val descriptions =
                if (node.config.contains(SemanticsProperties.ContentDescription)) {
                    node.config[SemanticsProperties.ContentDescription]
                } else {
                    emptyList()
                }
            texts + descriptions
        }

    private class TestWindowInfo(
        initialFocused: Boolean,
        private val snapshotBacked: Boolean = true,
    ) : WindowInfo {
        private var plainFocused: Boolean = initialFocused
        private var snapshotFocused: Boolean by mutableStateOf(initialFocused)

        var focused: Boolean
            get() = if (snapshotBacked) snapshotFocused else plainFocused
            set(value) {
                if (snapshotBacked) snapshotFocused = value else plainFocused = value
            }

        override val isWindowFocused: Boolean
            get() = focused
    }

    private class TestTiltProvider(
        initialForeground: Boolean,
    ) : CardTiltProvider {
        private var foregroundState: Boolean by mutableStateOf(initialForeground)
        private val listeners = mutableListOf<(Boolean) -> Unit>()

        override val available: Boolean = false

        override val foreground: Boolean
            get() = foregroundState

        override fun register(listener: (CardTilt) -> Unit): CardTiltRegistration = NoopCardTiltRegistration

        override fun observeForeground(listener: (Boolean) -> Unit): CardTiltRegistration {
            listeners += listener
            return CardTiltRegistration { listeners.remove(listener) }
        }

        fun setForeground(value: Boolean) {
            if (foregroundState == value) return
            foregroundState = value
            listeners.toList().forEach { listener -> listener(value) }
        }
    }

    private class FlakyPeelPreferences : AppearancePreferences by InMemoryAppearancePreferences() {
        val delegate: InMemoryAppearancePreferences = InMemoryAppearancePreferences()
        var failWrites: Boolean = false
        var peelWriteAttempts: Int = 0

        override fun cardPeelPreference(
            ledgerId: String,
            accountId: String,
        ): CardPeelPreference = delegate.cardPeelPreference(ledgerId, accountId)

        override fun setCardPeelRevealed(
            ledgerId: String,
            accountId: String,
            revealed: Boolean,
        ): Boolean {
            peelWriteAttempts += 1
            if (failWrites) return false
            return delegate.setCardPeelRevealed(ledgerId, accountId, revealed)
        }
    }

    private companion object {
        const val FRAME_NANOS: Long = 16_000_000L
        const val FRAME_SECONDS: Double = 0.016
    }
}
