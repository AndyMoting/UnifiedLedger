package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.ImportBatchItem

internal enum class DarkMineStep {
    ENTRY,
    ACCOUNT_LINK,
    PREVIEW,
    READABLE_EXPORT,
    BACKUP_RESTORE,
    CATEGORY_MANAGEMENT,
    TAG_MERCHANT_MANAGER,
    IMPORT_SESSION_MANAGEMENT,
}

/**
 * The lightweight navigation/filter state of the dark 「我的」 surface. It is saved across
 * activity recreation and process death; heavier session content (candidate rows, decision drafts,
 * selection overrides) is restored from the ledger database ports after recomposition.
 */
internal data class DarkDirtyDraftSnapshot(
    val decision: DarkImportConfirmDecision,
    val editVersion: Long,
    val editedCategory: Boolean = false,
    val editedSlots: Set<DarkImportAccountSlot> = emptySet(),
    val editedRefund: Boolean = false,
    val editedAssetLeg: Boolean = false,
    val editedCreditLeg: Boolean = false,
)

/** M-04: the unresolved Unknown state hoisted to the shell so leaving Mine never traps it. */
internal data class DarkMineUnknownState(
    val unknownRequests: Map<ImportCandidateId, ImportCandidateConfirmRequest> = emptyMap(),
    val unknownRouteRequests: Map<ImportCandidateId, ImportRequestId?> = emptyMap(),
    val batchUnknownItem: ImportBatchItem? = null,
    val batchConfirmedAt: String? = null,
)

internal data class DarkSelectionOverrideSnapshot(
    val selected: Boolean,
    val editVersion: Long,
    val dirty: Boolean,
)

internal data class DarkMineSavedState(
    val step: DarkMineStep = DarkMineStep.ENTRY,
    val activeSessionInputRef: String? = null,
    val activeSessionFormatId: String? = null,
    val unlinkedDefaultAccountId: AccountId? = null,
    val filterUnbooked: Boolean = false,
    val filterUnlinkedAccounts: Boolean = false,
    val filterUnselected: Boolean = false,
    val filterOnlyExpenseAndIncome: Boolean = true,
    val selectedFormatId: ImportFormatId? = null,
    val unknownRequests: Map<ImportCandidateId, ImportCandidateConfirmRequest> = emptyMap(),
    val unknownRouteRequests: Map<ImportCandidateId, ImportRequestId?> = emptyMap(),
    val batchUnknownItem: ImportBatchItem? = null,
    val batchConfirmedAt: String? = null,
    val dirtyDrafts: Map<ImportCandidateId, DarkDirtyDraftSnapshot> = emptyMap(),
    val localSelectionOverrides: Map<ImportCandidateId, DarkSelectionOverrideSnapshot> = emptyMap(),
)
