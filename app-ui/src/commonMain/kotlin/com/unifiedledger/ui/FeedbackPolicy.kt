package com.unifiedledger.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Hardware channels a platform can drive for optional confirmation feedback. Desktop exposes none,
 * so haptic and sound requests become clean no-ops there instead of simulated effects.
 */
@Immutable
data class FeedbackCapabilities(
    val haptics: Boolean = false,
    val sound: Boolean = false,
) {
    companion object {
        /** No hardware haptics or sound channel: every feedback request is a no-op. */
        val None = FeedbackCapabilities()

        /** Both confirmation channels are available to the platform. */
        val Full = FeedbackCapabilities(haptics = true, sound = true)
    }
}

/**
 * Platform-level feedback capabilities resolved at composition time. Desktop/JVM has no haptic
 * hardware and keeps sound as a no-op; Android checks the device's Vibrator before enabling haptics.
 */
@Composable
expect fun rememberPlatformFeedbackCapabilities(): FeedbackCapabilities

/** Platform sound channel for confirmed selections; desktop keeps a clean no-op. */
@Composable
expect fun rememberPlatformSoundFeedback(): () -> Unit

/**
 * Interprets the platform animation scale: a disabled (zero), non-finite or negative scale means
 * the system asks for reduced motion. A missing scale is treated as normal motion.
 */
fun systemReducedMotionActive(animationScale: Float?): Boolean = animationScale != null && (!animationScale.isFinite() || animationScale <= 0f)

/**
 * Pure combination of platform capability, system reduced-motion signal and user preferences.
 *
 * - [reducedMotionActive] is true when either the system or the user asks for reduced motion;
 *   buttons still keep their pressed state, only spring travel and amount rolling are removed.
 * - [hapticActive] requires a haptic-capable platform *and* the user's haptic toggle.
 * - [soundActive] requires a sound-capable platform *and* the user's sound toggle, which defaults
 *   to off.
 */
@Immutable
data class FeedbackPolicy(
    val reducedMotion: Boolean = false,
    val hapticsAvailable: Boolean = false,
    val soundAvailable: Boolean = false,
    val hapticFeedbackEnabled: Boolean = true,
    val soundFeedbackEnabled: Boolean = false,
) {
    /** Returns a copy with the platform's reduced-motion signal folded into the user preference. */
    fun withSystemReducedMotion(systemReducedMotion: Boolean): FeedbackPolicy = copy(reducedMotion = reducedMotion || systemReducedMotion)

    /** True when motion should be reduced, either by the system signal or the user toggle. */
    val reducedMotionActive: Boolean get() = reducedMotion

    val hapticActive: Boolean get() = hapticsAvailable && hapticFeedbackEnabled

    /** Alias matching Mochi's haptic-profile terminology. */
    val hapticsEnabled: Boolean get() = hapticActive

    val soundActive: Boolean get() = soundAvailable && soundFeedbackEnabled

    /** Reduced motion never removes the static pressed state; buttons always show it. */
    val staticPressedStateVisible: Boolean get() = true

    fun emitHaptic(feedback: () -> Unit): Boolean {
        if (!hapticActive) return false
        feedback()
        return true
    }

    fun emitSound(feedback: () -> Unit): Boolean {
        if (!soundActive) return false
        feedback()
        return true
    }

    /** Fires the active confirmation channels; returns how many actually ran. */
    fun emitConfirmation(
        onHaptic: () -> Unit = {},
        onSound: () -> Unit = {},
    ): Int {
        var emitted = 0
        if (emitHaptic(onHaptic)) emitted++
        if (emitSound(onSound)) emitted++
        return emitted
    }

    companion object {
        /**
         * Resolves the effective policy from live preferences. Reads are snapshot-state reads, so a
         * settings write recomposes the provider and every reader of [LocalFeedbackPolicy].
         */
        fun resolve(
            preferences: AppearancePreferences,
            capabilities: FeedbackCapabilities = FeedbackCapabilities.None,
            systemReducedMotion: Boolean = false,
        ): FeedbackPolicy =
            FeedbackPolicy(
                reducedMotion = systemReducedMotion || preferences.reducedMotion(),
                hapticsAvailable = capabilities.haptics,
                soundAvailable = capabilities.sound,
                hapticFeedbackEnabled = preferences.hapticFeedback(),
                soundFeedbackEnabled = preferences.soundFeedback(),
            )
    }
}

/**
 * One confirmation per gesture: [onPress] arms the gate, [confirm] emits at most once until the
 * next press, and per-frame updates never emit. Release or cancel resets the gate.
 */
class QuietPressFeedbackGate(
    private val policy: FeedbackPolicy,
) {
    private var armed: Boolean = false
    private var consumed: Boolean = false

    fun onPress() {
        armed = true
        consumed = false
    }

    /** Per-frame updates never produce a confirmation event. */
    fun onFrame() = Unit

    /** Returns true only when this gesture's single confirmation actually emitted a channel. */
    fun confirm(
        onHaptic: () -> Unit = {},
        onSound: () -> Unit = {},
    ): Boolean {
        if (!armed || consumed) return false
        consumed = true
        return policy.emitConfirmation(onHaptic = onHaptic, onSound = onSound) > 0
    }

    fun onRelease() {
        armed = false
        consumed = false
    }

    fun onCancel() {
        armed = false
        consumed = false
    }
}

/**
 * Effective feedback policy in force. The theme bridge provides one resolved from live appearance
 * preferences; an un-wired composition keeps the conservative no-hardware default.
 */
val LocalFeedbackPolicy = staticCompositionLocalOf { FeedbackPolicy() }
