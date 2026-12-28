package com.unifiedledger.desktop

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopClockChangeDetectorTest {
    @Test
    fun steadyClockAndZoneNeverSignal() {
        var wall = 1_000_000L
        var monotonic = 0L
        val zone = "Asia/Shanghai"
        val detector =
            DesktopClockChangeDetector(
                toleranceMillis = 2_000L,
                wallMillis = { wall },
                monotonicNanos = { monotonic },
                zoneId = { zone },
            )
        detector.prime()
        repeat(5) {
            wall += 1_000L
            monotonic += 1_000_000_000L
            assertFalse(detector.poll(), "a steady clock must not signal")
        }
        // Hardware jitter inside the tolerance window is not a clock jump.
        wall += 2_500L
        monotonic += 1_000_000_000L
        assertFalse(detector.poll(), "1.5s of normal scheduler drift stays below the 2s tolerance")

        // A first poll without prime silently bootstraps its baseline instead of false-triggering.
        val unprimed =
            DesktopClockChangeDetector(
                toleranceMillis = 2_000L,
                wallMillis = { wall },
                monotonicNanos = { monotonic },
                zoneId = { zone },
            )
        assertFalse(unprimed.poll())
    }

    @Test
    fun wallClockJumpForwardOrBackwardSignalsOncePerAdjustment() {
        var wall = 5_000_000L
        var monotonic = 0L
        val zone = "Asia/Shanghai"
        val detector =
            DesktopClockChangeDetector(
                toleranceMillis = 2_000L,
                wallMillis = { wall },
                monotonicNanos = { monotonic },
                zoneId = { zone },
            )
        detector.prime()
        wall += 10_000L
        monotonic += 1_000_000_000L
        assertTrue(detector.poll(), "an 8s forward wall-clock jump must be detected")
        wall += 1_000L
        monotonic += 1_000_000_000L
        assertFalse(detector.poll(), "the adjusted clock becomes the new baseline; no repeated signal")

        wall -= 60_000L
        monotonic += 1_000_000_000L
        assertTrue(detector.poll(), "a backward wall-clock jump must be detected")
        wall += 1_000L
        monotonic += 1_000_000_000L
        assertFalse(detector.poll())
    }

    @Test
    fun timezoneChangeSignalsOnceAndRebaselines() {
        var wall = 1_000_000L
        var monotonic = 0L
        var zone = "Asia/Shanghai"
        val detector =
            DesktopClockChangeDetector(
                toleranceMillis = 2_000L,
                wallMillis = { wall },
                monotonicNanos = { monotonic },
                zoneId = { zone },
            )
        detector.prime()
        wall += 1_000L
        monotonic += 1_000_000_000L
        assertFalse(detector.poll())
        zone = "America/Los_Angeles"
        wall += 1_000L
        monotonic += 1_000_000_000L
        assertTrue(detector.poll(), "a default timezone change must be detected")
        wall += 1_000L
        monotonic += 1_000_000_000L
        assertFalse(detector.poll(), "the new timezone is the baseline; steady afterwards")
    }

    @Test
    fun primingAfterBackgroundingResetsTheBaselineSoResumeDoesNotFalseTrigger() {
        var wall = 1_000_000L
        var monotonic = 0L
        val zone = "Asia/Shanghai"
        val detector =
            DesktopClockChangeDetector(
                toleranceMillis = 2_000L,
                wallMillis = { wall },
                monotonicNanos = { monotonic },
                zoneId = { zone },
            )
        detector.prime()
        // Window backgrounded: no polling happens while wall-clock time advances by minutes.
        wall += 600_000L
        monotonic += 600_000_000_000L
        // On refocus the host bumps the nonce for activation and primes a fresh baseline.
        detector.prime()
        wall += 1_000L
        monotonic += 1_000_000_000L
        assertFalse(detector.poll())
    }
}
