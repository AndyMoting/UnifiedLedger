package com.unifiedledger.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.unifiedledger.ui.shell.CardTilt
import com.unifiedledger.ui.shell.CardTiltProvider
import com.unifiedledger.ui.shell.CardTiltRegistration
import com.unifiedledger.ui.shell.NoopCardTiltRegistration
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/**
 * Desktop window foreground source backed by real AWT focus/activation events. Reusing the
 * [CardTiltProvider.observeForeground] contract lets `CardPeelHostLifecycle` abort any in-flight
 * peel synchronously on windowLostFocus/windowDeactivated, even when focus is regained before the
 * next Compose frame; [foreground] also feeds the shared tilt sampler conditions.
 */
internal class DesktopWindowFocusTiltProvider : CardTiltProvider {
    private var foregroundState: Boolean by mutableStateOf(true)
    private val listeners = mutableSetOf<(Boolean) -> Unit>()

    override val available: Boolean = false

    override val foreground: Boolean get() = foregroundState

    override fun register(listener: (CardTilt) -> Unit): CardTiltRegistration = NoopCardTiltRegistration

    override fun observeForeground(listener: (Boolean) -> Unit): CardTiltRegistration {
        listeners += listener
        return CardTiltRegistration { listeners.remove(listener) }
    }

    /** Delivers [foreground] synchronously to every observer; loss events always notify. */
    fun updateForeground(foreground: Boolean) {
        foregroundState = foreground
        listeners.toList().forEach { listener -> listener(foreground) }
    }
}

/** Registers real window focus/activation listeners and removes them on disposal. */
@Composable
internal fun rememberDesktopWindowFocusTiltProvider(window: Window): DesktopWindowFocusTiltProvider {
    val provider = remember(window) { DesktopWindowFocusTiltProvider() }
    DisposableEffect(window, provider) {
        val listener =
            object : WindowAdapter() {
                override fun windowLostFocus(event: WindowEvent) {
                    provider.updateForeground(false)
                }

                override fun windowDeactivated(event: WindowEvent) {
                    provider.updateForeground(false)
                }

                override fun windowGainedFocus(event: WindowEvent) {
                    provider.updateForeground(true)
                }

                override fun windowActivated(event: WindowEvent) {
                    provider.updateForeground(true)
                }
            }
        window.addWindowFocusListener(listener)
        window.addWindowListener(listener)
        onDispose {
            window.removeWindowFocusListener(listener)
            window.removeWindowListener(listener)
        }
    }
    return provider
}
