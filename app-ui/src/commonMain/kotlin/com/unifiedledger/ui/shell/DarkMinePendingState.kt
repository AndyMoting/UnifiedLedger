package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId

/** Pending-list and per-candidate command state of [DarkMineController]. */
internal interface DarkMinePendingState {
    var pendingItems: List<DarkImportCandidateItem>
    var accounts: List<DarkImportAccountOption>
    var expenseCategories: List<DarkImportCategoryOption>
    var incomeCategories: List<DarkImportCategoryOption>
    var pendingLoading: Boolean
    var pendingError: String?
    var nextAfterCandidateId: String?
    var pendingSessionInputRef: String?
    var confirmBusyIds: Set<ImportCandidateId>
    var ignoreBusyIds: Set<ImportCandidateId>
    var recheckBusyIds: Set<ImportCandidateId>
    var unknownRequests: Map<ImportCandidateId, ImportCandidateConfirmRequest>
    var unknownRouteRequests: Map<ImportCandidateId, ImportRequestId?>
    var itemMessages: Map<ImportCandidateId, String>
}

internal class DarkMinePendingStateImpl : DarkMinePendingState {
    override var pendingItems by mutableStateOf<List<DarkImportCandidateItem>>(emptyList())
    override var accounts by mutableStateOf<List<DarkImportAccountOption>>(emptyList())
    override var expenseCategories by mutableStateOf<List<DarkImportCategoryOption>>(emptyList())
    override var incomeCategories by mutableStateOf<List<DarkImportCategoryOption>>(emptyList())
    override var pendingLoading by mutableStateOf(false)
    override var pendingError by mutableStateOf<String?>(null)
    override var nextAfterCandidateId by mutableStateOf<String?>(null)
    override var pendingSessionInputRef: String? = null
    override var confirmBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var ignoreBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var recheckBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override var unknownRequests by mutableStateOf<Map<ImportCandidateId, ImportCandidateConfirmRequest>>(emptyMap())
    override var unknownRouteRequests by mutableStateOf<Map<ImportCandidateId, ImportRequestId?>>(emptyMap())
    override var itemMessages by mutableStateOf<Map<ImportCandidateId, String>>(emptyMap())
}
