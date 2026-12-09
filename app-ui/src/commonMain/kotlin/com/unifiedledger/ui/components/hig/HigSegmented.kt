package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3 分段控件：外 padding 2、圆角 10、gap 2；项高 32、圆角 8. */
private val HIG_SEGMENTED_OUTER_PADDING = 2.dp
private val HIG_SEGMENTED_RADIUS = 10.dp
private val HIG_SEGMENTED_GAP = 2.dp
private val HIG_SEGMENTED_ITEM_HEIGHT = 32.dp
private val HIG_SEGMENTED_ITEM_RADIUS = 8.dp

/** §6.3 的视觉槽高：项 32 + 上下各 2 的外 padding（P2-8 加命中层后视觉槽不变）. */
private val HIG_SEGMENTED_TROUGH_HEIGHT = 36.dp

/** §9.16 选中项的 `0 1px 3px rgba(0,0,0,.14)` 投影. */
private val HIG_SEGMENTED_SELECTED_ELEVATION = 3.dp
private const val HIG_SEGMENTED_SELECTED_SHADOW_ALPHA = 0.14f

/** §9.16 选中项字重 600. */
private val HIG_SEGMENTED_SELECTED_WEIGHT = FontWeight.SemiBold

/**
 * §9.16 的单选投影：本控件里带 `selected = true` 语义的那一项。越界（或空列表）返回 `-1`，于是没有
 * 任何一项宣称自己被选中。纯函数，供 `commonTest` 在不组合的情况下断言选中语义。
 */
internal fun higSegmentedSelectedIndex(
    items: List<String>,
    selectedIndex: Int,
): Int = if (selectedIndex in items.indices) selectedIndex else -1

/**
 * The §9.16 segmented control: a `fill3` trough of radius 10 with 2dp outer padding and a 2dp gap,
 * holding equal-width 32dp items of radius 8 in the `subhead` role. The selected item is a `grouped2`
 * pill with the §9.16 hairline shadow and the 600 weight; it is the only item carrying the accent
 * foreground, so selection never depends on colour alone. A disabled control renders every label in
 * `label2` and accepts no click.
 *
 * The caller supplies the visible labels in order and the selected index; the announcement of one item
 * is its own label (the same string it paints), so no second copy is maintained here.
 *
 * **Semantics (P2-7).** The row is a `selectableGroup()` and every item is
 * `selectable(selected = index == activeIndex, role = Role.RadioButton)`, so TalkBack hears the chosen
 * option instead of only the accent colour, and [higSegmentedSelectedIndex] is the pure projection of
 * which one that is (an out-of-range index selects nothing).
 *
 * **Hit area (P2-8).** The painted item stays 32dp high, but it now sits inside a
 * [com.unifiedledger.ui.theme.UiSizes.touchLowerBound]-tall touch box (the same two-box shape as
 * [HigButton]) so a tap never misses the small capsule; the 36dp visual trough is painted separately
 * behind that row and does not grow.
 */
@Composable
fun HigSegmented(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    val troughShape = RoundedCornerShape(HIG_SEGMENTED_RADIUS)
    val itemShape = RoundedCornerShape(HIG_SEGMENTED_ITEM_RADIUS)
    val activeIndex = higSegmentedSelectedIndex(items, selectedIndex)
    val touchHeight = maxOf(HIG_SEGMENTED_ITEM_HEIGHT, tokens.sizes.touchLowerBound)
    Box(modifier = modifier.fillMaxWidth().height(touchHeight)) {
        // The painted trough keeps its §6.3 geometry; the touch boxes overflow it vertically.
        Box(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(HIG_SEGMENTED_TROUGH_HEIGHT)
                    .clip(troughShape)
                    .background(tokens.fill3),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = HIG_SEGMENTED_OUTER_PADDING)
                    .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(HIG_SEGMENTED_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, label ->
                val selected = index == activeIndex
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(touchHeight)
                            .selectable(
                                selected = selected,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelect(index) },
                            ).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(HIG_SEGMENTED_ITEM_HEIGHT)
                                .then(
                                    if (selected) {
                                        Modifier.shadow(
                                            elevation = HIG_SEGMENTED_SELECTED_ELEVATION,
                                            shape = itemShape,
                                            ambientColor = Color.Black.copy(alpha = HIG_SEGMENTED_SELECTED_SHADOW_ALPHA),
                                            spotColor = Color.Black.copy(alpha = HIG_SEGMENTED_SELECTED_SHADOW_ALPHA),
                                        )
                                    } else {
                                        Modifier
                                    },
                                ).clip(itemShape)
                                .background(if (selected) tokens.grouped2 else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style =
                                if (selected) {
                                    tokens.type.subhead.copy(fontWeight = HIG_SEGMENTED_SELECTED_WEIGHT)
                                } else {
                                    tokens.type.subhead
                                },
                            color =
                                when {
                                    !enabled -> tokens.label2
                                    selected -> tokens.tintInk
                                    else -> tokens.label
                                },
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
