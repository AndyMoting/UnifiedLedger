package com.unifiedledger.ui.shell

/**
 * Tracks submission lifecycles reported directly by controllers so fast completions cannot leave
 * the shell's external-navigation/Back guard stuck at `true`.
 */
internal class DarkSubmittingTracker(
    private val onChange: (Boolean) -> Unit,
) {
    private val activeKeys = mutableSetOf<String>()
    private var reported = false

    fun update(
        key: String,
        active: Boolean,
    ) {
        val changed = if (active) activeKeys.add(key) else activeKeys.remove(key)
        if (!changed) return
        val combined = activeKeys.isNotEmpty()
        if (combined != reported) {
            reported = combined
            onChange(combined)
        }
    }

    fun reset() {
        activeKeys.clear()
        if (reported) {
            reported = false
            onChange(false)
        }
    }
}
