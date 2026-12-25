package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CategoryId

data class DarkImportPreviewSession(
    val sessionInputRef: String,
    val formatId: String,
    val items: List<DarkImportCandidateItem>,
    val accounts: List<DarkImportAccountOption>,
    val expenseCategories: List<DarkImportCategoryOption>,
    val incomeCategories: List<DarkImportCategoryOption>,
    val nextAfterCandidateId: String?,
    val fallbackCategoryIds: Set<CategoryId> = emptySet(),
)

sealed interface DarkImportPreviewResult {
    data class Loaded(
        val session: DarkImportPreviewSession,
    ) : DarkImportPreviewResult

    data class Unavailable(
        val message: String,
    ) : DarkImportPreviewResult
}

sealed interface DarkImportPendingPageResult {
    data class Loaded(
        val items: List<DarkImportCandidateItem>,
        val accounts: List<DarkImportAccountOption>,
        val expenseCategories: List<DarkImportCategoryOption>,
        val incomeCategories: List<DarkImportCategoryOption>,
        val nextAfterCandidateId: String?,
    ) : DarkImportPendingPageResult

    data class Unavailable(
        val message: String,
    ) : DarkImportPendingPageResult
}
