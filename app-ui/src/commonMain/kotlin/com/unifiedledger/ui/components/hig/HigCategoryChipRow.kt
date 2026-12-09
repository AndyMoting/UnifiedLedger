package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.categorySlot

/** §6.3 分类色片：高 36、圆角 18、padding `0 12`、点 8、gap 6/8. */
internal val HIG_CHIP_HEIGHT = 36.dp
internal val HIG_CHIP_RADIUS = 18.dp
internal val HIG_CHIP_HORIZONTAL_PADDING = 12.dp
internal val HIG_CHIP_DOT = 8.dp
internal val HIG_CHIP_GAP = 8.dp
internal val HIG_CHIP_DOT_GAP = 6.dp

/** §9.22 分类色片横排的外边距 `12 16 0`. */
internal val HIG_CHIP_ROW_TOP_PADDING = 12.dp
internal val HIG_CHIP_ROW_SIDE_PADDING = 16.dp

/** §9.22 选中底 `slot 16%`、选中字重 600. */
internal const val HIG_CHIP_SELECTED_FILL_ALPHA = 0.16f
internal val HIG_CHIP_SELECTED_WEIGHT: FontWeight = FontWeight.SemiBold

/** The eight §4.3 slots a `categorySlot` index addresses. */
internal const val HIG_CHIP_SLOT_COUNT: Int = 8

/**
 * One rendered category chip (D-S3-4): its stable id, its visible label, its §4.3 palette slot as a
 * 0-BASED index into `UiTokens.categorySlots` (`null` for the 「未分类」 missing-value state, which must
 * never claim a colour), and whether it is the draft's chosen category.
 */
internal data class HigCategoryChip(
    val id: String,
    val label: String,
    val slot: Int?,
    val selected: Boolean,
)

/**
 * The pure chip projection of one category list (D-S3-4): every option keeps its `label` verbatim, its
 * slot comes from [categorySlot] — a 0-based index (S1's open item: the spec's 「槽 N」 is the 1-based
 * table label, so 餐饮 = table slot 2 = index 1) — and a blank id is the 「未分类」 missing-value state,
 * which takes NO slot and is never coloured. The selected chip is the one whose id equals
 * [selectedCategoryId]; nothing else is marked selected, so an unresolved category never paints a
 * selection.
 */
internal fun higCategoryChips(
    categories: List<Pair<String, String>>,
    selectedCategoryId: String?,
    slotCount: Int = HIG_CHIP_SLOT_COUNT,
): List<HigCategoryChip> =
    categories.map { (id, label) ->
        HigCategoryChip(
            id = id,
            label = label,
            slot = if (id.isEmpty()) null else categorySlot(id, slotCount),
            selected = selectedCategoryId != null && id == selectedCategoryId,
        )
    }

/**
 * The §9.22 horizontal category chip row (D-S3-4): 36dp tall `grouped2` chips of radius 18 with a 1dp
 * `separator` edge, an 8dp slot dot, `subhead` copy and a `0 12` padding, laid out in one horizontally
 * scrollable row with the sheet's `12 16 0` margins.
 *
 * The selected chip swaps its fill to the slot at 16% and its edge to the slot itself, and takes the 600
 * weight; no chip ever uses the red/green/yellow semantic colours (§4.3: they collide with the amount
 * semantics). The chip is the single-choice control of its row — its own label is its announcement, and
 * the selected state reaches TalkBack through `selectable`.
 */
@Composable
internal fun HigCategoryChipRow(
    chips: List<HigCategoryChip>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = HIG_CHIP_ROW_SIDE_PADDING,
                    end = HIG_CHIP_ROW_SIDE_PADDING,
                    top = HIG_CHIP_ROW_TOP_PADDING,
                ).horizontalScroll(rememberScrollState())
                // F9: the chips are one single-choice GROUP (each is a `selectable` radio), and the
                // group itself is announced with the existing 分类 word.
                .selectableGroup()
                .semantics { contentDescription = HIG_CATEGORY_CHIP_ROW_DESCRIPTION },
        horizontalArrangement = Arrangement.spacedBy(HIG_CHIP_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            HigCategoryChipView(chip = chip, onSelect = onSelect)
        }
    }
}

/** The chip row's group announcement; the chips themselves carry their own labels. */
internal const val HIG_CATEGORY_CHIP_ROW_DESCRIPTION: String = "分类"

@Composable
private fun HigCategoryChipView(
    chip: HigCategoryChip,
    onSelect: (String) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val slotColor = chip.slot?.let { tokens.categorySlots.getOrNull(it) }
    val shape = RoundedCornerShape(HIG_CHIP_RADIUS)
    val fill = if (chip.selected && slotColor != null) slotColor.copy(alpha = HIG_CHIP_SELECTED_FILL_ALPHA) else tokens.grouped2
    val edge = if (chip.selected && slotColor != null) slotColor else tokens.separator
    Row(
        modifier =
            Modifier
                .height(HIG_CHIP_HEIGHT)
                .clip(shape)
                .background(fill, shape)
                .border(1.dp, edge, shape)
                .selectable(
                    selected = chip.selected,
                    role = Role.RadioButton,
                    onClick = { onSelect(chip.id) },
                ).padding(horizontal = HIG_CHIP_HORIZONTAL_PADDING)
                .semantics { contentDescription = chip.label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HIG_CHIP_DOT_GAP),
    ) {
        if (slotColor != null) {
            Box(
                modifier =
                    Modifier
                        .size(HIG_CHIP_DOT)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(slotColor),
            )
        }
        Text(
            text = chip.label,
            style =
                if (chip.selected) {
                    tokens.type.subhead.copy(fontWeight = HIG_CHIP_SELECTED_WEIGHT)
                } else {
                    tokens.type.subhead
                },
            color = tokens.label,
            maxLines = 1,
        )
    }
}
