package com.unifiedledger.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The platform-neutral predictive-back progress (spec §3.4/§8.2, D-374 item 8; ask item 10): a
 * `commonMain` holder whose [progress] is the system gesture's `0f..1f` value and whose [direction] is
 * the platform's own direction code. The shared UI reads it to move and dim the parent view; it never
 * detects a left-edge gesture itself and it never introduces its own back stack.
 *
 * The platform root owns the instance and drives it from its predictive-back callback; `cancel()`
 * returns it to rest when the user lets go without completing, and [commit] pins it at the end while
 * the animation drains. Every write is a snapshot-state write, so a reader recomposes.
 */
class HigBackProgress {
    /** 手势进度，`0f..1f`；0 表示没有进行中的手势. */
    var progress: Float by mutableFloatStateOf(0f)
        private set

    /** 平台给出的方向码；[DIRECTION_NONE] 表示无方向. */
    var direction: Int by mutableIntStateOf(DIRECTION_NONE)
        private set

    /** Whether a gesture is currently in progress. */
    val isActive: Boolean get() = progress > 0f

    /**
     * Records one gesture sample. The progress is clamped, so a platform reporting past the edge can
     * never drive a view off its bound; the direction defaults to the current one.
     */
    fun update(
        progress: Float,
        direction: Int = this.direction,
    ) {
        this.progress = progress.coerceIn(0f, 1f)
        this.direction = direction
    }

    /** 取消：回到原位，方向清空（§8.2 中途取消回原位并恢复压暗）. */
    fun cancel() {
        progress = 0f
        direction = DIRECTION_NONE
    }

    /** 提交：进度钉在 1，动画继续把它消费完；方向保留由调用方读取. */
    fun commit() {
        progress = 1f
    }

    companion object {
        /** 无方向. */
        const val DIRECTION_NONE: Int = 0
    }
}
