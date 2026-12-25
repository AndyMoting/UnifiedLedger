package com.unifiedledger.ui.shell

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.resolveUnifiedTheme
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.midnightMochiColorScheme
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.ios.MochiIosTheme
import ui.feice.mochi.theme.MochiIconProvider
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ProvideMochiIcons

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

private val UnifiedQuietStyleTokens =
    QuietStyleTokens(
        cardCornerRadius = 22.dp,
        controlCornerRadius = 16.dp,
        cardBorderWidth = 0.dp,
        glassDock = true,
    )

fun quietStyleTokens(preset: UiStylePreset): QuietStyleTokens =
    when (resolveUnifiedTheme(preset)) {
        UiStylePreset.IOS, UiStylePreset.DEFAULT, UiStylePreset.NOTHING -> UnifiedQuietStyleTokens
    }

val LocalQuietStyleTokens = staticCompositionLocalOf { quietStyleTokens(UiStylePreset.IOS) }

/**
 * Centralized iOS liquid-glass tuning tokens shared by the ambient underlay, glass controls and
 * scroll-edge blur. They only take effect when the active preset is [UiStylePreset.IOS]; the
 * `DEFAULT` and `NOTHING` presets never read them.
 */
@Immutable
data class QuietGlassTokens(
    val ambientAccentAlphaLight: Float = 0.035f,
    val ambientSecondaryAlphaLight: Float = 0.020f,
    val ambientAccentAlphaDark: Float = 0.10f,
    val ambientSecondaryAlphaDark: Float = 0.025f,
    val ambientTopAnchorX: Float = 0.65f,
    val ambientTopAnchorY: Float = 0f,
    val ambientTopRadiusFactor: Float = 1.1f,
    val ambientBottomAnchorX: Float = 0.5f,
    val ambientBottomAnchorY: Float = 0.96f,
    val ambientBottomRadiusFactor: Float = 0.72f,
    val controlShadowElevation: Dp = 2.dp,
    val iconButtonSize: Dp = 38.dp,
    val scrollEdgeTop: Dp = 56.dp,
    val scrollEdgeRampPx: Float = 64f,
)

internal val QuietGlassDefaults = QuietGlassTokens()

internal expect val platformMochiIconProvider: MochiIconProvider

/**
 * The Quiet Ledger Midnight Glass theme bridge over `mochi-compose` 0.7.0.
 *
 * Every legacy [UiStylePreset] resolves to the single unified theme: `MochiIosTheme` with glass
 * and blur enabled. The Option C Midnight Glass palette is bridged into both the Quiet Ledger
 * color tokens (`DarkLedgerTheme.colors`) and the Mochi component color scheme, and the resolved
 * preset is provided through [LocalUiStylePreset] so all glass chrome stays uniformly active.
 * Native Lucide icons are supplied to every Mochi component through [ProvideMochiIcons].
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
    val unifiedPreset = resolveUnifiedTheme(stylePreset)
    ProvideMochiIcons(platformMochiIconProvider) {
        CompositionLocalProvider(
            LocalUiStylePreset provides unifiedPreset,
            LocalQuietStyleTokens provides quietStyleTokens(unifiedPreset),
        ) {
            MochiIosTheme(
                isDark = darkTheme,
                pureBlackDark = false,
                glass = true,
                blur = true,
            ) {
                MochiTheme(
                    colors = midnightMochiColorScheme(darkTheme),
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
    MochiSurface(
        modifier =
            modifier.then(
                if (style.cardBorderWidth > 0.dp) {
                    Modifier.border(style.cardBorderWidth, colors.line2, shape)
                } else {
                    Modifier
                },
            ),
        shape = shape,
        color = color,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** Quiet Ledger 2.0 primary action: inverted ink fill, ink-on label, zero elevation. */
@Composable
fun QuietPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    MochiButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = MochiButtonStyle.Filled,
        cornerRadius = DarkLedgerTheme.style.controlCornerRadius,
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** Quiet Ledger 2.0 secondary action: tonal surface fill (outlined in the Nothing preset). */
@Composable
fun QuietSurfaceButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    MochiButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style =
            if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
                MochiButtonStyle.Outlined
            } else {
                MochiButtonStyle.Tonal
            },
        cornerRadius = DarkLedgerTheme.style.controlCornerRadius,
    ) {
        Text(
            text = text,
            color = if (enabled) DarkLedgerTheme.colors.ink else DarkLedgerTheme.colors.muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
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
 * Quiet Ledger 2.0 segmented selector backed by the native Mochi segmented control so the active
 * preset owns the selected-pill treatment and the [`selected`] semantics.
 */
@Composable
fun QuietSegmentedSelector(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val immutableItems = remember(items) { items.toImmutableList() }
    MochiSegmentedControl(
        items = immutableItems,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier.fillMaxWidth(),
    )
}
