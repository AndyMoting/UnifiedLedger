package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId

/*
 * B16 (T18): ledger-scoped persistence port for local suggestion dismiss/snooze/dedupe state.
 *
 * Only the ledger-scoped dismissedKeys, snoozedUntilByKey and emittedKeys live in SQLite.
 * suggestionsEnabled and reducedFrequency are device appearance preferences and are never
 * persisted here; loadState therefore returns their documented defaults.
 */
interface SuggestionStateStore {
    fun loadState(ledgerId: LedgerId): SuggestionDismissState

    /** Replaces the ledger's dismissal/snooze rows with [state] and records its emitted keys. */
    fun saveState(
        ledgerId: LedgerId,
        state: SuggestionDismissState,
        emittedAtEpochMs: Long,
    )

    fun dismiss(
        ledgerId: LedgerId,
        dedupeKey: String,
    )

    fun snooze(
        ledgerId: LedgerId,
        dedupeKey: String,
        untilEpochMs: Long,
    )

    fun clearDismissal(
        ledgerId: LedgerId,
        dedupeKey: String,
    )

    fun markEmitted(
        ledgerId: LedgerId,
        dedupeKey: String,
        emittedAtEpochMs: Long,
    )
}
