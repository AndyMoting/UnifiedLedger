package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.YearMonth

/** Which tab/surface opened the shared budget sheet. */
enum class BudgetEditSource {
    Ledger,
    Insights,
}

/**
 * Frozen identity of one budget sheet opening. The entry source, locked month, ledger identity,
 * recovery generation and monotonic open sequence travel together so a late response or a
 * restored ledger with the same id/month/revision can never impersonate the original target.
 */
data class BudgetEditTarget(
    val source: BudgetEditSource,
    val month: YearMonth,
    val ledgerId: LedgerId?,
    val recoveryGeneration: Int?,
    val openSequence: Long,
) {
    /** The tab this sheet opening originated from; dismissal always returns here. */
    val originTab: DarkShellTab
        get() =
            when (source) {
                BudgetEditSource.Ledger -> DarkShellTab.LEDGER
                BudgetEditSource.Insights -> DarkShellTab.INSIGHTS
            }
}

/** Pure auto-open rule: Ledger opens the total editor once after the first successful load. */
internal fun darkBudgetShouldAutoOpenTotal(
    autoOpenTotal: Boolean,
    autoOpenConsumed: Boolean,
    statePresent: Boolean,
    editingPresent: Boolean,
): Boolean = autoOpenTotal && !autoOpenConsumed && statePresent && !editingPresent

/**
 * Shared shell-level launcher for the one budget sheet. It freezes the target across report or
 * ledger reloads; only an explicit dismiss clears it. Re-entrant opens are ignored while a sheet
 * is already open so a recomposition cannot replace or re-open the active target.
 */
internal class DarkBudgetSheetLauncher {
    var target by mutableStateOf<BudgetEditTarget?>(null)
        private set

    private var nextSequence: Long = 0L

    val editingMonth: YearMonth?
        get() = target?.month

    val isOpen: Boolean
        get() = target != null

    fun open(
        month: YearMonth?,
        source: BudgetEditSource = BudgetEditSource.Insights,
        ledgerId: LedgerId? = null,
        recoveryGeneration: Int? = null,
    ) {
        if (target == null && month != null) {
            nextSequence += 1L
            target =
                BudgetEditTarget(
                    source = source,
                    month = month,
                    ledgerId = ledgerId,
                    recoveryGeneration = recoveryGeneration,
                    openSequence = nextSequence,
                )
        }
    }

    fun dismiss() {
        target = null
    }
}

/** Frozen identity of one budget scope whose last write outcome is still Unknown. */
internal data class DarkBudgetUnknownScopeKey(
    val ledgerId: LedgerId?,
    val recoveryGeneration: Int?,
    val month: YearMonth,
    val scopeKey: String,
)

/**
 * Session-scoped holder of unresolved `Unknown` budget writes. The ephemeral sheet controller is
 * recreated whenever the sheet is dismissed/reopened, so the freeze must live in the shell and be
 * keyed by `(ledgerId, recoveryGeneration, month, scope)`: an unknown write can never be
 * resubmitted for the same target until an authoritative read or explicit resolution clears it,
 * and a ledger/generation change never inherits the old scope's freeze.
 */
internal class DarkBudgetUnknownFreezeHolder {
    private val frozen = LinkedHashSet<DarkBudgetUnknownScopeKey>()

    constructor() : this(emptyList())

    internal constructor(initialFrozen: Collection<DarkBudgetUnknownScopeKey>) {
        frozen.addAll(initialFrozen)
    }

    fun freeze(
        ledgerId: LedgerId?,
        recoveryGeneration: Int?,
        month: YearMonth,
        scope: BudgetScope,
    ) {
        val key = DarkBudgetUnknownScopeKey(ledgerId, recoveryGeneration, month, budgetScopeKey(scope))
        // A different ledger/generation is a new target world: old unresolved entries must not
        // linger or match a reused id. Only same-world keys are retained.
        frozen.removeAll { existing ->
            existing.ledgerId != key.ledgerId || existing.recoveryGeneration != key.recoveryGeneration
        }
        frozen += key
    }

    fun isFrozen(
        ledgerId: LedgerId?,
        recoveryGeneration: Int?,
        month: YearMonth,
        scope: BudgetScope,
    ): Boolean = DarkBudgetUnknownScopeKey(ledgerId, recoveryGeneration, month, budgetScopeKey(scope)) in frozen

    fun frozenScopes(
        ledgerId: LedgerId?,
        recoveryGeneration: Int?,
        month: YearMonth,
    ): Set<String> =
        frozen
            .asSequence()
            .filter { key ->
                key.ledgerId == ledgerId && key.recoveryGeneration == recoveryGeneration && key.month == month
            }.map { key -> key.scopeKey }
            .toSet()

    /** Explicit user/authoritative resolution of one frozen scope. */
    fun resolve(
        ledgerId: LedgerId?,
        recoveryGeneration: Int?,
        month: YearMonth,
        scope: BudgetScope,
    ) {
        frozen.remove(DarkBudgetUnknownScopeKey(ledgerId, recoveryGeneration, month, budgetScopeKey(scope)))
    }

    /** Explicit authoritative resolution of every scope for one month. */
    fun resolveMonth(
        ledgerId: LedgerId?,
        recoveryGeneration: Int?,
        month: YearMonth,
    ) {
        frozen.removeAll { key ->
            key.ledgerId == ledgerId && key.recoveryGeneration == recoveryGeneration && key.month == month
        }
    }

    fun clearAll() {
        frozen.clear()
    }

    /** Drops every entry outside the current `(ledgerId, recoveryGeneration)` identity. */
    fun retainGeneration(
        ledgerId: LedgerId?,
        recoveryGeneration: Int?,
    ) {
        frozen.removeAll { key ->
            key.ledgerId != ledgerId || key.recoveryGeneration != recoveryGeneration
        }
    }

    /**
     * Stable encoding of every unresolved freeze key, hosted through a custom [Saver] so an
     * Activity/shell recreation restores the locks instead of losing dispatch uncertainty.
     */
    fun encode(): String =
        shellCodecJoinList(
            frozen.map { key ->
                shellCodecJoin(
                    listOf(
                        shellCodecNullable(key.ledgerId?.value),
                        shellCodecNullable(key.recoveryGeneration?.toString()),
                        key.month.year.toString(),
                        (key.month.month.ordinal + 1).toString(),
                        key.scopeKey,
                    ),
                )
            },
        )

    companion object {
        fun decode(encoded: String): DarkBudgetUnknownFreezeHolder? {
            val entries = shellCodecSplitList(encoded) ?: return null
            val restored = LinkedHashSet<DarkBudgetUnknownScopeKey>()
            for (entry in entries) {
                val fields = shellCodecSplit(entry) ?: return null
                if (fields.size != 5) return null
                if (!shellCodecIsValidNullable(fields[0]) || !shellCodecIsValidNullable(fields[1])) return null
                val ledgerId = shellCodecDecodeNullable(fields[0])?.let(::LedgerId)
                val recoveryGeneration =
                    shellCodecDecodeNullable(fields[1])?.let { raw ->
                        raw.toIntOrNull() ?: return null
                    }
                val year = fields[2].toIntOrNull() ?: return null
                val monthNumber = fields[3].toIntOrNull() ?: return null
                if (monthNumber !in 1..12) return null
                val scopeKey = fields[4]
                if (scopeKey.isEmpty()) return null
                restored +=
                    DarkBudgetUnknownScopeKey(
                        ledgerId = ledgerId,
                        recoveryGeneration = recoveryGeneration,
                        month = YearMonth(year, monthNumber),
                        scopeKey = scopeKey,
                    )
            }
            return DarkBudgetUnknownFreezeHolder(restored)
        }

        fun saver(): Saver<DarkBudgetUnknownFreezeHolder, String> =
            Saver(
                save = { holder -> holder.encode() },
                restore = { encoded -> decode(encoded) },
            )
    }
}

/**
 * Result of dismissing the shared budget sheet: the originating tab and the requested month that
 * must be restored into that tab's surface. A Ledger sheet restores Ledger's month; an Insights
 * sheet restores Insights' requested historical month without touching Ledger's month.
 */
internal data class DarkShellBudgetSheetDismissal(
    val originTab: DarkShellTab,
    val ledgerRequestedMonth: YearMonth?,
    val insightsRequestedMonth: YearMonth?,
)

internal fun darkShellBudgetSheetDismissal(
    closing: BudgetEditTarget,
    ledgerRequestedMonth: YearMonth?,
    insightsRequestedMonth: YearMonth?,
): DarkShellBudgetSheetDismissal =
    when (closing.source) {
        BudgetEditSource.Ledger ->
            DarkShellBudgetSheetDismissal(
                originTab = closing.originTab,
                ledgerRequestedMonth = closing.month,
                insightsRequestedMonth = insightsRequestedMonth,
            )
        BudgetEditSource.Insights ->
            DarkShellBudgetSheetDismissal(
                originTab = closing.originTab,
                ledgerRequestedMonth = ledgerRequestedMonth,
                insightsRequestedMonth = closing.month,
            )
    }
