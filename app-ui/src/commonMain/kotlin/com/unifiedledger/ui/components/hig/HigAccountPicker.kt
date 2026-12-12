package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §9.15 的居中标题（规格原文）。 */
internal const val HIG_ACCOUNT_PICKER_TITLE: String = "选择账户"

/** §9.15 每行最小高 44. */
internal val HIG_PICKER_ROW_MIN_HEIGHT = 44.dp

/** The picker's own margin around the row list. */
internal val HIG_PICKER_LIST_PADDING = 12.dp

/** The picker's bottom clearance so the last row clears the screen edge. */
internal val HIG_PICKER_BOTTOM_PADDING = 44.dp

/**
 * One single-choice row of the §9.15 picker: its stable id, the label it paints, and — for the
 * counterparty list only — the row's own secondary action (P702SPEC-03 的「改名」), which never selects
 * the row.
 */
internal data class HigPickerOption(
    val id: String,
    val label: String,
    val trailingLabel: String? = null,
)

/** A labelled action rendered under the picker's rows (retry / new counterparty). */
internal data class HigPickerAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * The complete description of one open §9.15 picker. It is captured when the user opens the layer, so
 * the layer paints exactly the list the user asked for; a list that loads asynchronously is reopened
 * rather than mutated underneath the gesture.
 */
internal data class HigPickerSpec(
    val title: String,
    val options: List<HigPickerOption>,
    val selectedId: String?,
    val onSelect: (String) -> Unit,
    val notice: String? = null,
    val retry: HigPickerAction? = null,
    val footer: HigPickerAction? = null,
    val onTrailing: ((String) -> Unit)? = null,
)

/**
 * §9.15's account overlay — the second-layer Medium sheet (D-S3-5): a `34 34 58 58` sheet inset 6 from
 * the screen edges over a SECOND scrim, with the centred title [HIG_ACCOUNT_PICKER_TITLE] and one row
 * per candidate at a 44dp minimum, the selected row carrying the `check` mark.
 *
 * The same component is the HIG family's only single-choice layer, so the entry sheet reuses it for the
 * counterparty and the refund's original transaction with their own titles (§11.3 consume order is
 * unchanged: the second layer closes before the main sheet does).
 *
 * Selecting a row reports its id and closes; [onTrailing] is the row's own secondary action (改名) and
 * never selects. [notice] renders the list's non-row state (loading / empty / read failure) and
 * [retry] its retryable affordance, so a failed read is never presented as an authoritative empty list.
 */
@Composable
internal fun HigAccountPicker(
    spec: HigPickerSpec,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Box(modifier.fillMaxSize()) {
        HigSheetScrim()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            HigSheet(
                title = spec.title,
                variant = HigSheetVariant.Medium,
                cancelLabel = "关闭",
                onCancel = onDismiss,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 480.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = HIG_PICKER_LIST_PADDING,
                                end = HIG_PICKER_LIST_PADDING,
                                bottom = HIG_PICKER_BOTTOM_PADDING,
                            ),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.s4),
                ) {
                    if (spec.notice != null) {
                        Text(
                            text = spec.notice,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                            modifier = Modifier.padding(horizontal = tokens.spacing.s12, vertical = tokens.spacing.s8),
                        )
                    }
                    Column(Modifier.selectableGroup()) {
                        spec.options.forEachIndexed { index, option ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    HigRow(
                                        title = option.label,
                                        checked = option.id == spec.selectedId,
                                        selectionRole = Role.RadioButton,
                                        showDivider = index < spec.options.lastIndex,
                                        onClick = { spec.onSelect(option.id) },
                                    )
                                }
                                val trailing = option.trailingLabel
                                if (trailing != null && spec.onTrailing != null) {
                                    HigButton(
                                        text = trailing,
                                        onClick = { spec.onTrailing.invoke(option.id) },
                                        variant = HigButtonVariant.Plain,
                                        size = HigButtonSize.Small,
                                        modifier = Modifier.padding(end = tokens.spacing.s8),
                                    )
                                }
                            }
                        }
                    }
                    if (spec.retry != null) {
                        HigButton(
                            text = spec.retry.label,
                            onClick = spec.retry.onClick,
                            variant = HigButtonVariant.Tinted,
                            size = HigButtonSize.Medium,
                            modifier = Modifier.padding(horizontal = tokens.spacing.s12),
                        )
                    }
                    if (spec.footer != null) {
                        HigButton(
                            text = spec.footer.label,
                            onClick = spec.footer.onClick,
                            variant = HigButtonVariant.Gray,
                            size = HigButtonSize.Medium,
                            modifier = Modifier.padding(horizontal = tokens.spacing.s12),
                        )
                    }
                }
            }
        }
    }
}
