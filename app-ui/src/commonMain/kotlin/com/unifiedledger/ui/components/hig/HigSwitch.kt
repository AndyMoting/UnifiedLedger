package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3 开关：51×31，圆角 16，滑块 27，左 2，选中位移 20. */
private val HIG_SWITCH_WIDTH = 51.dp
private val HIG_SWITCH_HEIGHT = 31.dp
private val HIG_SWITCH_RADIUS = 16.dp
private val HIG_SWITCH_KNOB = 27.dp
private val HIG_SWITCH_KNOB_INSET = 2.dp
private val HIG_SWITCH_KNOB_TRAVEL = 20.dp

/** §6.3 开关行：最小高 52. */
private val HIG_SWITCH_ROW_MIN_HEIGHT = 52.dp

/** §9.18 过渡 220ms. */
private const val HIG_SWITCH_TRANSITION_MS = 220

/** §9.18 滑块投影 `0 2px 5px rgba(0,0,0,.24)`. */
private val HIG_SWITCH_KNOB_ELEVATION = 5.dp
private const val HIG_SWITCH_KNOB_SHADOW_ALPHA = 0.24f

/** §9.18 滑块白（规格值）. */
private val HIG_SWITCH_KNOB_INK: Color = Color.White

/**
 * The §9.18 switch, track only: a 51×31 `fill2` track with a 1dp `separator` inner hairline and a
 * 27dp white knob inset 2 from the leading edge. The checked track takes the `tint` fill and the knob
 * travels 20 behind a 220ms transition. The whole control is one 44dp-tall hit target, so the small
 * painted shape never shrinks the touch surface below the platform floor.
 */
@Composable
fun HigSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
) {
    val tokens = LocalUiTokens.current
    val trackShape = RoundedCornerShape(HIG_SWITCH_RADIUS)
    val knobOffset by animateDpAsState(
        targetValue = if (checked) HIG_SWITCH_KNOB_TRAVEL else 0.dp,
        animationSpec = tween(durationMillis = HIG_SWITCH_TRANSITION_MS, easing = HigMotion.standard),
        label = "higSwitchKnob",
    )
    Box(
        modifier =
            modifier
                .heightIn(min = tokens.sizes.touchLowerBound)
                .clickable(
                    enabled = enabled,
                    onClickLabel = label,
                    onClick = { onCheckedChange(!checked) },
                ).semantics {
                    toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                    label?.let { contentDescription = it }
                },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = HIG_SWITCH_WIDTH, height = HIG_SWITCH_HEIGHT)
                    .background(if (checked) tokens.tint else tokens.fill2, trackShape)
                    .border(1.dp, tokens.separator, trackShape),
        ) {
            Box(
                modifier =
                    Modifier
                        .padding(HIG_SWITCH_KNOB_INSET)
                        .offset(x = knobOffset)
                        .shadow(
                            elevation = HIG_SWITCH_KNOB_ELEVATION,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = HIG_SWITCH_KNOB_SHADOW_ALPHA),
                            spotColor = Color.Black.copy(alpha = HIG_SWITCH_KNOB_SHADOW_ALPHA),
                        ).size(HIG_SWITCH_KNOB)
                        .background(HIG_SWITCH_KNOB_INK, CircleShape),
            )
        }
    }
}

/**
 * The §9.18 switch ROW: label (`body`) over an optional subtitle (`footnote label2`) on the left, the
 * [HigSwitch] on the right, the whole 52dp-minimum row clickable. One announcement for the row, built
 * from the same two strings it paints, so the toggle is never described twice.
 */
@Composable
fun HigSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    val description = higSwitchRowContentDescription(label, subtitle)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = HIG_SWITCH_ROW_MIN_HEIGHT)
                .clickable(enabled = enabled, onClickLabel = label) { onCheckedChange(!checked) }
                .semantics(mergeDescendants = true) { contentDescription = description }
                .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = tokens.type.body,
                color = if (enabled) tokens.label else tokens.label2,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                )
            }
        }
        HigSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            label = description,
        )
    }
}

/**
 * The row's announcement (§9.18/§13): label and subtitle in reading order, blank segments dropped —
 * the same two strings the row paints.
 */
internal fun higSwitchRowContentDescription(
    label: String,
    subtitle: String?,
): String = listOfNotNull(label, subtitle).filter { it.isNotBlank() }.joinToString("，")
