package com.unifiedledger.ui.shell

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.theme.MochiTheme

/**
 * Reusable feedback surface for toasts and banners. On [com.unifiedledger.ui.UiStylePreset.IOS]
 * with an active backdrop it renders a Mochi glass surface; otherwise it falls back to a
 * [MochiSurface] filled with [fallbackColor] and [fallbackContentColor].
 */
@Composable
internal fun QuietGlassFeedbackSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = DarkLedgerTheme.style.controlCornerRadius,
    fallbackColor: Color = DarkLedgerTheme.colors.surface2,
    fallbackContentColor: Color = DarkLedgerTheme.colors.ink,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val preset = LocalUiStylePreset.current
    val backdrop = LocalMochiBackdrop.current
    if (shouldUseGlassSurface(preset, backdrop != null)) {
        val interactionSource = remember { MutableInteractionSource() }
        MochiGlassSurface(
            modifier = modifier,
            material = MochiTheme.materials.controlGlass,
            backdrop = backdrop,
            cornerRadius = cornerRadius,
            interactionSource = interactionSource,
        ) {
            content()
        }
    } else {
        val shape = RoundedCornerShape(cornerRadius)
        if (onClick != null) {
            MochiSurface(
                modifier = modifier,
                shape = shape,
                color = fallbackColor,
                contentColor = fallbackContentColor,
                onClick = onClick,
            ) {
                content()
            }
        } else {
            MochiSurface(
                modifier = modifier,
                shape = shape,
                color = fallbackColor,
                contentColor = fallbackContentColor,
            ) {
                content()
            }
        }
    }
}
