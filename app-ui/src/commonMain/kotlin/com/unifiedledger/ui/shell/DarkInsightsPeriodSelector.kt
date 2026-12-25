package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val DARK_INSIGHTS_SEGMENT_WIDTH = 128.dp
private val DARK_INSIGHTS_STEPPER_LABEL_MIN_WIDTH = 132.dp

/** Clean `月 | 年` sliding segmented pill; replaces the old four-box period row. */
@Composable
internal fun DarkInsightsPeriodSelector(
    selectedKind: P806PeriodKind,
    onSelectKind: (P806PeriodKind) -> Unit,
) {
    val selectedIndex = if (selectedKind == P806PeriodKind.YEAR) 1 else 0
    QuietSegmentedSelector(
        items = listOf("月", "年"),
        selectedIndex = selectedIndex,
        onSelect = { index ->
            if (index != selectedIndex) {
                onSelectKind(if (index == 0) P806PeriodKind.MONTH else P806PeriodKind.YEAR)
            }
        },
        modifier = Modifier.width(DARK_INSIGHTS_SEGMENT_WIDTH),
    )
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
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier =
                Modifier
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
                .size(40.dp)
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
