package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ROUTE_REPLACEMENT_CONFIRM_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_REFUND_FAILED_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_REFUND_LOADING_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_REFUND_MORE_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_SUBMITTING_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_TRANSFER_NO_ACCOUNT_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_TRANSFER_OPTIONS_LOADING_TEXT
import com.unifiedledger.ui.ROUTE_REPLACEMENT_TRANSFER_OPTIONS_UNAVAILABLE_TEXT
import com.unifiedledger.ui.RouteReplacementNotice
import com.unifiedledger.ui.RouteReplacementTargetDraft
import com.unifiedledger.ui.RouteReplacementTargetOptions
import com.unifiedledger.ui.RouteReplacementTransferChoices
import com.unifiedledger.ui.routeReplacementFixedLegText
import com.unifiedledger.ui.routeReplacementOfferDescription
import com.unifiedledger.ui.routeReplacementOfferTitle
import com.unifiedledger.ui.routeReplacementOriginalLabel
import com.unifiedledger.ui.routeReplacementRefundCandidates
import com.unifiedledger.ui.routeReplacementRefundEmptyText
import com.unifiedledger.ui.routeReplacementTransferChoices
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope

private val ROUTE_SHEET_RADIUS = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

@Composable
internal fun DarkRouteReplacementSheet(
    controller: DarkRouteReplacementController,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    val previewData = controller.previewData
    val preview = previewData?.preview
    if (preview == null) {
        if (controller.frozenRequest != null) {
            DarkRouteReplacementFrozenRecoverySheet(
                controller = controller,
                onDismiss = onDismiss,
                modifier = modifier,
            )
            return
        }
        if (controller.loading) {
            Box(
                modifier = modifier.fillMaxSize().background(colors.bgDeep.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "正在读取入账方式预览…", color = colors.ink, fontSize = 14.sp)
            }
        }
        return
    }
    val canClose = controller.canDismiss
    val accountLabels = previewData.transferAccounts.associate { it.accountId to it.label }
    val observedAccountId =
        when (val offer = preview.offer) {
            is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> offer.fixedFromAccountId ?: offer.fixedToAccountId
            is ImportRouteReplacementPreviewOffer.LinkedRefund -> offer.destinationAccountId
        }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bgDeep.copy(alpha = 0.72f)),
    ) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .clip(ROUTE_SHEET_RADIUS)
                    .background(colors.surface)
                    .border(1.dp, colors.line2, ROUTE_SHEET_RADIUS)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = routeReplacementOfferTitle(preview),
                    color = colors.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "关闭",
                    color = if (canClose) colors.accentText else colors.faint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = canClose, role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Text(
                text = routeReplacementOfferDescription(preview),
                color = colors.ink2,
                fontSize = 13.sp,
            )
            val fixedLeg =
                routeReplacementFixedLegText(preview) { accountId ->
                    accountLabels[accountId] ?: "当前账户"
                }
            if (fixedLeg.isNotBlank()) {
                Text(
                    text = fixedLeg,
                    color = colors.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                text = "保存前会重新核对账户、分类和剩余可退金额。",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (controller.frozenRequest != null) {
                controller.frozenTargetLines.forEach { line ->
                    Text(text = line, color = colors.ink, fontSize = 12.sp)
                }
            }
            when (preview.offer) {
                is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
                    DarkRouteReplacementTransferPicker(
                        controller = controller,
                        observedAccountId = observedAccountId,
                        scope = scope,
                    )

                is ImportRouteReplacementPreviewOffer.LinkedRefund ->
                    DarkRouteReplacementRefundPicker(
                        controller = controller,
                        scope = scope,
                    )
            }
            controller.targetError?.let { error ->
                Text(text = error, color = colors.signal, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            DarkRouteReplacementStatus(controller = controller, scope = scope)
            if (controller.receipt == null && !controller.submitUnknown) {
                DarkPrimaryButton(
                    text = if (controller.submitting) ROUTE_REPLACEMENT_SUBMITTING_TEXT else ROUTE_REPLACEMENT_CONFIRM_TEXT,
                    enabled = controller.canConfirm,
                    onClick = { controller.confirmReplacement(scope) },
                )
            }
            if (controller.stale ||
                controller.notice is RouteReplacementNotice.Stale ||
                controller.notice is RouteReplacementNotice.RequestIdentityConflict
            ) {
                DarkSecondaryButton(
                    text = "重新读取预览",
                    enabled = !controller.isBusy,
                    onClick = { controller.reloadPreview(scope) },
                )
            }
        }
    }
}

/**
 * Recovery-only sheet rendered directly from the frozen request when no preview is available:
 * the user still sees the frozen target and can trigger the read-only 「核对状态」 recheck.
 */
@Composable
private fun DarkRouteReplacementFrozenRecoverySheet(
    controller: DarkRouteReplacementController,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    val canClose = controller.canDismiss
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bgDeep.copy(alpha = 0.72f)),
    ) {
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .clip(ROUTE_SHEET_RADIUS)
                    .background(colors.surface)
                    .border(1.dp, colors.line2, ROUTE_SHEET_RADIUS)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "入账方式修改待核对",
                    color = colors.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "关闭",
                    color = if (canClose) colors.accentText else colors.faint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = canClose, role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            controller.frozenRequestIdText?.let { requestId ->
                Text(text = "请求编号：$requestId", color = colors.ink2, fontSize = 12.sp)
            }
            controller.frozenTargetLines.forEach { line ->
                Text(text = line, color = colors.ink, fontSize = 13.sp)
            }
            DarkRouteReplacementStatus(controller = controller, scope = scope)
        }
    }
}

@Composable
private fun DarkRouteReplacementTransferPicker(
    controller: DarkRouteReplacementController,
    observedAccountId: AccountId?,
    scope: CoroutineScope,
) {
    val colors = DarkLedgerTheme.colors
    val preview = controller.preview ?: return
    val choices = routeReplacementTransferChoices(preview, controller.targetOptions, observedAccountId)
    when (choices) {
        RouteReplacementTransferChoices.Unavailable -> {
            val loading = controller.targetOptions == RouteReplacementTargetOptions.NotLoaded
            Text(
                text = if (loading) ROUTE_REPLACEMENT_TRANSFER_OPTIONS_LOADING_TEXT else ROUTE_REPLACEMENT_TRANSFER_OPTIONS_UNAVAILABLE_TEXT,
                color = if (loading) colors.muted else colors.signal,
                fontSize = 12.sp,
            )
            if (!loading) {
                DarkSecondaryButton(
                    text = "重新读取预览",
                    enabled = !controller.isBusy,
                    onClick = { controller.reloadPreview(scope) },
                )
            }
        }

        is RouteReplacementTransferChoices.Available -> {
            Text(
                text = "转入/转出账户（同币种、非当前账户）",
                color = colors.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            if (choices.accounts.isEmpty()) {
                Text(text = ROUTE_REPLACEMENT_TRANSFER_NO_ACCOUNT_TEXT, color = colors.muted, fontSize = 12.sp)
            }
            choices.accounts.forEach { account ->
                val selected =
                    (controller.targetDraft as? RouteReplacementTargetDraft.Transfer)?.destinationAccountId == account.accountId
                DarkRouteChoiceRow(
                    text = "${account.label} · ${account.currency.code}",
                    selected = selected,
                    onClick = { controller.selectTransferAccount(account.accountId) },
                )
            }
        }
    }
}

@Composable
private fun DarkRouteReplacementRefundPicker(
    controller: DarkRouteReplacementController,
    scope: CoroutineScope,
) {
    val colors = DarkLedgerTheme.colors
    val preview = controller.preview ?: return
    val frozenTarget = controller.frozenRequest?.target as? ImportRouteReplacementTarget.LinkedRefund
    if (frozenTarget != null && (controller.submitUnknown || controller.submitting)) {
        // Render the frozen original expense target directly from the frozen request instead
        // of staying on the initial "加载中" copy waiting for a candidate page that never loads.
        Text(
            text = "冻结的原支出：${frozenTarget.originalTransactionId.value}",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "冻结的到账账户：${frozenTarget.destinationAccountId.value}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        return
    }
    val page = controller.refundCandidates
    val candidates = routeReplacementRefundCandidates(preview, page.rows)
    Text(
        text = "选择原支出（同币种、剩余可退不少于本笔金额）",
        color = colors.ink2,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
    if (page.loading && page.rows.isEmpty()) {
        Text(text = ROUTE_REPLACEMENT_REFUND_LOADING_TEXT, color = colors.muted, fontSize = 12.sp)
    }
    if (page.unavailable) {
        Text(text = ROUTE_REPLACEMENT_REFUND_FAILED_TEXT, color = colors.signal, fontSize = 12.sp)
    }
    val showEmpty =
        candidates.isEmpty() &&
            !page.loading &&
            !(page.unavailable && page.rows.isEmpty()) &&
            controller.refundCandidatesLoaded
    if (showEmpty) {
        Text(text = routeReplacementRefundEmptyText(page), color = colors.muted, fontSize = 12.sp)
    }
    val showInitialLoading =
        candidates.isEmpty() &&
            !page.loading &&
            !page.unavailable &&
            !controller.refundCandidatesLoaded
    if (showInitialLoading) {
        Text(text = ROUTE_REPLACEMENT_REFUND_LOADING_TEXT, color = colors.muted, fontSize = 12.sp)
    }
    candidates.forEach { candidate ->
        val selected =
            (controller.targetDraft as? RouteReplacementTargetDraft.LinkedRefund)?.originalTransactionId == candidate.transactionId
        DarkRouteChoiceRow(
            text = routeReplacementOriginalLabel(candidate),
            selected = selected,
            onClick = { controller.selectRefundOriginal(candidate.transactionId) },
        )
    }
    val canLoadMore = !page.loading && (page.pageOffset == 0 || page.hasMore)
    if (canLoadMore && controller.refundCandidatesLoaded) {
        DarkSecondaryButton(
            text = if (page.unavailable) "重试" else ROUTE_REPLACEMENT_REFUND_MORE_TEXT,
            enabled = !page.loading && controller.canDismiss,
            onClick = { controller.loadRefundCandidates(scope) },
        )
    }
}

@Composable
private fun DarkRouteReplacementStatus(
    controller: DarkRouteReplacementController,
    scope: CoroutineScope,
) {
    val colors = DarkLedgerTheme.colors
    val receipt = controller.receipt
    if (receipt != null) {
        Text(
            text = "入账方式已修改，账目已按新方式更新。",
            color = colors.green,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        return
    }
    if (controller.submitting) {
        Text(text = ROUTE_REPLACEMENT_SUBMITTING_TEXT, color = colors.ink2, fontSize = 12.sp)
    }
    if (controller.submitUnknown) {
        Text(
            text = DARK_IMPORT_UNKNOWN_SAFETY_WARNING,
            color = colors.signal,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        controller.commitDiagnostic?.let { diagnostic ->
            Text(text = diagnostic, color = colors.muted, fontSize = 12.sp)
        }
        controller.recheckMessage?.let { message ->
            Text(text = message, color = colors.muted, fontSize = 12.sp)
        }
        DarkSecondaryButton(
            text = if (controller.rechecking) DARK_ROUTE_REPLACEMENT_RECHECKING_MESSAGE else "核对状态",
            enabled = controller.canRecheck,
            onClick = { controller.recheckReplacement(scope) },
        )
        return
    }
    controller.noticeText?.let { message ->
        Text(text = message, color = colors.signal, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DarkRouteChoiceRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = if (selected) colors.accentText else colors.ink2,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Text(text = "已选", color = colors.accentText, fontSize = 11.sp)
        }
    }
}

/**
 * Convenience host wrapper: creates a controller for one transaction, loads its isolated preview
 * and renders nothing when the replacement is `NotOffered`/`InvalidRead`, so the surrounding detail
 * screen never fails because of a missing route-replacement entry.
 */
@Composable
internal fun DarkRouteReplacementHostSheet(
    gateway: DarkImportGateway?,
    transactionId: TransactionId,
    onDismiss: () -> Unit,
    onReplaced: () -> Unit = {},
    onBusyChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val controller =
        remember(gateway, transactionId) {
            DarkRouteReplacementController(
                gateway = gateway,
                onBusyChange = onBusyChange,
                onReplaced = onReplaced,
            )
        }
    LaunchedEffect(gateway, transactionId) {
        controller.loadPreview(transactionId)
    }
    if (controller.entryVisible || controller.loading) {
        DarkRouteReplacementSheet(controller = controller, onDismiss = onDismiss, modifier = modifier)
    }
}
