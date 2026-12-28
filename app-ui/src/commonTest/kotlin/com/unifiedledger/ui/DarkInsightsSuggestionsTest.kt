package com.unifiedledger.ui

import androidx.compose.runtime.snapshots.Snapshot
import com.unifiedledger.application.LocalSuggestionSnapshot
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCategoryCurrencyTotal
import com.unifiedledger.application.MonthlyCategoryTotal
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillOccurrenceView
import com.unifiedledger.application.RecurringBillOverview
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RecurringBillPlanRevisionRecord
import com.unifiedledger.application.SuggestionBudgetObservation
import com.unifiedledger.application.SuggestionCategorySpending
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionInputsResult
import com.unifiedledger.application.SuggestionRecurringItem
import com.unifiedledger.application.SuggestionRuleId
import com.unifiedledger.application.SuggestionScope
import com.unifiedledger.application.buildSuggestionInputs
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
import com.unifiedledger.ui.shell.DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_DISABLED_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_EMPTY_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_INPUTS_UNAVAILABLE_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_LOADING_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_PERIOD_UNSUPPORTED_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_SCOPE_CURRENCY_UNAVAILABLE_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_SCOPE_LEDGER_UNAVAILABLE_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_STATE_FAILED_TEXT
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_TITLE
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_DISMISS
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_MASTER_TOGGLE
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_PREFILL
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_REDUCE_FREQUENCY
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_VIEW_EVIDENCE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsCurrencySummary
import com.unifiedledger.ui.shell.DarkInsightsReportData
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkSuggestionCardContent
import com.unifiedledger.ui.shell.DarkSuggestionInputs
import com.unifiedledger.ui.shell.DarkSuggestionInputsRead
import com.unifiedledger.ui.shell.DarkSuggestionRetryAction
import com.unifiedledger.ui.shell.DarkSuggestionStateRead
import com.unifiedledger.ui.shell.DarkSuggestionStateWriter
import com.unifiedledger.ui.shell.DashboardLayout
import com.unifiedledger.ui.shell.DashboardModule
import com.unifiedledger.ui.shell.DashboardTheme
import com.unifiedledger.ui.shell.darkEvaluateLocalSuggestionsForUi
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsSuggestionItemKeys
import com.unifiedledger.ui.shell.darkInsightsSuggestionsInitiallyExpanded
import com.unifiedledger.ui.shell.darkLoadSuggestionStateForCard
import com.unifiedledger.ui.shell.darkLocalSuggestionSnapshot
import com.unifiedledger.ui.shell.darkLocalSuggestionSnapshotForUi
import com.unifiedledger.ui.shell.darkPersistSuggestionEmissionForCard
import com.unifiedledger.ui.shell.darkSuggestionAccessibilityText
import com.unifiedledger.ui.shell.darkSuggestionActionLabels
import com.unifiedledger.ui.shell.darkSuggestionCardContent
import com.unifiedledger.ui.shell.darkSuggestionCardStatusText
import com.unifiedledger.ui.shell.darkSuggestionDisplayStateFromPersisted
import com.unifiedledger.ui.shell.darkSuggestionEmissionToPersist
import com.unifiedledger.ui.shell.darkSuggestionEvidenceTexts
import com.unifiedledger.ui.shell.darkSuggestionExplanation
import com.unifiedledger.ui.shell.darkSuggestionPrefillCandidate
import com.unifiedledger.ui.shell.darkSuggestionRetryAction
import com.unifiedledger.ui.shell.darkSuggestionScopeCurrency
import com.unifiedledger.ui.shell.darkSuggestionStoredState
import com.unifiedledger.ui.shell.dashboardThemeModules
import com.unifiedledger.ui.shell.showsRetry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B16 Insights suggestions UI contract: one unconditional card item outside every DashboardLayout,
 * collapsed by default, evidence/explanations/actions rendered for expanded content, strict
 * masking with zero amount digits or prefill, and device-local AppearancePreferences toggles.
 */
class DarkInsightsSuggestionsTest {
    private val ledgerId = LedgerId("ledger-suggestions")
    private val cny = CurrencyUnit("CNY", 2)
    private val march = YearMonth(2026, 3)
    private val now = 1_000_000_000L
    private val categoryId = CategoryId("cat-food")

    private val crossedOverSnapshot =
        LocalSuggestionSnapshotFactory.crossedOverAndRecurring(
            ledgerId = ledgerId,
            nowEpochMs = now,
            categoryId = categoryId,
        )

    @Test
    fun suggestionsAreExactlyOneUnconditionalCardOutsideEveryDashboardLayoutAndTab() {
        assertEquals("insights-suggestions", DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY)
        assertEquals(listOf(DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY), darkInsightsSuggestionItemKeys())
        assertTrue(darkInsightsSuggestionsInitiallyExpanded().not(), "the card starts collapsed")
        assertNull(DashboardModule.fromKey(DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY))
        assertTrue(DashboardModule.entries.none { it.key == DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY })
        assertTrue(DashboardLayout.defaults().orderedKeys.none { it == DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY })
        DashboardTheme.entries.forEach { theme ->
            assertTrue(dashboardThemeModules(theme).none { module -> module.key == DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY })
        }
    }

    @Test
    fun snapshotBuilderUsesTheLedgerMonthCurrencyBudgetAndReportFallback() {
        val budget =
            DarkBudgetReadState.Ready(
                DarkBudgetProgress(
                    currency = cny,
                    netExpenseMinorUnits = 120_000L,
                    limitMinorUnits = 100_000L,
                    remainingMinorUnits = 0L,
                    overspentMinorUnits = 20_000L,
                ),
            )
        val fromBudget =
            assertNotNull(
                darkLocalSuggestionSnapshot(
                    ledgerId = ledgerId,
                    month = march,
                    budgetState = budget,
                ),
            )
        assertEquals("ledger-suggestions", fromBudget.scope.ledgerId.value)
        assertEquals("2026-03", fromBudget.scope.periodKey)
        assertEquals("CNY", fromBudget.scope.currencyCode)
        assertEquals(1, fromBudget.budgets.size)
        assertEquals(100_000L, fromBudget.budgets.single().limitMinorUnits)
        assertEquals(120_000L, fromBudget.budgets.single().netExpenseMinorUnits)
        assertNull(
            darkLocalSuggestionSnapshot(
                ledgerId = null,
                month = march,
                budgetState = budget,
            ),
        )
        assertNull(
            darkLocalSuggestionSnapshot(
                ledgerId = ledgerId,
                month = null,
                budgetState = budget,
            ),
        )
        val report =
            DarkInsightsReportData(
                periodKind = P806PeriodKind.MONTH,
                resolvedPeriod = null,
                currencies = listOf(DarkInsightsCurrencySummary(cny, 0L, 0L, 0L, null, 0)),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                uncategorizedExpenseTotals = emptyList(),
                uncategorizedIncomeTotals = emptyList(),
                transactionCount = 0,
                futureTransactionCount = 0,
            )
        val fromReport =
            assertNotNull(
                darkLocalSuggestionSnapshot(
                    ledgerId = ledgerId,
                    month = march,
                    budgetState = DarkBudgetReadState.Unset,
                    reportData = report,
                ),
            )
        assertEquals("CNY", fromReport.scope.currencyCode)
        assertTrue(fromReport.budgets.isEmpty())
    }

    @Test
    fun expandedContentExposesEvidenceChineseExplanationsAndAllActions() {
        val evaluation =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = crossedOverSnapshot,
                    storedState = SuggestionDismissState(),
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
        assertEquals(2, evaluation.suggestions.size)
        val recurring = evaluation.suggestions.first { it.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
        val evidence = darkSuggestionEvidenceTexts(recurring, masked = false)
        assertTrue(evidence.isNotEmpty())
        assertTrue(evidence.any { line -> line.contains("42.00") && line.contains("CNY") }, evidence.toString())
        SuggestionRuleId.entries.forEach { ruleId ->
            val explanation = darkSuggestionExplanation(ruleId)
            assertTrue(explanation.isNotBlank(), ruleId.name)
            assertTrue(explanation.any { character -> character.code in 0x4E00..0x9FFF }, "$ruleId explanation is Chinese")
        }
        val labels = darkSuggestionActionLabels(recurring, masked = false)
        assertTrue(
            labels.containsAll(
                listOf(
                    DARK_SUGGESTION_ACTION_VIEW_EVIDENCE,
                    DARK_SUGGESTION_ACTION_DISMISS,
                    DARK_SUGGESTION_ACTION_REDUCE_FREQUENCY,
                    DARK_SUGGESTION_ACTION_MASTER_TOGGLE,
                    DARK_SUGGESTION_ACTION_PREFILL,
                ),
            ),
        )
        assertNotNull(darkSuggestionPrefillCandidate(recurring, masked = false))
        assertEquals("本地建议", DARK_SUGGESTIONS_TITLE)
        assertEquals(recurring.accessibilityText, darkSuggestionAccessibilityText(recurring, masked = false))
    }

    @Test
    fun maskedSuggestionsHideEveryAmountDigitPrefillAndAccessibilityFigure() {
        val masked =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = crossedOverSnapshot,
                    storedState = SuggestionDismissState(),
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = true,
                    nowEpochMs = now,
                ),
            )
        assertEquals(2, masked.suggestions.size)
        val digits = Regex("\\d")
        masked.suggestions.forEach { suggestion ->
            assertTrue(suggestion.suppressedByMask)
            assertNull(suggestion.prefillCandidate, "masked suggestions never carry prefill")
            assertNull(darkSuggestionPrefillCandidate(suggestion, masked = true))
            assertFalse(digits.containsMatchIn(suggestion.headline), suggestion.headline)
        }
        val recurring = masked.suggestions.first { it.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
        val evidenceTexts = darkSuggestionEvidenceTexts(recurring, masked = true)
        assertTrue(evidenceTexts.isNotEmpty())
        assertTrue(evidenceTexts.none { digits.containsMatchIn(it) }, evidenceTexts.toString())
        val accessibility = darkSuggestionAccessibilityText(recurring, masked = true)
        assertTrue(accessibility.isNotBlank())
        assertFalse(digits.containsMatchIn(accessibility), accessibility)
        val labels = darkSuggestionActionLabels(recurring, masked = true)
        assertFalse(labels.contains(DARK_SUGGESTION_ACTION_PREFILL))
        assertTrue(labels.contains(DARK_SUGGESTION_ACTION_VIEW_EVIDENCE))
        // The engine's own masked headline/evidence and our card strings contain no amount digits.
        assertFalse(recurring.headline.any { it.isDigit() }, recurring.headline)
        assertTrue(recurring.evidence.all { it.amountMinor == null })
        assertEquals("金额已隐藏", evidenceTexts.first().substringAfter("："))
    }

    @Test
    fun appearancePreferencesDefaultsAndInMemoryRoundTripAreIndependentAndSnapshotObservable() {
        val legacy =
            object : AppearancePreferences {
                override fun appearance(): AppearanceMode = AppearanceMode.Light

                override fun setAppearance(appearance: AppearanceMode) = Unit

                override fun amountMasked(): Boolean = false

                override fun setAmountMasked(masked: Boolean) = Unit
            }
        assertTrue(legacy.suggestionsEnabled(), "default master switch is enabled")
        assertFalse(legacy.suggestionReducedFrequency(), "default reduced frequency is off")
        legacy.setSuggestionsEnabled(false)
        legacy.setSuggestionReducedFrequency(true)
        assertTrue(legacy.suggestionsEnabled(), "the default setter is a no-op")
        assertFalse(legacy.suggestionReducedFrequency(), "the default setter is a no-op")

        val preferences = InMemoryAppearancePreferences()
        assertTrue(preferences.suggestionsEnabled())
        assertFalse(preferences.suggestionReducedFrequency())
        var enabledReads = 0
        var reducedReads = 0
        Snapshot.observe(readObserver = { enabledReads++ }) { preferences.suggestionsEnabled() }
        Snapshot.observe(readObserver = { reducedReads++ }) { preferences.suggestionReducedFrequency() }
        preferences.setSuggestionsEnabled(false)
        preferences.setSuggestionReducedFrequency(true)
        assertFalse(preferences.suggestionsEnabled())
        assertTrue(preferences.suggestionReducedFrequency())
        assertTrue(enabledReads > 0, "suggestionsEnabled reads register with snapshots")
        assertTrue(reducedReads > 0, "suggestionReducedFrequency reads register with snapshots")
        assertFalse(preferences.amountMasked(), "suggestion prefs stay independent of privacy mask")
        assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        preferences.setAmountMasked(true)
        preferences.setAppearance(AppearanceMode.Dark)
        assertFalse(preferences.suggestionsEnabled(), "privacy writes never move suggestion toggles")
        assertTrue(preferences.suggestionReducedFrequency())
        val rebuilt =
            InMemoryAppearancePreferences(
                suggestionsEnabled = preferences.suggestionsEnabled(),
                suggestionReducedFrequency = preferences.suggestionReducedFrequency(),
            )
        assertFalse(rebuilt.suggestionsEnabled())
        assertTrue(rebuilt.suggestionReducedFrequency())
        assertTrue(InMemoryAppearancePreferences().suggestionsEnabled())
        assertFalse(InMemoryAppearancePreferences().suggestionReducedFrequency())
    }

    @Test
    fun prefsTogglesAndReducedFrequencyFlowThroughTheUiEvaluation() {
        val disabled =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = crossedOverSnapshot,
                    storedState = SuggestionDismissState(),
                    suggestionsEnabled = false,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
        assertTrue(disabled.suggestions.isEmpty(), "master switch off yields no suggestions")
        assertTrue(disabled.nextState.emittedKeys.isEmpty(), "switching off consumes no dedupe key")
        val reduced =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = crossedOverSnapshot,
                    storedState = SuggestionDismissState(),
                    suggestionsEnabled = true,
                    reducedFrequency = true,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
        assertEquals(listOf(SuggestionRuleId.BUDGET_CROSSED_OVER), reduced.suggestions.map { it.ruleId })
        val all =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = crossedOverSnapshot,
                    storedState = SuggestionDismissState(),
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
        assertEquals(
            setOf(SuggestionRuleId.BUDGET_CROSSED_OVER, SuggestionRuleId.RECURRING_DUE_SOON),
            all.suggestions.map { it.ruleId }.toSet(),
        )
    }

    @Test
    fun collapsedCardDoesNotPersistEmittedKeysUntilExpanded() {
        val state = SuggestionDismissState()
        val evaluation =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = crossedOverSnapshot,
                    storedState = state,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
        assertTrue(evaluation.nextState.emittedKeys.isNotEmpty())
        assertNull(darkSuggestionEmissionToPersist(expanded = false, current = state, evaluation = evaluation))
        val persisted =
            assertNotNull(
                darkSuggestionEmissionToPersist(expanded = true, current = state, evaluation = evaluation),
            )
        assertEquals(evaluation.nextState.emittedKeys, persisted.emittedKeys)
        assertNull(
            darkSuggestionEmissionToPersist(expanded = true, current = persisted, evaluation = evaluation),
            "already-emitted keys are not persisted again",
        )
    }

    private object LocalSuggestionSnapshotFactory {
        fun crossedOverAndRecurring(
            ledgerId: LedgerId,
            nowEpochMs: Long,
            categoryId: CategoryId,
        ) = LocalSuggestionSnapshot(
            scope =
                SuggestionScope(
                    ledgerId = ledgerId,
                    periodKey = "2026-03",
                    currencyCode = "CNY",
                ),
            budgets = listOf(SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)),
            recurringItems =
                listOf(
                    SuggestionRecurringItem(
                        recurringId = "recurring-rent",
                        categoryId = categoryId,
                        expectedAmountMinor = 4_200L,
                        dueAtEpochMs = nowEpochMs + 1_000L,
                        active = true,
                    ),
                ),
        )
    }

    @Test
    fun productionSnapshotForUiCarriesLandedRecurringAndCategoryInputs() =
        runBlocking {
            val nowMs = 1_000_000_000L
            val gateway = DarkInsightsFakeGateway()
            gateway.ledgerId = darkInsightsLedgerId
            gateway.reportResults.add(
                DarkInsightsReportResult.Ready(
                    darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH)),
                ),
            )
            gateway.budgetResult =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = cny,
                        netExpenseMinorUnits = 3_000L,
                        limitMinorUnits = 100_000L,
                        remainingMinorUnits = 97_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            val recurring =
                SuggestionRecurringItem(
                    recurringId = "rec-rent",
                    categoryId = categoryId,
                    expectedAmountMinor = 4_200L,
                    dueAtEpochMs = nowMs + 1_000L,
                    active = true,
                )
            val spending =
                SuggestionCategorySpending(
                    categoryId = categoryId,
                    currentPeriodExpenseMinorUnits = 15_000L,
                    previousPeriodExpenseMinorUnits = 10_000L,
                )
            gateway.suggestionInputsResult =
                DarkSuggestionInputsRead.Ready(
                    DarkSuggestionInputs(recurringItems = listOf(recurring), categorySpending = listOf(spending)),
                )
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            controller.loadBudget()
            controller.loadSuggestionInputs(dataVersion = 0)

            val snapshot =
                assertNotNull(
                    darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0),
                    "the card snapshot reads the controller's landed inputs",
                )
            assertEquals("2026-11", snapshot.scope.periodKey)
            assertEquals("CNY", snapshot.scope.currencyCode)
            assertEquals(listOf(recurring), snapshot.recurringItems)
            assertEquals(listOf(spending), snapshot.categorySpending)
            assertNull(
                darkLocalSuggestionSnapshotForUi(controller, dataVersion = 1),
                "another dataVersion never sees the cached snapshot",
            )

            val evaluation =
                assertNotNull(
                    darkEvaluateLocalSuggestionsForUi(
                        snapshot = snapshot,
                        storedState = SuggestionDismissState(),
                        suggestionsEnabled = true,
                        reducedFrequency = false,
                        masked = false,
                        nowEpochMs = nowMs,
                    ),
                )
            assertEquals(
                setOf(SuggestionRuleId.RECURRING_DUE_SOON, SuggestionRuleId.LARGE_CATEGORY_SPIKE),
                evaluation.suggestions.map { suggestion -> suggestion.ruleId }.toSet(),
                "both rules are reachable through the production snapshot builder",
            )
            val due = evaluation.suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
            val spike = evaluation.suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.LARGE_CATEGORY_SPIKE }
            assertTrue(
                darkSuggestionEvidenceTexts(due, masked = false).any { line -> line.contains("42.00") && line.contains("CNY") },
                darkSuggestionEvidenceTexts(due, masked = false).toString(),
            )
            assertTrue(
                darkSuggestionEvidenceTexts(spike, masked = false).any { line -> line.contains("150.00") && line.contains("CNY") },
                darkSuggestionEvidenceTexts(spike, masked = false).toString(),
            )
            assertTrue(
                darkSuggestionEvidenceTexts(spike, masked = false).any { line -> line.contains("100.00") && line.contains("CNY") },
                darkSuggestionEvidenceTexts(spike, masked = false).toString(),
            )
            assertTrue(
                darkSuggestionEvidenceTexts(spike, masked = false).any { line -> line.contains("50.00") && line.contains("CNY") },
                darkSuggestionEvidenceTexts(spike, masked = false).toString(),
            )
            val prefill = assertNotNull(darkSuggestionPrefillCandidate(due, masked = false))
            assertEquals(categoryId, prefill.suggestedCategoryId)
            assertEquals(4_200L, prefill.suggestedAmountMinor)
            assertEquals("CNY", prefill.currencyCode)
            val maskedSpike =
                assertNotNull(
                    darkEvaluateLocalSuggestionsForUi(
                        snapshot = snapshot,
                        storedState = SuggestionDismissState(),
                        suggestionsEnabled = true,
                        reducedFrequency = false,
                        masked = true,
                        nowEpochMs = nowMs,
                    ),
                ).suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.LARGE_CATEGORY_SPIKE }
            val digits = Regex("\\d")
            assertTrue(maskedSpike.suppressedByMask)
            assertTrue(darkSuggestionEvidenceTexts(maskedSpike, masked = true).none { line -> digits.containsMatchIn(line) })
            assertFalse(digits.containsMatchIn(maskedSpike.headline), maskedSpike.headline)
        }

    @Test
    fun failedUnavailableOrLoadingInputsYieldNoSnapshotAndNeverOldData() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            gateway.ledgerId = darkInsightsLedgerId
            gateway.reportResults.add(
                DarkInsightsReportResult.Ready(
                    darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH)),
                ),
            )
            gateway.budgetResult =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = cny,
                        netExpenseMinorUnits = 3_000L,
                        limitMinorUnits = 100_000L,
                        remainingMinorUnits = 97_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            var calls = 0
            gateway.suggestionInputsHandler = { _, _ ->
                calls += 1
                when (calls) {
                    1 -> DarkSuggestionInputsRead.Ready(DarkSuggestionInputs(recurringItems = listOf(SuggestionRecurringItem(recurringId = "rec-stale"))))
                    else -> DarkSuggestionInputsRead.Failed("本地建议数据读取失败，请稍后再试")
                }
            }
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            controller.loadBudget()
            assertNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0), "not loaded yields no snapshot")
            controller.loadSuggestionInputs(dataVersion = 0)
            assertNotNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0))
            controller.retrySuggestionInputs()
            assertNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0), "retry clears the old inputs")
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            val failed = assertIs<DarkSuggestionInputsRead.Failed>(controller.suggestionInputsForScope(0))
            assertEquals("本地建议数据读取失败，请稍后再试", failed.message)
            assertNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0), "a failure never reuses old rows")
            gateway.suggestionInputsHandler = null
            gateway.suggestionInputsResult = DarkSuggestionInputsRead.Unavailable
            controller.retrySuggestionInputs()
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkSuggestionInputsRead.Unavailable>(controller.suggestionInputsForScope(0))
            assertNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0))
        }

    @Test
    fun failedSuggestionStateReadNeverAutoSavesOverExistingRows() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            gateway.suggestionStateRead = DarkSuggestionStateRead.Unavailable
            val failedRead = darkLoadSuggestionStateForCard(gateway)
            assertEquals(DarkSuggestionStateRead.Unavailable, failedRead)
            assertNull(darkSuggestionStoredState(failedRead), "a failed read is not an empty state")
            val savedOnFailure =
                darkPersistSuggestionEmissionForCard(
                    gateway = gateway,
                    stateRead = failedRead,
                    expanded = true,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                )
            assertFalse(savedOnFailure)
            assertTrue(gateway.savedSuggestionStates.isEmpty(), "a failed state read never replaces dismissal rows")

            gateway.suggestionStateFailure = IllegalStateException("storage unavailable")
            val thrownRead = darkLoadSuggestionStateForCard(gateway)
            assertEquals(DarkSuggestionStateRead.Unavailable, thrownRead)
            assertFalse(
                darkPersistSuggestionEmissionForCard(
                    gateway = gateway,
                    stateRead = thrownRead,
                    expanded = true,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
            assertTrue(gateway.savedSuggestionStates.isEmpty())

            gateway.suggestionStateFailure = null
            gateway.suggestionStateRead = DarkSuggestionStateRead.Ready(SuggestionDismissState())
            val readyRead = darkLoadSuggestionStateForCard(gateway)
            assertNotNull(darkSuggestionStoredState(readyRead))
            assertFalse(
                darkPersistSuggestionEmissionForCard(
                    gateway = gateway,
                    stateRead = readyRead,
                    expanded = false,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
                "a collapsed card persists nothing",
            )
            assertTrue(gateway.savedSuggestionStates.isEmpty())
            assertTrue(
                darkPersistSuggestionEmissionForCard(
                    gateway = gateway,
                    stateRead = readyRead,
                    expanded = true,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
            assertEquals(1, gateway.savedSuggestionStates.size, "a Ready state persists exactly one emission")
            assertTrue(
                gateway.savedSuggestionStates
                    .single()
                    .emittedKeys
                    .isNotEmpty(),
            )
        }

    private fun realMappedInputs(
        month: YearMonth,
        today: RecurringBillDate,
        nowEpochMs: Long,
        currentSpendMinor: Long = 0L,
        previousSpendMinor: Long = 0L,
    ): DarkSuggestionInputsRead {
        val planId = RecurringBillPlanId("plan-synthetic-rent")
        val createdAt = Instant.parse("2026-01-01T00:00:00Z")
        val revision =
            RecurringBillPlanRevisionRecord(
                ledgerId = darkInsightsLedgerId,
                planId = planId,
                revision = 1,
                cadence = RecurringBillCadence.MONTHLY,
                anchorDate = today,
                amountKind = RecurringBillAmountKind.FIXED,
                fixedAmount = Money.ofMinor(4_200L, cny),
                currency = cny,
                handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
                autoPostAuthorized = false,
                paused = false,
                effectiveFrom = RecurringBillDate(today.year, today.month, 1),
                effectiveUntil = null,
                paymentAccountId = AccountId("account-payment"),
                categoryId = categoryId,
                note = "",
                createdAt = createdAt,
            )
        val plan =
            RecurringBillPlanRecord(
                ledgerId = darkInsightsLedgerId,
                planId = planId,
                name = "SYN-RENT",
                currentRevision = 1,
                current = revision,
                createdAt = createdAt,
                updatedAt = createdAt,
            )
        val occurrence =
            RecurringBillOccurrenceRecord(
                ledgerId = darkInsightsLedgerId,
                planId = planId,
                key = RecurringBillOccurrenceKey(darkInsightsLedgerId, planId, today),
                scheduledDate = today,
                planRevision = 1,
                stage = RecurringBillOccurrenceStage.DUE_REMINDER,
                autoPostEligible = false,
                isOverdueNoBackfill = false,
                createdAt = createdAt,
                updatedAt = createdAt,
            )
        val overview =
            RecurringBillOverview(
                ledgerId = darkInsightsLedgerId,
                plans = listOf(plan),
                occurrences =
                    listOf(
                        RecurringBillOccurrenceView(
                            occurrence = occurrence,
                            planName = "SYN-RENT",
                            revision = revision,
                            candidates = emptyList(),
                            links = emptyList(),
                            openDraft = null,
                            autoPostAttempt = null,
                        ),
                    ),
            )

        fun activityFor(
            month: YearMonth,
            spendMinor: Long,
        ): MonthlyActivity =
            MonthlyActivity(
                ledgerId = darkInsightsLedgerId,
                month = month,
                currencies = emptyList(),
                expenseCategories =
                    if (spendMinor > 0L) {
                        listOf(
                            MonthlyCategoryTotal(
                                categoryId = categoryId,
                                categoryName = "SYN-CATEGORY",
                                totals =
                                    listOf(
                                        MonthlyCategoryCurrencyTotal(
                                            currency = cny,
                                            positiveMinorUnits = spendMinor,
                                            refundMinorUnits = 0L,
                                        ),
                                    ),
                                children = emptyList(),
                            ),
                        )
                    } else {
                        emptyList()
                    },
                incomeCategories = emptyList(),
            )
        val current = activityFor(month, currentSpendMinor)
        val previous = activityFor(month.minus(1, DateTimeUnit.MONTH), previousSpendMinor)
        return when (
            val result =
                buildSuggestionInputs(
                    overview = overview,
                    currentMonthActivity = current,
                    previousMonthActivity = previous,
                    currency = cny,
                    selectedMonth = month,
                    today = today,
                    nowEpochMs = nowEpochMs,
                )
        ) {
            SuggestionInputsResult.InvalidState ->
                DarkSuggestionInputsRead.Failed("本地建议数据不一致，暂时无法展示")
            is SuggestionInputsResult.Ready ->
                DarkSuggestionInputsRead.Ready(
                    DarkSuggestionInputs(
                        recurringItems = result.inputs.recurringItems,
                        categorySpending = result.inputs.categorySpending,
                    ),
                )
        }
    }

    @Test
    fun controllerOrchestratesRealMappedInputsAndAdjacentMonthNeverReappearsAfterDismissal() =
        runBlocking {
            val today = RecurringBillDate(2026, 11, 15)
            val nowMs = Instant.parse("2026-11-15T15:59:59.500Z").toEpochMilliseconds()
            val gateway = DarkInsightsFakeGateway()
            gateway.ledgerId = darkInsightsLedgerId
            gateway.ledgerCurrency = cny
            gateway.reportResults.add(
                DarkInsightsReportResult.Ready(
                    darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH)),
                ),
            )
            gateway.budgetResult = DarkBudgetReadState.Unset
            gateway.suggestionInputsHandler = { month, currency ->
                assertEquals(cny, currency)
                realMappedInputs(
                    month = month,
                    today = today,
                    nowEpochMs = nowMs,
                    currentSpendMinor = 15_000L,
                    previousSpendMinor = 10_000L,
                )
            }
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            controller.loadBudget()
            assertEquals(DarkBudgetReadState.Unset, controller.budgetState)
            controller.loadSuggestionInputs(dataVersion = 0)

            val novemberSnapshot = assertNotNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0))
            assertEquals("2026-11", novemberSnapshot.scope.periodKey)
            assertEquals("CNY", novemberSnapshot.scope.currencyCode)
            val expectedKey =
                RecurringBillOccurrenceKey(
                    darkInsightsLedgerId,
                    RecurringBillPlanId("plan-synthetic-rent"),
                    today,
                ).value
            val novemberRecurring = novemberSnapshot.recurringItems.single()
            assertEquals(expectedKey, novemberRecurring.recurringId)
            assertEquals(
                Instant.parse("2026-11-15T15:59:59.999Z").toEpochMilliseconds(),
                novemberRecurring.dueAtEpochMs,
                "today's due instant is the Shanghai end of day, still eligible when evaluation runs later",
            )
            assertEquals(4_200L, novemberRecurring.expectedAmountMinor)
            assertEquals(categoryId, novemberRecurring.categoryId)
            val novemberSpending = novemberSnapshot.categorySpending.single()
            assertEquals(15_000L, novemberSpending.currentPeriodExpenseMinorUnits)
            assertEquals(10_000L, novemberSpending.previousPeriodExpenseMinorUnits)

            val novemberEval =
                assertNotNull(
                    darkEvaluateLocalSuggestionsForUi(
                        snapshot = novemberSnapshot,
                        storedState = SuggestionDismissState(),
                        suggestionsEnabled = true,
                        reducedFrequency = false,
                        masked = false,
                        nowEpochMs = nowMs,
                    ),
                )
            assertEquals(
                setOf(SuggestionRuleId.RECURRING_DUE_SOON, SuggestionRuleId.LARGE_CATEGORY_SPIKE),
                novemberEval.suggestions.map { suggestion -> suggestion.ruleId }.toSet(),
            )
            val due = novemberEval.suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
            val prefill = assertNotNull(darkSuggestionPrefillCandidate(due, masked = false))
            assertEquals(categoryId, prefill.suggestedCategoryId)
            assertEquals(4_200L, prefill.suggestedAmountMinor)
            assertEquals("CNY", prefill.currencyCode)

            val content =
                assertIs<DarkSuggestionCardContent.Ready>(
                    darkSuggestionCardContent(
                        suggestionsEnabled = true,
                        stateRead = DarkSuggestionStateRead.Ready(SuggestionDismissState()),
                        month = controller.budgetMonth,
                        scopeCurrency = darkSuggestionScopeCurrency(controller.budgetState, controller.reportData, gateway.ledgerCurrency),
                        ledgerId = gateway.ledgerId,
                        inputsRead = controller.suggestionInputsForScope(0),
                        inputsLoading = controller.suggestionInputsLoading,
                        snapshot = novemberSnapshot,
                        nowEpochMs = nowMs,
                    ),
                )
            assertEquals(2, content.suggestions.size)
            assertNull(darkSuggestionCardStatusText(content))

            val dismissedState = SuggestionDismissState().dismiss(due.dedupeKey)
            val afterDismiss =
                assertNotNull(
                    darkEvaluateLocalSuggestionsForUi(
                        snapshot = novemberSnapshot,
                        storedState = dismissedState,
                        suggestionsEnabled = true,
                        reducedFrequency = false,
                        masked = false,
                        nowEpochMs = nowMs,
                    ),
                )
            assertTrue(afterDismiss.suggestions.none { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON })

            controller.stepPeriod(1)
            controller.loadBudget()
            assertEquals(YearMonth(2026, 12), controller.budgetMonth)
            controller.loadSuggestionInputs(dataVersion = 0)
            val decemberSnapshot = assertNotNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0))
            assertEquals("2026-12", decemberSnapshot.scope.periodKey)
            assertTrue(decemberSnapshot.recurringItems.isEmpty(), "the November occurrence never maps into December")
            val decemberEval =
                assertNotNull(
                    darkEvaluateLocalSuggestionsForUi(
                        snapshot = decemberSnapshot,
                        storedState = dismissedState,
                        suggestionsEnabled = true,
                        reducedFrequency = false,
                        masked = false,
                        nowEpochMs = nowMs,
                    ),
                )
            assertTrue(
                decemberEval.suggestions.none { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON },
                "the same occurrence cannot reappear under a new period dedupe key",
            )
            assertEquals(
                listOf(YearMonth(2026, 11) to cny, YearMonth(2026, 12) to cny),
                gateway.suggestionInputsRequests,
            )
        }

    @Test
    fun emptyLedgerReportWithoutBudgetUsesLedgerCurrencyAndUnresolvedScopeIsNeverEmpty() =
        runBlocking {
            val today = RecurringBillDate(2026, 11, 15)
            val nowMs = Instant.parse("2026-11-15T15:59:59.500Z").toEpochMilliseconds()
            val emptyData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(currencies = emptyList(), transactionCount = 0),
                    P806Period(P806PeriodKind.MONTH),
                )
            val gateway = DarkInsightsFakeGateway()
            gateway.ledgerId = darkInsightsLedgerId
            gateway.ledgerCurrency = cny
            gateway.reportResults.add(DarkInsightsReportResult.Empty(emptyData))
            gateway.budgetResult = DarkBudgetReadState.Unset
            gateway.suggestionInputsResult = realMappedInputs(YearMonth(2026, 11), today, nowMs)
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            controller.loadBudget()
            assertTrue(controller.reportData!!.currencies.isEmpty())
            assertEquals(DarkBudgetReadState.Unset, controller.budgetState)
            controller.loadSuggestionInputs(dataVersion = 0)
            assertEquals(listOf(YearMonth(2026, 11) to cny), gateway.suggestionInputsRequests)
            val snapshot = assertNotNull(darkLocalSuggestionSnapshotForUi(controller, dataVersion = 0))
            val stateRead = DarkSuggestionStateRead.Ready(SuggestionDismissState())
            val content =
                assertIs<DarkSuggestionCardContent.Ready>(
                    darkSuggestionCardContent(
                        suggestionsEnabled = true,
                        stateRead = stateRead,
                        month = controller.budgetMonth,
                        scopeCurrency = darkSuggestionScopeCurrency(controller.budgetState, controller.reportData, gateway.ledgerCurrency),
                        ledgerId = gateway.ledgerId,
                        inputsRead = controller.suggestionInputsForScope(0),
                        inputsLoading = controller.suggestionInputsLoading,
                        snapshot = snapshot,
                        nowEpochMs = nowMs,
                    ),
                )
            assertEquals(
                setOf(SuggestionRuleId.RECURRING_DUE_SOON),
                content.suggestions.map { suggestion -> suggestion.ruleId }.toSet(),
            )
            assertNull(
                darkSuggestionCardStatusText(content),
                "an empty-report ledger with a recurring due item is a Ready result, not the empty copy",
            )

            val unresolvedGateway = DarkInsightsFakeGateway()
            unresolvedGateway.ledgerId = darkInsightsLedgerId
            unresolvedGateway.reportResults.add(DarkInsightsReportResult.Empty(emptyData))
            unresolvedGateway.budgetResult = DarkBudgetReadState.Unset
            val unresolvedController = DarkInsightsController(unresolvedGateway)
            unresolvedController.loadReport()
            unresolvedController.loadBudget()
            unresolvedController.loadSuggestionInputs(dataVersion = 0)
            assertTrue(unresolvedGateway.suggestionInputsRequests.isEmpty(), "no resolved currency means no input read")
            val unresolved =
                darkSuggestionCardContent(
                    suggestionsEnabled = true,
                    stateRead = stateRead,
                    month = unresolvedController.budgetMonth,
                    scopeCurrency = darkSuggestionScopeCurrency(unresolvedController.budgetState, unresolvedController.reportData, unresolvedGateway.ledgerCurrency),
                    ledgerId = unresolvedGateway.ledgerId,
                    inputsRead = unresolvedController.suggestionInputsForScope(0),
                    inputsLoading = unresolvedController.suggestionInputsLoading,
                    snapshot = darkLocalSuggestionSnapshotForUi(unresolvedController, 0),
                    nowEpochMs = nowMs,
                )
            assertIs<DarkSuggestionCardContent.ScopeCurrencyUnavailable>(unresolved)
            assertEquals(DARK_SUGGESTIONS_SCOPE_CURRENCY_UNAVAILABLE_TEXT, darkSuggestionCardStatusText(unresolved))
            assertTrue(unresolved.showsRetry)
            assertFalse(darkSuggestionCardStatusText(unresolved) == DARK_SUGGESTIONS_EMPTY_TEXT)
        }

    @Test
    fun cardDisplayStateResolverCoversEveryBranchAndNeverMapsUnreadyScopesToEmpty() {
        val readyState = DarkSuggestionStateRead.Ready(SuggestionDismissState())
        val readyInputs = DarkSuggestionInputsRead.Ready(DarkSuggestionInputs())

        fun resolve(
            enabled: Boolean = true,
            state: DarkSuggestionStateRead? = readyState,
            month: YearMonth? = march,
            currency: CurrencyUnit? = cny,
            ledger: LedgerId? = ledgerId,
            inputs: DarkSuggestionInputsRead? = readyInputs,
            loading: Boolean = false,
            snapshot: LocalSuggestionSnapshot? = crossedOverSnapshot,
        ): DarkSuggestionCardContent =
            darkSuggestionCardContent(
                suggestionsEnabled = enabled,
                stateRead = state,
                month = month,
                scopeCurrency = currency,
                ledgerId = ledger,
                inputsRead = inputs,
                inputsLoading = loading,
                snapshot = snapshot,
                nowEpochMs = now,
            )

        val stateLoading = resolve(state = null)
        assertEquals(DarkSuggestionCardContent.StateLoading, stateLoading)
        assertEquals(DARK_SUGGESTIONS_LOADING_TEXT, darkSuggestionCardStatusText(stateLoading))
        assertFalse(stateLoading.showsRetry)

        val stateUnavailable = resolve(state = DarkSuggestionStateRead.Unavailable)
        assertEquals(DarkSuggestionCardContent.StateUnavailable, stateUnavailable)
        assertEquals(DARK_SUGGESTIONS_STATE_FAILED_TEXT, darkSuggestionCardStatusText(stateUnavailable))
        assertTrue(stateUnavailable.showsRetry)

        val disabled = resolve(enabled = false)
        assertEquals(DarkSuggestionCardContent.Disabled, disabled)
        assertEquals(DARK_SUGGESTIONS_DISABLED_TEXT, darkSuggestionCardStatusText(disabled))
        assertFalse(disabled.showsRetry)

        val noMonth = resolve(month = null)
        assertEquals(DarkSuggestionCardContent.PeriodUnsupported, noMonth)
        assertEquals(DARK_SUGGESTIONS_PERIOD_UNSUPPORTED_TEXT, darkSuggestionCardStatusText(noMonth))
        assertFalse(noMonth.showsRetry)

        val noCurrency = resolve(currency = null)
        assertEquals(DarkSuggestionCardContent.ScopeCurrencyUnavailable, noCurrency)
        assertEquals(DARK_SUGGESTIONS_SCOPE_CURRENCY_UNAVAILABLE_TEXT, darkSuggestionCardStatusText(noCurrency))
        assertTrue(noCurrency.showsRetry)

        val noLedger = resolve(ledger = null)
        assertEquals(DarkSuggestionCardContent.ScopeLedgerUnavailable, noLedger)
        assertEquals(DARK_SUGGESTIONS_SCOPE_LEDGER_UNAVAILABLE_TEXT, darkSuggestionCardStatusText(noLedger))
        assertTrue(noLedger.showsRetry)

        val inputsLoading = resolve(inputs = null, loading = true)
        assertEquals(DarkSuggestionCardContent.InputsLoading, inputsLoading)
        assertEquals(DARK_SUGGESTIONS_LOADING_TEXT, darkSuggestionCardStatusText(inputsLoading))
        assertFalse(inputsLoading.showsRetry)

        val inputsUnavailable = resolve(inputs = DarkSuggestionInputsRead.Unavailable)
        assertEquals(DarkSuggestionCardContent.InputsUnavailable, inputsUnavailable)
        assertEquals(DARK_SUGGESTIONS_INPUTS_UNAVAILABLE_TEXT, darkSuggestionCardStatusText(inputsUnavailable))
        assertTrue(inputsUnavailable.showsRetry)

        val inputsFailed = resolve(inputs = DarkSuggestionInputsRead.Failed("synthetic read failure"))
        assertIs<DarkSuggestionCardContent.InputsFailed>(inputsFailed)
        assertEquals("synthetic read failure", darkSuggestionCardStatusText(inputsFailed))
        assertTrue(inputsFailed.showsRetry)

        val unresolvedSnapshot = resolve(snapshot = null)
        assertEquals(DarkSuggestionCardContent.ScopeLedgerUnavailable, unresolvedSnapshot)
        assertTrue(unresolvedSnapshot.showsRetry)

        val emptySnapshot =
            darkLocalSuggestionSnapshot(
                ledgerId = ledgerId,
                month = march,
                budgetState = DarkBudgetReadState.Unset,
                ledgerCurrency = cny,
            )
        val readyEmpty = assertIs<DarkSuggestionCardContent.Ready>(resolve(snapshot = emptySnapshot))
        assertTrue(readyEmpty.suggestions.isEmpty())
        assertEquals(DARK_SUGGESTIONS_EMPTY_TEXT, darkSuggestionCardStatusText(readyEmpty))
        assertFalse(readyEmpty.showsRetry)

        val ready = assertIs<DarkSuggestionCardContent.Ready>(resolve())
        assertEquals(
            setOf(SuggestionRuleId.BUDGET_CROSSED_OVER, SuggestionRuleId.RECURRING_DUE_SOON),
            ready.suggestions.map { suggestion -> suggestion.ruleId }.toSet(),
        )
        assertNull(darkSuggestionCardStatusText(ready))
        assertFalse(ready.showsRetry)

        listOf(
            stateLoading,
            stateUnavailable,
            disabled,
            noMonth,
            noCurrency,
            noLedger,
            inputsLoading,
            inputsUnavailable,
            inputsFailed,
            unresolvedSnapshot,
        ).forEach { content ->
            assertNotNull(darkSuggestionCardStatusText(content))
            assertTrue(
                darkSuggestionCardStatusText(content) != DARK_SUGGESTIONS_EMPTY_TEXT,
                "an unready state never renders the empty copy: $content",
            )
        }
    }

    @Test
    fun suggestionStateWriterSerializesEmissionDismissalAndSnoozeAgainstTheLatestState() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            val writer = DarkSuggestionStateWriter(gateway)
            assertIs<DarkSuggestionStateRead.Ready>(writer.loadState())
            val evaluation =
                assertNotNull(
                    darkEvaluateLocalSuggestionsForUi(
                        snapshot = crossedOverSnapshot,
                        storedState = SuggestionDismissState(),
                        suggestionsEnabled = true,
                        reducedFrequency = false,
                        masked = false,
                        nowEpochMs = now,
                    ),
                )
            val dismissedKey = evaluation.suggestions.first().dedupeKey
            val gate = CompletableDeferred<Unit>()
            gateway.saveSuggestionStateGate = gate

            val emissionJob =
                launch {
                    assertTrue(
                        writer.persistEmission(
                            expanded = true,
                            snapshot = crossedOverSnapshot,
                            suggestionsEnabled = true,
                            reducedFrequency = false,
                            masked = false,
                            nowEpochMs = now,
                        ),
                    )
                }
            while (gateway.saveStartedSuggestionStates.isEmpty()) yield()
            val dismissalJob = launch { assertTrue(writer.dismiss(dismissedKey, now)) }
            repeat(3) { yield() }
            assertEquals(
                1,
                gateway.saveStartedSuggestionStates.size,
                "the dismissal write waits for the in-flight emission write",
            )
            assertTrue(gateway.savedSuggestionStates.isEmpty(), "the emission is still inside its save")
            gate.complete(Unit)
            joinAll(emissionJob, dismissalJob)

            assertEquals(2, gateway.savedSuggestionStates.size)
            val firstSaved = gateway.savedSuggestionStates[0]
            assertTrue(firstSaved.emittedKeys.isNotEmpty())
            assertTrue(dismissedKey !in firstSaved.dismissedKeys)
            val secondSaved = gateway.savedSuggestionStates[1]
            assertTrue(dismissedKey in secondSaved.dismissedKeys)
            assertEquals(
                firstSaved.emittedKeys,
                secondSaved.emittedKeys,
                "the dismissal merges against the latest state and never drops the emission keys",
            )
            assertEquals(DarkSuggestionStateRead.Ready(secondSaved), writer.read)

            assertTrue(writer.snooze("synthetic-snooze-key", now + 5_000L, now))
            val thirdSaved = gateway.savedSuggestionStates[2]
            assertEquals(now + 5_000L, thirdSaved.snoozedUntilByKey["synthetic-snooze-key"])
            assertEquals(secondSaved.dismissedKeys, thirdSaved.dismissedKeys)
            assertEquals(secondSaved.emittedKeys, thirdSaved.emittedKeys)
            assertEquals(DarkSuggestionStateRead.Ready(thirdSaved), writer.read)
            assertFalse(
                writer.persistEmission(
                    expanded = false,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
                "a collapsed card never writes",
            )
            assertEquals(3, gateway.savedSuggestionStates.size)
        }

    @Test
    fun cardEmissionDoesNotHideSuggestionsWhileWriterPersistsMergedStateAndDismissal() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            val writer = DarkSuggestionStateWriter(gateway)
            val initialRead = writer.loadState()
            var displayRead: DarkSuggestionStateRead? = initialRead
            val readyInputs = DarkSuggestionInputsRead.Ready(DarkSuggestionInputs())

            fun resolveDisplay(): DarkSuggestionCardContent =
                darkSuggestionCardContent(
                    suggestionsEnabled = true,
                    stateRead = displayRead,
                    month = march,
                    scopeCurrency = cny,
                    ledgerId = ledgerId,
                    inputsRead = readyInputs,
                    inputsLoading = false,
                    snapshot = crossedOverSnapshot,
                    nowEpochMs = now,
                )
            assertTrue(assertIs<DarkSuggestionStateRead.Ready>(initialRead).state.emittedKeys.isEmpty())

            // Mirrors the real card emission LaunchedEffect. The writer persists emittedKeys, but
            // displayRead is intentionally NOT replaced by the writer's merged state.
            assertTrue(
                writer.persistEmission(
                    expanded = true,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
            val persistedAfterEmission = assertIs<DarkSuggestionStateRead.Ready>(writer.read).state
            assertEquals(2, persistedAfterEmission.emittedKeys.size)
            val contentAfterEmission = assertIs<DarkSuggestionCardContent.Ready>(resolveDisplay())
            assertEquals(
                2,
                contentAfterEmission.suggestions.size,
                "current-session emitted keys never hide the suggestions just shown",
            )
            assertNull(darkSuggestionCardStatusText(contentAfterEmission))
            val recurring =
                contentAfterEmission.suggestions.first { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
            val prefill = assertNotNull(darkSuggestionPrefillCandidate(recurring, masked = false))
            assertEquals(4_200L, prefill.suggestedAmountMinor)

            // The user dismisses the recurring row: display loses only that row; persistence merges
            // the dismissal with the latest writer state (emittedKeys + dismissedKeys).
            val dismissedKey = recurring.dedupeKey
            assertTrue(writer.dismiss(dismissedKey, now))
            displayRead = darkSuggestionDisplayStateFromPersisted(writer.read, displayRead)
            val displayState = assertIs<DarkSuggestionStateRead.Ready>(displayRead).state
            assertTrue(dismissedKey in displayState.dismissedKeys)
            assertTrue(displayState.emittedKeys.isEmpty(), "display state never receives current-session emitted keys")
            val contentAfterDismiss = assertIs<DarkSuggestionCardContent.Ready>(resolveDisplay())
            assertEquals(setOf(SuggestionRuleId.BUDGET_CROSSED_OVER), contentAfterDismiss.suggestions.map { suggestion -> suggestion.ruleId }.toSet())
            val persistedAfterDismiss = assertIs<DarkSuggestionStateRead.Ready>(writer.read).state
            assertTrue(dismissedKey in persistedAfterDismiss.dismissedKeys)
            assertEquals(
                persistedAfterEmission.emittedKeys,
                persistedAfterDismiss.emittedKeys,
                "emitted keys still persist for next-session dedupe",
            )

            // Repeated saves neither rewrite identical state nor wipe dismissed/emitted keys.
            val savedCount = gateway.savedSuggestionStates.size
            assertFalse(writer.dismiss(dismissedKey, now))
            assertFalse(
                writer.persistEmission(
                    expanded = true,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
            assertEquals(savedCount, gateway.savedSuggestionStates.size)
            val remainingKey = contentAfterDismiss.suggestions.single().dedupeKey
            assertTrue(writer.dismiss(remainingKey, now))
            val merged = assertIs<DarkSuggestionStateRead.Ready>(writer.read).state
            assertEquals(setOf(dismissedKey, remainingKey), merged.dismissedKeys)
            assertEquals(persistedAfterDismiss.emittedKeys, merged.emittedKeys)

            // A next session reloads the persisted state: emitted keys still dedupe the suggestions.
            gateway.suggestionStateRead = assertNotNull(writer.read)
            val nextWriter = DarkSuggestionStateWriter(gateway)
            val nextRead = nextWriter.loadState()
            displayRead = nextRead
            val nextContent = assertIs<DarkSuggestionCardContent.Ready>(resolveDisplay())
            assertTrue(nextContent.suggestions.isEmpty(), "next-session dedupe still hides previously emitted suggestions")
            assertEquals(DARK_SUGGESTIONS_EMPTY_TEXT, darkSuggestionCardStatusText(nextContent))
            val nextState = assertIs<DarkSuggestionStateRead.Ready>(nextRead).state
            assertEquals(setOf(dismissedKey, remainingKey), nextState.dismissedKeys)
            assertEquals(persistedAfterDismiss.emittedKeys, nextState.emittedKeys)
        }

    @Test
    fun rapidTwoKeyDismissalsPatchDisplayFromPersistedStateWithoutDroppingEitherKeyOrLeakingEmissions() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            val writer = DarkSuggestionStateWriter(gateway)
            val initialRead = writer.loadState()
            val staleDisplay = initialRead
            val readyInputs = DarkSuggestionInputsRead.Ready(DarkSuggestionInputs())
            val initialContent =
                assertIs<DarkSuggestionCardContent.Ready>(
                    darkSuggestionCardContent(
                        suggestionsEnabled = true,
                        stateRead = staleDisplay,
                        month = march,
                        scopeCurrency = cny,
                        ledgerId = ledgerId,
                        inputsRead = readyInputs,
                        inputsLoading = false,
                        snapshot = crossedOverSnapshot,
                        nowEpochMs = now,
                    ),
                )
            val keys = initialContent.suggestions.map { suggestion -> suggestion.dedupeKey }
            assertEquals(2, keys.size)
            assertTrue(
                writer.persistEmission(
                    expanded = true,
                    snapshot = crossedOverSnapshot,
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
            // Both taps save before the first display patch is applied (stale display).
            assertTrue(writer.dismiss(keys[0], now))
            assertTrue(writer.dismiss(keys[1], now))
            val patched =
                assertIs<DarkSuggestionStateRead.Ready>(
                    darkSuggestionDisplayStateFromPersisted(writer.read, staleDisplay),
                )
            assertEquals(setOf(keys[0], keys[1]), patched.state.dismissedKeys, "both rapid dismissals survive a stale display")
            assertTrue(patched.state.emittedKeys.isEmpty(), "current-session emitted keys never reach display evaluation")
            val contentAfterBoth =
                assertIs<DarkSuggestionCardContent.Ready>(
                    darkSuggestionCardContent(
                        suggestionsEnabled = true,
                        stateRead = patched,
                        month = march,
                        scopeCurrency = cny,
                        ledgerId = ledgerId,
                        inputsRead = readyInputs,
                        inputsLoading = false,
                        snapshot = crossedOverSnapshot,
                        nowEpochMs = now,
                    ),
                )
            assertTrue(contentAfterBoth.suggestions.isEmpty(), "both dismissed rows are gone")
            val persisted = assertIs<DarkSuggestionStateRead.Ready>(writer.read).state
            assertEquals(setOf(keys[0], keys[1]), persisted.dismissedKeys)
            assertEquals(2, persisted.emittedKeys.size, "emitted keys remain in the persisted merged state")
            val patchedAgain =
                assertIs<DarkSuggestionStateRead.Ready>(
                    darkSuggestionDisplayStateFromPersisted(writer.read, staleDisplay),
                )
            assertEquals(patched.state, patchedAgain.state)
        }

    @Test
    fun cardRetryActionRoutesUnresolvedScopeToScopeReloadAndFailuresToTheirOwnSurface() {
        val readyState = DarkSuggestionStateRead.Ready(SuggestionDismissState())
        val readyInputs = DarkSuggestionInputsRead.Ready(DarkSuggestionInputs())

        fun contentFor(
            enabled: Boolean = true,
            state: DarkSuggestionStateRead? = readyState,
            month: YearMonth? = march,
            currency: CurrencyUnit? = cny,
            ledger: LedgerId? = ledgerId,
            inputs: DarkSuggestionInputsRead? = readyInputs,
            loading: Boolean = false,
        ): DarkSuggestionCardContent =
            darkSuggestionCardContent(
                suggestionsEnabled = enabled,
                stateRead = state,
                month = month,
                scopeCurrency = currency,
                ledgerId = ledger,
                inputsRead = inputs,
                inputsLoading = loading,
                snapshot = crossedOverSnapshot,
                nowEpochMs = now,
            )

        assertEquals(
            DarkSuggestionRetryAction.ReloadState,
            darkSuggestionRetryAction(contentFor(state = DarkSuggestionStateRead.Unavailable)),
        )
        assertEquals(
            DarkSuggestionRetryAction.ReloadScope,
            darkSuggestionRetryAction(contentFor(currency = null)),
        )
        assertEquals(
            DarkSuggestionRetryAction.ReloadScope,
            darkSuggestionRetryAction(contentFor(ledger = null)),
        )
        assertEquals(
            DarkSuggestionRetryAction.RetryInputs,
            darkSuggestionRetryAction(contentFor(inputs = DarkSuggestionInputsRead.Unavailable)),
        )
        assertEquals(
            DarkSuggestionRetryAction.RetryInputs,
            darkSuggestionRetryAction(contentFor(inputs = DarkSuggestionInputsRead.Failed("synthetic read failure"))),
        )
        assertNull(darkSuggestionRetryAction(contentFor(month = null)))
        assertNull(darkSuggestionRetryAction(contentFor(inputs = null, loading = true)))
        assertNull(darkSuggestionRetryAction(contentFor(state = null)))
        assertNull(darkSuggestionRetryAction(contentFor(enabled = false)))
        assertNull(darkSuggestionRetryAction(contentFor()))
        assertTrue(contentFor(currency = null).showsRetry)
        assertTrue(contentFor(ledger = null).showsRetry)
        assertFalse(contentFor(month = null).showsRetry)
    }
}
