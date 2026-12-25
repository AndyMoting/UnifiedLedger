package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

internal enum class DarkTagMerchantManagerTab(
    val label: String,
) {
    TAGS("标签"),
    MERCHANTS("商家"),
    COUNTERPARTIES("往来对象"),
}

internal fun darkManagerSupportsDelete(tab: DarkTagMerchantManagerTab): Boolean = tab != DarkTagMerchantManagerTab.COUNTERPARTIES

internal fun darkManagerSupportsDelete(kind: CatalogItemKind?): Boolean = kind == CatalogItemKind.TAG || kind == CatalogItemKind.MERCHANT

internal class DarkTagMerchantManagerController(
    private val gateway: DarkTagMerchantGateway?,
    private val onBusyChanged: ((Boolean) -> Unit)? = null,
) {
    var catalog by mutableStateOf<DarkTagMerchantCatalog?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var feedbackMessage by mutableStateOf<String?>(null)
        private set
    var feedbackIsError by mutableStateOf(false)
        private set

    val catalogAvailable: Boolean
        get() = gateway?.catalogAvailable == true

    val counterpartyAvailable: Boolean
        get() = gateway?.counterpartyAvailable == true

    /** Dismissal and exit navigation are blocked while any catalog write is in flight. */
    val canDismiss: Boolean
        get() = !busy

    private fun updateBusy(value: Boolean) {
        if (busy == value) return
        busy = value
        onBusyChanged?.invoke(value)
    }

    suspend fun load(): DarkTagMerchantCatalogResult {
        loading = true
        loadError = null
        val active = gateway
        if (active == null) {
            loading = false
            loadError = "当前暂不支持标签与商家管理"
            catalog = null
            return DarkTagMerchantCatalogResult.Unavailable(loadError.orEmpty())
        }
        val result =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            } finally {
                loading = false
            }
        when (result) {
            is DarkTagMerchantCatalogResult.Loaded -> {
                catalog = result.catalog
                loadError = null
            }
            is DarkTagMerchantCatalogResult.Unavailable -> {
                catalog = null
                loadError = result.message
            }
        }
        return result
    }

    fun clearFeedback() {
        feedbackMessage = null
        feedbackIsError = false
    }

    suspend fun createTag(name: String): DarkTagMerchantCommandOutcome = runCatalogCommand { it.createCatalogItem(CatalogItemKind.TAG, name) }

    suspend fun createMerchant(name: String): DarkTagMerchantCommandOutcome = runCatalogCommand { it.createCatalogItem(CatalogItemKind.MERCHANT, name) }

    suspend fun renameItem(
        item: DarkTagMerchantItem,
        name: String,
    ): DarkTagMerchantCommandOutcome = runCatalogCommand { it.renameCatalogItem(item.id, name, item.revision, item.kind) }

    suspend fun setItemActive(
        item: DarkTagMerchantItem,
        active: Boolean,
    ): DarkTagMerchantCommandOutcome = runCatalogCommand { it.setCatalogItemActive(item.id, active, item.revision, item.kind) }

    suspend fun deleteItem(item: DarkTagMerchantItem): DarkTagMerchantCommandOutcome = runCatalogCommand { it.deleteCatalogItem(item.id, item.revision, item.kind) }

    suspend fun createCounterparty(name: String): DarkCounterpartyCommandOutcome = runCounterpartyCommand { it.createCounterparty(name) }

    suspend fun renameCounterparty(
        item: DarkCounterpartyItem,
        name: String,
    ): DarkCounterpartyCommandOutcome = runCounterpartyCommand { it.renameCounterparty(item.id, name) }

    suspend fun setCounterpartyActive(
        item: DarkCounterpartyItem,
        active: Boolean,
    ): DarkCounterpartyCommandOutcome = runCounterpartyCommand { it.setCounterpartyActive(item.id, active) }

    private suspend fun runCatalogCommand(
        operation: suspend (DarkTagMerchantGateway) -> DarkTagMerchantCommandOutcome,
    ): DarkTagMerchantCommandOutcome {
        val active =
            gateway
                ?: return DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
        if (busy) return DarkTagMerchantCommandOutcome.Unavailable("正在处理，请稍候")
        updateBusy(true)
        clearFeedback()
        val result =
            try {
                operation(active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCommandOutcome.Unavailable("操作未生效，请稍后再试")
            } finally {
                updateBusy(false)
            }
        when (result) {
            DarkTagMerchantCommandOutcome.Accepted -> {
                feedbackMessage = "已保存"
                feedbackIsError = false
                reloadAfterWrite()
            }
            DarkTagMerchantCommandOutcome.NoChange -> {
                feedbackMessage = "没有变化"
                feedbackIsError = false
                reloadAfterWrite()
            }
            is DarkTagMerchantCommandOutcome.Rejected -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
            is DarkTagMerchantCommandOutcome.Conflict -> {
                feedbackMessage =
                    if (
                        result.failureCode == TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT ||
                        result.failureCode == TagMerchantFailureCode.REQUEST_IDENTITY_CONFLICT
                    ) {
                        "目录已变化，已刷新，请重试"
                    } else {
                        "${result.message}，请重试"
                    }
                feedbackIsError = true
                reloadAfterWrite()
            }
            is DarkTagMerchantCommandOutcome.Unavailable -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
        }
        return result
    }

    private suspend fun runCounterpartyCommand(
        operation: suspend (DarkTagMerchantGateway) -> DarkCounterpartyCommandOutcome,
    ): DarkCounterpartyCommandOutcome {
        val active =
            gateway
                ?: return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
        if (busy) return DarkCounterpartyCommandOutcome.Unavailable("正在处理，请稍候")
        updateBusy(true)
        clearFeedback()
        val result =
            try {
                operation(active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCounterpartyCommandOutcome.Unavailable("操作未生效，请稍后再试")
            } finally {
                updateBusy(false)
            }
        when (result) {
            is DarkCounterpartyCommandOutcome.Accepted -> {
                feedbackMessage = "已保存"
                feedbackIsError = false
                reloadAfterWrite()
            }
            is DarkCounterpartyCommandOutcome.NoChange -> {
                feedbackMessage = "没有变化"
                feedbackIsError = false
                reloadAfterWrite()
            }
            is DarkCounterpartyCommandOutcome.Rejected -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
            is DarkCounterpartyCommandOutcome.Unavailable -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
        }
        return result
    }

    private suspend fun reloadAfterWrite() {
        load()
    }
}

@Composable
internal fun DarkTagMerchantManagerPanel(
    gateway: DarkTagMerchantGateway?,
    onDismiss: () -> Unit,
    onCatalogChanged: () -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    onBusyChanged: (Boolean) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val latestOnBusyChanged = rememberUpdatedState(onBusyChanged)
    val controller =
        remember(gateway) {
            DarkTagMerchantManagerController(
                gateway = gateway,
                onBusyChanged = { busy -> latestOnBusyChanged.value(busy) },
            )
        }
    val scope = rememberCoroutineScope()
    LaunchedEffect(gateway, reloadKey) {
        controller.load()
    }
    DisposableEffect(Unit) {
        onDispose { latestOnBusyChanged.value(false) }
    }
    val tabs =
        buildList {
            if (controller.catalogAvailable) {
                add(DarkTagMerchantManagerTab.TAGS)
                add(DarkTagMerchantManagerTab.MERCHANTS)
            }
            if (controller.counterpartyAvailable) add(DarkTagMerchantManagerTab.COUNTERPARTIES)
        }
    var selectedTabName by rememberSaveable { mutableStateOf(DarkTagMerchantManagerTab.TAGS.name) }
    val selectedTab =
        tabs.firstOrNull { it.name == selectedTabName }
            ?: tabs.firstOrNull()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkManagerTopBar(
            title = "标签 / 商家 / 往来对象",
            onDismiss = { if (controller.canDismiss) onDismiss() },
            canDismiss = controller.canDismiss,
        )
        if (tabs.isEmpty()) {
            DarkManagerNotice(
                text = controller.loadError ?: "当前暂不支持标签与商家管理",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEach { tab ->
                DarkChip(
                    text = tab.label,
                    selected = tab == selectedTab,
                    enabled = controller.canDismiss,
                    onClick = {
                        if (controller.canDismiss) {
                            selectedTabName = tab.name
                            controller.clearFeedback()
                        }
                    },
                )
            }
        }
        controller.feedbackMessage?.let { message ->
            Text(
                text = message,
                color = if (controller.feedbackIsError) colors.signal else colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        val catalog = controller.catalog
        if (catalog == null) {
            if (controller.loading) {
                DarkManagerNotice(
                    text = "正在读取目录…",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                DarkManagerError(
                    message = controller.loadError ?: DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE,
                    onRetry = { scope.launch { controller.load() } },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        } else {
            when (selectedTab) {
                DarkTagMerchantManagerTab.TAGS ->
                    DarkManagerCatalogTab(
                        items = catalog.tags,
                        kind = CatalogItemKind.TAG,
                        controller = controller,
                        scope = scope,
                        onCatalogChanged = onCatalogChanged,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                DarkTagMerchantManagerTab.MERCHANTS ->
                    DarkManagerCatalogTab(
                        items = catalog.merchants,
                        kind = CatalogItemKind.MERCHANT,
                        controller = controller,
                        scope = scope,
                        onCatalogChanged = onCatalogChanged,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                DarkTagMerchantManagerTab.COUNTERPARTIES ->
                    DarkManagerCounterpartyTab(
                        items = catalog.counterparties,
                        controller = controller,
                        scope = scope,
                        onCatalogChanged = onCatalogChanged,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                null -> Unit
            }
        }
    }
}

@Composable
private fun DarkManagerTopBar(
    title: String,
    onDismiss: () -> Unit,
    canDismiss: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, CircleShape)
                    .clickable(enabled = canDismiss, role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DarkShellIcons.Close,
                contentDescription = "关闭",
                tint = if (canDismiss) colors.ink else colors.faint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkManagerNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = DarkLedgerTheme.colors.muted,
            fontSize = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun DarkManagerError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkSecondaryButton(
            text = "重试",
            enabled = true,
            onClick = onRetry,
            modifier = Modifier.width(120.dp),
        )
    }
}

@Composable
private fun DarkManagerCatalogTab(
    items: List<DarkTagMerchantItem>,
    kind: CatalogItemKind,
    controller: DarkTagMerchantManagerController,
    scope: CoroutineScope,
    onCatalogChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    var nameInput by rememberSaveable(kind) { mutableStateOf("") }
    var renamingId by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable(kind) { mutableStateOf("") }
    var confirmDeleteId by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    val liveItems = items.filter { !it.tombstoned }
    val tombstonedItems = items.filter { it.tombstoned }
    val createLabel = if (kind == CatalogItemKind.TAG) "新建标签" else "新建商家"
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DarkManagerTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                placeholder = if (kind == CatalogItemKind.TAG) "标签名称" else "商家名称",
                enabled = !controller.busy,
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(112.dp)) {
                DarkPrimaryButton(
                    text = createLabel,
                    enabled = !controller.busy && nameInput.isNotBlank(),
                    onClick = {
                        val name = nameInput
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            val result =
                                if (kind == CatalogItemKind.TAG) {
                                    controller.createTag(name)
                                } else {
                                    controller.createMerchant(name)
                                }
                            if (result == DarkTagMerchantCommandOutcome.Accepted) {
                                nameInput = ""
                                onCatalogChanged()
                            }
                        }
                    },
                )
            }
        }
        if (liveItems.isEmpty() && tombstonedItems.isEmpty()) {
            Text(
                text = if (kind == CatalogItemKind.TAG) "还没有标签，先新建一个吧。" else "还没有商家，先新建一个吧。",
                color = colors.muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        liveItems.forEach { item ->
            DarkManagerCatalogItemRow(
                item = item,
                renaming = renamingId == item.id,
                renameText = renameText,
                onRenameTextChange = { renameText = it },
                onStartRename = {
                    renamingId = item.id
                    renameText = item.name
                    confirmDeleteId = null
                    controller.clearFeedback()
                },
                onCancelRename = { renamingId = null },
                onSubmitRename = {
                    val name = renameText
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        val result = controller.renameItem(item, name)
                        if (result == DarkTagMerchantCommandOutcome.Accepted) {
                            renamingId = null
                            onCatalogChanged()
                        }
                    }
                },
                busy = controller.busy,
                confirmingDelete = confirmDeleteId == item.id,
                onRequestDelete = {
                    confirmDeleteId = item.id
                    controller.clearFeedback()
                },
                onCancelDelete = { confirmDeleteId = null },
                onConfirmDelete = {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        val result = controller.deleteItem(item)
                        if (result == DarkTagMerchantCommandOutcome.Accepted) {
                            confirmDeleteId = null
                            onCatalogChanged()
                        }
                    }
                },
                onToggleActive = {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        val result = controller.setItemActive(item, !item.active)
                        if (result == DarkTagMerchantCommandOutcome.Accepted) onCatalogChanged()
                    }
                },
            )
        }
        if (tombstonedItems.isNotEmpty()) {
            Text(
                text = "已删除（仅查看）",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 8.dp),
            )
            tombstonedItems.forEach { item ->
                DarkManagerCard {
                    Text(
                        text = "${item.name}（已删除）",
                        color = colors.faint,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DarkManagerCatalogItemRow(
    item: DarkTagMerchantItem,
    renaming: Boolean,
    renameText: String,
    onRenameTextChange: (String) -> Unit,
    onStartRename: () -> Unit,
    onCancelRename: () -> Unit,
    onSubmitRename: () -> Unit,
    busy: Boolean,
    confirmingDelete: Boolean,
    onRequestDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onToggleActive: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkManagerCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.name,
                color = if (item.active) colors.ink else colors.muted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!item.active) {
                Text(
                    text = "已停用",
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
        }
        if (renaming) {
            DarkManagerTextField(
                value = renameText,
                onValueChange = onRenameTextChange,
                placeholder = "新名称",
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    DarkSecondaryButton(
                        text = "取消",
                        enabled = !busy,
                        onClick = onCancelRename,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    DarkPrimaryButton(
                        text = if (busy) "正在保存…" else "保存名称",
                        enabled = !busy && renameText.isNotBlank(),
                        onClick = onSubmitRename,
                    )
                }
            }
        } else if (confirmingDelete) {
            Text(
                text = "确认删除「${item.name}」？删除后不可再选。",
                color = colors.ink2,
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    DarkSecondaryButton(
                        text = "取消",
                        enabled = !busy,
                        onClick = onCancelDelete,
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    DarkManagerDestructiveButton(
                        text = if (busy) "正在处理…" else "确认删除",
                        enabled = !busy,
                        onClick = onConfirmDelete,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DarkManagerActionText(text = "改名", enabled = !busy, onClick = onStartRename)
                DarkManagerActionText(
                    text = if (item.active) "停用" else "启用",
                    enabled = !busy,
                    onClick = onToggleActive,
                )
                if (darkManagerSupportsDelete(item.kind)) {
                    DarkManagerActionText(
                        text = "删除",
                        enabled = !busy,
                        destructive = true,
                        onClick = onRequestDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkManagerCounterpartyTab(
    items: List<DarkCounterpartyItem>,
    controller: DarkTagMerchantManagerController,
    scope: CoroutineScope,
    onCatalogChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    var nameInput by rememberSaveable { mutableStateOf("") }
    var renamingId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DarkManagerTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                placeholder = "往来对象名称",
                enabled = !controller.busy,
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(132.dp)) {
                DarkPrimaryButton(
                    text = "新建往来对象",
                    enabled = !controller.busy && nameInput.isNotBlank(),
                    onClick = {
                        val name = nameInput
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            val result = controller.createCounterparty(name)
                            if (result is DarkCounterpartyCommandOutcome.Accepted) {
                                nameInput = ""
                                onCatalogChanged()
                            }
                        }
                    },
                )
            }
        }
        if (items.isEmpty()) {
            Text(
                text = "还没有往来对象，先新建一个吧。",
                color = colors.muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        items.forEach { item ->
            val renaming = renamingId == item.id.value
            DarkManagerCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.name,
                        color = if (item.active) colors.ink else colors.muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!item.active) {
                        Text(
                            text = "已停用",
                            color = colors.faint,
                            fontSize = 11.sp,
                        )
                    }
                }
                if (renaming) {
                    DarkManagerTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        placeholder = "新名称",
                        enabled = !controller.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            DarkSecondaryButton(
                                text = "取消",
                                enabled = !controller.busy,
                                onClick = { renamingId = null },
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            DarkPrimaryButton(
                                text = if (controller.busy) "正在保存…" else "保存名称",
                                enabled = !controller.busy && renameText.isNotBlank(),
                                onClick = {
                                    val name = renameText
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        val result = controller.renameCounterparty(item, name)
                                        if (result is DarkCounterpartyCommandOutcome.Accepted) {
                                            renamingId = null
                                            onCatalogChanged()
                                        }
                                    }
                                },
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DarkManagerActionText(
                            text = "改名",
                            enabled = !controller.busy,
                            onClick = {
                                renamingId = item.id.value
                                renameText = item.name
                                controller.clearFeedback()
                            },
                        )
                        DarkManagerActionText(
                            text = if (item.active) "停用" else "启用",
                            enabled = !controller.busy,
                            onClick = {
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    val result = controller.setCounterpartyActive(item, !item.active)
                                    if (result is DarkCounterpartyCommandOutcome.Accepted) onCatalogChanged()
                                }
                            },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DarkManagerCard(content: @Composable () -> Unit) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun DarkManagerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(color = if (enabled) colors.ink else colors.muted, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            modifier
                .height(44.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.faint,
                            fontSize = 14.sp,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}

@Composable
private fun DarkManagerActionText(
    text: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(if (destructive) colors.signalSoft else colors.surface2)
                .border(1.dp, if (destructive) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color =
                when {
                    !enabled -> colors.faint
                    destructive -> colors.signal
                    else -> colors.accentText
                },
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkManagerDestructiveButton(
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
                .height(44.dp)
                .clip(shape)
                .background(if (enabled) colors.signalSoft else colors.surface3)
                .border(1.dp, if (enabled) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.signal else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
