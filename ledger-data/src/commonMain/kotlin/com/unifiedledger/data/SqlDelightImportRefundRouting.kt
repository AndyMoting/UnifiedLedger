package com.unifiedledger.data

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRefundBlockedReason
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRefundUnlinkedReason
import com.unifiedledger.application.importSourceIsGenericRefundIncome
import com.unifiedledger.application.normalizeImportSourceMinorForCapacity
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId

/**
 * D-372 batch 3 C1: the ONE synchronous source of the refund-relation business preview, shared by
 * the candidate detail read (what the UI may offer) and the route append gate (what it may
 * persist). It derives the trusted original with the approved low-level query
 * [com.unifiedledger.data.db.LedgerQueries.selectImportRefundOriginalTransactions], proves the
 * original's structural shape/inherited category with [selectManualRefundableOriginal] (the same
 * conditions the manual path uses), and subtracts every effective refund through
 * [SqlDelightEffectiveRefunds].
 *
 * The result is a read-only preview, never proof: both writers re-run these facts inside their own
 * transaction. Every read failure is [ImportRefundRouting.Blocked.CAPACITY_UNAVAILABLE], never an
 * [ImportRefundRouting.Unlinked] fallback, because a silent downgrade would let an unproven
 * relation become an ordinary income.
 */
class SqlDelightImportRefundRouting(
    private val database: LedgerDatabase,
    private val effectiveRefunds: SqlDelightEffectiveRefunds = SqlDelightEffectiveRefunds(database),
) {
    /**
     * The preview of one candidate, or null when the candidate is not a parser-proven generic
     * refund income source (no refund semantics apply to it).
     */
    fun readForCandidate(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportRefundRouting? {
        return try {
            val state =
                database.ledgerQueries
                    .selectImportCandidateCurrentStatus(ledgerId.value, candidateId.value)
                    .executeAsOneOrNull()
                    ?: return null
            val source =
                database.ledgerQueries
                    .selectImportSourceForCandidate(ledgerId.value, candidateId.value)
                    .executeAsOneOrNull()
                    ?: return null
            if (!importSourceIsGenericRefundIncome(state.candidate_kind, source.status_token, source.funding_rule_id)) {
                return null
            }
            val sourceAmount = source.amount_minor
            val sourceCurrency = source.currency_code
            val sourcePrecision = source.currency_precision
            if (sourceAmount == null || sourceAmount <= 0L || sourceCurrency == null || sourcePrecision == null || sourcePrecision !in 0L..18L) {
                return ImportRefundRouting.Blocked(ImportRefundBlockedReason.ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE)
            }
            val originals =
                database.ledgerQueries
                    .selectImportRefundOriginalTransactions(ledgerId.value, source.source_id)
                    .executeAsList()
                    .distinct()
            when (originals.size) {
                0 -> return ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL)
                1 -> Unit
                else -> return ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.MULTIPLE_TRUSTED_ORIGINALS)
            }
            val original = originals.single()
            val structural =
                database.ledgerQueries
                    .selectManualRefundableOriginal(ledgerId.value, original)
                    .executeAsOneOrNull()
                    ?: return ImportRefundRouting.Blocked(ImportRefundBlockedReason.ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE)
            val capMinor = structural.amount_minor
            val capCurrency = structural.currency_code
            val capPrecision = structural.currency_precision
            val categoryId = structural.category_id
            if (capPrecision !in 0L..18L) {
                return ImportRefundRouting.Blocked(ImportRefundBlockedReason.ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE)
            }
            if (capCurrency != sourceCurrency) {
                return ImportRefundRouting.Blocked(ImportRefundBlockedReason.CURRENCY_MISMATCH)
            }
            val currency =
                try {
                    CurrencyUnit(capCurrency, capPrecision.toInt())
                } catch (_: IllegalArgumentException) {
                    return ImportRefundRouting.Blocked(ImportRefundBlockedReason.ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE)
                }
            // Exact scale normalization: an exact power-of-ten difference is representable, so the
            // preview compares minor units at the ORIGINAL leg's precision instead of refusing it.
            val normalized =
                normalizeImportSourceMinorForCapacity(sourceAmount, sourcePrecision.toInt(), currency)
                    ?: return ImportRefundRouting.Blocked(ImportRefundBlockedReason.PRECISION_NOT_EXACT)
            if (normalized <= 0L) {
                return ImportRefundRouting.Blocked(ImportRefundBlockedReason.ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE)
            }
            when (
                val capacity =
                    effectiveRefunds.remainingCapacity(
                        ledgerId,
                        TransactionId(original),
                        Money.ofMinor(capMinor, currency),
                    )
            ) {
                is EffectiveRefundCapacityResult.Available ->
                    if (normalized <= capacity.remaining.minorUnits) {
                        ImportRefundRouting.Linked(originalTransactionId = original, categoryId = categoryId)
                    } else {
                        ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)
                    }
                is EffectiveRefundCapacityResult.Exceeded ->
                    ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)
                is EffectiveRefundCapacityResult.Rejected ->
                    when (capacity.code) {
                        EffectiveRefundFailureCode.CURRENCY_MISMATCH ->
                            ImportRefundRouting.Blocked(ImportRefundBlockedReason.CURRENCY_MISMATCH)
                        EffectiveRefundFailureCode.PRECISION_MISMATCH ->
                            ImportRefundRouting.Blocked(ImportRefundBlockedReason.PRECISION_NOT_EXACT)
                        EffectiveRefundFailureCode.CAPACITY_EXCEEDED ->
                            ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_EXCEEDED)
                        EffectiveRefundFailureCode.MALFORMED_LINK,
                        EffectiveRefundFailureCode.AMOUNT_OVERFLOW,
                        EffectiveRefundFailureCode.UNAVAILABLE,
                        -> ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_UNAVAILABLE)
                    }
            }
        } catch (_: Exception) {
            ImportRefundRouting.Blocked(ImportRefundBlockedReason.CAPACITY_UNAVAILABLE)
        }
    }

    /** Only an active, owned real asset in the original expense leg's currency can receive it. */
    internal fun linkedRefundDestinationCurrency(
        ledgerId: LedgerId,
        originalTransactionId: String,
        destinationAccountId: String,
    ): CurrencyUnit? {
        val original = database.ledgerQueries.selectManualRefundableOriginal(ledgerId.value, originalTransactionId).executeAsOneOrNull() ?: return null
        val destination = database.ledgerQueries.selectCatalogAccount(ledgerId.value, destinationAccountId).executeAsOneOrNull() ?: return null
        if (destination.kind != "ASSET" ||
            destination.owned_by_user != 1L ||
            destination.real_account != 1L ||
            destination.active != 1L ||
            destination.currency_code != original.currency_code ||
            destination.currency_precision != original.currency_precision ||
            original.currency_precision !in 0L..18L
        ) {
            return null
        }
        return CurrencyUnit(original.currency_code, original.currency_precision.toInt())
    }
}
