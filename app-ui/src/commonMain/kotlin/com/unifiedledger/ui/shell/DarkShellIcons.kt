package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import ui.feice.mochi.icons.rememberMochiLucideIcon

/**
 * Quiet Ledger shell icons backed by the `mochi-icons` Lucide set through
 * [rememberMochiLucideIcon], which auto-initializes on both Android and Desktop JVM.
 */
internal object DarkShellIcons {
    val ChevronDown: ImageVector
        @Composable
        get() = lucideIcon("chevron-down")

    val ChevronRight: ImageVector
        @Composable
        get() = lucideIcon("chevron-right")

    val Ledger: ImageVector
        @Composable
        get() = lucideIcon("receipt-text")

    val Calendar: ImageVector
        @Composable
        get() = lucideIcon("calendar-days")

    val Assets: ImageVector
        @Composable
        get() = lucideIcon("wallet")

    val Mine: ImageVector
        @Composable
        get() = lucideIcon("settings")

    val Insights: ImageVector
        @Composable
        get() = lucideIcon("chart-column")

    val Add: ImageVector
        @Composable
        get() = lucideIcon("plus")

    val Back: ImageVector
        @Composable
        get() = lucideIcon("chevron-left")

    val Close: ImageVector
        @Composable
        get() = lucideIcon("x")

    val Swap: ImageVector
        @Composable
        get() = lucideIcon("arrow-left-right")

    val Search: ImageVector
        @Composable
        get() = lucideIcon("search")

    val Trash: ImageVector
        @Composable
        get() = lucideIcon("trash")

    val Eye: ImageVector
        @Composable
        get() = lucideIcon("eye")

    val EyeOff: ImageVector
        @Composable
        get() = lucideIcon("eye-off")

    val Tag: ImageVector
        @Composable
        get() = lucideIcon("tag")

    val Store: ImageVector
        @Composable
        get() = lucideIcon("store")

    val Download: ImageVector
        @Composable
        get() = lucideIcon("download")

    val Upload: ImageVector
        @Composable
        get() = lucideIcon("upload")

    val Palette: ImageVector
        @Composable
        get() = lucideIcon("palette")

    val Clock: ImageVector
        @Composable
        get() = lucideIcon("clock")

    val Database: ImageVector
        @Composable
        get() = lucideIcon("database")

    val Landmark: ImageVector
        @Composable
        get() = lucideIcon("landmark")

    val Sliders: ImageVector
        @Composable
        get() = lucideIcon("sliders-horizontal")

    val Check: ImageVector
        @Composable
        get() = lucideIcon("check")

    val CreditCard: ImageVector
        @Composable
        get() = lucideIcon("credit-card")
}

/** One tab-to-icon table so the dock and any future chrome cannot drift from the enum order. */
@Composable
internal fun darkShellTabIcon(tab: DarkShellTab): ImageVector =
    when (tab) {
        DarkShellTab.LEDGER -> DarkShellIcons.Ledger
        DarkShellTab.CALENDAR -> DarkShellIcons.Calendar
        DarkShellTab.INSIGHTS -> DarkShellIcons.Insights
        DarkShellTab.ASSETS -> DarkShellIcons.Assets
    }

private val EmptyFallbackIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "DarkShell.EmptyFallback",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).build()
}

@Composable
private fun lucideIcon(name: String): ImageVector = rememberMochiLucideIcon(name) ?: EmptyFallbackIcon
