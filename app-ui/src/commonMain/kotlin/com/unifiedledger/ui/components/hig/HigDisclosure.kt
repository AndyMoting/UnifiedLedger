package com.unifiedledger.ui.components.hig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens

/** §9.21 折叠：头最小高 48、文字 `body`、箭头 `label3` 旋转 180°/280ms、体 320ms. */
private val HIG_DISCLOSURE_HEADER_MIN_HEIGHT = 48.dp
private val HIG_DISCLOSURE_ARROW = 18.dp
internal const val HIG_DISCLOSURE_ARROW_MS: Int = 280
internal const val HIG_DISCLOSURE_BODY_MS: Int = 320

/**
 * The §9.21 disclosure (the technical-information control): collapsed by default, a header of at
 * least 48dp in the `body` role, the `label3` chevron rotating 180° over 280ms and the body opening
 * over 320ms. [toggleKey] keys the remembered expansion, so a caller that re-renders the same record
 * keeps its state and a caller that hands a NEW record starts collapsed again.
 *
 * The header is one announcement ([higDisclosureDescription]): its title plus whether the record is
 * open, so TalkBack hears the same words the row paints and the arrow stays decorative. Rows inside
 * the body are [HigKvRow]s (min height 36, §9.21), and every colour and size comes from
 * [LocalUiTokens] (D-S4-1-1).
 */
@Composable
fun HigDisclosure(
    title: String,
    toggleKey: Any,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUiTokens.current
    var expanded by remember(toggleKey) { mutableStateOf(initiallyExpanded) }
    val arrowRotation by animateFloatAsState(
        targetValue = higDisclosureArrowRotation(expanded),
        animationSpec = tween(durationMillis = HIG_DISCLOSURE_ARROW_MS),
        label = "hig-disclosure-arrow",
    )
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = HIG_DISCLOSURE_HEADER_MIN_HEIGHT)
                    .clickable(onClickLabel = title) { expanded = !expanded }
                    .semantics(mergeDescendants = true) { contentDescription = higDisclosureDescription(title, expanded) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = tokens.type.body, color = tokens.label, modifier = Modifier.weight(1f))
            Icon(
                imageVector = HigIcons.chevD,
                contentDescription = null,
                tint = tokens.label3,
                modifier = Modifier.size(HIG_DISCLOSURE_ARROW).rotate(arrowRotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = tween(durationMillis = HIG_DISCLOSURE_BODY_MS)),
            exit = shrinkVertically(animationSpec = tween(durationMillis = HIG_DISCLOSURE_BODY_MS)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = tokens.spacing.s8),
                content = content,
            )
        }
    }
}

/** §9.21 箭头的旋转角：收起 0°、展开 180°（`animateFloatAsState` 的纯目标值）. */
internal fun higDisclosureArrowRotation(expanded: Boolean): Float = if (expanded) 180f else 0f

/**
 * The disclosure header's one announcement: the title plus the open/closed fact. Pure, so the
 * same-source rule (§13 朗读) is asserted without a composition.
 */
internal fun higDisclosureDescription(
    title: String,
    expanded: Boolean,
): String = "$title，${if (expanded) HIG_DISCLOSURE_EXPANDED else HIG_DISCLOSURE_COLLAPSED}"

/** The two announcement suffixes of [higDisclosureDescription]. */
internal const val HIG_DISCLOSURE_EXPANDED: String = "已展开"
internal const val HIG_DISCLOSURE_COLLAPSED: String = "已收起"
