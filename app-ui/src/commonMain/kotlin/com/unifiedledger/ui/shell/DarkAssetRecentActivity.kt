package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException

internal const val DARK_RECENT_ACTIVITY_MAX_ROWS: Int = 2
internal const val DARK_RECENT_ACTIVITY_LOADING_MESSAGE: String = "正在读取最近变动…"
internal const val DARK_RECENT_ACTIVITY_EMPTY_MESSAGE: String = "还没有变动"
internal const val DARK_RECENT_ACTIVITY_FAILED_MESSAGE: String = "最近变动读取失败 · 重试"
internal const val DARK_RECENT_ACTIVITY_VIEW_ALL_LABEL: String = "查看全部"

/** Identity of one recent-activity request: stale responses must match every field. */
internal data class RecentKey(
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

internal sealed interface RecentActivityState {
    data object Loading : RecentActivityState

    data object Empty : RecentActivityState

    data class Rows(
        val rows: List<DarkAccountPostingItem>,
    ) : RecentActivityState

    data class Failed(
        val reason: String,
    ) : RecentActivityState
}

/**
 * Recent-activity controller for the committed active account. It follows the epoch protection
 * of [DarkAccountFlowController]: every load starts a new epoch and sequence, immediately clears
 * the previous card rows to Loading, and drops any response that belongs to an older epoch.
 */
internal class DarkAssetRecentActivityController(
    private val gateway: DarkLedgerReadGateway?,
) {
    var state: RecentActivityState by mutableStateOf(RecentActivityState.Loading)
        private set
    var key: RecentKey? by mutableStateOf<RecentKey?>(null)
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
            RecentKey(
                ledgerId = ledgerId ?: gateway?.ledgerId,
                accountId = accountId,
                recoveryGeneration = recoveryGeneration,
                dataVersion = dataVersion,
                requestSequence = ++requestSequence,
            )
        key = requestKey
        state = RecentActivityState.Loading
        val active = gateway
        if (active == null) {
            state = RecentActivityState.Failed(DARK_RECENT_ACTIVITY_FAILED_MESSAGE)
            return
        }
        val result =
            try {
                active.loadAccountFlow(accountId, cursor = null)
            } catch (cancelled: CancellationException) {
                if (currentEpoch == epoch) state = RecentActivityState.Loading
                throw cancelled
            } catch (failure: Exception) {
                DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE)
            }
        if (currentEpoch != epoch || key != requestKey) return
        state =
            when (result) {
                is DarkAccountFlowResult.Loaded -> {
                    val rows = darkRecentActivityRows(result.data.items)
                    if (rows.isEmpty()) RecentActivityState.Empty else RecentActivityState.Rows(rows)
                }
                is DarkAccountFlowResult.Unavailable -> RecentActivityState.Failed(DARK_RECENT_ACTIVITY_FAILED_MESSAGE)
            }
    }
}

/**
 * Keeps old rows out of composition until the controller has loaded the expected key. A changed
 * account, ledger, recovery generation or dataVersion therefore reads as Loading, never as the
 * previous card's rows.
 */
internal fun darkRecentActivityVisibleState(
    state: RecentActivityState,
    key: RecentKey?,
    ledgerId: LedgerId?,
    accountId: AccountId?,
    recoveryGeneration: Int,
    dataVersion: Int,
): RecentActivityState =
    if (accountId != null && key != null && key.matches(ledgerId, accountId, recoveryGeneration, dataVersion)) {
        state
    } else {
        RecentActivityState.Loading
    }

/** First page already arrives in P806 fund-occurrence order, so the top two rows stay in order. */
internal fun darkRecentActivityRows(items: List<DarkAccountPostingItem>): List<DarkAccountPostingItem> = items.take(DARK_RECENT_ACTIVITY_MAX_ROWS)

internal fun darkRecentActivityTitle(account: DarkAssetAccountItem): String = "最近变动 · ${account.displayName}"

internal data class DarkRecentActivityRowPresentation(
    val postingId: PostingId,
    val transactionId: TransactionId,
    val title: String,
    val metaText: String,
    val amountText: String,
    val contentDescription: String,
    val negative: Boolean,
)

/**
 * Display projection for one recent posting row. Rows stay keyed by [PostingId], never by
 * transaction id, so one transaction with two legs on the account keeps both rows. In privacy
 * hidden mode the amount uses the direction-independent QuietAmountText placeholder and the
 * accessibility description drops the amount and its direction.
 */
internal fun darkRecentActivityRowPresentation(
    item: DarkAccountPostingItem,
    privacyHidden: Boolean,
): DarkRecentActivityRowPresentation {
    val amountText = if (privacyHidden) QUIET_AMOUNT_MASK_PLACEHOLDER else item.amountText
    val contentDescription =
        buildString {
            append(item.title)
            append("，")
            append(item.dateText)
            append("，")
            append(item.kindLabel)
            append("，")
            if (privacyHidden) {
                append("金额已隐藏")
            } else {
                append(item.amountText)
            }
        }
    return DarkRecentActivityRowPresentation(
        postingId = item.postingId,
        transactionId = item.transactionId,
        title = item.title,
        metaText = "${item.dateText} · ${item.kindLabel}",
        amountText = amountText,
        contentDescription = contentDescription,
        negative = !privacyHidden && item.minorUnits < 0L,
    )
}

@Composable
internal fun DarkAssetRecentActivitySection(
    account: DarkAssetAccountItem,
    state: RecentActivityState,
    onOpenTransaction: (TransactionId) -> Unit,
    onRetry: () -> Unit,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
    privacyHidden: Boolean = LocalAmountMask.current,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = darkRecentActivityTitle(account),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = DARK_RECENT_ACTIVITY_VIEW_ALL_LABEL,
                color = colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "查看全部账户流水",
                            onClick = onViewAll,
                        ).semantics { contentDescription = "查看 ${account.displayName} 的全部账户流水" }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        when (state) {
            RecentActivityState.Loading ->
                Text(
                    text = DARK_RECENT_ACTIVITY_LOADING_MESSAGE,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            RecentActivityState.Empty ->
                Text(
                    text = DARK_RECENT_ACTIVITY_EMPTY_MESSAGE,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            is RecentActivityState.Failed ->
                Text(
                    text = state.reason,
                    color = colors.signalText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                            .clickable(role = Role.Button, onClick = onRetry)
                            .semantics { contentDescription = state.reason }
                            .padding(vertical = 4.dp),
                )
            is RecentActivityState.Rows ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.rows.forEach { item ->
                        key(item.postingId.value) {
                            DarkRecentActivityRow(
                                item = item,
                                privacyHidden = privacyHidden,
                                onOpenTransaction = onOpenTransaction,
                            )
                        }
                    }
                }
        }
    }
}

@Composable
private fun DarkRecentActivityRow(
    item: DarkAccountPostingItem,
    privacyHidden: Boolean,
    onOpenTransaction: (TransactionId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val presentation = darkRecentActivityRowPresentation(item, privacyHidden)
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "查看交易详情",
                    onClick = { darkAccountFlowOpenTransaction(item, onOpenTransaction) },
                ).semantics { contentDescription = presentation.contentDescription }
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = presentation.title,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = presentation.metaText,
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = presentation.amountText,
            color = if (presentation.negative) colors.red else colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}
