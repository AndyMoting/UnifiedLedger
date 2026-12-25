package com.unifiedledger.ui.shell

/**
 * A lost export coroutine cannot still be running after the composition/graph was rebuilt, so the
 * restored surface never stays blocked in a phantom running state; it only reports the interruption.
 */
internal fun darkExportInterruptedNotice(
    savedWasRunning: Boolean,
    running: Boolean,
): String? = if (savedWasRunning && !running) "上次导出已中断，请重新开始导出" else null

internal data class DarkExportNoticeRestore(
    val notice: String?,
    val savedExportRunningAfter: Boolean,
)

/** Resolves the one-shot interrupted-export notice and consumes the persisted flag. */
internal fun darkExportNoticeOnRestore(
    savedWasRunning: Boolean,
    running: Boolean,
): DarkExportNoticeRestore =
    DarkExportNoticeRestore(
        notice = darkExportInterruptedNotice(savedWasRunning, running),
        savedExportRunningAfter = if (savedWasRunning) false else savedWasRunning,
    )
