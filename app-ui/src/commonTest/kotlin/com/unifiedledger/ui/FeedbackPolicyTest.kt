package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DARK_SOUND_FEEDBACK_SUBTITLE
import com.unifiedledger.ui.shell.DARK_SOUND_FEEDBACK_UNAVAILABLE_SUBTITLE
import com.unifiedledger.ui.shell.DarkSoundFeedbackControl
import com.unifiedledger.ui.shell.QUIET_ICON_SWELL
import com.unifiedledger.ui.shell.QUIET_PRESS_SWELL
import com.unifiedledger.ui.shell.QuietGlassButtonMotion
import com.unifiedledger.ui.shell.darkSoundFeedbackControl
import com.unifiedledger.ui.shell.quietMochiHapticProfile
import ui.feice.mochi.utils.MochiHapticProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Feedback policy contract: platform capability + system reduced-motion signal + user preferences
 * combine purely; reduced motion keeps a static pressed state and missing hardware is a no-op.
 */
class FeedbackPolicyTest {
    @Test
    fun conservativeDefaultHasNoHardwareAndRemainsSilent() {
        val policy = FeedbackPolicy()
        assertFalse(policy.reducedMotionActive)
        assertFalse(policy.hapticActive)
        assertFalse(policy.soundActive)
        assertTrue(policy.staticPressedStateVisible)
        var calls = 0
        assertEquals(0, policy.emitConfirmation(onHaptic = { calls++ }, onSound = { calls++ }))
        assertEquals(0, calls)
    }

    @Test
    fun preferencesAndCapabilitiesCombineIntoEffectiveChannels() {
        val preferences = InMemoryAppearancePreferences()
        val defaults = FeedbackPolicy.resolve(preferences = preferences, capabilities = FeedbackCapabilities.Full)
        assertFalse(defaults.reducedMotionActive)
        assertTrue(defaults.hapticActive)
        assertFalse(defaults.soundActive, "sound feedback must default off")

        preferences.setReducedMotion(true)
        preferences.setHapticFeedback(false)
        preferences.setSoundFeedback(true)
        val toggled = FeedbackPolicy.resolve(preferences = preferences, capabilities = FeedbackCapabilities.Full)
        assertTrue(toggled.reducedMotionActive)
        assertFalse(toggled.hapticActive)
        assertTrue(toggled.soundActive)
        var hapticCalls = 0
        var soundCalls = 0
        assertEquals(1, toggled.emitConfirmation(onHaptic = { hapticCalls++ }, onSound = { soundCalls++ }))
        assertEquals(0, hapticCalls)
        assertEquals(1, soundCalls)
    }

    @Test
    fun systemReducedMotionSignalCombinesWithUserPreference() {
        assertTrue(systemReducedMotionActive(0f))
        assertTrue(systemReducedMotionActive(-1f))
        assertTrue(systemReducedMotionActive(Float.NaN))
        assertTrue(systemReducedMotionActive(Float.POSITIVE_INFINITY))
        assertFalse(systemReducedMotionActive(1f))
        assertFalse(systemReducedMotionActive(null))

        val preferences = InMemoryAppearancePreferences()
        val userOffSystemOn =
            FeedbackPolicy.resolve(
                preferences = preferences,
                capabilities = FeedbackCapabilities.Full,
                systemReducedMotion = true,
            )
        assertTrue(userOffSystemOn.reducedMotionActive)
        val userOnSystemOff =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(reducedMotion = true),
                capabilities = FeedbackCapabilities.Full,
                systemReducedMotion = false,
            )
        assertTrue(userOnSystemOff.reducedMotionActive)
        // Haptics and sound are confirmation channels, not motion: reduced motion leaves them on.
        assertTrue(userOnSystemOff.hapticActive)
        assertFalse(userOnSystemOff.soundActive)
        // Folding in the system signal later keeps the user's motion preference too.
        assertTrue(
            FeedbackPolicy(reducedMotion = true).withSystemReducedMotion(false).reducedMotionActive,
        )
        assertTrue(
            FeedbackPolicy(reducedMotion = false).withSystemReducedMotion(true).reducedMotionActive,
        )
    }

    @Test
    fun platformWithoutHardwareIsACleanNoOpEvenWhenUserTogglesAreOn() {
        val preferences =
            InMemoryAppearancePreferences(
                reducedMotion = true,
                hapticFeedback = true,
                soundFeedback = true,
            )
        val policy = FeedbackPolicy.resolve(preferences = preferences, capabilities = FeedbackCapabilities.None)
        assertTrue(policy.reducedMotionActive)
        assertFalse(policy.hapticActive)
        assertFalse(policy.soundActive)
        var hapticCalls = 0
        var soundCalls = 0
        assertFalse(policy.emitHaptic { hapticCalls++ })
        assertFalse(policy.emitSound { soundCalls++ })
        assertEquals(0, policy.emitConfirmation(onHaptic = { hapticCalls++ }, onSound = { soundCalls++ }))
        assertEquals(0, hapticCalls)
        assertEquals(0, soundCalls)
        assertTrue(policy.staticPressedStateVisible)
    }

    @Test
    fun reducedMotionStillShowsAStaticPressedStateOnButtons() {
        val policy =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(reducedMotion = true),
                capabilities = FeedbackCapabilities.Full,
            )
        assertTrue(policy.reducedMotionActive)
        val motion = QuietGlassButtonMotion()
        motion.begin(reduced = policy.reducedMotionActive)
        assertTrue(motion.isPressed, "pressed state must stay visible under reduced motion")
        assertEquals(1f, motion.pressure, 1e-6f)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-6f)
        assertEquals(1f + QUIET_ICON_SWELL, motion.iconScale, 1e-6f)
        assertFalse(motion.isAnimating, "reduced motion must not run the spring")

        motion.release(reduced = policy.reducedMotionActive)
        assertFalse(motion.isPressed)
        assertEquals(1f, motion.scale, 1e-6f)
        assertEquals(1f, motion.iconScale, 1e-6f)
        assertEquals(0f, motion.pressure, 1e-6f)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun pressGateConfirmsAtMostOncePerGestureAndNeverOnFrames() {
        val policy =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(hapticFeedback = true, soundFeedback = false),
                capabilities = FeedbackCapabilities.Full,
            )
        val gate = QuietPressFeedbackGate(policy)
        assertFalse(gate.confirm(), "confirmation before a press must not fire")

        gate.onPress()
        repeat(120) { gate.onFrame() }
        var hapticCalls = 0
        var soundCalls = 0
        assertTrue(gate.confirm(onHaptic = { hapticCalls++ }, onSound = { soundCalls++ }))
        assertFalse(gate.confirm(onHaptic = { hapticCalls++ }, onSound = { soundCalls++ }))
        repeat(120) { gate.onFrame() }
        assertEquals(1, hapticCalls, "one confirmation per gesture")
        assertEquals(0, soundCalls, "sound is off by default")

        gate.onRelease()
        assertFalse(gate.confirm(onHaptic = { hapticCalls++ }), "released gesture cannot confirm")
        assertEquals(1, hapticCalls)

        gate.onPress()
        gate.onCancel()
        assertFalse(gate.confirm(onHaptic = { hapticCalls++ }), "cancelled gesture emits nothing")
        assertEquals(1, hapticCalls)

        gate.onPress()
        assertTrue(gate.confirm(onHaptic = { hapticCalls++ }))
        assertEquals(2, hapticCalls)
    }

    @Test
    fun pressGateIsSilentWithoutHardwareCapabilities() {
        val policy =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(hapticFeedback = true, soundFeedback = true),
                capabilities = FeedbackCapabilities.None,
            )
        val gate = QuietPressFeedbackGate(policy)
        var calls = 0
        gate.onPress()
        assertFalse(gate.confirm(onHaptic = { calls++ }, onSound = { calls++ }))
        gate.onFrame()
        assertFalse(gate.confirm(onHaptic = { calls++ }, onSound = { calls++ }))
        assertEquals(0, calls)
    }

    @Test
    fun mochiHapticProfileIsSilencedWhenPolicyDisablesOrLacksHaptics() {
        val enabled =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(hapticFeedback = true),
                capabilities = FeedbackCapabilities.Full,
            )
        assertTrue(enabled.hapticsEnabled)
        assertEquals(MochiHapticProfile.IosLike, quietMochiHapticProfile(enabled.hapticsEnabled))

        val userDisabled =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(hapticFeedback = false),
                capabilities = FeedbackCapabilities.Full,
            )
        assertFalse(userDisabled.hapticsEnabled)
        assertEquals(MochiHapticProfile.Off, quietMochiHapticProfile(userDisabled.hapticsEnabled))

        val noHardware =
            FeedbackPolicy.resolve(
                preferences = InMemoryAppearancePreferences(hapticFeedback = true),
                capabilities = FeedbackCapabilities.None,
            )
        assertFalse(noHardware.hapticsEnabled)
        assertEquals(MochiHapticProfile.Off, quietMochiHapticProfile(noHardware.hapticsEnabled))
    }

    @Test
    fun unavailableSoundFeedbackIsShownDisabledWithoutErasingStoredPreference() {
        assertEquals(
            DarkSoundFeedbackControl(
                available = true,
                checked = true,
                subtitle = DARK_SOUND_FEEDBACK_SUBTITLE,
            ),
            darkSoundFeedbackControl(soundAvailable = true, soundFeedbackEnabled = true),
        )
        assertEquals(
            DarkSoundFeedbackControl(
                available = true,
                checked = false,
                subtitle = DARK_SOUND_FEEDBACK_SUBTITLE,
            ),
            darkSoundFeedbackControl(soundAvailable = true, soundFeedbackEnabled = false),
        )
        assertEquals(
            DarkSoundFeedbackControl(
                available = false,
                checked = false,
                subtitle = DARK_SOUND_FEEDBACK_UNAVAILABLE_SUBTITLE,
            ),
            darkSoundFeedbackControl(soundAvailable = false, soundFeedbackEnabled = true),
        )
        val preferences = InMemoryAppearancePreferences(soundFeedback = true)
        val policy =
            FeedbackPolicy.resolve(
                preferences = preferences,
                capabilities = FeedbackCapabilities(haptics = false, sound = false),
            )
        assertFalse(policy.soundAvailable)
        assertFalse(policy.soundActive)
        assertTrue(preferences.soundFeedback(), "stored preference stays intact for a later capable build")
    }
}
