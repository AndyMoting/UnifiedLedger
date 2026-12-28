package com.unifiedledger.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.DEFAULT_EXPENSE_GROUP_ID
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseSaveInput
import com.unifiedledger.application.ManualExpenseSaveResult
import com.unifiedledger.application.ManualExpenseSubmissionResult
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.QueryMonthlyActivity
import com.unifiedledger.application.RECURRING_DUE_SOON_WINDOW_MS
import com.unifiedledger.application.RecurringBillAutoPostResult
import com.unifiedledger.application.RecurringBillOccurrenceClaimState
import com.unifiedledger.application.RecurringBillOccurrenceLinkSource
import com.unifiedledger.application.RecurringBillOperationResult
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.application.SuggestionRuleId
import com.unifiedledger.application.SuggestionScope
import com.unifiedledger.application.evaluateLocalSuggestions
import com.unifiedledger.application.formatExactMinorUnits
import com.unifiedledger.application.toRecurringBillDate
import com.unifiedledger.data.SqlDelightLedgerCurrentStateReadAdapter
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.LedgerRuntimeOwner
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.DarkSuggestionInputsRead
import com.unifiedledger.ui.shell.LedgerLeaseDarkEntryGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkInsightsGateway
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Production desktop composition-root evidence for the local suggestion inputs: the real SQLite
 * schema, the real graph (recurring bill operations + monthly activity + suggestion state store)
 * and the real lease-scoped gateway feed the public offline evaluator. Every value is synthetic
 * and anonymous; no personal data is written.
 */
class DesktopInsightSuggestionsCompositionTest {
    private class DesktopSuggestionHost(
        val facade: P503LedgerFacade,
    )

    private fun ownerFor(
        graph: DesktopLedgerGraph,
        depths: MutableList<Int>? = null,
    ): LedgerRuntimeOwner<DesktopSuggestionHost> {
        val holder = arrayOfNulls<LedgerRuntimeOwner<DesktopSuggestionHost>>(1)
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { DesktopSuggestionHost(graph.facade) },
                closeGraph = {},
                facadeOf = { host ->
                    holder[0]?.let { current -> depths?.add(current.inFlightLeaseCount) }
                    host.facade
                },
            )
        holder[0] = owner
        owner.startup()
        return owner
    }

    private fun submitExpense(
        graph: DesktopLedgerGraph,
        requestId: String,
        minorUnits: Long,
        occurredAt: Instant,
    ) {
        val result =
            graph.facade.submitExpense.submit(
                ManualExpenseSaveInput(
                    ledgerId = graph.ledgerId,
                    requestId = RequestId(requestId),
                    amount = Money.ofMinor(minorUnits, graph.facade.currency),
                    categoryId = graph.categoryId,
                    paymentAccountId = graph.paymentAccountId,
                    occurredAt = occurredAt,
                    note = "",
                    createdAt = occurredAt,
                    confirmation = ExplicitManualSave,
                ),
            )
        val application = assertIs<ManualExpenseSubmissionResult.Application>(result)
        assertIs<ManualExpenseSaveResult.Executed>(application.result)
    }

    private fun instantInMonth(
        month: YearMonth,
        day: Int,
    ): Instant = LocalDateTime(month.year, month.month.number, day, 10, 0, 0).toInstant(MonthlyBuckets.REPORT_TIME_ZONE)

    private fun seedWorld(
        graph: DesktopLedgerGraph,
        today: RecurringBillDate,
        planId: RecurringBillPlanId = RecurringBillPlanId("plan-synthetic-rent"),
    ): Pair<RecurringBillPlanRecord, String> {
        val operations = assertNotNull(graph.facade.recurringBills)
        val created =
            assertIs<RecurringBillOperationResult.Success<RecurringBillPlanRecord>>(
                operations.createPlan(
                    RecurringBillPlanInput(
                        ledgerId = graph.ledgerId,
                        planId = planId,
                        name = "SYN-RENT",
                        cadence = RecurringBillCadence.MONTHLY,
                        anchorDate = today,
                        amountKind = RecurringBillAmountKind.FIXED,
                        fixedAmount = Money.ofMinor(4_200L, graph.facade.currency),
                        currency = graph.facade.currency,
                        effectiveFrom = today,
                        paymentAccountId = graph.paymentAccountId,
                        categoryId = graph.categoryId,
                    ),
                ),
            ).value
        val refreshed =
            assertIs<RecurringBillOperationResult.Success<List<com.unifiedledger.application.RecurringBillOccurrenceRecord>>>(
                operations.refreshOccurrences(
                    ledgerId = graph.ledgerId,
                    planId = planId,
                    windowStart = today,
                    windowEnd = today,
                    today = today,
                ),
            ).value
        val occurrence = refreshed.single()
        assertEquals(RecurringBillOccurrenceStage.DUE_REMINDER, occurrence.stage)
        return created to occurrence.key.value
    }

    private fun seedTwoMonthSpending(
        graph: DesktopLedgerGraph,
        currentMonth: YearMonth,
        previousMonth: YearMonth,
    ) {
        submitExpense(graph, "req-suggestion-prev", 10_000L, instantInMonth(previousMonth, 5))
        submitExpense(graph, "req-suggestion-cur", 15_000L, instantInMonth(currentMonth, 5))
    }

    @Test
    fun realGraphReadsFeedBothSuggestionRulesWithExactEvidenceAndPrefill() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                assertNotNull(graph.facade.recurringBills)
                assertNotNull(graph.facade.queryMonthlyActivity)
                assertNotNull(graph.facade.suggestionStateStore)
                val capturedNow = graph.ledgerClock.now()
                val capturedToday = MonthlyBuckets.localDate(capturedNow).toRecurringBillDate()
                val currentMonth = MonthlyBuckets.bucketKey(capturedNow)
                val previousMonth = currentMonth.minus(1, DateTimeUnit.MONTH)
                val (_, occurrenceKey) = seedWorld(graph, capturedToday)
                seedTwoMonthSpending(graph, currentMonth, previousMonth)
                val depths = mutableListOf<Int>()
                val owner = ownerFor(graph, depths)
                val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(owner))
                assertTrue(gateway.suggestionInputsAvailable)
                assertEquals(graph.facade.currency, gateway.ledgerCurrency)

                val envelope = gateway.loadSuggestionInputsForLanding(currentMonth, graph.facade.currency)
                assertNotNull(envelope.generation)
                val inputs = assertIs<DarkSuggestionInputsRead.Ready>(envelope.value).inputs
                assertTrue(depths.contains(1), "the suggestion read resolves the facade while the lease is held")
                assertEquals(0, owner.inFlightLeaseCount)

                val recurring = inputs.recurringItems.single()
                assertEquals(occurrenceKey, recurring.recurringId)
                assertEquals(graph.categoryId, recurring.categoryId)
                assertEquals(4_200L, recurring.expectedAmountMinor)
                assertTrue(recurring.active)
                assertEquals("", recurring.displayName)
                assertEquals(
                    MonthlyBuckets.dayEndExclusive(MonthlyBuckets.localDate(capturedNow)).toEpochMilliseconds() - 1L,
                    recurring.dueAtEpochMs,
                    "today's occurrence due instant is the last millisecond of today's Shanghai calendar day",
                )
                val spending = inputs.categorySpending.single()
                assertEquals(CategoryId(DEFAULT_EXPENSE_GROUP_ID), spending.categoryId)
                assertEquals(15_000L, spending.currentPeriodExpenseMinorUnits)
                assertEquals(10_000L, spending.previousPeriodExpenseMinorUnits)

                val nowEpochMs = graph.ledgerClock.now().toEpochMilliseconds()
                val windowEndMs =
                    if (nowEpochMs > Long.MAX_VALUE - RECURRING_DUE_SOON_WINDOW_MS) {
                        Long.MAX_VALUE
                    } else {
                        nowEpochMs + RECURRING_DUE_SOON_WINDOW_MS
                    }
                assertTrue(
                    recurring.dueAtEpochMs!! in nowEpochMs..windowEndMs,
                    "today's end-of-day due instant stays inside the engine [now, now + 3d] window at evaluation time",
                )
                val snapshot =
                    com.unifiedledger.application.LocalSuggestionSnapshot(
                        scope =
                            SuggestionScope(
                                ledgerId = graph.ledgerId,
                                periodKey = "${currentMonth.year}-${currentMonth.month.number}",
                                currencyCode = graph.facade.currency.code,
                            ),
                        recurringItems = inputs.recurringItems,
                        categorySpending = inputs.categorySpending,
                    )
                val evaluation = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
                assertEquals(
                    setOf(SuggestionRuleId.RECURRING_DUE_SOON, SuggestionRuleId.LARGE_CATEGORY_SPIKE),
                    evaluation.suggestions.map { suggestion -> suggestion.ruleId }.toSet(),
                )
                val due = evaluation.suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
                val spike = evaluation.suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.LARGE_CATEGORY_SPIKE }
                val dueEvidence = due.evidence.single()
                assertEquals("recurring_expected_amount_minor", dueEvidence.metricLabel)
                assertEquals(4_200L, dueEvidence.amountMinor)
                assertEquals("CNY", dueEvidence.currencyCode)
                assertEquals(listOf(occurrenceKey), dueEvidence.referenceIds)
                val spikeEvidence = spike.evidence.associate { evidence -> evidence.metricLabel to evidence.amountMinor }
                assertEquals(15_000L, spikeEvidence["category_current_expense_minor"])
                assertEquals(10_000L, spikeEvidence["category_previous_expense_minor"])
                assertEquals(5_000L, spikeEvidence["category_expense_increase_minor"])
                assertTrue(due.headline.contains(formatExactMinorUnits(4_200L)), due.headline)
                assertTrue(spike.headline.contains(formatExactMinorUnits(5_000L)), spike.headline)
                val prefill = assertNotNull(due.prefillCandidate)
                assertEquals(graph.categoryId, prefill.suggestedCategoryId)
                assertEquals(4_200L, prefill.suggestedAmountMinor)
                assertEquals("CNY", prefill.currencyCode)
                assertTrue(prefill.isReadOnlyHint)
                assertFalse(prefill.isDirectlyExecutable)
                assertTrue(prefill.requiresExplicitUserConfirmation)
                // January-style previous month is not present in the ledger: the previous slice is 0.
                val previousRead =
                    gateway.loadSuggestionInputsForLanding(previousMonth, graph.facade.currency)
                val previousInputs = assertIs<DarkSuggestionInputsRead.Ready>(previousRead.value).inputs
                assertTrue(
                    previousInputs.recurringItems.isEmpty(),
                    "recurring due items are scoped to the selected month and today..today+3 window",
                )
                val previousSpending = previousInputs.categorySpending.single()
                assertEquals(10_000L, previousSpending.currentPeriodExpenseMinorUnits)
                assertEquals(0L, previousSpending.previousPeriodExpenseMinorUnits)
                assertEquals(0, owner.inFlightLeaseCount)
            } finally {
                driver.close()
            }
        }

    private suspend fun authorizedDueSuggestion(
        graph: DesktopLedgerGraph,
        scope: LedgerLeaseScope,
        today: RecurringBillDate,
        refreshAfterAuthorization: Boolean = true,
    ): SuggestionPrefillCandidate {
        val (plan, keyText) = seedWorld(graph, today)
        val operations = assertNotNull(graph.facade.recurringBills)
        assertIs<RecurringBillOperationResult.Success<*>>(
            operations.setAutoPostAuthorization(graph.ledgerId, plan.planId, plan.currentRevision, true),
        )
        if (refreshAfterAuthorization) {
            val due =
                assertIs<RecurringBillOperationResult.Success<List<com.unifiedledger.application.RecurringBillOccurrenceRecord>>>(
                    operations.refreshOccurrences(
                        ledgerId = graph.ledgerId,
                        planId = plan.planId,
                        windowStart = today,
                        windowEnd = today,
                        today = today,
                    ),
                ).value.single()
            assertTrue(due.autoPostEligible)
            assertEquals(keyText, due.key.value)
        }
        val now = graph.ledgerClock.now()
        val month = MonthlyBuckets.bucketKey(now)
        val gateway = LedgerLeaseDarkInsightsGateway(scope)
        val inputs = assertIs<DarkSuggestionInputsRead.Ready>(gateway.loadSuggestionInputsForLanding(month, graph.facade.currency).value).inputs
        val evaluation =
            evaluateLocalSuggestions(
                com.unifiedledger.application.LocalSuggestionSnapshot(
                    scope = SuggestionScope(graph.ledgerId, "${month.year}-${month.month.number}", graph.facade.currency.code),
                    recurringItems = inputs.recurringItems,
                ),
                SuggestionDismissState(),
                masked = false,
                nowEpochMs = now.toEpochMilliseconds(),
            )
        return assertNotNull(evaluation.suggestions.single { it.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }.prefillCandidate)
    }

    private fun assertSingleExpense(graph: DesktopLedgerGraph) {
        assertEquals(
            1L,
            graph.database.ledgerQueries
                .countTransactions()
                .executeAsOne(),
        )
        assertEquals(
            2L,
            graph.database.ledgerQueries
                .countPostings()
                .executeAsOne(),
        )
        val balance =
            graph.database.ledgerQueries
                .currentAccountBalanceSums(graph.ledgerId.value)
                .executeAsList()
        assertEquals(-4_200L, balance.single { it.account_id == graph.paymentAccountId.value }.total_minor)
    }

    @Test
    fun dueSuggestionExplicitQuickEntryClaimsOccurrenceBeforeAutoPostAndRejectsStaleSecondSave() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val today = MonthlyBuckets.localDate(graph.ledgerClock.now()).toRecurringBillDate()
                val scope = LedgerLeaseScope(ownerFor(graph))
                val hint = authorizedDueSuggestion(graph, scope, today)
                val target = assertNotNull(hint.recurringTarget)
                val key = target.occurrenceKey
                val operations = assertNotNull(graph.facade.recurringBills)
                val gateway = LedgerLeaseDarkEntryGateway(scope) {}
                gateway.prewarmOptions()
                val controller = DarkEntryController(gateway)
                assertEquals(
                    0L,
                    graph.database.ledgerQueries
                        .countTransactions()
                        .executeAsOne(),
                )
                assertEquals(null, operations.store.loadClaim(graph.ledgerId, key.planId, key))
                val submit: suspend (String, DarkEntryKind) -> DarkEntrySubmitOutcome = { amount, kind ->
                    controller.submit(
                        kind = kind,
                        draft = DarkExpressionDraft(amount),
                        categoryId = hint.suggestedCategoryId,
                        accountId = graph.paymentAccountId,
                        recurringTarget = target,
                    )
                }
                // Editing the suggestion to an unrelated amount/type cannot settle this bill.
                assertIs<DarkEntrySubmitOutcome.Rejected>(submit("43.00", DarkEntryKind.EXPENSE))
                assertIs<DarkEntrySubmitOutcome.Rejected>(submit("42.00", DarkEntryKind.INCOME))
                assertEquals(
                    0L,
                    graph.database.ledgerQueries
                        .countTransactions()
                        .executeAsOne(),
                )
                assertEquals(null, operations.store.loadClaim(graph.ledgerId, key.planId, key))
                assertEquals(DarkEntrySubmitOutcome.Success, submit("42.00", DarkEntryKind.EXPENSE))
                assertSingleExpense(graph)
                val claim = assertNotNull(operations.store.loadClaim(graph.ledgerId, key.planId, key))
                val link = assertNotNull(operations.store.loadActiveLinkForOccurrence(graph.ledgerId, key.planId, key))
                assertEquals(RecurringBillOccurrenceClaimState.COMMITTED, claim.state)
                assertEquals(RecurringBillOccurrenceLinkSource.MANUAL_CONFIRM, link.source)
                assertEquals(claim.resultingTransactionId, link.transactionId)
                assertIs<RecurringBillAutoPostResult.Rejected>(operations.executeAutoPost(graph.ledgerId, key.planId, key))
                assertIs<DarkEntrySubmitOutcome.Rejected>(submit("42.00", DarkEntryKind.EXPENSE))
                assertSingleExpense(graph)
            } finally {
                driver.close()
            }
        }

    @Test
    fun authorizationRevisionWithoutRefreshingOccurrenceAllowsNewSuggestionButNotOldRevision() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val today = MonthlyBuckets.localDate(graph.ledgerClock.now()).toRecurringBillDate()
                val scope = LedgerLeaseScope(ownerFor(graph))
                val hint = authorizedDueSuggestion(graph, scope, today, refreshAfterAuthorization = false)
                val target = assertNotNull(hint.recurringTarget)
                val key = target.occurrenceKey
                val operations = assertNotNull(graph.facade.recurringBills)
                val pinned = assertNotNull(operations.store.loadOccurrence(graph.ledgerId, key.planId, key))
                assertEquals(1, pinned.planRevision, "authorization does not refresh the persisted occurrence")
                assertEquals(2, target.expectedPlanRevision)
                val gateway = LedgerLeaseDarkEntryGateway(scope) {}
                gateway.prewarmOptions()
                val controller = DarkEntryController(gateway)
                assertIs<DarkEntrySubmitOutcome.Rejected>(
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("42.00"),
                        categoryId = hint.suggestedCategoryId,
                        accountId = graph.paymentAccountId,
                        recurringTarget = target.copy(expectedPlanRevision = pinned.planRevision),
                    ),
                )
                assertEquals(null, operations.store.loadClaim(graph.ledgerId, key.planId, key))
                assertEquals(
                    DarkEntrySubmitOutcome.Success,
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("42.00"),
                        categoryId = hint.suggestedCategoryId,
                        accountId = graph.paymentAccountId,
                        recurringTarget = target,
                    ),
                )
                assertSingleExpense(graph)
                assertIs<RecurringBillOperationResult.Success<*>>(
                    operations.refreshOccurrences(graph.ledgerId, key.planId, today, today, today),
                )
                assertIs<RecurringBillAutoPostResult.Rejected>(operations.executeAutoPost(graph.ledgerId, key.planId, key))
                assertSingleExpense(graph)
            } finally {
                driver.close()
            }
        }

    @Test
    fun autoPostWinsBeforeSavingAnOpenDueSuggestionWithoutSecondFormalExpense() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val today = MonthlyBuckets.localDate(graph.ledgerClock.now()).toRecurringBillDate()
                val scope = LedgerLeaseScope(ownerFor(graph))
                val hint = authorizedDueSuggestion(graph, scope, today)
                val target = assertNotNull(hint.recurringTarget)
                val key = target.occurrenceKey
                val operations = assertNotNull(graph.facade.recurringBills)
                val gateway = LedgerLeaseDarkEntryGateway(scope) {}
                gateway.prewarmOptions()
                val controller = DarkEntryController(gateway)
                val auto = assertIs<RecurringBillAutoPostResult.Committed>(operations.executeAutoPost(graph.ledgerId, key.planId, key))
                assertIs<DarkEntrySubmitOutcome.Rejected>(
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("42.00"),
                        categoryId = hint.suggestedCategoryId,
                        accountId = graph.paymentAccountId,
                        recurringTarget = target,
                    ),
                )
                assertSingleExpense(graph)
                val link = assertNotNull(operations.store.loadActiveLinkForOccurrence(graph.ledgerId, key.planId, key))
                assertEquals(auto.transactionId, link.transactionId)
                assertEquals(RecurringBillOccurrenceLinkSource.AUTO_POST, link.source)
            } finally {
                driver.close()
            }
        }

    @Test
    fun foreignCurrencyReadsDoNotBorrowTheLedgerCurrencyRows() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val capturedNow = graph.ledgerClock.now()
                val currentMonth = MonthlyBuckets.bucketKey(capturedNow)
                seedWorld(graph, MonthlyBuckets.localDate(capturedNow).toRecurringBillDate())
                seedTwoMonthSpending(graph, currentMonth, currentMonth.minus(1, DateTimeUnit.MONTH))
                val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(ownerFor(graph)))
                val usd = CurrencyUnit("USD", 2)
                val foreign = assertIs<DarkSuggestionInputsRead.Ready>(gateway.loadSuggestionInputsForLanding(currentMonth, usd).value)
                assertTrue(foreign.inputs.recurringItems.isEmpty())
                assertTrue(foreign.inputs.categorySpending.isEmpty())
            } finally {
                driver.close()
            }
        }

    @Test
    fun failedMonthlyQueryLandsAsTypedFailureNeverAsEmptyOrZero() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val capturedNow = graph.ledgerClock.now()
                seedWorld(graph, MonthlyBuckets.localDate(capturedNow).toRecurringBillDate())
                val failingQuery =
                    QueryMonthlyActivity(
                        readPort = FailingWindowReadPort(SqlDelightLedgerCurrentStateReadAdapter(graph.database)),
                        ledgerId = graph.ledgerId,
                        catalog = graph.facade.catalog,
                        clock = graph.facade.ledgerClock,
                    )
                val failingFacade =
                    P503LedgerFacade(
                        ledgerId = graph.ledgerId,
                        currency = graph.facade.currency,
                        catalog = graph.facade.catalog,
                        parseAmount = graph.facade.parseAmount,
                        baseOptionsProvider = graph.facade.optionsProvider,
                        baseQueryCurrentState = graph.facade.queryCurrentState,
                        resolveCommitStatus = graph.facade.resolveCommitStatus,
                        submitExpense = graph.facade.submitExpense,
                        requestIdSource = graph.facade.requestIdSource,
                        ledgerClock = graph.facade.ledgerClock,
                        baseSummarizeActivity = graph.facade.summarizeActivity,
                        baseQueryMonthlyActivity = failingQuery,
                        recurringBills = graph.facade.recurringBills,
                    )
                val owner =
                    LedgerRuntimeOwner(
                        openGeneration = { DesktopSuggestionHost(failingFacade) },
                        closeGraph = {},
                        facadeOf = { host -> host.facade },
                    )
                owner.startup()
                val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(owner))
                val read =
                    gateway.loadSuggestionInputsForLanding(
                        MonthlyBuckets.bucketKey(capturedNow),
                        graph.facade.currency,
                    )
                val failed = assertIs<DarkSuggestionInputsRead.Failed>(read.value)
                assertEquals("本地建议数据读取失败，请稍后再试", failed.message)
                assertEquals(0, owner.inFlightLeaseCount)
            } finally {
                driver.close()
            }
        }

    @Test
    fun suggestionStateStoreRoundTripsThroughTheRealLeaseGateway() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(ownerFor(graph)))
                val empty = gateway.loadSuggestionState()
                assertTrue(assertIs<com.unifiedledger.ui.shell.DarkSuggestionStateRead.Ready>(empty).state.dismissedKeys.isEmpty())
                val next =
                    SuggestionDismissState(
                        dismissedKeys = setOf("synthetic-dismiss-key"),
                        snoozedUntilByKey = mapOf("synthetic-snooze-key" to 1_234L),
                        emittedKeys = setOf("synthetic-emitted-key"),
                    )
                assertTrue(gateway.saveSuggestionState(next, emittedAtEpochMs = 1_000L))
                val reloaded =
                    assertIs<com.unifiedledger.ui.shell.DarkSuggestionStateRead.Ready>(gateway.loadSuggestionState()).state
                assertEquals(setOf("synthetic-dismiss-key"), reloaded.dismissedKeys)
                assertEquals(1_234L, reloaded.snoozedUntilByKey["synthetic-snooze-key"])
                assertTrue(reloaded.emittedKeys.contains("synthetic-emitted-key"))
            } finally {
                driver.close()
            }
        }

    @Test
    fun freshEmptyLedgerExposesConfirmedCurrencyAndLoadsRecurringInputsWithoutBudgetOrReportRows() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            try {
                val graph = buildLedgerGraph(driver, createSchema = true)
                val owner = ownerFor(graph)
                val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(owner))
                assertEquals(graph.facade.currency, gateway.ledgerCurrency)
                assertEquals(0, owner.inFlightLeaseCount)
                val capturedNow = graph.ledgerClock.now()
                val capturedToday = MonthlyBuckets.localDate(capturedNow).toRecurringBillDate()
                val month = MonthlyBuckets.bucketKey(capturedNow)
                val (_, occurrenceKey) = seedWorld(graph, capturedToday)
                val read = gateway.loadSuggestionInputsForLanding(month, assertNotNull(gateway.ledgerCurrency))
                val inputs = assertIs<DarkSuggestionInputsRead.Ready>(read.value).inputs
                assertEquals(listOf(occurrenceKey), inputs.recurringItems.map { item -> item.recurringId })
                assertTrue(inputs.categorySpending.isEmpty(), "a fresh ledger has no spending rows")
                assertEquals(0, owner.inFlightLeaseCount)
            } finally {
                driver.close()
            }
        }

    private class FailingWindowReadPort(
        private val delegate: LedgerCurrentStateReadPort,
    ) : LedgerCurrentStateReadPort by delegate {
        override fun loadLedgerEntryRowsInWindow(
            ledgerId: LedgerId,
            startEpochNanosInclusive: Long,
            endEpochNanosExclusive: Long,
        ): List<com.unifiedledger.application.LedgerEntryRow> = throw IllegalStateException("synthetic monthly read failure")
    }
}
