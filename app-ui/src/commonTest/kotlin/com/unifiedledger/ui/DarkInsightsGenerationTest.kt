package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.landInsightsAuxiliaryOutcome
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class DarkInsightsGenerationTest {
    @Test
    fun auxiliaryLandingDiscardsSupersededGenerationResults() =
        runBlocking {
            val facade = minimalP503LedgerFacade()
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { facade },
                    closeGraph = {},
                    facadeOf = { it },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            assertIs<ReopenResult.Reopened>(owner.reopen())
            val scope = LedgerLeaseScope(owner)
            assertEquals(2, owner.activeGeneration)

            val readyTrend = DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(emptyList()))
            val staleTrend =
                landInsightsAuxiliaryOutcome(
                    outcome = LeaseOutcome.Completed(1, readyTrend),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkInsightsTrendResult.Unavailable },
                    stale = { DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
                )
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsTrendResult.Failed>(staleTrend).message,
            )
            val currentTrend =
                landInsightsAuxiliaryOutcome(
                    outcome = LeaseOutcome.Completed(2, readyTrend),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkInsightsTrendResult.Unavailable },
                    stale = { DarkInsightsTrendResult.Failed("stale") },
                )
            assertIs<DarkInsightsTrendResult.Ready>(currentTrend)

            val budget =
                DarkBudgetProgress(
                    currency = darkInsightsCny,
                    netExpenseMinorUnits = 3_000L,
                    limitMinorUnits = 5_000L,
                    remainingMinorUnits = 2_000L,
                    overspentMinorUnits = 0L,
                )
            assertNull(
                landInsightsAuxiliaryOutcome<DarkBudgetProgress?>(
                    outcome = LeaseOutcome.Completed(1, budget),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { null },
                    stale = { null },
                ),
            )
            assertEquals(
                budget,
                landInsightsAuxiliaryOutcome<DarkBudgetProgress?>(
                    outcome = LeaseOutcome.Completed(2, budget),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { null },
                    stale = { null },
                ),
            )
        }
}
