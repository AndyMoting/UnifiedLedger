package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkMineController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarkMineConcurrencyTest : DarkMineTestFixtures() {
    @Test
    fun doubleTapSingleConfirmDuringSuspendedDraftFlushDispatchesOnce(): Unit =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(item())
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.selectCategory(candidateId, CategoryId("category-other"))

            val first = async { controller.confirmCandidate(controller.pendingItems.single()) }
            gateway.saveDraftStarted!!.await()
            assertTrue(candidateId in controller.confirmBusyIds)
            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(gateway.confirmCalls.isEmpty())

            gateway.saveDraftGate!!.complete(Unit)
            first.await()
            assertEquals(1, gateway.confirmCalls.size)
            assertTrue(controller.confirmBusyIds.isEmpty())
        }

    @Test
    fun doubleTapBatchConfirmDuringSuspendedDraftFlushDispatchesOnce(): Unit =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(item())
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results = emptyList(),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(candidateId), controller.selectedCandidateIds)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))

            val first = async { controller.confirmBatch() }
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.batchRunning)
            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())

            gateway.saveDraftGate!!.complete(Unit)
            first.await()
            assertEquals(1, gateway.confirmBatchCalls.size)
            assertFalse(controller.batchRunning)
        }

    @Test
    fun staleSelectAllDoesNotOverwriteANewerUncheck(): Unit =
        runBlocking {
            val firstId = ImportCandidateId("candidate-select-a")
            val secondId = ImportCandidateId("candidate-select-b")
            val firstItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val secondItem =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(listOf(firstItem, secondItem))
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            gateway.saveSelectionStarted = CompletableDeferred()
            gateway.saveSelectionGate = CompletableDeferred()
            gateway.saveSelectionGateCandidate = firstId

            val change = controller.selectAllPreview(true)
            assertEquals(setOf(firstId, secondId), change.candidateIds)
            val bulk = launch { controller.persistSelectionOverrides(change.candidateIds, change.selected) }
            gateway.saveSelectionStarted!!.await()

            controller.togglePreviewSelection(secondId)
            assertFalse(secondId in controller.selectedCandidateIds)
            val single = launch { controller.persistSelectionOverride(secondId) }

            gateway.saveSelectionGate!!.complete(Unit)
            bulk.join()
            single.join()

            assertFalse(gateway.savedSelectionCalls.any { it.first == secondId && it.second })
            assertEquals(false, gateway.savedSelectionCalls.last { it.first == secondId }.second)
        }

    @Test
    fun batchConfirmFlushRejectsConcurrentSelectionAndEditMutation(): Unit =
        runBlocking {
            val firstId = ImportCandidateId("cand-freeze-a")
            val secondId = ImportCandidateId("cand-freeze-b")
            val firstItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val secondItem =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(listOf(firstItem, secondItem))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results = emptyList(),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(firstId, secondId), controller.selectedCandidateIds)
            controller.selectPreviewCategory(firstId, CategoryId("category-other"))

            val job = launch { controller.confirmBatch() }
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.batchRunning)
            // Mutations attempted mid-flush must be rejected and must not expand the snapshot.
            controller.togglePreviewSelection(secondId)
            assertTrue(secondId in controller.selectedCandidateIds)
            controller.selectPreviewCategory(firstId, CategoryId("category-third"))
            assertEquals(CategoryId("category-other"), controller.decisionFor(firstId).categoryId)
            assertTrue(controller.selectAllPreview(false).candidateIds.isEmpty())
            controller.updatePreviewAssetLegAmount(firstId, "9.99")
            assertEquals("", controller.decisionFor(firstId).assetLegAmountText)

            gateway.saveDraftGate!!.complete(Unit)
            job.join()
            assertEquals(listOf(setOf(firstId, secondId)), gateway.confirmBatchCalls)
            assertFalse(controller.batchRunning)
        }

    @Test
    fun concurrentConfirmDuringSuspendedLeaveFlushBlocksLeaveAfterFlushReturns(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            assertTrue(controller.beginLeave())
            val leaveJob = async { controller.flushPreparedLeave() }
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.leavePending)

            // A concurrent confirm is rejected while leaving AND invalidates the pending leave.
            controller.confirmCandidate(pendingItem)
            assertTrue(gateway.confirmCalls.isEmpty())

            gateway.saveDraftGate!!.complete(Unit)
            assertFalse(leaveJob.await())
            assertFalse(controller.leavePending)
            assertTrue(gateway.confirmCalls.isEmpty())
        }
}
