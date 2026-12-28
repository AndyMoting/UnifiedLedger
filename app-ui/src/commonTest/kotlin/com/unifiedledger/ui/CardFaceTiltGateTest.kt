package com.unifiedledger.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.unifiedledger.ui.shell.CardTilt
import com.unifiedledger.ui.shell.CardTiltConditions
import com.unifiedledger.ui.shell.CardTiltModality
import com.unifiedledger.ui.shell.CardTiltProvider
import com.unifiedledger.ui.shell.CardTiltRegistration
import com.unifiedledger.ui.shell.CardTiltSampler
import com.unifiedledger.ui.shell.UnavailableCardTiltProvider
import com.unifiedledger.ui.shell.cardBoundsVisibleInViewport
import com.unifiedledger.ui.shell.cardTiltConditions
import com.unifiedledger.ui.shell.cardTiltFromPointer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Lifecycle gate vectors for the bounded tilt sampling port (register/unregister counts). */
class CardFaceTiltGateTest {
    private class FakeTiltProvider(
        override val available: Boolean = true,
        initialForeground: Boolean = true,
    ) : CardTiltProvider {
        private var foregroundState: Boolean = initialForeground
        private val foregroundObservers = mutableListOf<(Boolean) -> Unit>()
        private var activeListener: ((CardTilt) -> Unit)? = null

        var registerCount: Int = 0
            private set
        var unregisterCount: Int = 0
            private set
        var activeCount: Int = 0
            private set
        var maxActive: Int = 0
            private set

        override val foreground: Boolean get() = foregroundState

        override fun register(listener: (CardTilt) -> Unit): CardTiltRegistration {
            registerCount += 1
            activeCount += 1
            maxActive = maxOf(maxActive, activeCount)
            activeListener = listener
            var active = true
            return CardTiltRegistration {
                if (active) {
                    active = false
                    activeCount -= 1
                    unregisterCount += 1
                    if (activeListener === listener) activeListener = null
                }
            }
        }

        override fun observeForeground(listener: (Boolean) -> Unit): CardTiltRegistration {
            foregroundObservers += listener
            return CardTiltRegistration { foregroundObservers.remove(listener) }
        }

        fun setForeground(value: Boolean) {
            foregroundState = value
            foregroundObservers.toList().forEach { observer -> observer(value) }
        }

        fun emit(tilt: CardTilt) {
            activeListener?.invoke(tilt)
        }
    }

    @Test
    fun listenerRegistersOnceAndDropsToZeroAcrossExitBackgroundModalAndReentry() {
        val provider = FakeTiltProvider()
        var last: CardTilt? = null
        val sampler = CardTiltSampler(provider) { next -> last = next }
        sampler.attach()
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)
        assertFalse(sampler.isSampling)

        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(1, provider.activeCount)
        assertEquals(1, sampler.activeRegistrationCount)
        assertTrue(sampler.isSampling)

        repeat(5) {
            sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        }
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.registerCount)
        assertEquals(1, provider.maxActive)

        provider.emit(CardTilt(4f, -7f))
        assertEquals(CardTilt.of(1f, -1f), last)

        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = true, reducedMotion = false))
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)
        assertFalse(sampler.isSampling)
        assertEquals(CardTilt.Neutral, last)

        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.maxActive)

        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = true))
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.maxActive)

        provider.setForeground(false)
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)
        provider.setForeground(true)
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.maxActive)

        sampler.updateConditions(CardTiltConditions(visible = false, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.maxActive)
        sampler.updateConditions(CardTiltConditions(visible = false, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)

        sampler.close()
        sampler.close()
        assertEquals(0, provider.activeCount)
        assertEquals(1, provider.maxActive)
        assertEquals(provider.registerCount, provider.unregisterCount)
    }

    @Test
    fun backgroundWhileModalOpenResumesWithoutDuplicateListener() {
        val provider = FakeTiltProvider()
        var last: CardTilt = CardTilt.Neutral
        val sampler = CardTiltSampler(provider) { next -> last = next }
        sampler.attach()
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(1, provider.activeCount)
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = true, reducedMotion = false))
        provider.setForeground(false)
        assertEquals(0, provider.activeCount)
        provider.setForeground(true)
        assertEquals(0, provider.activeCount)
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.maxActive)
        provider.emit(CardTilt.of(0.25f, -0.25f))
        assertEquals(CardTilt.of(0.25f, -0.25f), last)
        sampler.close()
        assertEquals(0, provider.activeCount)
    }

    @Test
    fun everyShellAndAssetsModalDropsListenerToZeroAndReentryRestoresIt() {
        val provider = FakeTiltProvider()
        val sampler = CardTiltSampler(provider) { }
        sampler.attach()
        val modalities =
            listOf(
                "create-account" to CardTiltModality(createAccountOpen = true),
                "account-flow" to CardTiltModality(accountFlowOpen = true),
                "quick-entry" to CardTiltModality(quickEntryOpen = true),
                "customization" to CardTiltModality(customizationOpen = true),
                "all-accounts" to CardTiltModality(allAccountsOpen = true),
                "search" to CardTiltModality(searchOpen = true),
                "detail" to CardTiltModality(detailOpen = true),
                "recycle-bin" to CardTiltModality(recycleBinOpen = true),
                "annotation-edit" to CardTiltModality(annotationEditOpen = true),
                "route-replacement" to CardTiltModality(routeReplacementOpen = true),
                "lending" to CardTiltModality(lendingPositionsOpen = true),
                "mine" to CardTiltModality(mineOpen = true),
                "budget-sheet" to CardTiltModality(budgetSheetOpen = true),
                "restore-terminal" to CardTiltModality(restoreTerminalOpen = true),
                "account-manager" to CardTiltModality(accountManagerOpen = true),
            )
        // On-screen primary card, no modal: listener count 1.
        sampler.updateConditions(cardTiltConditions(visible = true, modality = CardTiltModality()))
        assertEquals(1, provider.activeCount)
        for ((name, modality) in modalities) {
            assertTrue(modality.anyOpen, name)
            // Modal overlay: listener count 1 -> 0.
            sampler.updateConditions(cardTiltConditions(visible = true, modality = modality))
            assertEquals(0, provider.activeCount, "$name must pause tilt sampling")
            assertEquals(0, sampler.activeRegistrationCount, name)
            // Modal closes with the card still on-screen: 0 -> 1 without duplicates.
            sampler.updateConditions(cardTiltConditions(visible = true, modality = CardTiltModality()))
            assertEquals(1, provider.activeCount, "$name dismissal must resume sampling")
            assertEquals(1, provider.maxActive, name)
        }
        assertEquals(
            CardTiltModality(searchOpen = true, detailOpen = true, allAccountsOpen = true).or(CardTiltModality(mineOpen = true)),
            CardTiltModality(searchOpen = true, detailOpen = true, allAccountsOpen = true, mineOpen = true),
        )
        sampler.close()
        assertEquals(0, provider.activeCount)
    }

    @Test
    fun viewportIntersectionDrivesVisibilityAcrossScrollOffscreenAndModalTransitions() {
        val viewportWidth = 400
        val viewportHeight = 600
        val onScreen = Rect(0f, 80f, 400f, 320f)
        val partiallyVisible = Rect(0f, 560f, 400f, 760f)
        val scrolledOffscreen = Rect(0f, 620f, 400f, 900f)
        val aboveViewport = Rect(0f, -300f, 400f, -20f)
        assertTrue(cardBoundsVisibleInViewport(onScreen, viewportWidth, viewportHeight))
        assertTrue(cardBoundsVisibleInViewport(partiallyVisible, viewportWidth, viewportHeight))
        assertFalse(cardBoundsVisibleInViewport(scrolledOffscreen, viewportWidth, viewportHeight))
        assertFalse(cardBoundsVisibleInViewport(aboveViewport, viewportWidth, viewportHeight))
        assertFalse(cardBoundsVisibleInViewport(onScreen, 0, viewportHeight))
        assertFalse(cardBoundsVisibleInViewport(Rect(0f, 0f, 0f, 0f), viewportWidth, viewportHeight))

        val provider = FakeTiltProvider()
        val sampler = CardTiltSampler(provider) { }
        sampler.attach()
        sampler.updateConditions(
            cardTiltConditions(
                visible = cardBoundsVisibleInViewport(onScreen, viewportWidth, viewportHeight),
                modality = CardTiltModality(),
            ),
        )
        assertEquals(1, provider.activeCount)
        // Scroll the primary card offscreen: 1 -> 0.
        sampler.updateConditions(
            cardTiltConditions(
                visible = cardBoundsVisibleInViewport(scrolledOffscreen, viewportWidth, viewportHeight),
                modality = CardTiltModality(),
            ),
        )
        assertEquals(0, provider.activeCount)
        assertEquals(0, sampler.activeRegistrationCount)
        // Scroll it back onscreen: 0 -> 1.
        sampler.updateConditions(
            cardTiltConditions(
                visible = cardBoundsVisibleInViewport(partiallyVisible, viewportWidth, viewportHeight),
                modality = CardTiltModality(),
            ),
        )
        assertEquals(1, provider.activeCount)
        // A shell modal while onscreen: 1 -> 0 -> 1 again.
        sampler.updateConditions(
            cardTiltConditions(visible = true, modality = CardTiltModality(quickEntryOpen = true)),
        )
        assertEquals(0, provider.activeCount)
        sampler.updateConditions(cardTiltConditions(visible = true, modality = CardTiltModality()))
        assertEquals(1, provider.activeCount)
        assertEquals(1, provider.maxActive)
        assertEquals(provider.registerCount, provider.unregisterCount + 1)
        sampler.close()
        assertEquals(0, provider.activeCount)
    }

    @Test
    fun noSensorProviderNeverRegistersAndPointerFallbackRemainsAvailable() {
        val provider = FakeTiltProvider(available = false)
        var last: CardTilt? = null
        val sampler = CardTiltSampler(provider) { next -> last = next }
        sampler.attach()
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(0, provider.registerCount)
        assertEquals(0, provider.activeCount)
        assertFalse(sampler.isSampling)
        assertTrue(last == null || last == CardTilt.Neutral)

        assertEquals(CardTilt.Neutral, cardTiltFromPointer(Offset(50f, 50f), 100f, 100f))
        val pointer = cardTiltFromPointer(Offset(90f, 10f), 100f, 100f)
        assertTrue(pointer.x in -1f..1f && pointer.y in -1f..1f)
        assertTrue(pointer.x > 0.5f)

        val unavailable = CardTiltSampler(UnavailableCardTiltProvider) { }
        unavailable.attach()
        unavailable.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertFalse(unavailable.isSampling)
        assertEquals(0, unavailable.activeRegistrationCount)
        unavailable.close()
        assertEquals(0, unavailable.activeRegistrationCount)
    }

    @Test
    fun nullProviderAndUpdateBeforeAttachStayInertUntilEnabled() {
        val sampler = CardTiltSampler(provider = null) { }
        sampler.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertFalse(sampler.isSampling)
        sampler.attach()
        assertFalse(sampler.isSampling)
        sampler.close()
        assertEquals(0, sampler.activeRegistrationCount)

        val provider = FakeTiltProvider(initialForeground = false)
        val delayed = CardTiltSampler(provider) { }
        delayed.updateConditions(CardTiltConditions(visible = true, foreground = true, modalOpen = false, reducedMotion = false))
        assertEquals(0, provider.activeCount)
        delayed.attach()
        assertEquals(0, provider.activeCount)
        provider.setForeground(true)
        assertEquals(1, provider.activeCount)
        delayed.close()
        assertEquals(0, provider.activeCount)
    }
}
