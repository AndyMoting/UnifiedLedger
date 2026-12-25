package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 300ms debounced draft persistence scheduler owned by [DarkMineScreen]. */
internal class DarkMineDraftPersistScheduler(
    private val scope: CoroutineScope,
    private val jobs: MutableMap<ImportCandidateId, Job>,
) {
    fun schedule(
        controller: DarkMineController,
        candidateId: ImportCandidateId,
    ) {
        if (controller.batchRunning) return
        jobs.remove(candidateId)?.cancel()
        jobs[candidateId] =
            scope.launch {
                delay(300)
                controller.persistDecisionDraft(candidateId)
            }
    }
}

/** Per-candidate decision draft persistence for [DarkMineController]. */
internal class DarkMineDraftPersistence(
    private val state: DarkMineCoordinatorState,
) {
    /**
     * M-04: resolves the candidate item for persistence from the current pending page, falling
     * back to the gateway lookup for a dirty row that paged out or was filtered from the DB list.
     */
    suspend fun resolveItemForPersist(candidateId: ImportCandidateId): DarkImportCandidateItem? =
        with(state) {
            pendingItems.firstOrNull { it.candidateId == candidateId }?.let { return@with it }
            val currentGateway = gateway ?: return@with null
            try {
                currentGateway.loadCandidateForFlush(
                    sessionInputRef = activeSessionInputRef ?: pendingSessionInputRef,
                    formatId = activeSessionFormatId,
                    candidateId = candidateId,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    suspend fun persistDecisionDraft(candidateId: ImportCandidateId): Boolean {
        return with(state) {
            val currentGateway = gateway ?: return@with false
            val version = draftEditVersions[candidateId] ?: 0L
            val decision = decisionFor(candidateId)
            val mutex = draftPersistLocks.getOrPut(candidateId) { Mutex() }
            mutex.withLock {
                if (version != (draftEditVersions[candidateId] ?: 0L)) return@withLock false
                val item = resolveItemForPersist(candidateId) ?: return@withLock false
                val saved =
                    try {
                        currentGateway.saveDecisionDraft(item, decision)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                if (saved) {
                    if (version == (draftEditVersions[candidateId] ?: 0L)) {
                        draftDirtyCandidateIds = draftDirtyCandidateIds - candidateId
                        true
                    } else {
                        // A newer edit landed while the write was in flight; keep it dirty and report
                        // not-saved so dependent actions retry instead of dispatching stale data.
                        draftDirtyCandidateIds = draftDirtyCandidateIds + candidateId
                        false
                    }
                } else {
                    draftDirtyCandidateIds = draftDirtyCandidateIds + candidateId
                    previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    false
                }
            }
        }
    }

    suspend fun persistDecisionDrafts(candidateIds: Collection<ImportCandidateId>) {
        with(state) {
            for (candidateId in candidateIds) {
                persistDecisionDraft(candidateId)
            }
        }
    }

    suspend fun flushPendingDecisionDrafts(): Boolean =
        with(state) {
            var allSaved = true
            for (candidateId in draftDirtyCandidateIds.toList()) {
                if (!persistDecisionDraft(candidateId)) allSaved = false
            }
            if (!allSaved) {
                previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                if (step == DarkMineStep.ENTRY) importMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
            } else {
                if (previewNotice == DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE) previewNotice = null
                if (importMessage == DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE) importMessage = null
            }
            allSaved
        }

    suspend fun flushPendingChanges(): Boolean =
        with(state) {
            val draftsSaved = flushPendingDecisionDrafts()
            val selectionSaved = selectionPersistence.flushPendingSelectionOverrides()
            draftsSaved && selectionSaved
        }
}
