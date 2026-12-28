package com.unifiedledger.ui

/**
 * B10-T15 (B10-15-01): the calendar's offline atmosphere choice.
 *
 * Default is [Off]. [FollowLocalDayNight] follows the DEVICE'S local clock and timezone only —
 * it never touches the ledger's Asia/Shanghai reporting date. The manual entries are decorative
 * offline ambiances (晴 / 阴 / 雨 / 夜); they are clearly labelled as decorative and are never a
 * live-weather claim, never read location, and never perform network access.
 *
 * Stored tokens are explicit and stable; null, blank, unknown or corrupt values always fail
 * closed to [Off].
 */
enum class AmbientMode(
    val storedToken: String,
    val label: String,
) {
    Off(storedToken = "off", label = "关闭"),
    FollowLocalDayNight(storedToken = "follow_local_day_night", label = "随本地昼夜"),
    Sunny(storedToken = "sunny", label = "晴"),
    Cloudy(storedToken = "cloudy", label = "阴"),
    Rain(storedToken = "rain", label = "雨"),
    Night(storedToken = "night", label = "夜"),
    ;

    /** True for the hand-picked decorative atmospheres; [FollowLocalDayNight] is clock-driven. */
    val isManualDecorative: Boolean
        get() = this != Off && this != FollowLocalDayNight

    companion object {
        /** Safe parser: every unrecognized/corrupt value resolves to the OFF default. */
        fun fromStored(stored: String?): AmbientMode {
            val normalized = stored?.trim()?.lowercase() ?: return Off
            if (normalized.isEmpty()) return Off
            return entries.firstOrNull { mode ->
                mode.storedToken == normalized || mode.name.lowercase() == normalized
            } ?: Off
        }
    }
}

/** User-facing disclaimer that must accompany every manual decorative atmosphere choice. */
const val AMBIENT_DECORATIVE_NOTE: String = "离线装饰氛围，不代表实时天气，不读取定位，不访问网络。"

/** The always-visible one-tap OFF entry label in Calendar appearance / settings UI. */
const val AMBIENT_OFF_ONE_TAP_LABEL: String = "关闭"
