package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Per-candidate preview selection override persistence for [DarkMineController]. */
internal class DarkMineSelectionPersistence(
    private val state: DarkMineCoordinatorState,
) {
    suspend fun persistSelectionOverride(
        candidateId: ImportCandidateId,
        selectedOverride: Boolean? = null,
    ): Boolean =
        with(state) {
            val selected = selectedOverride ?: previewSelectionOverrides[candidateId] ?: (candidateId in selectedCandidateIds)
            val expectedVersion = selectionEditVersions[candidateId] ?: 0L
            persistSelectionOverrideAtVersion(candidateId, selected, expectedVersion)
        }

    private suspend fun persistSelectionOverrideAtVersion(
        candidateId: ImportCandidateId,
        selected: Boolean,
        expectedVersion: Long,
    ): Boolean {
        return with(state) {
            val currentGateway = gateway ?: return@with false
            val mutex = selectionPersistLocks.getOrPut(candidateId) { Mutex() }
            mutex.withLock {
                if (expectedVersion != (selectionEditVersions[candidateId] ?: 0L)) return@withLock false
                val item = draftPersistence.resolveItemForPersist(candidateId) ?: return@withLock false
                val saved =
                    try {
                        currentGateway.saveSessionSelectionOverride(item, selected)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                if (!saved) {
                    previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                } else if (expectedVersion == (selectionEditVersions[candidateId] ?: 0L)) {
                    selectionDirtyCandidateIds = selectionDirtyCandidateIds - candidateId
                }
                saved
            }
        }
    }

    suspend fun persistSelectionOverrides(
        candidateIds: Collection<ImportCandidateId>,
        selected: Boolean,
        expectedVersions: Map<ImportCandidateId, Long>? = null,
    ) {
        with(state) {
            val versions = expectedVersions ?: candidateIds.associateWith { selectionEditVersions[it] ?: 0L }
            for (candidateId in candidateIds) {
                persistSelectionOverrideAtVersion(candidateId, selected, versions[candidateId] ?: 0L)
            }
        }
    }

    suspend fun flushPendingSelectionOverrides(): Boolean =
        with(state) {
            val dirtyIds = selectionDirtyCandidateIds.toList()
            val versions = dirtyIds.associateWith { selectionEditVersions[it] ?: 0L }
            val selectedValues =
                dirtyIds.associateWith { candidateId ->
                    previewSelectionOverrides[candidateId] ?: (candidateId in selectedCandidateIds)
                }
            var allSaved = true
            for (candidateId in dirtyIds) {
                if (!persistSelectionOverrideAtVersion(candidateId, selectedValues.getValue(candidateId), versions.getValue(candidateId))) {
                    allSaved = false
                }
            }
            if (!allSaved) {
                previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
            } else {
                if (previewNotice == DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE) previewNotice = null
                if (importMessage == DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE) importMessage = null
            }
            allSaved
        }

    suspend fun persistVisibleSelectionOverrides() {
        with(state) {
            for (item in visiblePreviewItems) {
                persistSelectionOverride(item.candidateId)
            }
        }
    }
}
