package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal const val DARK_CATEGORY_TARGET_CHANGED_MESSAGE = "分类状态已变化，请刷新后重试"

data class DarkCategoryGroupNode(
    val group: CategoryTreeView,
    val children: List<CategoryTreeView>,
)

sealed interface DarkCategoryDialogState {
    data object None : DarkCategoryDialogState

    /** C-2: creating a level-1 group always requires at least one level-2 child name. */
    data class CreateGroup(
        val kind: CategoryKind,
        val groupName: String = "",
        val firstChildName: String = "",
    ) : DarkCategoryDialogState

    data class AppendChild(
        val parentId: CategoryId,
        val parentName: String,
        val childName: String = "",
    ) : DarkCategoryDialogState

    data class Rename(
        val categoryId: CategoryId,
        val currentName: String,
        val nameText: String,
    ) : DarkCategoryDialogState

    data class ConfirmDelete(
        val categoryId: CategoryId,
        val categoryName: String,
        val isGroup: Boolean,
    ) : DarkCategoryDialogState

    data class ConfirmToggleActive(
        val categoryId: CategoryId,
        val categoryName: String,
        val targetActive: Boolean,
        val isGroup: Boolean,
    ) : DarkCategoryDialogState
}

internal fun projectDarkCategoryGroups(
    snapshot: CatalogSnapshotView?,
    kind: CategoryKind,
): List<DarkCategoryGroupNode> {
    if (snapshot == null) return emptyList()
    val matching = snapshot.categories.filter { it.kind == kind }
    val groups = matching.filter { it.parentId == null }
    val childrenByParent = matching.filter { it.parentId != null }.groupBy { it.parentId }
    return groups.map { group ->
        DarkCategoryGroupNode(
            group = group,
            children = childrenByParent[group.categoryId].orEmpty(),
        )
    }
}

internal class DarkCategoryManagementController(
    private val gateway: DarkCatalogGateway?,
    private val onCatalogChanged: () -> Unit = {},
) {
    val available: Boolean
        get() = gateway?.available == true

    var selectedKind by mutableStateOf(CategoryKind.EXPENSE)
        private set

    var snapshot by mutableStateOf<CatalogSnapshotView?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    var loadError by mutableStateOf<String?>(null)
        private set

    var submitting by mutableStateOf(false)
        private set

    val isBusy: Boolean
        get() = submitting

    var notice by mutableStateOf<CatalogNotice?>(null)
        private set

    var dialog by mutableStateOf<DarkCategoryDialogState>(DarkCategoryDialogState.None)
        private set

    private var snapshotRequestId = 0L

    val groups: List<DarkCategoryGroupNode>
        get() = projectDarkCategoryGroups(snapshot, selectedKind)

    val dialogConfirmEnabled: Boolean
        get() {
            if (isBusy || !available) return false
            return when (val current = dialog) {
                DarkCategoryDialogState.None -> false
                is DarkCategoryDialogState.CreateGroup ->
                    current.groupName.isNotBlank() && current.firstChildName.isNotBlank()
                is DarkCategoryDialogState.AppendChild -> current.childName.isNotBlank()
                is DarkCategoryDialogState.Rename -> current.nameText.isNotBlank()
                is DarkCategoryDialogState.ConfirmDelete -> true
                is DarkCategoryDialogState.ConfirmToggleActive -> true
            }
        }

    fun selectKind(kind: CategoryKind) {
        if (isBusy) return
        if (dialog != DarkCategoryDialogState.None) return
        if (selectedKind == kind) return
        selectedKind = kind
        notice = null
    }

    fun openCreateGroup() {
        if (isBusy || !available || dialog != DarkCategoryDialogState.None) return
        notice = null
        dialog = DarkCategoryDialogState.CreateGroup(kind = selectedKind)
    }

    fun updateCreateGroupName(text: String) {
        val current = dialog as? DarkCategoryDialogState.CreateGroup ?: return
        dialog = current.copy(groupName = text)
    }

    fun updateCreateFirstChildName(text: String) {
        val current = dialog as? DarkCategoryDialogState.CreateGroup ?: return
        dialog = current.copy(firstChildName = text)
    }

    fun openAppendChild(parent: CategoryTreeView) {
        if (isBusy || !available || dialog != DarkCategoryDialogState.None) return
        if (parent.kind != selectedKind || parent.parentId != null) return
        notice = null
        dialog =
            DarkCategoryDialogState.AppendChild(
                parentId = parent.categoryId,
                parentName = parent.name,
            )
    }

    fun updateAppendChildName(text: String) {
        val current = dialog as? DarkCategoryDialogState.AppendChild ?: return
        dialog = current.copy(childName = text)
    }

    fun openRename(category: CategoryTreeView) {
        if (isBusy || !available || dialog != DarkCategoryDialogState.None) return
        if (category.kind != selectedKind) return
        notice = null
        dialog =
            DarkCategoryDialogState.Rename(
                categoryId = category.categoryId,
                currentName = category.name,
                nameText = category.name,
            )
    }

    fun updateRenameText(text: String) {
        val current = dialog as? DarkCategoryDialogState.Rename ?: return
        dialog = current.copy(nameText = text)
    }

    fun openDeleteConfirm(category: CategoryTreeView) {
        if (isBusy || !available || dialog != DarkCategoryDialogState.None) return
        if (category.kind != selectedKind) return
        notice = null
        dialog =
            DarkCategoryDialogState.ConfirmDelete(
                categoryId = category.categoryId,
                categoryName = category.name,
                isGroup = category.parentId == null,
            )
    }

    fun dismissDialog() {
        if (isBusy) return
        dialog = DarkCategoryDialogState.None
    }

    fun goBack(): Boolean {
        if (isBusy) return true
        if (dialog != DarkCategoryDialogState.None) {
            dialog = DarkCategoryDialogState.None
            return true
        }
        return false
    }

    suspend fun loadSnapshot() {
        val requestId = ++snapshotRequestId
        val active = gateway
        if (active == null || !active.available) {
            if (requestId == snapshotRequestId) {
                loading = false
                snapshot = null
                loadError = DARK_CATALOG_UNWIRED_MESSAGE
            }
            return
        }
        loading = true
        loadError = null
        val result =
            try {
                active.loadCatalogSnapshot()
            } catch (cancelled: CancellationException) {
                if (requestId == snapshotRequestId) loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_READ_FAILED_MESSAGE)
            }
        if (requestId != snapshotRequestId) return
        loading = false
        when (result) {
            is DarkCatalogSnapshotResult.Loaded -> {
                snapshot = result.snapshot
                loadError = null
            }
            is DarkCatalogSnapshotResult.Unavailable -> {
                loadError = result.message
            }
        }
    }

    fun submitDialog(scope: CoroutineScope): Job? {
        val active = gateway ?: return null
        if (!dialogConfirmEnabled) return null
        val current = dialog
        val validationError = validateDialogTarget(current)
        if (validationError != null) {
            dialog = DarkCategoryDialogState.None
            notice = CatalogNotice(validationError, error = true)
            return null
        }
        submitting = true
        notice = null
        return scope.launch {
            try {
                val result =
                    try {
                        executeDialogCommand(active, current)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
                    }
                handleCommandOutcome(result, closeDialogOnSuccess = true)
            } finally {
                submitting = false
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun toggleCategoryActive(
        scope: CoroutineScope,
        category: CategoryTreeView,
    ): Job? {
        requestToggleActive(category)
        return null
    }

    fun requestToggleActive(category: CategoryTreeView) {
        if (isBusy || !available || dialog != DarkCategoryDialogState.None) return
        if (category.kind != selectedKind) return
        notice = null
        dialog =
            DarkCategoryDialogState.ConfirmToggleActive(
                categoryId = category.categoryId,
                categoryName = category.name,
                targetActive = !category.active,
                isGroup = category.parentId == null,
            )
    }

    fun confirmToggleActive(scope: CoroutineScope): Job? {
        if (dialog !is DarkCategoryDialogState.ConfirmToggleActive) return null
        return submitDialog(scope)
    }

    fun cancelToggleActive() {
        if (!isBusy && dialog is DarkCategoryDialogState.ConfirmToggleActive) {
            dialog = DarkCategoryDialogState.None
        }
    }

    private suspend fun executeDialogCommand(
        active: DarkCatalogGateway,
        current: DarkCategoryDialogState,
    ): DarkCatalogCommandResult =
        when (current) {
            is DarkCategoryDialogState.CreateGroup ->
                active.createCategoryGroup(
                    kind = current.kind,
                    groupName = current.groupName,
                    firstChildName = current.firstChildName,
                )
            is DarkCategoryDialogState.AppendChild ->
                active.appendCategoryChild(
                    parentId = current.parentId,
                    name = current.childName,
                )
            is DarkCategoryDialogState.Rename ->
                active.renameCategory(
                    categoryId = current.categoryId,
                    newName = current.nameText,
                )
            is DarkCategoryDialogState.ConfirmDelete ->
                active.deleteCategory(current.categoryId)
            is DarkCategoryDialogState.ConfirmToggleActive ->
                if (current.isGroup && current.targetActive) {
                    active.enableCategoryGroup(current.categoryId)
                } else {
                    active.setCategoryActive(current.categoryId, current.targetActive)
                }
            DarkCategoryDialogState.None ->
                DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
        }

    private fun validateDialogTarget(current: DarkCategoryDialogState): String? =
        when (current) {
            DarkCategoryDialogState.None -> DARK_CATALOG_COMMAND_FAILED_MESSAGE
            is DarkCategoryDialogState.CreateGroup ->
                if (current.kind == selectedKind) null else DARK_CATEGORY_TARGET_CHANGED_MESSAGE
            is DarkCategoryDialogState.AppendChild -> {
                val parent = snapshotCategory(current.parentId)
                if (parent == null || parent.kind != selectedKind || parent.parentId != null) {
                    DARK_CATEGORY_TARGET_CHANGED_MESSAGE
                } else {
                    null
                }
            }
            is DarkCategoryDialogState.Rename -> {
                val target = snapshotCategory(current.categoryId)
                if (target == null || target.kind != selectedKind) {
                    DARK_CATEGORY_TARGET_CHANGED_MESSAGE
                } else {
                    null
                }
            }
            is DarkCategoryDialogState.ConfirmDelete -> {
                val target = snapshotCategory(current.categoryId)
                if (
                    target == null ||
                    target.kind != selectedKind ||
                    (target.parentId == null) != current.isGroup
                ) {
                    DARK_CATEGORY_TARGET_CHANGED_MESSAGE
                } else {
                    null
                }
            }
            is DarkCategoryDialogState.ConfirmToggleActive -> {
                val target = snapshotCategory(current.categoryId)
                if (
                    target == null ||
                    target.kind != selectedKind ||
                    (target.parentId == null) != current.isGroup ||
                    target.active == current.targetActive
                ) {
                    DARK_CATEGORY_TARGET_CHANGED_MESSAGE
                } else {
                    null
                }
            }
        }

    private fun snapshotCategory(categoryId: CategoryId): CategoryTreeView? = snapshot?.categories?.firstOrNull { it.categoryId == categoryId }

    private suspend fun handleCommandOutcome(
        result: DarkCatalogCommandResult,
        closeDialogOnSuccess: Boolean,
    ) {
        when (result) {
            is DarkCatalogCommandResult.Succeeded -> {
                if (closeDialogOnSuccess) dialog = DarkCategoryDialogState.None
                notice = result.notice
                onCatalogChanged()
                loadSnapshot()
            }
            is DarkCatalogCommandResult.Failed -> {
                notice = CatalogNotice(result.message, error = true)
                if (result.failureCode == CatalogFailureCode.CATALOG_VERSION_CONFLICT) {
                    loadSnapshot()
                }
            }
        }
    }
}

@Composable
internal fun DarkCategoryManagementEntryCard(
    available: Boolean,
    onOpen: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "分类管理",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text =
                if (available) {
                    "管理支出与收入一级分组及二级子分类，支持新建、重命名、停用、启用与删除。"
                } else {
                    "当前版本暂未开放分类管理。"
                },
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = if (available) "管理收支分类" else "分类管理（暂未开放）",
            enabled = available,
            onClick = onOpen,
        )
    }
}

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

@Composable
private fun DarkCategoryTopBar(
    canLeave: Boolean,
    canCreate: Boolean,
    showRefresh: Boolean,
    refreshEnabled: Boolean,
    onBack: () -> Unit,
    onCreateGroup: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "‹ 返回",
            color = if (canLeave) colors.accentText else colors.faint,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = canLeave, role = Role.Button, onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "分类管理",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (showRefresh) {
            Text(
                text = "刷新",
                color = if (refreshEnabled) colors.accentText else colors.faint,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = refreshEnabled, role = Role.Button, onClick = onRefresh)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
        if (canCreate) {
            Text(
                text = "＋新建分组",
                color = colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onCreateGroup)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun DarkCategoryKindTabs(
    selectedKind: CategoryKind,
    enabled: Boolean,
    onSelect: (CategoryKind) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DarkCategoryTabChip(
            text = "支出分类",
            selected = selectedKind == CategoryKind.EXPENSE,
            enabled = enabled,
            onClick = { onSelect(CategoryKind.EXPENSE) },
            modifier = Modifier.weight(1f),
        )
        DarkCategoryTabChip(
            text = "收入分类",
            selected = selectedKind == CategoryKind.INCOME,
            enabled = enabled,
            onClick = { onSelect(CategoryKind.INCOME) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DarkCategoryTabChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) colors.accentText else colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkCategoryNoticeBanner(
    notice: CatalogNotice,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (notice.error) colors.signalSoft else colors.surface2)
                .border(1.dp, if (notice.error) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Assertive
                    contentDescription = notice.message
                },
    ) {
        Text(
            text = notice.message,
            color = if (notice.error) colors.signal else colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkCategoryGroupCard(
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

@Composable
private fun DarkCategoryActionCard(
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
                    text = "确定要删除「${dialog.categoryName}」吗？若已有交易引用，系统将拒绝删除，可改用停用。",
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

@Composable
private fun DarkCategoryTextField(
    label: String,
    placeholder: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val textStyles = DarkLedgerTheme.textStyles
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = colors.ink2,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(text = placeholder, color = colors.faint, fontSize = 14.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = textStyles.bodyMedium.copy(color = if (enabled) colors.ink else colors.muted),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DarkCategoryDestructiveButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(if (enabled) colors.signal else colors.surface3)
                .border(1.dp, if (enabled) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentOn else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkCategoryRefreshErrorCard(
    message: String,
    enabled: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.signalSoft)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = message,
            color = colors.signal,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "重试",
            color = if (enabled) colors.accentText else colors.faint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun DarkCategoryErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = message, color = colors.ink2, fontSize = 14.sp)
        Spacer(Modifier.height(12.dp))
        DarkSecondaryButton(
            text = "重试",
            enabled = true,
            onClick = onRetry,
        )
    }
}
