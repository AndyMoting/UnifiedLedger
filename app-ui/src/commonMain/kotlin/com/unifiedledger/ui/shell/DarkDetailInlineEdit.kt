package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.tabularNumbers

/**
 * Masks the inline amount draft whenever masking is on and the field is not focused, so an
 * unfocused amount stays masked and blur or cancel re-masks immediately while focused editing stays
 * clear. Accessibility labels around the editor never carry the amount text itself.
 */
internal fun darkDetailInlineAmountDisplay(
    draft: String,
    masked: Boolean,
    focused: Boolean,
): String = if (masked && !focused) maskAmountText(draft) else draft

/** Subtle "tap to edit" label and chevron shared by editable detail rows and cards. */
@Composable
internal fun DarkDetailInlineAffordance(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.faint,
            fontSize = 11.sp,
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = DarkShellIcons.ChevronRight,
            contentDescription = null,
            tint = colors.faint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun DarkDetailInlineIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    Box(
        modifier =
            Modifier
                .size(40.dp)
                .clip(shape)
                .background(if (enabled) colors.surface2 else colors.surface3)
                .border(1.dp, if (enabled) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.accentText else colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Inline exact-decimal amount editor with tabular numerals. Never auto-commits on blur: only the
 * explicit save icon (or IME Done when valid) submits the draft; cancel restores the masked display.
 */
@Composable
internal fun DarkDetailInlineAmountEditor(
    draft: String,
    masked: Boolean,
    busy: Boolean,
    saveEnabled: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val display = darkDetailInlineAmountDisplay(draft = draft, masked = masked, focused = focused)
    val maskedWhileUnfocused = masked && !focused
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = display,
            onValueChange = { if (!maskedWhileUnfocused && !busy) onDraftChange(it) },
            enabled = !busy,
            singleLine = true,
            textStyle =
                DarkLedgerTheme.textStyles.titleLarge
                    .tabularNumbers()
                    .copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (saveEnabled && !busy) onSave() }),
            modifier =
                Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(if (busy) colors.surface3 else colors.surface2)
                    .border(1.dp, colors.line2, shape),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = "请输入金额",
                            color = colors.faint,
                            style = DarkLedgerTheme.textStyles.bodySmall,
                        )
                    }
                    innerTextField()
                }
            },
        )
        DarkDetailInlineIconButton(
            icon = DarkShellIcons.Close,
            contentDescription = "取消修改金额",
            enabled = !busy,
            onClick = onCancel,
        )
        DarkDetailInlineIconButton(
            icon = DarkShellIcons.Check,
            contentDescription = "保存金额",
            enabled = saveEnabled && !busy,
            onClick = onSave,
        )
    }
}

/**
 * Inline note editor: IME Done confirms the draft when valid and the save/cancel icons stay
 * explicit; focus loss never auto-commits.
 */
@Composable
internal fun DarkDetailInlineNoteEditor(
    draft: String,
    busy: Boolean,
    saveEnabled: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicTextField(
                value = draft,
                onValueChange = { if (!busy) onDraftChange(it) },
                enabled = !busy,
                singleLine = true,
                textStyle = TextStyle(color = colors.ink, fontSize = 13.sp),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (saveEnabled && !busy) onSave() }),
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .heightIn(min = 44.dp)
                        .clip(shape)
                        .background(if (busy) colors.surface3 else colors.surface2)
                        .border(1.dp, colors.line2, shape),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (draft.isEmpty()) {
                            Text(
                                text = "输入备注（选填，最多 $ENTRY_NOTE_MAX_CODE_POINTS 字）",
                                color = colors.faint,
                                fontSize = 13.sp,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            DarkDetailInlineIconButton(
                icon = DarkShellIcons.Close,
                contentDescription = "取消修改备注",
                enabled = !busy,
                onClick = onCancel,
            )
            DarkDetailInlineIconButton(
                icon = DarkShellIcons.Check,
                contentDescription = "保存备注",
                enabled = saveEnabled && !busy,
                onClick = onSave,
            )
        }
        Text(
            text = "${darkCodePointCount(draft)}/$ENTRY_NOTE_MAX_CODE_POINTS",
            color = colors.faint,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.End),
        )
    }
}

/** Inline correction feedback for rejected, stale-version and unknown-commit outcomes. */
@Composable
internal fun DarkDetailInlineFeedback(
    message: String?,
    stale: Boolean,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    rechecking: Boolean,
    onRecheck: () -> Unit,
    onRefreshDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val fallbackMessage =
        when {
            stale -> DARK_EDIT_STALE_VERSION_MESSAGE
            unknown -> DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
            else -> null
        }
    val displayMessage = message ?: fallbackMessage ?: return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = displayMessage,
            color = if (stale) colors.amber else colors.signalText,
            fontSize = 12.sp,
        )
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
                        onClick = onRecheck,
                    )
                } else {
                    Text(
                        text = DARK_EDIT_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
