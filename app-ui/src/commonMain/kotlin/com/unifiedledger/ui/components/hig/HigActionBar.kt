package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.glass.HigGlassMaterial
import com.unifiedledger.ui.theme.glass.HigGlassSurface
import com.unifiedledger.ui.theme.glass.HigGlassSurfaceKind

/** §6.3 操作条：padding `12 16 34`、按钮间距 10、上边 1dp `separator`. */
internal val HIG_ACTION_BAR_TOP_PADDING = 12.dp
internal val HIG_ACTION_BAR_SIDE_PADDING = 16.dp
internal val HIG_ACTION_BAR_BOTTOM_PADDING = 34.dp
internal val HIG_ACTION_BAR_BUTTON_GAP = 10.dp

/** §7.3 挂载点参数：底部操作条 bezel 14. */
internal val HIG_ACTION_BAR_BEZEL = 14.dp

/**
 * One §9.13 action of the bottom bar: its visible label, the button variant the bar paints it with and
 * whether it is currently actionable. The bar itself decides nothing about the words or the wiring.
 */
internal data class HigActionBarAction(
    val label: String,
    val variant: HigButtonVariant,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * §9.13's bottom action bar — the fourth and last of §7.4's glass mounts (D-S3-8) — as the HIG family's
 * page-bottom pair: the optional leading plain action on the left and the primary filled action on the
 * right, under a 1dp `separator` edge with the spec's `12 16 34` padding and a 10dp gap.
 *
 * The bar is a [HigGlassSurface] of the `Soft` material at its own bezel (14); the solid transparency
 * level, a build with glass disabled and a composition with no backdrop source all degrade to the
 * §7.2 flat token face inside that component. Both actions are [HigButton]s, so each keeps its 44dp
 * minimum hit area regardless of its painted height.
 */
@Composable
internal fun HigActionBar(
    leading: HigActionBarAction?,
    trailing: HigActionBarAction,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    HigGlassSurface(
        level = tokens.glassLevel,
        material = HigGlassMaterial.Soft,
        minCornerRadius = HIG_ACTION_BAR_BEZEL,
        surface = HigGlassSurfaceKind.Default,
        // K1: `RoundedCornerShape(0.dp)` 满足 backdrop 2.0.1 的 lens() 形状契约：非 SDF 形状那里是抛异常而不是 no-op（Lens.kt:57/117）；0 圆角矩形的 outline 仍是 Rectangle，与 RectangleShape 逐像素等价。
        shape = RoundedCornerShape(0.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = tokens.separator)
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = HIG_ACTION_BAR_SIDE_PADDING,
                            end = HIG_ACTION_BAR_SIDE_PADDING,
                            top = HIG_ACTION_BAR_TOP_PADDING,
                            bottom = HIG_ACTION_BAR_BOTTOM_PADDING,
                        ),
                horizontalArrangement = Arrangement.spacedBy(HIG_ACTION_BAR_BUTTON_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    HigButton(
                        text = leading.label,
                        onClick = leading.onClick,
                        variant = leading.variant,
                        size = HigButtonSize.Large,
                        enabled = leading.enabled,
                    )
                }
                HigButton(
                    text = trailing.label,
                    onClick = trailing.onClick,
                    variant = trailing.variant,
                    size = HigButtonSize.Large,
                    enabled = trailing.enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
