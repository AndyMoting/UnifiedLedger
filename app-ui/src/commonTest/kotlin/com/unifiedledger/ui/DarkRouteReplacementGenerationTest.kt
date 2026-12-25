package com.unifiedledger.ui

import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.ui.shell.DARK_IMPORT_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_UNKNOWN_SAFETY_WARNING
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementExecutionResult
import com.unifiedledger.ui.shell.DarkRouteReplacementPreviewResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkRouteReplacementGenerationTest {
    @Test
    fun runtimeGenerationMismatchIsStalePreviewBeforeDispatchAndPostDispatchStaysUnknown() =
        runBlocking<Unit> {
            val gateway = DarkRouteScriptedGateway()
            gateway.currentGeneration = 1
            gateway.previewResult = darkRouteTransferPreviewResult(previewGeneration = 1)
            val controller = DarkRouteReplacementController(gateway)
            controller.loadPreview(darkRouteTransactionId)
            assertEquals(1, controller.previewGeneration)
            assertTrue(controller.entryVisible)

            gateway.currentGeneration = 2
            controller.selectTransferAccount(darkRouteOtherAccount)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(darkRouteTransferReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()

            // Pre-dispatch mismatch: proven zero-write stale preview, NOT permanent Unknown.
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertTrue(controller.stale)
            assertEquals(RouteReplacementNotice.GraphChanged, controller.notice)
            assertTrue(controller.canDismiss)
            assertFalse(controller.canConfirm)
            assertFalse(controller.canRecheck)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
            assertEquals(listOf<Int?>(1), gateway.generationRejectedExecutions)
            assertNull(controller.commitDiagnostic)

            // A fresh preview on the current generation reloads and permits a new explicit confirm.
            gateway.previewResult = darkRouteTransferPreviewResult(previewGeneration = 2)
            controller.loadPreview(darkRouteTransactionId)
            assertFalse(controller.stale)
            assertNull(controller.notice)
            controller.selectTransferAccount(darkRouteOtherAccount)
            assertTrue(controller.canConfirm)
            controller.confirmReplacement()
            assertEquals(darkRouteTransferReceipt("route-req-2"), controller.receipt)
            assertEquals(1, gateway.executeCalls.size)

            // Post-dispatch generation change: write was already dispatched, so it stays Unknown.
            val postGateway = DarkRouteScriptedGateway()
            val replaced = mutableListOf<Int>()
            postGateway.currentGeneration = 1
            postGateway.previewResult = darkRouteTransferPreviewResult(previewGeneration = 1)
            val postController =
                DarkRouteReplacementController(postGateway, onReplaced = { replaced += 1 })
            postController.loadPreview(darkRouteTransactionId)
            postController.selectTransferAccount(darkRouteOtherAccount)
            postGateway.executeHandler = { request ->
                postGateway.currentGeneration = 2
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(darkRouteTransferReceipt(request.identity.requestId.value)),
                )
            }
            postController.confirmReplacement()

            val frozen = postController.retainedRequest
            assertNotNull(frozen)
            assertTrue(postController.submitUnknown)
            assertFalse(postController.canDismiss)
            assertFalse(postController.canConfirm)
            assertTrue(postController.canRecheck)
            assertTrue(postController.entryVisible)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, postController.commitMessage)
            assertEquals(DARK_IMPORT_GENERATION_CHANGED_MESSAGE, postController.commitDiagnostic)
            assertTrue(replaced.isEmpty())
            assertNull(postController.receipt)
            assertEquals(1, postGateway.requestIdCalls)
            assertEquals(1, postGateway.executeCalls.size)

            // Recheck on the SAME ledger identity works despite the old preview generation.
            postGateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1"))
            }
            postController.recheckReplacement()
            assertFalse(postController.submitUnknown)
            assertTrue(postController.canDismiss)
            assertEquals(darkRouteTransferReceipt("route-req-1"), postController.receipt)
            assertEquals(listOf(1), replaced)
            assertEquals(listOf(frozen), postGateway.recheckCalls)
            assertEquals(1, postGateway.requestIdCalls)

            // A preview read on generation 1 that lands after the runtime moved to generation 2 is
            // discarded as an invalid read rather than shown or used for a commit.
            val staleGateway = DarkRouteScriptedGateway()
            staleGateway.currentGeneration = 2
            staleGateway.previewResult = darkRouteTransferPreviewResult(previewGeneration = 1)
            val staleController = DarkRouteReplacementController(staleGateway)
            staleController.loadPreview(darkRouteTransactionId)
            assertFalse(staleController.entryVisible)
            val invalid = staleController.previewOutcome as DarkRouteReplacementPreviewResult.InvalidRead
            assertEquals(DARK_IMPORT_GENERATION_CHANGED_MESSAGE, invalid.message)
            assertFalse(staleController.canConfirm)
        }
}
