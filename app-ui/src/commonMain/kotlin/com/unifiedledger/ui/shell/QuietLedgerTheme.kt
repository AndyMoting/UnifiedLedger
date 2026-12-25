package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.ios.MochiIosTheme
import ui.feice.mochi.nothing.MochiNothingTheme
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.darkColorScheme as mochiDarkColorScheme
import ui.feice.mochi.theme.lightColorScheme as mochiLightColorScheme

/** Quiet Ledger 2.0 tonal card corner radius shared by cards and settings sections. */
val QUIET_CARD_RADIUS = 20.dp

/** Quiet Ledger 2.0 segmented/control corner radius. */
val QUIET_CONTROL_RADIUS = 14.dp

/**
 * Visible style-preset tokens: the selected [UiStylePreset] transforms card corners, outline
 * weight and dock material across the app while the theme bridge remaps the semantic palette.
 */
@Immutable
data class QuietStyleTokens(
    val cardCornerRadius: Dp,
    val controlCornerRadius: Dp,
    val cardBorderWidth: Dp,
    val glassDock: Boolean,
)

fun quietStyleTokens(preset: UiStylePreset): QuietStyleTokens =
    when (preset) {
        UiStylePreset.IOS ->
            QuietStyleTokens(
                cardCornerRadius = 22.dp,
                controlCornerRadius = 16.dp,
                cardBorderWidth = 0.dp,
                glassDock = true,
            )
        UiStylePreset.DEFAULT ->
            QuietStyleTokens(
                cardCornerRadius = 16.dp,
                controlCornerRadius = 12.dp,
                cardBorderWidth = 0.75.dp,
                glassDock = false,
            )
        UiStylePreset.NOTHING ->
            QuietStyleTokens(
                cardCornerRadius = 10.dp,
                controlCornerRadius = 8.dp,
                cardBorderWidth = 1.2.dp,
                glassDock = false,
            )
    }

val LocalQuietStyleTokens = staticCompositionLocalOf { quietStyleTokens(UiStylePreset.IOS) }

/**
 * Wave 2 Lane 2A: the Quiet Ledger 2.0 theme bridge over `mochi-compose` 0.7.0.
 *
 * The selected [UiStylePreset] picks the Mochi host theme while the Quiet Ledger 2.0 color tokens
 * stay the single source of truth for every screen's `DarkLedgerTheme.colors`:
 * - [UiStylePreset.IOS]: `MochiIosTheme` (glass, blur, no pure-black dark override);
 * - [UiStylePreset.DEFAULT]: `MochiTheme` (neutral Mochi solid theme);
 * - [UiStylePreset.NOTHING]: `MochiNothingTheme` (Nothing-style monochrome).
 *
 * The resolved preset is provided through [LocalUiStylePreset] so shell composables never need to
 * reach back into the preference port.
 */
@Composable
fun QuietLedgerTheme(
    darkTheme: Boolean,
    stylePreset: UiStylePreset = LocalUiStylePreset.current,
    content: @Composable () -> Unit,
) {
    val latestContent by rememberUpdatedState(content)
    // Preserve navigation/sheet state across style-preset switches instead of tearing down the subtree.
    val movableContent = remember { movableContentOf { latestContent() } }
    CompositionLocalProvider(
        LocalUiStylePreset provides stylePreset,
        LocalQuietStyleTokens provides quietStyleTokens(stylePreset),
    ) {
        when (stylePreset) {
            UiStylePreset.IOS -> {
                MochiIosTheme(
                    isDark = darkTheme,
                    pureBlackDark = false,
                    glass = true,
                    blur = true,
                    content = movableContent,
                )
            }
            UiStylePreset.DEFAULT -> {
                MochiTheme(
                    colors = if (darkTheme) mochiDarkColorScheme() else mochiLightColorScheme(),
                    content = movableContent,
                )
            }
            UiStylePreset.NOTHING -> {
                MochiNothingTheme(
                    isDark = darkTheme,
                    pureBlackDark = false,
                    content = movableContent,
                )
            }
        }
    }
}

/** Tonal surface card whose radius and outline follow the active style preset. */
@Composable
fun QuietTonalCard(
    modifier: Modifier = Modifier,
    color: Color = DarkLedgerTheme.colors.surface,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = DarkLedgerTheme.style
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(style.cardCornerRadius)
    Column(
        modifier =
            modifier
                .clip(shape)
                .background(color)
                .then(
                    if (style.cardBorderWidth > 0.dp) {
                        Modifier.border(style.cardBorderWidth, colors.line2, shape)
                    } else {
                        Modifier
                    },
                ).padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Quiet Ledger 2.0 primary action: inverted ink fill, ink-on label, zero elevation. */
@Composable
fun QuietPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    QuietActionButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        container = if (enabled) colors.ink else colors.surface3,
        label = if (enabled) colors.inkOn else colors.muted,
    )
}

/** Quiet Ledger 2.0 secondary action: tonal surface fill with no outline. */
@Composable
fun QuietSurfaceButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    QuietActionButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        container = colors.surface2,
        label = if (enabled) colors.ink else colors.muted,
    )
}

@Composable
private fun QuietActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    container: Color,
    label: Color,
) {
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(container)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Quiet switch backed by the Mochi switch so every preset shares one control implementation. */
@Composable
fun QuietSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    MochiSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
    )
}

/**
 * Quiet Ledger 2.0 segmented selector: a borderless tonal track with an inverted-ink pill for the
 * selected item. Keeps the [`selected`] semantics so assistive tech and tests read the active item.
 */
@Composable
fun QuietSegmentedSelector(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val controlRadius = DarkLedgerTheme.style.controlCornerRadius
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(controlRadius + 2.dp))
                .background(colors.surface2)
                .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(controlRadius))
                        .background(if (isSelected) colors.ink else Color.Transparent)
                        .semantics { selected = isSelected }
                        .clickable(
                            role = Role.Tab,
                            onClickLabel = "选择$label",
                        ) {
                            onSelect(index)
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) colors.inkOn else colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}
