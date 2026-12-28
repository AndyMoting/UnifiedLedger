package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrence
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlan
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.RecurringBillResult
import com.unifiedledger.domain.RecurringBillViolation
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlin.time.Instant

/*
 * B14 (T19) recurring bills application contracts.
 *
 * The pure schedule domain lives in ledger-domain/RecurringBillSchedule.kt. This file adds the
 * persistence-facing records, the cross-entry occurrence claim contracts, and the opt-in
 * auto-post authorization guards. No binary floating point is used anywhere: money is always
 * exact minor units plus an explicit currency precision.
 */

enum class RecurringBillOccurrenceClaimantKind {
    MANUAL,
    IMPORT,
    AUTO_POST,
}

enum class RecurringBillOccurrenceClaimState {
    CLAIMED,
    COMMITTED,
    RELEASED,
}

enum class RecurringBillOccurrenceLinkState {
    ACTIVE,
    REVOKED,
}

enum class RecurringBillOccurrenceLinkSource {
    MANUAL_CONFIRM,
    IMPORT_CONFIRM,
    AUTO_POST,
    MANUAL_LINK,
}

enum class RecurringBillEvidenceKind {
    AMOUNT_ONLY,
    DATE_AMOUNT,
    EXACT_REFERENCE,
    USER_PICK,
}

enum class RecurringBillMatchCandidateState {
    PENDING,
    ACCEPTED,
    REJECTED,
    STALE,
}

enum class RecurringBillDraftState {
    OPEN,
    CONSUMED,
    DISCARDED,
}

enum class RecurringBillAutoPostAttemptState {
    PENDING_DISPATCH,
    UNKNOWN_COMMIT,
    COMMITTED,
    FAILED_DEFINITE,
}

enum class RecurringBillClaimConflictReason {
    ALREADY_CLAIMED,
    ALREADY_LINKED,
    NOT_ELIGIBLE,
    REQUEST_CONFLICT,
}

enum class RecurringBillAutoPostGate {
    FIXED_AMOUNT_REQUIRED,
    CROSS_ENTRY_DEDUPE_PENDING,
    MANUAL_CONFLICT_REVIEW_PENDING,
}

enum class RecurringBillFailure {
    PLAN_NOT_FOUND,
    PLAN_ALREADY_EXISTS,
    REVISION_CONFLICT,
    INVALID_PLAN,
    AUTO_POST_REQUIRES_AUTHORIZATION,
    AUTO_POST_NOT_FIXED,
    CROSS_ENTRY_DEDUPE_NOT_READY,
    MANUAL_CONFLICT_REVIEW_NOT_READY,
    OCCURRENCE_NOT_FOUND,
    OCCURRENCE_NOT_REVIEWABLE,
    OCCURRENCE_ALREADY_LINKED,
    OCCURRENCE_CLAIM_CONFLICT,
    CANDIDATE_NOT_FOUND,
    CANDIDATE_NOT_REVIEWABLE,
    AMOUNT_ONLY_CANDIDATE_CANNOT_BE_ACCEPTED,
    LINK_NOT_FOUND,
    TRANSACTION_NOT_FOUND,
    TRANSACTION_NOT_EFFECTIVE,
    AMOUNT_OR_CURRENCY_MISMATCH,
    DRAFT_ALREADY_OPEN,
    AUTO_POST_NOT_ELIGIBLE,
    AUTO_POST_ATTEMPT_NOT_FOUND,
    AUTO_POST_COMMIT_REJECTED,
    AUTO_POST_SNAPSHOT_CONFLICT,
}

sealed interface RecurringBillOperationResult<out T> {
    data class Success<out T>(
        val value: T,
    ) : RecurringBillOperationResult<T>

    data class Rejected(
        val failure: RecurringBillFailure,
        val violation: RecurringBillViolation? = null,
    ) : RecurringBillOperationResult<Nothing>
}

/**
 * Revalidation snapshot carried into the claim gate for an auto-post confirmation. The claim
 * re-reads the occurrence and plan inside the same database transaction and refuses the insert
 * unless every expected field still matches the authorized revision.
 */
data class RecurringBillAutoPostGuard(
    val today: RecurringBillDate,
    val expectedPlanRevision: Int,
    val expectedAmountMinor: Long,
    val expectedCurrencyCode: String,
    val expectedCurrencyPrecision: Int,
    val expectedCategoryId: CategoryId,
    val expectedPaymentAccountId: AccountId,
)

/** Identity captured from a due-soon suggestion, not an authorization to post. */
data class RecurringBillSuggestionTarget(
    val occurrenceKey: RecurringBillOccurrenceKey,
    val scheduledDate: RecurringBillDate,
    val expectedPlanRevision: Int,
)

/**
 * The single cross-entry occurrence claim descriptor attached to manual, import, and auto-post
 * confirmations. The callers must pass a deterministic claim id for replay-stable crash recovery.
 */
data class RecurringBillOccurrenceClaimRef(
    val planId: RecurringBillPlanId,
    val occurrenceKey: RecurringBillOccurrenceKey,
    val claimantKind: RecurringBillOccurrenceClaimantKind,
    val claimId: String,
    val matchCandidateId: String? = null,
    val autoPostGuard: RecurringBillAutoPostGuard? = null,
    val suggestionTarget: RecurringBillSuggestionTarget? = null,
)

fun recurringBillSuggestionClaimRef(
    target: RecurringBillSuggestionTarget,
    requestId: RequestId,
): RecurringBillOccurrenceClaimRef =
    RecurringBillOccurrenceClaimRef(
        planId = target.occurrenceKey.planId,
        occurrenceKey = target.occurrenceKey,
        claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
        claimId = "recurring-bill-suggestion-claim:v1:" + requestId.value,
        suggestionTarget = target,
    )

fun recurringBillAutoPostRequestId(occurrenceKey: RecurringBillOccurrenceKey): RequestId = RequestId("recurring-bill-auto:v1:" + occurrenceKey.value)

fun recurringBillAutoPostClaimId(occurrenceKey: RecurringBillOccurrenceKey): String = "recurring-bill-auto-claim:v1:" + occurrenceKey.value

fun recurringBillAutoPostAttemptId(occurrenceKey: RecurringBillOccurrenceKey): String = "recurring-bill-auto-attempt:v1:" + occurrenceKey.value

fun recurringBillLinkId(claimId: String): String = "recurring-bill-link:v1:" + claimId

fun recurringBillManualLinkClaimId(
    occurrenceKey: RecurringBillOccurrenceKey,
    linkId: String,
): String = "recurring-bill-manual-link-claim:v1:" + occurrenceKey.value + ":" + linkId

fun recurringBillImportClaimId(requestId: RequestId): String = "recurring-bill-import-claim:v1:" + requestId.value

fun recurringBillImportClaimId(requestId: ImportRequestId): String = "recurring-bill-import-claim:v1:" + requestId.value

fun RecurringBillOccurrenceClaimantKind.defaultLinkSource(): RecurringBillOccurrenceLinkSource =
    when (this) {
        RecurringBillOccurrenceClaimantKind.MANUAL -> RecurringBillOccurrenceLinkSource.MANUAL_CONFIRM
        RecurringBillOccurrenceClaimantKind.IMPORT -> RecurringBillOccurrenceLinkSource.IMPORT_CONFIRM
        RecurringBillOccurrenceClaimantKind.AUTO_POST -> RecurringBillOccurrenceLinkSource.AUTO_POST
    }

fun recurringBillDateFromIso(value: String): RecurringBillDate {
    val parts = value.split("-")
    require(parts.size == 3) { "recurring bill date must be YYYY-MM-DD: $value" }
    return RecurringBillDate(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
}

fun LocalDate.toRecurringBillDate(): RecurringBillDate = RecurringBillDate(year, month.number, day)

fun RecurringBillDate.toLocalDate(): LocalDate = LocalDate(year, month, day)

fun recurringBillToday(clock: LedgerClock): RecurringBillDate = MonthlyBuckets.localDate(clock.now()).toRecurringBillDate()

fun recurringBillDayStart(date: RecurringBillDate): Instant = MonthlyBuckets.dayStart(date.toLocalDate())

data class RecurringBillPlanRevisionRecord(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val revision: Int,
    val cadence: RecurringBillCadence,
    val anchorDate: RecurringBillDate,
    val amountKind: RecurringBillAmountKind,
    val fixedAmount: Money?,
    val currency: CurrencyUnit,
    val handlingMode: RecurringBillHandlingMode,
    val autoPostAuthorized: Boolean,
    val paused: Boolean,
    val effectiveFrom: RecurringBillDate,
    val effectiveUntil: RecurringBillDate?,
    val paymentAccountId: AccountId,
    val categoryId: CategoryId,
    val note: String,
    val createdAt: Instant,
)

data class RecurringBillPlanRecord(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val name: String,
    val currentRevision: Int,
    val current: RecurringBillPlanRevisionRecord,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    fun toDomainPlan(): RecurringBillPlan {
        val created =
            RecurringBillPlan.create(
                planId = planId,
                ledgerId = ledgerId,
                cadence = current.cadence,
                anchorDate = current.anchorDate,
                amountKind = current.amountKind,
                fixedAmount = current.fixedAmount,
                handlingMode = current.handlingMode,
                autoPostAuthorized = current.autoPostAuthorized,
                paused = current.paused,
                revision = current.revision,
                effectiveFrom = current.effectiveFrom,
                effectiveUntil = current.effectiveUntil,
            )
        return when (created) {
            is RecurringBillResult.Success -> created.value
            is RecurringBillResult.Failure ->
                error("Stored recurring bill plan violates domain invariants: ${created.violation}")
        }
    }
}

data class RecurringBillOccurrenceRecord(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val key: RecurringBillOccurrenceKey,
    val scheduledDate: RecurringBillDate,
    val planRevision: Int,
    val stage: RecurringBillOccurrenceStage,
    val autoPostEligible: Boolean,
    val isOverdueNoBackfill: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
    /**
     * Pinned plan-revision cadence for legacy v1 rows, read from recurring_bill_plan_revision.
     * V2 keys encode cadence in the key itself. Null keeps pre-v48 construction compatible.
     */
    val pinnedCadence: RecurringBillCadence? = null,
    /**
     * Store-computed protection from trusted rows: any claim, an ACTIVE link, any auto-post
     * attempt, an OPEN draft, or a PENDING/ACCEPTED match candidate. Never inferred by callers.
     */
    val isProtected: Boolean = false,
) {
    fun toDomainOccurrence(): RecurringBillOccurrence =
        RecurringBillOccurrence(
            key = key,
            planId = planId,
            ledgerId = ledgerId,
            scheduledDate = scheduledDate,
            planRevision = planRevision,
            stage = stage,
            autoPostEligible = autoPostEligible,
            isOverdueNoBackfill = isOverdueNoBackfill,
            pinnedCadence = pinnedCadence,
            isProtected = isProtected,
        )
}

data class RecurringBillOccurrenceClaimRecord(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val claimId: String,
    val claimantKind: RecurringBillOccurrenceClaimantKind,
    val requestId: String,
    val state: RecurringBillOccurrenceClaimState,
    val resultingTransactionId: TransactionId?,
    val claimedAt: Instant,
    val updatedAt: Instant,
)

data class RecurringBillOccurrenceLinkRecord(
    val ledgerId: LedgerId,
    val linkId: String,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val transactionId: TransactionId,
    val state: RecurringBillOccurrenceLinkState,
    val source: RecurringBillOccurrenceLinkSource,
    val matchCandidateId: String?,
    val linkedAt: Instant,
    val revokedAt: Instant?,
)

data class RecurringBillMatchCandidateRecord(
    val ledgerId: LedgerId,
    val candidateId: String,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val transactionId: TransactionId?,
    val importCandidateId: String?,
    val evidenceKind: RecurringBillEvidenceKind,
    val state: RecurringBillMatchCandidateState,
    val evidenceRef: String?,
    val createdAt: Instant,
    val decidedAt: Instant?,
)

/** A suspected repeat of an already linked posting is a review hint, never a link command. */
const val RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX: String = "recurring-bill-settled-import-review:v1:"

val RecurringBillMatchCandidateRecord.isSettledImportReview: Boolean
    get() = evidenceRef?.startsWith(RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX) == true

data class RecurringBillDraftRecord(
    val ledgerId: LedgerId,
    val draftId: String,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val requestId: String,
    val amountMinor: Long?,
    val currency: CurrencyUnit,
    val categoryId: CategoryId,
    val paymentAccountId: AccountId,
    val occurredAt: Instant,
    val note: String,
    val state: RecurringBillDraftState,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    val amount: Money?
        get() = amountMinor?.let { Money.ofMinor(it, currency) }
}

data class RecurringBillReminderRecord(
    val ledgerId: LedgerId,
    val reminderId: String,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val remindedAt: Instant,
    val acknowledgedAt: Instant?,
    val createdAt: Instant,
)

data class RecurringBillAutoPostAttemptRecord(
    val ledgerId: LedgerId,
    val attemptId: String,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val requestId: String,
    val planRevision: Int,
    val state: RecurringBillAutoPostAttemptState,
    val transactionId: TransactionId?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class RecurringBillTransactionPosting(
    val accountId: String,
    val amountMinor: Long,
    val currencyCode: String,
    val currencyPrecision: Int,
)

data class RecurringBillAutoPostReadiness(
    val fixedAmountReady: Boolean,
    val crossEntryDedupeReady: Boolean,
    val manualConflictReviewReady: Boolean,
) {
    val ready: Boolean
        get() = fixedAmountReady && crossEntryDedupeReady && manualConflictReviewReady

    fun blockingGates(): Set<RecurringBillAutoPostGate> {
        val gates = mutableSetOf<RecurringBillAutoPostGate>()
        if (!fixedAmountReady) gates += RecurringBillAutoPostGate.FIXED_AMOUNT_REQUIRED
        if (!crossEntryDedupeReady) gates += RecurringBillAutoPostGate.CROSS_ENTRY_DEDUPE_PENDING
        if (!manualConflictReviewReady) gates += RecurringBillAutoPostGate.MANUAL_CONFLICT_REVIEW_PENDING
        return gates
    }
}

sealed interface RecurringBillOccurrenceClaimOutcome {
    data class Claimed(
        val claimId: String,
    ) : RecurringBillOccurrenceClaimOutcome

    data class Conflict(
        val reason: RecurringBillClaimConflictReason,
        val existing: RecurringBillOccurrenceClaimRecord?,
    ) : RecurringBillOccurrenceClaimOutcome

    data object OccurrenceNotFound : RecurringBillOccurrenceClaimOutcome
}

/**
 * Persistence port for recurring bill plans, occurrence lifecycle rows, match/link/draft/
 * reminder/attempt rows, and the atomic occurrence claim gate.
 */
interface RecurringBillPersistencePort {
    fun <T> transaction(block: () -> T): T

    fun loadPlan(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): RecurringBillPlanRecord?

    fun loadPlans(ledgerId: LedgerId): List<RecurringBillPlanRecord>

    fun insertPlan(plan: RecurringBillPlanRecord)

    fun insertPlanRevision(revision: RecurringBillPlanRevisionRecord)

    fun updatePlanHeader(plan: RecurringBillPlanRecord)

    fun loadPlanRevision(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        revision: Int,
    ): RecurringBillPlanRevisionRecord?

    fun loadOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceRecord?

    fun loadOccurrenceByKeyValue(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKeyValue: String,
    ): RecurringBillOccurrenceRecord?

    fun loadOccurrences(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): List<RecurringBillOccurrenceRecord>

    fun loadOccurrencesForLedger(ledgerId: LedgerId): List<RecurringBillOccurrenceRecord>

    fun insertOccurrence(occurrence: RecurringBillOccurrenceRecord)

    fun updateOccurrenceStage(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        stage: RecurringBillOccurrenceStage,
        autoPostEligible: Boolean,
        isOverdueNoBackfill: Boolean,
        updatedAt: Instant,
    ): Boolean

    /**
     * Persists only scheduled_date and live classification for one active occurrence, keeping its
     * persisted occurrence key and planRevision unchanged (F02 reschedule).
     */
    fun updateOccurrenceSchedule(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        scheduledDate: RecurringBillDate,
        stage: RecurringBillOccurrenceStage,
        autoPostEligible: Boolean,
        isOverdueNoBackfill: Boolean,
        updatedAt: Instant,
    ): Boolean

    /** Idempotently marks one occurrence superseded; the occurrence row itself is never deleted. */
    fun insertOccurrenceSupersession(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        supersededAt: Instant,
    ): Boolean

    fun isOccurrenceSuperseded(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): Boolean

    fun loadClaim(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceClaimRecord?

    fun loadClaimById(
        ledgerId: LedgerId,
        claimId: String,
    ): RecurringBillOccurrenceClaimRecord?

    fun claimRecurringBillOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimantKind: RecurringBillOccurrenceClaimantKind,
        requestId: String,
        claimId: String,
        claimedAt: Instant,
        autoPostGuard: RecurringBillAutoPostGuard? = null,
    ): RecurringBillOccurrenceClaimOutcome

    fun settleRecurringBillOccurrenceClaim(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimId: String,
        transactionId: TransactionId,
        linkId: String,
        linkSource: RecurringBillOccurrenceLinkSource,
        matchCandidateId: String?,
        settledAt: Instant,
    ): Boolean

    fun deleteRecurringBillOccurrenceClaim(
        ledgerId: LedgerId,
        claimId: String,
    ): Boolean

    fun loadActiveLinkForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceLinkRecord?

    fun loadActiveLinkForTransaction(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): RecurringBillOccurrenceLinkRecord?

    fun loadLinksForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillOccurrenceLinkRecord>

    fun loadLink(
        ledgerId: LedgerId,
        linkId: String,
    ): RecurringBillOccurrenceLinkRecord?

    fun revokeLink(
        ledgerId: LedgerId,
        linkId: String,
        revokedAt: Instant,
    ): Boolean

    fun loadMatchCandidate(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillMatchCandidateRecord?

    fun loadMatchCandidatesForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillMatchCandidateRecord>

    fun loadAcceptedMatchCandidateForImport(
        ledgerId: LedgerId,
        importCandidateId: String,
    ): RecurringBillMatchCandidateRecord?

    fun insertMatchCandidate(candidate: RecurringBillMatchCandidateRecord)

    fun updateMatchCandidateState(
        ledgerId: LedgerId,
        candidateId: String,
        state: RecurringBillMatchCandidateState,
        decidedAt: Instant,
        transactionId: TransactionId?,
    ): Boolean

    fun rejectPendingMatchCandidates(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        decidedAt: Instant,
    ): Boolean

    /**
     * Demotes a released link's match candidate (by id) and any ACCEPTED candidate bound to the
     * same occurrence and transaction to STALE, clearing transaction_id and stamping decided_at
     * while retaining the audit rows (F01 release/unlink cleanup).
     */
    fun releaseRecurringBillMatchCandidates(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        transactionId: TransactionId,
        matchCandidateId: String?,
        decidedAt: Instant,
    ): Boolean

    /**
     * Demotes every PENDING/ACCEPTED match candidate bound to a voided transaction to STALE,
     * clearing transaction_id and stamping decided_at while retaining the audit rows.
     */
    fun staleRecurringBillMatchCandidatesForTransaction(
        ledgerId: LedgerId,
        transactionId: TransactionId,
        decidedAt: Instant,
    ): Boolean

    /** Binds a PENDING/ACCEPTED match candidate to the formal transaction created on confirm. */
    fun updateMatchCandidateTransaction(
        ledgerId: LedgerId,
        candidateId: String,
        transactionId: TransactionId,
    ): Boolean

    fun loadOpenDraft(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillDraftRecord?

    fun insertDraft(draft: RecurringBillDraftRecord)

    fun updateDraftState(
        ledgerId: LedgerId,
        draftId: String,
        state: RecurringBillDraftState,
        updatedAt: Instant,
    ): Boolean

    fun loadReminders(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillReminderRecord>

    fun insertReminder(reminder: RecurringBillReminderRecord)

    fun loadAutoPostAttempt(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostAttemptRecord?

    fun insertAutoPostAttempt(attempt: RecurringBillAutoPostAttemptRecord): Boolean

    fun updateAutoPostAttempt(
        ledgerId: LedgerId,
        attemptId: String,
        state: RecurringBillAutoPostAttemptState,
        transactionId: TransactionId?,
        updatedAt: Instant,
    ): Boolean

    fun loadAutoPostReadiness(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): RecurringBillAutoPostReadiness

    fun loadEffectiveTransactionPostings(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<RecurringBillTransactionPosting>

    fun isTransactionEffective(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): Boolean
}
