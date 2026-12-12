package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.TransactionAnnotationEditOutcome
import com.unifiedledger.ui.annotationEditInactiveLabel
import com.unifiedledger.ui.annotationEditOutcomeText
import com.unifiedledger.ui.annotationEditRetainedInactiveTagLabels
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixCardNote
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2/D-S4-2-6; spec §10.7): the HIG face of the annotation-edit form. Same
// renderer, same pure decisions — the already-filtered selectable catalogs, the retained-inactive
// rows ([annotationEditRetainedInactiveTagLabels]/[annotationEditInactiveLabel]), the four-state
// outcome ([annotationEditOutcomeText]) and the whole-set replacement statement. Nothing here reads
// the database, adds a required field or changes the tag/merchant data: the rows only report the same
// touch intents the P8 body reports ([onToggleTag]/[onSelectMerchant]).
//
// D-S4-2-6: the multi-select tag rows publish an on/off choice (a checkbox mark with the `selectable`
// role of a tag), the single-choice merchant rows a radio mark. The 停用保留 rows keep rendering
// checked and inert with the （已停用） marker; the note bound, the empty/loading placeholders and the
// submitting key text are the P8 body's own strings.
//
// D-S4-2-5: no amount is rendered on this face.

/** The §9.1-style page heading, verbatim from the P8 body's title row. */
internal const val HIG_ANNOTATION_EDIT_TITLE: String = "标签与商家"

/** The P8 body's whole-set replacement statement, verbatim. */
internal const val HIG_ANNOTATION_REPLACEMENT_STATEMENT: String =
    "本次选择会整体替换该交易的标签与商家；修改不影响金额、分录与余额。"

/** The P8 body's tag section caption, verbatim. */
internal const val HIG_ANNOTATION_TAG_SECTION: String = "标签（可选，可多选）"

/** The P8 body's merchant section caption, verbatim. */
internal const val HIG_ANNOTATION_MERCHANT_SECTION: String = "商家（可选，最多一个）"

/** The P8 body's no-merchant row, verbatim. */
internal const val HIG_ANNOTATION_NO_MERCHANT: String = "不关联商家"

/** The P8 body's tag catalog placeholder, verbatim (null projection = honest 载入中). */
internal const val HIG_ANNOTATION_TAGS_LOADING: String = "标签目录载入中…"

/** The P8 body's empty tag catalog line, verbatim. */
internal const val HIG_ANNOTATION_TAGS_EMPTY: String = "当前没有可选的标签。"

/** The P8 body's merchant catalog placeholder, verbatim. */
internal const val HIG_ANNOTATION_MERCHANTS_LOADING: String = "商家目录载入中…"

/** The P8 body's cancel key, verbatim. */
internal const val HIG_ANNOTATION_CANCEL: String = "取消"

/** The P8 body's confirm key, verbatim. */
internal const val HIG_ANNOTATION_CONFIRM: String = "确认修改"

/** The P8 body's in-flight key text, verbatim (the confirm key renames itself while submitting). */
internal const val HIG_ANNOTATION_SUBMITTING: String = "提交中…"

/** 结尾动作行的左右边距与两键间距，沿用旧动作栏的 16 / 10；提交中留白前的 12。 */
private val HIG_ANNOTATION_ACTION_SIDE_PADDING = 16.dp
private val HIG_ANNOTATION_ACTION_GAP = 10.dp
private val HIG_ANNOTATION_ACTION_TOP_GAP = 16.dp

/** The two inks the P8 body's four-state outcome line uses (primary → `primary`, error → `error`). */
internal enum class HigAnnotationOutcomeTone {
    Positive,
    Negative,
}

/**
 * The ink of one surfaced outcome: the accepted / no-change states keep the P8 body's positive ink and
 * the rejected / conflict states its error ink. Pure, so the four-state mapping is asserted without a
 * composition.
 *
 * r1 P2-2a: this face deliberately does NOT paint the outcome as a §9.21 banner. The P8 body announces
 * all four states through a POLITE live region, and a banner's role table would turn the two error
 * kinds ASSERTIVE. The urgency the P8 body states wins over the banner skin, so the line keeps its own
 * polite live region ([higAnnotationOutcomeLiveRegion]) and only the ink is delegated here.
 */
internal fun higAnnotationOutcomeTone(outcome: TransactionAnnotationEditOutcome): HigAnnotationOutcomeTone =
    when (outcome) {
        is TransactionAnnotationEditOutcome.Accepted,
        is TransactionAnnotationEditOutcome.NoChange,
        -> HigAnnotationOutcomeTone.Positive
        is TransactionAnnotationEditOutcome.Rejected,
        is TransactionAnnotationEditOutcome.Conflict,
        -> HigAnnotationOutcomeTone.Negative
    }

/**
 * r1 P2-2a: the outcome line's announcement urgency, verbatim from the P8 body — POLITE for every one
 * of the four states (the rejected/conflict states are NOT upgraded to assertive).
 */
internal fun higAnnotationOutcomeLiveRegion(): LiveRegionMode = LiveRegionMode.Polite

/**
 * D-S4-2-6: the tag rows' selection role. A tag is an independent on/off choice, so the row is a
 * `Role.Checkbox` — the role the P8 body's `Checkbox` published — and never a radio option.
 */
internal fun higAnnotationTagSelectionRole(): Role = Role.Checkbox

/**
 * G6 (r1 P2-5): the confirm key's availability — the host wired the command AND no commit is in
 * flight (the P8 body's 提交中不重入). The screen reads this projection.
 */
internal fun higAnnotationConfirmEnabled(
    wired: Boolean,
    submitting: Boolean,
): Boolean = wired && !submitting

/** G6 (r1 P2-5): the cancel key's availability — wired AND no commit in flight. */
internal fun higAnnotationCancelEnabled(
    wired: Boolean,
    submitting: Boolean,
): Boolean = wired && !submitting

/** G6 (r1 P2-5): the page exit's availability — the P8 body's 提交中不重入 gate on 返回. */
internal fun higAnnotationBackEnabled(submitting: Boolean): Boolean = !submitting

/**
 * D-S4-2-1: the HIG face of the annotation-edit form, entered from the host's per-screen guard. The
 * order of facts is the P8 body's: replacement statement / four-state outcome / tag catalog /
 * merchant catalog / actions.
 *
 * 2026-12-12 外观迁移（D-375）：整页换成组件库的推入页版式——顶部是内容里的「‹ 返回」加大标题，两段
 * 目录各是一个组头加一张卡片，标签行尾是组件库的勾选框、商家行尾是单选圈，结尾是文字键「取消」与
 * 组件库主按钮「确认修改」，取色与字号走 `MiuixTheme`。
 */
@Composable
internal fun HigAnnotationEditScreen(
    state: P503AppState.TransactionAnnotationEdit,
    tagOptions: List<CatalogItem>?,
    merchantOptions: List<CatalogItem>?,
    onToggleTag: (TagId) -> Unit,
    onSelectMerchant: (MerchantId?) -> Unit,
    onConfirm: (() -> Unit)?,
    onCancel: (() -> Unit)?,
) {
    val intent = state.intent
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势；提交中这一行不响应。
        MiuixBackLink(
            label = HIG_SMALL_PAGE_BACK,
            onClick = onCancel ?: {},
            enabled = higAnnotationBackEnabled(state.submitting),
        )
        HigLargeTitle(title = HIG_ANNOTATION_EDIT_TITLE)
        MiuixPageLine(text = HIG_ANNOTATION_REPLACEMENT_STATEMENT)
        state.outcome?.let { outcome ->
            // r1 P2-2a: the four-state line keeps the P8 body's POLITE live region and its ink split;
            // a banner skin is not used because its error kinds would turn it ASSERTIVE.
            val message = annotationEditOutcomeText(outcome)
            Text(
                text = message,
                style = MiuixTheme.textStyles.body2,
                color =
                    if (higAnnotationOutcomeTone(outcome) == HigAnnotationOutcomeTone.Positive) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.error
                    },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_SECTION_INSET, vertical = 4.dp)
                        .semantics {
                            contentDescription = message
                            liveRegion = higAnnotationOutcomeLiveRegion()
                        },
            )
        }
        MiuixGroupHeader(HIG_ANNOTATION_TAG_SECTION)
        when {
            // Null = not yet loaded / unwired: an honest 载入中, never an authoritative empty picker.
            tagOptions == null -> MiuixPageLine(text = HIG_ANNOTATION_TAGS_LOADING)
            tagOptions.isEmpty() && annotationEditRetainedInactiveTagLabels(intent, tagOptions).isEmpty() ->
                MiuixPageLine(text = HIG_ANNOTATION_TAGS_EMPTY)
            else -> {
                val retainedTags = annotationEditRetainedInactiveTagLabels(intent, tagOptions)
                MiuixCardGroup {
                    tagOptions.forEachIndexed { index, tag ->
                        if (index > 0) MiuixRowDivider()
                        val id = TagId(tag.id)
                        BasicComponent(
                            title = tag.name,
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            enabled = !state.submitting,
                            onClick = { onToggleTag(id) },
                            endActions = {
                                Checkbox(
                                    state = ToggleableState(id in intent.tagIds),
                                    onClick = { onToggleTag(id) },
                                    enabled = !state.submitting,
                                )
                            },
                        )
                    }
                    // 停用保留: a retained inactive reference renders checked and inert with the
                    // （已停用） marker — kept by the replacement, never offered as a new pick.
                    // r1 P2-2b: it still carries the selection role, so the inert row publishes
                    // 「已选中，不可用」 instead of dropping to a bare label.
                    retainedTags.forEachIndexed { index, (_, label) ->
                        if (tagOptions.size + index > 0) MiuixRowDivider()
                        BasicComponent(
                            title = label,
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onSurfaceVariantSummary),
                            enabled = false,
                            endActions = {
                                Checkbox(state = ToggleableState(true), onClick = null, enabled = false)
                            },
                        )
                    }
                }
            }
        }
        MiuixGroupHeader(HIG_ANNOTATION_MERCHANT_SECTION)
        MiuixCardGroup {
            Column(Modifier.selectableGroup()) {
                BasicComponent(
                    title = HIG_ANNOTATION_NO_MERCHANT,
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    enabled = !state.submitting,
                    onClick = { onSelectMerchant(null) },
                    endActions = {
                        RadioButton(selected = intent.merchantId == null, onClick = null, enabled = !state.submitting)
                    },
                )
                if (merchantOptions == null) {
                    // Null = not yet loaded / unwired: honest 载入中, never an authoritative empty picker.
                    MiuixRowDivider()
                    MiuixCardNote(text = HIG_ANNOTATION_MERCHANTS_LOADING)
                } else {
                    merchantOptions.forEach { merchant ->
                        val id = MerchantId(merchant.id)
                        MiuixRowDivider()
                        BasicComponent(
                            title = merchant.name,
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            enabled = !state.submitting,
                            onClick = { onSelectMerchant(id) },
                            endActions = {
                                RadioButton(selected = intent.merchantId == id, onClick = null, enabled = !state.submitting)
                            },
                        )
                    }
                    // The retained inactive merchant is the KEPT association, so re-selecting it is not
                    // a new pick — the row renders with the marker.
                    val retainedInactiveMerchant =
                        intent.merchantId?.takeIf { current -> merchantOptions.none { it.id == current.value } }
                    if (retainedInactiveMerchant != null) {
                        MiuixRowDivider()
                        BasicComponent(
                            title = annotationEditInactiveLabel(intent.inactiveMerchantLabel ?: retainedInactiveMerchant.value),
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onSurfaceVariantSummary),
                            enabled = !state.submitting,
                            onClick = { onSelectMerchant(retainedInactiveMerchant) },
                            endActions = {
                                RadioButton(
                                    selected = intent.merchantId == retainedInactiveMerchant,
                                    onClick = null,
                                    enabled = !state.submitting,
                                )
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(HIG_ANNOTATION_ACTION_TOP_GAP))
        // 危险动作之外的两个出口：取消是文字键，确认修改是唯一主按钮。
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_ANNOTATION_ACTION_SIDE_PADDING),
            horizontalArrangement = Arrangement.spacedBy(HIG_ANNOTATION_ACTION_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixTextKey(
                text = HIG_ANNOTATION_CANCEL,
                onClick = onCancel ?: {},
                enabled = higAnnotationCancelEnabled(wired = onCancel != null, submitting = state.submitting),
            )
            MiuixPrimaryButton(
                text = if (state.submitting) HIG_ANNOTATION_SUBMITTING else HIG_ANNOTATION_CONFIRM,
                onClick = { onConfirm?.invoke() },
                enabled = higAnnotationConfirmEnabled(wired = onConfirm != null, submitting = state.submitting),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
