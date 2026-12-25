package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.CatalogNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
