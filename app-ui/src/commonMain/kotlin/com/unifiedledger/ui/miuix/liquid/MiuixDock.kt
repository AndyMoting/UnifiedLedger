// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.unifiedledger.ui.miuix.liquid

// 2026-12-11 UnifiedLedger 界面修订：在 Miuix 示例的 LiquidGlassNavigationBar 基础上重写。
// 与示例的差别：只保留点按切换（示例的拖动切换会把选中指示器拖出胶囊，本版本删除）；
// 指示器随选中项滑动；三格固定宽度；底部留白 12dp；玻璃参数与示例一致。

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.HigMotion
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** dock 的固定宽度：三格各 84，内 padding 4 → 内容 244。 */
private val MIUIX_DOCK_WIDTH = 252.dp

/** 胶囊高 64、内 padding 4；单格高 56；离底 12。 */
private val MIUIX_DOCK_HEIGHT = 64.dp
private val MIUIX_DOCK_INSET = 4.dp
private val MIUIX_DOCK_ITEM_HEIGHT = 56.dp
private val MIUIX_DOCK_BOTTOM_MARGIN = 12.dp

/** 图标 22、标签 11sp、图标与标签间距 1。 */
private val MIUIX_DOCK_ICON = 22.dp
private val MIUIX_DOCK_LABEL_SIZE = 11.sp

/** 按下时整体缩到 .94，指示器滑动 220ms。 */
private const val MIUIX_DOCK_PRESSED_SCALE = 0.94f
private const val MIUIX_DOCK_PRESS_MS = 120
private const val MIUIX_DOCK_INDICATOR_MS = HigMotion.TAB_FADE_IN_MS

/**
 * 悬浮玻璃 dock：三个 Tab（首页、账户、分析），常驻展开，滚动时不收起、不变形。
 *
 * 点按切换，选中指示器随选中项滑动。玻璃用 `drawBackdrop`（饱和度 + 模糊 + 折射）加自绘 1dp 细边光；
 * 设备不支持时退回实色面。
 */
@Composable
internal fun MiuixDock(
    items: List<NavigationItem>,
    selectedIndex: Int,
    onItemClick: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    isBlurActive: Boolean,
    modifier: Modifier = Modifier,
) {
    require(items.isNotEmpty()) { "the dock needs at least one item" }
    val isDark = isInDarkTheme()
    val pillShape = remember { CircleShape }
    val accent = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val containerColor =
        if (isBlurActive && backdrop != null) {
            MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.4f)
        } else {
            MiuixTheme.colorScheme.surfaceContainer
        }
    val navigationBarBottom =
        WindowInsets.navigationBars
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.padding(bottom = MIUIX_DOCK_BOTTOM_MARGIN + navigationBarBottom).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .width(MIUIX_DOCK_WIDTH)
                        .height(MIUIX_DOCK_HEIGHT)
                        .dropShadow(
                            shape = pillShape,
                            shadow = Shadow(radius = 10.dp, color = Color.Black, alpha = if (isDark) 0.2f else 0.1f),
                        ).then(
                            if (isBlurActive && backdrop != null) {
                                Modifier.drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { pillShape },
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
                                Modifier.background(containerColor, pillShape)
                            },
                        ).border(width = 1.dp, brush = miuixRimBrush(isDark), shape = pillShape),
            ) {
                val itemWidth = (maxWidth - MIUIX_DOCK_INSET * 2) / items.size
                val indicatorX by animateDpAsState(
                    targetValue = MIUIX_DOCK_INSET + itemWidth * selectedIndex.coerceIn(0, items.lastIndex),
                    animationSpec = tween(durationMillis = MIUIX_DOCK_INDICATOR_MS, easing = HigMotion.standard),
                    label = "miuixDockIndicator",
                )
                // 选中指示器：单格宽、56 高、全圆角；浅色黑 10%、深色白 10%。
                Box(
                    modifier =
                        Modifier
                            .offset(x = indicatorX, y = MIUIX_DOCK_INSET)
                            .width(itemWidth)
                            .height(MIUIX_DOCK_ITEM_HEIGHT)
                            .background(
                                color = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.10f),
                                shape = pillShape,
                            ),
                )
                Row(
                    modifier = Modifier.fillMaxSize().padding(MIUIX_DOCK_INSET).selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        val selected = index == selectedIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val pressed by interactionSource.collectIsPressedAsState()
                        val scale by animateFloatAsState(
                            targetValue = if (pressed) MIUIX_DOCK_PRESSED_SCALE else 1f,
                            animationSpec = tween(durationMillis = MIUIX_DOCK_PRESS_MS, easing = HigMotion.standard),
                            label = "miuixDockItemPress",
                        )
                        Column(
                            modifier =
                                Modifier
                                    .width(itemWidth)
                                    .height(MIUIX_DOCK_ITEM_HEIGHT)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }.clickable(
                                        interactionSource = interactionSource,
                                        indication = null,
                                        role = Role.Tab,
                                        onClickLabel = item.label,
                                        onClick = { onItemClick(index) },
                                    ).semantics { this.selected = selected },
                            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                // 装饰性：相邻标签已说明该格，避免 TalkBack 读两遍。
                                contentDescription = null,
                                tint = if (selected) accent else onSurface,
                                modifier = Modifier.size(MIUIX_DOCK_ICON),
                            )
                            Text(
                                text = item.label,
                                fontSize = MIUIX_DOCK_LABEL_SIZE,
                                fontWeight = FontWeight.Normal,
                                color = if (selected) accent else onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
