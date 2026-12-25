package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkDetailTopBar(
    onDismiss: () -> Unit,
    enabled: Boolean = true,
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
        Box(
            modifier =
                Modifier
                    .size(DETAIL_BACK_SIZE)
                    .clip(CircleShape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DarkShellIcons.Close,
                contentDescription = "关闭",
                tint = if (enabled) colors.ink else colors.faint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "交易详情",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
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
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DarkDetailAmountCard(detail = detail)
        DarkDetailInfoCard(detail = detail)
        if (annotation != null) {
            DarkDetailAnnotationCard(
                annotation = annotation,
                catalog = annotationCatalog,
                editable = annotationActionVisible && actionsEnabled,
                onEditTags = onEditTags,
                onEditMerchant = onEditMerchant,
            )
        }
        if (refundActionVisible) {
            DarkPrimaryButton(
                text = "记录退款",
                enabled = actionsEnabled,
                onClick = onStartRefund,
            )
        }
        val editOrigin = detail.editOrigin
        val hasVersionHistory = detail.versionHistory.isNotEmpty() || detail.versionHistoryError != null
        val hasEdit = detail.canEdit && editOrigin != null
        val moreVisible = routeReplacementActionVisible || hasVersionHistory || hasEdit || detail.canVoid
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
                    DarkVersionHistoryCard(detail = detail)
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
