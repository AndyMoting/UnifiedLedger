/*
 * Spring physics adapted from Qyin24/qyin-liquid-glass (v3.0.1) GlassMotion.java.
 * Copyright (c) 2026 Qyin24
 * SPDX-License-Identifier: MIT
 */

package com.unifiedledger.ui.shell

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/** Standard glass circular buttons swell 7% at full press. */
internal const val QUIET_PRESS_SWELL = 0.07f

/** Standard glass circular buttons swell their glyph 3% at full press. */
internal const val QUIET_ICON_SWELL = 0.03f

/** Standard glass circular buttons scale their ripple wave 2.5% at full press. */
internal const val QUIET_WAVE_SCALE = 0.025f

/** Prominent quick-entry glass bead swells 9% at full press. */
internal const val QUIET_PROMINENT_PRESS_SWELL = 0.09f

/** Prominent quick-entry glass bead swells its glyph 4.5% at full press. */
internal const val QUIET_PROMINENT_ICON_SWELL = 0.045f

/** Prominent quick-entry glass bead scales its ripple wave 4.5% at full press. */
internal const val QUIET_PROMINENT_WAVE_SCALE = 0.045f

/** Spring stiffness (per second squared) shared by press and release. */
internal const val QUIET_PRESS_STIFFNESS = 28.0

/** Spring frequency parameter shared by both glass button profiles. */
internal const val QUIET_PRESS_FREQUENCY = 28.0

/** Damping ratio for press-in and for releases past the quick-tap threshold. */
internal const val QUIET_PRESS_DAMPING = 0.82

/** Softer damping ratio for the prominent bead press-in. */
internal const val QUIET_PROMINENT_PRESS_DAMPING = 0.78

/** Slightly softer damping ratio used when a quick tap finishes its minimum flourish. */
internal const val QUIET_QUICK_RELEASE_DAMPING = 0.70

/** Softer quick-release damping ratio for the prominent quick-entry bead. */
internal const val QUIET_PROMINENT_QUICK_RELEASE_DAMPING = 0.65

/** A release below this normalized press depth is treated as a quick tap. */
internal const val QUIET_QUICK_TAP_THRESHOLD = 0.71f

/** A quick tap keeps rising until this normalized apex before releasing. */
internal const val QUIET_QUICK_TAP_APEX = 0.98

/** Largest integration step accepted per frame; longer stalls are clamped safely. */
internal const val QUIET_SPRING_MAX_STEP_SECONDS = 0.04

/** Fixed sub-step rate for the semi-implicit Euler integrator. */
internal const val QUIET_SPRING_SUBSTEP_HZ = 240.0

/** Settle threshold: distance plus velocity-projected remainder that stops the frame loop. */
internal const val QUIET_SPRING_SETTLE_THRESHOLD = 0.00065

/** Velocity projection factor (seconds) used by [QUIET_SPRING_SETTLE_THRESHOLD]. */
internal const val QUIET_SPRING_SETTLE_VELOCITY_SECONDS = 0.02

private const val NANOS_PER_SECOND = 1_000_000_000.0

/** Tuning for a calm glass circular button: scale swells, spring response and release feel. */
internal data class QuietGlassButtonMotionProfile(
    val pressSwell: Float,
    val iconSwell: Float,
    val waveScale: Float,
    val pressFrequency: Double,
    val pressDamping: Double,
    val quickReleaseDamping: Double,
)

/** Standard glass circular controls (settings, back, close): 7% swell, firm damping. */
internal val QuietGlassStandardProfile =
    QuietGlassButtonMotionProfile(
        pressSwell = QUIET_PRESS_SWELL,
        iconSwell = QUIET_ICON_SWELL,
        waveScale = QUIET_WAVE_SCALE,
        pressFrequency = QUIET_PRESS_FREQUENCY,
        pressDamping = QUIET_PRESS_DAMPING,
        quickReleaseDamping = QUIET_QUICK_RELEASE_DAMPING,
    )

/** Prominent `+` quick-entry glass bead: 9% swell, slightly softer damping. */
internal val QuietGlassProminentProfile =
    QuietGlassButtonMotionProfile(
        pressSwell = QUIET_PROMINENT_PRESS_SWELL,
        iconSwell = QUIET_PROMINENT_ICON_SWELL,
        waveScale = QUIET_PROMINENT_WAVE_SCALE,
        pressFrequency = QUIET_PRESS_FREQUENCY,
        pressDamping = QUIET_PROMINENT_PRESS_DAMPING,
        quickReleaseDamping = QUIET_PROMINENT_QUICK_RELEASE_DAMPING,
    )

/**
 * Dimensionless damped harmonic spring. `value` approaches `target` with natural frequency
 * `sqrt(stiffness)` and damping ratio `dampingRatio`; clamping is left to the caller so rebound
 * and catch-mid-rebound stay continuous.
 */
internal class QuietGlassSpring(
    stiffness: Double = QUIET_PRESS_STIFFNESS,
    dampingRatio: Double = QUIET_PRESS_DAMPING,
) {
    var value: Double = 0.0
    var velocity: Double = 0.0
    var target: Double = 0.0

    private var stiffness: Double = stiffness
    private var dampingRatio: Double = dampingRatio

    fun configure(
        stiffness: Double,
        dampingRatio: Double,
    ) {
        this.stiffness = stiffness
        this.dampingRatio = dampingRatio
    }

    /**
     * Integrates up to [dtSeconds], clamped to [QUIET_SPRING_MAX_STEP_SECONDS] and subdivided at
     * [QUIET_SPRING_SUBSTEP_HZ]. Non-positive or non-finite steps are ignored.
     */
    fun step(dtSeconds: Double) {
        if (!dtSeconds.isFinite() || dtSeconds <= 0.0) return
        val dt = minOf(dtSeconds, QUIET_SPRING_MAX_STEP_SECONDS)
        val substeps = maxOf(1, ceil(dt * QUIET_SPRING_SUBSTEP_HZ).toInt())
        val h = dt / substeps
        val omega = sqrt(stiffness)
        val springForce = omega * omega
        val damper = 2.0 * dampingRatio * omega
        repeat(substeps) {
            val acceleration = -springForce * (value - target) - damper * velocity
            velocity += acceleration * h
            value += velocity * h
        }
        if (isSettled()) {
            // Land on the exact target with zero residual velocity; callers can then rely on
            // settled scale/pressure being bit-exact and on release/cancel at rest being a no-op.
            snapTo(target)
        }
    }

    fun isSettled(): Boolean =
        abs(value - target) + abs(velocity) * QUIET_SPRING_SETTLE_VELOCITY_SECONDS <
            QUIET_SPRING_SETTLE_THRESHOLD

    fun snapTo(target: Double) {
        value = target
        velocity = 0.0
        this.target = target
    }
}

/**
 * Calm press state for the iOS liquid-glass button. The spring runs in normalized press space
 * (0 at rest, 1 at full press) and exposes the derived visual values the control reads draw-phase:
 * [scale] for the glass wrapper, [iconScale] for the glyph and [pressure] for the rim glint.
 *
 * Unlike a bounce, the state is never reset on a new press: calling [begin] mid-rebound keeps the
 * current position and velocity so rapid taps pick up the motion where it is. Quick taps below
 * [QUIET_QUICK_TAP_THRESHOLD] finish rising to [QUIET_QUICK_TAP_APEX] before releasing with the
 * profile's quick-release damping, so a short tap still reads as tactile.
 *
 * [profile] selects the tuning: [QuietGlassStandardProfile] for standard circular controls and
 * [QuietGlassProminentProfile] for the prominent quick-entry bead.
 */
internal class QuietGlassButtonMotion(
    val profile: QuietGlassButtonMotionProfile = QuietGlassStandardProfile,
) {
    private val spring = QuietGlassSpring(profile.pressFrequency, profile.pressDamping)

    /** Normalized press depth clamped to `0..1`; drives the press-linked rim glint. */
    var pressure: Float by mutableFloatStateOf(0f)
        private set

    /** Wrapper scale (`1f` at rest, `1f + profile.pressSwell` at full press). */
    var scale: Float by mutableFloatStateOf(1f)
        private set

    /** Glyph scale (`1f` at rest, `1f + profile.iconSwell` at full press). */
    var iconScale: Float by mutableFloatStateOf(1f)
        private set

    /** True between [begin] and [release]/[cancel], independent of whether the spring is moving. */
    var isPressed: Boolean = false
        private set

    private var pendingQuickRelease: Boolean = false

    /**
     * Snapshot-observable wake-up counter bumped whenever [begin], [release], [cancel] or
     * [snapForReducedMotion] mutates the press state. The frame loop in
     * [rememberQuietGlassButtonMotion] observes it so external cancels (for example
     * [cancelForScroll] after a settled press) restart the return spring even when the spring
     * had already stopped ticking frames.
     */
    var animationEpoch: Int by mutableIntStateOf(0)
        private set

    /** Unclamped spring position, exposed for continuity checks. */
    internal val position: Double
        get() = spring.value

    /** Unclamped spring velocity, exposed for continuity checks. */
    internal val velocity: Double
        get() = spring.velocity

    /** True while frames still need to be driven; becomes false as soon as the spring settles. */
    val isAnimating: Boolean
        get() = pendingQuickRelease || !spring.isSettled()

    fun begin(reduced: Boolean = false) {
        pendingQuickRelease = false
        isPressed = true
        if (reduced) {
            spring.snapTo(1.0)
        } else {
            spring.configure(profile.pressFrequency, profile.pressDamping)
            // Keep value and velocity: catching a rebound continues from the current motion.
            spring.target = 1.0
        }
        publish()
        animationEpoch++
    }

    fun release(reduced: Boolean = false) {
        val wasPressed = isPressed
        isPressed = false
        if (reduced) {
            pendingQuickRelease = false
            spring.snapTo(0.0)
            publish()
            animationEpoch++
            return
        }
        if (!wasPressed && spring.target == 0.0) return
        spring.configure(profile.pressFrequency, profile.pressDamping)
        if (spring.value < QUIET_QUICK_TAP_THRESHOLD) {
            // Minimum tap flourish: keep rising gently before releasing.
            pendingQuickRelease = true
            spring.target = 1.0
        } else {
            pendingQuickRelease = false
            spring.target = 0.0
        }
        publish()
        animationEpoch++
    }

    fun cancel(reduced: Boolean = false) {
        isPressed = false
        pendingQuickRelease = false
        if (reduced) {
            spring.snapTo(0.0)
        } else {
            spring.configure(profile.pressFrequency, profile.pressDamping)
            spring.target = 0.0
        }
        publish()
        animationEpoch++
    }

    /**
     * Drops any spring travel immediately: snaps to full press while [isPressed], or to rest
     * otherwise. Used when reduced motion turns on mid-gesture so the static pressed state remains
     * visible without any bounce.
     */
    fun snapForReducedMotion() {
        pendingQuickRelease = false
        spring.snapTo(if (isPressed) 1.0 else 0.0)
        publish()
        animationEpoch++
    }

    fun advance(dtSeconds: Double) {
        if (!isAnimating) return
        spring.step(dtSeconds)
        if (pendingQuickRelease && spring.value >= QUIET_QUICK_TAP_APEX) {
            pendingQuickRelease = false
            spring.configure(profile.pressFrequency, profile.quickReleaseDamping)
            spring.target = 0.0
        }
        publish()
    }

    private fun publish() {
        val clamped = spring.value.coerceIn(0.0, 1.0).toFloat()
        pressure = clamped
        scale = 1f + profile.pressSwell * clamped
        iconScale = 1f + profile.iconSwell * clamped
    }
}

/**
 * Remembers a [QuietGlassButtonMotion] driven only by [PressInteraction] events from
 * [interactionSource]. A frame loop runs via `withFrameNanos` only while the spring is moving and
 * exits as soon as it settles, so an idle button ticks no frames. The loop is driven by
 * [QuietGlassButtonMotion.animationEpoch], so a cancel issued from outside the interaction stream
 * restarts the return spring even after it settled and exited the loop. When [reduced] is true
 * presses and releases snap to their targets without spring motion, and turning reduced motion on
 * mid-gesture snaps to the static pressed state.
 */
@Composable
internal fun rememberQuietGlassButtonMotion(
    interactionSource: InteractionSource,
    prominent: Boolean = false,
    reduced: Boolean = false,
): QuietGlassButtonMotion {
    val profile = if (prominent) QuietGlassProminentProfile else QuietGlassStandardProfile
    val motion = remember(profile) { QuietGlassButtonMotion(profile) }
    val reducedMotion = rememberUpdatedState(reduced)
    LaunchedEffect(reduced) {
        if (reduced) motion.snapForReducedMotion()
    }
    LaunchedEffect(interactionSource, profile) {
        coroutineScope {
            launch {
                interactionSource.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> motion.begin(reducedMotion.value)
                        is PressInteraction.Release -> motion.release(reducedMotion.value)
                        is PressInteraction.Cancel -> motion.cancel(reducedMotion.value)
                        else -> Unit
                    }
                }
            }
            launch {
                snapshotFlow { motion.animationEpoch }.collectLatest {
                    if (!motion.isAnimating) return@collectLatest
                    var lastFrameNanos = 0L
                    while (motion.isAnimating) {
                        withFrameNanos { frameNanos ->
                            if (lastFrameNanos != 0L) {
                                val dtSeconds = (frameNanos - lastFrameNanos) / NANOS_PER_SECOND
                                motion.advance(dtSeconds)
                            }
                            lastFrameNanos = frameNanos
                        }
                    }
                }
            }
        }
    }
    return motion
}
