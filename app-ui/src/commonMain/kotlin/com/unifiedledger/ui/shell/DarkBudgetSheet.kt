package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.BudgetLimitDraft
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import ui.feice.mochi.basic.MochiButtonStyle

private val BUDGET_TOP_BAR_HEIGHT = 52.dp

internal const val DARK_BUDGET_SHEET_TITLE = "预算设置"
internal const val DARK_BUDGET_TOTAL_SECTION_TITLE = "总预算"
internal const val DARK_BUDGET_CATEGORY_SECTION_TITLE = "分类预算"
internal const val DARK_BUDGET_ADD_CATEGORY_LABEL = "新增分类预算"
internal const val DARK_BUDGET_EMPTY_CATEGORY_MESSAGE = "还没设分类预算"
internal const val DARK_BUDGET_INACTIVE_CATEGORY_SUFFIX = "（已停用）"
internal const val DARK_BUDGET_INACTIVE_EDIT_NOTICE = "该分类已停用，仅可修改或关闭既有预算。"

/** Variant of the shell back button that supports a disabled state (e.g. while a write runs). */
@Composable
internal fun DarkBackButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    QuietGlassIconButton(
        onClick = onClick,
        contentDescription = "返回",
        modifier = modifier,
        enabled = enabled,
        size = 38.dp,
        fallbackStyle =
            if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
                MochiButtonStyle.Outlined
            } else {
                MochiButtonStyle.Tonal
            },
    ) { tint ->
        Icon(
            imageVector = DarkShellIcons.Back,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun DarkBudgetSheet(
    gateway: DarkInsightsGateway?,
    month: YearMonth,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onBudgetChanged: () -> Unit = {},
    onBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    onBudgetBusyChanged: ((Boolean) -> Unit)? = null,
    target: BudgetEditTarget? = null,
    autoOpenTotal: Boolean = false,
    unknownFreezeHolder: DarkBudgetUnknownFreezeHolder? = null,
) {
    val colors = DarkLedgerTheme.colors
    val preferences = LocalAppearancePreferences.current
    val amountMasked = LocalAmountMask.current || preferences.amountMasked()
    val latestOnBudgetChanged = rememberUpdatedState(onBudgetChanged)
    val latestOnBudgetBusyChanged = rememberUpdatedState(onBudgetBusyChanged)
    val controller =
        remember(gateway, month, target?.openSequence) {
            DarkBudgetController(
                gateway = gateway,
                month = month,
                target = target,
                unknownFreezeHolder = unknownFreezeHolder,
                onSubmittingChanged = { busy -> latestOnBudgetBusyChanged.value?.invoke(busy) },
                onBudgetChanged = { latestOnBudgetChanged.value() },
            )
        }
    val scope = rememberCoroutineScope()
    var addingCategory by remember(controller) { mutableStateOf(false) }
    var autoOpenConsumed by remember(controller) { mutableStateOf(false) }
    val latestOnBackHandlerChanged = rememberUpdatedState(onBackHandlerChanged)
    val backHandler =
        remember(controller, controller.editing, controller.submitting) {
            {
                when {
                    controller.submitting -> true
                    controller.editing != null -> {
                        controller.cancelEditor()
                        true
                    }
                    else -> false
                }
            }
        }
    DisposableEffect(backHandler) {
        latestOnBackHandlerChanged.value(backHandler)
        onDispose { latestOnBackHandlerChanged.value(null) }
    }
    DisposableEffect(controller) {
        onDispose { latestOnBudgetBusyChanged.value?.invoke(false) }
    }
    LaunchedEffect(controller) { controller.load() }
    LaunchedEffect(controller, controller.state, autoOpenTotal, amountMasked) {
        if (
            darkBudgetShouldAutoOpenTotal(
                autoOpenTotal = autoOpenTotal,
                autoOpenConsumed = autoOpenConsumed,
                statePresent = controller.state != null,
                editingPresent = controller.editing != null,
            )
        ) {
            // Ledger entry opens the total budget editor exactly once after the first successful
            // load; cancelling later must not re-open on recomposition.
            if (controller.openScope(BudgetScope.Total, masked = amountMasked)) autoOpenConsumed = true
        }
    }
    val handleBack: () -> Unit = {
        when {
            controller.submitting -> Unit
            controller.editing != null -> controller.cancelEditor()
            else -> onDismiss()
        }
    }
    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val topInset = statusBarTop + BUDGET_TOP_BAR_HEIGHT
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(BUDGET_TOP_BAR_HEIGHT).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DarkBackButton(
                        onClick = handleBack,
                        enabled = !controller.submitting,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = DARK_BUDGET_SHEET_TITLE,
                        color = colors.ink,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        body = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                val editing = controller.editing
                if (editing != null) {
                    DarkBudgetEditorPanel(
                        controller = controller,
                        entry = editing,
                        month = month,
                        currency = controller.currency,
                        amountMasked = amountMasked,
                        topInset = topInset,
                        onCancel = controller::cancelEditor,
                        onRetryLoad = { scope.launch { controller.load() } },
                        onReconcileFrozen = controller::reconcileFrozenScope,
                        onSubmitLimit = {
                            scope.launch(start = CoroutineStart.UNDISPATCHED) { controller.saveLimit() }
                        },
                        onCloseBudget = {
                            scope.launch(start = CoroutineStart.UNDISPATCHED) { controller.closeBudget() }
                        },
                    )
                } else {
                    when {
                        controller.loading && controller.state == null ->
                            DarkBudgetMessage(
                                text = "正在读取预算设置…",
                                modifier = Modifier.padding(top = topInset),
                            )
                        controller.loadError != null ->
                            DarkBudgetErrorState(
                                message = controller.loadError.orEmpty(),
                                notice = controller.notice,
                                onRetry = { scope.launch { controller.load() } },
                                modifier = Modifier.padding(top = topInset),
                            )
                        controller.state == null ->
                            DarkBudgetMessage(
                                text = DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE,
                                modifier = Modifier.padding(top = topInset),
                            )
                        else ->
                            DarkBudgetStateList(
                                controller = controller,
                                month = month,
                                state = controller.state!!,
                                amountMasked = amountMasked,
                                addingCategory = addingCategory,
                                showCategories = target?.source != BudgetEditSource.Ledger,
                                topInset = topInset,
                                onToggleAddCategory = { addingCategory = !addingCategory },
                                onEdit = { entry -> controller.openEditor(entry, masked = amountMasked) },
                                onClose = { entry ->
                                    if (controller.openEditor(entry, masked = amountMasked)) {
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { controller.closeBudget() }
                                    }
                                },
                                onAddCategory = { choice ->
                                    addingCategory = false
                                    controller.openAddCategory(choice, masked = amountMasked)
                                },
                                onRetryLoad = { scope.launch { controller.load() } },
                            )
                    }
                }
            }
        },
    )
}

@Composable
private fun DarkBudgetStateList(
    controller: DarkBudgetController,
    month: YearMonth,
    state: DarkBudgetEditorState,
    amountMasked: Boolean,
    addingCategory: Boolean,
    showCategories: Boolean,
    topInset: Dp,
    onToggleAddCategory: () -> Unit,
    onEdit: (DarkBudgetEditorEntry) -> Unit,
    onClose: (DarkBudgetEditorEntry) -> Unit,
    onAddCategory: (DarkBudgetCategoryChoice) -> Unit,
    onRetryLoad: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val currency = state.currency
    val categorySection = darkBudgetCategorySectionView(state, showCategories, amountMasked)
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier =
            Modifier
                .fillMaxSize()
                .quietScrollEdge(
                    enabled = true,
                    top = topInset,
                    alpha = {
                        quietScrollEdgeAlpha(
                            firstVisibleItemIndex = listState.firstVisibleItemIndex,
                            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                        )
                    },
                ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topInset + 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "budget-notice") {
            controller.notice?.let { notice ->
                DarkBudgetNotice(text = notice, isError = controller.noticeIsError)
            }
            controller.loadError?.let { error ->
                DarkBudgetNotice(text = error, isError = true)
                Spacer(Modifier.height(6.dp))
                DarkBudgetActionButton(text = "重试", onClick = onRetryLoad)
            }
        }
        item(key = "budget-month") {
            Text(
                text = "${month.year}年${month.month.ordinal + 1}月 · ${currency.code}",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        item(key = "budget-total") {
            DarkBudgetEntryCard(
                title = DARK_BUDGET_TOTAL_SECTION_TITLE,
                entry = state.total,
                currency = currency,
                amountMasked = amountMasked,
                onEdit = { onEdit(state.total) },
                onClose = { onClose(state.total) },
            )
        }
        if (categorySection.showSection) {
            item(key = "budget-category-title") {
                Text(
                    text = DARK_BUDGET_CATEGORY_SECTION_TITLE,
                    color = colors.muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (categorySection.masked) {
                item(key = "budget-category-masked") {
                    Text(
                        text = categorySection.neutralText.orEmpty(),
                        color = colors.ink2,
                        fontSize = 13.sp,
                        modifier =
                            Modifier.clearAndSetSemantics {
                                contentDescription = DARK_BUDGET_CATEGORY_MASKED_TEXT
                            },
                    )
                }
            } else {
                if (categorySection.showEmptyMessage) {
                    item(key = "budget-category-empty") {
                        Text(
                            text = DARK_BUDGET_EMPTY_CATEGORY_MESSAGE,
                            color = colors.ink2,
                            fontSize = 13.sp,
                        )
                    }
                } else {
                    items(categorySection.entries, key = { entry -> budgetScopeKey(entry.scope) }) { entry ->
                        DarkBudgetEntryCard(
                            title = entry.label + if (!entry.categoryActive) DARK_BUDGET_INACTIVE_CATEGORY_SUFFIX else "",
                            entry = entry,
                            currency = currency,
                            amountMasked = amountMasked,
                            onEdit = { onEdit(entry) },
                            onClose = { onClose(entry) },
                        )
                    }
                }
                item(key = "budget-add-category") {
                    if (categorySection.showAddAction) {
                        DarkBudgetActionButton(
                            text = if (addingCategory) "收起分类列表" else DARK_BUDGET_ADD_CATEGORY_LABEL,
                            onClick = onToggleAddCategory,
                        )
                        if (addingCategory) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                categorySection.addableCategories.forEach { choice ->
                                    DarkBudgetChoiceRow(
                                        text = choice.name,
                                        onClick = { onAddCategory(choice) },
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "没有可新增的分类预算。",
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkBudgetEntryCard(
    title: String,
    entry: DarkBudgetEditorEntry,
    currency: CurrencyUnit,
    amountMasked: Boolean,
    onEdit: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, if (!amountMasked && entry.isMonitored) colors.line2 else colors.line, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = darkBudgetConfigStateText(entry, currency, amountMasked),
            color = if (amountMasked || entry.isClosed || entry.isUnconfigured) colors.muted else colors.ink2,
            fontSize = 13.sp,
        )
        darkBudgetUsedText(entry, currency, amountMasked)?.let { used ->
            Text(
                text = used,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        if (!entry.categoryActive && entry.categoryId != null) {
            Text(
                text = DARK_BUDGET_INACTIVE_EDIT_NOTICE,
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        if (amountMasked) {
            // Uniform action/status styling: masked mode must not reveal configured/monitored
            // state through distinct labels, a conditional close button or status colors.
            DarkBudgetActionButton(
                text = "编辑预算",
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DarkBudgetActionButton(
                    text = if (entry.isUnconfigured) "设置额度" else "修改额度",
                    onClick = onEdit,
                    modifier = Modifier.weight(1f),
                )
                if (entry.isMonitored) {
                    DarkBudgetActionButton(
                        text = "关闭预算",
                        onClick = onClose,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkBudgetEditorPanel(
    controller: DarkBudgetController,
    entry: DarkBudgetEditorEntry,
    month: YearMonth,
    currency: CurrencyUnit,
    amountMasked: Boolean,
    topInset: Dp,
    onCancel: () -> Unit,
    onRetryLoad: () -> Unit,
    onReconcileFrozen: () -> Unit,
    onSubmitLimit: () -> Unit,
    onCloseBudget: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    var inputFocused by remember(controller) { mutableStateOf(false) }
    val focusRequester = remember(controller) { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(amountMasked, controller, entry.scope) {
        if (amountMasked) controller.clearMaskedDraft()
    }
    LazyColumn(
        state = listState,
        modifier =
            Modifier
                .fillMaxSize()
                .quietScrollEdge(
                    enabled = true,
                    top = topInset,
                    alpha = {
                        quietScrollEdgeAlpha(
                            firstVisibleItemIndex = listState.firstVisibleItemIndex,
                            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                        )
                    },
                ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topInset + 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val frozenWarning = controller.frozenWarning
        if (frozenWarning != null) {
            item(key = "editor-frozen-warning") {
                DarkBudgetNotice(text = frozenWarning, isError = true)
            }
        }
        item(key = "editor-notice") {
            controller.notice?.let { notice ->
                if (notice != frozenWarning) {
                    DarkBudgetNotice(text = notice, isError = controller.noticeIsError)
                }
            }
        }
        item(key = "editor-card") {
            val shape = RoundedCornerShape(18.dp)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.surface)
                        .border(1.dp, colors.line2, shape)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${month.year}年${month.month.ordinal + 1}月 · ${currency.code}",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                Text(
                    text = entry.label + if (!entry.categoryActive) DARK_BUDGET_INACTIVE_CATEGORY_SUFFIX else "",
                    color = colors.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = darkBudgetConfigStateText(entry, currency, amountMasked),
                    color = colors.ink2,
                    fontSize = 13.sp,
                )
                darkBudgetUsedText(entry, currency, amountMasked)?.let { used ->
                    Text(
                        text = used,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                if (!controller.canEdit(entry)) {
                    Text(
                        text = DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE,
                        color = colors.signal,
                        fontSize = 12.sp,
                    )
                }
                Text(
                    text = "额度（${currency.code}，最多 ${currency.precision} 位小数）",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
                if (amountMasked) {
                    Text(
                        text = DARK_BUDGET_MASKED_EDITOR_HINT,
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                }
                val enteredText =
                    darkBudgetEditorFieldText(controller.limitText, amountMasked, inputFocused)
                val fieldShape = RoundedCornerShape(12.dp)
                val fieldEditable =
                    controller.canEdit(entry) &&
                        !controller.editingFrozen &&
                        !controller.submitting &&
                        !controller.loading &&
                        !amountMasked &&
                        controller.loadError == null
                BasicTextField(
                    value = enteredText,
                    onValueChange = { text ->
                        if (fieldEditable) controller.updateLimitText(text)
                    },
                    enabled = fieldEditable,
                    singleLine = true,
                    textStyle =
                        DarkLedgerTheme.textStyles.titleMedium.copy(
                            color = colors.ink,
                            fontFeatureSettings = "tnum",
                        ),
                    cursorBrush = SolidColor(colors.accent),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(fieldShape)
                            .background(colors.surface2)
                            .border(1.dp, colors.line2, fieldShape)
                            .focusRequester(focusRequester)
                            .onFocusChanged { state -> inputFocused = state.isFocused },
                    decorationBox = { inner ->
                        Box(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (enteredText.isEmpty()) {
                                Text(
                                    text = if (amountMasked) DARK_BUDGET_MASKED_VALUE else "0.00",
                                    color = colors.faint,
                                    fontSize = 15.sp,
                                )
                            }
                            inner()
                        }
                    },
                )
                if (entry.scope == BudgetScope.Total) {
                    val parsedLimit = controller.limitDraft
                    val scrubBaseMinor =
                        if (amountMasked) 0L else (parsedLimit as? BudgetLimitDraft.Valid)?.minorUnits ?: 0L
                    val scrubEnabled =
                        fieldEditable && (controller.limitText.isEmpty() || parsedLimit is BudgetLimitDraft.Valid)
                    DarkBudgetScrubber(
                        initialMinor = scrubBaseMinor,
                        precision = currency.precision,
                        enabled = scrubEnabled,
                        onScrubDraft = controller::updateLimitText,
                        onRequestFocus = {
                            if (fieldEditable) focusRequester.requestFocus()
                        },
                    )
                }
                controller.loadError?.let { error ->
                    DarkBudgetNotice(text = error, isError = true)
                    DarkBudgetActionButton(
                        text = if (controller.loading) "重试中…" else DARK_BUDGET_RETRY_LABEL,
                        onClick = onRetryLoad,
                        enabled = !controller.submitting && !controller.loading,
                    )
                }
                controller.editorError?.let { error ->
                    Text(
                        text = error,
                        color = colors.signal,
                        fontSize = 12.sp,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }
                if (controller.editingFrozen) {
                    Text(
                        text = DARK_BUDGET_FROZEN_RECONCILE_HINT,
                        color = colors.ink2,
                        fontSize = 12.sp,
                    )
                    DarkBudgetActionButton(
                        text = DARK_BUDGET_FROZEN_RELOAD_ACTION,
                        onClick = onRetryLoad,
                        enabled = !controller.submitting && !controller.loading,
                    )
                    DarkBudgetActionButton(
                        text = DARK_BUDGET_RECONCILE_FROZEN_ACTION,
                        onClick = onReconcileFrozen,
                        enabled = controller.reconcileEnabled && !amountMasked,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!amountMasked && entry.isMonitored) {
                        DarkBudgetActionButton(
                            text = if (controller.submitting) "提交中…" else "关闭预算",
                            onClick = onCloseBudget,
                            enabled = controller.closeEnabled && !amountMasked,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DarkBudgetActionButton(
                        text = if (controller.submitting) "提交中…" else "保存",
                        onClick = onSubmitLimit,
                        enabled = controller.saveEnabled && !amountMasked,
                        modifier = Modifier.weight(1f),
                    )
                }
                DarkBudgetActionButton(
                    text = "取消",
                    onClick = onCancel,
                    enabled = !controller.submitting,
                )
            }
        }
    }
}

@Composable
private fun DarkBudgetChoiceRow(
    text: String,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = colors.ink,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "设置",
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkBudgetActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier =
            modifier
                .height(42.dp)
                .clip(shape)
                .background(if (enabled) colors.surface2 else colors.surface)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentText else colors.faint,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkBudgetNotice(
    text: String,
    isError: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (isError) colors.signalSoft else colors.surface2)
                .border(1.dp, if (isError) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics {
                    if (isError) liveRegion = LiveRegionMode.Assertive
                },
    ) {
        Text(
            text = text,
            color = if (isError) colors.signal else colors.ink2,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DarkBudgetMessage(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = modifier.fillMaxSize().padding(24.dp),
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
private fun DarkBudgetErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    notice: String? = null,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (notice != null) {
            DarkBudgetNotice(text = notice, isError = true)
            Spacer(Modifier.height(12.dp))
        }
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkBudgetActionButton(text = "重试", onClick = onRetry)
    }
}
