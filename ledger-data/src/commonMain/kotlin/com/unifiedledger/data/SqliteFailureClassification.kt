package com.unifiedledger.data

/**
 * The frozen `transaction_void_fact` guard messages (sequence/alternation/append-only).
 *
 * Deliberately brittle and acknowledged as such: the JDBC SQLite driver surfaces a trigger
 * `RAISE(ABORT, ...)` as a plain message with no typed code, so classification has to match the
 * frozen message text. The alternative — treating every SQLite failure as a guard failure — would
 * silently swallow unrelated errors, which is worse. If the driver ever exposes a code, this is
 * the place to switch.
 *
 * `internal` (not file-private) so the transaction void commit port and the import-session undo
 * store classify the same trigger failure with one definition instead of two verbatim copies.
 */
internal fun isVoidGuardFailure(failure: Throwable): Boolean {
    var current: Throwable? = failure
    while (current != null) {
        val message = current.message ?: ""
        if (message.contains("void fact") || message.contains("void cycle")) return true
        current = current.cause
    }
    return false
}
