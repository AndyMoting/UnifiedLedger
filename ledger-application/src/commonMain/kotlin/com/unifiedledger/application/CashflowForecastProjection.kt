package com.unifiedledger.application

import com.unifiedledger.domain.AccountKind
import kotlinx.datetime.DateTimeArithmeticException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.time.Instant

/*
 * B15-20-01 (T20) pure cashflow-forecast projection core.
 *
 * This file is a side-effect-free calculation and value-model slice: it reads no database,
 * writes no ledger, consumes no formal budget and never touches a clock. The caller passes
 * every input explicitly. Amounts are exact Long minor units; binary floating point is never
 * used anywhere in ledger-application.
 *
 * Product decisions (B15 = A, user-approved 2026-12-28):
 *  - the starting balance is the current balance of every unarchived asset account, optionally
 *    narrowed by an account-id subset; a series is always single-currency and never sums
 *    across currencies;
 *  - every future source belongs to the SAME included account scope as the starting balance via
 *    its trusted [ForecastSourceItem.accountId]; another account's plan never moves this series;
 *  - the default forecast horizon is 30 days, with 90 days selectable;
 *  - the conservative line (保守线) starts at the starting balance and subtracts only
 *    confirmed/fixed upcoming expenses;
 *  - the expected line (预计线) is the conservative line plus selected expected income minus
 *    selected other expected expenses.
 *
 * A projection is read-only by construction. Once an item posts (a LINKED_CONFIRMED item and
 * the account balance that already contains its amount) it is excluded from the projection,
 * so the expense is never deducted a second time.
 */

/** The selectable forecast horizons. [days] is the window length in natural days. */
enum class ForecastHorizon(
    val days: Int,
) {
    DAYS_30(30),
    DAYS_90(90),
}

/** The role a forecast source item plays in the two forecast lines. */
enum class ForecastItemKind {
    /** A confirmed/fixed upcoming expense: deducted by both lines. */
    FIXED_EXPENSE,

    /** A selected expected income: added to the expected line only. */
    EXPECTED_INCOME,

    /** A selected other expected expense: subtracted from the expected line only. */
    EXPECTED_OTHER_EXPENSE,
}

/**
 * Lifecycle state of a forecast source occurrence.
 *
 * Only [OPEN] occurrences can contribute. [LINKED_CONFIRMED] has already become a formal
 * transaction (and is already reflected in the current balance), [CANCELLED] / [SKIPPED]
 * are dead, [OVERDUE_UNCONFIRMED] awaits explicit confirmation and [INTERNAL_TRANSFER]
 * is a transfer inside the selected account scope whose net effect is zero.
 */
enum class ForecastItemStatus {
    OPEN,
    LINKED_CONFIRMED,
    CANCELLED,
    SKIPPED,
    OVERDUE_UNCONFIRMED,
    INTERNAL_TRANSFER,
}

/**
 * One candidate occurrence feeding the forecast.
 *
 * [occurrenceKey] is the stable identity of one plan occurrence (for example a plan id plus
 * its period key). The projection sorts and de-duplicates deterministically by
 * (date, occurrenceKey), so input order never changes the result.
 *
 * [amountMinor] is always a POSITIVE magnitude: the sign is applied by [kind].
 *
 * [accountId] is the trusted account attribution of the occurrence (the pinned plan revision's
 * payment account), and must be non-blank. It is never guessed from currency or any other field:
 * a source whose account is outside the included starting-balance scope is excluded as
 * [ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE] rather than attributed to another account.
 */
data class ForecastSourceItem(
    val occurrenceKey: String,
    val planId: String,
    val accountId: String,
    val date: LocalDate,
    val amountMinor: Long,
    val currencyCode: String,
    val kind: ForecastItemKind,
    val status: ForecastItemStatus,
    val selectedForExpected: Boolean = false,
    val label: String = "",
    val linkedTransactionId: String? = null,
)

/**
 * One candidate account balance feeding the starting balance.
 *
 * Only [AccountKind.ASSET] accounts take part (the B15 starting-balance scope is the current
 * balance of unarchived asset accounts); liability, equity, income and expense accounts are
 * excluded even when they match the currency and the account filter. [archived] accounts
 * never take part either, even when selected. [balanceMinor] is signed (an overdrawn asset
 * account is negative); it is an exact minor-unit value.
 */
data class ForecastAccountBalance(
    val accountId: String,
    val currencyCode: String,
    val balanceMinor: Long,
    val archived: Boolean = false,
    val kind: AccountKind = AccountKind.ASSET,
)

/** The single, exact reason why a source item does not contribute to a forecast point. */
enum class ForecastExclusionReason {
    /** The occurrence's account is outside the forecast's starting-balance account scope. */
    OUTSIDE_ACCOUNT_SCOPE,

    /** The occurrence is already linked to a formal transaction; its money is in the balance. */
    ALREADY_LINKED_CONFIRMED,
    CANCELLED,
    SKIPPED,

    /** An internal transfer inside the selected scope is net zero by definition. */
    INTERNAL_TRANSFER_NET_ZERO,
    DIFFERENT_CURRENCY,
    OUTSIDE_HORIZON,

    /** An expected item the user did not select for the expected line. */
    NOT_SELECTED,

    /** An overdue occurrence left unconfirmed for explicit review — never auto-deducted. */
    OVERDUE_PENDING_CONFIRMATION,
}

/**
 * One excluded source item with its exact reason. The original [item] stays intact so the
 * detail view can show the date, plan and amount without re-reading the source.
 */
data class ForecastExcludedItem(
    val item: ForecastSourceItem,
    val reason: ForecastExclusionReason,
) {
    val occurrenceKey: String get() = item.occurrenceKey
    val planId: String get() = item.planId
    val date: LocalDate get() = item.date
    val amountMinor: Long get() = item.amountMinor
    val currencyCode: String get() = item.currencyCode
    val kind: ForecastItemKind get() = item.kind
    val status: ForecastItemStatus get() = item.status
    val selectedForExpected: Boolean get() = item.selectedForExpected
    val label: String get() = item.label
    val linkedTransactionId: String? get() = item.linkedTransactionId
    val exclusionReason: ForecastExclusionReason get() = reason
}

/**
 * One point of the daily double-line series.
 *
 * [conservativeMinor] and [expectedMinor] are the balance values AFTER applying every
 * contributing item dated on [date]. [contributingKeys] lists the occurrence keys applied
 * exactly at this point (sorted); a date with no change carries an empty list.
 * [overflow] marks a point whose arithmetic could not be represented in a Long — a Ready
 * result never contains such a point because the whole projection then returns
 * [ForecastProjectionResult.Overflow].
 */
data class ForecastSeriesPoint(
    val date: LocalDate,
    val conservativeMinor: Long,
    val expectedMinor: Long,
    val contributingKeys: List<String> = emptyList(),
    val overflow: Boolean = false,
)

/**
 * Typed outcome of [projectCashflowForecast]. Never throws for malformed input or arithmetic:
 * a caller gets one of these alternatives and must render [InvalidInput] / [Overflow] as an
 * explicit failure (with retry), and [Empty] as the empty state.
 */
sealed interface ForecastProjectionResult {
    /**
     * A complete, typed projection. [includedAccountIds] is sorted and unique, [excludedItems]
     * is in deterministic (date, occurrenceKey) order and carries every excluded source item
     * with its exact [ForecastExclusionReason].
     */
    data class Ready(
        val currencyCode: String,
        val startingBalanceMinor: Long,
        val horizonDays: Int,
        val asOfDate: LocalDate,
        val calculatedAt: Instant,
        val includedAccountIds: List<String>,
        val points: List<ForecastSeriesPoint>,
        val excludedItems: List<ForecastExcludedItem>,
        val hasUpcomingItems: Boolean,
        val endConservativeMinor: Long,
        val endExpectedMinor: Long,
        val includedItems: List<ForecastSourceItem> = emptyList(),
    ) : ForecastProjectionResult {
        /** The calculation timestamp in epoch milliseconds (the repo Instant stores the same). */
        val calculatedAtEpochMs: Long get() = calculatedAt.toEpochMilliseconds()

        /** Overdue, unconfirmed occurrences surfaced for explicit review — never auto-deducted. */
        val pendingReviewItems: List<ForecastExcludedItem>
            get() = excludedItems.filter { it.reason == ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION }
    }

    /** Checked Long arithmetic overflowed while computing the projection. */
    data class Overflow(
        val message: String = "cashflow forecast arithmetic overflow",
        val date: LocalDate? = null,
        val occurrenceKey: String? = null,
    ) : ForecastProjectionResult

    /** The supplied input cannot produce a meaningful projection (blank currency, bad amount...). */
    data class InvalidInput(
        val message: String = "invalid cashflow forecast input",
    ) : ForecastProjectionResult

    /** No eligible account exists in the requested account scope and currency. */
    data object Empty : ForecastProjectionResult
}

/**
 * Projects the two forecast lines for one currency and one account scope.
 *
 * The forecast window is inclusive: [asOfDate] through [asOfDate] + [horizon] days. Items
 * dated before [asOfDate] or after that last date are excluded with
 * [ForecastExclusionReason.OUTSIDE_HORIZON]. selectedAccountIds is an optional filter: an
 * empty collection means every unarchived same-currency asset account; a non-empty
 * collection is intersected with the unarchived same-currency asset accounts. Account ids
 * not present in [accounts] are simply absent. Accounts of another currency are never
 * summed, and [ForecastAccountBalance.kind] must be [AccountKind.ASSET] to qualify: a
 * liability (or equity/income/expense) account never contributes to the starting balance.
 * Future sources use exactly that same included account-id set: an item whose
 * [ForecastSourceItem.accountId] is not one of the included accounts is never guessed into
 * the series and is reported as [ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE]. A blank
 * accountId or currencyCode is [ForecastProjectionResult.InvalidInput].
 *
 * Determinism: the input order of [accounts] and [items] never changes the result. Source
 * items are sorted by (date, occurrenceKey) with a full-field tie-break and identical
 * duplicates are collapsed. If the same (date, occurrenceKey) carries conflicting content
 * the result is [ForecastProjectionResult.InvalidInput] rather than an order-dependent pick.
 *
 * Formula (the contract is pinned here, together with the UI explanation):
 *  - startingBalanceMinor = sum of the balance of included accounts (checked add);
 *  - conservativeMinor = startingBalanceMinor − sum(FIXED_EXPENSE, OPEN, in-window);
 *  - expectedMinor = conservativeMinor + sum(selected EXPECTED_INCOME) −
 *    sum(selected EXPECTED_OTHER_EXPENSE).
 *
 * Exclusion precedence is account scope first: an occurrence whose account is outside the
 * included starting-balance scope reports [ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE]
 * even when its lifecycle/currency/horizon/selection would also exclude it (so another
 * account's overdue/cancelled/skipped rows never appear as pending review or lifecycle
 * details). Within the account scope the existing precedence is preserved: status first (an
 * already linked/cancelled/skipped/overdue/internal transfer occurrence reports that lifecycle
 * reason even if another filter also applies), then currency, then horizon, then selection.
 *
 * Every balance addition and subtraction is checked: a [Long.MAX_VALUE] / [Long.MIN_VALUE]
 * boundary never silently wraps and returns [ForecastProjectionResult.Overflow] instead.
 *
 * This function is pure: no clock reads, no persistence and no ledger mutation.
 */
fun projectCashflowForecast(
    accounts: List<ForecastAccountBalance>,
    selectedAccountIds: Collection<String>,
    currencyCode: String,
    items: List<ForecastSourceItem>,
    asOfDate: LocalDate,
    horizon: ForecastHorizon,
    calculatedAt: Instant,
): ForecastProjectionResult {
    if (currencyCode.isBlank()) {
        return ForecastProjectionResult.InvalidInput("currencyCode must not be blank")
    }
    val sortedItems = items.sortedWith(FORECAST_SOURCE_ITEM_ORDER)
    for (item in sortedItems) {
        if (item.amountMinor <= 0L) {
            return ForecastProjectionResult.InvalidInput(
                "amountMinor must be a positive magnitude: ${item.occurrenceKey}",
            )
        }
        if (item.accountId.isBlank()) {
            return ForecastProjectionResult.InvalidInput(
                "accountId must not be blank: ${item.occurrenceKey}",
            )
        }
    }
    val horizonEndDate =
        try {
            asOfDate.plus(horizon.days, DateTimeUnit.DAY)
        } catch (error: DateTimeArithmeticException) {
            return ForecastProjectionResult.InvalidInput("asOfDate plus horizon is out of range")
        } catch (error: IllegalArgumentException) {
            return ForecastProjectionResult.InvalidInput("asOfDate plus horizon is out of range")
        }

    val selectedScope = selectedAccountIds.toSet()
    val eligibleAccounts =
        accounts
            .filter { account ->
                account.kind == AccountKind.ASSET &&
                    !account.archived &&
                    account.currencyCode == currencyCode &&
                    (selectedScope.isEmpty() || account.accountId in selectedScope)
            }.sortedWith(compareBy<ForecastAccountBalance> { it.accountId }.thenBy { it.balanceMinor })
    if (eligibleAccounts.isEmpty()) return ForecastProjectionResult.Empty

    val conflictingAccountIds =
        eligibleAccounts.groupBy { it.accountId }.values.filter { rows -> rows.distinct().size > 1 }
    if (conflictingAccountIds.isNotEmpty()) {
        return ForecastProjectionResult.InvalidInput(
            "conflicting duplicate account rows: ${conflictingAccountIds.first().first().accountId}",
        )
    }
    val includedAccounts = eligibleAccounts.distinctBy { it.accountId }
    val includedAccountIds = includedAccounts.map { account -> account.accountId }.toSet()
    var startingBalance = 0L
    for (account in includedAccounts) {
        startingBalance =
            forecastCheckedAdd(startingBalance, account.balanceMinor)
                ?: return ForecastProjectionResult.Overflow("starting balance overflows Long")
    }

    val deduplicatedItems = ArrayList<ForecastSourceItem>(sortedItems.size)
    var cursor = 0
    while (cursor < sortedItems.size) {
        var end = cursor + 1
        while (
            end < sortedItems.size &&
            sortedItems[end].date == sortedItems[cursor].date &&
            sortedItems[end].occurrenceKey == sortedItems[cursor].occurrenceKey
        ) {
            end += 1
        }
        for (index in cursor + 1 until end) {
            if (sortedItems[index] != sortedItems[cursor]) {
                return ForecastProjectionResult.InvalidInput(
                    "conflicting duplicate occurrence ${sortedItems[cursor].occurrenceKey} on ${sortedItems[cursor].date}",
                )
            }
        }
        deduplicatedItems.add(sortedItems[cursor])
        cursor = end
    }

    val includedItems = ArrayList<ForecastSourceItem>()
    val excludedItems = ArrayList<ForecastExcludedItem>()
    for (item in deduplicatedItems) {
        val reason = forecastExclusionReason(item, includedAccountIds, currencyCode, asOfDate, horizonEndDate)
        if (reason == null) {
            includedItems.add(item)
        } else {
            excludedItems.add(ForecastExcludedItem(item = item, reason = reason))
        }
    }

    val includedByDate = includedItems.groupBy { it.date }
    val points = ArrayList<ForecastSeriesPoint>(horizon.days + 1)
    var conservative = startingBalance
    var expected = startingBalance
    for (offset in 0..horizon.days) {
        val date =
            try {
                asOfDate.plus(offset, DateTimeUnit.DAY)
            } catch (error: DateTimeArithmeticException) {
                return ForecastProjectionResult.InvalidInput("asOfDate plus horizon is out of range")
            } catch (error: IllegalArgumentException) {
                return ForecastProjectionResult.InvalidInput("asOfDate plus horizon is out of range")
            }
        val dayItems = includedByDate[date].orEmpty()
        val keys = ArrayList<String>(dayItems.size)
        for (item in dayItems) {
            when (item.kind) {
                ForecastItemKind.FIXED_EXPENSE -> {
                    conservative =
                        forecastCheckedSubtract(conservative, item.amountMinor)
                            ?: return ForecastProjectionResult.Overflow(
                                "conservative line overflows on ${item.occurrenceKey}",
                                date = date,
                                occurrenceKey = item.occurrenceKey,
                            )
                    expected =
                        forecastCheckedSubtract(expected, item.amountMinor)
                            ?: return ForecastProjectionResult.Overflow(
                                "expected line overflows on ${item.occurrenceKey}",
                                date = date,
                                occurrenceKey = item.occurrenceKey,
                            )
                }
                ForecastItemKind.EXPECTED_INCOME ->
                    if (item.selectedForExpected) {
                        expected =
                            forecastCheckedAdd(expected, item.amountMinor)
                                ?: return ForecastProjectionResult.Overflow(
                                    "expected line overflows on ${item.occurrenceKey}",
                                    date = date,
                                    occurrenceKey = item.occurrenceKey,
                                )
                    }
                ForecastItemKind.EXPECTED_OTHER_EXPENSE ->
                    if (item.selectedForExpected) {
                        expected =
                            forecastCheckedSubtract(expected, item.amountMinor)
                                ?: return ForecastProjectionResult.Overflow(
                                    "expected line overflows on ${item.occurrenceKey}",
                                    date = date,
                                    occurrenceKey = item.occurrenceKey,
                                )
                    }
            }
            keys.add(item.occurrenceKey)
        }
        keys.sort()
        points.add(
            ForecastSeriesPoint(
                date = date,
                conservativeMinor = conservative,
                expectedMinor = expected,
                contributingKeys = keys.toList(),
                overflow = false,
            ),
        )
    }

    val lastPoint = points.last()
    return ForecastProjectionResult.Ready(
        currencyCode = currencyCode,
        startingBalanceMinor = startingBalance,
        horizonDays = horizon.days,
        asOfDate = asOfDate,
        calculatedAt = calculatedAt,
        includedAccountIds = includedAccountIds.sorted(),
        points = points,
        excludedItems = excludedItems,
        hasUpcomingItems = includedItems.isNotEmpty(),
        endConservativeMinor = lastPoint.conservativeMinor,
        endExpectedMinor = lastPoint.expectedMinor,
        includedItems = includedItems,
    )
}

/** Overload accepting a raw epoch-millisecond calculation timestamp (repo Instant-free caller). */
fun projectCashflowForecast(
    accounts: List<ForecastAccountBalance>,
    selectedAccountIds: Collection<String>,
    currencyCode: String,
    items: List<ForecastSourceItem>,
    asOfDate: LocalDate,
    horizon: ForecastHorizon,
    calculatedAtEpochMs: Long,
): ForecastProjectionResult =
    projectCashflowForecast(
        accounts = accounts,
        selectedAccountIds = selectedAccountIds,
        currencyCode = currencyCode,
        items = items,
        asOfDate = asOfDate,
        horizon = horizon,
        calculatedAt = Instant.fromEpochMilliseconds(calculatedAtEpochMs),
    )

/**
 * Stable total order over source items. The primary key is exactly (date, occurrenceKey);
 * the remaining fields make conflicting duplicate detection order-independent as well.
 */
private val FORECAST_SOURCE_ITEM_ORDER: Comparator<ForecastSourceItem> =
    compareBy<ForecastSourceItem> { it.date }
        .thenBy { it.occurrenceKey }
        .thenBy { it.kind.ordinal }
        .thenBy { it.status.ordinal }
        .thenBy { it.amountMinor }
        .thenBy { it.currencyCode }
        .thenBy { it.selectedForExpected }
        .thenBy { it.planId }
        .thenBy { it.accountId }
        .thenBy { it.label }
        .thenBy { it.linkedTransactionId ?: "" }

private fun forecastExclusionReason(
    item: ForecastSourceItem,
    includedAccountIds: Set<String>,
    currencyCode: String,
    asOfDate: LocalDate,
    horizonEndDate: LocalDate,
): ForecastExclusionReason? {
    if (item.accountId !in includedAccountIds) return ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE
    when (item.status) {
        ForecastItemStatus.LINKED_CONFIRMED -> return ForecastExclusionReason.ALREADY_LINKED_CONFIRMED
        ForecastItemStatus.CANCELLED -> return ForecastExclusionReason.CANCELLED
        ForecastItemStatus.SKIPPED -> return ForecastExclusionReason.SKIPPED
        ForecastItemStatus.INTERNAL_TRANSFER -> return ForecastExclusionReason.INTERNAL_TRANSFER_NET_ZERO
        ForecastItemStatus.OVERDUE_UNCONFIRMED -> return ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION
        ForecastItemStatus.OPEN -> Unit
    }
    if (item.currencyCode != currencyCode) return ForecastExclusionReason.DIFFERENT_CURRENCY
    if (item.date < asOfDate || item.date > horizonEndDate) return ForecastExclusionReason.OUTSIDE_HORIZON
    val isExpectedKind =
        item.kind == ForecastItemKind.EXPECTED_INCOME ||
            item.kind == ForecastItemKind.EXPECTED_OTHER_EXPENSE
    if (isExpectedKind && !item.selectedForExpected) return ForecastExclusionReason.NOT_SELECTED
    return null
}

/** Checked addition; null on overflow, never a wrap. */
internal fun forecastCheckedAdd(
    left: Long,
    right: Long,
): Long? {
    if (right > 0L && left > Long.MAX_VALUE - right) return null
    if (right < 0L && left < Long.MIN_VALUE - right) return null
    return left + right
}

/** Checked subtraction; null on overflow, never a wrap. */
internal fun forecastCheckedSubtract(
    left: Long,
    right: Long,
): Long? {
    if (right > 0L && left < Long.MIN_VALUE + right) return null
    if (right < 0L && left > Long.MAX_VALUE + right) return null
    return left - right
}
