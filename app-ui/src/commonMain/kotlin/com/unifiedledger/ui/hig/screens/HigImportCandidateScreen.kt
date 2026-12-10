package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.AccountKind
import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftField
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.importDecisionDraftEditableFields
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.ImportDecisionFieldUpdate
import com.unifiedledger.ui.ImportDecisionFormFace
import com.unifiedledger.ui.ImportDuplicateReviewUiDecision
import com.unifiedledger.ui.ImportMappingNotice
import com.unifiedledger.ui.ImportRefundRouteOffer
import com.unifiedledger.ui.ImportRouteWriteState
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503ImportDecisionValidation
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigFloatingField
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateClassLabel
import com.unifiedledger.ui.importCandidateMetaText
import com.unifiedledger.ui.importComparisonSnapshotText
import com.unifiedledger.ui.importDecisionCatalogPlaceholder
import com.unifiedledger.ui.importDecisionCategoryOptions
import com.unifiedledger.ui.importDecisionDraftShapeForRow
import com.unifiedledger.ui.importDecisionFormFace
import com.unifiedledger.ui.importDetailNoteLine
import com.unifiedledger.ui.importDetailShowsMatchBasis
import com.unifiedledger.ui.importDetailShowsNote
import com.unifiedledger.ui.importDuplicateReviewComparisonToggleDescription
import com.unifiedledger.ui.importDuplicateReviewComparisonToggleText
import com.unifiedledger.ui.importDuplicateReviewTarget
import com.unifiedledger.ui.importIncompleteSourceFactsExplanation
import com.unifiedledger.ui.importMatchBasisLines
import com.unifiedledger.ui.importPossibleExistingSourceText
import com.unifiedledger.ui.importRefundInheritedCategoryLabel
import com.unifiedledger.ui.importRefundOfferKind
import com.unifiedledger.ui.importRefundOfferText
import com.unifiedledger.ui.importRefundRouteOffer
import com.unifiedledger.ui.importRefundStoredRouteNeedsReview
import com.unifiedledger.ui.importReviewNoticeText
import com.unifiedledger.ui.importRouteAppendAllowed
import com.unifiedledger.ui.importRouteAuthorizedKind
import com.unifiedledger.ui.importRouteDetailShowsDraftForm
import com.unifiedledger.ui.importRouteReviewFlagText
import com.unifiedledger.ui.importSessionReviewMarkerText
import com.unifiedledger.ui.initialDetailExpandedRows
import com.unifiedledger.ui.selectable
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-4-3: 文案不新造). */
internal const val HIG_IMPORT_CANDIDATE_TITLE: String = "候选详情"

/** The P8 detail face's own sentences, each verbatim from its branch. */
internal const val HIG_IMPORT_DETAIL_UNAVAILABLE: String = "无法读取候选详情（本地数据库不可用）。"
internal const val HIG_IMPORT_DETAIL_ABSENT: String = "该候选不存在或不在当前账本。"
internal const val HIG_IMPORT_DRAFT_CONFLICT: String =
    "草稿已被其他编辑更新，本次输入未保存；当前输入仍保留。请重新打开候选后再保存，避免覆盖外部编辑。"
internal const val HIG_IMPORT_REOPEN: String = "重新打开候选"
internal const val HIG_IMPORT_REOPEN_DESCRIPTION: String = "重新打开候选"
internal const val HIG_IMPORT_ROUTE_UNCONFIRMED: String = "本次保存可能已生效，但详情未能确认；请重新读取详情核对，勿直接再次保存。"
internal const val HIG_IMPORT_RELOADING: String = "正在重新读取详情……"
internal const val HIG_IMPORT_RELOAD: String = "重新读取详情"
internal const val HIG_IMPORT_RELOAD_DESCRIPTION: String = "重新读取详情"
internal const val HIG_IMPORT_MATCH_BASIS: String = "匹配依据"

/** The decision-form labels of the P8 body (`ImportDecisionFormSection`), verbatim. */
internal const val HIG_IMPORT_FORM_TITLE: String = "补齐决策"
internal const val HIG_IMPORT_FORM_CATEGORY: String = "分类"
internal const val HIG_IMPORT_FORM_FUNDING: String = "资金账户"
internal const val HIG_IMPORT_FORM_FROM: String = "转出账户"
internal const val HIG_IMPORT_FORM_TO: String = "转入账户"
internal const val HIG_IMPORT_FORM_ASSET: String = "资产腿账户"
internal const val HIG_IMPORT_FORM_CREDIT: String = "信用账户"
internal const val HIG_IMPORT_FIELD_ORIGINAL: String = "原交易标识"
internal const val HIG_IMPORT_FIELD_ASSET_LEG: String = "资产腿金额（可空）"
internal const val HIG_IMPORT_FIELD_CREDIT_LEG: String = "信用腿金额（可空）"
internal const val HIG_IMPORT_FIELD_CONFIRMED_AT: String = "确认时间（必填）"
internal const val HIG_IMPORT_CONFIRMED_AT_SUPPORT: String = "mixed 候选必须填写确认时间"
internal const val HIG_IMPORT_DECISION_INCOMPLETE: String = "决策未补全，尚不可提交确认"
internal const val HIG_IMPORT_DECISION_INCOMPLETE_TIME: String = "（须填写确认时间）"
internal const val HIG_IMPORT_DECISION_DONE: String = "决策已补全。"
internal const val HIG_IMPORT_REMEMBER_TITLE: String = "记住账户／分类映射"
internal const val HIG_IMPORT_REMEMBER_BODY: String =
    "只记住本次明确选择的账户与分类；未来同类空白预填，不覆盖已填内容，也不改变已存路线或确认。"
internal const val HIG_IMPORT_REMEMBER_DESCRIPTION: String = "记住账户／分类映射"

/** The stored-route face of the P8 body, verbatim (its kind words, legs and notes). */
internal const val HIG_IMPORT_STORED_ROUTE_PREFIX: String = "已存路线 #"
internal const val HIG_IMPORT_ROUTE_CONFIRM_NOTE: String = "确认将按该已存路线入账。"
internal const val HIG_IMPORT_ROUTE_FLAG_PREFIX: String = "复核标记："
internal const val HIG_IMPORT_ROUTE_KIND_EXPENSE: String = "普通支出"
internal const val HIG_IMPORT_ROUTE_KIND_INCOME: String = "普通收入"
internal const val HIG_IMPORT_ROUTE_KIND_FALLBACK: String = "退款返款收入"
internal const val HIG_IMPORT_ROUTE_KIND_REFUND: String = "关联退款"
internal const val HIG_IMPORT_ROUTE_KIND_TRANSFER: String = "账户转账"
internal const val HIG_IMPORT_UNRESOLVED: String = "未解"
internal const val HIG_IMPORT_REFUND_MISMATCH_PREFIX: String = "已存关联退款路线与当前读取不一致："
internal const val HIG_IMPORT_REFUND_MISMATCH: String = "已存关联退款路线与当前读取不一致，请重新复核后再决定。"
internal const val HIG_IMPORT_REFUND_NO_DOWNGRADE: String = "不会自动改为返款收入，也不会自动切换旧路线。"
internal const val HIG_IMPORT_REFUND_RECHECK: String = "重新复核原交易关联"
internal const val HIG_IMPORT_REFUND_RECHECK_DESCRIPTION: String = "重新复核原交易关联"
internal const val HIG_IMPORT_REPAIR_TITLE: String = "修正入账路线"
internal const val HIG_IMPORT_REPAIR_FALLBACK: String = "未唯一关联原支出：将按普通收入「退款返款」入账，原交易不改写，并保留复核标记。"
internal const val HIG_IMPORT_REPAIR_PREFIX: String = "将按实际方向记为"
internal const val HIG_IMPORT_REPAIR_SUFFIX: String = "（追加一条只读决定，不改写来源事实）。"
internal const val HIG_IMPORT_REPAIR_TRANSFER_NOTE: String = "确认预览会显示复核标记：由缺腿转账修正为普通收支。"
internal const val HIG_IMPORT_ROUTE_SAVING: String = "路线保存中……"
internal const val HIG_IMPORT_ROUTE_SAVE: String = "保存修正路线"
internal const val HIG_IMPORT_ROUTE_SAVE_DESCRIPTION: String = "保存修正路线"

/** The refund-route section of the P8 body, verbatim. */
internal const val HIG_IMPORT_REFUND_LINKED_TITLE: String = "关联退款"
internal const val HIG_IMPORT_REFUND_FALLBACK_TITLE: String = "退款返款（未关联原支出）"
internal const val HIG_IMPORT_REFUND_RESAVE_NOTE: String =
    "已存路线保留在历史，不会被改写；下面的决定将作为一条新修订追加，确认时以最新修订为准。"
internal const val HIG_IMPORT_REFUND_ORIGINAL_PREFIX: String = "原交易 "
internal const val HIG_IMPORT_REFUND_INHERITED_PREFIX: String = "继承分类 "
internal const val HIG_IMPORT_REFUND_INHERITED_SUFFIX: String = "（只读，随原支出）"
internal const val HIG_IMPORT_REFUND_CATEGORY: String = "收款分类（普通收入）"
internal const val HIG_IMPORT_REFUND_ACCOUNT: String = "到账账户"
internal const val HIG_IMPORT_REFUND_SAVE_DESCRIPTION: String = "保存退款路线"
internal const val HIG_IMPORT_REFUND_SAVE_LINKED: String = "保存关联退款路线"
internal const val HIG_IMPORT_REFUND_SAVE_FALLBACK: String = "保存返款路线"
internal const val HIG_IMPORT_REFUND_RESAVE_LINKED: String = "另存关联退款路线"
internal const val HIG_IMPORT_REFUND_RESAVE_FALLBACK: String = "另存返款路线"

/** The duplicate-review section of the P8 body, verbatim. */
internal const val HIG_IMPORT_DUP_NONE: String = "无重复候选。"
internal const val HIG_IMPORT_DUP_ABSENT: String = "该候选不存在或不在当前账本。"
internal const val HIG_IMPORT_DUP_UNAVAILABLE: String = "无法读取重复比较信息（本地数据库不可用）。"
internal const val HIG_IMPORT_DUP_TITLE: String = "重复比较"
internal const val HIG_IMPORT_DUP_TYPE_PREFIX: String = "类型："
internal const val HIG_IMPORT_DUP_STATUS_PREFIX: String = "最新状态："
internal const val HIG_IMPORT_DUP_REVIEWED_PREFIX: String = "已处置："
internal const val HIG_IMPORT_DUP_REVIEWED_MIDDLE: String = "（理由 token："
internal const val HIG_IMPORT_DUP_REVIEWED_SUFFIX: String = "）"
internal const val HIG_IMPORT_DUP_PENDING: String = "审核提交中……"
internal const val HIG_IMPORT_DUP_ACTIONS: String = "人工处置（三值）"
internal const val HIG_IMPORT_DUP_CONFIRM: String = "确认重复"
internal const val HIG_IMPORT_DUP_DISTINCT: String = "不是重复"
internal const val HIG_IMPORT_DUP_DISMISS: String = "略过相似"

/** The selection row and batch entry of the P8 body, verbatim. */
internal const val HIG_IMPORT_SELECT_HINT: String = "勾选进入批量确认（须先补齐决策）"
internal const val HIG_IMPORT_NOT_SELECTABLE_PREFIX: String = "该候选当前不可勾选"
internal const val HIG_IMPORT_NOT_SELECTABLE_DUPLICATE: String = "（疑似重复须先完成人工处置）"
internal const val HIG_IMPORT_NOT_SELECTABLE_SUFFIX: String = "。"
internal const val HIG_IMPORT_BATCH_ENTRY: String = "进入批量确认"

/** The P8 body's own selection-box announcement. */
internal const val HIG_IMPORT_CANDIDATE_SELECT_DESCRIPTION: String = "勾选候选"

/**
 * The P8 body's mapping-notice sentence (one per enum value), verbatim; the ink split (the remembered
 * confirmation is positive, the two failures negative) is the body's own rule.
 */
internal fun higImportMappingNoticeText(notice: ImportMappingNotice): String =
    when (notice) {
        ImportMappingNotice.REMEMBERED -> "已记住本次明确选择的账户／分类，仅用于未来同类单据的空白预填。"
        ImportMappingNotice.READ_FAILED -> "无法读取已保存的草稿或已记住的账户／分类映射；本次未自动填充，其他字段不受影响。"
        ImportMappingNotice.WRITE_FAILED -> "未能保存映射；已记住的旧映射保持不变，请稍后重试。"
    }

/** The positive tone of [ImportMappingNotice.REMEMBERED] (the P8 body's `colorScheme.primary`). */
internal fun higImportMappingNoticePositive(notice: ImportMappingNotice): Boolean = notice == ImportMappingNotice.REMEMBERED

/** The P8 body's one-form-field label helper: the `●`/`○` option text of the selection rows. */
internal fun higImportOptionText(
    label: String,
    selected: Boolean,
): String = if (selected) "● $label" else "○ $label"

/** The stored route's own kind word, in the P8 body's four-value vocabulary. */
internal fun higImportRouteKindText(kind: ImportRouteKind): String =
    when (kind) {
        ImportRouteKind.ORDINARY_EXPENSE -> HIG_IMPORT_ROUTE_KIND_EXPENSE
        ImportRouteKind.ORDINARY_INCOME -> HIG_IMPORT_ROUTE_KIND_INCOME
        ImportRouteKind.REFUND_FALLBACK_INCOME -> HIG_IMPORT_ROUTE_KIND_FALLBACK
        ImportRouteKind.REFUND_RECEIPT -> HIG_IMPORT_ROUTE_KIND_REFUND
        ImportRouteKind.ACCOUNT_TRANSFER -> HIG_IMPORT_ROUTE_KIND_TRANSFER
    }

/** The stored route's leg line, byte-for-byte the P8 body's three templates. */
internal fun higImportStoredRouteLegs(
    kind: ImportRouteKind,
    fromAccountId: String?,
    toAccountId: String?,
    originalTransactionId: String?,
    inheritedCategoryLabel: String,
    categoryId: String?,
    fundingAccountId: String?,
): String =
    when (kind) {
        ImportRouteKind.ACCOUNT_TRANSFER ->
            "转出账户 ${fromAccountId ?: HIG_IMPORT_UNRESOLVED}；转入账户 ${toAccountId ?: HIG_IMPORT_UNRESOLVED}"
        ImportRouteKind.REFUND_RECEIPT ->
            "原交易 ${originalTransactionId ?: HIG_IMPORT_UNRESOLVED}；" +
                "继承分类 $inheritedCategoryLabel（随原支出，不记普通收入）；" +
                "到账账户 ${fundingAccountId ?: HIG_IMPORT_UNRESOLVED}"
        else -> "分类 ${categoryId ?: HIG_IMPORT_UNRESOLVED}；资金账户 ${fundingAccountId ?: HIG_IMPORT_UNRESOLVED}"
    }

/** The P8 body's one error sentence: the missing-field summary with its conditional time suffix. */
internal fun higImportDecisionSummaryText(missingConfirmedAt: Boolean): String {
    val suffix = if (missingConfirmedAt) HIG_IMPORT_DECISION_INCOMPLETE_TIME else ""
    return HIG_IMPORT_DECISION_INCOMPLETE + suffix + "。"
}

/** The P8 body's not-selectable sentence, with its conditional suspected-duplicate suffix. */
internal fun higImportNotSelectableText(suspectedDuplicate: Boolean): String {
    val suffix = if (suspectedDuplicate) HIG_IMPORT_NOT_SELECTABLE_DUPLICATE else ""
    return HIG_IMPORT_NOT_SELECTABLE_PREFIX + suffix + HIG_IMPORT_NOT_SELECTABLE_SUFFIX
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the import candidate detail, entered from the host's
 * per-screen guard.
 *
 * Every sentence, count, conditional, disabled condition and callback is the P8 body's own projection
 * (D-S4-4-2/D-S4-4-3): the notice banner, the mapping notice and the draft-conflict/route-write
 * blocks keep their words and inks; the candidate facts, the match basis, the note, the selection
 * gate, the decision form, the remember-mapping action, the stored route, the refund route, the
 * duplicate review and the batch-confirm entry all keep their existing order and semantics. The
 * containers are the §9.6/§9.12/§9.13/§9.21 material (solid `grouped2` cards, separator rows, the
 * floating-label field and §9.13 keys); zero glass mount is added (D-S4-4-4).
 *
 * The amount line passes the display mask (D-S4-4-6); a composite line that embeds an amount is not
 * re-worded, only the amount segment would be masked — this face states the candidate amount alone.
 */
@Composable
internal fun HigImportCandidateScreen(
    state: P503AppState.ImportCandidateDetail,
    defaultCurrency: CurrencyUnit,
    validation: P503ImportDecisionValidation,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
    catalogLoading: Boolean,
    onUpdateDecisionField: (ImportDecisionFieldUpdate) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onSubmitDuplicateReview: (ImportDuplicateReviewUiDecision) -> Unit,
    routeRepairWired: Boolean,
    onSubmitImportRoute: (ImportRouteKind) -> Unit,
    onReloadImportRouteDetail: () -> Unit,
    onRememberImportMapping: (AccountId?, CategoryId?) -> Unit,
    onReopenImportCandidate: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
    onClose: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val profile = LocalUiPresentationProfile.current
    // D-S4-4-6/r1 P1-2: the SAME display mask the entry rows and the batch titles read — the detail's
    // own amount line is masked here too, so opening a candidate can never bypass the mask.
    val masked = LocalAmountMask.current
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        HigSmallPageHeader(title = HIG_IMPORT_CANDIDATE_TITLE, onBack = onClose)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(bottom = tokens.spacing.s24),
        ) {
            state.notice?.let { notice ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    HigBanner(kind = HigBannerKind.Error, text = importReviewNoticeText(notice))
                    Spacer(Modifier.height(tokens.spacing.s8))
                }
            }
            state.mappingNotice?.let { notice ->
                Text(
                    text = higImportMappingNoticeText(notice),
                    style = tokens.type.footnote,
                    color = if (higImportMappingNoticePositive(notice)) tokens.tintInk else tokens.negativeInk,
                )
                Spacer(Modifier.height(tokens.spacing.s8))
            }
            if (state.importDraftConflict) {
                HigSectionCard(title = "") {
                    Text(HIG_IMPORT_DRAFT_CONFLICT, style = tokens.type.body, color = tokens.negativeInk)
                    HigButton(
                        text = HIG_IMPORT_REOPEN,
                        onClick = onReopenImportCandidate,
                        variant = HigButtonVariant.Tinted,
                        size = HigButtonSize.Medium,
                        modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REOPEN_DESCRIPTION },
                    )
                }
            }
            // D-372 batch 2c: a stored route whose append outcome is unproven blocks a second append
            // and offers the targeted re-read; the words and the gate are the P8 body's own.
            if (state.routeWriteState != ImportRouteWriteState.NONE || state.routeReloadPending) {
                HigCard {
                    Text(HIG_IMPORT_ROUTE_UNCONFIRMED, style = tokens.type.body, color = tokens.negativeInk)
                    if (state.routeReloadPending) {
                        Text(HIG_IMPORT_RELOADING, style = tokens.type.footnote, color = tokens.label2)
                    } else {
                        HigButton(
                            text = HIG_IMPORT_RELOAD,
                            onClick = onReloadImportRouteDetail,
                            variant = HigButtonVariant.Tinted,
                            size = HigButtonSize.Medium,
                            modifier = Modifier.semantics { contentDescription = HIG_IMPORT_RELOAD_DESCRIPTION },
                        )
                    }
                }
            }
            val row = (state.detail as? ImportCandidateDetailResult.Found)?.detail?.row
            when {
                state.detail is ImportCandidateDetailResult.Unavailable ->
                    Text(HIG_IMPORT_DETAIL_UNAVAILABLE, style = tokens.type.body, color = tokens.negativeInk)
                state.detail is ImportCandidateDetailResult.Absent ->
                    Text(HIG_IMPORT_DETAIL_ABSENT, style = tokens.type.body, color = tokens.negativeInk)
                row != null -> {
                    val rowClass = classifyImportCandidate(row)
                    HigCard {
                        Text(
                            text = importCandidateClassLabel(rowClass),
                            style = tokens.type.headline,
                            color = if (rowClass.selectable) tokens.tintInk else tokens.negativeInk,
                        )
                        Text(higMaskedAmount(importCandidateAmountText(row), masked), style = tokens.type.body, color = tokens.label)
                        Text(importCandidateMetaText(row, profile), style = tokens.type.footnote, color = tokens.label2)
                        importSessionReviewMarkerText(row.sessionReviewMarker)?.let { markerText ->
                            Text(markerText, style = tokens.type.footnote, color = tokens.label2)
                        }
                        if (rowClass == ImportCandidateClass.INCOMPLETE_SOURCE_FACTS) {
                            Text(
                                importIncompleteSourceFactsExplanation(row),
                                style = tokens.type.body,
                                color = tokens.negativeInk,
                            )
                        }
                    }
                    // P8-04 i3b (D-19)/(D-7): the read-only match basis and the note slot are fed ONLY
                    // from the session-memory maps; each renders independently.
                    val overviewView = state.overview.importReview
                    if (overviewView != null && importDetailShowsMatchBasis(overviewView.sessionMatchBases, row.candidateId)) {
                        HigSectionCard(title = HIG_IMPORT_MATCH_BASIS) {
                            importMatchBasisLines(overviewView.sessionMatchBases.getValue(row.candidateId)).forEach { line ->
                                Text(line, style = tokens.type.footnote, color = tokens.label2)
                            }
                        }
                    }
                    if (overviewView != null && importDetailShowsNote(overviewView.sessionNotes, row.candidateId)) {
                        importDetailNoteLine(overviewView.sessionNotes, row.candidateId)?.let { note ->
                            Spacer(Modifier.height(tokens.spacing.s4))
                            Text(note, style = tokens.type.footnote, color = tokens.label2)
                        }
                    }
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigImportSelectionRow(rowClass, row, state, onToggleSelection)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    val face = importDecisionFormFace(row)
                    // A stored route is the authoritative decision: the candidate-kind form must not
                    // stay editable beside it (confirm reads the route, not the draft).
                    if (face != null && importRouteDetailShowsDraftForm(row)) {
                        // A-PERF (S2-2): the loading window's presentation decision is the same pure
                        // placeholder, never an empty-but-authoritative-looking catalog.
                        val placeholder = importDecisionCatalogPlaceholder(catalogLoading)
                        if (placeholder != null) {
                            HigCard {
                                Text(placeholder, style = tokens.type.body, color = tokens.label2)
                            }
                        } else {
                            HigImportDecisionForm(
                                form = state.form,
                                face = face,
                                catalogAccounts = catalogAccounts,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                candidateKind = row.candidateKind,
                                directionToken = row.directionToken,
                                onUpdate = onUpdateDecisionField,
                            )
                        }
                        val currency =
                            row.currencyCode?.let { code ->
                                CurrencyUnit(code, row.currencyPrecision ?: 0)
                            } ?: defaultCurrency
                        val errors = validation.errors(state.form, face, currency)
                        Text(
                            text = if (errors.hasErrors) higImportDecisionSummaryText(errors.missingConfirmedAt) else HIG_IMPORT_DECISION_DONE,
                            style = tokens.type.footnote,
                            color = if (errors.hasErrors) tokens.negativeInk else tokens.label2,
                        )
                    }
                    // D-372 batch 5: the explicit, click-only remember-mapping action, offered ONLY
                    // when a real active asset account or a direction-matched category is selected.
                    if (row.route == null) {
                        val shape = importDecisionDraftShapeForRow(row)
                        val editable = shape?.let { importDecisionDraftEditableFields(it) }.orEmpty()
                        val fundingTarget =
                            if (ImportDecisionDraftField.FUNDING_ACCOUNT in editable) {
                                catalogAccounts.firstOrNull {
                                    it.kind == AccountKind.ASSET &&
                                        it.active &&
                                        it.accountId == state.form.fundingAccountId
                                }
                            } else {
                                null
                            }
                        val categoryTarget =
                            if (ImportDecisionDraftField.CATEGORY in editable) {
                                importDecisionCategoryOptions(row.candidateKind, row.directionToken, incomeCategories, expenseCategories)
                                    .firstOrNull { it.categoryId == state.form.categoryId }
                            } else {
                                null
                            }
                        if (fundingTarget != null || categoryTarget != null) {
                            HigSectionCard(title = HIG_IMPORT_REMEMBER_TITLE) {
                                Text(HIG_IMPORT_REMEMBER_BODY, style = tokens.type.footnote, color = tokens.label2)
                                HigButton(
                                    text = HIG_IMPORT_REMEMBER_TITLE,
                                    onClick = { onRememberImportMapping(fundingTarget?.accountId, categoryTarget?.categoryId) },
                                    variant = HigButtonVariant.Tinted,
                                    size = HigButtonSize.Medium,
                                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REMEMBER_DESCRIPTION },
                                )
                            }
                        }
                    }
                    // D-372 batch 2c/3 C1: the stored route is read-only; the fresh refund relation is
                    // computed from the SAME detail payload.
                    val detailRow = (state.detail as? ImportCandidateDetailResult.Found)?.detail
                    val refundOffer = importRefundRouteOffer(row, detailRow?.refundRouting)
                    row.route?.let { storedRoute ->
                        val inherited =
                            storedRoute.inheritedCategoryId?.let { inheritedId ->
                                importRefundInheritedCategoryLabel(inheritedId, expenseCategories)
                            } ?: HIG_IMPORT_UNRESOLVED
                        HigSectionCard(title = HIG_IMPORT_STORED_ROUTE_PREFIX + storedRoute.sequence) {
                            val legs =
                                higImportStoredRouteLegs(
                                    kind = storedRoute.kind,
                                    fromAccountId = storedRoute.fromAccountId,
                                    toAccountId = storedRoute.toAccountId,
                                    originalTransactionId = storedRoute.originalTransactionId,
                                    inheritedCategoryLabel = inherited,
                                    categoryId = storedRoute.categoryId,
                                    fundingAccountId = storedRoute.fundingAccountId,
                                )
                            Text(
                                text = higImportRouteKindText(storedRoute.kind) + "；" + legs,
                                style = tokens.type.footnote,
                                color = tokens.label2,
                            )
                            importRouteReviewFlagText(storedRoute.reviewFlags)?.let { flagText ->
                                Text(HIG_IMPORT_ROUTE_FLAG_PREFIX + flagText, style = tokens.type.footnote, color = tokens.label2)
                            }
                            Text(HIG_IMPORT_ROUTE_CONFIRM_NOTE, style = tokens.type.footnote, color = tokens.label2)
                        }
                    }
                    // D-372 batch 3 C1: a stored linked refund the fresh read no longer proves is NEVER
                    // silently downgraded; the detail explains it and offers the targeted re-review.
                    if (importRefundStoredRouteNeedsReview(row, refundOffer)) {
                        HigCard {
                            val mismatch =
                                importRefundOfferText(refundOffer)?.let { HIG_IMPORT_REFUND_MISMATCH_PREFIX + it }
                                    ?: HIG_IMPORT_REFUND_MISMATCH
                            Text(mismatch, style = tokens.type.footnote, color = tokens.negativeInk)
                            Text(HIG_IMPORT_REFUND_NO_DOWNGRADE, style = tokens.type.footnote, color = tokens.label2)
                            if (state.routeReloadPending) {
                                Text(HIG_IMPORT_RELOADING, style = tokens.type.footnote, color = tokens.label2)
                            } else {
                                HigButton(
                                    text = HIG_IMPORT_REFUND_RECHECK,
                                    onClick = onReloadImportRouteDetail,
                                    variant = HigButtonVariant.Tinted,
                                    size = HigButtonSize.Medium,
                                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REFUND_RECHECK_DESCRIPTION },
                                )
                            }
                        }
                    }
                    // D-372 batch 3 C1: an unrouted refund row whose verdict authorizes no route still
                    // shows WHY, while no confirmation action is offered.
                    if (row.route == null &&
                        (refundOffer is ImportRefundRouteOffer.Blocked || refundOffer is ImportRefundRouteOffer.RoutingUnread)
                    ) {
                        importRefundOfferText(refundOffer)?.let { text ->
                            HigCard {
                                Text(text, style = tokens.type.footnote, color = tokens.negativeInk)
                            }
                        }
                    }
                    // D-372 2c/3 C1: the explicit repair-route action, reusing the SAME catalog
                    // selectors and writing an append-only revision.
                    val repairKind = importRouteAuthorizedKind(row, detailRow?.refundRouting)
                    if (routeRepairWired && repairKind != null && importRouteAppendAllowed(state, row)) {
                        if (refundOffer is ImportRefundRouteOffer.Linked || refundOffer is ImportRefundRouteOffer.Fallback) {
                            HigImportRefundRouteSection(
                                offer = refundOffer,
                                form = state.form,
                                catalogAccounts = catalogAccounts,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                routeSubmitting = state.routeSubmitting,
                                isResave = row.route != null,
                                onUpdateDecisionField = onUpdateDecisionField,
                                onSubmitImportRoute = onSubmitImportRoute,
                            )
                        } else {
                            HigImportRepairRouteSection(
                                repairKind = repairKind,
                                row = row,
                                form = state.form,
                                catalogAccounts = catalogAccounts,
                                expenseCategories = expenseCategories,
                                incomeCategories = incomeCategories,
                                routeSubmitting = state.routeSubmitting,
                                onUpdateDecisionField = onUpdateDecisionField,
                                onSubmitImportRoute = onSubmitImportRoute,
                            )
                        }
                    }
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigImportDuplicateReviewSection(state = state, onSubmitDuplicateReview = onSubmitDuplicateReview)
                    // P7-04.D: the entry is afforded only for a non-empty selection (the reducer effect
                    // itself stays unconditional — the SelectTransaction precedent).
                    if (
                        state.overview.importReview
                            ?.selectedCandidateIds
                            ?.isNotEmpty() == true
                    ) {
                        Spacer(Modifier.height(tokens.spacing.s8))
                        HigButton(
                            text = HIG_IMPORT_BATCH_ENTRY,
                            onClick = onRequestBatchConfirm,
                            variant = HigButtonVariant.Filled,
                            size = HigButtonSize.Large,
                            modifier = Modifier.semantics { contentDescription = HIG_IMPORT_BATCH_ENTRY },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The P8 body's selection gate: the live box for a selectable class (with its own announced label),
 * or the typed not-selectable sentence for the other classes.
 */
@Composable
private fun HigImportSelectionRow(
    rowClass: ImportCandidateClass,
    row: ImportReviewRow,
    state: P503AppState.ImportCandidateDetail,
    onToggleSelection: (ImportCandidateId) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val selected =
        state.overview.importReview
            ?.selectedCandidateIds
            ?.contains(row.candidateId) == true
    Column(modifier = Modifier.fillMaxWidth()) {
        if (rowClass.selectable) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelection(row.candidateId) },
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_CANDIDATE_SELECT_DESCRIPTION },
                )
                Spacer(Modifier.width(tokens.spacing.s8))
                Text(HIG_IMPORT_SELECT_HINT, style = tokens.type.footnote, color = tokens.label2)
            }
        } else {
            Text(
                higImportNotSelectableText(rowClass == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW),
                style = tokens.type.footnote,
                color = tokens.label2,
            )
        }
    }
}

/** One §9.13 option row of the decision form: the P8 body's own `●`/`○` option text. */
private data class HigImportOption(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * One decision-form block: the P8 body's own section label over the §9.6 grouped list, one row per
 * option (the row text is exactly the P8 body's `● label`/`○ label` sentence). The section label
 * always renders, exactly like the P8 body, even when a catalog yields no option.
 */
@Composable
private fun HigImportOptionGroup(
    title: String,
    options: List<HigImportOption>,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(title, style = tokens.type.subhead, color = tokens.label2)
        if (options.isNotEmpty()) {
            HigGroupedList(flush = true) {
                options.forEachIndexed { index, option ->
                    HigRow(
                        title = higImportOptionText(option.label, option.selected),
                        showDivider = index < options.lastIndex,
                        onClick = option.onClick,
                    )
                }
            }
        }
    }
}

/**
 * The P8 body's decision form (`ImportDecisionFormSection`), block for block: the same
 * `ImportDecisionFormFace` flags, the same catalog filters, the same option order and the same
 * floating fields (the §9.12 shape).
 */
@Composable
private fun HigImportDecisionForm(
    form: ImportDecisionDraft,
    face: ImportDecisionFormFace,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
    candidateKind: String,
    directionToken: String?,
    onUpdate: (ImportDecisionFieldUpdate) -> Unit,
) {
    val tokens = LocalUiTokens.current
    Text(HIG_IMPORT_FORM_TITLE, style = tokens.type.headline, color = tokens.label)
    Spacer(Modifier.height(tokens.spacing.s4))
    val assetAccounts = catalogAccounts.filter { it.kind == AccountKind.ASSET && it.active }
    val creditAccounts = catalogAccounts.filter { it.kind == AccountKind.LIABILITY && it.active }
    if (face.requiresCategory) {
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_CATEGORY,
            options =
                importDecisionCategoryOptions(candidateKind, directionToken, incomeCategories, expenseCategories).map { option ->
                    HigImportOption(option.label, option.categoryId == form.categoryId) {
                        onUpdate(ImportDecisionFieldUpdate.Category(option.categoryId))
                    }
                },
        )
    }
    if (face.requiresFundingAccount) {
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_FUNDING,
            options =
                assetAccounts.map { option ->
                    HigImportOption(option.name, option.accountId == form.fundingAccountId) {
                        onUpdate(ImportDecisionFieldUpdate.FundingAccount(option.accountId))
                    }
                },
        )
    }
    if (face.requiresFromAccount) {
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_FROM,
            options =
                assetAccounts.map { option ->
                    HigImportOption(option.name, option.accountId == form.fromAccountId) {
                        onUpdate(ImportDecisionFieldUpdate.FromAccount(option.accountId))
                    }
                },
        )
    }
    if (face.requiresToAccount) {
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_TO,
            options =
                assetAccounts.map { option ->
                    HigImportOption(option.name, option.accountId == form.toAccountId) {
                        onUpdate(ImportDecisionFieldUpdate.ToAccount(option.accountId))
                    }
                },
        )
    }
    if (face.requiresAssetAccount) {
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_ASSET,
            options =
                assetAccounts.map { option ->
                    HigImportOption(option.name, option.accountId == form.assetAccountId) {
                        onUpdate(ImportDecisionFieldUpdate.AssetAccount(option.accountId))
                    }
                },
        )
    }
    if (face.requiresCreditAccount) {
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_CREDIT,
            options =
                creditAccounts.map { option ->
                    HigImportOption(option.name, option.accountId == form.creditLiabilityAccountId) {
                        onUpdate(ImportDecisionFieldUpdate.CreditAccount(option.accountId))
                    }
                },
        )
    }
    if (face.requiresOriginalTransaction) {
        HigFloatingField(
            label = HIG_IMPORT_FIELD_ORIGINAL,
            text = form.originalTransactionId?.value ?: "",
            onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.OriginalTransaction(TransactionId(text))) },
            // r1 N-3: the §9.12 full-page field is 52dp high; the sheet's 48dp is not this surface.
            inSheet = false,
        )
    }
    if (face.legAmountsEditable) {
        // 两腿金额可空：留空 = 决策数据未补全（候选保持待确认，E13 门在提交时拒绝）。
        HigFloatingField(
            label = HIG_IMPORT_FIELD_ASSET_LEG,
            text = form.assetLegAmountText,
            onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.AssetLegAmountText(text)) },
            numeric = true,
            inSheet = false,
        )
        HigFloatingField(
            label = HIG_IMPORT_FIELD_CREDIT_LEG,
            text = form.creditLegAmountText,
            onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.CreditLegAmountText(text)) },
            numeric = true,
            inSheet = false,
        )
    }
    if (face.requiresConfirmedAt) {
        // E13 门：mixed 候选的确认时间必填（用户确认动作时间语义；D 批提交时取值）。
        HigFloatingField(
            label = HIG_IMPORT_FIELD_CONFIRMED_AT,
            text = form.confirmedAtText,
            onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.ConfirmedAtText(text)) },
            isError = form.confirmedAtText.isBlank(),
            supportingText = if (form.confirmedAtText.isBlank()) HIG_IMPORT_CONFIRMED_AT_SUPPORT else null,
            inSheet = false,
        )
    }
}

/**
 * The candidate detail's refund-route section (`ImportRefundRouteSection`), same offer, same read-only
 * inherited category, same account picker and the same four-way button copy and enabled gate.
 */
@Composable
private fun HigImportRefundRouteSection(
    offer: ImportRefundRouteOffer,
    form: ImportDecisionDraft,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
    routeSubmitting: Boolean,
    isResave: Boolean,
    onUpdateDecisionField: (ImportDecisionFieldUpdate) -> Unit,
    onSubmitImportRoute: (ImportRouteKind) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val title = if (offer is ImportRefundRouteOffer.Linked) HIG_IMPORT_REFUND_LINKED_TITLE else HIG_IMPORT_REFUND_FALLBACK_TITLE
    HigSectionCard(title = title) {
        if (isResave) {
            // D-372: an explicit re-decision over a stored revision; the stored revision is append-only
            // history and is never rewritten.
            Text(HIG_IMPORT_REFUND_RESAVE_NOTE, style = tokens.type.footnote, color = tokens.label2)
        }
        importRefundOfferText(offer)?.let { text ->
            Text(text, style = tokens.type.footnote, color = tokens.label2)
        }
        if (offer is ImportRefundRouteOffer.Linked) {
            // The original and the inherited category are FACTS of the link: display-only.
            Text(HIG_IMPORT_REFUND_ORIGINAL_PREFIX + offer.originalTransactionId, style = tokens.type.footnote, color = tokens.label2)
            Text(
                HIG_IMPORT_REFUND_INHERITED_PREFIX + importRefundInheritedCategoryLabel(offer.inheritedCategoryId, expenseCategories) + HIG_IMPORT_REFUND_INHERITED_SUFFIX,
                style = tokens.type.footnote,
                color = tokens.label2,
            )
        } else {
            HigImportOptionGroup(
                title = HIG_IMPORT_REFUND_CATEGORY,
                options =
                    importDecisionCategoryOptions("ordinary_flow", "in", incomeCategories, expenseCategories).map { option ->
                        HigImportOption(option.label, option.categoryId == form.categoryId) {
                            onUpdateDecisionField(ImportDecisionFieldUpdate.Category(option.categoryId))
                        }
                    },
            )
        }
        HigImportOptionGroup(
            title = HIG_IMPORT_REFUND_ACCOUNT,
            options =
                catalogAccounts
                    .filter { it.kind == AccountKind.ASSET && it.active }
                    .map { option ->
                        HigImportOption(option.name, option.accountId == form.fundingAccountId) {
                            onUpdateDecisionField(ImportDecisionFieldUpdate.FundingAccount(option.accountId))
                        }
                    },
        )
        if (routeSubmitting) {
            Text(HIG_IMPORT_ROUTE_SAVING, style = tokens.type.body, color = tokens.label2)
        } else {
            val enabled =
                if (offer is ImportRefundRouteOffer.Linked) {
                    form.fundingAccountId != null
                } else {
                    form.categoryId != null && form.fundingAccountId != null
                }
            val kind = importRefundOfferKind(offer)
            if (kind != null) {
                HigButton(
                    text = higImportRefundSaveText(isResave, offer is ImportRefundRouteOffer.Linked),
                    onClick = { onSubmitImportRoute(kind) },
                    variant = HigButtonVariant.Filled,
                    size = HigButtonSize.Large,
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REFUND_SAVE_DESCRIPTION },
                )
            }
        }
    }
}

/** The P8 body's four-way refund save copy ([ImportRefundRouteSection]'s own `when`). */
internal fun higImportRefundSaveText(
    isResave: Boolean,
    linked: Boolean,
): String =
    when {
        isResave && linked -> HIG_IMPORT_REFUND_RESAVE_LINKED
        isResave -> HIG_IMPORT_REFUND_RESAVE_FALLBACK
        linked -> HIG_IMPORT_REFUND_SAVE_LINKED
        else -> HIG_IMPORT_REFUND_SAVE_FALLBACK
    }

/**
 * The generic repair-route block of the candidate detail: the P8 body's kind-dependent statement, the
 * transfer note, the category and funding-account pickers and the same gate on 保存修正路线.
 */
@Composable
private fun HigImportRepairRouteSection(
    repairKind: ImportRouteKind,
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
    routeSubmitting: Boolean,
    onUpdateDecisionField: (ImportDecisionFieldUpdate) -> Unit,
    onSubmitImportRoute: (ImportRouteKind) -> Unit,
) {
    val tokens = LocalUiTokens.current
    HigSectionCard(title = HIG_IMPORT_REPAIR_TITLE) {
        val kindLabel =
            when (repairKind) {
                ImportRouteKind.ORDINARY_INCOME -> HIG_IMPORT_ROUTE_KIND_INCOME
                ImportRouteKind.REFUND_FALLBACK_INCOME -> HIG_IMPORT_ROUTE_KIND_FALLBACK
                else -> HIG_IMPORT_ROUTE_KIND_EXPENSE
            }
        Text(
            if (repairKind == ImportRouteKind.REFUND_FALLBACK_INCOME) {
                HIG_IMPORT_REPAIR_FALLBACK
            } else {
                HIG_IMPORT_REPAIR_PREFIX + kindLabel + HIG_IMPORT_REPAIR_SUFFIX
            },
            style = tokens.type.footnote,
            color = tokens.label2,
        )
        if (row.candidateKind == "transfer_flow_missing_leg") {
            Text(HIG_IMPORT_REPAIR_TRANSFER_NOTE, style = tokens.type.footnote, color = tokens.label2)
        }
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_CATEGORY,
            options =
                importDecisionCategoryOptions("ordinary_flow", row.directionToken, incomeCategories, expenseCategories).map { option ->
                    HigImportOption(option.label, option.categoryId == form.categoryId) {
                        onUpdateDecisionField(ImportDecisionFieldUpdate.Category(option.categoryId))
                    }
                },
        )
        HigImportOptionGroup(
            title = HIG_IMPORT_FORM_FUNDING,
            options =
                catalogAccounts
                    .filter { it.kind == AccountKind.ASSET && it.active }
                    .map { option ->
                        HigImportOption(option.name, option.accountId == form.fundingAccountId) {
                            onUpdateDecisionField(ImportDecisionFieldUpdate.FundingAccount(option.accountId))
                        }
                    },
        )
        if (routeSubmitting) {
            Text(HIG_IMPORT_ROUTE_SAVING, style = tokens.type.body, color = tokens.label2)
        } else {
            HigButton(
                text = HIG_IMPORT_ROUTE_SAVE,
                onClick = { onSubmitImportRoute(repairKind) },
                variant = HigButtonVariant.Filled,
                size = HigButtonSize.Large,
                enabled = form.categoryId != null && form.fundingAccountId != null,
                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_ROUTE_SAVE_DESCRIPTION },
            )
        }
    }
}

/**
 * The candidate detail's duplicate-review section (`ImportDuplicateReviewSection`): the same four
 * read faces, the per-row comparison disclosure with its own description, the possible-existing
 * source sentence, the recorded disposition line and the same three-value action set (a FlowRow, so
 * a narrow screen wraps instead of squeezing). r1 P2-3: the eager review rows share ONE §9.6
 * `grouped2` card with `separator` hairlines instead of one card per row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HigImportDuplicateReviewSection(
    state: P503AppState.ImportCandidateDetail,
    onSubmitDuplicateReview: (ImportDuplicateReviewUiDecision) -> Unit,
) {
    val tokens = LocalUiTokens.current
    // A-VIS (J1/J2/J4, R1): the detail face starts every comparison COLLAPSED, from the same factory.
    var expandedReviewRows by remember(state.detail) { mutableStateOf(initialDetailExpandedRows()) }
    when (val duplicates = state.duplicates) {
        ImportDuplicateReviewsResult.NoDuplicates -> Text(HIG_IMPORT_DUP_NONE, style = tokens.type.body, color = tokens.label)
        ImportDuplicateReviewsResult.Absent -> Text(HIG_IMPORT_DUP_ABSENT, style = tokens.type.body, color = tokens.negativeInk)
        ImportDuplicateReviewsResult.Unavailable ->
            Text(HIG_IMPORT_DUP_UNAVAILABLE, style = tokens.type.body, color = tokens.negativeInk)
        is ImportDuplicateReviewsResult.Reviews -> {
            Text(HIG_IMPORT_DUP_TITLE, style = tokens.type.headline, color = tokens.label)
            Spacer(Modifier.height(tokens.spacing.s4))
            HigGroupedList(flush = true) {
                duplicates.reviews.forEachIndexed { reviewIndex, reviewRow ->
                    val rowExpanded = reviewRow.duplicateCandidateId in expandedReviewRows
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
                    ) {
                        Text(HIG_IMPORT_DUP_TYPE_PREFIX + reviewRow.kind, style = tokens.type.footnote, color = tokens.label2)
                        Text(HIG_IMPORT_DUP_STATUS_PREFIX + reviewRow.latestStatus.name, style = tokens.type.footnote, color = tokens.label2)
                        Text(
                            importComparisonSnapshotText(reviewRow.comparisonSnapshot, rowExpanded),
                            style = tokens.type.footnote,
                            color = tokens.label2,
                        )
                        // J4: the disclosure control carries an explicit description so the full
                        // comparison stays reachable while collapsed.
                        HigButton(
                            text = importDuplicateReviewComparisonToggleText(rowExpanded),
                            onClick = {
                                expandedReviewRows =
                                    if (rowExpanded) {
                                        expandedReviewRows - reviewRow.duplicateCandidateId
                                    } else {
                                        expandedReviewRows + reviewRow.duplicateCandidateId
                                    }
                            },
                            variant = HigButtonVariant.Plain,
                            size = HigButtonSize.Medium,
                            modifier =
                                Modifier.semantics {
                                    contentDescription =
                                        importDuplicateReviewComparisonToggleDescription(
                                            expanded = rowExpanded,
                                            itemOrdinal = reviewIndex + 1,
                                        )
                                },
                        )
                        // P704C-SPEC-04: the possibly-existing source projection keeps its exact sentence.
                        Text(
                            importPossibleExistingSourceText(reviewRow.possibleExistingSource),
                            style = tokens.type.footnote,
                            color = tokens.label2,
                        )
                        reviewRow.reviewDecision?.let { decision ->
                            Text(
                                HIG_IMPORT_DUP_REVIEWED_PREFIX +
                                    decision +
                                    HIG_IMPORT_DUP_REVIEWED_MIDDLE +
                                    reviewRow.reviewReasonToken.orEmpty() +
                                    HIG_IMPORT_DUP_REVIEWED_SUFFIX,
                                style = tokens.type.footnote,
                                color = tokens.label2,
                            )
                        }
                    }
                    if (reviewIndex < duplicates.reviews.lastIndex) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = tokens.separator,
                            modifier = Modifier.padding(start = tokens.spacing.s16),
                        )
                    }
                }
            }
            val target = importDuplicateReviewTarget(state.duplicates)
            if (target != null) {
                if (state.reviewPending) {
                    Text(HIG_IMPORT_DUP_PENDING, style = tokens.type.body, color = tokens.label2)
                } else {
                    Text(HIG_IMPORT_DUP_ACTIONS, style = tokens.type.headline, color = tokens.label)
                    // A-VIS (J5): a wrap layout keeps each key at its intrinsic size.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s8),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.s4),
                    ) {
                        HigButton(
                            text = HIG_IMPORT_DUP_CONFIRM,
                            onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DUPLICATE) },
                            variant = HigButtonVariant.Filled,
                            size = HigButtonSize.Medium,
                        )
                        HigButton(
                            text = HIG_IMPORT_DUP_DISTINCT,
                            onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DISTINCT) },
                            variant = HigButtonVariant.Tinted,
                            size = HigButtonSize.Medium,
                        )
                        HigButton(
                            text = HIG_IMPORT_DUP_DISMISS,
                            onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.DISMISSED_LOOKALIKE) },
                            variant = HigButtonVariant.Tinted,
                            size = HigButtonSize.Medium,
                        )
                    }
                }
            }
        }
    }
}

/** One §9.6 solid card with 16/12 inner padding (no title of its own). */
@Composable
private fun HigCard(content: @Composable ColumnScope.() -> Unit) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(tokens.radii.listCard)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = tokens.spacing.s4)
                .clip(shape)
                .background(tokens.grouped2)
                .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
        content = content,
    )
}

/** One §9.6 solid card led by its own `headline label` title (an empty title renders no line). */
@Composable
private fun HigSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUiTokens.current
    HigCard {
        if (title.isNotEmpty()) {
            Text(title, style = tokens.type.headline, color = tokens.label)
        }
        content()
    }
}
