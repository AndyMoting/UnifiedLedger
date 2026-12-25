package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.ImportBatchUnknownPhase
import com.unifiedledger.ui.ImportDecisionDraft

internal fun darkEncodeBatchItem(item: ImportBatchItem): String {
    val route = item.route
    val draft = item.draft ?: ImportDecisionDraft()
    return darkJoinFields(
        listOf(
            item.candidateId.value,
            item.requestId.value,
            if (route != null) "1" else "0",
            route?.sequence?.toString().orEmpty(),
            route?.kind?.name.orEmpty(),
            route?.categoryId?.value.orEmpty(),
            route?.fundingAccountId?.value.orEmpty(),
            route?.fromAccountId?.value.orEmpty(),
            route?.toAccountId?.value.orEmpty(),
            route?.reviewFlags.orEmpty(),
            route?.originalTransactionId.orEmpty(),
            route?.inheritedCategoryId.orEmpty(),
            draft.categoryId?.value.orEmpty(),
            draft.fundingAccountId?.value.orEmpty(),
            draft.fromAccountId?.value.orEmpty(),
            draft.toAccountId?.value.orEmpty(),
            draft.creditLiabilityAccountId?.value.orEmpty(),
            draft.originalTransactionId?.value.orEmpty(),
            draft.assetAccountId?.value.orEmpty(),
            draft.assetLegAmountText,
            draft.creditLegAmountText,
            draft.confirmedAtText,
            item.expectedContentHash.orEmpty(),
            if (item.rowPresentAtAuthorization) "1" else "0",
            item.routeRequestId?.value.orEmpty(),
            item.mixedTargetPrecision?.toString().orEmpty(),
            item.unknownPhase?.name.orEmpty(),
        ),
    )
}

internal fun darkDecodeBatchItem(value: String): ImportBatchItem? {
    if (value.isEmpty()) return null
    val fields = darkSplitFields(value)
    if (fields.size != 26 && fields.size != 27) return null
    val route =
        if (fields[2] == "1") {
            val kind = ImportRouteKind.entries.firstOrNull { it.name == fields[4] } ?: return null
            val sequence = fields[3].toIntOrNull() ?: return null
            ImportBatchRouteSnapshot(
                sequence = sequence,
                kind = kind,
                categoryId = fields[5].takeIf { it.isNotEmpty() }?.let(::CategoryId),
                fundingAccountId = fields[6].takeIf { it.isNotEmpty() }?.let(::AccountId),
                fromAccountId = fields[7].takeIf { it.isNotEmpty() }?.let(::AccountId),
                toAccountId = fields[8].takeIf { it.isNotEmpty() }?.let(::AccountId),
                reviewFlags = fields[9].takeIf { it.isNotEmpty() },
                originalTransactionId = fields[10].takeIf { it.isNotEmpty() },
                inheritedCategoryId = fields[11].takeIf { it.isNotEmpty() },
            )
        } else {
            null
        }
    val unknownPhase =
        if (fields.size == 27) {
            fields[26].takeIf { it.isNotEmpty() }?.let { name ->
                ImportBatchUnknownPhase.entries.firstOrNull { it.name == name }
            }
        } else {
            // Older saved snapshots carry no phase proof: keep it null so replay fails closed.
            null
        }
    return try {
        ImportBatchItem(
            candidateId = ImportCandidateId(fields[0]),
            requestId = ImportRequestId(fields[1]),
            route = route,
            draft =
                ImportDecisionDraft(
                    categoryId = fields[12].takeIf { it.isNotEmpty() }?.let(::CategoryId),
                    fundingAccountId = fields[13].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    fromAccountId = fields[14].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    toAccountId = fields[15].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    creditLiabilityAccountId = fields[16].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    originalTransactionId = fields[17].takeIf { it.isNotEmpty() }?.let(::TransactionId),
                    assetAccountId = fields[18].takeIf { it.isNotEmpty() }?.let(::AccountId),
                    assetLegAmountText = fields[19],
                    creditLegAmountText = fields[20],
                    confirmedAtText = fields[21],
                ),
            expectedContentHash = fields[22].takeIf { it.isNotEmpty() },
            rowPresentAtAuthorization = fields[23] == "1",
            routeRequestId = fields[24].takeIf { it.isNotEmpty() }?.let(::ImportRequestId),
            mixedTargetPrecision = fields[25].toIntOrNull(),
            unknownPhase = unknownPhase,
        )
    } catch (_: Exception) {
        null
    }
}
