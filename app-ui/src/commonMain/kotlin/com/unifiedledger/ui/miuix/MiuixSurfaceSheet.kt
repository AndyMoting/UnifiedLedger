package com.unifiedledger.ui.miuix

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.HigMotion
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 底部 Sheet 最大占屏比：与记一笔同一档，露出上一页的一条边。 */
internal const val MIUIX_SHEET_HEIGHT_FRACTION = 0.92f

/** Sheet 顶部的圆角。 */
internal val MIUIX_SHEET_CORNER = 28.dp

/** 上层压暗的深度。 */
internal const val MIUIX_SHEET_SCRIM_ALPHA = 0.42f

/** 上滑入场时长；与推入页同一套曲线，只是方向从下往上。 */
internal const val MIUIX_SHEET_ENTER_MS = HigMotion.MODAL_MS

/** 往下拖多少算关闭。 */
private val MIUIX_SHEET_DISMISS_DP = 110.dp

/** 短内容 Sheet 的拖拽关闭阈值取实际测量高度的这一比例。 */
private const val MIUIX_SHEET_DISMISS_HEIGHT_RATIO = 0.25f

/**
 * 拖拽关闭阈值：以固定 dp 为上限，并按实际测量高度收缩，短 Sheet 不会因为固定阈值显得拖不动。
 */
internal fun miuixSheetDismissThresholdPx(
    baseDismissPx: Float,
    measuredHeightPx: Int,
): Float =
    if (measuredHeightPx <= 0) {
        baseDismissPx
    } else {
        minOf(baseDismissPx, measuredHeightPx * MIUIX_SHEET_DISMISS_HEIGHT_RATIO)
    }

/**
 * 轻量二级面：底部上滑的 Sheet，下面垫着上一页。D-375 第 9 条把这四页定成 Sheet（搜索、
 * 标签/商家浏览、收支日历、预算配置），重一点的页面才用推入。
 *
 * [parent] 是垫在下面的页面（只读，宿主传上一页的投影）；[content] 是 Sheet 的内容，自己带标题行。
 * [onDismiss] 非空时支持往下拖关闭：拖过自适应阈值（固定上限 [MIUIX_SHEET_DISMISS_DP] 与实际高度
 * 的 25% 取较小值）或者甩得够快就关。
 * [fillMaxHeightFraction] 为 true 时固定占屏 [MIUIX_SHEET_HEIGHT_FRACTION]；默认按内容高度包裹并
 * 以 92% 屏幕高度为上限，长列表内容自带滚动/填充时仍会撑满该上限。
 */
@Composable
internal fun MiuixSurfaceSheet(
    parent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    fillMaxHeightFraction: Boolean = false,
    content: @Composable () -> Unit,
) {
    val entrance = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val dismissPx = with(LocalDensity.current) { MIUIX_SHEET_DISMISS_DP.toPx() }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, tween(MIUIX_SHEET_ENTER_MS, easing = HigMotion.standard))
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val maxSheetHeight = maxHeight * MIUIX_SHEET_HEIGHT_FRACTION
        parent()
        var measuredHeight by remember { mutableIntStateOf(0) }
        val dismissThreshold = miuixSheetDismissThresholdPx(dismissPx, measuredHeight)
        // 上一页压暗；Sheet 上滑时一起淡入，往下拖时跟着变浅。
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(
                            alpha =
                                MIUIX_SHEET_SCRIM_ALPHA * entrance.value *
                                    (1f - (drag.value / dismissThreshold).coerceIn(0f, 1f)),
                        ),
                    ),
        )
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(
                        if (fillMaxHeightFraction) {
                            Modifier.fillMaxHeight(MIUIX_SHEET_HEIGHT_FRACTION)
                        } else {
                            Modifier.wrapContentHeight().heightIn(max = maxSheetHeight)
                        },
                    ).onSizeChanged { measuredHeight = it.height }
                    .graphicsLayer { translationY = (1f - entrance.value) * size.height + drag.value }
                    .clip(RoundedCornerShape(topStart = MIUIX_SHEET_CORNER, topEnd = MIUIX_SHEET_CORNER))
                    .background(MiuixTheme.colorScheme.surface)
                    .then(
                        if (onDismiss == null) {
                            Modifier
                        } else {
                            Modifier.draggable(
                                orientation = Orientation.Vertical,
                                state =
                                    rememberDraggableState { delta ->
                                        // 只往下拖；往上回到 0，不把 Sheet 拽出屏幕。
                                        scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) }
                                    },
                                onDragStopped = { velocity ->
                                    if (drag.value > dismissThreshold || velocity > 1500f) {
                                        onDismiss?.invoke()
                                    } else {
                                        drag.animateTo(0f, tween(MIUIX_SHEET_ENTER_MS, easing = HigMotion.standard))
                                    }
                                },
                            )
                        },
                    ),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                // 抓手：Sheet 拖得动的时候才有意义，关不掉的面上不画。
                if (onDismiss != null) {
                    Box(
                        modifier =
                            Modifier
                                .height(4.dp)
                                .fillMaxWidth(0.1f)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f)),
                    )
                }
            }
            Box(
                modifier =
                    if (fillMaxHeightFraction) {
                        Modifier.weight(1f).fillMaxWidth()
                    } else {
                        Modifier.fillMaxWidth()
                    },
            ) { content() }
        }
    }
}
