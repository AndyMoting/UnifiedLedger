package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §9.10 周期切换行：高 44、左右缩进 8；左/右 44×44 圆钮. */
private val HIG_PERIOD_ROW_HEIGHT = 44.dp
private val HIG_PERIOD_SIDE_INSET = 12.dp
private val HIG_PERIOD_BUTTON = 44.dp
private val HIG_PERIOD_ICON = 26.dp

/** §9.10 到头禁用时 `opacity .3`. */
private const val HIG_PERIOD_DISABLED_ALPHA = 0.3f

/**
 * The two frozen month-step words of the existing selector (`P503LedgerView.kt` 的「上一月」/「下一月」)
 * reused as the round buttons' announcements: the HIG control states the same steps with the same
 * copy, so no second phrasing enters the product.
 */
internal const val HIG_PERIOD_PREVIOUS_DESCRIPTION: String = "上一月"
internal const val HIG_PERIOD_NEXT_DESCRIPTION: String = "下一月"

/** The existing calendar entry word (`P8HomeMonthRow` 的「收支日历」), reused as the icon's announcement. */
internal const val HIG_PERIOD_CALENDAR_DESCRIPTION: String = "收支日历"

/**
 * The §9.10 period switch: two 44×44 round `chevron` buttons around the centred `headline` label, with
 * the optional calendar carrier as one more 44×44 round control.
 *
 * Every affordance is a host-owned callback this component never invents: a null step callback paints
 * the button at `opacity .3` and inert (the frozen `monthStepEdges` decision — an edge that the reducer
 * would absorb is never presented as live), and a null calendar callback renders no control at all (no
 * dead entry). Motion (the 320ms ±18dp shift of §8.1) is the caller's: the label swap belongs to the
 * screen that owns the month cursor, so a recomposed label never animates two competing values here.
 */
@Composable
fun HigPeriodSwitch(
    label: String,
    modifier: Modifier = Modifier,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    // 月份文字固定在整行正中（左右两页一致），箭头叠在两端：与卡片同宽的内缩，箭头更大更亮。
    Box(
        modifier = modifier.fillMaxWidth().height(HIG_PERIOD_ROW_HEIGHT).padding(horizontal = HIG_PERIOD_SIDE_INSET),
    ) {
        Text(
            text = label,
            style = tokens.type.headline,
            color = tokens.label,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
        )
        PeriodStepButton(
            icon = HigIcons.chevL,
            description = HIG_PERIOD_PREVIOUS_DESCRIPTION,
            onClick = onPrevious,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Row(modifier = Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            PeriodStepButton(
                icon = HigIcons.chevR,
                description = HIG_PERIOD_NEXT_DESCRIPTION,
                onClick = onNext,
            )
            if (onOpenCalendar != null) {
                PeriodStepButton(
                    icon = HigIcons.calendar,
                    description = HIG_PERIOD_CALENDAR_DESCRIPTION,
                    onClick = onOpenCalendar,
                )
            }
        }
    }
}

/** One 44×44 round step control; [onClick] null is the disabled edge (§9.10 `opacity .3`, inert). */
@Composable
private fun PeriodStepButton(
    icon: ImageVector,
    description: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Box(
        modifier =
            modifier
                .size(HIG_PERIOD_BUTTON)
                .alpha(if (onClick == null) HIG_PERIOD_DISABLED_ALPHA else 1f)
                .clip(CircleShape)
                .then(
                    if (onClick != null) {
                        Modifier
                            .clickable(onClickLabel = description, onClick = onClick)
                            .semantics { contentDescription = description }
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(HIG_PERIOD_ICON),
        )
    }
}
