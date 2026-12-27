package com.unifiedledger.ui

import com.unifiedledger.application.BUDGET_CONFIGURED_CURRENCY
import com.unifiedledger.application.BudgetAuthority
import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.BudgetMonthConfigReader
import com.unifiedledger.application.BudgetMonthConfigRow
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.BudgetTarget
import com.unifiedledger.application.MonthlyContributionReadFailure
import com.unifiedledger.application.MonthlyContributionReadPort
import com.unifiedledger.application.MonthlyContributionReadResult
import com.unifiedledger.application.QueryBudgetMonth
import com.unifiedledger.application.budgetMonthKey
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DARK_LEDGER_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkLedgerMonthLandingOutcome
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkBudgetEditorStateFrom
import com.unifiedledger.ui.shell.darkEmptyMonthSuggestion
import com.unifiedledger.ui.shell.darkGroupEntryItemsByDay
import com.unifiedledger.ui.shell.darkLedgerMonthLandingIsCurrent
import com.unifiedledger.ui.shell.darkLedgerMonthLandingOutcome
import com.unifiedledger.ui.shell.darkSortEntryItemsForDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkLedgerMonthReaderTest {
    @Test
    fun loadLedgerMonthReadsSummaryGroupsAndSelectableMonths() =
        runBlocking {
            val port =
                DarkLedgerReadFakeReadPort(
                    rows =
                        listOf(
                            darkLedgerReadExpenseRow(
                                id = "t-dec-a",
                                statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                                occurredAt = Instant.parse("2026-12-10T01:00:00Z"),
                                amountMinor = 1_000L,
                                note = "午饭",
                            ),
                            darkLedgerReadExpenseRow(
                                id = "t-dec-b",
                                statisticsAt = Instant.parse("2026-12-12T02:00:00Z"),
                                occurredAt = Instant.parse("2026-12-12T01:00:00Z"),
                                amountMinor = 2_500L,
                                note = "晚饭",
                            ),
                            darkLedgerReadExpenseRow(
                                id = "t-nov-a",
                                statisticsAt = Instant.parse("2026-11-30T02:00:00Z"),
                                amountMinor = 500L,
                                note = "上月",
                            ),
                        ),
                )
            port.manualCreatedIds = setOf("t-dec-a", "t-dec-b", "t-nov-a")
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val loaded = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(YearMonth(2026, 12), loaded.month)
            assertEquals(YearMonth(2026, 12), loaded.currentMonth)
            assertEquals(listOf(YearMonth(2026, 11), YearMonth(2026, 12)), loaded.selectableMonths)
            assertEquals(2, loaded.total)
            assertNull(loaded.nextCursor)
            assertIs<DarkBudgetReadState.Failed>(loaded.budgetProgress)

            val summary = loaded.summaries.single()
            assertEquals(darkLedgerReadCny, summary.currency)
            assertEquals(3_500L, summary.netExpenseMinorUnits)
            assertEquals(0L, summary.ordinaryIncomeMinorUnits)
            assertEquals(-3_500L, summary.balanceMinorUnits)
            assertEquals(2, summary.transactionCount)
            assertEquals("-35.00 CNY", summary.balanceText)

            assertEquals(2, loaded.dayGroups.size)
            assertEquals("12月12日", loaded.dayGroups[0].label)
            assertEquals(
                "晚饭",
                loaded.dayGroups[0]
                    .items
                    .single()
                    .title,
            )
            assertEquals("12月10日", loaded.dayGroups[1].label)
            assertEquals(
                "午饭",
                loaded.dayGroups[1]
                    .items
                    .single()
                    .title,
            )
            val newestItem =
                loaded.dayGroups
                    .first()
                    .items
                    .single()
            assertEquals("2026-12-12 10:00", newestItem.statisticsText)
            assertEquals(-2_500L, newestItem.amountLines.single().minorUnits)
            assertEquals("银行卡 -25.00 CNY", "${newestItem.amountLines.single().accountName} ${newestItem.amountLines.single().text}")

            val november = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 11))).data
            assertEquals(YearMonth(2026, 11), november.month)
            assertEquals(1, november.total)
            assertEquals(500L, november.summaries.single().netExpenseMinorUnits)
        }

    @Test
    fun loadLedgerMonthRecordsLatestActivityMonthAndSuggestsItForEmptyMonths() =
        runBlocking {
            val octoberRow =
                darkLedgerReadExpenseRow(
                    id = "t-oct",
                    statisticsAt = Instant.parse("2026-10-05T02:00:00Z"),
                    amountMinor = 1_000L,
                    note = "十月",
                )
            val port = DarkLedgerReadFakeReadPort(listOf(octoberRow))
            port.manualCreatedIds = setOf("t-oct")
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val december = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertTrue(december.isEmptyMonth)
            assertEquals(
                listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 12)),
                december.selectableMonths,
            )
            assertEquals(YearMonth(2026, 10), december.latestActivityMonth)
            assertEquals(YearMonth(2026, 10), darkEmptyMonthSuggestion(december))

            val october = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 10))).data
            assertEquals(YearMonth(2026, 10), october.latestActivityMonth)
            assertFalse(october.isEmptyMonth)
            assertNull(darkEmptyMonthSuggestion(october))

            port.failUnboundedFlowPage = true
            val failedLatest = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertNull(failedLatest.latestActivityMonth)
            assertNull(darkEmptyMonthSuggestion(failedLatest))

            val emptyGateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(DarkLedgerReadFakeReadPort(emptyList()))))
            val emptyLoaded = assertIs<DarkLedgerMonthResult.Loaded>(emptyGateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertNull(emptyLoaded.latestActivityMonth)
            assertNull(darkEmptyMonthSuggestion(emptyLoaded))
        }

    @Test
    fun loadNextLedgerPageContinuesAfterTheReturnedCursorAndSortsForDisplay() =
        runBlocking {
            val base = Instant.parse("2026-12-01T00:00:00Z")
            val rows =
                (0 until 201).map { index ->
                    val instant = Instant.fromEpochSeconds(base.epochSeconds + index.toLong())
                    darkLedgerReadExpenseRow(
                        id = "t-${index.toString().padStart(3, '0')}",
                        statisticsAt = instant,
                        amountMinor = 100L,
                        note = "note-$index",
                    )
                }
            val port = DarkLedgerReadFakeReadPort(rows)
            port.manualCreatedIds = rows.map { it.transactionId.value }.toSet()
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val first = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(201, first.total)
            assertEquals(200, first.items.size)
            assertEquals(
                "t-200",
                first.items
                    .first()
                    .transactionId.value,
            )
            val cursor = assertNotNull(first.nextCursor)

            val next = assertIs<DarkLedgerPageResult.Loaded>(gateway.loadNextLedgerPage(first.month, cursor))
            assertEquals(1, next.items.size)
            assertEquals(
                "t-000",
                next.items
                    .single()
                    .transactionId.value,
            )
            assertNull(next.nextCursor)

            val merged = darkSortEntryItemsForDisplay(first.items + next.items)
            val grouped = darkGroupEntryItemsByDay(merged)
            assertEquals(201, grouped.sumOf { it.count })
            assertEquals("t-200", merged.first().transactionId.value)
            assertEquals("t-000", merged.last().transactionId.value)
            assertEquals(201, merged.map { it.transactionId }.distinct().size)
        }

    @Test
    fun budgetReadMatrixDistinguishesUnsetClosedZeroReadyAndFailure(): Unit =
        runBlocking {
            val month = YearMonth(2026, 11)
            val foodId = CategoryId("c-food")
            val rows = listOf(darkLedgerReadExpenseRow("t-budget", Instant.parse("2026-11-10T02:00:00Z"), amountMinor = 1L, note = "一分"))

            fun authority(
                scope: BudgetScope,
                revision: Long,
                limit: Long?,
            ): BudgetAuthority =
                BudgetAuthority(
                    budgetId = BudgetId("budget-${budgetScopeKey(scope)}"),
                    target =
                        BudgetTarget(
                            ledgerId = darkLedgerReadLedgerId,
                            monthKey = budgetMonthKey(month),
                            currency = BUDGET_CONFIGURED_CURRENCY,
                            scopeKey = budgetScopeKey(scope),
                            scopeCategoryId = (scope as? BudgetScope.Category)?.categoryId,
                        ),
                    revision = revision,
                    limitMinorUnits = limit,
                )

            fun queryFor(
                configs: List<BudgetMonthConfigRow>,
                authorities: Map<String, BudgetAuthority> = emptyMap(),
                readPort: MonthlyContributionReadPort =
                    MonthlyContributionReadPort { _, _, _, _ ->
                        MonthlyContributionReadResult.Success(7L, darkLedgerReadCatalog, rows)
                    },
            ): QueryBudgetMonth =
                QueryBudgetMonth(
                    readPort = readPort,
                    authorityReader = BudgetAuthorityReader { target -> authorities[target.scopeKey] },
                    configReader = BudgetMonthConfigReader { _, _ -> configs },
                )

            suspend fun loadedState(query: QueryBudgetMonth): DarkBudgetReadState {
                val port = DarkLedgerReadFakeReadPort(rows)
                val facade =
                    darkLedgerReadFacadeFor(
                        port = port,
                        queryBudgetMonth = query,
                        budgetExpectedCatalogVersion = { 7L },
                    )
                val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(facade))
                return assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(month)).data.budgetProgress
            }

            // 1. queryView succeeded with null total, while a category budget still exists.
            val categoryConfig =
                BudgetMonthConfigRow(BudgetId("budget-cat"), BudgetScope.Category(foodId), revision = 2L, closed = false, limitMinorUnits = 5_000L)
            val categoryAuthorities = mapOf(budgetScopeKey(BudgetScope.Category(foodId)) to authority(BudgetScope.Category(foodId), 2L, 5_000L))
            val categoryQuery = queryFor(listOf(categoryConfig), categoryAuthorities)
            assertEquals(DarkBudgetReadState.Unset, loadedState(categoryQuery))
            val categoryView = assertIs<BudgetMonthViewResult.Success>(categoryQuery.queryView(darkLedgerReadLedgerId, month, 7L)).view
            assertNull(categoryView.total)
            assertEquals(1, categoryView.categories.size)
            val categoryState =
                darkBudgetEditorStateFrom(
                    ledgerId = darkLedgerReadLedgerId,
                    month = month,
                    view = categoryView,
                    catalog = darkLedgerReadCatalog,
                    authorityReader = BudgetAuthorityReader { target -> categoryAuthorities[target.scopeKey] },
                )
            assertNotNull(categoryState)
            assertTrue(categoryState.total.isUnconfigured)
            assertTrue(categoryState.categories.single().isMonitored)
            assertEquals(5_000L, categoryState.categories.single().limitMinorUnits)

            // 2. Closed total: config row and current revision exist, but the limit is missing.
            val closedConfig =
                BudgetMonthConfigRow(BudgetId("budget-total"), BudgetScope.Total, revision = 3L, closed = true, limitMinorUnits = null)
            val closedAuthorities = mapOf(budgetScopeKey(BudgetScope.Total) to authority(BudgetScope.Total, 3L, null))
            val closedQuery = queryFor(listOf(closedConfig), closedAuthorities)
            assertEquals(DarkBudgetReadState.Unset, loadedState(closedQuery))
            val closedView = assertIs<BudgetMonthViewResult.Success>(closedQuery.queryView(darkLedgerReadLedgerId, month, 7L)).view
            val closedState =
                darkBudgetEditorStateFrom(
                    ledgerId = darkLedgerReadLedgerId,
                    month = month,
                    view = closedView,
                    catalog = darkLedgerReadCatalog,
                    authorityReader = BudgetAuthorityReader { target -> closedAuthorities[target.scopeKey] },
                )
            assertNotNull(closedState)
            assertTrue(closedState.total.isClosed)
            assertEquals(3L, closedState.total.revision)

            // 3. A zero limit is a valid configured budget, never unset.
            val zeroConfig =
                BudgetMonthConfigRow(BudgetId("budget-total"), BudgetScope.Total, revision = 1L, closed = false, limitMinorUnits = 0L)
            val zeroState = loadedState(queryFor(listOf(zeroConfig)))
            val zero = assertIs<DarkBudgetReadState.Ready>(zeroState)
            assertEquals(0L, zero.progress.limitMinorUnits)
            assertEquals(1L, zero.progress.netExpenseMinorUnits)
            assertEquals(-1L, zero.progress.remainingMinorUnits)
            assertEquals(1L, zero.progress.overspentMinorUnits)

            // 4/5. Unavailable and InvalidState are typed failures, never unset.
            val unavailable =
                loadedState(
                    queryFor(
                        configs = emptyList(),
                        readPort =
                            MonthlyContributionReadPort { _, _, _, _ ->
                                MonthlyContributionReadResult.Failed(MonthlyContributionReadFailure.Unavailable)
                            },
                    ),
                )
            assertIs<DarkBudgetReadState.Failed>(unavailable)
            val invalid =
                loadedState(
                    queryFor(
                        configs = emptyList(),
                        readPort =
                            MonthlyContributionReadPort { _, _, _, _ ->
                                MonthlyContributionReadResult.Failed(MonthlyContributionReadFailure.CatalogVersionMismatch)
                            },
                    ),
                )
            assertIs<DarkBudgetReadState.Failed>(invalid)
        }

    @Test
    fun loadLedgerMonthUsesAcquireFirstLeaseAndLandingRejectsStaleGenerationOrSequence() =
        runBlocking {
            val port = DarkLedgerReadFakeReadPort(emptyList())
            val facade = darkLedgerReadFacadeFor(port)
            val depths = mutableListOf<Int>()
            val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<Any>>(1)
            val owner =
                LedgerRuntimeOwner<Any>(
                    openGeneration = { facade },
                    closeGraph = {},
                    facadeOf = { current ->
                        val active = ownerHolder[0] ?: error("owner not initialized")
                        depths += active.inFlightLeaseCount
                        current as P503LedgerFacade
                    },
                )
            ownerHolder[0] = owner
            assertIs<LedgerStartupResult.Started>(owner.startup())
            val gateway = LedgerLeaseDarkLedgerReadGateway(LedgerLeaseScope(owner))

            val first =
                assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12)))
            assertTrue(depths.any { depth -> depth > 0 }, "the facade must resolve while the lease is held")
            val firstGeneration = assertNotNull(owner.activeGeneration)
            assertEquals(firstGeneration, first.generation)
            assertTrue(gateway.isCurrentGeneration(first.generation))

            assertIs<ReopenResult.Reopened>(owner.reopen())
            val secondGeneration = assertNotNull(owner.activeGeneration)
            assertTrue(secondGeneration != firstGeneration)
            assertFalse(gateway.isCurrentGeneration(first.generation))
            assertFalse(
                darkLedgerMonthLandingIsCurrent(
                    requestSequence = 1L,
                    currentSequence = 2L,
                    resultGeneration = first.generation,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                ),
            )
            assertFalse(
                darkLedgerMonthLandingIsCurrent(
                    requestSequence = 2L,
                    currentSequence = 2L,
                    resultGeneration = first.generation,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                ),
            )
            assertEquals(
                DarkLedgerMonthLandingOutcome.Superseded,
                darkLedgerMonthLandingOutcome(
                    requestSequence = 1L,
                    currentSequence = 2L,
                    resultGeneration = first.generation,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                ),
            )
            assertEquals(
                DarkLedgerMonthLandingOutcome.Retryable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE),
                darkLedgerMonthLandingOutcome(
                    requestSequence = 2L,
                    currentSequence = 2L,
                    resultGeneration = first.generation,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                ),
            )
            assertTrue(
                darkLedgerMonthLandingIsCurrent(
                    requestSequence = 2L,
                    currentSequence = 2L,
                    resultGeneration = null,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                ),
            )

            val second =
                assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 11)))
            assertEquals(secondGeneration, second.generation)
            assertTrue(
                darkLedgerMonthLandingIsCurrent(
                    requestSequence = 2L,
                    currentSequence = 2L,
                    resultGeneration = second.generation,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                ),
            )
        }

    @Test
    fun loadLedgerMonthRethrowsCancellationFromTheBudgetReadChain() =
        runBlocking {
            val port = DarkLedgerReadFakeReadPort(emptyList())
            val facade =
                darkLedgerReadFacadeFor(
                    port = port,
                    queryBudgetMonth =
                        QueryBudgetMonth(
                            readPort =
                                MonthlyContributionReadPort { _, _, _, _ ->
                                    MonthlyContributionReadResult.Failed(MonthlyContributionReadFailure.Unavailable)
                                },
                            authorityReader = BudgetAuthorityReader { null },
                            configReader = BudgetMonthConfigReader { _, _ -> emptyList() },
                        ),
                    budgetExpectedCatalogVersion = { throw CancellationException("month read cancelled") },
                )
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(facade))
            val failure =
                assertFailsWith<CancellationException> {
                    gateway.loadLedgerMonth(YearMonth(2026, 12))
                }
            assertEquals("month read cancelled", failure.message)
        }
}
