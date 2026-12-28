package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B10-T16: the year-presence aggregate works on ONE bounded numeric range read over the frozen
 * Asia/Shanghai year window and maps instants into checked app-generated local day buckets.
 */
class QueryYearActiveDaysTest {
    private val ledgerId = LedgerId("ledger-b10-year")

    @Test
    fun oneBoundedShanghaiYearReadBucketsOffsetsAndDeduplicates() {
        val port = RecordingYearPort()
        port.answer = { _, _, _ ->
            listOf(
                Instant.parse("2024-02-29T23:59:59.999999999+08:00").toNanos(),
                Instant.parse("2024-03-01T00:00:00+08:00").toNanos(),
                Instant.parse("2024-03-01T00:00:00+08:00").toNanos(),
                // 2023-12-31 15:59:59Z is still 2023 in Shanghai: outside the year window.
                Instant.parse("2023-12-31T15:59:59.999999999Z").toNanos(),
                // 2025-01-01 00:00 Shanghai: half-open end excludes it.
                Instant.parse("2024-12-31T16:00:00Z").toNanos(),
                Instant.parse("2024-12-31T15:59:59.999999999Z").toNanos(),
            )
        }
        val result = QueryYearActiveDays(port, ledgerId).query(2024)
        val presence = assertIs<YearPresenceResult.Success>(result).presence
        assertEquals(2024, presence.year)
        assertEquals(
            setOf(LocalDate(2024, 2, 29), LocalDate(2024, 3, 1), LocalDate(2024, 12, 31)),
            presence.dates,
        )
        assertEquals(1, port.calls)
        assertEquals(ledgerId, port.lastLedgerId)
        assertEquals(P806Periods.localDayStartEpochNanos(LocalDate(2024, 1, 1)), port.lastStart)
        assertEquals(P806Periods.localDayStartEpochNanos(LocalDate(2025, 1, 1)), port.lastEnd)
        assertEquals(Instant.parse("2024-01-01T00:00:00+08:00").toNanos(), port.lastStart)
    }

    @Test
    fun leapYearBucketsAll366DaysWhileCommonYearHas365() {
        val date = LocalDate(2024, 1, 1)
        val leapNanos = (0 until 366).map { offset -> P806Periods.localDayStartEpochNanos(date.plus(offset, DateTimeUnit.DAY)) }
        val leapPort = RecordingYearPort()
        leapPort.answer = { _, _, _ -> leapNanos }
        val leap = assertIs<YearPresenceResult.Success>(QueryYearActiveDays(leapPort, ledgerId).query(2024)).presence
        assertEquals(366, leap.dates.size)
        assertTrue(LocalDate(2024, 2, 29) in leap.dates)

        val commonPort = RecordingYearPort()
        commonPort.answer = { _, startNanos, _ -> listOf(startNanos) }
        val common = assertIs<YearPresenceResult.Success>(QueryYearActiveDays(commonPort, ledgerId).query(2023)).presence
        assertEquals(setOf(LocalDate(2023, 1, 1)), common.dates)
        assertEquals(P806Periods.localDayStartEpochNanos(LocalDate(2023, 1, 1)), commonPort.lastStart)
        assertEquals(P806Periods.localDayStartEpochNanos(LocalDate(2024, 1, 1)), commonPort.lastEnd)
    }

    @Test
    fun outOfRangeYearsAreUnavailableWithoutReadingThePort() {
        listOf(0, -1, 9999, Int.MAX_VALUE).forEach { year ->
            val port = RecordingYearPort()
            assertEquals(YearPresenceResult.Unavailable, QueryYearActiveDays(port, ledgerId).query(year))
            assertEquals(0, port.calls, "year $year must be rejected before the read")
        }
        // 2300 is inside the civil guard but outside the Long nanosecond range; checked boundary
        // generation fails before any read.
        val overflowPort = RecordingYearPort()
        assertEquals(YearPresenceResult.Unavailable, QueryYearActiveDays(overflowPort, ledgerId).query(2300))
        assertEquals(0, overflowPort.calls)
    }

    @Test
    fun readFailureAndUnimplementedPortAreUnavailableNeverAnEmptyYear() {
        val throwing = ThrowingYearPort()
        assertEquals(YearPresenceResult.Unavailable, QueryYearActiveDays(throwing, ledgerId).query(2026))

        val unimplemented = UnimplementedYearPort()
        assertEquals(YearPresenceResult.Unavailable, QueryYearActiveDays(unimplemented, ledgerId).query(2026))
    }

    @Test
    fun defaultPortProjectionKeepsFullNanosecondPrecisionAndFiltersTheYearWindow() {
        val start = Instant.parse("2026-01-01T00:00:00+08:00")
        val justBeforeStart = Instant.parse("2025-12-31T15:59:59.999999999Z")
        val end = Instant.parse("2027-01-01T00:00:00+08:00")
        val rows =
            listOf(
                entryRow("before", justBeforeStart),
                entryRow("start", start),
                entryRow("end", end),
            )
        val port = EntryRowsPort(rows)
        assertEquals(
            listOf(start.toNanos()),
            port.loadEffectiveStatisticsNanosInWindow(
                ledgerId = ledgerId,
                startEpochNanosInclusive = start.toNanos(),
                endExclusiveEpochNanos = end.toNanos(),
            ),
        )
        val presence =
            assertIs<YearPresenceResult.Success>(
                QueryYearActiveDays(port, ledgerId).query(2026),
            ).presence
        assertEquals(setOf(LocalDate(2026, 1, 1)), presence.dates)
    }

    @Test
    fun fallbackPortOverflowingInstantSurfacesAsUnavailableInsteadOfWrappingIntoAnotherYear() {
        val start = Instant.parse("2015-01-01T00:00:00+08:00")
        val end = Instant.parse("2016-01-01T00:00:00+08:00")
        val port = EntryRowsPort(listOf(entryRow("far-future", Instant.parse("2600-01-01T00:00:00Z"))))
        // Raw Long nanosecond multiplication would wrap 2600-01-01 into 2015-06-13 and falsely
        // report an active day; the checked conversion must fail and surface as Unavailable.
        assertFailsWith<ArithmeticException> {
            port.loadEffectiveStatisticsNanosInWindow(
                ledgerId = ledgerId,
                startEpochNanosInclusive = p806EpochNanos(start),
                endExclusiveEpochNanos = p806EpochNanos(end),
            )
        }
        assertEquals(YearPresenceResult.Unavailable, QueryYearActiveDays(port, ledgerId).query(2015))
        assertEquals(YearPresenceResult.Unavailable, QueryYearActiveDays(port, ledgerId).query(2025))
    }

    private fun entryRow(
        id: String,
        statisticsAt: Instant,
    ): LedgerEntryRow =
        LedgerEntryRow(
            transactionId = TransactionId("tx-$id"),
            currentVersionId = TransactionVersionId("v-$id"),
            kind = TransactionKind.EXPENSE,
            occurredAt = statisticsAt,
            statisticsAt = statisticsAt,
            note = null,
            postings = emptyList(),
        )

    private fun Instant.toNanos(): Long = epochSeconds * 1_000_000_000L + nanosecondsOfSecond.toLong()

    private open class YearPortBase : LedgerCurrentStateReadPort {
        override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

        override fun findManualExpenseByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualExpenseCommitRecord? = null

        override fun findManualExpenseByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedExpenseReceipt,
        ): ManualExpenseCommitRecord? = null

        override fun findManualIncomeByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualIncomeCommitRecord? = null

        override fun findManualIncomeByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedIncomeReceipt,
        ): ManualIncomeCommitRecord? = null

        override fun findManualTransferByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualTransferCommitRecord? = null

        override fun findManualTransferByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedTransferReceipt,
        ): ManualTransferCommitRecord? = null
    }

    private class RecordingYearPort : YearPortBase() {
        var answer: (LedgerId, Long, Long) -> List<Long> = { _, _, _ -> emptyList() }
        var calls = 0
        var lastLedgerId: LedgerId? = null
        var lastStart = 0L
        var lastEnd = 0L

        override fun loadEffectiveStatisticsNanosInWindow(
            ledgerId: LedgerId,
            startEpochNanosInclusive: Long,
            endExclusiveEpochNanos: Long,
        ): List<Long> {
            calls += 1
            lastLedgerId = ledgerId
            lastStart = startEpochNanosInclusive
            lastEnd = endExclusiveEpochNanos
            return answer(ledgerId, startEpochNanosInclusive, endExclusiveEpochNanos)
        }
    }

    private class ThrowingYearPort : YearPortBase() {
        override fun loadEffectiveStatisticsNanosInWindow(
            ledgerId: LedgerId,
            startEpochNanosInclusive: Long,
            endExclusiveEpochNanos: Long,
        ): List<Long> = error("database unavailable")
    }

    private class UnimplementedYearPort : YearPortBase()

    private class EntryRowsPort(
        private val rows: List<LedgerEntryRow>,
    ) : YearPortBase() {
        override fun loadLedgerEntryRows(ledgerId: LedgerId): List<LedgerEntryRow> = rows
    }
}
