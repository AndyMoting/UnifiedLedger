package com.unifiedledger.ui

import com.unifiedledger.application.CatalogCommandReceipt
import com.unifiedledger.application.CatalogCommandRequest
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogReceiptOutcome
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.shell.DarkCatalogCommandResult
import com.unifiedledger.ui.shell.DarkCatalogSnapshotResult
import com.unifiedledger.ui.shell.DarkCatalogStepOutcome
import com.unifiedledger.ui.shell.LedgerLeaseDarkCatalogGateway
import com.unifiedledger.ui.shell.executeDarkCatalogCommandWithRetry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DarkCatalogRetryAndCommandsTest {
    @Test
    fun retryHelperReadsCatalogVersionRetriesOnceOnVersionConflictAndNotifiesOnSuccess() {
        var currentVersion = 5L
        var refreshCount = 0
        var writeSuccessCount = 0
        val seenVersions = mutableListOf<Long>()

        val result =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { darkCatalogSampleSnapshot(version = currentVersion) },
                refreshCatalog = {
                    refreshCount += 1
                    currentVersion += 1L
                },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) { expectedVersion ->
                seenVersions += expectedVersion
                if (seenVersions.size == 1) {
                    DarkCatalogStepOutcome.Failed(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
                } else {
                    DarkCatalogStepOutcome.Accepted()
                }
            }

        assertIs<DarkCatalogCommandResult.Succeeded>(result)
        assertFalse(result.noChange)
        assertEquals(listOf(5L, 6L), seenVersions)
        assertEquals(2, refreshCount)
        assertEquals(1, writeSuccessCount)
    }

    @Test
    fun retryHelperRefreshesAndReturnsConflictMessageWhenConflictPersists() {
        var refreshCount = 0
        var writeSuccessCount = 0

        val result =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { darkCatalogSampleSnapshot(version = 9L) },
                refreshCatalog = { refreshCount += 1 },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) {
                DarkCatalogStepOutcome.Failed(CatalogFailureCode.CATALOG_VERSION_CONFLICT)
            }

        val failed = assertIs<DarkCatalogCommandResult.Failed>(result)
        assertEquals(CatalogFailureCode.CATALOG_VERSION_CONFLICT, failed.failureCode)
        assertEquals("目录已变化，请刷新", failed.message)
        assertEquals(2, refreshCount)
        assertEquals(0, writeSuccessCount)
    }

    @Test
    fun retryHelperHandlesNoChangeAndCategoryHasReferencesAndCancellation() {
        var refreshCount = 0
        var writeSuccessCount = 0

        val noChange =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { darkCatalogSampleSnapshot(version = 2L) },
                refreshCatalog = { refreshCount += 1 },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) {
                DarkCatalogStepOutcome.NoChange()
            }
        val ok = assertIs<DarkCatalogCommandResult.Succeeded>(noChange)
        assertTrue(ok.noChange)
        assertEquals(1, refreshCount)
        assertEquals(1, writeSuccessCount)

        val referenced =
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { darkCatalogSampleSnapshot(version = 2L) },
                refreshCatalog = { refreshCount += 1 },
                onWriteSuccess = { writeSuccessCount += 1 },
            ) {
                DarkCatalogStepOutcome.Failed(CatalogFailureCode.CATEGORY_HAS_REFERENCES)
            }
        val refFailed = assertIs<DarkCatalogCommandResult.Failed>(referenced)
        assertEquals(CatalogFailureCode.CATEGORY_HAS_REFERENCES, refFailed.failureCode)
        assertEquals("已有引用，不能删除，请改用停用", refFailed.message)
        assertEquals(1, refreshCount)
        assertEquals(1, writeSuccessCount)

        assertFailsWith<CancellationException> {
            executeDarkCatalogCommandWithRetry(
                readSnapshot = { darkCatalogSampleSnapshot(version = 2L) },
                refreshCatalog = {},
                onWriteSuccess = {},
            ) {
                throw CancellationException("cancelled")
            }
        }
    }

    @Test
    fun ledgerLeaseCatalogGatewayLoadsSnapshotReportsUnwiredAndRethrowsCancellation() {
        runBlocking {
            val expectedSnapshot = darkCatalogSampleSnapshot(version = 7L)
            var throwCancellation = false
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = {
                        minimalP503LedgerFacade(
                            catalogSnapshot = {
                                if (throwCancellation) throw CancellationException("read cancelled")
                                expectedSnapshot
                            },
                        )
                    },
                    closeGraph = {},
                    facadeOf = { it },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            val gateway = LedgerLeaseDarkCatalogGateway(LedgerLeaseScope(owner))

            assertFalse(gateway.available)
            val loaded = assertIs<DarkCatalogSnapshotResult.Loaded>(gateway.loadCatalogSnapshot())
            assertEquals(7L, loaded.snapshot.catalogVersion)

            val unwiredWrite = gateway.renameAccount(AccountId("acc-cash"), "新名称")
            assertIs<DarkCatalogCommandResult.Failed>(unwiredWrite)

            throwCancellation = true
            assertFailsWith<CancellationException> {
                gateway.loadCatalogSnapshot()
            }
        }
    }

    @Test
    fun ledgerLeaseCatalogGatewayLoadsSnapshotWithAcquireFirstLease() =
        runBlocking {
            val expectedSnapshot = darkCatalogSampleSnapshot(version = 11L)
            val facade = minimalP503LedgerFacade(catalogSnapshot = { expectedSnapshot })
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkCatalogOwnerForFacade(facade, depths)
            val gateway = LedgerLeaseDarkCatalogGateway(scope)

            val loaded = assertIs<DarkCatalogSnapshotResult.Loaded>(gateway.loadCatalogSnapshot())

            assertEquals(11L, loaded.snapshot.catalogVersion)
            assertTrue(depths.contains(1), "the snapshot read must resolve the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
        }

    @Test
    fun ledgerLeaseCatalogGatewayCommandUsesAcquireFirstLeaseAndNotifiesOnceForRealWrite() =
        runBlocking {
            val snapshot = darkCatalogSampleSnapshot(version = 5L)
            var refreshCalls = 0
            var writeNotifications = 0
            var committedRequest: CatalogCommandRequest? = null
            val facade =
                darkCatalogTestFacade(
                    catalogSnapshot = { snapshot },
                    commit = { request, _ ->
                        committedRequest = request
                        CatalogCommandResult.Accepted(
                            CatalogCommandReceipt(
                                requestId = request.requestId,
                                outcome = CatalogReceiptOutcome.ACCEPTED,
                                newCatalogVersion = request.expectedCatalogVersion + 1L,
                            ),
                        )
                    },
                    refreshCatalog = { refreshCalls += 1 },
                )
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkCatalogOwnerForFacade(facade, depths)
            val gateway = LedgerLeaseDarkCatalogGateway(scope, onWriteSuccess = { writeNotifications += 1 })

            val result = gateway.createCategoryGroup(CategoryKind.EXPENSE, "交通", "地铁")

            assertIs<DarkCatalogCommandResult.Succeeded>(result)
            assertTrue(depths.contains(1), "the catalog command must resolve the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
            assertEquals(1, refreshCalls)
            assertEquals(1, writeNotifications)
            assertEquals(5L, committedRequest?.expectedCatalogVersion)
        }

    @Test
    fun ledgerLeaseCatalogGatewayDoesNotNotifyOnFailedWrite() =
        runBlocking {
            val snapshot = darkCatalogSampleSnapshot(version = 5L)
            var refreshCalls = 0
            var writeNotifications = 0
            val facade =
                darkCatalogTestFacade(
                    catalogSnapshot = { snapshot },
                    commit = { _, _ -> CatalogCommandResult.Conflict(CatalogFailureCode.CATALOG_VERSION_CONFLICT) },
                    refreshCatalog = { refreshCalls += 1 },
                )
            val (scope, owner) = darkCatalogOwnerForFacade(facade, mutableListOf())
            val gateway = LedgerLeaseDarkCatalogGateway(scope, onWriteSuccess = { writeNotifications += 1 })

            val failed =
                assertIs<DarkCatalogCommandResult.Failed>(
                    gateway.createCategoryGroup(CategoryKind.EXPENSE, "交通", "地铁"),
                )

            assertEquals(CatalogFailureCode.CATALOG_VERSION_CONFLICT, failed.failureCode)
            assertEquals(2, refreshCalls)
            assertEquals(0, writeNotifications)
            assertEquals(0, owner.inFlightLeaseCount)
        }
}
