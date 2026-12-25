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
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.P801ConfirmRequestIdentity
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_IMPORT_SESSION_UNDO_UNRECOVERABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_UNKNOWN_SAFETY_WARNING
import com.unifiedledger.ui.shell.DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_IMPORT_SESSION_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_SETTINGS_CARD_ORDER
import com.unifiedledger.ui.shell.DARK_MINE_TAG_MERCHANT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE
import com.unifiedledger.ui.shell.DarkDetailLeg
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryFrozenSnapshot
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkImportActivityState
import com.unifiedledger.ui.shell.DarkImportSessionController
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationStore
import com.unifiedledger.ui.shell.DarkImportSessionUndoPhase
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkPendingOperationsHost
import com.unifiedledger.ui.shell.DarkPendingRestoreFailure
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationSnapshot
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationStore
import com.unifiedledger.ui.shell.DarkSaveableEntryFrozenSnapshotStore
import com.unifiedledger.ui.shell.DarkShellAndroidBackAction
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.DarkShellOverlay
import com.unifiedledger.ui.shell.DarkShellRemaining6State
import com.unifiedledger.ui.shell.DarkShellRestoreBlockKind
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantItem
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.DarkTransactionDetailData
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkDecodeImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.darkDecodeImportSessionUndoRestoreHandle
import com.unifiedledger.ui.shell.darkDetailActionsEnabled
import com.unifiedledger.ui.shell.darkDetailAnnotationActionVisible
import com.unifiedledger.ui.shell.darkDetailRefundActionVisible
import com.unifiedledger.ui.shell.darkDetailRouteReplacementActionVisible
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
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationAmountLines
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationDisclosure
import com.unifiedledger.ui.shell.darkSearchTagGroupTotalDisplays
import com.unifiedledger.ui.shell.darkShellAndroidBackAction
import com.unifiedledger.ui.shell.darkShellBusyStateFromActivity
import com.unifiedledger.ui.shell.darkShellOverlayDismissBlocked
import com.unifiedledger.ui.shell.darkShellOverlayRenderOrder
import com.unifiedledger.ui.shell.darkShellResetRemaining6Busy
import com.unifiedledger.ui.shell.darkShellRestoreBlockKind
import com.unifiedledger.ui.shell.darkShellRestoreCommitTransition
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.darkShellTopOverlay
import com.unifiedledger.ui.shell.darkSyncRouteReplacementBusy
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.shellCodecJoinList
import com.unifiedledger.ui.shell.shellCodecSplit
import com.unifiedledger.ui.shell.shellCodecSplitList
import com.unifiedledger.ui.shell.shellCodecUnescape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkShellRemaining6WiringTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val tagA = TagId("tag-a")
    private val tagB = TagId("tag-b")
    private val merchantId = MerchantId("merchant-1")
    private val month = YearMonth(2026, 3)

    private fun catalog(): DarkTagMerchantCatalog =
        DarkTagMerchantCatalog(
            tags =
                listOf(
                    DarkTagMerchantItem(CatalogItemKind.TAG, tagA.value, "餐饮", active = true, tombstoned = false, revision = 1L),
                    DarkTagMerchantItem(CatalogItemKind.TAG, tagB.value, "交通", active = true, tombstoned = false, revision = 1L),
                ),
            merchants =
                listOf(
                    DarkTagMerchantItem(CatalogItemKind.MERCHANT, merchantId.value, "商家甲", active = true, tombstoned = false, revision = 1L),
                ),
            counterparties = emptyList(),
            catalogItemVersion = 1L,
        )

    private fun entry(
        id: String,
        statisticsAt: String,
        tagIds: List<TagId> = listOf(tagA),
        merchant: MerchantId? = null,
    ): DarkTagMerchantFilterEntry {
        val instant = Instant.parse(statisticsAt)
        return DarkTagMerchantFilterEntry(
            row =
                LedgerEntryRow(
                    transactionId = TransactionId(id),
                    currentVersionId = TransactionVersionId("version-$id"),
                    kind = TransactionKind.EXPENSE,
                    occurredAt = instant,
                    statisticsAt = instant,
                    note = null,
                    postings =
                        listOf(
                            Posting(PostingId("p-$id-e"), AccountId("expense"), Money.ofMinor(1_200L, cny)),
                            Posting(PostingId("p-$id-a"), AccountId("asset"), Money.ofMinor(-1_200L, cny)),
                        ),
                ),
            tagIds = tagIds,
            merchantId = merchant,
        )
    }

    private fun detail(
        kind: TransactionKind = TransactionKind.EXPENSE,
        isVoided: Boolean = false,
    ): DarkTransactionDetailData =
        DarkTransactionDetailData(
            transactionId = TransactionId("tx-1"),
            kind = kind,
            kindLabel = "支出",
            legs = listOf(DarkDetailLeg(accountName = "现金", categoryName = "餐饮", amount = Money.ofMinor(1_200L, cny))),
            occurredAtText = "2026-03-01 10:00",
            statisticsAtText = "2026-03-01 10:00",
            creationEntryLabel = "手工录入",
            note = null,
            canVoid = true,
            isVoided = isVoided,
        )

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

    // ---------------------------------------------------------------- shell wiring

    @Test
    fun newOverlaysJoinBackPriorityAndRenderOrder() {
        assertEquals(
            DarkShellOverlay.ROUTE_REPLACEMENT,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
                showAnnotationEdit = true,
                showRouteReplacement = true,
                showLendingPositions = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.ANNOTATION_EDIT,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = true,
                hasSelectedAccount = true,
                showSearch = true,
                showRecycleBin = true,
                showAnnotationEdit = true,
                showRouteReplacement = false,
                showLendingPositions = true,
            ),
        )
        assertEquals(
            DarkShellOverlay.LENDING_POSITIONS,
            darkShellTopOverlay(
                showEntrySheet = false,
                hasSelectedDetail = false,
                hasSelectedAccount = false,
                showSearch = true,
                showRecycleBin = true,
                showLendingPositions = true,
            ),
        )
        assertEquals(DarkShellOverlay.entries.reversed(), darkShellOverlayRenderOrder)
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.LENDING_POSITIONS) < darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.DETAIL))
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ANNOTATION_EDIT) > darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.DETAIL))
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ROUTE_REPLACEMENT) > darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ANNOTATION_EDIT))
        assertTrue(darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ENTRY_SHEET) > darkShellOverlayRenderOrder.indexOf(DarkShellOverlay.ROUTE_REPLACEMENT))
    }

    @Test
    fun newOverlaysBlockBackWhileMutatingOrUnresolved() {
        assertTrue(darkShellOverlayDismissBlocked(DarkShellOverlay.ANNOTATION_EDIT, detailSubmitting = false, recycleSubmitting = false, annotationSubmitting = true))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.ANNOTATION_EDIT, detailSubmitting = false, recycleSubmitting = false))
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ROUTE_REPLACEMENT,
                detailSubmitting = false,
                recycleSubmitting = false,
                routeReplacementBusy = true,
            ),
        )
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ROUTE_REPLACEMENT,
                detailSubmitting = false,
                recycleSubmitting = false,
                routeReplacementUnresolved = true,
            ),
        )
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.ROUTE_REPLACEMENT, detailSubmitting = false, recycleSubmitting = false))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.LENDING_POSITIONS, detailSubmitting = true, recycleSubmitting = true))
    }

    @Test
    fun newBusyFlagsDeferExternalNavigationAndResetOnRestoreOrLedgerSwitch() {
        val request = com.unifiedledger.ui.ExternalNavigationRequest.OpenCurrentMonth
        val busyStates =
            listOf(
                DarkShellBusyState(quickEntryUnknownCommit = true),
                DarkShellBusyState(annotationEditingBusy = true),
                DarkShellBusyState(routeReplacementBusy = true),
                DarkShellBusyState(routeReplacementUnresolved = true),
                DarkShellBusyState(importSessionBusy = true),
                DarkShellBusyState(importSessionUnknownPending = true),
                DarkShellBusyState(tagMerchantBusy = true),
            )
        busyStates.forEach { busy ->
            assertTrue(busy.isBusy)
            assertTrue(busy.anyBusy)
            assertTrue(busy.blocksExternalNavigation)
            assertTrue(busy.blocksRestore)
            assertTrue(darkShellShouldDeferExternalNavigation(request, busy))
            assertFalse(darkShellShouldDrainDeferredNavigation(busy, request))
            val reset = darkShellResetRemaining6Busy(busy)
            assertFalse(reset.isBusy)
        }
        val fromActivity =
            darkShellBusyStateFromActivity(
                current = DarkShellBusyState(),
                activity =
                    DarkImportActivityState(
                        importSessionBusy = true,
                        importSessionUnknownPending = true,
                        tagMerchantBusy = true,
                    ),
            )
        assertTrue(fromActivity.importSessionBusy)
        assertTrue(fromActivity.importSessionUnknownPending)
        assertTrue(fromActivity.tagMerchantBusy)
        assertTrue(fromActivity.isBusy)

        val restored =
            darkShellRestoreCommitTransition(
                dataVersion = 2,
                ledgerGenerationKey = 5,
                shellBusyState =
                    DarkShellBusyState(
                        quickEntryUnknownCommit = true,
                        annotationEditingBusy = true,
                        routeReplacementBusy = true,
                        routeReplacementUnresolved = true,
                        importSessionBusy = true,
                        importSessionUnknownPending = true,
                        tagMerchantBusy = true,
                    ),
            )
        assertEquals(3, restored.dataVersion)
        assertEquals(6, restored.ledgerGenerationKey)
        assertFalse(restored.shellBusyState.quickEntryUnknownCommit)
        assertFalse(restored.shellBusyState.annotationEditingBusy)
        assertFalse(restored.shellBusyState.routeReplacementBusy)
        assertFalse(restored.shellBusyState.routeReplacementUnresolved)
        assertFalse(restored.shellBusyState.importSessionBusy)
        assertFalse(restored.shellBusyState.importSessionUnknownPending)
        assertFalse(restored.shellBusyState.tagMerchantBusy)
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

    @Test
    fun annotationAndTagMerchantBusyBlockDismissalExternalNavigationAndRestore() {
        val request = com.unifiedledger.ui.ExternalNavigationRequest.OpenCurrentMonth
        val annotationBusy = DarkShellBusyState(annotationEditingBusy = true)
        assertTrue(annotationBusy.blocksExternalNavigation)
        assertTrue(annotationBusy.blocksRestore)
        assertTrue(darkShellShouldDeferExternalNavigation(request, annotationBusy))
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ANNOTATION_EDIT,
                detailSubmitting = false,
                recycleSubmitting = false,
                annotationSubmitting = annotationBusy.annotationEditingBusy,
            ),
        )
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ENTRY_SHEET,
                detailSubmitting = false,
                recycleSubmitting = false,
                quickEntryBusy = true,
            ),
        )
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ENTRY_SHEET,
                detailSubmitting = false,
                recycleSubmitting = false,
                quickEntryUnknownCommit = true,
            ),
        )
        val tagMerchantBusy = DarkShellBusyState(tagMerchantBusy = true)
        assertTrue(tagMerchantBusy.isBusy)
        assertTrue(tagMerchantBusy.blocksExternalNavigation)
        assertTrue(tagMerchantBusy.blocksRestore)
        assertTrue(darkShellShouldDeferExternalNavigation(request, tagMerchantBusy))
        assertFalse(darkShellShouldDrainDeferredNavigation(tagMerchantBusy, request))
        val reset = darkShellResetRemaining6Busy(DarkShellBusyState(annotationEditingBusy = true, tagMerchantBusy = true))
        assertFalse(reset.annotationEditingBusy)
        assertFalse(reset.tagMerchantBusy)
        assertFalse(reset.isBusy)

        val controller = DarkMineController(gateway = null)
        controller.openTagMerchantManager()
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(null),
            backupRestoreController = null,
            onBack = {},
            tagMerchantBusy = true,
        )
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.updateTagMerchantBusy(true)
        assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.canLeaveMine)
        controller.updateTagMerchantBusy(false)
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(null),
            backupRestoreController = null,
            onBack = {},
            tagMerchantBusy = false,
        )
        assertEquals(DarkMineStep.ENTRY, controller.step)
    }

    @Test
    fun nestedAndroidBackHandlersTakePriorityOverAccountFlowAndInsightsTabBack() {
        val reconciliationBackHandler = { true }
        val budgetBackHandler = { true }

        val accountNested =
            assertIs<DarkShellAndroidBackAction.InvokeAccountNested>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.ACCOUNT,
                    showMine = false,
                    selectedTab = DarkShellTab.ASSETS,
                    accountNestedBackHandler = reconciliationBackHandler,
                    insightsNestedBackHandler = null,
                ),
            )
        assertSame(reconciliationBackHandler, accountNested.handler)

        val accountWithoutNested =
            assertIs<DarkShellAndroidBackAction.DismissOverlay>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.ACCOUNT,
                    showMine = false,
                    selectedTab = DarkShellTab.ASSETS,
                    accountNestedBackHandler = null,
                    insightsNestedBackHandler = null,
                ),
            )
        assertEquals(DarkShellOverlay.ACCOUNT, accountWithoutNested.overlay)

        // A higher-priority modal overlay still beats either nested handler.
        assertEquals(
            DarkShellOverlay.DETAIL,
            assertIs<DarkShellAndroidBackAction.DismissOverlay>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.DETAIL,
                    showMine = false,
                    selectedTab = DarkShellTab.INSIGHTS,
                    accountNestedBackHandler = reconciliationBackHandler,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            ).overlay,
        )

        // Mine handles its own Back; the shell does not steal it for the Insights budget handler.
        assertEquals(
            DarkShellAndroidBackAction.Unhandled,
            darkShellAndroidBackAction(
                topOverlay = null,
                showMine = true,
                selectedTab = DarkShellTab.INSIGHTS,
                accountNestedBackHandler = null,
                insightsNestedBackHandler = budgetBackHandler,
            ),
        )

        val insightsNested =
            assertIs<DarkShellAndroidBackAction.InvokeInsightsNested>(
                darkShellAndroidBackAction(
                    topOverlay = null,
                    showMine = false,
                    selectedTab = DarkShellTab.INSIGHTS,
                    accountNestedBackHandler = null,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            )
        assertSame(budgetBackHandler, insightsNested.handler)
        assertEquals(
            DarkShellAndroidBackAction.Unhandled,
            darkShellAndroidBackAction(
                topOverlay = null,
                showMine = false,
                selectedTab = DarkShellTab.LEDGER,
                accountNestedBackHandler = null,
                insightsNestedBackHandler = budgetBackHandler,
            ),
        )
    }

    @Test
    fun quickEntryPrefillAndTransientOverlaysResetCleanly() {
        val state = DarkShellRemaining6State()
        state.annotationEditTransactionId = "tx-edit"
        state.routeReplacementTransactionId = "tx-route"
        state.showLendingPositions = true
        state.prepareQuickEntry(originalTransactionId = "tx-original", counterpartyId = "cp-1")
        assertNull(state.annotationEditTransactionId)
        assertNull(state.routeReplacementTransactionId)
        assertFalse(state.showLendingPositions)
        assertEquals("tx-original", state.quickEntryPrefillOriginalTransactionId)
        assertEquals("cp-1", state.quickEntryPrefillCounterpartyId)
        state.clearQuickEntryPrefill()
        assertNull(state.quickEntryPrefillOriginalTransactionId)
        assertNull(state.quickEntryPrefillCounterpartyId)

        // A ledger-generation change recreates the holder, clearing every transient overlay/prefill.
        val fresh = DarkShellRemaining6State()
        assertNull(fresh.annotationEditTransactionId)
        assertNull(fresh.routeReplacementTransactionId)
        assertFalse(fresh.showLendingPositions)
        assertNull(fresh.quickEntryPrefillOriginalTransactionId)
        assertNull(fresh.quickEntryPrefillCounterpartyId)
    }

    @Test
    fun detailActionVisibilityKeepsRefundAnnotationAndRouteMutuallyGated() {
        val ordinaryExpense = detail()
        assertTrue(darkDetailRefundActionVisible(ordinaryExpense, entryRefundAvailable = true))
        assertFalse(darkDetailRefundActionVisible(ordinaryExpense, entryRefundAvailable = false))
        assertFalse(darkDetailRefundActionVisible(detail(kind = TransactionKind.INCOME), entryRefundAvailable = true))
        assertTrue(darkDetailAnnotationActionVisible(ordinaryExpense, annotationAvailable = true))
        assertFalse(darkDetailAnnotationActionVisible(ordinaryExpense, annotationAvailable = false))
        assertTrue(darkDetailRouteReplacementActionVisible(ordinaryExpense, routeReplacementPreviewAvailable = true))
        assertFalse(darkDetailRouteReplacementActionVisible(ordinaryExpense, routeReplacementPreviewAvailable = false))

        val voided = detail(isVoided = true)
        assertFalse(darkDetailRefundActionVisible(voided, entryRefundAvailable = true))
        assertFalse(darkDetailAnnotationActionVisible(voided, annotationAvailable = true))
        assertFalse(darkDetailRouteReplacementActionVisible(voided, routeReplacementPreviewAvailable = true))

        assertTrue(darkDetailActionsEnabled(anySubmitting = false, voidUnresolved = false, editUnresolved = false))
        assertFalse(darkDetailActionsEnabled(anySubmitting = true, voidUnresolved = false, editUnresolved = false))
        assertFalse(darkDetailActionsEnabled(anySubmitting = false, voidUnresolved = true, editUnresolved = false))
        assertFalse(darkDetailActionsEnabled(anySubmitting = false, voidUnresolved = false, editUnresolved = true))
    }

    // ---------------------------------------------------------------- Mine card order + restore guard

    @Test
    fun mineSettingsCardsPlaceTagMerchantEntryRightBelowCategoryManagement() {
        assertEquals(
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY) + 1,
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_TAG_MERCHANT_CARD_KEY),
        )
        assertNotNull(DARK_MINE_IMPORT_SESSION_CARD_KEY)
        assertTrue(DarkMineStep.TAG_MERCHANT_MANAGER in DarkMineStep.entries)
        assertTrue(DarkMineStep.IMPORT_SESSION_MANAGEMENT in DarkMineStep.entries)
    }

    @Test
    fun sessionUndoBusyOrUnknownBlocksBackupRestoreAndStepNavigation() {
        val controller = DarkMineController(gateway = null)
        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(null),
            backupRestoreController = null,
            onBack = {},
        )
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.closeTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.updateSessionUndoGuard(busy = false, unknown = true)
        assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.openBackupRestore())
        assertEquals(DarkMineStep.ENTRY, controller.step)
        assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.importMessage)

        controller.updateSessionUndoGuard(busy = true, unknown = false)
        assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.openBackupRestore())
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.updateSessionUndoGuard(busy = false, unknown = false)
        assertNull(controller.restoreEntryBlockMessage())
    }

    // ---------------------------------------------------------------- search tag/merchant mode

    @Test
    fun tagMerchantFilterModeQueriesGatewayAccumulatesPagesAndKeepsTagGroupsNonAdditive() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, month)
            assertTrue(controller.loadCatalog(scope))
            assertEquals(1, gateway.catalogLoads)
            assertEquals(listOf("餐饮", "交通"), controller.catalog!!.tags.map { it.name })

            val firstEntry = entry("tx-1", "2026-03-10T02:00:00Z", listOf(tagA, tagB), merchantId)
            val secondEntry = entry("tx-2", "2026-03-10T01:00:00Z", listOf(tagA))
            val calls = mutableListOf<Pair<TagMerchantFilterCondition, TagMerchantFilterCursor?>>()
            val nextCursor = TagMerchantFilterCursor(100L, "tx-2")
            gateway.filterResponder = { condition, _, cursor ->
                calls += condition to cursor
                if (cursor == null) {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(secondEntry, firstEntry),
                            hasMore = true,
                            nextCursor = nextCursor,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 2_000L), tagB to mapOf(cny to 1_200L)),
                        ),
                    )
                } else {
                    val thirdEntry = entry("tx-3", "2026-03-09T00:00:00Z", listOf(tagA), merchantId)
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(thirdEntry),
                            hasMore = false,
                            nextCursor = null,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 1_200L)),
                        ),
                    )
                }
            }

            controller.toggleTag(tagA)
            controller.toggleTag(tagB)
            controller.selectMerchant(merchantId)
            assertTrue(controller.filterActive)
            assertTrue(controller.submit(scope))

            assertEquals(setOf(tagA, tagB), calls.first().first.tagIds)
            assertEquals(merchantId, calls.first().first.merchantId)
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })
            assertEquals(nextCursor, controller.nextCursor)
            assertEquals(2_000L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(1_200L, controller.tagGroupTotals.getValue(tagB).getValue(cny))
            val displays = darkSearchTagGroupTotalDisplays(controller.tagGroupTotals, controller.catalog)
            assertEquals(listOf("交通", "餐饮"), displays.map { it.tagName })
            assertTrue(displays.all { it.amountLines.isNotEmpty() })
            assertTrue(DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE.contains("不可相加"))
            assertFalse(DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE.isBlank())

            assertTrue(controller.loadMore(scope))
            assertEquals(nextCursor, calls.last().second)
            assertEquals(listOf("tx-1", "tx-2", "tx-3"), controller.entries.map { it.row.transactionId.value })
            assertEquals(3_200L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(1_200L, controller.tagGroupTotals.getValue(tagB).getValue(cny))
            assertTrue(controller.tagGroupTotals.getValue(tagA).getValue(cny)!! != 1_200L + 1_200L)
        }

    @Test
    fun searchTagMerchantFilterFailsClosedInsteadOfRenderingEmptyOrZero() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            gateway.filterResponder = { _, _, _ ->
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION,
                    "消费统计尚未就绪，暂时无法读取",
                )
            }
            val controller = DarkTagMerchantSearchController(gateway, month)
            controller.toggleTag(tagA)
            assertTrue(controller.submit(scope))
            assertTrue(controller.entries.isEmpty())
            assertEquals("消费统计尚未就绪，暂时无法读取", controller.failure)
            assertNull(controller.nextCursor)
        }

    @Test
    fun merchantMonthlyAccumulationShowsMandatoryDisclosureAndFailsClosedOnError() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val asked = mutableListOf<Pair<MerchantId, YearMonth>>()
            gateway.accumulationResponder = { merchant, targetMonth ->
                asked += merchant to targetMonth
                DarkMerchantMonthlyAccumulationResult.Loaded(
                    DarkMerchantMonthlyAccumulation(
                        merchantId = merchant,
                        month = targetMonth,
                        netExpenseByCurrency = mapOf(cny to 1_234L),
                        transactionCount = 3,
                    ),
                )
            }
            val controller = DarkTagMerchantSearchController(gateway, month)
            controller.selectMerchant(merchantId)
            assertTrue(controller.loadAccumulation(scope))
            assertEquals(listOf(merchantId to month), asked)
            val loaded = assertNotNull(controller.accumulation)
            assertEquals("不含特殊消费", loaded.disclosure)
            assertEquals("不含特殊消费", darkSearchMerchantAccumulationDisclosure(loaded))
            assertEquals(listOf("12.34 CNY"), darkSearchMerchantAccumulationAmountLines(loaded))
            assertNull(controller.accumulationFailure)

            gateway.accumulationResponder = { _, _ ->
                DarkMerchantMonthlyAccumulationResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION,
                    "消费统计尚未就绪，暂时无法读取",
                )
            }
            controller.selectMonth(YearMonth(2026, 4))
            assertTrue(controller.loadAccumulation(scope))
            assertNull(controller.accumulation)
            assertEquals("消费统计尚未就绪，暂时无法读取", controller.accumulationFailure)
            assertTrue(controller.accumulation == null)
            assertTrue(controller.accumulationFailure != DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT)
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

    @Test
    fun shellBusyStateCoversBudgetAndReconciliationForEveryGuardAndRestoreClassification() {
        val request = com.unifiedledger.ui.ExternalNavigationRequest.OpenCurrentMonth
        val busyStates =
            listOf(
                DarkShellBusyState(budgetSubmitting = true),
                DarkShellBusyState(reconciliationBusy = true),
                DarkShellBusyState(reconciliationUnresolved = true),
            )
        busyStates.forEach { busy ->
            assertTrue(busy.isBusy)
            assertTrue(busy.blocksRestore)
            assertTrue(busy.blocksDock)
            assertTrue(busy.blocksMineEntry)
            assertTrue(busy.blocksAndroidBack)
            assertTrue(busy.blocksExternalNavigation)
            assertTrue(darkShellShouldDeferExternalNavigation(request, busy))
            assertFalse(darkShellShouldDrainDeferredNavigation(busy, request))
            val reset = darkShellResetRemaining6Busy(busy)
            assertFalse(reset.budgetSubmitting)
            assertFalse(reset.reconciliationBusy)
            assertFalse(reset.reconciliationUnresolved)
            assertFalse(reset.isBusy)
        }
        assertEquals(DarkShellRestoreBlockKind.BUSY, darkShellRestoreBlockKind(DarkShellBusyState(budgetSubmitting = true)))
        assertEquals(DarkShellRestoreBlockKind.BUSY, darkShellRestoreBlockKind(DarkShellBusyState(reconciliationBusy = true)))
        assertEquals(DarkShellRestoreBlockKind.UNKNOWN, darkShellRestoreBlockKind(DarkShellBusyState(reconciliationUnresolved = true)))
        assertEquals(DarkShellRestoreBlockKind.UNKNOWN, darkShellRestoreBlockKind(DarkShellBusyState(quickEntryUnknownCommit = true)))
        assertEquals(DarkShellRestoreBlockKind.DRAFT, darkShellRestoreBlockKind(DarkShellBusyState(quickEntryHasUnsavedInput = true)))
        assertNull(darkShellRestoreBlockKind(DarkShellBusyState()))

        assertTrue(darkShellOverlayDismissBlocked(DarkShellOverlay.ACCOUNT, detailSubmitting = false, recycleSubmitting = false, accountBusy = true))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.ACCOUNT, detailSubmitting = false, recycleSubmitting = false, accountBusy = false))

        // Mine's unified restore guard follows the same authoritative classification.
        val controller = DarkMineController(gateway = null)
        controller.updateShellRestoreGuard(darkShellRestoreBlockKind(DarkShellBusyState(budgetSubmitting = true)))
        assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.openBackupRestore())
        controller.updateShellRestoreGuard(darkShellRestoreBlockKind(DarkShellBusyState(reconciliationUnresolved = true)))
        assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        controller.updateShellRestoreGuard(null)
        assertNull(controller.restoreEntryBlockMessage())
        assertTrue(controller.openBackupRestore())
    }
}
