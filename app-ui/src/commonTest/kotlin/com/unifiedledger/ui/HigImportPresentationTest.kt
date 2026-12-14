package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_BATCH_EMPTY
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_BATCH_TITLE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_CANDIDATE_TITLE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_DECISION_DONE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_DUP_CONFIRM
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_DUP_DISMISS
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_DUP_DISTINCT
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_EMPTY_NONE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_EMPTY_UNLOADED
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_NOT_SELECTABLE_DUPLICATE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_PAGE_BACK
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_REFRESH
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_SECTION_FORMATS
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_SECTION_PENDING
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_SESSION_EMPTY
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_SESSION_TITLE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_SUBMITTING_TITLE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_TITLE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_UNRESOLVED
import com.unifiedledger.ui.hig.screens.higImportBatchAuthorizeEnabled
import com.unifiedledger.ui.hig.screens.higImportBatchAuthorizeText
import com.unifiedledger.ui.hig.screens.higImportBatchConfirmEntryText
import com.unifiedledger.ui.hig.screens.higImportBatchConfirmTitle
import com.unifiedledger.ui.hig.screens.higImportDecisionSummaryText
import com.unifiedledger.ui.hig.screens.higImportEmptyStateTitle
import com.unifiedledger.ui.hig.screens.higImportGroupHeaderText
import com.unifiedledger.ui.hig.screens.higImportMappingNoticePositive
import com.unifiedledger.ui.hig.screens.higImportMappingNoticeText
import com.unifiedledger.ui.hig.screens.higImportNotSelectableText
import com.unifiedledger.ui.hig.screens.higImportOptionText
import com.unifiedledger.ui.hig.screens.higImportRefundSaveText
import com.unifiedledger.ui.hig.screens.higImportRouteKindText
import com.unifiedledger.ui.hig.screens.higImportSessionEmptyText
import com.unifiedledger.ui.hig.screens.higImportSessionReadingText
import com.unifiedledger.ui.hig.screens.higImportSessionUndoConfirmText
import com.unifiedledger.ui.hig.screens.higImportStoredRouteLegs
import com.unifiedledger.ui.hig.screens.higImportUnknownCheckText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G7 (D-S4-4-2/D-S4-4-3/D-S4-4-5): the five import faces' pure projections — the counted sentences,
 * the action availability, the row copy, the empty states and the failure/notice faces.
 *
 * Every assertion quotes the existing sentence verbatim, so no skin can re-word a frozen line. No
 * Compose composition is needed: the face's decisions are the same pure functions the composables
 * read, and the P8 bodies remain the one authority for the copy.
 */
class HigImportPresentationTest {
    @Test
    fun entryTitleAndSectionsKeepTheP8Words() {
        assertEquals("导入", HIG_IMPORT_TITLE)
        assertEquals("刷新清单", HIG_IMPORT_REFRESH)
        assertEquals("选择账单文件", HIG_IMPORT_SECTION_FORMATS)
        assertEquals("待确认草稿", HIG_IMPORT_SECTION_PENDING)
    }

    /**
     * D-375 第 3 条把推入页的页头换成了内容里的一行「‹ 返回」，但那只是位置变了：词仍然是旧页头那个
     * 「返回」键，所以这条断言盯住的是「返回文案不变」，而不是某个页头组件。
     */
    @Test
    fun pushedImportPagesKeepTheOldBackWord() {
        assertEquals("返回", HIG_IMPORT_PAGE_BACK)
    }

    @Test
    fun entryEmptyStatesKeepTheP8Sentences() {
        assertEquals("导入清单尚未加载。", HIG_IMPORT_EMPTY_UNLOADED)
        assertEquals("暂无导入候选。", HIG_IMPORT_EMPTY_NONE)
        assertEquals(HIG_IMPORT_EMPTY_UNLOADED, higImportEmptyStateTitle(ImportReviewRenderItem.UnloadedEmptyState))
        assertEquals(HIG_IMPORT_EMPTY_NONE, higImportEmptyStateTitle(ImportReviewRenderItem.NoCandidatesEmptyState))
        assertNull(higImportEmptyStateTitle(ImportReviewRenderItem.TitleBar))
        assertNull(higImportEmptyStateTitle(ImportReviewRenderItem.LoadMore))
    }

    @Test
    fun countedSentencesKeepTheP8Counts() {
        assertEquals("进入批量确认（3 项）", higImportBatchConfirmEntryText(3))
        assertEquals("进入批量确认（0 项）", higImportBatchConfirmEntryText(0))
        assertEquals("核对候选 c-9", higImportUnknownCheckText("c-9"))
        val classToken = ImportCandidateClass.PENDING_USER_DECISION
        assertEquals("${importCandidateClassLabel(classToken)}（2）", higImportGroupHeaderText(classToken, 2))
    }

    @Test
    fun batchAuthorizeKeyCopiesTheP8Gate() {
        assertEquals("确认入账（2 项）", higImportBatchAuthorizeText(2))
        assertFalse(higImportBatchAuthorizeEnabled(emptyList()))
        val entry = ImportBatchConfirmItem(candidateId = ImportCandidateId("c-1"), row = null, draft = ImportDecisionDraft())
        assertTrue(higImportBatchAuthorizeEnabled(listOf(entry)))
    }

    @Test
    fun batchItemTitleKeepsTheP8SentenceAndMaskIsIdentityWithoutAmount() {
        val entry = ImportBatchConfirmItem(candidateId = ImportCandidateId("c-1"), row = null, draft = ImportDecisionDraft())
        assertEquals("该明细已不在当前清单", higImportBatchConfirmTitle(entry, masked = false))
        assertEquals("该明细已不在当前清单", higImportBatchConfirmTitle(entry, masked = true))
    }

    @Test
    fun emptyCandidateFaceIsTheP8Sentence() {
        assertEquals("批量确认", HIG_IMPORT_BATCH_TITLE)
        assertEquals("尚未勾选任何候选。", HIG_IMPORT_BATCH_EMPTY)
        assertEquals("候选详情", HIG_IMPORT_CANDIDATE_TITLE)
        assertEquals("逐项入账中", HIG_IMPORT_SUBMITTING_TITLE)
    }

    @Test
    fun optionTextIsTheP8BulletForm() {
        assertEquals("● 吃饭", higImportOptionText("吃饭", selected = true))
        assertEquals("○ 吃饭", higImportOptionText("吃饭", selected = false))
    }

    @Test
    fun decisionSummaryCarriesTheConditionalTimeSuffix() {
        assertEquals("决策未补全，尚不可提交确认。", higImportDecisionSummaryText(missingConfirmedAt = false))
        assertEquals("决策未补全，尚不可提交确认（须填写确认时间）。", higImportDecisionSummaryText(missingConfirmedAt = true))
        assertEquals("决策已补全。", HIG_IMPORT_DECISION_DONE)
    }

    @Test
    fun notSelectableSentenceCarriesOnlyTheSuspectedDuplicateSuffix() {
        assertEquals("该候选当前不可勾选。", higImportNotSelectableText(suspectedDuplicate = false))
        assertEquals(
            "该候选当前不可勾选（疑似重复须先完成人工处置）。",
            higImportNotSelectableText(suspectedDuplicate = true),
        )
        assertEquals("（疑似重复须先完成人工处置）", HIG_IMPORT_NOT_SELECTABLE_DUPLICATE)
    }

    @Test
    fun mappingNoticesKeepTheP8SentencesAndInkSplit() {
        assertEquals(
            "已记住本次明确选择的账户／分类，仅用于未来同类单据的空白预填。",
            higImportMappingNoticeText(ImportMappingNotice.REMEMBERED),
        )
        assertEquals(
            "无法读取已保存的草稿或已记住的账户／分类映射；本次未自动填充，其他字段不受影响。",
            higImportMappingNoticeText(ImportMappingNotice.READ_FAILED),
        )
        assertEquals(
            "未能保存映射；已记住的旧映射保持不变。",
            higImportMappingNoticeText(ImportMappingNotice.WRITE_FAILED),
        )
        assertTrue(higImportMappingNoticePositive(ImportMappingNotice.REMEMBERED))
        assertFalse(higImportMappingNoticePositive(ImportMappingNotice.READ_FAILED))
        assertFalse(higImportMappingNoticePositive(ImportMappingNotice.WRITE_FAILED))
    }

    @Test
    fun routeKindWordsAreTheP8Vocabulary() {
        assertEquals("普通支出", higImportRouteKindText(ImportRouteKind.ORDINARY_EXPENSE))
        assertEquals("普通收入", higImportRouteKindText(ImportRouteKind.ORDINARY_INCOME))
        assertEquals("退款返款收入", higImportRouteKindText(ImportRouteKind.REFUND_FALLBACK_INCOME))
        assertEquals("关联退款", higImportRouteKindText(ImportRouteKind.REFUND_RECEIPT))
        assertEquals("账户转账", higImportRouteKindText(ImportRouteKind.ACCOUNT_TRANSFER))
    }

    @Test
    fun storedRouteLegsUseTheP8TemplatesAndNeverInventAValue() {
        assertEquals(
            "转出账户 未解；转入账户 未解",
            higImportStoredRouteLegs(
                kind = ImportRouteKind.ACCOUNT_TRANSFER,
                fromAccountId = null,
                toAccountId = null,
                originalTransactionId = null,
                inheritedCategoryLabel = HIG_IMPORT_UNRESOLVED,
                categoryId = null,
                fundingAccountId = null,
            ),
        )
        assertEquals(
            "转出账户 acct-a；转入账户 acct-b",
            higImportStoredRouteLegs(
                kind = ImportRouteKind.ACCOUNT_TRANSFER,
                fromAccountId = "acct-a",
                toAccountId = "acct-b",
                originalTransactionId = null,
                inheritedCategoryLabel = HIG_IMPORT_UNRESOLVED,
                categoryId = null,
                fundingAccountId = null,
            ),
        )
        assertEquals(
            "原交易 tx-1；继承分类 cat-1（随原支出，不记普通收入）；到账账户 acct-a",
            higImportStoredRouteLegs(
                kind = ImportRouteKind.REFUND_RECEIPT,
                fromAccountId = null,
                toAccountId = null,
                originalTransactionId = "tx-1",
                inheritedCategoryLabel = "cat-1",
                categoryId = null,
                fundingAccountId = "acct-a",
            ),
        )
        assertEquals(
            "分类 cat-1；资金账户 acct-a",
            higImportStoredRouteLegs(
                kind = ImportRouteKind.ORDINARY_EXPENSE,
                fromAccountId = null,
                toAccountId = null,
                originalTransactionId = null,
                inheritedCategoryLabel = HIG_IMPORT_UNRESOLVED,
                categoryId = "cat-1",
                fundingAccountId = "acct-a",
            ),
        )
        assertEquals("未解", HIG_IMPORT_UNRESOLVED)
    }

    @Test
    fun refundSaveCopyKeepsTheP8FourWayBranch() {
        assertEquals("保存关联退款路线", higImportRefundSaveText(isResave = false, linked = true))
        assertEquals("保存返款路线", higImportRefundSaveText(isResave = false, linked = false))
        assertEquals("另存关联退款路线", higImportRefundSaveText(isResave = true, linked = true))
        assertEquals("另存返款路线", higImportRefundSaveText(isResave = true, linked = false))
    }

    @Test
    fun sessionPanelKeepsItsEmptyAndCountCopies() {
        assertEquals("导入会话", HIG_IMPORT_SESSION_TITLE)
        assertEquals("当前账本还没有可恢复的导入会话", HIG_IMPORT_SESSION_EMPTY)
        assertEquals(HIG_IMPORT_SESSION_EMPTY, higImportSessionEmptyText(ImportSessionManagementView()))
        assertNull(
            higImportSessionEmptyText(
                ImportSessionManagementView(notice = ImportSessionManagementNotice.ListReadFailed),
            ),
        )
        assertEquals("正在读取会话 s-1 的权威计数……", higImportSessionReadingText("s-1"))
        assertEquals("确认删除本次导入（4 条账目）", higImportSessionUndoConfirmText(4))
    }

    @Test
    fun duplicateReviewKeepsItsThreeValueWords() {
        assertEquals("确认重复", HIG_IMPORT_DUP_CONFIRM)
        assertEquals("不是重复", HIG_IMPORT_DUP_DISTINCT)
        assertEquals("略过相似", HIG_IMPORT_DUP_DISMISS)
    }

    @Test
    fun batchTitleMasksOnlyTheAmountSegment() {
        // D-376 batch 3A: the raw candidate UUID is no longer user copy; a row without readable
        // fields falls back to its amount alone, and the mask still replaces only the number run.
        val entry = ImportBatchConfirmItem(candidateId = ImportCandidateId("c-1"), row = pendingRow(), draft = ImportDecisionDraft())
        assertEquals("1234.56 CNY", higImportBatchConfirmTitle(entry, masked = false))
        val maskedTitle = higImportBatchConfirmTitle(entry, masked = true)
        assertEquals("$HIG_AMOUNT_MASK_TOKEN CNY", maskedTitle)
        assertFalse(maskedTitle.contains("c-1"))
    }

    @Test
    fun submittingExitsFollowTheFrozenAvailability() {
        val item =
            ImportBatchSubmittingItem(
                item = ImportBatchItem(candidateId = ImportCandidateId("c-1"), requestId = ImportRequestId("req-1")),
                outcome = null,
            )
        val active =
            P503AppState.ImportBatchSubmitting(
                overview = P503AppState.OverviewEmpty(state = LedgerCurrentStateForTests.empty(LedgerId("ledger-1"))),
                confirmedAt = "2026-12-11T00:00:00Z",
                items = listOf(item),
            )
        // An active run (undispatched items, not paused) renders no exit key.
        assertFalse(importBatchExitAvailable(active))
        // A paused run (an Unknown landed) renders both exits.
        assertTrue(importBatchExitAvailable(active.copy(dispatchPaused = true)))
        // The residual stopped sub-state (all dispatched, an Unknown remains) renders them too.
        val unknownResidual = active.copy(items = listOf(item.copy(outcome = ImportBatchItemOutcome.Unknown)))
        assertTrue(importBatchExitAvailable(unknownResidual))
    }

    private fun pendingRow(): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId("c-1"),
            candidateKind = "ordinary_flow",
            sourceInputRef = "s-1",
            amountMinor = 123456L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = null,
            directionToken = null,
            statusToken = null,
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "hash-c-1",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )
}
