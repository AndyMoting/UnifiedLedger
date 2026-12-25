package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateCommitPort
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDecisionSnapshot
import com.unifiedledger.application.ImportCandidateFormalizationInput
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportFormalCommit
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteRevisionCommitPort
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog

internal class FakeRouteCommitPort : ImportRouteRevisionCommitPort {
    val requests = mutableListOf<ImportRouteRevisionRequest>()
    var behavior: (ImportRouteRevisionRequest) -> ImportRouteRevisionResult = { ImportRouteRevisionResult.Accepted(1) }

    override fun commitRouteOnce(request: ImportRouteRevisionRequest): ImportRouteRevisionResult {
        requests += request
        return behavior(request)
    }
}

internal class FakeImportCommitPort : ImportCandidateCommitPort {
    val calls = mutableListOf<Pair<ImportRequestIdentity, ImportCandidateDecisionSnapshot>>()
    var behavior: (ImportRequestIdentity, ImportCandidateDecisionSnapshot) -> ImportCandidateDecisionResult = { identity, snapshot ->
        ImportCandidateDecisionResult.Accepted(
            receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
            returnedIds = emptyList(),
        )
    }

    override fun commitOnce(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        allocateIds: () -> ImportCommitIds,
        catalog: LedgerCatalog,
        createFormalTransaction: (input: ImportCandidateFormalizationInput, ids: ImportCommitIds) -> DomainResult<ImportFormalCommit>,
    ): ImportCandidateDecisionResult {
        calls += identity to snapshot
        return behavior(identity, snapshot)
    }

    override fun commitRejectOnce(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        allocateStatusId: () -> com.unifiedledger.application.ImportStatusHistoryId,
    ): ImportCandidateDecisionResult = error("unused")
}

internal class FakeShareImportSourcePort : ShareImportSourcePort {
    val retained = mutableMapOf<String, PickedImportFile>()
    val released = mutableListOf<String>()

    override fun take(deliveryId: String): PickedImportFile? = retained.remove(deliveryId)

    override fun release(deliveryId: String) {
        released += deliveryId
        retained.remove(deliveryId)
    }
}
