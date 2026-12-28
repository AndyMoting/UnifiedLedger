package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import ui.feice.mochi.basic.MochiTextField

internal const val DARK_ENTRY_NOTE_MAX_LENGTH = ENTRY_NOTE_MAX_CODE_POINTS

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
        placeholder = "备注（选填，最多 $DARK_ENTRY_NOTE_MAX_LENGTH 字）",
        singleLine = true,
        clearButton = true,
        // MochiTextField applies maxLength with UTF-16 String.take(), which can split surrogate
        // pairs. The surrounding onValueChange calls capDarkEntryNote(), which counts code points.
    )
}
