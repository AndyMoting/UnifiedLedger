package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime

/**
 * P8-06 batch a (D-343; spec sections 3.5/3.7/3.8): the four read use cases over the composite
 * snapshots.
 *
 * Contracts held here (D-343 3.5.4/3.7, 无期间（NoPeriod）/类型化读失败):
 * - the caller's immutable catalog of the same generation travels in the new report/calendar
 *   request, and the reader applies the shared axis rule inside its own transaction;
 * - a clock failure is a typed `Unavailable` **only** on the paths that actually need the clock
 *   (report "today", the calendar's default month);
 * - a read-port throw — including the default `UnsupportedOperationException` — is a typed
 *   `Unavailable`, never an escaped exception;
 * - a report on a ledger without any effective period answers the explicit NoPeriod payload for
 *   all five period kinds (the daily average is then not applicable, not zero);
 * - a period that cannot be represented is `InvalidWindow`, and checked amount overflow is
 *   `InvalidState`.
 *
 * P8-06 batch b (D-343 section 3.1.3): the success path also checks the SNAPSHOT's own evidence —
 * window and span are both present or both absent, a period-less payload is the honest empty shape,
 * and the raw window equals the window the request resolves to against this call's single `today`.
 * A half shape, a dishonest empty payload or a divergent window is a typed `InvalidState`; the
 * version check still runs first and the resolution still answers `InvalidWindow` before the window
 * comparison.
 */
class P806ReportQuery(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
    private val authority: CatalogAuthority,
    private val clock: LedgerClock,
) {
    /**
     * The catalog generation this query binds at construction: the same immutable [authority] the
     * request's expected version comes from (D-343; spec sections 3.5.1/3.8). A successful raw
     * snapshot is checked against it before any fold, so a payload from another generation never
     * becomes a zero period.
     */
    val catalogVersion: Long = authority.catalogVersion

    /** The folded report for [period] (spec section 3.1: the caller picks the period). */
    fun query(period: P806Period): P806SnapshotResult<P806ReportView> {
        // The whole clock INPUT stage is one typed try: today, the next local midnight and the
        // report-zone projection. Any exception there is a typed Unavailable, never an escaped one.
        val today: LocalDate
        val futureFromEpochNanos: Long
        try {
            today = clock.now().toLocalDateTime(MonthlyBuckets.REPORT_TIME_ZONE).date
            futureFromEpochNanos = P806Periods.nextLocalMidnightEpochNanos(today)
        } catch (clockFailure: Exception) {
            return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
        }
        // Geometry first (no ledger data involved): a bad or unrepresentable custom window is an
        // InvalidWindow even on an empty ledger, never a NoPeriod and never a read failure.
        if (P806Periods.validateGeometry(period, today) == P806PeriodResolution.InvalidWindow) {
            return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidWindow)
        }
        val request =
            P806ReportRequest(
                ledgerId = ledgerId,
                catalog = authority.catalog,
                period = period,
                today = today,
                futureFromEpochNanos = futureFromEpochNanos,
                expectedCatalogVersion = authority.catalogVersion,
            )
        val result =
            try {
                readPort.readReportSnapshot(request)
            } catch (readFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        return when (result) {
            is P806SnapshotResult.Success -> {
                // Version first (D-343; spec sections 3.5.1/3.8): the success-path failures below may
                // only be judged on a snapshot of this query's generation.
                if (result.snapshot.catalogVersion != catalogVersion) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.CatalogVersionMismatch)
                }
                val snapshot = result.snapshot
                // Same-snapshot shape (D-343 section 3.1.3): the window and the span are read in ONE
                // transaction, so a period payload carries both and a period-less ledger carries
                // neither. A half shape is bad data — NEVER a period-less ledger (that is the one
                // mapping this check exists to forbid).
                if ((snapshot.window == null) != (snapshot.span == null)) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                }
                // 无期间（NoPeriod）: no effective period at all (empty ledger) — every period kind
                // answers NoPeriod, never a zero-valued period. The payload itself must be honest: a
                // ledger without a period has nothing to report, so any amount/count/page row here is
                // an inconsistent snapshot, not an empty period.
                if (snapshot.window == null) {
                    if (!p806ReportNoPeriodPayloadIsHonest(snapshot)) {
                        return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                    }
                    return fold { P806Folds.report(snapshot, ledgerId, authority.catalog, null) }
                }
                // The resolution reuses the SINGLE `today` this call already read for the request and
                // the future threshold — the window is never verified against a second clock read.
                val resolved =
                    when (val resolution = P806Periods.resolve(period, today, snapshot.span)) {
                        is P806PeriodResolution.Resolved -> resolution.period
                        P806PeriodResolution.NotApplicable -> return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                        P806PeriodResolution.InvalidWindow -> return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidWindow)
                    }
                // Same-snapshot evidence: the raw window must be exactly the window this request
                // resolves to. A real adapter reads it that way (a divergence guard against a future
                // reader change); a reader that answers another window is caught here instead of
                // splitting one payload across two periods.
                if (snapshot.window != resolved.window) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                }
                fold { P806Folds.report(snapshot, ledgerId, authority.catalog, resolved) }
            }
            is P806SnapshotResult.Failed -> P806SnapshotResult.Failed(result.failure)
        }
    }

    private fun <T> fold(block: () -> T): P806SnapshotResult<T> =
        try {
            P806SnapshotResult.Success(block())
        } catch (overflow: ArithmeticException) {
            P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
        } catch (inconsistent: IllegalStateException) {
            P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
        } catch (invalidRaw: IllegalArgumentException) {
            // A raw grouped row that violates the gross/refund/net contract is a data-integrity
            // failure, not a read failure.
            P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
        }
}

/**
 * P8-06 batch b (D-343 section 3.1.3): whether a period-less payload is the honest empty shape a
 * ledger without any effective period produces. Amounts, counts, a page, a detail count or an
 * activity axis on such a payload describe a period (or a currency population) the snapshot does not
 * name — an inconsistent snapshot, never an empty period, and never an "infinite range" either. The
 * production reader's no-period branch answers all of these empty, so the check is a regression
 * guard, not a behaviour change.
 */
private fun p806ReportNoPeriodPayloadIsHonest(snapshot: P806ReportSnapshot): Boolean =
    snapshot.postingTotals.isEmpty() &&
        snapshot.transactionCount == 0 &&
        snapshot.currencyCounts.isEmpty() &&
        snapshot.currencyAxis.isEmpty() &&
        snapshot.futureTransactionCount == 0 &&
        snapshot.firstPage.rows.isEmpty() &&
        snapshot.firstPage.nextCursor == null &&
        snapshot.detailCount == 0

class P806CalendarQuery(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
    private val authority: CatalogAuthority,
    private val clock: LedgerClock,
) {
    /**
     * The catalog generation this query binds at construction (see [P806ReportQuery.catalogVersion]);
     * a successful raw snapshot from another generation is a typed mismatch, never a zero month.
     */
    val catalogVersion: Long = authority.catalogVersion

    /**
     * The folded calendar for [month]; `null` resolves to the reporting zone's current month and is
     * the only path that touches the clock (D-343 3.7（时钟输入阶段）). The month buckets stay computable without
     * any ledger span (无期间（NoPeriod） allows the shared date geometry on an empty ledger).
     */
    fun query(month: YearMonth? = null): P806SnapshotResult<P806CalendarView> {
        val effectiveMonth =
            month ?: try {
                val today = clock.now().toLocalDateTime(MonthlyBuckets.REPORT_TIME_ZONE).date
                YearMonth(today.year, today.month)
            } catch (clockFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        val request =
            P806CalendarRequest(
                ledgerId = ledgerId,
                catalog = authority.catalog,
                month = effectiveMonth,
                expectedCatalogVersion = authority.catalogVersion,
            )
        val result =
            try {
                readPort.readCalendarSnapshot(request)
            } catch (readFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        return when (result) {
            is P806SnapshotResult.Success -> {
                if (result.snapshot.catalogVersion != catalogVersion) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.CatalogVersionMismatch)
                }
                try {
                    P806SnapshotResult.Success(P806Folds.calendar(result.snapshot, ledgerId, authority.catalog))
                } catch (overflow: ArithmeticException) {
                    P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                } catch (inconsistent: IllegalStateException) {
                    P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                }
            }
            is P806SnapshotResult.Failed -> P806SnapshotResult.Failed(result.failure)
        }
    }
}

class P806DrilldownQuery(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
    private val authority: CatalogAuthority,
) {
    /**
     * The catalog generation this query binds at construction (see [P806ReportQuery.catalogVersion]);
     * a successful raw snapshot from another generation is a typed mismatch, never a zero page.
     */
    val catalogVersion: Long = authority.catalogVersion

    /** One detail page plus the exact count under the same predicate (spec section 3.9.3). */
    fun query(
        window: P806Window,
        categoryId: CategoryId? = null,
        cursor: P806TransactionCursor? = null,
    ): P806SnapshotResult<P806DrilldownView> {
        val request =
            P806DrilldownRequest(
                ledgerId = ledgerId,
                window = window,
                categoryId = categoryId,
                cursor = cursor,
                expectedCatalogVersion = authority.catalogVersion,
            )
        val result =
            try {
                readPort.readDrilldownSnapshot(request)
            } catch (readFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        return when (result) {
            is P806SnapshotResult.Success -> {
                if (result.snapshot.catalogVersion != catalogVersion) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.CatalogVersionMismatch)
                }
                P806SnapshotResult.Success(
                    P806DrilldownView(
                        ledgerId = ledgerId,
                        window = result.snapshot.window,
                        page = result.snapshot.page,
                        totalCount = result.snapshot.totalCount,
                    ),
                )
            }
            is P806SnapshotResult.Failed -> P806SnapshotResult.Failed(result.failure)
        }
    }
}

class P806AccountPostingsQuery(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
    private val authority: CatalogAuthority,
) {
    /**
     * The catalog generation this query binds at construction (see [P806ReportQuery.catalogVersion]);
     * a successful raw snapshot from another generation is a typed mismatch, never a zero flow.
     */
    val catalogVersion: Long = authority.catalogVersion

    /** One account-postings page plus the exact posting count (spec section 3.2.2). */
    fun query(
        accountId: AccountId,
        window: P806Window? = null,
        cursor: P806AccountCursor? = null,
    ): P806SnapshotResult<P806AccountView> {
        val request =
            P806AccountRequest(
                ledgerId = ledgerId,
                accountId = accountId,
                window = window,
                cursor = cursor,
                expectedCatalogVersion = authority.catalogVersion,
            )
        val result =
            try {
                readPort.readAccountPostingsSnapshot(request)
            } catch (readFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        return when (result) {
            is P806SnapshotResult.Success -> {
                if (result.snapshot.catalogVersion != catalogVersion) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.CatalogVersionMismatch)
                }
                P806SnapshotResult.Success(
                    P806AccountView(
                        ledgerId = ledgerId,
                        accountId = accountId,
                        page = result.snapshot.page,
                        totalCount = result.snapshot.totalCount,
                    ),
                )
            }
            is P806SnapshotResult.Failed -> P806SnapshotResult.Failed(result.failure)
        }
    }

    /**
     * Whole-history bounded per-currency posting aggregate for one member account. It is an
     * independent read with no cursor, so paging the posting list can never alter its result.
     */
    fun accountStats(accountId: AccountId): P806SnapshotResult<P806AccountStatsView> {
        val request =
            P806AccountStatsRequest(
                ledgerId = ledgerId,
                accountId = accountId,
                expectedCatalogVersion = authority.catalogVersion,
            )
        val result =
            try {
                readPort.readAccountStatsSnapshot(request)
            } catch (readFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        return when (result) {
            is P806SnapshotResult.Success -> {
                if (result.snapshot.catalogVersion != catalogVersion) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.CatalogVersionMismatch)
                }
                P806SnapshotResult.Success(
                    P806AccountStatsView(
                        ledgerId = ledgerId,
                        accountId = accountId,
                        rows = result.snapshot.rows,
                    ),
                )
            }
            is P806SnapshotResult.Failed -> P806SnapshotResult.Failed(result.failure)
        }
    }
}

/**
 * B15 (T20): single-snapshot composite cashflow-forecast read.
 *
 * Same-snapshot proof: this query reads `today` and `calculatedAt` from ONE clock call, makes
 * EXACTLY ONE [LedgerCurrentStateReadPort.readCashflowForecastSnapshot] call for balances,
 * occurrences, formal links and the calculation instant, validates the snapshot's integrity,
 * then runs the pure [projectCashflowForecast]. It never sources a starting balance from a
 * second read and never trusts catalogVersion or a UI dataVersion as snapshot proof.
 */
class P806CashflowForecastQuery(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
    private val authority: CatalogAuthority,
    private val clock: LedgerClock,
) {
    /** The catalog generation this query binds at construction. */
    val catalogVersion: Long = authority.catalogVersion

    fun query(
        currencyCode: CurrencyUnit,
        horizon: ForecastHorizon = ForecastHorizon.DAYS_30,
        selectedAccountIds: Set<AccountId> = emptySet(),
    ): P806SnapshotResult<P806CashflowForecastView> {
        val today: LocalDate
        try {
            val now = clock.now()
            today = now.toLocalDateTime(MonthlyBuckets.REPORT_TIME_ZONE).date
        } catch (clockFailure: Exception) {
            return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
        }
        val request =
            P806CashflowForecastRequest(
                ledgerId = ledgerId,
                currencyCode = currencyCode,
                selectedAccountIds = selectedAccountIds,
                asOfDate = today,
                horizon = horizon,
                expectedCatalogVersion = authority.catalogVersion,
            )
        val result =
            try {
                readPort.readCashflowForecastSnapshot(request)
            } catch (readFailure: Exception) {
                return P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        return when (result) {
            is P806SnapshotResult.Success -> {
                val snapshot = result.snapshot
                if (snapshot.catalogVersion != catalogVersion) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.CatalogVersionMismatch)
                }
                if (!p806CashflowForecastSnapshotIsValid(snapshot)) {
                    return P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                }
                val linksByOccurrence = snapshot.formalLinks.associateBy { link -> link.occurrenceKey }
                val occurrences =
                    snapshot.occurrences.map { item ->
                        val link = linksByOccurrence[item.occurrenceKey]
                        if (link == null) {
                            item
                        } else {
                            item.copy(
                                status = ForecastItemStatus.LINKED_CONFIRMED,
                                linkedTransactionId = link.transactionId,
                            )
                        }
                    }
                when (
                    val projected =
                        projectCashflowForecast(
                            accounts = snapshot.accountBalances,
                            selectedAccountIds = request.selectedAccountIds.map { accountId -> accountId.value },
                            currencyCode = request.currencyCode.code,
                            items = occurrences,
                            asOfDate = today,
                            horizon = horizon,
                            calculatedAtEpochMs = snapshot.calculatedAtEpochMs,
                        )
                ) {
                    is ForecastProjectionResult.Ready ->
                        P806SnapshotResult.Success(P806CashflowForecastView(ledgerId, listOf(projected)))
                    ForecastProjectionResult.Empty ->
                        P806SnapshotResult.Success(P806CashflowForecastView(ledgerId, emptyList()))
                    is ForecastProjectionResult.Overflow,
                    is ForecastProjectionResult.InvalidInput,
                    -> P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState)
                }
            }
            is P806SnapshotResult.Failed -> P806SnapshotResult.Failed(result.failure)
        }
    }
}

/** Snapshot integrity: no duplicate identity, no invalid amount/reference, consistent active links. */
private fun p806CashflowForecastSnapshotIsValid(snapshot: P806CashflowForecastSnapshot): Boolean {
    if (snapshot.calculatedAtEpochMs < 0L) return false
    val accountIds = HashSet<String>()
    for (account in snapshot.accountBalances) {
        if (account.accountId.isBlank() || account.currencyCode.isBlank()) return false
        if (!accountIds.add(account.accountId)) return false
    }
    val occurrenceKeys = HashSet<String>()
    for (item in snapshot.occurrences) {
        if (
            item.occurrenceKey.isBlank() ||
            item.planId.isBlank() ||
            item.accountId.isBlank() ||
            item.currencyCode.isBlank()
        ) {
            return false
        }
        if (item.amountMinor <= 0L) return false
        if (!occurrenceKeys.add(item.occurrenceKey)) return false
    }
    val linkOccurrences = HashSet<String>()
    val linkTransactions = HashSet<String>()
    for (link in snapshot.formalLinks) {
        if (link.occurrenceKey.isBlank() || link.transactionId.isBlank()) return false
        if (!linkOccurrences.add(link.occurrenceKey)) return false
        if (!linkTransactions.add(link.transactionId)) return false
    }
    val occurrencesByKey = snapshot.occurrences.associateBy { item -> item.occurrenceKey }
    for (link in snapshot.formalLinks) {
        val occurrence = occurrencesByKey[link.occurrenceKey] ?: continue
        val linked = occurrence.linkedTransactionId
        if (linked != null && linked != link.transactionId) return false
    }
    return true
}
