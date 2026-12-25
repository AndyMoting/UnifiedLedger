package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow

@Composable
internal fun DarkLendingEntryCard(onClick: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    MochiListCard(modifier = Modifier.fillMaxWidth()) {
        MochiListRow(
            title = DARK_LENDING_POSITIONS_TITLE,
            subtitle = "查看往来对象余额、借出与收回记录",
            leading = {
                Icon(
                    imageVector = DarkShellIcons.Landmark,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(20.dp),
                )
            },
            chevron = true,
            onClick = onClick,
        )
    }
}
