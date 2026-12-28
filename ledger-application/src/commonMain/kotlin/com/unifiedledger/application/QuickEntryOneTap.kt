package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

enum class QuickEntryOneTapIntentState {
    PENDING_DISPATCH,
    UNKNOWN_COMMIT,
    COMMITTED,
    FAILED_DEFINITE,
}

data class QuickEntryOneTapIntent(
    val ledgerId: LedgerId,
    val intentId: String,
    val templateId: String,
    val requestId: RequestId,
    val entryKind: QuickEntryKind,
    val accountId: AccountId,
    val categoryId: CategoryId,
    val amountMinor: Long,
    val currencyCode: String,
    val note: String?,
    val occurredAt: Instant,
    val state: QuickEntryOneTapIntentState,
    val resultingTransactionId: TransactionId?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val isUnresolved: Boolean
        get() =
            state == QuickEntryOneTapIntentState.PENDING_DISPATCH ||
                state == QuickEntryOneTapIntentState.UNKNOWN_COMMIT
}

sealed interface QuickEntryTemplateSaveResult {
    data class Saved(
        val template: QuickEntryTemplate,
    ) : QuickEntryTemplateSaveResult

    data class Rejected(
        val issues: List<QuickEntryTemplateIssue>,
    ) : QuickEntryTemplateSaveResult

    data object NotFound : QuickEntryTemplateSaveResult

    data object RevisionConflict : QuickEntryTemplateSaveResult
}

sealed interface QuickEntryOneTapReserveResult {
    data class Reserved(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapReserveResult

    data class Replayed(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapReserveResult

    data class Conflict(
        val existing: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapReserveResult

    data class BlockedByUnresolvedIntent(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapReserveResult

    data class Rejected(
        val issues: List<QuickEntryTemplateIssue>,
    ) : QuickEntryOneTapReserveResult
}

interface QuickEntryTemplatePort {
    fun listTemplates(ledgerId: LedgerId): List<QuickEntryTemplate>

    fun findTemplate(
        ledgerId: LedgerId,
        templateId: String,
    ): QuickEntryTemplate?

    fun createTemplate(
        ledgerId: LedgerId,
        draft: QuickEntryTemplateDraft,
        templateId: String,
        now: Instant,
    ): QuickEntryTemplateSaveResult

    fun updateTemplate(
        ledgerId: LedgerId,
        templateId: String,
        draft: QuickEntryTemplateDraft,
        expectedRevision: Long,
        now: Instant,
    ): QuickEntryTemplateSaveResult

    fun deleteTemplate(
        ledgerId: LedgerId,
        templateId: String,
    ): Boolean

    fun listUnresolvedOneTapIntents(ledgerId: LedgerId): List<QuickEntryOneTapIntent>

    fun findOneTapIntent(
        ledgerId: LedgerId,
        intentId: String,
    ): QuickEntryOneTapIntent?

    fun findOneTapIntentByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): QuickEntryOneTapIntent?

    fun findUnresolvedOneTapIntentForTemplate(
        ledgerId: LedgerId,
        templateId: String,
    ): QuickEntryOneTapIntent?

    fun reserveOneTapIntent(
        intent: QuickEntryOneTapIntent,
        expectedTemplateRevision: Long,
    ): QuickEntryOneTapReserveResult

    fun updateOneTapIntentState(
        ledgerId: LedgerId,
        intentId: String,
        state: QuickEntryOneTapIntentState,
        resultingTransactionId: TransactionId?,
        updatedAt: Instant,
    ): QuickEntryOneTapIntent?

    /**
     * Runs [block] inside one storage transaction when the backend supports transactions.
     * The one-tap dispatch claim, the confirmed manual expense/income write (which nests its own
     * transaction) and the intent outcome update therefore commit or roll back together.
     */
    fun <T> runOneTapTransaction(block: () -> T): T = block()

    /**
     * Atomically claims one still-unresolved intent for dispatch. Matching the full frozen
     * identity, the expected state and the expected persisted version (updated_at) guarantees
     * that at most one concurrent dispatcher wins the claim; the winner moves the row to
     * [QuickEntryOneTapIntentState.UNKNOWN_COMMIT] while it owns the write.
     */
    fun claimOneTapIntentForDispatch(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        claimedAt: Instant,
    ): Boolean = true

    /**
     * Guarded state update used by the coordinator. The persisted row must still match the
     * supplied frozen identity, expected state and (for a FAILED_DEFINITE target) have no
     * committed accounting receipt for its request id. Returns the authoritative persisted row.
     */
    fun updateOneTapIntentStateGuarded(
        ledgerId: LedgerId,
        expected: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        state: QuickEntryOneTapIntentState,
        resultingTransactionId: TransactionId?,
        updatedAt: Instant,
    ): QuickEntryOneTapIntent? =
        updateOneTapIntentState(
            ledgerId = ledgerId,
            intentId = expected.intentId,
            state = state,
            resultingTransactionId = resultingTransactionId,
            updatedAt = updatedAt,
        )

    /**
     * Snapshot-aware receipt probe for a persisted one-tap intent. [ledgerId], [requestId] and
     * [entryKind] only locate candidate receipts; a receipt is reported as
     * [QuickEntryOneTapReceiptLookup.Matching] only when its manual request row matches every
     * frozen snapshot field of the persisted intent (amount, currency, account, category,
     * occurred_at, note and the empty annotation set). A receipt with the same request identity
     * but any different snapshot field is [QuickEntryOneTapReceiptLookup.Conflict] and must never
     * settle the intent as COMMITTED.
     */
    fun findOneTapIntentReceiptLookup(
        ledgerId: LedgerId,
        requestId: RequestId,
        entryKind: QuickEntryKind,
    ): QuickEntryOneTapReceiptLookup =
        findOneTapIntentReceiptTransactionId(ledgerId, requestId, entryKind)
            ?.let { QuickEntryOneTapReceiptLookup.Matching(it) }
            ?: QuickEntryOneTapReceiptLookup.Absent

    /**
     * Looks up the real committed accounting receipt transaction id for a one-tap request id.
     * Implementations should return a transaction id only for a snapshot-equivalent receipt;
     * [findOneTapIntentReceiptLookup] additionally distinguishes a conflicting receipt.
     */
    fun findOneTapIntentReceiptTransactionId(
        ledgerId: LedgerId,
        requestId: RequestId,
        entryKind: QuickEntryKind,
    ): TransactionId? = null
}

sealed interface QuickEntryOneTapReceiptLookup {
    data class Matching(
        val transactionId: TransactionId,
    ) : QuickEntryOneTapReceiptLookup

    data object Conflict : QuickEntryOneTapReceiptLookup

    data object Absent : QuickEntryOneTapReceiptLookup
}

sealed interface QuickEntryOneTapOutcome {
    data class Committed(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapOutcome

    data class UnknownCommit(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapOutcome

    data class BlockedByUnresolvedIntent(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapOutcome

    data class NeedsEdit(
        val issues: List<QuickEntryTemplateIssue>,
    ) : QuickEntryOneTapOutcome

    data class Rejected(
        val violation: com.unifiedledger.domain.DomainViolation,
    ) : QuickEntryOneTapOutcome

    data class FailedDefinite(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapOutcome

    data class Failed(
        val message: String,
    ) : QuickEntryOneTapOutcome

    /** The frozen pending intent still needs an explicit manual confirmation before any write. */
    data class NeedsReconfirmation(
        val intent: QuickEntryOneTapIntent,
        val issues: List<QuickEntryTemplateIssue>,
    ) : QuickEntryOneTapOutcome

    /** The caller supplied an intent snapshot that does not match its persisted identity. */
    data class IdentityConflict(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapOutcome

    /** The user explicitly abandoned the frozen pending/unknown intent; the row is terminal. */
    data class Abandoned(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapOutcome
}

sealed interface QuickEntryOneTapRecheckOutcome {
    data class Committed(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapRecheckOutcome

    data class Unresolved(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapRecheckOutcome

    data class FailedDefinite(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapRecheckOutcome

    data class SnapshotConflict(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapRecheckOutcome

    data class Unavailable(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapRecheckOutcome

    /** The caller's intent id/request id/frozen snapshot does not match the persisted row. */
    data class IdentityConflict(
        val intent: QuickEntryOneTapIntent,
    ) : QuickEntryOneTapRecheckOutcome
}
