package com.unifiedledger.ui

import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateReviewRow
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatDescriptor
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_CHANNELS
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_COMPLETION_CHECK
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_COMPLETION_DONE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_COMPLETION_INCOMPLETE
import com.unifiedledger.ui.hig.screens.HIG_IMPORT_COMPLETION_PARTIAL
import com.unifiedledger.ui.hig.screens.HigImportPreviewFilter
import com.unifiedledger.ui.hig.screens.higAccountLinkBlockedReason
import com.unifiedledger.ui.hig.screens.higAccountLinkCanProceed
import com.unifiedledger.ui.hig.screens.higAccountLinkCountText
import com.unifiedledger.ui.hig.screens.higAccountLinkKeyLabel
import com.unifiedledger.ui.hig.screens.higAccountLinkUnlinkedHeader
import com.unifiedledger.ui.hig.screens.higImportCandidateTechnicalLines
import com.unifiedledger.ui.hig.screens.higImportChannelActionLabel
import com.unifiedledger.ui.hig.screens.higImportChannelAvailable
import com.unifiedledger.ui.hig.screens.higImportChannelTip
import com.unifiedledger.ui.hig.screens.higImportChannelTipDisplay
import com.unifiedledger.ui.hig.screens.higImportCompletionBody
import com.unifiedledger.ui.hig.screens.higImportCompletionMonthIsSelectable
import com.unifiedledger.ui.hig.screens.higImportCompletionTechnicalToggle
import com.unifiedledger.ui.hig.screens.higImportCompletionTitle
import com.unifiedledger.ui.hig.screens.higImportDuplicateKindLabel
import com.unifiedledger.ui.hig.screens.higImportDuplicateStatusLabel
import com.unifiedledger.ui.hig.screens.higImportPreviewAccountIdForSlot
import com.unifiedledger.ui.hig.screens.higImportPreviewAccountName
import com.unifiedledger.ui.hig.screens.higImportPreviewBadges
import com.unifiedledger.ui.hig.screens.higImportPreviewBatchAssignText
import com.unifiedledger.ui.hig.screens.higImportPreviewCategoryLabel
import com.unifiedledger.ui.hig.screens.higImportPreviewCounts
import com.unifiedledger.ui.hig.screens.higImportPreviewDisplayTitle
import com.unifiedledger.ui.hig.screens.higImportPreviewFilterLabel
import com.unifiedledger.ui.hig.screens.higImportPreviewFilterRows
import com.unifiedledger.ui.hig.screens.higImportPreviewImportLabel
import com.unifiedledger.ui.hig.screens.higImportPreviewLoadedSelectionText
import com.unifiedledger.ui.hig.screens.higImportPreviewReadableText
import com.unifiedledger.ui.hig.screens.higImportPreviewSections
import com.unifiedledger.ui.hig.screens.higImportPreviewSelectionText
import com.unifiedledger.ui.hig.screens.higImportPreviewShouldLoadAll
import com.unifiedledger.ui.hig.screens.higImportPreviewSummaryText
import com.unifiedledger.ui.hig.screens.higImportPreviewTitle
import com.unifiedledger.ui.hig.screens.higImportPreviewUnlinkedRowIds
import com.unifiedledger.ui.hig.screens.higImportShortenLongToken
import com.unifiedledger.ui.hig.screens.higImportStoredRouteLegsReadable
import com.unifiedledger.ui.hig.screens.higImportedBillsHasPendingHint
import com.unifiedledger.ui.hig.screens.higLatestImportHintMonth
import com.unifiedledger.ui.hig.screens.higLatestImportHintText
import com.unifiedledger.ui.hig.screens.higYearMonthKeyOrNull
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-376 batch 3: the HIG import's pure presentation decisions — the five bill channels, the
 * account-link labels/counts, the preview summary/badges/readable text, the honest completion
 * dialog, the empty-month home hint and the collapsed technical block. No Compose composition is
 * needed: every assertion calls the same pure function the composables read.
 */
class D376Batch3PresentationTest {
    private val cny = CurrencyUnit("CNY", 2)

    private fun row(
        candidateId: String = "candidate-1",
        candidateKind: String = "ordinary_flow",
        candidateStatus: String = "pending_confirmation",
        duplicateStatus: ImportDuplicateStatus? = null,
        directionToken: String? = "out",
        readableFields: ImportReadableFields? = null,
        sessionReviewMarker: String? = null,
        route: ImportRouteProjection? = null,
        candidateRule: String? = null,
        sessionFormatId: String? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = candidateKind,
            sourceInputRef = "pick-handle-1",
            amountMinor = 1_234L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-11-02T02:00:00Z",
            directionToken = directionToken,
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            route = route,
            candidateRule = candidateRule,
            sessionFormatId = sessionFormatId,
            sessionReviewMarker = sessionReviewMarker,
            readableFields = readableFields,
        )

    private val expenseCategories =
        listOf(
            ExpenseCategoryOption(
                categoryId = CategoryId("category-food"),
                parentCategoryId = CategoryId("category-expense"),
                label = "Food",
                postingAccountId = AccountId("account-expense"),
            ),
        )

    private val incomeCategories =
        listOf(
            IncomeCategoryOption(
                categoryId = CategoryId("category-salary"),
                parentCategoryId = CategoryId("category-income"),
                label = "Salary",
                postingAccountId = AccountId("account-income"),
            ),
        )

    private val wallet =
        ManageableAccountView(
            accountId = AccountId("asset-wallet"),
            name = "零钱",
            kind = AccountKind.ASSET,
            currency = cny,
            active = true,
            balanceMinorUnits = null,
        )

    // ---- step 0: the five bill channels ----

    @Test
    fun channelAvailabilityFollowsThePlatformMatrix() {
        assertEquals(5, HIG_IMPORT_CHANNELS.size)
        // A null platform (an unwired probe) keeps the channel enabled.
        assertTrue(higImportChannelAvailable(ImportFormatCapabilities.ALIPAY_CSV, null))
        assertTrue(higImportChannelAvailable(ImportFormatCapabilities.ALIPAY_CSV, ImportPlatformKind.ANDROID))
        val pending =
            ImportFormatDescriptor(
                identifier = ImportFormatId("pending-format"),
                displayName = "待验证格式",
                mimeFilters = emptyList(),
                availability = mapOf(ImportPlatformKind.ANDROID to ImportFormatAvailability.PENDING_DEVICE_VERIFICATION),
            )
        assertFalse(higImportChannelAvailable(pending, ImportPlatformKind.ANDROID))
    }

    @Test
    fun channelActionLabelsAndTipsComeFromTheFrozenChannelList() {
        val wechat = HIG_IMPORT_CHANNELS.first()
        assertEquals(ImportFormatCapabilities.WECHAT_XLSX.identifier, wechat.descriptor.identifier)
        assertEquals("导入微信账单", wechat.actionLabel)
        assertEquals("微信 → 我 → 服务 → 钱包 → 账单 → 常见问题 → 下载账单", wechat.tip)
        assertEquals("导入微信账单", higImportChannelActionLabel(ImportFormatCapabilities.WECHAT_XLSX.identifier))
        assertEquals("导入支付宝账单", higImportChannelActionLabel(ImportFormatCapabilities.ALIPAY_CSV.identifier))
        assertEquals("导入招商银行账单", higImportChannelActionLabel(ImportFormatCapabilities.CMB_CSV.identifier))
        assertEquals("导入建设银行账单", higImportChannelActionLabel(ImportFormatCapabilities.CCB_XLS.identifier))
        assertEquals("导入自填模板", higImportChannelActionLabel(ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier))
        // An unknown id falls back to the generic label; its tip is empty, never a guess.
        assertEquals("导入账单", higImportChannelActionLabel(ImportFormatId("unknown")))
        assertEquals("", higImportChannelTip(ImportFormatId("unknown")))
        assertEquals("支付宝 → 我的 → 账单 → 右上角 … → 开具交易流水证明", higImportChannelTip(ImportFormatCapabilities.ALIPAY_CSV.identifier))
    }

    // ---- step 1: account linking ----

    @Test
    fun accountLinkLabelsAndCountsAreHumanized() {
        assertEquals("未命名账户", higAccountLinkKeyLabel("   "))
        assertEquals("账单账户", higAccountLinkKeyLabel("statement"))
        assertEquals("alipay-balance", higAccountLinkKeyLabel("alipay-balance"))
        assertEquals("共识别到 2 个账户", higAccountLinkCountText(total = 2, unmapped = 0))
        assertEquals("共识别到 2 个账户 · 1 个未关联", higAccountLinkCountText(total = 2, unmapped = 1))
        assertEquals("未标明支付方式的记录（3 笔）", higAccountLinkUnlinkedHeader(3))
    }

    @Test
    fun previewUnlinkedSummaryFilterAndProgressCopyStayHonest() {
        val rows =
            listOf(
                row("candidate-unlinked"),
                row("candidate-linked", readableFields = ImportReadableFields(accountLinkKey = "statement")),
                row("candidate-done", candidateStatus = "confirmed", readableFields = ImportReadableFields(accountLinkKey = "statement")),
            )
        val links = listOf(ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = AccountId("asset-wallet")))
        val unlinked = higImportPreviewUnlinkedRowIds(rows, links, emptyMap(), listOf(wallet))
        assertEquals(setOf(ImportCandidateId("candidate-unlinked")), unlinked)
        val counts = higImportPreviewCounts(rows, unlinkedAccounts = unlinked.size)
        assertEquals("可导入 2 笔 · 其中 1 笔未关联账户", higImportPreviewSummaryText(counts))
        assertEquals("为 1 笔未关联记录统一指定账户", higImportPreviewBatchAssignText(1))
        assertEquals("已加载 50 / 150 笔 · 已选 2 笔", higImportPreviewLoadedSelectionText(50, 150, 2))
        assertEquals("全部", higImportPreviewFilterLabel(HigImportPreviewFilter.ALL))
        assertEquals("未入账", higImportPreviewFilterLabel(HigImportPreviewFilter.NOT_IMPORTED))
        assertEquals("未关联账户", higImportPreviewFilterLabel(HigImportPreviewFilter.UNLINKED))
        assertEquals(
            listOf("candidate-unlinked"),
            higImportPreviewFilterRows(rows, HigImportPreviewFilter.UNLINKED, unlinked).map { it.candidateId.value },
        )
        assertEquals(
            listOf("candidate-unlinked", "candidate-linked"),
            higImportPreviewFilterRows(rows, HigImportPreviewFilter.NOT_IMPORTED, unlinked).map { it.candidateId.value },
        )
        assertTrue(higImportedBillsHasPendingHint(ImportReviewView(rows = rows)))
        assertFalse(higImportedBillsHasPendingHint(ImportReviewView(rows = listOf(row("candidate-done", candidateStatus = "confirmed")))))
    }

    // ---- step 2: the preview ----

    @Test
    fun previewCountsAndSentencesSummarizeTheLoadedWindow() {
        val rows =
            listOf(
                row("candidate-ordinary"),
                row("candidate-refund", sessionReviewMarker = "review:refund-marker"),
                row("candidate-suspected", duplicateStatus = ImportDuplicateStatus.DEFERRED),
            )
        val counts = higImportPreviewCounts(rows)
        assertEquals(2, counts.importable)
        assertEquals(1, counts.refund)
        assertEquals(1, counts.suspectedDuplicate)
        assertEquals("可导入 2 笔", higImportPreviewSummaryText(counts))
        assertEquals("共 3 笔明细", higImportPreviewTitle(3))
        assertEquals("已选 2 笔", higImportPreviewSelectionText(2))
        assertEquals("导入 2 笔", higImportPreviewImportLabel(2))
    }

    @Test
    fun previewBadgesMapRawTokensAndResolutionStates() {
        assertEquals(listOf("红包"), higImportPreviewBadges(row(sessionReviewMarker = "review:wechat-red-packet")))
        assertEquals(listOf("手续费"), higImportPreviewBadges(row(sessionReviewMarker = "review:transfer-fee")))
        assertEquals(listOf("退款"), higImportPreviewBadges(row(sessionReviewMarker = "review:refund-marker")))
        assertEquals(listOf("退款"), higImportPreviewBadges(row(sessionReviewMarker = "review:refund-inbound")))
        assertEquals(listOf("疑似重复"), higImportPreviewBadges(row(duplicateStatus = ImportDuplicateStatus.DEFERRED)))
        assertEquals(listOf("已确认"), higImportPreviewBadges(row(candidateStatus = "confirmed")))
        assertEquals(listOf("已拒绝"), higImportPreviewBadges(row(candidateStatus = "rejected")))
        // A stored route's review flags keep their business meaning through the same vocabulary.
        assertEquals(
            listOf("由缺腿转账修正为普通收支"),
            higImportPreviewBadges(
                row(
                    candidateKind = "transfer_flow_missing_leg",
                    candidateStatus = "incomplete",
                    route =
                        ImportRouteProjection(
                            sequence = 1,
                            kind = ImportRouteKind.ORDINARY_EXPENSE,
                            categoryId = "category-food",
                            fundingAccountId = "asset-wallet",
                            fromAccountId = null,
                            toAccountId = null,
                            reviewFlags = "missing-leg-as-ordinary",
                        ),
                ),
            ),
        )
        assertTrue(higImportPreviewBadges(row()).isEmpty())
    }

    @Test
    fun previewReadableTextNeverRendersAPlaceholderAsName() {
        val both =
            row(
                readableFields =
                    ImportReadableFields(
                        itemText = " 早餐 ",
                        counterpartyText = "某商户",
                    ),
            )
        assertEquals("早餐 · 某商户", higImportPreviewReadableText(both))
        val duplicateText = row(readableFields = ImportReadableFields(itemText = "早餐", counterpartyText = " 早餐 "))
        assertEquals("早餐", higImportPreviewReadableText(duplicateText))
        val placeholder =
            row(
                readableFields =
                    ImportReadableFields(
                        itemText = "/",
                        counterpartyText = "  ",
                    ),
            )
        assertEquals("未提供对方信息", higImportPreviewReadableText(placeholder))
        assertEquals("未提供对方信息", higImportPreviewReadableText(row()))
    }

    @Test
    fun previewCategoryAndAccountResolveToCatalogNames() {
        val draft = ImportDecisionDraft(categoryId = CategoryId("category-food"))
        val expenseRow = row(readableFields = ImportReadableFields(accountLinkKey = "statement"))
        assertEquals(
            "Food",
            higImportPreviewCategoryLabel(expenseRow, draft, incomeCategories, expenseCategories),
        )
        assertNull(higImportPreviewCategoryLabel(row(), null, incomeCategories, expenseCategories))
        // An income-direction ordinary row reads the income source, never the expense one.
        val incomeDraft = ImportDecisionDraft(categoryId = CategoryId("category-salary"))
        assertEquals(
            "Salary",
            higImportPreviewCategoryLabel(row(directionToken = "in"), incomeDraft, incomeCategories, expenseCategories),
        )
        val links = listOf(ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = AccountId("asset-wallet")))
        assertEquals(
            "零钱",
            higImportPreviewAccountName(expenseRow, null, links, listOf(wallet)),
        )
        assertEquals(
            "未关联账户",
            higImportPreviewAccountName(expenseRow, null, emptyList(), listOf(wallet)),
        )
        // A draft's own account leg is the self-entry path's fallback.
        assertEquals(
            "零钱",
            higImportPreviewAccountName(expenseRow, ImportDecisionDraft(fundingAccountId = AccountId("asset-wallet")), emptyList(), listOf(wallet)),
        )
        // An inactive catalog account resolves to no current local account.
        assertEquals(
            "未关联账户",
            higImportPreviewAccountName(expenseRow, null, links, listOf(wallet.copy(active = false))),
        )
    }

    @Test
    fun theConfirmItemTitleUsesReadableSourceTextNeverTheCandidateId() {
        val readable = row(readableFields = ImportReadableFields(itemText = "早餐", counterpartyText = "某商户"))
        val entry = ImportBatchConfirmItem(candidateId = readable.candidateId, row = readable, draft = ImportDecisionDraft())
        assertEquals("早餐 · 12.34 CNY", importBatchConfirmItemTitle(entry))
        // Without readable fields the amount alone is the honest fallback — never the UUID.
        val bare = ImportBatchConfirmItem(candidateId = ImportCandidateId("candidate-1"), row = row(), draft = ImportDecisionDraft())
        assertEquals("12.34 CNY", importBatchConfirmItemTitle(bare))
    }

    @Test
    fun aResolvedClassIsNeutralWhileGenuineBlocksStayRed() {
        assertFalse(importCandidateClassUsesErrorTone(ImportCandidateClass.RESOLVED))
        assertFalse(importCandidateClassUsesErrorTone(ImportCandidateClass.PENDING_USER_DECISION))
        assertFalse(importCandidateClassUsesErrorTone(ImportCandidateClass.RETAINABLE_SIMILAR))
        assertTrue(importCandidateClassUsesErrorTone(ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW))
        assertTrue(importCandidateClassUsesErrorTone(ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED))
        assertTrue(importCandidateClassUsesErrorTone(ImportCandidateClass.INCOMPLETE_SOURCE_FACTS))
    }

    // ---- the completion dialog ----

    @Test
    fun theCompletionTitleIsHonestAboutUnknownAndSkippedCounts() {
        val done = completion(confirmed = 3)
        assertEquals("导入完成", HIG_IMPORT_COMPLETION_DONE)
        assertEquals(HIG_IMPORT_COMPLETION_DONE, higImportCompletionTitle(done))
        assertEquals("成功导入 3 笔", higImportCompletionBody(done))
        val partial = done.copy(skippedCount = 2)
        assertEquals("部分导入完成", HIG_IMPORT_COMPLETION_PARTIAL)
        assertEquals(HIG_IMPORT_COMPLETION_PARTIAL, higImportCompletionTitle(partial))
        assertEquals("成功导入 3 笔，跳过 2 笔", higImportCompletionBody(partial))
        // Unknown wins over skipped: an unknown outcome needs the check, never a plain completion.
        val check = done.copy(skippedCount = 2, unknownCount = 1)
        assertEquals("需要核对", HIG_IMPORT_COMPLETION_CHECK)
        assertEquals(HIG_IMPORT_COMPLETION_CHECK, higImportCompletionTitle(check))
        assertEquals("成功导入 3 笔，跳过 2 笔，待核对 1 笔", higImportCompletionBody(check))
        assertEquals("成功导入 0 笔，待核对 2 笔", higImportCompletionBody(completion(confirmed = 0, unknown = 2)))
        // Review B4: rejected and conflicted items are never silently dropped from the summary.
        val rejected = done.copy(rejectedCount = 2)
        assertEquals(HIG_IMPORT_COMPLETION_PARTIAL, higImportCompletionTitle(rejected))
        assertEquals("成功导入 3 笔，被拒绝 2 笔", higImportCompletionBody(rejected))
        val conflict = done.copy(conflictCount = 1)
        assertEquals(HIG_IMPORT_COMPLETION_PARTIAL, higImportCompletionTitle(conflict))
        assertEquals("成功导入 3 笔，发生冲突 1 笔", higImportCompletionBody(conflict))
        // Nothing confirmed at all is 「导入未完成」, not a partial success.
        val nothing = completion(confirmed = 0, rejected = 2, conflict = 1)
        assertEquals("导入未完成", HIG_IMPORT_COMPLETION_INCOMPLETE)
        assertEquals(HIG_IMPORT_COMPLETION_INCOMPLETE, higImportCompletionTitle(nothing))
        assertEquals("成功导入 0 笔，被拒绝 2 笔，发生冲突 1 笔", higImportCompletionBody(nothing))
        // The unknown check outranks both failure counts.
        val checkWithFailures = done.copy(rejectedCount = 1, conflictCount = 1, unknownCount = 1)
        assertEquals(HIG_IMPORT_COMPLETION_CHECK, higImportCompletionTitle(checkWithFailures))
        assertEquals("成功导入 3 笔，被拒绝 1 笔，发生冲突 1 笔，待核对 1 笔", higImportCompletionBody(checkWithFailures))
    }

    @Test
    fun theViewMonthActionNeedsARealSelectableMonth() {
        val selectable = listOf(YearMonth(2026, 10), YearMonth(2026, 11))
        assertTrue(higImportCompletionMonthIsSelectable("2026-11", selectable))
        assertFalse(higImportCompletionMonthIsSelectable("2026-09", selectable))
        assertFalse(higImportCompletionMonthIsSelectable("not-a-month", selectable))
        assertFalse(higImportCompletionMonthIsSelectable(null, selectable))
    }

    @Test
    fun theTechnicalDisclosureToggleNamesItsTwoStates() {
        assertEquals("查看技术详情", higImportCompletionTechnicalToggle(expanded = false))
        assertEquals("收起技术详情", higImportCompletionTechnicalToggle(expanded = true))
    }

    // ---- the home empty-month hint ----

    @Test
    fun theYearMonthKeyParsesOnlyARealMonth() {
        assertNull(higYearMonthKeyOrNull(null))
        assertNull(higYearMonthKeyOrNull("2026-13"))
        assertNull(higYearMonthKeyOrNull("2026-00"))
        assertNull(higYearMonthKeyOrNull("2026-11-01"))
        assertNull(higYearMonthKeyOrNull("not-a-month"))
        assertEquals(YearMonth(2026, 11), higYearMonthKeyOrNull(" 2026-11 "))
    }

    @Test
    fun theHintRendersOnlyOnAnEmptySelectableNonCurrentMonth() {
        val november = YearMonth(2026, 11)
        val selectable = listOf(YearMonth(2026, 10), november)
        assertEquals(
            november,
            higLatestImportHintMonth("2026-11", selectable, currentMonth = YearMonth(2026, 12), monthlyRegionEmpty = true),
        )
        // Not on an empty monthly region.
        assertNull(higLatestImportHintMonth("2026-11", selectable, YearMonth(2026, 12), monthlyRegionEmpty = false))
        // Outside the selectable domain.
        assertNull(higLatestImportHintMonth("2026-09", selectable, YearMonth(2026, 12), monthlyRegionEmpty = true))
        // The current month is already where the period switch points.
        assertNull(higLatestImportHintMonth("2026-11", selectable, YearMonth(2026, 11), monthlyRegionEmpty = true))
        // A missing or malformed key is never guessed.
        assertNull(higLatestImportHintMonth(null, selectable, YearMonth(2026, 12), monthlyRegionEmpty = true))
        assertNull(higLatestImportHintMonth("2026-99", selectable, YearMonth(2026, 12), monthlyRegionEmpty = true))
        assertEquals("最近导入在 2026-11", higLatestImportHintText(november))
    }

    // ---- the candidate detail's technical block ----

    @Test
    fun theTechnicalLinesKeepEveryRawIdentityInsideTheDisclosure() {
        val route =
            ImportRouteProjection(
                sequence = 1,
                kind = ImportRouteKind.ORDINARY_EXPENSE,
                categoryId = "category-food",
                fundingAccountId = "asset-wallet",
                fromAccountId = null,
                toAccountId = null,
                reviewFlags = null,
            )
        val duplicate =
            ImportDuplicateReviewRow(
                duplicateCandidateId = ImportDuplicateCandidateId("duplicate-1"),
                kind = "EXACT_BUSINESS_TUPLE",
                comparisonFingerprint = "sha256:fixed-fingerprint",
                comparisonSnapshot = "{\"amount_minor\":1234}",
                latestStatus = ImportDuplicateStatus.DEFERRED,
                reviewDecision = null,
                reviewReasonToken = "same-amount",
                reviewedAt = null,
                possibleExistingSource = null,
            )
        val lines =
            higImportCandidateTechnicalLines(
                row = row(route = route, candidateRule = "rule-wechat", sessionFormatId = "wechat-xlsx"),
                duplicates = ImportDuplicateReviewsResult.Reviews(listOf(duplicate)),
                refundRouting = ImportRefundRouting.Linked(originalTransactionId = "tx-original", categoryId = "category-food"),
            )
        assertEquals(
            listOf(
                "候选 candidate-1",
                "来源会话 pick-handle-1",
                "规则 rule-wechat",
                "格式 wechat-xlsx",
                "路线 #1 ORDINARY_EXPENSE",
                "路线分类 category-food",
                "资金账户 asset-wallet",
                "退款原交易 tx-original",
                "退款继承分类 category-food",
                "重复候选 duplicate-1（EXACT_BUSINESS_TUPLE / DEFERRED，理由 same-amount）",
            ),
            lines,
        )
        assertEquals(
            listOf("候选 candidate-1", "来源会话 pick-handle-1"),
            higImportCandidateTechnicalLines(row(), ImportDuplicateReviewsResult.NoDuplicates),
        )
    }

    @Test
    fun duplicateWordsAndStoredRouteLegsAreReadable() {
        assertEquals("同笔交易重复", higImportDuplicateKindLabel("EXACT_BUSINESS_TUPLE"))
        assertEquals("已关闭或失败的记录", higImportDuplicateKindLabel("CLOSED_OR_FAILED_NO_FUNDS"))
        assertEquals("unknown.token", higImportDuplicateKindLabel("unknown.token"))
        assertEquals("待审核", higImportDuplicateStatusLabel(ImportDuplicateStatus.DEFERRED))
        assertEquals("已确认重复", higImportDuplicateStatusLabel(ImportDuplicateStatus.CONFIRMED_DUPLICATE))
        assertEquals("不是重复", higImportDuplicateStatusLabel(ImportDuplicateStatus.CONFIRMED_DISTINCT))
        assertEquals("已略过相似", higImportDuplicateStatusLabel(ImportDuplicateStatus.DISMISSED_LOOKALIKE))
        assertEquals("已拒绝", higImportDuplicateStatusLabel(ImportDuplicateStatus.REJECTED))
        assertEquals(
            "转出账户 零钱；转入账户 未解",
            higImportStoredRouteLegsReadable(
                kind = ImportRouteKind.ACCOUNT_TRANSFER,
                fromAccountName = "零钱",
                toAccountName = null,
                inheritedCategoryLabel = "未解",
                categoryName = null,
                fundingAccountName = null,
            ),
        )
        assertEquals(
            "已关联原支出；继承分类 Food（随原支出，不记普通收入）；到账账户 零钱",
            higImportStoredRouteLegsReadable(
                kind = ImportRouteKind.REFUND_RECEIPT,
                fromAccountName = null,
                toAccountName = null,
                inheritedCategoryLabel = "Food",
                categoryName = null,
                fundingAccountName = "零钱",
            ),
        )
        assertEquals(
            "分类 Food；资金账户 零钱",
            higImportStoredRouteLegsReadable(
                kind = ImportRouteKind.ORDINARY_EXPENSE,
                fromAccountName = null,
                toAccountName = null,
                inheritedCategoryLabel = "未解",
                categoryName = "Food",
                fundingAccountName = "零钱",
            ),
        )
    }

    // ---- A1: pagination, unified counts, history copy, skip-action copy, short order numbers ----

    @Test
    fun accountLinkNextGateRefusesOnlyWhileLoadingOrUnmappedAndAllowsNoLinksWithUnlinkedRows() {
        assertFalse(higAccountLinkCanProceed(loading = true, unmappedCount = 0))
        assertFalse(higAccountLinkCanProceed(loading = false, unmappedCount = 1))
        assertTrue(higAccountLinkCanProceed(loading = false, unmappedCount = 0))
        // links empty + unlinkedRowCount > 0 => unmappedCount == 0 => next allowed.
        assertEquals("还有 2 个账户未关联，关联后才能继续", higAccountLinkBlockedReason(2))
        assertNull(higAccountLinkBlockedReason(0))
    }

    @Test
    fun nonImportableRowsNeverPolluteUnlinkedCountsAndMoveOutOfTheMainList() {
        val rows =
            listOf(
                row("candidate-unlinked"),
                row("candidate-blocked", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE),
            )
        val links = emptyList<ImportAccountLinkSummary>()
        val unlinked = higImportPreviewUnlinkedRowIds(rows, links, emptyMap(), listOf(wallet))
        assertEquals(setOf(ImportCandidateId("candidate-unlinked")), unlinked)
        val sections = higImportPreviewSections(rows, HigImportPreviewFilter.ALL, unlinked)
        assertEquals(listOf("candidate-unlinked"), sections.importable.map { it.candidateId.value })
        assertEquals(listOf("candidate-blocked"), sections.nonImportable.map { it.candidateId.value })
        val counts = higImportPreviewCounts(sections.importable, unlinkedAccounts = unlinked.size)
        assertEquals("可导入 1 笔 · 其中 1 笔未关联账户", higImportPreviewSummaryText(counts))
        // Defensive: even an over-reported unlinked count can never exceed importable.
        assertEquals(
            "可导入 1 笔 · 其中 1 笔未关联账户",
            higImportPreviewSummaryText(higImportPreviewCounts(sections.importable, unlinkedAccounts = 9)),
        )
    }

    @Test
    fun confirmedRowsStayInTheMainListAndNeverCountAsNonImportableOrUnlinked() {
        val rows =
            listOf(
                row("candidate-unlinked"),
                row("candidate-confirmed", candidateStatus = "confirmed"),
                row("candidate-blocked", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE),
            )
        val links = emptyList<ImportAccountLinkSummary>()
        val unlinked = higImportPreviewUnlinkedRowIds(rows, links, emptyMap(), listOf(wallet))
        // 已确认行不是未关联账户的可导入子集。
        assertEquals(setOf(ImportCandidateId("candidate-unlinked")), unlinked)
        val sections = higImportPreviewSections(rows, HigImportPreviewFilter.ALL, unlinked)
        assertEquals(listOf("candidate-unlinked"), sections.importable.map { it.candidateId.value })
        // 已确认（已入账）行留在主列表，绝不进入「另有 N 笔不可导入」折叠区。
        assertEquals(listOf("candidate-confirmed"), sections.confirmed.map { it.candidateId.value })
        assertEquals(listOf("candidate-blocked"), sections.nonImportable.map { it.candidateId.value })
        val counts = higImportPreviewCounts(sections.importable, unlinkedAccounts = unlinked.size)
        assertEquals(1, counts.importable)
        assertEquals(1, counts.unlinkedAccounts)
        assertEquals("可导入 1 笔 · 其中 1 笔未关联账户", higImportPreviewSummaryText(counts))
        // 「未入账」和「未关联账户」筛选下已确认行自然不显示；未放行的不可导入行仍留在未入账结果里，
        // 随后由分区归入不可导入折叠区。
        assertEquals(
            listOf("candidate-unlinked", "candidate-blocked"),
            higImportPreviewFilterRows(rows, HigImportPreviewFilter.NOT_IMPORTED, unlinked).map { it.candidateId.value },
        )
        assertEquals(
            listOf("candidate-unlinked"),
            higImportPreviewFilterRows(rows, HigImportPreviewFilter.UNLINKED, unlinked).map { it.candidateId.value },
        )
        // 真正的不可导入行在「未入账」下仍归入折叠区，不污染计数。
        val notImportedSections = higImportPreviewSections(rows, HigImportPreviewFilter.NOT_IMPORTED, unlinked)
        assertEquals(listOf("candidate-unlinked"), notImportedSections.importable.map { it.candidateId.value })
        assertTrue(notImportedSections.confirmed.isEmpty())
        assertEquals(listOf("candidate-blocked"), notImportedSections.nonImportable.map { it.candidateId.value })
    }

    @Test
    fun onlyExpenseAndIncomeBatchSelectionIgnoresExcludedRows() {
        val ordinary = row("candidate-ordinary")
        val transfer = row("candidate-transfer", candidateKind = "transfer_flow")
        val view =
            ImportReviewView(
                rows = listOf(ordinary, transfer),
                selectedCandidateIds = setOf(ordinary.candidateId),
                nextAfterCandidateId = "cursor-1",
                totalCount = 10,
            )
        assertTrue(importBatchSelectionCoversAllLoaded(view, onlyExpenseAndIncome = true))
        assertTrue(importBatchNeedsAllPages(view, onlyExpenseAndIncome = true))
        assertFalse(importBatchSelectionCoversAllLoaded(view))
        assertFalse(importBatchNeedsAllPages(view))
    }

    @Test
    fun importAllCapReachedReleasesLoadedBatchWithoutWaitingForRemainingPages() {
        val rows = listOf(row("candidate-1"), row("candidate-2"))
        val view =
            ImportReviewView(
                rows = rows,
                selectedCandidateIds = rows.map { it.candidateId }.toSet(),
                nextAfterCandidateId = "cursor-1",
                importAllRequested = true,
                importAllCapReached = true,
            )
        assertFalse(importBatchNeedsAllPages(view))
        assertFalse(importBatchNeedsAllPages(view, onlyExpenseAndIncome = true))
    }

    @Test
    fun previewLoadAllModeStopsWhenSelectionClearedOrCapReached() {
        assertTrue(
            higImportPreviewShouldLoadAll(
                nextAfterCandidateId = "cursor-1",
                selectedCount = 2,
                eligibleLoadedCount = 2,
                allLoadedSelected = true,
                importAllRequested = false,
                manualTouched = true,
                importAllCapReached = false,
            ),
        )
        // 已加载页有可导入行但用户手动取消全选：不再引导加载全部。
        assertFalse(
            higImportPreviewShouldLoadAll(
                nextAfterCandidateId = "cursor-1",
                selectedCount = 0,
                eligibleLoadedCount = 2,
                allLoadedSelected = false,
                importAllRequested = false,
                manualTouched = true,
                importAllCapReached = false,
            ),
        )
        // 已达单次全量加载上限：放行当前已加载明细。
        assertFalse(
            higImportPreviewShouldLoadAll(
                nextAfterCandidateId = "cursor-1",
                selectedCount = 2,
                eligibleLoadedCount = 2,
                allLoadedSelected = true,
                importAllRequested = true,
                manualTouched = true,
                importAllCapReached = true,
            ),
        )
        // 已加载页没有任何可导入行：仍引导加载剩余页。
        assertTrue(
            higImportPreviewShouldLoadAll(
                nextAfterCandidateId = "cursor-1",
                selectedCount = 0,
                eligibleLoadedCount = 0,
                allLoadedSelected = false,
                importAllRequested = false,
                manualTouched = true,
                importAllCapReached = false,
            ),
        )
    }

    @Test
    fun onlyExpenseAndIncomeFilterExcludesInternalTransferKinds() {
        assertTrue(importExpenseAndIncomeFilterIncludes(row(candidateKind = "ordinary_flow")))
        assertTrue(importExpenseAndIncomeFilterIncludes(row(candidateKind = "credit_expense")))
        assertTrue(importExpenseAndIncomeFilterIncludes(row(candidateKind = "transfer_flow_missing_leg")))
        assertFalse(importExpenseAndIncomeFilterIncludes(row(candidateKind = "transfer_flow")))
        assertFalse(importExpenseAndIncomeFilterIncludes(row(candidateKind = "credit_repayment")))
        assertFalse(importExpenseAndIncomeFilterIncludes(row(candidateKind = "mixed_payment")))
    }

    @Test
    fun previewImportActionNamesLoadAllOnlyForAllLoadedMode() {
        assertEquals("导入 2 笔", higImportPreviewImportLabel(2))
        assertEquals(
            "加载并导入全部 497 笔",
            higImportPreviewImportLabel(
                selected = 49,
                nextAfterCandidateId = "cursor-1",
                totalCount = 497,
                allLoadedSelected = true,
            ),
        )
        assertEquals(
            "导入 10 笔",
            higImportPreviewImportLabel(
                selected = 10,
                nextAfterCandidateId = "cursor-1",
                totalCount = 497,
                allLoadedSelected = false,
            ),
        )
        assertEquals(
            "正在加载全部明细（100 / 497）……",
            higImportPreviewImportLabel(
                selected = 49,
                nextAfterCandidateId = "cursor-1",
                totalCount = 497,
                importAllInProgress = true,
                loadedCount = 100,
            ),
        )
    }

    @Test
    fun previewImportLabelShowsZeroCountWhenSelectionClearedInsteadOfLoadAll() {
        val loadAllMode =
            higImportPreviewShouldLoadAll(
                nextAfterCandidateId = "cursor-1",
                selectedCount = 0,
                eligibleLoadedCount = 2,
                allLoadedSelected = false,
                importAllRequested = false,
                manualTouched = true,
                importAllCapReached = false,
            )
        assertFalse(loadAllMode)
        assertEquals(
            "导入 0 笔",
            higImportPreviewImportLabel(
                selected = 0,
                nextAfterCandidateId = if (loadAllMode) "cursor-1" else null,
                totalCount = 497,
                allLoadedSelected = loadAllMode,
            ),
        )
        // 已加载页没有可导入行时 loadAllMode 仍为 true，按钮正确显示加载全部。
        val emptyLoadedLoadAll =
            higImportPreviewShouldLoadAll(
                nextAfterCandidateId = "cursor-1",
                selectedCount = 0,
                eligibleLoadedCount = 0,
                allLoadedSelected = false,
                importAllRequested = false,
                manualTouched = true,
                importAllCapReached = false,
            )
        assertEquals(
            "加载并导入全部 497 笔",
            higImportPreviewImportLabel(
                selected = 0,
                nextAfterCandidateId = if (emptyLoadedLoadAll) "cursor-1" else null,
                totalCount = 497,
                allLoadedSelected = emptyLoadedLoadAll,
            ),
        )
    }

    @Test
    fun historyListItemsAreTwoConsumerLinesWithoutUuidOrIsoInstant() {
        val item =
            ImportSessionListItem(
                inputRef = "session-uuid-1234",
                formatId = "wechat-xlsx",
                expectedRecordCount = 530L,
                createdAt = "2026-12-07T09:15:00Z",
                recordedItemCount = 45,
                sourceRecordCount = 530,
                headerBacked = true,
            )
        val lines = importSessionListItemLines(item)
        assertEquals(listOf("微信账单 · 2026-12-07 17:15 导入", "共 530 行 · 已入账 45 笔"), lines)
        assertFalse(lines.joinToString().contains("session-uuid-1234"))
        assertFalse(lines.joinToString().contains("wechat-xlsx"))
        assertFalse(lines.joinToString().contains("T09:15"))
        val technical = importSessionListItemTechnicalLines(item)
        assertTrue(technical.any { it.contains("解析物理行 530") })
        assertTrue(technical.any { it.contains("已提交来源行 530 条") })
        // An unparseable time shows 时间未解析, never the raw ISO.
        val broken = item.copy(createdAt = "not-a-time")
        assertTrue(importSessionListItemLines(broken).first().contains("时间未解析"))
        assertFalse(importSessionListItemLines(broken).first().contains("not-a-time"))
    }

    @Test
    fun stepThreeSkipActionCopyFollowsTheActualGroupComposition() {
        val pending = ImportBatchConfirmItem(ImportCandidateId("c-needs"), row("c-needs"), ImportDecisionDraft())
        val absent = ImportBatchConfirmItem(ImportCandidateId("c-absent"), null, ImportDecisionDraft())
        val needsOnly =
            ImportBatchConfirmGroups(emptyList(), listOf(pending), emptyList(), listOf(pending))
        assertEquals("暂不处理这 1 笔", importBatchConfirmSkipActionText(needsOnly))
        val autoOnly =
            ImportBatchConfirmGroups(emptyList(), emptyList(), listOf(absent), listOf(absent))
        assertEquals("移除不可入账项（1 笔）", importBatchConfirmSkipActionText(autoOnly))
        val both =
            ImportBatchConfirmGroups(emptyList(), listOf(pending), listOf(absent), listOf(pending, absent))
        assertEquals("全部暂不入账（2 笔）", importBatchConfirmSkipActionText(both))
        assertNull(importBatchConfirmSkipActionText(ImportBatchConfirmGroups(emptyList(), emptyList(), emptyList(), emptyList())))
    }

    @Test
    fun longOrderNumbersAreShortenedInsteadOfHardWrapping() {
        assertEquals("尾号 5678", higImportShortenLongToken("62220212345678905678"))
        assertEquals("尾号 7890", higImportShortenLongToken("202612071234567890"))
        val orderRow =
            row(
                readableFields =
                    ImportReadableFields(
                        itemText = "商品 62220212345678905678",
                        counterpartyText = "某商户",
                    ),
            )
        val title = higImportPreviewDisplayTitle(orderRow)
        assertTrue(title.contains("尾号 5678"), title)
        assertFalse(title.contains("62220212345678905678"), title)
        assertEquals("早餐 · 某商户", higImportPreviewDisplayTitle(row(readableFields = ImportReadableFields(itemText = "早餐", counterpartyText = "某商户"))))
    }

    @Test
    fun accountPickerSelectedIdReadsTheSlotFieldDirectlyAndMultiSlotShowsMissingCount() {
        val walletId = AccountId("asset-wallet")
        val creditId = AccountId("liability-card")
        val creditRow = row(candidateKind = "credit_expense")
        val draft =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                creditLiabilityAccountId = creditId,
            )
        assertEquals(creditId, higImportPreviewAccountIdForSlot(creditRow, ImportAccountSlot.Credit, draft, emptyList()))
        assertNull(higImportPreviewAccountIdForSlot(creditRow, ImportAccountSlot.Funding, draft, emptyList()))
        val mixed = row(candidateKind = "mixed_payment")
        val display =
            com.unifiedledger.ui.hig.screens.higImportPreviewAccountDisplay(
                row = mixed,
                draft = ImportDecisionDraft(assetAccountId = walletId, creditLiabilityAccountId = creditId),
                links = emptyList(),
                catalogAccounts = listOf(wallet, ManageableAccountView(creditId, "信用卡", AccountKind.LIABILITY, cny, true, null)),
            )
        assertEquals("信用卡 · 零钱", display.text)
        assertTrue(display.missingSlots.isEmpty())
        val emptyDisplay =
            com.unifiedledger.ui.hig.screens.higImportPreviewAccountDisplay(
                row = mixed,
                draft = ImportDecisionDraft(),
                links = emptyList(),
                catalogAccounts = emptyList(),
            )
        assertEquals("还缺 2 个账户", emptyDisplay.text)
        assertEquals(2, emptyDisplay.missingSlots.size)
    }

    @Test
    fun channelTipsWrapAtNaturalSeparators() {
        val wrapped = higImportChannelTipDisplay(HIG_IMPORT_CHANNELS.first().tip)
        assertTrue(wrapped.contains("\n"))
        assertTrue(wrapped.endsWith("下载账单"))
        // Frozen raw tip is unchanged.
        assertEquals("微信 → 我 → 服务 → 钱包 → 账单 → 常见问题 → 下载账单", HIG_IMPORT_CHANNELS.first().tip)
    }

    private fun completion(
        confirmed: Int = 0,
        skipped: Int = 0,
        unknown: Int = 0,
        rejected: Int = 0,
        conflict: Int = 0,
    ): HigImportCompletionSummary =
        HigImportCompletionSummary(
            confirmedCount = confirmed,
            skippedCount = skipped,
            unknownCount = unknown,
            importedMonth = null,
            technicalLines = emptyList(),
            rejectedCount = rejected,
            conflictCount = conflict,
        )
}
