package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillLogicalPeriod
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.recurringBillCurrentOccurrenceDate
import com.unifiedledger.domain.recurringBillLogicalPeriodFor

/*
 * B14 F01 (T19): pure import <-> recurring bill matching. No database imports, no binary floating
 * point, no wall clock: the caller supplies trusted current plan revisions, active occurrences and
 * normalized resolved source facts. Every decision is deterministic so candidate ids and evidence
 * tokens can be recomputed and verified inside the confirm transaction.
 */

/** Trusted current revision of one recurring plan plus its category kind from the catalog. */
data class RecurringBillImportMatchPlan(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val currentRevision: Int,
    val cadence: RecurringBillCadence,
    val anchorDate: RecurringBillDate,
    val amountKind: RecurringBillAmountKind,
    val fixedAmountMinor: Long?,
    val currency: CurrencyUnit,
    val handlingMode: RecurringBillHandlingMode,
    val autoPostAuthorized: Boolean,
    val paused: Boolean,
    val effectiveFrom: RecurringBillDate,
    val effectiveUntil: RecurringBillDate?,
    val paymentAccountId: AccountId,
    val categoryKind: CategoryKind?,
)

/** One active (non-superseded, non-terminal) occurrence visible to import matching. */
data class RecurringBillImportMatchOccurrence(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val scheduledDate: RecurringBillDate,
    val stage: RecurringBillOccurrenceStage,
    /**
     * Pinned plan-revision cadence for legacy v1 rows (from recurring_bill_plan_revision). V2 keys
     * encode cadence themselves; null falls back to the current plan cadence.
     */
    val pinnedCadence: RecurringBillCadence? = null,
)

/** Normalized ordinary-flow facts of one import confirmation. */
data class RecurringBillImportMatchFacts(
    val ledgerId: LedgerId,
    val importSourceId: String,
    val importCandidateId: String,
    val amountMinor: Long,
    val currencyCode: String,
    val currencyPrecision: Int,
    val occurredAt: String,
    val directionToken: String,
    val fundingAccountId: AccountId,
    /** Authorizing route revision kind (null for a legacy no-route confirmation). */
    val routeKind: ImportRouteKind? = null,
    /** Candidate kind stored on the import candidate (null for direct pure callers). */
    val candidateKind: String? = null,
)

/** One deterministic candidate proposal with recomputable evidence. */
data class RecurringBillImportMatch(
    val planId: RecurringBillPlanId,
    val occurrenceKey: String,
    val scheduledDate: RecurringBillDate,
    val evidenceKind: RecurringBillEvidenceKind,
    val candidateId: String,
    val evidenceRef: String?,
)

/** Pure matching outcome: strong DATE_AMOUNT matches and, only when none exist, AMOUNT_ONLY ones. */
data class RecurringBillImportMatchDecision(
    val strongMatches: List<RecurringBillImportMatch>,
    val weakMatches: List<RecurringBillImportMatch>,
) {
    val uniqueStrongMatch: RecurringBillImportMatch?
        get() = if (strongMatches.size == 1) strongMatches[0] else null

    /** Candidates to persist PENDING for manual review (multiple strong, else weak-only). */
    val pendingReviewMatches: List<RecurringBillImportMatch>
        get() =
            when {
                strongMatches.size > 1 -> strongMatches
                strongMatches.isEmpty() -> weakMatches
                else -> emptyList()
            }
}

private val recurringBillImportTerminalStages:
    Set<RecurringBillOccurrenceStage> =
    setOf(
        // DRAFT_READY is terminal for import: an open draft already owns the occurrence, so an
        // import must not claim, match or link it and leave the draft stranded open.
        RecurringBillOccurrenceStage.DRAFT_READY,
        RecurringBillOccurrenceStage.LINKED_CONFIRMED,
        RecurringBillOccurrenceStage.SKIPPED,
        RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
    )

/**
 * Builds the normalized facts of an ordinary-flow confirmation, or null for every other decision
 * shape (transfers, credit, mixed, refunds never participate in recurring auto-linking).
 */
fun recurringBillImportMatchFacts(
    ledgerId: LedgerId,
    importSourceId: String,
    importCandidateId: String,
    resolved: ImportResolvedSourceFacts,
    decisionFields: ImportConfirmDecisionFields,
    routeKind: ImportRouteKind? = null,
    candidateKind: String? = null,
): RecurringBillImportMatchFacts? {
    val ordinary = decisionFields as? ImportConfirmDecisionFields.OrdinaryFlow ?: return null
    if (!recurringBillImportRouteParticipates(routeKind, candidateKind)) return null
    return RecurringBillImportMatchFacts(
        ledgerId = ledgerId,
        importSourceId = importSourceId,
        importCandidateId = importCandidateId,
        amountMinor = resolved.amountMinor,
        currencyCode = resolved.currencyCode,
        currencyPrecision = resolved.currencyPrecision,
        occurredAt = resolved.occurredAt,
        directionToken = resolved.directionToken,
        fundingAccountId = ordinary.fundingAccountId,
        routeKind = routeKind,
        candidateKind = candidateKind,
    )
}

/**
 * Deterministic candidate id scoped to ledger, import candidate, plan, occurrence and evidence kind.
 * Length-prefixed parts make the id collision-free for any id contents.
 */
fun recurringBillImportMatchCandidateId(
    ledgerId: LedgerId,
    importCandidateId: String,
    planId: RecurringBillPlanId,
    occurrenceKey: String,
    evidenceKind: RecurringBillEvidenceKind,
): String =
    recurringBillImportCanonicalToken(
        prefix = "recurring-bill-import-candidate:v1:",
        parts =
            listOf(
                ledgerId.value,
                importCandidateId,
                planId.value,
                occurrenceKey,
                evidenceKind.name,
            ),
    )

/**
 * Deterministic canonical evidence token capturing import source, import candidate, plan,
 * occurrence, matched date, signed source amount, currency and funding account.
 */
fun recurringBillImportEvidenceRef(
    facts: RecurringBillImportMatchFacts,
    planId: RecurringBillPlanId,
    occurrenceKey: String,
    scheduledDate: RecurringBillDate,
): String =
    recurringBillImportCanonicalToken(
        prefix = "recurring-bill-import-evidence:v1:",
        parts =
            listOf(
                facts.ledgerId.value,
                facts.importSourceId,
                facts.importCandidateId,
                planId.value,
                occurrenceKey,
                scheduledDate.toIsoString(),
                facts.amountMinor.toString(),
                facts.currencyCode,
                facts.currencyPrecision.toString(),
                facts.fundingAccountId.value,
            ),
    )

private fun recurringBillImportCanonicalToken(
    prefix: String,
    parts: List<String>,
): String =
    buildString {
        append(prefix)
        parts.forEachIndexed { index, part ->
            if (index > 0) append('|')
            append(part.length)
            append(':')
            append(part)
        }
    }

/**
 * Pure matching rules (ordinary flow only):
 * - only a current plan revision that is FIXED with a strictly positive fixed amount and not
 *   paused participates;
 * - the plan currency (code + precision) equals the resolved currency;
 * - the resolved direction is 'out' for an EXPENSE category kind or 'in' for INCOME;
 * - the funding account equals the current revision payment account;
 * - the absolute resolved amount (Long.MIN_VALUE fails closed, exact integer minor units) equals
 *   the fixed amount;
 * - the local ledger date of occurredAt in Asia/Shanghai equals the occurrence scheduled date.
 *
 * Strong matches use DATE_AMOUNT and exact date; weak matches use AMOUNT_ONLY and any different
 * scheduled date of the same eligible plan. If any strong match exists all weak matches are
 * ignored for this import. One strong match is returned as uniqueStrongMatch; multiple strong
 * matches (and weak-only matches) are manual-review candidates and are never accepted here.
 */
fun matchRecurringBillImport(
    facts: RecurringBillImportMatchFacts,
    plans: List<RecurringBillImportMatchPlan>,
    occurrences: List<RecurringBillImportMatchOccurrence>,
): RecurringBillImportMatchDecision {
    if (!recurringBillImportFactsAreOrdinary(facts)) {
        return RecurringBillImportMatchDecision(emptyList(), emptyList())
    }
    val observedDate = recurringBillImportLocalDate(facts) ?: return RecurringBillImportMatchDecision(emptyList(), emptyList())
    val currency = recurringBillImportCurrency(facts) ?: return RecurringBillImportMatchDecision(emptyList(), emptyList())
    val directionKind = recurringBillImportDirectionKind(facts.directionToken) ?: return RecurringBillImportMatchDecision(emptyList(), emptyList())
    val absAmount = recurringBillImportAbsoluteMinor(facts.amountMinor) ?: return RecurringBillImportMatchDecision(emptyList(), emptyList())
    if (absAmount <= 0L) return RecurringBillImportMatchDecision(emptyList(), emptyList())
    val strong = mutableListOf<RecurringBillImportMatch>()
    val weak = mutableListOf<RecurringBillImportMatch>()
    for (plan in plans) {
        if (!recurringBillImportPlanMatches(plan, facts, currency, directionKind, absAmount)) continue
        for (occurrence in occurrences) {
            if (!recurringBillImportOccurrenceIsEligible(plan, occurrence, occurrences)) continue
            if (occurrence.scheduledDate == observedDate) {
                strong += recurringBillImportMatch(facts, plan, occurrence, RecurringBillEvidenceKind.DATE_AMOUNT)
            } else {
                weak += recurringBillImportMatch(facts, plan, occurrence, RecurringBillEvidenceKind.AMOUNT_ONLY)
            }
        }
    }
    return if (strong.isNotEmpty()) {
        RecurringBillImportMatchDecision(strongMatches = strong.toList(), weakMatches = emptyList())
    } else {
        RecurringBillImportMatchDecision(strongMatches = emptyList(), weakMatches = weak.toList())
    }
}

private fun recurringBillImportMatch(
    facts: RecurringBillImportMatchFacts,
    plan: RecurringBillImportMatchPlan,
    occurrence: RecurringBillImportMatchOccurrence,
    evidenceKind: RecurringBillEvidenceKind,
): RecurringBillImportMatch =
    RecurringBillImportMatch(
        planId = plan.planId,
        occurrenceKey = occurrence.occurrenceKey,
        scheduledDate = occurrence.scheduledDate,
        evidenceKind = evidenceKind,
        candidateId =
            recurringBillImportMatchCandidateId(
                ledgerId = facts.ledgerId,
                importCandidateId = facts.importCandidateId,
                planId = plan.planId,
                occurrenceKey = occurrence.occurrenceKey,
                evidenceKind = evidenceKind,
            ),
        evidenceRef =
            if (evidenceKind == RecurringBillEvidenceKind.AMOUNT_ONLY) {
                null
            } else {
                recurringBillImportEvidenceRef(facts, plan.planId, occurrence.occurrenceKey, occurrence.scheduledDate)
            },
    )

/**
 * Strict validation of a pre-existing ACCEPTED match candidate before it may drive an import claim.
 * The candidate must belong to the same ledger and import candidate, use non-AMOUNT_ONLY evidence,
 * target an active occurrence of an eligible current plan revision whose exact date/amount/currency/
 * account/direction satisfy the rules above, and carry the recomputed canonical evidence token.
 */
fun recurringBillAcceptedImportCandidateIsTrusted(
    candidate: RecurringBillMatchCandidateRecord,
    facts: RecurringBillImportMatchFacts,
    plans: List<RecurringBillImportMatchPlan>,
    occurrence: RecurringBillImportMatchOccurrence,
    allOccurrences: List<RecurringBillImportMatchOccurrence> = listOf(occurrence),
): Boolean {
    if (!recurringBillImportFactsAreOrdinary(facts)) return false
    if (candidate.state != RecurringBillMatchCandidateState.ACCEPTED) return false
    if (candidate.ledgerId != facts.ledgerId) return false
    if (candidate.importCandidateId != facts.importCandidateId) return false
    if (candidate.evidenceKind == RecurringBillEvidenceKind.AMOUNT_ONLY) return false
    if (occurrence.ledgerId != facts.ledgerId) return false
    if (occurrence.planId != candidate.planId) return false
    if (occurrence.occurrenceKey != candidate.occurrenceKey) return false
    if (occurrence.stage in recurringBillImportTerminalStages) return false
    val observedDate = recurringBillImportLocalDate(facts) ?: return false
    if (occurrence.scheduledDate != observedDate) return false
    val currency = recurringBillImportCurrency(facts) ?: return false
    val directionKind = recurringBillImportDirectionKind(facts.directionToken) ?: return false
    val absAmount = recurringBillImportAbsoluteMinor(facts.amountMinor) ?: return false
    if (absAmount <= 0L) return false
    val plan =
        plans.firstOrNull { it.ledgerId == facts.ledgerId && it.planId == candidate.planId }
            ?: return false
    if (!recurringBillImportOccurrenceIsEligible(plan, occurrence, allOccurrences)) return false
    if (!recurringBillImportPlanMatches(plan, facts, currency, directionKind, absAmount)) return false
    val expectedRef =
        recurringBillImportEvidenceRef(facts, plan.planId, occurrence.occurrenceKey, occurrence.scheduledDate)
    return candidate.evidenceRef == expectedRef
}

private fun recurringBillImportPlanMatches(
    plan: RecurringBillImportMatchPlan,
    facts: RecurringBillImportMatchFacts,
    currency: CurrencyUnit,
    directionKind: CategoryKind,
    absAmount: Long,
): Boolean {
    if (plan.ledgerId != facts.ledgerId) return false
    if (plan.amountKind != RecurringBillAmountKind.FIXED) return false
    if (plan.paused) return false
    val fixed = plan.fixedAmountMinor ?: return false
    if (fixed <= 0L) return false
    if (plan.currency != currency) return false
    if (plan.categoryKind != directionKind) return false
    if (plan.paymentAccountId != facts.fundingAccountId) return false
    return absAmount == fixed
}

/**
 * Only ordinary expense/income flows participate in recurring auto-linking. A named route must be
 * one of the two ordinary route kinds (refund receipt/fallback, transfer and the credit/mixed
 * candidate kinds are excluded even when they carry OrdinaryFlow fields); a legacy no-route
 * confirmation participates only for the ordinary_flow candidate kind.
 */
private fun recurringBillImportRouteParticipates(
    routeKind: ImportRouteKind?,
    candidateKind: String?,
): Boolean =
    when (routeKind) {
        ImportRouteKind.ORDINARY_EXPENSE, ImportRouteKind.ORDINARY_INCOME -> true
        null -> candidateKind == null || candidateKind == "ordinary_flow"
        ImportRouteKind.ACCOUNT_TRANSFER,
        ImportRouteKind.REFUND_RECEIPT,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        -> false
    }

private fun recurringBillImportFactsAreOrdinary(facts: RecurringBillImportMatchFacts): Boolean = recurringBillImportRouteParticipates(facts.routeKind, facts.candidateKind)

/**
 * Import eligibility of one occurrence against its trusted current plan revision:
 * - the stage is not terminal for import (DRAFT_READY, LINKED_CONFIRMED, SKIPPED and
 *   UNKNOWN_COMMIT_FROZEN never match, are never claimed and never drive an ACCEPTED claim);
 * - the persisted key parses, belongs to the same ledger/plan, and maps under the current cadence,
 *   anchor and effective range to a canonical date equal to the occurrence's scheduledDate (a stale
 *   row left behind by an unrefreshed plan edit therefore cannot strong/weak match);
 * - no other active occurrence shares the same logical period (unconverged duplicate periods are
 *   stale and never import-claimable).
 */
private fun recurringBillImportOccurrenceIsEligible(
    plan: RecurringBillImportMatchPlan,
    occurrence: RecurringBillImportMatchOccurrence,
    occurrences: List<RecurringBillImportMatchOccurrence>,
): Boolean {
    if (occurrence.ledgerId != plan.ledgerId || occurrence.planId != plan.planId) return false
    if (occurrence.stage in recurringBillImportTerminalStages) return false
    val key = RecurringBillOccurrenceKey.parse(occurrence.occurrenceKey) ?: return false
    if (key.ledgerId != plan.ledgerId || key.planId != plan.planId) return false
    val canonicalDate =
        recurringBillCurrentOccurrenceDate(
            ledgerId = plan.ledgerId,
            planId = plan.planId,
            cadence = plan.cadence,
            anchorDate = plan.anchorDate,
            effectiveFrom = plan.effectiveFrom,
            effectiveUntil = plan.effectiveUntil,
            occurrenceKey = key,
            pinnedCadence = occurrence.pinnedCadence,
        ) ?: return false
    if (occurrence.scheduledDate != canonicalDate) return false
    val period = recurringBillLogicalPeriodFor(key, occurrence.pinnedCadence ?: plan.cadence)
    val duplicatePeriod =
        occurrences.any { other ->
            other.occurrenceKey != occurrence.occurrenceKey &&
                other.ledgerId == plan.ledgerId &&
                other.planId == plan.planId &&
                recurringBillImportOccurrencePeriod(plan, other) == period
        }
    return !duplicatePeriod
}

private fun recurringBillImportOccurrencePeriod(
    plan: RecurringBillImportMatchPlan,
    occurrence: RecurringBillImportMatchOccurrence,
): RecurringBillLogicalPeriod? {
    val key = RecurringBillOccurrenceKey.parse(occurrence.occurrenceKey) ?: return null
    if (key.ledgerId != plan.ledgerId || key.planId != plan.planId) return null
    return recurringBillLogicalPeriodFor(key, occurrence.pinnedCadence ?: plan.cadence)
}

private fun recurringBillImportLocalDate(facts: RecurringBillImportMatchFacts): RecurringBillDate? =
    when (val parsed = parseImportOccurredAt(facts.occurredAt)) {
        is DomainResult.Success ->
            try {
                MonthlyBuckets.localDate(parsed.value).toRecurringBillDate()
            } catch (_: IllegalArgumentException) {
                null
            }
        is DomainResult.Failure -> null
    }

private fun recurringBillImportCurrency(facts: RecurringBillImportMatchFacts): CurrencyUnit? =
    try {
        CurrencyUnit(facts.currencyCode, facts.currencyPrecision)
    } catch (_: IllegalArgumentException) {
        null
    }

private fun recurringBillImportDirectionKind(directionToken: String): CategoryKind? =
    when (directionToken) {
        "out" -> CategoryKind.EXPENSE
        "in" -> CategoryKind.INCOME
        else -> null
    }

private fun recurringBillImportAbsoluteMinor(value: Long): Long? =
    when {
        value == Long.MIN_VALUE -> null
        value < 0L -> -value
        else -> value
    }
