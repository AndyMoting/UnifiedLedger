package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiSurface

@Composable
internal fun DarkQuickEntryTemplatesStrip(
    state: DarkQuickEntryTemplateStripState,
    onOpenManager: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val controller = state.controller
    val masked = LocalAmountMask.current
    val message = controller.feedbackMessage
    var recoveryPrompt by remember { mutableStateOf<DarkQuickEntryRecoveryPrompt?>(null) }
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "快捷模板",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.weight(1f))
            DarkEntryActionText(text = "管理模板", enabled = true, onClick = onOpenManager)
        }
        Spacer(Modifier.height(6.dp))
        if (controller.templates.isEmpty()) {
            Text(
                text =
                    when {
                        controller.loading -> "正在读取模板…"
                        controller.loadError != null -> controller.loadError.orEmpty()
                        else -> "还没有模板，记一笔时可存为模板"
                    },
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = controller.templates, key = { it.templateId }) { template ->
                    DarkQuickEntryTemplateCard(
                        template = template,
                        state = state,
                        masked = masked,
                        onOpenManager = onOpenManager,
                        onMessage = { controller.setFeedback(it) },
                    )
                }
            }
        }
        message?.let { text ->
            Spacer(Modifier.height(4.dp))
            Text(text = text, color = colors.muted, fontSize = 11.sp)
        }
        if (controller.unresolvedIntents.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val busy = controller.recheckInFlightIntentId != null
            controller.unresolvedIntents.forEach { intent ->
                val templateName = controller.templates.firstOrNull { it.templateId == intent.templateId }?.name
                DarkUnresolvedOneTapRow(
                    intent = intent,
                    templateName = templateName,
                    options = state.options,
                    masked = masked,
                    busy = busy,
                    onRecheck = {
                        if (!busy) {
                            state.actionScope.launch {
                                when (val outcome = controller.recheckIntent(intent)) {
                                    is DarkQuickEntryOneTapRecheckOutcome.Committed -> {
                                        controller.setFeedback("已确认记下")
                                        state.onCommitted()
                                    }
                                    is DarkQuickEntryOneTapRecheckOutcome.StillUnresolved -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapRecheckOutcome.Conflict -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapRecheckOutcome.Unavailable -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapRecheckOutcome.FailedDefinite -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapRecheckOutcome.IdentityConflict -> controller.setFeedback(outcome.message)
                                    else -> Unit
                                }
                            }
                        }
                    },
                    onRecoverPending = {
                        if (!busy) {
                            state.actionScope.launch {
                                when (val outcome = controller.recoverPendingIntent(intent)) {
                                    is DarkQuickEntryOneTapOutcome.Committed -> {
                                        controller.setFeedback("已确认记下")
                                        state.onCommitted()
                                    }
                                    is DarkQuickEntryOneTapOutcome.NeedsEdit -> controller.setFeedback(outcome.reason)
                                    is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapOutcome.UnknownCommit -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapOutcome.Rejected -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapOutcome.FailedDefinite -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapOutcome.Unavailable -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapOutcome.NeedsReconfirmation -> {
                                        controller.setFeedback(outcome.message)
                                        recoveryPrompt = DarkQuickEntryRecoveryPrompt(outcome.intent, outcome.message)
                                    }
                                    is DarkQuickEntryOneTapOutcome.IdentityConflict -> controller.setFeedback(outcome.message)
                                    is DarkQuickEntryOneTapOutcome.Abandoned -> controller.setFeedback(outcome.message)
                                    DarkQuickEntryOneTapOutcome.Busy -> Unit
                                }
                            }
                        }
                    },
                    onOpenRecovery = { recoveryPrompt = DarkQuickEntryRecoveryPrompt(intent) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        recoveryPrompt?.let { prompt ->
            val templateName = controller.templates.firstOrNull { it.templateId == prompt.intent.templateId }?.name
            DarkQuickEntryOneTapRecoveryDialog(
                prompt = prompt,
                templateName = templateName,
                options = state.options,
                masked = masked,
                controller = controller,
                scope = state.actionScope,
                onDismiss = { recoveryPrompt = null },
                onCommitted = { state.onCommitted() },
                onOpenPrefill = { prefill ->
                    recoveryPrompt = null
                    state.onOpenPrefill(prefill)
                },
            )
        }
    }
}

@Composable
private fun DarkQuickEntryTemplateCard(
    template: QuickEntryTemplate,
    state: DarkQuickEntryTemplateStripState,
    masked: Boolean,
    onOpenManager: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val controller = state.controller
    val semanticLabel = darkQuickEntryTemplateSemanticLabel(template, state.options, masked)
    val onClick: () -> Unit = {
        if (controller.oneTapInFlightTemplateId == null) {
            when {
                !template.enabled -> {
                    onMessage("模板已停用，可在「管理模板」中启用或删除")
                    onOpenManager()
                }
                template.executionMode == QuickEntryExecutionMode.ONE_TAP ->
                    state.actionScope.launch {
                        when (val outcome = controller.executeOneTap(template)) {
                            is DarkQuickEntryOneTapOutcome.Committed -> {
                                onMessage("已记下")
                                state.onCommitted()
                            }
                            is DarkQuickEntryOneTapOutcome.NeedsEdit ->
                                state.onOpenPrefill(controller.prefillFor(template).copy(notice = outcome.reason))
                            is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.UnknownCommit -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.Rejected -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.FailedDefinite -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.Unavailable -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.NeedsReconfirmation -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.IdentityConflict -> onMessage(outcome.message)
                            is DarkQuickEntryOneTapOutcome.Abandoned -> onMessage(outcome.message)
                            DarkQuickEntryOneTapOutcome.Busy -> Unit
                        }
                    }
                else -> state.onOpenPrefill(controller.prefillFor(template))
            }
        }
    }
    MochiSurface(
        modifier =
            Modifier
                .widthIn(min = 150.dp, max = 220.dp)
                .semantics { contentDescription = semanticLabel },
        shape = RoundedCornerShape(14.dp),
        color = colors.surface2,
        contentColor = colors.ink,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = template.name,
                    color = if (template.enabled) colors.ink else colors.faint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = darkQuickEntryTemplateModeBadge(template),
                    color = if (template.executionMode == QuickEntryExecutionMode.ONE_TAP) colors.accentText else colors.muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                text = darkQuickEntryTemplateAccountLabel(template, state.options),
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val amount = darkQuickEntryTemplateAmountText(template, state.options, masked)
            if (amount.isNotEmpty()) {
                Text(
                    text = amount,
                    color = colors.ink2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (!template.enabled) {
                Text(text = "已停用", color = colors.faint, fontSize = 10.sp)
            }
        }
    }
}

@Composable
internal fun DarkUnresolvedOneTapRow(
    intent: QuickEntryOneTapIntent,
    templateName: String?,
    options: DarkEntryOptions,
    masked: Boolean,
    busy: Boolean,
    onRecheck: () -> Unit,
    onRecoverPending: (() -> Unit)? = null,
    onOpenRecovery: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val semanticLabel = darkQuickEntryUnresolvedIntentSemanticLabel(intent, templateName, options, masked)
    val amount = darkQuickEntryUnresolvedIntentAmountText(intent, options, masked)
    MochiSurface(
        modifier =
            modifier.semantics { contentDescription = semanticLabel },
        shape = RoundedCornerShape(12.dp),
        color = colors.signalSoft,
        contentColor = colors.ink,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "一键记账待核查",
                    color = colors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${templateName ?: "已删除的模板"} · $amount",
                    color = colors.muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (intent.state == QuickEntryOneTapIntentState.PENDING_DISPATCH && onRecoverPending != null) {
                DarkEntryActionText(
                    text = DARK_QUICK_ENTRY_RECOVERY_ACTION_LABEL,
                    enabled = !busy,
                    onClick = onRecoverPending,
                    modifier = Modifier.semantics { contentDescription = DARK_QUICK_ENTRY_RECOVERY_ACTION_ACCESSIBILITY },
                )
                Spacer(Modifier.width(6.dp))
            }
            if (intent.state == QuickEntryOneTapIntentState.UNKNOWN_COMMIT && onOpenRecovery != null) {
                DarkEntryActionText(
                    text = DARK_QUICK_ENTRY_UNKNOWN_RECOVERY_ACTION_LABEL,
                    enabled = !busy,
                    onClick = onOpenRecovery,
                    modifier = Modifier.semantics { contentDescription = DARK_QUICK_ENTRY_UNKNOWN_RECOVERY_ACTION_ACCESSIBILITY },
                )
                Spacer(Modifier.width(6.dp))
            }
            DarkEntryActionText(text = "核查结果", enabled = !busy, onClick = onRecheck)
        }
    }
}
