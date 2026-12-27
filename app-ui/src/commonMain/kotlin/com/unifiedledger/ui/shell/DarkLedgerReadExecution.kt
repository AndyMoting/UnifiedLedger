package com.unifiedledger.ui.shell

import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun <T> darkLeasedOnIo(
    leaseScope: LedgerLeaseScope,
    notReady: () -> T,
    failed: () -> T,
    stale: () -> T = failed,
    block: (P503LedgerFacade) -> T,
): T = darkLeasedOnIoWithGeneration(leaseScope, notReady, failed, stale) { facade, _ -> block(facade) }

/**
 * Acquire-first lease read that also hands the caller the captured lease generation and verifies
 * it before landing: a graph restored/replaced while the read was suspended is discarded as
 * [stale] instead of being returned as current data.
 */
internal suspend fun <T> darkLeasedOnIoWithGeneration(
    leaseScope: LedgerLeaseScope,
    notReady: () -> T,
    failed: () -> T,
    stale: () -> T = failed,
    block: (P503LedgerFacade, Generation) -> T,
): T =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leasedCurrentGraph { facade, generation -> block(facade, generation) }) {
                is LeaseOutcome.Completed ->
                    if (leaseScope.isCurrentGeneration(outcome.generation)) {
                        outcome.value
                    } else {
                        stale()
                    }
                LeaseOutcome.NotReady -> notReady()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failed()
        }
    }

/**
 * Lands an acquire-first read outcome only while its captured generation is still current. A
 * graph replacement between lease acquisition and publication discards the old payload instead of
 * presenting it as the new graph's data.
 */
internal fun <T> landDarkReadOutcome(
    outcome: LeaseOutcome<T>,
    isCurrentGeneration: (Generation) -> Boolean,
    notReady: () -> T,
    stale: () -> T,
): T =
    when (outcome) {
        LeaseOutcome.NotReady -> notReady()
        is LeaseOutcome.Completed ->
            if (isCurrentGeneration(outcome.generation)) {
                outcome.value
            } else {
                stale()
            }
    }

/**
 * Acquire-first read order for assets and account flow: the lease is taken before the facade is
 * resolved, the IO read returns to the caller dispatcher, and only then is the captured
 * generation checked on the landing hop. [beforeLanding] is the internal seam for the
 * dispatcher-hop generation regression test.
 */
internal suspend fun <T> darkLeasedCurrentGraphOnIo(
    leaseScope: LedgerLeaseScope,
    notReady: () -> T,
    failed: () -> T,
    stale: () -> T,
    beforeLanding: () -> Unit = {},
    block: (P503LedgerFacade, Generation) -> T,
): T =
    try {
        val outcome =
            withContext(Dispatchers.IO) {
                leaseScope.leasedCurrentGraph(block)
            }
        beforeLanding()
        landDarkReadOutcome(
            outcome = outcome,
            isCurrentGeneration = leaseScope::isCurrentGeneration,
            notReady = notReady,
            stale = stale,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        failed()
    }
