package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import kotlin.coroutines.cancellation.CancellationException

/**
 * D-372 batches 3 and 4: the ONE effective-refund relation read of the product path, behind the
 * single SQL named query `selectEffectiveRefundLinks` (no DDL, schema stays v40).
 *
 * The query already deduplicates the four product owners of a link (manual refund receipt,
 * legacy import credit confirmation, D-372 C1 route confirmation, D-372 batch-4 route replacement)
 * by `(ledger, original, refund transaction)` and follows the single effective-predicate view on
 * the REFUND transaction, so a voided refund releases its capacity again. A route replacement
 * contributes only through its successful command chain (accepted receipt, accepted item result,
 * the revision appended under that same request and the same-transaction creation confirmation),
 * so a summary variant, a rolled-back attempt or a still-claimed request counts nothing. This
 * class is the single Kotlin validation point: a link must be a canonical `REFUND_RECEIPT`, carry
 * EXACTLY ONE positive arrival leg, and — when the manual receipt stored its own account/amount/
 * currency/precision — agree with that leg. Any anomaly is a typed rejection, never a silent
 * zero: capacity reads must fail closed, because reading an abnormal relation as "nothing
 * refunded" would over-refund.
 *
 * Every method is read-only. [linkedRefunds], [refundedTotal] and [remainingCapacity] answer one
 * original with the full relation; [hasEffectiveRefundLink] answers the same original's dependency
 * EXISTENCE from the same query definition bounded to one row (never a second relation, never a
 * silent "absent" on a read failure). `refundedTotal` validates every link's currency and
 * precision against the caller's currency, and rejects a sum that
 * overflows `Long`. Callers in other batches (C1 confirm, batch 4 correction and batch 5 undo)
 * share these exact semantics instead of re-deriving the relation.
 *
 * Construction mirrors the other stores: the public driver-free constructor serves a composition
 * root whose platform already configured the [LedgerDatabase] connection; the
 * `(database, driver)` constructor configures the JVM/test connection.
 */
class SqlDelightEffectiveRefunds(
    private val database: LedgerDatabase,
) {
    constructor(database: LedgerDatabase, driver: SqlDriver) : this(database) {
        configureSqliteConnection(driver)
    }

    /** The effective links of one original transaction, or a typed rejection. */
    fun linkedRefunds(
        ledgerId: LedgerId,
        originalTransactionId: TransactionId,
    ): EffectiveRefundLinksResult =
        when (val ledger = readLinks(ledgerId, originalTransactionId.value)) {
            is EffectiveRefundLedgerLinksResult.Rejected ->
                EffectiveRefundLinksResult.Rejected(ledger.code)
            is EffectiveRefundLedgerLinksResult.Loaded -> {
                if (ledger.malformedOriginals.contains(originalTransactionId)) {
                    EffectiveRefundLinksResult.Rejected(EffectiveRefundFailureCode.MALFORMED_LINK)
                } else {
                    EffectiveRefundLinksResult.Links(
                        ledger.linksByOriginal[originalTransactionId].orEmpty(),
                    )
                }
            }
        }

    /**
     * Bounded dependency EXISTENCE read for the READ-ONLY preview's transfer guard: does this
     * original back ANY effective relation row? It uses the SAME single query definition as
     * [linkedRefunds], only bounded to one materialized row (`LIMIT 1`), so it can never become a
     * second refund relation. A well-formed link and a malformed one both answer [Present]: the
     * preview must hide the entry for either, and the row-level distinction is not needed (nor
     * provable without materializing the group). A read failure answers [Rejected] — never
     * [Absent], because "could not read" must not release the transfer. The write gate deliberately
     * keeps the full [linkedRefunds] validation so its malformed-link diagnostic stays exact.
     */
    fun hasEffectiveRefundLink(
        ledgerId: LedgerId,
        originalTransactionId: TransactionId,
    ): EffectiveRefundPresenceResult =
        try {
            val rows =
                database.ledgerQueries
                    .selectEffectiveRefundLinks(
                        ledgerId.value,
                        originalTransactionId.value,
                        EFFECTIVE_REFUND_EXISTENCE_ROWS,
                    ) { _, _, _, _, _, _, _, _, _, _, _, _, _, _ ->
                        Unit
                    }.executeAsList()
            if (rows.isEmpty()) {
                EffectiveRefundPresenceResult.Absent
            } else {
                EffectiveRefundPresenceResult.Present
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            EffectiveRefundPresenceResult.Rejected(EffectiveRefundFailureCode.UNAVAILABLE)
        }

    /**
     * The proven refunded total of one original transaction in [currency]: the sum of its
     * effective, well-formed linked refund arrival legs. A currency or precision disagreement, a
     * malformed link or a sum overflow is a typed rejection — it never falls back to zero.
     */
    fun refundedTotal(
        ledgerId: LedgerId,
        originalTransactionId: TransactionId,
        currency: CurrencyUnit,
    ): EffectiveRefundTotalResult =
        when (val ledger = readLinks(ledgerId, originalTransactionId.value)) {
            is EffectiveRefundLedgerLinksResult.Rejected ->
                EffectiveRefundTotalResult.Rejected(ledger.code)
            is EffectiveRefundLedgerLinksResult.Loaded -> {
                if (ledger.malformedOriginals.contains(originalTransactionId)) {
                    EffectiveRefundTotalResult.Rejected(EffectiveRefundFailureCode.MALFORMED_LINK)
                } else {
                    totalOf(
                        ledger.linksByOriginal[originalTransactionId].orEmpty(),
                        currency,
                    )
                }
            }
        }

    /**
     * The remaining refundable capacity of one original: [structuralCap] minus the proven
     * refunded total. A total greater than the cap is [EffectiveRefundCapacityResult.Exceeded]
     * (the allocation is refused in full, never partially), and every relation failure keeps the
     * caller on the typed rejection path.
     */
    fun remainingCapacity(
        ledgerId: LedgerId,
        originalTransactionId: TransactionId,
        structuralCap: Money,
    ): EffectiveRefundCapacityResult {
        if (structuralCap.minorUnits < 0L) {
            return EffectiveRefundCapacityResult.Rejected(EffectiveRefundFailureCode.MALFORMED_LINK)
        }
        return when (val total = refundedTotal(ledgerId, originalTransactionId, structuralCap.currency)) {
            is EffectiveRefundTotalResult.Rejected ->
                EffectiveRefundCapacityResult.Rejected(total.code)
            is EffectiveRefundTotalResult.Total ->
                if (total.refundedMinorUnits > structuralCap.minorUnits) {
                    EffectiveRefundCapacityResult.Exceeded(
                        Money.ofMinor(
                            total.refundedMinorUnits - structuralCap.minorUnits,
                            structuralCap.currency,
                        ),
                    )
                } else {
                    EffectiveRefundCapacityResult.Available(
                        Money.ofMinor(
                            structuralCap.minorUnits - total.refundedMinorUnits,
                            structuralCap.currency,
                        ),
                    )
                }
        }
    }

    /**
     * Ledger-wide form used by the bounded manual-candidate scan: one relation read per page
     * serves every structural candidate, so the scan stays N+1-free. A malformed original is
     * reported separately so the caller can drop it (fail closed) without failing the page.
     */
    internal fun linkedRefundsForLedger(ledgerId: LedgerId): EffectiveRefundLedgerLinksResult = readLinks(ledgerId, null)

    /**
     * One bounded read of the same query; `originalId` narrows all four union arms before the
     * dedupe (known-original point read), while `null` keeps the ledger-wide page read.
     */
    private fun readLinks(
        ledgerId: LedgerId,
        originalId: String?,
    ): EffectiveRefundLedgerLinksResult =
        try {
            val byOriginal = linkedMapOf<TransactionId, MutableList<EffectiveRefundLink>>()
            val malformed = linkedSetOf<TransactionId>()
            val groups = linkedMapOf<Pair<TransactionId, TransactionId>, MutableList<EffectiveRefundRow>>()
            database.ledgerQueries
                .selectEffectiveRefundLinks(ledgerId.value, originalId, EFFECTIVE_REFUND_UNBOUNDED_ROWS) {
                    _,
                    originalTransactionId,
                    refundTransactionId,
                    sourceKind,
                    canonicalKind,
                    postingId,
                    accountId,
                    amountMinor,
                    currencyCode,
                    currencyPrecision,
                    expectedDestinationAccountId,
                    expectedAmountMinor,
                    expectedCurrencyCode,
                    expectedCurrencyPrecision,
                    ->
                    val original = TransactionId(originalTransactionId)
                    val refund = TransactionId(refundTransactionId)
                    groups.getOrPut(original to refund) { mutableListOf() }.add(
                        EffectiveRefundRow(
                            originalTransactionId = original,
                            refundTransactionId = refund,
                            sourceKind = sourceKind,
                            canonicalKind = canonicalKind,
                            postingId = postingId,
                            accountId = accountId,
                            amountMinor = amountMinor,
                            currencyCode = currencyCode,
                            currencyPrecision = currencyPrecision,
                            expectedDestinationAccountId = expectedDestinationAccountId,
                            expectedAmountMinor = expectedAmountMinor,
                            expectedCurrencyCode = expectedCurrencyCode,
                            expectedCurrencyPrecision = expectedCurrencyPrecision,
                        ),
                    )
                }.executeAsList()

            for ((key, rows) in groups) {
                val original = key.first
                val link = parseLink(rows)
                if (link == null) {
                    malformed.add(original)
                } else {
                    byOriginal.getOrPut(original) { mutableListOf() }.add(link)
                }
            }
            EffectiveRefundLedgerLinksResult.Loaded(
                linksByOriginal = byOriginal.mapValues { (_, links) -> links.toList() },
                malformedOriginals = malformed,
            )
        } catch (failure: Exception) {
            EffectiveRefundLedgerLinksResult.Rejected(EffectiveRefundFailureCode.UNAVAILABLE)
        }

    /** Sum of the links in [currency] for the candidate scan; null means "not provable". */
    internal fun refundedMinorUnitsOrNull(
        links: List<EffectiveRefundLink>,
        currency: CurrencyUnit,
    ): Long? =
        when (val result = totalOf(links, currency)) {
            is EffectiveRefundTotalResult.Total -> result.refundedMinorUnits
            is EffectiveRefundTotalResult.Rejected -> null
        }

    private fun totalOf(
        links: List<EffectiveRefundLink>,
        currency: CurrencyUnit,
    ): EffectiveRefundTotalResult {
        var total = 0L
        for (link in links) {
            if (link.amount.currency.code != currency.code) {
                return EffectiveRefundTotalResult.Rejected(EffectiveRefundFailureCode.CURRENCY_MISMATCH)
            }
            if (link.amount.currency.precision != currency.precision) {
                return EffectiveRefundTotalResult.Rejected(EffectiveRefundFailureCode.PRECISION_MISMATCH)
            }
            val amount = link.amount.minorUnits
            if (amount <= 0L) {
                return EffectiveRefundTotalResult.Rejected(EffectiveRefundFailureCode.MALFORMED_LINK)
            }
            if (amount > Long.MAX_VALUE - total) {
                return EffectiveRefundTotalResult.Rejected(EffectiveRefundFailureCode.AMOUNT_OVERFLOW)
            }
            total += amount
        }
        return EffectiveRefundTotalResult.Total(currency, total)
    }

    /**
     * One deduplicated link: the canonical kind and the unique positive leg must agree, and a
     * manual receipt's stored fields must match the leg exactly. A null result is malformed.
     */
    private fun parseLink(rows: List<EffectiveRefundRow>): EffectiveRefundLink? {
        val first = rows.firstOrNull() ?: return null
        if (first.canonicalKind != REFUND_RECEIPT_CANONICAL_KIND) return null
        val source = first.sourceKind?.let { EffectiveRefundSource.fromStorage(it) } ?: return null
        val legs = rows.filter { it.postingId != null }
        if (legs.size != 1) return null
        val leg = legs.single()
        val postingId = leg.postingId ?: return null
        val accountId = leg.accountId ?: return null
        val amountMinor = leg.amountMinor ?: return null
        val currencyCode = leg.currencyCode ?: return null
        val currencyPrecision = leg.currencyPrecision ?: return null
        if (amountMinor <= 0L || currencyPrecision !in 0L..18L) return null
        val currency =
            try {
                CurrencyUnit(currencyCode, currencyPrecision.toInt())
            } catch (failure: IllegalArgumentException) {
                return null
            }
        // Only the manual receipt stores its own expectation; the other two derive the arrival
        // leg from the confirmed formal transaction. A partial expectation is malformed.
        val expected = first.expectedDestinationAccountId
        val expectedAmount = first.expectedAmountMinor
        val expectedCurrency = first.expectedCurrencyCode
        val expectedPrecision = first.expectedCurrencyPrecision
        val hasAnyExpectation =
            expected != null || expectedAmount != null || expectedCurrency != null || expectedPrecision != null
        if (hasAnyExpectation) {
            if (expected == null || expectedAmount == null || expectedCurrency == null || expectedPrecision == null) {
                return null
            }
            if (expected != accountId) return null
            if (expectedAmount != amountMinor) return null
            if (expectedCurrency != currencyCode) return null
            if (expectedPrecision != currencyPrecision) return null
        }
        return EffectiveRefundLink(
            originalTransactionId = first.originalTransactionId,
            refundTransactionId = first.refundTransactionId,
            source = source,
            destinationPostingId = PostingId(postingId),
            destinationAccountId = AccountId(accountId),
            amount = Money.ofMinor(amountMinor, currency),
        )
    }

    private companion object {
        const val REFUND_RECEIPT_CANONICAL_KIND = "REFUND_RECEIPT"

        /** SQLite: a negative LIMIT means "no upper bound", so full-relation readers are unchanged. */
        const val EFFECTIVE_REFUND_UNBOUNDED_ROWS = -1L

        /** The dependency probe materializes at most one relation row. */
        const val EFFECTIVE_REFUND_EXISTENCE_ROWS = 1L
    }
}

/** The product owner that wrote one effective refund link. */
enum class EffectiveRefundSource(
    val storageValue: String,
) {
    MANUAL_RECEIPT("manual_receipt"),
    CREDIT_CONFIRMATION("credit_confirmation"),
    ROUTE_CONFIRMATION("route_confirmation"),
    ROUTE_REPLACEMENT("route_replacement"),
    ;

    companion object {
        fun fromStorage(value: String): EffectiveRefundSource? = entries.firstOrNull { it.storageValue == value }
    }
}

/** One validated effective refund link: the refund transaction and its exact arrival leg. */
data class EffectiveRefundLink(
    val originalTransactionId: TransactionId,
    val refundTransactionId: TransactionId,
    val source: EffectiveRefundSource,
    val destinationPostingId: PostingId,
    val destinationAccountId: AccountId,
    val amount: Money,
)

/** Why the effective-refund relation could not be proven. */
enum class EffectiveRefundFailureCode {
    /** The link is effective but not a canonical REFUND_RECEIPT, has no unique positive leg, or
     *  the manual receipt stored fields that disagree with that leg. */
    MALFORMED_LINK,

    /** A linked refund's arrival leg is in another currency than the read requests. */
    CURRENCY_MISMATCH,

    /** A linked refund's arrival leg has another precision than the read requests. */
    PRECISION_MISMATCH,

    /** The refunded total overflows `Long` (the allocation can never be proven). */
    AMOUNT_OVERFLOW,

    /** The proven refunded total exceeds the structural cap. */
    CAPACITY_EXCEEDED,

    /** The relation read itself failed; never rendered as "no refunds". */
    UNAVAILABLE,
}

sealed interface EffectiveRefundLinksResult {
    data class Links(
        val links: List<EffectiveRefundLink>,
    ) : EffectiveRefundLinksResult

    data class Rejected(
        val code: EffectiveRefundFailureCode,
    ) : EffectiveRefundLinksResult
}

/**
 * Bounded dependency presence of one original's effective refund relation. [Present] folds both a
 * well-formed and a malformed link: either one forbids converting the original into a transfer, and
 * a malformed relation must never be read as "nothing linked". [Rejected] is a relation read
 * failure and is equally fail-closed (never treated as [Absent]).
 */
sealed interface EffectiveRefundPresenceResult {
    data object Present : EffectiveRefundPresenceResult

    data object Absent : EffectiveRefundPresenceResult

    data class Rejected(
        val code: EffectiveRefundFailureCode,
    ) : EffectiveRefundPresenceResult
}

sealed interface EffectiveRefundTotalResult {
    data class Total(
        val currency: CurrencyUnit,
        val refundedMinorUnits: Long,
    ) : EffectiveRefundTotalResult

    data class Rejected(
        val code: EffectiveRefundFailureCode,
    ) : EffectiveRefundTotalResult
}

sealed interface EffectiveRefundCapacityResult {
    data class Available(
        val remaining: Money,
    ) : EffectiveRefundCapacityResult

    data class Exceeded(
        val overage: Money,
    ) : EffectiveRefundCapacityResult

    data class Rejected(
        val code: EffectiveRefundFailureCode,
    ) : EffectiveRefundCapacityResult
}

internal sealed interface EffectiveRefundLedgerLinksResult {
    data class Loaded(
        val linksByOriginal: Map<TransactionId, List<EffectiveRefundLink>>,
        val malformedOriginals: Set<TransactionId>,
    ) : EffectiveRefundLedgerLinksResult

    data class Rejected(
        val code: EffectiveRefundFailureCode,
    ) : EffectiveRefundLedgerLinksResult
}

private data class EffectiveRefundRow(
    val originalTransactionId: TransactionId,
    val refundTransactionId: TransactionId,
    val sourceKind: String?,
    val canonicalKind: String?,
    val postingId: String?,
    val accountId: String?,
    val amountMinor: Long?,
    val currencyCode: String?,
    val currencyPrecision: Long?,
    val expectedDestinationAccountId: String?,
    val expectedAmountMinor: Long?,
    val expectedCurrencyCode: String?,
    val expectedCurrencyPrecision: Long?,
)
