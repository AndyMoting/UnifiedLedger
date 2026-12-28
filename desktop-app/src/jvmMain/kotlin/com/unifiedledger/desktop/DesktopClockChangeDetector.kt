package com.unifiedledger.desktop

import java.time.ZoneId
import kotlin.math.abs

/**
 * Pure wall-clock / timezone drift detector for the Desktop Calendar ambient clock.
 *
 * Desktop has no OS broadcast for system clock or timezone changes, so the host samples three
 * cheap values on a slow foreground-only timer: wall-clock time, the monotonic clock and the
 * default timezone id. A sample signals a change exactly when
 * - the wall clock moved away from the monotonic clock by more than [toleranceMillis]
 *   (a manual or NTP wall-clock jump, forward or backward), or
 * - the default timezone id changed (`TimeZone.getDefault()` / `ZoneId.systemDefault()`).
 *
 * Every sample becomes the next baseline, so a single adjustment signals once (never spins) and
 * a steady clock stays silent. [prime] establishes a baseline without signaling and is called
 * when the window gains focus; the host stops polling entirely while the window is unfocused or
 * closed.
 */
internal class DesktopClockChangeDetector(
    private val toleranceMillis: Long = DEFAULT_TOLERANCE_MILLIS,
    private val wallMillis: () -> Long = { System.currentTimeMillis() },
    private val monotonicNanos: () -> Long = { System.nanoTime() },
    private val zoneId: () -> String = { ZoneId.systemDefault().id },
) {
    private var lastWallMillis: Long? = null
    private var lastMonotonicNanos: Long? = null
    private var lastZoneId: String? = null

    /** Establishes the baseline without signaling. */
    fun prime() {
        lastWallMillis = wallMillis()
        lastMonotonicNanos = monotonicNanos()
        lastZoneId = zoneId()
    }

    /** Samples once; true when a wall-clock jump or timezone change is detected since the last sample. */
    fun poll(): Boolean {
        val currentWall = wallMillis()
        val currentMonotonic = monotonicNanos()
        val currentZone = zoneId()
        val previousWall = lastWallMillis
        val previousMonotonic = lastMonotonicNanos
        val previousZone = lastZoneId
        lastWallMillis = currentWall
        lastMonotonicNanos = currentMonotonic
        lastZoneId = currentZone
        if (previousWall == null || previousMonotonic == null || previousZone == null) return false
        val wallElapsed = currentWall - previousWall
        val monotonicElapsed = (currentMonotonic - previousMonotonic) / NANOS_PER_MILLI
        val wallJumped = abs(wallElapsed - monotonicElapsed) > toleranceMillis
        return wallJumped || currentZone != previousZone
    }

    companion object {
        /** Wall-clock vs monotonic drift beyond normal scheduler jitter counts as a clock jump. */
        const val DEFAULT_TOLERANCE_MILLIS: Long = 2_000L

        /** Foreground sampling period; the loop sleeps between samples and stops when unfocused. */
        const val DEFAULT_POLL_INTERVAL_MILLIS: Long = 1_000L

        private const val NANOS_PER_MILLI: Long = 1_000_000L
    }
}
