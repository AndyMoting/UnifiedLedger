package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
            val input = importDecisionDraftInputForRow(reviewRow, form, parseAmount, cny)
            assertEquals(input, importDecisionDraftInputForRow(reviewRow, form, parseAmount, cny), "the projection is deterministic")
            val restored = importDecisionDraftFormForRow(reviewRow, requireNotNull(input), reviewRow.currencyPrecision)
            assertEquals(form, restored, "shape ${input?.shape} round-trips")
        }
    }

    @Test
    fun aPartialMixedDraftKeepsTheTypedLegAndNeverInventsAnother() {
        val mixed = row(candidateKind = "mixed_payment")
        val input =
            importDecisionDraftInputForRow(
                mixed,
                ImportDecisionDraft(
                    categoryId = CategoryId("category-food"),
                    assetAccountId = AccountId("asset-payment"),
                    creditLiabilityAccountId = AccountId("liability-1"),
                    assetLegAmountText = "3.00",
                    // Not a number yet: a half-typed leg must persist as absent, not as a guess.
                    creditLegAmountText = "7,",
                ),
                parseAmount,
                cny,
            )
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
}
