package com.unifiedledger.ui

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * GemLatch 复审修复的回归测试：
 * 1. 全量加载触达单次上限后不再死循环，当前已加载明细可直接进入批量确认；
 * 2. 旧轮次进度事件被忽略，候选详情态也能消费全量落盘并正确归零加载标记；
 * 3. 导入槽位建户锁定账户类型，类型不匹配时不自动写入草稿槽位。
 */
class P503ImportReviewGuardFixTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val parseAmount = ParseManualExpenseAmount()
    private val reducer: P503Reducer = P503ReducerImpl(parseAmount, cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())

    private fun row(candidateId: String): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = "ordinary_flow",
            sourceInputRef = "pick-handle-1",
            amountMinor = 1_234L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-11-02T02:00:00Z",
            directionToken = "out",
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    private fun overview(
        importReview: ImportReviewView?,
        stage: HigImportStage = HigImportStage.PREVIEW,
    ): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = emptyState,
            selectedTab = P503Tab.HOME,
            importSurface = true,
            importReview = importReview,
            higImportStage = stage,
        )

    private fun detail(
        overviewState: P503AppState.OverviewEmpty,
        candidateId: String = "candidate-1",
    ): P503AppState.ImportCandidateDetail =
        P503AppState.ImportCandidateDetail(
            overview = overviewState,
            candidateId = ImportCandidateId(candidateId),
            detail = ImportCandidateDetailResult.Found(ImportCandidateDetailRow(row(candidateId), 1L)),
            duplicates = ImportDuplicateReviewsResult.NoDuplicates,
            form = ImportDecisionDraft(),
        )

    // ---- 1. 上限放行：不再死循环 ----

    @Test
    fun capReachedLetsRequestConfirmAndAuthorizePassWithoutLooping() {
        val rows = listOf(row("candidate-1"), row("candidate-2"))
        val waiting =
            overview(
                ImportReviewView(
                    rows = emptyList(),
                    nextAfterCandidateId = "cursor-1",
                    importAllRequested = true,
                    importAllInProgress = true,
                ),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    waiting,
                    P503UiEvent.HigImportAllPagesLanded(
                        rows = rows,
                        nextAfterCandidateId = "cursor-cap",
                        totalCount = 10_000,
                        scope = null,
                        scopeEpoch = 0L,
                        capReached = true,
                    ),
                ),
            )
        val view = landed.importReview ?: error("importReview must be present")
        assertTrue(view.importAllCapReached)
        assertFalse(view.importAllInProgress)
        assertFalse(view.importAllRequested)
        assertEquals(rows.map { it.candidateId }.toSet(), view.selectedCandidateIds)
        assertFalse(importBatchNeedsAllPages(view, onlyExpenseAndIncome = false))

        val confirm =
            assertIs<P503AppState.ImportBatchConfirm>(
                reducer.reduce(landed, P503UiEvent.RequestImportBatchConfirm),
            )
        val requestIds =
            rows.associate { it.candidateId to ImportRequestId("req-${it.candidateId.value}") }
        val submitting =
            assertIs<P503AppState.ImportBatchSubmitting>(
                reducer.reduce(
                    confirm,
                    P503UiEvent.AuthorizeImportBatch(
                        confirmedAt = "2026-12-15T00:00:00Z",
                        requestIds = requestIds,
                        routeRequestIds = emptyMap(),
                    ),
                ),
            )
        assertEquals(rows.map { it.candidateId }, submitting.items.map { it.item.candidateId })
    }

    // ---- 2. 旧轮次 epoch 竞态 + 详情态落盘 ----

    @Test
    fun staleScopeEpochProgressIsIgnored() {
        val state =
            overview(
                ImportReviewView(
                    rows = listOf(row("candidate-1")),
                    importAllInProgress = true,
                    importAllLoadedCount = 1,
                    totalCount = 5,
                    sessionScopeEpoch = 2L,
                ),
            )
        val stale =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigImportAllProgress(loadedCount = 3, totalCount = 9, scopeEpoch = 1L),
                ),
            )
        assertEquals(1, stale.importReview?.importAllLoadedCount)
        assertEquals(5, stale.importReview?.totalCount)

        val fresh =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigImportAllProgress(loadedCount = 3, totalCount = 9, scopeEpoch = 2L),
                ),
            )
        assertEquals(3, fresh.importReview?.importAllLoadedCount)
        assertEquals(9, fresh.importReview?.totalCount)

        // sessionScopeEpoch 初始为 0，旧轮次 0L 的进度事件同样必须被忽略。
        val epochZeroState =
            overview(
                ImportReviewView(
                    rows = listOf(row("candidate-1")),
                    importAllInProgress = true,
                    importAllLoadedCount = 1,
                    totalCount = 5,
                    sessionScopeEpoch = 1L,
                ),
            )
        val ignoredZero =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    epochZeroState,
                    P503UiEvent.HigImportAllProgress(loadedCount = 4, totalCount = 8, scopeEpoch = 0L),
                ),
            )
        assertEquals(1, ignoredZero.importReview?.importAllLoadedCount)
        assertEquals(5, ignoredZero.importReview?.totalCount)
    }

    @Test
    fun detailStateConsumesImportAllLandingAndClearsInProgress() {
        val rows = listOf(row("candidate-1"))
        val base =
            overview(
                ImportReviewView(
                    rows = emptyList(),
                    nextAfterCandidateId = "cursor-1",
                    importAllRequested = true,
                    importAllInProgress = true,
                    sessionScopeEpoch = 2L,
                ),
            )
        val landed =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    detail(base),
                    P503UiEvent.HigImportAllPagesLanded(
                        rows = rows,
                        nextAfterCandidateId = "cursor-cap",
                        totalCount = 10_000,
                        scope = null,
                        scopeEpoch = 2L,
                        capReached = true,
                    ),
                ),
            )
        val view = landed.overview.importReview ?: error("importReview must be present")
        assertEquals(rows, view.rows)
        assertFalse(view.importAllInProgress)
        assertFalse(view.importAllRequested)
        assertTrue(view.importAllCapReached)

        val failed =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    detail(base),
                    P503UiEvent.HigImportAllPagesLanded(
                        rows = emptyList(),
                        nextAfterCandidateId = "cursor-1",
                        scope = null,
                        scopeEpoch = 2L,
                        loadFailed = true,
                    ),
                ),
            )
        val failedView = failed.overview.importReview ?: error("importReview must be present")
        assertFalse(failedView.importAllInProgress)
        assertFalse(failedView.importAllCapReached)
        assertEquals(ImportReviewNotice.ReviewReadFailed, failedView.notice)
    }

    // ---- 3. 建户类型锁定与防御性校验 ----

    @Test
    fun prepareAccountCreateLocksKindAndIgnoresKindSwitch() {
        val state = overview(ImportReviewView(rows = listOf(row("candidate-1"))))
        val prepared =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigPrepareAccountCreateForImport(ImportAccountSlot.Funding, setOf(ImportCandidateId("candidate-1"))),
                ),
            )
        val dialog = assertIs<CatalogDialog.CreateAccount>(prepared.catalogDialog)
        assertEquals(ImportAccountSlot.Funding.accountKind, dialog.kind)
        assertTrue(dialog.lockKind)

        val blocked = reducer.reduce(prepared, P503UiEvent.UpdateCatalogFormKind(AccountKind.LIABILITY))
        assertSame(prepared, blocked)
        assertEquals(dialog, assertIs<P503AppState.OverviewEmpty>(blocked).catalogDialog)

        val confirm = P503AppState.ImportBatchConfirm(overview = prepared)
        val confirmBlocked = reducer.reduce(confirm, P503UiEvent.UpdateCatalogFormKind(AccountKind.LIABILITY))
        assertSame(confirm, confirmBlocked)
        assertEquals(dialog, assertIs<P503AppState.ImportBatchConfirm>(confirmBlocked).overview.catalogDialog)

        val preparedInConfirm =
            assertIs<P503AppState.ImportBatchConfirm>(
                reducer.reduce(
                    confirm,
                    P503UiEvent.HigPrepareAccountCreateForImport(ImportAccountSlot.Credit, setOf(ImportCandidateId("candidate-1"))),
                ),
            )
        val creditDialog = assertIs<CatalogDialog.CreateAccount>(preparedInConfirm.overview.catalogDialog)
        assertEquals(AccountKind.LIABILITY, creditDialog.kind)
        assertTrue(creditDialog.lockKind)
    }

    @Test
    fun dismissCatalogDialogClearsPendingAccountCreateIntent() {
        val candidateIds = setOf(ImportCandidateId("candidate-1"))
        val state = overview(ImportReviewView(rows = listOf(row("candidate-1"))))
        val prepared =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigPrepareAccountCreateForImport(ImportAccountSlot.Funding, candidateIds),
                ),
            )
        val dismissed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(prepared, P503UiEvent.DismissCatalogDialog),
            )
        assertEquals(CatalogDialog.None, dismissed.catalogDialog)
        assertNull(dismissed.higPendingAccountCreateSlot)
        assertTrue(dismissed.higPendingAccountCreateCandidateIds.isEmpty())

        val confirm = P503AppState.ImportBatchConfirm(overview = prepared)
        val dismissedInConfirm =
            assertIs<P503AppState.ImportBatchConfirm>(
                reducer.reduce(confirm, P503UiEvent.DismissCatalogDialog),
            )
        assertEquals(CatalogDialog.None, dismissedInConfirm.overview.catalogDialog)
        assertNull(dismissedInConfirm.overview.higPendingAccountCreateSlot)
        assertTrue(dismissedInConfirm.overview.higPendingAccountCreateCandidateIds.isEmpty())
    }

    @Test
    fun accountKindMismatchDoesNotWriteDraftAndShowsNotice() {
        val candidateId = ImportCandidateId("candidate-1")
        val state =
            overview(ImportReviewView(rows = listOf(row("candidate-1")))).copy(
                higPendingAccountCreateSlot = ImportAccountSlot.Funding,
                higPendingAccountCreateCandidateIds = setOf(candidateId),
            )
        val liabilityId = AccountId("liability-new")
        val rejected =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigImportAccountCreated(liabilityId, accountKind = AccountKind.LIABILITY),
                ),
            )
        assertNull(rejected.higPendingAccountCreateSlot)
        assertTrue(rejected.higPendingAccountCreateCandidateIds.isEmpty())
        assertNull(rejected.importReview?.decisionDrafts?.get(candidateId))
        assertEquals(HIG_ACCOUNT_KIND_MISMATCH_NOTICE, rejected.catalogNotice?.message)
        assertEquals(true, rejected.catalogNotice?.error)

        // 目录快照里的实际类型同样参与防御性校验（事件未携带类型时）。
        val assetId = AccountId("asset-new")
        val snapshotState =
            state.copy(
                higPendingAccountCreateSlot = ImportAccountSlot.Credit,
                catalogSnapshot =
                    CatalogSnapshotView(
                        catalogVersion = 1L,
                        manageableAccounts = listOf(ManageableAccountView(assetId, "新储蓄卡", AccountKind.ASSET, cny, true, null)),
                        categories = emptyList(),
                    ),
            )
        val snapshotRejected =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(snapshotState, P503UiEvent.HigImportAccountCreated(assetId)),
            )
        assertNull(snapshotRejected.importReview?.decisionDrafts?.get(candidateId))
        assertEquals(HIG_ACCOUNT_KIND_MISMATCH_NOTICE, snapshotRejected.catalogNotice?.message)

        // 类型匹配时正常写入对应槽位。
        val matched =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigImportAccountCreated(AccountId("asset-ok"), accountKind = AccountKind.ASSET),
                ),
            )
        assertEquals(
            AccountId("asset-ok"),
            matched.importReview
                ?.decisionDrafts
                ?.get(candidateId)
                ?.fundingAccountId,
        )
        assertNull(matched.higPendingAccountCreateSlot)
    }
}
