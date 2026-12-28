package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceLinkState
import com.unifiedledger.application.RecurringBillOccurrenceView
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiTextField

@Composable
internal fun DarkRecurringBillScreen(
    gateway: DarkRecurringBillGateway?,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val masked = LocalAmountMask.current
    var data by remember { mutableStateOf<DarkRecurringBillLoadedData?>(null) }
    var unavailableMessage by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var editorKey by remember { mutableStateOf<String?>(null) }
    var detailKey by remember { mutableStateOf<String?>(null) }
    var reviewKey by remember { mutableStateOf<String?>(null) }
    var editorSeed by remember { mutableStateOf<DarkRecurringBillPlanView?>(null) }

    fun reload() {
        if (gateway == null) {
            unavailableMessage = "周期账单暂不可用"
            return
        }
        scope.launch {
            try {
                when (val result = gateway.loadOverview()) {
                    is DarkRecurringBillOverviewResult.Loaded -> {
                        data = result.data
                        unavailableMessage = null
                    }
                    is DarkRecurringBillOverviewResult.Unavailable -> unavailableMessage = result.message
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                unavailableMessage = "读取周期账单失败，请稍后再试"
            }
        }
    }

    fun runCommand(block: suspend () -> DarkRecurringBillCommandOutcome) {
        if (busy) return
        scope.launch {
            busy = true
            try {
                when (val outcome = block()) {
                    is DarkRecurringBillCommandOutcome.Applied -> {
                        notice = outcome.message
                        noticeError = false
                    }
                    is DarkRecurringBillCommandOutcome.Rejected -> {
                        notice = outcome.message
                        noticeError = true
                    }
                    is DarkRecurringBillCommandOutcome.Unavailable -> {
                        notice = outcome.message
                        noticeError = true
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice = "操作失败，请稍后再试"
                noticeError = true
            } finally {
                busy = false
            }
            reload()
        }
    }

    LaunchedEffect(gateway) { reload() }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val activeGateway = gateway
        val loaded = data
        val unavailable = unavailableMessage
        when {
            unavailable != null -> DarkMineNotice(text = unavailable, error = true)
            loaded == null -> DarkMineNotice(text = "正在读取周期账单…")
            activeGateway == null -> DarkMineNotice(text = "周期账单暂不可用", error = true)
            else -> {
                if (notice != null) {
                    DarkMineNotice(text = notice ?: "", error = noticeError)
                }
                val reviewKeyValue = reviewKey
                val detailKeyValue = detailKey
                val editorKeyValue = editorKey
                val reviewing = reviewKeyValue?.let { key -> loaded.occurrences.firstOrNull { it.occurrence.key.value == key } }
                val detailing = detailKeyValue?.let { key -> loaded.occurrences.firstOrNull { it.occurrence.key.value == key } }
                when {
                    reviewing != null ->
                        DarkRecurringBillMatchReviewScreen(
                            view = reviewing,
                            masked = masked,
                            busy = busy,
                            onBack = { reviewKey = null },
                            onLink = { candidateId, transactionId ->
                                runCommand {
                                    activeGateway.linkOccurrence(
                                        planId = reviewing.occurrence.planId,
                                        occurrenceKey = reviewing.occurrence.key,
                                        transactionId = transactionId,
                                        candidateId = candidateId,
                                    )
                                }
                            },
                            onRejectCandidate = { candidateId ->
                                runCommand { activeGateway.rejectMatchCandidate(candidateId) }
                            },
                            onRejectAll = {
                                runCommand {
                                    activeGateway.rejectMatchCandidates(
                                        reviewing.occurrence.planId,
                                        reviewing.occurrence.key,
                                    )
                                }
                            },
                        )
                    detailing != null ->
                        DarkRecurringBillOccurrenceSheet(
                            view = detailing,
                            masked = masked,
                            busy = busy,
                            onBack = { detailKey = null },
                            onCreateDraft = {
                                runCommand {
                                    activeGateway.createDraft(
                                        detailing.occurrence.planId,
                                        detailing.occurrence.key,
                                    )
                                }
                            },
                            onSkip = {
                                runCommand {
                                    activeGateway.skipOccurrence(
                                        detailing.occurrence.planId,
                                        detailing.occurrence.key,
                                    )
                                }
                            },
                            onOpenReview = { reviewKey = detailing.occurrence.key.value },
                            onUnlink = { linkId ->
                                runCommand { activeGateway.unlinkOccurrence(linkId) }
                            },
                            onLinkTransaction = { transactionId ->
                                runCommand {
                                    activeGateway.linkOccurrence(
                                        planId = detailing.occurrence.planId,
                                        occurrenceKey = detailing.occurrence.key,
                                        transactionId = transactionId,
                                        candidateId = null,
                                    )
                                }
                            },
                            onExecuteAutoPost = {
                                runCommand {
                                    activeGateway.executeAutoPost(
                                        detailing.occurrence.planId,
                                        detailing.occurrence.key,
                                    )
                                }
                            },
                            onRecheckAutoPost = {
                                runCommand {
                                    activeGateway.recheckAutoPost(
                                        detailing.occurrence.planId,
                                        detailing.occurrence.key,
                                    )
                                }
                            },
                        )
                    editorKeyValue != null ->
                        DarkRecurringBillEditorScreen(
                            ledgerId = loaded.ledgerId,
                            existing = editorSeed,
                            defaultCurrency = activeGateway.defaultCurrency ?: CurrencyUnit("CNY", 2),
                            masked = masked,
                            busy = busy,
                            onInvalid = { message ->
                                notice = message
                                noticeError = true
                            },
                            onCancel = {
                                editorKey = null
                                editorSeed = null
                            },
                            onSave = { input, expectedRevision ->
                                runCommand {
                                    val outcome = activeGateway.savePlan(input, expectedRevision)
                                    if (outcome is DarkRecurringBillCommandOutcome.Applied) {
                                        editorKey = null
                                        editorSeed = null
                                    }
                                    outcome
                                }
                            },
                            onSetAutoPost = { planId, revision, authorized ->
                                runCommand {
                                    activeGateway.setAutoPostAuthorization(planId, revision, authorized)
                                }
                            },
                        )
                    else ->
                        DarkRecurringBillListScreen(
                            data = loaded,
                            masked = masked,
                            busy = busy,
                            onBack = onBack,
                            onRefresh = {
                                runCommand { activeGateway.refreshOccurrences() }
                            },
                            onCreatePlan = {
                                editorSeed = null
                                editorKey = ""
                            },
                            onEditPlan = { planView ->
                                editorSeed = planView
                                editorKey = planView.plan.planId.value
                            },
                            onOpenOccurrence = { key -> detailKey = key },
                            onOpenReview = { key -> reviewKey = key },
                            onExecuteAutoPost = { occurrence ->
                                runCommand {
                                    activeGateway.executeAutoPost(
                                        occurrence.planId,
                                        occurrence.key,
                                    )
                                }
                            },
                            onRecheckAutoPost = { occurrence ->
                                runCommand {
                                    activeGateway.recheckAutoPost(
                                        occurrence.planId,
                                        occurrence.key,
                                    )
                                }
                            },
                        )
                }
            }
        }
    }
}

@Composable
internal fun DarkRecurringBillListScreen(
    data: DarkRecurringBillLoadedData,
    masked: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCreatePlan: () -> Unit,
    onEditPlan: (DarkRecurringBillPlanView) -> Unit,
    onOpenOccurrence: (String) -> Unit,
    onOpenReview: (String) -> Unit,
    onExecuteAutoPost: (com.unifiedledger.application.RecurringBillOccurrenceRecord) -> Unit,
    onRecheckAutoPost: (com.unifiedledger.application.RecurringBillOccurrenceRecord) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(
            text = "周期账单",
            color = colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        DarkSecondaryButton(
            text = "刷新周期",
            enabled = !busy,
            onClick = onRefresh,
            modifier = Modifier.width(120.dp),
        )
    }
    DarkPrimaryButton(text = "新增计划", enabled = !busy, onClick = onCreatePlan)
    Text(text = "周期计划", color = colors.muted, fontSize = 13.sp)
    if (data.plans.isEmpty()) {
        DarkMineNotice(text = "还没有周期计划，新增后即可生成周期提醒")
    }
    data.plans.forEach { planView ->
        val plan = planView.plan
        val revision = plan.current
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(colors.bg)
                    .clickable(enabled = !busy) { onEditPlan(planView) }
                    .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(text = plan.name, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                text = "${darkRecurringBillCadenceLabel(revision.cadence)} · ${darkRecurringBillHandlingLabel(revision.handlingMode)} · 锚点 ${revision.anchorDate.toIsoString()}",
                color = colors.muted,
                fontSize = 12.sp,
            )
            Text(
                text = darkRecurringBillMaskedAmount(revision.fixedAmount, masked),
                color = colors.ink,
                fontSize = 13.sp,
                modifier = if (masked) Modifier.clearAndSetSemantics {} else Modifier,
            )
            darkRecurringBillRevisionAnchorNote(revision.anchorDate)?.let { note ->
                Text(text = "月末锚点回退：$note", color = colors.muted, fontSize = 12.sp)
            }
            val gate = darkRecurringBillAutoPostGatePresentation(plan, planView.readiness)
            Text(
                text = if (gate.currentlyAuthorized) "自动记账授权：已开启" else "自动记账授权：默认关闭",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
    }
    Text(text = "周期发生项", color = colors.muted, fontSize = 13.sp)
    if (data.occurrences.isEmpty()) {
        DarkMineNotice(text = "暂无周期发生项，请刷新周期")
    }
    data.occurrences.forEach { view ->
        val occurrence = view.occurrence
        val activeLink = view.links.firstOrNull { it.state == RecurringBillOccurrenceLinkState.ACTIVE }
        val pendingCandidates = view.candidates.filter { it.state == RecurringBillMatchCandidateState.PENDING }
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "${view.planName} · ${occurrence.scheduledDate.toIsoString()}",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = darkRecurringBillStageCopy(occurrence.stage, occurrence.isOverdueNoBackfill),
                color = if (occurrence.isOverdueNoBackfill) colors.signal else colors.muted,
                fontSize = 12.sp,
            )
            Text(
                text = darkRecurringBillMaskedAmount(view.revision.fixedAmount, masked),
                color = colors.ink,
                fontSize = 12.sp,
                modifier = if (masked) Modifier.clearAndSetSemantics {} else Modifier,
            )
            if (pendingCandidates.isNotEmpty()) {
                Text(
                    text = "有 ${pendingCandidates.size} 笔候选匹配待确认，不会自动关联",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            if (activeLink != null) {
                Text(text = "已关联流水：${activeLink.transactionId.value}", color = colors.muted, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkSecondaryButton(
                    text = if (occurrence.stage == RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN) "核对原请求" else "查看处理",
                    enabled = !busy,
                    onClick = {
                        if (occurrence.stage == RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN) {
                            onRecheckAutoPost(occurrence)
                        } else {
                            onOpenOccurrence(occurrence.key.value)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                if (pendingCandidates.isNotEmpty()) {
                    DarkSecondaryButton(
                        text = "核对候选",
                        enabled = !busy,
                        onClick = { onOpenReview(occurrence.key.value) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (
                    occurrence.stage == RecurringBillOccurrenceStage.DUE_REMINDER &&
                    occurrence.autoPostEligible &&
                    view.revision.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED &&
                    view.revision.autoPostAuthorized
                ) {
                    DarkPrimaryButton(
                        text = "执行自动记账",
                        enabled = !busy,
                        onClick = { onExecuteAutoPost(occurrence) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    DarkSecondaryButton(text = "返回我的", enabled = true, onClick = onBack)
}

@Composable
internal fun DarkRecurringBillEditorScreen(
    ledgerId: LedgerId,
    existing: DarkRecurringBillPlanView?,
    defaultCurrency: CurrencyUnit,
    masked: Boolean,
    busy: Boolean,
    onInvalid: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: (RecurringBillPlanInput, Int?) -> Unit,
    onSetAutoPost: (RecurringBillPlanId, Int, Boolean) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val current = existing?.plan?.current
    val currency = current?.currency ?: defaultCurrency
    var planId by remember(existing) { mutableStateOf(existing?.plan?.planId?.value ?: "") }
    var name by remember(existing) { mutableStateOf(existing?.plan?.name ?: "") }
    var cadence by remember(existing) { mutableStateOf(current?.cadence ?: RecurringBillCadence.MONTHLY) }
    var anchorYear by remember(existing) { mutableStateOf((current?.anchorDate?.year ?: 2026).toString()) }
    var anchorMonth by remember(existing) { mutableStateOf((current?.anchorDate?.month ?: 1).toString()) }
    var anchorDay by remember(existing) { mutableStateOf((current?.anchorDate?.day ?: 1).toString()) }
    var amountKind by remember(existing) { mutableStateOf(current?.amountKind ?: RecurringBillAmountKind.ESTIMATED) }
    var amountText by remember(existing) {
        mutableStateOf(
            current?.fixedAmount?.let { darkRecurringBillMinorInputText(it.minorUnits, it.currency) } ?: "",
        )
    }
    var handlingMode by remember(existing) {
        mutableStateOf(
            if (current?.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED) {
                RecurringBillHandlingMode.REMIND_ONLY
            } else {
                current?.handlingMode ?: RecurringBillHandlingMode.REMIND_ONLY
            },
        )
    }
    var paymentAccountId by remember(existing) { mutableStateOf(current?.paymentAccountId?.value ?: "") }
    var categoryId by remember(existing) { mutableStateOf(current?.categoryId?.value ?: "") }
    var note by remember(existing) { mutableStateOf(current?.note ?: "") }

    Text(
        text = if (existing == null) "新增周期计划" else "编辑周期计划",
        color = colors.ink,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
    DarkMineNotice(text = "默认仅提醒，不会自动记账；月末锚点回退规则：1/31→2/28/29→3/31")
    if (existing == null) {
        MochiTextField(
            value = planId,
            onValueChange = { planId = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "计划编号，例如 rent",
            singleLine = true,
        )
    }
    MochiTextField(
        value = name,
        onValueChange = { name = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = "计划名称，例如 房租",
        singleLine = true,
    )
    Text(text = "周期", color = colors.muted, fontSize = 12.sp)
    MochiChipGroup(wrap = true) {
        RecurringBillCadence.entries.forEach { option ->
            MochiChip(
                label = darkRecurringBillCadenceLabel(option),
                selected = cadence == option,
                onClick = { cadence = option },
            )
        }
    }
    Text(text = "锚点日期（决定每月/每年日期，2 月按月末回退）", color = colors.muted, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MochiTextField(
            value = anchorYear,
            onValueChange = { anchorYear = it.filter { ch -> ch in '0'..'9' }.take(4) },
            modifier = Modifier.weight(1f),
            placeholder = "年",
            singleLine = true,
        )
        MochiTextField(
            value = anchorMonth,
            onValueChange = { anchorMonth = it.filter { ch -> ch in '0'..'9' }.take(2) },
            modifier = Modifier.weight(1f),
            placeholder = "月",
            singleLine = true,
        )
        MochiTextField(
            value = anchorDay,
            onValueChange = { anchorDay = it.filter { ch -> ch in '0'..'9' }.take(2) },
            modifier = Modifier.weight(1f),
            placeholder = "日",
            singleLine = true,
        )
    }
    Text(text = "月末锚点示例：1/31→2/28/29→3/31", color = colors.muted, fontSize = 12.sp)
    Text(text = "金额类型", color = colors.muted, fontSize = 12.sp)
    MochiChipGroup(wrap = true) {
        MochiChip(
            label = "固定金额",
            selected = amountKind == RecurringBillAmountKind.FIXED,
            onClick = { amountKind = RecurringBillAmountKind.FIXED },
        )
        MochiChip(
            label = "估算金额",
            selected = amountKind == RecurringBillAmountKind.ESTIMATED,
            onClick = {
                amountKind = RecurringBillAmountKind.ESTIMATED
                amountText = ""
            },
        )
    }
    if (amountKind == RecurringBillAmountKind.FIXED) {
        MochiTextField(
            value = if (masked) maskAmountText(amountText) else amountText,
            onValueChange = { value -> if (!masked) amountText = value },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "金额（${currency.code}，保留 ${currency.precision} 位小数）",
            singleLine = true,
        )
        Text(
            text = "固定金额才可能开启自动记账",
            color = colors.muted,
            fontSize = 12.sp,
        )
    } else {
        DarkMineNotice(text = "估算金额永不自动记账，仅提醒或转草稿")
    }
    Text(text = "处理方式", color = colors.muted, fontSize = 12.sp)
    MochiChipGroup(wrap = true) {
        MochiChip(
            label = "仅提醒",
            selected = handlingMode == RecurringBillHandlingMode.REMIND_ONLY,
            onClick = { handlingMode = RecurringBillHandlingMode.REMIND_ONLY },
        )
        MochiChip(
            label = "转草稿",
            selected = handlingMode == RecurringBillHandlingMode.DRAFT,
            onClick = { handlingMode = RecurringBillHandlingMode.DRAFT },
        )
    }
    MochiTextField(
        value = paymentAccountId,
        onValueChange = { paymentAccountId = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = "付款账户 ID",
        singleLine = true,
    )
    MochiTextField(
        value = categoryId,
        onValueChange = { categoryId = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = "分类 ID",
        singleLine = true,
    )
    MochiTextField(
        value = note,
        onValueChange = { note = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = "备注",
        singleLine = true,
    )
    if (existing != null) {
        val gate = darkRecurringBillAutoPostGatePresentation(existing.plan, existing.readiness)
        DarkMineNotice(text = gate.warning)
        Text(
            text = if (gate.currentlyAuthorized) "自动记账：已授权开启" else "自动记账：默认关闭",
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (gate.blockingGateLabels.isNotEmpty()) {
            Text(
                text = "开启条件未满足：${gate.blockingGateLabels.joinToString("、")}",
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkPrimaryButton(
                text = "开启自动记账",
                enabled = !busy && gate.canEnable,
                onClick = { onSetAutoPost(existing.plan.planId, existing.plan.currentRevision, true) },
                modifier = Modifier.weight(1f),
            )
            DarkSecondaryButton(
                text = "关闭自动记账授权",
                enabled = !busy && gate.canDisable,
                onClick = { onSetAutoPost(existing.plan.planId, existing.plan.currentRevision, false) },
                modifier = Modifier.weight(1f),
            )
        }
    } else {
        DarkMineNotice(text = DARK_RECURRING_BILL_AUTO_POST_WARNING)
        DarkMineNotice(text = "新计划默认关闭自动记账，保存后可单独申请授权")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DarkSecondaryButton(
            text = "取消",
            enabled = !busy,
            onClick = onCancel,
            modifier = Modifier.weight(1f),
        )
        DarkPrimaryButton(
            text = "保存计划",
            enabled = !busy,
            onClick = {
                val year = anchorYear.toIntOrNull()
                val month = anchorMonth.toIntOrNull()
                val day = anchorDay.toIntOrNull()
                val anchor =
                    if (year != null && month != null && day != null) {
                        runCatching { RecurringBillDate(year, month, day) }.getOrNull()
                    } else {
                        null
                    }
                if (anchor == null) {
                    onInvalid("请填写有效的锚点日期")
                    return@DarkPrimaryButton
                }
                val parsedAmount =
                    if (amountKind == RecurringBillAmountKind.FIXED) {
                        darkRecurringBillParseMinor(amountText, currency.precision)
                    } else {
                        null
                    }
                if (amountKind == RecurringBillAmountKind.FIXED &&
                    (parsedAmount == null || parsedAmount <= 0L || masked)
                ) {
                    onInvalid(if (masked) "金额已隐藏，请先关闭金额遮罩后再编辑" else "请填写有效的固定金额")
                    return@DarkPrimaryButton
                }
                if (name.isBlank() || (existing == null && planId.isBlank()) || paymentAccountId.isBlank() || categoryId.isBlank()) {
                    onInvalid("请填写计划名称、付款账户与分类")
                    return@DarkPrimaryButton
                }
                val effectiveFrom = current?.effectiveFrom ?: anchor
                val normalizedCadence = cadence
                val input =
                    RecurringBillPlanInput(
                        ledgerId = ledgerId,
                        planId = RecurringBillPlanId(existing?.plan?.planId?.value ?: planId.trim()),
                        name = name.trim(),
                        cadence = normalizedCadence,
                        anchorDate = anchor,
                        amountKind = amountKind,
                        fixedAmount =
                            parsedAmount?.let {
                                com.unifiedledger.domain.Money
                                    .ofMinor(it, currency)
                            },
                        currency = currency,
                        handlingMode = handlingMode,
                        autoPostAuthorized = false,
                        paused = current?.paused ?: false,
                        effectiveFrom = effectiveFrom,
                        effectiveUntil = current?.effectiveUntil,
                        paymentAccountId = com.unifiedledger.domain.AccountId(paymentAccountId.trim()),
                        categoryId = com.unifiedledger.domain.CategoryId(categoryId.trim()),
                        note = note,
                    )
                onSave(input, existing?.plan?.currentRevision)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun DarkRecurringBillOccurrenceSheet(
    view: RecurringBillOccurrenceView,
    masked: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onCreateDraft: () -> Unit,
    onSkip: () -> Unit,
    onOpenReview: () -> Unit,
    onUnlink: (String) -> Unit,
    onLinkTransaction: (TransactionId) -> Unit,
    onExecuteAutoPost: () -> Unit,
    onRecheckAutoPost: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    var transactionIdText by remember(view.occurrence.key.value) { mutableStateOf("") }
    val occurrence = view.occurrence
    val activeLink = view.links.firstOrNull { it.state == RecurringBillOccurrenceLinkState.ACTIVE }
    val pendingCandidates = view.candidates.count { it.state == RecurringBillMatchCandidateState.PENDING }
    Text(text = "周期发生项 · ${view.planName}", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Text(text = "日期：${occurrence.scheduledDate.toIsoString()}", color = colors.muted, fontSize = 13.sp)
    Text(
        text = "状态：${darkRecurringBillStageCopy(occurrence.stage, occurrence.isOverdueNoBackfill)}",
        color = if (occurrence.isOverdueNoBackfill) colors.signal else colors.muted,
        fontSize = 13.sp,
    )
    if (occurrence.stage == RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW ||
        occurrence.isOverdueNoBackfill
    ) {
        DarkMineNotice(text = DARK_RECURRING_BILL_OVERDUE_COPY, error = true)
    }
    Text(
        text = "金额：${darkRecurringBillMaskedAmount(view.revision.fixedAmount, masked)}",
        color = colors.ink,
        fontSize = 13.sp,
        modifier = if (masked) Modifier.clearAndSetSemantics {} else Modifier,
    )
    Text(
        text = "处理方式：${darkRecurringBillHandlingLabel(view.revision.handlingMode)} · 锚点 ${view.revision.anchorDate.toIsoString()}",
        color = colors.muted,
        fontSize = 12.sp,
    )
    view.openDraft?.let { draft ->
        DarkMineNotice(text = "草稿状态：${darkRecurringBillDraftStateLabel(draft.state)}")
    }
    view.autoPostAttempt?.let { attempt ->
        Text(
            text = "自动记账尝试：${attempt.state.name} · 请求 ${attempt.requestId}",
            color = colors.muted,
            fontSize = 12.sp,
        )
    }
    val allowsHandling =
        darkRecurringBillStageAllowsManualHandlingWithoutBackfill(occurrence.stage) && activeLink == null
    if (pendingCandidates > 0) {
        DarkMineNotice(text = "有 $pendingCandidates 笔候选匹配，需逐笔确认，不会自动关联")
        DarkSecondaryButton(
            text = "核对候选匹配",
            enabled = !busy,
            onClick = onOpenReview,
        )
    }
    if (activeLink != null) {
        Text(text = "已关联流水：${activeLink.transactionId.value}", color = colors.muted, fontSize = 12.sp)
        DarkSecondaryButton(
            text = "取消关联（不会自动补记）",
            enabled = !busy,
            onClick = { onUnlink(activeLink.linkId) },
        )
    }
    if (!occurrence.isOverdueNoBackfill && allowsHandling) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkSecondaryButton(
                text = "转为草稿",
                enabled = !busy && occurrence.stage != RecurringBillOccurrenceStage.DRAFT_READY,
                onClick = onCreateDraft,
                modifier = Modifier.weight(1f),
            )
            DarkSecondaryButton(
                text = "跳过本期",
                enabled = !busy,
                onClick = onSkip,
                modifier = Modifier.weight(1f),
            )
        }
    } else if (occurrence.isOverdueNoBackfill && allowsHandling) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkSecondaryButton(
                text = "转为草稿（不自动补记）",
                enabled = !busy,
                onClick = onCreateDraft,
                modifier = Modifier.weight(1f),
            )
            DarkSecondaryButton(
                text = "跳过本期",
                enabled = !busy,
                onClick = onSkip,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (allowsHandling) {
        Text(text = "手动关联已有流水（不会新建流水）", color = colors.muted, fontSize = 12.sp)
        MochiTextField(
            value = transactionIdText,
            onValueChange = { transactionIdText = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = "输入已有流水编号",
            singleLine = true,
        )
        DarkSecondaryButton(
            text = "关联这一笔",
            enabled = !busy && transactionIdText.isNotBlank(),
            onClick = { onLinkTransaction(TransactionId(transactionIdText.trim())) },
        )
    }
    if (!occurrence.isOverdueNoBackfill &&
        occurrence.stage == RecurringBillOccurrenceStage.DUE_REMINDER &&
        occurrence.autoPostEligible &&
        view.revision.handlingMode == RecurringBillHandlingMode.AUTO_POST_AUTHORIZED &&
        view.revision.autoPostAuthorized
    ) {
        DarkPrimaryButton(
            text = "执行自动记账",
            enabled = !busy,
            onClick = onExecuteAutoPost,
        )
    }
    if (occurrence.stage == RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN) {
        DarkMineNotice(
            text = "入账状态未知，本期已冻结且不会自动重试；请核对同一请求编号的原始入账结果",
            error = true,
        )
        DarkSecondaryButton(
            text = "核对原请求",
            enabled = !busy,
            onClick = onRecheckAutoPost,
        )
    }
    DarkSecondaryButton(text = "返回列表", enabled = true, onClick = onBack)
}

@Composable
internal fun DarkRecurringBillMatchReviewScreen(
    view: RecurringBillOccurrenceView,
    masked: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onLink: (candidateId: String, transactionId: TransactionId) -> Unit,
    onRejectCandidate: (candidateId: String) -> Unit,
    onRejectAll: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val model = darkRecurringBillMatchReview(view)
    Text(text = "核对候选匹配", color = colors.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    Text(
        text = "${view.planName} · ${view.occurrence.scheduledDate.toIsoString()}",
        color = colors.muted,
        fontSize = 13.sp,
    )
    Text(
        text = "金额：${darkRecurringBillMaskedAmount(view.revision.fixedAmount, masked)}",
        color = colors.ink,
        fontSize = 13.sp,
        modifier = if (masked) Modifier.clearAndSetSemantics {} else Modifier,
    )
    model.multiCandidateNotice?.let { copy ->
        DarkMineNotice(text = copy)
    }
    if (model.candidates.isEmpty()) {
        DarkMineNotice(text = "没有待核对的候选匹配")
    }
    model.candidates.forEachIndexed { index, candidate ->
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "候选 ${index + 1} · ${candidate.evidenceLabel}",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            if (candidate.transactionId != null) {
                Text(text = "对应流水：${candidate.transactionId.value}", color = colors.muted, fontSize = 12.sp)
            }
            if (candidate.importCandidateId != null) {
                Text(text = "对应导入候选：${candidate.importCandidateId}", color = colors.muted, fontSize = 12.sp)
            }
            if (candidate.isSettledImportReview) {
                DarkMineNotice(text = "可能与已记账流水重复。若是同一笔，请到账户对账核对；只有确认是另一笔实际交易，才标记并重新导入。")
            }
            if (candidate.isAmountOnly) {
                Text(text = "仅金额相近，必须由你核对后显式处理，不会被自动选中", color = colors.signal, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkPrimaryButton(
                    text = model.linkActionLabel,
                    enabled = !busy && candidate.selectableForLink,
                    onClick = {
                        val transactionId = candidate.transactionId
                        if (transactionId != null) onLink(candidate.candidateId, transactionId)
                    },
                    modifier = Modifier.weight(1f),
                )
                DarkSecondaryButton(
                    text = if (candidate.isSettledImportReview) "确认是另一笔" else model.rejectActionLabel,
                    enabled = !busy && candidate.state == RecurringBillMatchCandidateState.PENDING,
                    onClick = { onRejectCandidate(candidate.candidateId) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    DarkSecondaryButton(
        text = model.rejectActionLabel,
        enabled = !busy && model.candidates.any { !it.isSettledImportReview && it.state == RecurringBillMatchCandidateState.PENDING },
        onClick = onRejectAll,
    )
    DarkSecondaryButton(text = "返回", enabled = true, onClick = onBack)
}
