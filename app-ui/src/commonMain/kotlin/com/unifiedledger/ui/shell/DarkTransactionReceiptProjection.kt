package com.unifiedledger.ui.shell

import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.p8ReportingDay
import kotlinx.datetime.YearMonth

/**
 * B09-13-01: pure receipt projection. The timeline starts from the already-projected version rows
 * and adds only authorized relations that carry a real timestamp. Nothing is ever inferred from
 * note text, and a missing time is marked explicitly instead of invented.
 */
internal fun darkDetailTimelineTimestamp(
    occurredAtText: String?,
    statisticsAtText: String?,
): DarkTimelineTimestamp =
    DarkTimelineTimestamp(
        occurredAtText = occurredAtText?.trim()?.takeIf { it.isNotEmpty() },
        statisticsAtText = statisticsAtText?.trim()?.takeIf { it.isNotEmpty() },
    )

internal fun darkDetailVersionTimelineEvents(
    versionHistory: List<DarkVersionHistoryItem>,
): List<DarkTimelineEvent> =
    versionHistory
        .sortedBy { it.versionNumber }
        .map { item ->
            val eventType =
                if (item.versionNumber <= 1) {
                    DarkTimelineEventType.VERSION_CREATED
                } else {
                    DarkTimelineEventType.VERSION_REVISED
                }
            DarkTimelineEvent(
                id = "version:${item.versionNumber}",
                eventType = eventType,
                title = eventType.label,
                timestamp = darkDetailTimelineTimestamp(item.occurredAtText, item.statisticsAtText),
                evidenceSource = DarkDetailEvidenceSource.VERSION_HISTORY,
                evidenceLabel = "版本 ${item.versionNumber}" + if (item.isCurrent) "（当前）" else "",
                noteText = item.noteText?.trim()?.takeIf { it.isNotEmpty() },
                versionNumber = item.versionNumber,
                isCurrentVersion = item.isCurrent,
                target = null,
            )
        }

internal fun darkDetailRelationTimelineEvents(
    relations: List<DarkDetailRelationInput>,
): List<DarkTimelineEvent> =
    relations.filter { it.authorized }.mapIndexedNotNull { index, relation ->
        val timestamp = darkDetailTimelineTimestamp(relation.occurredAtText, relation.statisticsAtText)
        // T13: a relation without a real time field is omitted from the timeline instead of
        // receiving a fabricated timestamp; it still stays visible in 「相关记录」.
        if (timestamp.isMissing) return@mapIndexedNotNull null
        val eventType =
            when (relation.relationKind) {
                DarkDetailRelationKind.REFUND_LINKED -> DarkTimelineEventType.REFUND_LINKED
                DarkDetailRelationKind.REFUND_ORIGINAL -> DarkTimelineEventType.REFUND_ORIGINAL
                DarkDetailRelationKind.RELATED -> DarkTimelineEventType.RELATED_RECORD
            }
        val targetId = relation.targetTransactionId
        DarkTimelineEvent(
            id = "relation:${relation.relationKind.name}:${targetId?.value ?: index}",
            eventType = eventType,
            title = relation.relationKind.label,
            timestamp = timestamp,
            evidenceSource = relation.evidenceSource,
            evidenceLabel =
                relation.evidenceLabel?.trim()?.takeIf { it.isNotEmpty() }
                    ?: relation.evidenceSource.label,
            noteText = relation.relationNote?.trim()?.takeIf { it.isNotEmpty() },
            target =
                targetId?.let { id ->
                    DarkTimelineNavigationTarget(
                        transactionId = id,
                        relationKind = relation.relationKind,
                        label = relation.relationKind.label,
                    )
                },
        )
    }

internal fun darkDetailTimelineEvents(
    detail: DarkTransactionDetailData,
    relations: List<DarkDetailRelationInput> = emptyList(),
): List<DarkTimelineEvent> =
    darkDetailVersionTimelineEvents(detail.versionHistory) +
        darkDetailRelationTimelineEvents(relations)

internal fun darkDetailRelatedRecords(
    relations: List<DarkDetailRelationInput>,
): List<DarkRelatedRecord> =
    relations.filter { it.authorized }.map { relation ->
        val occurred = relation.occurredAtText?.trim()?.takeIf { it.isNotEmpty() }
        val statistics = relation.statisticsAtText?.trim()?.takeIf { it.isNotEmpty() }
        val targetId = relation.targetTransactionId
        DarkRelatedRecord(
            relationKind = relation.relationKind,
            title = relation.relationKind.label,
            targetTransactionId = targetId,
            occurredAtText = occurred,
            statisticsAtText = statistics,
            evidenceSource = relation.evidenceSource,
            evidenceLabel =
                relation.evidenceLabel?.trim()?.takeIf { it.isNotEmpty() }
                    ?: relation.evidenceSource.label,
            timeMissing = occurred == null && statistics == null,
            navigable = targetId != null,
            noteText = relation.relationNote?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

private fun darkReceiptTimeLine(
    label: String,
    rawText: String?,
): DarkDetailReceiptLine {
    val text = rawText?.trim().orEmpty()
    return if (text.isEmpty()) {
        DarkDetailReceiptLine(label = label, value = DARK_DETAIL_TIME_MISSING_TEXT, missing = true)
    } else {
        DarkDetailReceiptLine(label = label, value = text)
    }
}

internal fun darkDetailReceipt(
    detail: DarkTransactionDetailData,
    annotation: DarkTransactionAnnotation? = null,
    catalog: DarkTagMerchantCatalog? = null,
    relations: List<DarkDetailRelationInput> = emptyList(),
    masked: Boolean = false,
): DarkDetailReceipt {
    val amountLines =
        detail.legs.map { leg ->
            DarkDetailReceiptAmountLine(
                accountName = leg.accountName,
                categoryText = leg.categoryText,
                minorUnits = leg.amount.minorUnits,
                currencyCode = leg.amount.currency.code,
                signedText = darkDetailSignedAmount(leg, masked),
            )
        }
    val leadingSignedAmountText = amountLines.singleOrNull()?.signedText
    val accountText =
        detail.legs
            .map { it.accountName }
            .distinct()
            .joinToString("、")
            .ifBlank { "—" }
    val categoryText =
        detail.legs
            .map { it.categoryText }
            .distinct()
            .joinToString("、")
            .ifBlank { "未分类" }
    val noteText = detail.note?.trim()?.takeIf { it.isNotEmpty() } ?: "无备注"
    val tagNames =
        annotation
            ?.tagIds
            ?.map { darkSearchTagName(catalog, it) }
            ?.sorted()
            .orEmpty()
    val merchantId = annotation?.merchantId
    val merchantName = merchantId?.let { darkSearchMerchantName(catalog, it) }
    val relatedRecords = darkDetailRelatedRecords(relations)
    val timeline = darkDetailTimelineEvents(detail, relations)
    val versionHistoryError = detail.versionHistoryError
    val versionEvidenceLine =
        if (versionHistoryError != null) {
            DarkDetailReceiptLine(label = "版本历史", value = versionHistoryError, missing = true)
        } else {
            DarkDetailReceiptLine(label = "版本历史", value = "共 ${detail.versionHistory.size} 个版本")
        }
    val originalAmountLines =
        detail.originalAmountInfo
            ?.let { info ->
                val display =
                    darkOriginalAmountDisplay(
                        info = info,
                        postedSettlementAmount = darkPostedSettlementAmount(detail.legs),
                        masked = masked,
                    )
                buildList {
                    add(DarkDetailReceiptLine(label = "原币金额", value = display.originalAmountText))
                    add(DarkDetailReceiptLine(label = "原币来源", value = display.originalSourceLabel))
                    add(DarkDetailReceiptLine(label = "结算状态", value = display.settlementStatusLabel))
                    display.sourceReportedSettlementText?.let { add(DarkDetailReceiptLine(label = "来源结算金额", value = it)) }
                    display.channelText?.let { add(DarkDetailReceiptLine(label = "渠道", value = it)) }
                    display.rateLines.forEach { line ->
                        add(DarkDetailReceiptLine(label = "原币汇率（${line.sourceLabel}）", value = line.directionText))
                    }
                    display.mismatchNotice?.let { add(DarkDetailReceiptLine(label = "汇率提示", value = it)) }
                    display.noteText?.let { add(DarkDetailReceiptLine(label = "原币备注", value = it)) }
                    display.referenceIdText?.let { add(DarkDetailReceiptLine(label = "凭证号", value = it)) }
                }
            }.orEmpty()
    val sections =
        listOf(
            DarkDetailReceiptSection(
                kind = DarkDetailReceiptSectionKind.AMOUNT,
                title = "金额",
                lines =
                    amountLines.mapIndexed { index, line ->
                        DarkDetailReceiptLine(
                            label = if (amountLines.size == 1) "金额" else "金额 ${index + 1}",
                            value = line.signedText,
                        )
                    },
            ),
            DarkDetailReceiptSection(
                kind = DarkDetailReceiptSectionKind.TIME,
                title = "时间",
                lines =
                    listOf(
                        darkReceiptTimeLine("统计时间", detail.statisticsAtText),
                        darkReceiptTimeLine("资金发生时间", detail.occurredAtText),
                    ),
            ),
            DarkDetailReceiptSection(
                kind = DarkDetailReceiptSectionKind.DETAILS,
                title = "交易信息",
                lines =
                    listOf(
                        DarkDetailReceiptLine(label = "类型", value = detail.kindLabel),
                        DarkDetailReceiptLine(label = "账户", value = accountText),
                        DarkDetailReceiptLine(label = "分类", value = categoryText),
                        DarkDetailReceiptLine(label = "备注", value = noteText),
                    ) + originalAmountLines,
            ),
            DarkDetailReceiptSection(
                kind = DarkDetailReceiptSectionKind.TAGS,
                title = "标签与商家",
                lines =
                    listOf(
                        DarkDetailReceiptLine(
                            label = "标签",
                            value = tagNames.joinToString("、").ifBlank { "无标签" },
                        ),
                        DarkDetailReceiptLine(
                            label = "商家",
                            value = merchantName ?: "未关联商家",
                        ),
                    ),
            ),
            DarkDetailReceiptSection(
                kind = DarkDetailReceiptSectionKind.EVIDENCE,
                title = "来源与证据",
                lines =
                    listOfNotNull(
                        DarkDetailReceiptLine(label = "来源", value = detail.creationEntryLabel),
                        versionEvidenceLine,
                        relatedRecords.takeIf { it.isNotEmpty() }?.let { records ->
                            DarkDetailReceiptLine(label = "相关记录", value = "共 ${records.size} 条")
                        },
                    ),
            ),
        )
    return DarkDetailReceipt(
        transactionId = detail.transactionId,
        kindLabel = detail.kindLabel,
        leadingSignedAmountText = leadingSignedAmountText,
        amountLines = amountLines,
        sections = sections,
        timeline = timeline,
        timelineError = versionHistoryError,
        relatedRecords = relatedRecords,
        versionHistoryAvailable = versionHistoryError == null && detail.versionHistory.isNotEmpty(),
        merchantId = merchantId,
        merchantName = merchantName,
    )
}

internal fun darkDetailStatisticsMonth(detail: DarkTransactionDetailData?): YearMonth? =
    detail?.statisticsAt?.let { instant ->
        val date = p8ReportingDay(instant)
        YearMonth(date.year, date.monthNumber)
    }

/** Strictly stable-ID keyed merchant condition; no display name ever participates. */
internal fun darkDetailMerchantFilterCondition(merchantId: MerchantId): TagMerchantFilterCondition =
    TagMerchantFilterCondition(
        tagIds = emptySet(),
        tagMatch = TagMerchantTagMatchMode.Any,
        merchantId = merchantId,
    )

internal fun darkDetailMerchantHistoryRows(
    entries: List<DarkTagMerchantFilterEntry>,
    merchantId: MerchantId,
    masked: Boolean = false,
    currentTransactionId: TransactionId? = null,
): List<DarkDetailMerchantHistoryRow> =
    entries
        .filter { it.merchantId == merchantId }
        .map { entry ->
            val item = entry.searchItem
            DarkDetailMerchantHistoryRow(
                transactionId = entry.row.transactionId,
                title = item?.headerText?.takeIf { it.isNotBlank() } ?: "交易记录",
                timeText = item?.statisticsText.orEmpty(),
                amountLines = item?.amountLines?.map { darkSearchResultAmountLineText(it, masked) }.orEmpty(),
                amountAbsenceText = item?.amountAbsenceText,
                isCurrentTransaction = entry.row.transactionId == currentTransactionId,
            )
        }

internal fun darkDetailMerchantAccumulationTitle(month: YearMonth): String = "$DARK_DETAIL_MERCHANT_ACCUMULATION_TITLE · ${darkSearchMonthLabel(month)}"

internal fun darkDetailMerchantAccumulationLines(
    accumulation: DarkMerchantMonthlyAccumulation,
    masked: Boolean = false,
): List<String> = darkSearchMerchantAccumulationAmountLines(accumulation, masked = masked)

internal fun darkDetailMerchantAccumulationDisclosure(
    accumulation: DarkMerchantMonthlyAccumulation,
): String = darkSearchMerchantAccumulationDisclosure(accumulation)

internal fun darkDetailMerchantHistoryCountText(
    loaded: Int,
    total: Long?,
    masked: Boolean = false,
): String =
    when {
        masked -> DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT
        total != null -> "已加载 $loaded 笔 · 共 $total 笔"
        else -> "已加载 $loaded 笔"
    }

internal fun darkDetailMerchantHistorySummaryText(
    loaded: Int,
    masked: Boolean = false,
): String =
    if (masked) {
        DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT
    } else {
        "已加载 $loaded 笔"
    }

/** The current transaction is already open; its history row must not expose a dead button. */
internal fun darkDetailMerchantHistoryRowClickable(
    isCurrentTransaction: Boolean,
    navigationEnabled: Boolean = true,
): Boolean = !isCurrentTransaction && navigationEnabled

internal fun darkDetailNavigationCurrent(
    rootTransactionId: TransactionId,
    trail: List<TransactionId>,
): TransactionId = trail.lastOrNull() ?: rootTransactionId

/**
 * B09-13-02: bounded related-record navigation. Self, repeated ancestor (cycle) and max-depth
 * pushes are rejected by returning null, so a relation cycle can never build an infinite stack.
 */
internal fun darkDetailNavigationPush(
    rootTransactionId: TransactionId,
    trail: List<TransactionId>,
    targetTransactionId: TransactionId,
    maxDepth: Int = DARK_DETAIL_NAVIGATION_MAX_DEPTH,
): List<TransactionId>? {
    val current = trail.lastOrNull() ?: rootTransactionId
    if (targetTransactionId == current) return null
    if (targetTransactionId == rootTransactionId || targetTransactionId in trail) return null
    if (maxDepth <= 1 || trail.size >= maxDepth - 1) return null
    return trail + targetTransactionId
}

internal fun darkDetailNavigationBack(trail: List<TransactionId>): DarkDetailNavigationStep =
    if (trail.isEmpty()) {
        DarkDetailNavigationStep.CloseOverlay
    } else {
        DarkDetailNavigationStep.Pop(trail.dropLast(1))
    }
