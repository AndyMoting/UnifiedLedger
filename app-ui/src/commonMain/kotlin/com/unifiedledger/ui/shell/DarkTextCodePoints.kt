package com.unifiedledger.ui.shell

/** Unicode code-point counter matching the entry note bound (surrogate pairs count once). */
internal fun darkCodePointCount(value: String): Int {
    var count = 0
    var index = 0
    while (index < value.length) {
        val char = value[index]
        index += if (char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate()) 2 else 1
        count += 1
    }
    return count
}

/** Truncates [value] to at most [maxCodePoints] code points without splitting a surrogate pair. */
internal fun darkLimitCodePoints(
    value: String,
    maxCodePoints: Int,
): String {
    if (maxCodePoints <= 0) return ""
    var count = 0
    var index = 0
    while (index < value.length && count < maxCodePoints) {
        val char = value[index]
        index += if (char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate()) 2 else 1
        count += 1
    }
    return value.substring(0, index)
}
