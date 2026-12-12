package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.EntryType
import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.components.hig.HIG_SUMMARY_ABSENCE_TEXT
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.entryTypeLabel
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.occurredAtLocalDateText
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * §12.2 「总借出」「总借入」「往来对象」: the three group words of the lending-positions page. The page's
 * own heading is the §12.2 「借贷头寸」 the accounts row already owns
 * ([HIG_ACCOUNTS_LENDING_POSITION_TITLE]), so no second literal exists for it.
 */
internal const val HIG_LENDING_TOTAL_LENT: String = "总借出"
internal const val HIG_LENDING_TOTAL_BORROWED: String = "总借入"
internal const val HIG_LENDING_COUNTERPARTIES: String = "往来对象"

/**
 * The frozen missing-value dash: the existing §9.9 absence glyph [HIG_SUMMARY_ABSENCE_TEXT], aliased
 * here so the page reads the one home of that meaning instead of repeating its literal (N1), and never
 * a fabricated `0`.
 */
internal const val HIG_LENDING_DASH: String = HIG_SUMMARY_ABSENCE_TEXT

/** The existing product word the account-flow balance line already uses (`余额`), reused verbatim. */
internal const val HIG_LENDING_BALANCE_WORD: String = "余额"

/**
 * D-S4-5a-1/D-S4-5a-2: the four faces of the read-only page. The sentences below are NEW control copy
 * (this surface had no P8 face at all): they mirror the frozen wording shapes of the existing
 * read-only pages (`P806_CALENDAR_*`), and each one states its own cause instead of borrowing a
 * neighbouring surface's sentence. The empty/failure pair is the fail-closed pair: a failed read is
 * never presented as 「no positions」.
 *
 * D-375 第 13 条：失败文案只陈述状态，旧的「可点击重试」操作说明去掉，重试入口由它下面那一行
 * 「重试」键承担。
 */
internal const val HIG_LENDING_POSITIONS_LOADING_TEXT: String = "正在读取借贷头寸…"
internal const val HIG_LENDING_POSITIONS_FAILED_TEXT: String = "借贷头寸读取失败。"
internal const val HIG_LENDING_POSITIONS_UNWIRED_TEXT: String = "借贷头寸不可用（本版本未接线）。"
internal const val HIG_LENDING_POSITIONS_EMPTY_TEXT: String = "暂无借贷头寸。"

/** §9.21 折叠头右侧的展开/收起记号（与对账页的已核对分区同一对字形）。 */
private const val HIG_LENDING_EXPAND_GLYPH: String = "▸"
private const val HIG_LENDING_COLLAPSE_GLYPH: String = "▾"

/**
 * One per-currency 总借出 line: the currency code and the already-masked amount text. A currency is
 * never merged with another and never converted (D-120/P8 asset card pair口径).
 */
internal data class HigLendingCurrencyTotal(
    val currencyCode: String,
    val amountText: String,
)

/** One history line of §12.2's append-only history: its key, its `date · direction` label and its value. */
internal data class HigLendingHistoryRow(
    val key: String,
    val label: String,
    val value: String,
)

/**
 * One 往来对象 row: the name, its own currency balance (already masked) and the history the row
 * discloses in place (D-S4-5a-3 — no second state layer).
 */
internal data class HigLendingPositionRow(
    val counterpartyId: String,
    val title: String,
    val balanceText: String,
    val history: List<HigLendingHistoryRow>,
)

/**
 * The whole §12.2 projection: the per-currency 总借出, the 总借入 dash and the 往来对象 rows. Pure over
 * the ONE whole-ledger read (`LendingPositionReadPort.listPositions`), so the page and its test share
 * the same numbers.
 */
internal data class HigLendingPositionsPresentation(
    val lentTotals: List<HigLendingCurrencyTotal>,
    val borrowedText: String,
    val positions: List<HigLendingPositionRow>,
)

/**
 * The exact integer addition of two minor units, `null` when the sum leaves the `Long` domain.
 *
 * 「总借出」 is a sum of stored principal balances, so it is computed with the amount discipline
 * (integer minor units, never floating point). An overflowing currency is DROPPED by
 * [higLendingLentTotals] instead of being stated as a saturated or truncated figure: a total that
 * cannot be represented is not displayed at all (fail-closed).
 */
internal fun higLendingCheckedAdd(
    current: Long,
    addend: Long,
): Long? {
    val sum = current + addend
    return if (((current xor sum) and (addend xor sum)) < 0L) null else sum
}

/**
 * §12.2 「总借出」: the per-currency sum of every position's `principalBalanceMinor` (checked add,
 * currency order = first appearance in the port's frozen listing order). Every amount becomes text
 * HERE, through the display mask, so the visible string and the announced string are the same value
 * (G4). The MISSING-value form is the page's dash, never a fabricated `0.00`: an empty result means
 * the ledger has no lending position at all.
 *
 * An OVERFLOW states nothing for the WHOLE face: an incomplete sum is not a sum (the
 * `higDayNetExpenses` precedent), so the sentence falls back to the dash instead of presenting a
 * partial per-currency line — or the remaining currencies — as the total.
 */
internal fun higLendingLentTotals(
    positions: List<LendingPositionView>,
    masked: Boolean,
): List<HigLendingCurrencyTotal> {
    val sums = LinkedHashMap<CurrencyUnit, Long>()
    for (position in positions) {
        val currency = position.currency
        val current = sums[currency]
        val sum =
            if (current == null) {
                position.principalBalanceMinor
            } else {
                higLendingCheckedAdd(current, position.principalBalanceMinor) ?: return emptyList()
            }
        sums[currency] = sum
    }
    return sums.map { (currency, minorUnits) ->
        HigLendingCurrencyTotal(
            currencyCode = currency.code,
            amountText = higMaskedAmount(higAccountsAmountText(currency, minorUnits), masked),
        )
    }
}

/** The one 总借出 sentence: every currency, never merged, and the dash when nothing can be stated. */
internal fun higLendingTotalsText(totals: List<HigLendingCurrencyTotal>): String = if (totals.isEmpty()) HIG_LENDING_DASH else totals.joinToString(" · ") { total -> total.amountText }

/**
 * The direction word of one history line. The product behavior enum is a different type from the
 * entry type, so the mapping reads the EXISTING wording of [entryTypeLabel] instead of repeating its
 * two literals (D-S4-5a-4: no new copy).
 */
internal fun higLendingBehaviorText(behavior: ManualLendingBehavior): String =
    when (behavior) {
        ManualLendingBehavior.LEND -> entryTypeLabel(EntryType.LEND)
        ManualLendingBehavior.COLLECT -> entryTypeLabel(EntryType.COLLECT)
    }

/**
 * One history line's value: the movement of that entry beside the cumulative principal balance after
 * it (G1: every history row states its cumulative balance). Both amount texts are already masked by
 * the caller, and the word 余额 is the existing balance word.
 */
internal fun higLendingHistoryValueText(
    amountText: String,
    balanceText: String,
): String = "$amountText · $HIG_LENDING_BALANCE_WORD $balanceText"

/**
 * §12.2's append-only history in the port's frozen `(occurred_at, entry_id)` order — the rows are
 * never re-sorted here. The source date is the existing reporting-zone day text and the direction is
 * [higLendingBehaviorText]; the movement and the cumulative balance both ride the display mask.
 */
internal fun higLendingHistoryRows(
    history: List<LendingPositionHistoryView>,
    currency: CurrencyUnit,
    masked: Boolean,
): List<HigLendingHistoryRow> =
    history.map { entry ->
        HigLendingHistoryRow(
            key = entry.entryId,
            label = "${occurredAtLocalDateText(entry.occurredAt)} · ${higLendingBehaviorText(entry.behavior)}",
            value =
                higLendingHistoryValueText(
                    amountText = higMaskedAmount(higAccountsAmountText(currency, entry.amountMinor), masked),
                    balanceText = higMaskedAmount(higAccountsAmountText(currency, entry.principalBalanceAfterMinor), masked),
                ),
        )
    }

/**
 * The disclosure header of one 往来对象 row: the name and that object's own currency balance. The
 * one string is both the visible header and its announcement, so a masked ledger never announces a
 * plaintext amount (G4).
 */
internal fun higLendingCounterpartyTitle(
    name: String,
    balanceText: String,
): String = "$name · $balanceText"

/** §12.2's 往来对象 rows from the port's own listing order (one row per returned position). */
internal fun higLendingPositionRows(
    positions: List<LendingPositionView>,
    masked: Boolean,
): List<HigLendingPositionRow> =
    positions.map { position ->
        val balanceText = higMaskedAmount(higAccountsAmountText(position.currency, position.principalBalanceMinor), masked)
        HigLendingPositionRow(
            counterpartyId = position.counterpartyId.value,
            title = higLendingCounterpartyTitle(position.name, balanceText),
            balanceText = balanceText,
            history = higLendingHistoryRows(position.history, position.currency, masked),
        )
    }

/** The page's whole projection. [borrowedText] is the honest dash: no 借入 source exists (see the state KDoc). */
internal fun higLendingPositionsPresentation(
    positions: List<LendingPositionView>,
    masked: Boolean,
): HigLendingPositionsPresentation =
    HigLendingPositionsPresentation(
        lentTotals = higLendingLentTotals(positions, masked),
        borrowedText = HIG_LENDING_DASH,
        positions = higLendingPositionRows(positions, masked),
    )

/**
 * The page's one face decision (the `p806CalendarFace` shape). A successful read is [READY] even
 * when its list is empty (a genuine 「no position」 fact); no read yet and an in-flight read both
 * state [LOADING]; a failed read is [FAILED] and an unwired graph is [UNWIRED] — neither ever
 * degrades into [READY] with an empty list.
 */
internal enum class HigLendingPositionsFace {
    UNWIRED,
    LOADING,
    FAILED,
    READY,
}

internal fun higLendingPositionsFace(state: P503AppState.LendingPositions): HigLendingPositionsFace =
    when {
        state.unwired -> HigLendingPositionsFace.UNWIRED
        state.failure -> HigLendingPositionsFace.FAILED
        state.loaded != null -> HigLendingPositionsFace.READY
        else -> HigLendingPositionsFace.LOADING
    }

/**
 * G2's back-channel truth of the page: the system back gesture and the inline 返回 both return the
 * carried overview, and the page holds NO submitting marker at any time (its only in-flight work is an
 * absorbable read, never a commit), so the channel is enabled in EVERY face — the runtime wait
 * included. The host's private `isBackEnabled` branch reads this one projection, so the rule is pinned
 * by a test instead of living only inside a `when` commonTest cannot call.
 */
internal fun higLendingPositionsBackEnabled(): Boolean = true

/**
 * §12.2's lending-positions page: the inline 返回 + 「借贷头寸」 title, §12.2's three groups
 * (总借出 per currency with its checked sum, 总借入's honest dash, the 往来对象 rows) and, on a row,
 * the in-place append-only history (D-S4-5a-3). Zero writes and zero new reads: the host read the
 * ledger ONCE at the entry (D-S4-5a-2) and the retry is the explicit failure key.
 *
 * 2026-12-12 外观迁移（D-375）：整页换成组件库的推入页版式——顶部是内容里的「‹ 返回」加大标题，
 * 三组各是一个组头加一张卡片，往来对象的历史在行内展开，文字与取值全部走 `MiuixTheme`。
 *
 * Every amount — the totals, the object balances, the movement and the cumulative balance of a
 * history line — passes the display mask at the one place it becomes text (G4). A failed or unwired
 * read never renders an empty positions list (fail-closed).
 */
@Composable
internal fun HigLendingPositionsScreen(
    state: P503AppState.LendingPositions,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val masked = LocalAmountMask.current
    val presentation = remember(state.loaded, masked) { higLendingPositionsPresentation(state.loaded.orEmpty(), masked) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势。
        MiuixBackLink(label = HIG_SMALL_PAGE_BACK, onClick = onClose)
        HigLargeTitle(title = HIG_ACCOUNTS_LENDING_POSITION_TITLE)
        when (higLendingPositionsFace(state)) {
            HigLendingPositionsFace.UNWIRED -> MiuixPageLine(text = HIG_LENDING_POSITIONS_UNWIRED_TEXT)
            HigLendingPositionsFace.LOADING -> MiuixPageLine(text = HIG_LENDING_POSITIONS_LOADING_TEXT)
            HigLendingPositionsFace.FAILED -> {
                MiuixPageLine(text = HIG_LENDING_POSITIONS_FAILED_TEXT, color = MiuixTheme.colorScheme.error)
                MiuixTextKey(text = HIG_FLOW_RETRY, onClick = onRetry, modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET))
            }
            HigLendingPositionsFace.READY -> HigLendingReadyBody(presentation)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * The READY body: the two summary groups then either the empty sentence (a read that really found no
 * position) or the 往来对象 list. A counterparty's history opens in place and the list keeps the port's
 * order.
 */
@Composable
private fun HigLendingReadyBody(presentation: HigLendingPositionsPresentation) {
    MiuixGroupHeader(HIG_LENDING_TOTAL_LENT)
    MiuixCardGroup {
        if (presentation.lentTotals.isEmpty()) {
            MiuixCardText(text = HIG_LENDING_DASH, color = MiuixTheme.colorScheme.onBackground)
        } else {
            presentation.lentTotals.forEachIndexed { index, total ->
                if (index > 0) MiuixRowDivider()
                MiuixDetailValueRow(label = total.currencyCode, value = total.amountText, emphasized = true)
            }
        }
    }
    MiuixGroupHeader(HIG_LENDING_TOTAL_BORROWED)
    MiuixCardGroup {
        MiuixCardText(text = presentation.borrowedText, color = MiuixTheme.colorScheme.onBackground)
    }
    if (presentation.positions.isEmpty()) {
        MiuixPageLine(text = HIG_LENDING_POSITIONS_EMPTY_TEXT)
        return
    }
    MiuixGroupHeader(HIG_LENDING_COUNTERPARTIES)
    MiuixCardGroup {
        presentation.positions.forEachIndexed { index, position ->
            if (index > 0) MiuixRowDivider()
            HigLendingPositionBlock(position = position)
        }
    }
}

/**
 * One 往来对象 block: a library row that opens the object's append-only history in place (the same
 * one-string title the P8 `HigDisclosure` published), then one `label / value` line per history entry.
 * The expansion is the row's own remembered state keyed by the counterparty id, exactly like the
 * disclosure it replaces: a new record starts collapsed, a re-render keeps the open state.
 */
@Composable
private fun HigLendingPositionBlock(position: HigLendingPositionRow) {
    var expanded by remember(position.counterpartyId) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        BasicComponent(
            title = position.title,
            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
            onClick = { expanded = !expanded },
            endActions = {
                Text(
                    text = if (expanded) HIG_LENDING_COLLAPSE_GLYPH else HIG_LENDING_EXPAND_GLYPH,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            },
        )
        if (expanded) {
            position.history.forEach { entry ->
                MiuixRowDivider()
                MiuixDetailValueRow(label = entry.label, value = entry.value)
            }
        }
    }
}
