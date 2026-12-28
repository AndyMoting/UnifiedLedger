package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ForecastExcludedItem
import com.unifiedledger.application.ForecastExclusionReason
import com.unifiedledger.application.ForecastProjectionResult
import com.unifiedledger.application.ForecastSeriesPoint
import com.unifiedledger.application.ForecastSourceItem
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlin.math.roundToInt

/*
 * B15-20-03 standalone privacy-gated dual-line chart core (T20).
 *
 * Pure presentation helpers plus one read-only Composable. It renders the two forecast
 * lines from the application-layer projection result only: no ledger write, no budget use,
 * no navigation side effect (a selected point only offers a detail callback). Privacy is
 * the exact existing pattern: darkShouldRenderChartData(masked) gates all data geometry and
 * DarkPrivacyChartPlaceholder replaces the whole card while masked.
 */

internal const val FORECAST_CHART_TITLE: String = "现金流预测"
internal const val FORECAST_CHART_CONSERVATIVE_LABEL: String = "保守线"
internal const val FORECAST_CHART_EXPECTED_LABEL: String = "预计线"
internal const val FORECAST_CHART_EMPTY_TEXT: String = "暂无待发生项目"
internal const val FORECAST_CHART_RETRY_TEXT: String = "重试"
internal const val FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT: String = "现金流预测图已隐藏"
internal const val FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT: String = "两条预测线均已隐藏"

/** One signed y-domain in exact minor units: [minMinor] is the bottom and [maxMinor] the top. */
internal data class ForecastChartYDomain(
    val minMinor: Long,
    val maxMinor: Long,
) {
    val isFlat: Boolean get() = minMinor == maxMinor
    val crossesZero: Boolean get() = minMinor < 0L && maxMinor > 0L
}

/**
 * Builds the signed y-domain for a raw value list. The sign is kept: a negative trajectory
 * gets a negative domain (never abs() and never a zero-floor rewrite). A single value is a
 * valid, flat domain; callers render it at the vertical centre with
 * [forecastChartNormalizedY]. Returns null only for an empty list.
 */
internal fun forecastChartYDomain(values: List<Long>): ForecastChartYDomain? {
    if (values.isEmpty()) return null
    var minMinor = values[0]
    var maxMinor = values[0]
    for (value in values) {
        if (value < minMinor) minMinor = value
        if (value > maxMinor) maxMinor = value
    }
    return ForecastChartYDomain(minMinor = minMinor, maxMinor = maxMinor)
}

/**
 * Signed y-domain over the currently visible lines of a trajectory. Invisible lines never
 * contribute; when both lines are hidden there is no domain. A single-point (or all-equal)
 * trajectory is valid and flat — it is not dropped.
 */
internal fun forecastChartYDomain(
    points: List<ForecastSeriesPoint>,
    showConservative: Boolean = true,
    showExpected: Boolean = true,
): ForecastChartYDomain? {
    if (!showConservative && !showExpected) return null
    val values = ArrayList<Long>(points.size * 2)
    for (point in points) {
        if (showConservative) values.add(point.conservativeMinor)
        if (showExpected) values.add(point.expectedMinor)
    }
    return forecastChartYDomain(values)
}

/**
 * Maps one minor-unit value into the [0, 1] vertical fraction of [domain] (0 = bottom).
 * Flat domains map to the centre so a one-point or all-equal trajectory still draws.
 *
 * Relative distances are taken as exact ULong differences BEFORE converting to Float, so
 * the full Long range is safe: Long.MAX_VALUE - 1 and Long.MAX_VALUE stay distinct instead
 * of collapsing to the same Float.
 */
internal fun forecastChartNormalizedY(
    valueMinor: Long,
    domain: ForecastChartYDomain,
): Float {
    if (domain.isFlat) return 0.5f
    if (valueMinor <= domain.minMinor) return 0f
    if (valueMinor >= domain.maxMinor) return 1f
    val relative = valueMinor.toULong() - domain.minMinor.toULong()
    val span = domain.maxMinor.toULong() - domain.minMinor.toULong()
    if (span == 0uL) return 0.5f
    val fraction = relative.toFloat() / span.toFloat()
    if (fraction.isNaN()) return 0.5f
    return fraction.coerceIn(0f, 1f)
}

internal fun forecastChartNormalizedY(
    valueMinor: Long,
    minMinor: Long,
    maxMinor: Long,
): Float = forecastChartNormalizedY(valueMinor, ForecastChartYDomain(minMinor, maxMinor))

/** Snaps a horizontal 0..1 chart fraction to the nearest point index (null when empty). */
internal fun forecastChartNearestPointIndex(
    xFractionFromLeft: Float,
    pointCount: Int,
): Int? {
    if (pointCount <= 0) return null
    if (pointCount == 1) return 0
    if (xFractionFromLeft.isNaN()) return null
    val clamped = xFractionFromLeft.coerceIn(0f, 1f)
    return (clamped * (pointCount - 1).toFloat()).roundToInt().coerceIn(0, pointCount - 1)
}

/** Plain exact minor-unit text for the readout and accessibility strings (no Float formatting). */
internal fun forecastChartAmountText(amountMinor: Long): String = "$amountMinor 分"

/** Human wording for one inclusion/exclusion reason in the point detail readout. */
internal fun forecastExclusionReasonLabel(reason: ForecastExclusionReason): String =
    when (reason) {
        ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE -> "账户不在预测范围"
        ForecastExclusionReason.ALREADY_LINKED_CONFIRMED -> "已入账匹配"
        ForecastExclusionReason.CANCELLED -> "已取消"
        ForecastExclusionReason.SKIPPED -> "已跳过"
        ForecastExclusionReason.INTERNAL_TRANSFER_NET_ZERO -> "内部转账，净影响为零"
        ForecastExclusionReason.DIFFERENT_CURRENCY -> "币种不同"
        ForecastExclusionReason.OUTSIDE_HORIZON -> "超出预测范围"
        ForecastExclusionReason.NOT_SELECTED -> "未选中"
        ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION -> "逾期待确认"
    }

/**
 * Visible summary for overdue-unconfirmed occurrences awaiting review. Such occurrences are
 * never dropped from the chart surface. The summary obeys the same privacy gate as the
 * chart lines: when [masked] is true or both [showConservative] and [showExpected] are
 * false, the text carries no amount.
 */
internal fun forecastPendingReviewSummaryText(
    items: List<ForecastExcludedItem>,
    masked: Boolean,
    showConservative: Boolean,
    showExpected: Boolean,
): String {
    if (items.isEmpty()) return ""
    if (masked) return FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT
    if (!showConservative && !showExpected) return FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT
    return items.joinToString("；") { item ->
        "逾期待确认 ${item.date} ${item.label} ${forecastChartAmountText(item.amountMinor)}（${forecastExclusionReasonLabel(item.reason)}）"
    }
}

/**
 * Items included at [point], matched by the full (date, occurrenceKey) identity — a bare
 * occurrence key can repeat across dates and must not pull another date's item in.
 */
internal fun forecastPointIncludedItems(
    result: ForecastProjectionResult.Ready,
    point: ForecastSeriesPoint,
): List<ForecastSourceItem> = result.includedItems.filter { item -> item.date == point.date && item.occurrenceKey in point.contributingKeys }

/**
 * Privacy-safe accessibility text for the whole chart.
 *
 * Hard privacy rule: when [masked] is true OR both lines are hidden, the returned string
 * carries ZERO amounts and no stale values — only a fixed hidden notice. When exactly one
 * line is visible, only that line's values may appear (the hidden line is not mentioned).
 */
internal fun forecastChartAccessibilityText(
    result: ForecastProjectionResult,
    masked: Boolean,
    showConservative: Boolean,
    showExpected: Boolean,
): String {
    if (masked) return FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT
    if (!showConservative && !showExpected) return FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT
    return when (result) {
        is ForecastProjectionResult.Ready -> {
            if (!result.hasUpcomingItems) {
                val pendingReviewCount = result.pendingReviewItems.size
                return if (pendingReviewCount == 0) {
                    FORECAST_CHART_EMPTY_TEXT
                } else {
                    "$FORECAST_CHART_EMPTY_TEXT；另有 $pendingReviewCount 项逾期待确认"
                }
            }
            val lastPoint = result.points.lastOrNull()
            val parts = ArrayList<String>()
            parts.add(FORECAST_CHART_TITLE)
            if (lastPoint != null) parts.add("${result.asOfDate} 至 ${lastPoint.date}")
            parts.add("起点 ${forecastChartAmountText(result.startingBalanceMinor)}")
            if (showConservative) parts.add("${FORECAST_CHART_CONSERVATIVE_LABEL}期末 ${forecastChartAmountText(result.endConservativeMinor)}")
            if (showExpected) parts.add("${FORECAST_CHART_EXPECTED_LABEL}期末 ${forecastChartAmountText(result.endExpectedMinor)}")
            parts.add("共 ${result.points.size} 个点，可点选拐点查看详情")
            parts.joinToString("，")
        }
        is ForecastProjectionResult.Overflow -> "现金流预测数据溢出，请重试"
        is ForecastProjectionResult.InvalidInput -> "现金流预测数据无效，请重试"
        ForecastProjectionResult.Empty -> FORECAST_CHART_EMPTY_TEXT
    }
}

/** Privacy-safe accessibility text for one selected point (also zero amounts when hidden). */
internal fun forecastPointAccessibilityText(
    point: ForecastSeriesPoint,
    masked: Boolean,
    showConservative: Boolean,
    showExpected: Boolean,
): String {
    if (masked) return FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT
    if (!showConservative && !showExpected) return FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT
    val parts = ArrayList<String>()
    parts.add(point.date.toString())
    if (showConservative) parts.add("${FORECAST_CHART_CONSERVATIVE_LABEL} ${forecastChartAmountText(point.conservativeMinor)}")
    if (showExpected) parts.add("${FORECAST_CHART_EXPECTED_LABEL} ${forecastChartAmountText(point.expectedMinor)}")
    if (point.contributingKeys.isNotEmpty()) parts.add("计入 ${point.contributingKeys.joinToString("、")}")
    return parts.joinToString("，")
}

/**
 * Standalone dual-line forecast chart: both 保守线 and 预计线, two independent legend toggles,
 * tap/select inflection point (date, included/excluded items, detail only), empty state
 * "暂无待发生项目", error/retry state and the darkShouldRenderChartData(masked) privacy gate.
 *
 * Read-only: [onSelectPoint] and [onOpenSourceDetail] are notification callbacks only; this
 * composable never writes the ledger and never consumes a formal budget.
 */
@Composable
fun ForecastDualLineChart(
    result: ForecastProjectionResult,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onSelectPoint: (ForecastSeriesPoint) -> Unit = {},
    onOpenSourceDetail: (ForecastSourceItem) -> Unit = {},
) {
    val masked = LocalAmountMask.current
    if (!darkShouldRenderChartData(masked)) {
        DarkPrivacyChartPlaceholder(title = FORECAST_CHART_TITLE, modifier = modifier)
        return
    }
    when (result) {
        is ForecastProjectionResult.Ready ->
            ForecastDualLineChartReady(
                result = result,
                modifier = modifier,
                onSelectPoint = onSelectPoint,
                onOpenSourceDetail = onOpenSourceDetail,
            )
        is ForecastProjectionResult.Overflow ->
            ForecastChartMessageCard(
                message = "现金流预测数据溢出，请重试。",
                onRetry = onRetry,
                modifier = modifier,
            )
        is ForecastProjectionResult.InvalidInput ->
            ForecastChartMessageCard(
                message = "现金流预测数据无效，请重试。",
                onRetry = onRetry,
                modifier = modifier,
            )
        ForecastProjectionResult.Empty -> ForecastEmptyCard(modifier = modifier)
    }
}

@Composable
private fun ForecastDualLineChartReady(
    result: ForecastProjectionResult.Ready,
    modifier: Modifier,
    onSelectPoint: (ForecastSeriesPoint) -> Unit,
    onOpenSourceDetail: (ForecastSourceItem) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    var showConservative by remember(result) { mutableStateOf(true) }
    var showExpected by remember(result) { mutableStateOf(true) }
    var selectedIndex by remember(result) { mutableStateOf<Int?>(null) }
    val selectedPoint = selectedIndex?.let { result.points.getOrNull(it) }
    val chartDescription = forecastChartAccessibilityText(result, masked, showConservative, showExpected)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface2)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = FORECAST_CHART_TITLE,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            val lastDate =
                result.points
                    .lastOrNull()
                    ?.date
                    ?.toString() ?: result.asOfDate.toString()
            Text(
                text = "预测截至 $lastDate",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        if (result.hasUpcomingItems) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForecastLegendToggle(
                    label = FORECAST_CHART_CONSERVATIVE_LABEL,
                    amountText = forecastChartAmountText(result.endConservativeMinor),
                    enabled = showConservative,
                    lineColor = colors.ink2,
                    onClick = { showConservative = !showConservative },
                )
                ForecastLegendToggle(
                    label = FORECAST_CHART_EXPECTED_LABEL,
                    amountText = forecastChartAmountText(result.endExpectedMinor),
                    enabled = showExpected,
                    lineColor = colors.accent,
                    onClick = { showExpected = !showExpected },
                )
            }
            if (showConservative || showExpected) {
                ForecastChartCanvas(
                    points = result.points,
                    showConservative = showConservative,
                    showExpected = showExpected,
                    selectedIndex = selectedIndex,
                    chartDescription = chartDescription,
                    onSelectIndex = { index ->
                        selectedIndex = index
                        result.points.getOrNull(index)?.let(onSelectPoint)
                    },
                )
                if (selectedPoint != null) {
                    ForecastPointReadout(
                        result = result,
                        point = selectedPoint,
                        showConservative = showConservative,
                        showExpected = showExpected,
                        onOpenSourceDetail = onOpenSourceDetail,
                    )
                }
            } else {
                Text(
                    text = FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        } else {
            Text(
                text = FORECAST_CHART_EMPTY_TEXT,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        ForecastPendingReviewSection(
            items = result.pendingReviewItems,
            masked = masked,
            showConservative = showConservative,
            showExpected = showExpected,
            onOpenSourceDetail = onOpenSourceDetail,
        )
    }
}

@Composable
private fun ForecastLegendToggle(
    label: String,
    amountText: String,
    enabled: Boolean,
    lineColor: Color,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (enabled) colors.surface3 else colors.surface)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (enabled) "隐藏$label" else "显示$label",
                    onClick = onClick,
                ).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (enabled) lineColor else colors.muted),
        )
        Text(
            text = label,
            color = if (enabled) colors.ink else colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (enabled) {
            Text(
                text = amountText,
                color = colors.ink2,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun ForecastChartCanvas(
    points: List<ForecastSeriesPoint>,
    showConservative: Boolean,
    showExpected: Boolean,
    selectedIndex: Int?,
    chartDescription: String,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val domain =
        remember(points, showConservative, showExpected) {
            forecastChartYDomain(points, showConservative, showExpected)
        }
    val currentOnSelectIndex by rememberUpdatedState(onSelectIndex)
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(172.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .pointerInput(points, showConservative, showExpected) {
                    detectTapGestures { offset ->
                        if (size.width > 0) {
                            val index = forecastChartNearestPointIndex(offset.x / size.width.toFloat(), points.size)
                            if (index != null) currentOnSelectIndex(index)
                        }
                    }
                }.semantics { this.contentDescription = chartDescription },
    ) {
        val chartDomain = domain ?: return@Canvas
        if (points.isEmpty()) return@Canvas
        val top = 10.dp.toPx()
        val bottom = size.height - 10.dp.toPx()
        val usable = (bottom - top).coerceAtLeast(1f)
        val pointCount = points.size

        fun xFor(index: Int): Float = if (pointCount == 1) size.width / 2f else size.width * index.toFloat() / (pointCount - 1).toFloat()

        fun yFor(valueMinor: Long): Float = bottom - forecastChartNormalizedY(valueMinor, chartDomain) * usable
        if (chartDomain.crossesZero) {
            drawLine(
                color = colors.surface3,
                start = Offset(0f, yFor(0L)),
                end = Offset(size.width, yFor(0L)),
                strokeWidth = 1.dp.toPx(),
            )
        }
        if (showConservative) {
            drawForecastSeries(
                values = points.map { point -> point.conservativeMinor },
                domain = chartDomain,
                color = colors.ink2,
                xFor = ::xFor,
                yFor = ::yFor,
                selectedIndex = selectedIndex,
            )
        }
        if (showExpected) {
            drawForecastSeries(
                values = points.map { point -> point.expectedMinor },
                domain = chartDomain,
                color = colors.accent,
                xFor = ::xFor,
                yFor = ::yFor,
                selectedIndex = selectedIndex,
            )
        }
        points.forEachIndexed { index, point ->
            if (point.contributingKeys.isNotEmpty() || index == selectedIndex) {
                val y = yFor(if (showConservative) point.conservativeMinor else point.expectedMinor)
                drawCircle(
                    color = colors.accentText,
                    radius = if (index == selectedIndex) 4.5.dp.toPx() else 2.5.dp.toPx(),
                    center = Offset(xFor(index), y),
                )
            }
        }
        if (selectedIndex != null && selectedIndex in points.indices) {
            val x = xFor(selectedIndex)
            drawLine(
                color = colors.ink2.copy(alpha = 0.45f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}

private fun DrawScope.drawForecastSeries(
    values: List<Long>,
    domain: ForecastChartYDomain,
    color: Color,
    xFor: (Int) -> Float,
    yFor: (Long) -> Float,
    selectedIndex: Int?,
) {
    if (values.isEmpty()) return
    if (values.size > 1) {
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = xFor(index)
            val y = yFor(value)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
    values.forEachIndexed { index, value ->
        if (index == selectedIndex) {
            drawCircle(color = color, radius = 4.5.dp.toPx(), center = Offset(xFor(index), yFor(value)))
        }
    }
    if (values.size == 1) {
        drawCircle(color = color, radius = 4.5.dp.toPx(), center = Offset(xFor(0), yFor(values[0])))
    }
}

@Composable
private fun ForecastPointReadout(
    result: ForecastProjectionResult.Ready,
    point: ForecastSeriesPoint,
    showConservative: Boolean,
    showExpected: Boolean,
    onOpenSourceDetail: (ForecastSourceItem) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val includedItems = forecastPointIncludedItems(result, point)
    val excludedItems = result.excludedItems.filter { excluded -> excluded.date == point.date }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface3)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .semantics { contentDescription = forecastPointAccessibilityText(point, false, showConservative, showExpected) },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = point.date.toString(),
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (showConservative) {
            Text(
                text = "${FORECAST_CHART_CONSERVATIVE_LABEL} ${forecastChartAmountText(point.conservativeMinor)}",
                color = colors.ink2,
                fontSize = 11.sp,
            )
        }
        if (showExpected) {
            Text(
                text = "${FORECAST_CHART_EXPECTED_LABEL} ${forecastChartAmountText(point.expectedMinor)}",
                color = colors.ink2,
                fontSize = 11.sp,
            )
        }
        Text(
            text = if (includedItems.isEmpty()) "计入项：无" else "计入项：${includedItems.joinToString("、") { item -> item.label }}",
            color = colors.ink2,
            fontSize = 11.sp,
        )
        includedItems.forEach { item ->
            Text(
                text = "查看 ${item.label} 详情",
                color = colors.accentText,
                fontSize = 11.sp,
                modifier =
                    Modifier.clickable(role = Role.Button, onClickLabel = "查看${item.label}详情") {
                        onOpenSourceDetail(item)
                    },
            )
        }
        excludedItems.forEach { excluded ->
            Text(
                text = "排除 ${excluded.label}：${forecastExclusionReasonLabel(excluded.reason)}",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun ForecastPendingReviewSection(
    items: List<ForecastExcludedItem>,
    masked: Boolean,
    showConservative: Boolean,
    showExpected: Boolean,
    onOpenSourceDetail: (ForecastSourceItem) -> Unit,
) {
    if (items.isEmpty() || masked || (!showConservative && !showExpected)) return
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface3)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .semantics {
                    contentDescription =
                        forecastPendingReviewSummaryText(items, masked, showConservative, showExpected)
                },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "逾期待确认 ${items.size} 项",
            color = colors.ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        items.forEach { excluded ->
            Text(
                text = "${excluded.date} ${excluded.label} ${forecastChartAmountText(excluded.amountMinor)}（${forecastExclusionReasonLabel(excluded.reason)}）",
                color = colors.ink2,
                fontSize = 11.sp,
                modifier =
                    Modifier.clickable(role = Role.Button, onClickLabel = "查看${excluded.label}详情") {
                        onOpenSourceDetail(excluded.item)
                    },
            )
        }
    }
}

@Composable
private fun ForecastChartMessageCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface2)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 13.sp,
        )
        Text(
            text = FORECAST_CHART_RETRY_TEXT,
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.accentSoft)
                    .clickable(role = Role.Button, onClickLabel = "重试现金流预测", onClick = onRetry)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ForecastEmptyCard(modifier: Modifier = Modifier) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface2)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = FORECAST_CHART_TITLE,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = FORECAST_CHART_EMPTY_TEXT,
            color = colors.muted,
            fontSize = 12.sp,
        )
    }
}
