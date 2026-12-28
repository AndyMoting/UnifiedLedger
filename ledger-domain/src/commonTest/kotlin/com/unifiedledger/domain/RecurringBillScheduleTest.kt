package com.unifiedledger.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val planId = RecurringBillPlanId("plan-b14")
private val ledgerId = LedgerId("ledger-b14")
private val cny = CurrencyUnit(code = "CNY", precision = 2)

private fun billDate(
    year: Int,
    month: Int,
    day: Int,
): RecurringBillDate = RecurringBillDate(year, month, day)

private fun billPlan(
    anchorDate: RecurringBillDate,
    cadence: RecurringBillCadence = RecurringBillCadence.MONTHLY,
    amountKind: RecurringBillAmountKind = RecurringBillAmountKind.FIXED,
    fixedAmount: Money? = if (amountKind == RecurringBillAmountKind.FIXED) money(5_000, cny) else null,
    handlingMode: RecurringBillHandlingMode = RecurringBillHandlingMode.REMIND_ONLY,
    autoPostAuthorized: Boolean = false,
    paused: Boolean = false,
    revision: Int = 1,
    effectiveFrom: RecurringBillDate = anchorDate,
    effectiveUntil: RecurringBillDate? = null,
): RecurringBillPlan =
    success(
        RecurringBillPlan.create(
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

private fun occurrence(
    scheduledDate: RecurringBillDate,
    stage: RecurringBillOccurrenceStage,
    planRevision: Int = 1,
    autoPostEligible: Boolean = false,
    isOverdueNoBackfill: Boolean = false,
): RecurringBillOccurrence =
    RecurringBillOccurrence(
        key =
            RecurringBillOccurrenceKey(
                ledgerId = ledgerId,
                planId = planId,
                scheduledDate = scheduledDate,
            ),
        planId = planId,
        ledgerId = ledgerId,
        scheduledDate = scheduledDate,
        planRevision = planRevision,
        stage = stage,
        autoPostEligible = autoPostEligible,
        isOverdueNoBackfill = isOverdueNoBackfill,
    )

private fun wake(
    plan: RecurringBillPlan,
    windowStart: RecurringBillDate,
    windowEnd: RecurringBillDate,
    today: RecurringBillDate,
    existing: List<RecurringBillOccurrence> = emptyList(),
): RecurringBillResult<RecurringBillGenerationResult> =
    generateRecurringBillOccurrences(
        plan = plan,
        existingOccurrences = existing,
        windowStart = windowStart,
        windowEnd = windowEnd,
        today = today,
    )

class RecurringBillScheduleTest {
    @Test
    fun monthlyAnchorDay31FallsBackOnShortMonthsAndReturnsToAnchor() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 31),
                effectiveFrom = billDate(2026, 1, 31),
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 5, 31),
                    today = billDate(2026, 1, 1),
                ),
            )
        assertEquals(
            listOf(
                billDate(2026, 1, 31),
                billDate(2026, 2, 28),
                billDate(2026, 3, 31),
                billDate(2026, 4, 30),
                billDate(2026, 5, 31),
            ),
            result.newOccurrences.map { it.scheduledDate },
        )
        assertEquals(31, plan.anchorDayOfMonth)
    }

    @Test
    fun monthlyAnchorDay31UsesLeapFebruaryThenReturnsToAnchor() {
        val plan =
            billPlan(
                anchorDate = billDate(2028, 1, 31),
                effectiveFrom = billDate(2028, 1, 31),
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2028, 1, 1),
                    windowEnd = billDate(2028, 3, 31),
                    today = billDate(2028, 1, 1),
                ),
            )
        assertEquals(
            listOf(
                billDate(2028, 1, 31),
                billDate(2028, 2, 29),
                billDate(2028, 3, 31),
            ),
            result.newOccurrences.map { it.scheduledDate },
        )
    }

    @Test
    fun yearlyFebruary29AnchorFallsBackOnNonLeapYearsAndReturnsInLeapYears() {
        val plan =
            billPlan(
                cadence = RecurringBillCadence.YEARLY,
                anchorDate = billDate(2024, 2, 29),
                effectiveFrom = billDate(2024, 2, 29),
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2024, 1, 1),
                    windowEnd = billDate(2029, 12, 31),
                    today = billDate(2024, 1, 1),
                ),
            )
        assertEquals(
            listOf(
                billDate(2024, 2, 29),
                billDate(2025, 2, 28),
                billDate(2026, 2, 28),
                billDate(2027, 2, 28),
                billDate(2028, 2, 29),
                billDate(2029, 2, 28),
            ),
            result.newOccurrences.map { it.scheduledDate },
        )
    }

    @Test
    fun weeklyCadenceStepsSevenDays() {
        val plan =
            billPlan(
                cadence = RecurringBillCadence.WEEKLY,
                anchorDate = billDate(2026, 1, 1),
                effectiveFrom = billDate(2026, 1, 1),
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 1),
                ),
            )
        assertEquals(
            listOf(
                billDate(2026, 1, 1),
                billDate(2026, 1, 8),
                billDate(2026, 1, 15),
                billDate(2026, 1, 22),
                billDate(2026, 1, 29),
            ),
            result.newOccurrences.map { it.scheduledDate },
        )
    }

    @Test
    fun quarterlyCadenceStepsThreeCalendarMonthsWithFallback() {
        val plan =
            billPlan(
                cadence = RecurringBillCadence.QUARTERLY,
                anchorDate = billDate(2026, 1, 31),
                effectiveFrom = billDate(2026, 1, 31),
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 12, 31),
                    today = billDate(2026, 1, 1),
                ),
            )
        assertEquals(
            listOf(
                billDate(2026, 1, 31),
                billDate(2026, 4, 30),
                billDate(2026, 7, 31),
                billDate(2026, 10, 31),
            ),
            result.newOccurrences.map { it.scheduledDate },
        )
    }

    @Test
    fun repeatedSameDayWakeReturnsExactSameOccurrencesWithoutDuplicates() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 1),
            )
        val windowStart = billDate(2026, 1, 1)
        val windowEnd = billDate(2026, 3, 31)
        val today = billDate(2026, 1, 15)
        val first =
            success(
                wake(
                    plan = plan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = today,
                ),
            )
        assertEquals(3, first.newOccurrences.size)
        assertEquals(first.newOccurrences, first.occurrences)
        assertEquals(
            3,
            first.occurrences
                .map { it.key.value }
                .toSet()
                .size,
        )
        val second =
            success(
                wake(
                    plan = plan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = today,
                    existing = first.occurrences,
                ),
            )
        assertTrue(second.newOccurrences.isEmpty())
        assertEquals(first.occurrences, second.existingOccurrences)
        assertEquals(first.occurrences, second.occurrences)
        assertEquals(1, second.occurrences.count { it.scheduledDate == billDate(2026, 1, 15) })
    }

    @Test
    fun duplicateExistingOccurrenceKeysForSamePlanAreRejected() {
        val plan = billPlan(anchorDate = billDate(2026, 1, 15))
        val existing =
            occurrence(
                scheduledDate = billDate(2026, 1, 15),
                stage = RecurringBillOccurrenceStage.LINKED_CONFIRMED,
            )
        val result =
            wake(
                plan = plan,
                windowStart = billDate(2026, 1, 1),
                windowEnd = billDate(2026, 3, 31),
                today = billDate(2026, 1, 15),
                existing = listOf(existing, existing),
            )
        assertEquals(RecurringBillViolation.DuplicateExistingOccurrenceKey, failure(result))
    }

    @Test
    fun futurePlanRevisionLeavesExistingProcessedOccurrenceUntouched() {
        val processed =
            occurrence(
                scheduledDate = billDate(2026, 1, 15),
                stage = RecurringBillOccurrenceStage.LINKED_CONFIRMED,
                planRevision = 1,
            )
        val revisionTwo =
            billPlan(
                anchorDate = billDate(2026, 2, 15),
                effectiveFrom = billDate(2026, 2, 15),
                fixedAmount = money(8_800, cny),
                revision = 2,
            )
        val result =
            success(
                wake(
                    plan = revisionTwo,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 4, 30),
                    today = billDate(2026, 2, 15),
                    existing = listOf(processed),
                ),
            )
        assertEquals(listOf(processed), result.existingOccurrences)
        assertEquals(processed, result.occurrences.first())
        assertEquals(1, result.occurrences.count { it.scheduledDate == billDate(2026, 1, 15) })
        assertEquals(RecurringBillOccurrenceStage.LINKED_CONFIRMED, result.occurrences.first().stage)
        assertEquals(1, result.occurrences.first().planRevision)
        assertEquals(
            listOf(
                billDate(2026, 2, 15),
                billDate(2026, 3, 15),
                billDate(2026, 4, 15),
            ),
            result.newOccurrences.map { it.scheduledDate },
        )
        assertTrue(result.newOccurrences.all { it.planRevision == 2 })
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, result.newOccurrences.first().stage)
        assertFalse(result.newOccurrences.first().autoPostEligible)
    }

    @Test
    fun revisionWithSameAnchorAndNewAmountDoesNotRewriteExistingKey() {
        val processed =
            occurrence(
                scheduledDate = billDate(2026, 1, 15),
                stage = RecurringBillOccurrenceStage.LINKED_CONFIRMED,
                planRevision = 1,
            )
        val revisedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 1),
                fixedAmount = money(7_500, cny),
                revision = 2,
            )
        val result =
            success(
                wake(
                    plan = revisedPlan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 3, 31),
                    today = billDate(2026, 2, 15),
                    existing = listOf(processed),
                ),
            )
        assertEquals(listOf(processed), result.existingOccurrences)
        assertEquals(processed, result.occurrences.first())
        assertEquals(1, result.occurrences.first().planRevision)
        assertEquals(RecurringBillOccurrenceStage.LINKED_CONFIRMED, result.occurrences.first().stage)
        assertEquals(
            listOf(billDate(2026, 2, 15), billDate(2026, 3, 15)),
            result.newOccurrences.map { it.scheduledDate },
        )
        assertTrue(result.newOccurrences.all { it.planRevision == 2 })
        assertEquals(3, result.occurrences.size)
        assertEquals(
            3,
            result.occurrences
                .map { it.key.value }
                .toSet()
                .size,
        )
    }

    @Test
    fun existingFrozenOccurrenceIsNeverReplacedByGeneratedCandidate() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val frozen =
            occurrence(
                scheduledDate = billDate(2026, 1, 15),
                stage = RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 15),
                    existing = listOf(frozen),
                ),
            )
        assertTrue(result.newOccurrences.isEmpty())
        assertEquals(listOf(frozen), result.occurrences)
        assertEquals(RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN, result.occurrences.single().stage)
        assertFalse(result.occurrences.single().autoPostEligible)
    }

    @Test
    fun pausedPlanGeneratesNothingAndResumeDoesNotBackfillSkippedWindow() {
        val initialPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 15),
                revision = 1,
            )
        val january =
            success(
                wake(
                    plan = initialPlan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 15),
                ),
            ).newOccurrences.single()
        assertEquals(billDate(2026, 1, 15), january.scheduledDate)
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, january.stage)

        val pausedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
                paused = true,
                revision = 2,
            )
        val pausedWake =
            success(
                wake(
                    plan = pausedPlan,
                    windowStart = billDate(2026, 3, 1),
                    windowEnd = billDate(2026, 3, 31),
                    today = billDate(2026, 3, 15),
                    existing = listOf(january),
                ),
            )
        assertTrue(pausedWake.newOccurrences.isEmpty())
        val reclassifiedJanuary = pausedWake.occurrences.single()
        assertEquals(january.key, reclassifiedJanuary.key)
        assertEquals(billDate(2026, 1, 15), reclassifiedJanuary.scheduledDate)
        assertEquals(1, reclassifiedJanuary.planRevision)
        assertEquals(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, reclassifiedJanuary.stage)
        assertFalse(reclassifiedJanuary.autoPostEligible)
        assertTrue(reclassifiedJanuary.isOverdueNoBackfill)
        assertEquals(listOf(reclassifiedJanuary), pausedWake.existingOccurrences)
        assertEquals(listOf(reclassifiedJanuary), pausedWake.updatedExistingOccurrences)
        assertTrue(pausedWake.untouchedExistingOccurrences.isEmpty())

        val resumedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 3, 20),
                paused = false,
                revision = 3,
            )
        val resumedWake =
            success(
                wake(
                    plan = resumedPlan,
                    windowStart = billDate(2026, 2, 1),
                    windowEnd = billDate(2026, 4, 30),
                    today = billDate(2026, 3, 20),
                    existing = pausedWake.existingOccurrences,
                ),
            )
        assertEquals(listOf(billDate(2026, 4, 15)), resumedWake.newOccurrences.map { it.scheduledDate })
        assertEquals(listOf(reclassifiedJanuary), resumedWake.existingOccurrences)
        assertTrue(resumedWake.updatedExistingOccurrences.isEmpty())
        assertEquals(listOf(reclassifiedJanuary), resumedWake.untouchedExistingOccurrences)
        assertEquals(
            listOf(billDate(2026, 1, 15), billDate(2026, 4, 15)),
            resumedWake.occurrences.map { it.scheduledDate },
        )
        assertEquals(
            2,
            resumedWake.occurrences
                .map { it.key.value }
                .toSet()
                .size,
        )
        assertTrue(resumedWake.newOccurrences.none { it.scheduledDate < billDate(2026, 3, 20) })
        assertTrue(resumedWake.newOccurrences.all { it.stage == RecurringBillOccurrenceStage.UPCOMING })
        assertFalse(resumedWake.newOccurrences.single().autoPostEligible)
    }

    @Test
    fun overdueOccurrenceIsBlockedFromAutoPostAndMarkedNoBackfill() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 1),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 4, 30),
                    today = billDate(2026, 3, 20),
                ),
            )
        val overdue = result.newOccurrences.filter { it.scheduledDate < billDate(2026, 3, 20) }
        assertEquals(
            listOf(billDate(2026, 1, 15), billDate(2026, 2, 15), billDate(2026, 3, 15)),
            overdue.map { it.scheduledDate },
        )
        assertTrue(
            overdue.all {
                it.stage == RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW &&
                    !it.autoPostEligible &&
                    it.isOverdueNoBackfill
            },
        )
        val april = result.newOccurrences.single { it.scheduledDate == billDate(2026, 4, 15) }
        assertEquals(RecurringBillOccurrenceStage.UPCOMING, april.stage)
        assertFalse(april.autoPostEligible)
        assertFalse(april.isOverdueNoBackfill)
        assertTrue(result.newOccurrences.none { it.autoPostEligible })
    }

    @Test
    fun autoPostEligibilityRequiresEveryGateAndDefaultsAreOff() {
        val defaultPlan = billPlan(anchorDate = billDate(2026, 1, 15))
        assertEquals(RecurringBillHandlingMode.REMIND_ONLY, defaultPlan.handlingMode)
        assertFalse(defaultPlan.autoPostAuthorized)
        assertFalse(defaultPlan.paused)
        val reminder =
            success(
                wake(
                    plan = defaultPlan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 15),
                ),
            ).newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, reminder.stage)
        assertFalse(reminder.autoPostEligible)

        val draftPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.DRAFT,
                autoPostAuthorized = true,
            )
        val draft =
            success(
                wake(
                    plan = draftPlan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 15),
                ),
            ).newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DRAFT_READY, draft.stage)
        assertFalse(draft.autoPostEligible)

        val authorizedModeWithoutOptIn =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = false,
            )
        val gatedOff =
            success(
                wake(
                    plan = authorizedModeWithoutOptIn,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 15),
                ),
            ).newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, gatedOff.stage)
        assertFalse(gatedOff.autoPostEligible)

        val authorizedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val authorizedWindow =
            success(
                wake(
                    plan = authorizedPlan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 2, 28),
                    today = billDate(2026, 1, 15),
                ),
            )
        val eligible = authorizedWindow.newOccurrences.single { it.scheduledDate == billDate(2026, 1, 15) }
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, eligible.stage)
        assertTrue(eligible.autoPostEligible)
        assertFalse(eligible.isOverdueNoBackfill)
        val future = authorizedWindow.newOccurrences.single { it.scheduledDate == billDate(2026, 2, 15) }
        assertEquals(RecurringBillOccurrenceStage.UPCOMING, future.stage)
        assertFalse(future.autoPostEligible)
        assertFalse(future.isOverdueNoBackfill)
    }

    @Test
    fun estimatedAmountIsNeverEligibleForAutoPostEvenWhenAuthorized() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                amountKind = RecurringBillAmountKind.ESTIMATED,
                fixedAmount = null,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 1, 31),
                    today = billDate(2026, 1, 15),
                ),
            )
        val occurrence = result.newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, occurrence.stage)
        assertFalse(occurrence.autoPostEligible)
        assertFalse(occurrence.isOverdueNoBackfill)
    }

    @Test
    fun invertedAndExcessiveWindowsAreRejectedWithTypedViolations() {
        val plan = billPlan(anchorDate = billDate(2026, 1, 31))
        val inverted =
            wake(
                plan = plan,
                windowStart = billDate(2026, 3, 1),
                windowEnd = billDate(2026, 2, 1),
                today = billDate(2026, 2, 1),
            )
        assertEquals(RecurringBillViolation.InvertedGenerationWindow, failure(inverted))

        val excessive =
            wake(
                plan = plan,
                windowStart = billDate(2026, 1, 1),
                windowEnd = billDate(2036, 12, 31),
                today = billDate(2026, 1, 1),
            )
        assertEquals(RecurringBillViolation.GenerationWindowTooLarge, failure(excessive))

        val fullRange =
            wake(
                plan = plan,
                windowStart = billDate(1, 1, 1),
                windowEnd = billDate(9999, 12, 31),
                today = billDate(2026, 1, 1),
            )
        assertEquals(RecurringBillViolation.GenerationWindowTooLarge, failure(fullRange))

        val boundaryPlan =
            billPlan(
                anchorDate = billDate(2025, 1, 1),
                effectiveFrom = billDate(2025, 1, 1),
            )
        val acceptedBoundary =
            success(
                wake(
                    plan = boundaryPlan,
                    windowStart = billDate(2025, 1, 1),
                    windowEnd = billDate(2035, 1, 8),
                    today = billDate(2025, 1, 1),
                ),
            )
        assertEquals(billDate(2025, 1, 1), acceptedBoundary.newOccurrences.first().scheduledDate)
        assertEquals(billDate(2035, 1, 1), acceptedBoundary.newOccurrences.last().scheduledDate)
        val rejectedBoundary =
            wake(
                plan = boundaryPlan,
                windowStart = billDate(2025, 1, 1),
                windowEnd = billDate(2035, 1, 9),
                today = billDate(2025, 1, 1),
            )
        assertEquals(RecurringBillViolation.GenerationWindowTooLarge, failure(rejectedBoundary))
    }

    @Test
    fun effectiveBoundsClipGenerationAndWindowOutsidePlanReturnsEmpty() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 31),
                effectiveFrom = billDate(2026, 2, 1),
                effectiveUntil = billDate(2026, 4, 30),
            )
        val result =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 1, 1),
                    windowEnd = billDate(2026, 6, 30),
                    today = billDate(2026, 1, 1),
                ),
            )
        assertEquals(
            listOf(billDate(2026, 2, 28), billDate(2026, 3, 31), billDate(2026, 4, 30)),
            result.newOccurrences.map { it.scheduledDate },
        )
        val outside =
            success(
                wake(
                    plan = plan,
                    windowStart = billDate(2026, 6, 1),
                    windowEnd = billDate(2026, 6, 30),
                    today = billDate(2026, 6, 30),
                ),
            )
        assertTrue(outside.newOccurrences.isEmpty())
        assertTrue(outside.occurrences.isEmpty())
    }

    @Test
    fun occurrenceKeyIsDerivedOnlyFromLedgerPlanAndScheduledDate() {
        val date = billDate(2026, 1, 31)
        val revisionOne = billPlan(anchorDate = date, fixedAmount = money(100, cny), revision = 1)
        val revisionSeven = billPlan(anchorDate = date, fixedAmount = money(900, cny), revision = 7)
        val key = RecurringBillOccurrenceKey(ledgerId = ledgerId, planId = planId, scheduledDate = date)
        assertEquals("v1|10:ledger-b14|8:plan-b14|2026-01-31", key.value)
        assertEquals(
            RecurringBillOccurrenceKey(revisionOne.ledgerId, revisionOne.planId, date),
            RecurringBillOccurrenceKey(revisionSeven.ledgerId, revisionSeven.planId, date),
        )
        val otherLedgerKey =
            RecurringBillOccurrenceKey(
                ledgerId = LedgerId("ledger-other"),
                planId = planId,
                scheduledDate = date,
            )
        assertTrue(otherLedgerKey.value != key.value)
    }

    @Test
    fun planFactoryValidatesAmountAndEffectiveRangeConfiguration() {
        assertEquals(
            RecurringBillViolation.PlanIdRequired,
            failure(
                RecurringBillPlan.create(
                    planId = RecurringBillPlanId(" "),
                    ledgerId = ledgerId,
                    cadence = RecurringBillCadence.MONTHLY,
                    anchorDate = billDate(2026, 1, 31),
                    amountKind = RecurringBillAmountKind.FIXED,
                    fixedAmount = money(100, cny),
                ),
            ),
        )
        assertEquals(
            RecurringBillViolation.FixedAmountRequired,
            failure(
                RecurringBillPlan.create(
                    planId = planId,
                    ledgerId = ledgerId,
                    cadence = RecurringBillCadence.MONTHLY,
                    anchorDate = billDate(2026, 1, 31),
                    amountKind = RecurringBillAmountKind.FIXED,
                ),
            ),
        )
        assertEquals(
            RecurringBillViolation.FixedAmountMustBePositive,
            failure(
                RecurringBillPlan.create(
                    planId = planId,
                    ledgerId = ledgerId,
                    cadence = RecurringBillCadence.MONTHLY,
                    anchorDate = billDate(2026, 1, 31),
                    amountKind = RecurringBillAmountKind.FIXED,
                    fixedAmount = money(0, cny),
                ),
            ),
        )
        assertEquals(
            RecurringBillViolation.FixedAmountNotAllowedForEstimatedAmount,
            failure(
                RecurringBillPlan.create(
                    planId = planId,
                    ledgerId = ledgerId,
                    cadence = RecurringBillCadence.MONTHLY,
                    anchorDate = billDate(2026, 1, 31),
                    amountKind = RecurringBillAmountKind.ESTIMATED,
                    fixedAmount = money(100, cny),
                ),
            ),
        )
        assertEquals(
            RecurringBillViolation.EffectiveUntilBeforeEffectiveFrom,
            failure(
                RecurringBillPlan.create(
                    planId = planId,
                    ledgerId = ledgerId,
                    cadence = RecurringBillCadence.MONTHLY,
                    anchorDate = billDate(2026, 1, 31),
                    amountKind = RecurringBillAmountKind.ESTIMATED,
                    effectiveFrom = billDate(2026, 3, 1),
                    effectiveUntil = billDate(2026, 2, 28),
                ),
            ),
        )
        val fixed = billPlan(anchorDate = billDate(2026, 1, 31))
        assertEquals(31, fixed.anchorDayOfMonth)
        assertEquals(RecurringBillHandlingMode.REMIND_ONLY, fixed.handlingMode)
        assertFalse(fixed.autoPostAuthorized)
        assertFalse(fixed.paused)
        assertEquals(1, fixed.revision)
    }

    @Test
    fun existingUnprocessedOccurrenceTransitionsAcrossDayRollover() {
        val plan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val windowStart = billDate(2026, 1, 1)
        val windowEnd = billDate(2026, 1, 31)
        val upcomingWake =
            success(
                wake(
                    plan = plan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 1, 14),
                ),
            )
        val upcoming = upcomingWake.newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.UPCOMING, upcoming.stage)
        assertFalse(upcoming.autoPostEligible)
        assertFalse(upcoming.isOverdueNoBackfill)

        val dueWake =
            success(
                wake(
                    plan = plan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 1, 15),
                    existing = upcomingWake.occurrences,
                ),
            )
        assertTrue(dueWake.newOccurrences.isEmpty())
        val due = dueWake.occurrences.single()
        assertEquals(upcoming.key, due.key)
        assertEquals(upcoming.scheduledDate, due.scheduledDate)
        assertEquals(upcoming.planRevision, due.planRevision)
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, due.stage)
        assertTrue(due.autoPostEligible)
        assertFalse(due.isOverdueNoBackfill)
        assertEquals(listOf(due), dueWake.existingOccurrences)
        assertEquals(listOf(due), dueWake.updatedExistingOccurrences)
        assertTrue(dueWake.untouchedExistingOccurrences.isEmpty())

        val overdueWake =
            success(
                wake(
                    plan = plan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 1, 16),
                    existing = dueWake.occurrences,
                ),
            )
        assertTrue(overdueWake.newOccurrences.isEmpty())
        val overdue = overdueWake.occurrences.single()
        assertEquals(upcoming.key, overdue.key)
        assertEquals(upcoming.scheduledDate, overdue.scheduledDate)
        assertEquals(1, overdue.planRevision)
        assertEquals(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, overdue.stage)
        assertFalse(overdue.autoPostEligible)
        assertTrue(overdue.isOverdueNoBackfill)
        assertEquals(listOf(overdue), overdueWake.existingOccurrences)
        assertEquals(listOf(overdue), overdueWake.updatedExistingOccurrences)
        assertTrue(overdueWake.untouchedExistingOccurrences.isEmpty())

        val repeatedOverdueWake =
            success(
                wake(
                    plan = plan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 1, 16),
                    existing = overdueWake.occurrences,
                ),
            )
        assertTrue(repeatedOverdueWake.newOccurrences.isEmpty())
        assertTrue(repeatedOverdueWake.updatedExistingOccurrences.isEmpty())
        assertEquals(listOf(overdue), repeatedOverdueWake.untouchedExistingOccurrences)
        assertEquals(listOf(overdue), repeatedOverdueWake.occurrences)
    }

    @Test
    fun authorizationWithdrawalOrHandlingModeChangeClearsExistingAutoPostEligibility() {
        val anchor = billDate(2026, 1, 15)
        val windowStart = billDate(2026, 1, 1)
        val windowEnd = billDate(2026, 1, 31)
        val authorizedPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val initial =
            success(
                wake(
                    plan = authorizedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                ),
            )
        val eligible = initial.newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, eligible.stage)
        assertTrue(eligible.autoPostEligible)

        val withdrawnPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = false,
                revision = 2,
            )
        val withdrawnWake =
            success(
                wake(
                    plan = withdrawnPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                    existing = initial.occurrences,
                ),
            )
        assertTrue(withdrawnWake.newOccurrences.isEmpty())
        val withdrawn = withdrawnWake.occurrences.single()
        assertEquals(eligible.key, withdrawn.key)
        assertEquals(1, withdrawn.planRevision)
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, withdrawn.stage)
        assertFalse(withdrawn.autoPostEligible)
        assertFalse(withdrawn.isOverdueNoBackfill)
        assertEquals(listOf(withdrawn), withdrawnWake.updatedExistingOccurrences)
        assertTrue(withdrawnWake.untouchedExistingOccurrences.isEmpty())

        val reminderOnlyPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
                autoPostAuthorized = true,
                revision = 3,
            )
        val reminderWake =
            success(
                wake(
                    plan = reminderOnlyPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                    existing = initial.occurrences,
                ),
            )
        assertTrue(reminderWake.newOccurrences.isEmpty())
        val reminder = reminderWake.occurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, reminder.stage)
        assertFalse(reminder.autoPostEligible)
        assertFalse(reminder.isOverdueNoBackfill)
        assertEquals(1, reminder.planRevision)
        assertEquals(listOf(reminder), reminderWake.updatedExistingOccurrences)
        assertTrue(reminderWake.untouchedExistingOccurrences.isEmpty())

        val draftPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.DRAFT,
                autoPostAuthorized = true,
                revision = 4,
            )
        val draftWake =
            success(
                wake(
                    plan = draftPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                    existing = reminderWake.occurrences,
                ),
            )
        assertTrue(draftWake.newOccurrences.isEmpty())
        val draft = draftWake.occurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DRAFT_READY, draft.stage)
        assertFalse(draft.autoPostEligible)
        assertFalse(draft.isOverdueNoBackfill)
        assertEquals(1, draft.planRevision)
        assertEquals(listOf(draft), draftWake.updatedExistingOccurrences)
        assertTrue(draftWake.untouchedExistingOccurrences.isEmpty())

        val afterDraftWake =
            success(
                wake(
                    plan = authorizedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 1, 16),
                    existing = draftWake.occurrences,
                ),
            )
        assertTrue(afterDraftWake.newOccurrences.isEmpty())
        assertTrue(afterDraftWake.updatedExistingOccurrences.isEmpty())
        assertEquals(listOf(draft), afterDraftWake.untouchedExistingOccurrences)
        assertEquals(listOf(draft), afterDraftWake.occurrences)
    }

    @Test
    fun pausingPlanClearsExistingDueTodayAutoPostEligibility() {
        val anchor = billDate(2026, 1, 15)
        val windowStart = billDate(2026, 1, 1)
        val windowEnd = billDate(2026, 1, 31)
        val activePlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val initial =
            success(
                wake(
                    plan = activePlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                ),
            )
        val eligible = initial.newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, eligible.stage)
        assertTrue(eligible.autoPostEligible)

        val pausedPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
                paused = true,
                revision = 2,
            )
        val pausedWake =
            success(
                wake(
                    plan = pausedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                    existing = initial.occurrences,
                ),
            )
        assertTrue(pausedWake.newOccurrences.isEmpty())
        val paused = pausedWake.occurrences.single()
        assertEquals(eligible.key, paused.key)
        assertEquals(1, paused.planRevision)
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, paused.stage)
        assertFalse(paused.autoPostEligible)
        assertFalse(paused.isOverdueNoBackfill)
        assertEquals(listOf(paused), pausedWake.existingOccurrences)
        assertEquals(listOf(paused), pausedWake.updatedExistingOccurrences)
        assertTrue(pausedWake.untouchedExistingOccurrences.isEmpty())
    }

    @Test
    fun revisingPlanToEstimatedClearsExistingDueTodayAutoPostEligibility() {
        val anchor = billDate(2026, 1, 15)
        val windowStart = billDate(2026, 1, 1)
        val windowEnd = billDate(2026, 1, 31)
        val fixedPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val initial =
            success(
                wake(
                    plan = fixedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                ),
            )
        val eligible = initial.newOccurrences.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, eligible.stage)
        assertTrue(eligible.autoPostEligible)

        val estimatedPlan =
            billPlan(
                anchorDate = anchor,
                effectiveFrom = anchor,
                amountKind = RecurringBillAmountKind.ESTIMATED,
                fixedAmount = null,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
                revision = 2,
            )
        val revisedWake =
            success(
                wake(
                    plan = estimatedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = anchor,
                    existing = initial.occurrences,
                ),
            )
        assertTrue(revisedWake.newOccurrences.isEmpty())
        val revised = revisedWake.occurrences.single()
        assertEquals(eligible.key, revised.key)
        assertEquals(1, revised.planRevision)
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, revised.stage)
        assertFalse(revised.autoPostEligible)
        assertFalse(revised.isOverdueNoBackfill)
        assertEquals(listOf(revised), revisedWake.existingOccurrences)
        assertEquals(listOf(revised), revisedWake.updatedExistingOccurrences)
        assertTrue(revisedWake.untouchedExistingOccurrences.isEmpty())
    }

    @Test
    fun processedAndFrozenStagesRemainUntouchedAcrossRolloverPauseAndRevision() {
        val linked =
            occurrence(
                scheduledDate = billDate(2026, 1, 15),
                stage = RecurringBillOccurrenceStage.LINKED_CONFIRMED,
                planRevision = 1,
            )
        val draftReady =
            occurrence(
                scheduledDate = billDate(2026, 2, 15),
                stage = RecurringBillOccurrenceStage.DRAFT_READY,
                planRevision = 1,
            )
        val skipped =
            occurrence(
                scheduledDate = billDate(2026, 3, 15),
                stage = RecurringBillOccurrenceStage.SKIPPED,
                planRevision = 1,
            )
        val frozen =
            occurrence(
                scheduledDate = billDate(2026, 4, 15),
                stage = RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
                planRevision = 1,
            )
        val existing = listOf(linked, draftReady, skipped, frozen)
        val windowStart = billDate(2026, 1, 1)
        val windowEnd = billDate(2026, 4, 30)
        val authorizedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
            )
        val rolloverWake =
            success(
                wake(
                    plan = authorizedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 2, 15),
                    existing = existing,
                ),
            )
        assertTrue(rolloverWake.newOccurrences.isEmpty())
        assertTrue(rolloverWake.updatedExistingOccurrences.isEmpty())
        assertEquals(existing, rolloverWake.existingOccurrences)
        assertEquals(existing, rolloverWake.untouchedExistingOccurrences)
        assertEquals(existing, rolloverWake.occurrences)
        val untouchedDraft = rolloverWake.occurrences.single { it.scheduledDate == billDate(2026, 2, 15) }
        assertEquals(RecurringBillOccurrenceStage.DRAFT_READY, untouchedDraft.stage)
        assertFalse(untouchedDraft.autoPostEligible)
        assertFalse(untouchedDraft.isOverdueNoBackfill)
        assertEquals(1, untouchedDraft.planRevision)

        val pausedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 15),
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
                paused = true,
                revision = 2,
            )
        val pausedWake =
            success(
                wake(
                    plan = pausedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 3, 20),
                    existing = rolloverWake.occurrences,
                ),
            )
        assertTrue(pausedWake.newOccurrences.isEmpty())
        assertTrue(pausedWake.updatedExistingOccurrences.isEmpty())
        assertEquals(existing, pausedWake.existingOccurrences)
        assertEquals(existing, pausedWake.untouchedExistingOccurrences)
        assertEquals(existing, pausedWake.occurrences)

        val estimatedRevisedPlan =
            billPlan(
                anchorDate = billDate(2026, 1, 15),
                effectiveFrom = billDate(2026, 1, 15),
                amountKind = RecurringBillAmountKind.ESTIMATED,
                fixedAmount = null,
                handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED,
                autoPostAuthorized = true,
                paused = false,
                revision = 3,
            )
        val revisedWake =
            success(
                wake(
                    plan = estimatedRevisedPlan,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    today = billDate(2026, 4, 15),
                    existing = pausedWake.occurrences,
                ),
            )
        assertTrue(revisedWake.newOccurrences.isEmpty())
        assertTrue(revisedWake.updatedExistingOccurrences.isEmpty())
        assertEquals(existing, revisedWake.existingOccurrences)
        assertEquals(existing, revisedWake.untouchedExistingOccurrences)
        assertEquals(existing, revisedWake.occurrences)
    }
}

private inline fun <reified T> success(result: RecurringBillResult<T>): T = assertIs<RecurringBillResult.Success<T>>(result).value

private fun failure(result: RecurringBillResult<*>): RecurringBillViolation = assertIs<RecurringBillResult.Failure>(result).violation
