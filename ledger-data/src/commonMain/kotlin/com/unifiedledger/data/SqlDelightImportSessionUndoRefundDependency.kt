package com.unifiedledger.data

import com.unifiedledger.application.ImportSessionUndoRefundDependency
import com.unifiedledger.application.ImportSessionUndoRefundDependencyReader
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId

/**
 * D-372 batch 5: the ONE wiring of the batch-3 effective-refund relation into the
 * whole-batch undo seam, sitting next to [SqlDelightEffectiveRefunds] because
 * `linkedRefundsForLedger` is internal to this module.
 *
 * One undo attempt reads the ledger-wide relation exactly ONCE, then projects the requested
 * originals out of that single result: a per-member call would be a second refund relation and is
 * forbidden by the undo contract. The returned map carries one entry for EVERY requested original
 * (an empty list means "proven: no effective refund"), because the store treats a missing entry as
 * unprovable rather than as "no refund".
 *
 * Fail-closed on both typed failures: a rejected relation read, and a malformed original inside the
 * requested set, both answer [ImportSessionUndoRefundDependency.Unavailable], which the store turns
 * into a blocking precheck with zero formal accounting effect. A malformed original OUTSIDE the
 * requested set does not block, because this read never proves a dependency that was not asked
 * for.
 */
fun sessionUndoRefundDependencyReader(
    refunds: SqlDelightEffectiveRefunds,
): ImportSessionUndoRefundDependencyReader = sessionUndoRefundDependencyReader { ledgerId -> refunds.linkedRefundsForLedger(ledgerId) }

/**
 * The projection of one already-read ledger relation, split out so a test can count the reads
 * without a database. Production calls the [SqlDelightEffectiveRefunds] overload above; both share
 * this single implementation, so the read-once and fail-closed rules cannot drift apart.
 */
internal fun sessionUndoRefundDependencyReader(
    readLedgerLinks: (LedgerId) -> EffectiveRefundLedgerLinksResult,
): ImportSessionUndoRefundDependencyReader =
    ImportSessionUndoRefundDependencyReader { ledgerId, originalTransactionIds ->
        when (val ledger = readLedgerLinks(ledgerId)) {
            is EffectiveRefundLedgerLinksResult.Rejected ->
                ImportSessionUndoRefundDependency.Unavailable
            is EffectiveRefundLedgerLinksResult.Loaded ->
                if (ledger.malformedOriginals.any { it.value in originalTransactionIds }) {
                    ImportSessionUndoRefundDependency.Unavailable
                } else {
                    ImportSessionUndoRefundDependency.Known(
                        originalTransactionIds.associateWith { original ->
                            ledger.linksByOriginal[TransactionId(original)]
                                .orEmpty()
                                .map { it.refundTransactionId.value }
                        },
                    )
                }
        }
    }
