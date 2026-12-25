package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CounterpartyId as DomainCounterpartyId

/** Result of one explicit manual unknown-commit re-check. */
sealed interface DarkEntryRecheckResult {
    data object Confirmed : DarkEntryRecheckResult

    data object SnapshotConflict : DarkEntryRecheckResult

    data object Absent : DarkEntryRecheckResult

    data object Unavailable : DarkEntryRecheckResult

    data class Failed(
        val message: String,
    ) : DarkEntryRecheckResult
}

sealed interface DarkEntryRecheckOutcome {
    data object Idle : DarkEntryRecheckOutcome

    data object Busy : DarkEntryRecheckOutcome

    data object Confirmed : DarkEntryRecheckOutcome

    data object SnapshotConflict : DarkEntryRecheckOutcome

    data object Absent : DarkEntryRecheckOutcome

    data object Unavailable : DarkEntryRecheckOutcome

    data class Failed(
        val message: String,
    ) : DarkEntryRecheckOutcome
}

sealed interface DarkCounterpartyCreateResult {
    data class Created(
        val counterpartyId: DomainCounterpartyId,
        val name: String,
    ) : DarkCounterpartyCreateResult

    data class Failed(
        val message: String,
    ) : DarkCounterpartyCreateResult
}
