package com.unifiedledger.ui

import androidx.compose.runtime.mutableStateOf
import com.unifiedledger.application.RecurringBillSuggestionTarget
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionEntryKind
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.application.SuggestionRecurringItem
import com.unifiedledger.application.SuggestionRuleId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryCategoryOption
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.DarkQuickEntryDraftState
import com.unifiedledger.ui.shell.DarkShellRemaining6State
import com.unifiedledger.ui.shell.darkEntryKindForSuggestion
import com.unifiedledger.ui.shell.darkEvaluateLocalSuggestionsForUi
import com.unifiedledger.ui.shell.darkLocalSuggestionSnapshot
import com.unifiedledger.ui.shell.darkQuickEntrySubmitAction
import com.unifiedledger.ui.shell.darkQuickEntrySuggestionSeed
import com.unifiedledger.ui.shell.darkSuggestionPrefillCandidate
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * B16 suggestion prefill flow: the hint seeds only kind/expression/category on the existing quick
 * entry form, clears stale prefill state, performs zero writes before submit, and writes exactly
 * once through the existing explicit submit action.
 */
class DarkSuggestionPrefillFlowTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val food = CategoryId("cat-food")
    private val salary = CategoryId("cat-salary")
    private val options =
        DarkEntryOptions(
            currency = cny,
            accounts =
                listOf(
                    DarkEntryAccountOption(AccountId("a1"), "现金"),
                    DarkEntryAccountOption(AccountId("a2"), "银行卡"),
                ),
            expenseCategories = listOf(DarkEntryCategoryOption(food, "餐饮")),
            incomeCategories = listOf(DarkEntryCategoryOption(salary, "工资")),
            todayText = "2026-12-17",
        )

    private fun candidate(
        kind: SuggestionEntryKind = SuggestionEntryKind.EXPENSE,
        categoryId: CategoryId? = food,
        amountMinor: Long = 4_200L,
        currencyCode: String = "CNY",
    ): SuggestionPrefillCandidate =
        SuggestionPrefillCandidate(
            entryKind = kind,
            suggestedCategoryId = categoryId,
            suggestedAmountMinor = amountMinor,
            currencyCode = currencyCode,
            explanation = "周期性支出即将到期，可打开快速记一笔核对后确认。",
        )

    @Test
    fun seedMapsKindAmountAndCategoryAndGuardsInvalidInputs() {
        val expense =
            assertNotNull(
                darkQuickEntrySuggestionSeed(
                    candidate(kind = SuggestionEntryKind.EXPENSE, categoryId = food, amountMinor = 4_200L),
                    options,
                ),
            )
        assertEquals(DarkEntryKind.EXPENSE, expense.kind)
        assertEquals("42.00", expense.expression)
        assertEquals("cat-food", expense.categoryId)

        val income =
            assertNotNull(
                darkQuickEntrySuggestionSeed(
                    candidate(kind = SuggestionEntryKind.INCOME, categoryId = salary, amountMinor = 100_001L),
                    options,
                ),
            )
        assertEquals(DarkEntryKind.INCOME, income.kind)
        assertEquals("1000.01", income.expression)
        assertEquals("cat-salary", income.categoryId)

        val transfer =
            assertNotNull(
                darkQuickEntrySuggestionSeed(
                    candidate(kind = SuggestionEntryKind.TRANSFER, categoryId = food, amountMinor = 0L),
                    options,
                ),
            )
        assertEquals(DarkEntryKind.TRANSFER, transfer.kind)
        assertEquals("0.00", transfer.expression)
        assertNull(transfer.categoryId, "transfer entry drops any suggested category")

        val wrongCategory =
            assertNotNull(
                darkQuickEntrySuggestionSeed(
                    candidate(kind = SuggestionEntryKind.EXPENSE, categoryId = salary, amountMinor = 123L),
                    options,
                ),
            )
        assertEquals(DarkEntryKind.EXPENSE, wrongCategory.kind)
        assertEquals("1.23", wrongCategory.expression)
        assertNull(wrongCategory.categoryId, "a category outside the active kind is not seeded")

        val missingCategory =
            assertNotNull(
                darkQuickEntrySuggestionSeed(
                    candidate(categoryId = CategoryId("cat-unknown")),
                    options,
                ),
            )
        assertNull(missingCategory.categoryId)

        val currencyMismatch =
            assertNotNull(
                darkQuickEntrySuggestionSeed(candidate(currencyCode = "USD", amountMinor = 9_999L), options),
            )
        assertEquals(DarkEntryKind.EXPENSE, currencyMismatch.kind)
        assertEquals("", currencyMismatch.expression, "a mismatched currency never seeds an amount")
        assertEquals("cat-food", currencyMismatch.categoryId)

        assertNull(darkQuickEntrySuggestionSeed(null, options))
        assertEquals(DarkEntryKind.EXPENSE, darkEntryKindForSuggestion(SuggestionEntryKind.EXPENSE))
        assertEquals(DarkEntryKind.INCOME, darkEntryKindForSuggestion(SuggestionEntryKind.INCOME))
        assertEquals(DarkEntryKind.TRANSFER, darkEntryKindForSuggestion(SuggestionEntryKind.TRANSFER))
    }

    @Test
    fun prepareSuggestionPrefillClearsStaleOverlaysAndOtherPrefillModes() {
        val state = DarkShellRemaining6State()
        state.annotationEditTransactionId = "tx-edit"
        state.openRouteReplacement("tx-route")
        state.showLendingPositions = true
        state.prepareQuickEntry(
            originalTransactionId = "tx-old",
            counterpartyId = "cp-old",
            accountId = "acc-old",
        )
        val hint = candidate()
        state.prepareSuggestionPrefill(hint)
        assertEquals(hint, state.quickEntrySuggestionPrefill)
        assertNull(state.quickEntryPrefillOriginalTransactionId)
        assertNull(state.quickEntryPrefillCounterpartyId)
        assertNull(state.quickEntryPrefillAccountId)
        assertNull(state.annotationEditTransactionId)
        assertNull(state.routeReplacementTransactionId)
        assertFalse(state.routeReplacementActive)
        assertFalse(state.showLendingPositions)

        // A later plain quick-entry prefill (e.g. account flow) must not keep the stale hint.
        state.prepareQuickEntry(originalTransactionId = null, counterpartyId = null, accountId = "a1")
        assertNull(state.quickEntrySuggestionPrefill)
        assertEquals("a1", state.quickEntryPrefillAccountId)

        state.prepareSuggestionPrefill(hint)
        assertEquals(hint, state.quickEntrySuggestionPrefill)
        state.clearQuickEntryPrefill()
        assertNull(state.quickEntrySuggestionPrefill)
        assertNull(state.quickEntryPrefillAccountId)
    }

    @Test
    fun openingAndSeedingWritesNothingAndExplicitSubmitWritesExactlyOnce() {
        val gateway = RecordingEntryGateway(options)
        runBlocking { gateway.prewarmOptions() }
        val controller = DarkEntryController(gateway)
        assertEquals(options, controller.options)
        val hint = candidate(kind = SuggestionEntryKind.EXPENSE, amountMinor = 4_200L)
        val seed = assertNotNull(darkQuickEntrySuggestionSeed(hint, options))
        assertTrue(gateway.requests.isEmpty(), "opening the sheet performs zero writes")
        val draftState = draftStateFor(seed)
        assertEquals(DarkEntryKind.EXPENSE, draftState.kind)
        assertEquals("42.00", draftState.expression)
        assertEquals("cat-food", draftState.selectedCategoryId)
        assertEquals("a1", draftState.sourceAccountId)
        assertEquals("", draftState.note)
        assertTrue(gateway.requests.isEmpty(), "producing the prefilled draft performs zero writes")

        val message = mutableStateOf<String?>(null)
        var savedCount = 0
        runBlocking {
            val action =
                darkQuickEntrySubmitAction(
                    controller = controller,
                    scope = this,
                    draftState = draftState,
                    draft = DarkExpressionDraft(seed.expression),
                    selectedRefundCandidate = null,
                    message = message,
                    writeBusy = false,
                    kind = seed.kind,
                    onSaved = { savedCount += 1 },
                )
            assertTrue(gateway.requests.isEmpty(), "building the submit action performs zero writes")
            action()
        }
        assertEquals(1, savedCount)
        assertNull(message.value)
        assertEquals(1, gateway.requests.size, "explicit submit is the only write")
        val request = assertIs<DarkEntrySubmitRequest.Expense>(gateway.requests.single())
        assertEquals(4_200L, request.amount.minorUnits)
        assertEquals(food, request.categoryId)
        assertEquals(AccountId("a1"), request.paymentAccountId)
        assertEquals("", request.note)
    }

    @Test
    fun recurringSuggestionCandidateFromTheProductionEvaluatorSeedsOnlyTheFormAndWritesOnConfirm() {
        val now = 1_000_000_000L
        val date = RecurringBillDate(2026, 12, 17)
        val target =
            RecurringBillSuggestionTarget(
                RecurringBillOccurrenceKey(LedgerId("ledger-prefill"), RecurringBillPlanId("plan-prefill"), date),
                date,
                1,
            )
        val snapshot =
            assertNotNull(
                darkLocalSuggestionSnapshot(
                    ledgerId = LedgerId("ledger-prefill"),
                    month = YearMonth(2026, 12),
                    budgetState =
                        DarkBudgetReadState.Ready(
                            DarkBudgetProgress(
                                currency = cny,
                                netExpenseMinorUnits = 0L,
                                limitMinorUnits = 100_000L,
                                remainingMinorUnits = 100_000L,
                                overspentMinorUnits = 0L,
                            ),
                        ),
                    recurringItems =
                        listOf(
                            SuggestionRecurringItem(
                                recurringId = target.occurrenceKey.value,
                                categoryId = food,
                                expectedAmountMinor = 4_200L,
                                dueAtEpochMs = now + 1_000L,
                                active = true,
                                recurringTarget = target,
                            ),
                        ),
                ),
            )
        val evaluation =
            assertNotNull(
                darkEvaluateLocalSuggestionsForUi(
                    snapshot = snapshot,
                    storedState = SuggestionDismissState(),
                    suggestionsEnabled = true,
                    reducedFrequency = false,
                    masked = false,
                    nowEpochMs = now,
                ),
            )
        val recurring = evaluation.suggestions.single { suggestion -> suggestion.ruleId == SuggestionRuleId.RECURRING_DUE_SOON }
        val hint = assertNotNull(darkSuggestionPrefillCandidate(recurring, masked = false))
        assertEquals(target, hint.recurringTarget)
        val gateway = RecordingEntryGateway(options)
        runBlocking { gateway.prewarmOptions() }
        val controller = DarkEntryController(gateway)
        val seed = assertNotNull(darkQuickEntrySuggestionSeed(hint, options))
        assertEquals(DarkEntryKind.EXPENSE, seed.kind)
        assertEquals("42.00", seed.expression)
        assertEquals("cat-food", seed.categoryId)
        val draftState = draftStateFor(seed)
        assertTrue(gateway.requests.isEmpty(), "reaching the prefilled form performs zero writes")
        // Cancelling just drops the draft state; nothing was ever submitted.
        assertNull(draftState.selectedOriginalTransactionId)
        assertTrue(gateway.requests.isEmpty())

        val message = mutableStateOf<String?>(null)
        var savedCount = 0
        runBlocking {
            val action =
                darkQuickEntrySubmitAction(
                    controller = controller,
                    scope = this,
                    draftState = draftState,
                    draft = DarkExpressionDraft(seed.expression),
                    selectedRefundCandidate = null,
                    message = message,
                    writeBusy = false,
                    kind = seed.kind,
                    onSaved = { savedCount += 1 },
                    recurringTarget = hint.recurringTarget,
                )
            assertTrue(gateway.requests.isEmpty(), "building the submit action performs zero writes")
            action()
        }
        assertEquals(1, savedCount)
        assertEquals(1, gateway.requests.size, "only the explicit confirm writes")
        val request = assertIs<DarkEntrySubmitRequest.Expense>(gateway.requests.single())
        assertEquals(4_200L, request.amount.minorUnits)
        assertEquals(food, request.categoryId)
        assertEquals(AccountId("a1"), request.paymentAccountId)
        assertEquals(target, request.recurringTarget)
    }

    private fun draftStateFor(seed: com.unifiedledger.ui.shell.DarkQuickEntrySuggestionSeed): DarkQuickEntryDraftState =
        DarkQuickEntryDraftState(
            kindState = mutableStateOf(seed.kind),
            expressionState = mutableStateOf(seed.expression),
            noteState = mutableStateOf(""),
            selectedCategoryIdState = mutableStateOf(seed.categoryId),
            sourceAccountIdState =
                mutableStateOf(
                    options.accounts
                        .first()
                        .accountId.value,
                ),
            destinationAccountIdState = mutableStateOf(null),
            selectedOriginalTransactionIdState = mutableStateOf(null),
            selectedCounterpartyIdState = mutableStateOf(null),
            selectedInterestCategoryIdState = mutableStateOf(null),
            interestTextState = mutableStateOf(""),
            selectedTagIdsState = mutableStateOf(emptySet()),
            selectedMerchantIdState = mutableStateOf(null),
            associationExpandedState = mutableStateOf(false),
            counterpartyExpandedState = mutableStateOf(false),
            newCounterpartyNameState = mutableStateOf(""),
            refundPickerExpandedState = mutableStateOf(false),
            kindEditedState = mutableStateOf(false),
            categoryEditedState = mutableStateOf(false),
            accountEditedState = mutableStateOf(false),
            counterpartyEditedState = mutableStateOf(false),
            associationEditedState = mutableStateOf(false),
        )

    private class RecordingEntryGateway(
        private val options: DarkEntryOptions,
    ) : DarkEntryGateway {
        val requests = mutableListOf<DarkEntrySubmitRequest>()
        private var cached: DarkEntryOptions? = null

        override fun peekCachedOptions(): DarkEntryOptions? = cached

        override suspend fun prewarmOptions() {
            cached = options
        }

        override fun invalidateOptionsCache() {
            cached = null
        }

        override suspend fun loadOptions(): DarkEntryOptionsResult = DarkEntryOptionsResult.Loaded(options)

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
            requests += request
            return DarkEntrySubmitResult.Success
        }
    }
}
