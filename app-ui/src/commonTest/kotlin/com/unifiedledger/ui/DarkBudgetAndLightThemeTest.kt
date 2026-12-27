package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import com.unifiedledger.ui.shell.quietGlassIconTint
import com.unifiedledger.ui.shell.quietGlassSurfaceTone
import com.unifiedledger.ui.theme.darkLedgerColors
import com.unifiedledger.ui.theme.lightLedgerColors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.math.pow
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

    @Test
    fun budgetSheetAndImportPreviewSurfacesKeepWarmPaperContrastInBothModes() {
        val light = lightLedgerColors()
        val dark = darkLedgerColors()
        assertEquals(Color(0xFFFAF9F5), light.bg)
        assertEquals(Color(0xFF1C1C1A), dark.bg)
        for ((themeName, colors) in listOf("light" to light, "dark" to dark)) {
            val darkTheme = themeName == "dark"
            val surfaces =
                listOf(
                    "bg" to colors.bg,
                    "surface" to colors.surface,
                    "surface2" to colors.surface2,
                    "surface3" to colors.surface3,
                )
            for ((surfaceName, surface) in surfaces) {
                val roles =
                    listOf(
                        "body" to colors.ink,
                        "muted" to colors.muted,
                        "income" to colors.green,
                        "expense" to colors.ink,
                        "transfer" to colors.transfer,
                        "danger" to colors.signal,
                        "warning" to colors.amber,
                    )
                for ((roleName, role) in roles) {
                    val ratio = contrastRatio(role, surface)
                    assertTrue(
                        ratio >= 4.5,
                        "$themeName $roleName on $surfaceName contrast $ratio is below WCAG AA 4.5:1",
                    )
                }
            }
            assertTrue(contrastRatio(colors.accentOn, colors.accent) >= 4.5, "$themeName primary button")
            val glass = quietGlassSurfaceTone(darkTheme)
            val icon = quietGlassIconTint(dark = darkTheme, prominent = false, ink = colors.ink, surface = glass)
            assertTrue(contrastRatio(icon.compositeOver(glass), glass) >= 4.5, "$themeName glass icon contrast")
            assertEquals(colors.ink, colors.red, "$themeName expense uses primary ink")
        }
    }

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Double {
        val lighter = maxOf(relativeLuminance(foreground), relativeLuminance(background))
        val darker = minOf(relativeLuminance(foreground), relativeLuminance(background))
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(component: Float): Double {
            val value = component.toDouble()
            return if (value <= 0.03928) {
                value / 12.92
            } else {
                ((value + 0.055) / 1.055).pow(2.4)
            }
        }
        return 0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)
    }
}
