package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.parseExactDecimal
import com.unifiedledger.domain.parseExactDecimalLenient

/** One detail field that can be edited inline without opening the full correction form. */
internal enum class DarkInlineField {
    AMOUNT,
    NOTE,
    MERCHANT,
    CATEGORY,
}

/** Where tapping one [DarkInlineField] leads: an inline draft editor or a compact picker. */
internal enum class DarkInlineEditRoute {
    INLINE_EDITOR,
    MERCHANT_PICKER,
    CATEGORY_PICKER,
}

/**
 * Pure single-draft state for inline detail editing (amount and note). Only one field may hold a
 * draft at a time; the expected transaction version pins the CAS token so a stale draft can never
 * overwrite a newer version.
 */
internal class DarkDetailInlineState {
    var activeField by mutableStateOf<DarkInlineField?>(null)
        private set

    var draftText by mutableStateOf("")
        private set

    var expectedVersion by mutableStateOf<TransactionVersionId?>(null)
        private set

    val isEditing: Boolean
        get() = activeField != null

    /**
     * Starts one inline draft. Refuses when editing is not allowed, when a draft for any field is
     * already open, or when [field] is routed to a picker instead of the inline editor.
     */
    fun beginEdit(
        field: DarkInlineField,
        seedText: String,
        version: TransactionVersionId,
        canEdit: Boolean,
    ): Boolean {
        if (!canEdit) return false
        if (activeField != null) return false
        if (darkDetailInlineRoute(field) != DarkInlineEditRoute.INLINE_EDITOR) return false
        activeField = field
        draftText = seedText
        expectedVersion = version
        return true
    }

    fun updateDraft(text: String) {
        if (activeField != null) draftText = text
    }

    fun cancel() {
        activeField = null
        draftText = ""
        expectedVersion = null
    }

    /**
     * Clears an open draft when the loaded transaction version moved on. Returns true only when an
     * active draft was actually discarded, so callers can also drop transient edit messages.
     */
    fun invalidateIfVersionChanged(currentVersion: TransactionVersionId?): Boolean {
        if (currentVersion == null) return false
        if (activeField == null) return false
        if (expectedVersion == currentVersion) return false
        cancel()
        return true
    }
}

/** Filters an amount input to ASCII digits with at most one decimal point; no binary floating point. */
internal fun darkInlineAmountInput(incoming: String): String {
    val builder = StringBuilder(incoming.length)
    var dotSeen = false
    for (character in incoming) {
        when {
            character in '0'..'9' -> builder.append(character)
            character == '.' && !dotSeen -> {
                dotSeen = true
                builder.append(character)
            }
        }
    }
    return builder.toString()
}

/**
 * Exact minor-unit value of an inline amount draft, reusing the strict-then-lenient exact decimal
 * parsers. `null` for blank, malformed, non-positive or over-precise input.
 */
internal fun darkInlineAmountMinorUnits(
    amountText: String,
    currency: CurrencyUnit?,
): Long? {
    val unit = currency ?: return null
    val trimmed = amountText.trim()
    if (trimmed.isEmpty()) return null
    val minorUnits =
        parseExactDecimal(trimmed, unit.precision)
            ?: parseExactDecimalLenient(trimmed, unit.precision)
            ?: return null
    return minorUnits.takeIf { it > 0L }
}

internal fun darkInlineAmountValid(
    amountText: String,
    currency: CurrencyUnit?,
): Boolean = darkInlineAmountMinorUnits(amountText, currency) != null
