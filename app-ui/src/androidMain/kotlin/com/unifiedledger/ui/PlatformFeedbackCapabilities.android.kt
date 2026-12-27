package com.unifiedledger.ui

import android.content.Context
import android.os.VibratorManager
import android.view.SoundEffectConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Android exposes haptics only when the device reports a usable Vibrator. Sound confirmation is
 * advertised as unavailable because the Android build has no audio playback implementation yet;
 * claiming support would let a "sound feedback" toggle persist as an enabled no-op.
 */
@Composable
actual fun rememberPlatformFeedbackCapabilities(): FeedbackCapabilities {
    val context = LocalContext.current
    val hapticsAvailable =
        remember(context) {
            val vibrator = (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            vibrator?.hasVibrator() == true
        }
    return FeedbackCapabilities(haptics = hapticsAvailable, sound = false)
}

/** Android plays the platform click effect on the current view. */
@Composable
actual fun rememberPlatformSoundFeedback(): () -> Unit {
    val view = LocalView.current
    val click: () -> Unit = { view.playSoundEffect(SoundEffectConstants.CLICK) }
    return remember(view) { click }
}
