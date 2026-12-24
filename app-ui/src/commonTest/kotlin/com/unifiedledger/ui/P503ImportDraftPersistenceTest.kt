package com.unifiedledger.ui

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDecisionDraft
import com.unifiedledger.application.ImportDecisionDraftClearResult
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftPort
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * D-372 batch 5: the pure persistence bridge. These tests pin the three boundaries the shared host
 * relies on — the six-shape form projection, the provider-neutral mapping key, and the landing
 * guard — without touching a database (the ledger-data migration/normalization tests own the SQL).
 */
class P503ImportDraftPersistenceTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val parseAmount = ParseManualExpenseAmount()

    @Test
    fun theRowShapeFollowsTheCandidateKindAndAResolvedRouteWins() {
        assertEquals(ImportDecisionDraftShape.ORDINARY_FLOW, importDecisionDraftShapeForRow(row(candidateKind = "ordinary_flow")))
        assertEquals(ImportDecisionDraftShape.TRANSFER_FLOW, importDecisionDraftShapeForRow(row(candidateKind = "transfer_flow")))
        assertEquals(ImportDecisionDraftShape.CREDIT_EXPENSE, importDecisionDraftShapeForRow(row(candidateKind = "credit_expense")))
        assertEquals(
            ImportDecisionDraftShape.CREDIT_EXPENSE_REFUND,
            importDecisionDraftShapeForRow(row(candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_refund")),
        )
        assertEquals(ImportDecisionDraftShape.CREDIT_REPAYMENT, importDecisionDraftShapeForRow(row(candidateKind = "credit_repayment")))
        assertEquals(ImportDecisionDraftShape.MIXED_PAYMENT, importDecisionDraftShapeForRow(row(candidateKind = "mixed_payment")))
        // A route names the repair the user already decided, so it owns the shape.
        assertEquals(
            ImportDecisionDraftShape.ORDINARY_FLOW,
            importDecisionDraftShapeForRow(row(candidateKind = "transfer_flow_missing_leg", routeKind = ImportRouteKind.ORDINARY_EXPENSE)),
        )
        assertEquals(
            ImportDecisionDraftShape.TRANSFER_FLOW,
            importDecisionDraftShapeForRow(row(candidateKind = "ordinary_flow", routeKind = ImportRouteKind.ACCOUNT_TRANSFER)),
        )
        // An unsupported row shape persists no draft rather than coercing one.
        assertNull(importDecisionDraftShapeForRow(row(candidateKind = "unknown_kind")))
    }

    @Test
    fun everyShapeRoundTripsThroughItsOwnColumns() {
        val cases =
            listOf(
                row(candidateKind = "ordinary_flow") to
                    ImportDecisionDraft(
                        categoryId = CategoryId("category-food"),
                        fundingAccountId = AccountId("asset-payment"),
                    ),
                row(candidateKind = "transfer_flow") to
                    ImportDecisionDraft(
                        fromAccountId = AccountId("asset-from"),
                        toAccountId = AccountId("asset-to"),
                    ),
                row(candidateKind = "credit_expense") to
                    ImportDecisionDraft(
                        categoryId = CategoryId("category-food"),
                        creditLiabilityAccountId = AccountId("liability-1"),
                    ),
                row(candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_refund") to
                    ImportDecisionDraft(
                        categoryId = CategoryId("category-food"),
                        creditLiabilityAccountId = AccountId("liability-1"),
                        originalTransactionId = TransactionId("tx-original"),
                    ),
                row(candidateKind = "credit_repayment") to
                    ImportDecisionDraft(
                        assetAccountId = AccountId("asset-payment"),
                        creditLiabilityAccountId = AccountId("liability-1"),
                    ),
                row(candidateKind = "mixed_payment") to
                    ImportDecisionDraft(
                        categoryId = CategoryId("category-food"),
                        assetAccountId = AccountId("asset-payment"),
                        creditLiabilityAccountId = AccountId("liability-1"),
                        assetLegAmountText = "3.00",
                        creditLegAmountText = "7.00",
                        confirmedAtText = "2026-03-15 10:00",
                    ),
            )
        cases.forEach { (reviewRow, form) ->
            val mixedPrecision = if (reviewRow.candidateKind == "mixed_payment") 2 else null
            val input = importDecisionDraftInputForRow(reviewRow, form, parseAmount, cny, mixedTargetPrecision = mixedPrecision)
            assertEquals(input, importDecisionDraftInputForRow(reviewRow, form, parseAmount, cny, mixedTargetPrecision = mixedPrecision), "the projection is deterministic")
            val restored = importDecisionDraftFormForRow(reviewRow, requireNotNull(input), reviewRow.currencyPrecision)
            assertEquals(form, restored, "shape ${input?.shape} round-trips")
        }
    }

    @Test
    fun aPartialMixedDraftWithUnparsableLegRefusesTheWholeSave() {
        val mixed = row(candidateKind = "mixed_payment")
        val unparsableForm =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-payment"),
                creditLiabilityAccountId = AccountId("liability-1"),
                assetLegAmountText = "3.00",
                // Not a number yet: a non-blank leg that cannot parse must refuse the whole save
                // instead of overwriting the stored amount with null.
                creditLegAmountText = "7,",
            )
        assertNull(importDecisionDraftInputForRow(mixed, unparsableForm, parseAmount, cny, mixedTargetPrecision = 2))
        assertEquals(
            IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE,
            importDecisionDraftMixedLegError(mixed, unparsableForm, parseAmount, cny, 2),
        )
        val plan = planLegacyImportDecisionDraftSave(mixed, unparsableForm, parseAmount, cny, 2)
        assertTrue(plan is ImportLegacyDraftSavePlan.Invalid)

        // A blank leg is still legal decision data and keeps the other exact leg.
        val blankLegForm =
            unparsableForm.copy(
                assetLegAmountText = "3.00",
                creditLegAmountText = "",
            )
        val input = importDecisionDraftInputForRow(mixed, blankLegForm, parseAmount, cny, mixedTargetPrecision = 2)
        assertEquals(300L, input?.assetLegMinor)
        assertNull(input?.creditLegMinor)
        // The rest of the edit is still there, so the task remains recoverable.
        assertEquals(CategoryId("category-food"), input?.categoryId)
    }

    @Test
    fun aRestoreOfAnotherShapeIsIgnoredInsteadOfCoerced() {
        val ordinary = row(candidateKind = "ordinary_flow")
        val transferInput = ImportDecisionDraftInput(ImportDecisionDraftShape.TRANSFER_FLOW, fromAccountId = AccountId("a"), toAccountId = AccountId("b"))
        assertNull(importDecisionDraftFormForRow(ordinary, transferInput, 2))
    }

    @Test
    fun theMappingKeyIsProviderNeutralAndDirectionSpecific() {
        val expense = row(candidateKind = "ordinary_flow", directionToken = "out", statusToken = "settled")
        val key = importMappingSemanticKey(expense, ImportMappingDimension.EXPENSE_CATEGORY)
        assertEquals("ordinary_expense_category|direction=out|funding=settled|verified", key)
        // No personal or provider-specific value leaks into a reusable key.
        listOf(expense.sourceInputRef, expense.contentHash, expense.candidateId.value).forEach { privateValue ->
            assertFalse(requireNotNull(key).contains(privateValue))
        }
        // The same shape key is stable regardless of candidate/session identity.
        assertEquals(key, importMappingSemanticKey(expense.copy(candidateId = ImportCandidateId("other"), sourceInputRef = "pick-other"), ImportMappingDimension.EXPENSE_CATEGORY))
        // A category family never crosses the fund direction.
        assertNull(importMappingSemanticKey(expense, ImportMappingDimension.INCOME_CATEGORY))
        assertNull(importMappingSemanticKey(expense.copy(directionToken = "in"), ImportMappingDimension.EXPENSE_CATEGORY))
        assertEquals(
            "ordinary_income_category|direction=in|funding=settled|verified",
            importMappingSemanticKey(expense.copy(directionToken = "in"), ImportMappingDimension.INCOME_CATEGORY),
        )
        // An unproven status is marked unverified, never silently treated as settled.
        assertTrue(requireNotNull(importMappingSemanticKey(expense.copy(statusToken = null), ImportMappingDimension.FUNDING_ACCOUNT)).endsWith("|unverified"))
    }

    @Test
    fun aMappingFillsOnlyEmptyFieldsAndNeverOverwritesAnEdit() {
        val reviewRow = row(candidateKind = "ordinary_flow", directionToken = "out", statusToken = "settled")
        val key = requireNotNull(importMappingSemanticKey(reviewRow, ImportMappingDimension.FUNDING_ACCOUNT))
        val mapping = ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, key, accountId = AccountId("asset-remembered"), updatedAt = "2026-12-03T09:00:00+08:00")

        val empty = ImportDecisionDraft(categoryId = CategoryId("category-food"))
        assertEquals(AccountId("asset-remembered"), applyImportMappingToDraft(reviewRow, empty, mapping).fundingAccountId)

        // A user-typed funding account always wins.
        val edited = ImportDecisionDraft(categoryId = CategoryId("category-food"), fundingAccountId = AccountId("asset-typed"))
        assertEquals(AccountId("asset-typed"), applyImportMappingToDraft(reviewRow, edited, mapping).fundingAccountId)

        // A key from another family does not apply.
        val foreign = mapping.copy(semanticKey = "something-else")
        assertNull(applyImportMappingToDraft(reviewRow, empty, foreign).fundingAccountId)

        // A category mapping fills only the category, and only on the matching dimension.
        val categoryKey = requireNotNull(importMappingSemanticKey(reviewRow, ImportMappingDimension.EXPENSE_CATEGORY))
        val categoryMapping = ImportMappingRecord(ImportMappingDimension.EXPENSE_CATEGORY, categoryKey, categoryId = CategoryId("category-remembered"), updatedAt = "2026-12-03T09:00:00+08:00")
        val categoryEmpty = ImportDecisionDraft(fundingAccountId = AccountId("asset-typed"))
        val filled = applyImportMappingToDraft(reviewRow, categoryEmpty, categoryMapping)
        assertEquals(CategoryId("category-remembered"), filled.categoryId)
        assertEquals(AccountId("asset-typed"), filled.fundingAccountId, "a category mapping never invents an account")
        // An already-edited category is never overwritten.
        assertEquals(CategoryId("category-food"), applyImportMappingToDraft(reviewRow, empty, categoryMapping).categoryId)
    }

    @Test
    fun aLateDraftResultNeedsTheSameLedgerGenerationAndDetailEpoch() {
        val ticket = ImportDraftPersistenceTicket(LedgerId("ledger-a"), ImportCandidateId("candidate-a"), generation = 7, detailEpoch = 3, expectedRevision = 3)
        assertTrue(importDraftResultMayLand(ticket, LedgerId("ledger-a"), 7, 3, generationIsCurrent = true, candidateStillShown = true))
        assertFalse(importDraftResultMayLand(ticket, LedgerId("ledger-b"), 7, 3, generationIsCurrent = true, candidateStillShown = true))
        assertFalse(importDraftResultMayLand(ticket, LedgerId("ledger-a"), 8, 3, generationIsCurrent = true, candidateStillShown = true))
        // A→B→A: the later A has a new epoch, so the first A's result is discarded.
        assertFalse(importDraftResultMayLand(ticket, LedgerId("ledger-a"), 7, 4, generationIsCurrent = true, candidateStillShown = true))
        assertFalse(importDraftResultMayLand(ticket, LedgerId("ledger-a"), 7, 3, generationIsCurrent = false, candidateStillShown = true))
        assertFalse(importDraftResultMayLand(ticket, LedgerId("ledger-a"), 7, 3, generationIsCurrent = true, candidateStillShown = false))
        assertFalse(importDraftResultMayLand(ticket.copy(generation = null), LedgerId("ledger-a"), null, 3, generationIsCurrent = true, candidateStillShown = true))
    }

    @Test
    fun aFailedSaveKeepsTheEditableForm() {
        assertFalse(importDraftFailureKeepsForm(ImportDecisionDraftWriteResult.Saved(2L)))
        listOf(
            ImportDecisionDraftWriteResult.CandidateNotFound,
            ImportDecisionDraftWriteResult.StrayField,
            ImportDecisionDraftWriteResult.RevisionConflict,
            ImportDecisionDraftWriteResult.AmountInvalid,
        ).forEach { failure ->
            assertTrue(importDraftFailureKeepsForm(failure), "$failure must leave the fields recoverable")
        }
    }

    @Test
    fun onlyAnAvailableMappingTargetFillsABlankField() {
        val reviewRow = row(candidateKind = "ordinary_flow", directionToken = "out", statusToken = "settled")
        val key = requireNotNull(importMappingSemanticKey(reviewRow, ImportMappingDimension.FUNDING_ACCOUNT))
        val mapping = ImportMappingRecord(ImportMappingDimension.FUNDING_ACCOUNT, key, accountId = AccountId("asset-remembered"), updatedAt = "2026-12-03T09:00:00+08:00")

        // The remembered account no longer exists in the current catalog: the blank stays blank.
        val unavailable = applyImportMappingToDraft(reviewRow, ImportDecisionDraft(), mapping, accountAllowed = { false })
        assertNull(unavailable.fundingAccountId)

        // Available and blank: it fills.
        val available = applyImportMappingToDraft(reviewRow, ImportDecisionDraft(), mapping, accountAllowed = { it == AccountId("asset-remembered") })
        assertEquals(AccountId("asset-remembered"), available.fundingAccountId)

        // Already filled by the user: unchanged even when available.
        val filled =
            applyImportMappingToDraft(
                reviewRow,
                ImportDecisionDraft(fundingAccountId = AccountId("asset-typed")),
                mapping,
                accountAllowed = { true },
            )
        assertEquals(AccountId("asset-typed"), filled.fundingAccountId)
    }

    @Test
    fun aRememberPlanIsOneDefiniteListAndOneInvalidFamilyDiscardsBoth() {
        val expense = row(candidateKind = "ordinary_flow", directionToken = "out")
        val both =
            planImportMappingRemember(
                row = expense,
                request = ImportMappingRememberRequest(AccountId("asset-a"), CategoryId("category-out")),
                updatedAt = "2026-12-03T09:00:00+08:00",
                assetAccountAllowed = { it == AccountId("asset-a") },
                expenseCategoryAllowed = { it == CategoryId("category-out") },
                incomeCategoryAllowed = { false },
            )
        assertFalse(both.invalidRequested)
        assertEquals(2, both.records.size)
        assertEquals(
            setOf(ImportMappingDimension.FUNDING_ACCOUNT, ImportMappingDimension.EXPENSE_CATEGORY),
            both.records.map { it.dimension }.toSet(),
        )
        assertTrue(both.records.all { it.updatedAt == "2026-12-03T09:00:00+08:00" })

        // The user asked for two families; one is no longer valid -> NOTHING may be written.
        val oneBad =
            planImportMappingRemember(
                row = expense,
                request = ImportMappingRememberRequest(AccountId("asset-a"), CategoryId("category-gone")),
                updatedAt = "t",
                assetAccountAllowed = { true },
                expenseCategoryAllowed = { false },
                incomeCategoryAllowed = { false },
            )
        assertTrue(oneBad.invalidRequested)
        assertTrue(oneBad.records.isEmpty())

        // A single valid family still produces exactly one record.
        val single =
            planImportMappingRemember(
                row = expense,
                request = ImportMappingRememberRequest(fundingAccountId = AccountId("asset-a")),
                updatedAt = "t",
                assetAccountAllowed = { it == AccountId("asset-a") },
                expenseCategoryAllowed = { false },
                incomeCategoryAllowed = { false },
            )
        assertFalse(single.invalidRequested)
        assertEquals(1, single.records.size)
        assertEquals(ImportMappingDimension.FUNDING_ACCOUNT, single.records.single().dimension)
    }

    @Test
    fun aRememberPlanKeepsTheIncomeAndExpenseCategorySetsApart() {
        val income = row(candidateKind = "ordinary_flow", directionToken = "in")
        // The id is valid only in the EXPENSE set; an income row must not consume it.
        val crossUsed =
            planImportMappingRemember(
                row = income,
                request = ImportMappingRememberRequest(categoryId = CategoryId("category-in")),
                updatedAt = "t",
                assetAccountAllowed = { false },
                expenseCategoryAllowed = { true },
                incomeCategoryAllowed = { false },
            )
        assertTrue(crossUsed.invalidRequested)
        assertTrue(crossUsed.records.isEmpty())

        val validIncome =
            planImportMappingRemember(
                row = income,
                request = ImportMappingRememberRequest(categoryId = CategoryId("category-in")),
                updatedAt = "t",
                assetAccountAllowed = { false },
                expenseCategoryAllowed = { true },
                incomeCategoryAllowed = { it == CategoryId("category-in") },
            )
        assertFalse(validIncome.invalidRequested)
        assertEquals(ImportMappingDimension.INCOME_CATEGORY, validIncome.records.single().dimension)
    }

    @Test
    fun aPersistedExplicitSelectionBeatsTheDefaultButNeverADuplicate() {
        val defaultSelected = row(candidateKind = "ordinary_flow").copy(sessionDefaultSelected = true, sessionSelectedOverride = null)
        assertTrue(importReviewRowSelectedByDefault(defaultSelected), "an untouched default still seeds")

        val explicitlyOff = defaultSelected.copy(sessionSelectedOverride = false)
        assertFalse(importReviewRowSelectedByDefault(explicitlyOff), "an explicit deselection is not the default")

        val explicitlyOn = defaultSelected.copy(sessionDefaultSelected = false, sessionSelectedOverride = true)
        assertTrue(importReviewRowSelectedByDefault(explicitlyOn), "an explicit selection survives a reopen")

        val blocked = explicitlyOn.copy(duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE)
        assertFalse(importReviewRowSelectedByDefault(blocked), "the duplicate authority still wins over an override")
    }

    @Test
    fun mixedDraftPrecisionMarkerIsExplicitAndLegacyAmbiguousStaysUnparsed() {
        val mixed =
            row(candidateKind = "mixed_payment").copy(
                amountMinor = 100L,
                currencyPrecision = 1,
            )
        val form =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-payment"),
                creditLiabilityAccountId = AccountId("liability-1"),
                assetLegAmountText = "0.40",
                creditLegAmountText = "0.60",
            )
        val input =
            requireNotNull(
                importDecisionDraftInputForRow(
                    mixed,
                    form,
                    parseAmount,
                    CurrencyUnit("CNY", 1),
                    mixedTargetPrecision = 2,
                ),
            )
        assertEquals(40L, input.assetLegMinor)
        assertEquals(60L, input.creditLegMinor)
        assertTrue(input.explicitConfirmedAt?.startsWith("ULMP1:2:") == true)
        assertEquals(2, decodeDraftConfirmedAt(input.explicitConfirmedAt).second)

        val restored = requireNotNull(restoreImportDecisionDraftForm(mixed, input, 2))
        assertEquals("0.40", restored.assetLegAmountText)
        assertEquals("0.60", restored.creditLegAmountText)

        // Untagged legacy drafts under mismatched precisions are ambiguous and stay unparsed.
        val legacy = input.copy(explicitConfirmedAt = "2026-03-15 10:00")
        val legacyForm = requireNotNull(restoreImportDecisionDraftForm(mixed, legacy, 2))
        assertEquals("", legacyForm.assetLegAmountText)
        assertEquals("", legacyForm.creditLegAmountText)
        assertEquals("2026-03-15 10:00", legacyForm.confirmedAtText)

        // Same-precision legacy drafts remain readable at that precision.
        val samePrecision = row(candidateKind = "mixed_payment")
        val sameLegacy =
            ImportDecisionDraftInput(
                shape = ImportDecisionDraftShape.MIXED_PAYMENT,
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-payment"),
                creditLiabilityAccountId = AccountId("liability-1"),
                assetLegMinor = 40L,
                creditLegMinor = 60L,
                explicitConfirmedAt = "2026-03-15 10:00",
            )
        val sameLegacyForm = requireNotNull(restoreImportDecisionDraftForm(samePrecision, sameLegacy, 2))
        assertEquals("0.40", sameLegacyForm.assetLegAmountText)
        assertEquals("0.60", sameLegacyForm.creditLegAmountText)
        assertEquals("2026-03-15 10:00", sameLegacyForm.confirmedAtText)
    }

    @Test
    fun bijectiveConfirmedAtEncodingNeverConfusesUserTextWithPrecisionMetadata() {
        val samePrecision = row(candidateKind = "mixed_payment")
        val sameForm =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-payment"),
                creditLiabilityAccountId = AccountId("liability-1"),
                assetLegAmountText = "4.00",
                creditLegAmountText = "6.00",
                confirmedAtText = "2026-12-22T10:00:00Z|#mpPrec=1",
            )
        val sameInput =
            requireNotNull(
                importDecisionDraftInputForRow(
                    samePrecision,
                    sameForm,
                    parseAmount,
                    cny,
                    mixedTargetPrecision = 2,
                ),
            )
        assertEquals(400L, sameInput.assetLegMinor)
        assertEquals(600L, sameInput.creditLegMinor)
        assertEquals("2026-12-22T10:00:00Z|#mpPrec=1", sameInput.explicitConfirmedAt)
        val sameDecoded = decodeDraftConfirmedAt(sameInput.explicitConfirmedAt)
        assertEquals("2026-12-22T10:00:00Z|#mpPrec=1", sameDecoded.first)
        assertNull(sameDecoded.second)
        val sameRestored = requireNotNull(restoreImportDecisionDraftForm(samePrecision, sameInput, 2))
        assertEquals("2026-12-22T10:00:00Z|#mpPrec=1", sameRestored.confirmedAtText)
        assertEquals("4.00", sameRestored.assetLegAmountText)
        assertEquals("6.00", sameRestored.creditLegAmountText)

        // Reserved-prefix user text is escaped and restored verbatim, never parsed as metadata.
        listOf("ULMP1:fake", "ULMP1:2:fake", "ULMP1E:fake").forEach { userText ->
            val form = sameForm.copy(confirmedAtText = userText)
            val input =
                requireNotNull(
                    importDecisionDraftInputForRow(
                        samePrecision,
                        form,
                        parseAmount,
                        cny,
                        mixedTargetPrecision = 2,
                    ),
                )
            assertNull(decodeDraftConfirmedAt(input.explicitConfirmedAt).second)
            assertEquals(userText, decodeDraftConfirmedAt(input.explicitConfirmedAt).first)
            val restored = requireNotNull(restoreImportDecisionDraftForm(samePrecision, input, 2))
            assertEquals(userText, restored.confirmedAtText)
            assertEquals("4.00", restored.assetLegAmountText)
            assertEquals("6.00", restored.creditLegAmountText)
        }

        // Cross-precision metadata keeps the user text intact and round-trips exact leg minors.
        val crossSource = row(candidateKind = "mixed_payment").copy(amountMinor = 100L, currencyPrecision = 1)
        val crossForm =
            sameForm.copy(
                assetLegAmountText = "0.40",
                creditLegAmountText = "0.60",
                confirmedAtText = "2026-12-22T10:00:00Z|#mpPrec=1",
            )
        val crossInput =
            requireNotNull(
                importDecisionDraftInputForRow(
                    crossSource,
                    crossForm,
                    parseAmount,
                    CurrencyUnit("CNY", 1),
                    mixedTargetPrecision = 2,
                ),
            )
        assertEquals(40L, crossInput.assetLegMinor)
        assertEquals(60L, crossInput.creditLegMinor)
        assertEquals(2, decodeDraftConfirmedAt(crossInput.explicitConfirmedAt).second)
        assertEquals("2026-12-22T10:00:00Z|#mpPrec=1", decodeDraftConfirmedAt(crossInput.explicitConfirmedAt).first)
        val crossRestored = requireNotNull(restoreImportDecisionDraftForm(crossSource, crossInput, 2))
        assertEquals("0.40", crossRestored.assetLegAmountText)
        assertEquals("0.60", crossRestored.creditLegAmountText)
        assertEquals("2026-12-22T10:00:00Z|#mpPrec=1", crossRestored.confirmedAtText)

        // Blank confirmedAt with precision metadata still decodes to a blank text.
        val blankEncoded = encodeDraftConfirmedAt("", 2)
        assertEquals("", decodeDraftConfirmedAt(blankEncoded).first)
        assertEquals(2, decodeDraftConfirmedAt(blankEncoded).second)
        val blankRestored =
            requireNotNull(
                restoreImportDecisionDraftForm(
                    crossSource,
                    crossInput.copy(explicitConfirmedAt = blankEncoded),
                    2,
                ),
            )
        assertEquals("", blankRestored.confirmedAtText)
    }

    @Test
    fun legacyMixedPrecisionMismatchRefusesDraftSaveAndPreservesPriorDraft() {
        val mixed = row(candidateKind = "mixed_payment").copy(currencyPrecision = 2)
        val form =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-payment"),
                creditLiabilityAccountId = AccountId("liability-1"),
                assetLegAmountText = "4.05",
                creditLegAmountText = "5.95",
            )
        val snapshot =
            CatalogSnapshotView(
                catalogVersion = 1L,
                manageableAccounts =
                    listOf(
                        ManageableAccountView(AccountId("asset-payment"), "现金", AccountKind.ASSET, CurrencyUnit("CNY", 1), true, null),
                        ManageableAccountView(AccountId("liability-1"), "信用卡", AccountKind.LIABILITY, CurrencyUnit("CNY", 1), true, null),
                    ),
                categories = emptyList(),
            )
        val snapshotPlan =
            legacyImportDraftSavePlan(
                snapshot = snapshot,
                catalog = null,
                row = mixed,
                form = form,
                parseAmount = parseAmount,
                currency = CurrencyUnit("CNY", 2),
            )
        assertTrue(snapshotPlan is ImportLegacyDraftSavePlan.Invalid)
        assertEquals(
            IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE,
            (snapshotPlan as ImportLegacyDraftSavePlan.Invalid).message,
        )

        // The prior stored draft is never overwritten because no Ready input was produced.
        val priorInput =
            ImportDecisionDraftInput(
                shape = ImportDecisionDraftShape.MIXED_PAYMENT,
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-payment"),
                creditLiabilityAccountId = AccountId("liability-1"),
                assetLegMinor = 405L,
                creditLegMinor = 595L,
                explicitConfirmedAt = "2026-12-17T04:00:00Z",
            )
        val priorDraft =
            ImportDecisionDraft(
                candidateId = mixed.candidateId,
                input = priorInput,
                revision = 7L,
                updatedAt = "2026-12-17T04:00:00Z",
            )
        val port = RecordingImportDecisionDraftPort(mapOf(mixed.candidateId to priorDraft))
        val facade = facadeWithRecordingDraftPort(port, snapshot)
        val facadePlan =
            legacyImportDraftSavePlan(
                facade = facade,
                row = mixed,
                form = form,
                parseAmount = parseAmount,
                currency = cny,
            )
        assertTrue(facadePlan is ImportLegacyDraftSavePlan.Invalid)
        assertEquals(
            IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE,
            (facadePlan as ImportLegacyDraftSavePlan.Invalid).message,
        )

        // Drive the real inline save path (plan -> lease -> write port) against a recording port:
        // the Invalid plan is refused before any write, so zero attempts are recorded and the
        // previously stored draft content stays exactly as it was.
        val owner =
            LedgerRuntimeOwner<Any>(
                openGeneration = { facade },
                closeGraph = {},
                facadeOf = { it as P503LedgerFacade },
            )
        owner.startup()
        val outcome =
            runBlocking {
                saveHigInlineImportCategoryDraft(
                    ledger = LedgerLeaseScope(owner),
                    row = mixed,
                    candidateId = mixed.candidateId,
                    draft = form,
                    expectedRevision = priorDraft.revision,
                    importDraftSaveMutex = Mutex(),
                )
            }

        val invalid = assertIs<ImportInlineDraftSaveResult.Invalid>(outcome)
        assertEquals(IMPORT_DRAFT_MIXED_LEG_PRECISION_ERROR_MESSAGE, invalid.message)
        assertTrue(port.saveAttempts.isEmpty())
        assertEquals(priorDraft, port.stored[mixed.candidateId])
        assertEquals(priorInput, port.stored.getValue(mixed.candidateId).input)
    }

    private fun row(
        candidateKind: String,
        directionToken: String? = "out",
        statusToken: String? = "settled",
        paymentProfileVariant: String? = null,
        routeKind: ImportRouteKind? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId("candidate-a"),
            candidateKind = candidateKind,
            sourceInputRef = "pick-session-a",
            amountMinor = 1_000L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = directionToken,
            statusToken = statusToken,
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_INCOMPLETE,
            contentHash = "hash-candidate-a",
            candidateStatus = if (routeKind == null) "pending_confirmation" else "incomplete",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null,
            paymentProfileVariant = paymentProfileVariant,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionDefaultSelected = true,
            sessionSelectedOverride = null,
            sessionRecordOrdinal = 0,
            route =
                routeKind?.let {
                    ImportRouteProjection(
                        sequence = 1,
                        kind = it,
                        categoryId = "category-food",
                        fundingAccountId = "asset-payment",
                        fromAccountId = null,
                        toAccountId = null,
                        reviewFlags = null,
                    )
                },
        )

    private fun facadeWithRecordingDraftPort(
        port: ImportDecisionDraftPort,
        snapshot: CatalogSnapshotView,
    ): P503LedgerFacade {
        val ledgerId = LedgerId("ledger-local-test")
        val currency = CurrencyUnit("CNY", 2)
        val catalog = (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
        val readPort =
            object : LedgerCurrentStateReadPort {
                override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

                override fun findManualExpenseByRequest(
                    ledgerId: LedgerId,
                    requestId: RequestId,
                ): ManualExpenseCommitRecord? = null

                override fun findManualExpenseByReceipt(
                    ledgerId: LedgerId,
                    receipt: ConfirmedExpenseReceipt,
                ): ManualExpenseCommitRecord? = null

                override fun findManualIncomeByRequest(
                    ledgerId: LedgerId,
                    requestId: RequestId,
                ): ManualIncomeCommitRecord? = null

                override fun findManualIncomeByReceipt(
                    ledgerId: LedgerId,
                    receipt: ConfirmedIncomeReceipt,
                ): ManualIncomeCommitRecord? = null

                override fun findManualTransferByRequest(
                    ledgerId: LedgerId,
                    requestId: RequestId,
                ): ManualTransferCommitRecord? = null

                override fun findManualTransferByReceipt(
                    ledgerId: LedgerId,
                    receipt: ConfirmedTransferReceipt,
                ): ManualTransferCommitRecord? = null
            }
        val resolver = ResolveManualExpenseCommitStatus(readPort)
        val tracker =
            CommitOnceInvocationTracker(
                ConfirmedManualExpenseCommitPort { _, _, _, _ ->
                    ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
                },
            )
        val executeConfirmed =
            ExecuteConfirmedManualExpense(
                tracker,
                ConfirmedManualExpenseIdSource { error("draft port test must not mint a commit id") },
                ConfirmedExpenseTransactionFactory { _, _ -> error("draft port test must not build a transaction") },
            )
        val executeSave = ExecuteManualExpenseSave(executeConfirmed)
        val submission = ExecuteManualExpenseSubmission(executeSave, tracker, resolver)
        return P503LedgerFacade(
            ledgerId = ledgerId,
            currency = currency,
            catalog = catalog,
            parseAmount = ParseManualExpenseAmount(),
            baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
            baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledgerId, catalog),
            resolveCommitStatus = resolver,
            submitExpense = submission,
            requestIdSource = ManualExpenseRequestIdSource { RequestId("request-draft-port-test") },
            ledgerClock = LedgerClock { Clock.System.now() },
            baseSummarizeActivity = SummarizeLedgerActivity(catalog),
            importDecisionDraft = port,
            catalogSnapshot = { snapshot },
        )
    }

    private class RecordingImportDecisionDraftPort(
        initial: Map<ImportCandidateId, ImportDecisionDraft>,
    ) : ImportDecisionDraftPort {
        val stored: MutableMap<ImportCandidateId, ImportDecisionDraft> = initial.toMutableMap()
        val saveAttempts: MutableList<Pair<ImportCandidateId, ImportDecisionDraftInput>> = mutableListOf()

        override fun load(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
        ): ImportDecisionDraftReadResult = stored[candidateId]?.let { ImportDecisionDraftReadResult.Found(it) } ?: ImportDecisionDraftReadResult.Absent

        override fun save(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
            input: ImportDecisionDraftInput,
            expectedRevision: Long?,
            updatedAt: String,
        ): ImportDecisionDraftWriteResult {
            saveAttempts += candidateId to input
            val revision = (stored[candidateId]?.revision ?: 0L) + 1L
            stored[candidateId] =
                ImportDecisionDraft(
                    candidateId = candidateId,
                    input = input,
                    revision = revision,
                    updatedAt = updatedAt,
                )
            return ImportDecisionDraftWriteResult.Saved(revision)
        }

        override fun clear(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
            expectedRevision: Long,
        ): ImportDecisionDraftClearResult {
            val existing = stored[candidateId] ?: return ImportDecisionDraftClearResult.Absent
            if (existing.revision != expectedRevision) return ImportDecisionDraftClearResult.RevisionConflict
            stored.remove(candidateId)
            return ImportDecisionDraftClearResult.Cleared
        }
    }
}
