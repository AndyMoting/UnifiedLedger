package com.unifiedledger.ui

import com.unifiedledger.application.P806Period
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.BudgetEditSource
import com.unifiedledger.ui.shell.BudgetEditTarget
import com.unifiedledger.ui.shell.DarkBudgetConfigState
import com.unifiedledger.ui.shell.DarkBudgetController
import com.unifiedledger.ui.shell.DarkBudgetEditorEntry
import com.unifiedledger.ui.shell.DarkBudgetEditorState
import com.unifiedledger.ui.shell.DarkBudgetEditorStateResult
import com.unifiedledger.ui.shell.DarkBudgetSheetLauncher
import com.unifiedledger.ui.shell.DarkBudgetWriteResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.shell.darkBudgetShouldAutoOpenTotal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkBudgetAndLightThemeTest {
    private val month = YearMonth(2026, 12)
    private val cny = CurrencyUnit("CNY", 2)

    private fun editorState(yearMonth: YearMonth): DarkBudgetEditorState =
        DarkBudgetEditorState(
            month = yearMonth,
            currency = cny,
            total =
                DarkBudgetEditorEntry(
                    scope = BudgetScope.Total,
                    categoryId = null,
                    label = "总预算",
                    categoryActive = true,
                    state = DarkBudgetConfigState.Unconfigured,
                    revision = 0L,
                    netExpenseMinorUnits = null,
                ),
            categories = emptyList(),
            addableCategories = emptyList(),
        )

    @Test
    fun budgetEditingMonthIsFrozenAcrossReportReloadUntilExplicitDismiss() {
        val launcher = DarkBudgetSheetLauncher()
        assertFalse(launcher.isOpen)
        assertNull(launcher.editingMonth)

        launcher.open(month)
        assertTrue(launcher.isOpen)
        assertEquals(month, launcher.editingMonth)

        // A data-version reload clears reportResult (resolvedMonth becomes null) but must not
        // tear down the open sheet: the frozen month stays put.
        launcher.open(null)
        assertEquals(month, launcher.editingMonth)
        launcher.open(YearMonth(2027, 1))
        assertEquals(month, launcher.editingMonth)
        assertTrue(launcher.isOpen)

        launcher.dismiss()
        assertFalse(launcher.isOpen)
        assertNull(launcher.editingMonth)

        launcher.open(YearMonth(2027, 1))
        assertEquals(YearMonth(2027, 1), launcher.editingMonth)
    }

    @Test
    fun budgetSubmittingCallbackFiresSynchronouslyBeforeAndAfterSuspension() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gateway =
                object : DarkInsightsGateway {
                    override val budgetAvailable: Boolean = true

                    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Unavailable

                    override suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult = DarkBudgetEditorStateResult.Loaded(editorState(month))

                    override suspend fun setBudgetLimit(
                        target: BudgetEditTarget,
                        scope: BudgetScope,
                        limitMinorUnits: Long,
                        expectedRevision: Long,
                    ): DarkBudgetWriteResult {
                        started.complete(Unit)
                        gate.await()
                        return DarkBudgetWriteResult.Accepted(newRevision = 1L)
                    }
                }
            val events = mutableListOf<Boolean>()
            val controller = DarkBudgetController(gateway, month, onSubmittingChanged = { events += it })
            controller.load()
            assertTrue(controller.openScope(BudgetScope.Total))
            controller.updateLimitText("100")

            val pending = async(Dispatchers.Unconfined) { controller.saveLimit() }
            started.await()
            assertEquals(listOf(true), events)
            assertTrue(controller.submitting)
            assertFalse(controller.saveEnabled)

            gate.complete(Unit)
            assertIs<DarkBudgetWriteResult.Accepted>(pending.await())
            assertEquals(listOf(true, false), events)
            assertFalse(controller.submitting)
        }

    @Test
    fun sharedLauncherTracksSourceLedgerGenerationAndOpenSequence() {
        val launcher = DarkBudgetSheetLauncher()
        val ledgerId = LedgerId("ledger-budget-target")

        launcher.open(
            month = month,
            source = BudgetEditSource.Ledger,
            ledgerId = ledgerId,
            recoveryGeneration = 7,
        )
        val first = launcher.target
        assertEquals(BudgetEditSource.Ledger, first?.source)
        assertEquals(month, first?.month)
        assertEquals(ledgerId, first?.ledgerId)
        assertEquals(7, first?.recoveryGeneration)
        assertEquals(1L, first?.openSequence)

        // A recomposition/re-entrant open while the sheet is open cannot replace the target.
        launcher.open(YearMonth(2027, 1), source = BudgetEditSource.Insights, ledgerId = ledgerId, recoveryGeneration = 8)
        assertEquals(first, launcher.target)

        launcher.dismiss()
        assertFalse(launcher.isOpen)
        launcher.open(month, source = BudgetEditSource.Insights, ledgerId = ledgerId, recoveryGeneration = 8)
        val second = launcher.target
        assertEquals(BudgetEditSource.Insights, second?.source)
        assertEquals(2L, second?.openSequence)
    }

    @Test
    fun budgetSheetTargetKeepsOriginTabAndDismissalReturnsToOriginMonth() {
        val ledgerOrigin =
            BudgetEditTarget(
                source = BudgetEditSource.Ledger,
                month = month,
                ledgerId = LedgerId("ledger-origin"),
                recoveryGeneration = 3,
                openSequence = 1L,
            )
        assertEquals(DarkShellTab.LEDGER, ledgerOrigin.originTab)
        assertEquals(month, ledgerOrigin.month)
        val insightsOrigin = ledgerOrigin.copy(source = BudgetEditSource.Insights, month = YearMonth(2027, 1))
        assertEquals(DarkShellTab.INSIGHTS, insightsOrigin.originTab)
        assertEquals(YearMonth(2027, 1), insightsOrigin.month)
    }

    @Test
    fun ledgerAutoOpenTotalRunsExactlyOnceAfterFirstSuccessfulLoad() {
        assertTrue(darkBudgetShouldAutoOpenTotal(autoOpenTotal = true, autoOpenConsumed = false, statePresent = true, editingPresent = false))
        assertFalse(darkBudgetShouldAutoOpenTotal(autoOpenTotal = true, autoOpenConsumed = true, statePresent = true, editingPresent = false))
        assertFalse(darkBudgetShouldAutoOpenTotal(autoOpenTotal = true, autoOpenConsumed = false, statePresent = false, editingPresent = false))
        assertFalse(darkBudgetShouldAutoOpenTotal(autoOpenTotal = true, autoOpenConsumed = false, statePresent = true, editingPresent = true))
        assertFalse(darkBudgetShouldAutoOpenTotal(autoOpenTotal = false, autoOpenConsumed = false, statePresent = true, editingPresent = false))
    }
}
