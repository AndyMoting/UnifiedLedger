package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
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
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkImportPreviewHeader(
    controller: DarkMineController,
    visibleCount: Int,
    selectedVisibleCount: Int,
    hiddenHint: String?,
    showFilterAndBatchControls: Boolean,
    selectable: List<DarkImportCandidateItem>,
    accountAssignExpanded: Boolean,
    onToggleAccountAssignExpanded: () -> Unit,
    onCollapseAccountAssign: () -> Unit,
    onBack: () -> Unit,
    onToggleFilterUnbooked: () -> Unit,
    onToggleFilterUnlinked: () -> Unit,
    onToggleFilterOnlyExpenseAndIncome: () -> Unit,
    onToggleFilterUnselected: () -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onBatchAssignAccount: (AccountId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "确认导入",
                color = colors.ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "当前显示 $visibleCount 笔，已选 $selectedVisibleCount 笔",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (hiddenHint != null) {
                Text(
                    text = hiddenHint,
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showFilterAndBatchControls) {
            DarkChip(
                text = "未入账",
                selected = controller.filterUnbooked,
                enabled = !controller.batchRunning,
                onClick = onToggleFilterUnbooked,
            )
        }
        if (showFilterAndBatchControls) {
            DarkChip(
                text = "未选",
                selected = controller.filterUnselected,
                enabled = !controller.batchRunning,
                onClick = onToggleFilterUnselected,
            )
        }
        if (showFilterAndBatchControls) {
            DarkChip(
                text = "未关联账户",
                selected = controller.filterUnlinkedAccounts,
                enabled = !controller.batchRunning,
                onClick = onToggleFilterUnlinked,
            )
        }
        if (showFilterAndBatchControls) {
            DarkChip(
                text = "仅导入支出和收入",
                selected = controller.filterOnlyExpenseAndIncome,
                enabled = !controller.batchRunning,
                onClick = onToggleFilterOnlyExpenseAndIncome,
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (showFilterAndBatchControls) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showFilterAndBatchControls) {
            val allSelected = selectable.isNotEmpty() && selectable.all { it.candidateId in controller.selectedCandidateIds }
            Text(
                text = if (allSelected) "取消全选" else "全选",
                color = if (selectable.isEmpty()) colors.faint else colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = selectable.isNotEmpty() && !controller.batchRunning, role = Role.Button) {
                            onSelectAll(!allSelected)
                        }.padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Text(
                text = if (accountAssignExpanded) "收起指定账户" else "批量指定账户",
                color = if (controller.accounts.any { it.active } && !controller.batchRunning) colors.accentText else colors.faint,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = controller.accounts.any { it.active } && !controller.batchRunning, role = Role.Button) {
                            onToggleAccountAssignExpanded()
                        }.padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
        }
        if (controller.previewLoading) {
            Text(text = "正在读取待确认明细…", color = colors.muted, fontSize = 12.sp)
        }
    }
    if (showFilterAndBatchControls && accountAssignExpanded) {
        val assignableAccounts =
            controller.accounts.filter {
                it.active && (it.kind == AccountKind.ASSET || it.kind == AccountKind.LIABILITY)
            }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (assignableAccounts.isEmpty()) {
                Text(text = "暂无可指定账户", color = colors.muted, fontSize = 12.sp)
            } else {
                assignableAccounts.forEach { account ->
                    DarkChip(
                        text = account.label,
                        selected = false,
                        enabled = !controller.batchRunning,
                        onClick = {
                            onBatchAssignAccount(account.accountId)
                            onCollapseAccountAssign()
                        },
                    )
                }
            }
        }
    }
    if (controller.previewLoading) {
        LinearProgressIndicator(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
            color = colors.accent,
            trackColor = colors.surface3,
        )
    }
}
