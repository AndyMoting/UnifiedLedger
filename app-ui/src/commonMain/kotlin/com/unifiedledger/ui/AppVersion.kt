package com.unifiedledger.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The host's application-version fact (spec §10.7; D-S5f-1). It is a READ-ONLY seam: the platform
 * root publishes the value it can honestly read, and no shared code fabricates one. Android publishes
 * `PackageManager`'s `versionName` (the only source in the repository: there is no `BuildConfig` field
 * and this slice adds no Gradle configuration); the desktop root, `commonTest` and every other
 * composition leave the default `null` in place.
 *
 * A `null` value means "no version fact was supplied" and the about page renders no version section
 * at all (`HigAboutScreen`'s documented null semantics) — never a placeholder and never a hard-coded
 * number. [higAboutVersionLabel] is the one projection from this local's value to the page's
 * `versionLabel`, so a blank platform value also reads as `null` instead of an empty row.
 */
val LocalAppVersion = staticCompositionLocalOf<String?> { null }

/**
 * The about page's version-row projection (spec §10.7; D-S5f-1): a missing or blank fact renders no
 * row, and a present one is the system's own value with surrounding whitespace trimmed. Pure, so the
 * seam's `null`/non-`null` projection is asserted without a composition host.
 */
internal fun higAboutVersionLabel(version: String?): String? = version?.trim()?.takeIf { it.isNotEmpty() }
