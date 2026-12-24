package com.unifiedledger.ui

import com.unifiedledger.application.CollectDraft
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedManualIncomeResult
import com.unifiedledger.application.ConfirmedManualLendingResult
import com.unifiedledger.application.ConfirmedManualTransferResult
import com.unifiedledger.application.EntryExpressionEvaluator
import com.unifiedledger.application.EntryFieldRetention
import com.unifiedledger.application.EntryPinOrdering
import com.unifiedledger.application.EntryType
import com.unifiedledger.application.ExpenseDraft
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.IncomeDraft
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LendDraft
import com.unifiedledger.application.ManualCollectSaveResult
import com.unifiedledger.application.ManualCollectSubmissionResult
import com.unifiedledger.application.ManualEntryCommitResolution
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualExpenseCommitResolution
import com.unifiedledger.application.ManualExpenseSaveResult
import com.unifiedledger.application.ManualIncomeCommitResolution
import com.unifiedledger.application.ManualIncomeSaveResult
import com.unifiedledger.application.ManualIncomeSubmissionResult
import com.unifiedledger.application.ManualLendSaveResult
import com.unifiedledger.application.ManualLendSubmissionResult
import com.unifiedledger.application.ManualLendingCommitResolution
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualRefundReceiptCommitResolution
import com.unifiedledger.application.ManualRefundReceiptSubmissionResult
import com.unifiedledger.application.ManualRefundRejectionCode
import com.unifiedledger.application.ManualTransferCommitResolution
import com.unifiedledger.application.ManualTransferSaveResult
import com.unifiedledger.application.ManualTransferSubmissionResult
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.RefundReceiptDraft
import com.unifiedledger.application.SearchReadResult
import com.unifiedledger.application.TransferDraft
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.application.validateEntryTypeSupported
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.time.Instant

/**
 * Pure UI state-machine reducer (spec sections 7.1-7.2; P7-02 section 6). The reducer never
 * performs IO, randomness or facade calls; it only consumes events. Any reachable (state, event)
 * combination not listed in the transition table is a programming error and fails fast.
 *
 * P7-02: drafts are typed ([TypedEntryDraft]) and the entry-foundation events
 * (`SelectEntryType`/`UpdateNote`/per-type field updates) are absorbed in every state other than
 * their documented effects; the existing events keep their frozen transitions and ISE behavior
 * (G-B).
 */
fun interface P503Reducer {
    fun reduce(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState
}

class P503ReducerImpl(
    parseAmount: ParseManualExpenseAmount,
    private val currency: CurrencyUnit,
    // P7-02.A E-2: only the deferred "record again" effect reads the clock; the default exists
    // so pre-P7-02 constructions keep compiling (the effect then leaves occurredAt null).
    private val ledgerClock: LedgerClock? = null,
    // P7-02.D E-3: the pure expression evaluator behind EvaluateEntryExpression; stateless, so
    // a default instance keeps pre-D constructions compiling without weakening the product path.
    private val expressionEvaluator: EntryExpressionEvaluator = EntryExpressionEvaluator(),
) : P503Reducer {
    private val validation = P503DraftValidation(parseAmount)

    override fun reduce(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState {
        // P7-06 06.B (D-177; spec sections 3/6): the backup-export event family is state-preserving
        // outside its own surface. OpenBackupExport has its one effect on OverviewEmpty (below);
        // the other four act only on BackupExport. Everywhere else they are absorbed here, so a
        // late/stale dispatch can never reach `unhandled` and turn into an ISE (the P7-04/P7-05
        // "new events never ISE" discipline). The guard is central rather than repeated in every
        // state's absorb list because the family's only designed effect is the one OverviewEmpty
        // transition and the one surface.
        if (backupExportEventAbsorbed(state, event)) return state
        if (backupRestoreEventAbsorbed(state, event)) return state
        if (readableExportEventAbsorbed(state, event)) return state
        if (budgetEventAbsorbed(state, event)) return state
        if (annotationEditEventAbsorbed(state, event)) return state
        if (tagMerchantEventAbsorbed(state, event)) return state
        if (searchEventAbsorbed(state, event)) return state
        if (annotationHistoryEventAbsorbed(state, event)) return state
        if (versionHistoryEventAbsorbed(state, event)) return state
        if (accountFlowEventAbsorbed(state, event)) return state
        // P8-06 batch b (D-343 section 3.7): the report landing is applied BEFORE the guard and
        // before the state dispatch, because it must reach the live overview AND every surface that
        // carries a preserved overview — a read whose landing arrives during a read-only detour
        // must converge the carried slot instead of leaving it loading forever.
        reportRegionLanding(state, event)?.let { return it }
        reportRegionInvalidation(state, event)?.let { return it }
        // P8-06 batch b (D-343 section 3.7): the host's accepted graph switch retires the old graph's
        // report slot before the preserved/returned overview becomes visible (换库/换代不迁移旧槽、
        // 旧历史或旧请求身份).
        val effective = reportRegionGraphRetirement(state, event) ?: state
        if (reportRegionEventAbsorbed(effective, event)) return effective
        // P8-06 batch 3 (D-362 1/2): the report drilldown family's central guard (the report-region
        // family's shape).
        if (reportDrilldownEventAbsorbed(effective, event)) return effective
        // P8-06 batch 4 (D-362 1): the monthly calendar family's central guard.
        if (calendarEventAbsorbed(effective, event)) return effective
        // S4-5a (spec §12.2): the lending-positions family's central guard (the calendar shape).
        if (lendingPositionsEventAbsorbed(effective, event)) return effective
        // S4-5b (spec §12.3): the merchant-accumulation family's central guard (the same shape).
        if (merchantAccumulationEventAbsorbed(effective, event)) return effective
        // S4-5c (spec §10.1 item 6/§12.4): the tag/merchant browse family's central guard.
        if (browseEventAbsorbed(effective, event)) return effective
        if (reconciliationEventAbsorbed(effective, event)) return effective
        if (refundEntryEventAbsorbed(effective, event)) return effective
        // D-372 batch 4: the route-replacement family's central guard (the refund family's shape).
        if (routeReplacementEventAbsorbed(effective, event)) return effective
        if (listScrollRestoredEventAbsorbed(effective, event)) return effective
        if (importRouteEventAbsorbed(effective, event)) return effective
        // D-372 batch 5: the import-session management family. Its only designed effects
        // are the OverviewEmpty transitions below; every other surface absorbs them here, so a late
        // page or a stale detail can never open a panel on a surface that is not the import list
        // (the same central-guard shape as the families above, and no new `unhandled` combination).
        if (importSessionEventAbsorbed(effective, event)) return effective
        // D-376 batch 2: the preview prefill family's central guard (the same shape).
        if (importPreviewPrefillEventAbsorbed(effective, event)) return effective
        // D-376 batch 3A: the HIG three-step family. Its only designed effects are the
        // OverviewEmpty transitions below; every other state absorbs it here, so a late landing
        // can never reach `unhandled` and become an ISE.
        if (higImportEventAbsorbed(effective, event)) return effective
        // D-372 batch 5: the 整组「仍然导入」 intent. Its one designed effect is the
        // open group card on the IMPORT overview; every other surface absorbs it here (the same
        // central-guard shape), so the new event adds no `unhandled` combination.
        if (importGroupKeepImportEventAbsorbed(effective, event)) return effective
        if (importBatchExcludeEventAbsorbed(effective, event)) return effective
        // D-369 B (spec section 7.1): the ACCOUNTS 账户与分类管理 route family — the same central
        // guard shape as the families above. Its only designed effect is the two OverviewEmpty
        // transitions below; every other state absorbs both intents, so no dispatch can become an ISE.
        if (catalogManagementEventAbsorbed(effective, event)) return effective
        // D-S2-3 (spec §10.7; D-374 section 3.6): the HIG shell-page family — the same central-guard
        // shape as the route family above. Its only designed effect is the two OverviewEmpty
        // transitions below; every other state absorbs both intents, so a late dispatch can never
        // reach `unhandled` and turn into an ISE.
        if (shellPageEventAbsorbed(effective, event)) return effective
        // D-S2-4 (spec §3.6): the three appearance settings are DISPLAY state whose single truth is
        // the `AppearancePreferences` port, not this state machine. The event is dispatched exactly
        // like every other one, but the reducer returns the state untouched in EVERY state — no copy,
        // no field, no second source that could drift from the port — and the guardian below is
        // therefore the one place that decides their silence. The host
        // (`P503HostCoordinator.applyAppearanceSettingsEvent`) is what writes the port.
        if (isAppearanceSettingsEvent(event)) return effective
        // D-S4-1-3 (spec §12.1): the HIG result face's 「完成」 leg. The reducer performs no IO and a
        // transient result object carries no overview snapshot, so the event is absorbed in EVERY
        // state here — the central guard (the appearance-settings shape) is what keeps a stale
        // dispatch from reaching `unhandled` and turning into an ISE. The host's existing
        // authoritative refresh is what lands the overview, and P8 never dispatches the event.
        if (event is P503UiEvent.FinishResult) return effective
        externalNavigationTransition(effective, event)?.let { return it }
        val reduced =
            when (effective) {
                is P503AppState.Ready -> reduceReady(effective, event)
                is P503AppState.OverviewEmpty -> reduceOverviewEmpty(effective, event)
                is P503AppState.TransactionDetail -> reduceTransactionDetail(effective, event)
                is P503AppState.AccountFlow -> reduceAccountFlow(effective, event)
                is P503AppState.ReportDrilldown -> reduceReportDrilldown(effective, event)
                is P503AppState.Calendar -> reduceCalendar(effective, event)
                is P503AppState.LendingPositions -> reduceLendingPositions(effective, event)
                is P503AppState.MerchantAccumulation -> reduceMerchantAccumulation(effective, event)
                is P503AppState.Browse -> reduceBrowse(effective, event)
                is P503AppState.ReconciliationQueue -> reduceReconciliationQueue(effective, event)
                is P503AppState.ReconciliationDetail -> reduceReconciliationDetail(effective, event)
                is P503AppState.ImportCandidateDetail -> reduceImportCandidateDetail(effective, event)
                is P503AppState.ImportBatchConfirm -> reduceImportBatchConfirm(effective, event)
                is P503AppState.ImportBatchSubmitting -> reduceImportBatchSubmitting(effective, event)
                is P503AppState.TransactionEdit -> reduceTransactionEdit(effective, event)
                is P503AppState.TransferEdit -> reduceTransferEdit(effective, event)
                is P503AppState.RouteReplacement -> reduceRouteReplacement(effective, event)
                is P503AppState.TransactionAnnotationEdit -> reduceTransactionAnnotationEdit(effective, event)
                is P503AppState.VoidConfirm -> reduceVoidConfirm(effective, event)
                is P503AppState.RecycleBin -> reduceRecycleBin(effective, event)
                is P503AppState.BackupExport -> reduceBackupExport(effective, event)
                is P503AppState.BackupRestore -> reduceBackupRestore(effective, event)
                is P503AppState.ReadableExport -> reduceReadableExport(effective, event)
                is P503AppState.BudgetConfig -> reduceBudgetConfig(effective, event)
                is P503AppState.Search -> reduceSearch(effective, event)
                is P503AppState.RestoreSessionTerminal -> reduceRestoreSessionTerminal(effective, event)
                is P503AppState.Editing -> reduceEditing(effective, event)
                is P503AppState.AwaitingConfirmation -> reduceAwaitingConfirmation(effective, event)
                is P503AppState.Submitting -> reduceSubmitting(effective, event)
                is P503AppState.Created -> reduceTransientResult(event, effective)
                is P503AppState.NoChange -> reduceTransientResult(event, effective)
                is P503AppState.Recovered -> reduceTransientResult(event, effective)
                is P503AppState.RequestIdentityConflict -> reduceRequestIdentityConflict(effective, event)
                is P503AppState.DomainRejected -> reduceDomainRejected(effective, event)
                is P503AppState.InfrastructureFailure -> reduceInfrastructureFailure(effective, event)
                is P503AppState.UnknownCommit -> reduceUnknownCommit(effective, event)
            }
        // P8-06 batch b (D-343 section 3.7): a failed authoritative refresh concludes a write-stale
        // slot even on a surface that absorbs the refresh family, so the region never keeps a pending
        // face with no read and no retry. The overview's own READ-failure page is a non-carrier and
        // passes through untouched.
        return if (event is P503UiEvent.RefreshFailed) reduced.concludeReportWriteStale() else reduced
    }

    /**
     * P7-06 06.B (D-177): whether the backup-export event must be absorbed in [state] because it
     * belongs to another state's surface. `OpenBackupExport` is designed for OverviewEmpty; the
     * other four for BackupExport. See [reduce]'s note.
     */
    private fun backupExportEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            P503UiEvent.OpenBackupExport -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.UpdateBackupPassword,
            P503UiEvent.ConfirmBackupExport,
            is P503UiEvent.BackupExportResultLanded,
            P503UiEvent.CloseBackupExport,
            -> state !is P503AppState.BackupExport
            else -> false
        }

    /**
     * P7-06 06.D (D-182): whether the restore event must be absorbed in [state] because it belongs
     * to another state's surface (the export family's absorb discipline, same shape). The restore
     * family's designed effects are the one OverviewEmpty transition, the one BackupRestore
     * surface AND — P8-00 b2 (2026-11-08 user ruling) — the drawer-carrier route from BackupExport
     * (the 备份与恢复 drawer row opens the export face, whose restore route opens the restore
     * surface); everywhere else (including RestoreSessionTerminal, whose only exit is `Exit`)
     * every restore event is absorbed, so a late/stale dispatch can never reach `unhandled` and
     * turn into an ISE.
     */
    private fun backupRestoreEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            P503UiEvent.OpenBackupRestore ->
                state !is P503AppState.OverviewEmpty && state !is P503AppState.BackupExport
            is P503UiEvent.UpdateRestorePassword,
            P503UiEvent.ConfirmRestorePreflight,
            is P503UiEvent.RestorePreflightLanded,
            P503UiEvent.ConfirmBackupRestoreSwitch,
            is P503UiEvent.RestoreSwitchResultLanded,
            P503UiEvent.CloseBackupRestore,
            -> state !is P503AppState.BackupRestore
            else -> false
        }

    /**
     * P8-05 批 b (D-331 spec sections 4 批 b / D-E8-D-E10): whether the readable-export event
     * must be absorbed in [state] because it belongs to another surface (the backup-export
     * family's absorb discipline, same shape). `OpenReadableExport` is designed for
     * OverviewEmpty (the drawer row route); the other five act only on ReadableExport.
     * Everywhere else they are absorbed here, so a late/stale dispatch can never reach
     * `unhandled` and turn into an ISE (the "new events never ISE" discipline).
     */
    private fun readableExportEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            P503UiEvent.OpenReadableExport -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.ReadableExportProgressLanded,
            P503UiEvent.ConfirmReadableExport,
            P503UiEvent.RequestReadableExportCancel,
            is P503UiEvent.ReadableExportResultLanded,
            P503UiEvent.CloseReadableExport,
            -> state !is P503AppState.ReadableExport
            else -> false
        }

    /**
     * P7-07 07.D (D-184; spec sections 3.4/4/5): whether the budget event must be absorbed in
     * [state] because it belongs to another surface (the export family's absorb discipline).
     * `OpenBudgetConfig` is designed for OverviewEmpty; the config-dialog events for
     * BudgetConfig; `BudgetMonthLanded` applies to EVERY state in [carriesBudgetMonthSurface]
     * — the live overview AND the surfaces that carry a preserved overview (fix round P1-2).
     * Everywhere else (including Ready before the overview exists) every budget event is
     * absorbed, so a late/stale dispatch can never reach `unhandled` and turn into an ISE.
     * The guard is central because each family's designed effects are the one OverviewEmpty
     * transition, the carried-overview applications and the one config surface.
     */
    private fun budgetEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            // The landed budget read applies to every state that carries a preserved overview
            // (the P1-2 fix round): the overview copies, the carrying surface keeps its own
            // fields. Absorbed only where no budget region can ever render.
            is P503UiEvent.BudgetMonthLanded -> !carriesBudgetMonthSurface(state)
            is P503UiEvent.OpenBudgetConfig -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.UpdateBudgetLimitText,
            P503UiEvent.ConfirmBudgetLimit,
            P503UiEvent.ConfirmBudgetClose,
            is P503UiEvent.BudgetConfigResultLanded,
            P503UiEvent.BudgetCommitUnknownLanded,
            P503UiEvent.CloseBudgetConfig,
            -> state !is P503AppState.BudgetConfig
            else -> false
        }

    /**
     * P1-2 fix round: the single source of truth for "a budget-month landing can be APPLIED
     * here" lives on [carriedBudgetMonthOverview]; this predicate is its reducer-side view.
     */
    private fun carriesBudgetMonthSurface(state: P503AppState): Boolean = state.carriedBudgetMonthOverview() != null

    /**
     * P7-08 08.B-2 (spec section 4.4): the annotation-edit event family is state-preserving outside
     * its own surface. `OpenTransactionAnnotationEdit` has its one effect on TransactionDetail
     * (below); the other four act only on TransactionAnnotationEdit. Everywhere else they are
     * absorbed here so a late/stale dispatch can never reach `unhandled` (the P7-04/P7-05 "new
     * events never ISE" discipline) — the same central-guard shape as the backup/budget families.
     */
    private fun annotationEditEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenTransactionAnnotationEdit -> state !is P503AppState.TransactionDetail
            is P503UiEvent.UpdateAnnotationTagSelection,
            is P503UiEvent.UpdateAnnotationMerchant,
            P503UiEvent.ConfirmTransactionAnnotationEdit,
            is P503UiEvent.TransactionAnnotationEditResult,
            -> state !is P503AppState.TransactionAnnotationEdit
            else -> false
        }

    /**
     * P7-08 08.C: the tag/merchant catalog-management event family is state-preserving outside the
     * overview (the annotation-edit family's absorb discipline): every one of its designed effects
     * lives on OverviewEmpty, so everywhere else they are absorbed here and a late/stale dispatch can
     * never reach `unhandled` (the "new events never ISE" discipline).
     */
    private fun tagMerchantEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            P503UiEvent.OpenTagCreateDialog,
            P503UiEvent.OpenMerchantCreateDialog,
            is P503UiEvent.OpenTagRenameDialog,
            is P503UiEvent.OpenMerchantRenameDialog,
            is P503UiEvent.OpenTagDeleteDialog,
            is P503UiEvent.OpenMerchantDeleteDialog,
            is P503UiEvent.ManageTagActive,
            is P503UiEvent.ManageMerchantActive,
            is P503UiEvent.TagMerchantCommandLanded,
            -> state !is P503AppState.OverviewEmpty
            else -> false
        }

    /**
     * P8-02 i2a (D7-1..D7-7; spec sections 2.1/2.4/2.5): the search event family is
     * state-preserving outside its own surface (the reconciliation family's central-guard shape).
     * `OpenSearch` has its one effect on the overview it is opened from (the HOME capsule); every
     * other family event acts only on [P503AppState.Search]. Everywhere else — including `Ready`
     * before the overview exists — every family event is absorbed, so a late or stale dispatch can
     * never reach `unhandled` and turn into an ISE.
     */
    private fun searchEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenSearch -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.UpdateSearchKeyword,
            is P503UiEvent.SelectSearchWindow,
            is P503UiEvent.UpdateSearchCustomStart,
            is P503UiEvent.UpdateSearchCustomEnd,
            is P503UiEvent.ToggleSearchTag,
            is P503UiEvent.SetSearchTagMatch,
            is P503UiEvent.SelectSearchMerchant,
            P503UiEvent.SubmitSearch,
            P503UiEvent.RequestSearchPage,
            is P503UiEvent.SearchPageLanded,
            -> state !is P503AppState.Search
            else -> false
        }

    /**
     * P8-03 i2b (D-312; spec sections 2.2/2.3): the refund candidate event family is state-preserving
     * outside the editor (the search family's central-guard shape). The read completion acts only on
     * [P503AppState.Editing]; the two user intents also act on the two re-entry screens, which keep
     * the refund surface live, and are absorbed everywhere else so a late or stale dispatch can never
     * reach `unhandled` and turn into an ISE.
     */
    private fun refundEntryEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.SelectRefundOriginal,
            P503UiEvent.RetryRefundCandidates,
            ->
                state !is P503AppState.Editing &&
                    state !is P503AppState.DomainRejected &&
                    state !is P503AppState.RequestIdentityConflict
            is P503UiEvent.RefundCandidatesLoaded -> state !is P503AppState.Editing
            else -> false
        }

    /**
     * D-372 batch 4 (recovery §14-15): the route-replacement event family is state-preserving
     * outside its designed states (the refund/search central-guard shape). The two detail-shaped
     * events — the preview landing and the open intent — act only on the MATCHING open detail; every
     * other member of the family acts only on [P503AppState.RouteReplacement]. A late/stale dispatch
     * is therefore absorbed everywhere else and can never reach `unhandled` (the D-222 V3 lesson).
     *
     * The preview landing is id-guarded exactly like the annotation/version history landings: a
     * landing for a different transaction, a non-Success detail payload, or any other state is
     * absorbed whole, so a preview can never attach to the wrong detail. The read-back landing is
     * guarded by the surface's own frozen transaction id for the same reason.
     */
    private fun routeReplacementEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.RouteReplacementPreviewLanded -> {
                val surface = state as? P503AppState.TransactionDetail
                val detail = surface?.detail
                surface == null ||
                    // HOME-only: a secondary read-only detail never carries this preview.
                    surface.returnTo != null ||
                    detail !is com.unifiedledger.application.TransactionDetailResult.Success ||
                    detail.detail.transactionId != event.transactionId
            }
            is P503UiEvent.OpenRouteReplacement ->
                // HOME-only: a secondary read-only detail (`returnTo != null`) never opens this
                // surface, and no preview means nothing to offer.
                state !is P503AppState.TransactionDetail ||
                    state.returnTo != null ||
                    state.routeReplacementPreview == null
            // Every asynchronous outcome is bound to BOTH the transaction and the surface token: a
            // late page/refresh/result/read-back minted for another replacement is absorbed whole.
            is P503UiEvent.RouteReplacementRefundCandidatesLanded ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementTargetOptionsLanded ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementResult ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementCommitUnresolved ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementCommitNotSent ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementLostGeneration ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementReadbackLanded ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementReadbackFailed ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RouteReplacementPreviewRefreshed ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            is P503UiEvent.RetryRouteReplacementStatusCheck ->
                !routeReplacementSurfaceMatches(state, event.transactionId, event.surfaceToken)
            P503UiEvent.CloseRouteReplacement,
            is P503UiEvent.SelectRouteReplacementDestinationAccount,
            is P503UiEvent.SelectRouteReplacementOriginal,
            P503UiEvent.RequestRouteReplacementRefundCandidatesMore,
            is P503UiEvent.ConfirmRouteReplacement,
            -> state !is P503AppState.RouteReplacement
            else -> false
        }

    /** Whether an asynchronous outcome still belongs to the OPEN replacement page instance. */
    private fun routeReplacementSurfaceMatches(
        state: P503AppState,
        transactionId: TransactionId,
        surfaceToken: Long,
    ): Boolean {
        val surface = state as? P503AppState.RouteReplacement ?: return false
        return surface.transactionId == transactionId && surface.surfaceToken == surfaceToken
    }

    /**
     * P7-08 08.D (spec section 3.5): the annotation-history landing is state-preserving everywhere
     * except the matching read-only detail (its ONE designed effect: the history block's payload).
     * A landing for a different transaction, a non-Success detail payload, or any other state is
     * absorbed here — the central-guard shape keeps a late/stale dispatch from ever reaching
     * `unhandled` (the D-222 V3 lesson: a new event must be absorbed in EVERY reducer state).
     */
    private fun annotationHistoryEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.TransactionAnnotationHistoryLanded -> {
                val detail = (state as? P503AppState.TransactionDetail)?.detail
                detail !is com.unifiedledger.application.TransactionDetailResult.Success ||
                    detail.detail.transactionId != event.transactionId
            }
            else -> false
        }

    /**
     * P8-00 b3 (V-6): the version-history landing is state-preserving everywhere except the
     * matching read-only detail (the annotationHistoryEventAbsorbed twin: ONE designed effect —
     * the history block's typed payload). A landing for a different transaction, a non-Success
     * detail payload, or any other state is absorbed here, so a late/stale dispatch can never
     * reach `unhandled`.
     */
    private fun versionHistoryEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.TransactionVersionHistoryLanded -> {
                val detail = (state as? P503AppState.TransactionDetail)?.detail
                detail !is com.unifiedledger.application.TransactionDetailResult.Success ||
                    detail.detail.transactionId != event.transactionId
            }
            else -> false
        }

    /**
     * P8-00 b3 (V-5): the account-flow event family is state-preserving outside its designed
     * states (the backup-export family's central-guard shape). `SelectAccountFlow` has its one
     * effect on OverviewEmpty; `CloseAccountFlow`/`RequestAccountFlowMorePage`/
     * `AccountFlowPageLanded` act only on AccountFlow. Everywhere else (including Ready
     * before the overview exists) every family event is absorbed, so a late/stale dispatch can
     * never reach `unhandled` and turn into an ISE (table 6.2a: 新事件在非设计态全部吸收).
     * P8-06 typed returnTo 批 1 (D-360/D-361): `SelectTransaction` joins the family's designed
     * effects on AccountFlow (the posting row opens the carried detail) — it is NOT routed
     * through this guard; its absorption on the other states stays in each state's own absorb
     * list, as it was before.
     */
    private fun accountFlowEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.SelectAccountFlow -> state !is P503AppState.OverviewEmpty
            P503UiEvent.CloseAccountFlow,
            is P503UiEvent.RequestAccountFlowMorePage,
            is P503UiEvent.AccountFlowPageLanded,
            -> state !is P503AppState.AccountFlow
            else -> false
        }

    /**
     * P8-06 batch b (D-343 sections 3.1.3/3.7): the analysis report region's event family is
     * state-preserving outside the overview that owns the slot (the account-flow family's
     * central-guard shape). The three INTENT events have their one effect on
     * [P503AppState.OverviewEmpty] with a slot — no slot means no report capability, so an unwired
     * page absorbs them all. The landing ([P503UiEvent.ReportPeriodResult]) is consumed earlier by
     * [reportRegionLanding]; reaching this guard with one means no surface carries an overview, so
     * it is absorbed with zero change. Every pre-existing event stays unlisted.
     */
    private fun reportRegionEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenReportRegion -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.SelectReportPeriod,
            is P503UiEvent.RetryReportPeriod,
            is P503UiEvent.UpdateReportCustomRange,
            P503UiEvent.OpenReportCustomInputs,
            -> state !is P503AppState.OverviewEmpty || state.reportRegion == null
            is P503UiEvent.ReportPeriodResult -> true
            // The invalidation is applied centrally BEFORE this guard (the carrier write); reaching
            // it here means no surface carries a report slot, so nothing can be fenced.
            is P503UiEvent.InvalidateReportRegion -> true
            // The graph-switch retirement is applied centrally BEFORE this guard too; reaching it
            // here means the page carries no report slot, so there is nothing to retire.
            P503UiEvent.RetireReportRegionForGraphSwitch -> true
            else -> false
        }

    /**
     * P8-06 batch 3 (D-362 1/2; spec sections 3.7/3.9/3.10.4): the report-drilldown event family is
     * state-preserving outside its designed states (the report-region family's central-guard shape).
     * `OpenReportDrilldown` has its one effect on [P503AppState.OverviewEmpty]; `CloseReportDrilldown`,
     * `RequestReportDrilldownPage` and `ReportDrilldownPageLanded` act only on
     * [P503AppState.ReportDrilldown]. Everywhere else — including `Ready` before the overview exists
     * and a read-only detail opened from the drilldown — every family event is absorbed, so a late
     * or stale dispatch can never reach `unhandled` and turn into an ISE. `SelectTransaction` and
     * `ListScrollRestored` are NOT routed through this guard: each already has its own designed
     * transition on the drilldown (and the other states' own absorb lists).
     */
    private fun reportDrilldownEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenReportDrilldown -> state !is P503AppState.OverviewEmpty && state !is P503AppState.Calendar
            P503UiEvent.CloseReportDrilldown,
            is P503UiEvent.RequestReportDrilldownPage,
            is P503UiEvent.ReportDrilldownPageLanded,
            -> state !is P503AppState.ReportDrilldown
            else -> false
        }

    /**
     * P8-06 batch 4 (D-362 1; spec sections 3.7/3.8/3.10): the monthly calendar event family is
     * state-preserving outside its designed states (the drilldown family's central-guard shape).
     * `OpenCalendar` has its one effect on [P503AppState.OverviewEmpty]; the month cursor, the read
     * request, the landing and the close act only on [P503AppState.Calendar]. Everywhere else every
     * family event is absorbed, so a late or stale dispatch can never reach `unhandled`.
     */
    private fun calendarEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenCalendar -> state !is P503AppState.OverviewEmpty
            P503UiEvent.CloseCalendar,
            is P503UiEvent.SelectCalendarMonth,
            is P503UiEvent.RequestCalendarMonth,
            is P503UiEvent.CalendarMonthLanded,
            -> state !is P503AppState.Calendar
            else -> false
        }

    /**
     * S4-5a (spec §12.2; D-S4-5a-1): the lending-positions event family is state-preserving outside its
     * designed states (the calendar family's central-guard shape). `OpenLendingPositions` has its one
     * effect on [P503AppState.OverviewEmpty]; the read request and its landing act only on
     * [P503AppState.LendingPositions]. Everywhere else every family event is absorbed, so a late or
     * stale dispatch can never reach `unhandled` and turn into an ISE.
     */
    private fun lendingPositionsEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            P503UiEvent.OpenLendingPositions -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.RequestLendingPositions,
            is P503UiEvent.LendingPositionsLanded,
            -> state !is P503AppState.LendingPositions
            else -> false
        }

    /**
     * S4-5b (spec §12.3; D-S4-5b-1): the merchant-accumulation event family is state-preserving
     * outside its designed states (the calendar/lending-positions central-guard shape).
     * `OpenMerchantAccumulation` has its one effect on [P503AppState.OverviewEmpty]; the month cursor,
     * the read request and the landing act only on [P503AppState.MerchantAccumulation]. Everywhere else
     * every family event is absorbed, so a late or stale dispatch can never reach `unhandled` and turn
     * into an ISE.
     */
    private fun merchantAccumulationEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenMerchantAccumulation -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.SelectMerchantAccumulationMonth,
            is P503UiEvent.RequestMerchantAccumulation,
            is P503UiEvent.MerchantAccumulationLanded,
            -> state !is P503AppState.MerchantAccumulation
            else -> false
        }

    /**
     * S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the tag/merchant browse event family is
     * state-preserving outside its designed states (the lending-positions central-guard shape).
     * `OpenBrowse` has its one effect on [P503AppState.OverviewEmpty]; the read request and the landing
     * act only on [P503AppState.Browse]. Everywhere else every family event is absorbed, so a late or
     * stale dispatch — including one that races the page's own close, when the surface is already back
     * on the overview — can never reach `unhandled` and turn into an ISE.
     */
    private fun browseEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenBrowse -> state !is P503AppState.OverviewEmpty
            is P503UiEvent.RetryBrowse,
            is P503UiEvent.LandBrowse,
            -> state !is P503AppState.Browse
            else -> false
        }

    /**
     * P8-06 batch b (D-343 section 3.7): applies one landing to the live overview (and to the
     * preserved overview of every carrier) and returns the rebuilt state, or `null` when this state
     * carries no overview at all.
     */
    private fun reportRegionLanding(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState? {
        if (event !is P503UiEvent.ReportPeriodResult) return null
        return withCarriedReportOverview(state) { overview -> applyReportPeriodResult(overview, event) }
    }

    /**
     * P8-06 batch b (D-343 section 3.7; D-362 section 4): the ONE place a report landing changes an
     * overview. Only the slot's ACTIVE request can land (a superseded token, another period,
     * another ledger, or a request whose issued currency axis / per-currency rows no longer match
     * the slot's current payload is a no-op); a matching request whose
     * generation/catalog advanced ends only its loading and keeps
     * the last success labelled as old context; a rejected payload or a typed read failure is
     * carried as the failure after ending that request. A success replaces the payload WHOLE and
     * anchors the requested period on the resolved window, so the week/month/year cursors step from
     * what was actually read.
     */
    private fun applyReportPeriodResult(
        overview: P503AppState.OverviewEmpty,
        event: P503UiEvent.ReportPeriodResult,
    ): P503AppState.OverviewEmpty {
        val slot = overview.reportRegion ?: return overview
        val read = event.read
        return when (p806ReportLandingDecision(overview, read, event.currentGeneration, event.currentCatalogVersion)) {
            P806ReportLandingDecision.STALE_REQUEST -> overview
            // P8-06 batch 5 (D-362 section 4): the payload context the request was issued against is
            // no longer the slot's current one. Same whole-block drop as a stale request: the slot,
            // its payload and its loading marker stay exactly as they were.
            P806ReportLandingDecision.STALE_CONTEXT -> overview
            // Every branch below CONCLUDES the fenced request, so the payload stops being write-stale
            // (the failure or the success now explains it); a stale request that matches nothing
            // keeps the stale mark, so old data can never read as current meanwhile.
            P806ReportLandingDecision.STALE_GENERATION ->
                overview.copy(reportRegion = slot.copy(loading = false, failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable, writeStale = false, writeRefreshed = false))
            P806ReportLandingDecision.CATALOG_ADVANCED ->
                overview.copy(
                    reportRegion = slot.copy(loading = false, failure = com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch, writeStale = false, writeRefreshed = false),
                )
            P806ReportLandingDecision.PAYLOAD_REJECTED ->
                overview.copy(reportRegion = slot.copy(loading = false, failure = com.unifiedledger.application.P806SnapshotFailure.InvalidState, writeStale = false, writeRefreshed = false))
            P806ReportLandingDecision.ACCEPTED ->
                when (read) {
                    is P806ReportRead.Refused ->
                        overview.copy(reportRegion = slot.copy(loading = false, failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable, writeStale = false, writeRefreshed = false))
                    is P806ReportRead.Unwired ->
                        overview.copy(reportRegion = slot.copy(loading = false, unwired = true, writeStale = false, writeRefreshed = false))
                    is P806ReportRead.Landed ->
                        when (val result = read.result) {
                            is com.unifiedledger.application.P806SnapshotResult.Success ->
                                overview.copy(
                                    reportRegion =
                                        slot.copy(
                                            loading = false,
                                            failure = null,
                                            period = p806ReportAnchoredPeriod(slot.period, result.snapshot),
                                            landed = result.snapshot,
                                            landedKind = read.request.period.kind,
                                            landedAsOf = read.capture.asOf,
                                            landedGeneration = read.capture.generation,
                                            landedCatalogVersion = read.capture.catalogVersion,
                                            writeStale = false,
                                            // D-343 section 3.7.4: a matching success that concludes a
                                            // write-stale slot IS the authoritative post-write refresh.
                                            writeRefreshed = slot.writeStale,
                                        ),
                                )
                            is com.unifiedledger.application.P806SnapshotResult.Failed ->
                                overview.copy(reportRegion = slot.copy(loading = false, failure = result.failure, writeStale = false, writeRefreshed = false))
                        }
                }
        }
    }

    /**
     * P8-06 batch b (D-343 section 3.7): applies the determinate-write invalidation to the live
     * overview (and to the preserved overview of every carrier) — the write may start on a carrier
     * surface whose carried slot holds the in-flight request. Returns `null` when this state carries
     * no overview.
     */
    private fun reportRegionInvalidation(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState? {
        if (event !is P503UiEvent.InvalidateReportRegion) return null
        return withCarriedReportOverview(state) { overview -> applyReportInvalidation(overview) }
    }

    /**
     * P8-06 batch b: the ONE place a determinate write fences the slot. The request in flight is
     * fenced at its own token and ENDED, the last success becomes write-stale old data, and a request
     * with a HIGHER token — the one the post-write re-request will mint — is unaffected because the
     * fence is the max, not a reset.
     *
     * A slot with a payload keeps a REAL pending marker (`loading`) because its owed authoritative
     * re-read is still to come: the region shows the write-stale notice, never a READY. A slot with
     * no payload has nothing to protect and nothing pending, so it ends as the ordinary not-loaded
     * surface instead of a fabricated read.
     */
    private fun applyReportInvalidation(overview: P503AppState.OverviewEmpty): P503AppState.OverviewEmpty {
        val slot = overview.reportRegion ?: return overview
        val protectsPayload = slot.landed != null
        return overview.copy(
            reportRegion =
                slot.copy(
                    fenceToken = maxOf(slot.fenceToken, slot.requestToken),
                    loading = protectsPayload,
                    failure = null,
                    writeStale = protectsPayload,
                    // A new determinate write supersedes any prior refresh notice.
                    writeRefreshed = false,
                ),
        )
    }

    /**
     * P8-06 batch b (D-343 section 3.7): the authoritative refresh FAILED, so a slot that is still
     * WAITING FOR THAT REFRESH must stop: the failure is the region's now-concluded outcome (named
     * failure + the labelled old payload + a retry entry), never a stuck pending face with no read
     * and no retry. Only the outer wait is concluded — the marker the invalidation left at the fence
     * (`requestToken <= fenceToken`); a report read ACCEPTED after the fence (`requestToken >
     * fenceToken`) is the region's own request and an unrelated refresh failure must not end it.
     * Performed after the state's own transition, so a surface that absorbs the refresh failure still
     * converges its carried slot, while the overview's own READ-failure page is untouched.
     */
    private fun P503AppState.concludeReportWriteStale(): P503AppState =
        withCarriedReportOverview(this) { overview ->
            val slot = overview.reportRegion ?: return@withCarriedReportOverview overview
            if (!slot.writeStale || !slot.loading || slot.requestToken > slot.fenceToken) return@withCarriedReportOverview overview
            overview.copy(
                reportRegion =
                    slot.copy(
                        loading = false,
                        writeStale = false,
                        failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable,
                        writeRefreshed = false,
                    ),
            )
        } ?: this

    /**
     * P8-06 batch b (D-343 sections 3.1.3/3.7): the report-slice retirement of an old graph's slot.
     * The host sends [P503UiEvent.RetireReportRegionForGraphSwitch] only when its ONE authoritative
     * predicate ([restoreSwitchChangedGraph], comparing the result's landingGeneration with the
     * captured pre-switch generation) says the graph really changed, and on the same main hop as the
     * switch result — so the preserved/returned overview is clean before it becomes visible. The whole
     * slot is dropped: a payload-less failed or in-flight slot would otherwise keep a stale failure
     * (blocking the new graph's default first read) or a pending marker an old token could never
     * conclude. A page without a slot or without a carrier is a no-op.
     */
    private fun reportRegionGraphRetirement(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState? {
        if (event !is P503UiEvent.RetireReportRegionForGraphSwitch) return null
        return withCarriedReportOverview(state) { overview ->
            if (overview.reportRegion == null) overview else overview.copy(reportRegion = null)
        }
    }

    /**
     * P8-06 batch b: rebuilds [state] with [transform] applied to its preserved overview, or `null`
     * when this state carries none. The carrier table itself lives on
     * [P503AppState.carriedReportCarrier] — ONE mapping serving both this write-back and the host's
     * memory/coordinator reads, so the two can never drift apart.
     *
     * A transform that returns its input UNCHANGED keeps the state instance too: the report slice
     * ends on the absorb paths (an unrelated refresh failure, a superseded landing, a page with no
     * slot), and those paths promise the state "returned unchanged", not a structurally equal copy
     * of it.
     */
    private fun withCarriedReportOverview(
        state: P503AppState,
        transform: (P503AppState.OverviewEmpty) -> P503AppState.OverviewEmpty,
    ): P503AppState? {
        val carrier = state.carriedReportCarrier() ?: return null
        val transformed = transform(carrier.overview)
        return if (transformed === carrier.overview) state else carrier.rebuild(transformed)
    }

    /**
     * P8-06 batch b (D-343 section 3.7): the slot the host's open event creates. It imports only the
     * DISPLAY fields of the host's one remembered slot (see [reduceOpenReportRegion]'s caller); the
     * shape depends on what that memory is:
     * - an ELIGIBLE payload is the current result and is imported as such (a read-only return or a
     *   plain page rebuild restores the success without a new read);
     * - a write-stale payload is HISTORY: it comes across as labelled old data (`writeStale`), with
     *   no request token, no loading marker and no READY — the same graph's last success stays
     *   visible beside the owed re-read and its failure, never re-seeded as current;
     * - anything else (a failed-over or superseded slot) starts NOT_LOADED.
     * A payload from another ledger is dropped whole, so a page rebuild can never mix two graphs;
     * the host additionally retires the memory on a graph switch or a generation/catalog advance.
     */
    private fun reduceOpenReportRegion(
        previous: P806ReportRegionState?,
        state: P503AppState.OverviewEmpty,
    ): P806ReportRegionState {
        val seeded = previous ?: return P806ReportRegionState()
        val landedLedger = seeded.landed?.ledgerId
        if (landedLedger != null && landedLedger != state.state.ledgerId) return P806ReportRegionState()
        val history = seeded.writeStale && seeded.landed != null
        if (!history && !p806ReportSlotIsEligible(seeded)) return P806ReportRegionState()
        return P806ReportRegionState(
            period = seeded.period,
            kind = seeded.kind,
            customStartText = seeded.customStartText,
            customEndText = seeded.customEndText,
            landed = seeded.landed,
            landedKind = seeded.landedKind,
            landedAsOf = seeded.landedAsOf,
            landedGeneration = seeded.landedGeneration,
            landedCatalogVersion = seeded.landedCatalogVersion,
            writeStale = history,
        )
    }

    /**
     * P8-06 batch b (D-343 section 3.1): selects the report region's own period and marks exactly
     * one read in flight. A token that does not grow is a stale host call and is absorbed; the
     * already-requested period is absorbed too (the same period only re-reads on the initial load, a
     * real change, an explicit retry or the host's post-write re-request) — but its last success and
     * its failure stay visible meanwhile, never re-rendered as the current result. The visible
     * selection follows the requested kind, so a new kind never wears the old kind's dates.
     */
    private fun reduceSelectReportPeriod(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.SelectReportPeriod,
    ): P503AppState {
        val slot = state.reportRegion ?: return state
        if (slot.unwired) return state
        if (event.requestToken <= slot.requestToken) return state
        val alreadyRequested = event.period == slot.period && (slot.loading || slot.landed != null || slot.failure != null)
        if (alreadyRequested) return state
        return state.copy(
            reportRegion =
                slot.copy(
                    period = event.period,
                    kind = event.period.kind,
                    requestToken = event.requestToken,
                    loading = true,
                    failure = null,
                    // Starting any new read retires the previous post-write refresh notice.
                    writeRefreshed = false,
                ),
        )
    }

    /**
     * P8-06 batch b (D-343 section 3.7): the EXPLICIT re-read — the failure face's retry and the
     * host's post-write path. It bypasses the same-period dedup on purpose (a refreshed page keeps
     * the last READY period, and re-reading it must not be mistaken for a duplicate selection), sets
     * [P503UiEvent.RetryReportPeriod.period] when the caller names one, and keeps the last success
     * beside the new read so it stays visible, labelled as old.
     *
     * A duplicate retry of the period already in flight coalesces into that request (同期间重复重试
     * 单飞): a real period change preempts it, and the post-write re-read is accepted because the
     * invalidation's pending marker is not a live request (its token still sits at the fence).
     */
    private fun reduceRetryReportPeriod(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.RetryReportPeriod,
    ): P503AppState {
        val slot = state.reportRegion ?: return state
        if (slot.unwired) return state
        if (event.requestToken <= slot.requestToken) return state
        val period = event.period
        val inFlight = slot.loading && slot.requestToken > slot.fenceToken
        if (inFlight && (period == null || period == slot.period)) return state
        return state.copy(
            reportRegion =
                slot.copy(
                    period = period ?: slot.period,
                    kind = period?.kind ?: slot.kind,
                    requestToken = event.requestToken,
                    loading = true,
                    failure = null,
                    // Starting any new read retires the previous post-write refresh notice.
                    writeRefreshed = false,
                ),
        )
    }

    /**
     * P8-06 batch b (D-343 section 3.1.5): the custom range's two drafts. Editing them is never a
     * read and never rewrites the committed dates; only the explicit commit requests a period.
     */
    private fun reduceUpdateReportCustomRange(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.UpdateReportCustomRange,
    ): P503AppState {
        val slot = state.reportRegion ?: return state
        if (slot.customStartText == event.startText && slot.customEndText == event.endText) return state
        return state.copy(reportRegion = slot.copy(customStartText = event.startText, customEndText = event.endText))
    }

    /**
     * P8-01a i3a (D-308; spec sections 2.2/2.3/2.4/2.5/2.6): the reconciliation event family is
     * state-preserving outside its designed states (the account-flow family's central-guard shape).
     * `SelectReconciliationQueue` has its one effect on AccountFlow (the entry A header action);
     * `OpenReconciliationEvidence` on OverviewEmpty (the entry B import row); the queue family acts
     * only on the queue; the candidate/confirm/audit family only on the detail. Everywhere else —
     * including `Ready` before the overview exists — every family event is absorbed, so a late or
     * stale dispatch can never reach `unhandled` and turn into an ISE (table 6.2a).
     */
    private fun reconciliationEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.SelectReconciliationQueue -> state !is P503AppState.AccountFlow
            is P503UiEvent.OpenReconciliationEvidence -> state !is P503AppState.OverviewEmpty
            P503UiEvent.RequestReconciliationQueueMorePage,
            is P503UiEvent.ReconciliationQueuePageLanded,
            P503UiEvent.ToggleReconciliationCheckedPartition,
            is P503UiEvent.OpenReconciliationLeg,
            -> state !is P503AppState.ReconciliationQueue
            is P503UiEvent.SelectReconciliationBindTarget,
            is P503UiEvent.SelectReconciliationBindEvidence,
            is P503UiEvent.SelectReconciliationCandidate,
            P503UiEvent.RequestBindReconciliationEvidence,
            is P503UiEvent.ReconciliationBindLanded,
            P503UiEvent.RequestConfirmReconciliationLink,
            is P503UiEvent.ReconciliationConfirmLanded,
            -> state !is P503AppState.ReconciliationDetail
            else -> false
        }

    /**
     * P8-00 b3 (V-5 返回保滚动位, the consume leg): the scroll-restore consume is
     * state-preserving everywhere except the four surfaces that own a restore slot — the overview
     * ([P503AppState.OverviewEmpty.originListScroll]), the account flow (P8-01a i3a F6: the position
     * sampled when its reconciliation queue opened), the reconciliation queue
     * ([P503AppState.ReconciliationQueue.listScroll]) and the P8-02 i2a search surface
     * ([P503AppState.Search.listScroll]; P8-06 typed returnTo 批 2 fills it when a result row
     * opens the detail, and this consume clears it once after the return) — plus the P8-06 batch 3
     * report drilldown ([P503AppState.ReportDrilldown.listScroll], the detail round trip's own
     * restore slot) — where its ONE effect
     * is clearing the slot after the screen applied it (the
     * same event, the same mechanism, one slot per surface). Every other surface is absorbed
     * whole, so the value can never pollute a surface it does not belong to and a late dispatch
     * can never reach `unhandled`.
     */
    private fun listScrollRestoredEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        event is P503UiEvent.ListScrollRestored &&
            state !is P503AppState.OverviewEmpty &&
            state !is P503AppState.AccountFlow &&
            state !is P503AppState.ReconciliationQueue &&
            state !is P503AppState.Search &&
            state !is P503AppState.ReportDrilldown &&
            state !is P503AppState.Calendar

    /**
     * D-369 B (spec section 7.1): the 账户与分类管理 route family is state-preserving outside the
     * overview — [P503UiEvent.OpenCatalogManagement] and [P503UiEvent.CloseCatalogManagement] have
     * their one effect on [P503AppState.OverviewEmpty] (the `reduceOverviewEmpty` transitions) and
     * are absorbed on every other surface here, so a late dispatch can never reach `unhandled`
     * (the backup-export family's central-guard shape). [P503UiEvent.CatalogCommandUnavailable]
     * rides the same guard: its one designed effect is the overview's error banner.
     */
    private fun catalogManagementEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.OpenCatalogManagement,
            is P503UiEvent.CloseCatalogManagement,
            // A late background-load write-back has its one designed effect on the overview (fill
            // a still-null snapshot); every other surface absorbs it unchanged (no ISE).
            is P503UiEvent.CatalogSnapshotLoaded,
            -> state !is P503AppState.OverviewEmpty && state !is P503AppState.Editing
            is P503UiEvent.CatalogCommandUnavailable ->
                state !is P503AppState.OverviewEmpty && state !is P503AppState.ImportBatchConfirm
            else -> false
        }

    /**
     * D-S2-3 (spec §10.7): the HIG shell-page family is state-preserving outside the overview —
     * [P503UiEvent.OpenShellPage] and [P503UiEvent.CloseShellPage] have their one effect on
     * [P503AppState.OverviewEmpty] (the `reduceOverviewEmpty` transitions) and are absorbed on every
     * other surface here, so a late dispatch can never reach `unhandled` (the catalog-management
     * family's central-guard shape).
     */
    private fun shellPageEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        (event is P503UiEvent.OpenShellPage || event is P503UiEvent.CloseShellPage) &&
            state !is P503AppState.OverviewEmpty

    /**
     * D-S2-4 (spec §3.6): the appearance settings are not state-machine transitions. Their truth is the
     * `AppearancePreferences` port, so every one of them is absorbed in every state and this predicate is
     * the one place that decides it (see [reduce]'s note). Keeping them out of every state's own absorb
     * list is what stops the same events from being listed dozens of times and drifting apart.
     * 2026-12-11 界面修订（计划 D14）：玻璃档位不再是设置项。
     */
    private fun isAppearanceSettingsEvent(event: P503UiEvent): Boolean =
        event is P503UiEvent.SelectAppearanceMode ||
            event === P503UiEvent.ToggleAmountMask

    /**
     * D-372 batch 2c: the route-append event family's central guard. A late result may arrive on
     * any page after the user navigated away; only the overview (list merge) and the candidate
     * detail (same-candidate or A-while-B merge) have a designed effect. Every other surface
     * absorbs the event instead of reaching `unhandled` (the catalog-management family's shape).
     */
    private fun importRouteEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.ImportRouteResult ->
                state !is P503AppState.OverviewEmpty && state !is P503AppState.ImportCandidateDetail
            is P503UiEvent.SubmitImportRoute,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            -> state !is P503AppState.ImportCandidateDetail
            else -> false
        }

    /**
     * D-372 batch 5: the import-session management family's central guard. Its twelve
     * events have a designed effect on the IMPORT overview only (the panel round, the opened
     * session's counts, and the scope switch that starts a session-scoped page read). Every other
     * surface absorbs them instead of reaching `unhandled`, which is what keeps a late page — or a
     * page landing after the user left the import list for a detail, a confirm page or a restore —
     * from turning into an ISE.
     */
    private fun importSessionEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            P503UiEvent.OpenImportSessionManagement,
            P503UiEvent.CloseImportSessionManagement,
            P503UiEvent.RefreshImportSessions,
            is P503UiEvent.ImportSessionsLanded,
            is P503UiEvent.OpenImportSession,
            P503UiEvent.ReturnToAllImportSessions,
            is P503UiEvent.ImportSessionDetailLanded,
            is P503UiEvent.RequestImportSessionUndoPreview,
            is P503UiEvent.ImportSessionUndoPreviewLanded,
            is P503UiEvent.AuthorizeImportSessionUndo,
            P503UiEvent.RecheckImportSessionUndo,
            is P503UiEvent.ImportSessionUndoCommitted,
            -> state !is P503AppState.OverviewEmpty
            else -> false
        }

    /**
     * D-376 batch 2: the preview prefill's central guard. Its one designed effect is the IMPORT
     * overview's draft map; every other surface (including the batch snapshot, which reads only its
     * frozen draft) absorbs it instead of reaching `unhandled`.
     */
    private fun importPreviewPrefillEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.ApplyImportPreviewPrefill ->
                !(state is P503AppState.OverviewEmpty && state.importReview != null)
            else -> false
        }

    /**
     * D-376 batch 3A: the HIG three-step family's central guard. The steps live inside
     * [P503AppState.OverviewEmpty]; every other surface absorbs the family here (the
     * importPreviewPrefill shape), so no new event can reach `unhandled`.
     */
    private fun higImportEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean {
        if (state is P503AppState.OverviewEmpty) return false
        // A1: the confirm page edits the carried overview's session drafts in place.
        if (state is P503AppState.ImportBatchConfirm && higImportBatchConfirmEvent(event)) return false
        // A1: the candidate detail may be open while the full-load coroutine runs; its progress and
        // final landing still update the carried overview's importReview so the loading flag clears.
        if (state is P503AppState.ImportCandidateDetail &&
            (event is P503UiEvent.HigImportAllProgress || event is P503UiEvent.HigImportAllPagesLanded)
        ) {
            return false
        }
        return when (event) {
            is P503UiEvent.ToggleImportOnlyExpenseAndIncome,
            is P503UiEvent.HigBeginImportSession,
            is P503UiEvent.SetHigImportStage,
            is P503UiEvent.HigAccountLinksLoaded,
            is P503UiEvent.HigLinkAccountKeyToLocal,
            is P503UiEvent.HigPrepareAccountCreateForLink,
            P503UiEvent.HigProceedFromAccountLinks,
            is P503UiEvent.HigInlineUpdateCategory,
            is P503UiEvent.HigInlineUpdateFundingAccount,
            is P503UiEvent.HigBulkUpdateFundingAccount,
            is P503UiEvent.HigInlineUpdateImportAccount,
            is P503UiEvent.HigBulkUpdateImportAccount,
            is P503UiEvent.HigBulkUpdateCategory,
            is P503UiEvent.HigSelectAllImportCandidates,
            P503UiEvent.HigRequestImportAll,
            is P503UiEvent.HigImportAllProgress,
            is P503UiEvent.HigImportAllPagesLanded,
            is P503UiEvent.HigPrepareAccountCreateForImport,
            is P503UiEvent.HigImportAccountCreated,
            is P503UiEvent.HigViewImportedMonthFromCompletion,
            P503UiEvent.DismissHigImportCompletion,
            is P503UiEvent.ImportLatestMonthLanded,
            -> true
            else -> false
        }
    }

    private fun higImportDraftEditEvent(event: P503UiEvent): Boolean =
        event is P503UiEvent.HigInlineUpdateCategory ||
            event is P503UiEvent.HigInlineUpdateFundingAccount ||
            event is P503UiEvent.HigBulkUpdateFundingAccount ||
            event is P503UiEvent.HigInlineUpdateImportAccount ||
            event is P503UiEvent.HigBulkUpdateImportAccount ||
            event is P503UiEvent.HigBulkUpdateCategory

    private fun higImportBatchConfirmEvent(event: P503UiEvent): Boolean =
        higImportDraftEditEvent(event) ||
            event is P503UiEvent.HigPrepareAccountCreateForImport ||
            event is P503UiEvent.HigImportAccountCreated

    /**
     * D-372 batch 5: the 整组「仍然导入」 family's central guard. Only the IMPORT overview
     * carries the group card, so every other surface absorbs the intent instead of reaching
     * `unhandled`.
     */
    private fun importGroupKeepImportEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean =
        when (event) {
            is P503UiEvent.RequestImportGroupKeepImport -> state !is P503AppState.OverviewEmpty
            else -> false
        }

    /** The bulk confirm-page exclusion acts only on [P503AppState.ImportBatchConfirm]. */
    private fun importBatchExcludeEventAbsorbed(
        state: P503AppState,
        event: P503UiEvent,
    ): Boolean = event is P503UiEvent.ExcludeImportBatchItems && state !is P503AppState.ImportBatchConfirm

    /**
     * P7-09 09.0 (spec sections 2/3; D-225 Q19): the inbound-navigation family's ONE transition
     * point. Returns the reduced state when [event] belongs to this family, `null` when it does
     * not (the caller then dispatches to the ordinary per-state reducer).
     *
     * The family is state-preserving in every state outside its designed effect, so a late/stale
     * dispatch can never reach `unhandled` (the "new events never ISE" discipline). The routing
     * DECISION is the host's ([decideExternalNavigation]); the reducer only applies the landed
     * decision to the single pending slot, so no unbounded queue and no silent drop exists here:
     * every [ExternalNavigationDecision.Held]/[DeferredUntilReady] writes a visible Busy slot, a
     * [ExternalNavigationDecision.RetainOrReplace] keeps the ORIGINAL request and carries the
     * incoming one as `displaced` until the user explicitly decides, and a
     * [ExternalNavigationDecision.Routed] performs the Idle navigation without any formal-ledger
     * write.
     *
     * The slot field is carried by the seven routing-table surfaces ([Ready], [OverviewEmpty],
     * [Editing], [AwaitingConfirmation], [Submitting], [UnknownCommit], [ImportBatchSubmitting]); a
     * decision landing on any other surface is absorbed here (that surface owns its own event family
     * and never routes an inbound request in this slice).
     */
    private fun externalNavigationTransition(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState? =
        when (event) {
            is P503UiEvent.ExternalNavigationRequested -> state
            is P503UiEvent.ExternalNavigationDecisionLanded -> applyExternalNavigationDecision(state, event.decision)
            P503UiEvent.ExternalNavigationRetained -> withPendingExternalNavigation(state) { retainPendingExternalNavigation(it) }
            P503UiEvent.ExternalNavigationReplaced -> withPendingExternalNavigation(state) { replacePendingExternalNavigation(it) }
            P503UiEvent.ExternalNavigationKeptCurrent -> withPendingExternalNavigation(state) { null }
            P503UiEvent.ExternalNavigationDiscarded -> discardCurrentFlowAndRoute(state)
            // P2-2 fix: the visible T4 Busy lands on EVERY slot surface (not only OverviewEmpty), so
            // a refused second pick is visible wherever the user is (Editing/Submitting/... /Ready).
            P503UiEvent.ImportIntakeBusyLanded -> withExternalNavigationBusy(state, ExternalNavigationBusy(ExternalNavigationHoldReason.IMPORT_INTAKE_IN_FLIGHT))
            P503UiEvent.DismissExternalNavigationBusy -> withExternalNavigationBusy(state, null)
            // P7-09 09.A share-import closed loop (spec sections 2.3/4): the held share is consumed
            // by the format selection (the pipeline owns the result) or its source could not be
            // imported (typed re-share for an unreadable source, its own too-large prompt for a
            // readable-but-oversize one). ALL of them clear the awaiting-format share's slot; the
            // two source-failure branches also land their visible prompt. Neither touches an
            // unrelated held request (no cross-request clear).
            P503UiEvent.ShareImportConsumed -> clearShareImportPendingSlot(state)
            P503UiEvent.ShareImportReShareLanded ->
                withExternalNavigationBusy(clearShareImportPendingSlot(state), ExternalNavigationBusy(ExternalNavigationHoldReason.IMPORT_SOURCE_UNAVAILABLE))
            // P709-A02 error mapping: the share-path read refused a READABLE source for exceeding the
            // frozen 16 MiB bound. Same slot clear and the same zero formal effect, but its OWN prompt
            // — the grant is intact, so the re-share copy would misstate the cause.
            P503UiEvent.ShareImportTooLargeLanded ->
                withExternalNavigationBusy(clearShareImportPendingSlot(state), ExternalNavigationBusy(ExternalNavigationHoldReason.IMPORT_SOURCE_TOO_LARGE))
            else -> null
        }

    /**
     * P7-09 09.A (spec sections 2.3/4; invariants 3/5): clears the single pending slot ONLY when it
     * holds a share import still awaiting its format choice (the consumed/abandoned request). Any
     * other held request — and every surface with no slot — is returned UNCHANGED (same instance),
     * so a share event can never silently discard an unrelated pending navigation.
     */
    private fun clearShareImportPendingSlot(state: P503AppState): P503AppState =
        if (state.pendingExternalNavigationSlot().awaitsShareImportFormat()) {
            withPendingExternalNavigation(state) { null }
        } else {
            state
        }

    /** Sets (or clears) the visible T4 Busy on every slot surface; a non-slot surface is unchanged. */
    private fun withExternalNavigationBusy(
        state: P503AppState,
        busy: ExternalNavigationBusy?,
    ): P503AppState =
        when (state) {
            is P503AppState.Ready -> state.copy(externalNavigationBusy = busy)
            is P503AppState.OverviewEmpty -> state.copy(externalNavigationBusy = busy)
            is P503AppState.Editing -> state.copy(externalNavigationBusy = busy)
            is P503AppState.AwaitingConfirmation -> state.copy(externalNavigationBusy = busy)
            is P503AppState.Submitting -> state.copy(externalNavigationBusy = busy)
            is P503AppState.UnknownCommit -> state.copy(externalNavigationBusy = busy)
            is P503AppState.ImportBatchSubmitting -> state.copy(externalNavigationBusy = busy)
            else -> state
        }

    /** Applies one host routing decision to the single pending slot (see [externalNavigationTransition]). */
    private fun applyExternalNavigationDecision(
        state: P503AppState,
        decision: ExternalNavigationDecision,
    ): P503AppState =
        when (decision) {
            is ExternalNavigationDecision.Held -> setPendingExternalNavigation(state, decision.pending)
            is ExternalNavigationDecision.DeferredUntilReady ->
                setPendingExternalNavigation(state, PendingExternalNavigation(decision.request, ExternalNavigationHoldReason.STARTUP_NOT_READY))
            is ExternalNavigationDecision.RetainOrReplace ->
                setPendingExternalNavigation(
                    state,
                    PendingExternalNavigation(
                        request = decision.existing.request,
                        holdReason = decision.existing.holdReason,
                        awaitingUserDecision = true,
                        displaced = decision.incoming,
                    ),
                )
            is ExternalNavigationDecision.Routed -> routeExternalNavigation(state, decision.request)
        }

    /**
     * The Idle navigation (spec section 3 Idle row): route into the existing editor/看账 surface
     * with ZERO formal-ledger write. Only the overview can route; the slot clears as the request
     * is consumed. An unroutable request is held rather than dropped.
     */
    private fun routeExternalNavigation(
        state: P503AppState,
        request: ExternalNavigationRequest,
    ): P503AppState {
        val overview = state as? P503AppState.OverviewEmpty ?: return state
        return when (request) {
            is ExternalNavigationRequest.OpenNewEntry -> {
                val draft =
                    when (request.type) {
                        EntryType.EXPENSE -> ExpenseDraft(paymentAccountId = null, categoryId = null, amountText = "", occurredAt = null)
                        EntryType.INCOME -> IncomeDraft(receivingAccountId = null, categoryId = null, amountText = "", occurredAt = null)
                        else -> return overview.copy(pendingExternalNavigation = PendingExternalNavigation(request, ExternalNavigationHoldReason.UNROUTABLE_TARGET))
                    }
                P503AppState.Editing(
                    draft = draft,
                    requestId = null,
                    overview = overview.state,
                    originTab = overview.selectedTab,
                    pinnedTargets = overview.pinnedTargets,
                    selectedMonth = overview.selectedMonth,
                    selectableMonths = overview.selectableMonths,
                    monthlyActivity = overview.monthlyActivity,
                )
            }
            // 回到应用当前月份/看账: the overview already renders the shared month cursor
            // (`null` = 本月, R-Q06-2), so the route is the preserved overview with the slot cleared
            // and zero ledger work.
            ExternalNavigationRequest.OpenCurrentMonth -> overview.copy(pendingExternalNavigation = null)
            // A share import is never routed directly (spec section 2.3: it needs the capability
            // matrix's format slot first); the decision helper already holds it, so reaching here
            // keeps it held rather than dropping it.
            is ExternalNavigationRequest.OpenImport ->
                overview.copy(pendingExternalNavigation = PendingExternalNavigation(request, ExternalNavigationHoldReason.IMPORT_FORMAT_REQUIRED))
            // P8-00 shell (D-301; spec section 1.1): the launcher shortcut's 导入 leg opens the
            // EXISTING import surface. This is the [P503UiEvent.OpenImportSurface] route (the same
            // state-internal surface the drawer's 导入账单 entry opens) with the slot consumed and
            // ZERO formal-ledger write: no new import flow is started and no file is carried. The
            // IMPORT projection itself is loaded by the host's state-driven effect, not from here
            // (a pure reducer never reads).
            ExternalNavigationRequest.OpenImportTab -> overview.copy(importSurface = true, pendingExternalNavigation = null)
        }
    }

    /**
     * The explicit 放弃后切换 branch (spec section 3 Editing row). Only the overview and the
     * editor may discard a flow: the overview routes the held request directly; the editor drops
     * its draft and routes the held request against the editor's preserved overview. A
     * confirmation, submitting or batch surface ABSORBS this and keeps the request held — a
     * navigation decision never silently abandons a pending confirmation or an in-flight commit.
     */
    private fun discardCurrentFlowAndRoute(state: P503AppState): P503AppState =
        when (state) {
            is P503AppState.OverviewEmpty -> state.pendingExternalNavigation?.let { routeExternalNavigation(state, it.request) } ?: state
            is P503AppState.Editing -> {
                val pending = state.pendingExternalNavigation ?: return state
                val overview = state.overview ?: return state
                routeExternalNavigation(
                    P503AppState.OverviewEmpty(
                        state = overview,
                        selectedTab = state.originTab,
                        pinnedTargets = state.pinnedTargets,
                        selectedMonth = state.selectedMonth,
                        selectableMonths = state.selectableMonths,
                        monthlyActivity = state.monthlyActivity,
                    ),
                    pending.request,
                )
            }
            else -> state
        }

    /**
     * The slot-carrying surfaces' single write point. Returns [state] unchanged when the surface
     * carries no slot (an absorbed decision) so a landing on a non-routing surface can never
     * create a hidden queue.
     */
    private fun withPendingExternalNavigation(
        state: P503AppState,
        transform: (PendingExternalNavigation) -> PendingExternalNavigation?,
    ): P503AppState =
        when (state) {
            is P503AppState.Ready -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            is P503AppState.OverviewEmpty -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            is P503AppState.Editing -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            is P503AppState.AwaitingConfirmation -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            is P503AppState.Submitting -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            is P503AppState.UnknownCommit -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            is P503AppState.ImportBatchSubmitting -> state.copy(pendingExternalNavigation = transform(state.pendingExternalNavigation ?: return state))
            else -> state
        }

    /**
     * The slot-carrying surfaces' ABSOLUTE write point (used by the host's landed decisions, where
     * the incoming slot value is authoritative regardless of the current one). A non-routing
     * surface is left unchanged, so a decision landing there can never create a hidden queue.
     */
    private fun setPendingExternalNavigation(
        state: P503AppState,
        pending: PendingExternalNavigation,
    ): P503AppState =
        when (state) {
            is P503AppState.Ready -> state.copy(pendingExternalNavigation = pending)
            is P503AppState.OverviewEmpty -> state.copy(pendingExternalNavigation = pending)
            is P503AppState.Editing -> state.copy(pendingExternalNavigation = pending)
            is P503AppState.AwaitingConfirmation -> state.copy(pendingExternalNavigation = pending)
            is P503AppState.Submitting -> state.copy(pendingExternalNavigation = pending)
            is P503AppState.UnknownCommit -> state.copy(pendingExternalNavigation = pending)
            is P503AppState.ImportBatchSubmitting -> state.copy(pendingExternalNavigation = pending)
            else -> state
        }

    /**
     * P8-02 i2a (D7-1..D7-7; spec sections 2.1/2.4/2.5): the search result surface's transitions.
     *
     * A CONDITION CHANGE IS A GENERATION CHANGE: the window, the custom window's two texts, the
     * tags and the merchant all reset the landed pages and clear the in-flight marker
     * ([resetSearchPages]), so the rows of the old condition never render under the new one and a
     * read still in flight is superseded. The custom texts belong here because the condition is
     * assembled from the drafts at dispatch time (R2): keeping a landed cursor across a text edit
     * would send the old cursor with the new window. The request token carries the same claim for
     * the reads that DO land: a landing applies only while its token is the surface's current one
     * AND a read is still marked in flight, so a superseded, duplicated or post-reset landing is
     * dropped whole. [P503AppState.Search.readIssued] records whether a read was ever dispatched
     * for the current condition, so the body face can tell "unread after an edit" from "read
     * succeeded with zero rows" (R1). The keyword draft is a draft; only
     * [P503UiEvent.SubmitSearch] commits it, and a submit whose window does not resolve is refused
     * whole (R3) — the same decision the screen's submit gate and the host's early return make —
     * never a stranded 正在搜索… with no read. A typed failure lands as the explicit failure (V-7),
     * never as an empty page, and the rows already loaded stay visible beside it. A re-tap of the
     * already-selected window/tag-match/merchant is a no-op: the screen dispatches those events on
     * every tap, so an unchanged condition must never wipe the landed page. Back restores the
     * exact preserved overview.
     *
     * P8-06 typed returnTo 批 2 (D-360 Q1/D-361): `SelectTransaction` opens the result row's
     * read-only detail carrying this whole surface as the typed
     * [TransactionDetailReturnTo.Search] return target (the account-flow entry's carried shape):
     * an in-flight page read's marker is dropped first (the returned footer must never stay
     * loading), the sampled scroll rides [P503AppState.Search.listScroll], and the carried
     * instance keeps its condition, loaded pages, totalCount and cursor — so close returns the
     * same surface and issues no read (回程不补读). A surface with nothing in flight and no sample
     * is carried by reference (no churn).
     */
    private fun reduceSearch(
        state: P503AppState.Search,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // Back = close semantics: the exact preserved overview (tab/month/payload, C03).
            P503UiEvent.Back -> state.overview
            // The surface's own restore slot is consumed exactly once (the originListScroll shape).
            P503UiEvent.ListScrollRestored -> if (state.listScroll == null) state else state.copy(listScroll = null)
            // P8-06 typed returnTo 批 2 (D-360 Q1/D-361): the result row's read-only detail entry.
            // The carried shape is the account-flow entry's (D-361 batch 2): drop an in-flight page
            // read's marker so the returned footer is not permanently loading (the token stays —
            // it is the host's monotonic sequence), let the sampled position ride this surface's
            // own restore slot, and carry the WHOLE surface inside the typed returnTo. The scroll
            // rides the event's existing field (no new scroll field) and is consumed once by
            // ListScrollRestored after the return. Nothing in flight and no sample ⇒ carried by
            // reference (no churn).
            is P503UiEvent.SelectTransaction -> {
                val carried = if (state.pageLoading) state.copy(pageLoading = false) else state
                val carriedSearch = if (event.homeFlowScroll == null) carried else carried.copy(listScroll = event.homeFlowScroll)
                P503AppState.TransactionDetail(
                    overview = carriedSearch.overview,
                    // originTab 填法：该字段在详情路径无任何消费者（reducer 不读、详情屏不接收），
                    // 这里只做既有构造形的合规填充 — 语义为零，返回目的地由 returnTo 独自承载
                    // (见 P503AppState.TransactionDetail.returnTo 的 KDoc；勿读出含义).
                    originTab = carriedSearch.overview.selectedTab,
                    transactionId = event.transactionId,
                    detail = event.result,
                    returnTo = TransactionDetailReturnTo.Search(carriedSearch),
                )
            }
            is P503UiEvent.UpdateSearchKeyword -> state.copy(keywordDraft = event.text)
            is P503UiEvent.SelectSearchWindow ->
                if (state.window == event.choice) state else state.resetSearchPages().copy(window = event.choice)
            // R2: the condition is assembled from these drafts, so editing them is a generation
            // change like the window itself.
            is P503UiEvent.UpdateSearchCustomStart -> state.resetSearchPages().copy(customStartText = event.text)
            is P503UiEvent.UpdateSearchCustomEnd -> state.resetSearchPages().copy(customEndText = event.text)
            is P503UiEvent.ToggleSearchTag -> {
                val next = state.tagIds.toMutableSet()
                if (!next.add(event.tagId)) next.remove(event.tagId)
                state.resetSearchPages().copy(tagIds = next.toSet())
            }
            is P503UiEvent.SetSearchTagMatch ->
                if (state.tagMatch == event.mode) state else state.resetSearchPages().copy(tagMatch = event.mode)
            is P503UiEvent.SelectSearchMerchant ->
                if (state.merchantId == event.merchantId) state else state.resetSearchPages().copy(merchantId = event.merchantId)
            P503UiEvent.SubmitSearch ->
                // R3: an unresolvable window is refused whole (same decision as the screen's submit
                // gate), so the host's early return cannot strand a 正在搜索… marker with no read.
                if (state.toSearchCondition() == null) {
                    state
                } else {
                    // The keyword becomes the committed one; the pages of the previous condition go.
                    state.resetSearchPages().copy(
                        keyword = state.keywordDraft,
                        pageLoading = true,
                        readIssued = true,
                        requestToken = state.requestToken + 1,
                    )
                }
            P503UiEvent.RequestSearchPage ->
                when {
                    // 一次一页: an in-flight read absorbs the duplicate dispatch and the token stays,
                    // so the in-flight read's landing is still appliable.
                    state.pageLoading -> state
                    // The keyset is exhausted and nothing failed: nothing more to request. A FAILED
                    // read holds no cursor for the first page and its retry must re-run.
                    state.nextCursor == null && state.pageFailure == null -> state
                    else ->
                        state.copy(
                            pageLoading = true,
                            pageFailure = null,
                            readIssued = true,
                            requestToken = state.requestToken + 1,
                        )
                }
            is P503UiEvent.SearchPageLanded ->
                if (!state.pageLoading || event.requestToken != state.requestToken) {
                    state
                } else {
                    when (val result = event.result) {
                        is SearchReadResult.Success ->
                            // The port's own keyset order, so appending a page never re-sorts; the
                            // count is the whole condition group's (D7-2: recomputed every page).
                            state.copy(
                                pageLoading = false,
                                pageFailure = null,
                                entries = state.entries + result.page.entries,
                                hasMore = result.page.hasMore,
                                nextCursor = result.page.nextCursor,
                                totalCount = result.page.totalCount,
                            )
                        is SearchReadResult.Failed ->
                            // Fail-closed (D-089 / R-Q06-4): the typed copy, never "没有找到"; the
                            // rows already loaded stay visible beside it (V-7).
                            state.copy(pageLoading = false, pageFailure = result.failureCode)
                    }
                }
            else -> state
        }

    /**
     * Clears the landed pages, the in-flight marker and the read-issued flag: a condition change is
     * a new generation, so the previous condition's rows must not render under the new one, a read
     * still in flight is superseded (its landing is dropped by the in-flight gate above), and the
     * body face shows the guide instead of the empty-result claim (R1). The request token is
     * deliberately KEPT: it is the landing gate, and zeroing it would accept a superseded landing.
     */
    private fun P503AppState.Search.resetSearchPages(): P503AppState.Search =
        copy(
            entries = emptyList(),
            hasMore = false,
            nextCursor = null,
            totalCount = 0L,
            pageFailure = null,
            pageLoading = false,
            readIssued = false,
        )

    private fun reduceBudgetConfig(
        state: P503AppState.BudgetConfig,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // 提交中不重入: field writes and duplicate confirms are absorbed while submitting.
            is P503UiEvent.UpdateBudgetLimitText -> if (state.submitting) state else state.copy(limitText = event.text)
            P503UiEvent.ConfirmBudgetLimit ->
                if (state.submitting) state else state.copy(submitting = true, outcome = null, outcomeUnknown = false)
            P503UiEvent.ConfirmBudgetClose ->
                if (state.submitting) state else state.copy(submitting = true, outcome = null, outcomeUnknown = false)
            // The landing clears the marker and shows the typed outcome; the surface stays
            // until the explicit close (the banner must be readable).
            is P503UiEvent.BudgetConfigResultLanded -> state.copy(submitting = false, outcome = event.result, outcomeUnknown = false)
            // P1/P3 fix round: the commit ran but its outcome is unknown — an explicit banner,
            // never a fabricated rejection; the surface stays re-attemptable.
            P503UiEvent.BudgetCommitUnknownLanded -> state.copy(submitting = false, outcome = null, outcomeUnknown = true)
            // P1-1 fix round: a budget read that completes behind the open config surface is
            // APPLIED to the carried overview (the config commit's re-request lands here), so
            // closing the surface returns the fresh payload instead of the pre-commit one.
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            // Fix round 2 (P2): the monthly cycle landing follows the read-only detail
            // precedent EXACTLY — the same landing hop that consumes the armed monthly
            // re-request can run while this surface is open (the pre-fix unhandled path was a
            // reachable ISE): a success updates the carried overview's monthly fields in
            // place; a typed failure leaves the surface into the READ failure with this
            // overview preserved as the monthlyOverview.
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // The refresh family follows the read-only detail absorb precedent: a completed
            // refresh keeps the surface and its preserved overview AS IT WAS when the surface
            // opened (the same staleness semantics the detail carries) — the fresh current
            // state is NOT rebuilt here; the host mirror refreshes it on the next overview
            // landing.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            // Fix round 2 (exhaustive enumeration): every event whose dispatch site is an
            // ASYNC LANDING HOP (no state-type guard) can arrive while this surface is open.
            // None has a designed effect here — their surfaces are not rendered — so they are
            // absorbed and the surface is kept; the full disposition table lives in the fix
            // round report. The import family is absorbed as a whole (its user intents are
            // unreachable here; its async results have no BudgetConfig effect).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            -> state
            // The bin read's landing hop is async and state-ungated (requestRecycleBin): a
            // fresh projection landing behind the open surface is absorbed (the bin opens
            // fresh on its next open).
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            -> state
            // Defensive absorption: the entry flow and the unknown-commit check cannot be in
            // flight while this surface is open (their states exclude BudgetConfig), but their
            // landing hops are state-ungated, so the family is closed rather than left to ISE.
            // TogglePin's landing hop is likewise state-ungated; its affordance renders only on
            // the ACCOUNTS card (unreachable today), and it joins this absorbed family so the
            // exhaustiveness claim above holds for every member.
            is P503UiEvent.TogglePin,
            is P503UiEvent.SubmissionResult,
            is P503UiEvent.CommitStatusResolved,
            -> state
            // 提交中不得离开: a submitting surface absorbs the close/back (the P7-05 discipline);
            // otherwise the exact preserved overview (with any budget read landed meanwhile)
            // returns.
            P503UiEvent.CloseBudgetConfig, P503UiEvent.Back ->
                if (state.submitting) state else state.overview
            // P7-08 08.B-2: the entry-draft association writes are meaningful only in the editor
            // states; absorbed here so the family's "never ISE in any state" claim holds.
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            -> state
            else -> unhandled(state, event)
        }

    private fun reduceReady(
        state: P503AppState.Ready,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // The authoritative load always lands on the home tab (D-122). P7-02.D E-4: the
            // host seeds the persisted pin set read from the EntryPreferenceStore at startup.
            // P7-09 09.0 (P1-A fix): the entry surface's pending inbound-navigation slot is CARRIED
            // onto the overview, so a cold-start share held while the initial load was in flight is
            // never silently dropped when the surface advances.
            is P503UiEvent.InitialLoadResult ->
                P503AppState.OverviewEmpty(
                    event.currentState,
                    P503Tab.HOME,
                    pinnedTargets = event.pinnedTargets,
                    pendingExternalNavigation = state.pendingExternalNavigation,
                    externalNavigationBusy = state.externalNavigationBusy,
                )
            P503UiEvent.InitialLoadFailed -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ)
            // P7-02: the entry-foundation events never throw an ISE in any state (§6.2a); before
            // the overview exists they are absorbed.
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P7-03.C/D: the read-only ledger-view events are absorbed before the overview exists (§6.2a).
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed before the overview exists (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed before the overview exists
            // (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed before the overview exists
            // (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            else -> unhandled(state, event)
        }

    private fun startNewExpenseEditing(
        state: P503AppState.OverviewEmpty,
        initialOccurredAt: Instant?,
        initialAccountId: AccountId?,
    ): P503AppState.Editing =
        P503AppState.Editing(
            draft =
                ExpenseDraft(
                    paymentAccountId = initialAccountId,
                    categoryId = null,
                    amountText = "",
                    occurredAt = initialOccurredAt,
                ),
            requestId = null,
            overview = state.state,
            originTab = state.selectedTab,
            pinnedTargets = state.pinnedTargets,
            // A-02 FIX-MONTH-2 (D-152): the pre-editor monthly snapshot rides the flow so
            // Back restores the month card and cursor (A02MONTH-001 editor path).
            selectedMonth = state.selectedMonth,
            selectableMonths = state.selectableMonths,
            monthlyActivity = state.monthlyActivity,
        )

    private fun reduceOverviewEmpty(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // Tab switching keeps the same authoritative LedgerCurrentState reference; no
            // data is re-fetched and the selection survives only within the overview. P7-01.D:
            // leaving a management tab drops any open dialog/notice; entering ACCOUNTS replaces
            // the projection with the host-read authoritative snapshot. P8-00 shell (D-301): a
            // bottom-bar tap also LEAVES the state-internal import surface (a drawer-only route,
            // never a tab) — the tap's tab becomes the render target.
            is P503UiEvent.SelectTab ->
                state.copy(
                    selectedTab = event.tab,
                    catalogSnapshot = event.catalogSnapshot ?: state.catalogSnapshot,
                    catalogDialog = CatalogDialog.None,
                    catalogNotice = null,
                    importSurface = false,
                    // D-369 B: a bottom-bar tap also leaves the ACCOUNTS management route, so the
                    // chosen tab is the render target (the import-surface rule).
                    catalogManagementSurface = false,
                    // D-S2-3: and it leaves an open HIG shell page for the same reason — the tap's
                    // tab is the render target.
                    shellPage = null,
                )
            // P8-00 shell (D-301; spec section 1.2): the drawer's 导入账单 entry (and the shortcut's
            // OpenImportTab route) opens the state-internal import surface. The tab cursor is
            // untouched, so the bottom bar keeps showing the origin tab and a later tap returns to
            // it; the projection load stays the host's state-driven effect (zero formal write).
            P503UiEvent.OpenImportSurface ->
                state.copy(
                    importSurface = true,
                    higImportStage = HigImportStage.ENTRY,
                    higImportCompletion = null,
                    higAccountLinks = emptyList(),
                    higAccountLinkLoading = false,
                    higAccountLinkUnlinkedCount = 0,
                    higAccountLinksLoaded = false,
                    higAccountLinkLoadFailed = false,
                    higPendingAccountLinkKey = null,
                    higSessionFormatId = null,
                )
            // D-369 B (spec section 7.1): the ACCOUNTS first screen's 「账户与分类管理」 entry opens
            // the management route. The tab cursor, the month, every payload and the origin scroll
            // position are untouched, and the management surface keeps its own forms/commands — the
            // route is a presentation carrier, not a new command path.
            P503UiEvent.OpenCatalogManagement -> state.copy(catalogManagementSurface = true)
            // D-369 B: the route's 返回 returns to the ACCOUNTS first screen (`Back` below does the
            // same, so the system gesture and the button agree).
            P503UiEvent.CloseCatalogManagement -> state.copy(catalogManagementSurface = false)
            // D-S2-3 (spec §10.7): the two HIG shell pages are presentation carriers. Opening one
            // touches nothing else — the tab cursor, the month, every payload and the origin scroll
            // position survive, so closing returns to the exact shell state that opened it.
            is P503UiEvent.OpenShellPage -> state.copy(shellPage = event.page)
            // D-S2-3: the page's own 返回, the system back and the predictive-back gesture all close
            // the page back to the shell's current tab (`Back` below does the same, so the button and
            // the gesture agree).
            P503UiEvent.CloseShellPage -> state.copy(shellPage = null)
            // P8-04 i1 (D-11): the 「获取导入模板」 entry's request intent. The host launches the
            // SAF save + template write (不切态 — the StartImportFilePick mechanism: the reducer
            // state is unchanged, the coordinator/testable host action owns the effect); the typed
            // outcome rides the port channel, never this event.
            P503UiEvent.RequestImportTemplateDownload -> state
            // R1 (spec 6.2/7.3): the host re-queries the authoritative read model after a
            // successful catalog command and after an explicit management refresh, so this
            // transition replaces the overview's read state while staying on the current tab
            // (the catalog notice/dialog are management-only fields and are left untouched).
            // P7-02 G-C: an ordinary overview refresh keeps the existing retainedIntent; only
            // the successful-result refresh (reduceTransientResult) overrides it.
            // A-02 FIX-PIN-4: the pin set follows the host mirror only when the refresh carries
            // one; a payload without it leaves the rendered set untouched.
            is P503UiEvent.RefreshResult ->
                state.copy(
                    state = event.currentState,
                    pinnedTargets = event.pinnedTargets ?: state.pinnedTargets,
                )
            is P503UiEvent.RefreshFailed ->
                P503AppState.InfrastructureFailure(
                    InfrastructureFailureContext.READ,
                    readFailure = if (event.inconsistentState) ReadFailureKind.INCONSISTENT else ReadFailureKind.UNAVAILABLE,
                )
            P503UiEvent.StartNewExpense ->
                startNewExpenseEditing(state, initialOccurredAt = null, initialAccountId = null)
            is P503UiEvent.StartNewExpensePrefill ->
                startNewExpenseEditing(state, event.initialOccurredAt, event.initialAccountId)
            // P7-02.D E-2: only a determinate-success retained intent can start a new editor.
            // The new editor clears the amount, the note and the old confirmation, takes
            // occurredAt from the current clock instant, and leaves the requestId null so the
            // host allocates a fresh one on the next Continue. P7-02.D: the intent is
            // revalidated against the current authoritative catalog (event.revalidation) —
            // objects the catalog no longer offers are not carried over, their fields are
            // cleared. A null payload (legacy call sites) keeps the frozen pre-D carry-over.
            is P503UiEvent.SaveAndRecordAgain ->
                state.retainedIntent?.let { intent ->
                    P503AppState.Editing(
                        draft = retainedIntentDraft(intent, event.revalidation),
                        requestId = null,
                        overview = state.state,
                        originTab = intent.originTab,
                        pinnedTargets = state.pinnedTargets,
                        // A-02 FIX-MONTH-2 (D-152): see the StartNewExpense carry.
                        selectedMonth = state.selectedMonth,
                        selectableMonths = state.selectableMonths,
                        monthlyActivity = state.monthlyActivity,
                    )
                } ?: state
            // P7-02.D E-4: a pin toggle is a pure ordering-preference membership change on the
            // overview; zero accounting effect, and inactive objects stay inactive. The host
            // persists the toggle through the EntryPreferenceStore and dispatches its authoritative
            // result, so the reducer sets the desired membership instead of flipping its own copy
            // (a diverged copy must never invert the persisted state, A02PIN-002). A-02 FIX-PIN-3:
            // the host also re-derives the management projection from the updated pin set; a
            // payload-less event keeps the current projection and the notice/dialog.
            is P503UiEvent.TogglePin ->
                state.copy(
                    pinnedTargets = if (event.pinned) state.pinnedTargets + event.target else state.pinnedTargets - event.target,
                    catalogSnapshot = event.catalogSnapshot ?: state.catalogSnapshot,
                )
            // ---- P7-01.D catalog management transitions (pure; no IO) ----
            is P503UiEvent.CatalogCommandCompleted ->
                state.copy(
                    catalogSnapshot = event.snapshot,
                    catalogDialog = CatalogDialog.None,
                    catalogNotice = catalogNoticeFor(event.result),
                )
            is P503UiEvent.CatalogSnapshotRefreshed ->
                state.copy(catalogSnapshot = event.snapshot, catalogNotice = null)
            // The background load's late write-back fills only the still-null snapshot. An existing
            // projection wins (the explicit refresh/command paths own it), and the notice, dialog,
            // tab and route are deliberately untouched.
            is P503UiEvent.CatalogSnapshotLoaded ->
                if (state.catalogSnapshot == null) state.copy(catalogSnapshot = event.snapshot) else state
            is P503UiEvent.OpenAccountCreateDialog ->
                state.copy(catalogDialog = CatalogDialog.CreateAccount(kind = AccountKind.ASSET), catalogNotice = null)
            is P503UiEvent.OpenAccountRenameDialog ->
                state.copy(catalogDialog = CatalogDialog.RenameAccount(event.accountId, event.currentName), catalogNotice = null)
            is P503UiEvent.OpenCategoryGroupDialog ->
                state.copy(catalogDialog = CatalogDialog.CreateCategoryGroup(kind = event.kind), catalogNotice = null)
            is P503UiEvent.OpenCategoryAppendChildDialog ->
                state.copy(catalogDialog = CatalogDialog.AppendCategoryChild(event.parentId), catalogNotice = null)
            is P503UiEvent.OpenCategoryRenameDialog ->
                state.copy(catalogDialog = CatalogDialog.RenameCategory(event.categoryId, event.currentName), catalogNotice = null)
            is P503UiEvent.OpenCategoryDeleteDialog ->
                state.copy(catalogDialog = CatalogDialog.ConfirmCategoryDelete(event.categoryId), catalogNotice = null)
            is P503UiEvent.UpdateCatalogFormText ->
                state.copy(catalogDialog = state.catalogDialog.withPrimaryText(event.text))
            is P503UiEvent.UpdateCatalogFormSecondaryText ->
                state.copy(catalogDialog = state.catalogDialog.withSecondaryText(event.text))
            is P503UiEvent.UpdateCatalogFormKind ->
                // A1: 从导入槽位新建账户时类型已锁定，忽略任何切换尝试。
                if ((state.catalogDialog as? CatalogDialog.CreateAccount)?.lockKind == true) {
                    state
                } else {
                    state.copy(catalogDialog = state.catalogDialog.withAccountKind(event.kind))
                }
            P503UiEvent.DismissCatalogDialog ->
                state.copy(
                    catalogDialog = CatalogDialog.None,
                    higPendingAccountCreateSlot = null,
                    higPendingAccountCreateCandidateIds = emptySet(),
                )
            P503UiEvent.DismissCatalogNotice ->
                state.copy(catalogNotice = null)
            // The command could not run because no catalog version is available yet (or the
            // command/snapshot surface is unavailable). Close the form like a completed command
            // and show the reason on the page — a dialog left open would hide the banner.
            is P503UiEvent.CatalogCommandUnavailable ->
                state.copy(
                    catalogDialog = CatalogDialog.None,
                    catalogNotice = CatalogNotice(event.message, error = true),
                )
            // ---- P7-08 08.C tag/merchant catalog management (R-222-11; open item 11) ----
            P503UiEvent.OpenTagCreateDialog ->
                state.copy(catalogDialog = CatalogDialog.CreateTagItem(), catalogNotice = null)
            P503UiEvent.OpenMerchantCreateDialog ->
                state.copy(catalogDialog = CatalogDialog.CreateMerchantItem(), catalogNotice = null)
            is P503UiEvent.OpenTagRenameDialog ->
                state.copy(catalogDialog = CatalogDialog.RenameTagItem(event.itemId, event.currentName), catalogNotice = null)
            is P503UiEvent.OpenMerchantRenameDialog ->
                state.copy(catalogDialog = CatalogDialog.RenameMerchantItem(event.itemId, event.currentName), catalogNotice = null)
            is P503UiEvent.OpenTagDeleteDialog ->
                state.copy(catalogDialog = CatalogDialog.ConfirmTagItemDelete(event.itemId), catalogNotice = null)
            is P503UiEvent.OpenMerchantDeleteDialog ->
                state.copy(catalogDialog = CatalogDialog.ConfirmMerchantItemDelete(event.itemId), catalogNotice = null)
            is P503UiEvent.TagMerchantCommandLanded ->
                // The dialog closes and the typed outcome becomes the banner (the catalog
                // command family's shape); the host's refresh follows for a determinate success.
                state.copy(
                    catalogDialog = CatalogDialog.None,
                    catalogNotice = tagMerchantNoticeFor(event.result),
                )
            // Active-toggle intents are executed by the host (command + refresh), which then
            // dispatches CatalogCommandCompleted; the pure reducer performs no IO, so the intent
            // leaves the state untouched until that result arrives. "整组启用" (C-8) is its own
            // command, so it joins the absorbed intents rather than reusing SetCategoryActive.
            // P7-08 08.C: the tag/merchant toggles join the same absorbed family (host-handled).
            is P503UiEvent.ManageAccountActive,
            is P503UiEvent.ManageCategoryActive,
            is P503UiEvent.EnableCategoryGroup,
            is P503UiEvent.ManageTagActive,
            is P503UiEvent.ManageMerchantActive,
            -> state
            // ---- P7-03.C/D ledger-view read-only transitions (table 6.2a) ----
            is P503UiEvent.SelectTransaction ->
                // Effect (the UI affords it only on HOME rows): enter the read-only detail with
                // the exact overview preserved as the back-target payload (C03). P8-00 b3 (V-5):
                // a sampled HOME scroll position rides the overview, restored on close — and the
                // overview instance is kept REFERENCE-IDENTICAL when nothing was sampled (the
                // pre-b3 path; every existing same-instance assertion stays true).
                P503AppState.TransactionDetail(
                    overview =
                        if (event.homeFlowScroll == null) {
                            state
                        } else {
                            state.copy(originListScroll = event.homeFlowScroll)
                        },
                    originTab = state.selectedTab,
                    transactionId = event.transactionId,
                    detail = event.result,
                )
            P503UiEvent.CloseTransactionDetail -> state
            // P703SPEC-10: within the frozen SelectMonth domain the cursor moves and the host
            // re-requests (trigger (b)); out-of-domain months and empty domains (empty ledger)
            // are absorbed with zero state change.
            is P503UiEvent.SelectMonth ->
                if (event.month in state.selectableMonths) state.copy(selectedMonth = event.month) else state
            // Trend/month-card linkage: the shared cursor moves from the selected month or 本月
            // (R-Q06-2); without a usable base the shift is absorbed.
            is P503UiEvent.AnalysisMonthShift ->
                analysisMonthShiftTarget(state, event.offset)?.let { state.copy(selectedMonth = it) } ?: state
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            monthlyActivity = result.activity,
                            selectableMonths = event.selectableMonths,
                            monthlyReloadRequired = false,
                        )
                    // 失败 → READ failure while preserving the last successful overview
                    // (spec 4.3/C04: 上一成功载荷保留 + 显式失败条); the retry stays the existing
                    // RetryRefresh branch (spec 6.3) and recovery is a re-dispatched SelectMonth
                    // (residual boundary (a)). A shortfall in any part of the cycle (month
                    // payload, SelectMonth domain, trend) arrives here as the same typed failure
                    // (F3, R-Q06-4): a disabled selector or a bare 暂无趋势数据 must not stand in
                    // for an explicit failure.
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state)
                }
            // ---- P7-04.C import review transitions (D-146; spec table 6.2a) ----
            // Request-intent events: the effect is the host action (launching the platform picker /
            // re-reading the list); the reducer keeps the state (不切态), so the reducer-observable
            // transition equals the absorbed columns — the coordinator tests pin the host action.
            // (OpenImportSurface is NOT an absorb-list member here: its designed effect at the top
            // of this when consumes it first, so a label in this list would be a dead branch.)
            is P503UiEvent.StartImportFilePick,
            P503UiEvent.RefreshImportReview,
            -> state
            // Host-channel pick events: absorbed in every state (the pick itself never switches
            // state; the pipeline result arrives as ImportFileIntakeResult).
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            -> state
            is P503UiEvent.ImportFileIntakeResult -> reduceImportFileIntakeResult(state, event)
            is P503UiEvent.ImportReviewResult -> reduceImportReviewResult(state, event)
            is P503UiEvent.AppendImportReviewPage -> reduceAppendImportReviewPage(state, event)
            // D-376 batch 2: the preview prefill lands on the list's drafts only. A candidate the
            // user explicitly touched is never overwritten (the frozen edit wins).
            is P503UiEvent.ApplyImportPreviewPrefill -> reduceApplyImportPreviewPrefill(state, event)
            // ---- D-376 batch 3A: the HIG three-step transitions (pure) ----
            is P503UiEvent.ToggleImportOnlyExpenseAndIncome -> reduceToggleImportOnlyExpenseAndIncome(state, event.enabled)
            // Review B2: a new intake replaces the previous HIG session scope BEFORE any of its
            // reads land, so the second import in one process is never absorbed as stale scope.
            is P503UiEvent.HigBeginImportSession -> reduceHigBeginImportSession(state, event)
            is P503UiEvent.SetHigImportStage -> reduceSetHigImportStage(state, event.stage)
            is P503UiEvent.HigAccountLinksLoaded -> reduceHigAccountLinksLoaded(state, event)
            is P503UiEvent.HigLinkAccountKeyToLocal -> reduceHigLinkAccountKeyToLocal(state, event)
            is P503UiEvent.HigPrepareAccountCreateForLink ->
                state.copy(
                    catalogDialog = CatalogDialog.CreateAccount(kind = AccountKind.ASSET),
                    catalogNotice = null,
                    higPendingAccountLinkKey = event.accountLinkKey,
                    higPendingAccountCreateSlot = null,
                    higPendingAccountCreateCandidateIds = emptySet(),
                )
            is P503UiEvent.HigPrepareAccountCreateForImport ->
                state.copy(
                    catalogDialog = CatalogDialog.CreateAccount(kind = event.slot.accountKind, lockKind = true),
                    catalogNotice = null,
                    higPendingAccountLinkKey = null,
                    higPendingAccountCreateSlot = event.slot,
                    higPendingAccountCreateCandidateIds = event.candidateIds,
                )
            is P503UiEvent.HigImportAccountCreated ->
                reduceHigImportAccountCreated(state, event.accountId, event.accountKind)
            P503UiEvent.HigProceedFromAccountLinks ->
                state.copy(higImportStage = HigImportStage.PREVIEW, higAccountLinkLoading = false)
            is P503UiEvent.HigInlineUpdateCategory -> reduceHigInlineUpdateCategory(state, event)
            is P503UiEvent.HigInlineUpdateFundingAccount -> reduceHigInlineUpdateFundingAccount(state, event.candidateId, event.accountId)
            is P503UiEvent.HigBulkUpdateFundingAccount -> reduceHigBulkUpdateFundingAccount(state, event.candidateIds, event.accountId)
            is P503UiEvent.HigInlineUpdateImportAccount -> reduceHigInlineUpdateImportAccount(state, event)
            is P503UiEvent.HigBulkUpdateImportAccount ->
                reduceHigBulkUpdateImportAccount(state, event.candidateIds, event.slot, event.accountId)
            is P503UiEvent.HigBulkUpdateCategory ->
                reduceHigBulkUpdateCategory(state, event.candidateIds, event.categoryId)
            is P503UiEvent.HigSelectAllImportCandidates -> reduceHigSelectAllImportCandidates(state, event.selectAll)
            P503UiEvent.HigRequestImportAll -> reduceHigRequestImportAll(state)
            is P503UiEvent.HigImportAllProgress -> reduceHigImportAllProgress(state, event)
            is P503UiEvent.HigImportAllPagesLanded -> reduceHigImportAllPagesLanded(state, event)
            is P503UiEvent.HigViewImportedMonthFromCompletion -> reduceHigViewImportedMonthFromCompletion(state, event.month)
            P503UiEvent.DismissHigImportCompletion ->
                state.copy(higImportCompletion = null)
            is P503UiEvent.ImportLatestMonthLanded -> state.copy(latestImportMonth = event.month)
            // D-372 batch 5: the import-session management entry and the session-scoped
            // list. All seven events are pure state transitions here; the reads are the host's.
            P503UiEvent.OpenImportSessionManagement -> openSessionManagement(state)
            P503UiEvent.CloseImportSessionManagement ->
                state.importReview?.let { state.copy(importReview = it.copy(sessionManagement = null)) } ?: state
            P503UiEvent.RefreshImportSessions -> refreshSessionManagement(state)
            is P503UiEvent.ImportSessionsLanded -> reduceImportSessionsLanded(state, event)
            is P503UiEvent.OpenImportSession -> openImportSession(state, event.inputRef)
            P503UiEvent.ReturnToAllImportSessions -> returnToAllImportSessions(state)
            is P503UiEvent.ImportSessionDetailLanded -> reduceImportSessionDetailLanded(state, event)
            // D-372 batch 5: the opened session's whole-batch undo. The reads and the commit are
            // the host's; every transition below is pure (and a landing that does not match the
            // frozen scope/epoch/request is absorbed).
            is P503UiEvent.RequestImportSessionUndoPreview -> requestImportSessionUndoPreview(state, event.inputRef)
            is P503UiEvent.ImportSessionUndoPreviewLanded -> reduceImportSessionUndoPreviewLanded(state, event)
            is P503UiEvent.AuthorizeImportSessionUndo -> authorizeImportSessionUndo(state, event.request)
            P503UiEvent.RecheckImportSessionUndo -> recheckImportSessionUndo(state)
            is P503UiEvent.ImportSessionUndoCommitted -> reduceImportSessionUndoCommitted(state, event)
            is P503UiEvent.SelectImportCandidate ->
                // Effect (the UI affords it only on IMPORT rows): enter the detail with the exact
                // overview preserved as the back-target payload and the same candidate's in-session
                // decision draft restored (spec section 6.2 表单字段保留).
                P503AppState.ImportCandidateDetail(
                    overview = state,
                    candidateId = event.candidateId,
                    detail = event.detail,
                    duplicates = event.duplicates,
                    form =
                        state.importReview?.decisionDrafts?.get(event.candidateId)
                            // D-372 batch 5: a persisted draft fills only a candidate this session
                            // has not edited; an in-session edit always wins.
                            ?: event.restoredDraft
                            ?: ImportDecisionDraft(),
                    mappingNotice = if (event.restoreReadFailed) ImportMappingNotice.READ_FAILED else null,
                )
            // No detail is open on the overview; the form belongs to the detail state.
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            // The review submit lives only in the detail (table 6.2a: absorbed on the overview).
            is P503UiEvent.SubmitImportDuplicateReview,
            // D-372 batch 2c: the route append is initiated in the detail only.
            is P503UiEvent.SubmitImportRoute,
            -> state
            is P503UiEvent.ToggleImportCandidateSelection -> toggleImportSelectionOnOverview(state, event.candidateId)
            is P503UiEvent.ImportDuplicateReviewResult -> reduceImportDuplicateReviewResultOnOverview(state, event)
            // D-372 batch 2c: the route append finished after the detail closed — only the list
            // refresh (and the typed banner) applies; the detail's own payload is gone.
            is P503UiEvent.ImportRouteResult -> reduceImportRouteResultOnOverview(state, event)
            is P503UiEvent.StartImportDuplicateGroupDisposition -> {
                // D-329 diagnostic: the round's Start reached the reducer — the card-open
                // milestone the rig's first-window await is watching for.
                StartupTrace.emit("group.event kind=Start items=${event.items.size}")
                state.importReview?.let { view ->
                    state.copy(
                        importReview =
                            view.copy(
                                groupDisposition =
                                    ImportDuplicateGroupDispositionPage(
                                        inputRef = event.inputRef,
                                        // The first page's items carry their whole-group ordinals
                                        // 1..n (B6 group-card paging, D-280); the remaining pages
                                        // continue the sequence as they land.
                                        items =
                                            event.items.mapIndexed { index, item ->
                                                ImportDuplicateGroupItemState(item = item, ordinal = index + 1)
                                            },
                                        totalCount = event.totalCount,
                                    ),
                            ),
                    )
                } ?: state
            }
            is P503UiEvent.ImportGroupEnumerationPageLanded -> {
                // D-329 diagnostic: one window landed in the reducer — the append milestone
                // pairing with the host's windowQueued/hopRun lines.
                StartupTrace.emit("group.event kind=Page items=${event.items.size}")
                // B6 group-card paging batch (D-280): append one keyset page to the landed
                // prefix, only while the card is open for the SAME inputRef (a page landing
                // after a close, or for another session, is absorbed — the stale-landing
                // discipline the generation gate enforces host-side, mirrored here).
                state.importReview?.let { view ->
                    val page = view.groupDisposition
                    if (page == null || page.inputRef != event.inputRef) {
                        state
                    } else {
                        val base = page.items.size
                        val landed =
                            event.items.mapIndexed { index, item ->
                                ImportDuplicateGroupItemState(item = item, ordinal = event.firstOrdinal + index)
                            }
                        state.copy(
                            importReview =
                                view.copy(
                                    groupDisposition = page.copy(items = page.items + landed),
                                ),
                        )
                    }
                } ?: state
            }
            is P503UiEvent.ImportDuplicateGroupDispositionResult -> reduceImportGroupDispositionResult(state, event)
            // D-372 batch 5: the open card's explicit 整组「仍然导入」 decision. The
            // reducer authorizes it against the ACTIVE session, the CURRENT scope epoch and the
            // whole-group visibility gate; an unauthorized request changes nothing, so the host
            // (which reads the marker back) launches no loop.
            is P503UiEvent.RequestImportGroupKeepImport -> requestImportGroupKeepImport(state, event)
            P503UiEvent.CloseImportDuplicateGroupDisposition -> {
                // D-329 diagnostic: the card closes in the reducer — pairs with the round-end
                // seam's typed close-out.
                StartupTrace.emit("group.event kind=Close")
                state.importReview?.let { view ->
                    state.copy(importReview = view.copy(groupDisposition = null))
                } ?: state
            }
            // ---- P7-05 enumeration progress transitions (table 6.2a) ----
            // The host dispatches Started right before running the single-flight session-level
            // enumeration and Completed in its final hop regardless of the outcome (Ready or
            // ReadFailed); the reducer only mirrors the in-flight marker so the overview can
            // render the explicit progress line (a presentation choice of this batch).
            P503UiEvent.ImportGroupEnumerationStarted ->
                state.importReview?.let { view ->
                    state.copy(importReview = view.copy(groupEnumerationInProgress = true))
                } ?: state
            P503UiEvent.ImportGroupEnumerationCompleted -> {
                // D-329 diagnostic: the round's final hop reached the reducer — the in-flight
                // marker flips off here, never earlier.
                StartupTrace.emit("group.event kind=Completed")
                state.importReview?.let { view ->
                    state.copy(importReview = view.copy(groupEnumerationInProgress = false))
                } ?: state
            }
            // ---- P7-04.D batch confirmation transitions (table 6.2a) ----
            // The confirm page opens only for a non-empty selection (空集 absorbed； the entry
            // affordance also restricts, but the reducer holds the gate).
            P503UiEvent.RequestImportBatchConfirm ->
                state.importReview
                    ?.takeIf {
                        it.selectedCandidateIds.isNotEmpty() &&
                            !importBatchNeedsAllPages(it, onlyExpenseAndIncome = state.higImportFilterActive())
                    }?.let { P503AppState.ImportBatchConfirm(overview = state) }
                    ?: state
            // The authorize action, per-item results, the resume/abandon exits and the check
            // events all live in their own states; on the overview the check intent keeps the
            // state (不切态， the host action owns the replay; the coordinator test pins it) and a
            // late check result updates the retained summary below.
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            -> state
            is P503UiEvent.ImportUnknownItemCheckResult -> reduceImportUnknownCheckResultOnOverview(state, event)
            // ---- P7-05 correction/void/recycle-bin transitions (D-156; table 6.2a) ----
            // The bin opens from the effective overview (its entry affordance lives on the
            // effective surfaces); every other P7-05 event is absorbed here (the editor/void
            // surfaces are reachable only through the detail).
            is P503UiEvent.OpenRecycleBin ->
                P503AppState.RecycleBin(overview = state, rows = event.result)
            // P7-06 06.B (D-177; spec section 3): the HOME overview's backup-export entry opens the
            // export surface, carrying the exact overview so every exit restores it. The host wires
            // this affordance only when the export use case exists, so it never renders a dead
            // button; the open itself performs no IO.
            P503UiEvent.OpenBackupExport ->
                P503AppState.BackupExport(overview = state)
            // P8-05 批 b (D-331 spec D-E8; U8): the drawer's 导出账目 row opens the readable-export
            // surface, carrying the exact overview so every exit restores it. The host wires the
            // row only when the readable-export surface exists, so it never renders a dead row;
            // the open itself performs no IO.
            P503UiEvent.OpenReadableExport ->
                P503AppState.ReadableExport(overview = state)
            // P7-06 06.D (D-182; spec section 6): the HOME overview's restore entry opens the
            // confirm & switch surface, carrying the exact overview so every exit restores it.
            // The host wires this affordance only when the restore use cases exist.
            P503UiEvent.OpenBackupRestore ->
                P503AppState.BackupRestore(overview = state)
            // P8-02 i2a (D7-4/D7-6; spec section 2.4): the HOME search capsule opens the
            // independent result surface, carrying this exact overview as its back target with the
            // position sampled at the click (返回保滚动位). NO read is dispatched here: the surface
            // opens on its guide face and the first read belongs to the explicit submit, so
            // opening search never costs a ledger read.
            is P503UiEvent.OpenSearch ->
                P503AppState.Search(
                    overview =
                        if (event.originScroll == null) {
                            state
                        } else {
                            state.copy(originListScroll = event.originScroll)
                        },
                )
            // P8-00 b3 (V-5); P8-06 batch b read source: the asset-screen account row opens the
            // read-only account-flow surface. The exact overview is preserved as the back-target
            // with the sampled ACCOUNTS list position (the scroll-restoration mechanism;
            // reference-identical when nothing was sampled). The surface opens in its explicit
            // not-loaded state: the host requests the first P806 account page as a background read
            // right after this event, so the reducer still performs zero IO.
            is P503UiEvent.SelectAccountFlow ->
                P503AppState.AccountFlow(
                    overview =
                        if (event.originListScroll == null) {
                            state
                        } else {
                            state.copy(originListScroll = event.originListScroll)
                        },
                    accountId = event.accountId,
                    balanceLine = event.balanceLine,
                    balanceMinorUnits = event.balanceMinorUnits,
                    balanceCurrency = event.balanceCurrency,
                )
            // P8-06 batch 3 (D-362 1; spec sections 3.7/3.9/3.10.4): a report-region entry opens the
            // full-screen drilldown. The exact overview is preserved as the back target (tab, report
            // period cursor, report slot and the analysis page's hoisted scroll position), and the
            // surface opens in its explicit not-loaded state: the host requests the first P806
            // drilldown page as a background read right after this event, so the reducer still
            // performs zero IO. The UI affords it only on an eligible region.
            is P503UiEvent.OpenReportDrilldown ->
                P503AppState.ReportDrilldown(overview = state, target = event.target)
            // P8-06 batch 4 (D-362 1): the HOME month row opens the monthly calendar with the
            // host-resolved initial month. The exact overview is preserved as the back target; the
            // calendar's own cursor starts at that month and is never written back to it. The host
            // requests the month as a background read right after this event (zero IO here).
            is P503UiEvent.OpenCalendar ->
                P503AppState.Calendar(overview = state, month = event.month)
            // S4-5a (spec §12.2; D-S4-5a-1): the ACCOUNTS tab's 借贷 group row opens the read-only
            // lending-positions page. The exact overview is preserved as the back target; the host
            // requests the ONE whole-ledger listing as a background read right after this event, so
            // the reducer still performs zero IO.
            P503UiEvent.OpenLendingPositions ->
                P503AppState.LendingPositions(overview = state)
            // S4-5b (spec §12.3; D-S4-5b-1): the ANALYSIS tab's 更多分析 「商家」 row opens the read-only
            // merchant-accumulation page. The exact overview is preserved as the back target and the
            // page's own mirror cursor starts at the host-resolved month (never written back to the
            // overview). The host requests the per-merchant reads as a background read right after this
            // event, so the reducer still performs zero IO.
            is P503UiEvent.OpenMerchantAccumulation ->
                P503AppState.MerchantAccumulation(overview = state, month = event.month)
            // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the HOME's 「标签」「商家」 keys open the
            // read-only browse page for that catalog namespace. The exact overview is preserved as the
            // back target; the host requests the ONE selection-options read as a background read right
            // after this event, so the reducer still performs zero IO.
            is P503UiEvent.OpenBrowse ->
                P503AppState.Browse(overview = state, kind = event.kind)
            // P8-01a i3a (spec section 2.2 entry B): the import candidate row's
            // 「用于核对既有分录」 action opens the SAME candidate surface in evidence-focused mode,
            // carrying this overview as its back target. The evidence may have no projection yet
            // (the intake-only case), so no account is implied and the bind step is offered instead
            // of a fabricated candidate list.
            is P503UiEvent.OpenReconciliationEvidence ->
                P503AppState.ReconciliationDetail(
                    returnTo = ReconciliationBackTarget.Overview(state),
                    anchorPostingId = null,
                    anchorEvidenceId = event.evidenceId,
                    accountId = event.accountId,
                    bindTarget = event.accountId,
                    bindAccounts = event.bindAccounts,
                    // The evidence row itself: the bind step and the REJECTED copy read its
                    // projection state, never the proposal read's success (F11/F2).
                    anchorEvidence = event.evidence,
                    bindEvidenceId = event.evidenceId,
                    proposals = event.proposals,
                    audit = null,
                )
            // P8-00 b3 (V-5 返回保滚动位): the screen applied the restored position; the one-shot
            // consume clears it so a later unrelated re-entry never replays a stale position.
            // Nothing captured → the same instance returns (no churn).
            P503UiEvent.ListScrollRestored ->
                if (state.originListScroll == null) state else state.copy(originListScroll = null)
            // ---- P7-07 07.D budget transitions (D-184; table 6.2a discipline) ----
            // The landed budget-month read replaces the region's payload (a typed failure lands
            // as-is — the region renders the explicit failure copy, never a zero); the month
            // cursor and every other field are preserved by the copy.
            is P503UiEvent.BudgetMonthLanded -> state.copy(budgetView = event.result)
            // ---- P8-06 batch b report region transitions (D-343 sections 3.1/3.7) ----
            // The independent report period and its single in-flight read; the custom drafts; the
            // explicit retry. The landing is consumed centrally in [reduce] (it also reaches the
            // surfaces that carry a preserved overview), so it never arrives here.
            is P503UiEvent.SelectReportPeriod -> reduceSelectReportPeriod(state, event)
            is P503UiEvent.RetryReportPeriod -> reduceRetryReportPeriod(state, event)
            is P503UiEvent.UpdateReportCustomRange -> reduceUpdateReportCustomRange(state, event)
            // The custom chip only reveals the inputs: no read until the explicit commit.
            P503UiEvent.OpenReportCustomInputs ->
                if (state.reportRegion == null || state.reportRegion.kind == com.unifiedledger.application.P806PeriodKind.CUSTOM) {
                    state
                } else {
                    state.copy(reportRegion = state.reportRegion.copy(kind = com.unifiedledger.application.P806PeriodKind.CUSTOM))
                }
            // The host opens the region (only on a graph that wires the report read): the explicit
            // NOT_LOADED slot appears once, and an existing slot is never reset behind a read.
            is P503UiEvent.OpenReportRegion ->
                if (state.reportRegion != null) state else state.copy(reportRegion = reduceOpenReportRegion(event.previous, state))
            // The config dialog opens with the host-resolved authority (revision/closed/limit)
            // and the exact overview as the exit target.
            is P503UiEvent.OpenBudgetConfig ->
                P503AppState.BudgetConfig(
                    overview = state,
                    scope = event.scope,
                    month = event.month,
                    revision = event.revision,
                    closed = event.closed,
                    limitMinorUnits = event.limitMinorUnits,
                )
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            // P7-02: the entry-field intents are only meaningful inside the editor; on the
            // overview they are absorbed (§6.2a).
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            -> state
            // Explicit Back during management closes the open dialog first; on the drawer-only
            // import surface it returns to the tab cursor (P8-00 shell, D-301); on the ACCOUNTS
            // tab it leaves for HOME (the overview root stays the back floor).
            P503UiEvent.Back ->
                when {
                    // D-376 batch 3A: a completion summary sits inside the HIG import surface and
                    // Back dismisses it first, returning to PREVIEW.
                    state.higImportCompletion != null && state.higImportStage != HigImportStage.ENTRY ->
                        state.copy(higImportCompletion = null, higImportStage = HigImportStage.PREVIEW)
                    // D-S2-3: a pushed HIG shell page sits above everything else in this state, so
                    // Back closes it first (spec §11.3's consume order).
                    state.shellPage != null -> state.copy(shellPage = null)
                    state.catalogDialog != CatalogDialog.None -> state.copy(catalogDialog = CatalogDialog.None)
                    // D-369 B: the management route closes before the tab rule, so Back on the route
                    // returns to the ACCOUNTS first screen instead of leaving for HOME.
                    state.catalogManagementSurface -> state.copy(catalogManagementSurface = false)
                    // D-376 batch 3A: the HIG steps unwind PREVIEW -> ACCOUNT_LINK (only when the
                    // session actually carried link keys) -> ENTRY -> close the surface. The P8
                    // surface stays on ENTRY, so this block never changes its close behavior.
                    // Review B2: returning to ENTRY ENDS the session scope — the tracked ref and
                    // its epoch are cleared so the next intake starts clean instead of inheriting
                    // the expired one.
                    state.importSurface && state.higImportStage == HigImportStage.PREVIEW ->
                        if (state.higAccountLinks.isNotEmpty()) {
                            state.copy(higImportStage = HigImportStage.ACCOUNT_LINK)
                        } else {
                            clearHigImportSessionScope(state.copy(higImportStage = HigImportStage.ENTRY))
                        }
                    state.importSurface && state.higImportStage == HigImportStage.ACCOUNT_LINK ->
                        clearHigImportSessionScope(state.copy(higImportStage = HigImportStage.ENTRY))
                    state.importSurface -> state.copy(importSurface = false)
                    state.selectedTab == P503Tab.ACCOUNTS -> state.copy(selectedTab = P503Tab.HOME)
                    else -> unhandled(state, event)
                }
            else -> unhandled(state, event)
        }

    /**
     * P7-03.C read-only detail state (spec section 6.1/6.2). Only its designed events react:
     * CloseTransactionDetail/Back return to the exact preserved overview (tab, month and
     * monthly payload kept, C03 — and P8-00 b3: the sampled HOME scroll position returns with
     * it, the 返回保滚动位 mechanism), MonthlyActivityResult applies the 详情态同语义 payload
     * update on the stored overview, the other new read-only events are absorbed, and every
     * pre-existing event stays unlisted (ISE, G-B). The page has zero edit entries.
     *
     * P8-06 typed returnTo 批 1 (D-360 Q2/D-361), 批 2 and batch 3 (D-362 1): Close/Back return the
     * carried TARGET SURFACE (`when (returnTo)`: `null` → the detail's own overview;
     * `AccountsFlow(carriedFlow)` → the carried AccountFlow instance; `Search(carriedSearch)` → the
     * carried Search instance; `ReportDrilldown(carriedDrilldown)` → the carried ReportDrilldown
     * instance — the ReconciliationBackTarget surface() precedent). The carried monthly/budget
     * landings below keep overview identity across every carrier through
     * [resolveTransactionDetailReturnTo]'s paired write-back, so the returned surface never holds a
     * payload a landing forgot to update.
     */
    private fun reduceTransactionDetail(
        state: P503AppState.TransactionDetail,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // P8-06 typed returnTo 批 1 (D-360 Q2/D-361) and 批 2: close returns the carried TARGET
            // SURFACE whole — the ReconciliationBackTarget.surface() precedent (基线 :2327/:2248),
            // not a projection of it. `null` (HOME entry) returns the detail's own overview: today's
            // behavior byte-identical (every existing assertSame(source, closed) stays true).
            // `AccountsFlow(carriedFlow)` / `Search(carriedSearch)` return the carried instance
            // itself — loaded rows/pages, counts and listScroll travel back with it (§五.2). Close/
            // Back do NOT go through resolveTransactionDetailReturnTo: that function is the
            // write-back sites' overview identity map; the close's job is the whole surface.
            P503UiEvent.CloseTransactionDetail ->
                when (val target = state.returnTo) {
                    null -> state.overview
                    is TransactionDetailReturnTo.AccountsFlow -> target.carriedFlow
                    is TransactionDetailReturnTo.Search -> target.carriedSearch
                    is TransactionDetailReturnTo.ReportDrilldown -> target.carriedDrilldown
                }
            // System back = CloseTransactionDetail semantics (spec section 6.2 back bullet).
            P503UiEvent.Back ->
                when (val target = state.returnTo) {
                    null -> state.overview
                    is TransactionDetailReturnTo.AccountsFlow -> target.carriedFlow
                    is TransactionDetailReturnTo.Search -> target.carriedSearch
                    is TransactionDetailReturnTo.ReportDrilldown -> target.carriedDrilldown
                }
            // P7-08 08.D (spec section 3.5): the read-only history block's payload. The central
            // guard has already matched the transaction id, so this applies whole; the block is
            // display-only and no other field of the detail changes.
            is P503UiEvent.TransactionAnnotationHistoryLanded -> state.copy(annotationHistory = event.entries)
            // P8-00 b3 (V-6): the read-only version history block's typed payload (the
            // annotation-history twin; the central guard matched the transaction id).
            is P503UiEvent.TransactionVersionHistoryLanded -> state.copy(versionHistory = event.result)
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        // P8-06 typed returnTo 批 1 (D-361 site 2): the paired write-back — both
                        // carried overviews get the SAME landed payload instance, so the flow the
                        // close returns holds the fresh monthly payload on the account-flow path
                        // too. The failure branch below is untouched (its READ-failure contract
                        // keeps today's shape).
                        state.withResolvedOverview(
                            state.overview.copy(
                                monthlyActivity = result.activity,
                                selectableMonths = event.selectableMonths,
                                monthlyReloadRequired = false,
                            ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // P1-2 fix round: a budget read completing behind this carried-overview surface is
            // APPLIED to the preserved overview (never absorbed, never ISE), so returning to
            // the overview shows the fresh payload.
            // P8-06 typed returnTo 批 1 (D-361 site 1): the same paired write-back — both carried
            // overviews get the landed budget view, so the account-flow return is never stale.
            is P503UiEvent.BudgetMonthLanded -> state.withResolvedOverview(state.overview.copy(budgetView = event.result))
            // NOTE: the account-flow family (SelectAccountFlow/CloseAccountFlow/
            // RequestAccountFlowMorePage/AccountFlowPageLanded), the version-history landing
            // and ListScrollRestored have no labels here — their central guards absorb them
            // everywhere outside their designed states BEFORE dispatch (a label would be a dead
            // branch, the OpenImportSurface precedent).
            is P503UiEvent.SelectTransaction,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            // A-PERF (APQUAL-01): the layer-2 background current-state read's completion events
            // are absorbed here (the reduceImportCandidateDetail absorb precedent): the
            // read-only detail keeps its preserved overview; a completed refresh lands when the
            // user closes back to the overview.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            // P7-04.C: the import review events are absorbed inside the read-only detail (table
            // 6.2a; the detail has no import affordances).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            -> state
            // ---- P7-05 correction/void/recycle-bin transitions (D-156; DP-12) ----
            // The detail is the only entry to the correction and void surfaces (首切片仅详情入口).
            // Both carry the exact preserved overview as the back-target; the origin payload (with
            // its CAS token) and the target ids ride the events.
            is P503UiEvent.OpenTransactionEdit ->
                P503AppState.TransactionEdit(
                    overview = state.overview,
                    origin = event.origin,
                    draft = transactionCorrectionDraftFromOrigin(event.origin),
                )
            // P7-05 (D-228; spec sections 3/8.3): the transfer-shaped sibling of the correction
            // surface opens from the same read-only detail. Its origin carries the seven frozen
            // fields plus the currency their texts are formatted at, so the reducer seeds the form
            // without touching a catalog.
            is P503UiEvent.OpenTransferEdit ->
                P503AppState.TransferEdit(
                    overview = state.overview,
                    origin = event.origin,
                    draft = transferCorrectionDraftFromOrigin(event.origin),
                )
            // P7-08 08.B-2 (spec section 4.4): the annotation edit opens from the same read-only
            // detail as the correction surface. The host has already resolved the CAS tokens
            // (sentinel 0 == no current annotation) and the pending initial selection, so the
            // reducer stays IO-free and carries the detail's overview as the back-target.
            is P503UiEvent.OpenTransactionAnnotationEdit ->
                P503AppState.TransactionAnnotationEdit(
                    overview = state.overview,
                    intent = event.intent,
                )
            is P503UiEvent.OpenVoidConfirm ->
                P503AppState.VoidConfirm(
                    overview = state.overview,
                    transactionId = event.transactionId,
                )
            // D-372 batch 4: the READ-ONLY route-replacement preview landing (the central guard has
            // already matched the transaction id). Display data only — the field authorizes nothing;
            // a null preview is the honest "nothing offered" and renders no entry.
            is P503UiEvent.RouteReplacementPreviewLanded ->
                state.copy(
                    routeReplacementPreview = event.preview,
                    routeReplacementTargetOptions = event.targetOptions,
                    routeReplacementGraphGeneration = event.graphGeneration,
                )
            // D-372 batch 4: the entry opens only with an available preview (the central guard has
            // already checked that), carrying the preserved overview and the read payload. The
            // read-only detail itself stays read-only: this is the ONLY detail transition that
            // leaves for a write surface other than correction/void/annotation.
            is P503UiEvent.OpenRouteReplacement ->
                state.routeReplacementPreview?.let { preview ->
                    P503AppState.RouteReplacement(
                        overview = state.overview,
                        transactionId = state.transactionId,
                        surfaceToken = event.surfaceToken,
                        graphGeneration = state.routeReplacementGraphGeneration,
                        preview = preview,
                        // The transfer picker starts LOADING here (the HOME detail never read the
                        // catalog projection); the linked-refund shape has no account picker at all.
                        targetOptions =
                            if (preview.offer is com.unifiedledger.application.ImportRouteReplacementPreviewOffer.CompleteOwnTransfer) {
                                RouteReplacementTargetOptions.NotLoaded
                            } else {
                                RouteReplacementTargetOptions.Unavailable
                            },
                    )
                } ?: state
            // The bin also opens from the detail (the detail offers the effective surfaces'
            // bin affordance); the detail's own overview is the preserved back-target.
            is P503UiEvent.OpenRecycleBin ->
                P503AppState.RecycleBin(overview = state.overview, rows = event.result)
            // Every other P7-05 event is absorbed inside the read-only detail (table 6.2a).
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            // P7-08 08.B-2: the entry-draft association writes are meaningful only in the editor
            // states; absorbed here so the family's "never ISE in any state" claim holds.
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P8-00 b3 (V-5); P8-06 batch b read source: the read-only account-flow state (D-301 spec
     * sections 1.3/2.6). Only its designed events react: CloseAccountFlow/Back return to the exact
     * preserved overview (tab, month and monthly payload kept — the C03 semantics, with the
     * sampled ACCOUNTS scroll position riding it), RequestAccountFlowMorePage sets the
     * single-flight marker and stores the host's newer request token, AccountFlowPageLanded applies
     * a page only when the production landing decision ([p806AccountLandingDecision]) still accepts
     * its request identity, and MonthlyActivityResult follows the read-only detail's 详情态同语义
     * precedent.
     * P8-06 typed returnTo 批 1 (D-360/D-361): `SelectTransaction` opens a posting row's read-only
     * detail carrying this whole surface as the typed [TransactionDetailReturnTo.AccountsFlow]
     * return target (the queue-entry carried shape; the sampled scroll lands in
     * [P503AppState.AccountFlow.listScroll], the detail's sub-surface entries render none).
     * Every other new event is absorbed (the central guards already keep the family non-throwing
     * in every other state); every pre-existing event stays unlisted (ISE, G-B). The page has zero
     * write entries.
     */
    private fun reduceAccountFlow(
        state: P503AppState.AccountFlow,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // P8-01a i3a (spec section 2.2 entry A): the account-flow header's 「账户对账」 action.
            // The host read the first queue page and the summary already; the two typed results
            // become the queue's two INDEPENDENT failure flags, so neither failure erases the other
            // payload (V-9).
            is P503UiEvent.SelectReconciliationQueue -> {
                // The position sampled when the queue opened rides the carried flow, so 返回 from
                // the queue lands on the same row (V-10 返回保留滚动位, F6). Leaving drops any
                // in-flight account-page read's marker: the carried flow must not show a
                // permanently-loading footer, and the return issues no read (P8-06 batch b:
                // 回程不补读). The request token stays — it belongs to the host's monotonic
                // sequence, and a landing that arrives after the return is still that same
                // request, never a newer one. A flow with nothing in flight and no sample is
                // carried by reference (no churn).
                val carried = if (state.rowsLoading) state.copy(rowsLoading = false) else state
                P503AppState.ReconciliationQueue(
                    returnTo = if (event.originScroll == null) carried else carried.copy(listScroll = event.originScroll),
                    accountId = event.accountId,
                    accountLine = event.accountLine,
                    rows = accountReconciliationPageRows(event.firstPage),
                    nextCursor = (event.firstPage as? com.unifiedledger.application.P801AccountReconciliationPageResult.Success)?.page?.nextCursor,
                    totals = (event.summary as? com.unifiedledger.application.P801AccountReconciliationSummaryResult.Success)?.totals.orEmpty(),
                    rowsLoadFailed = event.firstPage !is com.unifiedledger.application.P801AccountReconciliationPageResult.Success,
                    summaryLoadFailed = event.summary !is com.unifiedledger.application.P801AccountReconciliationSummaryResult.Success,
                )
            }
            // P8-06 typed returnTo 批 1 (D-360 Q1/D-361): the account-flow row's detail entry — the
            // batch's one user-visible deliverable. The queue-entry carried shape (the
            // SelectReconciliationQueue branch above): any in-flight page read's marker is dropped,
            // the sampled scroll rides the carried flow's own restore slot and the WHOLE flow is
            // carried inside the typed returnTo, so close returns the same surface — loaded rows,
            // totalCount and scroll position preserved (no read is issued on return). The scroll
            // rides the event's existing field (no new scroll field, D-360 Q1) and lands in
            // carried.listScroll, consumed once by ListScrollRestored after the return. A flow with
            // nothing in flight and no sample is carried by reference (no churn).
            is P503UiEvent.SelectTransaction -> {
                val carried = if (state.rowsLoading) state.copy(rowsLoading = false) else state
                val carriedFlow = if (event.homeFlowScroll == null) carried else carried.copy(listScroll = event.homeFlowScroll)
                P503AppState.TransactionDetail(
                    overview = carriedFlow.overview,
                    // originTab 填法：该字段在详情路径无任何消费者（reducer 不读、详情屏不接收），
                    // 这里只做既有构造形的合规填充 — 语义为零，返回目的地由 returnTo 独自承载
                    // (见 P503AppState.TransactionDetail.returnTo 的 KDoc；勿读出含义).
                    originTab = carriedFlow.overview.selectedTab,
                    transactionId = event.transactionId,
                    detail = event.result,
                    returnTo = TransactionDetailReturnTo.AccountsFlow(carriedFlow),
                )
            }
            // The flow's own restore slot is consumed exactly once (the queue slot's shape, F6).
            P503UiEvent.ListScrollRestored ->
                if (state.listScroll == null) state else state.copy(listScroll = null)
            P503UiEvent.CloseAccountFlow -> state.overview
            // System back = CloseAccountFlow semantics (the CloseTransactionDetail back bullet).
            P503UiEvent.Back -> state.overview
            is P503UiEvent.RequestAccountFlowMorePage ->
                when {
                    // 一次一页: a request while one page read is in flight is absorbed (the token
                    // does not move — the in-flight read's landing stays appliable).
                    state.rowsLoading -> state
                    // The host's monotonic token must be NEWER than the stored one: a stale host
                    // call (or a token that collided with a previous open) never restarts a read.
                    event.requestToken <= state.pageRequestToken -> state
                    // The walk ended and nothing failed; nothing more to request. A failure (with
                    // or without a cursor) must be retryable, and a never-loaded surface must be
                    // able to request its first page — only the failureless ended walk absorbs.
                    !state.hasMorePages && state.totalCount != null && state.failure == null -> state
                    else -> {
                        // A continuation may only run while the page set's provenance still
                        // matches the active graph and catalog. When it does not, the cursor is
                        // dropped BEFORE the read is issued, so the host requests the first page
                        // and its success replaces the set whole (never a splice of two worlds).
                        val generationAdvanced =
                            state.nextCursor != null &&
                                (event.currentGeneration == null || event.currentGeneration != state.loadedGeneration)
                        val catalogAdvanced =
                            state.nextCursor != null &&
                                (event.currentCatalogVersion == null || event.currentCatalogVersion != state.loadedCatalogVersion)
                        val provenanceAdvanced = generationAdvanced || catalogAdvanced
                        state.copy(
                            rowsLoading = true,
                            pageRequestToken = event.requestToken,
                            nextCursor = if (provenanceAdvanced) null else state.nextCursor,
                            failure =
                                when {
                                    generationAdvanced -> com.unifiedledger.application.P806SnapshotFailure.Unavailable
                                    catalogAdvanced -> com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch
                                    else -> state.failure
                                },
                        )
                    }
                }
            is P503UiEvent.AccountFlowPageLanded ->
                when (val decision = p806AccountLandingDecision(state, event.read, event.currentGeneration, event.currentCatalogVersion)) {
                    // A non-active/superseded/duplicated landing changes nothing: the current
                    // request (if any) keeps its own state.
                    P806AccountLandingDecision.STALE_REQUEST -> state
                    // The matching request's graph was replaced: end only its loading, keep the
                    // old payload labelled as old context and retry from the first page.
                    P806AccountLandingDecision.STALE_GENERATION ->
                        state.copy(
                            rowsLoading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable,
                            nextCursor = null,
                        )
                    // The catalog advanced: the old cursor must not be reused on the new catalog;
                    // the explicit retry reads the first page (D-343 section 3.7).
                    P806AccountLandingDecision.CATALOG_ADVANCED ->
                        state.copy(
                            rowsLoading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch,
                            nextCursor = null,
                        )
                    // The continuation's page set was read under another catalog/generation: the
                    // old cursor was never sent to the port; retry from the first page, which
                    // replaces the set whole.
                    P806AccountLandingDecision.PROVENANCE_ADVANCED ->
                        state.copy(
                            rowsLoading = false,
                            failure =
                                (event.read as? P806AccountPageRead.StaleProvenance)?.failure
                                    ?: com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch,
                            nextCursor = null,
                        )
                    // The matching active request answered a payload from another ledger/account:
                    // the payload is dropped and only this request ends, as a typed failure.
                    P806AccountLandingDecision.PAYLOAD_REJECTED ->
                        state.copy(
                            rowsLoading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.InvalidState,
                        )
                    P806AccountLandingDecision.ACCEPTED -> applyAccountFlowPage(state, event.read)
                }
            // 详情态同语义 (the read-only detail precedent): the monthly cycle landing updates the
            // stored overview in place; a typed failure leaves into the READ failure with this
            // overview preserved as the monthlyOverview.
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // A budget read completing behind this carried-overview surface is APPLIED to the
            // preserved overview (the P1-2 read-only-detail precedent).
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            // The refresh family keeps the surface and its preserved overview as it was when the
            // surface opened (the read-only detail's absorb precedent; the fresh current state
            // lands when the user closes back to the overview). NOTE: SelectAccountFlow and
            // ListScrollRestored have no labels — their central guards absorb them outside the
            // overview BEFORE dispatch (a label would be a dead branch, the OpenImportSurface
            // precedent).
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P8-01a i3a (D-308 items 2/6/8; spec sections 2.2/2.3): the account reconciliation queue. Only
     * its designed events react: Close/Back return to the exact carried account flow, the more-page
     * request advances the single-flight marker and the token, a landing applies only while its token
     * is current (the AccountFlow late-write discipline) and keeps the loaded rows on a typed
     * failure, the disclosure toggles the 已核对 partition, and the leg open hands the sampled queue
     * position to the carried queue's restore slot. `ListScrollRestored` is this surface's one-shot
     * consume. Every other event is absorbed by the central guard before dispatch; every pre-existing
     * event stays unlisted (ISE, G-B). The page has zero write entries.
     */
    private fun reduceReconciliationQueue(
        state: P503AppState.ReconciliationQueue,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.Back -> state.returnTo
            // The queue's own restore slot is consumed exactly once (the originListScroll shape).
            P503UiEvent.ListScrollRestored ->
                if (state.listScroll == null) state else state.copy(listScroll = null)
            P503UiEvent.ToggleReconciliationCheckedPartition ->
                state.copy(checkedExpanded = !state.checkedExpanded)
            P503UiEvent.RequestReconciliationQueueMorePage ->
                when {
                    // 一次一页: an in-flight page read absorbs a duplicate request (the token stays,
                    // so the in-flight landing remains appliable).
                    state.rowsLoading -> state
                    // The keyset is exhausted and nothing failed: nothing more to request. A failed
                    // read holds no cursor and its retry MUST re-run (spec section 2.3, V-9).
                    state.nextCursor == null && !state.rowsLoadFailed -> state
                    else -> state.copy(rowsLoading = true, pageRequestToken = state.pageRequestToken + 1)
                }
            is P503UiEvent.ReconciliationQueuePageLanded -> {
                if (!state.rowsLoading || event.requestToken != state.pageRequestToken) {
                    state
                } else {
                    when (val result = event.result) {
                        is com.unifiedledger.application.P801AccountReconciliationPageResult.Success ->
                            state.copy(
                                rowsLoading = false,
                                rowsLoadFailed = false,
                                rows = state.rows + result.page.rows,
                                nextCursor = result.page.nextCursor,
                            )
                        // Fail-closed and flag-local: the loaded rows stay visible beside the retry,
                        // and the SUMMARY flag is untouched (two independent failures, V-9).
                        is com.unifiedledger.application.P801AccountReconciliationPageResult.Failed ->
                            state.copy(rowsLoading = false, rowsLoadFailed = true)
                    }
                }
            }
            is P503UiEvent.OpenReconciliationLeg ->
                P503AppState.ReconciliationDetail(
                    // The queue the detail returns to already carries the sampled position, so the
                    // return lands on the same row (返回保滚动位; the originListScroll mechanism).
                    // An in-flight page read is cleared here (F12c): the detail absorbs its landing,
                    // so a kept `rowsLoading` would stick the footer at 「正在加载更多…」 forever.
                    returnTo = ReconciliationBackTarget.Queue(state.copy(listScroll = event.queueScroll, rowsLoading = false)),
                    anchorPostingId = event.leg.postingId,
                    anchorLeg = event.leg,
                    anchorEvidenceId = null,
                    accountId = event.leg.accountId,
                    // Entry A binds evidence of THIS leg's account, so the target is decided by the
                    // anchor and the user never picks it (spec section 2.4).
                    bindTarget = event.leg.accountId,
                    bindAccounts = emptyList(),
                    bindableEvidence = event.bindableEvidence,
                    bindEvidenceId = null,
                    proposals = event.proposals,
                    audit = event.audit,
                )
            else -> unhandled(state, event)
        }

    /**
     * P8-01a i3a (D-308 items 2/3/5/7/10; spec sections 2.4/2.5/2.6): the candidate, bind, confirm
     * and audit surface of one anchor.
     *
     * SINGLE FLIGHT AND NO SILENT WRITE. The bind and confirm requests only set their own marker;
     * the host performs the write and lands the typed result. While either marker is set the surface
     * keeps itself (提交中不得离开; every other request is absorbed) and the selection cannot change.
     * The bind request additionally requires a declared [P503AppState.ReconciliationDetail.bindTarget]
     * and an evidence anchor, and the confirm request requires an explicit candidate selection — so
     * neither write can be triggered by browsing (spec section 2.4: 不得在浏览时静默物化).
     *
     * RESULT-UNKNOWN (spec section 2.5; i3a D2). A `null` landing means the call threw: the surface
     * records the typed unknown-result notice and claims NOTHING about what was written — no
     * refresh, no status change. Re-entry re-reads authoritatively; no request identity is carried
     * across (the UI deliberately does not use `P801ConfirmRequestIdentity`).
     */
    private fun reduceReconciliationDetail(
        state: P503AppState.ReconciliationDetail,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.Back -> state.returnTo.surface()
            is P503UiEvent.SelectReconciliationBindTarget ->
                if (state.binding || state.confirming) state else state.copy(bindTarget = event.accountId)
            is P503UiEvent.SelectReconciliationBindEvidence -> {
                // Only a row the host actually offered is pickable: a stale pick can never bind an
                // evidence that left the bind list.
                val offered =
                    (state.bindableEvidence as? com.unifiedledger.application.P801BindableEvidenceResult.Success)
                        ?.rows
                        ?.any { row -> row.evidenceId == event.evidenceId } == true
                when {
                    state.binding || state.confirming -> state
                    !offered -> state
                    else -> state.copy(bindEvidenceId = event.evidenceId, notice = null)
                }
            }
            is P503UiEvent.SelectReconciliationCandidate -> {
                val pickable = reconciliationSelectableCandidate(state, event.proposalIndex, event.candidateIndex)
                when {
                    state.binding || state.confirming -> state
                    pickable == null -> state
                    else -> state.copy(selectedCandidate = pickable, notice = null)
                }
            }
            P503UiEvent.RequestBindReconciliationEvidence ->
                when {
                    state.binding || state.confirming -> state
                    // No declared target / no chosen evidence: nothing to bind (spec section 2.4 —
                    // the user's explicit "this row belongs to this account" is the precondition).
                    state.bindTarget == null || state.bindEvidenceId == null -> state
                    else -> state.copy(binding = true)
                }
            is P503UiEvent.ReconciliationBindLanded ->
                when {
                    !state.binding -> state
                    // The owner's readiness gate refused BEFORE the use case ran: definitely nothing
                    // was written, so it is its own notice (never the unknown-result one).
                    event.notReady ->
                        state.copy(binding = false, notice = P503AppState.ReconciliationDetailNotice.RuntimeNotReady)
                    else ->
                        when (val result = event.result) {
                            null -> state.copy(binding = false, notice = P503AppState.ReconciliationDetailNotice.BindUnknownResult)
                            is com.unifiedledger.application.P801BindEvidenceResult.Bound ->
                                state.copy(
                                    binding = false,
                                    bindTarget = AccountId(result.projection.targetAccountId),
                                    accountId = AccountId(result.projection.targetAccountId),
                                    anchorEvidence = state.anchorEvidence?.copy(projection = result.projection),
                                    bindableEvidence = bindableEvidenceWithout(state, state.bindEvidenceId),
                                    bindEvidenceId = null,
                                    proposals = event.proposals ?: state.proposals,
                                    selectedCandidate = null,
                                    notice = P503AppState.ReconciliationDetailNotice.Bound,
                                )
                            is com.unifiedledger.application.P801BindEvidenceResult.NoChange ->
                                state.copy(
                                    binding = false,
                                    bindTarget = AccountId(result.projection.targetAccountId),
                                    accountId = AccountId(result.projection.targetAccountId),
                                    anchorEvidence = state.anchorEvidence?.copy(projection = result.projection),
                                    bindableEvidence = bindableEvidenceWithout(state, state.bindEvidenceId),
                                    bindEvidenceId = null,
                                    proposals = event.proposals ?: state.proposals,
                                    selectedCandidate = null,
                                    notice = P503AppState.ReconciliationDetailNotice.BindNoChange,
                                )
                            is com.unifiedledger.application.P801BindEvidenceResult.Rejected ->
                                state.copy(binding = false, notice = P503AppState.ReconciliationDetailNotice.BindRejected(result.code))
                            is com.unifiedledger.application.P801BindEvidenceResult.Refused ->
                                state.copy(binding = false, notice = P503AppState.ReconciliationDetailNotice.BindRefused(result.reason))
                        }
                }
            P503UiEvent.RequestConfirmReconciliationLink ->
                when {
                    state.binding || state.confirming -> state
                    state.selectedCandidate == null -> state
                    else -> state.copy(confirming = true)
                }
            is P503UiEvent.ReconciliationConfirmLanded ->
                when {
                    !state.confirming -> state
                    event.notReady ->
                        state.copy(confirming = false, notice = P503AppState.ReconciliationDetailNotice.RuntimeNotReady)
                    else ->
                        when (val result = event.result) {
                            null ->
                                state.copy(
                                    confirming = false,
                                    notice = P503AppState.ReconciliationDetailNotice.UnknownResult,
                                )
                            is com.unifiedledger.application.P801ConfirmLinkResult.Linked ->
                                state.copy(
                                    confirming = false,
                                    selectedCandidate = null,
                                    audit = event.audit ?: state.audit,
                                    returnTo = reconciliationRefreshedReturn(state.returnTo, event.queueRefresh),
                                    notice = P503AppState.ReconciliationDetailNotice.Linked(queueRefreshed = event.queueRefresh != null),
                                )
                            is com.unifiedledger.application.P801ConfirmLinkResult.NoChange ->
                                state.copy(
                                    confirming = false,
                                    selectedCandidate = null,
                                    audit = event.audit ?: state.audit,
                                    returnTo = reconciliationRefreshedReturn(state.returnTo, event.queueRefresh),
                                    notice = P503AppState.ReconciliationDetailNotice.NoChange,
                                )
                            is com.unifiedledger.application.P801ConfirmLinkResult.Rejected ->
                                state.copy(confirming = false, notice = P503AppState.ReconciliationDetailNotice.Rejected(result.code))
                            is com.unifiedledger.application.P801ConfirmLinkResult.Refused ->
                                state.copy(
                                    confirming = false,
                                    notice =
                                        P503AppState.ReconciliationDetailNotice.Refused(
                                            reason = result.reason,
                                            // F2: the REJECTED projection's own code, read off the
                                            // selected evidence row — never a generic sentence.
                                            rejectionCode = selectedEvidence(state)?.projection?.rejectionCode,
                                        ),
                                )
                        }
                }
            else -> unhandled(state, event)
        }

    /**
     * The evidence of the current pick (the selected candidate's proposal, else the evidence anchor),
     * so a landing can render that ROW's facts (the projection rejection code, F2).
     */
    private fun selectedEvidence(state: P503AppState.ReconciliationDetail): com.unifiedledger.application.P801ReconciliationCandidateEvidence? = reconciliationSelectedPair(state)?.first?.evidence ?: state.anchorEvidence

    /**
     * The bind list without the just-bound evidence: a bound evidence now has a `READY` projection,
     * so it can never be offered for binding again (spec section 2.4: one bind, no in-app re-bind).
     */
    private fun bindableEvidenceWithout(
        state: P503AppState.ReconciliationDetail,
        boundEvidenceId: String?,
    ): com.unifiedledger.application.P801BindableEvidenceResult? {
        val list = state.bindableEvidence ?: return null
        val boundId = boundEvidenceId ?: return list
        return (list as? com.unifiedledger.application.P801BindableEvidenceResult.Success)
            ?.let { success ->
                com.unifiedledger.application.P801BindableEvidenceResult
                    .Success(success.rows.filterNot { row -> row.evidenceId == boundId })
            }
            ?: list
    }

    /**
     * The pages's rows, or an empty list when the read failed — the failure rides the queue's own
     * `rowsLoadFailed` flag, so an empty list here is never read as "no legs" on its own (V-9).
     */
    private fun accountReconciliationPageRows(
        result: com.unifiedledger.application.P801AccountReconciliationPageResult,
    ): List<com.unifiedledger.application.P801AccountReconciliationQueueRow> = (result as? com.unifiedledger.application.P801AccountReconciliationPageResult.Success)?.page?.rows.orEmpty()

    /**
     * The explicit candidate pick, or `null` when the indices do not address a candidate. It reuses
     * [reconciliationPairAt] — the SAME range check the four-element block and the confirm gating
     * read (F13) — so a pick that renders cannot be rejected here and vice versa.
     */
    private fun reconciliationSelectableCandidate(
        state: P503AppState.ReconciliationDetail,
        proposalIndex: Int,
        candidateIndex: Int,
    ): P503AppState.ReconciliationSelection? {
        val selection = P503AppState.ReconciliationSelection(proposalIndex, candidateIndex)
        return if (reconciliationPairAt(state.proposals, selection) != null) selection else null
    }

    /**
     * The confirm refresh of the surface the detail returns to (spec section 2.5: `Linked` refreshes
     * the queue, the totals and the audit). The overview (entry B's target) has no queue to refresh;
     * a queue target is replaced by the freshly read page + totals, and its own scroll slot is
     * preserved so the return still lands on the same row.
     */
    private fun reconciliationRefreshedReturn(
        returnTo: ReconciliationBackTarget,
        refresh: P503AppState.ReconciliationQueueRefresh?,
    ): ReconciliationBackTarget {
        if (refresh == null) return returnTo
        val target = returnTo as? ReconciliationBackTarget.Queue ?: return returnTo
        return ReconciliationBackTarget.Queue(
            target.state.copy(
                rows = accountReconciliationPageRows(refresh.page),
                nextCursor = (refresh.page as? com.unifiedledger.application.P801AccountReconciliationPageResult.Success)?.page?.nextCursor,
                totals = (refresh.summary as? com.unifiedledger.application.P801AccountReconciliationSummaryResult.Success)?.totals.orEmpty(),
                rowsLoadFailed = refresh.page !is com.unifiedledger.application.P801AccountReconciliationPageResult.Success,
                summaryLoadFailed = refresh.summary !is com.unifiedledger.application.P801AccountReconciliationSummaryResult.Success,
                rowsLoading = false,
            ),
        )
    }

    /**
     * P8-06 batch b (D-343 section 3.7): one ACCEPTED account-page read lands whole. A first-page
     * read (cursor-less request — the open, a retry after a generation/catalog change) REPLACES
     * the row set and count; a continuation page appends its rows and replaces the count with the
     * snapshot's own exact total. The landed payload records its provenance (lease generation +
     * query catalog version), which the next continuation must still match. The page order is the
     * read's order (no re-sort), a typed failure keeps the rows/count/cursor (a catalog mismatch
     * resets the cursor so the retry reads the first page), a refused lease is the typed
     * Unavailable, an unwired graph is its own state and a stale-provenance read resets the cursor
     * — never an empty account.
     */
    private fun applyAccountFlowPage(
        state: P503AppState.AccountFlow,
        read: P806AccountPageRead,
    ): P503AppState.AccountFlow =
        when (read) {
            is P806AccountPageRead.Landed ->
                when (val result = read.result) {
                    is com.unifiedledger.application.P806SnapshotResult.Success -> {
                        val view = result.snapshot
                        val firstPage = read.capture.request.cursor == null
                        state.copy(
                            loadedRows = if (firstPage) view.page.rows else state.loadedRows + view.page.rows,
                            totalCount = view.totalCount,
                            nextCursor = view.page.nextCursor,
                            rowsLoading = false,
                            failure = null,
                            unwired = false,
                            loadedGeneration = read.capture.generation,
                            loadedCatalogVersion = read.capture.catalogVersion,
                        )
                    }
                    is com.unifiedledger.application.P806SnapshotResult.Failed ->
                        state.copy(
                            rowsLoading = false,
                            failure = result.failure,
                            nextCursor =
                                if (result.failure == com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch) {
                                    null
                                } else {
                                    state.nextCursor
                                },
                        )
                }
            is P806AccountPageRead.Refused ->
                state.copy(rowsLoading = false, failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable)
            is P806AccountPageRead.Unwired ->
                state.copy(rowsLoading = false, unwired = true)
            is P806AccountPageRead.StaleProvenance ->
                state.copy(rowsLoading = false, failure = read.failure, nextCursor = null)
        }

    /**
     * P8-06 batch 3 (D-362 1/2; spec sections 3.7/3.9/3.10.4): the report drilldown. Only its
     * designed events react: Close/Back return to the exact preserved overview (tab, report period
     * cursor, slot and the analysis page's scroll position kept; no read is issued), the page
     * request advances the single-flight marker + the host's newer token (a token not newer is
     * absorbed with all three request fields unchanged), the landing applies only while the
     * production landing decision ([p806DrilldownLandingDecision]) still accepts its request
     * identity, `SelectTransaction` opens a row's read-only detail carrying this whole surface as
     * the typed [TransactionDetailReturnTo.ReportDrilldown] return target (the sampled scroll rides
     * [P503AppState.ReportDrilldown.listScroll]), and `ListScrollRestored` consumes that slot once.
     * A monthly-cycle landing behind this carried-overview surface is APPLIED to it (the read-only
     * detail precedent). A budget landing is NOT applied here: `budgetEventAbsorbed` centrally
     * absorbs it for every carried-overview secondary surface whose
     * `carriedBudgetMonthOverview()` has no case (this state, AccountFlow and Search alike), and the
     * `BudgetMonthLanded` branch below is the same defensive dead branch the AccountFlow precedent
     * carries. The refresh family is absorbed. Every other event is absorbed by the central
     * guards; every pre-existing event stays unlisted (ISE, G-B). The page has zero write entries.
     */
    private fun reduceReportDrilldown(
        state: P503AppState.ReportDrilldown,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.CloseReportDrilldown -> state.returnToCalendar ?: state.overview
            // System back = CloseReportDrilldown semantics (the CloseTransactionDetail back bullet).
            P503UiEvent.Back -> state.returnToCalendar ?: state.overview
            is P503UiEvent.RequestReportDrilldownPage ->
                // Only a NEWER host token starts a read; an absorbed call leaves token, marker and
                // failure untouched (单飞 by token — a superseded landing can then never match).
                if (event.requestToken <= state.pageRequestToken) {
                    state
                } else {
                    state.copy(pageRequestToken = event.requestToken, rowsLoading = true, failure = null)
                }
            is P503UiEvent.ReportDrilldownPageLanded ->
                when (p806DrilldownLandingDecision(state, event.read, event.currentGeneration, event.currentCatalogVersion)) {
                    // A non-active/superseded/duplicated landing changes nothing.
                    P806DrilldownLandingDecision.STALE_TOKEN,
                    P806DrilldownLandingDecision.STALE_TARGET,
                    P806DrilldownLandingDecision.STALE_CURSOR,
                    P806DrilldownLandingDecision.STALE_LEDGER,
                    -> state
                    // The matching request's graph/catalog advanced: end only its loading, keep the
                    // old rows labelled as old context and reset the retry to the first page.
                    P806DrilldownLandingDecision.STALE_GENERATION ->
                        state.copy(
                            rowsLoading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable,
                            nextCursor = null,
                        )
                    P806DrilldownLandingDecision.CATALOG_ADVANCED ->
                        state.copy(
                            rowsLoading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch,
                            nextCursor = null,
                        )
                    // A continuation whose page set belongs to another world: the old cursor was never
                    // sent to the port. The rows stay; the marker stays so the host re-reads the
                    // first page with a new token, which replaces the set whole.
                    P806DrilldownLandingDecision.STALE_PROVENANCE ->
                        state.copy(rowsLoading = true, nextCursor = null)
                    // A matching active request answered a malformed payload — another ledger/window,
                    // or a Success claiming totalCount == 0 while its page carries rows: the payload
                    // is dropped whole and only this request ends, as a typed invalid state.
                    P806DrilldownLandingDecision.PAYLOAD_REJECTED ->
                        state.copy(
                            rowsLoading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.InvalidState,
                        )
                    P806DrilldownLandingDecision.ACCEPTED -> applyReportDrilldownPage(state, event.read)
                }
            // P8-06 batch 3: the drilldown row's read-only detail entry (the account-flow entry's
            // carried shape). Any in-flight page read's marker is dropped first, the sampled scroll
            // rides this surface's own restore slot, and the WHOLE surface is carried inside the
            // typed returnTo — so close returns the same page (rows/count/cursor/scroll preserved)
            // and issues no read. The sub-surface entries render none (detailSubSurfaceEntriesVisible).
            is P503UiEvent.SelectTransaction -> {
                val carried = if (state.rowsLoading) state.copy(rowsLoading = false) else state
                val carriedDrilldown = if (event.homeFlowScroll == null) carried else carried.copy(listScroll = event.homeFlowScroll)
                P503AppState.TransactionDetail(
                    overview = carriedDrilldown.overview,
                    // originTab 填法：该字段在详情路径无任何消费者（reducer 不读、详情屏不接收）；
                    // §2.4 只要求按入口所在 overview 的 selectedTab 合规填充 — 语义为零。
                    originTab = carriedDrilldown.overview.selectedTab,
                    transactionId = event.transactionId,
                    detail = event.result,
                    returnTo = TransactionDetailReturnTo.ReportDrilldown(carriedDrilldown),
                )
            }
            // This surface's own restore slot is consumed exactly once (the account-flow shape).
            P503UiEvent.ListScrollRestored ->
                if (state.listScroll == null) state else state.copy(listScroll = null)
            // 详情态同语义: the monthly cycle landing updates the carried overview in place; a typed
            // failure leaves into the READ failure with this overview preserved as the
            // monthlyOverview (the registered READ-loss residual, unchanged and not made reachable by
            // this batch's entries — the page has no write entry).
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                            // The carried calendar holds the same overview; keep its copy current so
                            // a day-detail close returns the updated month payload.
                            returnToCalendar =
                                state.returnToCalendar?.let { calendar ->
                                    calendar.copy(
                                        overview =
                                            calendar.overview.copy(
                                                monthlyActivity = result.activity,
                                                selectableMonths = event.selectableMonths,
                                                monthlyReloadRequired = false,
                                            ),
                                    )
                                },
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // DEFENSIVE DEAD BRANCH (the AccountFlow precedent): `budgetEventAbsorbed` absorbs a
            // budget landing for this state before dispatch (`carriedBudgetMonthOverview()` has no
            // ReportDrilldown case), so this branch is unreachable by construction and kept only so
            // the family stays closed here without changing the absorption table.
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            // The refresh family keeps the surface and its preserved overview as it was when the
            // surface opened (the account-flow absorb precedent; the fresh current state lands when
            // the user closes back to the overview).
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P8-06 batch 3: applies one ACCEPTED drilldown read. A first page replaces the row set whole; a
     * continuation appends its rows and replaces the count/cursor with the snapshot's own values. A
     * success records its provenance (lease generation + query catalog version) and the read instant
     * that the next continuation must match and the header may label. A typed failure keeps the
     * rows/count (fail-closed) and the cursor — except a catalog mismatch, which resets the cursor so
     * the retry reads the first page. A refused lease is the typed Unavailable; an unwired graph is
     * its own state; a stale-provenance read keeps the rows and clears the cursor while the host
     * re-reads the first page.
     */
    private fun applyReportDrilldownPage(
        state: P503AppState.ReportDrilldown,
        read: P806DrilldownPageRead,
    ): P503AppState.ReportDrilldown =
        when (read) {
            is P806DrilldownPageRead.Landed ->
                when (val result = read.result) {
                    is com.unifiedledger.application.P806SnapshotResult.Success -> {
                        val view = result.snapshot
                        val firstPage = read.request.cursor == null
                        state.copy(
                            loadedRows = if (firstPage) view.page.rows else state.loadedRows + view.page.rows,
                            totalCount = view.totalCount,
                            nextCursor = view.page.nextCursor,
                            rowsLoading = false,
                            failure = null,
                            unwired = false,
                            loadedGeneration = read.capture.generation,
                            loadedCatalogVersion = read.capture.catalogVersion,
                            landedAsOf = read.capture.asOf,
                        )
                    }
                    is com.unifiedledger.application.P806SnapshotResult.Failed ->
                        state.copy(
                            rowsLoading = false,
                            failure = result.failure,
                            nextCursor =
                                if (result.failure == com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch) {
                                    null
                                } else {
                                    state.nextCursor
                                },
                        )
                }
            is P806DrilldownPageRead.Refused ->
                state.copy(rowsLoading = false, failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable)
            is P806DrilldownPageRead.Unwired ->
                state.copy(rowsLoading = false, unwired = true)
            is P806DrilldownPageRead.StaleProvenance ->
                state.copy(rowsLoading = true, nextCursor = null)
        }

    /**
     * P8-06 batch 4 (D-362 1; spec sections 3.7/3.8/3.10): the monthly calendar. Only its designed
     * events react: Close/Back return the preserved overview (no read), a month selection moves ONLY
     * the calendar's own cursor, the host request advances the single-flight marker + its newer
     * token, and the landing applies only while [p806CalendarLandingDecision] still accepts its
     * identity. A day click opens the shared [P503AppState.ReportDrilldown] with the day's OWN
     * window and carries this calendar whole as its return target (the sampled scroll rides
     * [P503AppState.Calendar.listScroll]); `ListScrollRestored` consumes that slot once. A monthly
     * cycle landing is APPLIED to the carried overview (the read-only detail precedent); the budget
     * branch is the same defensive dead branch the drilldown carries. The refresh family is
     * absorbed. Every other event is absorbed by the central guards; every pre-existing event stays
     * unlisted (ISE, G-B). The page has zero write entries.
     */
    private fun reduceCalendar(
        state: P503AppState.Calendar,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.CloseCalendar -> state.overview
            // System back = CloseCalendar semantics.
            P503UiEvent.Back -> state.overview
            is P503UiEvent.SelectCalendarMonth ->
                // The calendar's OWN cursor only — never `SelectMonth`, never the overview's month.
                if (event.month == state.month) state else state.copy(month = event.month, failure = null)
            is P503UiEvent.RequestCalendarMonth ->
                if (event.requestToken <= state.requestToken) {
                    state
                } else {
                    state.copy(requestToken = event.requestToken, loading = true, failure = null)
                }
            is P503UiEvent.CalendarMonthLanded ->
                when (p806CalendarLandingDecision(state, event.read, event.currentGeneration, event.currentCatalogVersion)) {
                    // A late payload from an old token, another month or another ledger is dropped
                    // whole and starts no re-read.
                    P806CalendarLandingDecision.STALE_TOKEN,
                    P806CalendarLandingDecision.STALE_LEDGER,
                    P806CalendarLandingDecision.STALE_MONTH,
                    -> state
                    // The matching request's graph advanced: end only its loading, keep the last
                    // accepted month labelled as old context, and leave the retry to the user.
                    P806CalendarLandingDecision.STALE_GENERATION ->
                        state.copy(
                            loading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable,
                        )
                    P806CalendarLandingDecision.CATALOG_ADVANCED ->
                        state.copy(
                            loading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.CatalogVersionMismatch,
                        )
                    // A matched request answered with a payload that is not one consistent month
                    // snapshot: drop it whole, never render it as a partial calendar.
                    P806CalendarLandingDecision.PAYLOAD_REJECTED ->
                        state.copy(
                            loading = false,
                            failure = com.unifiedledger.application.P806SnapshotFailure.InvalidState,
                        )
                    P806CalendarLandingDecision.ACCEPTED -> applyCalendarMonth(state, event.read)
                }
            // P8-06 batch 4: a DAY click opens the shared detail page with the day's own window.
            // Any in-flight month read's marker is dropped, the sampled calendar scroll rides this
            // surface's own restore slot, and the WHOLE calendar is carried as the return target.
            is P503UiEvent.OpenReportDrilldown -> {
                if (event.target !is ReportDrilldownTarget.Day) {
                    state
                } else {
                    val carried =
                        state.copy(
                            loading = false,
                            listScroll = event.originCalendarScroll ?: state.listScroll,
                        )
                    P503AppState.ReportDrilldown(
                        overview = carried.overview,
                        target = event.target,
                        returnToCalendar = carried,
                    )
                }
            }
            P503UiEvent.ListScrollRestored ->
                if (state.listScroll == null) state else state.copy(listScroll = null)
            // 详情态同语义: a monthly cycle landing updates the carried overview in place.
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // DEFENSIVE DEAD BRANCH (the drilldown/AccountFlow precedent): `budgetEventAbsorbed`
            // absorbs a budget landing before dispatch, so this branch is unreachable by
            // construction and kept only so the family stays closed here.
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            // The refresh family keeps the surface and its preserved overview as it was.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P8-06 batch 4: applies one ACCEPTED calendar read. A success replaces the payload whole and
     * records its provenance + read instant; a typed failure keeps the previous payload visible
     * (labelled by its own month in the screen), the marker ends. A refused lease is the typed
     * Unavailable; an unwired graph is its own state.
     */
    private fun applyCalendarMonth(
        state: P503AppState.Calendar,
        read: P806CalendarRead,
    ): P503AppState.Calendar =
        when (read) {
            is P806CalendarRead.Landed ->
                when (val result = read.result) {
                    is com.unifiedledger.application.P806SnapshotResult.Success ->
                        state.copy(
                            month = result.snapshot.month,
                            loaded = result.snapshot,
                            loading = false,
                            failure = null,
                            unwired = false,
                            loadedGeneration = read.capture.generation,
                            loadedCatalogVersion = read.capture.catalogVersion,
                            landedAsOf = read.capture.asOf,
                        )
                    is com.unifiedledger.application.P806SnapshotResult.Failed ->
                        state.copy(loading = false, failure = result.failure)
                }
            is P806CalendarRead.Refused ->
                state.copy(loading = false, failure = com.unifiedledger.application.P806SnapshotFailure.Unavailable)
            is P806CalendarRead.Unwired ->
                state.copy(loading = false, unwired = true)
        }

    /**
     * P7-03.C (F9): the shifted month cursor, or `null` when no usable base month exists or the
     * shifted month would leave the frozen SelectMonth domain `[first transaction statistics
     * month, 本月]` (P703SPEC-10). The analysis region therefore moves the shared cursor under
     * exactly the same admission rule as `SelectMonth` and can never request a month the selector
     * will never offer; an out-of-domain shift is absorbed with zero state change.
     */
    private fun analysisMonthShiftTarget(
        state: P503AppState.OverviewEmpty,
        offset: Int,
    ): kotlinx.datetime.YearMonth? {
        if (offset == 0) return state.selectedMonth
        val base =
            state.selectedMonth ?: ledgerClock?.let { clock ->
                try {
                    MonthlyBuckets.currentMonth(clock)
                } catch (failure: Exception) {
                    // An unusable clock cannot resolve 本月 (R-Q06-4): absorb instead of guessing.
                    null
                }
            } ?: return null
        var shifted = base
        repeat(kotlin.math.abs(offset)) {
            shifted =
                if (offset > 0) {
                    shifted.plus(1, DateTimeUnit.MONTH)
                } else {
                    shifted.minus(1, DateTimeUnit.MONTH)
                }
        }
        return if (shifted in state.selectableMonths) shifted else null
    }

    /**
     * S4-5a (spec §12.2; D-S4-5a-1..4): the read-only lending-positions page. Back returns the exact
     * preserved overview (the pushed read-only page shape; the inline 返回 dispatches the same event).
     *
     * `RequestLendingPositions` starts the single-flight marker + the host's newer token (a not-newer
     * token is absorbed, so a duplicate request never re-reads). The landing applies only while its
     * token is still the ACTIVE request AND that read is still in flight, so a superseded or duplicated
     * payload is dropped whole. A `null` listing lands `failure` (or `unwired`) and NEVER an empty
     * listing — a failed read is not 「no position」 (fail-closed, G4).
     *
     * A monthly cycle landing is APPLIED to the carried overview (the search/budget-config/detail
     * precedent: the landing hop is state-ungated, so a month read issued before the page opened can
     * complete while it is open — the pre-fix shape would have been a reachable ISE), and the refresh
     * family keeps the surface and its preserved overview exactly as it opened (the calendar shape).
     * Every other event is absorbed by the central guards; every pre-existing event stays unlisted
     * (ISE, G-B). The page has zero write entries.
     */
    private fun reduceLendingPositions(
        state: P503AppState.LendingPositions,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // System back = the inline 返回: the exact preserved overview (tab/month/payload kept).
            P503UiEvent.Back -> state.overview
            is P503UiEvent.RequestLendingPositions ->
                if (event.requestToken <= state.requestToken) {
                    state
                } else {
                    state.copy(requestToken = event.requestToken, loading = true, failure = false, unwired = false)
                }
            is P503UiEvent.LendingPositionsLanded ->
                if (event.requestToken != state.requestToken || !state.loading) {
                    // A payload from an earlier open of the page, or a duplicate landing of the same
                    // request: dropped whole and no re-read is started.
                    state
                } else {
                    state.copy(
                        loading = false,
                        loaded = event.positions,
                        failure = event.positions == null && !event.unwired,
                        unwired = event.unwired,
                    )
                }
            // 详情态同语义: a monthly cycle landing updates the carried overview in place.
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // The refresh family keeps the surface and its preserved overview as it was.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * S4-5b (spec §12.3; D-S4-5b-1..4): the read-only merchant-accumulation page. Back returns the
     * exact preserved overview (the pushed read-only page shape; the inline 返回 dispatches the same
     * event).
     *
     * `SelectMerchantAccumulationMonth` moves ONLY the page's own cursor and DROPS the previous month's
     * payload whole, so a new month can never be presented with the old month's ranking — stale numbers
     * under a new label are worse than an honest LOADING face (fail-closed).
     * `RequestMerchantAccumulation` starts the single-flight marker + the host's newer token (a
     * not-newer token is absorbed, so a duplicate request never re-reads), and a landing applies only
     * while its token is still the ACTIVE request AND that read is still in flight — a superseded or
     * duplicated payload is dropped whole. A `null` payload lands `failure` (or `unwired`) and NEVER an
     * empty ranking: the N per-merchant reads are one all-or-nothing unit, so one failed merchant drops
     * the whole page (no partial ranking, no fabricated zero).
     *
     * A monthly cycle landing is APPLIED to the carried overview (the lending/calendar precedent: the
     * landing hop is state-ungated, so a month read issued before the page opened can complete while it
     * is open — the pre-fix shape would have been a reachable ISE), and the refresh family keeps the
     * surface and its preserved overview exactly as it opened. Every other event is absorbed by the
     * central guards; every pre-existing event stays unlisted (ISE, G-B). The page has zero write
     * entries.
     */
    private fun reduceMerchantAccumulation(
        state: P503AppState.MerchantAccumulation,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // System back = the inline 返回: the exact preserved overview (tab/month/payload kept).
            P503UiEvent.Back -> state.overview
            is P503UiEvent.SelectMerchantAccumulationMonth ->
                // The page's OWN cursor only — never `SelectMonth`, never the overview's month — and the
                // previous month's payload is dropped whole with it.
                if (event.month == state.month) {
                    state
                } else {
                    state.copy(month = event.month, loaded = null, loading = false, failure = null, unwired = false)
                }
            is P503UiEvent.RequestMerchantAccumulation ->
                if (event.requestToken <= state.requestToken) {
                    state
                } else {
                    state.copy(requestToken = event.requestToken, loading = true, failure = null, unwired = false)
                }
            is P503UiEvent.MerchantAccumulationLanded ->
                if (event.requestToken != state.requestToken || !state.loading) {
                    // A payload from an earlier request (another month, another open) or a duplicate
                    // landing of the same request: dropped whole and no re-read is started.
                    state
                } else {
                    state.copy(
                        loading = false,
                        loaded = event.rows,
                        // Fail-closed: a `null` payload is a FAILED read unless the graph bound no read
                        // at all — never a successful empty ranking, even when the host supplied no
                        // typed code (a not-Ready runtime).
                        failure =
                            when {
                                event.rows != null -> null
                                event.unwired -> null
                                else -> event.failure ?: com.unifiedledger.application.TagMerchantFilterFailureCode.FILTER_UNAVAILABLE
                            },
                        unwired = event.unwired,
                    )
                }
            // 详情态同语义: a monthly cycle landing updates the carried overview in place.
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // The refresh family keeps the surface and its preserved overview as it was.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the read-only 标签 / 商家 browse page. Back returns
     * the exact preserved overview (the pushed read-only page shape; the inline 返回 dispatches the same
     * event).
     *
     * `RetryBrowse` starts the single-flight marker + the host's newer token (a not-newer token is
     * absorbed, so a duplicate request never re-reads), and a landing applies only while its token is
     * still the ACTIVE request AND that read is still in flight — a superseded or duplicated payload is
     * dropped whole. A `null` payload lands `failure` (or `unwired`) and NEVER an empty list: a failed
     * read is never presented as 「还没有标签」 / 「还没有商家」.
     *
     * A monthly cycle landing is APPLIED to the carried overview (the lending/merchant precedent: the
     * landing hop is state-ungated, so a month read issued before the page opened can complete while it
     * is open — without this branch that would be a reachable ISE), and the refresh family keeps the
     * surface and its preserved overview exactly as it opened. Every other pre-existing event stays
     * unlisted (ISE, G-B). The page has zero write entries.
     */
    private fun reduceBrowse(
        state: P503AppState.Browse,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // System back = the inline 返回: the exact preserved overview (tab/month/payload kept).
            P503UiEvent.Back -> state.overview
            is P503UiEvent.RetryBrowse ->
                if (event.requestToken <= state.requestToken) {
                    state
                } else {
                    state.copy(requestToken = event.requestToken, loading = true, failure = false, unwired = false)
                }
            is P503UiEvent.LandBrowse ->
                if (event.requestToken != state.requestToken || !state.loading) {
                    // A payload from an earlier request (a previous open included) or a duplicate
                    // landing of the same request: dropped whole and no re-read is started.
                    state
                } else {
                    state.copy(
                        loading = false,
                        loaded = event.options,
                        // Fail-closed: a `null` payload is a FAILED read unless the graph bound no read
                        // at all — never a successful empty list, even when the host supplied no
                        // failure flag (a not-Ready runtime).
                        failure = event.options == null && !event.unwired,
                        unwired = event.unwired,
                    )
                }
            // 详情态同语义: a monthly cycle landing updates the carried overview in place.
            is P503UiEvent.MonthlyActivityResult ->
                when (val result = event.result) {
                    is com.unifiedledger.application.MonthlyActivityResult.Success ->
                        state.copy(
                            overview =
                                state.overview.copy(
                                    monthlyActivity = result.activity,
                                    selectableMonths = event.selectableMonths,
                                    monthlyReloadRequired = false,
                                ),
                        )
                    com.unifiedledger.application.MonthlyActivityResult.InvalidState,
                    com.unifiedledger.application.MonthlyActivityResult.Unavailable,
                    -> P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ, monthlyOverview = state.overview)
                }
            // The refresh family keeps the surface and its preserved overview as it was.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P7-04.C: applies one pick pipeline result on the overview (table 6.2a). The session summary
     * always replaces the previous one. The re-read rows are adopted WHENEVER the event carries
     * them, INCLUDING a typed failure: a batch that fails part-way keeps every record it already
     * committed, so dropping the fresh rows would leave the failure copy "已成功的记录保留" with
     * no rows behind it (DEF-IMPORT-ENOSPC-CRASH-01, D-276 item 2; the failure family's
     * mid-batch member is `StorageUnavailable`). Adopting fresh rows also drops every selection
     * whose row is gone, so a superseded checklist can never survive as an invisible selection.
     * A failure event whose re-read ALSO failed keeps the previous list (F1 保留旧载荷) and shows
     * the failure banner; a successful intake whose re-read failed keeps the previous rows and
     * shows the typed read-failure banner.
     *
     * P7-04 D-4 (B4 接治落地读有界, spec
     * `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md`): that re-read is ONE bounded page,
     * so a `Rows` landing also lands the page's keyset cursor (the 加载更多 resume point) and an
     * `Unavailable` landing keeps the previous cursor BESIDE the previous rows — resetting it would
     * restart the list from page one over the same stale rows. The landed page also narrows the
     * selection filter below: a selection whose row sits on a not-yet-loaded page is dropped with
     * the same rule that drops a vanished row, because an invisible selection could not be unchecked.
     *
     * D-322 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md` D-2): the event's
     * duplicate-group count lands UNCONDITIONALLY — the event always describes the NEWEST session
     * (the count was read in the landing lease right after that intake committed), so the page's
     * `Unavailable` branch governs only the rows/cursor F1 retention and NEVER resurrects the
     * previous session's count. A real `0` is the SQL COUNT(*) true zero of a session without a
     * duplicate group; `null` is "no reading" (a failed count read or the lease-failure path) and
     * only ever falls back to the legacy loaded-rows enumeration — it NEVER reads as zero. Append
     * and refresh land through the existing `view.copy`, which preserves this field untouched.
     *
     * ANY intake result landing also closes an open group disposition page (P704C-SPEC-08: the page's
     * session handle is superseded by the new pick even on a failed pipeline — the old handle's page
     * must not coexist with the new session summary).
     */
    private fun reduceImportFileIntakeResult(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportFileIntakeResult,
    ): P503AppState {
        val view = state.importReview ?: ImportReviewView()
        val outcome = event.session.outcome
        val success =
            outcome is ImportIntakePipelineOutcome.Intaken &&
                outcome.outcome !is com.unifiedledger.application.ImportFileIntakeOutcome.Rejected
        val rowsResult = event.rows
        // D-372 batch 5: while the user is looking at ONE opened session, a fresh pick's
        // landing rows belong to the new session, not to it. The filter is only ever left by the
        // explicit 切回全部, so the visible rows, cursor and selection stay exactly as they were; the
        // landing still reports the new pick through the session summary, its drafts and its
        // duplicate-group count.
        val filteredToOpenSession = view.openSessionInputRef != null
        val nextRows =
            if (filteredToOpenSession) {
                view.rows
            } else {
                when (rowsResult) {
                    is com.unifiedledger.application.ImportReviewRowsResult.Rows -> rowsResult.rows
                    com.unifiedledger.application.ImportReviewRowsResult.Unavailable -> view.rows
                }
            }
        // P7-04 D-4 (B4 接治落地读有界): the landing re-read is ONE page, so its cursor rides in the
        // event. A failed page read keeps the PREVIOUS cursor — clearing it would make 加载更多
        // restart from page one while the previous rows are still on screen.
        val nextAfterCandidateId =
            if (filteredToOpenSession) {
                view.nextAfterCandidateId
            } else {
                when (rowsResult) {
                    is com.unifiedledger.application.ImportReviewRowsResult.Rows -> event.nextAfterCandidateId
                    com.unifiedledger.application.ImportReviewRowsResult.Unavailable -> view.nextAfterCandidateId
                }
            }
        // D-372 batch 2c: the landed rows seed the default selection for THIS pick session only —
        // page by page, with the authoritative duplicate status overriding the session's initial
        // `selected` fact and every explicit user toggle preserved. A failed page read keeps the
        // previous rows, cursor and selection untouched.
        val nextSeedingSessionInputRef =
            when {
                filteredToOpenSession -> view.seedingSessionInputRef
                rowsResult is com.unifiedledger.application.ImportReviewRowsResult.Rows -> event.session.inputRef
                else -> view.seedingSessionInputRef
            }
        val retainedSelection =
            if (!filteredToOpenSession && rowsResult is com.unifiedledger.application.ImportReviewRowsResult.Rows) {
                reseedImportReviewSelection(view, nextRows, event.session.inputRef, onlyExpenseAndIncome = state.higImportFilterActive())
            } else {
                view.selectedCandidateIds
            }
        val notice =
            when {
                !success -> ImportReviewNotice.IntakeFailed(event.session.outcome)
                // A failed landing read only describes the list the filter is not showing, so it is
                // not this view's banner.
                filteredToOpenSession -> null
                rowsResult is com.unifiedledger.application.ImportReviewRowsResult.Unavailable -> ImportReviewNotice.ReviewReadFailed
                else -> null
            }
        // P8-04 i3b (D-18/D-19/D-7/D-017): the accepted self-entry records' session display
        // data lands beside the session summary. The prefill seeds the decision drafts —
        // INITIAL VALUES only (D-017: matching never decides, the user's edit always wins),
        // so an existing draft for the candidate is NEVER overwritten (putIfAbsent
        // semantics). The basis and the note ride their own session-memory maps for the
        // detail's read-only areas; all three die with the session like the drafts.
        val landedOutcome = (outcome as? ImportIntakePipelineOutcome.Intaken)?.outcome
        val landedRecords =
            when (landedOutcome) {
                is com.unifiedledger.application.ImportFileIntakeOutcome.Accepted -> landedOutcome.records
                is com.unifiedledger.application.ImportFileIntakeOutcome.NoChangeAll -> landedOutcome.records
                else -> emptyList()
            }
        val acceptedById =
            landedRecords
                .filter { it.disposition == com.unifiedledger.application.ImportIntakeRecordDisposition.INTAKE_ACCEPTED && it.candidateId != null }
                .associateBy { it.candidateId!! }
        val seededDrafts =
            acceptedById.entries
                .filter { it.value.selfEntryPrefill != null && it.key !in view.decisionDrafts }
                .associate { entry ->
                    val prefill = entry.value.selfEntryPrefill!!
                    entry.key to
                        ImportDecisionDraft(
                            categoryId = prefill.categoryId,
                            fundingAccountId = prefill.fundingAccountId,
                            fromAccountId = prefill.fromAccountId,
                            toAccountId = prefill.toAccountId,
                        )
                }
        val seededBases =
            acceptedById.entries
                .mapNotNull { (candidateId, record) -> record.matchBasis?.let { basis -> candidateId to basis } }
                .toMap()
        val seededNotes =
            acceptedById.entries
                .mapNotNull { (candidateId, record) -> record.noteText?.let { note -> candidateId to note } }
                .toMap()
        return state.copy(
            // D-376 batch 3A: a fresh intake supersedes any prior completion summary; the host
            // starts the new session's steps from scratch. Review B2: the per-session HIG facts
            // are cleared here too, so a landing that precedes the host's begin event can never
            // leave the previous session's links/format behind.
            higImportCompletion = null,
            higAccountLinks = emptyList(),
            higAccountLinkLoading = false,
            higAccountLinkUnlinkedCount = 0,
            higAccountLinksLoaded = false,
            higAccountLinkLoadFailed = false,
            higPendingAccountLinkKey = null,
            higSessionFormatId = null,
            importReview =
                view.copy(
                    rows = nextRows,
                    nextAfterCandidateId = nextAfterCandidateId,
                    totalCount = if (filteredToOpenSession) view.totalCount else event.totalCount ?: view.totalCount,
                    selectedCandidateIds = retainedSelection,
                    seedingSessionInputRef = nextSeedingSessionInputRef,
                    decisionDrafts = view.decisionDrafts + seededDrafts,
                    sessionMatchBases = seededBases,
                    sessionNotes = seededNotes,
                    lastIntakeSession = event.session,
                    // D-322 D-2: the newest session's count lands here UNCONDITIONALLY — on either
                    // page branch — because the count was read in the landing lease post-commit and
                    // describes the just-committed session; a null never masquerades as zero.
                    currentSessionDuplicateGroupCount = event.currentSessionDuplicateGroupCount,
                    // D-372 batch 5: a landing that REPLACES the list is a scope transition too (the
                    // list is now the new pick's), so pages captured for the previous list — a
                    // continuation read included — are absorbed instead of overwriting or extending
                    // the new one. A filtered view keeps its rows, so its epoch stays put.
                    sessionScopeEpoch =
                        if (!filteredToOpenSession && rowsResult is com.unifiedledger.application.ImportReviewRowsResult.Rows) {
                            view.sessionScopeEpoch + 1L
                        } else {
                            view.sessionScopeEpoch
                        },
                    notice = notice,
                    groupDisposition = null,
                ),
        )
    }

    /**
     * D-376 batch 3A: the toggle updates the flag and prunes only the loaded, excluded selection.
     * Review M4: it also advances the session scope epoch, so a filtered page read already in
     * flight under the previous projection is dropped instead of landing its stale window on the
     * newly toggled list (the host re-reads the first page right after the dispatch).
     */
    private fun reduceToggleImportOnlyExpenseAndIncome(
        state: P503AppState.OverviewEmpty,
        enabled: Boolean,
    ): P503AppState {
        val view = state.importReview ?: return state.copy(importOnlyExpenseAndIncome = enabled)
        val bumpedEpoch = view.sessionScopeEpoch + 1L
        val clearedAll =
            view.copy(
                importAllRequested = false,
                importAllInProgress = false,
                importAllLoadedCount = 0,
                importAllCapReached = false,
            )
        if (!enabled) {
            return state.copy(
                importOnlyExpenseAndIncome = false,
                importReview = clearedAll.copy(sessionScopeEpoch = bumpedEpoch),
            )
        }
        val loadedById = view.rows.associateBy { it.candidateId }
        // A candidate not on screen cannot be judged; its selection survives (a later page's
        // reseed applies the exact rule). The touched-id memory is deliberately preserved so a
        // later unfilter/re-filter cycle never reclassifies the user's own toggles.
        val retained =
            view.selectedCandidateIds.filterTo(mutableSetOf()) { candidateId ->
                loadedById[candidateId]?.let(::importExpenseAndIncomeFilterIncludes) ?: true
            }
        return state.copy(
            importOnlyExpenseAndIncome = true,
            importReview =
                clearedAll.copy(
                    selectedCandidateIds = retained,
                    sessionScopeEpoch = bumpedEpoch,
                ),
        )
    }

    /**
     * Review B2: starts a new HIG intake session. Dispatched by the host BEFORE it reads the
     * session's account links, so this is the one transition that makes "tracked scope" equal to
     * the new `inputRef` and advances the epoch. A second import in one process therefore replaces
     * (never inherits) the first one's scope, and its `HigAccountLinksLoaded(newRef)` and
     * session-page landings are always accepted.
     */
    private fun reduceHigBeginImportSession(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigBeginImportSession,
    ): P503AppState {
        if (event.inputRef.isEmpty()) return state
        val view = state.importReview ?: ImportReviewView()
        // The landed rows belong to this session when the intake landing already seeded them (or
        // when the user resumes the last intake from ENTRY); otherwise they are the PREVIOUS
        // session's page and must be dropped. This keeps the one-tap 继续上次导入 view intact while
        // still guaranteeing a second import never sees the first session's rows.
        val rowsBelongToSession = view.seedingSessionInputRef == event.inputRef
        return state.copy(
            higSessionFormatId = event.formatId,
            higImportCompletion = null,
            higAccountLinks = emptyList(),
            higAccountLinkLoading = false,
            higAccountLinkUnlinkedCount = 0,
            higAccountLinksLoaded = false,
            higAccountLinkLoadFailed = false,
            higPendingAccountLinkKey = null,
            higPendingAccountCreateSlot = null,
            higPendingAccountCreateCandidateIds = emptySet(),
            importReview =
                view.copy(
                    rows = if (rowsBelongToSession) view.rows else emptyList(),
                    nextAfterCandidateId = if (rowsBelongToSession) view.nextAfterCandidateId else null,
                    totalCount = if (rowsBelongToSession) view.totalCount else null,
                    selectedCandidateIds = if (rowsBelongToSession) view.selectedCandidateIds else emptySet(),
                    userTouchedCandidateIds = if (rowsBelongToSession) view.userTouchedCandidateIds else emptySet(),
                    seedingSessionInputRef = if (rowsBelongToSession) view.seedingSessionInputRef else null,
                    notice = if (rowsBelongToSession) view.notice else null,
                    groupDisposition = if (rowsBelongToSession) view.groupDisposition else null,
                    importAllRequested = false,
                    importAllInProgress = false,
                    importAllLoadedCount = 0,
                    importAllCapReached = false,
                    openSessionInputRef = event.inputRef,
                    // Every scope entry advances the epoch (the A→B→A rule).
                    sessionScopeEpoch = view.sessionScopeEpoch + 1L,
                ),
        )
    }

    /**
     * Review B2: ends the HIG session scope at the ENTRY boundary (Back out of PREVIEW /
     * ACCOUNT_LINK, or opening the surface fresh). The tracked ref is cleared and the epoch
     * advanced, so an abandoned session's in-flight page cannot land on the next intake; the
     * HIG-only per-session fields go with it.
     */
    private fun clearHigImportSessionScope(state: P503AppState.OverviewEmpty): P503AppState {
        val view = state.importReview
        val clearedView =
            view?.copy(
                // The rows/cursor/selection stay so 继续上次导入 can re-enter the same page, but the
                // tracked ref is dropped and the epoch advanced: the next intake is a fresh scope.
                // A transient banner belongs to the ended scope and never survives ENTRY.
                notice = null,
                importAllRequested = false,
                importAllInProgress = false,
                importAllLoadedCount = 0,
                importAllCapReached = false,
                openSessionInputRef = null,
                sessionScopeEpoch =
                    if (view.openSessionInputRef == null) view.sessionScopeEpoch else view.sessionScopeEpoch + 1L,
            )
        return state.copy(
            higImportCompletion = null,
            higAccountLinks = emptyList(),
            higAccountLinkLoading = false,
            higAccountLinkUnlinkedCount = 0,
            higAccountLinksLoaded = false,
            higAccountLinkLoadFailed = false,
            higPendingAccountLinkKey = null,
            higPendingAccountCreateSlot = null,
            higPendingAccountCreateCandidateIds = emptySet(),
            higSessionFormatId = null,
            importReview = clearedView,
        )
    }

    /** D-376 batch 3A: one step transition; entering ACCOUNT_LINK starts the loading marker. */
    private fun reduceSetHigImportStage(
        state: P503AppState.OverviewEmpty,
        stage: HigImportStage,
    ): P503AppState =
        if (stage == HigImportStage.ENTRY) {
            clearHigImportSessionScope(state.copy(higImportStage = HigImportStage.ENTRY))
        } else {
            state.copy(
                higImportStage = stage,
                // A2: only a fresh ACCOUNT_LINK (nothing loaded yet) shows 正在识别账户……; returning
                // from Step 2 with data already loaded keeps the marker off.
                higAccountLinkLoading = stage == HigImportStage.ACCOUNT_LINK && !state.higAccountLinksLoaded,
                // A fresh ACCOUNT_LINK read clears the previous failure until it lands again.
                higAccountLinkLoadFailed = if (stage == HigImportStage.ACCOUNT_LINK) false else state.higAccountLinkLoadFailed,
            )
        }

    /**
     * D-376 batch 3A: the account-link landing, absorbed when it names another session.
     * Review B1/B3: it carries the real session [formatId] and the read's failure flag, so the
     * step can distinguish "failed" from "genuinely empty" and the mapping writes never derive a
     * format from page-1 rows.
     */
    private fun reduceHigAccountLinksLoaded(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigAccountLinksLoaded,
    ): P503AppState {
        // Review B2: an abandoned landing must not resurrect the scope after the user returned to
        // ENTRY (the step that owns the read is no longer on screen).
        if (state.higImportStage == HigImportStage.ENTRY) return state
        val view = state.importReview
        val trackedRef = view?.openSessionInputRef ?: view?.lastIntakeSession?.inputRef
        if (trackedRef != null && trackedRef != event.inputRef) return state
        return state.copy(
            higAccountLinks = if (event.loadFailed) emptyList() else event.links,
            higAccountLinkLoading = false,
            higAccountLinkUnlinkedCount = if (event.loadFailed) 0 else event.unlinkedRowCount,
            higAccountLinksLoaded = true,
            higAccountLinkLoadFailed = event.loadFailed,
            higSessionFormatId = event.formatId ?: state.higSessionFormatId,
            // D-376 batch 3A: the HIG list reads THE session's page, so the view must name it as
            // the tracked scope or its landing would be absorbed as another scope's read. P8
            // never runs these steps, so its whole-ledger view is untouched.
            importReview = view?.copy(openSessionInputRef = event.inputRef) ?: view,
        )
    }

    /** D-376 batch 3A: one in-memory key -> account choice. */
    private fun reduceHigLinkAccountKeyToLocal(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigLinkAccountKeyToLocal,
    ): P503AppState =
        state.copy(
            higAccountLinks =
                state.higAccountLinks.map { link ->
                    if (link.accountLinkKey == event.accountLinkKey) link.copy(mappedAccountId = event.accountId) else link
                },
            // A mapping landing for the pending 「新建账户」 key resolves that intent.
            higPendingAccountLinkKey = state.higPendingAccountLinkKey?.takeIf { it != event.accountLinkKey },
        )

    /** D-376 batch 3A: one inline category edit on the preview. */
    private fun reduceHigInlineUpdateCategory(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigInlineUpdateCategory,
    ): P503AppState.OverviewEmpty = reduceHigBulkUpdateCategory(state, setOf(event.candidateId), event.categoryId)

    /** A1: one in-session funding-account choice (draft only, never the persistent mapping table). */
    private fun reduceHigInlineUpdateFundingAccount(
        state: P503AppState.OverviewEmpty,
        candidateId: ImportCandidateId,
        accountId: AccountId,
    ): P503AppState.OverviewEmpty = reduceHigBulkUpdateImportAccount(state, setOf(candidateId), ImportAccountSlot.Funding, accountId)

    /** A1: applies one funding account to the given session candidates' drafts only. */
    private fun reduceHigBulkUpdateFundingAccount(
        state: P503AppState.OverviewEmpty,
        candidateIds: Set<ImportCandidateId>,
        accountId: AccountId,
    ): P503AppState.OverviewEmpty = reduceHigBulkUpdateImportAccount(state, candidateIds, ImportAccountSlot.Funding, accountId)

    /** A1: one inline account choice on the row's REAL slot (draft only). */
    private fun reduceHigInlineUpdateImportAccount(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigInlineUpdateImportAccount,
    ): P503AppState.OverviewEmpty = reduceHigBulkUpdateImportAccount(state, setOf(event.candidateId), event.slot, event.accountId)

    /** A1: applies one account to the given slot of the given candidates' drafts only. */
    private fun reduceHigBulkUpdateImportAccount(
        state: P503AppState,
        candidateIds: Set<ImportCandidateId>,
        slot: ImportAccountSlot,
        accountId: AccountId,
    ): P503AppState {
        if (candidateIds.isEmpty()) return state
        val overview =
            when (state) {
                is P503AppState.OverviewEmpty -> state
                is P503AppState.ImportBatchConfirm -> state.overview
                else -> return state
            }
        return reduceHigBulkUpdateImportAccount(overview, candidateIds, slot, accountId)
    }

    private fun reduceHigBulkUpdateImportAccount(
        state: P503AppState.OverviewEmpty,
        candidateIds: Set<ImportCandidateId>,
        slot: ImportAccountSlot,
        accountId: AccountId,
    ): P503AppState.OverviewEmpty {
        if (candidateIds.isEmpty()) return state
        val view = state.importReview ?: return state
        val updated = LinkedHashMap(view.decisionDrafts)
        for (candidateId in candidateIds) {
            updated[candidateId] = slot.writeTo(updated[candidateId] ?: ImportDecisionDraft(), accountId)
        }
        return state.copy(
            importReview =
                view.copy(
                    decisionDrafts = updated,
                    userEditedDraftCandidateIds = view.userEditedDraftCandidateIds + candidateIds,
                    userTouchedCandidateIds = view.userTouchedCandidateIds + candidateIds,
                ),
        )
    }

    /** A1: one category applied to a direction-isolated candidate set (draft only). */
    private fun reduceHigBulkUpdateCategory(
        state: P503AppState,
        candidateIds: Set<ImportCandidateId>,
        categoryId: CategoryId,
    ): P503AppState {
        if (candidateIds.isEmpty()) return state
        val overview =
            when (state) {
                is P503AppState.OverviewEmpty -> state
                is P503AppState.ImportBatchConfirm -> state.overview
                else -> return state
            }
        return reduceHigBulkUpdateCategory(overview, candidateIds, categoryId)
    }

    private fun reduceHigBulkUpdateCategory(
        state: P503AppState.OverviewEmpty,
        candidateIds: Set<ImportCandidateId>,
        categoryId: CategoryId,
    ): P503AppState.OverviewEmpty {
        if (candidateIds.isEmpty()) return state
        val view = state.importReview ?: return state
        val updated = LinkedHashMap(view.decisionDrafts)
        for (candidateId in candidateIds) {
            updated[candidateId] = (updated[candidateId] ?: ImportDecisionDraft()).copy(categoryId = categoryId)
        }
        return state.copy(
            importReview =
                view.copy(
                    decisionDrafts = updated,
                    userEditedDraftCandidateIds = view.userEditedDraftCandidateIds + candidateIds,
                    userTouchedCandidateIds = view.userTouchedCandidateIds + candidateIds,
                ),
        )
    }

    /** A1: Step 2/3 的「＋ 新建账户」成功后把新账户写进对应槽位并清空预置意图。 */
    private fun reduceHigImportAccountCreated(
        state: P503AppState.OverviewEmpty,
        accountId: AccountId,
        accountKind: AccountKind? = null,
    ): P503AppState.OverviewEmpty {
        val slot = state.higPendingAccountCreateSlot ?: return state
        val createdKind = accountKind ?: resolveHigCreatedAccountKind(state, accountId)
        if (createdKind != null && createdKind != slot.accountKind) {
            // A1: 防御性校验：新建账户类型与槽位不匹配时绝不自动填入草稿，只清理预置并提示。
            return state.copy(
                higPendingAccountCreateSlot = null,
                higPendingAccountCreateCandidateIds = emptySet(),
                catalogNotice = CatalogNotice(HIG_ACCOUNT_KIND_MISMATCH_NOTICE, error = true),
            )
        }
        val targetIds = state.higPendingAccountCreateCandidateIds
        val applied = reduceHigBulkUpdateImportAccount(state, targetIds, slot, accountId)
        return applied.copy(
            higPendingAccountCreateSlot = null,
            higPendingAccountCreateCandidateIds = emptySet(),
        )
    }

    /** A1: enters the load-remaining-pages mode with progress feedback. */
    private fun reduceHigRequestImportAll(state: P503AppState.OverviewEmpty): P503AppState {
        val view = state.importReview ?: return state
        if (view.importAllInProgress) return state
        return state.copy(
            importReview =
                view.copy(
                    importAllRequested = true,
                    importAllInProgress = true,
                    importAllLoadedCount = view.rows.size,
                    importAllCapReached = false,
                ),
        )
    }

    private fun reduceHigImportAllProgress(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigImportAllProgress,
    ): P503AppState.OverviewEmpty {
        val view = state.importReview ?: return state
        if (!view.importAllInProgress) return state
        // A1: 旧轮次的进度事件直接忽略，避免串改新范围/新筛选的进度数字。
        if (event.scopeEpoch != null && event.scopeEpoch != view.sessionScopeEpoch) return state
        return state.copy(
            importReview =
                view.copy(
                    importAllLoadedCount = event.loadedCount,
                    totalCount = event.totalCount ?: view.totalCount,
                ),
        )
    }

    /**
     * A1: the remaining pages of the current filter landed. Replaces rows with the complete
     * window, selects every importable row, and clears the loading mode; a failed read keeps the
     * current rows and surfaces the retryable banner.
     */
    private fun reduceHigImportAllPagesLanded(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.HigImportAllPagesLanded,
    ): P503AppState.OverviewEmpty {
        val view = state.importReview ?: return state
        if (!view.importAllInProgress && !view.importAllRequested) return state
        if (!event.scope.admits(view, event.scopeEpoch)) return state
        if (event.loadFailed) {
            return state.copy(
                importReview =
                    view.copy(
                        notice = ImportReviewNotice.ReviewReadFailed,
                        importAllRequested = false,
                        importAllInProgress = false,
                        importAllLoadedCount = 0,
                        importAllCapReached = false,
                    ),
            )
        }
        val selected = importAllSelectedCandidateIds(event.rows, state.higImportFilterActive())
        return state.copy(
            importReview =
                view.copy(
                    rows = event.rows,
                    notice = null,
                    nextAfterCandidateId = event.nextAfterCandidateId,
                    totalCount = event.totalCount ?: view.totalCount,
                    selectedCandidateIds = selected,
                    userTouchedCandidateIds = view.userTouchedCandidateIds + selected,
                    importAllRequested = false,
                    importAllInProgress = false,
                    importAllLoadedCount = 0,
                    importAllCapReached = event.capReached,
                ),
        )
    }

    /** D-376 batch 3A: select-all only over the loaded, currently selectable rows. */
    private fun reduceHigSelectAllImportCandidates(
        state: P503AppState.OverviewEmpty,
        selectAll: Boolean,
    ): P503AppState {
        val view = state.importReview ?: return state
        val eligible =
            importReviewImportableRows(view.rows, state.higImportFilterActive()).map { it.candidateId }.toSet()
        val selected =
            if (selectAll) {
                view.selectedCandidateIds + eligible
            } else {
                view.selectedCandidateIds - eligible
            }
        return state.copy(
            importReview =
                view.copy(
                    selectedCandidateIds = selected,
                    userTouchedCandidateIds = view.userTouchedCandidateIds + eligible,
                    importAllRequested =
                        if (selectAll && view.nextAfterCandidateId != null) {
                            true
                        } else if (!selectAll) {
                            false
                        } else {
                            view.importAllRequested
                        },
                    importAllInProgress = if (!selectAll) false else view.importAllInProgress,
                ),
        )
    }

    /** D-376 batch 3A: 「查看已导入月份」 moves the shared cursor inside the selectable domain. */
    private fun reduceHigViewImportedMonthFromCompletion(
        state: P503AppState.OverviewEmpty,
        month: String,
    ): P503AppState {
        val parts = month.split('-')
        val year = parts.getOrNull(0)?.toIntOrNull()
        val monthNumber = parts.getOrNull(1)?.toIntOrNull()
        if (parts.size != 2 || year == null || monthNumber == null || monthNumber !in 1..12) return state
        val target = kotlinx.datetime.YearMonth(year, monthNumber)
        if (target !in state.selectableMonths) return state
        return state.copy(
            selectedMonth = target,
            selectedTab = P503Tab.HOME,
            importSurface = false,
            higImportCompletion = null,
        )
    }

    /**
     * D-376 batch 2: the host's prefill landing. It only reaches the IMPORT list's drafts; a
     * landing computed for another session is absorbed (both null = the whole-ledger view, which
     * matches only a whole-ledger view), and a candidate the user already touched is skipped so the
     * prefill can never undo an edit.
     */
    private fun reduceApplyImportPreviewPrefill(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ApplyImportPreviewPrefill,
    ): P503AppState {
        val view = state.importReview ?: return state
        // D-376 batch 3A: the HIG steps read the session by its intake handle without switching
        // the list into the management filter, so a null [ImportReviewView.openSessionInputRef]
        // also matches the LAST intake. A filtered view still matches only its exact session.
        val tracksSession =
            event.inputRef == view.openSessionInputRef ||
                (view.openSessionInputRef == null && event.inputRef == view.lastIntakeSession?.inputRef)
        if (!tracksSession) return state
        val merged = LinkedHashMap(view.decisionDrafts)
        var changed = false
        for ((candidateId, incoming) in event.drafts) {
            // N-1: only a HAND-EDITED draft is protected. A mere selection toggle
            // (userTouchedCandidateIds) still receives the generated preview fields.
            if (candidateId in view.userEditedDraftCandidateIds) continue
            // The event's sketch was projected from the drafts at READ time; a field the user
            // filled while the read was in flight wins over the older sketch.
            val mergedDraft = mergeImportDrafts(view.decisionDrafts[candidateId], incoming)
            if (mergedDraft != view.decisionDrafts[candidateId]) {
                merged[candidateId] = mergedDraft
                changed = true
            }
        }
        if (!changed) return state
        return state.copy(importReview = view.copy(decisionDrafts = merged))
    }

    /**
     * P7-04.C: the review-list read result (table 6.2a). Success replaces the rows and clears the
     * banner; a typed failure keeps the previous successful list and surfaces the explicit
     * failure banner (读失败不篡改， F1). A first-ever failure still materializes the projection so
     * the banner has a place to live — the screen never renders a bare empty list next to a
     * failure notice.
     */
    private fun reduceImportReviewResult(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportReviewResult,
    ): P503AppState {
        val view = state.importReview ?: ImportReviewView()
        // D-372 batch 5: a page read under another scope (the user opened a session, or 切回全部,
        // while it was in flight) is absorbed. Landing it would put another session's rows — or the
        // whole ledger's — behind a filter that says otherwise. The EPOCH matters as much as the
        // scope: in the A→B→A race the second A compares equal to the abandoned first one, so a page
        // captured under the first A must still be dropped instead of overwriting the new A.
        if (!event.scope.admits(view, event.scopeEpoch)) return state
        return when (val result = event.result) {
            is com.unifiedledger.application.ImportReviewRowsResult.Rows ->
                state.copy(
                    importReview =
                        view.copy(
                            rows = result.rows,
                            notice = null,
                            nextAfterCandidateId = event.nextAfterCandidateId,
                            totalCount = event.totalCount ?: view.totalCount,
                            importAllRequested = false,
                            importAllInProgress = false,
                            importAllLoadedCount = 0,
                            importAllCapReached = false,
                            // D-372 batch 2c: a successful refresh keeps the user's edits and
                            // re-applies the authoritative default only to untouched rows of the
                            // current session; an explicit deselection is never re-selected.
                            selectedCandidateIds =
                                reseedImportReviewSelection(view, result.rows, view.seedingSessionInputRef, onlyExpenseAndIncome = state.higImportFilterActive()),
                        ),
                )
            com.unifiedledger.application.ImportReviewRowsResult.Unavailable -> {
                // D-329 diagnostic: the ReviewReadFailed banner's landing arm — the
                // presentation-side signal the rig samples for the closed round.
                StartupTrace.emit("group.event kind=Unavailable")
                state.copy(importReview = view.copy(notice = ImportReviewNotice.ReviewReadFailed))
            }
        }
    }

    /**
     * A-PERF (D-293): append one more page. A page that cannot be read keeps every row already on
     * screen and raises the SAME failure banner as a first-page failure — an append failure must
     * never look like "the list ends here".
     */
    private fun reduceAppendImportReviewPage(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.AppendImportReviewPage,
    ): P503AppState {
        val view = state.importReview ?: ImportReviewView()
        // D-372 batch 5: the same scope+epoch guard as the first-page landing — a continuation read
        // for another scope, or for an EARLIER visit to the same scope, must never be appended to the
        // visible list, and its cursor must never replace the current one.
        if (!event.scope.admits(view, event.scopeEpoch)) return state
        return when (val result = event.result) {
            is com.unifiedledger.application.ImportReviewRowsPageResult.Page ->
                state.copy(
                    importReview =
                        view.copy(
                            rows = view.rows + result.rows,
                            notice = null,
                            nextAfterCandidateId = result.nextAfterCandidateId,
                            totalCount = result.totalCount ?: view.totalCount,
                            // D-372 batch 2c: candidates that first arrive on an appended page are
                            // seeded exactly like the first page's, under the same user overrides.
                            selectedCandidateIds =
                                reseedImportReviewSelection(
                                    view.copy(rows = view.rows + result.rows),
                                    view.rows + result.rows,
                                    view.seedingSessionInputRef,
                                    onlyExpenseAndIncome = state.higImportFilterActive(),
                                ),
                        ),
                )
            com.unifiedledger.application.ImportReviewRowsPageResult.Unavailable ->
                state.copy(importReview = view.copy(notice = ImportReviewNotice.ReviewReadFailed))
        }
    }

    // ---------------------------------------------------------- import-session management (D-372 b5)

    /**
     * D-372 batch 5: opening the management panel starts a fresh read round. The round
     * token is bumped, so a page still in flight from a previous round can never land in the new
     * list, and nothing is assumed about what the ledger holds until that page reads back.
     */
    private fun openSessionManagement(state: P503AppState.OverviewEmpty): P503AppState {
        val view = state.importReview ?: ImportReviewView()
        val round = (view.sessionManagement?.requestId ?: 0L) + 1L
        return state.copy(
            importReview =
                view.copy(
                    sessionManagement = ImportSessionManagementView(requestId = round),
                ),
        )
    }

    /**
     * 刷新会话: one new round. The rows already read stay on screen (读失败不篡改) and only the round
     * token advances, so an older page — the late one — is absorbed when it arrives.
     */
    private fun refreshSessionManagement(state: P503AppState.OverviewEmpty): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        return state.copy(
            importReview =
                view.copy(
                    sessionManagement =
                        management.copy(
                            requestId = management.requestId + 1L,
                            nextAfterInputRef = null,
                            notice = null,
                        ),
                ),
        )
    }

    /**
     * One management-list page landed for [P503UiEvent.ImportSessionsLanded.requestId]. A page for
     * another round is a late page for a list that no longer exists and is absorbed; a failed read
     * keeps the rows and the cursor and raises the typed retry notice (a failure never looks like
     * the end of the list).
     */
    private fun reduceImportSessionsLanded(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportSessionsLanded,
    ): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        if (management.requestId != event.requestId) return state
        return when (val load = event.load) {
            is ImportSessionPageLoad.Page -> {
                val merged =
                    if (event.append) {
                        // The handle is the identity: a repeated 加载更多 on the same cursor keeps the
                        // rows already listed instead of rendering the same session twice.
                        val landed = management.sessions.map { it.inputRef }.toSet()
                        management.sessions + load.page.sessions.filter { it.inputRef !in landed }
                    } else {
                        load.page.sessions
                    }
                state.copy(
                    importReview =
                        view.copy(
                            sessionManagement =
                                management.copy(
                                    sessions = merged,
                                    nextAfterInputRef = load.page.nextAfterInputRef,
                                    notice = null,
                                ),
                        ),
                )
            }
            ImportSessionPageLoad.Unavailable ->
                state.copy(
                    importReview =
                        view.copy(
                            sessionManagement =
                                management.copy(notice = ImportSessionManagementNotice.ListReadFailed),
                        ),
                )
        }
    }

    /**
     * D-372 batch 5: one explicit handle opened. Opening a session is the scope switch, so
     * the previous scope's rows, cursor and selection are dropped: a reopened session shows nothing
     * pre-checked, and its remaining rows therefore still need the user's explicit batch grant
     * (D-146 Q09.3/Q10.2). The first page and the authoritative counts are the host's reads.
     */
    private fun openImportSession(
        state: P503AppState.OverviewEmpty,
        inputRef: String,
    ): P503AppState {
        if (inputRef.isEmpty()) return state
        val view = state.importReview ?: ImportReviewView()
        val management = view.sessionManagement
        val nextManagement =
            if (management == null) {
                null
            } else {
                management.copy(
                    openedDetailInputRef = inputRef,
                    openedDetail = null,
                    detailRequestId = management.detailRequestId + 1L,
                    notice = null,
                    // An undo authorization belongs to exactly one handle/visit; opening a session
                    // (including a re-entry) drops any previous round's frozen request.
                    undo = null,
                )
            }
        return state.copy(
            importReview =
                view.copy(
                    rows = emptyList(),
                    nextAfterCandidateId = null,
                    totalCount = null,
                    selectedCandidateIds = emptySet(),
                    userTouchedCandidateIds = emptySet(),
                    // A reopened session is never reseeded from a default: the grant that follows is
                    // the user's own explicit one, not an inherited check mark.
                    seedingSessionInputRef = null,
                    notice = null,
                    importAllRequested = false,
                    importAllInProgress = false,
                    importAllLoadedCount = 0,
                    importAllCapReached = false,
                    openSessionInputRef = inputRef,
                    // The epoch advances on EVERY scope entry, including a re-entry of the same
                    // handle: that is what makes the abandoned visit's pages land nowhere (A→B→A).
                    sessionScopeEpoch = view.sessionScopeEpoch + 1L,
                    sessionManagement = nextManagement,
                ),
        )
    }

    /**
     * 切回全部 — the ONE explicit exit from the session filter. The rows of the opened session are
     * dropped so the ledger-wide first page is what the user sees, and the opened counts go with
     * the filter they described.
     */
    private fun returnToAllImportSessions(state: P503AppState.OverviewEmpty): P503AppState {
        val view = state.importReview ?: return state
        if (view.openSessionInputRef == null) return state
        val management = view.sessionManagement
        val nextManagement =
            if (management == null) {
                null
            } else {
                management.copy(
                    openedDetailInputRef = null,
                    openedDetail = null,
                    detailRequestId = management.detailRequestId + 1L,
                    // 切回全部 leaves the session scope, so its undo round goes with it.
                    undo = null,
                )
            }
        return state.copy(
            importReview =
                view.copy(
                    rows = emptyList(),
                    nextAfterCandidateId = null,
                    totalCount = null,
                    selectedCandidateIds = emptySet(),
                    userTouchedCandidateIds = emptySet(),
                    seedingSessionInputRef = null,
                    notice = null,
                    importAllRequested = false,
                    importAllInProgress = false,
                    importAllLoadedCount = 0,
                    importAllCapReached = false,
                    openSessionInputRef = null,
                    sessionScopeEpoch = view.sessionScopeEpoch + 1L,
                    sessionManagement = nextManagement,
                ),
        )
    }

    /**
     * The opened session's authoritative counts. The landing is matched on BOTH its round and its
     * handle, so counts read for session A can never be shown as session B's, and a landing that
     * arrives after the user switched session (or left the filter) is absorbed.
     */
    private fun reduceImportSessionDetailLanded(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportSessionDetailLanded,
    ): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        if (management.detailRequestId != event.requestId) return state
        if (management.openedDetailInputRef != event.inputRef) return state
        return when (val load = event.load) {
            is ImportSessionDetailLoad.Found ->
                state.copy(
                    importReview =
                        view.copy(
                            sessionManagement = management.copy(openedDetail = load.detail, notice = null),
                        ),
                )
            ImportSessionDetailLoad.Absent ->
                state.copy(
                    importReview =
                        view.copy(
                            sessionManagement =
                                management.copy(
                                    openedDetail = null,
                                    notice = ImportSessionManagementNotice.NotFound,
                                ),
                        ),
                )
            ImportSessionDetailLoad.Unavailable ->
                state.copy(
                    importReview =
                        view.copy(
                            sessionManagement =
                                management.copy(
                                    openedDetail = null,
                                    notice = ImportSessionManagementNotice.DetailReadFailed,
                                ),
                        ),
                )
        }
    }

    /**
     * D-372 batch 5: starts one NEW preview round for the opened session. The round token advances
     * (`(previous round) + 1`), the captured scope epoch pins the visit, and the previous round's
     * members/blocks/authorization are discarded — a preview never authorizes anything by itself.
     *
     * Absorbed unless the panel has this very handle open in this very visit, and refused while a
     * commit is in flight or its outcome is unknown: a possibly-written batch must be rechecked
     * with its frozen request, never replaced by a second authorization.
     */
    private fun requestImportSessionUndoPreview(
        state: P503AppState.OverviewEmpty,
        inputRef: String,
    ): P503AppState {
        if (inputRef.isEmpty()) return state
        val view = state.importReview ?: return state
        if (view.openSessionInputRef != inputRef) return state
        val management = view.sessionManagement ?: return state
        if (management.openedDetailInputRef != inputRef) return state
        when (management.undo?.phase) {
            ImportSessionUndoPhase.SUBMITTING, ImportSessionUndoPhase.UNKNOWN -> return state
            else -> Unit
        }
        val round = (management.undo?.requestId ?: 0L) + 1L
        return state.copy(
            importReview =
                view.copy(
                    sessionManagement =
                        management.copy(
                            undo =
                                ImportSessionUndoView(
                                    requestId = round,
                                    inputRef = inputRef,
                                    scopeEpoch = view.sessionScopeEpoch,
                                    phase = ImportSessionUndoPhase.PREVIEWING,
                                ),
                        ),
                ),
        )
    }

    /**
     * The undo preview landed. Absorbed unless the landing names the SAME round, handle and scope
     * epoch the round was started under, and the view is still on that opened session — a preview
     * read for another session, another visit (A→B→A), or an older round cannot land. A READY
     * round is exactly "real scope + non-empty members + zero blocks"; everything else is BLOCKED
     * with its reasons (or with the failed-read marker) visible.
     */
    private fun reduceImportSessionUndoPreviewLanded(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportSessionUndoPreviewLanded,
    ): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        if (view.openSessionInputRef != event.inputRef) return state
        if (management.openedDetailInputRef != event.inputRef) return state
        val undo = management.undo ?: return state
        if (undo.requestId != event.requestId) return state
        if (undo.inputRef != event.inputRef) return state
        if (undo.scopeEpoch != event.scopeEpoch) return state
        if (view.sessionScopeEpoch != event.scopeEpoch) return state
        if (undo.phase != ImportSessionUndoPhase.PREVIEWING) return state
        val nextUndo =
            when (val load = event.load) {
                is ImportSessionUndoPreviewLoad.Result -> {
                    val preview = load.preview
                    // The preview's own scope id must be this handle; a preview that names another
                    // scope is a failed round, never an authorization for the visible session.
                    val ready =
                        preview is ImportSessionUndoPreviewResult.Available &&
                            preview.scopeId == event.inputRef &&
                            preview.members.isNotEmpty() &&
                            preview.blocks.isEmpty()
                    undo.copy(
                        preview = preview,
                        previewUnavailable = false,
                        phase = if (ready) ImportSessionUndoPhase.READY else ImportSessionUndoPhase.BLOCKED,
                        failure = null,
                    )
                }
                ImportSessionUndoPreviewLoad.Unavailable ->
                    undo.copy(
                        preview = null,
                        previewUnavailable = true,
                        phase = ImportSessionUndoPhase.BLOCKED,
                        failure = null,
                    )
            }
        return state.copy(importReview = view.copy(sessionManagement = management.copy(undo = nextUndo)))
    }

    /**
     * The user's explicit authorization. Accepted ONLY on a READY round whose preview names this
     * opened handle and whose members equals the frozen list exactly — no added, dropped or edited
     * member, and an empty member set can never be authorized. The request (with its single request
     * id) is frozen for the commit; a second authorization while submitting is absorbed, so one
     * round produces at most one request id.
     */
    private fun authorizeImportSessionUndo(
        state: P503AppState.OverviewEmpty,
        request: ImportSessionUndoRequest,
    ): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        val undo = management.undo ?: return state
        if (undo.phase != ImportSessionUndoPhase.READY) return state
        val preview = undo.preview as? ImportSessionUndoPreviewResult.Available ?: return state
        if (preview.scopeId != undo.inputRef || request.inputRef != undo.inputRef) return state
        if (view.openSessionInputRef != undo.inputRef) return state
        if (management.openedDetailInputRef != undo.inputRef) return state
        if (undo.scopeEpoch != view.sessionScopeEpoch) return state
        if (preview.members.isEmpty() || preview.blocks.isNotEmpty()) return state
        if (request.members != preview.members) return state
        return state.copy(
            importReview =
                view.copy(
                    sessionManagement =
                        management.copy(
                            undo =
                                undo.copy(
                                    phase = ImportSessionUndoPhase.SUBMITTING,
                                    pending = request,
                                    failure = null,
                                    receipt = null,
                                    rechecking = false,
                                ),
                        ),
                ),
        )
    }

    /**
     * 重新核对: allowed only for an UNKNOWN outcome, and reuses the frozen [ImportSessionUndoView.pending]
     * request verbatim. The reducer mints nothing — the same request id is what makes the replay idempotent.
     */
    private fun recheckImportSessionUndo(state: P503AppState.OverviewEmpty): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        val undo = management.undo ?: return state
        if (undo.phase != ImportSessionUndoPhase.UNKNOWN) return state
        if (undo.pending == null) return state
        return state.copy(
            importReview =
                view.copy(
                    sessionManagement =
                        management.copy(undo = undo.copy(phase = ImportSessionUndoPhase.SUBMITTING, rechecking = true)),
                ),
        )
    }

    /**
     * The commit landed for the frozen request. Absorbed unless the request id, handle and scope
     * epoch are the frozen ones and the round is still submitting — a late landing (or a landing
     * after the user left the session) can never be presented as this session's result.
     *
     * Created/NoChange is the only success (the batch is voided as one transaction). A typed
     * rejection keeps its code and the freshly re-run blocks visible and drops the authorization —
     * a stale authorization is never reused. A RequestIdentityConflict is a terminal failure. An
     * unreadable outcome keeps the frozen request for 重新核对. A not-run attempt (no lease, or the
     * use case was never invoked) restores the READY round for a FIRST authorization because
     * nothing executed, but a not-run 重新核对 keeps the original pending request and stays
     * UNKNOWN — the round must never turn into a second request id.
     */
    private fun reduceImportSessionUndoCommitted(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportSessionUndoCommitted,
    ): P503AppState {
        val view = state.importReview ?: return state
        val management = view.sessionManagement ?: return state
        val undo = management.undo ?: return state
        if (view.openSessionInputRef != event.inputRef) return state
        if (management.openedDetailInputRef != event.inputRef) return state
        if (undo.inputRef != event.inputRef) return state
        if (undo.scopeEpoch != event.scopeEpoch) return state
        if (view.sessionScopeEpoch != event.scopeEpoch) return state
        if (undo.phase != ImportSessionUndoPhase.SUBMITTING) return state
        if (undo.pending?.requestId?.value != event.requestId) return state
        val nextUndo =
            when (val load = event.load) {
                is ImportSessionUndoCommitLoad.Result ->
                    when (val result = load.result) {
                        is ImportSessionUndoResult.Created ->
                            undo.copy(
                                phase = ImportSessionUndoPhase.SUCCEEDED,
                                pending = null,
                                preview = null,
                                previewUnavailable = false,
                                failure = null,
                                receipt = result.receipt,
                            )
                        is ImportSessionUndoResult.NoChange ->
                            undo.copy(
                                phase = ImportSessionUndoPhase.SUCCEEDED,
                                pending = null,
                                preview = null,
                                previewUnavailable = false,
                                failure = null,
                                receipt = result.receipt,
                            )
                        is ImportSessionUndoResult.Rejected ->
                            undo.copy(
                                phase = ImportSessionUndoPhase.FAILED,
                                pending = null,
                                failure = ImportSessionUndoFailure.Rejected(result.code, result.blocks),
                                // A commit-time recheck reports its own blocks; they replace the
                                // preview's, so the visible reason list is the one that blocked it.
                                preview =
                                    if (result.blocks.isEmpty()) {
                                        undo.preview
                                    } else {
                                        (undo.preview as? ImportSessionUndoPreviewResult.Available)
                                            ?.copy(blocks = result.blocks)
                                            ?: undo.preview
                                    },
                            )
                        is ImportSessionUndoResult.RequestIdentityConflict ->
                            undo.copy(
                                phase = ImportSessionUndoPhase.FAILED,
                                pending = null,
                                failure = ImportSessionUndoFailure.IdentityConflict,
                            )
                    }
                ImportSessionUndoCommitLoad.Unknown -> undo.copy(phase = ImportSessionUndoPhase.UNKNOWN)
                ImportSessionUndoCommitLoad.NotRun ->
                    // A first attempt that never ran authorized nothing, so the READY round (with a
                    // new explicit confirmation) is still the right surface; a 重新核对 that never
                    // ran must keep the ORIGINAL pending request and stay UNKNOWN — returning it to
                    // READY would let the next click mint a second request id for a batch whose
                    // earlier attempt may already have been written.
                    if (undo.rechecking) {
                        undo.copy(phase = ImportSessionUndoPhase.UNKNOWN)
                    } else {
                        undo.copy(phase = ImportSessionUndoPhase.READY, pending = null)
                    }
            }
        return state.copy(importReview = view.copy(sessionManagement = management.copy(undo = nextUndo)))
    }

    /**
     * P7-04.C: one selection toggle under the section 3.3.1 gate (先审后勾， R-Q10-1/R-Q10-3). A row
     * whose classification is not selectable absorbs the toggle, as does an unknown candidate id
     * or a missing projection; the returned overview is the SAME instance on every absorbed path
     * so the detail state can detect "no change" by reference.
     */
    private fun toggleImportSelectionOnOverview(
        state: P503AppState.OverviewEmpty,
        candidateId: com.unifiedledger.application.ImportCandidateId,
    ): P503AppState.OverviewEmpty {
        val view = state.importReview ?: return state
        val row = view.rows.firstOrNull { it.candidateId == candidateId } ?: return state
        // A routed repair row classifies through the decision matrix, so the single classification
        // gate decides; an id already selected may always be unchecked (the user's explicit
        // deselection wins over the seeded default). D-376 batch 2 rework (B-1): a row the batch
        // can pre-append a route for is explicitly selectable even though the ordinary matrix
        // (kept frozen) still calls it 来源事实不完整.
        if (!classifyImportCandidate(row).selectable &&
            !importBatchCanPreAppendSelect(row) &&
            candidateId !in view.selectedCandidateIds
        ) {
            return state
        }
        val next =
            if (candidateId in view.selectedCandidateIds) {
                view.selectedCandidateIds - candidateId
            } else {
                view.selectedCandidateIds + candidateId
            }
        return state.copy(
            importReview =
                view.copy(
                    selectedCandidateIds = next,
                    // D-372 batch 2c: an explicit toggle pins this candidate against later default
                    // seeding — selecting a suspected duplicate or deselecting a default-selected
                    // row both survive every subsequent page and refresh.
                    userTouchedCandidateIds = view.userTouchedCandidateIds + candidateId,
                    // A manual toggle leaves the 「全选全部」 mode (partial selection is allowed).
                    importAllRequested = false,
                    importAllInProgress = false,
                    importAllLoadedCount = 0,
                    importAllCapReached = false,
                ),
        )
    }

    /**
     * P7-04.C: the core duplicate-review result on the overview (the review was submitted inside
     * the detail and the detail closed before the result arrived, or the group loop reported
     * typed). Success refreshes the list (拒绝类型化呈现 otherwise); a list re-read failure keeps
     * the previous rows plus the typed read-failure banner (F1).
     */
    private fun reduceImportDuplicateReviewResultOnOverview(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportDuplicateReviewResult,
    ): P503AppState.OverviewEmpty {
        val view = state.importReview ?: return state
        // P704D-SPEC-02: the UI-owned infrastructure failure — the core never returned a
        // verdict, so only the typed banner lands; the previous rows stay (F1 保留旧载荷).
        if (event.uiFailureCode != null) {
            return state.copy(importReview = view.copy(notice = ImportReviewNotice.ReviewSubmitFailed(event.uiFailureCode)))
        }
        // Host contract: a core-verdict event always carries both payloads; anything else
        // changes nothing (defensive absorb).
        val review = event.review ?: return state
        val refresh = event.refresh ?: return state
        val nextRows =
            if (refresh.rows is com.unifiedledger.application.ImportReviewRowsResult.Rows) {
                refresh.rows.rows
            } else {
                view.rows
            }
        val notice =
            when {
                review is com.unifiedledger.application.ImportDuplicateReviewResult.Rejected ->
                    ImportReviewNotice.ReviewRejected(review.diagnostic.code)
                refresh.rows is com.unifiedledger.application.ImportReviewRowsResult.Unavailable ->
                    ImportReviewNotice.ReviewReadFailed
                else -> null
            }
        return state.copy(importReview = view.copy(rows = nextRows, notice = notice))
    }

    /**
     * D-372 batch 2c: the route-append result after the detail closed. A typed rejection is shown
     * with its code (zero writes); an accepted/no-change append refreshes the list so the repaired
     * row is selectable; a failed list read keeps the previous rows and surfaces the typed banner
     * (F1). A UI-owned infrastructure failure carries no payloads just like the review refresh.
     */
    private fun reduceImportRouteResultOnOverview(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportRouteResult,
    ): P503AppState.OverviewEmpty {
        val view = state.importReview ?: return state
        return state.copy(importReview = applyImportRouteResultToView(view, event))
    }

    /**
     * D-372 batch 2c: THE single landing of a route result onto the list projection, shared by the
     * overview, the same-detail and the A-while-B mismatch paths. It merges the refreshed row into
     * the loaded range (no re-read, no cursor move) and derives the list notice: Rejected is a
     * typed rejection; Accepted without a route (or an Unavailable/Absent detail) is a READ
     * failure; a thrown append is a write-check prompt unless the read already shows the route.
     */
    private fun applyImportRouteResultToView(
        view: ImportReviewView,
        event: P503UiEvent.ImportRouteResult,
    ): ImportReviewView {
        val found = event.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found
        val landedRoute = found?.detail?.row?.route != null
        val notice =
            when {
                event.result is com.unifiedledger.application.ImportRouteRevisionResult.Rejected ->
                    ImportReviewNotice.ReviewRejected(event.result.diagnostic.code)
                event.result != null && !landedRoute -> ImportReviewNotice.ReviewReadFailed
                event.writeOutcomeUnknownCode != null && !landedRoute ->
                    ImportReviewNotice.ReviewSubmitFailed(event.writeOutcomeUnknownCode)
                else -> null
            }
        return view.copy(
            rows = mergeImportRouteRows(view.rows, event.detail),
            selectedCandidateIds = reseedImportRouteRowSelection(view, found?.detail?.row),
            notice = notice,
        )
    }

    /**
     * D-372 batch 2c: merges ONE refreshed candidate row back into the carried list. The list keeps
     * its cursor and selection range (no unbounded re-read, D-293); an id that is not on the loaded
     * range is left out instead of widening the page.
     */
    private fun mergeImportRouteRows(
        rows: List<com.unifiedledger.application.ImportReviewRow>,
        detail: com.unifiedledger.application.ImportCandidateDetailResult?,
    ): List<com.unifiedledger.application.ImportReviewRow> {
        val refreshed =
            (detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)?.detail?.row
                ?: return rows
        return rows.map { row -> if (row.candidateId == refreshed.candidateId) refreshed else row }
    }

    /**
     * P7-04.C: the group disposition loop's completion on the open 整组确认页 (可见部分成功).
     * Re-run idempotency (P704C-QUAL-01/SPEC-03): an item whose verdict is already
     * [ImportDuplicateGroupItemResult.Reviewed] is never overwritten by a later result — the host
     * loop never re-submits a Reviewed item, and this merge keeps the guard at the state layer too
     * (a spurious late outcome for an already-succeeded item cannot relabel it 失败).
     *
     * D-333 landing decouple: the host dispatches this event in TWO hops. The outcomes hop carries
     * rows = null — "this event carries no rows": the previous rows AND the notice are kept
     * untouched. That is distinct from [ImportReviewRowsResult.Unavailable], which means the
     * re-read FAILED and must surface the typed banner (F1). The rows-landing hop carries
     * outcomes = emptyList(): an EMPTY outcomes list is the landing-only event by convention —
     * the firstOrNull merge below matches nothing, so zero items are overwritten (idempotent)
     * while the fresh rows land.
     */
    private fun reduceImportGroupDispositionResult(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportDuplicateGroupDispositionResult,
    ): P503AppState {
        val view = state.importReview ?: return state
        val page = view.groupDisposition ?: return state
        // D-372 batch 5: the run is bound to ONE session at ONE scope epoch. A landing
        // whose handle is not the open card's, or whose epoch is an earlier visit's, belongs to a
        // list/card that no longer exists: absorbing it is what keeps an old whole-ledger refresh
        // from rewriting another scope's rows, outcomes or selection.
        if (event.inputRef != null && event.inputRef != page.inputRef) return state
        if (event.scopeEpoch != null && event.scopeEpoch != view.sessionScopeEpoch) return state
        // D-372 batch 5: a keep-importing landing must belong to the AUTHORIZED intent. A result
        // from an earlier tap — or from a round whose authorization was superseded — is absorbed
        // instead of being merged, so `keepImportRequested`/`keepImportRun` can never be advanced by
        // the wrong round.
        if (event.decision == ImportDuplicateGroupDecision.KEEP_IMPORTING &&
            event.keepImportIntentId != null &&
            event.keepImportIntentId != page.keepImportIntentId
        ) {
            return state
        }
        val updatedItems =
            page.items.map { itemState ->
                val outcome = event.outcomes.firstOrNull { it.duplicateCandidateId == itemState.item.duplicateCandidateId }
                when {
                    outcome == null -> itemState
                    // 幂等：已成功判定不被后续结果覆写（已成功项不再被重提交）。
                    itemState.outcome is ImportDuplicateGroupItemResult.Reviewed -> itemState
                    else -> itemState.copy(outcome = outcome.result)
                }
            }
        // D-333: rows = null (the outcomes hop) and Unavailable (F1: 读失败不篡改) both keep
        // the previous rows; only a Rows payload replaces them.
        val nextRows =
            if (event.rows is com.unifiedledger.application.ImportReviewRowsResult.Rows) {
                event.rows.rows
            } else {
                view.rows
            }
        val notice =
            when (event.rows) {
                // D-333: null = the outcomes hop carries no row-read information — the notice is
                // preserved as-is, never fabricated (ReviewReadFailed is the Unavailable signal
                // only); a Rows landing clears the banner (F1, unchanged).
                null -> view.notice
                is com.unifiedledger.application.ImportReviewRowsResult.Unavailable -> ImportReviewNotice.ReviewReadFailed
                else -> null
            }
        // D-372 batch 5: the 整组「仍然导入」 landing. Only a member whose per-item core
        // verdict RETAINS the row ([importDuplicateStatusRetainsImport]) may be ticked by the
        // explicit action — a rejected member and a member the core already holds as a confirmed
        // duplicate stay exactly where the duplicate gate put them (unselected, blocked). The
        // retained ids are also pinned as user-touched, so no later page/refresh reseeding can undo
        // the user's decision, and they still must pass the separate batch authorization.
        val keepRun =
            if (event.decision == ImportDuplicateGroupDecision.KEEP_IMPORTING) {
                val retained =
                    event.outcomes
                        .mapNotNull { outcome ->
                            val reviewed = outcome.result as? ImportDuplicateGroupItemResult.Reviewed
                            val verdict = reviewed?.outcome
                            if (verdict != null && importDuplicateStatusRetainsImport(verdict)) {
                                page.items
                                    .firstOrNull { it.item.duplicateCandidateId == outcome.duplicateCandidateId }
                                    ?.item
                                    ?.candidateId
                            } else {
                                null
                            }
                        }.toSet()
                val confirmed =
                    updatedItems.count {
                        (it.outcome as? ImportDuplicateGroupItemResult.Reviewed)?.outcome ==
                            com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE
                    }
                ImportGroupKeepImportRun(
                    retainedCandidateIds = retained,
                    rejectedCount = event.outcomes.count { it.result is ImportDuplicateGroupItemResult.Rejected },
                    confirmedDuplicateCount = confirmed,
                    totalCount = page.totalCount,
                    inputRef = page.inputRef,
                    scopeEpoch = event.scopeEpoch ?: view.sessionScopeEpoch,
                    intentId = page.keepImportIntentId,
                )
            } else {
                page.keepImportRun
            }
        val retainedSelection =
            keepRun
                ?.takeIf { event.decision == ImportDuplicateGroupDecision.KEEP_IMPORTING }
                ?.let { run ->
                    view.selectedCandidateIds + run.retainedCandidateIds
                } ?: view.selectedCandidateIds
        val retainedTouched =
            keepRun
                ?.takeIf { event.decision == ImportDuplicateGroupDecision.KEEP_IMPORTING }
                ?.let { run ->
                    view.userTouchedCandidateIds + run.retainedCandidateIds
                } ?: view.userTouchedCandidateIds
        return state.copy(
            importReview =
                view.copy(
                    rows = nextRows,
                    notice = notice,
                    selectedCandidateIds = retainedSelection,
                    userTouchedCandidateIds = retainedTouched,
                    groupDisposition =
                        page.copy(items = updatedItems, keepImportRun = keepRun),
                ),
        )
    }

    /**
     * D-372 batch 5: authorizes the open card's 整组「仍然导入」 decision.
     *
     * Three gates, all checked here (the pure state machine, never the UI): the card's session must
     * be the ACTIVE one ([activeImportSessionInputRef] — the explicitly opened handle, else the last
     * pick), the request must carry the CURRENT scope epoch, and the WHOLE counted group must be
     * visible ([ImportDuplicateGroupDispositionPage.isWholeGroupVisible] — no half group, no running
     * enumeration). A refused request returns the state unchanged, which is also how the host knows
     * not to launch the per-item loop.
     */
    private fun requestImportGroupKeepImport(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.RequestImportGroupKeepImport,
    ): P503AppState {
        val view = state.importReview ?: return state
        val page = view.groupDisposition ?: return state
        if (page.inputRef != event.inputRef) return state
        if (activeImportSessionInputRef(view) != event.inputRef) return state
        if (view.sessionScopeEpoch != event.scopeEpoch) return state
        if (view.groupEnumerationInProgress || !page.isWholeGroupVisible) return state
        if (page.keepImportRequested || page.keepImportRun != null) return state
        // Every member is already resolved: there is nothing this decision could keep.
        if (page.items.none { it.outcome == null }) return state
        return state.copy(
            importReview =
                view.copy(
                    groupDisposition =
                        page.copy(
                            keepImportRequested = true,
                            // D-372 batch 5: every authorization gets a NEW intent id. The host
                            // captures the id before dispatching and requires it to advance, so a
                            // `keepImportRequested` left true by an earlier attempt can never be
                            // read as this tap's grant; the landing echoes the id back.
                            keepImportIntentId = page.keepImportIntentId + 1L,
                        ),
                ),
        )
    }

    /**
     * P7-04.C: the import candidate detail state (spec sections 6.1/6.2). Only its designed
     * events react: Close/Back return to the exact preserved IMPORT overview with the decision
     * draft written back (SPEC:281/283), the form update is a pure draft write, the selection
     * toggle applies the same section 3.3.1 gate on the carried overview, the review submit sets
     * the in-flight marker (期间禁重复提交) when a reviewable target exists, and the review result
     * refreshes the 详情内 duplicate state. Every pre-existing event is absorbed (新态不发起编辑/
     * 管理/月度流) except `Exit`, which stays unlisted (ISE, spec section 6.3 / P7-02 §6.2b — the
     * unlisted-combination discipline keeps a future event from being silently swallowed).
     */
    private fun reduceImportCandidateDetail(
        state: P503AppState.ImportCandidateDetail,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.CloseImportCandidateDetail -> closeImportCandidateDetail(state)
            // SPEC:281: system back = close semantics (返回 OverviewEmpty(IMPORT) 保留清单/勾选集).
            P503UiEvent.Back -> closeImportCandidateDetail(state)
            is P503UiEvent.UpdateImportDecisionField -> {
                val nextForm = state.form.withImportDecisionUpdate(event.update)
                if (nextForm == state.form) {
                    state
                } else {
                    // M-2: only a real draft-field change marks the candidate EDITED. A selection
                    // toggle (userTouched) is a different fact and must not block the prefill.
                    state.copy(
                        form = nextForm,
                        overview =
                            state.overview.copy(
                                importReview =
                                    state.overview.importReview?.let { view ->
                                        view.copy(
                                            userEditedDraftCandidateIds =
                                                view.userEditedDraftCandidateIds + state.candidateId,
                                        )
                                    },
                            ),
                    )
                }
            }
            is P503UiEvent.ImportDraftSaveResult ->
                if (event.candidateId == state.candidateId) {
                    state.copy(importDraftConflict = event.conflict, importDraftSaveError = event.error)
                } else {
                    state
                }
            is P503UiEvent.ImportMappingRememberResult ->
                if (event.candidateId == state.candidateId) {
                    state.copy(
                        mappingNotice =
                            if (event.saved) {
                                ImportMappingNotice.REMEMBERED
                            } else {
                                ImportMappingNotice.WRITE_FAILED
                            },
                    )
                } else {
                    state
                }
            is P503UiEvent.ToggleImportCandidateSelection -> {
                val row =
                    (state.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)
                        ?.detail
                        ?.row
                val carried =
                    if (row != null &&
                        row.candidateId == event.candidateId &&
                        (classifyImportCandidate(row).selectable || importBatchCanPreAppendSelect(row))
                    ) {
                        toggleImportSelectionOnOverview(state.overview, event.candidateId)
                    } else {
                        // 详情内勾选同门：the classification/pre-append gate decides; unknown or
                        // genuinely unroutable-unselectable rows absorb.
                        state.overview
                    }
                if (carried === state.overview) state else state.copy(overview = carried)
            }
            is P503UiEvent.SubmitImportDuplicateReview ->
                when {
                    // 期间禁重复提交：a duplicate submit while one review is in flight is absorbed.
                    state.reviewPending -> state
                    importDuplicateReviewTarget(state.duplicates) != null -> state.copy(reviewPending = true)
                    // No reviewable target (nothing DEFERRED/EXACT_BUSINESS_TUPLE): absorbed.
                    else -> state
                }
            is P503UiEvent.ImportDuplicateReviewResult -> {
                val refreshedOverview = reduceImportDuplicateReviewResultOnOverview(state.overview, event)
                // P704D-SPEC-02: the UI-owned infrastructure failure — the core never returned a
                // verdict. Clear the in-flight marker (期间禁重复提交 is over; the action is
                // retryable), surface the typed banner and keep the previous payloads (F1).
                if (event.uiFailureCode != null) {
                    return state.copy(
                        overview = refreshedOverview,
                        reviewPending = false,
                        notice = ImportReviewNotice.ReviewSubmitFailed(event.uiFailureCode),
                    )
                }
                // Host contract: a core-verdict event always carries both payloads; anything
                // else changes nothing (defensive absorb).
                val review = event.review ?: return state
                val refresh = event.refresh ?: return state
                val detail = refresh.detail
                val duplicates = refresh.duplicates
                // Success clears any previous rejection banner (成功刷新详情重复状态); a typed
                // rejection surfaces its code (拒绝类型化呈现); a re-read failure keeps the
                // previous payloads and surfaces the typed read-failure banner (F1).
                val notice =
                    when {
                        review is com.unifiedledger.application.ImportDuplicateReviewResult.Rejected ->
                            ImportReviewNotice.ReviewRejected(review.diagnostic.code)
                        refresh.rows is com.unifiedledger.application.ImportReviewRowsResult.Unavailable ->
                            ImportReviewNotice.ReviewReadFailed
                        else -> null
                    }
                state.copy(
                    overview = refreshedOverview,
                    detail = detail ?: state.detail,
                    duplicates = duplicates ?: state.duplicates,
                    reviewPending = false,
                    notice = notice,
                )
            }
            is P503UiEvent.SubmitImportRoute -> {
                val detailRow =
                    (state.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)
                        ?.detail
                val row = detailRow?.row
                // D-372 batch 2c: one gate for the button, the reducer intent and the host — no
                // append while one is in flight or while a maybe-landed append awaits confirmation.
                // D-372 batch 3 C1: the intent must be the one route the detail read
                // authorizes now (a first revision, or the explicit re-save of a stale refund
                // revision), so a refund row can never be marked "saving" for a shape the
                // relation verdict did not name.
                val authorized =
                    row != null &&
                        importRouteAuthorizedKind(row, detailRow?.refundRouting) == event.kind
                if (authorized && importRouteAppendAllowed(state, row)) state.copy(routeSubmitting = true) else state
            }
            is P503UiEvent.ImportRouteResult -> {
                val result = event.result
                val found = event.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found
                val landedRoute = found?.detail?.row?.route != null
                // QC-2C-03: a result for candidate A while detail B is open still merges A's row
                // into the carried list and uses the LIST notice; B's detail, form, progress and
                // route markers stay untouched.
                if (event.candidateId != state.candidateId) {
                    val mergedView = state.overview.importReview?.let { applyImportRouteResultToView(it, event) }
                    return mergedView?.let { state.copy(overview = state.overview.copy(importReview = it)) } ?: state
                }
                if (result is com.unifiedledger.application.ImportRouteRevisionResult.Rejected) {
                    // A stale rejection can still arrive WITH a targeted read that found a route
                    // another attempt landed: merge that fresh row into the list too, so the
                    // detail and the list never disagree about the repaired state.
                    val mergedView = state.overview.importReview?.let { applyImportRouteResultToView(it, event) }
                    return state.copy(
                        overview = mergedView?.let { state.overview.copy(importReview = it) } ?: state.overview,
                        detail = found?.let { event.detail } ?: state.detail,
                        duplicates = event.duplicates ?: state.duplicates,
                        routeSubmitting = false,
                        // A typed rejection proves nothing was appended: no stale window, the
                        // user may correct the values and append again.
                        routeWriteState = ImportRouteWriteState.NONE,
                        routeWriteSequence = null,
                        notice = ImportReviewNotice.ReviewRejected(result.diagnostic.code),
                    )
                }
                val accepted = result is com.unifiedledger.application.ImportRouteRevisionResult.Accepted
                val writeUnknown = event.writeOutcomeUnknownCode != null
                // Distinct prompts: accepted-but-unread is a READ failure; a call that threw is
                // "outcome unknown" unless the targeted read authoritatively resolved it.
                val notice =
                    when {
                        accepted && landedRoute -> null
                        accepted -> ImportReviewNotice.ReviewReadFailed
                        writeUnknown && event.detail is com.unifiedledger.application.ImportCandidateDetailResult.Found ->
                            if (landedRoute) null else ImportReviewNotice.ReviewSubmitFailed(event.writeOutcomeUnknownCode!!)
                        writeUnknown -> ImportReviewNotice.ReviewSubmitFailed(event.writeOutcomeUnknownCode!!)
                        event.readFailureCode != null -> ImportReviewNotice.ReviewReadFailed
                        else -> null
                    }
                val nextWriteState =
                    when {
                        accepted && landedRoute -> ImportRouteWriteState.NONE
                        accepted -> ImportRouteWriteState.APPENDED_UNCONFIRMED
                        // The targeted read returned a Found row either way: it proved the route
                        // exists (confirmed) or proved none exists (nothing landed). Both clear the
                        // waiting state; only a failed/absent read leaves OUTCOME_UNKNOWN.
                        writeUnknown && event.detail is com.unifiedledger.application.ImportCandidateDetailResult.Found ->
                            ImportRouteWriteState.NONE
                        writeUnknown -> ImportRouteWriteState.OUTCOME_UNKNOWN
                        else -> state.routeWriteState
                    }
                val nextSequence =
                    when {
                        accepted && landedRoute -> null
                        accepted ->
                            (result as com.unifiedledger.application.ImportRouteRevisionResult.Accepted).sequence
                        else -> state.routeWriteSequence
                    }
                val mergedRows =
                    mergeImportRouteRows(
                        state.overview.importReview
                            ?.rows
                            .orEmpty(),
                        event.detail,
                    )
                val mergedView =
                    state.overview.importReview?.let { view ->
                        view.copy(
                            rows = mergedRows,
                            selectedCandidateIds = reseedImportRouteRowSelection(view, found?.detail?.row),
                        )
                    }
                state.copy(
                    overview = mergedView?.let { state.overview.copy(importReview = it) } ?: state.overview,
                    detail = if (event.detail != null) event.detail else state.detail,
                    duplicates = event.duplicates ?: state.duplicates,
                    routeSubmitting = false,
                    routeWriteState = nextWriteState,
                    routeWriteSequence = nextSequence,
                    notice = notice,
                )
            }
            P503UiEvent.ReloadImportRouteDetail ->
                if (state.routeReloadPending) state else state.copy(routeReloadPending = true)
            is P503UiEvent.ImportRouteDetailReloaded -> {
                if (event.candidateId != state.candidateId) return state
                val found = event.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found
                val landedRoute = found?.detail?.row?.route != null
                val nextWriteState =
                    when {
                        event.uiFailureCode != null -> state.routeWriteState
                        found == null -> state.routeWriteState
                        landedRoute -> ImportRouteWriteState.NONE
                        // An authoritative read with no route proves an unknown-outcome append did
                        // NOT land, so the stale window clears; an Accepted-but-unconfirmed append
                        // still needs the route and stays blocked.
                        state.routeWriteState == ImportRouteWriteState.OUTCOME_UNKNOWN ->
                            ImportRouteWriteState.NONE
                        else -> ImportRouteWriteState.APPENDED_UNCONFIRMED
                    }
                val notice =
                    when {
                        event.uiFailureCode != null -> ImportReviewNotice.ReviewSubmitFailed(event.uiFailureCode)
                        found == null -> ImportReviewNotice.ReviewReadFailed
                        landedRoute -> null
                        state.routeWriteState == ImportRouteWriteState.OUTCOME_UNKNOWN -> null
                        else -> ImportReviewNotice.ReviewReadFailed
                    }
                val mergedView =
                    state.overview.importReview?.let { view ->
                        val mergedRows = mergeImportRouteRows(view.rows, event.detail)
                        view.copy(
                            rows = mergedRows,
                            selectedCandidateIds = reseedImportRouteRowSelection(view, found?.detail?.row),
                        )
                    }
                state.copy(
                    overview = mergedView?.let { state.overview.copy(importReview = it) } ?: state.overview,
                    detail = found?.let { event.detail } ?: state.detail,
                    duplicates = event.duplicates ?: state.duplicates,
                    routeReloadPending = false,
                    routeWriteState = nextWriteState,
                    routeWriteSequence = if (nextWriteState == ImportRouteWriteState.NONE) null else state.routeWriteSequence,
                    notice = notice,
                )
            }
            // P7-04.D (table 6.2a): 携详情决策进入确认页 — the detail's decision draft is written
            // back into the carried overview (the same close semantics, SPEC:283) and the confirm
            // page opens over that overview. P704D-SPEC-03: the empty-selection gate aligns this
            // column with the OverviewEmpty column (空集 absorbed); the UI affordance restricts
            // to a non-empty selection too (the SelectTransaction precedent).
            P503UiEvent.RequestImportBatchConfirm ->
                state.overview.importReview
                    ?.takeIf {
                        it.selectedCandidateIds.isNotEmpty() &&
                            !importBatchNeedsAllPages(
                                it,
                                onlyExpenseAndIncome = state.overview.higImportFilterActive(),
                            )
                    }?.let { P503AppState.ImportBatchConfirm(overview = closeImportCandidateDetail(state)) }
                    ?: state
            // A1: 全量拉取期间进入候选详情，进度与最终落盘仍更新承载的 overview，避免卡在加载中。
            is P503UiEvent.HigImportAllProgress ->
                state.copy(overview = reduceHigImportAllProgress(state.overview, event))
            is P503UiEvent.HigImportAllPagesLanded ->
                state.copy(overview = reduceHigImportAllPagesLanded(state.overview, event))
            // The host-channel pick events, the pick pipeline result and the list refresh events
            // are absorbed here (table 6.2a; 清单经详情关闭后刷新).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed inside the detail (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the remaining batch events are absorbed inside the detail (table 6.2a; the
            // batch states own their effects).
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // A second SelectImportCandidate while a detail is open stays on the open detail
            // (the UI affords no nested navigation).
            is P503UiEvent.SelectImportCandidate,
            // P7-02: the entry-foundation events are absorbed (the new state never starts an
            // editor flow; §6.2a).
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P7-01.D: the catalog management events are absorbed (新增入口仅存在于 overview).
            is P503UiEvent.OpenAccountCreateDialog,
            is P503UiEvent.OpenAccountRenameDialog,
            is P503UiEvent.OpenCategoryGroupDialog,
            is P503UiEvent.OpenCategoryAppendChildDialog,
            is P503UiEvent.OpenCategoryRenameDialog,
            is P503UiEvent.OpenCategoryDeleteDialog,
            is P503UiEvent.ManageAccountActive,
            is P503UiEvent.ManageCategoryActive,
            is P503UiEvent.EnableCategoryGroup,
            is P503UiEvent.UpdateCatalogFormText,
            is P503UiEvent.UpdateCatalogFormSecondaryText,
            is P503UiEvent.UpdateCatalogFormKind,
            P503UiEvent.DismissCatalogDialog,
            P503UiEvent.DismissCatalogNotice,
            is P503UiEvent.CatalogCommandCompleted,
            is P503UiEvent.CatalogSnapshotRefreshed,
            // P7-03.C/D: the read-only ledger-view events are absorbed (§6.2a).
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // The remaining pre-existing events are absorbed too (既有事件在新态全部 absorbed，
            // spec section 6.2): tab switching, the edit/submit flows and the async results all
            // leave the import detail untouched.
            is P503UiEvent.SelectTab,
            P503UiEvent.StartNewExpense,
            is P503UiEvent.StartNewExpensePrefill,
            is P503UiEvent.UpdateAmount,
            is P503UiEvent.UpdatePaymentAccount,
            is P503UiEvent.UpdateCategory,
            is P503UiEvent.UpdateOccurredAt,
            is P503UiEvent.Continue,
            P503UiEvent.Cancel,
            P503UiEvent.Confirm,
            P503UiEvent.RetrySubmission,
            P503UiEvent.RetryRefresh,
            P503UiEvent.RetryCommitStatusCheck,
            P503UiEvent.AbandonConflict,
            is P503UiEvent.SubmissionResult,
            is P503UiEvent.CommitStatusResolved,
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P7-04.C: close/Back semantics (SPEC:281/283). The exact preserved overview returns with its
     * list payload and selection set, and the current decision draft is written back into the
     * carried projection so re-entering the same candidate keeps it within the session (进程重启
     * 丢失可接受 — the drafts are session memory, never persisted).
     */
    private fun closeImportCandidateDetail(state: P503AppState.ImportCandidateDetail): P503AppState.OverviewEmpty {
        val view = state.overview.importReview ?: return state.overview
        return state.overview.copy(
            importReview = view.copy(decisionDrafts = view.decisionDrafts + (state.candidateId to state.form)),
        )
    }

    // ---- P7-04.D batch confirmation transitions (D-146; spec sections 3.2.3/3.3.2/6.2 table 6.2a) ----

    /**
     * D-372 / PRODUCT_REQUIREMENTS L103: the confirm page's 「本次不入账」. It only REMOVES an id
     * from the authorization set, so it can never add an id the page did not show. The id is
     * pinned as user-touched so the ordinary reseed rules keep it out of the selection; nothing
     * else on the page changes and the authorization snapshot is only built afterwards, from what
     * remains.
     */
    private fun reduceImportBatchConfirmExclusion(
        state: P503AppState.ImportBatchConfirm,
        candidateIds: Set<com.unifiedledger.application.ImportCandidateId>,
    ): P503AppState.ImportBatchConfirm {
        val view = state.overview.importReview ?: return state
        val removable = candidateIds.intersect(view.selectedCandidateIds)
        if (removable.isEmpty()) return state
        return state.copy(
            overview =
                state.overview.copy(
                    importReview =
                        view.copy(
                            selectedCandidateIds = view.selectedCandidateIds - removable,
                            userTouchedCandidateIds = view.userTouchedCandidateIds + removable,
                        ),
                ),
        )
    }

    /**
     * P7-04.D: the 授权快照确认页. Cancel/Back return to the exact preserved overview (保留勾选集
     * 与清单)； the authorize action builds the authorization snapshot — the deterministic selection
     * ordering (rows order, then selected-but-absent ids by value) paired with the host-minted
     * per-item requestIds — and enters the dispatch state with the ONE host-sampled clock instant
     * (Q09.4; the reducer itself performs no IO and no randomness). A selected id without a
     * minted requestId absorbs defensively (the wired host always mints one per selected
     * candidate). Every pre-existing event is absorbed (新态不发起编辑/管理/月度流) except `Exit`,
     * which stays unlisted (ISE, spec section 6.3 / P7-02 §6.2b).
     */
    private fun reduceImportBatchConfirm(
        state: P503AppState.ImportBatchConfirm,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.CancelImportBatchConfirm -> state.overview
            // SPEC:281: system back = cancel semantics (→ 原 OverviewEmpty， 保留勾选集与清单).
            P503UiEvent.Back -> state.overview
            // A1: inline补选 on the confirm page updates the carried session drafts in place, so the
            // screen recomputes groups and a completed item moves into groups.ready immediately.
            is P503UiEvent.HigInlineUpdateCategory ->
                state.copy(overview = reduceHigInlineUpdateCategory(state.overview, event))
            is P503UiEvent.HigInlineUpdateFundingAccount ->
                state.copy(
                    overview =
                        reduceHigInlineUpdateFundingAccount(
                            state.overview,
                            event.candidateId,
                            event.accountId,
                        ),
                )
            is P503UiEvent.HigBulkUpdateFundingAccount ->
                state.copy(
                    overview =
                        reduceHigBulkUpdateFundingAccount(
                            state.overview,
                            event.candidateIds,
                            event.accountId,
                        ),
                )
            is P503UiEvent.HigInlineUpdateImportAccount ->
                state.copy(overview = reduceHigInlineUpdateImportAccount(state.overview, event))
            is P503UiEvent.HigBulkUpdateImportAccount ->
                state.copy(
                    overview =
                        reduceHigBulkUpdateImportAccount(
                            state.overview,
                            event.candidateIds,
                            event.slot,
                            event.accountId,
                        ),
                )
            is P503UiEvent.HigBulkUpdateCategory ->
                state.copy(
                    overview =
                        reduceHigBulkUpdateCategory(
                            state.overview,
                            event.candidateIds,
                            event.categoryId,
                        ),
                )
            // A1: Step 3 的「＋ 新建账户」与表单事件都在批量确认态里更新承载的 overview 弹窗。
            is P503UiEvent.HigPrepareAccountCreateForImport ->
                state.copy(
                    overview =
                        state.overview.copy(
                            catalogDialog = CatalogDialog.CreateAccount(kind = event.slot.accountKind, lockKind = true),
                            catalogNotice = null,
                            higPendingAccountLinkKey = null,
                            higPendingAccountCreateSlot = event.slot,
                            higPendingAccountCreateCandidateIds = event.candidateIds,
                        ),
                )
            is P503UiEvent.HigImportAccountCreated ->
                state.copy(overview = reduceHigImportAccountCreated(state.overview, event.accountId, event.accountKind))
            is P503UiEvent.UpdateCatalogFormText ->
                state.copy(overview = state.overview.copy(catalogDialog = state.overview.catalogDialog.withPrimaryText(event.text)))
            is P503UiEvent.UpdateCatalogFormSecondaryText ->
                state.copy(overview = state.overview.copy(catalogDialog = state.overview.catalogDialog.withSecondaryText(event.text)))
            is P503UiEvent.UpdateCatalogFormKind ->
                // A1: 从导入槽位新建账户时类型已锁定，忽略任何切换尝试。
                if ((state.overview.catalogDialog as? CatalogDialog.CreateAccount)?.lockKind == true) {
                    state
                } else {
                    state.copy(overview = state.overview.copy(catalogDialog = state.overview.catalogDialog.withAccountKind(event.kind)))
                }
            P503UiEvent.DismissCatalogDialog ->
                state.copy(
                    overview =
                        state.overview.copy(
                            catalogDialog = CatalogDialog.None,
                            higPendingAccountCreateSlot = null,
                            higPendingAccountCreateCandidateIds = emptySet(),
                        ),
                )
            is P503UiEvent.CatalogCommandCompleted ->
                state.copy(
                    overview =
                        state.overview.copy(
                            catalogSnapshot = event.snapshot,
                            catalogDialog = CatalogDialog.None,
                            catalogNotice = catalogNoticeFor(event.result),
                        ),
                )
            is P503UiEvent.CatalogCommandUnavailable ->
                state.copy(
                    overview =
                        state.overview.copy(
                            catalogDialog = CatalogDialog.None,
                            catalogNotice = CatalogNotice(event.message, error = true),
                        ),
                )
            is P503UiEvent.CatalogSnapshotRefreshed ->
                state.copy(overview = state.overview.copy(catalogSnapshot = event.snapshot, catalogNotice = null))
            // A1: 从 Step 3 的「去候选补全」跳转到候选详情；返回时回到概览清单，
            // 用户可再次进入批量确认（原批量页状态由草稿保留）。
            is P503UiEvent.SelectImportCandidate ->
                P503AppState.ImportCandidateDetail(
                    overview = state.overview,
                    candidateId = event.candidateId,
                    detail = event.detail,
                    duplicates = event.duplicates,
                    form =
                        state.overview.importReview
                            ?.decisionDrafts
                            ?.get(event.candidateId)
                            ?: event.restoredDraft
                            ?: ImportDecisionDraft(),
                    mappingNotice = if (event.restoreReadFailed) ImportMappingNotice.READ_FAILED else null,
                )
            is P503UiEvent.AuthorizeImportBatch ->
                state.overview.importReview?.let { view ->
                    if (importBatchNeedsAllPages(view, onlyExpenseAndIncome = state.overview.higImportFilterActive())) return@let state
                    val candidateIds = importBatchSnapshotCandidateIds(view)
                    if (candidateIds.any { it !in event.requestIds }) {
                        // Defensive: an unminted selected id never enters a half-snapshot state.
                        state
                    } else {
                        val catalogAccounts =
                            state.overview.catalogSnapshot
                                ?.manageableAccounts
                                .orEmpty()
                        val mixedPrecisions =
                            candidateIds.associateWith { candidateId ->
                                val row = view.rows.firstOrNull { it.candidateId == candidateId }
                                if (row?.candidateKind == "mixed_payment") {
                                    importBatchMixedTargetPrecision(
                                        accounts = catalogAccounts,
                                        draft = view.decisionDrafts[candidateId] ?: ImportDecisionDraft(),
                                    )
                                } else {
                                    null
                                }
                            }
                        P503AppState.ImportBatchSubmitting(
                            overview = state.overview,
                            confirmedAt = event.confirmedAt,
                            items =
                                candidateIds.map { candidateId ->
                                    // D-372 batch 2c: freeze the route revision (or the draft) and
                                    // the immutable hash at the authorization action. Later row
                                    // refreshes and edits cannot change what was authorized.
                                    val row = view.rows.firstOrNull { it.candidateId == candidateId }
                                    ImportBatchSubmittingItem(
                                        ImportBatchItem(
                                            candidateId = candidateId,
                                            requestId = event.requestIds.getValue(candidateId),
                                            route = row?.let(::importBatchRouteSnapshot),
                                            draft = view.decisionDrafts[candidateId] ?: ImportDecisionDraft(),
                                            expectedContentHash = row?.contentHash,
                                            rowPresentAtAuthorization = row != null,
                                            // D-376 batch 2: freeze the host-minted pre-append
                                            // request id with the rest of the authorization.
                                            routeRequestId = event.routeRequestIds[candidateId],
                                            // An unresolved mixed target precision stays null and is
                                            // skipped per item at dispatch, matching the confirm page,
                                            // instead of vetoing the whole authorized batch.
                                            mixedTargetPrecision = mixedPrecisions[candidateId],
                                        ),
                                    )
                                },
                        )
                    }
                } ?: state
            is P503UiEvent.RequestImportBatchConfirm,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // The host-channel pick events and the P7-04.C review surface are absorbed (the
            // confirm page owns no list affordances).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            -> state
            // D-372 / PRODUCT_REQUIREMENTS L103 (确认页逐项可见、可单独排除): the confirm page's
            // per-item 「本次不入账」 removes that item from the authorization set BEFORE it is
            // authorized. Remove-only (never adds an id the page did not show) and pinned as
            // user-touched so a later reseed cannot bring it back. An already authorized
            // ImportBatchSubmitting snapshot absorbs the same event untouched.
            is P503UiEvent.ToggleImportCandidateSelection -> reduceImportBatchConfirmExclusion(state, setOf(event.candidateId))
            is P503UiEvent.ExcludeImportBatchItems -> reduceImportBatchConfirmExclusion(state, event.candidateIds)
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-02: the entry-foundation events are absorbed (§6.2a).
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P7-01.D: the catalog management events are absorbed (新增入口仅存在于 overview).
            is P503UiEvent.OpenAccountCreateDialog,
            is P503UiEvent.OpenAccountRenameDialog,
            is P503UiEvent.OpenCategoryGroupDialog,
            is P503UiEvent.OpenCategoryAppendChildDialog,
            is P503UiEvent.OpenCategoryRenameDialog,
            is P503UiEvent.OpenCategoryDeleteDialog,
            is P503UiEvent.ManageAccountActive,
            is P503UiEvent.ManageCategoryActive,
            is P503UiEvent.EnableCategoryGroup,
            P503UiEvent.DismissCatalogNotice,
            // P7-03.C/D: the read-only ledger-view events are absorbed (§6.2a).
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // The remaining pre-existing events are absorbed too (既有事件在新态全部 absorbed，
            // spec section 6.2).
            is P503UiEvent.SelectTab,
            P503UiEvent.StartNewExpense,
            is P503UiEvent.StartNewExpensePrefill,
            is P503UiEvent.UpdateAmount,
            is P503UiEvent.UpdatePaymentAccount,
            is P503UiEvent.UpdateCategory,
            is P503UiEvent.UpdateOccurredAt,
            is P503UiEvent.Continue,
            P503UiEvent.Cancel,
            P503UiEvent.Confirm,
            P503UiEvent.RetrySubmission,
            P503UiEvent.RetryRefresh,
            P503UiEvent.RetryCommitStatusCheck,
            P503UiEvent.AbandonConflict,
            is P503UiEvent.SubmissionResult,
            is P503UiEvent.CommitStatusResolved,
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P7-04.D: the per-item dispatch state (spec section 3.3.2). Per-item results record their
     * outcomes (a resolved item is never overwritten — 已成功不重复标注); an Unknown outcome pauses
     * the loop and keeps the item's check entry; the state leaves to OverviewEmpty(IMPORT) with
     * the retained result summary once EVERY item is terminal (全部项终态——an Unknown item is not
     * terminal: 会话内未知 keeps the batch open until a check resolves it or an explicit
     * Resume/Abandon exits). Resume clears the pause for the host's continuation run — and with
     * no undispatched item left it leaves instead, carrying the still-Unknown items into the
     * summary (their check entries live in the 结果摘要， table 6.2a). Abandon dissolves the
     * authorization snapshot straight back to the overview — the completed items' results stay
     * and the undispatched items are ordinary pending list rows again (义务③： 无隐藏中间 UI 态；
     * 未派发项持久状态保持 pending_confirmation). System back is not listed: the dispatch guards
     * intercept and swallow it (沿既有 Submitting 语义， G-B keeps the unlisted combination an ISE).
     */
    private fun reduceImportBatchSubmitting(
        state: P503AppState.ImportBatchSubmitting,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.ImportItemResult -> applyImportItemOutcome(state, event)
            is P503UiEvent.ImportUnknownItemCheckResult -> applyImportUnknownCheckResult(state, event)
            P503UiEvent.ResumeImportBatchDispatch ->
                if (importBatchHasUndispatchedItems(state)) {
                    // 同授权快照内继续派发未派发项 (复用同次 LedgerClock 取样与既有 requestId).
                    state.copy(dispatchPaused = false)
                } else {
                    // Nothing left to dispatch: the batch leaves with the per-item summary; any
                    // still-Unknown item keeps its check entry inside the summary.
                    leaveImportBatchSubmitting(state, includeUnknowns = true)
                }
            P503UiEvent.AbandonImportBatch ->
                // 义务③: the snapshot dissolves in ONE transition — the completed items keep
                // their results, the undispatched items are ordinary pending rows again.
                leaveImportBatchSubmitting(state, includeUnknowns = true)
            is P503UiEvent.AuthorizeImportBatch,
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.ImportUnknownItemCheck,
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            is P503UiEvent.OpenAccountCreateDialog,
            is P503UiEvent.OpenAccountRenameDialog,
            is P503UiEvent.OpenCategoryGroupDialog,
            is P503UiEvent.OpenCategoryAppendChildDialog,
            is P503UiEvent.OpenCategoryRenameDialog,
            is P503UiEvent.OpenCategoryDeleteDialog,
            is P503UiEvent.ManageAccountActive,
            is P503UiEvent.ManageCategoryActive,
            is P503UiEvent.EnableCategoryGroup,
            is P503UiEvent.UpdateCatalogFormText,
            is P503UiEvent.UpdateCatalogFormSecondaryText,
            is P503UiEvent.UpdateCatalogFormKind,
            P503UiEvent.DismissCatalogDialog,
            P503UiEvent.DismissCatalogNotice,
            is P503UiEvent.CatalogCommandCompleted,
            is P503UiEvent.CatalogSnapshotRefreshed,
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            is P503UiEvent.SelectTab,
            P503UiEvent.StartNewExpense,
            is P503UiEvent.StartNewExpensePrefill,
            is P503UiEvent.UpdateAmount,
            is P503UiEvent.UpdatePaymentAccount,
            is P503UiEvent.UpdateCategory,
            is P503UiEvent.UpdateOccurredAt,
            is P503UiEvent.Continue,
            P503UiEvent.Cancel,
            P503UiEvent.Confirm,
            P503UiEvent.RetrySubmission,
            P503UiEvent.RetryRefresh,
            P503UiEvent.RetryCommitStatusCheck,
            P503UiEvent.AbandonConflict,
            is P503UiEvent.SubmissionResult,
            is P503UiEvent.CommitStatusResolved,
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            else -> unhandled(state, event)
        }

    /**
     * P7-04.D: one per-item dispatch result lands on the dispatch state (table 6.2a). The item's
     * outcome records once (a resolved item is never overwritten — the host loop never
     * re-dispatches a resolved item and this guard keeps a spurious late duplicate from
     * relabeling it); an Unknown sets the pause flag; the state leaves once every item is
     * terminal.
     */
    private fun applyImportItemOutcome(
        state: P503AppState.ImportBatchSubmitting,
        event: P503UiEvent.ImportItemResult,
    ): P503AppState {
        if (state.items.none { it.item.candidateId == event.item.candidateId && it.outcome == null }) return state
        val items =
            state.items.map { itemState ->
                if (itemState.item.candidateId == event.item.candidateId && itemState.outcome == null) {
                    // D-376 batch 2: keep the dispatched item itself, not just its outcome. A route
                    // pre-appended before the confirm is already part of the authorization
                    // snapshot; an Unknown verdict must retain that route so the replay rebuilds
                    // the SAME request shape instead of falling back to the draft path.
                    itemState.copy(item = event.item, outcome = event.outcome)
                } else {
                    itemState
                }
            }
        val paused = state.dispatchPaused || event.outcome is ImportBatchItemOutcome.Unknown
        val updated = state.copy(items = items, dispatchPaused = paused)
        return if (items.all { isImportBatchOutcomeTerminal(it.outcome) }) leaveImportBatchSubmitting(updated, includeUnknowns = false) else updated
    }

    /**
     * P7-04.D: one Unknown item's replay verdict lands on the dispatch state. Confirmed/conflict
     * outcomes replace the Unknown (the item becomes terminal); StillUnknown keeps the Unknown
     * (仍未知 — the check entry stays). 仅全部项终态后可离开 (table 6.2a): the leave test runs after
     * the update.
     */
    private fun applyImportUnknownCheckResult(
        state: P503AppState.ImportBatchSubmitting,
        event: P503UiEvent.ImportUnknownItemCheckResult,
    ): P503AppState {
        val items =
            state.items.map { itemState ->
                if (itemState.item.candidateId == event.item.candidateId && itemState.outcome is ImportBatchItemOutcome.Unknown) {
                    when (val outcome = event.outcome) {
                        is ImportUnknownCheckOutcome.Confirmed -> itemState.copy(outcome = ImportBatchItemOutcome.Confirmed(outcome.receipt))
                        is ImportUnknownCheckOutcome.Conflict -> itemState.copy(outcome = ImportBatchItemOutcome.CheckConflict(outcome.code))
                        ImportUnknownCheckOutcome.StillUnknown -> itemState
                    }
                } else {
                    itemState
                }
            }
        // No Unknown item matched: nothing changes (StillUnknown on the one item keeps it too).
        if (items == state.items) return state
        val updated = state.copy(items = items)
        return if (items.all { isImportBatchOutcomeTerminal(it.outcome) }) leaveImportBatchSubmitting(updated, includeUnknowns = false) else updated
    }

    /**
     * P7-04.D: the leave transition to OverviewEmpty(IMPORT) with the retained per-item result
     * summary (保留结果摘要). [includeUnknowns] follows the leaving path's semantics: the terminal
     * leave (last item terminal / check resolved) always has no Unknowns left; the explicit
     * Resume-with-nothing-remaining and Abandon leaves carry the still-Unknown items into the
     * summary so their check entries live in the 结果摘要 (table 6.2a). On Abandon the undispatched
     * items (null outcome) never enter the summary — they are ordinary pending list rows again
     * (义务③)； the carried overview keeps its selection set and drafts unchanged, so nothing
     * hidden survives the dissolution.
     */
    private fun leaveImportBatchSubmitting(
        state: P503AppState.ImportBatchSubmitting,
        includeUnknowns: Boolean,
    ): P503AppState {
        val completed =
            state.items.filter { itemState ->
                when {
                    itemState.outcome == null -> false
                    itemState.outcome is ImportBatchItemOutcome.Unknown -> includeUnknowns
                    else -> true
                }
            }
        val summary =
            ImportBatchResultSummary(
                confirmedAt = state.confirmedAt,
                items = completed.map { ImportBatchResultItem(it.item, it.outcome!!) },
            )
        val view = state.overview.importReview ?: ImportReviewView()
        // D-376 batch 3A: the HIG completion is built from the SAME per-item outcomes the summary
        // carries (no optimistic "success"). Review B4: rejected and conflict items get their own
        // honest counts instead of silently vanishing from the summary.
        // Review B5: the imported month is the LATEST parseable time among CONFIRMED rows only —
        // a skipped/rejected/conflicted/unknown item must never move the visible month.
        val rowsById = view.rows.associateBy { it.candidateId }
        val months =
            completed
                .filter { entry -> entry.outcome is ImportBatchItemOutcome.Confirmed }
                .mapNotNull { entry -> rowsById[entry.item.candidateId]?.occurredAt?.let(::importCompletionMonth) }
                .sorted()
        val completion =
            HigImportCompletionSummary(
                confirmedCount = completed.count { it.outcome is ImportBatchItemOutcome.Confirmed },
                skippedCount = completed.count { it.outcome is ImportBatchItemOutcome.Skipped },
                unknownCount = completed.count { it.outcome is ImportBatchItemOutcome.Unknown },
                importedMonth = months.lastOrNull(),
                technicalLines =
                    buildList {
                        add("授权时间 ${importLocalTimeText(state.confirmedAt)}")
                        completed.forEachIndexed { index, entry ->
                            val reason =
                                when (val outcome = entry.outcome) {
                                    is ImportBatchItemOutcome.Confirmed -> "已入账"
                                    is ImportBatchItemOutcome.Rejected -> "未入账：${importBatchOutcomeReasonText(outcome.code)}"
                                    is ImportBatchItemOutcome.CheckConflict -> "核对冲突：${importBatchOutcomeReasonText(outcome.code)}"
                                    is ImportBatchItemOutcome.Skipped -> "已跳过：${importBatchOutcomeReasonText(outcome.code)}"
                                    ImportBatchItemOutcome.Unknown -> "结果未知，待核对"
                                    null -> "未派发"
                                }
                            add("第 ${index + 1} 条：$reason")
                        }
                    },
                rejectedCount = completed.count { it.outcome is ImportBatchItemOutcome.Rejected },
                conflictCount = completed.count { it.outcome is ImportBatchItemOutcome.CheckConflict },
            )
        return state.overview.copy(
            importReview = view.copy(batchResult = summary),
            // Only the HIG steps (stage != ENTRY) show the completion summary; the P8 batch
            // keeps its existing per-item result summary alone.
            higImportCompletion =
                if (state.overview.higImportStage != HigImportStage.ENTRY) {
                    completion
                } else {
                    state.overview.higImportCompletion
                },
            latestImportMonth = completion.importedMonth ?: state.overview.latestImportMonth,
            higAccountLinkLoading = false,
            higPendingAccountLinkKey = null,
        )
    }

    /** D-376 batch 3A: one source time's `YYYY-MM` in Asia/Shanghai; null when unparseable. */
    private fun importCompletionMonth(occurredAt: String): String? =
        runCatching { kotlin.time.Instant.parse(occurredAt) }
            .getOrNull()
            ?.let { instant -> com.unifiedledger.application.budgetMonthKey(MonthlyBuckets.bucketKey(instant)) }

    /**
     * P7-04.D: one Unknown item's replay verdict lands on the overview (the batch already left
     * with the summary retained; the check entry lives inside the 结果摘要). Confirmed/conflict
     * outcomes update the summary item in place; StillUnknown keeps it Unknown.
     */
    private fun reduceImportUnknownCheckResultOnOverview(
        state: P503AppState.OverviewEmpty,
        event: P503UiEvent.ImportUnknownItemCheckResult,
    ): P503AppState {
        val view = state.importReview ?: return state
        val summary = view.batchResult ?: return state
        val items =
            summary.items.map { entry ->
                if (entry.item.candidateId == event.item.candidateId && entry.outcome is ImportBatchItemOutcome.Unknown) {
                    when (val outcome = event.outcome) {
                        is ImportUnknownCheckOutcome.Confirmed -> entry.copy(outcome = ImportBatchItemOutcome.Confirmed(outcome.receipt))
                        is ImportUnknownCheckOutcome.Conflict -> entry.copy(outcome = ImportBatchItemOutcome.CheckConflict(outcome.code))
                        ImportUnknownCheckOutcome.StillUnknown -> entry
                    }
                } else {
                    entry
                }
            }
        // No Unknown summary item matched (or the verdict was StillUnknown): the state instance
        // stays untouched (absorbed).
        if (items == summary.items) return state
        return state.copy(importReview = view.copy(batchResult = summary.copy(items = items)))
    }

    // ---- P7-05 correction/void/recycle-bin transitions (D-156; spec sections 3.2-3.5/4.4) ----

    /**
     * P7-05.B: the independent correction surface (spec section 4.4). Only its designed events
     * react: the form update and the preview are pure draft/preview writes, the explicit confirm
     * sets the per-operation submitting marker (提交中不重入 — a duplicate confirm while one is in
     * flight is absorbed), and the typed result leaves on a determinate success while a rejection
     * / stale / identity conflict surfaces its own notice. A lost commit keeps the submitting
     * marker (the `UnknownCommit` discipline: no automatic retry, no requestId swap, no leave).
     * Cancel/Back return to the exact preserved overview (zero writes — a preview is never commit
     * permission). Every pre-existing event is absorbed (新态不发起录入/管理/导入流); `Exit` stays
     * unlisted (ISE, spec section 6.3 / P7-02 §6.2b).
     */
    private fun reduceTransactionEdit(
        state: P503AppState.TransactionEdit,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateTransactionCorrectionField -> state.copy(draft = state.draft.withUpdate(event.update))
            P503UiEvent.PreviewTransactionEdit -> state.copy(preview = transactionEditPreview(state.origin, state.draft))
            is P503UiEvent.ConfirmTransactionEdit ->
                // 提交中不重入: a second confirm while the first is in flight changes nothing.
                if (state.submitting) state else state.copy(requestId = event.requestId, submitting = true, notice = null)
            is P503UiEvent.TransactionEditResult -> reduceTransactionEditResult(state, event.result)
            // P7-05 (V-19; D-173): the manual re-check of a lost commit. A re-check REQUEST
            // (`outcome == NONE`) leaves the instance untouched — the P7-02 `RetryCommitStatusCheck`
            // affordance/intent it mirrors (不切态): the host owns the read-only resolve and its
            // single-flight guard, so the reducer must not mint a new instance under it. The host's
            // `Absent`/`Unavailable` landing carries the still-unknown outcome and records the
            // re-checkable marker; a landing on a surface that no longer holds a lost commit (not
            // submitting) is absorbed. Unlike P7-02's event this one is deliberately absorbed in
            // every other state too (see the absorbPreExisting list), not left to `unhandled`.
            is P503UiEvent.RetryP705CommitStatusCheck ->
                if (event.outcome == P705CommitCheckOutcome.NONE || !state.submitting) state else state.copy(checkOutcome = event.outcome)
            // Cancel/Back return to the preserved overview; a preview never blocks the zero-write
            // return. While a commit is in flight the surface must not leave (提交中不得离开, 沿
            // Submitting 语义), so the exit is absorbed and the host guards intercept the back.
            P503UiEvent.Cancel,
            P503UiEvent.Back,
            -> if (state.submitting) state else state.overview
            // A second OpenTransactionEdit while a surface is open stays on the open surface (the
            // UI affords no nested navigation).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            -> state
            else -> absorbPreExisting(state, event)
        }

    /**
     * P7-08 08.B-2 (D-221 §8 open item R-221-1; spec section 4.4): the annotation-edit surface.
     * Only its designed events react — a selection write is a pure draft write, and the explicit
     * confirm sets the per-operation submitting marker (提交中不重入). A determinate result stays on
     * the surface with its outcome surfaced (the page shows the accepted/no-change/rejected/conflict
     * line and the user leaves explicitly); the authoritative refresh is the host's job on a
     * determinate success. Nothing is ever silently swallowed.
     */
    private fun reduceTransactionAnnotationEdit(
        state: P503AppState.TransactionAnnotationEdit,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateAnnotationTagSelection ->
                state.copy(intent = state.intent.copy(tagIds = event.tagIds))
            is P503UiEvent.UpdateAnnotationMerchant ->
                state.copy(intent = state.intent.copy(merchantId = event.merchantId))
            P503UiEvent.ConfirmTransactionAnnotationEdit ->
                // 提交中不重入: a second confirm while the first is in flight changes nothing.
                if (state.submitting) state else state.copy(submitting = true, outcome = null)
            is P503UiEvent.TransactionAnnotationEditResult ->
                state.copy(submitting = false, outcome = event.outcome)
            // Cancel/Back return to the preserved overview; while a commit is in flight the surface
            // must not leave (提交中不得离开, the TransactionEdit precedent).
            P503UiEvent.Cancel,
            P503UiEvent.Back,
            -> if (state.submitting) state else state.overview
            // A second open of any surface while one is already open stays put (no nested
            // navigation), and the other surfaces' events are absorbed.
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.OpenTransactionAnnotationEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            -> state
            else -> absorbPreExisting(state, event)
        }

    /** P7-05.B: maps the real correction result family onto the surface (spec section 3.2). */
    private fun reduceTransactionEditResult(
        state: P503AppState.TransactionEdit,
        result: com.unifiedledger.application.CorrectTransactionVersionResult,
    ): P503AppState =
        when (result) {
            // Determinate success: leave to the preserved overview; the authoritative refresh
            // follows (the P5-04.4/P7-02 precedent, spec section 3.5).
            is com.unifiedledger.application.CorrectTransactionVersionResult.Created,
            is com.unifiedledger.application.CorrectTransactionVersionResult.NoChange,
            -> state.overview
            // The frozen stale surface is its own variant, never folded into Rejected.
            com.unifiedledger.application.CorrectTransactionVersionResult.StaleCurrentVersion ->
                state.copy(submitting = false, notice = P705Notice.StaleCurrentVersion)
            is com.unifiedledger.application.CorrectTransactionVersionResult.RequestIdentityConflict ->
                state.copy(submitting = false, notice = P705Notice.RequestIdentityConflict(result.identity.requestId))
            is com.unifiedledger.application.CorrectTransactionVersionResult.Rejected ->
                state.copy(submitting = false, notice = P705Notice.Rejected(result.code))
        }

    /**
     * P7-05 (D-228; spec sections 3/4.4): the transfer correction surface. Only its own field write
     * and the commit lifecycle react: the write is a pure draft write; the explicit confirm sets the
     * per-operation submitting marker (提交中不重入 - a duplicate confirm while one is in flight is
     * absorbed); the typed result leaves on a determinate success while a rejection / stale / identity
     * conflict surfaces its own notice; a lost commit keeps the marker (the `UnknownCommit`
     * discipline: no automatic retry, no requestId swap, no leave). Cancel/Back return to the exact
     * preserved overview - a preview is never commit permission, so it blocks nothing.
     *
     * [P503UiEvent.PreviewTransactionEdit] is absorbed here on purpose: the transfer preview needs the
     * current catalog's display names, which this IO-free reducer does not own, so the surface renders
     * it at render time (see [P503AppState.TransferEdit]).
     */
    private fun reduceTransferEdit(
        state: P503AppState.TransferEdit,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateTransferCorrectionField -> state.copy(draft = state.draft.withUpdate(event.update))
            is P503UiEvent.ConfirmTransactionEdit ->
                // 提交中不重入: a second confirm while the first is in flight changes nothing.
                if (state.submitting) state else state.copy(requestId = event.requestId, submitting = true, notice = null)
            is P503UiEvent.TransactionEditResult -> reduceTransferEditResult(state, event.result)
            // P7-05 (V-19; D-173): the manual re-check mirrors the ordinary surface - a REQUEST leaves
            // the instance untouched (the host owns the single-flight read), and only the absence /
            // unavailability landing records the re-checkable marker.
            is P503UiEvent.RetryP705CommitStatusCheck ->
                if (event.outcome == P705CommitCheckOutcome.NONE || !state.submitting) state else state.copy(checkOutcome = event.outcome)
            // Cancel/Back return to the preserved overview; while a commit is in flight the surface
            // must not leave (提交中不得离开), so the exit is absorbed and the host guards intercept
            // the back gesture.
            P503UiEvent.Cancel,
            P503UiEvent.Back,
            -> if (state.submitting) state else state.overview
            // A second transfer open while a surface is open stays on the open surface (the UI affords
            // no nested navigation).
            is P503UiEvent.OpenTransferEdit,
            -> state
            else -> absorbPreExisting(state, event)
        }

    /** P7-05 (D-228): maps the shared correction result family onto the transfer surface. */
    private fun reduceTransferEditResult(
        state: P503AppState.TransferEdit,
        result: com.unifiedledger.application.CorrectTransactionVersionResult,
    ): P503AppState =
        when (result) {
            // Determinate success: leave to the preserved overview; the authoritative refresh follows.
            is com.unifiedledger.application.CorrectTransactionVersionResult.Created,
            is com.unifiedledger.application.CorrectTransactionVersionResult.NoChange,
            -> state.overview
            // The frozen stale surface is its own variant, never folded into Rejected.
            com.unifiedledger.application.CorrectTransactionVersionResult.StaleCurrentVersion ->
                state.copy(submitting = false, notice = P705Notice.StaleCurrentVersion)
            is com.unifiedledger.application.CorrectTransactionVersionResult.RequestIdentityConflict ->
                state.copy(submitting = false, notice = P705Notice.RequestIdentityConflict(result.identity.requestId))
            is com.unifiedledger.application.CorrectTransactionVersionResult.Rejected ->
                state.copy(submitting = false, notice = P705Notice.Rejected(result.code))
        }

    /**
     * D-372 batch 4 (recovery §14-15): the route-replacement surface. It carries the READ-ONLY
     * preview it was opened with plus the user's choice of the MISSING side; the fixed side always
     * comes from the preview.
     *
     * Disciplines this transition pins:
     * - the explicit confirm freezes the host-minted [P503UiEvent.ConfirmRouteReplacement.requestId]
     *   for that ONE intent; a duplicate confirm while submitting is absorbed, and nothing here ever
     *   mints, swaps or reuses an id;
     * - a determinate success records the receipt and waits for the host's success re-read, so the
     *   page never shows a stale detail as if it were fresh; the success re-read failing keeps this
     *   surface with its request/receipt and disables a second commit;
     * - an Unknown outcome dispatches no result, so the submitting marker stays and the live draft is
     *   never re-derived into a second attempt (the UnknownCommit discipline, shared by shape only);
     * - a typed STALE rejection marks the preview stale and CLEARS the request, so the only way
     *   forward is an explicit preview re-read followed by a NEW explicit confirmation;
     * - Close/Back return to the exact preserved overview, never for a surface with a commit in
     *   flight (提交中不得离开).
     */
    private fun reduceRouteReplacement(
        state: P503AppState.RouteReplacement,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.CloseRouteReplacement,
            P503UiEvent.Back,
            -> if (state.submitting) state else state.overview
            is P503UiEvent.SelectRouteReplacementDestinationAccount -> {
                // MEMBERSHIP is the authorization rule: only an account from the CURRENT loaded,
                // currency-filtered, observed-excluded projection may become the target.
                val preview = state.preview
                val eligible =
                    preview != null &&
                        event.accountId in routeReplacementEligibleTransferAccountIds(preview, state.targetOptions)
                if (!eligible) {
                    state
                } else {
                    state.copy(target = RouteReplacementTargetDraft.Transfer(event.accountId), notice = state.notice.clearedForNewChoice())
                }
            }
            is P503UiEvent.SelectRouteReplacementOriginal -> {
                // The same membership rule against the CURRENT loaded + capacity-filtered candidates.
                val preview = state.preview
                val eligible =
                    preview != null &&
                        event.transactionId in routeReplacementEligibleOriginalIds(preview, state.refundCandidates.rows)
                if (!eligible) {
                    state
                } else {
                    state.copy(target = RouteReplacementTargetDraft.LinkedRefund(event.transactionId), notice = state.notice.clearedForNewChoice())
                }
            }
            P503UiEvent.RequestRouteReplacementRefundCandidatesMore ->
                // Single flight; the first read is allowed from the untouched page (offset 0), while a
                // page that already answered `hasMore = false` never asks again.
                if (state.refundCandidates.loading) {
                    state
                } else if (state.refundCandidates.pageOffset > 0 && !state.refundCandidates.hasMore) {
                    state
                } else {
                    state.copy(refundCandidates = state.refundCandidates.copy(loading = true, unavailable = false))
                }
            is P503UiEvent.RouteReplacementRefundCandidatesLanded ->
                if (event.readEpoch < state.acceptedReadEpoch) {
                    // An OLDER read (e.g. a page started before the latest refresh) is dropped whole.
                    state
                } else if (event.pageOffset < state.refundCandidates.pageOffset) {
                    state
                } else {
                    val landed =
                        state.copy(
                            refundCandidates =
                                RouteReplacementRefundCandidatePage(
                                    // A failed read keeps every already-loaded row; a retry of the SAME
                                    // offset replaces its own page; a newer offset appends.
                                    rows =
                                        when {
                                            event.unavailable -> state.refundCandidates.rows
                                            event.pageOffset == state.refundCandidates.pageOffset -> event.rows
                                            else -> state.refundCandidates.rows + event.rows
                                        },
                                    pageOffset = event.pageOffset,
                                    hasMore = event.hasMore,
                                    loading = false,
                                    unavailable = event.unavailable,
                                ),
                            acceptedReadEpoch = event.readEpoch,
                        )
                    landed.withEligibleTargetOrNone()
                }
            // The transfer options projection landed (read AFTER the explicit surface open). The token
            // guard already matched; the EPOCH decides which overlapping read wins (an older answer is
            // dropped), and a stale selection that is no longer a member is cleared.
            is P503UiEvent.RouteReplacementTargetOptionsLanded ->
                if (event.readEpoch < state.acceptedReadEpoch) {
                    state
                } else {
                    val landed =
                        state.copy(
                            targetOptions = event.options,
                            acceptedReadEpoch = event.readEpoch,
                        )
                    landed.withEligibleTargetOrNone()
                }
            is P503UiEvent.ConfirmRouteReplacement ->
                // 提交中不重入; a surface that already landed, went stale, failed its read-back or has
                // no completed target never starts a second commit. The id is stored verbatim — the
                // reducer never re-mints one. A NEW confirm clears any still-unknown marker.
                if (!routeReplacementCanConfirm(state)) {
                    state
                } else {
                    state.copy(
                        requestId = event.requestId,
                        submitting = true,
                        submitUnknown = false,
                        notice = null,
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                    )
                }
            is P503UiEvent.RouteReplacementResult -> routeReplacementResult(state, event.result)
            // A lost commit: the SAME request stays, the submitting marker stays, and THIS is the one
            // state in which the manual re-check is offered (a pending submit is not checkable).
            is P503UiEvent.RouteReplacementCommitUnresolved ->
                if (!state.submitting || state.receipt != null) {
                    state
                } else {
                    state.copy(submitUnknown = true)
                }
            // The captured generation is gone BEFORE anything was sent: nothing to re-check, discard
            // the frozen request and require a refreshed preview + a new explicit confirmation. A
            // submit that is already UNKNOWN must NEVER be cleared this way (the write may have
            // landed; only the status re-check may resolve it).
            is P503UiEvent.RouteReplacementLostGeneration ->
                if (state.receipt != null || state.submitUnknown) {
                    state
                } else {
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        stale = true,
                        requestId = null,
                        notice = RouteReplacementNotice.GraphChanged,
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                    )
                }
            // A PROVEN no-write refusal (the lease never ran): exit the submitting marker WITHOUT
            // claiming Unknown, release the frozen request and allow a new explicit confirmation. A
            // submit that is already UNKNOWN must NEVER be cleared this way: the same attempt may have
            // landed, so only the status re-check may resolve it.
            is P503UiEvent.RouteReplacementCommitNotSent ->
                if (state.receipt != null || state.submitUnknown) {
                    state
                } else {
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        requestId = null,
                        notice = RouteReplacementNotice.NotSent,
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                    )
                }
            // The host's success re-read landed: ONE transition into a fresh read-only detail whose
            // payload/history/preview were all read AFTER the replacement under a new lease in the
            // same generation.
            is P503UiEvent.RouteReplacementReadbackLanded ->
                P503AppState.TransactionDetail(
                    overview = state.overview,
                    originTab = state.overview.selectedTab,
                    transactionId = event.transactionId,
                    detail = event.detail,
                    annotationHistory = event.annotationHistory,
                    versionHistory = event.versionHistory,
                    returnTo = null,
                    routeReplacementPreview = event.preview,
                    routeReplacementTargetOptions = event.targetOptions,
                    // The verified read-back's generation becomes the fresh detail's captured preview
                    // generation, so a preview it carries stays confirmable on the same graph.
                    routeReplacementGraphGeneration = event.graphGeneration,
                )
            // The success re-read failed its completeness check: keep the request AND the receipt,
            // disable a second commit, and show the read-only check state.
            is P503UiEvent.RouteReplacementReadbackFailed ->
                state.copy(
                    submitting = false,
                    submitUnknown = false,
                    readbackFailed = true,
                    notice = RouteReplacementNotice.ReadbackFailed,
                )
            // The manual re-check: only a still-UNKNOWN outcome may be re-checked; a REQUEST (NONE)
            // mutates nothing; a determinate hit lands as the result event through the host.
            is P503UiEvent.RetryRouteReplacementStatusCheck ->
                when {
                    !state.submitUnknown -> state
                    event.outcome == RouteReplacementCheckOutcome.NONE -> state
                    else -> state.copy(checkOutcome = event.outcome)
                }
            // The explicit preview re-read: the OLD frozen request and target are discarded whole; a
            // null preview means nothing is offered any more, so confirm stays disabled. Its epoch is
            // the BARRIER of the re-read: every options/candidate read started before this landing is
            // older and is dropped by the epoch gates above; reads it triggers get larger epochs. A
            // refresh never overwrites a submitted/landed surface.
            is P503UiEvent.RouteReplacementPreviewRefreshed ->
                if (state.receipt != null || state.submitting || state.submitUnknown) {
                    state
                } else {
                    state.copy(
                        preview = event.preview,
                        targetOptions = event.targetOptions,
                        refundCandidates = event.refundCandidates,
                        target = RouteReplacementTargetDraft.None,
                        requestId = null,
                        receipt = null,
                        stale = false,
                        readbackFailed = false,
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                        acceptedReadEpoch = maxOf(state.acceptedReadEpoch, event.readEpoch),
                        notice = if (event.preview == null) RouteReplacementNotice.PreviewUnavailable else null,
                    )
                }
            // D-372 batch 4 (R4): this surface CARRIES the preserved overview (it is registered in
            // [P503AppState.carriedBudgetMonthOverview]), so a budget-month landing behind it is
            // APPLIED to that overview — the same write-back the TransactionDetail shape performs.
            // Without this branch the event reached the unhandled fallback and threw.
            is P503UiEvent.BudgetMonthLanded ->
                state.copy(overview = state.overview.copy(budgetView = event.result))
            else -> absorbPreExisting(state, event)
        }

    /**
     * D-372 batch 4 (review): drops a chosen target that is no longer a MEMBER of the surface's
     * current eligible set — after an options/candidate landing replaced the loaded projection, a
     * previously valid pick must not stay confirmable.
     */
    private fun P503AppState.RouteReplacement.withEligibleTargetOrNone(): P503AppState.RouteReplacement {
        val preview = preview ?: return this
        return when (preview.offer) {
            is com.unifiedledger.application.ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
                val draft = target as? RouteReplacementTargetDraft.Transfer ?: return this
                if (draft.destinationAccountId in routeReplacementEligibleTransferAccountIds(preview, targetOptions)) {
                    this
                } else {
                    copy(target = RouteReplacementTargetDraft.None)
                }
            }
            is com.unifiedledger.application.ImportRouteReplacementPreviewOffer.LinkedRefund -> {
                val draft = target as? RouteReplacementTargetDraft.LinkedRefund ?: return this
                if (draft.originalTransactionId in routeReplacementEligibleOriginalIds(preview, refundCandidates.rows)) {
                    this
                } else {
                    copy(target = RouteReplacementTargetDraft.None)
                }
            }
        }
    }

    /** D-372 batch 4: maps the command's typed result family onto the replacement surface. */
    private fun routeReplacementResult(
        state: P503AppState.RouteReplacement,
        result: com.unifiedledger.application.ImportRouteReplacementResult,
    ): P503AppState =
        when (result) {
            // Determinate success: the FIRST receipt is recorded; a duplicate/late determinate landing
            // on the same surface is absorbed whole so the host's effective-refresh + success re-read
            // side effects can only ever be armed once per request. `submitting` clears so the page
            // shows its "已提交，正在回读" state, while `receipt != null` keeps a second commit
            // impossible.
            is com.unifiedledger.application.ImportRouteReplacementResult.Replaced ->
                if (state.receipt != null) {
                    state
                } else {
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        receipt = result.receipt,
                        notice = null,
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                    )
                }
            is com.unifiedledger.application.ImportRouteReplacementResult.NoChange ->
                if (state.receipt != null) {
                    state
                } else {
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        receipt = result.receipt,
                        notice = null,
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                    )
                }
            is com.unifiedledger.application.ImportRouteReplacementResult.Rejected -> {
                val code = result.diagnostic.code
                if (result.diagnostic.severity == ROUTE_REPLACEMENT_STALE_SEVERITY) {
                    // A stale rejection wrote nothing: keep the surface, drop the frozen request, and
                    // require an explicit preview re-read + a NEW confirmation.
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        stale = true,
                        requestId = null,
                        notice = RouteReplacementNotice.Stale(code),
                        checkOutcome = RouteReplacementCheckOutcome.NONE,
                    )
                } else if (code == ROUTE_REPLACEMENT_IDENTITY_CONFLICT_CODE) {
                    // The conflicting identity is shown, but the frozen route basis can never be
                    // re-confirmed: mark the preview stale so ONLY an explicit preview re-read can
                    // start the next authorization flow.
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        stale = true,
                        requestId = null,
                        notice =
                            RouteReplacementNotice.RequestIdentityConflict(
                                result.diagnostic.location.requestId
                                    ?: state.requestId
                                    ?: com.unifiedledger.application.ImportRequestId(""),
                            ),
                    )
                } else {
                    // Zero writes; the safe diagnostic/detail codes are shown and the user may correct
                    // the choice (or reload the preview) and confirm again with a NEW request id.
                    state.copy(
                        submitting = false,
                        submitUnknown = false,
                        requestId = null,
                        notice = RouteReplacementNotice.Rejected(code, result.detailCode),
                    )
                }
            }
        }

    /**
     * P7-05.C: the void confirmation page (spec section 4.4). Only its designed events react:
     * the reason-field write is a pure draft write, the explicit confirm sets the per-operation
     * submitting marker (提交中不重入), and the typed result leaves on a determinate success while a
     * rejection / identity conflict surfaces its notice. A lost commit keeps the marker (the
     * `UnknownCommit` discipline). Cancel/Back return to the exact preserved overview (zero
     * writes). Every pre-existing event is absorbed; `Exit` stays unlisted (ISE).
     */
    private fun reduceVoidConfirm(
        state: P503AppState.VoidConfirm,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateVoidReasonField -> state.copy(reason = state.reason.withUpdate(event.update))
            is P503UiEvent.ConfirmVoid ->
                if (state.submitting) state else state.copy(requestId = event.requestId, submitting = true, notice = null)
            is P503UiEvent.TransactionVoidResult -> reduceTransactionVoidResult(state, event.result)
            // P7-05 (V-19; D-173): see [reduceTransactionEdit]'s re-check branch.
            is P503UiEvent.RetryP705CommitStatusCheck ->
                if (event.outcome == P705CommitCheckOutcome.NONE || !state.submitting) state else state.copy(checkOutcome = event.outcome)
            P503UiEvent.Cancel,
            P503UiEvent.Back,
            -> if (state.submitting) state else state.overview
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            -> state
            else -> absorbPreExisting(state, event)
        }

    /** P7-05.C: maps the real void result family onto the void page. */
    private fun reduceTransactionVoidResult(
        state: P503AppState.VoidConfirm,
        result: com.unifiedledger.application.VoidTransactionResult,
    ): P503AppState =
        when (result) {
            is com.unifiedledger.application.VoidTransactionResult.Created,
            is com.unifiedledger.application.VoidTransactionResult.NoChange,
            -> state.overview
            is com.unifiedledger.application.VoidTransactionResult.RequestIdentityConflict ->
                state.copy(submitting = false, notice = P705Notice.RequestIdentityConflict(result.identity.requestId))
            is com.unifiedledger.application.VoidTransactionResult.Rejected ->
                state.copy(submitting = false, notice = P705Notice.Rejected(result.code))
        }

    /**
     * P7-05.C: the recycle-bin list plus its nested restore confirmation (spec section 4.4). The
     * list read result replaces the projection (a typed failure keeps the previous rows and
     * surfaces nothing new — the read projection carries its own InvalidState/Unavailable); one
     * row opens the nested [RestoreConfirm]; its reason write/confirm/result follow the void
     * page's discipline; a determinate restore success returns to the preserved overview (the
     * authoritative refresh follows); Close/Back return to the preserved overview with zero
     * writes. A restore commit in flight keeps the bin on screen: every leave path — including the
     * close of the nested sub-state and the Back that closes it first — is absorbed while
     * `restore.submitting` is set (提交中不得离开, 沿 Submitting 语义), mirroring the correction and
     * void surfaces. Every pre-existing event is absorbed; `Exit` stays unlisted (ISE).
     */
    private fun reduceRecycleBin(
        state: P503AppState.RecycleBin,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.RecycleBinResult -> state.copy(rows = event.result)
            // CloseRecycleBin leaves for the preserved overview only when no restore commit is in
            // flight; a submitting restore absorbs the exit so a lost commit keeps its marker.
            P503UiEvent.CloseRecycleBin ->
                if (state.restore?.submitting == true) state else state.overview
            // Back closes an open nested restore confirmation first (the catalog-dialog Back
            // precedent) and only leaves the bin when no sub-state is open — both while a restore
            // commit is not in flight.
            P503UiEvent.Back ->
                if (state.restore?.submitting == true) {
                    state
                } else if (state.restore != null) {
                    state.copy(restore = null)
                } else {
                    state.overview
                }
            is P503UiEvent.OpenRestoreConfirm ->
                // One row opens the nested restore confirmation (a second open while one is
                // already shown stays on the open sub-state — the UI affords no nested nesting).
                if (state.restore != null) {
                    state
                } else {
                    state.copy(restore = RestoreConfirm(transactionId = event.transactionId))
                }
            is P503UiEvent.UpdateRestoreReasonField ->
                state.restore?.let { state.copy(restore = it.copy(reason = it.reason.withUpdate(event.update))) } ?: state
            is P503UiEvent.ConfirmRestore ->
                state.restore?.let {
                    if (it.submitting) state else state.copy(restore = it.copy(requestId = event.requestId, submitting = true, notice = null))
                } ?: state
            is P503UiEvent.TransactionRestoreResult ->
                state.restore?.let { reduceRestoreResult(state, it, event.result) } ?: state
            // P7-05 (V-19; D-173): the nested restore commit's manual re-check. A re-check REQUEST
            // (`outcome == NONE`) leaves the instance untouched (the P7-02 precedent, 不切态); the
            // host's `Absent`/`Unavailable` landing records the still-unknown marker on the nested
            // sub-state. A landing with no sub-state or without a lost commit in flight is absorbed.
            is P503UiEvent.RetryP705CommitStatusCheck ->
                state.restore?.let { restore ->
                    if (event.outcome == P705CommitCheckOutcome.NONE || !restore.submitting) {
                        state
                    } else {
                        state.copy(restore = restore.copy(checkOutcome = event.outcome))
                    }
                } ?: state
            // Closing the nested sub-state keeps the bin list exactly as it was (zero writes); a
            // submitting restore absorbs the close (提交中不得离开).
            P503UiEvent.CloseRestoreConfirm ->
                if (state.restore?.submitting == true) state else state.copy(restore = null)
            // A second OpenRecycleBin while the bin is open refreshes the projection in place
            // (the bin is already the open surface; the UI affords no nested navigation).
            is P503UiEvent.OpenRecycleBin -> state.copy(rows = event.result)
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            -> state
            // P1-2 fix round: a budget read completing behind this carried-overview surface is
            // APPLIED to the preserved overview (never absorbed, never ISE), so returning to
            // the overview shows the fresh payload.
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            else -> absorbPreExisting(state, event)
        }

    /**
     * P7-06 06.B (D-177; spec sections 3/6): the backup-export surface — and, P8-00 b2 (the
     * 2026-11-08 user ruling), the drawer's restore CARRIER. [OpenBackupExport] and every
     * non-surface event are absorbed by [backupExportEventAbsorbed] before reaching here, so
     * this reducer sees its own four events plus the one carrier route. A password write stays
     * in memory; Confirm sets the `running` marker (a duplicate confirm is absorbed, 提交中不重入)
     * and clears any previous outcome; a landed result clears the marker and records the typed
     * outcome; Close returns to the preserved overview only when no export is running (提交中
     * 不得离开, the P7-05 Submitting discipline). Every pre-existing event is absorbed; `Exit`
     * stays unlisted (ISE).
     *
     * P8-00 b2: [P503UiEvent.OpenBackupRestore] has its drawer-carrier route HERE. The side
     * drawer's 备份与恢复 row opens this export face; the same event issued on it opens the
     * restore surface directly, carrying the export face's overview — which IS the live overview
     * ([P503AppState.BackupExport.overview]), so every restore exit restores it exactly. The
     * restore flow itself (preflight/confirm switch) is untouched: a pure entry migration off
     * the HOME overview, whose entry affordance this batch removes. The family guard amendment
     * admits the event only here and on OverviewEmpty; `OpenBackupExport` arriving ON this
     * surface stays absorbed — the carrier route is one-directional.
     */
    private fun reduceBackupExport(
        state: P503AppState.BackupExport,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // The drawer carrier route: the restore surface opens off the export face, carrying
            // the preserved (live) overview. The restore family guard admits this event here and
            // on OverviewEmpty only; the export surface's own events keep their exact shapes.
            P503UiEvent.OpenBackupRestore -> P503AppState.BackupRestore(overview = state.overview)
            is P503UiEvent.UpdateBackupPassword -> state.copy(password = event.password)
            P503UiEvent.ConfirmBackupExport ->
                if (state.running) state else state.copy(running = true, outcome = null)
            is P503UiEvent.BackupExportResultLanded -> state.copy(running = false, outcome = event.result)
            // Close (and Back) leave for the preserved overview only when no export is in flight; a
            // running export absorbs the exit so a lost/cancelled commit keeps its marker.
            P503UiEvent.CloseBackupExport, P503UiEvent.Back -> if (state.running) state else state.overview
            // P1-2 fix round: a budget read completing behind this carried-overview surface is
            // APPLIED to the preserved overview (never absorbed, never ISE), so returning to
            // the overview shows the fresh payload.
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            else -> absorbPreExisting(state, event)
        }

    /**
     * P7-06 06.D (D-182; spec sections 3/5.5/6): the restore confirm & switch surface. The family
     * absorb guard has already filtered everything to this surface's own six events. A password
     * write stays in memory; each phase's confirm sets its own marker and clears the other phase's
     * banner (提交中不重入); a landed preflight fills the 7-field preview and binds the opaque token
     * on success, or records the typed banner; a landed switch either COMMITS (closing back to the
     * preserved overview — the committed closeout; the host triggers the authoritative refresh),
     * REPORTS (rolled back / stale / postponed / aborted keep the surface with a typed banner), or
     * ESCALATES a [BackupRestoreSwitchResult.RecoveryRequired] to the session-terminal face. Close
     * leaves only when no operation is running (提交中不得离开). Every pre-existing event is
     * absorbed; `Exit` stays unlisted (ISE).
     */
    private fun reduceBackupRestore(
        state: P503AppState.BackupRestore,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateRestorePassword -> state.copy(password = event.password)
            P503UiEvent.ConfirmRestorePreflight ->
                if (state.runningPreflight || state.runningConfirm) state else state.copy(runningPreflight = true, preflightOutcome = null)
            is P503UiEvent.RestorePreflightLanded ->
                when (val result = event.result) {
                    is RestorePreflightResult.PreviewReady ->
                        state.copy(runningPreflight = false, preflightOutcome = result, preview = result.summary, token = result.token)
                    else -> state.copy(runningPreflight = false, preflightOutcome = result)
                }
            P503UiEvent.ConfirmBackupRestoreSwitch ->
                if (state.runningConfirm || state.runningPreflight || state.token == null) {
                    state
                } else {
                    state.copy(runningConfirm = true, confirmOutcome = null, preflightOutcome = null)
                }
            is P503UiEvent.RestoreSwitchResultLanded ->
                when (val result = event.result) {
                    // Committed closeout: the switch is durable, the journal removed, the new graph
                    // open and read back — the surface closes to the preserved overview and the
                    // host triggers the authoritative refresh on the new generation (spec 3.9).
                    is BackupRestoreSwitchResult.Committed -> state.overview
                    // Session-terminal: a rollback that also failed leaves the runtime Closed or
                    // StartupError; no business event may continue (the P3-2 composition obligation).
                    is BackupRestoreSwitchResult.RecoveryRequired -> P503AppState.RestoreSessionTerminal(result.cause)
                    else -> state.copy(runningConfirm = false, confirmOutcome = result)
                }
            // Close (and Back) leave for the preserved overview only when neither phase is running.
            P503UiEvent.CloseBackupRestore, P503UiEvent.Back ->
                if (state.runningPreflight || state.runningConfirm) state else state.overview
            // P1-2 fix round: a budget read completing behind this carried-overview surface is
            // APPLIED to the preserved overview (never absorbed, never ISE).
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            else -> absorbPreExisting(state, event)
        }

    /**
     * P8-05 批 b (D-331 spec sections 4 批 b / D-E9-D-E11): the readable-export surface. The
     * family absorb guard has already filtered everything to this surface's own six events.
     * Confirm sets the `running` marker and clears any previous outcome (a duplicate start is
     * absorbed, 提交中不重入); a progress landing refreshes the D-E9 counters (exported so far /
     * the exact denominator); RequestReadableExportCancel records the user's cooperative cancel
     * request (honest affordance; a second request is absorbed) without leaving the running
     * marker — the walk itself lands the typed Cancelled at the next page boundary; a landed
     * result clears the marker, the cancel request and the progress pair, and records the typed
     * outcome (success is ONLY Succeeded — the empty ledger is the honest 已导出 0 笔); Close and
     * Back leave for the preserved overview only when no export is running (提交中不得离开).
     * Every pre-existing event is absorbed; `Exit` stays unlisted (ISE).
     */
    private fun reduceReadableExport(
        state: P503AppState.ReadableExport,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            P503UiEvent.ConfirmReadableExport ->
                if (state.running) {
                    state
                } else {
                    state.copy(running = true, outcome = null, exportedRows = 0L, totalRows = 0, cancelRequested = false)
                }
            is P503UiEvent.ReadableExportProgressLanded -> state.copy(exportedRows = event.exportedRows, totalRows = event.totalRows)
            P503UiEvent.RequestReadableExportCancel ->
                if (state.running && !state.cancelRequested) state.copy(cancelRequested = true) else state
            is P503UiEvent.ReadableExportResultLanded ->
                state.copy(running = false, cancelRequested = false, exportedRows = 0L, totalRows = 0, outcome = event.result)
            // Close (and Back) leave for the preserved overview only when no export is in flight; a
            // running export absorbs the exit so a lost/cancelled commit keeps its marker.
            P503UiEvent.CloseReadableExport, P503UiEvent.Back -> if (state.running) state else state.overview
            // P1-2 fix round: a budget read completing behind this carried-overview surface is
            // APPLIED to the preserved overview (never absorbed, never ISE), so returning to
            // the overview shows the fresh payload.
            is P503UiEvent.BudgetMonthLanded -> state.copy(overview = state.overview.copy(budgetView = event.result))
            else -> absorbPreExisting(state, event)
        }

    /**
     * P7-06 06.D (D-182): the session-terminal face absorbs EVERY event — the runtime behind it is
     * Closed or StartupError (the RecoveryRequired shape), so there is no continuation to route to.
     * The only exit is the platform exit affordance the face renders (the host wires it directly,
     * outside the reducer).
     */
    private fun reduceRestoreSessionTerminal(
        state: P503AppState.RestoreSessionTerminal,
        @Suppress("UNUSED_PARAMETER") event: P503UiEvent,
    ): P503AppState = state

    /** P7-05.C: maps the merged void/restore result family onto the nested restore sub-state. */
    private fun reduceRestoreResult(
        state: P503AppState.RecycleBin,
        restore: RestoreConfirm,
        result: com.unifiedledger.application.VoidTransactionResult,
    ): P503AppState =
        when (result) {
            // Determinate success: close the sub-state and leave the bin for the preserved
            // overview; the authoritative refresh follows.
            is com.unifiedledger.application.VoidTransactionResult.Created,
            is com.unifiedledger.application.VoidTransactionResult.NoChange,
            -> state.overview
            is com.unifiedledger.application.VoidTransactionResult.RequestIdentityConflict ->
                state.copy(restore = restore.copy(submitting = false, notice = P705Notice.RequestIdentityConflict(result.identity.requestId)))
            is com.unifiedledger.application.VoidTransactionResult.Rejected ->
                state.copy(restore = restore.copy(submitting = false, notice = P705Notice.Rejected(result.code)))
        }

    /**
     * P7-05: the shared absorb tail of the three new surfaces. Every pre-existing event is
     * absorbed (the new states never start an entry/catalog/import/monthly flow); every
     * pre-existing unlisted combination keeps its frozen `unhandled` behavior (G-B), so this
     * helper only lists combinations that were already absorbed in the P7-03/P7-04 states.
     *
     * P1-A fix (06.B review): the P7-05 correction/void/recycle-bin family is ALSO listed here.
     * The three P7-05 reducers handle those events explicitly BEFORE reaching this tail, so adding
     * them is a no-op for them; it is what keeps the new BackupExport surface from reaching
     * `unhandled` → ISE when a P7-05 event lands on it (e.g. the HOME overview renders 回收站 and
     * 导出备份 together, so a recycle-bin read dispatched before the export entry opened lands on
     * the export state). Enumerated explicitly rather than folded into a catch-all so the frozen
     * `unhandled` discipline for genuinely unlisted combinations is preserved.
     */
    private fun absorbPreExisting(
        state: P503AppState,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.SelectTab,
            P503UiEvent.StartNewExpense,
            is P503UiEvent.StartNewExpensePrefill,
            is P503UiEvent.UpdateAmount,
            is P503UiEvent.UpdatePaymentAccount,
            is P503UiEvent.UpdateCategory,
            is P503UiEvent.UpdateOccurredAt,
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            is P503UiEvent.OpenAccountCreateDialog,
            is P503UiEvent.OpenAccountRenameDialog,
            is P503UiEvent.OpenCategoryGroupDialog,
            is P503UiEvent.OpenCategoryAppendChildDialog,
            is P503UiEvent.OpenCategoryRenameDialog,
            is P503UiEvent.OpenCategoryDeleteDialog,
            is P503UiEvent.ManageAccountActive,
            is P503UiEvent.ManageCategoryActive,
            is P503UiEvent.EnableCategoryGroup,
            is P503UiEvent.UpdateCatalogFormText,
            is P503UiEvent.UpdateCatalogFormSecondaryText,
            is P503UiEvent.UpdateCatalogFormKind,
            P503UiEvent.DismissCatalogDialog,
            P503UiEvent.DismissCatalogNotice,
            is P503UiEvent.CatalogCommandCompleted,
            is P503UiEvent.CatalogSnapshotRefreshed,
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // P7-05 (V-19; D-173): the manual re-check intent belongs to the three P7-05 surfaces
            // (it is their own designed event there); everywhere else it is absorbed, mirroring the
            // P7-02 `RetryCommitStatusCheck` AFFORDANCE/INTENT but deliberately NOT its absorption
            // shape: P7-02's event is not listed in Ready/OverviewEmpty (it reaches `unhandled` →
            // ISE there), while this one is absorbed in every state — a safer, state-preserving
            // choice that can never crash the app on a late/stale dispatch.
            is P503UiEvent.RetryP705CommitStatusCheck,
            is P503UiEvent.Continue,
            P503UiEvent.Cancel,
            P503UiEvent.Confirm,
            P503UiEvent.RetrySubmission,
            P503UiEvent.RetryRefresh,
            P503UiEvent.RetryCommitStatusCheck,
            P503UiEvent.AbandonConflict,
            is P503UiEvent.SubmissionResult,
            is P503UiEvent.CommitStatusResolved,
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            // P8-05 批 b: the readable-export family is absorbed on every pre-existing surface
            // (the "new events never ISE" discipline; the same central-guard tail shape the
            // backup-export family rides through its own absorb lists). The new surface's own
            // reducer handles these BEFORE reaching this tail, so listing them here is a no-op
            // for it and keeps every other state honest.
            P503UiEvent.OpenReadableExport,
            P503UiEvent.ConfirmReadableExport,
            is P503UiEvent.ReadableExportProgressLanded,
            P503UiEvent.RequestReadableExportCancel,
            is P503UiEvent.ReadableExportResultLanded,
            P503UiEvent.CloseReadableExport,
            -> state
            else -> unhandled(state, event)
        }

    private fun reduceEditing(
        state: P503AppState.Editing,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateAmount ->
                state.copy(draft = state.draft.withAmountText(event.text))
            is P503UiEvent.UpdatePaymentAccount ->
                state.copy(draft = state.draft.withPrimaryAccount(event.accountId))
            is P503UiEvent.UpdateCategory ->
                state.copy(draft = state.draft.withCategory(event.categoryId))
            is P503UiEvent.UpdateOccurredAt ->
                state.copy(draft = state.draft.withOccurredAt(event.instant))
            // P7-02 S-2/E-1: the frozen retention matrix is the single implementation; an
            // unsupported target type leaves the state untouched.
            is P503UiEvent.SelectEntryType ->
                EntryFieldRetention.switchType(state.draft, event.type)?.let { state.copy(draft = it) } ?: state
            // P7-02 S-4 note write.
            is P503UiEvent.UpdateNote ->
                state.copy(draft = state.draft.withNote(event.text))
            // P7-08 08.B-2 (spec section 4.1): the optional tag/merchant association writes. Pure
            // draft writes — the commit re-validates the ids against the in-transaction authority.
            is P503UiEvent.UpdateTagSelection ->
                state.copy(draft = state.draft.withTagIds(event.tagIds))
            is P503UiEvent.UpdateMerchant ->
                state.copy(draft = state.draft.withMerchantId(event.merchantId))
            is P503UiEvent.UpdateReceivingAccount ->
                state.copy(draft = state.draft.withPrimaryAccount(event.accountId))
            is P503UiEvent.UpdateIncomeCategory ->
                state.copy(draft = state.draft.withCategory(event.categoryId))
            is P503UiEvent.UpdateTransferSourceAccount ->
                state.copy(draft = state.draft.withTransferSourceAccount(event.accountId))
            is P503UiEvent.UpdateTransferDestinationAccount ->
                state.copy(draft = state.draft.withTransferDestinationAccount(event.accountId))
            is P503UiEvent.UpdateTransferDestinationCredit ->
                state.copy(draft = state.draft.withTransferDestinationCredit(event.text))
            is P503UiEvent.UpdateTransferFee ->
                state.copy(draft = state.draft.withTransferFee(event.text))
            is P503UiEvent.UpdateTransferFeeCategory ->
                state.copy(draft = state.draft.withTransferFeeCategory(event.categoryId))
            is P503UiEvent.UpdateLendCounterparty ->
                state.copy(draft = state.draft.withLendCounterparty(event.counterpartyId))
            is P503UiEvent.UpdateLendFundingAccount ->
                state.copy(draft = state.draft.withLendFundingAccount(event.accountId))
            is P503UiEvent.UpdateLendAmount ->
                state.copy(draft = state.draft.withLendAmount(event.text))
            is P503UiEvent.UpdateCollectCounterparty ->
                state.copy(draft = state.draft.withCollectCounterparty(event.counterpartyId))
            is P503UiEvent.UpdateCollectDestinationAccount ->
                state.copy(draft = state.draft.withCollectDestinationAccount(event.accountId))
            is P503UiEvent.UpdateCollectTotal ->
                state.copy(draft = state.draft.withCollectTotal(event.text))
            is P503UiEvent.UpdateCollectPrincipal ->
                state.copy(draft = state.draft.withCollectPrincipal(event.text))
            is P503UiEvent.UpdateCollectInterest ->
                state.copy(draft = state.draft.withCollectInterest(event.text))
            is P503UiEvent.UpdateCollectInterestCategory ->
                state.copy(draft = state.draft.withCollectInterestCategory(event.categoryId))
            // P8-03 i2b (D-312; spec sections 2.2/2.3): the refund candidate events. A non-refund
            // draft keeps the state unchanged (these events only ever belong to a refund editor).
            is P503UiEvent.SelectRefundOriginal ->
                (state.draft as? RefundReceiptDraft)
                    ?.let { state.copy(draft = it.copy(originalTransactionId = event.transactionId)) }
                    ?: state
            is P503UiEvent.RefundCandidatesLoaded ->
                if (state.draft is RefundReceiptDraft) state.copy(refundCandidates = event.result) else state
            P503UiEvent.RetryRefundCandidates ->
                if (state.draft is RefundReceiptDraft) {
                    state.copy(refundCandidates = null, refundCandidatesAttempt = state.refundCandidatesAttempt + 1)
                } else {
                    state
                }
            // P702SPEC-03: the editor-local counterparty create/rename form.
            P503UiEvent.OpenCounterpartyCreateDialog ->
                state.copy(counterpartyDialog = CounterpartyDialog.Create())
            is P503UiEvent.OpenCounterpartyRenameDialog ->
                state.copy(counterpartyDialog = CounterpartyDialog.Rename(event.counterpartyId, event.currentName, ""))
            is P503UiEvent.UpdateCounterpartyFormText ->
                state.copy(
                    counterpartyDialog =
                        when (val dialog = state.counterpartyDialog) {
                            is CounterpartyDialog.Create -> dialog.copy(nameText = event.text)
                            is CounterpartyDialog.Rename -> dialog.copy(nameText = event.text)
                            null -> null
                        },
                )
            P503UiEvent.DismissCounterpartyDialog ->
                state.copy(counterpartyDialog = null)
            // P1-4: the payment-account options can arrive after the editor opened (a cold-start
            // catalog load). Fill the first sorted available payment account ONCE while the draft's
            // account is still empty; a user-picked account is never overwritten.
            is P503UiEvent.CatalogSnapshotLoaded -> {
                val draft = state.draft
                if (draft is ExpenseDraft && draft.paymentAccountId == null) {
                    val accountId =
                        EntryPinOrdering
                            .sortAccounts(event.snapshot.manageableAccounts, state.pinnedTargets)
                            .firstOrNull { account -> account.kind == AccountKind.ASSET && account.active }
                            ?.accountId
                    if (accountId != null) state.copy(draft = draft.copy(paymentAccountId = accountId)) else state
                } else {
                    state
                }
            }
            // P7-02.D E-3: evaluating an expression writes the preview only — the reducer never
            // silently rewrites the amount text; the calculator shows the exact result (or the
            // typed rejection) first and the user confirms explicitly.
            is P503UiEvent.EvaluateEntryExpression ->
                when (val result = expressionEvaluator.evaluate(event.expression, currency)) {
                    is EntryExpressionEvaluator.Result.Valid ->
                        state.copy(
                            expressionPreview =
                                ExpressionPreview.Valid(
                                    result.minorUnits,
                                    formatMinorUnits(result.minorUnits, currency.precision),
                                ),
                        )
                    is EntryExpressionEvaluator.Result.Invalid ->
                        state.copy(expressionPreview = ExpressionPreview.Invalid(result.code))
                }
            // P7-02.D E-3: applying a valid preview is the only path that edits the amount from
            // the calculator; a missing or invalid preview leaves the state untouched.
            P503UiEvent.ApplyExpressionResult ->
                when (val preview = state.expressionPreview) {
                    is ExpressionPreview.Valid ->
                        state.copy(draft = state.draft.withAmountText(preview.displayText), expressionPreview = null)
                    else -> state
                }
            // P7-02.D E-4: pin toggles belong to the overview lists; absorbed here (§6.2a).
            is P503UiEvent.TogglePin -> state
            // A-PERF (APQUAL-01): the layer-2 background current-state read's completion events
            // are absorbed here (the reduceImportCandidateDetail absorb precedent): the editor's
            // draft, requestId and overview stay untouched; a completed refresh lands when the
            // flow closes back to the overview.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            -> state
            // D-S4-1-3 (spec §12.1): an editor the HIG result face's 「再记一笔」 started carries NO
            // overview (a transient result object holds none), so the completion leg's authoritative
            // refresh is what returns that draft's surface to the overview. Every pre-existing
            // editor carries one and absorbs the refresh exactly as before. This is its OWN arm:
            // the initial-load pair above stays the plain absorption it was (P1 r1 — a merged arm
            // has no union type, so `event.currentState` would not resolve there).
            is P503UiEvent.RefreshResult ->
                if (state.overview == null) {
                    P503AppState.OverviewEmpty(
                        state = event.currentState,
                        selectedTab = state.originTab,
                        retainedIntent = event.retainedIntent,
                        pinnedTargets = event.pinnedTargets ?: state.pinnedTargets,
                    )
                } else {
                    state
                }
            is P503UiEvent.RefreshFailed,
            -> state
            // P7-03.C/D: the read-only ledger-view events are absorbed inside the editor (§6.2a).
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed here too (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            is P503UiEvent.Continue ->
                // P8-03 i2b (D-312; spec section 2.2): this is the SINGLE production call site of
                // the frozen entry-type gate (spec residual 4). An unsupported type never advances
                // to the confirmation page; it stays in the editor with its (already allocated)
                // requestId retained, exactly like a field error.
                if (validateEntryTypeSupported(state.draft.entryType) == null && validation.isValid(state.draft, currency)) {
                    // P8-03 i2b (D-312; spec section 2.2): a refund's inherited category and its
                    // original-transaction line come from the candidate page this editor already
                    // holds — the user never picked either, and the host's category label is empty
                    // for a refund. An unresolved candidate falls back to the draft id values.
                    val refundOriginal =
                        (state.draft as? RefundReceiptDraft)?.originalTransactionId?.let { originalId ->
                            (state.refundCandidates as? ManualRefundCandidatesResult.Loaded)
                                ?.candidates
                                ?.firstOrNull { it.transactionId == originalId }
                        }
                    P503AppState.AwaitingConfirmation(
                        refundCandidates = state.refundCandidates,
                        draft = state.draft,
                        requestId = event.requestId,
                        overview = state.overview,
                        originTab = state.originTab,
                        // P5-04.3: host-resolved display labels; fall back to the draft id
                        // values when an option (or its label) is absent.
                        paymentAccountLabel = event.paymentAccountLabel ?: state.draft.primaryAccountId?.value ?: "",
                        categoryLabel = refundOriginal?.categoryName ?: event.categoryLabel ?: state.draft.categoryId?.value ?: "",
                        // A-02 FIX-CONFIRM-1: the type-owned labels; a type that owns no such row
                        // keeps null, and an unresolved object falls back to its draft id.
                        destinationAccountLabel =
                            event.destinationAccountLabel ?: (state.draft as? TransferDraft)?.destinationAccountId?.value,
                        counterpartyLabel =
                            event.counterpartyLabel
                                ?: (state.draft as? LendDraft)?.counterpartyId?.value
                                ?: (state.draft as? CollectDraft)?.counterpartyId?.value,
                        // P8-03 i2b (D-312; spec section 2.2): `date · category`, or the raw
                        // original id when the candidate page no longer resolves it.
                        originalTransactionLabel =
                            (state.draft as? RefundReceiptDraft)?.let { draft ->
                                refundOriginal?.let { "${occurredAtLocalDateText(it.occurredAt)} · ${it.categoryName}" }
                                    ?: draft.originalTransactionId?.value
                                    ?: ""
                            },
                        pinnedTargets = state.pinnedTargets,
                        // A-02 FIX-MONTH-2 (D-152): see the StartNewExpense carry.
                        selectedMonth = state.selectedMonth,
                        selectableMonths = state.selectableMonths,
                        monthlyActivity = state.monthlyActivity,
                    )
                } else {
                    // Field error retains input and the (already allocated) requestId.
                    state.copy(requestId = event.requestId)
                }
            // System back closes the editor flow back to the originating overview tab,
            // dropping the draft (P5-04.2). Only reachable with a non-null overview.
            // A-02 FIX-PIN-2: the rebuilt overview carries the flow's pin set, so returning to
            // the management lists keeps the pin marks (and their action direction) intact.
            P503UiEvent.Back ->
                // A-02 FIX-MONTH-2 (D-152): the Back rebuild restores the pre-editor monthly
                // snapshot (payload, cursor, domain) with monthlyReloadRequired = false.
                P503AppState.OverviewEmpty(checkNotNull(state.overview), state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            else -> unhandled(state, event)
        }

    private fun reduceAwaitingConfirmation(
        state: P503AppState.AwaitingConfirmation,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // Cancelling an unsubmitted draft abandons the save intent; the requestId may
            // be discarded and a later Continue allocates a new one (spec 7.4).
            P503UiEvent.Cancel ->
                P503AppState.Editing(draft = state.draft, requestId = null, overview = state.overview, originTab = state.originTab, refundCandidates = state.refundCandidates, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            P503UiEvent.Confirm ->
                P503AppState.Submitting(draft = state.draft, requestId = state.requestId, overview = state.overview, originTab = state.originTab, refundCandidates = state.refundCandidates, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // A second confirm can arrive from a queued UI event after the first event has
            // already been handled. Keep the intent locked to the existing confirmation.
            is P503UiEvent.Continue -> state
            // P7-02: entry-field intents are absorbed while awaiting confirmation (§6.2a).
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P7-03.C/D: the read-only ledger-view events are absorbed here too (§6.2a).
            // A-PERF (APQUAL-01): the layer-2 background current-state read's completion events
            // are absorbed here (the reduceImportCandidateDetail absorb precedent): the state's
            // own draft/flow stays untouched; a completed refresh lands on the overview states.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed here too (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            // System back drops the draft and closes the editor flow (distinct from Cancel,
            // which keeps it) (P5-04.2).
            P503UiEvent.Back ->
                // A-02 FIX-MONTH-2 (D-152): the Back rebuild restores the pre-editor monthly
                // snapshot (payload, cursor, domain) with monthlyReloadRequired = false.
                P503AppState.OverviewEmpty(checkNotNull(state.overview), state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            else -> unhandled(state, event)
        }

    private fun reduceSubmitting(
        state: P503AppState.Submitting,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.SubmissionResult ->
                when (val result = event.result) {
                    is ManualEntrySubmissionResult.Expense -> reduceExpenseSubmission(state, result.result)
                    is ManualEntrySubmissionResult.Income -> reduceIncomeSubmission(state, result.result)
                    is ManualEntrySubmissionResult.Transfer -> reduceTransferSubmission(state, result.result)
                    is ManualEntrySubmissionResult.Lend -> reduceLendSubmission(state, result.result)
                    is ManualEntrySubmissionResult.Collect -> reduceCollectSubmission(state, result.result)
                    is ManualEntrySubmissionResult.RefundReceipt -> reduceRefundReceiptSubmission(state, result.result)
                }
            // Submission is single-flight; duplicate confirm/retry events are harmless.
            P503UiEvent.Confirm,
            P503UiEvent.RetrySubmission,
            -> state
            // P7-02: entry-field intents are absorbed while submitting (§6.2a).
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P7-03.C/D: the read-only ledger-view events are absorbed here too (§6.2a).
            // A-PERF (APQUAL-01): the layer-2 background current-state read's completion events
            // are absorbed here (the reduceImportCandidateDetail absorb precedent): the state's
            // own draft/flow stays untouched; a completed refresh lands on the overview states.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed here too (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            else -> unhandled(state, event)
        }

    private fun reduceExpenseSubmission(
        state: P503AppState.Submitting,
        result: com.unifiedledger.application.ManualExpenseSubmissionResult,
    ): P503AppState =
        when (result) {
            is com.unifiedledger.application.ManualExpenseSubmissionResult.Application ->
                when (val application = result.result) {
                    is ManualExpenseSaveResult.InvalidInput ->
                        P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                    is ManualExpenseSaveResult.Executed ->
                        when (application.result) {
                            is ConfirmedManualExpenseResult.Created -> P503AppState.Created
                            is ConfirmedManualExpenseResult.NoChange -> P503AppState.NoChange
                            is ConfirmedManualExpenseResult.RequestIdentityConflict ->
                                P503AppState.RequestIdentityConflict(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                            is ConfirmedManualExpenseResult.Rejected ->
                                P503AppState.DomainRejected(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                        }
                }
            is com.unifiedledger.application.ManualExpenseSubmissionResult.InfrastructureFailure ->
                P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is com.unifiedledger.application.ManualExpenseSubmissionResult.UnknownCommit ->
                P503AppState.UnknownCommit(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is com.unifiedledger.application.ManualExpenseSubmissionResult.Recovered -> P503AppState.Recovered
        }

    private fun reduceIncomeSubmission(
        state: P503AppState.Submitting,
        result: ManualIncomeSubmissionResult,
    ): P503AppState =
        when (result) {
            is ManualIncomeSubmissionResult.Application ->
                when (val application = result.result) {
                    is ManualIncomeSaveResult.InvalidInput ->
                        P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                    is ManualIncomeSaveResult.Executed ->
                        when (application.result) {
                            is ConfirmedManualIncomeResult.Created -> P503AppState.Created
                            is ConfirmedManualIncomeResult.NoChange -> P503AppState.NoChange
                            is ConfirmedManualIncomeResult.RequestIdentityConflict ->
                                P503AppState.RequestIdentityConflict(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                            is ConfirmedManualIncomeResult.Rejected ->
                                P503AppState.DomainRejected(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                        }
                }
            is ManualIncomeSubmissionResult.InfrastructureFailure ->
                P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is ManualIncomeSubmissionResult.UnknownCommit ->
                P503AppState.UnknownCommit(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is ManualIncomeSubmissionResult.Recovered -> P503AppState.Recovered
        }

    private fun reduceTransferSubmission(
        state: P503AppState.Submitting,
        result: ManualTransferSubmissionResult,
    ): P503AppState =
        when (result) {
            is ManualTransferSubmissionResult.Application ->
                when (val application = result.result) {
                    is ManualTransferSaveResult.InvalidInput ->
                        P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                    is ManualTransferSaveResult.Executed ->
                        when (application.result) {
                            is ConfirmedManualTransferResult.Created -> P503AppState.Created
                            is ConfirmedManualTransferResult.NoChange -> P503AppState.NoChange
                            is ConfirmedManualTransferResult.RequestIdentityConflict ->
                                P503AppState.RequestIdentityConflict(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                            is ConfirmedManualTransferResult.Rejected ->
                                P503AppState.DomainRejected(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                        }
                }
            is ManualTransferSubmissionResult.InfrastructureFailure ->
                P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is ManualTransferSubmissionResult.UnknownCommit ->
                P503AppState.UnknownCommit(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is ManualTransferSubmissionResult.Recovered -> P503AppState.Recovered
        }

    private fun reduceUnknownCommit(
        state: P503AppState.UnknownCommit,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            // P5-04.3: one read-only status check drives the frozen four-outcome resolution
            // (D-119); only MatchingReceipt may recover and a conflict keeps its screen.
            is P503UiEvent.CommitStatusResolved ->
                when (val resolution = event.resolution) {
                    is ManualEntryCommitResolution.Expense -> reduceExpenseResolution(state, resolution.resolution)
                    is ManualEntryCommitResolution.Income -> reduceIncomeResolution(state, resolution.resolution)
                    is ManualEntryCommitResolution.Transfer -> reduceTransferResolution(state, resolution.resolution)
                    is ManualEntryCommitResolution.Lend -> reduceLendResolution(state, resolution.resolution)
                    is ManualEntryCommitResolution.Collect -> reduceCollectResolution(state, resolution.resolution)
                    is ManualEntryCommitResolution.RefundReceipt -> reduceRefundReceiptResolution(state, resolution.resolution)
                }
            // The host dispatches this alongside the check call in its click handler; the
            // state instance stays untouched so the entry auto-check guard does not re-run.
            P503UiEvent.RetryCommitStatusCheck -> state
            // Every other event is still absorbed: UnknownCommit forbids automatic retry,
            // optimistic refresh and requestId replacement (D-119/D-120).
            else -> state
        }

    private fun reduceExpenseResolution(
        state: P503AppState.UnknownCommit,
        resolution: ManualExpenseCommitResolution,
    ): P503AppState =
        when (resolution) {
            is ManualExpenseCommitResolution.MatchingReceipt -> P503AppState.Recovered
            ManualExpenseCommitResolution.SnapshotConflict ->
                P503AppState.RequestIdentityConflict(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualExpenseCommitResolution.Absent -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.ABSENT)
            ManualExpenseCommitResolution.Unavailable -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.UNAVAILABLE)
        }

    private fun reduceIncomeResolution(
        state: P503AppState.UnknownCommit,
        resolution: ManualIncomeCommitResolution,
    ): P503AppState =
        when (resolution) {
            is ManualIncomeCommitResolution.MatchingReceipt -> P503AppState.Recovered
            ManualIncomeCommitResolution.SnapshotConflict ->
                P503AppState.RequestIdentityConflict(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualIncomeCommitResolution.Absent -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.ABSENT)
            ManualIncomeCommitResolution.Unavailable -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.UNAVAILABLE)
        }

    private fun reduceTransferResolution(
        state: P503AppState.UnknownCommit,
        resolution: ManualTransferCommitResolution,
    ): P503AppState =
        when (resolution) {
            is ManualTransferCommitResolution.MatchingReceipt -> P503AppState.Recovered
            ManualTransferCommitResolution.SnapshotConflict ->
                P503AppState.RequestIdentityConflict(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualTransferCommitResolution.Absent -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.ABSENT)
            ManualTransferCommitResolution.Unavailable -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.UNAVAILABLE)
        }

    private fun reduceLendSubmission(
        state: P503AppState.Submitting,
        result: ManualLendSubmissionResult,
    ): P503AppState =
        when (result) {
            is ManualLendSubmissionResult.Application ->
                when (val application = result.result) {
                    is ManualLendSaveResult.InvalidInput ->
                        P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                    is ManualLendSaveResult.Executed ->
                        when (application.result) {
                            is ConfirmedManualLendingResult.Created -> P503AppState.Created
                            is ConfirmedManualLendingResult.NoChange -> P503AppState.NoChange
                            is ConfirmedManualLendingResult.RequestIdentityConflict ->
                                P503AppState.RequestIdentityConflict(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                            is ConfirmedManualLendingResult.Rejected ->
                                P503AppState.DomainRejected(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                        }
                }
            ManualLendSubmissionResult.InfrastructureFailure ->
                P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualLendSubmissionResult.UnknownCommit ->
                P503AppState.UnknownCommit(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is ManualLendSubmissionResult.Recovered -> P503AppState.Recovered
        }

    private fun reduceCollectSubmission(
        state: P503AppState.Submitting,
        result: ManualCollectSubmissionResult,
    ): P503AppState =
        when (result) {
            is ManualCollectSubmissionResult.Application ->
                when (val application = result.result) {
                    is ManualCollectSaveResult.InvalidInput ->
                        P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                    is ManualCollectSaveResult.Executed ->
                        when (application.result) {
                            is ConfirmedManualLendingResult.Created -> P503AppState.Created
                            is ConfirmedManualLendingResult.NoChange -> P503AppState.NoChange
                            is ConfirmedManualLendingResult.RequestIdentityConflict ->
                                P503AppState.RequestIdentityConflict(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                            is ConfirmedManualLendingResult.Rejected ->
                                P503AppState.DomainRejected(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                        }
                }
            ManualCollectSubmissionResult.InfrastructureFailure ->
                P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualCollectSubmissionResult.UnknownCommit ->
                P503AppState.UnknownCommit(state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is ManualCollectSubmissionResult.Recovered -> P503AppState.Recovered
        }

    private fun reduceLendResolution(
        state: P503AppState.UnknownCommit,
        resolution: ManualLendingCommitResolution,
    ): P503AppState =
        when (resolution) {
            is ManualLendingCommitResolution.MatchingReceipt -> P503AppState.Recovered
            ManualLendingCommitResolution.SnapshotConflict ->
                P503AppState.RequestIdentityConflict(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualLendingCommitResolution.Absent -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.ABSENT)
            ManualLendingCommitResolution.Unavailable -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.UNAVAILABLE)
        }

    /**
     * P8-03 i2b (D-312; spec section 2.6): the refund submission's mapping in the house shape. A
     * fresh commit is `Created`; an exact replay is the determinate no-change surface (the other
     * five families' replay member); a recovered read-back is `Recovered`; a typed rejection lands
     * its closed-set member (the request-identity conflict uses the same stable conflict screen as
     * the read-back conflict); an uncertain write is `UnknownCommit` and forbids a retry; an
     * unready runtime is the shared `InfrastructureFailure` landing.
     */
    private fun reduceRefundReceiptSubmission(
        state: P503AppState.Submitting,
        result: ManualRefundReceiptSubmissionResult,
    ): P503AppState =
        when (result) {
            is ManualRefundReceiptSubmissionResult.Created -> P503AppState.Created
            is ManualRefundReceiptSubmissionResult.Replayed -> P503AppState.NoChange
            is ManualRefundReceiptSubmissionResult.Recovered -> P503AppState.Recovered
            is ManualRefundReceiptSubmissionResult.Rejected ->
                if (result.code == ManualRefundRejectionCode.REFUND_REQUEST_CONFLICT) {
                    P503AppState.RequestIdentityConflict(state.draft, state.requestId, refundCandidates = state.refundCandidates, overview = state.overview, originTab = state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                } else {
                    P503AppState.DomainRejected(state.draft, state.requestId, refundCandidates = state.refundCandidates, overview = state.overview, originTab = state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity, refundRejectionCode = result.code)
                }
            ManualRefundReceiptSubmissionResult.UnknownCommit ->
                P503AppState.UnknownCommit(state.draft, state.requestId, refundCandidates = state.refundCandidates, overview = state.overview, originTab = state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualRefundReceiptSubmissionResult.InfrastructureFailure ->
                P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity, refundCandidates = state.refundCandidates)
        }

    /**
     * P8-03 i2b (D-312; spec section 2.6/V-17): the refund's unknown-commit read-back mapping. Only
     * a fingerprint-matching receipt recovers; a snapshot conflict keeps its stable conflict screen;
     * `Absent` proves the row never landed, so the editor returns with the SAME request id retained
     * (a retry must reuse it — a new id would bypass idempotency) and the candidate page carried; an
     * unavailable read keeps the unknown surface and stays re-checkable, never retried automatically.
     */
    private fun reduceRefundReceiptResolution(
        state: P503AppState.UnknownCommit,
        resolution: ManualRefundReceiptCommitResolution,
    ): P503AppState =
        when (resolution) {
            is ManualRefundReceiptCommitResolution.MatchingReceipt -> P503AppState.Recovered
            ManualRefundReceiptCommitResolution.SnapshotConflict ->
                P503AppState.RequestIdentityConflict(checkNotNull(state.draft), checkNotNull(state.requestId), refundCandidates = state.refundCandidates, overview = state.overview, originTab = state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualRefundReceiptCommitResolution.Absent ->
                P503AppState.Editing(checkNotNull(state.draft), state.requestId, refundCandidates = state.refundCandidates, overview = state.overview, originTab = state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualRefundReceiptCommitResolution.Unavailable -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.UNAVAILABLE)
        }

    private fun reduceCollectResolution(
        state: P503AppState.UnknownCommit,
        resolution: ManualLendingCommitResolution,
    ): P503AppState =
        when (resolution) {
            is ManualLendingCommitResolution.MatchingReceipt -> P503AppState.Recovered
            ManualLendingCommitResolution.SnapshotConflict ->
                P503AppState.RequestIdentityConflict(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            ManualLendingCommitResolution.Absent -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.ABSENT)
            ManualLendingCommitResolution.Unavailable -> state.copy(lastCheckOutcome = UnknownCommitCheckOutcome.UNAVAILABLE)
        }

    /**
     * D-S4-1-3 (spec §12.1): the NEW draft one retained intent starts, resolved against the current
     * authoritative catalog. Objects the catalog no longer offers are cleared; a `null`
     * [revalidation] (legacy call sites) keeps the frozen pre-D carry-over. The amount, the note and
     * the old confirmation never carry over, the destination account and the transfer fee reset, and
     * `occurredAt` is the clock instant at whole seconds.
     *
     * P702SPEC-02: truncate to whole seconds (D-138 second-precision formats; kotlin.time.Instant
     * would otherwise carry a fractional part that the frozen lenient parser rejects, blocking
     * Continue on every re-record). The "occurredAt = current clock instant" semantics are kept at
     * second precision.
     *
     * Both callers share this ONE construction: the overview's 「再记一笔」 affordance (which keeps the
     * overview it already carries) and the HIG result face's same key (which has no overview to
     * carry). Behaviour for the overview path is unchanged — the identical expression moved here.
     */
    private fun retainedIntentDraft(
        intent: RetainedEntryIntent,
        revalidation: RetainedIntentRevalidation?,
    ): TypedEntryDraft {
        val accounts = revalidation?.accountIds
        val expenseCategories = revalidation?.expenseCategoryIds
        val incomeCategories = revalidation?.incomeCategoryIds
        val account = intent.paymentAccountId?.takeIf { accounts == null || it in accounts }
        val expenseCategory = intent.categoryId?.takeIf { expenseCategories == null || it in expenseCategories }
        val incomeCategory = intent.categoryId?.takeIf { incomeCategories == null || it in incomeCategories }
        val now = ledgerClock?.now()?.let { kotlin.time.Instant.fromEpochSeconds(it.epochSeconds) }
        return when (intent.type) {
            com.unifiedledger.application.EntryType.EXPENSE ->
                ExpenseDraft(account, expenseCategory, "", now, "")
            com.unifiedledger.application.EntryType.INCOME ->
                IncomeDraft(account, incomeCategory, "", now, "")
            com.unifiedledger.application.EntryType.TRANSFER ->
                // The destination account and the fee never carry over; the fee resets to 0.00 and
                // a zero fee must not carry a fee category (E-1 migration table, T-4).
                TransferDraft(
                    sourceAccountId = account,
                    destinationAccountId = null,
                    destinationCredit = "",
                    fee = com.unifiedledger.application.DEFAULT_TRANSFER_FEE_TEXT,
                    feeCategoryId = null,
                    occurredAt = now,
                    note = "",
                )
            com.unifiedledger.application.EntryType.LEND ->
                LendDraft(counterpartyId = null, amount = "", fundingAccountId = account, occurredAt = now, note = "")
            com.unifiedledger.application.EntryType.COLLECT ->
                CollectDraft(
                    counterpartyId = null,
                    totalReceived = "",
                    principal = "",
                    interest = "",
                    interestCategoryId = incomeCategory,
                    destinationAccountId = account,
                    occurredAt = now,
                    note = "",
                )
            // P8-03 i2b (D-312; V-18; spec section 2.2 「再记一笔」冻结): a refund's re-record is an
            // EMPTY expense draft — no inherited category, no original primary account and no
            // arrival account may ride the retained intent into it, and the amount/note are empty
            // with the occurrence time at now.
            com.unifiedledger.application.EntryType.REFUND_RECEIPT ->
                ExpenseDraft(null, null, "", now, "")
        }
    }

    private fun reduceTransientResult(
        event: P503UiEvent,
        current: P503AppState,
    ): P503AppState =
        when (event) {
            // The authoritative refresh after a submission flow always returns to the home
            // tab; the submission states carry no tab. P7-02 G-C: a determinate-success
            // refresh carries the host-captured retained intent into the new overview, and
            // P7-02.D E-4 carries the host's pin mirror (the transient result states carry no pin
            // set of their own, so an absent payload leaves the fresh overview pin-less).
            is P503UiEvent.RefreshResult ->
                P503AppState.OverviewEmpty(
                    state = event.currentState,
                    selectedTab = P503Tab.HOME,
                    retainedIntent = event.retainedIntent,
                    pinnedTargets = event.pinnedTargets ?: emptySet(),
                )
            is P503UiEvent.RefreshFailed ->
                P503AppState.InfrastructureFailure(
                    InfrastructureFailureContext.READ,
                    readFailure = if (event.inconsistentState) ReadFailureKind.INCONSISTENT else ReadFailureKind.UNAVAILABLE,
                )
            // D-S4-1-3 (spec §12.1): the HIG result face's 「再记一笔」 key hands the host's retained
            // intent in on the event. A non-null intent REPLACES the result face with the same
            // type/account draft and pushes no overview entry (the result object carries no fields
            // and no overview, so the new editor's own completion leg is what returns to the
            // overview). A `null` intent — every P8 call site and the legacy overview event — keeps
            // the existing absorption byte-for-byte, which is the whole reason the field is defaulted.
            is P503UiEvent.SaveAndRecordAgain ->
                event.intent?.let { intent ->
                    P503AppState.Editing(
                        draft = retainedIntentDraft(intent, event.revalidation),
                        requestId = null,
                        overview = null,
                        originTab = intent.originTab,
                    )
                } ?: current
            // P7-02: new entry-foundation events are absorbed in every transient result state.
            is P503UiEvent.SelectEntryType,
            is P503UiEvent.UpdateNote,
            is P503UiEvent.UpdateTagSelection,
            is P503UiEvent.UpdateMerchant,
            is P503UiEvent.UpdateReceivingAccount,
            is P503UiEvent.UpdateIncomeCategory,
            is P503UiEvent.UpdateTransferSourceAccount,
            is P503UiEvent.UpdateTransferDestinationAccount,
            is P503UiEvent.UpdateTransferDestinationCredit,
            is P503UiEvent.UpdateTransferFee,
            is P503UiEvent.UpdateTransferFeeCategory,
            is P503UiEvent.UpdateLendCounterparty,
            is P503UiEvent.UpdateLendFundingAccount,
            is P503UiEvent.UpdateLendAmount,
            is P503UiEvent.UpdateCollectCounterparty,
            is P503UiEvent.UpdateCollectDestinationAccount,
            is P503UiEvent.UpdateCollectTotal,
            is P503UiEvent.UpdateCollectPrincipal,
            is P503UiEvent.UpdateCollectInterest,
            is P503UiEvent.UpdateCollectInterestCategory,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            // D-S4-1-3: `SaveAndRecordAgain` is handled above (it either starts the new editor or,
            // with a null intent, absorbs exactly as it did before the field existed), so it is no
            // longer a bare absorb label in this state.
            is P503UiEvent.TogglePin,
            // P7-03.C/D: the read-only ledger-view events are absorbed in every transient state.
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed in every transient state (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed in every transient state (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed in every transient state (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> current
            else -> unhandled(current, event)
        }

    private fun reduceRequestIdentityConflict(
        state: P503AppState.RequestIdentityConflict,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateAmount ->
                P503AppState.Editing(state.draft.withAmountText(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdatePaymentAccount ->
                P503AppState.Editing(state.draft.withPrimaryAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCategory ->
                P503AppState.Editing(state.draft.withCategory(event.categoryId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateOccurredAt ->
                P503AppState.Editing(state.draft.withOccurredAt(event.instant), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-02: note/income/transfer field edits return to Editing with typing retention (D-140).
            is P503UiEvent.UpdateNote ->
                P503AppState.Editing(state.draft.withNote(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-08 08.B-2: the association writes follow the same typing-retention rule as
            // UpdateNote (D-140) so a late dispatch can never reach `unhandled` and ISE.
            is P503UiEvent.UpdateTagSelection ->
                P503AppState.Editing(state.draft.withTagIds(event.tagIds), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateMerchant ->
                P503AppState.Editing(state.draft.withMerchantId(event.merchantId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateReceivingAccount ->
                P503AppState.Editing(state.draft.withPrimaryAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateIncomeCategory ->
                P503AppState.Editing(state.draft.withCategory(event.categoryId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferSourceAccount ->
                P503AppState.Editing(state.draft.withTransferSourceAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferDestinationAccount ->
                P503AppState.Editing(state.draft.withTransferDestinationAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferDestinationCredit ->
                P503AppState.Editing(state.draft.withTransferDestinationCredit(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferFee ->
                P503AppState.Editing(state.draft.withTransferFee(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferFeeCategory ->
                P503AppState.Editing(state.draft.withTransferFeeCategory(event.categoryId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-02.C: lending field edits return to Editing with typing retention (D-140).
            is P503UiEvent.UpdateLendCounterparty ->
                P503AppState.Editing((state.draft as? LendDraft)?.copy(counterpartyId = event.counterpartyId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateLendFundingAccount ->
                P503AppState.Editing((state.draft as? LendDraft)?.copy(fundingAccountId = event.accountId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateLendAmount ->
                P503AppState.Editing((state.draft as? LendDraft)?.copy(amount = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectCounterparty ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(counterpartyId = event.counterpartyId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectDestinationAccount ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(destinationAccountId = event.accountId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectTotal ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(totalReceived = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectPrincipal ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(principal = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectInterest ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(interest = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectInterestCategory ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(interestCategoryId = event.categoryId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P8-03 i2b (D-312; spec section 2.3): the refund's candidate-page intents keep the
            // input and return to the editor, exactly like the field edits above (D-140), so a tap
            // on the conflict screen can never be silently absorbed by the central guard.
            is P503UiEvent.SelectRefundOriginal ->
                P503AppState.Editing((state.draft as? RefundReceiptDraft)?.copy(originalTransactionId = event.transactionId) ?: state.draft, state.requestId, state.overview, state.originTab, refundCandidates = state.refundCandidates, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            P503UiEvent.RetryRefundCandidates ->
                P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, refundCandidates = null, refundCandidatesAttempt = 1, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-02: a type switch and "record again" are absorbed on the conflict screen.
            is P503UiEvent.SelectEntryType,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P702SPEC-03: the counterparty form intents are absorbed here too.
            // A-PERF (APQUAL-01): the layer-2 background current-state read's completion events
            // are absorbed here (the reduceImportCandidateDetail absorb precedent): the
            // conflict/rejection screen keeps its draft and exits unchanged.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            // P7-03.C/D: the read-only ledger-view events are absorbed here too (§6.2a).
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed here too (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            // Explicitly abandoning the conflicting draft starts a new save intent.
            P503UiEvent.AbandonConflict ->
                P503AppState.Editing(draft = state.draft, requestId = null, overview = state.overview, originTab = state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            P503UiEvent.Back ->
                // A-02 FIX-MONTH-2 (D-152): the Back rebuild restores the pre-editor monthly
                // snapshot (payload, cursor, domain) with monthlyReloadRequired = false.
                P503AppState.OverviewEmpty(checkNotNull(state.overview), state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            else -> unhandled(state, event)
        }

    private fun reduceDomainRejected(
        state: P503AppState.DomainRejected,
        event: P503UiEvent,
    ): P503AppState =
        when (event) {
            is P503UiEvent.UpdateAmount ->
                P503AppState.Editing(state.draft.withAmountText(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdatePaymentAccount ->
                P503AppState.Editing(state.draft.withPrimaryAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCategory ->
                P503AppState.Editing(state.draft.withCategory(event.categoryId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateOccurredAt ->
                P503AppState.Editing(state.draft.withOccurredAt(event.instant), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-02: note/income/transfer field edits return to Editing with typing retention (D-140).
            is P503UiEvent.UpdateNote ->
                P503AppState.Editing(state.draft.withNote(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-08 08.B-2: the association writes follow the same typing-retention rule as
            // UpdateNote (D-140) so a late dispatch can never reach `unhandled` and ISE.
            is P503UiEvent.UpdateTagSelection ->
                P503AppState.Editing(state.draft.withTagIds(event.tagIds), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateMerchant ->
                P503AppState.Editing(state.draft.withMerchantId(event.merchantId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateReceivingAccount ->
                P503AppState.Editing(state.draft.withPrimaryAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateIncomeCategory ->
                P503AppState.Editing(state.draft.withCategory(event.categoryId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferSourceAccount ->
                P503AppState.Editing(state.draft.withTransferSourceAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferDestinationAccount ->
                P503AppState.Editing(state.draft.withTransferDestinationAccount(event.accountId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferDestinationCredit ->
                P503AppState.Editing(state.draft.withTransferDestinationCredit(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferFee ->
                P503AppState.Editing(state.draft.withTransferFee(event.text), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateTransferFeeCategory ->
                P503AppState.Editing(state.draft.withTransferFeeCategory(event.categoryId), state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-02.C: lending field edits return to Editing with typing retention (D-140).
            is P503UiEvent.UpdateLendCounterparty ->
                P503AppState.Editing((state.draft as? LendDraft)?.copy(counterpartyId = event.counterpartyId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateLendFundingAccount ->
                P503AppState.Editing((state.draft as? LendDraft)?.copy(fundingAccountId = event.accountId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateLendAmount ->
                P503AppState.Editing((state.draft as? LendDraft)?.copy(amount = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectCounterparty ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(counterpartyId = event.counterpartyId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectDestinationAccount ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(destinationAccountId = event.accountId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectTotal ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(totalReceived = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectPrincipal ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(principal = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectInterest ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(interest = event.text) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            is P503UiEvent.UpdateCollectInterestCategory ->
                P503AppState.Editing((state.draft as? CollectDraft)?.copy(interestCategoryId = event.categoryId) ?: state.draft, state.requestId, state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P8-03 i2b (D-312; spec section 2.3): the refund's candidate-page intents keep the
            // input and return to the editor, exactly like the field edits above (D-140), so a tap
            // on the rejection screen can never be silently absorbed by the central guard.
            is P503UiEvent.SelectRefundOriginal ->
                P503AppState.Editing((state.draft as? RefundReceiptDraft)?.copy(originalTransactionId = event.transactionId) ?: state.draft, state.requestId, state.overview, state.originTab, refundCandidates = state.refundCandidates, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            P503UiEvent.RetryRefundCandidates ->
                P503AppState.Editing(state.draft, state.requestId, state.overview, state.originTab, refundCandidates = null, refundCandidatesAttempt = 1, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            // P7-02: a type switch and "record again" are absorbed on the rejection screen.
            is P503UiEvent.SelectEntryType,
            P503UiEvent.ApplyExpressionResult,
            is P503UiEvent.EvaluateEntryExpression,
            is P503UiEvent.SaveAndRecordAgain,
            is P503UiEvent.TogglePin,
            // P702SPEC-03: the counterparty form intents are absorbed here too.
            // A-PERF (APQUAL-01): the layer-2 background current-state read's completion events
            // are absorbed here (the reduceImportCandidateDetail absorb precedent): the
            // conflict/rejection screen keeps its draft and exits unchanged.
            is P503UiEvent.InitialLoadResult,
            P503UiEvent.InitialLoadFailed,
            is P503UiEvent.RefreshResult,
            is P503UiEvent.RefreshFailed,
            P503UiEvent.OpenCounterpartyCreateDialog,
            is P503UiEvent.OpenCounterpartyRenameDialog,
            is P503UiEvent.UpdateCounterpartyFormText,
            P503UiEvent.DismissCounterpartyDialog,
            // P7-03.C/D: the read-only ledger-view events are absorbed here too (§6.2a).
            is P503UiEvent.SelectTransaction,
            P503UiEvent.CloseTransactionDetail,
            is P503UiEvent.SelectMonth,
            is P503UiEvent.AnalysisMonthShift,
            is P503UiEvent.MonthlyActivityResult,
            // P7-04.C: the import review events are absorbed here too (table 6.2a).
            P503UiEvent.OpenImportSurface,
            P503UiEvent.RequestImportTemplateDownload,
            is P503UiEvent.StartImportFilePick,
            is P503UiEvent.ImportFilePicked,
            P503UiEvent.ImportFilePickCancelled,
            is P503UiEvent.ImportFilePickFailed,
            is P503UiEvent.ImportFileIntakeResult,
            P503UiEvent.RefreshImportReview,
            is P503UiEvent.ImportReviewResult,
            is P503UiEvent.SelectImportCandidate,
            P503UiEvent.CloseImportCandidateDetail,
            is P503UiEvent.UpdateImportDecisionField,
            is P503UiEvent.ImportDraftSaveResult,
            is P503UiEvent.ImportMappingRememberResult,
            is P503UiEvent.ToggleImportCandidateSelection,
            is P503UiEvent.SubmitImportDuplicateReview,
            is P503UiEvent.ImportDuplicateReviewResult,
            is P503UiEvent.SubmitImportRoute,
            is P503UiEvent.ImportRouteResult,
            P503UiEvent.ReloadImportRouteDetail,
            is P503UiEvent.ImportRouteDetailReloaded,
            is P503UiEvent.StartImportDuplicateGroupDisposition,
            is P503UiEvent.ImportDuplicateGroupDispositionResult,
            P503UiEvent.CloseImportDuplicateGroupDisposition,
            // P7-05: the enumeration progress events are absorbed too (table 6.2a).
            P503UiEvent.ImportGroupEnumerationStarted,
            P503UiEvent.ImportGroupEnumerationCompleted,
            is P503UiEvent.ImportGroupEnumerationPageLanded,
            // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
            P503UiEvent.RequestImportBatchConfirm,
            P503UiEvent.CancelImportBatchConfirm,
            is P503UiEvent.AuthorizeImportBatch,
            is P503UiEvent.ImportItemResult,
            P503UiEvent.ResumeImportBatchDispatch,
            P503UiEvent.AbandonImportBatch,
            is P503UiEvent.ImportUnknownItemCheck,
            is P503UiEvent.ImportUnknownItemCheckResult,
            // ---- P7-05 correction/void/recycle-bin events are absorbed in every other state ----
            // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
            is P503UiEvent.OpenTransactionEdit,
            is P503UiEvent.UpdateTransactionCorrectionField,
            P503UiEvent.PreviewTransactionEdit,
            is P503UiEvent.ConfirmTransactionEdit,
            is P503UiEvent.TransactionEditResult,
            is P503UiEvent.UpdateTransferCorrectionField,
            is P503UiEvent.OpenTransferEdit,
            is P503UiEvent.OpenVoidConfirm,
            is P503UiEvent.UpdateVoidReasonField,
            is P503UiEvent.ConfirmVoid,
            is P503UiEvent.TransactionVoidResult,
            is P503UiEvent.OpenRecycleBin,
            is P503UiEvent.RecycleBinResult,
            P503UiEvent.CloseRecycleBin,
            is P503UiEvent.OpenRestoreConfirm,
            is P503UiEvent.UpdateRestoreReasonField,
            is P503UiEvent.ConfirmRestore,
            is P503UiEvent.TransactionRestoreResult,
            P503UiEvent.CloseRestoreConfirm,
            is P503UiEvent.RetryP705CommitStatusCheck,
            -> state
            P503UiEvent.Back ->
                // A-02 FIX-MONTH-2 (D-152): the Back rebuild restores the pre-editor monthly
                // snapshot (payload, cursor, domain) with monthlyReloadRequired = false.
                P503AppState.OverviewEmpty(checkNotNull(state.overview), state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
            else -> unhandled(state, event)
        }

    private fun reduceInfrastructureFailure(
        state: P503AppState.InfrastructureFailure,
        event: P503UiEvent,
    ): P503AppState =
        when (state.context) {
            InfrastructureFailureContext.SUBMISSION ->
                when (event) {
                    P503UiEvent.RetrySubmission ->
                        P503AppState.Submitting(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity, refundCandidates = state.refundCandidates)
                    P503UiEvent.Cancel ->
                        P503AppState.Editing(checkNotNull(state.draft), checkNotNull(state.requestId), state.overview, state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity, refundCandidates = state.refundCandidates)
                    P503UiEvent.Back ->
                        // A-02 FIX-MONTH-2 (D-152): see the Back restore comment above.
                        P503AppState.OverviewEmpty(checkNotNull(state.overview), state.originTab, pinnedTargets = state.pinnedTargets, selectedMonth = state.selectedMonth, selectableMonths = state.selectableMonths, monthlyActivity = state.monthlyActivity)
                    // P7-02: entry-field intents are absorbed in SUBMISSION failure (§6.2a).
                    // A-PERF (APQUAL-01): the layer-2 background current-state read's
                    // completion events are absorbed here too (the reduceImportCandidateDetail
                    // absorb precedent): the SUBMISSION failure keeps its retry/return exits.
                    is P503UiEvent.InitialLoadResult,
                    P503UiEvent.InitialLoadFailed,
                    is P503UiEvent.RefreshResult,
                    is P503UiEvent.RefreshFailed,
                    is P503UiEvent.SelectEntryType,
                    is P503UiEvent.UpdateNote,
                    is P503UiEvent.UpdateTagSelection,
                    is P503UiEvent.UpdateMerchant,
                    is P503UiEvent.UpdateReceivingAccount,
                    is P503UiEvent.UpdateIncomeCategory,
                    is P503UiEvent.UpdateTransferSourceAccount,
                    is P503UiEvent.UpdateTransferDestinationAccount,
                    is P503UiEvent.UpdateTransferDestinationCredit,
                    is P503UiEvent.UpdateTransferFee,
                    is P503UiEvent.UpdateTransferFeeCategory,
                    is P503UiEvent.UpdateLendCounterparty,
                    is P503UiEvent.UpdateLendFundingAccount,
                    is P503UiEvent.UpdateLendAmount,
                    is P503UiEvent.UpdateCollectCounterparty,
                    is P503UiEvent.UpdateCollectDestinationAccount,
                    is P503UiEvent.UpdateCollectTotal,
                    is P503UiEvent.UpdateCollectPrincipal,
                    is P503UiEvent.UpdateCollectInterest,
                    is P503UiEvent.UpdateCollectInterestCategory,
                    P503UiEvent.OpenCounterpartyCreateDialog,
                    is P503UiEvent.OpenCounterpartyRenameDialog,
                    is P503UiEvent.UpdateCounterpartyFormText,
                    P503UiEvent.DismissCounterpartyDialog,
                    P503UiEvent.ApplyExpressionResult,
                    is P503UiEvent.EvaluateEntryExpression,
                    is P503UiEvent.SaveAndRecordAgain,
                    is P503UiEvent.TogglePin,
                    // P7-03.C/D: the read-only ledger-view events are absorbed here too (§6.2a).
                    is P503UiEvent.SelectTransaction,
                    P503UiEvent.CloseTransactionDetail,
                    is P503UiEvent.SelectMonth,
                    is P503UiEvent.AnalysisMonthShift,
                    is P503UiEvent.MonthlyActivityResult,
                    // P7-04.C: the import review events are absorbed here too (table 6.2a).
                    P503UiEvent.OpenImportSurface,
                    P503UiEvent.RequestImportTemplateDownload,
                    is P503UiEvent.StartImportFilePick,
                    is P503UiEvent.ImportFilePicked,
                    P503UiEvent.ImportFilePickCancelled,
                    is P503UiEvent.ImportFilePickFailed,
                    is P503UiEvent.ImportFileIntakeResult,
                    P503UiEvent.RefreshImportReview,
                    is P503UiEvent.ImportReviewResult,
                    is P503UiEvent.SelectImportCandidate,
                    P503UiEvent.CloseImportCandidateDetail,
                    is P503UiEvent.UpdateImportDecisionField,
                    is P503UiEvent.ImportDraftSaveResult,
                    is P503UiEvent.ImportMappingRememberResult,
                    is P503UiEvent.ToggleImportCandidateSelection,
                    is P503UiEvent.SubmitImportDuplicateReview,
                    is P503UiEvent.ImportDuplicateReviewResult,
                    is P503UiEvent.SubmitImportRoute,
                    is P503UiEvent.ImportRouteResult,
                    P503UiEvent.ReloadImportRouteDetail,
                    is P503UiEvent.ImportRouteDetailReloaded,
                    is P503UiEvent.StartImportDuplicateGroupDisposition,
                    is P503UiEvent.ImportDuplicateGroupDispositionResult,
                    P503UiEvent.CloseImportDuplicateGroupDisposition,
                    // P7-05: the enumeration progress events are absorbed here too (table 6.2a).
                    P503UiEvent.ImportGroupEnumerationStarted,
                    P503UiEvent.ImportGroupEnumerationCompleted,
                    is P503UiEvent.ImportGroupEnumerationPageLanded,
                    // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
                    P503UiEvent.RequestImportBatchConfirm,
                    P503UiEvent.CancelImportBatchConfirm,
                    is P503UiEvent.AuthorizeImportBatch,
                    is P503UiEvent.ImportItemResult,
                    P503UiEvent.ResumeImportBatchDispatch,
                    P503UiEvent.AbandonImportBatch,
                    is P503UiEvent.ImportUnknownItemCheck,
                    is P503UiEvent.ImportUnknownItemCheckResult,
                    // ---- P7-05 correction/void/recycle-bin events are absorbed here too ----
                    // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
                    is P503UiEvent.OpenTransactionEdit,
                    is P503UiEvent.UpdateTransactionCorrectionField,
                    P503UiEvent.PreviewTransactionEdit,
                    is P503UiEvent.ConfirmTransactionEdit,
                    is P503UiEvent.TransactionEditResult,
                    is P503UiEvent.UpdateTransferCorrectionField,
                    is P503UiEvent.OpenTransferEdit,
                    is P503UiEvent.OpenVoidConfirm,
                    is P503UiEvent.UpdateVoidReasonField,
                    is P503UiEvent.ConfirmVoid,
                    is P503UiEvent.TransactionVoidResult,
                    is P503UiEvent.OpenRecycleBin,
                    is P503UiEvent.RecycleBinResult,
                    P503UiEvent.CloseRecycleBin,
                    is P503UiEvent.OpenRestoreConfirm,
                    is P503UiEvent.UpdateRestoreReasonField,
                    is P503UiEvent.ConfirmRestore,
                    is P503UiEvent.TransactionRestoreResult,
                    P503UiEvent.CloseRestoreConfirm,
                    is P503UiEvent.RetryP705CommitStatusCheck,
                    -> state
                    else -> unhandled(state, event)
                }
            InfrastructureFailureContext.READ ->
                when (event) {
                    P503UiEvent.RetryRefresh -> state
                    // P7-02 G-C: a successful read retry still forwards the retained intent;
                    // P7-02.D E-4 also carries the host's pin mirror into the fresh overview.
                    // P7-03.D (F2): when the failure came from a monthly read, the retry keeps the
                    // month cursor and the SelectMonth domain that were on screen (so the user is
                    // never stranded on a month-less, stepper-less overview) and marks the monthly
                    // payload as not loaded, because RetryRefresh is deliberately outside the
                    // frozen monthly re-request trigger set (spec 6.2 residual boundary (a)); the
                    // explicit re-select affordance dispatches SelectMonth (trigger (b)). All
                    // pre-P7-03 READ failures have monthlyOverview == null and keep this branch
                    // byte-for-byte at its previous semantics.
                    is P503UiEvent.RefreshResult ->
                        P503AppState.OverviewEmpty(
                            state = event.currentState,
                            selectedTab = P503Tab.HOME,
                            retainedIntent = event.retainedIntent,
                            // A-02 FIX-PIN-2: the retained monthly overview is the fallback pin
                            // source when the retry payload carries none (the pre-P7-03 READ
                            // failures have no retained overview and keep the empty default).
                            pinnedTargets = event.pinnedTargets ?: state.monthlyOverview?.pinnedTargets ?: emptySet(),
                            selectedMonth = state.monthlyOverview?.selectedMonth,
                            selectableMonths = state.monthlyOverview?.selectableMonths ?: emptyList(),
                            monthlyActivity = null,
                            monthlyReloadRequired = state.monthlyOverview != null,
                        )
                    is P503UiEvent.RefreshFailed ->
                        if (event.inconsistentState == (state.readFailure == ReadFailureKind.INCONSISTENT)) {
                            state
                        } else {
                            state.copy(
                                readFailure = if (event.inconsistentState) ReadFailureKind.INCONSISTENT else ReadFailureKind.UNAVAILABLE,
                            )
                        }
                    // P7-02: new entry-foundation events are absorbed in READ failure too.
                    is P503UiEvent.SelectEntryType,
                    is P503UiEvent.UpdateNote,
                    is P503UiEvent.UpdateTagSelection,
                    is P503UiEvent.UpdateMerchant,
                    is P503UiEvent.UpdateReceivingAccount,
                    is P503UiEvent.UpdateIncomeCategory,
                    is P503UiEvent.UpdateTransferSourceAccount,
                    is P503UiEvent.UpdateTransferDestinationAccount,
                    is P503UiEvent.UpdateTransferDestinationCredit,
                    is P503UiEvent.UpdateTransferFee,
                    is P503UiEvent.UpdateTransferFeeCategory,
                    is P503UiEvent.UpdateLendCounterparty,
                    is P503UiEvent.UpdateLendFundingAccount,
                    is P503UiEvent.UpdateLendAmount,
                    is P503UiEvent.UpdateCollectCounterparty,
                    is P503UiEvent.UpdateCollectDestinationAccount,
                    is P503UiEvent.UpdateCollectTotal,
                    is P503UiEvent.UpdateCollectPrincipal,
                    is P503UiEvent.UpdateCollectInterest,
                    is P503UiEvent.UpdateCollectInterestCategory,
                    P503UiEvent.OpenCounterpartyCreateDialog,
                    is P503UiEvent.OpenCounterpartyRenameDialog,
                    is P503UiEvent.UpdateCounterpartyFormText,
                    P503UiEvent.DismissCounterpartyDialog,
                    P503UiEvent.ApplyExpressionResult,
                    is P503UiEvent.EvaluateEntryExpression,
                    is P503UiEvent.SaveAndRecordAgain,
                    is P503UiEvent.TogglePin,
                    // P7-03.C/D: the read-only ledger-view events are absorbed here too (§6.2a).
                    is P503UiEvent.SelectTransaction,
                    P503UiEvent.CloseTransactionDetail,
                    is P503UiEvent.SelectMonth,
                    is P503UiEvent.AnalysisMonthShift,
                    is P503UiEvent.MonthlyActivityResult,
                    // P7-04.C: the import review events are absorbed here too (table 6.2a).
                    P503UiEvent.OpenImportSurface,
                    P503UiEvent.RequestImportTemplateDownload,
                    is P503UiEvent.StartImportFilePick,
                    is P503UiEvent.ImportFilePicked,
                    P503UiEvent.ImportFilePickCancelled,
                    is P503UiEvent.ImportFilePickFailed,
                    is P503UiEvent.ImportFileIntakeResult,
                    P503UiEvent.RefreshImportReview,
                    is P503UiEvent.ImportReviewResult,
                    is P503UiEvent.SelectImportCandidate,
                    P503UiEvent.CloseImportCandidateDetail,
                    is P503UiEvent.UpdateImportDecisionField,
                    is P503UiEvent.ImportDraftSaveResult,
                    is P503UiEvent.ImportMappingRememberResult,
                    is P503UiEvent.ToggleImportCandidateSelection,
                    is P503UiEvent.SubmitImportDuplicateReview,
                    is P503UiEvent.ImportDuplicateReviewResult,
                    is P503UiEvent.SubmitImportRoute,
                    is P503UiEvent.ImportRouteResult,
                    P503UiEvent.ReloadImportRouteDetail,
                    is P503UiEvent.ImportRouteDetailReloaded,
                    is P503UiEvent.StartImportDuplicateGroupDisposition,
                    is P503UiEvent.ImportDuplicateGroupDispositionResult,
                    P503UiEvent.CloseImportDuplicateGroupDisposition,
                    // P7-05: the enumeration progress events are absorbed here too (table 6.2a).
                    P503UiEvent.ImportGroupEnumerationStarted,
                    P503UiEvent.ImportGroupEnumerationCompleted,
                    is P503UiEvent.ImportGroupEnumerationPageLanded,
                    // P7-04.D: the batch confirmation events are absorbed here too (table 6.2a).
                    P503UiEvent.RequestImportBatchConfirm,
                    P503UiEvent.CancelImportBatchConfirm,
                    is P503UiEvent.AuthorizeImportBatch,
                    is P503UiEvent.ImportItemResult,
                    P503UiEvent.ResumeImportBatchDispatch,
                    P503UiEvent.AbandonImportBatch,
                    is P503UiEvent.ImportUnknownItemCheck,
                    is P503UiEvent.ImportUnknownItemCheckResult,
                    // ---- P7-05 correction/void/recycle-bin events are absorbed here too ----
                    // (table 6.2a; the P7-05 surfaces own their effects and never reach this state).
                    is P503UiEvent.OpenTransactionEdit,
                    is P503UiEvent.UpdateTransactionCorrectionField,
                    P503UiEvent.PreviewTransactionEdit,
                    is P503UiEvent.ConfirmTransactionEdit,
                    is P503UiEvent.TransactionEditResult,
                    is P503UiEvent.UpdateTransferCorrectionField,
                    is P503UiEvent.OpenTransferEdit,
                    is P503UiEvent.OpenVoidConfirm,
                    is P503UiEvent.UpdateVoidReasonField,
                    is P503UiEvent.ConfirmVoid,
                    is P503UiEvent.TransactionVoidResult,
                    is P503UiEvent.OpenRecycleBin,
                    is P503UiEvent.RecycleBinResult,
                    P503UiEvent.CloseRecycleBin,
                    is P503UiEvent.OpenRestoreConfirm,
                    is P503UiEvent.UpdateRestoreReasonField,
                    is P503UiEvent.ConfirmRestore,
                    is P503UiEvent.TransactionRestoreResult,
                    P503UiEvent.CloseRestoreConfirm,
                    is P503UiEvent.RetryP705CommitStatusCheck,
                    -> state
                    else -> unhandled(state, event)
                }
        }

    private fun unhandled(
        state: P503AppState,
        event: P503UiEvent,
    ): Nothing = throw IllegalStateException("Unhandled P5-03 event $event in state $state")
}

/**
 * P7-05.B (spec section 4.4): the pure field-by-field difference preview. Display-only: it never
 * writes, never calls the facade and never constitutes commit permission (spec section 3.2). Each
 * frozen first-slice field is shown as its old display text against the draft's new one; an amount
 * that does not parse at the currency precision is shown verbatim (the commit rejects it
 * typed — the preview must not silently normalize it).
 */
private fun transactionEditPreview(
    origin: TransactionEditOrigin,
    draft: TransactionCorrectionDraft,
): TransactionEditPreview {
    val amountText = draft.amountText.ifBlank { origin.amountText }
    return TransactionEditPreview(
        fields =
            listOf(
                TransactionEditFieldDiff(
                    field = TransactionEditField.NOTE,
                    oldText = origin.note.orEmpty(),
                    newText = draft.note,
                ),
                TransactionEditFieldDiff(
                    field = TransactionEditField.STATISTICS_AT,
                    oldText = origin.statisticsAt.toString(),
                    newText = draft.statisticsAtText,
                ),
                TransactionEditFieldDiff(
                    field = TransactionEditField.AMOUNT,
                    oldText = origin.amountText,
                    newText = amountText,
                ),
                TransactionEditFieldDiff(
                    field = TransactionEditField.CATEGORY,
                    oldText = origin.categoryId?.value.orEmpty(),
                    newText = draft.categoryId?.value.orEmpty(),
                ),
                TransactionEditFieldDiff(
                    field = TransactionEditField.FUNDING_ACCOUNT,
                    oldText = origin.fundingAccountId?.value.orEmpty(),
                    newText = draft.fundingAccountId?.value.orEmpty(),
                ),
            ),
    )
}

/** P7-02: sets the draft's primary account while preserving the concrete subtype. */
private fun TypedEntryDraft.withPrimaryAccount(accountId: AccountId): TypedEntryDraft =
    when (this) {
        is ExpenseDraft -> copy(paymentAccountId = accountId)
        is IncomeDraft -> copy(receivingAccountId = accountId)
        is TransferDraft -> copy(sourceAccountId = accountId)
        is LendDraft -> copy(fundingAccountId = accountId)
        is CollectDraft -> copy(destinationAccountId = accountId)
        // P8-03 i2b (D-312; spec section 2.2): a refund's primary account IS its arrival account.
        is RefundReceiptDraft -> copy(destinationAccountId = accountId)
    }

/** P7-02: sets the draft's category while preserving the concrete subtype. */
private fun TypedEntryDraft.withCategory(categoryId: CategoryId): TypedEntryDraft =
    when (this) {
        is ExpenseDraft -> copy(categoryId = categoryId)
        is IncomeDraft -> copy(categoryId = categoryId)
        is TransferDraft -> copy(feeCategoryId = categoryId)
        is LendDraft -> this
        is CollectDraft -> copy(interestCategoryId = categoryId)
        // P8-03 i2b (D-312; spec section 2.4): the refund category is inherited read-only.
        is RefundReceiptDraft -> this
    }

/** P7-02.B transfer source drawer; absorbed on non-transfer drafts. */
private fun TypedEntryDraft.withTransferSourceAccount(accountId: AccountId): TypedEntryDraft = if (this is TransferDraft) copy(sourceAccountId = accountId) else this

/** P7-02.B transfer destination drawer; absorbed on non-transfer drafts. */
private fun TypedEntryDraft.withTransferDestinationAccount(accountId: AccountId): TypedEntryDraft = if (this is TransferDraft) copy(destinationAccountId = accountId) else this

/** P7-02.B transfer destination-credit text; absorbed on non-transfer drafts. */
private fun TypedEntryDraft.withTransferDestinationCredit(text: String): TypedEntryDraft = if (this is TransferDraft) copy(destinationCredit = text) else this

/** P7-02.B transfer fee text; absorbed on non-transfer drafts. */
private fun TypedEntryDraft.withTransferFee(text: String): TypedEntryDraft = if (this is TransferDraft) copy(fee = text) else this

/** P7-02.B transfer fee category; absorbed on non-transfer drafts. */
private fun TypedEntryDraft.withTransferFeeCategory(categoryId: CategoryId): TypedEntryDraft = if (this is TransferDraft) copy(feeCategoryId = categoryId) else this

/** P7-02.C lend counterparty; absorbed on non-lend drafts (E-1 type-specific field). */
private fun TypedEntryDraft.withLendCounterparty(counterpartyId: CounterpartyId): TypedEntryDraft = if (this is LendDraft) copy(counterpartyId = counterpartyId) else this

/** P7-02.C lend funding account; absorbed on non-lend drafts. */
private fun TypedEntryDraft.withLendFundingAccount(accountId: AccountId): TypedEntryDraft = if (this is LendDraft) copy(fundingAccountId = accountId) else this

/** P7-02.C lend amount text; absorbed on non-lend drafts. */
private fun TypedEntryDraft.withLendAmount(text: String): TypedEntryDraft = if (this is LendDraft) copy(amount = text) else this

/** P7-02.C collect counterparty; absorbed on non-collect drafts (E-1 type-specific field). */
private fun TypedEntryDraft.withCollectCounterparty(counterpartyId: CounterpartyId): TypedEntryDraft = if (this is CollectDraft) copy(counterpartyId = counterpartyId) else this

/** P7-02.C collect destination account; absorbed on non-collect drafts. */
private fun TypedEntryDraft.withCollectDestinationAccount(accountId: AccountId): TypedEntryDraft = if (this is CollectDraft) copy(destinationAccountId = accountId) else this

/** P7-02.C collect total-received text; absorbed on non-collect drafts. */
private fun TypedEntryDraft.withCollectTotal(text: String): TypedEntryDraft = if (this is CollectDraft) copy(totalReceived = text) else this

/** P7-02.C collect principal component text; absorbed on non-collect drafts. */
private fun TypedEntryDraft.withCollectPrincipal(text: String): TypedEntryDraft = if (this is CollectDraft) copy(principal = text) else this

/** P7-02.C collect interest component text; absorbed on non-collect drafts. */
private fun TypedEntryDraft.withCollectInterest(text: String): TypedEntryDraft = if (this is CollectDraft) copy(interest = text) else this

/** P7-02.C collect interest category; absorbed on non-collect drafts. */
private fun TypedEntryDraft.withCollectInterestCategory(categoryId: CategoryId): TypedEntryDraft = if (this is CollectDraft) copy(interestCategoryId = categoryId) else this

/** A1: 新建账户类型与当前导入槽位不匹配时的简明提示。 */
internal const val HIG_ACCOUNT_KIND_MISMATCH_NOTICE: String = "新建账户类型与当前槽位不匹配，未自动填入"

/**
 * D-376 batch 3A: true only inside the HIG steps (never on the P8 import surface, whose stage
 * stays ENTRY). This is what keeps the HIG-only hidden-row projection from touching P8's
 * ordinary list or its selection seeding. Top-level so the host can pass the same filter flag to
 * the batch presentation helpers.
 */
internal fun P503AppState.OverviewEmpty.higImportFilterActive(): Boolean = importOnlyExpenseAndIncome && higImportStage != HigImportStage.ENTRY

/**
 * A1: 解析新建账户的实际类型（优先最新目录快照中的账户，其次仍打开的建户表单）。
 * 无法解析时返回 null，由调用方按无法确认处理。
 */
internal fun resolveHigCreatedAccountKind(
    overview: P503AppState.OverviewEmpty,
    accountId: AccountId,
): AccountKind? =
    overview.catalogSnapshot
        ?.manageableAccounts
        ?.firstOrNull { it.accountId == accountId }
        ?.kind
        ?: (overview.catalogDialog as? CatalogDialog.CreateAccount)?.kind
