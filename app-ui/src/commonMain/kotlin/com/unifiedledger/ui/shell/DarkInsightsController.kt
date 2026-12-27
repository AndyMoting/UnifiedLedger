package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus
import kotlin.time.Clock

internal class DarkInsightsController(
    private val gateway: DarkInsightsGateway?,
    private val fallbackMonth: YearMonth = MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }),
    initialSelectedMonth: YearMonth? = null,
) {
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

    val budgetProgress: DarkBudgetProgress?
        get() = (budgetState as? DarkBudgetReadState.Ready)?.progress

    var reloadNonce by mutableStateOf(0)
        private set

    var trendReloadNonce by mutableStateOf(0)
        private set

    private var reportRequestId = 0L
    private var reportResultPeriod: P806Period? = null
    private var trendRequestId = 0L
    private var budgetRequestId = 0L

    val reportSurfaceAvailable: Boolean
        get() = gateway?.available == true

    val trendSurfaceAvailable: Boolean
        get() = gateway?.available == true && gateway.trendAvailable

    val budgetSurfaceAvailable: Boolean
        get() = gateway?.budgetAvailable == true

    val period: P806Period
        get() =
            darkInsightsPeriodForKind(
                kind = selectedKind,
                month = selectedMonth,
                year = selectedYear,
            )

    /** Whether the bare stepper can step for the selected kind right now. */
    val stepperAvailable: Boolean
        get() =
            when (selectedKind) {
                P806PeriodKind.MONTH ->
                    selectedMonth != null || reportData?.resolvedPeriod != null || reportData?.hasNoPeriod == true
                P806PeriodKind.YEAR -> selectedYear != null || reportData?.resolvedPeriod != null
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
                selectedMonth ?: reportData?.let(::darkInsightsResolvedMonth) ?: fallbackMonth
            } else {
                null
            }

    val trendMonths: List<YearMonth>
        get() = resolvedMonth?.let(::darkInsightsTrendMonths).orEmpty()

    fun selectKind(kind: P806PeriodKind) {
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
     * Steps the anchored month (`offset = ±1` months) or year (`offset = ±1` years) and reloads.
     * The anchor comes from the explicitly selected month/year, else from the landed resolved
     * period. A step before any period has landed is a no-op.
     */
    fun stepPeriod(offset: Int) {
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
                val current = selectedYear ?: resolved?.startDate?.year ?: return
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
        reportResultPeriod = null
        reportLoading = false
        trendResult = null
        trendLoading = false
        budgetState = DarkBudgetReadState.Loading
        budgetLoading = false
    }

    fun retry() {
        reloadNonce += 1
        reportRequestId += 1
        trendRequestId += 1
        budgetRequestId += 1
        reportResult = null
        reportResultPeriod = null
        reportLoading = true
        trendResult = null
        trendLoading = false
        budgetState = DarkBudgetReadState.Loading
        budgetLoading = false
    }

    fun retryTrend() {
        if (selectedKind != P806PeriodKind.MONTH) return
        trendRequestId += 1
        trendLoading = true
        trendResult = null
        trendReloadNonce += 1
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

    suspend fun loadReport() {
        val requestId = ++reportRequestId
        val requestPeriod = period
        val keepExisting = reportResult != null && reportResultPeriod == requestPeriod
        if (keepExisting) {
            reportLoading = false
        } else {
            reportResult = null
            reportResultPeriod = null
            reportLoading = true
        }
        val currentGateway = gateway
        if (currentGateway == null || !currentGateway.available) {
            if (requestId == reportRequestId) {
                reportLoading = false
                reportResult = DarkInsightsReportResult.Unavailable
                reportResultPeriod = requestPeriod
            }
            return
        }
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
        reportResult =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkInsightsReportResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        reportResultPeriod = requestPeriod
        reportLoading = false
    }

    suspend fun loadTrend() {
        val currentGateway = gateway
        val months = trendMonths
        if (selectedKind != P806PeriodKind.MONTH || months.isEmpty() || currentGateway == null || !currentGateway.available) {
            trendRequestId += 1
            trendLoading = false
            trendResult = null
            return
        }
        val requestId = ++trendRequestId
        trendLoading = true
        trendResult = null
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
        trendResult =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
            }
        trendLoading = false
    }

    suspend fun loadBudget() {
        val currentGateway = gateway
        val month = resolvedMonth
        if (selectedKind != P806PeriodKind.MONTH) {
            budgetRequestId += 1
            budgetLoading = false
            budgetState = DarkBudgetReadState.Loading
            return
        }
        if (month == null || currentGateway == null || !currentGateway.available) {
            budgetRequestId += 1
            budgetLoading = false
            budgetState = DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
            return
        }
        val requestId = ++budgetRequestId
        budgetLoading = true
        budgetState = DarkBudgetReadState.Loading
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
        if (requestId != budgetRequestId || month != resolvedMonth) return
        budgetState =
            if (currentGateway.isCurrentGeneration(envelope.generation)) {
                envelope.value
            } else {
                DarkBudgetReadState.Failed(DARK_BUDGET_GENERATION_CHANGED_MESSAGE)
            }
        budgetLoading = false
    }

    suspend fun reloadAll() {
        loadReport()
        loadTrend()
        loadBudget()
    }
}
