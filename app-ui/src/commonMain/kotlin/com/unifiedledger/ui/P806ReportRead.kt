package com.unifiedledger.ui

import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.P806CurrencyView
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806ReportView
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.time.Instant

/*
 * P8-06 batch b (D-343 sections 3.1/3.5/3.7): the analysis-page report region's read glue.
 *
 * One report read is one P806 report snapshot (the composite typed read: period amounts, counts,
 * the currency axis, the detail head) under ONE acquire-first lease. The capture binds the request
 * identity (token, ledger, period definition, and the payload context derived at issue time — the
 * ordered currency axis plus each currency's row) to the acquire-time generation
 * and to the QUERY INSTANCE's construction catalog version — never to the catalog's current value —
 * plus the application read instant the surface shows as its as-of. The landing decision compares
 * that capture with the active generation and the catalog's current version (comparison only) and
 * requires the request to still be the slot's ACTIVE request with the same current payload
 * context; the payload itself must belong to one snapshot.
 *
 * Nothing here labels a read as a database commit time, and nothing here performs Shanghai time
 * arithmetic: the period geometry belongs to the application layer.
 */

/**
 * The identity of one report request (D-343 section 3.7; D-362 section 4: request identity).
 *
 * [token] is the host's monotonic request token; [period] is the requested period definition
 * (kind plus its explicit anchor, or the custom dates). The parsed window is NOT part of the
 * identity: it is resolved by the application layer from the period and the ledger span, and a
 * stale resolution never outlives the request it was read for.
 *
 * [currencyAxis] and [currencyPayloads] are the payload context the slot HELD when the request was
 * issued (the applied payload's ordered currency axis and each currency's row; empty for a first
 * read). They are derived from the slot's current payload at issue and compared at landing with the
 * context derived from the slot's current payload then — never with the new snapshot's own axis, so
 * a legal first read, an empty success or an authoritative re-read may land a different axis and
 * payload. [currencyPayloads] is keyed by currency, so a pure AXIS reorder leaves every per-currency
 * row unchanged and the two dimensions are compared separately. The exact amounts are compared only
 * in memory and never travel to a log or a store.
 */
data class P806ReportRequestIdentity(
    val token: Long,
    val ledgerId: LedgerId,
    val period: P806Period,
    val currencyAxis: List<CurrencyUnit> = emptyList(),
    val currencyPayloads: Map<CurrencyUnit, P806CurrencyView> = emptyMap(),
)

/** The ordered currency axis of [this] payload; the empty axis when nothing has landed. */
internal fun P806ReportView?.p806CurrencyAxis(): List<CurrencyUnit> = this?.currencies?.map { row -> row.currency }.orEmpty()

/** The per-currency payload rows of [this] payload, keyed by currency. */
internal fun P806ReportView?.p806CurrencyPayloads(): Map<CurrencyUnit, P806CurrencyView> = this?.currencies?.associateBy { row -> row.currency }.orEmpty()

/**
 * The identity of the read for [slot]'s already-accepted request: the token, the ledger, the
 * requested period and the payload context the slot holds NOW (its applied axis and per-currency
 * rows). A fresh slot issues the empty context; a legal first read or re-read therefore compares
 * only the context the user was actually looking at when the request was issued.
 */
internal fun p806ReportRequestIdentity(
    token: Long,
    ledgerId: LedgerId,
    slot: P806ReportRegionState,
): P806ReportRequestIdentity =
    P806ReportRequestIdentity(
        token = token,
        ledgerId = ledgerId,
        period = slot.period,
        currencyAxis = slot.landed.p806CurrencyAxis(),
        currencyPayloads = slot.landed.p806CurrencyPayloads(),
    )

/**
 * One completed report read: the request, the lease generation it ran under, the catalog version
 * its query instance was constructed with, and the application read instant of THIS call
 * ([asOf], `null` when the clock was unusable — such a read is the typed `Unavailable`).
 */
data class P806ReportReadCapture(
    val request: P806ReportRequestIdentity,
    val generation: Generation,
    val catalogVersion: Long,
    val asOf: Instant?,
)

/** What one report read produced (D-343 section 3.7: typed states, never a fake zero). */
sealed interface P806ReportRead {
    /** The request this read was issued for; the landing decision matches it first. */
    val request: P806ReportRequestIdentity

    /** The read ran under a lease and produced a typed snapshot result. */
    data class Landed(
        val capture: P806ReportReadCapture,
        val result: P806SnapshotResult<P806ReportView>,
    ) : P806ReportRead {
        override val request: P806ReportRequestIdentity get() = capture.request
    }

    /** The runtime refused the lease (not Ready): nothing ran, so no generation is claimed. */
    data class Refused(
        override val request: P806ReportRequestIdentity,
    ) : P806ReportRead

    /** This graph wires no P806 report query; the lease WAS acquired, so the generation is real. */
    data class Unwired(
        override val request: P806ReportRequestIdentity,
        val generation: Generation,
    ) : P806ReportRead
}

/**
 * The landing verdict of one report read (D-343 section 3.7).
 *
 * [STALE_REQUEST] covers a read that is no longer the slot's ACTIVE request, a superseded token, a
 * different requested period and another ledger: such a landing changes nothing, so a newer request
 * keeps its own loading state. [STALE_CONTEXT] is the same whole-block drop for the payload
 * context: with the same token, ledger and period, a changed ordered currency axis or a changed
 * per-currency row still rejects the read whole, without touching the slot or its
 * loading. [STALE_GENERATION] and [CATALOG_ADVANCED] end ONLY the matching
 * request's loading (the last success stays visible, labelled as old context) and leave the retry to
 * the user. [PAYLOAD_REJECTED] is a matching active request whose success payload does not belong to
 * one snapshot (another ledger, or a duplicated currency axis): the payload is dropped whole and the
 * request ends as a typed invalid state.
 */
internal enum class P806ReportLandingDecision {
    ACCEPTED,
    STALE_REQUEST,
    STALE_CONTEXT,
    STALE_GENERATION,
    CATALOG_ADVANCED,
    PAYLOAD_REJECTED,
}

/**
 * The lease seam the report reads run under: the production adapter
 * [LeaseScopeReportReadSeam] delegates to the owner's acquire-first path, so a graph swap between
 * "find the facade" and "acquire the lease" cannot pair an old facade with a new generation.
 */
internal interface P806ReportLeaseSeam {
    fun <T> leasedReportRead(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T>
}

/** The production seam: every report read runs through the owner's acquire-first order. */
internal class LeaseScopeReportReadSeam(
    private val scope: LedgerLeaseScope,
) : P806ReportLeaseSeam {
    override fun <T> leasedReportRead(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> = scope.leasedReportRead(block)
}

/**
 * The host-owned request-token sequence of the report reads. It lives with the composition rather
 * than with the page state, so a refreshed overview (which seeds a fresh slot) still hands out
 * tokens NEWER than any read the previous slot issued — an old read can never match the new slot.
 * Called from the main thread only.
 */
internal class P806ReportRequestSequence {
    private var last = 0L

    /** The next monotonic token (never reused, never decreasing). */
    fun next(): Long {
        last += 1
        return last
    }
}

/**
 * Reads one report period: acquire the lease, resolve THAT graph's facade, capture the query
 * instance's catalog version and this call's read instant, and run the one snapshot read.
 *
 * A null query is the honest `Unwired`; a refused lease is `Refused`; a clock that cannot answer is
 * the typed `Unavailable` with no read at all. A read-port throw is already mapped to a typed
 * failure by the application use case, so a `Failed` here is a landed, displayed result.
 */
internal fun readP806Report(
    seam: P806ReportLeaseSeam,
    request: P806ReportRequestIdentity,
    clock: LedgerClock,
): P806ReportRead {
    val outcome =
        seam.leasedReportRead { facade, generation ->
            val query = facade.p806ReportQuery
            if (query == null) {
                P806ReportRead.Unwired(request, generation)
            } else {
                val asOf =
                    try {
                        clock.now()
                    } catch (clockFailure: Exception) {
                        null
                    }
                val result =
                    if (asOf == null) {
                        P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
                    } else {
                        query.query(request.period)
                    }
                P806ReportRead.Landed(P806ReportReadCapture(request, generation, query.catalogVersion, asOf), result)
            }
        }
    return when (outcome) {
        LeaseOutcome.NotReady -> P806ReportRead.Refused(request)
        is LeaseOutcome.Completed -> outcome.value
    }
}

/**
 * Whether one success payload belongs to the request's ledger and to ONE snapshot (D-343 section
 * 3.7: the ordered currency axis and the per-currency payloads bind the same snapshot).
 *
 * The axis must be free of duplicates: one currency listed twice would mean two payloads claiming
 * one axis slot, and the surface must not guess which one is the snapshot's. A currency that the
 * previous payload did not carry is NOT a mismatch — the new snapshot's axis is its own truth.
 */
internal fun p806ReportPayloadAccepts(
    view: P806ReportView,
    request: P806ReportRequestIdentity,
): Boolean {
    if (view.ledgerId != request.ledgerId) return false
    val axis = view.currencies.map { row -> row.currency }
    return axis.size == axis.distinct().size
}
