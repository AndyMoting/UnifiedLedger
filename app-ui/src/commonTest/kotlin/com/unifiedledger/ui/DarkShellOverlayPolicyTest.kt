package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkShellOverlay
import com.unifiedledger.ui.shell.DarkShellRemaining6State
import com.unifiedledger.ui.shell.darkShellOverlayDismissBlocked
import com.unifiedledger.ui.shell.darkShellOverlayRenderOrder
import com.unifiedledger.ui.shell.darkShellTopOverlay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkShellOverlayPolicyTest {
    // ---------------------------------------------------------------- shell wiring

    @Test
    fun newOverlaysJoinBackPriorityAndRenderOrder() {
        assertEquals(
            DarkShellOverlay.ROUTE_REPLACEMENT,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
                showAnnotationEdit = true,
                showRouteReplacement = true,
                showLendingPositions = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.ANNOTATION_EDIT,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
                showAnnotationEdit = true,
                showRouteReplacement = false,
                showLendingPositions = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.LENDING_POSITIONS,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = true,
                showRecycleBin = true,
                showLendingPositions = true,
            ),
        )
        assertEquals(DarkShellOverlay.entries.reversed(), darkShellOverlayRenderOrder)
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.LENDING_POSITIONS) < darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.DETAIL))
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ANNOTATION_EDIT) > darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.DETAIL))
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ROUTE_REPLACEMENT) > darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ANNOTATION_EDIT))
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ENTRY_SHEET) > darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ROUTE_REPLACEMENT))
    }

    @Test
    fun newOverlaysBlockBackWhileMutatingOrUnresolved() {
        assertTrue(darkShellOverlayDismissBlocked(DarkShellOverlay.ANNOTATION_EDIT, detailSubmitting = false, recycleSubmitting = false, annotationSubmitting = true))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.ANNOTATION_EDIT, detailSubmitting = false, recycleSubmitting = false))
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ROUTE_REPLACEMENT,
                detailSubmitting = false,
                recycleSubmitting = false,
                routeReplacementBusy = true,
            ),
        )
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ROUTE_REPLACEMENT,
                detailSubmitting = false,
                recycleSubmitting = false,
                routeReplacementUnresolved = true,
            ),
        )
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.ROUTE_REPLACEMENT, detailSubmitting = false, recycleSubmitting = false))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.LENDING_POSITIONS, detailSubmitting = true, recycleSubmitting = true))
    }

    @Test
    fun quickEntryPrefillAndTransientOverlaysResetCleanly() {
        val state = DarkShellRemaining6State()
        state.annotationEditTransactionId = "tx-edit"
        state.routeReplacementTransactionId = "tx-route"
        state.showLendingPositions = true
        state.prepareQuickEntry(originalTransactionId = "tx-original", counterpartyId = "cp-1", accountId = "account-1")
        assertNull(state.annotationEditTransactionId)
        assertNull(state.routeReplacementTransactionId)
        assertFalse(state.showLendingPositions)
        assertEquals("tx-original", state.quickEntryPrefillOriginalTransactionId)
        assertEquals("cp-1", state.quickEntryPrefillCounterpartyId)
        assertEquals("account-1", state.quickEntryPrefillAccountId)
        state.clearQuickEntryPrefill()
        assertNull(state.quickEntryPrefillOriginalTransactionId)
        assertNull(state.quickEntryPrefillCounterpartyId)
        assertNull(state.quickEntryPrefillAccountId)

        // A ledger-generation change recreates the holder, clearing every transient overlay/prefill.
        val fresh = DarkShellRemaining6State()
        assertNull(fresh.annotationEditTransactionId)
        assertNull(fresh.routeReplacementTransactionId)
        assertFalse(fresh.showLendingPositions)
        assertNull(fresh.quickEntryPrefillOriginalTransactionId)
        assertNull(fresh.quickEntryPrefillCounterpartyId)
        assertNull(fresh.quickEntryPrefillAccountId)
    }
}
