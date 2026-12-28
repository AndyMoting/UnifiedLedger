package com.unifiedledger.ui.shell

import com.unifiedledger.application.RecurringBillAutoPostReadiness
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillOccurrenceView
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RecurringBillPlanRevisionRecord
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.maskAmountText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B14 (T19) recurring-bill presentation contracts: the exact overdue no-backfill copy, month-end
 * anchor explanation, integer-only amount handling with the privacy mask, explicit-only match
 * selection, the default-off auto-post authorization gate, and the frozen four-tab shell.
 */
class DarkRecurringBillPresentationTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val ledgerId = LedgerId("ledger-a")
    private val planId = RecurringBillPlanId("plan-1")
    private val createdAt = Instant.parse("2026-03-01T00:00:00Z")

    @Test
    fun overdueCopyAndStageLabelsAreExact() {
        assertEquals("已过期 · 仅提醒或转草稿，不自动补记", DARK_RECURRING_BILL_OVERDUE_COPY)
        assertEquals(
            DARK_RECURRING_BILL_OVERDUE_COPY,
            darkRecurringBillStageLabel(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW),
        )
        assertEquals(
            DARK_RECURRING_BILL_OVERDUE_COPY,
            darkRecurringBillStageCopy(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, true),
        )
        assertFalse(
            darkRecurringBillStageAllowsManualHandling(
                RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW,
                true,
            ),
            "the no-backfill helper never treats overdue as auto handling",
        )
        assertTrue(
            darkRecurringBillStageAllowsManualHandlingWithoutBackfill(
                RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW,
            ),
            "overdue occurrences still allow reminder or draft handling",
        )
        assertFalse(
            darkRecurringBillStageAllowsManualHandlingWithoutBackfill(
                RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN,
            ),
        )
    }

    @Test
    fun monthEndAnchorNoteAndWindowCoverShortMonthsAndYearRollover() {
        assertEquals("1/31→2/28/29→3/31", DARK_RECURRING_BILL_MONTH_END_NOTE)
        assertEquals(
            DARK_RECURRING_BILL_MONTH_END_NOTE,
            darkRecurringBillRevisionAnchorNote(RecurringBillDate(2026, 1, 31)),
        )
        assertEquals(
            DARK_RECURRING_BILL_MONTH_END_NOTE,
            darkRecurringBillRevisionAnchorNote(RecurringBillDate(2026, 2, 28)),
        )
        assertNull(darkRecurringBillRevisionAnchorNote(RecurringBillDate(2026, 2, 27)))

        assertEquals(
            RecurringBillDate(2026, 1, 1) to RecurringBillDate(2026, 3, 31),
            darkRecurringBillWindow(RecurringBillDate(2026, 1, 15)),
        )
        assertEquals(
            RecurringBillDate(2027, 11, 1) to RecurringBillDate(2028, 1, 31),
            darkRecurringBillWindow(RecurringBillDate(2027, 11, 30)),
            "the window starts at the current month and ends two months ahead across the year boundary",
        )
    }

    @Test
    fun amountsParseAndFormatWithIntegerMinorUnitsAndMaskWithoutChangingValues() {
        assertEquals(1_234L, darkRecurringBillParseMinor("12.34", 2))
        assertEquals(123_400L, darkRecurringBillParseMinor("1,234", 2))
        assertEquals(123_450L, darkRecurringBillParseMinor("1,234.50", 2))
        assertEquals(1_234L, darkRecurringBillParseMinor("12.340", 2))
        assertEquals(12L, darkRecurringBillParseMinor("12.00", 0))
        assertEquals(1L, darkRecurringBillParseMinor(".01", 2))
        assertNull(darkRecurringBillParseMinor("12.345", 2))
        assertNull(darkRecurringBillParseMinor("", 2))
        assertNull(darkRecurringBillParseMinor(".", 2))
        assertNull(darkRecurringBillParseMinor("abc", 2))
        assertNull(darkRecurringBillParseMinor("12.34", 19))

        assertEquals("12.34", darkRecurringBillMinorInputText(1_234L, cny))
        assertEquals("CNY 12.34", darkRecurringBillMinorText(1_234L, cny))
        assertEquals("CNY 1,234.50", darkRecurringBillMinorText(123_450L, cny))
        assertEquals("估算金额", darkRecurringBillAmountText(null))

        val plain = "CNY 1,234.50"
        assertEquals(plain, darkRecurringBillMaskedAmountText(plain, masked = false))
        assertEquals(maskAmountText(plain), darkRecurringBillMaskedAmountText(plain, masked = true))
        assertEquals(
            maskAmountText(plain),
            darkRecurringBillMaskedAmount(Money.ofMinor(123_450L, cny), masked = true),
        )
        assertEquals(plain, darkRecurringBillMaskedAmount(Money.ofMinor(123_450L, cny), masked = false))
    }

    @Test
    fun matchReviewNeverAutoSelectsAndKeepsAmountOnlyUnlinkable() {
        val dateAmountCandidate =
            candidate(
                id = "candidate-date",
                transactionId = TransactionId("tx-1"),
                kind = RecurringBillEvidenceKind.DATE_AMOUNT,
                state = RecurringBillMatchCandidateState.PENDING,
            )
        val amountOnlyCandidate =
            candidate(
                id = "candidate-amount",
                transactionId = TransactionId("tx-2"),
                kind = RecurringBillEvidenceKind.AMOUNT_ONLY,
                state = RecurringBillMatchCandidateState.PENDING,
            )
        val view = occurrenceView(listOf(dateAmountCandidate, amountOnlyCandidate))

        val model = darkRecurringBillMatchReview(view)

        assertNull(model.autoSelectedCandidateId)
        assertEquals(DARK_RECURRING_BILL_MULTI_CANDIDATE_COPY, model.multiCandidateNotice)
        assertEquals("关联这一笔", model.linkActionLabel)
        assertEquals("都不是", model.rejectActionLabel)
        assertEquals(2, model.candidates.size)
        val dateModel = model.candidates.first { it.candidateId == "candidate-date" }
        val amountModel = model.candidates.first { it.candidateId == "candidate-amount" }
        assertTrue(dateModel.selectableForLink)
        assertFalse(amountModel.selectableForLink)
        assertTrue(amountModel.isAmountOnly)

        val single = darkRecurringBillMatchReview(occurrenceView(listOf(dateAmountCandidate)))
        assertNull(single.autoSelectedCandidateId)
        assertNull(single.multiCandidateNotice)
    }

    @Test
    fun autoPostGateDefaultsOffAndListsEveryBlockingGate() {
        val plan = planRecord(handlingMode = RecurringBillHandlingMode.REMIND_ONLY, authorized = false)
        val blocked =
            darkRecurringBillAutoPostGatePresentation(
                plan,
                RecurringBillAutoPostReadiness(
                    fixedAmountReady = true,
                    crossEntryDedupeReady = false,
                    manualConflictReviewReady = false,
                ),
            )
        assertFalse(blocked.authorizedByDefault)
        assertFalse(blocked.currentlyAuthorized)
        assertFalse(blocked.canEnable)
        assertEquals(DARK_RECURRING_BILL_AUTO_POST_WARNING, blocked.warning)
        assertEquals(
            listOf("存在未完成的本期占用", "存在待核对的候选匹配"),
            blocked.blockingGateLabels,
        )

        val ready =
            darkRecurringBillAutoPostGatePresentation(
                plan,
                RecurringBillAutoPostReadiness(
                    fixedAmountReady = true,
                    crossEntryDedupeReady = true,
                    manualConflictReviewReady = true,
                ),
            )
        assertFalse(ready.authorizedByDefault)
        assertTrue(ready.canEnable)
        assertEquals(emptyList(), ready.blockingGateLabels)

        val authorized =
            planRecord(handlingMode = RecurringBillHandlingMode.AUTO_POST_AUTHORIZED, authorized = true)
        val authorizedGate =
            darkRecurringBillAutoPostGatePresentation(
                authorized,
                RecurringBillAutoPostReadiness(true, true, true),
            )
        assertTrue(authorizedGate.currentlyAuthorized)
        assertFalse(authorizedGate.canEnable)
        assertTrue(authorizedGate.canDisable)

        val estimated = planRecord(handlingMode = RecurringBillHandlingMode.REMIND_ONLY, authorized = false, fixed = false)
        val estimatedGate =
            darkRecurringBillAutoPostGatePresentation(
                estimated,
                RecurringBillAutoPostReadiness(
                    fixedAmountReady = false,
                    crossEntryDedupeReady = true,
                    manualConflictReviewReady = true,
                ),
            )
        assertFalse(estimatedGate.canEnable)
        assertTrue(estimatedGate.blockingGateLabels.contains("需固定金额"))
        assertNotNull(darkRecurringBillFailureMessage(com.unifiedledger.application.RecurringBillFailure.OCCURRENCE_CLAIM_CONFLICT))
    }

    @Test
    fun shellKeepsExactlyFourTabsWithoutTurningRecurringBillsIntoATab() {
        assertEquals(4, DarkShellTab.entries.size)
        assertEquals(listOf("账本", "日历", "洞察", "资产"), DarkShellTab.entries.map { it.label })
        assertFalse(DarkShellTab.entries.any { it.label == "周期账单" })
        assertEquals("周期账单", DarkMineHubPage.RECURRING_BILLS.title)
    }

    private fun occurrenceView(
        candidates: List<RecurringBillMatchCandidateRecord>,
    ): RecurringBillOccurrenceView {
        val date = RecurringBillDate(2026, 3, 15)
        val key = RecurringBillOccurrenceKey(ledgerId, planId, date)
        return RecurringBillOccurrenceView(
            occurrence =
                RecurringBillOccurrenceRecord(
                    ledgerId = ledgerId,
                    planId = planId,
                    key = key,
                    scheduledDate = date,
                    planRevision = 1,
                    stage = RecurringBillOccurrenceStage.DUE_REMINDER,
                    autoPostEligible = false,
                    isOverdueNoBackfill = false,
                    createdAt = createdAt,
                    updatedAt = createdAt,
                ),
            planName = "房租",
            revision = revisionRecord(),
            candidates = candidates,
            links = emptyList(),
            openDraft = null,
            autoPostAttempt = null,
        )
    }

    private fun candidate(
        id: String,
        transactionId: TransactionId?,
        kind: RecurringBillEvidenceKind,
        state: RecurringBillMatchCandidateState,
    ): RecurringBillMatchCandidateRecord =
        RecurringBillMatchCandidateRecord(
            ledgerId = ledgerId,
            candidateId = id,
            planId = planId,
            occurrenceKey = RecurringBillOccurrenceKey(ledgerId, planId, RecurringBillDate(2026, 3, 15)).value,
            transactionId = transactionId,
            importCandidateId = null,
            evidenceKind = kind,
            state = state,
            evidenceRef = null,
            createdAt = createdAt,
            decidedAt = null,
        )

    private fun planRecord(
        handlingMode: RecurringBillHandlingMode,
        authorized: Boolean,
        fixed: Boolean = true,
    ): RecurringBillPlanRecord =
        RecurringBillPlanRecord(
            ledgerId = ledgerId,
            planId = planId,
            name = "房租",
            currentRevision = 1,
            current =
                revisionRecord(
                    handlingMode = handlingMode,
                    authorized = authorized,
                    fixed = fixed,
                ),
            createdAt = createdAt,
            updatedAt = createdAt,
        )

    private fun revisionRecord(
        handlingMode: RecurringBillHandlingMode = RecurringBillHandlingMode.REMIND_ONLY,
        authorized: Boolean = false,
        fixed: Boolean = true,
    ): RecurringBillPlanRevisionRecord =
        RecurringBillPlanRevisionRecord(
            ledgerId = ledgerId,
            planId = planId,
            revision = 1,
            cadence = RecurringBillCadence.MONTHLY,
            anchorDate = RecurringBillDate(2026, 3, 15),
            amountKind = if (fixed) RecurringBillAmountKind.FIXED else RecurringBillAmountKind.ESTIMATED,
            fixedAmount = if (fixed) Money.ofMinor(358_000L, cny) else null,
            currency = cny,
            handlingMode = handlingMode,
            autoPostAuthorized = authorized,
            paused = false,
            effectiveFrom = RecurringBillDate(2026, 3, 15),
            effectiveUntil = null,
            paymentAccountId = AccountId("account-pay"),
            categoryId = CategoryId("category-food"),
            note = "",
            createdAt = createdAt,
        )
}
