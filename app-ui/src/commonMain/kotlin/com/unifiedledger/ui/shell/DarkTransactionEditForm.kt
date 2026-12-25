package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.TRANSACTION_EDIT_CONFIRM_STATEMENT
import com.unifiedledger.ui.TransactionEditOrigin
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkEditSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    origin: TransactionEditOrigin,
    amount: String,
    onAmountChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    categoryId: CategoryId?,
    onSelectCategory: (CategoryId) -> Unit,
    categoryOptions: List<Pair<CategoryId, String>>,
    fundingAccountId: AccountId?,
    onSelectFundingAccount: (AccountId) -> Unit,
    accountOptions: List<Pair<AccountId, String>>,
    submitting: Boolean,
    rechecking: Boolean,
    message: String?,
    stale: Boolean,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    blockedByVoid: Boolean,
    confirmEdit: () -> Unit,
    recheckEdit: () -> Unit,
    onRefreshDetail: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "更正记录",
                color = colors.accentText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        if (expanded) {
            Text(
                text = "金额" + (origin.currency?.let { "（${it.code}）" } ?: ""),
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkEditSingleLineField(
                value = amount,
                onValueChange = onAmountChange,
                placeholder = "请输入金额",
            )
            Text(
                text = "分类",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (categoryOptions.isEmpty()) {
                Text(text = "暂无可选分类", color = colors.faint, fontSize = 12.sp)
            } else {
                DarkEditChipRow(
                    options = categoryOptions,
                    selected = categoryId,
                    onSelect = onSelectCategory,
                )
            }
            Text(
                text = "资金账户",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (accountOptions.isEmpty()) {
                Text(text = "暂无可选账户", color = colors.faint, fontSize = 12.sp)
            } else {
                DarkEditChipRow(
                    options = accountOptions,
                    selected = fundingAccountId,
                    onSelect = onSelectFundingAccount,
                )
            }
            Text(
                text = "备注",
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkEditNoteField(note = note, onNoteChange = onNoteChange)
            Text(
                text = TRANSACTION_EDIT_CONFIRM_STATEMENT,
                color = colors.muted,
                fontSize = 12.sp,
            )
            val displayMessage =
                message
                    ?: when {
                        stale -> DARK_EDIT_STALE_VERSION_MESSAGE
                        unknown -> DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
                        else -> null
                    }
            if (displayMessage != null) {
                Text(
                    text = displayMessage,
                    color = if (stale) colors.amber else colors.signalText,
                    fontSize = 12.sp,
                )
            }
            when {
                stale -> {
                    DarkDetailActionButton(
                        text = "刷新详情",
                        enabled = true,
                        primary = false,
                        onClick = onRefreshDetail,
                    )
                }
                unknown -> {
                    if (unknownRecheckable) {
                        DarkDetailActionButton(
                            text = if (rechecking) "核对中…" else "核对结果",
                            enabled = !rechecking,
                            primary = false,
                            onClick = recheckEdit,
                        )
                    } else {
                        Text(
                            text = DARK_EDIT_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                else -> {
                    val canConfirm =
                        !submitting &&
                            !blockedByVoid &&
                            amount.isNotBlank() &&
                            categoryId != null &&
                            fundingAccountId != null
                    DarkDetailActionButton(
                        text = if (submitting) "提交中…" else "确认更正",
                        enabled = canConfirm,
                        primary = true,
                        onClick = confirmEdit,
                    )
                }
            }
        }
    }
}

@Composable
internal fun <T> DarkEditChipRow(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (id, label) ->
            val isSelected = id == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier =
                    Modifier
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(id) },
                        ).padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) colors.accentText else colors.ink2,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
internal fun DarkEditSingleLineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    var focused by remember { mutableStateOf(false) }
    val hideAmount = LocalAmountMask.current && !focused
    BasicTextField(
        value = if (hideAmount) maskAmountText(value) else value,
        onValueChange = { if (!hideAmount) onValueChange(it) },
        singleLine = true,
        textStyle = TextStyle(color = colors.ink, fontSize = 13.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .heightIn(min = 48.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(text = placeholder, color = colors.faint, fontSize = 13.sp)
                }
                innerTextField()
            }
        },
    )
}

@Composable
internal fun DarkEditNoteField(
    note: String,
    onNoteChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    BasicTextField(
        value = note,
        onValueChange = onNoteChange,
        textStyle = TextStyle(color = colors.ink, fontSize = 13.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape),
        decorationBox = { innerTextField ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp)) {
                    if (note.isEmpty()) {
                        Text(
                            text = "备注（选填，最多 $ENTRY_NOTE_MAX_CODE_POINTS 字）",
                            color = colors.faint,
                            fontSize = 13.sp,
                        )
                    }
                    innerTextField()
                }
                Text(
                    text = "${darkCodePointCount(note)}/$ENTRY_NOTE_MAX_CODE_POINTS",
                    color = colors.faint,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        },
    )
}

@Composable
internal fun DarkDetailActionButton(
    text: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    val background =
        when {
            primary && enabled -> colors.accent
            enabled -> colors.surface2
            else -> colors.surface3
        }
    val borderColor =
        when {
            !enabled -> colors.line2
            primary -> colors.accent
            else -> colors.accent
        }
    val textColor =
        when {
            primary && enabled -> colors.accentOn
            enabled -> colors.accentText
            else -> colors.muted
        }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(background)
                .border(1.dp, borderColor, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
