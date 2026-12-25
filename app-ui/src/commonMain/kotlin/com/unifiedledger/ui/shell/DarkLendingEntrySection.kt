package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkLendingCounterpartySection(
    options: DarkEntryOptions,
    selectedId: String?,
    onSelect: (String) -> Unit,
    newExpanded: Boolean,
    newName: String,
    onToggleNew: () -> Unit,
    onChangeNewName: (String) -> Unit,
    onCreateNew: () -> Unit,
    creating: Boolean,
    enabled: Boolean = true,
    message: String?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val canInteract = enabled && !creating
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "往来对象",
            color = colors.muted,
            fontSize = 12.sp,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(options.counterparties, key = { it.counterpartyId.value }) { counterparty ->
                DarkEntryChip(
                    text = counterparty.label,
                    selected = counterparty.counterpartyId.value == selectedId,
                    onClick = { onSelect(counterparty.counterpartyId.value) },
                    enabled = canInteract,
                )
            }
            item(key = "new-counterparty") {
                DarkEntryChip(
                    text = "+ 新建往来对象",
                    selected = newExpanded,
                    onClick = onToggleNew,
                    enabled = canInteract,
                )
            }
        }
        if (options.counterparties.isEmpty() && !newExpanded) {
            Text(
                text = "还没有往来对象，可新建一个",
                color = colors.faint,
                fontSize = 12.sp,
            )
        }
        if (newExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DarkInlineTextField(
                    value = newName,
                    placeholder = "往来对象名称",
                    enabled = canInteract,
                    onValueChange = onChangeNewName,
                    modifier = Modifier.weight(1f),
                )
                DarkEntryActionText(
                    text = if (creating) "创建中…" else "创建",
                    enabled = canInteract && newName.isNotBlank(),
                    onClick = onCreateNew,
                )
            }
        }
        message?.let {
            Text(
                text = it,
                color = if (it.startsWith("已新建")) colors.ink2 else colors.signal,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
internal fun DarkInterestInput(
    value: String,
    error: String?,
    onValueChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        DarkInlineTextField(
            value = value,
            placeholder = "利息（选填，默认 0）",
            enabled = true,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
    }
}
