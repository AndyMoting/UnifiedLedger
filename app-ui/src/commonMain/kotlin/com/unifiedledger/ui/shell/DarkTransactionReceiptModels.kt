package com.unifiedledger.ui.shell

import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TransactionId

// B09-13-01/02/03: pure receipt, factual timeline, related-record and same-merchant projections.
// Every money value below stays in exact Long minor units or pre-formatted exact text; no binary
// floating point is ever used. Missing times stay explicit and are never replaced by a guess.

internal const val DARK_DETAIL_TIME_MISSING_TEXT: String = "时间未记录"
internal const val DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT: String = "不可跳转"
internal const val DARK_DETAIL_RELATED_TITLE: String = "相关记录"
internal const val DARK_DETAIL_RELATED_EMPTY_TEXT: String = "暂无相关记录"
internal const val DARK_DETAIL_RELATED_UNWIRED_TEXT: String = "暂未接入相关记录读取"
internal const val DARK_DETAIL_RELATED_LOADING_TEXT: String = "正在读取相关记录…"
internal const val DARK_DETAIL_RELATED_ERROR_TEXT: String = "暂时无法读取相关记录，请稍后重试"
internal const val DARK_DETAIL_MERCHANT_HISTORY_TITLE: String = "同商户历史"
internal const val DARK_DETAIL_MERCHANT_HISTORY_ALL_TIME_TEXT: String = "全部时间"
internal const val DARK_DETAIL_MERCHANT_HISTORY_LOADING_TEXT: String = "正在读取同商户历史…"
internal const val DARK_DETAIL_MERCHANT_HISTORY_LOADING_MORE_TEXT: String = "正在加载更多…"
internal const val DARK_DETAIL_MERCHANT_HISTORY_EMPTY_TEXT: String = "暂无同商户记录"
internal const val DARK_DETAIL_MERCHANT_HISTORY_LOAD_MORE_TEXT: String = "加载更多"
internal const val DARK_DETAIL_MERCHANT_HISTORY_NO_MERCHANT_TEXT: String = "未关联商家，不读取同商户历史"
internal const val DARK_DETAIL_MERCHANT_HISTORY_UNAVAILABLE_TEXT: String = "暂时无法读取同商户历史，请稍后重试"
internal const val DARK_DETAIL_MERCHANT_HISTORY_COUNT_MASKED_TEXT: String = "笔数已隐藏"
internal const val DARK_DETAIL_MERCHANT_ACCUMULATION_TITLE: String = "同商户月度累计"
internal const val DARK_DETAIL_MERCHANT_ACCUMULATION_MASKED_TEXT: String = "金额已隐藏"
internal const val DARK_DETAIL_MERCHANT_ACCUMULATION_LOADING_TEXT: String = "正在读取同商户月度累计…"
internal const val DARK_DETAIL_MERCHANT_ACCUMULATION_MISSING_MONTH_TEXT: String = "缺少统计时间，未读取月度累计"
internal const val DARK_DETAIL_MERCHANT_ACCUMULATION_UNAVAILABLE_TEXT: String = "暂时无法读取同商户月度累计，请稍后重试"
internal const val DARK_DETAIL_SECTION_RETRY_TEXT: String = "重试"

internal enum class DarkDetailEvidenceSource(
    val label: String,
) {
    VERSION_HISTORY("版本历史"),
    REFUND_LINK("退款关联"),
    LINK_RELATION("关联记录"),
}

internal enum class DarkDetailRelationKind(
    val label: String,
) {
    REFUND_LINKED("关联退款"),
    REFUND_ORIGINAL("原支出"),
    RELATED("关联记录"),
}

internal enum class DarkTimelineEventType(
    val label: String,
) {
    VERSION_CREATED("创建记录"),
    VERSION_REVISED("修改记录"),
    REFUND_LINKED("关联退款"),
    REFUND_ORIGINAL("原支出"),
    RELATED_RECORD("关联记录"),
}

/** Optional factual time of one timeline event; missing stays explicit, never fabricated. */
internal data class DarkTimelineTimestamp(
    val occurredAtText: String? = null,
    val statisticsAtText: String? = null,
) {
    val isMissing: Boolean
        get() = occurredAtText.isNullOrBlank() && statisticsAtText.isNullOrBlank()

    fun displayLines(): List<String> {
        val lines = ArrayList<String>(2)
        occurredAtText?.takeIf { it.isNotBlank() }?.let { lines.add("发生 $it") }
        statisticsAtText?.takeIf { it.isNotBlank() }?.let { lines.add("统计 $it") }
        return lines
    }

    val displayText: String
        get() = if (isMissing) DARK_DETAIL_TIME_MISSING_TEXT else displayLines().joinToString(" · ")
}

/** Authorized navigable target of a timeline event or related record. */
internal data class DarkTimelineNavigationTarget(
    val transactionId: TransactionId,
    val relationKind: DarkDetailRelationKind,
    val label: String,
)

internal data class DarkTimelineEvent(
    val id: String,
    val eventType: DarkTimelineEventType,
    val title: String,
    val timestamp: DarkTimelineTimestamp,
    val evidenceSource: DarkDetailEvidenceSource,
    val evidenceLabel: String,
    val noteText: String? = null,
    val versionNumber: Int? = null,
    val isCurrentVersion: Boolean = false,
    val target: DarkTimelineNavigationTarget? = null,
) {
    val timeMissing: Boolean
        get() = timestamp.isMissing

    val navigable: Boolean
        get() = target != null

    val timeText: String
        get() = timestamp.displayText

    val evidenceText: String
        get() = "${evidenceSource.label} · $evidenceLabel"

    val targetText: String
        get() = target?.let { "查看${it.label}" } ?: DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT
}

/**
 * Raw authorized refund/link relation supplied by an actual read model. A relation without an
 * authorized flag never enters the projection; a missing target stays visible but non-clickable.
 */
internal data class DarkDetailRelationInput(
    val relationKind: DarkDetailRelationKind,
    val targetTransactionId: TransactionId? = null,
    val occurredAtText: String? = null,
    val statisticsAtText: String? = null,
    val evidenceSource: DarkDetailEvidenceSource = DarkDetailEvidenceSource.REFUND_LINK,
    val evidenceLabel: String? = null,
    val relationNote: String? = null,
    val authorized: Boolean = true,
)

internal data class DarkRelatedRecord(
    val relationKind: DarkDetailRelationKind,
    val title: String,
    val targetTransactionId: TransactionId?,
    val occurredAtText: String?,
    val statisticsAtText: String?,
    val evidenceSource: DarkDetailEvidenceSource,
    val evidenceLabel: String,
    val timeMissing: Boolean,
    val navigable: Boolean,
    val noteText: String? = null,
) {
    val timeText: String
        get() =
            if (timeMissing) {
                DARK_DETAIL_TIME_MISSING_TEXT
            } else {
                val lines = ArrayList<String>(2)
                occurredAtText?.takeIf { it.isNotBlank() }?.let { lines.add("发生 $it") }
                statisticsAtText?.takeIf { it.isNotBlank() }?.let { lines.add("统计 $it") }
                lines.joinToString(" · ")
            }

    val targetText: String
        get() = if (navigable) "查看记录" else DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT
}

internal data class DarkDetailReceiptAmountLine(
    val accountName: String,
    val categoryText: String,
    val minorUnits: Long,
    val currencyCode: String,
    val signedText: String,
)

internal enum class DarkDetailReceiptSectionKind {
    AMOUNT,
    TIME,
    DETAILS,
    TAGS,
    EVIDENCE,
}

internal data class DarkDetailReceiptLine(
    val label: String,
    val value: String,
    val missing: Boolean = false,
)

internal data class DarkDetailReceiptSection(
    val kind: DarkDetailReceiptSectionKind,
    val title: String,
    val lines: List<DarkDetailReceiptLine>,
)

internal data class DarkDetailReceipt(
    val transactionId: TransactionId,
    val kindLabel: String,
    val leadingSignedAmountText: String?,
    val amountLines: List<DarkDetailReceiptAmountLine>,
    val sections: List<DarkDetailReceiptSection>,
    val timeline: List<DarkTimelineEvent>,
    val timelineError: String?,
    val relatedRecords: List<DarkRelatedRecord>,
    val versionHistoryAvailable: Boolean,
    val merchantId: MerchantId?,
    val merchantName: String?,
)

internal data class DarkDetailMerchantHistoryRow(
    val transactionId: TransactionId,
    val title: String,
    val timeText: String,
    val amountLines: List<String>,
    val amountAbsenceText: String?,
    val isCurrentTransaction: Boolean,
)

internal data class DarkDetailHistoryKey(
    val transactionId: TransactionId?,
    val merchantId: MerchantId?,
    val ledgerId: LedgerId?,
    val ledgerGenerationKey: Int,
)

internal const val DARK_DETAIL_NAVIGATION_MAX_DEPTH: Int = 3

internal sealed interface DarkDetailNavigationStep {
    data class Pop(
        val trail: List<TransactionId>,
    ) : DarkDetailNavigationStep

    data object CloseOverlay : DarkDetailNavigationStep
}
