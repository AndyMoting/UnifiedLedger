package com.unifiedledger.ui

import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.darkImportFormatsEmptyHint
import com.unifiedledger.ui.shell.darkImportRejectedDisclosureLabel
import com.unifiedledger.ui.shell.darkImportRejectedRecordCount
import com.unifiedledger.ui.shell.darkImportRejectedRecordLines
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkMineIntakeTest : DarkMineTestFixtures() {
    @Test
    fun pickingAFileImportsAndShowsPendingCandidates() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item(defaultDecision = DarkImportConfirmDecision())
            gateway.pendingResult = pendingPage(pendingItem)
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }

            controller.load()
            assertEquals(gateway.formats, controller.formats)
            assertEquals(format, controller.selectedFormatId)
            assertEquals(listOf(pendingItem), controller.pendingItems)
            assertEquals(
                listOf(accountId, AccountId("account-wechat"), AccountId("account-credit")),
                controller.accounts.map { it.accountId },
            )
            assertEquals(listOf(categoryId, CategoryId("category-other")), controller.expenseCategories.map { it.categoryId })
            assertEquals(0, confirmSuccessCount)
            assertEquals(1, controller.pendingItems.single().sessionRecordOrdinal)

            assertTrue(controller.beginPick(format))
            assertEquals(listOf(format), gateway.launchedFormats)
            assertEquals(format, controller.activePickFormatId)

            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(format, gateway.intakeCalls.single().first)
            assertEquals(
                "微信账单.xlsx",
                gateway.intakeCalls
                    .single()
                    .second.displayName,
            )
            assertNull(controller.activePickFormatId)
            assertTrue(controller.intakeSummaryLines.isNotEmpty())
            assertEquals(sessionInputRef, gateway.pendingRequests.last().first)
            assertEquals(listOf(pendingItem), controller.pendingItems)
            assertFalse(controller.importing)
        }

    @Test
    fun pickResultListenerCanBeUnsubscribed() {
        val gateway = DarkMineScriptedImportGateway()
        var received: ImportFilePickResult? = null
        val unbind = gateway.subscribePickResults { received = it }
        gateway.listener?.invoke(ImportFilePickResult.Cancelled)
        assertEquals(ImportFilePickResult.Cancelled, received)
        unbind()
        assertNull(gateway.listener)
        assertEquals(1, gateway.unsubscribed)
    }

    @Test
    fun formatsEmptyHintShowsLoadingBeforeLoadAndEmptyAfterLoad() =
        runBlocking {
            val controller = DarkMineController(gateway = null)
            assertFalse(controller.formatsLoaded)
            assertEquals("正在加载账单格式…", darkImportFormatsEmptyHint(controller.formatsLoaded))

            controller.loadFormats()
            assertTrue(controller.formatsLoaded)
            assertTrue(controller.formats.isEmpty())
            assertEquals("当前没有可用的账单格式。", darkImportFormatsEmptyHint(controller.formatsLoaded))
        }

    @Test
    fun shareImportConsumesWithoutSafHandlesMissingDuplicateAndRelease() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            val file = pickedFile()
            gateway.sharedImportFiles["delivery-1"] = file
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            val controller = DarkMineController(gateway)
            controller.load()

            controller.acceptShareDelivery("delivery-1")
            assertTrue(controller.hasPendingShareDelivery)
            assertTrue(controller.consumeShareImport(format))
            assertEquals(listOf("delivery-1"), gateway.takenShareDeliveryIds)
            assertTrue(gateway.launchedFormats.isEmpty())
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(format, gateway.intakeCalls.single().first)
            assertFalse(controller.hasPendingShareDelivery)

            // Duplicate delivery: the one-shot source is gone, so the user is asked to re-share.
            controller.acceptShareDelivery("delivery-1")
            assertFalse(controller.consumeShareImport(format))
            assertEquals(DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE, controller.importMessage)
            assertEquals(1, gateway.intakeCalls.size)

            controller.acceptShareDelivery("delivery-abandoned")
            controller.releasePendingShareDelivery()
            assertTrue("delivery-abandoned" in gateway.releasedShareDeliveryIds)
            assertFalse(controller.hasPendingShareDelivery)
        }

    @Test
    fun shareReplacementReleasesOldDeliveryAndDoubleTapNeverFallsBackToSaf(): Unit =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            gateway.sharedImportFiles["delivery-1"] = pickedFile()
            gateway.takeShareStarted = CompletableDeferred()
            gateway.takeShareGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()

            controller.acceptShareDelivery("delivery-old")
            controller.acceptShareDelivery("delivery-1")
            assertEquals(listOf("delivery-old"), gateway.releasedShareDeliveryIds)
            assertTrue(controller.beginShareImportConsumption())
            assertTrue(controller.importing)
            val first = async { controller.consumeShareImport(format) }
            gateway.takeShareStarted!!.await()
            assertTrue(controller.isImportWorkBusy)
            assertFalse(controller.consumeShareImport(format))
            assertTrue(gateway.launchedFormats.isEmpty())

            gateway.takeShareGate!!.complete(Unit)
            assertTrue(first.await())
            assertEquals(listOf("delivery-1"), gateway.takenShareDeliveryIds)
            assertTrue(gateway.launchedFormats.isEmpty())
            assertFalse(controller.hasPendingShareDelivery)

            // A missing delivery on the share path never implicitly starts SAF.
            val missing = DarkMineController(gateway)
            assertFalse(missing.consumeShareImport(format))
            assertTrue(gateway.launchedFormats.isEmpty())
        }

    @Test
    fun shareDeliveryRetainedUntilTakeCompletesAndUnavailableNeverFallsBack(): Unit =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            gateway.sharedImportFiles["delivery-retained"] = pickedFile()
            gateway.takeShareStarted = CompletableDeferred()
            gateway.takeShareGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()

            controller.acceptShareDelivery("delivery-retained")
            val job = async { controller.consumeShareImport(format) }
            gateway.takeShareStarted!!.await()
            assertTrue(controller.hasPendingShareDelivery)
            assertEquals("delivery-retained", controller.pendingShareIdForUi)
            gateway.takeShareGate!!.complete(Unit)
            assertTrue(job.await())
            assertFalse(controller.hasPendingShareDelivery)

            // Restored delivery whose retained source is gone shows re-share copy and never SAF.
            gateway.takeShareGate = null
            gateway.takeShareStarted = null
            controller.acceptShareDelivery("delivery-gone")
            assertFalse(controller.consumeShareImport(format))
            assertEquals(DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE, controller.importMessage)
            assertFalse(controller.hasPendingShareDelivery)
            assertTrue(gateway.launchedFormats.isEmpty())
        }

    @Test
    fun incomingShareWhileCurrentShareIsClaimedNeverReleasesTheClaimedShare(): Unit =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            gateway.sharedImportFiles["delivery-A"] = pickedFile()
            gateway.takeShareStarted = CompletableDeferred()
            gateway.takeShareGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.acceptShareDelivery("delivery-A")
            assertTrue(controller.beginShareImportConsumption())
            val job = async { controller.consumeShareImport(format) }
            gateway.takeShareStarted!!.await()

            controller.acceptShareDelivery("delivery-B")
            assertFalse("delivery-A" in gateway.releasedShareDeliveryIds)
            assertEquals("delivery-A", controller.pendingShareIdForUi)

            gateway.takeShareGate!!.complete(Unit)
            assertTrue(job.await())
            assertFalse(controller.hasPendingShareDelivery)
            assertFalse("delivery-A" in gateway.releasedShareDeliveryIds)
        }

    @Test
    fun rejectedRecordLinesFilterAndShowDiagnosticCodesThenClearOnSessionReset() =
        runBlocking {
            val records =
                listOf(
                    ImportIntakeRecordSummary(
                        recordOrdinal = 1,
                        disposition = ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                    ),
                    ImportIntakeRecordSummary(
                        recordOrdinal = 2,
                        disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                        diagnosticCode = "ALIPAY_ROW_UNRECOGNIZED",
                        diagnosticSeverity = "error",
                        diagnosticScope = "row",
                        diagnosticFieldRole = "amount",
                    ),
                    ImportIntakeRecordSummary(
                        recordOrdinal = 3,
                        disposition = ImportIntakeRecordDisposition.INTAKE_REJECTED,
                        diagnosticCode = "AMOUNT_MISSING",
                    ),
                )
            val result =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = records, newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            val expectedLines =
                listOf(
                    "第 2 条：单行无法解析（诊断码 ALIPAY_ROW_UNRECOGNIZED）。",
                    "第 3 条：提交前校验未通过（诊断码 AMOUNT_MISSING）。",
                )
            assertEquals(expectedLines, darkImportRejectedRecordLines(result))

            val gateway = DarkMineScriptedImportGateway()
            gateway.intakeResult = result
            gateway.pendingResult = pendingPage(emptyList())
            val controller = DarkMineController(gateway)
            controller.load()
            controller.beginPick(format)
            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))

            assertEquals(expectedLines, controller.intakeRejectedLines)
            assertEquals(2, controller.intakeRejectedCount)
            assertTrue(controller.intakeSummaryLines.any { it.contains("格式未识别 1 条") })
            assertTrue(controller.intakeSummaryLines.any { it.contains("提交前校验未通过 1 条") })

            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            controller.beginPick(format)
            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))

            assertTrue(controller.intakeRejectedLines.isEmpty())
            assertEquals(0, controller.intakeRejectedCount)
        }

    @Test
    fun rejectedRecordLinesCapAtFiftyAndAddOverflowNote() {
        val records =
            (1..55).map { ordinal ->
                ImportIntakeRecordSummary(
                    recordOrdinal = ordinal,
                    disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                    diagnosticCode = "ROW_BAD",
                )
            }
        val result =
            DarkImportIntakeResult.Intaken(
                outcome = ImportFileIntakeOutcome.Accepted(records = records, newCandidateIds = emptyList()),
                sessionInputRef = sessionInputRef,
            )

        val lines = darkImportRejectedRecordLines(result)
        val rejectedCount = darkImportRejectedRecordCount(result)

        assertEquals(51, lines.size)
        assertEquals(55, rejectedCount)
        assertEquals("第 1 条：单行无法解析（诊断码 ROW_BAD）。", lines.first())
        assertEquals("第 50 条：单行无法解析（诊断码 ROW_BAD）。", lines[49])
        assertEquals("其余 5 条见上方计数。", lines.last())
        assertEquals("查看未识别原因（55 条）", darkImportRejectedDisclosureLabel(rejectedCount, expanded = false))
        assertEquals("收起未识别原因（55 条）", darkImportRejectedDisclosureLabel(rejectedCount, expanded = true))
        assertTrue(darkImportRejectedRecordLines(DarkImportIntakeResult.ExceedsLimit(1L)).isEmpty())
        assertTrue(darkImportRejectedRecordLines(DarkImportIntakeResult.Unavailable("x")).isEmpty())
    }
}
