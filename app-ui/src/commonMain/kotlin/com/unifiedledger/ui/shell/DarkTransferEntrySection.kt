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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkTransferSection(
    options: DarkEntryOptions,
    sourceAccountId: String?,
    destinationAccountId: String?,
    onSourceSelect: (String) -> Unit,
    onDestinationSelect: (String) -> Unit,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sourceLabel = options.accounts.firstOrNull { it.accountId.value == sourceAccountId }?.label ?: "请选择"
    val destinationLabel = options.accounts.firstOrNull { it.accountId.value == destinationAccountId }?.label ?: "请选择"
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DarkTransferAccountCard(
                title = "转出账户",
                label = sourceLabel,
                modifier = Modifier.weight(1f),
            )
            DarkSwapButton(onClick = onSwap)
            DarkTransferAccountCard(
                title = "转入账户",
                label = destinationLabel,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        DarkAccountPickerRow(
            title = "转出",
            accounts = options.accounts,
            selectedId = sourceAccountId,
            onSelect = onSourceSelect,
        )
        Spacer(Modifier.height(6.dp))
        DarkAccountPickerRow(
            title = "转入",
            accounts = options.accounts,
            selectedId = destinationAccountId,
            onSelect = onDestinationSelect,
        )
    }
}

@Composable
internal fun DarkTransferAccountCard(
    title: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            modifier
                .height(58.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 11.sp,
            maxLines = 1,
        )
        Text(
            text = label,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun DarkSwapButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(SHEET_CONTROL_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Swap,
            contentDescription = "互换转出转入账户",
            tint = colors.accentText,
            modifier = Modifier.size(18.dp),
        )
    }
}
