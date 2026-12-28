package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlan
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.RecurringBillResult
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.generateRecurringBillOccurrences
import kotlin.time.Instant

/*
 * B14 (T19) recurring bills use cases: plan revisioning, deterministic occurrence wake,
 * explicit existing-transaction linking/unlinking, draft and skip handling, match review
 * decisions, and the opt-in auto-post path that always commits through the ordinary manual
 * expense commit port and the cross-entry occurrence claim gate.
 */

data class RecurringBillPlanInput(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val name: String,
    val cadence: RecurringBillCadence,
    val anchorDate: RecurringBillDate,
    val amountKind: RecurringBillAmountKind,
    val fixedAmount: Money? = null,
    val currency: CurrencyUnit,
    val handlingMode: RecurringBillHandlingMode = RecurringBillHandlingMode.REMIND_ONLY,
    val autoPostAuthorized: Boolean = false,
    val paused: Boolean = false,
    val effectiveFrom: RecurringBillDate = anchorDate,
    val effectiveUntil: RecurringBillDate? = null,
    val paymentAccountId: AccountId,
    val categoryId: CategoryId,
    val note: String = "",
)

data class SetRecurringBillAutoPostAuthorizationRequest(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val expectedRevision: Int,
    val authorized: Boolean,
)

data class RefreshRecurringBillOccurrencesRequest(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val windowStart: RecurringBillDate,
    val windowEnd: RecurringBillDate,
    val today: RecurringBillDate? = null,
)

data class LinkRecurringBillOccurrenceRequest(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val occurrenceKey: RecurringBillOccurrenceKey,
    val transactionId: TransactionId,
    val linkId: String? = null,
    val matchCandidateId: String? = null,
    val requestId: RequestId? = null,
)

data class UnlinkRecurringBillOccurrenceRequest(
    val ledgerId: LedgerId,
    val linkId: String? = null,
    val planId: RecurringBillPlanId? = null,
    val occurrenceKey: RecurringBillOccurrenceKey? = null,
)

data class CreateRecurringBillDraftRequest(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val occurrenceKey: RecurringBillOccurrenceKey,
    val draftId: String,
    val requestId: String,
)

data class SkipRecurringBillOccurrenceRequest(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val occurrenceKey: RecurringBillOccurrenceKey,
)

data class RecordRecurringBillReminderRequest(
    val ledgerId: LedgerId,
    val reminderId: String,
    val planId: RecurringBillPlanId,
    val occurrenceKey: RecurringBillOccurrenceKey,
    val remindedAt: Instant? = null,
)

data class RecurringBillOccurrenceLinkOutcome(
    val occurrence: RecurringBillOccurrenceRecord,
    val link: RecurringBillOccurrenceLinkRecord,
)

data class RecurringBillOccurrenceView(
    val occurrence: RecurringBillOccurrenceRecord,
    val planName: String,
    val revision: RecurringBillPlanRevisionRecord,
    val candidates: List<RecurringBillMatchCandidateRecord>,
    val links: List<RecurringBillOccurrenceLinkRecord>,
    val openDraft: RecurringBillDraftRecord?,
    val autoPostAttempt: RecurringBillAutoPostAttemptRecord?,
)

data class RecurringBillOverview(
    val ledgerId: LedgerId,
    val plans: List<RecurringBillPlanRecord>,
    val occurrences: List<RecurringBillOccurrenceView>,
)

sealed interface RecurringBillAutoPostResult {
    data class Committed(
        val transactionId: TransactionId,
        val recovered: Boolean,
    ) : RecurringBillAutoPostResult

    data class FrozenUnknownCommit(
        val requestId: RequestId,
    ) : RecurringBillAutoPostResult

    data class ClaimConflict(
        val claim: RecurringBillOccurrenceClaimRef,
    ) : RecurringBillAutoPostResult

    data class Rejected(
        val failure: RecurringBillFailure,
        val violation: DomainViolation? = null,
    ) : RecurringBillAutoPostResult
}

class CreateRecurringBillPlan(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(input: RecurringBillPlanInput): RecurringBillOperationResult<RecurringBillPlanRecord> {
        if (input.autoPostAuthorized || input.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_REQUIRES_AUTHORIZATION)
        }
        val invalid = validatePlanFields(input, input.handlingMode, false, 1)
        if (invalid != null) return invalid
        val created =
            RecurringBillPlan.create(
                planId = input.planId,
                ledgerId = input.ledgerId,
                cadence = input.cadence,
                anchorDate = input.anchorDate,
                amountKind = input.amountKind,
                fixedAmount = input.fixedAmount,
                handlingMode = input.handlingMode,
                autoPostAuthorized = false,
                paused = input.paused,
                revision = 1,
                effectiveFrom = input.effectiveFrom,
                effectiveUntil = input.effectiveUntil,
            )
        when (created) {
            is RecurringBillResult.Failure ->
                return RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN, created.violation)
            is RecurringBillResult.Success -> Unit
        }
        val now = clock.now()
        val revision =
            revisionRecord(
                input = input,
                revision = 1,
                handlingMode = input.handlingMode,
                autoPostAuthorized = false,
                createdAt = now,
            )
        val plan =
            RecurringBillPlanRecord(
                ledgerId = input.ledgerId,
                planId = input.planId,
                name = input.name,
                currentRevision = 1,
                current = revision,
                createdAt = now,
                updatedAt = now,
            )
        return store.transaction {
            if (store.loadPlan(input.ledgerId, input.planId) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.PLAN_ALREADY_EXISTS)
            }
            store.insertPlan(plan)
            store.insertPlanRevision(revision)
            RecurringBillOperationResult.Success(plan)
        }
    }

    private fun validatePlanFields(
        input: RecurringBillPlanInput,
        handlingMode: RecurringBillHandlingMode,
        autoPostAuthorized: Boolean,
        revision: Int,
    ): RecurringBillOperationResult.Rejected? {
        if (input.name.isBlank()) return RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN)
        val fixed = input.fixedAmount
        if (fixed != null && fixed.currency != input.currency) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN)
        }
        if (input.amountKind == RecurringBillAmountKind.FIXED && fixed == null) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN)
        }
        val created =
            RecurringBillPlan.create(
                planId = input.planId,
                ledgerId = input.ledgerId,
                cadence = input.cadence,
                anchorDate = input.anchorDate,
                amountKind = input.amountKind,
                fixedAmount = fixed,
                handlingMode = handlingMode,
                autoPostAuthorized = autoPostAuthorized,
                paused = input.paused,
                revision = revision,
                effectiveFrom = input.effectiveFrom,
                effectiveUntil = input.effectiveUntil,
            )
        return when (created) {
            is RecurringBillResult.Success -> null
            is RecurringBillResult.Failure ->
                RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN, created.violation)
        }
    }

    private fun revisionRecord(
        input: RecurringBillPlanInput,
        revision: Int,
        handlingMode: RecurringBillHandlingMode,
        autoPostAuthorized: Boolean,
        createdAt: Instant,
    ): RecurringBillPlanRevisionRecord =
        RecurringBillPlanRevisionRecord(
            ledgerId = input.ledgerId,
            planId = input.planId,
            revision = revision,
            cadence = input.cadence,
            anchorDate = input.anchorDate,
            amountKind = input.amountKind,
            fixedAmount = input.fixedAmount,
            currency = input.currency,
            handlingMode = handlingMode,
            autoPostAuthorized = autoPostAuthorized,
            paused = input.paused,
            effectiveFrom = input.effectiveFrom,
            effectiveUntil = input.effectiveUntil,
            paymentAccountId = input.paymentAccountId,
            categoryId = input.categoryId,
            note = input.note,
            createdAt = createdAt,
        )
}

class UpdateRecurringBillPlan(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        input: RecurringBillPlanInput,
        expectedRevision: Int,
    ): RecurringBillOperationResult<RecurringBillPlanRecord> {
        if (input.autoPostAuthorized || input.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_REQUIRES_AUTHORIZATION)
        }
        return store.transaction {
            val existing =
                store.loadPlan(input.ledgerId, input.planId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.PLAN_NOT_FOUND)
            if (existing.currentRevision != expectedRevision) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.REVISION_CONFLICT)
            }
            val failure = validateUpdatedFields(input, expectedRevision + 1)
            if (failure != null) return@transaction failure
            val now = clock.now()
            val revision =
                RecurringBillPlanRevisionRecord(
                    ledgerId = input.ledgerId,
                    planId = input.planId,
                    revision = expectedRevision + 1,
                    cadence = input.cadence,
                    anchorDate = input.anchorDate,
                    amountKind = input.amountKind,
                    fixedAmount = input.fixedAmount,
                    currency = input.currency,
                    handlingMode = input.handlingMode,
                    autoPostAuthorized = false,
                    paused = input.paused,
                    effectiveFrom = input.effectiveFrom,
                    effectiveUntil = input.effectiveUntil,
                    paymentAccountId = input.paymentAccountId,
                    categoryId = input.categoryId,
                    note = input.note,
                    createdAt = now,
                )
            val updated =
                existing.copy(
                    name = input.name,
                    currentRevision = revision.revision,
                    current = revision,
                    updatedAt = now,
                )
            store.insertPlanRevision(revision)
            store.updatePlanHeader(updated)
            RecurringBillOperationResult.Success(updated)
        }
    }

    private fun validateUpdatedFields(
        input: RecurringBillPlanInput,
        revision: Int,
    ): RecurringBillOperationResult.Rejected? {
        if (input.name.isBlank()) return RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN)
        val fixed = input.fixedAmount
        if (fixed != null && fixed.currency != input.currency) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN)
        }
        val created =
            RecurringBillPlan.create(
                planId = input.planId,
                ledgerId = input.ledgerId,
                cadence = input.cadence,
                anchorDate = input.anchorDate,
                amountKind = input.amountKind,
                fixedAmount = fixed,
                handlingMode = input.handlingMode,
                autoPostAuthorized = false,
                paused = input.paused,
                revision = revision,
                effectiveFrom = input.effectiveFrom,
                effectiveUntil = input.effectiveUntil,
            )
        return when (created) {
            is RecurringBillResult.Success -> null
            is RecurringBillResult.Failure ->
                RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN, created.violation)
        }
    }
}

class SetRecurringBillAutoPostAuthorization(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: SetRecurringBillAutoPostAuthorizationRequest,
    ): RecurringBillOperationResult<RecurringBillPlanRecord> = execute(request.ledgerId, request.planId, request.expectedRevision, request.authorized)

    fun execute(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        expectedRevision: Int,
        authorized: Boolean,
    ): RecurringBillOperationResult<RecurringBillPlanRecord> =
        store.transaction {
            val existing =
                store.loadPlan(ledgerId, planId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.PLAN_NOT_FOUND)
            if (existing.currentRevision != expectedRevision) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.REVISION_CONFLICT)
            }
            val current = existing.current
            if (authorized) {
                val gateFailure = authorizationGateFailure(ledgerId, planId, current)
                if (gateFailure != null) return@transaction gateFailure
            }
            val nextHandling =
                when {
                    authorized -> RecurringBillHandlingMode.AUTO_POST_AUTHORIZED
                    current.handlingMode == RecurringBillHandlingMode.DRAFT -> RecurringBillHandlingMode.DRAFT
                    else -> RecurringBillHandlingMode.REMIND_ONLY
                }
            val nextRevision = existing.currentRevision + 1
            val created =
                RecurringBillPlan.create(
                    planId = planId,
                    ledgerId = ledgerId,
                    cadence = current.cadence,
                    anchorDate = current.anchorDate,
                    amountKind = current.amountKind,
                    fixedAmount = current.fixedAmount,
                    handlingMode = nextHandling,
                    autoPostAuthorized = authorized,
                    paused = current.paused,
                    revision = nextRevision,
                    effectiveFrom = current.effectiveFrom,
                    effectiveUntil = current.effectiveUntil,
                )
            when (created) {
                is RecurringBillResult.Failure ->
                    return@transaction RecurringBillOperationResult.Rejected(
                        RecurringBillFailure.INVALID_PLAN,
                        created.violation,
                    )
                is RecurringBillResult.Success -> Unit
            }
            val now = clock.now()
            val revision =
                current.copy(
                    revision = nextRevision,
                    handlingMode = nextHandling,
                    autoPostAuthorized = authorized,
                    createdAt = now,
                )
            val updated =
                existing.copy(
                    currentRevision = nextRevision,
                    current = revision,
                    updatedAt = now,
                )
            store.insertPlanRevision(revision)
            store.updatePlanHeader(updated)
            RecurringBillOperationResult.Success(updated)
        }

    private fun authorizationGateFailure(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        current: RecurringBillPlanRevisionRecord,
    ): RecurringBillOperationResult.Rejected? {
        val fixed = current.fixedAmount
        if (current.amountKind != RecurringBillAmountKind.FIXED || fixed == null || fixed.minorUnits <= 0L) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_FIXED)
        }
        if (current.paused) return RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE)
        val readiness = store.loadAutoPostReadiness(ledgerId, planId)
        if (!readiness.fixedAmountReady) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_FIXED)
        }
        if (!readiness.crossEntryDedupeReady) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.CROSS_ENTRY_DEDUPE_NOT_READY)
        }
        if (!readiness.manualConflictReviewReady) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.MANUAL_CONFLICT_REVIEW_NOT_READY)
        }
        return null
    }
}

class RefreshRecurringBillOccurrences(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: RefreshRecurringBillOccurrencesRequest,
    ): RecurringBillOperationResult<List<RecurringBillOccurrenceRecord>> =
        store.transaction {
            val planRecord =
                store.loadPlan(request.ledgerId, request.planId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.PLAN_NOT_FOUND)
            val domainPlan = planRecord.toDomainPlan()
            val existing = store.loadOccurrences(request.ledgerId, request.planId)
            val generated =
                generateRecurringBillOccurrences(
                    plan = domainPlan,
                    existingOccurrences = existing.map { it.toDomainOccurrence() },
                    windowStart = request.windowStart,
                    windowEnd = request.windowEnd,
                    today = request.today ?: recurringBillToday(clock),
                )
            val result =
                when (generated) {
                    is RecurringBillResult.Failure ->
                        return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.INVALID_PLAN, generated.violation)
                    is RecurringBillResult.Success -> generated.value
                }
            val now = clock.now()
            for (occurrence in result.newOccurrences) {
                store.insertOccurrence(
                    RecurringBillOccurrenceRecord(
                        ledgerId = occurrence.ledgerId,
                        planId = occurrence.planId,
                        key = occurrence.key,
                        scheduledDate = occurrence.scheduledDate,
                        planRevision = occurrence.planRevision,
                        stage = occurrence.stage,
                        autoPostEligible = occurrence.autoPostEligible,
                        isOverdueNoBackfill = occurrence.isOverdueNoBackfill,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }
            for (updated in result.updatedExistingOccurrences) {
                check(
                    store.updateOccurrenceSchedule(
                        ledgerId = updated.ledgerId,
                        planId = updated.planId,
                        occurrenceKey = updated.key,
                        scheduledDate = updated.scheduledDate,
                        stage = updated.stage,
                        autoPostEligible = updated.autoPostEligible,
                        isOverdueNoBackfill = updated.isOverdueNoBackfill,
                        updatedAt = now,
                    ),
                ) { "Recurring bill occurrence missing during reschedule refresh" }
            }
            for (superseded in result.supersededExistingOccurrences) {
                store.insertOccurrenceSupersession(
                    ledgerId = superseded.ledgerId,
                    planId = superseded.planId,
                    occurrenceKey = superseded.key,
                    supersededAt = now,
                )
            }
            RecurringBillOperationResult.Success(store.loadOccurrences(request.ledgerId, request.planId))
        }
}

class LinkRecurringBillOccurrence(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: LinkRecurringBillOccurrenceRequest,
    ): RecurringBillOperationResult<RecurringBillOccurrenceLinkOutcome> =
        store.transaction {
            val ledgerId = request.ledgerId
            val key = request.occurrenceKey
            if (key.ledgerId != ledgerId || key.planId != request.planId) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            }
            val occurrence =
                store.loadOccurrence(ledgerId, request.planId, key)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            if (occurrence.stage in terminalOccurrenceStages) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_REVIEWABLE)
            }
            val plan =
                store.loadPlan(ledgerId, request.planId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.PLAN_NOT_FOUND)
            val candidateFailure = validateCandidateForLink(request, key)
            if (candidateFailure != null) return@transaction candidateFailure
            if (store.loadActiveLinkForOccurrence(ledgerId, request.planId, key) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_ALREADY_LINKED)
            }
            if (store.loadActiveLinkForTransaction(ledgerId, request.transactionId) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_ALREADY_LINKED)
            }
            if (store.loadClaim(ledgerId, request.planId, key) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_CLAIM_CONFLICT)
            }
            if (!store.isTransactionEffective(ledgerId, request.transactionId)) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.TRANSACTION_NOT_EFFECTIVE)
            }
            val postings = store.loadEffectiveTransactionPostings(ledgerId, request.transactionId)
            if (postings.isEmpty()) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.TRANSACTION_NOT_FOUND)
            }
            if (!recurringBillPostingsMatchRevision(postings, plan.current)) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.AMOUNT_OR_CURRENCY_MISMATCH)
            }
            val now = clock.now()
            val explicitLinkId = request.linkId
            if (explicitLinkId != null && store.loadLink(ledgerId, explicitLinkId) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_ALREADY_LINKED)
            }
            val baseLinkId =
                explicitLinkId ?: "recurring-bill-link:v1:${key.value}:${request.transactionId.value}"
            val linkId =
                if (explicitLinkId == null && store.loadLink(ledgerId, baseLinkId) != null) {
                    baseLinkId + ":r" + (store.loadLinksForOccurrence(ledgerId, request.planId, key).size + 1)
                } else {
                    baseLinkId
                }
            val claimId = recurringBillManualLinkClaimId(key, linkId)
            val claim =
                store.claimRecurringBillOccurrence(
                    ledgerId = ledgerId,
                    planId = request.planId,
                    occurrenceKey = key,
                    claimantKind = RecurringBillOccurrenceClaimantKind.MANUAL,
                    requestId = request.requestId?.value ?: linkId,
                    claimId = claimId,
                    claimedAt = now,
                    autoPostGuard = null,
                )
            if (claim !is RecurringBillOccurrenceClaimOutcome.Claimed) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_CLAIM_CONFLICT)
            }
            val settled =
                store.settleRecurringBillOccurrenceClaim(
                    ledgerId = ledgerId,
                    planId = request.planId,
                    occurrenceKey = key,
                    claimId = claim.claimId,
                    transactionId = request.transactionId,
                    linkId = linkId,
                    linkSource = RecurringBillOccurrenceLinkSource.MANUAL_LINK,
                    matchCandidateId = request.matchCandidateId,
                    settledAt = now,
                )
            check(settled) { "Recurring bill link settle failed after a successful claim" }
            if (request.matchCandidateId != null) {
                check(
                    store.updateMatchCandidateState(
                        ledgerId = ledgerId,
                        candidateId = request.matchCandidateId,
                        state = RecurringBillMatchCandidateState.ACCEPTED,
                        decidedAt = now,
                        transactionId = request.transactionId,
                    ),
                ) { "Recurring bill match candidate disappeared during explicit link" }
            }
            store.rejectPendingMatchCandidates(ledgerId, request.planId, key, now)
            val updatedOccurrence =
                store.loadOccurrence(ledgerId, request.planId, key)
                    ?: error("Recurring bill occurrence disappeared during explicit link")
            val link =
                store.loadActiveLinkForOccurrence(ledgerId, request.planId, key)
                    ?: error("Recurring bill active link missing after commit")
            RecurringBillOperationResult.Success(
                RecurringBillOccurrenceLinkOutcome(occurrence = updatedOccurrence, link = link),
            )
        }

    private fun validateCandidateForLink(
        request: LinkRecurringBillOccurrenceRequest,
        key: RecurringBillOccurrenceKey,
    ): RecurringBillOperationResult.Rejected? {
        val candidateId = request.matchCandidateId ?: return null
        val candidate =
            store.loadMatchCandidate(request.ledgerId, candidateId)
                ?: return RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_FOUND)
        if (candidate.planId != request.planId || candidate.occurrenceKey != key.value) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_FOUND)
        }
        if (candidate.isSettledImportReview) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
        }
        if (candidate.evidenceKind == RecurringBillEvidenceKind.AMOUNT_ONLY) {
            return RecurringBillOperationResult.Rejected(
                RecurringBillFailure.AMOUNT_ONLY_CANDIDATE_CANNOT_BE_ACCEPTED,
            )
        }
        if (candidate.state == RecurringBillMatchCandidateState.REJECTED ||
            candidate.state == RecurringBillMatchCandidateState.STALE
        ) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
        }
        val alreadyAccepted =
            store
                .loadMatchCandidatesForOccurrence(request.ledgerId, request.planId, key)
                .any { it.candidateId != candidateId && it.state == RecurringBillMatchCandidateState.ACCEPTED }
        if (alreadyAccepted) {
            return RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
        }
        return null
    }
}

val terminalOccurrenceStages: Set<RecurringBillOccurrenceStage> =
    setOf(
        RecurringBillOccurrenceStage.LINKED_CONFIRMED,
        RecurringBillOccurrenceStage.SKIPPED,
        RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
    )

fun recurringBillPostingsMatchRevision(
    postings: List<RecurringBillTransactionPosting>,
    revision: RecurringBillPlanRevisionRecord,
): Boolean {
    val matchingCurrency =
        postings.filter {
            it.currencyCode == revision.currency.code &&
                it.currencyPrecision == revision.currency.precision
        }
    if (matchingCurrency.isEmpty()) return false
    if (revision.amountKind != RecurringBillAmountKind.FIXED) {
        return matchingCurrency.any { it.amountMinor != 0L }
    }
    val fixedAmount = revision.fixedAmount ?: return false
    if (fixedAmount.minorUnits <= 0L) return false
    val expected = fixedAmount.minorUnits
    val magnitudeMatches =
        matchingCurrency.filter { posting ->
            val absolute = recurringBillAbsoluteMinor(posting.amountMinor)
            absolute != null && absolute == expected
        }
    if (magnitudeMatches.isEmpty()) return false
    val paymentLegs = matchingCurrency.filter { it.accountId == revision.paymentAccountId.value }
    if (paymentLegs.isNotEmpty()) {
        val paymentMatches =
            paymentLegs.any { posting ->
                val absolute = recurringBillAbsoluteMinor(posting.amountMinor)
                absolute != null && absolute == expected
            }
        if (!paymentMatches) return false
    }
    return true
}

private fun recurringBillAbsoluteMinor(value: Long): Long? =
    when {
        value == Long.MIN_VALUE -> null
        value < 0L -> -value
        else -> value
    }

class UnlinkRecurringBillOccurrence(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: UnlinkRecurringBillOccurrenceRequest,
    ): RecurringBillOperationResult<RecurringBillOccurrenceLinkOutcome> =
        store.transaction {
            val link =
                loadTargetLink(request)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.LINK_NOT_FOUND)
            if (link.state != RecurringBillOccurrenceLinkState.ACTIVE) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.LINK_NOT_FOUND)
            }
            val occurrence =
                store.loadOccurrenceByKeyValue(request.ledgerId, link.planId, link.occurrenceKey)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            val now = clock.now()
            RecurringBillOperationResult.Success(
                releaseRecurringBillOccurrenceLink(
                    store = store,
                    link = link,
                    occurrence = occurrence,
                    releasedAt = now,
                    today = recurringBillToday(clock),
                ),
            )
        }

    private fun loadTargetLink(request: UnlinkRecurringBillOccurrenceRequest): RecurringBillOccurrenceLinkRecord? {
        val linkId = request.linkId
        if (linkId != null) return store.loadLink(request.ledgerId, linkId)
        val planId = request.planId ?: return null
        val key = request.occurrenceKey ?: return null
        val active = store.loadActiveLinkForOccurrence(request.ledgerId, planId, key) ?: return null
        return store.loadLink(request.ledgerId, active.linkId)
    }
}

/**
 * Shared release semantics for explicit unlink and import-session undo: revoke the ACTIVE link
 * (history row is never deleted), delete the corresponding COMMITTED occurrence claim, and return
 * the occurrence to manual review for the current date and plan handling mode with
 * autoPostEligible = false and isOverdueNoBackfill = overdue. The released link's accepted match
 * candidate (and any ACCEPTED candidate bound to the same occurrence + transaction) is demoted to
 * STALE with transaction_id cleared, so the retained audit row neither blocks reimport/relink nor
 * keeps the occurrence protected as manual-conflict review.
 */
fun releaseRecurringBillOccurrenceLink(
    store: RecurringBillPersistencePort,
    link: RecurringBillOccurrenceLinkRecord,
    occurrence: RecurringBillOccurrenceRecord,
    releasedAt: Instant,
    today: RecurringBillDate,
): RecurringBillOccurrenceLinkOutcome {
    check(link.state == RecurringBillOccurrenceLinkState.ACTIVE) {
        "Recurring bill link is not active during release"
    }
    check(store.revokeLink(link.ledgerId, link.linkId, releasedAt)) {
        "Recurring bill link missing during release"
    }
    val claim = store.loadClaim(link.ledgerId, link.planId, occurrence.key)
    if (claim != null &&
        claim.state == RecurringBillOccurrenceClaimState.COMMITTED &&
        claim.resultingTransactionId == link.transactionId
    ) {
        store.deleteRecurringBillOccurrenceClaim(link.ledgerId, claim.claimId)
    }
    store.releaseRecurringBillMatchCandidates(
        ledgerId = link.ledgerId,
        planId = link.planId,
        occurrenceKey = occurrence.key,
        transactionId = link.transactionId,
        matchCandidateId = link.matchCandidateId,
        decidedAt = releasedAt,
    )
    val plan = store.loadPlan(link.ledgerId, link.planId)?.current
    val overdue = occurrence.scheduledDate < today
    val dueToday = occurrence.scheduledDate == today
    val stage =
        when {
            overdue -> RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW
            dueToday && plan?.handlingMode == RecurringBillHandlingMode.DRAFT -> RecurringBillOccurrenceStage.DRAFT_READY
            dueToday -> RecurringBillOccurrenceStage.DUE_REMINDER
            else -> RecurringBillOccurrenceStage.UPCOMING
        }
    val autoPostEligible = false
    check(
        store.updateOccurrenceStage(
            ledgerId = occurrence.ledgerId,
            planId = occurrence.planId,
            occurrenceKey = occurrence.key,
            stage = stage,
            autoPostEligible = autoPostEligible,
            isOverdueNoBackfill = overdue,
            updatedAt = releasedAt,
        ),
    ) { "Recurring bill occurrence missing during release" }
    val updatedOccurrence =
        occurrence.copy(
            stage = stage,
            autoPostEligible = autoPostEligible,
            isOverdueNoBackfill = overdue,
            updatedAt = releasedAt,
        )
    val revoked = link.copy(state = RecurringBillOccurrenceLinkState.REVOKED, revokedAt = releasedAt)
    return RecurringBillOccurrenceLinkOutcome(occurrence = updatedOccurrence, link = revoked)
}

class CreateRecurringBillDraft(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: CreateRecurringBillDraftRequest,
    ): RecurringBillOperationResult<RecurringBillDraftRecord> =
        store.transaction {
            val key = request.occurrenceKey
            val occurrence =
                store.loadOccurrence(request.ledgerId, request.planId, key)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            if (occurrence.stage in terminalOccurrenceStages) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_REVIEWABLE)
            }
            if (store.loadActiveLinkForOccurrence(request.ledgerId, request.planId, key) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_ALREADY_LINKED)
            }
            if (store.loadOpenDraft(request.ledgerId, request.planId, key) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.DRAFT_ALREADY_OPEN)
            }
            val plan =
                store.loadPlan(request.ledgerId, request.planId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.PLAN_NOT_FOUND)
            val revision = plan.current
            val now = clock.now()
            val draft =
                RecurringBillDraftRecord(
                    ledgerId = request.ledgerId,
                    draftId = request.draftId,
                    planId = request.planId,
                    occurrenceKey = key.value,
                    requestId = request.requestId,
                    amountMinor = revision.fixedAmount?.minorUnits,
                    currency = revision.currency,
                    categoryId = revision.categoryId,
                    paymentAccountId = revision.paymentAccountId,
                    occurredAt = recurringBillDayStart(occurrence.scheduledDate),
                    note = revision.note,
                    state = RecurringBillDraftState.OPEN,
                    createdAt = now,
                    updatedAt = now,
                )
            store.insertDraft(draft)
            check(
                store.updateOccurrenceStage(
                    ledgerId = request.ledgerId,
                    planId = request.planId,
                    occurrenceKey = key,
                    stage = RecurringBillOccurrenceStage.DRAFT_READY,
                    autoPostEligible = false,
                    isOverdueNoBackfill = occurrence.isOverdueNoBackfill,
                    updatedAt = now,
                ),
            ) { "Recurring bill occurrence missing while creating draft" }
            RecurringBillOperationResult.Success(draft)
        }
}

class SkipRecurringBillOccurrence(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: SkipRecurringBillOccurrenceRequest,
    ): RecurringBillOperationResult<RecurringBillOccurrenceRecord> =
        store.transaction {
            val key = request.occurrenceKey
            val occurrence =
                store.loadOccurrence(request.ledgerId, request.planId, key)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            if (occurrence.stage in terminalOccurrenceStages) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_REVIEWABLE)
            }
            if (store.loadActiveLinkForOccurrence(request.ledgerId, request.planId, key) != null) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_ALREADY_LINKED)
            }
            val now = clock.now()
            val openDraft = store.loadOpenDraft(request.ledgerId, request.planId, key)
            if (openDraft != null) {
                store.updateDraftState(
                    request.ledgerId,
                    openDraft.draftId,
                    RecurringBillDraftState.DISCARDED,
                    now,
                )
            }
            check(
                store.updateOccurrenceStage(
                    ledgerId = request.ledgerId,
                    planId = request.planId,
                    occurrenceKey = key,
                    stage = RecurringBillOccurrenceStage.SKIPPED,
                    autoPostEligible = false,
                    isOverdueNoBackfill = occurrence.isOverdueNoBackfill,
                    updatedAt = now,
                ),
            ) { "Recurring bill occurrence missing while skipping" }
            RecurringBillOperationResult.Success(
                occurrence.copy(
                    stage = RecurringBillOccurrenceStage.SKIPPED,
                    autoPostEligible = false,
                    updatedAt = now,
                ),
            )
        }
}

class RecordRecurringBillReminder(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun execute(
        request: RecordRecurringBillReminderRequest,
    ): RecurringBillOperationResult<RecurringBillReminderRecord> =
        store.transaction {
            val occurrence =
                store.loadOccurrence(request.ledgerId, request.planId, request.occurrenceKey)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            val now = clock.now()
            val reminder =
                RecurringBillReminderRecord(
                    ledgerId = request.ledgerId,
                    reminderId = request.reminderId,
                    planId = request.planId,
                    occurrenceKey = occurrence.key.value,
                    remindedAt = request.remindedAt ?: now,
                    acknowledgedAt = null,
                    createdAt = now,
                )
            store.insertReminder(reminder)
            RecurringBillOperationResult.Success(reminder)
        }
}

class DecideRecurringBillMatchCandidate(
    private val store: RecurringBillPersistencePort,
    private val clock: LedgerClock,
) {
    fun accept(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillOperationResult<RecurringBillMatchCandidateRecord> =
        store.transaction {
            val candidate =
                store.loadMatchCandidate(ledgerId, candidateId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_FOUND)
            if (candidate.isSettledImportReview) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
            }
            if (candidate.evidenceKind == RecurringBillEvidenceKind.AMOUNT_ONLY) {
                return@transaction RecurringBillOperationResult.Rejected(
                    RecurringBillFailure.AMOUNT_ONLY_CANDIDATE_CANNOT_BE_ACCEPTED,
                )
            }
            if (candidate.state == RecurringBillMatchCandidateState.REJECTED ||
                candidate.state == RecurringBillMatchCandidateState.STALE
            ) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
            }
            if (candidate.state == RecurringBillMatchCandidateState.ACCEPTED) {
                return@transaction RecurringBillOperationResult.Success(candidate)
            }
            val occurrence =
                store.loadOccurrenceByKeyValue(candidate.ledgerId, candidate.planId, candidate.occurrenceKey)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            val conflicting =
                store
                    .loadMatchCandidatesForOccurrence(candidate.ledgerId, candidate.planId, occurrence.key)
                    .any { it.candidateId != candidateId && it.state == RecurringBillMatchCandidateState.ACCEPTED }
            if (conflicting) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
            }
            val now = clock.now()
            check(
                store.updateMatchCandidateState(
                    ledgerId = candidate.ledgerId,
                    candidateId = candidateId,
                    state = RecurringBillMatchCandidateState.ACCEPTED,
                    decidedAt = now,
                    transactionId = candidate.transactionId,
                ),
            ) { "Recurring bill candidate disappeared during accept" }
            RecurringBillOperationResult.Success(
                candidate.copy(state = RecurringBillMatchCandidateState.ACCEPTED, decidedAt = now),
            )
        }

    fun reject(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillOperationResult<RecurringBillMatchCandidateRecord> =
        store.transaction {
            val candidate =
                store.loadMatchCandidate(ledgerId, candidateId)
                    ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_FOUND)
            if (candidate.state == RecurringBillMatchCandidateState.REJECTED) {
                return@transaction RecurringBillOperationResult.Success(candidate)
            }
            if (candidate.isSettledImportReview) {
                val key = RecurringBillOccurrenceKey.parse(candidate.occurrenceKey)
                if (key == null ||
                    store.loadMatchCandidatesForOccurrence(ledgerId, candidate.planId, key).none { it.candidateId == candidateId }
                ) {
                    return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
                }
            }
            if (candidate.state == RecurringBillMatchCandidateState.STALE) {
                return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.CANDIDATE_NOT_REVIEWABLE)
            }
            val now = clock.now()
            check(
                store.updateMatchCandidateState(
                    ledgerId = ledgerId,
                    candidateId = candidateId,
                    state = RecurringBillMatchCandidateState.REJECTED,
                    decidedAt = now,
                    transactionId = candidate.transactionId,
                ),
            ) { "Recurring bill candidate disappeared during reject" }
            RecurringBillOperationResult.Success(
                candidate.copy(state = RecurringBillMatchCandidateState.REJECTED, decidedAt = now),
            )
        }

    fun rejectAllForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOperationResult<List<RecurringBillMatchCandidateRecord>> =
        store.transaction {
            store.loadOccurrence(ledgerId, planId, occurrenceKey)
                ?: return@transaction RecurringBillOperationResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
            val now = clock.now()
            store.rejectPendingMatchCandidates(ledgerId, planId, occurrenceKey, now)
            RecurringBillOperationResult.Success(
                store.loadMatchCandidatesForOccurrence(ledgerId, planId, occurrenceKey),
            )
        }
}

class ExecuteRecurringBillAutoPost(
    private val store: RecurringBillPersistencePort,
    private val executeConfirmed: ExecuteConfirmedManualExpense,
    private val resolver: ResolveManualExpenseCommitStatus,
    private val clock: LedgerClock,
) {
    fun execute(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostResult {
        val existing = store.loadAutoPostAttempt(ledgerId, planId, occurrenceKey)
        if (existing != null) return resolveExistingAttempt(existing)
        val start = store.transaction { prepareAttempt(ledgerId, planId, occurrenceKey) }
        return when (start) {
            is AutoPostStart.Rejected -> RecurringBillAutoPostResult.Rejected(start.failure, start.violation)
            is AutoPostStart.ClaimConflict -> RecurringBillAutoPostResult.ClaimConflict(start.claim)
            is AutoPostStart.Existing -> resolveExistingAttempt(start.attempt)
            is AutoPostStart.Started -> dispatch(start)
        }
    }

    fun recheck(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostResult {
        val attempt =
            store.loadAutoPostAttempt(ledgerId, planId, occurrenceKey)
                ?: return RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_ATTEMPT_NOT_FOUND)
        return resolveExistingAttempt(attempt)
    }

    private fun prepareAttempt(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): AutoPostStart {
        val plan =
            store.loadPlan(ledgerId, planId)
                ?: return AutoPostStart.Rejected(RecurringBillFailure.PLAN_NOT_FOUND)
        val occurrence =
            store.loadOccurrence(ledgerId, planId, occurrenceKey)
                ?: return AutoPostStart.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
        val revision = plan.current
        val now = clock.now()
        val today = recurringBillToday(clock)
        val fixed = revision.fixedAmount
        val claimRef = autoPostClaimRef(planId, occurrenceKey, plan, occurrence, today)
        if (occurrence.stage != RecurringBillOccurrenceStage.DUE_REMINDER ||
            !occurrence.autoPostEligible ||
            occurrence.isOverdueNoBackfill ||
            occurrence.scheduledDate != today
        ) {
            return AutoPostStart.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE)
        }
        if (revision.handlingMode != RecurringBillHandlingMode.AUTO_POST_AUTHORIZED ||
            !revision.autoPostAuthorized ||
            revision.paused ||
            revision.amountKind != RecurringBillAmountKind.FIXED ||
            fixed == null ||
            fixed.minorUnits <= 0L
        ) {
            return AutoPostStart.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE)
        }
        if (store.loadActiveLinkForOccurrence(ledgerId, planId, occurrenceKey) != null) {
            return AutoPostStart.Rejected(RecurringBillFailure.OCCURRENCE_ALREADY_LINKED)
        }
        if (store.loadClaim(ledgerId, planId, occurrenceKey) != null) {
            return AutoPostStart.ClaimConflict(claimRef)
        }
        val readiness = store.loadAutoPostReadiness(ledgerId, planId)
        if (!readiness.crossEntryDedupeReady) {
            return AutoPostStart.Rejected(RecurringBillFailure.CROSS_ENTRY_DEDUPE_NOT_READY)
        }
        if (!readiness.manualConflictReviewReady) {
            return AutoPostStart.Rejected(RecurringBillFailure.MANUAL_CONFLICT_REVIEW_NOT_READY)
        }
        val attempt =
            RecurringBillAutoPostAttemptRecord(
                ledgerId = ledgerId,
                attemptId = recurringBillAutoPostAttemptId(occurrenceKey),
                planId = planId,
                occurrenceKey = occurrenceKey.value,
                requestId = recurringBillAutoPostRequestId(occurrenceKey).value,
                planRevision = plan.currentRevision,
                state = RecurringBillAutoPostAttemptState.PENDING_DISPATCH,
                transactionId = null,
                createdAt = now,
                updatedAt = now,
            )
        if (!store.insertAutoPostAttempt(attempt)) {
            val raced = store.loadAutoPostAttempt(ledgerId, planId, occurrenceKey)
            return if (raced != null) {
                AutoPostStart.Existing(raced)
            } else {
                AutoPostStart.Rejected(
                    RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE,
                )
            }
        }
        val request =
            ExplicitlyConfirmedManualExpense(
                ledgerId = ledgerId,
                requestId = recurringBillAutoPostRequestId(occurrenceKey),
                amount = fixed,
                categoryId = revision.categoryId,
                paymentAccountId = revision.paymentAccountId,
                occurredAt = recurringBillDayStart(occurrence.scheduledDate),
                note = revision.note,
                tagIds = emptySet(),
                merchantId = null,
                createdAt = now,
                confirmation = ExplicitManualSave,
            )
        return AutoPostStart.Started(attempt, request, claimRef)
    }

    private fun autoPostClaimRef(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        plan: RecurringBillPlanRecord,
        occurrence: RecurringBillOccurrenceRecord,
        today: RecurringBillDate,
    ): RecurringBillOccurrenceClaimRef {
        val revision = plan.current
        val fixed = revision.fixedAmount
        val guard =
            RecurringBillAutoPostGuard(
                today = today,
                expectedPlanRevision = plan.currentRevision,
                expectedAmountMinor = fixed?.minorUnits ?: 0L,
                expectedCurrencyCode = revision.currency.code,
                expectedCurrencyPrecision = revision.currency.precision,
                expectedCategoryId = revision.categoryId,
                expectedPaymentAccountId = revision.paymentAccountId,
            )
        return RecurringBillOccurrenceClaimRef(
            planId = planId,
            occurrenceKey = occurrenceKey,
            claimantKind = RecurringBillOccurrenceClaimantKind.AUTO_POST,
            claimId = recurringBillAutoPostClaimId(occurrenceKey),
            autoPostGuard = guard,
        )
    }

    private fun dispatch(start: AutoPostStart.Started): RecurringBillAutoPostResult {
        val attempt = start.attempt
        val request = start.request
        val snapshot = snapshotOf(request)
        val outcome =
            try {
                executeConfirmed.execute(request, occurrenceClaim = start.claimRef)
            } catch (_: Exception) {
                val resolution = resolveSnapshot(attempt, snapshot)
                return applyResolution(attempt, resolution)
            }
        return when (outcome) {
            is ConfirmedManualExpenseResult.Created -> {
                completeAttempt(attempt, outcome.receipt.transactionId)
                RecurringBillAutoPostResult.Committed(outcome.receipt.transactionId, recovered = false)
            }
            is ConfirmedManualExpenseResult.NoChange -> {
                completeAttempt(attempt, outcome.receipt.transactionId)
                RecurringBillAutoPostResult.Committed(outcome.receipt.transactionId, recovered = false)
            }
            is ConfirmedManualExpenseResult.OccurrenceClaimConflict -> {
                markAttemptFailed(attempt, attempt.transactionId)
                RecurringBillAutoPostResult.ClaimConflict(outcome.claim)
            }
            is ConfirmedManualExpenseResult.RequestIdentityConflict -> {
                markAttemptFailed(attempt, attempt.transactionId)
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_SNAPSHOT_CONFLICT)
            }
            is ConfirmedManualExpenseResult.Rejected -> {
                markAttemptFailed(attempt, attempt.transactionId)
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_COMMIT_REJECTED, outcome.violation)
            }
        }
    }

    private fun completeAttempt(
        attempt: RecurringBillAutoPostAttemptRecord,
        transactionId: TransactionId,
    ) {
        store.updateAutoPostAttempt(
            ledgerId = attempt.ledgerId,
            attemptId = attempt.attemptId,
            state = RecurringBillAutoPostAttemptState.COMMITTED,
            transactionId = transactionId,
            updatedAt = clock.now(),
        )
        restoreOccurrenceLinked(attempt, clock.now())
    }

    private fun markAttemptFailed(
        attempt: RecurringBillAutoPostAttemptRecord,
        transactionId: TransactionId?,
    ) {
        store.updateAutoPostAttempt(
            ledgerId = attempt.ledgerId,
            attemptId = attempt.attemptId,
            state = RecurringBillAutoPostAttemptState.FAILED_DEFINITE,
            transactionId = transactionId,
            updatedAt = clock.now(),
        )
    }

    private fun resolveExistingAttempt(attempt: RecurringBillAutoPostAttemptRecord): RecurringBillAutoPostResult {
        if (attempt.state == RecurringBillAutoPostAttemptState.COMMITTED) {
            val transactionId =
                attempt.transactionId
                    ?: return RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_ATTEMPT_NOT_FOUND)
            return RecurringBillAutoPostResult.Committed(transactionId, recovered = true)
        }
        if (attempt.state == RecurringBillAutoPostAttemptState.FAILED_DEFINITE) {
            return RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_NOT_ELIGIBLE)
        }
        val occurrence =
            store.loadOccurrenceByKeyValue(attempt.ledgerId, attempt.planId, attempt.occurrenceKey)
                ?: return RecurringBillAutoPostResult.Rejected(RecurringBillFailure.OCCURRENCE_NOT_FOUND)
        val snapshot =
            buildAttemptSnapshot(attempt, occurrence)
                ?: return RecurringBillAutoPostResult.Rejected(RecurringBillFailure.INVALID_PLAN)
        val resolution = resolveSnapshot(attempt, snapshot)
        return applyResolution(attempt, resolution)
    }

    private fun buildAttemptSnapshot(
        attempt: RecurringBillAutoPostAttemptRecord,
        occurrence: RecurringBillOccurrenceRecord,
    ): ManualExpenseRequestSnapshot? {
        val revision =
            store.loadPlanRevision(attempt.ledgerId, attempt.planId, attempt.planRevision) ?: return null
        val fixed = revision.fixedAmount ?: return null
        return ManualExpenseRequestSnapshot(
            ledgerId = attempt.ledgerId,
            amount = fixed,
            categoryId = revision.categoryId,
            paymentAccountId = revision.paymentAccountId,
            occurredAt = recurringBillDayStart(occurrence.scheduledDate),
            note = revision.note,
            tagIds = emptySet(),
            merchantId = null,
        )
    }

    private fun snapshotOf(request: ExplicitlyConfirmedManualExpense): ManualExpenseRequestSnapshot =
        ManualExpenseRequestSnapshot(
            ledgerId = request.ledgerId,
            amount = request.amount,
            categoryId = request.categoryId,
            paymentAccountId = request.paymentAccountId,
            occurredAt = request.occurredAt,
            note = request.note,
            tagIds = request.tagIds,
            merchantId = request.merchantId,
        )

    private fun resolveSnapshot(
        attempt: RecurringBillAutoPostAttemptRecord,
        snapshot: ManualExpenseRequestSnapshot,
    ): ManualExpenseCommitResolution =
        try {
            resolver.resolve(attempt.ledgerId, RequestId(attempt.requestId), snapshot)
        } catch (_: Exception) {
            ManualExpenseCommitResolution.Unavailable
        }

    private fun applyResolution(
        attempt: RecurringBillAutoPostAttemptRecord,
        resolution: ManualExpenseCommitResolution,
    ): RecurringBillAutoPostResult =
        when (resolution) {
            is ManualExpenseCommitResolution.MatchingReceipt -> {
                completeAttempt(attempt, resolution.receipt.transactionId)
                RecurringBillAutoPostResult.Committed(resolution.receipt.transactionId, recovered = true)
            }
            ManualExpenseCommitResolution.SnapshotConflict -> {
                store.updateAutoPostAttempt(
                    ledgerId = attempt.ledgerId,
                    attemptId = attempt.attemptId,
                    state = RecurringBillAutoPostAttemptState.FAILED_DEFINITE,
                    transactionId = null,
                    updatedAt = clock.now(),
                )
                RecurringBillAutoPostResult.Rejected(RecurringBillFailure.AUTO_POST_SNAPSHOT_CONFLICT)
            }
            ManualExpenseCommitResolution.Absent,
            ManualExpenseCommitResolution.Unavailable,
            -> {
                store.updateAutoPostAttempt(
                    ledgerId = attempt.ledgerId,
                    attemptId = attempt.attemptId,
                    state = RecurringBillAutoPostAttemptState.UNKNOWN_COMMIT,
                    transactionId = attempt.transactionId,
                    updatedAt = clock.now(),
                )
                freezeOccurrence(attempt)
                RecurringBillAutoPostResult.FrozenUnknownCommit(RequestId(attempt.requestId))
            }
        }

    private fun freezeOccurrence(attempt: RecurringBillAutoPostAttemptRecord) {
        val occurrence =
            store.loadOccurrenceByKeyValue(attempt.ledgerId, attempt.planId, attempt.occurrenceKey) ?: return
        if (store.loadActiveLinkForOccurrence(attempt.ledgerId, attempt.planId, occurrence.key) != null) return
        if (occurrence.stage == RecurringBillOccurrenceStage.LINKED_CONFIRMED) return
        store.updateOccurrenceStage(
            ledgerId = attempt.ledgerId,
            planId = attempt.planId,
            occurrenceKey = occurrence.key,
            stage = RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
            autoPostEligible = false,
            isOverdueNoBackfill = occurrence.isOverdueNoBackfill,
            updatedAt = clock.now(),
        )
    }

    private fun restoreOccurrenceLinked(
        attempt: RecurringBillAutoPostAttemptRecord,
        updatedAt: Instant,
    ) {
        val occurrence =
            store.loadOccurrenceByKeyValue(attempt.ledgerId, attempt.planId, attempt.occurrenceKey) ?: return
        if (occurrence.stage == RecurringBillOccurrenceStage.LINKED_CONFIRMED) return
        store.updateOccurrenceStage(
            ledgerId = attempt.ledgerId,
            planId = attempt.planId,
            occurrenceKey = occurrence.key,
            stage = RecurringBillOccurrenceStage.LINKED_CONFIRMED,
            autoPostEligible = false,
            isOverdueNoBackfill = occurrence.isOverdueNoBackfill,
            updatedAt = updatedAt,
        )
    }

    private sealed interface AutoPostStart {
        data class Started(
            val attempt: RecurringBillAutoPostAttemptRecord,
            val request: ExplicitlyConfirmedManualExpense,
            val claimRef: RecurringBillOccurrenceClaimRef,
        ) : AutoPostStart

        data class Existing(
            val attempt: RecurringBillAutoPostAttemptRecord,
        ) : AutoPostStart

        data class ClaimConflict(
            val claim: RecurringBillOccurrenceClaimRef,
        ) : AutoPostStart

        data class Rejected(
            val failure: RecurringBillFailure,
            val violation: DomainViolation? = null,
        ) : AutoPostStart
    }
}

/**
 * Convenience bundle wired through the ledger facade and used by the product shell gateway.
 */
class RecurringBillOperations(
    val store: RecurringBillPersistencePort,
    val clock: LedgerClock,
    executeConfirmed: ExecuteConfirmedManualExpense,
    resolver: ResolveManualExpenseCommitStatus,
) {
    private val createPlan = CreateRecurringBillPlan(store, clock)
    private val updatePlan = UpdateRecurringBillPlan(store, clock)
    private val setAutoPostAuthorization = SetRecurringBillAutoPostAuthorization(store, clock)
    private val refresh = RefreshRecurringBillOccurrences(store, clock)
    private val link = LinkRecurringBillOccurrence(store, clock)
    private val unlink = UnlinkRecurringBillOccurrence(store, clock)
    private val createDraft = CreateRecurringBillDraft(store, clock)
    private val skip = SkipRecurringBillOccurrence(store, clock)
    private val reminder = RecordRecurringBillReminder(store, clock)
    private val decideCandidate = DecideRecurringBillMatchCandidate(store, clock)
    private val autoPost = ExecuteRecurringBillAutoPost(store, executeConfirmed, resolver, clock)

    fun createPlan(input: RecurringBillPlanInput): RecurringBillOperationResult<RecurringBillPlanRecord> = createPlan.execute(input)

    fun updatePlan(
        input: RecurringBillPlanInput,
        expectedRevision: Int,
    ): RecurringBillOperationResult<RecurringBillPlanRecord> = updatePlan.execute(input, expectedRevision)

    fun setAutoPostAuthorization(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        expectedRevision: Int,
        authorized: Boolean,
    ): RecurringBillOperationResult<RecurringBillPlanRecord> = setAutoPostAuthorization.execute(ledgerId, planId, expectedRevision, authorized)

    fun refreshOccurrences(
        request: RefreshRecurringBillOccurrencesRequest,
    ): RecurringBillOperationResult<List<RecurringBillOccurrenceRecord>> = refresh.execute(request)

    fun refreshOccurrences(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        windowStart: RecurringBillDate,
        windowEnd: RecurringBillDate,
        today: RecurringBillDate? = null,
    ): RecurringBillOperationResult<List<RecurringBillOccurrenceRecord>> =
        refresh.execute(
            RefreshRecurringBillOccurrencesRequest(
                ledgerId = ledgerId,
                planId = planId,
                windowStart = windowStart,
                windowEnd = windowEnd,
                today = today,
            ),
        )

    fun linkOccurrence(
        request: LinkRecurringBillOccurrenceRequest,
    ): RecurringBillOperationResult<RecurringBillOccurrenceLinkOutcome> = link.execute(request)

    fun unlinkOccurrence(
        request: UnlinkRecurringBillOccurrenceRequest,
    ): RecurringBillOperationResult<RecurringBillOccurrenceLinkOutcome> = unlink.execute(request)

    fun unlinkOccurrence(
        ledgerId: LedgerId,
        linkId: String,
    ): RecurringBillOperationResult<RecurringBillOccurrenceLinkOutcome> = unlink.execute(UnlinkRecurringBillOccurrenceRequest(ledgerId = ledgerId, linkId = linkId))

    fun createDraft(
        request: CreateRecurringBillDraftRequest,
    ): RecurringBillOperationResult<RecurringBillDraftRecord> = createDraft.execute(request)

    fun createDraft(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        draftId: String,
    ): RecurringBillOperationResult<RecurringBillDraftRecord> =
        createDraft.execute(
            CreateRecurringBillDraftRequest(
                ledgerId = ledgerId,
                planId = planId,
                occurrenceKey = occurrenceKey,
                draftId = draftId,
                requestId = "recurring-bill-draft:v1:" + occurrenceKey.value,
            ),
        )

    fun skipOccurrence(
        request: SkipRecurringBillOccurrenceRequest,
    ): RecurringBillOperationResult<RecurringBillOccurrenceRecord> = skip.execute(request)

    fun skipOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOperationResult<RecurringBillOccurrenceRecord> =
        skip.execute(
            SkipRecurringBillOccurrenceRequest(
                ledgerId = ledgerId,
                planId = planId,
                occurrenceKey = occurrenceKey,
            ),
        )

    fun recordReminder(
        request: RecordRecurringBillReminderRequest,
    ): RecurringBillOperationResult<RecurringBillReminderRecord> = reminder.execute(request)

    fun acceptMatchCandidate(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillOperationResult<RecurringBillMatchCandidateRecord> = decideCandidate.accept(ledgerId, candidateId)

    fun rejectMatchCandidate(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillOperationResult<RecurringBillMatchCandidateRecord> = decideCandidate.reject(ledgerId, candidateId)

    fun rejectMatchCandidatesForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOperationResult<List<RecurringBillMatchCandidateRecord>> = decideCandidate.rejectAllForOccurrence(ledgerId, planId, occurrenceKey)

    fun executeAutoPost(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostResult = autoPost.execute(ledgerId, planId, occurrenceKey)

    fun recheckAutoPost(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostResult = autoPost.recheck(ledgerId, planId, occurrenceKey)

    fun overview(ledgerId: LedgerId): RecurringBillOverview {
        val plans = store.loadPlans(ledgerId)
        val occurrences = store.loadOccurrencesForLedger(ledgerId)
        val planById = plans.associateBy { it.planId }
        val views =
            occurrences.mapNotNull { occurrence ->
                val plan = planById[occurrence.planId] ?: return@mapNotNull null
                RecurringBillOccurrenceView(
                    occurrence = occurrence,
                    planName = plan.name,
                    revision = plan.current,
                    candidates = store.loadMatchCandidatesForOccurrence(ledgerId, occurrence.planId, occurrence.key),
                    links = store.loadLinksForOccurrence(ledgerId, occurrence.planId, occurrence.key),
                    openDraft = store.loadOpenDraft(ledgerId, occurrence.planId, occurrence.key),
                    autoPostAttempt = store.loadAutoPostAttempt(ledgerId, occurrence.planId, occurrence.key),
                )
            }
        return RecurringBillOverview(ledgerId = ledgerId, plans = plans, occurrences = views)
    }

    fun today(): RecurringBillDate = recurringBillToday(clock)

    fun now(): Instant = clock.now()
}
