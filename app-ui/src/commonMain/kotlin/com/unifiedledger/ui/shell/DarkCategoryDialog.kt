package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkCategoryActionCard(
    dialog: DarkCategoryDialogState,
    busy: Boolean,
    confirmEnabled: Boolean,
    onUpdateGroupName: (String) -> Unit,
    onUpdateFirstChildName: (String) -> Unit,
    onUpdateChildName: (String) -> Unit,
    onUpdateRenameText: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val isDelete = dialog is DarkCategoryDialogState.ConfirmDelete
    val toggleDialog = dialog as? DarkCategoryDialogState.ConfirmToggleActive
    val destructiveAction = isDelete || (toggleDialog != null && !toggleDialog.targetActive)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, if (destructiveAction) colors.signal else colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (dialog) {
            is DarkCategoryDialogState.CreateGroup -> {
                val kindText = if (dialog.kind == CategoryKind.EXPENSE) "支出" else "收入"
                Text(
                    text = "新建${kindText}一级分组",
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "新建一级分组时必须同时填写首个二级子分类。",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                DarkCategoryTextField(
                    label = "一级分组名称",
                    placeholder = "例如：交通",
                    value = dialog.groupName,
                    enabled = !busy,
                    onValueChange = onUpdateGroupName,
                )
                DarkCategoryTextField(
                    label = "首个子分类名称",
                    placeholder = "例如：地铁",
                    value = dialog.firstChildName,
                    enabled = !busy,
                    onValueChange = onUpdateFirstChildName,
                )
            }
            is DarkCategoryDialogState.AppendChild -> {
                Text(
                    text = "新增子分类 · ${dialog.parentName}",
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                DarkCategoryTextField(
                    label = "子分类名称",
                    placeholder = "输入新的子分类名称",
                    value = dialog.childName,
                    enabled = !busy,
                    onValueChange = onUpdateChildName,
                )
            }
            is DarkCategoryDialogState.Rename -> {
                Text(
                    text = "重命名分类",
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                DarkCategoryTextField(
                    label = "新名称",
                    placeholder = dialog.currentName,
                    value = dialog.nameText,
                    enabled = !busy,
                    onValueChange = onUpdateRenameText,
                )
            }
            is DarkCategoryDialogState.ConfirmDelete -> {
                val targetKind = if (dialog.isGroup) "一级分组" else "子分类"
                Text(
                    text = "确认删除$targetKind",
                    color = colors.signal,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "确定删掉「${dialog.categoryName}」吗？如果已经记过账就删不了，可以改用停用。",
                    color = colors.ink2,
                    fontSize = 13.sp,
                )
            }
            is DarkCategoryDialogState.ConfirmToggleActive -> {
                val targetKind = if (dialog.isGroup) "一级分组" else "子分类"
                val actionText = if (dialog.targetActive) "启用" else "停用"
                Text(
                    text = "确认${actionText}$targetKind",
                    color = if (dialog.targetActive) colors.ink else colors.signal,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text =
                        when {
                            dialog.isGroup && !dialog.targetActive ->
                                "确定要停用「${dialog.categoryName}」吗？其下所有子分类也会一并停用，记账时将不再可选。"
                            dialog.isGroup && dialog.targetActive ->
                                "确定要启用「${dialog.categoryName}」吗？其下所有子分类也会一并恢复启用。"
                            !dialog.isGroup && !dialog.targetActive ->
                                "确定要停用「${dialog.categoryName}」吗？停用后记账时将不再可选。"
                            else ->
                                "确定要启用「${dialog.categoryName}」吗？"
                        },
                    color = colors.ink2,
                    fontSize = 13.sp,
                )
            }
            DarkCategoryDialogState.None -> return
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                DarkSecondaryButton(
                    text = "取消",
                    enabled = !busy,
                    onClick = onDismiss,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                when {
                    isDelete -> {
                        DarkCategoryDestructiveButton(
                            text = if (busy) "正在删除…" else "确认删除",
                            enabled = confirmEnabled,
                            onClick = onConfirm,
                        )
                    }
                    toggleDialog != null && toggleDialog.targetActive -> {
                        DarkPrimaryButton(
                            text = if (busy) "正在处理…" else "确认启用",
                            enabled = confirmEnabled,
                            onClick = onConfirm,
                        )
                    }
                    toggleDialog != null -> {
                        DarkCategoryDestructiveButton(
                            text = if (busy) "正在处理…" else "确认停用",
                            enabled = confirmEnabled,
                            onClick = onConfirm,
                        )
                    }
                    else -> {
                        DarkPrimaryButton(
                            text = if (busy) "正在保存…" else "保存",
                            enabled = confirmEnabled,
                            onClick = onConfirm,
                        )
                    }
                }
            }
        }
    }
}
