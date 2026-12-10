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
import androidx.compose.ui.semantics.Role
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.TransactionAnnotationEditOutcome
import com.unifiedledger.ui.annotationEditInactiveLabel
import com.unifiedledger.ui.annotationEditOutcomeText
import com.unifiedledger.ui.annotationEditRetainedInactiveTagLabels
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigCheckRow
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.theme.LocalUiTokens

// S4-2 (D-S4-2-1/D-S4-2-2/D-S4-2-6; spec §10.7): the HIG face of the annotation-edit form. Same
// renderer, same pure decisions — the already-filtered selectable catalogs, the retained-inactive
// rows ([annotationEditRetainedInactiveTagLabels]/[annotationEditInactiveLabel]), the four-state
// outcome ([annotationEditOutcomeText]) and the whole-set replacement statement. Nothing here reads
// the database, adds a required field or changes the tag/merchant data: the rows only report the same
// touch intents the P8 body reports ([onToggleTag]/[onSelectMerchant]).
//
// D-S4-2-6: the multi-select tag rows use the existing §9.6 [HigRow] shape with its check glyph and a
// `Role.Checkbox` selection state (so TalkBack still hears an on/off choice, as the P8 `Checkbox`
// did), the single-choice merchant rows use the §9.17 [HigCheckRow]. The 停用保留 rows keep rendering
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

/**
 * The §9.21 banner kind of one surfaced outcome: the accepted / no-change states keep the P8 body's
 * positive ink and the rejected / conflict states its error ink. Pure, so the four-state mapping is
 * asserted without a composition.
 */
internal fun higAnnotationOutcomeKind(outcome: TransactionAnnotationEditOutcome): HigBannerKind =
    when (outcome) {
        is TransactionAnnotationEditOutcome.Accepted,
        is TransactionAnnotationEditOutcome.NoChange,
        -> HigBannerKind.Success
        is TransactionAnnotationEditOutcome.Rejected,
        is TransactionAnnotationEditOutcome.Conflict,
        -> HigBannerKind.Error
    }

/**
 * D-S4-2-6: the tag rows' selection role. A tag is an independent on/off choice, so the §9.6 row is a
 * `Role.Checkbox` — the role the P8 body's `Checkbox` published — and never a radio option.
 */
internal fun higAnnotationTagSelectionRole(): Role = Role.Checkbox

/**
 * D-S4-2-1: the HIG face of the annotation-edit form, entered from the host's per-screen guard. The
 * order of facts is the P8 body's: title / replacement statement / four-state outcome / tag catalog /
 * merchant catalog / actions.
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
    val tokens = LocalUiTokens.current
    val intent = state.intent
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
    ) {
        HigSmallPageHeader(
            title = HIG_ANNOTATION_EDIT_TITLE,
            onBack = onCancel,
            backEnabled = !state.submitting,
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            Text(HIG_ANNOTATION_REPLACEMENT_STATEMENT, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s12))
            state.outcome?.let { outcome ->
                HigBanner(kind = higAnnotationOutcomeKind(outcome), text = annotationEditOutcomeText(outcome))
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            Text(HIG_ANNOTATION_TAG_SECTION, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s8))
            when {
                // Null = not yet loaded / unwired: an honest 载入中, never an authoritative empty picker.
                tagOptions == null -> Text(HIG_ANNOTATION_TAGS_LOADING, style = tokens.type.footnote, color = tokens.label2)
                tagOptions.isEmpty() && annotationEditRetainedInactiveTagLabels(intent, tagOptions).isEmpty() ->
                    Text(HIG_ANNOTATION_TAGS_EMPTY, style = tokens.type.footnote, color = tokens.label2)
                else -> {
                    val retainedTags = annotationEditRetainedInactiveTagLabels(intent, tagOptions)
                    val rowCount = tagOptions.size + retainedTags.size
                    HigGroupedList {
                        tagOptions.forEachIndexed { index, tag ->
                            val id = TagId(tag.id)
                            HigRow(
                                title = tag.name,
                                checked = id in intent.tagIds,
                                enabled = !state.submitting,
                                selectionRole = higAnnotationTagSelectionRole(),
                                showDivider = index < rowCount - 1,
                                onClick = { onToggleTag(id) },
                            )
                        }
                        // 停用保留: a retained inactive reference renders checked and inert with the
                        // （已停用） marker — kept by the replacement, never offered as a new pick.
                        retainedTags.forEachIndexed { index, (_, label) ->
                            HigRow(
                                title = label,
                                checked = true,
                                enabled = false,
                                showDivider = tagOptions.size + index < rowCount - 1,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(tokens.spacing.s16))
            Text(HIG_ANNOTATION_MERCHANT_SECTION, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s8))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(tokens.spacing.s8)) {
                HigCheckRow(
                    text = HIG_ANNOTATION_NO_MERCHANT,
                    selected = intent.merchantId == null,
                    onSelect = { onSelectMerchant(null) },
                    enabled = !state.submitting,
                )
                if (merchantOptions == null) {
                    // Null = not yet loaded / unwired: honest 载入中, never an authoritative empty picker.
                    Text(HIG_ANNOTATION_MERCHANTS_LOADING, style = tokens.type.footnote, color = tokens.label2)
                } else {
                    merchantOptions.forEach { merchant ->
                        val id = MerchantId(merchant.id)
                        HigCheckRow(
                            text = merchant.name,
                            selected = intent.merchantId == id,
                            onSelect = { onSelectMerchant(id) },
                            enabled = !state.submitting,
                        )
                    }
                    // The retained inactive merchant is the KEPT association, so re-selecting it is not
                    // a new pick — the row renders with the marker.
                    val retainedInactiveMerchant =
                        intent.merchantId?.takeIf { current -> merchantOptions.none { it.id == current.value } }
                    if (retainedInactiveMerchant != null) {
                        HigCheckRow(
                            text = annotationEditInactiveLabel(intent.inactiveMerchantLabel ?: retainedInactiveMerchant.value),
                            selected = intent.merchantId == retainedInactiveMerchant,
                            onSelect = { onSelectMerchant(retainedInactiveMerchant) },
                            enabled = !state.submitting,
                        )
                    }
                }
            }
            Spacer(Modifier.height(tokens.spacing.s24))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HigButton(
                    text = HIG_ANNOTATION_CANCEL,
                    onClick = onCancel ?: {},
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Large,
                    enabled = onCancel != null && !state.submitting,
                )
                Spacer(Modifier.weight(1f))
                HigButton(
                    text = if (state.submitting) HIG_ANNOTATION_SUBMITTING else HIG_ANNOTATION_CONFIRM,
                    onClick = { onConfirm?.invoke() },
                    variant = HigButtonVariant.Filled,
                    size = HigButtonSize.Large,
                    enabled = onConfirm != null && !state.submitting,
                )
            }
        }
    }
}
