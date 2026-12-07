package com.unifiedledger.ui

import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.RequestId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * D-372 batch 7: JVM tests for [runImportSessionUndoCommit], the whole-batch undo run/land
 * pipeline extracted from the `P503App` composable (the [runBackupExport] precedent). Before this
 * extraction the composable's inline coroutine had no test, so removing the intent generation
 * discard, the current-generation discard, the landing hop or the determinate-outcome refresh all
 * left the suite green.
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
 * 4. a Created (and a NoChange) outcome fires the refresh exactly once, while a Rejected outcome
 *    lands its typed result and fires nothing;
 * 5. a cancellation is never presented as [ImportSessionUndoCommitLoad.Unknown]: it reaches the
 *    launcher untouched and lands nothing.
 *
 * The execute -> load mapping the pipeline's `leased` thunk used to inline is
 * [importSessionUndoCommitLoad], so the product rule (generation refusal, unwired use case,
 * throw -> Unknown, cancellation rethrow) is pinned directly by the helper tests below instead of
 * only through the host pipeline.
 *
 * Every test lets `runBlocking` wait for the pipeline's child launches instead of sleeping: a
 * landing/refresh that should happen is awaited through its own [CompletableDeferred] signal under
 * a generous [withTimeout] (a product change that stops landing fails the test instead of hanging
 * it), while one that must not happen is asserted after the structured wait — no fixed window
 * decides it.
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

    private val rejected =
        ImportSessionUndoCommitLoad.Result(
            ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.NOTHING_TO_UNDO),
        )

    // ------------------------------------------------------------------
    // The execute -> load mapping itself (one product rule per test).
    // ------------------------------------------------------------------

    @Test
    fun anUnadmittedGenerationYieldsNotRunWithoutInvokingTheCommit() {
        var invocations = 0
        val load =
            importSessionUndoCommitLoad(
                generationAdmits = false,
                execute = {
                    invocations += 1
                    ImportSessionUndoResult.Created(receipt)
                },
            )
        assertEquals(ImportSessionUndoCommitLoad.NotRun, load)
        assertEquals(0, invocations, "a generation that does not admit the request must never reach the use case")
    }

    @Test
    fun anUnwiredCommitYieldsNotRun() {
        assertEquals(
            ImportSessionUndoCommitLoad.NotRun,
            importSessionUndoCommitLoad(generationAdmits = true, execute = null),
        )
    }

    @Test
    fun aThrowingCommitMapsToUnknown() {
        // An escaped exception is NOT a typed rejection and NOT a NotRun: the outcome could not be
        // read, so nothing may be claimed about the ledger.
        assertEquals(
            ImportSessionUndoCommitLoad.Unknown,
            importSessionUndoCommitLoad(
                generationAdmits = true,
                execute = { throw IllegalStateException("injected commit failure") },
            ),
        )
    }

    @Test
    fun aCancelledCommitIsRethrownUntouched() {
        // Structured cancellation must pass through the mapping untouched: fabricating Unknown
        // here would present a cancelled coroutine as an unknown write.
        val cancelled =
            assertFailsWith<CancellationException> {
                importSessionUndoCommitLoad(
                    generationAdmits = true,
                    execute = { throw CancellationException("injected cancellation") },
                )
            }
        assertEquals("injected cancellation", cancelled.message)
    }

    @Test
    fun aSuccessfulCommitIsReturnedVerbatim() {
        // Created and NoChange are both determinate and must arrive exactly as the use case
        // returned them, not rewrapped or downgraded.
        assertEquals(
            created,
            importSessionUndoCommitLoad(
                generationAdmits = true,
                execute = { ImportSessionUndoResult.Created(receipt) },
            ),
        )
        assertEquals(
            noChange,
            importSessionUndoCommitLoad(
                generationAdmits = true,
                execute = { ImportSessionUndoResult.NoChange(receipt) },
            ),
        )
    }

    // ------------------------------------------------------------------
    // The host pipeline's five decisions.
    // ------------------------------------------------------------------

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
            // runBlocking waits for the pipeline's child launches, so a landing that must not
            // happen has had its full chance to happen by the time the block returns.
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
        }
        assertEquals(0, landedByStaleGeneration, "a result captured under a superseded generation must be discarded")
        assertEquals(0, determinedByStaleGeneration)
    }

    @Test
    fun aNotRunCommitLandsNotRunAndNeverRefreshesTheEffectiveSurface() {
        // The generation admitted the request but the use case was not invoked: the landing claims
        // no write, and NotRun is not a determinate outcome.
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
            assertEquals(ImportSessionUndoCommitLoad.NotRun, withTimeout(30_000) { landed.await() })
        }
        assertEquals(0, determined)
    }

    @Test
    fun anUnavailableLeaseLandsNotRunAndNeverRefreshesTheEffectiveSurface() {
        // NotReady: the lease itself never completed (the runtime was not Ready, the facade was
        // unwired, or a reopen won the race), so the landing is a NotRun that claims no write, and
        // nothing determinate exists to refresh. A Completed(NotRun) is covered above; this pins
        // the OTHER source of NotRun — [LeaseOutcome.NotReady] — which the pipeline maps in the
        // same landing arm.
        val landed = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var determined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.NotReady },
                isCurrentGeneration = { true },
                land = { landed.complete(it) },
                onDetermined = { determined += 1 },
            )
            assertEquals(ImportSessionUndoCommitLoad.NotRun, withTimeout(30_000) { landed.await() })
        }
        assertEquals(0, determined)
    }

    @Test
    fun aThrowingCommitIsLandedAsUnknownAndNeverRefreshesTheEffectiveSurface() {
        // The `leased` thunk's execute -> load mapping is importSessionUndoCommitLoad, the same
        // function the helper tests above pin directly. Here it is exercised through the pipeline:
        // a throwing commit lands the typed Unknown instead of stranding the surface, and Unknown
        // never triggers the created/no-change refresh.
        val landed = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var determined = 0
        val execute: () -> ImportSessionUndoResult = { throw IllegalStateException("injected commit failure") }
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = {
                    LeaseOutcome.Completed(
                        generation = 4,
                        value = importSessionUndoCommitLoad(generationAdmits = true, execute = execute),
                    )
                },
                isCurrentGeneration = { true },
                land = { landed.complete(it) },
                onDetermined = { determined += 1 },
            )
            assertEquals(ImportSessionUndoCommitLoad.Unknown, withTimeout(30_000) { landed.await() })
        }
        assertEquals(0, determined)
    }

    @Test
    fun aRejectedCommitLandsTheTypedResultAndNeverRefreshesTheEffectiveSurface() {
        // A typed rejection is a determinate LEDGER answer (nothing was written) but not a
        // determinate WRITE: the refresh exists for the effective surfaces, and a rejection moved
        // none of them. This pins the pipeline's outcome test: only Created/NoChange refresh, an
        // `is Result` widening would red here.
        val landed = CompletableDeferred<ImportSessionUndoCommitLoad>()
        var determined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, rejected) },
                isCurrentGeneration = { true },
                land = { landed.complete(it) },
                onDetermined = { determined += 1 },
            )
            assertEquals(rejected, withTimeout(30_000) { landed.await() })
        }
        assertEquals(0, determined)
    }

    @Test
    fun aDeterminateCommitRefreshesTheEffectiveSurfaceExactlyOnce() {
        // Created: the batch was voided — the effective surfaces and the scoped list must follow.
        val createdLanding = CompletableDeferred<ImportSessionUndoCommitLoad>()
        val createdRefreshed = CompletableDeferred<Unit>()
        var createdDetermined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, created) },
                isCurrentGeneration = { true },
                // land records the load WITHOUT dispatching it: that is exactly the landing-
                // admission-refused path (the round moved on, so the outcome is not presented).
                // The write already landed, so the refresh must still fire — the two decisions are
                // independent, and this test pins the refresh half.
                land = { createdLanding.complete(it) },
                onDetermined = {
                    createdDetermined += 1
                    createdRefreshed.complete(Unit)
                },
            )
            assertEquals(created, withTimeout(30_000) { createdLanding.await() })
            // The refresh runs immediately after the landing on the same hop; its own signal is
            // what tells us that hop has run — no fixed window, no polling.
            withTimeout(30_000) { createdRefreshed.await() }
        }
        assertEquals(1, createdDetermined, "a Created outcome must fire the refresh exactly once")

        // NoChange: a replay of an already-voided batch is equally determinate.
        val noChangeLanding = CompletableDeferred<ImportSessionUndoCommitLoad>()
        val noChangeRefreshed = CompletableDeferred<Unit>()
        var noChangeDetermined = 0
        runBlocking {
            runImportSessionUndoCommit(
                scope = this,
                intentGeneration = 4,
                leased = { LeaseOutcome.Completed(4, noChange) },
                isCurrentGeneration = { true },
                land = { noChangeLanding.complete(it) },
                onDetermined = {
                    noChangeDetermined += 1
                    noChangeRefreshed.complete(Unit)
                },
            )
            assertEquals(noChange, withTimeout(30_000) { noChangeLanding.await() })
            withTimeout(30_000) { noChangeRefreshed.await() }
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
        }
        assertTrue(landed.isEmpty(), "a cancelled commit must not land anything, landed $landed")
        assertEquals(0, determined)
    }
}
