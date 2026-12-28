package com.unifiedledger.data

import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionStateStore
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * B16 (T18): SQLite-backed ledger-scoped local suggestion state (v47). Only dismissedKeys,
 * snoozedUntilByKey and emittedKeys are mapped; suggestionsEnabled and reducedFrequency remain
 * device appearance preferences and are never persisted in SQLite.
 */
class SqlDelightSuggestionStateStore(
    private val database: LedgerDatabase,
) : SuggestionStateStore {
    override fun loadState(ledgerId: LedgerId): SuggestionDismissState {
        val dismissed = mutableSetOf<String>()
        val snoozed = mutableMapOf<String, Long>()
        for (row in database.ledgerQueries.selectSuggestionDismissalsForLedger(ledgerId.value).executeAsList()) {
            if (row.dismissed != 0L) {
                dismissed += row.dedupe_key
            } else {
                row.snoozed_until_epoch_ms?.let { until -> snoozed[row.dedupe_key] = until }
            }
        }
        val emitted =
            database.ledgerQueries
                .selectSuggestionDedupeStateForLedger(ledgerId.value)
                .executeAsList()
                .map { row -> row.dedupe_key }
                .toSet()
        return SuggestionDismissState(
            dismissedKeys = dismissed,
            snoozedUntilByKey = snoozed,
            emittedKeys = emitted,
        )
    }

    override fun saveState(
        ledgerId: LedgerId,
        state: SuggestionDismissState,
        emittedAtEpochMs: Long,
    ) {
        database.transaction {
            val desiredDismissed = state.dismissedKeys
            val desiredSnoozed = state.snoozedUntilByKey.filterKeys { key -> key !in desiredDismissed }
            val desiredKeys = desiredDismissed + desiredSnoozed.keys
            val current =
                database.ledgerQueries
                    .selectSuggestionDismissalsForLedger(ledgerId.value)
                    .executeAsList()
            for (row in current) {
                if (row.dedupe_key !in desiredKeys) {
                    database.ledgerQueries.deleteSuggestionDismissal(ledgerId.value, row.dedupe_key)
                }
            }
            for (key in desiredDismissed) {
                database.ledgerQueries.upsertSuggestionDismissal(ledgerId.value, key, DISMISSED, null)
            }
            for ((key, until) in desiredSnoozed) {
                database.ledgerQueries.upsertSuggestionDismissal(ledgerId.value, key, NOT_DISMISSED, until)
            }
            for (key in state.emittedKeys) {
                database.ledgerQueries.markSuggestionEmitted(ledgerId.value, key, emittedAtEpochMs)
            }
        }
    }

    override fun dismiss(
        ledgerId: LedgerId,
        dedupeKey: String,
    ) {
        database.ledgerQueries.upsertSuggestionDismissal(ledgerId.value, dedupeKey, DISMISSED, null)
    }

    override fun snooze(
        ledgerId: LedgerId,
        dedupeKey: String,
        untilEpochMs: Long,
    ) {
        database.ledgerQueries.upsertSuggestionDismissal(ledgerId.value, dedupeKey, NOT_DISMISSED, untilEpochMs)
    }

    override fun clearDismissal(
        ledgerId: LedgerId,
        dedupeKey: String,
    ) {
        database.ledgerQueries.deleteSuggestionDismissal(ledgerId.value, dedupeKey)
    }

    override fun markEmitted(
        ledgerId: LedgerId,
        dedupeKey: String,
        emittedAtEpochMs: Long,
    ) {
        database.ledgerQueries.markSuggestionEmitted(ledgerId.value, dedupeKey, emittedAtEpochMs)
    }

    private companion object {
        const val DISMISSED: Long = 1L

        const val NOT_DISMISSED: Long = 0L
    }
}
