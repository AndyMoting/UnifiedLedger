package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiButtonStyle

@Composable
internal fun DarkDetailTopBar(
    onDismiss: () -> Unit,
    enabled: Boolean = true,
    isNested: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(DETAIL_TOP_BAR_HEIGHT.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuietGlassIconButton(
            onClick = onDismiss,
            contentDescription = if (isNested) "返回原记录" else "关闭",
            enabled = enabled,
            size = DETAIL_BACK_SIZE,
            fallbackStyle =
                if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
                    MochiButtonStyle.Outlined
                } else {
                    MochiButtonStyle.Tonal
                },
        ) { tint ->
            Icon(
                imageVector = DarkShellIcons.Close,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "交易详情",
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleLarge,
            modifier = Modifier.weight(1f),
        )
        if (isNested) {
            Text(
                text = "返回原记录",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
internal fun DarkDetailContent(
    detail: DarkTransactionDetailData,
    annotation: DarkTransactionAnnotation?,
    annotationCatalog: DarkTagMerchantCatalog?,
    refundActionVisible: Boolean,
    annotationActionVisible: Boolean,
    routeReplacementActionVisible: Boolean,
    actionsEnabled: Boolean,
    onStartRefund: () -> Unit,
    onEditTags: () -> Unit,
    onEditMerchant: () -> Unit,
    onEditAnnotations: () -> Unit,
    onOpenRouteReplacement: () -> Unit,
    voidExpanded: Boolean,
    onToggleVoid: () -> Unit,
    selectedReason: VoidReasonCode?,
    onSelectReason: (VoidReasonCode) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    submitting: Boolean,
    rechecking: Boolean,
    voidMessage: String?,
    unknownRequestId: RequestId?,
    unknownRecheckable: Boolean,
    voidBlockedByEdit: Boolean,
    confirmVoid: () -> Unit,
    recheckVoid: () -> Unit,
    editExpanded: Boolean,
    onToggleEdit: () -> Unit,
    editAmount: String,
    onEditAmountChange: (String) -> Unit,
    editNote: String,
    onEditNoteChange: (String) -> Unit,
    editCategoryId: CategoryId?,
    onSelectEditCategory: (CategoryId) -> Unit,
    editFundingAccountId: AccountId?,
    onSelectEditFundingAccount: (AccountId) -> Unit,
    editSubmitting: Boolean,
    editRechecking: Boolean,
    editMessage: String?,
    editStale: Boolean,
    editUnknown: Boolean,
    editUnknownRecheckable: Boolean,
    editBlockedByVoid: Boolean,
    confirmEdit: () -> Unit,
    recheckEdit: () -> Unit,
    onRefreshEditDetail: () -> Unit,
    inlineState: DarkDetailInlineState,
    amountEditable: Boolean,
    noteEditable: Boolean,
    categoryEditable: Boolean,
    onStartInlineEdit: (DarkInlineField) -> Unit,
    onInlineDraftChange: (String) -> Unit,
    onConfirmInlineEdit: () -> Unit,
    onCancelInlineEdit: () -> Unit,
    onOpenCategoryPicker: () -> Unit,
    historyUi: DarkDetailHistoryUiState? = null,
    onRetryVersionHistory: () -> Unit = {},
    onOpenRelatedTransaction: (TransactionId) -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val resolvedHistoryUi =
        historyUi ?: remember {
            DarkDetailHistoryUiState(
                merchantController = DarkDetailMerchantHistoryController(gateway = null),
                relatedController = DarkDetailRelatedRecordsController(),
                merchantMonth = null,
                onRetryRelatedRecords = {},
                onRetryMerchantHistory = {},
                onLoadMoreMerchantHistory = {},
                onRetryMerchantAccumulation = {},
            )
        }
    val receipt =
        darkDetailReceipt(
            detail = detail,
            annotation = annotation,
            catalog = annotationCatalog,
            relations = resolvedHistoryUi.relatedController.relations,
            masked = masked,
        )
    var relatedExpanded by rememberSaveable(detail.transactionId) { mutableStateOf(false) }
    var merchantExpanded by rememberSaveable(detail.transactionId) { mutableStateOf(false) }
    val postedSettlementAmount = darkPostedSettlementAmount(detail.legs)
    val effectiveOriginalInfo = if (annotation != null) annotation.originalAmountInfo else detail.originalAmountInfo
    val inlineField = inlineState.activeField
    val amountEditing = inlineField == DarkInlineField.AMOUNT
    val noteEditing = inlineField == DarkInlineField.NOTE
    val inlineBusy = editSubmitting || editBlockedByVoid
    val amountCurrency =
        detail.editOrigin?.currency ?: detail.legs
            .firstOrNull()
            ?.amount
            ?.currency
    val amountSaveEnabled =
        !inlineBusy &&
            editCategoryId != null &&
            editFundingAccountId != null &&
            darkInlineAmountValid(inlineState.draftText, amountCurrency)
    val noteSaveEnabled =
        !inlineBusy && darkCodePointCount(inlineState.draftText) <= ENTRY_NOTE_MAX_CODE_POINTS
    val onInlineFieldClick: (DarkInlineField) -> Unit = { field ->
        when (darkDetailInlineRoute(field)) {
            DarkInlineEditRoute.INLINE_EDITOR -> onStartInlineEdit(field)
            DarkInlineEditRoute.MERCHANT_PICKER -> onEditMerchant()
            DarkInlineEditRoute.CATEGORY_PICKER -> onOpenCategoryPicker()
        }
    }
    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val topInset = statusBarTop + DETAIL_TOP_BAR_HEIGHT.dp
    val edgeAlpha = { (scrollState.value / QuietGlassDefaults.scrollEdgeRampPx).coerceIn(0f, 1f) }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .quietScrollEdge(enabled = true, top = topInset, alpha = edgeAlpha)
                .padding(horizontal = 16.dp)
                .padding(top = topInset, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DarkDetailAmountCard(
            detail = detail,
            amountEditable = amountEditable && !inlineState.isEditing,
            categoryEditable = categoryEditable && !inlineState.isEditing,
            amountEditing = amountEditing,
            amountDraft = inlineState.draftText,
            amountSaveEnabled = amountSaveEnabled,
            amountBusy = inlineBusy,
            onAmountDraftChange = onInlineDraftChange,
            onEditAmount = { onInlineFieldClick(DarkInlineField.AMOUNT) },
            onSaveAmount = onConfirmInlineEdit,
            onCancelAmount = onCancelInlineEdit,
            onEditCategory = { onInlineFieldClick(DarkInlineField.CATEGORY) },
        )
        if (effectiveOriginalInfo != null) {
            DarkOriginalAmountSummaryCard(
                info = effectiveOriginalInfo,
                postedSettlementAmount = postedSettlementAmount,
            )
        }
        DarkDetailInfoCard(
            detail = detail,
            noteEditable = noteEditable && !inlineState.isEditing,
            noteEditing = noteEditing,
            noteDraft = inlineState.draftText,
            noteSaveEnabled = noteSaveEnabled,
            noteBusy = inlineBusy,
            onNoteDraftChange = onInlineDraftChange,
            onEditNote = { onInlineFieldClick(DarkInlineField.NOTE) },
            onSaveNote = onConfirmInlineEdit,
            onCancelNote = onCancelInlineEdit,
        )
        if (editMessage != null || editStale || editUnknown) {
            DarkDetailInlineFeedback(
                message = editMessage,
                stale = editStale,
                unknown = editUnknown,
                unknownRecheckable = editUnknownRecheckable,
                rechecking = editRechecking,
                onRecheck = recheckEdit,
                onRefreshDetail = onRefreshEditDetail,
            )
        }
        if (annotation != null) {
            DarkDetailAnnotationCard(
                annotation = annotation,
                catalog = annotationCatalog,
                editable = annotationActionVisible && actionsEnabled && !inlineState.isEditing,
                onEditTags = onEditTags,
                onEditMerchant = onEditMerchant,
                onEditAnnotations = onEditAnnotations,
            )
        }
        if (refundActionVisible) {
            DarkPrimaryButton(
                text = "记录退款",
                enabled = actionsEnabled,
                onClick = onStartRefund,
            )
        }
        DarkDetailTimelineCard(
            detail = detail,
            receipt = receipt,
            onRetry = onRetryVersionHistory,
            onOpenRelated = onOpenRelatedTransaction,
            navigationEnabled = actionsEnabled,
        )
        DarkDetailRelatedSection(
            records = receipt.relatedRecords,
            loading = resolvedHistoryUi.relatedController.loading,
            error = resolvedHistoryUi.relatedController.error,
            wired = resolvedHistoryUi.relatedController.wired,
            expanded = relatedExpanded,
            onToggle = { relatedExpanded = !relatedExpanded },
            onRetry = resolvedHistoryUi.onRetryRelatedRecords,
            onOpenRelated = onOpenRelatedTransaction,
            navigationEnabled = actionsEnabled,
        )
        DarkDetailMerchantHistorySection(
            merchantId = receipt.merchantId,
            merchantName = receipt.merchantName,
            controller = resolvedHistoryUi.merchantController,
            month = resolvedHistoryUi.merchantMonth,
            currentTransactionId = detail.transactionId,
            expanded = merchantExpanded,
            onToggle = { merchantExpanded = !merchantExpanded },
            onRetryHistory = resolvedHistoryUi.onRetryMerchantHistory,
            onLoadMore = resolvedHistoryUi.onLoadMoreMerchantHistory,
            onRetryAccumulation = resolvedHistoryUi.onRetryMerchantAccumulation,
            onOpenTransaction = onOpenRelatedTransaction,
            navigationEnabled = actionsEnabled,
        )
        val editOrigin = detail.editOrigin
        val hasVersionHistory = detail.versionHistory.isNotEmpty() || detail.versionHistoryError != null
        val hasOriginalAmountHistory =
            detail.originalAmountHistory.any { it.originalAmountInfo != null } ||
                detail.originalAmountHistoryError != null
        val hasEdit = detail.canEdit && editOrigin != null
        val moreVisible = routeReplacementActionVisible || hasVersionHistory || hasOriginalAmountHistory || hasEdit || detail.canVoid
        if (moreVisible) {
            var moreExpanded by rememberSaveable(detail.transactionId) { mutableStateOf(false) }
            DarkDetailMoreSection(
                expanded = moreExpanded || editExpanded || voidExpanded,
                onToggle = { moreExpanded = !moreExpanded },
            ) {
                if (routeReplacementActionVisible) {
                    DarkDetailRouteReplacementRow(
                        enabled = actionsEnabled,
                        onClick = onOpenRouteReplacement,
                    )
                }
                if (hasVersionHistory) {
                    DarkVersionHistoryCard(detail = detail, onRetry = onRetryVersionHistory)
                }
                if (hasOriginalAmountHistory) {
                    DarkOriginalAmountHistoryCard(
                        detail = detail,
                        postedSettlementAmount = postedSettlementAmount,
                        onRetry = onRetryVersionHistory,
                    )
                }
                if (detail.canEdit && editOrigin != null) {
                    DarkEditSection(
                        expanded = editExpanded,
                        onToggle = onToggleEdit,
                        origin = editOrigin,
                        amount = editAmount,
                        onAmountChange = onEditAmountChange,
                        note = editNote,
                        onNoteChange = onEditNoteChange,
                        categoryId = editCategoryId,
                        onSelectCategory = onSelectEditCategory,
                        categoryOptions = detail.editCategoryOptions,
                        fundingAccountId = editFundingAccountId,
                        onSelectFundingAccount = onSelectEditFundingAccount,
                        accountOptions = detail.editAccountOptions,
                        submitting = editSubmitting,
                        rechecking = editRechecking,
                        message = editMessage,
                        stale = editStale,
                        unknown = editUnknown,
                        unknownRecheckable = editUnknownRecheckable,
                        blockedByVoid = editBlockedByVoid,
                        confirmEdit = confirmEdit,
                        recheckEdit = recheckEdit,
                        onRefreshDetail = onRefreshEditDetail,
                    )
                }
                if (detail.canVoid) {
                    DarkVoidSection(
                        expanded = voidExpanded,
                        onToggle = onToggleVoid,
                        selectedReason = selectedReason,
                        onSelectReason = onSelectReason,
                        note = note,
                        onNoteChange = onNoteChange,
                        submitting = submitting,
                        rechecking = rechecking,
                        message = voidMessage,
                        unknown = unknownRequestId != null,
                        unknownRecheckable = unknownRecheckable,
                        blockedByEdit = voidBlockedByEdit,
                        confirmVoid = confirmVoid,
                        recheckVoid = recheckVoid,
                    )
                }
            }
        }
    }
}
