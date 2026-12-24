package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkMixedPaymentSplitError
import com.unifiedledger.ui.shell.darkDecisionFieldsFor
import com.unifiedledger.ui.shell.darkDecisionMixedSplit
import com.unifiedledger.ui.shell.darkEvaluateMixedPaymentSplit
import com.unifiedledger.ui.shell.darkLegAmountText
import com.unifiedledger.ui.shell.darkMixedLegsMatchTotal
import com.unifiedledger.ui.shell.darkParseExactMinorAmount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportDecisionInputTest {
    private val categoryId = CategoryId("cat-food")
    private val assetId = AccountId("acc-asset")
    private val creditId = AccountId("acc-credit")

    private fun row(
        id: String,
        candidateKind: String,
        paymentProfileVariant: String? = null,
        amountMinor: Long = 3_580L,
        currencyPrecision: Int = 2,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(id),
            candidateKind = candidateKind,
            sourceInputRef = "sess",
            amountMinor = amountMinor,
            currencyCode = "CNY",
            currencyPrecision = currencyPrecision,
            occurredAt = "2026-12-16T02:00:00Z",
            directionToken = "out",
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:$id",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null,
            paymentProfileVariant = paymentProfileVariant,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    @Test
    fun exactDecimalParserAcceptsOnlyNonNegativeExactDecimalsAtPrecision() {
        assertEquals(3_580L, darkParseExactMinorAmount("35.80", 2))
        assertEquals(3_580L, darkParseExactMinorAmount("35.8", 2))
        assertEquals(3_580L, darkParseExactMinorAmount("35.800", 2))
        assertEquals(0L, darkParseExactMinorAmount("0", 2))
        assertEquals(0L, darkParseExactMinorAmount("0.00", 2))
        assertEquals(1_234L, darkParseExactMinorAmount(" 12.34 ", 2))
        assertEquals(12L, darkParseExactMinorAmount("12", 0))
        assertEquals(12L, darkParseExactMinorAmount("12.0", 0))
        assertEquals(10L, darkParseExactMinorAmount("0.1", 2))
        assertEquals(90L, darkParseExactMinorAmount("0.9", 2))

        assertNull(darkParseExactMinorAmount("35.801", 2))
        assertNull(darkParseExactMinorAmount("-1.00", 2))
        assertNull(darkParseExactMinorAmount("-0", 2))
        assertNull(darkParseExactMinorAmount("+1.00", 2))
        assertNull(darkParseExactMinorAmount("1e2", 2))
        assertNull(darkParseExactMinorAmount("1,000.00", 2))
        assertNull(darkParseExactMinorAmount("12.", 2))
        assertNull(darkParseExactMinorAmount(".5", 2))
        assertNull(darkParseExactMinorAmount("1 2", 2))
        assertNull(darkParseExactMinorAmount("", 2))
        assertNull(darkParseExactMinorAmount("12.1", 0))
        assertNull(darkParseExactMinorAmount("1.00", 19))

        assertEquals(9_223_372_036_854_775_799L, darkParseExactMinorAmount("92233720368547757.99", 2))
        assertNull(darkParseExactMinorAmount("92233720368547758.07", 2))
        assertNull(darkParseExactMinorAmount("999999999999999999999999.00", 2))
    }

    @Test
    fun mixedPaymentSplitValidatesPositiveLegsPrecisionAndConservation() {
        val valid = darkEvaluateMixedPaymentSplit(3_580L, "10.00", "25.80", 2)
        assertTrue(valid.isValid)
        assertEquals(1_000L, valid.assetLegMinor)
        assertEquals(2_580L, valid.creditLegMinor)
        assertNull(valid.error)

        val shortFraction = darkEvaluateMixedPaymentSplit(1_000L, "0.1", "9.9", 2)
        assertTrue(shortFraction.isValid)
        assertEquals(10L, shortFraction.assetLegMinor)
        assertEquals(990L, shortFraction.creditLegMinor)

        val zeroLeg = darkEvaluateMixedPaymentSplit(1_000L, "0.00", "10.00", 2)
        assertFalse(zeroLeg.isValid)
        assertEquals(DarkMixedPaymentSplitError.NON_POSITIVE_AMOUNT, zeroLeg.error)
        assertEquals(0L, zeroLeg.assetLegMinor)

        val mismatch = darkEvaluateMixedPaymentSplit(3_580L, "10.00", "25.81", 2)
        assertEquals(DarkMixedPaymentSplitError.SUM_MISMATCH, mismatch.error)
        assertEquals(1_000L, mismatch.assetLegMinor)
        assertEquals(2_581L, mismatch.creditLegMinor)

        assertEquals(
            DarkMixedPaymentSplitError.NEGATIVE_AMOUNT,
            darkEvaluateMixedPaymentSplit(3_580L, "-10.00", "45.80", 2).error,
        )
        assertEquals(
            DarkMixedPaymentSplitError.MISSING,
            darkEvaluateMixedPaymentSplit(3_580L, "", "35.80", 2).error,
        )
        assertEquals(
            DarkMixedPaymentSplitError.INVALID_AMOUNT,
            darkEvaluateMixedPaymentSplit(3_580L, "10.005", "25.795", 2).error,
        )
        assertEquals(
            DarkMixedPaymentSplitError.TOTAL_UNAVAILABLE,
            darkEvaluateMixedPaymentSplit(null, "10.00", "25.80", 2).error,
        )
        assertEquals(
            DarkMixedPaymentSplitError.SUM_MISMATCH,
            darkEvaluateMixedPaymentSplit(3_580L, "92233720368547757.99", "1.00", 2).error,
        )
        assertFalse(darkMixedLegsMatchTotal(0L, 3_580L, 3_580L))
        assertFalse(darkMixedLegsMatchTotal(3_580L, 0L, 3_580L))
        assertFalse(darkMixedLegsMatchTotal(Long.MAX_VALUE, 1L, Long.MAX_VALUE))

        // Source precision 1, target precision 2: 10.0 (minor 100) converts to 10.00 (minor 1000)
        // and both legs are parsed at the target account precision.
        val crossPrecision = darkEvaluateMixedPaymentSplit(100L, "4", "6", precision = 2, sourcePrecision = 1)
        assertTrue(crossPrecision.isValid)
        assertEquals(400L, crossPrecision.assetLegMinor)
        assertEquals(600L, crossPrecision.creditLegMinor)
        assertEquals(
            DarkMixedPaymentSplitError.TOTAL_NOT_REPRESENTABLE,
            darkEvaluateMixedPaymentSplit(101L, "4", "6", precision = 2, sourcePrecision = 3).error,
        )
    }

    @Test
    fun batchMixedPaymentDecisionFieldsSharePositiveConservationAndPrecisionRules() {
        val parseAmount = ParseManualExpenseAmount()
        val mixedRow = row("cand-batch-mixed", candidateKind = "mixed_payment")
        val currency = CurrencyUnit("CNY", 2)

        fun draft(
            asset: String,
            credit: String,
            confirmedAt: String = "2026-12-17T04:00:00Z",
        ) = com.unifiedledger.ui.ImportDecisionDraft(
            categoryId = categoryId,
            assetAccountId = assetId,
            creditLiabilityAccountId = creditId,
            assetLegAmountText = asset,
            creditLegAmountText = credit,
            confirmedAtText = confirmedAt,
        )
        val valid =
            assertIs<ImportConfirmDecisionFields.MixedPaymentFlow>(
                importBatchDecisionFields(mixedRow, draft("10.00", "25.80"), parseAmount, currency),
            )
        assertEquals(1_000L, valid.assetLegMinor)
        assertEquals(2_580L, valid.creditLegMinor)

        assertNull(importBatchDecisionFields(mixedRow, draft("0.00", "35.80"), parseAmount, currency))
        assertNull(importBatchDecisionFields(mixedRow, draft("-1.00", "36.80"), parseAmount, currency))
        assertNull(importBatchDecisionFields(mixedRow, draft("10.00", "25.81"), parseAmount, currency))
        assertNull(importBatchDecisionFields(mixedRow, draft("20.00", "15.79"), parseAmount, currency))

        val overflowRow = mixedRow.copy(amountMinor = Long.MAX_VALUE)
        assertNull(
            importBatchDecisionFields(
                overflowRow,
                draft("92233720368547757.99", "1.00"),
                parseAmount,
                currency,
            ),
        )

        val sourcePrecisionRow = mixedRow.copy(amountMinor = 100L, currencyPrecision = 1)
        val converted =
            assertIs<ImportConfirmDecisionFields.MixedPaymentFlow>(
                importBatchDecisionFields(
                    sourcePrecisionRow,
                    draft("4", "6"),
                    parseAmount,
                    CurrencyUnit("CNY", 1),
                    mixedTargetPrecision = 2,
                ),
            )
        assertEquals(400L, converted.assetLegMinor)
        assertEquals(600L, converted.creditLegMinor)
    }

    @Test
    fun legTextFallsBackToFormattedMinorUnitsAndKeepsRawText() {
        assertEquals("12.34", darkLegAmountText("12.34", 1_234L, 2))
        assertEquals("12.34", darkLegAmountText("", 1_234L, 2))
        assertEquals("", darkLegAmountText("", null, 2))
        assertEquals("12.3", darkLegAmountText("12.3", 1_230L, 2))
    }

    @Test
    fun mixedDecisionFieldsRequireValidConservedLegsAndRefundRequiresOriginalTransaction() {
        val mixedRow = row("cand-mixed", candidateKind = "mixed_payment")
        val baseDecision =
            DarkImportConfirmDecision(
                categoryId = categoryId,
                assetAccountId = assetId,
                creditLiabilityAccountId = creditId,
            )
        assertNull(darkDecisionFieldsFor(mixedRow, baseDecision))

        val fromText =
            baseDecision.copy(
                assetLegAmountText = "10.00",
                creditLegAmountText = "25.80",
            )
        assertNull(darkDecisionFieldsFor(mixedRow, baseDecision))
        assertNull(darkDecisionFieldsFor(mixedRow, fromText))
        val fromTextFields =
            assertIs<ImportConfirmDecisionFields.MixedPaymentFlow>(
                darkDecisionFieldsFor(mixedRow, fromText, mixedTargetPrecision = 2),
            )
        assertEquals(1_000L, fromTextFields.assetLegMinor)
        assertEquals(2_580L, fromTextFields.creditLegMinor)

        val mismatch =
            baseDecision.copy(
                assetLegMinor = 1_000L,
                creditLegMinor = 2_581L,
            )
        assertNull(darkDecisionFieldsFor(mixedRow, mismatch, mixedTargetPrecision = 2))

        val zeroLeg =
            baseDecision.copy(
                assetLegAmountText = "0.00",
                creditLegAmountText = "35.80",
            )
        assertNull(darkDecisionFieldsFor(mixedRow, zeroLeg, mixedTargetPrecision = 2))

        val negative =
            baseDecision.copy(
                assetLegAmountText = "-1.00",
                creditLegAmountText = "36.80",
            )
        assertNull(darkDecisionFieldsFor(mixedRow, negative, mixedTargetPrecision = 2))

        val sourcePrecisionRow = mixedRow.copy(amountMinor = 100L, currencyPrecision = 1)
        val crossPrecisionFields =
            assertIs<ImportConfirmDecisionFields.MixedPaymentFlow>(
                darkDecisionFieldsFor(
                    sourcePrecisionRow,
                    baseDecision.copy(assetLegAmountText = "4", creditLegAmountText = "6"),
                    mixedTargetPrecision = 2,
                ),
            )
        assertEquals(400L, crossPrecisionFields.assetLegMinor)
        assertEquals(600L, crossPrecisionFields.creditLegMinor)
        assertNull(
            darkDecisionFieldsFor(
                sourcePrecisionRow,
                baseDecision.copy(assetLegAmountText = "4", creditLegAmountText = "6"),
            ),
        )

        val refundRow =
            row(
                "cand-refund",
                candidateKind = "credit_expense",
                paymentProfileVariant = "credit_expense_refund",
            )
        val refundBase =
            DarkImportConfirmDecision(
                categoryId = categoryId,
                creditLiabilityAccountId = creditId,
            )
        assertNull(darkDecisionFieldsFor(refundRow, refundBase))
        val refundFields =
            assertIs<ImportConfirmDecisionFields.CreditExpenseRefundFlow>(
                darkDecisionFieldsFor(
                    refundRow,
                    refundBase.copy(originalTransactionId = TransactionId("txn-original-1")),
                ),
            )
        assertEquals(TransactionId("txn-original-1"), refundFields.originalTransactionId)
        assertEquals(categoryId, refundFields.categoryId)
        assertEquals(creditId, refundFields.creditLiabilityAccountId)
    }

    @Test
    fun candidateItemDefaultsAreUsableByTheMixedSplitHelper() {
        val item =
            DarkImportCandidateItem(
                candidateId = ImportCandidateId("cand-mixed"),
                row = row("cand-mixed", candidateKind = "mixed_payment"),
                summaryText = null,
                amountText = "35.80 CNY",
                timeText = "2026-12-16 10:00",
                directionLabel = "支出",
                candidateKindLabel = "混合支付",
                status = DarkImportCandidateStatus.CONFIRMABLE,
                statusLabel = "可确认",
                statusHint = null,
                duplicateStatus = null,
                duplicateStatusLabel = null,
                sourceInputRef = "sess",
                sessionRecordOrdinal = 1,
                usesIncomeCategory = false,
                needsCategory = true,
                accountSlots = emptyList(),
                routeSequence = null,
                defaultDecision =
                    DarkImportConfirmDecision(
                        categoryId = categoryId,
                        assetAccountId = assetId,
                        creditLiabilityAccountId = creditId,
                        assetLegMinor = 1_000L,
                        creditLegMinor = 2_580L,
                    ),
            )
        assertEquals(3_580L, assertNotNull(item.row.amountMinor))
        // The candidate item feeds the real split helper directly: minor-unit defaults format
        // into exact leg texts and must conserve the row total at the target precision.
        val split = darkDecisionMixedSplit(item, item.defaultDecision, targetPrecision = 2)
        assertTrue(split.isValid)
        assertEquals(1_000L, split.assetLegMinor)
        assertEquals(2_580L, split.creditLegMinor)
        assertNull(split.error)

        // A default whose legs do not conserve the row total is rejected, not silently trusted.
        val mismatched =
            item.copy(
                defaultDecision =
                    item.defaultDecision.copy(
                        creditLegMinor = 2_581L,
                    ),
            )
        val mismatchSplit = darkDecisionMixedSplit(mismatched, mismatched.defaultDecision, targetPrecision = 2)
        assertFalse(mismatchSplit.isValid)
        assertEquals(DarkMixedPaymentSplitError.SUM_MISMATCH, mismatchSplit.error)
        assertEquals(1_000L, mismatchSplit.assetLegMinor)
        assertEquals(2_581L, mismatchSplit.creditLegMinor)

        // Without a resolved target-account precision the helper refuses instead of guessing.
        assertEquals(
            DarkMixedPaymentSplitError.TARGET_PRECISION_UNAVAILABLE,
            darkDecisionMixedSplit(item, item.defaultDecision).error,
        )
    }

    @Test
    fun confirmPageReadinessUsesTheSameStrictMixedValidatorAsDispatch() {
        val parseAmount = ParseManualExpenseAmount()
        val mixedRow =
            row(
                "cand-confirm-mixed",
                candidateKind = "mixed_payment",
                amountMinor = 100L,
                currencyPrecision = 1,
            )
        val currency = CurrencyUnit("CNY", 1)

        fun draft(
            asset: String,
            credit: String,
        ) = com.unifiedledger.ui.ImportDecisionDraft(
            categoryId = categoryId,
            assetAccountId = assetId,
            creditLiabilityAccountId = creditId,
            assetLegAmountText = asset,
            creditLegAmountText = credit,
            confirmedAtText = "2026-12-17T04:00:00Z",
        )
        val validDraft = draft("4.05", "5.95")
        val readyItem =
            ImportBatchConfirmItem(
                candidateId = mixedRow.candidateId,
                row = mixedRow,
                draft = validDraft,
                mixedTargetPrecision = 2,
            )
        assertEquals(
            ImportBatchConfirmEntryStatus.Ready,
            importBatchConfirmEntryStatus(readyItem, parseAmount, currency),
        )
        assertTrue(isImportBatchDecisionComplete(mixedRow, validDraft, parseAmount, currency, mixedTargetPrecision = 2))

        // Unresolved target precision or invalid split is reported as LegAmounts, never Ready.
        val unresolved =
            ImportBatchConfirmEntryStatus.NeedsDecision(
                listOf(ImportMissingField.LegAmounts),
            )
        assertEquals(
            unresolved,
            importBatchConfirmEntryStatus(readyItem.copy(mixedTargetPrecision = null), parseAmount, currency),
        )
        val zeroLeg = draft("0.00", "10.00")
        assertEquals(
            unresolved,
            importBatchConfirmEntryStatus(readyItem.copy(draft = zeroLeg), parseAmount, currency),
        )
        val mismatch = draft("4.05", "5.96")
        assertEquals(
            unresolved,
            importBatchConfirmEntryStatus(readyItem.copy(draft = mismatch), parseAmount, currency),
        )
        assertFalse(isImportBatchDecisionComplete(mixedRow, mismatch, parseAmount, currency, mixedTargetPrecision = 2))
    }
}
