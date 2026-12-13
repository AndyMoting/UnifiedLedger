package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.normalizeImportMerchantKey
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-376 batch 2: the pure preview prefill.
 *
 * Every test names the priority level it exercises: user edit > stored route/draft > merchant
 * memory > legacy `import_mapping` > standard fallback. The negative legs pin the protections —
 * an untouched user edit is never rewritten, a direction mismatch never crosses expense/income,
 * a target the current catalog dropped falls to the next level, and a transfer's unknown second
 * leg is never invented.
 */
class D376ImportPreviewPrefillTest {
    private val accountMapped = AccountId("account-mapped")
    private val accountLegacy = AccountId("account-legacy")
    private val accountOther = AccountId("account-other")
    private val accountFallback = AccountId("account-fallback")
    private val categoryExisting = CategoryId("category-existing")
    private val categorySaved = CategoryId("category-saved")
    private val categoryMerchant = CategoryId("category-merchant")
    private val categoryLegacy = CategoryId("category-legacy")
    private val categoryOtherExpense = CategoryId("category-other-expense")
    private val categoryOtherIncome = CategoryId("category-other-income")
    private val categoryRedPacketExpense = CategoryId("category-red-packet-expense")
    private val categoryRedPacketIncome = CategoryId("category-red-packet-income")

    @Test
    fun merchantKeyNormalizationUsesCounterpartyThenItemAndRejectsPlaceholders() {
        assertEquals(
            "某 商户",
            normalizeImportMerchantKey(ImportReadableFields(counterpartyText = "  某   商户  ")),
        )
        assertEquals(
            "item name",
            normalizeImportMerchantKey(ImportReadableFields(counterpartyText = "/", itemText = "Item   Name")),
        )
        assertNull(normalizeImportMerchantKey(ImportReadableFields(counterpartyText = "  ", itemText = "/")))
        assertNull(normalizeImportMerchantKey(null))
    }

    @Test
    fun existingDraftBeatsMerchantMemoryLegacyAndFallback() {
        val row = ordinaryRow("candidate-1")
        val drafts =
            prefill(
                rows = listOf(row),
                existingDrafts = mapOf(row.candidateId to ImportDecisionDraft(categoryId = categoryExisting)),
                merchantCategories = mapOf("某商户" to categoryMerchant),
                legacyMappings = listOf(expenseMapping(categoryLegacy)),
            )

        assertEquals(categoryExisting, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun savedDraftBeatsMerchantMemory() {
        val row = ordinaryRow("candidate-1")
        val drafts =
            prefill(
                rows = listOf(row),
                savedDrafts = mapOf(row.candidateId to ImportDecisionDraft(categoryId = categorySaved)),
                merchantCategories = mapOf("某商户" to categoryMerchant),
            )

        assertEquals(categorySaved, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun merchantMemoryBeatsLegacyMapping() {
        val row = ordinaryRow("candidate-1")
        val drafts =
            prefill(
                rows = listOf(row),
                merchantCategories = mapOf("某商户" to categoryMerchant),
                legacyMappings = listOf(expenseMapping(categoryLegacy)),
            )

        assertEquals(categoryMerchant, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun legacyMappingBeatsTheFallbackCategory() {
        val row = ordinaryRow("candidate-1")
        val drafts =
            prefill(
                rows = listOf(row),
                legacyMappings = listOf(expenseMapping(categoryLegacy)),
            )

        assertEquals(categoryLegacy, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun theFallbackCategoryIsTheLastResort() {
        val row = ordinaryRow("candidate-1")
        val drafts = prefill(rows = listOf(row))

        assertEquals(categoryOtherExpense, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun aRedPacketRowPrefersTheRedPacketFallback() {
        val row = ordinaryRow("candidate-1", sessionReviewMarker = "review:wechat-red-packet")
        val drafts = prefill(rows = listOf(row))

        assertEquals(categoryRedPacketExpense, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun anIncomeRowPrefersTheIncomeRedPacketFallback() {
        val row = ordinaryRow("candidate-1", direction = "in", sessionReviewMarker = "review:red-packet")
        val drafts = prefill(rows = listOf(row))

        assertEquals(categoryRedPacketIncome, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun aHandEditedCandidateIsNeverFilledOrOverwritten() {
        val row = ordinaryRow("candidate-1")
        val kept = ImportDecisionDraft(fundingAccountId = accountLegacy)
        val drafts =
            prefill(
                rows = listOf(row),
                existingDrafts = mapOf(row.candidateId to kept),
                userEditedDraftCandidateIds = setOf(row.candidateId),
                merchantCategories = mapOf("某商户" to categoryMerchant),
            )

        assertEquals(kept, drafts.getValue(row.candidateId))
        assertNull(drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun aMereSelectionDoesNotBlockThePrefillAndIsNotRemembered() {
        val row = ordinaryRow("candidate-selected")
        // A selection toggle lives in userTouchedCandidateIds, which prefill deliberately does not
        // read: the row still receives the preview expansion.
        val drafts = prefill(rows = listOf(row), userEditedDraftCandidateIds = emptySet())

        assertEquals(categoryOtherExpense, drafts.getValue(row.candidateId).categoryId)

        // Correspondingly, a merely selected row is not a merchant-memory decision.
        val memories =
            collectUserMerchantCategoryMemories(
                rows = listOf(row),
                userEditedDraftCandidateIds = emptySet(),
                existingDrafts = mapOf(row.candidateId to ImportDecisionDraft(categoryId = categoryOtherExpense)),
                allowedExpenseCategories = setOf(categoryOtherExpense),
                allowedIncomeCategories = emptySet(),
            )
        assertTrue(memories.isEmpty())
    }

    @Test
    fun aHandEditedFallbackCategoryIsStillExcludedFromTheMerchantMemory() {
        val row = ordinaryRow("candidate-edited")
        val memories =
            collectUserMerchantCategoryMemories(
                rows = listOf(row),
                userEditedDraftCandidateIds = setOf(row.candidateId),
                existingDrafts = mapOf(row.candidateId to ImportDecisionDraft(categoryId = categoryOtherExpense)),
                allowedExpenseCategories = setOf(categoryOtherExpense),
                allowedIncomeCategories = emptySet(),
                excludedFallbackCategoryIds = setOf(categoryOtherExpense),
            )

        assertTrue(memories.isEmpty())
    }

    @Test
    fun aNoFundsRowIsNeverPrefilledOrCountedAsAFallbackNeed() {
        val row = ordinaryRow("candidate-nofunds").copy(fundingState = ImportFundingState.NO_FUNDS)
        val drafts = prefill(rows = listOf(row))

        assertTrue(row.candidateId !in drafts)
        val needs =
            requiredImportFallbackNeeds(
                rows = listOf(row),
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = emptyMap(),
                merchantCategoriesByKey = emptyMap(),
                legacyMappings = emptyList(),
                allowedExpenseCategories = setOf(categoryOtherExpense),
                allowedIncomeCategories = setOf(categoryOtherIncome),
            )
        assertFalse(needs.expenseOther)
        assertFalse(needs.incomeOther)
    }

    @Test
    fun aLinkedRefundRequestsNoIncomeFallbackCategory() {
        val row =
            ordinaryRow(
                "candidate-linked-refund",
                direction = "in",
                statusToken = com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                fundingRuleId = "wechat-refund-income-v1",
            )
        val drafts =
            prefill(
                rows = listOf(row),
                accountMappingsByKey = mapOf("method-key" to accountMapped),
                linkedRefundCandidateIds = setOf(row.candidateId),
            )

        assertEquals(accountMapped, drafts.getValue(row.candidateId).fundingAccountId)
        assertNull(drafts.getValue(row.candidateId).categoryId, "a linked refund inherits its original's category")
        val needs =
            requiredImportFallbackNeeds(
                rows = listOf(row),
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = emptyMap(),
                merchantCategoriesByKey = emptyMap(),
                legacyMappings = emptyList(),
                allowedExpenseCategories = setOf(categoryOtherExpense),
                allowedIncomeCategories = setOf(categoryOtherIncome),
                linkedRefundCandidateIds = setOf(row.candidateId),
            )
        assertFalse(needs.incomeOther)
    }

    @Test
    fun aStoredRouteKeepsTheExistingDraftAndNeverGeneratesOne() {
        val routed = ordinaryRow("candidate-routed", route = ordinaryRoute())
        val existing = ImportDecisionDraft(categoryId = categoryExisting)
        val withExisting =
            prefill(
                rows = listOf(routed),
                existingDrafts = mapOf(routed.candidateId to existing),
            )
        assertEquals(existing, withExisting.getValue(routed.candidateId))

        val withoutExisting =
            prefill(
                rows = listOf(routed),
                merchantCategories = mapOf("某商户" to categoryMerchant),
            )
        assertTrue(routed.candidateId !in withoutExisting)
    }

    @Test
    fun aDirectionMismatchNeverCrossesExpenseAndIncome() {
        val row = ordinaryRow("candidate-1", direction = "in")
        val drafts =
            prefill(
                rows = listOf(row),
                // The only remembered targets are expense-side; an income row must not cross over.
                merchantCategories = mapOf("某商户" to categoryMerchant),
                legacyMappings = listOf(expenseMapping(categoryLegacy)),
                allowedIncomeCategories = setOf(categoryOtherIncome, categoryRedPacketIncome),
            )

        assertEquals(categoryOtherIncome, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun aTargetTheCurrentCatalogDroppedFallsToTheNextLevel() {
        val row = ordinaryRow("candidate-1")
        val drafts =
            prefill(
                rows = listOf(row),
                accountMappingsByKey = mapOf("method-key" to accountMapped),
                // The mapped account and the legacy category were disabled/deleted: the allowed
                // sets exclude them, so the next level wins (legacy account, then fallback).
                legacyMappings = listOf(fundingMapping(accountLegacy), expenseMapping(categoryLegacy)),
                allowedAssetAccounts = setOf(accountLegacy),
                allowedExpenseCategories = setOf(categoryOtherExpense),
            )

        val draft = drafts.getValue(row.candidateId)
        assertEquals(accountLegacy, draft.fundingAccountId, "the deleted mapped account is skipped")
        assertEquals(categoryOtherExpense, draft.categoryId, "the deleted merchant target is skipped")
    }

    @Test
    fun creditAndMixedShapesOnlyFillTheCategory() {
        val credit = ordinaryRow("candidate-credit", kind = "credit_expense")
        val mixed = ordinaryRow("candidate-mixed", kind = "mixed_payment")
        val drafts =
            prefill(
                rows = listOf(credit, mixed),
                accountMappingsByKey = mapOf("method-key" to accountMapped),
                merchantCategories = mapOf("某商户" to categoryMerchant),
            )

        assertEquals(categoryMerchant, drafts.getValue(credit.candidateId).categoryId)
        assertNull(drafts.getValue(credit.candidateId).fundingAccountId)
        assertNull(drafts.getValue(credit.candidateId).creditLiabilityAccountId)
        assertEquals(categoryMerchant, drafts.getValue(mixed.candidateId).categoryId)
        assertEquals("", drafts.getValue(mixed.candidateId).assetLegAmountText)
        assertEquals("", drafts.getValue(mixed.candidateId).creditLegAmountText)
    }

    @Test
    fun aTwoLegTransferIsNeverGuessed() {
        val row = ordinaryRow("candidate-transfer", kind = "transfer_flow")
        val drafts =
            prefill(
                rows = listOf(row),
                accountMappingsByKey = mapOf("method-key" to accountMapped),
                merchantCategories = mapOf("某商户" to categoryMerchant),
            )

        assertTrue(row.candidateId !in drafts)
    }

    @Test
    fun aMissingLegTransferFillsBothOrdinarySlots() {
        val row = ordinaryRow("candidate-missing-leg", kind = "transfer_flow_missing_leg")
        val drafts = prefill(rows = listOf(row), accountMappingsByKey = mapOf("method-key" to accountMapped))

        assertEquals(accountMapped, drafts.getValue(row.candidateId).fundingAccountId)
    }

    @Test
    fun aRefundFallbackCandidateFillsTheDestinationAccount() {
        val row =
            ordinaryRow(
                "candidate-refund",
                direction = "in",
                statusToken = com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                fundingRuleId = "wechat-refund-income-v1",
            )
        assertTrue(com.unifiedledger.ui.importRowIsRefundFallbackCandidate(row))
        val drafts = prefill(rows = listOf(row), accountMappingsByKey = mapOf("method-key" to accountMapped))

        assertEquals(accountMapped, drafts.getValue(row.candidateId).fundingAccountId)
        assertEquals(categoryOtherIncome, drafts.getValue(row.candidateId).categoryId)
    }

    @Test
    fun fallbackNeedsOnlyCountRowsThatActuallyFallBack() {
        val fallingBack = ordinaryRow("candidate-needs", direction = "in")
        val coveredByMerchant = ordinaryRow("candidate-covered", direction = "in")
        val needs =
            requiredImportFallbackNeeds(
                rows = listOf(fallingBack, coveredByMerchant),
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = emptyMap(),
                merchantCategoriesByKey = mapOf("某商户" to categoryMerchant),
                legacyMappings = emptyList(),
                allowedExpenseCategories = setOf(categoryOtherExpense),
                allowedIncomeCategories = setOf(categoryOtherIncome),
            )

        assertTrue(needs.incomeOther)
        assertTrue(!needs.expenseOther)
        assertTrue(!needs.redPacketExpense)
        assertTrue(!needs.redPacketIncome)

        val redPacketNeeds =
            requiredImportFallbackNeeds(
                rows = listOf(ordinaryRow("candidate-red", sessionReviewMarker = "review:red-packet")),
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = emptyMap(),
                merchantCategoriesByKey = emptyMap(),
                legacyMappings = emptyList(),
                allowedExpenseCategories = setOf(categoryRedPacketExpense),
                allowedIncomeCategories = emptySet(),
            )
        assertTrue(redPacketNeeds.redPacketExpense)
        assertTrue(!redPacketNeeds.expenseOther)
    }

    @Test
    fun userMerchantMemoriesComeOnlyFromTouchedRowsWithAnAllowedDirectionMatch() {
        val touched = ordinaryRow("candidate-touched")
        val untouched = ordinaryRow("candidate-untouched")
        val memories =
            collectUserMerchantCategoryMemories(
                rows = listOf(touched, untouched),
                userEditedDraftCandidateIds = setOf(touched.candidateId),
                existingDrafts =
                    mapOf(
                        touched.candidateId to ImportDecisionDraft(categoryId = categoryMerchant),
                        untouched.candidateId to ImportDecisionDraft(categoryId = categoryLegacy),
                    ),
                allowedExpenseCategories = setOf(categoryMerchant),
                allowedIncomeCategories = emptySet(),
            )

        assertEquals(mapOf("某商户" to categoryMerchant), memories)
    }

    @Test
    fun aTouchedCategoryOutsideTheAllowedDirectionIsNotRemembered() {
        val touched = ordinaryRow("candidate-touched", direction = "in")
        val memories =
            collectUserMerchantCategoryMemories(
                rows = listOf(touched),
                userEditedDraftCandidateIds = setOf(touched.candidateId),
                existingDrafts = mapOf(touched.candidateId to ImportDecisionDraft(categoryId = categoryOtherExpense)),
                allowedExpenseCategories = setOf(categoryOtherExpense),
                allowedIncomeCategories = setOf(categoryOtherIncome),
            )

        assertTrue(memories.isEmpty())
    }

    // ---- fixtures ----

    private fun prefill(
        rows: List<ImportReviewRow>,
        existingDrafts: Map<ImportCandidateId, ImportDecisionDraft> = emptyMap(),
        userEditedDraftCandidateIds: Set<ImportCandidateId> = emptySet(),
        savedDrafts: Map<ImportCandidateId, ImportDecisionDraft> = emptyMap(),
        accountMappingsByKey: Map<String, AccountId> = emptyMap(),
        merchantCategories: Map<String, CategoryId> = emptyMap(),
        legacyMappings: List<ImportMappingRecord> = emptyList(),
        allowedAssetAccounts: Set<AccountId> = setOf(accountMapped, accountLegacy, accountFallback),
        allowedExpenseCategories: Set<CategoryId> =
            setOf(categoryExisting, categorySaved, categoryMerchant, categoryLegacy, categoryOtherExpense, categoryRedPacketExpense),
        allowedIncomeCategories: Set<CategoryId> =
            setOf(categoryMerchant, categoryLegacy, categoryOtherIncome, categoryRedPacketIncome),
        linkedRefundCandidateIds: Set<ImportCandidateId> = emptySet(),
    ): Map<ImportCandidateId, ImportDecisionDraft> =
        prefillImportReviewDrafts(
            rows = rows,
            existingDrafts = existingDrafts,
            userEditedDraftCandidateIds = userEditedDraftCandidateIds,
            savedDrafts = savedDrafts,
            accountMappingsByKey = accountMappingsByKey,
            merchantCategoriesByKey = merchantCategories,
            legacyMappings = legacyMappings,
            fallbackCategories =
                ImportFallbackCategories(
                    otherExpenseCategoryId = categoryOtherExpense,
                    otherIncomeCategoryId = categoryOtherIncome,
                    wechatRedPacketExpenseCategoryId = categoryRedPacketExpense,
                    wechatRedPacketIncomeCategoryId = categoryRedPacketIncome,
                ),
            allowedAssetAccounts = allowedAssetAccounts,
            allowedExpenseCategories = allowedExpenseCategories,
            allowedIncomeCategories = allowedIncomeCategories,
            linkedRefundCandidateIds = linkedRefundCandidateIds,
        )

    private fun expenseMapping(categoryId: CategoryId): ImportMappingRecord =
        ImportMappingRecord(
            dimension = ImportMappingDimension.EXPENSE_CATEGORY,
            semanticKey = legacySemanticKey("ordinary_expense_category", "out"),
            categoryId = categoryId,
            updatedAt = "2026-12-14T00:00:00Z",
        )

    private fun fundingMapping(accountId: AccountId): ImportMappingRecord =
        ImportMappingRecord(
            dimension = ImportMappingDimension.FUNDING_ACCOUNT,
            semanticKey = legacySemanticKey("funding_account", "out"),
            accountId = accountId,
            updatedAt = "2026-12-14T00:00:00Z",
        )

    private fun legacySemanticKey(
        family: String,
        direction: String,
    ): String = "$family|direction=$direction|funding=settled|unverified"

    private fun ordinaryRow(
        candidateId: String,
        kind: String = "ordinary_flow",
        direction: String = "out",
        route: ImportRouteProjection? = null,
        sessionReviewMarker: String? = null,
        statusToken: String = "trade_success",
        fundingRuleId: String? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = kind,
            sourceInputRef = "pick-preview",
            amountMinor = 1_234L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-12-14T00:00:00Z",
            directionToken = direction,
            statusToken = statusToken,
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:$candidateId",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null as ImportDuplicateStatus?,
            paymentProfileVariant = if (kind == "credit_expense" || kind == "mixed_payment") "credit_expense_refund" else null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            route = route,
            sessionReviewMarker = sessionReviewMarker,
            fundingRuleId = fundingRuleId,
            readableFields =
                ImportReadableFields(
                    counterpartyText = "某商户",
                    itemText = "某商品",
                    paymentMethodText = "某支付方式",
                    accountLinkKey = "method-key",
                ),
        )

    private fun ordinaryRoute(): ImportRouteProjection =
        ImportRouteProjection(
            sequence = 1,
            kind = ImportRouteKind.ORDINARY_EXPENSE,
            categoryId = categoryExisting.value,
            fundingAccountId = accountMapped.value,
            fromAccountId = null,
            toAccountId = null,
            reviewFlags = null,
        )
}
