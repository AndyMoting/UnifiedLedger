package com.unifiedledger.ui

import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryKind
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.QuickEntryTemplateIssue
import com.unifiedledger.application.QuickEntryTemplateValidation
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.quickEntryOneTapAdmissionIssues
import com.unifiedledger.application.quickEntryOneTapExecutionIssues
import com.unifiedledger.application.toDraft
import com.unifiedledger.application.validateQuickEntryTemplateDraft
import com.unifiedledger.application.validateQuickEntryTemplateUpdateDraft
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DARK_MATH_FIELD_MASKED_STATE
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryCategoryOption
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkQuickEntryOneTapIntentsResult
import com.unifiedledger.ui.shell.DarkQuickEntryOneTapOutcome
import com.unifiedledger.ui.shell.DarkQuickEntryOneTapRecheckOutcome
import com.unifiedledger.ui.shell.DarkQuickEntryPrefill
import com.unifiedledger.ui.shell.DarkQuickEntryTemplateManagerHandoff
import com.unifiedledger.ui.shell.DarkQuickEntryTemplateMutationOutcome
import com.unifiedledger.ui.shell.DarkQuickEntryTemplateSaveOutcome
import com.unifiedledger.ui.shell.DarkQuickEntryTemplatesController
import com.unifiedledger.ui.shell.DarkQuickEntryTemplatesResult
import com.unifiedledger.ui.shell.DarkShellRemaining6State
import com.unifiedledger.ui.shell.capDarkEntryNote
import com.unifiedledger.ui.shell.darkCodePointCount
import com.unifiedledger.ui.shell.darkMathFieldMaskActive
import com.unifiedledger.ui.shell.darkQuickEntryOneTapFormBlockers
import com.unifiedledger.ui.shell.darkQuickEntryPrefillBlockers
import com.unifiedledger.ui.shell.darkQuickEntryPrefillFromIntent
import com.unifiedledger.ui.shell.darkQuickEntryPrefillFromSaveValues
import com.unifiedledger.ui.shell.darkQuickEntryPrefillFromTemplate
import com.unifiedledger.ui.shell.darkQuickEntryPrefillSaveValues
import com.unifiedledger.ui.shell.darkQuickEntryPrefillStableKey
import com.unifiedledger.ui.shell.darkQuickEntryRecoveryGuidance
import com.unifiedledger.ui.shell.darkQuickEntryRecoverySummary
import com.unifiedledger.ui.shell.darkQuickEntryRevalidateSelection
import com.unifiedledger.ui.shell.darkQuickEntryTemplateAccountLabel
import com.unifiedledger.ui.shell.darkQuickEntryTemplateAmountText
import com.unifiedledger.ui.shell.darkQuickEntryTemplateDraftFromForm
import com.unifiedledger.ui.shell.darkQuickEntryTemplateModeBadge
import com.unifiedledger.ui.shell.darkQuickEntryTemplateOneTapToggleHint
import com.unifiedledger.ui.shell.darkQuickEntryTemplateSemanticLabel
import com.unifiedledger.ui.shell.darkQuickEntryUnresolvedIntentAmountText
import com.unifiedledger.ui.shell.darkQuickEntryUnresolvedIntentSemanticLabel
import com.unifiedledger.ui.shell.darkResolveQuickEntryPrefill
import com.unifiedledger.ui.shell.darkShellRemaining6FromSaveValues
import com.unifiedledger.ui.shell.darkShellRemaining6SaveValues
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
import kotlin.time.Instant

class B12QuickEntryTemplateUiTest {
    private val ledgerId = LedgerId("ledger-b12")
    private val cny = CurrencyUnit("CNY", 2)
    private val stamp = Instant.parse("2026-03-07T02:00:00Z")
    private val accountCash = AccountId("a1")
    private val accountBank = AccountId("a2")
    private val expenseCategory = CategoryId("c1")
    private val incomeCategory = CategoryId("c2")

    private val options =
        DarkEntryOptions(
            currency = cny,
            accounts =
                listOf(
                    DarkEntryAccountOption(accountCash, "现金"),
                    DarkEntryAccountOption(accountBank, "银行卡"),
                ),
            expenseCategories = listOf(DarkEntryCategoryOption(expenseCategory, "餐饮")),
            incomeCategories = listOf(DarkEntryCategoryOption(incomeCategory, "工资")),
            todayText = "2026-03-07",
            ledgerId = ledgerId,
        )

    @Test
    fun templatePrefillResolvesEveryFieldAndSequentialOpensStayIsolated() {
        val breakfast = template("tpl-breakfast", "早餐", QuickEntryKind.EXPENSE, accountCash, expenseCategory, 3_580L, "豆浆")
        val salary = template("tpl-salary", "工资", QuickEntryKind.INCOME, accountBank, incomeCategory, 88_000L, "三月")
        val breakfastPrefill = darkQuickEntryPrefillFromTemplate(breakfast)
        assertEquals(DarkEntryKind.EXPENSE, breakfastPrefill.kind)
        assertEquals(accountCash, breakfastPrefill.sourceAccountId)
        assertEquals(expenseCategory, breakfastPrefill.categoryId)
        assertEquals(3_580L, breakfastPrefill.amountMinor)
        assertEquals("CNY", breakfastPrefill.currencyCode)
        assertEquals("豆浆", breakfastPrefill.note)
        val resolvedBreakfast = darkResolveQuickEntryPrefill(breakfastPrefill, options)
        assertEquals(DarkEntryKind.EXPENSE, resolvedBreakfast.kind)
        assertEquals("a1", resolvedBreakfast.sourceAccountId)
        assertEquals("c1", resolvedBreakfast.categoryId)
        assertEquals("35.80", resolvedBreakfast.amountText)
        assertEquals("豆浆", resolvedBreakfast.note)
        assertTrue(resolvedBreakfast.issues.isEmpty())
        assertNull(resolvedBreakfast.notice)

        val resolvedSalary = darkResolveQuickEntryPrefill(darkQuickEntryPrefillFromTemplate(salary), options)
        assertEquals(DarkEntryKind.INCOME, resolvedSalary.kind)
        assertEquals("a2", resolvedSalary.sourceAccountId)
        assertEquals("c2", resolvedSalary.categoryId)
        assertEquals("880.00", resolvedSalary.amountText)
        assertEquals("三月", resolvedSalary.note)
        assertEquals("早餐", breakfast.name)

        val gateway = FakeQuickEntryGateway(options)
        val controller = DarkQuickEntryTemplatesController(gateway)
        assertEquals(breakfastPrefill, controller.prefillFor(breakfast))
        assertEquals(darkQuickEntryPrefillFromTemplate(salary), controller.prefillFor(salary))
        assertEquals(0, gateway.saveCalls)
        assertEquals(0, gateway.executeCalls)
        assertEquals(0, gateway.recheckCalls)
        assertEquals(0, gateway.deleteCalls)
        assertEquals(0, gateway.submitCalls)
    }

    @Test
    fun editingSameTemplateReopensWithNewPrefillWithoutReusingOldValues() {
        val original = template("tpl-breakfast", "早餐", QuickEntryKind.EXPENSE, accountCash, expenseCategory, 3_580L, "豆浆")
        val originalResolved = darkResolveQuickEntryPrefill(darkQuickEntryPrefillFromTemplate(original), options)
        val edited =
            original.copy(
                name = "午餐",
                amountMinor = 4_200L,
                note = "面条",
                revision = 2L,
            )
        val editedPrefill = darkQuickEntryPrefillFromTemplate(edited)
        val editedResolved = darkResolveQuickEntryPrefill(editedPrefill, options)
        assertEquals("35.80", originalResolved.amountText)
        assertEquals("豆浆", originalResolved.note)
        assertEquals("42.00", editedResolved.amountText)
        assertEquals("面条", editedResolved.note)
        assertEquals(3_580L, original.amountMinor)
        assertEquals(4_200L, edited.amountMinor)
        val gateway = FakeQuickEntryGateway(options)
        gateway.templatesResult = DarkQuickEntryTemplatesResult.Loaded(listOf(edited))
        val controller = DarkQuickEntryTemplatesController(gateway)
        runBlocking { controller.refresh() }
        assertEquals(editedPrefill, controller.prefillFor(controller.templates.single()))
    }

    @Test
    fun invalidPrefillBlockersPreventSelectionFallbackSubstitution() {
        val goneAccount =
            template("tpl-gone-account", "旧账户", QuickEntryKind.EXPENSE, AccountId("gone"), expenseCategory, 3_580L, null)
        val accountPrefill = darkQuickEntryPrefillFromTemplate(goneAccount)
        val accountResolution = darkResolveQuickEntryPrefill(accountPrefill, options)
        val accountBlockers = darkQuickEntryPrefillBlockers(accountPrefill, accountResolution)
        assertTrue(accountBlockers.sourceAccountBlocked)
        val accountSelection =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = accountResolution.kind,
                selectedCategoryId = accountResolution.categoryId,
                sourceAccountId = accountResolution.sourceAccountId,
                destinationAccountId = accountResolution.destinationAccountId,
                prefillBlockers = accountBlockers,
            )
        assertNull(accountSelection.sourceAccountId)
        assertEquals("c1", accountSelection.categoryId)

        val goneCategory =
            template("tpl-gone-category", "旧分类", QuickEntryKind.EXPENSE, accountCash, CategoryId("gone"), 1_200L, null)
        val categoryPrefill = darkQuickEntryPrefillFromTemplate(goneCategory)
        val categoryResolution = darkResolveQuickEntryPrefill(categoryPrefill, options)
        val categoryBlockers = darkQuickEntryPrefillBlockers(categoryPrefill, categoryResolution)
        assertTrue(categoryBlockers.categoryBlocked)
        val categorySelection =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = categoryResolution.kind,
                selectedCategoryId = categoryResolution.categoryId,
                sourceAccountId = categoryResolution.sourceAccountId,
                destinationAccountId = categoryResolution.destinationAccountId,
                prefillBlockers = categoryBlockers,
            )
        assertEquals("a1", categorySelection.sourceAccountId)
        assertNull(categorySelection.categoryId)
    }

    @Test
    fun unauthorizedOneTapRetainingModeIsRejectedByRestrictiveUpdateValidation() {
        val catalog = catalog()
        val existing = oneTapTemplate()
        val invalidDraft = existing.toDraft().copy(oneTapAuthorized = false)
        assertEquals(QuickEntryExecutionMode.ONE_TAP, invalidDraft.executionMode)
        assertFalse(invalidDraft.oneTapAuthorized)
        val validation =
            assertIs<QuickEntryTemplateValidation.Invalid>(
                validateQuickEntryTemplateUpdateDraft(ledgerId, existing, invalidDraft, catalog),
            )
        assertTrue(QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED in validation.issues)

        val revokedDraft =
            existing.toDraft().copy(
                executionMode = QuickEntryExecutionMode.PREFILL,
                oneTapAuthorized = false,
            )
        assertIs<QuickEntryTemplateValidation.Valid>(
            validateQuickEntryTemplateUpdateDraft(ledgerId, existing, revokedDraft, catalog),
        )
    }

    @Test
    fun managerRecoveryDraftHandoffClosesManagerOnceBeforeOpeningTheSheet() {
        val prefill =
            DarkQuickEntryPrefill(
                kind = DarkEntryKind.EXPENSE,
                sourceAccountId = accountCash,
                categoryId = expenseCategory,
                amountMinor = 3_580L,
                currencyCode = "CNY",
                note = "豆浆",
                notice = "已转为草稿，未自动记账",
            )
        val events = mutableListOf<String>()
        val handoff = DarkQuickEntryTemplateManagerHandoff()
        assertTrue(
            handoff.openDraft(
                prefill = prefill,
                closeManager = { events += "close-manager" },
                openPrefill = { opened -> events += "open-sheet:${opened.notice}" },
            ),
        )
        assertEquals(
            listOf("close-manager", "open-sheet:已转为草稿，未自动记账"),
            events,
            "the manager dialog must close before the recovered draft opens in the sheet",
        )
        assertFalse(
            handoff.openDraft(
                prefill = prefill,
                closeManager = { events += "second-close" },
                openPrefill = { events += "second-open" },
            ),
        )
        assertEquals(listOf("close-manager", "open-sheet:已转为草稿，未自动记账"), events)
    }

    @Test
    fun convertingUnresolvedIntentToDraftClosesManagerAndBlocksSecondTrigger() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val pending = intent(QuickEntryOneTapIntentState.UNKNOWN_COMMIT)
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            gateway.abandonOutcome =
                DarkQuickEntryOneTapOutcome.Abandoned(
                    pending.copy(state = QuickEntryOneTapIntentState.FAILED_DEFINITE),
                    "已放弃这笔记录",
                )
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()
            val handoff = DarkQuickEntryTemplateManagerHandoff()
            var managerOpen = true
            var openedPrefill: DarkQuickEntryPrefill? = null
            val outcome = controller.abandonIntent(pending)
            assertIs<DarkQuickEntryOneTapOutcome.Abandoned>(outcome)
            assertEquals(1, gateway.abandonCalls)
            val draft = controller.prefillForIntent(pending).copy(notice = "已转为草稿，未自动记账")
            assertTrue(
                handoff.openDraft(
                    prefill = draft,
                    closeManager = { managerOpen = false },
                    openPrefill = { openedPrefill = it },
                ),
            )
            assertFalse(managerOpen)
            assertEquals(draft, openedPrefill)
            assertFalse(
                handoff.openDraft(
                    prefill = draft.copy(note = "另一个"),
                    closeManager = { managerOpen = true },
                    openPrefill = { openedPrefill = it },
                ),
            )
            assertFalse(managerOpen)
            assertEquals(draft, openedPrefill)
            assertEquals(1, gateway.abandonCalls)
        }

    @Test
    fun focusedPrefilledMathFieldStaysMasked() {
        assertTrue(darkMathFieldMaskActive(maskEnabled = true, focused = true, prefilledAmount = true))
        assertTrue(darkMathFieldMaskActive(maskEnabled = true, focused = false, prefilledAmount = true))
        assertFalse(darkMathFieldMaskActive(maskEnabled = true, focused = true, prefilledAmount = false))
        assertFalse(darkMathFieldMaskActive(maskEnabled = false, focused = true, prefilledAmount = true))
        assertEquals("金额已隐藏", DARK_MATH_FIELD_MASKED_STATE)
    }

    @Test
    fun invalidPrefillFallsBackWithAccountCategoryAndCurrencyNotices() {
        val unavailableAccount =
            template("tpl-gone-account", "旧账户", QuickEntryKind.EXPENSE, AccountId("gone"), expenseCategory, 3_580L, null)
                .copy(currencyCode = "USD")
        val accountResolution = darkResolveQuickEntryPrefill(darkQuickEntryPrefillFromTemplate(unavailableAccount), options)
        assertNull(accountResolution.sourceAccountId)
        assertEquals("c1", accountResolution.categoryId)
        assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in accountResolution.issues)
        assertTrue(QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH in accountResolution.issues)
        assertEquals("", accountResolution.amountText)
        assertNotNull(accountResolution.notice)
        assertTrue(accountResolution.notice.contains("账户"))
        assertTrue(accountResolution.notice.contains("币种"))

        val unavailableCategory =
            template("tpl-gone-category", "旧分类", QuickEntryKind.EXPENSE, accountCash, CategoryId("gone"), 1_200L, null)
        val categoryResolution = darkResolveQuickEntryPrefill(darkQuickEntryPrefillFromTemplate(unavailableCategory), options)
        assertEquals("a1", categoryResolution.sourceAccountId)
        assertNull(categoryResolution.categoryId)
        assertTrue(QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE in categoryResolution.issues)
        assertEquals("12.00", categoryResolution.amountText)
        assertNotNull(categoryResolution.notice)
        assertTrue(categoryResolution.notice.contains("分类"))

        val unavailableKind =
            template("tpl-refund", "退款", QuickEntryKind.REFUND, accountCash, null, 1_200L, null)
        val kindResolution = darkResolveQuickEntryPrefill(darkQuickEntryPrefillFromTemplate(unavailableKind), options)
        assertEquals(DarkEntryKind.EXPENSE, kindResolution.kind)
        assertTrue(QuickEntryTemplateIssue.KIND_UNAVAILABLE in kindResolution.issues)
        assertNotNull(kindResolution.notice)
        assertTrue(kindResolution.notice.contains("模板类型当前不可用"))
    }

    @Test
    fun oneTapIsBlockedForNonOrdinaryOrIncompleteFormsAndValidationAgrees() {
        val transferBlockers =
            darkQuickEntryOneTapFormBlockers(
                DarkEntryKind.TRANSFER,
                options,
                sourceAccountId = "a1",
                categoryId = null,
                amountMinor = 1_000L,
                currencyCode = "CNY",
            )
        assertTrue(QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED in transferBlockers)
        val emptyBlockers =
            darkQuickEntryOneTapFormBlockers(
                DarkEntryKind.EXPENSE,
                options,
                sourceAccountId = null,
                categoryId = null,
                amountMinor = null,
                currencyCode = null,
            )
        assertTrue(QuickEntryTemplateIssue.ACCOUNT_REQUIRED in emptyBlockers)
        assertTrue(QuickEntryTemplateIssue.CATEGORY_REQUIRED in emptyBlockers)
        assertTrue(QuickEntryTemplateIssue.AMOUNT_REQUIRED in emptyBlockers)
        assertTrue(QuickEntryTemplateIssue.CURRENCY_REQUIRED in emptyBlockers)
        val invalidBlockers =
            darkQuickEntryOneTapFormBlockers(
                DarkEntryKind.EXPENSE,
                options,
                sourceAccountId = "a1",
                categoryId = "c1",
                amountMinor = 0L,
                currencyCode = "USD",
            )
        assertTrue(QuickEntryTemplateIssue.AMOUNT_INVALID in invalidBlockers)
        assertTrue(QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH in invalidBlockers)
        val hint = assertNotNull(darkQuickEntryTemplateOneTapToggleHint(invalidBlockers))
        assertTrue(hint.contains("仅完整的普通支出或收入模板可开启一键记账"))
        assertTrue(hint.contains("模板金额无效"))
        assertNull(darkQuickEntryTemplateOneTapToggleHint(emptyList()))

        val catalog = catalog()
        val transferDraft =
            darkQuickEntryTemplateDraftFromForm(
                name = "转账",
                kind = DarkEntryKind.TRANSFER,
                sourceAccountId = "a1",
                destinationAccountId = "a2",
                categoryId = null,
                amountMinor = 1_000L,
                currencyCode = "CNY",
                note = "",
                oneTap = true,
            )
        val transferValidation =
            assertIs<QuickEntryTemplateValidation.Invalid>(
                validateQuickEntryTemplateDraft(ledgerId, transferDraft, catalog),
            )
        assertTrue(QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED in transferValidation.issues)
        val incompleteDraft = transferDraft.copy(entryKind = QuickEntryKind.EXPENSE, categoryId = null, amountMinor = null)
        val incompleteIssues = quickEntryOneTapAdmissionIssues(ledgerId, incompleteDraft, catalog)
        assertTrue(QuickEntryTemplateIssue.CATEGORY_REQUIRED in incompleteIssues)
        assertTrue(QuickEntryTemplateIssue.AMOUNT_REQUIRED in incompleteIssues)
        val incompleteValidation =
            assertIs<QuickEntryTemplateValidation.Invalid>(
                validateQuickEntryTemplateDraft(ledgerId, incompleteDraft, catalog),
            )
        assertTrue(QuickEntryTemplateIssue.CATEGORY_REQUIRED in incompleteValidation.issues)
        assertEquals(QuickEntryExecutionMode.ONE_TAP, transferDraft.executionMode)
        assertTrue(transferDraft.oneTapAuthorized)
    }

    @Test
    fun concurrentSecondOneTapIsBusyAndUnknownCommitBlocksUntilRecheck() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val template = oneTapTemplate()
            val unknownIntent = intent(QuickEntryOneTapIntentState.UNKNOWN_COMMIT)
            gateway.templatesResult = DarkQuickEntryTemplatesResult.Loaded(listOf(template))
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(emptyList())
            gateway.oneTapGate = CompletableDeferred()
            gateway.oneTapStarted = CompletableDeferred()
            gateway.oneTapOutcome = DarkQuickEntryOneTapOutcome.UnknownCommit(unknownIntent, "请稍后核查")
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()
            assertEquals(listOf(template), controller.templates)
            assertTrue(controller.unresolvedIntents.isEmpty())

            val first = async { controller.executeOneTap(template) }
            gateway.started().await()
            val second = controller.executeOneTap(template)
            assertEquals(DarkQuickEntryOneTapOutcome.Busy, second)
            assertEquals(1, gateway.executeCalls)
            assertNotNull(controller.oneTapInFlightTemplateId)
            gateway.oneTapGate?.complete(Unit)
            val firstOutcome = assertIs<DarkQuickEntryOneTapOutcome.UnknownCommit>(first.await())
            assertEquals(unknownIntent.intentId, firstOutcome.intent.intentId)
            assertEquals(unknownIntent.requestId.value, firstOutcome.intent.requestId.value)
            assertEquals(listOf(unknownIntent), controller.unresolvedIntents)
            assertNull(controller.oneTapInFlightTemplateId)

            val blocked = assertIs<DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent>(controller.executeOneTap(template))
            assertEquals(unknownIntent.intentId, blocked.intent.intentId)
            assertTrue(blocked.message.contains("核查结果"))
            assertEquals(1, gateway.executeCalls)

            val committedIntent =
                unknownIntent.copy(
                    state = QuickEntryOneTapIntentState.COMMITTED,
                    resultingTransactionId = TransactionId("tx-1"),
                )
            gateway.recheckOutcome = DarkQuickEntryOneTapRecheckOutcome.Committed(committedIntent)
            val rechecked = assertIs<DarkQuickEntryOneTapRecheckOutcome.Committed>(controller.recheckIntent(unknownIntent))
            assertEquals(unknownIntent.intentId, rechecked.intent.intentId)
            assertEquals(unknownIntent.requestId, rechecked.intent.requestId)
            assertEquals(1, gateway.recheckCalls)
            assertTrue(controller.unresolvedIntents.isEmpty())
        }

    @Test
    fun twoControllersContendOnSharedGatewayAndLeaveOneUnresolvedIntent() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val sharedTemplate = oneTapTemplate()
            val unknownIntent = intent(QuickEntryOneTapIntentState.UNKNOWN_COMMIT)
            gateway.templatesResult = DarkQuickEntryTemplatesResult.Loaded(listOf(sharedTemplate))
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(emptyList())
            gateway.oneTapGate = CompletableDeferred()
            gateway.oneTapStarted = CompletableDeferred()
            gateway.oneTapResponses.addLast(DarkQuickEntryOneTapOutcome.UnknownCommit(unknownIntent, "请稍后核查"))
            gateway.oneTapResponses.addLast(
                DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent(unknownIntent, "这笔一键记账待核查，请先点击「核查结果」"),
            )
            val firstController = DarkQuickEntryTemplatesController(gateway)
            val secondController = DarkQuickEntryTemplatesController(gateway)
            firstController.refresh()
            secondController.refresh()
            val first = async { firstController.executeOneTap(sharedTemplate) }
            gateway.started().await()
            val second = async { secondController.executeOneTap(sharedTemplate) }
            while (gateway.executeCalls < 2) yield()
            gateway.oneTapGate?.complete(Unit)
            assertIs<DarkQuickEntryOneTapOutcome.UnknownCommit>(first.await())
            assertIs<DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent>(second.await())
            assertEquals(listOf(unknownIntent), firstController.unresolvedIntents)
            assertEquals(listOf(unknownIntent), secondController.unresolvedIntents)
            assertEquals(2, gateway.executeCalls)
        }

    @Test
    fun maskedAmountsNeverLeakRawDigitsInTemplateAndUnresolvedLabels() {
        val template = oneTapTemplate()
        assertEquals("一键记账", darkQuickEntryTemplateModeBadge(template))
        assertEquals("现金", darkQuickEntryTemplateAccountLabel(template, options))
        val rawAmount = darkQuickEntryTemplateAmountText(template, options, masked = false)
        val maskedAmount = darkQuickEntryTemplateAmountText(template, options, masked = true)
        assertTrue(rawAmount.contains("35.80"))
        assertEquals(maskAmountText(rawAmount), maskedAmount)
        assertFalse(maskedAmount.contains("3580"))
        assertFalse(maskedAmount.contains("35.80"))
        assertTrue(maskedAmount.contains("••••"))
        val rawLabel = darkQuickEntryTemplateSemanticLabel(template, options, masked = false)
        val maskedLabel = darkQuickEntryTemplateSemanticLabel(template, options, masked = true)
        assertTrue(rawLabel.contains("35.80"))
        assertFalse(maskedLabel.contains("35.80"))
        assertTrue(maskedLabel.contains("••••"))
        assertTrue(maskedLabel.contains("早餐"))
        assertTrue(maskedLabel.contains("一键记账"))

        val unresolved = intent(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, amountMinor = 987_654L)
        val rawIntentAmount = darkQuickEntryUnresolvedIntentAmountText(unresolved, options, masked = false)
        val maskedIntentAmount = darkQuickEntryUnresolvedIntentAmountText(unresolved, options, masked = true)
        assertTrue(rawIntentAmount.contains("9876.54"))
        assertEquals(maskAmountText(rawIntentAmount), maskedIntentAmount)
        assertFalse(maskedIntentAmount.contains("987654"))
        assertFalse(maskedIntentAmount.contains("9876.54"))
        val maskedIntentLabel =
            darkQuickEntryUnresolvedIntentSemanticLabel(unresolved, "早餐", options, masked = true)
        assertTrue(maskedIntentLabel.startsWith("待核查一键记账"))
        val pendingLabel =
            darkQuickEntryUnresolvedIntentSemanticLabel(intent(QuickEntryOneTapIntentState.PENDING_DISPATCH), "早餐", options, masked = true)
        assertTrue(pendingLabel.contains("按原请求补写"))
        assertTrue(pendingLabel.contains("会写入一笔账"))
        assertFalse(maskedIntentLabel.contains("按原请求补写"))
        assertTrue(maskedIntentLabel.contains("早餐"))
        assertFalse(maskedIntentLabel.contains("9876.54"))
        assertTrue(maskedIntentLabel.contains("••••"))
        val deletedTemplateLabel = darkQuickEntryUnresolvedIntentSemanticLabel(unresolved, null, options, masked = true)
        assertTrue(deletedTemplateLabel.contains("已删除的模板"))
        assertFalse(deletedTemplateLabel.contains("987654"))
    }

    @Test
    fun templateNoteValidationUsesTheTwoHundredCodePointEntryNoteContract() {
        val catalog = catalog()
        val note200 = "长".repeat(200)
        val valid =
            darkQuickEntryTemplateDraftFromForm(
                name = "早餐",
                kind = DarkEntryKind.EXPENSE,
                sourceAccountId = "a1",
                destinationAccountId = null,
                categoryId = "c1",
                amountMinor = 3_580L,
                currencyCode = "CNY",
                note = note200,
                oneTap = true,
            )
        assertIs<QuickEntryTemplateValidation.Valid>(validateQuickEntryTemplateDraft(ledgerId, valid, catalog))
        assertTrue(quickEntryOneTapAdmissionIssues(ledgerId, valid, catalog).isEmpty())
        val emoji = "\uD83D\uDE00"
        val emoji200 = emoji.repeat(200)
        assertEquals(400, emoji200.length)
        assertIs<QuickEntryTemplateValidation.Valid>(validateQuickEntryTemplateDraft(ledgerId, valid.copy(note = emoji200), catalog))
        val emojiRejected =
            assertIs<QuickEntryTemplateValidation.Invalid>(
                validateQuickEntryTemplateDraft(ledgerId, valid.copy(note = emoji.repeat(201)), catalog),
            )
        assertTrue(QuickEntryTemplateIssue.NOTE_TOO_LONG in emojiRejected.issues)
        val emojiCapped = capDarkEntryNote(emoji.repeat(201))
        assertEquals(emoji200, emojiCapped)
        assertEquals(200, darkCodePointCount(emojiCapped))
        assertEquals(400, emojiCapped.length)
        assertFalse(emojiCapped.last().isHighSurrogate())
        val tooLong = valid.copy(note = "长".repeat(201))
        val invalid = assertIs<QuickEntryTemplateValidation.Invalid>(validateQuickEntryTemplateDraft(ledgerId, tooLong, catalog))
        assertTrue(QuickEntryTemplateIssue.NOTE_TOO_LONG in invalid.issues)
        assertTrue(QuickEntryTemplateIssue.NOTE_TOO_LONG in quickEntryOneTapAdmissionIssues(ledgerId, tooLong, catalog))
        val tooLongTemplate = template("tpl-too-long", "早餐", QuickEntryKind.EXPENSE, accountCash, expenseCategory, 3_580L, "长".repeat(201), QuickEntryExecutionMode.ONE_TAP)
        assertTrue(QuickEntryTemplateIssue.NOTE_TOO_LONG in quickEntryOneTapExecutionIssues(ledgerId, tooLongTemplate, catalog))
        val note120Template = template("tpl-note-120", "早餐", QuickEntryKind.EXPENSE, accountCash, expenseCategory, 3_580L, "长".repeat(120))
        val resolved = darkResolveQuickEntryPrefill(darkQuickEntryPrefillFromTemplate(note120Template), options)
        assertEquals("长".repeat(120), resolved.note)
        assertEquals(120, resolved.note.length)
        assertTrue(resolved.issues.isEmpty())
    }

    @Test
    fun quickEntryPrefillAndShellStateRoundTripThroughSaveableValues() {
        val original =
            DarkQuickEntryPrefill(
                kind = DarkEntryKind.TRANSFER,
                sourceAccountId = accountCash,
                destinationAccountId = accountBank,
                categoryId = null,
                amountMinor = 1_234L,
                currencyCode = "CNY",
                note = "备注".repeat(40),
                notice = "提示文本",
            )
        assertEquals(original, darkQuickEntryPrefillFromSaveValues(darkQuickEntryPrefillSaveValues(original)))
        assertEquals(9, darkQuickEntryPrefillSaveValues(original).size)
        assertEquals(9, darkQuickEntryPrefillSaveValues(null).size)
        assertNull(darkQuickEntryPrefillFromSaveValues(darkQuickEntryPrefillSaveValues(null)))
        val state =
            DarkShellRemaining6State().apply {
                annotationEditTransactionId = "tx-edit"
                routeReplacementTransactionId = "tx-route"
                routeReplacementActive = true
                showLendingPositions = true
                quickEntryPrefillOriginalTransactionId = "tx-orig"
                quickEntryPrefillCounterpartyId = "cp-1"
                quickEntryPrefillAccountId = "a1"
                quickEntryPrefill = original
            }
        val restored = assertNotNull(darkShellRemaining6FromSaveValues(darkShellRemaining6SaveValues(state)))
        assertEquals("tx-edit", restored.annotationEditTransactionId)
        assertEquals("tx-route", restored.routeReplacementTransactionId)
        assertTrue(restored.routeReplacementActive)
        assertTrue(restored.showLendingPositions)
        assertEquals("tx-orig", restored.quickEntryPrefillOriginalTransactionId)
        assertEquals("cp-1", restored.quickEntryPrefillCounterpartyId)
        assertEquals("a1", restored.quickEntryPrefillAccountId)
        assertEquals(original, restored.quickEntryPrefill)
        assertEquals(16, darkShellRemaining6SaveValues(state).size)

        val nullState =
            DarkShellRemaining6State().apply {
                annotationEditTransactionId = "tx-edit-null"
                routeReplacementTransactionId = "tx-route-null"
                routeReplacementActive = true
                showLendingPositions = true
                quickEntryPrefillOriginalTransactionId = "tx-orig-null"
                quickEntryPrefillCounterpartyId = "cp-null"
                quickEntryPrefillAccountId = "a2"
                quickEntryPrefill = null
            }
        val nullSaved = darkShellRemaining6SaveValues(nullState)
        assertEquals(16, nullSaved.size)
        val nullRestored = assertNotNull(darkShellRemaining6FromSaveValues(nullSaved))
        assertEquals("tx-edit-null", nullRestored.annotationEditTransactionId)
        assertEquals("tx-route-null", nullRestored.routeReplacementTransactionId)
        assertTrue(nullRestored.routeReplacementActive)
        assertTrue(nullRestored.showLendingPositions)
        assertEquals("tx-orig-null", nullRestored.quickEntryPrefillOriginalTransactionId)
        assertEquals("cp-null", nullRestored.quickEntryPrefillCounterpartyId)
        assertEquals("a2", nullRestored.quickEntryPrefillAccountId)
        assertNull(nullRestored.quickEntryPrefill)
    }

    @Test
    fun prefillStableKeyUsesEnumNameAndSurvivesReconstruction() {
        val prefill =
            DarkQuickEntryPrefill(
                kind = DarkEntryKind.INCOME,
                sourceAccountId = accountBank,
                categoryId = incomeCategory,
                amountMinor = 88_000L,
                currencyCode = "CNY",
                note = "工资",
                notice = "提示",
            )
        val reconstructed =
            DarkQuickEntryPrefill(
                kind = DarkEntryKind.valueOf("INCOME"),
                sourceAccountId = AccountId("a2"),
                categoryId = CategoryId("c2"),
                amountMinor = 88_000L,
                currencyCode = "CNY",
                note = "工资",
                notice = "提示",
            )
        assertEquals(darkQuickEntryPrefillStableKey(prefill), darkQuickEntryPrefillStableKey(reconstructed))
        assertTrue(darkQuickEntryPrefillStableKey(prefill).contains("INCOME"))
        assertEquals("null", darkQuickEntryPrefillStableKey(null))
        assertTrue(darkQuickEntryPrefillStableKey(prefill) != darkQuickEntryPrefillStableKey(prefill.copy(note = "奖金")))
        assertTrue(darkQuickEntryPrefillStableKey(prefill) != darkQuickEntryPrefillStableKey(prefill.copy(kind = DarkEntryKind.EXPENSE)))
    }

    @Test
    fun oneTapForwardsExpectedRevisionAndPendingRecoveryForwardsIntentId() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val template = oneTapTemplate()
            gateway.templatesResult = DarkQuickEntryTemplatesResult.Loaded(listOf(template))
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(emptyList())
            gateway.oneTapOutcome = DarkQuickEntryOneTapOutcome.Committed(template.templateId, TransactionId("tx-ui"))
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()
            assertIs<DarkQuickEntryOneTapOutcome.Committed>(controller.executeOneTap(template))
            assertEquals(template.revision, gateway.lastExpectedTemplateRevision)

            val pending = intent(QuickEntryOneTapIntentState.PENDING_DISPATCH)
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            controller.refresh()
            gateway.recoverOutcome = DarkQuickEntryOneTapOutcome.Committed(pending.templateId, TransactionId("tx-ui-recovered"))
            assertIs<DarkQuickEntryOneTapOutcome.Committed>(controller.recoverPendingIntent(pending))
            assertEquals(1, gateway.recoverCalls)
            assertEquals(pending.intentId, gateway.lastRecoveredIntentId)
            assertTrue(controller.unresolvedIntents.isEmpty())
        }

    @Test
    fun terminalFailedRecheckAndRejectedRecoveryClearControllerUnresolvedIntents() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val pending = intent(QuickEntryOneTapIntentState.PENDING_DISPATCH)
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()

            gateway.recheckOutcome = DarkQuickEntryOneTapRecheckOutcome.FailedDefinite(pending, "这次一键记账没有成功")
            assertIs<DarkQuickEntryOneTapRecheckOutcome.FailedDefinite>(controller.recheckIntent(pending))
            assertTrue(controller.unresolvedIntents.isEmpty())

            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            controller.refresh()
            gateway.recoverOutcome = DarkQuickEntryOneTapOutcome.Rejected("该请求被拒绝")
            assertIs<DarkQuickEntryOneTapOutcome.Rejected>(controller.recoverPendingIntent(pending))
            assertTrue(controller.unresolvedIntents.isEmpty())
        }

    @Test
    fun terminalFailedDefiniteRecoveryClearsUnresolvedListAndUnblocksNextTap() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val template = oneTapTemplate()
            val pending = intent(QuickEntryOneTapIntentState.PENDING_DISPATCH)
            gateway.templatesResult = DarkQuickEntryTemplatesResult.Loaded(listOf(template))
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()
            assertTrue(controller.unresolvedIntents.isNotEmpty())

            gateway.recoverOutcome =
                DarkQuickEntryOneTapOutcome.FailedDefinite(
                    pending,
                    "这次一键记账没有成功，请重新保存模板后再试",
                )
            val terminal = assertIs<DarkQuickEntryOneTapOutcome.FailedDefinite>(controller.recoverPendingIntent(pending))
            assertEquals("这次一键记账没有成功，请重新保存模板后再试", terminal.message)
            assertTrue(controller.unresolvedIntents.isEmpty())

            gateway.oneTapOutcome = DarkQuickEntryOneTapOutcome.Committed(template.templateId, TransactionId("tx-after-terminal"))
            val next = controller.executeOneTap(template)
            assertIs<DarkQuickEntryOneTapOutcome.Committed>(next)
            assertEquals(1, gateway.executeCalls)
        }

    @Test
    fun reconfirmAndAbandonForwardIntentIdAndClearOrKeepUnresolvedIntents() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val pending = intent(QuickEntryOneTapIntentState.PENDING_DISPATCH)
            val unknown = intent(QuickEntryOneTapIntentState.UNKNOWN_COMMIT)
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()

            val frozen = controller.prefillForIntent(unknown)
            assertEquals(DarkEntryKind.EXPENSE, frozen.kind)
            assertEquals(accountCash, frozen.sourceAccountId)
            assertEquals(expenseCategory, frozen.categoryId)
            assertEquals(3_580L, frozen.amountMinor)
            assertEquals("CNY", frozen.currencyCode)
            assertEquals("豆浆", frozen.note)
            assertEquals(0, gateway.recheckCalls)
            assertEquals(0, gateway.reconfirmCalls)
            assertEquals(0, gateway.abandonCalls)

            gateway.reconfirmOutcome = DarkQuickEntryOneTapOutcome.Committed(pending.templateId, TransactionId("tx-reconfirm-ui"))
            val confirmed = assertIs<DarkQuickEntryOneTapOutcome.Committed>(controller.reconfirmIntent(pending))
            assertEquals(TransactionId("tx-reconfirm-ui"), confirmed.transactionId)
            assertEquals(1, gateway.reconfirmCalls)
            assertEquals(pending.intentId, gateway.lastReconfirmedIntentId)
            assertTrue(controller.unresolvedIntents.isEmpty())
            assertEquals(0, gateway.abandonCalls)
            assertEquals(0, gateway.recoverCalls)

            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            controller.refresh()
            gateway.reconfirmOutcome = DarkQuickEntryOneTapOutcome.UnknownCommit(unknown, "结果仍未确认")
            assertIs<DarkQuickEntryOneTapOutcome.UnknownCommit>(controller.reconfirmIntent(pending))
            assertEquals(2, gateway.reconfirmCalls)
            assertEquals(listOf(unknown), controller.unresolvedIntents)
            assertEquals(0, gateway.abandonCalls)

            gateway.abandonOutcome =
                DarkQuickEntryOneTapOutcome.Abandoned(
                    unknown.copy(state = QuickEntryOneTapIntentState.FAILED_DEFINITE),
                    "已放弃这笔记录",
                )
            assertIs<DarkQuickEntryOneTapOutcome.Abandoned>(controller.abandonIntent(unknown))
            assertEquals(1, gateway.abandonCalls)
            assertEquals(unknown.intentId, gateway.lastAbandonedIntentId)
            assertTrue(controller.unresolvedIntents.isEmpty())
            assertEquals(2, gateway.reconfirmCalls)

            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            controller.refresh()
            gateway.abandonOutcome = DarkQuickEntryOneTapOutcome.Committed(pending.templateId, TransactionId("tx-abandon-committed"))
            assertIs<DarkQuickEntryOneTapOutcome.Committed>(controller.abandonIntent(pending))
            assertTrue(controller.unresolvedIntents.isEmpty())
            assertEquals(0, gateway.submitCalls)
        }

    @Test
    fun recheckAndPendingRecoveryNeverAutoReconfirmOrAbandon() =
        runBlocking {
            val gateway = FakeQuickEntryGateway(options)
            val pending = intent(QuickEntryOneTapIntentState.PENDING_DISPATCH)
            gateway.unresolvedResult = DarkQuickEntryOneTapIntentsResult.Loaded(listOf(pending))
            val controller = DarkQuickEntryTemplatesController(gateway)
            controller.refresh()

            gateway.recheckOutcome = DarkQuickEntryOneTapRecheckOutcome.StillUnresolved(pending, "仍在核查")
            assertIs<DarkQuickEntryOneTapRecheckOutcome.StillUnresolved>(controller.recheckIntent(pending))
            assertEquals(1, gateway.recheckCalls)
            assertEquals(0, gateway.reconfirmCalls)
            assertEquals(0, gateway.abandonCalls)
            assertEquals(listOf(pending), controller.unresolvedIntents)

            gateway.recoverOutcome =
                DarkQuickEntryOneTapOutcome.NeedsReconfirmation(
                    pending,
                    "模板已停用或撤销一键授权，请确认是否按原请求重试",
                )
            assertIs<DarkQuickEntryOneTapOutcome.NeedsReconfirmation>(controller.recoverPendingIntent(pending))
            assertEquals(1, gateway.recoverCalls)
            assertEquals(0, gateway.reconfirmCalls)
            assertEquals(0, gateway.abandonCalls)
            assertEquals(listOf(pending), controller.unresolvedIntents)

            gateway.recoverOutcome = DarkQuickEntryOneTapOutcome.IdentityConflict(pending, "请求身份与记录不一致")
            assertIs<DarkQuickEntryOneTapOutcome.IdentityConflict>(controller.recoverPendingIntent(pending))
            assertEquals(0, gateway.reconfirmCalls)
            assertEquals(0, gateway.abandonCalls)
            assertEquals(listOf(pending), controller.unresolvedIntents)

            gateway.recheckOutcome = DarkQuickEntryOneTapRecheckOutcome.IdentityConflict(pending, "请求身份与记录不一致")
            assertIs<DarkQuickEntryOneTapRecheckOutcome.IdentityConflict>(controller.recheckIntent(pending))
            assertEquals(0, gateway.reconfirmCalls)
            assertEquals(0, gateway.abandonCalls)
            assertEquals(listOf(pending), controller.unresolvedIntents)

            gateway.recoverOutcome =
                DarkQuickEntryOneTapOutcome.Abandoned(
                    pending.copy(state = QuickEntryOneTapIntentState.FAILED_DEFINITE),
                    "已放弃这笔记录",
                )
            assertIs<DarkQuickEntryOneTapOutcome.Abandoned>(controller.recoverPendingIntent(pending))
            assertTrue(controller.unresolvedIntents.isEmpty())
            assertEquals(0, gateway.reconfirmCalls)
            assertEquals(0, gateway.abandonCalls)
            assertEquals(2, gateway.recheckCalls)
        }

    @Test
    fun recoveryCopyAndOverlaysMaskAmountsWithoutLeakingRawDigits() {
        val unknown = intent(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, amountMinor = 987_654L)
        val rawSummary = darkQuickEntryRecoverySummary(unknown, "早餐", options, masked = false)
        assertTrue(rawSummary.contains("9876.54"))
        val maskedSummary = darkQuickEntryRecoverySummary(unknown, "早餐", options, masked = true)
        val rawAmount = darkQuickEntryUnresolvedIntentAmountText(unknown, options, masked = false)
        assertTrue(rawAmount.contains("9876.54"))
        assertEquals(maskAmountText(rawAmount), darkQuickEntryUnresolvedIntentAmountText(unknown, options, masked = true))
        assertTrue(maskedSummary.contains("••••"))
        assertFalse(maskedSummary.contains("9876.54"))
        assertFalse(maskedSummary.contains("987654"))
        assertTrue(maskedSummary.contains("早餐"))
        val deletedSummary = darkQuickEntryRecoverySummary(unknown, null, options, masked = true)
        assertTrue(deletedSummary.contains("已删除的模板"))
        assertFalse(deletedSummary.contains("9876.54"))

        val unknownGuidance = darkQuickEntryRecoveryGuidance(unknown)
        assertTrue(unknownGuidance.contains("不会自动重试"))
        assertTrue(unknownGuidance.contains("按原请求重试"))
        assertTrue(unknownGuidance.contains("放弃"))
        val pendingGuidance =
            darkQuickEntryRecoveryGuidance(
                intent(QuickEntryOneTapIntentState.PENDING_DISPATCH),
                listOf(QuickEntryTemplateIssue.TEMPLATE_DISABLED),
            )
        assertTrue(pendingGuidance.contains("不会自动补写"))
        assertTrue(pendingGuidance.contains("停用"))
        assertTrue(pendingGuidance.contains("按原请求重试"))

        val semantic = darkQuickEntryUnresolvedIntentSemanticLabel(unknown, "早餐", options, masked = true)
        assertTrue(semantic.contains("处理待核查"))
        assertTrue(semantic.contains("重试或放弃"))
        assertFalse(semantic.contains("按原请求补写"))
        assertTrue(semantic.contains("••••"))
        assertFalse(semantic.contains("9876.54"))
        assertFalse(semantic.contains("987654"))

        val prefill = darkQuickEntryPrefillFromIntent(unknown)
        assertEquals(DarkEntryKind.EXPENSE, prefill.kind)
        assertEquals(accountCash, prefill.sourceAccountId)
        assertEquals(expenseCategory, prefill.categoryId)
        assertEquals(987_654L, prefill.amountMinor)
        assertEquals("CNY", prefill.currencyCode)
        assertEquals("豆浆", prefill.note)
    }

    private fun catalog(): LedgerCatalog {
        val accounts =
            listOf(
                Account(accountCash, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true, name = "现金"),
                Account(accountBank, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true, name = "银行卡"),
                Account(
                    AccountId("expense-hidden"),
                    ledgerId,
                    AccountKind.EXPENSE,
                    cny,
                    ownedByUser = false,
                    realAccount = false,
                    name = "餐饮记账",
                    active = true,
                ),
            )
        val categories =
            listOf(
                Category(CategoryId("c1-parent"), ledgerId, parentId = null, postingAccountId = null, active = true, name = "餐饮"),
                Category(
                    expenseCategory,
                    ledgerId,
                    parentId = CategoryId("c1-parent"),
                    postingAccountId = AccountId("expense-hidden"),
                    active = true,
                    kind = CategoryKind.EXPENSE,
                    name = "午饭",
                ),
            )
        return when (val result = LedgerCatalog.create(accounts, categories)) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("invalid fixture catalog")
        }
    }

    private fun template(
        id: String,
        name: String,
        kind: QuickEntryKind,
        accountId: AccountId?,
        categoryId: CategoryId?,
        amountMinor: Long?,
        note: String?,
        mode: QuickEntryExecutionMode = QuickEntryExecutionMode.PREFILL,
    ): QuickEntryTemplate =
        QuickEntryTemplate(
            ledgerId = ledgerId,
            templateId = id,
            name = name,
            entryKind = kind,
            accountId = accountId,
            toAccountId = null,
            categoryId = categoryId,
            amountMinor = amountMinor,
            currencyCode = "CNY",
            note = note,
            executionMode = mode,
            oneTapAuthorized = mode == QuickEntryExecutionMode.ONE_TAP,
            enabled = true,
            sortOrder = 0L,
            revision = 1L,
            createdAt = stamp,
            updatedAt = stamp,
        )

    private fun oneTapTemplate(): QuickEntryTemplate =
        template(
            "tpl-breakfast",
            "早餐",
            QuickEntryKind.EXPENSE,
            accountCash,
            expenseCategory,
            3_580L,
            "豆浆",
            QuickEntryExecutionMode.ONE_TAP,
        )

    private fun intent(
        state: QuickEntryOneTapIntentState,
        amountMinor: Long = 3_580L,
    ): QuickEntryOneTapIntent =
        QuickEntryOneTapIntent(
            ledgerId = ledgerId,
            intentId = "intent-1",
            templateId = "tpl-breakfast",
            requestId = RequestId("request-1"),
            entryKind = QuickEntryKind.EXPENSE,
            accountId = accountCash,
            categoryId = expenseCategory,
            amountMinor = amountMinor,
            currencyCode = "CNY",
            note = "豆浆",
            occurredAt = stamp,
            state = state,
            resultingTransactionId = null,
            createdAt = stamp,
            updatedAt = stamp,
        )

    private class FakeQuickEntryGateway(
        private val options: DarkEntryOptions,
    ) : DarkEntryGateway {
        var templatesResult: DarkQuickEntryTemplatesResult = DarkQuickEntryTemplatesResult.Loaded(emptyList())
        var unresolvedResult: DarkQuickEntryOneTapIntentsResult = DarkQuickEntryOneTapIntentsResult.Loaded(emptyList())
        var oneTapOutcome: DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("unset")
        val oneTapResponses: ArrayDeque<DarkQuickEntryOneTapOutcome> = ArrayDeque()
        var recheckOutcome: DarkQuickEntryOneTapRecheckOutcome = DarkQuickEntryOneTapRecheckOutcome.NotSupported
        var oneTapGate: CompletableDeferred<Unit>? = null
        var oneTapStarted: CompletableDeferred<Unit>? = null
        var saveCalls = 0
        var deleteCalls = 0
        var executeCalls = 0
        var recheckCalls = 0
        var recoverCalls = 0
        var reconfirmCalls = 0
        var abandonCalls = 0
        var submitCalls = 0
        var lastExpectedTemplateRevision: Long? = null
        var lastRecoveredIntentId: String? = null
        var recoverOutcome: DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("unset")
        var lastReconfirmedIntentId: String? = null
        var reconfirmOutcome: DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("unset")
        var lastAbandonedIntentId: String? = null
        var abandonOutcome: DarkQuickEntryOneTapOutcome = DarkQuickEntryOneTapOutcome.Unavailable("unset")

        fun started(): CompletableDeferred<Unit> = requireNotNull(oneTapStarted)

        override val quickEntryTemplatesAvailable: Boolean = true

        override suspend fun loadOptions(): DarkEntryOptionsResult = DarkEntryOptionsResult.Loaded(options)

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
            submitCalls += 1
            error("submit must not be called")
        }

        override suspend fun loadQuickEntryTemplates(): DarkQuickEntryTemplatesResult = templatesResult

        override suspend fun loadUnresolvedQuickEntryOneTapIntents(): DarkQuickEntryOneTapIntentsResult = unresolvedResult

        override suspend fun saveQuickEntryTemplate(
            draft: QuickEntryTemplateDraft,
            templateId: String?,
            expectedRevision: Long?,
        ): DarkQuickEntryTemplateSaveOutcome {
            saveCalls += 1
            return DarkQuickEntryTemplateSaveOutcome.Unavailable("unexpected save")
        }

        override suspend fun deleteQuickEntryTemplate(templateId: String): DarkQuickEntryTemplateMutationOutcome {
            deleteCalls += 1
            return DarkQuickEntryTemplateMutationOutcome.Unavailable("unexpected delete")
        }

        override suspend fun executeQuickEntryOneTap(
            templateId: String,
            expectedTemplateRevision: Long,
        ): DarkQuickEntryOneTapOutcome {
            executeCalls += 1
            lastExpectedTemplateRevision = expectedTemplateRevision
            oneTapStarted?.complete(Unit)
            oneTapGate?.await()
            return if (oneTapResponses.isNotEmpty()) oneTapResponses.removeFirst() else oneTapOutcome
        }

        override suspend fun recheckQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapRecheckOutcome {
            recheckCalls += 1
            return recheckOutcome
        }

        override suspend fun recoverPendingQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome {
            recoverCalls += 1
            lastRecoveredIntentId = intentId
            return recoverOutcome
        }

        override suspend fun reconfirmQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome {
            reconfirmCalls += 1
            lastReconfirmedIntentId = intentId
            return reconfirmOutcome
        }

        override suspend fun abandonQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome {
            abandonCalls += 1
            lastAbandonedIntentId = intentId
            return abandonOutcome
        }
    }
}
