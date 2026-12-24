package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftField
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.importDecisionDraftEditableFields
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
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
import com.unifiedledger.ui.components.hig.HigFloatingField
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.importBatchCanPreAppendSelect
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateClassLabel
import com.unifiedledger.ui.importCandidateClassUsesErrorTone
import com.unifiedledger.ui.importCandidateMetaText
import com.unifiedledger.ui.importComparisonSnapshotText
import com.unifiedledger.ui.importDecisionCatalogPlaceholder
import com.unifiedledger.ui.importDecisionCategoryOptions
import com.unifiedledger.ui.importDecisionDraftShapeForRow
import com.unifiedledger.ui.importDecisionFormFace
import com.unifiedledger.ui.importDetailNoteLine
import com.unifiedledger.ui.importDetailShowsMatchBasis
import com.unifiedledger.ui.importDetailShowsNote
import com.unifiedledger.ui.importDraftCurrencyForValidation
import com.unifiedledger.ui.importDraftMixedTargetPrecisionForAccounts
import com.unifiedledger.ui.importDuplicateReviewComparisonToggleDescription
import com.unifiedledger.ui.importDuplicateReviewComparisonToggleText
import com.unifiedledger.ui.importDuplicateReviewTarget
import com.unifiedledger.ui.importIncompleteSourceFactsExplanation
import com.unifiedledger.ui.importMatchBasisLines
import com.unifiedledger.ui.importPossibleExistingSourceText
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
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.selectable
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
internal const val HIG_IMPORT_REFUND_ORIGINAL_LINKED: String = "已关联原支出"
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

/** D-376 batch 3B: the collapsible technical block (raw ids, rule tokens, diagnostic tokens). */
internal const val HIG_IMPORT_TECHNICAL_TITLE: String = "技术详情"
internal const val HIG_IMPORT_TECHNICAL_EXPAND: String = "查看技术详情"
internal const val HIG_IMPORT_TECHNICAL_COLLAPSE: String = "收起技术详情"

/**
 * The P8 body's mapping-notice sentence (one per enum value), verbatim; the ink split (the remembered
 * confirmation is positive, the two failures negative) is the body's own rule.
 */
internal fun higImportMappingNoticeText(notice: ImportMappingNotice): String =
    when (notice) {
        ImportMappingNotice.REMEMBERED -> "已记住本次明确选择的账户／分类，仅用于未来同类单据的空白预填。"
        ImportMappingNotice.READ_FAILED -> "无法读取已保存的草稿或已记住的账户／分类映射；本次未自动填充，其他字段不受影响。"
        ImportMappingNotice.WRITE_FAILED -> "未能保存映射；已记住的旧映射保持不变。"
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

/**
 * D-376 batch 3B: the stored route's READABLE legs. The raw account/category/transaction ids the
 * P8 template prints stay in the collapsible 技术详情 block; the main card resolves the catalog
 * names so a consumer never reads a UUID as a business value.
 */
internal fun higImportStoredRouteLegsReadable(
    kind: ImportRouteKind,
    fromAccountName: String?,
    toAccountName: String?,
    inheritedCategoryLabel: String,
    categoryName: String?,
    fundingAccountName: String?,
): String =
    when (kind) {
        ImportRouteKind.ACCOUNT_TRANSFER ->
            "转出账户 ${fromAccountName ?: HIG_IMPORT_UNRESOLVED}；转入账户 ${toAccountName ?: HIG_IMPORT_UNRESOLVED}"
        ImportRouteKind.REFUND_RECEIPT ->
            "已关联原支出；继承分类 $inheritedCategoryLabel（随原支出，不记普通收入）；" +
                "到账账户 ${fundingAccountName ?: HIG_IMPORT_UNRESOLVED}"
        else -> "分类 ${categoryName ?: HIG_IMPORT_UNRESOLVED}；资金账户 ${fundingAccountName ?: HIG_IMPORT_UNRESOLVED}"
    }

/** One stored-route account id resolved to its catalog display name, or null when absent. */
internal fun higImportAccountName(
    accountId: String?,
    catalogAccounts: List<ManageableAccountView>,
): String? = accountId?.let { id -> catalogAccounts.firstOrNull { account -> account.accountId.value == id }?.name }

/** One stored-route category id resolved to its catalog display label, or null when absent. */
internal fun higImportCategoryName(
    categoryId: String?,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
): String? {
    if (categoryId == null) return null
    return expenseCategories.firstOrNull { option -> option.categoryId.value == categoryId }?.label ?: incomeCategories.firstOrNull { option -> option.categoryId.value == categoryId }?.label
}

/** D-376 batch 3B: the duplicate candidate's readable kind word. */
internal fun higImportDuplicateKindLabel(kind: String): String =
    when (kind) {
        "EXACT_BUSINESS_TUPLE" -> "同笔交易重复"
        "CLOSED_OR_FAILED_NO_FUNDS" -> "已关闭或失败的记录"
        else -> kind
    }

/** D-376 batch 3B: the duplicate review's readable status word. */
internal fun higImportDuplicateStatusLabel(status: ImportDuplicateStatus): String =
    when (status) {
        ImportDuplicateStatus.DEFERRED -> "待审核"
        ImportDuplicateStatus.CONFIRMED_DUPLICATE -> "已确认重复"
        ImportDuplicateStatus.CONFIRMED_DISTINCT -> "不是重复"
        ImportDuplicateStatus.DISMISSED_LOOKALIKE -> "已略过相似"
        ImportDuplicateStatus.REJECTED -> "已拒绝"
    }

/**
 * D-376 batch 3B: every technical identity the detail holds — the candidate/session ids, the rule
 * and format tokens, the stored route's raw ids and the duplicate candidates with their raw review
 * reason. This is the ONE place those values render, inside the collapsed disclosure.
 */
internal fun higImportCandidateTechnicalLines(
    row: ImportReviewRow,
    duplicates: ImportDuplicateReviewsResult,
    refundRouting: ImportRefundRouting? = null,
): List<String> =
    buildList {
        add("候选 ${row.candidateId.value}")
        add("来源会话 ${row.sourceInputRef}")
        row.candidateRule?.let { rule -> add("规则 $rule") }
        row.sessionFormatId?.let { format -> add("格式 $format") }
        row.route?.let { route ->
            add("路线 #${route.sequence} ${route.kind.name}")
            route.categoryId?.let { id -> add("路线分类 $id") }
            route.fundingAccountId?.let { id -> add("资金账户 $id") }
            route.fromAccountId?.let { id -> add("转出账户 $id") }
            route.toAccountId?.let { id -> add("转入账户 $id") }
            route.originalTransactionId?.let { id -> add("原交易 $id") }
        }
        if (refundRouting is ImportRefundRouting.Linked) {
            add("退款原交易 ${refundRouting.originalTransactionId}")
            add("退款继承分类 ${refundRouting.categoryId}")
        }
        if (duplicates is ImportDuplicateReviewsResult.Reviews) {
            duplicates.reviews.forEach { review ->
                val reason = review.reviewReasonToken?.let { token -> "，理由 $token" }.orEmpty()
                add("重复候选 ${review.duplicateCandidateId.value}（${review.kind} / ${review.latestStatus.name}$reason）")
            }
        }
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
 * 2026-12-12 外观迁移（D-375）：推入页改成组件库的版式——内容里的「‹ 返回」+ 大标题，正文是组头 +
 * 卡片 + 行，取色与字号一律 `MiuixTheme`；主动作（记住映射、保存修正路线、进批量确认）是组件库按钮，
 * 重读/重开/展开这类次要动作是文字键。
 *
 * 2026-12-12 页脚（D-375）：勾选门、决策状态句与「进入批量确认」是页面底部常驻的页脚，浮在滚动容器
 * 之上——这一页的正文（事实卡、匹配依据、决策表单、重复比较）可以很长，而勾选与入批量本来就是一个
 * 动作，两者一起留在视野里才读得通；状态句说明决策补齐了没有，是同一动作的前置读数。正文自己留出页脚
 * 等高的底部内边距，滚到底时最后一行不会压在页脚底下。
 *
 * Every sentence, count, conditional, disabled condition and callback is the P8 body's own projection
 * (D-S4-4-2/D-S4-4-3): the notice, the mapping notice and the draft-conflict/route-write blocks keep
 * their words and inks; the candidate facts, the match basis, the note, the selection gate, the
 * decision form, the remember-mapping action, the stored route, the refund route, the duplicate review
 * and the batch-confirm entry all keep their existing semantics — only the selection gate and the
 * batch-confirm entry move out of the scrolling body into the pinned footer, together.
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
    val profile = LocalUiPresentationProfile.current
    // D-S4-4-6/r1 P1-2: the SAME display mask the entry rows and the batch titles read — the detail's
    // own amount line is masked here too, so opening a candidate can never bypass the mask.
    val masked = LocalAmountMask.current
    // 这一页的候选行与它的类别在进入 `when` 之前就定下来：页面底部常驻的页脚（勾选门 + 批量入口）
    // 与正文读的是同一行、同一类别，两处不会分叉。
    val row = (state.detail as? ImportCandidateDetailResult.Found)?.detail?.row
    val rowClass = row?.let(::classifyImportCandidate)
    val selectedCandidateIds =
        state.overview.importReview
            ?.selectedCandidateIds
            .orEmpty()
    val selectionNonEmpty = selectedCandidateIds.isNotEmpty()
    // 决策状态句（决策已补全／决策未补全……）是勾选与入批量的前置条件，所以它和勾选项、入口一起
    // 常驻页脚：这一页的正文再长，读点也不会被挤出折叠线（设备的可见树只读可见节点）。
    val decisionFace = row?.let(::importDecisionFormFace)
    val decisionSummaryShow = row != null && decisionFace != null && importRouteDetailShowsDraftForm(row)
    val decisionSummary =
        if (row != null && decisionFace != null && decisionSummaryShow) {
            val mixedTargetPrecision =
                if (row.candidateKind == "mixed_payment") {
                    importDraftMixedTargetPrecisionForAccounts(
                        catalogAccounts,
                        state.form.assetAccountId,
                        state.form.creditLiabilityAccountId,
                    )
                } else {
                    null
                }
            val currency = importDraftCurrencyForValidation(row, state.form, catalogAccounts, defaultCurrency)
            val errors = validation.errors(state.form, decisionFace, currency)
            val mixedLegError =
                validation.mixedLegPrecisionError(row, state.form, currency, mixedTargetPrecision)
            Pair(
                if (mixedLegError != null) {
                    mixedLegError
                } else if (errors.hasErrors) {
                    higImportDecisionSummaryText(errors.missingConfirmedAt)
                } else {
                    HIG_IMPORT_DECISION_DONE
                },
                mixedLegError != null || errors.hasErrors,
            )
        } else {
            null
        }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375：正文照旧整页滚动，页脚浮在它上面（Box 的底边），正文底部留出页脚等高的内边距，
        // 所以既能滚到哪儿都看见勾选门与批量入口，也不会把最后一段内容压在页脚底下。
        val density = LocalDensity.current
        var footerHeight by remember { mutableStateOf(0) }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = with(density) { footerHeight.toDp() }),
            ) {
                // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势。
                MiuixBackLink(label = HIG_IMPORT_PAGE_BACK, onClick = onClose)
                HigLargeTitle(title = HIG_IMPORT_CANDIDATE_TITLE)
                state.notice?.let { notice ->
                    HigImportStandaloneLine(text = importReviewNoticeText(notice), color = MiuixTheme.colorScheme.error)
                }
                state.mappingNotice?.let { notice ->
                    HigImportStandaloneLine(
                        text = higImportMappingNoticeText(notice),
                        color = if (higImportMappingNoticePositive(notice)) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error,
                    )
                }
                state.importDraftSaveError?.let { error ->
                    HigImportStandaloneLine(text = error, color = MiuixTheme.colorScheme.error)
                }
                if (state.importDraftConflict) {
                    HigImportCardBlock {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                        ) {
                            Text(HIG_IMPORT_DRAFT_CONFLICT, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                            HigImportTextKey(
                                text = HIG_IMPORT_REOPEN,
                                onClick = onReopenImportCandidate,
                                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REOPEN_DESCRIPTION },
                            )
                        }
                    }
                }
                // D-372 batch 2c: a stored route whose append outcome is unproven blocks a second append and
                // offers the targeted re-read; the words and the gate are the P8 body's own.
                if (state.routeWriteState != ImportRouteWriteState.NONE || state.routeReloadPending) {
                    HigImportCardBlock {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                        ) {
                            Text(HIG_IMPORT_ROUTE_UNCONFIRMED, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                            if (state.routeReloadPending) {
                                Text(
                                    HIG_IMPORT_RELOADING,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            } else {
                                HigImportTextKey(
                                    text = HIG_IMPORT_RELOAD,
                                    onClick = onReloadImportRouteDetail,
                                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_RELOAD_DESCRIPTION },
                                )
                            }
                        }
                    }
                }
                when {
                    state.detail is ImportCandidateDetailResult.Unavailable ->
                        HigImportStandaloneLine(text = HIG_IMPORT_DETAIL_UNAVAILABLE, color = MiuixTheme.colorScheme.error)
                    state.detail is ImportCandidateDetailResult.Absent ->
                        HigImportStandaloneLine(text = HIG_IMPORT_DETAIL_ABSENT, color = MiuixTheme.colorScheme.error)
                    row != null && rowClass != null -> {
                        HigImportCardBlock {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                            ) {
                                Text(
                                    text = importCandidateClassLabel(rowClass),
                                    style = MiuixTheme.textStyles.title3,
                                    color =
                                        when {
                                            // D-376 batch 3A: a historical RESOLVED row is neutral,
                                            // never the red line of a genuine block.
                                            rowClass == ImportCandidateClass.RESOLVED -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            rowClass.selectable -> MiuixTheme.colorScheme.primary
                                            importCandidateClassUsesErrorTone(rowClass) -> MiuixTheme.colorScheme.error
                                            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = higMaskedAmount(importCandidateAmountText(row), masked),
                                    style = MiuixTheme.textStyles.headline1,
                                    color = MiuixTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = importCandidateMetaText(row, profile),
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                importSessionReviewMarkerText(row.sessionReviewMarker)?.let { markerText ->
                                    Text(
                                        text = markerText,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                if (rowClass == ImportCandidateClass.INCOMPLETE_SOURCE_FACTS) {
                                    Text(
                                        text = importIncompleteSourceFactsExplanation(row),
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                        // P8-04 i3b (D-19)/(D-7): the read-only match basis and the note slot are fed ONLY
                        // from the session-memory maps; each renders independently.
                        val overviewView = state.overview.importReview
                        if (overviewView != null && importDetailShowsMatchBasis(overviewView.sessionMatchBases, row.candidateId)) {
                            MiuixGroupHeader(HIG_IMPORT_MATCH_BASIS)
                            HigImportCardBlock {
                                importMatchBasisLines(overviewView.sessionMatchBases.getValue(row.candidateId)).forEach { line ->
                                    HigImportCardNote(text = line)
                                }
                            }
                        }
                        if (overviewView != null && importDetailShowsNote(overviewView.sessionNotes, row.candidateId)) {
                            importDetailNoteLine(overviewView.sessionNotes, row.candidateId)?.let { note ->
                                HigImportStandaloneLine(text = note)
                            }
                        }
                        // 勾选门与批量入口是页面底部的常驻页脚（[HigImportDetailFooter]），不随正文滚动；
                        // 不可勾选的类别没有动作可常驻，仍在原位给出 P8 版的那一句。
                        if (!rowClass.selectable) HigImportNotSelectableGate(rowClass)
                        // A stored route is the authoritative decision: the candidate-kind form must not
                        // stay editable beside it (confirm reads the route, not the draft).
                        if (decisionFace != null && importRouteDetailShowsDraftForm(row)) {
                            // A-PERF (S2-2): the loading window's presentation decision is the same pure
                            // placeholder, never an empty-but-authoritative-looking catalog.
                            val placeholder = importDecisionCatalogPlaceholder(catalogLoading)
                            if (placeholder != null) {
                                HigImportCardBlock { HigImportCardNote(text = placeholder) }
                            } else {
                                HigImportDecisionForm(
                                    form = state.form,
                                    face = decisionFace,
                                    catalogAccounts = catalogAccounts,
                                    expenseCategories = expenseCategories,
                                    incomeCategories = incomeCategories,
                                    candidateKind = row.candidateKind,
                                    directionToken = row.directionToken,
                                    onUpdate = onUpdateDecisionField,
                                )
                            }
                            // 这一页的决策状态句（决策已补全／决策未补全……）随页脚常驻，见页脚。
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
                                MiuixGroupHeader(HIG_IMPORT_REMEMBER_TITLE)
                                HigImportCardBlock {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                                    ) {
                                        Text(
                                            text = HIG_IMPORT_REMEMBER_BODY,
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        HigImportPrimaryButton(
                                            text = HIG_IMPORT_REMEMBER_TITLE,
                                            onClick = { onRememberImportMapping(fundingTarget?.accountId, categoryTarget?.categoryId) },
                                            modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REMEMBER_DESCRIPTION },
                                        )
                                    }
                                }
                            }
                        }
                        // D-372 batch 2c/3 C1: the stored route is read-only; the fresh refund relation is
                        // computed from the SAME detail payload.
                        val detailRow = (state.detail as? ImportCandidateDetailResult.Found)?.detail
                        val refundOffer = importRefundRouteOffer(row, detailRow?.refundRouting)
                        row.route?.let { storedRoute ->
                            val inherited =
                                higImportCategoryName(storedRoute.inheritedCategoryId, expenseCategories, incomeCategories)
                                    ?: HIG_IMPORT_UNRESOLVED
                            MiuixGroupHeader(HIG_IMPORT_STORED_ROUTE_PREFIX + storedRoute.sequence)
                            HigImportCardBlock {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                                ) {
                                    val legs =
                                        higImportStoredRouteLegsReadable(
                                            kind = storedRoute.kind,
                                            fromAccountName = higImportAccountName(storedRoute.fromAccountId, catalogAccounts),
                                            toAccountName = higImportAccountName(storedRoute.toAccountId, catalogAccounts),
                                            inheritedCategoryLabel = inherited,
                                            categoryName = higImportCategoryName(storedRoute.categoryId, expenseCategories, incomeCategories),
                                            fundingAccountName = higImportAccountName(storedRoute.fundingAccountId, catalogAccounts),
                                        )
                                    Text(
                                        text = higImportRouteKindText(storedRoute.kind) + "；" + legs,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                    importRouteReviewFlagText(storedRoute.reviewFlags)?.let { flagText ->
                                        Text(
                                            text = HIG_IMPORT_ROUTE_FLAG_PREFIX + flagText,
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    Text(
                                        text = HIG_IMPORT_ROUTE_CONFIRM_NOTE,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                        // D-372 batch 3 C1: a stored linked refund the fresh read no longer proves is NEVER
                        // silently downgraded; the detail explains it and offers the targeted re-review.
                        if (importRefundStoredRouteNeedsReview(row, refundOffer)) {
                            HigImportCardBlock {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                                ) {
                                    val mismatch =
                                        importRefundOfferText(refundOffer)?.let { HIG_IMPORT_REFUND_MISMATCH_PREFIX + it }
                                            ?: HIG_IMPORT_REFUND_MISMATCH
                                    Text(mismatch, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error)
                                    Text(
                                        HIG_IMPORT_REFUND_NO_DOWNGRADE,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                    if (state.routeReloadPending) {
                                        Text(
                                            HIG_IMPORT_RELOADING,
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    } else {
                                        HigImportTextKey(
                                            text = HIG_IMPORT_REFUND_RECHECK,
                                            onClick = onReloadImportRouteDetail,
                                            modifier = Modifier.semantics { contentDescription = HIG_IMPORT_REFUND_RECHECK_DESCRIPTION },
                                        )
                                    }
                                }
                            }
                        }
                        // D-372 batch 3 C1: an unrouted refund row whose verdict authorizes no route still
                        // shows WHY, while no confirmation action is offered.
                        if (row.route == null &&
                            (refundOffer is ImportRefundRouteOffer.Blocked || refundOffer is ImportRefundRouteOffer.RoutingUnread)
                        ) {
                            importRefundOfferText(refundOffer)?.let { text ->
                                HigImportCardBlock { HigImportCardNote(text = text, color = MiuixTheme.colorScheme.error) }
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
                        HigImportDuplicateReviewSection(state = state, onSubmitDuplicateReview = onSubmitDuplicateReview)
                        // The raw ids / rule tokens live HERE, collapsed, never on the main card.
                        HigImportTechnicalDetails(
                            lines = higImportCandidateTechnicalLines(row, state.duplicates, detailRow?.refundRouting),
                        )
                    }
                }
            }
            // P7-04.D: the batch entry is afforded only for a non-empty selection (the reducer effect
            // itself stays unconditional — the SelectTransaction precedent); it rides the pinned footer
            // beside the selection gate, so a long detail can never push it out of the viewport.
            if (row != null && rowClass != null && (rowClass.selectable || selectionNonEmpty || decisionSummary != null)) {
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .onSizeChanged { footerHeight = it.height }
                            .background(MiuixTheme.colorScheme.surface),
                ) {
                    // 页脚是浮层：上沿一条发丝线把「正文滚进来的那一段」和「常驻的动作」分开，
                    // 读起来才像底栏而不是被裁掉的一张卡。
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(),
                        thickness = 0.5.dp,
                        color = MiuixTheme.colorScheme.dividerLine,
                    )
                    HigImportDetailFooter(
                        row = row,
                        rowClass = rowClass,
                        selected = row.candidateId in selectedCandidateIds,
                        selectionNonEmpty = selectionNonEmpty,
                        decisionSummary = decisionSummary,
                        onToggleSelection = onToggleSelection,
                        onRequestBatchConfirm = onRequestBatchConfirm,
                    )
                }
            }
        }
    }
}

/**
 * 详情页底部常驻的动作页脚：勾选门、决策状态句与「进入批量确认」浮在正文之上，滚到哪儿都看得见、
 * 点得到。
 *
 * 这三样本来就是一个动作链条：勾选门说明怎么进批量，状态句说明决策补齐了没有，入口是推进。把它
 * 们一起钉在底边，长正文（事实卡、匹配依据、决策表单、重复比较）就不会把读点和动作挤出可见区。
 *
 * 它不占滚动视口的高度（正文的视口仍是整页）；正文自己留一段页脚等高的底部内边距
 * （[HigImportCandidateScreen] 量出页脚高度），滚到底时最后一行也不会压在页脚底下。
 *
 * 语义与 P8 版一致，只有位置变了：勾选门只对可勾选的类别渲染（其余类别在原位给出不可勾选的整句），
 * 状态句只在有决策表单时出现，入口只在勾选非空时出现。
 */
@Composable
private fun HigImportDetailFooter(
    row: ImportReviewRow,
    rowClass: ImportCandidateClass,
    selected: Boolean,
    selectionNonEmpty: Boolean,
    decisionSummary: Pair<String, Boolean>?,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onRequestBatchConfirm: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (rowClass.selectable || importBatchCanPreAppendSelect(row)) {
            HigImportCardBlock {
                HigImportSelectionRow(row = row, selected = selected, onToggleSelection = onToggleSelection)
            }
        }
        decisionSummary?.let { (text, hasErrors) ->
            HigImportStandaloneLine(
                text = text,
                color = if (hasErrors) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (selectionNonEmpty) {
            HigImportPrimaryButton(
                text = HIG_IMPORT_BATCH_ENTRY,
                onClick = onRequestBatchConfirm,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
            )
        }
    }
}

/** 勾选门的一行：勾选框（自带「勾选候选」的朗读文案）与详情页专有的那句提示。 */
@Composable
private fun HigImportSelectionRow(
    row: ImportReviewRow,
    selected: Boolean,
    onToggleSelection: (ImportCandidateId) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            state = ToggleableState(selected),
            onClick = { onToggleSelection(row.candidateId) },
            modifier = Modifier.semantics { contentDescription = HIG_IMPORT_CANDIDATE_SELECT_DESCRIPTION },
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = HIG_IMPORT_SELECT_HINT,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 不可勾选的类别：P8 版的那一句仍在门上（它说的是这一页的候选，不是页脚的动作）。 */
@Composable
private fun HigImportNotSelectableGate(rowClass: ImportCandidateClass) {
    HigImportCardBlock {
        HigImportCardNote(
            text = higImportNotSelectableText(rowClass == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW),
        )
    }
}

/** One option row of the decision form: the P8 body's own `●`/`○` option text and its selection. */
private data class HigImportOption(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * One decision-form block: the P8 body's own section label as a group header over a card, one row per
 * option (the row text is exactly the P8 body's `● label`/`○ label` sentence, and the row's chosen
 * state is the library's radio button; the click stays the row's, as in the settings page).
 *
 * The section label always renders, exactly like the P8 body, even when a catalog yields no option.
 */
@Composable
private fun HigImportOptionGroup(
    title: String,
    options: List<HigImportOption>,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        MiuixGroupHeader(title)
        if (options.isNotEmpty()) {
            HigImportCardBlock {
                options.forEachIndexed { index, option ->
                    if (index > 0) MiuixRowDivider()
                    BasicComponent(
                        title = higImportOptionText(option.label, option.selected),
                        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                        insideMargin = PaddingValues(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = 4.dp),
                        onClick = option.onClick,
                        endActions = {
                            RadioButton(selected = option.selected, onClick = null)
                        },
                    )
                }
            }
        }
    }
}

/**
 * The P8 body's decision form (`ImportDecisionFormSection`), block for block: the same
 * `ImportDecisionFormFace` flags, the same catalog filters, the same option order and the same
 * floating fields (the §9.12 shape, kept for the label/value association and the error line).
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
    Column(modifier = Modifier.fillMaxWidth()) {
        MiuixGroupHeader(HIG_IMPORT_FORM_TITLE)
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
            HigImportFieldSlot {
                HigFloatingField(
                    label = HIG_IMPORT_FIELD_ORIGINAL,
                    text = form.originalTransactionId?.value ?: "",
                    onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.OriginalTransaction(TransactionId(text))) },
                    // r1 N-3: the §9.12 full-page field is 52dp high; the sheet's 48dp is not this surface.
                    inSheet = false,
                )
            }
        }
        if (face.legAmountsEditable) {
            // 两腿金额可空：留空 = 决策数据未补全（候选保持待确认，E13 门在提交时拒绝）。
            HigImportFieldSlot {
                HigFloatingField(
                    label = HIG_IMPORT_FIELD_ASSET_LEG,
                    text = form.assetLegAmountText,
                    onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.AssetLegAmountText(text)) },
                    numeric = true,
                    inSheet = false,
                )
            }
            HigImportFieldSlot {
                HigFloatingField(
                    label = HIG_IMPORT_FIELD_CREDIT_LEG,
                    text = form.creditLegAmountText,
                    onTextChange = { text -> onUpdate(ImportDecisionFieldUpdate.CreditLegAmountText(text)) },
                    numeric = true,
                    inSheet = false,
                )
            }
        }
        if (face.requiresConfirmedAt) {
            // E13 门：mixed 候选的确认时间必填（用户确认动作时间语义；D 批提交时取值）。
            HigImportFieldSlot {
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
    }
}

/** 一个输入框在页面上的位置：左右与卡片文字对齐，块之间 8dp。 */
@Composable
private fun HigImportFieldSlot(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_STANDALONE_INSET, vertical = 4.dp)) {
        content()
    }
}

/**
 * The candidate detail's refund-route section (`ImportRefundRouteSection`), same offer, same read-only
 * inherited category, same account picker and the same four-way button copy and enabled gate. The
 * section is now a group header over its own card, then the pickers as their own groups, then the
 * save key — so the option rows keep the page's one row rhythm instead of nesting cards.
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
    val title = if (offer is ImportRefundRouteOffer.Linked) HIG_IMPORT_REFUND_LINKED_TITLE else HIG_IMPORT_REFUND_FALLBACK_TITLE
    MiuixGroupHeader(title)
    HigImportCardBlock {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            if (isResave) {
                // D-372: an explicit re-decision over a stored revision; the stored revision is
                // append-only history and is never rewritten.
                Text(
                    HIG_IMPORT_REFUND_RESAVE_NOTE,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            importRefundOfferText(offer)?.let { text ->
                Text(text, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            if (offer is ImportRefundRouteOffer.Linked) {
                // The original and the inherited category are FACTS of the link: display-only.
                Text(
                    HIG_IMPORT_REFUND_ORIGINAL_LINKED,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    HIG_IMPORT_REFUND_INHERITED_PREFIX +
                        (higImportCategoryName(offer.inheritedCategoryId, expenseCategories, incomeCategories) ?: HIG_IMPORT_UNRESOLVED) +
                        HIG_IMPORT_REFUND_INHERITED_SUFFIX,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
    if (offer !is ImportRefundRouteOffer.Linked) {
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
        HigImportStandaloneLine(text = HIG_IMPORT_ROUTE_SAVING, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    } else {
        val enabled =
            if (offer is ImportRefundRouteOffer.Linked) {
                form.fundingAccountId != null
            } else {
                form.categoryId != null && form.fundingAccountId != null
            }
        val kind = importRefundOfferKind(offer)
        if (kind != null) {
            HigImportPrimaryButton(
                text = higImportRefundSaveText(isResave, offer is ImportRefundRouteOffer.Linked),
                onClick = { onSubmitImportRoute(kind) },
                enabled = enabled,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp)
                        .semantics { contentDescription = HIG_IMPORT_REFUND_SAVE_DESCRIPTION },
            )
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
    MiuixGroupHeader(HIG_IMPORT_REPAIR_TITLE)
    HigImportCardBlock {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            val kindLabel =
                when (repairKind) {
                    ImportRouteKind.ORDINARY_INCOME -> HIG_IMPORT_ROUTE_KIND_INCOME
                    ImportRouteKind.REFUND_FALLBACK_INCOME -> HIG_IMPORT_ROUTE_KIND_FALLBACK
                    else -> HIG_IMPORT_ROUTE_KIND_EXPENSE
                }
            Text(
                text =
                    if (repairKind == ImportRouteKind.REFUND_FALLBACK_INCOME) {
                        HIG_IMPORT_REPAIR_FALLBACK
                    } else {
                        HIG_IMPORT_REPAIR_PREFIX + kindLabel + HIG_IMPORT_REPAIR_SUFFIX
                    },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (row.candidateKind == "transfer_flow_missing_leg") {
                Text(
                    HIG_IMPORT_REPAIR_TRANSFER_NOTE,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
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
        HigImportStandaloneLine(text = HIG_IMPORT_ROUTE_SAVING, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    } else {
        HigImportPrimaryButton(
            text = HIG_IMPORT_ROUTE_SAVE,
            onClick = { onSubmitImportRoute(repairKind) },
            enabled = form.categoryId != null && form.fundingAccountId != null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp)
                    .semantics { contentDescription = HIG_IMPORT_ROUTE_SAVE_DESCRIPTION },
        )
    }
}

/**
 * The candidate detail's duplicate-review section (`ImportDuplicateReviewSection`): the same four
 * read faces, the per-row comparison disclosure with its own description, the possible-existing
 * source sentence, the recorded disposition line and the same three-value action set (a FlowRow, so
 * a narrow screen wraps instead of squeezing). The eager review rows share ONE card with divider
 * hairlines instead of one card per row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HigImportDuplicateReviewSection(
    state: P503AppState.ImportCandidateDetail,
    onSubmitDuplicateReview: (ImportDuplicateReviewUiDecision) -> Unit,
) {
    // A-VIS (J1/J2/J4, R1): the detail face starts every comparison COLLAPSED, from the same factory.
    var expandedReviewRows by remember(state.detail) { mutableStateOf(initialDetailExpandedRows()) }
    when (val duplicates = state.duplicates) {
        ImportDuplicateReviewsResult.NoDuplicates ->
            HigImportStandaloneLine(text = HIG_IMPORT_DUP_NONE, color = MiuixTheme.colorScheme.onBackground)
        ImportDuplicateReviewsResult.Absent ->
            HigImportStandaloneLine(text = HIG_IMPORT_DUP_ABSENT, color = MiuixTheme.colorScheme.error)
        ImportDuplicateReviewsResult.Unavailable ->
            HigImportStandaloneLine(text = HIG_IMPORT_DUP_UNAVAILABLE, color = MiuixTheme.colorScheme.error)
        is ImportDuplicateReviewsResult.Reviews -> {
            MiuixGroupHeader(HIG_IMPORT_DUP_TITLE)
            HigImportCardBlock {
                duplicates.reviews.forEachIndexed { reviewIndex, reviewRow ->
                    if (reviewIndex > 0) MiuixRowDivider()
                    val rowExpanded = reviewRow.duplicateCandidateId in expandedReviewRows
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                    ) {
                        Text(
                            HIG_IMPORT_DUP_TYPE_PREFIX + higImportDuplicateKindLabel(reviewRow.kind),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            HIG_IMPORT_DUP_STATUS_PREFIX + higImportDuplicateStatusLabel(reviewRow.latestStatus),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            importComparisonSnapshotText(reviewRow.comparisonSnapshot, rowExpanded),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        // J4: the disclosure control carries an explicit description so the full
                        // comparison stays reachable while collapsed.
                        HigImportTextKey(
                            text = importDuplicateReviewComparisonToggleText(rowExpanded),
                            onClick = {
                                expandedReviewRows =
                                    if (rowExpanded) {
                                        expandedReviewRows - reviewRow.duplicateCandidateId
                                    } else {
                                        expandedReviewRows + reviewRow.duplicateCandidateId
                                    }
                            },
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
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        reviewRow.reviewDecision?.let { decision ->
                            // The raw reason token stays in 技术详情; the row states the decision.
                            Text(
                                HIG_IMPORT_DUP_REVIEWED_PREFIX + decision,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
            val target = importDuplicateReviewTarget(state.duplicates)
            if (target != null) {
                if (state.reviewPending) {
                    HigImportStandaloneLine(text = HIG_IMPORT_DUP_PENDING)
                } else {
                    MiuixGroupHeader(HIG_IMPORT_DUP_ACTIONS)
                    // A-VIS (J5): a wrap layout keeps each key at its intrinsic size.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                        horizontalArrangement = Arrangement.spacedBy(HIG_IMPORT_CARD_GAP),
                        verticalArrangement = Arrangement.spacedBy(HIG_IMPORT_CARD_GAP),
                    ) {
                        HigImportPrimaryButton(
                            text = HIG_IMPORT_DUP_CONFIRM,
                            onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DUPLICATE) },
                        )
                        HigImportTextKey(
                            text = HIG_IMPORT_DUP_DISTINCT,
                            onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DISTINCT) },
                        )
                        HigImportTextKey(
                            text = HIG_IMPORT_DUP_DISMISS,
                            onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.DISMISSED_LOOKALIKE) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * D-376 batch 3B: the collapsed technical block. The ids and tokens it lists are diagnostic data,
 * not business copy, so they never paint on the candidate's main card.
 */
@Composable
private fun HigImportTechnicalDetails(lines: List<String>) {
    if (lines.isEmpty()) return
    var expanded by remember(lines) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        MiuixGroupHeader(HIG_IMPORT_TECHNICAL_TITLE)
        HigImportTextKey(
            text = if (expanded) HIG_IMPORT_TECHNICAL_COLLAPSE else HIG_IMPORT_TECHNICAL_EXPAND,
            onClick = { expanded = !expanded },
        )
        if (expanded) {
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL),
                )
            }
        }
    }
}
