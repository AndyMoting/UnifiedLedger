package com.unifiedledger.ui

import androidx.compose.runtime.mutableStateOf
import com.unifiedledger.application.EntryExpressionCode
import com.unifiedledger.application.EntryExpressionEvaluator
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.Money
import com.unifiedledger.ui.shell.DARK_QUICK_ENTRY_PREFILL_ACCOUNT_UNAVAILABLE_NOTICE
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryAmountPreview
import com.unifiedledger.ui.shell.DarkEntryCategoryOption
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.DarkExpressionKey
import com.unifiedledger.ui.shell.DarkQuickEntryDraftState
import com.unifiedledger.ui.shell.capDarkEntryNote
import com.unifiedledger.ui.shell.darkCodePointCount
import com.unifiedledger.ui.shell.darkEntryKindSupportsOriginalAmount
import com.unifiedledger.ui.shell.darkExpressionErrorMessage
import com.unifiedledger.ui.shell.darkQuickEntryHasUnsavedInput
import com.unifiedledger.ui.shell.darkQuickEntryInitialKind
import com.unifiedledger.ui.shell.darkQuickEntryInitialSourceAccountId
import com.unifiedledger.ui.shell.darkQuickEntryPrefillAccountUnavailable
import com.unifiedledger.ui.shell.darkQuickEntryRevalidateSelection
import com.unifiedledger.ui.shell.darkQuickEntrySelectKindAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkQuickEntryTest {
    private val cny = CurrencyUnit("CNY", 2)

    private val options =
        DarkEntryOptions(
            currency = cny,
            accounts =
                listOf(
                    DarkEntryAccountOption(AccountId("a1"), "现金"),
                    DarkEntryAccountOption(AccountId("a2"), "银行卡"),
                ),
            expenseCategories = listOf(DarkEntryCategoryOption(CategoryId("c1"), "餐饮")),
            incomeCategories = listOf(DarkEntryCategoryOption(CategoryId("c2"), "工资")),
            todayText = "2026-12-17",
        )

    private fun pressAll(vararg keys: DarkExpressionKey): DarkExpressionDraft = keys.fold(DarkExpressionDraft()) { draft, key -> draft.press(key) }

    private fun draftState(
        kind: DarkEntryKind,
        sourceAccountId: String? = null,
        destinationAccountId: String? = null,
        selectedCategoryId: String? = null,
    ): DarkQuickEntryDraftState =
        DarkQuickEntryDraftState(
            kindState = mutableStateOf(kind),
            expressionState = mutableStateOf(""),
            noteState = mutableStateOf(""),
            selectedCategoryIdState = mutableStateOf(selectedCategoryId),
            sourceAccountIdState = mutableStateOf(sourceAccountId),
            destinationAccountIdState = mutableStateOf(destinationAccountId),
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

    private class FakeDarkEntryGateway(
        private var currentOptions: DarkEntryOptions,
    ) : DarkEntryGateway {
        val requests = mutableListOf<DarkEntrySubmitRequest>()
        var submitResult: DarkEntrySubmitResult = DarkEntrySubmitResult.Success
        var gate: CompletableDeferred<Unit>? = null
        var loadGate: CompletableDeferred<Unit>? = null
        var optionsResultOverride: DarkEntryOptionsResult? = null
        private var cached: DarkEntryOptions? = null

        override fun peekCachedOptions(): DarkEntryOptions? = cached

        override suspend fun prewarmOptions() {
            val loaded = loadOptions()
            if (loaded is DarkEntryOptionsResult.Loaded) {
                cached = loaded.options
            }
        }

        override fun invalidateOptionsCache() {
            cached = null
        }

        fun updateOptions(next: DarkEntryOptions) {
            currentOptions = next
        }

        override suspend fun loadOptions(): DarkEntryOptionsResult {
            loadGate?.await()
            val result = optionsResultOverride ?: DarkEntryOptionsResult.Loaded(currentOptions)
            if (result is DarkEntryOptionsResult.Loaded) {
                cached = result.options
            }
            return result
        }

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
            requests += request
            gate?.await()
            if (submitResult == DarkEntrySubmitResult.Success) {
                invalidateOptionsCache()
            }
            return submitResult
        }
    }

    @Test
    fun warmCachedOptionsRenderImmediatelyOnFrameZeroAndSilentRefreshUpdatesWithoutFlashing() =
        runBlocking {
            val gateway = FakeDarkEntryGateway(options)
            assertNull(gateway.peekCachedOptions())
            gateway.prewarmOptions()
            assertEquals(options, gateway.peekCachedOptions())

            // Frame 0: controller starts warm with options != null and loading == false.
            val controller = DarkEntryController(gateway)
            assertEquals(options, controller.options)
            assertFalse(controller.loading)

            // Silent background refresh updates options without setting loading = true or blanking UI.
            val refreshed =
                options.copy(
                    expenseCategories =
                        options.expenseCategories + DarkEntryCategoryOption(CategoryId("c3"), "交通"),
                )
            gateway.updateOptions(refreshed)
            val gate = CompletableDeferred<Unit>()
            gateway.loadGate = gate
            val refreshJob = async { controller.load() }
            yield()
            assertFalse(controller.loading, "warm refresh must not flash loading state")
            assertEquals(options, controller.options, "warm options must remain visible during refresh")
            gate.complete(Unit)
            assertIs<DarkEntryOptionsResult.Loaded>(refreshJob.await())
            assertEquals(refreshed, controller.options)
            assertFalse(controller.loading)

            // Transient refresh failure must not blank already-rendered warm options.
            gateway.loadGate = null
            gateway.optionsResultOverride = DarkEntryOptionsResult.Unavailable("暂时读不到")
            assertIs<DarkEntryOptionsResult.Unavailable>(controller.load())
            assertEquals(refreshed, controller.options)
            assertNull(controller.loadError)
        }

    @Test
    fun entryOptionsCacheInvalidatesOnExplicitInvalidationAndWriteSuccess() =
        runBlocking {
            val gateway = FakeDarkEntryGateway(options)
            gateway.prewarmOptions()
            assertNotNull(gateway.peekCachedOptions())

            // Explicit invalidation (e.g. dataVersion / catalog change / restore).
            gateway.invalidateOptionsCache()
            assertNull(gateway.peekCachedOptions())

            // Re-prewarm, then verify a successful write invalidates the cache.
            gateway.prewarmOptions()
            assertNotNull(gateway.peekCachedOptions())
            val controller = DarkEntryController(gateway)
            val outcome =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = pressAll(DarkExpressionKey.FIVE),
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a1"),
                    note = "咖啡",
                )
            assertEquals(DarkEntrySubmitOutcome.Success, outcome)
            assertNull(gateway.peekCachedOptions())
        }

    @Test
    fun expressionDraftEnforcesInputRules() {
        val decimal =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.DECIMAL,
                DarkExpressionKey.TWO,
                DarkExpressionKey.DECIMAL,
                DarkExpressionKey.THREE,
                DarkExpressionKey.FOUR,
                DarkExpressionKey.FIVE,
            )
        assertEquals("1.23", decimal.expression)

        val consecutive =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.TWO,
                DarkExpressionKey.PLUS,
                DarkExpressionKey.MINUS,
                DarkExpressionKey.MULTIPLY,
                DarkExpressionKey.THREE,
            )
        assertEquals("12×3", consecutive.expression)

        assertEquals(
            "5",
            pressAll(DarkExpressionKey.ZERO, DarkExpressionKey.ZERO, DarkExpressionKey.FIVE).expression,
        )
        assertEquals("0.", pressAll(DarkExpressionKey.ZERO, DarkExpressionKey.DECIMAL).expression)
        assertEquals("1+", pressAll(DarkExpressionKey.ONE, DarkExpressionKey.DECIMAL, DarkExpressionKey.PLUS).expression)
        assertEquals("", DarkExpressionDraft().press(DarkExpressionKey.PLUS).expression)
        assertEquals("12", pressAll(DarkExpressionKey.ONE, DarkExpressionKey.TWO, DarkExpressionKey.PLUS).deleteLast().expression)
        assertEquals("", pressAll(DarkExpressionKey.ONE, DarkExpressionKey.TWO).clear().expression)
        assertEquals("1−", pressAll(DarkExpressionKey.ONE, DarkExpressionKey.MINUS).displayExpression)
    }

    @Test
    fun evaluatorComputesExactMinorUnits() {
        val pointOnePlusPointTwo =
            pressAll(
                DarkExpressionKey.ZERO,
                DarkExpressionKey.DECIMAL,
                DarkExpressionKey.ONE,
                DarkExpressionKey.PLUS,
                DarkExpressionKey.ZERO,
                DarkExpressionKey.DECIMAL,
                DarkExpressionKey.TWO,
            )
        val sum =
            assertIs<EntryExpressionEvaluator.Result.Valid>(
                pointOnePlusPointTwo.evaluate(cny),
            )
        assertEquals(30L, sum.minorUnits)
        val money = Money.ofMinor(sum.minorUnits, cny)
        assertEquals(30L, money.minorUnits)
        assertEquals(cny, money.currency)

        val product =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.TWO,
                DarkExpressionKey.DECIMAL,
                DarkExpressionKey.THREE,
                DarkExpressionKey.FOUR,
                DarkExpressionKey.MULTIPLY,
                DarkExpressionKey.THREE,
            )
        val productResult = assertIs<EntryExpressionEvaluator.Result.Valid>(product.evaluate(cny))
        assertEquals(3702L, productResult.minorUnits)

        val quotient =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.ZERO,
                DarkExpressionKey.DIVIDE,
                DarkExpressionKey.FOUR,
            )
        val quotientResult = assertIs<EntryExpressionEvaluator.Result.Valid>(quotient.evaluate(cny))
        assertEquals(250L, quotientResult.minorUnits)
    }

    @Test
    fun invalidExpressionsGetTypedRejectionsAndFriendlyMessages() {
        val divideByZero =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.ZERO,
                DarkExpressionKey.DIVIDE,
                DarkExpressionKey.ZERO,
            )
        val divideByZeroResult = assertIs<EntryExpressionEvaluator.Result.Invalid>(divideByZero.evaluate(cny))
        assertEquals(EntryExpressionCode.DivideByZero, divideByZeroResult.code)
        assertTrue(darkExpressionErrorMessage(divideByZeroResult.code).contains("0"))

        val nonPrecision =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.DIVIDE,
                DarkExpressionKey.THREE,
            )
        val nonPrecisionResult = assertIs<EntryExpressionEvaluator.Result.Invalid>(nonPrecision.evaluate(cny))
        assertEquals(EntryExpressionCode.NonCurrencyPrecision, nonPrecisionResult.code)
        assertTrue(darkExpressionErrorMessage(nonPrecisionResult.code).isNotBlank())

        val negative =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.MINUS,
                DarkExpressionKey.TWO,
            )
        val negativeResult = assertIs<EntryExpressionEvaluator.Result.Invalid>(negative.evaluate(cny))
        assertEquals(EntryExpressionCode.NegativeResult, negativeResult.code)

        val incomplete =
            pressAll(
                DarkExpressionKey.ONE,
                DarkExpressionKey.TWO,
                DarkExpressionKey.PLUS,
            )
        val incompleteResult = assertIs<EntryExpressionEvaluator.Result.Invalid>(incomplete.evaluate(cny))
        assertEquals(EntryExpressionCode.Invalid, incompleteResult.code)
        assertTrue(darkExpressionErrorMessage(incompleteResult.code).isNotBlank())
    }

    @Test
    fun controllerLoadsOptionsAndSubmitsExpenseIncomeAndTransfer() =
        runBlocking {
            val gateway = FakeDarkEntryGateway(options)
            val controller = DarkEntryController(gateway)
            assertIs<DarkEntryOptionsResult.Loaded>(controller.load())
            assertEquals(options, controller.options)

            val expenseDraft =
                pressAll(
                    DarkExpressionKey.ONE,
                    DarkExpressionKey.TWO,
                    DarkExpressionKey.DECIMAL,
                    DarkExpressionKey.THREE,
                    DarkExpressionKey.FOUR,
                )
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = expenseDraft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a1"),
                    note = "午饭",
                ),
            )
            val expense = assertIs<DarkEntrySubmitRequest.Expense>(gateway.requests[0])
            assertEquals(1234L, expense.amount.minorUnits)
            assertEquals(CategoryId("c1"), expense.categoryId)
            assertEquals(AccountId("a1"), expense.paymentAccountId)
            assertEquals("午饭", expense.note)

            val incomeDraft = pressAll(DarkExpressionKey.FIVE)
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.INCOME,
                    draft = incomeDraft,
                    categoryId = CategoryId("c2"),
                    accountId = AccountId("a2"),
                    note = "工资",
                ),
            )
            val income = assertIs<DarkEntrySubmitRequest.Income>(gateway.requests[1])
            assertEquals(500L, income.amount.minorUnits)
            assertEquals(CategoryId("c2"), income.categoryId)
            assertEquals(AccountId("a2"), income.receivingAccountId)

            val transferDraft =
                pressAll(
                    DarkExpressionKey.ONE,
                    DarkExpressionKey.ZERO,
                    DarkExpressionKey.ZERO,
                )
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = transferDraft,
                    categoryId = null,
                    accountId = AccountId("a1"),
                    destinationAccountId = AccountId("a2"),
                    note = "还钱",
                ),
            )
            val transfer = assertIs<DarkEntrySubmitRequest.Transfer>(gateway.requests[2])
            assertEquals(10000L, transfer.amount.minorUnits)
            assertEquals(AccountId("a1"), transfer.sourceAccountId)
            assertEquals(AccountId("a2"), transfer.destinationAccountId)
            assertEquals("还钱", transfer.note)
            assertEquals(3, gateway.requests.size)
        }

    @Test
    fun controllerRejectsInvalidExpressionAndSameAccountTransferWithoutCallingGateway() =
        runBlocking {
            val gateway = FakeDarkEntryGateway(options)
            val controller = DarkEntryController(gateway)
            controller.load()

            val invalidResult =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft =
                        pressAll(
                            DarkExpressionKey.ONE,
                            DarkExpressionKey.DIVIDE,
                            DarkExpressionKey.ZERO,
                        ),
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a1"),
                )
            val rejectedInvalid = assertIs<DarkEntrySubmitOutcome.Rejected>(invalidResult)
            assertTrue(rejectedInvalid.message.contains("0"))

            val sameAccount =
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = pressAll(DarkExpressionKey.FIVE),
                    categoryId = null,
                    accountId = AccountId("a1"),
                    destinationAccountId = AccountId("a1"),
                )
            val rejectedSame = assertIs<DarkEntrySubmitOutcome.Rejected>(sameAccount)
            assertTrue(rejectedSame.message.contains("不能是同一个"))
            assertEquals(0, gateway.requests.size)
        }

    @Test
    fun previewDelegatesToEvaluatorAndShowsFriendlyInvalidMessage() =
        runBlocking {
            val controller = DarkEntryController(FakeDarkEntryGateway(options))
            controller.load()

            val valid =
                controller.preview(
                    pressAll(
                        DarkExpressionKey.ZERO,
                        DarkExpressionKey.DECIMAL,
                        DarkExpressionKey.ONE,
                        DarkExpressionKey.PLUS,
                        DarkExpressionKey.ZERO,
                        DarkExpressionKey.DECIMAL,
                        DarkExpressionKey.TWO,
                    ),
                )
            val validPreview = assertIs<DarkEntryAmountPreview.Valid>(valid)
            assertEquals(30L, validPreview.money.minorUnits)

            val invalid =
                controller.preview(
                    pressAll(
                        DarkExpressionKey.ONE,
                        DarkExpressionKey.DIVIDE,
                        DarkExpressionKey.THREE,
                    ),
                )
            val invalidPreview = assertIs<DarkEntryAmountPreview.Invalid>(invalid)
            assertTrue(invalidPreview.message.isNotBlank())
            assertEquals(DarkEntryAmountPreview.Empty, controller.preview(DarkExpressionDraft()))
        }

    @Test
    fun controllerLocksWhileSubmittingAndNeverRetriesUnknownCommit() =
        runBlocking {
            val gateway = FakeDarkEntryGateway(options)
            val gate = CompletableDeferred<Unit>()
            gateway.gate = gate
            gateway.submitResult = DarkEntrySubmitResult.UnknownCommit("提交结果未确认，请到账本里核对")
            val controller = DarkEntryController(gateway)
            controller.load()

            val draft = pressAll(DarkExpressionKey.ONE, DarkExpressionKey.ZERO)
            val first =
                async {
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = draft,
                        categoryId = CategoryId("c1"),
                        accountId = AccountId("a1"),
                    )
                }
            while (gateway.requests.isEmpty()) yield()
            assertTrue(controller.submitting)

            val busy =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a1"),
                )
            assertEquals(DarkEntrySubmitOutcome.Busy, busy)
            assertEquals(1, gateway.requests.size)

            gate.complete(Unit)
            val unknown = assertIs<DarkEntrySubmitOutcome.UnknownCommit>(first.await())
            assertEquals("提交结果未确认，请到账本里核对", unknown.message)
            assertEquals("提交结果未确认，请到账本里核对", controller.unknownCommitMessage)

            val afterUnknown =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a1"),
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(afterUnknown)
            assertEquals(1, gateway.requests.size)
        }

    @Test
    fun initialKindSupportsBothParameterNamesWithoutBreakingDefaults() {
        assertEquals(DarkEntryKind.INCOME, darkQuickEntryInitialKind(initialType = DarkEntryKind.INCOME))
        assertEquals(DarkEntryKind.TRANSFER, darkQuickEntryInitialKind(initialKind = DarkEntryKind.TRANSFER))
        assertEquals(DarkEntryKind.EXPENSE, darkQuickEntryInitialKind())
    }

    @Test
    fun noteInputIsCappedAtTwoHundredCharacters() {
        val capped = capDarkEntryNote("a".repeat(250))
        assertEquals(200, capped.length)
        assertEquals("短备注", capDarkEntryNote("短备注"))
        val emoji = "\uD83D\uDE00"
        val emoji200 = emoji.repeat(200)
        assertEquals(400, emoji200.length)
        assertEquals(emoji200, capDarkEntryNote(emoji200))
        assertEquals(200, darkCodePointCount(capDarkEntryNote(emoji200)))
        val emojiCapped = capDarkEntryNote(emoji.repeat(201))
        assertEquals(emoji200, emojiCapped)
        assertEquals(200, darkCodePointCount(emojiCapped))
        assertEquals(400, emojiCapped.length)
        assertFalse(emojiCapped.last().isHighSurrogate())
    }

    @Test
    fun revalidationResetsCategoryAndAccountsForTheNewKind() {
        val fromExpense =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = DarkEntryKind.INCOME,
                selectedCategoryId = "c1",
                sourceAccountId = "a2",
                destinationAccountId = "a1",
            )
        assertEquals("c2", fromExpense.categoryId)
        assertEquals("a2", fromExpense.sourceAccountId)
        assertEquals("a1", fromExpense.destinationAccountId)

        val sameKind =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = DarkEntryKind.EXPENSE,
                selectedCategoryId = "c1",
                sourceAccountId = "a1",
                destinationAccountId = "a2",
            )
        assertEquals("c1", sameKind.categoryId)

        val transfer =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = DarkEntryKind.TRANSFER,
                selectedCategoryId = "c1",
                sourceAccountId = "missing",
                destinationAccountId = "a1",
            )
        assertEquals(null, transfer.categoryId)
        assertEquals("a1", transfer.sourceAccountId)
        assertEquals("a1", transfer.destinationAccountId)
    }

    @Test
    fun manualKindCategoryAndAccountEditsCountAsUnsavedInput() {
        assertTrue(darkQuickEntryHasUnsavedInput(kindEdited = true))
        assertTrue(darkQuickEntryHasUnsavedInput(categoryEdited = true))
        assertTrue(darkQuickEntryHasUnsavedInput(accountEdited = true))
        assertTrue(darkQuickEntryHasUnsavedInput(expression = "1"))
        assertTrue(darkQuickEntryHasUnsavedInput(note = "午饭"))
        assertTrue(!darkQuickEntryHasUnsavedInput())
    }

    @Test
    fun prefillInitialSourceIsLimitedToSelectableAccountsAndTransferDestinationAvoidsSource() {
        assertEquals(
            "a2",
            darkQuickEntryInitialSourceAccountId(options, DarkEntryKind.EXPENSE, AccountId("a2")),
        )
        assertNull(darkQuickEntryInitialSourceAccountId(options, DarkEntryKind.EXPENSE, AccountId("disabled")))
        assertNull(darkQuickEntryInitialSourceAccountId(options, DarkEntryKind.EXPENSE, null))
        assertNull(darkQuickEntryInitialSourceAccountId(options, DarkEntryKind.TRANSFER, AccountId("missing")))

        val fromFirstSource =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = DarkEntryKind.TRANSFER,
                selectedCategoryId = null,
                sourceAccountId = "a1",
                destinationAccountId = null,
            )
        assertEquals("a1", fromFirstSource.sourceAccountId)
        assertEquals("a2", fromFirstSource.destinationAccountId)
        val fromSecondSource =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = DarkEntryKind.TRANSFER,
                selectedCategoryId = null,
                sourceAccountId = "a2",
                destinationAccountId = null,
            )
        assertEquals("a2", fromSecondSource.sourceAccountId)
        assertEquals("a1", fromSecondSource.destinationAccountId)
    }

    @Test
    fun kindSwitchKeepsUnavailableExplicitPrefillUnsetAndShowsNoticeAcrossExpenseIncomeTransfer() {
        val unavailablePrefill = AccountId("card-1")
        val controller = DarkEntryController(FakeDarkEntryGateway(options), prefillAccountId = unavailablePrefill)
        val transitions =
            listOf(
                DarkEntryKind.EXPENSE to DarkEntryKind.INCOME,
                DarkEntryKind.INCOME to DarkEntryKind.TRANSFER,
                DarkEntryKind.TRANSFER to DarkEntryKind.EXPENSE,
            )
        for ((previous, next) in transitions) {
            val draftState = draftState(kind = previous)
            val message = mutableStateOf<String?>("陈旧提示")
            darkQuickEntrySelectKindAction(
                controller = controller,
                options = options,
                draftState = draftState,
                message = message,
                writeBusy = false,
            )(next)
            assertEquals(next, draftState.kind)
            assertTrue(
                darkQuickEntryPrefillAccountUnavailable(options, next, controller.prefillAccountId),
                "the fixture prefill must be unavailable for $next",
            )
            assertNull(
                draftState.sourceAccountId,
                "switching $previous -> $next must not select the first eligible account",
            )
            assertNull(draftState.destinationAccountId)
            assertEquals(DARK_QUICK_ENTRY_PREFILL_ACCOUNT_UNAVAILABLE_NOTICE, message.value)
        }
    }

    @Test
    fun kindSwitchStillHonorsAvailablePrefillAndManualAccountWithoutNotice() {
        val controller = DarkEntryController(FakeDarkEntryGateway(options), prefillAccountId = AccountId("a2"))
        val draftState = draftState(kind = DarkEntryKind.EXPENSE, sourceAccountId = "a2", selectedCategoryId = "c1")
        val message = mutableStateOf<String?>("旧错误")
        val onSelectKind =
            darkQuickEntrySelectKindAction(
                controller = controller,
                options = options,
                draftState = draftState,
                message = message,
                writeBusy = false,
            )

        onSelectKind(DarkEntryKind.INCOME)
        assertEquals("a2", draftState.sourceAccountId)
        assertNull(draftState.destinationAccountId)
        assertNull(message.value)

        onSelectKind(DarkEntryKind.TRANSFER)
        assertEquals("a2", draftState.sourceAccountId)
        assertEquals("a1", draftState.destinationAccountId)
        assertNull(message.value)

        val manualDraft = draftState(kind = DarkEntryKind.EXPENSE, sourceAccountId = "a1")
        val manualMessage = mutableStateOf<String?>(null)
        darkQuickEntrySelectKindAction(
            controller = DarkEntryController(FakeDarkEntryGateway(options), prefillAccountId = AccountId("card-1")),
            options = options,
            draftState = manualDraft,
            message = manualMessage,
            writeBusy = false,
        )(DarkEntryKind.INCOME)
        assertEquals("a1", manualDraft.sourceAccountId)
        assertNull(manualMessage.value)
    }

    @Test
    fun controllerStoresPrefillAndRejectsDisabledAccountWithoutCallingGateway() =
        runBlocking {
            val gateway = FakeDarkEntryGateway(options)
            val controller = DarkEntryController(gateway, prefillAccountId = AccountId("a2"))
            controller.load()
            assertEquals(AccountId("a2"), controller.prefillAccountId)
            val draft = pressAll(DarkExpressionKey.FIVE)

            val rejected =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("disabled"),
                )
            assertEquals("请选择有效的账户", assertIs<DarkEntrySubmitOutcome.Rejected>(rejected).message)
            val rejectedTransfer =
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = draft,
                    categoryId = null,
                    accountId = AccountId("a1"),
                    destinationAccountId = AccountId("disabled"),
                )
            assertEquals("请选择有效的转入账户", assertIs<DarkEntrySubmitOutcome.Rejected>(rejectedTransfer).message)
            assertEquals(0, gateway.requests.size)

            val accepted =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = CategoryId("c1"),
                    accountId = AccountId("a2"),
                )
            assertEquals(DarkEntrySubmitOutcome.Success, accepted)
            assertEquals(1, gateway.requests.size)
        }

    @Test
    fun emptyAccountPoolRejectsDisabledOrMissingAccountsForEveryKindWithoutCallingGateway() =
        runBlocking {
            val emptyPool =
                darkEntryOptions().copy(
                    accounts = emptyList(),
                    lendingAccounts = emptyList(),
                )
            val gateway = DarkEntryFakeGateway(emptyPool)
            val controller = DarkEntryController(gateway)
            controller.load()
            val draft = pressAll(DarkExpressionKey.FIVE)

            val expense =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = darkEntryExpenseCategoryId,
                    accountId = darkEntryAccountId,
                )
            assertEquals("请选择有效的账户", assertIs<DarkEntrySubmitOutcome.Rejected>(expense).message)

            val income =
                controller.submit(
                    kind = DarkEntryKind.INCOME,
                    draft = draft,
                    categoryId = darkEntryInterestCategoryId,
                    accountId = darkEntryAccountId,
                )
            assertEquals("请选择有效的账户", assertIs<DarkEntrySubmitOutcome.Rejected>(income).message)

            val transfer =
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = draft,
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    destinationAccountId = darkEntryAccount2,
                )
            assertEquals("请选择有效的转出账户", assertIs<DarkEntrySubmitOutcome.Rejected>(transfer).message)

            val refund =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = draft,
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    originalTransactionId = darkEntryOriginalId,
                )
            assertEquals(
                "请选择本人名下的有效到账账户",
                assertIs<DarkEntrySubmitOutcome.Rejected>(refund).message,
            )

            val lend =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = draft,
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                )
            assertEquals("请选择本人名下的资产账户", assertIs<DarkEntrySubmitOutcome.Rejected>(lend).message)

            val collect =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = draft,
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    counterpartyId = darkEntryCounterpartyId,
                    interestDraft = DarkExpressionDraft(),
                    interestCategoryId = darkEntryInterestCategoryId,
                )
            assertEquals("请选择本人名下的资产账户", assertIs<DarkEntrySubmitOutcome.Rejected>(collect).message)
            assertEquals(0, gateway.requests.size)
        }

    @Test
    fun emptyDefaultAccountPoolRejectsExpenseAndTransferEvenWhenLendingAccountsExist() =
        runBlocking {
            val gateway = DarkEntryFakeGateway(darkEntryOptions().copy(accounts = emptyList()))
            val controller = DarkEntryController(gateway)
            controller.load()
            val draft = pressAll(DarkExpressionKey.ONE)

            val expense =
                controller.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = draft,
                    categoryId = darkEntryExpenseCategoryId,
                    accountId = darkEntryAccountId,
                )
            assertEquals("请选择有效的账户", assertIs<DarkEntrySubmitOutcome.Rejected>(expense).message)

            val transfer =
                controller.submit(
                    kind = DarkEntryKind.TRANSFER,
                    draft = draft,
                    categoryId = null,
                    accountId = darkEntryAccountId,
                    destinationAccountId = darkEntryAccount2,
                )
            assertEquals("请选择有效的转出账户", assertIs<DarkEntrySubmitOutcome.Rejected>(transfer).message)
            assertEquals(0, gateway.requests.size)
        }

    @Test
    fun originalAmountSubmissionCoversEveryManualCreateKindExceptRefund() {
        assertEquals(
            setOf(
                DarkEntryKind.EXPENSE,
                DarkEntryKind.INCOME,
                DarkEntryKind.TRANSFER,
                DarkEntryKind.LEND,
                DarkEntryKind.COLLECT,
            ),
            DarkEntryKind.entries.filter(::darkEntryKindSupportsOriginalAmount).toSet(),
        )
        assertFalse(darkEntryKindSupportsOriginalAmount(DarkEntryKind.REFUND))
    }
}
