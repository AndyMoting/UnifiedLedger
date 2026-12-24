package com.unifiedledger.ui

import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.EntryType
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualEntryCommitResolution
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualExpenseCommitResolution
import com.unifiedledger.application.ManualExpenseSubmissionResult
import com.unifiedledger.application.ManualIncomeCommitResolution
import com.unifiedledger.application.ManualIncomeSubmissionResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TagMerchantCommandResult
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

/** The default reason a catalog command cannot start because no catalog version is available. */
internal const val DEFAULT_CATALOG_UNAVAILABLE_MESSAGE: String = "账户目录尚未就绪，请稍后重试"

/**
 * P5-03 UI events (spec section 7.1). User-initiated events plus the seven async result
 * events. The UI host executes all asynchronous work and dispatches result events; the
 * reducer only consumes events and never performs IO or holds a fallible handle.
 */
sealed interface P503UiEvent {
    // ---- user-initiated events ----
    data object Exit : P503UiEvent

    /**
     * Opens a fresh expense editor from the overview. The bare object is the pre-P1-4 form (no
     * prefill); calling it with optional parameters produces [StartNewExpensePrefill], which the
     * host uses to prefill the current clock instant and the first sorted available payment
     * account. Keeping the object lets every existing `P503UiEvent.StartNewExpense` test site
     * compile and keep its original null-prefill behavior.
     */
    data object StartNewExpense : P503UiEvent {
        operator fun invoke(
            initialOccurredAt: Instant? = null,
            initialAccountId: AccountId? = null,
        ): P503UiEvent =
            if (initialOccurredAt == null && initialAccountId == null) {
                StartNewExpense
            } else {
                StartNewExpensePrefill(
                    initialOccurredAt = initialOccurredAt,
                    initialAccountId = initialAccountId,
                )
            }
    }

    /** P1-4: a new-expense start carrying the host-sampled clock instant and default account. */
    data class StartNewExpensePrefill(
        val initialOccurredAt: Instant? = null,
        val initialAccountId: AccountId? = null,
    ) : P503UiEvent

    /**
     * Switches the overview tab; valid only while the overview is on screen. P7-01.D: when the
     * host switches to ACCOUNTS it also passes the authoritative [catalogSnapshot] it read from
     * the facade, so the management surface never renders bare ids.
     */
    data class SelectTab(
        val tab: P503Tab,
        val catalogSnapshot: CatalogSnapshotView? = null,
    ) : P503UiEvent

    data class UpdateAmount(
        val text: String,
    ) : P503UiEvent

    data class UpdatePaymentAccount(
        val accountId: AccountId,
    ) : P503UiEvent

    data class UpdateCategory(
        val categoryId: CategoryId,
    ) : P503UiEvent

    data class UpdateOccurredAt(
        val instant: Instant,
    ) : P503UiEvent

    // ---- P7-02.A typed-entry events (S-2/S-4) ----

    /**
     * Switches the editor's entry type. Valid only in Editing; the new draft is derived by the
     * frozen [com.unifiedledger.application.EntryFieldRetention] matrix, and a target type the
     * current batch does not implement (LEND/COLLECT pre-C) leaves the state untouched. Absorbed
     * in every other state, never an ISE (§6.2a).
     */
    data class SelectEntryType(
        val type: EntryType,
    ) : P503UiEvent

    /** P7-02.A S-4: writes the optional note draft field. */
    data class UpdateNote(
        val text: String,
    ) : P503UiEvent

    /**
     * P7-08 08.B-2 (spec section 4.1): replaces the draft's optional tag selection. The whole set
     * is written (multi-select, 0..[com.unifiedledger.domain.MAX_ANNOTATION_TAGS]); the association
     * lives on the transaction root and is kind-independent, so it applies to all five draft types.
     * Never a required field: an empty set is the "no tags" state. Payload-validated only at commit.
     */
    data class UpdateTagSelection(
        val tagIds: Set<TagId>,
    ) : P503UiEvent

    /**
     * P7-08 08.B-2 (spec section 4.1): sets the draft's optional merchant (0..1). A null clears the
     * selection. Kind-independent; never a required field.
     */
    data class UpdateMerchant(
        val merchantId: MerchantId?,
    ) : P503UiEvent

    /** P7-02.A income receiving-account field update. */
    data class UpdateReceivingAccount(
        val accountId: AccountId,
    ) : P503UiEvent

    /** P7-02.A income category field update. */
    data class UpdateIncomeCategory(
        val categoryId: CategoryId,
    ) : P503UiEvent

    // ---- P7-02.B transfer events ----

    /** Transfer source (drawer) account update. */
    data class UpdateTransferSourceAccount(
        val accountId: AccountId,
    ) : P503UiEvent

    /** Transfer destination (recipient) account update. */
    data class UpdateTransferDestinationAccount(
        val accountId: AccountId,
    ) : P503UiEvent

    /** Transfer destination-credit amount text update (the transfer main amount field). */
    data class UpdateTransferDestinationCredit(
        val text: String,
    ) : P503UiEvent

    /** Transfer fee text update. */
    data class UpdateTransferFee(
        val text: String,
    ) : P503UiEvent

    /** Transfer fee-category update (only meaningful when fee > 0). */
    data class UpdateTransferFeeCategory(
        val categoryId: CategoryId,
    ) : P503UiEvent

    // ---- P7-02.C lending events ----

    /** Lend counterparty selection (type-specific: cleared on a switch away). */
    data class UpdateLendCounterparty(
        val counterpartyId: CounterpartyId,
    ) : P503UiEvent

    /** Lend funding account (belongs to the shared asset-account class). */
    data class UpdateLendFundingAccount(
        val accountId: AccountId,
    ) : P503UiEvent

    /** Lend principal amount text. */
    data class UpdateLendAmount(
        val text: String,
    ) : P503UiEvent

    /** Collect counterparty selection (type-specific). */
    data class UpdateCollectCounterparty(
        val counterpartyId: CounterpartyId,
    ) : P503UiEvent

    /** Collect destination account. */
    data class UpdateCollectDestinationAccount(
        val accountId: AccountId,
    ) : P503UiEvent

    /** Collect total-received amount text (the collect main amount field). */
    data class UpdateCollectTotal(
        val text: String,
    ) : P503UiEvent

    /** Collect principal component text. */
    data class UpdateCollectPrincipal(
        val text: String,
    ) : P503UiEvent

    /** Collect interest component text. */
    data class UpdateCollectInterest(
        val text: String,
    ) : P503UiEvent

    /** Collect exact active leaf INCOME interest category. */
    data class UpdateCollectInterestCategory(
        val categoryId: CategoryId,
    ) : P503UiEvent

    // ---- P8-03 i2b refund-receipt events (D-312; spec sections 2.2/2.3) ----

    /**
     * Picks the original expense transaction of a refund draft. Only a
     * [com.unifiedledger.application.RefundReceiptDraft] reacts (it writes
     * `originalTransactionId`); every other draft and every other state absorbs it, so a
     * late/stale dispatch can never reach `unhandled`.
     */
    data class SelectRefundOriginal(
        val transactionId: TransactionId,
    ) : P503UiEvent

    /**
     * Lands the bounded refundable-original candidate read for the open refund editor. The payload
     * is the port's typed result, so a read failure arrives as
     * [com.unifiedledger.application.ManualRefundCandidatesResult.Unavailable] — never as an empty
     * list (V-13).
     */
    data class RefundCandidatesLoaded(
        val result: com.unifiedledger.application.ManualRefundCandidatesResult,
    ) : P503UiEvent

    /**
     * Retries the candidate read after a typed failure: the reducer clears the payload back to the
     * loading window and advances the attempt counter the host effect keys on (the editor branch
     * bumps it; a re-entry screen returns to the editor with a fresh attempt key).
     */
    data object RetryRefundCandidates : P503UiEvent

    /**
     * P7-02.A E-2: "record again" from the post-success overview. Only meaningful on the
     * overview with a retained intent; absorbed everywhere else (§6.2a). P7-02.D: [revalidation]
     * is the authoritative catalog view the host snapshots at re-record time, so invalid
     * objects are not carried over; a `null` payload (legacy call sites) keeps the frozen
     * pre-D carry-over behavior.
     *
     * D-S4-1-3 (spec §12.1): [intent] is the SAME retained intent the host already holds for the
     * overview affordance, handed in by the HIG result face's 「再记一笔」 key. `null` (every
     * pre-existing call site) keeps the exact current behaviour: the overview branch reads its own
     * retained intent and a transient result state absorbs the event. A non-null payload lets a
     * transient result (Created/NoChange/Recovered, which carry no fields) start the new editor
     * straight from the intent, replacing the result face instead of stacking an overview entry.
     * The field is APPENDED with a default, so the 147 references to the three result objects and
     * every existing `SaveAndRecordAgain` construction are untouched.
     */
    data class SaveAndRecordAgain(
        val revalidation: RetainedIntentRevalidation? = null,
        val intent: RetainedEntryIntent? = null,
    ) : P503UiEvent

    /**
     * P7-02.D E-3: evaluates the amount expression the user typed in the calculator. Only
     * `Editing` reacts (it writes [ExpressionPreview]); every other state absorbs it.
     */
    data class EvaluateEntryExpression(
        val expression: String,
    ) : P503UiEvent

    /**
     * P7-02.D E-3: applies the current preview to the main amount field. Only a valid preview
     * rewrites the amount; without one the event is a no-op on `Editing` and absorbed elsewhere.
     */
    data object ApplyExpressionResult : P503UiEvent

    // ---- P702SPEC-03 counterparty create/rename affordance (editor-local dialog) ----

    /** Opens the counterparty create form in the editor; absorbed everywhere else (§6.2a). */
    data object OpenCounterpartyCreateDialog : P503UiEvent

    /** Opens the rename form for one existing counterparty row; absorbed everywhere else. */
    data class OpenCounterpartyRenameDialog(
        val counterpartyId: CounterpartyId,
        val currentName: String,
    ) : P503UiEvent

    /** Writes the counterparty form's name text while the dialog is open. */
    data class UpdateCounterpartyFormText(
        val text: String,
    ) : P503UiEvent

    /** Closes the counterparty form (dismiss or successful command). */
    data object DismissCounterpartyDialog : P503UiEvent

    /**
     * P7-02.D E-4: toggles one account/category pin from the overview lists. Ordering
     * preference only — zero accounting effect; the host persists it through the
     * EntryPreferenceStore and only dispatches after a successful toggle. Absorbed in every
     * other state (§6.2a).
     *
     * [pinned] is the store's authoritative post-toggle membership
     * ([com.unifiedledger.application.EntryPinResult.Toggled.pinned]); the reducer sets the render
     * copy to that value instead of flipping its own, so a render copy that had diverged can never
     * invert the persisted state (A02PIN-002). [catalogSnapshot] is the management projection
     * re-derived from the updated pin set by the host, so the ACCOUNTS lists re-sort on the spot
     * (A02PIN-001); `null` keeps the current projection and never touches the notice/dialog.
     */
    data class TogglePin(
        val target: EntryPinTarget,
        val pinned: Boolean,
        val catalogSnapshot: CatalogSnapshotView? = null,
    ) : P503UiEvent

    /**
     * The host obtains the requestId per spec section 4.6 and dispatches it. P5-04.3: the
     * host may attach display labels resolved from ManualExpenseOptions; the reducer falls
     * back to the draft id values when a label is absent. A-02 FIX-CONFIRM-1 adds the two
     * type-owned labels the confirmation page needs: the transfer destination account and the
     * lending counterparty. Both stay `null` for the types that own no such row.
     */
    data class Continue(
        val requestId: RequestId,
        val paymentAccountLabel: String? = null,
        val categoryLabel: String? = null,
        val destinationAccountLabel: String? = null,
        val counterpartyLabel: String? = null,
    ) : P503UiEvent

    data object Cancel : P503UiEvent

    data object Confirm : P503UiEvent

    data object RetrySubmission : P503UiEvent

    data object RetryRefresh : P503UiEvent

    /** Manual re-check of an unknown commit (P5-04.3); the host runs the read-only resolve. */
    data object RetryCommitStatusCheck : P503UiEvent

    data object AbandonConflict : P503UiEvent

    /** System back: closes the editor flow back to the originating overview tab (P5-04.2). */
    data object Back : P503UiEvent

    /**
     * D-S4-1-3 (spec §12.1): the completion leg of the HIG result face's 「完成」 key — leave the
     * result surface and return to the overview through the host's EXISTING authoritative refresh.
     *
     * The reducer performs no IO and a transient result state carries no overview snapshot, so the
     * event is absorbed in EVERY state (the central guard in [P503ReducerImpl.reduce]) and the host
     * decides the leg, exactly like the appearance settings: the refresh it issues is what lands
     * `OverviewEmpty`. P8 never dispatches it (its result face keeps its automatic refresh), so its
     * behaviour is unchanged.
     */
    data object FinishResult : P503UiEvent

    // ---- P7-01.D catalog management events (spec section 7) ----
    data class OpenAccountCreateDialog(
        val kind: AccountKind = AccountKind.ASSET,
    ) : P503UiEvent

    data class OpenAccountRenameDialog(
        val accountId: AccountId,
        val currentName: String,
    ) : P503UiEvent

    data class OpenCategoryGroupDialog(
        val kind: CategoryKind,
    ) : P503UiEvent

    data class OpenCategoryAppendChildDialog(
        val parentId: CategoryId,
    ) : P503UiEvent

    data class OpenCategoryRenameDialog(
        val categoryId: CategoryId,
        val currentName: String,
    ) : P503UiEvent

    data class OpenCategoryDeleteDialog(
        val categoryId: CategoryId,
    ) : P503UiEvent

    /** A-5/C-5: one-tap deactivate/reactivate; the host runs the command immediately. */
    data class ManageAccountActive(
        val accountId: AccountId,
        val active: Boolean,
    ) : P503UiEvent

    /** C-5/C-6: one-tap deactivate for a leaf or a whole group. */
    data class ManageCategoryActive(
        val categoryId: CategoryId,
        val active: Boolean,
    ) : P503UiEvent

    /**
     * C-8: "整组启用" is a distinct command
     * ([com.unifiedledger.application.CatalogCommandPayload.EnableCategoryGroup]); unlike
     * [ManageCategoryActive] it also reactivates every child. The host executes it and dispatches
     * [CatalogCommandCompleted]; the pure reducer only absorbs the intent.
     */
    data class EnableCategoryGroup(
        val parentId: CategoryId,
    ) : P503UiEvent

    data class UpdateCatalogFormText(
        val text: String,
    ) : P503UiEvent

    data class UpdateCatalogFormSecondaryText(
        val text: String,
    ) : P503UiEvent

    data class UpdateCatalogFormKind(
        val kind: AccountKind,
    ) : P503UiEvent

    data object DismissCatalogDialog : P503UiEvent

    data object DismissCatalogNotice : P503UiEvent

    /**
     * The host could not run the catalog command: neither the reducer's snapshot nor the cached
     * display snapshot has a catalog version yet (the cold-start read has not landed), or the
     * command/snapshot surface is unavailable. Unlike the previous silent return, the reducer
     * closes the form and writes an error banner so tapping 「创建」 always produces a visible
     * outcome. [message] carries the honest cause when the command itself already landed.
     */
    data class CatalogCommandUnavailable(
        val message: String = DEFAULT_CATALOG_UNAVAILABLE_MESSAGE,
    ) : P503UiEvent

    /**
     * Async completion of one catalog command. The host ran the command, then (on success)
     * called `refreshCatalog` and read the fresh authoritative snapshot. The reducer only maps
     * the result to a banner and stores the snapshot; it never retries a stale write.
     */
    data class CatalogCommandCompleted(
        val result: CatalogCommandResult,
        val snapshot: CatalogSnapshotView,
    ) : P503UiEvent

    /** Authoritative snapshot produced by an explicit refresh with no command (e.g. after conflict). */
    data class CatalogSnapshotRefreshed(
        val snapshot: CatalogSnapshotView,
    ) : P503UiEvent

    /**
     * The background catalog load landed after the overview already existed (the startup race, a
     * lazy ACCOUNTS/import trigger, or an explicit retry). The reducer fills only a still-null
     * `catalogSnapshot`; it never clears the notice/dialog and never changes the tab or route, so
     * a late write-back cannot disturb an open management dialog or its banner.
     */
    data class CatalogSnapshotLoaded(
        val snapshot: CatalogSnapshotView,
    ) : P503UiEvent

    // ---- P7-03.C/D ledger-view read-only events (spec sections 6.1/6.2; zero accounting effect) ----

    /**
     * Opens the read-only transaction detail from a HOME flow row, an account-flow posting row or
     * a search-result row. [result] is the typed payload the host resolved from
     * [com.unifiedledger.application.QueryTransactionDetail] before dispatching (Success or the
     * typed NotFound/InvalidState/Unavailable failure — the page renders all four). Outside the
     * designed states the absorption follows each state's own absorb list (table 6.2a);
     * OverviewEmpty is the HOME entry's designed surface, and — P8-06 typed returnTo 批 1 and 批 2
     * — AccountFlow and Search are the two entries that carry a non-null [returnTo] (each has its
     * own transition in the reducer).
     *
     * P8-00 b3 (V-5 返回保滚动位): [homeFlowScroll] is the HOME list scroll position the screen
     * sampled synchronously at click time; the reducer stores it as the overview's
     * [ListScrollPosition] and the close transition returns it with the overview. No async
     * write-back hop exists — the position cannot arrive late or stale.
     *
     * P8-06 typed returnTo 批 1 (D-360 Q1/D-361) and 批 2: [returnTo] is the typed return target —
     * `null` = the HOME entry (close returns the detail's own overview);
     * `AccountsFlow(carriedFlow)` = the account-flow entry, whose loaded rows, totalCount and
     * sampled scroll travel inside the carried flow (no separate scroll field);
     * `Search(carriedSearch)` = the search-result entry, whose loaded pages, count, cursor and
     * sampled scroll travel inside the carried search surface. Absorbed nowhere on those two
     * surfaces: each has its own designed `SelectTransaction` transition — the two entries that
     * carry a non-null [returnTo].
     */
    data class SelectTransaction(
        val transactionId: TransactionId,
        val result: com.unifiedledger.application.TransactionDetailResult,
        val homeFlowScroll: ListScrollPosition? = null,
        val returnTo: TransactionDetailReturnTo? = null,
    ) : P503UiEvent

    /**
     * Closes the detail page back to the exact preserved overview (tab, month cursor and
     * monthly payload kept, C03). Effect only on TransactionDetail; absorbed everywhere else.
     */
    data object CloseTransactionDetail : P503UiEvent

    /**
     * Selects the overview month (the shared month cursor of the home month card and the
     * analysis monthly region). Effect only on OverviewEmpty and only within the frozen
     * SelectMonth domain `[first transaction statistics month, 本月]` (P703SPEC-10): an
     * out-of-domain month is absorbed with zero state change, as is any selection on an empty
     * domain (residual boundary (b)). The host re-requests the monthly payload on every
     * accepted selection (trigger (b), spec 6.2).
     */
    data class SelectMonth(
        val month: kotlinx.datetime.YearMonth,
    ) : P503UiEvent

    /**
     * Shifts the shared month cursor by [offset] months for the analysis monthly region
     * (trend/month-card linkage). Effect only on OverviewEmpty; the base is the selected month
     * or, when none is selected, 本月 resolved from the reducer's injected clock. The shift uses
     * the same admission rule as [SelectMonth] (P703SPEC-10): a target outside the selectable
     * domain `[first transaction statistics month, 本月]`, and any shift without a usable base or
     * domain, is absorbed with zero state change, so the analysis region can never request a
     * month the selector will never offer. The host re-requests the monthly payload only when
     * the reduced shift actually moved the cursor inside that domain (trigger (c) of the frozen
     * P703SPEC-04 re-request set, spec 6.2): an absorbed shift re-requests nothing.
     */
    data class AnalysisMonthShift(
        val offset: Int,
    ) : P503UiEvent

    /**
     * P8-00 b3 (V-6): the read-only financial version history the host read under the SAME lease
     * as the detail, landing on the matching open detail (the TransactionAnnotationHistoryLanded
     * precedent). A mismatched transaction id is a stale landing and is absorbed whole. Absorbed
     * in every state other than the matching TransactionDetail (the central-guard discipline —
     * a late/stale dispatch can never reach `unhandled`). The block is read-only with ZERO
     * action entries (the D-223 tombstone audit-block precedent).
     */
    data class TransactionVersionHistoryLanded(
        val transactionId: TransactionId,
        val result: com.unifiedledger.application.TransactionVersionHistoryResult,
    ) : P503UiEvent

    // ---- P8-00 b3 account-flow secondary surface (V-5; zero accounting effect) ----

    /**
     * P8-00 b3 (V-5 返回保滚动位, the one-shot consume leg): the screen has applied the restored
     * scroll position, so the overview's [com.unifiedledger.ui.P503AppState.OverviewEmpty.originListScroll]
     * clears. Effect only on OverviewEmpty; absorbed everywhere else (a late dispatch after the
     * overview left is absorbed whole — the value cannot pollute any other surface). Without this
     * consume the position would replay on the next unrelated re-entry.
     */
    data object ListScrollRestored : P503UiEvent

    /**
     * Opens the read-only account-flow page from an asset-screen account row (仅资产行可达， the
     * SelectTransaction precedent — the reducer effect is unconditional, the UI affordance
     * restricts). [accountId] names the target account; [balanceLine] is the host-projected
     * header副行 (「名称 · 类型 · 币种」 display text resolved from the same authoritative
     * snapshot × balances the row rendered, so the reducer never re-derives names);
     * [originListScroll] is the ACCOUNTS list position sampled at click time (the
     * scroll-restoration mechanism). The first account page is NOT read here: the host requests it
     * as a background read after this event (P8-06 batch b), so the surface opens in its explicit
     * not-loaded state and the unindexed account scan never occupies the click handler. Absorbed
     * in every state other than OverviewEmpty (table 6.2a).
     */
    data class SelectAccountFlow(
        val accountId: AccountId,
        val balanceLine: String,
        val balanceMinorUnits: Long,
        val balanceCurrency: com.unifiedledger.domain.CurrencyUnit,
        val originListScroll: ListScrollPosition? = null,
    ) : P503UiEvent

    /**
     * Closes the account-flow page back to the exact preserved overview (tab, month cursor and
     * monthly payload kept — the CloseTransactionDetail C03 semantics). Effect only on
     * AccountFlow; absorbed everywhere else.
     */
    data object CloseAccountFlow : P503UiEvent

    /**
     * Requests one account page for the open account-flow surface: the first page on open, the
     * 加载更多 intent, and the retry after a typed failure (the host runs the P806 read and lands
     * [AccountFlowPageLanded]). [requestToken] is the HOST-assigned monotonic identity: it keeps
     * increasing across closes and same-account reopens (a per-surface counter would collide with a
     * read still in flight from the previous open), and the reducer stores it as the surface's
     * current request identity (a token not newer than the stored one is absorbed).
     * [currentGeneration]/[currentCatalogVersion] are the values the host sampled on the main thread
     * before the read: when a continuation's page-set provenance no longer matches them, the reducer
     * drops the cursor so the host reads the FIRST page. Effect on AccountFlow is the single-flight
     * marker + the token (不切态 — the host action owns the read; the search surface's
     * RequestSearchPage precedent). Absorbed everywhere else.
     */
    data class RequestAccountFlowMorePage(
        val requestToken: Long,
        val currentGeneration: Generation?,
        val currentCatalogVersion: Long?,
    ) : P503UiEvent

    /**
     * One account page read landed for the open account-flow surface (P8-06 batch b). The landing
     * applies only when [read]'s request identity is still the surface's current one AND — for a
     * landed read — its captured generation and catalog version match the values the host captured
     * on the main thread ([currentGeneration], [currentCatalogVersion]) at landing time. A
     * superseded landing changes nothing; a matching request whose generation/catalog advanced
     * ends its own loading and keeps the old rows/count labelled as old context, with the retry
     * reset to the first page. Absorbed in every state other than AccountFlow.
     */
    data class AccountFlowPageLanded(
        val read: P806AccountPageRead,
        val currentGeneration: Generation?,
        val currentCatalogVersion: Long?,
    ) : P503UiEvent

    // ---- P8-06 batch b analysis-page report region (D-343 sections 3.1/3.7; zero formal effect) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; the central guard covers the family, so a late/stale dispatch can
    // never reach `unhandled`. The landing ALSO applies to the surfaces that carry a preserved
    // overview, so an in-flight read never leaves the carried slot loading forever.

    /**
     * Opens the analysis page's report region: seeds the explicit NOT_LOADED slot on the overview.
     * The HOST sends it, and only when the composition wires the P806 report read ([LedgerSurfaces]),
     * so an unwired graph never gains a slot and the region never renders there (未接线不渲染).
     *
     * [previous] is the host's ONE last-ready slot, re-seeded so a page rebuilt by an authoritative
     * refresh or a write round trip keeps the loaded period and shows its payload explicitly as old
     * context instead of dropping it silently. The host clears it on a generation change, and the
     * reducer seeds only the display fields (`period`, `kind`, `landed`, `landedKind`, `landedAsOf`,
     * `landedGeneration`, `landedCatalogVersion`, the custom drafts) — never a request identity, a
     * loading marker or a failure, so a re-seeded slot claims no read in flight and the landing
     * decision still compares it against the CURRENT generation/catalog. `null` seeds the plain
     * default slot.
     *
     * It is the ONE way a slot comes into being; effect only on OverviewEmpty, and an existing slot
     * is left untouched (never a reset behind an in-flight read). Absorbed everywhere else.
     */
    data class OpenReportRegion(
        val previous: P806ReportRegionState? = null,
    ) : P503UiEvent

    /**
     * The determinate-write INVALIDATION of the report region (D-343 section 3.7). The host sends it
     * on the MAIN thread from the write trigger, BEFORE the authoritative refresh's own read, so the
     * fence holds from the write start:
     * - the request in flight is fenced at its token and ENDED (`loading` false) — no payload may land
     *   at or below that token, and a higher active token is never affected;
     * - the last success is marked write-stale: old data pending the re-read, never READY and never a
     *   re-seed source;
     * - a request already higher than the fence (none exists: the surface is single-flight) would keep
     *   its own state.
     *
     * It applies to the live overview AND to every surface that carries a preserved overview — the
     * write may start on a carrier (the detail/void/annotation surfaces) whose carried slot is the
     * one holding the in-flight request. Absorbed where no slot is carried.
     */
    data object InvalidateReportRegion : P503UiEvent

    /**
     * Selects the analysis report region's own period (D-343 section 3.1: the five kinds, the
     * independent cursor) and asks for one read. Effect only on OverviewEmpty with a report slot.
     * [requestToken] is the HOST-assigned monotonic identity: a token not newer than the stored one
     * is absorbed (a stale host call never restarts a read), and re-selecting the period that is
     * already requested/last-loaded is absorbed too — the same period only re-reads on the initial
     * load, a real period change, an explicit [RetryReportPeriod] or the host's post-write re-request.
     * [period] is the requested definition; the Shanghai window and the natural-day denominator stay
     * in the application layer. Absorbed everywhere else.
     */
    data class SelectReportPeriod(
        val period: com.unifiedledger.application.P806Period,
        val requestToken: Long,
    ) : P503UiEvent

    /**
     * One EXPLICIT read of one period, bypassing the same-period dedup: the failure face's 重试 and
     * the host's post-write re-request both end here. [period] is set when the caller re-reads a
     * period other than the slot's own (the post-write path re-reads the last READY period, which is
     * then exactly the slot's anchored one; `null` keeps the current definition). Effect only on
     * OverviewEmpty with a report slot; a token that does not grow is absorbed; absorbed everywhere
     * else.
     */
    data class RetryReportPeriod(
        val requestToken: Long,
        val period: com.unifiedledger.application.P806Period? = null,
    ) : P503UiEvent

    /**
     * Reveals the custom range's two inputs WITHOUT reading anything (D-343 section 3.1.5): tapping
     * 自定义 only switches the visible selection, so an untouched range never starts a doomed read.
     * The explicit commit ([SelectReportPeriod] built from the drafts) is the only custom read.
     * Effect only on OverviewEmpty with a report slot; absorbed everywhere else.
     */
    data object OpenReportCustomInputs : P503UiEvent

    /**
     * One edit of the custom range's two draft texts (D-343 section 3.1.5): it writes the drafts
     * only — no read, no change to the committed period, and therefore no silently rewritten dates.
     * The commit is a [SelectReportPeriod] built from these drafts (an unparseable or reversed range
     * lands as the application's typed `InvalidWindow`). Effect only on OverviewEmpty with a slot.
     */
    data class UpdateReportCustomRange(
        val startText: String,
        val endText: String,
    ) : P503UiEvent

    /**
     * One report read landed (D-343 section 3.7). It applies only when its request identity is still
     * the slot's ACTIVE request AND its captured generation/catalog version match the values the host
     * sampled on the main thread at landing time ([currentGeneration], [currentCatalogVersion]).
     * A superseded landing changes nothing (a newer request keeps its own loading); a matching
     * request whose graph/catalog advanced ends only its loading and keeps the last success labelled
     * as old context; a payload that does not belong to one snapshot is dropped whole as a typed
     * invalid state. Applies to the overview and to every surface carrying a preserved overview.
     */
    data class ReportPeriodResult(
        val read: P806ReportRead,
        val currentGeneration: Generation?,
        val currentCatalogVersion: Long?,
    ) : P503UiEvent

    /**
     * P8-06 batch b (D-343 section 3.7): the report-slice retirement of an OLD graph's slot. The host
     * sends it on the SAME main hop as an accepted backup-restore switch — the pure
     * [restoreSwitchChangedGraph] predicate decides, so a rejection that never advanced the graph
     * sends nothing — and BEFORE the preserved or returned overview becomes visible. It drops the
     * whole slot (period cursor, payload and provenance, failure, pending marker and request
     * identity), so the new graph opens its own default period and no token of the old graph can
     * match a new request. It is a no-op on a page with no slot or no carrier.
     */
    data object RetireReportRegionForGraphSwitch : P503UiEvent

    // ---- P8-06 batch 3 report drilldown (D-362 1/2; spec sections 3.7/3.9/3.10.4; zero formal effect) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; the central guard covers the family, so a late/stale dispatch can
    // never reach `unhandled`.

    /**
     * Opens the full-screen report drilldown for [target] (the report period entry, a level-1
     * category's 「全部明细」 entry or a level-2 category's own entry). [target] is the typed
     * condition and carries its own resolved window; the host then requests the first page as a
     * background read, so opening itself performs no IO and the reducer stays pure. Effect only on
     * [P503AppState.OverviewEmpty] (the UI affords it only on an eligible report region); absorbed
     * everywhere else.
     */
    data class OpenReportDrilldown(
        val target: ReportDrilldownTarget,
        /**
         * P8-06 batch 4 (D-362 1): the calendar position sampled at a DAY click, carried into the
         * calendar the detail returns to. `null` on the report-region entries (batch 3 semantics
         * unchanged).
         */
        val originCalendarScroll: ListScrollPosition? = null,
    ) : P503UiEvent

    /**
     * Closes the drilldown back to the exact preserved analysis overview (tab, report period cursor,
     * report slot and the analysis page's scroll position kept). No read is dispatched: the
     * read-only return starts no read (D-343 section 3.7.6). Effect only on
     * [P503AppState.ReportDrilldown]; absorbed everywhere else.
     */
    data object CloseReportDrilldown : P503UiEvent

    /**
     * Requests one drilldown page: the first page on open, the explicit 加载更多 intent and the
     * retry after a typed failure. [requestToken] is the HOST-assigned monotonic identity: it keeps
     * increasing across closes and reopens (a per-surface counter would collide with a read still in
     * flight), and the reducer stores it as the surface's current request identity — a token not
     * newer than the stored one is absorbed with all three request fields unchanged. Effect on
     * [P503AppState.ReportDrilldown] is the single-flight marker + the token (不切态 — the host
     * action owns the read). Absorbed everywhere else.
     */
    data class RequestReportDrilldownPage(
        val requestToken: Long,
    ) : P503UiEvent

    /**
     * One drilldown-page read landed (P8-06 batch 3). It applies only when [read]'s request identity
     * is still the surface's ACTIVE request (same token and same target) AND, for a landed read, its
     * captured generation and catalog version match the values the host sampled on the main thread
     * at landing time. A superseded landing changes nothing; a matching continuation whose page-set
     * provenance no longer matches resets the cursor so the host re-reads the first page (which
     * replaces the set whole); a refused lease and an unwired graph land their own typed faces.
     * Absorbed in every state other than [P503AppState.ReportDrilldown].
     */
    data class ReportDrilldownPageLanded(
        val read: P806DrilldownPageRead,
        val currentGeneration: Generation?,
        val currentCatalogVersion: Long?,
    ) : P503UiEvent

    // ---- P8-06 batch 4 monthly calendar (D-362 1; spec sections 3.7/3.8/3.10; zero formal effect) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; the central guard covers the family, so a late/stale dispatch can
    // never reach `unhandled`.

    /**
     * Opens the full-screen monthly calendar for [month] — the host's resolved initial month
     * (`overview.selectedMonth ?: resolvedCurrentMonth`). The reducer only carries the overview and
     * seeds the calendar's OWN cursor; the host then requests the month as a background read, so
     * opening itself performs no IO. [month] is never written back to the overview's shared cursor.
     * Effect only on [P503AppState.OverviewEmpty]; absorbed everywhere else.
     */
    data class OpenCalendar(
        val month: kotlinx.datetime.YearMonth,
    ) : P503UiEvent

    /**
     * Moves the calendar's OWN month cursor (‹ / ›). It writes no overview field and dispatches no
     * `SelectMonth`; the host then mints a new request token and reads the new month. A same-month
     * selection changes nothing. Effect only on [P503AppState.Calendar]; absorbed everywhere else.
     */
    data class SelectCalendarMonth(
        val month: kotlinx.datetime.YearMonth,
    ) : P503UiEvent

    /**
     * Requests the calendar's current month: the first read on open, a month switch and the
     * explicit retry. [requestToken] is the HOST-assigned monotonic identity: a token not newer than
     * the stored one is absorbed unchanged. Effect on [P503AppState.Calendar] is the single-flight
     * marker + the token (不切态 — the host action owns the read); absorbed everywhere else.
     */
    data class RequestCalendarMonth(
        val requestToken: Long,
    ) : P503UiEvent

    /**
     * One calendar-month read landed. It applies only while [read]'s token is still the surface's
     * ACTIVE request, its month is still the cursor, and its capture matches the generation/catalog
     * version the host sampled on the main thread at landing time. A late payload from an old
     * token, a different month, an old generation or an advanced catalog is dropped whole;
     * a matching payload that is not one consistent month snapshot is a typed invalid state.
     * Absorbed in every state other than [P503AppState.Calendar].
     */
    data class CalendarMonthLanded(
        val read: P806CalendarRead,
        val currentGeneration: Generation?,
        val currentCatalogVersion: Long?,
    ) : P503UiEvent

    /**
     * Closes the calendar back to the exact preserved overview. No read is dispatched. Effect only
     * on [P503AppState.Calendar]; absorbed everywhere else.
     */
    data object CloseCalendar : P503UiEvent

    // ---- P8-01a i3a reconciliation events (D-308; spec sections 2.2/2.3/2.4/2.5/2.6) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; every pre-existing unlisted combination stays ISE (G-B).

    /**
     * Entry A (spec section 2.2): opens the account reconciliation queue from the account-flow
     * header. The host reads the FIRST queue page and the summary BEFORE dispatching (the
     * host-resolved-payload precedent); both are typed results, so a failed read lands as its own
     * failure flag instead of an empty queue (V-9). [originScroll] is the
     * account-flow position sampled at the click and carried into the flow the queue returns to
     * (V-10 返回保留滚动位). Effect only on AccountFlow.
     */
    data class SelectReconciliationQueue(
        val accountId: AccountId,
        val accountLine: String,
        val firstPage: com.unifiedledger.application.P801AccountReconciliationPageResult,
        val summary: com.unifiedledger.application.P801AccountReconciliationSummaryResult,
        val originScroll: ListScrollPosition? = null,
    ) : P503UiEvent

    /**
     * Requests one more queue page (加载更多; the single-flight marker + request token advance, no
     * state switch — the AccountFlow RequestAccountFlowMorePage precedent). Effect only on
     * ReconciliationQueue.
     */
    data object RequestReconciliationQueueMorePage : P503UiEvent

    /**
     * One more queue page landed. Applies only while its token is still current (a superseded or
     * duplicated read can never append); a typed failure keeps the loaded rows and sets the rows'
     * failure flag, never the summary's (the two flags are independent, V-9). Effect only on
     * ReconciliationQueue.
     */
    data class ReconciliationQueuePageLanded(
        val requestToken: Long,
        val result: com.unifiedledger.application.P801AccountReconciliationPageResult,
    ) : P503UiEvent

    /** Expands/collapses the 已核对 partition (collapsed by default, spec section 2.3). */
    data object ToggleReconciliationCheckedPartition : P503UiEvent

    /**
     * Opens the candidate/confirm/audit surface for one queue leg (entry A). The host read the
     * frozen matcher's proposals, the spec section 2.6 audit and the spec section 2.4 bind list
     * BEFORE dispatching. [queueScroll] is the queue's position sampled at the click, carried into
     * the queue state the detail returns to (返回保滚动位). Effect only on ReconciliationQueue.
     */
    data class OpenReconciliationLeg(
        val leg: com.unifiedledger.application.P801AccountReconciliationQueueRow,
        val proposals: com.unifiedledger.application.P801CandidateProposalResult,
        val audit: com.unifiedledger.application.P801ReconciledLegAuditResult,
        val bindableEvidence: com.unifiedledger.application.P801BindableEvidenceResult? = null,
        val queueScroll: ListScrollPosition? = null,
    ) : P503UiEvent

    /**
     * Entry B (spec section 2.2): opens the same surface in evidence-focused mode, anchored on one
     * import candidate's evidence. [bindAccounts] are the reconcilable catalog accounts the bind
     * step may target (the evidence may have no projection yet, so no account is implied).
     * [proposals] is the frozen matcher's result for that evidence (a refusal when it is not yet
     * projected). [evidence] is that evidence row itself: the bind step and the REJECTED copy read
     * its projection state, never the proposal read's success. Effect only on OverviewEmpty.
     */
    data class OpenReconciliationEvidence(
        val evidenceId: String,
        val proposals: com.unifiedledger.application.P801CandidateProposalResult,
        val bindAccounts: List<P503AppState.ReconciliationAccountChoice>,
        /**
         * The account the evidence is already `READY`-projected to (the only account it can be
         * matched against, spec section 2.4), or `null` when it has no `READY` projection yet — the
         * bind step is then the only available action.
         */
        val accountId: AccountId? = null,
        val evidence: com.unifiedledger.application.P801ReconciliationCandidateEvidence? = null,
    ) : P503UiEvent

    /** The user's explicit bind target (spec section 2.4: 这条导入行属于此账户). Effect only on ReconciliationDetail. */
    data class SelectReconciliationBindTarget(
        val accountId: AccountId,
    ) : P503UiEvent

    /**
     * Entry A (spec section 2.4): the user's explicit pick of one bindable evidence row of the
     * anchor leg's account. The target account stays the leg's account; nothing is written until
     * [RequestBindReconciliationEvidence]. Effect only on ReconciliationDetail.
     */
    data class SelectReconciliationBindEvidence(
        val evidenceId: String,
    ) : P503UiEvent

    /**
     * The user's explicit candidate pick (the O-3 human decision an `AMBIGUOUS` result requires,
     * spec section 2.4). [proposalIndex] addresses the proposal list and [candidateIndex] that
     * proposal's [com.unifiedledger.application.P408MatchResult.candidates]; the reducer absorbs an
     * out-of-bounds pick instead of storing a dangling selection.
     */
    data class SelectReconciliationCandidate(
        val proposalIndex: Int,
        val candidateIndex: Int,
    ) : P503UiEvent

    /** The bind action (spec section 2.4): marks the single-flight marker; the host performs the write. */
    data object RequestBindReconciliationEvidence : P503UiEvent

    /**
     * One bind result landed. [result] is `null` when the bind call threw — the outcome is unknown,
     * so nothing is claimed and re-entry re-reads authoritatively (the spec section 2.5 result-unknown
     * discipline; a bind replay is `NoChange` so a retry is safe). [notReady] is the owner's
     * readiness gate refusing the call BEFORE it ran: nothing was written, so this is its own
     * definitive notice rather than the unknown-result one. [proposals] is the host's fresh matcher
     * read after a successful bind (a just-projected evidence becomes matchable) and [bindTarget]
     * the account the projection now targets.
     */
    data class ReconciliationBindLanded(
        val result: com.unifiedledger.application.P801BindEvidenceResult?,
        val proposals: com.unifiedledger.application.P801CandidateProposalResult? = null,
        val bindTarget: AccountId? = null,
        val notReady: Boolean = false,
    ) : P503UiEvent

    /** The confirm action (spec section 2.5 step two): marks the in-flight marker; the host calls the use case. */
    data object RequestConfirmReconciliationLink : P503UiEvent

    /**
     * One confirm result landed. [result] is `null` when the confirm call threw — the spec section
     * 2.5 「结果未知，重新进入核对」 case (no receipt). [notReady] is the same readiness-gate
     * refusal as the bind landing (nothing ran, nothing was written). [audit] is the host's fresh
     * spec section 2.6 read-back and [queueRefresh] the fresh queue page + summary, both taken after
     * a `Linked` / `NoChange` so the queue, the totals and the audit all reflect the write.
     */
    data class ReconciliationConfirmLanded(
        val result: com.unifiedledger.application.P801ConfirmLinkResult?,
        val audit: com.unifiedledger.application.P801ReconciledLegAuditResult? = null,
        val queueRefresh: P503AppState.ReconciliationQueueRefresh? = null,
        val notReady: Boolean = false,
    ) : P503UiEvent

    /**
     * Monthly payload event (RefreshResult-shaped, spec section 6.2 table 6.2a): the host's
     * unified monthly cycle result for the effective overview month plus the fresh SelectMonth
     * domain it read alongside. Success updates the overview payload; a typed failure
     * (InvalidState/Unavailable) surfaces the READ failure while preserving the last successful
     * overview (spec 4.3: 上一成功载荷保留 + 显式失败条). Effect on OverviewEmpty and
     * TransactionDetail (详情态同语义， updating the stored overview); absorbed everywhere else.
     */
    data class MonthlyActivityResult(
        val result: com.unifiedledger.application.MonthlyActivityResult,
        val selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
    ) : P503UiEvent

    // ---- P7-04.C import review events (D-146; spec sections 3.3.1/6.1/6.2, table 6.2a) ----
    // Discipline: every new event is absorbed in every state outside its designed effect and
    // never throws anywhere (table 6.2a); every pre-existing unlisted combination stays ISE (G-B).

    /**
     * P8-00 shell (D-301; spec section 1.2): opens the import surface on the overview — the
     * drawer's 导入账单 entry and the routing target of the launcher shortcut's `OpenImportTab`
     * leg. Effect only on OverviewEmpty (sets [P503AppState.OverviewEmpty.importSurface] and
     * leaves the tab cursor untouched, so the bottom bar shows the origin tab while the import
     * projection renders); absorbed everywhere else. The projection load itself stays the
     * host's state-driven effect (the D-226 shape: an inbound request never passes through
     * `onSelectTab`); no import flow is started and no file is carried — zero formal write.
     */
    data object OpenImportSurface : P503UiEvent

    /**
     * D-369 B (spec section 7.1): opens the ACCOUNTS tab's 账户与分类管理 secondary route. Effect
     * only on OverviewEmpty (sets [P503AppState.OverviewEmpty.catalogManagementSurface] and leaves
     * the tab cursor, the month, every payload and the origin scroll position untouched); absorbed
     * everywhere else by the central guard in the reducer, so a late or stale dispatch can never
     * become an ISE (the P8-00 shell family's discipline). The route itself renders the existing
     * management surface, so no command, catalog-version or form semantics change.
     */
    data object OpenCatalogManagement : P503UiEvent

    /**
     * D-369 B: closes the 账户与分类管理 route back to the ACCOUNTS first screen (the route's own
     * 返回). Effect only on OverviewEmpty; absorbed everywhere else.
     */
    data object CloseCatalogManagement : P503UiEvent

    /**
     * D-S2-3 (spec §10.7; D-374 section 3.6): opens one HIG shell push-in page on the overview —
     * `外观与显示` ([P503ShellPage.SETTINGS]) or `版本与许可` ([P503ShellPage.ABOUT]). Effect only on
     * [P503AppState.OverviewEmpty] (sets [P503AppState.OverviewEmpty.shellPage] and leaves the tab
     * cursor, the month, every payload and the origin scroll position untouched); absorbed everywhere
     * else by the family's central guard, so a late dispatch can never become an ISE (the catalog
     * management route's shape). Zero formal effect: the page is a presentation carrier with no
     * command, no read and no amount.
     */
    data class OpenShellPage(
        val page: P503ShellPage,
    ) : P503UiEvent

    /**
     * D-S2-3: closes the open shell page back to the shell's current tab (the page's own 返回, the
     * system back and the predictive-back gesture all land here). Effect only on OverviewEmpty;
     * absorbed everywhere else.
     */
    data object CloseShellPage : P503UiEvent

    /**
     * D-S2-4 (spec §3.6; D-374 section 3.6): the appearance choice. The event is dispatched like any
     * other, but its truth lives in the [AppearancePreferences] PORT, not in the reducer state — the
     * host writes the port and the reducer's own branch returns the state untouched (the comment there
     * names the port). Absorbed in EVERY state by the central guard, so the new event adds no
     * `unhandled` combination and can never throw.
     */
    data class SelectAppearanceMode(
        val mode: AppearanceMode,
    ) : P503UiEvent

    /**
     * D-S2-4: the amount-mask toggle. Truth in the port (the port flips its own current value), the
     * reducer returns the state untouched; absorbed in every state. Masking is display-only by
     * contract: it never touches a stored amount, an export, a log or the semantics tree.
     */
    data object ToggleAmountMask : P503UiEvent

    /**
     * P8-04 i1 (D-11; spec `docs/specs/archive/2026-11-14-p8-04-self-entry-import-design.md`): requests
     * the template download — the import surface's 「获取导入模板」 entry. Effect on OverviewEmpty
     * is the host's template-launch + write (经宿主发起 SAF 保存；不切态 — the reducer state is
     * unchanged, the coordinator/testable host action owns the effect, the StartImportFilePick
     * precedent); absorbed everywhere else (table 6.2a discipline). The typed outcome rides the
     * facade port's own channel back to the composition root — the ImportFilePickResultChannel
     * shape — never through this event.
     */
    data object RequestImportTemplateDownload : P503UiEvent

    /**
     * Starts one platform file pick for the matrix format. Effect on OverviewEmpty is the host's
     * pick launch (经宿主发起平台选择器；不切态 — the reducer state itself is unchanged, the
     * coordinator/testable host action owns the effect); absorbed everywhere else.
     */
    data class StartImportFilePick(
        val format: com.unifiedledger.application.ImportFormatId,
    ) : P503UiEvent

    /**
     * Host-channel pick events (table 6.2a: absorbed in EVERY state — the pick itself never
     * switches state). A [ImportFilePicked] file's bounded read + intake run off the UI thread and
     * the result flows back as [ImportFileIntakeResult]; [ImportFilePickCancelled] is the user's
     * cancellation (non-failure); [ImportFilePickFailed] is the typed platform launch failure.
     */
    data class ImportFilePicked(
        val file: PickedImportFile,
    ) : P503UiEvent

    data object ImportFilePickCancelled : P503UiEvent

    data class ImportFilePickFailed(
        val reason: ImportFilePickFailure,
    ) : P503UiEvent

    /**
     * The pick pipeline's result (OverviewEmpty effect: the session summary always replaces the
     * previous one; the re-read rows land whenever [rows] carries `ImportReviewRowsResult.Rows` —
     * INCLUDING a typed failure, whose committed prefix must stay visible — while an
     * `ImportReviewRowsResult.Unavailable` re-read keeps the previous list; a typed failure also
     * surfaces the explicit failure banner). Absorbed everywhere else.
     *
     * P7-04 D-4 (B4 接治落地读有界, spec
     * `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md`): the landing re-read is ONE
     * bounded page, so [nextAfterCandidateId] carries that page's keyset cursor — the shape
     * [ImportReviewResult] already uses. The reducer advances the cursor on `Rows` and KEEPS the
     * previous one on `Unavailable`; a failed page read that reset it to null would silently
     * restart 加载更多 from the first page. The default null means "this landing is the complete
     * list" and keeps every pre-D-4 construction site compiling.
     */
    data class ImportFileIntakeResult(
        val session: ImportIntakeSessionSummary,
        val rows: com.unifiedledger.application.ImportReviewRowsResult,
        val nextAfterCandidateId: String? = null,
        /**
         * D-322 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md` D-1/D-2): the
         * committed duplicate-group count of the session this event lands, read in the SAME lease
         * right after the intake commits — so it describes the NEW session's committed state and
         * lands INDEPENDENTLY of the page branch (`Rows` vs `Unavailable` governs rows/cursor F1
         * retention only). A real `0` is the SQL COUNT(*) true zero of a session without a duplicate
         * group; `null` is "no reading" (a failed count read, the lease-failure path, or a pre-D-322
         * construction) and only ever falls back to the legacy loaded-rows enumeration — it NEVER
         * reads as zero. The default null keeps every pre-D-322 construction site compiling, the
         * same precedent as [nextAfterCandidateId].
         */
        val currentSessionDuplicateGroupCount: Long? = null,
        /** A3: the exact total candidate count of the landed session page (null = not read). */
        val totalCount: Int? = null,
    ) : P503UiEvent

    /**
     * Review-list refresh request intent. Effect on OverviewEmpty is the host's re-read (the
     * reducer state itself is unchanged; the result lands as [ImportReviewResult]); absorbed
     * everywhere else.
     */
    data object RefreshImportReview : P503UiEvent

    /**
     * The review-list read result (OverviewEmpty effect: success replaces the rows and clears the
     * banner; a typed failure keeps the previous successful list and surfaces the explicit
     * failure banner, F1). Absorbed everywhere else (the list refreshes after the detail closes).
     */
    data class ImportReviewResult(
        val result: com.unifiedledger.application.ImportReviewRowsResult,
        /**
         * A-PERF (D-293): the cursor for the next page when this landing came from the PAGED read.
         * The default null means "this landing is the complete list" (the whole-list read and every
         * pre-D-293 dispatch site), which keeps those call sites compiling unchanged.
         */
        val nextAfterCandidateId: String? = null,
        /**
         * D-372 batch 5: the scope the read was issued under. A landing whose scope is not the one
         * the view is showing (the user opened another session, or 切回全部, while the page was in
         * flight) is absorbed — a late page or a post-confirm refresh can never copy another
         * session's rows into the visible list. Null is the pre-batch/“does not track scope” form.
         */
        val scope: ImportReviewScope? = null,
        /**
         * D-372 batch 5: the scope EPOCH this read was captured under. The A→B→A race makes the
         * scope value alone insufficient: the second A compares equal to the abandoned first one,
         * so a page captured under the first A would pass the scope test and could overwrite the
         * new A's rows and cursor. A landing whose epoch is not the view's current one is absorbed.
         * Null is the pre-batch/"does not track the epoch" dispatch site.
         */
        val scopeEpoch: Long? = null,
        /** A3: the exact total candidate count of this read (null = not read / failed). */
        val totalCount: Int? = null,
    ) : P503UiEvent

    /**
     * A-PERF (D-293): one more page landed for the already-rendered review list. Appends to the
     * existing rows and advances the cursor; a typed failure keeps the rows that are already on
     * screen and surfaces the same banner a first-page failure uses (never truncates the list).
     */
    data class AppendImportReviewPage(
        val result: com.unifiedledger.application.ImportReviewRowsPageResult,
        /** D-372 batch 5: the scope the page was read under; see [ImportReviewResult.scope]. */
        val scope: ImportReviewScope? = null,
        /** D-372 batch 5: the scope epoch the page was read under; see [ImportReviewResult.scopeEpoch]. */
        val scopeEpoch: Long? = null,
    ) : P503UiEvent

    /**
     * D-372 batch 5: opens the import-session management panel. The reducer starts a read
     * round (bumping the round token) and the host reads the first page; absorbed on every other
     * surface.
     */
    data object OpenImportSessionManagement : P503UiEvent

    /**
     * Closes the panel. The session filter, if one is open, stays until the explicit
     * [ReturnToAllImportSessions] — closing the list is not the same act as leaving the filter.
     */
    data object CloseImportSessionManagement : P503UiEvent

    /**
     * 刷新会话: one new list round. The reducer bumps the round token and keeps the rows already on
     * screen until the new page lands (读失败不篡改).
     */
    data object RefreshImportSessions : P503UiEvent

    /**
     * One management-list page landed. [requestId] is the round it was read under; a page from
     * another round is absorbed. [append] distinguishes 加载更多 from a round's first page, and the
     * append path drops an already-listed handle, so a repeated tap cannot duplicate rows.
     */
    data class ImportSessionsLanded(
        val requestId: Long,
        val load: ImportSessionPageLoad,
        val append: Boolean,
    ) : P503UiEvent

    /**
     * Opens one session by its explicit handle: the review list is filtered to that session and the
     * host reads its first page through the existing session-scoped query. The rows, cursor and
     * selection of the previous scope are dropped — a reopened session starts with nothing selected,
     * so any posting still needs the user's explicit batch grant.
     */
    data class OpenImportSession(
        val inputRef: String,
    ) : P503UiEvent

    /** 切回全部: the ONE explicit exit from the session filter, back to the ledger-wide list. */
    data object ReturnToAllImportSessions : P503UiEvent

    /**
     * The opened session's authoritative counts landed. [requestId]/[inputRef] pin the round and the
     * handle they were read for, so a detail landing for another session or an older round is
     * absorbed.
     */
    data class ImportSessionDetailLanded(
        val requestId: Long,
        val inputRef: String,
        val load: ImportSessionDetailLoad,
    ) : P503UiEvent

    /**
     * D-372 batch 5: 删除本次导入 starts one NEW preview round for the opened handle. The reducer
     * bumps the preview round token and clears any previous round's evidence; the host then reads
     * the authoritative preview under that round. Absorbed while a commit is in flight or its
     * outcome is unknown — a possibly-written batch must be rechecked, not re-authorized.
     */
    data class RequestImportSessionUndoPreview(
        val inputRef: String,
    ) : P503UiEvent

    /**
     * The undo preview landed. [requestId]/[inputRef]/[scopeEpoch] are the round triple it was read
     * under; a landing for another session, another visit, or an older round is absorbed. Every
     * member count and block the preview reported is kept for display.
     */
    data class ImportSessionUndoPreviewLanded(
        val requestId: Long,
        val inputRef: String,
        val scopeEpoch: Long,
        val load: ImportSessionUndoPreviewLoad,
    ) : P503UiEvent

    /**
     * The user's explicit confirmation: [request] is the FROZEN authorization (the exact handle,
     * member snapshot and request id). The reducer only accepts it on a READY round whose preview
     * members equal this list, and only once — a second tap while submitting is absorbed.
     */
    data class AuthorizeImportSessionUndo(
        val request: ImportSessionUndoRequest,
    ) : P503UiEvent

    /**
     * 重新核对: replays the SAME frozen request after an unknown outcome. No new request id is
     * minted, so a replay can never become a second authorization.
     */
    data object RecheckImportSessionUndo : P503UiEvent

    /**
     * The commit landed for [requestId] (the frozen request's id). A landing whose request id,
     * handle or scope epoch is not the frozen one is absorbed; a created/no-change result is the
     * only success, and every other arm leaves the effective surfaces untouched.
     */
    data class ImportSessionUndoCommitted(
        val requestId: String,
        val inputRef: String,
        val scopeEpoch: Long,
        val load: ImportSessionUndoCommitLoad,
    ) : P503UiEvent

    /**
     * Opens the import candidate detail from an IMPORT list row (仅 IMPORT 清单行可达； the
     * SelectTransaction precedent — the reducer effect is unconditional, the UI affordance
     * restricts). [detail] and [duplicates] are the host-resolved typed payloads; the reducer
     * restores the same candidate's in-session decision draft when one exists.
     */
    data class SelectImportCandidate(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
        val detail: com.unifiedledger.application.ImportCandidateDetailResult,
        val duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult,
        /**
         * D-372 batch 5: a persisted decision draft read inside the same lease, converted to the
         * UI form. Only fills a candidate with no in-session edit; null keeps the pre-v41 behavior
         * (the in-session draft or an empty form). [restoreReadFailed] makes a draft/mapping read
         * failure visible instead of silently presenting an unfilled form.
         */
        val restoredDraft: ImportDecisionDraft? = null,
        val restoreReadFailed: Boolean = false,
    ) : P503UiEvent

    /**
     * Closes the detail back to the exact preserved IMPORT overview (list payload and selection
     * kept; the decision draft written back so a re-enter of the same candidate keeps it,
     * spec section 6.2 表单字段保留). Effect only on ImportCandidateDetail; absorbed everywhere
     * else.
     */
    data object CloseImportCandidateDetail : P503UiEvent

    /**
     * One typed decision-field update of the detail's pure form (表单为纯 reducer 草稿). Effect
     * only on ImportCandidateDetail; absorbed everywhere else.
     */
    data class UpdateImportDecisionField(
        val update: ImportDecisionFieldUpdate,
    ) : P503UiEvent

    /**
     * D-372 batch 5: the outcome of one guarded draft save. [conflict] marks a real revision
     * conflict; the reducer keeps the local form and sets the reopen prompt instead of letting a
     * retry overwrite the external edit. Effect only on the same candidate's detail.
     */
    data class ImportDraftSaveResult(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
        val conflict: Boolean,
        val error: String? = null,
    ) : P503UiEvent

    /**
     * D-372 batch 5: the outcome of the explicit "记住账户／分类映射" action. [saved] is true only
     * when every value the user confirmed was accepted; a failure leaves the previous mapping
     * untouched and is shown as a typed notice.
     */
    data class ImportMappingRememberResult(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
        val saved: Boolean,
    ) : P503UiEvent

    /**
     * Toggles one candidate in the batch-selection set under the section 3.3.1 gate (先审后勾：
     * a non-selectable classification absorbs the toggle; unknown ids absorb). Effect on
     * OverviewEmpty and ImportCandidateDetail (详情内勾选同门 — the detail updates its carried
     * overview's selection); absorbed everywhere else.
     */
    data class ToggleImportCandidateSelection(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
    ) : P503UiEvent

    /**
     * Submits one duplicate review to the core use case (decision set frozen to the three values,
     * P704SPEC-09; the target is the detail's first unreviewed EXACT_BUSINESS_TUPLE/DEFERRED row).
     * Effect only on ImportCandidateDetail (the host calls the core use case and returns
     * [ImportDuplicateReviewResult]; a duplicate submit while one is in flight is absorbed —
     * 期间禁重复提交); absorbed everywhere else.
     */
    data class SubmitImportDuplicateReview(
        val decision: ImportDuplicateReviewUiDecision,
        val reasonToken: String,
    ) : P503UiEvent

    /**
     * The core duplicate-review result plus the host's post-review re-read (OverviewEmpty and
     * ImportCandidateDetail effect: success refreshes the list/详情重复状态; a typed rejection is
     * presented typed with zero writes). Absorbed everywhere else.
     *
     * P704D-SPEC-02 (final delta, registered for review — spec section 6.1 names the nominal
     * `(result)` shape): the payload now also carries the UI-owned infrastructure-failure code of
     * a submission whose EXECUTION threw (the core never returned a verdict; the store's claim
     * transaction rolled back — zero writes, never a fabricated `SPINE_` diagnostic). Host
     * contract: EITHER `review != null && refresh != null && uiFailureCode == null` (the
     * unchanged core-verdict path) OR `review == null && refresh == null && uiFailureCode != null`
     * (the UI failure path: the reducer clears the in-flight marker, surfaces the typed banner
     * and keeps the previous payloads, F1). The nullability widening keeps every pre-existing
     * constructor site compiling unchanged.
     */
    data class ImportDuplicateReviewResult(
        val review: com.unifiedledger.application.ImportDuplicateReviewResult?,
        val refresh: ImportDuplicateReviewRefresh?,
        val uiFailureCode: String? = null,
    ) : P503UiEvent

    /**
     * D-372 batch 2c: appends ONE route revision for the detail's candidate from the explicit
     * category/account values the user picked in the detail's repair section. Effect only on
     * ImportCandidateDetail (in-flight marker while the host runs the claim-first append and reads
     * the detail/list back); absorbed everywhere else.
     */
    data class SubmitImportRoute(
        val kind: com.unifiedledger.application.ImportRouteKind,
    ) : P503UiEvent

    /**
     * D-372 batch 2c: the append result plus the host's same-lease re-read of the SAME candidate's
     * detail. The event carries its candidate id so a late result can only land on that candidate's
     * open detail (or merge its row into the carried list) — never replace another detail. A typed
     * rejection is shown with its diagnostic code and writes nothing; an accepted/no-change append
     * merges the refreshed row so the next confirmation reads the stored route. A refresh read
     * failure after a successful append is NOT a write failure and never re-labels the append.
     */
    data class ImportRouteResult(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
        val result: com.unifiedledger.application.ImportRouteRevisionResult? = null,
        val detail: com.unifiedledger.application.ImportCandidateDetailResult? = null,
        val duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult? = null,
        /** The append returned a verdict but the same-lease detail re-read failed. */
        val readFailureCode: String? = null,
        /** The append call itself threw: its outcome is unknown and may have landed. */
        val writeOutcomeUnknownCode: String? = null,
    ) : P503UiEvent

    /**
     * D-372 batch 2c: re-reads ONLY the open candidate's detail (plus its duplicate comparison) to
     * confirm whether an appended route landed. No list page read, no whole-ledger read.
     */
    data object ReloadImportRouteDetail : P503UiEvent

    /** The targeted re-read result; only the same candidate's open detail may consume it. */
    data class ImportRouteDetailReloaded(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
        val detail: com.unifiedledger.application.ImportCandidateDetailResult?,
        val duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult? = null,
        val uiFailureCode: String? = null,
    ) : P503UiEvent

    /**
     * P704SPEC-12 registered mechanism: opens the 整组确认页 for the current pick session's
     * suspected-duplicate group. The host resolved the FIRST PAGE of the per-item enumeration
     * (B6 group-card paging batch, D-280: [totalCount] is the WHOLE-group total from the
     * count query — never the landed count; the remaining pages land through
     * [ImportGroupEnumerationPageLanded]); the page's confirm action authorizes the per-item
     * sequential core review loop over the WHOLE group (逐项独立 requestId/reviewId、可见部分
     * 成功、已成功项经组重算幂等不重复处置). Effect only on OverviewEmpty; absorbed everywhere else.
     */
    data class StartImportDuplicateGroupDisposition(
        val inputRef: String,
        val items: List<ImportDuplicateGroupDispositionItem>,
        val totalCount: Int,
    ) : P503UiEvent

    /**
     * The group disposition loop's completion: the per-item outcomes plus the refreshed list
     * (OverviewEmpty effect; a list re-read failure keeps the previous rows and surfaces the
     * typed banner, F1). Absorbed everywhere else.
     *
     * D-333 landing decouple: the event flies in TWO hops. The outcomes hop carries
     * rows = null — "this event carries no rows": the reducer keeps the previous rows and
     * raises NO notice. The rows-landing hop carries outcomes = emptyList() (zero outcome
     * overwrites) with rows = the re-read's Rows, or Unavailable when the re-read failed
     * (the typed banner, F1). null and Unavailable are DISTINCT: only Unavailable notifies.
     */
    data class ImportDuplicateGroupDispositionResult(
        val outcomes: List<ImportDuplicateGroupItemOutcome>,
        val rows: com.unifiedledger.application.ImportReviewRowsResult?,
        /**
         * D-372 batch 5: which group decision produced these outcomes. The default keeps
         * the frozen 整组标记 loop and every pre-batch construction byte-identical.
         */
        val decision: ImportDuplicateGroupDecision = ImportDuplicateGroupDecision.MARK_DUPLICATE,
        /**
         * D-372 batch 5: the session handle the run was authorized for. A landing whose handle is not
         * the open page's is absorbed — a group result can never land on another session's card.
         * Null is the pre-batch/"does not track the session" form.
         */
        val inputRef: String? = null,
        /**
         * D-372 batch 5: the scope epoch the run was captured under. A landing from an earlier visit
         * to the same session is absorbed (the A→B→A rule of the review list), so an old whole-ledger
         * refresh can never rewrite another scope's rows or selection. Null = pre-batch form.
         */
        val scopeEpoch: Long? = null,
        /**
         * D-372 batch 5: which authorized keep-importing intent this landing belongs to
         * ([ImportDuplicateGroupDispositionPage.keepImportIntentId]). A landing whose id is not the
         * card's current intent is absorbed, so a result from an earlier tap can never be merged
         * into a later one. Null is the 整组标记 form / pre-batch construction.
         */
        val keepImportIntentId: Long? = null,
    ) : P503UiEvent

    /**
     * D-372 batch 5: the explicit 整组「仍然导入」 decision on the OPEN group card.
     *
     * The reducer authorizes it only when the card's session is the ACTIVE one
     * ([activeImportSessionInputRef]) at the CURRENT scope epoch ([ImportReviewView.sessionScopeEpoch])
     * and the WHOLE counted group is visible — a half-landed group, a stale epoch or another
     * session's card absorbs the request (no state change, so the host launches nothing). The
     * effect itself is the host's per-item review loop with the retaining verdict.
     */
    data class RequestImportGroupKeepImport(
        val inputRef: String,
        val scopeEpoch: Long,
    ) : P503UiEvent

    /** Closes the group disposition page (already-disposed items stay disposed core-side). */
    data object CloseImportDuplicateGroupDisposition : P503UiEvent

    // ---- P7-05 enumeration performance events (session-level batch read + progress surface) ----

    /**
     * P7-05: the host's session-level enumeration behind the 整组确认页 started. Effect only on
     * OverviewEmpty (sets [ImportReviewView.groupEnumerationInProgress] so the overview renders
     * the explicit progress line); absorbed everywhere else. The host dispatches it right
     * before running the single-flight enumeration and always follows it by
     * [ImportGroupEnumerationCompleted].
     */
    data object ImportGroupEnumerationStarted : P503UiEvent

    /**
     * P7-05: the session-level enumeration finished (Ready or ReadFailed, whatever the
     * outcome). Effect only on OverviewEmpty (clears the in-progress marker); absorbed
     * everywhere else. The host dispatches it in the enumeration's final main-dispatcher hop.
     */
    data object ImportGroupEnumerationCompleted : P503UiEvent

    /**
     * B6 first-window batch (D-280 §3.3): ONE keyset page of the 整组确认页 enumeration
     * landed. Effect only on OverviewEmpty while the group card is open for this inputRef
     * (appends the page's items to the landed prefix with their whole-group ordinals; a page
     * landing with no open page, a different inputRef, or a stale generation is absorbed);
     * absorbed everywhere else. The host queues ONE main-dispatcher hop per landed page, in
     * keyset order, the first of which is the [StartImportDuplicateGroupDisposition] that opens
     * the card, and follows the last page with [ImportGroupEnumerationCompleted]. A hop can
     * therefore run AFTER the enumeration lease has closed — the window's payload is captured at
     * dispatch-queue time, never re-read from the database on the main thread. Any typed
     * page-read failure voids the WHOLE round: the round-end hop closes whatever the first window
     * already opened and lands the typed failure banner, so the event is never dispatched with
     * failure semantics and a landed prefix is never left on screen as a smaller group.
     */
    data class ImportGroupEnumerationPageLanded(
        val inputRef: String,
        val items: List<ImportDuplicateGroupDispositionItem>,
        /** The first item's 1-based ordinal in the WHOLE group (the page is a keyset prefix slice). */
        val firstOrdinal: Int,
    ) : P503UiEvent

    // ---- P7-04.D batch confirmation events (D-146; spec sections 3.2.3/3.3.2/6.2 table 6.2a) ----
    // Discipline: every event is absorbed in every state outside its designed effect and never
    // throws anywhere (table 6.2a); every pre-existing unlisted combination stays ISE (G-B).

    /**
     * Opens the 授权快照确认页. OverviewEmpty effect only for a non-empty selection (空集
     * absorbed); the ImportCandidateDetail effect 携详情决策进入确认页 (the reducer writes the
     * detail's draft back into the carried overview so the confirm page presents it, SPEC:283).
     * Absorbed everywhere else.
     */
    data object RequestImportBatchConfirm : P503UiEvent

    /**
     * Cancels the confirm page back to the exact preserved overview (保留勾选集与清单).
     * Effect only on ImportBatchConfirm; absorbed everywhere else.
     */
    data object CancelImportBatchConfirm : P503UiEvent

    /**
     * Removes a set of non-ready candidates from the confirm page's authorization set in ONE
     * transition (the bulk counterpart of per-item 「本次不入账」). Effect only on
     * ImportBatchConfirm; absorbed everywhere else by the central guard.
     */
    data class ExcludeImportBatchItems(
        val candidateIds: Set<com.unifiedledger.application.ImportCandidateId>,
    ) : P503UiEvent

    /**
     * The authorization action. [confirmedAt] is the host's ONE LedgerClock sample of this user
     * action (Q09.4: 经 explicitConfirmedAt 全项复用， mixed 必填； the reducer is IO-free and
     * randomness-free, so the sample and the per-item requestIds are host-minted and ride the
     * event — the SelectTransaction host-resolved-payload precedent). Effect only on
     * ImportBatchConfirm: builds the authorization snapshot (the deterministic selection
     * ordering) and enters [P503AppState.ImportBatchSubmitting]; the host then starts the
     * sequential per-item dispatch. A selected id without a minted requestId absorbs
     * defensively (the wired host always mints one per selected candidate). Absorbed everywhere
     * else.
     */
    data class AuthorizeImportBatch(
        val confirmedAt: String,
        val requestIds: Map<com.unifiedledger.application.ImportCandidateId, com.unifiedledger.application.ImportRequestId>,
        /**
         * D-376 batch 2: the per-item route PRE-APPEND request ids, minted by the host exactly once
         * for the items whose decision needs a route revision before the confirm (`transfer_flow_
         * missing_leg`, a generic refund, or a routeable incomplete ordinary row). An item without
         * an entry keeps the frozen no-route draft path. Empty keeps every pre-batch construction
         * byte-identical.
         */
        val routeRequestIds: Map<com.unifiedledger.application.ImportCandidateId, com.unifiedledger.application.ImportRequestId> = emptyMap(),
    ) : P503UiEvent

    /**
     * One per-item dispatch outcome (table 6.2a `ImportItemResult(item, outcome)`). Effect only
     * on ImportBatchSubmitting: records the item's outcome (a resolved item is never
     * overwritten); an [ImportBatchItemOutcome.Unknown] pauses the loop (置核对入口； dispatchPaused)
     * and every item reaching a terminal outcome moves the batch closer to the automatic leave
     * (全部项终态 → OverviewEmpty(IMPORT) 保留结果摘要). Absorbed everywhere else.
     */
    data class ImportItemResult(
        val item: ImportBatchItem,
        val outcome: ImportBatchItemOutcome,
    ) : P503UiEvent

    /**
     * The paused batch's explicit continue: the host dispatches it and then runs the loop
     * continuation over the still-undispatched items (同授权快照内， 复用同次 LedgerClock 取样与既有
     * requestId； 已核对项不重复派发). Effect only on ImportBatchSubmitting: with no undispatched item
     * left the state leaves to OverviewEmpty(IMPORT) with the result summary (Unknown items keep
     * their check entries there); otherwise the pause flag clears and the run continues.
     * Absorbed everywhere else.
     */
    data object ResumeImportBatchDispatch : P503UiEvent

    /**
     * The paused batch's explicit abandon (义务③： 授权快照解散， 剩余项即普通待确认清单项——无隐藏
     * 中间 UI 态). Effect only on ImportBatchSubmitting: straight to OverviewEmpty(IMPORT) with the
     * completed items' result summary retained (未派发项持久状态保持 pending_confirmation， 可再
     * 授权——新授权 = 新意图、新 requestId 与新时钟取样). Absorbed everywhere else.
     */
    data object AbandonImportBatch : P503UiEvent

    /**
     * The 核对 intent for one Unknown item (Q10.2): the host runs the equivalent replay (同
     * requestId + 等价 snapshot, the spine's claim-gated resolveConfirm) — the reducer state is
     * unchanged (不切态； the coordinator test pins the host action). The check target lives in the
     * submitting snapshot or in the overview's retained result summary (核对入口在 IMPORT 结果摘要
     * 内). Absorbed everywhere else.
     */
    data class ImportUnknownItemCheck(
        val candidateId: com.unifiedledger.application.ImportCandidateId,
    ) : P503UiEvent

    /**
     * The replay verdict of one Unknown item ([item] identifies the checked item — more than one
     * Unknown can accumulate across pauses, so the result must name its target; the spec left the
     * payload shape open). Effect on ImportBatchSubmitting (更新该项； 仅全部项终态后可离开) and on
     * OverviewEmpty (the summary item's outcome updates in place). Absorbed everywhere else.
     */
    data class ImportUnknownItemCheckResult(
        val item: ImportBatchItem,
        val outcome: ImportUnknownCheckOutcome,
    ) : P503UiEvent

    /**
     * D-376 batch 2: the host's bounded preview prefill landing. [inputRef] names the session the
     * prefill was computed for (null = the whole-ledger view), and [drafts] are the candidate-keyed
     * forms the pure projection produced. Effect only on OverviewEmpty's IMPORT view: a candidate
     * the user has explicitly touched keeps its own draft untouched; every other candidate adopts
     * the event's form. Absorbed everywhere else (the batch snapshot in particular never accepts a
     * prefill landing — an authorized run reads only its frozen draft).
     */
    data class ApplyImportPreviewPrefill(
        val inputRef: String?,
        val drafts: Map<com.unifiedledger.application.ImportCandidateId, ImportDecisionDraft>,
    ) : P503UiEvent

    // ---- D-376 batch 3A: the HIG three-step import events ----
    // Every event below is a pure OverviewEmpty transition; the central guard in P503Reducer
    // absorbs the whole family in every other state, so no pre-existing combination becomes an
    // ISE. Host effects (session page re-read, mapping writes, prefill, month read) stay in
    // P503App.

    /**
     * The HIG 「只看支出/收入」 toggle. Updates the flag, prunes
     * [P503AppState.OverviewEmpty.importReview] selection to the included kinds (the user's
     * touched-id memory is preserved) and lets the host re-read the session page with the same
     * projection. Absorbed outside OverviewEmpty.
     */
    data class ToggleImportOnlyExpenseAndIncome(
        val enabled: Boolean,
    ) : P503UiEvent

    /** The HIG step transition (ENTRY -> ACCOUNT_LINK -> PREVIEW and the Back edges). */
    data class SetHigImportStage(
        val stage: HigImportStage,
    ) : P503UiEvent

    /**
     * D-376 batch 3A (review B3): starts a NEW HIG intake session. The host dispatches it at the
     * top of `startHigImportSteps(inputRef, formatId)` BEFORE loading the account links, so the
     * second import in one process replaces — never inherits — the first one's session scope:
     * [inputRef] becomes the tracked scope, the scope epoch advances (stale pages are dropped)
     * and every per-session HIG field is cleared. [formatId] is the session's REAL format used by
     * all account-mapping writes.
     */
    data class HigBeginImportSession(
        val inputRef: String,
        val formatId: String,
    ) : P503UiEvent

    /**
     * The session's account-link summaries landed. [inputRef] identifies the read session; a
     * landing for a different session is absorbed. Clears the loading marker.
     *
     * Review B1/B3: [loadFailed] distinguishes a failed read from a genuine empty session (so the
     * step can show 重试), and [formatId] threads the session's real format so it never has to be
     * derived from the page-1 rows.
     */
    data class HigAccountLinksLoaded(
        val inputRef: String,
        val links: List<ImportAccountLinkSummary>,
        val formatId: String? = null,
        val loadFailed: Boolean = false,
        /** A1: rows without any payment-method link key that still need a funding account. */
        val unlinkedRowCount: Int = 0,
    ) : P503UiEvent

    /**
     * Maps one source account-link key to a local account in the in-memory step. The host
     * persists the mapping for the session format; the reducer never writes.
     */
    data class HigLinkAccountKeyToLocal(
        val accountLinkKey: String,
        val accountId: AccountId,
    ) : P503UiEvent

    /**
     * Opens the shared `CreateAccount` catalog form for [accountLinkKey] and remembers the key
     * so the accepted receipt can map the created account back (the same dialog reducer outcome
     * as `OpenAccountCreateDialog`).
     */
    data class HigPrepareAccountCreateForLink(
        val accountLinkKey: String,
    ) : P503UiEvent

    /**
     * 下一步 from the account-link step: the host saves the mapping batch and runs the bounded
     * preview prefill; the reducer advances to PREVIEW.
     */
    data object HigProceedFromAccountLinks : P503UiEvent

    /**
     * One inline category decision on the HIG preview. The reducer updates the in-session draft
     * (so the row selection and summary stay coherent); the host persists the draft and the
     * merchant/category memory for this explicit user choice.
     */
    data class HigInlineUpdateCategory(
        val candidateId: ImportCandidateId,
        val categoryId: CategoryId,
    ) : P503UiEvent

    /**
     * A1: one inline funding-account choice on the HIG preview/confirm steps. The reducer updates
     * the current session's decision draft only — it never writes import_payment_account_mapping.
     */
    data class HigInlineUpdateFundingAccount(
        val candidateId: ImportCandidateId,
        val accountId: AccountId,
    ) : P503UiEvent

    /**
     * A1: 按真实槽位更新一条候选的会话草稿账户（资金/信用/转出/转入/资产腿）。
     * 只改会话草稿，不触碰永久账户映射表。
     */
    data class HigInlineUpdateImportAccount(
        val candidateId: ImportCandidateId,
        val slot: com.unifiedledger.ui.ImportAccountSlot,
        val accountId: AccountId,
    ) : P503UiEvent

    /** A1: 按槽位批量更新一组候选的会话草稿账户（草稿写入目标由槽位决定）。 */
    data class HigBulkUpdateImportAccount(
        val candidateIds: Set<ImportCandidateId>,
        val slot: com.unifiedledger.ui.ImportAccountSlot,
        val accountId: AccountId,
    ) : P503UiEvent

    /** A1: 按方向隔离后的候选集合批量写分类（只改会话草稿）。 */
    data class HigBulkUpdateCategory(
        val candidateIds: Set<ImportCandidateId>,
        val categoryId: CategoryId,
    ) : P503UiEvent

    /**
     * A1: one account chosen for a set of session candidates (Step 1's unlinked group, Step 2's
     * unlinked rows, Step 3's missing-funding rows). Drafts only, same guarantee as
     * [HigInlineUpdateFundingAccount].
     */
    data class HigBulkUpdateFundingAccount(
        val candidateIds: Set<ImportCandidateId>,
        val accountId: AccountId,
    ) : P503UiEvent

    /**
     * Selects (or deselects) every currently loaded selectable/pre-appendable candidate. Only
     * the rows already on screen are affected; hidden pages are never assumed selected.
     */
    data class HigSelectAllImportCandidates(
        val selectAll: Boolean,
    ) : P503UiEvent

    /** A1: 用户请求「加载并导入全部」— 开始把当前筛选下剩余页拉完。 */
    data object HigRequestImportAll : P503UiEvent

    /** A1: 拉取全部过程中的进度（每次落页更新一次）。 */
    data class HigImportAllProgress(
        val loadedCount: Int,
        val totalCount: Int?,
        /** A1: 本轮全量拉取所属的会话范围轮次；null 表示调用方未跟踪轮次，旧轮次进度事件按此忽略。 */
        val scopeEpoch: Long? = null,
    ) : P503UiEvent

    /**
     * A1: 当前筛选下全部剩余页已拉回。成功时以完整 rows 替换并全选可导入行；
     * 失败时保留当前 rows 并给出可重试提示。
     */
    data class HigImportAllPagesLanded(
        val rows: List<com.unifiedledger.application.ImportReviewRow>,
        val nextAfterCandidateId: String?,
        val totalCount: Int? = null,
        val scope: ImportReviewScope? = null,
        val scopeEpoch: Long? = null,
        val loadFailed: Boolean = false,
        /** A1: 已触达单次全量加载上限，停止自动翻页并放行当前已加载明细。 */
        val capReached: Boolean = false,
    ) : P503UiEvent

    /** A1: Step 2/3 的「＋ 新建账户」预置槽位账户类型并记住回填目标。 */
    data class HigPrepareAccountCreateForImport(
        val slot: com.unifiedledger.ui.ImportAccountSlot,
        val candidateIds: Set<ImportCandidateId>,
    ) : P503UiEvent

    /** A1: 新建账户成功后一次性回填待补槽位并清空预置意图。 */
    data class HigImportAccountCreated(
        val accountId: AccountId,
        /** A1: 新建账户的实际类型，用于与预置槽位类型做防御性校验。 */
        val accountKind: AccountKind? = null,
    ) : P503UiEvent

    /**
     * 「查看已导入月份」 from the completion summary: moves the shared month cursor to [month]
     * (`YYYY-MM`) when it is inside the selectable domain and leaves the import surface. The
     * reducer clears the completion; the host re-requests the monthly payload.
     */
    data class HigViewImportedMonthFromCompletion(
        val month: String,
    ) : P503UiEvent

    /** Dismisses the completion summary and returns to the PREVIEW step. */
    data object DismissHigImportCompletion : P503UiEvent

    /**
     * D-376 batch 3A: the latest import month's bounded read landed. Null is a genuine "no
     * imported transaction"; the host dispatches this only for a wired port on a current graph.
     */
    data class ImportLatestMonthLanded(
        val month: String?,
    ) : P503UiEvent

    // ---- P7-05 correction/void/recycle-bin events (D-156; spec sections 3.5/4.4) ----
    // Discipline: every new event has its designed effect only in its designed state, is absorbed
    // in every other state and never throws anywhere (table 6.2a); every pre-existing unlisted
    // combination stays ISE (G-B). These events only define P7-05 transitions.

    /**
     * Opens the correction surface from the read-only detail (DP-12: 仅详情入口). [origin] is the
     * host-resolved old-value snapshot carrying the CAS token; the detail's overview is preserved
     * as the back-target. Effect only on TransactionDetail; absorbed everywhere else.
     */
    data class OpenTransactionEdit(
        val origin: TransactionEditOrigin,
    ) : P503UiEvent

    /**
     * One typed correction-form field write (pure draft). Effect only on TransactionEdit;
     * absorbed everywhere else.
     */
    data class UpdateTransactionCorrectionField(
        val update: TransactionCorrectionFieldUpdate,
    ) : P503UiEvent

    /**
     * Requests the pure field-by-field difference preview (spec section 4.4). The reducer writes
     * [TransactionEdit.preview] from the carried origin and draft; the preview is a display-only
     * read and never a commit permission. Effect only on TransactionEdit; absorbed everywhere else.
     */
    data object PreviewTransactionEdit : P503UiEvent

    /**
     * The explicit confirm of a correction. [requestId] is host-minted for this intent (the
     * reducer is IO-free and randomness-free — the `AuthorizeImportBatch` precedent). Effect only
     * on TransactionEdit: sets the per-operation submitting marker; an already-submitting surface
     * absorbs a duplicate confirm (提交中不重入). Absorbed everywhere else.
     */
    data class ConfirmTransactionEdit(
        val requestId: RequestId,
    ) : P503UiEvent

    /**
     * The correction commit result (the real [com.unifiedledger.application.CorrectTransactionVersionResult]
     * family, including the distinct `StaleCurrentVersion` surface — never folded into `Rejected`).
     * Effect only on TransactionEdit: a determinate success leaves to the preserved overview with
     * the authoritative refresh to follow; a typed rejection surfaces its code; a stale CAS
     * surfaces the stale notice; an identity conflict surfaces the conflict notice; an unknown
     * commit enters the `UnknownCommit` discipline's check surface. Absorbed everywhere else.
     */
    data class TransactionEditResult(
        val result: com.unifiedledger.application.CorrectTransactionVersionResult,
    ) : P503UiEvent

    /**
     * Opens the transfer correction surface from the read-only detail (D-228; DP-12 keeps the detail
     * the only entrance). [origin] is the host-resolved transfer-shaped old-value snapshot carrying
     * the CAS token; the detail's overview is preserved as the back-target. A close relative of
     * [OpenTransactionEdit], but its own event because the two surfaces carry different origin shapes
     * and must never seed each other's draft. Effect only on TransactionDetail; absorbed everywhere
     * else.
     */
    data class OpenTransferEdit(
        val origin: TransferCorrectionOrigin,
    ) : P503UiEvent

    /**
     * One typed write of the transfer correction form's seven frozen fields (pure draft). Its own
     * event rather than a [TransactionCorrectionFieldUpdate] variant: the ordinary sealed payload has
     * no representation for a destination account or a fee, and teaching it one would leave the
     * ordinary surface holding a write it can never apply. Effect only on TransferEdit; absorbed
     * everywhere else.
     */
    data class UpdateTransferCorrectionField(
        val update: TransferCorrectionFieldUpdate,
    ) : P503UiEvent

    // ---- D-372 batch 4 (recovery §14-15) route-replacement events ----
    // A self-contained family with its own top-level state: it deliberately shares no event, request
    // or result type with the P7-05 correction/void family or the batch-2c route append, so the two
    // write models can never be confused. Each event has its designed effect only in its designed
    // state and is absorbed in every other state (the central-guard discipline, table 6.2a).

    /**
     * D-372 batch 4: the READ-ONLY route-replacement preview (and the transfer target options read
     * in the SAME operation lease) landing on the open detail. [transactionId] is the guard: a
     * landing for another transaction, a non-Success detail, or any other state is absorbed whole,
     * so a late/stale preview can never attach to the wrong detail.
     *
     * A `null` [preview] is the honest "nothing is offered" answer (not import-created, not one of
     * the two approved shapes, or the read could not PROVE eligibility). It renders no entry and is
     * never presented as "no eligible target account". This event carries DISPLAY data only: it is
     * never commit permission.
     */
    data class RouteReplacementPreviewLanded(
        val transactionId: TransactionId,
        val preview: com.unifiedledger.application.ImportRouteReplacementPreview? = null,
        val targetOptions: RouteReplacementTargetOptions = RouteReplacementTargetOptions.Unavailable,
        /** The ledger generation the read ran on (null = no preview read / unwired). */
        val graphGeneration: Generation? = null,
    ) : P503UiEvent

    /**
     * Opens the route-replacement surface from a HOME-entered transaction detail (the detail's own
     * read-only payload already carries the preview and the target options, so no payload rides this
     * event). [surfaceToken] is the host-minted monotonic identity of THIS page instance; every later
     * asynchronous result carries it, so a stale result can never mutate another replacement.
     * Effect only on TransactionDetail with an available preview; absorbed everywhere else.
     */
    data class OpenRouteReplacement(
        val surfaceToken: Long,
        /** The generation the preview was read on; the submit must run on exactly this graph. */
        val graphGeneration: Generation? = null,
    ) : P503UiEvent

    /** Closes the route-replacement surface back to the exact preserved overview. Effect only on
     * RouteReplacement; absorbed everywhere else. */
    data object CloseRouteReplacement : P503UiEvent

    /**
     * One user choice of the transfer shape's OTHER endpoint (the observed leg is fixed by the
     * preview). Effect only on RouteReplacement's transfer offer; absorbed everywhere else.
     */
    data class SelectRouteReplacementDestinationAccount(
        val accountId: com.unifiedledger.domain.AccountId,
    ) : P503UiEvent

    /**
     * One user choice of the linked-refund shape's original expense (the arrival leg is fixed by the
     * preview). Effect only on RouteReplacement's linked-refund offer; absorbed everywhere else.
     */
    data class SelectRouteReplacementOriginal(
        val transactionId: TransactionId,
    ) : P503UiEvent

    /**
     * The transfer target-options projection, read only AFTER the explicit transfer surface open
     * (the HOME detail preview read never touches the catalog projection). Bound to the surface
     * instance like every other asynchronous outcome; the reducer applies it only to the matching
     * page. [options] may be [RouteReplacementTargetOptions.Loaded] (with a possibly empty account
     * list) or [RouteReplacementTargetOptions.Unavailable].
     */
    data class RouteReplacementTargetOptionsLanded(
        val transactionId: TransactionId,
        val surfaceToken: Long,
        val options: RouteReplacementTargetOptions,
        /** The read epoch this answer belongs to; an older epoch is dropped by the reducer. */
        val readEpoch: Long = 0L,
    ) : P503UiEvent

    /**
     * Asks for the NEXT bounded page of the refundable-original candidates. Effect only on a
     * RouteReplacement offering the linked-refund shape; a request while a page is in flight is
     * absorbed (single flight).
     */
    data object RequestRouteReplacementRefundCandidatesMore : P503UiEvent

    /**
     * One landed candidate page, bound to the surface instance it was read for: [transactionId] +
     * [surfaceToken] must still match the open page, a late page from another replacement is
     * absorbed. [rows] is the RAW page the port returned (the same-currency / remaining-capacity
     * filter is a display rule), [pageOffset] is the RAW row offset consumed by this read, and
     * [hasMore] is the read's own lookahead answer. [unavailable] is a typed read failure: the
     * reducer keeps the already-loaded rows and surfaces the retryable failure, never an empty page.
     */
    data class RouteReplacementRefundCandidatesLanded(
        val transactionId: TransactionId,
        val surfaceToken: Long,
        val rows: List<com.unifiedledger.application.ManualRefundCandidate>,
        val pageOffset: Int,
        val hasMore: Boolean,
        val unavailable: Boolean = false,
        /** The read epoch this page belongs to; an older epoch is dropped by the reducer. */
        val readEpoch: Long = 0L,
    ) : P503UiEvent

    /**
     * The user's explicit confirmation of ONE replacement. [requestId] is minted by the HOST for
     * this one intent (a single UUIDv7; never re-minted, never reused across intents) and freezes
     * the request identity. Effect only on RouteReplacement: an already-submitting surface absorbs a
     * duplicate confirm (提交中不重入), and the frozen request id stays untouched until the result
     * lands.
     */
    data class ConfirmRouteReplacement(
        val requestId: com.unifiedledger.application.ImportRequestId,
    ) : P503UiEvent

    /**
     * The commit's typed result ([com.unifiedledger.application.ImportRouteReplacementResult]),
     * stamped with the surface instance it belongs to. Effect only on the matching RouteReplacement.
     * A determinate success records the receipt and awaits the host's success re-read; a typed
     * rejection keeps the surface with its safe code (a stale code additionally marks the preview
     * stale); an identity conflict is terminal. A lost commit dispatches
     * [RouteReplacementCommitUnresolved] instead — no result, the same request.
     */
    data class RouteReplacementResult(
        val transactionId: TransactionId,
        val surfaceToken: Long,
        val result: com.unifiedledger.application.ImportRouteReplacementResult,
    ) : P503UiEvent

    /**
     * The submitted command's outcome could not be proven (`Absent`/`Unavailable` after a lost
     * commit). Effect only on the matching RouteReplacement: the surface keeps its request, its
     * submitting marker and — uniquely for this state — enables the manual re-check. A still-pending
     * submit (`submitting` without this event) is NOT checkable.
     */
    data class RouteReplacementCommitUnresolved(
        val transactionId: TransactionId,
        val surfaceToken: Long,
    ) : P503UiEvent

    /**
     * The ledger generation captured at the explicit confirm is no longer the leased one: NOTHING
     * was submitted. Effect only on the matching RouteReplacement: the stale preview must be re-read
     * and confirmed again; the frozen request is discarded. It is REFUSED once the submit is Unknown
     * (a lost write must never be cleared by a pre-write conclusion).
     */
    data class RouteReplacementLostGeneration(
        val transactionId: TransactionId,
        val surfaceToken: Long,
    ) : P503UiEvent

    /**
     * A PROVEN no-write outcome: the runtime refused the lease, so the command never ran. Effect only
     * on the matching RouteReplacement: the submitting marker clears WITHOUT claiming Unknown (the
     * outcome is known: nothing was sent), the request id is cleared, the frozen request is released
     * and a new explicit confirmation is permitted.
     */
    data class RouteReplacementCommitNotSent(
        val transactionId: TransactionId,
        val surfaceToken: Long,
    ) : P503UiEvent

    /**
     * D-372 batch 4: the success re-read performed under a NEW lease in the SAME generation. It
     * lands the complete fresh detail payload (detail + annotation history + version history +
     * preview + target options) as ONE state transition, so the user returns to a detail whose
     * current version, history and effective surface are read AFTER the replacement. The event is
     * id-guarded by [transactionId].
     */
    data class RouteReplacementReadbackLanded(
        val transactionId: TransactionId,
        val surfaceToken: Long,
        val detail: com.unifiedledger.application.TransactionDetailResult,
        val annotationHistory: List<com.unifiedledger.application.TransactionAnnotationHistoryEntry>? = null,
        val versionHistory: com.unifiedledger.application.TransactionVersionHistoryResult? = null,
        val preview: com.unifiedledger.application.ImportRouteReplacementPreview? = null,
        val targetOptions: RouteReplacementTargetOptions = RouteReplacementTargetOptions.Unavailable,
        /**
         * The generation the verified read-back ran on. It becomes the fresh detail's captured
         * preview generation, so a preview carried by the read-back is confirmable on the same graph.
         */
        val graphGeneration: Generation? = null,
    ) : P503UiEvent

    /**
     * The success re-read failed (or the runtime is no longer on the same generation). Effect only
     * on RouteReplacement: the surface KEEPS the frozen request and the receipt, disables a second
     * commit and shows the read-only check state. Never an automatic retry and never a silent
     * return to a stale detail.
     */
    data class RouteReplacementReadbackFailed(
        val transactionId: TransactionId,
        val surfaceToken: Long,
    ) : P503UiEvent

    /**
     * D-372 batch 4: the manual lost-commit re-check (the `RetryP705CommitStatusCheck` twin, on this
     * surface's OWN flag and request). A REQUEST is the default [RouteReplacementCheckOutcome.NONE]
     * dispatch and mutates nothing; the host then re-reads the stored command binding against the
     * frozen request and dispatches this event with the still-unknown outcome when the resolver
     * answers `Absent`/`Unavailable`. It never auto-retries, never mints a new requestId and never
     * reuses the old one for a new attempt.
     */
    data class RetryRouteReplacementStatusCheck(
        val transactionId: TransactionId,
        val surfaceToken: Long,
        val outcome: RouteReplacementCheckOutcome = RouteReplacementCheckOutcome.NONE,
    ) : P503UiEvent

    /**
     * D-372 batch 4: the explicit preview re-read offered after a typed STALE rejection (or at the
     * user's own request). It DISCARDS the old frozen request and the old target: nothing about the
     * previous attempt survives, so the user must explicitly confirm again to mint a NEW request id
     * against the refreshed snapshot. A `null` [preview] means the re-read no longer proves an
     * approved replacement: the surface keeps its place, says so and keeps confirm disabled.
     */
    data class RouteReplacementPreviewRefreshed(
        val transactionId: TransactionId,
        val surfaceToken: Long,
        val preview: com.unifiedledger.application.ImportRouteReplacementPreview?,
        val targetOptions: RouteReplacementTargetOptions = RouteReplacementTargetOptions.Unavailable,
        val refundCandidates: RouteReplacementRefundCandidatePage = RouteReplacementRefundCandidatePage(),
        /** The read epoch this refreshed preview belongs to; an older epoch is dropped. */
        val readEpoch: Long = 0L,
    ) : P503UiEvent

    // ---- P7-08 08.B-2 annotation-edit events (D-221 §8 open item R-221-1; spec section 4.4) ----
    // Same discipline as the P7-05 family above: each has its designed effect only in its designed
    // state, is absorbed in every other state and never throws (table 6.2a).

    /**
     * Opens the annotation-edit surface from the read-only detail (spec section 4.4: the edit entry
     * lives on the transaction detail / edit face). [intent] carries the host-resolved CAS tokens —
     * the target's current annotation revision (sentinel 0 == no annotation) and current financial
     * version — read inside the same lease as the detail, plus the currently selected tags/merchant
     * as the starting point. The detail's overview is preserved as the back-target. Effect only on
     * TransactionDetail; absorbed everywhere else.
     */
    data class OpenTransactionAnnotationEdit(
        val intent: TransactionAnnotationEditIntent,
    ) : P503UiEvent

    /**
     * Replaces the pending tag selection of the annotation-edit surface (pure draft; nothing is
     * committed until the explicit confirm). Effect only on TransactionAnnotationEdit; absorbed
     * everywhere else.
     */
    data class UpdateAnnotationTagSelection(
        val tagIds: Set<TagId>,
    ) : P503UiEvent

    /** Sets the pending merchant (null clears) of the annotation-edit surface. Effect only on TransactionAnnotationEdit. */
    data class UpdateAnnotationMerchant(
        val merchantId: MerchantId?,
    ) : P503UiEvent

    /**
     * The explicit confirm of an annotation edit. Carries no payload: the request id is minted by
     * the host INSIDE the commit lease (the annotation command owns its own id source, spec section
     * 3.1), so the reducer only flips the submitting marker — an already-submitting surface absorbs
     * a duplicate confirm. Absorbed everywhere else.
     */
    data object ConfirmTransactionAnnotationEdit : P503UiEvent

    /**
     * The surfaced four-state outcome of one annotation edit. Effect only on
     * TransactionAnnotationEdit: accepted/no-change record the new revision and clear the pending
     * marker; rejected/conflict surface the stable failure literal and clear the pending marker.
     * Never silently swallowed. Absorbed everywhere else.
     */
    data class TransactionAnnotationEditResult(
        val outcome: TransactionAnnotationEditOutcome,
    ) : P503UiEvent

    /**
     * P7-08 08.D (spec section 3.5): the read-only annotation history the host read under the SAME
     * lease as the detail, landing on the matching open detail (spec 3.5 分开显示: the history is a
     * read-only block inside the detail, never an entry on the financial-version timeline). A
     * mismatched transaction id is a stale landing and is absorbed whole. Absorbed in every state
     * other than the matching TransactionDetail (the central-guard discipline — a late/stale
     * dispatch can never reach `unhandled`).
     */
    data class TransactionAnnotationHistoryLanded(
        val transactionId: TransactionId,
        val entries: List<TransactionAnnotationHistoryEntry>,
    ) : P503UiEvent

    /**
     * Opens the void confirmation page from the read-only detail (DP-12). [transactionId] names
     * the target; the detail's overview is preserved. The merged void/restore family carries no
     * version CAS (the fact sequence guards it, DP-8), so no `currentVersionId` payload is carried.
     * Effect only on TransactionDetail; absorbed everywhere else.
     */
    data class OpenVoidConfirm(
        val transactionId: TransactionId,
    ) : P503UiEvent

    /**
     * One typed void-reason field write (DP-11: mandatory typed code + optional bounded note).
     * Effect only on VoidConfirm; absorbed everywhere else.
     */
    data class UpdateVoidReasonField(
        val update: VoidReasonFieldUpdate,
    ) : P503UiEvent

    /**
     * The explicit confirm of a void. [requestId] is host-minted for this intent. Effect only on
     * VoidConfirm: sets the per-operation submitting marker (a duplicate confirm is absorbed,
     * 提交中不重入). Absorbed everywhere else.
     */
    data class ConfirmVoid(
        val requestId: RequestId,
    ) : P503UiEvent

    /**
     * The void commit result (the real [com.unifiedledger.application.VoidTransactionResult]
     * family). Effect only on VoidConfirm: a determinate success leaves to the preserved overview
     * (the authoritative refresh follows); a typed rejection surfaces its code; an identity
     * conflict surfaces the conflict notice; an unknown commit enters the check surface.
     * Absorbed everywhere else.
     */
    data class TransactionVoidResult(
        val result: com.unifiedledger.application.VoidTransactionResult,
    ) : P503UiEvent

    /**
     * Opens the recycle bin (the entry affordance lives on the effective surfaces). [result] is
     * the host-resolved read projection. Effect only on OverviewEmpty and TransactionDetail (the
     * bin returns to the preserved overview); absorbed everywhere else.
     */
    data class OpenRecycleBin(
        val result: com.unifiedledger.application.RecycleBinResult,
    ) : P503UiEvent

    /**
     * Refreshes the recycle-bin list (the host re-reads and dispatches the fresh projection).
     * Effect only on RecycleBin; absorbed everywhere else.
     */
    data class RecycleBinResult(
        val result: com.unifiedledger.application.RecycleBinResult,
    ) : P503UiEvent

    /** Closes the recycle bin back to the exact preserved overview. Effect only on RecycleBin. */
    data object CloseRecycleBin : P503UiEvent

    /**
     * Opens the nested restore confirmation for one bin row. [transactionId] names the target; the
     * bin's rows stay. Effect only on RecycleBin; absorbed everywhere else.
     */
    data class OpenRestoreConfirm(
        val transactionId: TransactionId,
    ) : P503UiEvent

    /**
     * One typed restore-reason field write (DP-11: the reason is mandatory for a restore too).
     * Effect only on RecycleBin's nested restore sub-state; absorbed everywhere else.
     */
    data class UpdateRestoreReasonField(
        val update: VoidReasonFieldUpdate,
    ) : P503UiEvent

    /**
     * The explicit confirm of a restore. [requestId] is host-minted for this intent. Effect only
     * on RecycleBin's nested restore sub-state: sets the per-operation submitting marker (a
     * duplicate confirm is absorbed). Absorbed everywhere else.
     */
    data class ConfirmRestore(
        val requestId: RequestId,
    ) : P503UiEvent

    /**
     * The restore commit result (the merged void/restore [com.unifiedledger.application.VoidTransactionResult]
     * family). Effect only on RecycleBin's nested restore sub-state: a determinate success closes
     * the sub-state and returns to the preserved overview (the authoritative refresh follows); a
     * typed rejection surfaces its code and keeps the bin; an identity conflict surfaces the
     * conflict notice; an unknown commit enters the check surface. Absorbed everywhere else.
     */
    data class TransactionRestoreResult(
        val result: com.unifiedledger.application.VoidTransactionResult,
    ) : P503UiEvent

    /** Closes the nested restore confirmation back to the bin list (zero writes). Effect only on RecycleBin. */
    data object CloseRestoreConfirm : P503UiEvent

    /**
     * P7-05 (V-19; D-173): the manual re-check of a lost correction/void/restore commit — the
     * P7-02 `RetryCommitStatusCheck` AFFORDANCE/INTENT adapted to the three P7-05 surfaces. The host
     * runs the read-only snapshot-aware resolve against the RETAINED request snapshot it captured at
     * confirm time (never the live draft, which stays editable while submitting) and dispatches the
     * EXISTING result event on a determinate hit or a conflict. The resolver's `Absent`/`Unavailable`
     * outcomes map to no result event, so the host re-dispatches THIS event carrying that
     * [outcome] and the surface records the still-unknown marker while staying re-checkable.
     *
     * A re-check REQUEST is the default [P705CommitCheckOutcome.NONE] dispatch: it never mutates the
     * surface (the P7-02 precedent — the instance is left untouched so the host's single-flight guard
     * is not disturbed, 不切态). It never auto-retries and never mints a new requestId.
     *
     * The absorption shape deliberately DIFFERS from P7-02's: that event is not listed in
     * `Ready`/`OverviewEmpty` (it reaches `unhandled` → ISE there), whereas this one is absorbed in
     * every state (including `Ready`/`OverviewEmpty`) — a safer, state-preserving choice that a
     * late/stale dispatch can never turn into an ISE.
     */
    data class RetryP705CommitStatusCheck(
        val outcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
    ) : P503UiEvent

    // ---- async result events ----
    data class InitialLoadResult(
        val currentState: LedgerCurrentState,
        /**
         * P7-02.D E-4: the persisted pin set the host read from the EntryPreferenceStore at
         * startup, so pins survive an app restart. Backward compatible default.
         */
        val pinnedTargets: Set<EntryPinTarget> = emptySet(),
    ) : P503UiEvent

    data object InitialLoadFailed : P503UiEvent

    data class SubmissionResult(
        val result: ManualEntrySubmissionResult,
    ) : P503UiEvent {
        /** Source compatibility with pre-P7-02 expense-only call sites. */
        constructor(result: ManualExpenseSubmissionResult) : this(ManualEntrySubmissionResult.Expense(result))

        constructor(result: ManualIncomeSubmissionResult) : this(ManualEntrySubmissionResult.Income(result))
    }

    /** Async result of one unknown-commit status check (P5-04.3); frozen four-outcome union. */
    data class CommitStatusResolved(
        val resolution: ManualEntryCommitResolution,
    ) : P503UiEvent {
        /** Source compatibility with pre-P7-02 expense-only call sites. */
        constructor(resolution: ManualExpenseCommitResolution) : this(ManualEntryCommitResolution.Expense(resolution))

        constructor(resolution: ManualIncomeCommitResolution) : this(ManualEntryCommitResolution.Income(resolution))
    }

    data class RefreshResult(
        val currentState: LedgerCurrentState,
        /**
         * P7-02.A E-2 (G-C): the host injects the retained intent it captured before submission
         * on the authoritative refresh that follows one determinate success
         * (Created/NoChange/Recovered). Backward compatible; `null` for ordinary refreshes.
         */
        val retainedIntent: RetainedEntryIntent? = null,
        /**
         * P7-02.D E-4: the host's current pin mirror, carried on the refreshes that build a
         * fresh overview (success result / READ retry). A-02 FIX-PIN-4: `null` keeps the pin set
         * the reduced state already carries (the ordinary overview refresh self-heals from the
         * host mirror only when the host supplies one), so a refresh can never silently empty a
         * pin set it did not read.
         */
        val pinnedTargets: Set<EntryPinTarget>? = null,
    ) : P503UiEvent

    data class RefreshFailed(
        /** True when the final read result is [com.unifiedledger.application.LedgerCurrentStateResult.InvalidState]. */
        val inconsistentState: Boolean = false,
    ) : P503UiEvent

    // ---- P7-06 06.B backup export events (D-177; spec sections 3/6) ----

    /**
     * Opens the backup-export surface from the HOME overview entry affordance. Effect only on
     * OverviewEmpty; absorbed everywhere else. The host offers the affordance only when the export
     * use case is wired, so this event never renders a dead button.
     */
    data object OpenBackupExport : P503UiEvent

    /**
     * One password-field write. [password] stays in memory only (never persisted, logged or put in
     * any diagnostic). Effect only on BackupExport; absorbed everywhere else.
     */
    data class UpdateBackupPassword(
        val password: String,
    ) : P503UiEvent

    /**
     * The explicit export request. The host runs the export off the UI thread (spec section 5) and
     * the reducer sets the per-operation `running` marker (a duplicate confirm is absorbed,
     * 提交中不重入). Effect only on BackupExport; absorbed everywhere else.
     */
    data object ConfirmBackupExport : P503UiEvent

    /**
     * The landed export result ([BackupExportResult]): Succeeded/Failed keep the surface with a
     * typed outcome banner; Cancelled clears the marker and leaves the surface re-runnable.
     * Effect only on BackupExport; absorbed everywhere else.
     */
    data class BackupExportResultLanded(
        val result: BackupExportResult,
    ) : P503UiEvent

    /**
     * Closes the export surface back to the exact preserved overview. Effect only on BackupExport;
     * a running export absorbs the close (提交中不得离开, the P7-05 Submitting discipline).
     */
    data object CloseBackupExport : P503UiEvent

    // ---- P8-05 批 b readable export events (D-331 spec sections 4 批 b / D-E8-D-E10; V-7) ----

    /**
     * Opens the readable-export surface from the drawer's 导出账目 row (D-E8). Effect on
     * OverviewEmpty; absorbed everywhere else. The host offers the row only when the
     * readable-export surface is wired ([LedgerSurfaces.readableExport]), so this event never
     * renders a dead row.
     */
    data object OpenReadableExport : P503UiEvent

    /**
     * The explicit export request. The host resolves the composition wiring BEFORE dispatching
     * (an unwired surface never dispatches), runs the export off the UI thread, and the reducer
     * sets the per-operation `running` marker (a duplicate start is absorbed, 提交中不重入).
     * Effect only on ReadableExport; absorbed everywhere else.
     */
    data object ConfirmReadableExport : P503UiEvent

    /**
     * D-E9's counting progress landing: exported so far and the exact total. The values carry no
     * secret (pure counters). Effect only on ReadableExport; absorbed everywhere else.
     */
    data class ReadableExportProgressLanded(
        val exportedRows: Long,
        val totalRows: Int,
    ) : P503UiEvent

    /**
     * The user's cooperative cancel request on a running export (D-E10's signal-triggered
     * Cancelled at the next page boundary). Records the request so the affordance goes honest
     * (已请求取消) while the walk drains; a landing then clears the marker with the surface.
     * Effect only on ReadableExport; absorbed everywhere else.
     */
    data object RequestReadableExportCancel : P503UiEvent

    /**
     * The landed export result ([ReadableLedgerExportResult]): Succeeded/Failed keep the surface
     * with a typed outcome banner; Cancelled keeps it re-runnable. Effect only on ReadableExport;
     * absorbed everywhere else.
     */
    data class ReadableExportResultLanded(
        val result: ReadableLedgerExportResult,
    ) : P503UiEvent

    /**
     * Closes the readable-export surface back to the exact preserved overview. Effect only on
     * ReadableExport; a running export absorbs the close (提交中不得离开).
     */
    data object CloseReadableExport : P503UiEvent

    // ---- P7-06 06.D restore confirm & switch events (D-182; spec sections 3/5.5/6) ----

    /**
     * Opens the restore surface. P8-00 b2 (2026-11-08 user ruling; entry migration off the HOME
     * overview): the designed states are OverviewEmpty (the drawer row route, kept so the family
     * shape stays stable) AND BackupExport — the drawer's 备份与恢复 row opens the export face as
     * the restore CARRIER, and this event issued on it opens the restore surface directly
     * (carrying the export face's overview, which is the live overview). Absorbed everywhere
     * else. The host offers the affordance only when the restore use cases are wired, so this
     * event never renders a dead button. The restore flow itself (preflight/confirm switch) is
     * untouched — a pure entry migration.
     */
    data object OpenBackupRestore : P503UiEvent

    /**
     * One password-field write on the restore surface. [password] stays in memory only (never
     * persisted, logged or put in any diagnostic). Effect only on BackupRestore; absorbed
     * everywhere else.
     */
    data class UpdateRestorePassword(
        val password: String,
    ) : P503UiEvent

    /**
     * The explicit preflight request (the artifact pick + decryption + validation run). The host
     * runs the preflight OFF the UI thread (container-format spec section 4.8) and the reducer sets
     * the [P503AppState.BackupRestore.runningPreflight] marker (a duplicate confirm is absorbed,
     * 提交中不重入). Effect only on BackupRestore; absorbed everywhere else.
     */
    data object ConfirmRestorePreflight : P503UiEvent

    /**
     * The landed preflight result: a [RestorePreflightResult.PreviewReady] fills the 7-field
     * preview and binds the opaque token; a rejection/cancel keeps the surface with a typed banner
     * and the marker cleared. Effect only on BackupRestore; absorbed everywhere else.
     */
    data class RestorePreflightLanded(
        val result: RestorePreflightResult,
    ) : P503UiEvent

    /**
     * THE explicit replace confirmation (spec section 3: calling confirm IS the user's decision).
     * The host runs the confirm & switch off the UI thread; the reducer sets the
     * [P503AppState.BackupRestore.runningConfirm] marker (提交中不重入). Effect only on
     * BackupRestore; absorbed everywhere else.
     */
    data object ConfirmBackupRestoreSwitch : P503UiEvent

    /**
     * The landed switch result: a [BackupRestoreSwitchResult.Committed] closes the surface back to
     * the preserved overview (the committed closeout — the host then triggers the authoritative
     * refresh); a RolledBack/stale/postponed/aborted result keeps the surface with a typed banner;
     * a [BackupRestoreSwitchResult.RecoveryRequired] is SESSION-TERMINAL and moves the app to
     * [P503AppState.RestoreSessionTerminal] — no business event can continue on that runtime.
     */
    data class RestoreSwitchResultLanded(
        val result: BackupRestoreSwitchResult,
    ) : P503UiEvent

    /**
     * Closes the restore surface back to the exact preserved overview. Effect only on
     * BackupRestore; a running preflight or confirm absorbs the close (提交中不得离开).
     */
    data object CloseBackupRestore : P503UiEvent

    // ---- P7-07 07.D budget events (D-184; spec sections 3.4/4/5) ----

    /**
     * The landed budget-month read ([BudgetMonthViewResult]). Effect only on OverviewEmpty
     * (the analysis tab's budget region consumes it); absorbed everywhere else. A typed
     * failure lands exactly like a success — the region renders the explicit failure copy and
     * never a zero — because the budget region is an ADDITIVE surface whose failure must not
     * displace the whole overview (unlike the monthly card's InfrastructureFailure path).
     */
    data class BudgetMonthLanded(
        val result: BudgetMonthViewResult,
    ) : P503UiEvent

    /**
     * Opens the budget-configuration surface for one scope of the effective month. The host
     * resolves the scope's current authority BEFORE dispatching (revision 0 = unset; closed
     * and the current limit travel with the event). Effect only on OverviewEmpty; absorbed
     * everywhere else. The host offers the affordance only when the budget surface is wired,
     * so this event never renders a dead button.
     */
    data class OpenBudgetConfig(
        val scope: BudgetScope,
        val month: kotlinx.datetime.YearMonth,
        val revision: Long,
        val closed: Boolean,
        val limitMinorUnits: Long?,
    ) : P503UiEvent

    /**
     * One limit-field write on the config surface. Absorbed while submitting (提交中不重入).
     * Effect only on BudgetConfig; absorbed everywhere else.
     */
    data class UpdateBudgetLimitText(
        val text: String,
    ) : P503UiEvent

    /**
     * The explicit save request (calling confirm IS the user's decision; the host gates the
     * draft BEFORE dispatching, so only a valid non-negative parse reaches here). The host
     * runs the 07.B claim-first commit off the UI thread and the reducer sets the
     * [P503AppState.BudgetConfig.submitting] marker (提交中不重入). Effect only on BudgetConfig;
     * absorbed everywhere else. NOTE: no requestId travels here — the 07.B protocol mints the
     * request id inside its commit boundary, because an equivalent replay must return the
     * ORIGINAL receipt (a host-minted fresh id per intent would break that identity).
     */
    data object ConfirmBudgetLimit : P503UiEvent

    /**
     * The explicit close-monitoring request (an append-only CLOSED history row; configuration
     * and history are kept). Same run/landing discipline as [ConfirmBudgetLimit].
     */
    data object ConfirmBudgetClose : P503UiEvent

    /**
     * The landed budget command result ([BudgetCommandResult]): the marker clears and the
     * typed outcome banner shows; the surface stays until the explicit close. Effect only on
     * BudgetConfig; absorbed everywhere else.
     */
    data class BudgetConfigResultLanded(
        val result: BudgetCommandResult,
    ) : P503UiEvent

    /**
     * The commit ran but its outcome could not be resolved (an exception escaped the 07.B
     * commit boundary; the store maps its own failures to typed results, so this is an
     * infrastructure escape). The marker clears and the surface shows the explicit
     * 结果未知 banner — never a fabricated rejection, never silence. A re-attempt is safe:
     * if the first commit landed, the CAS check returns the typed revision conflict.
     * Effect only on BudgetConfig; absorbed everywhere else.
     */
    data object BudgetCommitUnknownLanded : P503UiEvent

    /**
     * Closes the config surface back to the exact preserved overview. Effect only on
     * BudgetConfig; a submitting surface absorbs it (提交中不得离开).
     */
    data object CloseBudgetConfig : P503UiEvent

    // ---- P8-02 i2a search events (D7-1..D7-7; spec sections 2.1/2.4/2.5) ----
    // Same discipline as the families above: each event has its designed effect only in its
    // designed state, is absorbed (state-preserving) in every other state and never throws.

    /**
     * Opens the independent search result surface from the HOME search capsule (D7-4: the retained
     * read-failure overview never dispatches it — its capsule stays unwired). [originScroll] is the
     * home list position sampled at the click and carried into the overview the surface returns to
     * (返回保滚动位). No read is dispatched here: the surface opens on its guide face and the first
     * read belongs to the explicit submit (D7-6).
     */
    data class OpenSearch(
        val originScroll: ListScrollPosition? = null,
    ) : P503UiEvent

    /** Writes the keyword draft; the committed keyword changes only on [SubmitSearch]. */
    data class UpdateSearchKeyword(
        val text: String,
    ) : P503UiEvent

    /** Selects one of the three window choices; a window change resets the landed pages. */
    data class SelectSearchWindow(
        val choice: SearchWindowChoice,
    ) : P503UiEvent

    /** Writes the CUSTOM window's start draft (inclusive, ISO-8601 instant text). */
    data class UpdateSearchCustomStart(
        val text: String,
    ) : P503UiEvent

    /** Writes the CUSTOM window's end draft (exclusive, ISO-8601 instant text). */
    data class UpdateSearchCustomEnd(
        val text: String,
    ) : P503UiEvent

    /** Toggles one tag of the condition group; a condition change resets the landed pages. */
    data class ToggleSearchTag(
        val tagId: TagId,
    ) : P503UiEvent

    /** Sets the OR/AND tag match mode; a condition change resets the landed pages. */
    data class SetSearchTagMatch(
        val mode: TagMerchantTagMatchMode,
    ) : P503UiEvent

    /** Sets (or clears) the merchant condition; it ANDs with the tags and the keyword. */
    data class SelectSearchMerchant(
        val merchantId: MerchantId?,
    ) : P503UiEvent

    /**
     * The explicit submit (关键词可空 — D7-6): commits the keyword draft, resets the landed pages,
     * sets the single-flight marker and advances the request token. Nothing else re-reads: the
     * surface never issues a read on the user's behalf.
     */
    data object SubmitSearch : P503UiEvent

    /**
     * Requests the next page (加载更多). Single-flight: a dispatch while a page read is already in
     * flight is absorbed WITHOUT advancing the token (the in-flight read's landing stays appliable).
     */
    data object RequestSearchPage : P503UiEvent

    /**
     * One page landing. Applies only while the surface still holds this request token AND a read is
     * still marked in flight; a read superseded by a submit, by a condition change or by a newer
     * request can never append or merge (the queue's late-write gate). A typed failure lands as the
     * explicit failure copy — never an empty page (V-7). The page's own display order is the port's
     * frozen keyset order, so appending never re-sorts.
     */
    data class SearchPageLanded(
        val requestToken: Long,
        val result: com.unifiedledger.application.SearchReadResult,
    ) : P503UiEvent

    // ---- P7-08 08.C tag/merchant catalog management events (R-222-11; open item 11) ----

    /** Opens the tag-create dialog. Effect only on OverviewEmpty; absorbed everywhere else. */
    data object OpenTagCreateDialog : P503UiEvent

    /** Opens the merchant-create dialog (R-222-2's承接). Effect only on OverviewEmpty. */
    data object OpenMerchantCreateDialog : P503UiEvent

    /** Opens the tag-rename dialog with the name captured by the screen at open time. */
    data class OpenTagRenameDialog(
        val itemId: String,
        val currentName: String,
    ) : P503UiEvent

    /** Opens the merchant-rename dialog with the name captured by the screen at open time. */
    data class OpenMerchantRenameDialog(
        val itemId: String,
        val currentName: String,
    ) : P503UiEvent

    /** Opens the tombstone-delete confirmation for a tag (spec section 2.2: 删除 = tombstone). */
    data class OpenTagDeleteDialog(
        val itemId: String,
        val currentName: String,
    ) : P503UiEvent

    /** Opens the tombstone-delete confirmation for a merchant. */
    data class OpenMerchantDeleteDialog(
        val itemId: String,
        val currentName: String,
    ) : P503UiEvent

    /**
     * The host-handled enable/disable toggles (the ManageAccountActive precedent: the host
     * intercepts and runs the command; the reducer only absorbs them, so a stray dispatch can
     * never reach `unhandled`).
     */
    data class ManageTagActive(
        val itemId: String,
        val active: Boolean,
    ) : P503UiEvent

    /** See [ManageTagActive]. */
    data class ManageMerchantActive(
        val itemId: String,
        val active: Boolean,
    ) : P503UiEvent

    /**
     * The landed four-state catalog-item command result. Effect only on OverviewEmpty: the
     * dialog closes, the typed outcome becomes the management banner, and a determinate
     * success rides the host's authoritative refresh (the command changed the catalog surface).
     * Absorbed everywhere else.
     */
    data class TagMerchantCommandLanded(
        val result: TagMerchantCommandResult,
    ) : P503UiEvent

    // ---- P7-09 09.0 inbound navigation events (spec sections 2/3; D-225 Q19) ----
    // Same discipline as the families above: each event has its designed effect only in its
    // designed state, is absorbed (state-preserving) in every other state and never throws, so
    // a late/stale dispatch can never reach `unhandled`. The family is handled centrally in the
    // reducer, so it never ISEs anywhere.

    /**
     * The host's intent event for one inbound neutral request (spec section 2.1). State-preserving
     * in every state: the routing DECISION belongs to the host (it alone observes the runtime
     * readiness/quiesce facts and the current pending slot), and the decision lands as
     * [ExternalNavigationDecisionLanded].
     */
    data class ExternalNavigationRequested(
        val request: ExternalNavigationRequest,
    ) : P503UiEvent

    /**
     * The host's landed routing decision (spec section 3). The reducer applies it to the single
     * pending slot: [ExternalNavigationDecision.Held]/[ExternalNavigationDecision.DeferredUntilReady]
     * set the slot (visible Busy), [ExternalNavigationDecision.RetainOrReplace] keeps the original
     * request and carries the incoming one as `displaced` until the user explicitly decides, and
     * [ExternalNavigationDecision.Routed] performs the Idle navigation on the overview.
     */
    data class ExternalNavigationDecisionLanded(
        val decision: ExternalNavigationDecision,
    ) : P503UiEvent

    /**
     * The user explicitly RETAINS the original held request (spec section 2.2): the incoming
     * request is dropped, the original stays held with its visible Busy, and the current surface
     * is untouched.
     */
    data object ExternalNavigationRetained : P503UiEvent

    /**
     * The user explicitly CONFIRMS the replace (spec section 2.2): the incoming request replaces
     * the held one. Nothing about the current surface — a requestId, a confirmation snapshot, an
     * authorization time — is rewritten by this event.
     */
    data object ExternalNavigationReplaced : P503UiEvent

    /**
     * The user chooses 保留当前并不切换 (spec section 3 Editing row): the held navigation is
     * declined and the pending slot clears; the current draft is NOT overwritten.
     */
    data object ExternalNavigationKeptCurrent : P503UiEvent

    /**
     * The user chooses 放弃后切换 (spec section 3 Editing row): the current editable flow is
     * discarded and the held request routes. Honoured only where a flow may be discarded
     * (the overview and the editor); a confirmation/submitting surface absorbs it and keeps the
     * request held — a navigation decision never silently abandons a pending commit.
     */
    data object ExternalNavigationDiscarded : P503UiEvent

    /**
     * P7-09 09.0 / T4 (spec sections 1.7/2.2): the host's visible Busy result for a second
     * platform file pick that arrived while one intake pipeline was already running. The previous
     * behavior dropped it into `-> Unit` (a silent discard); this event surfaces it as a visible
     * Busy/待处理 strip on the overview (zero formal effect — no candidate, no write).
     */
    data object ImportIntakeBusyLanded : P503UiEvent

    /** Dismisses the visible Busy strip (the user acknowledged it). */
    data object DismissExternalNavigationBusy : P503UiEvent

    // ---- P7-09 09.A share-import closed loop (spec sections 2.3/4; D-225) ----
    // The held share that validated into `OpenImport(deliveryId)` is consumed by the format
    // selection: the existing bounded read + intake pipeline runs, and this event clears the
    // single pending slot on the surface that held the share (ZERO formal effect of its own — the
    // pipeline's own result lands separately). Absorbed everywhere unchanged.

    /**
     * P7-09 09.A (spec sections 2.3/4; invariant 3): the held share's source was taken and the
     * EXISTING intake pipeline is running. Clears the pending slot on the sharing surface (the
     * request is consumed); a slot not holding the awaiting-format share is untouched.
     */
    data object ShareImportConsumed : P503UiEvent

    /**
     * P7-09 09.A (spec section 4; invariant 5): the closed loop could not read the share (grant
     * expired/revoked, read failure, over-16 MiB, or a missing source after process death). Clears
     * the pending slot AND lands the typed re-share prompt ([ExternalNavigationHoldReason
     * .IMPORT_SOURCE_UNAVAILABLE]) as a visible strip — never a silent drop, zero formal effect.
     */
    data object ShareImportReShareLanded : P503UiEvent

    /**
     * P7-09 09.A (spec section 2.3 line 128; section 4; invariant 5), P709-A02 error mapping: the
     * share-path bounded read refused the retained source for exceeding the frozen 16 MiB bound.
     * Clears the pending slot AND lands its own typed prompt ([ExternalNavigationHoldReason
     * .IMPORT_SOURCE_TOO_LARGE]) — never the re-share prompt of [ShareImportReShareLanded], whose
     * "the source is gone, share it again" cause is false here: the source was readable and
     * re-sharing the same oversize file cannot help. Zero formal effect, never a silent drop.
     */
    data object ShareImportTooLargeLanded : P503UiEvent

    // ---- S4-5a lending positions (spec §12.2; D-S4-5a-1..4; zero formal effect) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; the central guard covers the family, so a late/stale dispatch can
    // never reach `unhandled`.

    /**
     * Opens the read-only lending-positions page from the ACCOUNTS tab's 借贷 group row, carrying the
     * exact overview so every exit restores the exact tab/month/payload. The reducer performs NO IO:
     * the host requests the whole-ledger listing as a background read right after this event
     * (D-S4-5a-2), so opening itself never reads. Effect only on [P503AppState.OverviewEmpty];
     * absorbed everywhere else.
     */
    data object OpenLendingPositions : P503UiEvent

    /**
     * Requests the page's read: the read on open and the explicit retry after a failure.
     * [requestToken] is the HOST-assigned monotonic identity: a token not newer than the stored one is
     * absorbed unchanged. Effect on [P503AppState.LendingPositions] is the single-flight marker + the
     * token (不切态 — the host action owns the read); absorbed everywhere else.
     */
    data class RequestLendingPositions(
        val requestToken: Long,
    ) : P503UiEvent

    /**
     * One whole-ledger listing landed (the ONE `LendingPositionReadPort.listPositions` read). It
     * applies only while [requestToken] is still the surface's ACTIVE request and that read is still
     * in flight; a superseded or duplicated landing is dropped whole. [positions] `null` is a failed
     * read ([unwired] false) or a graph that bound no lending-position port at all ([unwired] true) —
     * neither is ever applied as an empty listing (fail-closed). Absorbed in every state other than
     * [P503AppState.LendingPositions].
     */
    data class LendingPositionsLanded(
        val requestToken: Long,
        val positions: List<LendingPositionView>?,
        val unwired: Boolean = false,
    ) : P503UiEvent

    // ---- S4-5b merchant accumulation (spec §12.3; D-S4-5b-1..4; zero formal effect) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; the central guard covers the family, so a late/stale dispatch can
    // never reach `unhandled`. The period shape is the monthly calendar family's
    // ([P503UiEvent.OpenCalendar]/[P503UiEvent.SelectCalendarMonth]) and the read shape is the
    // lending-positions family's (host-minted token + single-flight marker + landing gate).

    /**
     * Opens the read-only 商家累计 page from the ANALYSIS tab's 更多分析 「商家」 row. [month] is the
     * page's initial period cursor, resolved by the HOST from the overview's selected month (the
     * `OpenCalendar` shape: no guessed month, so an unresolvable month renders no row at all). The
     * reducer performs NO IO: the host requests the page's reads right after this event. Effect only
     * on [P503AppState.OverviewEmpty]; absorbed everywhere else.
     */
    data class OpenMerchantAccumulation(
        val month: kotlinx.datetime.YearMonth,
    ) : P503UiEvent

    /**
     * Moves ONLY the page's own period cursor (never the overview's month) and drops the previous
     * month's payload whole, so the new month can never be rendered with the old month's ranking.
     * The host dispatches its read right after this event. Effect only on
     * [P503AppState.MerchantAccumulation]; absorbed everywhere else.
     */
    data class SelectMerchantAccumulationMonth(
        val month: kotlinx.datetime.YearMonth,
    ) : P503UiEvent

    /**
     * Requests the page's read: the read on open and the explicit retry after a failure.
     * [requestToken] is the HOST-assigned monotonic identity: a token not newer than the stored one is
     * absorbed unchanged. Effect on [P503AppState.MerchantAccumulation] is the single-flight marker +
     * the token (不切态 — the host action owns the reads); absorbed everywhere else.
     */
    data class RequestMerchantAccumulation(
        val requestToken: Long,
    ) : P503UiEvent

    /**
     * The page's per-merchant month landed: the WHOLE ranking in ONE event, because the N reads are
     * one all-or-nothing unit (D-S4-5b-2). Applies only while [requestToken] is still the surface's
     * ACTIVE request and that read is still in flight; a superseded or duplicated landing is dropped
     * whole.
     *
     * [rows] `null` is a failed read ([failure] names the FIRST typed failure; a null code means the
     * read never produced one, e.g. a not-Ready runtime) or a graph that bound no accumulation read
     * at all ([unwired] true) — neither is ever applied as an empty ranking (fail-closed).
     * [rows] with a per-currency map left empty is a GENUINE "no activity that month" for that
     * merchant and is applied as-is. Absorbed in every state other than
     * [P503AppState.MerchantAccumulation].
     */
    data class MerchantAccumulationLanded(
        val requestToken: Long,
        val rows: List<MerchantAccumulationRow>?,
        val failure: TagMerchantFilterFailureCode? = null,
        val unwired: Boolean = false,
    ) : P503UiEvent

    // ---- S4-5c tag/merchant browse (spec §10.1 item 6/§12.4; D-S4-5c-1..6; zero formal effect) ----
    // Discipline (table 6.2a): every event below is absorbed in every state outside its designed
    // effect and throws nowhere; the central guard covers the family, so a late/stale dispatch can
    // never reach `unhandled`. The read shape is the lending-positions family's (host-minted token +
    // single-flight marker + landing gate).

    /**
     * Opens the read-only 标签 / 商家 browse page from the HOME's two small gray keys. [kind] selects
     * the catalog namespace the page lists and is fixed for the life of the page. The reducer performs
     * NO IO: the host requests the ONE selection-options read right after this event. Effect only on
     * [P503AppState.OverviewEmpty]; absorbed everywhere else.
     */
    data class OpenBrowse(
        val kind: com.unifiedledger.domain.CatalogItemKind,
    ) : P503UiEvent

    /**
     * Requests the page's read: the read on open and the explicit retry after a failure.
     * [requestToken] is the HOST-assigned monotonic identity (the lending-positions shape, whose
     * sequence outlives the surface): a token not newer than the stored one is absorbed unchanged, so
     * a duplicate request never re-reads and a reopen cannot be matched by an older read's token.
     * Effect on [P503AppState.Browse] is the single-flight marker + the token (不切态 — the host action
     * owns the read); absorbed everywhere else.
     */
    data class RetryBrowse(
        val requestToken: Long,
    ) : P503UiEvent

    /**
     * The page's ONE selection-options read landed. Applies only while [requestToken] is still the
     * surface's ACTIVE request and that read is still in flight; a superseded or duplicated landing is
     * dropped whole.
     *
     * [options] `null` is a failed read ([failure] true, or a not-Ready runtime that produced no
     * payload) or a graph that bound no catalog read at all ([unwired] true) — neither is ever applied
     * as an empty list (fail-closed). An EMPTY [options] list is the genuine "this ledger has no such
     * item yet" and is applied as-is. Absorbed in every state other than [P503AppState.Browse].
     */
    data class LandBrowse(
        val requestToken: Long,
        val options: List<com.unifiedledger.domain.CatalogItem>? = null,
        val failure: Boolean = false,
        val unwired: Boolean = false,
    ) : P503UiEvent
}

/**
 * P7-02.D E-2: the authoritative catalog view the host snapshots from its current options at
 * re-record time, so the reducer can revalidate the retained intent against the current
 * authoritative catalog and clear (not carry) objects that are no longer offered. All five
 * entry types share the same owned-real-ASSET account option set; the category sets are
 * per kind (EXPENSE for expense/fee categories, INCOME for income/interest categories).
 *
 * P7-08 08.B-2 (D-221 §8 open item R-221-1; spec section 4.2): the tag/merchant association is
 * re-validated at CONFIRMATION TIME on the live draft — see `P503App.revalidatedAssociation` — and
 * deliberately NOT through this payload. The spec's frozen "record again clears tags/merchant"
 * (section 4.2) means the retained intent carries no association at all, and a type switch carries
 * the live selection straight through `EntryFieldRetention.switchType`, so there is no
 * retained-intent association for this payload to revalidate. Adding inert tag/merchant id sets
 * here would have no consumer and would misstate the implemented behavior.
 */
data class RetainedIntentRevalidation(
    val accountIds: Set<AccountId>,
    val expenseCategoryIds: Set<CategoryId>,
    val incomeCategoryIds: Set<CategoryId>,
)
