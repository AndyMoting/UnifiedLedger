package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.export.readable.ReadableLedgerExportFailure
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.readableExportCancelEnabled
import com.unifiedledger.ui.readableExportOutcomeIsError
import com.unifiedledger.ui.readableExportOutcomeText
import com.unifiedledger.ui.readableExportProgressText
import com.unifiedledger.ui.readableExportStartEnabled
import com.unifiedledger.ui.runReadableExport
import kotlinx.coroutines.CoroutineScope

/**
 * The dark shell's readable-export bridge. It only decides whether the surface is wired and forwards
 * one run to the shared [runReadableExport] pipeline; the use case keeps its own single operation
 * lease, so nothing here wraps the run in another lease.
 */
interface DarkReadableExportGateway {
    val available: Boolean

    fun launchExport(
        scope: CoroutineScope,
        cancelRequested: () -> Boolean,
        onProgress: (exportedRows: Long, totalRows: Int) -> Unit,
        onResult: (ReadableLedgerExportResult) -> Unit,
    ): Boolean
}

class LedgerLeaseDarkReadableExportGateway(
    private val leaseScope: LedgerLeaseScope,
) : DarkReadableExportGateway {
    override val available: Boolean
        get() = leaseScope.surfaces.readableExport

    override fun launchExport(
        scope: CoroutineScope,
        cancelRequested: () -> Boolean,
        onProgress: (exportedRows: Long, totalRows: Int) -> Unit,
        onResult: (ReadableLedgerExportResult) -> Unit,
    ): Boolean {
        if (!available) return false
        val launch = leaseScope.readableExportLaunch() ?: return false
        val ledgerId = runCatching { leaseScope.ledgerId }.getOrNull() ?: return false
        runReadableExport(
            scope = scope,
            generation = launch.generation,
            request = launch.requestFor(ledgerId),
            newExport = launch.newExport,
            cancelRequested = cancelRequested,
            isCurrentGeneration = leaseScope::isCurrentGeneration,
            onProgress = onProgress,
            land = onResult,
        )
        return true
    }
}

/** Presentation state for one readable-export surface: pre-run gates, progress and outcome. */
internal class DarkReadableExportController(
    private val gateway: DarkReadableExportGateway?,
    private val onRunningChange: (Boolean) -> Unit = {},
) {
    var running by mutableStateOf(false)
        private set
    var cancelRequested by mutableStateOf(false)
        private set
    var exportedRows by mutableStateOf(0L)
        private set
    var totalRows by mutableStateOf(0)
        private set
    var outcome by mutableStateOf<ReadableLedgerExportResult?>(null)
        private set

    val available: Boolean
        get() = gateway?.available == true

    val startEnabled: Boolean
        get() = available && readableExportStartEnabled(running)

    val cancelEnabled: Boolean
        get() = available && readableExportCancelEnabled(running, cancelRequested)

    val progressText: String
        get() = readableExportProgressText(exportedRows, totalRows)

    val outcomeText: String?
        get() = readableExportOutcomeText(outcome)

    val outcomeIsError: Boolean
        get() = readableExportOutcomeIsError(outcome)

    private fun updateRunning(value: Boolean) {
        if (running != value) {
            running = value
            onRunningChange(value)
        } else if (value) {
            onRunningChange(true)
        }
    }

    fun start(scope: CoroutineScope) {
        val active = gateway ?: return
        if (!active.available || !readableExportStartEnabled(running)) return
        updateRunning(true)
        cancelRequested = false
        exportedRows = 0L
        totalRows = 0
        outcome = null
        val launched =
            active.launchExport(
                scope = scope,
                cancelRequested = { cancelRequested },
                onProgress = { exported, total ->
                    if (running) {
                        exportedRows = exported
                        totalRows = total
                    }
                },
                onResult = { result ->
                    updateRunning(false)
                    cancelRequested = false
                    outcome = result
                },
            )
        if (!launched) {
            updateRunning(false)
            outcome = ReadableLedgerExportResult.Failed(ReadableLedgerExportFailure.RUNTIME_NOT_READY)
        }
    }

    fun requestCancel() {
        if (cancelEnabled) cancelRequested = true
    }

    /** True while a run is in flight, which absorbs the surface's back action. */
    fun goBack(): Boolean = running
}
