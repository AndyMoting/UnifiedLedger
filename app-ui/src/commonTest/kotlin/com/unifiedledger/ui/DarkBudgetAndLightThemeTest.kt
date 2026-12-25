package com.unifiedledger.ui

import com.unifiedledger.application.P806Period
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DarkBudgetConfigState
import com.unifiedledger.ui.shell.DarkBudgetController
import com.unifiedledger.ui.shell.DarkBudgetEditorEntry
import com.unifiedledger.ui.shell.DarkBudgetEditorState
import com.unifiedledger.ui.shell.DarkBudgetEditorStateResult
import com.unifiedledger.ui.shell.DarkBudgetSheetLauncher
import com.unifiedledger.ui.shell.DarkBudgetWriteResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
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

                    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult =
                        DarkInsightsReportResult.Unavailable

                    override suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult =
                        DarkBudgetEditorStateResult.Loaded(editorState(month))

                    override suspend fun setBudgetLimit(
                        month: YearMonth,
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
}
