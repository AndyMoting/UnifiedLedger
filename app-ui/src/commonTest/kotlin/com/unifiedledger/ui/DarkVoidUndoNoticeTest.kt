package com.unifiedledger.ui

import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.domain.voidReasonRejection
import com.unifiedledger.ui.shell.DarkTransactionDetailData
import com.unifiedledger.ui.shell.DARK_DIRECT_UNDO_REASON_NOTE
import com.unifiedledger.ui.shell.DARK_DIRECT_VOID_REASON_NOTE
import com.unifiedledger.ui.shell.VOID_UNDO_DURATION_MS
import com.unifiedledger.ui.shell.darkDirectUndoReason
import com.unifiedledger.ui.shell.darkDirectVoidAllowed
import com.unifiedledger.ui.shell.darkDirectVoidReason
import com.unifiedledger.ui.shell.darkVoidUndoBeginUndo
import com.unifiedledger.ui.shell.darkVoidUndoClear
import com.unifiedledger.ui.shell.darkVoidUndoClearOnFailure
import com.unifiedledger.ui.shell.darkVoidUndoDurationExpired
import com.unifiedledger.ui.shell.darkVoidUndoNoticeShow
import com.unifiedledger.ui.shell.darkVoidUndoOnTimer
import com.unifiedledger.ui.shell.darkVoidUndoUndoAllowed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkVoidUndoNoticeTest {
    private val transactionId = TransactionId("tx-undo-1")

    private fun notice(
        noticeId: Long = 1L,
        transactionId: TransactionId = this.transactionId,
        consuming: Boolean = false,
    ) = darkVoidUndoNoticeShow(
        transactionId = transactionId,
        expectedVersion = 7L,
        noticeId = noticeId,
    ).copy(consuming = consuming)

    @Test
    fun showCarriesTransactionVersionAndFreshNoticeId() {
        val shown = notice(noticeId = 3L)
        assertEquals(transactionId, shown.transactionId)
        assertEquals(7L, shown.expectedVersion)
        assertEquals(3L, shown.noticeId)
        assertFalse(shown.consuming)
    }

    @Test
    fun noticeExpiresAfterThreeSeconds() {
        assertEquals(3_000L, VOID_UNDO_DURATION_MS)
        assertFalse(darkVoidUndoDurationExpired(0L))
        assertFalse(darkVoidUndoDurationExpired(2_999L))
        assertTrue(darkVoidUndoDurationExpired(3_000L))
        assertTrue(darkVoidUndoDurationExpired(5_000L))
    }

    @Test
    fun timerClearsMatchingNoticeAndIgnoresStaleOrConsumingNotices() {
        val active = notice(noticeId = 2L)
        assertNull(darkVoidUndoOnTimer(active, noticeId = 2L))
        assertNull(darkVoidUndoOnTimer(null, noticeId = 2L))

        val newer = notice(noticeId = 3L)
        assertEquals(newer, darkVoidUndoOnTimer(newer, noticeId = 2L))

        val consuming = notice(noticeId = 2L, consuming = true)
        assertEquals(consuming, darkVoidUndoOnTimer(consuming, noticeId = 2L))
    }

    @Test
    fun singleShotUndoConsumptionPreventsDuplicateRestore() {
        val active = notice(noticeId = 4L)
        assertTrue(darkVoidUndoUndoAllowed(active, noticeId = 4L))
        assertFalse(darkVoidUndoUndoAllowed(active, noticeId = 5L))
        assertFalse(darkVoidUndoUndoAllowed(null, noticeId = 4L))

        val consuming = assertNotNull(darkVoidUndoBeginUndo(active, noticeId = 4L))
        assertTrue(consuming.consuming)
        assertEquals(4L, consuming.noticeId)
        // A second tap on the same notice is rejected while the first restore is in flight.
        assertNull(darkVoidUndoBeginUndo(consuming, noticeId = 4L))
        assertFalse(darkVoidUndoUndoAllowed(consuming, noticeId = 4L))
        // A stale tap for an older notice id is rejected as well.
        assertNull(darkVoidUndoBeginUndo(active, noticeId = 3L))
        assertNull(darkVoidUndoBeginUndo(null, noticeId = 4L))
    }

    @Test
    fun unknownOrErrorSuppressesUndoAndIgnoresStaleIds() {
        val consuming = notice(noticeId = 6L, consuming = true)
        assertNull(darkVoidUndoClearOnFailure(consuming, noticeId = 6L))

        val newer = notice(noticeId = 7L)
        assertEquals(newer, darkVoidUndoClearOnFailure(newer, noticeId = 6L))
        assertEquals(newer, darkVoidUndoClear(newer, noticeId = 6L))
        assertNull(darkVoidUndoClear(newer, noticeId = 7L))
        assertNull(darkVoidUndoClear(null, noticeId = 7L))
    }

    @Test
    fun nonVoidableGuardRespectsDomainCanVoid() {
        assertTrue(darkDirectVoidAllowed(canVoid = true, isVoided = false))
        assertFalse(darkDirectVoidAllowed(canVoid = false, isVoided = false))
        assertFalse(darkDirectVoidAllowed(canVoid = true, isVoided = true))
        assertFalse(darkDirectVoidAllowed(canVoid = false, isVoided = true))

        assertTrue(darkDirectVoidAllowed(detail(canVoid = true, isVoided = false)))
        assertFalse(darkDirectVoidAllowed(detail(canVoid = false, isVoided = false)))
        assertFalse(darkDirectVoidAllowed(detail(canVoid = true, isVoided = true)))
        assertFalse(darkDirectVoidAllowed(null))
    }

    @Test
    fun directReasonsUseCleanAuditNotes() {
        val voidReason = darkDirectVoidReason()
        assertEquals(VoidReasonCode.OTHER, voidReason.code)
        assertEquals(DARK_DIRECT_VOID_REASON_NOTE, voidReason.note)
        assertEquals("左滑作废", voidReason.note)
        assertNull(voidReasonRejection(voidReason))

        val undoReason = darkDirectUndoReason()
        assertEquals(VoidReasonCode.OTHER, undoReason.code)
        assertEquals(DARK_DIRECT_UNDO_REASON_NOTE, undoReason.note)
        assertEquals("撤销作废", undoReason.note)
        assertNull(voidReasonRejection(undoReason))
    }

    private fun detail(
        canVoid: Boolean,
        isVoided: Boolean,
    ): DarkTransactionDetailData =
        DarkTransactionDetailData(
            transactionId = transactionId,
            kind = TransactionKind.EXPENSE,
            kindLabel = "支出",
            legs = emptyList(),
            occurredAtText = "",
            statisticsAtText = "",
            creationEntryLabel = "",
            note = null,
            canVoid = canVoid,
            isVoided = isVoided,
        )
}
