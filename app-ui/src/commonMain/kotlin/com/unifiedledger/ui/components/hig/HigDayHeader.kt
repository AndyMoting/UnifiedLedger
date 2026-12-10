package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

/**
 * §6.3 折叠头最小高 48 / §13 触高（48 达标，44 为下限）。r1 P2-4: the header is the day-collapse target, so
 * it keeps at least the 44dp platform lower bound even when it states no trailing value.
 */
private val HIG_DAY_HEADER_MIN_HEIGHT = 44.dp
private val HIG_DAY_HEADER_VERTICAL_PADDING = 6.dp

/** The seven §10.1 「周X」 labels, indexed by ISO day number 1..7 (Monday..Sunday). */
private val HIG_WEEKDAY_LABELS: List<String> =
    listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/** §6.3 折叠体行的 36 与列表行的 52 之间：日组头的 `subhead` 等宽数值. */
private const val HIG_DAY_HEADER_TABULAR_FIGURES = "tnum"

/**
 * The §10.1 「周X」 of one ISO day number (1 = Monday … 7 = Sunday). The spec fixes the form `周X` and
 * names no vocabulary, so the seven labels live here once and every day header reads them from here.
 */
internal fun higWeekdayLabel(isoDayNumber: Int): String {
    require(isoDayNumber in 1..7) { "an ISO day number is 1..7" }
    return HIG_WEEKDAY_LABELS[isoDayNumber - 1]
}

/**
 * The day header's left text: `{M月D日} {周X}` (the §10.1 shape) plus the day's transaction count in the
 * frozen `· N 笔` form the existing day header already used. [count] is the group's own row count, never a
 * total, and the day comes from the reporting-zone bucket key (`p8ReportingDay`).
 */
internal fun higDayHeaderText(
    date: LocalDate,
    count: Int,
): String = "${date.monthNumber}月${date.dayOfMonth}日 ${higWeekdayLabel(date.dayOfWeek.isoDayNumber)} · $count 笔"

/**
 * The day header of the home flow (§10.1 item 7) and of the detail page's two groups (§10.3).
 *
 * Left: [leftText] — the `{M月D日} {周X} · N 笔` sentence on the home tab, or the group title
 * (「账务事实」/「来源与审计」) on the detail page. Right: the day's net expense when it can be stated,
 * already formatted and masked by the caller (`null` renders nothing — fail-closed, the header never
 * invents a sum). [onToggle] keeps the existing day-collapse interaction reachable: the whole header is
 * the target, the click label states the action with the existing 「折叠/展开当天的流水」 words, and the
 * §10.1 layout carries no arrow glyph of its own.
 */
@Composable
internal fun HigDayHeader(
    leftText: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    onToggle: (() -> Unit)? = null,
    toggleLabel: String? = null,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = HIG_DAY_HEADER_MIN_HEIGHT)
                .then(
                    if (onToggle != null) {
                        Modifier.clickable(onClickLabel = toggleLabel ?: leftText, onClick = onToggle)
                    } else {
                        Modifier
                    },
                ).padding(vertical = HIG_DAY_HEADER_VERTICAL_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = leftText,
            style = tokens.type.footnote,
            color = tokens.label2,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = higDayHeaderValueStyle(tokens.type.subhead),
                color = tokens.label,
                maxLines = 1,
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
}

/** The header's right value style: `subhead` with the tabular figures the amounts carry. */
internal fun higDayHeaderValueStyle(base: TextStyle): TextStyle = base.copy(fontFeatureSettings = HIG_DAY_HEADER_TABULAR_FIGURES)
