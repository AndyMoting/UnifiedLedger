package com.unifiedledger.data

import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualRefundCandidatesReadPort
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

/**
 * P8-03 i2a bounded candidate read adapter (spec sections 2.3/2.4/5), reworked by D-372 batch 3.
 *
 * The structural candidate SQL (`selectManualRefundExpenseCandidates`) keeps the six structural
 * conditions and the display projection, but NO capacity subquery: the refund relation has exactly
 * one definition in `selectEffectiveRefundLinks`, read through [SqlDelightEffectiveRefunds]. The
 * adapter therefore scans the structural page in fixed-size batches inside ONE
 * `transactionWithResult(noEnclosing = true)` snapshot, applies the same Kotlin capacity API to
 * every batch, and only then applies its LOGICAL page (offset/limit) over the qualified rows. A
 * malformed or otherwise unprovable relation drops its candidate (fail closed) instead of reading
 * it as zero refunds, and a failed relation read is [ManualRefundCandidatesResult.Unavailable],
 * never `Loaded(emptyList())` (V-13).
 *
 * Shortcoming, documented at its call site: the SQL LIMIT/OFFSET is applied to the structural
 * page, so a deep logical offset scans the structural rows before it in [CANDIDATE_SCAN_BATCH_SIZE]
 * batches. The page size and offset still count only QUALIFIED rows; the scan stops as soon as one
 * lookahead row beyond `offset + pageSize` is qualified. Refund links are read once per page, so
 * this is bounded scan, not N+1.
 *
 * Read-only: no row is written and no balance, version or reconciliation state is changed.
 */
class SqlDelightManualRefundCandidatesReadAdapter(
    private val database: LedgerDatabase,
) : ManualRefundCandidatesReadPort {
    private val effectiveRefunds: SqlDelightEffectiveRefunds = SqlDelightEffectiveRefunds(database)

    override fun readPage(
        ledgerId: LedgerId,
        pageSize: Int,
        pageOffset: Int,
    ): ManualRefundCandidatesResult {
        // Programming errors, not user input: the entry surface never passes these values.
        require(pageSize > 0) { "manual refund candidate page size must be positive" }
        require(pageOffset >= 0) { "manual refund candidate page offset must not be negative" }
        return try {
            database.transactionWithResult(noEnclosing = true) {
                val links =
                    when (val relation = effectiveRefunds.linkedRefundsForLedger(ledgerId)) {
                        is EffectiveRefundLedgerLinksResult.Rejected ->
                            return@transactionWithResult ManualRefundCandidatesResult.Unavailable
                        is EffectiveRefundLedgerLinksResult.Loaded -> relation
                    }
                val wanted = pageOffset.toLong() + pageSize.toLong() + 1L
                val qualified = mutableListOf<ManualRefundCandidate>()
                var structuralOffset = 0L
                while (qualified.size.toLong() < wanted) {
                    val rows =
                        database.ledgerQueries
                            .selectManualRefundExpenseCandidates(
                                ledger_id = ledgerId.value,
                                page_size = CANDIDATE_SCAN_BATCH_SIZE,
                                page_offset = structuralOffset,
                            ) {
                                transactionId,
                                occurredAt,
                                categoryId,
                                structuralCapMinor,
                                currencyCode,
                                currencyPrecision,
                                categoryName,
                                ->
                                CandidateScanRow(
                                    transactionId = TransactionId(transactionId),
                                    occurredAt = Instant.parse(occurredAt),
                                    categoryId = CategoryId(categoryId),
                                    structuralCapMinor = structuralCapMinor,
                                    currency = CurrencyUnit(currencyCode, currencyPrecision.toInt()),
                                    categoryName = categoryName,
                                )
                            }.executeAsList()
                    if (rows.isEmpty()) break
                    for (row in rows) {
                        if (links.malformedOriginals.contains(row.transactionId)) continue
                        val currency = row.currency
                        val refunded =
                            effectiveRefunds.refundedMinorUnitsOrNull(
                                links.linksByOriginal[row.transactionId].orEmpty(),
                                currency,
                            ) ?: continue
                        if (refunded >= row.structuralCapMinor) continue
                        qualified.add(
                            ManualRefundCandidate(
                                transactionId = row.transactionId,
                                occurredAt = row.occurredAt,
                                categoryId = row.categoryId,
                                categoryName = row.categoryName,
                                structuralCap = Money.ofMinor(row.structuralCapMinor, currency),
                                remaining = Money.ofMinor(row.structuralCapMinor - refunded, currency),
                            ),
                        )
                        if (qualified.size.toLong() >= wanted) break
                    }
                    structuralOffset += CANDIDATE_SCAN_BATCH_SIZE
                    if (rows.size.toLong() < CANDIDATE_SCAN_BATCH_SIZE) break
                }
                val page =
                    qualified
                        .asSequence()
                        .drop(pageOffset)
                        .take(pageSize)
                        .toList()
                ManualRefundCandidatesResult.Loaded(
                    candidates = page,
                    hasMore = qualified.size.toLong() > wanted - 1L,
                )
            }
        } catch (failure: Exception) {
            ManualRefundCandidatesResult.Unavailable
        }
    }

    companion object {
        /**
         * Fixed structural scan batch. Small enough to keep a first page to one or two statements,
         * large enough that a deep logical offset does not become one query per row.
         */
        internal const val CANDIDATE_SCAN_BATCH_SIZE: Long = 256L

        internal fun forPlatformConfiguredDatabase(
            database: LedgerDatabase,
        ): SqlDelightManualRefundCandidatesReadAdapter = SqlDelightManualRefundCandidatesReadAdapter(database)
    }
}

private data class CandidateScanRow(
    val transactionId: TransactionId,
    val occurredAt: Instant,
    val categoryId: CategoryId,
    val structuralCapMinor: Long,
    val currency: CurrencyUnit,
    val categoryName: String,
)
