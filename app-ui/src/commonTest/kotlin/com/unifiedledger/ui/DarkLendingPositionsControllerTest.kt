package com.unifiedledger.ui

import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DarkLendingGateway
import com.unifiedledger.ui.shell.DarkLendingPositionLookupResult
import com.unifiedledger.ui.shell.DarkLendingPositionsController
import com.unifiedledger.ui.shell.DarkLendingPositionsResult
import com.unifiedledger.ui.shell.darkLendingAmountText
import com.unifiedledger.ui.shell.darkLendingHistoryLabel
import com.unifiedledger.ui.shell.darkLendingHistoryValueText
import com.unifiedledger.ui.shell.darkLendingPositionBalanceText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkLendingPositionsControllerTest {
    @Test
    fun lendingPositionsControllerFailsClosedAndInspectsHistory() =
        runBlocking<Unit> {
            val gateway = DarkLendingFakeGateway()
            val controller = DarkLendingPositionsController(gateway)

            gateway.listResult = DarkLendingPositionsResult.Unavailable("读取失败")
            assertEquals(DarkLendingPositionsResult.Unavailable("读取失败"), controller.load())
            assertNull(controller.positions)
            assertEquals("读取失败", controller.loadError)

            val history =
                listOf(
                    LendingPositionHistoryView(
                        occurredAt = darkEntryArrivedAt,
                        entryId = "entry-1",
                        behavior = ManualLendingBehavior.LEND,
                        amountMinor = 10_000L,
                        principalBalanceAfterMinor = 10_000L,
                        transactionId = TransactionId("tx-1"),
                    ),
                )
            val loadedPosition = darkLendingPosition(history = history)
            gateway.listResult = DarkLendingPositionsResult.Loaded(listOf(loadedPosition))
            assertIs<DarkLendingPositionsResult.Loaded>(controller.load())
            assertEquals(listOf(loadedPosition), controller.positions)
            assertNull(controller.loadError)

            gateway.findResult = DarkLendingPositionLookupResult.Found(loadedPosition)
            assertIs<DarkLendingPositionLookupResult.Found>(controller.inspect(darkEntryCounterpartyId))
            assertEquals(loadedPosition, controller.detail)
            assertEquals(darkEntryCounterpartyId, controller.selectedCounterpartyId)

            gateway.findResult = DarkLendingPositionLookupResult.NotFound
            assertIs<DarkLendingPositionLookupResult.NotFound>(controller.inspect(darkEntryCounterpartyId))
            assertNull(controller.detail)
            assertTrue(controller.detailError != null)

            controller.clearSelection()
            assertNull(controller.selectedCounterpartyId)
            assertNull(controller.detail)
            assertNull(controller.detailError)

            val listToken = CancellationException("list-cancel")
            gateway.listCancellation = listToken
            val listError = assertFailsWith<CancellationException> { controller.load() }
            assertSame(listToken, listError)
            assertTrue(!controller.loading)

            val findToken = CancellationException("find-cancel")
            gateway.findCancellation = findToken
            val findError = assertFailsWith<CancellationException> { controller.inspect(darkEntryCounterpartyId) }
            assertSame(findToken, findError)
            assertTrue(!controller.detailLoading)
        }

    @Test
    fun lendingPositionsControllerWithoutGatewayIsUnwiredFailClosed() =
        runBlocking<Unit> {
            val controller = DarkLendingPositionsController(null)
            assertEquals(
                DarkLendingPositionsResult.Unavailable("当前版本暂不支持借贷往来"),
                controller.load(),
            )
            assertNull(controller.positions)
            assertEquals("当前版本暂不支持借贷往来", controller.loadError)
            assertIs<DarkLendingPositionLookupResult.Unavailable>(controller.inspect(darkEntryCounterpartyId))
            assertNull(controller.detail)
        }

    @Test
    fun lendingDisplayHelpersMaskBalancesAndHistoryWithoutReformattingOrder() {
        val entry =
            LendingPositionHistoryView(
                occurredAt = darkEntryArrivedAt,
                entryId = "entry-1",
                behavior = ManualLendingBehavior.COLLECT,
                amountMinor = 3_050L,
                principalBalanceAfterMinor = 6_950L,
                transactionId = TransactionId("tx-1"),
            )
        val position = darkLendingPosition(history = listOf(entry), balanceMinor = 6_950L)
        assertEquals("69.50 CNY", darkLendingPositionBalanceText(position, masked = false))
        assertEquals("••••", darkLendingPositionBalanceText(position, masked = true))
        assertEquals("30.50 CNY", darkLendingAmountText(darkEntryCny, 3_050L, masked = false))
        assertTrue(darkLendingHistoryLabel(entry).endsWith("收回"))
        assertTrue(darkLendingHistoryLabel(entry).startsWith("2026-03-01"))
        assertEquals(
            "30.50 CNY · 余额 69.50 CNY",
            darkLendingHistoryValueText(entry, darkEntryCny, masked = false),
        )
        assertEquals("••••", darkLendingHistoryValueText(entry, darkEntryCny, masked = true).substringBefore(" · "))
    }

    @Test
    fun lendingInspectRejectsStaleResponseAfterSelectionChanges() =
        runBlocking<Unit> {
            val counterpartyB = CounterpartyId("cp-2")
            val positionA = darkLendingPosition(history = emptyList(), balanceMinor = 1_000L)
            val positionB =
                LendingPositionView(
                    counterpartyId = counterpartyB,
                    name = "往来乙",
                    currency = darkEntryCny,
                    principalBalanceMinor = 2_000L,
                    history = emptyList(),
                )
            val startedA = CompletableDeferred<Unit>()
            val gateA = CompletableDeferred<Unit>()
            val cpA = darkEntryCounterpartyId
            val gateway =
                object : DarkLendingGateway {
                    override suspend fun listPositions(): DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(listOf(positionA, positionB))

                    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult =
                        when (counterpartyId) {
                            cpA -> {
                                startedA.complete(Unit)
                                gateA.await()
                                DarkLendingPositionLookupResult.Found(positionA)
                            }
                            counterpartyB -> DarkLendingPositionLookupResult.Found(positionB)
                            else -> DarkLendingPositionLookupResult.NotFound
                        }
                }
            val controller = DarkLendingPositionsController(gateway)
            val pendingA = async(Dispatchers.Unconfined) { controller.inspect(darkEntryCounterpartyId) }
            startedA.await()

            // Selecting B while A is still in flight must win.
            assertEquals(DarkLendingPositionLookupResult.Found(positionB), controller.inspect(counterpartyB))
            assertEquals(counterpartyB, controller.selectedCounterpartyId)
            assertEquals(positionB, controller.detail)

            gateA.complete(Unit)
            assertEquals(DarkLendingPositionLookupResult.Found(positionA), pendingA.await())
            // The stale A response must not overwrite B's detail or error state.
            assertEquals(counterpartyB, controller.selectedCounterpartyId)
            assertEquals(positionB, controller.detail)
            assertNull(controller.detailError)
            assertFalse(controller.detailLoading)
        }

    @Test
    fun lendingInspectRejectsStaleResponseAfterCollapse() =
        runBlocking<Unit> {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gateway =
                object : DarkLendingGateway {
                    override suspend fun listPositions(): DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(emptyList())

                    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
                        started.complete(Unit)
                        gate.await()
                        return DarkLendingPositionLookupResult.Found(darkLendingPosition())
                    }
                }
            val controller = DarkLendingPositionsController(gateway)
            val pending = async(Dispatchers.Unconfined) { controller.inspect(darkEntryCounterpartyId) }
            started.await()
            controller.clearSelection()
            gate.complete(Unit)
            pending.await()
            assertNull(controller.selectedCounterpartyId)
            assertNull(controller.detail)
            assertNull(controller.detailError)
            assertFalse(controller.detailLoading)
        }

    @Test
    fun lendingReloadDuringInFlightInspectConvergesWithoutStuckDetailLoading() =
        runBlocking<Unit> {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val stale = darkLendingPosition(balanceMinor = 100L)
            val fresh = darkLendingPosition(balanceMinor = 200L)
            var findCalls = 0
            val gateway =
                object : DarkLendingGateway {
                    override suspend fun listPositions(): DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(listOf(fresh))

                    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
                        findCalls += 1
                        return if (findCalls == 1) {
                            started.complete(Unit)
                            gate.await()
                            DarkLendingPositionLookupResult.Found(stale)
                        } else {
                            DarkLendingPositionLookupResult.Found(fresh)
                        }
                    }
                }
            val controller = DarkLendingPositionsController(gateway)
            val pendingInspect = async(Dispatchers.Unconfined) { controller.inspect(darkEntryCounterpartyId) }
            started.await()
            assertTrue(controller.detailLoading)

            val reloaded = controller.load()
            assertIs<DarkLendingPositionsResult.Loaded>(reloaded)
            assertFalse(controller.detailLoading)
            assertEquals(fresh, controller.detail)
            assertEquals(darkEntryCounterpartyId, controller.selectedCounterpartyId)

            gate.complete(Unit)
            pendingInspect.await()
            // The stale response must not overwrite the refreshed detail or restart loading.
            assertEquals(fresh, controller.detail)
            assertFalse(controller.detailLoading)
            assertEquals(2, findCalls)
        }
}
