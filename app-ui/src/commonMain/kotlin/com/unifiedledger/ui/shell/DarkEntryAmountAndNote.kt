package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiTextField

internal const val DARK_ENTRY_NOTE_MAX_LENGTH = 40

internal fun capDarkEntryNote(text: String): String = darkLimitCodePoints(text, DARK_ENTRY_NOTE_MAX_LENGTH)

@Composable
internal fun DarkAmountDisplay(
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
                DarkLedgerTheme.textStyles.displaySmall.copy(
                    color = if (isInvalid) colors.muted else colors.ink,
                    fontSize = 34.sp,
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
internal fun DarkNoteField(
    note: String,
    onNoteChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    MochiTextField(
        value = note,
        onValueChange = onNoteChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = "备注（选填，最多 40 字）",
        singleLine = true,
        clearButton = true,
        maxLength = DARK_ENTRY_NOTE_MAX_LENGTH,
    )
}
