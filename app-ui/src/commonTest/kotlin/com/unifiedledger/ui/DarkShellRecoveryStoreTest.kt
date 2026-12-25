package com.unifiedledger.ui

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.application.P801ConfirmRequestIdentity
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_IMPORT_SESSION_UNDO_UNRECOVERABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_UNKNOWN_SAFETY_WARNING
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryFrozenSnapshot
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkImportSessionController
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationStore
import com.unifiedledger.ui.shell.DarkImportSessionUndoPhase
import com.unifiedledger.ui.shell.DarkPendingOperationsHost
import com.unifiedledger.ui.shell.DarkPendingRestoreFailure
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationSnapshot
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationStore
import com.unifiedledger.ui.shell.DarkSaveableEntryFrozenSnapshotStore
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.darkDecodeImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.darkDecodeImportSessionUndoRestoreHandle
import com.unifiedledger.ui.shell.darkEncodeImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.darkEncodeImportSessionUndoRestoreHandle
import com.unifiedledger.ui.shell.darkEntryFrozenSnapshotStoreDecode
import com.unifiedledger.ui.shell.darkEntryFrozenSnapshotStoreEncode
import com.unifiedledger.ui.shell.darkImportSessionUndoHandleForSnapshot
import com.unifiedledger.ui.shell.darkImportSessionUndoOperationStoreDecode
import com.unifiedledger.ui.shell.darkImportSessionUndoOperationStoreEncode
import com.unifiedledger.ui.shell.darkQuickEntryDismissBlocked
import com.unifiedledger.ui.shell.darkRouteReplacementFrozenOperationStoreDecode
import com.unifiedledger.ui.shell.darkRouteReplacementFrozenOperationStoreEncode
import com.unifiedledger.ui.shell.darkRouteReplacementFrozenTransactionId
import com.unifiedledger.ui.shell.darkRouteReplacementSheetVisible
import com.unifiedledger.ui.shell.darkRouteReplacementShouldAutoReopen
import com.unifiedledger.ui.shell.darkRouteReplacementUnresolved
import com.unifiedledger.ui.shell.darkShellResetRemaining6Busy
import com.unifiedledger.ui.shell.darkSyncRouteReplacementBusy
import com.unifiedledger.ui.shell.shellCodecJoinList
import com.unifiedledger.ui.shell.shellCodecSplit
import com.unifiedledger.ui.shell.shellCodecSplitList
import com.unifiedledger.ui.shell.shellCodecUnescape
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkShellRecoveryStoreTest {
    private val cny = darkShellR6Cny

    private class FakeShellEntryGateway(
        private val options: DarkEntryOptions,
    ) : DarkEntryGateway {
        override suspend fun loadOptions(): DarkEntryOptionsResult = DarkEntryOptionsResult.Loaded(options)

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult = DarkEntrySubmitResult.Success
    }

    private fun routeSnapshot(
        message: String = "结果未知|含分隔符\n%",
    ): DarkRouteReplacementFrozenOperationSnapshot {
        val ledgerId = LedgerId("ledger-route")
        val txId = TransactionId("tx-route")
        val offerAccount = AccountId("acct-route-2")
        val transferAccounts =
            listOf(
                PaymentAccountOption(AccountId("acct-route-2"), CurrencyUnit("USD", 2), "美元|账户"),
            )
        val preview =
            ImportRouteReplacementPreview(
                candidateId = ImportCandidateId("candidate-route"),
                transactionId = txId,
                candidateKind = "ordinary_flow",
                providerFormat = "wechat-xlsx",
                sourceId = "source-route",
                sourceRouteKind = null,
                currentVersionId = TransactionVersionId("version-route-1"),
                expectedContentHash = "sha256:route-hash",
                authorizedRouteSequence = 0,
                latestRouteSequence = 0,
                direction = ImportRouteReplacementPreviewDirection.OUT,
                legs =
                    listOf(
                        ImportRouteReplacementPreviewLeg(
                            accountId = AccountId("acct-route-1"),
                            amountMinor = 12_345L,
                            currencyCode = "CNY",
                            currencyPrecision = 2,
                            role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                        ),
                        ImportRouteReplacementPreviewLeg(
                            accountId = AccountId("expense-route"),
                            amountMinor = -12_345L,
                            currencyCode = "CNY",
                            currencyPrecision = 2,
                            role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                        ),
                    ),
                offer =
                    ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(
                        fixedFromAccountId = AccountId("acct-route-1"),
                        fixedToAccountId = null,
                    ),
            )
        val request =
            ImportRouteReplacementRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId("route-request-1")),
                candidateId = ImportCandidateId("candidate-route"),
                expectedContentHash = "sha256:route-hash",
                expectedLatestRouteSequence = 0,
                expectedCurrentVersionId = TransactionVersionId("version-route-1"),
                target =
                    ImportRouteReplacementTarget.CompleteOwnTransfer(
                        fromAccountId = AccountId("acct-route-1"),
                        toAccountId = offerAccount,
                    ),
                createdAt = "2026-03-01T10:00:00Z",
            )
        return DarkRouteReplacementFrozenOperationSnapshot(
            request = request,
            transactionId = txId,
            preview = preview,
            transferAccounts = transferAccounts,
            transferAccountsUnavailable = false,
            previewGeneration = 7,
            message = message,
        )
    }

    private fun undoSnapshot(
        message: String = "撤销结果未确认|分隔\n%",
    ): DarkImportSessionUndoOperationSnapshot {
        val member =
            ImportSessionUndoMember(
                candidateId = "candidate-1",
                transactionId = "tx-1",
                initialVersionId = "version-1",
                authorizedRouteSequence = 2L,
                voidSequence = 0L,
            )
        val block =
            ImportSessionUndoBlock(
                kind = ImportSessionUndoBlockKind.RECONCILIATION_DEPENDENCY,
                candidateId = "candidate-1",
                transactionId = "tx-1",
            )
        val request =
            ImportSessionUndoRequest(
                ledgerId = LedgerId("ledger-undo"),
                requestId = RequestId("undo-request-1"),
                inputRef = "session-a",
                members = listOf(member),
                confirmation = ExplicitManualSave,
            )
        val detail =
            ImportSessionDetail.Recorded(
                recovery =
                    ImportSessionRecovery(
                        inputRef = "session-a",
                        formatId = "alipay-csv",
                        expectedRecordCount = 2L,
                        createdAt = "2026-03-01T10:00:00Z",
                        items =
                            listOf(
                                ImportSessionItemRecord(
                                    recordOrdinal = 0,
                                    disposition = ImportSessionItemDisposition.INTAKEN,
                                    selected = true,
                                    intakeRequestId = "intake-1",
                                    sourceId = "source-1",
                                    reviewMarker = "review:refund-marker",
                                    diagnosticCode = "DIAG_CODE",
                                    diagnosticSeverity = "warning",
                                    diagnosticScope = "candidate",
                                    diagnosticFieldRole = "amount",
                                    provenance = ImportSessionItemProvenance.PERSISTED,
                                    confirmedTransactionId = "tx-1",
                                    confirmedAt = "2026-03-01T10:01:00Z",
                                    confirmedEffective = true,
                                ),
                            ),
                        unprovenRows = listOf(ImportSessionUnprovenRow(recordOrdinal = 1, sourceId = "source-2")),
                        unlocatedRecordCount = 0L,
                    ),
            )
        val preview =
            ImportSessionUndoPreviewResult.Available(
                scopeId = "session-a",
                fingerprint = "sha256:undo-fingerprint",
                members = listOf(member),
                blocks = listOf(block),
            )
        return DarkImportSessionUndoOperationSnapshot(
            request = request,
            previewGeneration = 4,
            message = message,
            selectedInputRef = "session-a",
            detail = detail,
            undoPreview = preview,
        )
    }

    @Test
    fun quickEntryFrozenStoreRoundTripSurvivesControllerRecreationAndResetsOnlyOnLedgerGeneration() =
        runBlocking<Unit> {
            val ledgerId = LedgerId("ledger-quick-entry")
            val options =
                DarkEntryOptions(
                    currency = cny,
                    accounts = listOf(DarkEntryAccountOption(AccountId("account-1"), "现金")),
                    expenseCategories = emptyList(),
                    incomeCategories = emptyList(),
                    todayText = "2026-03-01",
                    ledgerId = ledgerId,
                    refundAvailable = true,
                )
            val snapshot =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = ledgerId.value,
                    requestId = "entry-request-1",
                    attemptedFingerprint = "sha256:entry-fingerprint",
                )
            val store = DarkSaveableEntryFrozenSnapshotStore()
            store.write(ledgerId, snapshot)
            val encoded = darkEntryFrozenSnapshotStoreEncode(store)
            val restoredStore = darkEntryFrozenSnapshotStoreDecode(encoded)
            assertEquals(snapshot, restoredStore.read(ledgerId))
            assertNull(restoredStore.read(LedgerId("ledger-other")))

            // Activity recreation: a brand-new controller with the restored store rehydrates the lock.
            val controller = DarkEntryController(FakeShellEntryGateway(options), frozenSnapshotStore = restoredStore)
            controller.load()
            assertTrue(controller.hasUnknownCommit)
            assertFalse(controller.canDismiss)
            assertEquals(snapshot, controller.frozenSnapshot)
            controller.reset()
            assertEquals(snapshot, restoredStore.snapshot)
            assertEquals(snapshot, controller.frozenSnapshot)

            // A ledger-generation reset recreates the hoisted store from an empty saveable value only.
            val resetStore = darkEntryFrozenSnapshotStoreDecode("")
            assertNull(resetStore.snapshot)
            val resetBusy = darkShellResetRemaining6Busy(DarkShellBusyState(quickEntryUnknownCommit = true))
            assertFalse(resetBusy.quickEntryUnknownCommit)
            assertTrue(
                darkQuickEntryDismissBlocked(
                    busy = DarkShellBusyState(quickEntryUnknownCommit = true),
                    frozenSnapshotPresent = false,
                ),
            )
            assertTrue(darkQuickEntryDismissBlocked(DarkShellBusyState(), frozenSnapshotPresent = true))
            assertFalse(darkQuickEntryDismissBlocked(DarkShellBusyState()))
        }

    @Test
    fun routeReplacementFrozenStoreRoundTripsSurvivesRecreationAndShellSyncNeverOrphansUnresolved() {
        val snapshot = routeSnapshot()
        val host = DarkPendingOperationsHost()
        val store = DarkRouteReplacementFrozenOperationStore(host = host)
        store.snapshot = snapshot
        val encoded = darkRouteReplacementFrozenOperationStoreEncode(store)
        assertTrue(encoded.length < 1024, "bounded route replacement handle must fit in the saved state")
        val decoded = darkRouteReplacementFrozenOperationStoreDecode(encoded, host = host)
        assertEquals(snapshot, decoded.snapshot)
        val minimal = snapshot.copy(message = null, previewGeneration = null, transferAccounts = emptyList())
        val minimalDecoded =
            darkRouteReplacementFrozenOperationStoreDecode(
                darkRouteReplacementFrozenOperationStoreEncode(DarkRouteReplacementFrozenOperationStore(minimal)),
            ).snapshot
        assertEquals(
            minimal.copy(preview = null, transferAccounts = emptyList(), transferAccountsUnavailable = false),
            minimalDecoded,
        )
        assertNull(darkRouteReplacementFrozenOperationStoreDecode("").snapshot)

        // Recreation: a new controller reading the restored store restores the frozen unknown state.
        val restored =
            DarkRouteReplacementController(
                gateway = null,
                operationStore = decoded,
            )
        assertTrue(restored.submitUnknown)
        assertTrue(restored.hasUnresolvedOperation)
        assertFalse(restored.canDismiss)
        assertEquals(snapshot.request, restored.retainedRequest)
        assertEquals(snapshot.transactionId, restored.transactionId)
        assertEquals(snapshot.preview, restored.preview)
        assertTrue(restored.entryVisible)

        // Submitting writes the store before dispatch, so unresolved stays true until resolution.
        val submitting =
            darkSyncRouteReplacementBusy(
                current = DarkShellBusyState(),
                controllerBusy = true,
                controllerUnresolved = false,
                storeHasFrozenOperation = true,
            )
        assertTrue(submitting.routeReplacementBusy)
        assertTrue(submitting.routeReplacementUnresolved)
        val unknown =
            darkSyncRouteReplacementBusy(
                current = submitting,
                controllerBusy = false,
                controllerUnresolved = true,
                storeHasFrozenOperation = true,
            )
        assertFalse(unknown.routeReplacementBusy)
        assertTrue(unknown.routeReplacementUnresolved)
        // Clearing the overlay must resync from controller + store instead of leaving a stale flag.
        val cleared =
            darkSyncRouteReplacementBusy(
                current = unknown,
                controllerBusy = false,
                controllerUnresolved = false,
                storeHasFrozenOperation = false,
            )
        assertFalse(cleared.routeReplacementUnresolved)
        assertFalse(cleared.isBusy)
        assertTrue(darkRouteReplacementUnresolved(controllerUnresolved = false, storeHasFrozenOperation = true))
        assertFalse(darkRouteReplacementUnresolved(controllerUnresolved = false, storeHasFrozenOperation = false))
        assertEquals(
            snapshot.copy(message = DARK_IMPORT_UNKNOWN_SAFETY_WARNING, diagnostic = snapshot.message),
            decoded.snapshot,
        )
    }

    @Test
    fun importSessionUndoFrozenStoreRoundTripsAndSurvivesRecreation() {
        val snapshot = undoSnapshot()
        val host = DarkPendingOperationsHost()
        val store = DarkImportSessionUndoOperationStore(initialSnapshot = snapshot, host = host)
        val encoded = darkImportSessionUndoOperationStoreEncode(store)
        assertTrue(encoded.length < 1024, "bounded undo handle must fit in the saved state")
        val decoded = darkImportSessionUndoOperationStoreDecode(encoded, host = host)
        assertEquals(snapshot, decoded.snapshot)
        assertNull(darkImportSessionUndoOperationStoreDecode("").snapshot)
        val nothingToUndo = snapshot.copy(message = null, previewGeneration = null, undoPreview = ImportSessionUndoPreviewResult.NothingToUndo)
        val nothingHost = DarkPendingOperationsHost()
        assertEquals(
            nothingToUndo,
            darkImportSessionUndoOperationStoreDecode(
                darkImportSessionUndoOperationStoreEncode(
                    DarkImportSessionUndoOperationStore(initialSnapshot = nothingToUndo, host = nothingHost),
                ),
                host = nothingHost,
            ).snapshot,
        )
        val aggregatedHost = DarkPendingOperationsHost()
        assertEquals(
            snapshot.request,
            darkImportSessionUndoOperationStoreDecode(
                darkImportSessionUndoOperationStoreEncode(
                    DarkImportSessionUndoOperationStore(
                        initialSnapshot = snapshot.copy(detail = ImportSessionDetail.Aggregated("session-a", emptyList(), emptyList())),
                        host = aggregatedHost,
                    ),
                ),
                host = aggregatedHost,
            ).snapshot?.request,
        )

        // Recreation: a new controller restores the frozen undo request as UNKNOWN and locks navigation.
        val restored = DarkImportSessionController(gateway = null, operationStore = decoded)
        assertEquals(DarkImportSessionUndoPhase.UNKNOWN, restored.undoPhase)
        assertEquals(snapshot.request, restored.frozenUndoRequest)
        assertEquals(snapshot.selectedInputRef, restored.selectedInputRef)
        assertEquals(snapshot.detail, restored.detail)
        assertEquals(snapshot.undoPreview, restored.undoPreview)
        assertFalse(restored.canDismiss)
        assertFalse(restored.canConfirmUndo)
        assertTrue(restored.isNavigationLocked)
        assertEquals(
            snapshot.copy(message = DARK_IMPORT_UNKNOWN_SAFETY_WARNING, diagnostic = snapshot.message),
            decoded.snapshot,
        )
    }

    // ---------------------------------------------------------------- Wave 2 pending-operations host

    @Test
    fun undoHandleStaysBoundedForTenThousandMembersAndRequiresHostAuthorizationOnRestore() {
        val members =
            List(10_000) { index ->
                ImportSessionUndoMember(
                    candidateId = "candidate-$index",
                    transactionId = "tx-$index",
                    initialVersionId = "version-$index",
                    authorizedRouteSequence = 1L,
                    voidSequence = 0L,
                )
            }
        val request =
            ImportSessionUndoRequest(
                ledgerId = LedgerId("ledger-undo-large"),
                requestId = RequestId("undo-request-large"),
                inputRef = "session-large",
                members = members,
                confirmation = ExplicitManualSave,
            )
        val snapshot =
            DarkImportSessionUndoOperationSnapshot(
                request = request,
                previewGeneration = 3,
                selectedInputRef = "session-large",
            )
        val host = DarkPendingOperationsHost()
        val store = DarkImportSessionUndoOperationStore(initialSnapshot = snapshot, host = host)
        val encoded = darkImportSessionUndoOperationStoreEncode(store)
        assertTrue(encoded.length < 1024, "UOS2 handle must stay under 1 KB, was ${encoded.length}")
        val handle = assertNotNull(darkDecodeImportSessionUndoRestoreHandle(encoded))
        assertEquals("explicit_manual_save", handle.authMarker)
        assertEquals(10_000, handle.memberCount)
        assertEquals("undo-request-large", handle.requestId)
        assertEquals("session-large", handle.sessionId)

        val restoredStore = darkImportSessionUndoOperationStoreDecode(encoded, host = host)
        assertNull(restoredStore.restoreFailure)
        assertEquals(request, restoredStore.snapshot?.request)
        assertEquals(
            10_000,
            restoredStore.snapshot
                ?.request
                ?.members
                ?.size,
        )
        assertSame(restoredStore.snapshot, host.undoOperation("ledger-undo-large", "undo-request-large"))

        // Process death: host empty -> explicit expired/unrecoverable state, no fabricated members.
        val expiredStore = darkImportSessionUndoOperationStoreDecode(encoded, host = DarkPendingOperationsHost())
        assertNull(expiredStore.snapshot)
        assertIs<DarkPendingRestoreFailure.Expired>(expiredStore.restoreFailure)
        val expiredController = DarkImportSessionController(gateway = null, operationStore = expiredStore)
        assertEquals(DarkImportSessionUndoPhase.UNKNOWN, expiredController.undoPhase)
        assertTrue(expiredController.undoUnrecoverable)
        assertTrue(expiredController.undoRecoveryVisible)
        assertTrue(expiredController.isNavigationLocked)
        assertNull(expiredController.frozenUndoRequest)
        assertFalse(expiredController.canConfirmUndo)
        assertFalse(expiredController.canRecheckUndo)
        assertNull(expiredController.undoMemberCount)
        assertEquals(DARK_IMPORT_SESSION_UNDO_UNRECOVERABLE_MESSAGE, expiredController.undoMessage)

        expiredController.acknowledgeUnrecoverableRestore()
        assertFalse(expiredController.undoUnrecoverable)
        assertEquals(DarkImportSessionUndoPhase.IDLE, expiredController.undoPhase)
        assertNull(expiredStore.restoreFailure)
        assertFalse(expiredController.undoRecoveryVisible)
    }

    @Test
    fun undoHandleAndFullCodecRejectWrongOrMissingAuthorizationMarker() {
        val snapshot = undoSnapshot()
        val validHandle = assertNotNull(darkImportSessionUndoHandleForSnapshot(snapshot))
        val host = DarkPendingOperationsHost()
        DarkImportSessionUndoOperationStore(initialSnapshot = snapshot, host = host)

        for (marker in listOf("auto_save", "", "ExplicitManualSave")) {
            val bad = darkEncodeImportSessionUndoRestoreHandle(validHandle.copy(authMarker = marker))
            assertNull(darkDecodeImportSessionUndoRestoreHandle(bad))
            val decoded = darkImportSessionUndoOperationStoreDecode(bad, host = host)
            assertNull(decoded.snapshot)
            assertIs<DarkPendingRestoreFailure.Corrupted>(decoded.restoreFailure)
        }
        assertNull(darkDecodeImportSessionUndoRestoreHandle(darkEncodeImportSessionUndoRestoreHandle(validHandle.copy(memberCount = 0))))

        val mismatched =
            darkImportSessionUndoOperationStoreDecode(
                darkEncodeImportSessionUndoRestoreHandle(validHandle.copy(sessionId = "other-session")),
                host = host,
            )
        assertNull(mismatched.snapshot)
        assertIs<DarkPendingRestoreFailure.Corrupted>(mismatched.restoreFailure)
        val wrongLedger =
            darkImportSessionUndoOperationStoreDecode(
                darkEncodeImportSessionUndoRestoreHandle(validHandle.copy(ledgerId = "other-ledger")),
                host = host,
            )
        assertNull(wrongLedger.snapshot)
        assertIs<DarkPendingRestoreFailure.Expired>(wrongLedger.restoreFailure)

        val full = darkEncodeImportSessionUndoOperationSnapshot(snapshot)
        assertNotNull(darkDecodeImportSessionUndoOperationSnapshot(full))
        assertNull(darkDecodeImportSessionUndoOperationSnapshot(full.replace("explicit_manual_save", "unknown_marker")))
        val emptyMembers = snapshot.copy(request = snapshot.request.copy(members = emptyList()))
        assertNull(darkDecodeImportSessionUndoOperationSnapshot(darkEncodeImportSessionUndoOperationSnapshot(emptyMembers)))
        val emptyBatch = snapshot.copy(request = snapshot.request.copy(inputRef = ""))
        assertNull(darkDecodeImportSessionUndoOperationSnapshot(darkEncodeImportSessionUndoOperationSnapshot(emptyBatch)))
    }

    @Test
    fun routeReplacementHandleRoundTripsWithHostAndColdRestoreKeepsFrozenRequestWithoutPreview() {
        val snapshot = routeSnapshot()
        val host = DarkPendingOperationsHost()
        val store = DarkRouteReplacementFrozenOperationStore(host = host)
        store.snapshot = snapshot
        val encoded = darkRouteReplacementFrozenOperationStoreEncode(store)
        assertTrue(encoded.length < 1024, "RRS2 handle must stay under 1 KB, was ${encoded.length}")
        assertEquals(snapshot, darkRouteReplacementFrozenOperationStoreDecode(encoded, host = host).snapshot)

        // Cold restore (process death / host gone): exact request survives, preview degrades to null.
        val cold = darkRouteReplacementFrozenOperationStoreDecode(encoded)
        assertNull(cold.restoreFailure)
        val coldSnapshot = assertNotNull(cold.snapshot)
        assertEquals(snapshot.request, coldSnapshot.request)
        assertEquals(snapshot.transactionId, coldSnapshot.transactionId)
        assertEquals(snapshot.previewGeneration, coldSnapshot.previewGeneration)
        assertEquals(snapshot.message, coldSnapshot.message)
        assertNull(coldSnapshot.preview)
        assertTrue(coldSnapshot.transferAccounts.isEmpty())

        val restored = DarkRouteReplacementController(gateway = null, operationStore = cold)
        assertTrue(restored.entryVisible)
        assertTrue(restored.hasUnresolvedOperation)
        assertTrue(restored.frozenRecoveryVisible)
        assertFalse(restored.canDismiss)
        assertNull(restored.preview)
        assertEquals(snapshot.request, restored.retainedRequest)
        assertEquals(snapshot.transactionId, restored.transactionId)

        val previewLess = snapshot.copy(preview = null, transferAccounts = emptyList(), transferAccountsUnavailable = false)
        assertEquals(snapshot.transactionId?.value, darkRouteReplacementFrozenTransactionId(previewLess))
        assertTrue(darkRouteReplacementShouldAutoReopen(frozenSnapshotPresent = true, active = false, transactionId = null))
        assertFalse(darkRouteReplacementShouldAutoReopen(frozenSnapshotPresent = true, active = true, transactionId = null))
        assertFalse(darkRouteReplacementShouldAutoReopen(frozenSnapshotPresent = true, active = false, transactionId = "tx-1"))
        assertFalse(darkRouteReplacementShouldAutoReopen(frozenSnapshotPresent = false, active = false, transactionId = null))
        assertTrue(darkRouteReplacementSheetVisible(entryVisible = true, loading = false, unresolved = false))
        assertTrue(darkRouteReplacementSheetVisible(entryVisible = false, loading = true, unresolved = false))
        assertTrue(darkRouteReplacementSheetVisible(entryVisible = false, loading = false, unresolved = true))
        assertFalse(darkRouteReplacementSheetVisible(entryVisible = false, loading = false, unresolved = false))
    }

    @Test
    fun shellCodecUnescapeRejectsMalformedEscapesAndUtf8WhileListCodecIsUnambiguous() {
        assertNull(shellCodecUnescape("%ZZ"))
        assertNull(shellCodecUnescape("%"))
        assertNull(shellCodecUnescape("%2"))
        assertNull(shellCodecUnescape("%E2%82"))
        assertNull(shellCodecUnescape("%C0%AF"))
        assertNull(shellCodecUnescape("%ED%A0%80"))
        assertNull(shellCodecUnescape("%FF"))
        assertNull(shellCodecUnescape("%F4%90%80%80"))
        assertNull(shellCodecUnescape("ok%FF"))
        assertNull(shellCodecSplit("bad%ZZfield"))
        assertNull(shellCodecSplitList("1|%FF"))

        assertEquals("%", shellCodecUnescape("%25"))
        assertEquals("\u001F", shellCodecUnescape("%1F"))
        assertEquals("中", shellCodecUnescape("%E4%B8%AD"))
        assertEquals("值%", shellCodecUnescape("值%25"))

        val empty = shellCodecJoinList(emptyList())
        val oneEmpty = shellCodecJoinList(listOf(""))
        assertTrue(empty != oneEmpty)
        assertEquals(emptyList<String>(), shellCodecSplitList(empty))
        assertEquals(listOf(""), shellCodecSplitList(oneEmpty))
        val values = listOf("", "a|b", "%1F", "\u001F", "\u001E", "中文")
        assertEquals(values, shellCodecSplitList(shellCodecJoinList(values)))
        assertNull(shellCodecSplitList("bad"))
        assertNull(shellCodecSplitList("2|only-one"))
    }

    @Test
    fun pendingOperationsHostSharesAcrossRecreatedStoresIsolatesLedgersAndClearsAllSurfaces() {
        val host = DarkPendingOperationsHost()
        val ledgerA = LedgerId("ledger-a")
        val ledgerB = LedgerId("ledger-b")
        val entryA =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerA.value,
                requestId = "req-a",
                attemptedFingerprint = "sha256:a",
            )
        val entryB =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerB.value,
                requestId = "req-b",
                attemptedFingerprint = "sha256:b",
            )
        val entryStoreA = DarkSaveableEntryFrozenSnapshotStore(host = host)
        entryStoreA.write(ledgerA, entryA)
        assertEquals(entryA, host.entrySnapshot(ledgerA))
        assertNull(host.entrySnapshot(ledgerB))
        assertNull(entryStoreA.read(null))
        assertNull(entryStoreA.read(ledgerB))
        // A mismatched ledgerId write is rejected instead of ignoring the supplied ledger.
        entryStoreA.write(ledgerB, entryA)
        assertNull(host.entrySnapshot(ledgerB))

        val entryStoreB = DarkSaveableEntryFrozenSnapshotStore(host = host)
        entryStoreB.write(ledgerB, entryB)
        assertEquals(entryA, entryStoreB.read(ledgerA))
        assertEquals(entryB, entryStoreB.read(ledgerB))
        entryStoreB.write(ledgerA, null)
        assertNull(host.entrySnapshot(ledgerA))
        assertEquals(entryB, host.entrySnapshot(ledgerB))

        val routeA = routeSnapshot()
        val routeB =
            routeA.copy(
                request =
                    routeA.request.copy(
                        identity = ImportRequestIdentity(LedgerId("ledger-route-b"), ImportRequestId("route-request-b")),
                    ),
            )
        val routeStoreA = DarkRouteReplacementFrozenOperationStore(host = host, ledgerIdProvider = { LedgerId("ledger-route") })
        routeStoreA.snapshot = routeA
        val routeStoreB = DarkRouteReplacementFrozenOperationStore(host = host, ledgerIdProvider = { LedgerId("ledger-route-b") })
        routeStoreB.snapshot = routeB
        assertEquals(routeA, routeStoreA.snapshot)
        assertEquals(routeB, routeStoreB.snapshot)
        assertEquals(routeA, host.routeOperation(LedgerId("ledger-route")))
        assertEquals(routeB, host.routeOperation(LedgerId("ledger-route-b")))

        val undo = undoSnapshot()
        val undoStoreA = DarkImportSessionUndoOperationStore(initialSnapshot = undo, host = host)
        val undoStoreB = DarkImportSessionUndoOperationStore(host = host)
        assertEquals(undo, undoStoreB.snapshot)
        assertEquals(undo, darkImportSessionUndoOperationStoreDecode(darkImportSessionUndoOperationStoreEncode(undoStoreA), host = host).snapshot)

        val confirmIdentity =
            P801ConfirmRequestIdentity(
                requestId = "confirm-req-1",
                linkId = "confirm-link-1",
                reconciliationId = "reconciliation-1",
                confirmedAt = Instant.parse("2026-03-01T10:00:00Z"),
            )
        val identityStore = host.reconciliationConfirmIdentityStore
        identityStore.save(ledgerA, "evidence-1", "posting-1", confirmIdentity)
        val recreatedIdentityStore = host.reconciliationConfirmIdentityStore
        assertEquals(confirmIdentity, recreatedIdentityStore.load(ledgerA, "evidence-1", "posting-1"))
        assertTrue(recreatedIdentityStore.hasUnresolved(ledgerA))
        assertNull(recreatedIdentityStore.load(ledgerB, "evidence-1", "posting-1"))

        assertTrue(host.hasPendingOperations())
        host.clear()
        assertFalse(host.hasPendingOperations())
        assertNull(host.entrySnapshot(ledgerB))
        assertNull(host.routeOperation(LedgerId("ledger-route")))
        assertNull(host.routeOperation(LedgerId("ledger-route-b")))
        assertNull(host.pendingUndoOperation())
        assertNull(host.undoOperation("ledger-undo", "undo-request-1"))
        assertFalse(host.reconciliationConfirmIdentityStore.hasUnresolved(null))
        assertNull(host.reconciliationConfirmIdentityStore.load(ledgerA, "evidence-1", "posting-1"))
    }

    @Test
    fun entryFrozenStoreValidatesLedgerGenerationAndSeparatesCorruptPayloadsFromAbsent() {
        val ledgerA = LedgerId("ledger-entry-a")
        val ledgerB = LedgerId("ledger-entry-b")
        val snapshot =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerA.value,
                requestId = "req-entry",
                attemptedFingerprint = "sha256:entry",
                generationKey = "gen-2",
            )
        val store = DarkSaveableEntryFrozenSnapshotStore(ledgerGenerationKey = "gen-2")
        store.write(ledgerA, snapshot)
        assertEquals(snapshot, store.read(ledgerA))
        assertNull(store.read(null))
        assertNull(store.read(ledgerB))

        val mismatched = DarkSaveableEntryFrozenSnapshotStore(ledgerGenerationKey = "gen-2")
        mismatched.write(ledgerB, snapshot)
        assertNull(mismatched.read(ledgerB))

        val wrongGeneration = DarkSaveableEntryFrozenSnapshotStore(ledgerGenerationKey = "gen-3")
        wrongGeneration.write(ledgerA, snapshot)
        assertNull(wrongGeneration.read(ledgerA))

        val absent = darkEntryFrozenSnapshotStoreDecode("")
        assertNull(absent.snapshot)
        assertNull(absent.restoreFailure)
        val corrupt = darkEntryFrozenSnapshotStoreDecode("%FF-corrupt")
        assertNull(corrupt.snapshot)
        assertIs<DarkPendingRestoreFailure.Corrupted>(corrupt.restoreFailure)
        val routeCorrupt = darkRouteReplacementFrozenOperationStoreDecode("RRS2\u001Fbroken")
        assertNull(routeCorrupt.snapshot)
        assertIs<DarkPendingRestoreFailure.Corrupted>(routeCorrupt.restoreFailure)
        val undoCorrupt = darkImportSessionUndoOperationStoreDecode("UOS2\u001Fbroken")
        assertNull(undoCorrupt.snapshot)
        assertIs<DarkPendingRestoreFailure.Corrupted>(undoCorrupt.restoreFailure)
    }
}
