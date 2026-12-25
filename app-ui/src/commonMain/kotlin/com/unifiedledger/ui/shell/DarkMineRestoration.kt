package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.CancellationException

/** Saved-state snapshotting and recreation restore for [DarkMineController]. */
internal class DarkMineRestoration(
    private val controller: DarkMineController,
    private val state: DarkMineCoordinatorState,
) {
    fun snapshotForSave(): DarkMineSavedState =
        with(state) {
            val dirtyDrafts =
                draftDirtyCandidateIds.associateWith { candidateId ->
                    val decision =
                        drafts[candidateId]
                            ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.defaultDecision
                            ?: DarkImportConfirmDecision()
                    DarkDirtyDraftSnapshot(
                        decision = decision,
                        editVersion = draftEditVersions[candidateId] ?: 0L,
                        editedCategory = candidateId in userEditedCategoryCandidateIds,
                        editedSlots = userEditedAccountSlots[candidateId].orEmpty(),
                        editedRefund = candidateId in userEditedOriginalTransactionCandidateIds,
                        editedAssetLeg = candidateId in userEditedAssetLegCandidateIds,
                        editedCreditLeg = candidateId in userEditedCreditLegCandidateIds,
                    )
                }
            val selectionIds = LinkedHashSet<ImportCandidateId>()
            selectionIds += previewSelectionOverrides.keys
            selectionIds += selectionDirtyCandidateIds
            val selectionOverrides =
                selectionIds.associateWith { candidateId ->
                    DarkSelectionOverrideSnapshot(
                        selected = previewSelectionOverrides[candidateId] ?: (candidateId in selectedCandidateIds),
                        editVersion = selectionEditVersions[candidateId] ?: 0L,
                        dirty = candidateId in selectionDirtyCandidateIds,
                    )
                }
            DarkMineSavedState(
                step = step,
                activeSessionInputRef = activeSessionInputRef,
                activeSessionFormatId = activeSessionFormatId,
                unlinkedDefaultAccountId = unlinkedDefaultAccountId,
                filterUnbooked = filterUnbooked,
                filterUnlinkedAccounts = filterUnlinkedAccounts,
                filterUnselected = filterUnselected,
                filterOnlyExpenseAndIncome = filterOnlyExpenseAndIncome,
                selectedFormatId = selectedFormatId,
                unknownRequests = unknownRequests,
                unknownRouteRequests = unknownRouteRequests,
                batchUnknownItem = batchUnknownItem,
                batchConfirmedAt = batchConfirmedAt,
                dirtyDrafts = dirtyDrafts,
                localSelectionOverrides = selectionOverrides,
            )
        }

    /**
     * Restores the lightweight navigation/filter snapshot synchronously and marks the controller
     * for the asynchronous database-backed restore run by [startOrRestore].
     */
    fun applySavedState(snapshot: DarkMineSavedState): DarkMineController {
        applySavedStateFields(snapshot)
        with(state) { pendingRestoreSnapshot = snapshot }
        return controller
    }

    private fun applySavedStateFields(snapshot: DarkMineSavedState) {
        with(state) {
            step = snapshot.step
            activeSessionInputRef = snapshot.activeSessionInputRef
            activeSessionFormatId = snapshot.activeSessionFormatId
            unlinkedDefaultAccountId = snapshot.unlinkedDefaultAccountId
            filterUnbooked = snapshot.filterUnbooked
            filterUnlinkedAccounts = snapshot.filterUnlinkedAccounts
            filterUnselected = snapshot.filterUnselected
            filterOnlyExpenseAndIncome = snapshot.filterOnlyExpenseAndIncome
            selectedFormatId = snapshot.selectedFormatId
            // M-04: restoring a saved snapshot merges Unknown facts instead of overwriting them.
            // State already hoisted onto this controller wins; the snapshot only fills missing facts,
            // so hoisted protection survives applySavedState/restoreAfterRecreation.
            applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = snapshot.unknownRequests,
                    unknownRouteRequests = snapshot.unknownRouteRequests,
                    batchUnknownItem = snapshot.batchUnknownItem,
                    batchConfirmedAt = snapshot.batchConfirmedAt,
                ),
            )
            if (
                snapshot.batchUnknownItem == null &&
                batchUnknownItem == null &&
                batchConfirmedAt == null &&
                batchResults.isEmpty()
            ) {
                batchConfirmedAt = snapshot.batchConfirmedAt
            }
            val restoredDrafts = LinkedHashMap(drafts)
            val restoredEditedSlots = LinkedHashMap(userEditedAccountSlots)
            val restoredEditedCategories = userEditedCategoryCandidateIds.toMutableSet()
            val restoredEditedOriginals = userEditedOriginalTransactionCandidateIds.toMutableSet()
            val restoredEditedAssetLegs = userEditedAssetLegCandidateIds.toMutableSet()
            val restoredEditedCreditLegs = userEditedCreditLegCandidateIds.toMutableSet()
            draftEditVersions.clear()
            draftDirtyCandidateIds = emptySet()
            snapshot.dirtyDrafts.forEach { (candidateId, dirtyDraft) ->
                restoredDrafts[candidateId] = dirtyDraft.decision
                draftEditVersions[candidateId] = dirtyDraft.editVersion
                // M-03: restore only the fields the user actually edited; never infer a manual
                // category edit from a whole-row dirty snapshot (would pollute merchant memory).
                if (dirtyDraft.editedCategory) restoredEditedCategories += candidateId
                if (dirtyDraft.editedSlots.isNotEmpty()) restoredEditedSlots[candidateId] = dirtyDraft.editedSlots
                if (dirtyDraft.editedRefund) restoredEditedOriginals += candidateId
                if (dirtyDraft.editedAssetLeg) restoredEditedAssetLegs += candidateId
                if (dirtyDraft.editedCreditLeg) restoredEditedCreditLegs += candidateId
            }
            drafts = restoredDrafts
            userEditedAccountSlots = restoredEditedSlots
            userEditedCategoryCandidateIds = restoredEditedCategories
            userEditedOriginalTransactionCandidateIds = restoredEditedOriginals
            userEditedAssetLegCandidateIds = restoredEditedAssetLegs
            userEditedCreditLegCandidateIds = restoredEditedCreditLegs
            draftDirtyCandidateIds = snapshot.dirtyDrafts.keys
            val restoredOverrides = LinkedHashMap<ImportCandidateId, Boolean>()
            selectionEditVersions.clear()
            selectionDirtyCandidateIds = emptySet()
            snapshot.localSelectionOverrides.forEach { (candidateId, selection) ->
                restoredOverrides[candidateId] = selection.selected
                selectionEditVersions[candidateId] = selection.editVersion
                if (selection.dirty) {
                    selectionDirtyCandidateIds = selectionDirtyCandidateIds + candidateId
                }
            }
            previewSelectionOverrides = restoredOverrides
            selectedCandidateIds =
                restoredOverrides
                    .filterValues { it }
                    .keys
                    .toSet()
            // Never restore batchRunning=true (would strand the restored surface); the unknown item
            // itself keeps dispatch blocked until the user rechecks its authoritative result.
            batchRunning = false
        }
    }

    /** Entry point for [DarkMineScreen]: a fresh controller loads, a restored one rehydrates first. */
    suspend fun startOrRestore() {
        with(state) {
            val pending = pendingRestoreSnapshot
            pendingRestoreSnapshot = null
            if (pending == null) {
                load()
            } else {
                restoreAfterRecreation(pending)
            }
        }
    }

    /**
     * Rehydrates the restored step/session/filters from [snapshot] and then reads the session's
     * candidates, saved decision drafts and explicit selection overrides back from the DB ports.
     * A lost session is reported as an empty preview instead of silently fabricating rows.
     */
    suspend fun restoreAfterRecreation(snapshot: DarkMineSavedState) {
        with(state) {
            pendingRestoreSnapshot = null
            val token = ++restoreGeneration
            applySavedStateFields(snapshot)
            previewLoading = false
            loadFormats()
            if (token != restoreGeneration) return
            val ref = activeSessionInputRef?.takeIf { it.isNotBlank() }
            val format = activeSessionFormatId?.takeIf { it.isNotBlank() }
            if (ref == null || format == null) {
                step =
                    when (snapshot.step) {
                        DarkMineStep.READABLE_EXPORT -> DarkMineStep.READABLE_EXPORT
                        DarkMineStep.BACKUP_RESTORE -> DarkMineStep.BACKUP_RESTORE
                        DarkMineStep.CATEGORY_MANAGEMENT -> DarkMineStep.CATEGORY_MANAGEMENT
                        DarkMineStep.TAG_MERCHANT_MANAGER -> DarkMineStep.TAG_MERCHANT_MANAGER
                        DarkMineStep.IMPORT_SESSION_MANAGEMENT -> DarkMineStep.IMPORT_SESSION_MANAGEMENT
                        else -> DarkMineStep.ENTRY
                    }
                if (step == DarkMineStep.ENTRY) loadPending()
                return
            }
            sessionCoordinator.loadAccountLinksForSession(ref, autoAdvance = false, expectedRestoreToken = token)
            if (token != restoreGeneration) return
            val snapshotDefault = snapshot.unlinkedDefaultAccountId
            val activeDefault =
                snapshotDefault?.takeIf { id ->
                    darkActiveAssetAccounts(accountLinkAccounts).any { it.accountId == id }
                }
            unlinkedDefaultAccountId = activeDefault
            unlinkedDefaultUserEdited = snapshotDefault != null
            when (snapshot.step) {
                DarkMineStep.ACCOUNT_LINK -> step = DarkMineStep.ACCOUNT_LINK
                DarkMineStep.PREVIEW -> {
                    step = DarkMineStep.PREVIEW
                    previewLoading = true
                    pendingError = null
                    previewNotice = null
                    val loaded = previewLoader.enterPreviewInternal(keepLoading = true, restoreToken = token, loadRefundOptions = false)
                    if (!loaded || token != restoreGeneration) {
                        if (token == restoreGeneration) previewLoading = false
                        return
                    }
                    restorePersistedPreviewState(ref, token)
                    if (token != restoreGeneration) return
                    previewLoading = false
                    refundOptions.loadRefundOriginalOptionsIfNeeded()
                }
                DarkMineStep.READABLE_EXPORT -> step = DarkMineStep.READABLE_EXPORT
                DarkMineStep.BACKUP_RESTORE -> step = DarkMineStep.BACKUP_RESTORE
                DarkMineStep.CATEGORY_MANAGEMENT -> step = DarkMineStep.CATEGORY_MANAGEMENT
                DarkMineStep.TAG_MERCHANT_MANAGER -> step = DarkMineStep.TAG_MERCHANT_MANAGER
                DarkMineStep.IMPORT_SESSION_MANAGEMENT -> step = DarkMineStep.IMPORT_SESSION_MANAGEMENT
                DarkMineStep.ENTRY -> {
                    step = DarkMineStep.ENTRY
                    loadPending()
                }
            }
        }
    }

    private suspend fun restorePersistedPreviewState(
        sessionInputRef: String,
        restoreToken: Long,
    ) {
        with(state) {
            val currentGateway = gateway ?: return
            if (pendingItems.isEmpty()) return
            val restoredDrafts =
                try {
                    currentGateway.loadSavedDecisionDrafts(sessionInputRef, pendingItems)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    emptyMap()
                }
            if (restoreToken != restoreGeneration) return
            if (restoredDrafts.isNotEmpty()) applyRestoredDrafts(restoredDrafts)
            val overrides =
                try {
                    currentGateway.loadSessionSelectionOverrides(sessionInputRef, pendingItems)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    emptyMap()
                }
            if (restoreToken != restoreGeneration) return
            if (overrides.isNotEmpty()) applyRestoredSelectionOverrides(overrides)
        }
    }

    private fun applyRestoredDrafts(restoredDrafts: Map<ImportCandidateId, DarkImportConfirmDecision>) {
        with(state) {
            val updated = LinkedHashMap(drafts)
            val editedSlots = LinkedHashMap(userEditedAccountSlots)
            val editedCategories = userEditedCategoryCandidateIds.toMutableSet()
            val editedOriginals = userEditedOriginalTransactionCandidateIds.toMutableSet()
            val editedAssetLegs = userEditedAssetLegCandidateIds.toMutableSet()
            val editedCreditLegs = userEditedCreditLegCandidateIds.toMutableSet()
            for ((candidateId, restored) in restoredDrafts) {
                if (candidateId in draftDirtyCandidateIds) continue
                val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: continue
                // Compare against the UNMERGED prefill baseline so a persisted draft that already
                // became part of item.defaultDecision still marks its manual edits explicitly.
                val base = item.baseDefaultDecision ?: item.defaultDecision
                val restoredEditedSlots =
                    DarkImportAccountSlot.entries
                        .filter { slot ->
                            val restoredId = restored.accountIdFor(slot)
                            restoredId != null && restoredId != base.accountIdFor(slot)
                        }.toSet()
                if (restoredEditedSlots.isNotEmpty()) {
                    editedSlots[candidateId] = editedSlots[candidateId].orEmpty() + restoredEditedSlots
                }
                if (restored.categoryId != null && restored.categoryId != base.categoryId) {
                    editedCategories += candidateId
                }
                if (restored.originalTransactionId != base.originalTransactionId) {
                    editedOriginals += candidateId
                }
                if (restored.assetLegAmountText != base.assetLegAmountText || restored.assetLegMinor != base.assetLegMinor) {
                    editedAssetLegs += candidateId
                }
                if (restored.creditLegAmountText != base.creditLegAmountText || restored.creditLegMinor != base.creditLegMinor) {
                    editedCreditLegs += candidateId
                }
                val legPrecision =
                    decisionEditor.targetLegPrecisionFor(
                        row = item.row,
                        decision = restored,
                        accounts = accounts,
                    )
                updated[candidateId] =
                    decisionEditor.mergePreviewDraft(
                        defaultDecision = item.defaultDecision,
                        existing = restored,
                        editedSlots = editedSlots[candidateId].orEmpty(),
                        editedCategory = candidateId in editedCategories,
                        editedOriginalTransaction = candidateId in editedOriginals,
                        editedAssetLeg = candidateId in editedAssetLegs,
                        editedCreditLeg = candidateId in editedCreditLegs,
                        legPrecision = legPrecision,
                    )
            }
            drafts = updated
            userEditedAccountSlots = editedSlots
            userEditedCategoryCandidateIds = editedCategories
            userEditedOriginalTransactionCandidateIds = editedOriginals
            userEditedAssetLegCandidateIds = editedAssetLegs
            userEditedCreditLegCandidateIds = editedCreditLegs
        }
    }

    private fun applyRestoredSelectionOverrides(overrides: Map<ImportCandidateId, Boolean>) {
        with(state) {
            var updated = selectedCandidateIds
            val local = LinkedHashMap(previewSelectionOverrides)
            for ((candidateId, selected) in overrides) {
                if (previewSelectionOverrides.containsKey(candidateId)) continue
                val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: continue
                local[candidateId] = selected
                updated =
                    if (selected && previewPolicy.previewItemSelectableUnderStaticFilters(item)) {
                        updated + candidateId
                    } else {
                        updated - candidateId
                    }
            }
            previewSelectionOverrides = local
            selectedCandidateIds = updated
        }
    }

    fun invalidateRestore() =
        with(state) {
            restoreGeneration += 1
            previewLoading = false
            if (accountLinksLoadingOwner != null && accountLinksLoadingOwner != restoreGeneration) {
                accountLinksLoading = false
                accountLinksLoadingOwner = null
            }
        }
}
