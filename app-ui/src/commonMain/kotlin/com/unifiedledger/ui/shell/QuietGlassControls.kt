package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.LocalMochiGlassDark
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiTheme

/**
 * Circular iOS liquid-glass icon button. On [UiStylePreset.IOS] with an active backdrop it draws a
 * `MochiGlassSurface` inside an unclipped shadow layer and adapts its glyph to
 * [LocalMochiGlassDark]. On every other preset, or when no backdrop is active, it delegates to the
 * preset's original [MochiIconButton] with identical size, style and corner radius.
 */
@Composable
internal fun QuietGlassIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    size: Dp = QuietGlassDefaults.iconButtonSize,
    fallbackStyle: MochiButtonStyle = MochiButtonStyle.Tonal,
    icon: @Composable (Color) -> Unit,
) {
    val preset = LocalUiStylePreset.current
    val backdrop = LocalMochiBackdrop.current
    val colors = DarkLedgerTheme.colors
    if (shouldUseGlassSurface(preset, backdrop != null)) {
        val darkTheme = colors.bg.luminance() < 0.5f
        val interactionSource = remember { MutableInteractionSource() }
        val motion = rememberQuietGlassButtonMotion(interactionSource, prominent = prominent)
        val rimGlint =
            Modifier.drawWithContent {
                drawContent()
                val pressure = motion.pressure
                val strokeWidth = 1.dp.toPx().coerceAtMost(2.5f)
                val radius = (this.size.minDimension - strokeWidth) / 2f
                val topGlint = Color.White.copy(alpha = 0.34f + 0.08f * pressure)
                val bottomGlint = Color.White.copy(alpha = 0.08f + 0.04f * pressure)
                val rimBrush =
                    Brush.verticalGradient(
                        0.0f to topGlint,
                        0.32f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1.0f to bottomGlint,
                        startY = 0f,
                        endY = this.size.height,
                    )
                drawCircle(
                    brush = rimBrush,
                    radius = radius,
                    style = Stroke(width = strokeWidth),
                )
            }
        Box(
            modifier =
                modifier
                    .size(size)
                    .graphicsLayer {
                        shadowElevation = QuietGlassDefaults.controlShadowElevation.toPx()
                        scaleX = motion.scale
                        scaleY = motion.scale
                        shape = CircleShape
                        clip = false
                    },
            contentAlignment = Alignment.Center,
        ) {
            MochiGlassSurface(
                modifier = Modifier.fillMaxSize(),
                material =
                    if (prominent) {
                        MochiGlass(
                            style = MochiGlassStyle.Regular,
                            tint = colors.accent.copy(alpha = if (darkTheme) 0.12f else 0.14f),
                        )
                    } else {
                        MochiTheme.materials.controlGlass
                    },
                backdrop = backdrop,
                cornerRadius = size / 2,
                interactionSource = interactionSource,
            ) {
                val glassDark = LocalMochiGlassDark.current
                val iconColor =
                    quietGlassIconTint(
                        dark = glassDark,
                        prominent = prominent,
                        ink = colors.ink,
                    )
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .semantics { this.contentDescription = contentDescription }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                enabled = enabled,
                                role = Role.Button,
                                onClickLabel = contentDescription,
                                onClick = onClick,
                            )
                            .then(rimGlint),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier.graphicsLayer {
                                scaleX = motion.iconScale
                                scaleY = motion.iconScale
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        icon(if (enabled) iconColor else iconColor.copy(alpha = 0.5f))
                    }
                }
            }
        }
    } else {
        val fallbackTint = if (prominent) colors.accentOn else colors.ink
        MochiIconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            style = fallbackStyle,
            size = size,
            cornerRadius = if (preset == UiStylePreset.NOTHING) 10.dp else 19.dp,
        ) {
            Box(
                modifier = Modifier.semantics { this.contentDescription = contentDescription },
                contentAlignment = Alignment.Center,
            ) {
                icon(if (enabled) fallbackTint else colors.faint)
            }
        }
    }
}
