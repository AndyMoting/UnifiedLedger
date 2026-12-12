package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/** §6.3 操作条：padding `12 16 34`、按钮间距 10. */
internal val HIG_ACTION_BAR_TOP_PADDING = 12.dp
internal val HIG_ACTION_BAR_SIDE_PADDING = 16.dp
internal val HIG_ACTION_BAR_BOTTOM_PADDING = 34.dp
internal val HIG_ACTION_BAR_BUTTON_GAP = 10.dp

/** §7.3 挂载点参数：底部操作条 bezel 14（几何常量保留；操作条已不再挂玻璃材质）. */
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
 * §9.13's bottom action bar as the component library's button row: the optional leading plain action on
 * the left and the primary filled action on the right, at the spec's `12 16 34` padding and a 10dp gap.
 *
 * The old glass mount is gone: no `HigGlassSurface`, no separator, no backdrop sample. The trailing key
 * is the library's primary `Button`, so its disabled state is the library's own disabled primary pair;
 * the leading key is a plain `TextButton` when the caller asks for [HigButtonVariant.Plain] and a filled
 * key otherwise.
 */
@Composable
internal fun HigActionBar(
    leading: HigActionBarAction?,
    trailing: HigActionBarAction,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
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
            if (leading.variant == HigButtonVariant.Plain) {
                TextButton(
                    text = leading.label,
                    onClick = leading.onClick,
                    enabled = leading.enabled,
                )
            } else {
                Button(
                    onClick = leading.onClick,
                    enabled = leading.enabled,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = leading.label)
                }
            }
        }
        Button(
            onClick = trailing.onClick,
            enabled = trailing.enabled,
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier.weight(1f),
        ) {
            Text(text = trailing.label)
        }
    }
}
