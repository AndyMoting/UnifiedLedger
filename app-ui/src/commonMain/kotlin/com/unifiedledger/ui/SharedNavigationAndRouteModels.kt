package com.unifiedledger.ui

import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.LocalDate

/**
 * P8-06 batch 3 (D-362 1; spec sections 3.7/3.9/3.10.4): the typed condition one report drilldown
 * page is read for.
 *
 * [Period] is the report region's own resolved window (「本期全部明细」); [Category] adds one
 * category subtree predicate (a level-1 「全部明细」 entry or a level-2 row's own entry) — the
 * window is the same, the application's drilldown predicate adds the optional category EXISTS.
 * [Day] is one calendar cell's own half-open window (P8-06 batch 4, D-362 1): the window comes from
 * the day's `P806CalendarDaySnapshot` unchanged, so the UI never recomputes a reporting-zone day
 * boundary. No unreachable value is declared. Every `when` over this type is exhaustive and
 * carries no `else`.
 */
sealed interface ReportDrilldownTarget {
    /** The period window the report slot resolved (the shared, frozen report geometry). */
    val window: P806Window

    /** 「本期全部明细」: the whole period window, no category predicate. */
    data class Period(
        override val window: P806Window,
    ) : ReportDrilldownTarget

    /** One category subtree of that window (a level-1 全部明细 or a level-2 自身明细 entry). */
    data class Category(
        override val window: P806Window,
        val categoryId: CategoryId,
        val categoryName: String,
    ) : ReportDrilldownTarget

    /**
     * One calendar day (P8-06 batch 4, D-362 1): the day's own window, no category predicate.
     * [date] is the displayed day and header label; the predicate is [window] alone.
     */
    data class Day(
        override val window: P806Window,
        val date: LocalDate,
    ) : ReportDrilldownTarget
}

/**
 * P8-06 typed returnTo 批 1 (D-360 Q1/D-361), 批 2 and P8-06 batch 3 (D-362 1): the typed return
 * target of a transaction detail. The frozen domain is four values:
 * - `null` = the HOME entry — the return target is the detail's own overview (today's behavior,
 *   byte-identical);
 * - [AccountsFlow] = the account-flow entry — the return target is the carried account-flow surface;
 * - [Search] = the search-result entry — the return target is the carried search-result surface;
 * - [ReportDrilldown] = the report drilldown entry — the return target is the carried report-drilldown
 *   surface.
 *
 * There is deliberately NO `Overview(...)` variant: HOME has exactly one encoding, `null`.
 *
 * The legacy reducer states these variants used to carry were removed with the Wave 1A cleanup;
 * the surviving presentation gates only distinguish the variant itself, so the variants are pure
 * markers here.
 */
sealed interface TransactionDetailReturnTo {
    /** Return to the account-flow surface. */
    data object AccountsFlow : TransactionDetailReturnTo

    /** Return to the search-result surface. */
    data object Search : TransactionDetailReturnTo

    /** Return to the report-drilldown surface. */
    data object ReportDrilldown : TransactionDetailReturnTo
}

/**
 * P7-05 (V-19; D-173): the outcome of a manual re-check of a lost correction/void/restore commit.
 * [NONE] means no check has resolved yet (a check may be in flight, and the surface is
 * re-checkable); [ABSENT] and [UNAVAILABLE] mean the read-only resolve found no row / could not
 * read, so the surface keeps its submitting marker, stays unknown and remains re-checkable. A
 * determinate hit never stores a marker: it lands as the existing result event and leaves the
 * surface.
 */
enum class P705CommitCheckOutcome {
    NONE,
    ABSENT,
    UNAVAILABLE,
}

// ---------------------------------------------------------------------------------------------
// D-372 batch 4 (recovery §14-15): route-replacement support types. Pure values only — the host
// performs every IO read, so the request id, the preview and the candidate pages all arrive as
// values.
// ---------------------------------------------------------------------------------------------

/**
 * D-372 batch 4: the transfer target options the route-replacement surface may offer. [Loaded] is
 * the current projection of the owned/real/active ASSET accounts (the manual transfer entry's own
 * projection), read in the same operation lease as the preview. The surface filters it down to the
 * SAME currency and excludes the fixed (observed) account; an empty [Loaded] list honestly means
 * "no eligible other account right now", while [Unavailable] means the read did not happen or could
 * not be trusted and MUST NOT be presented as an empty list.
 */
sealed interface RouteReplacementTargetOptions {
    data class Loaded(
        val accounts: List<PaymentAccountOption>,
    ) : RouteReplacementTargetOptions

    /**
     * The transfer surface has opened and the account projection is being read: the picker is
     * LOADING, not failed. A failed read is [Unavailable]; an empty [Loaded] list is a successful
     * answer with no eligible account. The initial HOME detail never reads this projection.
     */
    data object NotLoaded : RouteReplacementTargetOptions

    /** The read ran and could not produce a trustworthy projection; the surface says so. */
    data object Unavailable : RouteReplacementTargetOptions
}

/**
 * D-372 batch 4: the user's choice of the MISSING side of the replacement. The fixed side always
 * comes from the preview and is never a field here, so no draft can contradict the observed leg.
 * No ids are minted by a draft; the request is built by the host at explicit confirm time.
 */
sealed interface RouteReplacementTargetDraft {
    data object None : RouteReplacementTargetDraft

    /** The transfer shape's other endpoint (the observed leg is fixed by the preview). */
    data class Transfer(
        val destinationAccountId: AccountId,
    ) : RouteReplacementTargetDraft

    /** The linked-refund shape's original expense (the arrival leg is fixed by the preview). */
    data class LinkedRefund(
        val originalTransactionId: TransactionId,
    ) : RouteReplacementTargetDraft
}

/**
 * D-372 batch 4: the accumulated bounded page of the manual-refund candidate read behind a linked
 * refund. The read is the existing offset-paged, MIXED-currency projection (page size 50, one-row
 * lookahead for `hasMore`), so:
 * - [rows] are the RAW read rows; the same-currency / remaining-capacity filter is a display rule
 *   applied at render time against the fixed arrival leg, never a second SQL read and never an
 *   unbounded read;
 * - [pageOffset] is the RAW rows already consumed (= the next read's `pageOffset`), NOT the number
 *   of displayed rows: a filtered page can display zero rows while still making progress;
 * - [hasMore] is the read's own lookahead answer, so "加载更多" stays available until it is false;
 * - [unavailable] keeps the already-loaded [rows] visible beside a retryable failure and is NEVER
 *   rendered as an empty page.
 */
data class RouteReplacementRefundCandidatePage(
    val rows: List<ManualRefundCandidate> = emptyList(),
    val pageOffset: Int = 0,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val unavailable: Boolean = false,
)

/**
 * D-372 batch 4: the route-replacement surface's stable notice. Every variant carries a UI-safe
 * literal or an opaque id — never SQL text, an exception message, an account/merchant name or any
 * personal data.
 */
sealed interface RouteReplacementNotice {
    /**
     * A typed rejection with zero writes; `code` is the diagnostic code, `detailCode` an optional
     * shared-owner code (both are frozen, UI-safe literals).
     */
    data class Rejected(
        val code: String,
        val detailCode: String?,
    ) : RouteReplacementNotice

    /**
     * A typed STALE rejection: the observed snapshot lost the race. Re-read the preview, then
     * explicitly confirm again; the old request is never reused.
     */
    data class Stale(
        val code: String,
    ) : RouteReplacementNotice

    /** The request id was consumed by a DIFFERENT frozen request: a stable, terminal conflict. */
    data class RequestIdentityConflict(
        val requestId: ImportRequestId,
    ) : RouteReplacementNotice

    /**
     * The commit landed but the success re-read failed: the surface keeps the request and the
     * receipt, disables a second commit, and shows this read-only check state.
     */
    data object ReadbackFailed : RouteReplacementNotice

    /** The explicit preview re-read no longer proves an approved replacement is offered. */
    data object PreviewUnavailable : RouteReplacementNotice

    /**
     * The ledger generation captured at the explicit confirm was no longer the active one: nothing
     * was submitted (no request was ever sent), the stale preview must be re-read and re-confirmed.
     */
    data object GraphChanged : RouteReplacementNotice

    /**
     * A typed, PROVEN no-write outcome: the runtime refused the lease before the command ran, so
     * nothing was sent and the outcome is NOT unknown. The surface exits its submitting marker,
     * releases the frozen request and permits a new explicit confirmation.
     */
    data object NotSent : RouteReplacementNotice
}

/**
 * D-372 batch 4: the outcome of a manual lost-commit re-check. Mirrors [P705CommitCheckOutcome]
 * (NONE = not resolved yet / a check may be in flight; ABSENT and UNAVAILABLE stay unknown and
 * re-checkable) but is its OWN enumeration, so the route-replacement surface never borrows the
 * P7-05 result family and its single-flight marker stays independent.
 */
enum class RouteReplacementCheckOutcome {
    NONE,
    ABSENT,
    UNAVAILABLE,
}
