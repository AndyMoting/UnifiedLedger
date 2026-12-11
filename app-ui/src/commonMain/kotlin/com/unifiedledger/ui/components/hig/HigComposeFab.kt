package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3 FAB（记一笔）：56×56，圆角 28，右 16、底 100. */
private val HIG_FAB_SIZE = 56.dp
private val HIG_FAB_END_MARGIN = 16.dp
private val HIG_FAB_BOTTOM_MARGIN = 100.dp

/** §9.3 图标 stroke 2.4（`plusBold`）. */
private val HIG_FAB_ICON = 24.dp

/** §9.3/§8.1 按压 `.92`. */
private const val HIG_FAB_PRESSED_SCALE = 0.92f

/**
 * The press transition length. §8.1 names only the FAB's `.92` scale and no duration, so the button
 * uses its own short spring-like ramp rather than borrowing a semantically unrelated shell duration;
 * the value is a registered implementation choice, not a spec number.
 */
private const val HIG_FAB_PRESS_MS = 120

/** §9.3 投影 `0 10px 24px tintShadow`. */
private val HIG_FAB_SHADOW_ELEVATION = 24.dp

/** §9.3 白图标（规格值，与 `tint` 底成对）. */
private val HIG_FAB_GLYPH_INK: Color = Color.White

/**
 * The §9.3 compose FAB: a 56dp `tint` pill (radius 28) carrying the white 2.4-stroke plus, offset 16
 * from the end and 100 from the bottom, over the `tintShadow` projection. Pressing scales the whole
 * button to `.92` over the shared curve (§8.1), and the scale is the only visual state change: the
 * fill stays the `tint` role so no second colour enters the surface.
 *
 * The FAB is a HOME-tab affordance only (§9.2): the shell decides whether it exists
 * (the Miuix shell renders it on the home tab) and this component never hides itself.
 */
@Composable
fun HigComposeFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = HIG_FAB_DESCRIPTION,
    bottomMargin: Dp = HIG_FAB_BOTTOM_MARGIN,
) {
    val tokens = LocalUiTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // D-S5f-3: sample the press animation in the LAYOUT/DRAW phase (`graphicsLayer {}` below). Reading
    // `.value` in the composition recomposed the FAB every frame of the 120ms ramp; the layer lambda
    // only invalidates its own scale, and the painted scale is the same value.
    val scale =
        animateFloatAsState(
            targetValue = if (pressed) HIG_FAB_PRESSED_SCALE else 1f,
            animationSpec = tween(durationMillis = HIG_FAB_PRESS_MS, easing = HigMotion.standard),
            label = "higFabPress",
        )
    Box(
        modifier =
            modifier
                .padding(end = HIG_FAB_END_MARGIN, bottom = bottomMargin)
                .size(HIG_FAB_SIZE)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }.shadow(
                    elevation = HIG_FAB_SHADOW_ELEVATION,
                    shape = CircleShape,
                    ambientColor = tokens.tintShadow,
                    spotColor = tokens.tintShadow,
                ).clip(CircleShape)
                .background(tokens.tint, CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ).semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = HigIcons.plusBold,
            contentDescription = null,
            tint = HIG_FAB_GLYPH_INK,
            modifier = Modifier.size(HIG_FAB_ICON),
        )
    }
}

/** §9.3 的 FAB 说明（与既有 P8 圆形新增按钮文案同源）. */
internal const val HIG_FAB_DESCRIPTION: String = "新增支出"
