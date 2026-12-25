package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.CategoryId

/** Preview, filter, selection and draft-editing state of [DarkMineController]. */
internal interface DarkMinePreviewState {
    var previewLoading: Boolean
    var selectedCandidateIds: Set<ImportCandidateId>
    var userEditedCategoryCandidateIds: Set<ImportCandidateId>
    var userEditedAccountSlots: Map<ImportCandidateId, Set<DarkImportAccountSlot>>
    var fallbackCategoryIds: Set<CategoryId>
    var filterUnbooked: Boolean
    var filterUnlinkedAccounts: Boolean
    var filterUnselected: Boolean
    var filterOnlyExpenseAndIncome: Boolean
    var previewNotice: String?
    var previewSelectionOverrides: Map<ImportCandidateId, Boolean>
    var drafts: Map<ImportCandidateId, DarkImportConfirmDecision>
    var userEditedOriginalTransactionCandidateIds: Set<ImportCandidateId>
    var userEditedAssetLegCandidateIds: Set<ImportCandidateId>
    var userEditedCreditLegCandidateIds: Set<ImportCandidateId>
}

internal class DarkMinePreviewStateImpl : DarkMinePreviewState {
    override var previewLoading by mutableStateOf(false)
    override var selectedCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var userEditedCategoryCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var userEditedAccountSlots by mutableStateOf<Map<ImportCandidateId, Set<DarkImportAccountSlot>>>(emptyMap())
    override var fallbackCategoryIds by mutableStateOf<Set<CategoryId>>(emptySet())
    override var filterUnbooked by mutableStateOf(false)
    override var filterUnlinkedAccounts by mutableStateOf(false)
    override var filterUnselected by mutableStateOf(false)
    override var filterOnlyExpenseAndIncome by mutableStateOf(true)
    override var previewNotice by mutableStateOf<String?>(null)
    override var previewSelectionOverrides by mutableStateOf<Map<ImportCandidateId, Boolean>>(emptyMap())
    override var drafts by mutableStateOf<Map<ImportCandidateId, DarkImportConfirmDecision>>(emptyMap())
    override var userEditedOriginalTransactionCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var userEditedAssetLegCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var userEditedCreditLegCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
}
