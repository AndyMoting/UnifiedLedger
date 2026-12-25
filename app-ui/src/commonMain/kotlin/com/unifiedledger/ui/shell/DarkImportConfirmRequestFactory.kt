package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importBatchRouteDecisionFields
import com.unifiedledger.ui.importBatchRouteSnapshot

internal fun darkBuildConfirmRequest(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
    row: ImportReviewRow?,
    decision: DarkImportConfirmDecision,
    routeSnapshot: ImportBatchRouteSnapshot? = null,
    requestIdValue: String? = null,
    explicitConfirmedAt: String? = null,
): DarkConfirmRequestBuild {
    if (row == null) return DarkConfirmRequestBuild.Failed("找不到这条待确认明细，请刷新后重试")
    val route = row.route
    val decisionFields: ImportConfirmDecisionFields
    val routeSequence: Int?
    if (routeSnapshot != null) {
        decisionFields =
            importBatchRouteDecisionFields(routeSnapshot)
                ?: return DarkConfirmRequestBuild.Failed("入账方式信息不完整，请刷新后重试")
        routeSequence = routeSnapshot.sequence
    } else if (route != null) {
        val snapshot =
            importBatchRouteSnapshot(row)
                ?: return DarkConfirmRequestBuild.Failed("入账方式信息不完整，请刷新后重试")
        decisionFields =
            importBatchRouteDecisionFields(snapshot)
                ?: return DarkConfirmRequestBuild.Failed("入账方式信息不完整，请刷新后重试")
        routeSequence = snapshot.sequence
    } else {
        val mixedPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkImportMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
                    ?: return DarkConfirmRequestBuild.Failed(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
            } else {
                null
            }
        decisionFields =
            darkDecisionFieldsFor(row, decision, mixedPrecision)
                ?: return DarkConfirmRequestBuild.Failed(darkImportDecisionMissingMessage(row))
        routeSequence = null
    }
    val resolvedRequestId =
        requestIdValue
            ?: facade.importConfirmRequestIdSource?.invoke()
            ?: return DarkConfirmRequestBuild.Failed("当前版本暂不支持确认入账")
    val request =
        ImportCandidateConfirmRequest(
            identity = ImportRequestIdentity(facade.ledgerId, ImportRequestId(resolvedRequestId)),
            candidateId = candidateId,
            expectedContentHash = row.contentHash,
            explicitConfirmedAt = explicitConfirmedAt ?: facade.ledgerClock.now().toString(),
            decisionFields = decisionFields,
            routeSequence = routeSequence,
            displayNote = buildImportDisplayNote(row.readableFields),
        )
    return DarkConfirmRequestBuild.Ready(request)
}
