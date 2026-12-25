package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ui.feice.mochi.basic.MochiTextField

internal const val DARK_ENTRY_NOTE_MAX_LENGTH = 40

internal fun capDarkEntryNote(text: String): String = darkLimitCodePoints(text, DARK_ENTRY_NOTE_MAX_LENGTH)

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
