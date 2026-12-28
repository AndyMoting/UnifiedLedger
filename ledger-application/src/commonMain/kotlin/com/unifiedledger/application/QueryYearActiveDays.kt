package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * B10-T16 (B10-16-02): the annual active-day presence aggregate.
 *
 * "有账" means ANY effective, current-version ledger flow transaction (including pure transfers
 * and zero-net offset days) on that Asia/Shanghai reporting day; voided transactions and
 * superseded versions never light a day. Only presence is carried — no amount, currency or
 * count — so a surface can never encode amount magnitude in a dot size or colour.
 */
data class YearPresence(
    val year: Int,
    val dates: Set<LocalDate>,
) {
    init {
        require(dates.size <= P806_MAX_YEAR_DAYS) {
            "a year presence carries at most $P806_MAX_YEAR_DAYS dates (got ${dates.size})"
        }
        require(dates.all { date -> date.year == year }) {
            "every active date of a year presence must belong to that year"
        }
    }
}

/** Upper bound of one civil year's local day buckets (leap years have 366). */
const val P806_MAX_YEAR_DAYS: Int = 366

/** Typed result of [QueryYearActiveDays]: an empty year is distinct from a read failure. */
sealed interface YearPresenceResult {
    data class Success(
        val presence: YearPresence,
    ) : YearPresenceResult

    /** A read/clock/window failure (never an empty year). */
    data object Unavailable : YearPresenceResult
}

/**
 * B10-T16 (B10-16-02): one bounded year-presence read.
 *
 * The year window and every day bucket are generated in the application layer in the frozen
 * reporting zone (`Asia/Shanghai`) with checked epoch-nanosecond boundaries. The read port is
 * called ONCE for the whole year `[Jan 1 00:00, next Jan 1 00:00)`; there is no per-day query
 * fanout and the raw `statistics_at` text is never sliced (it may carry arbitrary offsets).
 * Returned dates are deduplicated, sorted and capped at 366. An out-of-range civil year or a
 * boundary that overflows Long nanoseconds answers [YearPresenceResult.Unavailable] cleanly.
 */
class QueryYearActiveDays(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
) {
    fun query(year: Int): YearPresenceResult {
        if (year !in MIN_SUPPORTED_YEAR..MAX_SUPPORTED_YEAR) return YearPresenceResult.Unavailable
        val startDate =
            try {
                LocalDate(year, 1, 1)
            } catch (invalid: Exception) {
                return YearPresenceResult.Unavailable
            }
        val boundaries =
            try {
                yearDayBoundaries(startDate, year)
            } catch (arithmetic: ArithmeticException) {
                return YearPresenceResult.Unavailable
            } catch (invalid: IllegalArgumentException) {
                return YearPresenceResult.Unavailable
            }
        val nanos =
            try {
                readPort.loadEffectiveStatisticsNanosInWindow(
                    ledgerId = ledgerId,
                    startEpochNanosInclusive = boundaries[0],
                    endExclusiveEpochNanos = boundaries[boundaries.size - 1],
                )
            } catch (failure: Exception) {
                return YearPresenceResult.Unavailable
            }
        val activeDates = LinkedHashSet<LocalDate>()
        val dayCount = boundaries.size - 1
        for (nanosInstant in nanos) {
            val dayIndex = dayIndexAt(boundaries, dayCount, nanosInstant) ?: continue
            activeDates += startDate.plus(dayIndex, DateTimeUnit.DAY)
        }
        // Boundaries are generated in ascending date order, so inserting in day-index order would
        // already be sorted; sort explicitly so an arbitrary port order can never leak upstream.
        val ordered = activeDates.sorted()
        return YearPresenceResult.Success(YearPresence(year = year, dates = ordered.toSet()))
    }

    private fun yearDayBoundaries(
        startDate: LocalDate,
        year: Int,
    ): LongArray {
        val nextYearDate = LocalDate(year + 1, 1, 1)
        val dayCount = startDate.daysUntil(nextYearDate)
        if (dayCount !in 365..P806_MAX_YEAR_DAYS) {
            throw ArithmeticException("calendar year $year has an invalid day count: $dayCount")
        }
        val boundaries = LongArray(dayCount + 1)
        var date = startDate
        for (index in 0..dayCount) {
            val boundary = P806Periods.localDayStartEpochNanos(date)
            if (index > 0 && boundary <= boundaries[index - 1]) {
                throw ArithmeticException("non-increasing day boundary at $date")
            }
            boundaries[index] = boundary
            if (index < dayCount) date = date.plus(1, DateTimeUnit.DAY)
        }
        return boundaries
    }

    private fun dayIndexAt(
        boundaries: LongArray,
        dayCount: Int,
        nanos: Long,
    ): Int? {
        if (nanos < boundaries[0] || nanos >= boundaries[dayCount]) return null
        var low = 0
        var high = dayCount
        while (low + 1 < high) {
            val middle = (low + high) ushr 1
            if (boundaries[middle] <= nanos) {
                low = middle
            } else {
                high = middle
            }
        }
        return low
    }

    private companion object {
        /**
         * Kotlinx civil years are wider than the Long nanosecond range; the checked day-boundary
         * generation still rejects anything past 2262 (or before 1678) with Unavailable. The guard
         * keeps `year + 1` inside Int and lets obviously impossible years fail before any read.
         */
        const val MIN_SUPPORTED_YEAR: Int = 1
        const val MAX_SUPPORTED_YEAR: Int = 9998
    }
}
