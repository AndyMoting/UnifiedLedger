package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503MonthlyTrendRegion
import com.unifiedledger.ui.androidCategoryShareSections
import com.unifiedledger.ui.categoryRegionPlaceholderText
import com.unifiedledger.ui.categoryShareNoChartText
import com.unifiedledger.ui.components.hig.HigDayHeader
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPeriodSwitch
import com.unifiedledger.ui.components.hig.HigProgressBar
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.HigShareBars
import com.unifiedledger.ui.components.hig.HigSummaryCard
import com.unifiedledger.ui.components.hig.HigTrendBars
import com.unifiedledger.ui.components.hig.higBudgetProgress
import com.unifiedledger.ui.components.hig.higBudgetProgressLineText
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.components.hig.higShareBarRows
import com.unifiedledger.ui.components.hig.higSummaryPresentation
import com.unifiedledger.ui.components.hig.higTrendBarSeries
import com.unifiedledger.ui.components.hig.summaryValueStyle
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.monthStepEdges
import com.unifiedledger.ui.moreAnalysisOpenLabel
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.trendRegionPlaceholderText
import com.unifiedledger.ui.trendRegionState
import kotlinx.datetime.YearMonth

/** §10.5 item 2: the page's large title (the toolbar title is the same frozen tab word, §9.2). */
internal const val HIG_ANALYSIS_TITLE: String = "分析"

/** §10.5 item 5: the share card's heading, verbatim from the spec. */
internal const val HIG_ANALYSIS_SHARE_TITLE: String = "分类占比 · 支出"

/** §10.5 item 6: the trend card's heading, verbatim from the spec. */
internal const val HIG_ANALYSIS_TREND_TITLE: String = "月度净支出"

/** §10.5 item 8: the group heading, verbatim from the spec. */
internal const val HIG_ANALYSIS_MORE_HEADER: String = "更多分析"

/** §10.5 item 7: the budget card's heading word; the period follows it (`预算 · {期间}`). */
internal const val HIG_ANALYSIS_BUDGET_LABEL: String = "预算"

/** §10.5 item 2's subtitle fallback when neither month cursor resolves (the P8 home's own word). */
internal const val HIG_ANALYSIS_DEFAULT_PERIOD: String = "本月"

/** The existing empty-ledger line of the analysis page (`P503AnalysisScreen`), verbatim. */
internal const val HIG_ANALYSIS_EMPTY_TEXT: String = "账本为空，还没有任何交易。"

/** §10.5 item 7's heading: 「预算 · {期间}」. */
internal fun higAnalysisBudgetTitle(periodLabel: String): String = "$HIG_ANALYSIS_BUDGET_LABEL · $periodLabel"

/**
 * The §10.5 item 8 entry condition, the same fact the P8 page uses: the 更多分析 group exists only when
 * something behind it exists (the trend payload and/or the host's report slot) — never a dead toggle.
 */
internal fun higAnalysisShowsMoreAnalysis(
    trend: MonthlyTrend?,
    hasReportRegion: Boolean,
): Boolean = trend != null || hasReportRegion

/**
 * The existing trend line of one month with its amounts masked ONE BY ONE (D-S3-3-7). The frozen
 * `trendMonthLineText` formats its amounts internally, so masking its whole output would also mask the
 * month number; this restates the SAME words and formats the same fields through `formatMinorUnits`,
 * then masks only the numeric amounts. With `masked = false` the result is byte-identical to
 * `trendMonthLineText(month)` (asserted in commonTest).
 */
internal fun higTrendMonthLineText(
    month: MonthlyActivity,
    masked: Boolean,
): String {
    val values =
        if (month.currencies.isEmpty()) {
            HIG_TREND_MONTH_EMPTY_TEXT
        } else {
            month.currencies.joinToString("；") { row ->
                "${row.currency.code} $HIG_TREND_ORDINARY_INCOME_LABEL " +
                    higMaskedAmount(formatMinorUnits(row.ordinaryIncomeMinorUnits, row.currency.precision), masked) +
                    "，$HIG_TREND_NET_EXPENSE_ROW_LABEL " +
                    higMaskedAmount(formatMinorUnits(row.netExpenseMinorUnits, row.currency.precision), masked) +
                    "，$HIG_TREND_BALANCE_LABEL " +
                    higMaskedAmount(formatMinorUnits(row.balanceMinorUnits, row.currency.precision), masked)
            }
        }
    return "${month.month}：$values"
}

/** The frozen words of `trendMonthLineText` (no new product copy; only where the mask is applied differs). */
internal const val HIG_TREND_MONTH_EMPTY_TEXT: String = "该月无交易"
internal const val HIG_TREND_ORDINARY_INCOME_LABEL: String = "普通收入"
internal const val HIG_TREND_NET_EXPENSE_ROW_LABEL: String = "净支出"
internal const val HIG_TREND_BALANCE_LABEL: String = "结余"

/**
 * The §10.5 analysis tab: the large title 「分析」 with 「{账本} · {期间}」, the period switch, the
 * summary card, the 「分类占比 · 支出」 card, the 「月度净支出」 card and the 「更多分析」 group.
 *
 * Data comes from the SAME projections the P8 page reads — `monthlyActivity` for the summary and the
 * share rows (`androidCategoryShareSections`), `trend` for the bars or the frozen text lines,
 * `budgetView` for the progress card, and the host's two slots (`budgetRegion` / `reportRegion`) for the
 * budget affordances and the independent report. No new read, no new fold of a summary figure, no DDL.
 *
 * Fail-closed everywhere (D-S3-3-5): a not-loaded month states the existing not-loaded copy, a refused
 * chart states its reason instead of a zero bar, the trend paints bars only on the ledger's configured
 * currency, and the budget progress exists only for a monitored total. The scroll state is the host's
 * (`scrollState`), so the report drilldown keeps the page position (P8-06 batch 3).
 */
@Composable
internal fun HigAnalysisScreen(
    state: LedgerCurrentState,
    summarizeActivity: SummarizeLedgerActivity,
    showMonthlyRegion: Boolean = false,
    selectedMonth: YearMonth? = null,
    resolvedCurrentMonth: YearMonth? = null,
    selectableMonths: List<YearMonth> = emptyList(),
    monthlyActivity: MonthlyActivity? = null,
    monthlyReloadRequired: Boolean = false,
    trend: MonthlyTrend? = null,
    onSelectMonth: (YearMonth) -> Unit = {},
    onAnalysisMonthShift: (Int) -> Unit = {},
    interactionsEnabled: Boolean = true,
    budgetRegion: (@Composable () -> Unit)? = null,
    reportRegion: (@Composable () -> Unit)? = null,
    budgetView: BudgetMonthViewResult? = null,
    targetCurrency: CurrencyUnit? = null,
    scrollState: ScrollState,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    // DEF-B (D-268): the empty-ledger fact is the same aggregate the P8 page reads, never the bounded page.
    val summary = remember(state, summarizeActivity) { summarizeActivity.summarizeAggregate(state) }
    val periodLabel = (selectedMonth ?: resolvedCurrentMonth)?.toString() ?: HIG_ANALYSIS_DEFAULT_PERIOD
    val edges = monthStepEdges(selectedMonth, resolvedCurrentMonth, selectableMonths)
    var moreAnalysisOpen by remember { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = tokens.sizes.contentBottomInset),
    ) {
        HigLargeTitle(title = HIG_ANALYSIS_TITLE, subtitle = "${state.ledgerId.value} · $periodLabel")
        if (summary.totalTransactionCount == 0) {
            Text(
                text = HIG_ANALYSIS_EMPTY_TEXT,
                style = tokens.type.headline,
                color = tokens.label,
                modifier = Modifier.fillMaxWidth().padding(tokens.spacing.s16),
            )
        }
        if (!showMonthlyRegion) return@Column
        HigPeriodSwitch(
            label = periodLabel,
            onPrevious = edges.previous?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
            onNext = edges.next?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
            // The analysis page has no calendar entry in either design family (the host passes none),
            // so no dead control is painted here.
            onOpenCalendar = null,
        )
        HigSummaryCard(
            presentation =
                higSummaryPresentation(
                    activity = monthlyActivity,
                    reloadRequired = monthlyReloadRequired,
                    reloadPossible = (selectedMonth ?: resolvedCurrentMonth) != null,
                ),
            onReloadMonth =
                if (monthlyReloadRequired) {
                    (selectedMonth ?: resolvedCurrentMonth)?.let { month -> { onSelectMonth(month) } }
                } else {
                    null
                },
        )
        HigAnalysisShareCard(
            activity = monthlyActivity,
            reloadRequired = monthlyReloadRequired,
            masked = masked,
        )
        HigAnalysisTrendCard(
            trend = trend,
            reloadRequired = monthlyReloadRequired,
            targetCurrency = targetCurrency,
            masked = masked,
        )
        if (budgetRegion != null) {
            val progress = higBudgetProgress(budgetView, masked)
            if (progress != null) {
                HigAnalysisCard(title = higAnalysisBudgetTitle(periodLabel)) {
                    Text(
                        text = higBudgetProgressLineText(progress.usedText, progress.limitText),
                        style = tokens.type.footnote,
                        color = tokens.label2,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigProgressBar(fraction = progress.fraction)
                    Spacer(Modifier.height(tokens.spacing.s4))
                    Text(
                        text = progress.percentText,
                        style = summaryValueStyle(tokens.type.subhead),
                        color = tokens.label,
                    )
                }
            }
            // The existing budget region stays the ONLY carrier of the budget's config affordances and
            // its per-category rows (both are S4's to reskin): the HIG progress card above adds the
            // §10.5 face without removing an entry.
            Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16)) { budgetRegion() }
        }
        if (higAnalysisShowsMoreAnalysis(trend, reportRegion != null)) {
            Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s20)) {
                HigDayHeader(
                    leftText = HIG_ANALYSIS_MORE_HEADER,
                    modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                )
                HigGroupedList {
                    HigRow(
                        title = moreAnalysisOpenLabel(moreAnalysisOpen),
                        showDivider = false,
                        onClick = { moreAnalysisOpen = !moreAnalysisOpen },
                    )
                }
                if (moreAnalysisOpen) {
                    // The EXISTING entries of the group (D-S3-3-5): the frozen trend region and the
                    // host's independent report slot, with their own cursors and copy unchanged.
                    P503MonthlyTrendRegion(
                        trend = trend,
                        onAnalysisMonthShift = onAnalysisMonthShift,
                        interactionsEnabled = interactionsEnabled,
                        reloadRequired = monthlyReloadRequired,
                        selectedMonth = selectedMonth,
                        resolvedCurrentMonth = resolvedCurrentMonth,
                        selectableMonths = selectableMonths,
                    )
                    reportRegion?.invoke()
                }
            }
        }
        Spacer(Modifier.height(tokens.spacing.s24))
    }
}

/** §10.5 item 5's card: the per-currency share rows, or the explicit placeholder / refusal reason. */
@Composable
private fun HigAnalysisShareCard(
    activity: MonthlyActivity?,
    reloadRequired: Boolean,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val placeholder = categoryRegionPlaceholderText(reloadRequired)
    if (placeholder != null) {
        HigAnalysisCard(title = HIG_ANALYSIS_SHARE_TITLE) {
            Text(text = placeholder, style = tokens.type.footnote, color = tokens.label2)
        }
        return
    }
    val sections = remember(activity) { androidCategoryShareSections(activity?.expenseCategories.orEmpty()) }
    if (sections.isEmpty()) return
    HigAnalysisCard(title = HIG_ANALYSIS_SHARE_TITLE) {
        sections.forEach { section ->
            if (section.rendersBars) {
                HigShareBars(rows = higShareBarRows(section.currency, section.chartRows, masked))
            } else {
                section.failure?.let { reason ->
                    Text(text = categoryShareNoChartText(reason), style = tokens.type.footnote, color = tokens.label2)
                }
            }
        }
    }
}

/**
 * §10.5 item 6's card: the bars on the ledger's configured currency when the whole window carries it,
 * otherwise the frozen per-month TEXT totals (never side-by-side currencies: D-120 / D-S3-3-5).
 */
@Composable
private fun HigAnalysisTrendCard(
    trend: MonthlyTrend?,
    reloadRequired: Boolean,
    targetCurrency: CurrencyUnit?,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val placeholder = trendRegionPlaceholderText(trendRegionState(trend, reloadRequired))
    if (placeholder != null) {
        HigAnalysisCard(title = HIG_ANALYSIS_TREND_TITLE) {
            Text(text = placeholder, style = tokens.type.footnote, color = tokens.label2)
        }
        return
    }
    val bars = remember(trend, targetCurrency, masked) { higTrendBarSeries(trend, targetCurrency, masked) }
    HigAnalysisCard(title = HIG_ANALYSIS_TREND_TITLE) {
        if (bars.isNotEmpty()) {
            HigTrendBars(bars = bars)
        } else {
            trend?.months?.forEach { month ->
                Text(
                    text = higTrendMonthLineText(month, masked),
                    style = tokens.type.footnote,
                    color = tokens.label2,
                )
            }
        }
    }
}

/** §6.3 卡片: a `grouped2` block, radius 16, `8 16 0` outer margin and 16 padding, with its heading. */
@Composable
private fun HigAnalysisCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUiTokens.current
    Surface(
        color = tokens.grouped2,
        shape = RoundedCornerShape(tokens.radii.groupedCard),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = tokens.spacing.s16, end = tokens.spacing.s16, top = tokens.spacing.s8),
    ) {
        Column(Modifier.fillMaxWidth().padding(tokens.spacing.s16)) {
            Text(text = title, style = tokens.type.title3, color = tokens.label)
            Spacer(Modifier.height(tokens.spacing.s12))
            content()
        }
    }
}
