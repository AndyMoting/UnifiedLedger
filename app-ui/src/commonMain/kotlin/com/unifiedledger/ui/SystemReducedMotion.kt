package com.unifiedledger.ui

import androidx.compose.runtime.Composable

/**
 * Observes the platform reduced-motion signal and recomposes when it changes. Desktop has no system
 * animation-scale signal and returns false; Android observes the same animator duration scale that
 * backs Compose's MotionDurationScale, with a synchronous initial value so the first frame is clean.
 */
@Composable
expect fun rememberSystemReducedMotion(): Boolean
