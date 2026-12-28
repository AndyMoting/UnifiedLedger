package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.application.ForecastExclusionReason
import com.unifiedledger.application.ForecastHorizon
import com.unifiedledger.application.ForecastItemKind
import com.unifiedledger.application.ForecastItemStatus
import com.unifiedledger.application.ForecastProjectionResult
import com.unifiedledger.application.ForecastSourceItem
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme

/*
 * B15 (T20) Insights ASSETS cashflow forecast surface and read-only source detail.
 *
 * The chart itself is the already-merged privacy-gated ForecastDualLineChart, called verbatim.
 * Opening a source only opens a read-only detail dialog: no write gateway, no quick-entry sheet,
 * no ledger mutation and no navigation side effect is reachable from this file.
 */

internal const val DARK_INSIGHTS_FORECAST_UNAVAILABLE_MESSAGE = "当前暂不支持读取现金流预测"
internal const val DARK_INSIGHTS_FORECAST_FAILED_MESSAGE = "现金流预测读取失败，请稍后再试"
internal const val DARK_INSIGHTS_FORECAST_LOADING_MESSAGE = "正在读取现金流预测…"
internal const val DARK_INSIGHTS_FORECAST_INVALID_MESSAGE = "现金流预测数据不一致，暂时无法展示"
internal const val DARK_INSIGHTS_FORECAST_EMPTY_MESSAGE = "暂无资产账户可用于预测"
internal const val DARK_INSIGHTS_FORECAST_MASKED_TEXT = "预测详情已隐藏"

internal const val FORECAST_SOURCE_DETAIL_TITLE = "预测来源详情"
internal const val FORECAST_SOURCE_DETAIL_READ_ONLY_NOTE = "只读查看，不会修改账目或生成记账"
internal const val FORECAST_SOURCE_DETAIL_INCLUDED_STATUS = "已计入预测"
internal const val FORECAST_SOURCE_DETAIL_EXCLUDED_STATUS = "未计入预测"
internal const val FORECAST_SOURCE_DETAIL_MASKED_ACCESSIBILITY_TEXT = "预测来源详情已隐藏"
internal const val FORECAST_SOURCE_DETAIL_CLOSE_TEXT = "关闭"

internal const val FORECAST_HORIZON_30_LABEL = "30天"
internal const val FORECAST_HORIZON_90_LABEL = "90天"
internal const val FORECAST_ACCOUNT_FILTER_ALL_LABEL = "全部"

/** The forecast read result of the Insights ASSETS theme. */
sealed interface DarkInsightsForecastResult {
    data class Ready(
        val result: ForecastProjectionResult.Ready,
    ) : DarkInsightsForecastResult

    data object Empty : DarkInsightsForecastResult

    data class Failed(
        val message: String,
    ) : DarkInsightsForecastResult

    data object Unavailable : DarkInsightsForecastResult
}

/** Read-only detail model of one forecast source item (privacy-masked when [masked] is true). */
internal data class DarkInsightsForecastSourceDetail(
    val dateText: String,
    val labelText: String,
    val included: Boolean,
    val statusText: String,
    val exclusionReasonLabel: String?,
    val amountText: String,
    val linkedTransactionReference: String?,
    val readOnlyNote: String,
    val masked: Boolean,
    val accessibilityText: String,
)

private fun forecastSourceExclusionReason(
    item: ForecastSourceItem,
    result: ForecastProjectionResult.Ready?,
): ForecastExclusionReason? {
    val excluded =
        result?.excludedItems?.firstOrNull { excluded ->
            excluded.occurrenceKey == item.occurrenceKey && excluded.date == item.date
        }
    if (excluded != null) return excluded.reason
    if (result != null) {
        val included =
            result.includedItems.any { included ->
                included.occurrenceKey == item.occurrenceKey && included.date == item.date
            }
        if (included) return null
        if (item.accountId !in result.includedAccountIds) return ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE
    }
    return when (item.status) {
        ForecastItemStatus.LINKED_CONFIRMED -> ForecastExclusionReason.ALREADY_LINKED_CONFIRMED
        ForecastItemStatus.CANCELLED -> ForecastExclusionReason.CANCELLED
        ForecastItemStatus.SKIPPED -> ForecastExclusionReason.SKIPPED
        ForecastItemStatus.INTERNAL_TRANSFER -> ForecastExclusionReason.INTERNAL_TRANSFER_NET_ZERO
        ForecastItemStatus.OVERDUE_UNCONFIRMED -> ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION
        ForecastItemStatus.OPEN -> {
            val expectedKind =
                item.kind == ForecastItemKind.EXPECTED_INCOME || item.kind == ForecastItemKind.EXPECTED_OTHER_EXPENSE
            if (expectedKind && !item.selectedForExpected) ForecastExclusionReason.NOT_SELECTED else null
        }
    }
}

/**
 * Builds the read-only source detail. When [masked] is true every textual field that may carry
 * digits goes through [maskAmountText] and the accessibility tree carries only the fixed hidden
 * notice (zero leaked amounts/dates/ids).
 */
internal fun darkInsightsForecastSourceDetail(
    item: ForecastSourceItem,
    result: ForecastProjectionResult.Ready?,
    masked: Boolean,
): DarkInsightsForecastSourceDetail {
    val reason = forecastSourceExclusionReason(item, result)
    val reasonLabel = reason?.let(::forecastExclusionReasonLabel)
    val included = reason == null
    val statusText = if (included) FORECAST_SOURCE_DETAIL_INCLUDED_STATUS else FORECAST_SOURCE_DETAIL_EXCLUDED_STATUS
    val dateText = if (masked) maskAmountText(item.date.toString()) else item.date.toString()
    val labelText = if (masked) maskAmountText(item.label) else item.label
    val rawAmountText = forecastChartAmountText(item.amountMinor)
    val amountText = if (masked) maskAmountText(rawAmountText) else rawAmountText
    val linkedReference =
        item.linkedTransactionId?.let { transactionId ->
            if (masked) maskAmountText(transactionId) else transactionId
        }
    val accessibilityText =
        if (masked) {
            FORECAST_SOURCE_DETAIL_MASKED_ACCESSIBILITY_TEXT
        } else {
            buildString {
                append(FORECAST_SOURCE_DETAIL_TITLE)
                append("，日期 ")
                append(dateText)
                append("，来源 ")
                append(labelText)
                append("，")
                append(statusText)
                if (reasonLabel != null) {
                    append("，")
                    append(reasonLabel)
                }
                append("，金额 ")
                append(amountText)
                if (linkedReference != null) {
                    append("，关联正式账目 ")
                    append(linkedReference)
                }
                append("，")
                append(FORECAST_SOURCE_DETAIL_READ_ONLY_NOTE)
            }
        }
    return DarkInsightsForecastSourceDetail(
        dateText = dateText,
        labelText = labelText,
        included = included,
        statusText = statusText,
        exclusionReasonLabel = reasonLabel,
        amountText = amountText,
        linkedTransactionReference = linkedReference,
        readOnlyNote = FORECAST_SOURCE_DETAIL_READ_ONLY_NOTE,
        masked = masked,
        accessibilityText = accessibilityText,
    )
}

/**
 * Local read-only selection state for one forecast source item. It has no gateway, no write
 * method and no quick-entry hook: opening a detail only selects the item for display.
 */
internal class DarkInsightsForecastDetailState {
    var selectedItem by mutableStateOf<ForecastSourceItem?>(null)
        private set

    fun openSource(item: ForecastSourceItem) {
        selectedItem = item
    }

    fun dismiss() {
        selectedItem = null
    }

    fun detailFor(
        result: ForecastProjectionResult.Ready?,
        masked: Boolean,
    ): DarkInsightsForecastSourceDetail? = selectedItem?.let { item -> darkInsightsForecastSourceDetail(item, result, masked) }
}

@Composable
internal fun DarkInsightsForecastSection(controller: DarkInsightsController) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val detailState = remember { DarkInsightsForecastDetailState() }
    val result = controller.forecastResult
    val ready = (result as? DarkInsightsForecastResult.Ready)?.result
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = FORECAST_CHART_TITLE,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            ForecastChoiceChip(
                label = FORECAST_HORIZON_30_LABEL,
                selected = controller.selectedForecastHorizon == ForecastHorizon.DAYS_30,
                onClick = { controller.selectForecastHorizon(ForecastHorizon.DAYS_30) },
            )
            ForecastChoiceChip(
                label = FORECAST_HORIZON_90_LABEL,
                selected = controller.selectedForecastHorizon == ForecastHorizon.DAYS_90,
                onClick = { controller.selectForecastHorizon(ForecastHorizon.DAYS_90) },
            )
        }
        if (controller.forecastAccountIds.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ForecastChoiceChip(
                    label = FORECAST_ACCOUNT_FILTER_ALL_LABEL,
                    selected = controller.selectedForecastAccountIds.isEmpty(),
                    onClick = controller::clearForecastAccountFilter,
                )
                controller.forecastAccountIds.forEach { accountId ->
                    val selected = AccountId(accountId) in controller.selectedForecastAccountIds
                    ForecastChoiceChip(
                        label = accountId,
                        selected = selected,
                        onClick = { controller.toggleForecastAccount(AccountId(accountId)) },
                    )
                }
            }
        }
        when (result) {
            null -> DarkInsightsMessageCard(text = DARK_INSIGHTS_FORECAST_LOADING_MESSAGE)
            DarkInsightsForecastResult.Unavailable ->
                DarkInsightsMessageCard(text = DARK_INSIGHTS_FORECAST_UNAVAILABLE_MESSAGE)
            is DarkInsightsForecastResult.Failed ->
                DarkInsightsFailedCard(
                    message = result.message,
                    onRetry = controller::retryForecast,
                )
            DarkInsightsForecastResult.Empty ->
                DarkInsightsMessageCard(text = DARK_INSIGHTS_FORECAST_EMPTY_MESSAGE)
            is DarkInsightsForecastResult.Ready ->
                ForecastDualLineChart(
                    result = result.result,
                    onRetry = controller::retryForecast,
                    onOpenSourceDetail = { item -> detailState.openSource(item) },
                )
        }
        val detail = detailState.detailFor(ready, masked)
        if (detail != null) {
            DarkInsightsForecastSourceDetailDialog(
                detail = detail,
                onDismiss = detailState::dismiss,
            )
        }
    }
}

@Composable
private fun ForecastChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = label,
        color = if (selected) colors.accentText else colors.ink2,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier =
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) colors.accentSoft else colors.surface3)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun DarkInsightsForecastSourceDetailDialog(
    detail: DarkInsightsForecastSourceDetail,
    onDismiss: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .padding(16.dp)
                    .semantics { contentDescription = detail.accessibilityText },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = FORECAST_SOURCE_DETAIL_TITLE,
                color = colors.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (detail.masked) {
                Text(
                    text = DARK_INSIGHTS_FORECAST_MASKED_TEXT,
                    color = colors.ink2,
                    fontSize = 13.sp,
                )
            } else {
                Text(text = "日期 ${detail.dateText}", color = colors.ink2, fontSize = 13.sp)
                Text(text = "来源 ${detail.labelText}", color = colors.ink2, fontSize = 13.sp)
                Text(text = detail.statusText, color = colors.ink, fontSize = 13.sp)
                detail.exclusionReasonLabel?.let { reason ->
                    Text(text = reason, color = colors.muted, fontSize = 12.sp)
                }
                Text(text = "金额 ${detail.amountText}", color = colors.ink2, fontSize = 13.sp)
                detail.linkedTransactionReference?.let { reference ->
                    Text(text = "关联正式账目 $reference", color = colors.ink2, fontSize = 12.sp)
                }
                Text(text = detail.readOnlyNote, color = colors.muted, fontSize = 11.sp)
            }
            QuietSurfaceButton(
                text = FORECAST_SOURCE_DETAIL_CLOSE_TEXT,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
