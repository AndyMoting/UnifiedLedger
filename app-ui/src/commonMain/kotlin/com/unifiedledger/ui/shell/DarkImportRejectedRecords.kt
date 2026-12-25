package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal fun darkImportRejectedDisclosureLabel(
    rejectedCount: Int,
    expanded: Boolean,
): String = if (expanded) "收起未识别原因（$rejectedCount 条）" else "查看未识别原因（$rejectedCount 条）"

@Composable
internal fun DarkImportRejectedDisclosure(
    lines: List<String>,
    rejectedCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = darkImportRejectedDisclosureLabel(rejectedCount = rejectedCount, expanded = expanded),
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
        )
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { line ->
                    Text(
                        text = line,
                        color = colors.ink2,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
