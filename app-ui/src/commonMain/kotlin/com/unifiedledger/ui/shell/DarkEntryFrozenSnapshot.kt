package com.unifiedledger.ui.shell

import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.LedgerId

/**
 * The exact request identity frozen on an UnknownCommit. The controller never mints a new request
 * id while this is non-null and never retries automatically; only an explicit user re-check that
 * confirms the landing clears it. Dismissal, reset and ledger reload never release it.
 */
sealed interface DarkEntryFrozenUnknown {
    val requestId: RequestId

    data class Refund(
        override val requestId: RequestId,
        val attemptedFingerprint: String,
    ) : DarkEntryFrozenUnknown

    data class Lending(
        override val requestId: RequestId,
        val snapshot: ManualLendingRequestSnapshot,
    ) : DarkEntryFrozenUnknown
}

/**
 * Lifecycle-stable snapshot of an unresolved UnknownCommit. It is persisted through
 * `rememberSaveable` (custom Saver) and an optional ledger-scoped external store so an Activity
 * recreation or a re-opened sheet rehydrates the frozen request identity together with the draft.
 * While a snapshot is present the controller never clears the frozen state and never mints a fresh
 * request id until an explicit manual re-check confirms the landing.
 */
sealed interface DarkEntryFrozenSnapshot {
    val ledgerId: String?
    val requestId: String
    val generationKey: String

    data class Refund(
        override val ledgerId: String?,
        override val requestId: String,
        val attemptedFingerprint: String,
        override val generationKey: String = "",
    ) : DarkEntryFrozenSnapshot

    data class Lending(
        override val ledgerId: String?,
        override val requestId: String,
        val snapshot: ManualLendingRequestSnapshot,
        override val generationKey: String = "",
    ) : DarkEntryFrozenSnapshot

    fun toFrozenUnknown(): DarkEntryFrozenUnknown? =
        when (this) {
            is Refund -> {
                if (requestId.isEmpty() || attemptedFingerprint.isEmpty()) {
                    null
                } else {
                    DarkEntryFrozenUnknown.Refund(RequestId(requestId), attemptedFingerprint)
                }
            }
            is Lending -> {
                if (requestId.isEmpty()) {
                    null
                } else {
                    DarkEntryFrozenUnknown.Lending(RequestId(requestId), snapshot)
                }
            }
        }

    fun encode(): String = encodeFrozenSnapshot(this)

    companion object {
        fun decodeOrNull(encoded: String): DarkEntryFrozenSnapshot? = decodeFrozenSnapshotOrNull(encoded)
    }
}

internal fun DarkEntryFrozenUnknown.toSnapshot(
    ledgerId: LedgerId? = null,
    generationKey: String = "",
): DarkEntryFrozenSnapshot =
    when (this) {
        is DarkEntryFrozenUnknown.Refund ->
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerId?.value,
                requestId = requestId.value,
                attemptedFingerprint = attemptedFingerprint,
                generationKey = generationKey,
            )
        is DarkEntryFrozenUnknown.Lending ->
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = (ledgerId ?: snapshot.ledgerId).value,
                requestId = requestId.value,
                snapshot = snapshot,
                generationKey = generationKey,
            )
    }
