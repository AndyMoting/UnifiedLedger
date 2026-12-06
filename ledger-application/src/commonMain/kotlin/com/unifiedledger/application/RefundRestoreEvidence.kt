package com.unifiedledger.application

import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TransactionId

/**
 * D-372 batch 5: the evidence a `REFUND_RECEIPT` restore must prove before it can append its
 * `RESTORE` fact (re-checked inside the transaction: 「恢复退款时在事务内重查原支出有效、继承分类与同币种剩余容量」).
 *
 * A refund is the one restore shape whose admissibility lives outside its own version: its postings
 * are the mirror of a *different* transaction, so re-reading the catalog alone would let a refund
 * come back against a voided, structurally changed or already fully refunded original. The relation
 * therefore has to be read in the reverse direction (refund transaction -> original), which is what
 * [LedgerCurrentStateReadPort.loadRefundRestoreEvidence] supplies. That loader is the single
 * implementation of the reverse read: the restore use case reaches it inside its write transaction
 * (through [TransactionVoidTarget.refundRestore]) and the recycle bin reaches it through the same
 * read port, so the preview and the commit cannot disagree about what the evidence says.
 *
 * [Available] means exactly: the relation resolves ONE original, that original is still effective
 * and structurally refundable (the same seven-condition shape `selectManualRefundableOriginal`
 * already owns for the manual and import refund writers), it still carries ONE active leaf
 * inherited category, and the refund's own amount still fits the same-currency remaining capacity.
 * Anything less is [Rejected] with a frozen code, never a permissive default.
 */
sealed interface RefundRestoreEvidenceResult {
    /** The proven original, the category the refund inherits, its structural cap and what is left. */
    data class Available(
        val originalTransactionId: TransactionId,
        val inheritedCategoryId: CategoryId,
        val structuralCap: Money,
        val remainingCapacity: Money,
    ) : RefundRestoreEvidenceResult

    data class Rejected(
        val code: P705FailureCode,
    ) : RefundRestoreEvidenceResult
}
