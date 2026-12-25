package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.domain.CategoryKind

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
