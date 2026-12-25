package com.unifiedledger.ui

import com.unifiedledger.ui.shell.CatalogCommandLanding
import com.unifiedledger.ui.shell.DARK_CATALOG_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkCatalogCommandResult
import com.unifiedledger.ui.shell.DarkCatalogSnapshotResult
import com.unifiedledger.ui.shell.landCatalogReadOutcome
import com.unifiedledger.ui.shell.landCatalogWriteOutcome
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DarkCatalogGenerationTest {
    @Test
    fun catalogLandingDiscardsSupersededGenerationReadsAndWrites() =
        runBlocking {
            val facade = minimalP503LedgerFacade(catalogSnapshot = { darkCatalogSampleSnapshot(version = 1L) })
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

            val staleRead = LeaseOutcome.Completed(1, DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 1L)))
            val staleReadResult =
                landCatalogReadOutcome(
                    outcome = staleRead,
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkCatalogSnapshotResult.Unavailable("not ready") },
                    stale = { DarkCatalogSnapshotResult.Unavailable(DARK_CATALOG_GENERATION_CHANGED_MESSAGE) },
                )
            assertEquals(
                DARK_CATALOG_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkCatalogSnapshotResult.Unavailable>(staleReadResult).message,
            )

            val currentRead = LeaseOutcome.Completed(2, DarkCatalogSnapshotResult.Loaded(darkCatalogSampleSnapshot(version = 2L)))
            val currentLoaded =
                assertIs<DarkCatalogSnapshotResult.Loaded>(
                    landCatalogReadOutcome(
                        outcome = currentRead,
                        isCurrentGeneration = scope::isCurrentGeneration,
                        notReady = { DarkCatalogSnapshotResult.Unavailable("not ready") },
                        stale = { DarkCatalogSnapshotResult.Unavailable("stale") },
                    ),
                )
            assertEquals(2L, currentLoaded.snapshot.catalogVersion)

            var notifications = 0
            val writeLanding =
                CatalogCommandLanding(
                    result = DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false)),
                    writeSucceeded = true,
                )
            val staleWriteResult =
                landCatalogWriteOutcome(
                    outcome = LeaseOutcome.Completed(1, writeLanding),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkCatalogCommandResult.Failed("not ready") },
                    stale = { DarkCatalogCommandResult.Failed(DARK_CATALOG_GENERATION_CHANGED_MESSAGE) },
                    onWriteSuccess = { notifications += 1 },
                )
            assertEquals(
                DARK_CATALOG_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkCatalogCommandResult.Failed>(staleWriteResult).message,
            )
            assertEquals(0, notifications)

            val currentWriteResult =
                landCatalogWriteOutcome(
                    outcome = LeaseOutcome.Completed(2, writeLanding),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkCatalogCommandResult.Failed("not ready") },
                    stale = { DarkCatalogCommandResult.Failed("stale") },
                    onWriteSuccess = { notifications += 1 },
                )
            assertIs<DarkCatalogCommandResult.Succeeded>(currentWriteResult)
            assertEquals(1, notifications)
        }
}
