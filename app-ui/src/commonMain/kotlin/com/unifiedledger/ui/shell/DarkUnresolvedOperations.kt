package com.unifiedledger.ui.shell

import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId

/**
 * In-memory (never `rememberSaveable`) unresolved edit/restore operations, keyed by ledger id and
 * transaction id. Closing and reopening a sheet keeps the frozen request id + snapshot so the
 * unknown commit stays recheckable and duplicate submission stays blocked. Reason/note text inside
 * the snapshots stays in memory only and is never logged (V-21).
 */
internal data class DarkUnresolvedOperationKey(
    val ledgerId: String,
    val transactionId: String,
)

internal class DarkUnresolvedOperationHolder {
    data class PendingEdit(
        val requestId: RequestId,
        val snapshot: TransactionCorrectionRequestSnapshot,
    )

    data class PendingRestore(
        val requestId: RequestId,
        val snapshot: TransactionVoidRequestSnapshot,
    )

    private val edits = LinkedHashMap<DarkUnresolvedOperationKey, PendingEdit>()
    private val restores = LinkedHashMap<DarkUnresolvedOperationKey, PendingRestore>()

    private fun key(
        ledgerId: String,
        transactionId: String,
    ): DarkUnresolvedOperationKey = DarkUnresolvedOperationKey(ledgerId, transactionId)

    fun pendingEdit(
        ledgerId: LedgerId?,
        transactionId: TransactionId,
    ): PendingEdit? {
        val ledgerKey = ledgerId?.value ?: return null
        return edits[key(ledgerKey, transactionId.value)]
    }

    fun putEdit(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ) {
        edits[key(snapshot.ledgerId.value, snapshot.transactionId.value)] = PendingEdit(requestId, snapshot)
    }

    fun removeEdit(snapshot: TransactionCorrectionRequestSnapshot) {
        edits.remove(key(snapshot.ledgerId.value, snapshot.transactionId.value))
    }

    fun pendingRestore(
        ledgerId: LedgerId?,
        transactionId: TransactionId,
    ): PendingRestore? {
        val ledgerKey = ledgerId?.value ?: return null
        return restores[key(ledgerKey, transactionId.value)]
    }

    fun firstPendingRestore(ledgerId: LedgerId?): PendingRestore? {
        val ledgerKey = ledgerId?.value ?: return null
        return restores.entries.firstOrNull { it.key.ledgerId == ledgerKey }?.value
    }

    fun putRestore(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ) {
        restores[key(snapshot.ledgerId.value, snapshot.transactionId.value)] = PendingRestore(requestId, snapshot)
    }

    fun removeRestore(snapshot: TransactionVoidRequestSnapshot) {
        restores.remove(key(snapshot.ledgerId.value, snapshot.transactionId.value))
    }
}
