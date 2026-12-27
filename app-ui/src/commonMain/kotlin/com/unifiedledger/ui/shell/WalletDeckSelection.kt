package com.unifiedledger.ui.shell

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId

internal const val WALLET_DECK_MAX_VISIBLE_CARDS: Int = 7
internal const val WALLET_DECK_MAIN_CARD_HEIGHT_DP: Int = 178
internal const val WALLET_DECK_HEADER_PEEK_DP: Int = 64
internal const val WALLET_DECK_HEADER_MIN_ACCESSIBLE_DP: Int = WALLET_DECK_HEADER_PEEK_DP
internal const val WALLET_DECK_EXPAND_ALL_HEIGHT_DP: Int = 44

/** Scope that owns a wallet-deck selection: ledger identity plus the shell's recovery generation. */
internal data class WalletDeckScope(
    val ledgerId: LedgerId?,
    val recoveryGeneration: Int,
)

/** Hoisted deck selection. [scope] lets a ledger switch or recovery reset the selected account. */
internal data class WalletDeckState(
    val scope: WalletDeckScope,
    val activeAccountId: AccountId? = null,
)

internal fun walletDeckState(scope: WalletDeckScope): WalletDeckState = WalletDeckState(scope = scope)

internal fun walletDeckSavedStateToValues(state: WalletDeckState): List<String> =
    listOf(
        state.scope.ledgerId
            ?.value
            .orEmpty(),
        state.scope.recoveryGeneration.toString(),
        state.activeAccountId?.value.orEmpty(),
    )

internal fun walletDeckSavedStateFromValues(
    values: List<String>,
    scope: WalletDeckScope,
): WalletDeckState {
    val savedLedgerId = values.getOrNull(0).orEmpty()
    val savedGeneration = values.getOrNull(1)?.toIntOrNull()
    val savedAccountId = values.getOrNull(2).orEmpty()
    val scopeMatches =
        savedGeneration == scope.recoveryGeneration &&
            savedLedgerId == scope.ledgerId?.value.orEmpty()
    return WalletDeckState(
        scope = scope,
        activeAccountId = savedAccountId.takeIf { it.isNotEmpty() && scopeMatches }?.let(::AccountId),
    )
}

internal fun walletDeckStateSaver(scope: WalletDeckScope): Saver<WalletDeckState, Any> =
    listSaver(
        save = { state -> walletDeckSavedStateToValues(state) },
        restore = { values -> walletDeckSavedStateFromValues(values, scope) },
    )

/** Stable-ID selection: it only changes the selected id and never mutates the source list order. */
internal fun walletDeckSelectAccount(
    state: WalletDeckState,
    accountId: AccountId,
): WalletDeckState = state.copy(activeAccountId = accountId)

/**
 * Reconciles the hoisted selection with the current scope and source accounts.
 *
 * A ledger switch or a recovery-generation change resets the selection to the first visible
 * account. A refresh or reorder keeps the same stable id while it still resolves. A disappeared
 * or hidden active account falls back to the first visible account instead of leaving a gap.
 */
internal fun walletDeckReconcile(
    state: WalletDeckState,
    scope: WalletDeckScope,
    accounts: List<WalletCardAccount>,
): WalletDeckState {
    if (state.scope != scope) {
        return WalletDeckState(
            scope = scope,
            activeAccountId = accounts.firstOrNull()?.account?.accountId,
        )
    }
    val ids = accounts.map { it.account.accountId }
    val activeAccountId = state.activeAccountId
    if (activeAccountId != null && activeAccountId in ids) return state
    return state.copy(activeAccountId = ids.firstOrNull())
}

/** A successful assets read tied to the ledger/generation scope and dataVersion that produced it. */
internal data class DarkAssetsSnapshot(
    val scope: WalletDeckScope,
    val dataVersion: Int,
    val data: DarkAssetsData,
)

internal fun darkAssetsSnapshotIsCurrent(
    snapshot: DarkAssetsSnapshot?,
    scope: WalletDeckScope,
    dataVersion: Int,
): Boolean = snapshot != null && snapshot.scope == scope && snapshot.dataVersion == dataVersion

/**
 * Reconciles the deck selection only against a confirmed assets snapshot for the current
 * scope and dataVersion. A pending refresh, an older dataVersion, or a transient read failure
 * leaves the selected stable id untouched; a scope switch resets it immediately and a confirmed
 * loaded list falls back when the selected account has disappeared.
 */
internal fun walletDeckReconcileAssetsSnapshot(
    state: WalletDeckState,
    scope: WalletDeckScope,
    dataVersion: Int,
    snapshot: DarkAssetsSnapshot?,
): WalletDeckState {
    val current = snapshot?.takeIf { darkAssetsSnapshotIsCurrent(it, scope, dataVersion) }
    if (state.scope != scope) {
        return walletDeckReconcile(state, scope, current?.data?.let(::darkWalletCardAccounts).orEmpty())
    }
    if (current == null) return state
    return walletDeckReconcile(state, scope, darkWalletCardAccounts(current.data))
}

internal enum class WalletDeckHitTargetKind {
    ACTIVE_HEADER,
    MAIN_BODY,
    HEADER,
    CUSTOMIZE,
    EXPAND_ALL,
    ALL_ACCOUNT_ROW,
}

/** One distinct hit target; [accountId] and [contentDescription] bind to the same stable id. */
internal data class WalletDeckHitTarget(
    val kind: WalletDeckHitTargetKind,
    val accountId: AccountId?,
    val contentDescription: String,
)

internal sealed interface WalletDeckAction {
    data class SelectAccount(
        val accountId: AccountId,
    ) : WalletDeckAction

    data class OpenAccountFlow(
        val accountId: AccountId,
    ) : WalletDeckAction

    data class CustomizeAccount(
        val accountId: AccountId,
    ) : WalletDeckAction

    data class ToggleDeckHeaders(
        val accountId: AccountId,
    ) : WalletDeckAction

    data object ExpandAll : WalletDeckAction
}

internal data class WalletDeckHeaderSlot(
    val item: WalletCardAccount,
    val topDp: Int,
    val heightDp: Int = WALLET_DECK_HEADER_PEEK_DP,
) {
    val bottomDp: Int get() = topDp + heightDp
}

/**
 * Display-only layout derived from the source accounts. [main] sits at the top with the full
 * 178dp card; [headers] expose only their fully visible 64dp header strips below it, capped so at
 * most seven cards are visible and excluding headers that would be clipped by the viewport.
 * [hidden] overflow and collapsed headers stay reachable through the full account list.
 */
internal data class WalletDeckLayout(
    val main: WalletCardAccount?,
    val headers: List<WalletDeckHeaderSlot>,
    val hidden: List<WalletCardAccount>,
    val allAccounts: List<WalletCardAccount>,
) {
    val visibleCards: List<WalletCardAccount>
        get() = listOfNotNull(main) + headers.map { it.item }

    val displayOrder: List<WalletCardAccount>
        get() = visibleCards

    /** Visible accounts in stable source order, before the active card is promoted to the top. */
    val cycleOrder: List<WalletCardAccount>
        get() {
            val visibleIds = visibleCards.mapTo(HashSet()) { it.account.accountId }
            return allAccounts.filter { it.account.accountId in visibleIds }
        }

    val cycleAccountIds: List<AccountId>
        get() = cycleOrder.map { it.account.accountId }

    val totalHeightDp: Int
        get() = if (main == null) 0 else WALLET_DECK_MAIN_CARD_HEIGHT_DP + headers.sumOf { it.heightDp }

    val renderedHeightDp: Int
        get() = totalHeightDp + if (allAccounts.size > 1) WALLET_DECK_EXPAND_ALL_HEIGHT_DP else 0

    val expandAllTarget: WalletDeckHitTarget?
        get() = if (allAccounts.size > 1) walletDeckExpandAllTarget(allAccounts.size) else null
}

internal fun walletDeckLayout(
    accounts: List<WalletCardAccount>,
    activeAccountId: AccountId?,
    maxVisibleCards: Int = WALLET_DECK_MAX_VISIBLE_CARDS,
    headersExpanded: Boolean = true,
    availableHeightDp: Int? = null,
): WalletDeckLayout {
    if (accounts.isEmpty()) {
        return WalletDeckLayout(
            main = null,
            headers = emptyList(),
            hidden = emptyList(),
            allAccounts = emptyList(),
        )
    }
    val main = accounts.firstOrNull { it.account.accountId == activeAccountId } ?: accounts.first()
    val mainId = main.account.accountId
    val remaining = accounts.filter { it.account.accountId != mainId }
    val requestedHeaderBudget = if (headersExpanded) maxVisibleCards.coerceAtLeast(1) - 1 else 0
    val expandAllHeightDp = if (accounts.size > 1) WALLET_DECK_EXPAND_ALL_HEIGHT_DP else 0
    val heightHeaderBudget =
        if (availableHeightDp == null) {
            Int.MAX_VALUE
        } else {
            val usableHeaderHeightDp =
                (availableHeightDp - expandAllHeightDp - WALLET_DECK_MAIN_CARD_HEIGHT_DP).coerceAtLeast(0)
            usableHeaderHeightDp / WALLET_DECK_HEADER_MIN_ACCESSIBLE_DP
        }
    val headerBudget = minOf(requestedHeaderBudget, heightHeaderBudget, remaining.size)
    val headerItems = remaining.take(headerBudget)
    val headers =
        headerItems.mapIndexed { index, item ->
            WalletDeckHeaderSlot(
                item = item,
                topDp = WALLET_DECK_MAIN_CARD_HEIGHT_DP + index * WALLET_DECK_HEADER_PEEK_DP,
            )
        }
    return WalletDeckLayout(
        main = main,
        headers = headers,
        hidden = remaining.drop(headerBudget),
        allAccounts = accounts,
    )
}

/** Visible-card cap for the measured deck area, including the expand-all row when it is shown. */
internal fun walletDeckVisibleCardCap(
    availableHeightDp: Int?,
    accountCount: Int = 0,
): Int {
    if (availableHeightDp == null) return WALLET_DECK_MAX_VISIBLE_CARDS
    val expandAllHeightDp = if (accountCount > 1) WALLET_DECK_EXPAND_ALL_HEIGHT_DP else 0
    val usableHeaderHeightDp =
        (availableHeightDp - expandAllHeightDp - WALLET_DECK_MAIN_CARD_HEIGHT_DP)
            .coerceAtLeast(0)
    val headersByHeight = usableHeaderHeightDp / WALLET_DECK_HEADER_MIN_ACCESSIBLE_DP
    return (1 + headersByHeight).coerceIn(1, WALLET_DECK_MAX_VISIBLE_CARDS)
}

/** The visible header slot owning [yDp], if [yDp] lands inside an independently exposed header. */
internal fun walletDeckHeaderSlotAt(
    layout: WalletDeckLayout,
    yDp: Int,
): WalletDeckHeaderSlot? = layout.headers.firstOrNull { yDp >= it.topDp && yDp < it.bottomDp }

internal fun walletDeckHitTargetAtHeader(
    layout: WalletDeckLayout,
    yDp: Int,
): WalletDeckHitTarget? = walletDeckHeaderSlotAt(layout, yDp)?.let { walletDeckHeaderTarget(it.item) }

internal fun walletDeckMainBodyTarget(
    item: WalletCardAccount,
    privacyHidden: Boolean,
): WalletDeckHitTarget {
    val typeLabel = walletCardTypeLabel(item)
    val balanceDescription = if (privacyHidden) "金额已隐藏" else item.account.balanceText
    return WalletDeckHitTarget(
        kind = WalletDeckHitTargetKind.MAIN_BODY,
        accountId = item.account.accountId,
        contentDescription = "${item.account.displayName}，$typeLabel，余额 $balanceDescription，点按查看账户流水",
    )
}

internal fun walletDeckActiveHeaderTarget(
    item: WalletCardAccount,
    headersExpanded: Boolean,
): WalletDeckHitTarget {
    val actionLabel = if (headersExpanded) "点按收起其他账户卡头" else "点按展开其他账户卡头"
    return WalletDeckHitTarget(
        kind = WalletDeckHitTargetKind.ACTIVE_HEADER,
        accountId = item.account.accountId,
        contentDescription = "${item.account.displayName}，${walletCardTypeLabel(item)}，$actionLabel",
    )
}

internal fun walletDeckCustomizeTarget(item: WalletCardAccount): WalletDeckHitTarget =
    WalletDeckHitTarget(
        kind = WalletDeckHitTargetKind.CUSTOMIZE,
        accountId = item.account.accountId,
        contentDescription = "自定义卡面，${item.account.displayName}",
    )

internal fun walletDeckHeaderTarget(item: WalletCardAccount): WalletDeckHitTarget =
    WalletDeckHitTarget(
        kind = WalletDeckHitTargetKind.HEADER,
        accountId = item.account.accountId,
        contentDescription = "${item.account.displayName}，${walletCardTypeLabel(item)}，点按切换到最前",
    )

internal fun walletDeckExpandAllTarget(accountCount: Int): WalletDeckHitTarget =
    WalletDeckHitTarget(
        kind = WalletDeckHitTargetKind.EXPAND_ALL,
        accountId = null,
        contentDescription = "展开全部账户，共 $accountCount 个",
    )

internal fun walletDeckAllAccountRowTarget(
    item: WalletCardAccount,
    active: Boolean,
): WalletDeckHitTarget =
    WalletDeckHitTarget(
        kind = WalletDeckHitTargetKind.ALL_ACCOUNT_ROW,
        accountId = item.account.accountId,
        contentDescription =
            buildString {
                append(item.account.displayName)
                append("，")
                append(walletCardTypeLabel(item))
                append(if (active) "，当前主卡" else "，点按切换到最前")
            },
    )

internal fun walletDeckAllAccountRows(layout: WalletDeckLayout): List<WalletDeckHitTarget> {
    val mainId = layout.main?.account?.accountId
    return layout.allAccounts.map { item ->
        walletDeckAllAccountRowTarget(item, active = item.account.accountId == mainId)
    }
}

/** Pure outcome mapping for tests: customize never opens the account flow. */
internal fun walletDeckHitAction(target: WalletDeckHitTarget): WalletDeckAction? =
    when (target.kind) {
        WalletDeckHitTargetKind.ACTIVE_HEADER -> target.accountId?.let { WalletDeckAction.ToggleDeckHeaders(it) }
        WalletDeckHitTargetKind.MAIN_BODY -> target.accountId?.let { WalletDeckAction.OpenAccountFlow(it) }
        WalletDeckHitTargetKind.HEADER -> target.accountId?.let { WalletDeckAction.SelectAccount(it) }
        WalletDeckHitTargetKind.CUSTOMIZE -> target.accountId?.let { WalletDeckAction.CustomizeAccount(it) }
        WalletDeckHitTargetKind.EXPAND_ALL -> WalletDeckAction.ExpandAll
        WalletDeckHitTargetKind.ALL_ACCOUNT_ROW -> target.accountId?.let { WalletDeckAction.SelectAccount(it) }
    }
