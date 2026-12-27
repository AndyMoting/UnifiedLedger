package com.unifiedledger.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Android's system reduced-motion fact is the animator duration scale. Read it synchronously for the
 * initial composition, then keep it current with a Settings ContentObserver. Compose's
 * MotionDurationScale mirrors the same setting, but its scaleFactor getter touches snapshot state,
 * so it must never be observed through snapshotFlow's read-only snapshot.
 */
@Composable
actual fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) { mutableStateOf(readAnimatorDurationScaleReduced(context)) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    reduced = readAnimatorDurationScaleReduced(context)
                }
            }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(uri, false, observer)
        // Re-sync once the observer is registered so a change during composition is not missed.
        reduced = readAnimatorDurationScaleReduced(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduced
}

private fun readAnimatorDurationScaleReduced(context: Context): Boolean =
    systemReducedMotionActive(
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f),
    )
