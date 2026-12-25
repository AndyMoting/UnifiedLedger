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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.VOID_IMPACT_STATEMENT
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection

@Composable
internal fun DarkVoidSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    selectedReason: VoidReasonCode?,
    onSelectReason: (VoidReasonCode) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    submitting: Boolean,
    rechecking: Boolean,
    message: String?,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    blockedByEdit: Boolean,
    confirmVoid: () -> Unit,
    recheckVoid: () -> Unit,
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
                text = "作废此记录",
                color = colors.signal,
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
                text = "作废原因",
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkVoidReasonPicker(
                selected = selectedReason,
                onSelect = onSelectReason,
            )
            DarkVoidNoteField(
                note = note,
                onNoteChange = onNoteChange,
            )
            Text(
                text = VOID_IMPACT_STATEMENT,
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (message != null) {
                Text(
                    text = message,
                    color = colors.signal,
                    fontSize = 12.sp,
                )
            }
            if (unknown) {
                if (unknownRecheckable) {
                    DarkVoidRecheckButton(
                        rechecking = rechecking,
                        onClick = recheckVoid,
                    )
                } else {
                    Text(
                        text = DARK_VOID_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
            } else {
                DarkVoidConfirmButton(
                    enabled =
                        selectedReason != null &&
                            !submitting &&
                            !blockedByEdit &&
                            voidReasonDraftRejection(VoidReasonDraft(selectedReason, note)) == null,
                    submitting = submitting,
                    onClick = confirmVoid,
                )
            }
        }
    }
}

@Composable
private fun DarkVoidReasonPicker(
    selected: VoidReasonCode?,
    onSelect: (VoidReasonCode) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VoidReasonCode.entries.forEach { code ->
            val isSelected = code == selected
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(code) },
                        ).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DarkRadioDot(selected = isSelected)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = voidReasonCodeLabel(code),
                    color = if (isSelected) colors.accentText else colors.ink,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkRadioDot(selected: Boolean) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (selected) colors.accent else colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.line2, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier =
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.accentOn),
            )
        }
    }
}

@Composable
internal fun DarkVoidNoteField(
    note: String,
    onNoteChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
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
                            text = "补充说明（选填，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）",
                            color = colors.faint,
                            fontSize = 13.sp,
                        )
                    }
                    innerTextField()
                }
                Text(
                    text = "${note.length}/$VOID_REASON_NOTE_MAX_LENGTH",
                    color = colors.faint,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        },
    )
}

@Composable
internal fun DarkVoidConfirmButton(
    enabled: Boolean,
    submitting: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(if (enabled) colors.signal else colors.surface3)
                .border(1.dp, if (enabled) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (submitting) "提交中…" else "确认作废",
            color = if (enabled) colors.accentOn else colors.muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun DarkVoidRecheckButton(
    rechecking: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.accent, shape)
                .clickable(enabled = !rechecking, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (rechecking) "核对中…" else "核对结果",
            color = colors.accentText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
