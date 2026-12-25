package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ImportBatchRouteSnapshot

internal data class DarkRouteTargetSnapshot(
    val routeKind: ImportRouteKind,
    val categoryId: CategoryId? = null,
    val fundingAccountId: AccountId? = null,
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val originalTransactionId: TransactionId? = null,
    val reviewFlags: String? = null,
    val inheritedCategoryId: String? = null,
)

internal data class DarkRouteUnknownSnapshot(
    val confirmRequestId: ImportRequestId,
    val routeRequestId: ImportRequestId?,
    val contentHash: String,
    val expectedRoute: DarkRouteTargetSnapshot?,
    val confirmedAtText: String,
    val savedRequest: ImportCandidateConfirmRequest,
)

internal fun darkRouteTargetSnapshotOf(
    request: ImportRouteRevisionRequest,
    inheritedCategoryId: String?,
): DarkRouteTargetSnapshot =
    DarkRouteTargetSnapshot(
        routeKind = request.routeKind,
        categoryId = request.categoryId,
        fundingAccountId = request.fundingAccountId,
        fromAccountId = request.fromAccountId,
        toAccountId = request.toAccountId,
        originalTransactionId = request.originalTransactionId,
        reviewFlags = request.reviewFlags,
        inheritedCategoryId = inheritedCategoryId,
    )

/**
 * Compares every route field the read projection exposes with the original request. The current
 * read model (`ImportRouteProjection`) does NOT expose a route request id, so a field match alone
 * can never prove the landed route came from the exact original request; callers must still fail
 * closed until a read model carries comparable request identity.
 */
internal fun darkRouteProjectionMatches(
    route: ImportRouteProjection,
    expected: DarkRouteTargetSnapshot?,
): Boolean {
    if (expected == null) return false
    return route.kind == expected.routeKind &&
        route.categoryId == expected.categoryId?.value &&
        route.fundingAccountId == expected.fundingAccountId?.value &&
        route.fromAccountId == expected.fromAccountId?.value &&
        route.toAccountId == expected.toAccountId?.value &&
        route.originalTransactionId == expected.originalTransactionId?.value &&
        route.reviewFlags == expected.reviewFlags &&
        (expected.inheritedCategoryId == null || route.inheritedCategoryId == expected.inheritedCategoryId)
}

internal sealed interface DarkConfirmRequestBuild {
    data class Ready(
        val request: ImportCandidateConfirmRequest,
    ) : DarkConfirmRequestBuild

    data class Failed(
        val message: String,
    ) : DarkConfirmRequestBuild
}

internal fun darkRouteSnapshotMatchesProjection(
    snapshot: ImportBatchRouteSnapshot,
    route: ImportRouteProjection,
): Boolean =
    snapshot.sequence == route.sequence &&
        snapshot.kind == route.kind &&
        snapshot.categoryId?.value == route.categoryId &&
        snapshot.fundingAccountId?.value == route.fundingAccountId &&
        snapshot.fromAccountId?.value == route.fromAccountId &&
        snapshot.toAccountId?.value == route.toAccountId &&
        snapshot.reviewFlags == route.reviewFlags &&
        snapshot.originalTransactionId == route.originalTransactionId &&
        snapshot.inheritedCategoryId == route.inheritedCategoryId
