package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId

/** Preview selection and filter toggles for [DarkMineController]. */
internal class DarkMinePreviewSelection(
    private val state: DarkMineCoordinatorState,
) {
    fun togglePreviewSelection(candidateId: ImportCandidateId) {
        with(state) {
            if (previewLoading || batchRunning) return
            val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: return
            if (!item.selectable) return
            val selecting = candidateId !in selectedCandidateIds
            if (selecting && !previewPolicy.previewItemSelectableUnderStaticFilters(item)) return
            selectedCandidateIds =
                if (!selecting) {
                    selectedCandidateIds - candidateId
                } else {
                    selectedCandidateIds + candidateId
                }
            previewSelectionOverrides = previewSelectionOverrides + (candidateId to selecting)
            markSelectionEdited(candidateId)
        }
    }

    fun selectAllPreview(selectAll: Boolean): DarkPreviewSelectionChange {
        return with(state) {
            if (previewLoading || batchRunning) return@with DarkPreviewSelectionChange(emptySet(), selectAll)
            if (!selectAll) {
                val changed = selectedCandidateIds
                selectedCandidateIds = emptySet()
                val overrides = LinkedHashMap(previewSelectionOverrides)
                changed.forEach { candidateId ->
                    overrides[candidateId] = false
                    markSelectionEdited(candidateId)
                }
                previewSelectionOverrides = overrides
                val change = DarkPreviewSelectionChange(changed, false)
                change.editVersions = changed.associateWith { selectionEditVersions[it] ?: 0L }
                return@with change
            }
            val targetIds = selectableVisibleItems.mapTo(linkedSetOf()) { it.candidateId }
            val changed = targetIds.filterTo(linkedSetOf()) { it !in selectedCandidateIds }
            selectedCandidateIds = selectedCandidateIds + targetIds
            val overrides = LinkedHashMap(previewSelectionOverrides)
            changed.forEach { candidateId ->
                overrides[candidateId] = true
                markSelectionEdited(candidateId)
            }
            previewSelectionOverrides = overrides
            val change = DarkPreviewSelectionChange(changed, true)
            change.editVersions = changed.associateWith { selectionEditVersions[it] ?: 0L }
            change
        }
    }

    private fun markSelectionEdited(candidateId: ImportCandidateId) =
        with(state) {
            selectionEditVersions[candidateId] = (selectionEditVersions[candidateId] ?: 0L) + 1L
            selectionDirtyCandidateIds = selectionDirtyCandidateIds + candidateId
        }

    fun toggleFilterUnbooked() {
        with(state) {
            if (batchRunning) return
            filterUnbooked = !filterUnbooked
            previewPolicy.pruneSelectionToVisible()
        }
    }

    fun toggleFilterUnlinkedAccounts() {
        with(state) {
            if (batchRunning) return
            filterUnlinkedAccounts = !filterUnlinkedAccounts
            previewPolicy.pruneSelectionToVisible()
        }
    }

    fun toggleFilterUnselected() {
        with(state) {
            if (batchRunning) return
            filterUnselected = !filterUnselected
        }
    }

    fun toggleFilterOnlyExpenseAndIncome() {
        with(state) {
            if (batchRunning) return
            filterOnlyExpenseAndIncome = !filterOnlyExpenseAndIncome
            previewPolicy.pruneSelectionToVisible()
        }
    }
}
