package com.unifiedledger.ui.miuix

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.components.hig.LocalHigBackProgress
import com.unifiedledger.ui.components.hig.pushSettle
import com.unifiedledger.ui.theme.HigMotion

/**
 * 二级面（推入页）从右侧滑入，返回手势进行时跟着手指走、松手未完成时退回原位。
 *
 * 状态机不动：二级面仍然是整体替换，只是替换的那一刻带上位移，返回手势也能驱动它。
 * 时长与曲线沿用 `D-374` §8.1 的推入值（460ms / 标准曲线），取消回位沿用 200ms 有界回落。
 *
 * [pushed] 为真时按推入处理；首页与编辑流程等非推入面传 false，位移恒为 0。
 */
@Composable
internal fun miuixPushModifier(pushed: Boolean): Modifier {
    if (!pushed) return Modifier
    val held = LocalHigBackProgress.current
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(targetValue = 1f, animationSpec = tween(durationMillis = HigMotion.PUSH_MS, easing = HigMotion.standard))
    }
    // 取消后的有界回落：与语音/手势宿主同一套 200ms 退场，回落后报告已消费，避免下一个宿主重放。
    val releaseSerial = held.releaseSerial
    val releasePending = held.releasePending
    val releaseRamp = remember(releaseSerial) { Animatable(1f) }
    LaunchedEffect(releaseRamp, releasePending) {
        if (releasePending) {
            try {
                releaseRamp.animateTo(targetValue = 0f, animationSpec = tween(durationMillis = HIG_PUSH_RELEASE_MS, easing = HigMotion.standard))
            } finally {
                held.releaseConsumed(releaseSerial)
            }
        }
    }
    return Modifier.graphicsLayer {
        val gesture = held.releasedGesture(releaseRamp.value)
        val settle = pushSettle(entrance.value, gesture)
        translationX = (1f - settle) * size.width
    }
}

/** 取消回位的时长，与 `HigTransitionHost` 的同一常量对齐. */
private const val HIG_PUSH_RELEASE_MS = 200

/**
 * 哪些状态算「推入页」：从主页或抽屉进去的只读/流程面。首页、交易详情（自带宿主）、编辑与提交链不在其中。
 * 纯函数，便于断言清单本身。
 */
internal fun miuixIsPushedSurface(state: P503AppState): Boolean =
    when (state) {
        is P503AppState.Search,
        is P503AppState.Browse,
        is P503AppState.Calendar,
        is P503AppState.BudgetConfig,
        is P503AppState.AccountFlow,
        is P503AppState.ReportDrilldown,
        is P503AppState.LendingPositions,
        is P503AppState.MerchantAccumulation,
        is P503AppState.RecycleBin,
        is P503AppState.BackupExport,
        is P503AppState.ReadableExport,
        is P503AppState.BackupRestore,
        is P503AppState.RouteReplacement,
        is P503AppState.ReconciliationQueue,
        is P503AppState.ReconciliationDetail,
        -> true

        else -> false
    }
