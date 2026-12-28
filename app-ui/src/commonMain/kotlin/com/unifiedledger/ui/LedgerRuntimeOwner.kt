@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package com.unifiedledger.ui

import com.unifiedledger.application.BindReconciliationEvidence
import com.unifiedledger.application.ConfirmReconciliationLink
import com.unifiedledger.application.ImportIntakeSessionIdentity
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.P801AccountReconciliationReadPort
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.ParseManualExpenseOccurredAt
import com.unifiedledger.application.ProposeReconciliationCandidates
import com.unifiedledger.application.QuerySearchPage
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.WidgetMonthlySnapshot
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.YearMonth
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt

/*
 * P7-06 06.1 (D-176; spec `docs/specs/archive/2026-09-24-p7-06-stable-storage-runtime-owner-design.md`
 * section 4): the single runtime owner of the active ledger graph. It holds at most one graph
 * (generation), hands out operation leases to every piece of business work, supports
 * `quiesce -> close -> reopen`, and fails closed instead of ever silently creating an empty
 * database.
 *
 * Concurrency (spec section 4.2, P2-5): an owner-internal [Mutex] guards the state transitions
 * and the in-flight lease accounting, and atomic fields carry the lock-free snapshot reads
 * ([state], [activeGeneration], the lease count). `kotlinx.coroutines.sync` rides the coroutines
 * core artifact already on the compile classpath (transitively via compose.runtime /
 * sqldelight); this adds no dependency and no version catalog entry.
 *
 * Non-blocking acquisition (spec section 4.2): [acquireLease] is non-suspend and never waits —
 * it takes the mutex with `tryLock`, so a caller on the UI thread receives a typed
 * [LeaseAcquireResult.RuntimeNotReady] instead of blocking when a transition is in progress.
 */

/** The process-internal, monotonically increasing generation (spec section 4.4). */
typealias Generation = Int

/** The owner's internal state (spec section 5.2, the minimal 06.1 chain plus the 06.D skeletons). */
enum class LedgerRuntimeState {
    /** Resolving the stable-storage host location and plan (section 5.1 step 1-2). */
    ResolvingStorage,

    /** Selecting the active generation from the pointer (section 5.1 step 3). */
    SelectingGeneration,

    /** Opening the selected generation and authoritative-reading it back (step 4). */
    Opening,

    /** The graph is open and leases may be acquired (step 5). */
    Ready,

    /** Rejecting new leases and waiting for in-flight leases to drain (section 4.2). */
    Quiescing,

    /** Closing the active graph (section 4.2). */
    Closing,

    /** Reopening after a close (section 4.2). */
    Reopening,

    /** No active graph after an explicit close; a [LedgerRuntimeOwner.reopen] can follow. */
    Closed,

    /** Fail-closed: no graph is exposed and no lease can be acquired. */
    StartupError,
}

/** The generation a [LedgerRuntimeOwner.reopen] should target (spec section 4.2). */
sealed interface GenerationSelection {
    /** Reopen the generation named by the on-disk active pointer (the default). */
    data object ActivePointer : GenerationSelection

    /**
     * Reopen the explicitly named on-disk generation — the confirm switch's step-8 reopen
     * (P7-06 06.D; `ConfirmBackupRestore.kt` step 8). This is production-reachable: both
     * composition roots run the confirm switch, whose step 8 reopens the generation it just staged
     * and published by name (through [openExplicitGeneration]) instead of through the pointer, so
     * the startup sequence's switch-journal gate cannot consume the flow's own live `switched`
     * journal (see [openGenerationForSelection]). The spec's frozen step-8 list still names
     * `reopen(ActivePointer)`; 06.D's P1 fix establishes that the pointer route re-enters the
     * journal gate and rolls the switch back, so step 8 must select the generation explicitly.
     */
    data class Explicit(
        val generation: Int,
    ) : GenerationSelection
}

/**
 * P7-06 06.D (D-182; spec `docs/specs/archive/2026-09-26-p7-06-restore-confirm-switch-design.md` section 3
 * step 8, sections 3.8/3.9): dispatches one [LedgerRuntimeOwner] open request to the matching
 * opener. The two composition roots wire their owner through this function so BOTH honour
 * [GenerationSelection.Explicit] identically instead of silently ignoring the selection.
 *
 * [GenerationSelection.ActivePointer] runs the full startup sequence ([openActivePointer]): the
 * on-disk pointer decides, and the switch-journal gate stays live, so a crashed session's
 * `prepared`/`switched` journal still rolls back at startup (container-format spec section 5.3).
 * Startup, the section 3.10 restoration reopen and the section 3.8 rollback reopen all use it.
 *
 * [GenerationSelection.Explicit] runs [openExplicit] with the named disk generation and MUST NOT
 * fall back to the pointer path: it is the confirm switch's step-8 reopen, which runs while this
 * flow's OWN `switched` journal is still on disk (it is removed only after the read-back, spec
 * section 3.9), so the pointer path's journal gate would consume that journal and roll the switch
 * back. The explicit opener ([openExplicitGeneration]) opens the named generation directly.
 *
 * A null [openExplicit] (an unwired root, e.g. an existing startup test) makes an Explicit request
 * fail LOUDLY instead of silently falling back to the pointer path — the fallback is exactly the
 * defect that rolled the switch back, so it must never be a silent behaviour.
 */
fun <G> openGenerationForSelection(
    selection: GenerationSelection,
    openActivePointer: () -> G,
    openExplicit: ((Int) -> G)?,
): G =
    when (selection) {
        GenerationSelection.ActivePointer -> openActivePointer()
        is GenerationSelection.Explicit -> {
            val opener =
                openExplicit
                    ?: error("the explicit-generation opener is not wired; the confirm switch requires it")
            opener(selection.generation)
        }
    }

/** A successful startup. */
sealed interface LedgerStartupResult {
    data class Started(
        val generation: Generation,
    ) : LedgerStartupResult

    data class Failed(
        val cause: Throwable,
    ) : LedgerStartupResult

    /**
     * Section 4.2 hard precondition: no close/switch may run while leases are in flight (or while
     * another transition holds the owner). [startup] performs the same "close before open" it
     * always did, so it must apply the same precondition rather than closing a graph out from
     * under running business work. The graph is NOT closed and the state is unchanged.
     */
    data class Blocked(
        val inFlightLeases: Int,
    ) : LedgerStartupResult

    /**
     * P7-06 06.1 fix (review P3-6): typed rejection for mere transition contention (the owner's
     * mutex was held by another transition). Distinct from [Blocked] so a zero in-flight count is
     * never misreported as a lease-blocked startup (the [CloseResult.TransitionInProgress]
     * precedent): the graph was not touched and the caller may retry.
     */
    data object TransitionInProgress : LedgerStartupResult
}

/** Section 4.2: `acquireLease` outcome. */
sealed interface LeaseAcquireResult {
    data class Acquired(
        val lease: LedgerLease,
    ) : LeaseAcquireResult

    /** Typed `RuntimeNotReady`: the owner is not Ready (quiesce/switch/closed/error). */
    data object RuntimeNotReady : LeaseAcquireResult
}

/** Section 4.2: `quiesce` outcome. */
sealed interface QuiesceResult {
    /** Zero in-flight leases: the caller may now close/reopen. */
    data object Quiesced : QuiesceResult

    /** Typed `QuiesceBlocked`: leases did not drain within the timeout. */
    data class QuiesceBlocked(
        val inFlightLeases: Int,
    ) : QuiesceResult
}

/** Section 4.2: `closeActiveGraph` outcome. */
sealed interface CloseResult {
    data object Closed : CloseResult

    /** Typed rejection: leases are still in flight, so the graph is NOT closed. */
    data class QuiesceBlocked(
        val inFlightLeases: Int,
    ) : CloseResult

    /**
     * Typed rejection for mere transition contention (the owner's mutex was held by another
     * transition). Distinct from [QuiesceBlocked] so a zero in-flight count is never misreported
     * as a lease-blocked close: the graph was not touched and the caller may retry.
     */
    data object TransitionInProgress : CloseResult
}

/** Section 4.2: `reopen` outcome. */
sealed interface ReopenResult {
    data class Reopened(
        val generation: Generation,
    ) : ReopenResult

    /** Typed rejection: leases are still in flight, so nothing was closed or reopened. */
    data class QuiesceBlocked(
        val inFlightLeases: Int,
    ) : ReopenResult

    /**
     * Typed rejection for mere transition contention (another transition holds the owner). The
     * graph was not touched and the caller may retry; never reported as a lease block.
     */
    data object TransitionInProgress : ReopenResult

    /** Fail-closed: the open/authoritative read-back failed; no half-open graph is exposed. */
    data class Failed(
        val cause: Throwable,
    ) : ReopenResult
}

/**
 * An operation lease (spec section 4.2). It carries the generation captured at acquisition
 * (section 4.3: landing hops must discard a result whose captured generation is no longer the
 * active one) and releases exactly once on [close].
 */
class LedgerLease internal constructor(
    /** The generation captured at acquisition time. */
    val generation: Generation,
    private val release: (Generation) -> Unit,
) : AutoCloseable {
    private val released = AtomicBoolean(false)

    /** Idempotent release. */
    override fun close() {
        if (released.compareAndSet(expectedValue = false, newValue = true)) {
            release(generation)
        }
    }
}

/** Default quiesce timeout: bounded so a caller can never wait forever (spec section 4.2 P3-3). */
const val LEDGER_QUIESCE_TIMEOUT_MILLIS: Long = 5_000L

/**
 * The single runtime owner (spec section 4.1). Generic over the platform graph type so the
 * shared module stays free of platform types; the composition root supplies the open/close
 * actions and the facade projection.
 *
 * @param openGeneration opens the requested generation from stable storage (performing any
 *   legacy upgrade and the authoritative read-back for the [GenerationSelection.ActivePointer]
 *   selection) and returns the built graph; it throws on any failure, which the owner maps to
 *   fail-closed.
 * @param closeGraph releases the platform connection; idempotent.
 * @param facadeOf projects the business facade out of a graph.
 */

class LedgerRuntimeOwner<G : Any>(
    /**
     * Opens the requested generation and performs the authoritative read-back, returning the built
     * graph. Throwing fails the startup/reopen closed.
     *
     * Both composition roots dispatch this through [openGenerationForSelection], so BOTH selections
     * are production-reachable: startup and every restoration/rollback reopen pass
     * [GenerationSelection.ActivePointer] (the full pointer + journal-gate path), and the 06.D
     * confirm switch's step-8 reopen passes [GenerationSelection.Explicit] with the generation it
     * just staged and published — a path that must NOT re-enter the journal gate while its own
     * `switched` journal is still on disk (see [openExplicitGeneration]).
     */
    private val openGeneration: (GenerationSelection) -> G,
    private val closeGraph: (G) -> Unit,
    private val facadeOf: (G) -> P503LedgerFacade,
    private val quiesceTimeoutMillis: Long = LEDGER_QUIESCE_TIMEOUT_MILLIS,
) {
    private val mutex = Mutex()

    /** Lock-free snapshot of the runtime state (spec section 4.2). */
    @Volatile
    var state: LedgerRuntimeState = LedgerRuntimeState.ResolvingStorage
        private set

    /** Lock-free snapshot of the active generation; null when not Ready (spec section 4.2). */
    @Volatile
    var activeGeneration: Generation? = null
        private set

    private val inFlightLeases = AtomicInt(0)

    /**
     * The graph currently held; only *mutated* under [mutex]. Marked `@Volatile` because the
     * public facade projection and [LedgerLeaseScope] read it from arbitrary threads (the
     * `state`/`activeGeneration` snapshots are read lock-free the same way); the mutex still
     * serializes every mutation.
     */
    @Volatile
    private var activeGraph: G? = null

    /**
     * The monotonic generation counter (section 4.4). It only ever advances on a successful
     * open/reopen, so closing the graph (which clears [activeGeneration]) can never reset the
     * next generation back to 1.
     */
    private var generationCounter: Generation = 0

    /**
     * Completed when the in-flight lease count reaches zero during a quiesce. Published under
     * [mutex] before the post-publish count re-check, so a concurrent final release either sees
     * this signal or has not yet decremented past the re-check (see [quiesce]).
     */
    @Volatile
    private var zeroLeaseSignal: CompletableDeferred<Unit>? = null

    /**
     * The current graph's facade, or null when no graph is open.
     *
     * P7-06 06.1 fix (review REJECT): this raw accessor is deliberately NOT public. Handing it to
     * the product would let a `facade.*` call bypass the operation lease and make the in-flight
     * count vacuous (spec section 4.3's conversion obligation is "every `facade.*` entry point").
     * The product consumes the facade only through [LedgerLeaseScope], which acquires a lease
     * around every call; the composition roots therefore never reach the raw projection. `internal`
     * because [LedgerLeaseScope] lives in this module and the composition roots must not see it.
     */
    internal val facade: P503LedgerFacade?
        get() = activeGraph?.let(facadeOf)

    /** The number of in-flight leases (diagnostics/tests). */
    val inFlightLeaseCount: Int
        get() = inFlightLeases.load()

    /**
     * Section 5.1 startup order steps 1-5: open the active generation and enter Ready. Non-suspend
     * because both composition roots call it from a synchronous startup path.
     *
     * Section 4.2 precondition (review fix): [startup] performs the "close before open" resource
     * safety of both controllers, so it must NOT run while leases are in flight — otherwise a
     * retry could close a graph under a running business call. A non-zero in-flight count returns
     * the typed [LedgerStartupResult.Blocked] and a concurrent transition holding the owner
     * returns the distinct [LedgerStartupResult.TransitionInProgress]; neither touches the graph.
     */
    fun startup(): LedgerStartupResult {
        // D-203 startup trace: the blocking open window begins.
        StartupTrace.emit("owner.startup begin")
        if (!mutex.tryLock()) {
            // D-203 startup trace: another transition holds the owner.
            StartupTrace.emit("owner.startup end kind=TransitionInProgress")
            return LedgerStartupResult.TransitionInProgress
        }
        try {
            val inFlight = inFlightLeases.load()
            if (inFlight > 0) {
                // D-203 startup trace: in-flight business work refused the open.
                StartupTrace.emit("owner.startup end kind=Blocked inFlightLeases=$inFlight")
                return LedgerStartupResult.Blocked(inFlight)
            }
            // A restart must never leak a previously held connection (the existing "close before
            // open" resource-safety discipline of both controllers, now under the owner).
            closeHeldGraphLocked()
            state = LedgerRuntimeState.ResolvingStorage
            state = LedgerRuntimeState.SelectingGeneration
            state = LedgerRuntimeState.Opening
            val graph =
                try {
                    openGeneration(GenerationSelection.ActivePointer)
                } catch (failure: Throwable) {
                    state = LedgerRuntimeState.StartupError
                    activeGeneration = null
                    // D-203 startup trace: the open failed (cause class only, never the detail).
                    StartupTrace.emit("owner.startup end kind=Failed causeClass=${failure::class.simpleName}")
                    return LedgerStartupResult.Failed(failure)
                }
            activeGraph = graph
            val generation = generationCounter + 1
            generationCounter = generation
            activeGeneration = generation
            state = LedgerRuntimeState.Ready
            // D-203 startup trace: the open succeeded.
            StartupTrace.emit("owner.startup end kind=Started")
            return LedgerStartupResult.Started(generation)
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Section 4.2: acquire an operation lease. Only succeeds while Ready; never blocks (the mutex
     * is taken with `tryLock`), so a UI-thread caller receives [LeaseAcquireResult.RuntimeNotReady]
     * instead of waiting.
     */
    fun acquireLease(): LeaseAcquireResult {
        if (!mutex.tryLock()) {
            // D-215 Fix A: attribute the RuntimeNotReady sub-source (trace only, zero behavior
            // change). Emitted on the shared acquire path, so it also covers non-read lease
            // callers (restore/backup); the `read.` namespace is the D-215 read-attribution
            // namespace, and the reason token is the discriminating value. Correlation with a
            // specific reader's `cause=leaseNotReady` failure is by reason token and time
            // proximity (the failure line is emitted later on that reader's landing hop).
            StartupTrace.emit("read.leaseNotReady reason=mutexBusy")
            return LeaseAcquireResult.RuntimeNotReady
        }
        try {
            if (state != LedgerRuntimeState.Ready) {
                StartupTrace.emit("read.leaseNotReady reason=stateNotReady")
                return LeaseAcquireResult.RuntimeNotReady
            }
            val generation = activeGeneration
            if (generation == null) {
                StartupTrace.emit("read.leaseNotReady reason=generationAbsent")
                return LeaseAcquireResult.RuntimeNotReady
            }
            inFlightLeases.fetchAndAdd(1)
            return LeaseAcquireResult.Acquired(LedgerLease(generation, ::releaseLease))
        } finally {
            mutex.unlock()
        }
    }

    private fun releaseLease(generation: Generation) {
        // Lock-free decrement: a lease may be released from any thread and must never wait on a
        // transition (section 4.2: the release happens after the business call returns, in a
        // finally, and must not deadlock a quiesce that is holding the mutex).
        if (inFlightLeases.fetchAndAdd(-1) == 1) {
            // The last lease drained. The signal is published under the mutex before quiesce's
            // post-publish re-check, so either this read sees it or the re-check already saw 0.
            zeroLeaseSignal?.complete(Unit)
        }
    }

    /**
     * Section 4.2: atomically reject further acquisitions and wait for every in-flight lease to
     * release. Bounded by [quiesceTimeoutMillis]: a caller that itself holds a lease (the P3-3
     * self-deadlock shape) or a stuck lease yields the typed [QuiesceResult.QuiesceBlocked]
     * instead of waiting forever. The caller contract is that the quiesce-initiating context must
     * not hold a lease.
     */
    suspend fun quiesce(): QuiesceResult {
        val signal = CompletableDeferred<Unit>()
        mutex.withLock {
            when (state) {
                LedgerRuntimeState.Ready -> {
                    state = LedgerRuntimeState.Quiescing
                    zeroLeaseSignal = signal
                }
                LedgerRuntimeState.Quiescing -> {
                    // A second concurrent quiesce joins the same drain rather than starting a new
                    // one; its own signal is unused but harmless.
                    zeroLeaseSignal = zeroLeaseSignal ?: signal
                }
                else -> {
                    // Already quiesced/closed/errored: nothing is in flight, so report success
                    // without changing the state.
                    return QuiesceResult.Quiesced
                }
            }
            // Close the publish/decrement race: if the last release ran before the signal above
            // became visible, it could not have completed it.
            if (inFlightLeases.load() == 0) signal.complete(Unit)
        }
        val drained = withTimeoutOrNull(quiesceTimeoutMillis) { signal.await() }
        if (drained == null) {
            return QuiesceResult.QuiesceBlocked(inFlightLeases.load())
        }
        return QuiesceResult.Quiesced
    }

    /**
     * Section 4.2: close the active graph and release its driver. Idempotent. Precondition: zero
     * in-flight leases — a non-zero count yields the typed [CloseResult.QuiesceBlocked] and the
     * graph is NOT closed (the plan's "never release a still-running SQLite call early"). Mere
     * transition contention yields the distinct [CloseResult.TransitionInProgress] so a zero
     * in-flight count is never misreported as a lease block.
     *
     * Kotlin `internal` cannot span Gradle modules, so this is documented rather than enforced:
     * it is the owner-internal action behind [quiesce] and [reopen], not a freely callable public
     * close (spec section 4.2).
     */
    fun closeActiveGraph(): CloseResult {
        if (!mutex.tryLock()) return CloseResult.TransitionInProgress
        try {
            val inFlight = inFlightLeases.load()
            if (inFlight > 0) return CloseResult.QuiesceBlocked(inFlight)
            state = LedgerRuntimeState.Closing
            closeHeldGraphLocked()
            state = LedgerRuntimeState.Closed
            return CloseResult.Closed
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Section 4.2: open the target generation and rebuild the graph, incrementing
     * [activeGeneration] on success. Precondition: zero in-flight leases — otherwise the typed
     * [ReopenResult.QuiesceBlocked] is returned and nothing is closed or reopened; mere transition
     * contention returns the distinct [ReopenResult.TransitionInProgress]. A failure fails closed
     * ([ReopenResult.Failed]) and never exposes a half-open graph.
     */
    fun reopen(target: GenerationSelection = GenerationSelection.ActivePointer): ReopenResult {
        if (!mutex.tryLock()) return ReopenResult.TransitionInProgress
        try {
            val inFlight = inFlightLeases.load()
            if (inFlight > 0) return ReopenResult.QuiesceBlocked(inFlight)
            // Single active graph: the held graph is always released before a new one is opened.
            state = LedgerRuntimeState.Closing
            closeHeldGraphLocked()
            state = LedgerRuntimeState.Reopening
            val graph =
                try {
                    openGeneration(target)
                } catch (failure: Throwable) {
                    state = LedgerRuntimeState.StartupError
                    activeGeneration = null
                    return ReopenResult.Failed(failure)
                }
            activeGraph = graph
            val generation = generationCounter + 1
            generationCounter = generation
            activeGeneration = generation
            state = LedgerRuntimeState.Ready
            return ReopenResult.Reopened(generation)
        } finally {
            mutex.unlock()
        }
    }

    /** Closes and forgets the held graph; callers must hold [mutex]. */
    private fun closeHeldGraphLocked() {
        val graph = activeGraph ?: return
        activeGraph = null
        activeGeneration = null
        runCatching { closeGraph(graph) }
    }
}

/**
 * Thrown by [openStableStorageLedger] when the stable-storage resolution fails closed (section
 * 3.2 rule 4 / section 4.5). The composition roots let it propagate so the owner maps it to
 * StartupError; it is never a silent fallback to a fresh install.
 */
class LedgerStorageRejectedException(
    val failure: LedgerStorageFailure,
) : RuntimeException("stable storage rejected: $failure")

/**
 * Section 4.3/4.4 landing rule (review Fix 2): a result captured under [capturedGeneration] may
 * land only while that generation is still the active one; otherwise it must be discarded. A late
 * callback from a superseded graph must never pollute the new graph (P706-A07). Pure so the
 * discard decision is directly testable.
 */
internal fun shouldDiscardLandingResult(
    capturedGeneration: Generation?,
    activeGeneration: Generation?,
): Boolean = capturedGeneration == null || capturedGeneration != activeGeneration

/**
 * P7-06 06.1 (D-176; spec section 4.3): the lease-scoped facade accessor — the choke point every
 * `facade.*` call must pass through. It acquires an operation lease for the duration of
 * [withFacade]/[probe], exposes the generation captured at acquisition to the block (so a landing
 * hop can discard a result whose generation is no longer active via [isCurrentGeneration]), and
 * always releases the lease.
 *
 * STRUCTURAL GUARANTEE (why this shape, per the review's Fix 1): [LedgerRuntimeOwner.facade] is
 * `internal`, so the composition roots — which live in other Gradle modules — cannot obtain the
 * raw facade at all. The UI shell takes THIS type instead of a facade, and the only facade-typed
 * members it exposes directly are the lease-free pure construction constants and stateless
 * projections ([ledgerId], [currency], [ledgerClock], [parseAmount], [parseOccurredAt],
 * [summarizeActivity], [importPlatformKind]) — none of which touch the ledger. Every actual
 * business read/write is reachable only inside [withFacade]/[probe], which by construction hold a
 * lease. Therefore no `facade.*` business call can escape a lease.
 *
 * The alternative the review suggested — a delegating wrapper implementing "the same facade
 * interface" — is not expressible here: [P503LedgerFacade] is a concrete final class exposing
 * dozens of concrete final collaborator types (`QueryLedgerCurrentState`, `ExecuteCatalogCommand`,
 * the resolvers, ...) with no interface seam, so a wrapper would have to re-declare and re-wrap
 * every collaborator type. The scoped accessor is the shape that covers all entry points with a
 * single structural guarantee, so it is the one implemented.
 */
class LedgerLeaseScope(
    private val owner: LedgerRuntimeOwner<*>,
) {
    /**
     * The lease-free pure construction constants of the current facade. These never touch the
     * ledger, so they need no operation lease. Non-null whenever the composition renders
     * the product shell (composed only in the Ready state).
     */
    val ledgerId: LedgerId
        get() = requiredFacade().ledgerId

    val currency: CurrencyUnit
        get() = requiredFacade().currency

    val ledgerClock: LedgerClock
        get() = requiredFacade().ledgerClock

    val parseAmount: ParseManualExpenseAmount
        get() = requiredFacade().parseAmount

    val parseOccurredAt: ParseManualExpenseOccurredAt
        get() = requiredFacade().parseOccurredAt

    /**
     * The stateless activity-summary projection (pure over the state it is handed; never touches
     * the ledger). Lease-free for the same reason as the constants above.
     */
    val summarizeActivity: SummarizeLedgerActivity
        get() = requiredFacade().summarizeActivity

    /** The platform kind of the import surface (a construction constant), or null when unwired. */
    val importPlatformKind: ImportPlatformKind?
        get() = owner.facade?.importPlatformKind

    /**
     * Lease-free pure surfaces: the id mints, the parsers and the platform pick port/channel. None
     * of these touch the ledger (they mint UUIDs, parse text, or launch a platform picker), so
     * they need no operation lease; the ledger-touching work of the import pipeline still runs
     * inside [withFacade].
     */
    val requestIdSource: ManualExpenseRequestIdSource
        get() = requiredFacade().requestIdSource

    val importConfirmRequestIdSource: (() -> String)?
        get() = owner.facade?.importConfirmRequestIdSource

    /**
     * D-372 b5: the fresh request id of ONE explicit whole-batch undo authorization. Lease-free
     * like the other id mints (it mints a UUIDv7 and touches no ledger); the commit itself runs
     * inside the undo host's lease.
     */
    val importSessionUndoRequestIdSource: (() -> String)?
        get() = owner.facade?.importSessionUndoRequestIdSource

    val importPickResultChannel: ImportFilePickResultChannel?
        get() = owner.facade?.importPickResultChannel

    val importFilePickPort: ImportFilePickPort?
        get() = owner.facade?.importFilePickPort

    /**
     * P8-04 i1 (D-11): the template-download target port and its typed result channel, or null
     * when this composition root wires no template entry (desktop, legacy). Lease-free for the
     * same reason as the pick port/channel above: generating the template bytes and writing them
     * to a SAF-picked target performs no ledger work.
     */
    val importTemplateTargetPort: ImportTemplateTargetPort?
        get() = owner.facade?.importTemplateTargetPort

    val importTemplateResultChannel: ImportTemplateResultChannel?
        get() = owner.facade?.importTemplateResultChannel

    /**
     * P7-09 09.A (spec sections 2.3/4; D-225): the retained share-source port, or null when this
     * composition root wires no share closed loop (desktop, legacy). Lease-free: taking a retained
     * source performs no ledger work (it returns the neutral [PickedImportFile]; the bounded read
     * still runs inside the existing pipeline's lease).
     */
    val shareImportSource: ShareImportSourcePort?
        get() = owner.facade?.shareImportSource

    fun importDuplicateReviewIds(): ImportDuplicateReviewIds? = owner.facade?.importDuplicateReviewIds?.invoke()

    /** D-372 batch 2c: one fresh route-append request id, or null when the surface is unwired. */
    fun importRouteRequestId(): String? = owner.facade?.importRouteRequestIdSource?.invoke()

    /**
     * D-372 batch 4: one fresh UUIDv7 STRING for the route replacement's explicit confirmation, or
     * null when the surface is unwired. It is a different id family from
     * [importRouteReplacementIdSource]'s four FORMAL ids, and the host calls it exactly once per
     * confirmed intent so the frozen request identity never moves.
     */
    fun importRouteReplacementRequestId(): String? = owner.facade?.importRouteReplacementRequestIdSource?.invoke()

    fun importIntakeSessionFactory(): ImportIntakeSessionIdentity? = owner.facade?.importIntakeSessionFactory?.invoke()

    /**
     * P7-09 09.C (D-225 Q20; spec sections 6.2/6.3): one monthly-widget snapshot for [month],
     * read through THIS scope's operation lease.
     *
     * A non-composition entry (the widget receiver) has no composition to `remember` an owner in,
     * so it must reach the runtime through the process-scoped holder and this accessor. The read
     * then runs inside [leased], so it holds an operation lease for its whole duration and captures
     * the generation the caller must compare on landing (spec section 6.4: a result whose generation
     * is no longer active is DISCARDED, never displayed). It never calls the bootstrap/migrate graph
     * builder and never creates an empty ledger (spec section 6.3: a missing/corrupt ledger is the
     * typed 不可用 state, not a new empty database).
     *
     * [WidgetSnapshotOutcome.SurfaceAbsent] is the honest "this composition root wired no widget
     * surface" result; [WidgetSnapshotOutcome.RuntimeNotReady] is the typed not-Ready result (the
     * caller renders 不可用 and guides the user to open the app). The expected catalog version is
     * resolved INSIDE the lease from the same facade, so a session whose authoritative version moved
     * makes the read fail closed instead of returning an incoherent amount.
     */
    fun widgetMonthlySnapshot(month: YearMonth): WidgetSnapshotOutcome =
        when (
            val outcome =
                leased { facade, generation ->
                    val query = facade.queryWidgetMonthlySnapshot
                    val expected = facade.widgetExpectedCatalogVersion()
                    if (query == null || expected == null) {
                        WidgetSnapshotOutcome.SurfaceAbsent
                    } else {
                        WidgetSnapshotOutcome.Read(query.read(facade.ledgerId, month, expected, generation))
                    }
                }
        ) {
            is LeaseOutcome.Completed -> outcome.value
            LeaseOutcome.NotReady -> WidgetSnapshotOutcome.RuntimeNotReady
        }

    /**
     * P7-06 06.B (D-177; spec section 3): the shared backup-export use case the composition root
     * bound to this scope, or null when the surface is absent. Lease-free: the use case acquires and
     * releases its OWN operation lease for the whole export (spec section 3.1), so exposing it here
     * adds no second lease.
     */
    var backupExport: BackupExportUseCase? = null

    /**
     * P7-06 06.D (D-182; spec section 6, P2-7): the composition-root restore wiring — the preflight
     * use case, the confirm & switch use case, and the two injected constants the spec rules fix
     * (the section 5.4 whitelist `{1, 31, 32, 33}` and `currentSupportedSchemaVersion()`). Null when the
     * surface is absent. Lease-free for the same reason as [backupExport]: the preflight acquires
     * and releases its OWN whole-duration lease and the confirm deliberately holds none (the quiesce
     * caller contract), so exposing them here adds no lease and no second lease.
     */
    var restoreWiring: RestoreHostWiring? = null

    /**
     * P8-05 批 b (D-331 spec sections 4 批 b / D-E8/D-E12; V-7): the composition-root readable-export
     * binding the 导出账目 row opens onto — the graph-local use-case pieces (page source, catalog,
     * lineage reader, clock, each re-bound on every open) plus the platform sheet-writer port and
     * the lease bridge, or null when the surface is absent (tests, legacy roots). Lease-free for
     * the same reason as [backupExport]: the use case acquires and releases its OWN operation
     * lease for the whole walk (D-E11), so exposing the binding here adds no lease and no second
     * lease. The generation for the landing discard is captured at LAUNCH time by
     * [readableExportLaunch] (the backupExportLaunch precedent — never at bind time).
     */
    var readableExportFactory: ReadableExportFactoryBinding? = null

    /**
     * P8-05 批 b: the launch for the CURRENT active generation — the use-case factory plus the
     * generation it was resolved under. Null when the surface is absent or the owner has no
     * active generation (not Ready). Pure field reads, never an invocation (the
     * [backupExportLaunch] precedent).
     */
    fun readableExportLaunch(): ReadableExportLaunch? {
        val binding = readableExportFactory ?: return null
        val generation = owner.activeGeneration ?: return null
        return ReadableExportLaunch(generation, binding.newExport)
    }

    /**
     * P8-01a i3a (D-308 items 2/6/8; spec sections 2.2/2.3/2.4/2.6): the account-scoped
     * reconciliation READ face bound by the composition root — the queue page, the totals, the
     * candidate evidence, the leg facts and the audit read-back. Null when the surface is absent
     * (tests, legacy graphs), so the host renders no dead 账户对账 affordance.
     *
     * LEASE CONTRACT (F7): this accessor itself takes NO lease, and the use cases it backs do not
     * take one either. The host runs EVERY call through [LedgerLeaseScope.leased], so each read is
     * refused with the typed `LeaseOutcome.NotReady` while the runtime is not Ready instead of
     * touching a closed graph. Exposing the port here adds no second lease; it does not remove the
     * caller's obligation to take one.
     */
    var accountReconciliationRead: P801AccountReconciliationReadPort? = null

    /**
     * P8-01a i3a (spec section 2.4): the frozen-matcher candidate proposal use case. A pure read
     * over the read face above; lease-free for the same reason — the host wraps every invocation in
     * [LedgerLeaseScope.leased].
     */
    var proposeReconciliationCandidates: ProposeReconciliationCandidates? = null

    /**
     * P8-01a i3a (spec section 2.4; D-308 item 10): the derived-write bind use case — the only place
     * this slice materializes an evidence projection, and only on the user's explicit action.
     * Lease-free: the host wraps the call in [LedgerLeaseScope.leased] and lands the refusal as its
     * own typed notice, so a not-Ready runtime never looks like an unknown outcome.
     */
    var bindReconciliationEvidence: BindReconciliationEvidence? = null

    /**
     * P8-01a i3a (spec section 2.5): the confirm use case over the existing P408 commit port. Its
     * only write is the existing `confirmLink`; no new write path is wired here. Lease-free for the
     * same reason as [bindReconciliationEvidence]: the host's readiness gate wraps the call.
     */
    var confirmReconciliationLink: ConfirmReconciliationLink? = null

    /**
     * P8-02 i2a (D7-7; spec sections 2.1/2.3): the search result surface's bounded read use case,
     * bound by the composition root. Null when the surface is absent (tests, legacy graphs), so the
     * host renders no dead search capsule.
     *
     * LEASE CONTRACT (F7 — the reconciliation ports' rule): this accessor takes NO lease and
     * [QuerySearchPage] takes none either. The host runs EVERY call through
     * [LedgerLeaseScope.leased], so a read is refused with the typed `LeaseOutcome.NotReady` while
     * the runtime is not Ready instead of touching a closed graph. Exposing the use case here adds
     * no second lease; it does not remove the caller's obligation to take one.
     */
    var querySearchPage: QuerySearchPage? = null

    /**
     * P7-06 06.D (spec sections 3.1/6): the preflight request resolved for the CURRENT active
     * generation — the target identity is the facade's ledger id, the whitelist and current schema
     * version come from the injected wiring. Null when the surface is absent or the owner has no
     * active generation. The generation travels alongside the request so the host's landing hop can
     * apply the standard discard rule (the export launch precedent).
     */
    fun restorePreflightLaunch(password: String): RestorePreflightLaunch? {
        val wiring = restoreWiring ?: return null
        val generation = owner.activeGeneration ?: return null
        val request =
            RestorePreflightRequest(
                password = password,
                targetLedgerId = requiredFacade().ledgerId.value,
                supportedSourceVersions = wiring.supportedSourceVersions,
                currentSchemaVersion = wiring.currentSchemaVersion,
            )
        return RestorePreflightLaunch(request, generation)
    }

    /**
     * P7-06 06.D: the active generation captured at confirm-launch time for the landing guard of
     * the generation-free switch results (the generation-bearing results carry their own).
     */
    fun activeGenerationForLanding(): Generation? = owner.activeGeneration

    /**
     * P7-06 06.B (D-177; spec sections 3.1/3.2): the launch for the CURRENT active generation —
     * the export request plus the generation it was resolved under. Null when the export surface
     * is absent or the owner has no active generation (not Ready).
     *
     * The generation is returned so the host's landing hop can apply the SAME discard rule every
     * other generation-bound call uses ([isCurrentGeneration]): [BackupExportResult] itself carries
     * no generation (it is a plain success/failure/cancelled union), so the export cannot rely on
     * its own payload for the check. The export's own lease (acquired inside the use case) protects
     * the snapshot from a mid-export close/reopen; this capture is what makes a result that LANDS
     * after a reopen (a new generation) discarded rather than presented as the new graph's result.
     */
    fun backupExportLaunch(password: String): BackupExportLaunch? {
        val useCase = backupExport ?: return null
        val generation = owner.activeGeneration ?: return null
        return BackupExportLaunch(useCase.requestFor(password, generation), generation)
    }

    /**
     * Which optional surfaces the current facade has wired (pure null checks on the composition
     * wiring; never touches the ledger). The host uses these to render no dead affordances.
     */
    val surfaces: LedgerSurfaces
        get() {
            val facade = owner.facade ?: return LedgerSurfaces()
            return LedgerSurfaces(
                ledgerView = facade.queryMonthlyActivity != null || facade.queryLedgerEntryRows != null,
                monthlyActivity = facade.queryMonthlyActivity != null,
                recycleBin = facade.queryRecycleBin != null,
                catalogCommands = facade.executeCatalogCommand != null,
                counterpartyCommands = facade.counterpartyCommands != null,
                correction = facade.correctTransactionVersion != null,
                voidTransaction = facade.voidTransaction != null,
                restore = facade.restoreTransaction != null,
                importDuplicateReview = facade.importDuplicateReview != null,
                // D-372 batch 2c: the candidate-repair route write is wired (the claim-first
                // append use case plus its request-id mint); a pure null check.
                importRouteRepair = facade.replaceImportCandidateRoute != null && facade.importRouteRequestIdSource != null,
                // D-372 batch 4: the READ-ONLY route-replacement preview is wired. A pure null
                // check of the facade field, never an invocation; the host calls the port only
                // inside the transaction detail's operation lease, and the preview is never a
                // commit permission.
                importRouteReplacementPreview = facade.importRouteReplacementPreview != null,
                // D-372 batch 4: the WRITE half of the replacement (the execute use case plus the
                // one-allocation id mint) and the standalone read-only lost-commit resolver. Pure
                // null checks, never an invocation. All three (with the preview above) must be
                // wired before the detail renders the entry: a surface that could commit but could
                // never CHECK an Unknown result would violate the no-fake-Unknown rule.
                routeReplacementCommit = facade.replaceImportRoute != null,
                routeReplacementFormalIdSource = facade.importRouteReplacementIdSource != null,
                routeReplacementRequestIdSource = facade.importRouteReplacementRequestIdSource != null,
                routeReplacementRecovery = facade.resolveRouteReplacementCommitStatus != null,
                // P7-06 06.1 fix: the REAL batch-confirm wiring probe — a lease-free null check
                // of the use-case FACTORY itself (a pure field read, never an invocation). The
                // factory's invocation reads the catalog, so it must never run here (outside a
                // lease); batch authorization checks this wiring and the dispatch run
                // invokes the factory under a lease.
                importBatchConfirm = facade.importConfirmUseCases != null,
                // P7-06 06.1 fix (review P3-4): the import-review list and the optional
                // snapshot-aware commit-status resolvers are pure facade null checks, so the host
                // restores base's unwired early-return instead of falling through to a typed
                // Unavailable failure banner on a surface the composition never wired.
                importReviewRows = facade.queryImportReviewRows != null,
                // D-372 batch 5: the import-session management read (keyset page + one
                // opened session) is wired by BOTH product roots to the store that already writes
                // the session rows. A pure null check, never an invocation; unwired keeps the entry
                // absent instead of dead.
                importSessionManagement = facade.importSessionManagement != null,
                // D-372 batch 5: the opened session's whole-batch undo needs the SAME-lease
                // preview, the commit use case and the fresh request-id mint together. A pure
                // null check (never an invocation); unwired renders no undo affordance at all.
                importSessionUndo =
                    facade.importSessionUndoPreview != null &&
                        facade.importSessionUndoCommit != null &&
                        facade.importSessionUndoRequestIdSource != null,
                incomeCommitStatus = facade.resolveIncomeCommitStatus != null,
                transferCommitStatus = facade.resolveTransferCommitStatus != null,
                lendingCommitStatus = facade.resolveLendingCommitStatus != null,
                // P7-06 06.B (D-177): the export use case is bound to this scope by the
                // composition root; a pure field read, never an invocation.
                backupExport = backupExport != null,
                // P7-06 06.D (D-182): the restore use cases are bound by the composition root; a
                // pure field read, never an invocation.
                backupRestore = restoreWiring != null,
                // P8-05 批 b (D-331 spec D-E8): the readable-export binding is set on this scope by
                // the composition root; a pure field read, never an invocation.
                readableExport = readableExportFactory != null,
                // P7-07 07.D (D-184; spec section 5): the budget month read AND the configuration
                // write are both wired. Pure null checks, never an invocation.
                budget = facade.queryBudgetMonth != null && facade.saveBudgetConfiguration != null,
                // P7-09 09.C (D-225 Q20; spec section 6.2): the monthly-widget snapshot read is
                // wired. A pure null check of the use case, never an invocation. The widget
                // provider itself distinguishes "unwired" from a failed read through the
                // [widgetMonthlySnapshot] accessor's own [WidgetSnapshotOutcome.SurfaceAbsent]
                // result, so this probe is a composition-wiring observation (asserted by the widget
                // reader test), not a provider input.
                widgetMonthlySnapshot = facade.queryWidgetMonthlySnapshot != null,
                // P8-01a i3a (D-308; spec section 2.2): the four reconciliation ports are bound to
                // this scope by the composition root. Pure field reads of THIS scope's own bindings
                // (not facade fields), never an invocation, so the host renders the 账户对账 entry
                // and the import row's 用于核对既有分录 affordance only when the wiring exists.
                accountReconciliationRead = accountReconciliationRead != null,
                accountReconciliationPropose = proposeReconciliationCandidates != null,
                accountReconciliationBind = bindReconciliationEvidence != null,
                accountReconciliationConfirm = confirmReconciliationLink != null,
                // P8-02 i2a (D7-7; spec section 2.4): the search read use case is bound to this
                // scope by the composition root. A pure field read of THIS scope's own binding
                // (not a facade field), never an invocation, so the HOME capsule renders only when
                // the surface can actually be read (no dead affordance).
                search = querySearchPage != null,
                // P8-03 i2b (D-312; spec sections 2.2/4): the refund entry's three graph-lifetime
                // facade fields. Pure null checks, never an invocation; the combined
                // [LedgerSurfaces.manualRefundEntry] is what the edit screen's type list keys on.
                manualRefundCandidateRead = facade.readManualRefundCandidates != null,
                manualRefundSubmit = facade.submitEntry?.hasRefundDelegate == true,
                manualRefundRecovery = facade.resolveManualRefundCommitStatus != null,
                // P8-06 batch b (D-343 section 3.2.2): the account-postings read
                // surface. A pure null check of the session-only query, never an invocation, so the
                // asset row renders the account-flow entry only when that capability exists.
                p806AccountPostings = facade.p806AccountPostingsQuery != null,
                // P8-06 batch b (D-343 sections 3.1/3.7): the analysis report read surface. A pure
                // null check of the session-only report query (never an invocation), so the analysis
                // page renders the independent report region only when the capability exists.
                p806Report = facade.p806ReportQuery != null,
                // P8-06 batch 3 (D-362 1; spec sections 3.9/3.10.4): the report drilldown read
                // surface. A pure null check of the session-only drilldown query (never an
                // invocation), so the report region renders its entries only when the read exists.
                p806Drilldown = facade.p806DrilldownQuery != null,
                // P8-06 batch 4 (D-362 1): the calendar read surface. A pure null check of the
                // session-only calendar query (never an invocation), so the HOME month row renders
                // the calendar entry only when that capability exists.
                p806Calendar = facade.p806CalendarQuery != null,
                // B15 (T20): the single-snapshot cashflow forecast read surface. A pure null check
                // of the session-only forecast query (never an invocation).
                p806CashflowForecast = facade.p806CashflowForecastQuery != null,
                // D-376 batch 2: the bounded preview-prefill read half is fully wired — the
                // session prefill read, the account mapping read, the merchant memory and the
                // lazy fallback creator. Pure null checks, never invocations; the host runs the
                // reads inside its operation lease.
                importPreviewPrefill =
                    facade.importSessionPrefillRead != null &&
                        facade.importAccountLinkRead != null &&
                        facade.importMerchantMemory != null &&
                        facade.importFallbackCategory != null,
                // D-376 batch 2: the explicit account-link write half. A pure null check; a root
                // without it offers no save action at all.
                importAccountLinking = facade.importAccountLinkWrite != null,
                // D-376 batch 3A: the latest imported month's bounded read. A pure null check of
                // the facade field, never an invocation; an unwired root simply skips the refresh.
                importLatestMonth = facade.importLatestMonth != null,
            )
        }

    private fun requiredFacade(): P503LedgerFacade {
        // P7-06 06.1 fix (review P3-5): the lease-free pure constants must DEGRADE, never throw.
        // 06.D's reopen runs Ready -> Closing -> Reopening, and a recomposition can still read
        // `ledger.ledgerId` (and the other construction constants) during that window, when
        // `owner.facade` is already null. These members are construction constants of the ledger,
        // so the last graph observed while Ready is still the correct source; caching it keeps a
        // transient transition from crashing the composition. The error below is now reachable
        // only if the shell is composed before the owner has ever reached Ready, which the product
        // composition roots never do.
        val current = owner.facade
        if (current != null) {
            lastFacade = current
            return current
        }
        return lastFacade
            ?: error("the ledger facade is unavailable before the runtime has ever reached Ready")
    }

    /**
     * The last facade observed while the owner was Ready. Only the lease-free pure constants read
     * it (see [requiredFacade]); every ledger-touching call still goes through [withFacade]/
     * [leased], which refuse to run when the owner is not Ready.
     */
    @Volatile
    private var lastFacade: P503LedgerFacade? = null

    /**
     * Section 4.3/4.4: whether a result captured under [generation] still belongs to the active
     * graph. A landing hop must call this and DISCARD the result when it returns false.
     */
    fun isCurrentGeneration(generation: Generation?): Boolean = !shouldDiscardLandingResult(generation, owner.activeGeneration)

    /**
     * P8-06 batch b (D-343 section 3.7): the active graph's session catalog version, read on the
     * landing hop for COMPARISON only — never used to stamp a payload or to fill a missing capture.
     * The current graph only (no last-facade fallback): a not-Ready runtime answers `null`, which
     * the account landing decision treats as a mismatch.
     */
    val currentCatalogVersion: Long?
        get() = owner.facade?.currentCatalogVersion

    /**
     * Runs [block] while holding an operation lease over the facade. Returns null (and runs
     * nothing) when the owner is not Ready — the typed `RuntimeNotReady` path, never a blocked
     * UI thread.
     */
    fun <T> withFacade(block: (P503LedgerFacade, Generation) -> T): T? {
        val facade = owner.facade ?: return null
        return when (val acquired = owner.acquireLease()) {
            is LeaseAcquireResult.Acquired -> {
                try {
                    block(facade, acquired.lease.generation)
                } finally {
                    acquired.lease.close()
                }
            }
            LeaseAcquireResult.RuntimeNotReady -> null
        }
    }

    /** [withFacade] without the generation capture, for call sites that need no landing discard. */
    fun <T> probe(block: (P503LedgerFacade) -> T): T? = withFacade { facade, _ -> block(facade) }

    /**
     * P8-06 batch b (D-343 section 3.7): the acquire-first lease order for the account reads.
     *
     * [leased]/[withFacade] resolve the facade BEFORE acquiring; a graph swap in that window could
     * pair the old facade with the new generation. This path acquires first and resolves the
     * facade of THAT graph, and the lease is released in `finally` in both outcomes. Every
     * existing caller keeps the old order — this seam is only for the account-flow reads.
     */
    fun <T> leasedAccountRead(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> =
        when (val acquired = owner.acquireLease()) {
            LeaseAcquireResult.RuntimeNotReady -> LeaseOutcome.NotReady
            is LeaseAcquireResult.Acquired -> {
                try {
                    val facade = owner.facade
                    if (facade == null) {
                        LeaseOutcome.NotReady
                    } else {
                        LeaseOutcome.Completed(acquired.lease.generation, block(facade, acquired.lease.generation))
                    }
                } finally {
                    acquired.lease.close()
                }
            }
        }

    /**
     * P8-06 batch b (D-343 section 3.7): the acquire-first lease order for the analysis report
     * reads (the account-read seam's twin).
     *
     * [leased]/[withFacade] resolve the facade BEFORE acquiring; a graph swap in that window could
     * pair the old facade with the new generation. This path acquires first, resolves the facade of
     * THAT graph, and releases the lease in `finally` in both outcomes. Every existing caller keeps
     * the old order — this seam is only for the report-region reads.
     */
    fun <T> leasedReportRead(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> =
        when (val acquired = owner.acquireLease()) {
            LeaseAcquireResult.RuntimeNotReady -> LeaseOutcome.NotReady
            is LeaseAcquireResult.Acquired -> {
                try {
                    val facade = owner.facade
                    if (facade == null) {
                        LeaseOutcome.NotReady
                    } else {
                        LeaseOutcome.Completed(acquired.lease.generation, block(facade, acquired.lease.generation))
                    }
                } finally {
                    acquired.lease.close()
                }
            }
        }

    /**
     * D-372 batch 4 (review): the ACQUIRE-FIRST read of the CURRENT graph — the facade is resolved
     * ONLY AFTER the lease is held, so a graph switch between "read the facade" and "acquire" can
     * never let the block observe an old facade under a new generation (the [leased] order's known
     * mismatch). Narrowly named for the route-replacement paths, whose detail preview lands the
     * captured [Generation] and whose confirm/page/read-back/re-check all carry it.
     *
     * The route-replacement COMMIT also runs through this helper: the SAME lease must bind the write
     * to the graph the preview was read on, and only this acquire-first order guarantees that. The
     * name says "read" because every caller's first act is one of this batch's reads (the preview,
     * the candidate page, the stored binding, or the fresh detail); the write itself is the
     * claim-first `ImportRouteReplacementCommitPort` the caller already carries.
     */
    fun <T> leasedCurrentGraphRead(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> = leasedCurrentGraph(block)

    /**
     * The generic acquire-first operation lease: the lease is acquired FIRST and the facade is
     * resolved only while that lease is held, so a graph switch can never pair an old facade with
     * a newer generation. The block receives the lease generation and the outcome carries it back
     * for the caller's landing check ([isCurrentGeneration]); the lease is always released.
     */
    fun <T> leasedCurrentGraph(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> =
        when (val acquired = owner.acquireLease()) {
            LeaseAcquireResult.RuntimeNotReady -> LeaseOutcome.NotReady
            is LeaseAcquireResult.Acquired -> {
                try {
                    val facade = owner.facade
                    if (facade == null) {
                        LeaseOutcome.NotReady
                    } else {
                        LeaseOutcome.Completed(acquired.lease.generation, block(facade, acquired.lease.generation))
                    }
                } finally {
                    acquired.lease.close()
                }
            }
        }

    /**
     * Suspend-capable variant of [leasedCurrentGraph] for parallel read-only queries under a single
     * acquire-first operation lease; the lease is always released on normal return or cancellation.
     */
    suspend fun <T> leasedCurrentGraphSuspend(block: suspend (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> =
        when (val acquired = owner.acquireLease()) {
            LeaseAcquireResult.RuntimeNotReady -> LeaseOutcome.NotReady
            is LeaseAcquireResult.Acquired -> {
                try {
                    val facade = owner.facade
                    if (facade == null) {
                        LeaseOutcome.NotReady
                    } else {
                        LeaseOutcome.Completed(acquired.lease.generation, block(facade, acquired.lease.generation))
                    }
                } finally {
                    acquired.lease.close()
                }
            }
        }

    /**
     * Section 4.3/4.4: like [withFacade], but reports whether a lease was acquired so a landing
     * hop can still distinguish "the runtime refused the work" from "the work produced a null
     * result", and carries the captured generation for the discard check.
     */
    fun <T> leased(block: (P503LedgerFacade, Generation) -> T): LeaseOutcome<T> {
        val facade = owner.facade
        if (facade == null) {
            // D-215 Fix A: distinguish the facade-unwired sub-source of LeaseOutcome.NotReady
            // (trace only, zero behavior change).
            StartupTrace.emit("read.leaseNotReady reason=facadeNull")
            return LeaseOutcome.NotReady
        }
        return when (val acquired = owner.acquireLease()) {
            is LeaseAcquireResult.Acquired -> {
                try {
                    LeaseOutcome.Completed(acquired.lease.generation, block(facade, acquired.lease.generation))
                } finally {
                    acquired.lease.close()
                }
            }
            LeaseAcquireResult.RuntimeNotReady -> LeaseOutcome.NotReady
        }
    }
}

/** The outcome of [LedgerLeaseScope.leased] (spec section 4.3/4.4). */
sealed interface LeaseOutcome<out T> {
    /** The block ran under a lease; [generation] is the captured acquire-time generation. */
    data class Completed<T>(
        val generation: Generation,
        val value: T,
    ) : LeaseOutcome<T>

    /** The runtime is not Ready; the block did not run (typed `RuntimeNotReady`). */
    data object NotReady : LeaseOutcome<Nothing>
}

/**
 * Which optional business surfaces the current facade has wired. Every field is a pure
 * composition-wiring probe (never a ledger read), so the host can decide whether to render an
 * affordance without holding a lease.
 */
data class LedgerSurfaces(
    val ledgerView: Boolean = false,
    /** N-03: the precise monthly-activity query capability; `ledgerView` keeps its broader meaning. */
    val monthlyActivity: Boolean = false,
    val recycleBin: Boolean = false,
    val catalogCommands: Boolean = false,
    val counterpartyCommands: Boolean = false,
    val correction: Boolean = false,
    val voidTransaction: Boolean = false,
    val restore: Boolean = false,
    val importDuplicateReview: Boolean = false,
    /** D-372 batch 2c: the candidate-repair route append surface is wired. */
    val importRouteRepair: Boolean = false,
    /**
     * D-372 batch 4: the READ-ONLY route-replacement preview port is wired on the facade. A pure
     * composition-wiring probe (never an invocation): the host renders the transaction detail's
     * replacement entry only when this is true, and still calls the port inside the detail's
     * operation lease. The preview answers eligibility for display; the commit revalidates the
     * complete snapshot in its own claim transaction, so this flag is never commit permission.
     */
    val importRouteReplacementPreview: Boolean = false,
    /**
     * D-372 batch 4: the route-replacement WRITE half — the `ReplaceConfirmedImportRoute` execute
     * use case, the one-allocation formal id mint and the standalone read-only lost-commit
     * resolver. Each is a pure composition-wiring probe (never an invocation). The composite
     * [routeReplacement] requires all four (with the preview), so a root that wires the write but
     * not the resolver never opens the surface — an Unknown result must always be checkable by hand.
     */
    val routeReplacementCommit: Boolean = false,
    val routeReplacementFormalIdSource: Boolean = false,
    val routeReplacementRequestIdSource: Boolean = false,
    val routeReplacementRecovery: Boolean = false,
    val importBatchConfirm: Boolean = false,
    val importReviewRows: Boolean = false,
    /** D-372 batch 5: the import-session management read (keyset page + one opened session) is wired. */
    val importSessionManagement: Boolean = false,
    /** D-372 batch 5: the opened session's whole-batch undo (preview + commit + request-id mint) is wired. */
    val importSessionUndo: Boolean = false,
    val incomeCommitStatus: Boolean = false,
    val transferCommitStatus: Boolean = false,
    val lendingCommitStatus: Boolean = false,
    // P7-06 06.B (D-177; spec section 3): the composition root bound the backup-export use case.
    // A pure field probe, never an invocation, so the host renders the export entry only when the
    // surface exists (the "no dead affordance" convention).
    val backupExport: Boolean = false,
    // P7-06 06.D (D-182; spec section 6): the composition root bound the restore use cases. Same
    // pure-probe convention as [backupExport].
    val backupRestore: Boolean = false,
    // P7-07 07.D (D-184; spec section 5): the composition root wired the budget month read
    // ([QueryBudgetMonth]) AND the configuration write ([SaveBudgetConfiguration]). A pure
    // field probe, never an invocation, so the host renders no dead budget affordance.
    val budget: Boolean = false,
    // P7-09 09.C (D-225 Q20; spec section 6.2): the composition root wired the monthly-widget
    // snapshot read ([QueryWidgetMonthlySnapshot]). Same pure-probe convention as [budget]; the
    // widget provider checks it to distinguish "unwired surface" from a genuinely failed read.
    val widgetMonthlySnapshot: Boolean = false,
    // P8-01a i3a (D-308; spec section 2.2): the four reconciliation ports the composition root bound
    // to the lease scope — the read face, the candidate proposal, the bind and the confirm use case.
    // The queue needs the read face, the detail needs all four, and the import row's entry needs the
    // read face + proposal; the host combines them so no affordance is ever dead.
    val accountReconciliationRead: Boolean = false,
    val accountReconciliationPropose: Boolean = false,
    val accountReconciliationBind: Boolean = false,
    val accountReconciliationConfirm: Boolean = false,
    // P8-02 i2a (D7-7; spec section 2.4): the composition root bound the search read use case to the
    // lease scope. A pure field probe, never an invocation, so the HOME capsule is rendered only
    // when the surface exists (the same "no dead affordance" convention as the fields above).
    val search: Boolean = false,
    // P8-03 i2b (D-312; spec sections 2.2/4): the refund entry's wiring probes. The candidate read,
    // the submit use case and the unknown-commit resolver are built once per graph and live on the
    // facade, so these are facade field reads (never an invocation). The entry is offered only when
    // ALL THREE exist — a read without a write would render a picker whose confirm cannot land.
    val manualRefundCandidateRead: Boolean = false,
    val manualRefundSubmit: Boolean = false,
    val manualRefundRecovery: Boolean = false,
    // P8-05 批 b (D-331 spec D-E8; V-7): the composition root bound the readable-export launch.
    // A pure field probe, never an invocation, so the drawer renders the 导出账目 row only when
    // the surface exists (the same "no dead affordance" convention as [backupExport]).
    val readableExport: Boolean = false,
    // P8-06 batch b (D-343 section 3.2.2): the composition root's catalog session
    // built the account-postings read. A pure field probe, never an invocation, so the asset row
    // renders the account-flow entry only when the surface can actually be read.
    val p806AccountPostings: Boolean = false,
    // P8-06 batch b (D-343 sections 3.1/3.7): the composition root's catalog session built the
    // report read. A pure field probe, never an invocation, so the analysis page renders the report
    // region only when the surface can actually be read.
    val p806Report: Boolean = false,
    // P8-06 batch 3 (D-362 1; spec sections 3.9/3.10.4): the composition root's catalog session
    // built the drilldown read. A pure field probe, never an invocation, so the report region
    // renders its period/category entries only when the drilldown page can actually be read.
    val p806Drilldown: Boolean = false,
    // P8-06 batch 4 (D-362 1; spec sections 3.7/3.8/3.10): the composition root's catalog session
    // built the calendar read. A pure field probe, never an invocation, so the HOME month row
    // renders the 收支日历 entry only when the month can actually be read.
    val p806Calendar: Boolean = false,
    // B15 (T20): the composition root's catalog session built the single-snapshot cashflow
    // forecast read. A pure field probe, never an invocation.
    val p806CashflowForecast: Boolean = false,
    // D-376 batch 2: the preview prefill surface — the bounded session-prefill read, the account
    // mapping read, the merchant memory and the lazy fallback creator. All four feed one projection,
    // so the host renders no prefill affordance unless the whole bounded read half exists.
    val importPreviewPrefill: Boolean = false,
    // D-376 batch 2: the account-link mapping WRITE half (the explicit "remember this account"
    // action). Kept separate from the read probe so a root that can read a preview but cannot
    // persist a choice never presents a save action whose write would silently do nothing.
    val importAccountLinking: Boolean = false,
    /**
     * D-376 batch 3A: the bounded latest-imported-month read is wired. A pure field probe, never
     * an invocation; the host's overview refresh reads the month only when this is true.
     */
    val importLatestMonth: Boolean = false,
) {
    /** The queue surface (entry A) is reachable: the read face is wired. */
    val accountReconciliationQueue: Boolean
        get() = accountReconciliationRead && accountReconciliationPropose

    /** The candidate/confirm/audit surface is fully reachable: all four ports are wired. */
    val accountReconciliationDetail: Boolean
        get() = accountReconciliationRead && accountReconciliationPropose && accountReconciliationBind && accountReconciliationConfirm

    /** P8-03 i2b: the refund-receipt entry is fully reachable — read, submit and recovery all wired. */
    val manualRefundEntry: Boolean
        get() = manualRefundCandidateRead && manualRefundSubmit && manualRefundRecovery

    /**
     * D-372 batch 4: the route-replacement surface is fully reachable — the bounded preview read,
     * the `route_replace` execute use case, the one-allocation id mint and the standalone
     * lost-commit resolver. A missing preview renders no entry; a missing write/recovery half
     * keeps the entry hidden too, so the host never offers a replacement whose Unknown outcome it
     * could not resolve by hand (the manual-refund composite's discipline).
     */
    val routeReplacement: Boolean
        get() =
            importRouteReplacementPreview &&
                routeReplacementCommit &&
                routeReplacementFormalIdSource &&
                routeReplacementRequestIdSource &&
                routeReplacementRecovery
}

/**
 * P7-09 09.C (D-225 Q20; spec sections 6.2/6.3): the outcome of one lease-scoped widget snapshot
 * read. [Read] carries the application-layer snapshot (including the generation the read ran
 * under); the other two members are the honest "no snapshot" cases — the surface is unwired, or the
 * runtime is not Ready — both of which the widget renders as the typed 不可用 state, never as a zero.
 */
sealed interface WidgetSnapshotOutcome {
    data class Read(
        val snapshot: WidgetMonthlySnapshot,
    ) : WidgetSnapshotOutcome

    /** No widget snapshot surface is wired in this composition root. */
    data object SurfaceAbsent : WidgetSnapshotOutcome

    /** The runtime is not Ready (starting/quiescing/closed); the read did not run. */
    data object RuntimeNotReady : WidgetSnapshotOutcome
}

/**
 * P7-06 06.B (D-177; spec sections 3.1/3.2): one export launch — the request resolved for the
 * active generation plus the generation it was resolved under. The generation lets the host's
 * landing hop discard a result captured under a superseded graph ([LedgerLeaseScope.isCurrentGeneration]),
 * because [BackupExportResult] itself carries none.
 */
class BackupExportLaunch(
    val request: BackupExportRequest,
    val generation: Generation,
)

/**
 * P7-06 06.D (D-182; spec section 6, P2-7): one restore-preflight launch — the request resolved for
 * the active generation plus the generation it was resolved under, for the same landing-discard
 * rule as [BackupExportLaunch]. The request carries the composition-root-injected section 5.4
 * whitelist (`{1, 31, 32, 33}`) and `currentSupportedSchemaVersion()`; the shared host never hard-codes
 * either.
 */
class RestorePreflightLaunch(
    val request: RestorePreflightRequest,
    val generation: Generation,
)

/**
 * P7-06 06.D (D-182; spec section 6, P2-7): the composition-root restore wiring bound to
 * [LedgerLeaseScope]. The whitelist `{1, 31, 32, 33}` is the section 5.4 RULING (v1 conditionally admitted
 * on the device-evidenced strict-migration leg, A04 outstanding; v32 carries the same
 * conditional-admission status on its `P707BudgetConfigMigrationV32ToV33Test` strict-migration leg,
 * A04 outstanding; v33 carries the same conditional-admission status on its
 * `P708TagMerchantV33ToV34MigrationTest` strict-migration leg, A04 outstanding) and `currentSchemaVersion` comes
 * from `currentSupportedSchemaVersion()` in ledger-data — both are injected here, never duplicated
 * in the shared host.
 */
class RestoreHostWiring(
    val preflight: RestorePreflightUseCase,
    val confirm: ConfirmBackupRestoreUseCase,
    /** The section 5.4 wiring whitelist: the versions the preflight's strict migration may accept. */
    val supportedSourceVersions: Set<Long>,
    /** The schema version this build supports (`currentSupportedSchemaVersion()`, P2-6). */
    val currentSchemaVersion: Long,
)

/**
 * The target of one graph open (section 3.2 / 4.5): [allowCreateOnOpen] is true ONLY for a
 * genuine fresh install, so no non-fresh path can let the create-on-open factory build an empty
 * ledger.
 */
data class LedgerOpenTarget(
    val mainFile: String,
    val allowCreateOnOpen: Boolean,
)

/**
 * Section 5.1 steps 1-4 plus the rule 1 legacy upgrade, shared by both composition roots: resolve
 * the stable storage, perform the non-destructive upgrade when a legacy database exists, open the
 * selected generation through [openGraph] and publish the atomic pointer. Throws
 * [LedgerStorageRejectedException] (fail-closed) or propagates an open failure.
 *
 * Post-open failure cleanup (review Fix 3): the graph is opened BEFORE the pointer publish (the
 * frozen rule 1 (c) -> (d) order), so a failure in the remaining fallible steps
 * ([publishActivePointer] / [removeLegacyFiles]) must close the graph before rethrowing —
 * otherwise the platform driver leaks. [closeGraph] is the composition root's own close action.
 *
 * KNOWN RESIDUAL (registered, not implemented in 06.1; assigned to 06.D): a crash AFTER the fresh
 * install creates the generation directory and the database but BEFORE the pointer publish leaves
 * a generation directory with no pointer. Section 3.2 rule 4 makes that a permanent
 * `POINTER_MISSING` fail-closed (never a silent empty database), and 06.1 has no recovery for it.
 * The spec section 3.2 rule-2 cleanup (and its 06.D counterpart) is deliberately out of 06.1
 * scope; this is the registered residual the review asked to record.
 */
fun <G> openStableStorageLedger(
    fileSystem: LedgerFileSystem,
    layout: LedgerStorageLayout,
    legacyMainFile: String?,
    closeGraph: (G) -> Unit,
    openGraph: (LedgerOpenTarget) -> G,
): G {
    val plan =
        when (val resolution = resolveLedgerStorage(fileSystem, layout, legacyMainFile)) {
            is LedgerStorageResolution.Planned -> resolution.plan
            is LedgerStorageResolution.Rejected -> throw LedgerStorageRejectedException(resolution.failure)
        }
    // P7-06 06.B (D-177; spec section 6): sweep the private backup staging on every start. A
    // process killed mid-export leaves its snapshot/container behind; this is the spec's
    // "next start" cleanup fallback. It runs before any export can begin and is best effort
    // (never fails startup), and it only removes the frozen staging prefixes.
    sweepBackupStaging(fileSystem, layout)
    return when (plan) {
        is LedgerStoragePlan.OpenGeneration ->
            openGraph(
                LedgerOpenTarget(plan.mainFile, allowCreateOnOpen = false),
            )
        is LedgerStoragePlan.FreshInstall -> {
            // Rule 3: the ONLY path allowed to let the factory create the database. The pointer is
            // published only after a successful open + authoritative read-back, so a later start
            // selects this generation through the pointer.
            fileSystem.createDirectories(plan.generationDirectory)
            val graph = openGraph(LedgerOpenTarget(plan.mainFile, allowCreateOnOpen = true))
            try {
                publishActivePointer(fileSystem, layout, 1)
            } catch (failure: Throwable) {
                runCatching { closeGraph(graph) }
                throw failure
            }
            graph
        }
        is LedgerStoragePlan.UpgradeLegacy -> {
            // Rule 1, the frozen non-destructive order: (a) copy, (b) fsync the new set, (c) open
            // and authoritative-read-back, (d) publish the atomic pointer (+ dir fsync), and only
            // then (e) remove the legacy files. Any throw leaves the legacy set untouched.
            stageLegacyUpgrade(fileSystem, plan.legacyMainFile, plan.generationDirectory, plan.mainFile)
            if (!isUsableSqliteMainFile(fileSystem, plan.mainFile)) {
                // A legacy file that is not a usable SQLite database must never reach the
                // create-on-open factory (section 4.5).
                throw LedgerStorageRejectedException(LedgerStorageFailure.ACTIVE_GENERATION_UNUSABLE)
            }
            val graph = openGraph(LedgerOpenTarget(plan.mainFile, allowCreateOnOpen = false))
            try {
                publishActivePointer(fileSystem, layout, 1)
                removeLegacyFiles(fileSystem, plan.legacyMainFile)
            } catch (failure: Throwable) {
                // The open already succeeded, so the driver exists: close it before rethrowing so
                // a post-open failure never leaks the graph/driver.
                runCatching { closeGraph(graph) }
                throw failure
            }
            graph
        }
    }
}
