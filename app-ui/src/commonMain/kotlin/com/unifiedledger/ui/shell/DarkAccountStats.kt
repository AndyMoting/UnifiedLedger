package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException

internal const val DARK_ACCOUNT_STATS_TITLE: String = "收支汇总"
internal const val DARK_ACCOUNT_STATS_LOADING_MESSAGE: String = "正在读取统计…"
internal const val DARK_ACCOUNT_STATS_MASKED_DESCRIPTION: String = "收支汇总，金额已隐藏"

/** Identity of one bounded account-stats request; stale responses must match every field. */
internal data class DarkAccountStatsKey(
    val ledgerId: LedgerId?,
    val accountId: AccountId,
    val recoveryGeneration: Int,
    val dataVersion: Int,
    val requestSequence: Int,
) {
    fun matches(
        ledgerId: LedgerId?,
        accountId: AccountId,
        recoveryGeneration: Int,
        dataVersion: Int,
    ): Boolean =
        this.ledgerId == ledgerId &&
            this.accountId == accountId &&
            this.recoveryGeneration == recoveryGeneration &&
            this.dataVersion == dataVersion
}

internal sealed interface DarkAccountStatsState {
    data object Loading : DarkAccountStatsState

    data class Loaded(
        val data: DarkAccountStatsData,
    ) : DarkAccountStatsState

    data class Failed(
        val message: String,
    ) : DarkAccountStatsState
}

/**
 * Independent bounded stats controller. Every load starts a new epoch and request sequence and
 * lands only when the ledger, account, recovery generation and dataVersion still match, so paging
 * the account flow (or switching cards) never leaks another account's numbers.
 */
internal class DarkAccountStatsController(
    private val gateway: DarkLedgerReadGateway?,
) {
    var state: DarkAccountStatsState by mutableStateOf(DarkAccountStatsState.Loading)
        private set
    var key: DarkAccountStatsKey? by mutableStateOf<DarkAccountStatsKey?>(null)
        private set
    private var epoch: Int = 0
    private var requestSequence: Int = 0

    suspend fun load(
        ledgerId: LedgerId?,
        accountId: AccountId,
        recoveryGeneration: Int,
        dataVersion: Int,
    ) {
        val currentEpoch = ++epoch
        val requestKey =
            DarkAccountStatsKey(
                ledgerId = ledgerId ?: gateway?.ledgerId,
                accountId = accountId,
                recoveryGeneration = recoveryGeneration,
                dataVersion = dataVersion,
                requestSequence = ++requestSequence,
            )
        key = requestKey
        state = DarkAccountStatsState.Loading
        val active = gateway
        if (active == null) {
            state = DarkAccountStatsState.Failed(DARK_ACCOUNT_STATS_UNWIRED_MESSAGE)
            return
        }
        val result =
            try {
                active.loadAccountStats(accountId)
            } catch (cancelled: CancellationException) {
                if (currentEpoch == epoch) state = DarkAccountStatsState.Loading
                throw cancelled
            } catch (failure: Exception) {
                DarkAccountStatsResult.Unavailable(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE)
            }
        // Landing checks run on the caller dispatcher (outside the gateway's IO block) so a stale
        // response from another account, ledger, generation or dataVersion is dropped here.
        if (currentEpoch != epoch || key != requestKey) return
        state =
            when (result) {
                is DarkAccountStatsResult.Loaded ->
                    if (result.data.accountId != accountId) {
                        DarkAccountStatsState.Failed(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE)
                    } else {
                        DarkAccountStatsState.Loaded(result.data)
                    }
                is DarkAccountStatsResult.Unavailable -> DarkAccountStatsState.Failed(result.message)
            }
    }
}

internal fun darkAccountStatsVisibleState(
    state: DarkAccountStatsState,
    key: DarkAccountStatsKey?,
    ledgerId: LedgerId?,
    accountId: AccountId?,
    recoveryGeneration: Int,
    dataVersion: Int,
): DarkAccountStatsState =
    if (accountId != null && key != null && key.matches(ledgerId, accountId, recoveryGeneration, dataVersion)) {
        state
    } else {
        DarkAccountStatsState.Loading
    }

internal data class DarkAccountStatsFigures(
    val currency: CurrencyUnit,
    val inflowMinorUnits: Long,
    val outflowMinorUnits: Long,
    val netMinorUnits: Long,
    val postingCount: Int,
)

/** Exact account figures for the account's own currency; null when the payload is not this account. */
internal fun darkAccountStatsFigures(
    account: DarkAssetAccountItem,
    data: DarkAccountStatsData,
): DarkAccountStatsFigures? {
    if (data.accountId != account.accountId) return null
    val row = data.items.firstOrNull { it.currency == account.currency }
    if (row == null) {
        if (data.items.isNotEmpty()) return null
        return DarkAccountStatsFigures(
            currency = account.currency,
            inflowMinorUnits = 0L,
            outflowMinorUnits = 0L,
            netMinorUnits = 0L,
            postingCount = 0,
        )
    }
    if (row.inflowMinorUnits < 0L || row.outflowMinorUnits > 0L) return null
    if (row.netMinorUnits != row.inflowMinorUnits + row.outflowMinorUnits) return null
    if (row.postingCount < 0) return null
    return DarkAccountStatsFigures(
        currency = row.currency,
        inflowMinorUnits = row.inflowMinorUnits,
        outflowMinorUnits = row.outflowMinorUnits,
        netMinorUnits = row.netMinorUnits,
        postingCount = row.postingCount,
    )
}

internal data class DarkAccountStatsPresentation(
    val inflowText: String,
    val outflowText: String,
    val netText: String,
    val postingCountText: String,
    val contentDescription: String,
    val netNegative: Boolean,
    val masked: Boolean,
)

internal fun darkAccountStatsPresentation(
    account: DarkAssetAccountItem,
    data: DarkAccountStatsData,
    masked: Boolean,
): DarkAccountStatsPresentation? {
    val figures = darkAccountStatsFigures(account, data) ?: return null
    val countText = "共 ${figures.postingCount} 笔"
    if (masked) {
        return DarkAccountStatsPresentation(
            inflowText = QUIET_AMOUNT_MASK_PLACEHOLDER,
            outflowText = QUIET_AMOUNT_MASK_PLACEHOLDER,
            netText = QUIET_AMOUNT_MASK_PLACEHOLDER,
            postingCountText = countText,
            contentDescription = DARK_ACCOUNT_STATS_MASKED_DESCRIPTION,
            netNegative = false,
            masked = true,
        )
    }
    val inflowText = presentationAmountText(figures.inflowMinorUnits, figures.currency)
    val outflowText = presentationAmountText(figures.outflowMinorUnits, figures.currency)
    val netText = presentationAmountText(figures.netMinorUnits, figures.currency)
    return DarkAccountStatsPresentation(
        inflowText = inflowText,
        outflowText = outflowText,
        netText = netText,
        postingCountText = countText,
        contentDescription = "收支汇总，流入 $inflowText，流出 $outflowText，净额 $netText，$countText",
        netNegative = figures.netMinorUnits < 0L,
        masked = false,
    )
}

@Composable
internal fun DarkAccountStatsSection(
    account: DarkAssetAccountItem,
    state: DarkAccountStatsState,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val shape = RoundedCornerShape(18.dp)
    val toggleLabel = darkAccountStatsToggleLabel(expanded)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = toggleLabel,
                        onClick = onToggle,
                    ).semantics { contentDescription = toggleLabel }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = DARK_ACCOUNT_STATS_TITLE,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                color = colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (expanded) {
            when (state) {
                DarkAccountStatsState.Loading ->
                    Text(
                        text = DARK_ACCOUNT_STATS_LOADING_MESSAGE,
                        color = colors.muted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    )
                is DarkAccountStatsState.Failed ->
                    DarkAccountStatsFailure(message = state.message, onRetry = onRetry)
                is DarkAccountStatsState.Loaded -> {
                    val presentation = darkAccountStatsPresentation(account, state.data, masked)
                    if (presentation == null) {
                        DarkAccountStatsFailure(
                            message = DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE,
                            onRetry = onRetry,
                        )
                    } else {
                        DarkAccountStatsFiguresRow(presentation = presentation)
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkAccountStatsFailure(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = message,
            color = colors.signalText,
            fontSize = 12.sp,
        )
        Text(
            text = "重试",
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "重试读取账户统计",
                        onClick = onRetry,
                    ).padding(vertical = 4.dp),
        )
    }
}

internal fun darkAccountStatsToggleLabel(expanded: Boolean): String =
    if (expanded) "收起收支汇总" else "展开收支汇总"

@Composable
private fun DarkAccountStatsFiguresRow(presentation: DarkAccountStatsPresentation) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { contentDescription = presentation.contentDescription }
                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DarkAccountStatsFigure(label = "流入", value = presentation.inflowText, negative = false, modifier = Modifier.weight(1f))
            DarkAccountStatsFigure(
                label = "流出",
                value = presentation.outflowText,
                negative = !presentation.masked && presentation.outflowText.startsWith("-"),
                modifier = Modifier.weight(1f),
            )
            DarkAccountStatsFigure(
                label = "净额",
                value = presentation.netText,
                negative = presentation.netNegative,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = presentation.postingCountText,
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun DarkAccountStatsFigure(
    label: String,
    value: String,
    negative: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = value,
            color = if (negative) colors.red else colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
