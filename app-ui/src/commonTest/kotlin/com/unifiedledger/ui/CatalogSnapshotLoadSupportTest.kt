package com.unifiedledger.ui

import com.unifiedledger.application.CatalogCommandReceipt
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogReceiptOutcome
import com.unifiedledger.application.CatalogRequestId
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The startup catalog load's pure retry/diagnosis rules and the reducer's late write-back. These
 * pin the behavior the host relies on when the first load is refused (bounded retry), when a read
 * fails (reason token + copy), and when a completed command's snapshot is unreadable (never claim
 * success for a rejection).
 */
class CatalogSnapshotLoadSupportTest {
    private val reducer = P503ReducerImpl(ParseManualExpenseAmount(), CurrencyUnit("CNY", 2))

    private val accepted =
        CatalogCommandResult.Accepted(
            CatalogCommandReceipt(
                requestId = CatalogRequestId("request-test"),
                outcome = CatalogReceiptOutcome.ACCEPTED,
                newCatalogVersion = 2L,
            ),
        )

    private fun overview(
        snapshot: CatalogSnapshotView? = null,
        dialog: CatalogDialog = CatalogDialog.None,
        notice: CatalogNotice? = null,
    ): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state =
                LedgerCurrentState(
                    LedgerId("ledger-local-test"),
                    transactions = emptyList(),
                    balances = emptyList(),
                ),
            selectedTab = P503Tab.ACCOUNTS,
            catalogSnapshot = snapshot,
            catalogDialog = dialog,
            catalogNotice = notice,
        )

    private fun snapshot(version: Long = 7L): CatalogSnapshotView = CatalogSnapshotView(version, emptyList(), emptyList())

    @Test
    fun theRetryBoundMatchesTheSharedInitialReadPolicy() {
        assertTrue(catalogLoadShouldRetryNotReady(0))
        assertTrue(catalogLoadShouldRetryNotReady(1))
        assertTrue(catalogLoadShouldRetryNotReady(2))
        assertTrue(catalogLoadShouldRetryNotReady(3))
        assertFalse(catalogLoadShouldRetryNotReady(4))
        assertFalse(catalogLoadShouldRetryNotReady(5))
    }

    @Test
    fun aNotReadyReasonUsesTheTransientBusyCopy() {
        assertEquals(
            "账户目录暂时忙，请点重试（notReady）",
            catalogLoadFailureMessage(CATALOG_LOAD_REASON_NOT_READY),
        )
    }

    @Test
    fun everyOtherReasonUsesTheReadFailureCopyAndKeepsTheToken() {
        assertEquals(
            "账户目录读取失败，请点重试（snapshotNull）",
            catalogLoadFailureMessage(CATALOG_LOAD_REASON_SNAPSHOT_NULL),
        )
        assertEquals(
            "账户目录读取失败，请点重试（snapshotError:IllegalStateException）",
            catalogLoadFailureMessage("snapshotError:IllegalStateException"),
        )
    }

    @Test
    fun theUnavailableCommandCopyFallsBackToTheExistingDefault() {
        assertEquals(DEFAULT_CATALOG_UNAVAILABLE_MESSAGE, catalogUnavailableMessageForCommand(null))
        assertEquals(
            catalogLoadFailureMessage(CATALOG_LOAD_REASON_NOT_READY),
            catalogUnavailableMessageForCommand(CATALOG_LOAD_REASON_NOT_READY),
        )
        assertEquals(
            catalogLoadFailureMessage(CATALOG_LOAD_REASON_SNAPSHOT_NULL),
            catalogUnavailableMessageForCommand(CATALOG_LOAD_REASON_SNAPSHOT_NULL),
        )
        assertEquals(
            catalogLoadFailureMessage("snapshotError:IllegalStateException"),
            catalogUnavailableMessageForCommand("snapshotError:IllegalStateException"),
        )
    }

    @Test
    fun readErrorsCarryOnlyTheExceptionClass() {
        assertEquals(
            "snapshotError:IllegalStateException",
            catalogSnapshotReadErrorReason(IllegalStateException("placeholder")),
        )
        assertEquals(
            "catalogError:IllegalStateException",
            catalogReadErrorReason(IllegalStateException("placeholder")),
        )
        assertEquals(
            "loadError:IllegalStateException",
            catalogLoadErrorReason(IllegalStateException("placeholder")),
        )
    }

    @Test
    fun anAcceptedCommandWithNoSnapshotKeepsTheHonestCommittedCopy() {
        val notice = catalogSnapshotUnavailableNoticeFor(accepted, ::catalogNoticeFor)

        assertTrue(notice.error)
        assertEquals(CATALOG_COMMAND_SNAPSHOT_UNAVAILABLE_MESSAGE, notice.message)
    }

    @Test
    fun aNoChangeCommandAlsoCountsAsLanded() {
        val noChange = CatalogCommandResult.NoChange(accepted.receipt)
        val notice = catalogSnapshotUnavailableNoticeFor(noChange, ::catalogNoticeFor)

        assertTrue(notice.error)
        assertEquals(CATALOG_COMMAND_SNAPSHOT_UNAVAILABLE_MESSAGE, notice.message)
    }

    @Test
    fun aRejectedCommandNeverClaimsItWasSubmitted() {
        val rejected = CatalogCommandResult.Rejected(CatalogFailureCode.CATALOG_NAME_CONFLICT)
        val notice = catalogSnapshotUnavailableNoticeFor(rejected, ::catalogNoticeFor)

        assertTrue(notice.error)
        assertEquals(catalogFailureMessage(CatalogFailureCode.CATALOG_NAME_CONFLICT), notice.message)
        assertNotEquals(CATALOG_COMMAND_SNAPSHOT_UNAVAILABLE_MESSAGE, notice.message)
        assertFalse(notice.message.contains("已提交"))
    }

    @Test
    fun aConflictNeverClaimsItWasSubmitted() {
        val conflict = CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
        val notice = catalogSnapshotUnavailableNoticeFor(conflict, ::catalogNoticeFor)

        assertTrue(notice.error)
        assertEquals(catalogFailureMessage(CatalogFailureCode.CATALOG_VERSION_CONFLICT), notice.message)
        assertNotEquals(CATALOG_COMMAND_SNAPSHOT_UNAVAILABLE_MESSAGE, notice.message)
        assertFalse(notice.message.contains("已提交"))
    }

    @Test
    fun aRejectWithoutABannerFallsBackToTheNotAppliedNotice() {
        val rejected = CatalogCommandResult.Rejected(CatalogFailureCode.CATALOG_NAME_CONFLICT)
        val notice = catalogSnapshotUnavailableNoticeFor(rejected) { null }

        assertTrue(notice.error)
        assertEquals(CATALOG_COMMAND_NOT_APPLIED_SNAPSHOT_UNAVAILABLE_MESSAGE, notice.message)
    }

    @Test
    fun theWriteBackFillsAStillNullSnapshot() {
        val reduced =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(), P503UiEvent.CatalogSnapshotLoaded(snapshot())),
            )

        assertEquals(snapshot(), reduced.catalogSnapshot)
    }

    @Test
    fun theWriteBackNeverReplacesAnExistingSnapshot() {
        val existing = snapshot(version = 3L)
        val state = overview(snapshot = existing)

        assertSame(state, reducer.reduce(state, P503UiEvent.CatalogSnapshotLoaded(snapshot(version = 9L))))
    }

    @Test
    fun theWriteBackKeepsTheOpenDialogAndNotice() {
        val notice = CatalogNotice("旧提示", error = true)
        val dialog = CatalogDialog.CreateAccount(nameText = "日常账户")
        val state = overview(dialog = dialog, notice = notice)

        val reduced =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.CatalogSnapshotLoaded(snapshot())),
            )

        assertNotNull(reduced.catalogSnapshot)
        assertSame(dialog, reduced.catalogDialog)
        assertSame(notice, reduced.catalogNotice)
        assertEquals(P503Tab.ACCOUNTS, reduced.selectedTab)
    }

    @Test
    fun theWriteBackIsAbsorbedOutsideTheOverview() {
        val ready = P503AppState.Ready()

        assertSame(ready, reducer.reduce(ready, P503UiEvent.CatalogSnapshotLoaded(snapshot())))
    }
}
