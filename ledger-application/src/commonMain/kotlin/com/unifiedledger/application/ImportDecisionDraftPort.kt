package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId

/**
 * D-372 batch 5: the candidate-keyed decision draft.
 *
 * A reopen has to restore three different kinds of pending work. The session row selection already
 * lives in `import_session_item.selected`, the provider-neutral account/category choice already
 * lives in `import_mapping`, and the candidate-level decision -- the six shapes of
 * [ImportConfirmDecisionFields] a user fills before a batch authorization -- lived only in the UI
 * process until this batch. This file gives that third kind its own port and its own owner row so a
 * restart can restore it.
 *
 * A draft is user input, never authority: it holds stable catalog ids, integer minor leg amounts
 * and the business confirmation instant, and it carries no authorization, no receipt and no
 * formal accounting fact. Persisting it therefore cannot make anything confirmable on its own; the
 * confirm gate keeps deciding, and the draft is read back only to re-open the form.
 *
 * The six shapes are exactly the editable projections of the six `ImportConfirmDecisionFields`
 * variants. [importDecisionDraftEditableFields] is the single source for which columns a shape
 * reads; the store projects those columns from [ImportDecisionDraftInput] and the table's CHECK
 * refuses any value outside them. A partial draft is legal: the columns a shape reads may still be
 * empty, which is what an unfinished edit is.
 */
enum class ImportDecisionDraftShape(
    val storageValue: String,
) {
    ORDINARY_FLOW("ordinary_flow"),
    TRANSFER_FLOW("transfer_flow"),
    CREDIT_EXPENSE("credit_expense"),
    CREDIT_EXPENSE_REFUND("credit_expense_refund"),
    CREDIT_REPAYMENT("credit_repayment"),
    MIXED_PAYMENT("mixed_payment"),
    ;

    companion object {
        fun fromStorage(value: String?): ImportDecisionDraftShape? = entries.firstOrNull { it.storageValue == value }
    }
}

/** One editable draft column. The names mirror the `import_candidate_decision_draft` columns. */
enum class ImportDecisionDraftField {
    CATEGORY,
    FUNDING_ACCOUNT,
    FROM_ACCOUNT,
    TO_ACCOUNT,
    CREDIT_LIABILITY_ACCOUNT,
    ASSET_ACCOUNT,
    ORIGINAL_TRANSACTION,
    ASSET_LEG_AMOUNT,
    CREDIT_LEG_AMOUNT,
    CONFIRMED_AT,
}

/**
 * The columns [shape] reads. Everything else must stay empty, because the shape is the user's
 * declared intent and a value in a column the shape does not own would be an ambiguous draft (a
 * draft that carries both a funding account and a credit liability could be confirmed as either).
 *
 * `CONFIRMED_AT` belongs to the mixed shape only: the mixed form is the one shape whose E13
 * completeness marker is an explicit confirmation time the user types, while the ordinary, transfer
 * and credit shapes take their authorization clock from the confirm dispatch itself.
 */
fun importDecisionDraftEditableFields(shape: ImportDecisionDraftShape): Set<ImportDecisionDraftField> =
    when (shape) {
        ImportDecisionDraftShape.ORDINARY_FLOW ->
            setOf(ImportDecisionDraftField.CATEGORY, ImportDecisionDraftField.FUNDING_ACCOUNT)

        ImportDecisionDraftShape.TRANSFER_FLOW ->
            setOf(ImportDecisionDraftField.FROM_ACCOUNT, ImportDecisionDraftField.TO_ACCOUNT)

        ImportDecisionDraftShape.CREDIT_EXPENSE ->
            setOf(ImportDecisionDraftField.CATEGORY, ImportDecisionDraftField.CREDIT_LIABILITY_ACCOUNT)

        ImportDecisionDraftShape.CREDIT_EXPENSE_REFUND ->
            setOf(
                ImportDecisionDraftField.CATEGORY,
                ImportDecisionDraftField.CREDIT_LIABILITY_ACCOUNT,
                ImportDecisionDraftField.ORIGINAL_TRANSACTION,
            )

        ImportDecisionDraftShape.CREDIT_REPAYMENT ->
            setOf(ImportDecisionDraftField.ASSET_ACCOUNT, ImportDecisionDraftField.CREDIT_LIABILITY_ACCOUNT)

        ImportDecisionDraftShape.MIXED_PAYMENT ->
            setOf(
                ImportDecisionDraftField.CATEGORY,
                ImportDecisionDraftField.ASSET_ACCOUNT,
                ImportDecisionDraftField.CREDIT_LIABILITY_ACCOUNT,
                ImportDecisionDraftField.ASSET_LEG_AMOUNT,
                ImportDecisionDraftField.CREDIT_LEG_AMOUNT,
                ImportDecisionDraftField.CONFIRMED_AT,
            )
    }

/**
 * One candidate's pending decision. Every field is optional so an unfinished edit round-trips
 * unchanged; [shape] is the user's current shape and is never derived from which fields happen to
 * be filled (a partial draft cannot be re-shaped by guessing).
 *
 * Leg amounts are integer minor units: money stays exact from end to end, so a draft never holds a
 * decimal string. The typed text the UI parses at submit time is the UI's own transient state; a
 * value that does not parse exactly is simply not part of the draft yet.
 */
data class ImportDecisionDraftInput(
    val shape: ImportDecisionDraftShape,
    val categoryId: CategoryId? = null,
    val fundingAccountId: AccountId? = null,
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val creditLiabilityAccountId: AccountId? = null,
    val assetAccountId: AccountId? = null,
    val originalTransactionId: TransactionId? = null,
    val assetLegMinor: Long? = null,
    val creditLegMinor: Long? = null,
    val explicitConfirmedAt: String? = null,
)

/**
 * The fields [input] fills even though its [ImportDecisionDraftInput.shape] does not read them.
 * Empty means the draft is shape-clean (it may still be incomplete); the store refuses a non-empty
 * result with [ImportDecisionDraftWriteResult.StrayField] and writes nothing.
 */
fun importDecisionDraftStrayFields(input: ImportDecisionDraftInput): List<ImportDecisionDraftField> {
    val editable = importDecisionDraftEditableFields(input.shape)
    val filled =
        buildList {
            if (input.categoryId != null) add(ImportDecisionDraftField.CATEGORY)
            if (input.fundingAccountId != null) add(ImportDecisionDraftField.FUNDING_ACCOUNT)
            if (input.fromAccountId != null) add(ImportDecisionDraftField.FROM_ACCOUNT)
            if (input.toAccountId != null) add(ImportDecisionDraftField.TO_ACCOUNT)
            if (input.creditLiabilityAccountId != null) add(ImportDecisionDraftField.CREDIT_LIABILITY_ACCOUNT)
            if (input.assetAccountId != null) add(ImportDecisionDraftField.ASSET_ACCOUNT)
            if (input.originalTransactionId != null) add(ImportDecisionDraftField.ORIGINAL_TRANSACTION)
            if (input.assetLegMinor != null) add(ImportDecisionDraftField.ASSET_LEG_AMOUNT)
            if (input.creditLegMinor != null) add(ImportDecisionDraftField.CREDIT_LEG_AMOUNT)
            // A blank confirmation-time text is not a value: the mixed form starts blank and must
            // still persist, so only a non-blank instant counts as filling the column.
            if (!input.explicitConfirmedAt.isNullOrBlank()) add(ImportDecisionDraftField.CONFIRMED_AT)
        }
    return filled.filterNot(editable::contains)
}

/** A stored draft: [input] as persisted plus the owner metadata a reopen does not edit. */
data class ImportDecisionDraft(
    val candidateId: ImportCandidateId,
    val input: ImportDecisionDraftInput,
    /** Monotonic per-row revision; the CAS token of the next [ImportDecisionDraftPort.save]. */
    val revision: Long,
    val updatedAt: String,
)

sealed interface ImportDecisionDraftReadResult {
    data class Found(
        val draft: ImportDecisionDraft,
    ) : ImportDecisionDraftReadResult

    /** No draft row for this candidate in this ledger: the form opens empty (or from a route). */
    data object Absent : ImportDecisionDraftReadResult

    /**
     * The stored shape token is not one of the six this build knows. The table's CHECK freezes the
     * vocabulary, so this can only come from a file written by a newer build; the read reports it
     * instead of silently dropping the user's pending edit.
     */
    data object UnsupportedShape : ImportDecisionDraftReadResult
}

sealed interface ImportDecisionDraftWriteResult {
    /** The write landed; [revision] is the revision a follow-up edit must present. */
    data class Saved(
        val revision: Long,
    ) : ImportDecisionDraftWriteResult

    /**
     * No `import_candidate` row for `(ledger_id, candidate_id)`, so a draft would dangle. The
     * store reads the candidate inside the write transaction, so a cross-ledger or unknown
     * candidate id can never be persisted, and nothing is written.
     */
    data object CandidateNotFound : ImportDecisionDraftWriteResult

    /** [importDecisionDraftStrayFields] was non-empty; nothing is written. */
    data object StrayField : ImportDecisionDraftWriteResult

    /** The caller's [ImportDecisionDraftPort.save] expected revision is no longer current. */
    data object RevisionConflict : ImportDecisionDraftWriteResult

    /** A leg amount was negative (money is a non-negative magnitude in a draft). */
    data object AmountInvalid : ImportDecisionDraftWriteResult
}

sealed interface ImportDecisionDraftClearResult {
    data object Cleared : ImportDecisionDraftClearResult

    /** Nothing to clear: the candidate has no draft in this ledger. */
    data object Absent : ImportDecisionDraftClearResult

    /** The caller's expected revision is no longer current; nothing is deleted. */
    data object RevisionConflict : ImportDecisionDraftClearResult
}

/**
 * The one owner of `import_candidate_decision_draft`.
 *
 * Every method is keyed on `(ledgerId, candidateId)`, so a draft is isolated by ledger and by
 * candidate: a caller holding another ledger's candidate id reads [ImportDecisionDraftReadResult.Absent]
 * and cannot write. [save] validates the declared shape (stray fields and the sign of a leg amount)
 * BEFORE touching the database, resolves the candidate row inside the same transaction it writes,
 * and CAS-checks [expectedRevision]: a stale editor gets [ImportDecisionDraftWriteResult.RevisionConflict]
 * and zero writes instead of silently replacing a newer draft.
 */
interface ImportDecisionDraftPort {
    fun load(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportDecisionDraftReadResult

    /**
     * Creates or replaces the candidate's draft. A null [expectedRevision] means "create": the
     * save then fails with [ImportDecisionDraftWriteResult.RevisionConflict] when a draft already
     * exists, while a non-null value must equal the stored revision (0 never matches a stored row).
     */
    fun save(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        input: ImportDecisionDraftInput,
        expectedRevision: Long?,
        updatedAt: String,
    ): ImportDecisionDraftWriteResult

    fun clear(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        expectedRevision: Long,
    ): ImportDecisionDraftClearResult
}

sealed interface ImportSessionSelectionWriteResult {
    data class Recorded(
        val selected: Boolean,
    ) : ImportSessionSelectionWriteResult

    /** No session item for `(ledger, inputRef, recordOrdinal)`: the row is not this ledger's. */
    data object RowNotFound : ImportSessionSelectionWriteResult

    /**
     * The row's source already carries an authoritative `CONFIRMED_DUPLICATE`, so a user's explicit
     * "select" cannot override it (D-372: 已确认重复始终阻断). Deselection is still recorded.
     */
    data object ConfirmedDuplicateBlocked : ImportSessionSelectionWriteResult
}

/**
 * One session row's selection facts. [defaultSelected] is the intake writer's initial fact; an
 * explicit [overrideSelected] is the user's own decision, and `null` means the user never touched
 * this row (every pre-v41 row included). Keeping them apart is exactly what a reopen needs: a
 * default is not a decision, and [effectiveSelected] is only a convenience for rendering.
 */
data class ImportSessionSelectionRecord(
    val defaultSelected: Boolean,
    val overrideSelected: Boolean?,
) {
    val effectiveSelected: Boolean
        get() = overrideSelected ?: defaultSelected

    val isExplicit: Boolean
        get() = overrideSelected != null
}

/**
 * D-372 batch 5: the explicit user selection of one physical session row.
 *
 * The read projection owns the DEFAULT (a suspected duplicate with no authoritative decision is
 * seeded unselected, and every other resolved row is seeded selected); this port owns the user's
 * override. Keeping the two apart is what lets a reopen distinguish a default from a decision: a
 * row the user changed still reads as changed, and a row the user never touched keeps the
 * projection's default. The port therefore never writes a default -- it only records an explicit
 * choice -- and it re-reads the row and the source's duplicate authority inside the same
 * transaction before changing anything, so a cross-session ordinal cannot select another session's
 * row.
 */
interface ImportSessionSelectionPort {
    /** The row's default plus explicit override, or null when `(ledger, inputRef, recordOrdinal)` is not a row. */
    fun readSelection(
        ledgerId: LedgerId,
        inputRef: String,
        recordOrdinal: Int,
    ): ImportSessionSelectionRecord?

    fun recordSelection(
        ledgerId: LedgerId,
        inputRef: String,
        recordOrdinal: Int,
        selected: Boolean,
    ): ImportSessionSelectionWriteResult
}

/** The provider-neutral semantic family of one `import_mapping` row. */
enum class ImportMappingDimension(
    val storageValue: String,
) {
    FUNDING_ACCOUNT("funding_account"),
    EXPENSE_CATEGORY("expense_category"),
    INCOME_CATEGORY("income_category"),
    ;

    companion object {
        fun fromStorage(value: String?): ImportMappingDimension? = entries.firstOrNull { it.storageValue == value }
    }
}

/**
 * One stored mapping. Exactly one of [accountId]/[categoryId] is non-null: a funding family maps to
 * an account, a category family maps to a category.
 */
data class ImportMappingRecord(
    val dimension: ImportMappingDimension,
    val semanticKey: String,
    val accountId: AccountId? = null,
    val categoryId: CategoryId? = null,
    val updatedAt: String,
)

sealed interface ImportMappingWriteResult {
    data object Recorded : ImportMappingWriteResult

    /** The dimension and the filled target disagree (or neither/both are filled); nothing written. */
    data object InvalidTarget : ImportMappingWriteResult
}

/**
 * D-372 batch 5: the small read/write port over the existing `import_mapping` owner. A mapping
 * changes only future previews; an already-appended route revision keeps its own resolved ids, so a
 * mapping write never rewrites a decision. Keyed on `(ledgerId, dimension, semanticKey)`, so one
 * ledger's mapping is invisible to another.
 */
interface ImportMappingPort {
    /** Null when no mapping exists for this family; a read failure is the caller's typed failure. */
    fun readMapping(
        ledgerId: LedgerId,
        dimension: ImportMappingDimension,
        semanticKey: String,
    ): ImportMappingRecord?

    fun recordMapping(
        ledgerId: LedgerId,
        record: ImportMappingRecord,
    ): ImportMappingWriteResult

    /**
     * Records several semantic families as ONE transaction. The explicit "remember" action uses
     * this so a category and a funding account either both land or neither does; a failed batch
     * leaves every previous mapping exactly as it was.
     */
    fun recordMappings(
        ledgerId: LedgerId,
        records: List<ImportMappingRecord>,
    ): ImportMappingWriteResult
}
