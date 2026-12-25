package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.shell.DarkImportAccountLink
import com.unifiedledger.ui.shell.DarkImportAccountLinkStatus
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineSavedState
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.darkMineSavedStateFromSaveable
import com.unifiedledger.ui.shell.darkMineSavedStateToSaveable
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarkMineSavedStateTest : DarkMineTestFixtures() {
    @Test
    fun savedMineStateRoundTripsThroughSaveableEncodingAndControllerSnapshot() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val defaultAccountId = AccountId("account-default")
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links =
                        listOf(
                            DarkImportAccountLink(
                                accountLinkKey = "wechat",
                                label = "微信零钱",
                                rowCount = 1,
                                mappedAccountId = null,
                                status = DarkImportAccountLinkStatus.MISSING,
                            ),
                        ),
                    accounts =
                        listOf(
                            DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                            DarkImportAccountOption(defaultAccountId, "微信零钱", AccountKind.ASSET, active = true),
                        ),
                    unlinkedRowCount = 2,
                )
            val controller = DarkMineController(gateway)
            controller.load()
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectUnlinkedDefaultAccount(defaultAccountId)
            controller.toggleFilterUnbooked()
            controller.toggleFilterUnlinkedAccounts()
            controller.toggleFilterUnselected()
            controller.toggleFilterOnlyExpenseAndIncome()

            val saved = controller.snapshotForSave()
            assertEquals(DarkMineStep.ACCOUNT_LINK, saved.step)
            assertEquals(sessionInputRef, saved.activeSessionInputRef)
            assertEquals(format.value, saved.activeSessionFormatId)
            assertEquals(defaultAccountId, saved.unlinkedDefaultAccountId)
            assertTrue(saved.filterUnbooked)
            assertTrue(saved.filterUnlinkedAccounts)
            assertTrue(saved.filterUnselected)
            assertFalse(saved.filterOnlyExpenseAndIncome)
            assertEquals(format, saved.selectedFormatId)

            val encoded = darkMineSavedStateToSaveable(saved)
            val decoded = darkMineSavedStateFromSaveable(encoded)
            assertEquals(saved, decoded)
            assertEquals(saved, darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(decoded)))

            val restoredController = DarkMineController(gateway)
            restoredController.applySavedState(decoded)
            assertEquals(decoded.step, restoredController.step)
            assertEquals(decoded.activeSessionInputRef, restoredController.activeSessionInputRef)
            assertEquals(decoded.activeSessionFormatId, restoredController.activeSessionFormatId)
            assertEquals(decoded.unlinkedDefaultAccountId, restoredController.unlinkedDefaultAccountId)
            assertEquals(decoded.filterUnbooked, restoredController.filterUnbooked)
            assertEquals(decoded.filterUnlinkedAccounts, restoredController.filterUnlinkedAccounts)
            assertEquals(decoded.filterUnselected, restoredController.filterUnselected)
            assertEquals(decoded.filterOnlyExpenseAndIncome, restoredController.filterOnlyExpenseAndIncome)
            assertEquals(decoded.selectedFormatId, restoredController.selectedFormatId)

            // Malformed/empty lists fall back safely instead of throwing.
            assertEquals(DarkMineSavedState(), darkMineSavedStateFromSaveable(emptyList()))
        }

    @Test
    fun malformedSavedStateKeepsOnlyExpenseAndIncomeOn() {
        val decoded =
            darkMineSavedStateFromSaveable(
                listOf("ENTRY", "", "", "", "false", "false", "false", "not-a-boolean", ""),
            )
        assertTrue(decoded.filterOnlyExpenseAndIncome)
        val explicitOff =
            darkMineSavedStateFromSaveable(
                listOf("ENTRY", "", "", "", "false", "false", "false", "false", ""),
            )
        assertFalse(explicitOff.filterOnlyExpenseAndIncome)
    }

    @Test
    fun batchRoutePreAppendUnknownPhasePersistsThroughSaveable() {
        val item =
            ImportBatchItem(
                candidateId = candidateId,
                requestId = ImportRequestId("req-route-phase"),
                draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                expectedContentHash = "sha256:candidate-1",
                rowPresentAtAuthorization = true,
                routeRequestId = ImportRequestId("route-phase"),
                unknownPhase = ImportBatchUnknownPhase.ROUTE_PRE_APPEND,
            )
        val state =
            DarkMineSavedState(
                batchUnknownItem = item,
                batchConfirmedAt = "2026-12-17T04:00:00Z",
            )
        val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(state))
        assertEquals(ImportBatchUnknownPhase.ROUTE_PRE_APPEND, decoded.batchUnknownItem?.unknownPhase)
        assertEquals(item, decoded.batchUnknownItem)

        val formal =
            item.copy(
                candidateId = ImportCandidateId("candidate-formal"),
                unknownPhase = ImportBatchUnknownPhase.FORMAL_CONFIRM,
            )
        val decodedFormal =
            darkMineSavedStateFromSaveable(
                darkMineSavedStateToSaveable(DarkMineSavedState(batchUnknownItem = formal)),
            )
        assertEquals(ImportBatchUnknownPhase.FORMAL_CONFIRM, decodedFormal.batchUnknownItem?.unknownPhase)
        assertEquals(formal, decodedFormal.batchUnknownItem)
    }
}
