package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.refundCandidateRowText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal const val DARK_ENTRY_NOTE_MAX_LENGTH = 40

/** Persists the frozen UnknownCommit identity alongside the rememberSaveable entry draft. */
internal val DARK_FROZEN_SNAPSHOT_SAVER: Saver<DarkEntryFrozenSnapshot?, String> =
    Saver(
        save = { snapshot -> snapshot?.encode() ?: "" },
        restore = { encoded -> if (encoded.isEmpty()) null else DarkEntryFrozenSnapshot.decodeOrNull(encoded) },
    )

/** String-list saver for the quick-entry selected tag ids. */
internal val DARK_SELECTED_TAG_IDS_SAVER: Saver<Set<String>, ArrayList<String>> =
    Saver(
        save = { ids -> ArrayList<String>().apply { addAll(ids) } },
        restore = { saved -> saved.toSet() },
    )

private val KEY_ROW_SPACING = 6.dp
private val KEY_HEIGHT = 42.dp
private val SHEET_CONTROL_SIZE = 36.dp

internal fun capDarkEntryNote(text: String): String = darkLimitCodePoints(text, DARK_ENTRY_NOTE_MAX_LENGTH)

data class DarkQuickEntryActivityState(
    val hasUnsavedInput: Boolean = false,
    val busy: Boolean = false,
    val hasUnknownCommit: Boolean = false,
)

/** Resolves the sheet's initial entry kind; both parameter names stay source-compatible. */
internal fun darkQuickEntryInitialKind(
    initialType: DarkEntryKind = DarkEntryKind.EXPENSE,
    initialKind: DarkEntryKind = initialType,
): DarkEntryKind = initialKind

/** Whether the form has any unsaved input, including manual type/category/account changes. */
internal fun darkQuickEntryHasUnsavedInput(
    expression: String = "",
    note: String = "",
    kindEdited: Boolean = false,
    categoryEdited: Boolean = false,
    accountEdited: Boolean = false,
    interest: String = "",
    counterpartyEdited: Boolean = false,
    associationEdited: Boolean = false,
    pendingCounterpartyName: String = "",
): Boolean =
    expression.isNotBlank() ||
        note.isNotBlank() ||
        interest.isNotBlank() ||
        kindEdited ||
        categoryEdited ||
        accountEdited ||
        counterpartyEdited ||
        associationEdited ||
        pendingCounterpartyName.isNotBlank()

internal fun darkQuickEntryAvailableKinds(options: DarkEntryOptions): List<DarkEntryKind> =
    buildList {
        add(DarkEntryKind.EXPENSE)
        add(DarkEntryKind.INCOME)
        add(DarkEntryKind.TRANSFER)
        if (options.lendingAvailable) {
            add(DarkEntryKind.LEND)
            add(DarkEntryKind.COLLECT)
        }
        if (options.refundAvailable) add(DarkEntryKind.REFUND)
    }

internal fun darkQuickEntryLendingAccounts(options: DarkEntryOptions): List<DarkEntryAccountOption> = if (options.lendingAccounts.isNotEmpty()) options.lendingAccounts else options.accounts

internal fun darkQuickEntryRefundAccounts(options: DarkEntryOptions): List<DarkEntryAccountOption> = if (options.accounts.isNotEmpty()) options.accounts else options.lendingAccounts

internal fun darkQuickEntryAccounts(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
): List<DarkEntryAccountOption> =
    when (kind) {
        DarkEntryKind.LEND, DarkEntryKind.COLLECT -> darkQuickEntryLendingAccounts(options)
        DarkEntryKind.REFUND -> darkQuickEntryRefundAccounts(options)
        else -> options.accounts
    }

internal data class DarkQuickEntrySelection(
    val categoryId: String?,
    val sourceAccountId: String?,
    val destinationAccountId: String?,
)

internal data class DarkQuickEntryTypeScopedFields(
    val selectedCounterpartyId: String? = null,
    val selectedOriginalTransactionId: String? = null,
    val destinationAccountId: String? = null,
    val selectedInterestCategoryId: String? = null,
    val interestText: String = "",
)

/**
 * Applies the type-switch clearing matrix: transfer destination account, lending counterparty,
 * refund source transaction and collect interest fields are type-specific and are cleared when
 * the user switches away (and never restored by switching back). Category/account revalidation
 * and notes/amounts stay on their existing cross-type rules.
 */
internal fun darkQuickEntryClearTypeScopedFields(
    previousKind: DarkEntryKind,
    nextKind: DarkEntryKind,
    selectedCounterpartyId: String?,
    selectedOriginalTransactionId: String?,
    destinationAccountId: String?,
    selectedInterestCategoryId: String?,
    interestText: String,
): DarkQuickEntryTypeScopedFields {
    if (previousKind == nextKind) {
        return DarkQuickEntryTypeScopedFields(
            selectedCounterpartyId = selectedCounterpartyId,
            selectedOriginalTransactionId = selectedOriginalTransactionId,
            destinationAccountId = destinationAccountId,
            selectedInterestCategoryId = selectedInterestCategoryId,
            interestText = interestText,
        )
    }
    val leftLending =
        previousKind == DarkEntryKind.LEND || previousKind == DarkEntryKind.COLLECT
    val touchesCollect = previousKind == DarkEntryKind.COLLECT || nextKind == DarkEntryKind.COLLECT
    return DarkQuickEntryTypeScopedFields(
        selectedCounterpartyId = if (leftLending) null else selectedCounterpartyId,
        selectedOriginalTransactionId =
            if (previousKind == DarkEntryKind.REFUND && nextKind != DarkEntryKind.REFUND) {
                null
            } else {
                selectedOriginalTransactionId
            },
        destinationAccountId =
            if (previousKind == DarkEntryKind.TRANSFER && nextKind != DarkEntryKind.TRANSFER) {
                null
            } else {
                destinationAccountId
            },
        selectedInterestCategoryId = if (touchesCollect) null else selectedInterestCategoryId,
        interestText = if (touchesCollect) "" else interestText,
    )
}

internal fun darkRefundRemainingCaption(
    candidate: ManualRefundCandidate?,
    masked: Boolean,
): String =
    candidate?.let {
        val raw = "剩余可退 ¥${formatMinorUnits(it.remaining.minorUnits, it.remaining.currency.precision)}"
        if (masked) maskAmountText(raw) else raw
    } ?: "请选择原支出"

/** Re-validates the selected category and accounts against the options for the current kind. */
internal fun darkQuickEntryRevalidateSelection(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
    selectedCategoryId: String?,
    sourceAccountId: String?,
    destinationAccountId: String?,
): DarkQuickEntrySelection {
    val accounts = darkQuickEntryAccounts(options, kind)
    val source =
        sourceAccountId?.takeIf { id -> accounts.any { it.accountId.value == id } }
            ?: accounts.firstOrNull()?.accountId?.value
    val destination =
        destinationAccountId?.takeIf { id -> accounts.any { it.accountId.value == id } }
            ?: accounts.getOrNull(1)?.accountId?.value
            ?: accounts.firstOrNull()?.accountId?.value
    val categories = darkQuickEntryActiveCategories(options, kind)
    val category =
        selectedCategoryId?.takeIf { id -> categories.any { it.categoryId.value == id } }
            ?: categories.firstOrNull()?.categoryId?.value
    return DarkQuickEntrySelection(
        categoryId = category,
        sourceAccountId = source,
        destinationAccountId = destination,
    )
}

@Composable
fun DarkQuickEntrySheet(
    gateway: DarkEntryGateway?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    initialType: DarkEntryKind = DarkEntryKind.EXPENSE,
    initialKind: DarkEntryKind = initialType,
    navigationRequestKey: Int = 0,
    onActivityChange: (DarkQuickEntryActivityState) -> Unit = {},
    prefillOriginalTransactionId: TransactionId? = null,
    prefillCounterpartyId: CounterpartyId? = null,
    frozenSnapshotStore: DarkEntryFrozenSnapshotStore? = null,
    ledgerGenerationKey: String = "",
    onBusyChanged: ((Boolean) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    val creatingCounterpartyState = remember { mutableStateOf(false) }
    var savedFrozenSnapshot by rememberSaveable(ledgerGenerationKey, stateSaver = DARK_FROZEN_SNAPSHOT_SAVER) {
        mutableStateOf<DarkEntryFrozenSnapshot?>(null)
    }
    val controller =
        remember(gateway, prefillOriginalTransactionId, prefillCounterpartyId, frozenSnapshotStore, ledgerGenerationKey) {
            gateway?.let {
                DarkEntryController(
                    gateway = it,
                    prefillOriginalTransactionId = prefillOriginalTransactionId,
                    prefillCounterpartyId = prefillCounterpartyId,
                    initialFrozenSnapshot = savedFrozenSnapshot,
                    frozenSnapshotStore = frozenSnapshotStore,
                    onFrozenSnapshotChanged = { snapshot -> savedFrozenSnapshot = snapshot },
                    ledgerGenerationKey = ledgerGenerationKey,
                    onBusyChanged = { busy ->
                        onBusyChanged?.invoke(busy || creatingCounterpartyState.value)
                    },
                )
            }
        }
    LaunchedEffect(controller, reloadKey) {
        if (controller != null) {
            if (reloadKey == 0) controller.load() else controller.reload()
        }
    }
    val canDismiss = controller?.canDismiss ?: true
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkQuickEntryTopBar(
            onDismiss = { if (canDismiss) onDismiss() },
            canDismiss = canDismiss,
        )
        if (controller != null && controller.hasUnknownCommit) {
            // Rendered outside the options branch so frozen recovery (recheck) stays reachable
            // even while options are loading or failed to load.
            DarkUnknownCommitBanner(
                message = controller.unknownCommitMessage ?: UNKNOWN_COMMIT_MESSAGE,
                recheckMessage = controller.recheckMessage,
                canRecheck = controller.frozenUnknown != null,
                rechecking = controller.rechecking,
                onRecheck = {
                    scope.launch {
                        val outcome = controller.recheckUnknown()
                        if (outcome == DarkEntryRecheckOutcome.Confirmed) onSaved()
                    }
                },
                onDismiss = { controller.dismissUnknownCommit() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        if (gateway == null || controller == null) {
            DarkSheetMessage(
                text = NOT_READY_MESSAGE,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            val options = controller.options
            if (options == null && controller.loading) {
                DarkSheetMessage(
                    text = "正在读取账户和分类…",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else if (options == null) {
                DarkEntryLoadError(
                    message = controller.loadError ?: "暂时读不到账户和分类，请稍后再试",
                    onRetry = { scope.launch { controller.load() } },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                key(navigationRequestKey) {
                    DarkQuickEntryContent(
                        controller = controller,
                        options = options,
                        onSaved = onSaved,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        initialKind = initialKind,
                        onActivityChange = onActivityChange,
                        onBusyChanged = onBusyChanged,
                        creatingCounterpartyState = creatingCounterpartyState,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkQuickEntryTopBar(
    onDismiss: () -> Unit,
    canDismiss: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkSheetIconButton(
            onClick = onDismiss,
            icon = DarkShellIcons.Close,
            contentDescription = "关闭",
            enabled = canDismiss,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "记一笔",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkSheetIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(SHEET_CONTROL_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.ink else colors.faint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DarkSheetMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DarkEntryLoadError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkEntryActionText(text = "重试", enabled = true, onClick = onRetry)
    }
}

@Composable
private fun DarkQuickEntryContent(
    controller: DarkEntryController,
    options: DarkEntryOptions,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    initialKind: DarkEntryKind = DarkEntryKind.EXPENSE,
    onActivityChange: (DarkQuickEntryActivityState) -> Unit = {},
    onBusyChanged: ((Boolean) -> Unit)? = null,
    creatingCounterpartyState: MutableState<Boolean> = remember { mutableStateOf(false) },
) {
    val scope = rememberCoroutineScope()
    val masked = LocalAppearancePreferences.current.amountMasked()
    val availableKinds = remember(options) { darkQuickEntryAvailableKinds(options) }
    val resolvedInitialKind = if (initialKind in availableKinds) initialKind else availableKinds.first()
    var kind by rememberSaveable(initialKind) { mutableStateOf(darkQuickEntryInitialKind(initialKind = resolvedInitialKind)) }
    var expression by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var destinationAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedOriginalTransactionId by rememberSaveable { mutableStateOf(controller.prefillOriginalTransactionId?.value) }
    var selectedCounterpartyId by rememberSaveable { mutableStateOf(controller.prefillCounterpartyId?.value) }
    var selectedInterestCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var interestText by rememberSaveable { mutableStateOf("") }
    var selectedTagIds by rememberSaveable(stateSaver = DARK_SELECTED_TAG_IDS_SAVER) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedMerchantId by rememberSaveable { mutableStateOf<String?>(null) }
    var associationExpanded by rememberSaveable { mutableStateOf(false) }
    var counterpartyExpanded by rememberSaveable { mutableStateOf(false) }
    var newCounterpartyName by rememberSaveable { mutableStateOf("") }
    val creatingCounterparty = creatingCounterpartyState.value
    var counterpartyMessage by remember { mutableStateOf<String?>(null) }
    var refundCandidates by remember { mutableStateOf<List<ManualRefundCandidate>>(emptyList()) }
    var refundHasMore by remember { mutableStateOf(false) }
    var refundLoading by remember { mutableStateOf(false) }
    var refundLoaded by remember { mutableStateOf(false) }
    var refundError by remember { mutableStateOf<String?>(null) }
    var refundNextOffset by remember { mutableStateOf(0) }
    var refundPickerExpanded by rememberSaveable { mutableStateOf(false) }
    var kindEdited by rememberSaveable { mutableStateOf(false) }
    var categoryEdited by rememberSaveable { mutableStateOf(false) }
    var accountEdited by rememberSaveable { mutableStateOf(false) }
    var counterpartyEdited by rememberSaveable { mutableStateOf(false) }
    var associationEdited by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val writeLocked = controller.submitting || controller.rechecking || controller.hasUnknownCommit
    val writeBusy = writeLocked || creatingCounterparty

    fun setCreatingCounterparty(active: Boolean) {
        creatingCounterpartyState.value = active
        onBusyChanged?.invoke(active || controller.isBusy)
    }

    val activity =
        DarkQuickEntryActivityState(
            hasUnsavedInput =
                darkQuickEntryHasUnsavedInput(
                    expression = expression,
                    note = note,
                    kindEdited = kindEdited,
                    categoryEdited = categoryEdited,
                    accountEdited = accountEdited,
                    interest = interestText,
                    counterpartyEdited = counterpartyEdited,
                    associationEdited = associationEdited,
                    pendingCounterpartyName = newCounterpartyName,
                ),
            busy = controller.isBusy || creatingCounterparty,
            hasUnknownCommit = controller.hasUnknownCommit,
        )
    SideEffect {
        onActivityChange(activity)
    }

    val draft = remember(expression) { DarkExpressionDraft(expression) }
    val categories = activeCategories(options, kind)
    val preview = controller.preview(draft)
    val interestPreview = controller.previewInterest(DarkExpressionDraft(interestText))
    val amountText =
        when (preview) {
            is DarkEntryAmountPreview.Valid ->
                formatMinorUnits(preview.money.minorUnits, options.currency.precision)
            else -> formatMinorUnits(0L, options.currency.precision)
        }
    val previewError = (preview as? DarkEntryAmountPreview.Invalid)?.message
    val interestError =
        if (kind == DarkEntryKind.COLLECT) (interestPreview as? DarkEntryAmountPreview.Invalid)?.message else null
    val inlineMessage = message ?: previewError
    val selectedRefundCandidate = refundCandidates.firstOrNull { it.transactionId.value == selectedOriginalTransactionId }
    val amountCaption =
        when (kind) {
            DarkEntryKind.REFUND -> darkRefundRemainingCaption(selectedRefundCandidate, masked)
            DarkEntryKind.LEND -> "借出本金"
            DarkEntryKind.COLLECT -> "收回本金"
            else -> null
        }

    fun loadRefundPage(
        pageOffset: Int,
        append: Boolean,
    ) {
        if (refundLoading) return
        refundLoading = true
        refundError = null
        scope.launch {
            val result =
                try {
                    controller.loadRefundCandidates(pageSize = REFUND_CANDIDATE_PAGE_SIZE, pageOffset = pageOffset)
                } catch (cancelled: CancellationException) {
                    refundLoading = false
                    throw cancelled
                }
            refundLoading = false
            refundLoaded = true
            when (result) {
                is ManualRefundCandidatesResult.Loaded -> {
                    refundCandidates = if (append) refundCandidates + result.candidates else result.candidates
                    refundHasMore = result.hasMore
                    refundNextOffset = pageOffset + result.candidates.size
                }
                ManualRefundCandidatesResult.Unavailable -> {
                    refundError = "可退交易读取失败"
                    if (!append) {
                        refundCandidates = emptyList()
                        refundHasMore = false
                        refundNextOffset = 0
                    }
                }
            }
        }
    }

    LaunchedEffect(options, kind) {
        val selection =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = kind,
                selectedCategoryId = selectedCategoryId,
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
            )
        if (sourceAccountId != selection.sourceAccountId) sourceAccountId = selection.sourceAccountId
        if (kind == DarkEntryKind.TRANSFER) {
            if (destinationAccountId != selection.destinationAccountId) destinationAccountId = selection.destinationAccountId
        } else if (destinationAccountId != null) {
            destinationAccountId = null
        }
        if (selectedCategoryId != selection.categoryId) selectedCategoryId = selection.categoryId
        if (kind == DarkEntryKind.COLLECT) {
            val nextInterest =
                selectedInterestCategoryId?.takeIf { id -> options.interestCategories.any { it.categoryId.value == id } }
                    ?: options.interestCategories
                        .firstOrNull()
                        ?.categoryId
                        ?.value
            if (selectedInterestCategoryId != nextInterest) selectedInterestCategoryId = nextInterest
        }
        if (kind == DarkEntryKind.REFUND && options.refundAvailable && !refundLoaded && !refundLoading) {
            loadRefundPage(pageOffset = 0, append = false)
        }
    }

    val createCounterparty: () -> Unit = {
        val trimmed = newCounterpartyName.trim()
        if (!writeBusy && !creatingCounterparty) {
            if (trimmed.isEmpty()) {
                counterpartyMessage = "名称不能为空"
            } else {
                setCreatingCounterparty(true)
                counterpartyMessage = null
                scope.launch {
                    val result =
                        try {
                            controller.createCounterparty(trimmed)
                        } catch (cancelled: CancellationException) {
                            setCreatingCounterparty(false)
                            throw cancelled
                        }
                    setCreatingCounterparty(false)
                    when (result) {
                        is DarkCounterpartyCreateResult.Created -> {
                            selectedCounterpartyId = result.counterpartyId.value
                            counterpartyEdited = true
                            newCounterpartyName = ""
                            counterpartyExpanded = false
                            counterpartyMessage = "已新建往来对象：${result.name}"
                            controller.reload()
                        }
                        is DarkCounterpartyCreateResult.Failed -> counterpartyMessage = result.message
                    }
                }
            }
        }
    }

    val onKey: (DarkExpressionKey) -> Unit = { key ->
        expression = draft.press(key).expression
        message = null
    }
    val onSubmit: () -> Unit = {
        if (!writeBusy) {
            message = null
            scope.launch {
                val outcome =
                    controller.submit(
                        kind = kind,
                        draft = draft,
                        categoryId = selectedCategoryId?.let { CategoryId(it) },
                        accountId = sourceAccountId?.let { AccountId(it) },
                        destinationAccountId =
                            if (kind == DarkEntryKind.TRANSFER) {
                                destinationAccountId?.let { AccountId(it) }
                            } else {
                                null
                            },
                        note = note,
                        originalTransactionId = selectedOriginalTransactionId?.let { TransactionId(it) },
                        arrivedAt = null,
                        counterpartyId = selectedCounterpartyId?.let { CounterpartyId(it) },
                        interestDraft = DarkExpressionDraft(interestText),
                        interestCategoryId = selectedInterestCategoryId?.let { CategoryId(it) },
                        tagIds = selectedTagIds.map { TagId(it) }.toSet(),
                        merchantId = selectedMerchantId?.let { MerchantId(it) },
                        refundRemainingMinorUnits = selectedRefundCandidate?.remaining?.minorUnits,
                    )
                when (outcome) {
                    DarkEntrySubmitOutcome.Success -> onSaved()
                    is DarkEntrySubmitOutcome.Rejected -> message = outcome.message
                    is DarkEntrySubmitOutcome.UnknownCommit -> message = outcome.message
                    DarkEntrySubmitOutcome.Busy -> Unit
                }
            }
        }
    }
    val onSelectKind: (DarkEntryKind) -> Unit = { next ->
        val previous = kind
        if (previous != next && !writeBusy) {
            val cleared =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = previous,
                    nextKind = next,
                    selectedCounterpartyId = selectedCounterpartyId,
                    selectedOriginalTransactionId = selectedOriginalTransactionId,
                    destinationAccountId = destinationAccountId,
                    selectedInterestCategoryId = selectedInterestCategoryId,
                    interestText = interestText,
                )
            controller.onEntryKindChanged(previous, next)
            selectedCounterpartyId = cleared.selectedCounterpartyId
            selectedOriginalTransactionId = cleared.selectedOriginalTransactionId
            destinationAccountId = cleared.destinationAccountId
            selectedInterestCategoryId = cleared.selectedInterestCategoryId
            interestText = cleared.interestText
            kind = next
            kindEdited = true
            val selection =
                darkQuickEntryRevalidateSelection(
                    options = options,
                    kind = next,
                    selectedCategoryId = selectedCategoryId,
                    sourceAccountId = sourceAccountId,
                    destinationAccountId = cleared.destinationAccountId,
                )
            selectedCategoryId = selection.categoryId
            sourceAccountId = selection.sourceAccountId
            destinationAccountId = if (next == DarkEntryKind.TRANSFER) selection.destinationAccountId else null
            message = null
        }
    }

    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        DarkEntrySegmented(
            selected = kind,
            kinds = availableKinds,
            onSelect = onSelectKind,
        )
        Spacer(Modifier.height(8.dp))
        DarkQuickEntryKindSection(
            kind = kind,
            options = options,
            categories = categories,
            selectedCategoryId = selectedCategoryId,
            onSelectCategory = {
                selectedCategoryId = it
                categoryEdited = true
                message = null
            },
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            onSelectSourceAccount = {
                sourceAccountId = it
                accountEdited = true
                message = null
            },
            onSelectDestinationAccount = {
                destinationAccountId = it
                accountEdited = true
                message = null
            },
            onSwapAccounts = {
                val previous = sourceAccountId
                sourceAccountId = destinationAccountId
                destinationAccountId = previous
                accountEdited = true
                message = null
            },
            selectedRefundCandidate = selectedRefundCandidate,
            selectedOriginalTransactionId = selectedOriginalTransactionId,
            refundCandidates = refundCandidates,
            refundHasMore = refundHasMore,
            refundLoading = refundLoading,
            refundLoaded = refundLoaded,
            refundError = refundError,
            refundPickerExpanded = refundPickerExpanded,
            onToggleRefundPicker = { refundPickerExpanded = !refundPickerExpanded },
            onSelectRefundCandidate = {
                selectedOriginalTransactionId = it.transactionId.value
                refundPickerExpanded = false
                message = null
            },
            onLoadMoreRefund = { loadRefundPage(pageOffset = refundNextOffset, append = true) },
            onRetryRefund = {
                loadRefundPage(
                    pageOffset = if (refundCandidates.isEmpty()) 0 else refundNextOffset,
                    append = refundCandidates.isNotEmpty(),
                )
            },
            selectedCounterpartyId = selectedCounterpartyId,
            onSelectCounterparty = {
                selectedCounterpartyId = it
                counterpartyEdited = true
                message = null
            },
            counterpartyExpanded = counterpartyExpanded,
            newCounterpartyName = newCounterpartyName,
            onToggleNewCounterparty = {
                counterpartyExpanded = !counterpartyExpanded
                counterpartyMessage = null
            },
            onChangeNewCounterpartyName = { newCounterpartyName = it },
            onCreateCounterparty = createCounterparty,
            creatingCounterparty = creatingCounterparty,
            counterpartyWriteEnabled = !writeLocked,
            counterpartyMessage = counterpartyMessage,
            selectedInterestCategoryId = selectedInterestCategoryId,
            onSelectInterestCategory = {
                selectedInterestCategoryId = it
                message = null
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        DarkQuickEntryDetailsSection(
            kind = kind,
            options = options,
            sourceAccountId = sourceAccountId,
            onSelectSourceAccount = {
                sourceAccountId = it
                accountEdited = true
                message = null
            },
            interestText = interestText,
            interestError = interestError,
            onInterestTextChange = {
                interestText = it
                message = null
            },
            associationExpanded = associationExpanded,
            onToggleAssociation = { associationExpanded = !associationExpanded },
            selectedTagIds = selectedTagIds,
            onToggleTag = { id ->
                selectedTagIds = if (id in selectedTagIds) selectedTagIds - id else selectedTagIds + id
                associationEdited = true
                message = null
            },
            selectedMerchantId = selectedMerchantId,
            onSelectMerchant = { id ->
                selectedMerchantId = id
                associationEdited = true
                message = null
            },
            expressionText = draft.displayExpression,
            amountText = amountText,
            isAmountInvalid = preview is DarkEntryAmountPreview.Invalid,
            inlineMessage = inlineMessage,
            amountCaption = amountCaption,
            note = note,
            onNoteChange = {
                note = capDarkEntryNote(it)
                message = null
            },
            canDismiss = controller.canDismiss,
            onKey = onKey,
            onClearInput = {
                expression = ""
                message = null
            },
            onSubmit = onSubmit,
            submitting = controller.submitting,
            submitEnabled = !writeBusy,
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun DarkQuickEntryDetailsSection(
    kind: DarkEntryKind,
    options: DarkEntryOptions,
    sourceAccountId: String?,
    onSelectSourceAccount: (String) -> Unit,
    interestText: String,
    interestError: String?,
    onInterestTextChange: (String) -> Unit,
    associationExpanded: Boolean,
    onToggleAssociation: () -> Unit,
    selectedTagIds: Set<String>,
    onToggleTag: (String) -> Unit,
    selectedMerchantId: String?,
    onSelectMerchant: (String?) -> Unit,
    expressionText: String,
    amountText: String,
    isAmountInvalid: Boolean,
    inlineMessage: String?,
    amountCaption: String?,
    note: String,
    onNoteChange: (String) -> Unit,
    canDismiss: Boolean,
    onKey: (DarkExpressionKey) -> Unit,
    onClearInput: () -> Unit,
    onSubmit: () -> Unit,
    submitting: Boolean,
    submitEnabled: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    if (kind != DarkEntryKind.TRANSFER) {
        Spacer(Modifier.height(8.dp))
        DarkAccountPickerRow(
            title =
                when (kind) {
                    DarkEntryKind.REFUND -> "到账"
                    DarkEntryKind.LEND -> "借出"
                    DarkEntryKind.COLLECT -> "收回"
                    else -> "账户"
                },
            accounts = darkQuickEntryAccounts(options, kind),
            selectedId = sourceAccountId,
            onSelect = onSelectSourceAccount,
        )
    }
    if (kind == DarkEntryKind.COLLECT) {
        Spacer(Modifier.height(6.dp))
        DarkInterestInput(
            value = interestText,
            error = interestError,
            onValueChange = onInterestTextChange,
        )
    }
    if (kind != DarkEntryKind.TRANSFER && kind != DarkEntryKind.REFUND) {
        Spacer(Modifier.height(6.dp))
        DarkAssociationSection(
            options = options,
            expanded = associationExpanded,
            onToggleExpanded = onToggleAssociation,
            selectedTagIds = selectedTagIds,
            onToggleTag = onToggleTag,
            selectedMerchantId = selectedMerchantId,
            onSelectMerchant = onSelectMerchant,
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = if (kind == DarkEntryKind.REFUND) "到账日期 · ${options.todayText}" else "日期 · ${options.todayText}",
        color = colors.muted,
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(4.dp))
    DarkAmountDisplay(
        expression = expressionText,
        amountText = amountText,
        isInvalid = isAmountInvalid,
        message = inlineMessage,
        caption = amountCaption,
    )
    Spacer(Modifier.height(6.dp))
    if (kind != DarkEntryKind.REFUND) {
        DarkNoteField(
            note = note,
            onNoteChange = onNoteChange,
        )
        Spacer(Modifier.height(8.dp))
    }
    DarkEntryKeypad(
        onKey = { key -> if (canDismiss) onKey(key) },
        onClear = { if (canDismiss) onClearInput() },
        onSubmit = onSubmit,
        submitting = submitting,
        submitEnabled = submitEnabled,
    )
}

@Composable
private fun DarkQuickEntryKindSection(
    kind: DarkEntryKind,
    options: DarkEntryOptions,
    categories: List<DarkEntryCategoryOption>,
    selectedCategoryId: String?,
    onSelectCategory: (String) -> Unit,
    sourceAccountId: String?,
    destinationAccountId: String?,
    onSelectSourceAccount: (String) -> Unit,
    onSelectDestinationAccount: (String) -> Unit,
    onSwapAccounts: () -> Unit,
    selectedRefundCandidate: ManualRefundCandidate?,
    selectedOriginalTransactionId: String?,
    refundCandidates: List<ManualRefundCandidate>,
    refundHasMore: Boolean,
    refundLoading: Boolean,
    refundLoaded: Boolean,
    refundError: String?,
    refundPickerExpanded: Boolean,
    onToggleRefundPicker: () -> Unit,
    onSelectRefundCandidate: (ManualRefundCandidate) -> Unit,
    onLoadMoreRefund: () -> Unit,
    onRetryRefund: () -> Unit,
    selectedCounterpartyId: String?,
    onSelectCounterparty: (String) -> Unit,
    counterpartyExpanded: Boolean,
    newCounterpartyName: String,
    onToggleNewCounterparty: () -> Unit,
    onChangeNewCounterpartyName: (String) -> Unit,
    onCreateCounterparty: () -> Unit,
    creatingCounterparty: Boolean,
    counterpartyWriteEnabled: Boolean,
    counterpartyMessage: String?,
    selectedInterestCategoryId: String?,
    onSelectInterestCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    when (kind) {
        DarkEntryKind.EXPENSE, DarkEntryKind.INCOME ->
            DarkCategoryGrid(
                categories = categories,
                selectedId = selectedCategoryId,
                onSelect = onSelectCategory,
                modifier = modifier,
            )
        DarkEntryKind.TRANSFER ->
            DarkTransferSection(
                options = options,
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
                onSourceSelect = onSelectSourceAccount,
                onDestinationSelect = onSelectDestinationAccount,
                onSwap = onSwapAccounts,
                modifier = modifier,
            )
        DarkEntryKind.REFUND ->
            DarkRefundSection(
                selectedCandidate = selectedRefundCandidate,
                selectedTransactionId = selectedOriginalTransactionId,
                candidates = refundCandidates,
                hasMore = refundHasMore,
                loading = refundLoading,
                loaded = refundLoaded,
                error = refundError,
                pickerExpanded = refundPickerExpanded,
                onTogglePicker = onToggleRefundPicker,
                onSelectCandidate = onSelectRefundCandidate,
                onLoadMore = onLoadMoreRefund,
                onRetry = onRetryRefund,
                modifier = modifier,
            )
        DarkEntryKind.LEND ->
            DarkLendingCounterpartySection(
                options = options,
                selectedId = selectedCounterpartyId,
                onSelect = onSelectCounterparty,
                newExpanded = counterpartyExpanded,
                newName = newCounterpartyName,
                onToggleNew = onToggleNewCounterparty,
                onChangeNewName = onChangeNewCounterpartyName,
                onCreateNew = onCreateCounterparty,
                creating = creatingCounterparty,
                enabled = counterpartyWriteEnabled && !creatingCounterparty,
                message = counterpartyMessage,
                modifier = modifier,
            )
        DarkEntryKind.COLLECT ->
            Column(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "利息分类",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                DarkCategoryGrid(
                    categories = options.interestCategories,
                    selectedId = selectedInterestCategoryId,
                    onSelect = onSelectInterestCategory,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                DarkLendingCounterpartySection(
                    options = options,
                    selectedId = selectedCounterpartyId,
                    onSelect = onSelectCounterparty,
                    newExpanded = counterpartyExpanded,
                    newName = newCounterpartyName,
                    onToggleNew = onToggleNewCounterparty,
                    onChangeNewName = onChangeNewCounterpartyName,
                    onCreateNew = onCreateCounterparty,
                    creating = creatingCounterparty,
                    enabled = counterpartyWriteEnabled && !creatingCounterparty,
                    message = counterpartyMessage,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
    }
}

private const val REFUND_CANDIDATE_PAGE_SIZE = 20

@Composable
private fun DarkRefundSection(
    selectedCandidate: ManualRefundCandidate?,
    selectedTransactionId: String?,
    candidates: List<ManualRefundCandidate>,
    hasMore: Boolean,
    loading: Boolean,
    loaded: Boolean,
    error: String?,
    pickerExpanded: Boolean,
    onTogglePicker: () -> Unit,
    onSelectCandidate: (ManualRefundCandidate) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAppearancePreferences.current.amountMasked()

    fun refundRowText(candidate: ManualRefundCandidate): String {
        val raw = refundCandidateRowText(candidate)
        return if (masked) maskAmountText(raw) else raw
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "原支出",
            color = colors.muted,
            fontSize = 12.sp,
        )
        val selectedText =
            when {
                selectedCandidate != null -> refundRowText(selectedCandidate)
                selectedTransactionId != null -> "已选原交易（不在当前页，可加载更多）"
                else -> "请选择原支出"
            }
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, shape)
                    .clickable(role = Role.Button, onClick = onTogglePicker)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selectedText,
                color = if (selectedTransactionId != null) colors.ink else colors.faint,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (pickerExpanded) "收起" else "选择",
                color = colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (pickerExpanded) {
            when {
                loading && candidates.isEmpty() ->
                    Text(
                        text = "正在读取可退交易…",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                error != null && candidates.isEmpty() -> {
                    Text(text = error, color = colors.signal, fontSize = 12.sp)
                    DarkEntryActionText(text = "重试", enabled = !loading, onClick = onRetry)
                }
                loaded && candidates.isEmpty() ->
                    Text(
                        text = "暂无可退交易",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(candidates, key = { it.transactionId.value }) { candidate ->
                            val selected = candidate.transactionId.value == selectedTransactionId
                            val rowShape = RoundedCornerShape(10.dp)
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(if (selected) colors.accentSoft else colors.surface2)
                                        .border(1.dp, if (selected) colors.accent else colors.line2, rowShape)
                                        .clickable(role = Role.Button, onClick = { onSelectCandidate(candidate) })
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = refundRowText(candidate),
                                    color = if (selected) colors.accentText else colors.ink,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (hasMore) {
                        DarkEntryActionText(text = if (loading) "正在加载更多…" else "加载更多", enabled = !loading, onClick = onLoadMore)
                    }
                    if (error != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = error,
                                color = colors.signal,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            DarkEntryActionText(text = "重试", enabled = !loading, onClick = onRetry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkLendingCounterpartySection(
    options: DarkEntryOptions,
    selectedId: String?,
    onSelect: (String) -> Unit,
    newExpanded: Boolean,
    newName: String,
    onToggleNew: () -> Unit,
    onChangeNewName: (String) -> Unit,
    onCreateNew: () -> Unit,
    creating: Boolean,
    enabled: Boolean = true,
    message: String?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val canInteract = enabled && !creating
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "往来对象",
            color = colors.muted,
            fontSize = 12.sp,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(options.counterparties, key = { it.counterpartyId.value }) { counterparty ->
                DarkEntryChip(
                    text = counterparty.label,
                    selected = counterparty.counterpartyId.value == selectedId,
                    onClick = { onSelect(counterparty.counterpartyId.value) },
                    enabled = canInteract,
                )
            }
            item(key = "new-counterparty") {
                DarkEntryChip(
                    text = "+ 新建往来对象",
                    selected = newExpanded,
                    onClick = onToggleNew,
                    enabled = canInteract,
                )
            }
        }
        if (options.counterparties.isEmpty() && !newExpanded) {
            Text(
                text = "还没有往来对象，可新建一个",
                color = colors.faint,
                fontSize = 12.sp,
            )
        }
        if (newExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DarkInlineTextField(
                    value = newName,
                    placeholder = "往来对象名称",
                    enabled = canInteract,
                    onValueChange = onChangeNewName,
                    modifier = Modifier.weight(1f),
                )
                DarkEntryActionText(
                    text = if (creating) "创建中…" else "创建",
                    enabled = canInteract && newName.isNotBlank(),
                    onClick = onCreateNew,
                )
            }
        }
        message?.let {
            Text(
                text = it,
                color = if (it.startsWith("已新建")) colors.ink2 else colors.signal,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkInterestInput(
    value: String,
    error: String?,
    onValueChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        DarkInlineTextField(
            value = value,
            placeholder = "利息（选填，默认 0）",
            enabled = true,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkAssociationSection(
    options: DarkEntryOptions,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    selectedTagIds: Set<String>,
    onToggleTag: (String) -> Unit,
    selectedMerchantId: String?,
    onSelectMerchant: (String?) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    if (options.activeTags.isEmpty() && options.activeMerchants.isEmpty()) return
    val summary =
        buildList {
            if (selectedTagIds.isNotEmpty()) add("标签 ${selectedTagIds.size}")
            if (selectedMerchantId != null) add("商家 1")
        }.joinToString(" / ").ifEmpty { "未选" }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onToggleExpanded)
                    .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "标签 / 商家（选填）",
                color = colors.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$summary ${if (expanded) "▾" else "▸"}",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        if (expanded) {
            if (options.activeTags.isNotEmpty()) {
                Text(text = "标签（可多选）", color = colors.faint, fontSize = 11.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(options.activeTags, key = { it.tagId.value }) { tag ->
                        DarkEntryChip(
                            text = tag.label,
                            selected = tag.tagId.value in selectedTagIds,
                            onClick = { onToggleTag(tag.tagId.value) },
                        )
                    }
                }
            }
            if (options.activeMerchants.isNotEmpty()) {
                Text(text = "商家（单选）", color = colors.faint, fontSize = 11.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "no-merchant") {
                        DarkEntryChip(
                            text = "不关联",
                            selected = selectedMerchantId == null,
                            onClick = { onSelectMerchant(null) },
                        )
                    }
                    items(options.activeMerchants, key = { it.merchantId.value }) { merchant ->
                        DarkEntryChip(
                            text = merchant.label,
                            selected = merchant.merchantId.value == selectedMerchantId,
                            onClick = {
                                onSelectMerchant(
                                    if (merchant.merchantId.value == selectedMerchantId) null else merchant.merchantId.value,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkUnknownCommitBanner(
    message: String,
    recheckMessage: String?,
    canRecheck: Boolean,
    rechecking: Boolean,
    onRecheck: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.signalSoft)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = message,
            color = colors.ink,
            fontSize = 12.sp,
        )
        if (recheckMessage != null) {
            Text(
                text = recheckMessage,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canRecheck) {
                DarkEntryActionText(
                    text = if (rechecking) "核对中…" else "核对状态",
                    enabled = !rechecking,
                    onClick = onRecheck,
                )
            } else {
                DarkEntryActionText(
                    text = "知道了",
                    enabled = !rechecking,
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun DarkInlineTextField(
    value: String,
    placeholder: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(color = if (enabled) colors.ink else colors.muted, fontSize = 13.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            modifier
                .height(40.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.faint,
                            fontSize = 13.sp,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}

@Composable
private fun DarkEntryActionText(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(if (destructive) colors.signalSoft else colors.surface2)
                .border(1.dp, if (destructive) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color =
                when {
                    !enabled -> colors.faint
                    destructive -> colors.signal
                    else -> colors.accentText
                },
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkEntryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier =
            modifier
                .height(32.dp)
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) colors.accentText else colors.ink,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun activeCategories(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
): List<DarkEntryCategoryOption> = darkQuickEntryActiveCategories(options, kind)

internal fun darkQuickEntryActiveCategories(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
): List<DarkEntryCategoryOption> =
    when (kind) {
        DarkEntryKind.EXPENSE -> options.expenseCategories
        DarkEntryKind.INCOME -> options.incomeCategories
        DarkEntryKind.TRANSFER,
        DarkEntryKind.REFUND,
        DarkEntryKind.LEND,
        DarkEntryKind.COLLECT,
        -> emptyList()
    }

@Composable
private fun DarkEntrySegmented(
    selected: DarkEntryKind,
    kinds: List<DarkEntryKind>,
    onSelect: (DarkEntryKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        kinds.forEach { entry ->
            val isSelected = entry == selected
            val itemShape = RoundedCornerShape(10.dp)
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(itemShape)
                        .background(if (isSelected) colors.accentSoft else Color.Transparent)
                        .clickable(role = Role.Tab, onClick = { onSelect(entry) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = entry.label,
                    color = if (isSelected) colors.accentText else colors.muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun DarkCategoryGrid(
    categories: List<DarkEntryCategoryOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    if (categories.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "还没有可用的分类",
                color = colors.muted,
                fontSize = 13.sp,
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories.size, key = { index -> categories[index].categoryId.value }) { index ->
            val category = categories[index]
            val isSelected = category.categoryId.value == selectedId
            val shape = RoundedCornerShape(14.dp)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .clickable(role = Role.Button, onClick = { onSelect(category.categoryId.value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = category.label,
                    color = if (isSelected) colors.accentText else colors.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun DarkTransferSection(
    options: DarkEntryOptions,
    sourceAccountId: String?,
    destinationAccountId: String?,
    onSourceSelect: (String) -> Unit,
    onDestinationSelect: (String) -> Unit,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sourceLabel = options.accounts.firstOrNull { it.accountId.value == sourceAccountId }?.label ?: "请选择"
    val destinationLabel = options.accounts.firstOrNull { it.accountId.value == destinationAccountId }?.label ?: "请选择"
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DarkTransferAccountCard(
                title = "转出账户",
                label = sourceLabel,
                modifier = Modifier.weight(1f),
            )
            DarkSwapButton(onClick = onSwap)
            DarkTransferAccountCard(
                title = "转入账户",
                label = destinationLabel,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        DarkAccountPickerRow(
            title = "转出",
            accounts = options.accounts,
            selectedId = sourceAccountId,
            onSelect = onSourceSelect,
        )
        Spacer(Modifier.height(6.dp))
        DarkAccountPickerRow(
            title = "转入",
            accounts = options.accounts,
            selectedId = destinationAccountId,
            onSelect = onDestinationSelect,
        )
    }
}

@Composable
private fun DarkTransferAccountCard(
    title: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            modifier
                .height(58.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 11.sp,
            maxLines = 1,
        )
        Text(
            text = label,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DarkSwapButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(SHEET_CONTROL_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Swap,
            contentDescription = "互换转出转入账户",
            tint = colors.accentText,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DarkAccountPickerRow(
    title: String,
    accounts: List<DarkEntryAccountOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.width(40.dp),
        )
        if (accounts.isEmpty()) {
            Text(
                text = "没有可用账户",
                color = colors.faint,
                fontSize = 12.sp,
            )
        } else {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(accounts, key = { it.accountId.value }) { account ->
                    val isSelected = account.accountId.value == selectedId
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        modifier =
                            Modifier
                                .height(32.dp)
                                .clip(shape)
                                .background(if (isSelected) colors.accentSoft else colors.surface2)
                                .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                                .clickable(role = Role.Button, onClick = { onSelect(account.accountId.value) })
                                .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = account.label,
                            color = if (isSelected) colors.accentText else colors.ink,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkAmountDisplay(
    expression: String,
    amountText: String,
    isInvalid: Boolean,
    message: String?,
    modifier: Modifier = Modifier,
    caption: String? = null,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        if (caption != null) {
            Text(
                text = caption,
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = expression.ifEmpty { "0" },
            color = colors.muted,
            fontSize = 15.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
        Text(
            text = "¥$amountText",
            style =
                TextStyle(
                    color = if (isInvalid) colors.muted else colors.ink,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (message != null) {
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun DarkNoteField(
    note: String,
    onNoteChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = note,
        onValueChange = onNoteChange,
        singleLine = true,
        textStyle = TextStyle(color = colors.ink, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (note.isEmpty()) {
                        Text(
                            text = "备注（选填，最多 40 字）",
                            color = colors.faint,
                            fontSize = 14.sp,
                        )
                    }
                    innerTextField()
                }
                Text(
                    text = "${darkCodePointCount(note)}/$DARK_ENTRY_NOTE_MAX_LENGTH",
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
        },
    )
}

@Composable
private fun DarkEntryKeypad(
    onKey: (DarkExpressionKey) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    submitting: Boolean,
    submitEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val rows =
        listOf(
            listOf(DarkExpressionKey.SEVEN, DarkExpressionKey.EIGHT, DarkExpressionKey.NINE, DarkExpressionKey.DELETE),
            listOf(DarkExpressionKey.FOUR, DarkExpressionKey.FIVE, DarkExpressionKey.SIX, DarkExpressionKey.PLUS),
            listOf(DarkExpressionKey.ONE, DarkExpressionKey.TWO, DarkExpressionKey.THREE, DarkExpressionKey.MINUS),
            listOf(DarkExpressionKey.DECIMAL, DarkExpressionKey.ZERO, DarkExpressionKey.MULTIPLY, DarkExpressionKey.DIVIDE),
        )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(KEY_ROW_SPACING),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KEY_ROW_SPACING),
            ) {
                row.forEach { key ->
                    DarkKeyButton(
                        key = key,
                        onClick = { onKey(key) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KEY_ROW_SPACING),
        ) {
            DarkKeyButton(
                key = DarkExpressionKey.CLEAR,
                onClick = onClear,
                modifier = Modifier.weight(1f),
            )
            DarkSubmitButton(
                submitting = submitting,
                enabled = submitEnabled,
                onClick = onSubmit,
                modifier = Modifier.weight(3f),
            )
        }
    }
}

@Composable
private fun DarkKeyButton(
    key: DarkExpressionKey,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val isMuted = key == DarkExpressionKey.DELETE || key == DarkExpressionKey.CLEAR
    val background = if (isMuted) colors.surface else colors.surface2
    val textColor =
        when {
            key.isOperator -> colors.accentText
            isMuted -> colors.muted
            else -> colors.ink
        }
    Box(
        modifier =
            modifier
                .height(KEY_HEIGHT)
                .clip(shape)
                .background(background)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = key.label,
            color = textColor,
            fontSize = if (isMuted) 14.sp else 17.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkSubmitButton(
    submitting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val active = enabled && !submitting
    Box(
        modifier =
            modifier
                .height(KEY_HEIGHT)
                .clip(shape)
                .background(if (active) colors.accent else colors.surface3)
                .border(1.dp, if (active) colors.accent else colors.line2, shape)
                .clickable(enabled = active, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (submitting) "记账中…" else "记下这笔",
            color = if (active) colors.accentOn else colors.muted,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
