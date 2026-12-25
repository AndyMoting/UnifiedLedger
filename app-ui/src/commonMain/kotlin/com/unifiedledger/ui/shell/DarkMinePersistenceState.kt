package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.sync.Mutex

/** Draft/selection persistence guards and restore bookkeeping of [DarkMineController]. */
internal interface DarkMinePersistenceState {
    val draftEditVersions: MutableMap<ImportCandidateId, Long>
    val draftPersistLocks: MutableMap<ImportCandidateId, Mutex>
    var draftDirtyCandidateIds: Set<ImportCandidateId>
    val selectionEditVersions: MutableMap<ImportCandidateId, Long>
    val selectionPersistLocks: MutableMap<ImportCandidateId, Mutex>
    var selectionDirtyCandidateIds: Set<ImportCandidateId>
    val resolvedUnknownCandidateIds: MutableSet<ImportCandidateId>
    var pendingRestoreSnapshot: DarkMineSavedState?
}

internal class DarkMinePersistenceStateImpl : DarkMinePersistenceState {
    override val draftEditVersions = mutableMapOf<ImportCandidateId, Long>()
    override val draftPersistLocks = mutableMapOf<ImportCandidateId, Mutex>()
    override var draftDirtyCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
    override val selectionEditVersions = mutableMapOf<ImportCandidateId, Long>()
    override val selectionPersistLocks = mutableMapOf<ImportCandidateId, Mutex>()
    override var selectionDirtyCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())

    // Candidate ids whose Unknown was resolved/cleared on this controller; stale re-applications
    // of hoisted or saved state must never fill these ids back in.
    override val resolvedUnknownCandidateIds = mutableSetOf<ImportCandidateId>()
    override var pendingRestoreSnapshot: DarkMineSavedState? = null
}
