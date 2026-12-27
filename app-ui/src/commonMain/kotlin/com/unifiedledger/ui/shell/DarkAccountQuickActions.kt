package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal const val DARK_ACCOUNT_FLOW_READ_ONLY_NOTICE: String = "账户已停用，历史流水仅可查看"

internal enum class DarkAccountFlowQuickAction(
    val label: String,
    val entryKind: DarkEntryKind,
) {
    ENTRY("记一笔", DarkEntryKind.EXPENSE),
    TRANSFER("转账", DarkEntryKind.TRANSFER),
}

internal data class DarkAccountFlowQuickPrefill(
    val entryKind: DarkEntryKind,
    val accountId: AccountId,
)

/** Active accounts offer both entry and transfer shortcuts; disabled accounts offer none. */
internal fun darkAccountFlowQuickActions(account: DarkAssetAccountItem): List<DarkAccountFlowQuickAction> =
    if (account.active) DarkAccountFlowQuickAction.entries.toList() else emptyList()

/** Builds a prefill payload only for an active account; disabled accounts never pass prefill. */
internal fun darkAccountFlowQuickPrefill(
    account: DarkAssetAccountItem,
    action: DarkAccountFlowQuickAction,
): DarkAccountFlowQuickPrefill? {
    if (!account.active) return null
    if (action !in darkAccountFlowQuickActions(account)) return null
    return DarkAccountFlowQuickPrefill(entryKind = action.entryKind, accountId = account.accountId)
}

@Composable
internal fun DarkAccountFlowQuickActionsRow(
    account: DarkAssetAccountItem,
    onStartQuickEntry: (DarkEntryKind, AccountId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = darkAccountFlowQuickActions(account)
    if (actions.isEmpty()) return
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.forEach { action ->
            val shape = RoundedCornerShape(14.dp)
            val description = "${action.label}，使用 ${account.displayName}"
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(colors.surface2)
                        .border(1.dp, colors.line2, shape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = action.label,
                            onClick = {
                                val prefill = darkAccountFlowQuickPrefill(account, action) ?: return@clickable
                                onStartQuickEntry(prefill.entryKind, prefill.accountId)
                            },
                        ).semantics { contentDescription = description }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = action.label,
                    color = colors.accentText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun DarkAccountFlowReadOnlyNotice(modifier: Modifier = Modifier) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = DARK_ACCOUNT_FLOW_READ_ONLY_NOTICE,
        color = colors.muted,
        fontSize = 12.sp,
        modifier = modifier.fillMaxWidth(),
    )
}
