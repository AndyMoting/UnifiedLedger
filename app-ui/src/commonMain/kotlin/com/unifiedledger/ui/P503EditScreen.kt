package com.unifiedledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.application.CollectDraft
import com.unifiedledger.application.EntryExpressionCode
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
import com.unifiedledger.application.RefundReceiptDraft
import com.unifiedledger.application.TransferDraft
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.hig.entry.HigEntryHost
import com.unifiedledger.ui.hig.entry.HigEntrySheet
import com.unifiedledger.ui.hig.entry.HigEntrySheetActions
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Edit screen (spec section 7.3.2; P7-02 sections 6/S-2/S-4). Supports the two entry types
 * implemented by P7-02.A (EXPENSE/INCOME) through a shared typed draft. The payment/receiving
 * account, secondary category, amount, optional note and occurred time are edited here; the
 * currency shown follows the selected account and is never free text. Field errors retain the
 * input and are semantically associated with their field (isError+supportingText for text
 * fields, a merged label+error semantics node for the selector groups), so a screen reader
 * reads each error as part of its field. A non-null [onContinue] shows the Continue button;
 * `null` hides it (used by the conflict/rejection result presentation where the user must
 * modify a field or abandon the conflict before continuing). A non-null [onClose] shows the
 * visible close button (P5-04.3); it dispatches the same Back event as the system back.
 *
 * D-131 R2: the occurred-at field gains a picker entry (DatePickerDialog then TimePicker,
 * spec 3.2); the selected local date-time converts through the fixed Asia/Shanghai zone and is
 * written via [onUpdateOccurredAt] (the reducer is untouched). The initial picker value is the
 * draft instant or the composition-root-injected [ledgerClock]'s current instant; a conversion
 * that fails the round-trip check (historical DST gap) surfaces the field error and dispatches
 * nothing (fail-closed, spec 3.3).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun P503EditScreen(
    draft: TypedEntryDraft,
    options: ManualExpenseOptions,
    validation: P503DraftValidation,
    currency: CurrencyUnit,
    ledgerClock: LedgerClock,
    parseOccurredAt: ParseManualExpenseOccurredAt,
    onUpdateAmount: (String) -> Unit,
    onUpdatePaymentAccount: (AccountId) -> Unit,
    onUpdateCategory: (CategoryId) -> Unit,
    onUpdateOccurredAt: (Instant) -> Unit,
    occurredAtText: String,
    onOccurredAtTextChange: (String) -> Unit,
    onContinue: (() -> Unit)?,
    incomeOptions: ManualIncomeOptions = ManualIncomeOptions(emptyList(), emptyList()),
    transferOptions: ManualTransferOptions = ManualTransferOptions(emptyList(), emptyList()),
    lendingOptions: ManualLendingOptions = ManualLendingOptions(emptyList(), emptyList()),
    onSelectEntryType: (EntryType) -> Unit = {},
    onUpdateNote: (String) -> Unit = {},
    // P7-08 08.B-2 (spec section 4.1): the optional tag/merchant association. Both are optional on
    // every kind (never a required field); a null projection (unwired root or not-yet-loaded) hides
    // the whole section rather than rendering an empty picker that would read as an authoritative
    // empty catalog. The options are already filtered to selectable rows by the facade.
    tagMerchantOptions: TagMerchantSelectionOptions? = null,
    onToggleTag: (TagId) -> Unit = {},
    onSelectMerchant: (MerchantId?) -> Unit = {},
    onUpdateReceivingAccount: (AccountId) -> Unit = onUpdatePaymentAccount,
    onUpdateIncomeCategory: (CategoryId) -> Unit = onUpdateCategory,
    onUpdateTransferSourceAccount: (AccountId) -> Unit = onUpdatePaymentAccount,
    onUpdateTransferDestinationAccount: (AccountId) -> Unit = {},
    onUpdateTransferDestinationCredit: (String) -> Unit = onUpdateAmount,
    onUpdateTransferFee: (String) -> Unit = {},
    onUpdateTransferFeeCategory: (CategoryId) -> Unit = onUpdateCategory,
    onUpdateLendCounterparty: (com.unifiedledger.domain.CounterpartyId) -> Unit = {},
    onUpdateLendFundingAccount: (AccountId) -> Unit = onUpdatePaymentAccount,
    onUpdateLendAmount: (String) -> Unit = onUpdateAmount,
    onUpdateCollectCounterparty: (com.unifiedledger.domain.CounterpartyId) -> Unit = {},
    onUpdateCollectDestinationAccount: (AccountId) -> Unit = {},
    onUpdateCollectTotal: (String) -> Unit = onUpdateAmount,
    onUpdateCollectPrincipal: (String) -> Unit = {},
    onUpdateCollectInterest: (String) -> Unit = {},
    onUpdateCollectInterestCategory: (CategoryId) -> Unit = onUpdateCategory,
    // P8-03 i2b (D-312; spec sections 2.2/2.3): the refund-receipt entry. `refundEntryAvailable` is
    // the composition root's pure wiring probe; `refundCandidates` is the bounded candidate page the
    // host read for THIS editor (null = not loaded yet) and the two callbacks are its selection and
    // read-retry intents. Defaults keep every other editor construction (conflict/rejection screens)
    // compiling with the refund surface simply absent.
    refundEntryAvailable: Boolean = false,
    refundCandidates: ManualRefundCandidatesResult? = null,
    onSelectRefundOriginal: (TransactionId) -> Unit = {},
    onRetryRefundCandidates: () -> Unit = {},
    // P7-02.D E-3 calculator: the host passes the current preview and both callbacks only on
    // the Editing screen; the conflict/rejection presentations leave the defaults and the
    // section is not rendered there.
    expressionPreview: ExpressionPreview? = null,
    onEvaluateExpression: ((String) -> Unit)? = null,
    onApplyExpression: (() -> Unit)? = null,
    // P702SPEC-03: the minimal counterparty create/rename affordance (LEND/COLLECT editors).
    counterpartyDialog: CounterpartyDialog? = null,
    onCounterpartyEvent: (P503UiEvent) -> Unit = {},
    onCounterpartyFormSubmit: (CounterpartyDialog) -> Unit = {},
    banner: (@Composable () -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    // D-S3-2 (spec §3.2; D-S3-10): the parent view the HIG sheet is presented over — the host's slot,
    // because only the composition root holds the carried overview snapshot. It is the LAST parameter
    // and defaults to null, so every existing construction (all of them) keeps compiling and the P8 body
    // below is byte-identical. The HIG branch reads it; the P8 branch never does.
    higParentView: (@Composable () -> Unit)? = null,
) {
    // D-S3-2 (spec §3.2/§9.14/§10.4): the family dispatches INSIDE this screen, exactly as
    // `P503TabShell` dispatches inside the shell (D-S2-1) — the guard only WRAPS the P8 body, which is
    // why every P8 pixel, size and string below stays byte-identical. The HIG branch is the 记账 Sheet
    // (D-S3-1: same draft, same validation, same events, same strings, same submit chain) and the
    // actions bundle below is a one-to-one pass-through of the parameters, never a re-derivation.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigEntryHost(parent = higParentView) {
            HigEntrySheet(
                draft = draft,
                validation = validation,
                currency = currency,
                ledgerClock = ledgerClock,
                parseOccurredAt = parseOccurredAt,
                occurredAtText = occurredAtText,
                onOccurredAtTextChange = onOccurredAtTextChange,
                onUpdateOccurredAt = onUpdateOccurredAt,
                onContinue = onContinue,
                onClose = onClose,
                // F2 (§11.3): the sheet's second layer (account / counterparty / original-transaction)
                // reports its visibility through the SAME gate the P8 body's three dialogs use, so the
                // host's back gate (`backEnabled && !editDialogOpen`, P503App) keeps a system Back from
                // discarding the draft while an overlay is up.
                onOverlayVisibilityChanged = onDialogVisibilityChanged,
                actions =
                    HigEntrySheetActions(
                        onSelectEntryType = onSelectEntryType,
                        onUpdateAmount = onUpdateAmount,
                        onUpdateNote = onUpdateNote,
                        onUpdatePaymentAccount = onUpdatePaymentAccount,
                        onUpdateCategory = onUpdateCategory,
                        onToggleTag = onToggleTag,
                        onSelectMerchant = onSelectMerchant,
                        onUpdateReceivingAccount = onUpdateReceivingAccount,
                        onUpdateIncomeCategory = onUpdateIncomeCategory,
                        onUpdateTransferSourceAccount = onUpdateTransferSourceAccount,
                        onUpdateTransferDestinationAccount = onUpdateTransferDestinationAccount,
                        onUpdateTransferDestinationCredit = onUpdateTransferDestinationCredit,
                        onUpdateTransferFee = onUpdateTransferFee,
                        onUpdateTransferFeeCategory = onUpdateTransferFeeCategory,
                        onUpdateLendCounterparty = onUpdateLendCounterparty,
                        onUpdateLendFundingAccount = onUpdateLendFundingAccount,
                        onUpdateLendAmount = onUpdateLendAmount,
                        onUpdateCollectCounterparty = onUpdateCollectCounterparty,
                        onUpdateCollectDestinationAccount = onUpdateCollectDestinationAccount,
                        onUpdateCollectTotal = onUpdateCollectTotal,
                        onUpdateCollectPrincipal = onUpdateCollectPrincipal,
                        onUpdateCollectInterest = onUpdateCollectInterest,
                        onUpdateCollectInterestCategory = onUpdateCollectInterestCategory,
                        onSelectRefundOriginal = onSelectRefundOriginal,
                        onRetryRefundCandidates = onRetryRefundCandidates,
                        onEvaluateExpression = onEvaluateExpression,
                        onApplyExpression = onApplyExpression,
                        onCounterpartyEvent = onCounterpartyEvent,
                        onCounterpartyFormSubmit = onCounterpartyFormSubmit,
                    ),
                options = options,
                incomeOptions = incomeOptions,
                transferOptions = transferOptions,
                lendingOptions = lendingOptions,
                refundEntryAvailable = refundEntryAvailable,
                refundCandidates = refundCandidates,
                tagMerchantOptions = tagMerchantOptions,
                expressionPreview = expressionPreview,
                counterpartyDialog = counterpartyDialog,
                banner = banner,
            )
        }
        return
    }
    var occurredAtParseError by remember { mutableStateOf(false) }
    var datePickerOpen by remember { mutableStateOf(false) }
    var timePickerOpen by remember { mutableStateOf(false) }
    var pickedLocalDate by remember { mutableStateOf<LocalDate?>(null) }
    // P7-02.D E-3: the raw calculator input is screen-local typing; only the evaluated result
    // (the preview) and the applied amount flow through the reducer.
    var expressionText by remember { mutableStateOf("") }

    val latestOnDialogVisibilityChanged by rememberUpdatedState(onDialogVisibilityChanged)
    LaunchedEffect(datePickerOpen, timePickerOpen, counterpartyDialog) {
        latestOnDialogVisibilityChanged(datePickerOpen || timePickerOpen || counterpartyDialog != null)
    }
    // 防御性自愈：编辑屏离开组合时补报关闭，防止 editDialogOpen 陈旧滞留
    DisposableEffect(Unit) {
        onDispose { latestOnDialogVisibilityChanged(false) }
    }

    val isIncome = draft is IncomeDraft
    val isTransfer = draft is TransferDraft
    val accountOptions = if (isIncome) incomeOptions.receivingAccounts else options.paymentAccounts
    val accountFieldLabel = if (isIncome) "收款账户" else "支付账户"
    val categoryOptions: List<Pair<CategoryId, String>> =
        if (isIncome) {
            incomeOptions.incomeCategories.map { it.categoryId to it.label }
        } else {
            options.expenseCategories.map { it.categoryId to it.label }
        }
    val categoryFieldLabel = if (isIncome) "收入分类" else "费用分类"
    val amountCurrencyCode =
        accountOptions.firstOrNull { it.accountId == draft.primaryAccountId }?.currency?.code ?: "—"

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
                .onPreviewKeyEvent { event ->
                    // D-137: 仅当选择器对话框打开且 Escape KeyDown 时，关闭开着的对话框并消费；
                    // 焦点在主窗口内容时由本 handler 兜底（对话框内容路径由 dismissOnEscape 覆盖）。
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        when {
                            timePickerOpen -> {
                                timePickerOpen = false
                                true
                            }
                            datePickerOpen -> {
                                datePickerOpen = false
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                },
    ) {
        banner?.invoke()
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when (draft) {
                    is ExpenseDraft -> "新增手工支出"
                    is IncomeDraft -> "新增手工收入"
                    is TransferDraft -> "新增手工转账"
                    is LendDraft -> "新增手工借出"
                    is CollectDraft -> "新增手工收回"
                    is RefundReceiptDraft -> "新增退款到账"
                },
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            // P5-04.3 visible close entry: same Back semantics as the system back.
            // Do not stack a manual minimumInteractiveComponentSize() on this TextButton:
            // material3 already applies the 48dp touch-target enforcement internally to its
            // clickable Surface (LocalMinimumInteractiveComponentEnforcement defaults to
            // true), and duplicating it here produced a misaligned double hit-target layer
            // that swallowed taps over most of the button (device gate defect, D-127).
            if (onClose != null) {
                TextButton(onClick = onClose) {
                    Text("关闭")
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        // P7-02 S-2: EXPENSE/INCOME/TRANSFER are selectable in this batch (LEND/COLLECT in C);
        // the type switch uses the frozen retention matrix in the reducer.
        // P8-03 i2b (D-312; spec section 2.2): the list is the pure [entryTypeChoices] projection —
        // REFUND_RECEIPT appears last only when the composition root wired the refund surface.
        // P8-03 i2d (D-312; V-14): six choices cannot share one weighted row at 1.3x — the refund
        // label collapsed into a vertical stack and its radio was clipped at the screen edge, so the
        // wired six split into two rows of three; the five-type layout stays as it was.
        val typeChoices = entryTypeChoices(refundEntryAvailable)
        if (refundEntryAvailable) {
            // A-VIS (V-14): a wrap layout keeps each option at its intrinsic size — at 1.3x the
            // six choices wrap to a second row instead of squeezing 退款到账 into vertical
            // characters. The five-type layout below is untouched.
            Text("类型：", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                typeChoices.forEach { type ->
                    EntryTypeChoice(
                        type = type,
                        selected = draft.entryType == type,
                        onSelect = onSelectEntryType,
                    )
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("类型：", style = MaterialTheme.typography.titleSmall)
                typeChoices.forEach { type ->
                    EntryTypeChoice(
                        type = type,
                        selected = draft.entryType == type,
                        onSelect = onSelectEntryType,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        val errors = validation.errors(draft, currency)

        if (draft is TransferDraft) {
            SelectorField(
                label = "转出账户",
                hasError = errors.missingPaymentAccount,
                errorMessage = "请选择转出账户",
            ) {
                transferOptions.ownedAssetAccounts.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option.accountId == draft.sourceAccountId, onClick = { onUpdateTransferSourceAccount(option.accountId) })
                        Text("${option.label}（${option.currency.code}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            SelectorField(
                label = "转入账户",
                hasError = errors.missingDestinationAccount,
                errorMessage = "请选择转入账户",
            ) {
                transferOptions.ownedAssetAccounts.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option.accountId == draft.destinationAccountId, onClick = { onUpdateTransferDestinationAccount(option.accountId) })
                        Text("${option.label}（${option.currency.code}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            val transferCurrencyCode =
                transferOptions.ownedAssetAccounts
                    .firstOrNull { it.accountId == draft.sourceAccountId }
                    ?.currency
                    ?.code ?: "—"
            OutlinedTextField(
                value = draft.destinationCredit,
                onValueChange = onUpdateTransferDestinationCredit,
                label = { Text("到账本金（$transferCurrencyCode）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = errors.missingAmount || errors.amountFormatError != null,
                supportingText = { Text("转出金额 = 到账本金 + 手续费") },
            )
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = draft.fee,
                onValueChange = onUpdateTransferFee,
                label = { Text("手续费") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = errors.feeFormatError != null,
                supportingText = { Text(if (errors.feeFormatError != null) "手续费格式无效" else "无手续费填 0.00") },
            )
            Spacer(Modifier.height(8.dp))

            // A fee category is only meaningful (and required) when the fee is positive.
            if (errors.transferFeeCategoryRequired) {
                SelectorField(
                    label = "手续费分类",
                    hasError = errors.missingCategory,
                    errorMessage = "请选择手续费分类",
                ) {
                    transferOptions.feeCategories.forEach { option ->
                        Row(
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option.categoryId == draft.feeCategoryId, onClick = { onUpdateTransferFeeCategory(option.categoryId) })
                            Text(option.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        } else if (draft is LendDraft) {
            SelectorField(label = "往来对象", hasError = errors.missingCategory, errorMessage = "请选择往来对象") {
                lendingOptions.counterparties.filter { it.active }.forEach { option ->
                    Row(modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option.counterpartyId == draft.counterpartyId, onClick = { onUpdateLendCounterparty(option.counterpartyId) })
                        Text(option.name, style = MaterialTheme.typography.bodyMedium)
                        // P702SPEC-03: rename affordance on each existing counterparty row.
                        TextButton(onClick = { onCounterpartyEvent(P503UiEvent.OpenCounterpartyRenameDialog(option.counterpartyId, option.name)) }) {
                            Text("改名")
                        }
                    }
                }
                TextButton(
                    onClick = { onCounterpartyEvent(P503UiEvent.OpenCounterpartyCreateDialog) },
                    modifier = Modifier.semantics { contentDescription = "新建往来对象" },
                ) {
                    Text("新建往来对象")
                }
            }
            Spacer(Modifier.height(8.dp))
            SelectorField(label = "出资账户", hasError = errors.missingPaymentAccount, errorMessage = "请选择出资账户") {
                lendingOptions.ownedAssetAccounts.forEach { option ->
                    Row(modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option.accountId == draft.fundingAccountId, onClick = { onUpdateLendFundingAccount(option.accountId) })
                        Text("${option.label}（${option.currency.code}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val lendCurrency =
                lendingOptions.ownedAssetAccounts
                    .firstOrNull { it.accountId == draft.fundingAccountId }
                    ?.currency
                    ?.code ?: "—"
            OutlinedTextField(
                value = draft.amount,
                onValueChange = onUpdateLendAmount,
                label = { Text("借出金额（$lendCurrency）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = errors.missingAmount || errors.amountFormatError != null,
            )
        } else if (draft is CollectDraft) {
            SelectorField(label = "往来对象", hasError = errors.missingCategory, errorMessage = "请选择往来对象") {
                lendingOptions.counterparties.filter { it.active }.forEach { option ->
                    Row(modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option.counterpartyId == draft.counterpartyId, onClick = { onUpdateCollectCounterparty(option.counterpartyId) })
                        Text(option.name, style = MaterialTheme.typography.bodyMedium)
                        // P702SPEC-03: rename affordance on each existing counterparty row.
                        TextButton(onClick = { onCounterpartyEvent(P503UiEvent.OpenCounterpartyRenameDialog(option.counterpartyId, option.name)) }) {
                            Text("改名")
                        }
                    }
                }
                TextButton(
                    onClick = { onCounterpartyEvent(P503UiEvent.OpenCounterpartyCreateDialog) },
                    modifier = Modifier.semantics { contentDescription = "新建往来对象" },
                ) {
                    Text("新建往来对象")
                }
            }
            Spacer(Modifier.height(8.dp))
            SelectorField(label = "到账账户", hasError = errors.missingPaymentAccount, errorMessage = "请选择到账账户") {
                lendingOptions.ownedAssetAccounts.forEach { option ->
                    Row(modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option.accountId == draft.destinationAccountId, onClick = { onUpdateCollectDestinationAccount(option.accountId) })
                        Text("${option.label}（${option.currency.code}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val collectCurrency =
                lendingOptions.ownedAssetAccounts
                    .firstOrNull { it.accountId == draft.destinationAccountId }
                    ?.currency
                    ?.code ?: "—"
            OutlinedTextField(value = draft.totalReceived, onValueChange = onUpdateCollectTotal, label = { Text("实收总额（$collectCurrency）") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = errors.missingAmount)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = draft.principal, onValueChange = onUpdateCollectPrincipal, label = { Text("本金") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = draft.interest, onValueChange = onUpdateCollectInterest, label = { Text("利息") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Spacer(Modifier.height(8.dp))
            SelectorField(label = "利息分类", hasError = errors.missingCategory, errorMessage = "请选择利息分类") {
                lendingOptions.interestCategories.forEach { option ->
                    Row(modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option.categoryId == draft.interestCategoryId, onClick = { onUpdateCollectInterestCategory(option.categoryId) })
                        Text(option.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else if (draft is RefundReceiptDraft) {
            // P8-03 i2b (D-312; spec sections 2.2/2.3): the refund field chain — original
            // transaction, arrival account, refund amount (the shared occurred-at field follows).
            // The category is inherited read-only, so no category selector is rendered at all.
            val candidatesView = refundCandidatesView(refundCandidates)
            SelectorField(
                label = "原交易",
                hasError = errors.missingOriginalTransaction,
                errorMessage = "请选择原交易",
            ) {
                val notice = refundCandidatesNotice(candidatesView)
                if (notice != null) {
                    Text(notice, style = MaterialTheme.typography.bodyMedium)
                }
                if (refundCandidatesRetryable(candidatesView)) {
                    TextButton(onClick = onRetryRefundCandidates) {
                        Text(REFUND_CANDIDATES_RETRY_TEXT)
                    }
                }
                if (candidatesView is RefundCandidatesView.Loaded) {
                    candidatesView.rows.forEach { candidate ->
                        Row(
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = candidate.transactionId == draft.originalTransactionId,
                                onClick = { onSelectRefundOriginal(candidate.transactionId) },
                            )
                            Text(refundCandidateRowText(candidate), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            // The arrival account comes from the SAME owned asset-account source the transfer
            // destination uses; the generic primary-account write maps to `destinationAccountId`
            // (spec section 2.2: the refund's primary account IS its arrival account).
            SelectorField(
                label = "到账账户",
                hasError = errors.missingDestinationAccount,
                errorMessage = "请选择到账账户",
            ) {
                transferOptions.ownedAssetAccounts.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option.accountId == draft.destinationAccountId, onClick = { onUpdatePaymentAccount(option.accountId) })
                        Text("${option.label}（${option.currency.code}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            val refundCurrencyCode =
                transferOptions.ownedAssetAccounts
                    .firstOrNull { it.accountId == draft.destinationAccountId }
                    ?.currency
                    ?.code ?: "—"
            OutlinedTextField(
                value = draft.amountText,
                onValueChange = onUpdateAmount,
                label = { Text("退款金额（$refundCurrencyCode）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = errors.missingAmount || errors.amountFormatError != null,
                supportingText = {
                    when {
                        errors.missingAmount -> Text("请输入金额")
                        errors.amountFormatError != null -> Text("金额格式无效")
                        else -> Text("退款金额不超过原交易的支出金额与剩余可退金额")
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
        } else {
            SelectorField(
                label = accountFieldLabel,
                hasError = errors.missingPaymentAccount,
                errorMessage = "请选择$accountFieldLabel",
            ) {
                accountOptions.forEach { option ->
                    val selected = option.accountId == draft.primaryAccountId
                    Row(
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { if (isIncome) onUpdateReceivingAccount(option.accountId) else onUpdatePaymentAccount(option.accountId) },
                        )
                        Text("${option.label}（${option.currency.code}）", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            SelectorField(
                label = categoryFieldLabel,
                hasError = errors.missingCategory,
                errorMessage = "请选择$categoryFieldLabel",
            ) {
                categoryOptions.forEach { (optionCategoryId, label) ->
                    val selected = optionCategoryId == draft.categoryId
                    Row(
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { if (isIncome) onUpdateIncomeCategory(optionCategoryId) else onUpdateCategory(optionCategoryId) },
                        )
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = draft.amountText,
                onValueChange = onUpdateAmount,
                label = { Text("金额（$amountCurrencyCode）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = errors.missingAmount || errors.amountFormatError != null,
                supportingText = {
                    when {
                        errors.missingAmount -> Text("请输入金额")
                        errors.amountFormatError != null -> Text("金额格式无效")
                        else -> Text("金额示例：11、35.8 或 35.80")
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
        }

        // P7-02.A S-4: optional note, length limit enforced by the reducer/commit validation.
        // P8-03 i2b (D-312; spec section 2.2): a refund carries no note (its request has no note
        // field), so the input is not rendered for it.
        if (draft !is RefundReceiptDraft) {
            OutlinedTextField(
                value = draft.note,
                onValueChange = onUpdateNote,
                label = { Text("备注（可选）") },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
        }

        // P7-08 08.B-2 (spec section 4.1): the optional tag/merchant association. Kind-independent
        // (the annotation lives on the transaction root), never required. Hidden when the catalog
        // projection is unwired/not loaded, so no empty authoritative-looking picker is shown.
        // P8-03 i2b (D-312; spec section 2.2): a manual refund writes NO annotation (the refund
        // request carries no tag/merchant and the formal version is built by the frozen domain
        // factory), so the picker is hidden rather than accepting a choice that would be dropped.
        if (tagMerchantOptions != null && draft !is RefundReceiptDraft) {
            AnnotationAssociationSection(
                tagMerchantOptions = tagMerchantOptions,
                selectedTagIds = draft.tagIds,
                selectedMerchantId = draft.merchantId,
                onToggleTag = onToggleTag,
                onSelectMerchant = onSelectMerchant,
            )
            Spacer(Modifier.height(8.dp))
        }

        // P7-02.D E-3: the exact amount calculator. Evaluation writes the preview only; the
        // user confirms the exact result with an explicit apply, which is the sole path that
        // rewrites the amount text.
        if (onEvaluateExpression != null && onApplyExpression != null) {
            OutlinedTextField(
                value = expressionText,
                onValueChange = { expressionText = it },
                label = { Text("金额算式（可选：+ - × ÷ 与括号）") },
                singleLine = true,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onEvaluateExpression(expressionText) },
                    enabled = expressionText.isNotBlank(),
                ) {
                    Text("计算")
                }
                when (val preview = expressionPreview) {
                    is ExpressionPreview.Valid -> {
                        Text("= ${preview.displayText}", style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = onApplyExpression) {
                            Text("应用到金额", modifier = Modifier.semantics { contentDescription = "应用算式结果到金额" })
                        }
                    }
                    is ExpressionPreview.Invalid -> {
                        Text(
                            expressionRejectionText(preview.code),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    null -> {}
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        OccurredAtField(
            text = occurredAtText,
            isError = occurredAtParseError || errors.missingOccurredAt,
            supportingMessage =
                when {
                    occurredAtParseError -> "无法识别的时间格式，示例：2026-09-15 08:30 或 2026-09-15T00:30:00Z"
                    errors.missingOccurredAt -> "请输入发生时间"
                    else -> "示例：2026-09-15 08:30 或 2026-09-15T00:30:00Z"
                },
            onTextChange = { newText ->
                onOccurredAtTextChange(newText)
                // D-138 parse-on-type (spec 2.3): lenient parsing with the same parser and
                // clock instances as the Continue gate; blank keeps the missing-field path,
                // invalid non-blank text never dispatches and surfaces the inline error.
                val parsed = parseOccurredAt.parse(newText, ledgerClock)
                occurredAtParseError = parsed is ParseManualExpenseOccurredAt.Result.Invalid && newText.isNotBlank()
                if (parsed is ParseManualExpenseOccurredAt.Result.Valid) {
                    onUpdateOccurredAt(parsed.instant)
                }
            },
            onPickerEntryClick = { datePickerOpen = true },
        )
        Spacer(Modifier.height(16.dp))

        if (onContinue != null) {
            Button(
                onClick = {
                    // Continue gate (finding P503IMPL-Q-001): the displayed occurred-at text
                    // must re-parse to exactly the draft's instant; otherwise the value shown
                    // would differ from what the reducer validates, so block and surface the
                    // parse error instead.
                    if (validation.occurredAtTextReconciles(occurredAtText, draft.occurredAt)) {
                        onContinue()
                    } else {
                        occurredAtParseError = true
                    }
                },
            ) {
                Text("继续")
            }
        }
    }

    if (datePickerOpen) {
        val dateState =
            rememberDatePickerState(
                // The initial calendar day is the Asia/Shanghai local day of the draft
                // instant (or now), never the UTC day (finding INPUTUX-IMPL-001).
                initialSelectedDateMillis = occurredAtPickerInitialMillis(draft.occurredAt ?: ledgerClock.now()),
            )
        DatePickerDialog(
            onDismissRequest = { datePickerOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = dateState.selectedDateMillis
                        if (millis != null) {
                            pickedLocalDate = occurredAtPickerLocalDate(millis)
                            datePickerOpen = false
                            timePickerOpen = true
                        }
                    },
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { datePickerOpen = false }) {
                    Text("取消")
                }
            },
            modifier = Modifier.dismissOnEscape { datePickerOpen = false },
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
        Dialog(onDismissRequest = { timePickerOpen = false }) {
            Surface(
                modifier = Modifier.dismissOnEscape { timePickerOpen = false },
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 6.dp,
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text("选择时间", style = MaterialTheme.typography.titleLarge)
                    TimePicker(state = timeState)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { timePickerOpen = false }) {
                            Text("取消")
                        }
                        Spacer(Modifier.width(8.dp))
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
                                    // Fail-closed (spec 3.3): a local time inside a historical
                                    // DST gap converts to a different instant and is rejected
                                    // as a field error instead of being guessed.
                                    val instant = occurredAtFromLocalDateTime(local)
                                    occurredAtParseError = instant == null
                                    if (instant != null) {
                                        // D-139 (spec 2.2): the text state has no key, so the picker product must be synced explicitly; an equal selection keeps the current text (D-138 spec 2.4).
                                        if (instant != draft.occurredAt) {
                                            onOccurredAtTextChange(instant.toString())
                                        }
                                        onUpdateOccurredAt(instant)
                                    }
                                }
                                timePickerOpen = false
                            },
                        ) {
                            Text("确定")
                        }
                    }
                }
            }
        }
    }

    // P702SPEC-03: the minimal counterparty create/rename form. Confirm runs through the host
    // (which executes the directory command and closes the dialog on success); dismiss stays
    // local to the reducer.
    when (val dialog = counterpartyDialog) {
        is CounterpartyDialog.Create ->
            CounterpartyFormDialog(
                title = "新建往来对象",
                confirmText = "创建",
                nameText = dialog.nameText,
                onNameTextChange = { onCounterpartyEvent(P503UiEvent.UpdateCounterpartyFormText(it)) },
                onDismiss = { onCounterpartyEvent(P503UiEvent.DismissCounterpartyDialog) },
                onConfirm = { onCounterpartyFormSubmit(dialog) },
            )
        is CounterpartyDialog.Rename ->
            CounterpartyFormDialog(
                title = "往来对象改名",
                confirmText = "保存",
                nameText = dialog.nameText,
                onNameTextChange = { onCounterpartyEvent(P503UiEvent.UpdateCounterpartyFormText(it)) },
                onDismiss = { onCounterpartyEvent(P503UiEvent.DismissCounterpartyDialog) },
                onConfirm = { onCounterpartyFormSubmit(dialog) },
            )
        null -> Unit
    }
}

/**
 * D-131 R2 (spec 3.5): desktop Escape closes only the picker dialog while it owns focus.
 * The JVM-level back dispatcher yields Escape to dialog windows; this deterministic
 * dismissal also covers platforms where the dialog window does not map Escape itself.
 */
private fun Modifier.dismissOnEscape(onDismiss: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
            onDismiss()
            true
        } else {
            false
        }
    }

/**
 * P8-03 i2d (D-312; V-14): one entry-type option — the radio plus its label as a single
 * minimum-interactive-size row, shared by the five-type single row and the six-type two-row layout.
 */
@Composable
private fun EntryTypeChoice(
    type: EntryType,
    selected: Boolean,
    onSelect: (EntryType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.minimumInteractiveComponentSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = { onSelect(type) },
        )
        Text(
            entryTypeLabel(type),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * Selector field with a field-level error that is semantically associated with the field:
 * the label and the visible error text merge into one semantics node read by screen
 * readers as the field's label plus its error, while the selectable options stay
 * individually accessible.
 */
@Composable
private fun SelectorField(
    label: String,
    hasError: Boolean,
    errorMessage: String,
    options: @Composable () -> Unit,
) {
    Column {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {},
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (hasError) {
                FieldError(errorMessage)
            }
        }
        options()
    }
}

@Composable
private fun OccurredAtField(
    text: String,
    isError: Boolean,
    supportingMessage: String,
    onTextChange: (String) -> Unit,
    onPickerEntryClick: () -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = onTextChange,
        label = { Text("发生时间") },
        supportingText = { Text(supportingMessage) },
        isError = isError,
        singleLine = true,
        trailingIcon = {
            // D-131 R2 picker entry (spec 3.6): material3 1.9.0 has no icons transitive
            // dependency, so the entry is a focusable text control carrying the frozen
            // contentDescription. Do not stack minimumInteractiveComponentSize() on it:
            // material3 already applies the 48dp touch-target enforcement (D-127).
            TextButton(
                onClick = onPickerEntryClick,
                modifier = Modifier.semantics { contentDescription = "选择发生时间" },
            ) {
                Text("选择")
            }
        },
    )
}

@Composable
private fun FieldError(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
internal fun P503ConflictBanner(
    onAbandonConflict: () -> Unit,
) {
    Column {
        Text(
            "请求标识冲突：同一 requestId 已存在不同快照，未创建新交易。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            "修改任一字段可返回编辑；或显式放弃该冲突草稿后新建。",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onAbandonConflict) {
            Text("放弃冲突并新建")
        }
    }
}

@Composable
internal fun P503RejectedBanner() {
    Text(
        "业务校验未通过，未创建交易。修改输入后可重新提交。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/**
 * P8-03 i2b (D-312; spec section 2.6): the typed per-code rejection sentence of a state that carries one. Same
 * visual role as [P503RejectedBanner], with the type's exact copy instead of the shared sentence.
 */
@Composable
internal fun P503RejectionNoticeBanner(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/**
 * P7-02.D E-3: user-facing text for the typed expression rejections (section 5.3 codes); the
 * wording is presentational only and never compared.
 */
internal fun expressionRejectionText(code: EntryExpressionCode): String =
    when (code) {
        EntryExpressionCode.Invalid -> "算式无法识别：仅支持 + - × ÷ 和括号，且不允许负数"
        EntryExpressionCode.DivideByZero -> "算式存在除以零"
        EntryExpressionCode.Overflow -> "算式结果或中间值过大"
        EntryExpressionCode.NonCurrencyPrecision -> "算式结果无法用该币种精度精确表示（如 1/3 或 1/8）"
        EntryExpressionCode.NegativeResult -> "算式结果为负"
    }

/**
 * P702SPEC-03: one-field form for creating or renaming a counterparty. The typed name stays in
 * the reducer-held dialog state; a typed rejection keeps the dialog open (the host simply does
 * not dispatch the close), so the input is never lost.
 */
@Composable
private fun CounterpartyFormDialog(
    title: String,
    confirmText: String,
    nameText: String,
    onNameTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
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
                Spacer(Modifier.height(8.dp))
                Text("币种跟随当前账本（CNY）", style = MaterialTheme.typography.bodySmall)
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

/**
 * P7-08 08.B-2 (spec section 4.1): the optional tag/merchant association section shared by all five
 * entry kinds. The tag list is a multi-select (0..MAX_ANNOTATION_TAGS) and the merchant list a
 * single-select with an explicit "不关联商家" choice; both are optional, so an empty selection is a
 * valid state and no required field is added to ordinary entry. The options arrive already filtered
 * to selectable rows (`active && !tombstoned`), so a disabled or deleted item is never offered for a
 * new association while historical references keep displaying it elsewhere.
 */
@Composable
private fun AnnotationAssociationSection(
    tagMerchantOptions: TagMerchantSelectionOptions,
    selectedTagIds: Set<TagId>,
    selectedMerchantId: MerchantId?,
    onToggleTag: (TagId) -> Unit,
    onSelectMerchant: (MerchantId?) -> Unit,
) {
    Text("标签（可选，可多选）", style = MaterialTheme.typography.titleSmall)
    if (tagMerchantOptions.tags.isEmpty()) {
        Text("当前没有可选的标签。", style = MaterialTheme.typography.bodySmall)
    } else {
        tagMerchantOptions.tags.forEach { tag ->
            val id = TagId(tag.id)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = id in selectedTagIds, onCheckedChange = { onToggleTag(id) })
                Text(tag.name)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("商家（可选，最多一个）", style = MaterialTheme.typography.titleSmall)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selectedMerchantId == null, onClick = { onSelectMerchant(null) })
        Text("不关联商家")
    }
    tagMerchantOptions.merchants.forEach { merchant ->
        val id = MerchantId(merchant.id)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selectedMerchantId == id, onClick = { onSelectMerchant(id) })
            Text(merchant.name)
        }
    }
}
