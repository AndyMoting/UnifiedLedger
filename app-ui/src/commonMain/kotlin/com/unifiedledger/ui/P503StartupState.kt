package com.unifiedledger.ui

/**
 * Startup fail-closed state (spec section 8). The platform composition root owns the
 * driver/schema/create/open lifecycle, catches failures and exposes these states; the
 * shared UI renders them. Error state offers only Retry and Exit.
 */
sealed interface P503StartupState {
    data object Starting : P503StartupState

    data object Ready : P503StartupState

    /** LocalDatabaseUnavailable: the demo has exactly one startup failure mode. */
    data object StartupError : P503StartupState

    /**
     * P7-06 06.D (D-182; spec section 5.3): the pointerless-generations shape of the startup
     * failure (a `POINTER_MISSING` rejection with candidate generation directories on disk). The
     * composition root reaches it ONLY through the read-only recovery probe after a failed start -
     * the startup gates themselves are untouched - and the face offers the two user-confirmed
     * recovery actions of spec section 5.3 plus the plain retry/exit.
     */
    data class PointerRecovery(
        val state: PointerMissingRecoveryState,
    ) : P503StartupState
}
