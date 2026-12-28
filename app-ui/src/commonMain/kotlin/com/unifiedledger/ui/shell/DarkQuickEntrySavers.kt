package com.unifiedledger.ui.shell

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId

/** Persists the frozen UnknownCommit identity alongside the rememberSaveable entry draft. */
internal val DARK_FROZEN_SNAPSHOT_SAVER: Saver<DarkEntryFrozenSnapshot?, String> =
    Saver(
        save = { snapshot -> snapshot?.encode() ?: "" },
        restore = { encoded -> if (encoded.isEmpty()) null else DarkEntryFrozenSnapshot.decodeOrNull(encoded) },
    )

/** String-list saver for the quick-entry selected tag ids. */
internal val DARK_SELECTED_TAG_IDS_SAVER: Saver<Set<String>, ArrayList<String>> =
    Saver(
        save = { ids -> ArrayList<String>().apply { addAll(ids) } },
        restore = { saved -> saved.toSet() },
    )

private fun darkSavedNullable(value: String?): String = if (value == null) "0" else "1$value"

private fun darkRestoredNullable(value: String): String? = if (value.startsWith("1")) value.substring(1) else null

/**
 * Lossless string encoding of every [DarkQuickEntryPrefill] field. Empty strings and null remain
 * distinct, so a restored template prefill is exactly equal to the one that opened the sheet.
 */
internal fun darkQuickEntryPrefillSaveValues(prefill: DarkQuickEntryPrefill?): List<String> {
    // The null form carries the same fixed arity as the non-null form (9 slots), so the shell
    // state's 7 + 9 layout never shifts and its from-save-values guard always accepts both.
    if (prefill == null) return listOf("0", "", "", "", "", "", "", "", "")
    return listOf(
        "1",
        prefill.kind.name,
        darkSavedNullable(prefill.sourceAccountId?.value),
        darkSavedNullable(prefill.destinationAccountId?.value),
        darkSavedNullable(prefill.categoryId?.value),
        darkSavedNullable(prefill.amountMinor?.toString()),
        darkSavedNullable(prefill.currencyCode),
        darkSavedNullable(prefill.note),
        darkSavedNullable(prefill.notice),
    )
}

internal fun darkQuickEntryPrefillFromSaveValues(values: List<String>): DarkQuickEntryPrefill? {
    if (values.size != 9 || values[0] != "1") return null
    return try {
        DarkQuickEntryPrefill(
            kind = DarkEntryKind.valueOf(values[1]),
            sourceAccountId = darkRestoredNullable(values[2])?.let(::AccountId),
            destinationAccountId = darkRestoredNullable(values[3])?.let(::AccountId),
            categoryId = darkRestoredNullable(values[4])?.let(::CategoryId),
            amountMinor = darkRestoredNullable(values[5])?.toLong(),
            currencyCode = darkRestoredNullable(values[6]),
            note = darkRestoredNullable(values[7]),
            notice = darkRestoredNullable(values[8]),
        )
    } catch (_: Exception) {
        null
    }
}

/** Saveable holder for a template prefill, used when the sheet is recreated. */
internal val DARK_QUICK_ENTRY_PREFILL_SAVER: Saver<DarkQuickEntryPrefill?, ArrayList<String>> =
    Saver(
        save = { prefill -> ArrayList(darkQuickEntryPrefillSaveValues(prefill)) },
        restore = { saved -> darkQuickEntryPrefillFromSaveValues(saved.toList()) },
    )

internal fun darkShellRemaining6SaveValues(state: DarkShellRemaining6State): List<String> =
    listOf(
        darkSavedNullable(state.annotationEditTransactionId),
        darkSavedNullable(state.routeReplacementTransactionId),
        if (state.routeReplacementActive) "1" else "0",
        if (state.showLendingPositions) "1" else "0",
        darkSavedNullable(state.quickEntryPrefillOriginalTransactionId),
        darkSavedNullable(state.quickEntryPrefillCounterpartyId),
        darkSavedNullable(state.quickEntryPrefillAccountId),
    ) + darkQuickEntryPrefillSaveValues(state.quickEntryPrefill)

internal fun darkShellRemaining6FromSaveValues(values: List<String>): DarkShellRemaining6State? {
    if (values.size != 16) return null
    return try {
        DarkShellRemaining6State().apply {
            annotationEditTransactionId = darkRestoredNullable(values[0])
            routeReplacementTransactionId = darkRestoredNullable(values[1])
            routeReplacementActive = values[2] == "1"
            showLendingPositions = values[3] == "1"
            quickEntryPrefillOriginalTransactionId = darkRestoredNullable(values[4])
            quickEntryPrefillCounterpartyId = darkRestoredNullable(values[5])
            quickEntryPrefillAccountId = darkRestoredNullable(values[6])
            quickEntryPrefill = darkQuickEntryPrefillFromSaveValues(values.drop(7))
        }
    } catch (_: Exception) {
        null
    }
}

/** Saves the whole shell generation-scoped state without losing the pending template prefill. */
internal val DARK_SHELL_REMAINING6_STATE_SAVER: Saver<DarkShellRemaining6State, Any> =
    listSaver(
        save = { state -> darkShellRemaining6SaveValues(state) },
        restore = { saved -> darkShellRemaining6FromSaveValues(saved.filterIsInstance<String>()) },
    )
