package com.unifiedledger.ui.components.hig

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §9.15 的居中标题（规格原文）。 */
internal const val HIG_ACCOUNT_PICKER_TITLE: String = "选择账户"

/** §9.15 每行最小高 44. */
internal val HIG_PICKER_ROW_MIN_HEIGHT = 44.dp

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
    /**
     * D-376 batch 3A: an optional Sheet header action (the §9.14 top-bar right slot), e.g. the
     * account-link step's 「新建账户」. Null renders the plain Medium sheet every existing caller
     * already gets.
     */
    val headerAction: HigPickerAction? = null,
)

/**
 * §9.15's account overlay — the second-layer Medium sheet (D-S3-5): the centred title
 * [HIG_ACCOUNT_PICKER_TITLE] over one row per candidate, the selected row carrying the radio mark.
 *
 * 2026-12-12 外观迁移（D-375）：这层 Sheet 的容器早已是组件库的面，这里把内容也换过去——行是一张卡片里
 * 的组件库行（行尾单选圈），「改名」是行尾的独立文字键（仍不选中行），加载/失败/空态的说明是一句页面
 * 说明行，重试与「新建往来对象」是卡片外的文字键。文案、顺序、选中圈的门与「选中即关闭」的行为都不变。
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
    Box(modifier.fillMaxSize()) {
        HigSheetScrim(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            HigSheet(
                title = spec.title,
                variant = HigSheetVariant.Medium,
                cancelLabel = "关闭",
                onCancel = onDismiss,
                // D-376 batch 3A: the optional header action is the Sheet's confirm slot.
                confirm =
                    spec.headerAction?.let { action ->
                        HigSheetConfirm(label = action.label, enabled = true, onClick = action.onClick)
                    },
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 480.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = HIG_PICKER_BOTTOM_PADDING),
                ) {
                    if (spec.notice != null) {
                        MiuixPageLine(text = spec.notice)
                    }
                    if (spec.options.isNotEmpty()) {
                        MiuixCardGroup(modifier = Modifier.selectableGroup()) {
                            spec.options.forEachIndexed { index, option ->
                                if (index > 0) MiuixRowDivider()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BasicComponent(
                                        title = option.label,
                                        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                                        modifier = Modifier.weight(1f),
                                        onClick = { spec.onSelect(option.id) },
                                        endActions = {
                                            RadioButton(selected = option.id == spec.selectedId, onClick = null)
                                        },
                                    )
                                    val trailing = option.trailingLabel
                                    if (trailing != null && spec.onTrailing != null) {
                                        MiuixTextKey(
                                            text = trailing,
                                            onClick = { spec.onTrailing.invoke(option.id) },
                                            modifier = Modifier.padding(end = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    spec.retry?.let { retry ->
                        MiuixTextKey(
                            text = retry.label,
                            onClick = retry.onClick,
                            modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
                        )
                    }
                    spec.footer?.let { footer ->
                        MiuixTextKey(
                            text = footer.label,
                            onClick = footer.onClick,
                            modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
                        )
                    }
                }
            }
        }
    }
}
