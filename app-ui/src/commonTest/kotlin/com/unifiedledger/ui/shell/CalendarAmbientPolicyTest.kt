package com.unifiedledger.ui.shell

import androidx.compose.ui.geometry.Offset
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.ui.AMBIENT_DECORATIVE_NOTE
import com.unifiedledger.ui.AMBIENT_OFF_ONE_TAP_LABEL
import com.unifiedledger.ui.AmbientMode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CalendarAmbientPolicyTest {
    private val shanghai = TimeZone.of("Asia/Shanghai")
    private val losAngeles = TimeZone.of("America/Los_Angeles")
    private val newYork = TimeZone.of("America/New_York")

    @Test
    fun defaultOffStableTokensLabelsAndCorruptFallback() {
        assertEquals(AmbientMode.Off, AmbientMode.entries.first())
        assertEquals(AmbientMode.Off, AmbientMode.fromStored(null))
        assertEquals(AmbientMode.Off, AmbientMode.fromStored(""))
        assertEquals(AmbientMode.Off, AmbientMode.fromStored("   "))
        listOf("live_weather", "weather", "{corrupt", "sunnyy", "offf", "follow").forEach { corrupt ->
            assertEquals(AmbientMode.Off, AmbientMode.fromStored(corrupt), "corrupt '$corrupt' must fail closed")
        }
        AmbientMode.entries.forEach { mode ->
            assertEquals(mode, AmbientMode.fromStored(mode.storedToken))
            assertEquals(mode, AmbientMode.fromStored(" ${mode.storedToken.uppercase()} "))
        }
        assertEquals(
            listOf("关闭", "随本地昼夜", "晴", "阴", "雨", "夜"),
            AmbientMode.entries.map { mode -> mode.label },
        )
        assertEquals(
            listOf(AmbientMode.Sunny, AmbientMode.Cloudy, AmbientMode.Rain, AmbientMode.Night),
            AmbientMode.entries.filter { mode -> mode.isManualDecorative },
        )
        assertEquals("关闭", AMBIENT_OFF_ONE_TAP_LABEL)
        assertEquals(AmbientMode.Off.label, AMBIENT_OFF_ONE_TAP_LABEL)
        assertTrue(AMBIENT_DECORATIVE_NOTE.contains("不代表实时天气"))
        assertTrue(AMBIENT_DECORATIVE_NOTE.contains("不读取定位"))
        assertTrue(AMBIENT_DECORATIVE_NOTE.contains("不访问网络"))
    }

    @Test
    fun followLocalDayNightUsesDeviceLocalClockAtSixAndEighteen() {
        assertFalse(isCalendarAmbientLocalDaytime(Instant.parse("2026-01-01T05:59:59+08:00"), shanghai))
        assertTrue(isCalendarAmbientLocalDaytime(Instant.parse("2026-01-01T06:00:00+08:00"), shanghai))
        assertTrue(isCalendarAmbientLocalDaytime(Instant.parse("2026-01-01T17:59:59+08:00"), shanghai))
        assertFalse(isCalendarAmbientLocalDaytime(Instant.parse("2026-01-01T18:00:00+08:00"), shanghai))
        assertEquals(
            CalendarAmbientScene.ClearNight,
            calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, Instant.parse("2026-01-01T05:59:59+08:00"), shanghai),
        )
        assertEquals(
            CalendarAmbientScene.ClearDay,
            calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, Instant.parse("2026-01-01T06:00:00+08:00"), shanghai),
        )
        assertEquals(
            CalendarAmbientScene.ClearNight,
            calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, Instant.parse("2026-01-01T18:00:00+08:00"), shanghai),
        )
    }

    @Test
    fun manualDecorativeModesWinOverTheClockAndOffDrawsNothing() {
        val day = Instant.parse("2026-01-01T12:00:00+08:00")
        val night = Instant.parse("2026-01-01T23:00:00+08:00")
        assertEquals(CalendarAmbientScene.ClearDay, calendarAmbientResolvedScene(AmbientMode.Sunny, day, shanghai))
        assertEquals(CalendarAmbientScene.ClearDay, calendarAmbientResolvedScene(AmbientMode.Sunny, night, shanghai))
        assertEquals(CalendarAmbientScene.Cloudy, calendarAmbientResolvedScene(AmbientMode.Cloudy, day, shanghai))
        assertEquals(CalendarAmbientScene.Cloudy, calendarAmbientResolvedScene(AmbientMode.Cloudy, night, shanghai))
        assertEquals(CalendarAmbientScene.Rain, calendarAmbientResolvedScene(AmbientMode.Rain, day, shanghai))
        assertEquals(CalendarAmbientScene.Rain, calendarAmbientResolvedScene(AmbientMode.Rain, night, shanghai))
        assertEquals(CalendarAmbientScene.ClearNight, calendarAmbientResolvedScene(AmbientMode.Night, day, shanghai))
        assertEquals(CalendarAmbientScene.ClearNight, calendarAmbientResolvedScene(AmbientMode.Night, night, shanghai))
        assertNull(calendarAmbientResolvedScene(AmbientMode.Off, day, shanghai))
        assertNull(calendarAmbientResolvedScene(AmbientMode.Off, night, shanghai))
    }

    @Test
    fun deviceLocalDayNightIsIsolatedFromTheShanghaiReportingDate() {
        // At 2026-01-02T03:00Z it is 11:00 in Shanghai, but still 2026-01-01 19:00 in Los Angeles
        // and 22:00 in New York: follow mode must use the device zone, never the ledger zone.
        val instant = Instant.parse("2026-01-02T03:00:00Z")
        assertEquals(LocalDate(2026, 1, 2), MonthlyBuckets.localDate(instant))
        assertEquals(LocalDate(2026, 1, 1), instant.toLocalDateTime(losAngeles).date)
        assertEquals(CalendarAmbientScene.ClearDay, calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, instant, shanghai))
        assertEquals(CalendarAmbientScene.ClearNight, calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, instant, losAngeles))
        assertEquals(CalendarAmbientScene.ClearNight, calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, instant, newYork))
        // A midday instant in New York is a different Shanghai reporting date entirely.
        val nyDay = Instant.parse("2026-01-01T16:30:00Z")
        assertEquals(CalendarAmbientScene.ClearDay, calendarAmbientResolvedScene(AmbientMode.FollowLocalDayNight, nyDay, newYork))
        assertEquals(LocalDate(2026, 1, 2), MonthlyBuckets.localDate(nyDay))
        assertNotEquals(MonthlyBuckets.localDate(nyDay), nyDay.toLocalDateTime(newYork).date)
        assertEquals(LocalDate(2026, 1, 1), nyDay.toLocalDateTime(newYork).date)
    }

    @Test
    fun nextBoundaryDelaySchedulesExactlyTheNextLocalSixOrEighteenClockBoundary() {
        assertEquals(
            3_600_000L,
            calendarAmbientNextBoundaryMillis(Instant.parse("2026-01-01T05:00:00+08:00"), shanghai),
        )
        assertEquals(
            12L * 3_600_000L,
            calendarAmbientNextBoundaryMillis(Instant.parse("2026-01-01T06:00:00+08:00"), shanghai),
        )
        assertEquals(
            12L * 3_600_000L,
            calendarAmbientNextBoundaryMillis(Instant.parse("2026-01-01T18:00:00+08:00"), shanghai),
        )
        assertEquals(
            6L * 3_600_000L + 1_800_000L,
            calendarAmbientNextBoundaryMillis(Instant.parse("2026-01-01T23:30:00+08:00"), shanghai),
        )
        // Device timezone: 04:00 in Los Angeles waits 2 hours for 06:00 local, not Shanghai 06:00.
        assertEquals(
            2L * 3_600_000L,
            calendarAmbientNextBoundaryMillis(Instant.parse("2026-07-01T04:00:00-07:00"), losAngeles),
        )
        assertTrue(
            calendarAmbientNextBoundaryMillis(Instant.parse("2026-01-01T06:00:00+08:00"), shanghai) >= 1L,
        )
        assertTrue(
            calendarAmbientShouldScheduleNextBoundary(AmbientMode.FollowLocalDayNight, running = true),
        )
        assertFalse(calendarAmbientShouldScheduleNextBoundary(AmbientMode.FollowLocalDayNight, running = false))
        AmbientMode.entries.filter { mode -> mode != AmbientMode.FollowLocalDayNight }.forEach { mode ->
            assertFalse(calendarAmbientShouldScheduleNextBoundary(mode, running = true))
        }
    }

    @Test
    fun lifecycleGateStopsForOffBackgroundModalReducedMotionInvisibleOrLeavingCalendar() {
        assertTrue(
            calendarAmbientEffectsRunning(
                mode = AmbientMode.FollowLocalDayNight,
                calendarVisible = true,
                appForeground = true,
                coveredByModal = false,
                reducedMotion = false,
            ),
        )
        assertTrue(
            calendarAmbientEffectsRunning(
                mode = AmbientMode.Sunny,
                calendarVisible = true,
                appForeground = true,
                coveredByModal = false,
                reducedMotion = false,
            ),
        )
        AmbientMode.entries.forEach { mode ->
            assertFalse(
                calendarAmbientEffectsRunning(mode, calendarVisible = false, appForeground = true, coveredByModal = false, reducedMotion = false),
            )
            assertFalse(
                calendarAmbientEffectsRunning(mode, calendarVisible = true, appForeground = false, coveredByModal = false, reducedMotion = false),
            )
            assertFalse(
                calendarAmbientEffectsRunning(mode, calendarVisible = true, appForeground = true, coveredByModal = true, reducedMotion = false),
            )
            assertFalse(
                calendarAmbientEffectsRunning(mode, calendarVisible = true, appForeground = true, coveredByModal = false, reducedMotion = true),
            )
        }
        assertFalse(
            calendarAmbientEffectsRunning(AmbientMode.Off, calendarVisible = true, appForeground = true, coveredByModal = false, reducedMotion = false),
        )
        // Leaving Calendar ten times never leaves a lingering active effect: each visible/off pair
        // computes false on the inactive side and at most one active layer on the visible side.
        repeat(10) {
            val activeOnCalendar = calendarAmbientEffectsRunning(AmbientMode.FollowLocalDayNight, calendarVisible = true, appForeground = true, coveredByModal = false, reducedMotion = false)
            assertTrue(activeOnCalendar)
            val offCalendar = calendarAmbientEffectsRunning(AmbientMode.FollowLocalDayNight, calendarVisible = false, appForeground = true, coveredByModal = false, reducedMotion = false)
            assertFalse(offCalendar)
        }
        val motion = CalendarAmbientMotion()
        motion.startRipple(Offset(12f, 34f))
        assertTrue(motion.rippleActive)
        motion.clearRipple()
        assertFalse(motion.rippleActive)
    }

    @Test
    fun timezoneOrClockChangeRefreshesTheAmbientClockAndResolvesTheSceneImmediately() {
        var now = Instant.parse("2026-01-02T03:00:00Z")
        var zone = TimeZone.of("Asia/Shanghai")
        val clock = CalendarAmbientClock(nowProvider = { now }, timeZoneProvider = { zone })
        assertEquals(CalendarAmbientScene.ClearDay, clock.scene(AmbientMode.FollowLocalDayNight, active = true))
        assertEquals(
            calendarAmbientNextBoundaryMillis(now, zone),
            calendarAmbientNextBoundaryMillis(clock.now, clock.timeZone),
        )

        // Same instant, new device timezone: 03:00Z is 19:00 in Los Angeles (night) vs 11:00 in Shanghai (day).
        zone = TimeZone.of("America/Los_Angeles")
        clock.refresh()
        assertEquals(zone, clock.timeZone)
        assertEquals(CalendarAmbientScene.ClearNight, clock.scene(AmbientMode.FollowLocalDayNight, active = true))
        assertEquals(
            calendarAmbientNextBoundaryMillis(now, zone),
            calendarAmbientNextBoundaryMillis(clock.now, clock.timeZone),
        )

        // A system-clock change alone is also observed on refresh.
        now = Instant.parse("2026-01-02T15:00:00Z")
        clock.refresh()
        assertEquals(now, clock.now)
        assertEquals(CalendarAmbientScene.ClearDay, clock.scene(AmbientMode.FollowLocalDayNight, active = true))
        clock.advanceBoundary()
        assertEquals(1, clock.boundaryTick)
        assertNull(clock.scene(AmbientMode.FollowLocalDayNight, active = false))
        assertNull(clock.scene(AmbientMode.Off, active = true))
    }

    @Test
    fun everyAmbientPaintOpacityStaysUnderTheLegibilityCeiling() {
        assertTrue(CALENDAR_AMBIENT_MAX_ALPHA <= 0.18f)
        CalendarAmbientScene.entries.forEach { scene ->
            val opacity = calendarAmbientSceneOpacity(scene)
            listOf(opacity.wash, opacity.glow, opacity.detail).forEach { alpha ->
                assertTrue(alpha > 0f, "$scene alpha must be positive")
                assertTrue(alpha <= CALENDAR_AMBIENT_MAX_ALPHA, "$scene alpha $alpha exceeds the cap")
            }
        }
    }

    @Test
    fun previewCaptionNeverClaimsLiveWeather() {
        assertEquals("关闭 · 静态背景", calendarAmbientPreviewCaption(AmbientMode.Off, null))
        AmbientMode.entries.forEach { mode ->
            CalendarAmbientScene.entries.forEach { scene ->
                val caption = calendarAmbientPreviewCaption(mode, scene)
                assertFalse(caption.contains("实时天气"))
                if (mode.isManualDecorative) {
                    assertTrue(caption.contains("离线"))
                    assertTrue(caption.contains(mode.label))
                }
            }
        }
    }
}
