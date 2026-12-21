package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.datetime.YearMonth

enum class DarkShellTab(
    val label: String,
    val placeholderText: String,
) {
    LEDGER("账本", "账本（占位）"),
    ASSETS("资产", "资产（占位）"),
    INSIGHTS("洞察", "洞察（占位）"),
}

internal const val DARK_MINE_LABEL = "我的"

internal const val DARK_MINE_PLACEHOLDER = "我的（占位）"

internal val darkShellMineAvatarTabs: Set<DarkShellTab> = DarkShellTab.entries.toSet()

internal enum class DarkShellOverlay {
    ENTRY_SHEET,
    DETAIL,
    ACCOUNT,
    SEARCH,
}

internal fun darkShellTopOverlay(
    showEntrySheet: Boolean,
    hasSelectedDetail: Boolean,
    hasSelectedAccount: Boolean,
    showSearch: Boolean,
): DarkShellOverlay? =
    when {
        showEntrySheet -> DarkShellOverlay.ENTRY_SHEET
        hasSelectedDetail -> DarkShellOverlay.DETAIL
        hasSelectedAccount -> DarkShellOverlay.ACCOUNT
        showSearch -> DarkShellOverlay.SEARCH
        else -> null
    }

data class DarkShellNavigation(
    val selectedTab: DarkShellTab = DarkShellTab.LEDGER,
    val showMine: Boolean = false,
) {
    fun selectTab(tab: DarkShellTab): DarkShellNavigation = copy(selectedTab = tab, showMine = false)

    fun openMine(): DarkShellNavigation = copy(showMine = true)

    fun closeMine(): DarkShellNavigation = copy(showMine = false)
}

private val DOCK_MIN_BOTTOM_MARGIN = 13.dp
private val DOCK_HORIZONTAL_PADDING = 16.dp
private val DOCK_CONTROL_SPACING = 10.dp
private val DOCK_HEIGHT = 62.dp
private val DOCK_INNER_PADDING = 4.dp
private val DOCK_RADIUS = 19.dp
private val DOCK_ITEM_RADIUS = 13.dp
private val DOCK_ICON_SIZE = 20.dp
private val DOCK_ITEM_SPACING = 3.dp
private val FAB_SIZE = 58.dp
private val FAB_ICON_SIZE = 24.dp
private val AVATAR_SIZE = 36.dp
private val AVATAR_ICON_SIZE = 18.dp
private val AVATAR_MARGIN = 16.dp
private val BORDER_STROKE = 1.dp
private const val TOAST_DURATION_MILLIS = 1600L

@Composable
fun DarkLedgerShell(
    modifier: Modifier = Modifier,
    initialTab: DarkShellTab = DarkShellTab.LEDGER,
    onAddClick: () -> Unit = {},
    tabContent: (@Composable (DarkShellTab) -> Unit)? = null,
    entryGateway: DarkEntryGateway? = null,
    readGateway: DarkLedgerReadGateway? = null,
    importGateway: DarkImportGateway? = null,
    readableExportGateway: DarkReadableExportGateway? = null,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    var showMine by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showEntrySheet by rememberSaveable { mutableStateOf(false) }
    var dataVersion by rememberSaveable { mutableStateOf(0) }
    var ledgerRequestedMonth by remember { mutableStateOf<YearMonth?>(null) }
    var selectedAccount by remember { mutableStateOf<DarkAssetAccountItem?>(null) }
    var selectedDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    val selectedDetailTransactionId = selectedDetailId?.let(::TransactionId)
    val navigation = DarkShellNavigation(selectedTab = selectedTab, showMine = showMine)

    DarkLedgerTheme {
        val colors = DarkLedgerTheme.colors
        val density = LocalDensity.current
        val navBarBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val dockBottomPadding = maxOf(DOCK_MIN_BOTTOM_MARGIN, navBarBottom)
        val contentBottomClearance = dockBottomPadding + DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN

        val topOverlay =
            darkShellTopOverlay(
                showEntrySheet = showEntrySheet,
                hasSelectedDetail = selectedDetailTransactionId != null,
                hasSelectedAccount = selectedAccount != null,
                showSearch = showSearch,
            )
        backHandler(topOverlay != null) {
            when (topOverlay) {
                DarkShellOverlay.ENTRY_SHEET -> showEntrySheet = false
                DarkShellOverlay.DETAIL -> selectedDetailId = null
                DarkShellOverlay.ACCOUNT -> selectedAccount = null
                DarkShellOverlay.SEARCH -> showSearch = false
                null -> Unit
            }
        }
        LaunchedEffect(toastMessage) {
            if (toastMessage != null) {
                delay(TOAST_DURATION_MILLIS)
                toastMessage = null
            }
        }
        LaunchedEffect(readGateway) {
            val gateway = readGateway ?: return@LaunchedEffect
            val result =
                try {
                    gateway.bootstrapCatalog(manual = false)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCatalogBootstrapResult()
                }
            if (result.changed) dataVersion += 1
        }

        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(colors.bg),
        ) {
            if (showMine) {
                DarkMineScreen(
                    gateway = importGateway,
                    onBack = {
                        val next = navigation.closeMine()
                        selectedTab = next.selectedTab
                        showMine = next.showMine
                    },
                    onConfirmSuccess = { month ->
                        dataVersion += 1
                        toastMessage = "已确认入账"
                        if (month != null) ledgerRequestedMonth = month
                    },
                    readGateway = readGateway,
                    onCatalogChanged = { dataVersion += 1 },
                    onOpenLedgerMonth = { month ->
                        ledgerRequestedMonth = month
                        val next = navigation.selectTab(DarkShellTab.LEDGER)
                        selectedTab = next.selectedTab
                        showMine = next.showMine
                    },
                    readableExportGateway = readableExportGateway,
                    backHandler = backHandler,
                    backHandlerEnabled = topOverlay == null,
                )
            } else {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(bottom = contentBottomClearance),
                ) {
                    val customTabContent = tabContent
                    if (customTabContent != null) {
                        customTabContent(selectedTab)
                    } else {
                        when (selectedTab) {
                            DarkShellTab.LEDGER ->
                                DarkLedgerTabScreen(
                                    readGateway = readGateway,
                                    dataVersion = dataVersion,
                                    requestedMonth = ledgerRequestedMonth,
                                    onRequestedMonthChange = { ledgerRequestedMonth = it },
                                    onOpenTransaction = { transactionId ->
                                        selectedDetailId = transactionId.value
                                    },
                                    onOpenSearch =
                                        if (readGateway?.searchAvailable == true) {
                                            { showSearch = true }
                                        } else {
                                            null
                                        },
                                )
                            DarkShellTab.ASSETS ->
                                DarkAssetsTabScreen(
                                    readGateway = readGateway,
                                    dataVersion = dataVersion,
                                    onDataChanged = { dataVersion += 1 },
                                    onSelectAccount = { account -> selectedAccount = account },
                                )
                            DarkShellTab.INSIGHTS -> DarkTabPlaceholder(selectedTab)
                        }
                    }
                    if (selectedTab in darkShellMineAvatarTabs && selectedDetailTransactionId == null && selectedAccount == null && !showEntrySheet && !showSearch) {
                        DarkMineAvatarButton(
                            onClick = {
                                val next = navigation.openMine()
                                selectedTab = next.selectedTab
                                showMine = next.showMine
                            },
                            modifier = Modifier.align(Alignment.TopEnd).padding(AVATAR_MARGIN),
                        )
                    }
                }
            }

            if (!showMine && !showSearch && selectedDetailTransactionId == null && selectedAccount == null) {
                DarkFloatingDockBar(
                    selectedTab = selectedTab,
                    onSelectTab = { tab ->
                        val next = navigation.selectTab(tab)
                        selectedTab = next.selectedTab
                        showMine = next.showMine
                    },
                    onAddClick = {
                        onAddClick()
                        showEntrySheet = true
                    },
                    bottomPadding = dockBottomPadding,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            if (showEntrySheet) {
                DarkQuickEntrySheet(
                    gateway = entryGateway,
                    onDismiss = { showEntrySheet = false },
                    onSaved = {
                        showEntrySheet = false
                        dataVersion += 1
                        toastMessage = "已记下"
                    },
                    modifier = Modifier.fillMaxSize(),
                    reloadKey = dataVersion,
                )
            }

            val openAccount = selectedAccount
            if (!showMine && openAccount != null) {
                key(openAccount.accountId.value) {
                    DarkAccountFlowSheet(
                        gateway = readGateway,
                        account = openAccount,
                        onDismiss = { selectedAccount = null },
                        onOpenTransaction = { transactionId -> selectedDetailId = transactionId.value },
                        reloadKey = dataVersion,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (showSearch && !showMine) {
                DarkSearchSheet(
                    gateway = readGateway,
                    onClose = { showSearch = false },
                    onOpenTransaction = { transactionId -> selectedDetailId = transactionId.value },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (selectedDetailTransactionId != null) {
                val transactionId = selectedDetailTransactionId
                key(transactionId.value) {
                    DarkTransactionDetailSheet(
                        gateway = readGateway,
                        transactionId = transactionId,
                        onDismiss = { selectedDetailId = null },
                        onVoidSuccess = {
                            dataVersion += 1
                            selectedDetailId = null
                            toastMessage = "已作废"
                        },
                        reloadKey = dataVersion,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            toastMessage?.let { message ->
                DarkToast(
                    message = message,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = contentBottomClearance),
                )
            }
        }
    }
}

@Composable
private fun DarkTabPlaceholder(tab: DarkShellTab) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tab.placeholderText,
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkMineAvatarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Mine,
            contentDescription = DARK_MINE_LABEL,
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

@Composable
internal fun DarkBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Back,
            contentDescription = "返回",
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

@Composable
private fun DarkToast(
    message: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(colors.surface3)
                .border(BORDER_STROKE, colors.line2, shape)
                .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(
            text = message,
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkFloatingDockBar(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    onAddClick: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = DOCK_HORIZONTAL_PADDING,
                    end = DOCK_HORIZONTAL_PADDING,
                    bottom = bottomPadding,
                ),
        horizontalArrangement = Arrangement.spacedBy(DOCK_CONTROL_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkCapsuleDock(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            modifier = Modifier.weight(1f),
        )
        DarkAddFab(onClick = onAddClick)
    }
}

@Composable
private fun DarkCapsuleDock(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val dockShape = RoundedCornerShape(DOCK_RADIUS)
    Row(
        modifier =
            modifier
                .height(DOCK_HEIGHT)
                .clip(dockShape)
                .background(colors.surface)
                .border(BORDER_STROKE, colors.line2, dockShape)
                .padding(DOCK_INNER_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkShellTab.entries.forEach { tab ->
            DarkDockTabItem(
                tab = tab,
                icon = tab.icon(),
                isSelected = tab == selectedTab,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkDockTabItem(
    tab: DarkShellTab,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val itemShape = RoundedCornerShape(DOCK_ITEM_RADIUS)
    val contentColor = if (isSelected) colors.ink else colors.muted
    val backgroundColor = if (isSelected) colors.surface2 else Color.Transparent

    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .clip(itemShape)
                .background(backgroundColor)
                .semantics { selected = isSelected }
                .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DOCK_ITEM_SPACING, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(DOCK_ICON_SIZE),
        )
        Text(
            text = tab.label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun DarkAddFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(FAB_SIZE)
                .clip(CircleShape)
                .background(colors.ink)
                .border(BORDER_STROKE, colors.ink, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Add,
            contentDescription = "记一笔",
            tint = colors.bg,
            modifier = Modifier.size(FAB_ICON_SIZE),
        )
    }
}

private fun DarkShellTab.icon(): ImageVector =
    when (this) {
        DarkShellTab.LEDGER -> DarkShellIcons.Ledger
        DarkShellTab.ASSETS -> DarkShellIcons.Assets
        DarkShellTab.INSIGHTS -> DarkShellIcons.Insights
    }
