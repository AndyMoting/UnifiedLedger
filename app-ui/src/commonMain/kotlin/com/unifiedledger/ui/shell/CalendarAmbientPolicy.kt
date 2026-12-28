package com.unifiedledger.ui.shell

import com.unifiedledger.ui.AmbientMode
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/*
 * B10-T15: offline day/night and decorative weather resolution.
 *
 * Every function here is pure and timezone-explicit: the caller passes the DEVICE local
 * [TimeZone], never the ledger reporting zone. Nothing in this file reads a ledger date, an
 * amount, a database or the network, so the ambient layer can never change reporting-date or
 * reconciliation semantics and can never be driven by financial data (including when
 * LocalAmountMask is active).
 */

/** Local-day starts at 06:00 and local-night starts at 18:00 in the device timezone. */
const val CALENDAR_AMBIENT_LOCAL_DAY_START_HOUR: Int = 6

/** Local night starts at 18:00 in the device timezone. */
const val CALENDAR_AMBIENT_LOCAL_NIGHT_START_HOUR: Int = 18

/**
 * Hard upper bound on every ambient paint alpha. The layer paints strictly behind the calendar
 * cards on the background layer; choosing low-alpha washes keeps dates, amounts and controls
 * crisp in light/dark modes and at large font scales for every atmosphere.
 */
const val CALENDAR_AMBIENT_MAX_ALPHA: Float = 0.18f

/** Ripple lifetime in nanoseconds (one short light tap ripple, no continuous effect). */
const val CALENDAR_AMBIENT_RIPPLE_DURATION_NANOS: Long = 420_000_000L

/** The resolved atmosphere scene; [Off] has no scene at all. */
enum class CalendarAmbientScene {
    ClearDay,
    ClearNight,
    Cloudy,
    Rain,
}

/** Bounded paint opacity triple (wash, glow, detail), all at or below [CALENDAR_AMBIENT_MAX_ALPHA]. */
data class CalendarAmbientSceneOpacity(
    val wash: Float,
    val glow: Float,
    val detail: Float,
)

internal fun calendarAmbientSceneOpacity(scene: CalendarAmbientScene): CalendarAmbientSceneOpacity =
    when (scene) {
        CalendarAmbientScene.ClearDay -> CalendarAmbientSceneOpacity(wash = 0.10f, glow = 0.16f, detail = 0.08f)
        CalendarAmbientScene.ClearNight -> CalendarAmbientSceneOpacity(wash = 0.16f, glow = 0.12f, detail = 0.14f)
        CalendarAmbientScene.Cloudy -> CalendarAmbientSceneOpacity(wash = 0.12f, glow = 0.08f, detail = 0.10f)
        CalendarAmbientScene.Rain -> CalendarAmbientSceneOpacity(wash = 0.14f, glow = 0.06f, detail = 0.16f)
    }

/** True when the device's local hour is in the daytime half [06:00, 18:00). */
internal fun isCalendarAmbientLocalDaytime(
    now: Instant,
    timeZone: TimeZone,
): Boolean {
    val hour = now.toLocalDateTime(timeZone).hour
    return hour in CALENDAR_AMBIENT_LOCAL_DAY_START_HOUR until CALENDAR_AMBIENT_LOCAL_NIGHT_START_HOUR
}

/**
 * Resolves the scene for [mode] at [now] in the DEVICE [timeZone]:
 * - OFF -> null (no drawing, no animation);
 * - manual decorative modes ALWAYS win over the clock (manual priority);
 * - FOLLOW_LOCAL_DAY_NIGHT follows the device local time only, isolated from Asia/Shanghai.
 */
internal fun calendarAmbientResolvedScene(
    mode: AmbientMode,
    now: Instant,
    timeZone: TimeZone,
): CalendarAmbientScene? =
    when (mode) {
        AmbientMode.Off -> null
        AmbientMode.FollowLocalDayNight ->
            if (isCalendarAmbientLocalDaytime(now, timeZone)) {
                CalendarAmbientScene.ClearDay
            } else {
                CalendarAmbientScene.ClearNight
            }
        AmbientMode.Sunny -> CalendarAmbientScene.ClearDay
        AmbientMode.Cloudy -> CalendarAmbientScene.Cloudy
        AmbientMode.Rain -> CalendarAmbientScene.Rain
        AmbientMode.Night -> CalendarAmbientScene.ClearNight
    }

/**
 * Milliseconds until the NEXT local day/night boundary (06:00 or 18:00) in [timeZone]. Used to
 * schedule exactly one boundary wake-up while Calendar is visible; there is no polling loop.
 * The boundary is computed from the device-local wall clock, never from the ledger zone.
 */
internal fun calendarAmbientNextBoundaryMillis(
    now: Instant,
    timeZone: TimeZone,
): Long {
    val local = now.toLocalDateTime(timeZone)
    val nextHour: Int
    val nextDate: LocalDate
    when {
        local.hour < CALENDAR_AMBIENT_LOCAL_DAY_START_HOUR -> {
            nextHour = CALENDAR_AMBIENT_LOCAL_DAY_START_HOUR
            nextDate = local.date
        }
        local.hour < CALENDAR_AMBIENT_LOCAL_NIGHT_START_HOUR -> {
            nextHour = CALENDAR_AMBIENT_LOCAL_NIGHT_START_HOUR
            nextDate = local.date
        }
        else -> {
            nextHour = CALENDAR_AMBIENT_LOCAL_DAY_START_HOUR
            nextDate = local.date.plus(1, DateTimeUnit.DAY)
        }
    }
    var boundary = calendarAmbientBoundaryInstant(nextDate, nextHour, timeZone)
    if (boundary <= now) {
        boundary = calendarAmbientBoundaryInstant(nextDate.plus(1, DateTimeUnit.DAY), nextHour, timeZone)
    }
    return (boundary - now).inWholeMilliseconds.coerceAtLeast(1L)
}

private fun calendarAmbientBoundaryInstant(
    date: LocalDate,
    hour: Int,
    timeZone: TimeZone,
): Instant = LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, hour, 0, 0).toInstant(timeZone)

/** Only the clock-driven follow mode schedules a boundary wake-up, and only while running. */
internal fun calendarAmbientShouldScheduleNextBoundary(
    mode: AmbientMode,
    running: Boolean,
): Boolean = running && mode == AmbientMode.FollowLocalDayNight

/**
 * The complete lifecycle gate: ambient effects run ONLY while the Calendar is visible, the app
 * is foregrounded, no modal sheet covers it, the preference is not OFF and reduced motion
 * (LocalFeedbackPolicy / T23) is not active. When this returns false the backdrop paints
 * nothing and no frame loop or boundary timer exists — leaving the tab, backgrounding, a modal
 * overlay, OFF or reduced motion all release immediately.
 */
internal fun calendarAmbientEffectsRunning(
    mode: AmbientMode,
    calendarVisible: Boolean,
    appForeground: Boolean,
    coveredByModal: Boolean,
    reducedMotion: Boolean,
): Boolean =
    mode != AmbientMode.Off &&
        calendarVisible &&
        appForeground &&
        !coveredByModal &&
        !reducedMotion

/** Human-readable preview caption; never claims live weather. */
internal fun calendarAmbientPreviewCaption(
    mode: AmbientMode,
    scene: CalendarAmbientScene?,
): String =
    when {
        mode == AmbientMode.Off || scene == null -> "关闭 · 静态背景"
        mode == AmbientMode.FollowLocalDayNight ->
            "随本地昼夜 · " +
                when (scene) {
                    CalendarAmbientScene.ClearDay -> "白天"
                    CalendarAmbientScene.ClearNight -> "夜晚"
                    CalendarAmbientScene.Cloudy -> "阴"
                    CalendarAmbientScene.Rain -> "雨"
                }
        else -> "${mode.label} · 离线装饰氛围"
    }
