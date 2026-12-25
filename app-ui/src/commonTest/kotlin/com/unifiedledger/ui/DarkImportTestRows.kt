package com.unifiedledger.ui

import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId

internal fun row(
    id: String,
    candidateKind: String = "ordinary_flow",
    direction: String = "out",
    statusToken: String = "settled",
    fundingRuleId: String? = null,
    amountMinor: Long = 1_000L,
    counterparty: String = "楼下便利店",
    itemText: String? = null,
    accountLinkKey: String? = "wechat",
    sessionFormatId: String = "wechat-xlsx",
    sessionDefaultSelected: Boolean = true,
    sourceInputRef: String = "sess",
    duplicateStatus: com.unifiedledger.application.ImportDuplicateStatus? = null,
    sessionReviewMarker: String? = null,
    currencyPrecision: Int = 2,
): ImportReviewRow =
    ImportReviewRow(
        candidateId = ImportCandidateId(id),
        candidateKind = candidateKind,
        sourceInputRef = sourceInputRef,
        amountMinor = amountMinor,
        currencyCode = "CNY",
        currencyPrecision = currencyPrecision,
        occurredAt = "2026-12-16T02:00:00Z",
        directionToken = direction,
        statusToken = statusToken,
        fundingState = ImportFundingState.SETTLED,
        completeness = ImportCompleteness.VALID_COMPLETE,
        contentHash = "sha256:$id",
        candidateStatus = "pending_confirmation",
        requiresConfirmation = true,
        confidence = "high",
        duplicateStatus = duplicateStatus,
        paymentProfileVariant = null,
        paymentProfileAssetLegKindToken = null,
        paymentProfileCreditLegKindToken = null,
        sessionFormatId = sessionFormatId,
        sessionDefaultSelected = sessionDefaultSelected,
        sessionRecordOrdinal = 1,
        sessionReviewMarker = sessionReviewMarker,
        fundingRuleId = fundingRuleId,
        readableFields =
            ImportReadableFields(
                counterpartyText = counterparty,
                itemText = itemText,
                accountLinkKey = accountLinkKey,
            ),
    )

internal fun matchedTransferRouteProjection(
    foodLeafId: CategoryId,
    cashId: AccountId,
): ImportRouteProjection =
    ImportRouteProjection(
        sequence = 1,
        kind = ImportRouteKind.ORDINARY_EXPENSE,
        categoryId = foodLeafId.value,
        fundingAccountId = cashId.value,
        fromAccountId = null,
        toAccountId = null,
        reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY,
    )
