package com.unifiedledger.ui.shell

import com.unifiedledger.ui.importCandidateMissingAccountSlots
import com.unifiedledger.ui.importExpenseAndIncomeFilterIncludes

/** Pending-item eligibility and preview filter policy for [DarkMineController]. */
internal class DarkMinePreviewPolicy(
    private val state: DarkMineCoordinatorState,
) {
    private fun isExplicitlyUnchecked(item: DarkImportCandidateItem): Boolean =
        with(state) {
            when (previewSelectionOverrides[item.candidateId]) {
                true -> false
                false -> true
                null -> item.row.sessionSelectedOverride == false
            }
        }

    fun isPendingConfirmEligible(item: DarkImportCandidateItem): Boolean =
        with(state) {
            val candidateId = item.candidateId
            candidateId !in confirmBusyIds &&
                candidateId !in ignoreBusyIds &&
                candidateId !in recheckBusyIds &&
                !hasUnknownFor(candidateId) &&
                !isExplicitlyUnchecked(item) &&
                darkPendingCandidateReady(item, decisionFor(candidateId), accounts)
        }

    fun previewItemMatchesStaticFilters(item: DarkImportCandidateItem): Boolean =
        with(state) {
            val matchesUnbooked = !filterUnbooked || item.row.candidateStatus == "pending_confirmation" || item.row.candidateStatus == "incomplete"
            val matchesLinked = !filterUnlinkedAccounts || previewItemMissingAccount(item)
            val matchesExpenseAndIncome =
                !filterOnlyExpenseAndIncome ||
                    importExpenseAndIncomeFilterIncludes(item.row)
            matchesUnbooked && matchesLinked && matchesExpenseAndIncome
        }

    fun previewItemSelectableUnderStaticFilters(item: DarkImportCandidateItem): Boolean = with(state) { item.selectable && previewItemMatchesStaticFilters(item) }

    fun previewItemMatchesFilters(item: DarkImportCandidateItem): Boolean =
        with(state) {
            val matchesUnselected = !filterUnselected || item.candidateId !in selectedCandidateIds
            previewItemMatchesStaticFilters(item) && matchesUnselected
        }

    fun pruneSelectionToVisible() =
        with(state) {
            if (selectedCandidateIds.isEmpty()) return@with
            // "仅未勾选" is a dynamic view; pruning must only honor the static filters so a selection
            // doesn't disappear merely because it left the current dynamic view.
            val eligibleIds =
                pendingItems
                    .filter { previewItemMatchesStaticFilters(it) }
                    .mapTo(mutableSetOf()) { it.candidateId }
            if (selectedCandidateIds.any { it !in eligibleIds }) {
                selectedCandidateIds = selectedCandidateIds.filterTo(linkedSetOf()) { it in eligibleIds }
            }
        }

    private fun previewItemMissingAccount(item: DarkImportCandidateItem): Boolean =
        with(state) {
            val draft = decisionFor(item.candidateId).toImportDecisionDraft()
            importCandidateMissingAccountSlots(item.row, draft).isNotEmpty()
        }
}
