package com.unifiedledger.android.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.unifiedledger.ui.theme.DarkLedgerTheme

/**
 * Debug-only `@Preview` entry point for the dark ledger design system.
 *
 * Renders the shared [DarkLedgerTheme] surface tokens in both appearances so the theme stays
 * inspectable after the retired preview gallery was removed. The previewed colours come from
 * the SAME theme the application composes.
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
fun DarkLedgerThemePreview() {
    DarkLedgerTheme(darkTheme = isSystemInDarkTheme()) {
        val colors = DarkLedgerTheme.colors
        Box(
            modifier = Modifier.fillMaxSize().background(colors.bg),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "DarkLedger",
                style = DarkLedgerTheme.textStyles.titleLarge.copy(color = colors.ink),
            )
        }
    }
}
