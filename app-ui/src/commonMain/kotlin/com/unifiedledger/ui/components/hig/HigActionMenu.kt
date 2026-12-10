package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiTokens

/** §9.21 操作菜单项：最小高 44、gap 10、图标 18. */
private val HIG_ACTION_MENU_ITEM_MIN_HEIGHT = 44.dp
private val HIG_ACTION_MENU_ITEM_PADDING = 14.dp
private val HIG_ACTION_MENU_ITEM_GAP = 10.dp
private val HIG_ACTION_MENU_ICON = 18.dp

/** The trigger's own glyph: the §9.20 `more` mark at the 18dp small-icon size. */
private val HIG_ACTION_MENU_TRIGGER_ICON = 18.dp

/**
 * The trigger word of a row's more-actions affordance. It is a NEW word (no P8 row carried a
 * more-menu), so it names the control instead of standing in for one of the moved actions.
 */
internal const val HIG_ACTION_MENU_TRIGGER: String = "更多操作"

/** §9.21's cancel slot word: the menu closes without choosing anything. */
internal const val HIG_ACTION_MENU_CANCEL: String = "关闭菜单"

/**
 * The trigger's two expanded-state words (r1 P2-3). They are NEW words — no P8 row carried a menu — and
 * they exist only as the announcement of [HigActionMenu]'s open/closed state, never as visible copy.
 */
internal const val HIG_ACTION_MENU_EXPANDED: String = "已展开"
internal const val HIG_ACTION_MENU_COLLAPSED: String = "已收起"

/**
 * One row of a §9.21 action menu: the label the row already carried in the P8 body, whether it is the
 * destructive action of its group (§4.2 `negativeInk`), an optional leading glyph, and the callback
 * that is the SAME event the P8 body dispatched. A menu never invents an action: every item is a
 * moved one.
 */
internal data class HigActionMenuItem(
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
    val icon: ImageVector? = null,
)

/**
 * The §9.21 action menu — the row-local "more actions" affordance of the management, recycle-bin and
 * annotation rows.
 *
 * Shape: a 44dp-minimum trigger (`more` glyph + [HIG_ACTION_MENU_TRIGGER]) that expands the §9.21
 * panel in place: radius 34 (`tokens.radii.menu`), `grouped2` fill with a 1dp `separator` edge, an
 * optional `caption1 label2` title, one 44dp-minimum item per line (18dp `label2` glyph, 10dp gap,
 * `negativeInk` when destructive), 14dp-inset separators and the `tintInk` cancel item. The panel is
 * the IN-PAGE form: the spec's floating glass variant is deliberately not used here, because this
 * batch adds no glass mount point (D-S4-3-7) — the panel paints token fills only.
 *
 * A caller with no items renders NOTHING: the trigger is not painted and the composition carries no
 * dead affordance (the no-dead-affordance convention). Every label, ink and height comes from
 * [LocalUiTokens]; no `MaterialTheme` read and no literal colour exists here (G7).
 */
@Composable
internal fun HigActionMenu(
    items: List<HigActionMenuItem>,
    modifier: Modifier = Modifier,
    title: String? = null,
    triggerLabel: String = HIG_ACTION_MENU_TRIGGER,
    cancelLabel: String = HIG_ACTION_MENU_CANCEL,
) {
    if (!higActionMenuRenderable(items)) return
    val tokens = LocalUiTokens.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(tokens.radii.menu)
    Column(modifier.fillMaxWidth()) {
        HigActionMenuTrigger(
            label = triggerLabel,
            expanded = expanded,
            onToggle = { expanded = !expanded },
        )
        if (expanded) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = tokens.spacing.s8)
                        .clip(shape)
                        .background(tokens.grouped2, shape)
                        .border(width = 1.dp, color = tokens.separator, shape = shape),
            ) {
                if (title != null) {
                    Text(
                        text = title,
                        style = tokens.type.caption1,
                        color = tokens.label2,
                        modifier = Modifier.padding(horizontal = HIG_ACTION_MENU_ITEM_PADDING, vertical = tokens.spacing.s8),
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = HIG_ACTION_MENU_ITEM_PADDING),
                        thickness = 1.dp,
                        color = tokens.separator,
                    )
                }
                items.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = HIG_ACTION_MENU_ITEM_PADDING),
                            thickness = 1.dp,
                            color = tokens.separator,
                        )
                    }
                    HigActionMenuRow(
                        label = item.label,
                        ink = higActionMenuItemInk(tokens, item),
                        icon = item.icon,
                        onClick = {
                            expanded = false
                            item.onClick()
                        },
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = HIG_ACTION_MENU_ITEM_PADDING),
                    thickness = 1.dp,
                    color = tokens.separator,
                )
                HigActionMenuRow(
                    label = cancelLabel,
                    ink = tokens.tintInk,
                    icon = null,
                    emphasized = true,
                    onClick = { expanded = false },
                )
            }
        }
    }
}

/**
 * The menu's trigger: a 44dp-minimum `more` control. It publishes the [Role.Button] role and its own
 * label as one sentence, so a TalkBack user reaches the same actions the panel offers.
 */
@Composable
private fun HigActionMenuTrigger(
    label: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.sizes.touchLowerBound)
                .clickable(onClickLabel = label, onClick = onToggle)
                .semantics(mergeDescendants = true) {
                    contentDescription = higActionMenuTriggerDescription(label)
                    role = Role.Button
                    // r1 P2-3: the open/closed state is announced, so the toggle is not a visual-only change
                    // (§13 朗读). No behaviour is added — the state never gates the click.
                    stateDescription = higActionMenuStateDescription(expanded)
                }.padding(vertical = tokens.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = HigIcons.more,
            contentDescription = null,
            tint = if (expanded) tokens.tintInk else tokens.label2,
            modifier = Modifier.size(HIG_ACTION_MENU_TRIGGER_ICON),
        )
        Spacer(Modifier.width(HIG_ACTION_MENU_ITEM_GAP))
        Text(
            text = label,
            style = tokens.type.footnote,
            color = if (expanded) tokens.tintInk else tokens.label2,
        )
    }
}

/** One §9.21 menu line: the 18dp glyph (when the item carries one), the 10dp gap, the label. */
@Composable
private fun HigActionMenuRow(
    label: String,
    ink: Color,
    icon: ImageVector?,
    onClick: () -> Unit,
    emphasized: Boolean = false,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = HIG_ACTION_MENU_ITEM_MIN_HEIGHT)
                .clickable(onClickLabel = label, onClick = onClick)
                .padding(horizontal = HIG_ACTION_MENU_ITEM_PADDING, vertical = tokens.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(HIG_ACTION_MENU_ICON),
            )
            Spacer(Modifier.width(HIG_ACTION_MENU_ITEM_GAP))
        }
        Text(
            text = label,
            style = tokens.type.body,
            color = ink,
            fontWeight = if (emphasized) FontWeight.SemiBold else null,
        )
    }
}

/**
 * Whether the menu paints anything at all: an empty item list is not a dead trigger. Pure, so the
 * no-dead-affordance half of G7 is asserted without a composition.
 */
internal fun higActionMenuRenderable(items: List<HigActionMenuItem>): Boolean = items.isNotEmpty()

/**
 * The ink of one item: §4.2's `negativeInk` for the destructive action of the group and `label` for
 * every other action. Pure over the token layer, so the §9.21 「危险项 negativeInk」 rule is asserted
 * without a composition and no literal colour can appear at the call site.
 */
internal fun higActionMenuItemInk(
    tokens: UiTokens,
    item: HigActionMenuItem,
): Color = if (item.destructive) tokens.negativeInk else tokens.label

/**
 * The one trigger sentence: the visible label doubles as the announced name, so what TalkBack reads
 * and what the row paints are the same string (§13 朗读). Used by the trigger's `contentDescription`.
 */
internal fun higActionMenuTriggerDescription(label: String): String = label

/**
 * The trigger's announced open/closed state (r1 P2-3): a pure projection over the one boolean the
 * component already holds, so the two words are asserted without a composition.
 */
internal fun higActionMenuStateDescription(expanded: Boolean): String = if (expanded) HIG_ACTION_MENU_EXPANDED else HIG_ACTION_MENU_COLLAPSED
