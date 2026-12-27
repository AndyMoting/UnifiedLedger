package com.unifiedledger.ui

import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.shell.DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DARK_ACCOUNT_STATS_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DARK_ASSETS_UNWIRED_MESSAGE
import com.unifiedledger.ui.shell.DARK_LEDGER_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkAccountFlowResult
import com.unifiedledger.ui.shell.DarkAccountStatsResult
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkLeasedCurrentGraphOnIo
import com.unifiedledger.ui.shell.loadAccountFlowInLease
import com.unifiedledger.ui.shell.loadAccountStatsInLease
import com.unifiedledger.ui.shell.loadAssetsInLease
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DarkLedgerLeaseReadGenerationTest {
    private class ReadGraph(
        val facade: P503LedgerFacade,
    )

    @Test
    fun runtimeReplacementBetweenIoReturnAndLandingRejectsStaleAssetAndAccountFlowOutcomes() =
        runBlocking {
            val facade = minimalP503LedgerFacade()
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { ReadGraph(facade) },
                    closeGraph = {},
                    facadeOf = { it.facade },
                )
            owner.startup()
            val leaseScope = LedgerLeaseScope(owner)
            val accountId = AccountId("account-a")
            val ioReadCompleted = CompletableDeferred<Unit>()

            val staleAssets =
                darkLeasedCurrentGraphOnIo(
                    leaseScope = leaseScope,
                    notReady = { DarkAssetsResult.Unavailable("not ready") },
                    failed = { DarkAssetsResult.Unavailable("failed") },
                    stale = { DarkAssetsResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
                    beforeLanding = {
                        assertTrue(ioReadCompleted.isCompleted)
                        owner.reopen()
                    },
                ) { leasedFacade, _ ->
                    val result = loadAssetsInLease(leasedFacade)
                    ioReadCompleted.complete(Unit)
                    result
                }
            assertEquals(
                DARK_LEDGER_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkAssetsResult.Unavailable>(staleAssets).message,
            )

            val flowReadCompleted = CompletableDeferred<Unit>()
            val staleFlow =
                darkLeasedCurrentGraphOnIo(
                    leaseScope = leaseScope,
                    notReady = { DarkAccountFlowResult.Unavailable("not ready") },
                    failed = { DarkAccountFlowResult.Unavailable("failed") },
                    stale = { DarkAccountFlowResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
                    beforeLanding = {
                        assertTrue(flowReadCompleted.isCompleted)
                        owner.reopen()
                    },
                ) { leasedFacade, _ ->
                    val result = loadAccountFlowInLease(leasedFacade, accountId, cursor = null)
                    flowReadCompleted.complete(Unit)
                    result
                }
            assertEquals(
                DARK_LEDGER_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkAccountFlowResult.Unavailable>(staleFlow).message,
            )

            val statsReadCompleted = CompletableDeferred<Unit>()
            val staleStats =
                darkLeasedCurrentGraphOnIo(
                    leaseScope = leaseScope,
                    notReady = { DarkAccountStatsResult.Unavailable("not ready") },
                    failed = { DarkAccountStatsResult.Unavailable("failed") },
                    stale = { DarkAccountStatsResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
                    beforeLanding = {
                        assertTrue(statsReadCompleted.isCompleted)
                        owner.reopen()
                    },
                ) { leasedFacade, _ ->
                    val result = loadAccountStatsInLease(leasedFacade, accountId)
                    statsReadCompleted.complete(Unit)
                    result
                }
            assertEquals(
                DARK_LEDGER_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkAccountStatsResult.Unavailable>(staleStats).message,
            )

            val freshAssets =
                darkLeasedCurrentGraphOnIo(
                    leaseScope = leaseScope,
                    notReady = { DarkAssetsResult.Unavailable("not ready") },
                    failed = { DarkAssetsResult.Unavailable("failed") },
                    stale = { DarkAssetsResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
                ) { leasedFacade, _ -> loadAssetsInLease(leasedFacade) }
            assertEquals(
                DARK_ASSETS_UNWIRED_MESSAGE,
                assertIs<DarkAssetsResult.Unavailable>(freshAssets).message,
            )

            val freshFlow =
                darkLeasedCurrentGraphOnIo(
                    leaseScope = leaseScope,
                    notReady = { DarkAccountFlowResult.Unavailable("not ready") },
                    failed = { DarkAccountFlowResult.Unavailable("failed") },
                    stale = { DarkAccountFlowResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
                ) { leasedFacade, _ ->
                    loadAccountFlowInLease(leasedFacade, accountId, cursor = null)
                }
            assertEquals(
                DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE,
                assertIs<DarkAccountFlowResult.Unavailable>(freshFlow).message,
            )

            val freshStats =
                darkLeasedCurrentGraphOnIo(
                    leaseScope = leaseScope,
                    notReady = { DarkAccountStatsResult.Unavailable("not ready") },
                    failed = { DarkAccountStatsResult.Unavailable("failed") },
                    stale = { DarkAccountStatsResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
                ) { leasedFacade, _ -> loadAccountStatsInLease(leasedFacade, accountId) }
            assertEquals(
                DARK_ACCOUNT_STATS_UNWIRED_MESSAGE,
                assertIs<DarkAccountStatsResult.Unavailable>(freshStats).message,
            )

            val gateway = LedgerLeaseDarkLedgerReadGateway(leaseScope)
            assertEquals(
                DARK_ASSETS_UNWIRED_MESSAGE,
                assertIs<DarkAssetsResult.Unavailable>(gateway.loadAssets()).message,
            )
            assertEquals(
                DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE,
                assertIs<DarkAccountFlowResult.Unavailable>(gateway.loadAccountFlow(accountId)).message,
            )
            assertEquals(
                DARK_ACCOUNT_STATS_UNWIRED_MESSAGE,
                assertIs<DarkAccountStatsResult.Unavailable>(gateway.loadAccountStats(accountId)).message,
            )
        }
}
