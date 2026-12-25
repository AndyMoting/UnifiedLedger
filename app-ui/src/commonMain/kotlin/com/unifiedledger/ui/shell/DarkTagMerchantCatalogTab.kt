package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@Composable
internal fun DarkManagerCatalogTab(
    items: List<DarkTagMerchantItem>,
    kind: CatalogItemKind,
    controller: DarkTagMerchantManagerController,
    scope: CoroutineScope,
    onCatalogChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    var nameInput by rememberSaveable(kind) { mutableStateOf("") }
    var renamingId by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable(kind) { mutableStateOf("") }
    var confirmDeleteId by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    val liveItems = items.filter { !it.tombstoned }
    val tombstonedItems = items.filter { it.tombstoned }
    val createLabel = if (kind == CatalogItemKind.TAG) "新建标签" else "新建商家"
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DarkManagerTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                placeholder = if (kind == CatalogItemKind.TAG) "标签名称" else "商家名称",
                enabled = !controller.busy,
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(112.dp)) {
                DarkPrimaryButton(
                    text = createLabel,
                    enabled = !controller.busy && nameInput.isNotBlank(),
                    onClick = {
                        val name = nameInput
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            val result =
                                if (kind == CatalogItemKind.TAG) {
                                    controller.createTag(name)
                                } else {
                                    controller.createMerchant(name)
                                }
                            if (result == DarkTagMerchantCommandOutcome.Accepted) {
                                nameInput = ""
                                onCatalogChanged()
                            }
                        }
                    },
                )
            }
        }
        if (liveItems.isEmpty() && tombstonedItems.isEmpty()) {
            Text(
                text = if (kind == CatalogItemKind.TAG) "还没有标签，先新建一个吧。" else "还没有商家，先新建一个吧。",
                color = colors.muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        liveItems.forEach { item ->
            DarkManagerCatalogItemRow(
                item = item,
                renaming = renamingId == item.id,
                renameText = renameText,
                onRenameTextChange = { renameText = it },
                onStartRename = {
                    renamingId = item.id
                    renameText = item.name
                    confirmDeleteId = null
                    controller.clearFeedback()
                },
                onCancelRename = { renamingId = null },
                onSubmitRename = {
                    val name = renameText
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        val result = controller.renameItem(item, name)
                        if (result == DarkTagMerchantCommandOutcome.Accepted) {
                            renamingId = null
                            onCatalogChanged()
                        }
                    }
                },
                busy = controller.busy,
                confirmingDelete = confirmDeleteId == item.id,
                onRequestDelete = {
                    confirmDeleteId = item.id
                    controller.clearFeedback()
                },
                onCancelDelete = { confirmDeleteId = null },
                onConfirmDelete = {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        val result = controller.deleteItem(item)
                        if (result == DarkTagMerchantCommandOutcome.Accepted) {
                            confirmDeleteId = null
                            onCatalogChanged()
                        }
                    }
                },
                onToggleActive = {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        val result = controller.setItemActive(item, !item.active)
                        if (result == DarkTagMerchantCommandOutcome.Accepted) onCatalogChanged()
                    }
                },
            )
        }
        if (tombstonedItems.isNotEmpty()) {
            Text(
                text = "已删除（仅查看）",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 8.dp),
            )
            tombstonedItems.forEach { item ->
                DarkManagerCard {
                    Text(
                        text = "${item.name}（已删除）",
                        color = colors.faint,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DarkManagerCatalogItemRow(
    item: DarkTagMerchantItem,
    renaming: Boolean,
    renameText: String,
    onRenameTextChange: (String) -> Unit,
    onStartRename: () -> Unit,
    onCancelRename: () -> Unit,
    onSubmitRename: () -> Unit,
    busy: Boolean,
    confirmingDelete: Boolean,
    onRequestDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onToggleActive: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkManagerCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.name,
                color = if (item.active) colors.ink else colors.muted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!item.active) {
                Text(
                    text = "已停用",
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
        }
        if (renaming) {
            DarkManagerTextField(
                value = renameText,
                onValueChange = onRenameTextChange,
                placeholder = "新名称",
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    DarkSecondaryButton(
                        text = "取消",
                        enabled = !busy,
                        onClick = onCancelRename,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    DarkPrimaryButton(
                        text = if (busy) "正在保存…" else "保存名称",
                        enabled = !busy && renameText.isNotBlank(),
                        onClick = onSubmitRename,
                    )
                }
            }
        } else if (confirmingDelete) {
            Text(
                text = "确认删除「${item.name}」？删除后不可再选。",
                color = colors.ink2,
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    DarkSecondaryButton(
                        text = "取消",
                        enabled = !busy,
                        onClick = onCancelDelete,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    DarkManagerDestructiveButton(
                        text = if (busy) "正在处理…" else "确认删除",
                        enabled = !busy,
                        onClick = onConfirmDelete,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DarkManagerActionText(text = "改名", enabled = !busy, onClick = onStartRename)
                DarkManagerActionText(
                    text = if (item.active) "停用" else "启用",
                    enabled = !busy,
                    onClick = onToggleActive,
                )
                if (darkManagerSupportsDelete(item.kind)) {
                    DarkManagerActionText(
                        text = "删除",
                        enabled = !busy,
                        destructive = true,
                        onClick = onRequestDelete,
                    )
                }
            }
        }
    }
}
