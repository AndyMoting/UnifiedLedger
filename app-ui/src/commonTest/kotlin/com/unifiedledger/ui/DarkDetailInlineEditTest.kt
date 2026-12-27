package com.unifiedledger.ui

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DarkDetailDismissStep
import com.unifiedledger.ui.shell.DarkDetailInlineState
import com.unifiedledger.ui.shell.DarkDetailLeg
import com.unifiedledger.ui.shell.DarkInlineEditRoute
import com.unifiedledger.ui.shell.DarkInlineField
import com.unifiedledger.ui.shell.DarkTransactionDetailData
import com.unifiedledger.ui.shell.darkDetailDismissStep
import com.unifiedledger.ui.shell.darkDetailInlineAmountDisplay
import com.unifiedledger.ui.shell.darkDetailInlineEditingAllowed
import com.unifiedledger.ui.shell.darkDetailInlineFieldEditable
import com.unifiedledger.ui.shell.darkDetailInlineRoute
import com.unifiedledger.ui.shell.darkDetailOpenCategoryPickerOnLoad
import com.unifiedledger.ui.shell.darkDetailSystemBackInvoke
import com.unifiedledger.ui.shell.darkInlineAmountInput
import com.unifiedledger.ui.shell.darkInlineAmountMinorUnits
import com.unifiedledger.ui.shell.darkInlineAmountValid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkDetailInlineEditTest {
    private val transactionId = TransactionId("tx-inline-1")
    private val versionOne = TransactionVersionId("v-1")
    private val versionTwo = TransactionVersionId("v-2")
    private val cny = CurrencyUnit("CNY", 2)
    private val categoryId = CategoryId("c-food")
    private val transportCategoryId = CategoryId("c-transport")
    private val accountId = AccountId("a-bank")
    private val statisticsAt = Instant.parse("2026-12-10T02:00:00Z")

    private fun origin(version: TransactionVersionId = versionTwo): TransactionEditOrigin =
        TransactionEditOrigin(
            transactionId = transactionId,
            currentVersionId = version,
            note = "午饭",
            statisticsAt = statisticsAt,
            amountText = "12.34",
            categoryId = categoryId,
            fundingAccountId = accountId,
            currency = cny,
        )

    private fun detail(
        canEdit: Boolean = true,
        editOrigin: TransactionEditOrigin? = origin(),
        categoryOptions: List<Pair<CategoryId, String>> =
            listOf(categoryId to "餐饮", transportCategoryId to "交通"),
        isVoided: Boolean = false,
    ): DarkTransactionDetailData =
        DarkTransactionDetailData(
            transactionId = transactionId,
            kind = TransactionKind.EXPENSE,
            kindLabel = "支出",
            legs =
                listOf(
                    DarkDetailLeg(
                        accountName = "银行卡",
                        categoryName = "餐饮",
                        amount = Money.ofMinor(-1_234L, cny),
                    ),
                ),
            occurredAtText = "2026-12-10 10:00",
            statisticsAtText = "2026-12-10 10:00",
            creationEntryLabel = "手动记账",
            note = "午饭",
            canVoid = true,
            currentVersionId = versionTwo,
            canEdit = canEdit,
            editOrigin = editOrigin,
            editCategoryOptions = categoryOptions,
            isVoided = isVoided,
        )

    @Test
    fun onlyOneInlineFieldCanBeActiveAtATime() {
        val state = DarkDetailInlineState()
        assertTrue(state.beginEdit(DarkInlineField.AMOUNT, "12.34", versionOne, canEdit = true))
        assertEquals(DarkInlineField.AMOUNT, state.activeField)
        assertEquals("12.34", state.draftText)
        assertEquals(versionOne, state.expectedVersion)
        assertTrue(state.isEditing)

        assertFalse(state.beginEdit(DarkInlineField.NOTE, "另一条备注", versionOne, canEdit = true))
        assertEquals(DarkInlineField.AMOUNT, state.activeField)
        assertEquals("12.34", state.draftText)

        assertFalse(state.beginEdit(DarkInlineField.AMOUNT, "99.00", versionOne, canEdit = true))
        assertEquals("12.34", state.draftText)

        state.updateDraft("56.78")
        assertEquals("56.78", state.draftText)
    }

    @Test
    fun cancelRestoresCleanStateAndIgnoresFurtherDraftUpdates() {
        val state = DarkDetailInlineState()
        assertTrue(state.beginEdit(DarkInlineField.NOTE, "午饭", versionOne, canEdit = true))
        state.updateDraft("更新后的备注")
        assertEquals("更新后的备注", state.draftText)

        state.cancel()
        assertNull(state.activeField)
        assertFalse(state.isEditing)
        assertEquals("", state.draftText)
        assertNull(state.expectedVersion)

        state.updateDraft("不应写入")
        assertEquals("", state.draftText)
        assertTrue(state.beginEdit(DarkInlineField.AMOUNT, "12.34", versionOne, canEdit = true))
        assertEquals(DarkInlineField.AMOUNT, state.activeField)
    }

    @Test
    fun versionChangeInvalidatesStaleDraftImmediately() {
        val state = DarkDetailInlineState()
        assertTrue(state.beginEdit(DarkInlineField.NOTE, "旧备注", versionOne, canEdit = true))
        state.updateDraft("改过的备注")

        assertFalse(state.invalidateIfVersionChanged(versionOne))
        assertEquals(DarkInlineField.NOTE, state.activeField)
        assertEquals("改过的备注", state.draftText)

        assertTrue(state.invalidateIfVersionChanged(versionTwo))
        assertNull(state.activeField)
        assertEquals("", state.draftText)
        assertNull(state.expectedVersion)

        assertFalse(state.invalidateIfVersionChanged(versionTwo))
        assertFalse(state.invalidateIfVersionChanged(null))
    }

    @Test
    fun nonEditableSubmittingUnknownOutcomeAndPendingRecoveryGuards() {
        val state = DarkDetailInlineState()
        assertFalse(state.beginEdit(DarkInlineField.AMOUNT, "12.34", versionTwo, canEdit = false))
        assertNull(state.activeField)
        assertEquals("", state.draftText)

        val editable = detail()
        assertTrue(
            darkDetailInlineEditingAllowed(
                detail = editable,
                submitting = false,
                unknownOutcome = false,
                pendingRecovery = false,
            ),
        )
        assertFalse(
            darkDetailInlineEditingAllowed(
                detail = editable,
                submitting = true,
                unknownOutcome = false,
                pendingRecovery = false,
            ),
        )
        assertFalse(
            darkDetailInlineEditingAllowed(
                detail = editable,
                submitting = false,
                unknownOutcome = true,
                pendingRecovery = false,
            ),
        )
        assertFalse(
            darkDetailInlineEditingAllowed(
                detail = editable,
                submitting = false,
                unknownOutcome = false,
                pendingRecovery = true,
            ),
        )
        assertFalse(darkDetailInlineEditingAllowed(detail(canEdit = false), false, false, false))
        assertFalse(darkDetailInlineEditingAllowed(detail(editOrigin = null), false, false, false))
        assertFalse(darkDetailInlineEditingAllowed(detail(isVoided = true), false, false, false))
        assertFalse(darkDetailInlineEditingAllowed(null, false, false, false))
    }

    @Test
    fun amountNoteMerchantAndCategoryRoutingPolicy() {
        assertEquals(DarkInlineEditRoute.INLINE_EDITOR, darkDetailInlineRoute(DarkInlineField.AMOUNT))
        assertEquals(DarkInlineEditRoute.INLINE_EDITOR, darkDetailInlineRoute(DarkInlineField.NOTE))
        assertEquals(DarkInlineEditRoute.MERCHANT_PICKER, darkDetailInlineRoute(DarkInlineField.MERCHANT))
        assertEquals(DarkInlineEditRoute.CATEGORY_PICKER, darkDetailInlineRoute(DarkInlineField.CATEGORY))

        val editable = detail()
        assertTrue(darkDetailInlineFieldEditable(DarkInlineField.AMOUNT, editable, true, false, false))
        assertTrue(darkDetailInlineFieldEditable(DarkInlineField.NOTE, editable, true, false, false))
        assertTrue(darkDetailInlineFieldEditable(DarkInlineField.CATEGORY, editable, true, false, false))
        assertTrue(darkDetailInlineFieldEditable(DarkInlineField.MERCHANT, editable, true, true, false))
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.MERCHANT, editable, true, false, false))

        val annotationOnly = detail(canEdit = false, editOrigin = null)
        assertTrue(darkDetailInlineFieldEditable(DarkInlineField.MERCHANT, annotationOnly, true, true, false))
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.AMOUNT, annotationOnly, true, true, false))
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.NOTE, annotationOnly, true, true, false))
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.CATEGORY, annotationOnly, true, true, false))

        assertFalse(
            darkDetailInlineFieldEditable(
                DarkInlineField.CATEGORY,
                detail(categoryOptions = emptyList()),
                true,
                false,
                false,
            ),
        )
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.AMOUNT, editable, false, true, false))
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.AMOUNT, editable, true, true, true))
        assertFalse(darkDetailInlineFieldEditable(DarkInlineField.MERCHANT, detail(isVoided = true), true, true, false))

        val state = DarkDetailInlineState()
        assertFalse(state.beginEdit(DarkInlineField.MERCHANT, "", versionTwo, canEdit = true))
        assertFalse(state.beginEdit(DarkInlineField.CATEGORY, "", versionTwo, canEdit = true))
        assertNull(state.activeField)
    }

    @Test
    fun openCategoryPickerOnLoadGuard() {
        val editable = detail()
        assertTrue(darkDetailOpenCategoryPickerOnLoad(true, editable, actionsEnabled = true, pendingRecovery = false))
        assertFalse(darkDetailOpenCategoryPickerOnLoad(false, editable, actionsEnabled = true, pendingRecovery = false))
        assertFalse(
            darkDetailOpenCategoryPickerOnLoad(
                openCategoryPickerOnLoad = true,
                detail = editable,
                actionsEnabled = true,
                pendingRecovery = false,
                isNestedRecord = true,
            ),
        )
        assertFalse(darkDetailOpenCategoryPickerOnLoad(true, null, actionsEnabled = true, pendingRecovery = false))
        assertFalse(
            darkDetailOpenCategoryPickerOnLoad(
                openCategoryPickerOnLoad = true,
                detail = detail(canEdit = false),
                actionsEnabled = true,
                pendingRecovery = false,
            ),
        )
        assertFalse(
            darkDetailOpenCategoryPickerOnLoad(
                openCategoryPickerOnLoad = true,
                detail = detail(editOrigin = null),
                actionsEnabled = true,
                pendingRecovery = false,
            ),
        )
        assertFalse(
            darkDetailOpenCategoryPickerOnLoad(
                true,
                detail(categoryOptions = emptyList()),
                actionsEnabled = true,
                pendingRecovery = false,
            ),
        )
        assertFalse(
            darkDetailOpenCategoryPickerOnLoad(
                openCategoryPickerOnLoad = true,
                detail = detail(isVoided = true),
                actionsEnabled = true,
                pendingRecovery = false,
            ),
        )
        assertFalse(darkDetailOpenCategoryPickerOnLoad(true, editable, actionsEnabled = false, pendingRecovery = false))
        assertFalse(darkDetailOpenCategoryPickerOnLoad(true, editable, actionsEnabled = true, pendingRecovery = true))
    }

    @Test
    fun systemBackSharesTheInlineAwareDismissOrderWithTopBarBack() {
        assertEquals(
            DarkDetailDismissStep.IGNORE_SUBMITTING,
            darkDetailDismissStep(anySubmitting = true, inlineEditing = false, categoryPickerOpen = false),
        )
        assertEquals(
            DarkDetailDismissStep.IGNORE_SUBMITTING,
            darkDetailDismissStep(anySubmitting = true, inlineEditing = true, categoryPickerOpen = true),
        )
        assertEquals(
            DarkDetailDismissStep.CANCEL_INLINE_EDIT,
            darkDetailDismissStep(anySubmitting = false, inlineEditing = true, categoryPickerOpen = false),
        )
        // An open inline draft cancels first even when the category picker is also open.
        assertEquals(
            DarkDetailDismissStep.CANCEL_INLINE_EDIT,
            darkDetailDismissStep(anySubmitting = false, inlineEditing = true, categoryPickerOpen = true),
        )
        assertEquals(
            DarkDetailDismissStep.CLOSE_CATEGORY_PICKER,
            darkDetailDismissStep(anySubmitting = false, inlineEditing = false, categoryPickerOpen = true),
        )
        assertEquals(
            DarkDetailDismissStep.DISMISS,
            darkDetailDismissStep(anySubmitting = false, inlineEditing = false, categoryPickerOpen = false),
        )
    }

    @Test
    fun exactDecimalAmountValidationAndInputFilterNeverUsesFloatingPoint() {
        assertEquals(1_234L, darkInlineAmountMinorUnits("12.34", cny))
        assertEquals(1_230L, darkInlineAmountMinorUnits("12.3", cny))
        assertEquals(1_200L, darkInlineAmountMinorUnits("12", cny))
        assertNull(darkInlineAmountMinorUnits("12.345", cny))
        assertNull(darkInlineAmountMinorUnits("0.00", cny))
        assertNull(darkInlineAmountMinorUnits("-12.34", cny))
        assertNull(darkInlineAmountMinorUnits("abc", cny))
        assertNull(darkInlineAmountMinorUnits("", cny))
        assertNull(darkInlineAmountMinorUnits("12.34", null))
        assertNotNull(darkInlineAmountMinorUnits("12.34", cny))

        assertTrue(darkInlineAmountValid("12.34", cny))
        assertFalse(darkInlineAmountValid("", cny))

        assertEquals("12.34", darkInlineAmountInput("12.3a4"))
        assertEquals("12.34", darkInlineAmountInput("12..34"))
        assertEquals("1234", darkInlineAmountInput("1,234"))
        assertEquals("12.34", darkInlineAmountInput("-12.34"))
    }

    @Test
    fun maskingHidesUnfocusedAmountAndRevealsFocusedDraft() {
        assertEquals(
            "\u2022\u2022\u2022\u2022",
            darkDetailInlineAmountDisplay(draft = "12.34", masked = true, focused = false),
        )
        assertEquals(
            "12.34",
            darkDetailInlineAmountDisplay(draft = "12.34", masked = true, focused = true),
        )
        assertEquals(
            "12.34",
            darkDetailInlineAmountDisplay(draft = "12.34", masked = false, focused = false),
        )
    }

    @Test
    fun systemBackAlwaysRoutesThroughTheRootRecordHandlerWhenRegistered() {
        assertFalse(darkDetailSystemBackInvoke(recordHandler = null, isNested = false))
        assertTrue(darkDetailSystemBackInvoke(recordHandler = null, isNested = true))
        var invocations = 0
        val recordHandler = {
            invocations += 1
            true
        }
        assertTrue(darkDetailSystemBackInvoke(recordHandler, isNested = false))
        assertTrue(darkDetailSystemBackInvoke(recordHandler, isNested = true))
        assertEquals(2, invocations)
        assertFalse(
            darkDetailSystemBackInvoke(
                recordHandler = { false },
                isNested = false,
            ),
        )
    }
}
