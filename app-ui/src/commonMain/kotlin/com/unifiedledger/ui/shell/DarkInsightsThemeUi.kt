package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Top theme selector: 总览 / 消费 / 收入 / 资产 / 预算 in their fixed order. */
@Composable
internal fun DarkInsightsThemeSelector(
    selectedTheme: DashboardTheme,
    onSelectTheme: (DashboardTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface2)
                .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DashboardTheme.entries.forEach { theme ->
            val selected = theme == selectedTheme
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.accentSoft else Color.Transparent)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { if (!selected) onSelectTheme(theme) },
                        ).semantics { contentDescription = theme.label },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = theme.label,
                    color = if (selected) colors.accentText else colors.muted,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
            }
        }
    }
}

/** Fixed 编辑看板 entry kept visible even when every layout module is hidden. */
@Composable
internal fun DarkInsightsEditBoardButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val label = "编辑看板"
    Box(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * Edit-dashboard sheet backed by an immutable draft. Reorder, visibility and restore-default
 * only mutate the draft; cancel/back discards it and save hands the edited layout to the caller.
 */
@Composable
internal fun DarkDashboardEditSheet(
    initialLayout: DashboardLayout,
    onDismiss: () -> Unit,
    onSave: (DashboardLayout) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    var draft by remember(initialLayout) { mutableStateOf(DashboardLayoutDraft.of(initialLayout)) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "编辑看板",
                color = colors.ink,
                style = DarkLedgerTheme.textStyles.titleMedium,
            )
            Text(
                text = "调整模块顺序与显隐；隐藏的模块不会读取对应数据。",
                color = colors.muted,
                fontSize = 12.sp,
            )
            draft.current.modules.forEachIndexed { index, preference ->
                val module = DashboardModule.fromKey(preference.key) ?: return@forEachIndexed
                val allHidden = draft.current.visibleModules().isEmpty()
                DarkDashboardModuleRow(
                    module = module,
                    visible = preference.visible,
                    canMoveUp = index > 0,
                    canMoveDown = index < draft.current.modules.lastIndex,
                    onToggle = { visible -> draft = draft.setVisible(module, visible) },
                    onMoveUp = { draft = draft.moveUp(module) },
                    onMoveDown = { draft = draft.moveDown(module) },
                )
                if (allHidden && index == draft.current.modules.lastIndex) {
                    Text(
                        text = "全部模块已隐藏，仍可随时恢复默认。",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
            }
            QuietSurfaceButton(
                text = "恢复默认",
                onClick = { draft = draft.restoreDefaults() },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuietSurfaceButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                QuietPrimaryButton(
                    text = "保存",
                    onClick = { onSave(draft.save()) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DarkDashboardModuleRow(
    module: DashboardModule,
    visible: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = module.title,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        DarkDashboardMoveButton(
            glyph = "↑",
            description = "上移${module.title}",
            enabled = canMoveUp,
            onClick = onMoveUp,
        )
        DarkDashboardMoveButton(
            glyph = "↓",
            description = "下移${module.title}",
            enabled = canMoveDown,
            onClick = onMoveDown,
        )
        QuietSwitch(
            checked = visible,
            onCheckedChange = onToggle,
            modifier = Modifier.semantics { contentDescription = if (visible) "隐藏${module.title}" else "显示${module.title}" },
        )
    }
}

@Composable
private fun DarkDashboardMoveButton(
    glyph: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = description,
                    onClick = onClick,
                ).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            color = if (enabled) colors.ink2 else colors.faint,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
