package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.ui.occurredAtTimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal fun darkShanghaiYearMonthOf(occurredAt: String?): YearMonth? {
    if (occurredAt.isNullOrBlank()) return null
    val instant = runCatching { Instant.parse(occurredAt) }.getOrNull() ?: return null
    val date = instant.toLocalDateTime(occurredAtTimeZone).date
    return YearMonth(date.year, date.monthNumber)
}

private fun darkLatestShanghaiYearMonth(rows: List<ImportReviewRow>): YearMonth? = rows.mapNotNull { darkShanghaiYearMonthOf(it.occurredAt) }.maxOrNull()
