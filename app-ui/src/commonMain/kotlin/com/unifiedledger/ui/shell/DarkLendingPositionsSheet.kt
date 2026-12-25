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
import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.occurredAtLocalDateText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val DARK_LENDING_POSITIONS_TITLE = "借贷往来"
internal const val DARK_LENDING_POSITIONS_LOADING_TEXT = "正在读取借贷往来…"
internal const val DARK_LENDING_POSITIONS_FAILED_TEXT = "借贷往来读取失败，请稍后再试"
internal const val DARK_LENDING_POSITIONS_UNWIRED_TEXT = "当前版本暂不支持借贷往来"
internal const val DARK_LENDING_POSITIONS_EMPTY_TEXT = "暂无借贷往来。"
internal const val DARK_LENDING_POSITION_DETAIL_LOADING_TEXT = "正在读取往来记录…"
internal const val DARK_LENDING_POSITION_DETAIL_NOT_FOUND_TEXT = "未找到该往来对象的借贷记录"
internal const val DARK_LENDING_HISTORY_EMPTY_TEXT = "暂无往来记录"
internal const val DARK_LENDING_START_LEND_TEXT = "去借出"
internal const val DARK_LENDING_START_COLLECT_TEXT = "去收回"
internal const val DARK_LENDING_MASKED_AMOUNT_TEXT = "••••"

sealed interface DarkLendingPositionsResult {
    data class Loaded(
        val positions: List<LendingPositionView>,
    ) : DarkLendingPositionsResult

    data class Unavailable(
        val message: String,
    ) : DarkLendingPositionsResult
}

sealed interface DarkLendingPositionLookupResult {
    data class Found(
        val position: LendingPositionView,
    ) : DarkLendingPositionLookupResult

    data object NotFound : DarkLendingPositionLookupResult

    data class Unavailable(
        val message: String,
    ) : DarkLendingPositionLookupResult
}

interface DarkLendingGateway {
    /** True when the active ledger facade exposes the lending read port (pure probe, never a read). */
    val available: Boolean
        get() = true

    suspend fun listPositions(): DarkLendingPositionsResult

    suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult
}

class LedgerLeaseDarkLendingGateway(
    private val leaseScope: LedgerLeaseScope,
) : DarkLendingGateway {
    override val available: Boolean
        get() = leaseScope.probe { facade -> facade.lendingPositions != null } == true

    override suspend fun listPositions(): DarkLendingPositionsResult =
        try {
            val outcome =
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkLendingPositionsResult.Unavailable(NOT_READY_MESSAGE)
                        } else {
                            val port =
                                facade.lendingPositions
                                    ?: return@leasedCurrentGraph DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
                            try {
                                DarkLendingPositionsResult.Loaded(port.listPositions(facade.ledgerId))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
                            }
                        }
                    }
                }
            when (outcome) {
                is LeaseOutcome.Completed ->
                    if (leaseScope.isCurrentGeneration(outcome.generation)) {
                        outcome.value
                    } else {
                        DarkLendingPositionsResult.Unavailable(NOT_READY_MESSAGE)
                    }
                LeaseOutcome.NotReady -> DarkLendingPositionsResult.Unavailable(NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
        }

    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult =
        try {
            val outcome =
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkLendingPositionLookupResult.Unavailable(NOT_READY_MESSAGE)
                        } else {
                            val port =
                                facade.lendingPositions
                                    ?: return@leasedCurrentGraph DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
                            try {
                                val position = port.findPosition(facade.ledgerId, counterpartyId)
                                if (position == null) {
                                    DarkLendingPositionLookupResult.NotFound
                                } else {
                                    DarkLendingPositionLookupResult.Found(position)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
                            }
                        }
                    }
                }
            when (outcome) {
                is LeaseOutcome.Completed ->
                    if (leaseScope.isCurrentGeneration(outcome.generation)) {
                        outcome.value
                    } else {
                        DarkLendingPositionLookupResult.Unavailable(NOT_READY_MESSAGE)
                    }
                LeaseOutcome.NotReady -> DarkLendingPositionLookupResult.Unavailable(NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
        }
}

internal class DarkLendingPositionsController(
    private val gateway: DarkLendingGateway?,
) {
    var positions by mutableStateOf<List<LendingPositionView>?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var selectedCounterpartyId by mutableStateOf<CounterpartyId?>(null)
        private set
    var detail by mutableStateOf<LendingPositionView?>(null)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var detailError by mutableStateOf<String?>(null)
        private set
    var detailRequestToken: Int by mutableStateOf(0)
        private set

    suspend fun load(): DarkLendingPositionsResult {
        // Invalidate any in-flight detail lookup so its stale response cannot overwrite the
        // reloaded positions. Clear detailLoading immediately so a cancelled/failed reload can
        // never leave the expanded row spinning forever.
        detailRequestToken += 1
        val invalidatedToken = detailRequestToken
        detailLoading = false
        loading = true
        loadError = null
        val active = gateway
        if (active == null) {
            loading = false
            positions = null
            loadError = DARK_LENDING_POSITIONS_UNWIRED_TEXT
            return DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
        }
        val result =
            try {
                active.listPositions()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkLendingPositionsResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
            } finally {
                loading = false
            }
        when (result) {
            is DarkLendingPositionsResult.Loaded -> {
                positions = result.positions
                loadError = null
                val selected = selectedCounterpartyId
                if (selected != null && detailRequestToken == invalidatedToken) {
                    // Re-run the detail lookup for the still-expanded counterparty after reload.
                    inspect(selected)
                }
            }
            is DarkLendingPositionsResult.Unavailable -> {
                positions = null
                loadError = result.message
                clearSelection()
            }
        }
        return result
    }

    suspend fun inspect(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
        selectedCounterpartyId = counterpartyId
        val token = ++detailRequestToken
        detailLoading = true
        detailError = null
        val active = gateway
        if (active == null) {
            if (isCurrentDetailRequest(token, counterpartyId)) {
                detailLoading = false
                detail = null
                detailError = DARK_LENDING_POSITIONS_UNWIRED_TEXT
            }
            return DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_UNWIRED_TEXT)
        }
        val result =
            try {
                active.findPosition(counterpartyId)
            } catch (cancelled: CancellationException) {
                if (isCurrentDetailRequest(token, counterpartyId)) detailLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkLendingPositionLookupResult.Unavailable(DARK_LENDING_POSITIONS_FAILED_TEXT)
            }
        if (!isCurrentDetailRequest(token, counterpartyId)) return result
        detailLoading = false
        when (result) {
            is DarkLendingPositionLookupResult.Found -> {
                detail = result.position
                detailError = null
            }
            DarkLendingPositionLookupResult.NotFound -> {
                detail = null
                detailError = DARK_LENDING_POSITION_DETAIL_NOT_FOUND_TEXT
            }
            is DarkLendingPositionLookupResult.Unavailable -> {
                detail = null
                detailError = result.message
            }
        }
        return result
    }

    fun clearSelection() {
        detailRequestToken += 1
        selectedCounterpartyId = null
        detail = null
        detailLoading = false
        detailError = null
    }

    private fun isCurrentDetailRequest(
        token: Int,
        counterpartyId: CounterpartyId,
    ): Boolean = token == detailRequestToken && selectedCounterpartyId == counterpartyId
}

internal fun darkLendingMaskAmountText(
    text: String,
    masked: Boolean,
): String = if (masked) DARK_LENDING_MASKED_AMOUNT_TEXT else text

internal fun darkLendingAmountText(
    currency: CurrencyUnit,
    minorUnits: Long,
    masked: Boolean,
): String =
    if (masked) {
        DARK_LENDING_MASKED_AMOUNT_TEXT
    } else {
        "${formatMinorUnits(minorUnits, currency.precision)} ${currency.code}"
    }

internal fun darkLendingPositionBalanceText(
    position: LendingPositionView,
    masked: Boolean,
): String = darkLendingAmountText(position.currency, position.principalBalanceMinor, masked)

internal fun darkLendingHistoryLabel(entry: LendingPositionHistoryView): String =
    when (entry.behavior) {
        ManualLendingBehavior.LEND -> "${occurredAtLocalDateText(entry.occurredAt)} · 借出"
        ManualLendingBehavior.COLLECT -> "${occurredAtLocalDateText(entry.occurredAt)} · 收回"
    }

internal fun darkLendingHistoryValueText(
    entry: LendingPositionHistoryView,
    currency: CurrencyUnit,
    masked: Boolean,
): String = "${darkLendingAmountText(currency, entry.amountMinor, masked)} · 余额 ${darkLendingAmountText(currency, entry.principalBalanceAfterMinor, masked)}"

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
