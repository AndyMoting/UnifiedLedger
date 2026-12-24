package com.unifiedledger.ui

import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.EntryExpressionCode
import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.EntryType
import com.unifiedledger.application.ExpenseDraft
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SearchFailureCode
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

/**
 * P5-03 shared UI state machine (spec sections 7.1-7.2). Twelve P5-03/P7-01/P7-02 states plus
 * the single P7-03.C read-only detail state.
 *
 * `Ready` is the platform-startup-concluded entry state that consumes the initial
 * authoritative load. `OverviewEmpty` carries the authoritative current state: an empty
 * ledger renders the empty state, a non-empty ledger renders the transaction list and
 * per-account balances. `Created`/`NoChange`/`Recovered` are transient result states
 * followed by an authoritative refresh back to `OverviewEmpty`. Startup retry ownership
 * belongs to the platform composition roots and their `P503StartupState`, not this machine.
 *
 * P7-03.C (D-145) extends `OverviewEmpty` with the shared month cursor and the unified
 * monthly payload, and adds `TransactionDetail` (read-only, reached only from a HOME flow
 * row; spec section 6.1). The new events never throw in any state (table 6.2a); every
 * pre-existing unlisted combination stays ISE (G-B).
 *
 * P7-04.C (D-146) adds the IMPORT tab's [OverviewEmpty.importReview] projection and the
 * [ImportCandidateDetail] state (reached only from an IMPORT list row). The import events are
 * absorbed in every state outside their designed effects and never throw; every pre-existing
 * unlisted combination — including `Exit` (spec section 6.3, P7-02 §6.2b) — stays unlisted.
 *
 * P7-04.D (D-146) adds the batch confirmation states: [ImportBatchConfirm] (the authorization
 * snapshot confirm page) and [ImportBatchSubmitting] (the per-item dispatch state, back
 * intercepted 沿 Submitting 语义). Their events follow the same table 6.2a discipline: effect in
 * the designed state, absorbed elsewhere, never an ISE; `Exit` stays unlisted on them too.
 *
 * P7-05 (D-156; spec sections 3.5/4.4) adds the correction/void/recycle-bin surfaces:
 * [TransactionEdit] (the independent correction form + difference preview + explicit confirm),
 * [VoidConfirm] (the reason + explicit confirm page) and [RecycleBin] (the voided-transaction
 * list plus the nested [RestoreConfirm] sub-state). The correction surface carries the CAS token
 * (`currentVersionId`) the design requires; the void/restore family carries none — it is guarded
 * by the void-fact sequence (DP-8). All three carry a per-operation submitting marker and never
 * invent a new transient result family — the `Submitting`/`UnknownCommit` discipline is reused
 * (a submitting surface never leaves, a submitting operation is never re-entered). The new
 * events only define P7-05 transitions; every pre-existing event x state combination is
 * unchanged and every unlisted combination stays `unhandled` (the G-B discipline).
 */
sealed interface P503AppState {
    /**
     * P5-03 platform-startup-concluded ENTRY state (the surface rendered between the startup gate
     * reaching Ready and the initial authoritative load landing on [OverviewEmpty]).
     *
     * P7-09 09.0 fix (P1-A; spec sections 2.2/3/4; D-225 Q19): the ENTRY surface carries the SAME
     * single pending inbound-navigation slot the routing-table surfaces carry. Before this fix
     * `Ready` was a field-less `data object`, so a cold-start share (buffered in the composition
     * root's channel and drained on subscribe, while the shared host is still on this entry
     * surface) was routed into the `else ->` branch of [decideExternalNavigation] and the slot
     * write was ABSORBED — the request was silently dropped, exactly the defect 09.0 exists to
     * remove. Because the spec FREEZES the slot in the reducer (not a host field), the entry
     * surface must be able to hold it: a cold-start share now lands a VISIBLE Busy slot here and
     * is retained until the surface advances. The `null` default keeps every pre-P7-09
     * construction and copy site compiling.
     */
    data class Ready(
        /**
         * P7-09 09.0 (spec sections 2.2/3): the single pending inbound-navigation slot; see
         * [OverviewEmpty.pendingExternalNavigation]. Non-null renders the visible Busy/待处理 result
         * on the entry surface, so a cold-start share is never silently absorbed.
         */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /**
         * P7-09 09.0 / T4 (spec sections 1.7/2.2; P2-2 fix): the visible Busy/待处理 result of a
         * blocked host operation (a second file pick while one intake pipeline runs). Carried by
         * EVERY slot surface (not only [OverviewEmpty]), so a refused second pick is visible on the
         * very surface the user is on rather than dropped.
         */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
    ) : P503AppState

    /**
     * P7-01.D catalog management lives on the overview as optional fields (spec section 7):
     * when [selectedTab] is ACCOUNTS the shell renders the manageable accounts plus the shared
     * two-level category tree instead of the read-only balance list. [catalogSnapshot] is the
     * authoritative projection the host read from the facade (names replacing bare ids);
     * [catalogDialog] is the open form and [catalogNotice] the last outcome banner. Every
     * catalog transition stays in the pure reducer. The defaults keep all pre-P7-01 constructor
     * and copy sites compiling.
     *
     * P7-03.C (D-145): [selectedMonth] is the shared month cursor of the monthly presentation
     * (`null` = 本月， resolved from the injected [LedgerClock] at request time; R-Q06-2);
     * [selectableMonths] is the frozen SelectMonth domain `[first transaction statistics month,
     * 本月]` the host read from [com.unifiedledger.application.QueryMonthlyActivity.selectableMonths]
     * (P703SPEC-10; out-of-domain SelectMonth is absorbed, spec section 6.2); [monthlyActivity]
     * is the last successful unified monthly payload feeding the home month card, the category
     * drilldown and the trend (plan section 5.1: one result, three presentations).
     */
    data class OverviewEmpty(
        val state: LedgerCurrentState,
        val selectedTab: P503Tab = P503Tab.HOME,
        val catalogSnapshot: CatalogSnapshotView? = null,
        val catalogDialog: CatalogDialog = CatalogDialog.None,
        val catalogNotice: CatalogNotice? = null,
        /**
         * P7-02.A E-2 (G-C): the intent the host carries after one determinate success
         * (Created/NoChange/Recovered) and its authoritative refresh, so "record again" can
         * start a fresh editor from the retained fields. `null` on startup, initial entry and
         * ordinary refreshes; never persisted.
         */
        val retainedIntent: RetainedEntryIntent? = null,
        /**
         * P7-02.D E-4: the reducer's render copy of the persisted pin set. `TogglePin` sets it to
         * the store's authoritative membership on the overview only (ordering preference, zero
         * accounting effect); the host seeds it from the
         * [com.unifiedledger.application.EntryPreferenceStore] on load/refresh and persists each
         * toggle. Every transition that rebuilds an overview from a carried one keeps this set, so
         * the management rows can never offer a pin action whose direction contradicts the store
         * (A02PIN-002).
         */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /** P7-03.C: the shared month cursor; `null` = 本月 (clock-resolved, R-Q06-2). */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** P7-03.C: the frozen SelectMonth domain, old to new; empty = nothing selectable. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** P7-03.C: the last successful unified monthly payload for the effective month. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /**
         * P7-03.D (F2): the monthly payload is known to be absent for this overview because the
         * READ retry that recovered a monthly failure does not re-request it — `RetryRefresh` is
         * deliberately outside the frozen monthly re-request trigger set (spec 6.2 residual
         * boundary (a)). The retry still preserves the month cursor and the SelectMonth domain
         * read from the retained overview, and the monthly region then presents the explicit
         * 月度数据未加载——请重新选择月份 affordance whose re-select action dispatches
         * `SelectMonth` (trigger (b), which always re-requests). `false` on every other path,
         * including all pre-P7-03 flows.
         */
        val monthlyReloadRequired: Boolean = false,
        /**
         * P7-04.C (D-146; spec section 6.1): the IMPORT tab's authoritative projection (candidate
         * list through the section 3.3.1 classification matrix, selection set, in-session decision
         * drafts, the most recent intake session summary and the typed failure banners). `null`
         * before the first IMPORT load — the catalogSnapshot-style optional field keeps every
         * pre-P7-04 constructor site compiling untouched.
         */
        val importReview: ImportReviewView? = null,
        /**
         * P7-07 07.D (D-184; spec section 5): the last landed budget-month read for the
         * effective month (ONE bounded read folded into every configured scope). A typed
         * failure is carried as-is — the budget region renders the explicit failure copy and
         * never a zero; `null` before the first landing. The optional field keeps every
         * pre-P7-07 constructor site compiling.
         */
        val budgetView: BudgetMonthViewResult? = null,
        /**
         * P7-09 09.0 (spec sections 2.2/3; D-225): the single pending inbound-navigation slot
         * (at most one held request; no unbounded queue, no silent drop). Non-null renders the
         * visible Busy/待处理 result. Additive with a `null` default so every pre-P7-09
         * constructor and copy site keeps compiling; the slot carries no URI, file name or
         * amount.
         */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /**
         * P7-09 09.0 / T4 (spec sections 1.7/2.2): the visible Busy/待处理 result of a blocked
         * host operation (the second file pick that arrived while one intake pipeline ran — the
         * former silent `-> Unit` drop). Additive with a `null` default; renders a strip with
         * zero formal effect.
         */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
        /**
         * P8-00 shell (D-301; spec section 1.1): the state-internal import-surface route. When
         * true the overview renders the existing import projection ([importReview]) instead of
         * the selected tab's content — the route the drawer's 导入账单 entry and the launcher
         * shortcut's `OpenImportTab` leg both take ([P503UiEvent.OpenImportSurface]); a bottom
         * bar tap (`SelectTab`) leaves the surface and returns to the chosen tab. The import
         * events and projection semantics are unchanged (V-2). Additive with a `false` default,
         * so every pre-P8 constructor and copy site keeps compiling.
         */
        val importSurface: Boolean = false,
        /**
         * P8-00 b3 (V-5 返回保滚动位 mechanism): the ORIGIN list's scroll position captured when
         * the user left the overview for a secondary surface (HOME flow list → transaction
         * detail; ACCOUNTS account list → account flow), restored when the exact overview comes
         * back. The mechanism is state-internal (reducer-carried, the import-surface pattern):
         * the entry event (`SelectTransaction`/`SelectAccountFlow`) samples the position the
         * screen passes in, and the close transitions (`CloseTransactionDetail`/
         * `CloseAccountFlow`/`Back`) return it with the preserved overview. There is deliberately
         * NO async write-back hop — the reducer never carries a pending-scroll slot — so a
         * late/stale scroll write-back cannot exist; the one-shot consume
         * ([P503UiEvent.ListScrollRestored]) clears the field after the screen applied it, so a
         * later unrelated re-entry never replays a stale position. `null` = no position captured
         * (every pre-b3 path, no restore).
         */
        val originListScroll: ListScrollPosition? = null,
        /**
         * P8-06 batch b (D-343 sections 3.1.3/3.7): the analysis page's INDEPENDENT report region
         * slot ([P806ReportRegionState]) — its own period cursor, its own six-state payload and its
         * own request identity, none of which reuse the monthly payload or the shared
         * [selectedMonth] cursor. `null` = this graph wires no report capability (未接线不渲染), and
         * the authoritative refresh seeds a fresh slot only when the composition reports the
         * capability, so no old request or payload survives it. Additive with a `null` default, so
         * every pre-batch construction and copy site keeps compiling; the read-only surfaces that
         * carry this overview preserve the slot untouched (a read-only return starts no read).
         */
        val reportRegion: P806ReportRegionState? = null,
        /**
         * D-369 B (spec section 7.1): the ACCOUNTS tab's 账户与分类管理 secondary route — the same
         * state-internal pattern as [importSurface], declared last so no positional construction
         * site changes meaning. The Android first screen keeps the per-currency net worth, the
         * lending placeholders and the real asset/liability accounts with their account-flow
         * entries; the management sections (add/rename/disable/pin/category/tag/merchant) move
         * behind this route. [P503UiEvent.OpenCatalogManagement] sets it;
         * `CloseCatalogManagement`, `Back` and a bottom-bar tab tap clear it. Every other overview
         * field — tab cursor, month, payloads, pinned set, origin scroll — is preserved, and the
         * route changes no command semantics: the management surface keeps its forms and its
         * catalog version. Additive with a `false` default, so every pre-B construction and copy
         * site keeps compiling and the LEGACY profile renders exactly the pre-B surface.
         */
        val catalogManagementSurface: Boolean = false,
        /**
         * D-S2-3 (spec §10.7; D-374 section 3.6): the HIG shell's push-in page — `外观与显示` (设置) or
         * `版本与许可` (关于). `null` = the shell itself, so a P8 composition (which can never open one:
         * the two drawer rows exist only in the HIG drawer) renders byte-identically. [P503UiEvent
         * .OpenShellPage] sets it, [P503UiEvent.CloseShellPage] and `Back` clear it; a bottom-bar tab
         * tap clears it too. The page is a presentation carrier only: it changes no command, no read,
         * no amount and no write path. Additive with a `null` default, so every pre-S2 construction and
         * copy site keeps compiling.
         */
        val shellPage: P503ShellPage? = null,
        /**
         * D-376 batch 3A: the HIG import's current step. The three steps live INSIDE this overview
         * (never a new top-level state), so every existing overview transition — Desktop P8
         * included — keeps its behavior and no positional constructor site changes meaning. The
         * default ENTRY keeps every pre-B3 construction and copy site compiling.
         */
        val higImportStage: HigImportStage = HigImportStage.ENTRY,
        /**
         * D-376 batch 3A: the HIG 「只看支出/收入」 toggle. True by default (the preview starts on
         * the ordinary expense/income projection); it applies ONLY to the HIG session page read
         * (`onlyExpenseAndIncome`), never to the P8 whole-list read. Pruning is pure state; the
         * host re-reads the session page so the visible window matches the toggle.
         */
        val importOnlyExpenseAndIncome: Boolean = true,
        /**
         * D-376 batch 3A: the session's distinct account-link keys with their stored mapping
         * targets (one bounded read). Empty while loading or when the session carries none.
         */
        val higAccountLinks: List<ImportAccountLinkSummary> = emptyList(),
        /** True while the host is reading [higAccountLinks]; cleared by the landing event. */
        val higAccountLinkLoading: Boolean = false,
        /**
         * A1: the session rows with `account_link_key IS NULL` awaiting confirmation and no funding
         * account chosen yet. Keeps Step 1 open even when no link keys exist and feeds its card.
         */
        val higAccountLinkUnlinkedCount: Int = 0,
        /**
         * A2: true once a landing (success or failure) arrived for this session's account-link read.
         * Returning from Step 2 to Step 1 with data present must not restart the loading copy.
         */
        val higAccountLinksLoaded: Boolean = false,
        /**
         * D-376 batch 3A (review B1): true when the session's account-link read FAILED, so the
         * ACCOUNT_LINK step can show an explicit failure banner + 重试 instead of the genuine
         * "这份账单没有需要关联的账户。" empty state. Cleared by the next successful landing.
         */
        val higAccountLinkLoadFailed: Boolean = false,
        /**
         * D-376 batch 3A (review B2/B3): the intake session's REAL format id, threaded from
         * `startHigImportSteps(inputRef, formatId)`. Account-link mappings persist under THIS id
         * (never one derived from the loaded page-1 rows, which may not have landed yet), and it
         * is cleared whenever the HIG session scope ends.
         */
        val higSessionFormatId: String? = null,
        /**
         * D-376 batch 3A: the account-link key whose 「新建账户」 form is open. A successful
         * `CreateAccount` receipt is mapped to this key by the host and the field is cleared.
         */
        val higPendingAccountLinkKey: String? = null,
        /**
         * A1: Step 2/3 的「＋ 新建账户」等待回填目标：槽位与要写入的候选草稿集合。
         * 创建成功后由 host 调 [P503UiEvent.HigImportAccountCreated] 一次性回填并清空。
         */
        val higPendingAccountCreateSlot: ImportAccountSlot? = null,
        val higPendingAccountCreateCandidateIds: Set<com.unifiedledger.application.ImportCandidateId> = emptySet(),
        /** The last completed HIG batch's honest per-outcome summary, or null. */
        val higImportCompletion: HigImportCompletionSummary? = null,
        /**
         * D-376 batch 3A: the latest effective import-created transaction's `YYYY-MM`, or null
         * when none was read yet / the ledger has none. Published by the host's bounded
         * [com.unifiedledger.application.ImportLatestMonthReadPort] read.
         */
        val latestImportMonth: String? = null,
    ) : P503AppState

    data class Editing(
        val draft: TypedEntryDraft,
        val requestId: RequestId?,
        // P5-04.2: overview snapshot + source tab captured when the editor flow started.
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        /**
         * P7-02.D E-3 (P2-6): the current entry-expression evaluation result. The calculator
         * shows the exact result (or the typed rejection) first; only an explicit
         * `ApplyExpressionResult` with a valid preview rewrites the amount text — the reducer
         * never silently edits the amount.
         */
        val expressionPreview: ExpressionPreview? = null,
        /**
         * P702SPEC-03: the open counterparty create/rename form, if any. Editor-local dialog
         * state (mirrors the P7-01 catalog dialog pattern at much smaller scope); it is dropped
         * by every transition away from `Editing` and never blocks the draft.
         */
        val counterpartyDialog: CounterpartyDialog? = null,
        /**
         * A-02 FIX-PIN-2: the overview's pin set, carried through the flow so the overview rebuilt
         * by `Back` keeps the pin marks (and their action direction) instead of resetting them.
         * Every flow state that can reach a `Back` reconstruction carries it, so no close path can
         * drop a persisted pin.
         */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /**
         * A-02 FIX-MONTH-2 (D-152): the pre-editor monthly snapshot, carried mechanically through
         * every in-flow transition (the FIX-PIN-2 precedent) so the `Back` rebuild of
         * [OverviewEmpty] restores the month card payload and the shared month cursor
         * (A02MONTH-001's editor-switch path). The flow is zero-write (Cancel/Back drop the
         * draft), so the payload cannot go stale while editing; `Back` restores
         * `monthlyReloadRequired = false` — a present payload never needs a reload, and an absent
         * one keeps the pre-fix AWAITING surface. Empty defaults keep every pre-D constructor and
         * copy site compiling; a determinate-success confirmation (`Created`) starts a fresh
         * refresh and never consumes the carried snapshot.
         */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /** P7-09 09.0 (spec sections 2.2/3): the single pending inbound-navigation slot; see [OverviewEmpty.pendingExternalNavigation]. */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /** P7-09 09.0 / T4 (P2-2 fix): the visible Busy/待处理 result; see [OverviewEmpty.externalNavigationBusy]. */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
        /**
         * P8-03 i2b (D-312; spec section 2.2): the bounded refundable-original candidate page the
         * host read for THIS editor. `null` = not read yet (the edit screen renders the frozen
         * 「正在读取可退交易…」 window); a typed
         * [com.unifiedledger.application.ManualRefundCandidatesResult] carries either the rows or
         * the typed read failure, never a faked empty page (V-13). Defaulted so every pre-P8-03
         * construction and copy site keeps compiling.
         */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
        /**
         * P8-03 i2b (D-312; spec section 2.3): the refund candidate read's retry counter. The host
         * effect keys on it together with `refundCandidates == null`, so one retry re-reads exactly
         * once and no amount/occurred-at keystroke can ever trigger a re-read.
         */
        val refundCandidatesAttempt: Int = 0,
    ) : P503AppState

    data class AwaitingConfirmation(
        val draft: TypedEntryDraft,
        val requestId: RequestId,
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        // P5-04.3: display labels carried from Continue (the host resolves them from
        // ManualExpenseOptions); the reducer falls back to the draft id values, so the
        // empty default is defensive only.
        val paymentAccountLabel: String = "",
        val categoryLabel: String = "",
        /**
         * A-02 FIX-CONFIRM-1: the type-owned labels the confirmation page's transfer and lending
         * rows need. `null` for every type that owns no such row, and for a draft whose object
         * was never resolved.
         */
        val destinationAccountLabel: String? = null,
        val counterpartyLabel: String? = null,
        /**
         * P8-03 i2b (D-312; spec section 2.2): the refund's `date · category` original-transaction
         * line, resolved by the reducer from the candidate page it already holds. `null` for every
         * type that owns no such row (the confirmation page then renders no 原交易 line).
         */
        val originalTransactionLabel: String? = null,
        /** A-02 FIX-PIN-2: see [Editing.pinnedTargets]. */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /** P7-09 09.0 (spec sections 2.2/3): the single pending inbound-navigation slot; see [OverviewEmpty.pendingExternalNavigation]. */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /** P7-09 09.0 / T4 (P2-2 fix): the visible Busy/待处理 result; see [OverviewEmpty.externalNavigationBusy]. */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
        /**
         * P8-03 i2b (D-312; spec section 2.3): the candidate page carried from the editor, so the
         * confirmation and every re-entry screen read the same page the user selected from instead
         * of showing a permanent "not read yet" window. Never re-read on these surfaces.
         */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
    ) : P503AppState

    data class Submitting(
        val draft: TypedEntryDraft,
        val requestId: RequestId,
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        /** A-02 FIX-PIN-2: see [Editing.pinnedTargets]. */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /** P7-09 09.0 (spec sections 2.2/3): the single pending inbound-navigation slot; see [OverviewEmpty.pendingExternalNavigation]. */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /** P7-09 09.0 / T4 (P2-2 fix): the visible Busy/待处理 result; see [OverviewEmpty.externalNavigationBusy]. */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
        /** P8-03 i2b (D-312; spec section 2.3): the candidate page carried from the editor. */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
    ) : P503AppState

    data object Created : P503AppState

    data object NoChange : P503AppState

    data class RequestIdentityConflict(
        val draft: TypedEntryDraft,
        val requestId: RequestId,
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        /** A-02 FIX-PIN-2: see [Editing.pinnedTargets]. */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /** P8-03 i2b (D-312; spec section 2.3): the candidate page carried from the editor. */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
    ) : P503AppState

    data class DomainRejected(
        val draft: TypedEntryDraft,
        val requestId: RequestId,
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        /** A-02 FIX-PIN-2: see [Editing.pinnedTargets]. */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /**
         * P8-03 i2b (D-312; spec section 2.6): the type's typed rejection code. The refund-receipt branch carries
         * the frozen closed-set member, and the screen renders its sentence through
         * `refundRejectionText`, so the state keeps proving membership in the eight-code set
         * instead of holding a pre-rendered string. `null` keeps every other type's frozen generic
         * rejection banner.
         */
        val refundRejectionCode: com.unifiedledger.application.ManualRefundRejectionCode? = null,
        /** P8-03 i2b (D-312; spec section 2.3): the candidate page carried from the editor. */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
    ) : P503AppState

    data class InfrastructureFailure(
        val context: InfrastructureFailureContext,
        // context == SUBMISSION: draft/requestId are always present (same-intent retry/return);
        // context == READ: both are null (finding P503Q-014).
        val draft: TypedEntryDraft? = null,
        val requestId: RequestId? = null,
        // P5-04.2: overview snapshot + source tab (meaningful only for SUBMISSION; READ is null).
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        /**
         * P7-03.C/D (D-145; spec section 6.2 matrix, 4.3, C04): the monthly read failure preserves
         * the last successful overview (tab, month cursor and monthly payload) so the read
         * failure keeps the previously rendered month visible next to the explicit failure
         * banner, never rendered as zeros or an empty month (R-Q06-4). The composition root renders
         * this retained overview read-only behind the failure banner whenever it is non-null
         * (F1); when it is `null` (every pre-P7-03 READ failure path) the bare recoverable failure
         * page is rendered with its unchanged retry. Read-only payload: the existing READ retry
         * semantics are unchanged (spec 6.3) and recovery from a monthly failure is a
         * re-dispatched SelectMonth (residual boundary (a) of section 6.2).
         */
        val monthlyOverview: OverviewEmpty? = null,
        /** A-02 FIX-PIN-2: see [Editing.pinnedTargets]. */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /**
         * A-02 FIX-MONTH-2: see [Editing.selectedMonth]. Carried by the SUBMISSION context's flow
         * (the same snapshot the submitting flow held); the READ context never populates it (its
         * monthly retention is [monthlyOverview]'s own contract).
         */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /**
         * P8-03 i2b (D-312; spec sections 2.3/5): the candidate page carried from the submitting
         * flow, so a retry that lands on a re-entry screen still has the rows and never shows the
         * permanently-loading window (V-13). `null` only when the flow never had a refund draft.
         */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
        /** READ failure sub-kind: a stale catalog authority is not a broken local database. */
        val readFailure: ReadFailureKind = ReadFailureKind.UNAVAILABLE,
    ) : P503AppState

    /**
     * P7-03.C (D-145; spec section 6.1): the read-only transaction detail state. Reached only
     * from a HOME flow row (仅 HOME 行可达). Carries the overview to return to (so
     * CloseTransactionDetail/Back restore the exact tab, month cursor and monthly payload, C03),
     * the origin tab, the requested transaction id and the host-resolved typed detail payload
     * ([com.unifiedledger.application.TransactionDetailResult]: Success/NotFound/InvalidState/
     * Unavailable). Zero edit entries: the page renders read-only data only (本批不做编辑 UI).
     */
    data class TransactionDetail(
        val overview: OverviewEmpty,
        val originTab: P503Tab,
        val transactionId: TransactionId,
        val detail: com.unifiedledger.application.TransactionDetailResult,
        // P7-08 08.D (spec section 3.5): the read-only annotation history the host read under the
        // SAME lease as the detail payload. `null` = the read is unavailable (unwired port or
        // unreadable) and the detail renders no history block; an EMPTY list is the honest
        // "never annotated". Read-only display only — zero edit entries ride this field.
        val annotationHistory: List<com.unifiedledger.application.TransactionAnnotationHistoryEntry>? = null,
        /**
         * P8-00 b3 (V-6): the read-only financial version history the host read under the SAME
         * lease as the detail (the annotationHistory twin). `null` = the read is unavailable
         * (unwired port, unreadable, or the surface was never opened after the landing) and the
         * detail renders no version-history block; a Success carries the full chain. Read-only
         * display only — zero action entries ride this field (the D-223 precedent).
         */
        val versionHistory: com.unifiedledger.application.TransactionVersionHistoryResult? = null,
        /**
         * P8-06 typed returnTo 批 1 (D-360 Q1/D-361) and 批 2: the typed return target of this
         * detail. `null` = the HOME entry (close returns [overview], today's behavior unchanged);
         * [TransactionDetailReturnTo.AccountsFlow] = the account-flow entry (close returns the
         * carried flow whole: loaded rows, totalCount and the sampled scroll preserved);
         * [TransactionDetailReturnTo.Search] = the search-result entry (close returns the carried
         * search surface whole: loaded pages, totalCount/cursor and the sampled scroll preserved);
         * [TransactionDetailReturnTo.ReportDrilldown] = the report-drilldown entry (close returns
         * the carried drilldown whole: loaded rows, count, cursor and scroll preserved).
         * The frozen domain is FOUR values — there is NO `Overview(...)` variant, the HOME target
         * IS `null` (D-360 Q1). The carried write-back sites share
         * [resolveTransactionDetailReturnTo] as their overview identity map; close returns the
         * TARGET SURFACE itself (`when (returnTo)` in the reducer, the ReconciliationBackTarget
         * precedent).
         *
         * `originTab` 填法说明（勿读出含义）：账户面进入时 `originTab` 填入口所在 overview 的
         * `selectedTab`，仅仅因为 `TransactionDetail.originTab` 是必填字段、而该字段在详情路径
         * 上没有任何消费者（reducer 不读它，详情屏也不接收它）——它是既有构造形的合规填充，
         * 不是返回目的地，也不携带任何语义；返回目的地由 [returnTo] 独自承载。
         */
        val returnTo: TransactionDetailReturnTo? = null,
        /**
         * D-372 batch 4 (recovery §14-15): the READ-ONLY route-replacement preview of this
         * transaction, read by the host under the SAME operation lease as the detail and ONLY for a
         * HOME-entered detail (`returnTo == null`). A secondary-surface detail never reads it, so
         * this field stays `null` there by construction.
         *
         * `null` = no approved replacement is offered (not import-created, not one of the two
         * approved shapes, or the preview could not PROVE eligibility) and the detail renders no
         * replacement entry. A non-null preview is DISPLAY DATA ONLY — it never authorizes the
         * commit, which re-reads the complete stored snapshot inside its own claim transaction.
         */
        val routeReplacementPreview: ImportRouteReplacementPreview? = null,
        /**
         * D-372 batch 4: the owned/real/active ASSET accounts the transfer shape may offer as the
         * OTHER leg (the same projection the manual transfer entry uses), read in the same lease as
         * the preview and never during recomposition. Display options only — the commit revalidates
         * the chosen account against the fresh catalog. [RouteReplacementTargetOptions.Unavailable]
         * is the honest "not read" state; it is never an empty-but-authoritative list.
         */
        val routeReplacementTargetOptions: RouteReplacementTargetOptions = RouteReplacementTargetOptions.Unavailable,
        /**
         * D-372 batch 4: the ledger GENERATION the route-replacement preview/options were read on
         * (null = no preview read / unwired). The surface the entry opens carries it, and the
         * explicit confirm submits on exactly this graph, so a submit can never run against a
         * different graph than the preview the user saw.
         */
        val routeReplacementGraphGeneration: Generation? = null,
    ) : P503AppState

    /**
     * P8-00 b3 (V-5; D-301 spec sections 1.3/2.6), read source replaced by P8-06 batch b: the
     * read-only account-flow secondary surface, reached only from an asset-screen account row
     * (仅资产行可达). [overview] is carried so every exit restores the exact tab/month/payload (the
     * preserved-overview discipline, C03).
     *
     * The rows are the account's OWN postings, read page by page through one P806 account
     * snapshot per request ([com.unifiedledger.application.P806AccountPostingsQuery], page 100,
     * its frozen order and cursor, full history). [loadedRows] accumulates the landed pages;
     * [totalCount] is the snapshot's own exact posting count (`null` = no success yet, never a
     * fabricated zero). The surface displays 「N 条账户变动」 from [totalCount] and per-row
     * 「资金发生日期」 + this account's exact signed amount (D-343 section 3.2.2).
     *
     * [nextCursor] is the P806 continuation cursor (`null` = the last page, or no success yet).
     * [failure] is the last request's typed failure: the loaded rows/count stay visible beside it
     * (fail-closed, never a silent truncation) and the cursor is kept so a retry re-requests the
     * same page — except after a catalog advance, where the reducer resets the cursor so the
     * retry reads the first page. [unwired] marks a graph without the account read (no empty
     * claim). [pageRequestToken] is the HOST-assigned monotonic request identity: it outlives this
     * state, so a close + same-account reopen keeps issuing newer tokens, and a landing applies
     * only when its capture still matches (the search surface's late-write discipline).
     *
     * The surface's own scroll position rides [listScroll]: it is written by the reducer's
     * synchronous `SelectReconciliationQueue` transition (the sampled position from the event) and
     * consumed once by `ListScrollRestored`, exactly like the accounts list — so 返回 from the
     * reconciliation queue lands on the same row (V-10 返回保留滚动位).
     */
    data class AccountFlow(
        val overview: OverviewEmpty,
        val accountId: AccountId,
        /** The header副行 the host resolved at open time (「名称 · 类型 · 币种」). */
        val balanceLine: String,
        /** The account's exact display balance (minor units + currency) for the header大字. */
        val balanceMinorUnits: Long,
        val balanceCurrency: com.unifiedledger.domain.CurrencyUnit,
        /** The account's landed posting rows, in the read's own order (no re-sort). */
        val loadedRows: List<com.unifiedledger.application.P806AccountPostingRow> = emptyList(),
        /** The last successful snapshot's exact posting count (`null` = never succeeded). */
        val totalCount: Int? = null,
        /** The P806 continuation cursor (`null` = last page, or no success yet). */
        val nextCursor: com.unifiedledger.application.P806AccountCursor? = null,
        /** True while one account-page read is in flight (a duplicate request is absorbed). */
        val rowsLoading: Boolean = false,
        /** The last request's typed failure; the loaded rows/count stay beside it. */
        val failure: com.unifiedledger.application.P806SnapshotFailure? = null,
        /** This graph wires no P806 account query: an explicit state, never an empty account. */
        val unwired: Boolean = false,
        /**
         * The provenance of the loaded page set: the lease generation and the query-instance
         * catalog version the last success was read under. A continuation may only run (and only
         * append) while both still match; otherwise the surface retries from the first page and
         * replaces the set whole (D-343 section 3.7).
         */
        val loadedGeneration: Generation? = null,
        val loadedCatalogVersion: Long? = null,
        /** The host-assigned monotonic request identity of the account-page read (see the KDoc). */
        val pageRequestToken: Long = 0L,
        /**
         * P8-01a i3a (V-10 返回保留滚动位); P8-06 typed returnTo 批 1: this surface's restore slot
         * with TWO writers — the reducer's synchronous `SelectReconciliationQueue` transition and
         * the detail open (`SelectTransaction` from an account-flow row, the 批 1 entry); both land
         * the position sampled synchronously at the leaving click. Consumed once by
         * `ListScrollRestored` after the screen applied it, so 返回 from either detour restores the
         * same row. Same one-shot consume, no new scroll field.
         */
        val listScroll: ListScrollPosition? = null,
    ) : P503AppState {
        /** Whether the account postings walk may still continue. */
        val hasMorePages: Boolean get() = nextCursor != null
    }

    /**
     * P8-06 batch 3 (D-362 1/2; spec sections 3.7/3.9/3.10.4): the read-only report drilldown — ONE
     * full-screen secondary surface shared by the report period entry, a level-1 category's
     * 「全部明细」 entry and a level-2 category's own entry. [overview] is carried so every exit
     * restores the exact analysis page (tab, period cursor, report slot and its scroll position);
     * [target] is the typed condition the page was opened for (the period window, or one category
     * subtree of that window).
     *
     * The rows are the ordinary detail page read through one P806 drilldown snapshot per request
     * ([com.unifiedledger.application.P806DrilldownQuery], page 50, its frozen keyset order and
     * cursor). [loadedRows] accumulates the landed pages (no re-sort: the read's order is the
     * display order, day-grouped by the screen); [totalCount] is the snapshot's own exact count
     * (`null` = no success yet, never a fabricated zero). [nextCursor] is the P806 continuation
     * cursor (`null` = the last page, or no success yet). [failure] is the last request's typed
     * failure: the loaded rows/count stay visible beside it (fail-closed, never a silent truncation)
     * and the cursor is kept so a retry re-requests the same page — EXCEPT after a generation or
     * catalog advance, where the cursor is cleared so the retry reads the first page. [unwired]
     * marks a graph without the drilldown read.
     *
     * [pageRequestToken] is the HOST-assigned monotonic request identity: it outlives this state, so
     * a close + reopen keeps issuing newer tokens, and a landing applies only when its capture still
     * matches. [loadedGeneration]/[loadedCatalogVersion] are the provenance of the loaded page set; a
     * continuation may only run and only append while both still match. [landedAsOf] is the read
     * instant shown in the header (`null` = the clock was unusable; this query has no clock
     * dependency, so the read still runs and the header simply carries no time). [listScroll] is this
     * page's OWN one-shot restore slot (the read-only detail round trip), consumed once by
     * [P503UiEvent.ListScrollRestored]; it is never the analysis page's scroll position.
     */
    data class ReportDrilldown(
        val overview: OverviewEmpty,
        val target: ReportDrilldownTarget,
        /** The landed detail rows, in the read's own keyset order (day-grouped by the screen). */
        val loadedRows: List<LedgerEntryRow> = emptyList(),
        /** The last successful snapshot's exact transaction count (`null` = never succeeded). */
        val totalCount: Int? = null,
        /** The P806 continuation cursor (`null` = last page, or no success yet). */
        val nextCursor: P806TransactionCursor? = null,
        /** True while one drilldown-page read is in flight (a duplicate request is absorbed). */
        val rowsLoading: Boolean = false,
        /** The last request's typed failure; the loaded rows/count stay beside it. */
        val failure: P806SnapshotFailure? = null,
        /** This graph wires no P806 drilldown query: an explicit state, never an empty result. */
        val unwired: Boolean = false,
        /** The host's monotonic request identity of the drilldown-page read (see the KDoc). */
        val pageRequestToken: Long = 0,
        /** The provenance of the loaded page set (see the KDoc). */
        val loadedGeneration: Generation? = null,
        val loadedCatalogVersion: Long? = null,
        /** The read instant of the last accepted landing (`null` = no usable clock). */
        val landedAsOf: Instant? = null,
        /** This page's one-shot restore slot for the read-only detail round trip. */
        val listScroll: ListScrollPosition? = null,
        /**
         * P8-06 batch 4 (D-362 1): the calendar surface a DAY target was opened from, carried
         * whole so the day detail's close returns the same month, payload and scroll. `null` on the
         * batch-3 period/category paths, whose close still returns [overview] unchanged (the
         * original return semantics). Additive with a `null` default so every pre-batch-4
         * construction keeps compiling.
         */
        val returnToCalendar: Calendar? = null,
    ) : P503AppState {
        /** Whether the drilldown page walk may still continue. */
        val hasMorePages: Boolean get() = nextCursor != null
    }

    /**
     * P8-06 batch 4 (D-362 1; spec sections 3.7/3.8/3.10): the read-only monthly calendar — ONE
     * full-screen secondary surface reached from the HOME month row. [overview] is carried so every
     * exit restores the exact page, and [month] is this surface's OWN cursor: shifting it never
     * dispatches `SelectMonth` and never writes the overview's month cursor (the calendar and the
     * home month are independent).
     *
     * [loaded] is the last ACCEPTED month payload (one `P806CalendarSnapshot` folded per local day,
     * including zero-contribution days with explicit per-axis zero rows). A failed, stale or
     * refused read keeps it visible, clearly labelled by its own month and read instant — the
     * surface never turns a failure into a blank or a zero month. [loading] is the single-flight
     * marker of the current request; [failure] is the last request's typed failure. [unwired] marks
     * a graph without the calendar read (no entry renders there). [requestToken] is the HOST's
     * monotonic identity: a newer month mints a new token, and a late payload from an old token, an
     * old generation, an advanced catalog or a different month is dropped whole.
     * [loadedGeneration]/[loadedCatalogVersion] are the provenance of [loaded]; [landedAsOf] is the
     * read instant when the existing source supplies one. [listScroll] is this surface's own
     * one-shot restore slot for the day-detail round trip.
     */
    data class Calendar(
        val overview: OverviewEmpty,
        /** The calendar's independent month cursor (never the overview's `selectedMonth`). */
        val month: YearMonth,
        /** The last accepted month payload; kept, labelled as old context, on a later failure. */
        val loaded: P806CalendarView? = null,
        /** True while one calendar-month read is in flight (a duplicate request is absorbed). */
        val loading: Boolean = false,
        /** The last request's typed failure; [loaded] stays visible beside it. */
        val failure: P806SnapshotFailure? = null,
        /** This graph wires no P806 calendar query: an explicit state, never an empty month. */
        val unwired: Boolean = false,
        /** The host's monotonic request identity of the calendar-month read. */
        val requestToken: Long = 0L,
        /** The provenance of the accepted payload. */
        val loadedGeneration: Generation? = null,
        val loadedCatalogVersion: Long? = null,
        /** The read instant of the last accepted landing (`null` = no usable clock source). */
        val landedAsOf: Instant? = null,
        /** This surface's one-shot restore slot for the day-detail round trip. */
        val listScroll: ListScrollPosition? = null,
    ) : P503AppState

    /**
     * P8-01a i3a (D-308 items 2/6/8; spec sections 2.2/2.3): the account reconciliation queue — the
     * 「账户对账」 surface reached from the account-flow header (entry A).
     *
     * The queue enumerates the account's reconcilable legs from ONE keyset read per page
     * ([com.unifiedledger.application.P801_ACCOUNT_RECONCILIATION_PAGE_SIZE], the frozen
     * `occurred_at DESC, posting_id ASC` order) and shows the per-(currency, status) totals beside
     * them. TWO INDEPENDENT FAILURE FLAGS (D-308 / spec section 2.3, V-9): [rowsLoadFailed] keeps the
     * loaded rows visible with a retry, [summaryLoadFailed] shows the totals' own failure — a failed
     * aggregate never clears the queue and never degrades into a `0.00` total.
     *
     * [checkedExpanded] is the 已核对 partition's disclosure state: collapsed (false) is the
     * default, and the partition never mixes into the unchecked list above it (spec section 2.3).
     * [pageRequestToken] is the single-flight late-write gate of the more-page read (the
     * [AccountFlow.pageRequestToken] precedent); [listScroll] is this surface's own restore slot —
     * written by the detail's open event, consumed once by `ListScrollRestored`.
     */
    data class ReconciliationQueue(
        /**
         * The account flow the entry A action was taken from — the ONLY legal back target of the
         * queue (F13: the type no longer admits an unreachable destination).
         */
        val returnTo: AccountFlow,
        val accountId: AccountId,
        /** The header副行 the host resolved at open time (「名称 · 类型 · 币种」). */
        val accountLine: String,
        val rows: List<com.unifiedledger.application.P801AccountReconciliationQueueRow>,
        val nextCursor: com.unifiedledger.application.P801AccountReconciliationCursor?,
        val totals: List<com.unifiedledger.application.P801AccountReconciliationStatusTotal>,
        /** The page read failed (first page or a more-page); the loaded rows stay visible. */
        val rowsLoadFailed: Boolean = false,
        /** The summary read failed; the rows stay visible and no zero total is shown (V-9). */
        val summaryLoadFailed: Boolean = false,
        val rowsLoading: Boolean = false,
        val pageRequestToken: Long = 0L,
        val checkedExpanded: Boolean = false,
        val listScroll: ListScrollPosition? = null,
    ) : P503AppState {
        /** The unchecked partition (the queue's main list, spec section 2.3). */
        val uncheckedRows: List<com.unifiedledger.application.P801AccountReconciliationQueueRow>
            get() = rows.filter { row -> row.status != com.unifiedledger.application.P408ReconciliationStatus.CHECKED }

        /** The 已核对 partition, collapsed by default (spec section 2.3). */
        val checkedRows: List<com.unifiedledger.application.P801AccountReconciliationQueueRow>
            get() = rows.filter { row -> row.status == com.unifiedledger.application.P408ReconciliationStatus.CHECKED }
    }

    /**
     * P8-01a i3a (D-308 items 2/3/7/10; spec sections 2.2/2.4/2.5/2.6): the candidate/confirm/audit
     * surface of ONE anchor. Entry A anchors on a queue leg ([anchorPostingId]); entry B anchors on
     * an import candidate's evidence ([anchorEvidenceId], spec section 2.2 entry B), which has no leg
     * until the matcher proposes one.
     *
     * [proposals] is the frozen matcher's own result (never a re-implementation); [audit] is the
     * spec section 2.6 read-back of [anchorPostingId] (null in evidence-focused mode, where no leg is
     * chosen yet). [selectedCandidate] is the O-3 human decision: `null` until the user picks one —
     * the confirm action is unavailable while it is null, so an `AMBIGUOUS` result can never be
     * confirmed by accident, and a `PROPOSED_MATCH` still requires the explicit confirm step.
     *
     * [bindTarget] is the account the user declared this evidence belongs to (entry A: the anchor
     * leg's account; entry B: an explicit pick from [bindAccounts]). The bind action is unavailable
     * while it is null, and the irreversibility warning precedes it in the screen (spec section 2.4).
     * [binding]/[confirming] are the single-flight markers: while either is set the surface keeps
     * itself (提交中不得离开) and the corresponding request is absorbed.
     *
     * WHAT THE BIND STEP READS (spec section 2.4). Entry A carries the leg ([anchorLeg]) and the
     * evidence of that account/window that still needs a bind ([bindableEvidence]); [bindEvidenceId]
     * is the row the user picked there (the target stays the leg's account). Entry B carries the
     * anchor evidence row ([anchorEvidence]) so the bind step is decided by that row's projection
     * state — never by whether the proposal read happened to succeed — and the REJECTED code is on
     * the row itself. Browsing never writes: the bind runs only on the explicit action.
     */
    data class ReconciliationDetail(
        /** The surface back returns to — the queue (entry A) or the preserved overview (entry B). */
        val returnTo: ReconciliationBackTarget,
        val anchorPostingId: com.unifiedledger.domain.PostingId?,
        val anchorEvidenceId: String?,
        /** The account whose queue/audit this is; null until an evidence-focused anchor is bound. */
        val accountId: AccountId?,
        val bindTarget: AccountId?,
        val bindAccounts: List<ReconciliationAccountChoice>,
        val proposals: com.unifiedledger.application.P801CandidateProposalResult?,
        val audit: com.unifiedledger.application.P801ReconciledLegAuditResult?,
        val selectedCandidate: ReconciliationSelection? = null,
        val binding: Boolean = false,
        val confirming: Boolean = false,
        val notice: ReconciliationDetailNotice? = null,
        /** Entry A: the queue leg this surface anchors on (re-read on a bind's candidate refresh). */
        val anchorLeg: com.unifiedledger.application.P801AccountReconciliationQueueRow? = null,
        /** Entry A: the evidence of this account/window that still needs an explicit bind. */
        val bindableEvidence: com.unifiedledger.application.P801BindableEvidenceResult? = null,
        /** The evidence row the user chose to bind (entry A: a bindable row; entry B: the anchor). */
        val bindEvidenceId: String? = null,
        /** Entry B: the anchor evidence row (the projection state and rejection code live here). */
        val anchorEvidence: com.unifiedledger.application.P801ReconciliationCandidateEvidence? = null,
    ) : P503AppState

    /**
     * One account the bind step can target (spec section 2.4: the explicit "this import row belongs
     * to this account" decision). The host projects the catalog's reconcilable accounts; the name is
     * the display text, never a key.
     */
    data class ReconciliationAccountChoice(
        val accountId: AccountId,
        val name: String,
    )

    /**
     * P8-01a i3a (spec section 2.5): the queue + totals payload the host re-reads after a
     * `Linked`/`NoChange` confirmation, so the queue the detail returns to already reflects the
     * write instead of showing the pre-confirmation state (the queue and the summary are two
     * independent reads, so both ride the same refresh — a failed one keeps its own failure flag).
     */
    data class ReconciliationQueueRefresh(
        val page: com.unifiedledger.application.P801AccountReconciliationPageResult,
        val summary: com.unifiedledger.application.P801AccountReconciliationSummaryResult,
    )

    /**
     * The O-3 human decision an `AMBIGUOUS` result requires (spec section 2.4): which proposal's
     * which matcher candidate the user picked. Both indices address the payload the host read
     * ([ReconciliationDetail.proposals]); the reducer validates them, so a stale pick can never
     * confirm a candidate that is no longer offered.
     */
    data class ReconciliationSelection(
        val proposalIndex: Int,
        val candidateIndex: Int,
    )

    /**
     * The typed notice of the candidate/confirm/audit surface (spec sections 2.4/2.5). Every variant
     * renders frozen copy from the spec; [Rejected] and [BindRejected] keep the raw infrastructure
     * code token beside the readable label (the `p705NoticeText` precedent), and the two
     * `UnknownResult` variants are the spec section 2.5 「结果未知，重新进入核对」 case — the call
     * threw, so nothing is claimed about what was written and re-entry decides by authoritative
     * re-read (no result-unknown row is ever persisted; D-308 / i3a D2).
     */
    sealed interface ReconciliationDetailNotice {
        /**
         * `Accepted`: the link and its reconciliation rows were written. [queueRefreshed] follows
         * the ACTUAL return target (spec section 2.5 / F10): entry A re-reads the queue page and the
         * totals, entry B only has the audit to refresh, so the success copy never claims a refresh
         * that did not run.
         */
        data class Linked(
            val queueRefreshed: Boolean,
        ) : ReconciliationDetailNotice

        /** `NoChange`: identical replay — success, and nothing was written twice. */
        data object NoChange : ReconciliationDetailNotice

        data class Rejected(
            val code: String,
        ) : ReconciliationDetailNotice

        data class Refused(
            val reason: com.unifiedledger.application.P801ConfirmLinkRefusal,
            /** The REJECTED projection's own code, when the evidence row carried one (F2). */
            val rejectionCode: String? = null,
        ) : ReconciliationDetailNotice

        /** The confirm call threw: the outcome is unknown and no receipt exists. */
        data object UnknownResult : ReconciliationDetailNotice

        /**
         * The ledger runtime was not Ready when the write was attempted: nothing ran and nothing
         * was written (the owner's readiness gate refused BEFORE the use case), so this is a
         * definitive not-written notice — never the unknown-result one.
         */
        data object RuntimeNotReady : ReconciliationDetailNotice

        /** The bind wrote the `READY` projection (a derived write with zero accounting effect). */
        data object Bound : ReconciliationDetailNotice

        /** The bind replay hit `NoChange`; no second projection row exists. */
        data object BindNoChange : ReconciliationDetailNotice

        data class BindRejected(
            val code: String,
        ) : ReconciliationDetailNotice

        data class BindRefused(
            val reason: com.unifiedledger.application.P801BindEvidenceRefusal,
        ) : ReconciliationDetailNotice

        /** The bind call threw: the outcome is unknown. */
        data object BindUnknownResult : ReconciliationDetailNotice
    }

    /**
     * P7-04.C (D-146; spec sections 6.1/6.2): the import candidate detail state. Reached only
     * from an import-review list row (仅导入清单行可达 — P8-00: the review rides the
     * state-internal importSurface route, no IMPORT tab). Carries the overview to return to (so
     * CloseImportCandidateDetail/Back restore the exact overview — list payload, importSurface
     * route, selection set and — written back on close — the same candidate's decision draft,
     * spec section 6.2 表单字段保留), the requested candidate id, the host-resolved typed detail
     * and duplicate-comparison payloads, the pure decision-form draft, the in-flight
     * duplicate-review marker (期间禁重复提交) and the typed notice banner.
     */
    data class ImportCandidateDetail(
        val overview: OverviewEmpty,
        val candidateId: com.unifiedledger.application.ImportCandidateId,
        val detail: com.unifiedledger.application.ImportCandidateDetailResult,
        val duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult,
        val form: ImportDecisionDraft,
        /** True while the host's duplicate-review use case call is in flight (duplicate submits absorbed). */
        val reviewPending: Boolean = false,
        /** D-372 batch 2c: true while the route append is in flight (repeated submits absorbed). */
        val routeSubmitting: Boolean = false,
        /**
         * D-372 batch 2c: the append outcome awaiting confirmation (see [ImportRouteWriteState]).
         * Accepted-but-unconfirmed and call-threw-unknown are distinct states; both block a second
         * append until a targeted re-read proves the route exists or does not exist.
         */
        val routeWriteState: ImportRouteWriteState = ImportRouteWriteState.NONE,
        /** The Accepted revision sequence, kept while [routeWriteState] is unconfirmed. */
        val routeWriteSequence: Int? = null,
        /** D-372 batch 2c: true while the targeted detail re-read after a route append is running. */
        val routeReloadPending: Boolean = false,
        val notice: ImportReviewNotice? = null,
        /**
         * D-372 batch 5: the last remembered-mapping read/write outcome, shown in the detail. Null
         * keeps the pre-batch surface silent; [ImportMappingNotice.READ_FAILED] and
         * [ImportMappingNotice.WRITE_FAILED] are explicit, never a silent success.
         */
        val mappingNotice: ImportMappingNotice? = null,
        /**
         * D-372 batch 5: a real draft-write conflict (another editor/process advanced the stored
         * revision). The local form is kept; automatic saving stops until the user reopens the
         * candidate, so a blind revision retry can never overwrite the external edit.
         */
        val importDraftConflict: Boolean = false,
        /**
         * M-02: the mixed leg amount could not be represented losslessly at the resolved target
         * account precision. The local form is preserved and the whole draft save is refused; this
         * visible message explains why the stored draft did not advance.
         */
        val importDraftSaveError: String? = null,
    ) : P503AppState

    /**
     * P7-04.D (D-146; spec sections 3.2.3/6.1): the 授权快照确认页. Reached from the IMPORT
     * overview (a non-empty selection) or from the candidate detail (携详情决策—— the detail's
     * decision draft is written back into the carried overview on entry, SPEC:283). Pure
     * presentation of the carried overview's checked items, their decision-field summaries and
     * the R-10 per-item submission semantics; the authorization action carries the host-sampled
     * LedgerClock instant and the per-item requestIds into [ImportBatchSubmitting]. Cancel/Back
     * return to the exact preserved overview (保留勾选集与清单).
     */
    data class ImportBatchConfirm(
        val overview: OverviewEmpty,
    ) : P503AppState

    /**
     * P7-04.D (D-146; spec sections 3.2.3/3.3.2/6.1): the per-item dispatch state. Carries the
     * authorization snapshot — [confirmedAt] is the ONE LedgerClock sample of the authorization
     * action (Q09.4; reused by every item through `explicitConfirmedAt`, by the resume
     * continuation and by the unknown-item replay) and [items] the per-item requestIds minted
     * once for this intent (不换 ID). An Unknown item outcome sets [dispatchPaused]; the only
     * exits are the explicit Resume/Abandon affordances (and the automatic leave once every
     * item is terminal — system back is intercepted, 沿既有 Submitting 语义).
     */
    data class ImportBatchSubmitting(
        val overview: OverviewEmpty,
        val confirmedAt: String,
        val items: List<ImportBatchSubmittingItem>,
        /** True once an Unknown outcome paused the loop (派发暂停； Resume clears it, Abandon leaves). */
        val dispatchPaused: Boolean = false,
        /** P7-09 09.0 (spec sections 2.2/3): the single pending inbound-navigation slot; see [OverviewEmpty.pendingExternalNavigation]. */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /** P7-09 09.0 / T4 (P2-2 fix): the visible Busy/待处理 result; see [OverviewEmpty.externalNavigationBusy]. */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
    ) : P503AppState

    /**
     * P7-05.B (D-156; spec sections 3.5/4.4): the independent correction surface. Reached only
     * from the read-only transaction detail (DP-12: 首切片仅详情入口, list rows keep navigating
     * only). [origin] is the host-resolved old-value snapshot and carries the CAS token
     * (`currentVersionId`) the commit must send; [draft] is the pure correction form (the frozen
     * first-slice field set); [preview] is the pure difference preview (a preview is never commit
     * permission, spec section 3.2); [requestId] is minted by the host on the explicit confirm
     * (never by the reducer); [submitting] is the per-operation marker (提交中不重入) and is also
     * the `UnknownCommit` discipline's surface — a lost commit leaves the marker set with no
     * automatic retry, no requestId swap and no accepted leave. The overview is carried so every
     * exit restores the exact tab, month cursor and monthly payload.
     */
    data class TransactionEdit(
        val overview: OverviewEmpty,
        val origin: TransactionEditOrigin,
        val draft: TransactionCorrectionDraft = TransactionCorrectionDraft(),
        val preview: TransactionEditPreview? = null,
        val requestId: RequestId? = null,
        val submitting: Boolean = false,
        val notice: P705Notice? = null,
        /**
         * P7-05 (V-19; D-173): the last manual re-check outcome of a lost commit. Default [NONE]
         * keeps every pre-existing construction site source-compatible; [P705CommitCheckOutcome]
         * documents the frozen meaning (NONE = in flight / not yet checked, ABSENT and UNAVAILABLE
         * stay re-checkable).
         */
        val checkOutcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
    ) : P503AppState

    /**
     * P7-05 (D-228; spec sections 3/4.4 and 8.3): the transfer correction surface. Reached only from
     * the read-only transaction detail (DP-12) when the target's posting shape is a transfer one, so
     * it is the [TransactionEdit] sibling for a transfer-shaped transaction rather than a variant of
     * it: the frozen field set differs (seven fields, two accounts and a fee leg instead of
     * amount/category/funding) and the two faces must never share a draft.
     *
     * [origin] is the host-resolved old-value snapshot and carries the CAS token
     * (`currentVersionId`); [draft] is the pure seven-field form; [requestId] is minted by the host on
     * the explicit confirm (never by the reducer); [submitting] is the per-operation marker (提交中不重入)
     * and the `UnknownCommit` discipline's surface - a lost commit leaves the marker set with no
     * automatic retry, no requestId swap and no accepted leave. The overview is carried so every exit
     * restores the exact tab, month cursor and monthly payload.
     *
     * There is deliberately no `preview` field: [com.unifiedledger.ui.transferCorrectionPreview]
     * renders its seven lines in one pass, name tables included, and the surface calls it at render
     * time. The ordinary surface splits that work instead (the reducer stores raw texts, the
     * presentation injects names), so this is a deliberate fork: one implementation of the seven-field
     * rendering, at the cost of the preview not being assertable at reducer level. Both readings obey
     * the frozen rule that a preview is a display-only read and never commit permission.
     */
    data class TransferEdit(
        val overview: OverviewEmpty,
        val origin: TransferCorrectionOrigin,
        val draft: TransferCorrectionDraft = TransferCorrectionDraft(),
        val requestId: RequestId? = null,
        val submitting: Boolean = false,
        val notice: P705Notice? = null,
        /** P7-05 (V-19; D-173): see [TransactionEdit.checkOutcome]. */
        val checkOutcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
    ) : P503AppState

    /**
     * D-372 batch 4 (recovery §14-15): the route-replacement surface — the ONE page that completes
     * an import-created ordinary asset entry into a self-owned asset transfer, or relinks an
     * explicit refund-fallback income to the original expense the user picks.
     *
     * Reached ONLY from a HOME-entered transaction detail (`returnTo == null`), whose entry gate is
     * `detailSubSurfaceEntriesVisible(returnTo).edit` AND the wired surface AND the preview being
     * available. The frozen `DetailSubSurfaceEntries` triple gains no field, and a secondary
     * read-only detail renders no entry at all.
     *
     * [preview] is the READ-ONLY preview the surface was opened with; `null` after an explicit
     * "re-read preview" that no longer proves eligibility (the surface then says so and disables
     * confirm instead of pretending). [targetOptions] is display data. [target] is the user's
     * choice of the MISSING side only — the fixed side comes from [preview] and is never editable.
     *
     * [requestId] is minted by the HOST on an explicit confirm and is frozen for that one intent:
     * the request body and `createdAt` never change afterwards, a duplicate confirm is absorbed by
     * [submitting], and an Unknown outcome keeps this same request (no swap, no auto-retry, no
     * replay). [receipt] records a determinate landing; [readbackFailed] keeps the surface after a
     * successful commit whose success re-read failed — the confirm stays disabled so a second
     * commit can never be issued.
     *
     * [stale] marks a typed STALE rejection (the observed current version / route revision lost the
     * race): the surface offers an explicit preview re-read and a NEW confirmation; it never reuses
     * the old request.
     */
    data class RouteReplacement(
        val overview: OverviewEmpty,
        /** The ledger transaction being replaced; the read-back landing's id guard. */
        val transactionId: TransactionId,
        /**
         * The host-minted monotonic identity of THIS page instance. Every asynchronous result (page
         * landing, preview re-read, commit result, read-back) carries it, and the reducer refuses
         * anything minted for another token — a late refresh/page from replacement A can never
         * mutate replacement B.
         */
        val surfaceToken: Long,
        /**
         * The ledger generation the preview/targets were read on (null only for a legacy/absent
         * read). Every read, the submit and the success re-read are bound to it.
         */
        val graphGeneration: Generation? = null,
        val preview: ImportRouteReplacementPreview?,
        val targetOptions: RouteReplacementTargetOptions,
        val refundCandidates: RouteReplacementRefundCandidatePage = RouteReplacementRefundCandidatePage(),
        val target: RouteReplacementTargetDraft = RouteReplacementTargetDraft.None,
        val requestId: ImportRequestId? = null,
        /**
         * True from the accepted confirm until a determinate result (or a read-back failure) lands:
         * a second commit is impossible while it is set.
         */
        val submitting: Boolean = false,
        /**
         * True ONLY when the submit's outcome could not be proven (`Absent`/`Unavailable` after a
         * lost commit). This is what the manual re-check is conditioned on — a still-pending submit
         * (`submitting && !submitUnknown`) is NOT checkable, because the command may simply not have
         * finished yet.
         */
        val submitUnknown: Boolean = false,
        val receipt: ImportRouteReplacementReceipt? = null,
        val notice: RouteReplacementNotice? = null,
        val stale: Boolean = false,
        val readbackFailed: Boolean = false,
        val checkOutcome: RouteReplacementCheckOutcome = RouteReplacementCheckOutcome.NONE,
        /**
         * D-372 batch 4 (review): the newest asynchronous READ epoch whose landing this surface has
         * applied. Options/candidate/refresh landings carry a strictly newer epoch and are dropped
         * when older, so an older read that finishes last can never overwrite a newer one and a stale
         * candidate page can never append to a refreshed surface.
         */
        val acceptedReadEpoch: Long = 0L,
    ) : P503AppState

    /**
     * P7-05.C (D-156; spec sections 3.3/4.4): the void confirmation page. Reached only from the
     * read-only transaction detail (DP-12). [reason] is the mandatory typed reason form (DP-11);
     * [requestId] is host-minted on the explicit confirm; [submitting] is the per-operation
     * marker and the `UnknownCommit` discipline's surface. The page presents the impact statement
     * (该交易将从月度与流水中移除、可在回收站恢复).
     */
    data class VoidConfirm(
        val overview: OverviewEmpty,
        val transactionId: TransactionId,
        val reason: VoidReasonDraft = VoidReasonDraft(),
        val requestId: RequestId? = null,
        val submitting: Boolean = false,
        val notice: P705Notice? = null,
        /** P7-05 (V-19; D-173): see [TransactionEdit.checkOutcome]. */
        val checkOutcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
    ) : P503AppState

    /**
     * P7-05.C (D-156; spec sections 3.4/4.4): the recycle-bin list plus its nested restore
     * confirmation. [rows] is the host-resolved authoritative read projection
     * ([com.unifiedledger.application.RecycleBinResult]); [restore] is the nested
     * [RestoreConfirm] sub-state (`null` when the bin is showing its list). The bin is reached
     * from the effective surfaces (its entry affordance) and returns to the preserved overview;
     * the list order is the query's frozen `(void time DESC, transaction_id ASC)` total order,
     * so the reducer never re-sorts.
     */
    data class RecycleBin(
        val overview: OverviewEmpty,
        val rows: com.unifiedledger.application.RecycleBinResult,
        val restore: RestoreConfirm? = null,
    ) : P503AppState

    /**
     * P7-08 08.B-2 (D-221 §8 open item R-221-1; spec section 4.4): the annotation-edit surface for
     * an existing not-yet-voided transaction. Reached only from the read-only transaction detail
     * (the `OpenTransactionEdit` surface parallel). [overview] is carried so every exit restores
     * the exact tab/month/payload. [intent] carries the host-resolved CAS tokens
     * (`expectedAnnotationRevision` — sentinel 0 means no current annotation — and
     * `expectedCurrentVersionId`) plus the pending tags/merchant; it is the single source of the
     * commit payload, so the reducer never re-reads the ledger. [submitting] is the per-operation
     * marker (提交中不重入); [outcome] is the last surfaced four-state result — accepted / no-change
     * / rejected-with-code / conflict — and is never silently swallowed. The page is reachable only
     * when the facade wired the command AND the target is currently effective (spec section 3.2
     * conservative gate); the store re-checks and the voided case surfaces the typed rejection
     * rather than a faked success.
     */
    data class TransactionAnnotationEdit(
        val overview: OverviewEmpty,
        val intent: TransactionAnnotationEditIntent,
        val submitting: Boolean = false,
        val outcome: TransactionAnnotationEditOutcome? = null,
    ) : P503AppState

    /**
     * P7-06 06.B (D-177; spec sections 3/6): the backup-export surface. Reached from the HOME
     * overview entry affordance when the composition root wired the export use case. [overview] is
     * carried so every exit restores the exact tab, month cursor and monthly payload. [password] is
     * the in-memory-only password draft — it is NEVER persisted, logged or carried into any
     * diagnostic, and the reducer clears it when the surface leaves. [running] is the per-operation
     * marker (提交中不重入/不得离开, the P7-05 Submitting discipline); [outcome] is the last landed
     * typed result ([BackupExportResult]).
     *
     * P1-B fix (06.B review): [toString] is OVERRIDDEN to redact the password. The generated
     * data-class `toString()` would print the plaintext, and `unhandled` builds its ISE message
     * from `"$state"`; `Exit` on this state is a deliberate ISE, so without this override the
     * password could reach a platform log through the exception message — contradicting the
     * "never logged" discipline above and spec section 3.5. Only the password's presence is
     * reported (never its value or length).
     */
    data class BackupExport(
        val overview: OverviewEmpty,
        val password: String = "",
        val running: Boolean = false,
        val outcome: BackupExportResult? = null,
    ) : P503AppState {
        override fun toString(): String = "BackupExport(overview=$overview, password=${if (password.isEmpty()) "\"\"" else "<redacted>"}, running=$running, outcome=$outcome)"
    }

    /**
     * P8-05 批 b (D-331 spec sections 4 批 b / D-E8-D-E11; V-7): the readable-export surface.
     * Reached through the drawer's 数据 group 导出账目 row (below 备份与恢复, above 回收站 — D-E8's
     * frozen row position). [overview] is carried so every exit restores the exact
     * tab/month/payload (the TransactionEdit/BackupExport preserved-overview discipline).
     * [running] is the per-operation marker (提交中不重入/不得离开); [exportedRows]/[totalRows]
     * are the D-E9 counting progress pair (exported so far, the exact denominator; 0/0 before the
     * first landing); [cancelRequested] records the user's cooperative cancel request so the
     * affordance goes honest while the page walk drains to its typed Cancelled; [outcome] is the
     * last landed typed result ([ReadableLedgerExportResult]).
     *
     * No secret rides this state — the export has no password — so the generated toString stays
     * safe (counters and the typed outcome only; the D-E7 discipline keeps ids/paths out of the
     * outcome itself).
     */
    data class ReadableExport(
        val overview: OverviewEmpty,
        val running: Boolean = false,
        val exportedRows: Long = 0,
        val totalRows: Int = 0,
        val cancelRequested: Boolean = false,
        val outcome: ReadableLedgerExportResult? = null,
    ) : P503AppState

    /**
     * P7-06 06.D (D-182; spec sections 3/5.1/5.5/6): the restore CONFIRM & SWITCH surface. Reached
     * through the side drawer's 备份与恢复 carrier row — the row opens the backup/export carrier
     * face (P8-00 b2, 2026-11-08 user ruling), whose restore affordance issues
     * [P503UiEvent.OpenBackupRestore] to land here — when the composition root wired the restore
     * use cases; the direct-from-overview route on [OverviewEmpty] is kept for the family shape.
     * The former HOME overview entry affordance was removed in P8-00 b2 (the pure entry migration).
     * [overview] is carried so every exit restores the exact tab/month/payload (the export
     * surface's preserved-overview discipline). The password lives only in this in-memory draft —
     * NEVER persisted, logged or placed in a diagnostic; [toString] redacts it (and the token's
     * content) exactly like [BackupExport].
     *
     * Two phases share one surface: the PREFLIGHT (password in, typed [RestorePreflightResult]
     * out; a [RestorePreflightResult.PreviewReady] fills [preview] and [token]) and the CONFIRM
     * (the opaque token in, typed [BackupRestoreSwitchResult] out). [runningPreflight] and
     * [runningConfirm] are the per-operation markers (提交中不重入/不得离开, the P7-05 submitting
     * discipline); a confirm start clears the preflight banner and vice versa.
     */
    data class BackupRestore(
        val overview: OverviewEmpty,
        val password: String = "",
        val runningPreflight: Boolean = false,
        val preflightOutcome: RestorePreflightResult? = null,
        /** The 7-field preview summary (spec section 5.5); non-null exactly when a token is bound. */
        val preview: RestorePreflightSummary? = null,
        val token: RestorePreflightToken? = null,
        val runningConfirm: Boolean = false,
        val confirmOutcome: BackupRestoreSwitchResult? = null,
    ) : P503AppState {
        override fun toString(): String =
            "BackupRestore(overview=$overview, password=${if (password.isEmpty()) "\"\"" else "<redacted>"}," +
                " runningPreflight=$runningPreflight, preflightOutcome=$preflightOutcome," +
                " preview=${if (preview == null) "null" else "<summary>"}, token=${if (token == null) "null" else "<opaque>"}," +
                " runningConfirm=$runningConfirm, confirmOutcome=$confirmOutcome)"
    }

    /**
     * P7-06 06.D (D-182; spec section 3.8 with the composition-root session-terminal obligation):
     * the fail-closed face after a rollback that ALSO failed ([BackupRestoreSwitchResult.RecoveryRequired]).
     * SESSION-TERMINAL: the runtime owner is Closed or StartupError (the registered P3-2 finding —
     * a `RecoveryRequired` carries no runtime-outcome field, so the composition root must treat it
     * as session-terminal), every business surface is dead by construction, and this face offers no
     * continuation beyond the exit. The typed [cause] is the only content; no path, no secret.
     */
    data class RestoreSessionTerminal(
        val cause: BackupRestoreRecoveryCause,
    ) : P503AppState

    /**
     * P7-07 07.D (D-184; spec sections 3.4/4/5): the explicit budget-configuration surface.
     * Reached only from the analysis tab's budget region (the host resolves the scope's
     * current authority before opening). [overview] is carried so every exit restores the
     * exact tab/month/payload (the TransactionEdit/BackupExport preserved-overview discipline).
     * [submitting] is the per-operation marker (提交中不重入/不得离开, the P7-05 submitting
     * discipline); [outcome] is the last landed typed result. The request id is deliberately
     * NOT carried here: the 07.B claim-first protocol mints it inside the commit boundary
     * (an equivalent replay must return the ORIGINAL receipt), so unlike the correction flow
     * the host does not mint one.
     */
    data class BudgetConfig(
        val overview: OverviewEmpty,
        val scope: BudgetScope,
        val month: kotlinx.datetime.YearMonth,
        val revision: Long,
        val closed: Boolean,
        val limitMinorUnits: Long?,
        val limitText: String = "",
        val submitting: Boolean = false,
        val outcome: com.unifiedledger.application.BudgetCommandResult? = null,
        /**
         * P7-07 fix round (P3): the commit ran but its outcome could not be resolved (an
         * infrastructure escape; see [P503UiEvent.BudgetCommitUnknownLanded]). Distinct from
         * [outcome]: the surface shows the explicit 结果未知 banner and stays re-attemptable
         * (a landed first commit surfaces as the typed revision conflict on the retry).
         */
        val outcomeUnknown: Boolean = false,
    ) : P503AppState

    /**
     * P8-02 i2a (D7-1..D7-7; spec sections 2.1/2.4/2.5): the independent search result surface —
     * the ledger-wide read reached from the HOME search capsule, not an in-place filter of the home
     * list. [overview] is carried so every exit restores the exact tab/month/payload (the
     * preserved-overview discipline) with the position sampled at open time riding its
     * [OverviewEmpty.originListScroll] slot.
     *
     * THE CONDITION GROUP IS THE SHARED CONTRACT. [window], [keyword], [tagIds]/[tagMatch] and
     * [merchantId] assemble into `SearchCondition` (see `toSearchCondition`), so no private filter
     * semantics exist here: the P7-08 tag/merchant condition the analysis page used to own is
     * reached by the SAME fields (V-10). [keywordDraft] is what the text field holds; [keyword] is
     * the value the last submit committed, so editing the field after a result page does not
     * relabel the rows that are on screen.
     *
     * [customStartText]/[customEndText] are the CUSTOM window's drafts; an unresolvable pair
     * disables submit (`searchSubmitEnabled`) instead of producing a typed window failure.
     *
     * [entries] accumulates the landed keyset pages in the port's frozen display order
     * (`statistics_at DESC`, then transaction id DESC), so appending a page never needs a re-sort;
     * [hasMore]/[nextCursor] gate the 加载更多 affordance and carry its continuation; [totalCount]
     * is the "共 N 笔" count the port returns per page (D7-2: recomputed every page, contract
     * unchanged). [pageFailure] is the last landed typed read failure — fail-closed, never an empty
     * page rendered as "没有找到" (V-7 / D-089).
     *
     * [requestToken] is the monotonic request identity of the page read: every SUBMIT and every
     * load-more dispatch advances it, the host presents the value it read back on the landing, and
     * the reducer applies a landing only while that token is still current. A condition change
     * clears the rows and the in-flight marker, so a read issued under the previous condition is
     * dropped whole either way. [readIssued] says whether a read was ever dispatched for the
     * current condition: the two dispatch transitions set it and every page reset clears it,
     * because the retained token cannot say it (the token must keep advancing for the landing
     * gate, so zeroing it would accept superseded landings). The body face uses it to show the
     * guide, not the empty-result claim, after a condition edit lands no read.
     */
    data class Search(
        val overview: OverviewEmpty,
        val window: SearchWindowChoice = SearchWindowChoice.LAST_NINETY_DAYS,
        val keywordDraft: String = "",
        val keyword: String = "",
        val customStartText: String = "",
        val customEndText: String = "",
        val tagIds: Set<TagId> = emptySet(),
        val tagMatch: TagMerchantTagMatchMode = TagMerchantTagMatchMode.Any,
        val merchantId: MerchantId? = null,
        val entries: List<LedgerEntryRow> = emptyList(),
        val hasMore: Boolean = false,
        val nextCursor: TagMerchantFilterCursor? = null,
        val totalCount: Long = 0L,
        val pageFailure: SearchFailureCode? = null,
        val pageLoading: Boolean = false,
        /** R1: a read was dispatched for the current condition; cleared by every page reset. */
        val readIssued: Boolean = false,
        val requestToken: Long = 0L,
        /**
         * P8-06 typed returnTo 批 2: the restore slot of this surface's OWN list position. The
         * reducer's synchronous `SelectTransaction` transition writes the position sampled when the
         * row opened the read-only detail, so the carried [P503AppState.Search] returned by close
         * lands on the same row; the screen consumes the slot once through
         * [P503UiEvent.ListScrollRestored] after it applied the restore.
         */
        val listScroll: ListScrollPosition? = null,
    ) : P503AppState

    /**
     * S4-5a (spec §12.2/§9.6/§9.22; D-S4-5a-1..4): the read-only lending-positions page reached from
     * the ACCOUNTS tab's 借贷 group row.
     *
     * [overview] is carried whole so every exit restores the exact tab/month/payload (the preserved-
     * overview discipline every pushed read-only page follows). The surface owns ONE whole-ledger read
     * (`LendingPositionReadPort.listPositions`, dispatched by the host at the entry — D-S4-5a-2, zero IO
     * in the reducer); [loaded] is the last ACCEPTED listing and `null` means "no successful payload
     * was ever applied".
     *
     * FAIL-CLOSED (the V-7/D-089 discipline): [failure] and [unwired] are separate facts and neither
     * of them is ever presented as a successful empty list — an unreadable graph shows its own face,
     * never a fabricated zero. [unwired] marks a graph that bound no lending-position port at all.
     * [loading] is the single-flight marker; [requestToken] is the HOST's monotonic identity of the
     * read, so a late payload from an earlier open (even of the same ledger) is dropped whole.
     *
     * No `listScroll` slot exists on purpose: the page has exactly one level (D-S4-5a-3 expands a
     * counterparty's history IN PLACE through a disclosure), so no inner navigation ever needs a
     * restore slot.
     *
     * 借入 has NO product source: the product lending chain carries LEND/COLLECT behaviors only
     * (`ConfirmedManualLending`), and the domain catalog's pay/repay codes are not a read projection.
     * The page therefore states 总借入 as the honest dash and never invents a payable position.
     */
    data class LendingPositions(
        val overview: OverviewEmpty,
        /** The last accepted whole-ledger listing; `null` = no successful payload yet. */
        val loaded: List<LendingPositionView>? = null,
        /** True while one read is in flight (a duplicate request is absorbed). */
        val loading: Boolean = false,
        /** The last read failed; the surface states the failure instead of an empty list. */
        val failure: Boolean = false,
        /** This graph bound no lending-position read: its own face, never an empty position list. */
        val unwired: Boolean = false,
        /** The host's monotonic request identity of the read. */
        val requestToken: Long = 0L,
    ) : P503AppState

    /**
     * S4-5b (spec §12.3/§9.6/§9.19/§10.5; D-S4-5b-1..4): the read-only 商家累计 page reached from the
     * ANALYSIS tab's 更多分析 「商家」 row.
     *
     * [overview] is carried whole so every exit restores the exact tab/month/payload (the preserved-
     * overview discipline every pushed read-only page follows). [month] is the page's OWN period
     * cursor: the host resolves it from the overview at open (the `OpenCalendar` shape) and a switch
     * inside the page never writes it back to the overview.
     *
     * The read is N single-merchant reads, one per selectable merchant of [month], because
     * `QueryMerchantMonthlyAccumulation` is a single-merchant/single-month use case. The host runs
     * them inside ONE lease over ONE authority load, and EVERY read compares the expected
     * `TagMerchantAuthority.catalogItemVersion` (never `facade.currentCatalogVersion`, which is a
     * different counter).
     *
     * FAIL-CLOSED (D-S4-5b-2; the V-7/D-089 discipline): [failure] and [unwired] are separate facts
     * and neither is ever presented as a successful empty ranking — the FIRST failing merchant drops
     * the WHOLE page (no partial ranking, no fabricated zero). [loaded] is the last ACCEPTED payload
     * and `null` means "no successful payload was ever applied"; an entry whose per-currency map is
     * empty is a merchant with no activity that month and is never rendered as `0.00`.
     *
     * [loading] is the single-flight marker; [requestToken] is the HOST's monotonic identity of the
     * read, so a late payload from an earlier request (another month included) is dropped whole.
     *
     * No `listScroll` slot exists on purpose: the page has exactly one level (no inner navigation).
     */
    data class MerchantAccumulation(
        val overview: OverviewEmpty,
        /** The page's own period cursor; the host resolves it from the overview at open. */
        val month: YearMonth,
        /** The last accepted payload; `null` = no successful payload was applied yet. */
        val loaded: List<MerchantAccumulationRow>? = null,
        /** True while the page's read is in flight (a duplicate request is absorbed). */
        val loading: Boolean = false,
        /** The first typed read failure; the surface states it instead of a partial ranking. */
        val failure: TagMerchantFilterFailureCode? = null,
        /** This graph bound no merchant accumulation read: its own face, never an empty ranking. */
        val unwired: Boolean = false,
        /** The host's monotonic request identity of the read. */
        val requestToken: Long = 0L,
    ) : P503AppState

    /**
     * S4-5c (spec §10.1 item 6/§12.4/§9.6/§9.19/§9.22; D-S4-5c-1..6): the read-only 标签 / 商家 browse
     * page reached from the HOME's two small gray keys under the search field.
     *
     * [overview] is carried whole so every exit restores the exact tab/month/payload (the
     * preserved-overview discipline every pushed read-only page follows). [kind] selects WHICH catalog
     * namespace the page lists (`TAG` = 标签, `MERCHANT` = 商家): the kind is fixed at open and never
     * switched in place, so the page has exactly one face shape.
     *
     * D-S4-5c-1: the payload is ONE `P503LedgerFacade.tagMerchantSelectionOptions()` read taken by the
     * host inside one lease at the open (and again on an explicit retry) — already filtered to
     * `active && !tombstoned`, so the selectable rule keeps its single home in the facade. [loaded] is
     * the last ACCEPTED option list for [kind]; `null` means "no successful payload was ever applied".
     *
     * FAIL-CLOSED (D-S4-5c-1; the V-7/D-089 discipline): [failure] and [unwired] are separate facts
     * and neither is ever presented as a successful empty list — a failed read is 读取失败 (retryable)
     * and an unwired graph states its own face instead of 「还没有标签」. An EMPTY accepted list is the
     * genuine "this ledger has no such item yet" and renders the empty state.
     *
     * [loading] is the single-flight marker; [requestToken] is the HOST's monotonic identity of the
     * read, so a late payload from an earlier request (a previous open included) is dropped whole.
     *
     * No `listScroll` slot exists on purpose: the page has exactly one level (no inner navigation) and
     * nothing scrolls through the shell chrome.
     */
    data class Browse(
        val overview: OverviewEmpty,
        /** Which catalog namespace the page lists; fixed at open. */
        val kind: CatalogItemKind,
        /** The last accepted option list of [kind]; `null` = no successful payload was applied yet. */
        val loaded: List<CatalogItem>? = null,
        /** True while the page's read is in flight (a duplicate request is absorbed). */
        val loading: Boolean = false,
        /** The read failed (retryable); never presented as an empty list. */
        val failure: Boolean = false,
        /** This graph bound no tag/merchant catalog read: its own face, never an empty list. */
        val unwired: Boolean = false,
        /** The host's monotonic request identity of the read. */
        val requestToken: Long = 0L,
    ) : P503AppState

    /**
     * P5-04.3: carries the flow context so the host can run a read-only commit-status
     * check and the flow can leave via Recovered/RequestIdentityConflict; nullable fields
     * follow the InfrastructureFailure SUBMISSION precedent.
     */
    data class UnknownCommit(
        val draft: TypedEntryDraft? = null,
        val requestId: RequestId? = null,
        val overview: LedgerCurrentState? = null,
        val originTab: P503Tab = P503Tab.HOME,
        val lastCheckOutcome: UnknownCommitCheckOutcome = UnknownCommitCheckOutcome.NONE,
        /** A-02 FIX-PIN-2: see [Editing.pinnedTargets]. */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectedMonth: kotlinx.datetime.YearMonth? = null,
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
        /** A-02 FIX-MONTH-2: see [Editing.selectedMonth]. */
        val monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
        /** P7-09 09.0 (spec sections 2.2/3): the single pending inbound-navigation slot; see [OverviewEmpty.pendingExternalNavigation]. */
        val pendingExternalNavigation: PendingExternalNavigation? = null,
        /** P7-09 09.0 / T4 (P2-2 fix): the visible Busy/待处理 result; see [OverviewEmpty.externalNavigationBusy]. */
        val externalNavigationBusy: ExternalNavigationBusy? = null,
        /** P8-03 i2b (D-312; spec section 2.3): the candidate page carried from the editor. */
        val refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult? = null,
    ) : P503AppState

    data object Recovered : P503AppState
}

/**
 * D-376 batch 3A: the HIG import's three steps, carried INSIDE
 * [P503AppState.OverviewEmpty] (never a new top-level state) so Desktop P8 and every existing
 * overview transition keep working unchanged. ENTRY picks the file, ACCOUNT_LINK resolves the
 * distinct source account keys, PREVIEW reviews the prefilled candidates.
 */
enum class HigImportStage {
    ENTRY,
    ACCOUNT_LINK,
    PREVIEW,
}

/**
 * D-376 batch 3A: the honest completion summary shown after a HIG batch run. Counts are the
 * per-item outcomes the reducer actually received (confirmed / skipped / unknown / rejected /
 * conflict). [importedMonth] is the LATEST `YYYY-MM` among the CONFIRMED rows' source time
 * (Asia/Shanghai), or null when no confirmed row carried a parseable time — a skipped, rejected,
 * conflicted or unknown item never contributes a month. [technicalLines] keeps the opaque
 * request/candidate details inside a collapsible diagnostics block — never the primary user copy.
 *
 * The two additive counts default to `0` so every pre-review construction site keeps compiling.
 */
data class HigImportCompletionSummary(
    val confirmedCount: Int,
    val skippedCount: Int,
    val unknownCount: Int,
    val importedMonth: String?,
    val technicalLines: List<String>,
    /** B4: typed submit-time rejections (zero writes) — never silently dropped. */
    val rejectedCount: Int = 0,
    /** B4: replay check conflicts (zero writes for this attempt) — never silently dropped. */
    val conflictCount: Int = 0,
)

/**
 * S4-5b (spec §12.3; D-S4-5b-2/D-S4-5b-4): ONE merchant's landed month of ordinary net expense —
 * the payload the host lands for [P503AppState.MerchantAccumulation].
 *
 * [netExpenseByCurrency] is the application's OWN exact minor-unit map (`支出为正、退款负向抵减`);
 * the currencies are never merged and never converted (D-120). An EMPTY map is a genuine "this
 * merchant had no matching transaction this month" and never becomes a displayed `0.00`: the page
 * keeps the entry (so 「no merchant at all」 and 「no spending this month」 stay distinguishable) and
 * the projection drops it from the ranking.
 *
 * The display name is resolved by the host from the SAME authority load the read's expected
 * `catalogItemVersion` comes from, so a rename cannot pair a new name with an old read.
 */
data class MerchantAccumulationRow(
    val merchantId: MerchantId,
    val name: String,
    val netExpenseByCurrency: Map<CurrencyUnit, Long>,
)

/**
 * P8-06 batch 3 (D-362 1; spec sections 3.7/3.9/3.10.4): the typed condition one
 * [P503AppState.ReportDrilldown] page is read for.
 *
 * [Period] is the report region's own resolved window (「本期全部明细」); [Category] adds one
 * category subtree predicate (a level-1 「全部明细」 entry or a level-2 row's own entry) — the
 * window is the same, the application's drilldown predicate adds the optional category EXISTS.
 * [Day] is one calendar cell's own half-open window (P8-06 batch 4, D-362 1): the window comes from
 * the day's `P806CalendarDaySnapshot` unchanged, so the UI never recomputes a reporting-zone day
 * boundary. No unreachable value is declared. Every `when` over this type is exhaustive and
 * carries no `else`.
 */
sealed interface ReportDrilldownTarget {
    /** The period window the report slot resolved (the shared, frozen report geometry). */
    val window: P806Window

    /** 「本期全部明细」: the whole period window, no category predicate. */
    data class Period(
        override val window: P806Window,
    ) : ReportDrilldownTarget

    /** One category subtree of that window (a level-1 全部明细 or a level-2 自身明细 entry). */
    data class Category(
        override val window: P806Window,
        val categoryId: CategoryId,
        val categoryName: String,
    ) : ReportDrilldownTarget

    /**
     * One calendar day (P8-06 batch 4, D-362 1): the day's own window, no category predicate.
     * [date] is the displayed day and header label; the predicate is [window] alone.
     */
    data class Day(
        override val window: P806Window,
        val date: LocalDate,
    ) : ReportDrilldownTarget
}

/**
 * P8-06 typed returnTo 批 1 (D-360 Q1/D-361), 批 2 and P8-06 batch 3 (D-362 1): the typed return
 * target of a [P503AppState.TransactionDetail]. The frozen domain is FOUR values:
 * - `null` = the HOME entry — the return target is the detail's own [P503AppState.TransactionDetail.overview]
 *   (today's behavior, byte-identical);
 * - [AccountsFlow] = the account-flow entry — the return target is the carried
 *   [P503AppState.AccountFlow] (its loaded rows, totalCount and sampled [P503AppState.AccountFlow.listScroll]
 *   travel inside the carried instance; no separate scroll field exists, D-360 Q1);
 * - [Search] = the search-result entry — the return target is the carried
 *   [P503AppState.Search] (its loaded pages, totalCount/cursor and sampled
 *   [P503AppState.Search.listScroll] travel inside the carried instance; no separate scroll field);
 * - [ReportDrilldown] = the report drilldown entry — the return target is the carried
 *   [P503AppState.ReportDrilldown] (its loaded rows, count, cursor and sampled
 *   [P503AppState.ReportDrilldown.listScroll] travel inside the carried instance).
 *
 * There is deliberately NO `Overview(...)` variant: HOME has exactly one encoding, `null`.
 */
sealed interface TransactionDetailReturnTo {
    /** Return to this exact account-flow surface, carried whole. */
    data class AccountsFlow(
        val carriedFlow: P503AppState.AccountFlow,
    ) : TransactionDetailReturnTo

    /** Return to this exact search-result surface, carried whole. */
    data class Search(
        val carriedSearch: P503AppState.Search,
    ) : TransactionDetailReturnTo

    /** Return to this exact report-drilldown surface, carried whole. */
    data class ReportDrilldown(
        val carriedDrilldown: P503AppState.ReportDrilldown,
    ) : TransactionDetailReturnTo
}

/**
 * P8-06 typed returnTo 批 1 (D-361) and 批 2: the overview IDENTITY MAP. It answers one question
 * only — which `OverviewEmpty` does a carried landing belong to, given a detail: `null` (HOME
 * entry) → the detail's own overview; [TransactionDetailReturnTo.AccountsFlow] → the carried
 * flow's overview; [TransactionDetailReturnTo.Search] → the carried search's overview;
 * [TransactionDetailReturnTo.ReportDrilldown] → the carried drilldown's overview. Its real
 * consumer is the carrier construction point
 * ([P503AppState.carriedReportCarrier]'s TransactionDetail branch), where the design invariant
 * "TransactionDetail.overview is always the current value of the overview the close will return"
 * makes the answer identical on every branch; the write-back sites' PAIRED shape is
 * [P503AppState.TransactionDetail.withResolvedOverview], which embeds this same mapping. Close/Back
 * do NOT call this — closing returns the carried target SURFACE whole (the
 * [ReconciliationBackTarget.surface] precedent), which this overview-level mapping cannot express.
 */
internal fun resolveTransactionDetailReturnTo(
    returnTo: TransactionDetailReturnTo?,
    detail: P503AppState.TransactionDetail,
): P503AppState.OverviewEmpty =
    when (returnTo) {
        null -> detail.overview
        is TransactionDetailReturnTo.AccountsFlow -> returnTo.carriedFlow.overview
        is TransactionDetailReturnTo.Search -> returnTo.carriedSearch.overview
        is TransactionDetailReturnTo.ReportDrilldown -> returnTo.carriedDrilldown.overview
    }

/**
 * P8-06 typed returnTo 批 1 (D-361) and 批 2: the write-back sites' PAIRED shape of the overview
 * identity map ([resolveTransactionDetailReturnTo], embedded). It puts [overview] into EVERY place
 * the detail's return path can observe it — the detail's own field (the HOME return target, and the
 * source the failure branch preserves), the carried target surface's overview
 * ([TransactionDetailReturnTo.AccountsFlow], [TransactionDetailReturnTo.Search] or
 * [TransactionDetailReturnTo.ReportDrilldown]), and, for a drilldown reached from the monthly
 * calendar, the nested `returnToCalendar.overview` inside that carried drilldown — as the SAME
 * instance, so the surface the close returns never holds a payload another site forgot to write.
 * The carried surfaces' own fields (loaded rows/pages, counts, cursors, listScroll, and the
 * calendar's month/payload/read scroll) are untouched by the copy.
 */
internal fun P503AppState.TransactionDetail.withResolvedOverview(overview: P503AppState.OverviewEmpty): P503AppState.TransactionDetail =
    when (val target = returnTo) {
        is TransactionDetailReturnTo.AccountsFlow ->
            copy(overview = overview, returnTo = target.copy(carriedFlow = target.carriedFlow.copy(overview = overview)))
        is TransactionDetailReturnTo.Search ->
            copy(overview = overview, returnTo = target.copy(carriedSearch = target.carriedSearch.copy(overview = overview)))
        is TransactionDetailReturnTo.ReportDrilldown ->
            copy(
                overview = overview,
                returnTo =
                    target.copy(
                        carriedDrilldown =
                            target.carriedDrilldown.copy(
                                overview = overview,
                                // P8-06 batch 4 (D-362 1): a day detail opened from the calendar
                                // carries the calendar whole; its overview is the same return
                                // target, so a two-close return never sees a stale month payload.
                                // The calendar's own month/payload/scroll stay untouched.
                                returnToCalendar = target.carriedDrilldown.returnToCalendar?.copy(overview = overview),
                            ),
                    ),
            )
        null -> copy(overview = overview)
    }

/**
 * P8-01a i3a F13: the two legal back targets of [P503AppState.ReconciliationDetail] — the queue it
 * was opened from (entry A) or the preserved overview (entry B). The previous `P503AppState` field
 * admitted every surface the reducer can be in, which is unreachable by construction; this sealed
 * target makes an illegal return destination unrepresentable and keeps the copy decisions (which
 * surface was actually refreshed) a property of the target, not of a cast.
 */
sealed interface ReconciliationBackTarget {
    data class Queue(
        val state: P503AppState.ReconciliationQueue,
    ) : ReconciliationBackTarget

    data class Overview(
        val state: P503AppState.OverviewEmpty,
    ) : ReconciliationBackTarget

    /** The carried state, for the ONE reducer transition that returns to it. */
    fun surface(): P503AppState =
        when (this) {
            is Queue -> state
            is Overview -> state
        }
}

/**
 * P8-00 b3 (V-5 返回保滚动位): one screen list's scroll position, sampled synchronously by the
 * screen at the moment the user leaves for a secondary surface and carried by the reducer state
 * (the import-surface state-internal pattern). [firstVisibleItemIndex] +
 * [firstVisibleItemScrollOffset] are the [androidx.compose.foundation.lazy.LazyListState] pair
 * exactly; a plain `verticalScroll` screen maps its [androidx.compose.foundation.ScrollState]
 * value onto (index = 0, offset = value) and restores with `scrollTo(offset)`. Pure value: no
 * state object, no coroutine — testable at reducer level without a Compose runtime.
 */
data class ListScrollPosition(
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
)

/**
 * P5-04.1 overview tabs. Tab selection is part of the shared reducer state, so an
 * authoritative refresh can always return the overview to the home tab.
 *
 * P8-00 shell (D-301; spec section 1.1): the D-146 four-tab contract collapses back to three
 * tabs (HOME/ACCOUNTS/ANALYSIS) and [IMPORT] leaves the bottom-bar enum. The import surface
 * remains reachable as a state-internal overview route: [OverviewEmpty.importSurface] renders
 * the existing import projection instead of the tab content, entered by
 * [P503UiEvent.OpenImportSurface] (the drawer's 导入账单 entry and the launcher shortcut's
 * `OpenImportTab` leg) and left by [P503UiEvent.SelectTab] (a bottom-bar tap returns to the
 * chosen tab) — the import projection, its events and its semantics are unchanged (V-2).
 */
enum class P503Tab {
    HOME,
    ACCOUNTS,
    ANALYSIS,
}

/**
 * D-S2-3 (spec §10.7; D-374 section 3.6): the two HIG shell push-in pages that live inside the
 * overview state instead of a new state class. `外观与显示` and `版本与许可` are presentation carriers —
 * they own no command, no read and no amount — so [OverviewEmpty.shellPage] is the whole state
 * addition: one nullable field whose `null` default leaves every existing constructor and copy site
 * compiling and every P8 render unchanged. The enum is declared here beside [P503Tab] because that is
 * where the overview's presentation carriers live.
 */
enum class P503ShellPage {
    /** 外观与显示（§10.7）. */
    SETTINGS,

    /** 版本与许可（§10.7）. */
    ABOUT,
}

enum class InfrastructureFailureContext {
    READ,
    SUBMISSION,
}

/** READ failure sub-kind; [INCONSISTENT] is catalog/rows mismatch, [UNAVAILABLE] is a read failure. */
enum class ReadFailureKind {
    UNAVAILABLE,
    INCONSISTENT,
}

/**
 * P5-04.3 unknown-commit check outcome: NONE means a check is in flight; ABSENT and
 * UNAVAILABLE stay actionable with a manual re-check and never claim success or failure.
 */
enum class UnknownCommitCheckOutcome {
    NONE,
    ABSENT,
    UNAVAILABLE,
}

/**
 * P7-05 (V-19; D-173): the outcome of a manual re-check of a lost correction/void/restore commit.
 * Mirrors [UnknownCommitCheckOutcome]: [NONE] means no check has resolved yet (a check may be in
 * flight, and the surface is re-checkable); [ABSENT] and [UNAVAILABLE] mean the read-only resolve
 * found no row / could not read, so the surface keeps its submitting marker, stays unknown and
 * remains re-checkable. A determinate hit never stores a marker: it lands as the existing result
 * event and leaves the surface (D-173's gap is the missing in-session re-check affordance, not a
 * second result family).
 */
enum class P705CommitCheckOutcome {
    NONE,
    ABSENT,
    UNAVAILABLE,
}

// ---------------------------------------------------------------------------------------------
// D-372 batch 4 (recovery §14-15): route-replacement support types. Pure values only — the reducer
// stays IO-free and randomness-free, so the request id, the preview and the candidate pages all
// arrive from the host.
// ---------------------------------------------------------------------------------------------

/**
 * D-372 batch 4: the transfer target options the route-replacement surface may offer. [Loaded] is
 * the current projection of the owned/real/active ASSET accounts (the manual transfer entry's own
 * projection), read in the same operation lease as the preview. The surface filters it down to the
 * SAME currency and excludes the fixed (observed) account; an empty [Loaded] list honestly means
 * "no eligible other account right now", while [Unavailable] means the read did not happen or could
 * not be trusted and MUST NOT be presented as an empty list.
 */
sealed interface RouteReplacementTargetOptions {
    data class Loaded(
        val accounts: List<PaymentAccountOption>,
    ) : RouteReplacementTargetOptions

    /**
     * The transfer surface has opened and the account projection is being read: the picker is
     * LOADING, not failed. A failed read is [Unavailable]; an empty [Loaded] list is a successful
     * answer with no eligible account. The initial HOME detail never reads this projection.
     */
    data object NotLoaded : RouteReplacementTargetOptions

    /** The read ran and could not produce a trustworthy projection; the surface says so. */
    data object Unavailable : RouteReplacementTargetOptions
}

/**
 * D-372 batch 4: the user's choice of the MISSING side of the replacement. The fixed side always
 * comes from the preview and is never a field here, so no draft can contradict the observed leg.
 * No ids are minted by a draft; the request is built by the host at explicit confirm time.
 */
sealed interface RouteReplacementTargetDraft {
    data object None : RouteReplacementTargetDraft

    /** The transfer shape's other endpoint (the observed leg is fixed by the preview). */
    data class Transfer(
        val destinationAccountId: AccountId,
    ) : RouteReplacementTargetDraft

    /** The linked-refund shape's original expense (the arrival leg is fixed by the preview). */
    data class LinkedRefund(
        val originalTransactionId: TransactionId,
    ) : RouteReplacementTargetDraft
}

/**
 * D-372 batch 4: the accumulated bounded page of the manual-refund candidate read behind a linked
 * refund. The read is the existing offset-paged, MIXED-currency projection (page size 50, one-row
 * lookahead for `hasMore`), so:
 * - [rows] are the RAW read rows; the same-currency / remaining-capacity filter is a display rule
 *   ([routeReplacementRefundCandidates]) applied at render time against the fixed arrival leg, never
 *   a second SQL read and never an unbounded read;
 * - [pageOffset] is the RAW rows already consumed (= the next read's `pageOffset`), NOT the number
 *   of displayed rows: a filtered page can display zero rows while still making progress;
 * - [hasMore] is the read's own lookahead answer, so "加载更多" stays available until it is false;
 * - [unavailable] keeps the already-loaded [rows] visible beside a retryable failure and is NEVER
 *   rendered as an empty page.
 */
data class RouteReplacementRefundCandidatePage(
    val rows: List<ManualRefundCandidate> = emptyList(),
    val pageOffset: Int = 0,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val unavailable: Boolean = false,
)

/**
 * D-372 batch 4: the route-replacement surface's stable notice. Every variant carries a UI-safe
 * literal or an opaque id — never SQL text, an exception message, an account/merchant name or any
 * personal data.
 */
sealed interface RouteReplacementNotice {
    /** A typed rejection with zero writes; `code` is the diagnostic code, `detailCode` an optional
     * shared-owner code (both are frozen, UI-safe literals). */
    data class Rejected(
        val code: String,
        val detailCode: String?,
    ) : RouteReplacementNotice

    /** A typed STALE rejection: the observed snapshot lost the race. Re-read the preview, then
     * explicitly confirm again; the old request is never reused. */
    data class Stale(
        val code: String,
    ) : RouteReplacementNotice

    /** The request id was consumed by a DIFFERENT frozen request: a stable, terminal conflict. */
    data class RequestIdentityConflict(
        val requestId: ImportRequestId,
    ) : RouteReplacementNotice

    /** The commit landed but the success re-read failed: the surface keeps the request and the
     * receipt, disables a second commit, and shows this read-only check state. */
    data object ReadbackFailed : RouteReplacementNotice

    /** The explicit preview re-read no longer proves an approved replacement is offered. */
    data object PreviewUnavailable : RouteReplacementNotice

    /**
     * The ledger generation captured at the explicit confirm was no longer the active one: nothing
     * was submitted (no request was ever sent), the stale preview must be re-read and re-confirmed.
     */
    data object GraphChanged : RouteReplacementNotice

    /**
     * A typed, PROVEN no-write outcome: the runtime refused the lease before the command ran, so
     * nothing was sent and the outcome is NOT unknown. The surface exits its submitting marker,
     * releases the frozen request and permits a new explicit confirmation.
     */
    data object NotSent : RouteReplacementNotice
}

/**
 * D-372 batch 4: the outcome of a manual lost-commit re-check. Mirrors [P705CommitCheckOutcome]
 * (NONE = not resolved yet / a check may be in flight; ABSENT and UNAVAILABLE stay unknown and
 * re-checkable) but is its OWN enumeration, so the route-replacement surface never borrows the
 * P7-05 result family and its single-flight marker stays independent.
 */
enum class RouteReplacementCheckOutcome {
    NONE,
    ABSENT,
    UNAVAILABLE,
}

/**
 * P7-02.A E-2: retained intent for "record again". The host holds this in memory across
 * Submitting/UnknownCommit/Recovered; it is injected into [P503AppState.OverviewEmpty] through
 * [P503UiEvent.RefreshResult.retainedIntent] after a determinate success and is never persisted
 * across Exit or sessions.
 */
data class RetainedEntryIntent(
    val type: EntryType,
    val amountText: String,
    val paymentAccountId: AccountId?,
    val categoryId: CategoryId?,
    val note: String,
    val occurredAt: Instant?,
    val originTab: P503Tab,
)

/**
 * P702SPEC-03: the minimal counterparty directory form (create; rename one existing object).
 * No delete and no directory management screen — this only completes the L-1 invocation path
 * from the LEND/COLLECT editors.
 */
sealed interface CounterpartyDialog {
    data class Create(
        val nameText: String = "",
    ) : CounterpartyDialog

    data class Rename(
        val counterpartyId: CounterpartyId,
        val currentName: String,
        val nameText: String,
    ) : CounterpartyDialog
}

/**
 * P7-02.D E-3: the exact expression evaluation result shown by the calculator. A valid preview
 * carries the exact minor units and the display text at the currency precision; an invalid one
 * carries the typed rejection code of the section 5.3 table.
 */
sealed interface ExpressionPreview {
    data class Valid(
        val minorUnits: Long,
        val displayText: String,
    ) : ExpressionPreview

    data class Invalid(
        val code: EntryExpressionCode,
    ) : ExpressionPreview
}

/**
 * P1-2 fix round, review P3: THE single source of truth for the surfaces on which a budget
 * month landing ([P503UiEvent.BudgetMonthLanded], [P503UiEvent.MonthlyActivityResult]'s
 * carried-overview application) may be APPLIED — the live overview plus the five surfaces
 * that hold a preserved [OverviewEmpty] and render no competing monthly region of their own.
 *
 * HONEST SUBSET (not "every surface that carries an OverviewEmpty"):
 * [ImportCandidateDetail], [ImportBatchConfirm], [ImportBatchSubmitting], [TransactionEdit],
 * [TransferEdit], [VoidConfirm], [TransactionAnnotationEdit] and [Search] also carry
 * one, but a landing there is ABSORBED —
 * their own event families own those surfaces, and the budget region never renders on
 * them. REGISTERED NARROW RACE: a budget landing dispatched while the user has navigated
 * INTO one of those eight surfaces is silently dropped (the coordinator's guard already
 * stamped the request); the next budget trigger (effective-month change, SelectMonth,
 * config commit, a later P7-05/import arm) re-requests, and the region never renders there,
 * so no wrong amount is ever shown — only a possibly-stale payload on RETURN, which the
 * existing staleness semantics of the preserved-overview surfaces already accept.
 */
internal fun P503AppState.carriedBudgetMonthOverview(): P503AppState.OverviewEmpty? =
    when (this) {
        is P503AppState.OverviewEmpty -> this
        is P503AppState.BudgetConfig -> overview
        is P503AppState.TransactionDetail -> overview
        // D-372 batch 4: the route-replacement surface returns to the same preserved overview.
        is P503AppState.RouteReplacement -> overview
        is P503AppState.RecycleBin -> overview
        is P503AppState.BackupExport -> overview
        is P503AppState.BackupRestore -> overview
        // P8-05 批 b: the readable-export face carries the preserved overview like the backup
        // export face, so a concurrent budget landing is APPLIED to it (the P1-2 fix-round
        // discipline: carried-overview surfaces apply, never absorb).
        is P503AppState.ReadableExport -> overview
        else -> null
    }

/**
 * P8-06 batch b (D-343 section 3.7): ONE carrier of the analysis report slot.
 *
 * [overview] is the preserved overview this state holds; [rebuild] puts a transformed copy of it
 * back into THIS exact state (so the reducer's landing can write without a second table). The host
 * reads the same accessor for its last-ready memory and for the coordinator, so a landing that
 * arrives on a read-only detour updates them exactly as it updates the payload.
 */
internal class ReportCarrier(
    val overview: P503AppState.OverviewEmpty,
    val rebuild: (P503AppState.OverviewEmpty) -> P503AppState,
)

/**
 * P8-06 batch b: the ONE table that answers "which state carries a report slot, and how is a
 * transformed copy put back". It is deliberately a single mapping with both halves — the accessor
 * for the host's memory/coordinator and the rebuild for the reducer's landing — so no second long
 * state table can drift from it. Every surface holding an [P503AppState.OverviewEmpty] is a carrier:
 * the report landing is a background read, so wherever the user is when it arrives, the carried slot
 * must converge instead of keeping a stale in-flight marker.
 */
internal fun P503AppState.carriedReportCarrier(): ReportCarrier? =
    when (this) {
        is P503AppState.OverviewEmpty -> ReportCarrier(this) { overview -> overview }
        is P503AppState.TransactionDetail -> {
            val carrier = this
            // P8-06 typed returnTo 批 1 (D-361 site 3, Lead round-2 ruling): the carrier's
            // reported overview IS the resolver's answer at the construction point — the design
            // invariant "TransactionDetail.overview is always the current value of the overview
            // the close will return" makes the two identical on both branches (null → the field;
            // AccountsFlow → the carried flow's overview, the same instance by the invariant).
            // The landing writes the detail's own overview, the carried surface's overview AND a
            // carried calendar's nested overview through the ONE paired write-back, so the surfaces
            // the close (or the two closes for a calendar day) return are never stale slots. The
            // write-back's paired shape is [withResolvedOverview], which embeds this same identity map.
            ReportCarrier(resolveTransactionDetailReturnTo(carrier.returnTo, carrier)) { overview -> carrier.withResolvedOverview(overview) }
        }
        is P503AppState.AccountFlow -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        // P8-06 batch 3 (D-362 1; the taskbook's frozen §2.4 shape): the report drilldown carries
        // the analysis page's overview, so a report landing arriving while the drilldown is open
        // converges the slot the close returns instead of leaving it loading.
        is P503AppState.ReportDrilldown -> {
            val carrier = this
            // P8-06 batch 4 (D-362 1): a day detail carries its calendar in `returnToCalendar`, so
            // the landing writes BOTH carried overviews — the close returns a calendar whose
            // overview is the same instance the overview-level landing just updated.
            ReportCarrier(carrier.overview) { overview ->
                carrier.copy(overview = overview, returnToCalendar = carrier.returnToCalendar?.copy(overview = overview))
            }
        }
        // P8-06 batch 4 (D-362 1): the calendar carries the HOME overview, so a report landing that
        // arrives while the calendar (or a day detail opened from it) is visible converges the
        // overview every close returns instead of leaving its slot stale or loading.
        is P503AppState.Calendar -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.ReconciliationQueue -> {
            val carrier = this
            ReportCarrier(carrier.returnTo.overview) { overview -> carrier.copy(returnTo = carrier.returnTo.copy(overview = overview)) }
        }
        is P503AppState.ReconciliationDetail ->
            when (val target = returnTo) {
                is ReconciliationBackTarget.Overview -> {
                    val carrier = this
                    ReportCarrier(target.state) { overview -> carrier.copy(returnTo = ReconciliationBackTarget.Overview(overview)) }
                }
                is ReconciliationBackTarget.Queue -> {
                    val carrier = this
                    ReportCarrier(target.state.returnTo.overview) { overview ->
                        carrier.copy(returnTo = ReconciliationBackTarget.Queue(target.state.copy(returnTo = target.state.returnTo.copy(overview = overview))))
                    }
                }
            }
        is P503AppState.ImportCandidateDetail -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.ImportBatchConfirm -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.ImportBatchSubmitting -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.TransactionEdit -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.TransferEdit -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        // D-372 batch 4: the route-replacement surface carries the HOME overview, so a background
        // report/budget landing converges the slot its close returns instead of leaving it loading.
        is P503AppState.RouteReplacement -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.VoidConfirm -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.RecycleBin -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.TransactionAnnotationEdit -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.BackupExport -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.ReadableExport -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.BackupRestore -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.BudgetConfig -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        is P503AppState.Search -> {
            val carrier = this
            ReportCarrier(carrier.overview) { overview -> carrier.copy(overview = overview) }
        }
        else -> null
    }

/**
 * The expense draft's former name, kept as a source-compatible alias so pre-P7-02 constructor
 * call sites (tests, legacy reducers) keep compiling; [ExpenseDraft] is the sealed
 * [TypedEntryDraft] EXPENSE subclass and is value-compatible with the old shape.
 */
typealias ManualExpenseDraft = ExpenseDraft
