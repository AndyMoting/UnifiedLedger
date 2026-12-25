package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId
import kotlinx.coroutines.CancellationException

/** Import-session switching and account-link loading for [DarkMineController]. */
internal class DarkMineSessionCoordinator(
    private val state: DarkMineCoordinatorState,
) {
    suspend fun beginImportSession(
        sessionInputRef: String,
        formatId: String,
    ) {
        with(state) {
            if (leave.noteLeaveConflictIfPending()) return
            if (isFormalCommitHandoffActive || sessionSwitchPending) {
                previewNotice = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
                if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
                return
            }
            changeImportSession(sessionInputRef, formatId)
        }
    }

    suspend fun changeImportSession(
        sessionInputRef: String,
        formatId: String,
    ) {
        with(state) {
            if (sessionSwitchPending) return
            pendingCompletedImport = null
            sessionSwitchPending = true
            try {
                val sessionChanged =
                    activeSessionInputRef != sessionInputRef || activeSessionFormatId != formatId
                if (sessionChanged) {
                    if (hasUnsavedDraftChanges && !flushPendingChanges()) {
                        val message =
                            if (draftDirtyCandidateIds.isNotEmpty()) {
                                DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                            } else {
                                DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                            }
                        previewNotice = message
                        if (step == DarkMineStep.ENTRY) importMessage = message
                        return
                    }
                    restoration.invalidateRestore()
                    // Manual edits belong to the previous import session only; returning to an earlier
                    // wizard step within the SAME session still preserves them.
                    userEditedAccountSlots = emptyMap()
                    userEditedCategoryCandidateIds = emptySet()
                    userEditedOriginalTransactionCandidateIds = emptySet()
                    userEditedAssetLegCandidateIds = emptySet()
                    userEditedCreditLegCandidateIds = emptySet()
                    previewSelectionOverrides = emptyMap()
                    selectionEditVersions.clear()
                    selectionPersistLocks.clear()
                    selectionDirtyCandidateIds = emptySet()
                }
                activeSessionInputRef = sessionInputRef
                activeSessionFormatId = formatId
                pendingSessionInputRef = sessionInputRef
                batchProgressDone = 0
                batchProgressTotal = 0
                step = DarkMineStep.ACCOUNT_LINK
                loadAccountLinksForSession(sessionInputRef, autoAdvance = true)
            } finally {
                sessionSwitchPending = false
            }
        }
    }

    suspend fun retryAccountLinks() {
        with(state) {
            val ref = activeSessionInputRef ?: return
            loadAccountLinksForSession(ref, autoAdvance = true)
        }
    }

    suspend fun loadAccountLinksForSession(
        sessionInputRef: String,
        autoAdvance: Boolean,
        expectedRestoreToken: Long? = null,
    ) {
        with(state) {
            val owner = expectedRestoreToken ?: restoreGeneration
            accountLinksLoadingOwner = owner
            accountLinksLoading = true
            accountLinksError = null
            linkMessage = null
            val currentGateway = gateway
            val result =
                if (currentGateway == null) {
                    DarkImportAccountLinksResult.Loaded(emptyList(), emptyList(), 0)
                } else {
                    try {
                        currentGateway.loadAccountLinks(sessionInputRef)
                    } catch (cancelled: CancellationException) {
                        endAccountLinksLoading(owner)
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportAccountLinksResult.Unavailable("账户关联读取失败，请稍后再试")
                    }
                }
            if (owner != restoreGeneration) {
                endAccountLinksLoading(owner)
                return
            }
            endAccountLinksLoading(owner)
            when (result) {
                is DarkImportAccountLinksResult.Loaded -> {
                    accountLinks = result.links
                    accountLinkAccounts = result.accounts
                    unlinkedRowCount = result.unlinkedRowCount
                    accountLinkSelections = autoPreselectAccountLinks(result.links, result.accounts)
                    unlinkedDefaultUserEdited = false
                    updateUnlinkedDefaultAccount()
                    if (autoAdvance && result.links.isEmpty() && result.unlinkedRowCount == 0) {
                        enterPreview()
                    }
                }
                is DarkImportAccountLinksResult.Unavailable -> {
                    accountLinksError = result.message
                }
            }
        }
    }

    private fun endAccountLinksLoading(owner: Long) =
        with(state) {
            if (accountLinksLoadingOwner == owner) {
                accountLinksLoading = false
                accountLinksLoadingOwner = null
            }
        }

    private fun autoPreselectAccountLinks(
        links: List<DarkImportAccountLink>,
        accounts: List<DarkImportAccountOption>,
    ): Map<String, AccountId> =
        with(state) {
            val selections = LinkedHashMap<String, AccountId>()
            for (link in links) {
                if (link.isLinked) continue
                val match =
                    accounts.firstOrNull { account ->
                        account.active && account.label.trim() == link.label.trim()
                    } ?: continue
                selections[link.accountLinkKey] = match.accountId
            }
            selections
        }

    fun updateUnlinkedDefaultAccount() {
        with(state) {
            val activeAssets = darkActiveAssetAccounts(accountLinkAccounts)
            val current = unlinkedDefaultAccountId
            if (unlinkedDefaultUserEdited && current != null && activeAssets.any { it.accountId == current }) return
            val boundIds =
                accountLinks
                    .mapNotNull { link -> accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId }
                    .filter { id -> activeAssets.any { it.accountId == id } }
                    .distinct()
            unlinkedDefaultAccountId =
                darkPlatformDefaultAssetAccount(
                    formatId = activeSessionFormatId,
                    accounts = accountLinkAccounts,
                    sessionBoundAssetAccountIds = boundIds,
                )
        }
    }

    fun selectUnlinkedDefaultAccount(accountId: AccountId) {
        with(state) {
            val valid = darkActiveAssetAccounts(accountLinkAccounts).any { it.accountId == accountId }
            if (!valid) return
            unlinkedDefaultAccountId = accountId
            unlinkedDefaultUserEdited = true
        }
    }

    fun accountLinkSelectedId(accountLinkKey: String): AccountId? =
        with(state) {
            accountLinks.firstOrNull { it.accountLinkKey == accountLinkKey }?.let { link ->
                accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId
            } ?: accountLinkSelections[accountLinkKey]
        }

    fun resetImportSessionState(preserveUnknown: Boolean = false) {
        with(state) {
            if (!preserveUnknown) resolvedUnknownCandidateIds.clear()
            val preservedUnknownRequests = if (preserveUnknown) unknownRequests else emptyMap()
            val preservedUnknownRouteRequests = if (preserveUnknown) unknownRouteRequests else emptyMap()
            val preservedBatchUnknownItem = if (preserveUnknown) batchUnknownItem else null
            val preservedBatchConfirmedAt = if (preserveUnknown && batchUnknownItem != null) batchConfirmedAt else null
            val preservedBatchResults = if (preserveUnknown && batchUnknownItem != null) batchResults else emptyList()
            restoration.invalidateRestore()
            pendingItems = emptyList()
            drafts = emptyMap()
            intakeSelfEntryPrefills = emptyMap()
            nextAfterCandidateId = null
            pendingError = null
            pendingSessionInputRef = null
            intakeRejectedLines = emptyList()
            intakeRejectedCount = 0
            unknownRequests = preservedUnknownRequests
            unknownRouteRequests = preservedUnknownRouteRequests
            itemMessages = emptyMap()
            confirmBusyIds = emptySet()
            ignoreBusyIds = emptySet()
            recheckBusyIds = emptySet()
            accountLinks = emptyList()
            accountLinkSelections = emptyMap()
            accountLinkAccounts = emptyList()
            unlinkedDefaultAccountId = null
            unlinkedRowCount = 0
            accountLinksError = null
            linkMessage = null
            linkBusyKeys = emptySet()
            linkCreateSuccessVersions = emptyMap()
            unlinkedCreateSuccessVersion = 0
            unlinkedAccountCreateBusy = false
            selectedCandidateIds = emptySet()
            previewSelectionOverrides = emptyMap()
            selectionEditVersions.clear()
            selectionPersistLocks.clear()
            selectionDirtyCandidateIds = emptySet()
            userEditedCategoryCandidateIds = emptySet()
            userEditedAccountSlots = emptyMap()
            userEditedOriginalTransactionCandidateIds = emptySet()
            userEditedAssetLegCandidateIds = emptySet()
            userEditedCreditLegCandidateIds = emptySet()
            draftEditVersions.clear()
            draftPersistLocks.clear()
            draftDirtyCandidateIds = emptySet()
            fallbackCategoryIds = emptySet()
            filterUnbooked = false
            filterUnlinkedAccounts = false
            filterUnselected = false
            filterOnlyExpenseAndIncome = true
            batchResults = preservedBatchResults
            batchConfirmedAt = preservedBatchConfirmedAt
            batchLatestConfirmedMonth = null
            pendingBatchItems = emptyList()
            batchUnknownItem = preservedBatchUnknownItem
            batchMessage = null
            batchRunning = false
            batchProgressDone = 0
            batchProgressTotal = 0
            previewNotice = null
            recheckingUnknown = false
            unlinkedDefaultUserEdited = false
            confirmedMonths.clear()
            refundOriginalOptions = emptyList()
            refundOriginalOptionsLoading = false
            refundOriginalOptionsError = null
            activeSessionInputRef = null
            activeSessionFormatId = null
            pendingCompletedImport = null
        }
    }
}
