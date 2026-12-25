package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkPreviewSelectionChange
import com.unifiedledger.ui.shell.darkMineSavedStateFromSaveable
import com.unifiedledger.ui.shell.darkMineSavedStateToSaveable
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarkMinePersistenceTest : DarkMineTestFixtures() {
    @Test
    fun batchActionsReturnAppliedIdsAndDraftSaveFailureKeepsDirtyStateForRetry() =
        runBlocking {
            val firstId = ImportCandidateId("cand-batch-assign-1")
            val secondId = ImportCandidateId("cand-batch-assign-2")
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val first =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                )
            val second =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            gateway.pendingResult =
                DarkImportPendingPageResult.Loaded(
                    items = listOf(first, second),
                    accounts = accounts,
                    expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                    incomeCategories = emptyList(),
                    nextAfterCandidateId = null,
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.toggleFilterUnlinkedAccounts()
            val appliedIds = controller.batchSelectPreviewAccount(accountId)
            assertEquals(setOf(firstId, secondId), appliedIds)
            controller.persistDecisionDrafts(appliedIds)
            assertEquals(setOf(firstId, secondId), gateway.savedDraftCalls.map { it.first }.toSet())

            gateway.saveDecisionDraftResult = false
            controller.selectPreviewCategory(firstId, CategoryId("category-other"))
            assertTrue(firstId in controller.draftDirtyCandidateIds)
            assertFalse(controller.persistDecisionDraft(firstId))
            assertTrue(firstId in controller.draftDirtyCandidateIds)
            assertTrue(controller.previewNotice?.contains("失败") == true)
            gateway.saveDecisionDraftResult = true
            assertTrue(controller.flushPendingDecisionDrafts())
            assertTrue(controller.draftDirtyCandidateIds.isEmpty())
            assertTrue(gateway.savedDraftCalls.last().first == firstId)

            // "仅未勾选" select-all reports the changed candidates and the target value.
            val selectGateway = DarkMineScriptedImportGateway()
            val selectItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            selectGateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            selectGateway.pendingResult = pendingPage(listOf(selectItem))
            val selectController = DarkMineController(selectGateway)
            selectController.beginImportSession(sessionInputRef, format.value)
            selectController.toggleFilterUnselected()
            val change = selectController.selectAllPreview(true)
            assertEquals(DarkPreviewSelectionChange(setOf(firstId), true), change)
            val clearChange = selectController.selectAllPreview(false)
            assertEquals(DarkPreviewSelectionChange(setOf(firstId), false), clearChange)
        }

    @Test
    fun draftFlushFailureBlocksLeaveSwitchIntakeAndConfirmWithRetryableMessage(): Unit =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(item())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-handle-2",
                )
            gateway.saveDecisionDraftResult = false
            val controller = DarkMineController(gateway)
            controller.load()
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            assertTrue(candidateId in controller.draftDirtyCandidateIds)

            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(gateway.confirmCalls.isEmpty())
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.itemMessages[candidateId]?.contains("暂存修改保存失败") == true)

            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())
            assertTrue(controller.batchMessage?.contains("暂存修改保存失败") == true)

            controller.beginImportSession("session-other", format.value)
            assertEquals(sessionInputRef, controller.activeSessionInputRef)
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.previewNotice?.contains("暂存修改保存失败") == true)

            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(sessionInputRef, controller.activeSessionInputRef)
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.importMessage?.contains("暂存修改保存失败") == true)
        }

    @Test
    fun dirtyDraftAndSelectionMissingFromPendingFlushViaFallbackLookup() =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            controller.togglePreviewSelection(candidateId)
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.hasUnsavedSelectionChanges)

            // Refresh drops the candidate from the current pending list.
            gateway.pendingResult = pendingPage(emptyList())
            controller.loadPending()
            assertTrue(controller.pendingItems.isEmpty())

            // Without a fallback row the dirty state stays retryable.
            assertFalse(controller.flushPendingChanges())
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.hasUnsavedSelectionChanges)

            // The independent lookup resolves the candidate so both saves can complete.
            gateway.flushLookup[candidateId] = pendingItem
            assertTrue(controller.flushPendingChanges())
            assertTrue(controller.draftDirtyCandidateIds.isEmpty())
            assertFalse(controller.hasUnsavedSelectionChanges)
            assertTrue(gateway.savedDraftCalls.any { it.first == candidateId })
            assertTrue(gateway.savedSelectionCalls.any { it.first == candidateId && !it.second })
        }

    @Test
    fun dirtyDraftMissingFromRefreshedPendingStaysDirtyAndSurvivesSaver(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            assertTrue(candidateId in controller.draftDirtyCandidateIds)

            val saved = controller.snapshotForSave()
            val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(saved))
            val dirtySnapshot = decoded.dirtyDrafts[candidateId]
            assertEquals(1L, dirtySnapshot?.editVersion)
            assertEquals(CategoryId("category-other"), dirtySnapshot?.decision?.categoryId)
            val restored = DarkMineController(gateway).apply { applySavedState(decoded) }
            restored.startOrRestore()
            assertTrue(candidateId in restored.draftDirtyCandidateIds)
            assertEquals(CategoryId("category-other"), restored.decisionFor(candidateId).categoryId)

            // A pagination refresh no longer carries the row: flush must fail and keep dirty state.
            gateway.pendingResult = pendingPage(emptyList())
            restored.loadPending()
            assertFalse(restored.flushPendingDecisionDrafts())
            assertTrue(candidateId in restored.draftDirtyCandidateIds)
            assertTrue(restored.previewNotice?.contains("暂存修改保存失败") == true)
            assertEquals(CategoryId("category-other"), restored.decisionFor(candidateId).categoryId)
        }

    @Test
    fun dirtySelectionSurvivesSaverAndBlocksSwitchUntilFlushed(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.togglePreviewSelection(candidateId)
            assertFalse(candidateId in controller.selectedCandidateIds)
            assertTrue(controller.hasUnsavedSelectionChanges)
            assertTrue(controller.hasUnsavedDraftChanges)

            val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(controller.snapshotForSave()))
            assertEquals(false, decoded.localSelectionOverrides[candidateId]?.selected)
            assertEquals(true, decoded.localSelectionOverrides[candidateId]?.dirty)

            val restored = DarkMineController(gateway).apply { applySavedState(decoded) }
            restored.startOrRestore()
            assertFalse(candidateId in restored.selectedCandidateIds)
            assertTrue(restored.hasUnsavedSelectionChanges)
            assertTrue(restored.hasUnsavedDraftChanges)

            gateway.saveSelectionOverrideResult = false
            restored.beginImportSession("session-other", format.value)
            assertEquals(sessionInputRef, restored.activeSessionInputRef)
            assertTrue(restored.hasUnsavedSelectionChanges)
            assertTrue(restored.previewNotice?.contains("勾选状态失败") == true)

            gateway.saveSelectionOverrideResult = true
            restored.beginImportSession("session-other", format.value)
            assertEquals("session-other", restored.activeSessionInputRef)
            assertTrue(gateway.savedSelectionCalls.any { it.first == candidateId && !it.second })
            assertFalse(restored.hasUnsavedSelectionChanges)
        }
}
