package com.unifiedledger.data

import com.unifiedledger.application.RefundRestoreEvidenceResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TransactionId
import kotlin.coroutines.cancellation.CancellationException

/**
 * D-372 batch 5 C2-3: the one loader of a `REFUND_RECEIPT` restore's evidence (no DDL, schema stays
 * v41). Three reads compose it, each an existing single definition:
 *
 * 1. `selectRefundOriginalCandidates` (the reverse direction of the four owners behind
 *    `selectEffectiveRefundLinks`) resolves the refund's original without the effective-predicate
 *    view, so a voided refund still resolves it. Zero candidates and more than one are equally
 *    unprovable and reject.
 * 2. `selectManualRefundableOriginal` re-reads that original inside the caller's transaction: still
 *    effective, canonical `EXPENSE`, exactly one positive `EXPENSE` leg on an `EXPENSE` account,
 *    exactly one active non-root `EXPENSE` category, `CNY`. That seven-condition shape is the
 *    product's existing single point for the manual and import refund writers (the C1 preview reuses
 *    it), so restore inherits it instead of inventing a second shape judgment.
 * 3. [SqlDelightEffectiveRefunds.remainingCapacity] answers the same-currency capacity with the
 *    capacity semantics every other refund writer uses. A voided refund is not in the total, so the
 *    caller still has to compare the refund's own amount against the remaining capacity — a merely
 *    non-negative remainder is not enough.
 *
 * Every failure — an unprovable relation, a changed original, an unusable currency or precision,
 * a rejected/exceeded capacity, an unexpected read failure — answers the same frozen
 * [P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE]: the reference a restore depends on is not
 * admissible, and a read failure must never be read as "restorable" (D-228 reuses this token rather
 * than growing the frozen family). Nothing here mutates; the caller owns the transaction.
 */
internal class SqlDelightRefundRestoreEvidence(
    private val database: LedgerDatabase,
) {
    private val effectiveRefunds = SqlDelightEffectiveRefunds(database)

    /** The evidence of one refund transaction, or the frozen rejection when it is not provable. */
    fun load(
        ledgerId: LedgerId,
        refundTransactionId: TransactionId,
    ): RefundRestoreEvidenceResult {
        return try {
            val originals = refundOriginalCandidates(ledgerId, refundTransactionId)
            if (originals.size != 1) return notAdmissible()
            val original = originals.single()
            val shape = refundableOriginal(ledgerId, original) ?: return notAdmissible()
            if (shape.currencyPrecision !in 0L..18L) return notAdmissible()
            val currency = CurrencyUnit(shape.currencyCode, shape.currencyPrecision.toInt())
            val structuralCap = Money.ofMinor(shape.structuralCapMinor, currency)
            when (val remaining = effectiveRefunds.remainingCapacity(ledgerId, TransactionId(original), structuralCap)) {
                is EffectiveRefundCapacityResult.Available ->
                    RefundRestoreEvidenceResult.Available(
                        originalTransactionId = TransactionId(original),
                        inheritedCategoryId = CategoryId(shape.categoryId),
                        structuralCap = structuralCap,
                        remainingCapacity = remaining.remaining,
                    )
                // An allocation the cap cannot cover is refused in full, exactly as the manual writer
                // refuses it; a rejected relation is equally unprovable.
                is EffectiveRefundCapacityResult.Exceeded -> notAdmissible()
                is EffectiveRefundCapacityResult.Rejected -> notAdmissible()
            }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            notAdmissible()
        }
    }

    private fun refundOriginalCandidates(
        ledgerId: LedgerId,
        refundTransactionId: TransactionId,
    ): List<String> =
        database.ledgerQueries
            .selectRefundOriginalCandidates(ledgerId.value, refundTransactionId.value)
            .executeAsList()

    private fun refundableOriginal(
        ledgerId: LedgerId,
        originalTransactionId: String,
    ): RefundableOriginalShape? =
        database.ledgerQueries
            .selectManualRefundableOriginal(ledgerId.value, originalTransactionId) {
                categoryId,
                structuralCapMinor,
                currencyCode,
                currencyPrecision,
                ->
                RefundableOriginalShape(
                    categoryId = categoryId,
                    structuralCapMinor = structuralCapMinor,
                    currencyCode = currencyCode,
                    currencyPrecision = currencyPrecision,
                )
            }.executeAsOneOrNull()

    private fun notAdmissible(): RefundRestoreEvidenceResult.Rejected = RefundRestoreEvidenceResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE)
}

/** The four columns of `selectManualRefundableOriginal`, kept in the query's own order. */
private data class RefundableOriginalShape(
    val categoryId: String,
    val structuralCapMinor: Long,
    val currencyCode: String,
    val currencyPrecision: Long,
)
