package com.unifiedledger.ui

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Android's system reduced-motion fact is the animator duration scale. Read it synchronously for the
 * initial composition, then keep it current with both a Settings ContentObserver and a snapshotFlow
 * over Compose's MotionDurationScale (the animation engine's own source of truth).
 */
@Composable
actual fun rememberSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    var settingsReduced by remember(context) { mutableStateOf(readAnimatorDurationScaleReduced(context)) }
    var scaleReduced by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(context) {
        val motionScale = coroutineContext[MotionDurationScale] ?: return@LaunchedEffect
        snapshotFlow { motionScale.scaleFactor }
            .map(::systemReducedMotionActive)
            .distinctUntilChanged()
            .collect { scaleReduced = it }
    }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    settingsReduced = readAnimatorDurationScaleReduced(context)
                }
            }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(uri, false, observer)
        settingsReduced = readAnimatorDurationScaleReduced(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return settingsReduced || (scaleReduced ?: false)
}

private fun readAnimatorDurationScaleReduced(context: Context): Boolean =
    systemReducedMotionActive(
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f),
    )
