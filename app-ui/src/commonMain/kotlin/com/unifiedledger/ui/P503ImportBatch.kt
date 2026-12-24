package com.unifiedledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportFormalIds
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.QueryTransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CreditRefundOriginalExpense
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.hig.screens.HigImportBatchConfirmScreen
import com.unifiedledger.ui.hig.screens.HigImportBatchSubmittingScreen
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily

/**
 * P7-04.D batch confirmation and recovery shared value types and screens (D-146; spec sections
 * 3.2.3/3.3.2/6.1/6.2 table 6.2a).
 *
 * The batch is UI-session state only (R-Q09-3: 无批次表)： one explicit authorization over the
 * checked snapshot, per-item atomic spine confirms, visible partial success, no whole-batch
 * transaction promise (R-10). The authorization snapshot ([P503AppState.ImportBatchSubmitting])
 * carries the single LedgerClock sample (Q09.4, reused by every item through
 * `explicitConfirmedAt`) and the per-item requestId minted once per authorization intent; both
 * are reused verbatim by the resume continuation and the unknown-item replay — 不自动重试、不换
 * ID (R-Q10-2).
 *
 * All load-bearing decisions (item admission/revalidation, the six-variant decision-fields
 * mapping, the sequential dispatch loop with its Unknown pause, the replay request rebuild, the
 * result-summary copy) are pure functions in [P503ImportBatchPresentation]; this file only
 * renders state and forwards typed intents.
 *
 * [ImportBatchItem] is one item of the authorization snapshot: the candidate plus the requestId
 * minted for THIS authorization intent (P7-02 每个新意图分配新 requestId； the resume continuation
 * and the unknown-item check reuse it verbatim — the snapshot is the only id carrier, so
 * abandoning dissolves it and a later re-authorization mints fresh ids, Q09.3).
 */

data class ImportBatchItem(
    val candidateId: ImportCandidateId,
    val requestId: ImportRequestId,
    /**
     * D-372 batch 2c: the stored route revision this item was authorized against, frozen at the
     * authorization action. Null for a no-route item, whose [draft] is the frozen decision
     * snapshot. Re-dispatching or replaying reads ONLY this snapshot, never a later route or an
     * edited draft.
     */
    val route: ImportBatchRouteSnapshot? = null,
    /**
     * D-372 batch 2c: the decision draft frozen at authorization (no-route path). Null keeps every
     * pre-2c construction compatible and falls back to the live draft map.
     */
    val draft: ImportDecisionDraft? = null,
    /**
     * D-372 batch 2c: the row's immutable content hash at authorization. The dispatch/replay
     * re-check compares the fresh row against this value; a source hash cannot change, so a
     * mismatch means the row is a different source and the item is skipped/left unknown.
     */
    val expectedContentHash: String? = null,
    /**
     * D-372 batch 2c: false when the authorization snapshot's candidate id had NO row at
     * authorization time. Such an item is never dispatchable, even if a later re-read happens to
     * find the row and a stored draft could be completed — the confirmation preview already told
     * the user this item would be skipped. Default true keeps every existing test construction
     * (which authorizes ids it also carries as rows) behaviourally identical.
     */
    val rowPresentAtAuthorization: Boolean = true,
    /**
     * D-376 batch 2: the fresh request id of this item's optional route PRE-APPEND. It is minted
     * once at authorization for the rows whose decision needs a route revision first
     * (`transfer_flow_missing_leg`, a generic refund, or a routeable incomplete ordinary row), and
     * reused verbatim by that one append. Null = no pre-append for this item; the frozen [draft]
     * path runs exactly as before.
     */
    val routeRequestId: ImportRequestId? = null,
    /**
     * The target-account currency precision resolved for a `mixed_payment` item at authorization
     * (the frozen decision fields interpret the two leg minor amounts at this precision). Null
     * keeps every pre-existing construction on the legacy source-precision fallback.
     */
    val mixedTargetPrecision: Int? = null,
    /**
     * The explicit stage proof for an Unknown outcome. A route pre-append Unknown may only recheck
     * the original route request (never replay a formal confirm); a missing phase stays StillUnknown.
     * The default keeps pre-existing authorization snapshots on the formal-confirm replay path.
     */
    val unknownPhase: ImportBatchUnknownPhase? = ImportBatchUnknownPhase.FORMAL_CONFIRM,
)

/** The explicit phase a batch item was in when its dispatch outcome became Unknown. */
enum class ImportBatchUnknownPhase {
    /** The optional route pre-append threw before any formal confirm was attempted. */
    ROUTE_PRE_APPEND,

    /** The formal confirm hand-over lost its verdict (may be replayed with the same requestId). */
    FORMAL_CONFIRM,
}

/** The immutable route revision frozen into one authorization-snapshot item (D-372 batch 2c). */
data class ImportBatchRouteSnapshot(
    val sequence: Int,
    val kind: ImportRouteKind,
    val categoryId: CategoryId?,
    val fundingAccountId: AccountId?,
    val fromAccountId: AccountId?,
    val toAccountId: AccountId?,
    val reviewFlags: String?,
    /**
     * D-372 batch 3 C1: the original transaction a stored `refund_receipt` route was authorized
     * against. Frozen here with the inherited category so the confirmation preview, the dispatch
     * and an Unknown replay all read the same authorization, never a later route or a fresh read.
     */
    val originalTransactionId: String? = null,
    /**
     * D-372 batch 3 C1: the exact expense category a linked refund inherits from that original.
     * The persisted route carries a null category by design, so the snapshot must freeze the
     * derived value the authorization previewed.
     */
    val inheritedCategoryId: String? = null,
)

/** The per-item dispatch outcome (spec section 3.3.2 / table 6.2a `ImportItemResult(item, outcome)`). */
sealed interface ImportBatchItemOutcome {
    /**
     * Confirmed: the spine Accepted the request, or an equivalent same-request replay returned
     * the original receipt (D04: 已成功项恰好一次 — the replay reports the same fact, never a
     * second transaction).
     */
    data class Confirmed(
        val receipt: ImportReceipt,
    ) : ImportBatchItemOutcome

    /** A typed spine rejection at submit time (stale fingerprint, not pending, domain gate); zero writes. */
    data class Rejected(
        val code: String,
    ) : ImportBatchItemOutcome

    /**
     * The replay check typed the request as conflicting (equivalence broken — a different
     * decision snapshot is persisted under this requestId, or the request id belongs to another
     * intent); zero writes for this attempt. Distinct from [Rejected] (an immediate submit-time
     * rejection).
     */
    data class CheckConflict(
        val code: String,
    ) : ImportBatchItemOutcome

    /**
     * The submission handed over but the result is indeterminate (session-only, spec section
     * 3.3.2): the loop paused, the item keeps its 核对入口 until the user replays it.
     */
    data object Unknown : ImportBatchItemOutcome

    /**
     * A UI-owned typed skip (P704C-SPEC-07 namespace discipline: never a `SPINE_` code): the
     * item was NOT submitted — at dispatch time the latest rows no longer admit it (stale
     * selection, no longer selectable) or its decision fields are incomplete (mixed 确认时间
     * empty, missing legs). The candidate stays `pending_confirmation`.
     */
    data class Skipped(
        val code: String,
    ) : ImportBatchItemOutcome
}

/** The replay-check outcome of one Unknown item (Q10.2: 原 receipt 判成功 / 冲突判冲突 / 仍未知). */
sealed interface ImportUnknownCheckOutcome {
    /** The replay returned the original receipt (or won the claim on a never-landed attempt): success. */
    data class Confirmed(
        val receipt: ImportReceipt,
    ) : ImportUnknownCheckOutcome

    /** A typed replay conflict; zero writes for the item. */
    data class Conflict(
        val code: String,
    ) : ImportUnknownCheckOutcome

    /** The replay itself could not resolve (infrastructure); the item keeps its check entry. */
    data object StillUnknown : ImportUnknownCheckOutcome
}

/** One item's outcome inside the retained result summary (保留结果摘要， spec section 6.2). */
data class ImportBatchResultItem(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome,
)

/**
 * The most recent batch's result summary, inlined in [ImportReviewView] (spec section 6.1: 批量
 * 结果不设独立顶层态——逐项结果内联于 importReview; D04: 半提交不被误报 — the summary is per-item,
 * never a whole-batch 成功/失败 verdict). An [ImportBatchItemOutcome.Unknown] item keeps its
 * check entry here (table 6.2a: 核对入口在 IMPORT 结果摘要内).
 */
data class ImportBatchResultSummary(
    val confirmedAt: String,
    val items: List<ImportBatchResultItem>,
)

/**
 * The per-candidate-kind confirm use cases the composition root wires (spec section 9 P7-04.D
 * row: 两端构造 ConfirmImportCandidate with commitPort = the spine store, an id source, the
 * existing per-kind formal factories and the catalog). The refund variant of `credit_expense`
 * is NOT a separate use case: the credit factory dispatches on the decision-fields type
 * (CreditFlowFormalFactory), exactly like the core's confirm kind gate.
 */
class ImportConfirmUseCaseSet(
    val ordinaryFlow: ConfirmImportCandidate?,
    val transferFlow: ConfirmImportCandidate?,
    val creditExpense: ConfirmImportCandidate?,
    val creditRepayment: ConfirmImportCandidate?,
    val mixedPayment: ConfirmImportCandidate?,
    /**
     * D-372 batch 3 C1: the linked asset-refund confirmation (`RefundReceiptFormalFactory` over the
     * same spine store and the two-posting id mint). Optional so every pre-C1 construction stays
     * valid; an unwired set skips a stored `refund_receipt` route typed instead of confirming it.
     */
    val refundReceipt: ConfirmImportCandidate? = null,
)

/**
 * Production `ImportCommitIds` mint for the import confirm path (R-Q09-2 wiring family): fresh
 * UUIDv7 per winning claim callback only. The posting count is a construction parameter because
 * the frozen [ImportIdSource] port is kind-blind while the spine shape-gates the count (3 for
 * mixed_payment, 2 otherwise) — each per-kind use case carries its own mint with the kind's
 * frozen count.
 */
class UuidV7ImportCommitIdSource(
    private val generator: UuidV7Generator,
    private val postingCount: Int,
) : ImportIdSource {
    override fun next(): ImportCommitIds =
        ImportCommitIds(
            confirmationId = ImportConfirmationId(generator.next()),
            statusHistoryId = ImportStatusHistoryId(generator.next()),
            formalIds =
                ImportFormalIds(
                    transactionId = TransactionId(generator.next()),
                    versionId = TransactionVersionId(generator.next()),
                    postingSetId = PostingSetId(generator.next()),
                    postingIds = List(postingCount) { PostingId(generator.next()) },
                ),
        )
}

/**
 * The credit-refund original-expense reader both composition roots wire into
 * [com.unifiedledger.application.CreditFlowFormalFactory]: resolved through the P7-03 read model
 * ([QueryTransactionDetail]) over the CURRENT transaction state — kind EXPENSE, exactly one
 * positive (expense) posting, its account and currency (the P406 store-reader semantics over
 * the existing read port, zero new queries). `null` when the id does not exist in this ledger
 * (the domain then fails closed before any write).
 */
fun importCreditRefundOriginalExpenseProvider(
    detailQuery: QueryTransactionDetail,
): (TransactionId) -> CreditRefundOriginalExpense? =
    { transactionId ->
        val detail = (detailQuery.query(transactionId) as? TransactionDetailResult.Success)?.detail
        if (detail == null || detail.kind != TransactionKind.EXPENSE) {
            null
        } else {
            val positiveLegs = detail.legs.filter { it.amount.minorUnits > 0L }
            if (positiveLegs.size != 1) {
                null
            } else {
                val leg = positiveLegs.single()
                CreditRefundOriginalExpense(
                    transactionId = detail.transactionId,
                    ledgerId = detail.ledgerId,
                    kind = detail.kind,
                    currencyCode = leg.amount.currency.code,
                    currentExpensePostingAccountId = leg.accountId,
                )
            }
        }
    }

/**
 * One authorization-snapshot item with its dispatch outcome (P7-04.D). `null` outcome = still
 * awaiting dispatch; [ImportBatchItem] is the immutable identity+requestId pair.
 */
data class ImportBatchSubmittingItem(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome? = null,
)

/**
 * P7-04.D: the 授权快照确认页 (spec sections 3.2.3/6.1). Grouped by admission status, with the
 * ready group collapsed by default and only actually-ready items counted by the authorize key.
 */
@Composable
internal fun P503ImportBatchConfirmScreen(
    state: P503AppState.ImportBatchConfirm,
    parseAmount: com.unifiedledger.application.ParseManualExpenseAmount,
    defaultCurrency: com.unifiedledger.domain.CurrencyUnit,
    onAuthorize: () -> Unit,
    onExcludeItem: (ImportCandidateId) -> Unit,
    onExcludeNonReadyItems: (Set<ImportCandidateId>) -> Unit,
    onCancel: () -> Unit,
    catalogAccounts: List<com.unifiedledger.application.ManageableAccountView> = emptyList(),
    incomeCategories: List<com.unifiedledger.application.IncomeCategoryOption> = emptyList(),
    expenseCategories: List<com.unifiedledger.application.ExpenseCategoryOption> = emptyList(),
    catalogLoading: Boolean = false,
    onUpdateFundingAccount: (ImportCandidateId, com.unifiedledger.domain.AccountId) -> Unit = { _, _ -> },
    onAssignFundingAccount: (Set<ImportCandidateId>, com.unifiedledger.domain.AccountId) -> Unit = { _, _ -> },
    onUpdateCategory: (ImportCandidateId, com.unifiedledger.domain.CategoryId) -> Unit = { _, _ -> },
    onUpdateAccount: (ImportCandidateId, ImportAccountSlot, com.unifiedledger.domain.AccountId) -> Unit = { candidateId, slot, accountId ->
        if (slot == ImportAccountSlot.Funding) onUpdateFundingAccount(candidateId, accountId)
    },
    onAssignAccount: (Set<ImportCandidateId>, ImportAccountSlot, com.unifiedledger.domain.AccountId) -> Unit = { candidateIds, slot, accountId ->
        if (slot == ImportAccountSlot.Funding) onAssignFundingAccount(candidateIds, accountId)
    },
    onBulkUpdateCategory: (Set<ImportCandidateId>, com.unifiedledger.domain.CategoryId) -> Unit = { candidateIds, categoryId ->
        candidateIds.forEach { candidateId -> onUpdateCategory(candidateId, categoryId) }
    },
    onOpenCandidate: (ImportCandidateId) -> Unit = {},
    onPrepareAccountCreate: (ImportAccountSlot, Set<ImportCandidateId>) -> Unit = { _, _ -> },
    catalogDialog: CatalogDialog = CatalogDialog.None,
    catalogNotice: CatalogNotice? = null,
    catalogLoadError: String? = null,
    onRetryCatalogLoad: (() -> Unit)? = null,
    onCatalogEvent: (P503UiEvent) -> Unit = {},
    onCatalogSubmit: (CatalogDialog) -> Unit = {},
) {
    // D-S4-4-1 (spec §10.7): the family dispatches inside the screen, so the P8 body below stays
    // byte-identical and the desktop root and every existing test keep their current output.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigImportBatchConfirmScreen(
            state = state,
            parseAmount = parseAmount,
            defaultCurrency = defaultCurrency,
            onAuthorize = onAuthorize,
            onExcludeItem = onExcludeItem,
            onExcludeNonReadyItems = onExcludeNonReadyItems,
            onCancel = onCancel,
            catalogAccounts = catalogAccounts,
            incomeCategories = incomeCategories,
            expenseCategories = expenseCategories,
            catalogLoading = catalogLoading,
            onUpdateFundingAccount = onUpdateFundingAccount,
            onAssignFundingAccount = onAssignFundingAccount,
            onUpdateCategory = onUpdateCategory,
            onUpdateAccount = onUpdateAccount,
            onAssignAccount = onAssignAccount,
            onBulkUpdateCategory = onBulkUpdateCategory,
            onOpenCandidate = onOpenCandidate,
            onPrepareAccountCreate = onPrepareAccountCreate,
            catalogDialog = catalogDialog,
            catalogNotice = catalogNotice,
            catalogLoadError = catalogLoadError,
            onRetryCatalogLoad = onRetryCatalogLoad,
            onCatalogEvent = onCatalogEvent,
            onCatalogSubmit = onCatalogSubmit,
        )
        return
    }
    val catalogAccounts =
        state.overview.catalogSnapshot
            ?.manageableAccounts
            .orEmpty()
    val entries = importBatchConfirmItems(state.overview.importReview, catalogAccounts)
    val groups = importBatchConfirmGroups(entries, parseAmount, defaultCurrency, catalogAccounts)
    var readyExpanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("批量确认", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onCancel) { Text("返回") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "系统将逐项入账：每项独立成功或失败，可见部分成功的结果，不承诺整批同时成功。",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            IMPORT_BATCH_CONFIRM_TIME_NOTE,
            style = MaterialTheme.typography.bodySmall,
        )
        if (entries.isEmpty()) {
            Text("尚未勾选任何候选。", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                importBatchConfirmSummaryText(groups),
                style = MaterialTheme.typography.bodySmall,
            )
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
                if (groups.nonReady.isNotEmpty()) {
                    item(key = "problem-header") {
                        Text(
                            "待补 / 将跳过（${groups.nonReady.size} 项）",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    val skipAction = importBatchConfirmSkipActionText(groups)
                    if (skipAction != null) {
                        item(key = "skip-all") {
                            TextButton(
                                onClick = { onExcludeNonReadyItems(groups.nonReady.map { it.candidateId }.toSet()) },
                                modifier = Modifier.semantics { contentDescription = skipAction },
                            ) {
                                Text(skipAction)
                            }
                        }
                    }
                    items(groups.nonReady, key = { "problem-${it.candidateId.value}" }) { entry ->
                        BatchConfirmRow(
                            entry = entry,
                            parseAmount = parseAmount,
                            defaultCurrency = defaultCurrency,
                            onExcludeItem = onExcludeItem,
                        )
                    }
                }
                if (groups.ready.isNotEmpty()) {
                    item(key = "ready-header") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "可直接入账（${groups.ready.size} 项）",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { readyExpanded = !readyExpanded },
                                modifier =
                                    Modifier.semantics {
                                        contentDescription = if (readyExpanded) "收起可直接入账项" else "展开可直接入账项"
                                    },
                            ) {
                                Text(if (readyExpanded) "收起" else "展开")
                            }
                        }
                    }
                    if (readyExpanded) {
                        items(groups.ready, key = { "ready-${it.candidateId.value}" }) { entry ->
                            BatchConfirmRow(
                                entry = entry,
                                parseAmount = parseAmount,
                                defaultCurrency = defaultCurrency,
                                onExcludeItem = onExcludeItem,
                            )
                        }
                    }
                }
            }
        }
        val skipNote = importBatchConfirmSkipNoteText(groups)
        if (skipNote.isNotEmpty()) {
            Text(skipNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onAuthorize,
            enabled = groups.ready.isNotEmpty(),
            modifier = Modifier.semantics { contentDescription = "授权逐项入账" },
        ) {
            Text("确认入账（${groups.ready.size} 项）")
        }
    }
}

@Composable
private fun BatchConfirmRow(
    entry: ImportBatchConfirmItem,
    parseAmount: com.unifiedledger.application.ParseManualExpenseAmount,
    defaultCurrency: com.unifiedledger.domain.CurrencyUnit,
    onExcludeItem: (ImportCandidateId) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(importBatchConfirmItemTitle(entry), style = MaterialTheme.typography.bodyMedium)
        Text(
            importBatchConfirmCompactLine(entry, parseAmount, defaultCurrency),
            style = MaterialTheme.typography.bodySmall,
        )
        if (entry.row != null) {
            TextButton(
                onClick = { onExcludeItem(entry.candidateId) },
                modifier = Modifier.semantics { contentDescription = importBatchExcludeItemText() },
            ) {
                Text(importBatchExcludeItemText())
            }
        }
    }
}

/**
 * P7-04.D: the per-item dispatch screen (spec sections 3.3.2/6.1, table 6.2a). A fixed progress
 * header sits above a LazyColumn; the current/attention rows expand, while confirmed and remaining
 * pending rows collapse by default.
 */
@Composable
internal fun P503ImportBatchSubmittingScreen(
    state: P503AppState.ImportBatchSubmitting,
    onResume: () -> Unit,
    onAbandon: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
) {
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigImportBatchSubmittingScreen(
            state = state,
            onResume = onResume,
            onAbandon = onAbandon,
            onCheckUnknownItem = onCheckUnknownItem,
        )
        return
    }
    val summary = importBatchProgressSummary(state)
    val current = importBatchSubmittingCurrentItem(state)
    val pending = importBatchSubmittingPendingItems(state)
    val remainingPending = if (current == null) pending else pending.filterNot { it.item.candidateId == current.item.candidateId }
    val attention = importBatchSubmittingAttentionItems(state)
    val confirmed = importBatchSubmittingConfirmedItems(state)
    val rowsById =
        state.overview.importReview
            ?.rows
            .orEmpty()
            .associateBy { it.candidateId }
    var pendingExpanded by remember { mutableStateOf(false) }
    var confirmedExpanded by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("逐项入账中", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(importBatchProgressText(summary), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(summary.fraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .background(MaterialTheme.colorScheme.primary),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("每项独立成功或失败；某项结果未知时暂停后续各项，请核对后再继续或放弃。", style = MaterialTheme.typography.bodySmall)
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
            if (current != null) {
                item(key = "current-header") {
                    Text("正在入账", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 4.dp))
                }
                item(key = "current-${current.item.candidateId.value}") {
                    val ordinal = state.items.indexOfFirst { it.item.candidateId == current.item.candidateId } + 1
                    BatchSubmittingRow(
                        itemState = current,
                        ordinal = ordinal,
                        rowsById = rowsById,
                        onCheckUnknownItem = onCheckUnknownItem,
                    )
                }
            }
            if (attention.isNotEmpty()) {
                item(key = "attention-header") {
                    Text(
                        "需核对 / 未入账（${attention.size} 项）",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                items(attention, key = { "attention-${it.item.candidateId.value}" }) { itemState ->
                    val ordinal = state.items.indexOfFirst { it.item.candidateId == itemState.item.candidateId } + 1
                    BatchSubmittingRow(
                        itemState = itemState,
                        ordinal = ordinal,
                        rowsById = rowsById,
                        onCheckUnknownItem = onCheckUnknownItem,
                    )
                }
            }
            if (remainingPending.isNotEmpty()) {
                item(key = "pending-header") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "等待入账（${remainingPending.size} 项）",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { pendingExpanded = !pendingExpanded },
                            modifier =
                                Modifier.semantics {
                                    contentDescription = if (pendingExpanded) "收起等待入账项" else "展开等待入账项"
                                },
                        ) {
                            Text(if (pendingExpanded) "收起" else "展开")
                        }
                    }
                }
                if (pendingExpanded) {
                    items(remainingPending, key = { "pending-${it.item.candidateId.value}" }) { itemState ->
                        val ordinal = state.items.indexOfFirst { it.item.candidateId == itemState.item.candidateId } + 1
                        BatchSubmittingRow(
                            itemState = itemState,
                            ordinal = ordinal,
                            rowsById = rowsById,
                            onCheckUnknownItem = onCheckUnknownItem,
                        )
                    }
                }
            }
            if (confirmed.isNotEmpty()) {
                item(key = "confirmed-header") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "已入账（${confirmed.size} 项）",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { confirmedExpanded = !confirmedExpanded },
                            modifier =
                                Modifier.semantics {
                                    contentDescription = if (confirmedExpanded) "收起已入账项" else "展开已入账项"
                                },
                        ) {
                            Text(if (confirmedExpanded) "收起" else "展开")
                        }
                    }
                }
                if (confirmedExpanded) {
                    items(confirmed, key = { "confirmed-${it.item.candidateId.value}" }) { itemState ->
                        val ordinal = state.items.indexOfFirst { it.item.candidateId == itemState.item.candidateId } + 1
                        BatchSubmittingRow(
                            itemState = itemState,
                            ordinal = ordinal,
                            rowsById = rowsById,
                            onCheckUnknownItem = onCheckUnknownItem,
                        )
                    }
                }
            }
            if (importBatchExitAvailable(state)) {
                item(key = "exits") {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            importBatchExitBannerText(state),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Row {
                            Button(
                                onClick = onResume,
                                modifier = Modifier.semantics { contentDescription = importBatchResumeActionText(state) },
                            ) {
                                Text(importBatchResumeActionText(state))
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onAbandon,
                                modifier = Modifier.semantics { contentDescription = "放弃本次批量" },
                            ) {
                                Text("放弃本次批量")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchSubmittingRow(
    itemState: ImportBatchSubmittingItem,
    ordinal: Int,
    rowsById: Map<ImportCandidateId, com.unifiedledger.application.ImportReviewRow>,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
) {
    val row = rowsById[itemState.item.candidateId]
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            row?.let(::importCandidateReadableTitle) ?: "第 $ordinal 条明细",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(importBatchItemProgressText(itemState), style = MaterialTheme.typography.bodySmall)
        if (itemState.outcome is ImportBatchItemOutcome.Unknown) {
            Button(
                onClick = { onCheckUnknownItem(itemState.item.candidateId) },
                modifier = Modifier.semantics { contentDescription = "核对未知项" },
            ) {
                Text("核对该项")
            }
        }
    }
}
