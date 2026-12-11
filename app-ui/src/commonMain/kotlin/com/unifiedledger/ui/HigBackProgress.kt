package com.unifiedledger.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The platform-neutral predictive-back progress (spec §3.4/§8.2; D-374 决定 8): a
 * `commonMain` holder whose [progress] is the system gesture's `0f..1f` value and whose [direction] is
 * the platform's own direction code. The shared UI reads it to move and dim the parent view; it never
 * detects a left-edge gesture itself and it never introduces its own back stack.
 *
 * The platform root owns the instance and drives it from its predictive-back callback; `cancel()`
 * starts the bounded release when the user lets go without completing, and [commit] pins it at the end
 * while the animation drains. Every write is a snapshot-state write, so a reader recomposes.
 *
 * **The bounded release (D-S5f-2, spec §8.2 中途取消回原位).** The upstream `PredictiveBackHandler`
 * emits no decreasing samples after a let-go-without-completing, so a `cancel()` that snapped
 * [progress] to zero would return the page in ONE frame. `cancel()` therefore records the progress it
 * was released from ([releaseSerial] changes once per release) and the host animates a
 * `1f → 0f` ramp over ~200 ms on the shared curve, reading that ramp in the draw phase, then reports it
 * spent with [releaseConsumed] so no later host replays it. The holder itself owns no coroutine and no
 * clock: [releasedGesture] is the pure projection the host samples per frame, and `commonTest` asserts
 * the state machine without a composition.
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
     * The progress the last bounded release started from — zero when no release is pending. It is
     * cleared by the next [update] (a new gesture supersedes the release), by [commit] (a completed
     * gesture must not be unwound) and by [releaseConsumed] once a host has painted the release.
     */
    private var releaseFrom: Float by mutableFloatStateOf(0f)

    /** Whether a bounded release is still waiting for a pushed host to paint it. */
    val releasePending: Boolean get() = releaseFrom > 0f

    /**
     * Strictly increasing, one increment per bounded release. The host keys its ramp animation on this
     * value, so the release starts exactly when the holder decides one is due, a repeated cancel of the
     * same gesture cannot restart it, and a newer release always gets a fresh ramp. It is NOT reset by
     * [releaseConsumed]: reusing a serial would let a `remember(serial)` ramp at `0f` swallow a release
     * that arrives before the next recomposition. The "already played" fact is [releasePending], which
     * is what a host composed later reads.
     */
    var releaseSerial: Int by mutableIntStateOf(0)
        private set

    /** True once [commit] ran for the current gesture; cleared by [update]. */
    private var committed: Boolean = false

    /**
     * Records one gesture sample. The progress is clamped, so a platform reporting past the edge can
     * never drive a view off its bound; the direction defaults to the current one. A fresh sample also
     * ends any bounded release: the live gesture owns the page again.
     */
    fun update(
        progress: Float,
        direction: Int = this.direction,
    ) {
        committed = false
        releaseFrom = 0f
        this.progress = progress.coerceIn(0f, 1f)
        this.direction = direction
    }

    /**
     * 取消（§8.2 中途取消回原位并恢复压暗）: the page returns to rest. When a gesture was in flight and
     * was not committed, that return is handed to the host as a bounded ~200 ms release — the progress
     * a released gesture starts from plus a fresh [releaseSerial]. A cancelled gesture that had already
     * reached `1f` counts as completed (the same state [commit] pins), and a resting holder has nothing
     * to release, so both skip the release and keep the old one-frame reset.
     */
    fun cancel() {
        val releasedFrom = progress
        if (!committed && releasedFrom > 0f && releasedFrom < 1f) {
            releaseFrom = releasedFrom
            releaseSerial++
        }
        progress = 0f
        direction = DIRECTION_NONE
        committed = false
    }

    /** 提交：进度钉在 1，动画继续把它消费完；方向保留由调用方读取. A committed gesture never unwinds. */
    fun commit() {
        committed = true
        releaseFrom = 0f
        progress = 1f
    }

    /**
     * The gesture the pushed page paints during a bounded release, given the host's [ramp] (`1f` at the
     * cancel instant, `0f` at rest). It is the live [progress] plus the released-from value scaled by
     * the ramp, clamped to the same `0f..1f` domain: at `ramp = 1f` the page sits exactly where the
     * finger left it, and it decays to rest as the ramp runs out. With no release pending (or after a
     * new sample or a commit) this is just [progress]. Pure apart from the two snapshot reads, which the
     * host performs in the draw phase.
     */
    fun releasedGesture(ramp: Float): Float = (progress + releaseFrom * ramp.coerceIn(0f, 1f)).coerceIn(0f, 1f)

    /**
     * Marks the bounded release identified by [serial] as fully played out (r1 P2-1). Without this, a
     * host composed AFTER the animation — `HigDetailPush` creates one per pushed page — would read the
     * old released-from value with a fresh `1f` ramp and replay the release as a phantom unwind.
     *
     * The [serial] argument is the release the caller actually painted; a stale consumer that finishes
     * after a NEWER cancel has started passes a mismatching serial and clears nothing, so the newer
     * release is never swallowed. Only the pending marker is cleared ([releaseSerial] stays monotonic by
     * design), so a later host sees [releasePending] `false` and paints no release at all.
     */
    fun releaseConsumed(serial: Int) {
        if (serial != releaseSerial) return
        releaseFrom = 0f
    }

    companion object {
        /** 无方向. */
        const val DIRECTION_NONE: Int = 0
    }
}
