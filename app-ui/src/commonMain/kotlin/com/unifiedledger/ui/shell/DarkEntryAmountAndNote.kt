package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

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
internal fun DarkNoteField(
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
