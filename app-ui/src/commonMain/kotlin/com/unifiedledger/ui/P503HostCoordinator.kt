package com.unifiedledger.ui

import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.CountImportDuplicateCandidatesForSession
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.QueryImportDuplicateReviewsForSessionMemberPage
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlin.concurrent.Volatile

/**
 * R1 (spec 6.2/7.3, D-027): a successful catalog command must refresh the authoritative read
 * model too, not just the management projection. HOME's balances/transaction lines come from
 * `queryCurrentState`, which reads through the refreshed catalog session, so the host re-queries
 * it and dispatches the ordinary `RefreshResult`. Rejections/conflicts never refresh.
 */
internal fun shouldRefreshReadModelAfterCatalogCommand(result: CatalogCommandResult): Boolean = result is CatalogCommandResult.Accepted || result is CatalogCommandResult.NoChange

/**
 * P702SPEC-03: a successful counterparty create/rename must refresh the option projections
 * (the LEND/COLLECT editors read the directory through them); a typed rejection is absorbed
 * safely — no refresh, no dispatch, and the open dialog keeps the typed text.
 */
internal fun shouldRefreshOptionsAfterCounterpartyCommand(result: CounterpartyCommandResult): Boolean = result !is CounterpartyCommandResult.Rejected

/**
 * F1 (N-5): a catalog management outcome may only be published while the overview is still on
 * screen. [P503App]'s read-model re-query can fail into `InfrastructureFailure(READ)`, a state
 * with no transition for `CatalogCommandCompleted`/`CatalogSnapshotRefreshed`; dispatching one
 * there would hit the reducer's `unhandled` branch and throw from a coroutine/UI callback. Keep
 * the recoverable read-failure page as the visible state instead: the management projection is
 * re-read fresh from the facade whenever the user next opens the ACCOUNTS tab, so no user-visible
 * information is lost by not publishing the banner. Returns whether the event was dispatched.
 */
internal fun dispatchCatalogOutcomeIfOverview(
    currentState: P503AppState,
    event: P503UiEvent,
    dispatch: (P503UiEvent) -> Unit,
): Boolean {
    if (currentState !is P503AppState.OverviewEmpty && currentState !is P503AppState.ImportBatchConfirm) return false
    dispatch(event)
    return true
}

/** Runs on the UI event thread without suspension; obsolete screen callbacks do no work. */
internal fun dispatchCurrentP503Action(
    expectedState: P503AppState,
    currentState: P503AppState,
    event: () -> P503UiEvent,
    dispatch: (P503UiEvent) -> Unit,
    afterDispatch: () -> Unit = {},
) {
    if (currentState !== expectedState) return
    dispatch(event())
    afterDispatch()
}

/**
 * D-S2-4 (spec §3.6; D-374 section 3.6): the ONE place the appearance settings are written into their
 * port. The reducer deliberately returns the state untouched for these events (its central guard says
 * why), so this function — not the state machine — is what turns the user's intent into the durable
 * fact: the port is snapshot state, so the write recomposes the settings page and the theme that read
 * it, and the Android implementation persists it on its own file. 2026-12-11 界面修订（计划 D14）：
 * 玻璃档位不再是设置项。
 *
 * Returns whether [event] was one of the settings (and was therefore applied). A port that throws is the
 * port's problem, not the reducer's: nothing here touches an amount, a write path or the semantics
 * tree, so a failed preference write can never change what the ledger says.
 */
internal fun applyAppearanceSettingsEvent(
    preferences: AppearancePreferences,
    event: P503UiEvent,
): Boolean =
    when (event) {
        is P503UiEvent.SelectAppearanceMode -> {
            preferences.setAppearance(event.mode)
            true
        }
        P503UiEvent.ToggleAmountMask -> {
            // The event carries no value on purpose: the port owns the current one, so the toggle can
            // never disagree with what the settings page is showing.
            preferences.setAmountMasked(!preferences.amountMasked())
            true
        }
        else -> false
    }

/**
 * P7-09 09.C (spec section 6.4; D-225 Q20): the platform-neutral observation seam of the FIRST
 * widget refresh leg — "已知正式写入成功/恢复成功的合并失效". A confirmed formal write or restore
 * changes the shared monthly snapshot's inputs, so every widget instance on screen must be
 * invalidated (re-rendered) without waiting for the platform period (`≥30 分钟`) or a user refresh.
 *
 * [P503App] reports every determinate landing through this observer at the SAME points it already
 * uses for the authoritative refresh — [P503HostCoordinator.onP705EffectiveSurfaceChanged]
 * (financial correction / void / restore, gated by `shouldRefreshAfterP705Commit`),
 * [P503HostCoordinator.onImportBatchConfirmed] (a fully terminal import batch run, gated by
 * `shouldArmImportBatchConfirmed`) and [P503HostCoordinator.decide]'s Created/NoChange/Recovered
 * branch (a manual entry success). The restore-switch closeout (换库, spec section 6.4) rides the
 * same callback from [P503App]'s restore-confirm landing. The widget leg therefore REUSES the
 * existing success judgements and adds NO second success rule: a typed rejection, a stale CAS, an
 * identity conflict, or a pure parse candidate never reaches it, so the widget can never react to a
 * non-effect.
 *
 * commonMain cannot name `AppWidgetManager`/`Context` (the spec section 2.1 platform boundary), so
 * the observer is a plain platform-neutral callback. The Android composition root supplies the
 * widget fan-out (the process holder's half of this seam); a root that wires nothing (desktop, the
 * JVM tests) keeps the no-op default. The callback carries no amount, no month and no ledger id — a
 * pure "your inputs changed" signal — so the spec section 6.5 hidden-state payload set is untouched.
 *
 * The observer is a NON-AUTHORITATIVE side effect: it is invoked best-effort through
 * [invalidateWidgetsBestEffort], so a failure in the widget fan-out can never disturb the
 * authoritative refresh chain or the post-landing re-request arms it rides beside.
 */
fun interface WidgetInvalidationObserver {
    /** Invalidates and re-renders every host-assigned widget instance (nothing else). */
    fun invalidateAllWidgets()
}

/**
 * P7-09 09.C (spec section 6.4; D-225 Q20): runs [WidgetInvalidationObserver.invalidateAllWidgets]
 * as a best-effort side effect. The widget fan-out is not authoritative — it is a convenience
 * re-render that the platform period and the user refresh also provide — so a throw inside it must
 * NEVER skip the authoritative bookkeeping that follows it (the P7-03 (e) monthly re-request arm,
 * the P7-07 budget arm, the `HostAction.RefreshAfterResult` return) nor escape into the composition
 * (a `LaunchedEffect(state)` evaluation or a landing hop). Swallowing the failure here is deliberate:
 * the widget simply keeps its previous render until the next platform period or manual refresh, and
 * the `asOf` line keeps the data's age visible.
 */
internal fun invalidateWidgetsBestEffort(observer: WidgetInvalidationObserver) {
    try {
        observer.invalidateAllWidgets()
    } catch (failure: Exception) {
        // Diagnostics only, through the established trace seam (event names + failure class name,
        // never an amount, never a ledger id): the widget fan-out is non-authoritative and carries
        // no amount. The `emit` itself never throws and never changes product behavior.
        StartupTrace.emit("widget.invalidation.skipped causeClass=${failure::class.simpleName}")
    }
}

/**
 * P8-06 batch b (D-343 sections 3.1.3/3.7): the analysis report region's initial-request decision —
 * the (a) leg of its own trigger set, kept pure so the JVM coordinator test holds it.
 *
 * One request is due when the ANALYSIS page is actually showing (the region renders there and
 * nowhere else), this graph wires the read, and nothing has been attempted yet: no payload, no
 * failure and nothing in flight. A tab switch, an unrelated recomposition, a month-card change or a
 * read-only return therefore never starts a second read of the same period.
 */
internal fun p806ReportInitialReadDue(state: P503AppState): Boolean {
    if (state !is P503AppState.OverviewEmpty) return false
    if (state.importSurface || state.selectedTab != P503Tab.ANALYSIS) return false
    // No slot yet: the region is not open. The HOST opens it (and gates on the wiring), so this
    // decision stays capability-agnostic — but the reducer still absorbs every intent on a slotless
    // page, so an unwired graph can never start a read either way.
    val slot = state.reportRegion ?: return true
    return !slot.unwired && !slot.loading && slot.landed == null && slot.failure == null
}

/**
 * P5-04.4 S5: pure Kotlin host-behavior coordinator (spec section 7).
 *
 * [P503App] is `@Composable`, so its host wiring (which pass-through callback a given state
 * evaluation should run and whether the automatic guard allows it) cannot be covered by a
 * plain JVM test. This coordinator extracts exactly that decision skeleton into a
 * non-`@Composable`, destination-injectable layer: it neither holds Compose state nor a
 * [P503LedgerFacade], and it never writes to the reducer or [P503AppState]. The heavy work
 * (coroutine scope, facade calls, events dispatched to the reducer) stays in [P503App] and is
 * passed in as the [onRefresh]/[onSubmit]/[onCheck] callbacks.
 *
 * Guard semantics:
 * - Automatic authoritative refresh after `Created`/`NoChange`/`Recovered`: exactly once per
 *   handled instance. [P503App] calls [decide] from `LaunchedEffect(state)`, which observes
 *   the state leaving a trigger state and re-arms the guard, so a later entry into the same
 *   object singleton fires again.
 * - Automatic unknown-commit check: exactly once per `UnknownCommit` entry, gated by
 *   `lastCheckOutcome == NONE` plus the per-instance guard.
 * - Manual retry (READ/SUBMISSION) and manual unknown-commit re-check reuse the same injected
 *   callbacks so the automatic and manual paths stay idempotent against duplicate evaluation.
 *
 * P7-03.C (D-145): the unified monthly payload re-request triggers are the FROZEN closed set
 * of spec section 6.2 (P703SPEC-04) and nothing else:
 * (a) initial load — the first overview evaluation ([decideMonthly]);
 * (b) `SelectMonth` — unconditional ([requestMonthlyNow], including the failure recovery
 *     re-dispatch of residual boundary (a));
 * (c) `AnalysisMonthShift` — only when the reduced shift actually moved the cursor inside the
 *     frozen SelectMonth domain (the G3 `analysisMonthShiftReRequest` decision, then
 *     [requestMonthlyNow]); an absorbed shift re-requests nothing;
 * (d) an effective-month change, including 本月 re-resolution across a clock rollover
 *     ([decideMonthly], C01);
 * (e) the authoritative refresh after each determinate success ([decide] arms the re-request;
 *     the host completes it via [consumeMonthlyReRequestAfterRefresh] once the refreshed
 *     overview lands — A-02 FIX-MONTH-1, D-152);
 * (f) a completed import batch confirmation dispatch run ([onImportBatchConfirmed] arms the
 *     same post-landing re-request — P7-03 FIX-STALE-1, D-153); per-item result landings and
 *     a pause/abandon of the run never re-request.
 * Tab switches, `CloseTransactionDetail`, ordinary refreshes and READ-retry recoveries never
 * re-request.
 */
internal class P503HostCoordinator(
    private val onRefresh: () -> Unit,
    private val onSubmit: (draft: TypedEntryDraft, requestId: RequestId) -> Unit,
    private val onCheck: (draft: TypedEntryDraft, requestId: RequestId) -> Unit,
    // P7-03.C: the monthly request cycle the host runs (query + trend + entry rows + dispatch).
    private val onMonthlyRequest: () -> Unit = {},
    // P7-07 07.D: the budget month request cycle the host runs (one bounded read + one-fold
    // dispatch), triggered by the SAME shape of frozen trigger set as the monthly cycle.
    private val onBudgetMonthRequest: () -> Unit = {},
    // P8-06 batch b (D-343 sections 3.1.3/3.7): the analysis report region's request callback —
    // one background P806 report read for the given period definition. The no-op default keeps the
    // desktop root and every existing JVM construction site compiling unchanged.
    private val onReportRequest: (com.unifiedledger.application.P806Period) -> Unit = {},
    // P8-06 batch b (D-343 section 3.7): the EXPLICIT post-write re-read of the analysis report
    // region — a distinct callback because it must bypass the ordinary same-period dedup (the
    // refreshed page keeps the last READY period, so a plain selection would be absorbed). The
    // no-op default keeps every existing construction site compiling unchanged.
    private val onReportReRequest: (com.unifiedledger.application.P806Period) -> Unit = {},
    // P8-06 batch b (D-343 section 3.7): the determinate-write invalidation of the host's last-ready
    // report memory. It fires at the WRITE START (before the authoritative refresh's read is issued)
    // and unconditionally, so a failed or retried refresh can never re-seed the pre-write payload.
    private val onReportWriteInvalidation: () -> Unit = {},
    // P7-03.C: 本月 resolved by the host's reporting clock (R-Q06-2); null when the clock is
    // unusable, which still allows the initial request so the typed failure surfaces (R-Q06-4).
    private val currentMonth: () -> kotlinx.datetime.YearMonth? = { null },
    // P7-04.C: the bounded read + intake pipeline the host runs for a picked file (spec sections
    // 4.1/4.2/6.2); invoked at most once at a time (single flight, the checkCommitStatus
    // precedent). The production host may instead act on the decision
    // [handleImportPickResult] returns; the callback is the injection/counting seam.
    private val onImportPickIntake: (PickedImportFile) -> Unit = {},
    // P7-09 09.C (spec section 6.4; D-225 Q20): the FIRST refresh leg — invalidate every widget on a
    // KNOWN formal write/restore success. Wired by the Android composition root to the process
    // holder's widget fan-out; the no-op default keeps the desktop root and every existing JVM
    // construction site compiling unchanged (the R-222-4 default-value convention).
    private val widgetInvalidation: WidgetInvalidationObserver = WidgetInvalidationObserver {},
    // D-S4-1-4 (spec §12.1): the design family the host is rendering. The composition root passes it
    // (only it can read LocalUiDesignFamily) and the default is P8, so every existing construction —
    // the desktop root and every JVM test — keeps the frozen P8 behaviour.
    private val designFamily: () -> UiDesignFamily = { UiDesignFamily.P8 },
) {
    /** The transient-result instance whose automatic refresh has already been dispatched. */
    private var refreshAfterResultServed: P503AppState? = null

    /** The unknown-commit instance (reference) that already triggered the read-only check. */
    private var unknownCheckServed: P503AppState? = null

    /** P7-03.C: whether any monthly request has been served (trigger (a) gate). */
    private var monthlyEverRequested = false

    /** P7-03.C: the effective month of the last monthly request (trigger (d) comparison). */
    private var monthlyLastEffectiveMonth: kotlinx.datetime.YearMonth? = null

    /**
     * A-02 FIX-MONTH-1 (D-152): trigger (e) has fired its authoritative refresh and awaits the
     * post-landing monthly re-request. `@Volatile` for the same reason as the single-flight
     * markers: [decide] writes it on the UI thread and the refresh's main-dispatcher completion
     * hop consumes it. The flag survives coalesced re-runs (the merged
     * [P503CurrentStateLoadCoordinator] read may land later than the trigger) until the first
     * landing, and is consumed exactly once.
     */
    @Volatile
    private var pendingMonthlyReRequestAfterRefresh = false

    // ---- P7-07 07.D budget refresh linkage (D-184; spec section 5) ----

    /** Whether any budget month request has been served (the budget analogue of the (a) gate). */
    private var budgetEverRequested = false

    /** The effective month of the last budget month request (the budget analogue of trigger (d)). */
    private var budgetLastEffectiveMonth: kotlinx.datetime.YearMonth? = null

    /**
     * The budget arm of the shared post-landing re-request chain (the monthly arm's twin). Set
     * by [onP705EffectiveSurfaceChanged] / [onImportBatchConfirmed] ONLY when the budget
     * surface has already been loaded this session (预算面活跃或已加载)， and consumed by the same
     * refresh landing hop ([consumeBudgetMonthReRequestAfterRefresh]).
     */
    @Volatile
    private var pendingBudgetMonthReRequestAfterRefresh = false

    /**
     * P7-04.C (P704C-QUAL-02): an intake pipeline is currently running; a concurrent second pick
     * is dropped. `@Volatile`: the flag is written from the pipeline's completion hop and read on
     * the pick-callback thread — after the P704C-SPEC-01/QUAL-02 threading fix both are the UI
     * thread, but the annotation keeps the single-flight contract safe under any future
     * background access.
     */
    @Volatile
    private var importIntakeInFlight = false

    /**
     * P7-04.C: a duplicate-review submission is currently in flight; duplicates are dropped
     * (期间禁重复提交). `@Volatile` for the same reason as [importIntakeInFlight].
     */
    @Volatile
    private var importDuplicateReviewInFlight = false

    /** D-372 batch 2c: the route-append single flight (one append intent at a time). */
    private var importRouteInFlight = false

    /**
     * P7-04.C (P704C-SPEC-01/QUAL-02): the group-disposition enumeration (the per-candidate
     * duplicate-review reads behind the 整组确认页) is currently running; a concurrent second
     * enumeration is dropped (double-tap interleaving guard).
     */
    @Volatile
    private var importGroupEnumerationInFlight = false

    /**
     * P7-04.C (P704C-SPEC-01/QUAL-02): the group-disposition per-item review loop is currently
     * running; a concurrent second loop is dropped (double-tap interleaving guard).
     */
    @Volatile
    private var importGroupDispositionInFlight = false

    /**
     * State-driven decision, called at every `LaunchedEffect(state)` evaluation (and at the
     * manual callbacks below). Returns the [HostAction] the host should execute for this
     * evaluation, or `null` when the guard blocks it. Invokes the matching injected callback
     * so the decision and the "served" bookkeeping stay in one place; the callback performs
     * the actual IO/dispatch back in [P503App].
     */
    internal fun decide(state: P503AppState): HostAction? =
        when (state) {
            is P503AppState.Created,
            is P503AppState.NoChange,
            is P503AppState.Recovered,
            -> {
                if (higFamily()) {
                    // D-S4-1-4 (spec §12.1): under HIG the result face is a DESTINATION, not a
                    // one-frame flash — the user leaves it with 「再记一笔」 or 「完成」, and the
                    // completion leg ([finishResult]) is what serves this same refresh. The P8 leg
                    // below is byte-for-byte the pre-S4-1 behaviour.
                    null
                } else if (refreshAfterResultServed == state) {
                    null
                } else {
                    serveResultRefresh(state)
                }
            }

            is P503AppState.UnknownCommit -> {
                val draft = state.draft
                val requestId = state.requestId
                if (
                    state.lastCheckOutcome == UnknownCommitCheckOutcome.NONE &&
                    draft != null &&
                    requestId != null &&
                    unknownCheckServed != state
                ) {
                    unknownCheckServed = state
                    onCheck(draft, requestId)
                    HostAction.UnknownCheck(draft, requestId)
                } else {
                    null
                }
            }

            else -> {
                // Leaving the trigger states re-arms the refresh guard so a later entry into
                // the same result singleton (a new flow) fires again.
                refreshAfterResultServed = null
                null
            }
        }

    /**
     * D-S4-1-3/4 (spec §12.1): the HIG result face's completion leg — 「完成」, and the close of a
     * draft the result face started. It serves the SAME authoritative refresh the P8 family runs
     * automatically on a determinate success (report-write invalidation, the (e) monthly re-request
     * arm and the widget invalidation all ride it unchanged), and its landing is what returns the
     * surface to `OverviewEmpty`. The reducer absorbs [P503UiEvent.FinishResult] itself (it performs
     * no IO), so this call IS the leg.
     *
     * P8 is untouched: the leg exists only for the HIG family and P8 never dispatches the event, so
     * this returns `null` there and nothing changes.
     */
    internal fun finishResult(state: P503AppState): HostAction? {
        if (!higFamily()) return null
        // D-S4-1-3 r1: the served-instance guard applies to the three RESULT objects only. A draft the
        // result face started (`Editing`) is always served: its refresh can fail, and a failed refresh
        // leaves the state instance untouched (`RefreshFailed` is absorbed), so a guard keyed on that
        // instance would silently turn the sheet's only close key into a no-op for the rest of the
        // surface's life. A repeated call is safe — the host's `refresh()` single-flights and
        // coalesces concurrent loads, so a second serve costs at most one re-read, never a write.
        if (state !is P503AppState.Editing && refreshAfterResultServed == state) return null
        return serveResultRefresh(state)
    }

    /** Whether the composition renders the HIG design family (D-S4-1-4); P8 by default. */
    private fun higFamily(): Boolean = designFamily() == UiDesignFamily.HIG

    /**
     * The one authoritative-refresh-after-determinate-success leg (P7-03 (e), P7-09 09.C, P8-06 b):
     * arm the guard, fence the report region, refresh, arm the monthly re-request and invalidate the
     * widgets — in that order, exactly as the pre-S4-1 branch did. Both [decide]'s P8 path and the
     * HIG [finishResult] leg call it, so the two families can never drift apart.
     */
    private fun serveResultRefresh(state: P503AppState): HostAction {
        refreshAfterResultServed = state
        // P8-06 batch b (D-343 section 3.7): the determinate write INVALIDATES the
        // report memory and the old in-flight identity BEFORE the refresh is issued, so
        // the guard holds from the write start (a failed refresh followed by a manual
        // retry can never re-seed the pre-write payload).
        beginReportWrite()
        onRefresh()
        // Trigger (e): the authoritative refresh of a determinate success re-requests
        // the monthly payload for the fresh overview (P703SPEC-04). A-02 FIX-MONTH-1
        // (D-152): the re-request is armed here and COMPLETED by the host after the
        // refreshed overview lands ([consumeMonthlyReRequestAfterRefresh]) — the
        // A-PERF async rework moved the read off the UI thread, so a synchronous
        // request beside the refresh would read the still-transient result state and
        // its payload would be absorbed, leaving the month card AWAITING.
        pendingMonthlyReRequestAfterRefresh = true
        // P7-09 09.C (spec section 6.4; D-225 Q20): the manual-entry determinate
        // success (Created/NoChange/Recovered) is the spec's "已知正式写入成功" leg, so it
        // invalidates every widget through the SAME reused success branch (no second
        // success rule). Runs AFTER the arm bookkeeping, best-effort, so a widget-side
        // failure can never skip the (e) re-request arm or escape into the composition
        // (QUAL-001).
        invalidateWidgetsBestEffort(widgetInvalidation)
        return HostAction.RefreshAfterResult
    }

    /**
     * P7-03.C: the (a)/(d) decision, called at every `LaunchedEffect(state)` evaluation with the
     * current overview state. Requests exactly when no monthly request was served yet (initial
     * load) or when the effective month (selection or clock-resolved 本月) changed since the
     * last request. Every other state returns false without touching the guards.
     */
    internal fun decideMonthly(state: P503AppState): Boolean {
        val overview = state as? P503AppState.OverviewEmpty ?: return false
        val effectiveMonth = overview.selectedMonth ?: currentMonth()
        if (monthlyEverRequested && monthlyLastEffectiveMonth == effectiveMonth) return false
        monthlyEverRequested = true
        monthlyLastEffectiveMonth = effectiveMonth
        onMonthlyRequest()
        return true
    }

    /**
     * P7-03.C: the (b)/(c)/(e) re-request — (b) `SelectMonth` and (e) the determinate-success
     * refresh unconditionally, (c) `AnalysisMonthShift` only when the pure G3 decision
     * (`analysisMonthShiftReRequest`) shows the reduced shift actually moved the cursor inside
     * the frozen SelectMonth domain (an absorbed shift never calls this). The host calls this
     * right after dispatching SelectMonth (including the failure-recovery re-dispatch of the
     * same month, residual boundary (a)) and [consumeMonthlyReRequestAfterRefresh] calls it
     * after the determinate-success refresh lands (A-02 FIX-MONTH-1). The effective month is
     * recomputed from the (already reduced) state so the
     * (d) guard sees the month that was actually requested.
     */
    internal fun requestMonthlyNow(state: P503AppState): Boolean {
        val effectiveMonth = (state as? P503AppState.OverviewEmpty)?.selectedMonth ?: currentMonth()
        monthlyEverRequested = true
        monthlyLastEffectiveMonth = effectiveMonth
        onMonthlyRequest()
        return true
    }

    /**
     * A-02 FIX-MONTH-1 (D-152): completes trigger (e)'s armed re-request AFTER the authoritative
     * refresh landed. The host calls this from the refresh's success branch once the
     * `RefreshResult` has been dispatched, passing the LANDED state (the fresh
     * `OverviewEmpty`): the pending flag clears and [requestMonthlyNow] fires exactly one
     * unconditional re-request stamped on the landed month, so the unified payload actually
     * reaches the new overview instead of being absorbed by the former still-transient state.
     * The (a)/(d) guard logic is unchanged: the stamp here keeps the immediately following
     * overview evaluation from double-requesting. A landing without an armed trigger (startup
     * load, ordinary or READ-retry refreshes) is a no-op.
     */
    internal fun consumeMonthlyReRequestAfterRefresh(landedState: P503AppState) {
        if (!pendingMonthlyReRequestAfterRefresh) return
        pendingMonthlyReRequestAfterRefresh = false
        requestMonthlyNow(landedState)
    }

    /**
     * A-02 FIX-MONTH-1 (D-152): the refresh's failure branch (`RefreshFailed` dispatched) clears
     * the armed re-request without firing — a failed landing requests nothing, and recovery stays
     * the P703SPEC-11 residual boundary (a) path (a user re-select or the READ retry). The flag
     * is cleared so a later unrelated refresh landing cannot consume a stale trigger.
     */
    internal fun dropMonthlyReRequestAfterFailedRefresh() {
        pendingMonthlyReRequestAfterRefresh = false
    }

    /**
     * P7-03 FIX-STALE-1 (D-153): trigger (f) — the import batch confirmation dispatch run has
     * reached its terminal state (every item terminal, including a run-level typed pre-phase
     * failure and an Unknown-paused run resumed to completion; a partial success still counts,
     * exactly once per run). The confirmation created formal ledger effects, so the host fires
     * the authoritative refresh and arms the SAME post-landing monthly re-request as the (e) arm
     * in [decide]: the flag is consumed by the same landing hop
     * ([consumeMonthlyReRequestAfterRefresh] on a successful landing — exactly one unconditional
     * request stamped on the landed month, so the month card, SelectMonth domain, trend, and
     * entry rows reflect the confirmed batch this session; [dropMonthlyReRequestAfterFailedRefresh]
     * on a failed landing). Mirrors the (e) arm for the same A-PERF reason: no synchronous
     * request beside the refresh, whose transient result state would absorb the payload.
     *
     * Two host call sites arm it, both gated by ONE shared decision
     * ([shouldArmImportBatchConfirmed]) so a batch run arms exactly once across every ordering
     * (D-153 恰一次): the dispatch loop's `completed` branch in [P503App]
     * `runImportBatchDispatch`, and the Unknown 核对 resolution hop in `checkImportUnknownItem`.
     * A completed run that still has an Unknown item (state still `ImportBatchSubmitting` — the
     * falsified double-arm ordering: pause → resume → complete → later 核对) and a mid-batch
     * resolution arm nothing; the site whose landing leaves the retained summary Unknown-free
     * arms. Never fired by per-item result landings nor by a pause/abandon of the run.
     */
    internal fun onImportBatchConfirmed(reportWrite: Boolean = true) {
        // P8-06 batch b: the report invalidation runs BEFORE the refresh (write start, not landing).
        // Its gate is STRICTER than the batch's terminal set ([p806ImportBatchHasDeterminateWrite]):
        // a run that only rejected/skipped or paused Unknown items wrote nothing, so it fences no
        // report payload and owes no re-read. The monthly, budget and widget legs below keep their
        // existing terminal-only rule untouched.
        if (reportWrite) beginReportWrite()
        onRefresh()
        pendingMonthlyReRequestAfterRefresh = true
        // P7-07 07.D: the SAME chain arms the budget re-request (only once the budget surface
        // has been loaded — an unloaded surface has nothing to refresh).
        armBudgetMonthReRequestIfLoaded()
        // P7-09 09.C (spec section 6.4; D-225 Q20): a fully terminal batch confirmation is "已知正式
        // 写入成功" (import 逐项成功), so it invalidates every widget through the SAME success gate
        // ([shouldArmImportBatchConfirmed]) the caller already applied — no second success rule.
        // Best-effort and AFTER the arm bookkeeping (QUAL-001).
        invalidateWidgetsBestEffort(widgetInvalidation)
    }

    /**
     * P7-05 (D-156; spec sections 3.5/4.3): a successful correction/void/restore commit landed a
     * formal ledger effect, so the host fires the authoritative refresh and arms the SAME
     * post-landing monthly re-request as trigger (e)/(f) — detail/flow/monthly all update on one
     * chain, the voided transaction disappears from the effective surfaces, and a restored one
     * returns. The arm is consumed by the same landing hop ([consumeMonthlyReRequestAfterRefresh]
     * on a successful landing, [dropMonthlyReRequestAfterFailedRefresh] on a failed one), so the
     * refresh stays asynchronous and exactly one unconditional monthly request follows it. The
     * caller gates on a determinate success ([shouldRefreshAfterP705Commit]): a typed rejection, a
     * stale CAS, an identity conflict or an unresolved (still-unknown) commit never calls this, so
     * a non-success leaves the surfaces untouched.
     */
    internal fun onP705EffectiveSurfaceChanged() {
        // P8-06 batch b: the report invalidation runs BEFORE the refresh (write start, not landing).
        beginReportWrite()
        onRefresh()
        pendingMonthlyReRequestAfterRefresh = true
        // P7-07 07.D: a formal ledger effect moves budget observations too — arm the SAME
        // post-landing budget re-request (only once the budget surface has been loaded).
        armBudgetMonthReRequestIfLoaded()
        // P7-09 09.C (spec section 6.4; D-225 Q20): a correction / void / restore determinate success
        // is "已知正式写入成功/恢复成功", so it invalidates every widget through the SAME success gate
        // the caller applies ([refreshAfterP705Commit] → here only on Created/NoChange) — no second
        // success rule and never on a typed rejection/stale/conflict (which never reach this line).
        // Best-effort and AFTER the arm bookkeeping (QUAL-001).
        invalidateWidgetsBestEffort(widgetInvalidation)
    }

    /** Arms the budget re-request only when the budget surface has been loaded this session. */
    private fun armBudgetMonthReRequestIfLoaded() {
        if (budgetEverRequested) pendingBudgetMonthReRequestAfterRefresh = true
    }

    // ---- P8-06 batch b analysis report region (D-343 sections 3.1.3/3.7) ----

    /**
     * The period the region last requested (the anchored one after a landing, the accepted
     * definition before one). It outlives a refreshed overview, so the post-write re-request and a
     * re-entry after the write flow keep the period the user actually read.
     */
    private var reportedLastPeriod: com.unifiedledger.application.P806Period? = null

    /**
     * Whether the region holds a payload a determinate write must protect (any landed payload of this
     * graph, READY or labelled old context). It SURVIVES a write: a second write merging into an
     * unpaid obligation must still owe its own re-read, and a first legal re-read already in flight
     * must not lose the obligation. It clears on a landing that drops the payload (an unwired read)
     * and on the 换库 closeout.
     */
    private var reportPayloadLanded = false

    /**
     * Whether a determinate write OWES the region one authoritative re-read (D-343 section 3.7).
     * [beginReportWrite] arms it from the pre-write payload and MERGES with an unpaid debt instead of
     * overwriting it (a second write never drops the first write's obligation). It clears only when a
     * reducer-accepted read is actually enqueued ([reportReadEnqueued]) — a page entry, a coordinator
     * evaluation or a callback return never counts as "已读" — and on the 换库 closeout.
     *
     * MAIN-HOP ONLY, like [reportWriteAwaitingRefresh]: every determinate-write completion callback
     * (entry, correction, void/restore, annotation return, import batch) now runs on the same main
     * hop as its result dispatch, so these two fields are never read or written across threads.
     */
    private var reportWriteOwed = false

    /**
     * Whether the authoritative refresh this write started is still awaiting the LAST landing of its
     * coalesced chain. Set at [beginReportWrite]; cleared by [consumeReportReRequestAfterRefresh] or
     * [reportRefreshFailed] — both only when the chain is complete — so a first merged landing can
     * neither release the re-read nor mark its transient page as served.
     */
    private var reportWriteAwaitingRefresh = false

    /**
     * Records what one landing left behind — including a landing applied to a CARRIED overview, so a
     * read that completes during a read-only detour still keeps the region's period and payload mark.
     * A landing FENCED by a determinate write changes nothing here (the write's lifecycle owns the
     * slot and has already invalidated the memory), so a fenced old result can neither clear nor
     * restore the obligation. The payload mark follows the landed payload, and the retained period
     * follows only a slot that is the CURRENT result ([p806ReportSlotIsEligible]); a page rebuilt
     * without a slot keeps both for the owed re-read. The host calls this right after dispatching a
     * landing, on the main thread, with the landed state.
     */
    internal fun reportLanded(state: P503AppState) {
        val slot = state.carriedReportCarrier()?.overview?.reportRegion ?: return
        if (slot.writeStale) return
        reportPayloadLanded = slot.landed != null
        if (p806ReportSlotIsEligible(slot)) reportedLastPeriod = slot.period
    }

    /**
     * The determinate-write entry point of the report region (D-343 section 3.7). It runs on the MAIN
     * hop BEFORE the authoritative refresh's own read is issued, so the guard holds from the WRITE
     * START and not from the moment a refreshed overview lands:
     * - the payload mark decides the one owed post-write re-read, and it MERGES with an unpaid debt:
     *   a second write never overwrites the first one's obligation, and an obligation whose re-read
     *   is already in flight is re-armed (that read is fenced by this write's own invalidation);
     * - the invalidation itself is UNCONDITIONAL — the pre-write payload is no longer a legal
     *   re-seed source whether or not the region happened to be READY, and the host fences the live
     *   or carried slot synchronously via [onReportWriteInvalidation] (which also drops its memory).
     */
    private fun beginReportWrite() {
        reportWriteOwed = reportWriteOwed || (reportPayloadLanded && reportedLastPeriod != null)
        reportWriteAwaitingRefresh = true
        onReportWriteInvalidation()
    }

    /**
     * The overview instance the initial read was already requested for. A refreshed or rebuilt page
     * is a NEW overview instance, so a re-entry after a write round trip fires once per page, while a
     * repeated evaluation of the same state (a recomposition, a coalesced LaunchedEffect) never
     * double-requests. Set ONLY by an accepted read ([reportReadEnqueued]): a refused or not-enqueued
     * request leaves the page unserved and the debt intact.
     */
    private var reportServedOverview: P503AppState.OverviewEmpty? = null

    /**
     * The page whose report request is being decided right now. The host's request callbacks run
     * synchronously on the main hop, so an enqueue observed inside [reportReadEnqueued] marks exactly
     * this page as served — and a refusal marks nothing.
     */
    private var reportRequestPage: P503AppState.OverviewEmpty? = null

    /**
     * The report region's initial-request decision (the (a) leg of the region's own trigger set):
     * the analysis page is actually showing, this overview has not been served yet (no open slot
     * yet, or a slot without a payload, a failure or a pending read) and no determinate write owns
     * the next read. While a write's re-read is owed or its refresh is still in flight an ordinary
     * page entry starts NOTHING — the write's own re-read is the one read of that round. The period
     * comes from [reportedLastPeriod] when the page was rebuilt (a write round trip or a refresh),
     * otherwise from the slot's own definition, and finally from the default 本月 — whose definition
     * carries no anchor, so the APPLICATION resolves the Shanghai month.
     */
    internal fun decideReport(state: P503AppState): Boolean {
        if (reportWriteOwed || reportWriteAwaitingRefresh) return false
        if (!p806ReportInitialReadDue(state)) return false
        val overview = state as P503AppState.OverviewEmpty
        if (overview === reportServedOverview) return false
        val period = reportedLastPeriod ?: overview.reportRegion?.period ?: com.unifiedledger.application.P806Period(com.unifiedledger.application.P806PeriodKind.MONTH)
        return requestReportNow(state, period)
    }

    /**
     * Records the period the region actually accepted (a user selection, the retry, the initial
     * load or the post-write re-request). It outlives the slot, so the next rebuilt page and the
     * post-write re-request keep the user's period instead of the default one.
     */
    internal fun retainReportPeriod(period: com.unifiedledger.application.P806Period) {
        reportedLastPeriod = period
    }

    /**
     * One unconditional report request for [period] (the initial load and the user's period
     * choices end here). The host's `onReportRequest` opens the region when it is not open yet and
     * performs the read; the retained period is stamped so a rebuilt overview keeps it. Neither the
     * debt nor the page's served mark is touched here: only the reducer-accepted read the host
     * actually enqueues fulfils or serves ([reportReadEnqueued]), so a callback that returns without
     * a read spends nothing.
     */
    internal fun requestReportNow(
        state: P503AppState,
        period: com.unifiedledger.application.P806Period,
    ): Boolean {
        if (state !is P503AppState.OverviewEmpty) return false
        retainReportPeriod(period)
        reportRequestPage = state
        onReportRequest(period)
        reportRequestPage = null
        return true
    }

    /**
     * The reducer ACCEPTED and the host ENQUEUED one report read for [period]: that is the one
     * fulfilment of this round's obligation (D-343 section 3.7) — a page entry, a coordinator
     * evaluation or a callback return alone never is — and it marks the requesting page as served.
     * Also keeps the period a rebuilt page re-reads.
     */
    internal fun reportReadEnqueued(period: com.unifiedledger.application.P806Period) {
        reportedLastPeriod = period
        reportWriteOwed = false
        reportRequestPage?.let { page -> reportServedOverview = page }
    }

    /**
     * The authoritative refresh's landing hop for an owed report re-read (D-343 section 3.7). Only
     * the LAST landing of the coalesced refresh chain may release it ([chainComplete]): an earlier
     * merged landing neither launches the re-read nor marks its transient page as served, so the
     * second write's obligation survives it. A landing that cannot host the read (a carried page)
     * RETAINS the debt (it launches from [consumeOwedReportReRequest] once an eligible page shows).
     */
    internal fun consumeReportReRequestAfterRefresh(
        landedState: P503AppState,
        chainComplete: Boolean = true,
    ) {
        if (!reportWriteAwaitingRefresh) return
        if (!chainComplete) return
        reportWriteAwaitingRefresh = false
        if (!reportWriteOwed) return
        launchOwedReportReRequest(landedState)
    }

    /**
     * The refresh's FAILED landing at the end of its chain: the refresh is no longer in flight, but
     * the owed re-read is RETAINED — a failed refresh never clears the write's obligation, so the
     * explicit RetryRefresh path still completes exactly one read once an eligible page lands. An
     * earlier merged landing changes nothing.
     */
    internal fun reportRefreshFailed(chainComplete: Boolean = true) {
        if (!chainComplete) return
        reportWriteAwaitingRefresh = false
    }

    /**
     * The owed-re-read fallback, called at every state evaluation: it attempts the owed read once per
     * evaluation when the debt exists, the authoritative refresh already landed, and an OverviewEmpty
     * page can host it. Only the accepted read spends the debt and marks the page served
     * ([reportReadEnqueued]); a refusal leaves both untouched, so a page whose region is not wired (or
     * whose reducer absorbs the request) never loops by itself — the attempt is repeated only by a
     * later real evaluation, and the ordinary entry ([decideReport]) cannot duplicate it.
     */
    internal fun consumeOwedReportReRequest(state: P503AppState) {
        if (!reportWriteOwed || reportWriteAwaitingRefresh) return
        val overview = state as? P503AppState.OverviewEmpty ?: return
        launchOwedReportReRequest(overview)
    }

    /**
     * Launches the owed re-read on an eligible page. Neither the debt nor the page's served mark is
     * spent by the attempt: a refusal or a read the reducer did not accept leaves the debt owed and
     * the page unserved ([reportReadEnqueued] is the only consumer). A refusal therefore costs one
     * attempt per real evaluation and never starts a read or an internal loop of its own.
     */
    private fun launchOwedReportReRequest(state: P503AppState) {
        val overview = state as? P503AppState.OverviewEmpty ?: return
        val period = reportedLastPeriod ?: return
        reportRequestPage = overview
        onReportReRequest(period)
        reportRequestPage = null
    }

    /**
     * The 换库 closeout (a committed backup-restore switch, D-343 section 3.7): the replaced graph's
     * report period, payload mark and unpaid obligation never migrate into the new ledger — the new
     * graph starts with no retained report state and reads its own default period.
     */
    internal fun dropReportLifecycleForGraphSwitch() {
        reportedLastPeriod = null
        reportPayloadLanded = false
        reportWriteOwed = false
        reportWriteAwaitingRefresh = false
        reportServedOverview = null
    }

    /**
     * P7-07 07.D: the budget analogue of [decideMonthly] — the (a)/(d) trigger set for the
     * budget month read. Requests exactly when no budget request was served yet (initial
     * overview load) or when the effective month changed since the last request. Every other
     * state returns false without touching the guards (the monthly semantics are untouched).
     */
    internal fun decideBudgetMonth(state: P503AppState): Boolean {
        val overview = state as? P503AppState.OverviewEmpty ?: return false
        val effectiveMonth = overview.selectedMonth ?: currentMonth()
        if (budgetEverRequested && budgetLastEffectiveMonth == effectiveMonth) return false
        budgetEverRequested = true
        budgetLastEffectiveMonth = effectiveMonth
        onBudgetMonthRequest()
        return true
    }

    /**
     * P7-07 07.D: the budget analogue of [requestMonthlyNow] — the unconditional re-request
     * after SelectMonth / a moved analysis shift / a committed configuration. The effective
     * month is stamped from the state the host passes (an OverviewEmpty, or a BudgetConfig
     * surface whose own month is the one just committed), so the following (a)/(d) guard stays
     * quiet for that month.
     */
    internal fun requestBudgetMonthNow(state: P503AppState): Boolean {
        val effectiveMonth =
            (state as? P503AppState.OverviewEmpty)?.selectedMonth
                ?: (state as? P503AppState.BudgetConfig)?.month
                ?: currentMonth()
        budgetEverRequested = true
        budgetLastEffectiveMonth = effectiveMonth
        onBudgetMonthRequest()
        return true
    }

    /**
     * P7-07 07.D: completes the armed budget re-request AFTER the authoritative refresh landed
     * (the monthly consume's twin). One unconditional request stamped on the landed month; a
     * landing without an armed trigger is a no-op.
     */
    internal fun consumeBudgetMonthReRequestAfterRefresh(landedState: P503AppState) {
        if (!pendingBudgetMonthReRequestAfterRefresh) return
        pendingBudgetMonthReRequestAfterRefresh = false
        requestBudgetMonthNow(landedState)
    }

    /** Clears the armed budget re-request on a failed refresh landing (the monthly drop's twin). */
    internal fun dropBudgetMonthReRequestAfterFailedRefresh() {
        pendingBudgetMonthReRequestAfterRefresh = false
    }

    /**
     * P7-07 07.D: a committed budget configuration (Accepted/NoChange) changed the budget
     * observation surface with ZERO transaction effect, so no authoritative refresh rides it —
     * the budget month is re-requested directly from the landing state (the config surface,
     * whose month is the one just committed).
     */
    internal fun onBudgetConfigCommitted(landedState: P503AppState) {
        requestBudgetMonthNow(landedState)
    }

    /**
     * Manual READ retry button: an `InfrastructureFailure(READ)` state triggers one refresh.
     * This is an explicit user action, so it always fires for the matching state.
     */
    internal fun retryRefresh(state: P503AppState): HostAction? {
        if (state is P503AppState.InfrastructureFailure && state.context == InfrastructureFailureContext.READ) {
            onRefresh()
            return HostAction.RetryRefresh
        }
        return null
    }

    /**
     * Manual SUBMISSION retry button: an `InfrastructureFailure(SUBMISSION)` state re-runs the
     * submission with the same draft/requestId from that state. Explicit user action, always
     * fires for the matching state.
     */
    internal fun retrySubmission(state: P503AppState): HostAction? {
        if (state is P503AppState.InfrastructureFailure && state.context == InfrastructureFailureContext.SUBMISSION) {
            val draft = state.draft
            val requestId = state.requestId
            if (draft != null && requestId != null) {
                onSubmit(draft, requestId)
                return HostAction.RetrySubmission(draft, requestId)
            }
        }
        return null
    }

    /**
     * Manual unknown-commit re-check button. Explicit user action, but gated by the same
     * per-instance marker so a duplicate evaluation of the same instance cannot double-fire;
     * the `lastCheckOutcome` guard in [decide] keeps the automatic path from re-triggering
     * after an outcome is recorded.
     */
    internal fun retryCommitStatusCheck(state: P503AppState): HostAction? {
        if (state is P503AppState.UnknownCommit) {
            val draft = state.draft
            val requestId = state.requestId
            if (draft != null && requestId != null && unknownCheckServed != state) {
                unknownCheckServed = state
                onCheck(draft, requestId)
                return HostAction.UnknownCheck(draft, requestId)
            }
        }
        return null
    }

    // ---- P7-04.C import host decisions (D-146; spec sections 4.1/4.2/6.2) ----

    /**
     * The pick→intake decision skeleton (table 6.2a: the pick channel events are absorbed by the
     * reducer; this method owns what the HOST does). A picked file starts the bounded-read +
     * intake pipeline exactly once at a time — a concurrent second pick is dropped
     * ([ImportPickIntakeDecision.AlreadyInFlight], the single-flight marker the host clears via
     * [importIntakeCompleted]); a cancellation or a typed platform failure starts nothing (zero
     * diagnostics on a cancellation, spec 4.1.4).
     *
     * P704C-QUAL-03: the AlreadyInFlight drop is practically unreachable in the product wiring
     * (SAF is single-shot and the desktop chooser is modal, so two picks cannot overlap); it is
     * kept as the structural single-flight guard, not as a user-facing path.
     */
    internal fun handleImportPickResult(result: ImportFilePickResult): ImportPickIntakeDecision =
        when (result) {
            is ImportFilePickResult.Picked ->
                if (importIntakeInFlight) {
                    // P7-09 09.0 / T4 (spec sections 1.7/2.2): the refused second pick must be a
                    // VISIBLE Busy result, never a silent drop (D-225 Q19 修 AlreadyInFlight).
                    ImportPickIntakeDecision.AlreadyInFlight(
                        ExternalNavigationBusy(ExternalNavigationHoldReason.IMPORT_INTAKE_IN_FLIGHT),
                    )
                } else {
                    importIntakeInFlight = true
                    onImportPickIntake(result.file)
                    ImportPickIntakeDecision.StartIntake(result.file)
                }
            ImportFilePickResult.Cancelled -> ImportPickIntakeDecision.NoPipeline
            is ImportFilePickResult.Failed -> ImportPickIntakeDecision.NoPipeline
        }

    /** Clears the single-flight marker once the pipeline result has been dispatched. */
    internal fun importIntakeCompleted() {
        importIntakeInFlight = false
    }

    /**
     * P7-09 09.A fix round (B5; spec section 2.2 lines 107-108): a read-only probe of the import
     * intake single flight, so the share closed loop can check admission BEFORE consuming the
     * retained source (a refused relay then keeps the handle and the format slot for a retry). This
     * never mutates the marker — the existing [handleImportPickResult] remains the sole admission.
     */
    internal fun importIntakeBusy(): Boolean = importIntakeInFlight

    /**
     * The duplicate-review single-flight (期间禁重复提交): one core review submission may be in
     * flight; duplicate evaluations are dropped until [importDuplicateReviewCompleted] clears the
     * marker. Returns whether this evaluation started the submission.
     */
    internal fun submitImportDuplicateReviewOnce(action: () -> Unit): Boolean {
        if (importDuplicateReviewInFlight) return false
        importDuplicateReviewInFlight = true
        action()
        return true
    }

    /** Clears the review single-flight marker once the review result has been dispatched. */
    internal fun importDuplicateReviewCompleted() {
        importDuplicateReviewInFlight = false
    }

    /**
     * D-372 batch 2c: the route-append single flight — one claim-first revision append may be in
     * flight from the detail; repeated evaluations are dropped until
     * [importRouteAppendCompleted] clears the marker. Returns whether this evaluation started it.
     */
    internal fun submitImportRouteOnce(action: () -> Unit): Boolean {
        if (!tryAcquireImportRoute()) return false
        action()
        return true
    }

    /**
     * D-372 batch 2c: explicit acquire for a coroutine that must re-check its detail intent before
     * emitting the start event. Returns false while another route append owns the slot.
     */
    internal fun tryAcquireImportRoute(): Boolean {
        if (importRouteInFlight) return false
        importRouteInFlight = true
        return true
    }

    /**
     * D-372 batch 2c: a lock-free probe of the route-append single flight. The host checks it
     * BEFORE emitting the in-flight start event, so a second detail's button is never marked
     * "saving" when another candidate's append owns the slot.
     */
    internal fun importRouteBusy(): Boolean = importRouteInFlight

    /** Clears the route-append single-flight marker once its result has been dispatched. */
    internal fun importRouteAppendCompleted() {
        importRouteInFlight = false
    }

    /**
     * P7-04.C (P704C-SPEC-01/QUAL-02): the group-enumeration single flight — the per-candidate
     * duplicate-review reads behind the 整组确认页 run at most once at a time; a duplicate
     * evaluation (double tap) is dropped until [importGroupEnumerationCompleted] clears the
     * marker. Returns whether this evaluation started the enumeration.
     */
    internal fun startImportDuplicateGroupDispositionOnce(action: () -> Unit): Boolean {
        if (importGroupEnumerationInFlight) return false
        importGroupEnumerationInFlight = true
        action()
        return true
    }

    /** Clears the group-enumeration single-flight marker once its outcome has been dispatched. */
    internal fun importGroupEnumerationCompleted() {
        importGroupEnumerationInFlight = false
    }

    /**
     * B6 group-card paging batch (D-280, spec §3.4): whether the paging enumeration round is
     * still in flight. The confirm action reads it as its whole-group gate — with pages still
     * landing, the card shows only the landed prefix, so the confirm tap is refused and the
     * whole-group authorization happens only once [importGroupEnumerationCompleted] has
     * cleared the marker (at which point the landed prefix IS the whole group).
     */
    internal fun isImportGroupEnumerationRunning(): Boolean = importGroupEnumerationInFlight

    /**
     * P7-04.C (P704C-SPEC-01/QUAL-02): the group-disposition per-item review loop single flight
     * — the sequential core review loop runs at most once at a time; a duplicate evaluation
     * (double tap) is dropped until [importGroupDispositionCompleted] clears the marker. Returns
     * whether this evaluation started the loop.
     */
    internal fun confirmImportDuplicateGroupDispositionOnce(action: () -> Unit): Boolean {
        if (importGroupDispositionInFlight) return false
        importGroupDispositionInFlight = true
        action()
        return true
    }

    /** Clears the group-disposition loop single-flight marker once its result has been dispatched. */
    internal fun importGroupDispositionCompleted() {
        importGroupDispositionInFlight = false
    }

    // ---- P7-04.D batch host decisions (D-146; spec sections 3.2.3/3.3.2/6.2) ----

    /** P7-04.D: the sequential per-item dispatch loop is currently running (single flight). */
    @Volatile
    private var importBatchDispatchInFlight = false

    /** P7-04.D: one Unknown item's replay check is currently running (single flight). */
    @Volatile
    private var importUnknownCheckInFlight = false

    /**
     * P7-05 (V-19; D-173): a manual lost-commit re-check is currently running (single flight). The
     * host clears the marker in the re-check's landing hop, so a double tap cannot overlap two
     * read-only resolves of the same surface. `@Volatile` for the same reason as the other markers.
     */
    @Volatile
    private var p705RecheckInFlight = false

    /**
     * P7-05 (V-19; D-173): the manual re-check single flight — at most one read-only resolve per
     * surface may be in flight; a duplicate evaluation is dropped until [p705RecheckCompleted]
     * clears the marker. Returns whether this evaluation started the re-check. This is an explicit
     * user action, so there is no per-instance marker (unlike [retryCommitStatusCheck]): the same
     * surface may be re-checked repeatedly, and only a concurrent double-fire is dropped.
     */
    internal fun recheckP705CommitOnce(action: () -> Unit): Boolean {
        if (p705RecheckInFlight) return false
        p705RecheckInFlight = true
        action()
        return true
    }

    /** Clears the manual re-check single-flight marker once its landing event has been dispatched. */
    internal fun p705RecheckCompleted() {
        p705RecheckInFlight = false
    }

    /**
     * P7-04.D: the per-item dispatch loop single flight — at most one sequential confirm loop may
     * run at a time; a duplicate start is dropped until [importBatchDispatchCompleted] clears the
     * marker (the marker releases in the loop's final main-dispatcher hop, after the last
     * per-item result hop, so a paused/abandoned batch always leaves the slot free before the
     * user can act). Returns whether this evaluation started the loop.
     */
    internal fun startImportBatchDispatchOnce(action: () -> Unit): Boolean {
        if (importBatchDispatchInFlight) return false
        importBatchDispatchInFlight = true
        action()
        return true
    }

    /** Clears the dispatch-loop single-flight marker once its run's dispatches have landed. */
    internal fun importBatchDispatchCompleted() {
        importBatchDispatchInFlight = false
    }

    /**
     * P7-04.D: the Unknown item replay check single flight — one claim-gated replay may be in
     * flight; duplicate evaluations are dropped until [importUnknownCheckCompleted] clears the
     * marker (不自动重试： the check is always an explicit user action).
     */
    internal fun submitImportUnknownCheckOnce(action: () -> Unit): Boolean {
        if (importUnknownCheckInFlight) return false
        importUnknownCheckInFlight = true
        action()
        return true
    }

    /** Clears the replay-check single-flight marker once the check result has been dispatched. */
    internal fun importUnknownCheckCompleted() {
        importUnknownCheckInFlight = false
    }

    // ---- D-376 batch 2 preview prefill / account-linking single flights ----

    /** Whether one bounded preview-prefill load is in flight. */
    @Volatile
    private var importPreviewPrefillInFlight = false

    /** Whether one explicit account-mapping save is in flight. */
    @Volatile
    private var importAccountLinkSaveInFlight = false

    /**
     * D-376 batch 2: at most one preview-prefill load may run at a time; a duplicate trigger is
     * dropped until [importPreviewPrefillCompleted] clears the slot. Returns whether this call
     * started the load.
     */
    internal fun startImportPreviewPrefillOnce(action: () -> Unit): Boolean {
        if (importPreviewPrefillInFlight) return false
        importPreviewPrefillInFlight = true
        action()
        return true
    }

    /** Clears the preview-prefill marker once its landing hop has been queued. */
    internal fun importPreviewPrefillCompleted() {
        importPreviewPrefillInFlight = false
    }

    /**
     * D-376 batch 2: at most one explicit account-mapping save may be in flight; a double tap is
     * dropped until [importAccountLinkSaveCompleted] clears the slot.
     */
    internal fun startImportAccountLinkSaveOnce(action: () -> Unit): Boolean {
        if (importAccountLinkSaveInFlight) return false
        importAccountLinkSaveInFlight = true
        action()
        return true
    }

    /** Clears the account-mapping-save marker once its landing hop has been queued. */
    internal fun importAccountLinkSaveCompleted() {
        importAccountLinkSaveInFlight = false
    }

    /**
     * M-5: the single "run again after this one" slot for the preview prefill. A session switch
     * that arrives while a prefill is in flight must not be dropped; the landing hop consumes this
     * once and re-runs the prefill only if the target still matches the current surface.
     */
    @Volatile
    private var pendingImportPreviewPrefill: Pair<String, String>? = null

    /** Records the (inputRef, formatId) that arrived while another prefill held the slot. */
    internal fun deferImportPreviewPrefill(
        inputRef: String,
        formatId: String,
    ) {
        pendingImportPreviewPrefill = inputRef to formatId
    }

    /** Consumes the deferred target exactly once (null when none). */
    internal fun consumePendingImportPreviewPrefill(): Pair<String, String>? {
        val pending = pendingImportPreviewPrefill
        pendingImportPreviewPrefill = null
        return pending
    }
}

/**
 * P7-09 09.0 / T4 (spec sections 1.7/2.2; D-225 Q19): the JVM-assertable seam of the host call site
 * that turns one platform pick decision into the event the host dispatches. `P503App` is a
 * `@Composable` with no JVM harness (the `refreshAfterP705Commit` precedent), so the branch that
 * replaced the silent `-> Unit` drop is extracted here: [ImportPickIntakeDecision.AlreadyInFlight]
 * MUST produce the visible Busy event (the defect this batch removes), while a started intake and
 * a resolved non-pick produce no event of their own (the pipeline / the channel events own them).
 */
internal fun importPickDecisionEvent(decision: ImportPickIntakeDecision): P503UiEvent? =
    when (decision) {
        is ImportPickIntakeDecision.StartIntake -> null
        is ImportPickIntakeDecision.AlreadyInFlight -> P503UiEvent.ImportIntakeBusyLanded
        ImportPickIntakeDecision.NoPipeline -> null
    }

/**
 * P7-04 D-4 (B4 接治落地读有界; spec
 * `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md` D-4): the JVM-assertable seam of the
 * host call site that turns ONE bounded review-list page into the event the pick→intake pipeline
 * dispatches. `P503App.runImportIntakePipeline` is a `@Composable` function with no JVM harness (the
 * [importPickDecisionEvent] precedent), so the page→event mapping lives here and the host only
 * calls it.
 *
 * The landing re-read is `queryPage(ledgerId, IMPORT_REVIEW_PAGE_SIZE, null)` — one page, never
 * the whole list (the whole-table read materialized 61k candidates and hid the user-visible intake
 * result line behind it on the maximum rig). The event therefore carries that page's rows plus its
 * keyset cursor. A null cursor is the final page: 加载更多 then has nothing left to read.
 *
 * FAIL-LOUD: a page the read could not produce — the read port threw, is unimplemented, or the
 * lease never ran — MUST land as [ImportReviewRowsResult.Unavailable], never as
 * `Rows(emptyList())`. An empty `Rows` would clear the list, clear the cursor and read as "no
 * candidates"; the typed failure instead keeps the previous rows AND the previous cursor and raises
 * the read-failure banner (F1 读失败不篡改).
 *
 * D-322 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md` D-1/D-2): [count] is
 * the session's committed duplicate-group count the caller read in the SAME lease right after the
 * intake commits, and it travels to the event INDEPENDENTLY of the page branch — the branch only
 * governs rows/cursor F1 retention, so the `Unavailable` branch carries the caller's count (a value
 * or null) exactly like the `Page` branch. A real `0` is the SQL COUNT(*) true zero of a session
 * without a duplicate group; `null` is "no reading" and only ever falls back to the legacy
 * loaded-rows enumeration — it NEVER reads as zero. The default null preserves the pre-D-322
 * two-argument calls.
 */
internal fun importIntakeLandingEvent(
    session: ImportIntakeSessionSummary,
    page: ImportReviewRowsPageResult,
    count: Long? = null,
): P503UiEvent.ImportFileIntakeResult =
    when (page) {
        is ImportReviewRowsPageResult.Page ->
            P503UiEvent.ImportFileIntakeResult(
                session = session,
                rows = ImportReviewRowsResult.Rows(page.rows),
                nextAfterCandidateId = page.nextAfterCandidateId,
                currentSessionDuplicateGroupCount = count,
                totalCount = page.totalCount,
            )
        ImportReviewRowsPageResult.Unavailable ->
            P503UiEvent.ImportFileIntakeResult(
                session = session,
                rows = ImportReviewRowsResult.Unavailable,
                currentSessionDuplicateGroupCount = count,
            )
    }

/**
 * B6 first-window batch (D-280, spec `docs/specs/archive/2026-11-04-b6-group-card-paged-enumeration-design.md`
 * §3.3 首窗事件落盘后立即开卡): the events of the FIRST window's main-dispatcher hop. The host calls
 * it the moment the first [ImportDuplicateGroupEnumeration.Ready] page arrives, so the card opens on
 * that window (header + batch switch + first-window items) instead of after the whole paged round.
 * The rest of the round lands through [importGroupEnumerationContinuationEvents] and closes through
 * [importGroupEnumerationRoundEndEvents]; the three seams together are the round's dispatch ORDER,
 * which is why they are pure and separately asserted.
 *
 * [cardStillOpen] is the hop-time read of the same fact [cardWasOpenAtRoundStart] captured at round
 * start (review R2-12/R2-13). A card that was open at round start and reads closed now was closed by
 * the user mid-round, and the round must not resurrect it; at hop time both reads see the same
 * closed card, so the round-start capture is the discriminator — a fresh round (the card was never
 * open) MUST open, because opening it is the round's job.
 *
 * A round with nothing to show opens no card: the count query's whole-group total 0 together with an
 * empty first window is the legacy whole-group-empty shape, whose card was never opened either.
 */
internal fun importGroupEnumerationFirstWindowEvents(
    sessionInputRef: String,
    items: List<ImportDuplicateGroupDispositionItem>,
    totalCount: Int,
    cardWasOpenAtRoundStart: Boolean,
    cardStillOpen: Boolean,
): List<P503UiEvent> {
    if (cardWasOpenAtRoundStart && !cardStillOpen) {
        // D-329 diagnostic: the first window is dropped at the seam — the card was open at
        // round start and reads closed at hop time (the user closed it mid-round).
        StartupTrace.emit("group.seam firstWindow open=false")
        return emptyList()
    }
    if (totalCount <= 0 && items.isEmpty()) {
        // D-329 diagnostic: the legacy whole-group-empty shape opens no card (the seam's
        // second drop branch).
        StartupTrace.emit("group.seam firstWindow open=false")
        return emptyList()
    }
    StartupTrace.emit("group.seam firstWindow open=true")
    return listOf(P503UiEvent.StartImportDuplicateGroupDisposition(sessionInputRef, items, totalCount))
}

/**
 * B6 first-window batch (spec §3.3): one CONTINUATION window's main-dispatcher hop — the page
 * appended to the landed prefix at its whole-group [firstOrdinal]. The window is dropped wholesale
 * when the card is no longer open for this round: the user's 返回 closed it (spec §3.5's
 * stale-landing discipline), and a landing never reopens a card ([cardStillOpen] is the existing
 * read — no new state bit).
 */
internal fun importGroupEnumerationContinuationEvents(
    sessionInputRef: String,
    items: List<ImportDuplicateGroupDispositionItem>,
    firstOrdinal: Int,
    cardStillOpen: Boolean,
): List<P503UiEvent> {
    // D-329 diagnostic: a window dropped at the seam (the card closed mid-round) is a
    // visible milestone, not silence.
    val dropped = !cardStillOpen
    StartupTrace.emit("group.seam continuation dropped=$dropped")
    return if (cardStillOpen) {
        listOf(P503UiEvent.ImportGroupEnumerationPageLanded(sessionInputRef, items, firstOrdinal))
    } else {
        emptyList()
    }
}

/**
 * B6 first-window batch (spec §3.3): the round's FINAL main-dispatcher hop, after
 * [P503UiEvent.ImportGroupEnumerationCompleted] and after every window hop the round queued.
 *
 * R2-1 / spec §2.3: any typed page failure — or a round that never landed a window (the count/page
 * contract violation) — voids the whole round: the card the first window may already have opened is
 * CLOSED and the typed list-failure banner lands, so the landed prefix is never left on screen as a
 * smaller group. A completed round dispatches nothing of its own: the landings already published
 * every item.
 */
internal fun importGroupEnumerationRoundEndEvents(
    failed: Boolean,
    anyPageLanded: Boolean,
): List<P503UiEvent> {
    // D-329 diagnostic: the round-end seam — the Close + banner pair landing here is the
    // typed close-out the rig watches for (failed OR a zero-landing round voids the round).
    StartupTrace.emit("group.seam roundEnd failed=$failed")
    return if (failed || !anyPageLanded) {
        listOf(
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Unavailable),
        )
    } else {
        emptyList()
    }
}

/**
 * P7-04 B1/B4 windowed read (design D-5/D-6): which member SOURCE one enumeration round reads.
 * [MemberPages] is the D-5 path — the members come from the session slice itself, one page of
 * members at a time, so the group card no longer depends on how much of the review list is loaded.
 * [LegacyListState] is the pre-D-5 round, unchanged: a composition root that does not wire all
 * three reads keeps exactly today's behaviour — member source = the review list state, keyset page
 * loop over the session duplicate rows. (Legacy test constructions wire not all of the three; the
 * desktop root wired the session candidate page and the count at the D-5 batch and gained the
 * member-review page in the D-5 handoff wiring, `desktop Main.kt` — both product roots now take
 * [MemberPages].)
 *
 * The member path is all-or-nothing on purpose: it has no list state to fall back on and its
 * 共 N 条 header binds to the count read, so a partially wired facade would otherwise enumerate
 * half a group. Selecting [LegacyListState] there keeps the unwired root's round alive instead of
 * turning its 整组确认页 into a typed-failure banner.
 */
internal sealed interface ImportGroupEnumerationMemberSource {
    /** The D-5 member-page path: the three reads the member round needs, all wired. */
    data class MemberPages(
        val memberPageQuery: QueryImportReviewRows,
        val memberReviewPageQuery: QueryImportDuplicateReviewsForSessionMemberPage,
        val countQuery: CountImportDuplicateCandidatesForSession,
    ) : ImportGroupEnumerationMemberSource

    /** The pre-D-5 round over the review list state (unwired roots and legacy compositions). */
    data object LegacyListState : ImportGroupEnumerationMemberSource
}

/**
 * D-5/D-6 path selection for ONE enumeration round — pure, so the choice is assertable without the
 * composable host. [P503App] calls it once per round inside the lease and branches the round on the
 * result; only [ImportGroupEnumerationMemberSource.MemberPages] runs the member-page loop.
 */
internal fun importGroupEnumerationMemberSource(
    memberPageQuery: QueryImportReviewRows?,
    memberReviewPageQuery: QueryImportDuplicateReviewsForSessionMemberPage?,
    countQuery: CountImportDuplicateCandidatesForSession?,
): ImportGroupEnumerationMemberSource =
    if (memberPageQuery != null && memberReviewPageQuery != null && countQuery != null) {
        ImportGroupEnumerationMemberSource.MemberPages(memberPageQuery, memberReviewPageQuery, countQuery)
    } else {
        ImportGroupEnumerationMemberSource.LegacyListState
    }

/**
 * P7-09 09.0 (spec sections 2/3; D-225 Q19; P2-1 fix): the runtime facts [decideExternalNavigation]
 * needs, observed from the P7-06 lease surface rather than hard-coded.
 *
 * Before the P2-1 fix the host seam hard-coded `runtimeReady = true` and only carried a caller
 * `runtimeQuiesced`, so the `!runtimeReady` (STARTUP_NOT_READY / DeferredUntilReady) and quiesce
 * rows of the frozen table were UNREACHABLE in production — the host never observed the runtime it
 * was routing against. [ready] is whether the runtime has an active generation (the lease face's
 * Ready); [quiesced] is whether a P7-06 quiesce/换库 is in progress for the active generation.
 */
internal data class ExternalNavigationRuntimeFacts(
    val ready: Boolean,
    val quiesced: Boolean,
) {
    companion object {
        /**
         * Derives the facts from the lease face in [P503App]: the owner exposes an active
         * generation exactly while it is Ready (`LedgerLeaseScope.activeGenerationForLanding()`),
         * and the host's own render state names an in-progress quiesce/换库. Kept here (not inline
         * in the composable) so the mapping is JVM-assertable.
         */
        fun from(
            activeGeneration: Generation?,
            switchingRuntime: Boolean,
        ): ExternalNavigationRuntimeFacts = ExternalNavigationRuntimeFacts(ready = activeGeneration != null, quiesced = switchingRuntime)
    }
}

/**
 * P7-09 09.0 (spec sections 2/3; D-225 Q19; P2-1 fix): the JVM-assertable seam of the host call site
 * that routes one inbound neutral request. It reads the current state and the host-OBSERVED runtime
 * facts ([facts], from [ExternalNavigationRuntimeFacts.from] over the lease face), applies the frozen
 * routing table ([decideExternalNavigation]) and returns the ONE event that carries the decision back
 * into the reducer. The `P503App` composable itself has no JVM harness, so this seam is where the
 * call-site wiring is pinned — and it is the seam that makes the not-Ready / quiesced rows reachable
 * (the P2-1 fix).
 */
internal fun externalNavigationDecisionEvent(
    state: P503AppState,
    request: ExternalNavigationRequest,
    facts: ExternalNavigationRuntimeFacts,
): P503UiEvent = P503UiEvent.ExternalNavigationDecisionLanded(externalNavigationDecision(state, request, facts))

/**
 * P7-09 09.A fix round (B2; spec section 2.2 line 106): the DECISION itself (not the wrapped event),
 * so the host can both land it in the reducer AND decide whether to additionally hold it in its
 * host-level fallback for a surface the reducer cannot carry the slot on. [externalNavigationDecisionEvent]
 * is the event wrapper over this single decision.
 */
internal fun externalNavigationDecision(
    state: P503AppState,
    request: ExternalNavigationRequest,
    facts: ExternalNavigationRuntimeFacts,
    // P7-09 09.A fix round (B2): the caller may pass the EFFECTIVE existing pending (the reducer's
    // slot OR the host fallback hold on a surface that cannot carry the slot), so a second request
    // arriving while one is host-held hits the frozen RetainOrReplace row instead of silently
    // displacing the first.
    existingPending: PendingExternalNavigation? = state.pendingExternalNavigationSlot(),
): ExternalNavigationDecision =
    decideExternalNavigation(
        state = state,
        request = request,
        runtimeReady = facts.ready,
        runtimeQuiesced = facts.quiesced,
        existingPending = existingPending,
    )

/**
 * A-PERF (P7-04 read-governance batch, spec section 2.3, D-A ruling): the pure decision
 * skeleton of the cached authoritative catalog snapshot's background loading. Non-`@Composable`
 * and stateless of Compose so the single-flight admission and the stale-merge contract are
 * JVM-testable exactly like [P503HostCoordinator] (counting-callback precedent).
 *
 * - [startLoadOnce] is the single-flight admission: concurrent requests merge into the running
 *   load (P704C-SPEC-01/QUAL-02 discipline; only the first request starts the background read).
 * - [loadCompleted] releases the slot AND decides the cache's next value (S2-3): a successful
 *   load installs the fresh snapshot; a failed/absent load keeps the previously loaded value —
 *   a late or failed load can never overwrite a newer cached state, and the first-ever failure
 *   leaves the null loading window standing (the honest 载入中, never a faked empty catalog).
 */
internal class P503CatalogSnapshotLoadCoordinator {
    /**
     * Whether one background snapshot load is running. `@Volatile` for the same reason as the
     * [P503HostCoordinator] single-flight markers: the completion hop writes it on the main
     * dispatcher, and the annotation keeps the contract safe under any future access pattern.
     */
    @Volatile
    private var loadInFlight = false

    /** Single-flight admission. Returns whether THIS call started the load. */
    fun startLoadOnce(start: () -> Unit): Boolean =
        if (loadInFlight) {
            false
        } else {
            loadInFlight = true
            start()
            true
        }

    /**
     * Completion: releases the single-flight slot and returns the snapshot the cache should
     * hold after this load ([current] = the cache value observed at completion time; [fresh] =
     * the background read's outcome, null on failure/absence).
     */
    fun loadCompleted(
        current: CatalogSnapshotView?,
        fresh: CatalogSnapshotView?,
    ): CatalogSnapshotView? {
        loadInFlight = false
        return fresh ?: current
    }
}

/**
 * A-PERF (P7-04 read-governance batch, spec section 2.3, rework path 1a): the pure decision
 * skeleton of the authoritative current-state read's background loading — `refresh()` and the
 * initial load previously ran `facade.queryCurrentState.query()` synchronously on the UI thread
 * (the spec's frozen layer-2 refresh-chain scope, former :264-277/:689-698), the same
 * main-thread wait the ANR trace captured while a background read held the single connection.
 *
 * - [startLoadOnce] is the single-flight admission with COALESCING (P704C-SPEC-01/QUAL-02
 *   discipline): a request arriving while a load runs does NOT start a second read; it marks a
 *   deferred re-run, so the running read's completion is followed by exactly one fresh load that
 *   observes everything committed in between (a plain drop could land data captured before a
 *   just-committed entry and leave it on screen).
 * - [loadCompleted] releases the slot and returns whether the coalesced re-run must start.
 *
 * Serialization note (S2-3): the slot admits exactly one load at a time and the completion hop
 * is the only dispatcher of results, so a late stale result can never interleave with — let
 * alone overwrite — a newer state; the coalesced re-run starts only AFTER the previous result
 * landed.
 */
internal class P503CurrentStateLoadCoordinator {
    /**
     * Whether one background current-state load is running. `@Volatile` for the same reason as
     * the [P503HostCoordinator] single-flight markers.
     */
    @Volatile
    private var loadInFlight = false

    /** Whether at least one request coalesced into the running load awaits a re-run. */
    @Volatile
    private var deferredRequested = false

    /** Single-flight admission with coalescing. Returns whether THIS call started the load. */
    fun startLoadOnce(start: () -> Unit): Boolean =
        if (loadInFlight) {
            deferredRequested = true
            false
        } else {
            loadInFlight = true
            start()
            true
        }

    /**
     * Completion: releases the single-flight slot and returns whether a coalesced request must
     * start one fresh load (exactly one re-run regardless of how many requests merged).
     */
    fun loadCompleted(): Boolean {
        loadInFlight = false
        val rerun = deferredRequested
        deferredRequested = false
        return rerun
    }
}

/**
 * A-PERF (APQUAL-02): the retained-intent consumption decision of the background refresh's
 * main-dispatcher hop. The refresh captured [captured] at its admission point; the hop must
 * consume ONLY that instance — a newer intent submitted while the read was in flight (the
 * submit path writes a fresh one) must survive for its own refresh. Clearing the current value
 * unconditionally would destroy the newer intent; a value-based comparison could consume the
 * wrong (equal-valued) instance, so the decision is identity (`===`) like the rest of the
 * retained-intent lifecycle (instance-matched consumption).
 */
internal fun consumeRetainedIntentAfterRefresh(
    current: RetainedEntryIntent?,
    captured: RetainedEntryIntent?,
): RetainedEntryIntent? = if (current === captured) null else current

/**
 * P7-04.C: the host decision for one platform pick result. [StartIntake] runs the bounded read +
 * intake pipeline (the injected callback), [AlreadyInFlight] reports a concurrent second pick that
 * the single-flight guard refused, and [NoPipeline] means the pick itself resolved (cancellation
 * or typed platform failure) with zero pipeline work.
 *
 * P7-09 09.0 / T4 (spec sections 1.7/2.2; D-225): [AlreadyInFlight] is no longer a silent drop.
 * It carries the visible [ExternalNavigationBusy] the host must land on the overview, so the
 * second pick becomes a visible Busy/待处理 result with zero formal effect (the frozen
 * 禁止静默丢弃 rule). [NoPipeline] stays a zero-diagnostic outcome: a cancellation or a typed
 * launch failure is not a blocked operation and surfaces nothing.
 */
internal sealed interface ImportPickIntakeDecision {
    data class StartIntake(
        val file: PickedImportFile,
    ) : ImportPickIntakeDecision

    /**
     * A concurrent second pick was refused by the single-flight guard. The host MUST land
     * [busy] as a visible result; dropping it into `-> Unit` is the defect this batch removes.
     */
    data class AlreadyInFlight(
        val busy: ExternalNavigationBusy,
    ) : ImportPickIntakeDecision

    data object NoPipeline : ImportPickIntakeDecision
}

/**
 * P5-04.4 S5: the host callback action decided for one evaluation point. The receiver runs the
 * matching callback (refresh for [RefreshAfterResult]/[RetryRefresh], submit for
 * [RetrySubmission], commit-status check for [UnknownCheck]); callback execution lives in
 * [P503App], not in this class.
 */
internal sealed interface HostAction {
    data object RetryRefresh : HostAction

    data class RetrySubmission(
        val draft: TypedEntryDraft,
        val requestId: RequestId,
    ) : HostAction

    data object RefreshAfterResult : HostAction

    data class UnknownCheck(
        val draft: TypedEntryDraft,
        val requestId: RequestId,
    ) : HostAction
}

/**
 * P7-05 (V-19; D-173): whether the landed state still holds a lost P7-05 commit, i.e. one of the
 * three surfaces is `submitting` (its result never arrived). The host keeps its retained request
 * snapshot exactly while this is true, so the manual re-check always has the committed snapshot to
 * resolve against; a surface that left, a landed result (hit or conflict — both clear `submitting`)
 * and every non-P7-05 state release it.
 *
 * Keying the lifecycle on the LANDED state (not on the dispatched event) matters: the reducer
 * absorbs events its surface refuses (e.g. another bin row tapped while a lost restore is in
 * flight), and an event-based clear would then drop the snapshot of a still-lost commit.
 */
internal fun p705SurfaceHoldsLostCommit(landed: P503AppState): Boolean =
    when (landed) {
        is P503AppState.TransactionEdit -> landed.submitting
        is P503AppState.TransferEdit -> landed.submitting
        is P503AppState.VoidConfirm -> landed.submitting
        is P503AppState.RecycleBin -> landed.restore?.submitting == true
        else -> false
    }

/**
 * P7-05 (V-19; D-173): the retained-snapshot value after one landed transition — kept while the
 * surface still holds a lost commit, released otherwise (the instance-identity discipline of the
 * `retainedIntent` lifecycle).
 */
internal fun retainedP705RequestAfterLanding(
    current: RetainedP705Request?,
    landed: P503AppState,
): RetainedP705Request? = if (p705SurfaceHoldsLostCommit(landed)) current else null

/**
 * P7-03 FIX-STALE-1 (D-153): THE single arm-gate for trigger (f)'s two host call sites, called
 * with the post-dispatch [landedState] (AFTER the event that just reduced). The run reached
 * all-terminal exactly when the landed state is the `OverviewEmpty` carrying the retained result
 * summary (`batchResult`) with no Unknown outcome left:
 * - a dispatch run completing with every item terminal — the reducer auto-left on the last
 *   per-item result (table 6.2a: 仅全部项终态后可离开), so the `completed` branch's hop observes
 *   the left-to overview state; or
 * - an Unknown 核对 verdict completing the run's terminal set — either the reducer auto-left on
 *   THIS verdict (it was the last non-terminal item) or the batch had already left (Resume with
 *   nothing undispatched / Abandon retained the summary) and the verdict completed the summary's
 *   last Unknown in place.
 *
 * Never arms (`false`) — and this is what keeps exactly ONE arm per batch run across every
 * ordering:
 * - a completed run that still has an Unknown item: the state is still `ImportBatchSubmitting`
 *   (the Unknown blocks the auto-leave — falsified-ordered trace: pause at Unknown → Resume
 *   dispatches the rest → run completes → `completed` branch must NOT arm → the later 核对
 *   resolution completes the run and arms);
 * - a mid-batch 核对 resolution (state still `ImportBatchSubmitting` — the continuation run's
 *   completed branch arms when it finishes without Unknowns);
 * - a StillUnknown or absorbed verdict (the item keeps its check entry — the run stays
 *   incomplete, the user may retry);
 * - another Unknown still remaining in the summary (not all-terminal yet — a later resolution
 *   completes the run and arms);
 * - any landing without the retained summary (the verdict was absorbed — no run effect).
 */
internal fun shouldArmImportBatchConfirmed(landedState: P503AppState): Boolean {
    val summary = (landedState as? P503AppState.OverviewEmpty)?.importReview?.batchResult ?: return false
    return summary.items.none { it.outcome is ImportBatchItemOutcome.Unknown }
}

/**
 * P8-06 batch b (D-343 section 3.7): whether a landed backup-restore switch result moved the page
 * onto a DIFFERENT graph. The result's [BackupRestoreSwitchResult.landingGeneration] is authoritative:
 * a different generation means the graph was reopened (Committed, a post-publish RolledBack, a
 * post-quiesce abort), while an equal one is a pre-quiesce rejection that changed nothing and a null
 * one has no active generation to compare (the fail-closed recovery). Only a real graph change
 * retires the report period, payload history and unpaid obligation; a rejection preserves them.
 */
internal fun restoreSwitchChangedGraph(
    result: BackupRestoreSwitchResult,
    preSwitchGeneration: Generation?,
): Boolean {
    val landed = result.landingGeneration ?: return false
    return landed != preSwitchGeneration
}

/**
 * P8-06 batch b (D-343 section 3.7): the ONE order the host lands a backup-restore switch result in.
 * The result's own transition runs first (it may close the surface to the preserved overview or keep
 * it with a typed banner); then — only when [restoreSwitchChangedGraph] says the graph really changed
 * — the report lifecycle is retired: the host's memory/period/debt ([retireHostReportLifecycle]) and
 * the reducer-carried slot ([P503UiEvent.RetireReportRegionForGraphSwitch]) on the SAME main hop,
 * before a refresh or any return makes the overview visible. A rejection that never advanced the
 * graph changes nothing, and the report slice never infers the change from the payload itself.
 */
internal fun landRestoreSwitchResult(
    result: BackupRestoreSwitchResult,
    preSwitchGeneration: Generation?,
    dispatch: (P503UiEvent) -> P503AppState,
    retireHostReportLifecycle: () -> Unit,
): P503AppState {
    val landed = dispatch(P503UiEvent.RestoreSwitchResultLanded(result))
    if (!restoreSwitchChangedGraph(result, preSwitchGeneration)) return landed
    retireHostReportLifecycle()
    return dispatch(P503UiEvent.RetireReportRegionForGraphSwitch)
}

/**
 * P8-06 batch b (D-343 sections 3.1.3/3.7): the host's ONE report-region opening + request seam.
 * The composition root runs it for the initial load, the five period choices, the explicit retry and
 * the owed post-write re-request; the JVM tests run the SAME function against the production
 * reducer, memory and coordinator with the effects injected, so the tested wiring is the shipped one:
 * 1. on a wired page whose region is not open yet, dispatch [P503UiEvent.OpenReportRegion] with the
 *    remembered slot (the current result, or the same graph's labelled history);
 * 2. mint the next request token and dispatch the ordinary ([P503UiEvent.SelectReportPeriod]) or the
 *    explicit ([P503UiEvent.RetryReportPeriod]) request for [period] (`null` = the slot's own);
 * 3. only when the reducer ACCEPTED that new token, report the enqueued read to the coordinator and
 *    launch the background read — a refusal starts nothing, spends nothing and serves nothing.
 * Returns whether one read was enqueued.
 */
internal fun openAndStartReportRead(
    current: P503AppState,
    wired: Boolean,
    period: com.unifiedledger.application.P806Period?,
    explicit: Boolean,
    memory: P806ReportSlotMemory,
    sequence: P806ReportRequestSequence,
    coordinator: P503HostCoordinator?,
    currentGeneration: Generation?,
    currentCatalogVersion: Long?,
    dispatch: (P503UiEvent) -> P503AppState,
    launchRead: (Long) -> Unit,
): Boolean {
    var state = current
    if (wired && state is P503AppState.OverviewEmpty && state.reportRegion == null) {
        state = dispatch(P503UiEvent.OpenReportRegion(previous = memory.previousFor(currentGeneration, currentCatalogVersion)))
    }
    val overview = state as? P503AppState.OverviewEmpty ?: return false
    val slot = overview.reportRegion ?: return false
    if (slot.unwired) return false
    val requested = period ?: slot.period
    val requestToken = sequence.next()
    state =
        dispatch(
            if (explicit) {
                P503UiEvent.RetryReportPeriod(requestToken = requestToken, period = requested)
            } else {
                P503UiEvent.SelectReportPeriod(period = requested, requestToken = requestToken)
            },
        )
    val accepted = (state as? P503AppState.OverviewEmpty)?.reportRegion ?: return false
    if (!accepted.loading || accepted.requestToken != requestToken) return false
    coordinator?.reportReadEnqueued(accepted.period)
    launchRead(requestToken)
    return true
}

/**
 * P8-06 batch b (D-343 section 3.7): whether a terminal import batch run produced at least ONE
 * determinate formal write, judged by the EXISTING per-item receipt shape. [shouldArmImportBatchConfirmed]
 * only knows that no item is still Unknown; the report path additionally requires a confirmed item
 * whose receipt carries a formal `transactionId` AND belongs to that same batch candidate (the spine
 * returns the candidate-only receipt when nothing was written, and a cancelled/conflicting claim
 * carries no transaction). Every other outcome — rejected, check-conflict, skipped, still-unknown —
 * and an empty batch write nothing, so the report payload is neither fenced nor re-read. The monthly
 * and budget arms keep the terminal-only gate they already use.
 */
internal fun p806ImportBatchHasDeterminateWrite(landedState: P503AppState): Boolean {
    val summary = (landedState as? P503AppState.OverviewEmpty)?.importReview?.batchResult ?: return false
    return summary.items.any { item ->
        val outcome = item.outcome
        outcome is ImportBatchItemOutcome.Confirmed &&
            outcome.receipt.transactionId != null &&
            outcome.receipt.candidateId == item.item.candidateId
    }
}

/**
 * P7-05 (D-156; spec sections 3.2/3.3/4.3): THE single success gate of the correction/void/restore
 * refresh chain. A determinate success — `Created` or `NoChange` (a replay returned its original
 * receipt, so the effect is already in place) — landed a formal ledger effect and fires the
 * authoritative refresh; every other outcome writes nothing and must NOT refresh:
 * - `StaleCurrentVersion` (the CAS lost; zero writes, no auto-retry),
 * - `RequestIdentityConflict` (a different snapshot under the same request id; zero writes),
 * - `Rejected(code)` (a typed rejection; zero writes).
 * An unresolved (still-unknown) commit is not a result at all — the surface keeps its submitting
 * marker and this gate is never consulted. Correction and void/restore share the merged decision
 * so the two host call sites cannot diverge.
 */
internal fun shouldRefreshAfterP705Commit(result: CorrectTransactionVersionResult): Boolean = result is CorrectTransactionVersionResult.Created || result is CorrectTransactionVersionResult.NoChange

/** The void/restore analogue of [shouldRefreshAfterP705Commit] over the merged result family. */
internal fun shouldRefreshAfterP705Commit(result: VoidTransactionResult): Boolean = result is VoidTransactionResult.Created || result is VoidTransactionResult.NoChange

/**
 * P7-05 (D-156; spec section 4.3): the JVM-assertable seam of the host call site that dispatches a
 * correction commit result and then fires the effective-surface refresh. The `@Composable`
 * `P503App` cannot be exercised by a plain JVM test (the P7-03/P7-04 precedent), so the call-site
 * decision is extracted here: a determinate success ([CorrectTransactionVersionResult.Created]/
 * [NoChange]) calls [P503HostCoordinator.onP705EffectiveSurfaceChanged] exactly once — the
 * authoritative refresh plus the shared post-landing monthly re-request arm — while a rejection,
 * a stale CAS or an identity conflict calls nothing. Tests inject a counting coordinator and assert
 * this seam's branch directly. The `P503App` → seam hop itself remains uncovered: no Compose harness
 * exists for `P503App`, and `app-ui` has an Android target, so `commonTest` cannot source-scan it.
 */
internal fun refreshAfterP705Commit(
    result: CorrectTransactionVersionResult,
    coordinator: P503HostCoordinator,
) {
    if (shouldRefreshAfterP705Commit(result)) coordinator.onP705EffectiveSurfaceChanged()
}

/** The void/restore analogue of [refreshAfterP705Commit] over the merged result family. */
internal fun refreshAfterP705Commit(
    result: VoidTransactionResult,
    coordinator: P503HostCoordinator,
) {
    if (shouldRefreshAfterP705Commit(result)) coordinator.onP705EffectiveSurfaceChanged()
}

/**
 * P7-05 (D-156; spec section 3.4/4.4): the recycle-bin read landing decision. The host always reads
 * the bin fresh off the UI thread; the already-open state captured at request time decides whether
 * the fresh projection opens the bin ([P503UiEvent.OpenRecycleBin]) or refreshes the open list in
 * place ([P503UiEvent.RecycleBinResult]). Extracted so the open/re-read branch is JVM-assertable
 * without the `@Composable` host.
 */
internal fun recycleBinReadEvent(
    alreadyOpen: Boolean,
    result: RecycleBinResult,
): P503UiEvent = if (alreadyOpen) P503UiEvent.RecycleBinResult(result) else P503UiEvent.OpenRecycleBin(result)
