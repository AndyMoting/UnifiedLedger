package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.LinearProgressIndicator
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
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.SelfEntryPrefill
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportIntakePipelineOutcome
import com.unifiedledger.ui.ImportIntakeSessionSummary
import com.unifiedledger.ui.PickedImportFile
import com.unifiedledger.ui.importCandidateMissingAccountSlots
import com.unifiedledger.ui.importExpenseAndIncomeFilterIncludes
import com.unifiedledger.ui.importIntakeSessionLines
import com.unifiedledger.ui.importReviewRowSelectedByDefault
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

// Round 4 「我的」 screen: import entry + pending-confirmation candidates. All ledger work stays
// behind [DarkImportGateway]; this file only holds presentation state and renders the dark cards.
// Import never auto-confirms: a candidate is only booked after the explicit 「确认入账」 tap, and an
// UnknownCommit keeps its exact ImportCandidateConfirmRequest for the inline 「核对状态」 replay.

internal fun dispatchDarkMineSystemBack(
    controller: DarkMineController,
    exportController: DarkReadableExportController,
    onBack: () -> Unit,
) {
    if (exportController.running) return
    when {
        controller.step == DarkMineStep.READABLE_EXPORT -> {
            if (!exportController.goBack()) controller.closeReadableExport()
        }
        !controller.goBackStep() -> onBack()
    }
}

@Composable
internal fun DarkMineScreen(
    gateway: DarkImportGateway?,
    onBack: () -> Unit,
    onConfirmSuccess: (YearMonth?) -> Unit = {},
    readGateway: DarkLedgerReadGateway? = null,
    onCatalogChanged: () -> Unit = {},
    onOpenLedgerMonth: (YearMonth) -> Unit = {},
    readableExportGateway: DarkReadableExportGateway? = null,
    // Retained with a default for source compatibility; the current shell caller does not consume it.
    onReadableExportRunningChange: (Boolean) -> Unit = {},
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
    backHandlerEnabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val controller =
        remember(gateway, readGateway) {
            DarkMineController(gateway, readGateway, onCatalogChanged, onConfirmSuccess)
        }
    val exportController =
        remember(readableExportGateway) {
            DarkReadableExportController(readableExportGateway)
        }
    val scope = rememberCoroutineScope()

    LaunchedEffect(gateway) {
        controller.load()
    }
    LaunchedEffect(exportController.running) {
        onReadableExportRunningChange(exportController.running)
    }
    DisposableEffect(gateway, scope) {
        val unbind =
            gateway?.subscribePickResults { result ->
                scope.launch { controller.handlePickResult(result) }
            } ?: {}
        onDispose { unbind() }
    }
    val handleBack: () -> Unit = {
        when {
            controller.step == DarkMineStep.READABLE_EXPORT -> {
                if (!exportController.goBack()) controller.closeReadableExport()
            }
            !controller.goBackStep() -> onBack()
        }
    }
    backHandler(backHandlerEnabled) {
        dispatchDarkMineSystemBack(controller, exportController, onBack)
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (controller.step == DarkMineStep.ENTRY) {
            DarkMineTopBar(onBack = handleBack)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (controller.step) {
                DarkMineStep.ENTRY ->
                    DarkMineContent(
                        controller = controller,
                        exportAvailable = readableExportGateway?.available == true,
                        onLaunchPick = { format -> controller.beginPick(format) },
                        onRefresh = { scope.launch { controller.loadPending() } },
                        onLoadMore = { scope.launch { controller.loadMore() } },
                        onConfirm = { item -> scope.launch { controller.confirmCandidate(item) } },
                        onRecheck = { item -> scope.launch { controller.recheckUnknown(item) } },
                        onIgnore = { item -> scope.launch { controller.ignoreCandidate(item) } },
                        onConfirmAll = { scope.launch { controller.confirmAllReadyPending() } },
                        onBootstrapCatalog = { scope.launch { controller.bootstrapCatalog() } },
                        onOpenReadableExport = controller::openReadableExport,
                    )

                DarkMineStep.ACCOUNT_LINK ->
                    DarkImportAccountLinkPanel(
                        controller = controller,
                        onBack = handleBack,
                        onSelectAccount = { key, id -> scope.launch { controller.selectAccountLink(key, id) } },
                        onCreateAndLink = { key, name, kind -> scope.launch { controller.createAndLinkAccount(key, name, kind) } },
                        onSelectUnlinkedDefaultAccount = controller::selectUnlinkedDefaultAccount,
                        onCreateUnlinkedAccount = { name, kind -> scope.launch { controller.createUnlinkedDefaultAccount(name, kind) } },
                        onClearCreateError = controller::clearInlineCreateError,
                        onRetry = { scope.launch { controller.retryAccountLinks() } },
                        onNext = { scope.launch { controller.proceedToPreview() } },
                    )

                DarkMineStep.PREVIEW ->
                    DarkImportPreviewPanel(
                        controller = controller,
                        onBack = handleBack,
                        onToggleSelected = controller::togglePreviewSelection,
                        onSelectAll = controller::selectAllPreview,
                        onToggleFilterUnbooked = controller::toggleFilterUnbooked,
                        onToggleFilterUnlinked = controller::toggleFilterUnlinkedAccounts,
                        onToggleFilterOnlyExpenseAndIncome = controller::toggleFilterOnlyExpenseAndIncome,
                        onToggleFilterUnselected = controller::toggleFilterUnselected,
                        onSelectCategory = controller::selectPreviewCategory,
                        onSelectAccount = controller::selectPreviewAccount,
                        onBatchAssignAccount = controller::batchSelectPreviewAccount,
                        onConfirmBatch = { scope.launch { controller.confirmBatch() } },
                        onRecheckUnknown = { scope.launch { controller.recheckUnknownBatchItem() } },
                        onContinueRemaining = { scope.launch { controller.continueRemainingBatch() } },
                        onOpenLedgerMonth = onOpenLedgerMonth,
                    )

                DarkMineStep.READABLE_EXPORT ->
                    DarkReadableExportPanel(
                        controller = exportController,
                        onBack = handleBack,
                    )
            }
        }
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
    exportAvailable: Boolean,
    onLaunchPick: (ImportFormatId) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onConfirm: (DarkImportCandidateItem) -> Unit,
    onRecheck: (DarkImportCandidateItem) -> Unit,
    onIgnore: (DarkImportCandidateItem) -> Unit,
    onConfirmAll: () -> Unit,
    onBootstrapCatalog: () -> Unit,
    onOpenReadableExport: () -> Unit,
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
        item(key = "dark-readable-export-card") {
            DarkReadableExportEntryCard(
                available = exportAvailable,
                onOpen = onOpenReadableExport,
            )
        }
        item(key = "dark-catalog-bootstrap") {
            DarkCatalogBootstrapCard(controller = controller, onBootstrap = onBootstrapCatalog)
        }
        item(key = "dark-pending-header") {
            DarkPendingHeader(
                count = controller.pendingItems.size,
                readyCount = controller.readyPendingCount,
                loading = controller.pendingLoading,
                busy = controller.confirmBusyIds.isNotEmpty(),
                onConfirmAll = onConfirmAll,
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
                text = darkImportFormatsEmptyHint(controller.formatsLoaded),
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
        if (controller.importing) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.surface3,
            )
        }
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
private fun DarkReadableExportEntryCard(
    available: Boolean,
    onOpen: () -> Unit,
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
        Text(
            text = "数据导出",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "把账目导出成表格文件，用于浏览与对账；导出不会改动账本。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "导出账目",
            enabled = available,
            onClick = onOpen,
        )
    }
}

@Composable
private fun DarkCatalogBootstrapCard(
    controller: DarkMineController,
    onBootstrap: () -> Unit,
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
        Text(
            text = "常用分类与账户",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "一键补齐日常记账常用的分类和账户，已存在的不会重复添加。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = if (controller.catalogBootstrapBusy) "正在补齐…" else "补齐常用分类与账户",
            enabled = !controller.catalogBootstrapBusy,
            onClick = onBootstrap,
        )
        controller.catalogBootstrapMessage?.let { message ->
            Text(
                text = message,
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
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
        emptyList<DarkImportFormatOption>().forEach { option ->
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
    readyCount: Int,
    loading: Boolean,
    busy: Boolean,
    onConfirmAll: () -> Unit,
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
        if (readyCount > 0) {
            Text(
                text = "一键确认（$readyCount 笔）",
                color = if (loading || busy) colors.faint else colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !loading && !busy, role = Role.Button, onClick = onConfirmAll)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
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
            val slotOptions = accounts.filter { account -> account.kind == slot.accountKind && account.active }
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
            modifier = Modifier.fillMaxWidth().horizontalScroll(state = rememberScrollState()),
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
internal fun DarkBadge(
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
internal fun DarkChip(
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
internal fun DarkPrimaryButton(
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
internal fun DarkSecondaryButton(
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
internal fun DarkMineNotice(
    text: String,
    error: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = if (error) colors.signal else colors.muted,
        fontSize = 12.sp,
        modifier = modifier.fillMaxWidth(),
    )
}

internal fun DarkImportConfirmDecision.accountIdFor(slot: DarkImportAccountSlot): AccountId? =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> fundingAccountId
        DarkImportAccountSlot.CREDIT -> creditLiabilityAccountId
        DarkImportAccountSlot.FROM -> fromAccountId
        DarkImportAccountSlot.TO -> toAccountId
        DarkImportAccountSlot.ASSET -> assetAccountId
    }

private fun DarkImportConfirmDecision.withAccountSlot(
    slot: DarkImportAccountSlot,
    accountId: AccountId,
): DarkImportConfirmDecision =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> copy(fundingAccountId = accountId)
        DarkImportAccountSlot.CREDIT -> copy(creditLiabilityAccountId = accountId)
        DarkImportAccountSlot.FROM -> copy(fromAccountId = accountId)
        DarkImportAccountSlot.TO -> copy(toAccountId = accountId)
        DarkImportAccountSlot.ASSET -> copy(assetAccountId = accountId)
    }

// ------------------------------------------------------------------ presentation state controller

internal fun darkSelfEntryPrefillsFromOutcome(
    outcome: ImportFileIntakeOutcome,
): Map<ImportCandidateId, SelfEntryPrefill> {
    val records =
        when (outcome) {
            is ImportFileIntakeOutcome.Accepted -> outcome.records
            is ImportFileIntakeOutcome.NoChangeAll -> outcome.records
            is ImportFileIntakeOutcome.Rejected -> emptyList()
        }
    return records
        .mapNotNull { record ->
            val candidateId = record.candidateId ?: return@mapNotNull null
            val prefill = record.selfEntryPrefill ?: return@mapNotNull null
            candidateId to prefill
        }.toMap()
}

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

internal enum class DarkMineStep {
    ENTRY,
    ACCOUNT_LINK,
    PREVIEW,
    READABLE_EXPORT,
}

internal fun darkPendingCandidateReady(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
): Boolean {
    if (!item.canConfirm) return false
    if (item.routeSequence != null) return true
    if (item.needsRoutePreAppend) {
        return decision.fundingAccountId != null && decision.categoryId != null
    }
    return darkDecisionFieldsFor(item.row, decision) != null
}

internal fun darkImportFormatsEmptyHint(formatsLoaded: Boolean): String = if (formatsLoaded) "当前没有可用的账单格式。" else "正在加载账单格式…"

internal sealed interface DarkInlineCreateErrorTarget {
    data class AccountLink(
        val accountLinkKey: String,
    ) : DarkInlineCreateErrorTarget

    data object UnlinkedDefault : DarkInlineCreateErrorTarget
}

internal class DarkMineController(
    private val gateway: DarkImportGateway?,
    private val readGateway: DarkLedgerReadGateway? = null,
    private val onCatalogChanged: () -> Unit = {},
    private val onConfirmSuccess: (YearMonth?) -> Unit = {},
) {
    var step by mutableStateOf(DarkMineStep.ENTRY)
        private set
    var activeSessionInputRef by mutableStateOf<String?>(null)
        private set
    var activeSessionFormatId by mutableStateOf<String?>(null)
        private set
    var accountLinks by mutableStateOf<List<DarkImportAccountLink>>(emptyList())
        private set
    var accountLinkSelections by mutableStateOf<Map<String, AccountId>>(emptyMap())
        private set
    var accountLinkAccounts by mutableStateOf<List<DarkImportAccountOption>>(emptyList())
        private set
    var unlinkedDefaultAccountId by mutableStateOf<AccountId?>(null)
        private set
    var unlinkedRowCount by mutableStateOf(0)
        private set
    var accountLinksLoading by mutableStateOf(false)
        private set
    var accountLinksError by mutableStateOf<String?>(null)
        private set
    var unlinkedAccountCreateBusy by mutableStateOf(false)
        private set
    var unlinkedCreateSuccessVersion by mutableStateOf(0)
        private set
    var linkBusyKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var linkCreateSuccessVersions by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var linkMessageTarget by mutableStateOf<DarkInlineCreateErrorTarget?>(null)
        private set
    var linkMessage by mutableStateOf<String?>(null)
        private set
    var previewLoading by mutableStateOf(false)
        private set
    private var intakeSelfEntryPrefills: Map<ImportCandidateId, SelfEntryPrefill> = emptyMap()
    var selectedCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    var userEditedCategoryCandidateIds by mutableStateOf<Set<ImportCandidateId>>(emptySet())
        private set
    private var userEditedAccountSlots by mutableStateOf<Map<ImportCandidateId, Set<DarkImportAccountSlot>>>(emptyMap())
    var fallbackCategoryIds by mutableStateOf<Set<CategoryId>>(emptySet())
        private set
    var filterUnbooked by mutableStateOf(false)
        private set
    var filterUnlinkedAccounts by mutableStateOf(false)
        private set
    var filterUnselected by mutableStateOf(false)
        private set
    var filterOnlyExpenseAndIncome by mutableStateOf(true)
        private set
    var batchRunning by mutableStateOf(false)
        private set
    var batchProgressDone by mutableStateOf(0)
        private set
    var batchProgressTotal by mutableStateOf(0)
        private set
    var previewNotice by mutableStateOf<String?>(null)
        private set
    var batchResults by mutableStateOf<List<DarkImportBatchOutcome>>(emptyList())
        private set
    var batchConfirmedAt by mutableStateOf<String?>(null)
        private set
    var pendingBatchItems by mutableStateOf<List<ImportBatchItem>>(emptyList())
        private set
    var batchUnknownItem by mutableStateOf<ImportBatchItem?>(null)
        private set
    var batchMessage by mutableStateOf<String?>(null)
        private set
    var batchLatestConfirmedMonth by mutableStateOf<YearMonth?>(null)
        private set
    var recheckingUnknown by mutableStateOf(false)
        private set
    var catalogBootstrapBusy by mutableStateOf(false)
        private set
    var catalogBootstrapMessage by mutableStateOf<String?>(null)
        private set
    var formatsLoaded by mutableStateOf(false)
        private set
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
    var unknownRouteRequests by mutableStateOf<Map<ImportCandidateId, ImportRequestId?>>(emptyMap())
        private set
    var itemMessages by mutableStateOf<Map<ImportCandidateId, String>>(emptyMap())
        private set
    var activePickFormatId by mutableStateOf<ImportFormatId?>(null)
        private set
    private var pendingSessionInputRef: String? = null
    private var unlinkedDefaultUserEdited = false
    private val confirmedMonths = mutableMapOf<ImportCandidateId, YearMonth>()
    private var pendingSuccessMonths: MutableList<YearMonth>? = null

    val unmappedCount: Int
        get() =
            accountLinks.count { link ->
                val selected = accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId
                val option = selected?.let { id -> accountLinkAccounts.firstOrNull { it.accountId == id } }
                option == null || !option.active
            }
    val accountLinksBusy: Boolean get() = linkBusyKeys.isNotEmpty()
    val footerLinkMessage: String? get() = if (linkMessageTarget == null) linkMessage else null

    fun inlineCreateErrorFor(target: DarkInlineCreateErrorTarget): String? = if (linkMessageTarget == target) linkMessage else null

    fun clearInlineCreateError(target: DarkInlineCreateErrorTarget? = null) {
        if (linkMessageTarget != null && (target == null || linkMessageTarget == target)) {
            setLinkMessage(null)
        }
    }

    private fun setLinkMessage(
        message: String?,
        target: DarkInlineCreateErrorTarget? = null,
    ) {
        linkMessage = message
        linkMessageTarget = if (message == null) null else target
    }

    val batchSummary: DarkImportBatchSummary?
        get() = if (batchResults.isEmpty()) null else darkImportBatchSummary(batchResults)
    val canContinueRemaining: Boolean get() = batchUnknownItem == null && pendingBatchItems.isNotEmpty()
    val readyPendingCount: Int
        get() =
            pendingItems.count { item ->
                item.candidateId !in confirmBusyIds &&
                    item.candidateId !in ignoreBusyIds &&
                    item.candidateId !in recheckBusyIds &&
                    !unknownRequests.containsKey(item.candidateId) &&
                    darkPendingCandidateReady(item, decisionFor(item.candidateId))
            }
    val visiblePreviewItems: List<DarkImportCandidateItem>
        get() = pendingItems.filter(::previewItemMatchesFilters)
    val previewHiddenHint: String?
        get() =
            darkPreviewHiddenHint(
                allItems = pendingItems,
                visibleItems = visiblePreviewItems,
                filterOnlyExpenseAndIncome = filterOnlyExpenseAndIncome,
            )
    val unlinkedFooterHint: String?
        get() = darkUnlinkedFooterHintFor(unlinkedRowCount, unlinkedDefaultAccountId, accountLinkAccounts)
    val selectableVisibleItems: List<DarkImportCandidateItem>
        get() = visiblePreviewItems.filter { it.selectable }

    private fun previewItemMatchesFilters(item: DarkImportCandidateItem): Boolean {
        val matchesUnbooked = !filterUnbooked || item.row.candidateStatus == "pending_confirmation" || item.row.candidateStatus == "incomplete"
        val matchesLinked = !filterUnlinkedAccounts || previewItemMissingAccount(item)
        val matchesUnselected = !filterUnselected || item.candidateId !in selectedCandidateIds
        val matchesExpenseAndIncome =
            !filterOnlyExpenseAndIncome ||
                importExpenseAndIncomeFilterIncludes(item.row)
        return matchesUnbooked && matchesLinked && matchesUnselected && matchesExpenseAndIncome
    }

    private fun pruneSelectionToVisible() {
        if (selectedCandidateIds.isEmpty()) return
        val visibleIds = visiblePreviewItems.mapTo(mutableSetOf()) { it.candidateId }
        if (selectedCandidateIds.any { it !in visibleIds }) {
            selectedCandidateIds = selectedCandidateIds.filterTo(linkedSetOf()) { it in visibleIds }
        }
    }

    suspend fun load() {
        loadFormats()
        loadPending()
    }

    fun goBackStep(): Boolean =
        when (step) {
            DarkMineStep.ENTRY -> false
            DarkMineStep.ACCOUNT_LINK -> {
                resetToEntry()
                true
            }
            DarkMineStep.PREVIEW -> {
                if (accountLinks.isNotEmpty() || unlinkedRowCount > 0) {
                    step = DarkMineStep.ACCOUNT_LINK
                } else {
                    resetToEntry()
                }
                true
            }
            DarkMineStep.READABLE_EXPORT -> {
                resetToEntry()
                true
            }
        }

    fun openReadableExport() {
        step = DarkMineStep.READABLE_EXPORT
    }

    fun closeReadableExport() {
        resetToEntry()
    }

    private fun resetToEntry() {
        step = DarkMineStep.ENTRY
        linkMessage = null
    }

    private fun resetImportSessionState() {
        pendingItems = emptyList()
        drafts = emptyMap()
        intakeSelfEntryPrefills = emptyMap()
        nextAfterCandidateId = null
        pendingError = null
        pendingSessionInputRef = null
        unknownRequests = emptyMap()
        unknownRouteRequests = emptyMap()
        itemMessages = emptyMap()
        confirmBusyIds = emptySet()
        ignoreBusyIds = emptySet()
        recheckBusyIds = emptySet()
        accountLinks = emptyList()
        accountLinkSelections = emptyMap()
        accountLinkAccounts = emptyList()
        unlinkedDefaultAccountId = null
        unlinkedRowCount = 0
        accountLinksError = null
        linkMessage = null
        linkBusyKeys = emptySet()
        linkCreateSuccessVersions = emptyMap()
        unlinkedCreateSuccessVersion = 0
        unlinkedAccountCreateBusy = false
        selectedCandidateIds = emptySet()
        userEditedCategoryCandidateIds = emptySet()
        userEditedAccountSlots = emptyMap()
        fallbackCategoryIds = emptySet()
        filterUnbooked = false
        filterUnlinkedAccounts = false
        filterUnselected = false
        filterOnlyExpenseAndIncome = true
        batchResults = emptyList()
        batchConfirmedAt = null
        batchLatestConfirmedMonth = null
        pendingBatchItems = emptyList()
        batchUnknownItem = null
        batchMessage = null
        batchRunning = false
        batchProgressDone = 0
        batchProgressTotal = 0
        previewNotice = null
        recheckingUnknown = false
        unlinkedDefaultUserEdited = false
        confirmedMonths.clear()
        activeSessionInputRef = null
        activeSessionFormatId = null
    }

    suspend fun beginImportSession(
        sessionInputRef: String,
        formatId: String,
    ) {
        val sessionChanged =
            activeSessionInputRef != sessionInputRef || activeSessionFormatId != formatId
        if (sessionChanged) {
            // Manual account-slot edits belong to the previous import session only; returning to
            // an earlier wizard step within the SAME session still preserves them.
            userEditedAccountSlots = emptyMap()
        }
        activeSessionInputRef = sessionInputRef
        activeSessionFormatId = formatId
        pendingSessionInputRef = sessionInputRef
        batchProgressDone = 0
        batchProgressTotal = 0
        step = DarkMineStep.ACCOUNT_LINK
        loadAccountLinksForSession(sessionInputRef, autoAdvance = true)
    }

    suspend fun retryAccountLinks() {
        val ref = activeSessionInputRef ?: return
        loadAccountLinksForSession(ref, autoAdvance = true)
    }

    private suspend fun loadAccountLinksForSession(
        sessionInputRef: String,
        autoAdvance: Boolean,
    ) {
        accountLinksLoading = true
        accountLinksError = null
        linkMessage = null
        val currentGateway = gateway
        val result =
            if (currentGateway == null) {
                DarkImportAccountLinksResult.Loaded(emptyList(), emptyList(), 0)
            } else {
                try {
                    currentGateway.loadAccountLinks(sessionInputRef)
                } catch (cancelled: CancellationException) {
                    accountLinksLoading = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportAccountLinksResult.Unavailable("账户关联读取失败，请稍后再试")
                }
            }
        accountLinksLoading = false
        when (result) {
            is DarkImportAccountLinksResult.Loaded -> {
                accountLinks = result.links
                accountLinkAccounts = result.accounts
                unlinkedRowCount = result.unlinkedRowCount
                accountLinkSelections = autoPreselectAccountLinks(result.links, result.accounts)
                unlinkedDefaultUserEdited = false
                updateUnlinkedDefaultAccount()
                if (autoAdvance && result.links.isEmpty() && result.unlinkedRowCount == 0) {
                    enterPreview()
                }
            }
            is DarkImportAccountLinksResult.Unavailable -> {
                accountLinksError = result.message
            }
        }
    }

    private fun autoPreselectAccountLinks(
        links: List<DarkImportAccountLink>,
        accounts: List<DarkImportAccountOption>,
    ): Map<String, AccountId> {
        val selections = LinkedHashMap<String, AccountId>()
        for (link in links) {
            if (link.isLinked) continue
            val match =
                accounts.firstOrNull { account ->
                    account.active && account.label.trim() == link.label.trim()
                } ?: continue
            selections[link.accountLinkKey] = match.accountId
        }
        return selections
    }

    private fun updateUnlinkedDefaultAccount() {
        val activeAssets = darkActiveAssetAccounts(accountLinkAccounts)
        val current = unlinkedDefaultAccountId
        if (unlinkedDefaultUserEdited && current != null && activeAssets.any { it.accountId == current }) return
        val boundIds =
            accountLinks
                .mapNotNull { link -> accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId }
                .filter { id -> activeAssets.any { it.accountId == id } }
                .distinct()
        unlinkedDefaultAccountId =
            darkPlatformDefaultAssetAccount(
                formatId = activeSessionFormatId,
                accounts = accountLinkAccounts,
                sessionBoundAssetAccountIds = boundIds,
            )
    }

    fun selectUnlinkedDefaultAccount(accountId: AccountId) {
        val valid = darkActiveAssetAccounts(accountLinkAccounts).any { it.accountId == accountId }
        if (!valid) return
        unlinkedDefaultAccountId = accountId
        unlinkedDefaultUserEdited = true
    }

    fun accountLinkSelectedId(accountLinkKey: String): AccountId? =
        accountLinks.firstOrNull { it.accountLinkKey == accountLinkKey }?.let { link ->
            accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId
        } ?: accountLinkSelections[accountLinkKey]

    suspend fun enterPreview() {
        val ref = activeSessionInputRef ?: return
        val format = activeSessionFormatId ?: return
        step = DarkMineStep.PREVIEW
        previewLoading = true
        pendingError = null
        previewNotice = null
        val currentGateway = gateway
        val result =
            if (currentGateway == null) {
                DarkImportPreviewResult.Unavailable("当前版本暂不支持导入账单")
            } else {
                try {
                    currentGateway.loadPreviewSession(ref, format, unlinkedDefaultAccountId)
                } catch (cancelled: CancellationException) {
                    previewLoading = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
                }
            }
        previewLoading = false
        when (result) {
            is DarkImportPreviewResult.Loaded -> {
                val session = result.session
                pendingSessionInputRef = ref
                pendingItems = session.items
                accounts = session.accounts
                expenseCategories = session.expenseCategories
                incomeCategories = session.incomeCategories
                nextAfterCandidateId = session.nextAfterCandidateId
                fallbackCategoryIds = session.fallbackCategoryIds
                pendingError = null
                val defaults =
                    session.items.associate { item ->
                        val base = item.defaultDecision
                        val prefill = intakeSelfEntryPrefills[item.candidateId]
                        item.candidateId to
                            if (prefill == null) {
                                base
                            } else {
                                base.copy(
                                    categoryId = prefill.categoryId ?: base.categoryId,
                                    fundingAccountId = prefill.fundingAccountId ?: base.fundingAccountId,
                                    fromAccountId = prefill.fromAccountId ?: base.fromAccountId,
                                    toAccountId = prefill.toAccountId ?: base.toAccountId,
                                )
                            }
                    }
                val mergedDrafts = LinkedHashMap(drafts)
                for ((candidateId, defaultDecision) in defaults) {
                    mergedDrafts[candidateId] =
                        mergePreviewDraft(
                            defaultDecision = defaultDecision,
                            existing = drafts[candidateId],
                            editedSlots = userEditedAccountSlots[candidateId].orEmpty(),
                        )
                }
                drafts = mergedDrafts
                val visibleIds = visiblePreviewItems.mapTo(mutableSetOf()) { it.candidateId }
                selectedCandidateIds =
                    session.items
                        .filter { item ->
                            if (item.candidateId !in visibleIds || !item.selectable) return@filter false
                            val selectedByDefault =
                                importReviewRowSelectedByDefault(item.row, onlyExpenseAndIncome = filterOnlyExpenseAndIncome)
                            val repairSelected =
                                item.needsRoutePreAppend && darkPendingCandidateReady(item, item.defaultDecision)
                            selectedByDefault || repairSelected
                        }.map { it.candidateId }
                        .toSet()
                userEditedCategoryCandidateIds = emptySet()
                itemMessages = emptyMap()
            }
            is DarkImportPreviewResult.Unavailable -> {
                pendingError = result.message
            }
        }
    }

    suspend fun selectAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        val currentGateway = gateway ?: return
        val format = activeSessionFormatId ?: return
        if (accountLinkKey in linkBusyKeys) return
        linkBusyKeys = linkBusyKeys + accountLinkKey
        linkMessage = null
        val result =
            try {
                linkMessageTarget = null
                currentGateway.saveAccountLink(format, accountLinkKey, accountId)
            } catch (cancelled: CancellationException) {
                linkBusyKeys = linkBusyKeys - accountLinkKey
                throw cancelled
            } catch (failure: Exception) {
                DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
            }
        linkBusyKeys = linkBusyKeys - accountLinkKey
        when (result) {
            is DarkImportLinkWriteResult.Saved -> {
                accountLinkSelections = accountLinkSelections + (accountLinkKey to result.accountId)
                updateAccountLink(accountLinkKey, result.accountId)
                refreshAccountLinksQuietly()
            }
            is DarkImportLinkWriteResult.Failed -> linkMessage = result.message
        }
    }

    suspend fun createAndLinkAccount(
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ) {
        val currentGateway = gateway ?: return
        val format = activeSessionFormatId ?: return
        if (accountLinkKey in linkBusyKeys) return
        linkBusyKeys = linkBusyKeys + accountLinkKey
        linkMessage = null
        val result =
            try {
                linkMessageTarget = null
                currentGateway.createAndLinkAccount(format, accountLinkKey, name, kind).also { writeResult ->
                    if (writeResult is DarkImportLinkWriteResult.Failed) {
                        linkMessageTarget = DarkInlineCreateErrorTarget.AccountLink(accountLinkKey)
                    }
                    if (writeResult is DarkImportLinkWriteResult.Saved) {
                        linkCreateSuccessVersions =
                            linkCreateSuccessVersions + (accountLinkKey to ((linkCreateSuccessVersions[accountLinkKey] ?: 0) + 1))
                    }
                }
            } catch (cancelled: CancellationException) {
                linkBusyKeys = linkBusyKeys - accountLinkKey
                throw cancelled
            } catch (failure: Exception) {
                linkMessageTarget = DarkInlineCreateErrorTarget.AccountLink(accountLinkKey)
                DarkImportLinkWriteResult.Failed(DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE)
            }
        linkBusyKeys = linkBusyKeys - accountLinkKey
        when (result) {
            is DarkImportLinkWriteResult.Saved -> {
                accountLinkSelections = accountLinkSelections + (accountLinkKey to result.accountId)
                updateAccountLink(accountLinkKey, result.accountId)
                refreshAccountLinksQuietly()
            }
            is DarkImportLinkWriteResult.Failed -> linkMessage = result.message
        }
    }

    suspend fun createUnlinkedDefaultAccount(
        name: String,
        kind: AccountKind = AccountKind.ASSET,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            setLinkMessage("请填写账户名称", DarkInlineCreateErrorTarget.UnlinkedDefault)
            return
        }
        val duplicate =
            accountLinkAccounts.any { it.kind == kind && it.label.trim() == trimmed } ||
                accounts.any { it.kind == kind && it.label.trim() == trimmed }
        if (duplicate) {
            setLinkMessage("已有同名账户", DarkInlineCreateErrorTarget.UnlinkedDefault)
            return
        }
        val currentRead =
            readGateway
                ?: run {
                    setLinkMessage("当前版本暂不支持新建账户", DarkInlineCreateErrorTarget.UnlinkedDefault)
                    return
                }
        if (unlinkedAccountCreateBusy) return
        unlinkedAccountCreateBusy = true
        linkMessage = null
        val result =
            try {
                currentRead.createAccount(kind, trimmed)
            } catch (cancelled: CancellationException) {
                unlinkedAccountCreateBusy = false
                throw cancelled
            } catch (failure: Exception) {
                DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
            }
        unlinkedAccountCreateBusy = false
        when (result) {
            is DarkCreateAccountResult.Created -> {
                val option =
                    DarkImportAccountOption(
                        accountId = result.accountId,
                        label = result.label.trim().ifEmpty { trimmed },
                        kind = kind,
                        active = true,
                    )
                accountLinkAccounts = mergeAccountOption(accountLinkAccounts, option)
                accounts = mergeAccountOption(accounts, option)
                accountLinksError = null
                linkMessage = null
                if (kind == AccountKind.ASSET) {
                    unlinkedDefaultAccountId = result.accountId
                    unlinkedDefaultUserEdited = true
                }
                unlinkedCreateSuccessVersion += 1
                onCatalogChanged()
            }
            is DarkCreateAccountResult.Failed ->
                setLinkMessage(result.message, DarkInlineCreateErrorTarget.UnlinkedDefault)
        }
    }

    private fun mergeAccountOption(
        current: List<DarkImportAccountOption>,
        option: DarkImportAccountOption,
    ): List<DarkImportAccountOption> =
        if (current.any { it.accountId == option.accountId }) {
            current.map { existing -> if (existing.accountId == option.accountId) option else existing }
        } else {
            current + option
        }

    private fun updateAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        val option = accountLinkAccounts.firstOrNull { it.accountId == accountId }
        accountLinks =
            accountLinks.map { link ->
                if (link.accountLinkKey != accountLinkKey) {
                    link
                } else {
                    val status =
                        when {
                            option == null -> DarkImportAccountLinkStatus.MISSING
                            !option.active -> DarkImportAccountLinkStatus.INACTIVE
                            else -> DarkImportAccountLinkStatus.LINKED
                        }
                    link.copy(mappedAccountId = accountId, status = status)
                }
            }
    }

    private suspend fun refreshAccountLinksQuietly() {
        val ref = activeSessionInputRef ?: return
        val currentGateway = gateway ?: return
        val result =
            try {
                currentGateway.loadAccountLinks(ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return
            }
        if (result is DarkImportAccountLinksResult.Loaded) {
            accountLinks = result.links
            accountLinkAccounts = result.accounts
            unlinkedRowCount = result.unlinkedRowCount
            val keys = result.links.map { it.accountLinkKey }.toSet()
            accountLinkSelections = accountLinkSelections.filterKeys { it in keys }
            updateUnlinkedDefaultAccount()
        }
    }

    suspend fun proceedToPreview() {
        if (unmappedCount > 0) {
            setLinkMessage("还有 $unmappedCount 个支付方式未关联账户")
            return
        }
        val currentGateway = gateway
        val format = activeSessionFormatId
        if (currentGateway != null && format != null) {
            val pendingSelections =
                accountLinks.filter { link ->
                    val selected = accountLinkSelections[link.accountLinkKey] ?: return@filter false
                    !(link.isLinked && link.mappedAccountId == selected)
                }
            for (link in pendingSelections) {
                val selected = accountLinkSelections[link.accountLinkKey] ?: continue
                linkBusyKeys = linkBusyKeys + link.accountLinkKey
                val result =
                    try {
                        currentGateway.saveAccountLink(format, link.accountLinkKey, selected)
                    } catch (cancelled: CancellationException) {
                        linkBusyKeys = linkBusyKeys - link.accountLinkKey
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
                    }
                linkBusyKeys = linkBusyKeys - link.accountLinkKey
                when (result) {
                    is DarkImportLinkWriteResult.Saved -> updateAccountLink(link.accountLinkKey, result.accountId)
                    is DarkImportLinkWriteResult.Failed -> {
                        setLinkMessage(result.message)
                        return
                    }
                }
            }
        }
        enterPreview()
    }

    fun togglePreviewSelection(candidateId: ImportCandidateId) {
        val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: return
        if (!item.selectable) return
        selectedCandidateIds =
            if (candidateId in selectedCandidateIds) {
                selectedCandidateIds - candidateId
            } else {
                selectedCandidateIds + candidateId
            }
    }

    fun selectAllPreview(selectAll: Boolean) {
        selectedCandidateIds =
            if (selectAll) {
                selectableVisibleItems.map { it.candidateId }.toSet()
            } else {
                emptySet()
            }
    }

    fun toggleFilterUnbooked() {
        filterUnbooked = !filterUnbooked
        pruneSelectionToVisible()
    }

    fun toggleFilterUnlinkedAccounts() {
        filterUnlinkedAccounts = !filterUnlinkedAccounts
        pruneSelectionToVisible()
    }

    fun toggleFilterUnselected() {
        filterUnselected = !filterUnselected
    }

    fun toggleFilterOnlyExpenseAndIncome() {
        filterOnlyExpenseAndIncome = !filterOnlyExpenseAndIncome
        pruneSelectionToVisible()
    }

    fun selectPreviewCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        drafts = drafts + (candidateId to decisionFor(candidateId).copy(categoryId = categoryId))
        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds + candidateId
        clearItemMessage(candidateId)
    }

    fun selectPreviewAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) {
        selectAccount(candidateId, slot, accountId)
    }

    fun batchSelectPreviewAccount(accountId: AccountId) {
        val account = accounts.firstOrNull { it.accountId == accountId && it.active && it.kind != AccountKind.EXPENSE && it.kind != AccountKind.INCOME }
        if (account == null) {
            previewNotice = "请选择可用账户"
            return
        }
        val switchable = visiblePreviewItems.filter { it.selectable }
        val selectedVisible = switchable.filter { it.candidateId in selectedCandidateIds }
        val targets =
            when {
                selectedVisible.isNotEmpty() -> selectedVisible
                filterUnselected -> switchable
                else -> emptyList()
            }
        if (targets.isEmpty()) {
            previewNotice = "请先选中要指定账户的明细"
            return
        }
        val updated = LinkedHashMap(drafts)
        val editedSlots = LinkedHashMap(userEditedAccountSlots)
        val appliedIds = mutableSetOf<ImportCandidateId>()
        var applied = 0
        for (item in targets) {
            val slot = item.accountSlots.filter { it.accountKind == account.kind }.singleOrNull() ?: continue
            val current = updated[item.candidateId] ?: item.defaultDecision
            updated[item.candidateId] = current.withAccountSlot(slot, account.accountId)
            editedSlots[item.candidateId] = (editedSlots[item.candidateId] ?: emptySet()) + slot
            appliedIds += item.candidateId
            applied += 1
        }
        if (applied == 0) {
            previewNotice = "当前明细没有匹配「${account.label}」的可指定槽位"
            return
        }
        drafts = updated
        userEditedAccountSlots = editedSlots
        if (appliedIds.isNotEmpty()) itemMessages = itemMessages - appliedIds
        previewNotice = "已为 $applied 笔明细指定「${account.label}」"
    }

    private fun previewItemMissingAccount(item: DarkImportCandidateItem): Boolean {
        val draft = decisionFor(item.candidateId).toImportDecisionDraft()
        return importCandidateMissingAccountSlots(item.row, draft).isNotEmpty()
    }

    suspend fun confirmBatch() {
        val currentGateway =
            gateway ?: run {
                batchMessage = "当前版本暂不支持确认入账"
                return
            }
        val ref = activeSessionInputRef ?: return
        val format = activeSessionFormatId ?: return
        if (batchRunning || batchUnknownItem != null) return
        val selected = selectedCandidateIds
        if (selected.isEmpty()) {
            batchMessage = "请先选择要导入的明细"
            return
        }
        batchRunning = true
        batchMessage = null
        previewNotice = null
        batchProgressDone = 0
        batchProgressTotal = 0
        val defaultsById = pendingItems.associate { it.candidateId to it.defaultDecision }
        val decisions =
            selected.associateWith { candidateId ->
                drafts[candidateId] ?: defaultsById[candidateId] ?: DarkImportConfirmDecision()
            }
        val result =
            try {
                currentGateway.confirmBatch(
                    sessionInputRef = ref,
                    formatId = format,
                    candidateIds = selected,
                    decisions = decisions,
                    existingItems = null,
                    confirmedAt = null,
                    userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                    fallbackCategoryIds = fallbackCategoryIds,
                    onProgress = { done, total ->
                        batchProgressDone = done
                        batchProgressTotal = total
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
            } finally {
                batchRunning = false
                batchProgressDone = 0
                batchProgressTotal = 0
            }
        applyBatchResult(result, append = false)
    }

    suspend fun continueRemainingBatch() {
        val currentGateway = gateway ?: return
        val ref = activeSessionInputRef ?: return
        val format = activeSessionFormatId ?: return
        if (batchRunning || batchUnknownItem != null) return
        val remaining = pendingBatchItems
        if (remaining.isEmpty()) return
        batchRunning = true
        batchMessage = null
        previewNotice = null
        batchProgressDone = 0
        batchProgressTotal = 0
        val defaultsById = pendingItems.associate { it.candidateId to it.defaultDecision }
        val decisions =
            remaining.associate { item ->
                item.candidateId to (drafts[item.candidateId] ?: defaultsById[item.candidateId] ?: DarkImportConfirmDecision())
            }
        val result =
            try {
                currentGateway.confirmBatch(
                    sessionInputRef = ref,
                    formatId = format,
                    candidateIds = remaining.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    existingItems = remaining,
                    confirmedAt = batchConfirmedAt,
                    userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                    fallbackCategoryIds = fallbackCategoryIds,
                    onProgress = { done, total ->
                        batchProgressDone = done
                        batchProgressTotal = total
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
            } finally {
                batchRunning = false
                batchProgressDone = 0
                batchProgressTotal = 0
            }
        applyBatchResult(result, append = true)
    }

    private fun applyBatchResult(
        result: DarkImportBatchResult,
        append: Boolean,
    ) {
        when (result) {
            is DarkImportBatchResult.Completed -> {
                applyBatchOutcomes(
                    outcomes = result.results,
                    remainingItems = result.remainingItems,
                    confirmedAt = result.confirmedAt,
                    unknownItem = null,
                    message = null,
                    append = append,
                )
            }
            is DarkImportBatchResult.PausedAtUnknown -> {
                applyBatchOutcomes(
                    outcomes = result.results,
                    remainingItems = result.remainingItems,
                    confirmedAt = result.confirmedAt,
                    unknownItem = result.unknownItem,
                    message = result.message,
                    append = append,
                )
            }
            is DarkImportBatchResult.PartialFailure -> {
                applyBatchOutcomes(
                    outcomes = result.results,
                    remainingItems = result.remainingItems,
                    confirmedAt = result.confirmedAt,
                    unknownItem = null,
                    message = result.message,
                    append = append,
                )
            }
            is DarkImportBatchResult.Unavailable -> {
                batchMessage = result.message
            }
        }
    }

    private fun applyBatchOutcomes(
        outcomes: List<DarkImportBatchOutcome>,
        remainingItems: List<ImportBatchItem>,
        confirmedAt: String,
        unknownItem: ImportBatchItem?,
        message: String?,
        append: Boolean,
    ) {
        val rowsById = pendingItems.associate { it.candidateId to it.row }
        val confirmedOutcomes = outcomes.filter { it.outcome is ImportBatchItemOutcome.Confirmed }
        confirmedOutcomes.forEach { outcome ->
            val month = rowsById[outcome.item.candidateId]?.let { darkShanghaiYearMonthOf(it.occurredAt) }
            if (month != null) confirmedMonths[outcome.item.candidateId] = month
        }
        val confirmedIds = confirmedOutcomes.map { it.item.candidateId }.toSet()
        val merged = if (append) mergeBatchResults(batchResults, outcomes) else outcomes
        batchResults = merged
        batchConfirmedAt = confirmedAt
        batchUnknownItem = unknownItem
        pendingBatchItems = remainingItems
        if (message != null) batchMessage = message
        // Only confirmed items leave the selection/list: skipped or rejected rows stay selected with
        // their reason so the user can fix and retry instead of seeing 「导入 0 笔」.
        selectedCandidateIds = selectedCandidateIds - confirmedIds
        pendingItems = pendingItems.filterNot { it.candidateId in confirmedIds }
        batchLatestConfirmedMonth =
            merged
                .filter { it.outcome is ImportBatchItemOutcome.Confirmed }
                .mapNotNull { confirmedMonths[it.item.candidateId] }
                .maxOrNull()
        if (confirmedOutcomes.isNotEmpty()) {
            val latestMonth = confirmedOutcomes.mapNotNull { confirmedMonths[it.item.candidateId] }.maxOrNull()
            onConfirmSuccess(latestMonth)
        }
    }

    private fun mergeBatchResults(
        existing: List<DarkImportBatchOutcome>,
        incoming: List<DarkImportBatchOutcome>,
    ): List<DarkImportBatchOutcome> {
        val merged = LinkedHashMap<ImportCandidateId, DarkImportBatchOutcome>()
        existing.forEach { entry -> merged[entry.item.candidateId] = entry }
        incoming.forEach { entry -> merged[entry.item.candidateId] = entry }
        return merged.values.toList()
    }

    suspend fun recheckUnknownBatchItem() {
        val currentGateway = gateway ?: return
        val item = batchUnknownItem ?: return
        if (recheckingUnknown) return
        recheckingUnknown = true
        batchMessage = null
        val decisions = mapOf(item.candidateId to decisionFor(item.candidateId))
        val confirmedAt = batchConfirmedAt ?: ""
        val result =
            try {
                currentGateway.recheckUnknownBatchItem(item, decisions, confirmedAt)
            } catch (cancelled: CancellationException) {
                recheckingUnknown = false
                throw cancelled
            } catch (failure: Exception) {
                DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
            }
        recheckingUnknown = false
        when (result) {
            is DarkImportUnknownCheckResult.Confirmed -> {
                val month =
                    pendingItems
                        .firstOrNull { it.candidateId == item.candidateId }
                        ?.row
                        ?.let { darkShanghaiYearMonthOf(it.occurredAt) }
                if (month != null) confirmedMonths[item.candidateId] = month
                batchResults =
                    batchResults.map { entry ->
                        if (entry.item.candidateId == item.candidateId) {
                            entry.copy(outcome = ImportBatchItemOutcome.Confirmed(result.receipt))
                        } else {
                            entry
                        }
                    }
                batchUnknownItem = null
                selectedCandidateIds = selectedCandidateIds - item.candidateId
                pendingItems = pendingItems.filterNot { it.candidateId == item.candidateId }
                batchMessage = "已核对：这笔已入账"
                batchLatestConfirmedMonth =
                    batchResults
                        .filter { it.outcome is ImportBatchItemOutcome.Confirmed }
                        .mapNotNull { confirmedMonths[it.item.candidateId] }
                        .maxOrNull()
                onConfirmSuccess(month)
            }
            is DarkImportUnknownCheckResult.Conflict -> {
                batchResults =
                    batchResults.map { entry ->
                        if (entry.item.candidateId == item.candidateId) {
                            entry.copy(outcome = ImportBatchItemOutcome.CheckConflict(result.code))
                        } else {
                            entry
                        }
                    }
                batchUnknownItem = null
                batchMessage = "核对发现请求冲突，这笔未入账"
            }
            is DarkImportUnknownCheckResult.StillUnknown -> {
                batchMessage = result.message
            }
        }
    }

    suspend fun bootstrapCatalog() {
        val currentRead =
            readGateway ?: run {
                catalogBootstrapMessage = "当前版本暂不支持补齐分类和账户"
                return
            }
        if (catalogBootstrapBusy) return
        catalogBootstrapBusy = true
        catalogBootstrapMessage = null
        val result =
            try {
                currentRead.bootstrapCatalog(manual = true)
            } catch (cancelled: CancellationException) {
                catalogBootstrapBusy = false
                throw cancelled
            } catch (failure: Exception) {
                DarkCatalogBootstrapResult()
            }
        catalogBootstrapBusy = false
        catalogBootstrapMessage = if (result.changed) "已补齐常用分类与账户" else "常用分类与账户已经齐全"
        if (result.changed) onCatalogChanged()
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
        formatsLoaded = true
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
                resetImportSessionState()
                val sessionRef = result.sessionInputRef
                val accepted =
                    result.outcome is ImportFileIntakeOutcome.Accepted ||
                        result.outcome is ImportFileIntakeOutcome.NoChangeAll
                if (accepted && sessionRef != null) {
                    intakeSelfEntryPrefills = darkSelfEntryPrefillsFromOutcome(result.outcome)
                    beginImportSession(sessionRef, format.value)
                } else {
                    if (!accepted) importMessage = intakeSummaryLines.lastOrNull()
                    loadPending()
                }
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
        val next = current.withAccountSlot(slot, accountId)
        drafts = drafts + (candidateId to next)
        val existingSlots = userEditedAccountSlots[candidateId].orEmpty()
        userEditedAccountSlots = userEditedAccountSlots + (candidateId to (existingSlots + slot))
        clearItemMessage(candidateId)
    }

    private fun mergePreviewDraft(
        defaultDecision: DarkImportConfirmDecision,
        existing: DarkImportConfirmDecision?,
        editedSlots: Set<DarkImportAccountSlot>,
    ): DarkImportConfirmDecision {
        if (existing == null) return defaultDecision
        var merged =
            defaultDecision.copy(
                categoryId = existing.categoryId ?: defaultDecision.categoryId,
                originalTransactionId = existing.originalTransactionId ?: defaultDecision.originalTransactionId,
                assetLegMinor = existing.assetLegMinor ?: defaultDecision.assetLegMinor,
                creditLegMinor = existing.creditLegMinor ?: defaultDecision.creditLegMinor,
                confirmedAtText = existing.confirmedAtText.ifBlank { defaultDecision.confirmedAtText },
            )
        for (slot in editedSlots) {
            existing.accountIdFor(slot)?.let { accountId ->
                merged = merged.withAccountSlot(slot, accountId)
            }
        }
        return merged
    }

    fun clearItemMessage(candidateId: ImportCandidateId) {
        if (itemMessages.containsKey(candidateId)) {
            itemMessages = itemMessages - candidateId
        }
    }

    suspend fun confirmAllReadyPending() {
        if (gateway == null) return
        val targets =
            pendingItems.filter { item ->
                item.candidateId !in confirmBusyIds &&
                    item.candidateId !in ignoreBusyIds &&
                    item.candidateId !in recheckBusyIds &&
                    !unknownRequests.containsKey(item.candidateId) &&
                    darkPendingCandidateReady(item, decisionFor(item.candidateId))
            }
        if (targets.isEmpty()) return
        val collector = mutableListOf<YearMonth>()
        pendingSuccessMonths = collector
        try {
            for (item in targets) {
                if (pendingItems.any { it.candidateId == item.candidateId }) {
                    confirmCandidate(item)
                }
            }
        } finally {
            pendingSuccessMonths = null
        }
        if (collector.isNotEmpty()) onConfirmSuccess(collector.maxOrNull())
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
        val routeUnknown = unknownRouteRequests.containsKey(candidateId)
        val routeRequestId = unknownRouteRequests[candidateId]
        val result =
            try {
                if (routeUnknown) {
                    currentGateway.recheckUnknownCandidate(
                        candidateId = candidateId,
                        decision = decisionFor(candidateId),
                        existingRequest = existing,
                        routeRequestId = routeRequestId,
                        routePreAppendUnknown = true,
                    )
                } else {
                    currentGateway.confirmCandidate(candidateId, decisionFor(candidateId), existingRequest = existing)
                }
            } catch (cancelled: CancellationException) {
                recheckBusyIds = recheckBusyIds - candidateId
                throw cancelled
            } catch (failure: Exception) {
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = existing,
                    message = if (routeUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else "暂时无法核对入账状态，请稍后再试",
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = routeUnknown,
                )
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
                val month = darkShanghaiYearMonthOf(item.row.occurredAt)
                if (month != null) confirmedMonths[candidateId] = month
                unknownRequests = unknownRequests - candidateId
                unknownRouteRequests = unknownRouteRequests - candidateId
                removeItem(candidateId)
                val collector = pendingSuccessMonths
                if (collector != null) {
                    if (month != null) collector += month
                } else {
                    onConfirmSuccess(month)
                }
            }
            is DarkImportConfirmResult.Rejected -> {
                if (recheck) {
                    unknownRequests = unknownRequests - candidateId
                    unknownRouteRequests = unknownRouteRequests - candidateId
                }
                setItemMessage(candidateId, result.message)
            }
            is DarkImportConfirmResult.UnknownCommit -> {
                unknownRequests = unknownRequests + (candidateId to result.savedRequest)
                if (result.routePreAppendUnknown || result.routeRequestId != null) {
                    val preservedRouteRequestId =
                        result.routeRequestId
                            ?: unknownRouteRequests.takeIf { it.containsKey(candidateId) }?.get(candidateId)
                    unknownRouteRequests = unknownRouteRequests + (candidateId to preservedRouteRequestId)
                } else {
                    unknownRouteRequests = unknownRouteRequests - candidateId
                }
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
        selectedCandidateIds = selectedCandidateIds - candidateId
        userEditedCategoryCandidateIds = userEditedCategoryCandidateIds - candidateId
        userEditedAccountSlots = userEditedAccountSlots - candidateId
        unknownRouteRequests = unknownRouteRequests - candidateId
    }

    private fun setItemMessage(
        candidateId: ImportCandidateId,
        message: String,
    ) {
        itemMessages = itemMessages + (candidateId to message)
    }
}
