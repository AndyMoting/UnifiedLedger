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
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.TransactionAnnotationEditOutcome
import com.unifiedledger.ui.annotationEditInactiveLabel
import com.unifiedledger.ui.annotationEditOutcomeText
import com.unifiedledger.ui.annotationEditRetainedInactiveTagLabels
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

/** The two inks the P8 body's four-state outcome line uses (primary → `tintInk`, error → `negativeInk`). */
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
 * all four states through a POLITE live region, and `HigBanner`'s role table would turn the two error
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
 * D-S4-2-6: the tag rows' selection role. A tag is an independent on/off choice, so the §9.6 row is a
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
            backEnabled = higAnnotationBackEnabled(state.submitting),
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
                // r1 P2-2a: the four-state line keeps the P8 body's POLITE live region and its ink split;
                // the §9.21 banner skin is not used because its error kinds would turn it ASSERTIVE.
                val message = annotationEditOutcomeText(outcome)
                Text(
                    text = message,
                    style = tokens.type.footnote,
                    color =
                        if (higAnnotationOutcomeTone(outcome) == HigAnnotationOutcomeTone.Positive) {
                            tokens.tintInk
                        } else {
                            tokens.negativeInk
                        },
                    modifier =
                        Modifier.semantics {
                            contentDescription = message
                            liveRegion = higAnnotationOutcomeLiveRegion()
                        },
                )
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
                    // r1 P2-1: `flush` — the scrolling column already carries the §9.6 page inset.
                    HigGroupedList(flush = true) {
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
                        // r1 P2-2b: it still carries the selection role, so the inert row publishes
                        // 「已选中，不可用」 instead of dropping to a bare label.
                        retainedTags.forEachIndexed { index, (_, label) ->
                            HigRow(
                                title = label,
                                checked = true,
                                enabled = false,
                                selectionRole = higAnnotationTagSelectionRole(),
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
                    enabled = higAnnotationCancelEnabled(wired = onCancel != null, submitting = state.submitting),
                )
                Spacer(Modifier.weight(1f))
                HigButton(
                    text = if (state.submitting) HIG_ANNOTATION_SUBMITTING else HIG_ANNOTATION_CONFIRM,
                    onClick = { onConfirm?.invoke() },
                    variant = HigButtonVariant.Filled,
                    size = HigButtonSize.Large,
                    enabled = higAnnotationConfirmEnabled(wired = onConfirm != null, submitting = state.submitting),
                )
            }
        }
    }
}
