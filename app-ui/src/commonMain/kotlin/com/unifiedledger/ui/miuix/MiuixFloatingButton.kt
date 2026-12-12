package com.unifiedledger.ui.miuix

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.miuix.liquid.isInDarkTheme
import com.unifiedledger.ui.miuix.liquid.lens
import com.unifiedledger.ui.miuix.liquid.miuixRimBrush
import com.unifiedledger.ui.miuix.liquid.vibrancy
import com.unifiedledger.ui.theme.HigMotion
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 悬浮圆钮的直径与图标尺寸。 */
private val MIUIX_BUTTON_SIZE = 44.dp
private val MIUIX_BUTTON_ICON = 22.dp

/** 按下时整体缩到 `.92`。 */
private const val MIUIX_BUTTON_PRESSED_SCALE = 0.92f
private const val MIUIX_BUTTON_PRESS_MS = 120

/**
 * 悬浮玻璃圆钮（汉堡、账户页「＋」）。玻璃参数与 dock 同源：同一套模糊、折射和随倾斜旋转的边光，
 * 内容从它下面滚过时图标仍可读。模糊不可用时退回实色面。
 */
@Composable
internal fun MiuixFloatingButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
) {
    val isDark = isInDarkTheme()
    val surfaceContainer = MiuixTheme.colorScheme.surfaceContainer
    val containerColor = if (backdrop != null) surfaceContainer.copy(alpha = 0.4f) else surfaceContainer
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale =
        animateFloatAsState(
            targetValue = if (pressed) MIUIX_BUTTON_PRESSED_SCALE else 1f,
            animationSpec = tween(durationMillis = MIUIX_BUTTON_PRESS_MS, easing = HigMotion.standard),
            label = "miuixFloatingButtonPress",
        )
    Box(
        modifier =
            modifier
                .size(MIUIX_BUTTON_SIZE)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }.dropShadow(
                    shape = CircleShape,
                    shadow = Shadow(radius = 10.dp, color = Color.Black, alpha = if (isDark) 0.2f else 0.1f),
                ).then(
                    if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { CircleShape },
                            effects = {
                                padding = maxOf(padding, 40.dp.toPx())
                                vibrancy()
                                blur(4.dp.toPx(), 4.dp.toPx())
                                lens(refractionHeight = 24.dp.toPx(), refractionAmount = 24.dp.toPx())
                            },
                            highlight = null,
                            onDrawSurface = { drawRect(containerColor) },
                        )
                    } else {
                        Modifier.background(containerColor, CircleShape)
                    },
                ).border(width = 0.8.dp, brush = miuixRimBrush(isDark), shape = CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = description,
                    onClick = onClick,
                ).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(MIUIX_BUTTON_ICON),
        )
    }
}
