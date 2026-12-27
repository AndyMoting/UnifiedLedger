package com.unifiedledger.ui.shell

import android.view.MotionEvent
import androidx.compose.ui.input.pointer.PointerEvent

/** Android reports a system cancel as MotionEvent.ACTION_CANCEL instead of a real pointer up. */
internal actual fun PointerEvent.isPlatformCancelEvent(): Boolean = motionEvent?.actionMasked == MotionEvent.ACTION_CANCEL
