package com.unifiedledger.ui.shell

internal fun darkSaveEscape(value: String): String =
    buildString {
        for (ch in value) {
            when (ch) {
                '%' -> append("%25")
                '|' -> append("%7C")
                '=' -> append("%3D")
                '\n' -> append("%0A")
                '\r' -> append("%0D")
                else -> append(ch)
            }
        }
    }

internal fun darkSaveUnescape(value: String): String {
    if (!value.contains('%')) return value
    val builder = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val ch = value[index]
        if (ch == '%' && index + 2 < value.length) {
            val high = value[index + 1].digitToIntOrNull(16)
            val low = value[index + 2].digitToIntOrNull(16)
            if (high != null && low != null) {
                builder.append(((high shl 4) or low).toChar())
                index += 3
                continue
            }
        }
        builder.append(ch)
        index += 1
    }
    return builder.toString()
}

internal fun darkJoinFields(fields: List<String>): String = fields.joinToString("|") { darkSaveEscape(it) }

internal fun darkSplitFields(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split('|').map(::darkSaveUnescape)
