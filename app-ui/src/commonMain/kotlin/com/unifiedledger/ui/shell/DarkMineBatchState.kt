package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.ui.ImportBatchItem
import kotlinx.datetime.YearMonth

/** Batch confirmation and unknown-batch recovery state of [DarkMineController]. */
internal interface DarkMineBatchState {
    var batchRunning: Boolean
    var batchProgressDone: Int
    var batchProgressTotal: Int
    var batchCompletionVersion: Long
    var batchResults: List<DarkImportBatchOutcome>
    var batchConfirmedAt: String?
    var pendingBatchItems: List<ImportBatchItem>
    var batchUnknownItem: ImportBatchItem?
    var batchMessage: String?
    var batchLatestConfirmedMonth: YearMonth?
    var recheckingUnknown: Boolean
    val confirmedMonths: MutableMap<ImportCandidateId, YearMonth>
    var pendingSuccessMonths: MutableList<YearMonth>?
}

internal class DarkMineBatchStateImpl : DarkMineBatchState {
    override var batchRunning by mutableStateOf(false)
    override var batchProgressDone by mutableStateOf(0)
    override var batchProgressTotal by mutableStateOf(0)
    override var batchCompletionVersion by mutableStateOf(0L)
    override var batchResults by mutableStateOf<List<DarkImportBatchOutcome>>(emptyList())
    override var batchConfirmedAt by mutableStateOf<String?>(null)
    override var pendingBatchItems by mutableStateOf<List<ImportBatchItem>>(emptyList())
    override var batchUnknownItem by mutableStateOf<ImportBatchItem?>(null)
    override var batchMessage by mutableStateOf<String?>(null)
    override var batchLatestConfirmedMonth by mutableStateOf<YearMonth?>(null)
    override var recheckingUnknown by mutableStateOf(false)
    override val confirmedMonths = mutableMapOf<ImportCandidateId, YearMonth>()
    override var pendingSuccessMonths: MutableList<YearMonth>? = null
}
