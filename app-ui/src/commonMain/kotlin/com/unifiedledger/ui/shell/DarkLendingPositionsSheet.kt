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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch

@Composable
internal fun DarkLendingPositionsSheet(
    gateway: DarkLendingGateway?,
    onDismiss: () -> Unit,
    onStartLend: (CounterpartyId?) -> Unit = {},
    onStartCollect: (CounterpartyId?) -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    initialCounterpartyId: CounterpartyId? = null,
) {
    val colors = DarkLedgerTheme.colors
    val controller = remember(gateway) { DarkLendingPositionsController(gateway) }
    val scope = rememberCoroutineScope()
    val masked = LocalAppearancePreferences.current.amountMasked()
    var expandedCounterpartyId by rememberSaveable { mutableStateOf(initialCounterpartyId?.value) }
    LaunchedEffect(gateway, reloadKey) {
        controller.load()
        initialCounterpartyId?.let { controller.inspect(it) }
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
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
                        .clickable(role = Role.Button, onClick = {
                            controller.clearSelection()
                            onDismiss()
                        }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = DarkShellIcons.Close,
                    contentDescription = "关闭",
                    tint = colors.ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = DARK_LENDING_POSITIONS_TITLE,
                color = colors.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        val loadedPositions = controller.positions
        if (loadedPositions == null) {
            if (controller.loading) {
                DarkLendingNotice(
                    text = DARK_LENDING_POSITIONS_LOADING_TEXT,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                DarkLendingError(
                    message = controller.loadError ?: DARK_LENDING_POSITIONS_FAILED_TEXT,
                    onRetry = { scope.launch { controller.load() } },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DarkChip(
                    text = DARK_LENDING_START_LEND_TEXT,
                    selected = false,
                    onClick = { onStartLend(null) },
                )
                DarkChip(
                    text = DARK_LENDING_START_COLLECT_TEXT,
                    selected = false,
                    onClick = { onStartCollect(null) },
                )
            }
            if (loadedPositions.isEmpty()) {
                DarkLendingNotice(
                    text = DARK_LENDING_POSITIONS_EMPTY_TEXT,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    loadedPositions.forEach { position ->
                        val expanded = expandedCounterpartyId == position.counterpartyId.value
                        DarkLendingPositionCard(
                            position = position,
                            expanded = expanded,
                            masked = masked,
                            detail =
                                controller.detail?.takeIf {
                                    it.counterpartyId == position.counterpartyId
                                },
                            detailLoading = controller.detailLoading && expanded,
                            detailError =
                                controller.detailError?.takeIf {
                                    expanded && controller.selectedCounterpartyId == position.counterpartyId
                                },
                            onToggle = {
                                if (expanded) {
                                    expandedCounterpartyId = null
                                    controller.clearSelection()
                                } else {
                                    expandedCounterpartyId = position.counterpartyId.value
                                    scope.launch { controller.inspect(position.counterpartyId) }
                                }
                            },
                            onStartLend = { onStartLend(position.counterpartyId) },
                            onStartCollect = { onStartCollect(position.counterpartyId) },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun DarkLendingPositionCard(
    position: LendingPositionView,
    expanded: Boolean,
    masked: Boolean,
    detail: LendingPositionView?,
    detailLoading: Boolean,
    detailError: String?,
    onToggle: () -> Unit,
    onStartLend: () -> Unit,
    onStartCollect: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = position.name,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = position.currency.code,
                    color = colors.faint,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = darkLendingPositionBalanceText(position, masked),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        if (expanded) {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    detailLoading ->
                        Text(
                            text = DARK_LENDING_POSITION_DETAIL_LOADING_TEXT,
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                    detailError != null ->
                        Text(
                            text = detailError,
                            color = colors.signal,
                            fontSize = 12.sp,
                        )
                    detail != null -> {
                        if (detail.history.isEmpty()) {
                            Text(
                                text = DARK_LENDING_HISTORY_EMPTY_TEXT,
                                color = colors.muted,
                                fontSize = 12.sp,
                            )
                        } else {
                            detail.history.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = darkLendingHistoryLabel(entry),
                                        color = colors.muted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = darkLendingHistoryValueText(entry, detail.currency, masked),
                                        color = colors.ink2,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkChip(
                        text = DARK_LENDING_START_LEND_TEXT,
                        selected = false,
                        onClick = onStartLend,
                    )
                    DarkChip(
                        text = DARK_LENDING_START_COLLECT_TEXT,
                        selected = false,
                        onClick = onStartCollect,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkLendingNotice(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = DarkLedgerTheme.colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DarkLendingError(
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
            textAlign = TextAlign.Center,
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
