package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportAccountSlot
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.importBatchCanPreAppendSelect
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend
import com.unifiedledger.ui.importCandidateAccountSlots
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateKindLabel
import com.unifiedledger.ui.importCandidateUsesIncomeCategory
import com.unifiedledger.ui.importDecisionFormFace
import com.unifiedledger.ui.importDirectionLabel
import com.unifiedledger.ui.importDuplicateStatusLabel
import com.unifiedledger.ui.importIncompleteSourceFactsExplanation
import com.unifiedledger.ui.importLocalTimeText
import com.unifiedledger.ui.selectable

internal fun darkImportPreviewItem(
    facade: P503LedgerFacade,
    row: ImportReviewRow,
    draft: ImportDecisionDraft?,
    baseDraft: ImportDecisionDraft? = null,
): DarkImportCandidateItem? {
    val classToken = runCatching { classifyImportCandidate(row) }.getOrNull() ?: return null
    val face = importDecisionFormFace(row)
    val canPreAppendSelect = runCatching { importBatchCanPreAppendSelect(row) }.getOrDefault(false)
    val needsPreAppend = runCatching { importBatchNeedsRoutePreAppend(row) }.getOrDefault(false)
    val noFunds = row.fundingState == ImportFundingState.NO_FUNDS
    val selectable = !noFunds && (classToken.selectable || canPreAppendSelect)
    val status =
        when {
            noFunds -> DarkImportCandidateStatus.INCOMPLETE
            canPreAppendSelect && !classToken.selectable -> DarkImportCandidateStatus.CONFIRMABLE
            else -> darkImportCandidateStatus(classToken)
        }
    val statusLabel =
        when {
            noFunds -> "无资金变动"
            canPreAppendSelect && !classToken.selectable -> "可修正后入账"
            else -> darkImportStatusLabel(classToken)
        }
    val statusHint =
        when {
            noFunds -> "来源显示没有资金变动，不会入账"
            canPreAppendSelect && !classToken.selectable -> "将按所选分类与账户修正后入账"
            else -> darkImportStatusHint(classToken, row)
        }
    val draftMixedPrecision =
        if (row.candidateKind == "mixed_payment") {
            darkImportMixedTargetPrecisionForIds(facade, draft?.assetAccountId, draft?.creditLiabilityAccountId)
        } else {
            null
        }
    val baseMixedPrecision =
        if (row.candidateKind == "mixed_payment") {
            darkImportMixedTargetPrecisionForIds(facade, baseDraft?.assetAccountId, baseDraft?.creditLiabilityAccountId)
        } else {
            null
        }
    val draftDecision =
        draft?.let {
            darkImportDecisionFromDraft(
                it,
                row,
                facade.parseAmount,
                facade.currency,
                mixedTargetPrecision = draftMixedPrecision,
            )
        }
            ?: DarkImportConfirmDecision()
    val defaultDecision = draftDecision.darkImportWithRouteDefaults(row.route)
    val baseDefaultDecision =
        baseDraft?.let { base ->
            darkImportDecisionFromDraft(
                base,
                row,
                facade.parseAmount,
                facade.currency,
                mixedTargetPrecision = baseMixedPrecision,
            ).darkImportWithRouteDefaults(row.route)
        }
    return DarkImportCandidateItem(
        candidateId = row.candidateId,
        row = row,
        summaryText = buildImportDisplayNote(row.readableFields),
        amountText = importCandidateAmountText(row),
        timeText = importLocalTimeText(row.occurredAt),
        directionLabel = row.directionToken?.let { direction -> importDirectionLabel(row.candidateKind, direction) } ?: "方向未知",
        candidateKindLabel = importCandidateKindLabel(row),
        status = status,
        statusLabel = statusLabel,
        statusHint = statusHint,
        duplicateStatus = row.duplicateStatus,
        duplicateStatusLabel = row.duplicateStatus?.let(::importDuplicateStatusLabel),
        sourceInputRef = row.sourceInputRef,
        sessionRecordOrdinal = row.sessionRecordOrdinal,
        usesIncomeCategory = importCandidateUsesIncomeCategory(row) || (needsPreAppend && row.directionToken == "in"),
        needsCategory = face?.requiresCategory == true || needsPreAppend,
        accountSlots = importCandidateAccountSlots(row).mapNotNull(::darkImportAccountSlot),
        routeSequence = row.route?.sequence,
        defaultDecision = defaultDecision,
        selectable = selectable,
        needsRoutePreAppend = needsPreAppend,
        baseDefaultDecision = baseDefaultDecision,
    )
}

private fun DarkImportConfirmDecision.darkImportWithRouteDefaults(route: ImportRouteProjection?): DarkImportConfirmDecision {
    if (route == null) return this
    return copy(
        categoryId = categoryId ?: route.categoryId?.let(::CategoryId) ?: route.inheritedCategoryId?.let(::CategoryId),
        fundingAccountId = fundingAccountId ?: route.fundingAccountId?.let(::AccountId),
        fromAccountId = fromAccountId ?: route.fromAccountId?.let(::AccountId),
        toAccountId = toAccountId ?: route.toAccountId?.let(::AccountId),
    )
}

private fun darkImportCandidateStatus(classToken: ImportCandidateClass): DarkImportCandidateStatus =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        -> DarkImportCandidateStatus.CONFIRMABLE
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW,
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED,
        -> DarkImportCandidateStatus.SUSPECTED_DUPLICATE
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS,
        ImportCandidateClass.RESOLVED,
        -> DarkImportCandidateStatus.INCOMPLETE
    }

private fun darkImportStatusLabel(classToken: ImportCandidateClass): String =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        -> "可确认"
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW -> "疑似重复"
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED -> "重复已确认"
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS -> "信息不足，不可直接确认"
        ImportCandidateClass.RESOLVED -> "已处理"
    }

private fun darkImportStatusHint(
    classToken: ImportCandidateClass,
    row: ImportReviewRow,
): String? =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        -> null
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW -> "疑似重复，请先核对重复明细；也可直接忽略"
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED -> "重复已确认，不会入账"
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS -> importIncompleteSourceFactsExplanation(row)
        ImportCandidateClass.RESOLVED -> "该明细已处理"
    }

private fun darkImportAccountSlot(slot: ImportAccountSlot): DarkImportAccountSlot? =
    when (slot) {
        ImportAccountSlot.Funding -> DarkImportAccountSlot.FUNDING
        ImportAccountSlot.Credit -> DarkImportAccountSlot.CREDIT
        ImportAccountSlot.From -> DarkImportAccountSlot.FROM
        ImportAccountSlot.To -> DarkImportAccountSlot.TO
        ImportAccountSlot.Asset -> DarkImportAccountSlot.ASSET
    }
