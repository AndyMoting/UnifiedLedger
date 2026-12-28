package com.unifiedledger.ui.shell

import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RecurringBillAutoPostAttemptRecord
import com.unifiedledger.application.RecurringBillAutoPostAttemptState
import com.unifiedledger.application.RecurringBillAutoPostGuard
import com.unifiedledger.application.RecurringBillAutoPostReadiness
import com.unifiedledger.application.RecurringBillDraftRecord
import com.unifiedledger.application.RecurringBillDraftState
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimRecord
import com.unifiedledger.application.RecurringBillOccurrenceClaimantKind
import com.unifiedledger.application.RecurringBillOccurrenceLinkRecord
import com.unifiedledger.application.RecurringBillOccurrenceLinkSource
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillOccurrenceView
import com.unifiedledger.application.RecurringBillOperations
import com.unifiedledger.application.RecurringBillPersistencePort
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RecurringBillPlanRevisionRecord
import com.unifiedledger.application.RecurringBillReminderRecord
import com.unifiedledger.application.RecurringBillTransactionPosting
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SummarizeLedgerActivity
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
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.DarkInsightsFakeReadPort
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.LedgerRuntimeOwner
import com.unifiedledger.ui.LedgerStartupResult
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.darkInsightsAssetCnyId
import com.unifiedledger.ui.darkInsightsCatalogFor
import com.unifiedledger.ui.maskAmountText
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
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
    fun settledImportReviewIsPresentedButCannotBeLinkedAgain() {
        val suspect =
            candidate(
                id = "suspect",
                transactionId = TransactionId("already-linked"),
                kind = RecurringBillEvidenceKind.DATE_AMOUNT,
                state = RecurringBillMatchCandidateState.PENDING,
            ).copy(
                importCandidateId = "pending-import",
                evidenceRef = com.unifiedledger.application.RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX + "evidence",
            )
        val view = occurrenceView(listOf(suspect))
        val model = darkRecurringBillMatchReview(view.copy(occurrence = view.occurrence.copy(stage = RecurringBillOccurrenceStage.LINKED_CONFIRMED)))
        val row = model.candidates.single()
        assertTrue(row.isSettledImportReview)
        assertFalse(row.selectableForLink)
        assertEquals(TransactionId("already-linked"), row.transactionId)
        assertEquals("pending-import", row.importCandidateId)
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

    @Test
    fun gatewaySavePlanCreateAndUpdateReconcileOccurrencesInsideTheSameWrite() =
        runBlocking {
            val fixture = gatewayRecurringFixture()
            val created =
                fixture.gateway.savePlan(
                    gatewayRecurringPlanInput(
                        fixture,
                        anchor = RecurringBillDate(2026, 11, 15),
                        effectiveFrom = RecurringBillDate(2026, 11, 15),
                    ),
                    expectedRevision = null,
                )
            assertEquals(DarkRecurringBillCommandOutcome.Applied("计划已保存"), created)
            val initial = fixture.store.loadOccurrences(fixture.ledgerId, fixture.planId)
            assertEquals(
                setOf(
                    RecurringBillDate(2026, 11, 15),
                    RecurringBillDate(2026, 12, 15),
                    RecurringBillDate(2027, 1, 15),
                ),
                initial.map { it.scheduledDate }.toSet(),
                "a successful create reconciles the current window immediately, with no separate refresh call",
            )
            val keys = initial.map { it.key.value }.toSet()
            val updated =
                fixture.gateway.savePlan(
                    gatewayRecurringPlanInput(
                        fixture,
                        anchor = RecurringBillDate(2026, 11, 20),
                        effectiveFrom = RecurringBillDate(2026, 11, 1),
                    ),
                    expectedRevision = 1,
                )
            assertEquals(DarkRecurringBillCommandOutcome.Applied("计划已保存"), updated)
            val rescheduled = fixture.store.loadOccurrences(fixture.ledgerId, fixture.planId)
            assertEquals(keys, rescheduled.map { it.key.value }.toSet(), "the anchor edit keeps the stable occurrence keys")
            assertEquals(
                setOf(
                    RecurringBillDate(2026, 11, 20),
                    RecurringBillDate(2026, 12, 20),
                    RecurringBillDate(2027, 1, 20),
                ),
                rescheduled.map { it.scheduledDate }.toSet(),
                "the save itself moves the old dates to the new anchor rather than leaving a stale row",
            )
            assertEquals(0, fixture.store.supersessionCount)
            assertEquals(2, fixture.store.loadPlan(fixture.ledgerId, fixture.planId)?.currentRevision)
            assertEquals(2, fixture.callbackCount[0])
        }

    @Test
    fun gatewaySavePlanReportsSavedButRefreshRequiredWhenReconciliationFailsAndRecoversOnRefresh() =
        runBlocking {
            val fixture = gatewayRecurringFixture()
            val created =
                fixture.gateway.savePlan(
                    gatewayRecurringPlanInput(
                        fixture,
                        anchor = RecurringBillDate(2026, 11, 15),
                        effectiveFrom = RecurringBillDate(2026, 11, 15),
                    ),
                    expectedRevision = null,
                )
            assertEquals(DarkRecurringBillCommandOutcome.Applied("计划已保存"), created)
            fixture.store.failOccurrenceLoad = true
            val updated =
                fixture.gateway.savePlan(
                    gatewayRecurringPlanInput(
                        fixture,
                        anchor = RecurringBillDate(2026, 11, 20),
                        effectiveFrom = RecurringBillDate(2026, 11, 1),
                    ),
                    expectedRevision = 1,
                )
            val rejected = assertIs<DarkRecurringBillCommandOutcome.Rejected>(updated)
            assertTrue(rejected.message.contains("计划已保存"), "the rejection must state that the plan itself is saved")
            assertTrue(rejected.message.contains("刷新"), "the rejection must tell the user to retry the occurrence refresh")
            assertEquals(
                2,
                fixture.store.loadPlan(fixture.ledgerId, fixture.planId)?.currentRevision,
                "the plan update is already committed when the reconciliation fails",
            )
            assertEquals(1, fixture.callbackCount[0], "only the successful create notifies the write-success callback")
            fixture.store.failOccurrenceLoad = false
            assertEquals(
                setOf(
                    RecurringBillDate(2026, 11, 15),
                    RecurringBillDate(2026, 12, 15),
                    RecurringBillDate(2027, 1, 15),
                ),
                fixture.store
                    .loadOccurrences(fixture.ledgerId, fixture.planId)
                    .map { it.scheduledDate }
                    .toSet(),
                "the failed refresh leaves the old rows in place, which is why the rejection is explicit",
            )
            val refreshed = fixture.gateway.refreshOccurrences()
            assertEquals(DarkRecurringBillCommandOutcome.Applied("已刷新周期账单"), refreshed)
            assertEquals(
                setOf(
                    RecurringBillDate(2026, 11, 20),
                    RecurringBillDate(2026, 12, 20),
                    RecurringBillDate(2027, 1, 20),
                ),
                fixture.store
                    .loadOccurrences(fixture.ledgerId, fixture.planId)
                    .map { it.scheduledDate }
                    .toSet(),
            )
            assertEquals(2, fixture.callbackCount[0])
        }
}

private class GatewayRecurringFixture(
    val ledgerId: LedgerId,
    val planId: RecurringBillPlanId,
    val cny: CurrencyUnit,
    val store: InMemoryRecurringBillStore,
    val gateway: LedgerLeaseDarkRecurringBillGateway,
    val callbackCount: IntArray,
)

private fun gatewayRecurringFixture(): GatewayRecurringFixture {
    val ledgerId = LedgerId("ledger-gateway-recurring")
    val planId = RecurringBillPlanId("plan-gateway-recurring")
    val cny = CurrencyUnit("CNY", 2)
    val clock = LedgerClock { Instant.parse("2026-11-18T02:00:00Z") }
    val catalog = darkInsightsCatalogFor(ledgerId)
    val readPort = DarkInsightsFakeReadPort()
    val resolver = ResolveManualExpenseCommitStatus(readPort)
    val commitPort =
        ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
            ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
        }
    val tracker = CommitOnceInvocationTracker(commitPort)
    val executeConfirmed =
        ExecuteConfirmedManualExpense(
            tracker,
            ConfirmedManualExpenseIdSource { error("unused id source") },
            ConfirmedExpenseTransactionFactory { _, _ -> error("unused factory") },
        )
    val submission = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver)
    val store = InMemoryRecurringBillStore()
    val operations = RecurringBillOperations(store, clock, executeConfirmed, resolver)
    val facade =
        P503LedgerFacade(
            ledgerId = ledgerId,
            currency = cny,
            catalog = catalog,
            parseAmount = ParseManualExpenseAmount(),
            baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
            baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledgerId, catalog),
            resolveCommitStatus = resolver,
            submitExpense = submission,
            requestIdSource = ManualExpenseRequestIdSource { RequestId("req-recurring-gateway") },
            ledgerClock = clock,
            baseSummarizeActivity = SummarizeLedgerActivity(catalog),
            recurringBills = operations,
        )
    val owner =
        LedgerRuntimeOwner<P503LedgerFacade>(
            openGeneration = { facade },
            closeGraph = {},
            facadeOf = { it },
        )
    assertEquals(LedgerStartupResult.Started(1), owner.startup())
    val callbackCount = intArrayOf(0)
    val gateway = LedgerLeaseDarkRecurringBillGateway(LedgerLeaseScope(owner)) { callbackCount[0] += 1 }
    return GatewayRecurringFixture(ledgerId, planId, cny, store, gateway, callbackCount)
}

private fun gatewayRecurringPlanInput(
    fixture: GatewayRecurringFixture,
    anchor: RecurringBillDate,
    effectiveFrom: RecurringBillDate,
): RecurringBillPlanInput =
    RecurringBillPlanInput(
        ledgerId = fixture.ledgerId,
        planId = fixture.planId,
        name = "房租",
        cadence = RecurringBillCadence.MONTHLY,
        anchorDate = anchor,
        amountKind = RecurringBillAmountKind.FIXED,
        fixedAmount = Money.ofMinor(5_000L, fixture.cny),
        currency = fixture.cny,
        handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
        autoPostAuthorized = false,
        paused = false,
        effectiveFrom = effectiveFrom,
        effectiveUntil = null,
        paymentAccountId = darkInsightsAssetCnyId,
        categoryId = CategoryId("category-food"),
        note = "",
    )

private class InMemoryRecurringBillStore : RecurringBillPersistencePort {
    private val plans = mutableMapOf<String, RecurringBillPlanRecord>()
    private val revisions = mutableMapOf<String, RecurringBillPlanRevisionRecord>()
    private val occurrences = mutableMapOf<String, RecurringBillOccurrenceRecord>()
    private val superseded = mutableSetOf<String>()
    var failOccurrenceLoad: Boolean = false

    val supersessionCount: Int
        get() = superseded.size

    private fun planKey(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): String = ledgerId.value + "|" + planId.value

    override fun <T> transaction(block: () -> T): T = block()

    override fun loadPlan(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): RecurringBillPlanRecord? = plans[planKey(ledgerId, planId)]

    override fun loadPlans(ledgerId: LedgerId): List<RecurringBillPlanRecord> = plans.values.filter { it.ledgerId == ledgerId }.sortedBy { it.planId.value }

    override fun insertPlan(plan: RecurringBillPlanRecord) {
        plans[planKey(plan.ledgerId, plan.planId)] = plan
    }

    override fun insertPlanRevision(revision: RecurringBillPlanRevisionRecord) {
        revisions[planKey(revision.ledgerId, revision.planId) + "|" + revision.revision] = revision
    }

    override fun updatePlanHeader(plan: RecurringBillPlanRecord) {
        plans[planKey(plan.ledgerId, plan.planId)] = plan
    }

    override fun loadPlanRevision(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        revision: Int,
    ): RecurringBillPlanRevisionRecord? = revisions[planKey(ledgerId, planId) + "|" + revision]

    override fun loadOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceRecord? =
        occurrences[occurrenceKey.value]?.takeIf {
            it.ledgerId == ledgerId && it.planId == planId && occurrenceKey.value !in superseded
        }

    override fun loadOccurrenceByKeyValue(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKeyValue: String,
    ): RecurringBillOccurrenceRecord? =
        occurrences[occurrenceKeyValue]?.takeIf {
            it.ledgerId == ledgerId && it.planId == planId && occurrenceKeyValue !in superseded
        }

    override fun loadOccurrences(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): List<RecurringBillOccurrenceRecord> {
        if (failOccurrenceLoad) error("simulated occurrence read failure")
        return occurrences.values
            .filter { it.ledgerId == ledgerId && it.planId == planId && it.key.value !in superseded }
            .sortedWith(
                compareBy<RecurringBillOccurrenceRecord> {
                    it.scheduledDate.year * 10_000 + it.scheduledDate.month * 100 + it.scheduledDate.day
                }.thenBy { it.key.value },
            )
    }

    override fun loadOccurrencesForLedger(ledgerId: LedgerId): List<RecurringBillOccurrenceRecord> =
        occurrences.values
            .filter { it.ledgerId == ledgerId && it.key.value !in superseded }
            .sortedWith(
                compareBy<RecurringBillOccurrenceRecord> {
                    it.scheduledDate.year * 10_000 + it.scheduledDate.month * 100 + it.scheduledDate.day
                }.thenBy { it.key.value },
            )

    override fun insertOccurrence(occurrence: RecurringBillOccurrenceRecord) {
        val existing = occurrences[occurrence.key.value]
        val wasSuperseded = superseded.remove(occurrence.key.value)
        occurrences[occurrence.key.value] =
            if (existing != null && (wasSuperseded || existing.ledgerId == occurrence.ledgerId)) {
                existing.copy(
                    scheduledDate = occurrence.scheduledDate,
                    planRevision = occurrence.planRevision,
                    stage = occurrence.stage,
                    autoPostEligible = occurrence.autoPostEligible,
                    isOverdueNoBackfill = occurrence.isOverdueNoBackfill,
                    updatedAt = occurrence.updatedAt,
                    pinnedCadence = occurrence.pinnedCadence,
                )
            } else {
                occurrence
            }
    }

    override fun updateOccurrenceStage(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        stage: RecurringBillOccurrenceStage,
        autoPostEligible: Boolean,
        isOverdueNoBackfill: Boolean,
        updatedAt: Instant,
    ): Boolean {
        val existing = occurrences[occurrenceKey.value] ?: return false
        if (existing.ledgerId != ledgerId || existing.planId != planId || occurrenceKey.value in superseded) return false
        occurrences[occurrenceKey.value] =
            existing.copy(
                stage = stage,
                autoPostEligible = autoPostEligible,
                isOverdueNoBackfill = isOverdueNoBackfill,
                updatedAt = updatedAt,
            )
        return true
    }

    override fun updateOccurrenceSchedule(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        scheduledDate: RecurringBillDate,
        stage: RecurringBillOccurrenceStage,
        autoPostEligible: Boolean,
        isOverdueNoBackfill: Boolean,
        updatedAt: Instant,
    ): Boolean {
        val existing = occurrences[occurrenceKey.value] ?: return false
        if (existing.ledgerId != ledgerId || existing.planId != planId || occurrenceKey.value in superseded) return false
        occurrences[occurrenceKey.value] =
            existing.copy(
                scheduledDate = scheduledDate,
                stage = stage,
                autoPostEligible = autoPostEligible,
                isOverdueNoBackfill = isOverdueNoBackfill,
                updatedAt = updatedAt,
            )
        return true
    }

    override fun insertOccurrenceSupersession(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        supersededAt: Instant,
    ): Boolean = superseded.add(occurrenceKey.value)

    override fun isOccurrenceSuperseded(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): Boolean = occurrenceKey.value in superseded

    override fun loadClaim(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceClaimRecord? = null

    override fun loadClaimById(
        ledgerId: LedgerId,
        claimId: String,
    ): RecurringBillOccurrenceClaimRecord? = null

    override fun claimRecurringBillOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimantKind: RecurringBillOccurrenceClaimantKind,
        requestId: String,
        claimId: String,
        claimedAt: Instant,
        autoPostGuard: RecurringBillAutoPostGuard?,
    ): RecurringBillOccurrenceClaimOutcome = error("unused in gateway reconciliation test")

    override fun settleRecurringBillOccurrenceClaim(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimId: String,
        transactionId: TransactionId,
        linkId: String,
        linkSource: RecurringBillOccurrenceLinkSource,
        matchCandidateId: String?,
        settledAt: Instant,
    ): Boolean = false

    override fun deleteRecurringBillOccurrenceClaim(
        ledgerId: LedgerId,
        claimId: String,
    ): Boolean = false

    override fun loadActiveLinkForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceLinkRecord? = null

    override fun loadActiveLinkForTransaction(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): RecurringBillOccurrenceLinkRecord? = null

    override fun loadLinksForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillOccurrenceLinkRecord> = emptyList()

    override fun loadLink(
        ledgerId: LedgerId,
        linkId: String,
    ): RecurringBillOccurrenceLinkRecord? = null

    override fun revokeLink(
        ledgerId: LedgerId,
        linkId: String,
        revokedAt: Instant,
    ): Boolean = false

    override fun loadMatchCandidate(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillMatchCandidateRecord? = null

    override fun loadMatchCandidatesForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillMatchCandidateRecord> = emptyList()

    override fun loadAcceptedMatchCandidateForImport(
        ledgerId: LedgerId,
        importCandidateId: String,
    ): RecurringBillMatchCandidateRecord? = null

    override fun insertMatchCandidate(candidate: RecurringBillMatchCandidateRecord) = Unit

    override fun updateMatchCandidateState(
        ledgerId: LedgerId,
        candidateId: String,
        state: RecurringBillMatchCandidateState,
        decidedAt: Instant,
        transactionId: TransactionId?,
    ): Boolean = false

    override fun rejectPendingMatchCandidates(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        decidedAt: Instant,
    ): Boolean = false

    override fun releaseRecurringBillMatchCandidates(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        transactionId: TransactionId,
        matchCandidateId: String?,
        decidedAt: Instant,
    ): Boolean = false

    override fun staleRecurringBillMatchCandidatesForTransaction(
        ledgerId: LedgerId,
        transactionId: TransactionId,
        decidedAt: Instant,
    ): Boolean = false

    override fun updateMatchCandidateTransaction(
        ledgerId: LedgerId,
        candidateId: String,
        transactionId: TransactionId,
    ): Boolean = false

    override fun loadOpenDraft(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillDraftRecord? = null

    override fun insertDraft(draft: RecurringBillDraftRecord) = Unit

    override fun updateDraftState(
        ledgerId: LedgerId,
        draftId: String,
        state: RecurringBillDraftState,
        updatedAt: Instant,
    ): Boolean = false

    override fun loadReminders(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillReminderRecord> = emptyList()

    override fun insertReminder(reminder: RecurringBillReminderRecord) = Unit

    override fun loadAutoPostAttempt(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostAttemptRecord? = null

    override fun insertAutoPostAttempt(attempt: RecurringBillAutoPostAttemptRecord): Boolean = false

    override fun updateAutoPostAttempt(
        ledgerId: LedgerId,
        attemptId: String,
        state: RecurringBillAutoPostAttemptState,
        transactionId: TransactionId?,
        updatedAt: Instant,
    ): Boolean = false

    override fun loadAutoPostReadiness(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): RecurringBillAutoPostReadiness {
        val plan = loadPlan(ledgerId, planId)
        return RecurringBillAutoPostReadiness(
            fixedAmountReady = plan?.current?.amountKind == RecurringBillAmountKind.FIXED && plan.current.fixedAmount != null,
            crossEntryDedupeReady = true,
            manualConflictReviewReady = true,
        )
    }

    override fun loadEffectiveTransactionPostings(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<RecurringBillTransactionPosting> = emptyList()

    override fun isTransactionEffective(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): Boolean = false
}
