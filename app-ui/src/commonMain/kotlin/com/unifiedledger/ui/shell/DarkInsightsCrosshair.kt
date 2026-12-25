package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val DARK_TREND_CHART_HEIGHT = 152.dp
private val DARK_TREND_CHART_TOP_PADDING = 52.dp
private val DARK_TREND_CHART_BOTTOM_PADDING = 10.dp
private val DARK_TREND_POINT_RADIUS = 3.dp
private val DARK_TREND_SELECTED_POINT_RADIUS = 4.5.dp
private val DARK_TREND_LINE_WIDTH = 2.dp
private val DARK_TREND_CROSSHAIR_WIDTH = 1.dp

/**
 * Selectable four-month trend chart for one currency. Touch selects a month only after a long
 * press followed by horizontal drag, so a normal vertical list scroll never moves the crosshair.
 * Mouse hover and taps select directly, and arrow keys move the selection while focused.
 */
@Composable
internal fun DarkInsightsTrendCrosshairChart(
    series: DarkInsightsTrendSeries,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val points = series.points
    if (points.isEmpty()) return
    if (!darkShouldRenderChartData(masked)) {
        DarkPrivacyChartPlaceholder(title = "${series.currency.code} 净支出趋势", modifier = modifier)
        return
    }
    val ratios = remember(series) { darkTrendRatiosBasisPoints(series) }
    val safeSelected = selectedIndex?.coerceIn(0, points.lastIndex)
    val currentOnSelect by rememberUpdatedState(onSelectIndex)
    val selectedPoint = safeSelected?.let { index -> points[index] }
    val anchor =
        if (safeSelected != null) {
            darkTrendPointFraction(safeSelected, points.size)
        } else {
            0f
        }
    val pillAlignment =
        when (darkCrosshairPillAnchor(anchor)) {
            DarkCrosshairPillAnchor.Start -> Alignment.TopStart
            DarkCrosshairPillAnchor.Center -> Alignment.TopCenter
            DarkCrosshairPillAnchor.End -> Alignment.TopEnd
        }
    val chartModifier =
        Modifier
            .fillMaxWidth()
            .height(DARK_TREND_CHART_HEIGHT)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface2)
            .focusable()
            .onKeyEvent { keyEvent ->
                val current = safeSelected
                when {
                    keyEvent.type != KeyEventType.KeyDown -> false
                    keyEvent.key == Key.DirectionLeft -> {
                        val target = if (current == null) 0 else (current - 1).coerceAtLeast(0)
                        currentOnSelect(target)
                        true
                    }
                    keyEvent.key == Key.DirectionRight -> {
                        val target = if (current == null) 0 else (current + 1).coerceAtMost(points.lastIndex)
                        currentOnSelect(target)
                        true
                    }
                    else -> false
                }
            }
            .semantics {
                contentDescription = darkTrendChartAccessibilityText(series, safeSelected, masked)
            }
            .pointerInput(series) {
                detectTapGestures { offset ->
                    val selection =
                        darkTrendSelectionAtOffset(offset.x, size.width.toFloat(), points.size, series.currency)
                    if (selection != null) currentOnSelect(selection.index)
                }
            }
            .pointerInput(series) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val selection =
                            darkTrendSelectionAtOffset(offset.x, size.width.toFloat(), points.size, series.currency)
                        if (selection != null) currentOnSelect(selection.index)
                    },
                    onDrag = { change, _ ->
                        val selection =
                            darkTrendSelectionAtOffset(
                                change.position.x,
                                size.width.toFloat(),
                                points.size,
                                series.currency,
                            )
                        if (selection != null) currentOnSelect(selection.index)
                        change.consume()
                    },
                )
            }
            .pointerInput(series) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                            val mouse = event.changes.firstOrNull { change -> change.type == PointerType.Mouse }
                            if (mouse != null) {
                                val selection =
                                    darkTrendSelectionAtOffset(
                                        mouse.position.x,
                                        size.width.toFloat(),
                                        points.size,
                                        series.currency,
                                    )
                                if (selection != null) currentOnSelect(selection.index)
                            }
                        }
                    }
                }
            }
    Box(modifier = modifier.fillMaxWidth()) {
        Canvas(modifier = chartModifier) {
            darkDrawTrendChart(
                ratios = ratios,
                selectedIndex = safeSelected,
                lineColor = colors.accent,
                dotColor = colors.accentText,
                crosshairColor = colors.ink2.copy(alpha = 0.45f),
                baselineColor = colors.surface3,
            )
        }
        if (selectedPoint != null) {
            DarkInsightsCrosshairReadout(
                point = selectedPoint,
                masked = masked,
                modifier =
                    Modifier
                        .align(pillAlignment)
                        .padding(horizontal = 6.dp, vertical = 5.dp),
            )
        }
    }
}

private fun darkTrendSelectionAtOffset(
    x: Float,
    width: Float,
    pointCount: Int,
    currency: CurrencyUnit,
): DarkChartSelection? {
    if (!x.isFinite() || !width.isFinite() || width <= 0f) return null
    return darkTrendSelectionAtX(x / width, pointCount, currency)
}

private fun DrawScope.darkDrawTrendChart(
    ratios: List<Int>,
    selectedIndex: Int?,
    lineColor: Color,
    dotColor: Color,
    crosshairColor: Color,
    baselineColor: Color,
) {
    val count = ratios.size
    if (count == 0) return
    val chartWidth = size.width
    val chartHeight = size.height
    val topPadding = DARK_TREND_CHART_TOP_PADDING.toPx()
    val bottomPadding = DARK_TREND_CHART_BOTTOM_PADDING.toPx()
    val baselineY = chartHeight - bottomPadding
    val usableHeight = (baselineY - topPadding).coerceAtLeast(1f)
    drawLine(
        color = baselineColor,
        start = Offset(0f, baselineY),
        end = Offset(chartWidth, baselineY),
        strokeWidth = DARK_TREND_CROSSHAIR_WIDTH.toPx(),
    )
    fun xForIndex(index: Int): Float = darkTrendPointFraction(index, count) * chartWidth
    fun yForRatio(basisPoints: Int): Float {
        val fraction =
            basisPoints.coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS).toFloat() /
                DARK_INSIGHTS_FULL_BASIS_POINTS.toFloat()
        return baselineY - fraction * usableHeight
    }
    if (count > 1) {
        val path = Path()
        ratios.forEachIndexed { index, basisPoints ->
            val x = xForIndex(index)
            val y = yForRatio(basisPoints)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = DARK_TREND_LINE_WIDTH.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
    ratios.forEachIndexed { index, basisPoints ->
        val x = xForIndex(index)
        val y = yForRatio(basisPoints)
        val selected = index == selectedIndex
        if (selected) {
            drawLine(
                color = crosshairColor,
                start = Offset(x, 0f),
                end = Offset(x, chartHeight),
                strokeWidth = DARK_TREND_CROSSHAIR_WIDTH.toPx(),
            )
            drawCircle(
                color = crosshairColor,
                radius = (DARK_TREND_SELECTED_POINT_RADIUS + 3.dp).toPx(),
                center = Offset(x, y),
                style = Stroke(width = DARK_TREND_CROSSHAIR_WIDTH.toPx()),
            )
        }
        drawCircle(
            color = if (selected) lineColor else dotColor,
            radius = if (selected) DARK_TREND_SELECTED_POINT_RADIUS.toPx() else DARK_TREND_POINT_RADIUS.toPx(),
            center = Offset(x, y),
        )
    }
}

/** Compact readout pill showing month, net expense, income and count for the selected month. */
@Composable
internal fun DarkInsightsCrosshairReadout(
    point: DarkInsightsTrendPoint,
    masked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier =
            modifier
                .clip(shape)
                .background(colors.surface3)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = darkDisplayAmount(darkTrendReadoutMonthLine(point), masked),
                color = colors.ink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = darkTrendReadoutNetExpenseLine(point, masked),
                color = colors.ink2,
                fontSize = 11.sp,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = darkTrendReadoutIncomeLine(point, masked),
                color = colors.ink2,
                fontSize = 10.sp,
            )
            Text(
                text = darkDisplayAmount(darkTrendReadoutCountLine(point), masked),
                color = colors.muted,
                fontSize = 10.sp,
            )
        }
    }
}
