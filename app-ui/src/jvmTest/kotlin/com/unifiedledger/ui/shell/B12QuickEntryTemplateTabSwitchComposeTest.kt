package com.unifiedledger.ui.shell

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.unit.Density
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryKind
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class B12QuickEntryTemplateTabSwitchComposeTest {
    private val ledgerId = LedgerId("ledger-b12")
    private val cny = CurrencyUnit("CNY", 2)
    private val stamp = Instant.parse("2026-03-07T02:00:00Z")
    private val january = YearMonth(2026, 1)
    private val accountCash = AccountId("a1")
    private val expenseCategory = CategoryId("c1")

    @Test
    fun tabSwitchDuringOneTapDispatchStillRefreshesAndReportsCommit() {
        val options =
            DarkEntryOptions(
                currency = cny,
                accounts = listOf(DarkEntryAccountOption(accountCash, "现金")),
                expenseCategories = listOf(DarkEntryCategoryOption(expenseCategory, "餐饮")),
                incomeCategories = emptyList(),
                todayText = "2026-03-07",
                ledgerId = ledgerId,
            )
        val template =
            QuickEntryTemplate(
                ledgerId = ledgerId,
                templateId = "tpl-breakfast",
                name = "早餐",
                entryKind = QuickEntryKind.EXPENSE,
                accountId = accountCash,
                toAccountId = null,
                categoryId = expenseCategory,
                amountMinor = 3_580L,
                currencyCode = "CNY",
                note = "豆浆",
                executionMode = QuickEntryExecutionMode.ONE_TAP,
                oneTapAuthorized = true,
                enabled = true,
                sortOrder = 0L,
                revision = 1L,
                createdAt = stamp,
                updatedAt = stamp,
            )
        val entryGateway = GatedOneTapGateway(options, template)
        val readGateway = EmptyLedgerReadGateway(january)
        val controller = DarkQuickEntryTemplatesController(entryGateway)
        runBlocking { controller.refresh() }
        val showLedger = mutableStateOf(true)
        val committedCallbacks = mutableStateOf(0)
        val shellScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val scene =
            ImageComposeScene(
                width = 380,
                height = 1800,
                density = Density(1f),
                coroutineContext = Dispatchers.Unconfined,
            ) {
                DarkLedgerTheme(darkTheme = true) {
                    if (showLedger.value) {
                        DarkLedgerTabScreen(
                            readGateway = readGateway,
                            entryGateway = entryGateway,
                            dataVersion = 1,
                            onOpenTransaction = {},
                            requestedMonth = january,
                            quickEntryActionScope = shellScope,
                            quickEntryTemplateController = controller,
                            onQuickEntryTemplateCommitted = { committedCallbacks.value += 1 },
                        )
                    } else {
                        Text("日历")
                    }
                }
            }
        try {
            settle(scene)
            scene.clickNode { node -> node.containsLabel("早餐") }
            assertEquals(1, entryGateway.executeCalls, "tapping the one-tap template must start one dispatch")
            assertTrue(entryGateway.started.isCompleted)

            showLedger.value = false
            settle(scene)
            entryGateway.release.complete(Unit)

            assertEquals(1, committedCallbacks.value, "the shell callback must run even after the ledger tab left composition")
            assertEquals("已记下", controller.feedbackMessage, "commit feedback must be preserved across the tab switch")
            assertNull(controller.oneTapInFlightTemplateId)
            assertEquals(1, entryGateway.executeCalls, "the in-flight dispatch must not be retried")
        } finally {
            shellScope.cancel()
            scene.close()
        }
    }

    private class GatedOneTapGateway(
        private val options: DarkEntryOptions,
        private val template: QuickEntryTemplate,
    ) : DarkEntryGateway {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var executeCalls = 0

        override val quickEntryTemplatesAvailable: Boolean = true

        override suspend fun loadOptions(): DarkEntryOptionsResult = DarkEntryOptionsResult.Loaded(options)

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
            error("one-tap dispatch must not submit through the plain entry path")
        }

        override suspend fun loadQuickEntryTemplates(): DarkQuickEntryTemplatesResult = DarkQuickEntryTemplatesResult.Loaded(listOf(template))

        override suspend fun loadUnresolvedQuickEntryOneTapIntents(): DarkQuickEntryOneTapIntentsResult = DarkQuickEntryOneTapIntentsResult.Loaded(emptyList())

        override suspend fun executeQuickEntryOneTap(
            templateId: String,
            expectedTemplateRevision: Long,
        ): DarkQuickEntryOneTapOutcome {
            executeCalls += 1
            started.complete(Unit)
            release.await()
            return DarkQuickEntryOneTapOutcome.Committed(templateId, TransactionId("tx-tab-switch"))
        }
    }

    private class EmptyLedgerReadGateway(
        private val month: YearMonth,
    ) : DarkLedgerReadGateway {
        override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = DarkLedgerMonthResult.Loaded(emptyMonthData(month ?: this.month))

        override suspend fun loadNextLedgerPage(
            month: YearMonth,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Loaded(emptyList(), null)

        override suspend fun loadLedgerDay(
            date: LocalDate,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Loaded(emptyList(), null)

        override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult = DarkTransactionDetailResult.Unavailable("unused")

        override suspend fun voidTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun recheckVoid(
            requestId: RequestId,
            snapshot: TransactionVoidRequestSnapshot,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun loadAssets(): DarkAssetsResult = DarkAssetsResult.Unavailable("unused")
    }
}

private fun emptyMonthData(month: YearMonth): DarkLedgerMonthData =
    DarkLedgerMonthData(
        month = month,
        currentMonth = month,
        selectableMonths = listOf(month),
        summaries = emptyList(),
        budgetProgress = DarkBudgetReadState.Unset,
        dayGroups = emptyList(),
        total = 0,
        nextCursor = null,
        daySummaries = emptyList(),
        daySummariesKnown = true,
        today = month.firstDay,
    )
