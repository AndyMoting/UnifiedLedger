package com.unifiedledger.ui.shell

// ------------------------------------------------------------------ snapshot codecs

private const val SHELL_CODEC_NULL = "~"
private const val SHELL_CODEC_PRESENT = "+"

internal fun shellCodecEscape(value: String): String =
    buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '%' -> append("%25")
                '\u001F' -> append("%1F")
                '\u001E' -> append("%1E")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

/**
 * Strict escape decoder: every `%` must begin a valid `%XX` byte escape, and each contiguous run
 * of byte escapes must be well-formed UTF-8. Returns null on malformed input so callers treat the
 * saved payload as corrupted instead of substituting U+FFFD or passing raw bytes through.
 */
internal fun shellCodecUnescape(value: String): String? {
    if (!value.contains('%')) return value
    val builder = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch != '%') {
            builder.append(ch)
            index += 1
            continue
        }
        val bytes = ArrayList<Int>()
        while (index < value.length && value[index] == '%') {
            if (index + 2 >= value.length) return null
            val high = value[index + 1].digitToIntOrNull(16) ?: return null
            val low = value[index + 2].digitToIntOrNull(16) ?: return null
            bytes += (high shl 4) or low
            index += 3
        }
        val decoded = shellCodecDecodeStrictUtf8(bytes) ?: return null
        builder.append(decoded)
    }
    return builder.toString()
}

private fun shellCodecDecodeStrictUtf8(bytes: List<Int>): String? {
    val builder = StringBuilder(bytes.size)
    var index = 0

    fun continuation(at: Int): Int? {
        if (at >= bytes.size) return null
        val value = bytes[at]
        if (value !in 0x80..0xBF) return null
        return value and 0x3F
    }
    while (index < bytes.size) {
        val lead = bytes[index]
        when {
            lead < 0x80 -> {
                builder.append(lead.toChar())
                index += 1
            }
            lead in 0xC2..0xDF -> {
                val first = continuation(index + 1) ?: return null
                builder.append((((lead and 0x1F) shl 6) or first).toChar())
                index += 2
            }
            lead in 0xE0..0xEF -> {
                if (index + 2 >= bytes.size) return null
                val second = bytes[index + 1]
                val validSecond =
                    when (lead) {
                        0xE0 -> second in 0xA0..0xBF
                        0xED -> second in 0x80..0x9F
                        else -> second in 0x80..0xBF
                    }
                if (!validSecond) return null
                val third = continuation(index + 2) ?: return null
                val codePoint = ((lead and 0x0F) shl 12) or ((second and 0x3F) shl 6) or third
                builder.append(codePoint.toChar())
                index += 3
            }
            lead in 0xF0..0xF4 -> {
                if (index + 3 >= bytes.size) return null
                val second = bytes[index + 1]
                val validSecond =
                    when (lead) {
                        0xF0 -> second in 0x90..0xBF
                        0xF4 -> second in 0x80..0x8F
                        else -> second in 0x80..0xBF
                    }
                if (!validSecond) return null
                val third = continuation(index + 2) ?: return null
                val fourth = continuation(index + 3) ?: return null
                val codePoint =
                    ((lead and 0x07) shl 18) or
                        ((second and 0x3F) shl 12) or
                        (third shl 6) or
                        fourth
                if (codePoint > 0x10FFFF) return null
                val pair = codePoint - 0x10000
                builder.append((0xD800 + (pair shr 10)).toChar())
                builder.append((0xDC00 + (pair and 0x3FF)).toChar())
                index += 4
            }
            else -> return null
        }
    }
    return builder.toString()
}

internal fun shellCodecJoin(fields: List<String>): String = fields.joinToString("\u001F") { shellCodecEscape(it) }

internal fun shellCodecSplit(value: String): List<String>? {
    if (value.isEmpty()) return emptyList()
    val parts = value.split('\u001F')
    val fields = ArrayList<String>(parts.size)
    for (part in parts) {
        fields += shellCodecUnescape(part) ?: return null
    }
    return fields
}

internal fun shellCodecJoinList(items: List<String>): String = "${items.size}|" + items.joinToString("\u001E") { shellCodecEscape(it) }

internal fun shellCodecSplitList(value: String): List<String>? {
    val separator = value.indexOf('|')
    if (separator <= 0) return null
    val count = value.substring(0, separator).toIntOrNull() ?: return null
    if (count < 0) return null
    val body = value.substring(separator + 1)
    if (count == 0) return if (body.isEmpty()) emptyList() else null
    val parts = body.split('\u001E')
    if (parts.size != count) return null
    val items = ArrayList<String>(count)
    for (part in parts) {
        items += shellCodecUnescape(part) ?: return null
    }
    return items
}

internal fun shellCodecNullable(value: String?): String = if (value == null) SHELL_CODEC_NULL else SHELL_CODEC_PRESENT + value

internal fun shellCodecDecodeNullable(field: String): String? =
    when {
        field == SHELL_CODEC_NULL -> null
        field.startsWith(SHELL_CODEC_PRESENT) -> field.substring(SHELL_CODEC_PRESENT.length)
        else -> null
    }

internal fun shellCodecIsValidNullable(field: String): Boolean = field == SHELL_CODEC_NULL || field.startsWith(SHELL_CODEC_PRESENT)

internal fun shellCodecBool(value: Boolean): String = if (value) "1" else "0"

internal fun shellCodecDecodeBool(field: String): Boolean? =
    when (field) {
        "1" -> true
        "0" -> false
        else -> null
    }
