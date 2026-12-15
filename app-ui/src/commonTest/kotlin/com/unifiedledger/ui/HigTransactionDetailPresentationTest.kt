package com.unifiedledger.ui

import com.unifiedledger.application.CreationEntry
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailLeg
import com.unifiedledger.application.TransactionReconciliationLeg
import com.unifiedledger.application.TransactionReconciliationProjection
import com.unifiedledger.application.TransactionVersionHistory
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.hig.screens.HIG_DETAIL_ANNOTATION_HEADER
import com.unifiedledger.ui.hig.screens.HIG_DETAIL_MORE_INFO_HEADER
import com.unifiedledger.ui.hig.screens.HIG_DETAIL_RECONCILIATION_HEADER
import com.unifiedledger.ui.hig.screens.HIG_DETAIL_TITLE
import com.unifiedledger.ui.hig.screens.HigDetailAmountInk
import com.unifiedledger.ui.hig.screens.higAnnotationHistoryLines
import com.unifiedledger.ui.hig.screens.higDetailAmountInk
import com.unifiedledger.ui.hig.screens.higDetailAuditRows
import com.unifiedledger.ui.hig.screens.higDetailBackLabel
import com.unifiedledger.ui.hig.screens.higDetailBackLabelFor
import com.unifiedledger.ui.hig.screens.higDetailCategoryChips
import com.unifiedledger.ui.hig.screens.higDetailFactRows
import com.unifiedledger.ui.hig.screens.higMoreInfoRows
import com.unifiedledger.ui.hig.screens.higMoreInfoTitle
import com.unifiedledger.ui.hig.screens.higReconciliationRows
import com.unifiedledger.ui.hig.screens.higVersionEdgeText
import com.unifiedledger.ui.hig.screens.higVersionSummaryText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G8's transaction-detail projection (spec §10.3; D-S3-2-4, D-S3-2-7): the hero ink, the two groups'
 * key-value rows, the 分类 chips, the action visibility the screen derives and the technical area's row
 * count. The values are the SAME frozen projections the P8 page renders — the tests pin the reuse, not a
 * second set of rules.
 */
class HigTransactionDetailPresentationTest {
    // ---- the two group headers and the toolbar title ----

    @Test
    fun theSectionCopyUsesThePlainLanguageWords() {
        assertEquals("详情", HIG_DETAIL_TITLE)
        assertEquals("账户核对", HIG_DETAIL_RECONCILIATION_HEADER)
        assertEquals("备注与标签变更", HIG_DETAIL_ANNOTATION_HEADER)
        assertEquals("更多信息", HIG_DETAIL_MORE_INFO_HEADER)
    }

    // ---- hero ----

    @Test
    fun theHeroAmountExceptForSpendingCarriesItsOwnInk() {
        // The expense/income shape is two exact negations, so the canvas headline is the kind-signed magnitude.
        assertEquals("-30.00 CNY", transactionDetailHeadlineAmount(twoLegExpense()))
        assertEquals(HigDetailAmountInk.NEUTRAL, higDetailAmountInk(TransactionKind.EXPENSE))
        assertEquals(HigDetailAmountInk.INCOME, higDetailAmountInk(TransactionKind.INCOME))
        assertEquals(HigDetailAmountInk.MUTED, higDetailAmountInk(TransactionKind.ACCOUNT_TRANSFER))
        // A transfer's two exact legs carry no single unambiguous amount, so the hero states none.
        assertNull(transactionDetailHeadlineAmount(transferDetail()))
    }

    @Test
    fun theHeroSubLineIsTheExistingFrozenProjection() {
        // The §10.3 sub-line reuses the frozen projection; its currency prefix comes from the payload.
        assertEquals("CNY · 发生 2026-12-09 10:00", transactionDetailHeadlineSubLine(twoLegExpense(), UiPresentationProfile.ANDROID))
    }

    // ---- 账务事实 rows ----

    @Test
    fun theFactRowsAreTypeAndBothPersistedTimes() {
        val rows = higDetailFactRows(expenseDetail(), UiPresentationProfile.LEGACY)
        assertEquals(listOf("类型", "交易时间", "计入统计时间"), rows.map { row -> row.label })
        assertEquals("EXPENSE", rows[0].value)
        assertEquals("2026-12-09 10:00", rows[1].value)
        assertEquals("2026-12-09 11:00", rows[2].value)
        // Both profiles state the Shanghai wall clock in the unified `yyyy-MM-dd HH:mm` shape.
        val android = higDetailFactRows(expenseDetail(), UiPresentationProfile.ANDROID)
        assertEquals("支出", android[0].value)
        assertEquals("2026-12-09 10:00", android[1].value)
        assertEquals("2026-12-09 11:00", android[2].value)
    }

    @Test
    fun theCategoryChipsDeduplicateAndNeverClaimAColour() {
        val chips = higDetailCategoryChips(expenseDetail())
        assertEquals(listOf("餐饮", "交通"), chips.map { chip -> chip.label })
        assertTrue(chips.all { chip -> chip.slot == null })
        assertEquals(listOf("未分类"), higDetailCategoryChips(expenseDetail(categoryNames = emptyList())).map { chip -> chip.label })
    }

    // ---- 来源与审计 rows ----

    @Test
    fun anUnreadableVersionChainStatesItsOwnWordAndNoEdgeRows() {
        val rows = higDetailAuditRows(expenseDetail(), versionHistory = null, profile = UiPresentationProfile.ANDROID)
        assertEquals(listOf("来源", "版本"), rows.map { row -> row.label })
        assertEquals("手工创建", rows[0].value)
        assertEquals("未加载", rows[1].value)
    }

    @Test
    fun aTypedVersionFailureKeepsItsOwnCopy() {
        val rows = higDetailAuditRows(expenseDetail(), TransactionVersionHistoryResult.Unavailable, UiPresentationProfile.ANDROID)
        assertEquals("无法读取版本历史（本地数据库不可用）。", rows[1].value)
    }

    @Test
    fun aReadableChainAddsTheTwoEdgeVersions() {
        val history =
            TransactionVersionHistory(
                ledgerId = LedgerId("ledger-detail"),
                transactionId = TransactionId("tx-detail"),
                currentVersionId = TransactionVersionId("version-2"),
                versions =
                    listOf(
                        version("version-1", 1, "2026-12-01T02:00:00Z"),
                        version("version-2", 2, "2026-12-09T02:00:00Z"),
                    ),
            )
        val rows = higDetailAuditRows(expenseDetail(), TransactionVersionHistoryResult.Success(history), UiPresentationProfile.ANDROID)
        assertEquals(listOf("来源", "版本", "创建", "最近修订"), rows.map { row -> row.label })
        assertEquals("当前版本 2（共 2 个版本）", rows[1].value)
        assertEquals("版本 1 · 发生 2026-12-01 10:00", rows[2].value)
        assertEquals("版本 2 · 发生 2026-12-09 10:00", rows[3].value)
        assertEquals("当前版本 2（共 2 个版本）", higVersionSummaryText(history))
        assertEquals("版本 2 · 发生 2026-12-09 10:00", higVersionEdgeText(2, "2026-12-09 10:00"))
    }

    // ---- actions (the screen's own gate) ----

    @Test
    fun theTwoActionsExistOnlyWhenTheHostResolvedTheirCallbacks() {
        val detail = expenseDetail()
        val wired =
            detailCorrectionAffordancesVisible(
                kind = detail.kind,
                creationEntry = detail.creationEntry,
                isEffective = true,
                hasCorrectionOrigin = true,
                hasVoidTarget = true,
                importFieldCorrectionEligible = detail.importFieldCorrectionEligible,
            )
        assertTrue(wired.edit)
        assertTrue(wired.void)
        // An unwired host passes null for both callbacks: the page renders no button at all.
        val unwired =
            detailCorrectionAffordancesVisible(
                kind = detail.kind,
                creationEntry = detail.creationEntry,
                isEffective = true,
                hasCorrectionOrigin = false,
                hasVoidTarget = false,
            )
        assertEquals(false, unwired.any)
    }

    // ---- 技术信息 ----

    @Test
    fun theTechnicalAreaKeepsTheIdentifiersOfEveryLeg() {
        // 账本 ID + 交易 ID + 当前版本 ID + one 分录 ID per leg.
        assertEquals(3 + expenseDetail().legs.size, cTransactionDetailTechnicalRows(expenseDetail()).size)
        val labels = cTransactionDetailTechnicalRows(expenseDetail()).map { row -> row.label }
        assertEquals(listOf("账本 ID", "交易 ID", "当前版本 ID", "分录 ID", "分录 ID", "分录 ID"), labels)
    }

    // ---- D-S3-2-7 mask adoption on the amount-bearing rows ----

    @Test
    fun everyDetailAmountRendersMaskedWhenTheLocalSaysSo() {
        val leg = expenseDetail().legs.first()
        val amount = presentationAmountText(leg.amount.minorUnits, leg.amount.currency)
        assertEquals("-30.00 CNY", amount)
        assertEquals("-•••• CNY", higMaskedAmount(amount, masked = true))
        assertEquals(amount, higMaskedAmount(amount, masked = false))
    }

    // ---- the two data blocks §10's preamble keeps (r1 P2-11) ----

    @Test
    fun theReconciliationRowsKeepOnlyEligibleLegsAndUsePlainWords() {
        val eligible = TransactionDetailLeg(PostingId("p-food"), AccountId("acct-food"), "餐饮", Money.ofMinor(-3_000L, cny), "餐饮")
        val ineligible = TransactionDetailLeg(PostingId("p-cash"), AccountId("acct-cash"), "现金", Money.ofMinor(3_000L, cny), null)
        val detail =
            expenseDetail().copy(
                reconciliation =
                    TransactionReconciliationProjection(
                        legs =
                            listOf(
                                TransactionReconciliationLeg(leg = eligible, eligible = true, status = P408ReconciliationStatus.PENDING),
                                TransactionReconciliationLeg(leg = ineligible, eligible = false, status = null),
                            ),
                        rollup = P408ReconciliationStatus.PARTIAL,
                    ),
            )
        val rows = higReconciliationRows(detail)
        assertEquals(listOf("餐饮", "对账汇总"), rows.map { row -> row.label })
        assertEquals(listOf("还没核对", "部分匹配"), rows.map { row -> row.value })
        // No eligible leg means the whole reconciliation card is omitted.
        val none = higReconciliationRows(detail.copy(reconciliation = TransactionReconciliationProjection(legs = emptyList(), rollup = null)))
        assertTrue(none.isEmpty())
    }

    @Test
    fun theAnnotationHistoryBlockIsOmittedWhenThereIsNothingToShow() {
        // null = the read is unavailable: no block at all (no fabricated history).
        assertTrue(higAnnotationHistoryLines(annotationHistory = null, tagNameOf = null, profile = UiPresentationProfile.ANDROID).isEmpty())
        // An empty history also renders no block.
        assertTrue(higAnnotationHistoryLines(annotationHistory = emptyList(), tagNameOf = null, profile = UiPresentationProfile.ANDROID).isEmpty())
        val entry =
            TransactionAnnotationHistoryEntry(
                annotationRevision = 2,
                observedTransactionVersionId = TransactionVersionId("version-1"),
                requestId = "request-2",
                createdAt = "2026-12-09T02:00:00Z",
                tagIds = listOf(TagId("tag-food")),
                merchantId = MerchantId("merchant-1"),
            )
        val line = higAnnotationHistoryLines(annotationHistory = listOf(entry), tagNameOf = { id -> "餐饮标签-$id" }, profile = UiPresentationProfile.ANDROID).single()
        // The existing Android user line: revision + Shanghai audit clock + tags/merchant, ids folded away.
        assertTrue(line.startsWith("修订 2（"))
        assertTrue(line.contains("餐饮标签-tag-food"))
        assertTrue(line.contains("merchant-1"))
        assertTrue(!line.contains("request-2"), "the request id stays in the technical area, not the user line")
    }

    @Test
    fun theMoreInfoBlockKeepsAuditAndTechnicalRowsInsideTheFold() {
        val detail = expenseDetail()
        val rows = higMoreInfoRows(detail, versionHistory = null, profile = UiPresentationProfile.ANDROID)
        assertEquals(listOf("来源", "版本", "账本 ID", "交易 ID", "当前版本 ID", "分录 ID", "分录 ID", "分录 ID"), rows.map { row -> row.label })
        // A single or unreadable chain keeps the plain word; multiple versions name the 修改记录 nature.
        assertEquals(HIG_DETAIL_MORE_INFO_HEADER, higMoreInfoTitle(null))
        val single =
            TransactionVersionHistory(
                ledgerId = LedgerId("ledger-detail"),
                transactionId = TransactionId("tx-detail"),
                currentVersionId = TransactionVersionId("version-1"),
                versions = listOf(version("version-1", 1, "2026-12-01T02:00:00Z")),
            )
        assertEquals(HIG_DETAIL_MORE_INFO_HEADER, higMoreInfoTitle(TransactionVersionHistoryResult.Success(single)))
        val multiple =
            single.copy(
                currentVersionId = TransactionVersionId("version-2"),
                versions = listOf(version("version-1", 1, "2026-12-01T02:00:00Z"), version("version-2", 2, "2026-12-09T02:00:00Z")),
            )
        assertEquals("更多信息 · 修改记录", higMoreInfoTitle(TransactionVersionHistoryResult.Success(multiple)))
    }

    // ---- the inline toolbar's back label (r1 P2-7) ----

    @Test
    fun theBackLabelIsTheEntryTabsFrozenWord() {
        // The label rule is asserted through `higDetailBackLabelFor(tab)` — the `returnTo` → tab mapping is
        // three `is` branches over a frozen sealed domain whose variants carry whole surfaces (constructing
        // one in a test is not worth its cost), so that mapping stays code-reviewed + device-walked and is
        // registered as not automated (r2 P1-①).
        assertEquals("首页", higDetailBackLabelFor(P503Tab.HOME))
        assertEquals("账户", higDetailBackLabelFor(P503Tab.ACCOUNTS))
        assertEquals("分析", higDetailBackLabelFor(P503Tab.ANALYSIS))
        // `null` is a VALUE (the HOME entry), so this half of the mapping is covered here.
        assertEquals("首页", higDetailBackLabel(null))
    }

    // ---- fixtures -------------------------------------------------------------------------

    private fun expenseDetail(categoryNames: List<String?> = listOf("餐饮", "交通", null)): TransactionDetail {
        val names = categoryNames.ifEmpty { listOf(null, null, null) }
        return TransactionDetail(
            ledgerId = LedgerId("ledger-detail"),
            transactionId = TransactionId("tx-detail"),
            currentVersionId = TransactionVersionId("version-2"),
            kind = TransactionKind.EXPENSE,
            occurredAt = occurredAt,
            statisticsAt = statisticsAt,
            note = "午饭",
            legs =
                listOf(
                    TransactionDetailLeg(PostingId("p-food"), AccountId("acct-food"), "餐饮", Money.ofMinor(-3_000L, cny), names.getOrNull(0)),
                    TransactionDetailLeg(PostingId("p-fee"), AccountId("acct-fee"), "交通", Money.ofMinor(-200L, cny), names.getOrNull(1)),
                    TransactionDetailLeg(PostingId("p-cash"), AccountId("acct-cash"), "现金", Money.ofMinor(3_200L, cny), names.getOrNull(2)),
                ),
            creationEntry = CreationEntry.MANUAL_CREATED,
            reconciliation = TransactionReconciliationProjection(legs = emptyList(), rollup = null),
        )
    }

    private fun twoLegExpense(): TransactionDetail =
        expenseDetail().copy(
            legs =
                listOf(
                    TransactionDetailLeg(PostingId("p-food"), AccountId("acct-food"), "餐饮", Money.ofMinor(-3_000L, cny), "餐饮"),
                    TransactionDetailLeg(PostingId("p-cash"), AccountId("acct-cash"), "现金", Money.ofMinor(3_000L, cny), null),
                ),
        )

    private fun transferDetail(): TransactionDetail =
        expenseDetail().copy(
            kind = TransactionKind.ACCOUNT_TRANSFER,
            legs =
                listOf(
                    TransactionDetailLeg(PostingId("p-out"), AccountId("acct-cash"), "现金", Money.ofMinor(-10_000L, cny), null),
                    TransactionDetailLeg(PostingId("p-in"), AccountId("acct-bank"), "银行", Money.ofMinor(10_000L, cny), null),
                ),
        )

    private fun version(
        id: String,
        number: Int,
        occurred: String,
    ): TransactionVersion =
        TransactionVersion(
            id = TransactionVersionId(id),
            transactionId = TransactionId("tx-detail"),
            versionNumber = number,
            postingSetId = com.unifiedledger.domain.PostingSetId("posting-set-$number"),
            times =
                TransactionTimes(
                    occurredAt = kotlin.time.Instant.parse(occurred),
                    statisticsAt = kotlin.time.Instant.parse(occurred),
                    effectiveAt = kotlin.time.Instant.parse(occurred),
                ),
            note = null,
        )

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
        val occurredAt: kotlin.time.Instant = kotlin.time.Instant.parse("2026-12-09T02:00:00Z")
        val statisticsAt: kotlin.time.Instant = kotlin.time.Instant.parse("2026-12-09T03:00:00Z")
    }
}
