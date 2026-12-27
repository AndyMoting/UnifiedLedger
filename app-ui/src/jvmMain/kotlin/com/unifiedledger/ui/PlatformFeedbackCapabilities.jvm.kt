package com.unifiedledger.ui

import androidx.compose.runtime.Composable

/** Desktop has no haptic hardware and keeps sound feedback as a clean no-op. */
@Composable
actual fun rememberPlatformFeedbackCapabilities(): FeedbackCapabilities = FeedbackCapabilities.None
