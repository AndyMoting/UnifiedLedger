package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.shell.DarkImportBatchOutcome
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.darkPreviewFooterAction
import com.unifiedledger.ui.shell.darkPreviewIsCompletionFooter
import com.unifiedledger.ui.shell.darkPreviewShouldAutoScrollOnBatchCompletion
import com.unifiedledger.ui.shell.darkPreviewShowFilterAndBatchControls
import com.unifiedledger.ui.shell.darkPreviewShowResultCardOpenLedgerAction
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkMineBatchCompletionTest : DarkMineTestFixtures() {
    @Test
    fun skippedBatchItemStaysSelectedWithItsFeedback() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val batchItem = ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-1"))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Skipped("IMPORT_BATCH_DECISION_INCOMPLETE"),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertTrue(candidateId in controller.selectedCandidateIds)

            controller.confirmBatch()

            assertTrue(candidateId in controller.selectedCandidateIds)
            assertTrue(controller.pendingItems.any { it.candidateId == candidateId })
            assertNull(controller.batchLatestConfirmedMonth)
        }

    @Test
    fun batchConfirmCompletionSwitchesFooterToOpenLedgerMonth() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val batchItem = ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-1"))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-1")),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertTrue(candidateId in controller.selectedCandidateIds)

            controller.confirmBatch()

            assertEquals(1, controller.batchSummary?.confirmed)
            assertTrue(controller.pendingItems.isEmpty())
            assertTrue(controller.selectedCandidateIds.isEmpty())
            assertEquals(YearMonth(2026, 3), controller.batchLatestConfirmedMonth)
            val action =
                darkPreviewFooterAction(
                    batchRunning = controller.batchRunning,
                    previewLoading = controller.previewLoading,
                    batchUnknownPending = controller.batchUnknownItem != null,
                    selectedCount = controller.selectedCandidateIds.size,
                    visibleSelectableCount = controller.visiblePreviewItems.count { it.selectable },
                    batchConfirmed = controller.batchSummary?.confirmed ?: 0,
                    latestConfirmedMonth = controller.batchLatestConfirmedMonth,
                )
            assertTrue(action.completion)
            assertTrue(action.enabled)
            assertEquals("查看账本（2026年3月）", action.text)
            assertEquals(YearMonth(2026, 3), action.openMonth)
        }

    @Test
    fun batchConfirmReportsProgressToControllerAndResetsProgressState() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results = emptyList(),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            gateway.progressToReport = 5 to 10
            val controller = DarkMineController(gateway)
            gateway.onProgressStateProbe = { controller.batchProgressDone to controller.batchProgressTotal }

            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmBatch()

            assertEquals(5 to 10, gateway.observedProgressState)
            assertEquals(0, controller.batchProgressDone)
            assertEquals(0, controller.batchProgressTotal)
        }

    @Test
    fun resultCardHidesDuplicateOpenLedgerButtonWhenFooterAlreadyCompletes() {
        val month = YearMonth(2026, 3)
        assertTrue(darkPreviewIsCompletionFooter(batchRunning = false, batchConfirmed = 2, visibleSelectableCount = 0))
        assertFalse(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = true,
                batchConfirmed = 2,
                latestConfirmedMonth = month,
            ),
        )
        assertTrue(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = false,
                batchConfirmed = 2,
                latestConfirmedMonth = month,
            ),
        )
        assertFalse(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = false,
                batchConfirmed = 0,
                latestConfirmedMonth = month,
            ),
        )
        assertFalse(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = false,
                batchConfirmed = 2,
                latestConfirmedMonth = null,
            ),
        )
    }

    @Test
    fun filterAndBatchControlsHideWhileBatchRunningOrAfterAllSelectableConfirmed() {
        assertTrue(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 0, selectableCount = 3))
        assertTrue(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 0, selectableCount = 0))
        assertTrue(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 2, selectableCount = 1))
        assertFalse(darkPreviewShowFilterAndBatchControls(batchRunning = true, batchConfirmed = 0, selectableCount = 3))
        assertFalse(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 2, selectableCount = 0))
    }

    @Test
    fun partialBatchPopulatesPreviewNoticeAndAdvancesCompletionVersion() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val confirmedId = ImportCandidateId("candidate-partial-confirmed")
            val skippedId = ImportCandidateId("candidate-partial-skipped")
            gateway.pendingResult =
                pendingPage(
                    listOf(
                        item(candidateId = confirmedId, reviewRow = row(candidateId = confirmedId)),
                        item(candidateId = skippedId, reviewRow = row(candidateId = skippedId)),
                    ),
                )
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = ImportBatchItem(confirmedId, ImportRequestId("req-1")),
                                outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-partial-1")),
                            ),
                            DarkImportBatchOutcome(
                                item = ImportBatchItem(skippedId, ImportRequestId("req-2")),
                                outcome = ImportBatchItemOutcome.Skipped("IMPORT_BATCH_DECISION_INCOMPLETE"),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val controller = DarkMineController(gateway)
            assertEquals(0L, controller.batchCompletionVersion)

            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmBatch()

            assertEquals(1L, controller.batchCompletionVersion)
            assertEquals("已入账 1 · 跳过 1 · 拒绝 0 · 未知 0", controller.previewNotice)
            assertEquals(skippedId, controller.pendingItems.single().candidateId)
            assertTrue(skippedId in controller.selectedCandidateIds)

            // The completion counter keeps advancing monotonically for a follow-up partial batch.
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = ImportBatchItem(skippedId, ImportRequestId("req-3")),
                                outcome = ImportBatchItemOutcome.Rejected("SPINE_IMPORT_REJECTED"),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:01:00Z",
                )
            controller.confirmBatch()

            assertEquals(2L, controller.batchCompletionVersion)
            assertEquals("已入账 0 · 跳过 0 · 拒绝 1 · 未知 0", controller.previewNotice)

            // Initial composition/restore (previous == current) never auto-scrolls.
            assertFalse(
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = 0,
                    currentVersion = 0,
                    hasBatchSummary = true,
                ),
            )
            assertTrue(
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = 0,
                    currentVersion = 1,
                    hasBatchSummary = true,
                ),
            )
            assertFalse(
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = 0,
                    currentVersion = 1,
                    hasBatchSummary = false,
                ),
            )
        }
}
