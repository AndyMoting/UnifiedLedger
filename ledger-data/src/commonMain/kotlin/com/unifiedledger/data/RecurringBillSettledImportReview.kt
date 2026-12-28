package com.unifiedledger.data

import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P408Matcher
import com.unifiedledger.application.RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillImportMatchFacts
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.normalizeImportSourceMinorForCapacity
import com.unifiedledger.application.recurringBillDateFromIso
import com.unifiedledger.application.recurringBillImportEvidenceRef
import com.unifiedledger.application.recurringBillImportLocalDate
import com.unifiedledger.application.toLocalDate
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.daysUntil
import kotlin.time.Instant

internal const val SETTLED_IMPORT_LEGACY_ROUTE = "legacy"

internal fun settledImportReviewSuffix(vararg parts: String): String = parts.joinToString("|", prefix = "|") { part -> "${part.length}:$part" }

/**
 * A real-account leg in the approved +/-2 Shanghai natural-day reconciliation window is
 * suspicion, not proof of duplicate identity. An
 * effective linked posting is immutable for this review's current version only. The user
 * can explicitly reject that particular suspicion and then re-confirm an independent import.
 */
internal fun settledRecurringBillImportReviews(
    database: LedgerDatabase,
    store: SqlDelightRecurringBillStore,
    facts: RecurringBillImportMatchFacts,
    catalog: LedgerCatalog,
    confirmedAt: String,
): List<RecurringBillMatchCandidateRecord> {
    val date = recurringBillImportLocalDate(facts)?.toLocalDate() ?: return emptyList()
    // The ordinary factory normalizes exact source units into the selected funding account's
    // currency. The review comparison must use that same scale, never raw minor units.
    val targetCurrency =
        catalog.accounts.firstOrNull { it.id == facts.fundingAccountId && it.ledgerId == facts.ledgerId }?.currency
            ?: return emptyList()
    if (facts.currencyCode != targetCurrency.code) return emptyList()
    val normalized =
        normalizeImportSourceMinorForCapacity(facts.amountMinor, facts.currencyPrecision, targetCurrency)
            ?: return emptyList()
    if (normalized <= 0L) return emptyList()
    val (kind, signedMinor) =
        when (facts.directionToken) {
            "out" -> "EXPENSE" to -normalized
            "in" -> "INCOME" to normalized
            else -> return emptyList()
        }
    val legs =
        database.ledgerQueries
            .selectSettledRecurringBillImportLegs(
                ledger_id = facts.ledgerId.value,
                transaction_kind = kind,
                account_id = facts.fundingAccountId.value,
                amount_minor = signedMinor,
                currency_code = targetCurrency.code,
                currency_precision = targetCurrency.precision.toLong(),
            ).executeAsList()
    return legs.mapNotNull { leg ->
        val key = RecurringBillOccurrenceKey.parse(leg.occurrence_key) ?: return@mapNotNull null
        val planId = RecurringBillPlanId(leg.plan_id)
        if (key.ledgerId != facts.ledgerId || key.planId != planId) return@mapNotNull null
        // Use actual committed facts, not a plan's later changed/paused revision or due date.
        val actualInstant = runCatching { Instant.parse(leg.occurred_at) }.getOrNull() ?: return@mapNotNull null
        val actualDate = MonthlyBuckets.localDate(actualInstant)
        val window = P408Matcher.DEFAULT_WINDOW_DAYS
        if (actualDate.daysUntil(date) !in -window..window) return@mapNotNull null
        val evidence =
            recurringBillImportEvidenceRef(facts, planId, key.value, recurringBillDateFromIso(leg.scheduled_date))
        val transactionId = TransactionId(leg.transaction_id)
        val token =
            RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX +
                listOf(
                    evidence,
                    facts.occurredAt,
                    facts.directionToken,
                    normalized.toString(),
                    targetCurrency.code,
                    targetCurrency.precision.toString(),
                    facts.routeKind?.storageValue ?: SETTLED_IMPORT_LEGACY_ROUTE,
                    facts.fundingAccountId.value,
                    leg.link_id,
                    transactionId.value,
                    leg.current_version_id,
                ).joinToString("|") { part -> "${part.length}:$part" }
        val prior = store.loadMatchCandidate(facts.ledgerId, token)
        if (prior != null &&
            prior.state == RecurringBillMatchCandidateState.REJECTED &&
            prior.evidenceRef == token &&
            prior.transactionId == transactionId &&
            prior.importCandidateId == facts.importCandidateId
        ) {
            return@mapNotNull null
        }
        RecurringBillMatchCandidateRecord(
            ledgerId = facts.ledgerId,
            candidateId = token,
            planId = planId,
            occurrenceKey = key.value,
            transactionId = transactionId,
            importCandidateId = facts.importCandidateId,
            evidenceKind = RecurringBillEvidenceKind.DATE_AMOUNT,
            state = RecurringBillMatchCandidateState.PENDING,
            evidenceRef = token,
            createdAt = Instant.parse(confirmedAt),
            decidedAt = null,
        )
    }
}
