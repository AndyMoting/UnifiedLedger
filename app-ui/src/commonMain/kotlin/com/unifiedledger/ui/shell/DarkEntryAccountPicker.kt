package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkAccountPickerRow(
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
