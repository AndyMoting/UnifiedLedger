package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ForecastHorizon
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus
import kotlin.time.Clock

internal class DarkInsightsController(
    internal val gateway: DarkInsightsGateway?,
    private val fallbackMonth: YearMonth = MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }),
    initialSelectedMonth: YearMonth? = null,
    initialTheme: DashboardTheme = DashboardTheme.default,
    initialLayout: DashboardLayout = DashboardLayout.defaults(),
) {
    private data class ThemePeriodState(
        val kind: P806PeriodKind,
        val month: YearMonth?,
        val year: Int?,
    )

    private data class InsightsQueryKey(
        val ledgerId: String?,
        val generation: Int?,
        val dataVersion: Int,
    )

    private data class ReportQueryKey(
        val period: P806Period,
        val scope: InsightsQueryKey,
    )

    private data class TrendQueryKey(
        val months: List<YearMonth>,
        val scope: InsightsQueryKey,
    )

    private data class BudgetQueryKey(
        val month: YearMonth,
        val scope: InsightsQueryKey,
    )

    private data class SuggestionInputsQueryKey(
        val month: YearMonth,
        val currency: CurrencyUnit,
        val scope: InsightsQueryKey,
    )

    private data class ForecastQueryKey(
        val horizon: ForecastHorizon,
        val selectedAccountIds: Set<AccountId>,
        val scope: InsightsQueryKey,
    )

    var selectedTheme by mutableStateOf(initialTheme)
        private set

    /** Saved module order/visibility; only stable keys and booleans, never amounts. */
    var layout by mutableStateOf(DashboardLayout.reconcile(initialLayout.modules))
        private set

    var selectedKind by mutableStateOf(P806PeriodKind.MONTH)
        private set

    /** Explicit month anchor for the `月` stepper; `null` means "resolve the current month". */
    var selectedMonth by mutableStateOf<YearMonth?>(initialSelectedMonth)
        private set

    /** Explicit year anchor for the `年` stepper; `null` means "resolve the current year". */
    var selectedYear by mutableStateOf<Int?>(null)
        private set

    var reportLoading by mutableStateOf(false)
        private set

    var reportResult by mutableStateOf<DarkInsightsReportResult?>(null)
        private set

    var trendLoading by mutableStateOf(false)
        private set

    var trendResult by mutableStateOf<DarkInsightsTrendResult?>(null)
        private set

    var budgetLoading by mutableStateOf(false)
        private set

    var budgetState by mutableStateOf<DarkBudgetReadState>(DarkBudgetReadState.Loading)
        private set

    var assetsLoading by mutableStateOf(false)
        private set

    var assetsResult by mutableStateOf<DarkInsightsAssetsResult?>(null)
        private set

    var forecastLoading by mutableStateOf(false)
        private set

    var forecastResult by mutableStateOf<DarkInsightsForecastResult?>(null)
        private set

    /** Landed suggestion inputs for the currently requested month/currency scope; null until loaded. */
    var suggestionInputs by mutableStateOf<DarkSuggestionInputsRead?>(null)
        private set

    var suggestionInputsLoading by mutableStateOf(false)
        private set

    var selectedForecastHorizon by mutableStateOf(ForecastHorizon.DAYS_30)
        private set

    var selectedForecastAccountIds by mutableStateOf<Set<AccountId>>(emptySet())
        private set

    /** Eligible asset account ids observed by the latest Ready forecast, for optional filter chips. */
    var forecastAccountIds by mutableStateOf<List<String>>(emptyList())
        private set

    val budgetProgress: DarkBudgetProgress?
        get() = (budgetState as? DarkBudgetReadState.Ready)?.progress

    var reloadNonce by mutableStateOf(0)
        private set

    var trendReloadNonce by mutableStateOf(0)
        private set

    var budgetReloadNonce by mutableStateOf(0)
        private set

    var assetsReloadNonce by mutableStateOf(0)
        private set

    var forecastReloadNonce by mutableStateOf(0)
        private set

    var suggestionInputsReloadNonce by mutableStateOf(0)
        private set

    private val themePeriods = mutableMapOf<DashboardTheme, ThemePeriodState>()
    private var reportRequestId = 0L
    private var reportResultKey: ReportQueryKey? = null
    private var trendRequestId = 0L
    private var trendResultKey: TrendQueryKey? = null
    private var budgetRequestId = 0L
    private var budgetResultKey: BudgetQueryKey? = null
    private var assetsRequestId = 0L
    private var assetsResultKey: InsightsQueryKey? = null
    private var forecastRequestId = 0L
    private var forecastResultKey: ForecastQueryKey? = null
    private var suggestionInputsRequestId = 0L
    private var suggestionInputsResultKey: SuggestionInputsQueryKey? = null

    val reportSurfaceAvailable: Boolean
        get() = gateway?.available == true

    val trendSurfaceAvailable: Boolean
        get() = gateway?.available == true && gateway.trendAvailable

    val budgetSurfaceAvailable: Boolean
        get() = gateway?.budgetAvailable == true

    val assetsSurfaceAvailable: Boolean
        get() = gateway?.assetsAvailable == true

    val forecastSurfaceAvailable: Boolean
        get() = gateway?.forecastAvailable == true

    val visibleModules: List<DashboardModule>
        get() = layout.visibleModulesFor(selectedTheme)

    /** Visible modules that can render for the selected period; empty in year mode for trend-only. */
    val periodVisibleModules: List<DashboardModule>
        get() = dashboardPeriodVisibleModules(visibleModules, selectedKind)

    /** True when the theme has visible modules but none of them support the selected period. */
    val periodHintNeeded: Boolean
        get() = visibleModules.isNotEmpty() && periodVisibleModules.isEmpty()

    /** Shared report read is needed only by a visible summary/category module. */
    val reportReadNeeded: Boolean
        get() = periodVisibleModules.any { module -> module == DashboardModule.SUMMARY || module == DashboardModule.CATEGORY }

    /** Trend is a module-exclusive read; hidden or non-overview themes never load it. */
    val trendReadNeeded: Boolean
        get() = periodVisibleModules.any { module -> module == DashboardModule.TREND }

    /** Budget is a module-exclusive read; hidden budget never reads the monthly budget. */
    val budgetReadNeeded: Boolean
        get() = periodVisibleModules.any { module -> module == DashboardModule.BUDGET }

    /** Assets theme exclusively reads current asset balances; it never triggers report reads. */
    val assetsReadNeeded: Boolean
        get() = selectedTheme == DashboardTheme.ASSETS

    /** The cashflow forecast read belongs only to the Assets theme. */
    val forecastReadNeeded: Boolean
        get() = selectedTheme == DashboardTheme.ASSETS

    val period: P806Period
        get() =
            darkInsightsPeriodForKind(
                kind = selectedKind,
                month = selectedMonth,
                year = selectedYear,
            )

    /** Concrete year anchor for the `年` stepper; falls back to the current year before any report lands. */
    val resolvedYear: Int?
        get() =
            if (selectedKind == P806PeriodKind.YEAR) {
                selectedYear
                    ?: reportData?.resolvedPeriod?.startDate?.year
                    ?: fallbackMonth.year
            } else {
                null
            }

    /**
     * Whether the bare stepper can step for the selected kind right now. The Assets theme is a
     * current-only snapshot and never steps; a month/year target that resolves from the fallback
     * month stays steppable even when the shared report read is hidden.
     */
    val stepperAvailable: Boolean
        get() =
            when {
                selectedTheme == DashboardTheme.ASSETS -> false
                selectedKind == P806PeriodKind.MONTH ->
                    selectedMonth != null ||
                        resolvedMonth != null ||
                        reportData?.resolvedPeriod != null ||
                        reportData?.hasNoPeriod == true
                selectedKind == P806PeriodKind.YEAR -> selectedYear != null || resolvedYear != null
                else -> false
            }

    val reportData: DarkInsightsReportData?
        get() =
            when (val result = reportResult) {
                is DarkInsightsReportResult.Ready -> result.data
                is DarkInsightsReportResult.Empty -> result.data
                else -> null
            }

    val resolvedMonth: YearMonth?
        get() =
            if (selectedKind == P806PeriodKind.MONTH) {
                // An empty ledger answers NoPeriod (resolvedPeriod == null) for every kind, but the
                // monthly budget surface still needs a concrete Shanghai target month so a budget
                // set from Ledger on an empty ledger is immediately visible in Insights.
                darkInsightsBudgetMonthFor(
                    periodKind = selectedKind,
                    selectedMonth = selectedMonth,
                    reportData = reportData,
                    fallbackMonth = fallbackMonth,
                )
            } else {
                null
            }

    /**
     * Natural-month scope for the budget module. A year (or any non-month) period never yields a
     * budget month, so a full-year report sum can never be compared against a monthly limit.
     */
    val budgetMonth: YearMonth?
        get() =
            darkInsightsBudgetMonthFor(
                periodKind = selectedKind,
                selectedMonth = selectedMonth,
                reportData = reportData,
                fallbackMonth = fallbackMonth,
            )

    val trendMonths: List<YearMonth>
        get() = resolvedMonth?.let(::darkInsightsTrendMonths).orEmpty()

    fun selectKind(kind: P806PeriodKind) {
        if (selectedTheme == DashboardTheme.ASSETS) return
        if (selectedTheme == DashboardTheme.BUDGET && kind != P806PeriodKind.MONTH) return
        if (selectedKind == kind) {
            retry()
            return
        }
        if (kind == P806PeriodKind.YEAR && selectedYear == null && selectedMonth != null) {
            selectedYear = selectedMonth?.year
        }
        selectedKind = kind
        resetSurface()
    }

    /**
     * Switches the top theme. Each theme keeps its own reachable month/year selection (the budget
     * theme is always natural month), and identical queries stay loaded for reuse.
     */
    fun selectTheme(theme: DashboardTheme) {
        if (selectedTheme == theme) return
        val previousTheme = selectedTheme
        val previousPeriod = period
        themePeriods[previousTheme] = ThemePeriodState(selectedKind, selectedMonth, selectedYear)
        val saved = themePeriods[theme]
        val nextKind: P806PeriodKind
        val nextMonth: YearMonth?
        val nextYear: Int?
        if (theme == DashboardTheme.BUDGET) {
            nextKind = P806PeriodKind.MONTH
            nextMonth = saved?.month ?: selectedMonth
            nextYear = null
        } else if (saved != null) {
            nextKind = saved.kind
            nextMonth = saved.month
            nextYear = saved.year
        } else {
            nextKind = selectedKind
            nextMonth = selectedMonth
            nextYear = selectedYear
        }
        selectedTheme = theme
        selectedKind = nextKind
        selectedMonth = nextMonth
        selectedYear = nextYear
        if (previousTheme == DashboardTheme.ASSETS && theme != DashboardTheme.ASSETS) {
            assetsRequestId += 1
            assetsLoading = false
            forecastRequestId += 1
            forecastLoading = false
        }
        if (period != previousPeriod) resetSurface()
    }

    fun updateLayout(newLayout: DashboardLayout) {
        val normalized = DashboardLayout.reconcile(newLayout.modules)
        if (normalized != layout) layout = normalized
    }

    /**
     * Steps the anchored month (`offset = ±1` months) or year (`offset = ±1` years) and reloads.
     * The anchor comes from the explicitly selected month/year, else from the landed resolved
     * period. A step before any period has landed is a no-op.
     */
    fun stepPeriod(offset: Int) {
        if (selectedTheme == DashboardTheme.ASSETS) return
        if (offset == 0) return
        val resolved = reportData?.resolvedPeriod
        when (selectedKind) {
            P806PeriodKind.MONTH -> {
                val current =
                    selectedMonth
                        ?: resolvedMonth
                        ?: resolved?.let { period -> YearMonth(period.startDate.year, period.startDate.month) }
                        ?: return
                val shifted = current.firstDay.plus(offset, DateTimeUnit.MONTH)
                selectedMonth = YearMonth(shifted.year, shifted.month)
            }
            P806PeriodKind.YEAR -> {
                val current = selectedYear ?: resolvedYear ?: return
                selectedYear = current + offset
            }
            else -> return
        }
        resetSurface()
    }

    private fun resetSurface() {
        reportRequestId += 1
        trendRequestId += 1
        budgetRequestId += 1
        reportResult = null
        reportResultKey = null
        reportLoading = false
        trendResult = null
        trendResultKey = null
        trendLoading = false
        budgetState = DarkBudgetReadState.Loading
        budgetResultKey = null
        budgetLoading = false
        suggestionInputsRequestId += 1
        suggestionInputsLoading = false
        suggestionInputs = null
        suggestionInputsResultKey = null
    }

    fun retry() {
        reloadNonce += 1
        reportRequestId += 1
        trendRequestId += 1
        budgetRequestId += 1
        reportResult = null
        reportResultKey = null
        reportLoading = true
        trendResult = null
        trendResultKey = null
        trendLoading = false
        budgetState = DarkBudgetReadState.Loading
        budgetResultKey = null
        budgetLoading = false
        suggestionInputsRequestId += 1
        suggestionInputsLoading = false
        suggestionInputs = null
        suggestionInputsResultKey = null
        suggestionInputsReloadNonce += 1
    }

    fun retryTrend() {
        if (selectedKind != P806PeriodKind.MONTH) return
        trendRequestId += 1
        trendLoading = true
        trendResult = null
        trendResultKey = null
        trendReloadNonce += 1
    }

    fun retryBudget() {
        budgetRequestId += 1
        budgetLoading = true
        budgetState = DarkBudgetReadState.Loading
        budgetResultKey = null
        budgetReloadNonce += 1
    }

    fun retrySuggestionInputs() {
        suggestionInputsRequestId += 1
        suggestionInputsLoading = false
        suggestionInputs = null
        suggestionInputsResultKey = null
        suggestionInputsReloadNonce += 1
    }

    fun retryAssets() {
        assetsRequestId += 1
        assetsLoading = true
        assetsResult = null
        assetsResultKey = null
        assetsReloadNonce += 1
    }

    fun retryForecast() {
        forecastRequestId += 1
        forecastLoading = true
        forecastResult = null
        forecastResultKey = null
        forecastReloadNonce += 1
    }

    /** Switches the forecast horizon (30d default, 90d optional) and invalidates the loaded result. */
    fun selectForecastHorizon(horizon: ForecastHorizon) {
        if (selectedForecastHorizon == horizon) return
        selectedForecastHorizon = horizon
        resetForecastQuery()
        forecastReloadNonce += 1
    }

    /** Toggles one optional account filter chip; an empty set means every eligible account. */
    fun toggleForecastAccount(accountId: AccountId) {
        val next =
            if (accountId in selectedForecastAccountIds) {
                selectedForecastAccountIds - accountId
            } else {
                selectedForecastAccountIds + accountId
            }
        if (next == selectedForecastAccountIds) return
        selectedForecastAccountIds = next
        resetForecastQuery()
        forecastReloadNonce += 1
    }

    fun clearForecastAccountFilter() {
        if (selectedForecastAccountIds.isEmpty()) return
        selectedForecastAccountIds = emptySet()
        resetForecastQuery()
        forecastReloadNonce += 1
    }

    private fun resetForecastQuery() {
        forecastRequestId += 1
        forecastLoading = false
        forecastResult = null
        forecastResultKey = null
    }

    /**
     * Restores an explicitly requested historical month (for example when a budget sheet opened
     * from Insights is dismissed after an external navigation recreated this controller). A null
     * request leaves the current month anchor untouched.
     */
    fun restoreSelectedMonth(month: YearMonth?) {
        if (month == null) return
        if (selectedKind == P806PeriodKind.MONTH && selectedMonth == month) return
        selectedKind = P806PeriodKind.MONTH
        selectedMonth = month
        resetSurface()
    }

    suspend fun loadReport(
        dataVersion: Int = 0,
        reuseLoaded: Boolean = false,
    ) {
        val requestPeriod = period
        val currentGateway = gateway
        val queryKey = ReportQueryKey(requestPeriod, queryScopeKey(currentGateway, dataVersion))
        if (reuseLoaded && reportResult.isReportReusable() && reportResultKey == queryKey) {
            reportLoading = false
            return
        }
        val requestId = ++reportRequestId
        val keepExisting =
            reportResult != null &&
                reportResultKey?.let { key ->
                    key.period == requestPeriod &&
                        key.scope.ledgerId == queryKey.scope.ledgerId &&
                        key.scope.generation == queryKey.scope.generation
                } == true
        if (keepExisting) {
            reportLoading = false
        } else {
            reportResult = null
            reportResultKey = null
            reportLoading = true
        }
        if (currentGateway == null || !currentGateway.available) {
            if (requestId == reportRequestId) {
                reportLoading = false
                reportResult = DarkInsightsReportResult.Unavailable
                reportResultKey = null
            }
            return
        }
        val startLedgerId = currentGateway.ledgerId
        val envelope =
            try {
                currentGateway.loadReportForLanding(requestPeriod)
            } catch (cancelled: CancellationException) {
                if (requestId == reportRequestId) reportLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkInsightsReportResult.Failed(DARK_INSIGHTS_REPORT_FAILED_MESSAGE),
                )
            }
        if (requestId != reportRequestId) return
        if (currentGateway.ledgerId != startLedgerId || reportQueryKey(currentGateway, requestPeriod, dataVersion) != queryKey) {
            reportLoading = false
            reportResult = DarkInsightsReportResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            reportResultKey = null
            return
        }
        val landed =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkInsightsReportResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        reportResult = landed
        reportResultKey = if (landed.isReportReusable()) queryKey else null
        reportLoading = false
    }

    suspend fun loadTrend(
        dataVersion: Int = 0,
        reuseLoaded: Boolean = false,
    ) {
        val currentGateway = gateway
        val months = trendMonths
        if (selectedKind != P806PeriodKind.MONTH || months.isEmpty() || currentGateway == null || !currentGateway.available) {
            trendRequestId += 1
            trendLoading = false
            trendResult = null
            trendResultKey = null
            return
        }
        val queryKey = TrendQueryKey(months, queryScopeKey(currentGateway, dataVersion))
        if (reuseLoaded && trendResult.isTrendReusable() && trendResultKey == queryKey) {
            trendLoading = false
            return
        }
        val requestId = ++trendRequestId
        trendLoading = true
        trendResult = null
        trendResultKey = null
        val startLedgerId = currentGateway.ledgerId
        val envelope =
            try {
                currentGateway.loadMonthlyTrendForLanding(months)
            } catch (cancelled: CancellationException) {
                if (requestId == trendRequestId) trendLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE),
                )
            }
        if (requestId != trendRequestId) return
        if (currentGateway.ledgerId != startLedgerId || trendQueryKey(currentGateway, months, dataVersion) != queryKey) {
            trendLoading = false
            trendResult = DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            trendResultKey = null
            return
        }
        val landed =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        trendResult = landed
        trendResultKey = if (landed.isTrendReusable()) queryKey else null
        trendLoading = false
    }

    suspend fun loadBudget(
        dataVersion: Int = 0,
        reuseLoaded: Boolean = false,
    ) {
        val currentGateway = gateway
        val month = budgetMonth
        if (selectedKind != P806PeriodKind.MONTH) {
            budgetRequestId += 1
            budgetLoading = false
            budgetState = DarkBudgetReadState.Loading
            budgetResultKey = null
            return
        }
        if (month == null || currentGateway == null || !currentGateway.available) {
            budgetRequestId += 1
            budgetLoading = false
            budgetState = DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
            budgetResultKey = null
            return
        }
        val queryKey = BudgetQueryKey(month, queryScopeKey(currentGateway, dataVersion))
        if (reuseLoaded && budgetState.isBudgetReusable() && budgetResultKey == queryKey) {
            budgetLoading = false
            return
        }
        val requestId = ++budgetRequestId
        budgetLoading = true
        budgetState = DarkBudgetReadState.Loading
        budgetResultKey = null
        val startLedgerId = currentGateway.ledgerId
        val envelope =
            try {
                currentGateway.loadMonthBudgetForLanding(month)
            } catch (cancelled: CancellationException) {
                if (requestId == budgetRequestId) budgetLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE),
                )
            }
        if (requestId != budgetRequestId || month != budgetMonth) return
        if (currentGateway.ledgerId != startLedgerId || budgetQueryKey(currentGateway, month, dataVersion) != queryKey) {
            budgetLoading = false
            budgetState = DarkBudgetReadState.Failed(DARK_BUDGET_GENERATION_CHANGED_MESSAGE)
            budgetResultKey = null
            return
        }
        val landed =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkBudgetReadState.Failed(DARK_BUDGET_GENERATION_CHANGED_MESSAGE)
            }
        budgetState = landed
        budgetResultKey = if (landed.isBudgetReusable()) queryKey else null
        budgetLoading = false
    }

    /**
     * The suggestion inputs only when they belong to the current month, scope currency,
     * ledger/generation/dataVersion: a result for another key is treated as not loaded, so the
     * card never shows a previous month's, ledger's or currency's figures. A landed failure for
     * the same month/currency/dataVersion/ledger stays visible as a retryable failure even after
     * a generation change (its message is the generation-changed notice).
     */
    fun suggestionInputsForScope(dataVersion: Int): DarkSuggestionInputsRead? {
        val current = suggestionInputs ?: return null
        val month = budgetMonth ?: return null
        val currency = darkSuggestionScopeCurrency(budgetState, reportData, gateway?.ledgerCurrency) ?: return null
        val key = suggestionInputsQueryKey(gateway, month, currency, dataVersion)
        val landedKey = suggestionInputsResultKey ?: return null
        if (landedKey == key) return current
        if (
            current is DarkSuggestionInputsRead.Failed &&
            landedKey.month == month &&
            landedKey.currency == currency &&
            landedKey.scope.ledgerId == key.scope.ledgerId &&
            landedKey.scope.dataVersion == dataVersion
        ) {
            return current
        }
        return null
    }

    /**
     * Loads the recurring-bill overview and two-month category spending behind the local
     * suggestions card inside one leased read. The query key covers the budget month, scope
     * currency and the shared ledger/generation/dataVersion scope: a cached Ready answer is
     * reused only for the identical query, a scope change clears the old state, and a late
     * response from an older request or scope is discarded.
     */
    suspend fun loadSuggestionInputs(
        dataVersion: Int = 0,
        reuseLoaded: Boolean = false,
    ) {
        val currentGateway = gateway
        val month = budgetMonth
        val currency = darkSuggestionScopeCurrency(budgetState, reportData, currentGateway?.ledgerCurrency)
        if (month == null || currency == null) {
            suggestionInputsRequestId += 1
            suggestionInputsLoading = false
            suggestionInputs = null
            suggestionInputsResultKey = null
            return
        }
        val queryKey = suggestionInputsQueryKey(currentGateway, month, currency, dataVersion)
        if (
            reuseLoaded &&
            suggestionInputs is DarkSuggestionInputsRead.Ready &&
            suggestionInputsResultKey == queryKey
        ) {
            suggestionInputsLoading = false
            return
        }
        val requestId = ++suggestionInputsRequestId
        suggestionInputs = null
        suggestionInputsResultKey = null
        suggestionInputsLoading = true
        if (currentGateway == null || !currentGateway.suggestionInputsAvailable) {
            if (requestId == suggestionInputsRequestId) {
                suggestionInputsLoading = false
                suggestionInputs = DarkSuggestionInputsRead.Unavailable
                suggestionInputsResultKey = queryKey
            }
            return
        }
        val startLedgerId = currentGateway.ledgerId
        val envelope =
            try {
                currentGateway.loadSuggestionInputsForLanding(month, currency)
            } catch (cancelled: CancellationException) {
                if (requestId == suggestionInputsRequestId) suggestionInputsLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkSuggestionInputsRead.Failed(DARK_SUGGESTIONS_INPUTS_FAILED_MESSAGE),
                )
            }
        if (requestId != suggestionInputsRequestId) return
        if (month != budgetMonth || currency != darkSuggestionScopeCurrency(budgetState, reportData, currentGateway?.ledgerCurrency)) {
            suggestionInputsRequestId += 1
            suggestionInputsLoading = false
            suggestionInputs = null
            suggestionInputsResultKey = null
            return
        }
        if (
            currentGateway.ledgerId != startLedgerId ||
            suggestionInputsQueryKey(currentGateway, month, currency, dataVersion) != queryKey
        ) {
            suggestionInputsLoading = false
            suggestionInputs = DarkSuggestionInputsRead.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            suggestionInputsResultKey = queryKey
            return
        }
        val landed =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkSuggestionInputsRead.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        suggestionInputs = landed
        suggestionInputsResultKey = queryKey
        suggestionInputsLoading = false
    }

    suspend fun loadAssets(
        dataVersion: Int = 0,
        reuseLoaded: Boolean = false,
    ) {
        val currentGateway = gateway
        val queryKey = queryScopeKey(currentGateway, dataVersion)
        if (reuseLoaded && assetsResult.isAssetsReusable() && assetsResultKey == queryKey) {
            assetsLoading = false
            return
        }
        val requestId = ++assetsRequestId
        if (assetsResultKey != queryKey) assetsResult = null
        assetsLoading = true
        if (currentGateway == null || !currentGateway.assetsAvailable) {
            if (requestId == assetsRequestId) {
                assetsLoading = false
                assetsResult = DarkInsightsAssetsResult.Unavailable
                assetsResultKey = null
            }
            return
        }
        val startLedgerId = currentGateway.ledgerId
        val envelope =
            try {
                currentGateway.loadAssetsForLanding()
            } catch (cancelled: CancellationException) {
                if (requestId == assetsRequestId) assetsLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkInsightsAssetsResult.Failed(DARK_INSIGHTS_ASSETS_FAILED_MESSAGE),
                )
            }
        if (requestId != assetsRequestId) return
        if (currentGateway.ledgerId != startLedgerId || queryScopeKey(currentGateway, dataVersion) != queryKey) {
            assetsLoading = false
            assetsResult = DarkInsightsAssetsResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            assetsResultKey = null
            return
        }
        val landed =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkInsightsAssetsResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        assetsResult = landed
        assetsResultKey = if (landed.isAssetsReusable()) queryKey else null
        assetsLoading = false
    }

    suspend fun loadForecast(
        dataVersion: Int = 0,
        reuseLoaded: Boolean = false,
    ) {
        val currentGateway = gateway
        val horizon = selectedForecastHorizon
        val selectedAccounts = selectedForecastAccountIds
        val queryKey = ForecastQueryKey(horizon, selectedAccounts, queryScopeKey(currentGateway, dataVersion))
        if (reuseLoaded && forecastResult.isForecastReusable() && forecastResultKey == queryKey) {
            forecastLoading = false
            return
        }
        val requestId = ++forecastRequestId
        if (forecastResultKey != queryKey) forecastResult = null
        forecastLoading = true
        if (currentGateway == null || !currentGateway.forecastAvailable) {
            if (requestId == forecastRequestId) {
                forecastLoading = false
                forecastResult = DarkInsightsForecastResult.Unavailable
                forecastResultKey = null
            }
            return
        }
        val startLedgerId = currentGateway.ledgerId
        val envelope =
            try {
                currentGateway.loadForecastForLanding(horizon, selectedAccounts)
            } catch (cancelled: CancellationException) {
                if (requestId == forecastRequestId) forecastLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkInsightsForecastResult.Failed(DARK_INSIGHTS_FORECAST_FAILED_MESSAGE),
                )
            }
        if (requestId != forecastRequestId) return
        if (selectedForecastHorizon != horizon || selectedForecastAccountIds != selectedAccounts) return
        if (
            currentGateway.ledgerId != startLedgerId ||
            forecastQueryKey(currentGateway, horizon, selectedAccounts, dataVersion) != queryKey
        ) {
            forecastLoading = false
            forecastResult = DarkInsightsForecastResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            forecastResultKey = null
            return
        }
        val landed =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkInsightsForecastResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        if (landed is DarkInsightsForecastResult.Ready) {
            val known = LinkedHashSet(forecastAccountIds)
            known += landed.result.includedAccountIds
            val next = known.toList().sorted()
            if (next != forecastAccountIds) forecastAccountIds = next
        }
        forecastResult = landed
        forecastResultKey = if (landed.isForecastReusable()) queryKey else null
        forecastLoading = false
    }

    private fun DarkInsightsReportResult?.isReportReusable(): Boolean = this is DarkInsightsReportResult.Ready || this is DarkInsightsReportResult.Empty

    private fun DarkInsightsTrendResult?.isTrendReusable(): Boolean = this is DarkInsightsTrendResult.Ready

    private fun DarkBudgetReadState.isBudgetReusable(): Boolean = this is DarkBudgetReadState.Ready || this is DarkBudgetReadState.Unset

    private fun DarkInsightsAssetsResult?.isAssetsReusable(): Boolean = this is DarkInsightsAssetsResult.Ready

    private fun DarkInsightsForecastResult?.isForecastReusable(): Boolean = this is DarkInsightsForecastResult.Ready || this is DarkInsightsForecastResult.Empty

    private fun reportQueryKey(
        activeGateway: DarkInsightsGateway?,
        period: P806Period,
        dataVersion: Int,
    ): ReportQueryKey = ReportQueryKey(period = period, scope = queryScopeKey(activeGateway, dataVersion))

    private fun trendQueryKey(
        activeGateway: DarkInsightsGateway?,
        months: List<YearMonth>,
        dataVersion: Int,
    ): TrendQueryKey = TrendQueryKey(months = months, scope = queryScopeKey(activeGateway, dataVersion))

    private fun budgetQueryKey(
        activeGateway: DarkInsightsGateway?,
        month: YearMonth,
        dataVersion: Int,
    ): BudgetQueryKey = BudgetQueryKey(month = month, scope = queryScopeKey(activeGateway, dataVersion))

    private fun suggestionInputsQueryKey(
        activeGateway: DarkInsightsGateway?,
        month: YearMonth,
        currency: CurrencyUnit,
        dataVersion: Int,
    ): SuggestionInputsQueryKey =
        SuggestionInputsQueryKey(
            month = month,
            currency = currency,
            scope = queryScopeKey(activeGateway, dataVersion),
        )

    private fun forecastQueryKey(
        activeGateway: DarkInsightsGateway?,
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId>,
        dataVersion: Int,
    ): ForecastQueryKey =
        ForecastQueryKey(
            horizon = horizon,
            selectedAccountIds = selectedAccountIds,
            scope = queryScopeKey(activeGateway, dataVersion),
        )

    private fun queryScopeKey(
        activeGateway: DarkInsightsGateway?,
        dataVersion: Int,
    ): InsightsQueryKey =
        InsightsQueryKey(
            ledgerId = activeGateway?.ledgerId?.value,
            generation = activeGateway?.runtimeGeneration,
            dataVersion = dataVersion,
        )

    /** Loads only what the current theme's visible modules require; hidden modules stay idle. */
    suspend fun loadVisibleData(dataVersion: Int = 0) {
        if (reportReadNeeded) loadReport(dataVersion, reuseLoaded = true)
        if (trendReadNeeded) loadTrend(dataVersion, reuseLoaded = true)
        if (budgetReadNeeded) loadBudget(dataVersion, reuseLoaded = true)
        if (assetsReadNeeded) loadAssets(dataVersion, reuseLoaded = true)
        if (forecastReadNeeded) loadForecast(dataVersion, reuseLoaded = true)
    }

    suspend fun reloadAll() {
        loadReport()
        loadTrend()
        loadBudget()
    }
}

/**
 * Tracks the month the Insights screen last reported to its parent so the parent's echo of that
 * same requested month is not fed back into [DarkInsightsController.restoreSelectedMonth]. A
 * genuinely external month request is returned unchanged and still restores month mode.
 */
internal class DarkInsightsRequestedMonthEcho {
    private var lastReportedMonth: YearMonth? = null

    fun onReported(month: YearMonth?) {
        lastReportedMonth = month
    }

    fun consumeExternal(requestedMonth: YearMonth?): YearMonth? {
        val echoed = requestedMonth != null && requestedMonth == lastReportedMonth
        lastReportedMonth = null
        return if (echoed) null else requestedMonth
    }
}
