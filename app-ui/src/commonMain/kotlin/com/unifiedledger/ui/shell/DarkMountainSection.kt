package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.LocalDate

internal const val DARK_MOUNTAIN_MASKED_HEADER_TEXT: String = "净支出"

/** Header content for the mountain scene; masked mode never carries currency metadata. */
internal data class DarkMountainCurrencyHeaderModel(
    val switcherCurrencies: List<CurrencyUnit> = emptyList(),
    val switcherLabels: List<String> = emptyList(),
    val selectedCurrency: CurrencyUnit? = null,
    val subtitle: String? = null,
)

/**
 * Mountain currency selection lives in the full [CurrencyUnit] identity (code + precision), never
 * a bare code string, so e.g. CNY(0) and CNY(2) remain distinct options.
 */
internal fun darkLedgerMountainCurrencies(summaries: List<DarkMonthlyCurrencySummary>): List<CurrencyUnit> = summaries.map { summary -> summary.currency }

internal fun darkLedgerMountainSelectedCurrency(
    summaries: List<DarkMonthlyCurrencySummary>,
    preferred: CurrencyUnit?,
): CurrencyUnit? {
    val currencies = darkLedgerMountainCurrencies(summaries)
    if (preferred != null) {
        currencies.firstOrNull { currency -> currency == preferred }?.let { return it }
    }
    return currencies.firstOrNull { currency -> currency.code == "CNY" } ?: currencies.firstOrNull()
}

internal fun darkMountainCurrencyHeaderModel(
    currencies: List<CurrencyUnit>,
    selectedCurrency: CurrencyUnit?,
    masked: Boolean,
): DarkMountainCurrencyHeaderModel {
    if (masked) {
        return DarkMountainCurrencyHeaderModel(subtitle = DARK_MOUNTAIN_MASKED_HEADER_TEXT)
    }
    return if (currencies.size > 1) {
        DarkMountainCurrencyHeaderModel(
            switcherCurrencies = currencies,
            switcherLabels = calendarCurrencyOptionLabels(currencies),
            selectedCurrency = selectedCurrency,
        )
    } else if (selectedCurrency != null) {
        DarkMountainCurrencyHeaderModel(subtitle = "净支出 · ${selectedCurrency.code}")
    } else {
        DarkMountainCurrencyHeaderModel()
    }
}

/**
 * Borderless mountain scene. The chart body never consumes pointer input, so vertical list
 * scrolling passes over it; only the bottom handle drags the height. Persisting appearance
 * (height/collapse) happens through [onPersistAppearance] strictly at gesture end.
 */
@Composable
internal fun DarkMountainSection(
    scene: DaySceneModel,
    storedAppearance: DarkMountainAppearance,
    availableHeight: Dp,
    previewDate: LocalDate,
    today: LocalDate,
    masked: Boolean,
    selectedCurrency: CurrencyUnit?,
    currencies: List<CurrencyUnit>,
    onSelectCurrency: (CurrencyUnit) -> Unit,
    onPersistAppearance: (DarkMountainAppearance) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val currencyHeader = darkMountainCurrencyHeaderModel(currencies, selectedCurrency, masked)
    val density = LocalDensity.current
    var dragHeightBasisPoints by remember { mutableStateOf<Int?>(null) }
    val effectiveAppearance =
        dragHeightBasisPoints?.let { height ->
            storedAppearance.copy(heightBasisPoints = height)
        } ?: storedAppearance
    if (storedAppearance.collapsed) {
        Row(
            modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = darkDateRulerPreviewLabel(previewDate),
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (previewDate == today) "今天" else "预览日期",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.surface2)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "展开山线",
                            onClick = { onPersistAppearance(storedAppearance.copy(collapsed = false)) },
                        ).padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "展开",
                    color = colors.accentText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val headerCurrencies = currencyHeader.switcherCurrencies
                val headerLabels = currencyHeader.switcherLabels
                val headerSubtitle = currencyHeader.subtitle
                if (headerCurrencies.isNotEmpty()) {
                    headerCurrencies.forEachIndexed { index, currency ->
                        val label = headerLabels.getOrElse(index) { currency.code }
                        val selected = currency == currencyHeader.selectedCurrency
                        Box(
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) colors.accentSoft else colors.surface2)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "切换山线币种到 $label",
                                        onClick = { onSelectCurrency(currency) },
                                    ).padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) colors.accentText else colors.muted,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                } else if (headerSubtitle != null) {
                    Text(
                        text = headerSubtitle,
                        color = colors.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.surface2)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "收起山线",
                            onClick = { onPersistAppearance(storedAppearance.copy(collapsed = true)) },
                        ).padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "收起",
                    color = colors.muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        val chartHeightDp = darkMountainDefaultHeightDp(availableHeight.value, effectiveAppearance).dp
        val sun = if (masked) null else darkDaySceneSun(scene, previewDate)
        DarkMountainChart(
            scene = scene,
            sun = sun,
            modifier = Modifier.fillMaxWidth().height(chartHeightDp),
        )
        val availableHeightPx = with(density) { availableHeight.toPx() }.coerceAtLeast(1f)
        val densityValue = density.density
        val latestStored = rememberUpdatedState(storedAppearance)
        val latestOnPersist = rememberUpdatedState(onPersistAppearance)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .semantics { contentDescription = "调整山线高度" }
                    .pointerInput(availableHeightPx, densityValue) {
                        var startHeight = 0
                        var totalDy = 0f
                        var dragging = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                startHeight = latestStored.value.heightBasisPoints
                                totalDy = 0f
                                dragging = true
                                dragHeightBasisPoints = startHeight
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (dragging) {
                                    change.consume()
                                    totalDy += dragAmount
                                    val draggedDownDp = darkMountainDragDownDp(totalDy, densityValue)
                                    dragHeightBasisPoints =
                                        darkMountainResizeBasisPoints(
                                            startBasisPoints = startHeight,
                                            draggedDownDp = draggedDownDp,
                                            availableHeightDp = availableHeightPx / densityValue,
                                        )
                                }
                            },
                            onDragEnd = {
                                if (dragging) {
                                    dragging = false
                                    val finalHeight = dragHeightBasisPoints ?: startHeight
                                    dragHeightBasisPoints = null
                                    latestOnPersist.value(latestStored.value.copy(heightBasisPoints = finalHeight))
                                }
                            },
                            onDragCancel = {
                                dragging = false
                                dragHeightBasisPoints = null
                            },
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.line2),
            )
        }
    }
}

@Composable
private fun DarkMountainChart(
    scene: DaySceneModel,
    sun: DaySceneSun?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val static = scene.isPrivacyStatic
    val accent = if (static) colors.muted else colors.accentText
    val fillTopAlpha = if (static) 0.10f else 0.22f
    val haloAlpha = if (static) 0.08f else 0.16f
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f || scene.points.isEmpty()) return@Canvas
        val padTop = 10.dp.toPx()
        val padBottom = 4.dp.toPx()
        val chartHeight = (height - padTop - padBottom).coerceAtLeast(1f)
        val baselineY = height - padBottom
        val widthScale = width / DAY_SCENE_WIDTH_BASIS_POINTS.toFloat()
        val heightScale = chartHeight / DAY_SCENE_HEIGHT_BASIS_POINTS.toFloat()

        fun pointX(point: DayScenePoint): Float = point.xBasisPoints * widthScale

        fun pointY(point: DayScenePoint): Float = baselineY - point.heightBasisPoints * heightScale
        val linePath = Path()
        scene.points.forEachIndexed { index, point ->
            val x = pointX(point)
            val y = pointY(point)
            if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }
        val fillPath =
            Path().apply {
                moveTo(pointX(scene.points.first()), baselineY)
                scene.points.forEach { point -> lineTo(pointX(point), pointY(point)) }
                lineTo(pointX(scene.points.last()), baselineY)
                close()
            }
        drawPath(
            path = fillPath,
            brush =
                Brush.verticalGradient(
                    colors = listOf(accent.copy(alpha = fillTopAlpha), accent.copy(alpha = 0.02f)),
                    startY = padTop,
                    endY = baselineY,
                ),
        )
        drawPath(
            path = linePath,
            color = accent.copy(alpha = haloAlpha),
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawPath(
            path = linePath,
            color = accent.copy(alpha = if (static) 0.75f else 0.9f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        sun?.let { marker ->
            val point = scene.points.firstOrNull { it.date == marker.date }
            if (point != null) {
                val centerX = pointX(point)
                val centerY = (pointY(point) - 8.dp.toPx()).coerceIn(padTop, baselineY)
                drawCircle(color = accent.copy(alpha = 0.16f), radius = 12.dp.toPx(), center = Offset(centerX, centerY))
                drawCircle(color = accent.copy(alpha = 0.9f), radius = 5.dp.toPx(), center = Offset(centerX, centerY))
            }
        }
    }
}
