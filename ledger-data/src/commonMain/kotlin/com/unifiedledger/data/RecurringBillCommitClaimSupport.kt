package com.unifiedledger.data

import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimRef
import com.unifiedledger.application.RecurringBillOccurrenceClaimantKind
import com.unifiedledger.application.defaultLinkSource
import com.unifiedledger.application.recurringBillLinkId
import com.unifiedledger.application.toLocalDate
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.recurringBillCurrentOccurrenceDate
import com.unifiedledger.domain.recurringBillLogicalPeriodFor
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlin.time.Instant

/**
 * B14 (T19) commit-port glue around the cross-entry occurrence claim gate. Callers run inside
 * their existing claim-first commit transaction, so a thrown failure rolls back the occurrence
 * claim together with the request and formal transaction rows.
 */
internal fun SqlDelightRecurringBillStore.claimOccurrenceForCommit(
    claimRef: RecurringBillOccurrenceClaimRef,
    ledgerId: LedgerId,
    requestId: String,
    claimedAt: Instant,
    expenseSnapshot: ManualExpenseRequestSnapshot? = null,
): Boolean {
    if (claimRef.occurrenceKey.ledgerId != ledgerId ||
        claimRef.occurrenceKey.planId != claimRef.planId ||
        claimRef.claimId.isBlank() ||
        requestId.isBlank()
    ) {
        return false
    }
    if (claimRef.suggestionTarget != null &&
        (expenseSnapshot == null || !suggestionExpenseMatches(claimRef, expenseSnapshot))
    ) {
        return false
    }
    val outcome =
        claimRecurringBillOccurrence(
            ledgerId = ledgerId,
            planId = claimRef.planId,
            occurrenceKey = claimRef.occurrenceKey,
            claimantKind = claimRef.claimantKind,
            requestId = requestId,
            claimId = claimRef.claimId,
            claimedAt = claimedAt,
            autoPostGuard = claimRef.autoPostGuard,
        )
    return outcome is RecurringBillOccurrenceClaimOutcome.Claimed
}

/**
 * A suggestion is only a read-only identity. Re-read all relevant state under the same
 * transaction as the request claim and refuse stale, edited or already-owned occurrences.
 */
private fun SqlDelightRecurringBillStore.suggestionExpenseMatches(
    claim: RecurringBillOccurrenceClaimRef,
    expense: ManualExpenseRequestSnapshot,
): Boolean {
    val target = claim.suggestionTarget ?: return false
    if (claim.claimantKind != RecurringBillOccurrenceClaimantKind.MANUAL ||
        claim.autoPostGuard != null ||
        claim.matchCandidateId != null ||
        target.occurrenceKey != claim.occurrenceKey ||
        target.occurrenceKey.ledgerId != expense.ledgerId
    ) {
        return false
    }
    val plan = loadPlan(expense.ledgerId, claim.planId) ?: return false
    val occurrence = loadOccurrence(expense.ledgerId, claim.planId, claim.occurrenceKey) ?: return false
    val revision = plan.current
    if (revision.paused ||
        revision.amountKind != RecurringBillAmountKind.FIXED ||
        revision.revision != target.expectedPlanRevision ||
        occurrence.scheduledDate != target.scheduledDate ||
        occurrence.isProtected ||
        occurrence.stage !in setOf(RecurringBillOccurrenceStage.UPCOMING, RecurringBillOccurrenceStage.DUE_REMINDER) ||
        revision.fixedAmount != expense.amount ||
        revision.categoryId != expense.categoryId ||
        revision.paymentAccountId != expense.paymentAccountId
    ) {
        return false
    }
    val date = MonthlyBuckets.localDate(expense.occurredAt)
    if (target.scheduledDate.toLocalDate() !in date..date.plus(3, DateTimeUnit.DAY)) return false
    // Authorization-only revisions do not immediately refresh occurrence rows. The live
    // revision matched the suggestion above; the unchanged canonical period (not the pinned
    // historical revision number) proves this is still the same actionable occurrence.
    val canonicalDate =
        recurringBillCurrentOccurrenceDate(
            ledgerId = expense.ledgerId,
            planId = claim.planId,
            cadence = revision.cadence,
            anchorDate = revision.anchorDate,
            effectiveFrom = revision.effectiveFrom,
            effectiveUntil = revision.effectiveUntil,
            occurrenceKey = claim.occurrenceKey,
            pinnedCadence = occurrence.pinnedCadence,
        )
    if (canonicalDate != occurrence.scheduledDate) return false
    val period = recurringBillLogicalPeriodFor(occurrence.key, occurrence.pinnedCadence ?: revision.cadence)
    return loadOccurrences(expense.ledgerId, claim.planId).none {
        it.key != occurrence.key && recurringBillLogicalPeriodFor(it.key, it.pinnedCadence ?: revision.cadence) == period
    }
}

internal fun SqlDelightRecurringBillStore.settleOccurrenceForCommit(
    claimRef: RecurringBillOccurrenceClaimRef,
    transactionId: TransactionId,
    settledAt: Instant,
): Boolean =
    settleRecurringBillOccurrenceClaim(
        ledgerId = claimRef.occurrenceKey.ledgerId,
        planId = claimRef.planId,
        occurrenceKey = claimRef.occurrenceKey,
        claimId = claimRef.claimId,
        transactionId = transactionId,
        linkId = recurringBillLinkId(claimRef.claimId),
        linkSource = claimRef.claimantKind.defaultLinkSource(),
        matchCandidateId = claimRef.matchCandidateId,
        settledAt = settledAt,
    )

internal fun SqlDelightRecurringBillStore.releaseOccurrenceClaim(claimRef: RecurringBillOccurrenceClaimRef) {
    deleteRecurringBillOccurrenceClaim(claimRef.occurrenceKey.ledgerId, claimRef.claimId)
}
