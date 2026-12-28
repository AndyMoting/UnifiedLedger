package com.unifiedledger.ui

import androidx.compose.runtime.snapshots.Snapshot
import com.unifiedledger.application.LocalSuggestionSnapshot
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.SuggestionBudgetObservation
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionRecurringItem
import com.unifiedledger.application.SuggestionRuleId
import com.unifiedledger.application.SuggestionScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DARK_INSIGHTS_SUGGESTIONS_ITEM_KEY
import com.unifiedledger.ui.shell.DARK_SUGGESTIONS_TITLE
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_DISMISS
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_MASTER_TOGGLE
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_PREFILL
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_REDUCE_FREQUENCY
import com.unifiedledger.ui.shell.DARK_SUGGESTION_ACTION_VIEW_EVIDENCE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkInsightsCurrencySummary
import com.unifiedledger.ui.shell.DarkInsightsReportData
import com.unifiedledger.ui.shell.DashboardLayout
import com.unifiedledger.ui.shell.DashboardModule
import com.unifiedledger.ui.shell.DashboardTheme
import com.unifiedledger.ui.shell.darkEvaluateLocalSuggestionsForUi
import com.unifiedledger.ui.shell.darkInsightsSuggestionItemKeys
import com.unifiedledger.ui.shell.darkInsightsSuggestionsInitiallyExpanded
import com.unifiedledger.ui.shell.darkLocalSuggestionSnapshot
import com.unifiedledger.ui.shell.darkSuggestionAccessibilityText
import com.unifiedledger.ui.shell.darkSuggestionActionLabels
import com.unifiedledger.ui.shell.darkSuggestionEmissionToPersist
import com.unifiedledger.ui.shell.darkSuggestionEvidenceTexts
import com.unifiedledger.ui.shell.darkSuggestionExplanation
import com.unifiedledger.ui.shell.darkSuggestionPrefillCandidate
import com.unifiedledger.ui.shell.dashboardThemeModules
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
}
