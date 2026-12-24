package com.unifiedledger.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.BUDGET_CONFIGURED_CURRENCY
import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.BudgetTarget
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CollectDraft
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.EntryPinOrdering
import com.unifiedledger.application.EntryPinResult
import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.ExpenseDraft
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.IMPORT_FALLBACK_FEE_CATEGORY_NAME
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewsForSessionPageResult
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.IncomeDraft
import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.LedgerFlowPageResult
import com.unifiedledger.application.LedgerFlowTotalResult
import com.unifiedledger.application.LendDraft
import com.unifiedledger.application.ManualCollectInputField
import com.unifiedledger.application.ManualCollectSaveInput
import com.unifiedledger.application.ManualCollectSaveResult
import com.unifiedledger.application.ManualCollectSubmissionResult
import com.unifiedledger.application.ManualEntryCommitResolution
import com.unifiedledger.application.ManualEntrySaveInput
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualExpenseCommitResolution
import com.unifiedledger.application.ManualExpenseInputFailure
import com.unifiedledger.application.ManualExpenseInputField
import com.unifiedledger.application.ManualExpenseOptions
import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.ManualExpenseSaveInput
import com.unifiedledger.application.ManualExpenseSaveResult
import com.unifiedledger.application.ManualExpenseSubmissionResult
import com.unifiedledger.application.ManualIncomeCommitResolution
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualIncomeRequestSnapshot
import com.unifiedledger.application.ManualIncomeSaveInput
import com.unifiedledger.application.ManualIncomeSaveResult
import com.unifiedledger.application.ManualIncomeSubmissionResult
import com.unifiedledger.application.ManualLendInputField
import com.unifiedledger.application.ManualLendSaveInput
import com.unifiedledger.application.ManualLendSaveResult
import com.unifiedledger.application.ManualLendSubmissionResult
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.ManualLendingCommitResolution
import com.unifiedledger.application.ManualLendingOptions
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.ManualRefundReceiptCommitResolution
import com.unifiedledger.application.ManualRefundReceiptRequest
import com.unifiedledger.application.ManualRefundReceiptSubmissionResult
import com.unifiedledger.application.ManualTransferCommitResolution
import com.unifiedledger.application.ManualTransferInputField
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.ManualTransferRequestSnapshot
import com.unifiedledger.application.ManualTransferSaveInput
import com.unifiedledger.application.ManualTransferSaveResult
import com.unifiedledger.application.ManualTransferSubmissionResult
import com.unifiedledger.application.MerchantMonthlyAccumulationResult
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.P802_SEARCH_PAGE_SIZE
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryManualIncomeOptions
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RefundReceiptDraft
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.application.SearchFailureCode
import com.unifiedledger.application.SearchReadResult
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.TagMerchantAuthority
import com.unifiedledger.application.TagMerchantCommandResult
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TransactionCorrectionRequestIdentity
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVoidRequestIdentity
import com.unifiedledger.application.TransferDraft
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.application.backup.BackupPreflightRejection
import com.unifiedledger.application.budgetMonthKey
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.application.export.readable.ReadableExportCancellation
import com.unifiedledger.application.export.readable.ReadableLedgerExport
import com.unifiedledger.application.export.readable.ReadableLedgerExportFailure
import com.unifiedledger.application.export.readable.ReadableLedgerExportProgressListener
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.application.normalizeImportMerchantKey
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.ui.components.hig.LocalHigBackProgress
import com.unifiedledger.ui.hig.about.HigAboutScreen
import com.unifiedledger.ui.hig.entry.HigEntryDiscardDialog
import com.unifiedledger.ui.hig.entry.higEntryNeedsDiscardConfirm
import com.unifiedledger.ui.hig.screens.HigBrowseScreen
import com.unifiedledger.ui.hig.screens.HigDetailPush
import com.unifiedledger.ui.hig.screens.HigImportStepsWiring
import com.unifiedledger.ui.hig.screens.HigLendingPositionsScreen
import com.unifiedledger.ui.hig.screens.HigMerchantAccumulationScreen
import com.unifiedledger.ui.hig.screens.higBrowseBackEnabled
import com.unifiedledger.ui.hig.screens.higBrowseSelectionEvents
import com.unifiedledger.ui.hig.screens.higDetailBackLabel
import com.unifiedledger.ui.hig.screens.higLendingPositionsBackEnabled
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationBackEnabled
import com.unifiedledger.ui.hig.screens.higMerchantAccumulationShiftedMonth
import com.unifiedledger.ui.hig.settings.HigSettingsScreen
import com.unifiedledger.ui.miuix.MiuixDrawer
import com.unifiedledger.ui.miuix.MiuixSurfaceSheet
import com.unifiedledger.ui.miuix.miuixIsPushedSurface
import com.unifiedledger.ui.miuix.miuixPushModifier
import com.unifiedledger.ui.theme.HigShape
import com.unifiedledger.ui.theme.HigType
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.higColorScheme
import com.unifiedledger.ui.theme.p8DarkPalette
import com.unifiedledger.ui.theme.p8LightPalette
import com.unifiedledger.ui.theme.remapMaterialScheme
import com.unifiedledger.ui.theme.uiTokensFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import com.unifiedledger.application.MonthlyActivityResult as ApplicationMonthlyActivityResult

/**
 * The catalog version a form/toggle command must carry. The reducer's overview snapshot is the
 * first authority; the composition cache is the fallback. The import surface is opened from the
 * drawer without a `SelectTab`, so `overview.catalogSnapshot` can still be null while the cached
 * snapshot (the list the user is looking at) already has a version — without this fallback the
 * command returned silently and tapping 「创建」 did nothing.
 */
internal fun resolveCatalogCommandVersion(
    stateVersion: Long?,
    cachedVersion: Long?,
): Long? = stateVersion ?: cachedVersion

/**
 * One off-thread catalog display-pair read plus its diagnosed failure token (`null` = both halves
 * complete). The token is what the landing hop stores for the retry copy and the trace.
 */
private data class CatalogSnapshotLoadRead(
    val snapshot: CatalogSnapshotView?,
    val catalog: LedgerCatalog?,
    val failureReason: String?,
)

/**
 * P7-09 09.0 (spec sections 2.2/3; D-225 Q19): the visible Busy/待处理 strip for a held inbound
 * navigation request or a blocked host operation. The copy names the routing-table row that held
 * the request; it NEVER carries an amount, a URI, a file name or any inbound payload (spec section
 * 2.2 可见 Busy + 硬禁明文金额 discipline). The strip offers the explicit retain/replace actions
 * only while a second request is waiting for the user's decision, plus the 保留当前/放弃后切换
 * choice of the Editing row.
 */
@Composable
internal fun ExternalNavigationBusyStrip(
    busy: ExternalNavigationBusy,
    onKeepCurrent: () -> Unit,
    onRetain: (() -> Unit)?,
    onReplace: (() -> Unit)?,
    onDiscard: (() -> Unit)?,
    // P7-09 09.A (spec section 2.3): while a held share awaits its format choice, the strip offers
    // the EXISTING capability-matrix formats. Defaults keep every other call site compiling.
    formatChoices: List<ImportFormatEntry> = emptyList(),
    onSelectFormat: ((ImportFormatId) -> Unit)? = null,
    // ACC-D-SHARE-02: a refusal strip has nothing to retain (there is no request), so its single
    // button must not claim "保留当前".
    dismissLabel: String = "保留当前",
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                text = externalNavigationBusyText(busy),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (onSelectFormat != null && formatChoices.isNotEmpty()) {
                // One choice per matrix format (不静默省略). A unit still pending device verification
                // is not offered as a live pick (R-Q08-3), matching the IMPORT tab's honest matrix.
                Row {
                    formatChoices.forEach { entry ->
                        if (entry.availability == com.unifiedledger.application.ImportFormatAvailability.AVAILABLE) {
                            TextButton(onClick = { onSelectFormat(entry.descriptor.identifier) }) {
                                Text(entry.descriptor.displayName)
                            }
                        }
                    }
                }
            }
            Row {
                if (onRetain != null) {
                    TextButton(onClick = onRetain) { Text("保留原请求") }
                }
                if (onReplace != null) {
                    TextButton(onClick = onReplace) { Text("替换为当前请求") }
                }
                if (onDiscard != null) {
                    TextButton(onClick = onDiscard) { Text("放弃后切换") }
                }
                TextButton(onClick = onKeepCurrent) { Text(dismissLabel) }
            }
        }
    }
}

/**
 * P7-09 09.0 (spec section 3): the display copy of one Busy/待处理 strip. Pure and JVM-assertable
 * (the `importReviewNoticeText` precedent); the copy is static per reason and leaks no payload.
 */
internal fun externalNavigationBusyText(busy: ExternalNavigationBusy): String {
    // ACC-D-SHARE-02: a refused share says WHICH validation refused it (the precise vector wins over
    // the carrier reason, which only exists so the strip has a slot to land on).
    val rejection = busy.shareRejection
    if (rejection != null) return shareRejectionText(rejection)
    return when (busy.reason) {
        ExternalNavigationHoldReason.STARTUP_NOT_READY -> "正在打开本地账本，已暂存外部请求…"
        ExternalNavigationHoldReason.DRAFT_IN_PROGRESS -> "当前有未保存的草稿，外部请求已暂存。"
        ExternalNavigationHoldReason.CONFIRMATION_PENDING -> "当前有一笔待确认的录入，外部请求已暂存。"
        ExternalNavigationHoldReason.COMMIT_IN_FLIGHT -> "当前提交尚未结束，外部请求已暂存。"
        ExternalNavigationHoldReason.IMPORT_BATCH_IN_FLIGHT -> "导入批次处理中，外部请求已暂存。"
        ExternalNavigationHoldReason.IMPORT_INTAKE_IN_FLIGHT -> "已有文件正在导入，请稍候。"
        ExternalNavigationHoldReason.RUNTIME_QUIESCED -> "本地账本正在切换，外部请求已暂缓。"
        ExternalNavigationHoldReason.IMPORT_FORMAT_REQUIRED -> "已收到分享文件，请选择账单格式后导入。"
        ExternalNavigationHoldReason.IMPORT_SOURCE_UNAVAILABLE -> "分享的文件已无法读取（授权已过期或进程已重启），请重新分享后再导入。"
        // P709-A02 error mapping: the source was readable but over the frozen 16 MiB bound, so the
        // strip states the bound and the zero formal effect — never "授权已过期" for a readable file,
        // and never a re-share instruction that could not succeed.
        ExternalNavigationHoldReason.IMPORT_SOURCE_TOO_LARGE -> "分享文件超过 16 MiB 上限，未导入任何内容。"
        // ACC-D-SHARE-02: reached only when a refusal arrives WITHOUT its detailed vector (the carrier
        // with no payload). The detailed copy is [shareRejectionText].
        ExternalNavigationHoldReason.IMPORT_REJECTED -> "无法接收这次分享，未做任何改动。"
        ExternalNavigationHoldReason.UNROUTABLE_TARGET -> "外部请求暂无法打开，已暂存。"
    }
}

/**
 * P7-09 09.A (spec section 2.3; ACC-D-SHARE-02): the display copy of one REFUSED inbound share.
 * Pure and JVM-assertable; every branch names only the validation that refused, never the inbound
 * payload (no URI, file name, size of the actual file, or exception text). The copy states the
 * zero-formal-effect fact so a refusal is never mistaken for a successful import.
 */
internal fun shareRejectionText(reason: ShareRejectionReason): String =
    when (reason) {
        ShareRejectionReason.UNSUPPORTED_ACTION -> "无法接收这次分享：请用“分享”发送单个文件。"
        ShareRejectionReason.MISSING_STREAM -> "无法接收这次分享：没有附带文件，未做任何改动。"
        // The frozen validator's action-first order reports ACTION_SEND_MULTIPLE as MULTIPLE_STREAMS even
        // when it carries no file, so the copy must read correctly for both (several files, none).
        ShareRejectionReason.MULTIPLE_STREAMS -> "无法接收这次分享：请只分享一个文件（这一条包含多个文件或没有文件）。"
        ShareRejectionReason.CONFLICTING_STREAM -> "无法接收这次分享：文件信息不一致，请重新分享。"
        ShareRejectionReason.NON_CONTENT_URI -> "无法接收这次分享：该来源不支持导入，请重新分享。"
        ShareRejectionReason.STREAM_NOT_READABLE -> "无法接收这次分享：没有读取权限，请重新分享后再导入。"
        ShareRejectionReason.MALFORMED_EXTRAS -> "无法接收这次分享：附件信息无法识别，请重新分享。"
        ShareRejectionReason.DECLARED_SIZE_EXCEEDS_LIMIT -> "无法接收这次分享：文件超过 16 MiB 上限。"
        ShareRejectionReason.NOT_A_SHARE -> "无法接收这次分享：没有可导入的内容。"
    }

/**
 * D-134 D2-D1 shared dual-theme wrapper: an explicit light/dark colorScheme plus a full-size
 * background paint, so screens without their own background (edit, startup, infrastructure failure)
 * never expose the platform window default (P6-ENTRY-THEME-002; spec section 4/D2-D1). Shared by
 * Android and Desktop; the platform root may wrap its whole content with this composable
 * (MainActivity pre-Ready path) — nesting is harmless, while a bare inner MaterialTheme would reset
 * to the default light scheme.
 *
 * P8-00 shell (D-301) and the HIG design family (D-374 section 3.2): [designFamily] selects which
 * family's tokens the composition reads through [LocalUiTokens], and [appearance] resolves the
 * dark/light fact. The `P8` branch is byte-equivalent to the previous wrapper — the same
 * [remapMaterialScheme] call, the same `Surface`, and no typography or shape override; the `HIG`
 * branch supplies the §4–§6 scheme, the [HigType] typography and the [HigShape] shapes. Either way
 * the D-134 structure (dual scheme + background paint) is unchanged.
 */
@Composable
fun P503Theme(
    designFamily: UiDesignFamily = UiDesignFamily.P8,
    appearance: AppearanceMode = AppearanceMode.FollowSystem,
    content: @Composable () -> Unit,
) {
    val dark = isDarkAppearance(appearance)
    when (designFamily) {
        UiDesignFamily.P8 -> {
            val palette = if (dark) p8DarkPalette() else p8LightPalette()
            CompositionLocalProvider(LocalUiTokens provides uiTokensFor(UiDesignFamily.P8, dark)) {
                MaterialTheme(
                    colorScheme = remapMaterialScheme(dark, palette),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        content()
                    }
                }
            }
        }
        UiDesignFamily.HIG -> {
            val tokens = uiTokensFor(UiDesignFamily.HIG, dark)
            // 2026-12-11 界面修订（计划 D2）：HIG 族的内容运行在 Miuix 主题里，外观设置接到它的三种模式。
            val controller = remember(appearance) { ThemeController(colorSchemeMode = appearance.toMiuixColorSchemeMode()) }
            CompositionLocalProvider(LocalUiTokens provides tokens) {
                MiuixTheme(controller = controller) {
                    MaterialTheme(
                        colorScheme = higColorScheme(tokens, dark),
                        typography = HigType.typography,
                        shapes = HigShape.shapes,
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

/** 外观设置到 Miuix 颜色模式的映射。 */
private fun AppearanceMode.toMiuixColorSchemeMode(): ColorSchemeMode =
    when (this) {
        AppearanceMode.FollowSystem -> ColorSchemeMode.System
        AppearanceMode.Light -> ColorSchemeMode.Light
        AppearanceMode.Dark -> ColorSchemeMode.Dark
    }

/**
 * P5-03 shared demo surface entry (spec sections 4.7/7/8). The composition root builds the
 * [P503LedgerFacade] and calls this composable once startup is ready. The host executes all
 * asynchronous work (authoritative queries, submission orchestration, result refresh) and
 * dispatches result events into the pure [P503Reducer].
 *
 * P7-02.A: the editor is typed (EXPENSE/INCOME); the host chooses the per-type save input and
 * snapshot, injects the retained intent on the determinate-success refresh (E-2/G-C), and
 * routes the income commit-status check to the income resolver.
 */
@Composable
fun P503App(
    ledger: LedgerLeaseScope,
    onExit: () -> Unit,
    backHandler: (@Composable (enabled: Boolean, onBack: () -> Unit) -> Unit)? = null,
    externalNavigationChannel: ExternalNavigationChannel? = null,
    inboundHostToken: Any? = null,
    widgetInvalidation: WidgetInvalidationObserver = WidgetInvalidationObserver {},
    // D-369 A: the composition's presentation contract. The default keeps every existing call site
    // (the desktop root and every test) on the legacy output; Android's composition root passes
    // [UiPresentationProfile.ANDROID] explicitly, and the shared screens read the profile through
    // [LocalUiPresentationProfile] instead of duplicating UI.
    uiPresentationProfile: UiPresentationProfile = UiPresentationProfile.LEGACY,
    // D-374 section 3.2: the visual family. The P8 default keeps every existing call site (the desktop
    // root and every test) on its current output; Android's composition root passes
    // [UiDesignFamily.HIG] and the shared screens keep reading one token layer ([LocalUiTokens]).
    uiDesignFamily: UiDesignFamily = UiDesignFamily.P8,
    // D-374 section 3.4 / D-S2-5: the predictive-back bridge of the HIG family. Null (the desktop root
    // and every test) leaves the existing [backHandler] channel exactly as it is — no second back stack,
    // no changed event flow. The Android root supplies the bridge over
    // `androidx.activity.compose.PredictiveBackHandler`; it receives the surface's enabled fact, the
    // onBack action, and the two REPORTS the gesture needs: `onProgress` for every sample the system
    // hands over and `onCancel` for the let-go-without-completing case. The shared
    // [HigBackProgress] holder below is what the pushed surfaces read.
    higBackBridge: (@Composable (enabled: Boolean, onBack: () -> Unit, onProgress: (Float) -> Unit, onCancel: () -> Unit) -> Unit)? = null,
) {
    // D-S2-5 (spec §3.4/§8.2): the one progress holder this composition owns. The bridge reports into
    // it and the pushed HIG surfaces read it through [LocalHigBackProgress], so the platform's gesture
    // and the shared transition never need a second channel.
    val higBackProgress = remember { HigBackProgress() }
    val modalBackDispatcher = remember { HigModalBackDispatcher() }
    CompositionLocalProvider(
        LocalUiPresentationProfile provides uiPresentationProfile,
        LocalUiDesignFamily provides uiDesignFamily,
        LocalHigBackProgress provides higBackProgress,
        LocalHigModalBackDispatcher provides modalBackDispatcher,
    ) {
        P503AppContent(
            ledger = ledger,
            onExit = onExit,
            backHandler = backHandler,
            externalNavigationChannel = externalNavigationChannel,
            inboundHostToken = inboundHostToken,
            widgetInvalidation = widgetInvalidation,
            higBackBridge = higBackBridge,
            higBackProgress = higBackProgress,
        )
    }
}

/**
 * D-372 batch 2c: the worker payload of one route append intent, hoisted out of the composable
 * body (a local `private` declaration is not allowed there). Separates lease loss, a generation
 * mismatch, and a completed write/read pair so the single launch can dispatch one typed result.
 */
private data class RouteWorkOutcome(
    val result: com.unifiedledger.application.ImportRouteRevisionResult? = null,
    val detail: com.unifiedledger.application.ImportCandidateDetailResult? = null,
    val duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult? = null,
    val leaseUnavailable: Boolean = false,
    val generationMismatch: Boolean = false,
)

@Composable
private fun P503AppContent(
    ledger: LedgerLeaseScope,
    onExit: () -> Unit,
    backHandler: (@Composable (enabled: Boolean, onBack: () -> Unit) -> Unit)? = null,
    // P7-09 09.0 (spec sections 2.1/2.2; D-225 Q19): the composition root's inbound-navigation
    // channel. Null (the desktop root and existing tests) keeps the surface absent and renders no
    // dead affordance; a wired root delivers neutral requests the host routes.
    externalNavigationChannel: ExternalNavigationChannel? = null,
    // P7-09 09.A delivery order (spec section 2.2; ACC-D-SHARE-01): the platform host token this
    // composition binds to the channel. The channel hands a request only to the host it knows is
    // RESUMED and matches that host by IDENTITY (`===`), so the Android root passes its Activity
    // instance itself, never a value-equal stand-in; null (the desktop root and every existing test)
    // binds nothing and keeps the surface absent.
    inboundHostToken: Any? = null,
    // P7-09 09.C (spec section 6.4; D-225 Q20): the widget-invalidation seam of the FIRST refresh
    // leg ("已知正式写入成功/恢复成功的合并失效"). The Android root wires the process holder's
    // widget fan-out; the no-op default keeps the desktop root and every existing call site/tests
    // compiling unchanged (the R-222-4 default-value convention). It is read through a
    // `rememberUpdatedState` at its use site below, so a recomposition with a fresh observer cannot
    // leave the remembered coordinator holding a stale one.
    widgetInvalidation: WidgetInvalidationObserver = WidgetInvalidationObserver {},
    // D-374 section 3.4 / D-S2-5: the HIG predictive-back bridge, passed through to the single
    // back-channel use site below, together with the progress holder it reports into. Null keeps the
    // `backHandler` path byte-equivalent.
    higBackBridge: (@Composable (enabled: Boolean, onBack: () -> Unit, onProgress: (Float) -> Unit, onCancel: () -> Unit) -> Unit)? = null,
    // D-S2-5: the composition's one progress holder (created by [P503App]); the bridge writes it and
    // the pushed surfaces read it through the `LocalHigBackProgress` the caller already published.
    higBackProgress: HigBackProgress,
) {
    val reducer = remember(ledger) { P503ReducerImpl(ledger.parseAmount, ledger.currency, ledger.ledgerClock) }
    val validation = remember(ledger) { P503DraftValidation(ledger.parseAmount, ledger.parseOccurredAt, ledger.ledgerClock) }
    val scope = rememberCoroutineScope()
    // A-PERF (P7-04 read-governance batch, spec section 2.3): the cached authoritative catalog
    // snapshot. The composition previously read `facade.catalogSnapshot()` directly on the main
    // thread at :145 (EVERY recomposition), at the detail screen and on the
    // pinnedCatalogSnapshot event path — with a background full-ledger read occupying the single
    // SQLite connection, those reads were the ANR's main-thread wait (the pre-fix baseline's
    // 30s "unable to grant a connection to thread main" trace). D-A ruling: a nullable cached
    // State + single-flight background loading + the last-loaded value kept until a fresh one
    // lands. `null` is the explicit loading window: the consumers below present the honest
    // 载入中 placeholder instead of presenting an empty set as the authoritative catalog (S2-2)
    // and the null-keyed option derivations stay empty until the first snapshot lands (提交入口
    // 以必填 null 不提交保持账务安全).
    val cachedCatalogSnapshotState = remember(ledger) { mutableStateOf<CatalogSnapshotView?>(null) }
    var cachedCatalogSnapshot by cachedCatalogSnapshotState
    // D-369 B (spec section 7.1): the catalog the cached snapshot BELONGS to. The Android home row
    // needs account names/kinds for its per-leg amounts and category paths for its badges, and it
    // must never read the facade's construction-time catalog (stale after a rename or a new
    // account). This value lands in the SAME write as `cachedCatalogSnapshot`, from the same leased
    // read ([P503LedgerFacade.currentAuthoritativeCatalog] beside `catalogSnapshot()`), so the pair
    // can never mix two catalog versions; a failed catalog read keeps the previous pair.
    val cachedAuthoritativeCatalogState = remember(ledger) { mutableStateOf<LedgerCatalog?>(null) }
    var cachedAuthoritativeCatalog by cachedAuthoritativeCatalogState
    // The last diagnosed catalog-load failure (null = no failure / never failed). Set only while
    // `cachedCatalogSnapshot == null`, so a retry failure can never replace a snapshot the user is
    // already looking at with an error; cleared by the next successful load or an explicit retry.
    val catalogLoadFailureState = remember(ledger) { mutableStateOf<String?>(null) }
    var catalogLoadFailure by catalogLoadFailureState
    // The single-flight admission and the stale-merge decision live in the pure, JVM-tested
    // [P503CatalogSnapshotLoadCoordinator] (the P503HostCoordinator extraction precedent).
    val catalogSnapshotLoadCoordinator = remember(ledger) { P503CatalogSnapshotLoadCoordinator() }
    // P7-08 08.B-2 (spec section 4.1): the selectable tag/merchant projection the editor renders.
    // Read OFF the main thread (the A-PERF layer-2 ruling: no direct facade catalog read during
    // recomposition) and refreshed with the same catalog-snapshot trigger that already reloads
    // `cachedCatalogSnapshot`, so a rename/disable/delete is reflected without a second refresh
    // path. `null` is the honest "not yet loaded / not wired" window: the editor then presents no
    // selector rather than an empty picker that would read as an authoritative empty catalog.
    val cachedTagMerchantSelectionState = remember(ledger) { mutableStateOf<TagMerchantSelectionOptions?>(null) }
    var cachedTagMerchantSelection by cachedTagMerchantSelectionState
    // P7-08 08.C (spec sections 5.1-5.5): the FULL tag/merchant authority (disabled and
    // tombstoned rows included — the audit surface) loaded in the SAME leased read as the
    // catalog snapshot. One authority load feeds the editor's selection options, the filter
    // surface's options (disabled included, tombstoned excluded — spec 5.1), the management
    // sections and the per-item CAS revisions. `null` = not yet loaded / unwired: consumers
    // present the honest 载入中 placeholder (S2-2), never a faked empty catalog.
    val cachedTagMerchantAuthorityState = remember(ledger) { mutableStateOf<TagMerchantAuthority?>(null) }
    var cachedTagMerchantAuthority by cachedTagMerchantAuthorityState
    // The 08.C catalog-management wiring probe, learned once off-thread (the 08.B-2
    // annotationEditWired precedent — no new LedgerSurfaces field, no main-thread facade read).
    val tagMerchantCatalogWiredState = remember(ledger) { mutableStateOf(false) }
    var tagMerchantCatalogWired by tagMerchantCatalogWiredState
    // S4-5b (spec §12.3; D-S4-5b-5): the merchant-accumulation wiring probe, learned once off-thread in
    // the SAME leased read as the two probes above (the tagMerchantCatalogWired precedent — no new
    // LedgerSurfaces field, no main-thread facade read). An unwired root leaves it false, so the
    // ANALYSIS page renders no dead 「商家」 row.
    val merchantAccumulationWiredState = remember(ledger) { mutableStateOf(false) }
    var merchantAccumulationWired by merchantAccumulationWiredState
    // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the browse-page wiring probe, learned once off-thread
    // in the SAME leased read as the probes above (the S4-5b precedent — no new LedgerSurfaces field, no
    // main-thread facade read). An unwired root leaves it false, so the HOME renders neither browse key.
    val browseWiredState = remember(ledger) { mutableStateOf(false) }
    var browseWired by browseWiredState
    // P7-08 08.B-2 (spec section 4.4): whether the annotation-edit entry can be offered. The
    // command, its id source and its read port live on the facade behind the lease, so the host
    // cannot test them on the main thread; the flag is learned once off-thread (the runtime is
    // built once per graph) and gates the detail's entry affordance. A null/unwired root leaves it
    // false, so the detail renders no dead button.
    val annotationEditWiredState = remember(ledger) { mutableStateOf(false) }
    var annotationEditWired by annotationEditWiredState
    // A-PERF (rework path 1a): the single-flight coalescing admission of the authoritative
    // current-state read behind refresh() and the initial load (pure, JVM-tested the same way).
    val currentStateLoadCoordinator = remember(ledger) { P503CurrentStateLoadCoordinator() }

    /**
     * A-PERF (spec section 2.3): requests the authoritative snapshot on the background
     * dispatcher, single-flight (concurrent requests merge into the running load), with the
     * result hopped back onto the composition's main dispatcher (P704C-SPEC-01/QUAL-02 — the
     * nested `scope.launch` hop keeps every cached-state write serial on the main thread). A
     * late stale completion never overwrites a newer cached state (S2-3): a failed/absent read
     * keeps the previously loaded snapshot (旧值保留); the first-ever failure leaves the null
     * loading window standing (an honest 载入中, never a faked empty catalog).
     */
    fun requestCatalogSnapshotLoad() {
        launchCatalogSnapshotLoad(
            scope = scope,
            ledger = ledger,
            coordinator = catalogSnapshotLoadCoordinator,
            cachedSnapshot = cachedCatalogSnapshotState,
            cachedCatalog = cachedAuthoritativeCatalogState,
            loadFailure = catalogLoadFailureState,
            tagMerchantSelection = cachedTagMerchantSelectionState,
            annotationEditWired = annotationEditWiredState,
            tagMerchantAuthority = cachedTagMerchantAuthorityState,
            tagMerchantCatalogWired = tagMerchantCatalogWiredState,
            merchantAccumulationWired = merchantAccumulationWiredState,
            browseWired = browseWiredState,
        )
    }

    // Initial load: the first composition starts the single background load once.
    LaunchedEffect(ledger) {
        requestCatalogSnapshotLoad()
    }

    // D-140-style authoritative options snapshot. Reading the version here makes the options
    // reload after a catalog refresh (spec 7.4), because the facade exposes the refreshed
    // session models; options/reads/summaries then all follow one authoritative catalog version.
    // A-PERF: the version now reads the CACHED snapshot (no main-thread catalog read per
    // recomposition); the remember blocks below re-derive only when the loaded version actually
    // changes, and the null loading window deliberately yields empty options (the honest 载入中
    // placeholder discipline above — an absent catalog is never presented as an empty but
    // authoritative catalog, S2-2).
    val catalogVersion = cachedCatalogSnapshot?.catalogVersion
    // P7-02.D E-4: the host's mirror of the persisted pin set. Seeded from the store at startup,
    // updated after every successful toggle, and injected into the overview through the load and
    // refresh events; the lists below derive their pinned-first order from it.
    var pinnedTargets by remember { mutableStateOf(emptySet<EntryPinTarget>()) }
    // P702SPEC-03: bumped after every successful counterparty create/rename so the option
    // projections (which read the directory fresh per query) re-derive.
    var counterpartyVersion by remember { mutableStateOf(0) }
    // A-PERF (S2-2): while the cached snapshot is still loading (catalogVersion == null) the
    // option projections stay the EMPTY placeholder set — the editor simply offers nothing to
    // pick (必填 null 不提交 keeps the entry submit blocked), and the real projections derive
    // once the loaded version lands. This is why these remember blocks never run a catalog read
    // keyed on a null version: the loading window must not trade its placeholder back for the
    // very main-thread catalog read the batch removes.
    val baseExpenseOptions =
        remember(ledger, catalogVersion) {
            if (catalogVersion == null) ManualExpenseOptions(emptyList(), emptyList()) else ledger.probe { it.optionsProvider.queryOptions() } ?: ManualExpenseOptions(emptyList(), emptyList())
        }
    val baseIncomeOptions =
        remember(ledger, catalogVersion) {
            if (catalogVersion == null) ManualIncomeOptions(emptyList(), emptyList()) else ledger.probe { it.incomeOptionsProvider.queryOptions() } ?: ManualIncomeOptions(emptyList(), emptyList())
        }
    val baseTransferOptions =
        remember(ledger, catalogVersion) {
            if (catalogVersion == null) ManualTransferOptions(emptyList(), emptyList()) else ledger.probe { it.transferOptionsProvider.queryOptions() } ?: ManualTransferOptions(emptyList(), emptyList())
        }
    // P702SPEC-13: the lending projection is the only one that reads the counterparty
    // directory, so it must re-query when a create/rename command succeeds.
    val baseLendingOptions =
        remember(ledger, catalogVersion, counterpartyVersion) {
            if (catalogVersion == null) ManualLendingOptions(emptyList(), emptyList(), emptyList()) else ledger.probe { it.lendingOptionsProvider.queryOptions() } ?: ManualLendingOptions(emptyList(), emptyList(), emptyList())
        }
    // E-4: pinned entries first, remaining entries keep the deterministic option order.
    val options =
        remember(baseExpenseOptions, pinnedTargets) {
            ManualExpenseOptions(
                EntryPinOrdering.sortPaymentAccounts(baseExpenseOptions.paymentAccounts, pinnedTargets),
                EntryPinOrdering.sortExpenseCategories(baseExpenseOptions.expenseCategories, pinnedTargets),
            )
        }
    val incomeOptions =
        remember(baseIncomeOptions, pinnedTargets) {
            ManualIncomeOptions(
                EntryPinOrdering.sortPaymentAccounts(baseIncomeOptions.receivingAccounts, pinnedTargets),
                EntryPinOrdering.sortIncomeCategories(baseIncomeOptions.incomeCategories, pinnedTargets),
            )
        }
    val transferOptions =
        remember(baseTransferOptions, pinnedTargets) {
            ManualTransferOptions(
                EntryPinOrdering.sortPaymentAccounts(baseTransferOptions.ownedAssetAccounts, pinnedTargets),
                EntryPinOrdering.sortExpenseCategories(baseTransferOptions.feeCategories, pinnedTargets),
            )
        }
    val lendingOptions =
        remember(baseLendingOptions, pinnedTargets, counterpartyVersion) {
            ManualLendingOptions(
                EntryPinOrdering.sortPaymentAccounts(baseLendingOptions.ownedAssetAccounts, pinnedTargets),
                EntryPinOrdering.sortIncomeCategories(baseLendingOptions.interestCategories, pinnedTargets),
                baseLendingOptions.counterparties,
            )
        }
    var state by remember { mutableStateOf<P503AppState>(P503AppState.Ready()) }
    val latestState = remember { mutableStateOf<P503AppState>(P503AppState.Ready()) }
    // P5-04.3 single-flight marker for the unknown-commit status check (read-only resolve).
    var statusCheckInFlight by remember { mutableStateOf(false) }
    var editDialogOpen by remember { mutableStateOf(false) }
    // D-140 (spec 2.1): 键入文本宿主级提升；null = 未初始化，显示按 draft 派生。
    var hoistedOccurredAtText by remember { mutableStateOf<String?>(null) }
    // D-375 第 11 条: 记一笔的草稿有内容时，返回与「取消」先弹确认；确认框开着时，返回只关它。
    var entryDiscardConfirm by remember { mutableStateOf(false) }
    // P7-02.A E-2 (G-C): the host-held memory of one determinate-success intent for "record
    // again". Captured before submission, consumed by the authoritative refresh; never persisted.
    var retainedIntent by remember { mutableStateOf<RetainedEntryIntent?>(null) }
    // P7-05 (V-19; D-173): the request snapshot the current P7-05 surface committed, captured at its
    // explicit confirm (the `retainedIntent` precedent). The three surfaces keep their fields
    // editable while submitting, so a manual re-check MUST resolve against this retained snapshot
    // rather than a re-derivation from the live draft — otherwise a mutated draft would produce a
    // FALSE SnapshotConflict. Cleared when the surface leaves or a result lands.
    var retainedP705Request by remember { mutableStateOf<RetainedP705Request?>(null) }
    // D-372 batch 4: the route-replacement request frozen at its explicit confirm (the
    // `retainedP705Request` twin, deliberately a SEPARATE slot so neither family can read or clear
    // the other's snapshot). It carries the surface token and the ledger generation captured at
    // confirm; it survives a receipt and a read-back failure and is released only when the surface
    // is left (or replaced by a different instance).
    var retainedRouteReplacementRequest by remember { mutableStateOf<RouteReplacementFrozenRequest?>(null) }
    // D-372 batch 4: the monotonic surface-token mint — one token per explicit open, carried by every
    // asynchronous result of that instance so a stale result never mutates another replacement.
    val routeReplacementSurfaceSequence = remember { RouteReplacementSurfaceSequence() }
    // D-372 batch 4: the monotonic DETAIL-OPEN token. The HOME detail's preview read is asynchronous,
    // so a preview from an earlier open of the SAME transaction (same generation) must not overwrite a
    // newer detail instance; every preview landing must still match the latest open token.
    var routeReplacementDetailToken by remember { mutableStateOf(0L) }
    // D-372 batch 4 (review): the read-epoch mint shared by this surface's overlapping asynchronous
    // reads (options / candidate page / preview refresh). The reducer applies a landing only when it
    // is not older than the newest applied epoch, so "latest request wins" holds even when an older
    // read finishes last. One in-flight guard per read kind drops duplicate flights.
    val routeReplacementReadEpochs = remember { RouteReplacementReadEpochSequence() }
    var routeReplacementOptionsFlight by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var routeReplacementRefreshReadToken by remember { mutableStateOf<Long?>(null) }
    // D-372 batch 4: the manual lost-commit re-check single flight of THIS surface. Deliberately
    // independent of the P7-05 marker (`recheckP705CommitOnce`), so a long correction re-check can
    // never block the replacement surface and a duplicate tap is still dropped. It is a plain
    // volatile slot, not snapshot state: composition never renders it.
    val routeReplacementRecheckFlight = remember { RouteReplacementRecheckFlight() }
    // P7-03.C/D (D-145): host mirrors of the ledger-view read surface. The trend and the sorted
    // flow rows are presentation data refreshed with the unified monthly cycle (frozen trigger
    // set, spec 6.2); the month payload and the SelectMonth domain live in the reducer state.
    var monthlyTrend by remember { mutableStateOf<MonthlyTrend?>(null) }
    // DEF-B (D-268): the HOME flow page state. Kept host-local (not in the reducer) so it survives
    // Back within one host instance; `null` renders the bounded current-state fallback (G1).
    var flowRows by remember { mutableStateOf<FlowRowsView?>(null) }
    var flowFailed by remember { mutableStateOf(false) }
    var flowGeneration by remember { mutableStateOf(0) }
    var resolvedCurrentMonth by remember { mutableStateOf<YearMonth?>(null) }
    // P8-00 b3 (V-5 返回保滚动位): the LIVE list positions of the two secondary-entry lists, held
    // by the screen seam so the sampler is a plain read at click time. The capture itself rides
    // the entry event (synchronous — no async write-back hop exists); the restore is applied by
    // the screen and consumed through ListScrollRestored. A `null` means the list has not
    // composed yet (no position to sample).
    var homeFlowListState by remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
    var accountsListState by remember { mutableStateOf<androidx.compose.foundation.ScrollState?>(null) }
    // P8-01a i3a: the reconciliation queue's own scroll state (returns from the candidate surface to
    // the same row — the accounts-list mechanism, one slot per surface) and the account flow's
    // (F6/V-10: the queue entry samples it and the queue's back restores it).
    var reconciliationQueueListState by remember { mutableStateOf<androidx.compose.foundation.ScrollState?>(null) }
    var accountFlowListState by remember { mutableStateOf<androidx.compose.foundation.ScrollState?>(null) }
    // P8-02 i2a (D7-5): the search result surface is a LazyColumn like the home list, so its sampled
    // position is the LazyListState pair (not the plain-scroll mapping the queue/flow use).
    // P8-06 typed returnTo 批 2: the detail entry samples it synchronously at click time and the
    // returned Search surface consumes the restore slot once (ListScrollRestored).
    var searchListState by remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
    val homeFlowScrollSampler: () -> ListScrollPosition? = {
        homeFlowListState?.let { list -> ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
    }
    val accountsScrollSampler: () -> ListScrollPosition? = {
        accountsListState?.let { scroll -> ListScrollPosition(0, scroll.value) }
    }
    val reconciliationQueueScrollSampler: () -> ListScrollPosition? = {
        reconciliationQueueListState?.let { scroll -> ListScrollPosition(0, scroll.value) }
    }
    val accountFlowScrollSampler: () -> ListScrollPosition? = {
        accountFlowListState?.let { scroll -> ListScrollPosition(0, scroll.value) }
    }
    // P8-06 typed returnTo 批 2: the search result list's sampled position (the LazyListState pair,
    // the home-list mechanism). Sampled synchronously at the row click and carried inside the
    // returned Search surface's own listScroll slot.
    val searchScrollSampler: () -> ListScrollPosition? = {
        searchListState?.let { list -> ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
    }
    val ledgerViewWired = ledger.surfaces.ledgerView
    // P7-07 07.D (D-184; spec section 5): the budget surface wiring probe and the current-name
    // derivations the budget region needs (from the CACHED authoritative snapshot; an unloaded
    // snapshot degrades to the honest stable-id fallback, never an invented name).
    val budgetWired = ledger.surfaces.budget
    // P8-06 batch b (D-343 sections 3.1/3.7): the report read wiring probe. A pure capability
    // check, so the analysis page renders the independent report region only when it can be read.
    val reportWired = ledger.surfaces.p806Report
    val budgetCategoryViews = remember(cachedCatalogSnapshot) { cachedCatalogSnapshot?.categories.orEmpty() }
    val budgetCategoryNames = budgetCategoryViews.associate { it.categoryId to it.name }
    val budgetCategoryParents = budgetCategoryViews.associate { it.categoryId to it.parentId }
    // The 新增分类预算 picker lists the ACTIVE expense categories of the authoritative catalog
    // (a new binding to a deactivated category is the use case's typed rejection, so an
    // inactive one is never offered).
    // P3 fix round: level-1 scopes FIRST, then their level-2 children, each group by name —
    // the same 一级在前 direction the catalog tree and the category region read in.
    val budgetPickerChoices =
        budgetCategoryViews
            .filter { it.kind == com.unifiedledger.domain.CategoryKind.EXPENSE && it.active }
            .sortedWith(compareBy({ it.parentId != null }, { it.name }))
            .map { view -> BudgetCategoryChoice(BudgetScope.Category(view.categoryId), view.name) }
    // P7-04.C: the matrix format of the pick currently in flight. PickedImportFile deliberately
    // carries no format (frozen shape, spec 4.1.1), so the host remembers the launched format and
    // consumes the slot when the picked result arrives (one pick at a time: SAF is single-shot and
    // the desktop chooser is modal).
    var pendingImportFormat by remember { mutableStateOf<ImportFormatId?>(null) }
    // P7-09 09.A fix round (B2; spec section 2.2 line 106 禁止静默丢弃, section 3 line 154 暂缓):
    // the HOST-level fallback hold for surfaces the reducer cannot carry the single pending slot on
    // (a read-only detail, the recycle bin, a restore-confirm quiesce, ...). Without it an arriving
    // request landing on such a surface was absorbed into `setPendingExternalNavigation`'s unchanged
    // return and vanished with no visible Busy. This never widens [P503AppState], so the ~25
    // unrelated state-construction sites stay untouched; the request is surfaced (and rendered) from
    // the host instead. See [hostFallbackHeldNavigation].
    var hostHeldNavigation by remember { mutableStateOf<PendingExternalNavigation?>(null) }
    // ACC-D-SHARE-02: the HOST-level refused-share notice. A refusal has no request and therefore no
    // slot to land in, and it must be visible on EVERY surface — including the read-only detail, the
    // recycle bin and the infrastructure-failure page, where the reducer cannot carry a Busy field
    // (the same reason [hostHeldNavigation] exists). It is transient by design: it dies with the
    // composition/process, and it carries only the display-safe vector.
    var hostShareRejection by remember { mutableStateOf<ShareRejectionReason?>(null) }
    // P7-04.C: the decision-form validation over the shared parse facade (P503DraftValidation
    // pattern; the detail screen renders its one-shot errors).
    val importDecisionValidation = remember(ledger) { P503ImportDecisionValidation(ledger.parseAmount) }
    // D-372 batch 5: the last decision-draft revision this process read or wrote per candidate.
    // It is touched only on the main dispatcher; a stale value becomes a typed RevisionConflict and
    // the save re-reads the current revision once before giving up, so the cache can never force a
    // lost update.
    val importDraftRevisions = remember { mutableMapOf<ImportCandidateId, Long>() }
    // D-372 batch 5: one draft write at a time per process. Serializing by arrival keeps the
    // revision CAS deterministic (a stale expected revision retries once against the current row)
    // and stops two in-flight keystrokes from landing out of order.
    val importDraftSaveMutex = remember { Mutex() }
    // D-372 batch 5: one selection write at a time; the write re-reads the UI's CURRENT choice
    // under the lock, so a rapid second toggle can never be overwritten by the first one landing
    // late.
    val importSelectionSaveMutex = remember { Mutex() }
    // D-372 batch 5: the single-detail epoch. Every detail open increments it, so a result from
    // the first A (epoch 1) can never land on a later A (epoch 3) after A→B→A.
    val currentImportDetailEpoch = remember { mutableStateOf(0) }
    // D-372 batch 5: one explicit "remember mapping" write at a time.
    val importMappingSaveMutex = remember { Mutex() }

    /** The visible held request on the live surface: the reducer's slot, else the host fallback. */
    fun visibleHeldNavigation(): PendingExternalNavigation? = state.pendingExternalNavigationSlot() ?: hostHeldNavigation

    // D-S2-4 (spec §3.6; D-374 section 3.6): the appearance port this composition reads and writes. The
    // three settings' single truth lives here, never in [state] — the settings page reads this same port
    // through `LocalAppearancePreferences`, and the call below is the write half.
    val appearancePreferences = LocalAppearancePreferences.current

    fun dispatch(event: P503UiEvent) {
        // D-S2-4: the three appearance settings are display-only facts whose truth is the port, so every
        // dispatch of one of them is applied there FIRST (the reducer's own guard then returns the state
        // untouched). Nothing else about the state machine changes; a non-settings event costs one
        // predicate and is ignored.
        applyAppearanceSettingsEvent(appearancePreferences, event)
        // Lazy catalog load: entering the accounts/directory surface or the import flow re-runs
        // the single-flight load when the startup one never landed.
        maybeRequestCatalogSnapshotLoadForEvent(
            event = event,
            cachedSnapshot = cachedCatalogSnapshot,
            requestLoad = ::requestCatalogSnapshotLoad,
        )
        // D-140 (spec 2.2): 全新草稿流事件重置 hoisted 文本（枚举表：#1 唯一）。P7-02.D E-2:
        // 再记一笔开启的新编辑流与 StartNewExpense 同列，同样必须重置，否则旧键入文本会覆盖
        // 新的时钟 instant。
        if (
            event is P503UiEvent.StartNewExpense ||
            event is P503UiEvent.StartNewExpensePrefill ||
            event is P503UiEvent.SaveAndRecordAgain
        ) {
            hoistedOccurredAtText = null
        }
        // P7-02.A E-2 lifecycle: the retained intent is cleared once a new intent starts
        // (StartNewExpense / record again / cancel or abandon back into Editing), so a stale
        // intent can never be injected into an unrelated later refresh.
        if (
            event is P503UiEvent.StartNewExpense ||
            event is P503UiEvent.StartNewExpensePrefill ||
            event is P503UiEvent.SaveAndRecordAgain ||
            event is P503UiEvent.Cancel ||
            event is P503UiEvent.AbandonConflict
        ) {
            retainedIntent = null
        }
        // V-19 (D-173) lifecycle: the retained P7-05 request snapshot lives exactly while its
        // surface holds a lost commit (submitting with no result). Keyed on the LANDED state, not
        // the dispatched event: the reducer absorbs events its surface refuses (e.g. another bin
        // row tapped while a lost restore is in flight), and an event-based clear would drop the
        // snapshot of a still-lost commit. A determinate hit or a conflict clears `submitting` and
        // releases it; a LOST commit (Absent/Unavailable) keeps it for the manual re-check.
        //
        // P7-09 09.A fix round (B1/B2): the single-pass tail. `previousHeld`/`nextHeld` are the
        // effective held request BEFORE/AFTER this transition — the reducer's slot OR the host
        // fallback (a surface that cannot carry the slot). B1: the retained share source is released
        // whenever the awaiting-format share leaves the effective hold (keep-current, a consumed
        // format selection, a typed re-share, a replace) — the ONE release point. B2: the fallback is
        // dropped on an explicit clear / an applied retain-replace, and FLUSHED back into the reducer
        // once a routable surface is live with an empty slot (no nested dispatch: one fold pass).
        val previousHeld = visibleHeldNavigation()
        val previousFallback = hostHeldNavigation
        var landed = reducer.reduce(state, event)
        retainedP705Request = retainedP705RequestAfterLanding(retainedP705Request, landed)
        retainedRouteReplacementRequest = retainedRouteReplacementRequestAfterLanding(retainedRouteReplacementRequest, landed)
        when {
            clearsExternalNavigation(event) -> hostHeldNavigation = null
            // The retain/replace actions are absorbed by the reducer on a non-slot surface; the host
            // applies them to its fallback so the §2.2 buttons are never a silent no-op there.
            event === P503UiEvent.ExternalNavigationRetained -> hostHeldNavigation = hostHeldNavigation?.let(::retainPendingExternalNavigation)
            event === P503UiEvent.ExternalNavigationReplaced -> hostHeldNavigation = hostHeldNavigation?.let(::replacePendingExternalNavigation)
        }
        val heldFallback = hostHeldNavigation
        if (heldFallback != null) {
            hostHeldNavigation =
                when {
                    // The reducer's own slot is the single slot: a duplicate fallback is dropped (its
                    // retained share, if different, is released by the seam below).
                    landed.pendingExternalNavigationSlot() != null -> null
                    landed.carriesExternalNavigationSlot() -> {
                        landed = reducer.reduce(landed, P503UiEvent.ExternalNavigationDecisionLanded(ExternalNavigationDecision.Held(heldFallback)))
                        null
                    }
                    else -> heldFallback
                }
        }
        // P7-09 09.B / T11 (spec section 3 line 150 "Retry 成功后重新过导航门"): the STARTUP-WAIT
        // slot's re-entry into the SAME navigation gate. A request held while the runtime was not
        // Ready is CARRIED onto the overview by the initial load but was never re-routed, so a
        // cold-start 记支出/导入 stopped at the Busy strip while the hot path went straight through.
        // The pure seam (startupHeldReRoutingDecision) re-applies the FROZEN table with
        // `existingPending = null`; the runtime facts come from the SAME lease-face observation
        // [onExternalNavigationRequested] uses, so both paths route identically. It returns null when
        // the slot is not a startup-wait slot (a share awaiting its format, or one awaiting the user's
        // retain/replace decision, is never re-routed) or when the conclusion changes nothing, so this
        // cannot churn. Self-terminating: the routed slot is consumed and any other landing leaves a
        // non-STARTUP_NOT_READY reason.
        startupHeldReRoutingDecision(
            state = landed,
            facts =
                ExternalNavigationRuntimeFacts.from(
                    activeGeneration = ledger.activeGenerationForLanding(),
                    switchingRuntime = (landed as? P503AppState.BackupRestore)?.runningConfirm == true,
                ),
            existingPending = landed.pendingExternalNavigationSlot(),
        )?.let { reRouted -> landed = reducer.reduce(landed, P503UiEvent.ExternalNavigationDecisionLanded(reRouted)) }
        // P7-09 09.B / T11 (spec section 3 line 151 "启动失败**不消费**请求"): a failed INITIAL read
        // advances the surface to InfrastructureFailure(READ), which carries NO pending slot, so the
        // `reduceReady` transition DROPS the startup-held request (and the RetryRefresh rebuild does not
        // restore it). This holds it in the EXISTING host fallback instead, so the request stays VISIBLE
        // and is never consumed by the failure; the ordinary flush below returns it to the reducer once a
        // slot surface is live again, where the re-entry above routes it. The seam returns null for every
        // other case (a surface that carries the slot, or a non-startup-wait slot), so it cannot clobber
        // an unrelated hold. `holdExplicitlyCleared` is the `clearsExternalNavigation(event)` decision
        // the `when` above just honoured, passed in so this seam can never UNDO an explicit user clear
        // (保留当前 / 放弃后切换): re-holding there would resurrect the Busy strip the user just
        // dismissed and contradict §2.2/§3 on every non-slot surface.
        startupHeldFallbackAfterLanding(landed, previousHeld, holdExplicitlyCleared = clearsExternalNavigation(event))
            ?.let { preserved -> hostHeldNavigation = preserved }
        val nextHeld = landed.pendingExternalNavigationSlot() ?: hostHeldNavigation
        // Release EVERY retained share source that was held before (the reducer slot OR the dropped
        // fallback) and is NO LONGER held (as `request` OR `displaced`) — the ONE point that
        // guarantees no retained grant outlives its use on any abandon path. NF1: the set difference
        // covers the DISPLACED share too (a second request held for the retain/replace decision).
        val releaseIds =
            releasedShareDeliveryIds(previousHeld, nextHeld) +
                releasedShareDeliveryIds(previousFallback, nextHeld)
        releaseIds.forEach { deliveryId ->
            ledger.shareImportSource?.release(deliveryId)
        }
        state = landed.also { latestState.value = it }
    }
    // ---------------------------------------------------------------- P8-02 i2a search host surface

    /**
     * D7-4 / D7-7: opens the independent search surface from the HOME capsule. The home list position
     * is sampled synchronously at the click (the same sampler the row open uses) and rides the event,
     * so 返回 lands on the same row. Nothing is read here: the surface opens on its guide face and the
     * first read belongs to the explicit submit (D7-6), so opening search never costs a ledger read.
     * The probe gate keeps an unwired root from opening a surface it could never read.
     */
    fun openSearch() {
        if (!ledger.surfaces.search) return
        dispatch(P503UiEvent.OpenSearch(homeFlowScrollSampler()))
    }

    /**
     * D7-7: one bounded search page read, OFF the UI thread and under ONE lease, through the port the
     * composition root bound to the lease scope (`ledger.querySearchPage`). The lease acquisition is
     * the readiness gate — a refused lease lands as the typed SEARCH_UNAVAILABLE, never an empty page
     * (V-7) — and the acquire-time generation is gated on landing, so a result captured under a
     * superseded graph is discarded instead of painted (the P706-A07 rule).
     *
     * [cursor] is the surface's own continuation (`null` = first page). The caller dispatches the
     * request event FIRST, so the token read back here is the one the reducer assigned to THIS read: a
     * read superseded by a newer request, or neutralized by a condition change, can never append.
     */
    fun requestSearchPage(cursor: TagMerchantFilterCursor?) {
        if (!ledger.surfaces.search) return
        val current = latestState.value as? P503AppState.Search ?: return
        val condition = current.toSearchCondition() ?: return
        val requestToken = current.requestToken
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { _, _ ->
                    val useCase = ledger.querySearchPage
                    if (useCase == null) {
                        SearchReadResult.Failed(SearchFailureCode.SEARCH_UNAVAILABLE)
                    } else {
                        useCase.query(ledger.ledgerId, condition, P802_SEARCH_PAGE_SIZE, cursor)
                    }
                }
            val result =
                (outcome as? LeaseOutcome.Completed)
                    ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                    ?.value
                    ?: SearchReadResult.Failed(SearchFailureCode.SEARCH_UNAVAILABLE)
            scope.launch { dispatch(P503UiEvent.SearchPageLanded(requestToken, result)) }
        }
    }

    /** The explicit submit: the pure transition commits the draft, then its first page is read. */
    fun submitSearch() {
        dispatch(P503UiEvent.SubmitSearch)
        requestSearchPage(cursor = null)
    }

    /**
     * The one next-page request (加载更多 and the failure face's 重试 are the same read): the pure
     * single-flight transition, then the continuation it left current. An ABSORBED dispatch (一次一页,
     * or an exhausted failureless keyset) leaves the token untouched and launches nothing, so a
     * duplicate tap can never double-read; a FAILED read keeps its cursor, so its retry re-runs it.
     */
    fun requestSearchNextPage() {
        val before = latestState.value as? P503AppState.Search ?: return
        val cursor = before.nextCursor
        dispatch(P503UiEvent.RequestSearchPage)
        val after = latestState.value as? P503AppState.Search ?: return
        if (after.requestToken == before.requestToken) return
        requestSearchPage(cursor)
    }

    /** D-372 batch 5: the scope the landed overview shows — the opened session, else the whole ledger. */
    fun landedImportReviewScope(): ImportReviewScope =
        (latestState.value as? P503AppState.OverviewEmpty)
            ?.importReview
            ?.currentImportReviewScope()
            ?: ImportReviewScope.All

    /** D-372 batch 5: the landed view's scope epoch, captured with the read it belongs to. */
    fun landedImportReviewEpoch(): Long = (latestState.value as? P503AppState.OverviewEmpty)?.importReview?.sessionScopeEpoch ?: 0L

    /**
     * P7-04.C: reads ONE bounded page of the review list under [reviewScope] and lands it as
     * [P503UiEvent.ImportReviewResult]. P7-06 06.1 (D-176; spec 4.3/4.4): the read runs under a
     * lease; the landing hop discards a result captured under a superseded generation.
     * A-PERF (D-293): the FIRST screen reads ONE page. The whole-list read is what materialized 61k
     * candidates (13 s on device); the paged read keeps the first screen bounded and the cursor
     * drives 加载更多. D-372 batch 5: page one of an open session is the session-scoped read, so the
     * cursor it lands belongs to that session too.
     */
    fun readImportReviewScopeFirstPage(
        reviewScope: ImportReviewScope,
        /** D-376 batch 3A: the HIG OnlyExpenseAndIncome projection (session pages only). */
        onlyExpenseAndIncome: Boolean = false,
    ) {
        if (!ledger.surfaces.importReviewRows) return
        // Captured AFTER the scope transition that started this read: the epoch identifies this
        // visit, so a landing from an earlier visit to the SAME scope (A→B→A) is absorbed.
        val reviewEpoch = landedImportReviewEpoch()
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    facade.queryImportReviewRows?.let { query ->
                        when (reviewScope) {
                            ImportReviewScope.All ->
                                query.queryPage(ledger.ledgerId, IMPORT_REVIEW_PAGE_SIZE, null)
                            is ImportReviewScope.Session ->
                                query.querySessionPage(
                                    ledger.ledgerId,
                                    reviewScope.inputRef,
                                    IMPORT_REVIEW_PAGE_SIZE,
                                    null,
                                    onlyExpenseAndIncome = onlyExpenseAndIncome,
                                )
                        }
                    }
                }
            scope.launch {
                if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val page = (outcome as? LeaseOutcome.Completed)?.value ?: ImportReviewRowsPageResult.Unavailable
                dispatch(
                    when (page) {
                        is ImportReviewRowsPageResult.Page ->
                            P503UiEvent.ImportReviewResult(
                                ImportReviewRowsResult.Rows(page.rows),
                                nextAfterCandidateId = page.nextAfterCandidateId,
                                scope = reviewScope,
                                scopeEpoch = reviewEpoch,
                                totalCount = page.totalCount,
                            )
                        ImportReviewRowsPageResult.Unavailable ->
                            P503UiEvent.ImportReviewResult(
                                ImportReviewRowsResult.Unavailable,
                                scope = reviewScope,
                                scopeEpoch = reviewEpoch,
                            )
                    },
                )
            }
        }
    }

    /**
     * P7-04.C: re-reads the ledger-scoped review list and returns it as
     * [P503UiEvent.ImportReviewResult] (read off the UI thread, dispatched back on the main
     * dispatcher — P704C-SPEC-01/QUAL-02).
     *
     * D-372 batch 5: the read follows the CURRENT scope. With a session open the first page comes
     * from the existing session-scoped query ([QueryImportReviewRows.querySessionPage]) and the
     * landing names that scope, so this refresh can never repopulate a filtered list with the whole
     * ledger's rows.
     */
    fun requestImportReview() {
        // Base behavior (P3-4): an unwired surface returns early and dispatches nothing; the
        // typed Unavailable path is for a runtime refusal, not for a surface the composition
        // never wired (a pure lease-free null check).
        if (!ledger.surfaces.importReviewRows) return
        dispatch(P503UiEvent.RefreshImportReview)
        val overview = latestState.value as? P503AppState.OverviewEmpty
        val onlyExpenseAndIncome =
            overview?.importSurface == true &&
                overview.higImportStage != HigImportStage.ENTRY &&
                overview.importOnlyExpenseAndIncome
        readImportReviewScopeFirstPage(landedImportReviewScope(), onlyExpenseAndIncome = onlyExpenseAndIncome)
    }

    /**
     * D-372 batch 5: reads one page of the management list under the round token the
     * reducer currently holds, so a landing can only ever land in the round that asked for it.
     */
    fun readImportSessionPage(append: Boolean) {
        if (!ledger.surfaces.importSessionManagement) return
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val management = overview.importReview?.sessionManagement ?: return
        val cursor =
            if (append) {
                management.nextAfterInputRef ?: return
            } else {
                ""
            }
        val requestId = management.requestId
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    loadImportSessionPage(facade.importSessionManagement, ledger.ledgerId, IMPORT_SESSION_PAGE_SIZE, cursor)
                }
            scope.launch {
                if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val load = (outcome as? LeaseOutcome.Completed)?.value ?: ImportSessionPageLoad.Unavailable
                dispatch(P503UiEvent.ImportSessionsLanded(requestId, load, append))
            }
        }
    }

    /**
     * D-372 batch 5: the import-session management entry. Opening it starts a read round
     * in the reducer and reads the round's first bounded page; every page comes from the facade's
     * session-management port, so the panel never assembles a session list out of the candidate
     * rows already in memory.
     */
    fun openImportSessionManagement() {
        if (!ledger.surfaces.importSessionManagement) return
        dispatch(P503UiEvent.OpenImportSessionManagement)
        readImportSessionPage(append = false)
    }

    /** D-372 batch 5: closes the panel; an open session filter stays until 切回全部. */
    fun closeImportSessionManagement() {
        dispatch(P503UiEvent.CloseImportSessionManagement)
    }

    /** D-372 batch 5: 刷新会话 — one new round; the rows already read stay until the new page lands. */
    fun refreshImportSessions() {
        if (!ledger.surfaces.importSessionManagement) return
        dispatch(P503UiEvent.RefreshImportSessions)
        readImportSessionPage(append = false)
    }

    /** D-372 batch 5: 加载更多会话 — one more page from the cursor the last landing left. */
    fun requestMoreImportSessions() {
        if (!ledger.surfaces.importSessionManagement) return
        readImportSessionPage(append = true)
    }

    /**
     * D-372 batch 5: reads the opened session's authoritative counts through the
     * session-management port. The landing names the round and the handle, so counts read for one
     * session can never be displayed as another's.
     */
    fun readImportSessionDetail(inputRef: String) {
        if (!ledger.surfaces.importSessionManagement) return
        val management =
            (latestState.value as? P503AppState.OverviewEmpty)
                ?.importReview
                ?.sessionManagement
                ?: return
        val requestId = management.detailRequestId
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    loadImportSessionDetail(facade.importSessionManagement, ledger.ledgerId, inputRef)
                }
            scope.launch {
                if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val load = (outcome as? LeaseOutcome.Completed)?.value ?: ImportSessionDetailLoad.Unavailable
                dispatch(P503UiEvent.ImportSessionDetailLanded(requestId, inputRef, load))
            }
        }
    }

    /**
     * D-372 batch 5: one explicit handle opened. The reducer owns the scope switch (the
     * previous scope's rows, cursor and selection are dropped; nothing arrives pre-checked). The
     * host then reads the new scope's first page through the existing session-scoped query and the
     * opened session's authoritative counts. Both landings carry the scope/handle they were read
     * under, so a page or a count that arrives after another switch is absorbed.
     */
    fun openImportSession(inputRef: String) {
        if (!ledger.surfaces.importSessionManagement) return
        dispatch(P503UiEvent.OpenImportSession(inputRef))
        readImportReviewScopeFirstPage(ImportReviewScope.Session(inputRef))
        readImportSessionDetail(inputRef)
    }

    /** D-372 batch 5: 切回全部 — the one explicit exit from the session filter. */
    fun returnToAllImportSessions() {
        dispatch(P503UiEvent.ReturnToAllImportSessions)
        readImportReviewScopeFirstPage(ImportReviewScope.All)
    }

    /**
     * D-372 batch 5: 重试 on the opened session's counts. Only the counts read is re-run — the list
     * rows were read by a different round and are unaffected by a failed counts read.
     */
    fun retryImportSessionDetail(inputRef: String) {
        readImportSessionDetail(inputRef)
    }

    // ------------------------------------------------- D-372 b5: whole-session undo host surface
    // The undo surface follows the session-management host's own discipline: every read and the one
    // commit run OFF the UI thread under ONE lease, each landing names the generation it was read
    // under (a result captured by a superseded graph is discarded), and the landing hops dispatch
    // back on the composition's main dispatcher. The reducer re-checks the frozen round/scope/epoch;
    // the host additionally re-checks the same frozen request before it dispatches an outcome.
    //
    // Authorization is frozen HERE, at the user's explicit click: one fresh request id and the exact
    // preview member snapshot go into the request, the reducer stores it as the round's pending
    // authorization, and the commit receives that very object. A 重新核对 replays the SAME object —
    // nothing on that path mints an id. The store stamps the audit time inside the commit
    // transaction (the request carries no timestamp), so a client cannot choose it.
    //
    // Kotlin forbids a local function from capturing a local declared later, so the successful
    // undo's effective-surface refresh reaches the host coordinator through this forward slot (the
    // [landingHopCoordinator] precedent below). Assignment happens immediately after the
    // coordinator's construction; a real undo needs a user click, which is always post-wiring, so
    // the slot is never observed null by a genuine landing.
    var undoRefreshCoordinator: P503HostCoordinator? = null

    /**
     * One preview read under the round the reducer just started and under the graph generation the
     * click observed. The read is bound to that intent generation: a lease acquired on another
     * generation refuses to run the read at all, and the landing is dropped unless its generation is
     * the intent one (a preview of another graph's database is never presented here). A refused
     * lease or a throwing read lands as [ImportSessionUndoPreviewLoad.Unavailable] — a failed read
     * is never an empty batch.
     */
    fun readImportSessionUndoPreview(
        inputRef: String,
        intentGeneration: Generation,
    ) {
        if (!ledger.surfaces.importSessionUndo) return
        val undo =
            (latestState.value as? P503AppState.OverviewEmpty)
                ?.importReview
                ?.sessionManagement
                ?.undo
                ?: return
        if (undo.inputRef != inputRef || undo.phase != ImportSessionUndoPhase.PREVIEWING) return
        val requestId = undo.requestId
        val scopeEpoch = undo.scopeEpoch
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, generation ->
                    if (!importSessionUndoGenerationAdmits(intentGeneration, generation)) {
                        // Not the clicked graph: do not read its database (the landing is dropped
                        // below, and the round stays retryable via a fresh click on the new graph).
                        return@leased null
                    }
                    try {
                        facade.importSessionUndoPreview?.execute(ledger.ledgerId, inputRef)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            scope.launch {
                if (outcome is LeaseOutcome.Completed) {
                    if (outcome.generation != intentGeneration) return@launch
                    if (!ledger.isCurrentGeneration(outcome.generation)) return@launch
                }
                val preview = (outcome as? LeaseOutcome.Completed)?.value
                val load =
                    if (preview == null) {
                        ImportSessionUndoPreviewLoad.Unavailable
                    } else {
                        ImportSessionUndoPreviewLoad.Result(preview)
                    }
                dispatch(P503UiEvent.ImportSessionUndoPreviewLanded(requestId, inputRef, scopeEpoch, load))
            }
        }
    }

    /**
     * 删除本次导入: starts one NEW preview round for the opened handle and reads it. Refused while a
     * commit is in flight or its outcome is unknown — a possibly-written batch is rechecked, never
     * re-authorized under a second id.
     */
    fun beginImportSessionUndo(inputRef: String) {
        if (!ledger.surfaces.importSessionUndo) return
        val view = (latestState.value as? P503AppState.OverviewEmpty)?.importReview ?: return
        if (view.openSessionInputRef != inputRef) return
        val management = view.sessionManagement ?: return
        if (management.openedDetailInputRef != inputRef) return
        when (management.undo?.phase) {
            ImportSessionUndoPhase.SUBMITTING, ImportSessionUndoPhase.UNKNOWN -> return
            else -> Unit
        }
        // The click-time graph generation: the preview may only read this graph (a reopened
        // runtime is a different database connection even under the same ledger id).
        val intentGeneration = ledger.activeGenerationForLanding() ?: return
        dispatch(P503UiEvent.RequestImportSessionUndoPreview(inputRef))
        readImportSessionUndoPreview(inputRef, intentGeneration)
    }

    /**
     * After a determinate undo, re-reads the SAME opened session: its authoritative counts and its
     * scoped candidate page. Only run while the view is still filtered to that handle — a user who
     * already left keeps the surface they chose, and both reads carry their own round/scope so a
     * late landing is absorbed instead of clobbering a newer view.
     */
    fun reReadImportSessionUndoScope(inputRef: String) {
        val view = (latestState.value as? P503AppState.OverviewEmpty)?.importReview ?: return
        if (view.openSessionInputRef != inputRef) return
        readImportSessionDetail(inputRef)
        readImportReviewScopeFirstPage(ImportReviewScope.Session(inputRef))
    }

    /**
     * Commits [request] in ONE lease, ONLY on the graph generation the click observed
     * ([intentGeneration]). A lease acquired on another generation (the runtime was reopened between
     * the click and the coroutine) returns [ImportSessionUndoCommitLoad.NotRun] WITHOUT invoking the
     * use case, and its outcome is then dropped at landing because it does not carry the intent
     * generation — a reopened runtime is a different database connection even under the same ledger
     * id, so the frozen request must never void against it.
     *
     * The outcome is either the store's typed result or an honest
     * [ImportSessionUndoCommitLoad.Unknown] (the commit threw); a cancellation is never mapped to
     * Unknown — it is rethrown so the coroutine's structured cancellation keeps working. Before
     * dispatching, the host re-checks that the frozen request is still the round's pending
     * authorization on this handle/epoch; a determinate Created/NoChange then fires the EXISTING
     * effective-surface refresh and re-reads the SAME session, so the scoped list and its filter
     * survive.
     */
    fun runImportSessionUndo(
        request: ImportSessionUndoRequest,
        intentGeneration: Generation,
    ) {
        runImportSessionUndoCommit(
            scope = scope,
            intentGeneration = intentGeneration,
            leased = {
                ledger.leased { facade, generation ->
                    // The whole execute -> load mapping is `importSessionUndoCommitLoad`
                    // (generation refusal / unwired use case -> NotRun, throw -> Unknown, a
                    // cancellation rethrown), so the product rule is pinned by a test instead of
                    // living only inside this thunk.
                    importSessionUndoCommitLoad(
                        generationAdmits = importSessionUndoGenerationAdmits(intentGeneration, generation),
                        execute = facade.importSessionUndoCommit?.let { useCase -> { useCase.execute(request) } },
                    )
                }
            },
            isCurrentGeneration = { generation -> ledger.isCurrentGeneration(generation) },
            land = { load ->
                val state = latestState.value as? P503AppState.OverviewEmpty
                val management = state?.importReview?.sessionManagement
                val undo = management?.undo
                if (
                    state != null &&
                    management != null &&
                    undo != null &&
                    importSessionUndoCommitLandingAdmits(
                        undo,
                        request,
                        management.openedDetailInputRef,
                        state.importReview?.sessionScopeEpoch ?: 0L,
                    )
                ) {
                    dispatch(
                        P503UiEvent.ImportSessionUndoCommitted(
                            requestId = request.requestId.value,
                            inputRef = request.inputRef,
                            scopeEpoch = undo.scopeEpoch,
                            load = load,
                        ),
                    )
                }
            },
            onDetermined = {
                // The write is authoritative even if the user left this session (or closed the
                // panel) while the commit ran, so the EXISTING P7-05 effective-surface seam
                // always fires: detail/flow/monthly/report/widget all follow it and the arm
                // bookkeeping is its own. The scoped import list is then re-read through the
                // SAME session scope — never 切回全部, never a new pick — and both reads no-op
                // when the filter has already moved.
                undoRefreshCoordinator?.onP705EffectiveSurfaceChanged()
                reReadImportSessionUndoScope(request.inputRef)
            },
        )
    }

    /**
     * The ONE explicit confirmation. Gated by [importSessionUndoAuthorizationAllowed] (READY round,
     * the opened handle, a non-empty member set and ZERO blocks) — a blocked or stale round cannot
     * reach the commit. The fresh request id and the exact preview members are frozen NOW; the
     * reducer accepts them only if they still match its READY round, and only once.
     */
    fun confirmImportSessionUndo() {
        if (!ledger.surfaces.importSessionUndo) return
        val state = latestState.value as? P503AppState.OverviewEmpty ?: return
        val management = state.importReview?.sessionManagement ?: return
        val opened = management.openedDetailInputRef ?: return
        val undo = management.undo ?: return
        if (!importSessionUndoAuthorizationAllowed(undo, opened)) return
        val preview = undo.preview as? ImportSessionUndoPreviewResult.Available ?: return
        val requestIdSource = ledger.importSessionUndoRequestIdSource ?: return
        // The click-time graph generation rides the request into the lease: the commit may only run
        // on this graph, and its outcome may only be presented for it.
        val intentGeneration = ledger.activeGenerationForLanding() ?: return
        val request =
            ImportSessionUndoRequest(
                ledgerId = ledger.ledgerId,
                requestId = RequestId(requestIdSource()),
                inputRef = preview.scopeId,
                members = preview.members,
                confirmation = ExplicitManualSave,
            )
        dispatch(P503UiEvent.AuthorizeImportSessionUndo(request))
        // The reducer is the admission gate: run ONLY the authorization it accepted, so an absorbed
        // click (a second tap, a changed round) can never execute a write.
        val frozen =
            (latestState.value as? P503AppState.OverviewEmpty)
                ?.importReview
                ?.sessionManagement
                ?.undo
        if (frozen?.pending?.requestId != request.requestId) return
        runImportSessionUndo(request, intentGeneration)
    }

    /**
     * 重新核对: replays the SAME frozen request after an UNKNOWN outcome. No new id, no new member
     * snapshot; a recheck that never ran therefore stays UNKNOWN with the original pending request
     * instead of allowing a second authorization. Its intent generation is the click's graph, so a
     * replay can never execute against a reopened runtime's database.
     */
    fun recheckImportSessionUndo() {
        if (!ledger.surfaces.importSessionUndo) return
        val undo =
            (latestState.value as? P503AppState.OverviewEmpty)
                ?.importReview
                ?.sessionManagement
                ?.undo
                ?: return
        if (undo.phase != ImportSessionUndoPhase.UNKNOWN) return
        val pending = undo.pending ?: return
        val intentGeneration = ledger.activeGenerationForLanding() ?: return
        dispatch(P503UiEvent.RecheckImportSessionUndo)
        val frozen =
            (latestState.value as? P503AppState.OverviewEmpty)
                ?.importReview
                ?.sessionManagement
                ?.undo
        if (frozen?.phase != ImportSessionUndoPhase.SUBMITTING || frozen.pending != pending) return
        runImportSessionUndo(pending, intentGeneration)
    }

    // P5-04.2: system back only intercepts while the editor flow is on screen and carries the
    // overview snapshot needed to close back to the originating tab. Submitting swallows the
    // back to avoid exiting the process mid-submission; only non-Submitting states dispatch.
    // D-137: while a picker dialog is open, the back channel is additionally disabled, so
    // Esc / system back reaches only the dialog layer and the edit page stays open.
    val modalBackDispatcher = LocalHigModalBackDispatcher.current
    val hasModalBackHandlers = modalBackDispatcher.hasHandlers
    val backEnabled = isBackEnabled(state) || hasModalBackHandlers
    val backGate = (backEnabled && !editDialogOpen) || hasModalBackHandlers
    // D-375 第 11 条: 判定「这次返回要不要先确认」要用 resolvedCurrency，而它必须声明在下面
    // （它读的是函数里后声明的 options），所以沿用 landingHopCoordinator 的「先占槽后赋值」写法：
    // 槽在 resolvedCurrency 下方立即赋值，每次调用都发生在组合完成之后。
    var needsEntryDiscardConfirm: () -> Boolean = { false }
    val designFamily = LocalUiDesignFamily.current
    val onBack: () -> Unit = {
        if (!modalBackDispatcher.dispatchBack()) {
            if (entryDiscardConfirm) {
                // D-375 第 11 条: 确认框开着时，返回只关掉它，不关门后面的页面。
                entryDiscardConfirm = false
            } else if (needsEntryDiscardConfirm()) {
                // D-375 第 11 条: 草稿里有内容，先问一句再走，系统手势不吞掉刚敲的东西。
                entryDiscardConfirm = true
            } else {
                // P5-04.3 double-fire guard: re-check at dispatch time and only dispatch while the
                // state is still Back-legal, so a repeated back (fast double Esc / double system
                // back) is ignored instead of crashing on (OverviewEmpty, Back).
                // P8-01a i3a F10: leaving the evidence-focused reconciliation surface returns to the
                // import review, whose derived 「已用于核对既有分录」 marker must be visible — so the list is
                // re-read on the way back (the 返回 button applies the same rule).
                val returnsToImportReview = (latestState.value as? P503AppState.ReconciliationDetail)?.returnTo is ReconciliationBackTarget.Overview
                if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back)
                if (returnsToImportReview) requestImportReview()
            }
        }
    }
    // D-374 section 3.4 / D-S2-5: the HIG family installs the system predictive-back bridge instead of
    // the platform's plain back handler. The bridge receives the same gate and the same action, plus the
    // two reports the gesture needs — the per-sample progress and the cancellation — which it writes
    // into this composition's one [HigBackProgress] holder, the very value
    // [com.unifiedledger.ui.components.hig.LocalHigBackProgress] publishes to the pushed surfaces. With
    // no bridge (the desktop root and every test) this is the previous `backHandler` call unchanged.
    val backBridge = higBackBridge
    if (backBridge != null) {
        backBridge(
            backGate,
            onBack,
            { progress -> higBackProgress.update(progress) },
            higBackProgress::cancel,
        )
    } else {
        backHandler?.invoke(backGate, onBack)
    }

    // The parse/display currency follows the selected primary account (spec section 4.1);
    // fall back to the facade currency only when no account is selected yet.
    fun resolvedCurrency(draft: TypedEntryDraft): CurrencyUnit =
        when (draft) {
            is IncomeDraft ->
                incomeOptions.receivingAccounts.firstOrNull { it.accountId == draft.receivingAccountId }?.currency ?: ledger.currency
            is ExpenseDraft ->
                options.paymentAccounts.firstOrNull { it.accountId == draft.paymentAccountId }?.currency ?: ledger.currency
            is TransferDraft ->
                transferOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.sourceAccountId }?.currency ?: ledger.currency
            is LendDraft ->
                lendingOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.fundingAccountId }?.currency ?: ledger.currency
            is CollectDraft ->
                lendingOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.destinationAccountId }?.currency ?: ledger.currency
            // P8-03 i2b (D-312; spec section 2.2): a manual refund is same-currency with the
            // ledger (ACCOUNTING_RULES.md:158), so its parse/display currency is the ledger's.
            is RefundReceiptDraft -> ledger.currency
        }

    // D-375 第 11 条: 槽在这一行之后才有意义；它读的是当场的最新状态，所以返回手势与「取消」
    // 共用同一格判断，不会一个看旧值一个看新值。
    needsEntryDiscardConfirm = {
        val now = latestState.value
        now is P503AppState.Editing &&
            higEntryNeedsDiscardConfirm(designFamily, now.draft, resolvedCurrency(now.draft).precision)
    }

    // A-02 FIX-MONTH-1 (D-152): forward wiring slot for the host coordinator below. The
    // coordinator is constructed after this point (its callbacks need ::refresh/::submit/
    // ::checkCommitStatus, which are themselves declared around it), while refresh() must
    // complete trigger (e)'s armed monthly re-request on its landing hop — Kotlin forbids a
    // local function from capturing a local declared later, so the landing hop reads the
    // coordinator through this slot. Assignment happens immediately after the construction;
    // every refresh() actually runs post-wiring (LaunchedEffect / user callbacks), so the slot
    // is never observed null by a real refresh.
    var landingHopCoordinator: P503HostCoordinator? = null

    /**
     * D-376 batch 3A: forward slots for the HIG month read and the post-intake step start. Both
     * are local functions whose bodies need the coordinator/HIG host helpers declared later, so
     * the early call sites ([refresh], the batch finally hop, the intake landing) invoke through
     * these slots instead of a forward local-function reference.
     */
    var readLatestImportMonthSlot: (() -> Unit)? = null
    var startHigImportStepsSlot: ((String, String) -> Unit)? = null
    var applyImportSessionPreviewPrefillSlot: ((String, String) -> Unit)? = null

    /**
     * P8-06 batch b (D-343 section 3.7): the report region's coordinator slot, for the SAME
     * declaration-order reason as [landingHopCoordinator] — the report request functions below are
     * declared before the coordinator is constructed, but every accepted user period must reach the
     * coordinator's retained period (so the post-write re-request and a rebuilt page keep it).
     */
    var reportCoordinator: P503HostCoordinator? = null

    /**
     * Authoritative current-state refresh (the frozen layer-2 refresh chain, spec section 2.3).
     * A-PERF (rework path 1a): the read itself runs OFF the UI thread
     * (`Dispatchers.Default`) behind the single-flight [P503CurrentStateLoadCoordinator], and the
     * result hops back ON the composition's main dispatcher before dispatching
     * (P704C-SPEC-01/QUAL-02 — the nested `scope.launch` hop keeps every reducer event serial on
     * the main thread; `dispatch` is a non-atomic read-modify-write, so a Default-thread dispatch
     * interleaved with user events could drop a transition).
     *
     * Serialization: the coordinator admits one load at a time and every result lands before any
     * coalesced re-run starts, so a late stale result can never overwrite a newer state (S2-3);
     * requests arriving mid-run coalesce into exactly one deferred re-run that observes
     * everything committed in between (the reducer's Created/NoChange/Recovered auto-refresh
     * chain may legitimately trigger several refreshes in quick succession).
     */
    fun refresh() {
        currentStateLoadCoordinator.startLoadOnce {
            val intent = retainedIntent
            scope.launch(Dispatchers.Default) {
                // APQUAL-05: the read is guarded like every other background read of this batch
                // (runImportIntakeStatisticsRefresh/requestCatalogSnapshotLoad) — an unexpected
                // throw maps to the typed RefreshFailed instead of crashing the coroutine scope,
                // and the slot release below is guaranteed by running it in the main-dispatcher
                // hop regardless of the outcome.
                // P7-06 06.1 (D-176; spec 4.3/4.4): the read runs under an operation lease; the
                // acquire-time generation travels to the landing hop, which discards a result
                // captured under a superseded graph (P706-A07).
                val outcome =
                    try {
                        ledger.leased { facade, _ ->
                            queryCurrentStateWithCatalogRepair(
                                query = { facade.queryCurrentState.query() },
                                refreshCatalog = { facade.refreshCatalog() },
                            )
                        }
                    } catch (cancellation: CancellationException) {
                        // 槽位必须释放：取消发生在 landing hop 之前时 loadCompleted 不会执行。
                        currentStateLoadCoordinator.loadCompleted()
                        throw cancellation
                    }
                // Back on the main dispatcher: consume the retained intent and dispatch serially
                // with every other main-thread event (the same consume-on-success semantics as
                // the previous synchronous body — a failed read keeps the intent for the retry).
                scope.launch {
                    if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) {
                        // Stale generation: discard the payload entirely (no dispatch, no intent
                        // consumption), release the slot, and let a coalesced re-run proceed.
                        // P8-06 batch b (D-343 section 3.7): the replaced graph's report period,
                        // payload and unpaid obligation must not migrate to the current one.
                        reportCoordinator?.dropReportLifecycleForGraphSwitch()
                        if (currentStateLoadCoordinator.loadCompleted()) refresh()
                        return@launch
                    }
                    val result = (outcome as? LeaseOutcome.Completed)?.value
                    // P8-06 batch b (D-343 section 3.7): the EXISTING coalescing signal, read once at
                    // the real landing order. A merged re-run is still queued, so this landing is not
                    // the chain's last one — the report arm must not be released by it.
                    val refreshChainContinues = currentStateLoadCoordinator.loadCompleted()
                    when (result) {
                        is LedgerCurrentStateResult.Success -> {
                            // P7-02.A E-2: the intent is consumed only by a successful
                            // authoritative refresh; a failed read keeps it so the READ retry can
                            // still forward it (P3-3).
                            // APQUAL-02: consume only the intent THIS load captured at its
                            // admission point (the pure [consumeRetainedIntentAfterRefresh]
                            // decision) — an intent submitted while the read was in flight
                            // survives for its own refresh.
                            retainedIntent = consumeRetainedIntentAfterRefresh(retainedIntent, intent)
                            // P7-02.D E-4: every refresh that builds a fresh overview carries the
                            // pin mirror so the persisted pins survive success-result and
                            // READ-retry constructions.
                            dispatch(P503UiEvent.RefreshResult(result.state, intent, pinnedTargets))
                            // D-376 batch 3A: every authoritative overview load also refreshes the
                            // latest imported month (a bounded one-row read, no whole-list scan).
                            readLatestImportMonthSlot?.invoke()
                            // A-02 FIX-MONTH-1 (D-152): trigger (e)'s monthly re-request completes
                            // HERE, after the refreshed overview landed (the former synchronous
                            // request beside the refresh read the still-transient result state and
                            // its payload was absorbed, leaving the month card AWAITING). One
                            // unconditional request stamped on the landed month; a coalesced
                            // re-run lands later with the pending flag already consumed. The slot
                            // wiring note lives on [landingHopCoordinator] above.
                            landingHopCoordinator?.consumeMonthlyReRequestAfterRefresh(latestState.value)
                            // P7-07 07.D: the SAME landing hop completes the armed budget
                            // re-request (exactly one, stamped on the landed month).
                            landingHopCoordinator?.consumeBudgetMonthReRequestAfterRefresh(latestState.value)
                        }
                        else -> {
                            dispatch(P503UiEvent.RefreshFailed(inconsistentState = result is LedgerCurrentStateResult.InvalidState))
                            // A-02 FIX-MONTH-1 (D-152): a failed landing requests nothing; the
                            // stale trigger must not be consumed by a later unrelated landing.
                            landingHopCoordinator?.dropMonthlyReRequestAfterFailedRefresh()
                            landingHopCoordinator?.dropBudgetMonthReRequestAfterFailedRefresh()
                        }
                    }
                    // P8-06 batch b (D-343 section 3.7): the report arm is released ONLY by the last
                    // landing of this refresh chain, for the period the user actually read. An earlier
                    // merged landing neither releases nor clears it (the second write's obligation
                    // survives), and a FAILED final landing retains the debt for the RetryRefresh
                    // path instead of dropping it.
                    if (result is LedgerCurrentStateResult.Success) {
                        reportCoordinator?.consumeReportReRequestAfterRefresh(latestState.value, chainComplete = !refreshChainContinues)
                    } else {
                        reportCoordinator?.reportRefreshFailed(chainComplete = !refreshChainContinues)
                    }
                    if (refreshChainContinues) refresh()
                }
            }
        }
    }

    /**
     * P7-03.C/D: one unified monthly cycle for the effective overview month (selection or
     * clock-resolved 本月， R-Q06-2): month card payload, SelectMonth domain, trend and the
     * sorted flow rows, dispatched as one [P503UiEvent.MonthlyActivityResult]. The three reads
     * are folded by [foldMonthlyCycle] (F3): a shortfall in ANY of them surfaces as the same
     * typed failure (InvalidState/Unavailable) — never as a disabled selector or a bare
     * 暂无趋势数据 (R-Q06-4). The host mirrors (trend, flow rows) are replaced only by a fully
     * successful cycle, so the retained-overview failure surface keeps the last successful
     * payload on screen (spec 4.3/C04). Called only on the frozen trigger set (a)-(e) by the
     * coordinator.
     */
    fun requestMonthlyPayload() {
        val overview = latestState.value as? P503AppState.OverviewEmpty
        // D-203 startup trace: the monthly payload read window begins (main thread).
        StartupTrace.emit("read.monthlyPayload begin")
        try {
            val clockMonth = MonthlyBuckets.currentMonth(ledger.ledgerClock)
            resolvedCurrentMonth = clockMonth
            val effectiveMonth = overview?.selectedMonth ?: clockMonth
            // P7-06 06.1 (D-176; spec 4.3(b)): this synchronous main-thread cycle is one
            // operation-lease scope; a non-Ready runtime yields null and the typed Unavailable
            // landing below (never a blocked UI thread).
            val outcome =
                ledger.probe { facade ->
                    val monthlyQuery = facade.queryMonthlyActivity ?: return@probe null
                    val cycle =
                        foldMonthlyCycle(
                            monthResult = monthlyQuery.query(effectiveMonth),
                            selectableMonthsResult = monthlyQuery.selectableMonths(),
                            trendResult = monthlyQuery.trend(effectiveMonth),
                        )
                    val page = if (cycle is MonthlyCycleOutcome.Ready) facade.queryLedgerFlowPage?.firstPage(effectiveMonth) else null
                    val total = if (page is LedgerFlowPageResult.Success) facade.queryLedgerFlowPage?.total(effectiveMonth) else null
                    Triple(cycle, page, total)
                } ?: run {
                    // D-203 startup trace: the runtime was not Ready for the monthly read.
                    StartupTrace.emit("read.monthlyPayload end kind=notReady")
                    return
                }
            when (val cycle = outcome.first) {
                is MonthlyCycleOutcome.Ready -> {
                    // D-203 startup trace: the monthly read completed ready.
                    StartupTrace.emit("read.monthlyPayload end kind=ready")
                    monthlyTrend = cycle.trend
                    // B1: the first page replaces any previous cycle's pages and is scoped to the
                    // effective month. A failed first page marks the flow as failed so the screen
                    // shows an explicit failure + retry instead of falling back to the whole ledger.
                    val page = outcome.second
                    flowFailed = page !is LedgerFlowPageResult.Success
                    flowRows =
                        if (page is LedgerFlowPageResult.Success) {
                            flowGeneration += 1
                            FlowRowsView(
                                rows = page.page.rows,
                                total = (outcome.third as? LedgerFlowTotalResult.Success)?.total ?: page.page.rows.size,
                                nextCursor = page.page.nextCursor,
                                generation = flowGeneration,
                                month = effectiveMonth,
                            )
                        } else {
                            null
                        }
                    dispatch(P503UiEvent.MonthlyActivityResult(ApplicationMonthlyActivityResult.Success(cycle.activity), cycle.selectableMonths))
                }
                is MonthlyCycleOutcome.Failed -> {
                    // D-203 startup trace: the monthly read completed failed.
                    StartupTrace.emit("read.monthlyPayload end kind=failed")
                    flowFailed = true
                    dispatch(P503UiEvent.MonthlyActivityResult(cycle.result, emptyList()))
                }
            }
        } catch (failure: Exception) {
            // D-203 startup trace: the monthly read errored (cause class only).
            StartupTrace.emit("read.monthlyPayload end kind=error causeClass=${failure::class.simpleName}")
            dispatch(P503UiEvent.MonthlyActivityResult(ApplicationMonthlyActivityResult.Unavailable, emptyList()))
        }
    }

    /**
     * DEF-B (D-268): one more HOME flow page. Single-flight through [FlowRowsView.loadingMore];
     * a landing only applies when its generation still matches, so a monthly reload (which
     * replaces the whole list) discards an older page. A failed page keeps the loaded rows and
     * sets the footer's retry state; it never clears the list (R-Q06-4).
     */
    fun requestNextFlowPage() {
        val current = flowRows ?: return
        val cursor = current.nextCursor ?: return
        if (current.loadingMore) return
        val generation = current.generation
        flowRows = current.copy(loadingMore = true, loadFailed = false)
        val month = current.month
        val result =
            try {
                ledger.probe { facade ->
                    facade.queryLedgerFlowPage?.let { query ->
                        if (month != null) query.pageAfter(month, cursor) else query.pageAfter(cursor)
                    }
                }
            } catch (failure: Exception) {
                null
            }
        val latest = flowRows
        if (latest == null || latest.generation != generation) return
        flowRows =
            when (result) {
                is LedgerFlowPageResult.Success ->
                    latest.copy(
                        rows = (latest.rows + result.page.rows).distinctBy { it.transactionId },
                        nextCursor = result.page.nextCursor,
                        loadingMore = false,
                        loadFailed = false,
                    )
                else -> latest.copy(loadingMore = false, loadFailed = true)
            }
    }

    // ---------------------------------------------------------------- P7-07 07.D budget host surface

    /**
     * P7-07 07.D: one budget month request (the coordinator's budget trigger set calls this).
     * ONE bounded read under a lease, folded once per configured scope, dispatched as one
     * [P503UiEvent.BudgetMonthLanded]; the expected catalog version resolves from the session's
     * current authority, so a snapshot-generation mismatch fails typed (ruling B). An unwired
     * surface or a non-Ready runtime requests nothing (no region is rendered either way).
     */
    fun requestBudgetMonthPayload() {
        if (!budgetWired) return
        // P1-2 fix round: every state that CARRIES a preserved overview can receive the
        // landing (the reducer applies BudgetMonthLanded to the carried overview on each of
        // them), so the coordinator's stamped request is never silently dropped behind an
        // open surface. States with no overview to render the region keep the monthly
        // payload's own early-return semantics (mirrored, not changed for monthly).
        val current = latestState.value
        // P3 review round: the carried-overview set has ONE source
        // (P503AppState.carriedBudgetMonthOverview) shared with the reducer.
        val overview = current.carriedBudgetMonthOverview() ?: return
        try {
            val clockMonth = MonthlyBuckets.currentMonth(ledger.ledgerClock)
            resolvedCurrentMonth = clockMonth
            val effectiveMonth = overview.selectedMonth ?: clockMonth
            val landed =
                ledger.probe { facade ->
                    val query = facade.queryBudgetMonth ?: return@probe null
                    // P3 fix round: an unresolvable expected catalog version is an explicit
                    // typed Unavailable landing (fail-closed, visible), never a silent skip
                    // that would leave the coordinator's stamped request unanswered.
                    val expected = facade.budgetExpectedCatalogVersion() ?: return@probe BudgetMonthViewResult.Unavailable
                    query.queryView(ledger.ledgerId, effectiveMonth, expected)
                }
            if (landed != null) dispatch(P503UiEvent.BudgetMonthLanded(landed))
        } catch (failure: Exception) {
            dispatch(P503UiEvent.BudgetMonthLanded(BudgetMonthViewResult.Unavailable))
        }
    }

    /**
     * P7-07 07.D: opens the config surface for one scope of the effective month. The scope's
     * current authority is resolved HERE (under a lease, the single-target revision lookup),
     * so the event carries revision/closed/limit and the reducer never reads the facade.
     */
    fun openBudgetConfig(scope: BudgetScope) {
        if (!budgetWired) return
        val current = latestState.value as? P503AppState.OverviewEmpty ?: return
        val month = current.selectedMonth ?: resolvedCurrentMonth ?: return
        val target =
            BudgetTarget(
                ledgerId = ledger.ledgerId,
                monthKey = budgetMonthKey(month),
                currency = BUDGET_CONFIGURED_CURRENCY,
                scopeKey = budgetScopeKey(scope),
                scopeCategoryId = (scope as? BudgetScope.Category)?.categoryId,
            )
        val authority = ledger.probe { facade -> facade.budgetAuthorityReader?.load(target) }
        dispatch(
            P503UiEvent.OpenBudgetConfig(
                scope = scope,
                month = month,
                revision = authority?.revision ?: 0L,
                closed = authority != null && authority.revision > 0L && authority.limitMinorUnits == null,
                limitMinorUnits = authority?.limitMinorUnits,
            ),
        )
    }

    /**
     * P7-07 07.D: runs the 07.B commit off the UI thread inside ONE operation lease; the
     * captured generation gates the landing hop (the commitTransactionCorrection shape). The
     * store maps its own constraint/claim failures to typed results; an exception ESCAPING
     * that boundary is an infrastructure failure and lands as the explicit 结果未知 state
     * ([P503UiEvent.BudgetCommitUnknownLanded]) — never silence, never a fabricated typed
     * result, and a cancellation is RETHROWN (取消 is not 结果未知). A determinate success
     * changed the budget observation surface with zero transaction effect, so the coordinator
     * re-requests the budget month directly (no authoritative refresh rides it).
     */
    fun runBudgetCommit(plan: BudgetCommitPlan) {
        scope.launch(Dispatchers.Default) {
            // P3 fix round: an exception escaping the 07.B boundary lands as the explicit
            // 结果未知 state (see BudgetCommitUnknownLanded) — the store maps its own
            // constraint/claim failures to typed results, so an escape is an infrastructure
            // failure and must claim neither success nor a typed rejection. A re-attempt is
            // CAS-safe (a landed first commit returns the typed revision conflict).
            val outcome =
                ledger.leased { facade, _ ->
                    try {
                        val save = facade.saveBudgetConfiguration!!
                        if (plan.close) {
                            save.close(ledger.ledgerId, plan.month, plan.scope, plan.expectedRevision)
                        } else {
                            save.setLimit(ledger.ledgerId, plan.month, plan.scope, requireNotNull(plan.limitMinorUnits), plan.expectedRevision)
                        }
                    } catch (failure: kotlinx.coroutines.CancellationException) {
                        // P3 review round: a cancelled lease block is NOT an unknown outcome —
                        // rethrow so structured cancellation keeps its semantics.
                        throw failure
                    } catch (failure: Exception) {
                        null
                    }
                }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val result = outcome.value
                if (result == null) {
                    dispatch(P503UiEvent.BudgetCommitUnknownLanded)
                    return@launch
                }
                dispatch(P503UiEvent.BudgetConfigResultLanded(result))
                if (result is BudgetCommandResult.Accepted || result is BudgetCommandResult.NoChange) {
                    // The forward-wiring slot (the A-02 FIX-MONTH-1 precedent): the coordinator
                    // is constructed later in the composition, so the landing hop reads it here.
                    landingHopCoordinator?.onBudgetConfigCommitted(latestState.value)
                }
            }
        }
    }

    /**
     * P7-07 07.D: the explicit save confirm. The draft is gated BEFORE the reducer marks
     * submitting (the P704C-QUAL-04 call-site precedent): an invalid draft never strands the
     * surface — the confirm affordance is already disabled, and this host guard is the second
     * line. The whole decision runs inside [dispatchCurrentP503Action]'s instance guard, so a
     * stale render can neither commit nor disturb an in-flight one. The 07.B commit mints its
     * own request id (claim-first replay identity), so unlike the correction flow the host
     * does not mint one here.
     */
    fun confirmBudgetLimit(current: P503AppState.BudgetConfig) {
        if (!budgetWired) return
        if (budgetLimitDraft(current.limitText, ledger.currency) !is BudgetLimitDraft.Valid) return
        var plan: BudgetCommitPlan? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                val draft = budgetLimitDraft(current.limitText, ledger.currency)
                if (draft is BudgetLimitDraft.Valid) {
                    plan =
                        BudgetCommitPlan(
                            scope = current.scope,
                            month = current.month,
                            limitMinorUnits = draft.minorUnits,
                            expectedRevision = current.revision,
                            close = false,
                        )
                }
                P503UiEvent.ConfirmBudgetLimit
            },
            ::dispatch,
        ) {
            plan?.let(::runBudgetCommit)
        }
    }

    /** P7-07 07.D: the explicit close-monitoring confirm (the same run/landing discipline). */
    fun confirmBudgetClose(current: P503AppState.BudgetConfig) {
        if (!budgetWired) return
        var plan: BudgetCommitPlan? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                plan =
                    BudgetCommitPlan(
                        scope = current.scope,
                        month = current.month,
                        limitMinorUnits = null,
                        expectedRevision = current.revision,
                        close = true,
                    )
                P503UiEvent.ConfirmBudgetClose
            },
            ::dispatch,
        ) {
            plan?.let(::runBudgetCommit)
        }
    }

    /**
     * D-372 batch 4: the HOME-entered detail's READ-ONLY route-replacement preview plus the transfer
     * target options, read OFF the UI thread (the reviewer's ruling: the click handler keeps only the
     * long-standing synchronous detail/history read) and landed only when the transaction id AND the
     * generation captured for the read still match the open HOME detail. A late read for another
     * transaction, a secondary detail, a closed page or a superseded graph is discarded whole.
     */
    fun requestRouteReplacementPreview(
        transactionId: TransactionId,
        detailGeneration: Generation,
        detailToken: Long,
    ) {
        if (!ledger.surfaces.importRouteReplacementPreview) return
        scope.launch(Dispatchers.Default) {
            // Acquire-first, and REQUIRED to run on the very generation the synchronous detail read
            // used: if the graph is switched between the detail read and this read, the block answers
            // null and the preview is rejected — a graph-A detail is never paired with a graph-B
            // preview. The landing then re-checks that the generation is still current.
            val outcome =
                ledger.leasedCurrentGraphRead { facade, generation ->
                    if (generation != detailGeneration) {
                        null
                    } else {
                        readRouteReplacementPreview(facade, transactionId)
                    }
                }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed) return@launch
                val preview = outcome.value ?: return@launch
                if (!routeReplacementPreviewReadAccepted(detailGeneration, outcome.generation, ledger.isCurrentGeneration(outcome.generation))) {
                    return@launch
                }
                // Still the SAME detail instance: a delayed preview from a previous open of this very
                // transaction (same graph) must never overwrite the newer detail.
                if (detailToken != routeReplacementDetailToken) return@launch
                val current = latestState.value as? P503AppState.TransactionDetail ?: return@launch
                if (current.transactionId != transactionId || current.returnTo != null) return@launch
                dispatch(
                    P503UiEvent.RouteReplacementPreviewLanded(
                        transactionId = transactionId,
                        preview = preview,
                        // The target options are NOT read here: they are fetched only when the user
                        // opens the transfer surface.
                        targetOptions = RouteReplacementTargetOptions.Unavailable,
                        graphGeneration = outcome.generation,
                    ),
                )
            }
        }
    }

    /**
     * P7-03.C: opens the read-only detail with the host-resolved typed payload (C03).
     * P8-00 b3 (V-5 返回保滚动位): [homeFlowScroll] is the HOME list position the screen sampled
     * synchronously at click time — it rides the event, so no async write-back hop exists and a
     * late/stale write-back is impossible by construction. P8-00 b3 (V-6): the SAME lease reads
     * the financial version history (the annotation-history twin; a null read renders no block,
     * never a fabricated chain).
     * P8-06 typed returnTo 批 1 (D-360 Q1/D-361) and 批 2: [returnTo] is the typed return target —
     * `null` (the HOME entry) keeps today's behavior byte-identical;
     * `TransactionDetailReturnTo.AccountsFlow(carriedFlow)` (the account-flow entry) and
     * `TransactionDetailReturnTo.Search(carriedSearch)` (the search-result entry) carry the sampled
     * surface whole, so close returns the same surface with pages/count/scroll preserved.
     *
     * D-372 batch 4 — TWO same-generation leases are deliberate: the detail payload (+histories) is
     * read synchronously under one acquire-first lease, and the route-replacement preview/options
     * under a SECOND acquire-first lease OFF the UI thread. Same-generation equality is REQUIRED
     * ([routeReplacementPreviewReadAccepted]), so the two reads provably describe one graph; the
     * single-lease alternative was rejected because the frozen `SelectTransaction` payload cannot
     * carry a preview and the preview must never run on the click handler (A-PERF). A generation
     * switch between the two reads is rejected, not reconciled.
     */
    fun selectTransaction(
        transactionId: TransactionId,
        homeFlowScroll: ListScrollPosition? = null,
        returnTo: TransactionDetailReturnTo? = null,
    ) {
        // P7-06 06.1 (spec 4.3(b)): the synchronous detail read runs under an operation lease.
        // P7-08 08.D (spec section 3.5): the SAME lease reads the annotation history (the R-222-8
        // read-discipline — no facade read outside a lease); a null (unwired/unreadable) renders no
        // history block, an empty list is the honest "never annotated".
        // D-372 batch 4: the READ-ONLY route-replacement preview is NOT read here — it runs off the
        // UI thread in [requestRouteReplacementPreview] and is bound to THIS detail read's generation.
        // The detail read itself is acquire-first, so the generation it reports is the graph the
        // facade it used actually belongs to (no facade-before-lease mismatch).
        val outcome =
            ledger.leasedCurrentGraphRead { facade, _ ->
                readTransactionDetail(
                    facade = facade,
                    transactionId = transactionId,
                    includeRouteReplacementPreview = false,
                )
            }
        if (outcome !is LeaseOutcome.Completed) return
        val read = outcome.value ?: return
        val detailGeneration = outcome.generation
        // ONE detail-open token per HOME open: a delayed preview from a previous open of the same
        // transaction (same generation) must not overwrite the newer detail.
        val detailToken =
            if (returnTo == null) {
                routeReplacementDetailToken += 1L
                routeReplacementDetailToken
            } else {
                routeReplacementDetailToken
            }
        dispatch(P503UiEvent.SelectTransaction(transactionId, read.detail, homeFlowScroll, returnTo))
        if (read.detail is TransactionDetailResult.Success) {
            read.annotationHistory?.let { history -> dispatch(P503UiEvent.TransactionAnnotationHistoryLanded(transactionId, history)) }
            read.versionHistory?.let { versions -> dispatch(P503UiEvent.TransactionVersionHistoryLanded(transactionId, versions)) }
            // The HOME entry's preview is read afterwards, on a background thread, on EXACTLY this
            // detail generation; a secondary read-only detail never reads it at all.
            if (returnTo == null) requestRouteReplacementPreview(transactionId, detailGeneration, detailToken)
        }
    }

    // ---------------------------------------------------------------- P8-00 b3 account-flow host surface (V-5)

    /**
     * P8-06 batch b (D-343 sections 1.3/3.2.2): the account reads run through the
     * owner's acquire-first lease order ([LedgerLeaseScope.leasedAccountRead]) — the existing
     * generic `leased`/`probe` callers keep their own order untouched.
     */
    val accountReadLease = remember(ledger) { LeaseScopeAccountReadSeam(ledger) }

    /**
     * P8-06 batch b (D-343 section 3.7): the monotonic request-token sequence behind [accountReadLease].
     * It outlives the surface state, so a close + same-account reopen can never reuse a token a
     * previous open's in-flight read is still carrying.
     */
    val accountFlowRequestSequence = remember(ledger) { P806AccountRequestSequence() }

    /**
     * P8-06 batch b (D-343 section 3.7): one account-page read (first page, 加载更多, or the
     * explicit retry). The host's monotonic sequence assigns the request token and the reducer
     * stores it synchronously; the identity captured here binds that token, the account, the ledger
     * and the cursor this read continues from. The read runs under the acquire-first lease and
     * lands with the CURRENT generation and catalog version captured on the main thread — the
     * landing decision compares them against the read's own capture, so a superseded read never
     * touches a newer request (and a token from a closed surface can never match a reopened one).
     */
    fun requestAccountFlowMorePage() {
        val current = latestState.value as? P503AppState.AccountFlow ?: return
        if (current.rowsLoading) return
        // The walk ended and nothing failed: nothing more to request (the reducer absorbs the
        // event too; skipping the dispatch keeps the read off). A failure's retry and the
        // not-loaded first page are both requests.
        if (!current.hasMorePages && current.totalCount != null && current.failure == null) return
        val requestToken = accountFlowRequestSequence.next()
        dispatch(
            P503UiEvent.RequestAccountFlowMorePage(
                requestToken = requestToken,
                currentGeneration = ledger.activeGenerationForLanding(),
                currentCatalogVersion = ledger.currentCatalogVersion,
            ),
        )
        val requesting = latestState.value as? P503AppState.AccountFlow ?: return
        if (!requesting.rowsLoading || requesting.pageRequestToken != requestToken) return
        // The reducer drops the cursor when the page set's provenance no longer matches, so this
        // read can never send an old cursor into a new catalog/generation.
        val cursor = requesting.nextCursor
        val request =
            P806AccountRequestIdentity(
                token = requestToken,
                ledgerId = requesting.overview.state.ledgerId,
                accountId = requesting.accountId,
                cursor = cursor,
                pageSetGeneration = if (cursor == null) null else requesting.loadedGeneration,
                pageSetCatalogVersion = if (cursor == null) null else requesting.loadedCatalogVersion,
            )
        scope.launch(Dispatchers.Default) {
            val read = readP806AccountPage(accountReadLease, request)
            scope.launch {
                dispatch(
                    P503UiEvent.AccountFlowPageLanded(
                        read = read,
                        currentGeneration = ledger.activeGenerationForLanding(),
                        currentCatalogVersion = ledger.currentCatalogVersion,
                    ),
                )
            }
        }
    }

    /**
     * P8-00 b3 (V-5); P8-06 batch b read source: opens the read-only account-flow page from an
     * asset-screen account row. The header is projected by the SAME rule the asset row renders
     * ([p806AccountFlowHeader]: balance row wins, a never-posted account falls back to its declared
     * display currency and the row's 0 display amount) — the account is reachable whenever its
     * asset row is, even with no balance row. The first account page is then requested as one
     * background P806 snapshot ([requestAccountFlowMorePage]), so the unindexed account scan never
     * runs in the click handler. The sampled [originListScroll] rides the event (the
     * scroll-restoration mechanism). The entry itself is gated on the P806 account capability probe
     * at the call site, so no dead entry renders.
     */
    fun selectAccountFlow(
        accountId: AccountId,
        originListScroll: ListScrollPosition? = null,
    ) {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val header =
            p806AccountFlowHeader(
                accountId = accountId,
                accountNames = overview.state.accountNames,
                accounts = overview.catalogSnapshot?.manageableAccounts.orEmpty(),
                balances = overview.state.balances,
            ) ?: return
        dispatch(
            P503UiEvent.SelectAccountFlow(
                accountId = accountId,
                balanceLine = header.balanceLine,
                balanceMinorUnits = header.displayMinorUnits,
                balanceCurrency = header.currency,
                originListScroll = originListScroll,
            ),
        )
        // One background P806 account snapshot for the first page: the request token is assigned
        // here, the read runs off the UI thread and lands through the identity gate.
        requestAccountFlowMorePage()
    }

    // ------------------------------------------------ P8-06 batch b analysis report region host surface

    /**
     * P8-06 batch b (D-343 section 3.7): the report reads run through the owner's acquire-first
     * lease order ([LedgerLeaseScope.leasedReportRead]) — the existing generic `leased`/`probe`
     * callers keep their own order untouched.
     */
    val reportReadLease = remember(ledger) { LeaseScopeReportReadSeam(ledger) }

    /**
     * P8-06 batch b: the monotonic report request-token sequence. It lives with the composition, so
     * a refreshed overview (which seeds a fresh slot) still hands out tokens newer than any read the
     * previous slot issued.
     */
    val reportRequestSequence = remember(ledger) { P806ReportRequestSequence() }

    /**
     * P8-06 batch b (D-343 section 3.7): the host's ONE last-ready report slot. A page rebuilt by an
     * authoritative refresh or a write round trip starts without a slot; this memory re-seeds the
     * last landed payload and its anchored period as EXPLICITLY OLD context (never as the current
     * result), and answers `null` across a generation change. The reducer state stays the one live
     * source — this is a seeding input only, never a display source.
     */
    val reportSlotMemory = remember(ledger) { P806ReportSlotMemory() }

    /**
     * P8-06 batch b (D-343 section 3.7): starts one report read — the initial load, the user's five
     * period choices, the explicit retry and the post-write re-request all end here. The token is
     * assigned here and the reducer stores it synchronously; the identity then binds the token, the
     * ledger, the period definition the reducer accepted AND the payload context the slot holds at
     * this launch (the applied ordered currency axis and each currency's row). The read runs OFF the
     * UI thread through
     * the acquire-first lease and lands with the CURRENT generation and catalog version captured on
     * the main thread, so a superseded read never touches a newer request. The landing hop records
     * the landed slot for the next rebuild and tells the coordinator what is now READY.
     */
    fun launchReportRead(requestToken: Long) {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val slot = overview.reportRegion ?: return
        if (!slot.loading || slot.requestToken != requestToken) return
        val request = p806ReportRequestIdentity(token = requestToken, ledgerId = overview.state.ledgerId, slot = slot)
        scope.launch(Dispatchers.Default) {
            val read = readP806Report(reportReadLease, request, ledger.ledgerClock)
            scope.launch {
                dispatch(
                    P503UiEvent.ReportPeriodResult(
                        read = read,
                        currentGeneration = ledger.activeGenerationForLanding(),
                        currentCatalogVersion = ledger.currentCatalogVersion,
                    ),
                )
                reportSlotMemory.record(latestState.value)
                reportCoordinator?.reportLanded(latestState.value)
            }
        }
    }

    /**
     * P8-06 batch b (D-343 section 3.7): the report region's opening + request seam, bound to this
     * composition's effects (the dispatch hop and the background read). It is the SAME
     * [openAndStartReportRead] the JVM tests drive against the production reducer, memory and
     * coordinator: on a wired page without a slot it opens one with the remembered success (current
     * result or the same graph's labelled history), then mints the next token and requests the read;
     * only the reducer-accepted read is reported and launched.
     */
    fun requestReport(
        period: P806Period?,
        explicit: Boolean,
    ) {
        openAndStartReportRead(
            current = latestState.value,
            wired = reportWired,
            period = period,
            explicit = explicit,
            memory = reportSlotMemory,
            sequence = reportRequestSequence,
            coordinator = reportCoordinator,
            currentGeneration = ledger.activeGenerationForLanding(),
            currentCatalogVersion = ledger.currentCatalogVersion,
            dispatch = { event ->
                dispatch(event)
                latestState.value
            },
            launchRead = ::launchReportRead,
        )
    }

    /** P8-06 batch b: one report request for [period]; the reducer owns the single-flight decision. */
    fun requestReportPeriod(period: P806Period) {
        requestReport(period = period, explicit = false)
    }

    /**
     * P8-06 batch b (D-343 section 3.7): the EXPLICIT post-write re-read of the last READY period.
     * It goes through [P503UiEvent.RetryReportPeriod] with the period named, so the refreshed page's
     * same-period dedup can never swallow it, and the old payload stays visible, labelled as old.
     */
    fun refreshReportPeriodAfterWrite(period: P806Period) {
        requestReport(period = period, explicit = true)
    }

    /** P8-06 batch b: the failure face's explicit retry — one read of the CURRENT period. */
    fun retryReportPeriod() {
        requestReport(period = null, explicit = true)
    }

    // ------------------------------------------------ P8-06 batch 3 report drilldown host surface

    /**
     * P8-06 batch 3 (D-362 1/2; spec section 3.7): the analysis page's scroll state, hoisted so the
     * full-screen drilldown round trip loses neither the analysis page's position nor (on a READ
     * failure) the retained page's position. Both [P503AnalysisScreen] call sites receive this ONE
     * state.
     */
    val analysisScrollState = rememberScrollState()

    /** Whether this graph wires the P806 drilldown read (a pure probe, so no dead entry renders). */
    val drilldownWired = ledger.surfaces.p806Drilldown

    /**
     * P8-06 batch 3: the drilldown reads run through the owner's acquire-first lease order
     * ([LedgerLeaseScope.leasedReportRead], the report seam's order).
     */
    val drilldownLease = remember(ledger) { LeaseScopeDrilldownSeam(ledger) }

    /**
     * P8-06 batch 3: the monotonic drilldown request-token sequence. It outlives the surface state,
     * so a close + reopen hands out tokens newer than any read the previous open still carries.
     */
    val drilldownRequestSequence = remember(ledger) { P806DrilldownRequestSequence() }

    /**
     * P8-06 batch 3: starts one drilldown page read — the first page, 加载更多, the explicit retry
     * and the host's stale-provenance first-page re-read all end here. The token is assigned here and
     * the reducer stores it synchronously; the identity then binds the token, the ledger, the typed
     * target and the cursor (plus the page set's provenance for a continuation). The read runs OFF
     * the UI thread through the acquire-first lease and lands with the CURRENT generation/catalog
     * version captured on the main thread.
     */
    fun startReportDrilldownRead() {
        if (latestState.value !is P503AppState.ReportDrilldown) return
        val requestToken = drilldownRequestSequence.next()
        dispatch(P503UiEvent.RequestReportDrilldownPage(requestToken))
        val requesting = latestState.value as? P503AppState.ReportDrilldown ?: return
        if (!requesting.rowsLoading || requesting.pageRequestToken != requestToken) return
        val cursor = requesting.nextCursor
        val request =
            P806DrilldownRequestIdentity(
                token = requestToken,
                ledgerId = requesting.overview.state.ledgerId,
                target = requesting.target,
                cursor = cursor,
                pageSetGeneration = if (cursor == null) null else requesting.loadedGeneration,
                pageSetCatalogVersion = if (cursor == null) null else requesting.loadedCatalogVersion,
            )
        scope.launch(Dispatchers.Default) {
            val read = drilldownLease.read(request)
            scope.launch {
                dispatch(
                    P503UiEvent.ReportDrilldownPageLanded(
                        read = read,
                        currentGeneration = ledger.activeGenerationForLanding(),
                        currentCatalogVersion = ledger.currentCatalogVersion,
                    ),
                )
                // A continuation whose page-set provenance no longer matched never sent its old
                // cursor: the reducer kept the rows and left the request in flight with no cursor,
                // and the host re-reads the FIRST page with a new token (which replaces the set).
                val after = latestState.value as? P503AppState.ReportDrilldown
                if (read is P806DrilldownPageRead.StaleProvenance &&
                    read.request.cursor != null &&
                    after != null &&
                    after.rowsLoading &&
                    after.nextCursor == null &&
                    after.pageRequestToken == read.request.token
                ) {
                    startReportDrilldownRead()
                }
            }
        }
    }

    /** The user-intent drilldown page request: first page, 加载更多, or the explicit retry. */
    fun requestReportDrilldownPage() {
        val current = latestState.value as? P503AppState.ReportDrilldown ?: return
        // 单飞: a request already in flight is not re-issued from this entry (the footer hides the
        // affordance). The stale-provenance re-read goes through startReportDrilldownRead directly.
        if (current.rowsLoading) return
        // The walk ended and nothing failed: nothing more to request.
        if (!current.hasMorePages && current.totalCount != null && current.failure == null) return
        startReportDrilldownRead()
    }

    /** Opens the period drilldown (「本期全部明细」) for the report region's current window. */
    fun openPeriodReportDrilldown() {
        if (!drilldownWired) return
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val target = p806DrilldownPeriodTarget(overview.reportRegion) ?: return
        dispatch(P503UiEvent.OpenReportDrilldown(target))
        startReportDrilldownRead()
    }

    /** Opens one category drilldown (a level-1 「全部明细」 or a level-2 row's own entry). */
    fun openCategoryReportDrilldown(
        categoryId: CategoryId,
        categoryName: String,
    ) {
        if (!drilldownWired) return
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val target = p806DrilldownCategoryTarget(overview.reportRegion, categoryId, categoryName) ?: return
        dispatch(P503UiEvent.OpenReportDrilldown(target))
        startReportDrilldownRead()
    }

    // ------------------------------------------------ P8-06 batch 4 monthly calendar host surface

    /** Whether this graph wires the P806 calendar read (a pure probe, so no dead entry renders). */
    val calendarWired = ledger.surfaces.p806Calendar

    /** The calendar reads run through the same acquire-first lease order as the report reads. */
    val calendarLease = remember(ledger) { LeaseScopeCalendarSeam(ledger) }

    /**
     * The monotonic calendar request-token sequence. It outlives the surface state, so a close +
     * reopen (even the same month) hands out tokens newer than any read the previous open carries.
     */
    val calendarRequestSequence = remember(ledger) { P806CalendarRequestSequence() }

    /**
     * Starts one calendar-month read for the surface's CURRENT cursor. The token is assigned here
     * and the reducer stores it synchronously; the identity then binds the token, the ledger and the
     * calendar's own YearMonth. The read runs OFF the UI thread through the acquire-first lease and
     * lands with the CURRENT generation/catalog version captured on the main thread.
     */
    fun startCalendarRead() {
        val current = latestState.value as? P503AppState.Calendar ?: return
        val requestToken = calendarRequestSequence.next()
        dispatch(P503UiEvent.RequestCalendarMonth(requestToken))
        val requesting = latestState.value as? P503AppState.Calendar ?: return
        if (!requesting.loading || requesting.requestToken != requestToken) return
        val request =
            P806CalendarRequestIdentity(
                token = requestToken,
                ledgerId = requesting.overview.state.ledgerId,
                month = requesting.month,
            )
        scope.launch(Dispatchers.Default) {
            val read = calendarLease.read(request)
            scope.launch {
                dispatch(
                    P503UiEvent.CalendarMonthLanded(
                        read = read,
                        currentGeneration = ledger.activeGenerationForLanding(),
                        currentCatalogVersion = ledger.currentCatalogVersion,
                    ),
                )
            }
        }
    }

    /**
     * Opens the monthly calendar at the host-resolved initial month
     * (`overview.selectedMonth ?: resolvedCurrentMonth`) when [p806CalendarEntryAvailable] holds.
     * The callback is offered under the same predicate, so an unresolved month never shows an entry
     * that cannot open, and no guessed month is ever opened. The calendar's cursor starts at that
     * month and is never written back to the overview.
     */
    fun openCalendar() {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        if (!p806CalendarEntryAvailable(calendarWired, overview.selectedMonth, resolvedCurrentMonth)) return
        val month = p806CalendarInitialMonth(overview.selectedMonth, resolvedCurrentMonth) ?: return
        dispatch(P503UiEvent.OpenCalendar(month))
        startCalendarRead()
    }

    /** Moves ONLY the calendar's own month cursor, then reads that month. */
    fun shiftCalendarMonth(offset: Int) {
        val current = latestState.value as? P503AppState.Calendar ?: return
        val month = p806CalendarShiftedMonth(current.month, offset)
        dispatch(P503UiEvent.SelectCalendarMonth(month))
        startCalendarRead()
    }

    /**
     * Opens the shared detail page for [day] with that day's OWN window (no UI day-boundary math)
     * and carries the whole calendar as the return target, so close restores the same month,
     * payload and sampled scroll with no re-read.
     */
    fun openCalendarDay(
        day: P806CalendarDayView,
        sampledScroll: ListScrollPosition?,
    ) {
        if (!drilldownWired) return
        if (latestState.value !is P503AppState.Calendar) return
        dispatch(
            P503UiEvent.OpenReportDrilldown(
                target = ReportDrilldownTarget.Day(window = day.window, date = day.date),
                originCalendarScroll = sampledScroll,
            ),
        )
        startReportDrilldownRead()
    }

    // ------------------------------------------------ S4-5a lending-positions host surface

    /**
     * The monotonic lending-positions request-token sequence (the calendar sequence's shape). It
     * outlives the surface state, so close + reopen — even on the same ledger — hands out tokens newer
     * than any read the previous open still carries.
     */
    val lendingPositionsRequestSequence = remember(ledger) { LendingPositionsRequestSequence() }

    /**
     * Starts the ONE whole-ledger lending read for the surface's current request (the read on open and
     * the explicit retry). The token is minted here and stored synchronously by the reducer; the read
     * runs OFF the UI thread under a lease (`ledger.probe`, the same lease order the refund-candidate
     * read uses) and lands on the main dispatcher.
     *
     * FAIL-CLOSED (D-S4-5a-2; G4): a not-Ready runtime, a throwing port and a rejected read all land
     * `positions = null` (the failure arm) — never an empty listing, so the surface can never present
     * a failed read as 「no position」. A graph without the port lands the dedicated `unwired` arm.
     */
    fun startLendingPositionsRead() {
        val current = latestState.value as? P503AppState.LendingPositions ?: return
        val requestToken = lendingPositionsRequestSequence.next()
        dispatch(P503UiEvent.RequestLendingPositions(requestToken))
        val requesting = latestState.value as? P503AppState.LendingPositions ?: return
        if (!requesting.loading || requesting.requestToken != requestToken) return
        val ledgerId = requesting.overview.state.ledgerId
        scope.launch(Dispatchers.Default) {
            var unwired = false
            val positions =
                ledger.probe { facade ->
                    val port = facade.lendingPositions
                    if (port == null) {
                        unwired = true
                        null
                    } else {
                        runCatching { port.listPositions(ledgerId) }.getOrNull()
                    }
                }
            scope.launch {
                dispatch(
                    P503UiEvent.LendingPositionsLanded(
                        requestToken = requestToken,
                        positions = positions,
                        unwired = unwired,
                    ),
                )
            }
        }
    }

    /**
     * Opens the read-only lending-positions page from the ACCOUNTS tab's 借贷 group row, then reads the
     * ledger ONCE (D-S4-5a-2). The page itself performs no IO, so opening is the only read trigger and a
     * retry is the failure face's explicit action.
     */
    fun openLendingPositions() {
        if (latestState.value !is P503AppState.OverviewEmpty) return
        dispatch(P503UiEvent.OpenLendingPositions)
        startLendingPositionsRead()
    }

    // ------------------------------------------------ S4-5b merchant-accumulation host surface

    /**
     * The monotonic merchant-accumulation request-token sequence (the lending-positions sequence's
     * shape). It outlives the surface state, so close + reopen — and every period step — hands out
     * tokens newer than any read the previous request still carries.
     */
    val merchantAccumulationRequestSequence = remember(ledger) { MerchantAccumulationRequestSequence() }

    /**
     * Starts the page's read for its current request: the read on open, the read after a period step and
     * the explicit retry. The token is minted here and stored synchronously by the reducer; the reads run
     * OFF the UI thread under ONE lease (`ledger.probe`, the same lease order the lending-positions read
     * uses) and land on the main dispatcher.
     *
     * D-S4-5b-2: [com.unifiedledger.application.QueryMerchantMonthlyAccumulation] is a
     * single-merchant/single-month use case, so listing N merchants costs N reads. Each read compares the
     * SAME expected `TagMerchantAuthority.catalogItemVersion` (that dedicated counter — never
     * `facade.currentCatalogVersion`, a different one), taken from the SAME lease's authority load. The
     * FIRST failure drops the whole page: `rows = null`, so no partial ranking and no fabricated zero can
     * reach the screen.
     *
     * FAIL-CLOSED (D-S4-5b-2; G4): a not-Ready runtime, a null authority/selection projection and a
     * throwing facade all land the failure arm — never an empty ranking. A graph without the use case or
     * the authority supplier lands the dedicated `unwired` arm.
     */
    fun startMerchantAccumulationRead() {
        val current = latestState.value as? P503AppState.MerchantAccumulation ?: return
        val requestToken = merchantAccumulationRequestSequence.next()
        dispatch(P503UiEvent.RequestMerchantAccumulation(requestToken))
        val requesting = latestState.value as? P503AppState.MerchantAccumulation ?: return
        if (!requesting.loading || requesting.requestToken != requestToken) return
        val ledgerId = requesting.overview.state.ledgerId
        val month = requesting.month
        scope.launch(Dispatchers.Default) {
            var unwired = false
            var failure: TagMerchantFilterFailureCode? = null
            val rows: List<MerchantAccumulationRow>? =
                ledger.probe { facade ->
                    val query = facade.queryMerchantAccumulation
                    val reader = facade.tagMerchantCatalogReader?.invoke()
                    if (query == null || reader == null) {
                        unwired = true
                        null
                    } else {
                        // ONE authority load supplies the version the reads compare AND the display
                        // names (the leased pairing this host already makes for the selector); the
                        // SELECTABLE merchant list comes from the facade's own projection, so the
                        // `active && !tombstoned` rule keeps its single home. A catalog mutation between
                        // the two loads can only ever produce a typed generation mismatch below — never
                        // a ranking built from two different catalog generations.
                        val authority = runCatching { reader.load(ledgerId) }.getOrNull()
                        val options = runCatching { facade.tagMerchantSelectionOptions() }.getOrNull()
                        when {
                            options == null || authority == null -> {
                                failure = TagMerchantFilterFailureCode.FILTER_UNAVAILABLE
                                null
                            }
                            // A ledger with no selectable merchant reads nothing at all: the genuine
                            // 「no merchant」 fact of the page's empty state.
                            options.merchants.isEmpty() -> emptyList()
                            else -> {
                                val expectedCatalogItemVersion = authority.catalogItemVersion
                                val landed = ArrayList<MerchantAccumulationRow>(options.merchants.size)
                                for (merchant in options.merchants) {
                                    when (val result = query.query(ledgerId, MerchantId(merchant.id), month, expectedCatalogItemVersion)) {
                                        is MerchantMonthlyAccumulationResult.Success ->
                                            landed +=
                                                MerchantAccumulationRow(
                                                    merchantId = MerchantId(merchant.id),
                                                    name = merchant.name,
                                                    netExpenseByCurrency = result.netExpenseByCurrency,
                                                )
                                        is MerchantMonthlyAccumulationResult.Failed -> {
                                            failure = result.failureCode
                                            break
                                        }
                                    }
                                }
                                if (failure == null) landed else null
                            }
                        }
                    }
                }
            scope.launch {
                dispatch(
                    P503UiEvent.MerchantAccumulationLanded(
                        requestToken = requestToken,
                        rows = rows,
                        failure = failure,
                        unwired = unwired,
                    ),
                )
            }
        }
    }

    /**
     * Opens the read-only merchant-accumulation page from the ANALYSIS tab's 更多分析 「商家」 row, then
     * reads the page's month. The initial cursor is the host-resolved month (the overview's selected
     * month first — `openCalendar`'s shape), so a month the product cannot state never opens the page and
     * no guessed month is ever read.
     */
    fun openMerchantAccumulation() {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val month = overview.selectedMonth ?: resolvedCurrentMonth ?: return
        dispatch(P503UiEvent.OpenMerchantAccumulation(month))
        startMerchantAccumulationRead()
    }

    /**
     * D-S4-5b-3: moves ONLY the page's own month cursor by one frozen-domain step
     * ([higMerchantAccumulationShiftedMonth], the same `monthStepEdges` admission the switch paints),
     * then reads that month. A closed edge is a no-op: no state change, no wasted read.
     */
    fun shiftMerchantAccumulationMonth(offset: Int) {
        val current = latestState.value as? P503AppState.MerchantAccumulation ?: return
        val month = higMerchantAccumulationShiftedMonth(current, offset) ?: return
        dispatch(P503UiEvent.SelectMerchantAccumulationMonth(month))
        startMerchantAccumulationRead()
    }

    // ------------------------------------------------ S4-5c tag/merchant browse host surface

    /**
     * The monotonic browse request-token sequence (the lending-positions sequence's shape). It outlives
     * the surface state, so close + reopen — even on the same ledger — hands out tokens newer than any
     * read the previous open still carries.
     */
    val browseRequestSequence = remember(ledger) { BrowseRequestSequence() }

    /**
     * Starts the page's ONE selection-options read for its current request (the read on open and the
     * explicit retry). The token is minted here and stored synchronously by the reducer; the read runs
     * OFF the UI thread under a lease (`ledger.probe`, the same lease order the lending-positions read
     * uses) and lands on the main dispatcher.
     *
     * D-S4-5c-1: the payload is `P503LedgerFacade.tagMerchantSelectionOptions()` — the one place the
     * selectable rule (`active && !tombstoned`) lives — sliced to the page's own catalog namespace.
     * Nothing else is read: no ledger page, no version comparison (the page states names only).
     *
     * FAIL-CLOSED (D-S4-5c-1; G2/G4): a not-Ready runtime (`probe` answers null), a throwing facade and
     * a refused read all land `options = null` (the failure arm) — never an empty list, so the page can
     * never present a failed read as 「还没有标签」. A null result from the facade itself is its documented
     * unwired arm and lands the dedicated `unwired` face.
     */
    fun startBrowseRead() {
        val current = latestState.value as? P503AppState.Browse ?: return
        val requestToken = browseRequestSequence.next()
        dispatch(P503UiEvent.RetryBrowse(requestToken))
        val requesting = latestState.value as? P503AppState.Browse ?: return
        if (!requesting.loading || requesting.requestToken != requestToken) return
        val kind = requesting.kind
        scope.launch(Dispatchers.Default) {
            var unwired = false
            var failed = false
            val options: List<com.unifiedledger.domain.CatalogItem>? =
                ledger.probe { facade ->
                    val attempted = runCatching { facade.tagMerchantSelectionOptions() }
                    val selection = attempted.getOrNull()
                    when {
                        selection != null -> if (kind == com.unifiedledger.domain.CatalogItemKind.TAG) selection.tags else selection.merchants
                        attempted.isFailure -> {
                            failed = true
                            null
                        }
                        else -> {
                            // The facade's documented unwired arm: its reader supplier is absent.
                            unwired = true
                            null
                        }
                    }
                }
            scope.launch {
                dispatch(
                    P503UiEvent.LandBrowse(
                        requestToken = requestToken,
                        options = options,
                        // A not-Ready runtime never ran the lambda, so neither flag was set: that is
                        // still a FAILED read, never an empty list.
                        failure = failed || (options == null && !unwired),
                        unwired = unwired,
                    ),
                )
            }
        }
    }

    /**
     * Opens the read-only 标签 / 商家 browse page from the HOME's two small gray keys, then reads the
     * page's ONE selection-options payload (D-S4-5c-1). The page itself performs no IO, so opening is
     * the only read trigger and a retry is the failure face's explicit action.
     */
    fun openBrowse(kind: com.unifiedledger.domain.CatalogItemKind) {
        if (latestState.value !is P503AppState.OverviewEmpty) return
        dispatch(P503UiEvent.OpenBrowse(kind))
        startBrowseRead()
    }

    /**
     * D-S4-5c-2: 「点一项回搜索并筛选」 through the EXISTING search events only. The sequence is
     * [higBrowseSelectionEvents] — the page's own close (the search family's central guard absorbs
     * `OpenSearch` anywhere but the overview, so the page must close first), the frozen `OpenSearch`,
     * then the frozen `ToggleSearchTag` / `SelectSearchMerchant` — followed by the existing
     * `submitSearch()`, which dispatches `SubmitSearch` and starts the first page read. No new search
     * event, no `Search` field, no second write path.
     *
     * The open is gated on the SAME search wiring the HOME capsule uses, so tapping an entry on a graph
     * that cannot read search changes nothing (the page stays, and the caller never dispatches a
     * half-sequence).
     */
    fun openBrowseSelection(
        kind: com.unifiedledger.domain.CatalogItemKind,
        itemId: String,
    ) {
        if (!ledger.surfaces.search) return
        if (latestState.value !is P503AppState.Browse) return
        // The page is read-only (its one read is absorbable), so the close is always dispatch-safe; the
        // guard is named here anyway so this path can never bypass the one back-dispatch decision.
        if (!isBackDispatchSafe(latestState.value)) return
        higBrowseSelectionEvents(kind, itemId, homeFlowScrollSampler()).forEach(::dispatch)
        submitSearch()
    }

    /**
     * P8-06 batch b (D-343 section 3.1): the five-kind selector. A relative kind keeps the period it
     * already read (re-tapping 月 never jumps back to 本月); switching kinds starts that kind's
     * relative period and lets the APPLICATION resolve its Shanghai window. 自定义 only REVEALS the
     * two inputs — its read belongs to the explicit 查询自定义区间 commit.
     */
    fun selectReportKind(kind: P806PeriodKind) {
        if (kind == P806PeriodKind.CUSTOM) {
            dispatch(P503UiEvent.OpenReportCustomInputs)
            return
        }
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val slot = overview.reportRegion ?: return
        requestReportPeriod(p806ReportKindPeriod(slot, kind))
    }

    /**
     * P8-06 batch b (D-343 section 3.1.3): the week/month/year step. The anchor is the landed
     * window (or an explicit anchor the period already carries), so past AND future statistic
     * periods stay reachable; 全部/自定义 do not step, and no anchor means no step.
     */
    fun shiftReportPeriod(offset: Int) {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val slot = overview.reportRegion ?: return
        val period = p806ReportShiftedPeriod(slot, offset) ?: return
        requestReportPeriod(period)
    }

    /** P8-06 batch b: one edit of the custom drafts — never a read, never a date rewrite. */
    fun updateReportCustomRange(
        startText: String,
        endText: String,
    ) {
        dispatch(P503UiEvent.UpdateReportCustomRange(startText = startText, endText = endText))
    }

    /** P8-06 batch b: commits the two custom drafts as the report's period (one read). */
    fun commitReportCustomRange() {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val slot = overview.reportRegion ?: return
        requestReportPeriod(p806CustomPeriod(slot.customStartText, slot.customEndText))
    }

    /**
     * One reconciliation READ through the owner's readiness gate (F7): the block runs under an
     * operation lease, and a not-Ready runtime (or a throwing read) answers `null` so the caller
     * lands its own typed failure. Nothing here is called raw against the graph.
     */
    fun <T> reconciliationReadCall(block: () -> T?): T? =
        when (val outcome = ledger.leased { _, _ -> runCatching(block).getOrNull() }) {
            is LeaseOutcome.Completed -> outcome.value
            LeaseOutcome.NotReady -> null
        }

    /**
     * The first/next queue page, mapped to its typed result. Every reconciliation call runs inside
     * the owner's readiness gate ([LedgerLeaseScope.leased]): a not-Ready runtime refuses before the
     * read runs and lands the SAME typed read failure instead of a raw call against a closed graph
     * (F7). An unexpected throw is a read failure.
     */
    fun reconciliationPageRead(
        accountId: AccountId,
        after: com.unifiedledger.application.P801AccountReconciliationCursor?,
    ): com.unifiedledger.application.P801AccountReconciliationPageResult {
        val read = ledger.accountReconciliationRead
        return reconciliationReadCall { read?.loadAccountReconciliationPage(ledger.ledgerId, accountId, after) }
            ?: com.unifiedledger.application.P801AccountReconciliationPageResult.Failed(
                com.unifiedledger.application.P801AccountReconciliationReadFailure.Unavailable,
            )
    }

    /** The whole-account totals, mapped to its typed result (never a zero on failure, V-9). */
    fun reconciliationSummaryRead(
        accountId: AccountId,
    ): com.unifiedledger.application.P801AccountReconciliationSummaryResult {
        val read = ledger.accountReconciliationRead
        return reconciliationReadCall { read?.loadAccountReconciliationSummary(ledger.ledgerId, accountId) }
            ?: com.unifiedledger.application.P801AccountReconciliationSummaryResult.Failed(
                com.unifiedledger.application.P801AccountReconciliationReadFailure.Unavailable,
            )
    }

    /** The spec section 2.6 audit read-back, mapped to its typed result (a throw is a failed read). */
    fun reconciliationAuditRead(postingId: com.unifiedledger.domain.PostingId): com.unifiedledger.application.P801ReconciledLegAuditResult {
        val read = ledger.accountReconciliationRead
        return reconciliationReadCall { read?.loadReconciledLegAudit(ledger.ledgerId, postingId) }
            ?: com.unifiedledger.application.P801ReconciledLegAuditResult.Failed(
                com.unifiedledger.application.P801AccountReconciliationReadFailure.Unavailable,
            )
    }

    /** One evidence row by identity, or null when the runtime is not Ready or the read failed. */
    fun reconciliationEvidenceRead(evidenceId: String): com.unifiedledger.application.P801ReconciliationCandidateEvidence? {
        val read = ledger.accountReconciliationRead
        return (reconciliationReadCall { read?.loadCandidateEvidenceById(ledger.ledgerId, evidenceId) } as? com.unifiedledger.application.P801CandidateEvidenceResult.Success)
            ?.rows
            ?.firstOrNull()
    }

    /** The frozen-matcher proposals of one account leg, through the readiness gate (F7). */
    fun reconciliationProposalsForLeg(leg: com.unifiedledger.application.P801AccountReconciliationQueueRow): com.unifiedledger.application.P801CandidateProposalResult {
        val propose = ledger.proposeReconciliationCandidates
        return reconciliationReadCall { propose?.proposeForAccountLeg(ledger.ledgerId, leg) }
            ?: com.unifiedledger.application.P801CandidateProposalResult.Failed(
                com.unifiedledger.application.P801CandidateProposalFailure.CANDIDATE_EVIDENCE_UNAVAILABLE,
            )
    }

    /** The spec section 2.4 bind list of one account leg, through the readiness gate (F1/F7). */
    fun reconciliationBindableRead(leg: com.unifiedledger.application.P801AccountReconciliationQueueRow): com.unifiedledger.application.P801BindableEvidenceResult {
        val propose = ledger.proposeReconciliationCandidates
        return reconciliationReadCall { propose?.bindableEvidenceForAccountLeg(ledger.ledgerId, leg) }
            ?: com.unifiedledger.application.P801BindableEvidenceResult.Failed(
                com.unifiedledger.application.P801CandidateProposalFailure.CANDIDATE_EVIDENCE_UNAVAILABLE,
            )
    }

    /** One evidence-focused proposal read, through the readiness gate (F7). */
    fun reconciliationProposalsForEvidence(evidenceId: String): com.unifiedledger.application.P801CandidateProposalResult {
        val propose = ledger.proposeReconciliationCandidates
        return reconciliationReadCall { propose?.proposeForEvidence(ledger.ledgerId, evidenceId) }
            ?: com.unifiedledger.application.P801CandidateProposalResult.Failed(
                com.unifiedledger.application.P801CandidateProposalFailure.CANDIDATE_EVIDENCE_UNAVAILABLE,
            )
    }

    /**
     * The accounts the bind step may target (spec section 2.4): the authoritative catalog's
     * asset/liability accounts. The bind use case re-validates the full section 2.1 composite mark
     * before writing, so this list is a superset and a non-admissible pick is refused with its own
     * typed reason instead of silently binding.
     */
    fun reconciliationBindAccounts(): List<P503AppState.ReconciliationAccountChoice> {
        val accounts =
            (latestState.value as? P503AppState.OverviewEmpty)?.catalogSnapshot
                ?: cachedCatalogSnapshot
                ?: return emptyList()
        return accounts.manageableAccounts
            .filter { account ->
                account.kind == com.unifiedledger.domain.AccountKind.ASSET || account.kind == com.unifiedledger.domain.AccountKind.LIABILITY
            }.map { account -> P503AppState.ReconciliationAccountChoice(account.accountId, account.name) }
            .sortedBy { choice -> choice.name }
    }

    // ---------------------------------------------------------------- P8-01a i3a reconciliation host surface

    /**
     * P8-01a i3a (spec section 2.2 entry A; D-308 items 2/6/8): opens the account reconciliation queue
     * from the account-flow header. The host reads the FIRST queue page and the summary BEFORE
     * dispatching (the host-resolved-payload precedent). The two reads are
     * INDEPENDENT and each maps its own failure to its own typed result, so a failed read lands as
     * its own flag instead of an empty queue or a zero total (spec section 2.3, V-9).
     */
    fun selectReconciliationQueue(accountId: AccountId) {
        val current = latestState.value as? P503AppState.AccountFlow ?: return
        if (ledger.accountReconciliationRead == null) return
        dispatch(
            P503UiEvent.SelectReconciliationQueue(
                accountId = accountId,
                accountLine = current.balanceLine,
                firstPage = reconciliationPageRead(accountId, after = null),
                summary = reconciliationSummaryRead(accountId),
                // F6/V-10: the flow position sampled at the click, restored when the queue returns.
                originScroll = accountFlowScrollSampler(),
            ),
        )
    }

    /**
     * P8-01a i3a: one more queue page behind the open queue. The reducer's request event advanced the
     * request token synchronously (a landing whose token is no longer current can never append); the
     * read lands typed and a failure keeps the loaded rows (spec section 2.3).
     */
    fun requestReconciliationQueueMorePage() {
        val current = latestState.value as? P503AppState.ReconciliationQueue ?: return
        if (current.rowsLoading) return
        // The keyset is exhausted and nothing failed: nothing more to request (the reducer absorbs it
        // too; skipping the dispatch keeps the read off). A failed read holds no cursor and its retry
        // must re-run the first page (V-9).
        if (current.nextCursor == null && !current.rowsLoadFailed) return
        dispatch(P503UiEvent.RequestReconciliationQueueMorePage)
        val token = (latestState.value as? P503AppState.ReconciliationQueue)?.pageRequestToken ?: return
        dispatch(
            P503UiEvent.ReconciliationQueuePageLanded(
                requestToken = token,
                result = reconciliationPageRead(current.accountId, after = current.nextCursor),
            ),
        )
    }

    /**
     * P8-01a i3a (spec sections 2.2 entry A / 2.4 / 2.6): opens the candidate/audit surface for one
     * queue leg. All three payloads are read BEFORE the dispatch under the readiness gate (F7): the
     * frozen matcher's proposals (the use case, never a re-implementation), the spec section 2.4
     * bind list of the leg's account/window (F1) and the spec section 2.6 audit read-back. The
     * queue's scroll position is sampled at the click and rides the event into the queue the detail
     * returns to.
     */
    fun openReconciliationLeg(leg: com.unifiedledger.application.P801AccountReconciliationQueueRow) {
        latestState.value as? P503AppState.ReconciliationQueue ?: return
        if (ledger.proposeReconciliationCandidates == null) return
        dispatch(
            P503UiEvent.OpenReconciliationLeg(
                leg = leg,
                proposals = reconciliationProposalsForLeg(leg),
                audit = reconciliationAuditRead(leg.postingId),
                bindableEvidence = reconciliationBindableRead(leg),
                queueScroll = reconciliationQueueScrollSampler(),
            ),
        )
    }

    /**
     * P8-01a i3a (spec section 2.2 entry B): the import candidate row's 「用于核对既有分录」 action.
     * The evidence may be unprojected (the intake-only case), so the proposal read returns its typed
     * refusal. The evidence row itself is read independently: its projection state decides whether
     * the bind step is offered (F11) and carries the REJECTED code (F2) — never the proposal read's
     * success. A `READY` projection's account is the only account the evidence can be matched to.
     */
    fun openReconciliationEvidence(evidenceId: String) {
        latestState.value as? P503AppState.OverviewEmpty ?: return
        if (ledger.proposeReconciliationCandidates == null) return
        val evidence = reconciliationEvidenceRead(evidenceId)
        val projection = evidence?.projection?.takeIf { row -> row.state == com.unifiedledger.application.P408ProjectionState.READY }
        dispatch(
            P503UiEvent.OpenReconciliationEvidence(
                evidenceId = evidenceId,
                proposals = reconciliationProposalsForEvidence(evidenceId),
                bindAccounts = reconciliationBindAccounts(),
                accountId = projection?.targetAccountId?.takeIf { target -> target.isNotBlank() }?.let { target -> AccountId(target) },
                evidence = evidence,
            ),
        )
    }

    /**
     * P8-01a i3a (spec section 2.4; D-308 item 10): the bind action. The user's explicit choice is
     * already in the state ([P503AppState.ReconciliationDetail.bindTarget] +
     * [P503AppState.ReconciliationDetail.bindEvidenceId]); this call performs the ONE derived write
     * of the slice and never runs while browsing. The call runs inside the readiness gate (F7): a
     * not-Ready runtime wrote nothing, which lands as its own typed notice. A thrown call is the
     * unknown-result case: nothing is claimed, and re-entry re-reads (a replay is `NoChange`, so a
     * retry cannot double-write).
     */
    fun bindReconciliationEvidence() {
        val current = latestState.value as? P503AppState.ReconciliationDetail ?: return
        val bind = ledger.bindReconciliationEvidence ?: return
        val evidenceId = current.bindEvidenceId ?: return
        val target = current.bindTarget ?: return
        dispatch(P503UiEvent.RequestBindReconciliationEvidence)
        val outcome =
            ledger.leased { _, _ ->
                runCatching {
                    // Provenance time comes from the injected clock, never from this host's reading.
                    bind.bind(
                        com.unifiedledger.application.P801BindEvidenceRequest(
                            ledgerId = ledger.ledgerId,
                            evidenceId = evidenceId,
                            targetAccountId = target,
                            materializedAt = ledger.ledgerClock.now(),
                        ),
                    )
                }.getOrNull()
            }
        if (outcome !is LeaseOutcome.Completed) {
            dispatch(P503UiEvent.ReconciliationBindLanded(result = null, bindTarget = target, notReady = true))
            return
        }
        val result = outcome.value
        val landed = result is com.unifiedledger.application.P801BindEvidenceResult.Bound || result is com.unifiedledger.application.P801BindEvidenceResult.NoChange
        // A bound evidence becomes matchable, so the SAME mode's proposal read is refreshed: entry A
        // re-proposes the anchor leg (F1d: it must become a candidate), entry B its evidence.
        val proposals =
            when {
                !landed -> null
                current.anchorLeg != null -> reconciliationProposalsForLeg(current.anchorLeg)
                current.anchorEvidenceId != null -> reconciliationProposalsForEvidence(evidenceId)
                else -> null
            }
        dispatch(P503UiEvent.ReconciliationBindLanded(result = result, proposals = proposals, bindTarget = target))
    }

    /**
     * P8-01a i3a (spec section 2.5; D-308 item 3): the confirm action. The application use case owns
     * the request construction (basis, window, distance and responsibility all come from the frozen
     * matcher and the leg's direction), so this host only hands it the one candidate the user picked.
     * The call runs inside the readiness gate (F7): a not-Ready runtime wrote nothing — its own
     * typed notice. No request identity is carried across calls (i3a D2: a thrown call means the
     * outcome is UNKNOWN, and re-entry judges by authoritative re-read). After a `Linked`/`NoChange`
     * the queue, the totals and the audit are re-read so the returned surface already reflects the
     * write (spec section 2.5, V-2); the entry B target has no queue, so only the audit is re-read.
     */
    fun confirmReconciliationLink() {
        val current = latestState.value as? P503AppState.ReconciliationDetail ?: return
        val confirm = ledger.confirmReconciliationLink ?: return
        val selected = reconciliationSelectedPair(current) ?: return
        val (proposal, candidate) = selected
        dispatch(P503UiEvent.RequestConfirmReconciliationLink)
        val outcome =
            ledger.leased { _, _ ->
                runCatching {
                    confirm.confirm(
                        com.unifiedledger.application.P801ConfirmLinkInput(
                            ledgerId = ledger.ledgerId,
                            evidence = proposal.evidence,
                            candidate = candidate,
                        ),
                    )
                }.getOrNull()
            }
        if (outcome !is LeaseOutcome.Completed) {
            dispatch(P503UiEvent.ReconciliationConfirmLanded(result = null, notReady = true))
            return
        }
        val result = outcome.value
        val landed = result is com.unifiedledger.application.P801ConfirmLinkResult.Linked || result is com.unifiedledger.application.P801ConfirmLinkResult.NoChange
        val queueReturn = (latestState.value as? P503AppState.ReconciliationDetail)?.returnTo as? ReconciliationBackTarget.Queue
        dispatch(
            P503UiEvent.ReconciliationConfirmLanded(
                result = result,
                // The audit section belongs to the ANCHOR leg: re-read THAT leg, never the
                // confirmed candidate's posting (a sibling leg's audit would then judge the anchor).
                audit = if (landed) current.anchorPostingId?.let { reconciliationAuditRead(it) } else null,
                queueRefresh =
                    if (landed && queueReturn != null) {
                        P503AppState.ReconciliationQueueRefresh(
                            page = reconciliationPageRead(queueReturn.state.accountId, after = null),
                            summary = reconciliationSummaryRead(queueReturn.state.accountId),
                        )
                    } else {
                        null
                    },
            ),
        )
    }

    // P5-04.3: shared input construction for the submission and the unknown-commit status
    // check so both build a field-identical per-type snapshot (the resolver compares field by
    // field). Returns null when the draft is incomplete.

    /**
     * P7-08 08.B-2 (spec section 4.2): the confirmation-time re-validation of the draft's optional
     * associations. The draft keeps its selections across a type switch, so between the user's
     * choice and the confirm a tag/merchant can have been deleted (tombstoned), disabled or become
     * cross-ledger; the commit's own in-transaction validation would then reject the whole request
     * for a stale reference the user never saw. Filtering here mirrors the account/category
     * clearing semantics and keeps the confirmation path honest: only still-selectable ids reach
     * the request, exactly like the frozen `RetainedIntentRevalidation` behavior for accounts and
     * categories. A null projection (unwired root) passes the selection through unchanged — the
     * pre-08.B-2 behavior — and the store's own authority check remains the final gate.
     */
    fun revalidatedAssociation(draft: TypedEntryDraft): Pair<Set<TagId>, MerchantId?> {
        val selection = cachedTagMerchantSelection ?: return draft.tagIds to draft.merchantId
        val selectableTags = selection.tags.mapTo(mutableSetOf()) { TagId(it.id) }
        val selectableMerchants = selection.merchants.mapTo(mutableSetOf()) { MerchantId(it.id) }
        return draft.tagIds.filterTo(mutableSetOf()) { it in selectableTags } to
            draft.merchantId?.takeIf { it in selectableMerchants }
    }

    fun expenseSaveInput(
        draft: ExpenseDraft,
        requestId: RequestId,
    ): ManualExpenseSaveInput? {
        val currency = resolvedCurrency(draft)
        val parsed = ledger.parseAmount.parse(draft.amountText, currency)
        val amount = (parsed as? ParseManualExpenseAmount.Result.Valid)?.let { Money.ofMinor(it.minorUnits, currency) }
        val categoryId = draft.categoryId
        val paymentAccountId = draft.paymentAccountId
        val occurredAt = draft.occurredAt
        if (amount == null || categoryId == null || paymentAccountId == null || occurredAt == null) {
            return null
        }
        val (tagIds, merchantId) = revalidatedAssociation(draft)
        return ManualExpenseSaveInput(
            ledgerId = ledger.ledgerId,
            requestId = requestId,
            amount = amount,
            categoryId = categoryId,
            paymentAccountId = paymentAccountId,
            occurredAt = occurredAt,
            note = draft.note,
            // P7-08 08.B-1 (D-221; R3): the confirming action samples the ledger clock ONCE.
            createdAt = ledger.ledgerClock.now(),
            tagIds = tagIds,
            merchantId = merchantId,
            confirmation = ExplicitManualSave,
        )
    }

    fun incomeSaveInput(
        draft: IncomeDraft,
        requestId: RequestId,
    ): ManualIncomeSaveInput? {
        val currency = resolvedCurrency(draft)
        val parsed = ledger.parseAmount.parse(draft.amountText, currency)
        val amount = (parsed as? ParseManualExpenseAmount.Result.Valid)?.let { Money.ofMinor(it.minorUnits, currency) }
        val categoryId = draft.categoryId
        val receivingAccountId = draft.receivingAccountId
        val occurredAt = draft.occurredAt
        if (amount == null || categoryId == null || receivingAccountId == null || occurredAt == null) {
            return null
        }
        val (tagIds, merchantId) = revalidatedAssociation(draft)
        return ManualIncomeSaveInput(
            ledgerId = ledger.ledgerId,
            requestId = requestId,
            amount = amount,
            categoryId = categoryId,
            receivingAccountId = receivingAccountId,
            occurredAt = occurredAt,
            note = draft.note,
            createdAt = ledger.ledgerClock.now(),
            tagIds = tagIds,
            merchantId = merchantId,
            confirmation = ExplicitManualSave,
        )
    }

    fun transferSaveInput(
        draft: TransferDraft,
        requestId: RequestId,
    ): ManualTransferSaveInput? {
        val currency = resolvedCurrency(draft)
        val creditParsed = ledger.parseAmount.parse(draft.destinationCredit, currency)
        val destinationCredit = (creditParsed as? ParseManualExpenseAmount.Result.Valid)?.let { Money.ofMinor(it.minorUnits, currency) }
        val fee =
            when {
                draft.fee.isBlank() -> Money.ofMinor(0L, currency)
                else -> (ledger.parseAmount.parse(draft.fee, currency) as? ParseManualExpenseAmount.Result.Valid)?.let { Money.ofMinor(it.minorUnits, currency) }
            }
        val sourceAccountId = draft.sourceAccountId
        val destinationAccountId = draft.destinationAccountId
        val occurredAt = draft.occurredAt
        if (destinationCredit == null || fee == null || sourceAccountId == null || destinationAccountId == null || occurredAt == null) {
            return null
        }
        val (tagIds, merchantId) = revalidatedAssociation(draft)
        return ManualTransferSaveInput(
            ledgerId = ledger.ledgerId,
            requestId = requestId,
            sourceAccountId = sourceAccountId,
            destinationAccountId = destinationAccountId,
            destinationCredit = destinationCredit,
            fee = fee,
            feeCategoryId = draft.feeCategoryId,
            occurredAt = occurredAt,
            note = draft.note,
            createdAt = ledger.ledgerClock.now(),
            tagIds = tagIds,
            merchantId = merchantId,
            confirmation = ExplicitManualSave,
        )
    }

    fun lendSaveInput(
        draft: LendDraft,
        requestId: RequestId,
    ): ManualLendSaveInput? {
        val currency = resolvedCurrency(draft)
        val amount = (ledger.parseAmount.parse(draft.amount, currency) as? ParseManualExpenseAmount.Result.Valid)?.let { Money.ofMinor(it.minorUnits, currency) }
        val counterpartyId = draft.counterpartyId
        val fundingAccountId = draft.fundingAccountId
        val occurredAt = draft.occurredAt
        if (amount == null || counterpartyId == null || fundingAccountId == null || occurredAt == null) return null
        val (tagIds, merchantId) = revalidatedAssociation(draft)
        return ManualLendSaveInput(
            ledgerId = ledger.ledgerId,
            requestId = requestId,
            counterpartyId = counterpartyId,
            fundingAccountId = fundingAccountId,
            amount = amount,
            occurredAt = occurredAt,
            note = draft.note,
            createdAt = ledger.ledgerClock.now(),
            tagIds = tagIds,
            merchantId = merchantId,
            confirmation = ExplicitManualSave,
        )
    }

    fun collectSaveInput(
        draft: CollectDraft,
        requestId: RequestId,
    ): ManualCollectSaveInput? {
        val currency = resolvedCurrency(draft)

        fun parsed(text: String): Money? = (ledger.parseAmount.parse(text, currency) as? ParseManualExpenseAmount.Result.Valid)?.let { Money.ofMinor(it.minorUnits, currency) }
        val totalReceived = parsed(draft.totalReceived)
        val principal = parsed(draft.principal)
        val interest = parsed(draft.interest)
        val counterpartyId = draft.counterpartyId
        val destinationAccountId = draft.destinationAccountId
        val interestCategoryId = draft.interestCategoryId
        val occurredAt = draft.occurredAt
        if (totalReceived == null || principal == null || interest == null || counterpartyId == null || destinationAccountId == null || interestCategoryId == null || occurredAt == null) return null
        val (tagIds, merchantId) = revalidatedAssociation(draft)
        return ManualCollectSaveInput(
            ledgerId = ledger.ledgerId,
            requestId = requestId,
            counterpartyId = counterpartyId,
            destinationAccountId = destinationAccountId,
            totalReceived = totalReceived,
            principal = principal,
            interest = interest,
            interestCategoryId = interestCategoryId,
            occurredAt = occurredAt,
            note = draft.note,
            createdAt = ledger.ledgerClock.now(),
            tagIds = tagIds,
            merchantId = merchantId,
            confirmation = ExplicitManualSave,
        )
    }

    /**
     * P8-03 i2b (D-312; spec sections 2.2/2.6): the refund submission/read-back request, built
     * once per attempt so the submission and the unknown-commit check compare the SAME fingerprint
     * (the request id is reused on a retry, never reallocated). `null` = an incomplete draft; the
     * caller lands the shared unready-runtime InfrastructureFailure and writes nothing.
     */
    fun refundReceiptRequest(
        draft: RefundReceiptDraft,
        requestId: RequestId,
    ): ManualRefundReceiptRequest? {
        val originalTransactionId = draft.originalTransactionId ?: return null
        val destinationAccountId = draft.destinationAccountId ?: return null
        val arrivedAt = draft.occurredAt ?: return null
        val currency = resolvedCurrency(draft)
        val amount =
            (ledger.parseAmount.parse(draft.amountText, currency) as? ParseManualExpenseAmount.Result.Valid)
                ?.let { Money.ofMinor(it.minorUnits, currency) }
                ?: return null
        return ManualRefundReceiptRequest(
            ledgerId = ledger.ledgerId,
            requestId = requestId,
            originalTransactionId = originalTransactionId,
            amount = amount,
            destinationAccountId = destinationAccountId,
            arrivedAt = arrivedAt,
            confirmedAt = ledger.ledgerClock.now(),
        )
    }

    fun submit(
        draft: TypedEntryDraft,
        requestId: RequestId,
    ) {
        // P7-02 E-2: capture the retained intent from the pre-submit draft before it leaves.
        retainedIntent = draft.toRetainedIntent(currentOriginTab(latestState.value))
        // P7-06 06.1 (D-176; spec 4.3(b)): the synchronous main-thread write runs under an
        // operation lease. A non-Ready runtime (typed RuntimeNotReady) never blocks the UI thread;
        // it surfaces the type's existing InfrastructureFailure result so the reducer keeps its
        // frozen SUBMISSION-failure semantics.
        val result =
            ledger.probe { facade ->
                when (draft) {
                    is ExpenseDraft -> {
                        val input = expenseSaveInput(draft, requestId)
                        if (input == null) {
                            ManualEntrySubmissionResult.Expense(
                                ManualExpenseSubmissionResult.Application(
                                    ManualExpenseSaveResult.InvalidInput(
                                        buildSet {
                                            add(ManualExpenseInputFailure.Missing(ManualExpenseInputField.AMOUNT))
                                            add(ManualExpenseInputFailure.Missing(ManualExpenseInputField.CATEGORY))
                                            add(ManualExpenseInputFailure.Missing(ManualExpenseInputField.PAYMENT_ACCOUNT))
                                        },
                                    ),
                                ),
                            )
                        } else {
                            facade.submitEntryOrExpense().submit(ManualEntrySaveInput.Expense(input))
                        }
                    }
                    is IncomeDraft -> {
                        val input = incomeSaveInput(draft, requestId)
                        val submission = facade.submitIncome
                        if (input == null || submission == null) {
                            ManualEntrySubmissionResult.Income(
                                ManualIncomeSubmissionResult.Application(
                                    ManualIncomeSaveResult.InvalidInput(
                                        buildSet {
                                            add(com.unifiedledger.application.ManualIncomeInputField.AMOUNT)
                                            add(com.unifiedledger.application.ManualIncomeInputField.CATEGORY)
                                            add(com.unifiedledger.application.ManualIncomeInputField.RECEIVING_ACCOUNT)
                                        },
                                    ),
                                ),
                            )
                        } else {
                            ManualEntrySubmissionResult.Income(submission.submit(input))
                        }
                    }
                    is TransferDraft -> {
                        val input = transferSaveInput(draft, requestId)
                        val submission = facade.submitEntry
                        if (input == null || submission == null) {
                            ManualEntrySubmissionResult.Transfer(
                                ManualTransferSubmissionResult.Application(
                                    ManualTransferSaveResult.InvalidInput(
                                        buildSet {
                                            add(ManualTransferInputField.SOURCE_ACCOUNT)
                                            add(ManualTransferInputField.DESTINATION_ACCOUNT)
                                            add(ManualTransferInputField.DESTINATION_CREDIT)
                                            // P702IMPL-07: the fee is part of the fallback field set.
                                            add(ManualTransferInputField.FEE)
                                        },
                                    ),
                                ),
                            )
                        } else {
                            submission.submit(ManualEntrySaveInput.Transfer(input))
                        }
                    }
                    is LendDraft -> {
                        val input = lendSaveInput(draft, requestId)
                        val submission = facade.submitEntry
                        if (input == null || submission == null) {
                            ManualEntrySubmissionResult.Lend(
                                ManualLendSubmissionResult.Application(
                                    ManualLendSaveResult.InvalidInput(
                                        buildSet {
                                            add(ManualLendInputField.COUNTERPARTY)
                                            add(ManualLendInputField.FUNDING_ACCOUNT)
                                            add(ManualLendInputField.AMOUNT)
                                        },
                                    ),
                                ),
                            )
                        } else {
                            submission.submit(ManualEntrySaveInput.Lend(input))
                        }
                    }
                    is CollectDraft -> {
                        val input = collectSaveInput(draft, requestId)
                        val submission = facade.submitEntry
                        if (input == null || submission == null) {
                            ManualEntrySubmissionResult.Collect(
                                ManualCollectSubmissionResult.Application(
                                    ManualCollectSaveResult.InvalidInput(
                                        buildSet {
                                            add(ManualCollectInputField.COUNTERPARTY)
                                            add(ManualCollectInputField.DESTINATION_ACCOUNT)
                                            add(ManualCollectInputField.TOTAL_RECEIVED)
                                            add(ManualCollectInputField.PRINCIPAL)
                                            add(ManualCollectInputField.INTEREST)
                                            add(ManualCollectInputField.INTEREST_CATEGORY)
                                        },
                                    ),
                                ),
                            )
                        } else {
                            submission.submit(ManualEntrySaveInput.Collect(input))
                        }
                    }
                    // P8-03 i2b (D-312; spec sections 2.2/2.6): an incomplete request or an unwired
                    // submission lands the shared unready-runtime landing and writes nothing (the
                    // same typed InfrastructureFailure path every other type uses).
                    is RefundReceiptDraft -> {
                        val request = refundReceiptRequest(draft, requestId)
                        val submission = facade.submitEntry
                        if (request == null || submission == null) {
                            runtimeNotReadySubmission(draft)
                        } else {
                            submission.submit(ManualEntrySaveInput.RefundReceipt(request))
                        }
                    }
                }
            } ?: runtimeNotReadySubmission(draft)
        dispatch(P503UiEvent.SubmissionResult(result))
    }

    // P5-04.3: one read-only commit-status check for the unknown-commit flow, per entry type.
    // P7-06 06.1 (D-176; spec 4.3): the resolver call runs under an operation lease.
    fun checkCommitStatus(
        draft: TypedEntryDraft,
        requestId: RequestId,
    ) {
        if (statusCheckInFlight) return
        when (draft) {
            is ExpenseDraft -> {
                val input = expenseSaveInput(draft, requestId) ?: return
                val attempted =
                    ManualExpenseRequestSnapshot(
                        ledgerId = input.ledgerId,
                        amount = checkNotNull(input.amount),
                        categoryId = checkNotNull(input.categoryId),
                        paymentAccountId = checkNotNull(input.paymentAccountId),
                        occurredAt = input.occurredAt,
                        note = input.note,
                    )
                statusCheckInFlight = true
                scope.launch {
                    val resolution =
                        ledger.probe { facade ->
                            facade.resolveCommitStatus.resolve(ledger.ledgerId, requestId, attempted)
                        } ?: ManualExpenseCommitResolution.Unavailable
                    statusCheckInFlight = false
                    dispatch(P503UiEvent.CommitStatusResolved(ManualEntryCommitResolution.Expense(resolution)))
                }
            }
            is IncomeDraft -> {
                val input = incomeSaveInput(draft, requestId) ?: return
                // Base behavior (P3-4): an unwired resolver returns early (no dispatch); the typed
                // Unavailable path below is for a runtime refusal, not a missing surface.
                if (!ledger.surfaces.incomeCommitStatus) return
                val attempted =
                    ManualIncomeRequestSnapshot(
                        ledgerId = input.ledgerId,
                        amount = checkNotNull(input.amount),
                        categoryId = checkNotNull(input.categoryId),
                        receivingAccountId = checkNotNull(input.receivingAccountId),
                        occurredAt = input.occurredAt,
                        note = input.note,
                    )
                statusCheckInFlight = true
                scope.launch {
                    val resolution =
                        ledger.probe { facade ->
                            facade.resolveIncomeCommitStatus?.resolve(ledger.ledgerId, requestId, attempted)
                        } ?: ManualIncomeCommitResolution.Unavailable
                    statusCheckInFlight = false
                    dispatch(P503UiEvent.CommitStatusResolved(ManualEntryCommitResolution.Income(resolution)))
                }
            }
            is TransferDraft -> {
                val input = transferSaveInput(draft, requestId) ?: return
                // Base behavior (P3-4): an unwired resolver returns early (no dispatch).
                if (!ledger.surfaces.transferCommitStatus) return
                val attempted =
                    ManualTransferRequestSnapshot(
                        ledgerId = input.ledgerId,
                        sourceAccountId = checkNotNull(input.sourceAccountId),
                        destinationAccountId = checkNotNull(input.destinationAccountId),
                        destinationCredit = checkNotNull(input.destinationCredit),
                        fee = checkNotNull(input.fee),
                        feeCategoryId = input.feeCategoryId,
                        occurredAt = input.occurredAt,
                        note = input.note,
                    )
                statusCheckInFlight = true
                scope.launch {
                    val resolution =
                        ledger.probe { facade ->
                            facade.resolveTransferCommitStatus?.resolve(ledger.ledgerId, requestId, attempted)
                        } ?: ManualTransferCommitResolution.Unavailable
                    statusCheckInFlight = false
                    dispatch(P503UiEvent.CommitStatusResolved(ManualEntryCommitResolution.Transfer(resolution)))
                }
            }
            is LendDraft -> {
                val input = lendSaveInput(draft, requestId) ?: return
                // Base behavior (P3-4): an unwired resolver returns early (no dispatch).
                if (!ledger.surfaces.lendingCommitStatus) return
                val attempted =
                    ManualLendingRequestSnapshot(
                        ledgerId = input.ledgerId,
                        behavior = ManualLendingBehavior.LEND,
                        counterpartyId = checkNotNull(input.counterpartyId),
                        principalAccountId = checkNotNull(input.fundingAccountId),
                        amount = checkNotNull(input.amount),
                        interest = Money.ofMinor(0L, checkNotNull(input.amount).currency),
                        fee = Money.ofMinor(0L, checkNotNull(input.amount).currency),
                        totalReceived = null,
                        interestCategoryId = null,
                        occurredAt = input.occurredAt,
                        note = input.note,
                    )
                statusCheckInFlight = true
                scope.launch {
                    val resolution =
                        ledger.probe { facade ->
                            facade.resolveLendingCommitStatus?.resolve(ledger.ledgerId, requestId, attempted)
                        } ?: ManualLendingCommitResolution.Unavailable
                    statusCheckInFlight = false
                    dispatch(P503UiEvent.CommitStatusResolved(ManualEntryCommitResolution.Lend(resolution)))
                }
            }
            is CollectDraft -> {
                val input = collectSaveInput(draft, requestId) ?: return
                // Base behavior (P3-4): an unwired resolver returns early (no dispatch).
                if (!ledger.surfaces.lendingCommitStatus) return
                val attempted =
                    ManualLendingRequestSnapshot(
                        ledgerId = input.ledgerId,
                        behavior = ManualLendingBehavior.COLLECT,
                        counterpartyId = checkNotNull(input.counterpartyId),
                        principalAccountId = checkNotNull(input.destinationAccountId),
                        amount = checkNotNull(input.principal),
                        interest = checkNotNull(input.interest),
                        fee = Money.ofMinor(0L, checkNotNull(input.totalReceived).currency),
                        totalReceived = checkNotNull(input.totalReceived),
                        interestCategoryId = checkNotNull(input.interestCategoryId),
                        occurredAt = input.occurredAt,
                        note = input.note,
                    )
                statusCheckInFlight = true
                scope.launch {
                    val resolution =
                        ledger.probe { facade ->
                            facade.resolveLendingCommitStatus?.resolve(ledger.ledgerId, requestId, attempted)
                        } ?: ManualLendingCommitResolution.Unavailable
                    statusCheckInFlight = false
                    dispatch(P503UiEvent.CommitStatusResolved(ManualEntryCommitResolution.Collect(resolution)))
                }
            }
            // P8-03 i2b (D-312; spec sections 2.2/4): the refund's read-only unknown-commit check.
            // The request is rebuilt from the SAME draft and request id, so the fingerprint the
            // resolver compares is the one the submission computed; the write is never retried.
            is RefundReceiptDraft -> {
                val request = refundReceiptRequest(draft, requestId) ?: return
                // Base behavior (P3-4): an unwired resolver returns early (no dispatch).
                if (!ledger.surfaces.manualRefundRecovery) return
                statusCheckInFlight = true
                scope.launch {
                    val resolution =
                        ledger.probe { facade ->
                            facade.resolveManualRefundCommitStatus?.resolve(
                                ledger.ledgerId,
                                requestId,
                                com.unifiedledger.application.manualRefundRequestFingerprint(request),
                            )
                        } ?: ManualRefundReceiptCommitResolution.Unavailable
                    statusCheckInFlight = false
                    dispatch(P503UiEvent.CommitStatusResolved(ManualEntryCommitResolution.RefundReceipt(resolution)))
                }
            }
        }
    }

    // Initial authoritative load (the facade already implies startup completed).
    // A-PERF (rework path 1a): the same off-the-UI-thread read as refresh() behind the same
    // single-flight coordinator — the initial load and any refresh landing simultaneously admit
    // exactly one read, and the result hops back onto the main dispatcher before dispatching.
    // The pin seeding stays on the main thread (it reads the preference store after the result
    // lands; the store read is the entry-preference surface, not the current-state read this
    // batch governs).
    // D-215: the startup fires this read CONCURRENTLY with requestCatalogSnapshotLoad(), and the
    // runtime exposes a single global, non-blocking lease whose acquisition can refuse without
    // waiting. In run 37209978362 the read failed with `cause=leaseNotReady` 4ms after its begin
    // while the sibling catalog read completed in 55ms and `state=Ready` had already been emitted.
    // The cause is NOT proven: LeaseOutcome.NotReady has three sub-sources (facade unwired;
    // runtime not Ready / no activeGeneration; the non-blocking mutex.tryLock momentarily busy),
    // and the reviewer's counter-evidence refutes "the sibling query holds the lease" because
    // acquireLease releases the mutex before the block runs (see InitialReadLeaseRetry KDoc).
    // Fix A attributes the sub-source via `read.leaseNotReady reason=...` trace lines at each
    // origin; the retry deliberately covers ALL THREE (only the bare NotReady is observable here,
    // all three are plausibly transient at startup, the added window is bounded to at most
    // InitialReadLeaseRetry.MAX_ATTEMPTS attempts 100ms apart, and exhaustion still surfaces the
    // failure). The read is read-only, so re-attempting the SAME acquisition is safe; a Completed
    // outcome (success, stale generation, readThrew, or any readResult variant) is handled exactly
    // as before, and exhaustion preserves the D-214 fail-closed trace + InitialLoadFailed
    // dispatch unchanged. Trace honesty: `read.currentState begin` stays and the success path is
    // silent; each actual retry emits one bounded `read.currentState retry attempt=N` line.
    LaunchedEffect(Unit) {
        currentStateLoadCoordinator.startLoadOnce {
            // D-203 startup trace: the initial current-state read window begins (background).
            StartupTrace.emit("read.currentState begin")
            scope.launch(Dispatchers.Default) {
                // APQUAL-05: the same guarded read as refresh() — an unexpected throw maps to
                // the typed InitialLoadFailed and the slot release in the hop below is guaranteed.
                // P7-06 06.1 (D-176; spec 4.3/4.4): the read and the pin seeding run under one
                // operation lease; the captured generation gates the landing (stale => discard).
                fun readInitialState() =
                    ledger.leased { facade, _ ->
                        // D-207: the swallowed state-read failure is kept (runCatching behavior
                        // unchanged) so the D-203 trace can carry the exception class name.
                        val stateResult = runCatching { facade.queryCurrentState.query() }
                        val pins = runCatching { facade.entryPreferences?.pinnedTargets(ledger.ledgerId) }.getOrNull()
                        Triple(stateResult.getOrNull(), stateResult.exceptionOrNull(), pins)
                    }
                // D-215: retry ONLY a bare LeaseOutcome.NotReady, bounded by InitialReadLeaseRetry;
                // the same read-only acquisition is re-attempted. A Completed outcome — success,
                // stale generation, readThrew or any readResult variant — exits the loop
                // immediately and is handled unchanged.
                val outcome =
                    try {
                        var attemptsMade = 1
                        var attempt = readInitialState()
                        while (attempt is LeaseOutcome.NotReady && InitialReadLeaseRetry.shouldRetry(attemptsMade, InitialReadLeaseRetry.LEASE_NOT_READY_CAUSE)) {
                            // D-203 trace: one bounded line per actual retry (1..MAX_ATTEMPTS-1).
                            StartupTrace.emit("read.currentState retry attempt=$attemptsMade")
                            delay(InitialReadLeaseRetry.RETRY_DELAY_MS)
                            attempt = readInitialState()
                            attemptsMade += 1
                        }
                        attempt
                    } catch (failure: kotlinx.coroutines.CancellationException) {
                        // D-215 Fix C: `delay` is the first suspension point this initial-load
                        // path has ever had, so a cancellation landing during a retry would abort
                        // before the landing hop and leave the single-flight slot set. The only
                        // cancellation source is `scope` (cancelled when P503App leaves the
                        // composition), at which point this remember-scoped coordinator is
                        // discarded too — but release defensively anyway. NOT an unconditional
                        // finally: on the normal path the landing hop consumes the coalesced
                        // `deferredRequested` marker, and a Default-thread finally could consume
                        // it early; this catch only runs when the normal path did not start.
                        currentStateLoadCoordinator.loadCompleted()
                        throw failure
                    }
                // Back on the main dispatcher: seed the pin mirror, then dispatch serially.
                scope.launch {
                    if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) {
                        // Stale generation: discard entirely (P706-A07), release the slot only.
                        // D-203 startup trace: the initial read landed on a stale generation.
                        StartupTrace.emit("read.currentState end kind=stale")
                        if (currentStateLoadCoordinator.loadCompleted()) refresh()
                        return@launch
                    }
                    when (val result = (outcome as? LeaseOutcome.Completed)?.value?.first) {
                        is LedgerCurrentStateResult.Success -> {
                            // D-203 startup trace: the initial read landed.
                            StartupTrace.emit("read.currentState end kind=success")
                            // P7-02.D E-4: seed the persisted pins so they survive an app restart.
                            (outcome as LeaseOutcome.Completed).value.third?.let { pins -> pinnedTargets = pins }
                            dispatch(P503UiEvent.InitialLoadResult(result.state, pinnedTargets))
                        }
                        else -> {
                            // D-203 startup trace: the initial read failed. D-207 kept the class
                            // name of the swallowed state-read failure; D-214 discriminates the
                            // three causes that D-207's "unknown" conflated, so the trace alone
                            // separates the non-blocking lease refusal from a swallowed read
                            // throw and from a non-Success read result — diagnostics only,
                            // dispatch and retry behavior unchanged.
                            val readFailure = (outcome as? LeaseOutcome.Completed)?.value?.second
                            val cause =
                                if (outcome !is LeaseOutcome.Completed) {
                                    // The lease itself refused (acquireLease's non-blocking
                                    // tryLock / RuntimeNotReady path). D-215 Fix B: the token is
                                    // the shared constant, never a duplicated literal.
                                    InitialReadLeaseRetry.LEASE_NOT_READY_CAUSE
                                } else if (readFailure != null) {
                                    "readThrew errorType=${readFailure.javaClass.simpleName}"
                                } else {
                                    val variant = result?.javaClass?.simpleName ?: "null"
                                    "readResult variant=$variant"
                                }
                            StartupTrace.emit("read.currentState end kind=failed cause=$cause")
                            dispatch(P503UiEvent.InitialLoadFailed)
                        }
                    }
                    if (currentStateLoadCoordinator.loadCompleted()) refresh()
                }
            }
        }
    }

    // P5-04.4: host-behavior decision skeleton (Created/NoChange/Recovered auto-refresh,
    // UnknownCommit auto-check, manual retry triggers) lives in a pure coordinator so it is
    // JVM-testable; the callbacks below are the actual IO/dispatch performed in this
    // composition root. The closures capture the stable state delegate and facade, so the
    // remembered coordinator stays current across recompositions.
    // P7-09 09.C (spec section 6.4): read through `rememberUpdatedState` so the remembered
    // coordinator below always calls the LATEST observer (the `P503EditScreen` precedent), instead of
    // pinning the first-recomposition instance inside a `remember {}` that outlives it.
    val currentWidgetInvalidation by rememberUpdatedState(widgetInvalidation)
    // D-S4-1-4 (spec §12.1): the design family is a composition fact, so it is read here (the only
    // scope that can read `LocalUiDesignFamily`) and handed to the remembered coordinator through
    // `rememberUpdatedState`, exactly like the widget observer above. The coordinator's default is
    // P8, so every construction that does not pass it keeps the frozen P8 behaviour.
    val currentDesignFamily by rememberUpdatedState(LocalUiDesignFamily.current)
    val coordinator =
        remember {
            P503HostCoordinator(
                onRefresh = ::refresh,
                onSubmit = { draft, requestId -> submit(draft, requestId) },
                onCheck = { draft, requestId -> checkCommitStatus(draft, requestId) },
                // P7-09 09.C (spec section 6.4; D-225 Q20): the widget-invalidation seam of the FIRST
                // refresh leg. Delegates to the latest observer so a fresh root wiring is honoured.
                widgetInvalidation = WidgetInvalidationObserver { currentWidgetInvalidation.invalidateAllWidgets() },
                // P7-03.C: the unified monthly cycle runs only on the frozen trigger set (a)-(e)
                // (spec 6.2, P703SPEC-04); 本月 resolves from the reporting clock (R-Q06-2).
                onMonthlyRequest = ::requestMonthlyPayload,
                // P7-07 07.D: the budget month request cycle (the budget trigger set; the
                // monthly trigger semantics are untouched).
                onBudgetMonthRequest = ::requestBudgetMonthPayload,
                // P8-06 batch b: the analysis report region's TWO callbacks — the ordinary request
                // (initial load, the five kind chips, the custom commit) and the EXPLICIT post-write
                // re-read of the last READY period (which bypasses the same-period dedup).
                onReportRequest = ::requestReportPeriod,
                onReportReRequest = ::refreshReportPeriodAfterWrite,
                // P8-06 batch b (D-343 section 3.7): a determinate write FENCES the report region on
                // the SAME main hop and BEFORE the refresh's own read: the reducer ends the in-flight
                // request at its token (a pre-write result can then neither land nor become READY),
                // and the host demotes its remembered payload to labelled-old history so the same
                // graph's last success still rides the rebuilt page beside the owed re-read and its
                // failure — never as READY.
                onReportWriteInvalidation = {
                    reportSlotMemory.markWriteStale()
                    dispatch(P503UiEvent.InvalidateReportRegion)
                },
                currentMonth = {
                    try {
                        MonthlyBuckets.currentMonth(ledger.ledgerClock)
                    } catch (failure: Exception) {
                        null
                    }
                },
                // D-S4-1-4 (spec §12.1): the family the HIG refresh gate reads. P8 (the default)
                // keeps `decide()`'s automatic refresh for Created/NoChange/Recovered unchanged.
                designFamily = { currentDesignFamily },
            )
        }
    // A-02 FIX-MONTH-1 (D-152): forward wiring — see [landingHopCoordinator] above refresh().
    landingHopCoordinator = coordinator
    // P8-06 batch b: the same late wiring for the report region's retained period.
    reportCoordinator = coordinator
    // D-372 b5: the same late wiring for the undo's post-success effective-surface refresh.
    undoRefreshCoordinator = coordinator

    // P7-03.C: month selection dispatches first, then re-requests the monthly payload
    // unconditionally (trigger (b), including the failure-recovery path: re-selecting the same
    // month must always re-read it).
    fun selectMonth(month: YearMonth) {
        dispatch(P503UiEvent.SelectMonth(month))
        coordinator.requestMonthlyNow(latestState.value)
        // P7-07 07.D: the budget region follows the shared month cursor (trigger (b) analogue).
        coordinator.requestBudgetMonthNow(latestState.value)
    }

    // G3: trigger (c) still says a month shift re-requests — but only a shift that actually moved
    // the shared cursor. An out-of-domain (absorbed) shift leaves the state instance untouched and
    // must not fire a wasted monthly read.
    fun analysisMonthShift(offset: Int) {
        val before = latestState.value
        dispatch(P503UiEvent.AnalysisMonthShift(offset))
        val reRequest = analysisMonthShiftReRequest(before, latestState.value)
        if (reRequest != null) {
            coordinator.requestMonthlyNow(reRequest)
            // P7-07 07.D: a moved cursor moves the budget region too (trigger (c) analogue).
            coordinator.requestBudgetMonthNow(reRequest)
        }
    }

    // Authoritative refresh after Created/NoChange/Recovered; never build the list from
    // the submission return value or accumulate balances in the UI. P7-03.C: the same
    // evaluation decides the monthly (a)/(d) re-requests.
    LaunchedEffect(state) {
        coordinator.decide(state)
        coordinator.decideMonthly(state)
        // P7-07 07.D: the budget (a)/(d) trigger runs beside the monthly one; the monthly
        // decision semantics above are unchanged.
        coordinator.decideBudgetMonth(state)
        // P8-06 batch b (D-343 section 3.7): the report region's own (a) leg — the first entry to
        // the analysis page with a wired read and nothing attempted yet. Every other evaluation
        // (a tab switch, a month-card change, a read-only return, a recomposition) is a no-op.
        coordinator.decideReport(state)
        // P8-06 batch b (D-343 section 3.7): the owed post-write re-read launches exactly once, and
        // only after the authoritative refresh has landed on an eligible page (a non-Overview landing
        // retains the debt instead of losing the contract's refresh).
        coordinator.consumeOwedReportReRequest(state)
    }

    /**
     * D-S4-1-3/4 (spec §12.1): the HIG result face's completion leg — the 「完成」 key, and the close
     * of a draft that face started. The reducer absorbs [P503UiEvent.FinishResult] itself (it owns no
     * IO and a transient result object carries no overview), so this call IS the decision: the
     * coordinator runs the SAME authoritative refresh the P8 family runs automatically on a
     * determinate success, and that refresh's landing is what returns the surface to the overview.
     * Under P8 the coordinator returns null and nothing changes.
     */
    fun completeResult() {
        dispatch(P503UiEvent.FinishResult)
        coordinator.finishResult(latestState.value)
    }

    // ---------------------------------------------------------------- P7-04.C import host surface

    /** P7-04.C: dispatches the request intent, then launches the platform picker (不切态). */
    fun startImportFilePick(format: ImportFormatId) {
        dispatch(P503UiEvent.StartImportFilePick(format))
        val port = ledger.importFilePickPort ?: return
        val descriptor = ImportFormatCapabilities.byIdentifier(format)
        pendingImportFormat = format
        port.launch(ImportFilePickRequest(descriptor.identifier, descriptor.mimeFilters))
    }

    /**
     * P8-04 i1 (D-11; spec `docs/specs/archive/2026-11-14-p8-04-self-entry-import-design.md`): the
     * 「获取导入模板」 host action — dispatches the request intent (the reducer stays — 不切态,
     * the StartImportFilePick mechanism), then launches the platform port. The port GENERATES
     * the template bytes (jvmMain generator, D-11's runtime generation) and writes them to the
     * SAF-picked target; the typed outcome rides [ImportTemplateResultChannel], never this call.
     * An unwired port is the row's render gate, so reaching here without one is a no-op, never
     * a crash.
     */
    fun startImportTemplateDownload() {
        dispatch(P503UiEvent.RequestImportTemplateDownload)
        ledger.importTemplateTargetPort?.writeTemplate()
    }

    /**
     * P7-04.C (P704C-SPEC-01/QUAL-02): the pick→intake pipeline (spec 4.1.2): the L0 bounded
     * read, the intake and the list re-read run OFF the UI thread (`Dispatchers.Default` — the
     * only non-UI dispatcher commonMain can name; the desktop modal chooser itself already
     * blocked the UI thread inside `launch`, which is the registered frozen disclosure). The
     * result is then dispatched back ON the composition's main dispatcher (the nested
     * `scope.launch` hop): every existing async dispatch point is serial on the main dispatcher,
     * and `dispatch` is a non-atomic read-modify-write — a Default-thread dispatch interleaved
     * with main-thread user events could drop a transition. The session identity is minted per
     * pick (`ImportIntakeSessionIdentity.forFilePick`, R-Q09-1) and the pipeline result returns
     * as one `ImportFileIntakeResult` with the re-read review list's FIRST bounded page and its
     * cursor (P7-04 D-4: the landing read is one page, never the whole list).
     */
    fun runImportIntakePipeline(
        file: PickedImportFile,
        // P7-09 09.A (spec section 4; invariant 5; P709-A02 error mapping): true when this run came
        // from the SHARE closed loop. An unreadable source then ALSO surfaces the typed re-share
        // prompt (the short-lived grant is gone; the user must re-share), while a readable-but-
        // oversize source surfaces its own too-large prompt. Either way never a silent drop. The SAF
        // pick path leaves it `false` and keeps its existing typed banner only.
        sharePath: Boolean = false,
    ) {
        val format = pendingImportFormat
        val platform = ledger.importPlatformKind
        val session = ledger.importIntakeSessionFactory()
        val intakeWired = ledger.probe { it.importFileIntake } != null
        if (format == null || !intakeWired || platform == null || session == null) {
            // No pipeline can run (unwired surface or a lost format slot): release the coordinator's
            // single-flight slot so a later pick is not permanently blocked. On the share path this
            // is also the typed re-share case (nothing was read).
            if (sharePath) dispatch(P503UiEvent.ShareImportReShareLanded)
            coordinator.importIntakeCompleted()
            return
        }
        pendingImportFormat = null
        scope.launch(Dispatchers.Default) {
            // The L0 bounded read is platform I/O, not ledger work, so it runs outside the lease.
            val read = file.readBoundedBytes()
            // P7-06 06.1 (D-176; spec 4.3/4.4): the intake transaction, the statistics refresh and
            // the list re-read run under ONE operation lease; the captured generation gates the
            // landing hop below.
            val outcome =
                ledger.leased { facade, _ ->
                    val outcome =
                        when (read) {
                            is BoundedFileRead.Bytes ->
                                ImportIntakePipelineOutcome.Intaken(
                                    // P8-04 i4 (D-18 supply seam): the catalog supplier is invoked
                                    // INSIDE the lease — once per dispatch, the confirm-factory
                                    // discipline — so the SELF_ENTRY arm matches against the fresh
                                    // authoritative snapshot; a null supplier (unwired roots)
                                    // keeps matching simply absent.
                                    facade.importFileIntake!!.intake(
                                        ImportFileIntakeInput(
                                            format = format,
                                            platform = platform,
                                            session = session,
                                            bytes = read.bytes,
                                            catalog = facade.importIntakeCatalog?.invoke(),
                                        ),
                                    ),
                                )
                            is BoundedFileRead.ExceedsLimit -> ImportIntakePipelineOutcome.ReadExceedsLimit(read.actualBytes)
                            is BoundedFileRead.ReadFailed -> ImportIntakePipelineOutcome.ReadFailed(read.reason)
                        }
                    // A-PERF (P7-04 read-governance batch, spec section 2.1): the intake-completion
                    // statistics refresh — SQLite's official semantics re-analyze after a ~10x row
                    // change, and one intake can multiply the duplicate-candidate table (the 20k-lib
                    // baseline ANR root cause). The hook is the root-injected controlled driver entry,
                    // still off the UI thread here; a refresh failure never degrades the intake result
                    // (statistics are a planner concern, the intake transaction is already committed).
                    runCatching { facade.importIntakeStatisticsRefresh() }
                    // P7-04 D-4 (B4 接治落地读有界): ONE page, never the whole list. The whole-table
                    // read materialized the 61k candidate list and the user's intake-result line waited
                    // behind it (~25 minutes on the maximum rig, spec §1.2). The cursor travels in
                    // the landing event, so 加载更多 continues from this page's last candidate.
                    val page =
                        facade.queryImportReviewRows?.queryPage(ledger.ledgerId, IMPORT_REVIEW_PAGE_SIZE, null)
                            ?: ImportReviewRowsPageResult.Unavailable
                    // D-322 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md`
                    // D-1): the count describes the JUST-COMMITTED session's duplicate group, read
                    // in the same lease post-commit — beside the D-4 page read, off the UI thread.
                    // It rides the landing event independently of the page branch (the 整组标记为重复
                    // entry's existence must not depend on how many list pages are loaded). A failed
                    // read maps to null = "no reading" (never zero); the whole-group card's own
                    // enumeration round re-reads its authoritative count in its own lease
                    // (`source.countQuery.query` in the MemberPages path).
                    val sessionGroupCount =
                        facade.countImportDuplicateCandidatesForSession?.query(ledger.ledgerId, session.inputRef)
                    // D-324 diagnostic (run 43533378028): the count is silent on failure (the use
                    // case maps a throwing read to null), so a rig run where the group-entry gate
                    // fell back to the loaded rows carries no evidence of WHY. One trace line at
                    // the read site — stage name + the reading's SHAPE only (value/null, never
                    // ids or row data, per the StartupTrace contract). value=<long> means the
                    // gate will see it; value=null means the read threw or the surface was
                    // unwired (facade null); a missing line means the lease never ran.
                    StartupTrace.emit(
                        when (val landingCount = sessionGroupCount) {
                            null -> "intake.landing countRead=null"
                            else -> "intake.landing countRead=value=$landingCount"
                        },
                    )
                    Triple(outcome, page, sessionGroupCount)
                }
            // Back on the composition's (main) dispatcher: the single-flight slot is released and
            // the event is dispatched serially with every other main-thread dispatch.
            scope.launch {
                coordinator.importIntakeCompleted()
                if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) {
                    // Stale generation: discard the intake payload (P706-A07). The intake itself
                    // already committed on the old graph; nothing lands on the new one.
                    // D-325 diagnostic (run 43552932797): D-324's read-site trace proved the count
                    // read succeeded (value=50000), yet the gate never rendered — the landing path
                    // between read and reducer is the unobserved span. Trace the discard so a
                    // stale-generation drop is no longer silent.
                    StartupTrace.emit("intake.landing discarded reason=staleGeneration")
                    return@launch
                }
                if (outcome !is LeaseOutcome.Completed) {
                    // The lease could not be acquired: surface the typed read-failure outcome
                    // rather than a silently dropped pick (and on the share path, the re-share cue).
                    // D-322 D-1: the lease never ran, so no count was read — the landing carries
                    // null ("no reading", never zero) and the gate falls back to the loaded rows.
                    if (sharePath) dispatch(P503UiEvent.ShareImportReShareLanded)
                    dispatch(
                        importIntakeLandingEvent(
                            ImportIntakeSessionSummary(file.displayName, session.inputRef, ImportIntakePipelineOutcome.ReadFailed(ImportPickReadFailure.STREAM_READ_FAILED)),
                            ImportReviewRowsPageResult.Unavailable,
                            count = null,
                        ),
                    )
                    return@launch
                }
                // P7-09 09.A (spec section 4; invariant 5) + P709-A02 error mapping: on the share path
                // an unreadable source lands the typed re-share prompt, while an over-16 MiB source
                // lands its OWN too-large prompt (the source was readable; re-sharing could not help).
                // Zero formal effect either way — never a silent drop.
                if (sharePath) shareImportReadOutcomeEvent(outcome.value.first)?.let(::dispatch)
                // D-325 diagnostic: the dispatch-side half of the count's journey — this line
                // proves the event (with its count) actually left for the reducer after the
                // generation gate. Paired with D-324's read-site line, the read-vs-land span
                // is fully observed on the next rig run.
                StartupTrace.emit(
                    when (val dispatchedCount = outcome.value.third) {
                        null -> "intake.dispatch countRide=null"
                        else -> "intake.dispatch countRide=value=$dispatchedCount"
                    },
                )
                dispatch(
                    importIntakeLandingEvent(
                        ImportIntakeSessionSummary(
                            displayName = file.displayName,
                            inputRef = session.inputRef,
                            outcome = outcome.value.first,
                        ),
                        outcome.value.second,
                        count = outcome.value.third,
                    ),
                )
                // D-376 batch 3A: a successful HIG intake enters the account-link/preview steps.
                // The P8 surface keeps its existing whole-list flow (designFamily gate inside).
                val intaken = (outcome.value.first as? ImportIntakePipelineOutcome.Intaken)?.outcome
                if (intaken is ImportFileIntakeOutcome.Accepted || intaken is ImportFileIntakeOutcome.NoChangeAll) {
                    startHigImportStepsSlot?.invoke(session.inputRef, format.value)
                }
            }
        }
    }

    /**
     * P7-04.C: one platform pick result (table 6.2a — the channel events are reducer-absorbed; this
     * handler owns the host action). A picked file starts the single-flight bounded-read + intake
     * pipeline; a cancellation or a typed platform failure starts nothing.
     *
     * P7-09 09.0 / T4 (spec sections 1.7/2.2; D-225): a refused second pick is NO LONGER a silent
     * `-> Unit` drop — it lands the visible Busy result on the overview (zero formal effect).
     */
    fun handleImportPickResult(
        result: ImportFilePickResult,
        // P7-09 09.A (spec section 4; invariant 5; P709-A02 error mapping): true when the pick came
        // from the SHARE closed loop, so an unreadable source additionally surfaces the typed
        // re-share prompt and a readable-but-oversize one its own too-large prompt. The SAF pick
        // channel passes `false` (its default) and keeps its existing typed banner only.
        sharePath: Boolean = false,
    ) {
        when (result) {
            is ImportFilePickResult.Picked -> dispatch(P503UiEvent.ImportFilePicked(result.file))
            ImportFilePickResult.Cancelled -> dispatch(P503UiEvent.ImportFilePickCancelled)
            is ImportFilePickResult.Failed -> dispatch(P503UiEvent.ImportFilePickFailed(result.reason))
        }
        when (val decision = coordinator.handleImportPickResult(result)) {
            is ImportPickIntakeDecision.StartIntake -> runImportIntakePipeline(decision.file, sharePath = sharePath)
            // P7-09 09.0 / T4: the refused second pick lands its visible Busy event (the seam
            // returns exactly this event for AlreadyInFlight), never a silent `-> Unit` drop.
            // P7-09 09.A fix round (B5; spec section 2.2 lines 107-108): on the share path the
            // single-flight refusal is a VISIBLE Busy (the honest "已有文件正在导入" cause), NOT the
            // re-share prompt — the cause is a concurrent intake, not an unreadable source. The
            // retained source and the format slot are KEPT (admission is checked before the take in
            // [selectShareImportFormat], so this path is practically unreachable — the residual race
            // only — and a retry must still be able to read the same stream). NEVER clear
            // `pendingImportFormat` here.
            is ImportPickIntakeDecision.AlreadyInFlight -> importPickDecisionEvent(decision)?.let(::dispatch)
            ImportPickIntakeDecision.NoPipeline -> Unit
        }
    }

    /**
     * P7-09 09.0 (spec sections 2/3; D-225 Q19; P2-1 fix): one inbound neutral request from the
     * platform adapter (a share Intent, a launcher shortcut). The routing DECISION lives in the
     * JVM-assertable [externalNavigationDecisionEvent] seam; this method only dispatches the two
     * events the reducer consumes.
     *
     * P2-1 fix: the runtime facts are OBSERVED, not hard-coded. [ExternalNavigationRuntimeFacts.from]
     * maps the lease face's active generation (`LedgerLeaseScope.activeGenerationForLanding()` returns
     * null whenever the owner is not Ready) and the host's own in-progress quiesce/换库 observation (a
     * restore confirm is running). This makes the not-Ready and quiesce rows of the frozen table
     * production-reachable instead of dead code. The observed facts are injectable so a focused test
     * can pin the mapping without a Compose harness.
     */
    fun onExternalNavigationRequested(
        request: ExternalNavigationRequest,
        facts: ExternalNavigationRuntimeFacts =
            ExternalNavigationRuntimeFacts.from(
                activeGeneration = ledger.activeGenerationForLanding(),
                switchingRuntime = (latestState.value as? P503AppState.BackupRestore)?.runningConfirm == true,
            ),
    ) {
        dispatch(P503UiEvent.ExternalNavigationRequested(request))
        val decision = externalNavigationDecision(latestState.value, request, facts, existingPending = visibleHeldNavigation())
        dispatch(P503UiEvent.ExternalNavigationDecisionLanded(decision))
        // P7-09 09.A fix round (B2; spec section 2.2 line 106 禁止静默丢弃): a Held/Deferred request
        // landing on a surface the reducer cannot carry the slot on (a read-only detail, the recycle
        // bin, a restore-confirm quiesce, ...) would otherwise be absorbed and VANISH. The host holds
        // it in its fallback so it stays VISIBLE (never silently discarded). The pure seam returns
        // null whenever the landed state itself carries the slot (the reducer owns it) or the request
        // routed/absorbed with nothing to hold; it flushes back into the reducer once a routable
        // surface becomes live (see `dispatch`).
        hostFallbackHeldNavigation(latestState.value, decision)?.let { held -> hostHeldNavigation = held }
    }

    /**
     * P7-09 09.A share-import CLOSED LOOP (spec sections 2.3/4; D-225; batch invariant 3): the
     * format was chosen for the HELD share. Unlike [startImportFilePick] this does NOT launch a
     * fresh SAF picker — it reads the RETAINED shared stream through the existing pipeline. The
     * retained source is taken by the held request's `deliveryId`; a non-null source seeds the
     * EXISTING `pendingImportFormat` slot and runs [runImportIntakePipeline], a null source is the
     * typed re-share case. Either way the pending slot is cleared and no format-less request is ever
     * delivered into the old pick channel (spec section 2.3 line 126).
     */
    fun selectShareImportFormat(
        format: ExternalNavigationRequest.OpenImport,
        formatId: ImportFormatId,
    ) {
        // P7-09 09.A fix round (B5; spec section 2.2 lines 107-108): check the intake single flight
        // BEFORE consuming the retained source. A refused relay must NOT `take` the handle: the
        // source and the format slot stay valid and the attempt surfaces the visible Busy, so a
        // later retry can still read the same stream (the pre-fix order consumed first and left the
        // share unrecoverable without re-sharing).
        if (!shareImportRelayAllowed(intakeBusy = coordinator.importIntakeBusy())) {
            dispatch(P503UiEvent.ImportIntakeBusyLanded)
            return
        }
        val port = ledger.shareImportSource
        val decision = shareImportTakeDecision(port?.take(format.deliveryId))
        // The re-share case releases any retained entry (idempotent no-op when already gone) and
        // lands the typed prompt; the consumed case clears the slot in the reducer and, for a real
        // source, runs the pipeline. Zero formal effect on the re-share branch.
        if (decision is ShareImportTakeDecision.ReShareRequired) {
            port?.release(format.deliveryId)
        }
        dispatch(shareImportTakeEvent(decision))
        when (decision) {
            is ShareImportTakeDecision.StartIntake -> {
                // Seed the EXISTING format slot, then run the EXISTING pipeline through the SAME
                // host admission the SAF pick uses (single reader, single parser, single intake, the
                // existing `importIntakeInFlight` single-flight — invariant 3). A concurrent second
                // intake is refused with the visible Busy, never a second pipeline.
                pendingImportFormat = formatId
                handleImportPickResult(ImportFilePickResult.Picked(decision.file), sharePath = true)
            }
            ShareImportTakeDecision.ReShareRequired -> Unit
        }
    }

    /**
     * A-PERF (D-293): reads the NEXT page of the review list and appends it. Guarded by the cursor
     * the last landing left behind: null means the list is complete, so the request is a no-op
     * rather than a re-read of the tail. D-372 batch 5: the continuation read uses the SAME scope as
     * the list on screen — a filtered list continues with the session-scoped query, and the landing
     * names that scope so it can never be appended to another scope's rows.
     */
    fun requestMoreImportReview() {
        if (!ledger.surfaces.importReviewRows) return
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val cursor = overview.importReview?.nextAfterCandidateId ?: return
        val reviewScope = landedImportReviewScope()
        // D-376 batch 3A: the continuation must use the SAME projection the first page used,
        // otherwise loading more would silently append excluded rows to a filtered list.
        val onlyExpenseAndIncome =
            overview.importSurface &&
                overview.higImportStage != HigImportStage.ENTRY &&
                overview.importOnlyExpenseAndIncome
        // The epoch of the visit this cursor belongs to: a continuation landing from an earlier
        // visit to the same scope must not append to (or move the cursor of) the current one.
        val reviewEpoch = overview.importReview?.sessionScopeEpoch ?: 0L
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    facade.queryImportReviewRows?.let { query ->
                        when (reviewScope) {
                            ImportReviewScope.All ->
                                query.queryPage(ledger.ledgerId, IMPORT_REVIEW_PAGE_SIZE, cursor)
                            is ImportReviewScope.Session ->
                                query.querySessionPage(
                                    ledger.ledgerId,
                                    reviewScope.inputRef,
                                    IMPORT_REVIEW_PAGE_SIZE,
                                    cursor,
                                    onlyExpenseAndIncome = onlyExpenseAndIncome,
                                )
                        }
                    }
                }
            scope.launch {
                if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val page = (outcome as? LeaseOutcome.Completed)?.value ?: ImportReviewRowsPageResult.Unavailable
                dispatch(P503UiEvent.AppendImportReviewPage(page, scope = reviewScope, scopeEpoch = reviewEpoch))
            }
        }
    }

    /**
     * P7-04.C: reads the candidate detail + duplicate comparison (off the UI thread), then opens
     * the detail state (main dispatcher). D-372 batch 5 adds the persisted decision draft AND the
     * explicitly remembered mapping to the SAME lease. The mapping only fills blanks, only for
     * targets still present in the current catalog and serviceable by the row's actual direction,
     * and never for a row that already carries a route. Every landing is also checked against the
     * single-detail epoch so a result for an earlier detail cannot appear on a later one.
     */
    fun selectImportCandidate(candidateId: ImportCandidateId) {
        val detailEpoch = currentImportDetailEpoch.value + 1
        currentImportDetailEpoch.value = detailEpoch
        val allowedAssetAccounts =
            cachedCatalogSnapshot
                ?.manageableAccounts
                ?.asSequence()
                ?.filter { it.kind == com.unifiedledger.domain.AccountKind.ASSET && it.active }
                ?.map { it.accountId }
                ?.toSet()
                ?: emptySet()
        val allowedExpenseCategories = options.expenseCategories.map { it.categoryId }.toSet()
        val allowedIncomeCategories = incomeOptions.incomeCategories.map { it.categoryId }.toSet()
        scope.launch(Dispatchers.Default) {
            // P7-06 06.1 (spec 4.3/4.4): one lease over the detail + duplicate reads.
            val outcome =
                ledger.leased { facade, _ ->
                    val detailQuery = facade.queryImportCandidateDetail ?: return@leased null
                    val duplicatesQuery = facade.queryImportDuplicateReviews ?: return@leased null
                    val detail = detailQuery.query(ledger.ledgerId, candidateId)
                    val duplicates = duplicatesQuery.query(ledger.ledgerId, candidateId)
                    var restoreReadFailed = false
                    val found = detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found
                    val restored =
                        found?.let { detailFound ->
                            val row = detailFound.detail.row
                            val stored =
                                try {
                                    facade.importDecisionDraft?.let { port ->
                                        when (val read = port.load(ledger.ledgerId, candidateId)) {
                                            is com.unifiedledger.application.ImportDecisionDraftReadResult.Found ->
                                                restoreDetailDraftForRow(facade, row, read.draft.input, read.draft.revision)
                                            else -> null
                                        }
                                    }
                                } catch (failure: kotlinx.coroutines.CancellationException) {
                                    throw failure
                                } catch (_: Exception) {
                                    restoreReadFailed = true
                                    null
                                }

                            fun mapping(
                                dimension: ImportMappingDimension,
                                key: String?,
                            ): ImportMappingRecord? {
                                if (key == null) return null
                                val port = facade.importMapping ?: return null
                                return try {
                                    port.readMapping(ledger.ledgerId, dimension, key)
                                } catch (failure: kotlinx.coroutines.CancellationException) {
                                    throw failure
                                } catch (_: Exception) {
                                    restoreReadFailed = true
                                    null
                                }
                            }
                            val base = stored?.form ?: ImportDecisionDraft()
                            val withMapping =
                                if (row.route != null || stored != null) {
                                    // The stored route and a restored draft are both stronger than a
                                    // mapping: the route is the authoritative decision and the
                                    // draft is a real edit, so a mapping only fills a truly fresh
                                    // form.
                                    base
                                } else {
                                    var form = base
                                    form =
                                        applyImportMappingToDraft(
                                            row,
                                            form,
                                            mapping(
                                                ImportMappingDimension.FUNDING_ACCOUNT,
                                                importMappingSemanticKey(row, ImportMappingDimension.FUNDING_ACCOUNT),
                                            ),
                                            accountAllowed = { it in allowedAssetAccounts },
                                        )
                                    val categoryDimension = importMappingDimensionForCategory(row)
                                    if (categoryDimension != null) {
                                        val categoryAllowed: (CategoryId) -> Boolean = { categoryId ->
                                            categoryId in allowedExpenseCategories || categoryId in allowedIncomeCategories
                                        }
                                        form =
                                            applyImportMappingToDraft(
                                                row,
                                                form,
                                                mapping(
                                                    categoryDimension,
                                                    importMappingSemanticKey(row, categoryDimension),
                                                ),
                                                categoryAllowed = categoryAllowed,
                                            )
                                    }
                                    form
                                }
                            if (stored == null && withMapping == ImportDecisionDraft()) {
                                null
                            } else {
                                ImportRestoredDraft(form = withMapping, revision = stored?.revision)
                            }
                        }
                    ImportDetailRestore(
                        detail = detail,
                        duplicates = duplicates,
                        draft = restored,
                        restoreReadFailed = restoreReadFailed,
                    )
                }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed) return@launch
                if (!ledger.isCurrentGeneration(outcome.generation)) return@launch
                if (currentImportDetailEpoch.value != detailEpoch) return@launch
                val payload = outcome.value ?: return@launch
                payload.draft?.revision?.let { revision ->
                    // Serialize with saves: a revision read before an in-flight save must not
                    // replace the newer revision that save just wrote.
                    importDraftSaveMutex.withLock {
                        val existing = importDraftRevisions[candidateId]
                        if (existing == null || revision > existing) {
                            importDraftRevisions[candidateId] = revision
                        }
                    }
                }
                dispatch(
                    P503UiEvent.SelectImportCandidate(
                        candidateId = candidateId,
                        detail = payload.detail,
                        duplicates = payload.duplicates,
                        restoredDraft = payload.draft?.form,
                        restoreReadFailed = payload.restoreReadFailed,
                    ),
                )
            }
        }
    }

    /**
     * D-372 batch 5: the explicit "记住账户／分类映射" action. It is only reachable from the
     * visible button and stores exactly the values validated at click time:
     * - a funding account only when the row's shape reads a funding account and the id is a real,
     *   active ASSET account in the current catalog;
     * - a category only when its direction-matched dimension is available and the id is in the
     *   current authoritative category options.
     * A credit-liability leg is never passed here, so it can never become an ordinary mapping, and
     * no provider-specific default is inferred. The route, draft and confirmation rows are never
     * touched. A read/write failure leaves the previous mapping unchanged and is surfaced.
     */
    fun rememberImportMapping(
        fundingAccountId: AccountId?,
        categoryId: CategoryId?,
    ) {
        val detailState = latestState.value as? P503AppState.ImportCandidateDetail ?: return
        val row = (detailState.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)?.detail?.row ?: return
        val request = ImportMappingRememberRequest(fundingAccountId = fundingAccountId, categoryId = categoryId)
        if (request.fundingAccountId == null && request.categoryId == null) return
        val allowedAssetAccounts =
            cachedCatalogSnapshot
                ?.manageableAccounts
                ?.asSequence()
                ?.filter { it.kind == com.unifiedledger.domain.AccountKind.ASSET && it.active }
                ?.map { it.accountId }
                ?.toSet()
                ?: emptySet()
        // Keep the two category dimensions apart: an income row may only use the income set and
        // an expense row only the expense set (never a union).
        val allowedExpenseCategories = options.expenseCategories.map { it.categoryId }.toSet()
        val allowedIncomeCategories = incomeOptions.incomeCategories.map { it.categoryId }.toSet()
        val generation = ledger.activeGenerationForLanding() ?: return
        val detailEpoch = currentImportDetailEpoch.value
        val candidateId = row.candidateId
        scope.launch(Dispatchers.Default) {
            importMappingSaveMutex.withLock {
                val outcome =
                    try {
                        ledger.leased { facade, leaseGeneration ->
                            if (leaseGeneration != generation) return@leased null
                            // The write must still belong to the detail instance the user clicked in.
                            if (currentImportDetailEpoch.value != detailEpoch) return@leased null
                            // Re-read the live row: a route may have landed while this click was
                            // queued, and an existing route always outranks a mapping.
                            val liveRow =
                                ((latestState.value as? P503AppState.ImportCandidateDetail)?.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)
                                    ?.detail
                                    ?.row
                                    ?: return@leased null
                            if (liveRow.candidateId != row.candidateId || liveRow.route != null) return@leased null
                            val port = facade.importMapping ?: return@leased null
                            // One clock sample and one definitive list for the whole click. An invalid
                            // requested family invalidates the sibling too, so the caller can never
                            // save one and claim the pair succeeded.
                            val plan =
                                planImportMappingRemember(
                                    row = liveRow,
                                    request = request,
                                    updatedAt = ledger.ledgerClock.now().toString(),
                                    assetAccountAllowed = { it in allowedAssetAccounts },
                                    expenseCategoryAllowed = { it in allowedExpenseCategories },
                                    incomeCategoryAllowed = { it in allowedIncomeCategories },
                                )
                            if (plan.invalidRequested) {
                                return@leased com.unifiedledger.application.ImportMappingWriteResult.InvalidTarget
                            }
                            if (plan.records.isEmpty()) return@leased null
                            // Exactly one batch call: both families share one transaction.
                            port.recordMappings(ledger.ledgerId, plan.records)
                        }
                    } catch (failure: kotlinx.coroutines.CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        // A thrown write (including a trigger/DB failure) is a typed failure to the
                        // user; the batch transaction has rolled back both families.
                        null
                    }
                scope.launch {
                    if (!ledger.isCurrentGeneration(generation)) return@launch
                    if (currentImportDetailEpoch.value != detailEpoch) return@launch
                    val saved =
                        outcome is LeaseOutcome.Completed &&
                            outcome.value == com.unifiedledger.application.ImportMappingWriteResult.Recorded
                    dispatch(P503UiEvent.ImportMappingRememberResult(candidateId, saved))
                }
                Unit
            }
        }
    }

    /** The row behind a candidate on the current surface (overview list or the open detail). */
    fun importReviewRowForCandidate(candidateId: ImportCandidateId): com.unifiedledger.application.ImportReviewRow? =
        when (val current = latestState.value) {
            is P503AppState.OverviewEmpty -> current.importReview?.rows?.firstOrNull { it.candidateId == candidateId }
            is P503AppState.ImportCandidateDetail -> {
                val detailRow = (current.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)?.detail?.row
                if (detailRow?.candidateId == candidateId) {
                    detailRow
                } else {
                    current.overview.importReview
                        ?.rows
                        ?.firstOrNull { it.candidateId == candidateId }
                }
            }
            else -> null
        }

    /** The current selection set of the surface that owns the candidate. */
    fun importSelectionContains(candidateId: ImportCandidateId): Boolean =
        when (val current = latestState.value) {
            is P503AppState.OverviewEmpty -> current.importReview?.selectedCandidateIds?.contains(candidateId) == true
            is P503AppState.ImportCandidateDetail ->
                current.overview.importReview
                    ?.selectedCandidateIds
                    ?.contains(candidateId) == true
            else -> false
        }

    /**
     * D-372 batch 5: toggles one row in the UI and persists the user's EXPLICIT choice. The reducer
     * runs first (the UI must answer immediately); the write then records
     * `(ledger, input_ref, record_ordinal)` inside a lease. A row with no session ordinal (legacy
     * source-only row) or an unwired port keeps the in-memory behavior — nothing pretends to be
     * saved. The write can never select a confirmed duplicate (the store and its trigger refuse).
     */
    fun toggleImportCandidateSelection(candidateId: ImportCandidateId) {
        dispatch(P503UiEvent.ToggleImportCandidateSelection(candidateId))
        val generation = ledger.activeGenerationForLanding() ?: return
        scope.launch(Dispatchers.Default) {
            importSelectionSaveMutex.withLock {
                // Re-read under the lock: the persisted value is the user's latest visible choice,
                // never a stale value captured before a second toggle.
                val row = importReviewRowForCandidate(candidateId) ?: return@withLock
                val ordinal = row.sessionRecordOrdinal ?: return@withLock
                val inputRef = row.sourceInputRef
                val selected = importSelectionContains(candidateId)
                ledger.leased { facade, leaseGeneration ->
                    if (leaseGeneration != generation) return@leased null
                    facade.importSessionSelection?.recordSelection(ledger.ledgerId, inputRef, ordinal, selected)
                }
                Unit
            }
        }
    }

    /**
     * Persists the open candidate's draft from the CURRENT form. The draft is user input only, so
     * this never authorizes anything: the confirm gate still decides. Only the six expressible
     * shapes are saved; a non-blank mixed leg that cannot be parsed losslessly at the resolved
     * target precision refuses the whole save with a visible error (blank legs remain legal). A
     * stale revision is retried once against the current row before the typed failure is left as
     * "keep the form".
     */
    fun persistImportDecisionDraft() {
        val detailState = latestState.value as? P503AppState.ImportCandidateDetail ?: return
        // A real conflict means another editor advanced the stored revision. Keep the local form
        // and stop auto-saving until the user explicitly reopens; a blind revision retry would
        // overwrite that external edit.
        if (detailState.importDraftConflict) return
        val row = (detailState.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)?.detail?.row ?: return
        // Only the mixed shape needs exact leg parsing; the other five persist their ids without a
        // currency, so a missing precision never blocks the rest of the draft. A non-blank mixed
        // leg that cannot be parsed losslessly at the resolved target precision refuses the whole
        // save with a visible error and keeps the local form (and the prior stored draft) intact.
        val currency = importDraftCurrencyForRow(row)
        val formForSave = detailState.form
        val plan = legacyImportDraftSavePlan(cachedCatalogSnapshot, cachedAuthoritativeCatalog, row, formForSave, ledger.parseAmount, currency)
        if (plan is ImportLegacyDraftSavePlan.Invalid) {
            dispatch(P503UiEvent.ImportDraftSaveResult(row.candidateId, conflict = false, error = plan.message))
            return
        }
        val input = (plan as? ImportLegacyDraftSavePlan.Ready)?.input ?: return
        val generation = ledger.activeGenerationForLanding() ?: return
        val detailEpoch = currentImportDetailEpoch.value
        val candidateId = row.candidateId
        scope.launch(Dispatchers.Default) {
            var outcome: LeaseOutcome<com.unifiedledger.application.ImportDecisionDraftWriteResult?>? = null
            var ticket: ImportDraftPersistenceTicket? = null
            importDraftSaveMutex.withLock {
                // Read the expected revision INSIDE the serialized section: a preceding save of
                // this same form has already advanced the cache, so rapid typing does not look
                // like an external conflict. A genuinely external edit still fails the CAS.
                val expectedRevision = importDraftRevisions[candidateId]
                ticket = ImportDraftPersistenceTicket(ledger.ledgerId, candidateId, generation, detailEpoch, expectedRevision)
                val result =
                    ledger.leased { facade, leaseGeneration ->
                        if (leaseGeneration != generation) return@leased null
                        val port = facade.importDecisionDraft ?: return@leased null
                        port.save(
                            ledger.ledgerId,
                            candidateId,
                            input,
                            expectedRevision,
                            ledger.ledgerClock.now().toString(),
                        )
                    }
                outcome = result
                if (result is LeaseOutcome.Completed) {
                    val landed = result.value
                    if (landed is com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved) {
                        importDraftRevisions[candidateId] = landed.revision
                    }
                }
            }
            scope.launch {
                val currentOutcome = outcome ?: return@launch
                val currentTicket = ticket ?: return@launch
                if (currentOutcome !is LeaseOutcome.Completed) return@launch
                if (!ledger.isCurrentGeneration(currentOutcome.generation)) return@launch
                if (currentImportDetailEpoch.value != detailEpoch) return@launch
                val landed = currentOutcome.value ?: return@launch
                val stillShown = (latestState.value as? P503AppState.ImportCandidateDetail)?.candidateId == candidateId
                if (!importDraftResultMayLand(currentTicket, ledger.ledgerId, currentOutcome.generation, detailEpoch, ledger.isCurrentGeneration(currentOutcome.generation), stillShown)) {
                    return@launch
                }
                // A real conflict: do NOT re-read and overwrite. Keep the local form; the reducer
                // shows the explicit reopen prompt and auto-saving pauses.
                if (landed is com.unifiedledger.application.ImportDecisionDraftWriteResult.RevisionConflict) {
                    dispatch(P503UiEvent.ImportDraftSaveResult(candidateId, conflict = true))
                } else if (landed is com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved) {
                    val currentForm = (latestState.value as? P503AppState.ImportCandidateDetail)?.form
                    if (currentForm == formForSave) {
                        dispatch(P503UiEvent.ImportDraftSaveResult(candidateId, conflict = false, error = null))
                    }
                }
            }
        }
    }

    /**
     * D-372 batch 5: one typed decision-field edit. The reducer owns the form; this wrapper also
     * persists the resulting draft inside a lease. A failed save is not destructive: the form stays
     * on screen with every field, so the user can retry (only a landed `Saved` advances the token).
     */
    fun updateImportDecisionField(update: ImportDecisionFieldUpdate) {
        dispatch(P503UiEvent.UpdateImportDecisionField(update))
        persistImportDecisionDraft()
    }

    /**
     * P7-04.C: submits one duplicate review to the core use case (spec sections 3.2.1/6.2). The
     * request shape follows the frozen core contract: candidate id + expected fingerprint from
     * the detail's first unreviewed comparison row, the frozen three-value decision set, the fixed
     * reason token/reviewer reference, `reviewedAt`/`generatedAt` sampled once from the injected
     * LedgerClock (Q09.4 — a review is a processing/audit time, never a source time), and a fresh
     * requestId/reviewId/historyId UUIDv7 triple per intent (claim-gated; replay/conflict paths
     * never consume ids). The result returns with the refreshed list/detail/duplicates.
     * P704D-SPEC-02 (final delta): a guarded run body — an execution throw becomes the typed
     * UI-owned failure event (review/refresh null + `IMPORT_REVIEW_SUBMIT_UNAVAILABLE`), the
     * store's claim transaction having rolled back (zero writes, retryable); the single-flight
     * slot always releases.
     */
    fun submitImportDuplicateReview(decision: ImportDuplicateReviewUiDecision) {
        val detailState = latestState.value as? P503AppState.ImportCandidateDetail ?: return
        val target = importDuplicateReviewTarget(detailState.duplicates) ?: return
        if (!ledger.surfaces.importDuplicateReview) return
        // D-372 batch 5: the review's list re-read is issued for the scope the carried overview is
        // showing. Under a session filter the whole-list read would put the ledger's rows behind the
        // filter, so the captured session rows are handed back unchanged instead — the review's own
        // merge still updates the one row it changed, and no cross-scope payload ever lands.
        val carriedReviewScope = detailState.overview.importReview?.currentImportReviewScope() ?: ImportReviewScope.All
        val carriedRows =
            detailState.overview.importReview
                ?.rows
                .orEmpty()
        val ids = ledger.importDuplicateReviewIds() ?: return
        val now = ledger.ledgerClock.now().toString()
        val request =
            ImportDuplicateReviewRequest(
                identity = ImportRequestIdentity(ledger.ledgerId, ids.requestId),
                candidateId = target.duplicateCandidateId,
                expectedComparisonFingerprint = target.comparisonFingerprint,
                decision = decision.coreStatus,
                reasonToken = IMPORT_DUPLICATE_REVIEW_REASON_TOKEN,
                reviewedAt = now,
                reviewerReference = IMPORT_DUPLICATE_REVIEWER_REFERENCE,
                generatedAt = now,
                reviewId = ids.reviewId,
                historyId = ids.historyId,
            )
        // Single flight (期间禁重复提交): the reducer's reviewPending marker absorbs duplicate
        // events; the coordinator guard blocks a duplicate host submission.
        coordinator.submitImportDuplicateReviewOnce {
            scope.launch(Dispatchers.Default) {
                // P704D-SPEC-02 (final delta, the same-pattern prevention as the batch runs): the
                // guarded body keeps the review's single-flight slot always releasable — both
                // paths release it in their main-dispatcher hop. An execution throw becomes the
                // typed UI-owned failure event (the core never returned a verdict; the store's
                // claim transaction rolled back — zero writes), never a stranded reviewPending
                // marker or a leaked slot. The failure path passes no refresh payload (保留旧载荷, F1): the failed submission changed nothing, so a re-read adds nothing —
                // the banner explains and a retried success re-reads on its own (registered
                // choice: 保守不重读).
                // P7-06 06.1 (spec 4.3/4.4): the review write and its re-reads share one lease;
                // the captured generation gates the landing. An execution throw keeps the frozen
                // typed UI-owned failure (review/refresh null + IMPORT_REVIEW_SUBMIT_UNAVAILABLE).
                val outcome =
                    runCatching {
                        ledger.leased { facade, _ ->
                            val review = facade.importDuplicateReview!!.execute(request)
                            val rows =
                                if (carriedReviewScope == ImportReviewScope.All) {
                                    facade.queryImportReviewRows?.query(ledger.ledgerId) ?: ImportReviewRowsResult.Unavailable
                                } else {
                                    ImportReviewRowsResult.Rows(carriedRows)
                                }
                            val detail = facade.queryImportCandidateDetail?.query(ledger.ledgerId, detailState.candidateId)
                            val duplicates = facade.queryImportDuplicateReviews?.query(ledger.ledgerId, detailState.candidateId)
                            ImportDuplicateReviewRefresh(rows, detail, duplicates) to review
                        }
                    }.getOrElse { LeaseOutcome.NotReady }
                // Back on the main dispatcher: release the slot and dispatch serially (P704C-SPEC-01/QUAL-02).
                scope.launch {
                    coordinator.importDuplicateReviewCompleted()
                    when (outcome) {
                        is LeaseOutcome.Completed ->
                            if (ledger.isCurrentGeneration(outcome.generation)) {
                                dispatch(P503UiEvent.ImportDuplicateReviewResult(outcome.value.second, outcome.value.first))
                            }
                        LeaseOutcome.NotReady ->
                            dispatch(
                                P503UiEvent.ImportDuplicateReviewResult(
                                    review = null,
                                    refresh = null,
                                    uiFailureCode = IMPORT_REVIEW_SUBMIT_UNAVAILABLE,
                                ),
                            )
                    }
                }
            }
        }
    }

    /**
     * D-372 batch 2c: appends one repair route from the candidate detail. The action is explicit
     * (its own button), uses the detail form's already-selected category/account values, samples
     * the LedgerClock once, mints one fresh request id, and runs the claim-first append inside the
     * same lease as the post-write detail/list re-read. The graph generation is checked before the
     * result lands; a lost lease or a thrown append becomes the typed UI failure and the single
     * flight always releases.
     */
    fun submitImportRoute(kind: com.unifiedledger.application.ImportRouteKind) {
        val detailState = latestState.value as? P503AppState.ImportCandidateDetail ?: return
        val detailRow =
            (detailState.detail as? com.unifiedledger.application.ImportCandidateDetailResult.Found)
                ?.detail
                ?: return
        val row = detailRow.row
        if (!ledger.surfaces.importRouteRepair) return
        // D-372 batch 3 C1: the refund verdict comes from the SAME open detail read the user saw,
        // so the append can never name an original the preview did not show.
        val routing = detailRow.refundRouting
        if (!importRouteAppendAllowed(detailState, row)) return
        // The append only creates the shape this row's verdict authorizes now — a first revision,
        // or the explicit re-save of a stale refund revision. Never a second-ended
        // transfer and never a refund kind the relation verdict did not name.
        if (importRouteAuthorizedKind(row, routing) != kind) return
        val offer = importRefundRouteOffer(row, routing)
        // A linked refund stores NO category (it inherits the original's at confirmation) and
        // carries the authorized original; every other shape keeps the detail form's category.
        val isLinkedRefund = kind == com.unifiedledger.application.ImportRouteKind.REFUND_RECEIPT
        val categoryId: com.unifiedledger.domain.CategoryId? =
            if (isLinkedRefund) {
                null
            } else {
                detailState.form.categoryId ?: return
            }
        val originalTransactionId: com.unifiedledger.domain.TransactionId? =
            if (isLinkedRefund) {
                val linked = offer as? ImportRefundRouteOffer.Linked ?: return
                com.unifiedledger.domain.TransactionId(linked.originalTransactionId)
            } else {
                null
            }
        val fundingAccountId = detailState.form.fundingAccountId ?: return
        val requestId = ledger.importRouteRequestId() ?: return
        // QC-2C: validate EVERYTHING and capture the graph generation BEFORE the start event.
        // A busy slot or an early return therefore never leaves the detail marked "saving".
        val intentGeneration = ledger.activeGenerationForLanding() ?: return
        if (coordinator.importRouteBusy()) return
        val request =
            com.unifiedledger.application.ImportRouteRevisionRequest(
                identity = com.unifiedledger.application.ImportRequestIdentity(ledger.ledgerId, com.unifiedledger.application.ImportRequestId(requestId)),
                candidateId = row.candidateId,
                expectedContentHash = row.contentHash,
                routeKind = kind,
                categoryId = categoryId,
                fundingAccountId = fundingAccountId,
                originalTransactionId = originalTransactionId,
                reviewFlags = importRouteRepairReviewFlags(row, routing),
                // A first revision was authorized against no route (0); an explicit re-save
                // CASes against the sequence THIS detail observed, so a concurrent
                // writer still fails typed with SPINE_ROUTE_SEQUENCE_STALE instead of stacking a
                // stale revision.
                expectedLatestSequence = importRouteExpectedSequence(row),
                createdAt = ledger.ledgerClock.now().toString(),
            )
        // One main-scope coroutine owns the whole intent: the slot is acquired INSIDE it (so a
        // cancelled launch owns nothing), the heavy write/read runs in withContext(Default), and
        // the single `finally` releases the slot on every exit path.
        scope.launch {
            // A late-scheduled coroutine must bind to the detail object the user tapped and the
            // graph generation it was captured under; otherwise it could mark detail B as saving.
            if (latestState.value !== detailState) return@launch
            if (!ledger.isCurrentGeneration(intentGeneration)) return@launch
            if (!coordinator.tryAcquireImportRoute()) return@launch
            try {
                // Re-check after acquiring the slot (defensive, same main thread).
                if (latestState.value !== detailState) return@launch
                // Inside the try so even a synchronous dispatch failure reaches the finally and
                // releases the slot.
                dispatch(P503UiEvent.SubmitImportRoute(kind))
                val lease: LeaseOutcome<RouteWorkOutcome>? =
                    withContext(Dispatchers.Default) {
                        try {
                            ledger.leased { facade, leaseGeneration ->
                                // The generation is checked INSIDE the lease BEFORE execute: an
                                // intent captured before a reopen must never write into the new
                                // graph even if the coordinator slot survived.
                                if (leaseGeneration != intentGeneration) {
                                    RouteWorkOutcome(generationMismatch = true)
                                } else {
                                    val result = facade.replaceImportCandidateRoute!!.execute(request)
                                    val detail =
                                        try {
                                            facade.queryImportCandidateDetail?.query(ledger.ledgerId, row.candidateId)
                                        } catch (failure: kotlinx.coroutines.CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            null
                                        }
                                    val duplicates =
                                        try {
                                            facade.queryImportDuplicateReviews?.query(ledger.ledgerId, row.candidateId)
                                        } catch (failure: kotlinx.coroutines.CancellationException) {
                                            throw failure
                                        } catch (_: Exception) {
                                            null
                                        }
                                    RouteWorkOutcome(result = result, detail = detail, duplicates = duplicates)
                                }
                            }
                        } catch (failure: kotlinx.coroutines.CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            null
                        }
                    }
                val work =
                    when (lease) {
                        is LeaseOutcome.Completed -> lease.value
                        LeaseOutcome.NotReady -> RouteWorkOutcome(leaseUnavailable = true)
                        null -> RouteWorkOutcome(leaseUnavailable = true)
                    }
                // The original generation must still be current at landing; a reopen drops the
                // stale result entirely.
                if (!ledger.isCurrentGeneration(intentGeneration)) return@launch
                if (work.generationMismatch) return@launch
                // Unknown outcome or an unconfirmed post-write read: one targeted detail read
                // (never a list/whole-ledger read) proves whether the route exists, so a
                // possibly-landed append is not retried under a fresh request id.
                val needsProbe =
                    work.leaseUnavailable ||
                        (
                            work.result != null &&
                                work.detail !is com.unifiedledger.application.ImportCandidateDetailResult.Found
                        )
                val probeLease =
                    if (needsProbe) {
                        withContext(Dispatchers.Default) {
                            try {
                                ledger.leased { facade, _ ->
                                    facade.queryImportCandidateDetail?.query(ledger.ledgerId, row.candidateId)
                                }
                            } catch (failure: kotlinx.coroutines.CancellationException) {
                                throw failure
                            } catch (_: Exception) {
                                null
                            }
                        }
                    } else {
                        null
                    }
                val probedDetail = (probeLease as? LeaseOutcome.Completed)?.value
                // A probe can be slow; re-check the original generation AFTER it and BEFORE the
                // dispatch so a reopen during the probe still drops the stale landing.
                if (!ledger.isCurrentGeneration(intentGeneration)) return@launch
                val finalDetail =
                    if (work.detail is com.unifiedledger.application.ImportCandidateDetailResult.Found) {
                        work.detail
                    } else {
                        probedDetail
                    }
                if (work.leaseUnavailable) {
                    // Delivered even when another detail is open: the reducer merges this row into
                    // the list and shows the list notice; the CAS gate has already made a second
                    // append impossible, so no same-detail host restriction is needed.
                    dispatch(
                        P503UiEvent.ImportRouteResult(
                            candidateId = row.candidateId,
                            detail = finalDetail,
                            writeOutcomeUnknownCode = IMPORT_ROUTE_WRITE_OUTCOME_UNKNOWN,
                        ),
                    )
                } else {
                    dispatch(
                        P503UiEvent.ImportRouteResult(
                            candidateId = row.candidateId,
                            result = work.result,
                            detail = finalDetail,
                            duplicates = work.duplicates,
                            readFailureCode =
                                if (finalDetail is com.unifiedledger.application.ImportCandidateDetailResult.Found) {
                                    null
                                } else {
                                    IMPORT_ROUTE_READ_AFTER_WRITE_FAILED
                                },
                        ),
                    )
                }
            } finally {
                coordinator.importRouteAppendCompleted()
            }
        }
    }

    /**
     * D-372 batch 2c: re-reads ONLY the open candidate's detail (plus its duplicate comparison)
     * to confirm whether a possibly-landed append exists. No list page read and no whole-ledger
     * read; the landing is generation-guarded and stays on the same candidate.
     */
    fun reloadImportRouteDetail() {
        val detailState = latestState.value as? P503AppState.ImportCandidateDetail ?: return
        if (detailState.routeReloadPending) return
        val candidateId = detailState.candidateId
        val intentGeneration = ledger.activeGenerationForLanding() ?: return
        // Marks the re-read in flight before any read; every exit below clears it through the
        // reducer's landing event. Capture the state AFTER the start event: the reducer returns a
        // copied instance (routeReloadPending=true), so guarding against the pre-dispatch object
        // would drop every legitimate result.
        dispatch(P503UiEvent.ReloadImportRouteDetail)
        val reloadState = latestState.value
        scope.launch {
            try {
                val lease: LeaseOutcome<Pair<com.unifiedledger.application.ImportCandidateDetailResult?, com.unifiedledger.application.ImportDuplicateReviewsResult?>>? =
                    withContext(Dispatchers.Default) {
                        try {
                            ledger.leased { facade, _ ->
                                // Targeted only: this candidate's detail and duplicate comparison.
                                val detail = facade.queryImportCandidateDetail?.query(ledger.ledgerId, candidateId)
                                val duplicates = facade.queryImportDuplicateReviews?.query(ledger.ledgerId, candidateId)
                                detail to duplicates
                            }
                        } catch (failure: kotlinx.coroutines.CancellationException) {
                            throw failure
                        } catch (_: Exception) {
                            null
                        }
                    }
                // Every result — success or failure — binds to the original generation and the
                // same detail object, so a late A→B→A round cannot clear or land on B's state.
                if (latestState.value !== reloadState) return@launch
                if (!ledger.isCurrentGeneration(intentGeneration)) return@launch
                val completed = lease as? LeaseOutcome.Completed
                if (completed != null && ledger.isCurrentGeneration(completed.generation)) {
                    dispatch(
                        P503UiEvent.ImportRouteDetailReloaded(
                            candidateId = candidateId,
                            detail = completed.value.first,
                            duplicates = completed.value.second,
                        ),
                    )
                } else {
                    dispatch(
                        P503UiEvent.ImportRouteDetailReloaded(
                            candidateId = candidateId,
                            detail = null,
                            uiFailureCode = IMPORT_ROUTE_RELOAD_UNAVAILABLE,
                        ),
                    )
                }
            } catch (failure: Throwable) {
                scope.launch(kotlinx.coroutines.NonCancellable) {
                    if (latestState.value === reloadState) {
                        dispatch(
                            P503UiEvent.ImportRouteDetailReloaded(
                                candidateId = candidateId,
                                detail = null,
                                uiFailureCode = IMPORT_ROUTE_RELOAD_UNAVAILABLE,
                            ),
                        )
                    }
                }
                throw failure
            }
        }
    }

    /**
     * P7-04.C (P704SPEC-12): opens the 整组确认页 by enumerating the current pick session's
     * suspected-duplicate group. The enumeration decision itself is the pure, JVM-tested
     * [enumerateImportDuplicateGroupItems] (P704C-SPEC-05): per candidate every
     * EXACT_BUSINESS_TUPLE/DEFERRED row (subject handle = the session handle) becomes one item
     * carrying its privacy-safe comparison snapshot, and any typed read failure aborts the
     * enumeration with the typed list-failure banner (never a silently partial group). The
     * enumeration is single-flight; the outcome is dispatched back on the main dispatcher.
     *
     * P7-04 B1/B4 windowed read (design D-5/D-6): the members no longer come from the review list
     * state. When the composition wires the member-page reads — the session-scoped candidate page
     * ([P503LedgerFacade.queryImportReviewRows]) and
     * [P503LedgerFacade.queryImportDuplicateReviewsForSessionMemberPage] — plus the whole-group
     * count, the round reads ONE PAGE OF MEMBERS at a time straight from the session slice and feeds
     * each page's candidate rows to the UNCHANGED [enumerateImportDuplicateGroupItems]: the card
     * enumerates the whole group even when the list state holds only its first page (the 20k device
     * run's empty member set). The member page's CURSOR ends the round, never a short page — a
     * window whose candidates carry no duplicate yields no rows while members remain. Every other
     * root keeps the pre-D-5 round verbatim: legacy constructions wire not all of these reads, so
     * the list-state member source with the keyset session-page loop and the P7-05 whole-session /
     * per-candidate read behind it stays their round. (Both product roots — Android at the D-5
     * batch, desktop at the D-5 handoff wiring — now take the member-page path.)
     * [importGroupEnumerationMemberSource] is that choice, pure and separately asserted.
     *
     * B6 first-window batch (D-280, spec `docs/specs/archive/2026-11-04-b6-group-card-paged-
     * enumeration-design.md` §3.3 首窗事件落盘后立即开卡): the batch path is PAGED and every window
     * leaves the worker as its OWN main-dispatcher hop (R2-5: no worker-thread reduce), so the
     * card opens on the FIRST keyset page — header + batch switch + first window, the measured
     * 用户可见组卡首响应 — instead of after the whole round. The three hop shapes are the pure
     * [importGroupEnumerationFirstWindowEvents] / [importGroupEnumerationContinuationEvents] /
     * [importGroupEnumerationRoundEndEvents] seams; their ORDER is the dispatch discipline (the
     * Start BEFORE the continuation landings — the reverse would let the Start replacement wipe
     * them) and the FIFO main-dispatcher queue keeps them in keyset order. The explicit progress
     * line keeps rendering while [P503UiEvent.ImportGroupEnumerationCompleted] has not landed:
     * that event moves to the LAST page, so the line's flip timing is unchanged (spec §3.3). All
     * pages run inside ONE [ledger.leased] window (spec §2.5: the whole paging round shares the
     * unpaginated read's snapshot-consistency semantics and connection-hold shape), each page
     * feeds the UNCHANGED pure function (its typed abort applies per page and voids the WHOLE
     * round, spec §2.3). The header's 共 N 条 binds to the count query
     * ([P503LedgerFacade.countImportDuplicateCandidatesForSession]), the WHOLE-group total. The
     * confirm action still authorizes the whole group: its gate is the single-flight slot, which
     * is released only with the paging round (spec §3.4).
     */
    fun startImportDuplicateGroupDisposition() {
        val overviewState = latestState.value as? P503AppState.OverviewEmpty ?: return
        val view = overviewState.importReview ?: return
        // D-372 batch 5: the group binds to the ACTIVE session — the explicitly opened
        // handle, else the last pick in this process. Without this a session restored from the
        // management entry (which has no `lastIntakeSession` after a restart) could open a card
        // for the wrong session, or none at all.
        val sessionInputRef = activeImportSessionInputRef(view) ?: return
        // B6 group-card paging batch (D-280, review R2-7): the exhaustion bound reads the SAME
        // value the pages are cut with - captured from the implementation through the leased
        // facade below (the raw facade is lease-gated by design). The constant is only the
        // defensive fallback for a wired-but-unbounded legacy surface.
        var pageQueryPageSize = 200L
        // B6 group-card paging batch (D-280, review R2-12): the card state AT ROUND START. The
        // first window's hop must distinguish "fresh round (the card was never open - opening it
        // is the round's JOB)" from "the user closed the card mid-round (the round must NOT
        // resurrect it)". Both read null once the card is closed, so the round-start capture is
        // the discriminator.
        val cardWasOpenAtRoundStart =
            (latestState.value as? P503AppState.OverviewEmpty)
                ?.importReview
                ?.groupDisposition
                ?.inputRef == sessionInputRef
        // P704C-SPEC-01/QUAL-02: the enumeration is single-flight — a double tap must not
        // interleave two enumerations (two Start events would race the page state).
        coordinator.startImportDuplicateGroupDispositionOnce {
            // P7-05: the progress marker lands on the main dispatcher before the enumeration
            // runs (the dispatch discipline of every other host event).
            // D-329 diagnostic: the round entered the single-flight slot — every traced line
            // below presupposes this one; a missing line means the slot never opened.
            StartupTrace.emit("group.round start")
            dispatch(P503UiEvent.ImportGroupEnumerationStarted)
            scope.launch(Dispatchers.Default) {
                // P704D-SPEC-03 (C-batch leak-pattern prevention): the guarded body keeps the
                // enumeration's single-flight slot always releasable — the finally hop releases
                // it and dispatches the typed outcome on the main dispatcher regardless of how
                // the run ended.
                // B6 first-window (D-280 §3.3): firstOrdinal tracks the whole-group position of
                // the next page across the loop; a typed failure at ANY page aborts the whole
                // enumeration (the flag) and the round-end hop closes whatever the first window
                // already opened — the landed prefix is never left on screen as a smaller group
                // (§2.3).
                var enumerationFailed = false
                // R2-1: whether any window landed. A round that lands none is the typed-failure
                // round (the count/page contract violation), exactly like the unpaged shape.
                var anyPageLanded = false
                var totalCount = 0
                // P7-06 06.1 (D-176; spec 4.3/4.4): the enumeration reads run under one lease; the
                // captured generation gates every landing hop below.
                var enumerationGeneration: Generation? = null

                fun cardStillOpen(): Boolean =
                    (latestState.value as? P503AppState.OverviewEmpty)
                        ?.importReview
                        ?.groupDisposition
                        ?.inputRef == sessionInputRef

                // B6 first-window (D-280 review R2-5): the dispatch discipline — ONE main-dispatcher
                // hop per window, never a worker-thread reduce. The hop re-checks the round's
                // generation (a superseded graph discards this window's payload, P706-A07) and reads
                // `cardStillOpen()` AT HOP TIME; the pure seams own the rest of the decision.
                // ORDER DEPENDS ON THIS SCOPE STAYING SINGLE-THREADED: `scope` is the composition's
                // main-dispatcher scope, so queueing order equals program order across every window
                // hop. Never swap it for a multi-threaded dispatcher — the Start-first invariant
                // (and with it the ordinal append order) would stop holding.
                fun dispatchEnumerationHop(events: (cardStillOpen: Boolean) -> List<P503UiEvent>) {
                    scope.launch {
                        if (enumerationGeneration != null && !ledger.isCurrentGeneration(enumerationGeneration)) {
                            // D-329 diagnostic: the hop's silent stale-generation return — the
                            // discard path the round trace must make visible.
                            StartupTrace.emit("group.round hopRun gen=stale")
                            return@launch
                        }
                        StartupTrace.emit("group.round hopRun gen=current")
                        events(cardStillOpen()).forEach(::dispatch)
                    }
                }

                // B6 first-window (spec §3.3): queue THIS window's hop — the first window opens
                // the card (Start with its items + the count query's whole-group total), every
                // later window appends at its whole-group ordinal. Both moments read the round-start
                // card capture, so a card the user closed mid-round is never resurrected
                // (R2-12/R2-13).
                fun landWindow(
                    items: List<ImportDuplicateGroupDispositionItem>,
                    firstOrdinal: Int,
                ) {
                    val windowTotal = totalCount
                    val opensCard = !anyPageLanded
                    // D-329 diagnostic: the hop QUEUED — worker-side, before any main-thread
                    // wait. Paired with the hop's own line, the queue-vs-run split is visible.
                    StartupTrace.emit(
                        "group.round windowQueued kind=" +
                            (if (opensCard) "first" else "continuation") +
                            " ordinal=$firstOrdinal items=${items.size}",
                    )
                    anyPageLanded = true
                    dispatchEnumerationHop { stillOpen ->
                        if (opensCard) {
                            importGroupEnumerationFirstWindowEvents(sessionInputRef, items, windowTotal, cardWasOpenAtRoundStart, stillOpen)
                        } else {
                            importGroupEnumerationContinuationEvents(sessionInputRef, items, firstOrdinal, stillOpen)
                        }
                    }
                }
                try {
                    val leased =
                        ledger.leased { facade, generation ->
                            enumerationGeneration = generation
                            // P7-04 B1/B4 windowed read (D-5/D-6): the round's member SOURCE.
                            // The member-page path is taken only when every read it needs is
                            // wired; every other root (legacy constructions wire not all of them)
                            // keeps the pre-D-5 round verbatim.
                            val source =
                                importGroupEnumerationMemberSource(
                                    memberPageQuery = facade.queryImportReviewRows,
                                    memberReviewPageQuery = facade.queryImportDuplicateReviewsForSessionMemberPage,
                                    countQuery = facade.countImportDuplicateCandidatesForSession,
                                )
                            if (source is ImportGroupEnumerationMemberSource.MemberPages) {
                                // The 共 N 条 header keeps binding to the count query, never to
                                // the landed items: the member pages only grow the card.
                                val count = source.countQuery.query(ledger.ledgerId, sessionInputRef)
                                if (count == null) {
                                    // D-329 diagnostic: the whole-group total never resolved —
                                    // the typed-failure round, traceable here instead of silence.
                                    StartupTrace.emit("group.round count shape=value=null")
                                    enumerationFailed = true
                                    return@leased
                                }
                                totalCount = count.toInt()
                                // D-329 diagnostic: the round's shape number — it drives the
                                // paging loop length and the header's 共 N 条.
                                StartupTrace.emit("group.round count shape=value=$count")
                                // D-5/D-6: the member CANDIDATE page's cursor drives the
                                // round. A page can be short — its candidates may carry no
                                // duplicate at all, so the window yields no member rows — while
                                // the keyset still has members left; `rows.size < pageSize` would
                                // end the group early, so only a null cursor ends it.
                                // BOTH reads get the same cursor AND the same page size: one
                                // candidate window holds at most that many members, so the review
                                // page always covers every member the window can enumerate. The
                                // size is bound ONCE here so the two calls can never drift apart.
                                val memberPageSize = IMPORT_REVIEW_GROUP_MEMBER_PAGE_SIZE
                                var afterCursor: String? = null
                                var firstOrdinal = 1
                                while (true) {
                                    val memberPage =
                                        source.memberPageQuery.querySessionPage(
                                            ledger.ledgerId,
                                            sessionInputRef,
                                            memberPageSize,
                                            afterCursor,
                                        )
                                    val reviewPage =
                                        source.memberReviewPageQuery.query(
                                            ledger.ledgerId,
                                            sessionInputRef,
                                            memberPageSize,
                                            afterCursor,
                                        )
                                    // D-329 diagnostic: the per-page read milestone. A short page
                                    // is normal (members without duplicates yield an empty window,
                                    // never exhaustion); only a null cursor ends the round.
                                    StartupTrace.emit(
                                        when (val pageResult = memberPage) {
                                            is ImportReviewRowsPageResult.Page -> {
                                                val cursor =
                                                    if (pageResult.nextAfterCandidateId == null) "exhausted" else "present"
                                                "group.round memberPage rows=${pageResult.rows.size} cursor=$cursor"
                                            }
                                            ImportReviewRowsPageResult.Unavailable ->
                                                "group.round memberPage cursor=unavailable"
                                        },
                                    )
                                    val window =
                                        enumerateImportDuplicateGroupMemberWindow(sessionInputRef, memberPage, reviewPage)
                                    when (val enumeration = window.enumeration) {
                                        ImportDuplicateGroupEnumeration.ReadFailed -> {
                                            enumerationFailed = true
                                            return@leased
                                        }
                                        is ImportDuplicateGroupEnumeration.Ready -> {
                                            // D-5 window cap: a member page bounds the READ, never
                                            // the LANDING — one member can carry the whole group
                                            // (the 20k fixture is one member with 20000 duplicate
                                            // rows), so this page's items land as bounded windows.
                                            // S1's hop discipline is unchanged: each window leaves
                                            // the worker as its OWN main-dispatcher hop at its
                                            // whole-group ordinal, and the ordinal advances across
                                            // the windows.
                                            val itemWindows =
                                                importDuplicateGroupItemWindows(
                                                    enumeration.items,
                                                    IMPORT_REVIEW_GROUP_WINDOW_ITEMS,
                                                )
                                            itemWindows.forEach { itemWindow ->
                                                landWindow(itemWindow, firstOrdinal)
                                                firstOrdinal += itemWindow.size
                                            }
                                        }
                                    }
                                    afterCursor = window.nextAfterCandidateId ?: break
                                }
                                // The member-page path IS the round: the pre-D-5 block below
                                // belongs to the other path only.
                                return@leased
                            }
                            val sessionQuery = facade.queryImportDuplicateReviewsForSession
                            val countQuery = facade.countImportDuplicateCandidatesForSession
                            val pageQuery = facade.queryImportDuplicateReviewsForSessionPage
                            // The real page bound (R2-7): exhaustion is judged against the value
                            // the pages are actually cut with, never a host-side mirror.
                            pageQuery?.pageSize()?.let { pageQueryPageSize = it }
                            if (sessionQuery != null && countQuery != null && pageQuery != null) {
                                // B6 paging batch path: one count + a keyset page loop, all inside
                                // this one lease. Each page folds per subject client-side and feeds
                                // the unchanged pure function through its load callback.
                                val count = countQuery.query(ledger.ledgerId, sessionInputRef)
                                if (count == null) {
                                    // D-329 diagnostic: same shape trace as the member path —
                                    // the two paths share the count-read milestone.
                                    StartupTrace.emit("group.round count shape=value=null")
                                    enumerationFailed = true
                                    return@leased
                                }
                                totalCount = count.toInt()
                                // D-329 diagnostic: the B6 paging path's shape number.
                                StartupTrace.emit("group.round count shape=value=$count")
                                var after = ImportDuplicateCandidateId("")
                                var firstOrdinal = 1
                                while (true) {
                                    when (val page = pageQuery.query(ledger.ledgerId, sessionInputRef, after)) {
                                        ImportDuplicateReviewsForSessionPageResult.Unavailable -> {
                                            enumerationFailed = true
                                            return@leased
                                        }
                                        ImportDuplicateReviewsForSessionPageResult.Absent -> {
                                            // The count query counted a group, so an absent session here
                                            // is a contract violation between the two reads (spec §6
                                            // risk 3: they must agree). Fail loud rather than present
                                            // an empty card for a counted group.
                                            enumerationFailed = true
                                            return@leased
                                        }
                                        is ImportDuplicateReviewsForSessionPageResult.Page -> {
                                            val pageRows = page.page.rows
                                            if (pageRows.isEmpty()) break
                                            val enumeration =
                                                enumerateImportDuplicateGroupItems(sessionInputRef, view.rows) { candidateId ->
                                                    ImportDuplicateReviewsResult.Reviews(
                                                        pageRows.filter { it.subjectCandidateId == candidateId }.map { it.review },
                                                    )
                                                }
                                            when (enumeration) {
                                                ImportDuplicateGroupEnumeration.ReadFailed -> {
                                                    enumerationFailed = true
                                                    return@leased
                                                }
                                                is ImportDuplicateGroupEnumeration.Ready -> {
                                                    // B6 first-window (spec §3.3): queue this window's
                                                    // main-dispatcher hop the moment it is assembled.
                                                    // The first one opens the card; the rest append
                                                    // to the landed prefix in keyset order (one
                                                    // queueing thread, FIFO dispatcher).
                                                    landWindow(enumeration.items, firstOrdinal)
                                                    firstOrdinal += enumeration.items.size
                                                }
                                            }
                                            after = page.page.nextAfterCandidateId
                                            // Exhausted keyset: a short page ends the loop.
                                            if (pageRows.size < pageQueryPageSize) break
                                        }
                                    }
                                }
                            } else {
                                // Legacy path (P7-05): the whole-session batch read when the paging
                                // surface is not wired; the per-candidate fallback lives below it.
                                val reviewQuery = facade.queryImportDuplicateReviews
                                if (reviewQuery == null) {
                                    enumerationFailed = true
                                } else {
                                    val enumeration =
                                        enumerateImportDuplicateGroupItems(sessionInputRef, view.rows) { candidateId ->
                                            reviewQuery.query(ledger.ledgerId, candidateId)
                                        }
                                    when (enumeration) {
                                        ImportDuplicateGroupEnumeration.ReadFailed -> enumerationFailed = true
                                        is ImportDuplicateGroupEnumeration.Ready -> {
                                            // The unpaged legacy window IS the whole group: one hop
                                            // opens the card with every item (the opening seam
                                            // ignores the ordinal — the Start stamps 1..n).
                                            totalCount = enumeration.items.size
                                            landWindow(enumeration.items, firstOrdinal = 1)
                                        }
                                    }
                                }
                            }
                        }
                    if (leased is LeaseOutcome.NotReady) {
                        // D-329 diagnostic: the lease was denied — no read below ever runs, so
                        // the count/page/window lines would never appear this round.
                        StartupTrace.emit("group.round lease kind=denied")
                        enumerationFailed = true
                    }
                } catch (failure: Throwable) {
                    // D-330 robustness carryover (approved checkpoint D-330 row): the pre-D-333
                    // `catch (Exception)` let an Error (e.g. an OOM from a huge cursor window)
                    // ESCAPE this handler — the coroutine died unhandled, the round's tail
                    // (including the finally below) still ran, but the failure had no typed
                    // round-end marker. Catching Throwable routes every non-cancellation
                    // failure through the same `enumerationFailed = true` path the Exception
                    // arm already used; only cancellation rethrows (the coroutine machinery
                    // must stay intact).
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    enumerationFailed = true
                } finally {
                    // Back on the main dispatcher: release the slot and dispatch the round's END in
                    // the SAME hop — the slot's pairing with the start above is unchanged (it must
                    // not be released before the round ends: spec §3.4's whole-group confirm gate
                    // reads it). Every window hop was queued before this one, so FIFO lands them
                    // first and a failed page's close lands on top of whatever the first window
                    // already opened (R2-1).
                    scope.launch {
                        coordinator.importGroupEnumerationCompleted()
                        dispatch(P503UiEvent.ImportGroupEnumerationCompleted)
                        if (enumerationGeneration != null && !ledger.isCurrentGeneration(enumerationGeneration)) {
                            // Stale generation: discard the enumeration payload entirely.
                            // D-329 diagnostic: the silent close-out is its own milestone — one
                            // line distinguishes it from a failed round or a lost hop.
                            StartupTrace.emit("group.round endDiscarded reason=staleGeneration")
                            return@launch
                        }
                        // D-329 diagnostic: the round's last word — failed rounds (typed page
                        // failure or lease denial) and zero-landing rounds (anyPageLanded=false)
                        // close the card via the seam below; a completed round ends silently.
                        StartupTrace.emit("group.round end failed=$enumerationFailed anyPageLanded=$anyPageLanded")
                        importGroupEnumerationRoundEndEvents(
                            failed = enumerationFailed,
                            anyPageLanded = anyPageLanded,
                        ).forEach(::dispatch)
                    }
                }
            }
        }
    }

    /**
     * P7-04.C (P704SPEC-12, spec section 3.3.1): the batch disposition loop — one independent core
     * review request per item (fresh ids per intent, claim-gated, replayable), strictly sequential,
     * one item's typed rejection never stops the others (可见部分成功). The loop is single-flight
     * (P704C-SPEC-01/QUAL-02: a double tap must not interleave two loops). Re-run idempotency
     * (P704C-QUAL-01/SPEC-03): a re-run never re-submits an item whose page verdict is already
     * [ImportDuplicateGroupItemResult.Reviewed] — re-submitting would draw the core's typed
     * candidateNotPending rejection and could relabel a succeeded item 失败； already-Rejected
     * items ARE re-attempted (their outcome updates with the fresh verdict). The Start affordance
     * is where the group itself is recomputed from the fresh rows (already-disposed candidates
     * left DEFERRED and no longer appear).
     */
    fun confirmImportDuplicateGroupDisposition() {
        val overviewState = latestState.value as? P503AppState.OverviewEmpty ?: return
        val view = overviewState.importReview ?: return
        val page = view.groupDisposition ?: return
        if (!ledger.surfaces.importDuplicateReview) return
        // D-372 batch 5: the run is bound to the card's session AND the scope epoch it
        // was authorized under; the landing carries both, so an old result can never rewrite another
        // session's card or a later visit's rows.
        val runInputRef = page.inputRef
        val runScopeEpoch = view.sessionScopeEpoch
        // B6 group-card paging batch (D-280, spec §3.4): the confirm action authorizes the
        // WHOLE group. With the paging enumeration still landing pages, the card shows only
        // the landed prefix — the two single-flight gates (enumeration and confirm loop)
        // serialize the two intents: if the enumeration's single-flight slot is still held,
        // the confirm is refused (the tap while pages are landing waits for the round to
        // finish; the progress line stays visible so the state is explicit). Once the loop
        // runs, `page.items` already IS the whole group: the enumeration dispatches Completed
        // only after its last page, so a confirm observed after that point sees every item.
        // The 确认整组标记 footer is thus never a landed-prefix-only confirm.
        // D-332: the disabled footer makes the refusal visible; the confirm
        // intent itself stays refused-until-round-end (the gate below is untouched).
        if (coordinator.isImportGroupEnumerationRunning()) return
        coordinator.confirmImportDuplicateGroupDispositionOnce {
            scope.launch(Dispatchers.Default) {
                // P704D-SPEC-03 (C-batch leak-pattern prevention): the guarded body keeps the
                // disposition loop's single-flight slot always releasable — the finally hop
                // dispatches the outcomes collected so far and releases the slot regardless of
                // how the run ended. An unexpected mid-loop throw therefore still lands the
                // already-disposed items' visible partial success (可见部分成功， the loop's own
                // semantics) instead of leaking the slot and dropping every outcome.
                val outcomes = mutableListOf<ImportDuplicateGroupItemOutcome>()
                // P7-06 06.1 (D-176; spec 4.3/4.4): the whole disposition loop runs under ONE
                // operation lease; the captured generation gates the landing below.
                var loopGeneration: Generation? = null
                try {
                    val run =
                        ledger.leased { facade, generation ->
                            loopGeneration = generation
                            page.items
                                // 已成功项幂等不重复处置：never re-submit a Reviewed item on a re-run.
                                .filter { it.outcome !is ImportDuplicateGroupItemResult.Reviewed }
                                // P704D-SPEC-03: forEach + immediate append — a mid-loop throw keeps the
                                // already-disposed items' outcomes in `outcomes` (the finally then lands
                                // the visible partial success); a map-then-addAll would drop them.
                                .forEach { itemState ->
                                    val item = itemState.item
                                    val ids = ledger.importDuplicateReviewIds()
                                    outcomes +=
                                        if (ids == null) {
                                            ImportDuplicateGroupItemOutcome(
                                                item.duplicateCandidateId,
                                                // P704C-SPEC-07: a UI-owned guard code never borrows the core
                                                // SPINE_ diagnostic namespace (the spine family must stay 原样).
                                                ImportDuplicateGroupItemResult.Rejected("IMPORT_REVIEW_IDS_UNAVAILABLE"),
                                            )
                                        } else {
                                            val now = ledger.ledgerClock.now().toString()
                                            val request =
                                                ImportDuplicateReviewRequest(
                                                    identity = ImportRequestIdentity(ledger.ledgerId, ids.requestId),
                                                    candidateId = item.duplicateCandidateId,
                                                    expectedComparisonFingerprint = item.expectedComparisonFingerprint,
                                                    decision = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                                                    reasonToken = IMPORT_DUPLICATE_REVIEW_REASON_TOKEN,
                                                    reviewedAt = now,
                                                    reviewerReference = IMPORT_DUPLICATE_REVIEWER_REFERENCE,
                                                    generatedAt = now,
                                                    reviewId = ids.reviewId,
                                                    historyId = ids.historyId,
                                                )
                                            when (val result = facade.importDuplicateReview!!.execute(request)) {
                                                is com.unifiedledger.application.ImportDuplicateReviewResult.Accepted ->
                                                    ImportDuplicateGroupItemOutcome(
                                                        item.duplicateCandidateId,
                                                        ImportDuplicateGroupItemResult.Reviewed(result.receipt.outcome),
                                                    )
                                                is com.unifiedledger.application.ImportDuplicateReviewResult.NoChange ->
                                                    ImportDuplicateGroupItemOutcome(
                                                        item.duplicateCandidateId,
                                                        ImportDuplicateGroupItemResult.Reviewed(result.receipt.outcome),
                                                    )
                                                is com.unifiedledger.application.ImportDuplicateReviewResult.Rejected ->
                                                    ImportDuplicateGroupItemOutcome(
                                                        item.duplicateCandidateId,
                                                        ImportDuplicateGroupItemResult.Rejected(result.diagnostic.code),
                                                    )
                                            }
                                        }
                                }
                        }
                    if (run is LeaseOutcome.NotReady) {
                        // The lease could not be acquired: leave the page's items untouched.
                        outcomes.clear()
                    }
                } finally {
                    // D-333 landing decouple (rig run 43707047398): the pre-D-333 finally read the
                    // WHOLE review list (queryImportReviewRows on a 422MB ledger: >520s, never
                    // finished) BEFORE any dispatch, so the already-computed outcomes stayed
                    // invisible for the entire read — an implementation deviation from the
                    // approved D-280 §3.3.1 可见部分成功 semantics. The landing is now TWO hops:
                    //
                    // FIRST hop (main dispatcher): release the single-flight slot and land the
                    // outcomes immediately with rows = null ("this event carries no rows" — the
                    // reducer keeps the previous rows and raises no notice). The slot release
                    // STAYS paired with this hop, NOT with the slow row re-read below: a
                    // 500k-item re-read must never hold the disposition single-flight slot.
                    //
                    // SECOND hop (async, failure-safe): the same whole-list row re-read, moved
                    // AFTER the outcomes landing — still off the UI thread in this outer
                    // `Dispatchers.Default` context (the A-PERF discipline: a paged
                    // import-review read on the main dispatcher is exactly the ANR-class
                    // pattern the P7-04 read-governance batch removed). The read keeps its
                    // failure-safe form (runCatching → getOrNull → typed Unavailable): a throw
                    // can no longer strand the single-flight slot (it was released in the
                    // first hop), but it would still abort BEFORE the rows dispatch, so the
                    // typed Unavailable degrades the landing to "rows unchanged + banner" (F1).
                    // When the read completes, the main dispatcher lands rows = the re-read
                    // result with outcomes = emptyList() — the landing-only event (zero
                    // outcome overwrites; the reducer's firstOrNull merge matches nothing).
                    //
                    // Stale-generation guard (pre-D-333 semantics, now on BOTH hops): the
                    // original single dispatch checked the generation before dispatching and
                    // dropped the payload entirely; split apart, each hop re-checks and drops
                    // its own payload — a stale generation still discards everything,
                    // outcomes hop included.
                    scope.launch {
                        coordinator.importGroupDispositionCompleted()
                        if (loopGeneration != null && !ledger.isCurrentGeneration(loopGeneration)) {
                            // Stale generation: discard the disposition payload entirely.
                            return@launch
                        }
                        dispatch(
                            P503UiEvent.ImportDuplicateGroupDispositionResult(
                                outcomes.toList(),
                                null,
                                inputRef = runInputRef,
                                scopeEpoch = runScopeEpoch,
                            ),
                        )
                    }
                    scope.launch(Dispatchers.Default) {
                        val rows =
                            runCatching { ledger.probe { facade -> facade.queryImportReviewRows?.query(ledger.ledgerId) } }
                                .getOrNull()
                                ?: ImportReviewRowsResult.Unavailable
                        scope.launch {
                            if (loopGeneration != null && !ledger.isCurrentGeneration(loopGeneration)) {
                                // Stale generation: discard the rows landing entirely.
                                return@launch
                            }
                            dispatch(
                                P503UiEvent.ImportDuplicateGroupDispositionResult(
                                    emptyList(),
                                    rows,
                                    inputRef = runInputRef,
                                    scopeEpoch = runScopeEpoch,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * P7-04.D: re-reads the review list off the UI thread and dispatches the typed result.
     *
     * D-8 second slice (spec §14; D-321): the refresh reads the LOADED WINDOW's candidate ids, not
     * the whole list. The review list is a candidate_id-ordered window (requestImportReview reads
     * one page, 加载更多 appends keyset pages), so re-reading THE SAME id set and landing through
     * the existing [P503UiEvent.ImportReviewResult] event replaces the window with rows in the same
     * candidate-major order (the query's ORDER BY) — patch semantics with ZERO reducer change. The
     * captured `nextAfterCandidateId` is passed through on `Rows` (reduceImportReviewResult sets it,
     * P503Reducer.kt:2213) and an `Unavailable` keeps the previous rows AND cursor (P503Reducer.kt
     * :2215-2216, F1), so a failed refresh can never shorten the window or restart 加载更多.
     *
     * An empty loaded window returns WITHOUT dispatching: there is nothing to refresh (registered
     * in spec §14 as an implementation registration — the pre-D-8 code dispatched a read whose
     * landing would have materialized an empty view, and the composition no longer pays that
     * round-trip). The ids and the cursor are captured on the MAIN thread before the coroutine
     * launches, so the read and the landing stay a consistent snapshot pair.
     */
    fun requestImportReviewRowsRead() {
        // Base behavior (P3-4): an unwired surface returns early; the typed Unavailable path is
        // for a runtime refusal, not for a surface the composition never wired.
        if (!ledger.surfaces.importReviewRows) return
        // Main-thread capture of the window the refresh will re-read (the pre-D-8 whole-list read
        // needed no capture; the bounded one must know WHICH ids to read).
        val overview = latestState.value as? P503AppState.OverviewEmpty
        val importReview = overview?.importReview
        val windowCandidateIds = importReview?.rows?.map { it.candidateId.value } ?: emptyList()
        val windowCursor = importReview?.nextAfterCandidateId
        // D-372 batch 5: the re-read is issued for the scope the window belongs to, so a refresh that
        // lands after the user switched scope is absorbed instead of copying one scope's rows into
        // another's list.
        val windowScope = importReview?.currentImportReviewScope() ?: ImportReviewScope.All
        // The epoch of the visit whose window this refresh re-reads: a refresh that lands after the
        // scope was re-entered is absorbed (A→B→A), never copied into the new visit's list.
        val windowEpoch = importReview?.sessionScopeEpoch ?: 0L
        if (windowCandidateIds.isEmpty()) return
        scope.launch(Dispatchers.Default) {
            // P7-06 06.1 (spec 4.3/4.4): read under a lease; the landing hop discards a stale result.
            val outcome =
                ledger.leased { facade, _ ->
                    facade.queryImportReviewRows?.queryRowsForCandidates(ledger.ledgerId, windowCandidateIds)
                }
            scope.launch {
                if (outcome is LeaseOutcome.Completed && !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val result = (outcome as? LeaseOutcome.Completed)?.value ?: ImportReviewRowsResult.Unavailable
                dispatch(
                    when (result) {
                        is ImportReviewRowsResult.Rows ->
                            P503UiEvent.ImportReviewResult(result, nextAfterCandidateId = windowCursor, scope = windowScope, scopeEpoch = windowEpoch, totalCount = importReview?.totalCount)
                        ImportReviewRowsResult.Unavailable ->
                            // The reducer keeps the previous rows AND cursor on Unavailable (F1):
                            // the captured cursor is deliberately NOT passed on this branch.
                            P503UiEvent.ImportReviewResult(
                                ImportReviewRowsResult.Unavailable,
                                scope = windowScope,
                                scopeEpoch = windowEpoch,
                            )
                    },
                )
            }
        }
    }

    /**
     * D-372 batch 5: the open card's explicit 整组「仍然导入」 decision.
     *
     * Reuses the ONE mechanism the frozen 整组标记 already uses — the session-level enumeration and
     * the sequential per-item core `ReviewImportDuplicateCandidate` loop with a fresh
     * requestId/reviewId per item, visible partial success and per-item results retained — and
     * changes only the verdict: a still-DEFERRED member is reviewed with the retaining
     * [IMPORT_GROUP_KEEP_IMPORT_DECISION], never with `CONFIRMED_DUPLICATE`, so an already-confirmed
     * duplicate is not even a target (core refuses a non-DEFERRED pair with `candidateNotPending`).
     *
     * Three gates keep a stray tap from producing a half round:
     *
     * 1. the enumeration slot must be free (the group is not still arriving);
     * 2. the single-flight slot is taken BEFORE the intent is dispatched, so a tap that loses it
     *    changes nothing — no marker, no second round;
     * 3. the reducer authorizes the intent against the ACTIVE session, the CURRENT scope epoch and
     *    the whole-group visibility, and it must ADVANCE the card's intent id — a
     *    `keepImportRequested` left true by an earlier attempt is therefore never read as this
     *    tap's grant.
     *
     * The round then reviews only on the graph captured at the tap ([intentGeneration], matched at
     * the LEASE ENTRY before the first review and again on the landing hop) and lands with the
     * authorized intent id + session handle + scope epoch, so a round from a superseded graph or tap
     * neither reviews nor dispatches.
     *
     * D-372 batch 5: every member the core RETAINS also has its explicit selection written inside that same
     * lease, keyed by the member's session ordinal, so the reopened session still ticks it (its
     * keep-importing status has an unselected intake default). A rejected member, a member the core
     * still holds as a confirmed duplicate, and a member without a session ordinal write nothing.
     */
    fun confirmImportGroupKeepImport() {
        val overviewState = latestState.value as? P503AppState.OverviewEmpty ?: return
        val view = overviewState.importReview ?: return
        val page = view.groupDisposition ?: return
        if (!ledger.surfaces.importDuplicateReview) return
        if (coordinator.isImportGroupEnumerationRunning()) return
        val runInputRef = page.inputRef
        val runScopeEpoch = view.sessionScopeEpoch
        // D-372 batch 5: the CLICK-time intent generation (the backup-export capture precedent).
        val intentGeneration = ledger.activeGenerationForLanding() ?: return
        // Non-targets are never re-submitted: a member whose card verdict is already resolved (this
        // session's 整组标记, an earlier keep-importing round) is not a target, and this captured
        // list is what the round reviews.
        val targets = page.items.filter { it.outcome == null }
        if (targets.isEmpty()) return
        var authorized = false
        var intentId = page.keepImportIntentId
        val started =
            coordinator.confirmImportDuplicateGroupDispositionOnce {
                dispatch(P503UiEvent.RequestImportGroupKeepImport(runInputRef, runScopeEpoch))
                (latestState.value as? P503AppState.OverviewEmpty)?.importReview?.groupDisposition?.let { after ->
                    authorized = after.keepImportRequested && after.keepImportIntentId > page.keepImportIntentId
                    intentId = after.keepImportIntentId
                }
            }
        // A lost slot or a refused intent releases everything it touched: the slot is released here
        // (the reducer's refusal changed no state) and nothing is reviewed.
        if (!started) return
        if (!authorized) {
            coordinator.importGroupDispositionCompleted()
            return
        }
        scope.launch(Dispatchers.Default) {
            val outcomes = mutableListOf<ImportDuplicateGroupItemOutcome>()
            var loopGeneration: Generation? = null
            // Whether THIS round may review and land: the graph captured at the tap is the graph its
            // lease actually ran on.
            var roundLands = false
            try {
                val run =
                    ledger.leased { facade, generation ->
                        loopGeneration = generation
                        // INTENT MATCH at the LEASE ENTRY, before the first per-item review: a ledger
                        // switch or reopen between the tap and the lease means the click belongs to a
                        // dead graph, so nothing is reviewed there.
                        roundLands = importGroupKeepImportRoundLands(intentGeneration, generation)
                        if (!roundLands) {
                            emptyList()
                        } else {
                            // forEach + immediate append: a mid-loop throw keeps the already reviewed
                            // members' outcomes (可见部分成功).
                            targets.forEach { itemState ->
                                val item = itemState.item
                                val ids = ledger.importDuplicateReviewIds()
                                val reviewed =
                                    if (ids == null) {
                                        ImportDuplicateGroupItemResult.Rejected("IMPORT_REVIEW_IDS_UNAVAILABLE")
                                    } else {
                                        val now = ledger.ledgerClock.now().toString()
                                        val request =
                                            ImportDuplicateReviewRequest(
                                                identity = ImportRequestIdentity(ledger.ledgerId, ids.requestId),
                                                candidateId = item.duplicateCandidateId,
                                                expectedComparisonFingerprint = item.expectedComparisonFingerprint,
                                                decision = IMPORT_GROUP_KEEP_IMPORT_DECISION,
                                                reasonToken = IMPORT_DUPLICATE_REVIEW_REASON_TOKEN,
                                                reviewerReference = IMPORT_DUPLICATE_REVIEWER_REFERENCE,
                                                reviewedAt = now,
                                                generatedAt = now,
                                                reviewId = ids.reviewId,
                                                historyId = ids.historyId,
                                            )
                                        when (val result = facade.importDuplicateReview!!.execute(request)) {
                                            is com.unifiedledger.application.ImportDuplicateReviewResult.Accepted ->
                                                ImportDuplicateGroupItemResult.Reviewed(result.receipt.outcome)
                                            is com.unifiedledger.application.ImportDuplicateReviewResult.NoChange ->
                                                ImportDuplicateGroupItemResult.Reviewed(result.receipt.outcome)
                                            is com.unifiedledger.application.ImportDuplicateReviewResult.Rejected ->
                                                ImportDuplicateGroupItemResult.Rejected(result.diagnostic.code)
                                        }
                                    }
                                outcomes += ImportDuplicateGroupItemOutcome(item.duplicateCandidateId, reviewed)
                                // D-372 batch 5: the retained member's tick must survive a reopen. Persisted
                                // here, inside the SAME review lease that matched the click's graph, so
                                // the explicit override can never be written onto a superseded graph;
                                // the write is keyed on the member's own session ordinal. The typed
                                // result is discarded exactly like the per-row selection path (no new
                                // UI event): a refusal writes nothing, and the landing's own row
                                // refresh then re-derives the row from the duplicate authority.
                                recordImportGroupKeepImportSelection(item, reviewed) { ordinal, selected ->
                                    facade.importSessionSelection?.recordSelection(ledger.ledgerId, runInputRef, ordinal, selected)
                                }
                            }
                            outcomes
                        }
                    }
                if (run is LeaseOutcome.NotReady) {
                    // The lease never ran: nothing was reviewed, so nothing may land.
                    outcomes.clear()
                    roundLands = false
                }
            } finally {
                // The slot releases with the OUTCOMES hop (never with a slow row re-read). Only the
                // round that really got the gate dispatches, and its landing is matched on the tap's
                // generation AND the authorized intent id.
                scope.launch {
                    coordinator.importGroupDispositionCompleted()
                    if (!roundLands || !importGroupKeepImportRoundLands(intentGeneration, loopGeneration)) {
                        return@launch
                    }
                    dispatch(
                        P503UiEvent.ImportDuplicateGroupDispositionResult(
                            outcomes.toList(),
                            null,
                            decision = ImportDuplicateGroupDecision.KEEP_IMPORTING,
                            inputRef = runInputRef,
                            scopeEpoch = runScopeEpoch,
                            keepImportIntentId = intentId,
                        ),
                    )
                    // The visible list refresh is the BOUNDED, scope-aware window re-read
                    // ([requestImportReviewRowsRead]): the retained members' rows now read
                    // "已忽略相似", and a whole-list read would break the session scope the card was
                    // decided under. Only a landed round pays this read.
                    requestImportReviewRowsRead()
                }
            }
        }
    }

    // ---------------------------------------------------------------- P7-04.D batch confirmation host surface

    /** P7-04.D: opens the 授权快照确认页 (the reducer effect owns the transition; no host IO). */
    fun requestImportBatchConfirm() {
        dispatch(P503UiEvent.RequestImportBatchConfirm)
    }

    /**
     * P7-04.D: the sequential per-item dispatch loop (P704C-SPEC-01/QUAL-02 threading): the
     * latest-rows re-read and every spine confirm run OFF the UI thread (`Dispatchers.Default`),
     * each per-item result hops back ON the composition's main dispatcher (the nested
     * `scope.launch` hop — `dispatch` is a non-atomic read-modify-write, so every dispatch stays
     * serial on the main dispatcher), and the loop's single-flight slot releases in the final
     * hop AFTER the last per-item result hop (a paused or abandoned run always leaves the slot
     * free before the user can act again). A Completed run re-reads the list so confirmed items
     * read `confirmed` immediately (清单读即权威， D04). P704D-QUAL-01/SPEC-02: the guarded
     * pre-phase and the try/finally body guarantee the slot release and turn a pre-phase
     * failure into typed per-item results (never a stranded run).
     */
    fun runImportBatchDispatch() {
        val submitting = latestState.value as? P503AppState.ImportBatchSubmitting ?: return
        // Captured on the main thread before the background run: the undispatched items and the
        // session decision drafts (ImportBatchSubmitting absorbs every draft-changing event, so
        // these are the authorization-time values).
        val undispatched = submitting.items.filter { it.outcome == null }.map { it.item }
        // D-8 second slice (spec §14; D-321): the pre-phase read's id set — the undispatched items'
        // candidate ids, captured at the SAME moment from the SAME snapshot as `undispatched`
        // (single source of truth). The pre-phase looks rows up only by candidate id
        // (admitImportBatchItem, P503ImportBatchPresentation.kt:344), so a read bounded to this set
        // is semantically equivalent to the previous whole-list read for this run, at a fraction of
        // the read cost. An empty set reads as Rows(empty) through the adapter's guard and the loop
        // over zero items completes normally.
        val undispatchedCandidateIds = undispatched.map { it.candidateId.value }
        val drafts = submitting.overview.importReview?.decisionDrafts ?: emptyMap()
        val confirmedAt = submitting.confirmedAt
        // D-376 batch 2: one append-time sample for every pre-appended route of this run. It is
        // taken on the main thread with the other authorization-time captures, so the frozen
        // request never reads the clock again inside the loop.
        val routeCreatedAt = ledger.ledgerClock.now().toString()
        coordinator.startImportBatchDispatchOnce {
            scope.launch(Dispatchers.Default) {
                // P704D-QUAL-01/SPEC-02: the whole run body is guarded so the single-flight slot
                // ALWAYS releases — the finally hop is queued after the last per-item result hop
                // (main-dispatcher FIFO), whether the run completed, paused, or failed in the
                // pre-phase. A pre-phase failure becomes typed visible per-item results instead
                // of a stranded run (基础设施失败成为类型化/可见结果而非搁浅流程).
                var completed = false
                // P7-06 06.1 (D-176; spec 4.3/4.4): the whole run (pre-phase read + use-case
                // factory + the sequential per-item loop) runs under ONE operation lease; the
                // captured generation gates every per-item landing and the final hop below.
                var runGeneration: Generation? = null
                try {
                    ledger.leased { facade, generation ->
                        runGeneration = generation
                        val prePhase =
                            importBatchDispatchPrePhase(
                                // D-8 second slice (spec §14; D-321): the bounded read by the
                                // undispatched items' candidate ids (captured above), NOT the
                                // whole-list read. Equivalence: the pre-phase's only row consumer
                                // is admitImportBatchItem's
                                // `rows.rows.firstOrNull { it.candidateId == item.candidateId }`
                                // (P503ImportBatchPresentation.kt:344), and the read carries no
                                // status/session predicate, so a missing row here means the
                                // candidate genuinely has no row — the same Skip verdict the
                                // whole-list read produced.
                                loadRows = {
                                    facade.queryImportReviewRows
                                        ?.queryRowsForCandidates(ledger.ledgerId, undispatchedCandidateIds)
                                        ?: ImportReviewRowsResult.Unavailable
                                },
                                loadUseCases = { facade.importConfirmUseCases?.invoke() },
                            )
                        when (prePhase) {
                            is ImportBatchDispatchPrePhase.Failed -> {
                                // The run-level typed skips land per still-undispatched item; every
                                // item is then terminal, so the reducer auto-leaves to the overview
                                // with the typed summary — no dead end, the candidates stay pending.
                                importBatchRunLevelFailureResults(undispatched, prePhase.code).forEach { result ->
                                    scope.launch {
                                        if (ledger.isCurrentGeneration(generation)) {
                                            dispatch(P503UiEvent.ImportItemResult(result.item, result.outcome))
                                        }
                                    }
                                }
                                completed = true
                            }
                            is ImportBatchDispatchPrePhase.Ready -> {
                                // D-376 batch 2: the two-step leg — for a qualifying no-route
                                // item the loop appends the route first and confirms with THAT
                                // snapshot. It runs inside the same operation lease (the passed
                                // facade is this run's graph), and its request id was frozen at
                                // authorization.
                                val preAppendRoute: ((ImportBatchItem, ImportReviewRow, ImportDecisionDraft) -> ImportBatchRoutePreAppendOutcome)? =
                                    if (ledger.surfaces.importRouteRepair) {
                                        { item, row, draft ->
                                            preAppendImportBatchRoute(
                                                facade = facade,
                                                ledgerId = ledger.ledgerId,
                                                item = item,
                                                row = row,
                                                draft = draft,
                                                createdAt = routeCreatedAt,
                                            )
                                        }
                                    } else {
                                        null
                                    }
                                val loop =
                                    ImportBatchDispatchLoop(
                                        items = undispatched,
                                        rows = prePhase.rows,
                                        drafts = drafts,
                                        confirmedAt = confirmedAt,
                                        useCases = prePhase.useCases,
                                        ledgerId = ledger.ledgerId,
                                        parseAmount = ledger.parseAmount,
                                        defaultCurrency = ledger.currency,
                                        preAppendRoute = preAppendRoute,
                                    )
                                val run =
                                    loop.run(
                                        dispatch = { result ->
                                            scope.launch {
                                                if (ledger.isCurrentGeneration(generation)) {
                                                    dispatch(P503UiEvent.ImportItemResult(result.item, result.outcome))
                                                }
                                            }
                                        },
                                        execute = { useCase, request -> useCase.execute(request) },
                                    )
                                completed = run is ImportBatchDispatchRun.Completed
                            }
                        }
                    }
                } finally {
                    // Back on the main dispatcher: release the slot (queued after every per-item
                    // result hop) and, on a completed run, re-read the list so the rows reflect
                    // the confirmed items. Trigger (f) (P7-03 FIX-STALE-1, D-153) arms here ONLY
                    // through the shared all-terminal gate: a run completing while an Unknown
                    // item still blocks the auto-leave (state still ImportBatchSubmitting) does
                    // NOT arm — the later 核对 resolution that completes the run arms instead
                    // (exactly one arm per batch run).
                    scope.launch {
                        coordinator.importBatchDispatchCompleted()
                        if (runGeneration != null && !ledger.isCurrentGeneration(runGeneration)) {
                            // Stale generation: discard the whole run's landing (the per-item
                            // results were already gated above; nothing lands on the new graph).
                            return@launch
                        }
                        if (completed) {
                            // P7-08 08.D (A07): the arm landing runs through the JVM-assertable seam.
                            armAfterImportBatchConfirmation(latestState.value, coordinator)
                            requestImportReviewRowsRead()
                            // D-376 batch 3A: the authoritative latest imported month after this
                            // run's confirmations (the reducer also records the batch's own month).
                            readLatestImportMonthSlot?.invoke()
                        }
                    }
                }
            }
        }
    }

    /**
     * P7-04.D: the authorization action (Q09.3/Q09.4). The wiring guard runs BEFORE the dispatch
     * (the P704C-QUAL-04 call-site precedent: an unwired surface must never strand the page in a
     * state it cannot leave) — the LedgerClock is sampled exactly ONCE for the whole
     * authorization and one fresh requestId is minted per selected candidate (P7-02 每个新意图
     * 分配新 requestId； a resumed run and the unknown-item replay reuse these ids verbatim — 不换
     * ID). The reducer then enters the dispatch state and the sequential loop starts.
     */
    fun authorizeImportBatch() {
        val confirmState = latestState.value as? P503AppState.ImportBatchConfirm ?: return
        val needsAllPages = importBatchNeedsAllPages(confirmState.overview.importReview, onlyExpenseAndIncome = confirmState.overview.higImportFilterActive())
        if (needsAllPages) return
        val selected = confirmState.overview.importReview?.selectedCandidateIds ?: emptySet()
        if (selected.isEmpty()) return
        val requestIdSource = ledger.importConfirmRequestIdSource ?: return
        // P7-06 06.1 fix: this wiring guard is NOT a re-check of the requestId source above — it
        // is a distinct check of the use-case FACTORY's wiring ([LedgerSurfaces.importBatchConfirm]
        // is a lease-free null check of `facade.importConfirmUseCases`, never its invocation,
        // which would read the catalog outside a lease). An unwired factory must never strand the
        // page in a dispatch state it cannot leave.
        if (!ledger.surfaces.importBatchConfirm) return
        // Q09.4: 授权时刻 LedgerClock 取样一次，经 explicitConfirmedAt 全项复用（mixed 必填）。
        val confirmedAt = ledger.ledgerClock.now().toString()
        val requestIds =
            selected.associateWith { candidateId ->
                com.unifiedledger.application.ImportRequestId(requestIdSource())
            }
        // D-376 batch 2: mint the PRE-APPEND request id for exactly the items whose decision needs
        // a route revision before the confirm. The id is reused verbatim by that one append (同
        // 意图不换 ID). An unwired route surface mints none, so the frozen draft path is untouched.
        val review = confirmState.overview.importReview
        val routeRequestIds =
            if (ledger.surfaces.importRouteRepair && review != null) {
                selected
                    .mapNotNull { candidateId ->
                        val row = review.rows.firstOrNull { it.candidateId == candidateId } ?: return@mapNotNull null
                        if (!importBatchNeedsRoutePreAppend(row)) return@mapNotNull null
                        val routeRequestId = ledger.importRouteRequestId() ?: return@mapNotNull null
                        candidateId to com.unifiedledger.application.ImportRequestId(routeRequestId)
                    }.toMap()
            } else {
                emptyMap()
            }
        dispatch(P503UiEvent.AuthorizeImportBatch(confirmedAt, requestIds, routeRequestIds))
        runImportBatchDispatch()
    }

    /**
     * P7-04.D: the paused batch's explicit continue. The reducer decides stay-or-leave; with the
     * state still dispatching, the continuation loop starts (同授权快照内， 复用同次 LedgerClock 取样
     * 与既有 requestId — the state's snapshot is the single source); with the state having left to
     * the overview, the list re-read shows the confirmed items.
     */
    fun resumeImportBatchDispatch() {
        dispatch(P503UiEvent.ResumeImportBatchDispatch)
        if (latestState.value is P503AppState.ImportBatchSubmitting) {
            runImportBatchDispatch()
        } else {
            requestImportReviewRowsRead()
        }
    }

    /**
     * P7-04.D: the explicit abandon (义务③). The reducer dissolves the authorization snapshot in
     * one transition (the completed items keep their summary, the undispatched items are
     * ordinary pending rows again); the host then re-reads the list so the persisted
     * `pending_confirmation` state of the never-dispatched items reads as the ordinary 待确认
     * list (未派发项持久状态保持 pending_confirmation).
     */
    fun abandonImportBatch() {
        dispatch(P503UiEvent.AbandonImportBatch)
        requestImportReviewRowsRead()
    }

    // ---- D-376 batch 2: preview prefill / account-linking host helpers ----
    //
    // These are the host-side seams the next batch's screen calls; each one runs its ledger work
    // inside ONE operation lease on the background dispatcher and returns null/false instead of
    // fabricating a result when the runtime is not Ready or the surface is unwired.

    /**
     * A1: one bounded read of the session's link summaries PLUS the count of rows with no
     * payment-method link key that still await a funding account.
     */
    suspend fun loadImportSessionAccountLinkRead(inputRef: String): Pair<List<ImportAccountLinkSummary>, Int>? =
        withContext(Dispatchers.Default) {
            try {
                val outcome =
                    ledger.leased { facade, _ ->
                        val read = facade.importAccountLinkRead ?: return@leased null
                        val links = read.loadSessionAccountLinks(ledger.ledgerId, inputRef)
                        val unlinked = read.countUnlinkedSessionPaymentCandidates(ledger.ledgerId, inputRef)
                        links to unlinked
                    }
                when (outcome) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> null
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }

    /** The session's distinct account-link keys (one bounded read), or null when unavailable. */
    suspend fun loadImportSessionAccountLinks(inputRef: String): List<ImportAccountLinkSummary>? = loadImportSessionAccountLinkRead(inputRef)?.first

    /** The explicit account-mapping save for one format; false when no write was performed. */
    suspend fun saveImportAccountMappings(
        formatId: String,
        mappings: Map<String, AccountId>,
    ): Boolean =
        withContext(Dispatchers.Default) {
            if (mappings.isEmpty()) return@withContext false
            try {
                val outcome =
                    ledger.leased { facade, _ ->
                        val write = facade.importAccountLinkWrite ?: return@leased false
                        write.saveAccountMappings(
                            ledgerId = ledger.ledgerId,
                            formatId = formatId,
                            mappings = mappings,
                            updatedAt = ledger.ledgerClock.now().toString(),
                        )
                        true
                    }
                when (outcome) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> false
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
        }

    /**
     * One explicit merchant/category memory save: only a HAND-EDITED row with a normalized
     * merchant key and a category the CURRENT catalog still allows becomes a memory. A generated
     * fallback the user never picked (or a mere selection toggle) therefore cannot leak here.
     */
    suspend fun saveUserMerchantCategoryMemory(
        formatId: String,
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ): Boolean =
        withContext(Dispatchers.Default) {
            try {
                val outcome =
                    ledger.leased { facade, _ ->
                        val read =
                            (facade.queryImportReviewRows?.queryRowsForCandidates(ledger.ledgerId, listOf(candidateId.value)) as? ImportReviewRowsResult.Rows)
                                ?.rows
                                ?.firstOrNull { it.candidateId == candidateId }
                                ?: return@leased false
                        val merchantKey =
                            normalizeImportMerchantKey(read.readableFields)
                                ?: return@leased false
                        val kind =
                            when (read.directionToken) {
                                "out" -> CategoryKind.EXPENSE
                                "in" -> CategoryKind.INCOME
                                else -> return@leased false
                            }
                        val catalog = facade.currentAuthoritativeCatalog()
                        val allowed =
                            when (kind) {
                                CategoryKind.EXPENSE ->
                                    QueryManualExpenseOptions(ledger.ledgerId, catalog)
                                        .queryOptions()
                                        .expenseCategories
                                        .map { it.categoryId }
                                        .toSet()

                                CategoryKind.INCOME ->
                                    QueryManualIncomeOptions(ledger.ledgerId, catalog)
                                        .queryOptions()
                                        .incomeCategories
                                        .map { it.categoryId }
                                        .toSet()
                            }
                        if (categoryId !in allowed) return@leased false
                        val write = facade.importMerchantMemory ?: return@leased false
                        write.saveMerchantCategories(
                            ledgerId = ledger.ledgerId,
                            formatId = formatId,
                            mappings = mapOf(merchantKey to categoryId),
                            updatedAt = ledger.ledgerClock.now().toString(),
                        )
                        true
                    }
                when (outcome) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> false
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
        }

    // ---- D-376 batch 3A: the HIG three-step host helpers ----

    /**
     * Reads the latest effective import-created transaction's `YYYY-MM` under one lease and lands
     * it as [P503UiEvent.ImportLatestMonthLanded]. A null payload is a genuine "no imported
     * transaction"; a read failure lands nothing (the previous month stays visible).
     */
    fun readLatestImportMonth() {
        if (!ledger.surfaces.importLatestMonth) return
        scope.launch(Dispatchers.Default) {
            val outcome =
                try {
                    ledger.leased { facade, _ -> facade.importLatestMonth?.latestImportedStatisticsMonth(ledger.ledgerId) }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                } ?: return@launch
            scope.launch {
                if (outcome !is LeaseOutcome.Completed) return@launch
                if (!ledger.isCurrentGeneration(outcome.generation)) return@launch
                dispatch(P503UiEvent.ImportLatestMonthLanded(outcome.value))
            }
        }
    }

    /** D-376 batch 3A: the session format of the currently loaded HIG rows, or null. */
    fun currentHigFormatId(): String? =
        (latestState.value as? P503AppState.OverviewEmpty)
            ?.importReview
            ?.rows
            ?.firstNotNullOfOrNull { it.sessionFormatId }

    /**
     * D-376 batch 3A: after a successful HIG intake, load the session's distinct account-link
     * keys, then either advance straight to PREVIEW (no keys, an all-mapped session, or the
     * self-entry spreadsheet which already carries its in-table names) or stop on ACCOUNT_LINK.
     *
     * The prefill is applied on BOTH paths: it seeds only initial values (the user's edits always
     * win), and the preview read uses the session page with the current OnlyExpenseAndIncome
     * projection so the visible window and the toggle can never disagree.
     */
    fun startHigImportSteps(
        inputRef: String,
        formatId: String,
    ) {
        if (designFamily != UiDesignFamily.HIG) return
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        if (!overview.importSurface) return
        // Review B2/B3: a new intake REPLACES the tracked session scope and records the real
        // format BEFORE any read starts. A second import in one process therefore never inherits
        // the previous session's `openSessionInputRef`/epoch, so its link landing and session
        // pages are always accepted (and mapping writes use the real format, not page-1 rows).
        dispatch(P503UiEvent.HigBeginImportSession(inputRef, formatId))
        dispatch(P503UiEvent.SetHigImportStage(HigImportStage.ACCOUNT_LINK))
        scope.launch {
            val read = loadImportSessionAccountLinkRead(inputRef)
            if (read == null) {
                // A failed/refused read clears the loading marker but stays on ACCOUNT_LINK; the
                // step shows its explicit failure banner + 重试 and the user's 下一步 keeps
                // working (empty mappings) instead of an endless spinner.
                dispatch(P503UiEvent.HigAccountLinksLoaded(inputRef, emptyList(), formatId, loadFailed = true))
                return@launch
            }
            val (links, unlinkedRowCount) = read
            dispatch(P503UiEvent.HigAccountLinksLoaded(inputRef, links, formatId, unlinkedRowCount = unlinkedRowCount))
            val selfEntry = formatId == ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier.value
            // A1: only a session with nothing to map (no link keys AND no unlinked payment rows)
            // skips Step 1. Any link key or unlinked row keeps the user on Step 1.
            val nothingToMap = links.isEmpty() && unlinkedRowCount == 0
            if (selfEntry || nothingToMap) {
                dispatch(P503UiEvent.SetHigImportStage(HigImportStage.PREVIEW))
                applyImportSessionPreviewPrefillSlot?.invoke(inputRef, formatId)
                readImportReviewScopeFirstPage(
                    ImportReviewScope.Session(inputRef),
                    onlyExpenseAndIncome = overview.importOnlyExpenseAndIncome,
                )
            }
        }
    }

    /** D-376 batch 3A: the explicit HIG step transition (Stage 3B's navigation). */
    fun setHigImportStage(stage: HigImportStage) {
        dispatch(P503UiEvent.SetHigImportStage(stage))
    }

    /**
     * Review B2: 继续上次导入 from the ENTRY panel. Returning to ENTRY ends the tracked scope, so
     * this re-enters the last intake through the SAME begin/links path a fresh intake uses: the
     * session's real format and account links are restored, its loaded rows/cursor are kept (the
     * begin event sees them as this session's), and an all-mapped session lands on PREVIEW.
     */
    fun continueHigImportSession() {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val inputRef = overview.importReview?.lastIntakeSession?.inputRef ?: return
        val formatId = overview.higSessionFormatId ?: currentHigFormatId() ?: return
        startHigImportSteps(inputRef, formatId)
    }

    /** D-376 batch 3A: retry the ACCOUNT_LINK step's bounded link read. */
    fun retryHigAccountLinks(inputRef: String) {
        val formatId = (latestState.value as? P503AppState.OverviewEmpty)?.higSessionFormatId
        dispatch(P503UiEvent.SetHigImportStage(HigImportStage.ACCOUNT_LINK))
        scope.launch {
            val read = loadImportSessionAccountLinkRead(inputRef)
            // Review B1: a failed retry stays distinguishable from a genuinely empty session.
            dispatch(
                P503UiEvent.HigAccountLinksLoaded(
                    inputRef = inputRef,
                    links = read?.first ?: emptyList(),
                    formatId = formatId,
                    loadFailed = read == null,
                    unlinkedRowCount = read?.second ?: 0,
                ),
            )
        }
    }

    /**
     * D-376 batch 3A: a `CreateAccount` accepted while an account-link key awaited a new local
     * account persists that ONE mapping and lands it in the reducer (which also clears the pending
     * key). Only the target row is updated: a full links reload would wipe the user's unsaved
     * optimistic choices on the other keys. Any other command result, surface or absent created
     * account is a no-op.
     */
    fun persistHigCreatedAccountMapping(result: CatalogCommandResult) {
        if (result !is CatalogCommandResult.Accepted) return
        val createdAccountId = result.receipt.createdManageableAccountId ?: return
        val overview =
            when (val current = latestState.value) {
                is P503AppState.OverviewEmpty -> current
                is P503AppState.ImportBatchConfirm -> current.overview
                else -> return
            }
        if (!overview.importSurface) return
        // A1: Step 2/3 的「＋ 新建账户」回填到对应槽位（草稿），不改永久映射表。
        if (overview.higPendingAccountCreateSlot != null) {
            dispatchHigImportAccountCreated(overview, createdAccountId, ::dispatch)
            return
        }
        val pendingKey = overview.higPendingAccountLinkKey ?: return
        // Review B3: persist under the session's REAL format (threaded by the begin event), never
        // one derived from the page-1 rows. Review B3: only the target row is updated — a full
        // links reload would wipe the user's unsaved optimistic choices on the other keys.
        val formatId = overview.higSessionFormatId ?: return
        scope.launch {
            saveImportAccountMappings(formatId, mapOf(pendingKey to createdAccountId))
            dispatch(P503UiEvent.HigLinkAccountKeyToLocal(pendingKey, createdAccountId))
        }
    }

    /**
     * D-376 batch 3A: the HIG OnlyExpenseAndIncome toggle. The reducer prunes the loaded
     * selection; when a session is open the host re-reads its FIRST filtered page so the window
     * itself matches the toggle (an unfiltered list can never stand behind a filter claim).
     */
    fun setImportOnlyExpenseAndIncome(enabled: Boolean) {
        dispatch(P503UiEvent.ToggleImportOnlyExpenseAndIncome(enabled))
        val reviewScope = (latestState.value as? P503AppState.OverviewEmpty)?.importReview?.currentImportReviewScope() ?: return
        if (reviewScope is ImportReviewScope.Session) {
            readImportReviewScopeFirstPage(reviewScope, onlyExpenseAndIncome = enabled)
        }
    }

    /** D-376 batch 3A: one account-link choice, persisted for the session format. */
    fun linkHigAccountKeyToLocal(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        dispatch(P503UiEvent.HigLinkAccountKeyToLocal(accountLinkKey, accountId))
        // Review B3: the real session format, threaded by the begin event.
        val formatId = (latestState.value as? P503AppState.OverviewEmpty)?.higSessionFormatId ?: return
        scope.launch { saveImportAccountMappings(formatId, mapOf(accountLinkKey to accountId)) }
    }

    /**
     * A1: assigns one local account to every session row without a payment-method link key.
     * Reads the candidate ids under a lease and writes ONLY the in-session drafts — never
     * import_payment_account_mapping, which requires an explicit account_link_key.
     */
    fun applyHigUnlinkedFundingAccount(accountId: AccountId) {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val inputRef = overview.importReview?.openSessionInputRef ?: overview.importReview?.lastIntakeSession?.inputRef ?: return
        scope.launch(Dispatchers.Default) {
            val outcome =
                try {
                    ledger.leased { facade, _ ->
                        facade.importAccountLinkRead?.loadUnlinkedSessionPaymentCandidateIds(ledger.ledgerId, inputRef)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            scope.launch {
                val ids = (outcome as? LeaseOutcome.Completed)?.value.orEmpty()
                if (ids.isEmpty()) return@launch
                dispatch(
                    P503UiEvent.HigBulkUpdateFundingAccount(
                        candidateIds = ids.map(::ImportCandidateId).toSet(),
                        accountId = accountId,
                    ),
                )
            }
        }
    }

    /** A1: one inline funding-account choice on the HIG preview/confirm steps (draft only). */
    fun updateHigImportFundingAccount(
        candidateId: ImportCandidateId,
        accountId: AccountId,
    ) {
        dispatch(P503UiEvent.HigInlineUpdateFundingAccount(candidateId, accountId))
    }

    /** A1: one account chosen for a batch of HIG session candidates (draft only). */
    fun assignHigImportFundingAccount(
        candidateIds: Set<ImportCandidateId>,
        accountId: AccountId,
    ) {
        dispatch(P503UiEvent.HigBulkUpdateFundingAccount(candidateIds, accountId))
    }

    /** A1: one account chosen on the row's real slot (draft only). */
    fun updateHigImportAccount(
        candidateId: ImportCandidateId,
        slot: ImportAccountSlot,
        accountId: AccountId,
    ) {
        dispatch(P503UiEvent.HigInlineUpdateImportAccount(candidateId, slot, accountId))
    }

    /** A1: one account chosen for a slot across a set of session candidates (draft only). */
    fun assignHigImportAccount(
        candidateIds: Set<ImportCandidateId>,
        slot: ImportAccountSlot,
        accountId: AccountId,
    ) {
        dispatch(P503UiEvent.HigBulkUpdateImportAccount(candidateIds, slot, accountId))
    }

    /** A1: one direction-isolated category applied to a candidate set (draft only). */
    fun bulkUpdateHigImportCategory(
        candidateIds: Set<ImportCandidateId>,
        categoryId: CategoryId,
    ) {
        dispatch(P503UiEvent.HigBulkUpdateCategory(candidateIds, categoryId))
    }

    /** A1: Step 2/3 「＋ 新建账户」预置槽位账户类型并记住回填目标。 */
    fun prepareHigAccountCreateForImport(
        slot: ImportAccountSlot,
        candidateIds: Set<ImportCandidateId>,
    ) {
        dispatch(P503UiEvent.HigPrepareAccountCreateForImport(slot, candidateIds))
    }

    /**
     * A1: 用户要求「加载并导入全部」。游标还在时反复读取当前筛选下的下一页直到耗尽（10,000 上限），
     * 全部落回后全选可导入行并进入批量确认；读取失败保留当前行并给可重试失败条。
     */
    fun importAllHigImportCandidates() {
        runImportAllHigImportCandidates(
            ledger = ledger,
            scope = scope,
            latestState = { latestState.value },
            dispatch = ::dispatch,
            requestImportBatchConfirm = ::requestImportBatchConfirm,
        )
    }

    /** D-376 batch 3A: open the shared CreateAccount form for one source key. */
    fun prepareHigAccountCreateForLink(accountLinkKey: String) {
        dispatch(P503UiEvent.HigPrepareAccountCreateForLink(accountLinkKey))
    }

    /**
     * D-376 batch 3A: 下一步 from the account-link step. Saves every chosen mapping in ONE batch,
     * applies the bounded prefill, and reads the session page with the current filter.
     */
    fun proceedFromHigAccountLinks() {
        val overview = latestState.value as? P503AppState.OverviewEmpty ?: return
        val view = overview.importReview ?: return
        val inputRef = view.openSessionInputRef ?: view.lastIntakeSession?.inputRef ?: return
        // Review B3: the real session format, never derived from the loaded page-1 rows.
        val formatId = overview.higSessionFormatId ?: return
        val mappings =
            overview.higAccountLinks
                .mapNotNull { link -> link.mappedAccountId?.let { accountId -> link.accountLinkKey to accountId } }
                .toMap()
        dispatch(P503UiEvent.HigProceedFromAccountLinks)
        scope.launch {
            if (mappings.isNotEmpty()) saveImportAccountMappings(formatId, mappings)
            applyImportSessionPreviewPrefillSlot?.invoke(inputRef, formatId)
            readImportReviewScopeFirstPage(
                ImportReviewScope.Session(inputRef),
                onlyExpenseAndIncome = overview.importOnlyExpenseAndIncome,
            )
        }
    }

    /**
     * D-376 batch 3A: one inline category choice on the preview. The in-memory draft updates in
     * the reducer; the host persists the draft best-effort and the explicit merchant/category
     * memory (a generated fallback the user never picked is never remembered).
     */
    fun updateHigImportCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        val overview =
            when (val current = latestState.value) {
                is P503AppState.OverviewEmpty -> current
                is P503AppState.ImportBatchConfirm -> current.overview
                else -> return
            }
        val view = overview.importReview ?: return
        val row = view.rows.firstOrNull { it.candidateId == candidateId } ?: return
        val formatId = row.sessionFormatId ?: currentHigFormatId() ?: return
        val draft = (view.decisionDrafts[candidateId] ?: ImportDecisionDraft()).copy(categoryId = categoryId)
        val expectedRevision = importDraftRevisions[candidateId]
        dispatch(P503UiEvent.HigInlineUpdateCategory(candidateId, categoryId))
        scope.launch(Dispatchers.Default) {
            // Reuse the ONE draft-write serialization so a rapid second inline edit presents the
            // revision the first save landed instead of a stale CAS.
            val outcome =
                saveHigInlineImportCategoryDraft(
                    ledger = ledger,
                    row = row,
                    candidateId = candidateId,
                    draft = draft,
                    expectedRevision = expectedRevision,
                    importDraftSaveMutex = importDraftSaveMutex,
                )
            when (outcome) {
                is ImportInlineDraftSaveResult.Saved -> importDraftRevisions[candidateId] = outcome.revision
                is ImportInlineDraftSaveResult.Invalid ->
                    scope.launch {
                        dispatch(P503UiEvent.ImportDraftSaveResult(candidateId, conflict = false, error = outcome.message))
                    }
                ImportInlineDraftSaveResult.Failed, null -> Unit
            }
            // The explicit user choice may also become a merchant/category memory.
            saveUserMerchantCategoryMemory(formatId, candidateId, categoryId)
        }
    }

    /** D-376 batch 3A: select/deselect every loaded selectable HIG row. */
    fun selectAllHigImportCandidates(selectAll: Boolean) {
        dispatch(P503UiEvent.HigSelectAllImportCandidates(selectAll))
    }

    /** D-376 batch 3A: 「查看已导入月份」 — moves the shared month cursor and re-requests it. */
    fun viewImportedMonth(month: String) {
        val before = latestState.value as? P503AppState.OverviewEmpty ?: return
        dispatch(P503UiEvent.HigViewImportedMonthFromCompletion(month))
        val landed = latestState.value as? P503AppState.OverviewEmpty ?: return
        // An out-of-domain month (or a malformed string) is absorbed by the reducer; only a real
        // cursor/surface move re-requests the monthly (and budget) payload.
        if (landed.selectedMonth == before.selectedMonth && landed.importSurface == before.importSurface) return
        coordinator.requestMonthlyNow(landed)
        coordinator.requestBudgetMonthNow(landed)
    }

    /** D-376 batch 3A: dismiss the completion and return to PREVIEW. */
    fun dismissHigImportCompletion() {
        dispatch(P503UiEvent.DismissHigImportCompletion)
    }

    // D-376 batch 3A: wire the early call sites' forward slots now that both bodies exist. The
    // assignment runs during composition, before any LaunchedEffect/user callback can invoke them.
    readLatestImportMonthSlot = ::readLatestImportMonth
    startHigImportStepsSlot = ::startHigImportSteps

    /**
     * The bounded preview prefill: one session's rows, saved drafts, account mappings, merchant
     * memory, legacy semantic mappings and the lazy standard fallbacks feed ONE pure projection.
     * The landing event is dispatched only for the OverviewEmpty view of the SAME session and
     * only on the graph generation the reads ran under.
     */
    fun applyImportSessionPreviewPrefill(
        inputRef: String,
        formatId: String,
    ) {
        val current = latestState.value as? P503AppState.OverviewEmpty ?: return
        val view = current.importReview ?: return
        // D-376 batch 3A: the HIG steps read the last intake without switching the list into the
        // management filter, so a null open-session ref also matches the last intake's handle.
        val tracksSession =
            view.openSessionInputRef == inputRef ||
                (view.openSessionInputRef == null && view.lastIntakeSession?.inputRef == inputRef)
        if (!tracksSession) return
        val existingDrafts = view.decisionDrafts
        val userEditedDraftCandidateIds = view.userEditedDraftCandidateIds
        val started =
            coordinator.startImportPreviewPrefillOnce {
                scope.launch(Dispatchers.Default) {
                    var runGeneration: Generation? = null
                    val prefill =
                        try {
                            val outcome =
                                ledger.leased { facade, generation ->
                                    runGeneration = generation
                                    val drafts =
                                        computeImportSessionPreviewPrefill(
                                            facade = facade,
                                            ledgerId = ledger.ledgerId,
                                            inputRef = inputRef,
                                            formatId = formatId,
                                            existingDrafts = existingDrafts,
                                            userEditedDraftCandidateIds = userEditedDraftCandidateIds,
                                        )
                                    ImportPreviewPrefillRead(
                                        drafts = drafts,
                                        catalogPair = if (drafts == null) null else readCatalogDisplayPair(facade),
                                    )
                                }
                            when (outcome) {
                                is LeaseOutcome.Completed -> outcome.value
                                LeaseOutcome.NotReady -> null
                            }
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (_: Exception) {
                            null
                        }
                    scope.launch {
                        coordinator.importPreviewPrefillCompleted()
                        // M-5: a session switch that arrived during this read is re-run ONCE, but
                        // only while it still matches the visible session.
                        val pending = coordinator.consumePendingImportPreviewPrefill()
                        val landingGeneration = runGeneration
                        if (landingGeneration != null &&
                            ledger.isCurrentGeneration(landingGeneration) &&
                            prefill != null &&
                            prefill.drafts != null
                        ) {
                            prefill.catalogPair?.let { pair ->
                                installCatalogDisplayPair(
                                    cachedSnapshot = cachedCatalogSnapshotState,
                                    cachedCatalog = cachedAuthoritativeCatalogState,
                                    loadFailure = catalogLoadFailureState,
                                    fresh = pair,
                                )
                            }
                            dispatch(P503UiEvent.ApplyImportPreviewPrefill(inputRef, prefill.drafts))
                        }
                        if (pending != null) {
                            val visibleSession = (latestState.value as? P503AppState.OverviewEmpty)?.importReview?.openSessionInputRef
                            if (visibleSession == pending.first) {
                                applyImportSessionPreviewPrefill(pending.first, pending.second)
                            }
                        }
                    }
                }
            }
        if (!started) {
            // The slot is held by another prefill: remember the newest target so the holder's
            // landing hop can run it instead of silently dropping the session switch.
            coordinator.deferImportPreviewPrefill(inputRef, formatId)
        }
    }

    // D-376 batch 3A: the HIG step helpers above call the prefill through this slot (the
    // declaration-order pattern used by the other early call sites).
    applyImportSessionPreviewPrefillSlot = ::applyImportSessionPreviewPrefill

    /**
     * P7-04.D: one Unknown item's 核对 (Q10.2) — the equivalent replay with the SAME requestId and
     * the SAME authorization clock sample over the latest rows (sources are immutable, so the
     * rebuilt request is equivalent to the dispatched one). The spine's claim-gated
     * `resolveConfirm` returns the original receipt (判成功) or types the equivalence break (判冲
     * 突)； an unreadable replay stays Unknown (仍未知 — the entry stays, 不自动重试). A Confirmed
     * verdict also re-reads the list so the item reads `confirmed`. P704D-QUAL-01/SPEC-02: the
     * guarded body and the finally hop keep the check's single-flight slot always releasable; a
     * pre-phase failure is the StillUnknown verdict (retryable), never a stranded run. A verdict
     * that completes the run's terminal set also arms monthly trigger (f) (P7-03 FIX-STALE-1,
     * D-153) — see the second call site in the finally hop below.
     */
    fun checkImportUnknownItem(candidateId: ImportCandidateId) {
        dispatch(P503UiEvent.ImportUnknownItemCheck(candidateId))
        val target = resolveImportUnknownCheckTarget(latestState.value, candidateId) ?: return
        val (item, confirmedAt) = target
        // Captured on the main thread before the background run (the batch states absorb every
        // draft-changing event, so these are the authorization-time values).
        val drafts =
            when (val current = latestState.value) {
                is P503AppState.ImportBatchSubmitting -> current.overview.importReview?.decisionDrafts ?: emptyMap()
                is P503AppState.OverviewEmpty -> current.importReview?.decisionDrafts ?: emptyMap()
                else -> emptyMap()
            }
        coordinator.submitImportUnknownCheckOnce {
            scope.launch(Dispatchers.Default) {
                // P704D-QUAL-01/SPEC-02: the guarded body keeps the check's single-flight slot
                // always releasable — the finally hop releases and dispatches the verdict after
                // any earlier hops (main-dispatcher FIFO). A pre-phase failure (the list re-read
                // or the use-case factory threw) maps to the SAME null-context path as an
                // unreadable replay: the verdict is StillUnknown (仍未知 — the item keeps its
                // check entry, the user can retry; never a stranded run).
                var outcome: ImportUnknownCheckOutcome = ImportUnknownCheckOutcome.StillUnknown
                // P7-06 06.1 (D-176; spec 4.3/4.4): the check runs under one lease; the captured
                // generation gates the landing below.
                var checkGeneration: Generation? = null
                try {
                    ledger.leased { facade, generation ->
                        checkGeneration = generation
                        val prePhase =
                            importBatchDispatchPrePhase(
                                // D-8 second slice (spec §14; D-321): the bounded read for the ONE
                                // Unknown item's candidate id — the same id-set contract as the
                                // dispatch pre-phase above. Equivalence: the check's only row
                                // consumer is importUnknownCheckContext's
                                // `rows.rows.firstOrNull { it.candidateId == item.candidateId }`
                                // (P503ImportBatchPresentation.kt:410); a missing row still means
                                // "unreadable row" (StillUnknown), exactly as with the whole-list
                                // read.
                                loadRows = {
                                    facade.queryImportReviewRows
                                        ?.queryRowsForCandidates(ledger.ledgerId, listOf(item.candidateId.value))
                                        ?: ImportReviewRowsResult.Unavailable
                                },
                                loadUseCases = { facade.importConfirmUseCases?.invoke() },
                            )
                        if (prePhase is ImportBatchDispatchPrePhase.Ready) {
                            val context =
                                importUnknownCheckContext(
                                    item,
                                    prePhase.rows,
                                    drafts,
                                    confirmedAt,
                                    prePhase.useCases,
                                    ledger.ledgerId,
                                    ledger.parseAmount,
                                    ledger.currency,
                                )
                            outcome = runImportUnknownItemCheck(context) { useCase, request -> useCase.execute(request) }
                        }
                    }
                } finally {
                    scope.launch {
                        coordinator.importUnknownCheckCompleted()
                        if (checkGeneration != null && !ledger.isCurrentGeneration(checkGeneration)) {
                            // Stale generation: discard the verdict entirely.
                            return@launch
                        }
                        dispatch(P503UiEvent.ImportUnknownItemCheckResult(item, outcome))
                        if (outcome is ImportUnknownCheckOutcome.Confirmed) {
                            requestImportReviewRowsRead()
                        }
                        // Trigger (f) second call site (P7-03 FIX-STALE-1, D-153): the SAME
                        // shared all-terminal gate as the dispatch loop's completed branch — a
                        // 核对 verdict that completes the run's terminal set arms here; a
                        // mid-batch resolution (state still ImportBatchSubmitting), a
                        // StillUnknown verdict, or a summary still holding another Unknown arms
                        // nothing (the run continues or stays incomplete — its completing site
                        // arms exactly once).
                        // P7-08 08.D (A07): the arm landing runs through the JVM-assertable seam.
                        armAfterImportBatchConfirmation(latestState.value, coordinator)
                    }
                }
            }
        }
    }

    // The platform pick results flow back through the composition root's channel (spec 4.1.1: the
    // result never rides the port's signature). The delivery thread is the UI thread on both ends
    // (the SAF callback runs on main; the desktop modal chooser blocks inside the UI event
    // handler, AB-CLI-QUAL-05), so the dispatch and the coordinator decision are safe there.
    DisposableEffect(ledger) {
        ledger.importPickResultChannel?.subscribe(::handleImportPickResult)
        onDispose { ledger.importPickResultChannel?.subscribe(null) }
        // P8-04 i1 (D-11): the template download's typed outcome rides its own channel (the
        // pick-channel shape). The i1 seam is the wiring only: the outcome is diagnosed here and
        // the full user-visible failure/success surfacing lands with the i4 device leg (spec
        // section 4 i1/i4 split; registered, not forgotten).
        ledger.importTemplateResultChannel?.subscribe { result ->
            when (result) {
                is ImportTemplateDownloadResult.Succeeded -> StartupTrace.emit("import.templateDownload ok bytes=${result.bytes}")
                ImportTemplateDownloadResult.WriteFailed -> StartupTrace.emit("import.templateDownload write failed")
                ImportTemplateDownloadResult.Cancelled -> Unit
            }
        }
        onDispose { ledger.importTemplateResultChannel?.subscribe(null) }
    }

    // P7-09 09.0 (spec sections 2.1/2.2; D-225 Q19): the inbound neutral navigation requests flow
    // back through the composition root's channel (the pick-channel precedent). The channel buffers
    // one undelivered cold-start request, so a share received before this subscription is not lost;
    // it drains here on subscribe and is routed through [onExternalNavigationRequested]. The
    // channel rides the composition root's P503App argument rather than the lease scope, so the
    // shared lease surface (`LedgerLeaseScope`) is untouched by this batch.
    DisposableEffect(ledger, externalNavigationChannel, inboundHostToken) {
        // ACC-D-SHARE-01: the binding is keyed by the host token so the channel can refuse to hand a
        // request to a host that is not the resumed one (a previous instance keeps its composition
        // alive in a live process).
        externalNavigationChannel?.subscribe(inboundHostToken) { request ->
            // ACC-D-SHARE-02: a NEW inbound result supersedes the previous refusal notice, so a stale
            // "无法接收这次分享" can never stay on screen together with the freshly held share's strip.
            hostShareRejection = null
            onExternalNavigationRequested(request)
        }
        // ACC-D-SHARE-02: a refused inbound share has no request to route, so it rides its own
        // binding on the same channel and lands as the visible refusal strip.
        externalNavigationChannel?.subscribeShareRejections(inboundHostToken) { reason ->
            hostShareRejection = reason
        }
        onDispose {
            externalNavigationChannel?.subscribe(inboundHostToken, null)
            externalNavigationChannel?.subscribeShareRejections(inboundHostToken, null)
        }
    }

    // P7-09 09.B (D-226) / P8-00 shell (D-301): load the EXISTING import surface when the overview
    // carries the state-internal importSurface route with no projection yet. An inbound
    // `OpenImportTab` request (and the drawer's 导入账单 entry) does NOT pass through the tab bar's
    // `onSelectTab` lambda — F-Q1 fix round: that lambda's former first-load block was dead (dispatch
    // lands synchronously and the SelectTab reducer always clears importSurface, so its importSurface
    // condition could never be true) and was removed — so the load is driven from the LANDED state
    // here. This state-keyed effect is the ONE first-load trigger (`requestImportReview` on
    // `importReview == null`; the surface's refresh button re-requests later loads). A wired/unwired
    // surface is handled inside [requestImportReview] (it returns early and dispatches nothing when
    // the import-review rows surface is absent), so an unwired composition renders no dead load.
    // The read itself is leased and generation-gated; this effect only starts it.
    LaunchedEffect(state) {
        val overview = state as? P503AppState.OverviewEmpty ?: return@LaunchedEffect
        if (overview.importSurface && overview.importReview == null) {
            requestImportReview()
        }
    }

    // P7-02.D E-4: the authoritative snapshot with the pinned-first sort derivation applied to
    // its account and category lists (ordering only; the rows themselves are untouched).
    // A-PERF (spec section 2.3): reads the CACHED snapshot — this function serves the
    // composition-time event payloads (SelectTab/detail) and must never hit the database on the
    // main thread. The cache refresh is [requestCatalogSnapshotLoad] (single-flight background);
    // a null cache is propagated as-is so every consumer applies its own honest loading
    // placeholder instead of an empty authoritative catalog (S2-2).
    fun pinnedCatalogSnapshot(): CatalogSnapshotView? {
        val snapshot = cachedCatalogSnapshot ?: return null
        return CatalogSnapshotView(
            snapshot.catalogVersion,
            EntryPinOrdering.sortAccounts(snapshot.manageableAccounts, pinnedTargets),
            EntryPinOrdering.sortCategories(snapshot.categories, pinnedTargets),
        )
    }

    // The ACCOUNTS tab reads the reducer's `catalogSnapshot`; the cache can land AFTER the overview
    // exists, so this extracts effect writes the loaded cache back once (the reducer only fills a
    // still-null field and never clears the notice/dialog).
    SyncCatalogSnapshotToOverview(
        state = state,
        cachedVersion = cachedCatalogSnapshot?.catalogVersion,
        cachedSnapshot = cachedCatalogSnapshot,
        pinnedSnapshot = ::pinnedCatalogSnapshot,
        dispatch = ::dispatch,
    )

    /**
     * P7-01.D: run one catalog command, then refresh the shared session and read the fresh
     * authoritative snapshot. `refreshCatalog()` reloads the catalog so options/reads/summaries
     * continue from the same version without a restart; a typed conflict is surfaced as a
     * banner and never retried automatically.
     *
     * A-PERF (spec section 2.3): the event payload's fresh snapshot comes from the session the
     * command just refreshed (`facade.catalogSnapshot()` after `facade.refreshCatalog()`, the
     * same synchronous pair the catalog-command path already owned — this path's WRITE chain is
     * the spec's out-of-scope disclosure; only the snapshot's *consumer* copies stay cached).
     * The load also updates the cached snapshot so the composition reads stay cache-only; a
     * failed load keeps the previous cache (S2-3).
     *
     * APSPEC-01: the event payload applies the SAME pinned-first ordering the previous
     * `pinnedCatalogSnapshot()` carried (EntryPinOrdering, the P7-02.D E-4 display order), so a
     * command completion / refresh keeps the management lists visually identical to the
     * SelectTab entry. The CACHE deliberately stores the raw authoritative order (the persisted
     * sequence) and every cached read applies the ordering at read time
     * ([pinnedCatalogSnapshot] / the detail screen), so a pin toggle cannot leak a
     * pin-sorted copy into the cache.
     */
    fun dispatchCatalogCommandResult(result: CatalogCommandResult) {
        dispatchCatalogCommandResultCore(
            ledger = ledger,
            latestState = latestState,
            cachedSnapshot = cachedCatalogSnapshotState,
            cachedCatalog = cachedAuthoritativeCatalogState,
            loadFailure = catalogLoadFailureState,
            pinnedTargets = { pinnedTargets },
            refresh = ::refresh,
            dispatch = ::dispatch,
            persistHigCreatedAccountMapping = ::persistHigCreatedAccountMapping,
            result = result,
        )
    }

    fun runCatalogToggle(event: P503UiEvent) {
        launchCatalogToggleCommand(
            scope = scope,
            ledger = ledger,
            latestState = latestState,
            cachedSnapshot = cachedCatalogSnapshotState,
            loadFailure = catalogLoadFailureState,
            requestCatalogSnapshotLoad = ::requestCatalogSnapshotLoad,
            dispatch = ::dispatch,
            dispatchCatalogCommandResult = ::dispatchCatalogCommandResult,
            event = event,
        )
    }

    // P7-02.D E-4: persist the pin toggle first (typed zero-write rejection for a missing or
    // cross-ledger target), then install the store's authoritative membership into both the host
    // mirror and the reducer; a rejection leaves the pure state untouched.
    // A-02 FIX-PIN-3: the same success also re-derives the management projection from the updated
    // pin set (the cached snapshot is read, never the database) so the ACCOUNTS lists re-sort on
    // the spot — the event carries it instead of a CatalogSnapshotRefreshed dispatch, which would
    // clear the open notice/dialog.
    fun runPinToggle(target: EntryPinTarget) {
        scope.launch {
            // P7-06 06.1 (spec 4.3(c)): the pin store write runs under an operation lease.
            when (val result = ledger.probe { facade -> facade.entryPreferences?.togglePin(target, ledger.ledgerClock.now()) }) {
                is EntryPinResult.Toggled -> {
                    pinnedTargets = if (result.pinned) pinnedTargets + target else pinnedTargets - target
                    dispatch(P503UiEvent.TogglePin(target, result.pinned, pinnedCatalogSnapshot()))
                }
                is EntryPinResult.Rejected, null -> Unit
            }
        }
    }

    fun runCatalogForm(dialog: CatalogDialog) {
        launchCatalogFormCommand(
            scope = scope,
            ledger = ledger,
            latestState = latestState,
            cachedSnapshot = cachedCatalogSnapshotState,
            loadFailure = catalogLoadFailureState,
            requestCatalogSnapshotLoad = ::requestCatalogSnapshotLoad,
            dispatch = ::dispatch,
            dispatchCatalogCommandResult = ::dispatchCatalogCommandResult,
            dialog = dialog,
        )
    }

    // Explicit refresh used by the management screen: reload the shared session and install the
    // reloaded projection (a no-op command success path). The read model is re-queried against the
    // reloaded session too, for the same HOME-freshness reason as the command success path.
    // A-PERF (spec section 2.3): the explicit refresh is the one user action that legitimately
    // reads the freshly refreshed session synchronously (its own button press, the same
    // synchronous pair the command path owns) — the result also updates the cached snapshot so
    // every composition-time consumer stays cache-only.
    // APSPEC-01: the event payload applies the same pinned-first ordering as every other
    // catalog-snapshot entry point (EntryPinOrdering; the cache keeps the raw authoritative
    // order, see [dispatchCatalogCommandResult]).
    fun refreshCatalogSnapshot() {
        // P7-06 06.1 (spec 4.3(b)): the synchronous refresh + snapshot pair runs under one lease.
        // D-369 B: the same probe reads the catalog the refreshed snapshot belongs to, so the cached
        // display pair advances together (and a rename/new account is visible to the Android home
        // row without a restart).
        val freshPair =
            ledger.probe { facade ->
                facade.refreshCatalog()
                val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
                val catalog =
                    if (snapshot == null) {
                        null
                    } else {
                        runCatching { facade.currentAuthoritativeCatalog() }.getOrNull()
                    }
                snapshot to catalog
            }
        // Fired BEFORE the degenerate-snapshot return (the base order): an unavailable snapshot
        // must not drop the read-model refresh chain.
        refresh()
        val freshSnapshot = freshPair?.first
        val freshCatalog = freshPair?.second
        val snapshot = freshSnapshot ?: return
        // D-369 B: never half-new — the same landing decision keeps both previous halves when the
        // fresh pair is incomplete.
        val landed =
            landCatalogDisplayPair(
                cachedCatalogSnapshot,
                cachedAuthoritativeCatalog,
                CatalogDisplayPair(freshSnapshot, freshCatalog),
            )
        cachedCatalogSnapshot = landed.snapshot
        cachedAuthoritativeCatalog = landed.catalog
        // A landed snapshot supersedes any stale first-load failure, so the retry copy cannot
        // outlive the data it described.
        if (landed.snapshot != null) catalogLoadFailure = null
        val payload =
            CatalogSnapshotView(
                snapshot.catalogVersion,
                EntryPinOrdering.sortAccounts(snapshot.manageableAccounts, pinnedTargets),
                EntryPinOrdering.sortCategories(snapshot.categories, pinnedTargets),
            )
        // F1 (N-5): same overview-only guard as the command success path.
        dispatchCatalogOutcomeIfOverview(latestState.value, P503UiEvent.CatalogSnapshotRefreshed(payload), ::dispatch)
    }

    /**
     * The retry action of the accounts/import surfaces. With no cached snapshot the first load
     * failed (or never landed), so re-run the diagnosed background load — the explicit retry clears
     * the stored reason first, and the single-flight admission keeps a duplicate tap cheap. With a
     * cached snapshot the ordinary explicit refresh is the right action (it reloads the session and
     * installs the new display pair).
     */
    fun retryOrRefreshCatalogSnapshot() {
        if (cachedCatalogSnapshot == null) {
            catalogLoadFailure = null
            requestCatalogSnapshotLoad()
        } else {
            refreshCatalogSnapshot()
        }
    }

    // P702SPEC-03: run one counterparty directory command from the editor dialog. A successful
    // command closes the dialog and bumps the option refresh marker; a typed rejection is
    // absorbed safely — the dialog stays open with the typed text and nothing is dispatched.
    // A-02 FIX-LEND-1 (D-152): a successful command also refreshes the shared catalog session's
    // authority (the same existing convention as the catalog-command path in
    // [dispatchCatalogCommandResult] and [refreshCatalogSnapshot]) BEFORE the option projections
    // re-derive — the create wrote a directory row the session's authority did not know, so the
    // subsequent LEND/COLLECT commit's authoritative read failed its consistency gate into a
    // full-screen READ failure until a restart. Rename rewrites no posting reference, so the
    // refresh is harmless and keeps the convention uniform. The failure handling stays exactly
    // the catalog-command path's shape (no added failure surface).
    fun runCounterpartyForm(dialog: CounterpartyDialog) {
        if (!ledger.surfaces.counterpartyCommands) return
        scope.launch {
            // P7-06 06.1 (spec 4.3(c)): the counterparty command + refresh run under one lease.
            val refreshed =
                ledger.probe { facade ->
                    val commands = facade.counterpartyCommands ?: return@probe false
                    val result =
                        when (dialog) {
                            is CounterpartyDialog.Create -> commands.create.execute(ledger.ledgerId, dialog.nameText)
                            is CounterpartyDialog.Rename -> commands.rename.execute(ledger.ledgerId, dialog.counterpartyId, dialog.nameText)
                        }
                    if (shouldRefreshOptionsAfterCounterpartyCommand(result)) {
                        facade.refreshCatalog()
                        true
                    } else {
                        false
                    }
                } ?: false
            if (refreshed) {
                counterpartyVersion++
                dispatch(P503UiEvent.DismissCounterpartyDialog)
            }
        }
    }

    // P7-02.D E-2: the "record again" affordance and its host reset (hoisted occurred-at text)
    // live in the dispatch guard and the tab shell below; the reducer effect, the retainedIntent
    // payload and the injection channel were frozen and implemented in P7-02.A.
    fun retainedIntentRevalidation(): RetainedIntentRevalidation =
        RetainedIntentRevalidation(
            accountIds =
                buildSet {
                    options.paymentAccounts.forEach { add(it.accountId) }
                    incomeOptions.receivingAccounts.forEach { add(it.accountId) }
                    transferOptions.ownedAssetAccounts.forEach { add(it.accountId) }
                    lendingOptions.ownedAssetAccounts.forEach { add(it.accountId) }
                },
            expenseCategoryIds =
                buildSet {
                    options.expenseCategories.forEach { add(it.categoryId) }
                    transferOptions.feeCategories.forEach { add(it.categoryId) }
                },
            incomeCategoryIds =
                buildSet {
                    incomeOptions.incomeCategories.forEach { add(it.categoryId) }
                    lendingOptions.interestCategories.forEach { add(it.categoryId) }
                },
        )

    // P7-02.A: the account/category labels depend on the draft type; both are resolved from
    // the authoritative options and fall back to the draft id values in the reducer.
    fun accountLabel(draft: TypedEntryDraft): String =
        when (draft) {
            is IncomeDraft -> incomeOptions.receivingAccounts.firstOrNull { it.accountId == draft.receivingAccountId }?.label ?: ""
            is ExpenseDraft -> options.paymentAccounts.firstOrNull { it.accountId == draft.paymentAccountId }?.label ?: ""
            is TransferDraft -> transferOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.sourceAccountId }?.label ?: ""
            is LendDraft -> lendingOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.fundingAccountId }?.label ?: ""
            is CollectDraft -> lendingOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.destinationAccountId }?.label ?: ""
            // P8-03 i2b (D-312; spec section 2.2): the confirmation page's 到账账户 row is the
            // refund's primary account, i.e. its arrival account.
            is RefundReceiptDraft -> transferOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.destinationAccountId }?.label ?: ""
        }

    fun categoryLabel(draft: TypedEntryDraft): String =
        when (draft) {
            is IncomeDraft -> incomeOptions.incomeCategories.firstOrNull { it.categoryId == draft.categoryId }?.label ?: ""
            is ExpenseDraft -> options.expenseCategories.firstOrNull { it.categoryId == draft.categoryId }?.label ?: ""
            is TransferDraft -> transferOptions.feeCategories.firstOrNull { it.categoryId == draft.feeCategoryId }?.label ?: ""
            is LendDraft -> lendingOptions.counterparties.firstOrNull { it.counterpartyId == draft.counterpartyId }?.name ?: ""
            is CollectDraft -> lendingOptions.interestCategories.firstOrNull { it.categoryId == draft.interestCategoryId }?.label ?: ""
            // P8-03 i2b (D-312; spec section 2.4): the refund category is inherited read-only and
            // resolved by the reducer from the candidate page, so the host resolves nothing here.
            is RefundReceiptDraft -> ""
        }

    // A-02 FIX-CONFIRM-1: the two type-owned confirmation labels. A `null` (the type owns no such
    // row, or the object was never resolved) lets the reducer fall back to the draft id.
    fun destinationAccountLabel(draft: TypedEntryDraft): String? =
        when (draft) {
            is TransferDraft -> transferOptions.ownedAssetAccounts.firstOrNull { it.accountId == draft.destinationAccountId }?.label
            // P8-03 i2b (D-312): a refund's arrival account is its primary account, not this row.
            is RefundReceiptDraft -> null
            else -> null
        }

    fun counterpartyLabel(draft: TypedEntryDraft): String? =
        when (draft) {
            is LendDraft -> lendingOptions.counterparties.firstOrNull { it.counterpartyId == draft.counterpartyId }?.name
            is CollectDraft -> lendingOptions.counterparties.firstOrNull { it.counterpartyId == draft.counterpartyId }?.name
            // P8-03 i2b (D-312): a refund owns no counterparty row.
            is RefundReceiptDraft -> null
            else -> null
        }

    // ---------------------------------------------------------------- P7-05 correction/void/recycle-bin host surface
    // Slice 1b Piece 4 (D-156; spec sections 3.5/4.3/4.4): the host call sites that make the P7-05
    // surfaces reachable. Every commit runs OFF the UI thread (Dispatchers.Default) and dispatches
    // its result back ON the composition's main dispatcher (the P704C-SPEC-01/QUAL-02 hop — every
    // async dispatch stays serial with user events). A determinate success fires the authoritative
    // refresh + post-landing monthly re-request through the shared P7-05 trigger
    // (coordinator.onP705EffectiveSurfaceChanged via the pure `refreshAfterP705Commit` seam); a
    // rejection/stale/conflict refreshes nothing. The void/restore reason and note are only ever
    // carried into the domain type and never logged (V-21).
    //
    // V-19 (D-173): a lost P7-05 commit whose snapshot-aware resolution is Absent/Unavailable has no
    // result to dispatch, so the surface keeps `submitting = true` with NO automatic retry and NO
    // requestId swap. The P7-05 surfaces DO now offer an in-session MANUAL re-check
    // (recheckCorrectionCommitStatus / recheckVoidCommitStatus / recheckRestoreCommitStatus), which
    // mirrors the P7-02 UnknownCommit 「重新核对」 affordance (D-126 R4): it re-invokes the same
    // read-only resolver against the RETAINED snapshot captured at confirm time, so a mutated draft
    // can never produce a false SnapshotConflict. It remains session-scoped (the host slot is
    // `remember`, not `rememberSaveable`): after an app restart the surface and its marker are gone,
    // which is why D-173 keeps V-19 at 已实现待验收 rather than PASS. This is the same
    // no-auto-retry/no-requestId-swap rule the reducer pins (V-19).

    /**
     * P7-05.B (DP-12: 仅详情入口): resolves the old-value snapshot and opens the correction surface.
     * The shape decision and its rationale live in [transactionEditEntrance].
     */
    fun openTransactionEdit(detail: TransactionDetail) {
        if (!ledger.surfaces.correction) return
        val snapshot = cachedCatalogSnapshot ?: return
        // The shape decision is the host's pure seam, so the split is JVM-assertable.
        when (val entrance = transactionEditEntrance(detail, snapshot)) {
            is TransactionEditEntrance.Transfer -> dispatch(P503UiEvent.OpenTransferEdit(entrance.origin))
            is TransactionEditEntrance.Ordinary -> dispatch(P503UiEvent.OpenTransactionEdit(entrance.origin))
            null -> return
        }
    }

    /** P7-05.B: whether the detail page's edit entry can be resolved right now (facade + catalog + payload). */
    fun correctionOriginResolvable(detail: TransactionDetail): Boolean {
        val snapshot = cachedCatalogSnapshot ?: return false
        // The probe IS the open path's decision, so the page never renders an entry whose click
        // would do nothing.
        return ledger.surfaces.correction && transactionEditEntrance(detail, snapshot) != null
    }

    /** P7-05.C (DP-12): opens the void confirmation page from the detail. */
    fun openVoidConfirm(detail: TransactionDetail) {
        if (!ledger.surfaces.voidTransaction) return
        dispatch(P503UiEvent.OpenVoidConfirm(detail.transactionId))
    }

    /**
     * P7-08 08.B-2 (spec section 4.4): opens the annotation-edit surface from the read-only detail.
     * The CAS tokens and the current selection come from the pre-commit read
     * ([P503LedgerFacade.transactionAnnotationSnapshot]) — never from the detail projection, which
     * does not carry the annotation — and the read runs OFF the main thread under a lease (the
     * A-PERF read-governance ruling: no facade catalog/ledger read during recomposition). A null
     * snapshot (unwired read port, or an unresolvable transaction) opens nothing rather than a form
     * with fabricated tokens; the open is a main-thread dispatch after the read lands.
     */
    fun openTransactionAnnotationEdit(detail: TransactionDetail) {
        if (!annotationEditWired) return
        val transactionId = detail.transactionId
        scope.launch(Dispatchers.Default) {
            // P7-08 08.D (spec section 2.2 停用保留): the SAME lease also reads the authority so the
            // retained-but-inactive references carry their display names; an unreadable authority
            // degrades to raw-id labels, never to a fabricated name.
            val outcome =
                ledger.leased { facade, _ ->
                    runCatching {
                        val snapshot = facade.transactionAnnotationSnapshot(transactionId) ?: return@runCatching null
                        val authority = facade.tagMerchantCatalogReader?.invoke()?.load(facade.ledgerId)
                        snapshot to authority
                    }.getOrNull()
                }
            scope.launch {
                val resolved =
                    (outcome as? LeaseOutcome.Completed)
                        ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                        ?.value ?: return@launch
                val (snapshot, authority) = resolved
                val inactiveTags =
                    snapshot.tagIds.mapNotNull { tagId ->
                        authority?.tags?.firstOrNull { it.id == tagId.value }?.takeIf { !it.active || it.tombstoned }
                    }
                val inactiveMerchant =
                    snapshot.merchantId?.let { merchantId ->
                        authority?.merchants?.firstOrNull { it.id == merchantId.value }?.takeIf { !it.active || it.tombstoned }
                    }
                dispatch(
                    P503UiEvent.OpenTransactionAnnotationEdit(
                        TransactionAnnotationEditIntent(
                            transactionId = snapshot.transactionId,
                            expectedAnnotationRevision = snapshot.currentAnnotationRevision,
                            expectedCurrentVersionId = snapshot.currentVersionId,
                            tagIds = snapshot.tagIds.toSet(),
                            merchantId = snapshot.merchantId,
                            retainedTagIds = snapshot.tagIds.toSet(),
                            retainedMerchantId = snapshot.merchantId,
                            inactiveTagLabels = inactiveTags.associate { it.id to it.name },
                            inactiveMerchantLabel = inactiveMerchant?.name,
                        ),
                    ),
                )
            }
        }
    }

    /**
     * P7-08 08.B-2: whether the detail's annotation-edit entry can be offered. Gated on the wired
     * trio only (learned once off-thread); the per-transaction resolvability is settled by the read
     * [openTransactionAnnotationEdit] performs, so a target it cannot read opens nothing rather than
     * a form with fabricated CAS tokens.
     */
    fun annotationEditResolvable(detail: TransactionDetail): Boolean = annotationEditWired

    // ---------------------------------------------------------------- D-372 batch 4 route replacement

    /**
     * D-372 batch 4: reads ONE bounded page of the refundable-original candidates through the
     * existing offset read (page size 50, mixed currency, one-row lookahead) and lands it. The
     * `pageOffset` is the RAW rows consumed: a filtered page may display nothing while still making
     * progress, so "加载更多" keeps its own offset and stays available until `hasMore` is false. A
     * failed/unwired read lands the typed unavailable page, which the screen shows beside the
     * already-loaded rows (never as an empty list).
     */
    fun requestRouteReplacementRefundCandidatesMore() {
        val state = latestState.value as? P503AppState.RouteReplacement ?: return
        if (state.refundCandidates.loading) return
        if (state.refundCandidates.pageOffset > 0 && !state.refundCandidates.hasMore) return
        if (state.preview?.offer !is ImportRouteReplacementPreviewOffer.LinkedRefund) return
        val pageOffset = state.refundCandidates.pageOffset
        val previousHasMore = state.refundCandidates.hasMore
        val transactionId = state.transactionId
        val surfaceToken = state.surfaceToken
        val graphGeneration = state.graphGeneration
        // The read epoch of THIS page request: a page started before a newer refresh is dropped on
        // landing even if it finishes later.
        val readEpoch = routeReplacementReadEpochs.next()
        dispatch(P503UiEvent.RequestRouteReplacementRefundCandidatesMore)
        val requested = latestState.value as? P503AppState.RouteReplacement ?: return
        // The reducer's own gate refused the request (already loading / no more pages): no read.
        if (!requested.refundCandidates.loading) return
        scope.launch(Dispatchers.Default) {
            val outcome =
                routeReplacementReadAttempt {
                    ledger.leasedCurrentGraphRead { facade, generation ->
                        generation to
                            facade.readManualRefundCandidates?.readPage(
                                ledger.ledgerId,
                                ROUTE_REPLACEMENT_CANDIDATE_PAGE_SIZE,
                                pageOffset,
                            )
                    }
                }
            scope.launch {
                // Every non-reading outcome lands the typed UNAVAILABLE page (token/tx-guarded by the
                // reducer): that clears `loading`, keeps the rows/offset/hasMore it already had, and
                // never leaves the footer spinning or silently drops the request.
                val unavailable =
                    P503UiEvent.RouteReplacementRefundCandidatesLanded(
                        transactionId = transactionId,
                        surfaceToken = surfaceToken,
                        rows = emptyList(),
                        hasMore = previousHasMore,
                        unavailable = true,
                        readEpoch = readEpoch,
                        pageOffset = pageOffset,
                    )
                val completed = outcome
                if (completed !is LeaseOutcome.Completed) {
                    dispatch(unavailable)
                    return@launch
                }
                if (!ledger.isCurrentGeneration(completed.generation) ||
                    (graphGeneration != null && completed.generation != graphGeneration)
                ) {
                    dispatch(unavailable)
                    return@launch
                }
                val result = completed.value.second
                val event =
                    when (result) {
                        null,
                        com.unifiedledger.application.ManualRefundCandidatesResult.Unavailable,
                        ->
                            P503UiEvent.RouteReplacementRefundCandidatesLanded(
                                transactionId = transactionId,
                                surfaceToken = surfaceToken,
                                readEpoch = readEpoch,
                                rows = emptyList(),
                                pageOffset = pageOffset,
                                hasMore = previousHasMore,
                                unavailable = true,
                            )
                        is com.unifiedledger.application.ManualRefundCandidatesResult.Loaded ->
                            P503UiEvent.RouteReplacementRefundCandidatesLanded(
                                transactionId = transactionId,
                                surfaceToken = surfaceToken,
                                readEpoch = readEpoch,
                                rows = result.candidates,
                                pageOffset = routeReplacementNextPageOffset(pageOffset),
                                hasMore = result.hasMore,
                            )
                    }
                dispatch(event)
            }
        }
    }

    /**
     * D-372 batch 4: the success re-read — the current detail, annotation history, version history
     * and (HOME-only) preview under ONE new lease on the SAME captured generation. EVERY required
     * read is verified ([routeReplacementReadbackVerified]) before anything lands: any null/error/
     * malformed/unavailable answer, a stale current version, another transaction's payload or a
     * superseded graph keeps the replacement surface with its request + receipt, disables a second
     * commit and shows the read-only check state.
     */
    fun readBackAfterRouteReplacement(
        transactionId: TransactionId,
        surfaceToken: Long,
        expectedGeneration: Generation,
        expectedVersionId: TransactionVersionId,
    ) {
        scope.launch(Dispatchers.Default) {
            // An exception from the lease machinery or from the read itself is a FAILED landing, not
            // a hung surface: the seam answers null and the child job below always dispatches.
            // Cancellation is rethrown by the seam and keeps propagating.
            val read =
                routeReplacementReadAttempt {
                    ledger.leasedCurrentGraphRead { facade, generation ->
                        if (generation != expectedGeneration) {
                            null
                        } else {
                            readTransactionDetail(
                                facade = facade,
                                transactionId = transactionId,
                                includeRouteReplacementPreview = true,
                            )
                        }
                    }
                }
            scope.launch {
                if (read !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(read.generation)) {
                    dispatch(P503UiEvent.RouteReplacementReadbackFailed(transactionId, surfaceToken))
                    return@launch
                }
                val payload = read.value
                if (payload == null ||
                    !routeReplacementReadbackVerified(
                        transactionId = transactionId,
                        expectedVersionId = expectedVersionId,
                        detail = payload.detail,
                        annotationHistory = payload.annotationHistory,
                        versionHistory = payload.versionHistory,
                    )
                ) {
                    dispatch(P503UiEvent.RouteReplacementReadbackFailed(transactionId, surfaceToken))
                    return@launch
                }
                dispatch(
                    P503UiEvent.RouteReplacementReadbackLanded(
                        transactionId = transactionId,
                        surfaceToken = surfaceToken,
                        detail = payload.detail,
                        annotationHistory = payload.annotationHistory,
                        versionHistory = payload.versionHistory,
                        preview = payload.routeReplacementPreview,
                        targetOptions = payload.routeReplacementTargetOptions,
                        // The verified read-back's own generation: a preview it carries stays
                        // confirmable on the graph it was read on (no null-generation entry).
                        graphGeneration = expectedGeneration,
                    ),
                )
            }
        }
    }

    /**
     * D-372 batch 4: the explicit READ-BACK retry after a failed read-back.
     *
     * The commit already landed — the receipt is authoritative — so this re-runs the SAME
     * completeness-verified read on the frozen request's captured generation. It deliberately does
     * NOT offer a commit-status re-check here: the standalone resolver can only answer the receipt it
     * already has (a repeated determinate result is absorbed by the reducer's first-receipt dedupe),
     * so a resolver button would be a control that cannot repair anything. The retry is a read-only,
     * idempotent re-read; duplicate taps are harmless because the landing is token-guarded and a
     * repeat landing on an already-left surface is absorbed.
     */
    fun retryRouteReplacementReadback() {
        val state = latestState.value as? P503AppState.RouteReplacement ?: return
        if (!routeReplacementReadbackRetryAllowed(state)) return
        val receipt = state.receipt ?: return
        // Fail-closed: the retry runs on the SAME retained, same-token frozen request's generation.
        // There is NO active-generation fallback (a retry on another graph would verify nothing).
        val retained = retainedRouteReplacementRequest?.takeIf { it.surfaceToken == state.surfaceToken } ?: return
        readBackAfterRouteReplacement(state.transactionId, state.surfaceToken, retained.expectedGeneration, receipt.versionId)
    }

    /**
     * D-372 batch 4: lands a commit/re-check result and arms the success side effects EXACTLY ONCE.
     * Only the FIRST accepted receipt transition of THIS surface instance (same token, no receipt
     * yet) fires the shared effective refresh and the success re-read; a duplicate or late hit —
     * including a second manual re-check of the same request — is a pure state no-op.
     */
    fun landRouteReplacement(
        transactionId: TransactionId,
        surfaceToken: Long,
        expectedGeneration: Generation,
        result: ImportRouteReplacementResult,
    ) {
        val before = latestState.value as? P503AppState.RouteReplacement
        val firstLanding =
            before != null &&
                before.surfaceToken == surfaceToken &&
                before.submitting &&
                before.receipt == null
        dispatch(P503UiEvent.RouteReplacementResult(transactionId, surfaceToken, result))
        if (!firstLanding) return
        val receipt = importRouteReplacementReceiptOf(result) ?: return
        val landed = latestState.value as? P503AppState.RouteReplacement
        if (landed == null || landed.surfaceToken != surfaceToken || landed.receipt != receipt) return
        coordinator.onP705EffectiveSurfaceChanged()
        readBackAfterRouteReplacement(transactionId, surfaceToken, expectedGeneration, receipt.versionId)
    }

    /**
     * D-372 batch 4: runs the `route_replace` commit off the UI thread under one lease, on the
     * generation captured at the explicit confirmation. A generation mismatch means NOTHING was
     * sent. A lost commit is resolved by the STANDALONE read-only resolver against the SAME frozen
     * request: a matching receipt is the original success, a snapshot conflict is the stable identity
     * conflict, and `Absent`/`Unavailable` stay unknown — the surface keeps its submitting marker, its
     * request and the manual re-check, with no automatic retry, no replay and no request-id swap.
     *
     * CANCELLATION IS NOT A LOST WRITE: a `CancellationException` from the use case is rethrown
     * before the ordinary handler, so it keeps propagating and never becomes an Unknown marker.
     */
    fun commitRouteReplacement(
        request: ImportRouteReplacementRequest,
        transactionId: TransactionId,
        surfaceToken: Long,
        expectedGeneration: Generation,
    ) {
        if (!ledger.surfaces.routeReplacement) return
        scope.launch(Dispatchers.Default) {
            // A throw from the lease machinery (before or outside the use case) leaves the outcome
            // genuinely unproven: it is the UNKNOWN branch, never a silent hang and never an assumed
            // rejection. Cancellation is rethrown by the seam and keeps propagating.
            val outcome =
                routeReplacementReadAttempt {
                    ledger.leasedCurrentGraphRead { facade, generation ->
                        if (generation != expectedGeneration) {
                            RouteReplacementCommitOutcome.GenerationChanged
                        } else {
                            try {
                                val idSource = facade.importRouteReplacementIdSource!!
                                RouteReplacementCommitOutcome.Landed(facade.replaceImportRoute!!.execute(request) { idSource.next() })
                            } catch (failure: kotlinx.coroutines.CancellationException) {
                                // Cancellation is NOT a lost write: it must keep propagating instead of
                                // being handed to the status resolver (which would turn it into an
                                // Unknown marker and swallow the cancellation).
                                throw failure
                            } catch (failure: Exception) {
                                val resolver = facade.resolveRouteReplacementCommitStatus
                                if (resolver == null) {
                                    RouteReplacementCommitOutcome.Unresolved
                                } else {
                                    when (val recovered = routeReplacementResultFromResolution(request, resolver.resolve(request))) {
                                        null -> RouteReplacementCommitOutcome.Unresolved
                                        else -> RouteReplacementCommitOutcome.Landed(recovered)
                                    }
                                }
                            }
                        }
                    }
                }
            scope.launch {
                // The outcome is one of three distinct facts:
                // - null → the attempt THREW before a result: ambiguous, may have run → UNKNOWN.
                // - NotReady → the lease never ran: PROVEN no-write → typed NotSent.
                // - Completed → a determinate result (or a generation-wise stale attempt).
                when (outcome) {
                    null ->
                        dispatch(P503UiEvent.RouteReplacementCommitUnresolved(transactionId, surfaceToken))
                    LeaseOutcome.NotReady ->
                        dispatch(P503UiEvent.RouteReplacementCommitNotSent(transactionId, surfaceToken))
                    is LeaseOutcome.Completed -> {
                        // An old-generation outcome is discarded whole: it must never mutate a newer graph.
                        if (!ledger.isCurrentGeneration(outcome.generation)) return@launch
                        when (val value = outcome.value) {
                            RouteReplacementCommitOutcome.GenerationChanged ->
                                dispatch(P503UiEvent.RouteReplacementLostGeneration(transactionId, surfaceToken))
                            RouteReplacementCommitOutcome.Unresolved ->
                                dispatch(P503UiEvent.RouteReplacementCommitUnresolved(transactionId, surfaceToken))
                            is RouteReplacementCommitOutcome.Landed ->
                                landRouteReplacement(transactionId, surfaceToken, expectedGeneration, value.result)
                        }
                    }
                }
            }
        }
    }

    /**
     * D-372 batch 4 (review): the transfer picker's account projection, read ONLY after the explicit
     * transfer surface open — the HOME detail landing never queries the catalog. It runs on the
     * surface token + the captured generation and lands the TYPED answer (Loaded with a possibly
     * empty list, or Unavailable); every non-reading outcome lands Unavailable, so the picker can
     * never spin forever.
     */
    fun requestRouteReplacementTargetOptions() {
        val state = latestState.value as? P503AppState.RouteReplacement ?: return
        if (state.targetOptions is RouteReplacementTargetOptions.Loaded) return
        if (state.preview?.offer !is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer) return
        val graphGeneration = state.graphGeneration ?: return
        val transactionId = state.transactionId
        val surfaceToken = state.surfaceToken
        // ONE options flight per surface instance: a duplicate request while the first is in flight is
        // dropped. The flight is keyed by (surface, epoch) so a REFRESH can supersede it (it clears
        // the marker and starts a newer read) and a stale flight can never clear the newer marker.
        if (routeReplacementOptionsFlight?.first == surfaceToken) return
        val readEpoch = routeReplacementReadEpochs.next()
        routeReplacementOptionsFlight = surfaceToken to readEpoch
        // ONE main-scope coroutine: the heavy read runs in withContext(Default), the landing runs
        // inline on the same coroutine (no nested launch to lose the token/generation context).
        scope.launch {
            try {
                val outcome =
                    withContext(Dispatchers.Default) {
                        routeReplacementReadAttempt {
                            ledger.leasedCurrentGraphRead { facade, generation ->
                                if (generation != graphGeneration) null else readRouteReplacementTargetOptions(facade)
                            }
                        }
                    }
                val options =
                    if (outcome is LeaseOutcome.Completed && ledger.isCurrentGeneration(outcome.generation)) {
                        outcome.value ?: RouteReplacementTargetOptions.Unavailable
                    } else {
                        RouteReplacementTargetOptions.Unavailable
                    }
                dispatch(P503UiEvent.RouteReplacementTargetOptionsLanded(transactionId, surfaceToken, options, readEpoch))
            } finally {
                if (routeReplacementOptionsFlight == (surfaceToken to readEpoch)) routeReplacementOptionsFlight = null
            }
        }
    }

    /**
     * D-372 batch 4: opens the route-replacement surface from the HOME-entered detail. The guard
     * repeats the render gate, so a stale callback can never open the surface; the first
     * refundable-original page is requested only for the linked-refund shape (the transfer shape
     * reads no candidate page at all).
     */
    fun openRouteReplacement(detail: TransactionDetail) {
        if (!ledger.surfaces.routeReplacement) return
        val current = latestState.value as? P503AppState.TransactionDetail ?: return
        if (current.transactionId != detail.transactionId) return
        // Fail-closed: without the captured preview generation there is no graph to submit on.
        val graphGeneration = current.routeReplacementGraphGeneration ?: return
        if (!routeReplacementEntryVisible(current.returnTo, wired = true, preview = current.routeReplacementPreview, graphGeneration = graphGeneration)) return
        // ONE monotonic token per explicit open: every asynchronous result of this instance carries
        // it, so a late page/refresh/result from a previous replacement can never mutate this one.
        val surfaceToken = routeReplacementSurfaceSequence.next()
        dispatch(P503UiEvent.OpenRouteReplacement(surfaceToken, graphGeneration))
        val opened = latestState.value as? P503AppState.RouteReplacement ?: return
        if (opened.surfaceToken != surfaceToken) return
        when (opened.preview?.offer) {
            is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
                // The transfer picker's catalog projection is read NOW — on this explicit open, on
                // this surface token and this captured generation — never on the detail landing.
                requestRouteReplacementTargetOptions()
            is ImportRouteReplacementPreviewOffer.LinkedRefund -> requestRouteReplacementRefundCandidatesMore()
            null -> Unit
        }
    }

    /**
     * D-372 batch 4: the explicit confirmation. The request id is minted ONCE for this intent (a
     * single UUIDv7 string) and the whole request is frozen before the commit: nothing recomputes it
     * afterwards, and a duplicate confirm is absorbed by the reducer's submitting marker. The ledger
     * GENERATION is captured here and rides the submit + the success re-read, so neither can run on a
     * different graph than the one the user confirmed on.
     */
    fun confirmRouteReplacement(current: P503AppState.RouteReplacement) {
        if (!ledger.surfaces.routeReplacement) return
        val preview = current.preview ?: return
        // Fail-closed: the generation the preview was read on IS the expected one; there is no
        // active-generation fallback (a preview without a captured graph is never confirmable).
        val expectedGeneration = current.graphGeneration ?: return
        // The SAME membership authorization the confirm gate uses: the request may only name an
        // account/original from the eligible set the user was actually shown.
        val eligibleTransferAccountIds = routeReplacementEligibleTransferAccountIds(preview, current.targetOptions)
        val eligibleRefundOriginalIds = routeReplacementEligibleOriginalIds(preview, current.refundCandidates.rows)
        var request: ImportRouteReplacementRequest? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                val requestId =
                    ledger.importRouteReplacementRequestId()?.let { raw -> com.unifiedledger.application.ImportRequestId(raw) }
                val built =
                    requestId?.let { id ->
                        importRouteReplacementRequest(
                            ledgerId = ledger.ledgerId,
                            requestId = id,
                            preview = preview,
                            target = current.target,
                            createdAt = ledger.ledgerClock.now().toString(),
                            eligibleTransferAccountIds = eligibleTransferAccountIds,
                            eligibleRefundOriginalIds = eligibleRefundOriginalIds,
                        )
                    }
                if (built == null) {
                    P503UiEvent.RouteReplacementResult(
                        transactionId = current.transactionId,
                        surfaceToken = current.surfaceToken,
                        result = ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(preview.candidateId)),
                    )
                } else {
                    request = built
                    P503UiEvent.ConfirmRouteReplacement(built.identity.requestId)
                }
            },
            ::dispatch,
        ) {
            request?.let { built ->
                // The reducer is the ONE authority on whether this confirm was accepted: if the
                // landed state is not "submitting THIS request id on THIS surface", nothing is
                // committed and nothing is retained.
                val landed = latestState.value as? P503AppState.RouteReplacement
                if (landed == null ||
                    !landed.submitting ||
                    landed.requestId != built.identity.requestId ||
                    landed.surfaceToken != current.surfaceToken
                ) {
                    return@dispatchCurrentP503Action
                }
                // Freeze the whole request for the manual re-check: the surface never re-derives it,
                // and the very same request (id included) is what the resolver compares against.
                retainedRouteReplacementRequest = RouteReplacementFrozenRequest(built, landed.surfaceToken, expectedGeneration)
                commitRouteReplacement(built, landed.transactionId, landed.surfaceToken, expectedGeneration)
            }
        }
    }

    /**
     * D-372 batch 4: the manual lost-commit re-check. It resolves the RETAINED request through the
     * standalone read-only resolver and dispatches this surface's own still-unknown marker; it never
     * calls the commit port, never replays, never mints a new id and never reuses the old one for a
     * new attempt. Its single-flight marker is independent of the P7-05 one (a long correction
     * re-check can never block this surface, and vice versa).
     */
    fun recheckRouteReplacementStatus() {
        val retained = retainedRouteReplacementRequest ?: return
        if (!ledger.surfaces.routeReplacement) return
        // ONE main-scope coroutine owns the whole re-check: the single-flight slot is acquired INSIDE
        // it (so a cancelled launch owns nothing), the read runs in withContext(Default) and the
        // landing runs INLINE on the same coroutine, with ONE `finally` releasing the slot on every
        // exit path — normal completion, throw, and cancellation before/inside the read.
        scope.launch {
            val state = latestState.value as? P503AppState.RouteReplacement ?: return@launch
            // Checkable ONLY while the submit's outcome is UNKNOWN, and only for the instance that
            // confirmed it. A still-pending submit is not checkable (the command may not have finished).
            if (!state.submitUnknown ||
                state.surfaceToken != retained.surfaceToken ||
                retained.request.identity.ledgerId != ledger.ledgerId
            ) {
                return@launch
            }
            if (!routeReplacementRecheckFlight.tryAcquire()) return@launch
            val transactionId = state.transactionId
            val surfaceToken = state.surfaceToken
            val expectedGeneration = retained.expectedGeneration
            try {
                val outcome: LeaseOutcome<P503UiEvent?>? =
                    withContext(Dispatchers.Default) {
                        // A throwing/lost check must NOT be reported as "graph changed" or "not sent":
                        // the prior write may have landed. The seam answers null (ambiguous) and the
                        // landing below keeps the still-UNKNOWN marker; cancellation rethrows and the
                        // finally still releases the slot.
                        routeReplacementReadAttempt {
                            ledger.leasedCurrentGraphRead { facade, generation ->
                                if (generation != expectedGeneration) {
                                    null
                                } else {
                                    facade.resolveRouteReplacementCommitStatus?.let { resolver ->
                                        routeReplacementRecheckEvent(transactionId, surfaceToken, retained.request) { attempted ->
                                            resolver.resolve(attempted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                // A completed read resolves on its own generation; anything else (refused lease, throw,
                // superseded graph, unwired resolver) is the typed UNAVAILABLE marker that PRESERVES
                // the request and the Unknown state — never a "not sent"/lost-graph claim.
                val event: P503UiEvent =
                    if (outcome is LeaseOutcome.Completed && ledger.isCurrentGeneration(outcome.generation)) {
                        outcome.value ?: routeReplacementUncheckableEvent(transactionId, surfaceToken)
                    } else {
                        routeReplacementUncheckableEvent(transactionId, surfaceToken)
                    }
                when (event) {
                    is P503UiEvent.RouteReplacementResult ->
                        landRouteReplacement(transactionId, surfaceToken, expectedGeneration, event.result)
                    else -> dispatch(event)
                }
            } finally {
                routeReplacementRecheckFlight.release()
            }
        }
    }

    /**
     * D-372 batch 4: the explicit preview re-read (the stale exit). ONE main-scope coroutine reads
     * the preview in withContext(Default) on the captured generation and lands it inline; the
     * target options / refund candidates are then fetched on demand for the refreshed shape (the
     * preview read itself never touches the catalog projection). The reducer DISCARDS the old frozen
     * request and target. It never writes.
     */
    fun refreshRouteReplacementPreview(current: P503AppState.RouteReplacement) {
        if (!ledger.surfaces.routeReplacement) return
        if (current.submitting || current.submitUnknown || current.receipt != null) return
        // Fail-closed: a surface without a captured generation can neither refresh nor re-confirm.
        val graphGeneration = current.graphGeneration ?: return
        val transactionId = current.transactionId
        val surfaceToken = current.surfaceToken
        // ONE refresh flight per surface instance: a second explicit re-read is dropped while the
        // first is in flight, and the epoch still orders an older read that lands later.
        if (routeReplacementRefreshReadToken == surfaceToken) return
        routeReplacementRefreshReadToken = surfaceToken
        scope.launch {
            try {
                val outcome =
                    withContext(Dispatchers.Default) {
                        routeReplacementReadAttempt {
                            ledger.leasedCurrentGraphRead { facade, generation ->
                                if (generation != graphGeneration) null else readRouteReplacementPreview(facade, transactionId)
                            }
                        }
                    }
                if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                if (outcome.generation != graphGeneration) return@launch
                val preview = outcome.value
                val open = latestState.value as? P503AppState.RouteReplacement ?: return@launch
                if (open.surfaceToken != surfaceToken || open.transactionId != transactionId) return@launch
                // The BARRIER epoch is minted at LANDING time: every options/candidate read started
                // before this landing gets a smaller epoch and is dropped, while the reads this
                // refresh triggers below get larger ones and apply.
                val barrierEpoch = routeReplacementReadEpochs.next()
                dispatch(
                    P503UiEvent.RouteReplacementPreviewRefreshed(
                        transactionId = transactionId,
                        surfaceToken = surfaceToken,
                        preview = preview,
                        targetOptions =
                            if (preview?.offer is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer) {
                                RouteReplacementTargetOptions.NotLoaded
                            } else {
                                RouteReplacementTargetOptions.Unavailable
                            },
                        readEpoch = barrierEpoch,
                    ),
                )
                val refreshed = latestState.value as? P503AppState.RouteReplacement ?: return@launch
                if (refreshed.surfaceToken != surfaceToken || refreshed.transactionId != transactionId) return@launch
                // The reducer may have ABSORBED the refreshed landing (a commit started or landed
                // while the re-read was in flight). Its barrier was NOT applied, so nothing may be
                // reset or re-read: clearing the options flight here would let a new read start on a
                // submitted surface.
                if (refreshed.acceptedReadEpoch != barrierEpoch) return@launch
                if (refreshed.preview != preview) return@launch
                if (refreshed.submitting || refreshed.submitUnknown || refreshed.receipt != null) return@launch
                // Adoption verified: release any options flight that began BEFORE this refresh (its
                // epoch is older, so its landing is dropped anyway) so the on-demand read below can
                // actually start.
                routeReplacementOptionsFlight = null
                when (refreshed.preview?.offer) {
                    is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> requestRouteReplacementTargetOptions()
                    is ImportRouteReplacementPreviewOffer.LinkedRefund -> requestRouteReplacementRefundCandidatesMore()
                    null -> Unit
                }
            } finally {
                if (routeReplacementRefreshReadToken == surfaceToken) routeReplacementRefreshReadToken = null
            }
        }
    }

    /**
     * P7-05.B: runs the correction commit off the UI thread. A lost commit is resolved
     * snapshot-aware (spec section 4.2): a matching receipt is the original success, a mismatched
     * snapshot is the stable identity conflict, and an absent/unreadable row stays unknown — the
     * surface keeps its submitting marker with no automatic retry and no request-id swap (the
     * `UnknownCommit` discipline; the reducer owns that marker).
     * P7-06 06.1 (D-176; spec 4.3/4.4): the commit (and its lost-commit resolution) runs under one
     * lease; the captured generation gates the landing.
     */
    fun commitTransactionCorrection(request: ExplicitlyConfirmedTransactionCorrection) {
        if (!ledger.surfaces.correction) return
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    try {
                        facade.correctTransactionVersion!!.execute(request)
                    } catch (failure: Exception) {
                        val resolver = facade.resolveCorrectionCommitStatus ?: return@leased null
                        val identity = TransactionCorrectionRequestIdentity(request.ledgerId, request.requestId)
                        val resolution = resolver.resolve(request.ledgerId, request.requestId, request.toRequestSnapshot())
                        correctResultFromResolution(identity, resolution)
                    }
                }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val result = outcome.value ?: return@launch
                dispatch(P503UiEvent.TransactionEditResult(result))
                // P7-08 08.D (A07): the refresh-and-arm landing runs through the JVM-assertable
                // seam (the D-156 precedent) so the trigger matrix stays pinned.
                refreshAndArmAfterP705CommitLanding(result, coordinator)
            }
        }
    }

    /**
     * P7-05.B: the explicit correction confirm. The wiring/field guard runs BEFORE the reducer marks
     * the surface submitting (the P704C-QUAL-04 call-site precedent): an unwired facade or an
     * inadmissible draft never strands the page. The whole decision runs inside
     * [dispatchCurrentP503Action]'s instance guard, so a stale render (the surface already
     * submitting, or already left) can neither mint an intent nor disturb an in-flight commit. The
     * request id is host-minted for this one intent (the reducer is IO-free and randomness-free);
     * the same id feeds the commit and its resolver.
     */
    fun confirmTransactionCorrection(current: P503AppState.TransactionEdit) {
        if (!ledger.surfaces.correction) return
        var request: ExplicitlyConfirmedTransactionCorrection? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                val requestId = ledger.requestIdSource.next()
                val built =
                    transactionCorrectionRequest(
                        ledgerId = ledger.ledgerId,
                        requestId = requestId,
                        origin = current.origin,
                        draft = current.draft,
                        parseAmount = ledger.parseAmount,
                        parseOccurredAt = ledger.parseOccurredAt,
                        ledgerClock = ledger.ledgerClock,
                        fallbackCurrency = ledger.currency,
                    )
                if (built == null) {
                    P503UiEvent.TransactionEditResult(CORRECTION_FIELD_REJECTION)
                } else {
                    request = built
                    P503UiEvent.ConfirmTransactionEdit(requestId)
                }
            },
            ::dispatch,
        ) {
            request?.let { built ->
                // V-19 (D-173): retain the committed snapshot for a later in-session manual
                // re-check (the draft stays editable, so it must never be re-derived).
                retainedP705Request = built.toRetainedRequest()
                commitTransactionCorrection(built)
            }
        }
    }

    /**
     * P7-05 (D-228): the explicit confirm of a transfer correction. The same shape as
     * [confirmTransactionCorrection] - the parse guard runs BEFORE the submitting marker (an
     * unreadable edited statistics time becomes the surface's existing typed field rejection,
     * never a silent revert to the stored instant), the request id is minted for this one intent,
     * and the retained snapshot feeds the in-session manual re-check. The commit itself is the
     * shared correction path: the domain plans the transfer's posting set from the same request.
     */
    fun confirmTransferCorrection(current: P503AppState.TransferEdit) {
        if (!ledger.surfaces.correction) return
        var request: ExplicitlyConfirmedTransactionCorrection? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                val requestId = ledger.requestIdSource.next()
                val statisticsAt =
                    transferCorrectionStatisticsInstant(
                        origin = current.origin,
                        draft = current.draft,
                        parseOccurredAt = ledger.parseOccurredAt,
                        ledgerClock = ledger.ledgerClock,
                    )
                val built =
                    statisticsAt?.let { instant ->
                        transferCorrectionRequest(
                            ledgerId = ledger.ledgerId,
                            requestId = requestId,
                            origin = current.origin,
                            draft = current.draft,
                            statisticsAt = instant,
                        )
                    }
                if (built == null) {
                    P503UiEvent.TransactionEditResult(CORRECTION_FIELD_REJECTION)
                } else {
                    request = built
                    P503UiEvent.ConfirmTransactionEdit(requestId)
                }
            },
            ::dispatch,
        ) {
            request?.let { built ->
                retainedP705Request = built.toRetainedRequest()
                commitTransactionCorrection(built)
            }
        }
    }

    /**
     * P7-08 08.B-2 (spec section 4.4): the explicit confirm of an annotation edit runs off the UI
     * thread through the caller's existing lease (the correction path's discipline). The CAS tokens
     * ride the state's intent — the host captured them from the detail read inside the same lease,
     * so the reducer never re-reads the ledger. The four-state result is mapped onto the surface
     * verbatim; a determinate success also triggers the authoritative refresh so the detail and the
     * month projection re-read the new revision (spec section 3.2/presentation refresh discipline).
     */
    fun confirmTransactionAnnotationEdit(current: P503AppState.TransactionAnnotationEdit) {
        if (!annotationEditWired) return
        dispatch(P503UiEvent.ConfirmTransactionAnnotationEdit)
        scope.launch(Dispatchers.Default) {
            val leased =
                ledger.leased { facade, _ ->
                    val command = facade.updateTransactionAnnotation
                    val requestId = facade.annotationRequestIdSource?.next()
                    if (command == null || requestId == null) {
                        // The command was unwired between the render gate and the confirm: an
                        // honest contract rejection, never a faked success (the enum's real token).
                        TransactionAnnotationEditOutcome.Rejected(
                            com.unifiedledger.application.AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION.code,
                        )
                    } else {
                        try {
                            command
                                .update(
                                    ledgerId = facade.ledgerId,
                                    transactionId = current.intent.transactionId,
                                    tagIds = current.intent.tagIds.toList(),
                                    merchantId = current.intent.merchantId,
                                    expectedAnnotationRevision = current.intent.expectedAnnotationRevision,
                                    expectedCurrentVersionId = current.intent.expectedCurrentVersionId,
                                    // P7-08 08.D (spec section 2.2 停用保留): the association captured at
                                    // open — an inactive reference the user kept stays allowed, while any
                                    // newly introduced inactive one is still the typed rejection.
                                    retainedTagIds = current.intent.retainedTagIds,
                                    retainedMerchantId = current.intent.retainedMerchantId,
                                ).toEditOutcome()
                        } catch (failure: kotlinx.coroutines.CancellationException) {
                            // A cancelled lease block is NOT an unknown outcome — rethrow so
                            // structured cancellation keeps its semantics (the budget precedent).
                            throw failure
                        } catch (failure: Exception) {
                            // A failed call is surfaced as a rejection, never swallowed (the P705
                            // resolver discipline); the message is not echoed to avoid leaking detail.
                            TransactionAnnotationEditOutcome.Rejected(
                                com.unifiedledger.application.AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION.code,
                            )
                        }
                    }
                }
            val outcome =
                (leased as? LeaseOutcome.Completed)
                    ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                    ?.value
                    // A non-completed or stale-generation lease has NO result to land; the surface
                    // must not stay 提交中 forever (提交中不得离开 would trap the user), so it lands a
                    // typed rejection that clears the marker — never a silent hang, never a fake success.
                    ?: TransactionAnnotationEditOutcome.Rejected(
                        com.unifiedledger.application.AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION.code,
                    )
            scope.launch {
                dispatch(P503UiEvent.TransactionAnnotationEditResult(outcome))
                // Determinate success: the detail and the month projection re-read the new revision
                // through the same effective-surface refresh the P7-05 commits use (spec section
                // 3.2; a rejection/stale/conflict refreshes nothing — the annotation is unchanged).
                // P7-08 08.D (A07): the refresh-and-arm landing runs through the JVM-assertable seam.
                // P8-06 batch b (N-2): it runs on THIS main hop, right after the result dispatch — the
                // report invalidation/arm must never race the landing from a Default thread (the
                // clear/record pair has to be ordered behind the dispatch it belongs to).
                refreshAndArmAfterAnnotationEdit(outcome, coordinator)
            }
        }
    }

    /**
     * T5 (spec section 5.5 row 1): a catalog command changed the tag/merchant surface with ZERO
     * transaction effect — the authoritative session refresh (options/reads follow one catalog
     * version), the tag/merchant authority reload and the editor's option cache all follow. The
     * loaded-filter re-request was retired with the analysis entry in i2a.
     */
    fun refreshTagMerchantSurfacesAfterCommand() {
        refreshCatalogSnapshot()
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ -> runCatching { facade.tagMerchantCatalogReader?.invoke()?.load(facade.ledgerId) }.getOrNull() }
            // The editor's selectable projection is its own cache (`cachedTagMerchantSelection`),
            // loaded by the catalog-snapshot pass. A catalog command must refresh it in the same
            // post-command pass, otherwise a tag created now stays invisible to the annotation
            // editor until the app restarts (device finding 2026-11-05,
            // OBS-CATALOG-OPTIONS-STALE-01). Same lease + generation guard as the authority.
            val selectionOutcome =
                ledger.leased { facade, _ -> runCatching { facade.tagMerchantSelectionOptions() }.getOrNull() }
            scope.launch {
                (outcome as? LeaseOutcome.Completed)
                    ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                    ?.let { if (it.value != null) cachedTagMerchantAuthority = it.value }
                (selectionOutcome as? LeaseOutcome.Completed)
                    ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                    ?.let { if (it.value != null) cachedTagMerchantSelection = it.value }
            }
        }
    }

    /** The per-item CAS revision for one authority item (create uses the 0 sentinel). */
    fun tagMerchantRevisionOf(
        authority: TagMerchantAuthority,
        kind: CatalogItemKind,
        itemId: String,
    ): Long? =
        (if (kind == CatalogItemKind.TAG) authority.tags else authority.merchants)
            .firstOrNull { it.id == itemId }
            ?.revision

    /** Runs one tag/merchant catalog-item command from a management dialog (off the UI thread). */
    fun runTagMerchantForm(dialog: CatalogDialog) {
        if (!tagMerchantCatalogWired) return
        val authority = cachedTagMerchantAuthority ?: return
        scope.launch {
            val result =
                ledger.probe { facade ->
                    val command = facade.executeTagMerchantCommand ?: return@probe null
                    when (dialog) {
                        is CatalogDialog.CreateTagItem -> command.createItem(ledger.ledgerId, CatalogItemKind.TAG, dialog.nameText, expectedRevision = 0L)
                        is CatalogDialog.RenameTagItem ->
                            tagMerchantRevisionOf(authority, CatalogItemKind.TAG, dialog.itemId)
                                ?.let { revision -> command.renameItem(ledger.ledgerId, CatalogItemKind.TAG, dialog.itemId, dialog.nameText, revision) }
                        is CatalogDialog.ConfirmTagItemDelete ->
                            tagMerchantRevisionOf(authority, CatalogItemKind.TAG, dialog.itemId)
                                ?.let { revision -> command.deleteItem(ledger.ledgerId, CatalogItemKind.TAG, dialog.itemId, revision) }
                        is CatalogDialog.CreateMerchantItem -> command.createItem(ledger.ledgerId, CatalogItemKind.MERCHANT, dialog.nameText, expectedRevision = 0L)
                        is CatalogDialog.RenameMerchantItem ->
                            tagMerchantRevisionOf(authority, CatalogItemKind.MERCHANT, dialog.itemId)
                                ?.let { revision -> command.renameItem(ledger.ledgerId, CatalogItemKind.MERCHANT, dialog.itemId, dialog.nameText, revision) }
                        is CatalogDialog.ConfirmMerchantItemDelete ->
                            tagMerchantRevisionOf(authority, CatalogItemKind.MERCHANT, dialog.itemId)
                                ?.let { revision -> command.deleteItem(ledger.ledgerId, CatalogItemKind.MERCHANT, dialog.itemId, revision) }
                        else -> null
                    }
                } ?: return@launch
            dispatch(P503UiEvent.TagMerchantCommandLanded(result))
            if (result is TagMerchantCommandResult.Accepted ||
                result is TagMerchantCommandResult.NoChange
            ) {
                refreshTagMerchantSurfacesAfterCommand()
            }
        }
    }

    /** Runs one enable/disable toggle (the ManageAccountActive host-handled precedent). */
    fun runTagMerchantToggle(
        kind: CatalogItemKind,
        itemId: String,
        active: Boolean,
    ) {
        if (!tagMerchantCatalogWired) return
        val authority = cachedTagMerchantAuthority ?: return
        val revision = tagMerchantRevisionOf(authority, kind, itemId) ?: return
        scope.launch {
            val result =
                ledger.probe { facade -> facade.executeTagMerchantCommand?.setItemActive(ledger.ledgerId, kind, itemId, active, revision) }
                    ?: return@launch
            dispatch(P503UiEvent.TagMerchantCommandLanded(result))
            if (result is TagMerchantCommandResult.Accepted ||
                result is TagMerchantCommandResult.NoChange
            ) {
                refreshTagMerchantSurfacesAfterCommand()
            }
        }
    }

    /** P7-05.C: runs the void commit off the UI thread (the correction path's resolver discipline). */
    fun commitTransactionVoid(request: VoidTransactionRequest) {
        if (!ledger.surfaces.voidTransaction) return
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    try {
                        facade.voidTransaction!!.execute(request)
                    } catch (failure: Exception) {
                        val resolver = facade.resolveVoidCommitStatus ?: return@leased null
                        val snapshot = request.toRequestSnapshot(TransactionVoidFactKind.VOID) ?: return@leased null
                        val identity = TransactionVoidRequestIdentity(request.ledgerId, request.requestId)
                        voidResultFromResolution(identity, resolver.resolve(request.ledgerId, request.requestId, snapshot))
                    }
                }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val result = outcome.value ?: return@launch
                dispatch(P503UiEvent.TransactionVoidResult(result))
                // P7-08 08.D (A07): the refresh-and-arm landing runs through the JVM-assertable seam.
                refreshAndArmAfterVoidRestoreCommit(result, coordinator)
            }
        }
    }

    /**
     * P7-05.C: the explicit void confirm; the mandatory reason is re-checked against the domain rule
     * before submitting. The whole decision runs inside [dispatchCurrentP503Action]'s instance
     * guard, so a stale render can neither mint an intent nor disturb an in-flight commit.
     */
    fun confirmVoid(current: P503AppState.VoidConfirm) {
        if (!ledger.surfaces.voidTransaction) return
        var request: VoidTransactionRequest? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                val rejection = voidReasonDraftRejection(current.reason)
                val reason = voidReasonFromDraft(current.reason)
                if (rejection != null || reason == null) {
                    // The mandatory-reason rejection is the domain's own code (never restated here).
                    P503UiEvent.TransactionVoidResult(
                        VoidTransactionResult.Rejected(rejection ?: P705FailureCode.P705_VOID_REASON_REQUIRED),
                    )
                } else {
                    val requestId = ledger.requestIdSource.next()
                    request = VoidTransactionRequest(ledger.ledgerId, requestId, current.transactionId, reason, ExplicitManualSave)
                    P503UiEvent.ConfirmVoid(requestId)
                }
            },
            ::dispatch,
        ) {
            request?.let { built ->
                // V-19 (D-173): retain the committed void snapshot (factKind = VOID) for re-check.
                retainedP705Request = built.toRetainedRequest(TransactionVoidFactKind.VOID)
                commitTransactionVoid(built)
            }
        }
    }

    /** P7-05.C: runs the restore commit off the UI thread (the void path's resolver discipline, `factKind = restore`). */
    fun commitRestore(request: VoidTransactionRequest) {
        if (!ledger.surfaces.restore) return
        scope.launch(Dispatchers.Default) {
            val outcome =
                ledger.leased { facade, _ ->
                    try {
                        facade.restoreTransaction!!.execute(request)
                    } catch (failure: Exception) {
                        val resolver = facade.resolveVoidCommitStatus ?: return@leased null
                        val snapshot = request.toRequestSnapshot(TransactionVoidFactKind.RESTORE) ?: return@leased null
                        val identity = TransactionVoidRequestIdentity(request.ledgerId, request.requestId)
                        voidResultFromResolution(identity, resolver.resolve(request.ledgerId, request.requestId, snapshot))
                    }
                }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val result = outcome.value ?: return@launch
                dispatch(P503UiEvent.TransactionRestoreResult(result))
                // P7-08 08.D (A07): the refresh-and-arm landing runs through the JVM-assertable seam.
                refreshAndArmAfterVoidRestoreCommit(result, coordinator)
            }
        }
    }

    /**
     * P7-05.C: the explicit restore confirm from the nested bin sub-state (the reason is mandatory
     * for a restore too). The whole decision runs inside [dispatchCurrentP503Action]'s instance
     * guard, so a stale render can neither mint an intent nor disturb an in-flight commit.
     */
    fun confirmRestore(current: P503AppState.RecycleBin) {
        val restore = current.restore ?: return
        if (!ledger.surfaces.restore) return
        var request: VoidTransactionRequest? = null
        dispatchCurrentP503Action(
            current,
            latestState.value,
            {
                val rejection = voidReasonDraftRejection(restore.reason)
                val reason = voidReasonFromDraft(restore.reason)
                if (rejection != null || reason == null) {
                    P503UiEvent.TransactionRestoreResult(
                        VoidTransactionResult.Rejected(rejection ?: P705FailureCode.P705_VOID_REASON_REQUIRED),
                    )
                } else {
                    val requestId = ledger.requestIdSource.next()
                    request = VoidTransactionRequest(ledger.ledgerId, requestId, restore.transactionId, reason, ExplicitManualSave)
                    P503UiEvent.ConfirmRestore(requestId)
                }
            },
            ::dispatch,
        ) {
            request?.let { built ->
                // V-19 (D-173): retain the committed restore snapshot (factKind = RESTORE).
                retainedP705Request = built.toRetainedRequest(TransactionVoidFactKind.RESTORE)
                commitRestore(built)
            }
        }
    }

    /**
     * P7-05.C: reads the recycle bin off the UI thread and dispatches the fresh projection. The bin
     * is always read fresh on open (and re-read in place when it is already the open surface), so a
     * restore's effect is visible on the next open without any cached second source of truth.
     */
    fun requestRecycleBin() {
        if (!ledger.surfaces.recycleBin) return
        val alreadyOpen = latestState.value is P503AppState.RecycleBin
        scope.launch(Dispatchers.Default) {
            // P7-06 06.1 (D-176; spec 4.3/4.4): read under a lease; the landing hop discards a
            // result captured under a superseded generation.
            val outcome = ledger.leased { facade, _ -> facade.queryRecycleBin?.query() }
            scope.launch {
                if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                val result = outcome.value ?: return@launch
                dispatch(recycleBinReadEvent(alreadyOpen, result))
            }
        }
    }

    // ---------------------------------------------------------------- P7-06 06.B backup export host surface
    // P7-06 06.B (D-177; spec sections 3/5): the host export call site. The export runs OFF the UI
    // thread (Dispatchers.Default — spec section 5 forbids the UI thread for the snapshot, KDF,
    // streaming crypto and delivery) and its typed result hops back ON the composition's main
    // dispatcher (the P704C-SPEC-01/QUAL-02 hop, so every async dispatch stays serial with user
    // events). The use case acquires and releases its OWN operation lease internally, so this call
    // is deliberately NOT wrapped in `ledger.leased` — a second lease would be redundant and the
    // 06.1 scope exposes the use case lease-free for exactly this reason.
    //
    // Generation guard (spec section 1.1): [BackupExportResult] carries no generation, so the host
    // captures the active generation at launch through [LedgerLeaseScope.backupExportLaunch] and
    // discards a result that lands after the graph was replaced (a reopen increments the
    // generation). The captured value is compared with the SAME [LedgerLeaseScope.isCurrentGeneration]
    // every other generation-bound landing uses.
    //
    // Secret discipline (spec section 3.5): the password lives only in the reducer's in-memory
    // draft and the request; it is never logged and never placed in a UI text.

    /**
     * P7-06 06.B (D-177): runs the export off the UI thread. The wiring/field guard runs BEFORE the
     * reducer marks the surface running (the P704C-QUAL-04 precedent): an unwired use case, a
     * missing active generation or a too-short password never strands the surface. The request is
     * resolved for the CURRENT active generation and its generation captured for the landing
     * discard.
     *
     * CANCEL SCOPE (P1-C, 06.B review; ruled by the main agent): the 06.B cancel deliverable is
     * satisfied at the USE-CASE level. [BackupExportUseCase.export] accepts a
     * `BackupCancellationSignal` and checks it per 64 KiB chunk (spec section 5), and its bounded
     * cancel behavior is tested; that is the spec's cancel requirement. A USER-FACING cancel control
     * is NOT a 06.B deliverable and is DEFERRED: the only product call site passes no signal (the
     * default `{ false }` applies), and wiring a cancel affordance that is legal while running would
     * interact with this surface's frozen "提交中不得离开" discipline and the SAF latch, so it needs
     * product authority. Consequence of the deferral, registered here: the surface absorbs Close/Back
     * while running, and the Android SAF port blocks the export thread on a latch of up to 10 minutes
     * (AndroidBackupTargetPort.ANDROID_BACKUP_TARGET_WAIT_MILLIS) if the user never answers the
     * picker, so an unanswered picker holds the operation lease and leaves the surface `running` with
     * no user cancel and no exit for up to that long; the export does complete when the picker is
     * answered or the latch times out (a timeout is a cancelled choice, not a crash). This is a
     * deferred UI affordance, not a missing spec obligation.
     */
    fun confirmBackupExport(current: P503AppState.BackupExport) {
        if (!ledger.surfaces.backupExport) return
        if (!backupExportConfirmEnabled(current.password, current.running)) return
        val launch = ledger.backupExportLaunch(current.password) ?: return
        val useCase = ledger.backupExport ?: return
        // Mark the surface running through the reducer (the single-flight marker) before the work
        // starts, so a second confirm is absorbed by the reducer even before the coroutine lands.
        if (latestState.value !== current) return
        dispatch(P503UiEvent.ConfirmBackupExport)
        // P2-E/P2-G fix (06.B review): the whole run/land pipeline is the testable
        // [runBackupExport] (off-thread export, main-thread landing hop, generation discard and the
        // throw -> typed-Failed mapping). This call site only supplies the production collaborators.
        runBackupExport(
            scope = scope,
            generation = launch.generation,
            request = launch.request,
            export = useCase::export,
            isCurrentGeneration = ledger::isCurrentGeneration,
            land = { result -> dispatch(P503UiEvent.BackupExportResultLanded(result)) },
        )
    }

    /**
     * P8-05 批 b (D-331 spec sections 4 批 b / D-E9-D-E11): runs the readable export off the UI
     * thread, mirroring the backup export host surface's four decisions (the [runReadableExport]
     * extraction makes them JVM-assertable): the wiring/field guard runs BEFORE the reducer marks
     * the surface running (the P704C-QUAL-04 precedent); the use case is built ONCE per run over
     * the live graph (page source, catalog and sink bridge resolved at launch); the cooperative
     * cancel signal and the D-E9 progress listener are wired through the run pipeline; and a
     * result that lands after a reopen is discarded (the captured generation). The use case
     * acquires and releases its OWN operation lease internally (D-E11), so this call is
     * deliberately NOT wrapped in `ledger.leased`.
     */
    fun confirmReadableExport(current: P503AppState.ReadableExport) {
        if (!ledger.surfaces.readableExport) return
        if (!readableExportStartEnabled(current.running)) return
        val launch = ledger.readableExportLaunch() ?: return
        if (latestState.value !== current) return
        dispatch(P503UiEvent.ConfirmReadableExport)
        runReadableExport(
            scope = scope,
            generation = launch.generation,
            request = launch.requestFor(ledger.ledgerId),
            newExport = launch.newExport,
            cancelRequested = { latestState.value.let { it as? P503AppState.ReadableExport }?.cancelRequested ?: false },
            isCurrentGeneration = ledger::isCurrentGeneration,
            onProgress = { exportedRows, totalRows ->
                dispatch(P503UiEvent.ReadableExportProgressLanded(exportedRows, totalRows))
            },
            land = { result -> dispatch(P503UiEvent.ReadableExportResultLanded(result)) },
        )
    }

    /** The user's cooperative cancel request on a running export (D-E10 signal-triggered Cancelled). */
    fun requestReadableExportCancel() {
        if (!ledger.surfaces.readableExport) return
        dispatch(P503UiEvent.RequestReadableExportCancel)
    }

    // ---------------------------------------------------------------- P7-06 06.D restore confirm & switch host surface
    // P7-06 06.D (D-182; spec sections 3/5.5/6): the host call sites of the restore flow, mirroring
    // the export surface's decisions: the work runs OFF the UI thread (container-format spec
    // section 4.8 — the preflight's KDF/streaming crypto and the confirm's quiesce/staging must
    // never touch the UI thread), the typed result hops back ON the composition's main dispatcher
    // (the P704C-SPEC-01/QUAL-02 serial-write rule), and a result that lands after the graph was
    // replaced is DISCARDED. The use cases acquire/release their own leases (the confirm holds
    // none by design), so neither call is wrapped in `ledger.leased`.
    //
    // Secret discipline: the password lives only in the reducer's in-memory draft and the request;
    // it is never logged and never placed in a UI text. The token is opaque; the host never opens
    // it (its internals are module-internal).

    /**
     * P7-06 06.D (spec section 3.1/3.2): runs the preflight for the typed request resolved for the
     * CURRENT active generation. The wiring/field guard runs BEFORE the reducer marks the surface
     * running (the export precedent): an unwired use case, a missing active generation or a
     * too-short password never strands the surface.
     */
    fun confirmRestorePreflight(current: P503AppState.BackupRestore) {
        if (!ledger.surfaces.backupRestore) return
        if (!restorePreflightConfirmEnabled(current.password, current.runningPreflight, current.runningConfirm)) return
        val launch = ledger.restorePreflightLaunch(current.password) ?: return
        val useCase = ledger.restoreWiring?.preflight ?: return
        if (latestState.value !== current) return
        dispatch(P503UiEvent.ConfirmRestorePreflight)
        runRestorePreflight(
            scope = scope,
            generation = launch.generation,
            request = launch.request,
            preflight = useCase::preflight,
            isCurrentGeneration = ledger::isCurrentGeneration,
            land = { result -> dispatch(P503UiEvent.RestorePreflightLanded(result)) },
        )
    }

    /**
     * P7-06 06.D (spec section 3): THE explicit replace confirmation — calling [confirm] IS the
     * user's decision, so this gate requires the bound preview (the 7-field checkable summary) and
     * the opaque token from a landed [RestorePreflightResult.PreviewReady]. Nothing runs without it.
     */
    fun confirmRestoreSwitch(current: P503AppState.BackupRestore) {
        if (!ledger.surfaces.backupRestore) return
        if (!restoreSwitchConfirmEnabled(current)) return
        val confirm = ledger.restoreWiring?.confirm ?: return
        val token = current.token ?: return
        // Readiness precondition only: the switch needs a Ready owner (no active generation means
        // there is nothing to switch from). The landing guard no longer uses this capture — every
        // result now carries its own post-operation generation (F-1).
        val preSwitchGeneration = ledger.activeGenerationForLanding() ?: return
        if (latestState.value !== current) return
        dispatch(P503UiEvent.ConfirmBackupRestoreSwitch)
        runRestoreConfirm(
            scope = scope,
            token = token,
            confirm = confirm::confirm,
            isCurrentGeneration = ledger::isCurrentGeneration,
            land = { result ->
                // P8-06 batch b (D-343 section 3.7): THE landing order — the result's own transition,
                // then (ONLY when the pure [restoreSwitchChangedGraph] predicate says the graph really
                // changed) the report lifecycle retirement on the SAME main hop and before the
                // preserved/returned overview can become visible. A rejection that never advanced the
                // graph keeps the region, its history and its owed read.
                landRestoreSwitchResult(
                    result = result,
                    preSwitchGeneration = preSwitchGeneration,
                    dispatch = { event ->
                        dispatch(event)
                        latestState.value
                    },
                    retireHostReportLifecycle = {
                        reportSlotMemory.clear()
                        reportCoordinator?.dropReportLifecycleForGraphSwitch()
                    },
                )
                // Committed closeout (spec section 3.9): the switch is durable and the new graph is
                // open and read back. The reducer already closed the surface to the preserved
                // overview; this triggers the authoritative refresh chain so the overview reloads
                // from the NEW generation (the old cached read models are gone with the old graph).
                if (result is BackupRestoreSwitchResult.Committed) {
                    refresh()
                    // P7-09 09.C (spec section 6.4; D-225 Q20): 换库 (the backup-restore switch) is
                    // one of the frozen merge-invalidation causes, so every widget is invalidated
                    // here too — the widget would otherwise keep the OLD ledger's amount until the
                    // next platform period or a manual refresh. Best-effort (the fan-out is
                    // non-authoritative; the generation guard already prevents a stale read from
                    // landing), and it never blocks the refresh above (QUAL-001).
                    invalidateWidgetsBestEffort(currentWidgetInvalidation)
                }
            },
        )
    }

    // ---------------------------------------------------------------- P7-05 lost-commit manual re-check
    // V-19 (D-173; the P7-02 D-126 R4 precedent): the in-session manual re-check of a lost
    // correction/void/restore commit. Each entry re-invokes the SAME snapshot-aware resolver the
    // lost commit used, but against the RETAINED snapshot captured at confirm time — the surfaces
    // keep their fields editable while submitting, so re-deriving from the live draft could produce
    // a different snapshot and a FALSE SnapshotConflict. The resolve runs OFF the UI thread, hops
    // back ON the main dispatcher and dispatches the existing result event on a determinate hit
    // (then the shared refresh chain) or the still-unknown marker event otherwise. It never
    // auto-retries and never mints a new requestId; the coordinator's single-flight guard drops a
    // concurrent double-fire.

    // Each of the three re-checks below releases the coordinator's single-flight marker on EVERY
    // path, exactly once: the marker is cleared in the LANDING hop's `finally` (after the landing
    // event is dispatched, so a rapid second tap cannot overlap two read-only resolves of the same
    // surface), and in the outer coroutine's `catch` when the resolve itself throws or the hop is
    // cancelled before the landing hop could start. Clearing in the outer `finally` alone would be
    // WRONG: the landing `scope.launch` is a fire-and-forget child of the composition scope, so the
    // outer body completes (and its `finally` would run) before the landing hop dispatches. Without
    // the outer `catch`, a throwing/cancelled resolve would leave `p705RecheckInFlight` stuck `true`
    // for the rest of the session, silently dropping every later 重新核对 on all three surfaces.

    /** V-19 (D-173): the manual re-check of a lost correction commit (the retained snapshot). */
    fun recheckCorrectionCommitStatus() {
        val retained = retainedP705Request as? RetainedP705Request.Correction ?: return
        if (!ledger.surfaces.correction) return
        coordinator.recheckP705CommitOnce {
            scope.launch(Dispatchers.Default) {
                // P7-06 06.1 (D-176; spec 4.3/4.4): the read-only resolve runs under a lease; the
                // captured generation gates the landing. The outer catch keeps the V-19
                // single-flight marker releasable if the resolve itself throws.
                val outcome =
                    try {
                        ledger.leased { facade, _ ->
                            val resolver = facade.resolveCorrectionCommitStatus ?: return@leased null
                            correctionRecheckEvent(retained) { ledgerId, requestId, snapshot ->
                                resolver.resolve(ledgerId, requestId, snapshot)
                            }
                        }
                    } catch (failure: Exception) {
                        coordinator.p705RecheckCompleted()
                        throw failure
                    }
                scope.launch {
                    try {
                        if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                        val event = outcome.value ?: return@launch
                        dispatch(event)
                        refreshAfterP705Recheck(event, coordinator)
                    } finally {
                        coordinator.p705RecheckCompleted()
                    }
                }
            }
        }
    }

    /** V-19 (D-173): the manual re-check of a lost void commit (the retained snapshot). */
    fun recheckVoidCommitStatus() {
        val retained = retainedP705Request as? RetainedP705Request.VoidOrRestore ?: return
        // V-19 (D-173): the symmetric twin of recheckRestoreCommitStatus's guard — this entry is the
        // VOID one, so it is safe independent of its call site (which already checks the factKind).
        if (retained.snapshot.factKind != TransactionVoidFactKind.VOID) return
        if (!ledger.surfaces.voidTransaction) return
        coordinator.recheckP705CommitOnce {
            scope.launch(Dispatchers.Default) {
                val outcome =
                    try {
                        ledger.leased { facade, _ ->
                            val resolver = facade.resolveVoidCommitStatus ?: return@leased null
                            voidRestoreRecheckEvent(retained) { ledgerId, requestId, snapshot ->
                                resolver.resolve(ledgerId, requestId, snapshot)
                            }
                        }
                    } catch (failure: Exception) {
                        coordinator.p705RecheckCompleted()
                        throw failure
                    }
                scope.launch {
                    try {
                        if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                        val event = outcome.value ?: return@launch
                        dispatch(event)
                        refreshAfterP705Recheck(event, coordinator)
                    } finally {
                        coordinator.p705RecheckCompleted()
                    }
                }
            }
        }
    }

    /** V-19 (D-173): the manual re-check of a lost restore commit (the retained snapshot). */
    fun recheckRestoreCommitStatus() {
        val retained = retainedP705Request as? RetainedP705Request.VoidOrRestore ?: return
        if (retained.snapshot.factKind != TransactionVoidFactKind.RESTORE) return
        if (!ledger.surfaces.restore) return
        coordinator.recheckP705CommitOnce {
            scope.launch(Dispatchers.Default) {
                val outcome =
                    try {
                        ledger.leased { facade, _ ->
                            val resolver = facade.resolveVoidCommitStatus ?: return@leased null
                            voidRestoreRecheckEvent(retained) { ledgerId, requestId, snapshot ->
                                resolver.resolve(ledgerId, requestId, snapshot)
                            }
                        }
                    } catch (failure: Exception) {
                        coordinator.p705RecheckCompleted()
                        throw failure
                    }
                scope.launch {
                    try {
                        if (outcome !is LeaseOutcome.Completed || !ledger.isCurrentGeneration(outcome.generation)) return@launch
                        val event = outcome.value ?: return@launch
                        dispatch(event)
                        refreshAfterP705Recheck(event, coordinator)
                    } finally {
                        coordinator.p705RecheckCompleted()
                    }
                }
            }
        }
    }

    // D-374 section 3.2: the inner wrapper follows the design family the composition root selected and
    // the appearance mode the platform root resolved, so a nested `P503Theme` (the platform root
    // already wraps the whole composition) can never reset the family back to P8 or the appearance
    // back to the system default.
    P503Theme(
        designFamily = LocalUiDesignFamily.current,
        appearance = LocalAppearanceMode.current,
    ) {
        // P8-00 shell (D-301; spec section 2.5): the left ☰ drawer over the overview scaffold. The
        // pure presentation state never enters the reducer — the drawer is a navigation affordance
        // only; every row routes through the existing events/callbacks (V-2: 导入账单 opens the
        // state-internal import surface via OpenImportSurface).
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val drawerOpen: () -> Unit = { scope.launch { drawerState.open() } }
        val drawerClose: () -> Unit = { scope.launch { drawerState.close() } }
        // P7-09 09.0 (spec sections 2.2/3; D-225 Q19): the visible Busy/待处理 strip for a held
        // inbound request and for a blocked host operation. It renders ABOVE the whole surface
        // stack (not only the overview), so a request held while the user is Editing / Awaiting
        // confirmation / Submitting / in an import batch stays VISIBLE on that very surface (the
        // frozen 可见 Busy rule). The copy carries no amount, URI or file name, and the strip never
        // blocks the underlying surface (a held request is a routing decision, not a modal).
        Column(Modifier.fillMaxSize()) {
            // P7-09 09.A fix round (B2; spec section 2.2 line 106): render the EFFECTIVE held request
            // — the reducer's slot when the surface carries one, else the host fallback hold for a
            // surface the reducer cannot represent the slot on (a read-only detail, the recycle bin, a
            // restore-confirm quiesce). Either way an arriving request stays VISIBLE, never a silent
            // discard.
            visibleHeldNavigation()?.let { pending ->
                // P7-09 09.A closed loop (spec section 2.3): while the held request is a share
                // awaiting its format, the strip offers the EXISTING capability-matrix formats. The
                // selection runs the closed loop (take the retained stream → the existing pipeline);
                // any other held request renders no format choices.
                val awaitingShare = pending.awaitsShareImportFormat()
                val share = pending.request as? ExternalNavigationRequest.OpenImport
                val sharePlatform = ledger.importPlatformKind
                ExternalNavigationBusyStrip(
                    busy = ExternalNavigationBusy(pending.holdReason),
                    onKeepCurrent = { dispatch(P503UiEvent.ExternalNavigationKeptCurrent) },
                    onRetain = if (pending.awaitingUserDecision) ({ dispatch(P503UiEvent.ExternalNavigationRetained) }) else null,
                    onReplace = if (pending.awaitingUserDecision) ({ dispatch(P503UiEvent.ExternalNavigationReplaced) }) else null,
                    onDiscard = { dispatch(P503UiEvent.ExternalNavigationDiscarded) },
                    formatChoices = if (awaitingShare && sharePlatform != null) importFormatEntries(sharePlatform) else emptyList(),
                    onSelectFormat = if (awaitingShare && share != null) ({ format -> selectShareImportFormat(share, format) }) else null,
                )
            }
            // P2-2 fix: the T4 Busy strip renders on EVERY slot surface (not only the overview), so
            // a refused second pick is visible wherever the user is — including the Ready entry
            // surface, where a cold-start share's Busy must not be silently absorbed.
            state.externalNavigationBusyOrNull()?.let { busy ->
                ExternalNavigationBusyStrip(
                    busy = busy,
                    onKeepCurrent = { dispatch(P503UiEvent.DismissExternalNavigationBusy) },
                    onRetain = null,
                    onReplace = null,
                    onDiscard = null,
                )
            }
            // ACC-D-SHARE-02 (spec section 2.3): the refused-share notice renders as a SIBLING of the
            // surface content, so it is visible on every state — including the ones whose class carries
            // no Busy field. Dismissing it drops the notice; nothing else is touched.
            hostShareRejection?.let { reason ->
                ExternalNavigationBusyStrip(
                    busy = ExternalNavigationBusy(ExternalNavigationHoldReason.IMPORT_REJECTED, reason),
                    onKeepCurrent = { hostShareRejection = null },
                    onRetain = null,
                    onReplace = null,
                    onDiscard = null,
                    dismissLabel = "知道了",
                )
            }
            Box(Modifier.weight(1f).then(miuixPushModifier(miuixIsPushedSurface(state)))) {
                when (val current = state) {
                    is P503AppState.Ready -> P503SurfaceSlot { P503StartupScreen(P503StartupState.Starting, onRetry = {}, onExit = onExit) }
                    is P503AppState.OverviewEmpty ->
                        P503SurfaceSlot {
                            // D-S3-3-1 + P1-5: the ACCOUNTS management route is a full-screen pushed page
                            // on the HIG family. It renders directly (outside the tab shell) so the global
                            // hamburger, accounts 「＋」 and dock are all hidden, leaving only the page's
                            // own top bar (返回 + 标题 + 刷新). The origin selectedTab is never changed:
                            // closing the route returns to whichever tab opened it.
                            val catalogSurface: @Composable (P503AppState.OverviewEmpty) -> Unit = { overview ->
                                P503CatalogManagementScreen(
                                    state = overview,
                                    // P7-08 08.C: the same cached authority feeds the two new
                                    // sections (null = loading/unwired: honest 载入中 placeholder).
                                    tagMerchantAuthority = cachedTagMerchantAuthority,
                                    // P8-06 batch b (D-343 section 3.2.2): the account-flow entry
                                    // consumes the P806 account-postings read — the capability
                                    // probe gates it, so an unwired graph renders no dead entry.
                                    // The open dispatches, then reads the first page in the
                                    // background; the scroll pair rides the seam (返回保滚动位).
                                    onOpenAccountFlow =
                                        if (ledger.surfaces.p806AccountPostings) {
                                            { accountId -> selectAccountFlow(accountId, accountsScrollSampler()) }
                                        } else {
                                            null
                                        },
                                    registerListScroll = { accountsListState = it },
                                    sampleListScroll = accountsScrollSampler,
                                    // S4-5a (spec §12.2; D-S4-5a-5): the 借贷 group row's entry —
                                    // the HIG accounts page dispatches nothing itself, so the open
                                    // (event + the ONE whole-ledger read) is host-owned here.
                                    onOpenLendingPositions = { openLendingPositions() },
                                    // P8-00 b3 (V-5 返回保滚动位): the restore + one-shot consume.
                                    restoreScrollTo = overview.originListScroll,
                                    onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                                    onEvent = { event ->
                                        when (event) {
                                            is P503UiEvent.ManageAccountActive,
                                            is P503UiEvent.ManageCategoryActive,
                                            is P503UiEvent.EnableCategoryGroup,
                                            -> runCatalogToggle(event)
                                            // P7-08 08.C: the tag/merchant toggles are host-handled
                                            // too (command + authority reload + filter re-request).
                                            is P503UiEvent.ManageTagActive ->
                                                runTagMerchantToggle(com.unifiedledger.domain.CatalogItemKind.TAG, event.itemId, event.active)
                                            is P503UiEvent.ManageMerchantActive ->
                                                runTagMerchantToggle(com.unifiedledger.domain.CatalogItemKind.MERCHANT, event.itemId, event.active)
                                            // P7-02.D E-4: persist the toggle first, then dispatch.
                                            is P503UiEvent.TogglePin -> runPinToggle(event.target)
                                            else -> dispatch(event)
                                        }
                                    },
                                    onSubmit = { dialog ->
                                        when (dialog) {
                                            is CatalogDialog.CreateTagItem,
                                            is CatalogDialog.RenameTagItem,
                                            is CatalogDialog.ConfirmTagItemDelete,
                                            is CatalogDialog.CreateMerchantItem,
                                            is CatalogDialog.RenameMerchantItem,
                                            is CatalogDialog.ConfirmMerchantItemDelete,
                                            -> runTagMerchantForm(dialog)
                                            else -> runCatalogForm(dialog)
                                        }
                                    },
                                    catalogLoadError = catalogLoadFailure,
                                    onRefresh = { retryOrRefreshCatalogSnapshot() },
                                )
                            }
                            if (LocalUiDesignFamily.current == UiDesignFamily.HIG && current.catalogManagementSurface) {
                                catalogSurface(current)
                                return@P503SurfaceSlot
                            }
                            // P8-00 shell (D-301; spec sections 1.3/2.5): the shell wires the drawer and
                            // the HOME header (the ☰ affordance plus the ledger picker title that routes
                            // to the existing ACCOUNTS management surface — the minimal target-page
                            // choice, the standalone picker page belongs to the ledger program batch).
                            val homeTopBar: (@Composable () -> Unit)? =
                                if (current.importSurface) {
                                    null
                                } else {
                                    {
                                        P8HomeTopBar(
                                            ledgerName = ledgerDisplayName(current.state.ledgerId),
                                            onOpenDrawer = drawerOpen,
                                            onOpenLedgerPicker = {
                                                drawerClose()
                                                dispatch(P503UiEvent.SelectTab(P503Tab.ACCOUNTS, pinnedCatalogSnapshot()))
                                            },
                                        )
                                    }
                                }
                            // D-S2-3 (spec §10.7): the two shell-page route intents, closed over the drawer so
                            // the drawer is gone before the page pushes in (the §11.3 consume order: 抽屉 →
                            // 页面). They are the same lambdas the HIG drawer's rows and the shell's argument
                            // list use, so there is one wiring point for each page.
                            val openSettings: () -> Unit = {
                                drawerClose()
                                dispatch(P503UiEvent.OpenShellPage(P503ShellPage.SETTINGS))
                            }
                            val openAbout: () -> Unit = {
                                drawerClose()
                                dispatch(P503UiEvent.OpenShellPage(P503ShellPage.ABOUT))
                            }
                            // D-S2-1/D-S2-3 (spec §10.7): the HIG shell's two push-in pages, built HERE because
                            // the host owns the events. `null` (every P8 composition, which cannot open one)
                            // renders the plain shell, so the P8 branch never sees a page slot. Each page reads
                            // the appearance port itself (D-S2-4) and reports its three intents back as the
                            // settings events, whose truth is that same port.
                            // P2-5 (§9.1): the pushed page's back label is the shell tab it was pushed
                            // from — `‹ 账户` when the accounts tab opened 外观与显示, `‹ 分析` from the
                            // analysis tab — never a hard-coded `首页`. `higShellBackLabel` is the pure
                            // projection of exactly that rule.
                            val shellBackLabel = higShellBackLabel(current.selectedTab)
                            val shellPageSlot: (@Composable () -> Unit)? =
                                when (current.shellPage) {
                                    P503ShellPage.SETTINGS -> {
                                        {
                                            HigSettingsScreen(
                                                onBack = { dispatch(P503UiEvent.CloseShellPage) },
                                                backLabel = shellBackLabel,
                                                onSelectAppearanceMode = { mode -> dispatch(P503UiEvent.SelectAppearanceMode(mode)) },
                                                onToggleAmountMask = { dispatch(P503UiEvent.ToggleAmountMask) },
                                            )
                                        }
                                    }
                                    P503ShellPage.ABOUT -> {
                                        {
                                            HigAboutScreen(
                                                onBack = { dispatch(P503UiEvent.CloseShellPage) },
                                                // D-S5f-1 (spec §10.7): the one version fact the platform root
                                                // publishes; a null (desktop, tests, or a missing package name)
                                                // renders no version section at all, never a placeholder.
                                                versionLabel = higAboutVersionLabel(LocalAppVersion.current),
                                                backLabel = shellBackLabel,
                                            )
                                        }
                                    }
                                    null -> null
                                }
                            P503TabShell(
                                selectedTab = if (current.importSurface) null else current.selectedTab,
                                onSelectTab = { tab ->
                                    if (tab == P503Tab.ACCOUNTS) {
                                        dispatch(P503UiEvent.SelectTab(tab, pinnedCatalogSnapshot()))
                                    } else {
                                        dispatch(P503UiEvent.SelectTab(tab))
                                    }
                                    // F-Q1 fix round: the former first-load block here was dead (never
                                    // fired) and was removed; the first load is driven by the
                                    // import-surface LaunchedEffect above only.
                                },
                                onStartNewExpense = {
                                    dispatch(
                                        P503UiEvent.StartNewExpense(
                                            initialOccurredAt = ledger.ledgerClock.now(),
                                            initialAccountId = options.paymentAccounts.firstOrNull()?.accountId,
                                        ),
                                    )
                                },
                                // P7-02.D E-2: the "record again" affordance is available on the success home
                                // page; the revalidation view is snapshotted from the current authoritative
                                // options at click time.
                                onSaveAndRecordAgain =
                                    if (current.selectedTab == P503Tab.HOME && current.retainedIntent != null && !current.importSurface) {
                                        { dispatch(P503UiEvent.SaveAndRecordAgain(retainedIntentRevalidation())) }
                                    } else {
                                        null
                                    },
                                topBar = homeTopBar,
                                drawerState = drawerState,
                                // D-S2-1/D-S2-3: the two shell-page route intents the HIG drawer's
                                // 设置/关于 rows dispatch. The drawer content below is the host's, so it uses
                                // these same lambdas; the shell keeps them on its signature for the hosts that
                                // build their drawer elsewhere.
                                onOpenSettings = openSettings,
                                onOpenAbout = openAbout,
                                // D-S2-3: the pushed page slot (null on P8, which cannot open one).
                                shellPage = shellPageSlot,
                                // D-S3-3-3: the accounts tab ＋ button. It
                                // dispatches the EXISTING event (the reducer branch 1855 already opens the
                                // create-account dialog with no route precondition and the shared dialog host
                                // is mounted on both design-family branches), so this is one named argument on
                                // one call site — no new event, no reducer branch, and no P8 argument moved.
                                onAddAccount = { dispatch(P503UiEvent.OpenAccountCreateDialog()) },
                                showDrawerButton = !current.importSurface || current.higImportStage == HigImportStage.ENTRY,
                                drawerContent = drawerContent@{
                                    // D-S2-3 (§9.5): the 设置/关于 rows exist only under the HIG family, so the
                                    // HIG drawer is a different composable. The P8 drawer below is untouched
                                    // (its bytes, its rows, its three-state wiring), which is what keeps the
                                    // P8 drawer's render and its 1,652 presentation assertions identical.
                                    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
                                        MiuixDrawer(
                                            ledgerTitle = ledgerDisplayName(current.state.ledgerId),
                                            // D-375 第 9 条：抽屉「账户与分类管理」关抽屉后直接到管理页，不再停在
                                            // 账户列表。两个既有事件按序走：SelectTab 选中账户 Tab 并把管理路由清成
                                            // 关闭态（reducer 的 tab 切换即离开该路由），紧随的 OpenCatalogManagement
                                            // 再把路由置为打开，所以最终落点是管理页本身，而不是列表页再点一次。
                                            onOpenLedgerManagement = {
                                                drawerClose()
                                                // P1-5: 保持原 selectedTab 不变，仅激活管理路由；管理页直接全屏推入。
                                                dispatch(P503UiEvent.OpenCatalogManagement)
                                            },
                                            onOpenBackupRestore = {
                                                drawerClose()
                                                dispatch(P503UiEvent.OpenBackupExport)
                                            },
                                            backupRestoreWired = backupExportEntryVisible(ledger.surfaces.backupExport),
                                            onOpenReadableExport = {
                                                drawerClose()
                                                dispatch(P503UiEvent.OpenReadableExport)
                                            },
                                            readableExportWired = readableExportEntryVisible(ledger.surfaces.readableExport),
                                            onOpenRecycleBin = {
                                                drawerClose()
                                                requestRecycleBin()
                                            },
                                            recycleBinWired = ledger.surfaces.recycleBin,
                                            onOpenImportBills = {
                                                drawerClose()
                                                dispatch(P503UiEvent.OpenImportSurface)
                                            },
                                            onOpenSettings = openSettings,
                                            onOpenAbout = openAbout,
                                            onClose = drawerClose,
                                        )
                                        return@drawerContent
                                    }
                                    P8LedgerDataDrawer(
                                        ledgerTitle = "当前账本 · ${ledgerDisplayName(current.state.ledgerId)}",
                                        onOpenLedgerManagement = {
                                            drawerClose()
                                            dispatch(P503UiEvent.SelectTab(P503Tab.ACCOUNTS, pinnedCatalogSnapshot()))
                                        },
                                        ledgerManagementWired = true,
                                        onOpenNewLedger = null,
                                        onOpenBackupRestore = {
                                            drawerClose()
                                            dispatch(P503UiEvent.OpenBackupExport)
                                        },
                                        backupRestoreWired = backupExportEntryVisible(ledger.surfaces.backupExport),
                                        // P8-00 b2 (2026-11-08 user ruling): the restore entry rides the
                                        // 备份与恢复 carrier row — wired restore renders the 导出 · 恢复备份
                                        // suffix and the carrier face offers the 恢复备份 affordance whose
                                        // OpenBackupRestore route opens the restore surface. An unwired
                                        // restore keeps the row clickable for export only (the suffix
                                        // degrades to 导出) and the carrier face's restore affordance
                                        // renders its disabled 暂未开放 shape; an unwired carrier stays the
                                        // disabled 暂未开放 shape.
                                        restoreWired = backupRestoreEntryVisible(ledger.surfaces.backupRestore),
                                        onOpenRecycleBin = {
                                            drawerClose()
                                            requestRecycleBin()
                                        },
                                        recycleBinWired = ledger.surfaces.recycleBin,
                                        // P8-05 批 b (D-331 spec D-E8; U8): the 导出账目 row sits BETWEEN
                                        // 备份与恢复 and 回收站 (the frozen position). Wired = clickable and
                                        // dispatches OpenReadableExport; unwired = the honest disabled
                                        // 暂未开放 shape (the shell batch's three-state wiring discipline).
                                        onOpenReadableExport = {
                                            drawerClose()
                                            dispatch(P503UiEvent.OpenReadableExport)
                                        },
                                        readableExportWired = readableExportEntryVisible(ledger.surfaces.readableExport),
                                        onOpenImportBills = {
                                            drawerClose()
                                            dispatch(P503UiEvent.OpenImportSurface)
                                        },
                                        onClose = drawerClose,
                                    )
                                },
                            ) {
                                // P8-00 shell (D-301; spec section 1.2): the import surface renders the
                                // existing import projection in place of the tab content; the tab cursor
                                // stays where it was, so a bottom-bar tap returns to it (V-1/V-2).
                                if (current.importSurface) {
                                    P503ImportScreen(
                                        view = current.importReview,
                                        platform = ledger.importPlatformKind,
                                        onRefresh = ::requestImportReview,
                                        // A-PERF (D-293): the next-page read; a no-op once the
                                        // cursor is null (the list is complete).
                                        onLoadMore = ::requestMoreImportReview,
                                        onStartFilePick = { format -> startImportFilePick(format) },
                                        // P8-04 i1 (D-11): the 「获取导入模板」 entry. Wired only when
                                        // the platform save port exists (the no-dead-affordance
                                        // convention); the row's render gate mirrors this probe.
                                        onRequestTemplateDownload =
                                            if (ledger.importTemplateTargetPort != null) {
                                                ({ startImportTemplateDownload() })
                                            } else {
                                                null
                                            },
                                        onSelectCandidate = ::selectImportCandidate,
                                        onToggleSelection = { candidateId -> toggleImportCandidateSelection(candidateId) },
                                        onGroupDisposition = ::startImportDuplicateGroupDisposition,
                                        onGroupConfirm = ::confirmImportDuplicateGroupDisposition,
                                        onGroupClose = { dispatch(P503UiEvent.CloseImportDuplicateGroupDisposition) },
                                        // D-372 batch 5: 整组「仍然导入」 — wired only when the
                                        // duplicate review surface exists, so an unwired composition renders
                                        // no dead action (the null-wire convention).
                                        onGroupKeepImport =
                                            if (ledger.surfaces.importDuplicateReview) {
                                                ::confirmImportGroupKeepImport
                                            } else {
                                                null
                                            },
                                        onRequestBatchConfirm = ::requestImportBatchConfirm,
                                        onCheckUnknownItem = ::checkImportUnknownItem,
                                        // P8-01a i3a (spec sections 2.2 entry B / 2.7): the derived
                                        // 「已用于核对既有分录」 marker and the evidence-focused
                                        // reconciliation entry. The entry needs the WHOLE detail surface
                                        // (proposal, bind and confirm), so it is rendered only when all
                                        // four ports are wired — never as a dead action.
                                        onUseForReconciliation =
                                            if (ledger.surfaces.accountReconciliationDetail) {
                                                { evidenceId -> openReconciliationEvidence(evidenceId) }
                                            } else {
                                                null
                                            },
                                        // D-372 batch 5: the session-management entry that
                                        // Android and desktop share. Null when the composition wired no
                                        // session-management read, so the surface renders neither the
                                        // entry nor a dead button (the no-dead-affordance convention).
                                        sessions =
                                            if (ledger.surfaces.importSessionManagement) {
                                                ImportSessionManagementWiring(
                                                    open = ::openImportSessionManagement,
                                                    close = ::closeImportSessionManagement,
                                                    refresh = ::refreshImportSessions,
                                                    loadMore = ::requestMoreImportSessions,
                                                    openSession = ::openImportSession,
                                                    returnToAll = ::returnToAllImportSessions,
                                                    retryDetail = ::retryImportSessionDetail,
                                                    // D-372 batch 5: the opened session's whole-batch
                                                    // undo. Null unless preview + commit + id mint are
                                                    // all wired, so no dead undo button is rendered.
                                                    undo =
                                                        if (ledger.surfaces.importSessionUndo) {
                                                            ImportSessionUndoWiring(
                                                                begin = ::beginImportSessionUndo,
                                                                confirm = ::confirmImportSessionUndo,
                                                                recheck = ::recheckImportSessionUndo,
                                                            )
                                                        } else {
                                                            null
                                                        },
                                                )
                                            } else {
                                                null
                                            },
                                        // D-376 batch 3B: the HIG three-step shell's state and
                                        // callbacks. The P8 body never reads this argument.
                                        higImportSteps =
                                            HigImportStepsWiring(
                                                stage = current.higImportStage,
                                                importOnlyExpenseAndIncome = current.importOnlyExpenseAndIncome,
                                                accountLinks = current.higAccountLinks,
                                                accountLinkLoading = current.higAccountLinkLoading,
                                                accountLinkLoadFailed = current.higAccountLinkLoadFailed,
                                                completion = current.higImportCompletion,
                                                selectableMonths = current.selectableMonths,
                                                catalogDialog = current.catalogDialog,
                                                catalogNotice = current.catalogNotice,
                                                catalogAccounts = cachedCatalogSnapshot?.manageableAccounts.orEmpty(),
                                                incomeCategories = incomeOptions.incomeCategories,
                                                expenseCategories = options.expenseCategories,
                                                catalogLoading = cachedCatalogSnapshot == null,
                                                onSetOnlyExpenseAndIncome = ::setImportOnlyExpenseAndIncome,
                                                onSetStage = ::setHigImportStage,
                                                onContinueLastImport = ::continueHigImportSession,
                                                onLinkAccountKey = ::linkHigAccountKeyToLocal,
                                                onPrepareAccountCreate = ::prepareHigAccountCreateForLink,
                                                onProceedFromAccountLinks = ::proceedFromHigAccountLinks,
                                                onRetryAccountLinks = {
                                                    val higView =
                                                        (latestState.value as? P503AppState.OverviewEmpty)
                                                            ?.importReview
                                                    val inputRef = higView?.openSessionInputRef ?: higView?.lastIntakeSession?.inputRef
                                                    if (inputRef != null) retryHigAccountLinks(inputRef)
                                                },
                                                onUpdateCategory = ::updateHigImportCategory,
                                                onSelectAll = ::selectAllHigImportCandidates,
                                                onViewImportedMonth = ::viewImportedMonth,
                                                onDismissCompletion = ::dismissHigImportCompletion,
                                                onCatalogEvent = ::dispatch,
                                                onCatalogSubmit = ::runCatalogForm,
                                                catalogLoadError = catalogLoadFailure,
                                                onRetryCatalogLoad = { retryOrRefreshCatalogSnapshot() },
                                                unlinkedRowCount = current.higAccountLinkUnlinkedCount,
                                                onApplyUnlinkedFundingAccount = ::applyHigUnlinkedFundingAccount,
                                                onUpdateFundingAccount = ::updateHigImportFundingAccount,
                                                onAssignFundingAccount = ::assignHigImportFundingAccount,
                                                onUpdateAccount = ::updateHigImportAccount,
                                                onAssignAccount = ::assignHigImportAccount,
                                                onBulkUpdateCategory = ::bulkUpdateHigImportCategory,
                                                onPrepareAccountCreateForImport = ::prepareHigAccountCreateForImport,
                                                onImportAll = ::importAllHigImportCandidates,
                                            ),
                                    )
                                } else {
                                    when (current.selectedTab) {
                                        P503Tab.HOME ->
                                            P503OverviewScreen(
                                                state = current.state,
                                                showMonthlyRegion = ledgerViewWired,
                                                selectedMonth = current.selectedMonth,
                                                resolvedCurrentMonth = resolvedCurrentMonth,
                                                selectableMonths = current.selectableMonths,
                                                monthlyActivity = current.monthlyActivity,
                                                monthlyReloadRequired = current.monthlyReloadRequired,
                                                flowRows = flowRows,
                                                flowLoadFailed = flowFailed,
                                                onRetryMonthlyFlow = ::requestMonthlyPayload,
                                                onLoadMore = ::requestNextFlowPage,
                                                onRetryLoadMore = ::requestNextFlowPage,
                                                // P8-00 b3 (V-5 返回保滚动位): the click samples the live
                                                // position, the open-detail event carries it, and a return
                                                // restores + consumes it (the one-shot consume).
                                                onSelectTransaction = { transactionId ->
                                                    selectTransaction(transactionId, homeFlowScrollSampler())
                                                },
                                                restoreScrollTo = (current as? P503AppState.OverviewEmpty)?.originListScroll,
                                                onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                                                onSampleScroll = homeFlowScrollSampler,
                                                onRegisterListState = { homeFlowListState = it },
                                                // D-369 B: the cached display pair (authoritative
                                                // snapshot + the catalog it was read with). Both are
                                                // cache reads; no facade/database read happens during
                                                // composition, and the LEGACY profile ignores them.
                                                catalogSnapshot = cachedCatalogSnapshot,
                                                ledgerCatalog = cachedAuthoritativeCatalog,
                                                // D-S3-2-9 (§10.1 item 2): the HIG large title's 「账本 · 期间」
                                                // line opens the ledger surface through the SAME lambda the P8
                                                // ledger chip above dispatches (the P8 body never reads it).
                                                onOpenLedgerPicker = {
                                                    drawerClose()
                                                    dispatch(P503UiEvent.SelectTab(P503Tab.ACCOUNTS, pinnedCatalogSnapshot()))
                                                },
                                                // D-S3-2-3 / r1 P2-12: the ledger's configured currency is the
                                                // preferred currency of the HIG day totals (no second read — the
                                                // facade value is already a composition input).
                                                targetCurrency = ledger.currency,
                                                // D-376 batch 3B: the empty-month 「最近导入在 …」 hint.
                                                latestImportMonth = current.latestImportMonth,
                                                onSelectMonth = ::selectMonth,
                                                // P8-06 batch 4 (D-362 1): 收支日历 renders the entry only
                                                // when the graph wires its read AND the initial month
                                                // resolves (the selected month first). The same predicate
                                                // gates `openCalendar`, so no shown entry can be dead.
                                                onOpenCalendar =
                                                    if (p806CalendarEntryAvailable(calendarWired, current.selectedMonth, resolvedCurrentMonth)) {
                                                        { openCalendar() }
                                                    } else {
                                                        null
                                                    },
                                                // P8-02 i2a (D7-4/D7-7; spec section 2.4): the search capsule
                                                // is wired to the independent result surface only when this
                                                // composition bound the search port; `openSearch` samples the list
                                                // position first and dispatches, and the screen's
                                                // `interactionsEnabled` gate keeps the capsule off the retained
                                                // read-failure face (whose caller passes no callback at all).
                                                onOpenSearch = if (ledger.surfaces.search) ({ openSearch() }) else null,
                                                // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-3): the HOME's two small
                                                // gray browse keys under the search field. Each is offered only when the
                                                // graph bound the tag/merchant catalog reader the page reads through AND
                                                // the search surface its rows filter — a page whose every row would be a
                                                // dead tap is never opened. Null = no key (the no-dead-affordance rule).
                                                onOpenTags = if (browseWired && ledger.surfaces.search) ({ openBrowse(com.unifiedledger.domain.CatalogItemKind.TAG) }) else null,
                                                onOpenMerchants = if (browseWired && ledger.surfaces.search) ({ openBrowse(com.unifiedledger.domain.CatalogItemKind.MERCHANT) }) else null,
                                                // P8-00 b4b (2026-11-06 hierarchy ruling): the ledger-wide
                                                // 回收站 and 导出备份 entries LEFT the home body — the side
                                                // drawer's 数据 group carries both (b1/b2), so no affordance
                                                // was removed from the product, only from this surface.
                                                // 收支日历 stays unwired here (P8-06), so the home renders no
                                                // dead calendar entry.
                                                // The per-day totals need a LedgerCatalog on the presentation
                                                // state, which does not exist yet: day headers state the count
                                                // only (registered residual, never an invented sum).
                                            )
                                        P503Tab.ACCOUNTS ->
                                            catalogSurface(current)
                                        P503Tab.ANALYSIS -> {
                                            // P7-07 07.D: the budget region slot — non-null exactly when the
                                            // budget surface is wired (no dead region). It owns its own loading/
                                            // failure copy and its config affordances; the retained read-failure
                                            // render below deliberately passes none (read-only, the F1 rule).
                                            // P8-02 i2a (D7-3; spec section 2.4): the tag/merchant filter entry
                                            // that used to precede this region is RETIRED — its filter semantics
                                            // moved into the search result surface's condition area (V-10), so the
                                            // slot is now the budget region alone.
                                            val budgetRegionSlot: (@Composable () -> Unit)? =
                                                if (budgetWired) {
                                                    {
                                                        P503BudgetRegion(
                                                            view = current.budgetView,
                                                            categoryName = { id -> budgetCategoryNames[id] },
                                                            parentIdOf = { id -> budgetCategoryParents[id] },
                                                            pickerCategories = budgetPickerChoices,
                                                            onOpenBudgetConfig = ::openBudgetConfig,
                                                        )
                                                    }
                                                } else {
                                                    null
                                                }
                                            // P8-06 batch b (D-343 sections 3.1.3/3.7): the INDEPENDENT
                                            // report region slot — non-null exactly when the graph wires
                                            // the report read and this overview carries the slot (no dead
                                            // region, and no region on an unwired graph). It owns its own
                                            // period cursor and payload; nothing comes from the month card.
                                            val reportSlot = current.reportRegion
                                            val reportRegionSlot: (@Composable () -> Unit)? =
                                                if (reportWired && reportSlot != null) {
                                                    {
                                                        P503ReportRegion(
                                                            state = reportSlot,
                                                            onSelectKind = ::selectReportKind,
                                                            onOpenCustomInputs = { dispatch(P503UiEvent.OpenReportCustomInputs) },
                                                            onShiftPeriod = ::shiftReportPeriod,
                                                            onUpdateCustomRange = ::updateReportCustomRange,
                                                            onCommitCustomRange = ::commitReportCustomRange,
                                                            onRetry = ::retryReportPeriod,
                                                            // P8-06 batch 3 (D-362 1): the drilldown entries,
                                                            // rendered only with a wired read AND an eligible slot.
                                                            drilldownWired = drilldownWired,
                                                            onOpenPeriodDrilldown = ::openPeriodReportDrilldown,
                                                            onOpenCategoryDrilldown = ::openCategoryReportDrilldown,
                                                        )
                                                    }
                                                } else {
                                                    null
                                                }
                                            P503AnalysisScreen(
                                                state = current.state,
                                                summarizeActivity = ledger.summarizeActivity,
                                                showMonthlyRegion = ledgerViewWired,
                                                selectedMonth = current.selectedMonth,
                                                resolvedCurrentMonth = resolvedCurrentMonth,
                                                selectableMonths = current.selectableMonths,
                                                monthlyActivity = current.monthlyActivity,
                                                monthlyReloadRequired = current.monthlyReloadRequired,
                                                trend = monthlyTrend,
                                                onSelectMonth = ::selectMonth,
                                                onAnalysisMonthShift = ::analysisMonthShift,
                                                budgetRegion = budgetRegionSlot,
                                                reportRegion = reportRegionSlot,
                                                // P8-06 batch 3: the same hoisted scroll state the retained
                                                // READ-failure page uses; opening/closing the full-screen
                                                // drilldown keeps the analysis position.
                                                scrollState = analysisScrollState,
                                                // D-S3-3-5 (spec §10.5 items 6/7): the two read-only inputs of
                                                // the HIG analysis page's trend bars and budget progress card.
                                                // Additive named arguments: the P8 body never reads them, so no
                                                // P8 argument moved and no P8 output changes.
                                                budgetView = current.budgetView,
                                                targetCurrency = ledger.currency,
                                                // r1 P1-3 (spec §10.5 item 8): the HIG page's 更多分析 rows.
                                                // Each one is the SAME host route the P8 surfaces above open,
                                                // gated by the same capability probes the P8 entries use, so a
                                                // row exists only where its destination does (no dead row).
                                                onOpenReportDrilldown =
                                                    if (drilldownWired && p806DrilldownPeriodTarget(reportSlot) != null) {
                                                        ({ openPeriodReportDrilldown() })
                                                    } else {
                                                        null
                                                    },
                                                onOpenCalendar =
                                                    if (p806CalendarEntryAvailable(calendarWired, current.selectedMonth, resolvedCurrentMonth)) {
                                                        { openCalendar() }
                                                    } else {
                                                        null
                                                    },
                                                onOpenBudgetConfig = if (budgetWired) ({ openBudgetConfig(BudgetScope.Total) }) else null,
                                                // S4-5b (spec §10.5 item 8/§12.3): the 更多分析 「商家」 row. It is
                                                // offered only when the graph bound the accumulation read AND the
                                                // page's initial month resolves (the same gate `openMerchantAccumulation`
                                                // applies), so no row can open a page that cannot read, and no guessed
                                                // month is ever opened.
                                                onOpenMerchantAccumulation =
                                                    if (merchantAccumulationWired && (current.selectedMonth ?: resolvedCurrentMonth) != null) {
                                                        { openMerchantAccumulation() }
                                                    } else {
                                                        null
                                                    },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    is P503AppState.TransactionDetail ->
                        P503SurfaceSlot {
                            val detail = current.detail
                            // P8-06 typed returnTo 批 1 (D-360 Q3/D-361): the three sub-surface entries
                            // exist only on a HOME-entered detail; an account-flow-entered detail is a
                            // strictly read-only detour and passes `null` for all three callbacks (no
                            // dead button, F1). The per-entry capability gates below AND with this
                            // entry-gate — each callback survives only when BOTH halves pass.
                            val subSurfaceEntries = detailSubSurfaceEntriesVisible(current.returnTo)
                            val detailSurface: @Composable () -> Unit = {
                                P503TransactionDetailScreen(
                                    detail = detail,
                                    // Back = CloseTransactionDetail semantics (tab/month preserved, C03).
                                    onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                    // P7-05 (D-156; spec section 3.5): the correction/void entries. The screen's
                                    // affordance gate treats a non-null callback as "the host resolved this entry",
                                    // so the host passes the callback ONLY when it can actually resolve the target
                                    // now — the detail is a Success AND the correction origin resolves against the
                                    // current catalog (an unwired facade, a still-loading catalog or an
                                    // unresolvable amount leg passes `null`, so the page renders no dead button,
                                    // the F1 precedent). The void entry needs only the wired use case.
                                    onEditTransaction =
                                        if (subSurfaceEntries.edit && detail is TransactionDetailResult.Success && correctionOriginResolvable(detail.detail)) {
                                            { target -> openTransactionEdit(target) }
                                        } else {
                                            null
                                        },
                                    onVoidTransaction =
                                        if (subSurfaceEntries.void && ledger.surfaces.voidTransaction) ({ target -> openVoidConfirm(target) }) else null,
                                    // P7-08 08.B-2 (spec section 4.4): the annotation-edit entry, passed only when
                                    // the host can resolve the target's CAS tokens right now (wired command + id
                                    // source + read port AND a readable transaction); otherwise `null` renders no
                                    // button rather than a form with fabricated tokens.
                                    onEditAnnotation =
                                        if (subSurfaceEntries.annotationEdit && detail is TransactionDetailResult.Success && annotationEditResolvable(detail.detail)) {
                                            { target -> openTransactionAnnotationEdit(target) }
                                        } else {
                                            null
                                        },
                                    // P7-08 08.D (spec section 3.5): the read-only annotation history read under the
                                    // same lease as the detail, plus the current-name resolver for the stable tag ids
                                    // (spec section 2.2: rename keeps the id and shows the current name).
                                    annotationHistory = current.annotationHistory,
                                    tagNameOf = { id ->
                                        cachedTagMerchantAuthority?.tags?.firstOrNull { it.id == id }?.name ?: id
                                    },
                                    // P8-00 b3 (V-6): the read-only version history read under the same lease
                                    // (the annotation-history twin); null renders no block.
                                    versionHistory = current.versionHistory,
                                    // D-372 batch 4 (recovery §15): the route-replacement entry. It is
                                    // rendered only when the HOME-only edit gate, the five wiring probes and
                                    // an AVAILABLE preview all pass (the ONE predicate lives in the
                                    // presentation layer), so a secondary read-only detail and an unproven
                                    // preview both render no button; the host repeats the gate on click.
                                    onReplaceRoute =
                                        if (routeReplacementEntryVisible(
                                                returnTo = current.returnTo,
                                                wired = ledger.surfaces.routeReplacement,
                                                preview = current.routeReplacementPreview,
                                                graphGeneration = current.routeReplacementGraphGeneration,
                                            )
                                        ) {
                                            { target -> openRouteReplacement(target) }
                                        } else {
                                            null
                                        },
                                    routeReplacementEntryLabel = current.routeReplacementPreview?.let(::routeReplacementOfferTitle),
                                    // D-S3-2-5 / r1 P2-7: the HIG toolbar's back label names the surface this
                                    // detail was opened from (首页 / 账户 / 分析), never a fixed 首页.
                                    backLabel = higDetailBackLabel(current.returnTo),
                                )
                            }
                            // D-S3-2-5 (spec §8.2/§11.2): a HOME-entered detail (`returnTo == null`) is a PUSHED
                            // page over the REBUILT home parent, so the predictive-back gesture and the parent's
                            // `-28%`/`.12` state are exactly §8.1/§8.2's. Every other entry (account flow,
                            // search, report drilldown) keeps the whole-page surface: those are read-only
                            // detours whose parent belongs to another state, so none is rebuilt for them. The
                            // parent's payload is `current.overview` — no second read — and its scroll slot is the
                            // one the open sampled (`originListScroll`).
                            val higDetailPush =
                                LocalUiDesignFamily.current == UiDesignFamily.HIG &&
                                    detail is TransactionDetailResult.Success &&
                                    current.returnTo == null
                            if (higDetailPush) {
                                HigDetailPush(
                                    state = current.overview.state,
                                    page = detailSurface,
                                    showMonthlyRegion = ledgerViewWired,
                                    selectedMonth = current.overview.selectedMonth,
                                    resolvedCurrentMonth = resolvedCurrentMonth,
                                    selectableMonths = current.overview.selectableMonths,
                                    monthlyActivity = current.overview.monthlyActivity,
                                    monthlyReloadRequired = current.overview.monthlyReloadRequired,
                                    flowRows = flowRows,
                                    flowLoadFailed = flowFailed,
                                    onRetryMonthlyFlow = ::requestMonthlyPayload,
                                    onLoadMore = ::requestNextFlowPage,
                                    onRetryLoadMore = ::requestNextFlowPage,
                                    onSelectTransaction = { transactionId -> selectTransaction(transactionId, homeFlowScrollSampler()) },
                                    onSelectMonth = ::selectMonth,
                                    onOpenSearch = if (ledger.surfaces.search) ({ openSearch() }) else null,
                                    onOpenCalendar =
                                        if (p806CalendarEntryAvailable(calendarWired, current.overview.selectedMonth, resolvedCurrentMonth)) {
                                            { openCalendar() }
                                        } else {
                                            null
                                        },
                                    restoreScrollTo = current.overview.originListScroll,
                                    onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                                    onSampleScroll = homeFlowScrollSampler,
                                    catalogSnapshot = cachedCatalogSnapshot,
                                    ledgerCatalog = cachedAuthoritativeCatalog,
                                    // The parent is the same home surface, so it offers the same ledger entry;
                                    // the transition's dim layer is the hit-test barrier while it is pushed.
                                    onOpenLedgerPicker = {
                                        drawerClose()
                                        dispatch(P503UiEvent.SelectTab(P503Tab.ACCOUNTS, pinnedCatalogSnapshot()))
                                    },
                                    targetCurrency = ledger.currency,
                                    // D-376 batch 3B: the rebuilt parent home keeps its hint.
                                    latestImportMonth = current.overview.latestImportMonth,
                                )
                            } else {
                                detailSurface()
                            }
                        }
                    // D-372 batch 4 (recovery §14-15): the route-replacement surface. Its own
                    // top-level state; every action is a host callback and the screen reads no
                    // ledger, so the account-name resolver is a value taken from the cached
                    // catalog projection (never a read during recomposition).
                    is P503AppState.RouteReplacement ->
                        P503SurfaceSlot {
                            P503RouteReplacementScreen(
                                state = current,
                                accountNameOf = { id ->
                                    cachedCatalogSnapshot?.manageableAccounts?.firstOrNull { it.accountId == id }?.name ?: id.value
                                },
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.CloseRouteReplacement) },
                                onSelectDestinationAccount = { accountId -> dispatch(P503UiEvent.SelectRouteReplacementDestinationAccount(accountId)) },
                                onSelectOriginal = { original -> dispatch(P503UiEvent.SelectRouteReplacementOriginal(original)) },
                                onLoadMoreCandidates = ::requestRouteReplacementRefundCandidatesMore,
                                onConfirm = { confirmRouteReplacement(current) },
                                onRefreshPreview = { refreshRouteReplacementPreview(current) },
                                onRecheckStatus = ::recheckRouteReplacementStatus,
                                onRetryReadback = ::retryRouteReplacementReadback,
                            )
                        }
                    // P8-00 b3 (V-5): the read-only account-flow secondary surface (the asset row
                    // route). Zero write entries; the exits are the 返回 button, the footer's
                    // read-only page reads and — P8-06 typed returnTo 批 1 (D-360/D-361) — the
                    // posting row's read-only detail entry, wired only when the detail read face is
                    // probed (an unwired graph renders no dead row click).
                    is P503AppState.AccountFlow ->
                        P503SurfaceSlot {
                            P503AccountFlowScreen(
                                state = current,
                                accountNames = current.overview.state.accountNames,
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                onLoadMore = ::requestAccountFlowMorePage,
                                onRetryLoadMore = ::requestAccountFlowMorePage,
                                // P8-06 typed returnTo 批 1: the detail entry samples THIS surface's
                                // scroll position synchronously at click time (the V-5 mechanism) and
                                // dispatches with the whole flow as the typed return target — the close
                                // returns that carried surface whole (rows/count/scroll preserved, no
                                // re-read). The click re-reads the latest state (the
                                // selectReconciliationQueue shape), so a page that landed since the last
                                // recomposition is still carried whole.
                                onSelectTransaction =
                                    if (ledger.surfaces.ledgerView) {
                                        { transactionId ->
                                            val flow = latestState.value as? P503AppState.AccountFlow
                                            if (flow != null) {
                                                selectTransaction(transactionId, accountFlowScrollSampler(), TransactionDetailReturnTo.AccountsFlow(flow))
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                // P8-01a i3a (spec section 2.2 entry A): the queue entry, rendered only
                                // when the reconciliation read face and proposal use case are wired.
                                onOpenReconciliation =
                                    if (ledger.surfaces.accountReconciliationQueue) {
                                        { selectReconciliationQueue(current.accountId) }
                                    } else {
                                        null
                                    },
                                // F6/V-10: the same hoisted-scroll mechanism as the queue and the
                                // accounts list, so 返回 from the queue restores this surface's position.
                                registerListScroll = { accountFlowListState = it },
                                restoreScrollTo = current.listScroll,
                                onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                            )
                        }
                    // P8-06 batch 3 (D-362 1/2; spec sections 3.7/3.9/3.10.4): the read-only report
                    // drilldown — ONE full-screen page for the period entry, a level-1 「全部明细」
                    // entry and a level-2 row. Zero write entries: 返回, the page reads and each row's
                    // read-only transaction detail (which carries this surface whole as the typed
                    // return target, so close restores the same page and scroll with no re-read).
                    is P503AppState.ReportDrilldown ->
                        P503SurfaceSlot {
                            P503ReportDrilldownScreen(
                                state = current,
                                accountNames = current.overview.state.accountNames,
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                onLoadMore = ::requestReportDrilldownPage,
                                onRetryLoadMore = ::requestReportDrilldownPage,
                                onSelectTransaction =
                                    if (ledgerViewWired) {
                                        { transactionId, sampledScroll ->
                                            // Re-read the latest state at click time (the account-flow
                                            // shape), so a page landed since the last recomposition is
                                            // carried whole.
                                            val drilldown = latestState.value as? P503AppState.ReportDrilldown
                                            if (drilldown != null) {
                                                selectTransaction(transactionId, sampledScroll, TransactionDetailReturnTo.ReportDrilldown(drilldown))
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                restoreScrollTo = current.listScroll,
                                onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                            )
                        }
                    // P8-06 batch 4 (D-362 1; spec sections 3.7/3.8/3.10): the monthly calendar — one
                    // read-only full-screen page. Zero write entries: 返回, the calendar's own month
                    // steps and a day cell's shared detail entry (which carries this surface whole
                    // as the typed return target, so close restores the same month/payload/scroll
                    // with no re-read).
                    // D-375 第 9 条: 收支日历是轻的一页，用底部 Sheet 起来，下面垫着上一页的只读快照；
                    // 往下拖或者返回都回到原来那页（状态里带的就是那页的投影）。
                    is P503AppState.Calendar ->
                        P503SurfaceSlot {
                            MiuixSurfaceSheet(
                                parent = { miuixSheetParent(current.overview, cachedTagMerchantAuthority) },
                                onDismiss = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                            ) {
                                P503CalendarScreen(
                                    state = current,
                                    onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                    onShiftMonth = ::shiftCalendarMonth,
                                    onRetry = ::startCalendarRead,
                                    onOpenDay =
                                        if (drilldownWired) {
                                            { day, sampledScroll -> openCalendarDay(day, sampledScroll) }
                                        } else {
                                            null
                                        },
                                    restoreScrollTo = current.listScroll,
                                    onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                                )
                            }
                        }
                    // S4-5a (spec §12.2; D-S4-5a-1..4): the read-only lending-positions page — ONE
                    // whole-ledger read taken at the entry, zero writes; 返回 closes back to the
                    // preserved overview (tab/month/payload kept) with no re-read.
                    is P503AppState.LendingPositions ->
                        P503SurfaceSlot {
                            HigLendingPositionsScreen(
                                state = current,
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                onRetry = ::startLendingPositionsRead,
                            )
                        }
                    // S4-5b (spec §12.3; D-S4-5b-1..4): the read-only merchant-accumulation page — the N
                    // per-merchant reads of one month taken at the entry and on every period step, zero
                    // writes; 返回 closes back to the preserved overview (tab/month/payload kept) with no
                    // re-read.
                    is P503AppState.MerchantAccumulation ->
                        P503SurfaceSlot {
                            HigMerchantAccumulationScreen(
                                state = current,
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                onShiftMonth = ::shiftMerchantAccumulationMonth,
                                onRetry = ::startMerchantAccumulationRead,
                            )
                        }
                    // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1..6): the read-only 标签 / 商家 browse page
                    // — ONE selection-options read taken at the entry, zero writes; 返回 closes back to the
                    // preserved overview with no re-read; a tap runs the frozen search sequence (D-S4-5c-2).
                    is P503AppState.Browse ->
                        P503SurfaceSlot {
                            MiuixSurfaceSheet(
                                parent = { miuixSheetParent(current.overview, cachedTagMerchantAuthority) },
                                onDismiss = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                            ) {
                                HigBrowseScreen(
                                    state = current,
                                    onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                    onRetry = ::startBrowseRead,
                                    onSelect = { itemId ->
                                        val browse = latestState.value as? P503AppState.Browse
                                        if (browse != null) openBrowseSelection(browse.kind, itemId)
                                    },
                                )
                            }
                        }
                    // P8-01a i3a (spec sections 2.2/2.3): the account reconciliation queue.
                    is P503AppState.ReconciliationQueue ->
                        P503SurfaceSlot {
                            P503ReconciliationQueueScreen(
                                state = current,
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                onLoadMore = ::requestReconciliationQueueMorePage,
                                onRetryLoadMore = ::requestReconciliationQueueMorePage,
                                onToggleCheckedPartition = { dispatch(P503UiEvent.ToggleReconciliationCheckedPartition) },
                                onOpenLeg =
                                    if (ledger.surfaces.accountReconciliationDetail) {
                                        { leg -> openReconciliationLeg(leg) }
                                    } else {
                                        null
                                    },
                                registerListScroll = { reconciliationQueueListState = it },
                                restoreScrollTo = current.listScroll,
                                onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                            )
                        }
                    // P8-01a i3a (spec sections 2.4/2.5/2.6): the candidate, bind, confirm and audit
                    // surface of one anchor (entry A leg or entry B evidence).
                    is P503AppState.ReconciliationDetail ->
                        P503SurfaceSlot {
                            P503ReconciliationDetailScreen(
                                state = current,
                                onClose = {
                                    if (isBackDispatchSafe(latestState.value)) {
                                        // F10: entry B returns to the import-review list, whose derived
                                        // 「已用于核对既有分录」 marker must be visible — so the list is
                                        // re-read on the way back (a read; zero writes).
                                        val returnsToImportReview = current.returnTo is ReconciliationBackTarget.Overview
                                        dispatch(P503UiEvent.Back)
                                        if (returnsToImportReview) requestImportReview()
                                    }
                                },
                                onSelectCandidate = { proposalIndex, candidateIndex ->
                                    dispatch(P503UiEvent.SelectReconciliationCandidate(proposalIndex, candidateIndex))
                                },
                                onSelectBindTarget = { accountId -> dispatch(P503UiEvent.SelectReconciliationBindTarget(accountId)) },
                                onSelectBindEvidence = { evidenceId -> dispatch(P503UiEvent.SelectReconciliationBindEvidence(evidenceId)) },
                                onBind = ::bindReconciliationEvidence,
                                onConfirm = ::confirmReconciliationLink,
                            )
                        }
                    // P7-04.C: the import candidate detail (spec sections 6.1/6.2). The catalog options
                    // are the same authoritative projections the entry flow consumes (D-143 同源).
                    is P503AppState.ImportCandidateDetail ->
                        P503SurfaceSlot {
                            P503ImportCandidateDetailScreen(
                                state = current,
                                defaultCurrency = ledger.currency,
                                validation = importDecisionValidation,
                                // A-PERF (spec section 2.3): the detail screen's catalog accounts read the
                                // CACHED snapshot (the previous direct facade read ran on the main thread
                                // during every detail recomposition); `catalogLoading` carries the honest
                                // null window so the decision form presents the placeholder instead of an
                                // empty authoritative catalog (S2-2).
                                catalogAccounts = cachedCatalogSnapshot?.manageableAccounts ?: emptyList(),
                                catalogLoading = cachedCatalogSnapshot == null,
                                expenseCategories = options.expenseCategories,
                                // FIX-INCOME-FACE-1 (D-154): the income-side options for the decision face's
                                // direction-matched 分类 block (in-direction candidates); same authoritative
                                // projection the entry income flow consumes, pin-sorted like the expense list.
                                // The direction itself lives on the candidate detail row the screen already
                                // holds, so only the options cross this call site.
                                incomeCategories = incomeOptions.incomeCategories,
                                onUpdateDecisionField = { update -> updateImportDecisionField(update) },
                                onToggleSelection = { candidateId -> toggleImportCandidateSelection(candidateId) },
                                // D-372 batch 2c: the route repair action (explicit button inside the
                                // detail; the host guards the wiring and re-checks the row).
                                routeRepairWired = ledger.surfaces.importRouteRepair,
                                onSubmitImportRoute = ::submitImportRoute,
                                onReloadImportRouteDetail = ::reloadImportRouteDetail,
                                onRememberImportMapping = ::rememberImportMapping,
                                onReopenImportCandidate = { selectImportCandidate(current.candidateId) },
                                onSubmitDuplicateReview = { decision ->
                                    // P704C-QUAL-04 call-site guard: the wiring/target precondition runs
                                    // BEFORE the reducer marks the detail reviewPending — with an unwired
                                    // facade the event must never be dispatched, or the page would be
                                    // stranded in 审核提交中 forever. The guard mints one id triple that is
                                    // then discarded (fresh per intent, nothing persisted); the submit path
                                    // mints its own.
                                    val current = latestState.value as? P503AppState.ImportCandidateDetail
                                    val reviewable = current != null && importDuplicateReviewTarget(current.duplicates) != null
                                    val wired = current != null && ledger.surfaces.importDuplicateReview && ledger.importDuplicateReviewIds() != null
                                    if (reviewable && wired) {
                                        dispatchCurrentP503Action(
                                            current,
                                            latestState.value,
                                            { P503UiEvent.SubmitImportDuplicateReview(decision, IMPORT_DUPLICATE_REVIEW_REASON_TOKEN) },
                                            ::dispatch,
                                        ) {
                                            submitImportDuplicateReview(decision)
                                        }
                                    }
                                },
                                // P7-04.D: the detail's 批量确认 entry (afforded only for a non-empty
                                // selection; the reducer effect carries the detail's draft into the page).
                                onRequestBatchConfirm = ::requestImportBatchConfirm,
                                // Back = close semantics (SPEC:281: 返回 OverviewEmpty(IMPORT) 保留清单/勾选集).
                                onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                            )
                        }
                    // P7-04.D: the 授权快照确认页. The wiring guard runs inside the authorize action, so
                    // an unwired surface never strands the page in a dispatch state it cannot leave.
                    is P503AppState.ImportBatchConfirm ->
                        P503SurfaceSlot {
                            P503ImportBatchConfirmScreen(
                                state = current,
                                parseAmount = ledger.parseAmount,
                                defaultCurrency = ledger.currency,
                                onAuthorize = ::authorizeImportBatch,
                                // D-372 / PRODUCT_REQUIREMENTS L103: exclude ONE item before the
                                // authorization. It only removes from the selection; the authorization
                                // snapshot is built afterwards from what remains.
                                onExcludeItem = { candidateId ->
                                    dispatch(P503UiEvent.ToggleImportCandidateSelection(candidateId))
                                },
                                onExcludeNonReadyItems = { candidateIds ->
                                    dispatch(P503UiEvent.ExcludeImportBatchItems(candidateIds))
                                },
                                // Back = cancel semantics (→ 原 OverviewEmpty， 保留勾选集与清单).
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                catalogAccounts = cachedCatalogSnapshot?.manageableAccounts.orEmpty(),
                                incomeCategories = incomeOptions.incomeCategories,
                                expenseCategories = options.expenseCategories,
                                catalogLoading = cachedCatalogSnapshot == null,
                                onUpdateFundingAccount = ::updateHigImportFundingAccount,
                                onAssignFundingAccount = ::assignHigImportFundingAccount,
                                onUpdateCategory = ::updateHigImportCategory,
                                onUpdateAccount = ::updateHigImportAccount,
                                onAssignAccount = ::assignHigImportAccount,
                                onBulkUpdateCategory = ::bulkUpdateHigImportCategory,
                                onOpenCandidate = ::selectImportCandidate,
                                onPrepareAccountCreate = ::prepareHigAccountCreateForImport,
                                catalogDialog = current.overview.catalogDialog,
                                catalogNotice = current.overview.catalogNotice,
                                onCatalogEvent = ::dispatch,
                                onCatalogSubmit = ::runCatalogForm,
                                catalogLoadError = catalogLoadFailure,
                                onRetryCatalogLoad = { retryOrRefreshCatalogSnapshot() },
                            )
                        }
                    // P7-04.D: the per-item dispatch state. System back is intercepted and swallowed
                    // (沿 Submitting 语义)； the only exits are the explicit Resume/Abandon affordances
                    // (rendered in the paused sub-state AND the residual stopped sub-state — a cleanly
                    // finished resumed run with an Unknown item remaining, [importBatchExitAvailable],
                    // P704D-SPEC-01), plus the Unknown items' check actions.
                    is P503AppState.ImportBatchSubmitting ->
                        P503SurfaceSlot {
                            P503ImportBatchSubmittingScreen(
                                state = current,
                                onResume = ::resumeImportBatchDispatch,
                                onAbandon = ::abandonImportBatch,
                                onCheckUnknownItem = ::checkImportUnknownItem,
                            )
                        }
                    // P7-05 (D-156; slice 1b Piece 3): the correction/void/recycle-bin screens. The screens take
                    // callbacks; this piece wires only the pure navigation/draft events the state machine
                    // already owns (form writes, the preview request, opening the nested restore page, the
                    // back channel). The host call sites that run the use cases (the correction/void/restore
                    // commits and the recycle-bin read) are Piece 4, so the commit callbacks stay `null` and
                    // the confirm affordances render disabled rather than dead.
                    is P503AppState.TransactionEdit ->
                        P503SurfaceSlot {
                            P503TransactionEditScreen(
                                state = current,
                                // P7-05.B (slice 1b Piece 4): the preview and the commit amount parse at the
                                // transaction's OWN currency (the Piece 3 residual is retired); the ledger
                                // default remains only the fallback for a legacy origin without one.
                                currency = current.origin.currency ?: ledger.currency,
                                categoryNames = cachedCatalogSnapshot?.correctionCategoryNames() ?: emptyMap(),
                                accountNames = cachedCatalogSnapshot?.correctionAccountNames() ?: emptyMap(),
                                categoryOptions =
                                    cachedCatalogSnapshot?.let { correctionCategoryOptions(it, current.origin.categoryId) } ?: emptyList(),
                                accountOptions = cachedCatalogSnapshot?.let { correctionAccountOptions(it) } ?: emptyList(),
                                onUpdateField = { update -> dispatch(P503UiEvent.UpdateTransactionCorrectionField(update)) },
                                onPreview = { dispatch(P503UiEvent.PreviewTransactionEdit) },
                                onConfirm = { confirmTransactionCorrection(current) },
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                // V-19 (D-173): the manual re-check is offered only while a commit is in flight
                                // AND the host still holds the retained snapshot for this surface; a `null`
                                // callback renders no button (the file's "no dead affordance" pattern).
                                onRecheck =
                                    if (current.submitting && retainedP705Request is RetainedP705Request.Correction) {
                                        { recheckCorrectionCommitStatus() }
                                    } else {
                                        null
                                    },
                            )
                        }
                    // P7-05 (D-228; transfer spec section 3): the transfer correction surface. Its
                    // preview is a render-time pure read over the catalog's display names (the reducer
                    // holds no catalog), so the screen receives the same projections as the ordinary
                    // one plus the fee-category options a positive fee requires.
                    is P503AppState.TransferEdit ->
                        P503SurfaceSlot {
                            P503TransferEditScreen(
                                state = current,
                                categoryNames = cachedCatalogSnapshot?.correctionCategoryNames() ?: emptyMap(),
                                accountNames = cachedCatalogSnapshot?.correctionAccountNames() ?: emptyMap(),
                                accountOptions = cachedCatalogSnapshot?.let { correctionAccountOptions(it) } ?: emptyList(),
                                feeCategoryOptions = cachedCatalogSnapshot?.let { transferFeeCategoryOptions(it) } ?: emptyList(),
                                onUpdateField = { update -> dispatch(P503UiEvent.UpdateTransferCorrectionField(update)) },
                                onConfirm = { confirmTransferCorrection(current) },
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                onRecheck =
                                    if (current.submitting && retainedP705Request is RetainedP705Request.Correction) {
                                        { recheckCorrectionCommitStatus() }
                                    } else {
                                        null
                                    },
                            )
                        }
                    // P7-08 08.B-2 (spec section 4.4): the annotation-edit surface. The selectable options
                    // come from the facade's already-filtered projection. A null projection (not yet loaded,
                    // or an unwired root) is passed through as null so the screen presents an honest
                    // 载入中 placeholder instead of an authoritative-looking empty catalog (the S2-2
                    // discipline); the confirm callback is null until the command is wired.
                    is P503AppState.TransactionAnnotationEdit ->
                        P503SurfaceSlot {
                            val selection = cachedTagMerchantSelection
                            P503TransactionAnnotationEditScreen(
                                state = current,
                                tagOptions = selection?.tags,
                                merchantOptions = selection?.merchants,
                                onToggleTag = { tagId ->
                                    val next = current.intent.tagIds.toMutableSet()
                                    if (!next.add(tagId)) next.remove(tagId)
                                    dispatch(P503UiEvent.UpdateAnnotationTagSelection(next))
                                },
                                onSelectMerchant = { merchantId -> dispatch(P503UiEvent.UpdateAnnotationMerchant(merchantId)) },
                                onConfirm =
                                    if (annotationEditWired) {
                                        { confirmTransactionAnnotationEdit(current) }
                                    } else {
                                        null
                                    },
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                            )
                        }
                    is P503AppState.VoidConfirm ->
                        P503SurfaceSlot {
                            P503VoidConfirmScreen(
                                state = current,
                                onUpdateReason = { update -> dispatch(P503UiEvent.UpdateVoidReasonField(update)) },
                                onConfirm = { confirmVoid(current) },
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                // V-19 (D-173): see the correction surface's re-check wiring.
                                onRecheck =
                                    if (current.submitting && (retainedP705Request as? RetainedP705Request.VoidOrRestore)?.snapshot?.factKind == TransactionVoidFactKind.VOID) {
                                        { recheckVoidCommitStatus() }
                                    } else {
                                        null
                                    },
                            )
                        }
                    is P503AppState.RecycleBin ->
                        P503SurfaceSlot {
                            val restore = current.restore
                            if (restore == null) {
                                P503RecycleBinScreen(
                                    state = current,
                                    onOpenRestore = { transactionId -> dispatch(P503UiEvent.OpenRestoreConfirm(transactionId)) },
                                    onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                )
                            } else {
                                // The nested restore page shows the catalog revalidation result the bin row
                                // already carries (spec section 4.4); the rows are the query's frozen order.
                                val row = (current.rows as? RecycleBinResult.Success)?.rows?.firstOrNull { it.voided.transactionId == restore.transactionId }
                                P503RestoreConfirmScreen(
                                    restore = restore,
                                    row = row,
                                    onUpdateReason = { update -> dispatch(P503UiEvent.UpdateRestoreReasonField(update)) },
                                    onConfirm = { confirmRestore(current) },
                                    onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.CloseRestoreConfirm) },
                                    // V-19 (D-173): see the correction surface's re-check wiring.
                                    onRecheck =
                                        if (restore.submitting && (retainedP705Request as? RetainedP705Request.VoidOrRestore)?.snapshot?.factKind == TransactionVoidFactKind.RESTORE) {
                                            { recheckRestoreCommitStatus() }
                                        } else {
                                            null
                                        },
                                )
                            }
                        }
                    is P503AppState.BudgetConfig ->
                        P503SurfaceSlot {
                            MiuixSurfaceSheet(
                                parent = { miuixSheetParent(current.overview, cachedTagMerchantAuthority) },
                                onDismiss = { dispatch(P503UiEvent.CloseBudgetConfig) },
                            ) {
                                P503BudgetConfigScreen(
                                    current = current,
                                    categoryName = { id -> budgetCategoryNames[id] },
                                    currency = ledger.currency,
                                    onLimitTextChange = { text -> dispatch(P503UiEvent.UpdateBudgetLimitText(text)) },
                                    onConfirmLimit = { confirmBudgetLimit(current) },
                                    onCloseMonitoring = { confirmBudgetClose(current) },
                                    onDismiss = { dispatch(P503UiEvent.CloseBudgetConfig) },
                                )
                            }
                        }
                    // P8-02 i2a (D7-1..D7-7; spec sections 2.1/2.4/2.5): the independent search result
                    // surface. The condition area's option projections come from the SAME cached
                    // authority that feeds the editor and the management sections, through the rule
                    // the retired filter applied (disabled included, tombstoned excluded).
                    // P8-06 typed returnTo 批 2 (D-360/D-361): a result row opens the read-only
                    // detail when the detail read face is probed (an unwired graph renders no dead
                    // row click). The click re-reads the latest state (the account-flow shape), so a
                    // page that landed since the last recomposition is still carried whole, and the
                    // scroll sampler runs synchronously at click time.
                    is P503AppState.Search ->
                        P503SurfaceSlot {
                            val authority = cachedTagMerchantAuthority
                            MiuixSurfaceSheet(
                                parent = { miuixSheetParent(current.overview, cachedTagMerchantAuthority) },
                                onDismiss = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                            ) {
                                P503SearchScreen(
                                    state = current,
                                    accountNames = current.overview.state.accountNames,
                                    tagOptions = authority?.tags?.let(::searchTagConditionOptions),
                                    merchantOptions = authority?.merchants?.let(::searchMerchantConditionOptions),
                                    onKeywordChange = { text -> dispatch(P503UiEvent.UpdateSearchKeyword(text)) },
                                    onSelectWindow = { choice -> dispatch(P503UiEvent.SelectSearchWindow(choice)) },
                                    onUpdateCustomStart = { text -> dispatch(P503UiEvent.UpdateSearchCustomStart(text)) },
                                    onUpdateCustomEnd = { text -> dispatch(P503UiEvent.UpdateSearchCustomEnd(text)) },
                                    onToggleTag = { tagId -> dispatch(P503UiEvent.ToggleSearchTag(tagId)) },
                                    onSetTagMatch = { mode -> dispatch(P503UiEvent.SetSearchTagMatch(mode)) },
                                    onSelectMerchant = { merchantId -> dispatch(P503UiEvent.SelectSearchMerchant(merchantId)) },
                                    onSubmit = ::submitSearch,
                                    onLoadMore = ::requestSearchNextPage,
                                    onRetryLoadMore = ::requestSearchNextPage,
                                    onClose = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) },
                                    onSelectTransaction =
                                        if (ledger.surfaces.ledgerView) {
                                            { transactionId ->
                                                val search = latestState.value as? P503AppState.Search
                                                if (search != null) {
                                                    selectTransaction(transactionId, searchScrollSampler(), TransactionDetailReturnTo.Search(search))
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    registerListState = { searchListState = it },
                                    restoreScrollTo = current.listScroll,
                                    onScrollRestored = { dispatch(P503UiEvent.ListScrollRestored) },
                                )
                            }
                        }
                    is P503AppState.BackupExport ->
                        P503SurfaceSlot {
                            P503BackupExportScreen(
                                state = current,
                                onUpdatePassword = { dispatch(P503UiEvent.UpdateBackupPassword(it)) },
                                // The host export call site is passed only when the use case is wired; an
                                // unwired composition renders the disabled confirm, never a dead button.
                                onConfirm = if (ledger.surfaces.backupExport) ({ confirmBackupExport(current) }) else null,
                                // P8-00 b2 fix round (review F-Q1): the face IS the drawer's restore
                                // CARRIER, so the restore leg is wired here — passed only when the
                                // composition root bound the restore use cases; an unwired one renders
                                // the honest disabled 恢复备份（暂未开放） affordance. The click issues
                                // the typed OpenBackupRestore on the carrier (the reducer's designed
                                // route opens the restore surface carrying this face's overview); the
                                // restore flow semantics are untouched.
                                onOpenRestore = if (ledger.surfaces.backupRestore) ({ dispatch(P503UiEvent.OpenBackupRestore) }) else null,
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.CloseBackupExport) },
                            )
                        }
                    is P503AppState.ReadableExport ->
                        P503SurfaceSlot {
                            P503ReadableExportScreen(
                                state = current,
                                // The host start call site is passed only when the surface is wired; an
                                // unwired composition renders the disabled start, never a dead button.
                                onStart = if (ledger.surfaces.readableExport) ({ confirmReadableExport(current) }) else null,
                                // The cooperative cancel: reachable only while a run is in flight (the
                                // affordance's own gate lives in the presentation layer); a wired-nothing
                                // composition never renders a dead button.
                                onRequestCancel = if (ledger.surfaces.readableExport) ({ requestReadableExportCancel() }) else null,
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.CloseReadableExport) },
                            )
                        }
                    is P503AppState.BackupRestore ->
                        P503SurfaceSlot {
                            P503RestoreScreen(
                                state = current,
                                onUpdatePassword = { dispatch(P503UiEvent.UpdateRestorePassword(it)) },
                                // The host restore call sites are passed only when the use cases are wired; an
                                // unwired composition renders disabled confirms, never dead buttons.
                                onPreflight = if (ledger.surfaces.backupRestore) ({ confirmRestorePreflight(current) }) else null,
                                onConfirmSwitch = if (ledger.surfaces.backupRestore) ({ confirmRestoreSwitch(current) }) else null,
                                onCancel = { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.CloseBackupRestore) },
                            )
                        }
                    is P503AppState.RestoreSessionTerminal ->
                        P503SurfaceSlot {
                            // P7-06 06.D: the session-terminal RecoveryRequired face - no business affordance,
                            // only the typed cause and the platform exit (wired directly, outside the reducer).
                            P503RestoreSessionTerminalScreen(current, onExit)
                        }
                    is P503AppState.Editing ->
                        P503SurfaceSlot {
                            // P8-03 i2b (D-312; spec section 2.2): the ONE refund-candidate read. The
                            // key is the refund-draft flag, the "not read yet" window and the retry
                            // counter — deliberately NOT the amount/occurred-at text, so no keystroke
                            // re-reads the page. The read runs off the UI thread under an operation
                            // lease and lands back on the main dispatcher; a null (not-Ready) or failed
                            // read lands the typed Unavailable, which the screen presents as a retryable
                            // failure and never as an empty page (V-13).
                            val refundDraft = current.draft is RefundReceiptDraft
                            val refundEntryAvailable = ledger.surfaces.manualRefundEntry
                            val refundCandidatesLoaded = current.refundCandidates
                            val refundCandidatesAttempt = current.refundCandidatesAttempt
                            LaunchedEffect(refundDraft, refundCandidatesLoaded == null, refundCandidatesAttempt) {
                                if (!refundDraft || !refundEntryAvailable || refundCandidatesLoaded != null) return@LaunchedEffect
                                scope.launch(Dispatchers.Default) {
                                    val result =
                                        ledger.probe { facade ->
                                            facade.readManualRefundCandidates?.readPage(ledger.ledgerId, REFUND_CANDIDATE_PAGE_SIZE, 0)
                                        }
                                    scope.launch {
                                        dispatch(
                                            P503UiEvent.RefundCandidatesLoaded(
                                                result ?: com.unifiedledger.application.ManualRefundCandidatesResult.Unavailable,
                                            ),
                                        )
                                    }
                                }
                            }
                            P503EditScreen(
                                draft = current.draft,
                                options = options,
                                incomeOptions = incomeOptions,
                                transferOptions = transferOptions,
                                lendingOptions = lendingOptions,
                                refundEntryAvailable = refundEntryAvailable,
                                refundCandidates = current.refundCandidates,
                                onSelectRefundOriginal = { dispatch(P503UiEvent.SelectRefundOriginal(it)) },
                                onRetryRefundCandidates = { dispatch(P503UiEvent.RetryRefundCandidates) },
                                onUpdateTransferSourceAccount = { dispatch(P503UiEvent.UpdateTransferSourceAccount(it)) },
                                onUpdateTransferDestinationAccount = { dispatch(P503UiEvent.UpdateTransferDestinationAccount(it)) },
                                onUpdateTransferDestinationCredit = { dispatch(P503UiEvent.UpdateTransferDestinationCredit(it)) },
                                onUpdateTransferFee = { dispatch(P503UiEvent.UpdateTransferFee(it)) },
                                onUpdateTransferFeeCategory = { dispatch(P503UiEvent.UpdateTransferFeeCategory(it)) },
                                onUpdateLendCounterparty = { dispatch(P503UiEvent.UpdateLendCounterparty(it)) },
                                onUpdateLendFundingAccount = { dispatch(P503UiEvent.UpdateLendFundingAccount(it)) },
                                onUpdateLendAmount = { dispatch(P503UiEvent.UpdateLendAmount(it)) },
                                onUpdateCollectCounterparty = { dispatch(P503UiEvent.UpdateCollectCounterparty(it)) },
                                onUpdateCollectDestinationAccount = { dispatch(P503UiEvent.UpdateCollectDestinationAccount(it)) },
                                onUpdateCollectTotal = { dispatch(P503UiEvent.UpdateCollectTotal(it)) },
                                onUpdateCollectPrincipal = { dispatch(P503UiEvent.UpdateCollectPrincipal(it)) },
                                onUpdateCollectInterest = { dispatch(P503UiEvent.UpdateCollectInterest(it)) },
                                onUpdateCollectInterestCategory = { dispatch(P503UiEvent.UpdateCollectInterestCategory(it)) },
                                validation = validation,
                                currency = resolvedCurrency(current.draft),
                                ledgerClock = ledger.ledgerClock,
                                parseOccurredAt = ledger.parseOccurredAt,
                                onUpdateAmount = { dispatch(P503UiEvent.UpdateAmount(it)) },
                                onUpdatePaymentAccount = { dispatch(P503UiEvent.UpdatePaymentAccount(it)) },
                                onUpdateCategory = { dispatch(P503UiEvent.UpdateCategory(it)) },
                                onUpdateOccurredAt = { dispatch(P503UiEvent.UpdateOccurredAt(it)) },
                                onSelectEntryType = { dispatch(P503UiEvent.SelectEntryType(it)) },
                                onUpdateNote = { dispatch(P503UiEvent.UpdateNote(it)) },
                                // P7-08 08.B-2 (spec section 4.1): the optional tag/merchant association.
                                // The options come from the cached projection (never a main-thread facade read).
                                tagMerchantOptions = cachedTagMerchantSelection,
                                onToggleTag = { tagId ->
                                    val next = current.draft.tagIds.toMutableSet()
                                    if (!next.add(tagId)) next.remove(tagId)
                                    dispatch(P503UiEvent.UpdateTagSelection(next))
                                },
                                onSelectMerchant = { merchantId -> dispatch(P503UiEvent.UpdateMerchant(merchantId)) },
                                onUpdateReceivingAccount = { dispatch(P503UiEvent.UpdateReceivingAccount(it)) },
                                onUpdateIncomeCategory = { dispatch(P503UiEvent.UpdateIncomeCategory(it)) },
                                // P7-02.D E-3: the calculator lives on the editable screen only.
                                expressionPreview = current.expressionPreview,
                                onEvaluateExpression = { dispatch(P503UiEvent.EvaluateEntryExpression(it)) },
                                onApplyExpression = { dispatch(P503UiEvent.ApplyExpressionResult) },
                                // P702SPEC-03: the counterparty create/rename affordance.
                                counterpartyDialog = current.counterpartyDialog,
                                onCounterpartyEvent = { dispatch(it) },
                                onCounterpartyFormSubmit = { runCounterpartyForm(it) },
                                occurredAtText = hoistedOccurredAtText ?: (current.draft.occurredAt?.toString() ?: ""),
                                onOccurredAtTextChange = { hoistedOccurredAtText = it },
                                onContinue = {
                                    dispatchCurrentP503Action(current, latestState.value, {
                                        // requestId single rule (spec 7.4): allocate unconditionally when the
                                        // draft has none, reuse it otherwise; never reallocate mid-intent.
                                        val requestId = current.requestId ?: ledger.requestIdSource.next()
                                        P503UiEvent.Continue(
                                            requestId,
                                            // P5-04.3: display labels resolved from the options; absent
                                            // options fall back to the draft id values in the reducer.
                                            paymentAccountLabel = accountLabel(current.draft),
                                            categoryLabel = categoryLabel(current.draft),
                                            // A-02 FIX-CONFIRM-1: the type-owned confirmation labels.
                                            destinationAccountLabel = destinationAccountLabel(current.draft),
                                            counterpartyLabel = counterpartyLabel(current.draft),
                                        )
                                    }, ::dispatch)
                                },
                                // D-375 第 11 条: the sheet's 取消 asks first while the draft carries
                                // content; the same predicate drives system back, so the two exits can
                                // never disagree. The P8 editor keeps its direct-close path (第 17 条).
                                onClose =
                                    when {
                                        higEntryNeedsDiscardConfirm(designFamily, current.draft, resolvedCurrency(current.draft).precision) -> {
                                            { entryDiscardConfirm = true }
                                        }
                                        current.overview != null -> {
                                            { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) }
                                        }
                                        designFamily == UiDesignFamily.HIG -> {
                                            // D-S4-1-3 (spec §12.1): a draft the HIG result face's 「再记一笔」
                                            // started carries no overview (the transient result object holds
                                            // none), so its close is the SAME completion leg 「完成」 uses —
                                            // no dead key and no accidental process exit. Every other editor
                                            // and the whole P8 family keep the arms above/below unchanged.
                                            { completeResult() }
                                        }
                                        else -> null
                                    },
                                onDialogVisibilityChanged = { editDialogOpen = it },
                                // D-S3-2 (spec §9.14/§10.4; task book §0): the HIG entry sheet's parent view —
                                // the carried overview snapshot rendered by the EXISTING overview screen (the
                                // next batch swaps this slot for the HIG home). `null` snapshot = no parent, so
                                // no invented surface. The P8 branch never reads it.
                                higParentView = higEntryParentView(current.overview),
                            )
                        }
                    is P503AppState.AwaitingConfirmation ->
                        P503SurfaceSlot {
                            P503ConfirmationScreen(
                                draft = current.draft,
                                currencyCode = resolvedCurrency(current.draft).code,
                                currencyPrecision = resolvedCurrency(current.draft).precision,
                                labels =
                                    ConfirmationLabels(
                                        paymentAccount = current.paymentAccountLabel,
                                        category = current.categoryLabel,
                                        destinationAccount = current.destinationAccountLabel,
                                        counterparty = current.counterpartyLabel,
                                        // P8-03 i2b (D-312; spec section 2.2): the refund's resolved
                                        // original-transaction line; null for every other type.
                                        originalTransaction = current.originalTransactionLabel,
                                    ),
                                onCancel = { dispatchCurrentP503Action(current, latestState.value, { P503UiEvent.Cancel }, ::dispatch) },
                                confirmEnabled = latestState.value === current,
                                cancelEnabled = latestState.value === current,
                                onConfirm = {
                                    dispatchCurrentP503Action(current, latestState.value, { P503UiEvent.Confirm }, ::dispatch) {
                                        submit(current.draft, current.requestId)
                                    }
                                },
                            )
                        }
                    is P503AppState.Submitting -> P503SurfaceSlot { P503SubmittingScreen() }
                    P503AppState.Created,
                    P503AppState.NoChange,
                    P503AppState.Recovered,
                    ->
                        P503SurfaceSlot {
                            P503ResultScreen(
                                state = current,
                                // D-S4-1-3 (spec §12.1): 「再记一笔」 hands the host's retained intent (the
                                // same one the overview affordance uses) to the reducer, which starts the
                                // same type/account draft and replaces this result face — no overview
                                // entry is pushed. Without a retained intent the key is not drawn at all.
                                onRecordAgain =
                                    retainedIntent?.let { intent ->
                                        {
                                            dispatch(
                                                P503UiEvent.SaveAndRecordAgain(
                                                    revalidation = retainedIntentRevalidation(),
                                                    intent = intent,
                                                ),
                                            )
                                        }
                                    },
                                // 「完成」 asks for the §12.1 completion leg (the existing authoritative
                                // refresh); it exists for the HIG family only.
                                onDone = { completeResult() },
                            )
                        }
                    is P503AppState.UnknownCommit ->
                        P503SurfaceSlot {
                            P503UnknownCommitScreen(
                                current,
                                {
                                    // P5-04.3: manual re-check mirrors the RetrySubmission pattern — dispatch
                                    // the state-preserving event and run the read-only check directly.
                                    dispatchCurrentP503Action(current, latestState.value, { P503UiEvent.RetryCommitStatusCheck }, ::dispatch) {
                                        coordinator.retryCommitStatusCheck(current)
                                    }
                                },
                                // P8-03 i2b (D-312; spec section 2.6): the refund's frozen sentence,
                                // verbatim; no other type adds a line.
                                typeNotice = if (current.draft is RefundReceiptDraft) REFUND_UNKNOWN_RESULT_TEXT else null,
                            )
                        }
                    is P503AppState.RequestIdentityConflict,
                    is P503AppState.DomainRejected,
                    -> {
                        val reEntryDraft =
                            when (current) {
                                is P503AppState.RequestIdentityConflict -> current.draft
                                is P503AppState.DomainRejected -> current.draft
                            }
                        val reEntryRefundCandidates =
                            when (current) {
                                is P503AppState.RequestIdentityConflict -> current.refundCandidates
                                is P503AppState.DomainRejected -> current.refundCandidates
                            }
                        val reEntryOverview =
                            when (current) {
                                is P503AppState.RequestIdentityConflict -> current.overview
                                is P503AppState.DomainRejected -> current.overview
                            }
                        P503ReEntryEditSlot(
                            draft = reEntryDraft,
                            options = options,
                            incomeOptions = incomeOptions,
                            transferOptions = transferOptions,
                            lendingOptions = lendingOptions,
                            refundEntryAvailable = ledger.surfaces.manualRefundEntry,
                            refundCandidates = reEntryRefundCandidates,
                            validation = validation,
                            currency = resolvedCurrency(reEntryDraft),
                            ledgerClock = ledger.ledgerClock,
                            parseOccurredAt = ledger.parseOccurredAt,
                            tagMerchantOptions = cachedTagMerchantSelection,
                            occurredAtText = hoistedOccurredAtText ?: (reEntryDraft.occurredAt?.toString() ?: ""),
                            onOccurredAtTextChange = { hoistedOccurredAtText = it },
                            dispatch = ::dispatch,
                            onClose =
                                if (reEntryOverview != null) {
                                    { if (isBackDispatchSafe(latestState.value)) dispatch(P503UiEvent.Back) }
                                } else {
                                    null
                                },
                            onDialogVisibilityChanged = { editDialogOpen = it },
                            higParentView = higEntryParentView(reEntryOverview),
                            banner = {
                                when (current) {
                                    is P503AppState.RequestIdentityConflict ->
                                        P503ConflictBanner(
                                            onAbandonConflict = { dispatch(P503UiEvent.AbandonConflict) },
                                        )
                                    is P503AppState.DomainRejected -> {
                                        val code = current.refundRejectionCode
                                        if (code != null) P503RejectionNoticeBanner(refundRejectionText(code)) else P503RejectedBanner()
                                    }
                                }
                            },
                        )
                    }
                    is P503AppState.InfrastructureFailure ->
                        P503InfrastructureFailureSlot(
                            current = current,
                            latestState = { latestState.value },
                            coordinator = coordinator,
                            dispatch = ::dispatch,
                            ledgerViewWired = ledgerViewWired,
                            resolvedCurrentMonth = resolvedCurrentMonth,
                            monthlyTrend = monthlyTrend,
                            flowRows = flowRows,
                            flowFailed = flowFailed,
                            requestMonthlyPayload = ::requestMonthlyPayload,
                            summarizeActivity = ledger.summarizeActivity,
                            analysisScrollState = analysisScrollState,
                            cachedCatalogSnapshot = cachedCatalogSnapshot,
                            cachedAuthoritativeCatalog = cachedAuthoritativeCatalog,
                        )
                }
            }
            // D-375 第 11 条: 放弃确认盖在内容层之上；状态一旦离开编辑面就自动收起，不让它留在
            // 另一个页面上。
            LaunchedEffect(state is P503AppState.Editing) {
                if (state !is P503AppState.Editing) entryDiscardConfirm = false
            }
            if (entryDiscardConfirm) {
                HigEntryDiscardDialog(
                    onDiscard = {
                        entryDiscardConfirm = false
                        // D-375 第 11 条: 放弃要走这条草稿本来该走的关闭路径。「再记一笔」起的草稿没有
                        // overview，它的关闭是结果面的完成腿（与 onClose 的第三个分支一致），直接派
                        // Back 会落到没有 overview 的空态上。
                        val now = latestState.value
                        if (now is P503AppState.Editing && now.overview == null && designFamily == UiDesignFamily.HIG) {
                            completeResult()
                        } else if (isBackDispatchSafe(now)) {
                            dispatch(P503UiEvent.Back)
                        }
                    },
                    onKeep = { entryDiscardConfirm = false },
                )
            }
        }
    }
}

@Composable
private fun P503InfrastructureFailureSlot(
    current: P503AppState.InfrastructureFailure,
    latestState: () -> P503AppState,
    coordinator: P503HostCoordinator,
    dispatch: (P503UiEvent) -> Unit,
    ledgerViewWired: Boolean,
    resolvedCurrentMonth: YearMonth?,
    monthlyTrend: MonthlyTrend?,
    flowRows: FlowRowsView?,
    flowFailed: Boolean,
    requestMonthlyPayload: () -> Unit,
    summarizeActivity: SummarizeLedgerActivity,
    analysisScrollState: ScrollState,
    cachedCatalogSnapshot: CatalogSnapshotView?,
    cachedAuthoritativeCatalog: LedgerCatalog?,
) {
    P503SurfaceSlot {
        when (current.context) {
            InfrastructureFailureContext.READ -> {
                val retryRefresh = {
                    dispatchCurrentP503Action(current, latestState(), { P503UiEvent.RetryRefresh }, dispatch) {
                        coordinator.retryRefresh(current)
                    }
                }
                val retained = retainedReadFailureOverview(current)
                if (retained != null) {
                    P503RetainedOverviewFailureScreen(
                        overview = retained,
                        showMonthlyRegion = ledgerViewWired,
                        resolvedCurrentMonth = resolvedCurrentMonth,
                        monthlyTrend = monthlyTrend,
                        flowRows = flowRows,
                        flowLoadFailed = flowFailed || retained.monthlyReloadRequired,
                        onRetryMonthlyFlow = requestMonthlyPayload,
                        summarizeActivity = summarizeActivity,
                        readFailure = current.readFailure,
                        onRetryRefresh = retryRefresh,
                        scrollState = analysisScrollState,
                        catalogSnapshot = cachedCatalogSnapshot,
                        ledgerCatalog = cachedAuthoritativeCatalog,
                    )
                } else {
                    P503InfrastructureReadScreen(readFailure = current.readFailure, onRetryRefresh = retryRefresh)
                }
            }
            InfrastructureFailureContext.SUBMISSION ->
                P503InfrastructureSubmissionScreen(
                    onRetry = {
                        if (current.draft == null || current.requestId == null) {
                            return@P503InfrastructureSubmissionScreen
                        }
                        dispatchCurrentP503Action(current, latestState(), { P503UiEvent.RetrySubmission }, dispatch) {
                            coordinator.retrySubmission(current)
                        }
                    },
                    onCancel = { dispatchCurrentP503Action(current, latestState(), { P503UiEvent.Cancel }, dispatch) },
                )
        }
    }
}

private fun activeImportReview(state: P503AppState): ImportReviewView? =
    when (state) {
        is P503AppState.OverviewEmpty -> state.importReview
        is P503AppState.ImportCandidateDetail -> state.overview.importReview
        else -> null
    }

/**
 * A1: 新建账户成功后的槽位回填着陆点。先校验新账户类型与预置槽位一致；不匹配时不自动写入
 * 草稿槽位，由 reducer 清理预置并给出简明提示。
 */
private fun dispatchHigImportAccountCreated(
    overview: P503AppState.OverviewEmpty,
    createdAccountId: AccountId,
    dispatch: (P503UiEvent) -> Unit,
) {
    if (overview.higPendingAccountCreateSlot == null) return
    val createdKind = resolveHigCreatedAccountKind(overview, createdAccountId)
    // 防御性校验：类型不符时由 reducer 拒绝自动填入草稿槽位并给出提示。
    dispatch(P503UiEvent.HigImportAccountCreated(createdAccountId, accountKind = createdKind))
}

private fun runImportAllHigImportCandidates(
    ledger: LedgerLeaseScope,
    scope: CoroutineScope,
    latestState: () -> P503AppState,
    dispatch: (P503UiEvent) -> Unit,
    requestImportBatchConfirm: () -> Unit,
) {
    if (!ledger.surfaces.importReviewRows) return
    val overview = latestState() as? P503AppState.OverviewEmpty ?: return
    val view = overview.importReview ?: return
    if (view.importAllInProgress) return
    if (view.nextAfterCandidateId == null) {
        dispatch(P503UiEvent.HigSelectAllImportCandidates(true))
        requestImportBatchConfirm()
        return
    }
    val reviewScope = view.currentImportReviewScope()
    val reviewEpoch = view.sessionScopeEpoch
    val onlyExpenseAndIncome =
        overview.importSurface &&
            overview.higImportStage != HigImportStage.ENTRY &&
            overview.importOnlyExpenseAndIncome
    val startRows = view.rows
    val startCursor = view.nextAfterCandidateId
    val startTotal = view.totalCount
    dispatch(P503UiEvent.HigRequestImportAll)
    scope.launch(Dispatchers.Default) {
        val allRows = LinkedHashMap<ImportCandidateId, com.unifiedledger.application.ImportReviewRow>()
        startRows.forEach { row -> allRows[row.candidateId] = row }
        var cursor: String? = startCursor
        var total = startTotal
        var failed = false
        var lastGeneration: Generation? = null
        while (cursor != null && allRows.size < com.unifiedledger.application.IMPORT_INTAKE_MAX_ACCEPTED_RECORDS) {
            // A1: 每轮查库前确认会话/筛选轮次未变，旧轮次协程立即退出，不再继续查库。
            val activeView = activeImportReview(latestState())
            if (activeView == null || activeView.sessionScopeEpoch != reviewEpoch) return@launch
            val outcome =
                ledger.leased { facade, generation ->
                    lastGeneration = generation
                    facade.queryImportReviewRows?.let { query ->
                        when (reviewScope) {
                            ImportReviewScope.All ->
                                query.queryPage(ledger.ledgerId, IMPORT_REVIEW_PAGE_SIZE, cursor)
                            is ImportReviewScope.Session ->
                                query.querySessionPage(
                                    ledger.ledgerId,
                                    reviewScope.inputRef,
                                    IMPORT_REVIEW_PAGE_SIZE,
                                    cursor,
                                    onlyExpenseAndIncome = onlyExpenseAndIncome,
                                )
                        }
                    }
                }
            if (outcome !is LeaseOutcome.Completed) {
                failed = true
                break
            }
            val page = outcome.value
            if (page !is com.unifiedledger.application.ImportReviewRowsPageResult.Page) {
                failed = true
                break
            }
            page.rows.forEach { row -> allRows[row.candidateId] = row }
            total = page.totalCount ?: total
            cursor = page.nextAfterCandidateId
            val loaded = allRows.size
            scope.launch { dispatch(P503UiEvent.HigImportAllProgress(loaded, total, scopeEpoch = reviewEpoch)) }
        }
        val capReached =
            cursor != null && allRows.size >= com.unifiedledger.application.IMPORT_INTAKE_MAX_ACCEPTED_RECORDS
        val generation = lastGeneration
        scope.launch {
            if (generation != null && !ledger.isCurrentGeneration(generation)) return@launch
            val currentState = latestState()
            val currentView = activeImportReview(currentState)
            if (currentView == null || currentView.sessionScopeEpoch != reviewEpoch) return@launch
            dispatch(
                P503UiEvent.HigImportAllPagesLanded(
                    rows = allRows.values.toList(),
                    nextAfterCandidateId = cursor,
                    totalCount = total,
                    scope = reviewScope,
                    scopeEpoch = reviewEpoch,
                    loadFailed = failed,
                    capReached = capReached,
                ),
            )
            // A1: 上限已达成时保留在当前步骤，由导入页提示条说明；若用户已进入候选详情，
            // 或处于上限放行模式，均不强行弹批量确认页。状态本身已干净落盘。
            if (failed || capReached || currentState !is P503AppState.OverviewEmpty) return@launch
            val landedView = activeImportReview(latestState())
            if (landedView?.nextAfterCandidateId == null) requestImportBatchConfirm()
        }
    }
}

@Composable
private fun P503ReEntryEditSlot(
    draft: TypedEntryDraft,
    options: ManualExpenseOptions,
    incomeOptions: ManualIncomeOptions,
    transferOptions: ManualTransferOptions,
    lendingOptions: ManualLendingOptions,
    refundEntryAvailable: Boolean,
    refundCandidates: com.unifiedledger.application.ManualRefundCandidatesResult?,
    validation: P503DraftValidation,
    currency: CurrencyUnit,
    ledgerClock: com.unifiedledger.application.LedgerClock,
    parseOccurredAt: com.unifiedledger.application.ParseManualExpenseOccurredAt,
    tagMerchantOptions: TagMerchantSelectionOptions?,
    occurredAtText: String,
    onOccurredAtTextChange: (String) -> Unit,
    dispatch: (P503UiEvent) -> Unit,
    onClose: (() -> Unit)?,
    onDialogVisibilityChanged: (Boolean) -> Unit,
    higParentView: (@Composable () -> Unit)?,
    banner: @Composable () -> Unit,
) {
    P503SurfaceSlot {
        P503EditScreen(
            draft = draft,
            options = options,
            incomeOptions = incomeOptions,
            transferOptions = transferOptions,
            lendingOptions = lendingOptions,
            refundEntryAvailable = refundEntryAvailable,
            refundCandidates = refundCandidates,
            onSelectRefundOriginal = { dispatch(P503UiEvent.SelectRefundOriginal(it)) },
            onRetryRefundCandidates = { dispatch(P503UiEvent.RetryRefundCandidates) },
            onUpdateTransferSourceAccount = { dispatch(P503UiEvent.UpdateTransferSourceAccount(it)) },
            onUpdateTransferDestinationAccount = { dispatch(P503UiEvent.UpdateTransferDestinationAccount(it)) },
            onUpdateTransferDestinationCredit = { dispatch(P503UiEvent.UpdateTransferDestinationCredit(it)) },
            onUpdateTransferFee = { dispatch(P503UiEvent.UpdateTransferFee(it)) },
            onUpdateTransferFeeCategory = { dispatch(P503UiEvent.UpdateTransferFeeCategory(it)) },
            onUpdateLendCounterparty = { dispatch(P503UiEvent.UpdateLendCounterparty(it)) },
            onUpdateLendFundingAccount = { dispatch(P503UiEvent.UpdateLendFundingAccount(it)) },
            onUpdateLendAmount = { dispatch(P503UiEvent.UpdateLendAmount(it)) },
            onUpdateCollectCounterparty = { dispatch(P503UiEvent.UpdateCollectCounterparty(it)) },
            onUpdateCollectDestinationAccount = { dispatch(P503UiEvent.UpdateCollectDestinationAccount(it)) },
            onUpdateCollectTotal = { dispatch(P503UiEvent.UpdateCollectTotal(it)) },
            onUpdateCollectPrincipal = { dispatch(P503UiEvent.UpdateCollectPrincipal(it)) },
            onUpdateCollectInterest = { dispatch(P503UiEvent.UpdateCollectInterest(it)) },
            onUpdateCollectInterestCategory = { dispatch(P503UiEvent.UpdateCollectInterestCategory(it)) },
            validation = validation,
            currency = currency,
            ledgerClock = ledgerClock,
            parseOccurredAt = parseOccurredAt,
            onUpdateAmount = { dispatch(P503UiEvent.UpdateAmount(it)) },
            onUpdatePaymentAccount = { dispatch(P503UiEvent.UpdatePaymentAccount(it)) },
            onUpdateCategory = { dispatch(P503UiEvent.UpdateCategory(it)) },
            onUpdateOccurredAt = { dispatch(P503UiEvent.UpdateOccurredAt(it)) },
            onSelectEntryType = { dispatch(P503UiEvent.SelectEntryType(it)) },
            onUpdateNote = { dispatch(P503UiEvent.UpdateNote(it)) },
            tagMerchantOptions = tagMerchantOptions,
            onToggleTag = { tagId ->
                val next = draft.tagIds.toMutableSet()
                if (!next.add(tagId)) next.remove(tagId)
                dispatch(P503UiEvent.UpdateTagSelection(next))
            },
            onSelectMerchant = { merchantId -> dispatch(P503UiEvent.UpdateMerchant(merchantId)) },
            onUpdateReceivingAccount = { dispatch(P503UiEvent.UpdateReceivingAccount(it)) },
            onUpdateIncomeCategory = { dispatch(P503UiEvent.UpdateIncomeCategory(it)) },
            occurredAtText = occurredAtText,
            onOccurredAtTextChange = onOccurredAtTextChange,
            onContinue = null,
            banner = banner,
            onClose = onClose,
            onDialogVisibilityChanged = onDialogVisibilityChanged,
            higParentView = higParentView,
        )
    }
}

/**
 * S4-5a (spec §12.2; D-S4-5a-2): the host-owned monotonic request-token sequence of the
 * lending-positions read. It lives with the composition, so a close + reopen hands out NEWER tokens —
 * a read still in flight from the previous open can never match the reopened surface. Called from the
 * main thread only.
 */
private class LendingPositionsRequestSequence {
    private var last = 0L

    /** The next monotonic token (never reused, never decreasing). */
    fun next(): Long {
        last += 1
        return last
    }
}

/**
 * S4-5b (spec §12.3; D-S4-5b-1): the host-owned monotonic request-token sequence of the
 * merchant-accumulation read (the lending-positions sequence's shape). It lives with the composition, so
 * a close + reopen — and every period step — hands out NEWER tokens — a read still in flight from the
 * previous request can never match the reopened surface. Called from the main thread only.
 */
private class MerchantAccumulationRequestSequence {
    private var last = 0L

    /** The next monotonic token (never reused, never decreasing). */
    fun next(): Long {
        last += 1
        return last
    }
}

/**
 * S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the host-owned monotonic request-token sequence of the
 * browse-page read (the lending-positions/merchant-accumulation sequences' shape). It lives with the
 * composition, so a close + reopen hands out NEWER tokens — a read still in flight from the previous
 * open can never match the reopened surface. Called from the main thread only.
 */
private class BrowseRequestSequence {
    private var last = 0L

    /** The next monotonic token (never reused, never decreasing). */
    fun next(): Long {
        last += 1
        return last
    }
}

/**
 * P503-COMPOSE-LIMIT: one surface of the state stack, rendered as its own JVM method.
 *
 * The composition root's dispatcher (`P503AppContent`) is one `when` over every [P503AppState]
 * surface. The Compose compiler inlines `Column`/`Box`/`Row` content and every lambda creation
 * site into the enclosing method, so all surfaces used to collapse into a single method that grew
 * past the JVM's 64KB `code_length` limit (ASM `MethodTooLargeException`, a compile failure on
 * both the Android and the desktop target). A surface is a self-contained rendering unit, so each
 * one renders through this content slot: the slot keeps its body in its own method while leaving
 * the composition tree (and therefore `remember`/`LaunchedEffect` identity) unchanged, and adding
 * a surface can never push the dispatcher over the limit again.
 */
@Composable
private fun P503SurfaceSlot(content: @Composable () -> Unit) {
    content()
}

/** P5-04.2: the editor flow intercepts system back only with an overview to close back to. */
private fun isBackEnabled(state: P503AppState): Boolean =
    when (state) {
        // P7-01.D: on the ACCOUNTS tab back closes an open catalog dialog, or leaves for HOME.
        // P8-00 shell (D-301): the drawer-only import surface returns to the tab cursor first.
        // D-S2-3 (spec §10.7): an open HIG shell page is the topmost carrier and Back closes it, so the
        // channel must be ENABLED for it even on the HOME root — that is what lets the predictive-back
        // gesture reach the page (G6). P8 can never set the field, so its gate is unchanged.
        is P503AppState.OverviewEmpty ->
            state.shellPage != null ||
                state.importSurface ||
                state.catalogManagementSurface ||
                state.selectedTab == P503Tab.ACCOUNTS
        // P7-03.C: the read-only detail returns to the preserved overview (C03).
        is P503AppState.TransactionDetail -> true
        // P8-00 b3 (V-5): the account-flow surface returns to the preserved overview (the C03
        // semantics; the sampled origin-list position rides the close).
        is P503AppState.AccountFlow -> true
        // P8-06 batch 3 (D-362 1): the report drilldown closes back to the preserved analysis page
        // (its report slot and hoisted scroll position kept; a read-only return starts no read).
        is P503AppState.ReportDrilldown -> true
        // P8-06 batch 4 (D-362 1): the monthly calendar closes back to the preserved overview (its
        // own month cursor and payload discarded with the surface; no read on close).
        is P503AppState.Calendar -> true
        // S4-5a (spec §12.2; D-S4-5a-1): the lending-positions page closes back to the preserved
        // overview (its one read is absorbable, so there is no submitting marker to intercept). The
        // branch MUST be here: this `when` has an `else -> false` that the compiler never flags.
        is P503AppState.LendingPositions -> higLendingPositionsBackEnabled()
        // S4-5b (spec §12.3; D-S4-5b-1): the merchant-accumulation page closes back to the preserved
        // overview (its N reads are absorbable, so there is no submitting marker to intercept). The
        // branch MUST be here: this `when` has an `else -> false` that the compiler never flags.
        is P503AppState.MerchantAccumulation -> higMerchantAccumulationBackEnabled()
        // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the browse page closes back to the preserved
        // overview (its one read is absorbable, so there is no submitting marker to intercept). The
        // branch MUST be here: this `when` has an `else -> false` that the compiler never flags.
        is P503AppState.Browse -> higBrowseBackEnabled()
        // P8-01a i3a (spec section 2.2): the queue returns to the carried account flow, and the
        // candidate/confirm/audit surface returns to its carried queue (or the overview for entry B).
        is P503AppState.ReconciliationQueue -> true
        is P503AppState.ReconciliationDetail -> true
        // P7-04.C (SPEC:281): the import candidate detail returns to the preserved IMPORT
        // overview (清单/勾选集保留； the draft is written back by the reducer on close).
        is P503AppState.ImportCandidateDetail -> true
        // P7-04.D (SPEC 6.2 back bullet): the confirm page returns to the preserved overview
        // (保留勾选集与清单).
        is P503AppState.ImportBatchConfirm -> true
        // P7-04.D: the dispatch state intercepts the back channel so the system gesture never
        // exits mid-batch — the enabled handler swallows it (沿既有 Submitting 语义) while
        // [isBackDispatchSafe] keeps `Back` from ever reaching the reducer here.
        is P503AppState.ImportBatchSubmitting -> true
        // P7-05 (D-156): the correction/void/recycle-bin surfaces return to their preserved
        // overview; while a commit is in flight the surface keeps its marker and must not leave
        // (提交中不得离开), so the back channel is intercepted and swallowed exactly like
        // [P503AppState.Submitting] (the enabled handler swallows it while [isBackDispatchSafe]
        // keeps `Back` from ever reaching the reducer).
        is P503AppState.TransactionEdit -> true
        is P503AppState.TransferEdit -> true
        // D-372 batch 4: the route-replacement surface returns to its preserved overview; while a
        // commit is in flight it keeps its marker and must not leave (提交中不得离开), so the back
        // channel is intercepted and swallowed exactly like the P7-05 submitting surfaces.
        is P503AppState.RouteReplacement -> true
        is P503AppState.VoidConfirm -> true
        is P503AppState.RecycleBin -> true
        // P7-07 07.D (D-184): the budget config surface returns to its preserved overview; while
        // a commit is in flight it keeps its marker and must not leave (提交中不得离开).
        is P503AppState.BudgetConfig -> true
        // P8-02 i2a (D7-4; spec section 2.4): the search result surface returns to its preserved
        // overview (a read-only surface — its in-flight page read is absorbable, so there is no
        // submitting marker to intercept; P8-06 typed returnTo 批 2 now fills the one-shot restore
        // slot from the detail entry and consumes it after the return).
        is P503AppState.Search -> true
        // P7-06 06.B (D-177): the export surface returns to its preserved overview; while an export
        // is running it keeps its marker and must not leave (提交中不得离开), so the back channel is
        // intercepted and swallowed like the P7-05 submitting surfaces.
        is P503AppState.BackupExport -> true
        // P8-05 批 b: the readable-export surface behaves like the backup export surface.
        is P503AppState.ReadableExport -> true
        // P7-06 06.D (D-182): the restore surface behaves like the export surface. The
        // session-terminal RecoveryRequired face is deliberately NOT back-able: there is no
        // continuation to return to (the runtime is Closed/StartupError).
        is P503AppState.BackupRestore -> true
        is P503AppState.Editing -> state.overview != null
        is P503AppState.AwaitingConfirmation -> state.overview != null
        is P503AppState.Submitting -> state.overview != null
        is P503AppState.RequestIdentityConflict -> state.overview != null
        is P503AppState.DomainRejected -> state.overview != null
        is P503AppState.InfrastructureFailure ->
            state.context == InfrastructureFailureContext.SUBMISSION && state.overview != null
        else -> false
    }

/**
 * A-PERF (D-293): review-list page size in CANDIDATES. Matches the tag/merchant filter list's page
 * size so the two paged surfaces present the same rhythm; the read cost is linear in this number,
 * which is why it is small enough to keep the first screen bounded.
 */
private const val IMPORT_REVIEW_PAGE_SIZE = 50L

/**
 * D-372 batch 5: the import-session management list's page size in SESSIONS. The merged
 * page is one keyset walk over headed sessions plus the header-less source groups, and each row
 * costs two index range probes for its counts, so the list stays bounded by this number instead of
 * materializing a ledger's whole session table.
 */
private const val IMPORT_SESSION_PAGE_SIZE = 20L

/**
 * P7-04 B1/B4 windowed read (design D-6): the 整组确认页's MEMBER page size, kept independent of the
 * review list's [IMPORT_REVIEW_PAGE_SIZE] — the group round is cut in MEMBERS of the pick session
 * (B6's 200, unchanged), not in review-list candidates, so the two surfaces are sized separately:
 * raising the list's page must not lengthen a group round, and the group round must not shrink the
 * list's first screen. The page's CURSOR ends the round, never this bound (a window can be short
 * while members remain).
 */
private const val IMPORT_REVIEW_GROUP_MEMBER_PAGE_SIZE = 200L

/**
 * P7-04 B1/B4 windowed read (D-5 follow-up, the device read that followed V-11): the maximum number
 * of ITEMS one landed window may carry.
 *
 * This is the USER-VISIBLE FIRST-RESPONSE budget, and it is a DIFFERENT bound from
 * [IMPORT_REVIEW_GROUP_MEMBER_PAGE_SIZE]: the member page decides how many ROWS one read returns,
 * the window decides how many ITEMS reach the render tree in one main-dispatcher hop. The 20k
 * device fixture (ONE member carrying 20 000 duplicate rows) is exactly the shape where the two
 * diverge: one member page held the whole group, so the first window carried 20 001 items and the
 * card's marker probe paid for the a11y tree they added. Splitting a page's item sequence at this
 * bound keeps every hop's render cost bounded while the whole-group ordinals stay one continuous
 * 1..n sequence (200, the old B6 group page's magnitude).
 */
private const val IMPORT_REVIEW_GROUP_WINDOW_ITEMS = 200

/**
 * P5-04.3: dispatching Back is only legal from the Back-able states; Submitting swallows the
 * back and every other state (including the HOME overview root) must not dispatch one.
 * P7-04.D: the import batch dispatch state joins Submitting in swallowing the back — the only
 * exits are the explicit Resume/Abandon affordances (显式退出只经 AbandonImportBatch).
 */
private fun isBackDispatchSafe(state: P503AppState): Boolean =
    isBackEnabled(state) &&
        state !is P503AppState.Submitting &&
        state !is P503AppState.ImportBatchSubmitting &&
        // P7-05: a commit in flight keeps the surface (提交中不得离开); a non-submitting P7-05
        // surface dispatches `Back` (its reducer maps it to the preserved overview).
        !(state is P503AppState.TransactionEdit && state.submitting) &&
        !(state is P503AppState.TransferEdit && state.submitting) &&
        // P7-08 08.B-2: the same rule for the annotation-edit surface.
        !(state is P503AppState.TransactionAnnotationEdit && state.submitting) &&
        !(state is P503AppState.VoidConfirm && state.submitting) &&
        !(state is P503AppState.RecycleBin && state.restore?.submitting == true) &&
        // P7-07 07.D: a committing budget config keeps the surface (提交中不得离开).
        !(state is P503AppState.BudgetConfig && state.submitting) &&
        // P7-06 06.B: a running export keeps the surface (提交中不得离开).
        !(state is P503AppState.BackupExport && state.running) &&
        // P8-05 批 b: a running readable export keeps the surface (提交中不得离开).
        !(state is P503AppState.ReadableExport && state.running) &&
        // P7-06 06.D: a running restore preflight or confirm keeps the surface (提交中不得离开).
        !(state is P503AppState.BackupRestore && (state.runningPreflight || state.runningConfirm)) &&
        // P8-01a i3a: a bind or confirm in flight keeps the candidate surface (提交中不得离开; the
        // outcome must land on the surface that started it).
        !(state is P503AppState.ReconciliationDetail && (state.binding || state.confirming)) &&
        // D-372 batch 4: a route-replacement commit in flight keeps the surface (提交中不得离开); a
        // non-submitting replacement surface dispatches `Back` (its reducer returns the preserved
        // overview).
        !(state is P503AppState.RouteReplacement && state.submitting)

/** P7-02.A E-2: origin tab of the in-flight entry flow, for the retained intent. */
private fun currentOriginTab(state: P503AppState): P503Tab =
    when (state) {
        is P503AppState.Submitting -> state.originTab
        is P503AppState.AwaitingConfirmation -> state.originTab
        is P503AppState.Editing -> state.originTab
        is P503AppState.RequestIdentityConflict -> state.originTab
        is P503AppState.DomainRejected -> state.originTab
        is P503AppState.InfrastructureFailure -> state.originTab
        is P503AppState.UnknownCommit -> state.originTab
        else -> P503Tab.HOME
    }

/** P7-02.A E-2: captures the reusable fields of one determinate-success draft. */
private fun TypedEntryDraft.toRetainedIntent(originTab: P503Tab): RetainedEntryIntent =
    RetainedEntryIntent(
        type = entryType,
        amountText = amountText,
        paymentAccountId = primaryAccountId,
        categoryId = categoryId,
        note = note,
        occurredAt = occurredAt,
        originTab = originTab,
    )

/** P7-02.A: the typed submit entry point, falling back to the expense-only path for legacy roots. */
private fun P503LedgerFacade.submitEntryOrExpense(): com.unifiedledger.application.ExecuteManualEntrySubmission = submitEntry ?: throw IllegalStateException("facade is missing the typed entry submission")

/**
 * P8-03 i2b (D-312; spec section 2.3): the refundable-original candidate read's first-page bound.
 * The editor reads exactly one bounded page (page 0); the read port's `hasMore` reports that a
 * further page exists, and this surface never presents a full page as the complete set.
 */
private const val REFUND_CANDIDATE_PAGE_SIZE = 50

/**
 * P7-06 06.1 (D-176; spec 4.3(b)): the typed `RuntimeNotReady` landing for a submit that could not
 * acquire a lease. The type's existing [ManualExpenseSubmissionResult.InfrastructureFailure] is
 * reused so the reducer keeps its frozen SUBMISSION-failure semantics (never a silently dropped
 * submission and never a blocked UI thread). `internal` so the host-decision test can assert the
 * per-type mapping (the `P503App` composable itself has no JVM harness).
 */
internal fun runtimeNotReadySubmission(draft: TypedEntryDraft): ManualEntrySubmissionResult =
    when (draft) {
        is ExpenseDraft -> ManualEntrySubmissionResult.Expense(ManualExpenseSubmissionResult.InfrastructureFailure)
        is IncomeDraft -> ManualEntrySubmissionResult.Income(ManualIncomeSubmissionResult.InfrastructureFailure)
        is TransferDraft -> ManualEntrySubmissionResult.Transfer(ManualTransferSubmissionResult.InfrastructureFailure)
        is LendDraft -> ManualEntrySubmissionResult.Lend(ManualLendSubmissionResult.InfrastructureFailure)
        is CollectDraft -> ManualEntrySubmissionResult.Collect(ManualCollectSubmissionResult.InfrastructureFailure)
        // P8-03 i2b (D-312; spec section 2.7): the shared unready-runtime landing, exactly like the
        // other five types (the refund family carries its own InfrastructureFailure member).
        is RefundReceiptDraft ->
            ManualEntrySubmissionResult.RefundReceipt(
                ManualRefundReceiptSubmissionResult.InfrastructureFailure,
            )
    }

/**
 * P2-E/P2-G fix (06.B review): the backup-export run/land pipeline, extracted from the
 * `P503App` composable so it is JVM-testable (the `runtimeNotReadySubmission` host-decision
 * precedent; the composable itself has no JVM harness). It is the only product path that runs the
 * export, so its four load-bearing decisions are all pinned by
 * `P503BackupExportHostPipelineTest`:
 *
 * 1. the export runs on [Dispatchers.Default] (off the UI thread; spec section 5);
 * 2. the typed result hops back onto the composition's main dispatcher ([scope]'s context) before
 *    the landing (the P704C-SPEC-01/QUAL-02 serial-write rule);
 * 3. a result captured under a superseded generation is DISCARDED ([isCurrentGeneration]);
 * 4. a throwing `export` still lands a typed [BackupExportResult.Failed] instead of stranding the
 *    surface `running` (P2-G): a fail-loud `LedgerFileSystem` adapter or any unexpected throw is
 *    mapped to [BackupExportFailure.CONTAINER_WRITE_FAILED].
 */
internal fun runBackupExport(
    scope: CoroutineScope,
    generation: Generation,
    request: BackupExportRequest,
    export: (BackupExportRequest) -> BackupExportResult,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (BackupExportResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result =
            try {
                export(request)
            } catch (failure: Throwable) {
                BackupExportResult.Failed(BackupExportFailure.CONTAINER_WRITE_FAILED)
            }
        scope.launch {
            if (!isCurrentGeneration(generation)) return@launch
            land(result)
        }
    }
}

/**
 * D-372 batch 7: the whole-batch undo run/land pipeline, extracted from the `P503App`
 * composable so it is JVM-testable (the [runBackupExport] precedent). It is the only product path
 * that commits a whole-session undo, so its five load-bearing decisions are all pinned by
 * `P503ImportSessionUndoHostPipelineTest`:
 *
 * 1. the commit runs inside the caller's [leased] thunk under `Dispatchers.Default` (off the UI
 *    thread), while the landing and the determinate-outcome refresh hop back onto [scope]'s own
 *    dispatcher (the P704C-SPEC-01/QUAL-02 serial-write rule);
 * 2. a completed outcome captured under another generation than [intentGeneration] is DISCARDED
 *    ([importSessionUndoGenerationAdmits]) — the request was frozen for the clicked graph, and a
 *    reopened runtime (same ledger) is a different database connection;
 * 3. a completed outcome whose generation is no longer current is DISCARDED
 *    ([isCurrentGeneration]);
 * 4. a lease that did not complete lands as [ImportSessionUndoCommitLoad.NotRun], never as a
 *    claimed write;
 * 5. only a [ImportSessionUndoCommitLoad.Result] carrying Created or NoChange fires
 *    [onDetermined] (the effective-surface refresh); Unknown, NotRun and every rejection do not.
 *
 * [leased] owns the execute -> [ImportSessionUndoCommitLoad.Unknown] mapping and rethrows
 * cancellation untouched; [land] owns the round/handle/epoch admission and the dispatch, so this
 * function stays free of reducers and facades.
 */
internal fun runImportSessionUndoCommit(
    scope: CoroutineScope,
    intentGeneration: Generation,
    leased: suspend () -> LeaseOutcome<ImportSessionUndoCommitLoad>,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (ImportSessionUndoCommitLoad) -> Unit,
    onDetermined: () -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val outcome = leased()
        scope.launch {
            if (outcome is LeaseOutcome.Completed) {
                // The presented outcome must belong to the intent's graph, not merely to the
                // graph that happens to be current when the hop lands.
                if (!importSessionUndoGenerationAdmits(intentGeneration, outcome.generation)) return@launch
                if (!isCurrentGeneration(outcome.generation)) return@launch
            }
            val load = (outcome as? LeaseOutcome.Completed)?.value ?: ImportSessionUndoCommitLoad.NotRun
            land(load)
            val determined =
                load is ImportSessionUndoCommitLoad.Result &&
                    (load.result is ImportSessionUndoResult.Created || load.result is ImportSessionUndoResult.NoChange)
            if (determined) onDetermined()
        }
    }
}

/**
 * P8-05 批 b (D-331 spec sections 4 批 b / D-E9/D-E11): the readable-export run/land pipeline,
 * extracted from the `P503App` composable so it is JVM-testable (the [runBackupExport]
 * precedent). It is the only product path that runs the export, so its load-bearing decisions
 * are pinned by `P503ReadableExportHostPipelineTest`:
 *
 * 1. the export runs on [Dispatchers.Default] (off the UI thread; the backup-export host's spec
 *    section 5 discipline applies unchanged — the page walk and the streaming sink are the heaviest
 *    work in the flow);
 * 2. the D-E9 progress landings and the typed result hop back onto the composition's main
 *    dispatcher ([scope]'s context) before they dispatch (the P704C-SPEC-01/QUAL-02 serial-write
 *    rule): the use case invokes the progress listener synchronously on its export thread, so the
 *    listener HOPS through [scope.launch] and the dispatch (a multi-field state write) runs on the
 *    composition main dispatcher, never on the worker;
 * 3. a result captured under a superseded generation is DISCARDED ([isCurrentGeneration]);
 * 4. a throwing export still lands a typed [ReadableLedgerExportResult.Failed] instead of
 *    stranding the surface `running` (the runBackupExport decision): an escaped throw is mapped to
 *    [ReadableLedgerExportFailure.WRITE_FAILED] (any sink write/commit escape is that family's
 *    member per D-E10; the use case already converts its own read/data failures).
 * 5. the cancel signal is fed through [cancelRequested]'s value at run start and the D-E9 progress
 *    landings carry pure counters only.
 */
internal fun runReadableExport(
    scope: CoroutineScope,
    generation: Generation,
    request: ReadableExportRequest,
    newExport: (cancellation: ReadableExportCancellation, progressListener: ReadableLedgerExportProgressListener?) -> ReadableLedgerExport,
    cancelRequested: () -> Boolean,
    isCurrentGeneration: (Generation) -> Boolean,
    onProgress: (exportedRows: Long, totalRows: Int) -> Unit,
    land: (ReadableLedgerExportResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result =
            try {
                // The cancellation/progress faces are CONSTRUCTOR parameters of the batch-a use
                // case; the platform factory wires its own sink bridge plus whatever this run
                // passes in (one concrete use case per run — no cross-run state). The listener
                // body hops onto [scope]'s dispatcher: the use case calls it on the export
                // worker, and the progress dispatch (a multi-field state write) must run on the
                // composition main dispatcher (decision 2 above).
                newExport(
                    ReadableExportCancellation { cancelRequested() },
                    ReadableLedgerExportProgressListener { exportedRows, totalRows ->
                        scope.launch { onProgress(exportedRows, totalRows) }
                    },
                ).export(request.ledgerId)
            } catch (failure: Throwable) {
                ReadableLedgerExportResult.Failed(ReadableLedgerExportFailure.WRITE_FAILED)
            }
        scope.launch {
            if (!isCurrentGeneration(generation)) return@launch
            land(result)
        }
    }
}

/**
 * P7-06 06.D (D-182; spec sections 3.1/3.2/6): the restore-preflight run/land pipeline, extracted
 * from the `P503App` composable so it is JVM-testable (the [runBackupExport] precedent). Its
 * load-bearing decisions are pinned by `P503RestoreHostPipelineTest`:
 *
 * 1. the preflight runs on [Dispatchers.Default] (off the UI thread; container-format spec
 *    section 4.8 — the KDF, streaming decryption and validation are the heaviest work in the app);
 * 2. the typed result hops back onto the composition's main dispatcher ([scope]'s context) before
 *    the landing (the P704C-SPEC-01/QUAL-02 serial-write rule);
 * 3. a result captured under a superseded generation is DISCARDED ([isCurrentGeneration]) — the
 *    preflight holds a whole-duration lease, so the generation can only change through a reopen
 *    that waited for it;
 * 4. a throwing preflight still lands a typed rejection instead of stranding the surface running
 *    (the runBackupExport decision): the preflight already converts every failure it can classify,
 *    so an escaped throw is reported as the generic typed read failure, never a fake success.
 */
internal fun runRestorePreflight(
    scope: CoroutineScope,
    generation: Generation,
    request: RestorePreflightRequest,
    preflight: (RestorePreflightRequest) -> RestorePreflightResult,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (RestorePreflightResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result =
            try {
                preflight(request)
            } catch (failure: Throwable) {
                RestorePreflightResult.Rejected(BackupPreflightRejection.P706_SOURCE_READ_FAILED)
            }
        scope.launch {
            if (!isCurrentGeneration(generation)) return@launch
            land(result)
        }
    }
}

/**
 * P7-06 06.D (D-182; spec sections 3.9/3.10/6): the confirm & switch run/land pipeline (the same
 * extraction discipline). Its decisions are the load-bearing ones for the frozen landing rule:
 *
 * 1. the confirm runs on [Dispatchers.Default] (the quiesce, staging and reopen must never touch
 *    the UI thread);
 * 2. the typed result hops back onto the composition's main dispatcher before the landing;
 * 3. the landing guard binds the result's OWN [BackupRestoreSwitchResult.landingGeneration] — the
 *    POST-reopen generation for Committed/RolledBack, and the POST-restoration generation for the
 *    abort results (Stale/Postponed/AbortedBeforePublish). A switch ADVANCES the generation, and
 *    so does the section 3.10 restoration reopen on every post-quiesce abort, so guarding against
 *    the pre-confirm capture would discard the success AND every abort, wedging the surface (F-1).
 *    A result whose owner generation is null (the fail-closed RecoveryRequired, or a restoration
 *    that ended in StartupError) is delivered UNGUARDED — there is no current generation to
 *    compare against and discarding it would strand the surface forever;
 * 4. [confirm]'s contract is to return typed results or RETHROW any escape from the guarded
 *    region — a CancellationException, an Error from the fail-loud ports, or an escaped
 *    RuntimeException (P2-1/F-7 broadened the catch to every Throwable) — after the NonCancellable
 *    repair has already restored the runtime. An escaped RuntimeException is NOT converted into a
 *    typed result: the fail-loud file-system port contract permits it, and the commonTest
 *    `anEscapedRuntimeExceptionAfterTheQuiesceRestoresTheRuntimeBeforePropagating` pins that it
 *    propagates. Most Throwables are converted to typed results INSIDE the guarded region; this is
 *    the last-resort net for one that is not.
 */
internal fun runRestoreConfirm(
    scope: CoroutineScope,
    token: RestorePreflightToken,
    confirm: suspend (RestorePreflightToken) -> BackupRestoreSwitchResult,
    isCurrentGeneration: (Generation) -> Boolean,
    land: (BackupRestoreSwitchResult) -> Unit,
) {
    scope.launch(Dispatchers.Default) {
        val result = confirm(token)
        scope.launch {
            val resultGeneration = result.landingGeneration
            // Null: the owner is fail-closed (no active generation to guard against) — land it,
            // or the session-terminal/recovery face could never be reached (F-1).
            if (resultGeneration != null && !isCurrentGeneration(resultGeneration)) return@launch
            land(result)
        }
    }
}

/** READ-failure copy: an inconsistent catalog is not a broken local database. */
internal fun readFailureMessage(readFailure: ReadFailureKind): String =
    when (readFailure) {
        ReadFailureKind.INCONSISTENT -> "账本目录与记账数据暂时不一致，请重试刷新。"
        ReadFailureKind.UNAVAILABLE -> "无法读取账本数据（本地数据库不可用）"
    }

/**
 * P7-03.D (F1; spec section 4.3, table 6.2a, C04): the retained monthly overview behind the
 * explicit read-failure banner. The month that was already on screen stays visible — month card,
 * month label, category region, trend and the display-ordered flow list of the retained tab —
 * and is never replaced by zeros or an empty month (R-Q06-4). Only the existing retry is live:
 * while the READ failure stands the reducer absorbs SelectMonth/SelectTransaction, so the same
 * regions are rendered without their interactive affordances rather than with dead ones. G2: the
 * banner copy follows the retained overview's own month-region state, so it never promises a
 * previously loaded month when the failed cycle had no successful payload (initial trigger (a)).
 */
@Composable
private fun P503RetainedOverviewFailureScreen(
    overview: P503AppState.OverviewEmpty,
    showMonthlyRegion: Boolean,
    resolvedCurrentMonth: YearMonth?,
    monthlyTrend: MonthlyTrend?,
    flowRows: FlowRowsView?,
    flowLoadFailed: Boolean = false,
    onRetryMonthlyFlow: (() -> Unit)? = null,
    summarizeActivity: SummarizeLedgerActivity,
    readFailure: ReadFailureKind = ReadFailureKind.UNAVAILABLE,
    onRetryRefresh: () -> Unit,
    // P8-06 batch 3 (D-362 1/2): the analysis position hoisted by [P503App]; the retained page and
    // the live page share it, so a drilldown round trip never moves the scroll.
    scrollState: ScrollState,
    // D-369 B: the cached display pair (authoritative snapshot + the catalog it was read with), so
    // the retained read-failure HOME row renders the same Android face as the live page. Both are
    // cache reads handed down by [P503App]; null is the honest 未加载 state.
    catalogSnapshot: CatalogSnapshotView? = null,
    ledgerCatalog: LedgerCatalog? = null,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
    ) {
        Text(
            // G2: the banner must not promise a loaded month when the retained overview has no
            // successful monthly payload (an initial trigger-(a) failure).
            if (readFailure == ReadFailureKind.INCONSISTENT) {
                readFailureMessage(readFailure)
            } else {
                retainedReadFailureBannerText(monthlyRegionState(overview.monthlyActivity, reloadRequired = false))
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            // C04 (spec section 6.4; the P503ResultScreen failure-banner precedent): the read
            // failure is announced to TalkBack instead of silently replacing the retained month.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onRetryRefresh) {
            Text("重试")
        }
        Spacer(Modifier.height(8.dp))
        // P8-00 shell (D-301): the import surface is the drawer-only route; the honest note
        // replaces a dead review form while the READ failure stands (the retained list would
        // read as current even though interactions are absorbed). The HOME row renders it
        // below the overview so the drawer entry stays reachable in spirit while failed.
        if (overview.importSurface) {
            Text("导入审核需在读取恢复后使用。", style = MaterialTheme.typography.bodyMedium)
        }
        when (overview.selectedTab) {
            P503Tab.HOME ->
                P503OverviewScreen(
                    state = overview.state,
                    showMonthlyRegion = showMonthlyRegion,
                    selectedMonth = overview.selectedMonth,
                    resolvedCurrentMonth = resolvedCurrentMonth,
                    // Empty domain: the steppers stay disabled (SelectMonth is absorbed here).
                    selectableMonths = emptyList(),
                    monthlyActivity = overview.monthlyActivity,
                    flowRows = flowRows,
                    flowLoadFailed = flowLoadFailed,
                    onRetryMonthlyFlow = onRetryMonthlyFlow,
                    onSelectTransaction = {},
                    onSelectMonth = {},
                    interactionsEnabled = false,
                    // D-369 B: the retained read-failure page renders the same Android row, so it
                    // takes this function's own pair parameters (handed down by P503App's cached
                    // display pair; a null pair is the honest 未加载 state, never the legacy
                    // enum/UTC line).
                    catalogSnapshot = catalogSnapshot,
                    ledgerCatalog = ledgerCatalog,
                )
            P503Tab.ANALYSIS ->
                P503AnalysisScreen(
                    state = overview.state,
                    summarizeActivity = summarizeActivity,
                    showMonthlyRegion = showMonthlyRegion,
                    selectedMonth = overview.selectedMonth,
                    resolvedCurrentMonth = resolvedCurrentMonth,
                    selectableMonths = emptyList(),
                    monthlyActivity = overview.monthlyActivity,
                    trend = monthlyTrend,
                    onSelectMonth = {},
                    onAnalysisMonthShift = {},
                    interactionsEnabled = false,
                    scrollState = scrollState,
                )
            // The management surface is command-driven and has no transition while the READ
            // failure stands; keep an honest note instead of a dead management form.
            P503Tab.ACCOUNTS ->
                Text("账户管理需在读取恢复后使用。", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun P503InfrastructureReadScreen(
    readFailure: ReadFailureKind,
    onRetryRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            readFailureMessage(readFailure),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetryRefresh) {
            Text("重试")
        }
    }
}

@Composable
private fun P503InfrastructureSubmissionScreen(
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "提交失败（本地数据库不可用），可重试或返回修改。",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel) {
                Text("返回修改")
            }
            Button(onClick = onRetry) {
                Text("重试提交")
            }
        }
    }
}

/**
 * P7-07 07.D: one resolved budget commit plan, built at the explicit confirm (the host-side
 * analogue of the correction flow's built request) and executed off the UI thread. The 07.B
 * commit mints its own request id, so no id travels here (see the ConfirmBudgetLimit event note).
 */
private data class BudgetCommitPlan(
    val scope: BudgetScope,
    val month: YearMonth,
    val limitMinorUnits: Long?,
    val expectedRevision: Long,
    val close: Boolean,
)

/**
 * D-372 batch 4: the ONE read composition of a transaction detail. The host keeps it in a single
 * function because a SECOND copy is how the detail and its optional blocks drift apart:
 * - the detail payload itself (the only required read);
 * - the read-only annotation history and version history (unavailable → `null` → no block);
 * - for the HOME entry ONLY, the READ-ONLY route-replacement preview and — only when that preview
 *   offers the transfer shape — the owned/real/active ASSET projection it may offer as the other
 *   leg. A secondary read-only detail passes `false` and performs NONE of these reads.
 *
 * `null` means the required detail read is not wired at all; every other optional block is
 * nullable on its own. The whole composition runs inside the caller's operation lease.
 */
private fun readTransactionDetail(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
    includeRouteReplacementPreview: Boolean,
): TransactionDetailRead? {
    val detail = facade.queryTransactionDetail?.query(transactionId) ?: return null
    val preview =
        if (includeRouteReplacementPreview && detail is TransactionDetailResult.Success) {
            facade.importRouteReplacementPreview?.preview(facade.ledgerId, transactionId)?.availablePreview()
        } else {
            null
        }
    return TransactionDetailRead(
        detail = detail,
        annotationHistory = facade.transactionAnnotationHistory(transactionId),
        versionHistory = facade.queryTransactionVersionHistory?.query(transactionId),
        routeReplacementPreview = preview,
        // D-372 batch 4 (review): the HOME detail read never queries the transfer target catalog —
        // the options are read only when the user explicitly opens the transfer surface, so the
        // detail open stays one bounded preview read.
        routeReplacementTargetOptions = RouteReplacementTargetOptions.Unavailable,
    )
}

/**
 * D-372 batch 4: the preview of ONE ledger transaction, read on the caller's lease. The transfer
 * target options are deliberately NOT read here (they are fetched on the explicit surface open, see
 * [requestRouteReplacementTargetOptions]).
 */
private fun readRouteReplacementPreview(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
): ImportRouteReplacementPreview? = facade.importRouteReplacementPreview?.preview(facade.ledgerId, transactionId)?.availablePreview()

/**
 * D-372 batch 4: the owned/real/active ASSET projection the transfer shape may offer.
 *
 * The reviewer's availability rule is applied here in ONE place: an UNWIRED facade, a provider that
 * answers `null` (missing catalog authority) and a throwing read are all
 * [RouteReplacementTargetOptions.Unavailable]; only a really produced projection becomes
 * `Loaded(...)`, even when its account list is empty (a genuinely empty directory).
 */
private fun readRouteReplacementTargetOptions(facade: P503LedgerFacade): RouteReplacementTargetOptions =
    routeReplacementTargetOptionsFrom(
        wired = facade.transferOptionsWired,
        query = { facade.transferOptionsProvider.queryOptionsOrNull() },
    )

/** D-372 batch 4: the complete payload of one transaction-detail read (see [readTransactionDetail]). */
private data class TransactionDetailRead(
    val detail: TransactionDetailResult,
    val annotationHistory: List<com.unifiedledger.application.TransactionAnnotationHistoryEntry>?,
    val versionHistory: com.unifiedledger.application.TransactionVersionHistoryResult?,
    val routeReplacementPreview: ImportRouteReplacementPreview?,
    val routeReplacementTargetOptions: RouteReplacementTargetOptions,
)

// -------------------------------------------------------------------------------------------
// P7-08 08.D (P708-A07): the JVM-assertable seams of the formal-write landing hops. The
// `@Composable` `P503App` cannot be exercised by a plain JVM test (the P7-03/P7-04/D-156
// precedent), so each production landing hop delegates to one of these functions and the
// coordinator tests pin the branch directly. The P503App -> seam hop itself remains uncovered:
// no Compose harness exists for `P503App`, and `app-ui` has an Android target, so `commonTest`
// cannot source-scan it (the same registered disclosure as `refreshAfterP705Commit`).
//
// P8-02 i2a retired the ONE production arm these hooks carried (the tag/merchant filter re-request
// that followed a formal-surface change, D7-3). The `arm` callback is GONE, not defaulted, so a
// test can no longer keep a callback the product never supplies green; only the authoritative
// refresh branch remains. The historical `...AndArm...` names are kept as the seam identities.
// -------------------------------------------------------------------------------------------

/**
 * The correction commit's landing: a determinate success ([CorrectTransactionVersionResult.Created]/
 * [CorrectTransactionVersionResult.NoChange]) fires the authoritative refresh exactly once; every
 * other outcome refreshes nothing.
 */
internal fun refreshAndArmAfterP705CommitLanding(
    result: CorrectTransactionVersionResult,
    coordinator: P503HostCoordinator,
) {
    refreshAfterP705Commit(result, coordinator)
}

/**
 * The void/restore commit's landing — the merged result family's shared seam (the two host call
 * sites cannot diverge, the `refreshAfterP705Commit` discipline).
 */
internal fun refreshAndArmAfterVoidRestoreCommit(
    result: VoidTransactionResult,
    coordinator: P503HostCoordinator,
) {
    refreshAfterP705Commit(result, coordinator)
}

/**
 * The annotation edit's landing: accepted/no-change record the new revision through the effective
 * refresh; a rejection/stale/conflict refreshes nothing.
 */
internal fun refreshAndArmAfterAnnotationEdit(
    outcome: TransactionAnnotationEditOutcome,
    coordinator: P503HostCoordinator,
) {
    if (outcome is TransactionAnnotationEditOutcome.Accepted || outcome is TransactionAnnotationEditOutcome.NoChange) {
        coordinator.onP705EffectiveSurfaceChanged()
    }
}

/**
 * The completed import batch confirmation's landing: the SAME all-terminal gate
 * ([shouldArmImportBatchConfirmed]) fires the coordinator's batch-confirmed hook exactly once per
 * run; a landing without the all-terminal state does nothing. P8-06 batch b (D-343 section 3.7): the
 * report leg of that hook is gated one step further by [p806ImportBatchHasDeterminateWrite], so a
 * terminal run that only rejected/skipped items fences no report payload and owes no re-read.
 */
internal fun armAfterImportBatchConfirmation(
    landedState: P503AppState,
    coordinator: P503HostCoordinator,
) {
    if (shouldArmImportBatchConfirmed(landedState)) {
        coordinator.onImportBatchConfirmed(reportWrite = p806ImportBatchHasDeterminateWrite(landedState))
    }
}

/**
 * D-S3-2 (spec §9.14/§10.4; task book §0): the HIG entry sheet's parent view.
 *
 * The slot is the composition root's job because only the root holds the flow's carried overview
 * snapshot — the sheet host renders it scaled and dimmed behind the scrim, and the existing
 * `P503OverviewScreen` is what paints it for this batch (the next batch swaps the slot for the HIG
 * home). The parent is composed once per host lifetime, so closing the sheet restores its position and
 * scroll through the existing mechanism rather than a re-read (G7), and it takes no pointer input:
 * interactions are disabled because the sheet's scrim is the hit barrier.
 *
 * A `null` snapshot yields no parent at all — an entry flow entered without a carried overview (every
 * test construction) therefore renders no invented surface behind the sheet.
 */
private fun higEntryParentView(snapshot: com.unifiedledger.application.LedgerCurrentState?): (@Composable () -> Unit)? {
    if (snapshot == null) return null
    return {
        P503OverviewScreen(state = snapshot, interactionsEnabled = false)
    }
}

/**
 * D-375 第 9 条: the read-only page a bottom sheet is drawn over. Every sheet surface carries the
 * {@link P503AppState.OverviewEmpty} it was opened from, so the parent is the SAME projection the home
 * body renders — no invented page, and no second read.
 */
@Composable
private fun miuixSheetParent(
    overview: P503AppState.OverviewEmpty,
    tagMerchantAuthority: TagMerchantAuthority?,
) {
    // 按来源 Tab 选父视图：账户 Tab 垫管理页，其余垫首页投影。分析 Tab 的月度载荷没有随状态
    // 携带，只能退回首页投影（规格 §8.2 残余）。
    when (overview.selectedTab) {
        P503Tab.ACCOUNTS ->
            P503CatalogManagementScreen(
                state = overview,
                onEvent = {},
                onSubmit = {},
                tagMerchantAuthority = tagMerchantAuthority,
            )
        else -> P503OverviewScreen(state = overview.state, interactionsEnabled = false)
    }
}

/**
 * D-376 batch 2: the bounded session read behind the preview prefill. The host pages the existing
 * session-scoped review read (the same one the list uses) and concatenates the pages; a failed
 * page stops the walk instead of fabricating rows.
 */
private fun readImportSessionRows(
    facade: P503LedgerFacade,
    ledgerId: LedgerId,
    inputRef: String,
): List<ImportReviewRow> {
    val query = facade.queryImportReviewRows ?: return emptyList()
    val rows = mutableListOf<ImportReviewRow>()
    var cursor: String? = null
    while (true) {
        when (val page = query.querySessionPage(ledgerId, inputRef, IMPORT_REVIEW_PAGE_SIZE, cursor)) {
            is ImportReviewRowsPageResult.Page -> {
                rows += page.rows
                cursor = page.nextAfterCandidateId
                if (cursor == null) break
            }

            ImportReviewRowsPageResult.Unavailable -> break
        }
    }
    return rows
}

internal sealed interface ImportInlineDraftSaveResult {
    data class Saved(
        val revision: Long,
    ) : ImportInlineDraftSaveResult

    data class Invalid(
        val message: String,
    ) : ImportInlineDraftSaveResult

    data object Failed : ImportInlineDraftSaveResult
}

/**
 * m-01: the HIG inline draft lease wrapper. CancellationException must propagate rather than be
 * swallowed as a generic save failure.
 */
internal suspend fun <T> runImportDraftLeaseSafely(block: suspend () -> T): T? =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

internal suspend fun saveHigInlineImportCategoryDraft(
    ledger: LedgerLeaseScope,
    row: ImportReviewRow,
    candidateId: ImportCandidateId,
    draft: ImportDecisionDraft,
    expectedRevision: Long?,
    importDraftSaveMutex: Mutex,
): ImportInlineDraftSaveResult? =
    importDraftSaveMutex.withLock {
        // m-01: CancellationException from the precision lookup must propagate; never swallow it
        // in a catch-all around the lease.
        runImportDraftLeaseSafely {
            when (
                val leased =
                    ledger.leased { facade, _ ->
                        val currency = importDraftCurrencyForRow(row)
                        when (val plan = legacyImportDraftSavePlan(facade, row, draft, ledger.parseAmount, currency)) {
                            is ImportLegacyDraftSavePlan.Invalid -> ImportInlineDraftSaveResult.Invalid(plan.message)
                            ImportLegacyDraftSavePlan.Skipped -> ImportInlineDraftSaveResult.Failed
                            is ImportLegacyDraftSavePlan.Ready -> {
                                val saved =
                                    facade.importDecisionDraft?.save(
                                        ledgerId = ledger.ledgerId,
                                        candidateId = candidateId,
                                        input = plan.input,
                                        expectedRevision = expectedRevision,
                                        updatedAt = ledger.ledgerClock.now().toString(),
                                    )
                                if (saved is com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved) {
                                    ImportInlineDraftSaveResult.Saved(saved.revision)
                                } else {
                                    ImportInlineDraftSaveResult.Failed
                                }
                            }
                        }
                    }
            ) {
                is LeaseOutcome.Completed -> leased.value
                LeaseOutcome.NotReady -> ImportInlineDraftSaveResult.Failed
            }
        }
    }

internal fun legacyImportDraftSavePlan(
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit?,
): ImportLegacyDraftSavePlan {
    val mixedPrecision =
        if (row.candidateKind == "mixed_payment") {
            importDraftMixedTargetPrecision(snapshot, catalog, form.assetAccountId, form.creditLiabilityAccountId)
        } else {
            null
        }
    return planLegacyImportDecisionDraftSave(row, form, parseAmount, currency, mixedPrecision)
}

internal fun legacyImportDraftSavePlan(
    facade: P503LedgerFacade,
    row: ImportReviewRow,
    form: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit?,
): ImportLegacyDraftSavePlan {
    val mixedPrecision =
        if (row.candidateKind == "mixed_payment") {
            importDraftMixedPrecisionFromFacade(facade, form.assetAccountId, form.creditLiabilityAccountId)
        } else {
            null
        }
    return planLegacyImportDecisionDraftSave(row, form, parseAmount, currency, mixedPrecision)
}

private fun restoreDetailDraftForRow(
    facade: P503LedgerFacade,
    row: ImportReviewRow,
    input: ImportDecisionDraftInput,
    revision: Long,
): ImportRestoredDraft? {
    val mixedPrecision =
        if (row.candidateKind == "mixed_payment") {
            importDraftMixedPrecisionFromFacade(facade, input.assetAccountId, input.creditLiabilityAccountId)
        } else {
            null
        }
    val form = restoreImportDecisionDraftForm(row, input, mixedPrecision) ?: return null
    return ImportRestoredDraft(form = form, revision = revision)
}

internal fun importDraftMixedPrecisionFromFacade(
    facade: P503LedgerFacade,
    assetAccountId: AccountId?,
    creditLiabilityAccountId: AccountId?,
): Int? {
    if (assetAccountId == null) return null
    val snapshot =
        try {
            facade.catalogSnapshot()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    val catalog =
        try {
            facade.currentAuthoritativeCatalog()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    return importDraftMixedTargetPrecision(snapshot, catalog, assetAccountId, creditLiabilityAccountId)
}

/** The prefill + the display pair read in the SAME lease after the fallback-driven catalog refresh. */
private data class ImportPreviewPrefillRead(
    val drafts: Map<ImportCandidateId, ImportDecisionDraft>?,
    val catalogPair: CatalogDisplayPair?,
)

/** One lease-scoped read of the catalog display pair; a failed half stays null (the pair rule). */
private fun readCatalogDisplayPair(facade: P503LedgerFacade): CatalogDisplayPair {
    val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
    val catalog = if (snapshot == null) null else runCatching { facade.currentAuthoritativeCatalog() }.getOrNull()
    return CatalogDisplayPair(snapshot, catalog)
}

/** Installs one display pair on the main dispatcher; an incomplete pair keeps the previous halves. */
private fun installCatalogDisplayPair(
    cachedSnapshot: MutableState<CatalogSnapshotView?>,
    cachedCatalog: MutableState<LedgerCatalog?>,
    loadFailure: MutableState<String?>,
    fresh: CatalogDisplayPair,
) {
    val landed = landCatalogDisplayPair(cachedSnapshot.value, cachedCatalog.value, fresh)
    cachedSnapshot.value = landed.snapshot
    cachedCatalog.value = landed.catalog
    if (landed.snapshot != null) loadFailure.value = null
}

/**
 * The authoritative current-state read with ONE bounded catalog-repair retry: an [InvalidState]
 * means the session's catalog authority no longer matches the ledger rows (for example a
 * fallback-created posting account) — reload the authority and query once more. [Unavailable] is a
 * real read failure and never triggers the catalog reload.
 */
internal fun queryCurrentStateWithCatalogRepair(
    query: () -> LedgerCurrentStateResult,
    refreshCatalog: () -> Unit,
): LedgerCurrentStateResult? {
    val first = runCatching { query() }.getOrNull() ?: return null
    if (first !is LedgerCurrentStateResult.InvalidState) return first
    runCatching { refreshCatalog() }
    return runCatching { query() }.getOrNull()
}

/**
 * D-376 batch 2: the one computational body of the prefill, run inside the caller's lease.
 *
 * Every read is bounded (one session read per owner). The fallback categories are ensured lazily
 * from the pure need projection BEFORE the final projection, so a preview never creates a fallback
 * it will not use, and a reused existing fallback costs zero writes.
 */
private fun computeImportSessionPreviewPrefill(
    facade: P503LedgerFacade,
    ledgerId: LedgerId,
    inputRef: String,
    formatId: String,
    existingDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    userEditedDraftCandidateIds: Set<ImportCandidateId>,
): Map<ImportCandidateId, ImportDecisionDraft>? {
    val prefillRead = facade.importSessionPrefillRead ?: return null
    val accountLinkRead = facade.importAccountLinkRead ?: return null
    val merchantMemory = facade.importMerchantMemory ?: return null
    val fallbackPort = facade.importFallbackCategory ?: return null
    val rows = readImportSessionRows(facade, ledgerId, inputRef)
    val savedDrafts =
        restoreImportDecisionDrafts(
            rows = rows,
            savedDrafts = prefillRead.loadSessionDecisionDrafts(ledgerId, inputRef),
        ) { row, input ->
            if (row.candidateKind == "mixed_payment") {
                importDraftMixedPrecisionFromFacade(
                    facade = facade,
                    assetAccountId = input.assetAccountId,
                    creditLiabilityAccountId = input.creditLiabilityAccountId,
                )
            } else {
                null
            }
        }
    val accountMappings = LinkedHashMap<String, AccountId>()
    accountMappings.putAll(accountLinkRead.loadAccountMappings(ledgerId, formatId))
    accountLinkRead.loadSessionAccountLinks(ledgerId, inputRef).forEach { link ->
        val mappedAccountId = link.mappedAccountId ?: return@forEach
        accountMappings[link.accountLinkKey] = mappedAccountId
    }
    val merchantCategories = merchantMemory.loadMerchantCategories(ledgerId, formatId)
    val legacyMappings = prefillRead.loadAllImportMappings(ledgerId)
    val catalog = facade.currentAuthoritativeCatalog()
    val expenseOptions =
        QueryManualExpenseOptions(ledgerId, catalog)
            .queryOptions()
    val incomeOptions =
        QueryManualIncomeOptions(ledgerId, catalog)
            .queryOptions()
    val allowedAssetAccounts = expenseOptions.paymentAccounts.map { it.accountId }.toSet()
    val allowedExpenseCategories = expenseOptions.expenseCategories.map { it.categoryId }.toSet()
    val allowedIncomeCategories = incomeOptions.incomeCategories.map { it.categoryId }.toSet()
    // N-2: only the FEW unrouted generic-refund rows need a detail read to tell a deterministic
    // linked refund from an unlinked fallback. Non-refund rows add ZERO queries, and a failed or
    // unreadable detail simply stays out of the linked set (the conservative fallback path).
    val linkedRefundCandidateIds =
        buildSet {
            for (row in rows) {
                if (row.route == null && importRowIsRefundFallbackCandidate(row)) {
                    val detailResult = facade.queryImportCandidateDetail?.query(ledgerId, row.candidateId)
                    val routing = (detailResult as? ImportCandidateDetailResult.Found)?.detail?.refundRouting
                    if (routing is ImportRefundRouting.Linked) {
                        add(row.candidateId)
                    }
                }
            }
        }
    val needs =
        requiredImportFallbackNeeds(
            rows = rows,
            existingDrafts = existingDrafts,
            userEditedDraftCandidateIds = userEditedDraftCandidateIds,
            savedDrafts = savedDrafts,
            merchantCategoriesByKey = merchantCategories,
            legacyMappings = legacyMappings,
            allowedExpenseCategories = allowedExpenseCategories,
            allowedIncomeCategories = allowedIncomeCategories,
            linkedRefundCandidateIds = linkedRefundCandidateIds,
        )
    val standardFallbacks =
        fallbackPort.ensureStandardFallbacks(
            ledgerId = ledgerId,
            needExpenseOther = needs.expenseOther,
            needIncomeOther = needs.incomeOther,
            needRedPacketExpense = needs.redPacketExpense,
            needRedPacketIncome = needs.redPacketIncome,
        )
    val fallbackCategories =
        if (needs.transferFeeExpense && standardFallbacks.transferFeeExpenseCategoryId == null) {
            val feeCategoryId =
                fallbackPort.ensureFallbackCategory(
                    ledgerId = ledgerId,
                    kind = CategoryKind.EXPENSE,
                    name = IMPORT_FALLBACK_FEE_CATEGORY_NAME,
                )
            if (feeCategoryId != null) {
                standardFallbacks.copy(transferFeeExpenseCategoryId = feeCategoryId)
            } else {
                standardFallbacks
            }
        } else {
            standardFallbacks
        }
    // 根因修复：fallback 分类会创建新的记账账户，但 session 的目录权威不会自动刷新；
    // 不刷新会让批次完成后的 queryCurrentState 因未知账户返回 InvalidState。必须在同一个
    // lease 内刷新，后续的 options/queryCurrentState 才会看到新分类及其记账账户。
    facade.refreshCatalog()
    // The lazy creator may have just created a fallback; a creation goes through the store, not
    // the session's cached catalog, so extend the allowed sets with exactly the ids it returned.
    // They satisfy the same active-leaf/posting-account rule the option projection enforces.
    val allowedExpenseAfterFallback =
        allowedExpenseCategories +
            listOfNotNull(
                fallbackCategories.otherExpenseCategoryId,
                fallbackCategories.wechatRedPacketExpenseCategoryId,
                fallbackCategories.transferFeeExpenseCategoryId,
            )
    val allowedIncomeAfterFallback =
        allowedIncomeCategories +
            listOfNotNull(
                fallbackCategories.otherIncomeCategoryId,
                fallbackCategories.wechatRedPacketIncomeCategoryId,
            )
    return prefillImportReviewDrafts(
        rows = rows,
        existingDrafts = existingDrafts,
        userEditedDraftCandidateIds = userEditedDraftCandidateIds,
        savedDrafts = savedDrafts,
        accountMappingsByKey = accountMappings,
        merchantCategoriesByKey = merchantCategories,
        legacyMappings = legacyMappings,
        fallbackCategories = fallbackCategories,
        allowedAssetAccounts = allowedAssetAccounts,
        allowedExpenseCategories = allowedExpenseAfterFallback,
        allowedIncomeCategories = allowedIncomeAfterFallback,
        linkedRefundCandidateIds = linkedRefundCandidateIds,
    )
}

/**
 * D-376 batch 2: one item's route PRE-APPEND inside the dispatch run's operation lease.
 *
 * The host passes the run's own facade, so the append and the immediately following confirm bind
 * to the same graph generation. The refund verdict comes from a fresh detail read (never from a
 * guessed shape): a linked relation names `REFUND_RECEIPT` with the inherited category, an
 * unlinked one names the explicit `REFUND_FALLBACK_INCOME`, and a blocked/unread one returns a
 * typed skip — no downgrade. Missing-leg and incomplete ordinary rows become the direction's
 * ordinary kind with the existing repair review flag.
 *
 * The returned [ImportBatchRoutePreAppendOutcome.Ready] snapshot is the ONLY decision the confirm
 * is built from; a successful append followed by a rejected/skipped/unknown confirm is never
 * reported as confirmed.
 */
private fun preAppendImportBatchRoute(
    facade: P503LedgerFacade,
    ledgerId: LedgerId,
    item: ImportBatchItem,
    row: ImportReviewRow,
    draft: ImportDecisionDraft,
    createdAt: String,
): ImportBatchRoutePreAppendOutcome {
    if (!importBatchNeedsRoutePreAppend(row)) return ImportBatchRoutePreAppendOutcome.NotNeeded
    val requestId =
        item.routeRequestId
            ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
    val replace =
        facade.replaceImportCandidateRoute
            ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
    val isRefund = importRowIsRefundFallbackCandidate(row)
    val routing =
        if (isRefund) {
            (facade.queryImportCandidateDetail?.query(ledgerId, item.candidateId) as? ImportCandidateDetailResult.Found)
                ?.detail
                ?.refundRouting
        } else {
            null
        }
    val fundingAccountId = draft.fundingAccountId
    val kind: ImportRouteKind
    val categoryId: CategoryId?
    val originalTransactionId: TransactionId?
    val inheritedCategoryId: String?
    when {
        isRefund -> {
            when (routing) {
                is ImportRefundRouting.Linked -> {
                    kind = ImportRouteKind.REFUND_RECEIPT
                    categoryId = null
                    originalTransactionId = TransactionId(routing.originalTransactionId)
                    inheritedCategoryId = routing.categoryId
                }

                is ImportRefundRouting.Unlinked -> {
                    kind = ImportRouteKind.REFUND_FALLBACK_INCOME
                    categoryId =
                        draft.categoryId
                            ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
                    originalTransactionId = null
                    inheritedCategoryId = null
                }

                is ImportRefundRouting.Blocked,
                null,
                -> return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
            }
        }

        else -> {
            kind =
                if (row.directionToken == "out") {
                    ImportRouteKind.ORDINARY_EXPENSE
                } else {
                    ImportRouteKind.ORDINARY_INCOME
                }
            categoryId =
                draft.categoryId
                    ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
            originalTransactionId = null
            inheritedCategoryId = null
        }
    }
    if (fundingAccountId == null) {
        return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
    }
    val reviewFlags = importRouteRepairReviewFlags(row, routing)
    val request =
        ImportRouteRevisionRequest(
            identity = ImportRequestIdentity(ledgerId, requestId),
            candidateId = item.candidateId,
            expectedContentHash = item.expectedContentHash ?: row.contentHash,
            routeKind = kind,
            categoryId = categoryId,
            fundingAccountId = fundingAccountId,
            originalTransactionId = originalTransactionId,
            reviewFlags = reviewFlags,
            // A first revision was authorized against no route; the store CASes this inside the
            // claim transaction, so a concurrent writer fails typed instead of stacking a revision.
            expectedLatestSequence = item.route?.sequence ?: 0,
            createdAt = createdAt,
        )
    val result =
        try {
            replace.execute(request)
        } catch (failure: Exception) {
            // The append's hand-over lost its verdict: the item stays Unknown and the loop pauses.
            return ImportBatchRoutePreAppendOutcome.Unknown
        }
    return when (result) {
        is ImportRouteRevisionResult.Accepted ->
            ImportBatchRoutePreAppendOutcome.Ready(
                ImportBatchRouteSnapshot(
                    sequence = result.sequence,
                    kind = kind,
                    categoryId = categoryId,
                    fundingAccountId = fundingAccountId,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = reviewFlags,
                    originalTransactionId = originalTransactionId?.value,
                    inheritedCategoryId = inheritedCategoryId,
                ),
            )

        is ImportRouteRevisionResult.NoChange ->
            ImportBatchRoutePreAppendOutcome.Ready(
                ImportBatchRouteSnapshot(
                    sequence = result.sequence,
                    kind = kind,
                    categoryId = categoryId,
                    fundingAccountId = fundingAccountId,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = reviewFlags,
                    originalTransactionId = originalTransactionId?.value,
                    inheritedCategoryId = inheritedCategoryId,
                ),
            )

        is ImportRouteRevisionResult.Rejected ->
            ImportBatchRoutePreAppendOutcome.Rejected(result.diagnostic.code)
    }
}

/**
 * The background catalog load's whole body. Extracted out of `P503AppContent` (bytecode-size
 * pressure on the composition lambda): single-flight admission, the bounded `NotReady` retry, the
 * five wiring probes, and the main-thread landing hop. Every state access goes through the passed
 * [MutableState] objects, so behavior is identical to the former delegated properties.
 */
private fun launchCatalogSnapshotLoad(
    scope: CoroutineScope,
    ledger: LedgerLeaseScope,
    coordinator: P503CatalogSnapshotLoadCoordinator,
    cachedSnapshot: MutableState<CatalogSnapshotView?>,
    cachedCatalog: MutableState<LedgerCatalog?>,
    loadFailure: MutableState<String?>,
    tagMerchantSelection: MutableState<TagMerchantSelectionOptions?>,
    annotationEditWired: MutableState<Boolean>,
    tagMerchantAuthority: MutableState<TagMerchantAuthority?>,
    tagMerchantCatalogWired: MutableState<Boolean>,
    merchantAccumulationWired: MutableState<Boolean>,
    browseWired: MutableState<Boolean>,
) {
    coordinator.startLoadOnce {
        // D-203 startup trace: the catalog snapshot read window begins (background).
        StartupTrace.emit("read.catalogSnapshot begin")
        scope.launch(Dispatchers.Default) {
            // The landing hop owns the slot release on every normal/refused/exception outcome;
            // these flags guarantee the slot is also released when cancellation (or an
            // unexpected throw) leaves before that hop exists. `loadInFlight` is @Volatile.
            var handedOff = false
            try {
                // D-215 reuse: a transient `LeaseOutcome.NotReady` is re-attempted under the
                // shared bounded policy. Only the main display-pair read retries; the wiring
                // probes below stay single-shot (their absence is not fatal).
                var attemptsMade = 0
                var outcome: LeaseOutcome<CatalogSnapshotLoadRead> = LeaseOutcome.NotReady
                while (true) {
                    attemptsMade += 1
                    outcome =
                        ledger.leased { facade, _ ->
                            // D-369 B: the snapshot and the catalog it belongs to are ONE leased
                            // read, so the display pair can never mix two catalog versions.
                            var snapshot: CatalogSnapshotView? = null
                            var catalog: LedgerCatalog? = null
                            var failure: String? = null
                            try {
                                snapshot = facade.catalogSnapshot()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                // Never a silent `.getOrNull()`: the banner and the startup trace
                                // both carry the exception's simple class name.
                                failure = catalogSnapshotReadErrorReason(e)
                            }
                            if (failure == null) {
                                if (snapshot == null) {
                                    failure = CATALOG_LOAD_REASON_SNAPSHOT_NULL
                                } else {
                                    try {
                                        // currentAuthoritativeCatalog() is declared non-null on
                                        // the facade; a throw is the failure shape.
                                        catalog = facade.currentAuthoritativeCatalog()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Throwable) {
                                        failure = catalogReadErrorReason(e)
                                    }
                                }
                            }
                            CatalogSnapshotLoadRead(snapshot, catalog, failure)
                        }
                    if (outcome is LeaseOutcome.Completed) break
                    if (!catalogLoadShouldRetryNotReady(attemptsMade)) break
                    delay(InitialReadLeaseRetry.RETRY_DELAY_MS)
                }
                // P7-08 08.B-2: the selectable tag/merchant projection loads in the SAME leased
                // read as the catalog snapshot (one lease, one trigger).
                val selectionOutcome =
                    ledger.leased { facade, _ -> runCatching { facade.tagMerchantSelectionOptions() }.getOrNull() }
                val annotationWiredOutcome =
                    ledger.leased { facade, _ -> facade.updateTransactionAnnotation != null && facade.annotationRequestIdSource != null && facade.transactionAnnotationReader != null }
                // P7-08 08.C: one lease covers the authority load and the catalog-management probe.
                val tagMerchantOutcome =
                    ledger.leased { facade, _ ->
                        Pair(
                            runCatching { facade.tagMerchantCatalogReader?.invoke()?.load(facade.ledgerId) }.getOrNull(),
                            facade.executeTagMerchantCommand != null,
                        )
                    }
                // S4-5b (spec §12.3; D-S4-5b-5): the merchant-accumulation wiring probe.
                val merchantAccumulationWiredOutcome =
                    ledger.leased { facade, _ ->
                        facade.queryMerchantAccumulation != null && facade.tagMerchantCatalogReader != null
                    }
                // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-1): the browse-page wiring probe.
                val browseWiredOutcome =
                    ledger.leased { facade, _ ->
                        facade.tagMerchantCatalogReader != null
                    }
                scope.launch {
                    when (outcome) {
                        is LeaseOutcome.Completed ->
                            if (ledger.isCurrentGeneration(outcome.generation)) {
                                // D-369 B: an incomplete fresh pair keeps BOTH current halves.
                                val landed =
                                    landCatalogDisplayPair(
                                        cachedSnapshot.value,
                                        cachedCatalog.value,
                                        CatalogDisplayPair(outcome.value.snapshot, outcome.value.catalog),
                                    )
                                cachedSnapshot.value =
                                    coordinator.loadCompleted(
                                        cachedSnapshot.value,
                                        landed.snapshot,
                                    )
                                cachedCatalog.value = landed.catalog
                                val failure = outcome.value.failureReason
                                if (failure == null) {
                                    loadFailure.value = null
                                    // D-203 startup trace: the snapshot read landed.
                                    StartupTrace.emit("read.catalogSnapshot end kind=completed")
                                } else {
                                    // Only the first-ever load has no snapshot to protect.
                                    if (cachedSnapshot.value == null) loadFailure.value = failure
                                    StartupTrace.emit("read.catalogSnapshot end kind=failed reason=$failure")
                                }
                            } else {
                                // Stale generation (P706-A07): release the slot only.
                                coordinator.loadCompleted(cachedSnapshot.value, null)
                                StartupTrace.emit("read.catalogSnapshot end kind=stale")
                            }
                        LeaseOutcome.NotReady -> {
                            coordinator.loadCompleted(cachedSnapshot.value, null)
                            if (cachedSnapshot.value == null) loadFailure.value = CATALOG_LOAD_REASON_NOT_READY
                            StartupTrace.emit("read.catalogSnapshot end kind=notReady")
                        }
                    }
                    (selectionOutcome as? LeaseOutcome.Completed)
                        ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                        ?.let { if (it.value != null) tagMerchantSelection.value = it.value }
                    (annotationWiredOutcome as? LeaseOutcome.Completed)
                        ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                        ?.let { annotationEditWired.value = it.value }
                    (tagMerchantOutcome as? LeaseOutcome.Completed)
                        ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                        ?.value
                        ?.let { (authority, catalogWired) ->
                            // A null authority keeps the previous value standing.
                            if (authority != null) tagMerchantAuthority.value = authority
                            tagMerchantCatalogWired.value = catalogWired
                        }
                    (merchantAccumulationWiredOutcome as? LeaseOutcome.Completed)
                        ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                        ?.let { merchantAccumulationWired.value = it.value }
                    (browseWiredOutcome as? LeaseOutcome.Completed)
                        ?.takeIf { ledger.isCurrentGeneration(it.generation) }
                        ?.let { browseWired.value = it.value }
                }
                handedOff = true
            } catch (e: CancellationException) {
                // Cancellation is never data: release the slot in `finally`, then rethrow.
                throw e
            } catch (e: Throwable) {
                // An unexpected throw still gets a diagnosed landing instead of a stuck slot.
                val reason = catalogLoadErrorReason(e)
                scope.launch {
                    coordinator.loadCompleted(cachedSnapshot.value, null)
                    if (cachedSnapshot.value == null) loadFailure.value = reason
                    StartupTrace.emit("read.catalogSnapshot end kind=failed reason=$reason")
                }
                handedOff = true
            } finally {
                if (!handedOff) {
                    // Cancelled before the landing hop existed: release the @Volatile slot.
                    coordinator.loadCompleted(null, null)
                }
            }
        }
    }
}

/** The catalog-command success/read-back path (R1/N1), extracted out of the composition lambda. */
private fun dispatchCatalogCommandResultCore(
    ledger: LedgerLeaseScope,
    latestState: MutableState<P503AppState>,
    cachedSnapshot: MutableState<CatalogSnapshotView?>,
    cachedCatalog: MutableState<LedgerCatalog?>,
    loadFailure: MutableState<String?>,
    pinnedTargets: () -> Set<EntryPinTarget>,
    refresh: () -> Unit,
    dispatch: (P503UiEvent) -> Unit,
    persistHigCreatedAccountMapping: (CatalogCommandResult) -> Unit,
    result: CatalogCommandResult,
) {
    // P7-06 06.1 (D-176; spec 4.3(b)): the refresh + snapshot pair runs under one operation lease.
    val refreshReadModel = shouldRefreshReadModelAfterCatalogCommand(result)
    val freshPair =
        ledger.probe { facade ->
            if (refreshReadModel) {
                facade.refreshCatalog()
            }
            // D-369 B: the display pair lands together.
            val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
            val catalog =
                if (snapshot == null) {
                    null
                } else {
                    runCatching { facade.currentAuthoritativeCatalog() }.getOrNull()
                }
            snapshot to catalog
        }
    val freshSnapshotRaw = freshPair?.first
    val freshSnapshot =
        freshSnapshotRaw
            ?: (
                (latestState.value as? P503AppState.OverviewEmpty)
                    ?: (latestState.value as? P503AppState.ImportBatchConfirm)?.overview
            )?.catalogSnapshot
    val freshCatalog = freshPair?.second
    if (refreshReadModel) {
        // R1 (spec 6.2/7.3, D-027): re-query the read model BEFORE the degenerate-snapshot return.
        refresh()
    }
    val snapshot = freshSnapshot
    if (snapshot == null) {
        // R1: a just-created account's HIG mapping must persist even without a readable snapshot.
        persistHigCreatedAccountMapping(result)
        // N1: never claim "操作已提交" for a Rejected/Conflict.
        dispatch(
            P503UiEvent.CatalogCommandUnavailable(
                catalogSnapshotUnavailableNoticeFor(result, ::catalogNoticeFor).message,
            ),
        )
        return
    }
    // D-369 B: the ONE landing decision — judged on the RAW read halves.
    val landed =
        landCatalogDisplayPair(
            cachedSnapshot.value,
            cachedCatalog.value,
            CatalogDisplayPair(freshSnapshotRaw, freshCatalog),
        )
    cachedSnapshot.value = landed.snapshot
    cachedCatalog.value = landed.catalog
    // A landed snapshot supersedes any stale first-load failure.
    if (landed.snapshot != null) loadFailure.value = null
    val payload =
        CatalogSnapshotView(
            snapshot.catalogVersion,
            EntryPinOrdering.sortAccounts(snapshot.manageableAccounts, pinnedTargets()),
            EntryPinOrdering.sortCategories(snapshot.categories, pinnedTargets()),
        )
    // F1 (N-5): publish only while still on the overview.
    dispatchCatalogOutcomeIfOverview(latestState.value, P503UiEvent.CatalogCommandCompleted(result, payload), dispatch)
    // D-376 batch 3A: a just-created local account resolves the pending HIG account-link key.
    persistHigCreatedAccountMapping(result)
}

/** The catalog toggle command's leased execution, extracted out of the composition lambda. */
private fun launchCatalogToggleCommand(
    scope: CoroutineScope,
    ledger: LedgerLeaseScope,
    latestState: MutableState<P503AppState>,
    cachedSnapshot: MutableState<CatalogSnapshotView?>,
    loadFailure: MutableState<String?>,
    requestCatalogSnapshotLoad: () -> Unit,
    dispatch: (P503UiEvent) -> Unit,
    dispatchCatalogCommandResult: (CatalogCommandResult) -> Unit,
    event: P503UiEvent,
) {
    if (!ledger.surfaces.catalogCommands) return
    val version =
        resolveCatalogCommandVersion(
            stateVersion = (latestState.value as? P503AppState.OverviewEmpty)?.catalogSnapshot?.catalogVersion,
            cachedVersion = cachedSnapshot.value?.catalogVersion,
        )
    if (version == null) {
        // Self-heal first, then report the diagnosed reason.
        requestCatalogSnapshotLoad()
        dispatch(
            P503UiEvent.CatalogCommandUnavailable(
                catalogUnavailableMessageForCommand(loadFailure.value),
            ),
        )
        return
    }
    scope.launch {
        // P7-06 06.1 (spec 4.3(c)): the bare scope.launch catalog command runs under a lease.
        var commandSurfaceAbsent = false
        val outcome =
            ledger.leased { facade, _ ->
                val command = facade.executeCatalogCommand
                if (command == null) {
                    commandSurfaceAbsent = true
                    null
                } else {
                    when (event) {
                        is P503UiEvent.ManageAccountActive ->
                            command.setAccountActive(ledger.ledgerId, event.accountId, event.active, version)
                        is P503UiEvent.ManageCategoryActive ->
                            command.setCategoryActive(ledger.ledgerId, event.categoryId, event.active, version)
                        is P503UiEvent.EnableCategoryGroup ->
                            command.enableCategoryGroup(ledger.ledgerId, event.parentId, version)
                        else -> null
                    }
                }
            }
        when (outcome) {
            is LeaseOutcome.Completed -> {
                val result = outcome.value
                if (result != null) {
                    dispatchCatalogCommandResult(result)
                } else if (commandSurfaceAbsent) {
                    dispatch(P503UiEvent.CatalogCommandUnavailable("当前账本暂不支持账户操作"))
                }
            }
            // A lease refusal is a visible, retryable outcome — never a silent tap.
            LeaseOutcome.NotReady ->
                dispatch(P503UiEvent.CatalogCommandUnavailable("操作通道正忙，请稍后重试"))
        }
    }
}

/** The catalog form command's leased execution, extracted out of the composition lambda. */
private fun launchCatalogFormCommand(
    scope: CoroutineScope,
    ledger: LedgerLeaseScope,
    latestState: MutableState<P503AppState>,
    cachedSnapshot: MutableState<CatalogSnapshotView?>,
    loadFailure: MutableState<String?>,
    requestCatalogSnapshotLoad: () -> Unit,
    dispatch: (P503UiEvent) -> Unit,
    dispatchCatalogCommandResult: (CatalogCommandResult) -> Unit,
    dialog: CatalogDialog,
) {
    if (!ledger.surfaces.catalogCommands) return
    val version =
        resolveCatalogCommandVersion(
            stateVersion =
                (
                    (latestState.value as? P503AppState.OverviewEmpty)
                        ?: (latestState.value as? P503AppState.ImportBatchConfirm)?.overview
                )?.catalogSnapshot?.catalogVersion,
            cachedVersion = cachedSnapshot.value?.catalogVersion,
        )
    if (version == null) {
        // Self-heal first, then report the diagnosed reason (the same shape as the toggle).
        requestCatalogSnapshotLoad()
        dispatch(
            P503UiEvent.CatalogCommandUnavailable(
                catalogUnavailableMessageForCommand(loadFailure.value),
            ),
        )
        return
    }
    scope.launch {
        // P7-06 06.1 (spec 4.3(c)): the bare scope.launch catalog command runs under a lease.
        var commandSurfaceAbsent = false
        val outcome =
            ledger.leased { facade, _ ->
                val command = facade.executeCatalogCommand
                if (command == null) {
                    commandSurfaceAbsent = true
                    null
                } else {
                    when (dialog) {
                        is CatalogDialog.CreateAccount ->
                            command.createAccount(ledger.ledgerId, dialog.nameText, dialog.kind, version)
                        is CatalogDialog.RenameAccount ->
                            command.renameAccount(ledger.ledgerId, dialog.accountId, dialog.nameText, version)
                        is CatalogDialog.CreateCategoryGroup ->
                            command.createCategoryGroup(ledger.ledgerId, dialog.kind, dialog.groupNameText, dialog.firstChildNameText, version)
                        is CatalogDialog.AppendCategoryChild ->
                            command.appendCategoryChild(ledger.ledgerId, dialog.parentId, dialog.nameText, version)
                        is CatalogDialog.RenameCategory ->
                            command.renameCategory(ledger.ledgerId, dialog.categoryId, dialog.nameText, version)
                        is CatalogDialog.ConfirmCategoryDelete ->
                            command.deleteCategory(ledger.ledgerId, dialog.categoryId, version)
                        // P7-08 08.C: the tag/merchant dialogs route to runTagMerchantForm, so a
                        // stray dispatch here performs nothing (null = no command).
                        is CatalogDialog.CreateTagItem,
                        is CatalogDialog.RenameTagItem,
                        is CatalogDialog.ConfirmTagItemDelete,
                        is CatalogDialog.CreateMerchantItem,
                        is CatalogDialog.RenameMerchantItem,
                        is CatalogDialog.ConfirmMerchantItemDelete,
                        -> null
                        CatalogDialog.None -> null
                    }
                }
            }
        when (outcome) {
            is LeaseOutcome.Completed -> {
                val result = outcome.value
                if (result != null) {
                    dispatchCatalogCommandResult(result)
                } else if (commandSurfaceAbsent) {
                    dispatch(P503UiEvent.CatalogCommandUnavailable("当前账本暂不支持账户操作"))
                }
            }
            LeaseOutcome.NotReady ->
                dispatch(P503UiEvent.CatalogCommandUnavailable("操作通道正忙，请稍后重试"))
        }
    }
}

/** The late cache→reducer write-back effect, extracted out of the composition lambda. */
@Composable
private fun SyncCatalogSnapshotToOverview(
    state: P503AppState,
    cachedVersion: Long?,
    cachedSnapshot: CatalogSnapshotView?,
    pinnedSnapshot: () -> CatalogSnapshotView?,
    dispatch: (P503UiEvent) -> Unit,
) {
    val overview = state as? P503AppState.OverviewEmpty
    val editingNeedsDefaultAccount =
        (state as? P503AppState.Editing)?.draft.let { draft ->
            draft is ExpenseDraft && draft.paymentAccountId == null
        }
    LaunchedEffect(
        cachedVersion,
        overview?.catalogSnapshot == null,
        overview != null,
        editingNeedsDefaultAccount,
    ) {
        if (cachedSnapshot == null) return@LaunchedEffect
        val needsWrite =
            when (val current = state) {
                is P503AppState.OverviewEmpty -> current.catalogSnapshot == null
                // P1-4: 支付账户选项晚到且草稿账户仍为空时，补填一次默认支付账户（不覆盖用户已选）。
                is P503AppState.Editing -> editingNeedsDefaultAccount
                else -> false
            }
        if (!needsWrite) return@LaunchedEffect
        val snapshot = pinnedSnapshot() ?: return@LaunchedEffect
        dispatch(P503UiEvent.CatalogSnapshotLoaded(snapshot))
    }
}

/** The one lazy catalog-load trigger for the ACCOUNTS / directory / import entries. */
private fun maybeRequestCatalogSnapshotLoadForEvent(
    event: P503UiEvent,
    cachedSnapshot: CatalogSnapshotView?,
    requestLoad: () -> Unit,
) {
    if (cachedSnapshot != null) return
    when (event) {
        is P503UiEvent.SelectTab -> if (event.tab == P503Tab.ACCOUNTS) requestLoad()
        is P503UiEvent.OpenImportSurface,
        is P503UiEvent.OpenCatalogManagement,
        -> requestLoad()
        else -> Unit
    }
}
