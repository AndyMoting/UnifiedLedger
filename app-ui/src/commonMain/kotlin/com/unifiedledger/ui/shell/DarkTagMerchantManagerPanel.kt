package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch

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
