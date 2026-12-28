package com.unifiedledger.ui.shell

import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.YearPresence
import com.unifiedledger.application.YearPresenceResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.LedgerSurfaces
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

/** Typed failures of the read-only calendar surface. */
enum class CalendarReadFailure {
    UNAVAILABLE,
    READ_FAILED,
    CATALOG_UPDATED,
    GENERATION_CHANGED,
    INVALID_PAYLOAD,
}

internal fun calendarReadFailureMessage(failure: CalendarReadFailure): String =
    when (failure) {
        CalendarReadFailure.UNAVAILABLE -> "日历数据暂时不可用，请稍后重试"
        CalendarReadFailure.READ_FAILED -> "日历读取失败，请稍后再试"
        CalendarReadFailure.CATALOG_UPDATED -> "账目目录已更新，请重试"
        CalendarReadFailure.GENERATION_CHANGED -> "账本数据已更新，请重试"
        CalendarReadFailure.INVALID_PAYLOAD -> "日历数据不一致，暂时无法展示"
    }

/** The read-only month/day result family; an empty day is a Ready value, never a failure. */
sealed interface CalendarReadResult<out T> {
    data class Ready<T>(
        val value: T,
    ) : CalendarReadResult<T>

    data class Failed(
        val failure: CalendarReadFailure,
    ) : CalendarReadResult<Nothing>
}

/** A day page hops to IO only when both the month and the report drilldown surfaces are wired. */
internal fun calendarDrilldownAvailable(surfaces: LedgerSurfaces): Boolean = surfaces.p806Calendar && surfaces.p806Drilldown

/** One day's drilldown page, already projected into the shared entry-row model. */
data class CalendarDayData(
    val ledgerId: LedgerId,
    val window: P806Window,
    val rows: List<DarkLedgerEntryItem>,
    val totalCount: Int,
    val nextCursor: P806TransactionCursor?,
)

/** Read-only calendar gateway; the default no-op keeps unwired test doubles honest. */
interface CalendarReadGateway {
    val available: Boolean get() = false

    val ledgerId: LedgerId? get() = null

    suspend fun loadMonth(month: YearMonth): CalendarReadResult<P806CalendarView> = CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)

    suspend fun loadDay(
        window: P806Window,
        cursor: P806TransactionCursor? = null,
    ): CalendarReadResult<CalendarDayData> = CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)

    /**
     * B10-T16 (B10-16-03): one bounded year-presence read. A read failure is a typed
     * [CalendarReadResult.Failed], NEVER an empty [YearPresence].
     */
    suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> = CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
}

/** The generation/catalog capture returned while the report lease is held. */
internal data class CalendarReadCapture<T>(
    val generation: Generation,
    val catalogVersion: Long?,
    val result: CalendarReadResult<T>,
)

/**
 * Lands a calendar read after the lease is released: a stale generation or an advanced catalog is
 * discarded as a typed failure rather than rendered as the active ledger's data.
 */
internal fun <T> landCalendarReadOutcome(
    outcome: LeaseOutcome<CalendarReadCapture<T>>,
    isCurrentGeneration: (Generation) -> Boolean,
    currentCatalogVersion: Long?,
    unavailable: () -> CalendarReadResult<T>,
): CalendarReadResult<T> =
    when (outcome) {
        LeaseOutcome.NotReady -> unavailable()
        is LeaseOutcome.Completed -> {
            val capture = outcome.value
            when {
                !isCurrentGeneration(outcome.generation) || capture.generation != outcome.generation ->
                    CalendarReadResult.Failed(CalendarReadFailure.GENERATION_CHANGED)
                currentCatalogVersion != capture.catalogVersion ->
                    CalendarReadResult.Failed(CalendarReadFailure.CATALOG_UPDATED)
                else -> capture.result
            }
        }
    }

/**
 * Lease-scoped implementation over the session-only P8-06 calendar and drilldown queries. Every
 * read runs inside one acquire-first operation lease, re-checks the catalog version after the read,
 * validates the landed payload, and maps raw snapshot failures to typed calendar failures.
 * One interface month call issues one `P806CalendarQuery.query(month)`; the underlying snapshot
 * reader still reads the month's days separately, and that existing read cost is deliberately left
 * unchanged until a real interaction bottleneck is measured.
 */
class LedgerLeaseCalendarGateway(
    private val leaseScope: LedgerLeaseScope,
    // Test seam for the surface probe; production keeps null and reads leaseScope.surfaces.
    private val surfacesOverride: (() -> LedgerSurfaces)? = null,
) : CalendarReadGateway {
    private fun surfaces(): LedgerSurfaces = surfacesOverride?.invoke() ?: leaseScope.surfaces

    override val available: Boolean
        get() = surfaces().p806Calendar

    override val ledgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override suspend fun loadMonth(month: YearMonth): CalendarReadResult<P806CalendarView> {
        if (!available) return CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedReportRead { facade, generation ->
                        readMonthInLease(facade, generation, month)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
            }
        // Land on the caller's (UI) context: the generation/catalog check must run after the IO
        // read has returned, not on the worker thread where a graph swap cannot be observed.
        return landCalendarReadOutcome(
            outcome = outcome,
            isCurrentGeneration = { generation -> leaseScope.isCurrentGeneration(generation) },
            currentCatalogVersion = leaseScope.currentCatalogVersion,
            unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
        )
    }

    override suspend fun loadDay(
        window: P806Window,
        cursor: P806TransactionCursor?,
    ): CalendarReadResult<CalendarDayData> {
        if (!calendarDrilldownAvailable(surfaces())) return CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedReportRead { facade, generation ->
                        readDayInLease(facade, generation, window, cursor)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
            }
        return landCalendarReadOutcome(
            outcome = outcome,
            isCurrentGeneration = { generation -> leaseScope.isCurrentGeneration(generation) },
            currentCatalogVersion = leaseScope.currentCatalogVersion,
            unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
        )
    }

    /**
     * B10-T16: the bounded year active-day read follows the same acquire-first lease, generation
     * and catalog-version landing rules as the month/day reads. Exactly one application query (and
     * one bounded SQL range read) runs per requested year — never a per-day fanout.
     */
    override suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> {
        if (!available) return CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedReportRead { facade, generation ->
                        readYearPresenceInLease(facade, generation, year)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
            }
        return landCalendarReadOutcome(
            outcome = outcome,
            isCurrentGeneration = { generation -> leaseScope.isCurrentGeneration(generation) },
            currentCatalogVersion = leaseScope.currentCatalogVersion,
            unavailable = { CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE) },
        )
    }

    private fun readMonthInLease(
        facade: P503LedgerFacade,
        generation: Generation,
        month: YearMonth,
    ): CalendarReadCapture<P806CalendarView> {
        val query =
            facade.p806CalendarQuery
                ?: return CalendarReadCapture(
                    generation = generation,
                    catalogVersion = facade.currentCatalogVersion,
                    result = CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE),
                )
        val catalogVersion = query.catalogVersion
        if (facade.currentCatalogVersion != catalogVersion) {
            return CalendarReadCapture(
                generation = generation,
                catalogVersion = catalogVersion,
                result = CalendarReadResult.Failed(CalendarReadFailure.CATALOG_UPDATED),
            )
        }
        val snapshot = query.query(month)
        val landed =
            when {
                !leaseScope.isCurrentGeneration(generation) ->
                    CalendarReadResult.Failed(CalendarReadFailure.GENERATION_CHANGED)
                facade.currentCatalogVersion != catalogVersion ->
                    CalendarReadResult.Failed(CalendarReadFailure.CATALOG_UPDATED)
                else ->
                    when (snapshot) {
                        is P806SnapshotResult.Success -> {
                            val view = snapshot.snapshot
                            if (calendarMonthAccepts(view, month, facade.ledgerId)) {
                                CalendarReadResult.Ready(view)
                            } else {
                                CalendarReadResult.Failed(CalendarReadFailure.INVALID_PAYLOAD)
                            }
                        }
                        is P806SnapshotResult.Failed ->
                            CalendarReadResult.Failed(calendarFailureFor(snapshot.failure))
                    }
            }
        return CalendarReadCapture(
            generation = generation,
            catalogVersion = catalogVersion,
            result = landed,
        )
    }

    private fun readDayInLease(
        facade: P503LedgerFacade,
        generation: Generation,
        window: P806Window,
        cursor: P806TransactionCursor?,
    ): CalendarReadCapture<CalendarDayData> {
        val query =
            facade.p806DrilldownQuery
                ?: return CalendarReadCapture(
                    generation = generation,
                    catalogVersion = facade.currentCatalogVersion,
                    result = CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE),
                )
        val catalogVersion = query.catalogVersion
        if (facade.currentCatalogVersion != catalogVersion) {
            return CalendarReadCapture(
                generation = generation,
                catalogVersion = catalogVersion,
                result = CalendarReadResult.Failed(CalendarReadFailure.CATALOG_UPDATED),
            )
        }
        val snapshot = query.query(window = window, cursor = cursor)
        val landed =
            when {
                !leaseScope.isCurrentGeneration(generation) ->
                    CalendarReadResult.Failed(CalendarReadFailure.GENERATION_CHANGED)
                facade.currentCatalogVersion != catalogVersion ->
                    CalendarReadResult.Failed(CalendarReadFailure.CATALOG_UPDATED)
                else ->
                    when (snapshot) {
                        is P806SnapshotResult.Success -> {
                            val view = snapshot.snapshot
                            val page = view.page
                            when {
                                view.ledgerId != facade.ledgerId || view.window != window ->
                                    CalendarReadResult.Failed(CalendarReadFailure.INVALID_PAYLOAD)
                                view.totalCount < page.rows.size ->
                                    CalendarReadResult.Failed(CalendarReadFailure.INVALID_PAYLOAD)
                                cursor == null && page.rows.isEmpty() && view.totalCount != 0 ->
                                    CalendarReadResult.Failed(CalendarReadFailure.INVALID_PAYLOAD)
                                else -> {
                                    val snapshotView = facade.catalogSnapshot()
                                    val catalog = facade.currentAuthoritativeCatalog()
                                    CalendarReadResult.Ready(
                                        CalendarDayData(
                                            ledgerId = view.ledgerId,
                                            window = view.window,
                                            rows =
                                                page.rows.map { row ->
                                                    darkCalendarEntryItem(row, snapshotView, catalog)
                                                },
                                            totalCount = view.totalCount,
                                            nextCursor = page.nextCursor,
                                        ),
                                    )
                                }
                            }
                        }
                        is P806SnapshotResult.Failed ->
                            CalendarReadResult.Failed(calendarFailureFor(snapshot.failure))
                    }
            }
        return CalendarReadCapture(
            generation = generation,
            catalogVersion = catalogVersion,
            result = landed,
        )
    }

    private fun readYearPresenceInLease(
        facade: P503LedgerFacade,
        generation: Generation,
        year: Int,
    ): CalendarReadCapture<YearPresence> {
        val query =
            facade.queryYearActiveDays
                ?: return CalendarReadCapture(
                    generation = generation,
                    catalogVersion = facade.currentCatalogVersion,
                    result = CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE),
                )
        val catalogVersion = facade.currentCatalogVersion
        val result = query.query(year)
        val landed =
            when {
                !leaseScope.isCurrentGeneration(generation) ->
                    CalendarReadResult.Failed(CalendarReadFailure.GENERATION_CHANGED)
                facade.currentCatalogVersion != catalogVersion ->
                    CalendarReadResult.Failed(CalendarReadFailure.CATALOG_UPDATED)
                else ->
                    when (result) {
                        is YearPresenceResult.Success -> {
                            val presence = result.presence
                            if (
                                presence.year == year &&
                                presence.dates.size <= com.unifiedledger.application.P806_MAX_YEAR_DAYS &&
                                presence.dates.all { date -> date.year == year }
                            ) {
                                CalendarReadResult.Ready(presence)
                            } else {
                                CalendarReadResult.Failed(CalendarReadFailure.INVALID_PAYLOAD)
                            }
                        }
                        YearPresenceResult.Unavailable ->
                            CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
                    }
            }
        return CalendarReadCapture(
            generation = generation,
            catalogVersion = catalogVersion,
            result = landed,
        )
    }
}

internal fun calendarFailureFor(failure: P806SnapshotFailure): CalendarReadFailure =
    when (failure) {
        P806SnapshotFailure.CatalogVersionMismatch -> CalendarReadFailure.CATALOG_UPDATED
        P806SnapshotFailure.Unavailable -> CalendarReadFailure.READ_FAILED
        else -> CalendarReadFailure.INVALID_PAYLOAD
    }

/** Structural payload validation for a landed month: ledger, month, distinct axis, exact days. */
internal fun calendarMonthAccepts(
    view: P806CalendarView,
    month: YearMonth,
    ledgerId: LedgerId,
): Boolean {
    if (view.ledgerId != ledgerId || view.month != month) return false
    if (view.axis.distinct().size != view.axis.size) return false
    if (view.days.size != month.numberOfDays) return false
    return view.days.withIndex().all { (index, day) ->
        day.date == month.firstDay.plus(index, DateTimeUnit.DAY) &&
            day.currencies.map { row -> row.currency } == view.axis
    }
}
