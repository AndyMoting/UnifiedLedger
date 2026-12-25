package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.p806ReportPeriodKindLabel
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val DARK_INSIGHTS_PERIOD_KINDS =
    listOf(
        P806PeriodKind.WEEK,
        P806PeriodKind.MONTH,
        P806PeriodKind.YEAR,
        P806PeriodKind.ALL,
    )

@Composable
internal fun DarkInsightsPeriodSelector(
    selectedKind: P806PeriodKind,
    onSelectKind: (P806PeriodKind) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DARK_INSIGHTS_PERIOD_KINDS.forEach { kind ->
            val isSelected = kind == selectedKind
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .semantics { selected = isSelected }
                        .clickable(
                            role = Role.Tab,
                            onClickLabel = "选择${p806ReportPeriodKindLabel(kind)}周期",
                        ) {
                            onSelectKind(kind)
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = p806ReportPeriodKindLabel(kind),
                    color = if (isSelected) colors.accentText else colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
