package com.unifiedledger.ui

import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportSessionSelectionRecord
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportRefundOptionsResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportPersistenceAndShareTest : DarkImportTestSupport() {
    @Test
    fun gatewayRestoresAndPersistsDraftsSelectionAndMappingThroughLedgerPorts() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-persist", counterparty = "持久化商户", accountLinkKey = "/")
            world.readPort.rows = listOf(pendingRow)
            val fundingKey =
                requireNotNull(
                    importMappingSemanticKey(
                        pendingRow,
                        ImportMappingDimension.FUNDING_ACCOUNT,
                    ),
                )
            world.mappingPort.recordMapping(
                ledgerId,
                ImportMappingRecord(
                    dimension = ImportMappingDimension.FUNDING_ACCOUNT,
                    semanticKey = fundingKey,
                    accountId = bankId,
                    updatedAt = "2026-12-17T04:00:00Z",
                ),
            )
            world.decisionDraftPort.stored[pendingRow.candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = pendingRow.candidateId,
                    input =
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                            categoryId = snackLeafId,
                            fundingAccountId = cashId,
                        ),
                    revision = 1L,
                    updatedAt = "2026-12-17T04:00:00Z",
                )
            world.selectionPort.records[Triple(ledgerId, pendingRow.sourceInputRef, 1)] =
                ImportSessionSelectionRecord(defaultSelected = true, overrideSelected = false)

            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val item = loaded.session.items.single { it.candidateId == pendingRow.candidateId }
            // The import_mapping port supplies the remembered funding account during preview prefill.
            assertEquals(bankId, item.defaultDecision.fundingAccountId)

            val restoredDrafts = world.gateway.loadSavedDecisionDrafts("sess", listOf(item))
            val restored = restoredDrafts.getValue(pendingRow.candidateId)
            assertEquals(snackLeafId, restored.categoryId)
            assertEquals(cashId, restored.fundingAccountId)

            val overrides = world.gateway.loadSessionSelectionOverrides("sess", listOf(item))
            assertEquals(false, overrides[pendingRow.candidateId])

            assertTrue(
                world.gateway.saveDecisionDraft(
                    item,
                    DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = bankId),
                ),
            )
            val persisted = world.decisionDraftPort.stored.getValue(pendingRow.candidateId)
            assertEquals(foodLeafId, persisted.input.categoryId)
            assertEquals(bankId, persisted.input.fundingAccountId)

            assertTrue(world.gateway.saveSessionSelectionOverride(item, true))
            assertEquals(
                true,
                world.selectionPort.records
                    .getValue(Triple(ledgerId, pendingRow.sourceInputRef, 1))
                    .overrideSelected,
            )
        }

    @Test
    fun queryRowsForCandidatesMapsOrdinaryFailureToUnavailableAndPropagatesCancellation() {
        val readPort = FakeImportReadPort()
        val query = QueryImportReviewRows(readPort)
        readPort.candidateIdQueryError = IllegalStateException("read failed")
        assertEquals(
            ImportReviewRowsResult.Unavailable,
            query.queryRowsForCandidates(ledgerId, listOf("cand-1")),
        )
        readPort.candidateIdQueryError = CancellationException("cancelled")
        assertFailsWith<CancellationException> {
            query.queryRowsForCandidates(ledgerId, listOf("cand-1"))
        }
    }

    @Test
    fun gatewayMixedPaymentConfirmUsesTargetAccountPrecisionAndBlocksUnknownTarget() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val mixedRow =
                row(
                    id = "cand-mixed-gateway",
                    candidateKind = "mixed_payment",
                    amountMinor = 100L,
                    counterparty = "混合支付",
                    accountLinkKey = "wechat",
                    currencyPrecision = 1,
                )
            world.readPort.rows = listOf(mixedRow)
            val decision =
                DarkImportConfirmDecision(
                    categoryId = foodLeafId,
                    assetAccountId = cashId,
                    creditLiabilityAccountId = bankId,
                    assetLegAmountText = "4",
                    creditLegAmountText = "6",
                )
            val accepted = assertIs<DarkImportConfirmResult.Accepted>(world.gateway.confirmCandidate(mixedRow.candidateId, decision))
            assertEquals("req-1", accepted.receipt.requestId.value)
            val fields =
                assertIs<ImportConfirmDecisionFields.MixedPaymentFlow>(
                    world.confirmCommit.calls
                        .single()
                        .second.confirmDecisionFields,
                )
            assertEquals(400L, fields.assetLegMinor)
            assertEquals(600L, fields.creditLegMinor)

            val unknownTargetWorld = newWorld()
            seedCatalogSnapshot(unknownTargetWorld)
            val row2 =
                row(
                    id = "cand-mixed-no-precision",
                    candidateKind = "mixed_payment",
                    amountMinor = 100L,
                    counterparty = "混合支付",
                    accountLinkKey = "wechat",
                    currencyPrecision = 1,
                )
            unknownTargetWorld.readPort.rows = listOf(row2)
            val rejected =
                assertIs<DarkImportConfirmResult.Rejected>(
                    unknownTargetWorld.gateway.confirmCandidate(
                        row2.candidateId,
                        decision.copy(assetAccountId = AccountId("missing-asset")),
                    ),
                )
            assertTrue(rejected.message.contains("精度"))
            assertTrue(unknownTargetWorld.confirmCommit.calls.isEmpty())
        }

    @Test
    fun decisionDraftRevisionConflictIsReportedWithoutOverwritingTheNewerDraft() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-draft-conflict", counterparty = "草稿冲突", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            val initialInput =
                ImportDecisionDraftInput(
                    shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                    categoryId = foodLeafId,
                    fundingAccountId = cashId,
                )
            world.decisionDraftPort.stored[pendingRow.candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = pendingRow.candidateId,
                    input = initialInput,
                    revision = 1L,
                    updatedAt = "2026-12-17T04:00:00Z",
                )
            val externalInput =
                ImportDecisionDraftInput(
                    shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                    categoryId = snackLeafId,
                    fundingAccountId = bankId,
                )
            var injected = false
            world.decisionDraftPort.beforeSave = { candidateId, _, _ ->
                if (!injected && candidateId == pendingRow.candidateId) {
                    injected = true
                    world.decisionDraftPort.stored[candidateId] =
                        com.unifiedledger.application.ImportDecisionDraft(
                            candidateId = candidateId,
                            input = externalInput,
                            revision = 2L,
                            updatedAt = "2026-12-17T05:00:00Z",
                        )
                }
            }
            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val item = loaded.session.items.single { it.candidateId == pendingRow.candidateId }
            val saved =
                world.gateway.saveDecisionDraft(
                    item,
                    DarkImportConfirmDecision(categoryId = otherLeafId, fundingAccountId = cashId),
                )
            assertFalse(saved)
            val stored = world.decisionDraftPort.stored.getValue(pendingRow.candidateId)
            assertEquals(2L, stored.revision)
            assertEquals(snackLeafId, stored.input.categoryId)
            assertEquals(bankId, stored.input.fundingAccountId)
        }

    @Test
    fun gatewayTakesAndReleasesShareSourceAndDistinguishesRefundReadFailureFromEmpty() =
        runBlocking {
            val sharePort = FakeShareImportSourcePort()
            val world = newWorld(shareImportSource = sharePort)
            val file =
                PickedImportFile(
                    displayName = "分享账单.xlsx",
                    sizeBytes = 3L,
                    readBoundedBytes = { BoundedFileRead.Bytes(byteArrayOf(1, 2, 3)) },
                )
            sharePort.retained["delivery-share"] = file
            val taken = assertNotNull(world.gateway.takeSharedImportFile("delivery-share"))
            assertEquals("分享账单.xlsx", taken.displayName)
            assertNull(world.gateway.takeSharedImportFile("delivery-share"))
            world.gateway.releaseSharedImport("delivery-abandoned")
            assertTrue("delivery-abandoned" in sharePort.released)

            val unavailableWorld =
                newWorld(
                    manualRefundRead =
                        object : com.unifiedledger.application.ManualRefundCandidatesReadPort {
                            override fun readPage(
                                ledgerId: LedgerId,
                                pageSize: Int,
                                pageOffset: Int,
                            ): com.unifiedledger.application.ManualRefundCandidatesResult = com.unifiedledger.application.ManualRefundCandidatesResult.Unavailable
                        },
                )
            assertIs<DarkImportRefundOptionsResult.Unavailable>(unavailableWorld.gateway.loadRefundOriginalOptionsResult())

            val emptyWorld =
                newWorld(
                    manualRefundRead =
                        object : com.unifiedledger.application.ManualRefundCandidatesReadPort {
                            override fun readPage(
                                ledgerId: LedgerId,
                                pageSize: Int,
                                pageOffset: Int,
                            ): com.unifiedledger.application.ManualRefundCandidatesResult =
                                com.unifiedledger.application.ManualRefundCandidatesResult.Loaded(
                                    candidates = emptyList(),
                                    hasMore = false,
                                )
                        },
                )
            val loaded = assertIs<DarkImportRefundOptionsResult.Loaded>(emptyWorld.gateway.loadRefundOriginalOptionsResult())
            assertTrue(loaded.options.isEmpty())
        }

    @Test
    fun mixedPaymentDraftSaveRestoreUsesTargetPrecisionAndKeepsLegacySourceDrafts(): Unit =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val mixedRow =
                row(
                    id = "cand-mixed-draft",
                    candidateKind = "mixed_payment",
                    amountMinor = 100L,
                    counterparty = "混合支付",
                    accountLinkKey = "wechat",
                    currencyPrecision = 1,
                )
            world.readPort.rows = listOf(mixedRow)
            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val item = loaded.session.items.single { it.candidateId == mixedRow.candidateId }
            val decision =
                DarkImportConfirmDecision(
                    categoryId = foodLeafId,
                    assetAccountId = cashId,
                    creditLiabilityAccountId = bankId,
                    assetLegAmountText = "4.05",
                    creditLegAmountText = "5.95",
                )
            assertTrue(world.gateway.saveDecisionDraft(item, decision))
            val stored =
                world.decisionDraftPort.stored
                    .getValue(mixedRow.candidateId)
                    .input
            assertEquals(ImportDecisionDraftShape.MIXED_PAYMENT, stored.shape)
            assertEquals(405L, stored.assetLegMinor)
            assertEquals(595L, stored.creditLegMinor)

            val restored = world.gateway.loadSavedDecisionDrafts("sess", listOf(item))
            val restoredMixed = restored.getValue(mixedRow.candidateId)
            assertEquals("4.05", restoredMixed.assetLegAmountText)
            assertEquals("5.95", restoredMixed.creditLegAmountText)
            assertEquals(405L, restoredMixed.assetLegMinor)
            assertEquals(595L, restoredMixed.creditLegMinor)

            // A leg that cannot be represented losslessly is refused rather than reported saved.
            assertFalse(
                world.gateway.saveDecisionDraft(
                    item,
                    decision.copy(assetLegAmountText = "4.055", creditLegAmountText = "5.945"),
                ),
            )
            assertEquals(
                405L,
                world.decisionDraftPort.stored
                    .getValue(mixedRow.candidateId)
                    .input.assetLegMinor,
            )

            // Legacy untagged cross-precision drafts are ambiguous and stay unparsed instead of
            // being guessed from the sum (which could silently rescale 0.40/0.60 to 4.0/6.0).
            world.decisionDraftPort.stored[mixedRow.candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = mixedRow.candidateId,
                    input =
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.MIXED_PAYMENT,
                            categoryId = foodLeafId,
                            assetAccountId = cashId,
                            creditLiabilityAccountId = bankId,
                            assetLegMinor = 40L,
                            creditLegMinor = 60L,
                            explicitConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    revision = 2L,
                    updatedAt = "2026-12-17T04:00:00Z",
                )
            val legacyRestored = world.gateway.loadSavedDecisionDrafts("sess", listOf(item)).getValue(mixedRow.candidateId)
            assertEquals("", legacyRestored.assetLegAmountText)
            assertEquals("", legacyRestored.creditLegAmountText)
            assertNull(legacyRestored.assetLegMinor)
            assertNull(legacyRestored.creditLegMinor)

            // Counterexample: source 10.0 (prec 1), target prec 2, partial 0.40 + 0.60 stores
            // 40 + 60 (sum == source total 100) and must restore at target precision, not as 4.0/6.0.
            val partialDecision =
                decision.copy(
                    assetLegAmountText = "0.40",
                    creditLegAmountText = "0.60",
                )
            assertTrue(world.gateway.saveDecisionDraft(item, partialDecision))
            val partialStored =
                world.decisionDraftPort.stored
                    .getValue(mixedRow.candidateId)
                    .input
            assertEquals(40L, partialStored.assetLegMinor)
            assertEquals(60L, partialStored.creditLegMinor)
            assertTrue(partialStored.explicitConfirmedAt?.startsWith("ULMP1:2:") == true)
            val partialRestored = world.gateway.loadSavedDecisionDrafts("sess", listOf(item)).getValue(mixedRow.candidateId)
            assertEquals("0.40", partialRestored.assetLegAmountText)
            assertEquals("0.60", partialRestored.creditLegAmountText)
            assertEquals(40L, partialRestored.assetLegMinor)
            assertEquals(60L, partialRestored.creditLegMinor)
        }

    @Test
    fun releaseSharedImportPropagatesCancellationException() {
        val port =
            object : ShareImportSourcePort {
                override fun take(deliveryId: String): PickedImportFile? = null

                override fun release(deliveryId: String): Unit = throw CancellationException("release cancelled")
            }
        val world = newWorld(shareImportSource = port)
        assertFailsWith<CancellationException> {
            world.gateway.releaseSharedImport("delivery-cancel")
        }
    }
}
