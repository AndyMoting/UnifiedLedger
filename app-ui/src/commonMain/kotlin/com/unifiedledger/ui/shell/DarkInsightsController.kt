package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

/**
 * N8: freezes the month the budget sheet was opened for across report reloads. The sheet stays
 * mounted (and keeps its submission feedback) even while a data-version reload clears
 * `reportResult`; only an explicit dismiss clears the frozen month.
 */
internal class DarkBudgetSheetLauncher {
    var editingMonth by mutableStateOf<YearMonth?>(null)
        private set

    val isOpen: Boolean
        get() = editingMonth != null

    fun open(month: YearMonth?) {
        if (editingMonth == null && month != null) editingMonth = month
    }

    fun dismiss() {
        editingMonth = null
    }
}

internal class DarkInsightsController(
    private val gateway: DarkInsightsGateway?,
) {
    var selectedKind by mutableStateOf(P806PeriodKind.MONTH)
        private set

    /** Explicit month anchor for the `月` stepper; `null` means "resolve the current month". */
    var selectedMonth by mutableStateOf<YearMonth?>(null)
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

    var budgetProgress by mutableStateOf<DarkBudgetProgress?>(null)
        private set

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
                P806PeriodKind.MONTH -> selectedMonth != null || reportData?.resolvedPeriod != null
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
        get() = if (selectedKind == P806PeriodKind.MONTH) reportData?.let(::darkInsightsResolvedMonth) else null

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
        budgetProgress = null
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
        budgetProgress = null
        budgetLoading = false
    }

    fun retryTrend() {
        if (selectedKind != P806PeriodKind.MONTH) return
        trendRequestId += 1
        trendLoading = true
        trendResult = null
        trendReloadNonce += 1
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
        val result =
            try {
                currentGateway.loadReport(requestPeriod)
            } catch (cancelled: CancellationException) {
                if (requestId == reportRequestId) reportLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReportResult.Failed(DARK_INSIGHTS_REPORT_FAILED_MESSAGE)
            }
        if (requestId != reportRequestId) return
        reportResult = result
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
        val result =
            try {
                currentGateway.loadMonthlyTrend(months)
            } catch (cancelled: CancellationException) {
                if (requestId == trendRequestId) trendLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE)
            }
        if (requestId != trendRequestId) return
        trendResult = result
        trendLoading = false
    }

    suspend fun loadBudget() {
        val currentGateway = gateway
        val month = resolvedMonth
        if (selectedKind != P806PeriodKind.MONTH || month == null || currentGateway == null || !currentGateway.available) {
            budgetRequestId += 1
            budgetLoading = false
            budgetProgress = null
            return
        }
        val requestId = ++budgetRequestId
        budgetLoading = true
        budgetProgress = null
        val result =
            try {
                currentGateway.loadMonthBudget(month)
            } catch (cancelled: CancellationException) {
                if (requestId == budgetRequestId) budgetLoading = false
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        if (requestId != budgetRequestId) return
        budgetProgress = result
        budgetLoading = false
    }

    suspend fun reloadAll() {
        loadReport()
        loadTrend()
        loadBudget()
    }
}
