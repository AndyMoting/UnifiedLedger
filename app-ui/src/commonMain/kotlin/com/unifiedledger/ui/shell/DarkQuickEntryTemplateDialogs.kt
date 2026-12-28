package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiSurface

@Composable
internal fun DarkQuickEntryTemplateManagerDialog(
    state: DarkQuickEntryTemplateStripState,
    onDismiss: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val controller = state.controller
    val masked = LocalAmountMask.current
    val scope = rememberCoroutineScope()
    var mutating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<QuickEntryTemplate?>(null) }
    var recoveryPrompt by remember { mutableStateOf<DarkQuickEntryRecoveryPrompt?>(null) }
    val recoveryHandoff = remember { DarkQuickEntryTemplateManagerHandoff() }
    val recheckBusy = controller.recheckInFlightIntentId != null

    fun launchAction(block: suspend () -> Unit) {
        if (mutating) return
        mutating = true
        message = null
        scope.launch {
            try {
                block()
            } finally {
                mutating = false
            }
        }
    }
    Dialog(onDismissRequest = { if (!mutating) onDismiss() }) {
        MochiSurface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp),
            shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius),
            color = colors.surface,
            contentColor = colors.ink,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "管理模板",
                        color = colors.ink,
                        style = DarkLedgerTheme.textStyles.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    DarkEntryActionText(text = "关闭", enabled = !mutating, onClick = onDismiss)
                }
                if (controller.unresolvedIntents.isNotEmpty()) {
                    Text(text = "待核查的一键记账", color = colors.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    controller.unresolvedIntents.forEach { intent ->
                        val templateName = controller.templates.firstOrNull { it.templateId == intent.templateId }?.name
                        DarkUnresolvedOneTapRow(
                            intent = intent,
                            templateName = templateName,
                            options = state.options,
                            masked = masked,
                            busy = mutating || recheckBusy,
                            onRecheck = {
                                launchAction {
                                    when (val outcome = controller.recheckIntent(intent)) {
                                        is DarkQuickEntryOneTapRecheckOutcome.Committed -> {
                                            message = "已确认记下"
                                            state.onCommitted()
                                        }
                                        is DarkQuickEntryOneTapRecheckOutcome.StillUnresolved -> message = outcome.message
                                        is DarkQuickEntryOneTapRecheckOutcome.Conflict -> message = outcome.message
                                        is DarkQuickEntryOneTapRecheckOutcome.Unavailable -> message = outcome.message
                                        is DarkQuickEntryOneTapRecheckOutcome.FailedDefinite -> message = outcome.message
                                        is DarkQuickEntryOneTapRecheckOutcome.Missing -> message = "这条待核查记录已不存在"
                                        is DarkQuickEntryOneTapRecheckOutcome.IdentityConflict -> message = outcome.message
                                        else -> Unit
                                    }
                                }
                            },
                            onRecoverPending = {
                                launchAction {
                                    when (val outcome = controller.recoverPendingIntent(intent)) {
                                        is DarkQuickEntryOneTapOutcome.Committed -> {
                                            message = "已确认记下"
                                            state.onCommitted()
                                        }
                                        is DarkQuickEntryOneTapOutcome.NeedsEdit -> message = outcome.reason
                                        is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent -> message = outcome.message
                                        is DarkQuickEntryOneTapOutcome.UnknownCommit -> message = outcome.message
                                        is DarkQuickEntryOneTapOutcome.Rejected -> message = outcome.message
                                        is DarkQuickEntryOneTapOutcome.FailedDefinite -> message = outcome.message
                                        is DarkQuickEntryOneTapOutcome.Unavailable -> message = outcome.message
                                        is DarkQuickEntryOneTapOutcome.NeedsReconfirmation -> {
                                            message = outcome.message
                                            recoveryPrompt = DarkQuickEntryRecoveryPrompt(outcome.intent, outcome.message)
                                        }
                                        is DarkQuickEntryOneTapOutcome.IdentityConflict -> message = outcome.message
                                        is DarkQuickEntryOneTapOutcome.Abandoned -> message = outcome.message
                                        DarkQuickEntryOneTapOutcome.Busy -> Unit
                                    }
                                }
                            },
                            onOpenRecovery = { recoveryPrompt = DarkQuickEntryRecoveryPrompt(intent) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                message?.let { text ->
                    Text(text = text, color = colors.ink2, fontSize = 12.sp)
                }
                if (controller.templates.isEmpty()) {
                    Text(
                        text = if (controller.loading) "正在读取模板…" else "还没有模板，记一笔时可存为模板",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(items = controller.templates, key = { it.templateId }) { template ->
                            DarkQuickEntryTemplateManagerRow(
                                template = template,
                                options = state.options,
                                masked = masked,
                                actionsEnabled = !mutating,
                                onToggleEnabled = {
                                    launchAction {
                                        val outcome = controller.setTemplateEnabled(template, !template.enabled)
                                        message =
                                            when (outcome) {
                                                is DarkQuickEntryTemplateSaveOutcome.Saved ->
                                                    if (template.enabled) {
                                                        "已停用模板「${template.name}」"
                                                    } else {
                                                        "已启用模板「${template.name}」"
                                                    }
                                                is DarkQuickEntryTemplateSaveOutcome.Rejected -> outcome.message
                                                is DarkQuickEntryTemplateSaveOutcome.Unavailable -> outcome.message
                                            }
                                    }
                                },
                                onToggleOneTap = {
                                    launchAction {
                                        val enableOneTap =
                                            !(template.executionMode == QuickEntryExecutionMode.ONE_TAP && template.oneTapAuthorized)
                                        val outcome = controller.setOneTapAuthorized(template, enableOneTap)
                                        message =
                                            when (outcome) {
                                                is DarkQuickEntryTemplateSaveOutcome.Saved ->
                                                    if (enableOneTap) {
                                                        "已开启「${template.name}」的一键记账"
                                                    } else {
                                                        "「${template.name}」已改为仅预填"
                                                    }
                                                is DarkQuickEntryTemplateSaveOutcome.Rejected -> outcome.message
                                                is DarkQuickEntryTemplateSaveOutcome.Unavailable -> outcome.message
                                            }
                                    }
                                },
                                onEdit = {
                                    message = null
                                    editing = template
                                },
                                onDelete = {
                                    launchAction {
                                        message =
                                            when (val outcome = controller.deleteTemplate(template.templateId)) {
                                                DarkQuickEntryTemplateMutationOutcome.Done -> {
                                                    if (editing?.templateId == template.templateId) editing = null
                                                    "已删除模板「${template.name}」，历史记账记录保留"
                                                }
                                                is DarkQuickEntryTemplateMutationOutcome.Rejected -> outcome.message
                                                is DarkQuickEntryTemplateMutationOutcome.Unavailable -> outcome.message
                                            }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    editing?.let { template ->
        DarkQuickEntryTemplateEditDialog(
            template = template,
            controller = controller,
            options = state.options,
            masked = masked,
            onDismiss = { editing = null },
            onSaved = { saved ->
                editing = null
                message = "已保存模板「${saved.name}」"
            },
        )
    }
    recoveryPrompt?.let { prompt ->
        val templateName = controller.templates.firstOrNull { it.templateId == prompt.intent.templateId }?.name
        DarkQuickEntryOneTapRecoveryDialog(
            prompt = prompt,
            templateName = templateName,
            options = state.options,
            masked = masked,
            controller = controller,
            scope = scope,
            onDismiss = { recoveryPrompt = null },
            onCommitted = {
                recoveryPrompt = null
                state.onCommitted()
            },
            onOpenPrefill = { prefill ->
                recoveryPrompt = null
                recoveryHandoff.openDraft(
                    prefill = prefill,
                    closeManager = onDismiss,
                    openPrefill = state.onOpenPrefill,
                )
            },
        )
    }
}

/**
 * One-shot handoff from the template manager recovery dialog to the quick-entry prefill sheet.
 * Closing the manager before opening the sheet prevents it from covering the recovered draft,
 * and the delivered latch stops a stale second click from replacing the first draft.
 */
internal class DarkQuickEntryTemplateManagerHandoff {
    private var delivered: Boolean = false

    fun openDraft(
        prefill: DarkQuickEntryPrefill,
        closeManager: () -> Unit,
        openPrefill: (DarkQuickEntryPrefill) -> Unit,
    ): Boolean {
        if (delivered) return false
        delivered = true
        closeManager()
        openPrefill(prefill)
        return true
    }
}

@Composable
internal fun DarkQuickEntryOneTapRecoveryDialog(
    prompt: DarkQuickEntryRecoveryPrompt,
    templateName: String?,
    options: DarkEntryOptions,
    masked: Boolean,
    controller: DarkQuickEntryTemplatesController,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    onCommitted: () -> Unit,
    onOpenPrefill: (DarkQuickEntryPrefill) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val intent = prompt.intent
    var busy by remember(intent.intentId, intent.updatedAt) { mutableStateOf(false) }
    var handedOff by remember(intent.intentId, intent.updatedAt) { mutableStateOf(false) }
    var message by remember(intent.intentId, prompt.message) {
        mutableStateOf(prompt.message ?: darkQuickEntryRecoveryGuidance(intent, prompt.issues))
    }

    fun launchAction(block: suspend () -> Unit) {
        if (busy || handedOff) return
        busy = true
        scope.launch {
            try {
                block()
            } finally {
                busy = false
            }
        }
    }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        MochiSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius),
            color = colors.surface,
            contentColor = colors.ink,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "待核查一键记账",
                    color = colors.ink,
                    style = DarkLedgerTheme.textStyles.titleLarge,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = darkQuickEntryRecoverySummary(intent, templateName, options, masked),
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                Text(text = message, color = colors.ink2, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    DarkEntryActionText(
                        text = "核查结果",
                        enabled = !busy,
                        onClick = {
                            launchAction {
                                when (val outcome = controller.recheckIntent(intent)) {
                                    is DarkQuickEntryOneTapRecheckOutcome.Committed -> {
                                        onCommitted()
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapRecheckOutcome.StillUnresolved -> message = outcome.message
                                    is DarkQuickEntryOneTapRecheckOutcome.Conflict -> message = outcome.message
                                    is DarkQuickEntryOneTapRecheckOutcome.IdentityConflict -> message = outcome.message
                                    is DarkQuickEntryOneTapRecheckOutcome.Unavailable -> message = outcome.message
                                    is DarkQuickEntryOneTapRecheckOutcome.FailedDefinite -> message = outcome.message
                                    DarkQuickEntryOneTapRecheckOutcome.Busy -> Unit
                                    DarkQuickEntryOneTapRecheckOutcome.Missing ->
                                        message = "这条待核查记录已不存在"
                                    DarkQuickEntryOneTapRecheckOutcome.NotSupported ->
                                        message = "当前暂不支持核查"
                                }
                            }
                        },
                    )
                    DarkEntryActionText(
                        text = DARK_QUICK_ENTRY_RECONFIRM_ACTION_LABEL,
                        enabled = !busy,
                        onClick = {
                            launchAction {
                                when (val outcome = controller.reconfirmIntent(intent)) {
                                    is DarkQuickEntryOneTapOutcome.Committed -> {
                                        onCommitted()
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.NeedsEdit -> message = outcome.reason
                                    is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.UnknownCommit -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.Rejected -> {
                                        message = outcome.message
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.FailedDefinite -> {
                                        message = outcome.message
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.NeedsReconfirmation -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.IdentityConflict -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.Abandoned -> {
                                        message = outcome.message
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.Unavailable -> message = outcome.message
                                    DarkQuickEntryOneTapOutcome.Busy -> Unit
                                }
                            }
                        },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    DarkEntryActionText(
                        text = DARK_QUICK_ENTRY_DRAFT_ACTION_LABEL,
                        enabled = !busy,
                        onClick = {
                            launchAction {
                                when (val outcome = controller.abandonIntent(intent)) {
                                    is DarkQuickEntryOneTapOutcome.Abandoned -> {
                                        if (!handedOff) {
                                            handedOff = true
                                            onOpenPrefill(controller.prefillForIntent(intent).copy(notice = "已转为草稿，未自动记账"))
                                            onDismiss()
                                        }
                                    }
                                    is DarkQuickEntryOneTapOutcome.FailedDefinite -> {
                                        if (!handedOff) {
                                            handedOff = true
                                            onOpenPrefill(controller.prefillForIntent(intent).copy(notice = "已转为草稿，未自动记账"))
                                            onDismiss()
                                        }
                                    }
                                    is DarkQuickEntryOneTapOutcome.Committed -> {
                                        onCommitted()
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.UnknownCommit -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.NeedsReconfirmation -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.Rejected -> {
                                        message = outcome.message
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.NeedsEdit -> message = outcome.reason
                                    is DarkQuickEntryOneTapOutcome.IdentityConflict -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.Unavailable -> message = outcome.message
                                    DarkQuickEntryOneTapOutcome.Busy -> Unit
                                }
                            }
                        },
                    )
                    DarkEntryActionText(
                        text = DARK_QUICK_ENTRY_ABANDON_ACTION_LABEL,
                        enabled = !busy,
                        destructive = true,
                        onClick = {
                            launchAction {
                                when (val outcome = controller.abandonIntent(intent)) {
                                    is DarkQuickEntryOneTapOutcome.Abandoned -> onDismiss()
                                    is DarkQuickEntryOneTapOutcome.Committed -> {
                                        onCommitted()
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.FailedDefinite -> onDismiss()
                                    is DarkQuickEntryOneTapOutcome.UnknownCommit -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.NeedsReconfirmation -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.Rejected -> {
                                        message = outcome.message
                                        onDismiss()
                                    }
                                    is DarkQuickEntryOneTapOutcome.NeedsEdit -> message = outcome.reason
                                    is DarkQuickEntryOneTapOutcome.IdentityConflict -> message = outcome.message
                                    is DarkQuickEntryOneTapOutcome.Unavailable -> message = outcome.message
                                    DarkQuickEntryOneTapOutcome.Busy -> Unit
                                }
                            }
                        },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    DarkEntryActionText(text = "关闭", enabled = !busy, onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun DarkQuickEntryTemplateManagerRow(
    template: QuickEntryTemplate,
    options: DarkEntryOptions,
    masked: Boolean,
    actionsEnabled: Boolean,
    onToggleEnabled: () -> Unit,
    onToggleOneTap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val oneTap = template.executionMode == QuickEntryExecutionMode.ONE_TAP && template.oneTapAuthorized
    val semanticLabel = darkQuickEntryTemplateSemanticLabel(template, options, masked)
    MochiSurface(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = semanticLabel },
        shape = RoundedCornerShape(14.dp),
        color = colors.surface2,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    color = if (oneTap) colors.accentText else colors.muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            val amount = darkQuickEntryTemplateAmountText(template, options, masked)
            val detail =
                listOfNotNull(
                    "${darkQuickEntryKindOf(template.entryKind).label} · ${darkQuickEntryTemplateAccountLabel(template, options)}",
                    amount.takeIf { it.isNotEmpty() },
                    if (template.enabled) null else "已停用",
                    if (template.enabled && !oneTap) "仅预填" else null,
                ).joinToString(" · ")
            Text(text = detail, color = colors.muted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DarkEntryActionText(
                    text = if (template.enabled) "停用" else "启用",
                    enabled = actionsEnabled,
                    onClick = onToggleEnabled,
                )
                DarkEntryActionText(
                    text = if (oneTap) "改回预填" else "一键记账",
                    enabled = actionsEnabled,
                    onClick = onToggleOneTap,
                )
                DarkEntryActionText(text = "编辑", enabled = actionsEnabled, onClick = onEdit)
                DarkEntryActionText(
                    text = "删除",
                    enabled = actionsEnabled,
                    onClick = onDelete,
                    destructive = true,
                )
            }
        }
    }
}

@Composable
private fun DarkQuickEntryTemplateEditDialog(
    template: QuickEntryTemplate,
    controller: DarkQuickEntryTemplatesController,
    options: DarkEntryOptions,
    masked: Boolean,
    onDismiss: () -> Unit,
    onSaved: (QuickEntryTemplate) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    var name by remember(template.templateId, template.revision) { mutableStateOf(template.name) }
    var note by remember(template.templateId, template.revision) { mutableStateOf(template.note.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val summaryAmount = darkQuickEntryTemplateAmountText(template, options, masked)
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        MochiSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius),
            color = colors.surface,
            contentColor = colors.ink,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(text = "编辑模板", color = colors.ink, style = DarkLedgerTheme.textStyles.titleLarge)
                val summary =
                    listOfNotNull(
                        "${darkQuickEntryKindOf(template.entryKind).label} · ${darkQuickEntryTemplateAccountLabel(template, options)}",
                        summaryAmount.takeIf { it.isNotEmpty() },
                    ).joinToString(" · ")
                Text(text = summary, color = colors.muted, fontSize = 12.sp)
                DarkInlineTextField(
                    value = name,
                    placeholder = "模板名称",
                    enabled = !saving,
                    onValueChange = {
                        name = it
                        message = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                DarkInlineTextField(
                    value = note,
                    placeholder = "备注（可选，最多 200 字）",
                    enabled = !saving,
                    onValueChange = {
                        note = darkLimitCodePoints(it, DARK_ENTRY_NOTE_MAX_LENGTH)
                        message = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                message?.let { text -> Text(text = text, color = colors.signal, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DarkSecondaryButton(
                        text = "取消",
                        enabled = !saving,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    DarkPrimaryButton(
                        text = if (saving) "正在保存…" else "保存",
                        enabled = !saving && name.trim().isNotEmpty(),
                        onClick = {
                            if (!saving) {
                                scope.launch {
                                    saving = true
                                    message = null
                                    val outcome = controller.updateTemplateDetails(template, name, note)
                                    saving = false
                                    when (outcome) {
                                        is DarkQuickEntryTemplateSaveOutcome.Saved -> onSaved(outcome.template)
                                        is DarkQuickEntryTemplateSaveOutcome.Rejected -> message = outcome.message
                                        is DarkQuickEntryTemplateSaveOutcome.Unavailable -> message = outcome.message
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DarkQuickEntrySaveTemplateDialog(
    kind: DarkEntryKind,
    options: DarkEntryOptions,
    sourceAccountId: String?,
    destinationAccountId: String?,
    categoryId: String?,
    amountMinor: Long?,
    amountInvalid: Boolean,
    note: String,
    onDismiss: () -> Unit,
    onSave: suspend (QuickEntryTemplateDraft) -> DarkQuickEntryTemplateSaveOutcome,
    onSaved: (QuickEntryTemplate) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    val masked = LocalAmountMask.current
    var name by remember { mutableStateOf("") }
    var oneTap by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val blockers =
        darkQuickEntryOneTapFormBlockers(
            kind = kind,
            options = options,
            sourceAccountId = sourceAccountId,
            categoryId = categoryId,
            amountMinor = amountMinor,
            currencyCode = options.currency.code,
        )
    val toggleHint = darkQuickEntryTemplateOneTapToggleHint(blockers)
    val accounts = darkQuickEntryAccounts(options, kind)
    val sourceLabel =
        sourceAccountId?.let { id -> accounts.firstOrNull { it.accountId.value == id }?.label } ?: "未指定账户"
    val destinationLabel =
        if (kind == DarkEntryKind.TRANSFER) {
            destinationAccountId?.let { id -> accounts.firstOrNull { it.accountId.value == id }?.label } ?: "未指定转入账户"
        } else {
            null
        }
    val amountLabel =
        when {
            amountInvalid -> "金额格式不正确"
            amountMinor != null && amountMinor > 0L -> {
                val raw = "${formatMinorUnits(amountMinor, options.currency.precision)} ${options.currency.code}"
                if (masked) maskAmountText(raw) else raw
            }
            else -> "金额未填写"
        }
    val canSave = !saving && !amountInvalid && name.trim().isNotEmpty()
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        MochiSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius),
            color = colors.surface,
            contentColor = colors.ink,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(text = "存为模板", color = colors.ink, style = DarkLedgerTheme.textStyles.titleLarge)
                val summary =
                    listOfNotNull(
                        "${kind.label} · $sourceLabel",
                        destinationLabel?.let { "转入 $it" },
                        amountLabel,
                    ).joinToString(" · ")
                Text(text = summary, color = colors.muted, fontSize = 12.sp)
                DarkInlineTextField(
                    value = name,
                    placeholder = "模板名称，例如「早餐」",
                    enabled = !saving,
                    onValueChange = {
                        name = it
                        message = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (amountInvalid) {
                    Text(text = "金额格式不正确，请先修正金额", color = colors.signal, fontSize = 12.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "一键记账", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = toggleHint ?: "保存后可在账本首页直接记下，点击前不会写入。",
                            color = colors.muted,
                            fontSize = 11.sp,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    DarkEntryChip(
                        text = if (oneTap) "已开启" else "未开启",
                        selected = oneTap,
                        enabled = !saving && toggleHint == null,
                        onClick = { oneTap = !oneTap },
                    )
                }
                message?.let { text -> Text(text = text, color = colors.signal, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DarkSecondaryButton(
                        text = "取消",
                        enabled = !saving,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    DarkPrimaryButton(
                        text = if (saving) "正在保存…" else "保存模板",
                        enabled = canSave,
                        onClick = {
                            if (!canSave) return@DarkPrimaryButton
                            val draft =
                                darkQuickEntryTemplateDraftFromForm(
                                    name = name,
                                    kind = kind,
                                    sourceAccountId = sourceAccountId,
                                    destinationAccountId = destinationAccountId,
                                    categoryId = categoryId,
                                    amountMinor = amountMinor,
                                    currencyCode = options.currency.code,
                                    note = note,
                                    oneTap = oneTap,
                                )
                            scope.launch {
                                saving = true
                                message = null
                                val outcome = onSave(draft)
                                saving = false
                                when (outcome) {
                                    is DarkQuickEntryTemplateSaveOutcome.Saved -> onSaved(outcome.template)
                                    is DarkQuickEntryTemplateSaveOutcome.Rejected -> message = outcome.message
                                    is DarkQuickEntryTemplateSaveOutcome.Unavailable -> message = outcome.message
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
