package com.unifiedledger.ui

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_IMPORT_SESSION_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_SETTINGS_CARD_ORDER
import com.unifiedledger.ui.shell.DARK_MINE_TAG_MERCHANT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE
import com.unifiedledger.ui.shell.DarkDetailLeg
import com.unifiedledger.ui.shell.DarkImportActivityState
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.DarkShellOverlay
import com.unifiedledger.ui.shell.DarkShellRemaining6State
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantItem
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.DarkTransactionDetailData
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkDetailActionsEnabled
import com.unifiedledger.ui.shell.darkDetailAnnotationActionVisible
import com.unifiedledger.ui.shell.darkDetailRefundActionVisible
import com.unifiedledger.ui.shell.darkDetailRouteReplacementActionVisible
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationAmountLines
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationDisclosure
import com.unifiedledger.ui.shell.darkSearchTagGroupTotalDisplays
import com.unifiedledger.ui.shell.darkShellBusyStateFromActivity
import com.unifiedledger.ui.shell.darkShellOverlayDismissBlocked
import com.unifiedledger.ui.shell.darkShellOverlayRenderOrder
import com.unifiedledger.ui.shell.darkShellResetRemaining6Busy
import com.unifiedledger.ui.shell.darkShellRestoreCommitTransition
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.darkShellTopOverlay
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
                DarkShellBusyState(annotationEditingBusy = true),
                DarkShellBusyState(routeReplacementBusy = true),
                DarkShellBusyState(routeReplacementUnresolved = true),
                DarkShellBusyState(importSessionBusy = true),
                DarkShellBusyState(importSessionUnknownPending = true),
            )
        busyStates.forEach { busy ->
            assertTrue(busy.isBusy)
            assertTrue(darkShellShouldDeferExternalNavigation(request, busy))
            assertFalse(darkShellShouldDrainDeferredNavigation(busy, request))
            val reset = darkShellResetRemaining6Busy(busy)
            assertFalse(reset.isBusy)
        }
        val fromActivity =
            darkShellBusyStateFromActivity(
                current = DarkShellBusyState(),
                activity = DarkImportActivityState(importSessionBusy = true, importSessionUnknownPending = true),
            )
        assertTrue(fromActivity.importSessionBusy)
        assertTrue(fromActivity.importSessionUnknownPending)
        assertTrue(fromActivity.isBusy)

        val restored =
            darkShellRestoreCommitTransition(
                dataVersion = 2,
                ledgerGenerationKey = 5,
                shellBusyState =
                    DarkShellBusyState(
                        annotationEditingBusy = true,
                        routeReplacementBusy = true,
                        routeReplacementUnresolved = true,
                        importSessionBusy = true,
                        importSessionUnknownPending = true,
                    ),
            )
        assertEquals(3, restored.dataVersion)
        assertEquals(6, restored.ledgerGenerationKey)
        assertFalse(restored.shellBusyState.annotationEditingBusy)
        assertFalse(restored.shellBusyState.routeReplacementBusy)
        assertFalse(restored.shellBusyState.routeReplacementUnresolved)
        assertFalse(restored.shellBusyState.importSessionBusy)
        assertFalse(restored.shellBusyState.importSessionUnknownPending)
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
}
