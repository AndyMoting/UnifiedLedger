package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Full-screen sheet host that gives every sheet its own independent backdrop: [body] records the
 * scrollable content as the backdrop source and [topBar] renders in the sibling foreground slot so
 * back buttons and trailing actions can draw real liquid glass without self-sampling.
 */
@Composable
internal fun QuietGlassSheetScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable BoxScope.() -> Unit,
    body: @Composable BoxScope.() -> Unit,
) {
    QuietGlassPage(
        modifier = modifier,
        body = body,
        foreground = topBar,
    )
}
