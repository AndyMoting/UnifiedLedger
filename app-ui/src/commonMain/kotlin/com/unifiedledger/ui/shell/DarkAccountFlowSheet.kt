package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val ACCOUNT_FLOW_TOP_BAR_HEIGHT = 52.dp

internal fun darkAccountFlowCountText(totalCount: Int): String = "共 $totalCount 条账户变动"

/**
 * Refreshes an open account-flow snapshot from the authoritative balance projection by stable
 * account id. A failed read, a ledger change, or a missing account keeps the current snapshot so
 * the header degrades gracefully instead of blanking or binding a different account.
 */
internal fun darkRefreshAccountSnapshot(
    current: DarkAssetAccountItem,
    data: DarkAssetsData?,
    ledgerUnchanged: Boolean = true,
): DarkAssetAccountItem {
    if (!ledgerUnchanged || data == null) return current
    val refreshed =
        data.assetAccounts.firstOrNull { it.accountId == current.accountId }
            ?: data.liabilityAccounts.firstOrNull { it.accountId == current.accountId }
    return refreshed ?: current
}

internal fun darkAccountFlowOpenTransaction(
    item: DarkAccountPostingItem,
    onOpenTransaction: (TransactionId) -> Unit,
) {
    onOpenTransaction(item.transactionId)
}

internal class DarkAccountFlowController(
    private val gateway: DarkLedgerReadGateway?,
    private val accountId: AccountId,
) {
    var items by mutableStateOf<List<DarkAccountPostingItem>>(emptyList())
        private set
    var totalCount by mutableStateOf<Int?>(null)
        private set
    var nextCursor by mutableStateOf<P806AccountCursor?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var loaded by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var loadMoreError by mutableStateOf<String?>(null)
        private set
    private var epoch = 0

    suspend fun reload() {
        val currentEpoch = ++epoch
        items = emptyList()
        totalCount = null
        nextCursor = null
        loaded = false
        loading = true
        loadError = null
        loadingMore = false
        loadMoreError = null
        val active = gateway
        if (active == null) {
            loading = false
            loadError = DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE
            return
        }
        val result =
            try {
                active.loadAccountFlow(accountId, cursor = null)
            } catch (cancelled: CancellationException) {
                if (currentEpoch == epoch) loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE)
            }
        if (currentEpoch != epoch) return
        loading = false
        when (result) {
            is DarkAccountFlowResult.Loaded -> {
                items = result.data.items
                totalCount = result.data.totalCount
                nextCursor = result.data.nextCursor
                loaded = true
                loadError = null
            }
            is DarkAccountFlowResult.Unavailable -> {
                items = emptyList()
                totalCount = null
                nextCursor = null
                loaded = false
                loadError = result.message
            }
        }
    }

    suspend fun loadMore() {
        if (loading || loadingMore) return
        val cursor = nextCursor ?: return
        val active = gateway
        if (active == null) {
            loadMoreError = DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE
            return
        }
        val currentEpoch = epoch
        loadingMore = true
        loadMoreError = null
        val result =
            try {
                active.loadAccountFlow(accountId, cursor)
            } catch (cancelled: CancellationException) {
                if (currentEpoch == epoch) loadingMore = false
                throw cancelled
            } catch (failure: Exception) {
                DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE)
            }
        if (currentEpoch != epoch) return
        loadingMore = false
        when (result) {
            is DarkAccountFlowResult.Loaded -> {
                val existingIds = items.mapTo(HashSet()) { it.postingId }
                items = items + result.data.items.filter { it.postingId !in existingIds }
                totalCount = result.data.totalCount
                nextCursor = result.data.nextCursor
            }
            is DarkAccountFlowResult.Unavailable -> {
                loadMoreError = result.message
            }
        }
    }
}

@Composable
internal fun DarkAccountFlowSheet(
    gateway: DarkLedgerReadGateway?,
    account: DarkAssetAccountItem,
    onDismiss: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    reconciliationGateway: DarkReconciliationGateway? = null,
    onBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    confirmIdentityStore: DarkReconciliationConfirmIdentityStore? = null,
    ledgerIdProvider: (() -> LedgerId?)? = null,
    onBusyChanged: ((Boolean) -> Unit)? = null,
    ledgerGenerationKey: Int = 0,
    onStartQuickEntry: ((DarkEntryKind, AccountId) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    var reloadNonce by remember { mutableStateOf(0) }
    var statsReloadNonce by remember { mutableStateOf(0) }
    var statsExpanded by rememberSaveable(account.accountId.value) { mutableStateOf(true) }
    var showReconciliation by remember(gateway, account.accountId, reconciliationGateway) { mutableStateOf(false) }
    val controller = remember(gateway, account.accountId) { DarkAccountFlowController(gateway, account.accountId) }
    val statsController = remember(gateway, account.accountId) { DarkAccountStatsController(gateway) }
    val scope = rememberCoroutineScope()
    val onLoadMore: () -> Unit = { scope.launch { controller.loadMore() } }
    var reconciliationBackHandler by remember(controller) { mutableStateOf<(() -> Boolean)?>(null) }
    val latestReconciliationBackHandler = rememberUpdatedState(reconciliationBackHandler)
    val resolvedConfirmIdentityStore =
        remember(gateway, account.accountId, confirmIdentityStore) {
            confirmIdentityStore ?: InMemoryDarkReconciliationConfirmIdentityStore()
        }
    val latestLedgerIdProvider = rememberUpdatedState(ledgerIdProvider)
    val effectiveLedgerIdProvider: () -> LedgerId? = {
        latestLedgerIdProvider.value?.invoke() ?: reconciliationGateway?.ledgerId ?: gateway?.ledgerId
    }
    val resolvedLedgerId = effectiveLedgerIdProvider()
    val reconciliationShown = showReconciliation && reconciliationGateway != null
    val nestedBackHandler =
        if (reconciliationShown) {
            remember(controller, reconciliationShown) {
                {
                    val inner = latestReconciliationBackHandler.value
                    if (inner != null && inner()) {
                        true
                    } else {
                        showReconciliation = false
                        true
                    }
                }
            }
        } else {
            null
        }
    val latestOnBackHandlerChanged = rememberUpdatedState(onBackHandlerChanged)
    DisposableEffect(nestedBackHandler) {
        latestOnBackHandlerChanged.value(nestedBackHandler)
        onDispose { latestOnBackHandlerChanged.value(null) }
    }

    LaunchedEffect(gateway, account.accountId, reloadKey, reloadNonce) {
        controller.reload()
    }

    LaunchedEffect(gateway, account.accountId, reloadKey, ledgerGenerationKey, statsReloadNonce, resolvedLedgerId) {
        statsController.load(
            ledgerId = resolvedLedgerId,
            accountId = account.accountId,
            recoveryGeneration = ledgerGenerationKey,
            dataVersion = reloadKey,
        )
    }
    val statsState =
        darkAccountStatsVisibleState(
            state = statsController.state,
            key = statsController.key,
            ledgerId = resolvedLedgerId ?: gateway?.ledgerId,
            accountId = account.accountId,
            recoveryGeneration = ledgerGenerationKey,
            dataVersion = reloadKey,
        )

    if (reconciliationShown && reconciliationGateway != null) {
        DarkReconciliationSheet(
            gateway = reconciliationGateway,
            account = account,
            onDismiss = {
                reconciliationBackHandler = null
                showReconciliation = false
            },
            modifier = modifier.fillMaxSize(),
            onChanged = { reloadNonce += 1 },
            onBackHandlerChanged = { reconciliationBackHandler = it },
            confirmIdentityStore = resolvedConfirmIdentityStore,
            ledgerIdProvider = effectiveLedgerIdProvider,
            onBusyChanged = onBusyChanged,
        )
        return
    }

    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                DarkAccountFlowTopBar(
                    onDismiss = onDismiss,
                    showReconciliation = reconciliationGateway?.available == true,
                    onOpenReconciliation = { showReconciliation = true },
                )
            }
        },
        body = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(top = statusBarTop + ACCOUNT_FLOW_TOP_BAR_HEIGHT),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DarkAccountFlowHeaderCard(account = account)
                    if (account.active) {
                        if (onStartQuickEntry != null) {
                            DarkAccountFlowQuickActionsRow(
                                account = account,
                                onStartQuickEntry = onStartQuickEntry,
                            )
                        }
                    } else {
                        DarkAccountFlowReadOnlyNotice()
                    }
                    DarkAccountStatsSection(
                        account = account,
                        state = statsState,
                        expanded = statsExpanded,
                        onToggle = { statsExpanded = !statsExpanded },
                        onRetry = { statsReloadNonce += 1 },
                    )
                    val total = controller.totalCount
                    if (controller.loaded && total != null) {
                        Text(
                            text = darkAccountFlowCountText(total),
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        controller.loading -> DarkAccountFlowMessage(text = "正在读取账户流水…")
                        controller.loadError != null -> {
                            DarkAccountFlowErrorState(
                                message = controller.loadError.orEmpty(),
                                onRetry = { reloadNonce += 1 },
                            )
                        }
                        !controller.loaded -> {
                            DarkAccountFlowErrorState(
                                message = DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE,
                                onRetry = { reloadNonce += 1 },
                            )
                        }
                        controller.items.isEmpty() -> DarkAccountFlowMessage(text = DARK_ACCOUNT_FLOW_EMPTY_MESSAGE)
                        else -> {
                            DarkAccountFlowList(
                                controller = controller,
                                onOpenTransaction = onOpenTransaction,
                                onLoadMore = onLoadMore,
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun DarkAccountFlowTopBar(
    onDismiss: () -> Unit,
    showReconciliation: Boolean = false,
    onOpenReconciliation: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(ACCOUNT_FLOW_TOP_BAR_HEIGHT).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onDismiss)
        Spacer(Modifier.width(12.dp))
        Text(
            text = "账户流水",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (showReconciliation && onOpenReconciliation != null) {
            DarkAccountFlowPillButton(
                text = "账户对账",
                onClick = onOpenReconciliation,
            )
        }
    }
}

@Composable
private fun DarkAccountFlowHeaderCard(account: DarkAssetAccountItem) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = account.displayName,
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${account.kindLabel} · ${account.currency.code}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = "当前余额",
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = darkDisplayAmount(account.balanceText, masked),
            color = if (account.minorUnits < 0L) colors.red else colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkAccountFlowList(
    controller: DarkAccountFlowController,
    onOpenTransaction: (TransactionId) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(controller.items, key = { it.postingId.value }) { item ->
            DarkAccountFlowRow(
                item = item,
                onClick = { darkAccountFlowOpenTransaction(item, onOpenTransaction) },
            )
        }
        if (controller.nextCursor != null || controller.loadingMore || controller.loadMoreError != null) {
            item(key = "account-flow-footer") {
                DarkAccountFlowFooter(controller = controller, onLoadMore = onLoadMore)
            }
        }
    }
}

@Composable
private fun DarkAccountFlowRow(
    item: DarkAccountPostingItem,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "查看交易详情",
                    onClick = onClick,
                ).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${item.dateText} · ${item.kindLabel}",
                color = colors.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = darkDisplayAmount(item.amountText, masked),
            color = if (item.minorUnits < 0L) colors.red else colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun DarkAccountFlowFooter(
    controller: DarkAccountFlowController,
    onLoadMore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val error = controller.loadMoreError
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (error != null) {
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
        when {
            controller.loadingMore -> {
                Text(
                    text = "正在加载更多…",
                    color = colors.muted,
                    fontSize = 13.sp,
                )
            }
            controller.nextCursor != null -> {
                DarkAccountFlowPillButton(
                    text = if (error != null) "重试" else "加载更多",
                    onClick = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun DarkAccountFlowPillButton(
    text: String,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkAccountFlowMessage(text: String) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DarkAccountFlowErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkAccountFlowPillButton(text = "重试", onClick = onRetry)
    }
}
