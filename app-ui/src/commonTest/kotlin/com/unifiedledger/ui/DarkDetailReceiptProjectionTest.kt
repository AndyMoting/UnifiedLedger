package com.unifiedledger.ui

import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT
import com.unifiedledger.ui.shell.DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT
import com.unifiedledger.ui.shell.DARK_DETAIL_TIME_MISSING_TEXT
import com.unifiedledger.ui.shell.DarkDetailEvidenceSource
import com.unifiedledger.ui.shell.DarkDetailLeg
import com.unifiedledger.ui.shell.DarkDetailNavigationStep
import com.unifiedledger.ui.shell.DarkDetailReceiptSectionKind
import com.unifiedledger.ui.shell.DarkDetailRelationInput
import com.unifiedledger.ui.shell.DarkDetailRelationKind
import com.unifiedledger.ui.shell.DarkLedgerAmountLine
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkSearchResultItem
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTimelineEventType
import com.unifiedledger.ui.shell.DarkTransactionAnnotation
import com.unifiedledger.ui.shell.DarkTransactionDetailData
import com.unifiedledger.ui.shell.DarkVersionHistoryItem
import com.unifiedledger.ui.shell.darkDetailContentReady
import com.unifiedledger.ui.shell.darkDetailMerchantAccumulationLines
import com.unifiedledger.ui.shell.darkDetailMerchantAccumulationTitle
import com.unifiedledger.ui.shell.darkDetailMerchantFilterCondition
import com.unifiedledger.ui.shell.darkDetailMerchantHistoryCountText
import com.unifiedledger.ui.shell.darkDetailMerchantHistoryRowClickable
import com.unifiedledger.ui.shell.darkDetailMerchantHistoryRows
import com.unifiedledger.ui.shell.darkDetailMerchantHistorySummaryText
import com.unifiedledger.ui.shell.darkDetailNavigationBack
import com.unifiedledger.ui.shell.darkDetailNavigationCurrent
import com.unifiedledger.ui.shell.darkDetailNavigationPush
import com.unifiedledger.ui.shell.darkDetailReceipt
import com.unifiedledger.ui.shell.darkDetailStatisticsMonth
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkDetailReceiptProjectionTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val txId = TransactionId("tx-receipt-1")
    private val versionId = TransactionVersionId("v-1")
    private val occurred = Instant.parse("2026-12-10T02:00:00Z")
    private val statistics = Instant.parse("2026-12-10T02:00:00Z")

    private fun historyItem(
        number: Int,
        isCurrent: Boolean = number == 1,
        occurredText: String = "2026-12-10 10:00",
        statisticsText: String = "2026-12-10 10:00",
        note: String? = "午饭",
    ): DarkVersionHistoryItem =
        DarkVersionHistoryItem(
            versionNumber = number,
            isCurrent = isCurrent,
            occurredAtText = occurredText,
            statisticsAtText = statisticsText,
            noteText = note,
        )

    private fun detail(
        note: String? = "午饭",
        legs: List<DarkDetailLeg> =
            listOf(
                DarkDetailLeg("餐饮支出", "餐饮", Money.ofMinor(1_234L, cny)),
                DarkDetailLeg("银行卡", "餐饮", Money.ofMinor(-1_234L, cny)),
            ),
        versionHistory: List<DarkVersionHistoryItem> = listOf(historyItem(1)),
        versionHistoryError: String? = null,
        occurredAtText: String = "2026-12-10 10:00",
        statisticsAtText: String = "2026-12-10 10:00",
        occurredAt: Instant? = occurred,
        statisticsAt: Instant? = statistics,
        creationEntryLabel: String = "手工创建",
    ): DarkTransactionDetailData =
        DarkTransactionDetailData(
            transactionId = txId,
            kind = TransactionKind.EXPENSE,
            kindLabel = "支出",
            legs = legs,
            occurredAtText = occurredAtText,
            statisticsAtText = statisticsAtText,
            creationEntryLabel = creationEntryLabel,
            note = note,
            canVoid = true,
            currentVersionId = versionId,
            versionHistory = versionHistory,
            versionHistoryError = versionHistoryError,
            occurredAt = occurredAt,
            statisticsAt = statisticsAt,
        )

    private fun singleLegDetail(note: String? = "午饭"): DarkTransactionDetailData =
        detail(
            note = note,
            legs = listOf(DarkDetailLeg("银行卡", "餐饮", Money.ofMinor(-1_234L, cny))),
        )

    private fun searchItem(
        id: String,
        title: String,
        minorUnits: Long,
    ): DarkSearchResultItem =
        DarkSearchResultItem(
            transactionId = TransactionId(id),
            headerText = title,
            kindLabel = "支出",
            statisticsText = "2026-12-10 10:00",
            categoryBadges = listOf("餐饮"),
            remainingBadgesText = null,
            hasUnclassified = false,
            amountLines = listOf(DarkLedgerAmountLine("银行卡", minorUnits, cny)),
            amountAbsenceText = null,
        )

    @Test
    fun plainManualTransactionEmitsOnlyItsFactualVersionAndNoRefundPaymentOrReconciliationNodes() {
        val receipt = darkDetailReceipt(detail(note = "备注里写了退款、支付、对账与 12.34，但都不是关系"))
        assertEquals(1, receipt.timeline.size)
        val event = receipt.timeline.single()
        assertEquals(DarkTimelineEventType.VERSION_CREATED, event.eventType)
        assertEquals(DarkDetailEvidenceSource.VERSION_HISTORY, event.evidenceSource)
        assertEquals("版本 1（当前）", event.evidenceLabel)
        assertTrue(event.isCurrentVersion)
        assertFalse(event.timeMissing)
        assertFalse(event.navigable)
        assertNull(event.target)
        assertEquals(DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT, event.targetText)
        assertTrue(receipt.relatedRecords.isEmpty())
        assertTrue(
            receipt.timeline.none {
                it.eventType == DarkTimelineEventType.REFUND_LINKED ||
                    it.eventType == DarkTimelineEventType.REFUND_ORIGINAL ||
                    it.eventType == DarkTimelineEventType.RELATED_RECORD
            },
        )
        assertEquals(
            listOf(
                DarkDetailReceiptSectionKind.AMOUNT,
                DarkDetailReceiptSectionKind.TIME,
                DarkDetailReceiptSectionKind.DETAILS,
                DarkDetailReceiptSectionKind.TAGS,
                DarkDetailReceiptSectionKind.EVIDENCE,
            ),
            receipt.sections.map { it.kind },
        )
    }

    @Test
    fun editingOnceAddsExactlyOneFactualVersionEntry() {
        val before = darkDetailReceipt(detail(versionHistory = listOf(historyItem(1))))
        val after =
            darkDetailReceipt(
                detail(
                    versionHistory =
                        listOf(
                            historyItem(1, isCurrent = false, note = "午饭"),
                            historyItem(2, isCurrent = true, note = "午饭改备注"),
                        ),
                ),
            )
        assertEquals(1, before.timeline.size)
        assertEquals(2, after.timeline.size)
        assertEquals(
            listOf(DarkTimelineEventType.VERSION_CREATED, DarkTimelineEventType.VERSION_REVISED),
            after.timeline.map { it.eventType },
        )
        assertEquals(listOf(1, 2), after.timeline.map { it.versionNumber })
        assertFalse(after.timeline[0].isCurrentVersion)
        assertTrue(after.timeline[1].isCurrentVersion)
        assertEquals("午饭改备注", after.timeline[1].noteText)
        assertEquals(before.timeline.single().id, after.timeline.first().id)
    }

    @Test
    fun missingTimestampsAreMarkedExplicitlyAndNeverInvented() {
        val receipt =
            darkDetailReceipt(
                detail(
                    versionHistory = listOf(historyItem(1, occurredText = "", statisticsText = "")),
                    occurredAtText = "",
                    statisticsAtText = "2026-12-10 10:00",
                ),
            )
        val event = receipt.timeline.single()
        assertTrue(event.timeMissing)
        assertTrue(event.timestamp.isMissing)
        assertNull(event.timestamp.occurredAtText)
        assertNull(event.timestamp.statisticsAtText)
        assertEquals(DARK_DETAIL_TIME_MISSING_TEXT, event.timeText)
        assertEquals("时间未记录", event.timeText)
        val timeSection = receipt.sections.first { it.kind == DarkDetailReceiptSectionKind.TIME }
        val occurredLine = timeSection.lines.first { it.label == "资金发生时间" }
        val statisticsLine = timeSection.lines.first { it.label == "统计时间" }
        assertTrue(occurredLine.missing)
        assertEquals(DARK_DETAIL_TIME_MISSING_TEXT, occurredLine.value)
        assertFalse(statisticsLine.missing)
        assertEquals("2026-12-10 10:00", statisticsLine.value)
    }

    @Test
    fun accountingTimeAndSettlementTimeStayOnSeparateLinesWhenBothExist() {
        val receipt = darkDetailReceipt(detail())
        val timeSection = receipt.sections.first { it.kind == DarkDetailReceiptSectionKind.TIME }
        assertEquals(listOf("统计时间", "资金发生时间"), timeSection.lines.map { it.label })
        assertEquals(listOf("2026-12-10 10:00", "2026-12-10 10:00"), timeSection.lines.map { it.value })
        assertEquals(listOf(false, false), timeSection.lines.map { it.missing })
    }

    @Test
    fun signedAmountLeadsTheReceiptAndMaskingHidesAllAmountDigits() {
        val unmasked = darkDetailReceipt(singleLegDetail())
        assertEquals("-12.34 CNY", unmasked.leadingSignedAmountText)
        assertEquals(DarkDetailReceiptSectionKind.AMOUNT, unmasked.sections.first().kind)
        assertEquals(
            "-12.34 CNY",
            unmasked.sections
                .first()
                .lines
                .single()
                .value,
        )
        assertEquals(-1_234L, unmasked.amountLines.single().minorUnits)
        assertEquals("CNY", unmasked.amountLines.single().currencyCode)

        val masked = darkDetailReceipt(singleLegDetail(), masked = true)
        assertEquals("-•••• CNY", masked.leadingSignedAmountText)
        val amountSection = masked.sections.first { it.kind == DarkDetailReceiptSectionKind.AMOUNT }
        assertTrue(amountSection.lines.none { line -> line.value.any { it in '0'..'9' } })
        assertTrue(masked.amountLines.none { line -> line.signedText.any { it in '0'..'9' } })
        // Masking never drops the factual time lines or the source evidence.
        assertEquals(
            2,
            masked.sections
                .first { it.kind == DarkDetailReceiptSectionKind.TIME }
                .lines.size,
        )
        assertTrue(
            masked.sections
                .first { it.kind == DarkDetailReceiptSectionKind.EVIDENCE }
                .lines
                .any { it.label == "来源" },
        )
        assertFalse(
            unmasked.sections
                .first { it.kind == DarkDetailReceiptSectionKind.DETAILS }
                .lines
                .any { it.value.contains("12.34") },
        )
    }

    @Test
    fun authorizedRelationsAddRealTimelineNodesAndMissingTargetsAreNotClickable() {
        val target = TransactionId("tx-refund-1")
        val receipt =
            darkDetailReceipt(
                detail = detail(),
                relations =
                    listOf(
                        DarkDetailRelationInput(
                            relationKind = DarkDetailRelationKind.REFUND_LINKED,
                            targetTransactionId = target,
                            occurredAtText = "2026-12-11 09:00",
                            statisticsAtText = "2026-12-11 09:00",
                            evidenceLabel = "退款关联记录",
                            relationNote = "关联退款",
                        ),
                    ),
            )
        val related = receipt.relatedRecords.single()
        assertEquals(target, related.targetTransactionId)
        assertTrue(related.navigable)
        assertFalse(related.timeMissing)
        val relationEvent = receipt.timeline.last()
        assertEquals(DarkTimelineEventType.REFUND_LINKED, relationEvent.eventType)
        assertEquals(DarkDetailEvidenceSource.REFUND_LINK, relationEvent.evidenceSource)
        assertEquals("退款关联记录", relationEvent.evidenceLabel)
        assertEquals(target, relationEvent.target?.transactionId)
        assertTrue(relationEvent.navigable)
        assertTrue(
            receipt.sections
                .first { it.kind == DarkDetailReceiptSectionKind.EVIDENCE }
                .lines
                .any { it.label == "相关记录" },
        )

        val nonNavigable =
            darkDetailReceipt(
                detail = detail(),
                relations =
                    listOf(
                        DarkDetailRelationInput(
                            relationKind = DarkDetailRelationKind.RELATED,
                            targetTransactionId = null,
                            occurredAtText = "2026-12-11 09:00",
                        ),
                    ),
            )
        val record = nonNavigable.relatedRecords.single()
        assertFalse(record.navigable)
        assertEquals(DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT, record.targetText)
        val event = nonNavigable.timeline.last()
        assertEquals(DarkTimelineEventType.RELATED_RECORD, event.eventType)
        assertFalse(event.navigable)
        assertNull(event.target)
        assertEquals(DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT, event.targetText)
    }

    @Test
    fun relationWithoutRealTimestampOrAuthorizationIsCleanlyOmittedOrMarked() {
        val missingTime =
            darkDetailReceipt(
                detail = detail(),
                relations =
                    listOf(
                        DarkDetailRelationInput(
                            relationKind = DarkDetailRelationKind.REFUND_ORIGINAL,
                            targetTransactionId = TransactionId("tx-original"),
                        ),
                    ),
            )
        val record = missingTime.relatedRecords.single()
        assertTrue(record.timeMissing)
        assertEquals(DARK_DETAIL_TIME_MISSING_TEXT, record.timeText)
        assertTrue(record.navigable)
        // T13: no relation timeline node without a real time field.
        assertEquals(listOf(DarkTimelineEventType.VERSION_CREATED), missingTime.timeline.map { it.eventType })

        val unauthorized =
            darkDetailReceipt(
                detail = detail(),
                relations =
                    listOf(
                        DarkDetailRelationInput(
                            relationKind = DarkDetailRelationKind.REFUND_LINKED,
                            targetTransactionId = TransactionId("tx-secret"),
                            occurredAtText = "2026-12-11 09:00",
                            authorized = false,
                        ),
                    ),
            )
        assertTrue(unauthorized.relatedRecords.isEmpty())
        assertEquals(listOf(DarkTimelineEventType.VERSION_CREATED), unauthorized.timeline.map { it.eventType })
    }

    @Test
    fun receiptTagsAndMerchantNameResolveByStableIdWithoutMixingSameNameMerchants() {
        val merchantA = MerchantId("m-a")
        val merchantB = MerchantId("m-b")
        val catalog =
            DarkTagMerchantCatalog(
                tags = listOf(darkTagMerchantItem(CatalogItemKind.TAG, "t-food", "午餐")),
                merchants =
                    listOf(
                        darkTagMerchantItem(CatalogItemKind.MERCHANT, "m-a", "同名商家"),
                        darkTagMerchantItem(CatalogItemKind.MERCHANT, "m-b", "同名商家"),
                    ),
                counterparties = emptyList(),
                catalogItemVersion = 3L,
            )
        val annotation =
            DarkTransactionAnnotation(
                transactionId = txId,
                tagIds = setOf(TagId("t-food")),
                merchantId = merchantB,
                annotationRevision = 1L,
                currentVersionId = versionId,
                retainedTagIds = setOf(TagId("t-food")),
                retainedMerchantId = merchantB,
            )
        val receipt = darkDetailReceipt(detail = detail(), annotation = annotation, catalog = catalog)
        assertEquals(merchantB, receipt.merchantId)
        assertEquals("同名商家", receipt.merchantName)
        val tagsSection = receipt.sections.first { it.kind == DarkDetailReceiptSectionKind.TAGS }
        assertEquals("午餐", tagsSection.lines.first { it.label == "标签" }.value)
        assertEquals("同名商家", tagsSection.lines.first { it.label == "商家" }.value)
        assertEquals(merchantB, darkDetailMerchantFilterCondition(merchantB).merchantId)
        assertEquals(merchantA, darkDetailMerchantFilterCondition(merchantA).merchantId)
        assertFalse(darkDetailMerchantFilterCondition(merchantB).let { it.merchantId == merchantA })
    }

    @Test
    fun merchantHistoryRowsFilterByStableIdAndMaskAmountsWithoutLeakingTotals() {
        val merchantA = MerchantId("m-a")
        val merchantB = MerchantId("m-b")
        val rowA = darkTagMerchantFilterEntry("tx-a", 1_234L, emptyList(), "2026-12-10T02:00:00Z", darkTagMerchantExpenseId).row
        val rowB = darkTagMerchantFilterEntry("tx-b", 9_999L, emptyList(), "2026-12-11T02:00:00Z", darkTagMerchantExpenseId).row
        val entries =
            listOf(
                DarkTagMerchantFilterEntry(
                    row = rowA,
                    tagIds = emptyList(),
                    merchantId = merchantA,
                    searchItem = searchItem("tx-a", "同名商家 · 支出", -1_234L),
                ),
                DarkTagMerchantFilterEntry(
                    row = rowB,
                    tagIds = emptyList(),
                    merchantId = merchantB,
                    searchItem = searchItem("tx-b", "同名商家 · 支出", -9_999L),
                ),
            )
        val rows = darkDetailMerchantHistoryRows(entries, merchantA, masked = false, currentTransactionId = TransactionId("tx-a"))
        assertEquals(listOf(TransactionId("tx-a")), rows.map { it.transactionId })
        assertTrue(rows.single().isCurrentTransaction)
        assertTrue(rows.none { it.transactionId == TransactionId("tx-b") })
        assertEquals(listOf("银行卡 -12.34 CNY"), rows.single().amountLines)
        // Amounts are projected from exact minor units through the shared display formatter.
        val maskedRows = darkDetailMerchantHistoryRows(entries, merchantA, masked = true)
        assertEquals(listOf("银行卡 -•••• CNY"), maskedRows.single().amountLines)
        assertTrue(maskedRows.all { row -> row.amountLines.all { line -> line.none { it in '0'..'9' } } })

        val accumulation =
            DarkMerchantMonthlyAccumulation(
                merchantId = merchantA,
                month = YearMonth(2026, 12),
                netExpenseByCurrency = mapOf(cny to 12_345L),
                transactionCount = 2,
            )
        val title = darkDetailMerchantAccumulationTitle(YearMonth(2026, 12))
        assertTrue(title.contains("月度累计"))
        assertTrue(title.contains("2026年12月"))
        assertFalse(title.contains("全部"))
        val unmaskedLines = darkDetailMerchantAccumulationLines(accumulation, masked = false)
        assertEquals(listOf("123.45 CNY"), unmaskedLines)
        val maskedLines = darkDetailMerchantAccumulationLines(accumulation, masked = true)
        assertEquals(listOf("•••• CNY"), maskedLines)
        assertTrue(maskedLines.none { line -> line.any { it in '0'..'9' } })
    }

    @Test
    fun maskedMerchantHistorySummaryAndCountBannerHideExactCounts() {
        assertEquals("已加载 2 笔", darkDetailMerchantHistorySummaryText(loaded = 2, masked = false))
        assertEquals("已加载 2 笔 · 共 7 笔", darkDetailMerchantHistoryCountText(loaded = 2, total = 7L, masked = false))
        assertEquals("已加载 2 笔", darkDetailMerchantHistoryCountText(loaded = 2, total = null, masked = false))

        val maskedSummary = darkDetailMerchantHistorySummaryText(loaded = 2, masked = true)
        val maskedBanner = darkDetailMerchantHistoryCountText(loaded = 2, total = 7L, masked = true)
        val maskedBannerWithoutTotal = darkDetailMerchantHistoryCountText(loaded = 2, total = null, masked = true)
        assertEquals(DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT, maskedSummary)
        assertEquals(DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT, maskedBanner)
        assertEquals(DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT, maskedBannerWithoutTotal)
        // Masked copy must not vary with the underlying counts or carry any digits.
        assertEquals(maskedSummary, darkDetailMerchantHistorySummaryText(loaded = 99, masked = true))
        assertEquals(maskedBanner, darkDetailMerchantHistoryCountText(loaded = 99, total = 123_456L, masked = true))
        assertFalse(maskedSummary.any { it in '0'..'9' })
        assertFalse(maskedBanner.any { it in '0'..'9' })
    }

    @Test
    fun currentMerchantHistoryRowDoesNotExposeAClickAction() {
        assertFalse(darkDetailMerchantHistoryRowClickable(isCurrentTransaction = true))
        assertTrue(darkDetailMerchantHistoryRowClickable(isCurrentTransaction = false))
        assertFalse(darkDetailMerchantHistoryRowClickable(isCurrentTransaction = false, navigationEnabled = false))
        assertFalse(darkDetailMerchantHistoryRowClickable(isCurrentTransaction = true, navigationEnabled = false))
        assertTrue(darkDetailMerchantHistoryRowClickable(isCurrentTransaction = false, navigationEnabled = true))
    }

    @Test
    fun loadedDetailStaysContentReadyWhileReloadFlagsFlip() {
        assertFalse(darkDetailContentReady(null))
        assertTrue(darkDetailContentReady(detail()))
    }

    @Test
    fun statisticsMonthUsesReportingZoneAndMissingTimesReturnNull() {
        val detail =
            detail(statisticsAt = Instant.parse("2026-03-31T16:30:00Z"))
        assertEquals(YearMonth(2026, 4), darkDetailStatisticsMonth(detail))
        assertNull(darkDetailStatisticsMonth(detail(statisticsAt = null)))
        assertNull(darkDetailStatisticsMonth(null))
    }

    @Test
    fun navigationStackIsBoundedAndRejectsSelfAndCyclePushes() {
        val root = TransactionId("tx-root")
        val a = TransactionId("tx-a")
        val b = TransactionId("tx-b")
        val c = TransactionId("tx-c")
        assertNull(darkDetailNavigationPush(root, emptyList(), root))
        val withA = darkDetailNavigationPush(root, emptyList(), a)
        assertEquals(listOf(a), withA)
        assertEquals(a, darkDetailNavigationCurrent(root, withA.orEmpty()))
        val withB = darkDetailNavigationPush(root, withA.orEmpty(), b)
        assertEquals(listOf(a, b), withB)
        // Ancestor / current / root cycles are all rejected.
        assertNull(darkDetailNavigationPush(root, withB.orEmpty(), root))
        assertNull(darkDetailNavigationPush(root, withB.orEmpty(), a))
        assertNull(darkDetailNavigationPush(root, withB.orEmpty(), b))
        // Depth 3 total records means only two related pushes; the third related record is refused.
        assertNull(darkDetailNavigationPush(root, withB.orEmpty(), c))
        assertNull(darkDetailNavigationPush(root, withA.orEmpty(), b, maxDepth = 2))
        // Back pops the trail and only closes the overlay at the root receipt.
        val pop = darkDetailNavigationBack(withB.orEmpty())
        assertTrue(pop is DarkDetailNavigationStep.Pop)
        assertEquals(listOf(a), (pop as DarkDetailNavigationStep.Pop).trail)
        assertEquals(DarkDetailNavigationStep.Pop(emptyList()), darkDetailNavigationBack(listOf(a)))
        assertEquals(DarkDetailNavigationStep.CloseOverlay, darkDetailNavigationBack(emptyList()))
    }

    @Test
    fun loadedDetailWithVersionHistoryErrorKeepsReceiptAndShowsSectionError() {
        val detail =
            detail(
                versionHistory = emptyList(),
                versionHistoryError = "版本历史不可用：交易数据不一致。",
                creationEntryLabel = "导入创建",
            )
        val receipt = darkDetailReceipt(detail)
        assertEquals("版本历史不可用：交易数据不一致。", receipt.timelineError)
        assertFalse(receipt.versionHistoryAvailable)
        assertTrue(receipt.timeline.isEmpty())
        assertEquals("-12.34 CNY", receipt.amountLines.last().signedText)
        assertTrue(
            receipt.sections
                .first { it.kind == DarkDetailReceiptSectionKind.EVIDENCE }
                .lines
                .any { it.label == "版本历史" && it.missing },
        )
    }
}
