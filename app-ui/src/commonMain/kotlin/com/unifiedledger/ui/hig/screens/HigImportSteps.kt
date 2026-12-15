package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.CatalogDialog
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.HigImportCompletionSummary
import com.unifiedledger.ui.HigImportStage
import com.unifiedledger.ui.HigModalBackHandler
import com.unifiedledger.ui.ImportAccountSlot
import com.unifiedledger.ui.ImportReviewView
import com.unifiedledger.ui.ImportSessionManagementWiring
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigSheet
import com.unifiedledger.ui.components.hig.HigSheetScrim
import com.unifiedledger.ui.components.hig.HigSheetVariant
import com.unifiedledger.ui.importReviewNoticeText
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** D-376 batch 3B: the completion summary's titles and actions. */
internal const val HIG_IMPORT_COMPLETION_DONE: String = "导入完成"
internal const val HIG_IMPORT_COMPLETION_PARTIAL: String = "部分导入完成"
internal const val HIG_IMPORT_COMPLETION_INCOMPLETE: String = "导入未完成"
internal const val HIG_IMPORT_COMPLETION_CHECK: String = "需要核对"
internal const val HIG_IMPORT_COMPLETION_VIEW_MONTH: String = "查看该月流水"
internal const val HIG_IMPORT_COMPLETION_OPEN_BILLS: String = "打开已导入的账单"
internal const val HIG_IMPORT_COMPLETION_OK: String = "好的"
internal const val HIG_IMPORT_COMPLETION_FINISH: String = "完成"
internal const val HIG_IMPORT_COMPLETION_TECHNICAL: String = "查看技术详情"
internal const val HIG_IMPORT_COMPLETION_TECHNICAL_COLLAPSE: String = "收起技术详情"

/**
 * D-376 batch 3B: the step shell's state and callbacks. The host builds one instance per
 * composition from the current overview and its own functions; every callback is the Stage 3A
 * host function or a reducer dispatch, so the shell owns no command semantics.
 */
internal class HigImportStepsWiring(
    val stage: HigImportStage,
    val importOnlyExpenseAndIncome: Boolean,
    val accountLinks: List<ImportAccountLinkSummary>,
    val accountLinkLoading: Boolean,
    /** Review B1: a failed account-link read is distinct from a genuinely empty session. */
    val accountLinkLoadFailed: Boolean,
    val completion: HigImportCompletionSummary?,
    /** Review B5: gates the completion's 「查看该月流水」 action to a selectable month. */
    val selectableMonths: List<kotlinx.datetime.YearMonth>,
    val catalogDialog: CatalogDialog,
    /** Review M1: the last catalog outcome, shown when a CreateAccount command is rejected. */
    val catalogNotice: CatalogNotice?,
    val catalogAccounts: List<ManageableAccountView>,
    val incomeCategories: List<IncomeCategoryOption>,
    val expenseCategories: List<ExpenseCategoryOption>,
    val catalogLoading: Boolean,
    val onSetOnlyExpenseAndIncome: (Boolean) -> Unit,
    val onSetStage: (HigImportStage) -> Unit,
    /** Review B2: re-establishes the last intake's session scope before showing PREVIEW. */
    val onContinueLastImport: () -> Unit,
    val onLinkAccountKey: (String, AccountId) -> Unit,
    val onPrepareAccountCreate: (String) -> Unit,
    val onProceedFromAccountLinks: () -> Unit,
    val onRetryAccountLinks: () -> Unit,
    val onUpdateCategory: (ImportCandidateId, CategoryId) -> Unit,
    val onSelectAll: (Boolean) -> Unit,
    val onViewImportedMonth: (String) -> Unit,
    val onDismissCompletion: () -> Unit,
    val onCatalogEvent: (P503UiEvent) -> Unit,
    val onCatalogSubmit: (CatalogDialog) -> Unit,
    /** The diagnosed first catalog-load failure (null while loading / after success). */
    val catalogLoadError: String? = null,
    /** Retry the catalog load from the account-link picker (null keeps its retry absent). */
    val onRetryCatalogLoad: (() -> Unit)? = null,
    /** A1: session rows without a payment-method key that still need a funding account. */
    val unlinkedRowCount: Int = 0,
    /** A1: choose one account for every unlinked session row (session drafts only). */
    val onApplyUnlinkedFundingAccount: (AccountId) -> Unit = {},
    /** A1: one row's inline funding-account choice (session draft only). */
    val onUpdateFundingAccount: (ImportCandidateId, AccountId) -> Unit = { _, _ -> },
    /** A1: one account for a set of session candidates (session drafts only). */
    val onAssignFundingAccount: (Set<ImportCandidateId>, AccountId) -> Unit = { _, _ -> },
    /** A1: one row's inline slot account choice (session draft only). */
    val onUpdateAccount: (ImportCandidateId, ImportAccountSlot, AccountId) -> Unit = { _, _, _ -> },
    /** A1: one slot account across a candidate set (session draft only). */
    val onAssignAccount: (Set<ImportCandidateId>, ImportAccountSlot, AccountId) -> Unit = { _, _, _ -> },
    /** A1: direction-isolated bulk category (session draft only). */
    val onBulkUpdateCategory: (Set<ImportCandidateId>, CategoryId) -> Unit = { _, _ -> },
    /** A1: Step 2 「＋ 新建账户」预置槽位并记住回填目标. */
    val onPrepareAccountCreateForImport: (ImportAccountSlot, Set<ImportCandidateId>) -> Unit = { _, _ -> },
    /** A1: Step 2 「加载并导入全部」. */
    val onImportAll: () -> Unit = {},
)

/** The honest completion title from the per-outcome counts. */
internal fun higImportCompletionTitle(completion: HigImportCompletionSummary): String =
    when {
        completion.unknownCount > 0 -> HIG_IMPORT_COMPLETION_CHECK
        completion.skippedCount > 0 || completion.rejectedCount > 0 || completion.conflictCount > 0 ->
            if (completion.confirmedCount == 0) HIG_IMPORT_COMPLETION_INCOMPLETE else HIG_IMPORT_COMPLETION_PARTIAL
        else -> HIG_IMPORT_COMPLETION_DONE
    }

/** The honest completion body: successes first, then every non-zero non-success count. */
internal fun higImportCompletionBody(completion: HigImportCompletionSummary): String =
    buildList {
        add("成功导入 ${completion.confirmedCount} 笔")
        if (completion.skippedCount > 0) add("跳过 ${completion.skippedCount} 笔")
        if (completion.rejectedCount > 0) add("被拒绝 ${completion.rejectedCount} 笔")
        if (completion.conflictCount > 0) add("发生冲突 ${completion.conflictCount} 笔")
        if (completion.unknownCount > 0) add("待核对 ${completion.unknownCount} 笔")
    }.joinToString("，")

/** Review B5: the 「查看该月流水」 action only exists for a real, selectable month. */
internal fun higImportCompletionMonthIsSelectable(
    month: String?,
    selectableMonths: List<kotlinx.datetime.YearMonth>,
): Boolean = higYearMonthKeyOrNull(month)?.let { parsed -> parsed in selectableMonths } == true

/** The technical disclosure's toggle word. */
internal fun higImportCompletionTechnicalToggle(expanded: Boolean): String = if (expanded) HIG_IMPORT_COMPLETION_TECHNICAL_COLLAPSE else HIG_IMPORT_COMPLETION_TECHNICAL

/**
 * D-376 batch 3B: the 3-step HIG import shell. ENTRY picks the channel, ACCOUNT_LINK maps the
 * session's source accounts, PREVIEW reviews and imports. The completion summary mounts over the
 * current step; its 「打开已导入的账单」 returns to ENTRY with the imported-bills panel expanded.
 *
 * The shell owns one presentation-local fact (whether that panel is expanded); every other value
 * comes from the reducer state and every action goes back to the host. Desktop P8 never reaches
 * this composable — `P503ImportScreen` dispatches it only under the HIG family.
 */
@Composable
internal fun HigImportStepsScreen(
    wiring: HigImportStepsWiring,
    view: ImportReviewView?,
    platform: ImportPlatformKind?,
    sessions: ImportSessionManagementWiring?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRequestTemplateDownload: (() -> Unit)?,
    onStartFilePick: (ImportFormatId) -> Unit,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onRequestBatchConfirm: () -> Unit,
) {
    var importedBillsExpanded by remember { mutableStateOf(false) }
    val previousStage = if (wiring.accountLinks.isNotEmpty()) HigImportStage.ACCOUNT_LINK else HigImportStage.ENTRY
    // Review B1: every HIG step renders the overview's typed notice, so a failed intake or list
    // read is never silent on any of the three screens.
    val noticeText = view?.notice?.let(::importReviewNoticeText)
    Box(modifier = Modifier.fillMaxSize()) {
        when (wiring.stage) {
            HigImportStage.ENTRY ->
                HigImportEntryScreen(
                    view = view,
                    platform = platform,
                    importOnlyExpenseAndIncome = wiring.importOnlyExpenseAndIncome,
                    noticeText = noticeText,
                    sessions = sessions,
                    sessionsExpanded = importedBillsExpanded,
                    onSessionsExpandedChange = { expanded -> importedBillsExpanded = expanded },
                    onSetImportOnlyExpenseAndIncome = wiring.onSetOnlyExpenseAndIncome,
                    onStartFilePick = onStartFilePick,
                    onRequestTemplateDownload = onRequestTemplateDownload,
                    // The management panel opens a SPECIFIC session through `sessions.openSession`
                    // (which sets the tracked scope itself); only the 继续上次导入 button re-establishes
                    // the last intake's scope via the host callback.
                    onOpenSessionInPreview = { wiring.onSetStage(HigImportStage.PREVIEW) },
                    onContinueLastImport = wiring.onContinueLastImport,
                )
            HigImportStage.ACCOUNT_LINK ->
                HigImportAccountLinkScreen(
                    links = wiring.accountLinks,
                    loading = wiring.accountLinkLoading,
                    loadErrorText = if (wiring.accountLinkLoadFailed) HIG_IMPORT_ACCOUNT_LINK_LOAD_FAILED else null,
                    noticeText = noticeText,
                    catalogAccounts = wiring.catalogAccounts,
                    catalogDialog = wiring.catalogDialog,
                    catalogNotice = wiring.catalogNotice,
                    onBack = { wiring.onSetStage(HigImportStage.ENTRY) },
                    onRetry = wiring.onRetryAccountLinks,
                    onLink = wiring.onLinkAccountKey,
                    onPrepareAccountCreate = wiring.onPrepareAccountCreate,
                    onProceed = wiring.onProceedFromAccountLinks,
                    onCatalogEvent = wiring.onCatalogEvent,
                    onCatalogSubmit = wiring.onCatalogSubmit,
                    catalogLoading = wiring.catalogLoading,
                    catalogLoadError = wiring.catalogLoadError,
                    onRetryCatalogLoad = wiring.onRetryCatalogLoad,
                    unlinkedRowCount = wiring.unlinkedRowCount,
                    onApplyUnlinkedFundingAccount = wiring.onApplyUnlinkedFundingAccount,
                )
            HigImportStage.PREVIEW ->
                HigImportPreviewScreen(
                    view = view,
                    links = wiring.accountLinks,
                    catalogAccounts = wiring.catalogAccounts,
                    incomeCategories = wiring.incomeCategories,
                    expenseCategories = wiring.expenseCategories,
                    catalogLoading = wiring.catalogLoading,
                    onBack = { wiring.onSetStage(previousStage) },
                    onRefresh = onRefresh,
                    onLoadMore = onLoadMore,
                    onSelectCandidate = onSelectCandidate,
                    onToggleSelection = onToggleSelection,
                    onUpdateCategory = wiring.onUpdateCategory,
                    onUpdateFundingAccount = wiring.onUpdateFundingAccount,
                    onAssignFundingAccount = wiring.onAssignFundingAccount,
                    onUpdateAccount = wiring.onUpdateAccount,
                    onAssignAccount = wiring.onAssignAccount,
                    onBulkUpdateCategory = wiring.onBulkUpdateCategory,
                    onPrepareAccountCreate = wiring.onPrepareAccountCreateForImport,
                    onImportAll = wiring.onImportAll,
                    onlyExpenseAndIncome = wiring.importOnlyExpenseAndIncome,
                    catalogDialog = wiring.catalogDialog,
                    catalogNotice = wiring.catalogNotice,
                    onCatalogEvent = wiring.onCatalogEvent,
                    onCatalogSubmit = wiring.onCatalogSubmit,
                    onSelectAll = wiring.onSelectAll,
                    onCancel = { wiring.onSetStage(previousStage) },
                    onRequestBatchConfirm = onRequestBatchConfirm,
                )
        }
        wiring.completion?.let { completion ->
            HigImportCompletionDialog(
                completion = completion,
                selectableMonths = wiring.selectableMonths,
                onViewImportedMonth = wiring.onViewImportedMonth,
                onOpenImportedBills = {
                    wiring.onDismissCompletion()
                    wiring.onSetStage(HigImportStage.ENTRY)
                    importedBillsExpanded = true
                },
                onDismiss = wiring.onDismissCompletion,
            )
        }
    }
}

/**
 * The completion summary sheet: the honest counts, the collapsible technical detail, and the three
 * actions (view the imported month when one is known, open the imported bills, acknowledge).
 */
@Composable
private fun HigImportCompletionDialog(
    completion: HigImportCompletionSummary,
    selectableMonths: List<kotlinx.datetime.YearMonth>,
    onViewImportedMonth: (String) -> Unit,
    onOpenImportedBills: () -> Unit,
    onDismiss: () -> Unit,
) {
    var technicalExpanded by remember(completion) { mutableStateOf(false) }
    // A1: 弹窗打开时冻结可点月的可用态，避免异步刷新导致按钮闪烁/空白。
    val frozenSelectableMonths = remember(completion) { selectableMonths }
    HigModalBackHandler(enabled = true, onBack = onDismiss)
    Box(modifier = Modifier.fillMaxSize()) {
        HigSheetScrim(Modifier.fillMaxSize())
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            HigSheet(
                title = higImportCompletionTitle(completion),
                variant = HigSheetVariant.Medium,
                onCancel = null,
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
                ) {
                    Text(
                        text = higImportCompletionBody(completion),
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onBackground,
                    )
                    Spacer(Modifier.height(8.dp))
                    MiuixPrimaryButton(
                        text = HIG_IMPORT_COMPLETION_FINISH,
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Review B5: the action only exists when the month is real AND selectable (frozen).
                    completion.importedMonth
                        ?.takeIf { month -> higImportCompletionMonthIsSelectable(month, frozenSelectableMonths) }
                        ?.let { month ->
                            Spacer(Modifier.height(8.dp))
                            HigButton(
                                text = HIG_IMPORT_COMPLETION_VIEW_MONTH,
                                onClick = { onViewImportedMonth(month) },
                                variant = HigButtonVariant.Tinted,
                                size = HigButtonSize.Medium,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    Spacer(Modifier.height(8.dp))
                    MiuixTextKey(text = HIG_IMPORT_COMPLETION_OPEN_BILLS, onClick = onOpenImportedBills)
                    if (completion.technicalLines.isNotEmpty()) {
                        MiuixTextKey(
                            text = higImportCompletionTechnicalToggle(technicalExpanded),
                            onClick = { technicalExpanded = !technicalExpanded },
                        )
                        if (technicalExpanded) {
                            completion.technicalLines.forEach { line ->
                                Text(
                                    text = line,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
