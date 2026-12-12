package com.unifiedledger.ui.hig.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.application.CollectDraft
import com.unifiedledger.application.EntryType
import com.unifiedledger.application.ExpenseDraft
import com.unifiedledger.application.IncomeDraft
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LendDraft
import com.unifiedledger.application.ManualExpenseOptions
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualLendingOptions
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.ParseManualExpenseOccurredAt
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RefundReceiptDraft
import com.unifiedledger.application.TransferDraft
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.parseExactDecimalLenient
import com.unifiedledger.ui.CounterpartyDialog
import com.unifiedledger.ui.ExpressionPreview
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503DraftErrors
import com.unifiedledger.ui.P503DraftValidation
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.RefundCandidatesView
import com.unifiedledger.ui.TagMerchantSelectionOptions
import com.unifiedledger.ui.components.hig.HIG_ACCOUNT_PICKER_TITLE
import com.unifiedledger.ui.components.hig.HIG_SHEET_BOTTOM_PADDING
import com.unifiedledger.ui.components.hig.HigAccountPicker
import com.unifiedledger.ui.components.hig.HigAmountField
import com.unifiedledger.ui.components.hig.HigCategoryChip
import com.unifiedledger.ui.components.hig.HigCategoryChipRow
import com.unifiedledger.ui.components.hig.HigFloatingField
import com.unifiedledger.ui.components.hig.HigKeypad
import com.unifiedledger.ui.components.hig.HigPickerAction
import com.unifiedledger.ui.components.hig.HigPickerOption
import com.unifiedledger.ui.components.hig.HigPickerSpec
import com.unifiedledger.ui.components.hig.HigSheet
import com.unifiedledger.ui.components.hig.HigSheetConfirm
import com.unifiedledger.ui.components.hig.HigSheetVariant
import com.unifiedledger.ui.components.hig.higAmountDisplayText
import com.unifiedledger.ui.components.hig.higCategoryChips
import com.unifiedledger.ui.entryTypeChoices
import com.unifiedledger.ui.entryTypeLabel
import com.unifiedledger.ui.expressionRejectionText
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHEET_HEIGHT_FRACTION
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.occurredAtFromLocalDateTime
import com.unifiedledger.ui.occurredAtPickerInitialMillis
import com.unifiedledger.ui.occurredAtPickerLocalDate
import com.unifiedledger.ui.occurredAtTimeZone
import com.unifiedledger.ui.refundCandidateRowText
import com.unifiedledger.ui.refundCandidatesNotice
import com.unifiedledger.ui.refundCandidatesRetryable
import com.unifiedledger.ui.refundCandidatesView
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toLocalDateTime
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.time.Instant

/** 记一笔占屏比：与组件库的轻二级 Sheet 同档（92%，留出上一页的一条边）。 */
internal const val HIG_ENTRY_SHEET_HEIGHT_FRACTION: Float = MIUIX_SHEET_HEIGHT_FRACTION

/** 顶栏右列主按钮沿用既有「继续」文案（D-S3-1：不改既有产品文案）. */
internal const val HIG_ENTRY_CONTINUE_LABEL: String = "继续"

/** 账户叠层的关闭文案由 `HigAccountPicker` 自带（沿用既有「关闭」）. */
private const val HIG_ENTRY_ABSENT_VALUE = "—"

private const val HIG_ENTRY_OCCURRED_AT_LABEL = "发生时间"
private const val HIG_ENTRY_OCCURRED_AT_PICK_LABEL = "选择"
private const val HIG_ENTRY_NOTE_LABEL = "备注（可选）"
private const val HIG_ENTRY_FEE_LABEL = "手续费"
private const val HIG_ENTRY_PRINCIPAL_LABEL = "本金"
private const val HIG_ENTRY_INTEREST_LABEL = "利息"
private const val HIG_ENTRY_EXPRESSION_LABEL = "金额算式（可选：+ - × ÷ 与括号）"
private const val HIG_ENTRY_EVALUATE_LABEL = "计算"
private const val HIG_ENTRY_APPLY_LABEL = "应用到金额"
private const val HIG_ENTRY_TAGS_LABEL = "标签（可选，可多选）"
private const val HIG_ENTRY_TAG_EMPTY_LABEL = "当前没有可选的标签。"
private const val HIG_ENTRY_MERCHANTS_LABEL = "商家（可选，最多一个）"
private const val HIG_ENTRY_NO_MERCHANT_LABEL = "不关联商家"
private const val HIG_ENTRY_COUNTERPARTY_LABEL = "往来对象"
private const val HIG_ENTRY_RENAME_LABEL = "改名"
private const val HIG_ENTRY_NEW_COUNTERPARTY_LABEL = "新建往来对象"
private const val HIG_ENTRY_ORIGINAL_TRANSACTION_LABEL = "原交易"

/**
 * The dirty-content predicate: an amount above zero, a chosen category, any typed note, any chosen tag
 * or a chosen merchant makes the draft dirty, so no gesture and no exit may discard it silently. Pure,
 * so the rule is asserted without a composition.
 *
 * D-375 第 11 条 put it in front of two exits: the drag-to-dismiss gesture (§9.14) simply is not
 * offered while dirty, and the top bar's 取消 plus the system back ask for a confirmation first
 * ([higEntryNeedsDiscardConfirm]). The P8 editor never reads it (D-375 第 17 条).
 */
internal fun higEntryIsDirty(
    draft: TypedEntryDraft,
    currencyPrecision: Int,
): Boolean =
    higEntryAmountIsPositive(draft.amountText, currencyPrecision) ||
        draft.categoryId != null ||
        draft.note.isNotEmpty() ||
        draft.tagIds.isNotEmpty() ||
        draft.merchantId != null

/**
 * D-375 第 11 条: only the HIG family asks before it throws a typed draft away, and only when the draft
 * carries content ([higEntryIsDirty]). The P8 editor's cancel keeps its direct-close path, so the P8
 * suite's bytes and behaviour stay unchanged.
 */
internal fun higEntryNeedsDiscardConfirm(
    designFamily: UiDesignFamily,
    draft: TypedEntryDraft,
    currencyPrecision: Int,
): Boolean = designFamily == UiDesignFamily.HIG && higEntryIsDirty(draft, currencyPrecision)

/** Exact `> 0` on the typed amount text; an unparseable text is not positive (integer minor units only). */
internal fun higEntryAmountIsPositive(
    text: String,
    currencyPrecision: Int,
): Boolean = (parseExactDecimalLenient(text, currencyPrecision) ?: 0L) > 0L

/**
 * The §9.14 save button's enabled projection: the existing validation's error set must be clear AND the
 * amount must be above zero. The spec names two conditions (金额 ≤ 0 或未选分类) as the floor; the
 * existing gate is the ceiling and D-S3-3 keeps using it, so the button can never dispatch a Continue
 * the reducer would reject.
 */
internal fun higEntrySaveEnabled(
    errors: P503DraftErrors,
    amountText: String,
    currencyPrecision: Int,
): Boolean = !errors.hasErrors && higEntryAmountIsPositive(amountText, currencyPrecision)

/** Which per-type callback the sheet's amount field writes through (E-1's main amount field). */
internal enum class HigEntryAmountField {
    /** `UpdateAmount`: 支出、收入、退款到账. */
    Primary,

    /** `UpdateTransferDestinationCredit`: 转账的到账本金. */
    TransferCredit,

    /** `UpdateLendAmount`: 借出金额. */
    LendAmount,

    /** `UpdateCollectTotal`: 实收总额. */
    CollectTotal,
}

/** The type's main amount field (E-1): the same one the P8 editor writes, never a second amount. */
internal fun higEntryAmountField(draft: TypedEntryDraft): HigEntryAmountField =
    when (draft) {
        is TransferDraft -> HigEntryAmountField.TransferCredit
        is LendDraft -> HigEntryAmountField.LendAmount
        is CollectDraft -> HigEntryAmountField.CollectTotal
        is ExpenseDraft, is IncomeDraft, is RefundReceiptDraft -> HigEntryAmountField.Primary
    }

/**
 * The draft to ask the EXISTING amount validation about, for one keypad candidate (F4).
 *
 * The P8 aggregate `amountFormatError` folds every amount component of a type into one value, so a bad
 * 本金/利息/手续费 looked like "this field is invalid" and the keypad silently stopped writing the field
 * the user was typing on — the screen then showed a total the draft did not hold. Blanking the OTHER
 * components leaves exactly one amount in the probe, so the answer is about the field being written and
 * nothing else. Pure, so the projection is asserted without a parser.
 */
internal fun higEntryAmountProbeDraft(
    draft: TypedEntryDraft,
    candidate: String,
): TypedEntryDraft =
    when (val withAmount = draft.withAmountText(candidate)) {
        is CollectDraft -> withAmount.copy(principal = "", interest = "")
        is TransferDraft -> withAmount.copy(fee = "")
        else -> withAmount
    }

/** §9.16's type segment: the frozen type projection's labels, in the same order (six when refund is wired). */
internal fun higEntryTypeSegmentLabels(refundEntryAvailable: Boolean): List<String> = entryTypeChoices(refundEntryAvailable).map(::entryTypeLabel)

/** The segment index of the draft's own type; `-1` when the projection does not offer it. */
internal fun higEntryTypeSegmentIndex(
    draft: TypedEntryDraft,
    refundEntryAvailable: Boolean,
): Int = entryTypeChoices(refundEntryAvailable).indexOf(draft.entryType)

/** 键值区的主账户行标签：沿用既有字段文案. */
internal fun higEntryAccountRowLabel(draft: TypedEntryDraft): String =
    when (draft) {
        is IncomeDraft -> "收款账户"
        is TransferDraft -> "转出账户"
        is LendDraft -> "出资账户"
        is CollectDraft, is RefundReceiptDraft -> "到账账户"
        is ExpenseDraft -> "支付账户"
    }

/** The sheet's 顶栏标题: the existing per-type page title, verbatim (D-S3-1: 不改既有文案). */
internal fun higEntrySheetTitle(draft: TypedEntryDraft): String =
    when (draft) {
        is ExpenseDraft -> "新增手工支出"
        is IncomeDraft -> "新增手工收入"
        is TransferDraft -> "新增手工转账"
        is LendDraft -> "新增手工借出"
        is CollectDraft -> "新增手工收回"
        is RefundReceiptDraft -> "新增退款到账"
    }

/** The amount frame's label, verbatim per type (the same strings the P8 editor's amount fields carry). */
internal fun higEntryAmountLabel(
    draft: TypedEntryDraft,
    currencyCode: String,
): String =
    when (draft) {
        is TransferDraft -> "到账本金（$currencyCode）"
        is LendDraft -> "借出金额（$currencyCode）"
        is CollectDraft -> "实收总额（$currencyCode）"
        is RefundReceiptDraft -> "退款金额（$currencyCode）"
        is ExpenseDraft, is IncomeDraft -> "金额（$currencyCode）"
    }

/**
 * The entry sheet's one wiring bundle: every callback the P8 editor passes, so the HIG sheet drives the
 * SAME events and the reducer sees exactly what it sees today (D-S3-1). All defaults are no-ops, so a
 * caller compiles the same sheet with only the actions its surface wires; the two calculator callbacks
 * are nullable because the P8 editor renders that section only when the host wired them.
 */
internal data class HigEntrySheetActions(
    val onSelectEntryType: (EntryType) -> Unit = {},
    val onUpdateAmount: (String) -> Unit = {},
    val onUpdateNote: (String) -> Unit = {},
    val onUpdatePaymentAccount: (AccountId) -> Unit = {},
    val onUpdateCategory: (CategoryId) -> Unit = {},
    val onToggleTag: (TagId) -> Unit = {},
    val onSelectMerchant: (MerchantId?) -> Unit = {},
    val onUpdateReceivingAccount: (AccountId) -> Unit = {},
    val onUpdateIncomeCategory: (CategoryId) -> Unit = {},
    val onUpdateTransferSourceAccount: (AccountId) -> Unit = {},
    val onUpdateTransferDestinationAccount: (AccountId) -> Unit = {},
    val onUpdateTransferDestinationCredit: (String) -> Unit = {},
    val onUpdateTransferFee: (String) -> Unit = {},
    val onUpdateTransferFeeCategory: (CategoryId) -> Unit = {},
    val onUpdateLendCounterparty: (CounterpartyId) -> Unit = {},
    val onUpdateLendFundingAccount: (AccountId) -> Unit = {},
    val onUpdateLendAmount: (String) -> Unit = {},
    val onUpdateCollectCounterparty: (CounterpartyId) -> Unit = {},
    val onUpdateCollectDestinationAccount: (AccountId) -> Unit = {},
    val onUpdateCollectTotal: (String) -> Unit = {},
    val onUpdateCollectPrincipal: (String) -> Unit = {},
    val onUpdateCollectInterest: (String) -> Unit = {},
    val onUpdateCollectInterestCategory: (CategoryId) -> Unit = {},
    val onSelectRefundOriginal: (TransactionId) -> Unit = {},
    val onRetryRefundCandidates: () -> Unit = {},
    val onEvaluateExpression: ((String) -> Unit)? = null,
    val onApplyExpression: (() -> Unit)? = null,
    val onCounterpartyEvent: (P503UiEvent) -> Unit = {},
    val onCounterpartyFormSubmit: (CounterpartyDialog) -> Unit = {},
)

/** The pickers the sheet can open as its §9.15 second layer. */
private enum class HigEntryPicker { PrimaryAccount, SecondaryAccount, Counterparty, RefundOriginal }

/**
 * The HIG 记账 Sheet (spec §10.4; D-S3-1/D-S3-2/D-S3-3/D-S3-4/D-S3-5/D-S3-9): the HIG family's whole
 * entry surface — the §9.14 container, the §9.16 type segment, the §10.4 amount frame, the §9.22
 * category chips and keypad, the §9.15 account overlay and the §9.12 floating fields.
 *
 * It replaces the P8 editor's LAYOUT only: every value, event, string and validation is the one the P8
 * body uses. The draft writes go through the same callbacks, the amount still lands as TEXT through the
 * existing parser ([higEntrySaveEnabled] reads that same validation), and the type switch dispatches the
 * same `SelectEntryType`. The keypad types into the pure accumulator and only its parsed text reaches
 * the draft (D-S3-3); the display honours `LocalAmountMask` while the draft keeps the raw text (D-S3-9).
 *
 * The second layer (§9.15) is composed here as the sheet's sibling so it can escape the sheet's clip:
 * the account / counterparty / original-transaction pickers are the same Medium container, and the one
 * that is open closes before the sheet does, through its own 关闭 or by selecting a row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HigEntrySheet(
    draft: TypedEntryDraft,
    validation: P503DraftValidation,
    currency: CurrencyUnit,
    ledgerClock: LedgerClock,
    parseOccurredAt: ParseManualExpenseOccurredAt,
    occurredAtText: String,
    onOccurredAtTextChange: (String) -> Unit,
    onUpdateOccurredAt: (Instant) -> Unit,
    onContinue: (() -> Unit)?,
    onClose: (() -> Unit)?,
    actions: HigEntrySheetActions = HigEntrySheetActions(),
    options: ManualExpenseOptions = ManualExpenseOptions(emptyList(), emptyList()),
    incomeOptions: ManualIncomeOptions = ManualIncomeOptions(emptyList(), emptyList()),
    transferOptions: ManualTransferOptions = ManualTransferOptions(emptyList(), emptyList()),
    lendingOptions: ManualLendingOptions = ManualLendingOptions(emptyList(), emptyList()),
    refundEntryAvailable: Boolean = false,
    refundCandidates: ManualRefundCandidatesResult? = null,
    tagMerchantOptions: TagMerchantSelectionOptions? = null,
    expressionPreview: ExpressionPreview? = null,
    counterpartyDialog: CounterpartyDialog? = null,
    banner: (@Composable () -> Unit)? = null,
) {
    val errors = validation.errors(draft, currency)
    val choices = entryTypeChoices(refundEntryAvailable)
    val currencyCode = higEntryCurrencyCode(draft, options, incomeOptions, transferOptions, lendingOptions)
    var openPicker by remember { mutableStateOf<HigEntryPicker?>(null) }
    var occurredAtParseError by remember { mutableStateOf(false) }
    var datePickerOpen by remember { mutableStateOf(false) }
    var timePickerOpen by remember { mutableStateOf(false) }
    var pickedLocalDate by remember { mutableStateOf<LocalDate?>(null) }
    var expressionText by remember { mutableStateOf("") }
    // D-S3-3: the keypad owns this local shape; the draft only ever receives its parsed TEXT.
    var amountText by remember(draft.entryType) { mutableStateOf(draft.amountText) }
    var pushedText by remember(draft.entryType) { mutableStateOf(draft.amountText) }
    LaunchedEffect(draft.amountText) {
        if (draft.amountText != pushedText) {
            amountText = draft.amountText
            pushedText = draft.amountText
        }
    }
    val accumulator = HigAmountAccumulator.fromText(amountText)
    val masked = LocalAmountMask.current
    val amountWrite: (String) -> Unit =
        when (higEntryAmountField(draft)) {
            HigEntryAmountField.Primary -> actions.onUpdateAmount
            HigEntryAmountField.TransferCredit -> actions.onUpdateTransferDestinationCredit
            HigEntryAmountField.LendAmount -> actions.onUpdateLendAmount
            HigEntryAmountField.CollectTotal -> actions.onUpdateCollectTotal
        }
    val pushAmount: (HigAmountAccumulator) -> Unit = { next ->
        amountText = next.raw
        val candidate = next.amountText
        // F4: gate on THIS field's own parse — the probe draft blanks the other amount components, so a
        // bad 本金/利息/手续费 can never stop the keypad from writing the field the user is typing on.
        if (validation.errors(higEntryAmountProbeDraft(draft, candidate), currency).amountFormatError == null) {
            pushedText = candidate
            amountWrite(candidate)
        }
    }
    val saveEnabled = higEntrySaveEnabled(errors, draft.amountText, currency.precision)
    val dirty = higEntryIsDirty(draft, currency.precision)
    val continueAction: () -> Unit = {
        if (onContinue != null) {
            if (validation.occurredAtTextReconciles(occurredAtText, draft.occurredAt)) {
                onContinue.invoke()
            } else {
                occurredAtParseError = true
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        HigSheet(
            title = higEntrySheetTitle(draft),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxHeight(HIG_ENTRY_SHEET_HEIGHT_FRACTION),
            variant = HigSheetVariant.Large,
            onCancel = onClose,
            confirm =
                if (onContinue == null) {
                    null
                } else {
                    HigSheetConfirm(label = HIG_ENTRY_CONTINUE_LABEL, enabled = saveEnabled, onClick = continueAction)
                },
            // §11.4 + D-S3-6: the new gesture must not discard typed content; 取消 keeps the existing path.
            onDragDismiss = if (dirty) null else onClose,
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                ) {
                    // 横幅是宿主给的内容（P8 编辑器的两种冲突/驳回横幅），仍按页面边距 16 内缩；
                    // 本批只把正文的分组/行/按钮换成组件库件，横幅本身不动。
                    banner?.let { bannerContent ->
                        Box(Modifier.padding(horizontal = 16.dp)) { bannerContent() }
                    }
                    // F7 (§13 优先于 §9.16 的六列等分): six equal columns cannot hold their labels at
                    // 1.3× on a 360dp screen, so the entry type switch is the scrollable variant with
                    // intrinsic item widths. `HigSegmented` keeps the settings page's three items.
                    Box(Modifier.padding(horizontal = MIUIX_CARD_INSET)) {
                        HigEntryTypeSegment(
                            items = higEntryTypeSegmentLabels(refundEntryAvailable),
                            selectedIndex = higEntryTypeSegmentIndex(draft, refundEntryAvailable),
                            onSelect = { index -> choices.getOrNull(index)?.let(actions.onSelectEntryType) },
                        )
                    }
                    Box(Modifier.padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 8.dp)) {
                        HigAmountField(
                            label = higEntryAmountLabel(draft, currencyCode),
                            text = higAmountDisplayText(accumulator.displayText, masked),
                            currencyCode = currencyCode,
                            isError = errors.missingAmount || errors.amountFormatError != null,
                            supportingText = higEntryAmountSupportingText(draft, errors),
                        )
                    }
                    val chips = higEntryChips(draft, errors, options, incomeOptions, transferOptions, lendingOptions)
                    if (chips.isNotEmpty()) {
                        HigCategoryChipRow(
                            chips = chips,
                            onSelect = { id ->
                                when (draft) {
                                    is TransferDraft -> actions.onUpdateTransferFeeCategory(CategoryId(id))
                                    is CollectDraft -> actions.onUpdateCollectInterestCategory(CategoryId(id))
                                    is IncomeDraft -> actions.onUpdateIncomeCategory(CategoryId(id))
                                    else -> actions.onUpdateCategory(CategoryId(id))
                                }
                            },
                        )
                    }
                    Box(Modifier.padding(top = 12.dp)) {
                        HigEntryKeyValueSection(
                            draft = draft,
                            options = options,
                            incomeOptions = incomeOptions,
                            transferOptions = transferOptions,
                            lendingOptions = lendingOptions,
                            refundCandidates = refundCandidates,
                            onOpenPicker = { openPicker = it },
                        )
                    }
                    Box(Modifier.padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 12.dp)) {
                        HigFloatingField(
                            label = HIG_ENTRY_OCCURRED_AT_LABEL,
                            text = occurredAtText,
                            onTextChange = { newText ->
                                onOccurredAtTextChange(newText)
                                val parsed = parseOccurredAt.parse(newText, ledgerClock)
                                occurredAtParseError =
                                    parsed is ParseManualExpenseOccurredAt.Result.Invalid &&
                                    newText.isNotBlank()
                                if (parsed is ParseManualExpenseOccurredAt.Result.Valid) {
                                    onUpdateOccurredAt(parsed.instant)
                                }
                            },
                            isError = occurredAtParseError || errors.missingOccurredAt,
                            supportingText = higEntryOccurredAtSupportingText(occurredAtParseError, errors),
                            trailing = {
                                // F9: the P8 entry carries `contentDescription = "选择发生时间"`; the HIG
                                // face restores that exact announcement on its own picker entry.
                                HigEntryOccurredAtPickButton(onClick = { datePickerOpen = true })
                            },
                        )
                    }
                    if (draft !is RefundReceiptDraft) {
                        Box(Modifier.padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 12.dp)) {
                            HigFloatingField(
                                label = HIG_ENTRY_NOTE_LABEL,
                                text = draft.note,
                                onTextChange = actions.onUpdateNote,
                            )
                        }
                    }
                    HigEntryExtraFields(
                        draft = draft,
                        actions = actions,
                        errors = errors,
                        expressionPreview = expressionPreview,
                        expressionText = expressionText,
                        onExpressionTextChange = { expressionText = it },
                        tagMerchantOptions = tagMerchantOptions,
                    )
                    Box(Modifier.padding(bottom = 12.dp))
                }
                HigKeypad(
                    onDigit = { digit -> pushAmount(accumulator.appendDigit(digit)) },
                    onDecimalPoint = { pushAmount(accumulator.appendDecimalPoint()) },
                    onBackspace = { pushAmount(accumulator.backspace()) },
                )
                Box(Modifier.padding(bottom = HIG_SHEET_BOTTOM_PADDING))
            }
        }
        val picker = openPicker
        if (picker != null) {
            HigEntryPickerLayer(
                picker = picker,
                draft = draft,
                options = options,
                incomeOptions = incomeOptions,
                transferOptions = transferOptions,
                lendingOptions = lendingOptions,
                refundCandidates = refundCandidates,
                actions = actions,
                onDismiss = { openPicker = null },
            )
        }
    }
    HigEntryDialogs(
        draft = draft,
        ledgerClock = ledgerClock,
        datePickerOpen = datePickerOpen,
        timePickerOpen = timePickerOpen,
        pickedLocalDate = pickedLocalDate,
        onPickedLocalDate = { pickedLocalDate = it },
        onDatePickerOpenChange = { datePickerOpen = it },
        onTimePickerOpenChange = { timePickerOpen = it },
        onOccurredAtTextChange = onOccurredAtTextChange,
        onUpdateOccurredAt = onUpdateOccurredAt,
        onOccurredAtParseError = { occurredAtParseError = it },
        counterpartyDialog = counterpartyDialog,
        actions = actions,
    )
}

/** The currency of the selected account, derived exactly as the P8 body derives it (never free text). */
internal fun higEntryCurrencyCode(
    draft: TypedEntryDraft,
    options: ManualExpenseOptions,
    incomeOptions: ManualIncomeOptions,
    transferOptions: ManualTransferOptions,
    lendingOptions: ManualLendingOptions,
): String =
    when (draft) {
        is IncomeDraft -> incomeOptions.receivingAccounts.firstOrNull { it.accountId == draft.primaryAccountId }
        is TransferDraft -> transferOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.sourceAccountId }
        is RefundReceiptDraft -> transferOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.destinationAccountId }
        is LendDraft -> lendingOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.fundingAccountId }
        is CollectDraft -> lendingOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.destinationAccountId }
        is ExpenseDraft -> options.paymentAccounts.firstOrNull { it.accountId == draft.primaryAccountId }
    }?.currency?.code ?: HIG_ENTRY_ABSENT_VALUE

/** The amount frame's supporting copy, verbatim per type (the P8 editor's own strings). */
private fun higEntryAmountSupportingText(
    draft: TypedEntryDraft,
    errors: P503DraftErrors,
): String? =
    when (draft) {
        is TransferDraft -> "转出金额 = 到账本金 + 手续费"
        is RefundReceiptDraft ->
            when {
                errors.missingAmount -> "请输入金额"
                errors.amountFormatError != null -> "金额格式无效"
                else -> "退款金额不超过原交易的支出金额与剩余可退金额"
            }
        is ExpenseDraft, is IncomeDraft ->
            when {
                errors.missingAmount -> "请输入金额"
                errors.amountFormatError != null -> "金额格式无效"
                else -> "金额示例：11、35.8 或 35.80"
            }
        is LendDraft, is CollectDraft -> null
    }

/** The occurred-at field's supporting copy, verbatim from the P8 editor. */
private fun higEntryOccurredAtSupportingText(
    parseError: Boolean,
    errors: P503DraftErrors,
): String =
    when {
        parseError -> "无法识别的时间格式，示例：2026-09-15 08:30 或 2026-09-15T00:30:00Z"
        errors.missingOccurredAt -> "请输入发生时间"
        else -> "示例：2026-09-15 08:30 或 2026-09-15T00:30:00Z"
    }

/** The type's §4.3 chip row: the category choice that type actually offers (D-S3-4). */
internal fun higEntryChips(
    draft: TypedEntryDraft,
    errors: P503DraftErrors,
    options: ManualExpenseOptions,
    incomeOptions: ManualIncomeOptions,
    transferOptions: ManualTransferOptions,
    lendingOptions: ManualLendingOptions,
): List<HigCategoryChip> =
    when (draft) {
        is ExpenseDraft -> higCategoryChips(options.expenseCategories.map { it.categoryId.value to it.label }, draft.categoryId?.value)
        is IncomeDraft -> higCategoryChips(incomeOptions.incomeCategories.map { it.categoryId.value to it.label }, draft.categoryId?.value)
        // The fee category is only meaningful (and required) when the fee is positive (T-4).
        is TransferDraft ->
            if (!errors.transferFeeCategoryRequired) {
                emptyList()
            } else {
                higCategoryChips(transferOptions.feeCategories.map { it.categoryId.value to it.label }, draft.feeCategoryId?.value)
            }
        is CollectDraft -> higCategoryChips(lendingOptions.interestCategories.map { it.categoryId.value to it.label }, draft.interestCategoryId?.value)
        // The refund inherits its category read-only (D-312), so it offers no chip.
        is LendDraft, is RefundReceiptDraft -> emptyList()
    }

/**
 * 记一笔正文的键值区：每个类型自己那几行，每行打开 §9.15 的第二层。2026-12-12 外观迁移（D-375）：
 * 旧族的分组列表换成一张组件库里那张卡片 + 组件库行，行尾是既有的值（单行、超长按原样截断）和导航
 * 雪佛龙；点击仍只打开对应的选择层，行的顺序与文案不变。
 */
@Composable
private fun HigEntryKeyValueSection(
    draft: TypedEntryDraft,
    options: ManualExpenseOptions,
    incomeOptions: ManualIncomeOptions,
    transferOptions: ManualTransferOptions,
    lendingOptions: ManualLendingOptions,
    refundCandidates: ManualRefundCandidatesResult?,
    onOpenPicker: (HigEntryPicker) -> Unit,
) {
    MiuixCardGroup {
        when (draft) {
            is ExpenseDraft ->
                HigEntryPickerRow(
                    title = higEntryAccountRowLabel(draft),
                    value = higEntryAccountOptionLabel(options.paymentAccounts, draft.primaryAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.PrimaryAccount) },
                )
            is IncomeDraft ->
                HigEntryPickerRow(
                    title = higEntryAccountRowLabel(draft),
                    value = higEntryAccountOptionLabel(incomeOptions.receivingAccounts, draft.primaryAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.PrimaryAccount) },
                )
            is TransferDraft -> {
                HigEntryPickerRow(
                    title = "转出账户",
                    value = higEntryAccountOptionLabel(transferOptions.ownedAssetAccounts, draft.sourceAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.PrimaryAccount) },
                )
                MiuixRowDivider()
                HigEntryPickerRow(
                    title = "转入账户",
                    value = higEntryAccountOptionLabel(transferOptions.ownedAssetAccounts, draft.destinationAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.SecondaryAccount) },
                )
            }
            is LendDraft -> {
                HigEntryPickerRow(
                    title = HIG_ENTRY_COUNTERPARTY_LABEL,
                    value = higEntryCounterpartyName(lendingOptions, draft.counterpartyId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.Counterparty) },
                )
                MiuixRowDivider()
                HigEntryPickerRow(
                    title = "出资账户",
                    value = higEntryAccountOptionLabel(lendingOptions.ownedAssetAccounts, draft.fundingAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.PrimaryAccount) },
                )
            }
            is CollectDraft -> {
                HigEntryPickerRow(
                    title = HIG_ENTRY_COUNTERPARTY_LABEL,
                    value = higEntryCounterpartyName(lendingOptions, draft.counterpartyId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.Counterparty) },
                )
                MiuixRowDivider()
                HigEntryPickerRow(
                    title = "到账账户",
                    value = higEntryAccountOptionLabel(lendingOptions.ownedAssetAccounts, draft.destinationAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.PrimaryAccount) },
                )
            }
            is RefundReceiptDraft -> {
                HigEntryPickerRow(
                    title = HIG_ENTRY_ORIGINAL_TRANSACTION_LABEL,
                    value = higEntryRefundOriginalLabel(draft, refundCandidates),
                    onClick = { onOpenPicker(HigEntryPicker.RefundOriginal) },
                )
                MiuixRowDivider()
                HigEntryPickerRow(
                    title = "到账账户",
                    value = higEntryAccountOptionLabel(transferOptions.ownedAssetAccounts, draft.destinationAccountId?.value),
                    onClick = { onOpenPicker(HigEntryPicker.PrimaryAccount) },
                )
            }
        }
    }
}

/**
 * 一行「标签 + 右侧值 + 雪佛龙」的选择入口：整行可点（打开对应的选择层），值单行显示、超长按原样截断
 * （与旧族行的 `maxLines = 1` 一致），行尾的雪佛龙只是「这里还能往里走」的指示。
 */
@Composable
private fun HigEntryPickerRow(
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
        onClick = onClick,
        endActions = {
            Text(
                text = value,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = MiuixIcons.ChevronForward,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                modifier = Modifier.size(16.dp),
            )
        },
    )
}

/** One account option's `label（CODE）`; an unresolved selection reads the absent placeholder. */
internal fun higEntryAccountOptionLabel(
    options: List<PaymentAccountOption>,
    selectedId: String?,
): String {
    val option = options.firstOrNull { it.accountId.value == selectedId } ?: return HIG_ENTRY_ABSENT_VALUE
    return "${option.label}（${option.currency.code}）"
}

/** The selected counterparty's display name; an unresolved one reads the absent placeholder. */
internal fun higEntryCounterpartyName(
    lendingOptions: ManualLendingOptions,
    selectedId: String?,
): String = lendingOptions.counterparties.firstOrNull { it.counterpartyId.value == selectedId }?.name ?: HIG_ENTRY_ABSENT_VALUE

/** The refund's selected original-transaction line, else the candidate page's own notice. */
internal fun higEntryRefundOriginalLabel(
    draft: RefundReceiptDraft,
    refundCandidates: ManualRefundCandidatesResult?,
): String {
    val view = refundCandidatesView(refundCandidates)
    if (view is RefundCandidatesView.Loaded) {
        val row = view.rows.firstOrNull { it.transactionId == draft.originalTransactionId }
        if (row != null) return refundCandidateRowText(row)
    }
    return refundCandidatesNotice(view) ?: HIG_ENTRY_ABSENT_VALUE
}

/** The type-specific fields the primary chain does not cover, in the P8 editor's own copy. */
@Composable
private fun HigEntryExtraFields(
    draft: TypedEntryDraft,
    actions: HigEntrySheetActions,
    errors: P503DraftErrors,
    expressionPreview: ExpressionPreview?,
    expressionText: String,
    onExpressionTextChange: (String) -> Unit,
    tagMerchantOptions: TagMerchantSelectionOptions?,
) {
    if (draft is TransferDraft) {
        Box(Modifier.padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 12.dp)) {
            HigFloatingField(
                label = HIG_ENTRY_FEE_LABEL,
                text = draft.fee,
                onTextChange = actions.onUpdateTransferFee,
                numeric = true,
                isError = errors.feeFormatError != null,
                supportingText = if (errors.feeFormatError != null) "手续费格式无效" else "无手续费填 0.00",
            )
        }
    }
    if (draft is CollectDraft) {
        Box(Modifier.padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 12.dp)) {
            HigFloatingField(
                label = HIG_ENTRY_PRINCIPAL_LABEL,
                text = draft.principal,
                onTextChange = actions.onUpdateCollectPrincipal,
                numeric = true,
            )
        }
        Box(Modifier.padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 12.dp)) {
            HigFloatingField(
                label = HIG_ENTRY_INTEREST_LABEL,
                text = draft.interest,
                onTextChange = actions.onUpdateCollectInterest,
                numeric = true,
            )
        }
    }
    if (tagMerchantOptions != null && draft !is RefundReceiptDraft) {
        HigEntryAnnotationSection(
            tagMerchantOptions = tagMerchantOptions,
            selectedTagIds = draft.tagIds,
            selectedMerchantId = draft.merchantId,
            actions = actions,
        )
    }
    if (actions.onEvaluateExpression != null && actions.onApplyExpression != null) {
        HigEntryExpressionSection(
            text = expressionText,
            onTextChange = onExpressionTextChange,
            preview = expressionPreview,
            actions = actions,
        )
    }
}

/**
 * The P7-08 optional tag/merchant association, in the new family with the frozen copy.
 *
 * 2026-12-12 外观迁移（D-375）：两段目录改成「组头 + 卡片 + 行」；标签仍是可多选的独立开关（组件库勾选框），
 * 商家仍是单选的单选圈（含「不关联商家」这一项），所以 TalkBack 听到的「可多选 / 只能一个」与原来一致。
 * 行点击仍只派发原来那两个事件，勾选门（当前草稿里已选的 id）一个字都没动。
 */
@Composable
private fun HigEntryAnnotationSection(
    tagMerchantOptions: TagMerchantSelectionOptions,
    selectedTagIds: Set<TagId>,
    selectedMerchantId: MerchantId?,
    actions: HigEntrySheetActions,
) {
    Column(Modifier.padding(top = 12.dp)) {
        MiuixGroupHeader(HIG_ENTRY_TAGS_LABEL)
        if (tagMerchantOptions.tags.isEmpty()) {
            MiuixPageLine(text = HIG_ENTRY_TAG_EMPTY_LABEL)
        } else {
            MiuixCardGroup {
                tagMerchantOptions.tags.forEachIndexed { index, tag ->
                    if (index > 0) MiuixRowDivider()
                    val id = TagId(tag.id)
                    BasicComponent(
                        title = tag.name,
                        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                        onClick = { actions.onToggleTag(id) },
                        endActions = {
                            Checkbox(state = ToggleableState(id in selectedTagIds), onClick = { actions.onToggleTag(id) })
                        },
                    )
                }
            }
        }
        MiuixGroupHeader(HIG_ENTRY_MERCHANTS_LABEL)
        MiuixCardGroup(modifier = Modifier.selectableGroup()) {
            BasicComponent(
                title = HIG_ENTRY_NO_MERCHANT_LABEL,
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                onClick = { actions.onSelectMerchant(null) },
                endActions = {
                    RadioButton(selected = selectedMerchantId == null, onClick = null)
                },
            )
            tagMerchantOptions.merchants.forEach { merchant ->
                MiuixRowDivider()
                val id = MerchantId(merchant.id)
                BasicComponent(
                    title = merchant.name,
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    onClick = { actions.onSelectMerchant(id) },
                    endActions = {
                        RadioButton(selected = selectedMerchantId == id, onClick = null)
                    },
                )
            }
        }
    }
}

/**
 * The P7-02.D calculator, the same strings and the same explicit apply: the input field, the 「计算」
 * text key (enabled exactly when the expression is non-blank) and — only for a valid preview — the
 * parsed value plus the 「应用到金额」 key. 2026-12-12 外观迁移（D-375）：两个键换成组件库的文字键与主
 * 按钮，「计算」是附带的文字键、「应用到金额」是那一段唯一真正落值的动作。
 */
@Composable
private fun HigEntryExpressionSection(
    text: String,
    onTextChange: (String) -> Unit,
    preview: ExpressionPreview?,
    actions: HigEntrySheetActions,
) {
    Column(Modifier.padding(top = 12.dp)) {
        Box(Modifier.padding(horizontal = MIUIX_CARD_INSET)) {
            HigFloatingField(label = HIG_ENTRY_EXPRESSION_LABEL, text = text, onTextChange = onTextChange)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = MIUIX_CARD_INSET, end = MIUIX_CARD_INSET, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixTextKey(
                text = HIG_ENTRY_EVALUATE_LABEL,
                onClick = { actions.onEvaluateExpression?.invoke(text) },
                enabled = text.isNotBlank(),
            )
            when (preview) {
                is ExpressionPreview.Valid -> {
                    Text("= ${preview.displayText}", style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onBackground)
                    MiuixPrimaryButton(
                        text = HIG_ENTRY_APPLY_LABEL,
                        onClick = { actions.onApplyExpression?.invoke() },
                    )
                }
                is ExpressionPreview.Invalid ->
                    Text(
                        expressionRejectionText(preview.code),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                null -> Unit
            }
        }
    }
}

/** The §9.15 layer that is currently open, resolved to its own list and title. */
@Composable
private fun HigEntryPickerLayer(
    picker: HigEntryPicker,
    draft: TypedEntryDraft,
    options: ManualExpenseOptions,
    incomeOptions: ManualIncomeOptions,
    transferOptions: ManualTransferOptions,
    lendingOptions: ManualLendingOptions,
    refundCandidates: ManualRefundCandidatesResult?,
    actions: HigEntrySheetActions,
    onDismiss: () -> Unit,
) {
    val spec: HigPickerSpec =
        when (picker) {
            HigEntryPicker.PrimaryAccount ->
                when (draft) {
                    is IncomeDraft ->
                        higAccountSpec(
                            accounts = incomeOptions.receivingAccounts,
                            selectedId = draft.receivingAccountId?.value,
                            onSelect = { actions.onUpdateReceivingAccount(AccountId(it)) },
                            onDismiss = onDismiss,
                        )
                    is TransferDraft ->
                        higAccountSpec(
                            accounts = transferOptions.ownedAssetAccounts,
                            selectedId = draft.sourceAccountId?.value,
                            onSelect = { actions.onUpdateTransferSourceAccount(AccountId(it)) },
                            onDismiss = onDismiss,
                        )
                    is LendDraft ->
                        higAccountSpec(
                            accounts = lendingOptions.ownedAssetAccounts,
                            selectedId = draft.fundingAccountId?.value,
                            onSelect = { actions.onUpdateLendFundingAccount(AccountId(it)) },
                            onDismiss = onDismiss,
                        )
                    is CollectDraft ->
                        higAccountSpec(
                            accounts = lendingOptions.ownedAssetAccounts,
                            selectedId = draft.destinationAccountId?.value,
                            onSelect = { actions.onUpdateCollectDestinationAccount(AccountId(it)) },
                            onDismiss = onDismiss,
                        )
                    is RefundReceiptDraft ->
                        higAccountSpec(
                            accounts = transferOptions.ownedAssetAccounts,
                            selectedId = draft.destinationAccountId?.value,
                            onSelect = { actions.onUpdatePaymentAccount(AccountId(it)) },
                            onDismiss = onDismiss,
                        )
                    is ExpenseDraft ->
                        higAccountSpec(
                            accounts = options.paymentAccounts,
                            selectedId = draft.paymentAccountId?.value,
                            onSelect = { actions.onUpdatePaymentAccount(AccountId(it)) },
                            onDismiss = onDismiss,
                        )
                }
            HigEntryPicker.SecondaryAccount ->
                higAccountSpec(
                    accounts = transferOptions.ownedAssetAccounts,
                    selectedId = (draft as? TransferDraft)?.destinationAccountId?.value,
                    onSelect = { actions.onUpdateTransferDestinationAccount(AccountId(it)) },
                    onDismiss = onDismiss,
                )
            HigEntryPicker.Counterparty ->
                HigPickerSpec(
                    title = HIG_ENTRY_COUNTERPARTY_LABEL,
                    options =
                        lendingOptions.counterparties.filter { it.active }.map { option ->
                            HigPickerOption(
                                id = option.counterpartyId.value,
                                label = option.name,
                                trailingLabel = HIG_ENTRY_RENAME_LABEL,
                            )
                        },
                    selectedId = (draft as? LendDraft)?.counterpartyId?.value ?: (draft as? CollectDraft)?.counterpartyId?.value,
                    onSelect = { id ->
                        when (draft) {
                            is LendDraft -> actions.onUpdateLendCounterparty(CounterpartyId(id))
                            is CollectDraft -> actions.onUpdateCollectCounterparty(CounterpartyId(id))
                            else -> Unit
                        }
                        onDismiss()
                    },
                    footer = HigPickerAction(label = HIG_ENTRY_NEW_COUNTERPARTY_LABEL, onClick = { actions.onCounterpartyEvent(P503UiEvent.OpenCounterpartyCreateDialog) }),
                    onTrailing = { id ->
                        lendingOptions.counterparties
                            .firstOrNull { it.counterpartyId.value == id }
                            ?.let { actions.onCounterpartyEvent(P503UiEvent.OpenCounterpartyRenameDialog(CounterpartyId(id), it.name)) }
                        Unit
                    },
                )
            HigEntryPicker.RefundOriginal -> {
                val view = refundCandidatesView(refundCandidates)
                HigPickerSpec(
                    title = HIG_ENTRY_ORIGINAL_TRANSACTION_LABEL,
                    options =
                        if (view is RefundCandidatesView.Loaded) {
                            view.rows.map { HigPickerOption(id = it.transactionId.value, label = refundCandidateRowText(it)) }
                        } else {
                            emptyList()
                        },
                    selectedId = (draft as? RefundReceiptDraft)?.originalTransactionId?.value,
                    onSelect = { id ->
                        actions.onSelectRefundOriginal(TransactionId(id))
                        onDismiss()
                    },
                    notice = refundCandidatesNotice(view),
                    retry =
                        if (refundCandidatesRetryable(view)) {
                            HigPickerAction(label = "重试", onClick = actions.onRetryRefundCandidates)
                        } else {
                            null
                        },
                )
            }
        }
    HigAccountPicker(spec = spec, onDismiss = onDismiss)
}

/** The account picker's spec: the §9.15 title, one `label（CODE）` row per owned account. */
private fun higAccountSpec(
    accounts: List<PaymentAccountOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
): HigPickerSpec =
    HigPickerSpec(
        title = HIG_ACCOUNT_PICKER_TITLE,
        options = accounts.map { HigPickerOption(id = it.accountId.value, label = "${it.label}（${it.currency.code}）") },
        selectedId = selectedId,
        onSelect = { id ->
            onSelect(id)
            onDismiss()
        },
    )

/** The editor's three dialogs (date → time, counterparty form), with the P8 editor's exact behaviour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HigEntryDialogs(
    draft: TypedEntryDraft,
    ledgerClock: LedgerClock,
    datePickerOpen: Boolean,
    timePickerOpen: Boolean,
    pickedLocalDate: LocalDate?,
    onPickedLocalDate: (LocalDate) -> Unit,
    onDatePickerOpenChange: (Boolean) -> Unit,
    onTimePickerOpenChange: (Boolean) -> Unit,
    onOccurredAtTextChange: (String) -> Unit,
    onUpdateOccurredAt: (Instant) -> Unit,
    onOccurredAtParseError: (Boolean) -> Unit,
    counterpartyDialog: CounterpartyDialog?,
    actions: HigEntrySheetActions,
) {
    val tokens = LocalUiTokens.current
    if (datePickerOpen) {
        val dateState =
            rememberDatePickerState(
                initialSelectedDateMillis = occurredAtPickerInitialMillis(draft.occurredAt ?: ledgerClock.now()),
            )
        DatePickerDialog(
            onDismissRequest = { onDatePickerOpenChange(false) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = dateState.selectedDateMillis
                        if (millis != null) {
                            onPickedLocalDate(occurredAtPickerLocalDate(millis))
                            onDatePickerOpenChange(false)
                            onTimePickerOpenChange(true)
                        }
                    },
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { onDatePickerOpenChange(false) }) {
                    Text("取消")
                }
            },
            modifier = Modifier.higDismissOnEscape { onDatePickerOpenChange(false) },
        ) {
            DatePicker(state = dateState)
        }
    }
    if (timePickerOpen) {
        val initialLocal = (draft.occurredAt ?: ledgerClock.now()).toLocalDateTime(occurredAtTimeZone)
        val timeState =
            rememberTimePickerState(
                initialHour = initialLocal.hour,
                initialMinute = initialLocal.minute,
                is24Hour = true,
            )
        Dialog(onDismissRequest = { onTimePickerOpenChange(false) }) {
            Surface(
                modifier = Modifier.higDismissOnEscape { onTimePickerOpenChange(false) },
                shape = RoundedCornerShape(tokens.radii.groupedCard),
                tonalElevation = 6.dp,
            ) {
                Column(Modifier.padding(24.dp)) {
                    Text("选择时间", style = tokens.type.headline, color = tokens.label)
                    TimePicker(state = timeState)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { onTimePickerOpenChange(false) }) {
                            Text("取消")
                        }
                        TextButton(
                            onClick = {
                                val pickedDate = pickedLocalDate
                                if (pickedDate != null) {
                                    val local =
                                        LocalDateTime(
                                            pickedDate.year,
                                            pickedDate.month.ordinal + 1,
                                            pickedDate.day,
                                            timeState.hour,
                                            timeState.minute,
                                        )
                                    // Fail-closed: a local time inside a historical DST gap is rejected.
                                    val instant = occurredAtFromLocalDateTime(local)
                                    onOccurredAtParseError(instant == null)
                                    if (instant != null) {
                                        if (instant != draft.occurredAt) onOccurredAtTextChange(instant.toString())
                                        onUpdateOccurredAt(instant)
                                    }
                                }
                                onTimePickerOpenChange(false)
                            },
                        ) {
                            Text("确定")
                        }
                    }
                }
            }
        }
    }
    when (counterpartyDialog) {
        is CounterpartyDialog.Create ->
            HigCounterpartyFormDialog(
                title = HIG_ENTRY_NEW_COUNTERPARTY_LABEL,
                confirmText = "创建",
                nameText = counterpartyDialog.nameText,
                onNameTextChange = { actions.onCounterpartyEvent(P503UiEvent.UpdateCounterpartyFormText(it)) },
                onDismiss = { actions.onCounterpartyEvent(P503UiEvent.DismissCounterpartyDialog) },
                onConfirm = { actions.onCounterpartyFormSubmit(counterpartyDialog) },
            )
        is CounterpartyDialog.Rename ->
            HigCounterpartyFormDialog(
                title = "往来对象改名",
                confirmText = "保存",
                nameText = counterpartyDialog.nameText,
                onNameTextChange = { actions.onCounterpartyEvent(P503UiEvent.UpdateCounterpartyFormText(it)) },
                onDismiss = { actions.onCounterpartyEvent(P503UiEvent.DismissCounterpartyDialog) },
                onConfirm = { actions.onCounterpartyFormSubmit(counterpartyDialog) },
            )
        null -> Unit
    }
}

/** The minimal counterparty create/rename form, the same copy as the P8 editor's dialog. */
@Composable
private fun HigCounterpartyFormDialog(
    title: String,
    confirmText: String,
    nameText: String,
    onNameTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = onNameTextChange,
                    label = { Text("名称") },
                    singleLine = true,
                )
                Box(Modifier.padding(top = 8.dp)) {
                    Text("币种跟随当前账本（CNY）", style = tokens.type.footnote, color = tokens.label2)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = nameText.isNotBlank()) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** The P8 editor's Escape dismissal, re-declared here because the original is private to its file. */
private fun Modifier.higDismissOnEscape(onDismiss: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
            onDismiss()
            true
        } else {
            false
        }
    }

/** §9.22 的分段控件几何在本文件的横向变体里沿用：外 padding 2、圆角 10、gap 2、项高 32、项圆角 8. */
private val HIG_ENTRY_SEGMENT_OUTER_PADDING = 2.dp
private val HIG_ENTRY_SEGMENT_RADIUS = 10.dp
private val HIG_ENTRY_SEGMENT_GAP = 2.dp
private val HIG_ENTRY_SEGMENT_ITEM_HEIGHT = 32.dp
private val HIG_ENTRY_SEGMENT_ITEM_RADIUS = 8.dp
private val HIG_ENTRY_SEGMENT_ITEM_PADDING = 12.dp

/** §9.16 选中项的字重 600 与 `0 1px 3px rgba(0,0,0,.14)` 投影（与 `HigSegmented` 同值）. */
private val HIG_ENTRY_SEGMENT_SELECTED_WEIGHT: FontWeight = FontWeight.SemiBold
private val HIG_ENTRY_SEGMENT_SELECTED_ELEVATION = 3.dp
private const val HIG_ENTRY_SEGMENT_SELECTED_SHADOW_ALPHA = 0.14f

/** F9: 既有「选择发生时间」的朗读文案（P8 编辑器同源）. */
private const val HIG_ENTRY_OCCURRED_AT_PICK_DESCRIPTION = "选择发生时间"

/**
 * F7 (§13 的可读性优先于 §9.16 的「六列等分」): the entry sheet's type switch.
 *
 * Six equal columns cannot hold their own labels at 1.3× font scale on a 360dp screen — the last label
 * collapses into a vertical stack, which is the same defect the P8 six-type row already worked around.
 * So the sheet's switch is a horizontally scrollable `fill3` trough with INTRINSIC item widths: the
 * items keep their §9.16 height, radius, selected pill and shadow, the labels never shrink (`subhead`,
 * `maxLines = 1`), and the row scrolls when the labels do not fit. `HigSegmented` keeps its equal-width
 * form for the settings page, whose three items always fit.
 */
@Composable
private fun HigEntryTypeSegment(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val activeIndex = if (selectedIndex in items.indices) selectedIndex else -1
    val troughShape = RoundedCornerShape(HIG_ENTRY_SEGMENT_RADIUS)
    val itemShape = RoundedCornerShape(HIG_ENTRY_SEGMENT_ITEM_RADIUS)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(troughShape)
                .background(tokens.fill3),
    ) {
        Row(
            modifier =
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(HIG_ENTRY_SEGMENT_OUTER_PADDING)
                    .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(HIG_ENTRY_SEGMENT_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, label ->
                val selected = index == activeIndex
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = HIG_ENTRY_SEGMENT_ITEM_HEIGHT)
                            .then(
                                if (selected) {
                                    Modifier.shadow(
                                        elevation = HIG_ENTRY_SEGMENT_SELECTED_ELEVATION,
                                        shape = itemShape,
                                        ambientColor = Color.Black.copy(alpha = HIG_ENTRY_SEGMENT_SELECTED_SHADOW_ALPHA),
                                        spotColor = Color.Black.copy(alpha = HIG_ENTRY_SEGMENT_SELECTED_SHADOW_ALPHA),
                                    )
                                } else {
                                    Modifier
                                },
                            ).clip(itemShape)
                            .background(if (selected) tokens.grouped2 else Color.Transparent)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(index) },
                            ).padding(horizontal = HIG_ENTRY_SEGMENT_ITEM_PADDING)
                            .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style =
                            if (selected) {
                                tokens.type.subhead.copy(fontWeight = HIG_ENTRY_SEGMENT_SELECTED_WEIGHT)
                            } else {
                                tokens.type.subhead
                            },
                        color = if (selected) tokens.tintInk else tokens.label,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * F9: the occurred-at picker entry, carrying the P8 editor's exact announcement
 * (`选择发生时间`) on a target that is itself a text button saying 选择 — visible copy and description
 * come from the same frozen pair the P8 field uses.
 */
@Composable
private fun HigEntryOccurredAtPickButton(onClick: () -> Unit) {
    val tokens = LocalUiTokens.current
    Box(
        modifier =
            Modifier
                .heightIn(min = tokens.sizes.touchLowerBound)
                .clickable(onClickLabel = HIG_ENTRY_OCCURRED_AT_PICK_DESCRIPTION, onClick = onClick)
                .padding(horizontal = tokens.spacing.s8)
                .semantics { contentDescription = HIG_ENTRY_OCCURRED_AT_PICK_DESCRIPTION },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = HIG_ENTRY_OCCURRED_AT_PICK_LABEL,
            style = tokens.type.footnote,
            color = tokens.tintInk,
            maxLines = 1,
        )
    }
}
