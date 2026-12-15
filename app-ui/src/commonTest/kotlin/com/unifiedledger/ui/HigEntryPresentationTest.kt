package com.unifiedledger.ui

import com.unifiedledger.application.CollectDraft
import com.unifiedledger.application.ExpenseDraft
import com.unifiedledger.application.IncomeDraft
import com.unifiedledger.application.LendDraft
import com.unifiedledger.application.ManualExpenseAmountFormatError
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.RefundReceiptDraft
import com.unifiedledger.application.TransferDraft
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.components.hig.higAmountDisplayText
import com.unifiedledger.ui.components.hig.higCategoryChips
import com.unifiedledger.ui.components.hig.higSheetDismissByDrag
import com.unifiedledger.ui.components.hig.higSheetIsDrag
import com.unifiedledger.ui.hig.entry.HIG_ENTRY_CONTINUE_LABEL
import com.unifiedledger.ui.hig.entry.HigEntryAmountField
import com.unifiedledger.ui.hig.entry.HigEntryFieldTouched
import com.unifiedledger.ui.hig.entry.higEntryAccountOptionLabel
import com.unifiedledger.ui.hig.entry.higEntryAccountRowLabel
import com.unifiedledger.ui.hig.entry.higEntryAmountField
import com.unifiedledger.ui.hig.entry.higEntryAmountIsPositive
import com.unifiedledger.ui.hig.entry.higEntryAmountLabel
import com.unifiedledger.ui.hig.entry.higEntryAmountProbeDraft
import com.unifiedledger.ui.hig.entry.higEntryErrorDisplay
import com.unifiedledger.ui.hig.entry.higEntryIsDirty
import com.unifiedledger.ui.hig.entry.higEntryNeedsDiscardConfirm
import com.unifiedledger.ui.hig.entry.higEntryOccurredAtDisplayText
import com.unifiedledger.ui.hig.entry.higEntrySaveEnabled
import com.unifiedledger.ui.hig.entry.higEntrySheetTitle
import com.unifiedledger.ui.hig.entry.higEntryTypeSegmentIndex
import com.unifiedledger.ui.hig.entry.higEntryTypeSegmentLabels
import com.unifiedledger.ui.hig.entry.higEntryTypeSegmentRows
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.categorySlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * G8's entry-chain presentation projection (D-S3-1..D-S3-9; spec §9.14/§9.15/§9.16/§9.22/§10.4/§11.4):
 * every decision the HIG entry sheet, confirmation bar and result face make BEFORE they compose —
 * the type segment, the save gate, the dirty-close predicate, the category chips' slots, the mask
 * adoption and the result page's two keys.
 *
 * All of it is pure, so it runs in `commonTest` with no composition, no device and no clock.
 */
class HigEntryPresentationTest {
    private val occurredAt = Instant.parse("2026-01-15T00:30:00Z")
    private val accountId = AccountId("asset-a")
    private val categoryId = CategoryId("expense-category-food")
    private val counterpartyId = CounterpartyId("counterparty-a")
    private val originalTransactionId = TransactionId("transaction-a")
    private val cleanErrors =
        P503DraftErrors(
            missingAmount = false,
            missingPaymentAccount = false,
            missingCategory = false,
            missingOccurredAt = false,
            amountFormatError = null,
        )

    // ---- §9.16 type segment ----

    @Test
    fun theTypeSegmentCarriesTheFrozenLabelsInOrder() {
        assertEquals(listOf("支出", "收入", "转账", "借出", "收回"), higEntryTypeSegmentLabels(refundEntryAvailable = false))
        assertEquals(
            listOf("支出", "收入", "转账", "借出", "收回", "退款到账"),
            higEntryTypeSegmentLabels(refundEntryAvailable = true),
        )
    }

    @Test
    fun theTypeSegmentSelectsTheDraftsOwnType() {
        assertEquals(0, higEntryTypeSegmentIndex(expense(), refundEntryAvailable = false))
        assertEquals(1, higEntryTypeSegmentIndex(income(), refundEntryAvailable = false))
        assertEquals(2, higEntryTypeSegmentIndex(transfer(), refundEntryAvailable = false))
        assertEquals(3, higEntryTypeSegmentIndex(lend(), refundEntryAvailable = false))
        assertEquals(4, higEntryTypeSegmentIndex(collect(), refundEntryAvailable = false))
    }

    @Test
    fun anUnwiredRefundTypeSelectsNothing() {
        // The refund type exists in the draft but the unwired root offers five options, so no item may
        // claim the selection (`HigSegmented` paints nothing as selected for a -1 index).
        assertEquals(-1, higEntryTypeSegmentIndex(refund(), refundEntryAvailable = false))
        assertEquals(5, higEntryTypeSegmentIndex(refund(), refundEntryAvailable = true))
    }

    @Test
    fun theTypeGridLaysSixTypesOutInTwoRowsOfThree() {
        val six = higEntryTypeSegmentLabels(refundEntryAvailable = true)
        val rows = higEntryTypeSegmentRows(six)
        assertEquals(2, rows.size)
        assertEquals(listOf(3, 3), rows.map { it.size })
        assertEquals(six, rows.flatten(), "分组不丢项、不改顺序")
        val fiveRows = higEntryTypeSegmentRows(higEntryTypeSegmentLabels(refundEntryAvailable = false))
        assertEquals(listOf(3, 2), fiveRows.map { it.size })
    }

    // ---- P1-4 error reveal timing ----

    @Test
    fun requiredErrorsStayHiddenUntilTouchedOrContinueIsTried() {
        val errors =
            P503DraftErrors(
                missingAmount = true,
                missingPaymentAccount = true,
                missingCategory = true,
                missingOccurredAt = true,
                amountFormatError = ManualExpenseAmountFormatError.INVALID_FORMAT,
            )
        val fresh = higEntryErrorDisplay(errors, HigEntryFieldTouched())
        assertFalse(fresh.amount, "刚打开时不标红金额")
        assertFalse(fresh.account, "刚打开时不标红账户")
        assertFalse(fresh.occurredAt, "刚打开时不标红时间")

        val amountTouched = higEntryErrorDisplay(errors, HigEntryFieldTouched(amount = true))
        assertTrue(amountTouched.amount)
        assertFalse(amountTouched.account)
        assertFalse(amountTouched.occurredAt)

        val timeTouched = higEntryErrorDisplay(errors, HigEntryFieldTouched(occurredAt = true))
        assertTrue(timeTouched.occurredAt)
        assertFalse(timeTouched.amount)

        val attempted = higEntryErrorDisplay(errors, HigEntryFieldTouched(attempted = true))
        assertTrue(attempted.amount)
        assertTrue(attempted.account)
        assertTrue(attempted.occurredAt)

        val cleanAfterTouch = higEntryErrorDisplay(cleanErrors, HigEntryFieldTouched(amount = true, occurredAt = true, account = true, attempted = true))
        assertFalse(cleanAfterTouch.amount)
        assertFalse(cleanAfterTouch.account)
        assertFalse(cleanAfterTouch.occurredAt)
    }

    @Test
    fun unselectedAccountsAndTimesUseNeutralPlaceholdersInsteadOfDashes() {
        assertEquals("选择支付账户", higEntryAccountOptionLabel(emptyList(), null))
        assertEquals("选择支付账户", higEntryAccountOptionLabel(emptyList(), accountId.value))
        assertEquals("金额", higEntryAmountLabel(expense(), null))
        assertEquals("金额", higEntryAmountLabel(expense(), ""))
        assertEquals("选择时间", higEntryOccurredAtDisplayText(null))
        // Asia/Shanghai wall clock: 00:30Z is 08:30 local, with no ISO T separator.
        assertEquals("2026-01-15 08:30", higEntryOccurredAtDisplayText(occurredAt))
        assertFalse(higEntryAccountOptionLabel(emptyList(), null).contains("—"))
        assertFalse(higEntryOccurredAtDisplayText(null).contains("—"))
    }

    // ---- §9.14 save gate ----

    @Test
    fun theSaveKeyNeedsAValidDraftAndAPositiveAmount() {
        assertTrue(higEntrySaveEnabled(cleanErrors, "35.80", 2))
        assertFalse(higEntrySaveEnabled(cleanErrors, "0", 2), "金额 ≤ 0 时禁用")
        assertFalse(higEntrySaveEnabled(cleanErrors, "0.00", 2), "金额 ≤ 0 时禁用")
        assertFalse(higEntrySaveEnabled(cleanErrors, "", 2), "未输入金额时禁用")
        assertFalse(higEntrySaveEnabled(cleanErrors, "abc", 2), "无法解析的金额不是正数")
    }

    @Test
    fun theSaveKeyIsDisabledByAnyRequiredFieldError() {
        val missingCategory = cleanErrors.copy(missingCategory = true)
        val missingAccount = cleanErrors.copy(missingPaymentAccount = true)
        val formatError = cleanErrors.copy(amountFormatError = ManualExpenseAmountFormatError.INVALID_FORMAT)
        assertFalse(higEntrySaveEnabled(missingCategory, "35.80", 2), "未选分类时禁用")
        assertFalse(higEntrySaveEnabled(missingAccount, "35.80", 2))
        assertFalse(higEntrySaveEnabled(formatError, "35.80", 2))
    }

    @Test
    fun theAmountIsComparedInExactMinorUnitsOnly() {
        assertTrue(higEntryAmountIsPositive("0.01", 2))
        assertFalse(higEntryAmountIsPositive("0.004", 2), "小于最小单位的金额不做四舍五入")
        assertFalse(higEntryAmountIsPositive("-1.00", 2))
        assertFalse(higEntryAmountIsPositive("abc", 2))
        assertFalse(higEntryAmountIsPositive("", 2))
    }

    // ---- §11.4 dirty-close predicate ----

    @Test
    fun anAmountCategoryOrNoteMakesTheSheetDirty() {
        val blank = expense().copy(categoryId = null)
        assertFalse(higEntryIsDirty(blank, 2), "空草稿不是脏的")
        assertTrue(higEntryIsDirty(blank.copy(amountText = "12.00"), 2), "金额 > 0 即脏")
        assertFalse(higEntryIsDirty(blank.copy(amountText = "0.00"), 2), "0.00 不算金额")
        assertTrue(higEntryIsDirty(expense(), 2), "已选分类即脏")
        assertTrue(higEntryIsDirty(blank.copy(note = "午饭"), 2), "备注非空即脏")
        assertTrue(higEntryIsDirty(blank.copy(amountText = "0.01"), 2))
    }

    @Test
    fun aTagOrMerchantAlsoMakesTheSheetDirty() {
        val blank = expense().copy(categoryId = null, amountText = "", note = "")
        assertFalse(higEntryIsDirty(blank, 2))
        assertTrue(higEntryIsDirty(blank.copy(tagIds = setOf(TagId("tag-food"))), 2), "已选标签即脏")
        assertTrue(higEntryIsDirty(blank.copy(merchantId = MerchantId("merchant-cafe")), 2), "已选商家即脏")
    }

    @Test
    fun onlyTheHigFamilyAsksBeforeDiscardingADraft() {
        assertTrue(
            higEntryNeedsDiscardConfirm(UiDesignFamily.HIG, expense(), 2),
            "HIG 的记一笔在草稿有内容时先确认",
        )
        assertFalse(
            higEntryNeedsDiscardConfirm(UiDesignFamily.P8, expense(), 2),
            "P8 的取消保持直接关闭（D-375 第 17 条）",
        )
        assertFalse(
            higEntryNeedsDiscardConfirm(UiDesignFamily.HIG, expense().copy(categoryId = null, amountText = "", note = ""), 2),
            "空草稿不问",
        )
    }

    // ---- §4.3/§9.22 category chips ----

    @Test
    fun theChipsCarryTheirPaletteSlotAndOnlyOneSelection() {
        val chips =
            higCategoryChips(
                categories = listOf("expense-category-food" to "餐饮", "expense-category-other" to "其他"),
                selectedCategoryId = "expense-category-other",
            )
        assertEquals(listOf("餐饮", "其他"), chips.map { it.label })
        // 槽 2 = 餐饮 is the 1-based label; the token palette and `categorySlot` are 0-based (index 1).
        assertEquals(1, chips[0].slot)
        assertEquals(1, categorySlot("expense-category-food"))
        assertEquals(1, chips.count { it.selected })
        assertFalse(chips[0].selected)
        assertTrue(chips[1].selected)
    }

    @Test
    fun anUnclassifiedCategoryTakesNoSlot() {
        // 「未分类」 is a missing-value state, never a palette entry (§4.3).
        val chips = higCategoryChips(categories = listOf("" to "未分类"), selectedCategoryId = null)
        assertNull(chips.single().slot)
        assertFalse(chips.single().selected)
    }

    @Test
    fun anUnresolvedSelectionSelectsNoChip() {
        val chips = higCategoryChips(listOf("expense-category-food" to "餐饮"), selectedCategoryId = null)
        assertFalse(chips.single().selected)
        assertEquals(1, chips.single().slot)
    }

    // ---- D-S3-9 amount mask ----

    @Test
    fun theMaskChangesOnlyTheDisplayText() {
        assertEquals("35.80", higAmountDisplayText("35.80", masked = false))
        assertEquals("\u2022\u2022\u2022\u2022", higAmountDisplayText("35.80", masked = true))
        assertEquals("0.00", higAmountDisplayText("0.00", masked = false))
        // The draft's own text is what the screen writes; masking never reaches it.
        assertEquals("35.80", expense().copy(amountText = "35.80").amountText)
    }

    @Test
    fun theResultFaceRendersTheMaskedCurrencyCodeAndNotTheDigits() {
        assertEquals("−\u2022\u2022\u2022\u2022 CNY", higAmountDisplayText("−35.80 CNY", masked = true))
        assertEquals("−35.80 CNY", higAmountDisplayText("−35.80 CNY", masked = false))
    }

    // ---- D-S3-7 result page keys ----

    @Test
    fun theResultFacePutsRecordAgainFirstAndDoneSecond() {
        val both = higResultActions(recordAgainAvailable = true, doneAvailable = true)
        assertEquals(listOf(HIG_RESULT_RECORD_AGAIN, HIG_RESULT_DONE), both.map { it.label })
        assertEquals(listOf("再记一笔", "完成"), both.map { it.label })
        assertTrue(both[0].primary, "「再记一笔」 is the page's primary filled key")
        assertFalse(both[1].primary, "「完成」 is the plain secondary key")
    }

    @Test
    fun aKeyTheHostCannotHonourIsAbsentRatherThanDead() {
        assertEquals(listOf(HIG_RESULT_RECORD_AGAIN), higResultActions(recordAgainAvailable = true, doneAvailable = false).map { it.label })
        assertEquals(listOf(HIG_RESULT_DONE), higResultActions(recordAgainAvailable = false, doneAvailable = true).map { it.label })
        assertTrue(higResultActions(recordAgainAvailable = false, doneAvailable = false).isEmpty())
    }

    @Test
    fun theResultMessagesAreTheFrozenOnes() {
        assertEquals("支出已创建", higResultMessage(P503AppState.Created))
        assertEquals("支出无变化（已存在相同记录）", higResultMessage(P503AppState.NoChange))
        assertEquals("支出已恢复", higResultMessage(P503AppState.Recovered))
        assertNull(higResultMessage(P503AppState.Submitting(expense(), testRequestId())))
    }

    // ---- D-S3-1 copy: the sheet's titles and amount labels stay the existing ones ----

    @Test
    fun theSheetTitleIsTheExistingPerTypeTitle() {
        assertEquals("新增手工支出", higEntrySheetTitle(expense()))
        assertEquals("新增手工收入", higEntrySheetTitle(income()))
        assertEquals("新增手工转账", higEntrySheetTitle(transfer()))
        assertEquals("新增手工借出", higEntrySheetTitle(lend()))
        assertEquals("新增手工收回", higEntrySheetTitle(collect()))
        assertEquals("新增退款到账", higEntrySheetTitle(refund()))
        assertEquals("继续", HIG_ENTRY_CONTINUE_LABEL)
    }

    @Test
    fun theAmountFrameLabelCarriesTheAccountCurrencyVerbatim() {
        assertEquals("金额（CNY）", higEntryAmountLabel(expense(), "CNY"))
        assertEquals("到账本金（CNY）", higEntryAmountLabel(transfer(), "CNY"))
        assertEquals("借出金额（CNY）", higEntryAmountLabel(lend(), "CNY"))
        assertEquals("实收总额（CNY）", higEntryAmountLabel(collect(), "CNY"))
        assertEquals("退款金额（CNY）", higEntryAmountLabel(refund(), "CNY"))
    }

    @Test
    fun theKeypadWritesTheTypesOwnMainAmountField() {
        assertEquals(HigEntryAmountField.Primary, higEntryAmountField(expense()))
        assertEquals(HigEntryAmountField.Primary, higEntryAmountField(income()))
        assertEquals(HigEntryAmountField.TransferCredit, higEntryAmountField(transfer()))
        assertEquals(HigEntryAmountField.LendAmount, higEntryAmountField(lend()))
        assertEquals(HigEntryAmountField.CollectTotal, higEntryAmountField(collect()))
        assertEquals(HigEntryAmountField.Primary, higEntryAmountField(refund()))
    }

    @Test
    fun theAccountRowLabelIsTheExistingFieldName() {
        assertEquals("支付账户", higEntryAccountRowLabel(expense()))
        assertEquals("收款账户", higEntryAccountRowLabel(income()))
        assertEquals("转出账户", higEntryAccountRowLabel(transfer()))
        assertEquals("出资账户", higEntryAccountRowLabel(lend()))
        assertEquals("到账账户", higEntryAccountRowLabel(collect()))
        assertEquals("到账账户", higEntryAccountRowLabel(refund()))
    }

    // ---- §9.14 drag-to-dismiss thresholds ----

    @Test
    fun theDragDismissThresholdsAreTheSpecs() {
        // §6.3/§9.14: dy > 4dp 才算拖动；dy > 110dp 或速度 > 0.6 px/ms 才关闭（density = 1 px/dp here）。
        assertFalse(higSheetIsDrag(4f, 1f), "4dp 以下不算拖动")
        assertTrue(higSheetIsDrag(5f, 1f))
        assertTrue(higSheetDismissByDrag(111f, 0f, 1f), "dy > 110dp 关闭")
        assertFalse(higSheetDismissByDrag(110f, 0f, 1f), "恰好 110dp 不关闭")
        assertTrue(higSheetDismissByDrag(10f, 0.61f, 1f), "速度 > 0.6 关闭")
        assertFalse(higSheetDismissByDrag(10f, 0.6f, 1f), "速度恰为 0.6 不关闭")
        // A drag is measured in dp, so a dense screen needs proportionally more pixels for the same rule.
        assertFalse(higSheetDismissByDrag(111f, 0f, 3f))
        assertTrue(higSheetDismissByDrag(333f, 0f, 3f))
    }

    private fun testRequestId(): com.unifiedledger.application.RequestId = com.unifiedledger.application.RequestId("request-a")

    private fun expense(): ExpenseDraft = ExpenseDraft(accountId, categoryId, "", occurredAt)

    private fun income(): IncomeDraft = IncomeDraft(accountId, categoryId, "", occurredAt)

    private fun transfer(): TransferDraft = TransferDraft(accountId, accountId, "", occurredAt = occurredAt)

    private fun lend(): LendDraft = LendDraft(counterpartyId, "", accountId, occurredAt)

    private fun collect(): CollectDraft = CollectDraft(counterpartyId, "", "", "", destinationAccountId = accountId, occurredAt = occurredAt)

    private fun refund(): RefundReceiptDraft = RefundReceiptDraft(originalTransactionId, accountId, "", occurredAt)
    // ---- F4: the keypad writes its own field ----

    @Test
    fun theKeypadGatesOnItsOwnAmountFieldOnly() {
        // A collect whose 本金 is not a number: the aggregate error is non-null, but the field the
        // keypad writes (实收总额) parses fine, so the write must not be blocked (the old F4 bug).
        val validation = P503DraftValidation(ParseManualExpenseAmount())
        val cny = CurrencyUnit("CNY", 2)
        val badPrincipal =
            CollectDraft(
                counterpartyId = counterpartyId,
                totalReceived = "30.00",
                principal = "abc",
                interest = "",
                destinationAccountId = accountId,
                occurredAt = occurredAt,
            )
        val aggregate = validation.errors(badPrincipal.withAmountText("35.80"), cny)
        assertEquals(ManualExpenseAmountFormatError.INVALID_FORMAT, aggregate.amountFormatError, "聚合错误被本金连坐")
        val probe = higEntryAmountProbeDraft(badPrincipal, "35.80")
        assertNull(validation.errors(probe, cny).amountFormatError, "只判本次要写的那个金额字段")
        assertEquals("35.80", (probe as CollectDraft).totalReceived)
        assertEquals("", probe.principal)
    }

    @Test
    fun theProbeDraftBlanksTheOtherAmountComponents() {
        val transferWithBadFee = TransferDraft(accountId, accountId, "0.00", fee = "abc", occurredAt = occurredAt)
        val transferProbe = higEntryAmountProbeDraft(transferWithBadFee, "12.00") as TransferDraft
        assertEquals("12.00", transferProbe.destinationCredit)
        assertEquals("", transferProbe.fee)
        val collectWithBadComponents =
            CollectDraft(
                counterpartyId = counterpartyId,
                totalReceived = "0.00",
                principal = "x",
                interest = "y",
                destinationAccountId = accountId,
                occurredAt = occurredAt,
            )
        val collectProbe = higEntryAmountProbeDraft(collectWithBadComponents, "12.00") as CollectDraft
        assertEquals("", collectProbe.principal)
        assertEquals("", collectProbe.interest)
        // A single-amount type is passed through untouched.
        assertEquals("12.00", higEntryAmountProbeDraft(expense(), "12.00").amountText)
    }

    // ---- F5: the confirmation page's masked rows ----

    @Test
    fun theConfirmationPageMasksOnlyTheAmountRows() {
        val amountRow = ConfirmationRow("金额", "35.80 CNY")
        val originalRow = ConfirmationRow("原交易", "2026-01-15 · 餐饮")
        val absentRow = ConfirmationRow("金额", "—")
        assertEquals("35.80 CNY", higConfirmationRowValue(amountRow, "CNY", masked = false))
        assertEquals("\u2022\u2022\u2022\u2022 CNY", higConfirmationRowValue(amountRow, "CNY", masked = true))
        assertEquals("2026-01-15 · 餐饮", higConfirmationRowValue(originalRow, "CNY", masked = true), "日期行不被掩码")
        assertEquals("—", higConfirmationRowValue(absentRow, "CNY", masked = true), "缺值占位不被掩码")
    }
}
