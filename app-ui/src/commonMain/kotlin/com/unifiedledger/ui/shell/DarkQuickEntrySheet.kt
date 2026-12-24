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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch

internal const val DARK_ENTRY_NOTE_MAX_LENGTH = 40

private val KEY_ROW_SPACING = 6.dp
private val KEY_HEIGHT = 42.dp
private val SHEET_CONTROL_SIZE = 36.dp

internal fun capDarkEntryNote(text: String): String = if (text.length <= DARK_ENTRY_NOTE_MAX_LENGTH) text else text.take(DARK_ENTRY_NOTE_MAX_LENGTH)

data class DarkQuickEntryActivityState(
    val hasUnsavedInput: Boolean = false,
    val busy: Boolean = false,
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
): Boolean = expression.isNotBlank() || note.isNotBlank() || kindEdited || categoryEdited || accountEdited

internal data class DarkQuickEntrySelection(
    val categoryId: String?,
    val sourceAccountId: String?,
    val destinationAccountId: String?,
)

/** Re-validates the selected category and accounts against the options for the current kind. */
internal fun darkQuickEntryRevalidateSelection(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
    selectedCategoryId: String?,
    sourceAccountId: String?,
    destinationAccountId: String?,
): DarkQuickEntrySelection {
    val accounts = options.accounts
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
) {
    val colors = DarkLedgerTheme.colors
    val controller = remember(gateway) { gateway?.let { DarkEntryController(it) } }
    LaunchedEffect(controller, reloadKey) {
        if (controller != null) {
            if (reloadKey == 0) controller.load() else controller.reload()
        }
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkQuickEntryTopBar(onDismiss = onDismiss)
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
                DarkSheetMessage(
                    text = controller.loadError ?: "暂时读不到账户和分类，请稍后再试",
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
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkQuickEntryTopBar(onDismiss: () -> Unit) {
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
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.ink,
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
private fun DarkQuickEntryContent(
    controller: DarkEntryController,
    options: DarkEntryOptions,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    initialKind: DarkEntryKind = DarkEntryKind.EXPENSE,
    onActivityChange: (DarkQuickEntryActivityState) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable(initialKind) { mutableStateOf(darkQuickEntryInitialKind(initialKind = initialKind)) }
    var expression by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var destinationAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var kindEdited by rememberSaveable { mutableStateOf(false) }
    var categoryEdited by rememberSaveable { mutableStateOf(false) }
    var accountEdited by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val activity =
        DarkQuickEntryActivityState(
            hasUnsavedInput =
                darkQuickEntryHasUnsavedInput(
                    expression = expression,
                    note = note,
                    kindEdited = kindEdited,
                    categoryEdited = categoryEdited,
                    accountEdited = accountEdited,
                ),
            busy = controller.submitting || controller.unknownCommitMessage != null,
        )
    SideEffect {
        onActivityChange(activity)
    }

    val draft = remember(expression) { DarkExpressionDraft(expression) }
    val categories = activeCategories(options, kind)
    val preview = controller.preview(draft)
    val amountText =
        when (preview) {
            is DarkEntryAmountPreview.Valid ->
                formatMinorUnits(preview.money.minorUnits, options.currency.precision)
            else -> formatMinorUnits(0L, options.currency.precision)
        }
    val previewError = (preview as? DarkEntryAmountPreview.Invalid)?.message
    val visibleMessage = controller.unknownCommitMessage ?: message ?: previewError
    val submitEnabled = !controller.submitting && controller.unknownCommitMessage == null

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
        if (destinationAccountId != selection.destinationAccountId) destinationAccountId = selection.destinationAccountId
        if (selectedCategoryId != selection.categoryId) selectedCategoryId = selection.categoryId
    }

    val onKey: (DarkExpressionKey) -> Unit = { key ->
        expression = draft.press(key).expression
        message = null
    }
    val onSubmit: () -> Unit = {
        message = null
        scope.launch {
            val outcome =
                controller.submit(
                    kind = kind,
                    draft = draft,
                    categoryId = selectedCategoryId?.let { CategoryId(it) },
                    accountId = sourceAccountId?.let { AccountId(it) },
                    destinationAccountId = destinationAccountId?.let { AccountId(it) },
                    note = note,
                )
            when (outcome) {
                DarkEntrySubmitOutcome.Success -> onSaved()
                is DarkEntrySubmitOutcome.Rejected -> message = outcome.message
                is DarkEntrySubmitOutcome.UnknownCommit -> message = outcome.message
                DarkEntrySubmitOutcome.Busy -> Unit
            }
        }
    }

    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        DarkEntrySegmented(
            selected = kind,
            onSelect = { next ->
                val selection =
                    darkQuickEntryRevalidateSelection(
                        options = options,
                        kind = next,
                        selectedCategoryId = selectedCategoryId,
                        sourceAccountId = sourceAccountId,
                        destinationAccountId = destinationAccountId,
                    )
                kind = next
                kindEdited = true
                selectedCategoryId = selection.categoryId
                sourceAccountId = selection.sourceAccountId
                destinationAccountId = selection.destinationAccountId
                message = null
            },
        )
        Spacer(Modifier.height(8.dp))
        when (kind) {
            DarkEntryKind.EXPENSE, DarkEntryKind.INCOME ->
                DarkCategoryGrid(
                    categories = categories,
                    selectedId = selectedCategoryId,
                    onSelect = {
                        selectedCategoryId = it
                        categoryEdited = true
                        message = null
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            DarkEntryKind.TRANSFER ->
                DarkTransferSection(
                    options = options,
                    sourceAccountId = sourceAccountId,
                    destinationAccountId = destinationAccountId,
                    onSourceSelect = {
                        sourceAccountId = it
                        accountEdited = true
                        message = null
                    },
                    onDestinationSelect = {
                        destinationAccountId = it
                        accountEdited = true
                        message = null
                    },
                    onSwap = {
                        val previous = sourceAccountId
                        sourceAccountId = destinationAccountId
                        destinationAccountId = previous
                        accountEdited = true
                        message = null
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
        }
        if (kind != DarkEntryKind.TRANSFER) {
            Spacer(Modifier.height(8.dp))
            DarkAccountPickerRow(
                title = "账户",
                accounts = options.accounts,
                selectedId = sourceAccountId,
                onSelect = {
                    sourceAccountId = it
                    accountEdited = true
                    message = null
                },
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "日期 · ${options.todayText}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(4.dp))
        DarkAmountDisplay(
            expression = draft.displayExpression,
            amountText = amountText,
            isInvalid = preview is DarkEntryAmountPreview.Invalid,
            message = visibleMessage,
        )
        Spacer(Modifier.height(6.dp))
        DarkNoteField(
            note = note,
            onNoteChange = {
                note = capDarkEntryNote(it)
                message = null
            },
        )
        Spacer(Modifier.height(8.dp))
        DarkEntryKeypad(
            onKey = onKey,
            onClear = {
                expression = ""
                message = null
            },
            onSubmit = onSubmit,
            submitting = controller.submitting,
            submitEnabled = submitEnabled,
        )
        Spacer(Modifier.height(6.dp))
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
        DarkEntryKind.TRANSFER -> emptyList()
    }

@Composable
private fun DarkEntrySegmented(
    selected: DarkEntryKind,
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
        DarkEntryKind.entries.forEach { entry ->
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
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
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
                    text = "${note.length}/$DARK_ENTRY_NOTE_MAX_LENGTH",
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
