package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkPreviewSelectionBadge(
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (selected) "已选" else "未选",
            color = if (selected) colors.accentText else colors.muted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

internal fun darkPreviewItemMetaLine(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
): String {
    val parts = mutableListOf<String>()
    if (item.needsCategory) {
        val pool = if (item.usesIncomeCategory) incomeCategories else expenseCategories
        val categoryLabel = decision.categoryId?.let { id -> pool.firstOrNull { it.categoryId == id }?.label }
        parts += categoryLabel ?: "未选分类"
    }

    fun accountLabel(accountId: AccountId?): String? = accountId?.let { id -> accounts.firstOrNull { it.accountId == id }?.label }
    val showsTransferLegs =
        DarkImportAccountSlot.FROM in item.accountSlots || DarkImportAccountSlot.TO in item.accountSlots
    if (showsTransferLegs) {
        val fromLabel = accountLabel(decision.fromAccountId) ?: "未选转出"
        val toLabel = accountLabel(decision.toAccountId) ?: "未选转入"
        parts += "$fromLabel → $toLabel"
    } else if (item.accountSlots.isNotEmpty()) {
        val labels =
            item.accountSlots.map { slot ->
                accountLabel(decision.accountIdFor(slot)) ?: "未选${slot.label}"
            }
        parts += labels.joinToString(" / ")
    }
    parts += item.timeText
    return parts.joinToString(" · ")
}

@Composable
internal fun DarkPreviewChipRow(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String?,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 11.sp,
        )
        if (options.isEmpty()) {
            Text(
                text = "暂无可选项",
                color = colors.faint,
                fontSize = 12.sp,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                options.forEach { (key, label) ->
                    DarkChip(
                        text = label,
                        selected = key == selectedKey,
                        enabled = enabled,
                        onClick = { onSelect(key) },
                    )
                }
            }
        }
    }
}
