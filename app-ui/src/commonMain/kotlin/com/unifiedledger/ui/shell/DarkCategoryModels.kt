package com.unifiedledger.ui.shell

import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind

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
