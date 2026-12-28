package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/** B15 (T20): single-snapshot composite cashflow-forecast query contract tests. */
class P806CashflowForecastQueryTest {
    private val ledgerId = LedgerId("ledger-b15-query")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val today = LocalDate(2026, 11, 18)
    private val now = Instant.parse("2026-11-18T02:00:00Z")
    private val catalog: LedgerCatalog =
        (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value

    private fun authority(version: Long = 7L): CatalogAuthority = CatalogAuthority(ledgerId, catalog, version)

    private fun assetBalance(
        id: String,
        balance: Long,
        currency: String = "CNY",
        archived: Boolean = false,
        kind: AccountKind = AccountKind.ASSET,
    ): ForecastAccountBalance =
        ForecastAccountBalance(
            accountId = id,
            currencyCode = currency,
            balanceMinor = balance,
            archived = archived,
            kind = kind,
        )

    private fun sourceItem(
        key: String,
        date: LocalDate = LocalDate(2026, 11, 20),
        amount: Long = 300L,
        kind: ForecastItemKind = ForecastItemKind.FIXED_EXPENSE,
        status: ForecastItemStatus = ForecastItemStatus.OPEN,
        selectedForExpected: Boolean = false,
        currency: String = "CNY",
        linkedTransactionId: String? = null,
        accountId: String = "asset-cash",
    ): ForecastSourceItem =
        ForecastSourceItem(
            occurrenceKey = key,
            planId = "plan-$key",
            accountId = accountId,
            date = date,
            amountMinor = amount,
            currencyCode = currency,
            kind = kind,
            status = status,
            selectedForExpected = selectedForExpected,
            label = "label-$key",
            linkedTransactionId = linkedTransactionId,
        )

    private fun snapshot(
        version: Long = 7L,
        accounts: List<ForecastAccountBalance>,
        occurrences: List<ForecastSourceItem> = emptyList(),
        links: List<P806ForecastFormalLink> = emptyList(),
        calculatedAtEpochMs: Long = 1_000L,
    ): P806CashflowForecastSnapshot =
        P806CashflowForecastSnapshot(
            catalogVersion = version,
            calculatedAtEpochMs = calculatedAtEpochMs,
            accountBalances = accounts,
            occurrences = occurrences,
            formalLinks = links,
        )

    @Test
    fun readsExactlyOneSnapshotAndProjectsTheA15Arithmetic() {
        val port =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-cash", 1_000L)),
                    occurrences =
                        listOf(
                            sourceItem("fixed-300", date = LocalDate(2026, 11, 20), amount = 300L),
                            sourceItem(
                                key = "income-200",
                                date = LocalDate(2026, 11, 21),
                                amount = 200L,
                                kind = ForecastItemKind.EXPECTED_INCOME,
                                selectedForExpected = true,
                            ),
                        ),
                ),
            )
        val clock = CountingClock(now)
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), clock)

        val result = assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(query.query(cny))
        val view = result.snapshot
        assertEquals(ledgerId, view.ledgerId)
        val ready = view.results.single()
        assertEquals(7L, query.catalogVersion)
        assertEquals(1_000L, ready.startingBalanceMinor)
        assertEquals(700L, ready.endConservativeMinor)
        assertEquals(900L, ready.endExpectedMinor)
        assertEquals(30, ready.horizonDays)
        assertEquals(today, ready.asOfDate)
        assertEquals(Instant.fromEpochMilliseconds(1_000L), ready.calculatedAt)
        assertEquals(31, ready.points.size)
        assertEquals(listOf("asset-cash"), ready.includedAccountIds)

        assertEquals(1, port.forecastRequests.size)
        assertEquals(0, port.otherReadCalls)
        assertEquals(1, clock.calls)
        val request = port.forecastRequests.single()
        assertEquals(ledgerId, request.ledgerId)
        assertEquals(cny, request.currencyCode)
        assertEquals(emptySet(), request.selectedAccountIds)
        assertEquals(today, request.asOfDate)
        assertEquals(ForecastHorizon.DAYS_30, request.horizon)
        assertEquals(7L, request.expectedCatalogVersion)
    }

    @Test
    fun ninetyDayHorizonProjectsNinetyOneInclusivePoints() {
        val port =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-cash", 1_000L)),
                    occurrences = listOf(sourceItem("fixed-300", date = LocalDate(2026, 12, 20), amount = 300L)),
                ),
            )
        val clock = CountingClock(now)
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), clock)

        val result =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, horizon = ForecastHorizon.DAYS_90),
            )
        val ready = result.snapshot.results.single()
        assertEquals(90, ready.horizonDays)
        assertEquals(91, ready.points.size)
        assertEquals(LocalDate(2026, 11, 18), ready.points.first().date)
        assertEquals(LocalDate(2027, 2, 16), ready.points.last().date)
        assertEquals(ForecastHorizon.DAYS_90, port.forecastRequests.single().horizon)
        assertEquals(1, port.forecastRequests.size)
        assertEquals(0, port.otherReadCalls)
    }

    @Test
    fun emptyScopeAnswersTheHonestEmptyViewWithoutFabricatingAZero() {
        val port =
            CountingForecastPort(
                snapshot(accounts = listOf(assetBalance("asset-archived", 1_000L, archived = true))),
            )
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))

        val result =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(query.query(cny))
        assertTrue(result.snapshot.results.isEmpty())
        assertEquals(1, port.forecastRequests.size)
        assertEquals(0, port.otherReadCalls)
    }

    @Test
    fun overdueAndAlreadyLinkedOccurrencesAreSurfacedWithExactReasons() {
        val port =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-cash", 1_000L)),
                    occurrences =
                        listOf(
                            sourceItem(
                                key = "overdue-1",
                                date = LocalDate(2026, 11, 10),
                                amount = 100L,
                                status = ForecastItemStatus.OVERDUE_UNCONFIRMED,
                            ),
                            sourceItem(
                                key = "linked-1",
                                date = LocalDate(2026, 11, 22),
                                amount = 300L,
                                status = ForecastItemStatus.OPEN,
                            ),
                        ),
                    links = listOf(P806ForecastFormalLink("linked-1", "tx-linked")),
                ),
            )
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))
        val result = assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(query.query(cny))
        val ready = result.snapshot.results.single()
        assertEquals(1_000L, ready.startingBalanceMinor)
        assertEquals(1_000L, ready.endConservativeMinor)
        assertEquals(1_000L, ready.endExpectedMinor)
        assertTrue(ready.includedItems.isEmpty())
        val reasons = ready.excludedItems.associate { item -> item.occurrenceKey to item.exclusionReason }
        assertEquals(ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION, reasons["overdue-1"])
        assertEquals(ForecastExclusionReason.ALREADY_LINKED_CONFIRMED, reasons["linked-1"])
        assertEquals("tx-linked", ready.excludedItems.first { it.occurrenceKey == "linked-1" }.linkedTransactionId)
        assertEquals(1, ready.pendingReviewItems.size)
        assertEquals("overdue-1", ready.pendingReviewItems.single().occurrenceKey)
        assertEquals(1, port.forecastRequests.size)
    }

    @Test
    fun accountScopeKeepsOnlyUnarchivedAssetsInTheRequestedCurrencyAndFilter() {
        val port =
            CountingForecastPort(
                snapshot(
                    accounts =
                        listOf(
                            assetBalance("asset-a1", 1_000L),
                            assetBalance("asset-a2", 500L),
                            assetBalance("asset-archived", 900L, archived = true),
                            assetBalance("liability-1", 700L, kind = AccountKind.LIABILITY),
                            assetBalance("asset-usd", 8_888L, currency = "USD"),
                        ),
                ),
            )
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))

        val allCny =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(query.query(cny)).snapshot.results.single()
        assertEquals(1_500L, allCny.startingBalanceMinor)
        assertEquals(listOf("asset-a1", "asset-a2"), allCny.includedAccountIds)

        val filtered =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, selectedAccountIds = setOf(AccountId("asset-a1"))),
            ).snapshot.results.single()
        assertEquals(1_000L, filtered.startingBalanceMinor)
        assertEquals(listOf("asset-a1"), filtered.includedAccountIds)
        assertEquals(setOf(AccountId("asset-a1")), port.forecastRequests.last().selectedAccountIds)

        val archivedOnly =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, selectedAccountIds = setOf(AccountId("asset-archived"))),
            )
        assertTrue(archivedOnly.snapshot.results.isEmpty())

        val usdView =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(usd, selectedAccountIds = setOf(AccountId("asset-a1"))),
            )
        assertTrue(usdView.snapshot.results.isEmpty())
        assertEquals(0, port.otherReadCalls)
    }

    @Test
    fun singleAccountScopeExcludesOtherAccountsFutureExpenseAndIsOrderIndependent() {
        val accounts =
            listOf(
                assetBalance("asset-a", 1_000L),
                assetBalance("asset-b", 500L),
            )
        val occurrences =
            listOf(
                sourceItem(
                    key = "b-fixed-300",
                    date = LocalDate(2026, 11, 20),
                    amount = 300L,
                    accountId = "asset-b",
                ),
            )
        val port = CountingForecastPort(snapshot(accounts = accounts, occurrences = occurrences))
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))

        val aOnly =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, selectedAccountIds = setOf(AccountId("asset-a"))),
            ).snapshot.results.single()
        assertEquals(1_000L, aOnly.startingBalanceMinor)
        assertEquals(1_000L, aOnly.endConservativeMinor)
        assertEquals(1_000L, aOnly.endExpectedMinor)
        assertEquals(listOf("asset-a"), aOnly.includedAccountIds)
        assertTrue(aOnly.includedItems.isEmpty())
        assertEquals("b-fixed-300", aOnly.excludedItems.single().occurrenceKey)
        assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aOnly.excludedItems.single().reason)
        assertTrue(aOnly.pendingReviewItems.isEmpty())

        val bOnly =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, selectedAccountIds = setOf(AccountId("asset-b"))),
            ).snapshot.results.single()
        assertEquals(500L, bOnly.startingBalanceMinor)
        assertEquals(200L, bOnly.endConservativeMinor)
        assertEquals(200L, bOnly.endExpectedMinor)
        assertEquals(listOf("asset-b"), bOnly.includedAccountIds)
        assertEquals(listOf("b-fixed-300"), bOnly.includedItems.map { it.occurrenceKey })

        val all =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny),
            ).snapshot.results.single()
        assertEquals(1_500L, all.startingBalanceMinor)
        assertEquals(1_200L, all.endConservativeMinor)
        assertEquals(1_200L, all.endExpectedMinor)
        assertEquals(listOf("asset-a", "asset-b"), all.includedAccountIds)
        assertEquals(listOf("b-fixed-300"), all.includedItems.map { it.occurrenceKey })
        assertTrue(all.excludedItems.isEmpty())

        port.forecastAnswer = {
            P806SnapshotResult.Success(
                snapshot(accounts = accounts.reversed(), occurrences = occurrences.reversed()),
            )
        }
        val reversed =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny),
            ).snapshot.results.single()
        assertEquals(all, reversed)
        assertEquals(0, port.otherReadCalls)
    }

    @Test
    fun outOfScopeOverdueItemIsNotPendingReviewAndReportsOutsideAccountScope() {
        val port =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-a", 1_000L), assetBalance("asset-b", 500L)),
                    occurrences =
                        listOf(
                            sourceItem(
                                key = "b-overdue",
                                date = LocalDate(2026, 11, 10),
                                amount = 100L,
                                status = ForecastItemStatus.OVERDUE_UNCONFIRMED,
                                accountId = "asset-b",
                            ),
                            sourceItem(
                                key = "a-overdue",
                                date = LocalDate(2026, 11, 10),
                                amount = 80L,
                                status = ForecastItemStatus.OVERDUE_UNCONFIRMED,
                                accountId = "asset-a",
                            ),
                        ),
                ),
            )
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))
        val aOnly =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, selectedAccountIds = setOf(AccountId("asset-a"))),
            ).snapshot.results.single()
        assertEquals(1_000L, aOnly.endConservativeMinor)
        assertEquals(listOf("a-overdue"), aOnly.pendingReviewItems.map { it.occurrenceKey })
        val aReasons = aOnly.excludedItems.associate { item -> item.occurrenceKey to item.reason }
        assertEquals(ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION, aReasons["a-overdue"])
        assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aReasons["b-overdue"])
        assertTrue(aOnly.pendingReviewItems.none { item -> item.occurrenceKey == "b-overdue" })

        val all =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny),
            ).snapshot.results.single()
        assertEquals(1_500L, all.endConservativeMinor)
        assertEquals(setOf("a-overdue", "b-overdue"), all.pendingReviewItems.map { it.occurrenceKey }.toSet())
        assertEquals(0, port.otherReadCalls)
    }

    @Test
    fun settledOccurrenceExitsAndActualPaymentLowersStartingBalance() {
        val port =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-cash", 700L)),
                    occurrences =
                        listOf(
                            sourceItem(
                                key = "fixed-300",
                                date = LocalDate(2026, 11, 20),
                                amount = 300L,
                            ),
                            sourceItem(
                                key = "income-200",
                                date = LocalDate(2026, 11, 21),
                                amount = 200L,
                                kind = ForecastItemKind.EXPECTED_INCOME,
                                selectedForExpected = true,
                            ),
                        ),
                    links = listOf(P806ForecastFormalLink("fixed-300", "tx-settle")),
                ),
            )
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))
        val ready =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(
                query.query(cny, selectedAccountIds = setOf(AccountId("asset-cash"))),
            ).snapshot.results.single()
        assertEquals(700L, ready.startingBalanceMinor)
        assertEquals(700L, ready.endConservativeMinor)
        assertEquals(900L, ready.endExpectedMinor)
        assertEquals(listOf("income-200"), ready.includedItems.map { it.occurrenceKey })
        val excluded = ready.excludedItems.single()
        assertEquals("fixed-300", excluded.occurrenceKey)
        assertEquals(ForecastExclusionReason.ALREADY_LINKED_CONFIRMED, excluded.reason)
        assertEquals("tx-settle", excluded.linkedTransactionId)
    }

    @Test
    fun duplicateOrInvalidSnapshotsAreRejectedAsInvalidState() {
        val duplicates =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-cash", 1_000L), assetBalance("asset-cash", 1_000L)),
                ),
            )
        val query =
            P806CashflowForecastQuery(
                duplicates,
                ledgerId,
                authority(),
                CountingClock(now),
            )
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val duplicateOccurrence =
            snapshot(
                accounts = listOf(assetBalance("asset-cash", 1_000L)),
                occurrences = listOf(sourceItem("dup"), sourceItem("dup")),
            )
        duplicates.forecastAnswer = { P806SnapshotResult.Success(duplicateOccurrence) }
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val invalidAmount =
            snapshot(
                accounts = listOf(assetBalance("asset-cash", 1_000L)),
                occurrences = listOf(sourceItem("bad-amount", amount = 0L)),
            )
        duplicates.forecastAnswer = { P806SnapshotResult.Success(invalidAmount) }
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val blankAccount =
            snapshot(
                accounts = listOf(assetBalance("asset-cash", 1_000L)),
                occurrences = listOf(sourceItem("blank-account", accountId = "   ")),
            )
        duplicates.forecastAnswer = { P806SnapshotResult.Success(blankAccount) }
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val duplicateLink =
            snapshot(
                accounts = listOf(assetBalance("asset-cash", 1_000L)),
                occurrences = listOf(sourceItem("linked")),
                links =
                    listOf(
                        P806ForecastFormalLink("linked", "tx-1"),
                        P806ForecastFormalLink("linked", "tx-2"),
                    ),
            )
        duplicates.forecastAnswer = { P806SnapshotResult.Success(duplicateLink) }
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val conflictingLink =
            snapshot(
                accounts = listOf(assetBalance("asset-cash", 1_000L)),
                occurrences = listOf(sourceItem("linked", status = ForecastItemStatus.LINKED_CONFIRMED, linkedTransactionId = "tx-old")),
                links = listOf(P806ForecastFormalLink("linked", "tx-new")),
            )
        duplicates.forecastAnswer = { P806SnapshotResult.Success(conflictingLink) }
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val negativeInstant = snapshot(accounts = listOf(assetBalance("asset-cash", 1_000L)), calculatedAtEpochMs = -1L)
        duplicates.forecastAnswer = { P806SnapshotResult.Success(negativeInstant) }
        assertEquals(
            P806SnapshotFailure.InvalidState,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        assertTrue(duplicates.forecastRequests.size >= 7)
        assertEquals(0, duplicates.otherReadCalls)
    }

    @Test
    fun readyResultUsesTheSnapshotsCalculationInstantNotTheClockInstant() {
        val snapshotInstant = Instant.parse("2026-11-18T01:59:58.123Z")
        val port =
            CountingForecastPort(
                snapshot(
                    accounts = listOf(assetBalance("asset-cash", 1_000L)),
                    calculatedAtEpochMs = snapshotInstant.toEpochMilliseconds(),
                ),
            )
        val query = P806CashflowForecastQuery(port, ledgerId, authority(), CountingClock(now))

        val ready =
            assertIs<P806SnapshotResult.Success<P806CashflowForecastView>>(query.query(cny))
                .snapshot
                .results
                .single()
        assertEquals(snapshotInstant, ready.calculatedAt)
        assertEquals(today, ready.asOfDate)
    }

    @Test
    fun catalogMismatchAndClockOrReadFailuresStayTyped() {
        val mismatchPort =
            CountingForecastPort(snapshot(version = 8L, accounts = listOf(assetBalance("asset-cash", 1_000L))))
        val query = P806CashflowForecastQuery(mismatchPort, ledgerId, authority(7L), CountingClock(now))
        assertEquals(
            P806SnapshotFailure.CatalogVersionMismatch,
            (query.query(cny) as P806SnapshotResult.Failed).failure,
        )

        val unavailablePort = CountingForecastPort(snapshot(accounts = emptyList()))
        unavailablePort.forecastAnswer = { P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable) }
        val unavailableQuery = P806CashflowForecastQuery(unavailablePort, ledgerId, authority(), CountingClock(now))
        assertEquals(
            P806SnapshotFailure.Unavailable,
            (unavailableQuery.query(cny) as P806SnapshotResult.Failed).failure,
        )
    }

    private class CountingClock(
        private val instant: Instant,
    ) : LedgerClock {
        var calls = 0

        override fun now(): Instant {
            calls += 1
            return instant
        }
    }

    private class CountingForecastPort(
        initialSnapshot: P806CashflowForecastSnapshot? = null,
    ) : LedgerCurrentStateReadPort {
        val forecastRequests = mutableListOf<P806CashflowForecastRequest>()
        var forecastAnswer: (P806CashflowForecastRequest) -> P806SnapshotResult<P806CashflowForecastSnapshot> = {
            if (initialSnapshot != null) {
                P806SnapshotResult.Success(initialSnapshot)
            } else {
                P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable)
            }
        }
        var otherReadCalls = 0

        override fun readCashflowForecastSnapshot(
            request: P806CashflowForecastRequest,
        ): P806SnapshotResult<P806CashflowForecastSnapshot> {
            forecastRequests += request
            return forecastAnswer(request)
        }

        override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> {
            otherReadCalls += 1
            return emptyList()
        }

        override fun findManualExpenseByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualExpenseCommitRecord? {
            otherReadCalls += 1
            return null
        }

        override fun findManualExpenseByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedExpenseReceipt,
        ): ManualExpenseCommitRecord? {
            otherReadCalls += 1
            return null
        }

        override fun findManualIncomeByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualIncomeCommitRecord? {
            otherReadCalls += 1
            return null
        }

        override fun findManualIncomeByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedIncomeReceipt,
        ): ManualIncomeCommitRecord? {
            otherReadCalls += 1
            return null
        }

        override fun findManualTransferByRequest(
            ledgerId: LedgerId,
            requestId: RequestId,
        ): ManualTransferCommitRecord? {
            otherReadCalls += 1
            return null
        }

        override fun findManualTransferByReceipt(
            ledgerId: LedgerId,
            receipt: ConfirmedTransferReceipt,
        ): ManualTransferCommitRecord? {
            otherReadCalls += 1
            return null
        }

        override fun readReportSnapshot(request: P806ReportRequest): P806SnapshotResult<P806ReportSnapshot> {
            otherReadCalls += 1
            error("forecast query must not read the report snapshot")
        }

        override fun readCalendarSnapshot(request: P806CalendarRequest): P806SnapshotResult<P806CalendarSnapshot> {
            otherReadCalls += 1
            error("forecast query must not read the calendar snapshot")
        }

        override fun readDrilldownSnapshot(request: P806DrilldownRequest): P806SnapshotResult<P806DrilldownSnapshot> {
            otherReadCalls += 1
            error("forecast query must not read the drilldown snapshot")
        }

        override fun readAccountPostingsSnapshot(request: P806AccountRequest): P806SnapshotResult<P806AccountSnapshot> {
            otherReadCalls += 1
            error("forecast query must not read the account snapshot")
        }

        override fun readAccountStatsSnapshot(
            request: P806AccountStatsRequest,
        ): P806SnapshotResult<P806AccountStatsSnapshot> {
            otherReadCalls += 1
            error("forecast query must not read the account stats snapshot")
        }
    }
}
