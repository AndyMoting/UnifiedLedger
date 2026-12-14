package com.unifiedledger.android.preview

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.preview.HigAccountsPreviewContent
import com.unifiedledger.ui.preview.HigAnalysisPreviewContent
import com.unifiedledger.ui.preview.HigHomePreviewContent
import com.unifiedledger.ui.preview.HigSettingsPreviewContent

/**
 * Debug-only `@Preview` entry points for the four core HIG tabs.
 *
 * Every preview renders the shared gallery content, so the previewed pixels come from the SAME
 * composables the application composes. The two `@Preview` annotations per function request a
 * light and a dark rendering; the function reads the resolved system mode and forwards it to the
 * gallery, which supplies the HIG theme in that appearance.
 */

@Preview(name = "Light", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(
    name = "Dark",
    widthDp = 390,
    heightDp = 844,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HigHomeScreenPreview() {
    val appearance = if (isSystemInDarkTheme()) AppearanceMode.Dark else AppearanceMode.Light
    HigHomePreviewContent(appearance)
}

@Preview(name = "Light", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(
    name = "Dark",
    widthDp = 390,
    heightDp = 844,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HigAccountsScreenPreview() {
    val appearance = if (isSystemInDarkTheme()) AppearanceMode.Dark else AppearanceMode.Light
    HigAccountsPreviewContent(appearance)
}

@Preview(name = "Light", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(
    name = "Dark",
    widthDp = 390,
    heightDp = 844,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HigAnalysisScreenPreview() {
    val appearance = if (isSystemInDarkTheme()) AppearanceMode.Dark else AppearanceMode.Light
    HigAnalysisPreviewContent(appearance)
}

@Preview(name = "Light", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(
    name = "Dark",
    widthDp = 390,
    heightDp = 844,
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun HigSettingsScreenPreview() {
    val appearance = if (isSystemInDarkTheme()) AppearanceMode.Dark else AppearanceMode.Light
    HigSettingsPreviewContent(appearance)
}
