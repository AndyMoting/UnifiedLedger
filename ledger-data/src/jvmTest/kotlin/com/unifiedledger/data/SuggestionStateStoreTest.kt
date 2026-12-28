package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.LocalSuggestionSnapshot
import com.unifiedledger.application.SuggestionBudgetObservation
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionRuleId
import com.unifiedledger.application.SuggestionScope
import com.unifiedledger.application.evaluateLocalSuggestions
import com.unifiedledger.application.suggestionDedupeKey
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * B16 ledger-scoped suggestion state store evidence: exact mapping of dismiss/snooze/dedupe keys,
 * strict per-ledger isolation, one-shot emission, snooze expiry semantics, and the rule that
 * AppearancePreferences toggles are never persisted in SQLite.
 */
class SuggestionStateStoreTest {
    @Test
    fun saveAndLoadRoundTripsOnlyDismissalSnoozeAndDedupeKeys() {
        withStore { store, driver ->
            val ledgerA = LedgerId("ledger-store-a")
            val ledgerB = LedgerId("ledger-store-b")
            assertTrue(store.loadState(ledgerA).dismissedKeys.isEmpty())
            assertTrue(store.loadState(ledgerA).emittedKeys.isEmpty())
            assertTrue(store.loadState(ledgerA).snoozedUntilByKey.isEmpty())

            store.dismiss(ledgerA, "key-dismissed")
            store.snooze(ledgerA, "key-snoozed", 500_000L)
            store.markEmitted(ledgerA, "key-emitted", 300_000L)
            val loaded = store.loadState(ledgerA)
            assertEquals(setOf("key-dismissed"), loaded.dismissedKeys)
            assertEquals(mapOf("key-snoozed" to 500_000L), loaded.snoozedUntilByKey)
            assertEquals(setOf("key-emitted"), loaded.emittedKeys)
            assertEquals(true, loaded.suggestionsEnabled, "default device preference")
            assertEquals(false, loaded.reducedFrequency, "default device preference")
            assertTrue(store.loadState(ledgerB).dismissedKeys.isEmpty(), "strict ledger isolation")
            assertTrue(store.loadState(ledgerB).emittedKeys.isEmpty(), "strict ledger isolation")
            assertTrue(store.loadState(ledgerB).snoozedUntilByKey.isEmpty(), "strict ledger isolation")

            // saveState replaces the dismissal/snooze rows for this ledger and records emitted
            // keys; preference fields supplied in the in-memory state are ignored on read.
            val desired =
                SuggestionDismissState(
                    dismissedKeys = setOf("key-snoozed"),
                    snoozedUntilByKey = mapOf("key-emitted" to 900_000L),
                    suggestionsEnabled = false,
                    reducedFrequency = true,
                    emittedKeys = setOf("key-emitted", "key-new"),
                )
            store.saveState(ledgerA, desired, emittedAtEpochMs = 1_234_000L)
            val replaced = store.loadState(ledgerA)
            assertEquals(setOf("key-snoozed"), replaced.dismissedKeys)
            assertEquals(mapOf("key-emitted" to 900_000L), replaced.snoozedUntilByKey)
            assertEquals(setOf("key-emitted", "key-new"), replaced.emittedKeys)
            assertTrue(replaced.suggestionsEnabled, "SQLite never stores suggestionsEnabled")
            assertFalse(replaced.reducedFrequency, "SQLite never stores reducedFrequency")

            // Granular clear clears exactly one key and only on its ledger.
            store.clearDismissal(ledgerA, "key-snoozed")
            assertTrue(store.loadState(ledgerA).dismissedKeys.isEmpty())
            store.dismiss(ledgerB, "key-snoozed")
            store.clearDismissal(ledgerA, "key-snoozed")
            assertEquals(setOf("key-snoozed"), store.loadState(ledgerB).dismissedKeys)
            // Both tables remain free of any preference column.
            assertEquals(
                listOf("ledger_id", "dedupe_key", "dismissed", "snoozed_until_epoch_ms"),
                tableColumnNames(driver, "suggestion_dismissal"),
            )
            assertEquals(
                listOf("ledger_id", "dedupe_key", "emitted_at_epoch_ms"),
                tableColumnNames(driver, "suggestion_dedupe_state"),
            )
        }
    }

    @Test
    fun dismissedKeyStaysSuppressedEvenBeforeAnyEmission() {
        withStore { store, _ ->
            val ledger = LedgerId("ledger-store-dismiss")
            val snapshot = budgetSnapshot(ledger)
            val key = suggestionDedupeKey(snapshot.scope, SuggestionRuleId.BUDGET_CROSSED_OVER)
            store.dismiss(ledger, key)
            val state = store.loadState(ledger)
            assertEquals(setOf(key), state.dismissedKeys)
            assertTrue(state.emittedKeys.isEmpty())
            val suppressed = evaluateLocalSuggestions(snapshot, state, masked = false, nowEpochMs = 1_000L)
            assertTrue(suppressed.suggestions.isEmpty(), "dismissed is permanent even without an emitted row")
            assertTrue(suppressed.nextState.dismissedKeys.contains(key))
            assertTrue(suppressed.nextState.emittedKeys.isEmpty())
            store.saveState(ledger, suppressed.nextState, emittedAtEpochMs = 1_000L)
            assertTrue(store.loadState(ledger).emittedKeys.isEmpty())
        }
    }

    @Test
    fun evaluationPersistsEmissionOnceAndRepeatedRefreshEmitsNothing() {
        withStore { store, _ ->
            val ledger = LedgerId("ledger-store-once")
            val snapshot = budgetSnapshot(ledger)
            val first = evaluateLocalSuggestions(snapshot, store.loadState(ledger), masked = false, nowEpochMs = 1_000L)
            assertEquals(1, first.suggestions.size)
            assertEquals(SuggestionRuleId.BUDGET_CROSSED_OVER, first.suggestions.single().ruleId)
            assertEquals(1, first.nextState.emittedKeys.size)
            store.saveState(ledger, first.nextState, emittedAtEpochMs = 1_000L)
            val persisted = store.loadState(ledger)
            assertEquals(first.nextState.emittedKeys, persisted.emittedKeys)
            assertTrue(store.loadState(ledger).dismissedKeys.isEmpty())
            val second = evaluateLocalSuggestions(snapshot, persisted, masked = false, nowEpochMs = 2_000L)
            assertTrue(second.suggestions.isEmpty(), "one emission per dedupe key")
            assertEquals(persisted.emittedKeys, second.nextState.emittedKeys)
        }
    }

    @Test
    fun snoozeSuppressesUntilExpiryThenEmitsAndClearsSnoozeRow() {
        withStore { store, _ ->
            val ledger = LedgerId("ledger-store-snooze")
            val snapshot = budgetSnapshot(ledger)
            val key = suggestionDedupeKey(snapshot.scope, SuggestionRuleId.BUDGET_CROSSED_OVER)
            store.snooze(ledger, key, untilEpochMs = 2_000L)
            val before = evaluateLocalSuggestions(snapshot, store.loadState(ledger), masked = false, nowEpochMs = 1_999L)
            assertTrue(before.suggestions.isEmpty(), "snoozed key is suppressed before its expiry")
            assertEquals(2_000L, before.nextState.snoozedUntilByKey[key])

            val atExpiry = evaluateLocalSuggestions(snapshot, store.loadState(ledger), masked = false, nowEpochMs = 2_000L)
            assertEquals(1, atExpiry.suggestions.size, "snooze expires at now == until")
            assertEquals(key, atExpiry.suggestions.single().dedupeKey)
            assertFalse(atExpiry.nextState.snoozedUntilByKey.containsKey(key))
            assertTrue(atExpiry.nextState.emittedKeys.contains(key))
            store.saveState(ledger, atExpiry.nextState, emittedAtEpochMs = 2_000L)
            val loaded = store.loadState(ledger)
            assertTrue(loaded.snoozedUntilByKey.isEmpty(), "the persisted snooze row is cleared")
            assertEquals(setOf(key), loaded.emittedKeys)
            assertTrue(
                evaluateLocalSuggestions(snapshot, loaded, masked = false, nowEpochMs = 2_001L).suggestions.isEmpty(),
                "after emission the same key never fires again",
            )
        }
    }

    @Test
    fun storeOperationsAndEvaluationStayIsolatedPerLedger() {
        withStore { store, _ ->
            val ledgerA = LedgerId("ledger-store-isolation-a")
            val ledgerB = LedgerId("ledger-store-isolation-b")
            val snapshotA = budgetSnapshot(ledgerA)
            val snapshotB = budgetSnapshot(ledgerB)
            val keyA = suggestionDedupeKey(snapshotA.scope, SuggestionRuleId.BUDGET_CROSSED_OVER)
            val keyB = suggestionDedupeKey(snapshotB.scope, SuggestionRuleId.BUDGET_CROSSED_OVER)
            store.dismiss(ledgerA, keyA)
            store.markEmitted(ledgerB, keyB, 5_000L)
            assertTrue(
                evaluateLocalSuggestions(snapshotA, store.loadState(ledgerA), masked = false, nowEpochMs = 5_000L).suggestions.isEmpty(),
            )
            assertTrue(
                evaluateLocalSuggestions(snapshotB, store.loadState(ledgerB), masked = false, nowEpochMs = 5_000L).suggestions.isEmpty(),
                "B is suppressed by its own emitted key, never by A's dismissal",
            )
            val ledgerC = LedgerId("ledger-store-isolation-c")
            val snapshotC = budgetSnapshot(ledgerC)
            assertEquals(
                1,
                evaluateLocalSuggestions(snapshotC, store.loadState(ledgerC), masked = false, nowEpochMs = 5_000L).suggestions.size,
                "neither A nor B's state leaks into C",
            )
            store.clearDismissal(ledgerB, keyA)
            assertEquals(setOf(keyA), store.loadState(ledgerA).dismissedKeys)
            store.clearDismissal(ledgerA, keyA)
            assertTrue(store.loadState(ledgerA).dismissedKeys.isEmpty())
            assertEquals(setOf(keyB), store.loadState(ledgerB).emittedKeys)
            assertEquals(1, evaluateLocalSuggestions(snapshotA, store.loadState(ledgerA), masked = false, nowEpochMs = 5_000L).suggestions.size)
        }
    }

    @Test
    fun preferencesTogglesAreNeverPersistedAndDisabledReturnsNoSuggestions() {
        withStore { store, _ ->
            val ledger = LedgerId("ledger-store-prefs")
            val snapshot = budgetSnapshot(ledger)
            store.saveState(
                ledger,
                SuggestionDismissState(suggestionsEnabled = false, reducedFrequency = true),
                emittedAtEpochMs = 1_000L,
            )
            val loaded = store.loadState(ledger)
            assertTrue(loaded.suggestionsEnabled)
            assertFalse(loaded.reducedFrequency)
            assertTrue(loaded.dismissedKeys.isEmpty())
            assertTrue(loaded.snoozedUntilByKey.isEmpty())
            assertTrue(loaded.emittedKeys.isEmpty())
            val disabled = evaluateLocalSuggestions(snapshot, loaded.withSuggestionsEnabled(false), masked = false, nowEpochMs = 1_000L)
            assertTrue(disabled.suggestions.isEmpty())
            assertTrue(disabled.nextState.emittedKeys.isEmpty())
        }
    }

    private fun budgetSnapshot(ledgerId: LedgerId): LocalSuggestionSnapshot =
        LocalSuggestionSnapshot(
            scope = SuggestionScope(ledgerId = ledgerId, periodKey = "2026-03", currencyCode = "CNY"),
            budgets = listOf(SuggestionBudgetObservation(limitMinorUnits = 10_000L, netExpenseMinorUnits = 12_000L)),
        )

    private fun withStore(block: (SqlDelightSuggestionStateStore, JdbcSqliteDriver) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            block(SqlDelightSuggestionStateStore(database), driver)
        } finally {
            driver.close()
        }
    }
}
