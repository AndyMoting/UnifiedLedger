package com.unifiedledger.ui.shell

import com.unifiedledger.domain.TransactionId
import kotlin.math.abs

/** Horizontal lock needs the drag to beat vertical movement by this ratio before it wins. */
internal const val DARK_SWIPE_LOCK_RATIO: Float = 1.5f

/** A row counts as opened once the reveal passes this fraction of its action width. */
internal const val DARK_SWIPE_OPEN_THRESHOLD_FRACTION: Float = 0.4f

/** Full-swipe never triggers void automatically; the revealed 「作废」 button must be tapped. */
internal const val DARK_SWIPE_FULL_SWIPE_AUTO_VOID: Boolean = false

internal const val DARK_ROW_ACTION_RECATEGORIZE_LABEL: String = "改分类"
internal const val DARK_ROW_ACTION_VOID_LABEL: String = "作废"

/** The two actions revealed by a left swipe on one ledger row. */
internal sealed interface DarkLedgerRowAction {
    val id: TransactionId

    data class Recategorize(
        override val id: TransactionId,
    ) : DarkLedgerRowAction

    data class Void(
        override val id: TransactionId,
    ) : DarkLedgerRowAction
}

internal enum class DarkSwipeAxis {
    Horizontal,
    Vertical,
}

/**
 * Locks a swipe gesture to one axis: horizontal only after passing [touchSlop] and beating the
 * vertical delta by [DARK_SWIPE_LOCK_RATIO]; otherwise any drag past [touchSlop] is vertical so
 * the list scroll always wins.
 */
internal fun darkSwipeLockAxis(
    totalDx: Float,
    totalDy: Float,
    touchSlop: Float,
): DarkSwipeAxis? {
    val absDx = abs(totalDx)
    val absDy = abs(totalDy)
    if (absDx > touchSlop && absDx > DARK_SWIPE_LOCK_RATIO * absDy) return DarkSwipeAxis.Horizontal
    if (absDy > touchSlop) return DarkSwipeAxis.Vertical
    return null
}

/** Vertical gestures always collapse the open row before the list scrolls. */
internal fun darkSwipeVerticalScrollCollapses(axis: DarkSwipeAxis?): Boolean = axis == DarkSwipeAxis.Vertical

/** Left swipe only: clamps the row translation between fully closed and the reveal width. */
internal fun darkSwipeRevealOffset(
    offsetPx: Float,
    revealWidthPx: Float,
): Float = offsetPx.coerceIn(-revealWidthPx, 0f)

/**
 * Resolves the row left open after a horizontal drag settles. Passing the reveal threshold opens
 * the row; a full swipe merely opens it as well and never auto-triggers a destructive action.
 */
internal fun darkSwipeSettleOpenRow(
    rowId: String,
    offsetPx: Float,
    revealWidthPx: Float,
): String? {
    if (revealWidthPx <= 0f) return null
    val clamped = darkSwipeRevealOffset(offsetPx, revealWidthPx)
    val open = -clamped >= revealWidthPx * DARK_SWIPE_OPEN_THRESHOLD_FRACTION
    return if (open) rowId else null
}

/** Full-swipe never resolves to an automatic destructive action. */
internal fun darkSwipeFullSwipeAction(): DarkLedgerRowAction? = null

/** At most one swipe row stays open at a time; a new row replaces (or collapses) the old one. */
internal data class DarkLedgerSwipeState(
    val openRowId: String? = null,
) {
    fun open(rowId: String): DarkLedgerSwipeState = copy(openRowId = rowId)

    fun collapse(): DarkLedgerSwipeState = copy(openRowId = null)

    /** Touching another row collapses the open row; touching the open row leaves it open. */
    fun onTouchRow(rowId: String): DarkLedgerSwipeState = if (openRowId == rowId) this else collapse()

    fun settle(
        rowId: String,
        offsetPx: Float,
        revealWidthPx: Float,
    ): DarkLedgerSwipeState = copy(openRowId = darkSwipeSettleOpenRow(rowId, offsetPx, revealWidthPx))
}

/**
 * Action labels are fixed verbs and never include an amount or transaction text, so the same
 * label is safe whether [masked] is on or off.
 */
internal fun darkLedgerRowActionLabel(
    action: DarkLedgerRowAction,
    @Suppress("UNUSED_PARAMETER") masked: Boolean,
): String =
    when (action) {
        is DarkLedgerRowAction.Recategorize -> DARK_ROW_ACTION_RECATEGORIZE_LABEL
        is DarkLedgerRowAction.Void -> DARK_ROW_ACTION_VOID_LABEL
    }
