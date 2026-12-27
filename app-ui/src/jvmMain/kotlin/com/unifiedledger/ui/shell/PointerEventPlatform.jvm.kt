package com.unifiedledger.ui.shell

import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType

/** Desktop reports cancellation as the synthetic Release event that carries no native event. */
internal actual fun PointerEvent.isPlatformCancelEvent(): Boolean = type == PointerEventType.Release && nativeEvent == null
