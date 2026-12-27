package com.unifiedledger.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val DARK_INSIGHTS_SEGMENT_WIDTH = 128.dp
private val DARK_INSIGHTS_SEGMENT_HEIGHT = 34.dp
private val DARK_INSIGHTS_SEGMENT_PADDING = 3.dp
private val DARK_INSIGHTS_STEPPER_LABEL_MIN_WIDTH = 132.dp

/** Clean `月 | 年` sliding segmented pill; replaces the old four-box period row. */
@Composable
internal fun DarkInsightsPeriodSelector(
    selectedKind: P806PeriodKind,
    onSelectKind: (P806PeriodKind) -> Unit,
    yearEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val items = listOf("月", "年")
    val selectedIndex = if (selectedKind == P806PeriodKind.YEAR) 1 else 0
    val pillPosition by
        animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec =
                if (reducedMotion) {
                    snap()
                } else {
                    spring(dampingRatio = 0.82f, stiffness = 480f)
                },
            label = "dark-insights-period-pill",
        )
    BoxWithConstraints(
        modifier =
            Modifier
                .width(DARK_INSIGHTS_SEGMENT_WIDTH)
                .height(DARK_INSIGHTS_SEGMENT_HEIGHT)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, CircleShape)
                .padding(DARK_INSIGHTS_SEGMENT_PADDING),
    ) {
        val segmentWidth = maxWidth / items.size.toFloat()
        Box(
            modifier =
                Modifier
                    .offset(x = segmentWidth * pillPosition)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colors.accentSoft),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val enabled = index == 0 || yearEnabled
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(
                                selected = selected,
                                enabled = enabled,
                                role = Role.Tab,
                                onClick = {
                                    if (!selected) {
                                        onSelectKind(if (index == 0) P806PeriodKind.MONTH else P806PeriodKind.YEAR)
                                    }
                                },
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color =
                            when {
                                selected -> colors.accentText
                                !enabled -> colors.faint
                                else -> colors.muted
                            },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** Centered bare-chevron period stepper: `< 2026年12月 >` (月) or `< 2026年 >` (年). */
@Composable
internal fun DarkInsightsPeriodStepper(
    label: String,
    previousLabel: String,
    nextLabel: String,
    enabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkInsightsStepperArrow(
            icon = DarkShellIcons.Back,
            contentDescription = previousLabel,
            enabled = enabled,
            onClick = onPrevious,
        )
        Text(
            text = label,
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = DARK_INSIGHTS_STEPPER_LABEL_MIN_WIDTH)
                    .padding(horizontal = 8.dp),
        )
        DarkInsightsStepperArrow(
            icon = DarkShellIcons.ChevronRight,
            contentDescription = nextLabel,
            enabled = enabled,
            onClick = onNext,
        )
    }
}

@Composable
private fun DarkInsightsStepperArrow(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.ink2 else colors.faint,
            modifier = Modifier.size(20.dp),
        )
    }
}
