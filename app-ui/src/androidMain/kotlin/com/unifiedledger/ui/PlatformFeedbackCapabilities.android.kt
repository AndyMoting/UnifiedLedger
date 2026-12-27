package com.unifiedledger.ui

import android.content.Context
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Android exposes haptics only when the device reports a usable Vibrator. */
@Composable
actual fun rememberPlatformFeedbackCapabilities(): FeedbackCapabilities {
    val context = LocalContext.current
    val hapticsAvailable =
        remember(context) {
            val vibrator = (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            vibrator?.hasVibrator() == true
        }
    return FeedbackCapabilities(haptics = hapticsAvailable, sound = true)
}
