package com.unifiedledger.ui

import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.CreditRefundOriginalExpense
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportFormalIds
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.QueryTransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId

// P7-04.D batch confirmation and recovery shared value types (D-146; spec sections
// 3.2.3/3.3.2/6.1/6.2 table 6.2a). Pure session values: no Compose, no IO, no platform API.

/**
 * One item of the authorization snapshot: the candidate plus the requestId minted for THIS
 * authorization intent (each new intent allocates a new requestId; the resume continuation and the
 * unknown-item check reuse it verbatim — the snapshot is the only id carrier, so abandoning
 * dissolves it and a later re-authorization mints fresh ids).
 */
data class ImportBatchItem(
    val candidateId: ImportCandidateId,
    val requestId: ImportRequestId,
    /**
     * D-372 batch 2c: the stored route revision this item was authorized against, frozen at the
     * authorization action. Null for a no-route item, whose [draft] is the frozen decision
     * snapshot. Re-dispatching or replaying reads ONLY this snapshot, never a later route or an
     * edited draft.
     */
    val route: ImportBatchRouteSnapshot? = null,
    /**
     * D-372 batch 2c: the decision draft frozen at authorization (no-route path). Null keeps every
     * pre-2c construction compatible and falls back to the live draft map.
     */
    val draft: ImportDecisionDraft? = null,
    /**
     * D-372 batch 2c: the row's immutable content hash at authorization. The dispatch/replay
     * re-check compares the fresh row against this value; a source hash cannot change, so a
     * mismatch means the row is a different source and the item is skipped/left unknown.
     */
    val expectedContentHash: String? = null,
    /**
     * D-372 batch 2c: false when the authorization snapshot's candidate id had NO row at
     * authorization time. Such an item is never dispatchable, even if a later re-read happens to
     * find the row and a stored draft could be completed — the confirmation preview already told
     * the user this item would be skipped. Default true keeps every existing test construction
     * (which authorizes ids it also carries as rows) behaviourally identical.
     */
    val rowPresentAtAuthorization: Boolean = true,
    /**
     * D-376 batch 2: the fresh request id of this item's optional route PRE-APPEND. It is minted
     * once at authorization for the rows whose decision needs a route revision first, and reused
     * verbatim by that one append. Null = no pre-append for this item; the frozen [draft] path runs
     * exactly as before.
     */
    val routeRequestId: ImportRequestId? = null,
    /**
     * The target-account currency precision resolved for a `mixed_payment` item at authorization
     * (the frozen decision fields interpret the two leg minor amounts at this precision). Null
     * keeps every pre-existing construction on the legacy source-precision fallback.
     */
    val mixedTargetPrecision: Int? = null,
    /**
     * The explicit stage proof for an Unknown outcome. A route pre-append Unknown may only recheck
     * the original route request (never replay a formal confirm); a missing phase stays StillUnknown.
     * The default keeps pre-existing authorization snapshots on the formal-confirm replay path.
     */
    val unknownPhase: ImportBatchUnknownPhase? = ImportBatchUnknownPhase.FORMAL_CONFIRM,
)

/** The explicit phase a batch item was in when its dispatch outcome became Unknown. */
enum class ImportBatchUnknownPhase {
    /** The optional route pre-append threw before any formal confirm was attempted. */
    ROUTE_PRE_APPEND,

    /** The formal confirm hand-over lost its verdict (may be replayed with the same requestId). */
    FORMAL_CONFIRM,
}

/** The immutable route revision frozen into one authorization-snapshot item (D-372 batch 2c). */
data class ImportBatchRouteSnapshot(
    val sequence: Int,
    val kind: ImportRouteKind,
    val categoryId: CategoryId?,
    val fundingAccountId: AccountId?,
    val fromAccountId: AccountId?,
    val toAccountId: AccountId?,
    val reviewFlags: String?,
    /**
     * D-372 batch 3 C1: the original transaction a stored `refund_receipt` route was authorized
     * against. Frozen here with the inherited category so the confirmation preview, the dispatch
     * and an Unknown replay all read the same authorization, never a later route or a fresh read.
     */
    val originalTransactionId: String? = null,
    /**
     * D-372 batch 3 C1: the exact expense category a linked refund inherits from that original.
     * The persisted route carries a null category by design, so the snapshot must freeze the
     * derived value the authorization previewed.
     */
    val inheritedCategoryId: String? = null,
)

/** The per-item dispatch outcome (spec section 3.3.2 / table 6.2a `ImportItemResult(item, outcome)`). */
sealed interface ImportBatchItemOutcome {
    /**
     * Confirmed: the spine Accepted the request, or an equivalent same-request replay returned
     * the original receipt (D04: 已成功项恰好一次 — the replay reports the same fact, never a
     * second transaction).
     */
    data class Confirmed(
        val receipt: ImportReceipt,
    ) : ImportBatchItemOutcome

    /** A typed spine rejection at submit time (stale fingerprint, not pending, domain gate); zero writes. */
    data class Rejected(
        val code: String,
    ) : ImportBatchItemOutcome

    /**
     * The replay check typed the request as conflicting (equivalence broken — a different
     * decision snapshot is persisted under this requestId, or the request id belongs to another
     * intent); zero writes for this attempt. Distinct from [Rejected] (an immediate submit-time
     * rejection).
     */
    data class CheckConflict(
        val code: String,
    ) : ImportBatchItemOutcome

    /**
     * The submission handed over but the result is indeterminate (session-only, spec section
     * 3.3.2): the loop paused, the item keeps its 核对入口 until the user replays it.
     */
    data object Unknown : ImportBatchItemOutcome

    /**
     * A UI-owned typed skip (P704C-SPEC-07 namespace discipline: never a `SPINE_` code): the
     * item was NOT submitted — at dispatch time the latest rows no longer admit it (stale
     * selection, no longer selectable) or its decision fields are incomplete (mixed 确认时间
     * empty, missing legs). The candidate stays `pending_confirmation`.
     */
    data class Skipped(
        val code: String,
    ) : ImportBatchItemOutcome
}

/** The replay-check outcome of one Unknown item (Q10.2: 原 receipt 判成功 / 冲突判冲突 / 仍未知). */
sealed interface ImportUnknownCheckOutcome {
    /** The replay returned the original receipt (or won the claim on a never-landed attempt): success. */
    data class Confirmed(
        val receipt: ImportReceipt,
    ) : ImportUnknownCheckOutcome

    /** A typed replay conflict; zero writes for the item. */
    data class Conflict(
        val code: String,
    ) : ImportUnknownCheckOutcome

    /** The replay itself could not resolve (infrastructure); the item keeps its check entry. */
    data object StillUnknown : ImportUnknownCheckOutcome
}

/** One item's outcome inside the retained result summary (保留结果摘要， spec section 6.2). */
data class ImportBatchResultItem(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome,
)

/**
 * The most recent batch's result summary, inlined in [ImportReviewView] (spec section 6.1: 批量
 * 结果不设独立顶层态——逐项结果内联于 importReview; D04: 半提交不被误报 — the summary is per-item,
 * never a whole-batch 成功/失败 verdict). An [ImportBatchItemOutcome.Unknown] item keeps its
 * check entry here (table 6.2a: 核对入口在 IMPORT 结果摘要内).
 */
data class ImportBatchResultSummary(
    val confirmedAt: String,
    val items: List<ImportBatchResultItem>,
)

/**
 * The per-candidate-kind confirm use cases the composition root wires (spec section 9 P7-04.D
 * row: 两端构造 ConfirmImportCandidate with commitPort = the spine store, an id source, the
 * existing per-kind formal factories and the catalog). The refund variant of `credit_expense`
 * is NOT a separate use case: the credit factory dispatches on the decision-fields type, exactly
 * like the core's confirm kind gate.
 */
class ImportConfirmUseCaseSet(
    val ordinaryFlow: ConfirmImportCandidate?,
    val transferFlow: ConfirmImportCandidate?,
    val creditExpense: ConfirmImportCandidate?,
    val creditRepayment: ConfirmImportCandidate?,
    val mixedPayment: ConfirmImportCandidate?,
    /**
     * D-372 batch 3 C1: the linked asset-refund confirmation over the same spine store and the
     * two-posting id mint. Optional so every pre-C1 construction stays valid; an unwired set skips
     * a stored `refund_receipt` route typed instead of confirming it.
     */
    val refundReceipt: ConfirmImportCandidate? = null,
)

/**
 * One authorization-snapshot item with its dispatch outcome (P7-04.D). `null` outcome = still
 * awaiting dispatch; [ImportBatchItem] is the immutable identity+requestId pair.
 */
data class ImportBatchSubmittingItem(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome? = null,
)

/**
 * Production `ImportCommitIds` mint for the import confirm path: fresh UUIDv7 per winning claim
 * callback, parameterized by the kind's frozen posting count (3 for mixed_payment, 2 otherwise).
 */
class UuidV7ImportCommitIdSource(
    private val generator: UuidV7Generator,
    private val postingCount: Int,
) : ImportIdSource {
    override fun next(): ImportCommitIds =
        ImportCommitIds(
            confirmationId = ImportConfirmationId(generator.next()),
            statusHistoryId = ImportStatusHistoryId(generator.next()),
            formalIds =
                ImportFormalIds(
                    transactionId = TransactionId(generator.next()),
                    versionId = TransactionVersionId(generator.next()),
                    postingSetId = PostingSetId(generator.next()),
                    postingIds = List(postingCount) { PostingId(generator.next()) },
                ),
        )
}

/**
 * Credit-refund original-expense reader wired by both composition roots into
 * [com.unifiedledger.application.CreditFlowFormalFactory] over [QueryTransactionDetail].
 */
fun importCreditRefundOriginalExpenseProvider(
    detailQuery: QueryTransactionDetail,
): (TransactionId) -> CreditRefundOriginalExpense? =
    { transactionId ->
        val detail = (detailQuery.query(transactionId) as? TransactionDetailResult.Success)?.detail
        if (detail == null || detail.kind != TransactionKind.EXPENSE) {
            null
        } else {
            val positiveLegs = detail.legs.filter { it.amount.minorUnits > 0L }
            if (positiveLegs.size != 1) {
                null
            } else {
                val leg = positiveLegs.single()
                CreditRefundOriginalExpense(
                    transactionId = detail.transactionId,
                    ledgerId = detail.ledgerId,
                    kind = detail.kind,
                    currencyCode = leg.amount.currency.code,
                    currentExpensePostingAccountId = leg.accountId,
                )
            }
        }
    }
