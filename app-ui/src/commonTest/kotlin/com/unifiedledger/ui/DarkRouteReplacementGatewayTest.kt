package com.unifiedledger.ui

import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementCommitBinding
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.OccupiedImportCommand
import com.unifiedledger.application.importRouteReplacementFingerprint
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkRouteReplacementPreviewResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import com.unifiedledger.ui.shell.RouteReplacementNotificationKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkRouteReplacementGatewayTest {
    @Test
    fun matchingRouteReplacementRecheckTriggersDeduplicatedGatewayWriteSuccess() =
        runBlocking<Unit> {
            val request =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(darkRouteLedgerId, ImportRequestId("route-req-1")),
                    candidateId = darkRouteCandidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = darkRouteVersionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(darkRouteObservedAccount, darkRouteOtherAccount),
                    createdAt = darkRouteCreatedAt,
                )
            val binding =
                ImportRouteReplacementCommitBinding(
                    commandKind = "route_replace",
                    scopeId = darkRouteCandidateId.value,
                    requestFingerprint = importRouteReplacementFingerprint(request),
                    candidateId = darkRouteCandidateId.value,
                    transactionId = darkRouteTransactionId.value,
                    createdTransactionId = darkRouteTransactionId.value,
                    expectedRouteSequence = 1,
                    expectedContentHash = request.expectedContentHash,
                    expectedCurrentVersionId = darkRouteVersionId.value,
                    resultKind = "accepted",
                    routeSequence = 2,
                    routeKind = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
                    routeCategoryId = null,
                    routeFundingAccountId = null,
                    routeFromAccountId = darkRouteObservedAccount.value,
                    routeToAccountId = darkRouteOtherAccount.value,
                    routeOriginalTransactionId = null,
                    replacementVersionId = "version-replacement-1",
                )
            var writeSuccessCount = 0
            val gateway =
                LedgerLeaseDarkImportGateway(
                    leaseScope = darkRouteScopeFor(darkRouteFacadeWithRouteStatus(OccupiedImportCommand(binding))),
                    onWriteSuccess = { writeSuccessCount += 1 },
                )

            val resolution = gateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
            assertEquals(
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1")),
                resolution,
            )
            assertEquals(1, writeSuccessCount)

            // The same frozen request rechecked again stays deduplicated.
            gateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
            assertEquals(1, writeSuccessCount)

            // Recheck is ledger-identity based: an old previewGeneration on the SAME ledger still
            // resolves cleanly (and stays deduplicated).
            val sameLedgerOldGeneration = gateway.recheckRouteReplacementAt(request, expectedGeneration = 99)
            assertEquals(
                ImportRouteReplacementCommitResolution.MatchingReceipt(darkRouteTransferReceipt("route-req-1")),
                sameLedgerOldGeneration,
            )
            assertEquals(1, writeSuccessCount)

            // A DIFFERENT ledger loaded in the runtime is refused without touching it or firing writes.
            val otherLedgerGateway =
                LedgerLeaseDarkImportGateway(
                    leaseScope =
                        darkRouteScopeFor(
                            darkRouteFacadeWithRouteStatus(OccupiedImportCommand(binding), LedgerId("ledger-other")),
                        ),
                    onWriteSuccess = { writeSuccessCount += 1 },
                )
            val wrongLedger = otherLedgerGateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
            assertEquals(ImportRouteReplacementCommitResolution.Unavailable, wrongLedger)
            assertEquals(1, writeSuccessCount)
        }

    @Test
    fun routeReplacementNotificationKeyIsStructuredAndConcurrentDedupIsAtomic() =
        runBlocking<Unit> {
            // Structured key: delimiter-containing ids cannot collide.
            assertTrue(
                RouteReplacementNotificationKey(LedgerId("a:b"), ImportRequestId("c")) !=
                    RouteReplacementNotificationKey(LedgerId("a"), ImportRequestId("b:c")),
            )
            val request =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(darkRouteLedgerId, ImportRequestId("route-req-concurrent")),
                    candidateId = darkRouteCandidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = darkRouteVersionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(darkRouteObservedAccount, darkRouteOtherAccount),
                    createdAt = darkRouteCreatedAt,
                )
            val binding =
                ImportRouteReplacementCommitBinding(
                    commandKind = "route_replace",
                    scopeId = darkRouteCandidateId.value,
                    requestFingerprint = importRouteReplacementFingerprint(request),
                    candidateId = darkRouteCandidateId.value,
                    transactionId = darkRouteTransactionId.value,
                    createdTransactionId = darkRouteTransactionId.value,
                    expectedRouteSequence = 1,
                    expectedContentHash = request.expectedContentHash,
                    expectedCurrentVersionId = darkRouteVersionId.value,
                    resultKind = "accepted",
                    routeSequence = 2,
                    routeKind = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
                    routeCategoryId = null,
                    routeFundingAccountId = null,
                    routeFromAccountId = darkRouteObservedAccount.value,
                    routeToAccountId = darkRouteOtherAccount.value,
                    routeOriginalTransactionId = null,
                    replacementVersionId = "version-replacement-1",
                )
            var writeSuccessCount = 0
            val gateway =
                LedgerLeaseDarkImportGateway(
                    leaseScope = darkRouteScopeFor(darkRouteFacadeWithRouteStatus(OccupiedImportCommand(binding))),
                    onWriteSuccess = { writeSuccessCount += 1 },
                )
            val results =
                List(8) {
                    async(Dispatchers.Default) {
                        var resolution: ImportRouteReplacementCommitResolution =
                            ImportRouteReplacementCommitResolution.Unavailable
                        repeat(32) {
                            resolution = gateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
                            if (resolution is ImportRouteReplacementCommitResolution.MatchingReceipt) return@async resolution
                            yield()
                        }
                        resolution
                    }
                }.map { it.await() }
            assertTrue(results.all { it is ImportRouteReplacementCommitResolution.MatchingReceipt })
            assertEquals(1, writeSuccessCount)
        }

    @Test
    fun gatewayDefaultsKeepOldImplementationsSourceCompatible() =
        runBlocking<Unit> {
            val gateway =
                object : DarkImportGateway {
                    override fun availableFormats(): List<com.unifiedledger.ui.shell.DarkImportFormatOption> = emptyList()

                    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

                    override fun launchFilePick(format: com.unifiedledger.application.ImportFormatId): Boolean = false

                    override suspend fun intakePickedFile(
                        format: com.unifiedledger.application.ImportFormatId,
                        file: PickedImportFile,
                    ): com.unifiedledger.ui.shell.DarkImportIntakeResult =
                        com.unifiedledger.ui.shell.DarkImportIntakeResult
                            .Unavailable("unused")

                    override suspend fun loadPendingCandidates(
                        sessionInputRef: String?,
                        afterCandidateId: String?,
                    ): com.unifiedledger.ui.shell.DarkImportPendingPageResult =
                        com.unifiedledger.ui.shell.DarkImportPendingPageResult
                            .Unavailable("unused")

                    override suspend fun confirmCandidate(
                        candidateId: ImportCandidateId,
                        decision: com.unifiedledger.ui.shell.DarkImportConfirmDecision,
                        existingRequest: com.unifiedledger.application.ImportCandidateConfirmRequest?,
                    ): com.unifiedledger.ui.shell.DarkImportConfirmResult =
                        com.unifiedledger.ui.shell.DarkImportConfirmResult
                            .Rejected("unused")

                    override suspend fun ignoreCandidate(
                        candidateId: ImportCandidateId,
                        item: com.unifiedledger.ui.shell.DarkImportCandidateItem,
                    ): com.unifiedledger.ui.shell.DarkImportIgnoreResult =
                        com.unifiedledger.ui.shell.DarkImportIgnoreResult
                            .Failed("unused")
                }
            assertFalse(gateway.sessionManagementAvailable)
            assertFalse(gateway.routeReplacementAvailable)
            assertNull(gateway.ledgerId)
            assertNull(gateway.currentTimeText())
            assertNull(gateway.nextImportSessionUndoRequestId())
            assertNull(gateway.nextRouteReplacementRequestId())
            assertTrue(gateway.loadImportSessions() is com.unifiedledger.ui.shell.DarkImportSessionsResult.Unavailable)
            assertTrue(gateway.previewRouteReplacement(darkRouteTransactionId) is DarkRouteReplacementPreviewResult.InvalidRead)
            assertEquals(
                ImportRouteReplacementCommitResolution.Unavailable,
                gateway.recheckRouteReplacement(
                    ImportRouteReplacementRequest(
                        identity = ImportRequestIdentity(darkRouteLedgerId, ImportRequestId("req-default")),
                        candidateId = darkRouteCandidateId,
                        expectedContentHash = "hash",
                        expectedLatestRouteSequence = 1,
                        expectedCurrentVersionId = darkRouteVersionId,
                        target = ImportRouteReplacementTarget.CompleteOwnTransfer(darkRouteObservedAccount, darkRouteOtherAccount),
                        createdAt = darkRouteCreatedAt,
                    ),
                ),
            )
        }
}
