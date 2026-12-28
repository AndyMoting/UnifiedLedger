package com.unifiedledger.data

import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimRef
import com.unifiedledger.application.defaultLinkSource
import com.unifiedledger.application.recurringBillLinkId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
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
): Boolean {
    if (claimRef.occurrenceKey.ledgerId != ledgerId ||
        claimRef.occurrenceKey.planId != claimRef.planId ||
        claimRef.claimId.isBlank() ||
        requestId.isBlank()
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
