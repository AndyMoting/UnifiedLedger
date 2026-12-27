package com.unifiedledger.ui

import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.CorrectTransactionVersionCommitPort
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidCommitRecord
import com.unifiedledger.application.TransactionVoidReceipt
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.shell.DARK_DETAIL_NOT_FOUND_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_IDENTITY_CONFLICT_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_RECHECK_ABSENT_MESSAGE
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVersionHistoryItem
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkLedgerTransactionOperationsTest {
    @Test
    fun versionHistoryFailureKeepsDetailLoadedAndSurfacesSectionError() =
        runBlocking {
            val row =
                darkLedgerReadExpenseRow(
                    id = "t-history-fail",
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amountMinor = 500L,
                    note = "午饭",
                )
            val port = DarkLedgerReadFakeReadPort(listOf(row))
            port.manualCreatedIds = setOf("t-history-fail")
            port.versionReadFailure = IllegalStateException("history unavailable")
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)),
                )

            val detail =
                assertIs<DarkTransactionDetailResult.Loaded>(
                    gateway.loadTransactionDetail(TransactionId("t-history-fail")),
                ).data
            assertEquals("午饭", detail.note)
            assertEquals(
                500L,
                detail.legs
                    .first()
                    .amount.minorUnits,
            )
            assertTrue(detail.versionHistory.isEmpty())
            assertEquals("无法读取版本历史（本地数据库不可用）。", detail.versionHistoryError)
            assertEquals(Instant.parse("2026-12-10T02:00:00Z"), detail.statisticsAt)
            assertEquals(Instant.parse("2026-12-10T02:00:00Z"), detail.occurredAt)
        }

    @Test
    fun loadTransactionDetailProjectsLegsTimesAndVoidEligibility() =
        runBlocking {
            val manualRow =
                darkLedgerReadExpenseRow(
                    id = "t-manual",
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amountMinor = 1_234L,
                    note = "午饭",
                )
            val importRow =
                darkLedgerReadExpenseRow(
                    id = "t-import",
                    statisticsAt = Instant.parse("2026-12-11T02:00:00Z"),
                    amountMinor = 2_000L,
                    note = "导入",
                )
            val port = DarkLedgerReadFakeReadPort(listOf(manualRow, importRow))
            port.manualCreatedIds = setOf("t-manual")
            port.importCreatedIds = setOf("t-import")
            port.versions =
                listOf(
                    TransactionVersion(
                        id = TransactionVersionId("v-t-manual-old"),
                        transactionId = TransactionId("t-manual"),
                        versionNumber = 1,
                        postingSetId = PostingSetId("ps-old"),
                        times =
                            TransactionTimes(
                                occurredAt = Instant.parse("2026-12-09T02:00:00Z"),
                                statisticsAt = Instant.parse("2026-12-09T02:00:00Z"),
                                effectiveAt = Instant.parse("2026-12-09T02:00:00Z"),
                            ),
                        note = "旧备注",
                    ),
                    TransactionVersion(
                        id = TransactionVersionId("v-t-manual"),
                        transactionId = TransactionId("t-manual"),
                        versionNumber = 2,
                        postingSetId = PostingSetId("ps-new"),
                        times =
                            TransactionTimes(
                                occurredAt = Instant.parse("2026-12-10T02:00:00Z"),
                                statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                                effectiveAt = Instant.parse("2026-12-10T02:00:00Z"),
                            ),
                        note = "午饭",
                    ),
                )
            val voidPort = DarkLedgerReadFakeVoidCommitPort()
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port, voidPort)))

            val manual = assertIs<DarkTransactionDetailResult.Loaded>(gateway.loadTransactionDetail(TransactionId("t-manual"))).data
            assertEquals(TransactionId("t-manual"), manual.transactionId)
            assertEquals("支出", manual.kindLabel)
            assertEquals("手工创建", manual.creationEntryLabel)
            assertEquals("午饭", manual.note)
            assertTrue(manual.canVoid)
            assertEquals("2026-12-10 10:00", manual.occurredAtText)
            assertEquals("2026-12-10 10:00", manual.statisticsAtText)
            assertEquals(2, manual.legs.size)
            assertEquals("餐饮支出", manual.legs.first().accountName)
            assertEquals("餐饮", manual.legs.first().categoryText)
            assertEquals("12.34 CNY", manual.legs.first().amountText)
            assertEquals("-12.34 CNY", manual.legs.last().amountText)

            assertTrue(manual.canEdit)
            assertEquals(TransactionVersionId("v-t-manual"), manual.currentVersionId)
            val origin = assertNotNull(manual.editOrigin)
            assertEquals(TransactionId("t-manual"), origin.transactionId)
            assertEquals(TransactionVersionId("v-t-manual"), origin.currentVersionId)
            assertEquals("午饭", origin.note)
            assertEquals(Instant.parse("2026-12-10T02:00:00Z"), origin.statisticsAt)
            assertEquals("12.34", origin.amountText)
            assertEquals(CategoryId("c-food"), origin.categoryId)
            assertEquals(darkLedgerReadBankId, origin.fundingAccountId)
            assertEquals(darkLedgerReadCny, origin.currency)
            assertEquals(listOf(CategoryId("c-food") to "餐饮"), manual.editCategoryOptions)
            assertEquals(
                listOf(darkLedgerReadBankId to "银行卡", darkLedgerReadUsdAccountId to "美元现金"),
                manual.editAccountOptions,
            )
            assertEquals(
                listOf(
                    DarkVersionHistoryItem(
                        versionNumber = 1,
                        isCurrent = false,
                        occurredAtText = "2026-12-09 10:00",
                        statisticsAtText = "2026-12-09 10:00",
                        noteText = "旧备注",
                    ),
                    DarkVersionHistoryItem(
                        versionNumber = 2,
                        isCurrent = true,
                        occurredAtText = "2026-12-10 10:00",
                        statisticsAtText = "2026-12-10 10:00",
                        noteText = "午饭",
                    ),
                ),
                manual.versionHistory,
            )
            assertNull(manual.versionHistoryError)

            val imported = assertIs<DarkTransactionDetailResult.Loaded>(gateway.loadTransactionDetail(TransactionId("t-import"))).data
            assertEquals("导入创建", imported.creationEntryLabel)
            assertFalse(imported.canVoid)
            assertFalse(imported.canEdit)
            assertNull(imported.editOrigin)
            assertTrue(imported.editCategoryOptions.isEmpty())
            assertTrue(imported.editAccountOptions.isEmpty())
            assertTrue(imported.versionHistory.isEmpty())
            assertEquals("版本历史不可用：交易数据不一致。", imported.versionHistoryError)

            val missing = assertIs<DarkTransactionDetailResult.Unavailable>(gateway.loadTransactionDetail(TransactionId("missing")))
            assertEquals(DARK_DETAIL_NOT_FOUND_MESSAGE, missing.message)
            assertTrue(voidPort.calls.isEmpty())
        }

    @Test
    fun voidTransactionReportsCreatedRejectedAndUnknownCommitWithoutLoggingTheReason() =
        runBlocking {
            val row =
                darkLedgerReadExpenseRow(
                    id = "t-void",
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amountMinor = 1_000L,
                    note = "午饭",
                )
            val port = DarkLedgerReadFakeReadPort(listOf(row))
            port.manualCreatedIds = setOf("t-void")
            val voidPort = DarkLedgerReadFakeVoidCommitPort()
            var writes = 0
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    leaseScope = darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port, voidPort)),
                    onWriteSuccess = { writes += 1 },
                )
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "手滑写错")

            val receipt =
                TransactionVoidReceipt(
                    confirmationId = ConfirmationId("conf-1"),
                    transactionId = TransactionId("t-void"),
                    factId = "fact-1",
                    factKind = TransactionVoidFactKind.VOID,
                )
            voidPort.onCommit = { _, _ -> VoidTransactionResult.Created(receipt) }
            val created = gateway.voidTransaction(TransactionId("t-void"), reason, RequestId("req-created"))
            assertEquals(DarkVoidResult.Created, created)
            assertEquals(1, writes)
            val createdCall = voidPort.calls.single()
            assertEquals(RequestId("req-created"), createdCall.first.requestId)
            assertEquals(TransactionVoidFactKind.VOID, createdCall.second.factKind)
            assertEquals(reason, createdCall.second.reason)

            voidPort.onCommit = { _, _ -> VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_FOUND) }
            val rejected = assertIs<DarkVoidResult.Rejected>(gateway.voidTransaction(TransactionId("t-void"), reason, RequestId("req-rejected")))
            assertTrue(rejected.message.contains("无法作废"))
            assertTrue(rejected.message.contains("交易不存在或不在当前账本"))
            assertFalse(rejected.message.contains("P705_"))
            assertFalse(rejected.message.contains("手滑"))
            assertEquals(1, writes)

            voidPort.onCommit = { _, _ -> error("commit transport lost") }
            val unknown = assertIs<DarkVoidResult.UnknownCommit>(gateway.voidTransaction(TransactionId("t-void"), reason, RequestId("req-unknown")))
            assertEquals(RequestId("req-unknown"), unknown.requestId)
            assertEquals(
                TransactionVoidRequestSnapshot(
                    ledgerId = darkLedgerReadLedgerId,
                    transactionId = TransactionId("t-void"),
                    factKind = TransactionVoidFactKind.VOID,
                    reason = reason,
                ),
                unknown.snapshot,
            )
            assertFalse(unknown.message.contains("手滑"))
            assertEquals(1, writes)
            val commitCalls = voidPort.calls.size

            val absent = assertIs<DarkVoidResult.UnknownCommit>(gateway.recheckVoid(unknown.requestId, unknown.snapshot))
            assertEquals(DARK_VOID_RECHECK_ABSENT_MESSAGE, absent.message)
            assertEquals(unknown.requestId, absent.requestId)
            assertEquals(unknown.snapshot, absent.snapshot)
            assertEquals(commitCalls, voidPort.calls.size)
            assertEquals(1, writes)

            port.voidRecord =
                TransactionVoidCommitRecord(
                    ledgerId = darkLedgerReadLedgerId,
                    requestId = unknown.requestId,
                    snapshot = unknown.snapshot,
                    receipt = receipt,
                )
            assertEquals(DarkVoidResult.Created, gateway.recheckVoid(unknown.requestId, unknown.snapshot))
            assertEquals(commitCalls, voidPort.calls.size)
            assertEquals(2, writes)
        }

    @Test
    fun gatewayPropagatesCancellationOnCorrectionSubmitAndRecheck() =
        runBlocking<Unit> {
            val cancelled = CancellationException("cancelled in gateway")
            val port = DarkLedgerReadFakeReadPort(emptyList())
            val correctionPort = CorrectTransactionVersionCommitPort { _, _, _ -> throw cancelled }
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port, correctionPort = correctionPort)),
                )
            val request =
                ExplicitlyConfirmedTransactionCorrection(
                    ledgerId = darkLedgerReadLedgerId,
                    requestId = RequestId("req-cancel-edit"),
                    transactionId = TransactionId("t-cancel"),
                    expectedCurrentVersionId = TransactionVersionId("v-1"),
                    note = null,
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amount = Money.ofMinor(1_000L, darkLedgerReadCny),
                    categoryId = CategoryId("c-food"),
                    fundingAccountId = darkLedgerReadBankId,
                    confirmation = ExplicitManualSave,
                )
            assertFailsWith<CancellationException> {
                gateway.correctTransaction(request)
            }

            port.correctionRequestFailure = cancelled
            assertFailsWith<CancellationException> {
                gateway.recheckCorrection(request.requestId, request.toRequestSnapshot())
            }
        }

    @Test
    fun gatewayPreservesFrozenRestoreSnapshotOnFailureAndPropagatesCancellation() =
        runBlocking<Unit> {
            val port = DarkLedgerReadFakeReadPort(emptyList())
            val restorePort = DarkLedgerReadFakeVoidCommitPort()
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port, restorePort = restorePort)),
                )
            val restoreTransactionId = TransactionId("t-restore")
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "手滑写错")
            val frozenSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = darkLedgerReadLedgerId,
                    transactionId = restoreTransactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )

            restorePort.onCommit = { _, _ -> error("restore transport lost") }
            val unknown =
                assertIs<DarkVoidResult.UnknownCommit>(
                    gateway.restoreTransaction(restoreTransactionId, reason, RequestId("req-restore"), frozenSnapshot),
                )
            assertEquals(RequestId("req-restore"), unknown.requestId)
            assertSame(frozenSnapshot, unknown.snapshot)
            assertFalse(unknown.message.contains("手滑"))

            restorePort.onCommit = { _, _ -> throw CancellationException("restore cancelled") }
            assertFailsWith<CancellationException> {
                gateway.restoreTransaction(restoreTransactionId, reason, RequestId("req-restore-cancel"), frozenSnapshot)
            }
        }

    @Test
    fun gatewayRejectsMismatchedFrozenRestoreSnapshotBeforeWriting() =
        runBlocking {
            val port = DarkLedgerReadFakeReadPort(emptyList())
            val restorePort = DarkLedgerReadFakeVoidCommitPort()
            restorePort.onCommit = { _, _ ->
                VoidTransactionResult.Rejected(
                    com.unifiedledger.domain.P705FailureCode.P705_TRANSACTION_NOT_FOUND,
                )
            }
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port, restorePort = restorePort)),
                )
            val restoreTransactionId = TransactionId("t-restore")
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "手滑写错")
            val baseSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = darkLedgerReadLedgerId,
                    transactionId = restoreTransactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )
            val mismatches =
                listOf(
                    baseSnapshot.copy(ledgerId = LedgerId("other-ledger")),
                    baseSnapshot.copy(transactionId = TransactionId("t-other")),
                    baseSnapshot.copy(factKind = TransactionVoidFactKind.VOID),
                    baseSnapshot.copy(reason = VoidReason(VoidReasonCode.MIS_ENTERED, "其他原因")),
                )
            mismatches.forEachIndexed { index, snapshot ->
                val rejected =
                    assertIs<DarkVoidResult.Rejected>(
                        gateway.restoreTransaction(
                            restoreTransactionId,
                            reason,
                            RequestId("req-restore-mismatch-$index"),
                            snapshot,
                        ),
                    )
                assertEquals(DARK_VOID_IDENTITY_CONFLICT_MESSAGE, rejected.message)
            }
            val missing =
                assertIs<DarkVoidResult.Rejected>(
                    gateway.restoreTransaction(
                        restoreTransactionId,
                        reason,
                        RequestId("req-restore-missing"),
                        null,
                    ),
                )
            assertEquals(DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE, missing.message)
            assertTrue(restorePort.calls.isEmpty())

            val accepted = gateway.restoreTransaction(restoreTransactionId, reason, RequestId("req-restore-match"), baseSnapshot)
            assertIs<DarkVoidResult.Rejected>(accepted)
            assertEquals(1, restorePort.calls.size)
        }
}
