package com.unifiedledger.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberUpdatedState

/**
 * A LIFO modal back dispatcher shared by local overlay sheets/dialogs. Every open modal registers
 * its back action; the system back channel tries this dispatcher before the shell's own `Back`
 * event, so an open modal consumes back without closing the page underneath it. The handler list is
 * snapshot-backed, so [hasHandlers] participates in recomposition and the platform back gate stays
 * enabled while any modal is open.
 */
class HigModalBackDispatcher {
    private data class Entry(
        val token: Long,
        val onBack: () -> Unit,
    )

    private val entries = mutableStateListOf<Entry>()
    private var nextToken = 0L

    /** True while at least one modal back handler is registered. */
    val hasHandlers: Boolean
        get() = entries.isNotEmpty()

    /**
     * Pushes one handler on top of the stack and returns its registration token. Callers remove it
     * through [remove] when the modal leaves composition; removing an already-removed token is a
     * safe no-op.
     */
    fun push(onBack: () -> Unit): Long {
        val token = nextToken
        nextToken += 1L
        entries.add(Entry(token, onBack))
        return token
    }

    /** Removes one registration token if it is still present (idempotent). */
    fun remove(token: Long) {
        val index = entries.indexOfFirst { it.token == token }
        if (index >= 0) entries.removeAt(index)
    }

    /** Removes every registration; used by tests and explicit host resets. */
    fun clear() {
        entries.clear()
    }

    /**
     * Dispatches back to the most recently pushed handler. Returns `false` on an empty stack so the
     * shell can fall through to its normal `P503UiEvent.Back` path; returns `true` when a handler
     * consumed the event.
     */
    fun dispatchBack(): Boolean {
        val top = entries.lastOrNull() ?: return false
        top.onBack()
        return true
    }
}

/** The composition's one [HigModalBackDispatcher]; the shell root provides it. */
val LocalHigModalBackDispatcher = compositionLocalOf { HigModalBackDispatcher() }

/**
 * Registers [onBack] while this composable is in composition and [enabled] is true. The callback is
 * read through `rememberUpdatedState`, so a recomposition always invokes the latest lambda while
 * the stack registration stays stable. Leaving composition (or disabling) removes the handler.
 */
@Composable
fun HigModalBackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit,
) {
    val dispatcher = LocalHigModalBackDispatcher.current
    val latestOnBack by rememberUpdatedState(onBack)
    DisposableEffect(dispatcher, enabled) {
        val token = if (enabled) dispatcher.push { latestOnBack() } else null
        onDispose { if (token != null) dispatcher.remove(token) }
    }
}
