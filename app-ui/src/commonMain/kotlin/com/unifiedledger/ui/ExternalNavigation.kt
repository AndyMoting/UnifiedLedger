package com.unifiedledger.ui

import com.unifiedledger.application.EntryType

/**
 * P7-09 09.0 (spec sections 2.1/3; D-225): the NEUTRAL inbound navigation request family.
 *
 * The Android composition root validates a platform entry (a share Intent, a launcher
 * shortcut) into exactly one of these four requests; commonMain never sees a `Uri`, a file
 * name or any platform object (the [ImportFilePickPort] boundary discipline, spec section
 * 2.1). The requests only express ROUTING — they never carry a formal-ledger write, a
 * snapshot or an authorization time.
 *
 * The exact sealed shape and the rejection-code family are spec section 8 open item 1; the
 * shape below is this batch's implementation of the frozen semantics (registered in the
 * batch report).
 */
sealed interface ExternalNavigationRequest {
    /** 记支出/记收入 直达既有录入流 (spec section 2.1 `OpenNewEntry(type)`). */
    data class OpenNewEntry(
        val type: EntryType,
    ) : ExternalNavigationRequest

    /**
     * 受控文件分享的导入 (spec section 2.1 `OpenImport(deliveryId)`). [deliveryId] is the
     * locally minted opaque inbound identity (spec section 2.2/4) — it is never a URI, a file
     * name, a content hash or any personal identifier, and it is the ONLY key the idempotent
     * re-consumption guarantee uses.
     */
    data class OpenImport(
        val deliveryId: String,
    ) : ExternalNavigationRequest

    /** 回到应用当前月份/看账 (spec section 2.1 `OpenCurrentMonth`). */
    data object OpenCurrentMonth : ExternalNavigationRequest

    /**
     * 打开既有 IMPORT 面 (D-226 authorization; spec section 2.1 `OpenImportTab`). This is the
     * launcher shortcut's 导入 leg: it NAVIGATES to the existing IMPORT surface (the 09.A/09.C
     * import review projection) and does NOT start a new import flow and carries NO file, NO
     * `deliveryId` and no platform object. It is deliberately distinct from [OpenImport], which
     * is the controlled single-file share's import and always waits for the capability matrix's
     * format choice (spec section 2.3).
     */
    data object OpenImportTab : ExternalNavigationRequest
}

/**
 * P7-09 09.0 (spec section 3): why an inbound request is being held instead of routed. The
 * value names the ROUTING TABLE row that produced the hold, so the visible Busy surface can
 * say what the app is waiting for without leaking any inbound payload.
 */
enum class ExternalNavigationHoldReason {
    /** 启动 / 失败重试: waiting for `Ready`; a startup failure does not consume the request. */
    STARTUP_NOT_READY,

    /** Editing: the user has an unsaved draft; retain or discard-and-switch is the user's call. */
    DRAFT_IN_PROGRESS,

    /** AwaitingConfirmation: the confirmation snapshot is pending the user's explicit decision. */
    CONFIRMATION_PENDING,

    /** Submitting / UnknownCommit: a commit is in flight or unresolved (不自动续批). */
    COMMIT_IN_FLIGHT,

    /** ImportBatchSubmitting / 未决批次: a batch run is in flight (不自动续批). */
    IMPORT_BATCH_IN_FLIGHT,

    /** A second platform file pick arrived while one intake pipeline is already running. */
    IMPORT_INTAKE_IN_FLIGHT,

    /** P7-06 quiesce / 换库: navigation is postponed until the new generation is verified. */
    RUNTIME_QUIESCED,

    /**
     * A share import is held until the user picks a format from the Android capability matrix
     * (spec section 2.3: the inbound file must NOT be delivered into the old channel that has no
     * `pendingImportFormat`).
     */
    IMPORT_FORMAT_REQUIRED,

    /**
     * P7-09 09.A closed loop (spec section 4; invariant 5): the retained share source could not be
     * read — the temporary content grant expired/was revoked before the read, a read failed, or the
     * process died and the source is gone. This is the typed re-share prompt's reason: the pending
     * slot is cleared, zero formal effect, and the user is told to share the file again (never a
     * silent drop). An over-16-MiB source is NOT this reason — see [IMPORT_SOURCE_TOO_LARGE].
     */
    IMPORT_SOURCE_UNAVAILABLE,

    /**
     * P7-09 09.A closed loop (spec section 2.3 line 128; section 4; invariant 5), P709-A02 error
     * mapping: the retained share source was READABLE but the bounded read refused it for exceeding
     * the frozen 16 MiB bound, so nothing was parsed and the whole import had zero formal effect.
     * This is its own reason rather than [IMPORT_SOURCE_UNAVAILABLE] because the grant is intact:
     * telling the user the source is gone (and to re-share it) misstates the cause, and re-sharing
     * the same oversize file could never succeed. The pending slot is cleared and the strip states
     * the bound plus the zero effect.
     */
    IMPORT_SOURCE_TOO_LARGE,

    /**
     * P7-09 09.A (spec section 2.3; ACC-D-SHARE-02): the inbound share was REFUSED by the
     * validation face — a non-`ACTION_SEND` action, a non-`content://` stream, several streams, a
     * conflicting/unusable stream extra, no read grant, or a declared size over the frozen bound.
     * Nothing was opened, read or written and NO request exists to route, so this strip is the only
     * surface the refusal can appear on: leaving it out is the `-> Unit` silent drop the frozen
     * contract forbids. The precise vector travels display-safely on
     * [ExternalNavigationBusy.shareRejection].
     */
    IMPORT_REJECTED,

    /** The request's target is not routable from the current state in this slice. */
    UNROUTABLE_TARGET,
}

/**
 * P7-09 09.0 / T4 (spec sections 1.7/2.2): the VISIBLE Busy/待处理 result of a host-side
 * blocked operation that is not itself a held navigation request — today the second platform
 * file pick that arrived while one intake pipeline was already running (the former
 * `-> Unit` silent drop). [reason] names why the operation could not start; the strip carries
 * no URI, file name or amount.
 */
data class ExternalNavigationBusy(
    val reason: ExternalNavigationHoldReason,
    /**
     * P7-09 09.A (spec section 2.3; ACC-D-SHARE-02): the precise refusal vector when [reason] is
     * [ExternalNavigationHoldReason.IMPORT_REJECTED], otherwise null. Display-safe by construction:
     * the strip's copy is chosen from this value alone and carries no URI, file name, amount or
     * exception text.
     */
    val shareRejection: ShareRejectionReason? = null,
)

/**
 * P7-09 09.A (spec section 2.3; ACC-D-SHARE-02): the display-safe identity of ONE refused inbound
 * share. It mirrors the platform validator's typed codes (`ShareIntakeRejection` in
 * `android-app`) without importing a platform type into common code, so the visible refusal can say
 * WHY without carrying the inbound payload.
 */
enum class ShareRejectionReason {
    /** The action was not exactly `ACTION_SEND` (e.g. `ACTION_SEND_MULTIPLE`). */
    UNSUPPORTED_ACTION,

    /** The Intent carried no stream extra and no ClipData item at all. */
    MISSING_STREAM,

    /** More than one stream (an `EXTRA_STREAM` list, or several ClipData items). */
    MULTIPLE_STREAMS,

    /** `EXTRA_STREAM` and `ClipData` disagreed about which stream is being shared. */
    CONFLICTING_STREAM,

    /** The stream was not a `content://` URI (`file://`, `http(s)://`, an opaque scheme). */
    NON_CONTENT_URI,

    /** The stream URI was not readable: no grant, or a grant withdrawn before the read. */
    STREAM_NOT_READABLE,

    /** The stream extra was present but unusable (wrong type, an unknown key, a null URI). */
    MALFORMED_EXTRAS,

    /** The sender's declared size already exceeded the frozen 16 MiB L0 bound. */
    DECLARED_SIZE_EXCEEDS_LIMIT,

    /**
     * The Intent carried no usable share surface at all. **Reserved: unreachable today** (the platform
     * validator rejects a stream-less share as [MISSING_STREAM] first), kept only so this display
     * identity mirrors the platform enum one-to-one.
     */
    NOT_A_SHARE,
}

/**
 * P7-09 09.0 (spec section 2.2): THE single pending slot. At most one inbound request may be
 * held; there is no unbounded queue and no silent drop (D-225 Q19). A second request arriving
 * while one is held does NOT overwrite it — [awaitingUserDecision] turns true and [displaced]
 * carries the incoming request until the user explicitly retains or replaces (the replace is
 * an explicit confirmation; spec sections 2.2/3).
 *
 * [request] is the held request, [holdReason] names the routing-table row that held it, and
 * the whole value is display-safe: no URI, no file name, no amount.
 */
data class PendingExternalNavigation(
    val request: ExternalNavigationRequest,
    val holdReason: ExternalNavigationHoldReason,
    /** True once a second request arrived and the user must explicitly retain or replace. */
    val awaitingUserDecision: Boolean = false,
    /** The incoming request displaced by [request] while [awaitingUserDecision] is true. */
    val displaced: ExternalNavigationRequest? = null,
)

/**
 * P7-09 09.0 (spec section 3): the pure routing decision for one inbound request against the
 * current application state. Extracted from the host so the frozen state table is
 * JVM-assertable without a Compose harness (the `P503HostCoordinator` precedent).
 */
sealed interface ExternalNavigationDecision {
    /** Route now, without a formal-ledger write (Idle → existing editor / import / 看账). */
    data class Routed(
        val request: ExternalNavigationRequest,
    ) : ExternalNavigationDecision

    /**
     * Hold the request in the single pending slot with a visible Busy result. [pending] is the
     * slot value the host lands; the state is otherwise untouched (no requestId, no
     * confirmation snapshot and no authorization time is changed).
     */
    data class Held(
        val pending: PendingExternalNavigation,
    ) : ExternalNavigationDecision

    /**
     * A request is already held: the original is RETAINED (never overwritten) and the incoming
     * one is carried as [PendingExternalNavigation.displaced] until the user explicitly
     * retains or replaces (spec section 2.2).
     */
    data class RetainOrReplace(
        val existing: PendingExternalNavigation,
        val incoming: ExternalNavigationRequest,
    ) : ExternalNavigationDecision

    /** Startup has not concluded: the host keeps the request until the runtime is Ready. */
    data class DeferredUntilReady(
        val request: ExternalNavigationRequest,
    ) : ExternalNavigationDecision
}

/**
 * P7-09 09.0 (spec section 4): whether a request is routable into the existing editor without a
 * formal-ledger write. Only EXPENSE and INCOME are implemented entry flows in this slice; the
 * remaining entry types are held as [ExternalNavigationHoldReason.UNROUTABLE_TARGET] rather
 * than silently dropped or routed into a dead editor.
 */
internal fun isRoutableNewEntryType(type: EntryType): Boolean = type == EntryType.EXPENSE || type == EntryType.INCOME

/**
 * P7-09 09.0 (spec sections 2.1/2.2; D-225 Q19): the composition-root channel for inbound neutral
 * navigation requests (the [ImportFilePickResultChannel] precedent). The platform adapter validates
 * a received Intent into a request and delivers it here; the shared host subscribes via
 * [subscribe] and forwards it to the routing gate.
 *
 * The channel BUFFERS one undelivered request: a request received in `Activity.onCreate`, before
 * the composition has subscribed, must not be lost (spec section 2.2: no silent drop). The buffer is
 * depth ONE — a second request arriving while nothing can take it replaces the first (the transport
 * staging area drains into the reducer's authoritative single pending slot, which is where the
 * retain-or-replace decision lives). No unbounded queue exists here either.
 *
 * P7-09 09.A delivery-order rule (spec section 2.2; ACC-D-SHARE-01): a request is delivered only to
 * the RESUMED host, identified by the host token the adapter binds at subscribe time. A subscription
 * alone does not qualify. Device evidence (`local/artifacts/p709-share-delivery/`): a share delivered
 * through the create path is accepted by the intake (`entry.inboundIntake kind=OpenImport`) yet
 * renders nothing, because the PREVIOUS instance still owned the subscription while the new one was
 * being created; bringing the previous instance forward showed the very same request. Buffering until
 * the bound, resumed host can take it keeps the request on the staging slot this transport already
 * owns and hands it to the host that is actually visible — exactly once. Each host keeps its own
 * binding, so a non-visible instance can neither take a delivery nor disarm another by disposing.
 */
class ExternalNavigationChannel {
    // Per-host bindings, compared by IDENTITY (`===`) on all three paths — write, lookup, removal.
    // The adapter hands in a stable platform object (the Activity); two value-equal hosts must never
    // share an entry. A map would key writes by `equals` while the other two paths compare identity.
    private val bindings = mutableListOf<Binding>()

    private class Binding(
        val token: Any,
        val listener: (ExternalNavigationRequest) -> Unit,
    )

    // ACC-D-SHARE-02: the refusal notices ride the SAME identity/resume discipline as requests, but
    // on their own bindings and their own depth-one slot — a refusal is not a request and must never
    // occupy or displace the single pending request slot.
    private val rejectionBindings = mutableListOf<RejectionBinding>()

    private class RejectionBinding(
        val token: Any,
        val listener: (ShareRejectionReason) -> Unit,
    )

    private var bufferedRejection: ShareRejectionReason? = null
    private var buffered: ExternalNavigationRequest? = null
    private var resumedToken: Any? = null

    // ACC-D-SHARE-02 (device finding): the two staging slots drain in a FIXED order (request, then
    // refusal), so an OLDER parked refusal could surface next to a NEWER accepted request — the stale
    // notice the delivery-time clear is meant to prevent. A monotonic sequence plus the newest
    // delivered request's sequence lets a superseded refusal be dropped at drain time (and a refusal
    // that arrives AFTER the request is kept, which is the case the clear must not swallow).
    //
    // THREAD CONTRACT: this whole class is main-thread confined (every caller is an Activity lifecycle
    // callback, a receiver's onReceive, or a composition callback), so the counters below are plain
    // Longs. A background caller would silently lose the ordering guarantee rather than fail loudly.
    private var sequence: Long = 0
    private var bufferedSequence: Long = 0
    private var bufferedRejectionSequence: Long = 0
    private var lastDeliveredRequestSequence: Long = 0

    /**
     * Delivers one neutral request to the RESUMED host's binding, or parks it (depth one).
     *
     * A host that is bound but not resumed is never handed work; a host that is resumed but has no
     * binding (a composition that has not subscribed yet, or one that was unbound) leaves the request
     * parked until it binds — never dropped. Every bound host keeps its own entry, so an instance that
     * is not visible can neither steal a delivery nor disarm another instance by disposing.
     */
    fun deliver(request: ExternalNavigationRequest) {
        val issued = ++sequence
        val resumed = resumedToken
        val listener = if (resumed != null) listenerFor(resumed) else null
        if (listener == null) {
            buffered = request
            bufferedSequence = issued
            StartupTrace.emit("channel.deliver parked")
        } else {
            lastDeliveredRequestSequence = issued
            listener(request)
            StartupTrace.emit("channel.deliver direct")
        }
    }

    /**
     * Binds (or, with `null`, unbinds) THIS token's listener; another token's binding is untouched.
     * A parked request drains exactly once, and only into the resumed host's binding.
     *
     * @param token the host this binding belongs to. It MUST be identity-unique and is matched with
     *   `===` on every path (write, lookup, removal): pass the stable platform object (the Activity),
     *   never a value-equal stand-in — such a token would not be recognised as the same host.
     * @param listener receives the next request while `token` is the resumed host; `null` unbinds.
     */
    fun subscribe(
        token: Any?,
        listener: ((ExternalNavigationRequest) -> Unit)?,
    ) {
        if (token == null) {
            StartupTrace.emit("channel.subscribe ignored reason=nullToken")
            return
        }
        removeBinding(token)
        if (listener != null) bindings += Binding(token, listener)
        drainToResumedHost()
    }

    /**
     * The Activity adapter reports that [token] is resumed. The token MUST be identity-unique (the
     * Activity instance); the channel matches bindings by `===`, so a value-equal token would not be
     * recognised.
     */
    fun onHostResumed(token: Any) {
        resumedToken = token
        drainToResumedHost()
        drainRejectionToResumedHost()
    }

    /** The Activity adapter reports that [token] is paused; only the resumed host may take work. */
    fun onHostPaused(token: Any) {
        if (resumedToken != null && resumedToken === token) resumedToken = null
    }

    /**
     * P7-09 09.A (spec section 2.3; ACC-D-SHARE-02): reports that an inbound share was REFUSED by the
     * validation face. There is no request to route, so this never touches the request buffer or the
     * single pending slot; the notice is parked (depth one) until the bound, RESUMED host can show it
     * — a refusal parked on a non-visible instance would be the same silent drop in a new place.
     */
    fun notifyShareRejection(reason: ShareRejectionReason) {
        // A refusal reported NOW is newer than anything already delivered, so it is never superseded at
        // issue time — the drop only applies to a refusal that was PARKED before a request was delivered
        // (see [drainRejectionToResumedHost]). No issue-time guard exists because none is reachable.
        val issued = ++sequence
        val resumed = resumedToken
        val listener = if (resumed != null) rejectionListenerFor(resumed) else null
        if (listener == null) {
            bufferedRejection = reason
            bufferedRejectionSequence = issued
            StartupTrace.emit("channel.rejection parked")
        } else {
            listener(reason)
            StartupTrace.emit("channel.rejection direct")
        }
    }

    /**
     * Binds (or, with `null`, unbinds) THIS token's refusal listener; another token's binding is
     * untouched, a parked refusal drains exactly once, and only into the resumed host's binding.
     * [token] obeys the same identity rule as [subscribe].
     */
    fun subscribeShareRejections(
        token: Any?,
        listener: ((ShareRejectionReason) -> Unit)?,
    ) {
        if (token == null) {
            StartupTrace.emit("channel.subscribeRejections ignored reason=nullToken")
            return
        }
        removeRejectionBinding(token)
        if (listener != null) rejectionBindings += RejectionBinding(token, listener)
        drainRejectionToResumedHost()
    }

    private fun rejectionListenerFor(token: Any): ((ShareRejectionReason) -> Unit)? = rejectionBindings.firstOrNull { it.token === token }?.listener

    private fun removeRejectionBinding(token: Any) {
        val iterator = rejectionBindings.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().token === token) {
                iterator.remove()
                return
            }
        }
    }

    private fun drainRejectionToResumedHost() {
        val parked = bufferedRejection ?: return
        val resumed = resumedToken ?: return
        val listener = rejectionListenerFor(resumed) ?: return
        if (bufferedRejectionSequence < lastDeliveredRequestSequence) {
            // The newer accepted request was drained first in this same resume: the parked refusal is
            // older than it and must not reappear beside the fresh share face.
            bufferedRejection = null
            StartupTrace.emit("channel.rejection dropped reason=supersededAtDrain")
            return
        }
        bufferedRejection = null
        StartupTrace.emit("channel.rejection drained")
        listener(parked)
    }

    private fun listenerFor(token: Any): ((ExternalNavigationRequest) -> Unit)? = bindings.firstOrNull { it.token === token }?.listener

    private fun removeBinding(token: Any) {
        val iterator = bindings.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().token === token) {
                iterator.remove()
                return
            }
        }
    }

    private fun drainToResumedHost() {
        val resumed = resumedToken ?: return
        val pending = buffered ?: return
        val listener = listenerFor(resumed) ?: return
        // Recorded BEFORE the listener runs: the host may dispatch another notification synchronously.
        lastDeliveredRequestSequence = bufferedSequence
        buffered = null
        StartupTrace.emit("channel.drain delivered")
        listener(pending)
    }
}

/**
 * P7-09 09.0 (spec section 2.2): the RETAIN action — the original request stays held and the
 * displaced incoming request is discarded; the slot's [PendingExternalNavigation.request] and
 * its requestId/snapshot/authorization semantics are untouched.
 */
internal fun retainPendingExternalNavigation(pending: PendingExternalNavigation): PendingExternalNavigation = pending.copy(awaitingUserDecision = false, displaced = null)

/**
 * P7-09 09.0 (spec section 2.2): the explicit REPLACE confirmation. The slot's held request
 * becomes the incoming one (carried in [PendingExternalNavigation.displaced] while awaiting the
 * decision); nothing else about the current surface is touched — a replace never rewrites the
 * in-flight commit's requestId, its confirmation snapshot or its authorization time.
 */
internal fun replacePendingExternalNavigation(pending: PendingExternalNavigation): PendingExternalNavigation {
    val incoming = pending.displaced ?: return pending.copy(awaitingUserDecision = false)
    return PendingExternalNavigation(request = incoming, holdReason = pending.holdReason)
}
