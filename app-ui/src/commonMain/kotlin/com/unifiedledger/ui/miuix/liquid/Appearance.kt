package com.unifiedledger.ui.miuix.liquid

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 当前主题是否为深色。显式模式优先；跟随系统或未提供模式时读系统设置。
 * 玻璃层用它决定投影和选中胶囊用黑还是用白。
 */
@Composable
@ReadOnlyComposable
internal fun isInDarkTheme(): Boolean =
    when (MiuixTheme.colorSchemeMode) {
        ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> false
        ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> true
        else -> isSystemInDarkTheme()
    }

/**
 * 玻璃边缘的细高光：1dp 描边，上亮下暗，读起来是一条干净的边而不是一整片光。
 *
 * Miuix 的双光源 `BloomStroke` 要用运行时着色器，在模拟器上会把整块玻璃涂黑（模糊、饱和度、折射三个
 * 效果都正常，只有它坏），所以这里改用可预测的自绘描边；等真机验证过再考虑换回。
 */
internal fun miuixRimBrush(dark: Boolean): Brush =
    Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.20f else 0.45f),
        0.45f to Color.White.copy(alpha = if (dark) 0.06f else 0.14f),
        1f to Color.White.copy(alpha = if (dark) 0.10f else 0.22f),
    )
