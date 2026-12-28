package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeTransactionFactory
import com.unifiedledger.application.ConfirmedManualExpenseCommit
import com.unifiedledger.application.ConfirmedManualExpenseCommitIds
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedManualIncomeCommit
import com.unifiedledger.application.ConfirmedManualIncomeCommitIds
import com.unifiedledger.application.ConfirmedManualIncomeCommitPort
import com.unifiedledger.application.ConfirmedManualIncomeIdSource
import com.unifiedledger.application.DEFAULT_EXPENSE_LEAF_ID
import com.unifiedledger.application.DEFAULT_MANAGEABLE_ACCOUNT_ID
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteConfirmedManualIncome
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryKind
import com.unifiedledger.application.QuickEntryOneTapCoordinator
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryOneTapOutcome
import com.unifiedledger.application.QuickEntryOneTapRecheckOutcome
import com.unifiedledger.application.QuickEntryOneTapReserveResult
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.QuickEntryTemplateIssue
import com.unifiedledger.application.QuickEntryTemplatePort
import com.unifiedledger.application.QuickEntryTemplateSaveResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.ResolveManualIncomeCommitStatus
import com.unifiedledger.application.quickEntryOneTapExecutionIssues
import com.unifiedledger.application.toDraft
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseCommand
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseIds
import com.unifiedledger.domain.AssetReceivedOrdinaryIncomeCommand
import com.unifiedledger.domain.AssetReceivedOrdinaryIncomeIds
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.createAssetPaidOrdinaryExpense
import com.unifiedledger.domain.createAssetReceivedOrdinaryIncome
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class B12QuickEntryTemplateAdapterTest {
    @Test
    fun createUpdateListAndDeleteRoundTripTrimsAndGuardsRevision() {
        withAdapter { _, _, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val draft = validDraft().copy(name = "  早餐  ", note = "  豆浆  ")
            val saved =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, draft, "tpl-1", stamp),
                ).template
            assertEquals("早餐", saved.name)
            assertEquals("豆浆", saved.note)
            assertEquals(1L, saved.revision)
            assertEquals(stamp, saved.createdAt)
            assertEquals(QuickEntryExecutionMode.PREFILL, saved.executionMode)
            assertFalse(saved.oneTapAuthorized)
            assertEquals(listOf(saved), adapter.listTemplates(ledgerId))
            assertEquals(saved, adapter.findTemplate(ledgerId, "tpl-1"))
            assertEquals(
                QuickEntryTemplateSaveResult.RevisionConflict,
                adapter.createTemplate(ledgerId, draft, "tpl-1", stamp),
            )
            val earlier =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, draft.copy(name = "零号"), "tpl-0", stamp),
                ).template
            assertEquals(listOf("tpl-0", "tpl-1"), adapter.listTemplates(ledgerId).map { it.templateId })
            val updated =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-1",
                        draft.copy(name = "午餐", amountMinor = 4_200L),
                        expectedRevision = 1L,
                        now = Instant.parse("2026-03-07T02:05:00Z"),
                    ),
                ).template
            assertEquals("午餐", updated.name)
            assertEquals(4_200L, updated.amountMinor)
            assertEquals(2L, updated.revision)
            assertEquals(
                QuickEntryTemplateSaveResult.RevisionConflict,
                adapter.updateTemplate(ledgerId, "tpl-1", draft, expectedRevision = 1L, now = stamp),
            )
            assertEquals(
                QuickEntryTemplateSaveResult.NotFound,
                adapter.updateTemplate(ledgerId, "missing", draft, expectedRevision = 1L, now = stamp),
            )
            assertEquals(
                QuickEntryTemplateSaveResult.Rejected(listOf(QuickEntryTemplateIssue.NAME_REQUIRED)),
                adapter.updateTemplate(ledgerId, "tpl-1", draft.copy(name = "   "), expectedRevision = 2L, now = stamp),
            )
            assertTrue(adapter.deleteTemplate(ledgerId, "tpl-1"))
            assertFalse(adapter.deleteTemplate(ledgerId, "tpl-1"))
            assertNull(adapter.findTemplate(ledgerId, "tpl-1"))
            assertEquals(listOf(earlier), adapter.listTemplates(ledgerId))
        }
    }

    @Test
    fun validationBlocksOneTapForNonOrdinaryAndIncompleteDraftsAndUnavailableTargets() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val oneTap = validDraft().copy(executionMode = QuickEntryExecutionMode.ONE_TAP, oneTapAuthorized = true)
            val transfer =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(
                        ledgerId,
                        oneTap.copy(entryKind = QuickEntryKind.TRANSFER, categoryId = null),
                        "tpl-transfer",
                        stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED in transfer.issues)
            val incomplete =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(ledgerId, oneTap.copy(categoryId = null, amountMinor = null), "tpl-incomplete", stamp),
                )
            assertTrue(QuickEntryTemplateIssue.CATEGORY_REQUIRED in incomplete.issues)
            assertTrue(QuickEntryTemplateIssue.AMOUNT_REQUIRED in incomplete.issues)
            val unauthorized =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(ledgerId, oneTap.copy(oneTapAuthorized = false), "tpl-unauthorized", stamp),
                )
            assertTrue(QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED in unauthorized.issues)
            val mismatch =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(ledgerId, validDraft().copy(currencyCode = "USD"), "tpl-usd", stamp),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH in mismatch.issues)
            assertEquals(0L, templateCount(driver))
            assertIs<QuickEntryTemplateSaveResult.Saved>(
                adapter.createTemplate(ledgerId, validDraft(), "tpl-ok", stamp),
            )
            driver.execute(
                null,
                "UPDATE catalog_account SET active = 0 WHERE ledger_id = '${ledgerId.value}' AND account_id = '$DEFAULT_MANAGEABLE_ACCOUNT_ID'",
                0,
            )
            val disabledAccount =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(ledgerId, validDraft().copy(name = "账户停用"), "tpl-disabled-account", stamp),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in disabledAccount.issues)
            driver.execute(
                null,
                "UPDATE catalog_account SET active = 1 WHERE ledger_id = '${ledgerId.value}' AND account_id = '$DEFAULT_MANAGEABLE_ACCOUNT_ID'",
                0,
            )
            driver.execute(
                null,
                "UPDATE catalog_category SET active = 0 WHERE ledger_id = '${ledgerId.value}' AND category_id = '$DEFAULT_EXPENSE_LEAF_ID'",
                0,
            )
            val disabledCategory =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(ledgerId, validDraft().copy(name = "分类停用"), "tpl-disabled-category", stamp),
                )
            assertTrue(QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE in disabledCategory.issues)
            assertEquals(1L, templateCount(driver))
        }
    }

    @Test
    fun ledgerIsolationHidesTemplatesAndIntents() {
        withAdapter { _, _, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            assertIs<QuickEntryTemplateSaveResult.Saved>(adapter.createTemplate(ledgerId, validDraft(), "tpl-1", stamp))
            val other = LedgerId("ledger-other")
            assertTrue(adapter.listTemplates(other).isEmpty())
            assertNull(adapter.findTemplate(other, "tpl-1"))
            assertEquals(
                QuickEntryTemplateSaveResult.NotFound,
                adapter.updateTemplate(other, "tpl-1", validDraft(), expectedRevision = 1L, now = stamp),
            )
            assertFalse(adapter.deleteTemplate(other, "tpl-1"))
            assertTrue(adapter.listUnresolvedOneTapIntents(other).isEmpty())
            assertNull(adapter.findOneTapIntent(other, "intent-1"))
            assertNull(adapter.findOneTapIntentByRequest(other, RequestId("request-1")))
            assertNull(
                adapter.updateOneTapIntentState(
                    other,
                    "intent-1",
                    QuickEntryOneTapIntentState.COMMITTED,
                    null,
                    stamp,
                ),
            )
            assertNotNull(adapter.findTemplate(ledgerId, "tpl-1"))
        }
    }

    @Test
    fun deletingTemplatePreservesIntentHistoryAndReserveReplaysOrConflicts() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val intent = validIntent()
            val reserved = assertIs<QuickEntryOneTapReserveResult.Reserved>(adapter.reserveOneTapIntent(intent, template.revision))
            assertEquals(intent, reserved.intent)
            assertEquals(QuickEntryOneTapReserveResult.Replayed(intent), adapter.reserveOneTapIntent(intent, template.revision))
            val conflict =
                assertIs<QuickEntryOneTapReserveResult.Conflict>(
                    adapter.reserveOneTapIntent(intent.copy(amountMinor = 9_999L), template.revision),
                )
            assertEquals(intent, conflict.existing)
            val idConflict =
                assertIs<QuickEntryOneTapReserveResult.Conflict>(
                    adapter.reserveOneTapIntent(intent.copy(intentId = "intent-collision"), template.revision),
                )
            assertEquals(intent, idConflict.existing)
            assertEquals(1L, intentCount(driver))
            assertEquals(intent, adapter.findOneTapIntent(ledgerId, intent.intentId))
            assertEquals(intent, adapter.findOneTapIntentByRequest(ledgerId, intent.requestId))
            assertEquals(listOf(intent), adapter.listUnresolvedOneTapIntents(ledgerId))
            assertEquals(intent, adapter.findUnresolvedOneTapIntentForTemplate(ledgerId, template.templateId))
            val unknown =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        intent.intentId,
                        QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        null,
                        Instant.parse("2026-03-07T03:00:00Z"),
                    ),
                )
            assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, unknown.state)
            database.ledgerQueries.insertTransaction("tx-commit", ledgerId.value, "EXPENSE")
            val committed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        intent.intentId,
                        QuickEntryOneTapIntentState.COMMITTED,
                        TransactionId("tx-commit"),
                        Instant.parse("2026-03-07T03:05:00Z"),
                    ),
                )
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, committed.state)
            assertEquals(TransactionId("tx-commit"), committed.resultingTransactionId)
            assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
            assertNull(
                adapter.updateOneTapIntentState(
                    ledgerId,
                    "intent-missing",
                    QuickEntryOneTapIntentState.COMMITTED,
                    null,
                    stamp,
                ),
            )
            assertTrue(adapter.deleteTemplate(ledgerId, template.templateId))
            assertNull(adapter.findTemplate(ledgerId, template.templateId))
            assertEquals(committed, adapter.findOneTapIntent(ledgerId, intent.intentId))
            assertEquals(1L, intentCount(driver))
        }
    }

    @Test
    fun invalidIntentReservationIsRejectedWithoutWriting() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val invalidAmount =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(
                    adapter.reserveOneTapIntent(validIntent(amountMinor = 0L), template.revision),
                )
            assertTrue(QuickEntryTemplateIssue.AMOUNT_INVALID in invalidAmount.issues)
            driver.execute(
                null,
                "UPDATE catalog_account SET active = 0 WHERE ledger_id = '${ledgerId.value}' AND account_id = '$DEFAULT_MANAGEABLE_ACCOUNT_ID'",
                0,
            )
            val disabledAccount =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(adapter.reserveOneTapIntent(validIntent(), template.revision))
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in disabledAccount.issues)
            assertEquals(0L, intentCount(driver))
            assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
        }
    }

    @Test
    fun staleTemplateReservationIsRejectedForChangedMissingDisabledAndRevokedTemplates() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val original =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val revised =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-1",
                        oneTapDraft().copy(name = "新早餐"),
                        expectedRevision = original.revision,
                        now = Instant.parse("2026-03-07T02:05:00Z"),
                    ),
                ).template
            assertEquals(2L, revised.revision)
            val stale =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(
                    adapter.reserveOneTapIntent(validIntent(), original.revision),
                )
            assertTrue(QuickEntryTemplateIssue.TEMPLATE_CHANGED in stale.issues)
            assertEquals(0L, intentCount(driver))

            val missing =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-missing", requestId = "request-missing", templateId = "tpl-missing"),
                        1L,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.TEMPLATE_NOT_FOUND in missing.issues)

            val current = assertIs<QuickEntryOneTapReserveResult.Reserved>(adapter.reserveOneTapIntent(validIntent(), revised.revision))
            assertEquals("tpl-1", current.intent.templateId)

            val disabledOriginal =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-disabled", stamp),
                ).template
            val disabled =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disabled",
                        oneTapDraft().copy(enabled = false),
                        expectedRevision = disabledOriginal.revision,
                        now = stamp,
                    ),
                ).template
            assertFalse(disabled.enabled)
            val disabledResult =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-disabled", requestId = "request-disabled", templateId = "tpl-disabled"),
                        disabled.revision,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.TEMPLATE_DISABLED in disabledResult.issues)

            val revokedOriginal =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-revoked", stamp),
                ).template
            val revoked =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-revoked",
                        oneTapDraft().copy(executionMode = QuickEntryExecutionMode.PREFILL, oneTapAuthorized = false),
                        expectedRevision = revokedOriginal.revision,
                        now = stamp,
                    ),
                ).template
            assertEquals(QuickEntryExecutionMode.PREFILL, revoked.executionMode)
            val revokedResult =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-revoked", requestId = "request-revoked", templateId = "tpl-revoked"),
                        revoked.revision,
                    ),
                )
            assertTrue(
                QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED in revokedResult.issues ||
                    QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED in revokedResult.issues,
            )

            val deletedOriginal =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-deleted", stamp),
                ).template
            assertTrue(adapter.deleteTemplate(ledgerId, "tpl-deleted"))
            val deletedResult =
                assertIs<QuickEntryOneTapReserveResult.Rejected>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-deleted", requestId = "request-deleted", templateId = "tpl-deleted"),
                        deletedOriginal.revision,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.TEMPLATE_NOT_FOUND in deletedResult.issues)
        }
    }

    @Test
    fun unresolvedIntentBlocksSecondReservationForTheSameTemplate() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val first = assertIs<QuickEntryOneTapReserveResult.Reserved>(adapter.reserveOneTapIntent(validIntent(), template.revision))
            val second =
                assertIs<QuickEntryOneTapReserveResult.BlockedByUnresolvedIntent>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-2", requestId = "request-2"),
                        template.revision,
                    ),
                )
            assertEquals(first.intent, second.intent)
            assertEquals(1L, intentCount(driver))
            assertEquals(listOf(first.intent), adapter.listUnresolvedOneTapIntents(ledgerId))
        }
    }

    @Test
    fun restrictiveUpdatesStillSucceedAfterTheirReferencedTargetBecomesInactive() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val disabledOriginal =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-disable", stamp),
                ).template
            val revokedOriginal =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-revoke", stamp),
                ).template
            driver.execute(
                null,
                "UPDATE catalog_account SET active = 0 WHERE ledger_id = '${ledgerId.value}' AND account_id = '$DEFAULT_MANAGEABLE_ACCOUNT_ID'",
                0,
            )
            val disabled =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable",
                        disabledOriginal.toDraft().copy(enabled = false),
                        expectedRevision = disabledOriginal.revision,
                        now = stamp,
                    ),
                ).template
            assertFalse(disabled.enabled)
            val revoked =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-revoke",
                        revokedOriginal.toDraft().copy(executionMode = QuickEntryExecutionMode.PREFILL, oneTapAuthorized = false),
                        expectedRevision = revokedOriginal.revision,
                        now = stamp,
                    ),
                ).template
            assertEquals(QuickEntryExecutionMode.PREFILL, revoked.executionMode)
            val blocked =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable",
                        disabledOriginal.toDraft().copy(name = "改不了"),
                        expectedRevision = disabled.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in blocked.issues)
        }
    }

    @Test
    fun restrictiveUpdateExceptionDoesNotRelaxPayloadValidation() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val original =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-disable-payload", stamp),
                ).template
            val prefillOriginal =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, validDraft(), "tpl-disable-authorize", stamp),
                ).template
            driver.execute(
                null,
                "UPDATE catalog_account SET active = 0 WHERE ledger_id = '${ledgerId.value}' AND account_id = '$DEFAULT_MANAGEABLE_ACCOUNT_ID'",
                0,
            )
            val blocked =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable-payload",
                        original.toDraft().copy(enabled = false, name = "改不了"),
                        expectedRevision = original.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in blocked.issues)
            val amountBlocked =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable-payload",
                        original.toDraft().copy(enabled = false, amountMinor = 4_200L),
                        expectedRevision = original.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in amountBlocked.issues)
            val authorizationExpanded =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable-authorize",
                        prefillOriginal.toDraft().copy(
                            enabled = false,
                            executionMode = QuickEntryExecutionMode.ONE_TAP,
                            oneTapAuthorized = true,
                        ),
                        expectedRevision = prefillOriginal.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in authorizationExpanded.issues)
            val stillEnabled = assertNotNull(adapter.findTemplate(ledgerId, "tpl-disable-payload"))
            assertTrue(stillEnabled.enabled)
            val disabled =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable-payload",
                        original.toDraft().copy(enabled = false),
                        expectedRevision = original.revision,
                        now = stamp,
                    ),
                ).template
            assertFalse(disabled.enabled)
            val reenableExpanded =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-disable-payload",
                        disabled.toDraft().copy(
                            enabled = true,
                            executionMode = QuickEntryExecutionMode.PREFILL,
                            oneTapAuthorized = false,
                        ),
                        expectedRevision = disabled.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE in reenableExpanded.issues)
        }
    }

    @Test
    fun templateNoteValidationUsesEntryNoteContractForSaveUpdateAndOneTapExecution() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val note200 = "长".repeat(200)
            val saved =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, validDraft().copy(note = note200), "tpl-note", stamp),
                ).template
            assertEquals(note200, saved.note)
            val createRejected =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.createTemplate(ledgerId, validDraft().copy(note = "长".repeat(201)), "tpl-note-too-long", stamp),
                )
            assertTrue(QuickEntryTemplateIssue.NOTE_TOO_LONG in createRejected.issues)
            val updated =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-note",
                        validDraft().copy(note = "a".repeat(150)),
                        expectedRevision = saved.revision,
                        now = stamp,
                    ),
                ).template
            assertEquals("a".repeat(150), updated.note)
            val updateRejected =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-note",
                        validDraft().copy(note = "长".repeat(201)),
                        expectedRevision = updated.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.NOTE_TOO_LONG in updateRejected.issues)
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val oneTap =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft().copy(note = note200), "tpl-note-one-tap", stamp),
                ).template
            assertTrue(quickEntryOneTapExecutionIssues(ledgerId, oneTap, catalog).isEmpty())
            assertTrue(
                QuickEntryTemplateIssue.NOTE_TOO_LONG in
                    quickEntryOneTapExecutionIssues(ledgerId, oneTap.copy(note = "长".repeat(201)), catalog),
            )
        }
    }

    @Test
    fun terminalOneTapIntentStatesCannotBeOverwrittenByLateStateUpdates() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val reserved =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(validIntent(intentId = "intent-terminal", requestId = "request-terminal"), template.revision),
                ).intent
            database.ledgerQueries.insertTransaction("tx-terminal", ledgerId.value, "EXPENSE")
            val committed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved.intentId,
                        QuickEntryOneTapIntentState.COMMITTED,
                        TransactionId("tx-terminal"),
                        Instant.parse("2026-03-07T03:05:00Z"),
                    ),
                )
            val lateUnknown =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved.intentId,
                        QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        null,
                        Instant.parse("2026-03-07T03:10:00Z"),
                    ),
                )
            assertEquals(committed, lateUnknown)
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, lateUnknown.state)
            assertEquals(TransactionId("tx-terminal"), lateUnknown.resultingTransactionId)
            val latePending =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved.intentId,
                        QuickEntryOneTapIntentState.PENDING_DISPATCH,
                        null,
                        Instant.parse("2026-03-07T03:15:00Z"),
                    ),
                )
            assertEquals(committed, latePending)
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, adapter.findOneTapIntent(ledgerId, reserved.intentId)?.state)

            val template2 =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-2", stamp),
                ).template
            val reserved2 =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(validIntent(intentId = "intent-failed", requestId = "request-failed", templateId = "tpl-2"), template2.revision),
                ).intent
            val failed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved2.intentId,
                        QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        null,
                        Instant.parse("2026-03-07T03:05:00Z"),
                    ),
                )
            val lateFailed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved2.intentId,
                        QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        TransactionId("tx-terminal"),
                        Instant.parse("2026-03-07T03:10:00Z"),
                    ),
                )
            assertEquals(failed, lateFailed)
            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, lateFailed.state)
        }
    }

    @Test
    fun failedDefiniteIntentRecheckIsClassifiedTerminalNotUnresolved() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val reserved =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(validIntent(intentId = "intent-failed-recheck", requestId = "request-failed-recheck"), template.revision),
                ).intent
            val failed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved.intentId,
                        QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        null,
                        Instant.parse("2026-03-07T03:05:00Z"),
                    ),
                )
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("terminal recheck must not dispatch") },
                            idSource = ConfirmedManualExpenseIdSource { error("terminal recheck must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("terminal recheck must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:10:00Z") },
                    nextIntentId = { error("terminal recheck must not mint an intent id") },
                    nextRequestId = { error("terminal recheck must not mint a request id") },
                )
            val outcome = coordinator.recheck(ledgerId, failed, catalog)
            val terminal = assertIs<QuickEntryOneTapRecheckOutcome.FailedDefinite>(outcome)
            assertEquals(failed.intentId, terminal.intent.intentId)
            assertFalse(outcome is QuickEntryOneTapRecheckOutcome.Unresolved)
        }
    }

    @Test
    fun failedDefiniteIntentRecoveryIsClassifiedTerminalNotUnavailable() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val reserved =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-failed-recovery", requestId = "request-failed-recovery"),
                        template.revision,
                    ),
                ).intent
            val failed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        reserved.intentId,
                        QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        null,
                        Instant.parse("2026-03-07T03:05:00Z"),
                    ),
                )
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("terminal recovery must not dispatch") },
                            idSource = ConfirmedManualExpenseIdSource { error("terminal recovery must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("terminal recovery must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:10:00Z") },
                    nextIntentId = { error("terminal recovery must not mint an intent id") },
                    nextRequestId = { error("terminal recovery must not mint a request id") },
                )
            val byState = coordinator.recoverPending(ledgerId, failed, catalog)
            val terminalByState = assertIs<QuickEntryOneTapOutcome.FailedDefinite>(byState)
            assertEquals(failed.intentId, terminalByState.intent.intentId)
            assertFalse(byState is QuickEntryOneTapOutcome.Failed)

            val byFreshState = coordinator.recoverPending(ledgerId, reserved, catalog)
            val terminalByFreshState = assertIs<QuickEntryOneTapOutcome.FailedDefinite>(byFreshState)
            assertEquals(failed.intentId, terminalByFreshState.intent.intentId)
            assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
        }
    }

    @Test
    fun lateFailedDefiniteStateUpdatesReturnTerminalOutcomeFromAllCoordinatorBranches() {
        // markCommitted: a concurrent update persists FAILED_DEFINITE before our COMMITTED write returns.
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-late-commit", stamp),
                ).template
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = racingTemplatePort(adapter),
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort =
                                ConfirmedManualExpenseCommitPort { _, _, _, _ ->
                                    ConfirmedManualExpenseResult.Created(
                                        ConfirmedExpenseReceipt(
                                            ConfirmationId("confirmation-late-commit"),
                                            TransactionId("tx-late-commit"),
                                        ),
                                    )
                                },
                            idSource = ConfirmedManualExpenseIdSource { error("late commit race must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("late commit race must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                    nextIntentId = { "intent-late-commit" },
                    nextRequestId = { RequestId("request-late-commit") },
                )
            val outcome = coordinator.execute(ledgerId, template, catalog)
            val terminal = assertIs<QuickEntryOneTapOutcome.FailedDefinite>(outcome)
            assertEquals("intent-late-commit", terminal.intent.intentId)
            assertEquals(
                QuickEntryOneTapIntentState.FAILED_DEFINITE,
                adapter.findOneTapIntent(ledgerId, "intent-late-commit")?.state,
            )
        }

        // markUnknown: an exception path's UNKNOWN_COMMIT write observes a concurrently persisted FAILED_DEFINITE.
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-late-unknown", stamp),
                ).template
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = racingTemplatePort(adapter),
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> throw IllegalStateException("simulated lost response") },
                            idSource = ConfirmedManualExpenseIdSource { error("late unknown race must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("late unknown race must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                    nextIntentId = { "intent-late-unknown" },
                    nextRequestId = { RequestId("request-late-unknown") },
                )
            val outcome = coordinator.execute(ledgerId, template, catalog)
            val terminal = assertIs<QuickEntryOneTapOutcome.FailedDefinite>(outcome)
            assertEquals("intent-late-unknown", terminal.intent.intentId)
            assertEquals(
                QuickEntryOneTapIntentState.FAILED_DEFINITE,
                adapter.findOneTapIntent(ledgerId, "intent-late-unknown")?.state,
            )
        }

        // markCommittedFromRecheck: a matching recheck receipt's COMMITTED write observes a concurrent FAILED_DEFINITE.
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-late-recheck", stamp),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(
                        validIntent(
                            intentId = "intent-late-recheck",
                            requestId = "request-late-recheck",
                            templateId = "tpl-late-recheck",
                        ),
                        template.revision,
                    ),
                ).intent
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val currency = assertNotNull(catalog.accounts.firstOrNull { it.id == pending.accountId }).currency
            val receipt = ConfirmedExpenseReceipt(ConfirmationId("confirmation-late-recheck"), TransactionId("tx-late-recheck"))
            val record =
                ManualExpenseCommitRecord(
                    ledgerId = ledgerId,
                    requestId = pending.requestId,
                    snapshot =
                        ManualExpenseRequestSnapshot(
                            ledgerId = ledgerId,
                            amount = Money.ofMinor(pending.amountMinor, currency),
                            categoryId = pending.categoryId,
                            paymentAccountId = pending.accountId,
                            occurredAt = pending.occurredAt,
                            note = pending.note.orEmpty(),
                        ),
                    receipt = receipt,
                    currentVersionId = TransactionVersionId("version-late-recheck"),
                )
            val readPort =
                object : LedgerCurrentStateReadPort by SqlDelightLedgerCurrentStateReadAdapter(database) {
                    override fun findManualExpenseByRequest(
                        ledgerId: LedgerId,
                        requestId: RequestId,
                    ): ManualExpenseCommitRecord? = if (ledgerId == pending.ledgerId && requestId == pending.requestId) record else null
                }
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = racingTemplatePort(adapter),
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("recheck must not commit") },
                            idSource = ConfirmedManualExpenseIdSource { error("recheck must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("recheck must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(readPort),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                    nextIntentId = { error("late recheck race must not mint an intent id") },
                    nextRequestId = { error("late recheck race must not mint a request id") },
                )
            val outcome = coordinator.recheck(ledgerId, pending, catalog)
            val terminal = assertIs<QuickEntryOneTapRecheckOutcome.FailedDefinite>(outcome)
            assertEquals("intent-late-recheck", terminal.intent.intentId)
            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, terminal.intent.state)
            assertFalse(outcome is QuickEntryOneTapRecheckOutcome.Unavailable)
            assertEquals(
                QuickEntryOneTapIntentState.FAILED_DEFINITE,
                adapter.findOneTapIntent(ledgerId, "intent-late-recheck")?.state,
            )
        }
    }

    @Test
    fun explicitRecoveryResumesPendingIntentWithOriginalRequestAndFrozenPayload() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(validIntent(intentId = "intent-recover", requestId = "request-recover"), template.revision),
                ).intent
            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, pending.state)
            database.ledgerQueries.insertTransaction("tx-recover", ledgerId.value, "EXPENSE")
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            var commitCalls = 0
            var requestMints = 0
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort =
                                ConfirmedManualExpenseCommitPort { identity, snapshot, _, _ ->
                                    commitCalls += 1
                                    assertEquals("request-recover", identity.requestId.value)
                                    assertEquals(3_580L, snapshot.amount.minorUnits)
                                    assertEquals("豆浆", snapshot.note)
                                    ConfirmedManualExpenseResult.Created(
                                        ConfirmedExpenseReceipt(ConfirmationId("confirmation-recover"), TransactionId("tx-recover")),
                                    )
                                },
                            idSource = ConfirmedManualExpenseIdSource { error("recovery must not mint expense ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("recovery must not build a transaction") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                    nextIntentId = { error("recovery must not mint an intent id") },
                    nextRequestId = {
                        requestMints += 1
                        error("recovery must not mint a request id")
                    },
                )
            val checked = assertIs<QuickEntryOneTapRecheckOutcome.Unresolved>(coordinator.recheck(ledgerId, pending, catalog))
            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, checked.intent.state)
            assertEquals(0, commitCalls)

            val recovered = assertIs<QuickEntryOneTapOutcome.Committed>(coordinator.recoverPending(ledgerId, pending, catalog))
            assertEquals("request-recover", recovered.intent.requestId.value)
            assertEquals("intent-recover", recovered.intent.intentId)
            assertEquals(3_580L, recovered.intent.amountMinor)
            assertEquals("豆浆", recovered.intent.note)
            assertEquals(TransactionId("tx-recover"), recovered.intent.resultingTransactionId)
            assertEquals(1, commitCalls)
            assertEquals(0, requestMints)
            assertEquals(1L, intentCount(driver))
            assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, adapter.findOneTapIntent(ledgerId, pending.intentId)?.state)
        }
    }

    @Test
    fun staleExpectedTemplateRevisionIsRejectedBeforeAnyReservationOrDispatch() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val original =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val revised =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-1",
                        oneTapDraft().copy(amountMinor = 4_200L),
                        expectedRevision = original.revision,
                        now = stamp,
                    ),
                ).template
            assertEquals(2L, revised.revision)
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            var intentMints = 0
            var requestMints = 0
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("stale revision must not dispatch") },
                            idSource =
                                ConfirmedManualExpenseIdSource {
                                    intentMints += 1
                                    error("stale revision must not mint ids")
                                },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("stale revision must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                            idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                        ),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                    nextIntentId = {
                        intentMints += 1
                        "intent-stale"
                    },
                    nextRequestId = {
                        requestMints += 1
                        RequestId("request-stale")
                    },
                )
            val outcome =
                assertIs<QuickEntryOneTapOutcome.NeedsEdit>(
                    coordinator.execute(ledgerId, revised, catalog, expectedTemplateRevision = original.revision),
                )
            assertEquals(listOf(QuickEntryTemplateIssue.TEMPLATE_CHANGED), outcome.issues)
            assertEquals(0, intentMints)
            assertEquals(0, requestMints)
            assertEquals(0L, intentCount(driver))
        }
    }

    @Test
    fun unknownCommitRecheckYieldsExactlyOneTransactionAcrossReopen() {
        val path = Files.createTempFile("b12-one-tap-durability-", ".db")
        try {
            val ledgerId = LedgerId("ledger-b12")
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            var templateId = ""
            var intentId = ""
            var requestId = ""
            JdbcSqliteDriver(urlOf(path), properties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                val database = LedgerDatabase(driver)
                SqlDelightCatalogStore(database, driver).bootstrap(ledgerId, defaultCatalogSeed())
                val catalog = requireNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
                val adapter = SqlDelightQuickEntryTemplateAdapter(database)
                val template =
                    assertIs<QuickEntryTemplateSaveResult.Saved>(
                        adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-b12", stamp),
                    ).template
                templateId = template.templateId
                val realCommitPort = SqlDelightConfirmedManualExpenseCommitPort(database, driver)
                var failAfterCommit = true
                val flakyCommitPort =
                    ConfirmedManualExpenseCommitPort { identity, snapshot, createdAt, create ->
                        val result = realCommitPort.commitOnce(identity, snapshot, createdAt, create)
                        if (failAfterCommit) {
                            failAfterCommit = false
                            throw IllegalStateException("simulated lost response after commit")
                        }
                        result
                    }
                val executeExpense =
                    ExecuteConfirmedManualExpense(
                        commitPort = flakyCommitPort,
                        idSource =
                            ConfirmedManualExpenseIdSource {
                                ConfirmedManualExpenseCommitIds(
                                    ConfirmationId("confirmation-b12"),
                                    AssetPaidOrdinaryExpenseIds(
                                        TransactionId("tx-b12"),
                                        TransactionVersionId("version-b12"),
                                        PostingSetId("set-b12"),
                                        PostingId("posting-b12-expense"),
                                        PostingId("posting-b12-asset"),
                                    ),
                                )
                            },
                        createFormalTransaction =
                            ConfirmedExpenseTransactionFactory { request, commitIds ->
                                when (
                                    val created =
                                        createAssetPaidOrdinaryExpense(
                                            catalog = catalog,
                                            command =
                                                AssetPaidOrdinaryExpenseCommand(
                                                    ledgerId = request.ledgerId,
                                                    amount = request.amount,
                                                    categoryId = request.categoryId,
                                                    paymentAccountId = request.paymentAccountId,
                                                    times = TransactionTimes.collapsed(request.occurredAt),
                                                    note = request.note,
                                                ),
                                            ids = commitIds.expenseIds,
                                        )
                                ) {
                                    is DomainResult.Failure -> created
                                    is DomainResult.Success ->
                                        DomainResult.Success(
                                            ConfirmedManualExpenseCommit(commitIds.confirmationId, created.value),
                                        )
                                }
                            },
                    )
                val unusedIncome =
                    ExecuteConfirmedManualIncome(
                        commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                        idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                        createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                    )
                val readAdapter = SqlDelightLedgerCurrentStateReadAdapter(database)
                var requestMints = 0
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense = executeExpense,
                        confirmedIncome = unusedIncome,
                        resolveExpense = ResolveManualExpenseCommitStatus(readAdapter),
                        resolveIncome = ResolveManualIncomeCommitStatus(readAdapter),
                        clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                        nextIntentId = { "intent-b12" },
                        nextRequestId = {
                            requestMints += 1
                            RequestId("request-b12")
                        },
                    )
                val unknown = assertIs<QuickEntryOneTapOutcome.UnknownCommit>(coordinator.execute(ledgerId, template, catalog))
                assertEquals("request-b12", unknown.intent.requestId.value)
                assertEquals(1, requestMints)
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM manual_expense_request"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt"))
                intentId = unknown.intent.intentId
                requestId = unknown.intent.requestId.value
                assertEquals(
                    QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    assertNotNull(adapter.findOneTapIntent(ledgerId, intentId)).state,
                )
                assertEquals(1, adapter.listUnresolvedOneTapIntents(ledgerId).size)
            }
            var recheckRequestMints = 0
            JdbcSqliteDriver(urlOf(path), properties()).use { reopened ->
                val database = LedgerDatabase(reopened)
                val catalog = requireNotNull(SqlDelightCatalogStore(database, reopened).load(ledgerId)).catalog
                val adapter = SqlDelightQuickEntryTemplateAdapter(database)
                val persisted = assertNotNull(adapter.findOneTapIntent(ledgerId, intentId))
                assertEquals(requestId, persisted.requestId.value)
                assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, persisted.state)
                val readAdapter = SqlDelightLedgerCurrentStateReadAdapter(database)
                val unusedIncome =
                    ExecuteConfirmedManualIncome(
                        commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("income must not run") },
                        idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                        createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                    )
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense =
                            ExecuteConfirmedManualExpense(
                                commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("recheck must not commit") },
                                idSource = ConfirmedManualExpenseIdSource { error("recheck must not mint ids") },
                                createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("recheck must not build transactions") },
                            ),
                        confirmedIncome = unusedIncome,
                        resolveExpense = ResolveManualExpenseCommitStatus(readAdapter),
                        resolveIncome = ResolveManualIncomeCommitStatus(readAdapter),
                        clock = LedgerClock { Instant.parse("2026-03-07T03:10:00Z") },
                        nextIntentId = { error("recheck must not mint an intent id") },
                        nextRequestId = {
                            recheckRequestMints += 1
                            error("recheck must not mint a request id")
                        },
                    )
                val rechecked =
                    assertIs<QuickEntryOneTapRecheckOutcome.Committed>(
                        coordinator.recheck(ledgerId, persisted, catalog),
                    )
                assertEquals(QuickEntryOneTapIntentState.COMMITTED, rechecked.intent.state)
                assertEquals(TransactionId("tx-b12"), rechecked.intent.resultingTransactionId)
                assertEquals(requestId, rechecked.intent.requestId.value)
                assertEquals(0, recheckRequestMints)
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM manual_expense_request"))
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM confirmed_expense_receipt"))
                assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
                assertNull(adapter.findUnresolvedOneTapIntentForTemplate(ledgerId, templateId))
                assertEquals(TransactionId("tx-b12"), adapter.findOneTapIntent(ledgerId, intentId)?.resultingTransactionId)
                val second =
                    assertIs<QuickEntryOneTapRecheckOutcome.Committed>(
                        coordinator.recheck(ledgerId, rechecked.intent, catalog),
                    )
                assertEquals(QuickEntryOneTapIntentState.COMMITTED, second.intent.state)
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM manual_expense_request"))
                assertEquals(0, recheckRequestMints)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    @Test
    fun incomeUnknownCommitRecheckYieldsExactlyOneTransactionAcrossReopen() {
        val path = Files.createTempFile("b12-one-tap-income-durability-", ".db")
        try {
            val ledgerId = LedgerId("ledger-b12")
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            var templateId = ""
            var intentId = ""
            var requestId = ""
            JdbcSqliteDriver(urlOf(path), properties()).use { driver ->
                LedgerDatabase.Schema.create(driver)
                val database = LedgerDatabase(driver)
                SqlDelightCatalogStore(database, driver).bootstrap(ledgerId, incomeCatalogSeed())
                val catalog = requireNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
                val adapter = SqlDelightQuickEntryTemplateAdapter(database)
                val template =
                    assertIs<QuickEntryTemplateSaveResult.Saved>(
                        adapter.createTemplate(ledgerId, incomeOneTapDraft(), "tpl-b12-income", stamp),
                    ).template
                templateId = template.templateId
                val realCommitPort = SqlDelightConfirmedManualIncomeCommitPort(database, driver)
                var failAfterCommit = true
                val flakyCommitPort =
                    ConfirmedManualIncomeCommitPort { identity, snapshot, createdAt, create ->
                        val result = realCommitPort.commitOnce(identity, snapshot, createdAt, create)
                        if (failAfterCommit) {
                            failAfterCommit = false
                            throw IllegalStateException("simulated lost response after commit")
                        }
                        result
                    }
                val executeIncome =
                    ExecuteConfirmedManualIncome(
                        commitPort = flakyCommitPort,
                        idSource =
                            ConfirmedManualIncomeIdSource {
                                ConfirmedManualIncomeCommitIds(
                                    ConfirmationId("confirmation-b12-income"),
                                    AssetReceivedOrdinaryIncomeIds(
                                        TransactionId("tx-b12-income"),
                                        TransactionVersionId("version-b12-income"),
                                        PostingSetId("set-b12-income"),
                                        PostingId("posting-b12-income-receiving"),
                                        PostingId("posting-b12-income-income"),
                                    ),
                                )
                            },
                        createFormalTransaction =
                            ConfirmedIncomeTransactionFactory { request, commitIds ->
                                when (
                                    val created =
                                        createAssetReceivedOrdinaryIncome(
                                            catalog = catalog,
                                            command =
                                                AssetReceivedOrdinaryIncomeCommand(
                                                    ledgerId = request.ledgerId,
                                                    amount = request.amount,
                                                    categoryId = request.categoryId,
                                                    receivingAccountId = request.receivingAccountId,
                                                    times = TransactionTimes.collapsed(request.occurredAt),
                                                    note = request.note,
                                                ),
                                            ids = commitIds.incomeIds,
                                        )
                                ) {
                                    is DomainResult.Failure -> created
                                    is DomainResult.Success ->
                                        DomainResult.Success(
                                            ConfirmedManualIncomeCommit(commitIds.confirmationId, created.value),
                                        )
                                }
                            },
                    )
                val unusedExpense =
                    ExecuteConfirmedManualExpense(
                        commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("expense must not run") },
                        idSource = ConfirmedManualExpenseIdSource { error("expense ids must not run") },
                        createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("expense factory must not run") },
                    )
                val readAdapter = SqlDelightLedgerCurrentStateReadAdapter(database)
                var requestMints = 0
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense = unusedExpense,
                        confirmedIncome = executeIncome,
                        resolveExpense = ResolveManualExpenseCommitStatus(readAdapter),
                        resolveIncome = ResolveManualIncomeCommitStatus(readAdapter),
                        clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                        nextIntentId = { "intent-b12-income" },
                        nextRequestId = {
                            requestMints += 1
                            RequestId("request-b12-income")
                        },
                    )
                val unknown = assertIs<QuickEntryOneTapOutcome.UnknownCommit>(coordinator.execute(ledgerId, template, catalog))
                assertEquals("request-b12-income", unknown.intent.requestId.value)
                assertEquals(1, requestMints)
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM manual_income_request"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_income_receipt"))
                intentId = unknown.intent.intentId
                requestId = unknown.intent.requestId.value
                assertEquals(
                    QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    assertNotNull(adapter.findOneTapIntent(ledgerId, intentId)).state,
                )
                assertEquals(1, adapter.listUnresolvedOneTapIntents(ledgerId).size)
            }
            var recheckRequestMints = 0
            JdbcSqliteDriver(urlOf(path), properties()).use { reopened ->
                val database = LedgerDatabase(reopened)
                val catalog = requireNotNull(SqlDelightCatalogStore(database, reopened).load(ledgerId)).catalog
                val adapter = SqlDelightQuickEntryTemplateAdapter(database)
                val persisted = assertNotNull(adapter.findOneTapIntent(ledgerId, intentId))
                assertEquals(requestId, persisted.requestId.value)
                assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, persisted.state)
                val readAdapter = SqlDelightLedgerCurrentStateReadAdapter(database)
                val unusedExpense =
                    ExecuteConfirmedManualExpense(
                        commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _ -> error("expense must not run") },
                        idSource = ConfirmedManualExpenseIdSource { error("expense ids must not run") },
                        createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("expense factory must not run") },
                    )
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense = unusedExpense,
                        confirmedIncome =
                            ExecuteConfirmedManualIncome(
                                commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _ -> error("recheck must not commit") },
                                idSource = ConfirmedManualIncomeIdSource { error("recheck must not mint ids") },
                                createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("recheck must not build transactions") },
                            ),
                        resolveExpense = ResolveManualExpenseCommitStatus(readAdapter),
                        resolveIncome = ResolveManualIncomeCommitStatus(readAdapter),
                        clock = LedgerClock { Instant.parse("2026-03-07T03:10:00Z") },
                        nextIntentId = { error("recheck must not mint an intent id") },
                        nextRequestId = {
                            recheckRequestMints += 1
                            error("recheck must not mint a request id")
                        },
                    )
                val rechecked =
                    assertIs<QuickEntryOneTapRecheckOutcome.Committed>(
                        coordinator.recheck(ledgerId, persisted, catalog),
                    )
                assertEquals(QuickEntryOneTapIntentState.COMMITTED, rechecked.intent.state)
                assertEquals(TransactionId("tx-b12-income"), rechecked.intent.resultingTransactionId)
                assertEquals(requestId, rechecked.intent.requestId.value)
                assertEquals(0, recheckRequestMints)
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM manual_income_request"))
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM confirmed_income_receipt"))
                assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
                assertNull(adapter.findUnresolvedOneTapIntentForTemplate(ledgerId, templateId))
                assertEquals(TransactionId("tx-b12-income"), adapter.findOneTapIntent(ledgerId, intentId)?.resultingTransactionId)
                val second =
                    assertIs<QuickEntryOneTapRecheckOutcome.Committed>(
                        coordinator.recheck(ledgerId, rechecked.intent, catalog),
                    )
                assertEquals(QuickEntryOneTapIntentState.COMMITTED, second.intent.state)
                assertEquals(1L, queryCount(reopened, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(0, recheckRequestMints)
            }
        } finally {
            Files.deleteIfExists(path)
        }
    }

    private fun racingTemplatePort(adapter: SqlDelightQuickEntryTemplateAdapter): QuickEntryTemplatePort =
        object : QuickEntryTemplatePort by adapter {
            private var armed = true

            override fun updateOneTapIntentState(
                ledgerId: LedgerId,
                intentId: String,
                state: QuickEntryOneTapIntentState,
                resultingTransactionId: TransactionId?,
                updatedAt: Instant,
            ): QuickEntryOneTapIntent? {
                if (armed && state != QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    armed = false
                    adapter.updateOneTapIntentState(
                        ledgerId = ledgerId,
                        intentId = intentId,
                        state = QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        resultingTransactionId = null,
                        updatedAt = updatedAt,
                    )
                }
                return adapter.updateOneTapIntentState(
                    ledgerId = ledgerId,
                    intentId = intentId,
                    state = state,
                    resultingTransactionId = resultingTransactionId,
                    updatedAt = updatedAt,
                )
            }
        }

    private fun withAdapter(block: (LedgerDatabase, JdbcSqliteDriver, SqlDelightQuickEntryTemplateAdapter) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, properties())
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            SqlDelightCatalogStore(database, driver).bootstrap(ledgerId, defaultCatalogSeed())
            block(database, driver, SqlDelightQuickEntryTemplateAdapter(database))
        } finally {
            driver.close()
        }
    }

    private fun validDraft(): QuickEntryTemplateDraft =
        QuickEntryTemplateDraft(
            name = "早餐",
            entryKind = QuickEntryKind.EXPENSE,
            accountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID),
            categoryId = CategoryId(DEFAULT_EXPENSE_LEAF_ID),
            amountMinor = 3_580L,
            currencyCode = "CNY",
            note = "豆浆",
        )

    private fun oneTapDraft(): QuickEntryTemplateDraft = validDraft().copy(executionMode = QuickEntryExecutionMode.ONE_TAP, oneTapAuthorized = true)

    private val incomeAccountId: String = "income-account-b12"
    private val incomeCategoryId: String = "income-leaf-b12"

    private fun incomeOneTapDraft(): QuickEntryTemplateDraft =
        QuickEntryTemplateDraft(
            name = "工资",
            entryKind = QuickEntryKind.INCOME,
            accountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID),
            categoryId = CategoryId(incomeCategoryId),
            amountMinor = 88_000L,
            currencyCode = "CNY",
            note = "三月工资",
            executionMode = QuickEntryExecutionMode.ONE_TAP,
            oneTapAuthorized = true,
        )

    private fun incomeCatalogSeed(): CatalogSeed =
        defaultCatalogSeed().let { seed ->
            seed.copy(
                accounts =
                    seed.accounts +
                        CatalogSeedAccount(
                            accountId = AccountId(incomeAccountId),
                            name = "收入账户",
                            kind = AccountKind.INCOME,
                            currency = CurrencyUnit("CNY", 2),
                            ownedByUser = false,
                            realAccount = false,
                            hidden = true,
                        ),
                categories =
                    seed.categories +
                        CatalogSeedCategory(
                            categoryId = CategoryId("income-group-b12"),
                            name = "收入",
                            kind = CategoryKind.INCOME,
                            parentId = null,
                            postingAccountId = null,
                        ) +
                        CatalogSeedCategory(
                            categoryId = CategoryId(incomeCategoryId),
                            name = "工资",
                            kind = CategoryKind.INCOME,
                            parentId = CategoryId("income-group-b12"),
                            postingAccountId = AccountId(incomeAccountId),
                        ),
            )
        }

    private fun validIntent(
        amountMinor: Long = 3_580L,
        intentId: String = "intent-1",
        requestId: String = "request-1",
        state: QuickEntryOneTapIntentState = QuickEntryOneTapIntentState.PENDING_DISPATCH,
        templateId: String = "tpl-1",
    ): QuickEntryOneTapIntent {
        val stamp = Instant.parse("2026-03-07T03:00:00Z")
        return QuickEntryOneTapIntent(
            ledgerId = ledgerId,
            intentId = intentId,
            templateId = templateId,
            requestId = RequestId(requestId),
            entryKind = QuickEntryKind.EXPENSE,
            accountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID),
            categoryId = CategoryId(DEFAULT_EXPENSE_LEAF_ID),
            amountMinor = amountMinor,
            currencyCode = "CNY",
            note = "豆浆",
            occurredAt = stamp,
            state = state,
            resultingTransactionId = null,
            createdAt = stamp,
            updatedAt = stamp,
        )
    }

    private fun templateCount(driver: JdbcSqliteDriver): Long = queryCount(driver, "SELECT count(*) FROM quick_entry_template WHERE ledger_id = '${ledgerId.value}'")

    private fun intentCount(driver: JdbcSqliteDriver): Long = queryCount(driver, "SELECT count(*) FROM quick_entry_one_tap_intent WHERE ledger_id = '${ledgerId.value}'")

    private fun properties(): Properties =
        Properties().apply {
            setProperty("foreign_keys", "true")
            setProperty("busy_timeout", "5000")
        }

    private fun urlOf(path: Path): String = "jdbc:sqlite:" + path.absolutePathString()

    private companion object {
        val ledgerId: LedgerId = LedgerId("ledger-b12")
    }
}
