package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId

internal fun darkPendingCandidateReady(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption> = emptyList(),
): Boolean {
    if (!item.canConfirm) return false
    if (item.routeSequence != null) return true
    if (item.needsRoutePreAppend) {
        return decision.fundingAccountId != null && decision.categoryId != null
    }
    val mixedTargetPrecision =
        if (item.row.candidateKind == "mixed_payment") {
            darkMixedTargetPrecision(accounts, decision) ?: return false
        } else {
            null
        }
    return darkDecisionFieldsFor(item.row, decision, mixedTargetPrecision) != null
}

internal fun darkImportFormatsEmptyHint(formatsLoaded: Boolean): String = if (formatsLoaded) "当前没有可用的账单格式。" else "正在加载账单格式…"

internal data class DarkPreviewSelectionChange(
    val candidateIds: Set<ImportCandidateId>,
    val selected: Boolean,
) {
    /** Candidate edit versions captured at the select-all trigger (excluded from equality). */
    var editVersions: Map<ImportCandidateId, Long> = emptyMap()
}
