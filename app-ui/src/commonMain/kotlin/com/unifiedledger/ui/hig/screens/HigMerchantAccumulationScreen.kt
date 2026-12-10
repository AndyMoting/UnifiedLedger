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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.MerchantAccumulationRow
import com.unifiedledger.ui.MonthStepEdges
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigKvRow
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.HigPeriodSwitch
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.monthStepEdges
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.YearMonth

/** §12.3: the page's own heading word. */
internal const val HIG_MERCHANT_ACCUMULATION_TITLE: String = "商家累计"

/**
 * D-S4-5b-6: the page's own control copy. This surface had no P8 face at all (the analysis page's
 * 更多分析 「商家」 row is new), so every sentence below is NEW control copy — each one mirrors the
 * frozen wording shape of the neighbouring read-only pages (`HIG_LENDING_POSITIONS_*`) and states its
 * own cause instead of borrowing a neighbouring surface's sentence.
 *
 * The two empty sentences are the G1 pair 「无商家」/「无数据」: a ledger with no selectable merchant is
 * a DIFFERENT fact from a month in which no merchant had a matching transaction, and neither of them is
 * ever a failure sentence (nor is a failure ever an empty state — fail-closed).
 */
internal const val HIG_MERCHANT_ACCUMULATION_LOADING_TEXT: String = "正在读取商家累计…"
internal const val HIG_MERCHANT_ACCUMULATION_UNWIRED_TEXT: String = "商家累计不可用（本版本未接线）。"
internal const val HIG_MERCHANT_ACCUMULATION_NO_MERCHANTS_TEXT: String = "还没有可累计的商家。"
internal const val HIG_MERCHANT_ACCUMULATION_EMPTY_TEXT: String = "本月没有商家累计支出。"

/** §9.6/§9.21's one hairline between two merchants and the block's inset inside the list card. */
private val HIG_MERCHANT_ACCUMULATION_DIVIDER = 1.dp

/**
 * One per-currency line of a merchant: the currency code and the already-masked AMOUNT-ONLY text
 * (`formatMinorUnits`, never a `code + amount` pair — the code is the row's own [HigMerchantNetRow] label
 * and must appear exactly once per line). A currency is never merged with another and never converted
 * (D-120); a positive value is 支出, a negative one is a refund抵减, and the sign survives the mask (G4).
 */
internal data class HigMerchantCurrencyNet(
    val currencyCode: String,
    val amountText: String,
)

/**
 * One ranking row: the merchant's name and its per-currency net expense, plus the ONE announcement
 * string the row publishes. [description] is composed from the same two pieces the row paints, so
 * TalkBack never announces an amount the screen does not show (G4 同源). [merchantId] is the stable
 * identity the projection's total order ties on (and the natural `LazyColumn` key if the ranking is ever
 * virtualized); it is never painted.
 */
internal data class HigMerchantNetRow(
    val merchantId: String,
    val name: String,
    val currencies: List<HigMerchantCurrencyNet>,
    val description: String,
)

/**
 * The ranking magnitude of one merchant (D-S4-5b-4): the LARGEST absolute per-currency net. Currencies
 * are never summed (D-120), so a multi-currency merchant is ranked by its single largest movement and
 * not by a number the product would never display. The magnitude of `Long.MIN_VALUE` degrades to
 * `Long.MAX_VALUE` through the existing [higNegatedMinorUnits] — a display-only approximation, pinned
 * by test.
 */
internal fun higMerchantRankMagnitude(row: MerchantAccumulationRow): Long = row.netExpenseByCurrency.values.maxOfOrNull { net -> if (net < 0L) higNegatedMinorUnits(net) else net } ?: 0L

/**
 * The row's one announcement: the name followed by every currency line, joined in reading order. Pure,
 * so the visible row and the announced sentence are asserted to be the same strings.
 */
internal fun higMerchantNetRowDescription(
    name: String,
    currencies: List<HigMerchantCurrencyNet>,
): String = listOf(name).plus(currencies.map { line -> "${line.currencyCode} ${line.amountText}" }).joinToString("，")

/**
 * The §12.3 ranking (D-S4-5b-4): the landed merchants with their per-currency ordinary net expense,
 * **absolute value descending**, ties broken by the merchant name and then by the stable id so the
 * order is a total order. A merchant whose per-currency map is EMPTY had no matching transaction that
 * month and is dropped here — never rendered as `0.00` (fail-closed; the state keeps it so the two
 * empty facts stay distinguishable, see [higMerchantAccumulationEmptyText]).
 *
 * Every amount becomes text HERE, through the display mask, so the visible string and the announced
 * string are the same value (G4). The amount text is AMOUNT-ONLY: the currency code travels as the
 * line's own [HigMerchantCurrencyNet.currencyCode] label, so a line paints (and announces) the code
 * exactly once. Currencies inside a row follow the existing `(code, precision)` order `higDayNetExpenses`
 * already uses, so no currency ever merges with another.
 */
internal fun higMerchantNetRows(
    rows: List<MerchantAccumulationRow>,
    masked: Boolean,
): List<HigMerchantNetRow> =
    rows
        .filter { row -> row.netExpenseByCurrency.isNotEmpty() }
        .sortedWith(
            compareByDescending<MerchantAccumulationRow> { row -> higMerchantRankMagnitude(row) }
                .thenBy { row -> row.name }
                .thenBy { row -> row.merchantId.value },
        ).map { row ->
            val currencies =
                row.netExpenseByCurrency.entries
                    .sortedWith(compareBy({ entry -> entry.key.code }, { entry -> entry.key.precision }))
                    .map { entry ->
                        HigMerchantCurrencyNet(
                            currencyCode = entry.key.code,
                            amountText = higMaskedAmount(formatMinorUnits(entry.value, entry.key.precision), masked),
                        )
                    }
            HigMerchantNetRow(
                merchantId = row.merchantId.value,
                name = row.name,
                currencies = currencies,
                description = higMerchantNetRowDescription(row.name, currencies),
            )
        }

/**
 * G1's empty state, or `null` when there is a ranking to paint. Two distinct facts, two distinct
 * sentences: a payload with NO merchant at all is 「no merchant」, while a payload whose every merchant
 * has an empty per-currency map is 「no spending this month」 — neither is a fabricated zero.
 */
internal fun higMerchantAccumulationEmptyText(rows: List<MerchantAccumulationRow>): String? =
    when {
        rows.isEmpty() -> HIG_MERCHANT_ACCUMULATION_NO_MERCHANTS_TEXT
        rows.none { row -> row.netExpenseByCurrency.isNotEmpty() } -> HIG_MERCHANT_ACCUMULATION_EMPTY_TEXT
        else -> null
    }

/**
 * The typed failure copy (the `searchFailureText` shape: every code has its own sentence, so a
 * generation mismatch never reads as a generic outage). The sentences are new control copy of this
 * page, except FILTER_BAD_CATALOG, which reuses the existing words of the same cause.
 */
internal fun higMerchantAccumulationFailureText(code: TagMerchantFilterFailureCode): String =
    when (code) {
        TagMerchantFilterFailureCode.FILTER_UNAVAILABLE -> "商家累计读取失败，可点击重试。"
        TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION -> "商家累计读取失败：统计时间投影缺失，请刷新后重试。"
        TagMerchantFilterFailureCode.FILTER_CATALOG_GENERATION_MISMATCH -> "商家目录已更新，请重试。"
        TagMerchantFilterFailureCode.FILTER_BAD_CATALOG -> "目录读取失败，请刷新目录后重试。"
    }

/**
 * The page's one face decision (the `higLendingPositionsFace` shape). A successful read is [READY] even
 * when its ranking is empty (a genuine 「no merchant」/「no spending this month」 fact); no read yet and
 * an in-flight read both state [LOADING]; a failed read is [FAILED] and an unwired graph is
 * [UNWIRED] — neither ever degrades into [READY] with an empty ranking.
 */
internal enum class HigMerchantAccumulationFace {
    UNWIRED,
    LOADING,
    FAILED,
    READY,
}

internal fun higMerchantAccumulationFace(state: P503AppState.MerchantAccumulation): HigMerchantAccumulationFace =
    when {
        state.unwired -> HigMerchantAccumulationFace.UNWIRED
        state.failure != null -> HigMerchantAccumulationFace.FAILED
        state.loaded != null -> HigMerchantAccumulationFace.READY
        else -> HigMerchantAccumulationFace.LOADING
    }

/**
 * D-S4-5b-3: the page's ‹ / › edges under the FROZEN `monthStepEdges` admission rule
 * (`P703SPEC-10`), so a step the product would never offer is never painted live and can never be
 * requested. The page's own cursor is the `selectedMonth` argument and its own carried overview supplies the
 * domain; the `resolvedCurrentMonth` argument is `null` on purpose (this page's cursor is always explicit
 * — the host resolved it before opening), so the shared rule never falls back to a derived month here.
 */
internal fun higMerchantAccumulationStepEdges(state: P503AppState.MerchantAccumulation): MonthStepEdges = monthStepEdges(state.month, null, state.overview.selectableMonths)

/**
 * The month one ‹ / › press would move to, or `null` when that edge is closed (out of the frozen
 * domain). The host resolves its read target through THIS one function, so the button the screen paints
 * and the month the host reads can never disagree.
 */
internal fun higMerchantAccumulationShiftedMonth(
    state: P503AppState.MerchantAccumulation,
    offset: Int,
): YearMonth? =
    when {
        offset > 0 -> higMerchantAccumulationStepEdges(state).next
        offset < 0 -> higMerchantAccumulationStepEdges(state).previous
        else -> null
    }

/**
 * G2's back-channel truth of the page: the system back gesture and the inline 返回 both return the
 * carried overview, and the page holds NO submitting marker at any time (its only in-flight work is an
 * absorbable read, never a commit), so the channel is enabled in EVERY face — the runtime wait
 * included. The host's private `isBackEnabled` branch reads this one projection, so the rule is pinned
 * by a test instead of living only inside a `when` commonTest cannot call.
 */
internal fun higMerchantAccumulationBackEnabled(): Boolean = true

/**
 * §12.3's merchant-accumulation page: the inline 返回 + 「商家累计」 title, the §9.10 period switch over
 * the page's OWN month cursor, and the per-merchant ranking (name + per-currency net expense) of that
 * month. Zero writes and zero state: the host performed the N single-merchant reads at the entry and on
 * every period step, and the retry is the explicit failure key.
 *
 * Every amount passes the display mask at the one place it becomes text (G4). A failed or unwired read
 * never renders an empty ranking (fail-closed), and a merchant with no activity in the month is never
 * stated as `0.00`.
 */
@Composable
internal fun HigMerchantAccumulationScreen(
    state: P503AppState.MerchantAccumulation,
    onClose: () -> Unit,
    onShiftMonth: (Int) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val loaded = state.loaded.orEmpty()
    val rows = remember(loaded, masked) { higMerchantNetRows(loaded, masked) }
    val emptyText = remember(loaded) { higMerchantAccumulationEmptyText(loaded) }
    val edges = remember(state.month, state.overview.selectedMonth, state.overview.selectableMonths) { higMerchantAccumulationStepEdges(state) }
    Column(modifier = modifier.fillMaxSize().background(tokens.grouped)) {
        // The ONE shared §9.1-style small-page header of this package (title + the existing 返回 key).
        HigSmallPageHeader(title = HIG_MERCHANT_ACCUMULATION_TITLE, onBack = onClose)
        HigPeriodSwitch(
            label = state.month.toString(),
            onPrevious = edges.previous?.let { { onShiftMonth(-1) } },
            onNext = edges.next?.let { { onShiftMonth(1) } },
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(vertical = tokens.spacing.s8),
        ) {
            when (higMerchantAccumulationFace(state)) {
                HigMerchantAccumulationFace.UNWIRED -> HigMerchantStatus(HIG_MERCHANT_ACCUMULATION_UNWIRED_TEXT)
                HigMerchantAccumulationFace.LOADING -> {
                    HigLoading(style = HigLoadingStyle.Bars)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigMerchantStatus(HIG_MERCHANT_ACCUMULATION_LOADING_TEXT)
                }
                HigMerchantAccumulationFace.FAILED -> {
                    // FAILED is exactly `state.failure != null` (see the face decision); the default is
                    // the defensive typed outage, never a silent blank face.
                    HigMerchantStatus(
                        higMerchantAccumulationFailureText(state.failure ?: TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        error = true,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigButton(
                        text = HIG_FLOW_RETRY,
                        onClick = onRetry,
                        variant = HigButtonVariant.Gray,
                        size = HigButtonSize.Medium,
                    )
                }
                HigMerchantAccumulationFace.READY -> HigMerchantReadyBody(rows, emptyText)
            }
        }
    }
}

/**
 * The READY body: §9.22's empty block (a read that really found no merchant / no spending this month) or
 * the §12.3 ranking. One block per merchant — its name then one [HigKvRow] per currency, whose label is
 * the currency code (an existing product word, never new copy) and whose value is the AMOUNT alone, so the
 * code is painted exactly once per line; the value is allowed to wrap so an amount is never truncated (§15).
 */
@Composable
private fun HigMerchantReadyBody(
    rows: List<HigMerchantNetRow>,
    emptyText: String?,
) {
    val tokens = LocalUiTokens.current
    if (emptyText != null) {
        HigEmptyState(title = emptyText, body = "")
        return
    }
    HigGroupedList(flush = true) {
        rows.forEachIndexed { index, row ->
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = row.description }
                        .padding(start = tokens.spacing.s16, end = tokens.spacing.s16, top = tokens.spacing.s8),
            ) {
                Text(text = row.name, style = tokens.type.body, color = tokens.label)
                row.currencies.forEach { net ->
                    HigKvRow(label = net.currencyCode, value = net.amountText, mono = true)
                }
            }
            if (index < rows.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                    thickness = HIG_MERCHANT_ACCUMULATION_DIVIDER,
                    color = tokens.separator,
                )
            }
        }
    }
}

/** One P8-shaped status sentence of the page's own face; the failure one takes §4.2's destructive ink. */
@Composable
private fun HigMerchantStatus(
    text: String,
    error: Boolean = false,
) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = if (error) tokens.negativeInk else tokens.label2)
}
