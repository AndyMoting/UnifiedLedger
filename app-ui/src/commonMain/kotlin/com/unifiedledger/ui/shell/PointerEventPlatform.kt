package com.unifiedledger.ui.shell

import androidx.compose.ui.input.pointer.PointerEvent

/**
 * Reports whether this pointer event carries a platform-initiated cancel rather than a real
 * pointer release. Compose 1.12 has no PointerEventType.Cancel, so each platform exposes its own
 * cancel signal: Android's MotionEvent.ACTION_CANCEL and the desktop synthetic Release event with
 * no native event that onCancelPointerInput dispatches.
 */
internal expect fun PointerEvent.isPlatformCancelEvent(): Boolean
