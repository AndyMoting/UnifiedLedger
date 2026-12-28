package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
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
import com.unifiedledger.application.ConfirmedManualIncomeResult
import com.unifiedledger.application.DEFAULT_EXPENSE_LEAF_ID
import com.unifiedledger.application.DEFAULT_MANAGEABLE_ACCOUNT_ID
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteConfirmedManualIncome
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedManualExpense
import com.unifiedledger.application.ExplicitlyConfirmedManualIncome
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
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("terminal recheck must not dispatch") },
                            idSource = ConfirmedManualExpenseIdSource { error("terminal recheck must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("terminal recheck must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("terminal recovery must not dispatch") },
                            idSource = ConfirmedManualExpenseIdSource { error("terminal recovery must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("terminal recovery must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                                ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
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
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> throw IllegalStateException("simulated lost response") },
                            idSource = ConfirmedManualExpenseIdSource { error("late unknown race must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("late unknown race must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("recheck must not commit") },
                            idSource = ConfirmedManualExpenseIdSource { error("recheck must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("recheck must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                                ConfirmedManualExpenseCommitPort { identity, snapshot, _, _, _ ->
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
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                            commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("stale revision must not dispatch") },
                            idSource =
                                ConfirmedManualExpenseIdSource {
                                    intentMints += 1
                                    error("stale revision must not mint ids")
                                },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("stale revision must not build") },
                        ),
                    confirmedIncome =
                        ExecuteConfirmedManualIncome(
                            commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                    ConfirmedManualExpenseCommitPort { identity, snapshot, createdAt, _, create ->
                        val result = realCommitPort.commitOnce(identity, snapshot, createdAt, null, create)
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
                        commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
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
                        commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("income must not run") },
                        idSource = ConfirmedManualIncomeIdSource { error("income ids must not run") },
                        createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income factory must not run") },
                    )
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense =
                            ExecuteConfirmedManualExpense(
                                commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("recheck must not commit") },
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
                    ConfirmedManualIncomeCommitPort { identity, snapshot, createdAt, _, create ->
                        val result = realCommitPort.commitOnce(identity, snapshot, createdAt, null, create)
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
                        commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("expense must not run") },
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
                        commitPort = ConfirmedManualExpenseCommitPort { _, _, _, _, _ -> error("expense must not run") },
                        idSource = ConfirmedManualExpenseIdSource { error("expense ids must not run") },
                        createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("expense factory must not run") },
                    )
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense = unusedExpense,
                        confirmedIncome =
                            ExecuteConfirmedManualIncome(
                                commitPort = ConfirmedManualIncomeCommitPort { _, _, _, _, _ -> error("recheck must not commit") },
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

    @Test
    fun concurrentPendingDispatchRaceWithRealExpenseReceiptNeverSplitsBrain() {
        runConcurrentPendingRace(income = false)
    }

    @Test
    fun concurrentPendingDispatchRaceWithRealIncomeReceiptNeverSplitsBrain() {
        runConcurrentPendingRace(income = true)
    }

    private fun runConcurrentPendingRace(income: Boolean) {
        val path = Files.createTempFile("b12-one-tap-race-", ".db")
        val driverB = JdbcSqliteDriver(urlOf(path), properties())
        var driverA: JdbcSqliteDriver? = null
        val executor = Executors.newFixedThreadPool(2)
        val releaseB = CountDownLatch(1)
        val releaseA = CountDownLatch(1)
        try {
            assertEquals("wal", readJournalMode(driverB, "PRAGMA journal_mode = WAL")?.lowercase())
            LedgerDatabase.Schema.create(driverB)
            val databaseB = LedgerDatabase(driverB)
            val seed = if (income) incomeCatalogSeed() else defaultCatalogSeed()
            SqlDelightCatalogStore(databaseB, driverB).bootstrap(ledgerId, seed)
            val catalog = assertNotNull(SqlDelightCatalogStore(databaseB, driverB).load(ledgerId)).catalog
            val adapterB = SqlDelightQuickEntryTemplateAdapter(databaseB)
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapterB.createTemplate(
                        ledgerId,
                        if (income) incomeOneTapDraft() else oneTapDraft(),
                        "tpl-race",
                        stamp,
                    ),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapterB.reserveOneTapIntent(raceIntent(income), template.revision),
                ).intent

            val driverA0 = JdbcSqliteDriver(urlOf(path), properties())
            driverA = driverA0
            assertEquals("wal", readJournalMode(driverA0, "PRAGMA journal_mode")?.lowercase())
            val databaseA = LedgerDatabase(driverA0)
            val adapterA = SqlDelightQuickEntryTemplateAdapter(databaseA)
            val bAtCommit = CountDownLatch(1)
            val aAtClaim = CountDownLatch(1)
            val coordinatorB =
                QuickEntryOneTapCoordinator(
                    templates = adapterB,
                    confirmedExpense =
                        if (income) {
                            forbidExpense()
                        } else {
                            realExpenseExecute(
                                database = databaseB,
                                driver = driverB,
                                catalog = catalog,
                                idPrefix = "race-b",
                                beforeCommit = {
                                    bAtCommit.countDown()
                                    assertTrue(releaseB.await(15, TimeUnit.SECONDS), "dispatcher B release timed out")
                                },
                            )
                        },
                    confirmedIncome =
                        if (income) {
                            realIncomeExecute(
                                database = databaseB,
                                driver = driverB,
                                catalog = catalog,
                                idPrefix = "race-b",
                                beforeCommit = {
                                    bAtCommit.countDown()
                                    assertTrue(releaseB.await(15, TimeUnit.SECONDS), "dispatcher B release timed out")
                                },
                            )
                        } else {
                            forbidIncome()
                        },
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(databaseB)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(databaseB)),
                    clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                    nextIntentId = { error("dispatcher B must not mint intent ids") },
                    nextRequestId = { error("dispatcher B must not mint request ids") },
                )
            val portA =
                object : QuickEntryTemplatePort by adapterA {
                    override fun claimOneTapIntentForDispatch(
                        ledgerId: LedgerId,
                        intent: QuickEntryOneTapIntent,
                        expectedState: QuickEntryOneTapIntentState,
                        claimedAt: Instant,
                    ): Boolean {
                        aAtClaim.countDown()
                        assertTrue(releaseA.await(15, TimeUnit.SECONDS), "dispatcher A release timed out")
                        return adapterA.claimOneTapIntentForDispatch(ledgerId, intent, expectedState, claimedAt)
                    }
                }
            val coordinatorA =
                QuickEntryOneTapCoordinator(
                    templates = portA,
                    confirmedExpense =
                        if (income) {
                            forbidExpense()
                        } else {
                            realExpenseExecute(
                                database = databaseA,
                                driver = driverA0,
                                catalog = catalog,
                                idPrefix = "race-a",
                                failFactory = true,
                            )
                        },
                    confirmedIncome =
                        if (income) {
                            realIncomeExecute(
                                database = databaseA,
                                driver = driverA0,
                                catalog = catalog,
                                idPrefix = "race-a",
                                failFactory = true,
                            )
                        } else {
                            forbidIncome()
                        },
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(databaseA)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(databaseA)),
                    clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                    nextIntentId = { error("dispatcher A must not mint intent ids") },
                    nextRequestId = { error("dispatcher A must not mint request ids") },
                )

            val futureB = executor.submit<QuickEntryOneTapOutcome> { coordinatorB.recoverPending(ledgerId, pending, catalog) }
            assertTrue(bAtCommit.await(15, TimeUnit.SECONDS), "dispatcher B never reached its real accounting commit")
            val futureA = executor.submit<QuickEntryOneTapOutcome> { coordinatorA.recoverPending(ledgerId, pending, catalog) }
            assertTrue(aAtClaim.await(15, TimeUnit.SECONDS), "dispatcher A never reached its dispatch claim")
            releaseB.countDown()
            val outcomeB = futureB.get(30, TimeUnit.SECONDS)
            releaseA.countDown()
            val outcomeA = futureA.get(30, TimeUnit.SECONDS)

            val committedB = assertIs<QuickEntryOneTapOutcome.Committed>(outcomeB)
            assertEquals(TransactionId("tx-race-b"), committedB.intent.resultingTransactionId)
            assertFalse(outcomeA is QuickEntryOneTapOutcome.FailedDefinite, "dispatcher A must not report FAILED_DEFINITE after the real receipt landed")
            val committedA = assertIs<QuickEntryOneTapOutcome.Committed>(outcomeA)
            assertEquals(TransactionId("tx-race-b"), committedA.intent.resultingTransactionId)

            val persisted = assertNotNull(adapterB.findOneTapIntent(ledgerId, pending.intentId))
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, persisted.state)
            assertEquals(TransactionId("tx-race-b"), persisted.resultingTransactionId)
            assertTrue(adapterB.listUnresolvedOneTapIntents(ledgerId).isEmpty())
            assertEquals(1L, queryCount(driverA0, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            val receiptTable = if (income) "confirmed_income_receipt" else "confirmed_expense_receipt"
            assertEquals(
                1L,
                queryCount(
                    driverA0,
                    "SELECT count(*) FROM $receiptTable WHERE ledger_id = '${ledgerId.value}' AND request_id = '${pending.requestId.value}' AND transaction_id = 'tx-race-b'",
                ),
            )
            assertEquals(
                0L,
                queryCount(
                    driverA0,
                    "SELECT count(*) FROM quick_entry_one_tap_intent WHERE ledger_id = '${ledgerId.value}' AND state = 'FAILED_DEFINITE'",
                ),
            )
        } finally {
            releaseB.countDown()
            releaseA.countDown()
            executor.shutdownNow()
            executor.awaitTermination(5, TimeUnit.SECONDS)
            driverA?.close()
            driverB.close()
            Files.deleteIfExists(path)
            Files.deleteIfExists(path.resolveSibling(path.fileName.toString() + "-wal"))
            Files.deleteIfExists(path.resolveSibling(path.fileName.toString() + "-shm"))
        }
    }

    @Test
    fun realReceiptAlwaysWinsOverFailedDefiniteTransition() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-receipt-guard", requestId = "request-receipt-guard"),
                        template.revision,
                    ),
                ).intent
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val executed =
                realExpenseExecute(database, driver, catalog, "receipt-guard").execute(
                    expenseRequestFor(pending, catalog),
                )
            assertIs<ConfirmedManualExpenseResult.Created>(executed)

            val refused =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        pending.intentId,
                        QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        null,
                        stamp,
                    ),
                )
            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, refused.state)
            val guardedRefused =
                assertNotNull(
                    adapter.updateOneTapIntentStateGuarded(
                        ledgerId = ledgerId,
                        expected = pending,
                        expectedState = QuickEntryOneTapIntentState.PENDING_DISPATCH,
                        state = QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        resultingTransactionId = null,
                        updatedAt = stamp,
                    ),
                )
            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, guardedRefused.state)
            assertEquals(pending, adapter.findOneTapIntent(ledgerId, pending.intentId))

            var commitCalls = 0
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense = forbidExpense { commitCalls += 1 },
                    confirmedIncome = forbidIncome { commitCalls += 1 },
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                    nextIntentId = { error("receipt recovery must not mint intent ids") },
                    nextRequestId = { error("receipt recovery must not mint request ids") },
                )
            val recovered =
                assertIs<QuickEntryOneTapOutcome.Committed>(
                    coordinator.recoverPending(ledgerId, pending, emptyCatalog()),
                )
            assertEquals(TransactionId("tx-receipt-guard"), recovered.intent.resultingTransactionId)
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, recovered.intent.state)
            assertEquals(0, commitCalls)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-receipt-guard'"))

            driver.execute(
                null,
                "UPDATE quick_entry_one_tap_intent SET state = 'FAILED_DEFINITE', resulting_transaction_id = NULL WHERE ledger_id = '${ledgerId.value}' AND intent_id = 'intent-receipt-guard'",
                0,
            )
            val legacy = assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId))
            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, legacy.state)
            val repaired = assertIs<QuickEntryOneTapRecheckOutcome.Committed>(coordinator.recheck(ledgerId, legacy, catalog))
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, repaired.intent.state)
            assertEquals(TransactionId("tx-receipt-guard"), repaired.intent.resultingTransactionId)
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, adapter.findOneTapIntent(ledgerId, pending.intentId)?.state)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
        }
    }

    @Test
    fun committedReceiptStillRecoversAfterTemplateDisableRevokeAndDelete() {
        for (mode in 0..2) {
            withAdapter { database, driver, adapter ->
                val stamp = Instant.parse("2026-03-07T02:00:00Z")
                val template =
                    assertIs<QuickEntryTemplateSaveResult.Saved>(
                        adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                    ).template
                val pending =
                    assertIs<QuickEntryOneTapReserveResult.Reserved>(
                        adapter.reserveOneTapIntent(
                            validIntent(intentId = "intent-receipt-$mode", requestId = "request-receipt-$mode"),
                            template.revision,
                        ),
                    ).intent
                val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
                val executed =
                    realExpenseExecute(database, driver, catalog, "receipt-$mode").execute(
                        expenseRequestFor(pending, catalog),
                    )
                assertIs<ConfirmedManualExpenseResult.Created>(executed)
                when (mode) {
                    0 ->
                        assertIs<QuickEntryTemplateSaveResult.Saved>(
                            adapter.updateTemplate(
                                ledgerId,
                                "tpl-1",
                                template.toDraft().copy(enabled = false),
                                expectedRevision = template.revision,
                                now = stamp,
                            ),
                        )
                    1 ->
                        assertIs<QuickEntryTemplateSaveResult.Saved>(
                            adapter.updateTemplate(
                                ledgerId,
                                "tpl-1",
                                template.toDraft().copy(
                                    executionMode = QuickEntryExecutionMode.PREFILL,
                                    oneTapAuthorized = false,
                                ),
                                expectedRevision = template.revision,
                                now = stamp,
                            ),
                        )
                    else -> assertTrue(adapter.deleteTemplate(ledgerId, "tpl-1"))
                }
                var commitCalls = 0
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense = forbidExpense { commitCalls += 1 },
                        confirmedIncome = forbidIncome { commitCalls += 1 },
                        resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                        resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                        clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                        nextIntentId = { error("receipt recovery must not mint intent ids") },
                        nextRequestId = { error("receipt recovery must not mint request ids") },
                    )
                val recovered = assertIs<QuickEntryOneTapOutcome.Committed>(coordinator.recoverPending(ledgerId, pending, catalog))
                assertEquals(TransactionId("tx-receipt-$mode"), recovered.intent.resultingTransactionId)
                assertEquals(QuickEntryOneTapIntentState.COMMITTED, assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId)).state)
                assertEquals(0, commitCalls)
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-receipt-$mode'"))
            }
        }
    }

    @Test
    fun uncommittedPendingDoesNotWriteAfterTemplateRevokeDisableOrDelete() {
        for (mode in 0..2) {
            withAdapter { database, driver, adapter ->
                val stamp = Instant.parse("2026-03-07T02:00:00Z")
                val template =
                    assertIs<QuickEntryTemplateSaveResult.Saved>(
                        adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                    ).template
                val pending =
                    assertIs<QuickEntryOneTapReserveResult.Reserved>(
                        adapter.reserveOneTapIntent(
                            validIntent(intentId = "intent-revoked-$mode", requestId = "request-revoked-$mode"),
                            template.revision,
                        ),
                    ).intent
                when (mode) {
                    0 ->
                        assertIs<QuickEntryTemplateSaveResult.Saved>(
                            adapter.updateTemplate(
                                ledgerId,
                                "tpl-1",
                                template.toDraft().copy(enabled = false),
                                expectedRevision = template.revision,
                                now = stamp,
                            ),
                        )
                    1 ->
                        assertIs<QuickEntryTemplateSaveResult.Saved>(
                            adapter.updateTemplate(
                                ledgerId,
                                "tpl-1",
                                template.toDraft().copy(
                                    executionMode = QuickEntryExecutionMode.PREFILL,
                                    oneTapAuthorized = false,
                                ),
                                expectedRevision = template.revision,
                                now = stamp,
                            ),
                        )
                    else -> assertTrue(adapter.deleteTemplate(ledgerId, "tpl-1"))
                }
                val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
                var commitCalls = 0
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense = forbidExpense { commitCalls += 1 },
                        confirmedIncome = forbidIncome { commitCalls += 1 },
                        resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                        resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                        clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                        nextIntentId = { error("revoked recovery must not mint intent ids") },
                        nextRequestId = { error("revoked recovery must not mint request ids") },
                    )
                val blocked = assertIs<QuickEntryOneTapOutcome.NeedsReconfirmation>(coordinator.recoverPending(ledgerId, pending, catalog))
                assertEquals(pending.intentId, blocked.intent.intentId)
                assertTrue(
                    when (mode) {
                        0 -> QuickEntryTemplateIssue.TEMPLATE_DISABLED in blocked.issues
                        1 ->
                            QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED in blocked.issues ||
                                QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED in blocked.issues
                        else -> QuickEntryTemplateIssue.TEMPLATE_NOT_FOUND in blocked.issues
                    },
                )
                assertEquals(0, commitCalls)
                assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId)).state)
                assertIs<QuickEntryOneTapRecheckOutcome.Unresolved>(coordinator.recheck(ledgerId, pending, catalog))
                assertEquals(0, commitCalls)
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt WHERE ledger_id = '${ledgerId.value}'"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM manual_expense_request WHERE ledger_id = '${ledgerId.value}'"))

                val abandoned = assertIs<QuickEntryOneTapOutcome.Abandoned>(coordinator.abandonIntent(ledgerId, pending))
                assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, abandoned.intent.state)
                assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId)).state)
                assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
                assertNull(adapter.findUnresolvedOneTapIntentForTemplate(ledgerId, "tpl-1"))
                assertEquals(0, commitCalls)
            }
        }
    }

    @Test
    fun explicitReconfirmAfterTemplateRevocationOrDeletionUsesOriginalFrozenRequest() {
        for (mode in 1..2) {
            withAdapter { database, driver, adapter ->
                val stamp = Instant.parse("2026-03-07T02:00:00Z")
                val template =
                    assertIs<QuickEntryTemplateSaveResult.Saved>(
                        adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                    ).template
                val pending =
                    assertIs<QuickEntryOneTapReserveResult.Reserved>(
                        adapter.reserveOneTapIntent(
                            validIntent(intentId = "intent-explicit-$mode", requestId = "request-explicit-$mode"),
                            template.revision,
                        ),
                    ).intent
                if (mode == 1) {
                    assertIs<QuickEntryTemplateSaveResult.Saved>(
                        adapter.updateTemplate(
                            ledgerId,
                            "tpl-1",
                            template.toDraft().copy(
                                executionMode = QuickEntryExecutionMode.PREFILL,
                                oneTapAuthorized = false,
                            ),
                            expectedRevision = template.revision,
                            now = stamp,
                        ),
                    )
                } else {
                    assertTrue(adapter.deleteTemplate(ledgerId, "tpl-1"))
                }
                val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
                var commitCalls = 0
                val coordinator =
                    QuickEntryOneTapCoordinator(
                        templates = adapter,
                        confirmedExpense =
                            realExpenseExecute(
                                database = database,
                                driver = driver,
                                catalog = catalog,
                                idPrefix = "explicit-$mode",
                                onCommitInvocation = { commitCalls += 1 },
                            ),
                        confirmedIncome = forbidIncome(),
                        resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                        resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                        clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                        nextIntentId = { error("explicit reconfirm must not mint intent ids") },
                        nextRequestId = { error("explicit reconfirm must not mint request ids") },
                    )
                val committed = assertIs<QuickEntryOneTapOutcome.Committed>(coordinator.reconfirmIntent(ledgerId, pending, catalog))
                assertEquals("request-explicit-$mode", committed.intent.requestId.value)
                assertEquals(QuickEntryOneTapIntentState.COMMITTED, committed.intent.state)
                assertEquals(TransactionId("tx-explicit-$mode"), committed.intent.resultingTransactionId)
                assertEquals(1, commitCalls)
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-explicit-$mode'"))
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM manual_expense_request WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-explicit-$mode' AND amount_minor = 3580 AND note = '豆浆'",
                    ),
                )
            }
        }
    }

    @Test
    fun recheckRejectsMismatchedIdentityAndSnapshotWithoutCorruptingPersistedState() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-identity", requestId = "request-identity"),
                        template.revision,
                    ),
                ).intent
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val realRead = SqlDelightLedgerCurrentStateReadAdapter(database)
            var resolverCalls = 0
            val readPort =
                object : LedgerCurrentStateReadPort by realRead {
                    override fun findManualExpenseByRequest(
                        ledgerId: LedgerId,
                        requestId: RequestId,
                    ): ManualExpenseCommitRecord? {
                        resolverCalls += 1
                        return realRead.findManualExpenseByRequest(ledgerId, requestId)
                    }
                }
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense = forbidExpense(),
                    confirmedIncome = forbidIncome(),
                    resolveExpense = ResolveManualExpenseCommitStatus(readPort),
                    resolveIncome = ResolveManualIncomeCommitStatus(realRead),
                    clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                    nextIntentId = { error("identity conflict must not mint intent ids") },
                    nextRequestId = { error("identity conflict must not mint request ids") },
                )
            val mismatches =
                listOf(
                    pending.copy(intentId = "intent-other"),
                    pending.copy(requestId = RequestId("request-other")),
                    pending.copy(amountMinor = 9_999L, note = "篡改"),
                )
            for (mismatch in mismatches) {
                val conflict = assertIs<QuickEntryOneTapRecheckOutcome.IdentityConflict>(coordinator.recheck(ledgerId, mismatch, catalog))
                if (mismatch.intentId == pending.intentId) {
                    assertEquals(pending, conflict.intent)
                } else {
                    assertEquals(mismatch, conflict.intent)
                }
                assertEquals(pending, adapter.findOneTapIntent(ledgerId, pending.intentId))
            }
            assertEquals(0, resolverCalls)
            assertEquals(pending, assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId)))

            val wrongRequest = pending.copy(requestId = RequestId("request-other"))
            val guardedWrongRequest =
                assertNotNull(
                    adapter.updateOneTapIntentStateGuarded(
                        ledgerId = ledgerId,
                        expected = wrongRequest,
                        expectedState = QuickEntryOneTapIntentState.PENDING_DISPATCH,
                        state = QuickEntryOneTapIntentState.COMMITTED,
                        resultingTransactionId = TransactionId("tx-should-not-write"),
                        updatedAt = stamp,
                    ),
                )
            assertEquals(pending, guardedWrongRequest)
            val guardedWrongState =
                assertNotNull(
                    adapter.updateOneTapIntentStateGuarded(
                        ledgerId = ledgerId,
                        expected = pending,
                        expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        state = QuickEntryOneTapIntentState.COMMITTED,
                        resultingTransactionId = TransactionId("tx-should-not-write"),
                        updatedAt = stamp,
                    ),
                )
            assertEquals(pending, guardedWrongState)
            assertEquals(pending, adapter.findOneTapIntent(ledgerId, pending.intentId))

            database.ledgerQueries.insertTransaction("tx-identity-committed", ledgerId.value, "EXPENSE")
            val committed =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        pending.intentId,
                        QuickEntryOneTapIntentState.COMMITTED,
                        TransactionId("tx-identity-committed"),
                        stamp,
                    ),
                )
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, committed.state)
            val conflictAfterCommit =
                assertIs<QuickEntryOneTapRecheckOutcome.IdentityConflict>(
                    coordinator.recheck(ledgerId, committed.copy(requestId = RequestId("request-other")), catalog),
                )
            assertEquals(committed, conflictAfterCommit.intent)
            assertEquals(committed, adapter.findOneTapIntent(ledgerId, pending.intentId))
            assertEquals(0, resolverCalls)
        }
    }

    @Test
    fun unknownCommitNeverAutoRetriesAndExplicitReconfirmUsesOriginalRequest() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val realRead = SqlDelightLedgerCurrentStateReadAdapter(database)
            val stranded =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        ExecuteConfirmedManualExpense(
                            commitPort =
                                ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
                                    throw IllegalStateException("simulated exception followed by rollback")
                                },
                            idSource = ConfirmedManualExpenseIdSource { error("stranded dispatch must not mint ids") },
                            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("stranded dispatch must not build") },
                        ),
                    confirmedIncome = forbidIncome(),
                    resolveExpense = ResolveManualExpenseCommitStatus(realRead),
                    resolveIncome = ResolveManualIncomeCommitStatus(realRead),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:00:00Z") },
                    nextIntentId = { "intent-unknown" },
                    nextRequestId = { RequestId("request-unknown") },
                )
            val unknownOutcome = assertIs<QuickEntryOneTapOutcome.UnknownCommit>(stranded.execute(ledgerId, template, catalog))
            assertEquals("intent-unknown", unknownOutcome.intent.intentId)
            assertEquals("request-unknown", unknownOutcome.intent.requestId.value)
            assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, assertNotNull(adapter.findOneTapIntent(ledgerId, "intent-unknown")).state)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM manual_expense_request WHERE ledger_id = '${ledgerId.value}'"))
            assertEquals(1, adapter.listUnresolvedOneTapIntents(ledgerId).size)

            var autoCommitCalls = 0
            val auto =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense = forbidExpense { autoCommitCalls += 1 },
                    confirmedIncome = forbidIncome { autoCommitCalls += 1 },
                    resolveExpense = ResolveManualExpenseCommitStatus(realRead),
                    resolveIncome = ResolveManualIncomeCommitStatus(realRead),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:10:00Z") },
                    nextIntentId = { error("auto recheck must not mint intent ids") },
                    nextRequestId = { error("auto recheck must not mint request ids") },
                )
            assertIs<QuickEntryOneTapRecheckOutcome.Unresolved>(auto.recheck(ledgerId, unknownOutcome.intent, catalog))
            assertIs<QuickEntryOneTapOutcome.UnknownCommit>(auto.recoverPending(ledgerId, unknownOutcome.intent, catalog))
            assertEquals(0, autoCommitCalls)
            assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, assertNotNull(adapter.findOneTapIntent(ledgerId, "intent-unknown")).state)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))

            var reconfirmCalls = 0
            val reconfirm =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        realExpenseExecute(
                            database = database,
                            driver = driver,
                            catalog = catalog,
                            idPrefix = "unknown-reconfirm",
                            onCommitInvocation = { reconfirmCalls += 1 },
                        ),
                    confirmedIncome = forbidIncome(),
                    resolveExpense = ResolveManualExpenseCommitStatus(realRead),
                    resolveIncome = ResolveManualIncomeCommitStatus(realRead),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:20:00Z") },
                    nextIntentId = { error("explicit reconfirm must not mint intent ids") },
                    nextRequestId = { error("explicit reconfirm must not mint request ids") },
                )
            val committed = assertIs<QuickEntryOneTapOutcome.Committed>(reconfirm.reconfirmIntent(ledgerId, unknownOutcome.intent, catalog))
            assertEquals("intent-unknown", committed.intent.intentId)
            assertEquals("request-unknown", committed.intent.requestId.value)
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, committed.intent.state)
            assertEquals(TransactionId("tx-unknown-reconfirm"), committed.intent.resultingTransactionId)
            assertEquals(1, reconfirmCalls)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-unknown'"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM manual_expense_request WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-unknown' AND amount_minor = 3580 AND note = '豆浆'",
                ),
            )
            assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
            assertNull(adapter.findUnresolvedOneTapIntentForTemplate(ledgerId, "tpl-1"))

            val again = assertIs<QuickEntryOneTapOutcome.Committed>(reconfirm.reconfirmIntent(ledgerId, committed.intent, catalog))
            assertEquals(TransactionId("tx-unknown-reconfirm"), again.intent.resultingTransactionId)
            assertEquals(1, reconfirmCalls)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            val abandonAttempt = assertIs<QuickEntryOneTapOutcome.Committed>(reconfirm.abandonIntent(ledgerId, committed.intent))
            assertEquals(TransactionId("tx-unknown-reconfirm"), abandonAttempt.intent.resultingTransactionId)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
        }
    }

    @Test
    fun unknownCommitExplicitAbandonClearsBlockedIntentAndUnblocksTemplate() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-abandon", requestId = "request-abandon"),
                        template.revision,
                    ),
                ).intent
            val unknown =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        pending.intentId,
                        QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        null,
                        stamp,
                    ),
                )
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val realRead = SqlDelightLedgerCurrentStateReadAdapter(database)
            var commitCalls = 0
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense = forbidExpense { commitCalls += 1 },
                    confirmedIncome = forbidIncome { commitCalls += 1 },
                    resolveExpense = ResolveManualExpenseCommitStatus(realRead),
                    resolveIncome = ResolveManualIncomeCommitStatus(realRead),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:10:00Z") },
                    nextIntentId = { error("auto retry must not mint intent ids") },
                    nextRequestId = { error("auto retry must not mint request ids") },
                )
            assertIs<QuickEntryOneTapRecheckOutcome.Unresolved>(coordinator.recheck(ledgerId, unknown, catalog))
            assertIs<QuickEntryOneTapOutcome.UnknownCommit>(coordinator.recoverPending(ledgerId, unknown, catalog))
            assertEquals(0, commitCalls)
            assertEquals(QuickEntryOneTapIntentState.UNKNOWN_COMMIT, assertNotNull(adapter.findOneTapIntent(ledgerId, unknown.intentId)).state)

            val abandoned = assertIs<QuickEntryOneTapOutcome.Abandoned>(coordinator.abandonIntent(ledgerId, unknown))
            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, abandoned.intent.state)
            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, assertNotNull(adapter.findOneTapIntent(ledgerId, unknown.intentId)).state)
            assertTrue(adapter.listUnresolvedOneTapIntents(ledgerId).isEmpty())
            assertNull(adapter.findUnresolvedOneTapIntentForTemplate(ledgerId, template.templateId))
            assertEquals(0, commitCalls)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            assertIs<QuickEntryOneTapReserveResult.Reserved>(
                adapter.reserveOneTapIntent(
                    validIntent(intentId = "intent-after-abandon", requestId = "request-after-abandon"),
                    template.revision,
                ),
            )
        }
    }

    @Test
    fun explicitReconfirmOfUnknownWithExistingReceiptNeverDoublePosts() {
        withAdapter { database, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val template =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-1", stamp),
                ).template
            val pending =
                assertIs<QuickEntryOneTapReserveResult.Reserved>(
                    adapter.reserveOneTapIntent(
                        validIntent(intentId = "intent-already", requestId = "request-already"),
                        template.revision,
                    ),
                ).intent
            val unknown =
                assertNotNull(
                    adapter.updateOneTapIntentState(
                        ledgerId,
                        pending.intentId,
                        QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        null,
                        stamp,
                    ),
                )
            val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
            val executed = realExpenseExecute(database, driver, catalog, "already-committed").execute(expenseRequestFor(unknown, catalog))
            assertIs<ConfirmedManualExpenseResult.Created>(executed)
            var commitCalls = 0
            val coordinator =
                QuickEntryOneTapCoordinator(
                    templates = adapter,
                    confirmedExpense =
                        realExpenseExecute(
                            database = database,
                            driver = driver,
                            catalog = catalog,
                            idPrefix = "should-not-run",
                            onCommitInvocation = { commitCalls += 1 },
                        ),
                    confirmedIncome = forbidIncome(),
                    resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                    clock = LedgerClock { Instant.parse("2026-03-07T03:30:00Z") },
                    nextIntentId = { error("receipt resolution must not mint intent ids") },
                    nextRequestId = { error("receipt resolution must not mint request ids") },
                )
            val committed = assertIs<QuickEntryOneTapOutcome.Committed>(coordinator.reconfirmIntent(ledgerId, unknown, catalog))
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, committed.intent.state)
            assertEquals(TransactionId("tx-already-committed"), committed.intent.resultingTransactionId)
            assertEquals(0, commitCalls)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM confirmed_expense_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-already'"))
            val abandonAttempt = assertIs<QuickEntryOneTapOutcome.Committed>(coordinator.abandonIntent(ledgerId, committed.intent))
            assertEquals(QuickEntryOneTapIntentState.COMMITTED, abandonAttempt.intent.state)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"))
        }
    }

    @Test
    fun conflictingReceiptWithSameRequestIdentityNeverSettlesIntentCommitted() {
        for (income in listOf(false, true)) {
            for (mode in 0..2) {
                withAdapter(seed = if (income) incomeCatalogSeed() else defaultCatalogSeed()) { database, driver, adapter ->
                    val stamp = Instant.parse("2026-03-07T02:00:00Z")
                    val template =
                        assertIs<QuickEntryTemplateSaveResult.Saved>(
                            adapter.createTemplate(
                                ledgerId,
                                if (income) incomeOneTapDraft() else oneTapDraft(),
                                "tpl-conflict",
                                stamp,
                            ),
                        ).template
                    val baseIntent =
                        if (income) {
                            validIntent(
                                intentId = "intent-conflict",
                                requestId = "request-conflict",
                                templateId = "tpl-conflict",
                            ).copy(
                                entryKind = QuickEntryKind.INCOME,
                                categoryId = CategoryId(incomeCategoryId),
                                amountMinor = 88_000L,
                                note = "三月工资",
                            )
                        } else {
                            validIntent(
                                intentId = "intent-conflict",
                                requestId = "request-conflict",
                                templateId = "tpl-conflict",
                            )
                        }
                    val pending =
                        assertIs<QuickEntryOneTapReserveResult.Reserved>(
                            adapter.reserveOneTapIntent(baseIntent, template.revision),
                        ).intent
                    val catalog = assertNotNull(SqlDelightCatalogStore(database, driver).load(ledgerId)).catalog
                    val currency = catalogCurrency(catalog, pending.accountId)
                    val conflictingAmount = if (income) Money.ofMinor(99_999L, currency) else Money.ofMinor(9_999L, currency)
                    val paymentTable = if (income) "income" else "expense"
                    val conflictTransactionId =
                        if (income) {
                            val result =
                                assertIs<ConfirmedManualIncomeResult.Created>(
                                    realIncomeExecute(database, driver, catalog, "conflict")
                                        .execute(incomeRequestFor(pending, catalog).copy(amount = conflictingAmount)),
                                )
                            result.receipt.transactionId.value
                        } else {
                            val result =
                                assertIs<ConfirmedManualExpenseResult.Created>(
                                    realExpenseExecute(database, driver, catalog, "conflict")
                                        .execute(expenseRequestFor(pending, catalog).copy(amount = conflictingAmount)),
                                )
                            result.receipt.transactionId.value
                        }
                    assertEquals(
                        1L,
                        queryCount(
                            driver,
                            "SELECT count(*) FROM manual_${paymentTable}_request WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-conflict' AND amount_minor = ${conflictingAmount.minorUnits}",
                        ),
                    )
                    assertEquals(
                        1L,
                        queryCount(
                            driver,
                            "SELECT count(*) FROM confirmed_${paymentTable}_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-conflict' AND transaction_id = '$conflictTransactionId'",
                        ),
                    )
                    var commitCalls = 0
                    val coordinator =
                        QuickEntryOneTapCoordinator(
                            templates = adapter,
                            confirmedExpense = forbidExpense { commitCalls += 1 },
                            confirmedIncome = forbidIncome { commitCalls += 1 },
                            resolveExpense = ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                            resolveIncome = ResolveManualIncomeCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
                            clock = LedgerClock { Instant.parse("2026-03-07T04:00:00Z") },
                            nextIntentId = { error("conflict recovery must not mint intent ids") },
                            nextRequestId = { error("conflict recovery must not mint request ids") },
                        )
                    when (mode) {
                        0 -> {
                            val blockedCommit =
                                assertNotNull(
                                    adapter.updateOneTapIntentStateGuarded(
                                        ledgerId = ledgerId,
                                        expected = pending,
                                        expectedState = QuickEntryOneTapIntentState.PENDING_DISPATCH,
                                        state = QuickEntryOneTapIntentState.COMMITTED,
                                        resultingTransactionId = TransactionId(conflictTransactionId),
                                        updatedAt = stamp,
                                    ),
                                )
                            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, blockedCommit.state)
                            assertNull(blockedCommit.resultingTransactionId)
                            val abandoned = coordinator.abandonIntent(ledgerId, pending)
                            assertFalse(abandoned is QuickEntryOneTapOutcome.Committed)
                            val terminal = assertIs<QuickEntryOneTapOutcome.FailedDefinite>(abandoned)
                            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, terminal.intent.state)
                            assertNull(terminal.intent.resultingTransactionId)
                            val persisted = assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId))
                            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, persisted.state)
                            assertNull(persisted.resultingTransactionId)
                        }
                        1 -> {
                            val checked = coordinator.recheck(ledgerId, pending, catalog)
                            assertFalse(checked is QuickEntryOneTapRecheckOutcome.Committed)
                            val conflict = assertIs<QuickEntryOneTapRecheckOutcome.SnapshotConflict>(checked)
                            assertEquals(pending, conflict.intent)
                            val recovered = coordinator.recoverPending(ledgerId, pending, catalog)
                            assertFalse(recovered is QuickEntryOneTapOutcome.Committed)
                            assertIs<QuickEntryOneTapOutcome.Failed>(recovered)
                            val persisted = assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId))
                            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, persisted.state)
                            assertNull(persisted.resultingTransactionId)
                        }
                        else -> {
                            val recovered = coordinator.recoverPending(ledgerId, pending, emptyCatalog())
                            assertFalse(recovered is QuickEntryOneTapOutcome.Committed)
                            assertIs<QuickEntryOneTapOutcome.Failed>(recovered)
                            val checked = coordinator.recheck(ledgerId, pending, emptyCatalog())
                            assertFalse(checked is QuickEntryOneTapRecheckOutcome.Committed)
                            assertIs<QuickEntryOneTapRecheckOutcome.SnapshotConflict>(checked)
                            val persisted = assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId))
                            assertEquals(QuickEntryOneTapIntentState.PENDING_DISPATCH, persisted.state)
                            assertNull(persisted.resultingTransactionId)

                            driver.execute(
                                null,
                                "UPDATE quick_entry_one_tap_intent SET state = 'FAILED_DEFINITE', resulting_transaction_id = NULL WHERE ledger_id = '${ledgerId.value}' AND intent_id = 'intent-conflict'",
                                0,
                            )
                            val legacy = assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId))
                            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, legacy.state)
                            val repaired = coordinator.recheck(ledgerId, legacy, emptyCatalog())
                            assertFalse(repaired is QuickEntryOneTapRecheckOutcome.Committed)
                            assertIs<QuickEntryOneTapRecheckOutcome.FailedDefinite>(repaired)
                            val stillLegacy = assertNotNull(adapter.findOneTapIntent(ledgerId, pending.intentId))
                            assertEquals(QuickEntryOneTapIntentState.FAILED_DEFINITE, stillLegacy.state)
                            assertNull(stillLegacy.resultingTransactionId)
                        }
                    }
                    assertEquals(0, commitCalls)
                    assertEquals(
                        1L,
                        queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE ledger_id = '${ledgerId.value}'"),
                    )
                    assertEquals(
                        1L,
                        queryCount(
                            driver,
                            "SELECT count(*) FROM confirmed_${paymentTable}_receipt WHERE ledger_id = '${ledgerId.value}' AND request_id = 'request-conflict'",
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun unauthorizedOneTapUpdateIsRejectedBeforeSqliteCheckConstraint() {
        withAdapter { _, driver, adapter ->
            val stamp = Instant.parse("2026-03-07T02:00:00Z")
            val original =
                assertIs<QuickEntryTemplateSaveResult.Saved>(
                    adapter.createTemplate(ledgerId, oneTapDraft(), "tpl-one-tap-auth", stamp),
                ).template
            val rejected =
                assertIs<QuickEntryTemplateSaveResult.Rejected>(
                    adapter.updateTemplate(
                        ledgerId,
                        "tpl-one-tap-auth",
                        original.toDraft().copy(oneTapAuthorized = false),
                        expectedRevision = original.revision,
                        now = stamp,
                    ),
                )
            assertTrue(QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED in rejected.issues)
            assertEquals(original, adapter.findTemplate(ledgerId, "tpl-one-tap-auth"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM quick_entry_template WHERE ledger_id = '${ledgerId.value}' AND template_id = 'tpl-one-tap-auth' AND execution_mode = 'ONE_TAP' AND one_tap_authorized = 1 AND revision = 1",
                ),
            )
        }
    }

    private fun forbidExpense(onCall: () -> Unit = {}): ExecuteConfirmedManualExpense =
        ExecuteConfirmedManualExpense(
            commitPort =
                ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
                    onCall()
                    error("expense must not commit")
                },
            idSource = ConfirmedManualExpenseIdSource { error("expense ids must not be minted") },
            createFormalTransaction = ConfirmedExpenseTransactionFactory { _, _ -> error("expense must not be built") },
        )

    private fun forbidIncome(onCall: () -> Unit = {}): ExecuteConfirmedManualIncome =
        ExecuteConfirmedManualIncome(
            commitPort =
                ConfirmedManualIncomeCommitPort { _, _, _, _, _ ->
                    onCall()
                    error("income must not commit")
                },
            idSource = ConfirmedManualIncomeIdSource { error("income ids must not be minted") },
            createFormalTransaction = ConfirmedIncomeTransactionFactory { _, _ -> error("income must not be built") },
        )

    private fun realExpenseExecute(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        catalog: LedgerCatalog,
        idPrefix: String,
        beforeCommit: () -> Unit = {},
        onCommitInvocation: () -> Unit = {},
        failFactory: Boolean = false,
    ): ExecuteConfirmedManualExpense {
        val realPort = SqlDelightConfirmedManualExpenseCommitPort(database, driver)
        return ExecuteConfirmedManualExpense(
            commitPort =
                ConfirmedManualExpenseCommitPort { identity, snapshot, createdAt, _, create ->
                    onCommitInvocation()
                    beforeCommit()
                    realPort.commitOnce(identity, snapshot, createdAt, null, create)
                },
            idSource =
                ConfirmedManualExpenseIdSource {
                    ConfirmedManualExpenseCommitIds(
                        ConfirmationId("confirmation-$idPrefix"),
                        AssetPaidOrdinaryExpenseIds(
                            TransactionId("tx-$idPrefix"),
                            TransactionVersionId("version-$idPrefix"),
                            PostingSetId("set-$idPrefix"),
                            PostingId("posting-$idPrefix-expense"),
                            PostingId("posting-$idPrefix-asset"),
                        ),
                    )
                },
            createFormalTransaction =
                ConfirmedExpenseTransactionFactory { request, commitIds ->
                    if (failFactory) {
                        DomainResult.Failure(DomainViolation.InvalidCatalog)
                    } else {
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
                                DomainResult.Success(ConfirmedManualExpenseCommit(commitIds.confirmationId, created.value))
                        }
                    }
                },
        )
    }

    private fun realIncomeExecute(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        catalog: LedgerCatalog,
        idPrefix: String,
        beforeCommit: () -> Unit = {},
        onCommitInvocation: () -> Unit = {},
        failFactory: Boolean = false,
    ): ExecuteConfirmedManualIncome {
        val realPort = SqlDelightConfirmedManualIncomeCommitPort(database, driver)
        return ExecuteConfirmedManualIncome(
            commitPort =
                ConfirmedManualIncomeCommitPort { identity, snapshot, createdAt, _, create ->
                    onCommitInvocation()
                    beforeCommit()
                    realPort.commitOnce(identity, snapshot, createdAt, null, create)
                },
            idSource =
                ConfirmedManualIncomeIdSource {
                    ConfirmedManualIncomeCommitIds(
                        ConfirmationId("confirmation-$idPrefix"),
                        AssetReceivedOrdinaryIncomeIds(
                            TransactionId("tx-$idPrefix"),
                            TransactionVersionId("version-$idPrefix"),
                            PostingSetId("set-$idPrefix"),
                            PostingId("posting-$idPrefix-receiving"),
                            PostingId("posting-$idPrefix-income"),
                        ),
                    )
                },
            createFormalTransaction =
                ConfirmedIncomeTransactionFactory { request, commitIds ->
                    if (failFactory) {
                        DomainResult.Failure(DomainViolation.InvalidCatalog)
                    } else {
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
                                DomainResult.Success(ConfirmedManualIncomeCommit(commitIds.confirmationId, created.value))
                        }
                    }
                },
        )
    }

    private fun raceIntent(income: Boolean): QuickEntryOneTapIntent =
        if (income) {
            val stamp = Instant.parse("2026-03-07T03:00:00Z")
            QuickEntryOneTapIntent(
                ledgerId = ledgerId,
                intentId = "intent-race",
                templateId = "tpl-race",
                requestId = RequestId("request-race"),
                entryKind = QuickEntryKind.INCOME,
                accountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID),
                categoryId = CategoryId(incomeCategoryId),
                amountMinor = 88_000L,
                currencyCode = "CNY",
                note = "三月工资",
                occurredAt = stamp,
                state = QuickEntryOneTapIntentState.PENDING_DISPATCH,
                resultingTransactionId = null,
                createdAt = stamp,
                updatedAt = stamp,
            )
        } else {
            validIntent(intentId = "intent-race", requestId = "request-race", templateId = "tpl-race")
        }

    private fun emptyCatalog(): LedgerCatalog =
        when (val created = LedgerCatalog.create(emptyList(), emptyList())) {
            is DomainResult.Success -> created.value
            is DomainResult.Failure -> error("empty catalog must be valid")
        }

    private fun catalogCurrency(
        catalog: LedgerCatalog,
        accountId: AccountId,
    ): CurrencyUnit =
        catalog.accounts.firstOrNull { it.id == accountId && it.ledgerId == ledgerId }?.currency
            ?: error("missing catalog account for intent")

    private fun expenseRequestFor(
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): ExplicitlyConfirmedManualExpense =
        ExplicitlyConfirmedManualExpense(
            ledgerId = intent.ledgerId,
            requestId = intent.requestId,
            amount = Money.ofMinor(intent.amountMinor, catalogCurrency(catalog, intent.accountId)),
            categoryId = intent.categoryId,
            paymentAccountId = intent.accountId,
            occurredAt = intent.occurredAt,
            note = intent.note.orEmpty(),
            tagIds = emptySet(),
            merchantId = null,
            createdAt = intent.createdAt,
            confirmation = ExplicitManualSave,
        )

    private fun incomeRequestFor(
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): ExplicitlyConfirmedManualIncome =
        ExplicitlyConfirmedManualIncome(
            ledgerId = intent.ledgerId,
            requestId = intent.requestId,
            amount = Money.ofMinor(intent.amountMinor, catalogCurrency(catalog, intent.accountId)),
            categoryId = intent.categoryId,
            receivingAccountId = intent.accountId,
            occurredAt = intent.occurredAt,
            note = intent.note.orEmpty(),
            tagIds = emptySet(),
            merchantId = null,
            createdAt = intent.createdAt,
            confirmation = ExplicitManualSave,
        )

    private fun racingTemplatePort(adapter: SqlDelightQuickEntryTemplateAdapter): QuickEntryTemplatePort =
        object : QuickEntryTemplatePort by adapter {
            private var armed = true

            override fun updateOneTapIntentStateGuarded(
                ledgerId: LedgerId,
                expected: QuickEntryOneTapIntent,
                expectedState: QuickEntryOneTapIntentState,
                state: QuickEntryOneTapIntentState,
                resultingTransactionId: TransactionId?,
                updatedAt: Instant,
            ): QuickEntryOneTapIntent? {
                if (armed && state != QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    armed = false
                    adapter.updateOneTapIntentState(
                        ledgerId = ledgerId,
                        intentId = expected.intentId,
                        state = QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        resultingTransactionId = null,
                        updatedAt = updatedAt,
                    )
                }
                return adapter.updateOneTapIntentStateGuarded(
                    ledgerId = ledgerId,
                    expected = expected,
                    expectedState = expectedState,
                    state = state,
                    resultingTransactionId = resultingTransactionId,
                    updatedAt = updatedAt,
                )
            }
        }

    private fun withAdapter(
        seed: CatalogSeed = defaultCatalogSeed(),
        block: (LedgerDatabase, JdbcSqliteDriver, SqlDelightQuickEntryTemplateAdapter) -> Unit,
    ) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, properties())
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            SqlDelightCatalogStore(database, driver).bootstrap(ledgerId, seed)
            block(database, driver, SqlDelightQuickEntryTemplateAdapter(database))
        } finally {
            driver.close()
        }
    }

    private fun readJournalMode(
        driver: JdbcSqliteDriver,
        pragma: String,
    ): String? {
        var mode: String? = null
        driver
            .executeQuery(
                null,
                pragma,
                { cursor ->
                    if (cursor.next().value) mode = cursor.getString(0)
                    QueryResult.Unit
                },
                0,
                null,
            ).value
        return mode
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
