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
}
