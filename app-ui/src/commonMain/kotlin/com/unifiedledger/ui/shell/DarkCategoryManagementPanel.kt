package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch

@Composable
internal fun DarkCategoryManagementPanel(
    controller: DarkCategoryManagementController,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    val dialogOpen = controller.dialog != DarkCategoryDialogState.None

    LaunchedEffect(controller) {
        controller.loadSnapshot()
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkCategoryTopBar(
            canLeave = !controller.isBusy,
            canCreate = controller.available && !controller.isBusy && !dialogOpen,
            showRefresh = controller.available,
            refreshEnabled = controller.available && !controller.isBusy && !controller.loading,
            onBack = onBack,
            onCreateGroup = controller::openCreateGroup,
            onRefresh = { scope.launch { controller.loadSnapshot() } },
        )
        if (!controller.available) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = DARK_CATALOG_UNWIRED_MESSAGE,
                    color = colors.muted,
                    fontSize = 14.sp,
                )
            }
            return
        }
        DarkCategoryKindTabs(
            selectedKind = controller.selectedKind,
            enabled = !controller.isBusy && !dialogOpen,
            onSelect = controller::selectKind,
        )
        controller.notice?.let { banner ->
            DarkCategoryNoticeBanner(
                notice = banner,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        if (controller.snapshot != null && controller.loadError != null) {
            DarkCategoryRefreshErrorCard(
                message = controller.loadError.orEmpty(),
                enabled = !controller.isBusy && !controller.loading,
                onRetry = { scope.launch { controller.loadSnapshot() } },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        if (dialogOpen) {
            DarkCategoryActionCard(
                dialog = controller.dialog,
                busy = controller.isBusy,
                confirmEnabled = controller.dialogConfirmEnabled,
                onUpdateGroupName = controller::updateCreateGroupName,
                onUpdateFirstChildName = controller::updateCreateFirstChildName,
                onUpdateChildName = controller::updateAppendChildName,
                onUpdateRenameText = controller::updateRenameText,
                onConfirm = { controller.submitDialog(scope) },
                onDismiss = controller::dismissDialog,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        when {
            controller.loading && controller.snapshot == null -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "正在读取分类目录…", color = colors.muted, fontSize = 14.sp)
                }
            }
            controller.loadError != null && controller.snapshot == null -> {
                DarkCategoryErrorState(
                    message = controller.loadError.orEmpty(),
                    onRetry = { scope.launch { controller.loadSnapshot() } },
                )
            }
            else -> {
                val groups = controller.groups
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (groups.isEmpty()) {
                        item(key = "category-empty") {
                            DarkMineNotice(
                                text = "当前分类下还没有一级分组，点击右上角「＋新建分组」添加。",
                            )
                        }
                    }
                    items(groups, key = { it.group.categoryId.value }) { node ->
                        DarkCategoryGroupCard(
                            node = node,
                            busy = controller.isBusy || dialogOpen,
                            onAppendChild = { controller.openAppendChild(node.group) },
                            onRename = controller::openRename,
                            onToggleActive = { category -> controller.toggleCategoryActive(scope, category) },
                            onDelete = controller::openDeleteConfirm,
                        )
                    }
                }
            }
        }
    }
}
