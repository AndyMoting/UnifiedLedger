package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlin.math.hypot
import kotlin.math.min

private val DARK_DONUT_SIZE = 168.dp
private const val DARK_DONUT_OUTER_RADIUS_FRACTION = 0.92f
private const val DARK_DONUT_INNER_RADIUS_FRACTION = 0.62f
private const val DARK_DONUT_DEGREES_PER_BASIS_POINT: Float = 360f / 10_000f
private const val DARK_DONUT_COLOR_TIERS = 6

/**
 * Quiet monochrome two-level donut. Tapping a ring slice reports its index; tapping the center
 * hole reports the pop-up action when [onCenterClick] is set. Slices are drawn only from exact
 * basis-point shares, so the geometry never encodes an amount. The accessible category rows
 * directly below the chart keep the same drill-down available to screen readers and keyboards.
 */
@Composable
internal fun DarkInsightsDonutChart(
    slices: List<DarkDonutSlice>,
    selectedSliceIndex: Int?,
    centerTitle: String,
    centerHint: String?,
    description: String,
    onSliceClick: (Int) -> Unit,
    onCenterClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    if (slices.isEmpty() || !darkShouldRenderChartData(masked)) return
    val safeSelected = selectedSliceIndex?.takeIf { index -> index in slices.indices }
    val centerAction = onCenterClick
    val canvasModifier =
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = description }
            .pointerInput(slices) {
                detectTapGestures { offset ->
                    val minSide = min(size.width, size.height).toFloat()
                    val outerRadius = minSide / 2f * DARK_DONUT_OUTER_RADIUS_FRACTION
                    val innerRadius = outerRadius * DARK_DONUT_INNER_RADIUS_FRACTION
                    val dx = offset.x - size.width / 2f
                    val dy = offset.y - size.height / 2f
                    val hit = darkDonutSliceAtPoint(slices, dx, dy, innerRadius, outerRadius)
                    if (hit != null) {
                        onSliceClick(hit)
                    } else if (
                        centerAction != null &&
                        hypot(dx.toDouble(), dy.toDouble()) <= innerRadius.toDouble()
                    ) {
                        centerAction()
                    }
                }
            }
    Box(
        modifier = modifier.size(DARK_DONUT_SIZE),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = canvasModifier) {
            val outerRadius = min(size.width, size.height) / 2f * DARK_DONUT_OUTER_RADIUS_FRACTION
            val innerRadius = outerRadius * DARK_DONUT_INNER_RADIUS_FRACTION
            val strokeWidth = outerRadius - innerRadius
            val ringRadius = (outerRadius + innerRadius) / 2f
            val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
            val topLeft =
                Offset(
                    size.width / 2f - ringRadius,
                    size.height / 2f - ringRadius,
                )
            val anySelected = safeSelected != null
            var startBasisPoints = 0
            slices.forEachIndexed { index, slice ->
                val sweep = slice.shareBasisPoints.coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS)
                if (sweep > 0) {
                    drawArc(
                        color = darkDonutSliceColor(index, index == safeSelected, anySelected, colors),
                        startAngle = -90f + startBasisPoints * DARK_DONUT_DEGREES_PER_BASIS_POINT,
                        sweepAngle = sweep * DARK_DONUT_DEGREES_PER_BASIS_POINT,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                    )
                }
                startBasisPoints += sweep
            }
        }
        val centerModifier =
            Modifier
                .then(
                    if (centerAction != null) {
                        Modifier
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = DARK_DONUT_RETURN_HINT,
                                onClick = centerAction,
                            )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 8.dp)
        Column(
            modifier = centerModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = centerTitle,
                color = colors.ink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            if (centerHint != null) {
                Text(
                    text = centerHint,
                    color = colors.muted,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun darkDonutSliceColor(
    index: Int,
    selected: Boolean,
    anySelected: Boolean,
    colors: DarkLedgerColors,
): Color {
    if (anySelected && !selected) return colors.muted.copy(alpha = 0.24f)
    if (selected) return colors.accent
    return when (index % DARK_DONUT_COLOR_TIERS) {
        0 -> colors.accent
        1 -> colors.accent.copy(alpha = 0.78f)
        2 -> colors.accent.copy(alpha = 0.62f)
        3 -> colors.accent.copy(alpha = 0.48f)
        4 -> colors.accent.copy(alpha = 0.36f)
        else -> colors.accent.copy(alpha = 0.26f)
    }
}
