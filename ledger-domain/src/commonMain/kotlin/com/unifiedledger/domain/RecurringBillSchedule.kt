package com.unifiedledger.domain

/*
 * B14 (T19 step B14-19-01) pure recurring bill schedule domain slice.
 *
 * Product decisions (AB, approved 2026-12-28):
 * - Month-end anchor rule A: an anchor day falls back to the last day of a short month and
 *   returns to the original anchor day in later months (Jan 31 -> Feb 28/29 -> Mar 31).
 * - Overdue handling A: overdue unprocessed occurrences are reminder/draft eligible only and
 *   are never auto-post eligible (no automatic backfill posting).
 * - Auto-posting gate B: AUTO_POST_AUTHORIZED is a separate opt-in capability, default OFF
 *   (handlingMode defaults to REMIND_ONLY and autoPostAuthorized defaults to false);
 *   estimated amounts are never auto-post eligible.
 *
 * This file is pure Kotlin commonMain: no platform clock, no java.* APIs, no binary floating
 * point. Dates are exact civil dates and amounts use exact Money minor units. The generator
 * only proposes occurrences; actual posting still requires a later cross-entry atomic database
 * occurrence claim outside this pure slice.
 */

/** Stable identity of a recurring bill plan. */
data class RecurringBillPlanId(
    val value: String,
)

/**
 * Exact civil calendar date owned by the domain. The ledger-domain module deliberately
 * has no datetime dependency, so recurring bill schedules use this pure value object instead
 * of a platform or library date type. The year range keeps every date inside the ISO
 * `YYYY-MM-DD` representation used by occurrence keys.
 */
data class RecurringBillDate(
    val year: Int,
    val month: Int,
    val day: Int,
) : Comparable<RecurringBillDate> {
    init {
        require(year in MIN_YEAR..MAX_YEAR) { "year must be in $MIN_YEAR..$MAX_YEAR" }
        require(month in 1..12) { "month must be in 1..12" }
        require(day in 1..daysInMonth(year, month)) { "day $day is not valid for $year-$month" }
    }

    override fun compareTo(other: RecurringBillDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    /** Canonical ISO `YYYY-MM-DD` text. */
    fun toIsoString(): String =
        year.toString().padStart(4, '0') +
            "-" +
            month.toString().padStart(2, '0') +
            "-" +
            day.toString().padStart(2, '0')

    internal fun toEpochDay(): Long = recurringBillDaysFromCivil(year, month, day)

    companion object {
        const val MIN_YEAR: Int = 1
        const val MAX_YEAR: Int = 9999

        /** Proleptic Gregorian leap-year rule. */
        fun isLeapYear(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

        /** Number of days in the given Gregorian month. */
        fun daysInMonth(
            year: Int,
            month: Int,
        ): Int =
            when (month) {
                1, 3, 5, 7, 8, 10, 12 -> 31
                4, 6, 9, 11 -> 30
                2 -> if (isLeapYear(year)) 29 else 28
                else -> throw IllegalArgumentException("month must be in 1..12")
            }

        internal fun fromEpochDay(epochDay: Long): RecurringBillDate {
            val (year, month, day) = recurringBillCivilFromDays(epochDay)
            return RecurringBillDate(year, month, day)
        }
    }
}

/**
 * Cadence of a recurring bill plan. `MONTHLY`, `QUARTERLY` and `YEARLY` anchor on the
 * anchor date's day-of-month with short-month fallback; `WEEKLY` steps exactly seven days
 * from the anchor date. Arbitrary custom month intervals stay out of this minimal slice.
 */
enum class RecurringBillCadence {
    WEEKLY,
    MONTHLY,
    QUARTERLY,
    YEARLY,
}

/** Whether the plan carries an exact fixed amount or an uncertain estimated amount. */
enum class RecurringBillAmountKind {
    FIXED,
    ESTIMATED,
}

/**
 * How a due occurrence may be handled. `REMIND_ONLY` only reminds; `DRAFT` may prefill a
 * draft; `AUTO_POST_AUTHORIZED` is the explicit opt-in capability that still requires
 * [RecurringBillPlan.autoPostAuthorized] == true, a fixed amount, and a due-today occurrence.
 */
enum class RecurringBillHandlingMode {
    REMIND_ONLY,
    DRAFT,
    AUTO_POST_AUTHORIZED,
}

/**
 * Lifecycle/processing stage of a recurring bill occurrence. `UPCOMING`, `DUE_REMINDER` and
 * `OVERDUE_PENDING_REVIEW` are the unprocessed stages whose live classification is re-evaluated
 * on every wake; `DRAFT_READY`, `LINKED_CONFIRMED`, `SKIPPED` and `UNKNOWN_COMMIT_FROZEN` are
 * processed/terminal/frozen stages that are never reclassified.
 */
enum class RecurringBillOccurrenceStage {
    /** Unprocessed, scheduled after today; only informational, never auto-post eligible. */
    UPCOMING,

    /** Unprocessed, due today as reminder or auto-post candidate awaiting the atomic claim gate. */
    DUE_REMINDER,

    /** Unprocessed, past due: reminder/draft eligible only, never auto-backfill posted. */
    OVERDUE_PENDING_REVIEW,

    /** Due today under `DRAFT` handling: draft-ready only, never auto-posted; terminal here. */
    DRAFT_READY,

    /** A processed occurrence linked to a confirmed ledger entry; immutable history. */
    LINKED_CONFIRMED,

    /** A processed occurrence the user skipped; immutable history, never regenerated. */
    SKIPPED,

    /** A processed occurrence whose commit outcome is unknown; frozen and never re-posted. */
    UNKNOWN_COMMIT_FROZEN,
}

/**
 * Immutable recurring bill plan revision. Defaults follow the B14 product decision:
 * reminder-only handling and no auto-post authorization. `effectiveFrom` and the optional
 * inclusive `effectiveUntil` bound the dates this revision may generate.
 */
@ConsistentCopyVisibility
data class RecurringBillPlan private constructor(
    val planId: RecurringBillPlanId,
    val ledgerId: LedgerId,
    val cadence: RecurringBillCadence,
    val anchorDate: RecurringBillDate,
    val amountKind: RecurringBillAmountKind,
    val fixedAmount: Money?,
    val handlingMode: RecurringBillHandlingMode,
    val autoPostAuthorized: Boolean,
    val paused: Boolean,
    val revision: Int,
    val effectiveFrom: RecurringBillDate,
    val effectiveUntil: RecurringBillDate?,
) {
    /** Anchor day of month derived from [anchorDate]; preserved across short-month fallback. */
    val anchorDayOfMonth: Int get() = anchorDate.day

    companion object {
        /**
         * Validates and creates a plan revision. A `FIXED` plan requires a strictly positive
         * [Money] amount; an `ESTIMATED` plan must not carry a fixed amount because uncertain
         * amounts are never auto-post eligible.
         */
        fun create(
            planId: RecurringBillPlanId,
            ledgerId: LedgerId,
            cadence: RecurringBillCadence,
            anchorDate: RecurringBillDate,
            amountKind: RecurringBillAmountKind,
            fixedAmount: Money? = null,
            handlingMode: RecurringBillHandlingMode = RecurringBillHandlingMode.REMIND_ONLY,
            autoPostAuthorized: Boolean = false,
            paused: Boolean = false,
            revision: Int = 1,
            effectiveFrom: RecurringBillDate = anchorDate,
            effectiveUntil: RecurringBillDate? = null,
        ): RecurringBillResult<RecurringBillPlan> {
            if (planId.value.isBlank()) {
                return RecurringBillResult.Failure(RecurringBillViolation.PlanIdRequired)
            }
            if (ledgerId.value.isBlank()) {
                return RecurringBillResult.Failure(RecurringBillViolation.LedgerIdRequired)
            }
            if (revision < 1) {
                return RecurringBillResult.Failure(RecurringBillViolation.RevisionMustBeAtLeastOne)
            }
            when (amountKind) {
                RecurringBillAmountKind.FIXED -> {
                    if (fixedAmount == null) {
                        return RecurringBillResult.Failure(RecurringBillViolation.FixedAmountRequired)
                    }
                    if (fixedAmount.minorUnits <= 0L) {
                        return RecurringBillResult.Failure(RecurringBillViolation.FixedAmountMustBePositive)
                    }
                }
                RecurringBillAmountKind.ESTIMATED -> {
                    if (fixedAmount != null) {
                        return RecurringBillResult.Failure(
                            RecurringBillViolation.FixedAmountNotAllowedForEstimatedAmount,
                        )
                    }
                }
            }
            if (effectiveUntil != null && effectiveUntil < effectiveFrom) {
                return RecurringBillResult.Failure(RecurringBillViolation.EffectiveUntilBeforeEffectiveFrom)
            }
            return RecurringBillResult.Success(
                RecurringBillPlan(
                    planId = planId,
                    ledgerId = ledgerId,
                    cadence = cadence,
                    anchorDate = anchorDate,
                    amountKind = amountKind,
                    fixedAmount = fixedAmount,
                    handlingMode = handlingMode,
                    autoPostAuthorized = autoPostAuthorized,
                    paused = paused,
                    revision = revision,
                    effectiveFrom = effectiveFrom,
                    effectiveUntil = effectiveUntil,
                ),
            )
        }
    }
}

/**
 * Stable logical period identity of a v2 occurrence key. The token is canonical for its cadence:
 * MONTHLY = YYYY-MM, QUARTERLY = YYYY-Qn, YEARLY = YYYY, and WEEKLY = W followed by the Monday
 * (ISO YYYY-MM-DD) of the Monday-based 7-day bucket derived from the epoch day.
 */
data class RecurringBillPeriodIdentity(
    val cadence: RecurringBillCadence,
    val token: String,
)

/**
 * Deterministic identity of one occurrence.
 *
 * Legacy v1 keys (created before schema v48) were derived only from (ledgerId, planId,
 * scheduledDate) and keep their exact stored text and scheduledDate meaning: the original key
 * date. New v2 keys encode a stable logical period identity plus the creation scheduled date:
 * v2|len:ledger|len:plan|CADENCE|len:periodToken|periodToken|initialDate. Rescheduling an
 * unprocessed occurrence updates the occurrence's scheduledDate while its key value stays
 * identical, so the same logical period can never yield a second actionable occurrence.
 */
data class RecurringBillOccurrenceKey(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val scheduledDate: RecurringBillDate,
    val period: RecurringBillPeriodIdentity? = null,
) {
    /** True when this key is the backward-compatible v1 (ledger, plan, date) encoding. */
    val isLegacyV1: Boolean get() = period == null

    /** Collision-free canonical persistence encoding of this key. */
    val value: String
        get() =
            when (val identity = period) {
                null ->
                    buildString {
                        append("v1|")
                        append(ledgerId.value.length)
                        append(':')
                        append(ledgerId.value)
                        append('|')
                        append(planId.value.length)
                        append(':')
                        append(planId.value)
                        append('|')
                        append(scheduledDate.toIsoString())
                    }
                else ->
                    buildString {
                        append("v2|")
                        append(ledgerId.value.length)
                        append(':')
                        append(ledgerId.value)
                        append('|')
                        append(planId.value.length)
                        append(':')
                        append(planId.value)
                        append('|')
                        append(identity.cadence.name)
                        append('|')
                        append(identity.token.length)
                        append(':')
                        append(identity.token)
                        append('|')
                        append(scheduledDate.toIsoString())
                    }
            }

    override fun toString(): String = value

    companion object {
        /**
         * Builds a v2 key whose persisted identity is the logical period of scheduledDate under
         * cadence; scheduledDate is recorded as the creation date only. Never rebuild a key from an
         * occurrence's current scheduled_date.
         */
        fun forPeriod(
            ledgerId: LedgerId,
            planId: RecurringBillPlanId,
            cadence: RecurringBillCadence,
            scheduledDate: RecurringBillDate,
        ): RecurringBillOccurrenceKey =
            RecurringBillOccurrenceKey(
                ledgerId = ledgerId,
                planId = planId,
                scheduledDate = scheduledDate,
                period = RecurringBillPeriodIdentity(cadence, recurringBillPeriodToken(cadence, scheduledDate)),
            )

        /**
         * Parses persisted key text. Legacy v1 keys are read only in their exact canonical
         * v1|len:ledger|len:plan|YYYY-MM-DD form; v2 keys require canonical length prefixes, a
         * known cadence, a canonical period token consistent with the creation date, and a valid
         * trailing date. Malformed or unknown key text returns null (fail closed).
         */
        fun parse(value: String): RecurringBillOccurrenceKey? {
            if (value.startsWith("v1|")) return parseV1(value)
            if (value.startsWith("v2|")) return parseV2(value)
            return null
        }

        private fun parseV1(value: String): RecurringBillOccurrenceKey? {
            var cursor = 3
            val ledger = parseLengthPrefixed(value, cursor, '|') ?: return null
            cursor = ledger.second
            val plan = parseLengthPrefixed(value, cursor, '|') ?: return null
            cursor = plan.second
            if (ledger.first.isEmpty() || plan.first.isEmpty()) return null
            val date = parseRecurringBillIsoDate(value.substring(cursor)) ?: return null
            return RecurringBillOccurrenceKey(
                ledgerId = LedgerId(ledger.first),
                planId = RecurringBillPlanId(plan.first),
                scheduledDate = date,
            )
        }

        private fun parseV2(value: String): RecurringBillOccurrenceKey? {
            var cursor = 3
            val ledger = parseLengthPrefixed(value, cursor, '|') ?: return null
            cursor = ledger.second
            val plan = parseLengthPrefixed(value, cursor, '|') ?: return null
            cursor = plan.second
            if (ledger.first.isEmpty() || plan.first.isEmpty()) return null
            val cadenceEnd = value.indexOf('|', cursor)
            if (cadenceEnd <= cursor) return null
            val cadenceName = value.substring(cursor, cadenceEnd)
            val cadence = RecurringBillCadence.entries.firstOrNull { it.name == cadenceName } ?: return null
            cursor = cadenceEnd + 1
            val token = parseLengthPrefixed(value, cursor, '|') ?: return null
            cursor = token.second
            if (token.first.isEmpty()) return null
            val date = parseRecurringBillIsoDate(value.substring(cursor)) ?: return null
            if (recurringBillPeriodToken(cadence, date) != token.first) return null
            return RecurringBillOccurrenceKey(
                ledgerId = LedgerId(ledger.first),
                planId = RecurringBillPlanId(plan.first),
                scheduledDate = date,
                period = RecurringBillPeriodIdentity(cadence, token.first),
            )
        }
    }
}

/**
 * Immutable occurrence. planRevision records the plan revision that originally generated the
 * occurrence; live stage, autoPostEligible and isOverdueNoBackfill are re-derived from the current
 * plan on every wake for the unprocessed stages only. A v2 key's own scheduledDate is the creation
 * date; the occurrence's mutable scheduledDate may differ after a reschedule.
 */
data class RecurringBillOccurrence(
    val key: RecurringBillOccurrenceKey,
    val planId: RecurringBillPlanId,
    val ledgerId: LedgerId,
    val scheduledDate: RecurringBillDate,
    val planRevision: Int,
    val stage: RecurringBillOccurrenceStage,
    val autoPostEligible: Boolean,
    val isOverdueNoBackfill: Boolean,
    /**
     * Pinned plan-revision cadence for legacy v1 rows, supplied by the store from
     * recurring_bill_plan_revision; v2 keys encode cadence themselves. Null keeps direct domain
     * construction backward compatible by falling back to the current plan cadence.
     */
    val pinnedCadence: RecurringBillCadence? = null,
    /**
     * Store-computed protection from trusted rows (any claim, an ACTIVE link, any auto-post
     * attempt, an OPEN draft, or a PENDING/ACCEPTED match candidate). Terminal stages are always
     * protected by pure domain logic regardless of this flag.
     */
    val isProtected: Boolean = false,
) {
    init {
        require(planRevision >= 1) { "planRevision must be at least 1" }
        require(key.ledgerId == ledgerId) { "occurrence key ledgerId must match occurrence ledgerId" }
        require(key.planId == planId) { "occurrence key planId must match occurrence planId" }
    }
}

/**
 * Result of a generation wake.
 *
 * - newOccurrences are strictly newly created v2 keys whose logical period had no active
 *   occurrence and whose date was not already occupied by a protected occurrence.
 * - existingOccurrences are the supplied same-ledger/same-plan active occurrences (superseded
 *   rows excluded) in the supplied order, after rescheduling/reclassification. Processed/protected
 *   rows stay verbatim; unprocessed unprotected rows keep their key and planRevision even when
 *   their scheduledDate moves to the current anchor date.
 * - updatedExistingOccurrences is the subset of existingOccurrences whose scheduled date, stage,
 *   autoPostEligible or isOverdueNoBackfill changed on this wake; callers must persist these rows
 *   while keeping their key text unchanged.
 * - untouchedExistingOccurrences is the subset returned verbatim.
 * - supersededExistingOccurrences are unprotected rows a duplicate-convergence or a period that
 *   no longer maps under the current plan or effective range permanently retired. Callers persist
 *   each one as a supersession marker row; the occurrence row itself is never deleted or rewritten.
 *   Superseded rows are excluded from existingOccurrences and occurrences.
 * - occurrences is the merged, deterministically ordered view of active existing plus new
 *   occurrences with exactly one entry per occurrence key.
 */
data class RecurringBillGenerationResult(
    val newOccurrences: List<RecurringBillOccurrence>,
    val existingOccurrences: List<RecurringBillOccurrence>,
    val updatedExistingOccurrences: List<RecurringBillOccurrence>,
    val untouchedExistingOccurrences: List<RecurringBillOccurrence>,
    val supersededExistingOccurrences: List<RecurringBillOccurrence> = emptyList(),
) {
    /** Active existing occurrences plus new candidates, sorted by date then key. */
    val occurrences: List<RecurringBillOccurrence> =
        (existingOccurrences + newOccurrences)
            .sortedWith(
                compareBy<RecurringBillOccurrence>(
                    { it.scheduledDate },
                    { it.key.value },
                ),
            )
}

/**
 * Result of a pure recurring bill schedule operation. This slice keeps its own sealed result
 * hierarchy, like [StagedPaymentResult], so its violation type stays out of the global
 * [DomainViolation] hierarchy.
 */
sealed interface RecurringBillResult<out T> {
    data class Success<out T>(
        val value: T,
    ) : RecurringBillResult<T>

    data class Failure(
        val violation: RecurringBillViolation,
    ) : RecurringBillResult<Nothing>
}

/** Typed rejections of the pure recurring bill schedule domain slice. */
sealed interface RecurringBillViolation {
    data object PlanIdRequired : RecurringBillViolation

    data object LedgerIdRequired : RecurringBillViolation

    data object RevisionMustBeAtLeastOne : RecurringBillViolation

    data object FixedAmountRequired : RecurringBillViolation

    data object FixedAmountMustBePositive : RecurringBillViolation

    data object FixedAmountNotAllowedForEstimatedAmount : RecurringBillViolation

    data object EffectiveUntilBeforeEffectiveFrom : RecurringBillViolation

    data object InvertedGenerationWindow : RecurringBillViolation

    data object GenerationWindowTooLarge : RecurringBillViolation

    data object TooManyOccurrencesRequested : RecurringBillViolation

    data object DuplicateExistingOccurrenceKey : RecurringBillViolation
}

/** Maximum inclusive day span accepted by one generation window (about ten years). */
const val RECURRING_BILL_MAX_GENERATION_WINDOW_DAYS: Int = 3_660

/** Defensive upper bound on the number of new occurrences one generator call may emit. */
const val RECURRING_BILL_MAX_GENERATED_OCCURRENCES: Int = 1_000

/**
 * Pure, deterministic recurring bill occurrence generator with stable logical period identity.
 *
 * Contracts added by F02 (schema v48) on top of the B14 anchor/overdue/auto-post rules:
 * - Active existing occurrences are grouped by logical period: a v2 key contributes its own
 *   (cadence, periodToken); a legacy v1 key contributes its pinned-revision cadence
 *   (RecurringBillOccurrence.pinnedCadence, supplied by the store) and the period token of its
 *   original key date. Direct-domain callers that omit a pinned cadence fall back to the current
 *   plan cadence. The key is never rebuilt from the mutable occurrence scheduledDate.
 * - Protected rows (terminal stages DRAFT_READY, LINKED_CONFIRMED, SKIPPED,
 *   UNKNOWN_COMMIT_FROZEN, or the store-computed RecurringBillOccurrence.isProtected flag for
 *   claims/links/attempts/open drafts/pending-or-accepted candidates) are never rescheduled or
 *   superseded: their key, date and revision stay unchanged. Terminal stages are also never
 *   reclassified. A protected row that is still unprocessed (UPCOMING, DUE_REMINDER,
 *   OVERDUE_PENDING_REVIEW) IS reclassified for today: its stage, autoPostEligible and
 *   isOverdueNoBackfill are refreshed (so a paused or de-authorized plan clears a persisted
 *   autoPostEligible), while its key, scheduledDate, planRevision and history links stay intact.
 * - An unprotected occurrence whose period still maps under the current plan (same cadence and an
 *   anchor date inside the current effective range; the generation window does NOT limit this) is
 *   updated in place: key and planRevision are preserved, scheduledDate becomes the current
 *   plan's anchor date for that period (short-month clamping; a weekly anchor uses the plan anchor
 *   weekday inside the Monday-based bucket), and stage/eligibility/overdue are reclassified for
 *   today. A period that no longer maps (cadence changed or anchor outside the effective range)
 *   is marked superseded instead of deleted. A paused plan generates nothing and supersedes
 *   nothing; its unprocessed unprotected rows are only reclassified.
 * - Legacy duplicates for one logical period converge: protected rows are kept and unprotected
 *   duplicates superseded; otherwise exactly one canonical unprotected row is kept (preferring the
 *   row already on the expected current date, then deterministic key/date order), updated, and the
 *   rest superseded.
 * - New occurrences are generated only for anchor dates in window intersect effective range, only
 *   with v2 keys, and only when their logical period has no active occurrence and their scheduled
 *   date is not occupied by a protected occurrence. Existing active occurrences outside the
 *   generation window stay active (changing the window alone never supersedes them). Plan edits,
 *   cadence changes, effectiveFrom moves and resume never backfill skipped dates.
 * - planRevision stays provenance of the revision that generated the row; new rows carry the
 *   current plan revision. autoPostEligible keeps the existing B14 gate (fixed amount, authorized,
 *   not paused, due today); it is always false for overdue, future or protected rows.
 */
fun generateRecurringBillOccurrences(
    plan: RecurringBillPlan,
    existingOccurrences: List<RecurringBillOccurrence>,
    windowStart: RecurringBillDate,
    windowEnd: RecurringBillDate,
    today: RecurringBillDate,
): RecurringBillResult<RecurringBillGenerationResult> {
    if (windowEnd < windowStart) {
        return RecurringBillResult.Failure(RecurringBillViolation.InvertedGenerationWindow)
    }
    val windowDays = windowEnd.toEpochDay() - windowStart.toEpochDay() + 1L
    if (windowDays > RECURRING_BILL_MAX_GENERATION_WINDOW_DAYS.toLong()) {
        return RecurringBillResult.Failure(RecurringBillViolation.GenerationWindowTooLarge)
    }

    val relevantExisting = mutableListOf<RecurringBillOccurrence>()
    val existingIdentities = mutableSetOf<RecurringBillOccurrenceIdentity>()
    for (occurrence in existingOccurrences) {
        if (occurrence.ledgerId != plan.ledgerId || occurrence.planId != plan.planId) continue
        val identity =
            RecurringBillOccurrenceIdentity(
                ledgerId = occurrence.ledgerId.value,
                planId = occurrence.planId.value,
                occurrenceKey = occurrence.key.value,
            )
        if (!existingIdentities.add(identity)) {
            return RecurringBillResult.Failure(RecurringBillViolation.DuplicateExistingOccurrenceKey)
        }
        relevantExisting.add(occurrence)
    }

    if (plan.paused) {
        val existingResult = mutableListOf<RecurringBillOccurrence>()
        val updatedExisting = mutableListOf<RecurringBillOccurrence>()
        val untouchedExisting = mutableListOf<RecurringBillOccurrence>()
        for (occurrence in relevantExisting) {
            val current = recurringBillReclassifiedExisting(plan, occurrence, today)
            existingResult.add(current)
            if (current != occurrence) updatedExisting.add(current) else untouchedExisting.add(current)
        }
        return RecurringBillResult.Success(
            RecurringBillGenerationResult(
                newOccurrences = emptyList(),
                existingOccurrences = existingResult.toList(),
                updatedExistingOccurrences = updatedExisting.toList(),
                untouchedExistingOccurrences = untouchedExisting.toList(),
            ),
        )
    }

    val supersededIndices = mutableListOf<Int>()
    val outcomes = arrayOfNulls<RecurringBillOccurrence>(relevantExisting.size)
    val entriesByPeriod = LinkedHashMap<RecurringBillLogicalPeriod, MutableList<Int>>()
    relevantExisting.forEachIndexed { index, occurrence ->
        val period = recurringBillLogicalPeriod(plan, occurrence)
        entriesByPeriod.getOrPut(period) { mutableListOf() }.add(index)
    }
    val occupiedPeriods = mutableSetOf<RecurringBillLogicalPeriod>()
    val protectedDates = relevantExisting.filter { recurringBillIsProtected(it) }.map { it.scheduledDate }.toSet()

    for ((period, indices) in entriesByPeriod) {
        val protectedIndices = indices.filter { recurringBillIsProtected(relevantExisting[it]) }
        val unprotectedIndices = indices.filterNot { recurringBillIsProtected(relevantExisting[it]) }
        if (protectedIndices.isNotEmpty()) {
            // Protected rows keep their key, date and plan revision, but an unprocessed protected
            // row still loses stale auto-post eligibility (and follows the live stage) when the
            // plan is paused/de-authorized or the day rolls over. Terminal rows stay verbatim.
            protectedIndices.forEach {
                outcomes[it] = recurringBillReclassifiedExisting(plan, relevantExisting[it], today)
            }
            supersededIndices.addAll(unprotectedIndices)
            occupiedPeriods.add(period)
            continue
        }
        val mappedAnchorDate =
            recurringBillCurrentOccurrenceDate(
                plan = plan,
                occurrenceKey = relevantExisting[indices.first()].key,
                pinnedCadence = relevantExisting[indices.first()].pinnedCadence,
            )
        if (mappedAnchorDate == null) {
            supersededIndices.addAll(unprotectedIndices)
            continue
        }
        val anchorDate = mappedAnchorDate
        val ordered =
            unprotectedIndices.sortedWith(
                compareBy(
                    { relevantExisting[it].scheduledDate != anchorDate },
                    { relevantExisting[it].key.value },
                    { relevantExisting[it].scheduledDate },
                ),
            )
        val canonicalIndex = ordered.first()
        ordered.drop(1).forEach { supersededIndices.add(it) }
        outcomes[canonicalIndex] =
            recurringBillRescheduledExisting(plan, relevantExisting[canonicalIndex], anchorDate, today)
        occupiedPeriods.add(period)
    }

    val existingResult = mutableListOf<RecurringBillOccurrence>()
    val updatedExisting = mutableListOf<RecurringBillOccurrence>()
    val untouchedExisting = mutableListOf<RecurringBillOccurrence>()
    for (index in relevantExisting.indices) {
        val outcome = outcomes[index] ?: continue
        val previous = relevantExisting[index]
        existingResult.add(outcome)
        if (outcome != previous) updatedExisting.add(outcome) else untouchedExisting.add(outcome)
    }
    val supersededResult = supersededIndices.sorted().map { relevantExisting[it] }

    val newOccurrences = mutableListOf<RecurringBillOccurrence>()
    val lower = if (plan.effectiveFrom > windowStart) plan.effectiveFrom else windowStart
    val effectiveUntil = plan.effectiveUntil
    val upper =
        when {
            effectiveUntil == null -> windowEnd
            effectiveUntil < windowEnd -> effectiveUntil
            else -> windowEnd
        }
    if (lower <= upper) {
        for (anchorDate in recurringBillAnchorDates(plan.cadence, plan.anchorDate, lower, upper)) {
            val period = RecurringBillLogicalPeriod(plan.cadence, recurringBillPeriodToken(plan.cadence, anchorDate))
            if (period in occupiedPeriods) continue
            if (anchorDate in protectedDates) continue
            val key = RecurringBillOccurrenceKey.forPeriod(plan.ledgerId, plan.planId, plan.cadence, anchorDate)
            val identity =
                RecurringBillOccurrenceIdentity(
                    ledgerId = plan.ledgerId.value,
                    planId = plan.planId.value,
                    occurrenceKey = key.value,
                )
            if (identity in existingIdentities) continue
            newOccurrences.add(recurringBillProposedOccurrence(plan, key, anchorDate, today))
            if (newOccurrences.size > RECURRING_BILL_MAX_GENERATED_OCCURRENCES) {
                return RecurringBillResult.Failure(RecurringBillViolation.TooManyOccurrencesRequested)
            }
        }
    }
    return RecurringBillResult.Success(
        RecurringBillGenerationResult(
            newOccurrences = newOccurrences.toList(),
            existingOccurrences = existingResult.toList(),
            updatedExistingOccurrences = updatedExisting.toList(),
            untouchedExistingOccurrences = untouchedExisting.toList(),
            supersededExistingOccurrences = supersededResult,
        ),
    )
}

/** Stable logical period identity (cadence + canonical period token) of one occurrence. */
data class RecurringBillLogicalPeriod(
    val cadence: RecurringBillCadence,
    val token: String,
)

/**
 * Logical period of [occurrenceKey]: a v2 key names its own cadence and period token; a legacy v1
 * key falls back to [fallbackCadence] and tokenizes its original key date. Shared by the generator
 * and import matching so both classify legacy rows identically.
 */
fun recurringBillLogicalPeriodFor(
    occurrenceKey: RecurringBillOccurrenceKey,
    fallbackCadence: RecurringBillCadence,
): RecurringBillLogicalPeriod {
    val period = occurrenceKey.period
    if (period != null) return RecurringBillLogicalPeriod(period.cadence, period.token)
    return RecurringBillLogicalPeriod(fallbackCadence, recurringBillPeriodToken(fallbackCadence, occurrenceKey.scheduledDate))
}

/**
 * Canonical current-plan date of [occurrenceKey]'s logical period, or null when the key belongs to
 * another ledger/plan, its cadence differs from [cadence], the period no longer maps under the
 * current anchor, or the mapped date lies outside [effectiveFrom]..[effectiveUntil]. Shared by the
 * generator and import matching: a stale row left behind by an unrefreshed plan edit does not map
 * to its current scheduled date and must not be matched or claimed.
 */
fun recurringBillCurrentOccurrenceDate(
    ledgerId: LedgerId,
    planId: RecurringBillPlanId,
    cadence: RecurringBillCadence,
    anchorDate: RecurringBillDate,
    effectiveFrom: RecurringBillDate,
    effectiveUntil: RecurringBillDate?,
    occurrenceKey: RecurringBillOccurrenceKey,
    pinnedCadence: RecurringBillCadence? = null,
): RecurringBillDate? {
    if (occurrenceKey.ledgerId != ledgerId || occurrenceKey.planId != planId) return null
    val period = recurringBillLogicalPeriodFor(occurrenceKey, pinnedCadence ?: cadence)
    if (period.cadence != cadence) return null
    val mapped = recurringBillMappedAnchorDate(cadence, anchorDate, period) ?: return null
    if (mapped < effectiveFrom) return null
    if (effectiveUntil != null && mapped > effectiveUntil) return null
    return mapped
}

/** Plan overload of [recurringBillCurrentOccurrenceDate]. */
fun recurringBillCurrentOccurrenceDate(
    plan: RecurringBillPlan,
    occurrenceKey: RecurringBillOccurrenceKey,
    pinnedCadence: RecurringBillCadence? = null,
): RecurringBillDate? =
    recurringBillCurrentOccurrenceDate(
        ledgerId = plan.ledgerId,
        planId = plan.planId,
        cadence = plan.cadence,
        anchorDate = plan.anchorDate,
        effectiveFrom = plan.effectiveFrom,
        effectiveUntil = plan.effectiveUntil,
        occurrenceKey = occurrenceKey,
        pinnedCadence = pinnedCadence,
    )

private fun recurringBillLogicalPeriod(
    plan: RecurringBillPlan,
    occurrence: RecurringBillOccurrence,
): RecurringBillLogicalPeriod = recurringBillLogicalPeriodFor(occurrence.key, occurrence.pinnedCadence ?: plan.cadence)

private fun recurringBillIsProtected(occurrence: RecurringBillOccurrence): Boolean =
    occurrence.isProtected ||
        occurrence.stage == RecurringBillOccurrenceStage.DRAFT_READY ||
        occurrence.stage == RecurringBillOccurrenceStage.LINKED_CONFIRMED ||
        occurrence.stage == RecurringBillOccurrenceStage.SKIPPED ||
        occurrence.stage == RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN

private fun recurringBillRescheduledExisting(
    plan: RecurringBillPlan,
    occurrence: RecurringBillOccurrence,
    anchorDate: RecurringBillDate,
    today: RecurringBillDate,
): RecurringBillOccurrence {
    val classification = recurringBillClassification(plan, anchorDate, today)
    if (
        occurrence.scheduledDate == anchorDate &&
        occurrence.stage == classification.stage &&
        occurrence.autoPostEligible == classification.autoPostEligible &&
        occurrence.isOverdueNoBackfill == classification.isOverdueNoBackfill
    ) {
        return occurrence
    }
    return occurrence.copy(
        scheduledDate = anchorDate,
        stage = classification.stage,
        autoPostEligible = classification.autoPostEligible,
        isOverdueNoBackfill = classification.isOverdueNoBackfill,
    )
}

private fun recurringBillMappedAnchorDate(
    cadence: RecurringBillCadence,
    anchorDate: RecurringBillDate,
    period: RecurringBillLogicalPeriod,
): RecurringBillDate? {
    if (period.cadence != cadence) return null
    return when (period.cadence) {
        RecurringBillCadence.MONTHLY -> {
            val monthIndex = recurringBillParseMonthToken(period.token) ?: return null
            recurringBillAnchoredMonthDate(anchorDate, monthIndex)
        }
        RecurringBillCadence.QUARTERLY -> {
            val (year, quarter) = recurringBillParseQuarterToken(period.token) ?: return null
            val offset = (anchorDate.month - 1) % 3
            val monthIndex = year * 12 + (quarter - 1) * 3 + offset
            recurringBillAnchoredMonthDate(anchorDate, monthIndex)
        }
        RecurringBillCadence.YEARLY -> {
            val year = recurringBillParseYearToken(period.token) ?: return null
            recurringBillAnchoredMonthDate(anchorDate, year * 12 + (anchorDate.month - 1))
        }
        RecurringBillCadence.WEEKLY -> {
            val monday = recurringBillParseWeekToken(period.token) ?: return null
            recurringBillDateFromEpochOrNull(monday.toEpochDay() + recurringBillWeekdayMondayZero(anchorDate))
        }
    }
}

/**
 * Canonical period token for date under cadence. Weekly tokens are W followed by the ISO date of
 * the Monday starting the Monday-based 7-day bucket that contains date, computed from the epoch day.
 */
fun recurringBillPeriodToken(
    cadence: RecurringBillCadence,
    date: RecurringBillDate,
): String =
    when (cadence) {
        RecurringBillCadence.MONTHLY ->
            date.year.toString().padStart(4, '0') + "-" + date.month.toString().padStart(2, '0')
        RecurringBillCadence.QUARTERLY ->
            date.year.toString().padStart(4, '0') + "-Q" + (((date.month - 1) / 3) + 1)
        RecurringBillCadence.YEARLY -> date.year.toString().padStart(4, '0')
        RecurringBillCadence.WEEKLY -> "W" + recurringBillWeekMonday(date).toIsoString()
    }

private fun recurringBillWeekdayMondayZero(date: RecurringBillDate): Int = recurringBillFloorMod(date.toEpochDay() + 3L, 7L).toInt()

private fun recurringBillWeekMonday(date: RecurringBillDate): RecurringBillDate {
    val epoch = date.toEpochDay()
    val weekday = recurringBillWeekdayMondayZero(date)
    return RecurringBillDate.fromEpochDay(epoch - weekday)
}

private fun recurringBillDateFromEpochOrNull(epochDay: Long): RecurringBillDate? =
    try {
        RecurringBillDate.fromEpochDay(epochDay)
    } catch (_: IllegalArgumentException) {
        null
    }

private fun recurringBillParseMonthToken(token: String): Int? {
    if (token.length != 7 || token[4] != '-') return null
    val year = parseDigits(token, 0, 4) ?: return null
    val month = parseDigits(token, 5, 2) ?: return null
    if (year !in 1..9999 || year.toString().padStart(4, '0') != token.substring(0, 4)) return null
    if (month !in 1..12) return null
    return year * 12 + (month - 1)
}

private fun recurringBillParseQuarterToken(token: String): Pair<Int, Int>? {
    if (token.length != 7 || token[4] != '-' || token[5] != 'Q') return null
    val year = parseDigits(token, 0, 4) ?: return null
    if (token[6] !in '1'..'4') return null
    val quarter = token[6] - '0'
    if (year !in 1..9999 || year.toString().padStart(4, '0') != token.substring(0, 4)) return null
    return year to quarter
}

private fun recurringBillParseYearToken(token: String): Int? {
    if (token.length != 4) return null
    val year = parseDigits(token, 0, 4) ?: return null
    if (year !in 1..9999 || year.toString().padStart(4, '0') != token) return null
    return year
}

private fun recurringBillParseWeekToken(token: String): RecurringBillDate? {
    if (token.length != 11 || token[0] != 'W') return null
    val date = parseRecurringBillIsoDate(token.substring(1)) ?: return null
    if (recurringBillWeekdayMondayZero(date) != 0) return null
    return date
}

private fun parseLengthPrefixed(
    value: String,
    start: Int,
    terminator: Char,
): Pair<String, Int>? {
    val colon = value.indexOf(':', start)
    if (colon <= start) return null
    val lengthText = value.substring(start, colon)
    if (lengthText.length > 9 || lengthText.any { it !in '0'..'9' }) return null
    val length = lengthText.toInt()
    if (lengthText != length.toString()) return null
    val contentStart = colon + 1
    val contentEnd = contentStart + length
    if (contentEnd >= value.length || value[contentEnd] != terminator) return null
    return value.substring(contentStart, contentEnd) to (contentEnd + 1)
}

private fun parseRecurringBillIsoDate(text: String): RecurringBillDate? {
    if (text.length != 10 || text[4] != '-' || text[7] != '-') return null
    val year = parseDigits(text, 0, 4) ?: return null
    val month = parseDigits(text, 5, 2) ?: return null
    val day = parseDigits(text, 8, 2) ?: return null
    return try {
        RecurringBillDate(year, month, day)
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun parseDigits(
    text: String,
    start: Int,
    count: Int,
): Int? {
    var value = 0
    for (index in start until start + count) {
        val ch = text[index]
        if (ch !in '0'..'9') return null
        value = value * 10 + (ch - '0')
    }
    return value
}

private data class RecurringBillOccurrenceIdentity(
    val ledgerId: String,
    val planId: String,
    val occurrenceKey: String,
)

private data class RecurringBillClassification(
    val stage: RecurringBillOccurrenceStage,
    val autoPostEligible: Boolean,
    val isOverdueNoBackfill: Boolean,
)

private fun RecurringBillOccurrenceStage.isRecurringBillUnprocessed(): Boolean =
    this == RecurringBillOccurrenceStage.UPCOMING ||
        this == RecurringBillOccurrenceStage.DUE_REMINDER ||
        this == RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW

private fun recurringBillReclassifiedExisting(
    plan: RecurringBillPlan,
    occurrence: RecurringBillOccurrence,
    today: RecurringBillDate,
): RecurringBillOccurrence {
    if (!occurrence.stage.isRecurringBillUnprocessed()) return occurrence
    val classification = recurringBillClassification(plan, occurrence.scheduledDate, today)
    if (
        occurrence.stage == classification.stage &&
        occurrence.autoPostEligible == classification.autoPostEligible &&
        occurrence.isOverdueNoBackfill == classification.isOverdueNoBackfill
    ) {
        return occurrence
    }
    return occurrence.copy(
        stage = classification.stage,
        autoPostEligible = classification.autoPostEligible,
        isOverdueNoBackfill = classification.isOverdueNoBackfill,
    )
}

private fun recurringBillClassification(
    plan: RecurringBillPlan,
    scheduledDate: RecurringBillDate,
    today: RecurringBillDate,
): RecurringBillClassification {
    val overdue = scheduledDate < today
    val dueToday = scheduledDate == today
    val stage =
        when {
            overdue -> RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW
            dueToday && plan.handlingMode == RecurringBillHandlingMode.DRAFT ->
                RecurringBillOccurrenceStage.DRAFT_READY
            dueToday -> RecurringBillOccurrenceStage.DUE_REMINDER
            else -> RecurringBillOccurrenceStage.UPCOMING
        }
    val autoPostEligible =
        plan.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED &&
            plan.autoPostAuthorized &&
            plan.amountKind == RecurringBillAmountKind.FIXED &&
            plan.fixedAmount != null &&
            !plan.paused &&
            dueToday &&
            (
                stage == RecurringBillOccurrenceStage.DUE_REMINDER ||
                    stage == RecurringBillOccurrenceStage.UPCOMING
            )
    return RecurringBillClassification(
        stage = stage,
        autoPostEligible = autoPostEligible,
        isOverdueNoBackfill = stage == RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW,
    )
}

private fun recurringBillProposedOccurrence(
    plan: RecurringBillPlan,
    key: RecurringBillOccurrenceKey,
    scheduledDate: RecurringBillDate,
    today: RecurringBillDate,
): RecurringBillOccurrence {
    val classification = recurringBillClassification(plan, scheduledDate, today)
    return RecurringBillOccurrence(
        key = key,
        planId = plan.planId,
        ledgerId = plan.ledgerId,
        scheduledDate = scheduledDate,
        planRevision = plan.revision,
        stage = classification.stage,
        autoPostEligible = classification.autoPostEligible,
        isOverdueNoBackfill = classification.isOverdueNoBackfill,
    )
}

/**
 * All anchor sequence dates of [cadence] anchored on [anchorDate] inside the inclusive
 * [lower]..[upper] range, in ascending order. Month-based cadences recompute the day from
 * the original anchor day on every step so short-month fallback never drifts later dates.
 */
private fun recurringBillAnchorDates(
    cadence: RecurringBillCadence,
    anchorDate: RecurringBillDate,
    lower: RecurringBillDate,
    upper: RecurringBillDate,
): List<RecurringBillDate> {
    val dates = mutableListOf<RecurringBillDate>()
    when (cadence) {
        RecurringBillCadence.WEEKLY -> {
            val anchorDay = anchorDate.toEpochDay()
            val lowerDay = lower.toEpochDay()
            val upperDay = upper.toEpochDay()
            val firstStep = recurringBillCeilDiv(lowerDay - anchorDay, 7L)
            val lastStep = recurringBillFloorDiv(upperDay - anchorDay, 7L)
            var step = firstStep
            while (step <= lastStep) {
                dates.add(RecurringBillDate.fromEpochDay(anchorDay + step * 7L))
                step += 1L
            }
        }
        RecurringBillCadence.MONTHLY -> {
            val anchorMonthIndex = recurringBillMonthIndex(anchorDate)
            val firstStep = recurringBillMonthIndex(lower) - anchorMonthIndex
            val lastStep = recurringBillMonthIndex(upper) - anchorMonthIndex
            var step = firstStep
            while (step <= lastStep) {
                val date = recurringBillAnchoredMonthDate(anchorDate, anchorMonthIndex + step)
                if (date >= lower && date <= upper) dates.add(date)
                step += 1
            }
        }
        RecurringBillCadence.QUARTERLY -> {
            val anchorMonthIndex = recurringBillMonthIndex(anchorDate)
            val firstStep =
                recurringBillCeilDiv(
                    (recurringBillMonthIndex(lower) - anchorMonthIndex).toLong(),
                    3L,
                )
            val lastStep =
                recurringBillFloorDiv(
                    (recurringBillMonthIndex(upper) - anchorMonthIndex).toLong(),
                    3L,
                )
            var step = firstStep
            while (step <= lastStep) {
                val monthIndex = anchorMonthIndex + (step * 3L).toInt()
                val date = recurringBillAnchoredMonthDate(anchorDate, monthIndex)
                if (date >= lower && date <= upper) dates.add(date)
                step += 1L
            }
        }
        RecurringBillCadence.YEARLY -> {
            var year = lower.year
            while (year <= upper.year) {
                val monthIndex = year * 12 + (anchorDate.month - 1)
                val date = recurringBillAnchoredMonthDate(anchorDate, monthIndex)
                if (date >= lower && date <= upper) dates.add(date)
                year += 1
            }
        }
    }
    return dates
}

private fun recurringBillMonthIndex(date: RecurringBillDate): Int = date.year * 12 + (date.month - 1)

private fun recurringBillAnchoredMonthDate(
    anchorDate: RecurringBillDate,
    monthIndex: Int,
): RecurringBillDate {
    val year = recurringBillFloorDiv(monthIndex.toLong(), 12L).toInt()
    val month = recurringBillFloorMod(monthIndex.toLong(), 12L).toInt() + 1
    val day = minOf(anchorDate.day, RecurringBillDate.daysInMonth(year, month))
    return RecurringBillDate(year, month, day)
}

private fun recurringBillFloorDiv(
    value: Long,
    divisor: Long,
): Long {
    val quotient = value / divisor
    return if (value % divisor != 0L && ((value < 0L) != (divisor < 0L))) quotient - 1L else quotient
}

private fun recurringBillCeilDiv(
    value: Long,
    divisor: Long,
): Long = -recurringBillFloorDiv(-value, divisor)

private fun recurringBillFloorMod(
    value: Long,
    divisor: Long,
): Long = value - recurringBillFloorDiv(value, divisor) * divisor

// Fixed-offset civil calendar arithmetic (civil-from-days / days-from-civil, Howard Hinnant's
// public-domain algorithm), kept private so the domain owns exact recurring calendar semantics.
private fun recurringBillDaysFromCivil(
    year: Int,
    month: Int,
    day: Int,
): Long {
    val adjustedYear = if (month <= 2) year - 1 else year
    val era = (if (adjustedYear >= 0) adjustedYear else adjustedYear - 399) / 400
    val yearOfEra = adjustedYear - era * 400
    val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era.toLong() * 146_097L + dayOfEra.toLong() - 719_468L
}

private fun recurringBillCivilFromDays(days: Long): Triple<Int, Int, Int> {
    val z = days + 719_468L
    val era = recurringBillFloorDiv(z, 146_097L)
    val dayOfEra = z - era * 146_097L
    val yearOfEra = (dayOfEra - dayOfEra / 1_460L + dayOfEra / 36_524L - dayOfEra / 146_096L) / 365L
    val year = yearOfEra + era * 400L
    val dayOfYear = dayOfEra - (365L * yearOfEra + yearOfEra / 4L - yearOfEra / 100L)
    val monthPrime = (5L * dayOfYear + 2L) / 153L
    val day = (dayOfYear - (153L * monthPrime + 2L) / 5L + 1L).toInt()
    val month = (if (monthPrime < 10L) monthPrime + 3L else monthPrime - 9L).toInt()
    val outYear = (if (month <= 2) year + 1L else year).toInt()
    return Triple(outYear, month, day)
}
