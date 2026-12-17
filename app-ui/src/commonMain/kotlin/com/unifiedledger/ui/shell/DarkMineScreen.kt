package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportIntakePipelineOutcome
import com.unifiedledger.ui.ImportIntakeSessionSummary
import com.unifiedledger.ui.PickedImportFile
import com.unifiedledger.ui.importIntakeSessionLines
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Round 4 「我的」 screen: import entry + pending-confirmation candidates. All ledger work stays
// behind [DarkImportGateway]; this file only holds presentation state and renders the dark cards.
// Import never auto-confirms: a candidate is only booked after the explicit 「确认入账」 tap, and an
// UnknownCommit keeps its exact ImportCandidateConfirmRequest for the inline 「核对状态」 replay.

@Composable
internal fun DarkMineScreen(
    gateway: DarkImportGateway?,
    onBack: () -> Unit,
    onConfirmSuccess: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val controller = remember(gateway) { DarkMineController(gateway, onConfirmSuccess) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(gateway) {
        controller.load()
    }
    DisposableEffect(gateway, scope) {
        val unbind =
            gateway?.subscribePickResults { result ->
                scope.launch { controller.handlePickResult(result) }
            } ?: {}
        onDispose { unbind() }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkMineTopBar(onBack = onBack)
        DarkMineContent(
            controller = controller,
            onLaunchPick = { format -> controller.beginPick(format) },
            onRefresh = { scope.launch { controller.loadPending() } },
            onLoadMore = { scope.launch { controller.loadMore() } },
            onConfirm = { item -> scope.launch { controller.confirmCandidate(item) } },
            onRecheck = { item -> scope.launch { controller.recheckUnknown(item) } },
            onIgnore = { item -> scope.launch { controller.ignoreCandidate(item) } },
        )
    }
}

@Composable
private fun DarkMineTopBar(onBack: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = DARK_MINE_LABEL,
            color = colors.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkMineContent(
    controller: DarkMineController,
    onLaunchPick: (ImportFormatId) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onConfirm: (DarkImportCandidateItem) -> Unit,
    onRecheck: (DarkImportCandidateItem) -> Unit,
    onIgnore: (DarkImportCandidateItem) -> Unit,
) {
    val nextCursor = controller.nextAfterCandidateId
    LazyColumn(
        modifier = Modifier.fillMaxSize().fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "dark-import-card") {
            DarkImportCard(controller = controller, onLaunchPick = onLaunchPick)
        }
        item(key = "dark-pending-header") {
            DarkPendingHeader(
                count = controller.pendingItems.size,
                loading = controller.pendingLoading,
                onRefresh = onRefresh,
            )
        }
        controller.pendingError?.let { error ->
            item(key = "dark-pending-error") {
                DarkMineNotice(text = error, error = true)
            }
        }
        if (controller.pendingLoading && controller.pendingItems.isEmpty()) {
            item(key = "dark-pending-loading") {
                DarkMineNotice(text = "正在读取待确认候选…")
            }
        } else if (!controller.pendingLoading && controller.pendingError == null && controller.pendingItems.isEmpty()) {
            item(key = "dark-pending-empty") {
                DarkMineNotice(text = "暂无待确认候选，先导入一份账单吧。")
            }
        }
        items(controller.pendingItems, key = { it.candidateId.value }) { item ->
            DarkCandidateCard(
                item = item,
                decision = controller.decisionFor(item.candidateId),
                accounts = controller.accounts,
                expenseCategories = controller.expenseCategories,
                incomeCategories = controller.incomeCategories,
                confirmBusy = item.candidateId in controller.confirmBusyIds,
                ignoreBusy = item.candidateId in controller.ignoreBusyIds,
                recheckBusy = item.candidateId in controller.recheckBusyIds,
                hasUnknown = controller.unknownRequests.containsKey(item.candidateId),
                message = controller.itemMessages[item.candidateId],
                onSelectCategory = { categoryId -> controller.selectCategory(item.candidateId, categoryId) },
                onSelectAccount = { slot, accountId -> controller.selectAccount(item.candidateId, slot, accountId) },
                onConfirm = { onConfirm(item) },
                onRecheck = { onRecheck(item) },
                onIgnore = { onIgnore(item) },
            )
        }
        if (nextCursor != null) {
            item(key = "dark-pending-more") {
                DarkSecondaryButton(
                    text = if (controller.pendingLoading) "正在加载更多…" else "加载更多",
                    enabled = !controller.pendingLoading,
                    onClick = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun DarkImportCard(
    controller: DarkMineController,
    onLaunchPick: (ImportFormatId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "账单导入",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "选择账单格式后挑选文件；导入后先进入待确认，不会自动入账。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (controller.formats.isEmpty()) {
            Text(
                text = "当前没有可用的账单格式。",
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            DarkFormatChipRow(
                formats = controller.formats,
                selectedFormatId = controller.selectedFormatId,
                onSelect = controller::selectFormat,
            )
        }
        val selected = controller.selectedFormatId
        DarkPrimaryButton(
            text = if (controller.importing) "正在读取账单…" else "选择账单文件导入",
            enabled = !controller.importing && selected != null,
            onClick = { selected?.let(onLaunchPick) },
        )
        controller.importMessage?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        controller.intakeSummaryLines.forEach { line ->
            Text(
                text = line,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkFormatChipRow(
    formats: List<DarkImportFormatOption>,
    selectedFormatId: ImportFormatId?,
    onSelect: (ImportFormatId) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        formats.forEach { option ->
            DarkChip(
                text = option.label,
                selected = option.formatId == selectedFormatId,
                enabled = option.available,
                onClick = { onSelect(option.formatId) },
            )
        }
    }
}

@Composable
private fun DarkPendingHeader(
    count: Int,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "待确认候选（$count）",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (loading) "读取中…" else "刷新",
            color = if (loading) colors.faint else colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !loading, role = Role.Button, onClick = onRefresh)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun DarkCandidateCard(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    confirmBusy: Boolean,
    ignoreBusy: Boolean,
    recheckBusy: Boolean,
    hasUnknown: Boolean,
    message: String?,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onConfirm: () -> Unit,
    onRecheck: () -> Unit,
    onIgnore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DarkCandidateHeader(item = item)
        DarkCandidateBadges(item = item)
        item.statusHint?.let { hint ->
            Text(
                text = hint,
                color = if (item.canConfirm) colors.muted else colors.signal,
                fontSize = 12.sp,
            )
        }
        if (item.canConfirm && item.routeSequence == null && !hasUnknown) {
            DarkCandidateSelectors(
                item = item,
                decision = decision,
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                onSelectCategory = onSelectCategory,
                onSelectAccount = onSelectAccount,
            )
        }
        if (item.canConfirm && item.routeSequence != null) {
            Text(
                text = "按已存路线 #${item.routeSequence} 确认",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        message?.let { text ->
            Text(
                text = text,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        DarkCandidateActions(
            item = item,
            confirmBusy = confirmBusy,
            ignoreBusy = ignoreBusy,
            recheckBusy = recheckBusy,
            hasUnknown = hasUnknown,
            onConfirm = onConfirm,
            onRecheck = onRecheck,
            onIgnore = onIgnore,
        )
    }
}

@Composable
private fun DarkCandidateHeader(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.summaryText?.takeIf { it.isNotBlank() } ?: "（无商户/商品摘要）",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${item.timeText} · ${item.directionLabel} · ${item.candidateKindLabel}",
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = item.amountText,
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkCandidateBadges(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    val statusColor =
        when (item.status) {
            DarkImportCandidateStatus.CONFIRMABLE -> colors.green
            DarkImportCandidateStatus.SUSPECTED_DUPLICATE -> colors.amber
            DarkImportCandidateStatus.INCOMPLETE -> colors.signal
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBadge(text = item.statusLabel, color = statusColor)
        item.duplicateStatusLabel?.let { label ->
            DarkBadge(text = label, color = colors.amber)
        }
    }
}

@Composable
private fun DarkCandidateSelectors(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (item.needsCategory) {
            val categories = if (item.usesIncomeCategory) incomeCategories else expenseCategories
            if (categories.isEmpty()) {
                Text(
                    text = "暂无可选分类",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                DarkOptionChips(
                    title = "分类",
                    options = categories.map { category -> DarkOptionChipEntry(category.categoryId.value, category.label) },
                    selectedKey = decision.categoryId?.value,
                    onSelect = { key -> onSelectCategory(CategoryId(key)) },
                )
            }
        }
        item.accountSlots.forEach { slot ->
            val slotOptions = accounts.filter { account -> account.kind == slot.accountKind }
            if (slotOptions.isEmpty()) {
                Text(
                    text = "${slot.label}：暂无可选账户",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                DarkOptionChips(
                    title = slot.label,
                    options = slotOptions.map { account -> DarkOptionChipEntry(account.accountId.value, account.label) },
                    selectedKey = decision.accountIdFor(slot)?.value,
                    onSelect = { key -> onSelectAccount(slot, AccountId(key)) },
                )
            }
        }
    }
}

private data class DarkOptionChipEntry(
    val key: String,
    val label: String,
)

@Composable
private fun DarkOptionChips(
    title: String,
    options: List<DarkOptionChipEntry>,
    selectedKey: String?,
    onSelect: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 11.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { option ->
                DarkChip(
                    text = option.label,
                    selected = option.key == selectedKey,
                    onClick = { onSelect(option.key) },
                )
            }
        }
    }
}

@Composable
private fun DarkCandidateActions(
    item: DarkImportCandidateItem,
    confirmBusy: Boolean,
    ignoreBusy: Boolean,
    recheckBusy: Boolean,
    hasUnknown: Boolean,
    onConfirm: () -> Unit,
    onRecheck: () -> Unit,
    onIgnore: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasUnknown) {
            DarkPrimaryButton(
                text = if (recheckBusy) "核对中…" else "核对状态",
                enabled = !recheckBusy,
                onClick = onRecheck,
                modifier = Modifier.weight(1f),
            )
        } else if (item.canConfirm) {
            DarkPrimaryButton(
                text = if (confirmBusy) "入账中…" else "确认入账",
                enabled = !confirmBusy,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
            DarkSecondaryButton(
                text = if (ignoreBusy) "忽略中…" else "忽略",
                enabled = !ignoreBusy && !confirmBusy,
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
            )
        } else {
            DarkSecondaryButton(
                text = if (ignoreBusy) "忽略中…" else "忽略",
                enabled = !ignoreBusy,
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkBadge(
    text: String,
    color: Color,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(DarkLedgerTheme.colors.surface2)
                .border(1.dp, color, shape)
                .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkChip(
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color =
                when {
                    !enabled -> colors.faint
                    selected -> colors.accentText
                    else -> colors.ink2
                },
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun DarkPrimaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(if (enabled) colors.accent else colors.surface3)
                .border(1.dp, if (enabled) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentOn else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkSecondaryButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentText else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkMineNotice(
    text: String,
    error: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = if (error) colors.signal else colors.muted,
        fontSize = 12.sp,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun DarkImportConfirmDecision.accountIdFor(slot: DarkImportAccountSlot): AccountId? =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> fundingAccountId
        DarkImportAccountSlot.CREDIT -> creditLiabilityAccountId
        DarkImportAccountSlot.FROM -> fromAccountId
        DarkImportAccountSlot.TO -> toAccountId
        DarkImportAccountSlot.ASSET -> assetAccountId
    }

// ------------------------------------------------------------------ presentation state controller

internal fun darkImportIntakeSummaryLines(
    displayName: String,
    result: DarkImportIntakeResult,
): List<String> =
    when (result) {
        is DarkImportIntakeResult.Intaken ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = result.sessionInputRef.orEmpty(),
                    outcome = ImportIntakePipelineOutcome.Intaken(result.outcome),
                ),
            )
        is DarkImportIntakeResult.ExceedsLimit ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = "",
                    outcome = ImportIntakePipelineOutcome.ReadExceedsLimit(result.actualBytes),
                ),
            )
        is DarkImportIntakeResult.ReadFailed ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = "",
                    outcome = ImportIntakePipelineOutcome.ReadFailed(result.reason),
                ),
            )
        is DarkImportIntakeResult.Unavailable -> listOf(result.message)
    }

internal class DarkMineController(
    private val gateway: DarkImportGateway?,
    private val onConfirmSuccess: () -> Unit = {},
) {
    var formats by mutableStateOf<List<DarkImportFormatOption>>(emptyList())
        private set
    var selectedFormatId by mutableStateOf<ImportFormatId?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    var importMessage by mutableStateOf<String?>(null)
        private set
    var intakeSummaryLines by mutableStateOf<List<String>>(emptyList())
        private set
    var pendingItems by mutableStateOf<List<DarkImportCandidateItem>>(emptyList())
        private set
    var accounts by mutableStateOf<List<DarkImportAccountOption>>(emptyList())
        private set
    var expenseCategories by mutableStateOf<List<DarkImportCategoryOption>>(emptyList())
        private set
    var incomeCategories by mutableStateOf<List<DarkImportCategoryOption>>(emptyList())
        private set
    var pendingLoading by mutableStateOf(false)
        private set
    var pendingError by mutableStateOf<String?>(null)
        private set
    var nextAfterCandidateId by mutableStateOf<String?>(null)
        private set
    var drafts by mutableStateOf<Map<ImportCandidateId, DarkImportConfirmDecision>>(emptyMap())
        private set
    var confirmBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var ignoreBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var recheckBusyIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var unknownRequests by mutableStateOf<Map<ImportCandidateId, ImportCandidateConfirmRequest>>(emptyMap())
        private set
    var itemMessages by mutableStateOf<Map<ImportCandidateId, String>>(emptyMap())
        private set
    var activePickFormatId by mutableStateOf<ImportFormatId?>(null)
        private set
    private var pendingSessionInputRef: String? = null

    suspend fun load() {
        loadFormats()
        loadPending()
    }

    suspend fun loadFormats() {
        val currentGateway = gateway
        formats =
            if (currentGateway == null) {
                emptyList()
            } else {
                try {
                    currentGateway.availableFormats()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    emptyList()
                }
            }
        val selected = selectedFormatId
        if (selected == null || formats.none { it.formatId == selected && it.available }) {
            selectedFormatId = formats.firstOrNull { it.available }?.formatId
        }
    }

    fun selectFormat(formatId: ImportFormatId) {
        if (formats.any { it.formatId == formatId && it.available }) {
            selectedFormatId = formatId
        }
    }

    fun beginPick(format: ImportFormatId): Boolean {
        val currentGateway =
            gateway
                ?: run {
                    importMessage = "当前版本暂不支持导入账单"
                    return false
                }
        activePickFormatId = format
        val launched =
            try {
                currentGateway.launchFilePick(format)
            } catch (failure: Exception) {
                false
            }
        if (!launched) {
            activePickFormatId = null
            importMessage = "打不开文件选择器，请稍后再试"
        }
        return launched
    }

    suspend fun handlePickResult(result: ImportFilePickResult) {
        when (result) {
            is ImportFilePickResult.Picked -> {
                val format = activePickFormatId ?: selectedFormatId
                activePickFormatId = null
                if (format == null) {
                    importMessage = "请先选择账单格式"
                } else {
                    runIntake(format, result.file)
                }
            }
            ImportFilePickResult.Cancelled -> {
                activePickFormatId = null
                importMessage = "已取消选择文件"
            }
            is ImportFilePickResult.Failed -> {
                activePickFormatId = null
                importMessage = "打不开文件选择器，请稍后再试"
            }
        }
    }

    private suspend fun runIntake(
        format: ImportFormatId,
        file: PickedImportFile,
    ) {
        val currentGateway = gateway ?: return
        importing = true
        importMessage = null
        intakeSummaryLines = emptyList()
        val result =
            try {
                currentGateway.intakePickedFile(format, file)
            } catch (cancelled: CancellationException) {
                importing = false
                throw cancelled
            } catch (failure: Exception) {
                DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
            }
        importing = false
        intakeSummaryLines = darkImportIntakeSummaryLines(file.displayName, result)
        when (result) {
            is DarkImportIntakeResult.Intaken -> {
                importMessage = null
                loadPending(sessionInputRef = result.sessionInputRef)
            }
            is DarkImportIntakeResult.ExceedsLimit,
            is DarkImportIntakeResult.ReadFailed,
            is DarkImportIntakeResult.Unavailable,
            -> importMessage = intakeSummaryLines.lastOrNull() ?: "导入失败，请稍后再试"
        }
    }

    suspend fun loadPending(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
        append: Boolean = false,
    ) {
        val currentGateway = gateway ?: return
        pendingLoading = true
        if (!append) pendingError = null
        val result =
            try {
                currentGateway.loadPendingCandidates(sessionInputRef, afterCandidateId)
            } catch (cancelled: CancellationException) {
                pendingLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkImportPendingPageResult.Unavailable("暂时读不到待确认候选，请稍后再试")
            }
        pendingLoading = false
        when (result) {
            is DarkImportPendingPageResult.Loaded -> {
                if (afterCandidateId == null) pendingSessionInputRef = sessionInputRef
                pendingError = null
                pendingItems =
                    if (append) {
                        (pendingItems + result.items).distinctBy { it.candidateId }
                    } else {
                        result.items
                    }
                accounts = result.accounts
                expenseCategories = result.expenseCategories
                incomeCategories = result.incomeCategories
                nextAfterCandidateId = result.nextAfterCandidateId
                val defaults = result.items.associate { item -> item.candidateId to item.defaultDecision }
                drafts = defaults + drafts
            }
            is DarkImportPendingPageResult.Unavailable -> {
                if (!append || pendingItems.isEmpty()) pendingError = result.message
                if (!append) nextAfterCandidateId = null
            }
        }
    }

    suspend fun loadMore() {
        val cursor = nextAfterCandidateId ?: return
        loadPending(
            sessionInputRef = pendingSessionInputRef,
            afterCandidateId = cursor,
            append = true,
        )
    }

    fun decisionFor(candidateId: ImportCandidateId): DarkImportConfirmDecision =
        drafts[candidateId]
            ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.defaultDecision
            ?: DarkImportConfirmDecision()

    fun selectCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        drafts = drafts + (candidateId to decisionFor(candidateId).copy(categoryId = categoryId))
        clearItemMessage(candidateId)
    }

    fun selectAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) {
        val current = decisionFor(candidateId)
        val next =
            when (slot) {
                DarkImportAccountSlot.FUNDING -> current.copy(fundingAccountId = accountId)
                DarkImportAccountSlot.CREDIT -> current.copy(creditLiabilityAccountId = accountId)
                DarkImportAccountSlot.FROM -> current.copy(fromAccountId = accountId)
                DarkImportAccountSlot.TO -> current.copy(toAccountId = accountId)
                DarkImportAccountSlot.ASSET -> current.copy(assetAccountId = accountId)
            }
        drafts = drafts + (candidateId to next)
        clearItemMessage(candidateId)
    }

    fun clearItemMessage(candidateId: ImportCandidateId) {
        if (itemMessages.containsKey(candidateId)) {
            itemMessages = itemMessages - candidateId
        }
    }

    suspend fun confirmCandidate(item: DarkImportCandidateItem) {
        val candidateId = item.candidateId
        if (candidateId in confirmBusyIds || candidateId in recheckBusyIds || candidateId in ignoreBusyIds) return
        if (unknownRequests.containsKey(candidateId)) {
            recheckUnknown(item)
            return
        }
        val currentGateway =
            gateway
                ?: run {
                    setItemMessage(candidateId, "当前版本暂不支持确认入账")
                    return
                }
        if (!item.canConfirm) {
            setItemMessage(candidateId, item.statusHint ?: "该明细当前不可确认")
            return
        }
        confirmBusyIds = confirmBusyIds + candidateId
        clearItemMessage(candidateId)
        val result =
            try {
                currentGateway.confirmCandidate(candidateId, decisionFor(candidateId), existingRequest = null)
            } catch (cancelled: CancellationException) {
                confirmBusyIds = confirmBusyIds - candidateId
                throw cancelled
            } catch (failure: Exception) {
                DarkImportConfirmResult.Rejected("暂时无法确认入账，请稍后再试")
            }
        confirmBusyIds = confirmBusyIds - candidateId
        handleConfirmResult(item, result)
    }

    suspend fun recheckUnknown(item: DarkImportCandidateItem) {
        val candidateId = item.candidateId
        val existing =
            unknownRequests[candidateId]
                ?: run {
                    confirmCandidate(item)
                    return
                }
        if (candidateId in recheckBusyIds || candidateId in confirmBusyIds || candidateId in ignoreBusyIds) return
        val currentGateway =
            gateway
                ?: run {
                    setItemMessage(candidateId, "当前版本暂不支持确认入账")
                    return
                }
        recheckBusyIds = recheckBusyIds + candidateId
        clearItemMessage(candidateId)
        val result =
            try {
                currentGateway.confirmCandidate(candidateId, decisionFor(candidateId), existingRequest = existing)
            } catch (cancelled: CancellationException) {
                recheckBusyIds = recheckBusyIds - candidateId
                throw cancelled
            } catch (failure: Exception) {
                DarkImportConfirmResult.UnknownCommit(existing, "暂时无法核对入账状态，请稍后再试")
            }
        recheckBusyIds = recheckBusyIds - candidateId
        handleConfirmResult(item, result, recheck = true)
    }

    private fun handleConfirmResult(
        item: DarkImportCandidateItem,
        result: DarkImportConfirmResult,
        recheck: Boolean = false,
    ) {
        val candidateId = item.candidateId
        when (result) {
            is DarkImportConfirmResult.Accepted,
            is DarkImportConfirmResult.NoChange,
            -> {
                unknownRequests = unknownRequests - candidateId
                removeItem(candidateId)
                onConfirmSuccess()
            }
            is DarkImportConfirmResult.Rejected -> {
                if (recheck) {
                    unknownRequests = unknownRequests - candidateId
                }
                setItemMessage(candidateId, result.message)
            }
            is DarkImportConfirmResult.UnknownCommit -> {
                unknownRequests = unknownRequests + (candidateId to result.savedRequest)
                setItemMessage(candidateId, result.message)
            }
        }
    }

    suspend fun ignoreCandidate(item: DarkImportCandidateItem) {
        val candidateId = item.candidateId
        if (candidateId in ignoreBusyIds || candidateId in confirmBusyIds || candidateId in recheckBusyIds) return
        if (unknownRequests.containsKey(candidateId)) {
            setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否忽略")
            return
        }
        val currentGateway =
            gateway
                ?: run {
                    setItemMessage(candidateId, "当前版本暂不支持忽略这条候选")
                    return
                }
        ignoreBusyIds = ignoreBusyIds + candidateId
        clearItemMessage(candidateId)
        val result =
            try {
                currentGateway.ignoreCandidate(candidateId, item)
            } catch (cancelled: CancellationException) {
                ignoreBusyIds = ignoreBusyIds - candidateId
                throw cancelled
            } catch (failure: Exception) {
                DarkImportIgnoreResult.Failed("暂时无法忽略这条候选，请稍后再试")
            }
        ignoreBusyIds = ignoreBusyIds - candidateId
        when (result) {
            DarkImportIgnoreResult.Ignored -> removeItem(candidateId)
            is DarkImportIgnoreResult.Failed -> setItemMessage(candidateId, result.message)
        }
    }

    private fun removeItem(candidateId: ImportCandidateId) {
        pendingItems = pendingItems.filterNot { it.candidateId == candidateId }
        drafts = drafts - candidateId
        itemMessages = itemMessages - candidateId
    }

    private fun setItemMessage(
        candidateId: ImportCandidateId,
        message: String,
    ) {
        itemMessages = itemMessages + (candidateId to message)
    }
}
