package com.unifiedledger.ui.shell

import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.domain.ExchangeRateSource
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountSummary
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.formatOriginalAmountMoneyText
import com.unifiedledger.domain.formatOriginalAmountSummary

/** Pure display projections for the secondary original-currency annotation (B13). */
data class DarkOriginalAmountRateDisplay(
    val directionText: String,
    val sourceLabel: String,
    val source: ExchangeRateSource,
)

data class DarkOriginalAmountDisplay(
    val title: String,
    val primaryLabel: String,
    val postedSettlementText: String,
    val secondaryLabel: String,
    val originalAmountText: String,
    val originalSourceLabel: String,
    val settlementStatusLabel: String,
    val sourceReportedSettlementText: String?,
    val channelText: String?,
    val rateLines: List<DarkOriginalAmountRateDisplay>,
    val rateMismatch: Boolean,
    val mismatchNotice: String?,
    val noteText: String?,
    val referenceIdText: String?,
    val accessibilityText: String,
)

data class DarkOriginalAmountHistoryDisplay(
    val annotationRevision: Long,
    val isCurrent: Boolean,
    val observedVersionText: String,
    val requestText: String,
    val createdAtText: String,
    val originalAmount: DarkOriginalAmountDisplay?,
    val accessibilityText: String,
)

internal const val DARK_ORIGINAL_AMOUNT_TITLE = "原币信息"
internal const val DARK_ORIGINAL_AMOUNT_HISTORY_TITLE = "原币信息历史"
internal const val DARK_ORIGINAL_AMOUNT_RATE_MISMATCH_NOTICE = "渠道报价与金额推导不一致，仅作参考"
internal const val DARK_ORIGINAL_AMOUNT_HISTORY_EMPTY = "暂无原币信息记录"
internal const val DARK_ORIGINAL_AMOUNT_HISTORY_FAILED = "原币信息历史暂时读取不到"

/**
 * Authoritative posted settlement amount for a detail: the positive CNY leg when present,
 * otherwise the magnitude of a single leg. It is only a display reference for derived-rate lines.
 */
internal fun darkPostedSettlementAmount(legs: List<DarkDetailLeg>): Money? {
    val positiveCny =
        legs.firstOrNull {
            it.amount.currency.code
                .uppercase() == "CNY" &&
                it.amount.minorUnits > 0L
        }
    if (positiveCny != null) return positiveCny.amount
    val single = legs.singleOrNull() ?: return null
    val minor = single.amount.minorUnits
    if (minor == 0L) return null
    return Money.ofMinor(if (minor < 0L) -minor else minor, single.amount.currency)
}

internal fun darkOriginalAmountSummary(
    info: OriginalAmountInfo,
    postedSettlementAmount: Money?,
): OriginalAmountSummary = formatOriginalAmountSummary(info, postedSettlementAmount)

internal fun darkOriginalAmountDisplay(
    info: OriginalAmountInfo,
    postedSettlementAmount: Money?,
    masked: Boolean,
): DarkOriginalAmountDisplay {
    val summary = formatOriginalAmountSummary(info, postedSettlementAmount)
    val postedText = darkDisplayAmount(summary.cnyPrimaryText, masked)
    val originalText = darkDisplayAmount(summary.originalSecondaryText, masked)
    val settlementReported =
        info.sourceReportedSettlementAmount?.let {
            darkDisplayAmount(formatOriginalAmountMoneyText(it), masked)
        }
    val rateLines =
        summary.rateLines.map { line ->
            DarkOriginalAmountRateDisplay(
                directionText = darkDisplayAmount(line.directionText, masked),
                sourceLabel = line.sourceLabel,
                source = line.source,
            )
        }
    val mismatchNotice = if (summary.rateMismatch) DARK_ORIGINAL_AMOUNT_RATE_MISMATCH_NOTICE else null
    val channel = info.channel?.trim()?.takeIf { it.isNotEmpty() }
    val note = summary.noteText?.trim()?.takeIf { it.isNotEmpty() }
    val referenceId = info.referenceId?.trim()?.takeIf { it.isNotEmpty() }
    val accessibilityParts =
        buildList {
            add("${summary.primaryLabel} $postedText")
            add("${summary.secondaryLabel} $originalText")
            add("原币来源 ${summary.originalSourceLabel}")
            add("结算状态 ${info.settlementStatus.displayLabel}")
            settlementReported?.let { add("来源结算金额 $it") }
            channel?.let { add("渠道 $it") }
            rateLines.forEach { add("${it.sourceLabel} ${it.directionText}") }
            mismatchNotice?.let(::add)
            note?.let { add("原币备注 $it") }
            referenceId?.let { add("凭证号 $it") }
        }
    return DarkOriginalAmountDisplay(
        title = DARK_ORIGINAL_AMOUNT_TITLE,
        primaryLabel = summary.primaryLabel,
        postedSettlementText = postedText,
        secondaryLabel = summary.secondaryLabel,
        originalAmountText = originalText,
        originalSourceLabel = summary.originalSourceLabel,
        settlementStatusLabel = info.settlementStatus.displayLabel,
        sourceReportedSettlementText = settlementReported,
        channelText = channel,
        rateLines = rateLines,
        rateMismatch = summary.rateMismatch,
        mismatchNotice = mismatchNotice,
        noteText = note,
        referenceIdText = referenceId,
        accessibilityText = darkDisplayAmount(accessibilityParts.joinToString("；"), masked),
    )
}

internal fun darkOriginalAmountHistoryItems(
    history: List<TransactionAnnotationHistoryEntry>?,
): List<DarkOriginalAmountHistoryItem> {
    if (history == null) return emptyList()
    val currentRevision = history.maxOfOrNull { it.annotationRevision }
    return history.map { entry ->
        DarkOriginalAmountHistoryItem(
            annotationRevision = entry.annotationRevision,
            isCurrent = entry.annotationRevision == currentRevision,
            observedTransactionVersionId = entry.observedTransactionVersionId,
            requestId = entry.requestId,
            createdAt = entry.createdAt,
            originalAmountInfo = entry.originalAmountInfo,
        )
    }
}

internal fun darkOriginalAmountHistoryDisplays(
    items: List<DarkOriginalAmountHistoryItem>,
    currentVersionId: TransactionVersionId?,
    postedSettlementAmount: Money?,
    masked: Boolean,
): List<DarkOriginalAmountHistoryDisplay> =
    items.map { item ->
        val info = item.originalAmountInfo
        val postedForEntry =
            if (info != null && currentVersionId != null && item.observedTransactionVersionId == currentVersionId) {
                postedSettlementAmount
            } else {
                null
            }
        val display = info?.let { darkOriginalAmountDisplay(it, postedForEntry, masked) }
        val metadata =
            buildList {
                add("注解 ${item.annotationRevision}" + if (item.isCurrent) " · 当前" else "")
                display?.let { add(it.accessibilityText) }
                if (display == null) add("未记录原币信息")
                add("交易版本 ${item.observedTransactionVersionId.value}")
                add("请求 ${item.requestId}")
                add("时间 ${item.createdAt}")
            }
        DarkOriginalAmountHistoryDisplay(
            annotationRevision = item.annotationRevision,
            isCurrent = item.isCurrent,
            observedVersionText = item.observedTransactionVersionId.value,
            requestText = item.requestId,
            createdAtText = item.createdAt,
            originalAmount = display,
            accessibilityText = darkDisplayAmount(metadata.joinToString("；"), masked),
        )
    }
