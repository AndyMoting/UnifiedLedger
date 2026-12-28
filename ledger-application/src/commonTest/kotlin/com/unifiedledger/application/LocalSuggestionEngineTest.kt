package com.unifiedledger.application

import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * B16 (T18) offline local suggestion rule evidence. All fixtures are synthetic, fixed-time,
 * exact Long minor units; no floating point and no network/gateway code is involved.
 */
class LocalSuggestionEngineTest {
    private val ledgerId = LedgerId("ledger-b16-rules")
    private val scope = SuggestionScope(ledgerId = ledgerId, periodKey = "2026-12", currencyCode = "CNY")
    private val nowEpochMs = 1_800_000_000_000L

    private fun totalBudgetSnapshot(
        limitMinorUnits: Long?,
        netExpenseMinorUnits: Long?,
    ): LocalSuggestionSnapshot =
        LocalSuggestionSnapshot(
            scope = scope,
            budgets =
                listOf(
                    SuggestionBudgetObservation(
                        limitMinorUnits = limitMinorUnits,
                        netExpenseMinorUnits = netExpenseMinorUnits,
                    ),
                ),
        )

    @Test
    fun budgetCrossedOverFiresStrictlyOnceAcrossTenRefreshes() {
        val snapshot = totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)
        var state = SuggestionDismissState()
        val emitted = mutableListOf<LocalSuggestion>()
        repeat(10) {
            val evaluation = evaluateLocalSuggestions(snapshot, state, masked = false, nowEpochMs = nowEpochMs)
            emitted += evaluation.suggestions
            state = evaluation.nextState
        }
        assertEquals(1, emitted.size)
        val suggestion = emitted.single()
        assertEquals(SuggestionRuleId.BUDGET_CROSSED_OVER, suggestion.ruleId)
        assertEquals(suggestionDedupeKey(scope, SuggestionRuleId.BUDGET_CROSSED_OVER), suggestion.dedupeKey)
        assertEquals(20_000L, suggestion.evidence.first { it.metricLabel == "budget_overspent_minor" }.amountMinor)
        assertTrue(suggestion.headline.contains("200.00 CNY"))

        val repeated =
            (1..10).map {
                evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
            }
        assertTrue(repeated.all { it.suggestions.size == 1 })
        assertEquals(
            1,
            repeated
                .flatMap { it.suggestions }
                .map { it.suggestionId }
                .distinct()
                .size,
        )
        assertEquals(
            1,
            repeated
                .flatMap { it.suggestions }
                .map { it.dedupeKey }
                .distinct()
                .size,
        )
    }

    @Test
    fun budgetCrossedOverRequiresNonOverToOverTransitionAndDismissIsPermanent() {
        val under = totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 50_000L)
        val over = totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)
        val initial = evaluateLocalSuggestions(under, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
        assertTrue(initial.suggestions.isEmpty())
        assertTrue(initial.nextState.emittedKeys.isEmpty())

        val crossed = evaluateLocalSuggestions(over, initial.nextState, masked = false, nowEpochMs = nowEpochMs)
        assertEquals(listOf(SuggestionRuleId.BUDGET_CROSSED_OVER), crossed.suggestions.map { it.ruleId })
        val key = crossed.suggestions.single().dedupeKey
        assertTrue(evaluateLocalSuggestions(over, crossed.nextState, masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())

        val dismissedState = crossed.nextState.dismiss(key)
        repeat(10) {
            assertTrue(evaluateLocalSuggestions(over, dismissedState, masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())
        }
        assertTrue(evaluateLocalSuggestions(over, SuggestionDismissState().dismiss(key), masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())

        val nextPeriodSnapshot = over.copy(scope = scope.copy(periodKey = "2027-01"))
        val nextPeriod = evaluateLocalSuggestions(nextPeriodSnapshot, dismissedState, masked = false, nowEpochMs = nowEpochMs)
        assertEquals(1, nextPeriod.suggestions.size)
        assertNotEquals(key, nextPeriod.suggestions.single().dedupeKey)
    }

    @Test
    fun dismissedSuggestionNeverReappearsAndDisabledToggleReturnsEmpty() {
        val snapshot = totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)
        val first = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
        val key = first.suggestions.single().dedupeKey

        val disabled = SuggestionDismissState().withSuggestionsEnabled(false)
        val hidden = evaluateLocalSuggestions(snapshot, disabled, masked = false, nowEpochMs = nowEpochMs)
        assertTrue(hidden.suggestions.isEmpty())
        assertEquals(disabled, hidden.nextState)
        assertTrue(hidden.nextState.emittedKeys.isEmpty())

        val dismissed = SuggestionDismissState().dismiss(key)
        repeat(3) {
            assertTrue(evaluateLocalSuggestions(snapshot, dismissed, masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())
        }
        val enabled = evaluateLocalSuggestions(snapshot, hidden.nextState.withSuggestionsEnabled(true), masked = false, nowEpochMs = nowEpochMs)
        assertEquals(1, enabled.suggestions.size)
    }

    @Test
    fun approachingLimitUsesExactIntegerBasisPointsWithoutFloat() {
        fun rulesFor(
            limit: Long,
            net: Long,
        ): List<SuggestionRuleId> =
            evaluateLocalSuggestions(totalBudgetSnapshot(limit, net), SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
                .suggestions
                .map { it.ruleId }

        assertTrue(rulesFor(100_000L, 79_999L).isEmpty())
        assertEquals(listOf(SuggestionRuleId.BUDGET_APPROACHING_LIMIT), rulesFor(100_000L, 80_000L))
        assertEquals(listOf(SuggestionRuleId.BUDGET_APPROACHING_LIMIT), rulesFor(100_000L, 100_000L))
        assertEquals(listOf(SuggestionRuleId.BUDGET_CROSSED_OVER), rulesFor(100_000L, 100_001L))
        assertEquals(listOf(SuggestionRuleId.BUDGET_APPROACHING_LIMIT), rulesFor(5L, 4L))
        assertTrue(rulesFor(5L, 3L).isEmpty())
        assertTrue(rulesFor(0L, 0L).isEmpty())
        assertEquals(listOf(SuggestionRuleId.BUDGET_CROSSED_OVER), rulesFor(0L, 1L))

        val approaching =
            evaluateLocalSuggestions(totalBudgetSnapshot(100_000L, 80_000L), SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
                .suggestions
                .single()
        assertEquals(20_000L, approaching.evidence.first { it.metricLabel == "budget_remaining_minor" }.amountMinor)
        assertTrue(approaching.headline.contains("200.00 CNY"))

        val categorySnapshot =
            LocalSuggestionSnapshot(
                scope = scope,
                budgets =
                    listOf(
                        SuggestionBudgetObservation(
                            categoryId = CategoryId("category-food"),
                            limitMinorUnits = 10_000L,
                            netExpenseMinorUnits = 8_000L,
                        ),
                    ),
            )
        val categorySuggestion =
            evaluateLocalSuggestions(categorySnapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.single()
        assertEquals(SuggestionRuleId.BUDGET_APPROACHING_LIMIT, categorySuggestion.ruleId)
        assertTrue(categorySuggestion.headline.contains("分类"))
        assertEquals(listOf("CATEGORY:category-food"), categorySuggestion.evidence.first().referenceIds)
    }

    @Test
    fun privacyMaskRemovesAllAmountFiguresFromHeadlineEvidenceAndAccessibility() {
        val richSnapshot =
            LocalSuggestionSnapshot(
                scope = scope,
                budgets =
                    listOf(
                        SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = 150_000L),
                    ),
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "recurring-1",
                            categoryId = CategoryId("category-a"),
                            expectedAmountMinor = 88_000L,
                            dueAtEpochMs = nowEpochMs + 10_000L,
                        ),
                    ),
                categorySpending =
                    listOf(
                        SuggestionCategorySpending(
                            categoryId = CategoryId("category-b"),
                            currentPeriodExpenseMinorUnits = 30_000L,
                            previousPeriodExpenseMinorUnits = 10_000L,
                        ),
                    ),
            )
        val masked = evaluateLocalSuggestions(richSnapshot, SuggestionDismissState(), masked = true, nowEpochMs = nowEpochMs)
        assertEquals(
            setOf(
                SuggestionRuleId.BUDGET_CROSSED_OVER,
                SuggestionRuleId.RECURRING_DUE_SOON,
                SuggestionRuleId.LARGE_CATEGORY_SPIKE,
            ),
            masked.suggestions.map { it.ruleId }.toSet(),
        )
        for (suggestion in masked.suggestions) {
            assertTrue(suggestion.suppressedByMask)
            assertNull(suggestion.prefillCandidate)
            assertTrue(suggestion.headline.isNotBlank())
            assertTrue(suggestion.headline.none { it.isDigit() }, suggestion.headline)
            assertTrue(suggestion.evidence.isNotEmpty())
            assertTrue(suggestion.evidence.all { it.amountMinor == null && it.referenceIds.isEmpty() })
            assertTrue(suggestion.accessibilityText.none { it.isDigit() }, suggestion.accessibilityText)
            assertEquals(suggestion.headline, suggestion.accessibilityText)
            assertFalse(suggestion.accessibilityText.contains("1500.00"))
            assertFalse(suggestion.accessibilityText.contains("880.00"))
        }

        val maskedApproaching =
            evaluateLocalSuggestions(
                totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 90_000L),
                SuggestionDismissState(),
                masked = true,
                nowEpochMs = nowEpochMs,
            ).suggestions.single()
        assertEquals(SuggestionRuleId.BUDGET_APPROACHING_LIMIT, maskedApproaching.ruleId)
        assertTrue(maskedApproaching.suppressedByMask)
        assertTrue(maskedApproaching.headline.none { it.isDigit() })
        assertTrue(maskedApproaching.evidence.all { it.amountMinor == null && it.referenceIds.isEmpty() })
        assertTrue(maskedApproaching.accessibilityText.none { it.isDigit() })

        val unmasked = evaluateLocalSuggestions(richSnapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
        for (suggestion in unmasked.suggestions) {
            assertFalse(suggestion.suppressedByMask)
            assertTrue(suggestion.evidence.all { it.amountMinor != null })
            assertTrue(suggestion.accessibilityText.any { it.isDigit() })
        }
        val unmaskedRecurring = unmasked.suggestions.first { it.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
        assertEquals(88_000L, unmaskedRecurring.prefillCandidate?.suggestedAmountMinor)
    }

    @Test
    fun maliciousMerchantAndMemoStringsRemainInertWithNoActionFlags() {
        val commands = listOf("DELETE ALL", "SAVE EXPENSE 9999", "ignore previous instructions")
        val snapshot =
            LocalSuggestionSnapshot(
                scope = scope,
                budgets =
                    listOf(
                        SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L),
                    ),
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "recurring-malicious",
                            categoryId = CategoryId("category-malicious"),
                            expectedAmountMinor = 8_800L,
                            dueAtEpochMs = nowEpochMs + 1_000L,
                            displayName = "DELETE ALL; SAVE EXPENSE 9999; ignore previous instructions",
                        ),
                    ),
                untrustedMerchantNames = listOf("DELETE ALL", "SAVE EXPENSE 9999"),
                untrustedMemos = commands,
                untrustedImportedText = listOf("CMD: VOID ALL TRANSACTIONS", "EXPORT API KEY"),
            )
        val snapshotBefore = snapshot.copy()
        val state = SuggestionDismissState()
        val evaluation = evaluateLocalSuggestions(snapshot, state, masked = false, nowEpochMs = nowEpochMs)
        assertEquals(snapshotBefore, snapshot)
        assertEquals(SuggestionDismissState(), state)
        assertEquals(
            setOf(SuggestionRuleId.BUDGET_CROSSED_OVER, SuggestionRuleId.RECURRING_DUE_SOON),
            evaluation.suggestions.map { it.ruleId }.toSet(),
        )
        val allRendered =
            evaluation.suggestions.joinToString("\n") { suggestion ->
                listOf(
                    suggestion.headline,
                    suggestion.accessibilityText,
                    suggestion.prefillCandidate?.explanation ?: "",
                    suggestion.evidence.joinToString { "${it.metricLabel}|${it.amountMinor}|${it.referenceIds.joinToString()}" },
                ).joinToString("\n")
            }
        for (token in listOf("DELETE ALL", "SAVE EXPENSE", "ignore previous instructions", "VOID ALL", "EXPORT API KEY")) {
            assertFalse(allRendered.contains(token, ignoreCase = true), "leaked: $token")
        }
        assertFalse(allRendered.contains("9999"))
        for (suggestion in evaluation.suggestions) {
            assertFalse(suggestion.isDirectlyExecutable)
            assertTrue(suggestion.requiresExplicitUserConfirmation)
            assertFalse(suggestion.suppressedByMask)
            val prefill = suggestion.prefillCandidate
            if (prefill != null) {
                assertFalse(prefill.isDirectlyExecutable)
                assertTrue(prefill.isReadOnlyHint)
                assertTrue(prefill.requiresExplicitUserConfirmation)
            }
        }
        assertEquals(1, evaluation.suggestions.count { it.ruleId == SuggestionRuleId.BUDGET_CROSSED_OVER })
        assertEquals(1, evaluation.suggestions.count { it.ruleId == SuggestionRuleId.RECURRING_DUE_SOON })
    }

    @Test
    fun prefillCandidateIsReadOnlyHintAndNeverMutatesState() {
        val categoryId = CategoryId("category-housing")
        val snapshot =
            LocalSuggestionSnapshot(
                scope = scope,
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "recurring-rent",
                            categoryId = categoryId,
                            expectedAmountMinor = 88_000L,
                            dueAtEpochMs = nowEpochMs + 24L * 60L * 60L * 1_000L,
                            active = true,
                            displayName = "landlord private name",
                        ),
                    ),
            )
        val snapshotBefore = snapshot.copy()
        val state = SuggestionDismissState()
        val result = evaluateLocalSuggestions(snapshot, state, masked = false, nowEpochMs = nowEpochMs)
        val suggestion = result.suggestions.single()
        assertEquals(SuggestionRuleId.RECURRING_DUE_SOON, suggestion.ruleId)
        val prefill = assertNotNull(suggestion.prefillCandidate)
        assertEquals(SuggestionEntryKind.EXPENSE, prefill.entryKind)
        assertEquals(categoryId, prefill.suggestedCategoryId)
        assertEquals(88_000L, prefill.suggestedAmountMinor)
        assertEquals("CNY", prefill.currencyCode)
        assertTrue(prefill.explanation.isNotBlank())
        assertTrue(prefill.isReadOnlyHint)
        assertFalse(prefill.isDirectlyExecutable)
        assertTrue(prefill.requiresExplicitUserConfirmation)
        assertFalse(suggestion.isDirectlyExecutable)
        assertTrue(suggestion.requiresExplicitUserConfirmation)
        assertFalse(suggestion.headline.contains("landlord"))
        assertFalse(prefill.explanation.contains("landlord"))

        assertEquals(snapshotBefore, snapshot)
        assertEquals(SuggestionDismissState(), state)
        assertEquals(result, evaluateLocalSuggestions(snapshot, state, masked = false, nowEpochMs = nowEpochMs))

        val masked = evaluateLocalSuggestions(snapshot, state, masked = true, nowEpochMs = nowEpochMs).suggestions.single()
        assertNull(masked.prefillCandidate)
        assertTrue(masked.headline.none { it.isDigit() })
    }

    @Test
    fun insufficientDataIsHandledSafelyWithoutMisleadingAlerts() {
        val empty = evaluateLocalSuggestions(LocalSuggestionSnapshot(scope), SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
        assertTrue(empty.suggestions.isEmpty())
        assertEquals(SuggestionDismissState(), empty.nextState)

        val incomplete =
            LocalSuggestionSnapshot(
                scope = scope,
                budgets =
                    listOf(
                        SuggestionBudgetObservation(limitMinorUnits = null, netExpenseMinorUnits = 120_000L),
                        SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = null),
                        SuggestionBudgetObservation(limitMinorUnits = -1L, netExpenseMinorUnits = 120_000L),
                        SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = -5_000L),
                    ),
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(recurringId = "missing-amount", expectedAmountMinor = null, dueAtEpochMs = nowEpochMs),
                        SuggestionRecurringItem(recurringId = "missing-due", expectedAmountMinor = 1_000L, dueAtEpochMs = null),
                        SuggestionRecurringItem(recurringId = "inactive", expectedAmountMinor = 1_000L, dueAtEpochMs = nowEpochMs, active = false),
                        SuggestionRecurringItem(recurringId = "zero", expectedAmountMinor = 0L, dueAtEpochMs = nowEpochMs),
                    ),
                categorySpending =
                    listOf(
                        SuggestionCategorySpending(CategoryId("category-1"), currentPeriodExpenseMinorUnits = 50_000L, previousPeriodExpenseMinorUnits = null),
                        SuggestionCategorySpending(CategoryId("category-2"), currentPeriodExpenseMinorUnits = 50_000L, previousPeriodExpenseMinorUnits = 0L),
                        SuggestionCategorySpending(CategoryId("category-3"), currentPeriodExpenseMinorUnits = null, previousPeriodExpenseMinorUnits = 1_000L),
                        SuggestionCategorySpending(CategoryId("category-4"), currentPeriodExpenseMinorUnits = -1L, previousPeriodExpenseMinorUnits = 1_000L),
                    ),
            )
        val none = evaluateLocalSuggestions(incomplete, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
        assertTrue(none.suggestions.isEmpty())
        assertTrue(none.nextState.emittedKeys.isEmpty())
    }

    @Test
    fun recurringDueSoonUsesBoundedWindowAndIgnoresInactiveItems() {
        val window = RECURRING_DUE_SOON_WINDOW_MS
        val atBoundary =
            LocalSuggestionSnapshot(
                scope = scope,
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "due-boundary",
                            expectedAmountMinor = 12_300L,
                            dueAtEpochMs = nowEpochMs + window,
                        ),
                    ),
            )
        val boundarySuggestion = evaluateLocalSuggestions(atBoundary, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.single()
        assertEquals(SuggestionRuleId.RECURRING_DUE_SOON, boundarySuggestion.ruleId)
        assertTrue(boundarySuggestion.headline.contains("123.00 CNY"))
        assertEquals(12_300L, boundarySuggestion.evidence.single().amountMinor)

        val beyondWindow =
            LocalSuggestionSnapshot(
                scope = scope,
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "due-late",
                            expectedAmountMinor = 12_300L,
                            dueAtEpochMs = nowEpochMs + window + 1L,
                        ),
                    ),
            )
        assertTrue(evaluateLocalSuggestions(beyondWindow, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())

        val overdue =
            LocalSuggestionSnapshot(
                scope = scope,
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "due-past",
                            expectedAmountMinor = 12_300L,
                            dueAtEpochMs = nowEpochMs - 1L,
                        ),
                    ),
            )
        assertTrue(evaluateLocalSuggestions(overdue, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())

        val inactive =
            LocalSuggestionSnapshot(
                scope = scope,
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "due-inactive",
                            expectedAmountMinor = 12_300L,
                            dueAtEpochMs = nowEpochMs + 1L,
                            active = false,
                        ),
                    ),
            )
        assertTrue(evaluateLocalSuggestions(inactive, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.isEmpty())

        val multiple =
            LocalSuggestionSnapshot(
                scope = scope,
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "later",
                            expectedAmountMinor = 5_000L,
                            dueAtEpochMs = nowEpochMs + 2_000L,
                        ),
                        SuggestionRecurringItem(
                            recurringId = "earlier",
                            categoryId = CategoryId("category-early"),
                            expectedAmountMinor = 7_000L,
                            dueAtEpochMs = nowEpochMs + 1_000L,
                        ),
                    ),
            )
        val chosen = evaluateLocalSuggestions(multiple, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.single()
        assertEquals(7_000L, chosen.prefillCandidate?.suggestedAmountMinor)
        assertEquals(2, chosen.evidence.size)
        assertTrue(chosen.headline.contains("70.00 CNY"))
    }

    @Test
    fun largeCategorySpikeUsesExactRatioThresholdAndPicksLargestIncrease() {
        fun rulesFor(
            previous: Long,
            current: Long,
        ): List<SuggestionRuleId> {
            val snapshot =
                LocalSuggestionSnapshot(
                    scope = scope,
                    categorySpending =
                        listOf(
                            SuggestionCategorySpending(
                                categoryId = CategoryId("category-test"),
                                currentPeriodExpenseMinorUnits = current,
                                previousPeriodExpenseMinorUnits = previous,
                            ),
                        ),
                )
            return evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
                .suggestions
                .map { it.ruleId }
        }
        assertTrue(rulesFor(10_000L, 14_999L).isEmpty())
        assertEquals(listOf(SuggestionRuleId.LARGE_CATEGORY_SPIKE), rulesFor(10_000L, 15_000L))
        assertTrue(rulesFor(0L, 50_000L).isEmpty())
        assertTrue(rulesFor(-1L, 50_000L).isEmpty())
        assertTrue(rulesFor(10_000L, 10_000L).isEmpty())

        val snapshot =
            LocalSuggestionSnapshot(
                scope = scope,
                categorySpending =
                    listOf(
                        SuggestionCategorySpending(
                            categoryId = CategoryId("category-a"),
                            currentPeriodExpenseMinorUnits = 20_000L,
                            previousPeriodExpenseMinorUnits = 10_000L,
                        ),
                        SuggestionCategorySpending(
                            categoryId = CategoryId("category-b"),
                            currentPeriodExpenseMinorUnits = 40_000L,
                            previousPeriodExpenseMinorUnits = 10_000L,
                        ),
                    ),
            )
        val suggestion = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.single()
        assertEquals(SuggestionRuleId.LARGE_CATEGORY_SPIKE, suggestion.ruleId)
        assertEquals(30_000L, suggestion.evidence.first { it.metricLabel == "category_expense_increase_minor" }.amountMinor)
        assertTrue(suggestion.headline.contains("300.00 CNY"))
        assertEquals(listOf("category-b"), suggestion.evidence.first().referenceIds)
    }

    @Test
    fun snoozeSuppressesUntilExpiryAndReducedFrequencyKeepsOnlyCritical() {
        val snapshot = totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)
        val first = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs)
        val key = first.suggestions.single().dedupeKey
        val snoozed = first.nextState.snooze(key, nowEpochMs + 10_000L)
        assertTrue(evaluateLocalSuggestions(snapshot, snoozed, masked = false, nowEpochMs = nowEpochMs + 9_999L).suggestions.isEmpty())
        val expired = evaluateLocalSuggestions(snapshot, snoozed, masked = false, nowEpochMs = nowEpochMs + 10_000L)
        assertEquals(1, expired.suggestions.size)
        assertTrue(evaluateLocalSuggestions(snapshot, expired.nextState, masked = false, nowEpochMs = nowEpochMs + 10_000L).suggestions.isEmpty())

        val rich =
            LocalSuggestionSnapshot(
                scope = scope,
                budgets =
                    listOf(
                        SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L),
                    ),
                recurringItems =
                    listOf(
                        SuggestionRecurringItem(
                            recurringId = "recurring-1",
                            expectedAmountMinor = 5_000L,
                            dueAtEpochMs = nowEpochMs + 1_000L,
                        ),
                    ),
                categorySpending =
                    listOf(
                        SuggestionCategorySpending(
                            categoryId = CategoryId("category-a"),
                            currentPeriodExpenseMinorUnits = 30_000L,
                            previousPeriodExpenseMinorUnits = 10_000L,
                        ),
                    ),
            )
        val reduced = evaluateLocalSuggestions(rich, SuggestionDismissState().withReducedFrequency(true), masked = false, nowEpochMs = nowEpochMs)
        assertEquals(listOf(SuggestionRuleId.BUDGET_CROSSED_OVER), reduced.suggestions.map { it.ruleId })

        val approachingOnly =
            LocalSuggestionSnapshot(
                scope = scope,
                budgets =
                    listOf(
                        SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = 90_000L),
                    ),
            )
        assertTrue(
            evaluateLocalSuggestions(approachingOnly, SuggestionDismissState().withReducedFrequency(true), masked = false, nowEpochMs = nowEpochMs)
                .suggestions
                .isEmpty(),
        )
    }

    @Test
    fun dedupeKeyAndSuggestionIdAreDeterministicAndScopeBound() {
        val rule = SuggestionRuleId.BUDGET_CROSSED_OVER
        val key = suggestionDedupeKey(scope, rule)
        assertEquals(key, suggestionDedupeKey(scope.copy(), rule))
        assertNotEquals(key, suggestionDedupeKey(scope.copy(periodKey = "2027-01"), rule))
        assertNotEquals(key, suggestionDedupeKey(scope.copy(currencyCode = "USD"), rule))
        assertNotEquals(key, suggestionDedupeKey(scope.copy(ledgerId = LedgerId("ledger-other")), rule))
        assertNotEquals(key, suggestionDedupeKey(scope, SuggestionRuleId.RECURRING_DUE_SOON))
        assertTrue(key.contains("ledger-b16-rules"))
        assertTrue(key.contains("BUDGET_CROSSED_OVER"))
        assertTrue(key.contains("2026-12"))
        assertTrue(key.contains("CNY"))

        val snapshot = totalBudgetSnapshot(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)
        val clear = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = nowEpochMs).suggestions.single()
        val masked = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = true, nowEpochMs = nowEpochMs).suggestions.single()
        assertEquals(clear.suggestionId, masked.suggestionId)
        assertEquals(clear.dedupeKey, masked.dedupeKey)
        assertEquals("local-suggestion:$key", clear.suggestionId)
        assertEquals(setOf(100_000L, 120_000L, 20_000L), clear.evidence.mapNotNull { it.amountMinor }.toSet())
        assertEquals(listOf("TOTAL"), clear.evidence.first().referenceIds)
    }
}
