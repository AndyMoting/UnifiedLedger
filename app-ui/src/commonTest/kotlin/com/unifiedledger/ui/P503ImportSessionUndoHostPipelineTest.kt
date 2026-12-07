package com.unifiedledger.ui

import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.RequestId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * D-372 batch 7 / QR-07: JVM tests for [runImportSessionUndoCommit], the whole-batch undo
 * run/land pipeline extracted from the `P503App` composable (the [runBackupExport] precedent).
 * Before this extraction the composable's inline coroutine had no test, so removing the intent
 * generation discard, the current-generation discard, the landing hop or the determinate-outcome
 * refresh all left the suite green.
 *
 * The tests drive the real function with an injected `leased` thunk and recording collaborators,
 * asserting each of its five decisions:
 *
 * 1. an outcome captured under another intent generation, or under a generation that is no
 *    longer current, is DISCARDED (both guards);
 * 2. a lease that did not complete lands [ImportSessionUndoCommitLoad.NotRun] and never fires
 *    the determinate-outcome refresh;
 * 3. a throwing commit is landed as [ImportSessionUndoCommitLoad.Unknown] instead of stranding the
 *    surface, and an unknown outcome never fires the refresh;
 * 4. a Created (and a NoChange) outcome fires the refresh exactly once;
 * 5. a cancellation is never presented as [ImportSessionUndoCommitLoad.Unknown]: it reaches the
 *    launcher untouched and lands nothing.
 */
class P503ImportSessionUndoHostPipelineTest {
    private val receipt =
        ImportSessionUndoReceipt(
            requestId = RequestId("undo-request-1"),
            voidedTransactionIds = listOf("transaction-a"),
            createdAt = Instant.parse("2026-12-07T00:00:00Z"),
        )

    private val created = ImportSessionUndoCommitLoad.Result(ImportSessionUndoResult.Created(receipt))

    private val noChange = ImportSessionUndoCommitLoad.Result(ImportSessionUndoResult.NoChange(receipt))

    /** Lets launched work settle without waiting for a landing that must not happen. */
    private suspend fun settle() {
        withTimeoutOrNull(500) {
            while (true) {
                delay(10)
            }
        }
    }

    @Test
    fun aSupersededGenerationDiscardsTheResult() {
        // (a) The outcome belongs to another graph than the generation the click observed: the
        // frozen request was authorized for the clicked graph only.
        var landedByIntentMismatch = 0
        var determinedByIntentMismatch = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(5, created) },
                isCurrentGeneration = { true },
                land = { landedByIntentMismatch += 1 },
                onDetermined = { determinedByIntentMismatch += 1 },
            )
            settle()
        }
        assertEquals(0, landedByIntentMismatch, "an outcome from another graph must not land")
        assertEquals(0, determinedByIntentMismatch, "a discarded outcome must not refresh the surfaces")

        // (b) The outcome carries the intent generation, but that graph has since been superseded
        // (the runtime was reopened): its result must not be presented.
        var landedByStaleGeneration = 0
        var determinedByStaleGeneration = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, created) },
                isCurrentGeneration = { false },
                land = { landedByStaleGeneration += 1 },
                onDetermined = { determinedByStaleGeneration += 1 },
            )
            settle()
        }
        assertEquals(0, landedByStaleGeneration, "a result captured under a superseded generation must be discarded")
        assertEquals(0, determinedByStaleGeneration)
    }

    @Test
    fun aNotRunCommitLandsNotRunAndNeverRefreshesTheEffectiveSurface() {
        // The lease was never acquired (or the use case was not invoked): the landing claims no
        // write, and NotRun is not a determinate outcome.
        val landed = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var determined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, ImportSessionUndoCommitLoad.NotRun) },
                isCurrentGeneration = { true },
                land = { landed.complete(it) },
                onDetermined = { determined += 1 },
            )
            assertEquals(ImportSessionUndoCommitLoad.NotRun, withTimeoutOrNull(30_000) { landed.await() })
        }
        assertEquals(0, determined)
    }

    @Test
    fun aThrowingCommitIsLandedAsUnknownAndNeverRefreshesTheEffectiveSurface() {
        // The composable's `leased` thunk owns the execute -> Unknown mapping (it rethrows a
        // cancellation untouched). This mirrors that thunk because the facade it needs has no JVM
        // harness; the assertion pins that the pipeline lands the typed Unknown instead of
        // stranding the surface, and that Unknown never triggers the created/no-change refresh.
        val landed = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var determined = 0
        val execute: () -> ImportSessionUndoResult = { throw IllegalStateException("injected commit failure") }
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = {
                    val load =
                        try {
                            ImportSessionUndoCommitLoad.Result(execute())
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            ImportSessionUndoCommitLoad.Unknown
                        }
                    LeaseOutcome.Completed(4, load)
                },
                isCurrentGeneration = { true },
                land = { landed.complete(it) },
                onDetermined = { determined += 1 },
            )
            assertEquals(ImportSessionUndoCommitLoad.Unknown, withTimeoutOrNull(30_000) { landed.await() })
        }
        assertEquals(0, determined)
    }

    @Test
    fun aDeterminateCommitRefreshesTheEffectiveSurfaceExactlyOnce() {
        // Created: the batch was voided — the effective surfaces and the scoped list must follow.
        val createdLanding = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var createdDetermined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, created) },
                isCurrentGeneration = { true },
                land = { createdLanding.complete(it) },
                onDetermined = { createdDetermined += 1 },
            )
            assertEquals(created, withTimeoutOrNull(30_000) { createdLanding.await() })
            // The refresh runs immediately after the landing on the same hop; wait for it so the
            // count is not read before the landing coroutine gets there.
            withTimeoutOrNull(30_000) {
                while (createdDetermined == 0) {
                    delay(10)
                }
            }
        }
        assertEquals(1, createdDetermined, "a Created outcome must fire the refresh exactly once")

        // NoChange: a replay of an already-voided batch is equally determinate.
        val noChangeLanding = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var noChangeDetermined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, noChange) },
                isCurrentGeneration = { true },
                land = { noChangeLanding.complete(it) },
                onDetermined = { noChangeDetermined += 1 },
            )
            assertEquals(noChange, withTimeoutOrNull(30_000) { noChangeLanding.await() })
            withTimeoutOrNull(30_000) {
                while (noChangeDetermined == 0) {
                    delay(10)
                }
            }
        }
        assertEquals(1, noChangeDetermined, "a NoChange outcome must fire the refresh exactly once")
    }

    @Test
    fun aCancelledCommitIsNeverPresentedAsUnknown() {
        // Structured cancellation must reach the launcher untouched: nothing lands, and in
        // particular no fabricated Unknown is dispatched (which would strand the round).
        val landed = mutableListOf<ImportSessionUndoCommitLoad>()
        var determined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { throw CancellationException("injected cancellation") },
                isCurrentGeneration = { true },
                land = { landed += it },
                onDetermined = { determined += 1 },
            )
            settle()
        }
        assertTrue(landed.isEmpty(), "a cancelled commit must not land anything, landed $landed")
        assertEquals(0, determined)
    }
}
