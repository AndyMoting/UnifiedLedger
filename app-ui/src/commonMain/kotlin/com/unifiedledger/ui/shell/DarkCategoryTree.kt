package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkCategoryGroupCard(
    node: DarkCategoryGroupNode,
    busy: Boolean,
    onAppendChild: () -> Unit,
    onRename: (CategoryTreeView) -> Unit,
    onToggleActive: (CategoryTreeView) -> Unit,
    onDelete: (CategoryTreeView) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val group = node.group
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (group.active) group.name else "${group.name}（已停用）",
                color = if (group.active) colors.ink else colors.muted,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${node.children.size} 个子分类",
                color = colors.faint,
                fontSize = 11.sp,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DarkCategoryInlineAction(
                text = "＋子分类",
                enabled = !busy && group.active,
                destructive = false,
                onClick = onAppendChild,
            )
            DarkCategoryInlineAction(
                text = "重命名",
                enabled = !busy,
                destructive = false,
                onClick = { onRename(group) },
            )
            DarkCategoryInlineAction(
                text = if (group.active) "停用" else "启用分组",
                enabled = !busy,
                destructive = false,
                onClick = { onToggleActive(group) },
            )
            DarkCategoryInlineAction(
                text = "删除",
                enabled = !busy,
                destructive = true,
                onClick = { onDelete(group) },
            )
        }
        if (node.children.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                node.children.forEach { child ->
                    DarkCategoryChildRow(
                        child = child,
                        busy = busy,
                        onRename = { onRename(child) },
                        onToggleActive = { onToggleActive(child) },
                        onDelete = { onDelete(child) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkCategoryChildRow(
    child: CategoryTreeView,
    busy: Boolean,
    onRename: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = if (child.active) child.name else "${child.name}（已停用）",
            color = if (child.active) colors.ink else colors.muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DarkCategoryInlineAction(
                text = "重命名",
                enabled = !busy,
                destructive = false,
                onClick = onRename,
            )
            DarkCategoryInlineAction(
                text = if (child.active) "停用" else "启用",
                enabled = !busy,
                destructive = false,
                onClick = onToggleActive,
            )
            DarkCategoryInlineAction(
                text = "删除",
                enabled = !busy,
                destructive = true,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun DarkCategoryInlineAction(
    text: String,
    enabled: Boolean,
    destructive: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val bgColor =
        when {
            !enabled -> colors.surface3
            destructive -> colors.signalSoft
            else -> colors.surface
        }
    val borderColor =
        when {
            !enabled -> colors.line
            destructive -> colors.signal
            else -> colors.line2
        }
    val textColor =
        when {
            !enabled -> colors.muted
            destructive -> colors.signal
            else -> colors.ink2
        }
    Box(
        modifier =
            Modifier
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(bgColor)
                .border(1.dp, borderColor, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
