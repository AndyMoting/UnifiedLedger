package com.unifiedledger.ui

import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DARK_SWIPE_FULL_SWIPE_AUTO_VOID
import com.unifiedledger.ui.shell.DarkLedgerRowAction
import com.unifiedledger.ui.shell.DarkLedgerSwipeState
import com.unifiedledger.ui.shell.DarkSwipeAxis
import com.unifiedledger.ui.shell.darkLedgerRowActionLabel
import com.unifiedledger.ui.shell.darkSwipeFullSwipeAction
import com.unifiedledger.ui.shell.darkSwipeLockAxis
import com.unifiedledger.ui.shell.darkSwipeRevealOffset
import com.unifiedledger.ui.shell.darkSwipeSettleOpenRow
import com.unifiedledger.ui.shell.darkSwipeVerticalScrollCollapses
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkLedgerSwipePolicyTest {
    @Test
    fun horizontalLockRequiresTouchSlopAndRatio() {
        assertEquals(
            DarkSwipeAxis.Horizontal,
            darkSwipeLockAxis(totalDx = 20f, totalDy = 10f, touchSlop = 8f),
        )
        assertEquals(
            DarkSwipeAxis.Horizontal,
            darkSwipeLockAxis(totalDx = -20f, totalDy = 5f, touchSlop = 8f),
        )
        assertNull(darkSwipeLockAxis(totalDx = 7f, totalDy = 0f, touchSlop = 8f))
        // 15 is not strictly greater than 1.5 * 10, so the gesture is not locked horizontal.
        assertEquals(
            DarkSwipeAxis.Vertical,
            darkSwipeLockAxis(totalDx = 15f, totalDy = 10f, touchSlop = 8f),
        )
    }

    @Test
    fun verticalScrollWinsOverDiagonalDrift() {
        assertEquals(
            DarkSwipeAxis.Vertical,
            darkSwipeLockAxis(totalDx = 12f, totalDy = 30f, touchSlop = 8f),
        )
        assertNull(darkSwipeLockAxis(totalDx = 3f, totalDy = 4f, touchSlop = 8f))
        assertTrue(darkSwipeVerticalScrollCollapses(DarkSwipeAxis.Vertical))
        assertFalse(darkSwipeVerticalScrollCollapses(DarkSwipeAxis.Horizontal))
        assertFalse(darkSwipeVerticalScrollCollapses(null))
    }

    @Test
    fun singleRowOpenPolicyKeepsAtMostOneRowOpen() {
        var state = DarkLedgerSwipeState()
        state = state.open("row-a")
        assertEquals("row-a", state.openRowId)
        state = state.open("row-b")
        assertEquals("row-b", state.openRowId)
        assertEquals(state, state.onTouchRow("row-b"))
        assertNull(state.onTouchRow("row-a").openRowId)
        assertNull(state.collapse().openRowId)
    }

    @Test
    fun settleOnlyOpensRowAndFullSwipeNeverAutoVoids() {
        val reveal = 200f
        assertEquals(
            "row-a",
            darkSwipeSettleOpenRow("row-a", offsetPx = -reveal, revealWidthPx = reveal),
        )
        assertEquals(
            "row-a",
            darkSwipeSettleOpenRow("row-a", offsetPx = -reveal * 0.5f, revealWidthPx = reveal),
        )
        assertNull(darkSwipeSettleOpenRow("row-a", offsetPx = -reveal * 0.2f, revealWidthPx = reveal))
        assertNull(darkSwipeSettleOpenRow("row-a", offsetPx = 0f, revealWidthPx = reveal))
        assertNull(darkSwipeSettleOpenRow("row-a", offsetPx = -reveal, revealWidthPx = 0f))
        assertFalse(DARK_SWIPE_FULL_SWIPE_AUTO_VOID)
        assertNull(darkSwipeFullSwipeAction())
    }

    @Test
    fun revealOffsetOnlyMovesLeftWithinRevealWidth() {
        assertEquals(0f, darkSwipeRevealOffset(offsetPx = 50f, revealWidthPx = 200f))
        assertEquals(-120f, darkSwipeRevealOffset(offsetPx = -120f, revealWidthPx = 200f))
        assertEquals(-200f, darkSwipeRevealOffset(offsetPx = -800f, revealWidthPx = 200f))
    }

    @Test
    fun actionLabelsAreFixedVerbsAndIgnoreAmountMask() {
        val id = TransactionId("tx-swipe-1")
        val recategorize = DarkLedgerRowAction.Recategorize(id)
        val void = DarkLedgerRowAction.Void(id)
        for (masked in listOf(false, true)) {
            assertEquals("改分类", darkLedgerRowActionLabel(recategorize, masked))
            assertEquals("作废", darkLedgerRowActionLabel(void, masked))
        }
        assertEquals(id, recategorize.id)
        assertEquals(id, void.id)
    }
}
