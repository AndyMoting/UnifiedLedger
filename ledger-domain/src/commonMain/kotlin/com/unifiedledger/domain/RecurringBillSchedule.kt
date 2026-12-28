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
 * Deterministic identity of one occurrence. The key is derived only from `(ledgerId, planId,
 * scheduledDate)`: revising future plan terms (amount, handling mode, revision, start date)
 * never changes the identity of an already existing or processed occurrence, and the same
 * schedule date always maps to the same key.
 */
data class RecurringBillOccurrenceKey(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val scheduledDate: RecurringBillDate,
) {
    /**
     * Collision-free canonical encoding of the identity triple, suitable for persistence.
     * Ledger and plan ids are length-prefixed so delimiters inside an id cannot collide with
     * another triple; the date is ISO `YYYY-MM-DD`.
     */
    val value: String
        get() =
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

    override fun toString(): String = value
}

/**
 * Immutable occurrence. `planRevision` records the plan revision that originally generated the
 * occurrence; live `stage`, `autoPostEligible` and `isOverdueNoBackfill` are re-derived from the
 * current plan on every wake for the unprocessed stages only.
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
) {
    init {
        require(planRevision >= 1) { "planRevision must be at least 1" }
        require(key.ledgerId == ledgerId) { "occurrence key ledgerId must match occurrence ledgerId" }
        require(key.planId == planId) { "occurrence key planId must match occurrence planId" }
        require(key.scheduledDate == scheduledDate) { "occurrence key scheduledDate must match occurrence scheduledDate" }
    }
}

/**
 * Result of a generation wake.
 *
 * - [newOccurrences] are strictly newly created keys absent from the supplied existing set.
 * - [existingOccurrences] are the supplied same-ledger/same-plan occurrences in their current
 *   state (after live reclassification of unprocessed stages) in the supplied order.
 * - [updatedExistingOccurrences] is the subset of existing occurrences whose live
 *   `stage`/`autoPostEligible`/`isOverdueNoBackfill` changed on this wake; their key, date and
 *   `planRevision` are preserved. Callers must persist these updated rows.
 * - [untouchedExistingOccurrences] is the subset returned verbatim: processed/terminal/frozen
 *   stages and unprocessed occurrences whose classification already matched.
 * - [occurrences] is the merged, deterministically ordered view of existing plus new
 *   occurrences with exactly one entry per occurrence key.
 */
data class RecurringBillGenerationResult(
    val newOccurrences: List<RecurringBillOccurrence>,
    val existingOccurrences: List<RecurringBillOccurrence>,
    val updatedExistingOccurrences: List<RecurringBillOccurrence>,
    val untouchedExistingOccurrences: List<RecurringBillOccurrence>,
) {
    /** Existing occurrences (current state) plus new candidates, sorted by date then key. */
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
 * Pure, deterministic recurring bill occurrence generator.
 *
 * Contract:
 * - The generation [windowStart]..[windowEnd] (inclusive) is strictly bounded: an inverted
 *   window fails with [RecurringBillViolation.InvertedGenerationWindow], and a window wider
 *   than [RECURRING_BILL_MAX_GENERATION_WINDOW_DAYS] fails with
 *   [RecurringBillViolation.GenerationWindowTooLarge] before any occurrence work happens.
 *   With the supported cadences a valid window emits at most about 524 candidates, and
 *   [RECURRING_BILL_MAX_GENERATED_OCCURRENCES] guards the loop as a final fail-closed bound.
 * - Occurrences are only considered inside the inclusive intersection of the requested window
 *   and the plan revision effective range `[effectiveFrom, effectiveUntil]`.
 * - Short-month anchor fallback preserves the original anchor day: Jan 31 -> Feb 28 (non-leap)
 *   or Feb 29 (leap) -> Mar 31 -> Apr 30 -> May 31; a yearly Feb 29 anchor yields Feb 28 in
 *   non-leap years and returns to Feb 29 in leap years.
 * - Existing occurrences belonging to the plan's `(ledgerId, planId)` are deduplicated by
 *   `(ledgerId, planId, occurrenceKey)`; duplicate keys fail closed with
 *   [RecurringBillViolation.DuplicateExistingOccurrenceKey]. Existing occurrences for other
 *   ledgers or plans are ignored.
 * - Existing unprocessed occurrences (`UPCOMING`, `DUE_REMINDER`, `OVERDUE_PENDING_REVIEW`)
 *   are reclassified on every wake against the current [plan] and [today] (stage,
 *   `autoPostEligible`, `isOverdueNoBackfill`), so a due-today eligible occurrence flips to
 *   `OVERDUE_PENDING_REVIEW` / `autoPostEligible = false` / `isOverdueNoBackfill = true` on
 *   the next day, and pausing, withdrawing authorization, changing handling mode or revising
 *   to `ESTIMATED` clears `autoPostEligible` immediately. Reclassification preserves the
 *   occurrence key, `ledgerId`, `planId`, `scheduledDate` and original `planRevision`; only
 *   changed occurrences appear in
 *   [RecurringBillGenerationResult.updatedExistingOccurrences]. Processed/terminal/frozen
 *   existing occurrences (`DRAFT_READY`, `LINKED_CONFIRMED`, `SKIPPED`,
 *   `UNKNOWN_COMMIT_FROZEN`) are returned verbatim and never reclassified.
 * - `planRevision` is provenance: it records the plan revision that originally generated an
 *   occurrence. Live stage and `autoPostEligible` are always derived from the current [plan],
 *   never from the stored `planRevision` or stale flags on the existing row.
 * - A paused plan generates no new occurrences, but existing unprocessed occurrences are still
 *   reclassified so stale `autoPostEligible` flags are cleared. Resuming should be represented
 *   by a new plan revision whose `effectiveFrom` is at or after the resume date, so dates
 *   skipped while paused fall outside the effective range and are never backfilled.
 * - New occurrences (and reclassified existing occurrences) are staged from [today]:
 *   `scheduledDate < today` yields [RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW] with
 *   `autoPostEligible = false` and `isOverdueNoBackfill = true`; `scheduledDate == today` yields
 *   `DRAFT_READY` under `DRAFT` handling or `DUE_REMINDER` otherwise; future dates yield
 *   `UPCOMING`.
 * - `autoPostEligible` is true ONLY when
 *   `handlingMode == AUTO_POST_AUTHORIZED && autoPostAuthorized && amountKind == FIXED &&
 *   !paused && scheduledDate == today` and its stage is `DUE_REMINDER` (the due-today
 *   `UPCOMING`/`DUE_REMINDER` gate never applies to overdue or future occurrences). Even then
 *   this flag is only a domain eligibility gate: actual posting STILL requires a later
 *   cross-entry atomic database occurrence claim in a non-pure layer.
 * - Occurrence keys are derived from `(ledgerId, planId, scheduledDate)` only; a later plan
 *   revision with a higher revision number, new amount or new start date preserves every
 *   existing occurrence key, reclassifies only unprocessed stages live, and gives newly
 *   generated occurrences the new revision.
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
    val updatedExisting = mutableListOf<RecurringBillOccurrence>()
    val untouchedExisting = mutableListOf<RecurringBillOccurrence>()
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
        val current = recurringBillReclassifiedExisting(plan, occurrence, today)
        relevantExisting.add(current)
        if (current != occurrence) {
            updatedExisting.add(current)
        } else {
            untouchedExisting.add(current)
        }
    }
    val existingResult = relevantExisting.toList()
    val updatedResult = updatedExisting.toList()
    val untouchedResult = untouchedExisting.toList()

    if (plan.paused) {
        return RecurringBillResult.Success(
            RecurringBillGenerationResult(
                newOccurrences = emptyList(),
                existingOccurrences = existingResult,
                updatedExistingOccurrences = updatedResult,
                untouchedExistingOccurrences = untouchedResult,
            ),
        )
    }

    val lower = if (plan.effectiveFrom > windowStart) plan.effectiveFrom else windowStart
    val effectiveUntil = plan.effectiveUntil
    val upper =
        when {
            effectiveUntil == null -> windowEnd
            effectiveUntil < windowEnd -> effectiveUntil
            else -> windowEnd
        }
    if (lower > upper) {
        return RecurringBillResult.Success(
            RecurringBillGenerationResult(
                newOccurrences = emptyList(),
                existingOccurrences = existingResult,
                updatedExistingOccurrences = updatedResult,
                untouchedExistingOccurrences = untouchedResult,
            ),
        )
    }

    val newOccurrences = mutableListOf<RecurringBillOccurrence>()
    for (scheduledDate in recurringBillAnchorDates(plan.cadence, plan.anchorDate, lower, upper)) {
        val key =
            RecurringBillOccurrenceKey(
                ledgerId = plan.ledgerId,
                planId = plan.planId,
                scheduledDate = scheduledDate,
            )
        val identity =
            RecurringBillOccurrenceIdentity(
                ledgerId = plan.ledgerId.value,
                planId = plan.planId.value,
                occurrenceKey = key.value,
            )
        if (identity in existingIdentities) continue
        newOccurrences.add(recurringBillProposedOccurrence(plan, key, scheduledDate, today))
        if (newOccurrences.size > RECURRING_BILL_MAX_GENERATED_OCCURRENCES) {
            return RecurringBillResult.Failure(RecurringBillViolation.TooManyOccurrencesRequested)
        }
    }
    return RecurringBillResult.Success(
        RecurringBillGenerationResult(
            newOccurrences = newOccurrences.toList(),
            existingOccurrences = existingResult,
            updatedExistingOccurrences = updatedResult,
            untouchedExistingOccurrences = untouchedResult,
        ),
    )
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
