package com.unifiedledger.ui

import androidx.compose.runtime.Composable

/** Desktop exposes no OS-level animation-scale signal; the user preference still applies. */
@Composable
actual fun rememberSystemReducedMotion(): Boolean = false
