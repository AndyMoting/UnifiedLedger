package com.unifiedledger.ui.shell

import com.unifiedledger.domain.LedgerId

/** Optional ledger-scoped external store for the frozen UnknownCommit snapshot. */
interface DarkEntryFrozenSnapshotStore {
    fun read(ledgerId: LedgerId?): DarkEntryFrozenSnapshot?

    /**
     * Restoration read used before the current ledger id is known (controller init or the start
     * of `loadOptions()`), so an unresolved frozen identity stays reachable even when options
     * loading fails. Ledger-scoped stores that can return their single pending snapshot override
     * this; the default defers to an unscoped [read].
     */
    fun readPending(): DarkEntryFrozenSnapshot? = read(null)

    fun write(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    )
}

/** Process-local store Wave 2 can hoist into the shell until a durable implementation is wired. */
class InMemoryDarkEntryFrozenSnapshotStore : DarkEntryFrozenSnapshotStore {
    private val byLedger = mutableMapOf<String?, DarkEntryFrozenSnapshot>()

    override fun read(ledgerId: LedgerId?): DarkEntryFrozenSnapshot? = byLedger[ledgerId?.value]

    override fun readPending(): DarkEntryFrozenSnapshot? = if (byLedger.containsKey(null)) byLedger[null] else byLedger.values.singleOrNull()

    override fun write(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    ) {
        if (snapshot == null) {
            byLedger.remove(ledgerId?.value)
        } else {
            byLedger[ledgerId?.value] = snapshot
        }
    }
}
